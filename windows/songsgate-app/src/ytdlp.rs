//! YouTube downloads through yt-dlp. The app fetches the official yt-dlp.exe on first use
//! and can update it, since YouTube changes often break older versions.

use std::path::{Path, PathBuf};
use std::process::Stdio;

use anyhow::{Context, Result, anyhow, bail};
use tokio::io::{AsyncBufReadExt, BufReader};
use tokio::process::Command;

const DOWNLOAD_URL: &str = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe";
const CREATE_NO_WINDOW: u32 = 0x0800_0000;

#[derive(Clone, Debug)]
pub struct Entry {
    pub url: String,
    /// The video id. Downloaded files carry it in their name as "[id]".
    pub id: String,
    pub title: String,
    pub artist: String,
}

#[derive(Clone, Debug)]
pub struct Probe {
    pub title: String,
    pub is_playlist: bool,
    pub entries: Vec<Entry>,
}

#[derive(Clone)]
pub struct YtDlp {
    pub exe: PathBuf,
}

fn on_path(name: &str) -> bool {
    std::env::var_os("PATH")
        .map(|p| std::env::split_paths(&p).any(|d| d.join(format!("{name}.exe")).is_file()))
        .unwrap_or(false)
}

impl YtDlp {
    pub fn new(bin_dir: &Path) -> Self {
        YtDlp { exe: bin_dir.join("yt-dlp.exe") }
    }

    pub fn installed(&self) -> bool {
        self.exe.is_file()
    }

    pub async fn install(&self) -> Result<()> {
        if let Some(dir) = self.exe.parent() {
            tokio::fs::create_dir_all(dir).await?;
        }
        let bytes = reqwest::Client::builder()
            .user_agent("songs-gate")
            .build()?
            .get(DOWNLOAD_URL)
            .send()
            .await?
            .error_for_status()?
            .bytes()
            .await?;
        let tmp = self.exe.with_extension("exe.tmp");
        tokio::fs::write(&tmp, &bytes).await?;
        tokio::fs::rename(&tmp, &self.exe).await?;
        Ok(())
    }

    pub async fn ensure(&self) -> Result<()> {
        if !self.installed() {
            self.install().await.context("could not download yt-dlp")?;
        }
        Ok(())
    }

    fn command(&self) -> Command {
        let mut c = Command::new(&self.exe);
        c.creation_flags(CREATE_NO_WINDOW)
            .stdin(Stdio::null())
            .stdout(Stdio::piped())
            .stderr(Stdio::piped())
            .kill_on_drop(true);
        // Without this, yt-dlp writes titles and paths in the Windows code page when piped.
        c.args(["--encoding", "utf-8"]);
        // YouTube needs a JavaScript runtime. yt-dlp looks for Deno by itself; allow Node too.
        if on_path("node") && !on_path("deno") {
            c.args(["--js-runtimes", "node"]);
        }
        c
    }

    pub async fn version(&self) -> Option<String> {
        if !self.installed() {
            return None;
        }
        let out = self.command().arg("--version").output().await.ok()?;
        Some(String::from_utf8_lossy(&out.stdout).trim().to_string())
    }

    pub async fn update(&self) -> Result<String> {
        self.ensure().await?;
        let out = self.command().arg("-U").output().await?;
        let text = String::from_utf8_lossy(&out.stdout);
        Ok(text.lines().last().unwrap_or("").trim().to_string())
    }

    /// Looks a link up without downloading: one video, or a playlist's entries.
    pub async fn probe(&self, url: &str) -> Result<Probe> {
        self.ensure().await?;
        let out = self.command().args(["-J", "--flat-playlist", "--no-warnings", url]).output().await?;
        if !out.status.success() {
            bail!("{}", last_error(&out.stderr));
        }
        let v: serde_json::Value = serde_json::from_slice(&out.stdout).context("unexpected yt-dlp output")?;
        Ok(parse_probe(&v, url))
    }

