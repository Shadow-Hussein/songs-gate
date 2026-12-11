//! Files on disk: hashing, tags, importing into the library folder, rescanning it.

use std::collections::HashSet;
use std::fs::File;
use std::io::{BufReader, Read};
use std::path::{Path, PathBuf};
use std::sync::Mutex;

use anyhow::{Context, Result};
use lofty::prelude::*;
use sha2::{Digest, Sha256};

use crate::db::Db;
use crate::model::Track;

/// Extensions the library accepts. Video files are played as audio only.
pub const MEDIA_EXTENSIONS: &[&str] = &[
    "mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "wma", "aiff", "aif", "alac", "mp4", "m4v",
    "mkv", "webm", "mov", "avi", "wmv", "3gp",
];

pub fn is_media(path: &Path) -> bool {
    path.extension()
        .and_then(|e| e.to_str())
        .map(|e| MEDIA_EXTENSIONS.contains(&e.to_ascii_lowercase().as_str()))
        .unwrap_or(false)
}

/// Lowercase hex SHA-256 and size of a file.
pub fn hash_file(path: &Path) -> Result<(String, i64)> {
    let mut r = BufReader::with_capacity(1 << 20, File::open(path).with_context(|| path.display().to_string())?);
    let mut h = Sha256::new();
    let mut buf = vec![0u8; 1 << 20];
    let mut size = 0i64;
    loop {
        let n = r.read(&mut buf)?;
        if n == 0 {
            break;
        }
        h.update(&buf[..n]);
        size += n as i64;
    }
    Ok((hex::encode(h.finalize()), size))
}

#[derive(Clone, Debug, Default)]
pub struct Meta {
    pub title: String,
    pub artist: String,
    pub album: String,
    pub duration_ms: i64,
}

/// Reads tags; falls back to the file name as the title.
pub fn read_meta(path: &Path) -> Meta {
    let stem = path.file_stem().and_then(|s| s.to_str()).unwrap_or("Unknown").to_string();
    let mut m = Meta { title: stem, ..Default::default() };
    if let Ok(tagged) = lofty::read_from_path(path) {
        m.duration_ms = tagged.properties().duration().as_millis() as i64;
        if let Some(tag) = tagged.primary_tag().or_else(|| tagged.first_tag()) {
            if let Some(t) = tag.title().filter(|t| !t.trim().is_empty()) {
                m.title = t.trim().to_string();
            }
            m.artist = tag.artist().map(|s| s.trim().to_string()).unwrap_or_default();
            m.album = tag.album().map(|s| s.trim().to_string()).unwrap_or_default();
        }
    }
    m
}

/// Embedded cover art bytes, if any.
pub fn cover_art(path: &Path) -> Option<Vec<u8>> {
    let tagged = lofty::read_from_path(path).ok()?;
    let tag = tagged.primary_tag().or_else(|| tagged.first_tag())?;
    tag.pictures().first().map(|p| p.data().to_vec())
}

/// A path in `dir` for `file_name` that does not exist yet ("a.mp3", "a (2).mp3", ...).
pub fn unique_path(dir: &Path, file_name: &str) -> PathBuf {
    let clean = sanitize_file_name(file_name);
    let candidate = dir.join(&clean);
    if !candidate.exists() {
        return candidate;
    }
    let p = Path::new(&clean);
    let stem = p.file_stem().and_then(|s| s.to_str()).unwrap_or("track");
    let ext = p.extension().and_then(|s| s.to_str()).map(|e| format!(".{e}")).unwrap_or_default();
    (2..)
        .map(|i| dir.join(format!("{stem} ({i}){ext}")))
        .find(|c| !c.exists())
        .unwrap()
}

