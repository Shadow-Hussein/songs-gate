use std::path::Path;

use anyhow::{Context, Result};
use rusqlite::{Connection, OptionalExtension, Row, params};

use crate::model::{Applied, ChangeSet, Peer, Playlist, Track, TrackRow};
use crate::{clock, merge, now_ms};

const SCHEMA: &str = r#"
CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, value TEXT NOT NULL);
CREATE TABLE IF NOT EXISTS tracks(
    id TEXT PRIMARY KEY,
    file_name TEXT NOT NULL,
    title TEXT NOT NULL,
    artist TEXT NOT NULL DEFAULT '',
    album TEXT NOT NULL DEFAULT '',
    duration_ms INTEGER NOT NULL DEFAULT 0,
    size INTEGER NOT NULL DEFAULT 0,
    added_at INTEGER NOT NULL,
    updated_at INTEGER NOT NULL,
    updated_by TEXT NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    path TEXT,
    seq INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS tracks_seq ON tracks(seq);
CREATE TABLE IF NOT EXISTS playlists(
    id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    track_ids TEXT NOT NULL DEFAULT '[]',
    source_url TEXT NOT NULL DEFAULT '',
    updated_at INTEGER NOT NULL,
    updated_by TEXT NOT NULL,
    deleted INTEGER NOT NULL DEFAULT 0,
    seq INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS playlists_seq ON playlists(seq);
CREATE TABLE IF NOT EXISTS peers(
    device_id TEXT PRIMARY KEY,
    name TEXT NOT NULL,
    token_hash TEXT NOT NULL UNIQUE,
    paired_at INTEGER NOT NULL,
    last_sync INTEGER NOT NULL DEFAULT 0
);
"#;

const TRACK_COLS: &str =
    "id, file_name, title, artist, album, duration_ms, size, added_at, updated_at, updated_by, deleted, path";
const PLAYLIST_COLS: &str = "id, name, track_ids, source_url, updated_at, updated_by, deleted";

/// What to do with `seq` when a remote record is applied (see the protocol doc).
#[derive(Clone, Copy, PartialEq, Eq)]
pub enum SeqMode {
    /// Hub: applied records get a new seq so other clients receive them.
    Bump,
    /// Client: applied records get seq 0 and are never pushed back.
    Zero,
}

pub struct Db {
    conn: Connection,
    device_id: String,
}

fn track_from_row(r: &Row<'_>) -> rusqlite::Result<TrackRow> {
    Ok(TrackRow {
        track: Track {
            id: r.get(0)?,
            file_name: r.get(1)?,
            title: r.get(2)?,
            artist: r.get(3)?,
            album: r.get(4)?,
            duration_ms: r.get(5)?,
            size: r.get(6)?,
            added_at: r.get(7)?,
            updated_at: r.get(8)?,
            updated_by: r.get(9)?,
            deleted: r.get::<_, i64>(10)? != 0,
        },
        path: r.get(11)?,
    })
}

fn playlist_from_row(r: &Row<'_>) -> rusqlite::Result<Playlist> {
    let ids: String = r.get(2)?;
    Ok(Playlist {
        id: r.get(0)?,
        name: r.get(1)?,
        track_ids: serde_json::from_str(&ids).unwrap_or_default(),
        source_url: r.get(3)?,
        updated_at: r.get(4)?,
        updated_by: r.get(5)?,
        deleted: r.get::<_, i64>(6)? != 0,
    })
}

impl Db {
    pub fn open(path: &Path) -> Result<Db> {
        if let Some(dir) = path.parent() {
            std::fs::create_dir_all(dir)?;
        }
        let conn = Connection::open(path).with_context(|| format!("open {}", path.display()))?;
        Self::init(conn)
    }

    pub fn open_in_memory() -> Result<Db> {
        Self::init(Connection::open_in_memory()?)
    }

    fn init(conn: Connection) -> Result<Db> {
        conn.pragma_update(None, "journal_mode", "WAL")?;
        conn.pragma_update(None, "foreign_keys", "ON")?;
        conn.execute_batch(SCHEMA)?;
        let mut db = Db { conn, device_id: String::new() };
        db.device_id = match db.meta("device_id")? {
            Some(id) => id,
            None => {
                let id = uuid::Uuid::new_v4().to_string();
                db.set_meta("device_id", &id)?;
                id
            }
        };
        Ok(db)
    }

    pub fn device_id(&self) -> &str {
        &self.device_id
    }

    // ---------- meta ----------

    pub fn meta(&self, key: &str) -> Result<Option<String>> {
        Ok(self
            .conn
            .query_row("SELECT value FROM meta WHERE key = ?1", [key], |r| r.get(0))
            .optional()?)
    }

    pub fn set_meta(&self, key: &str, value: &str) -> Result<()> {
        self.conn.execute(
            "INSERT INTO meta(key, value) VALUES(?1, ?2) ON CONFLICT(key) DO UPDATE SET value = excluded.value",
            params![key, value],
        )?;
        Ok(())
    }

    pub fn delete_meta(&self, key: &str) -> Result<()> {
        self.conn.execute("DELETE FROM meta WHERE key = ?1", [key])?;
        Ok(())
    }

    fn meta_i64(&self, key: &str) -> Result<i64> {
        Ok(self.meta(key)?.and_then(|v| v.parse().ok()).unwrap_or(0))
    }

    pub fn device_name(&self) -> Result<String> {
        Ok(self.meta("device_name")?.unwrap_or_else(default_device_name))
    }

    /// Next clock value for a local change.
    fn stamp(&self) -> Result<i64> {
        let v = clock::stamp(self.meta_i64("clock_last")?, now_ms());
        self.set_meta("clock_last", &v.to_string())?;
        Ok(v)
    }

    fn observe(&self, remote: i64) -> Result<()> {
        let last = self.meta_i64("clock_last")?;
        let v = clock::observe(last, remote);
        if v != last {
            self.set_meta("clock_last", &v.to_string())?;
        }
        Ok(())
    }

    fn next_seq(&self) -> Result<i64> {
        let v = self.meta_i64("seq")? + 1;
        self.set_meta("seq", &v.to_string())?;
        Ok(v)
    }

    pub fn max_seq(&self) -> Result<i64> {
        self.meta_i64("seq")
    }

    // ---------- tracks ----------

    pub fn tracks(&self) -> Result<Vec<TrackRow>> {
        let mut st = self.conn.prepare(&format!(
            "SELECT {TRACK_COLS} FROM tracks WHERE deleted = 0 ORDER BY title COLLATE NOCASE"
        ))?;
        let rows = st.query_map([], track_from_row)?.collect::<rusqlite::Result<Vec<_>>>()?;
        Ok(rows)
    }

    pub fn track(&self, id: &str) -> Result<Option<TrackRow>> {
        Ok(self
            .conn
            .query_row(&format!("SELECT {TRACK_COLS} FROM tracks WHERE id = ?1"), [id], track_from_row)
            .optional()?)
    }

    fn write_track(&self, t: &Track, path: Option<&str>, seq: i64) -> Result<()> {
        self.conn.execute(
            "INSERT INTO tracks(id, file_name, title, artist, album, duration_ms, size, added_at, updated_at, updated_by, deleted, path, seq)
             VALUES(?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8, ?9, ?10, ?11, ?12, ?13)
             ON CONFLICT(id) DO UPDATE SET file_name = excluded.file_name, title = excluded.title,
               artist = excluded.artist, album = excluded.album, duration_ms = excluded.duration_ms,
               size = excluded.size, added_at = excluded.added_at, updated_at = excluded.updated_at,
               updated_by = excluded.updated_by, deleted = excluded.deleted, path = excluded.path, seq = excluded.seq",
            params![
                t.id, t.file_name, t.title, t.artist, t.album, t.duration_ms, t.size, t.added_at,
                t.updated_at, t.updated_by, t.deleted as i64, path, seq
            ],
        )?;
        Ok(())
    }

    /// Records a file this device now has. A new id, a tombstone, or an existing record
    /// whose file was missing all become a present, current track.
    /// Returns `false` if the track already existed with a file (a duplicate).
    pub fn add_local_track(&self, mut t: Track, path: &str) -> Result<bool> {
        if let Some(existing) = self.track(&t.id)?
            && !existing.track.deleted {
                if existing.path.is_some() {
                    return Ok(false);
                }
                // Known track whose file was missing: attach the file, keep the record.
                self.set_track_path(&t.id, Some(path))?;
                return Ok(true);
            }
        t.updated_at = self.stamp()?;
        t.updated_by = self.device_id.clone();
        t.deleted = false;
        if t.added_at == 0 {
            t.added_at = now_ms();
        }
        let seq = self.next_seq()?;
        self.write_track(&t, Some(path), seq)?;
        Ok(true)
    }

    pub fn set_track_path(&self, id: &str, path: Option<&str>) -> Result<()> {
        self.conn.execute("UPDATE tracks SET path = ?2 WHERE id = ?1", params![id, path])?;
        Ok(())
    }

    /// Edits synced fields of a track (title/artist/album).
    pub fn update_track_info(&self, id: &str, title: &str, artist: &str, album: &str) -> Result<()> {
        let Some(row) = self.track(id)? else { return Ok(()) };
        let mut t = row.track;
        t.title = title.into();
        t.artist = artist.into();
        t.album = album.into();
        t.updated_at = self.stamp()?;
        t.updated_by = self.device_id.clone();
        let seq = self.next_seq()?;
        self.write_track(&t, row.path.as_deref(), seq)
    }

    /// Makes the track a tombstone and removes it from every playlist.
    /// Returns the file path to delete, if the file was here.
    pub fn delete_track(&self, id: &str) -> Result<Option<String>> {
        let Some(row) = self.track(id)? else { return Ok(None) };
        let tx = self.conn.unchecked_transaction()?;
        let mut t = row.track;
        t.deleted = true;
        t.updated_at = self.stamp()?;
        t.updated_by = self.device_id.clone();
        let seq = self.next_seq()?;
        self.write_track(&t, None, seq)?;
        for mut p in self.playlists()? {
            if p.track_ids.iter().any(|x| x == id) {
                p.track_ids.retain(|x| x != id);
                self.save_playlist(&mut p)?;
            }
        }
        tx.commit()?;
        Ok(row.path)
    }

    /// Ids of live tracks whose file is not on this device.
    pub fn missing_track_ids(&self) -> Result<Vec<String>> {
        let mut st = self.conn.prepare("SELECT id FROM tracks WHERE deleted = 0 AND path IS NULL")?;
        let ids = st.query_map([], |r| r.get(0))?.collect::<rusqlite::Result<Vec<String>>>()?;
        Ok(ids)
    }

    /// Paths of every track file this device has, to compare against the library folder.
    pub fn known_paths(&self) -> Result<Vec<(String, String)>> {
        let mut st = self.conn.prepare("SELECT id, path FROM tracks WHERE path IS NOT NULL")?;
        let v = st
            .query_map([], |r| Ok((r.get(0)?, r.get(1)?)))?
            .collect::<rusqlite::Result<Vec<(String, String)>>>()?;
        Ok(v)
    }

    // ---------- playlists ----------

    pub fn playlists(&self) -> Result<Vec<Playlist>> {
        let mut st = self.conn.prepare(&format!(
            "SELECT {PLAYLIST_COLS} FROM playlists WHERE deleted = 0 ORDER BY name COLLATE NOCASE"
        ))?;
        let rows = st.query_map([], playlist_from_row)?.collect::<rusqlite::Result<Vec<_>>>()?;
        Ok(rows)
    }

    pub fn playlist(&self, id: &str) -> Result<Option<Playlist>> {
        Ok(self
            .conn
            .query_row(&format!("SELECT {PLAYLIST_COLS} FROM playlists WHERE id = ?1"), [id], playlist_from_row)
            .optional()?)
    }

    fn write_playlist(&self, p: &Playlist, seq: i64) -> Result<()> {
        self.conn.execute(
            "INSERT INTO playlists(id, name, track_ids, source_url, updated_at, updated_by, deleted, seq)
             VALUES(?1, ?2, ?3, ?4, ?5, ?6, ?7, ?8)
             ON CONFLICT(id) DO UPDATE SET name = excluded.name, track_ids = excluded.track_ids,
               source_url = excluded.source_url, updated_at = excluded.updated_at,
               updated_by = excluded.updated_by, deleted = excluded.deleted, seq = excluded.seq",
            params![
                p.id,
                p.name,
                serde_json::to_string(&p.track_ids)?,
                p.source_url,
                p.updated_at,
                p.updated_by,
                p.deleted as i64,
                seq
            ],
        )?;
        Ok(())
    }

    /// Stamps and stores a local change to a playlist.
    pub fn save_playlist(&self, p: &mut Playlist) -> Result<()> {
        p.updated_at = self.stamp()?;
        p.updated_by = self.device_id.clone();
        let seq = self.next_seq()?;
        self.write_playlist(p, seq)
    }

    pub fn create_playlist(&self, name: &str, source_url: &str) -> Result<Playlist> {
        let mut p = Playlist {
            id: uuid::Uuid::new_v4().to_string(),
            name: name.into(),
            source_url: source_url.into(),
            ..Default::default()
        };
        self.save_playlist(&mut p)?;
        Ok(p)
    }

    /// Loads a live playlist, lets `f` change it, and saves it if `f` returns true.
    pub fn edit_playlist(&self, id: &str, f: impl FnOnce(&mut Playlist) -> bool) -> Result<()> {
        if let Some(mut p) = self.playlist(id)?
            && !p.deleted && f(&mut p) {
                self.save_playlist(&mut p)?;
            }
        Ok(())
    }

    pub fn delete_playlist(&self, id: &str) -> Result<()> {
        self.edit_playlist(id, |p| {
            p.deleted = true;
            p.track_ids.clear();
            true
        })
    }

    pub fn playlist_by_source(&self, url: &str) -> Result<Option<Playlist>> {
        Ok(self
            .conn
            .query_row(
                &format!("SELECT {PLAYLIST_COLS} FROM playlists WHERE deleted = 0 AND source_url = ?1"),
                [url],
                playlist_from_row,
            )
            .optional()?)
    }

    // ---------- sync ----------

    /// Records changed after `since`, skipping versions made by `exclude_device`.
    pub fn changes_since(&self, since: i64, exclude_device: &str) -> Result<(i64, ChangeSet)> {
        let cursor = self.max_seq()?;
        let mut st = self.conn.prepare(&format!(
            "SELECT {TRACK_COLS} FROM tracks WHERE seq > ?1 AND updated_by <> ?2 ORDER BY seq"
        ))?;
        let tracks = st
            .query_map(params![since, exclude_device], track_from_row)?
            .map(|r| r.map(|row| row.track))
            .collect::<rusqlite::Result<Vec<_>>>()?;
        let mut st = self.conn.prepare(&format!(
            "SELECT {PLAYLIST_COLS} FROM playlists WHERE seq > ?1 AND updated_by <> ?2 ORDER BY seq"
        ))?;
        let playlists = st
            .query_map(params![since, exclude_device], playlist_from_row)?
            .collect::<rusqlite::Result<Vec<_>>>()?;
        Ok((cursor, ChangeSet { tracks, playlists }))
    }

    /// The highest seq among versions not made by `device`: it grows exactly when
    /// `changes_since` would have something new for that device.
    pub fn latest_seq_from_others(&self, device: &str) -> Result<i64> {
        let v: Option<i64> = self.conn.query_row(
            "SELECT MAX(m) FROM (SELECT MAX(seq) AS m FROM tracks WHERE updated_by <> ?1
               UNION ALL SELECT MAX(seq) FROM playlists WHERE updated_by <> ?1)",
            [device],
            |r| r.get(0),
        )?;
        Ok(v.unwrap_or(0))
    }

    /// Merges remote records with the last-writer-wins rule.
    pub fn apply_remote(&self, changes: &ChangeSet, mode: SeqMode) -> Result<Applied> {
        let tx = self.conn.unchecked_transaction()?;
        let mut out = Applied::default();
        for r in &changes.tracks {
            self.observe(r.updated_at)?;
            let local = self.track(&r.id)?;
            let apply = merge::should_apply(
                local.as_ref().map(|l| (l.track.updated_at, l.track.updated_by.as_str())),
                (r.updated_at, &r.updated_by),
            );
            if !apply {
                continue;
            }
            let mut path = local.and_then(|l| l.path);
            if r.deleted
                && let Some(p) = path.take() {
                    out.removed_paths.push(p);
                }
            let seq = if mode == SeqMode::Bump { self.next_seq()? } else { 0 };
            self.write_track(r, path.as_deref(), seq)?;
            out.count += 1;
        }
        for r in &changes.playlists {
            self.observe(r.updated_at)?;
            let local = self.playlist(&r.id)?;
            let apply = merge::should_apply(
                local.as_ref().map(|l| (l.updated_at, l.updated_by.as_str())),
                (r.updated_at, &r.updated_by),
            );
            if !apply {
                continue;
            }
            let seq = if mode == SeqMode::Bump { self.next_seq()? } else { 0 };
            self.write_playlist(r, seq)?;
            out.count += 1;
        }
        tx.commit()?;
        Ok(out)
    }

    // ---------- peers ----------

    pub fn add_peer(&self, device_id: &str, name: &str, token_hash: &str) -> Result<()> {
        self.conn.execute(
            "INSERT INTO peers(device_id, name, token_hash, paired_at) VALUES(?1, ?2, ?3, ?4)
             ON CONFLICT(device_id) DO UPDATE SET name = excluded.name, token_hash = excluded.token_hash,
               paired_at = excluded.paired_at",
            params![device_id, name, token_hash, now_ms()],
        )?;
        Ok(())
    }

    pub fn peer_by_token_hash(&self, hash: &str) -> Result<Option<Peer>> {
        Ok(self
            .conn
            .query_row(
                "SELECT device_id, name, paired_at, last_sync FROM peers WHERE token_hash = ?1",
                [hash],
                |r| Ok(Peer { device_id: r.get(0)?, name: r.get(1)?, paired_at: r.get(2)?, last_sync: r.get(3)? }),
            )
            .optional()?)
    }

    pub fn peers(&self) -> Result<Vec<Peer>> {
        let mut st =
            self.conn.prepare("SELECT device_id, name, paired_at, last_sync FROM peers ORDER BY name")?;
        let v = st
            .query_map([], |r| {
                Ok(Peer { device_id: r.get(0)?, name: r.get(1)?, paired_at: r.get(2)?, last_sync: r.get(3)? })
            })?
            .collect::<rusqlite::Result<Vec<_>>>()?;
        Ok(v)
    }

    pub fn touch_peer(&self, device_id: &str) -> Result<()> {
        self.conn
            .execute("UPDATE peers SET last_sync = ?2 WHERE device_id = ?1", params![device_id, now_ms()])?;
        Ok(())
    }

    pub fn remove_peer(&self, device_id: &str) -> Result<()> {
        self.conn.execute("DELETE FROM peers WHERE device_id = ?1", [device_id])?;
        Ok(())
    }
}

pub fn default_device_name() -> String {
    std::env::var("COMPUTERNAME").unwrap_or_else(|_| "Desktop".into())
}

#[cfg(test)]
mod tests {
    use super::*;

    fn track(id: &str) -> Track {
        Track { id: id.into(), file_name: format!("{id}.mp3"), title: id.into(), ..Default::default() }
    }

    #[test]
    fn add_delete_and_tombstone_flow() {
        let db = Db::open_in_memory().unwrap();
        assert!(db.add_local_track(track("a"), "C:/a.mp3").unwrap());
        assert!(!db.add_local_track(track("a"), "C:/a2.mp3").unwrap(), "duplicate");
        let mut p = db.create_playlist("Mix", "").unwrap();
        p.track_ids = vec!["a".into()];
        db.save_playlist(&mut p).unwrap();

        assert_eq!(db.delete_track("a").unwrap().as_deref(), Some("C:/a.mp3"));
        assert!(db.tracks().unwrap().is_empty());
        assert!(db.playlist(&p.id).unwrap().unwrap().track_ids.is_empty());
        // Re-adding the same file revives the tombstone.
        assert!(db.add_local_track(track("a"), "C:/a.mp3").unwrap());
        assert_eq!(db.tracks().unwrap().len(), 1);
    }

    #[test]
    fn two_devices_converge() {
        let hub = Db::open_in_memory().unwrap();
        let phone = Db::open_in_memory().unwrap();
        hub.add_local_track(track("h"), "C:/h.mp3").unwrap();
        phone.add_local_track(track("p"), "/p.mp3").unwrap();
        let pl = phone.create_playlist("Phone list", "").unwrap();

        // phone pulls
        let (cursor, ch) = hub.changes_since(0, phone.device_id()).unwrap();
        assert_eq!(phone.apply_remote(&ch, SeqMode::Zero).unwrap().count, 1);
        // phone pushes everything with seq > 0
        let (_, mine) = phone.changes_since(0, "").unwrap();
        assert_eq!(mine.tracks.len(), 1, "remote-applied rows have seq 0 and are not pushed");
        assert_eq!(hub.apply_remote(&mine, SeqMode::Bump).unwrap().count, 2);
        // pushing again is a no-op
        assert_eq!(hub.apply_remote(&mine, SeqMode::Bump).unwrap().count, 0);
        let others = hub.latest_seq_from_others(phone.device_id()).unwrap();
        assert!(others > 0 && others < hub.max_seq().unwrap(), "the phone's own pushes don't count");
        assert_eq!(hub.tracks().unwrap().len(), 2);
        assert_eq!(phone.tracks().unwrap().len(), 2);
        assert!(hub.playlist(&pl.id).unwrap().is_some());
        // the phone's own records are not echoed back
        let (_, echo) = hub.changes_since(cursor, phone.device_id()).unwrap();
        assert!(echo.tracks.is_empty() && echo.playlists.is_empty());
        // the file the hub lacks
        assert_eq!(hub.missing_track_ids().unwrap(), vec!["p".to_string()]);

        // deletion on the hub reaches the phone and removes its file
        hub.delete_track("p").unwrap();
        assert!(hub.latest_seq_from_others(phone.device_id()).unwrap() > others);
        let (_, ch) = hub.changes_since(cursor, phone.device_id()).unwrap();
        let applied = phone.apply_remote(&ch, SeqMode::Zero).unwrap();
        assert_eq!(applied.removed_paths, vec!["/p.mp3".to_string()]);
        assert_eq!(phone.tracks().unwrap().len(), 1);
    }

    #[test]
    fn concurrent_playlist_rename_later_wins() {
        let hub = Db::open_in_memory().unwrap();
        let phone = Db::open_in_memory().unwrap();
        let p = hub.create_playlist("A", "").unwrap();
        let (_, ch) = hub.changes_since(0, "").unwrap();
        phone.apply_remote(&ch, SeqMode::Zero).unwrap();

        hub.edit_playlist(&p.id, |p| { p.name = "Hub name".into(); true }).unwrap();
        std::thread::sleep(std::time::Duration::from_millis(5));
        phone.edit_playlist(&p.id, |p| { p.name = "Phone name".into(); true }).unwrap();

        let (_, from_phone) = phone.changes_since(0, "").unwrap();
        hub.apply_remote(&from_phone, SeqMode::Bump).unwrap();
        let (_, from_hub) = hub.changes_since(0, phone.device_id()).unwrap();
        phone.apply_remote(&from_hub, SeqMode::Zero).unwrap();
        assert_eq!(hub.playlist(&p.id).unwrap().unwrap().name, "Phone name");
        assert_eq!(phone.playlist(&p.id).unwrap().unwrap().name, "Phone name");
    }
}