    /// Downloads one video's audio into `dir` and returns the file. `progress` gets 0..1.
    pub async fn download(&self, url: &str, dir: &Path, progress: impl Fn(f32)) -> Result<PathBuf> {
        self.ensure().await?;
        tokio::fs::create_dir_all(dir).await?;
        let template = dir.join("%(title).120B [%(id)s].%(ext)s");
        let mut c = self.command();
        c.args(["-f", "bestaudio[ext=m4a]/bestaudio/best", "--no-playlist", "--newline", "--color", "never"])
            .args(["--progress", "--progress-template", "download:[sg] %(progress._percent_str)s"])
            .args(["--print", "after_move:filepath", "--no-warnings", "-o"])
            .arg(&template);
        if on_path("ffmpeg") {
            // With ffmpeg: keep audio only as m4a, with tags and cover art inside the file.
            c.args(["-x", "--audio-format", "m4a", "--embed-metadata", "--embed-thumbnail"])
                .args(["--convert-thumbnails", "jpg"]);
        }
        c.arg(url);
        let mut child = c.spawn().context("could not start yt-dlp")?;
        let stdout = child.stdout.take().unwrap();
        let stderr = child.stderr.take().unwrap();
        let err_task = tokio::spawn(async move {
            let mut lines = BufReader::new(stderr).split(b'\n');
            let mut all = Vec::new();
            while let Ok(Some(l)) = lines.next_segment().await {
                all.push(String::from_utf8_lossy(&l).into_owned());
            }
            all
        });
        let mut lines = BufReader::new(stdout).split(b'\n');
        let mut file = None;
        while let Some(raw) = lines.next_segment().await? {
            let line = String::from_utf8_lossy(&raw);
            let line = line.trim();
            if let Some(p) = line.strip_prefix("[sg]") {
                if let Ok(v) = p.trim().trim_end_matches('%').trim().parse::<f32>() {
                    progress((v / 100.0).clamp(0.0, 1.0));
                }
            } else if !line.is_empty() && Path::new(line).is_file() {
                file = Some(PathBuf::from(line));
            }
        }
        let status = child.wait().await?;
        let errs = err_task.await.unwrap_or_default();
        match file {
            Some(f) if status.success() => Ok(f),
            _ => Err(anyhow!("{}", last_error(errs.join("\n").as_bytes()))),
        }
    }
}

fn last_error(stderr: &[u8]) -> String {
    let text = String::from_utf8_lossy(stderr);
    text.lines()
        .rev()
        .find(|l| l.contains("ERROR"))
        .or_else(|| text.lines().rev().find(|l| !l.trim().is_empty()))
        .map(|l| l.trim().trim_start_matches("ERROR:").trim().to_string())
        .unwrap_or_else(|| "yt-dlp failed".into())
}

fn str_field(v: &serde_json::Value, keys: &[&str]) -> String {
    keys.iter().find_map(|k| v[*k].as_str().filter(|s| !s.is_empty())).unwrap_or("").to_string()
}

pub fn parse_probe(v: &serde_json::Value, url: &str) -> Probe {
    let title = str_field(v, &["title", "id"]);
    if v["_type"].as_str() == Some("playlist") {
        let entries = v["entries"]
            .as_array()
            .map(|a| a.as_slice())
            .unwrap_or_default()
            .iter()
            .filter_map(|e| {
                let t = str_field(e, &["title"]);
                if t == "[Private video]" || t == "[Deleted video]" {
                    return None;
                }
                let id = str_field(e, &["id"]);
                let mut u = str_field(e, &["url", "webpage_url"]);
                if !u.starts_with("http") {
                    if id.is_empty() {
                        return None;
                    }
                    u = format!("https://www.youtube.com/watch?v={id}");
                }
                Some(Entry { url: u, id, title: if t.is_empty() { "Untitled".into() } else { t }, artist: str_field(e, &["channel", "uploader"]) })
            })
            .collect();
        Probe { title, is_playlist: true, entries }
    } else {
        let u = str_field(v, &["webpage_url", "original_url"]);
        Probe {
            title: title.clone(),
            is_playlist: false,
            entries: vec![Entry {
                url: if u.is_empty() { url.to_string() } else { u },
                id: str_field(v, &["id"]),
                title,
                artist: str_field(v, &["artist", "channel", "uploader"]),
            }],
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use serde_json::json;

    #[test]
    fn parses_playlists_and_videos() {
        let p = parse_probe(
            &json!({"_type":"playlist","title":"Mix","entries":[
                {"id":"a1","url":"https://www.youtube.com/watch?v=a1","title":"One","channel":"Band"},
                {"id":"b2","title":"[Private video]"},
                {"id":"c3","title":"Three","uploader":"Up"}
            ]}),
            "https://youtube.com/playlist?list=x",
        );
        assert!(p.is_playlist);
        assert_eq!(p.title, "Mix");
        assert_eq!(p.entries.len(), 2);
        assert_eq!(p.entries[1].url, "https://www.youtube.com/watch?v=c3");
        assert_eq!(p.entries[1].artist, "Up");
        assert_eq!(p.entries[0].id, "a1");

        let v = parse_probe(&json!({"id":"z","title":"Song","channel":"Ch","webpage_url":"https://www.youtube.com/watch?v=z"}), "u");
        assert!(!v.is_playlist);
        assert_eq!(v.entries[0].title, "Song");
        assert_eq!(v.entries[0].artist, "Ch");
        assert_eq!(v.entries[0].id, "z");
    }
}