pub fn sanitize_file_name(name: &str) -> String {
    let s: String = name
        .chars()
        .map(|c| if c.is_control() || r#"<>:"/\|?*"#.contains(c) { '_' } else { c })
        .collect();
    let s = s.trim().trim_end_matches('.').to_string();
    if s.is_empty() { "track".into() } else { s }
}

#[derive(Debug, PartialEq, Eq)]
pub enum ImportOutcome {
    Added(String),
    Duplicate(String),
}

#[derive(Clone, Copy, PartialEq, Eq)]
pub enum ImportMode {
    Copy,
    Move,
}

/// Brings an outside file into the library folder and records it.
/// `meta` overrides the tags (used for YouTube downloads).
pub fn import_file(db: &Db, root: &Path, src: &Path, meta: Option<Meta>, mode: ImportMode) -> Result<ImportOutcome> {
    let (id, size) = hash_file(src)?;
    if let Some(existing) = db.track(&id)? {
        if !existing.track.deleted && existing.path.as_deref().is_some_and(|p| Path::new(p).exists()) {
            if mode == ImportMode::Move {
                let _ = std::fs::remove_file(src);
            }
            return Ok(ImportOutcome::Duplicate(id));
        }
    }
    let meta = meta.unwrap_or_else(|| read_meta(src));
    let file_name = src.file_name().and_then(|s| s.to_str()).unwrap_or("track").to_string();
    std::fs::create_dir_all(root)?;
    let dest = unique_path(root, &file_name);
    match mode {
        ImportMode::Copy => {
            std::fs::copy(src, &dest).with_context(|| format!("copy to {}", dest.display()))?;
        }
        ImportMode::Move => {
            if std::fs::rename(src, &dest).is_err() {
                std::fs::copy(src, &dest)?;
                let _ = std::fs::remove_file(src);
            }
        }
    }
    let dest_name = dest.file_name().unwrap().to_string_lossy().to_string();
    let track = Track {
        id: id.clone(),
        file_name: dest_name,
        title: meta.title,
        artist: meta.artist,
        album: meta.album,
        duration_ms: meta.duration_ms,
        size,
        ..Default::default()
    };
    if db.track(&id)?.is_some_and(|r| !r.track.deleted && r.path.is_none()) {
        db.set_track_path(&id, Some(&dest.to_string_lossy()))?;
    } else {
        db.add_local_track(track, &dest.to_string_lossy())?;
    }
    Ok(ImportOutcome::Added(id))
}

#[derive(Debug, Default)]
pub struct ScanReport {
    pub added: usize,
    pub missing: usize,
}

/// Matches the database with the library folder: new files are added in place,
/// tracks whose file disappeared are marked as missing (sync will fetch them again).
/// Locks the database only for short steps, so the app and the server stay responsive
/// while a large folder is hashed.
pub fn scan(db: &Mutex<Db>, root: &Path) -> Result<ScanReport> {
    let mut report = ScanReport::default();
    let known = db.lock().unwrap().known_paths()?;
    let mut known_set = HashSet::new();
    for (id, path) in &known {
        if Path::new(path).exists() {
            known_set.insert(normalize(path));
        } else {
            db.lock().unwrap().set_track_path(id, None)?;
            report.missing += 1;
        }
    }
    if !root.exists() {
        return Ok(report);
    }
    for path in walk(root) {
        if !is_media(&path) || known_set.contains(&normalize(&path.to_string_lossy())) {
            continue;
        }
        let Ok((id, size)) = hash_file(&path) else { continue };
        let db = db.lock().unwrap();
        if let Some(existing) = db.track(&id)? {
            if !existing.track.deleted && existing.path.as_deref().is_some_and(|p| Path::new(p).exists()) {
                continue; // a second copy of a file the library already has
            }
        }
        let meta = read_meta(&path);
        let track = Track {
            id,
            file_name: path.file_name().unwrap().to_string_lossy().to_string(),
            title: meta.title,
            artist: meta.artist,
            album: meta.album,
            duration_ms: meta.duration_ms,
            size,
            ..Default::default()
        };
        if db.add_local_track(track, &path.to_string_lossy())? {
            report.added += 1;
        }
    }
    Ok(report)
}

fn normalize(p: &str) -> String {
    p.replace('/', "\\").to_lowercase()
}

fn walk(root: &Path) -> Vec<PathBuf> {
    let mut out = Vec::new();
    let mut stack = vec![root.to_path_buf()];
    while let Some(dir) = stack.pop() {
        let Ok(rd) = std::fs::read_dir(&dir) else { continue };
        for e in rd.flatten() {
            let p = e.path();
            let name = e.file_name();
            let name = name.to_string_lossy();
            if name.starts_with('.') || name.ends_with(".part") {
                continue;
            }
            match e.file_type() {
                Ok(t) if t.is_dir() => stack.push(p),
                Ok(t) if t.is_file() => out.push(p),
                _ => {}
            }
        }
    }
    out
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn import_hashes_dedupes_and_scans() {
        let lib = tempfile::tempdir().unwrap();
        let outside = tempfile::tempdir().unwrap();
        let db = Db::open_in_memory().unwrap();
        let src = outside.path().join("Song.mp3");
        std::fs::write(&src, b"not really audio").unwrap();

        let out = import_file(&db, lib.path(), &src, None, ImportMode::Copy).unwrap();
        let ImportOutcome::Added(id) = out else { panic!() };
        assert_eq!(id, hash_file(&src).unwrap().0);
        assert_eq!(id.len(), 64);
        assert_eq!(
            import_file(&db, lib.path(), &src, None, ImportMode::Copy).unwrap(),
            ImportOutcome::Duplicate(id.clone())
        );
        let row = db.track(&id).unwrap().unwrap();
        assert_eq!(row.track.title, "Song");
        assert!(row.path.unwrap().ends_with("Song.mp3"));

        // a file dropped straight into the folder is picked up by a scan
        std::fs::write(lib.path().join("Other.m4a"), b"other bytes").unwrap();
        std::fs::write(lib.path().join("notes.txt"), b"ignored").unwrap();
        let db = Mutex::new(db);
        assert_eq!(scan(&db, lib.path()).unwrap().added, 1);
        assert_eq!(db.lock().unwrap().tracks().unwrap().len(), 2);

        // a deleted file is noticed
        std::fs::remove_file(lib.path().join("Other.m4a")).unwrap();
        assert_eq!(scan(&db, lib.path()).unwrap().missing, 1);
        assert_eq!(db.lock().unwrap().missing_track_ids().unwrap().len(), 1);
    }

    #[test]
    fn unique_names() {
        let dir = tempfile::tempdir().unwrap();
        std::fs::write(dir.path().join("a.mp3"), b"x").unwrap();
        assert_eq!(unique_path(dir.path(), "a.mp3").file_name().unwrap(), "a (2).mp3");
        assert_eq!(sanitize_file_name("a/b:c?.mp3"), "a_b_c_.mp3");
    }
}
