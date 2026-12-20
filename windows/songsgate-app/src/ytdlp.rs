//! YouTube downloads through yt-dlp. The app fetches the official yt-dlp.exe on first use
//! and can update it, since YouTube changes often break older versions.

use std::path::{Path, PathBuf};
use std::process::Stdio;

use anyhow::{Context, Result, anyhow, bail};
use songsgate_core::youtube::{self, Choice, Details, Hit};
use tokio::io::{AsyncBufReadExt, AsyncWriteExt, BufReader};
use tokio::process::Command;

const DOWNLOAD_URL: &str = "https://github.com/yt-dlp/yt-dlp/releases/latest/download/yt-dlp.exe";
/// yt-dlp's own ffmpeg build. The "shared" one is the smallest download (about 90 MB) that can encode mp3.
const FFMPEG_URL: &str =
    "https://github.com/yt-dlp/FFmpeg-Builds/releases/latest/download/ffmpeg-master-latest-win64-gpl-shared.zip";
const SEARCH_RESULTS: usize = 20;
/// How many songs of the YouTube Music mix For you shows.
const RECOMMENDED_RESULTS: usize = 40;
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
    /// File types and qualities to offer: with sizes for one video, general ones for a playlist.
    pub choices: Vec<Choice>,
}

#[derive(Clone)]
pub struct YtDlp {
    pub exe: PathBuf,
    ffmpeg_dir: PathBuf,
}

fn on_path(name: &str) -> bool {
    std::env::var_os("PATH")
        .map(|p| std::env::split_paths(&p).any(|d| d.join(format!("{name}.exe")).is_file()))
        .unwrap_or(false)
}

impl YtDlp {
    pub fn new(bin_dir: &Path) -> Self {
        YtDlp { exe: bin_dir.join("yt-dlp.exe"), ffmpeg_dir: bin_dir.join("ffmpeg") }
    }

    fn own_ffmpeg(&self) -> bool {
        self.ffmpeg_dir.join("ffmpeg.exe").is_file()
    }

    pub fn has_ffmpeg(&self) -> bool {
        self.own_ffmpeg() || on_path("ffmpeg")
    }

    /// Fetches ffmpeg, which merging video with audio and converting to mp3 need. `progress` gets 0..1.
    pub async fn ensure_ffmpeg(&self, progress: impl Fn(f32)) -> Result<()> {
        if self.has_ffmpeg() {
            return Ok(());
        }
        let parent = self.ffmpeg_dir.parent().context("no bin folder")?.to_path_buf();
        tokio::fs::create_dir_all(&parent).await?;
        let zip_path = parent.join("ffmpeg.zip.part");
        let mut resp = http()?.get(FFMPEG_URL).send().await?.error_for_status()?;
        let total = resp.content_length().unwrap_or(0);
        let mut file = tokio::fs::File::create(&zip_path).await?;
        let mut done = 0u64;
        while let Some(chunk) = resp.chunk().await? {
            file.write_all(&chunk).await?;
            done += chunk.len() as u64;
            if total > 0 {
                progress(done as f32 / total as f32);
            }
        }
        file.flush().await?;
        drop(file);
        let dir = self.ffmpeg_dir.clone();
        let zp = zip_path.clone();
        tokio::task::spawn_blocking(move || extract_ffmpeg(&zp, &dir)).await??;
        let _ = tokio::fs::remove_file(&zip_path).await;
        Ok(())
    }

    pub fn installed(&self) -> bool {
        self.exe.is_file()
    }

    pub async fn install(&self) -> Result<()> {
        if let Some(dir) = self.exe.parent() {
            tokio::fs::create_dir_all(dir).await?;
        }
        let bytes = http()?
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
        if self.own_ffmpeg() {
            c.arg("--ffmpeg-location").arg(&self.ffmpeg_dir);
        }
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

    /// Looks a link up without downloading: one video, or a playlist's entries. `cookies` opens
    /// the account's private playlists (Watch later, Liked videos); yt-dlp saves back any it changes.
    pub async fn probe(&self, url: &str, cookies: Option<&Path>) -> Result<Probe> {
        self.ensure().await?;
        let mut c = self.command();
        c.args(["-J", "--flat-playlist", "--no-warnings"]);
        if let Some(file) = cookies {
            c.arg("--cookies").arg(file);
        }
        let out = c.arg(url).output().await?;
        if !out.status.success() {
            bail!("{}", last_error(&out.stderr));
        }
        let v: serde_json::Value = serde_json::from_slice(&out.stdout).context("unexpected yt-dlp output")?;
        Ok(parse_probe(&v, url))
    }

    /// Searches YouTube for videos.
    pub async fn search(&self, query: &str) -> Result<Vec<Hit>> {
        self.ensure().await?;
        let out = self
            .command()
            .args(["-J", "--flat-playlist", "--no-warnings"])
            .arg(format!("ytsearch{SEARCH_RESULTS}:{query}"))
            .output()
            .await?;
        if !out.status.success() {
            bail!("{}", last_error(&out.stderr));
        }
        let v: serde_json::Value = serde_json::from_slice(&out.stdout).context("unexpected yt-dlp output")?;
        Ok(youtube::parse_search(&v))
    }

    /// Songs YouTube Music picked for the signed-in user. yt-dlp also saves back any cookies YouTube changes.
    pub async fn recommended(&self, cookies: &Path) -> Result<Vec<Hit>> {
        self.ensure().await?;
        let out = self
            .command()
            .args(["-J", "--flat-playlist", "--no-warnings", "-I", &format!("1:{RECOMMENDED_RESULTS}"), "--cookies"])
            .arg(cookies)
            .arg(youtube::RECOMMENDED_FEED)
            .output()
            .await?;
        if !out.status.success() {
            bail!("{}", last_error(&out.stderr));
        }
        let v: serde_json::Value = serde_json::from_slice(&out.stdout).context("unexpected yt-dlp output")?;
        Ok(youtube::parse_recommended(&v))
    }

    /// The signed-in user's playlists, after Liked music. yt-dlp also saves back any cookies YouTube changes.
    pub async fn account_playlists(&self, cookies: &Path) -> Result<Vec<Hit>> {
        self.ensure().await?;
        let out = self
            .command()
            .args(["-J", "--flat-playlist", "--no-warnings", "--cookies"])
            .arg(cookies)
            .arg(youtube::ACCOUNT_PLAYLISTS)
            .output()
            .await?;
        if !out.status.success() {
            bail!("{}", last_error(&out.stderr));
        }
        let v: serde_json::Value = serde_json::from_slice(&out.stdout).context("unexpected yt-dlp output")?;
        Ok(youtube::parse_account_playlists(&v))
    }

    /// Looks up the channel, views and length of `urls`, calling `found` as each one comes in.
    pub async fn details(&self, urls: &[String], found: impl Fn(Details)) -> Result<()> {
        let mut c = self.command();
        c.args(["--skip-download", "--ignore-no-formats-error", "--no-warnings", "-O", youtube::DETAILS_TEMPLATE]).args(urls);
        let mut child = c.spawn().context("could not start yt-dlp")?;
        let mut lines = BufReader::new(child.stdout.take().unwrap()).split(b'\n');
        while let Some(raw) = lines.next_segment().await? {
            if let Some(d) = youtube::parse_details(&String::from_utf8_lossy(&raw)) {
                found(d);
            }
        }
        child.wait().await?;
        Ok(())
    }

    /// Downloads one video into `dir` as `choice` says and returns the file. `progress` gets 0..1.
    pub async fn download(&self, url: &str, dir: &Path, choice: &Choice, progress: impl Fn(f32)) -> Result<PathBuf> {
        self.ensure().await?;
        tokio::fs::create_dir_all(dir).await?;
        let template = dir.join("%(title).120B [%(id)s].%(ext)s");
        let mut c = self.command();
        c.args(["-f", choice.format.as_str(), "--no-playlist", "--newline", "--color", "never"])
            .args(&choice.args)
            .args(["--progress", "--progress-template", "download:[sg] %(progress._percent_str)s"])
            .args(["--print", "after_move:filepath", "--no-warnings", "-o"])
            .arg(&template);
        if self.has_ffmpeg() {
            c.args(ffmpeg_extras(choice));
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

fn http() -> Result<reqwest::Client> {
    Ok(reqwest::Client::builder().user_agent("songs-gate").build()?)
}

/// Downloads `url` (a thumbnail).
pub async fn fetch(url: &str) -> Result<Vec<u8>> {
    Ok(http()?.get(url).send().await?.error_for_status()?.bytes().await?.to_vec())
}

/// Saves `url` (a thumbnail) to `dest`.
pub async fn fetch_to(url: &str, dest: &Path) -> Result<()> {
    let bytes = fetch(url).await?;
    let tmp = dest.with_extension("part");
    tokio::fs::write(&tmp, &bytes).await?;
    tokio::fs::rename(&tmp, dest).await?;
    Ok(())
}

/// What ffmpeg adds when it is there: tags, and cover art where the format can hold it.
fn ffmpeg_extras(choice: &Choice) -> Vec<&'static str> {
    let mut a = vec![];
    if !choice.video && choice.ext == "m4a" {
        // Keeps audio only, even when the fallback format was a video.
        a.extend(["-x", "--audio-format", "m4a"]);
    }
    a.push("--embed-metadata");
    if ["m4a", "mp3", "mp4"].contains(&choice.ext.as_str()) {
        a.extend(["--embed-thumbnail", "--convert-thumbnails", "jpg"]);
    }
    a
}

/// Unpacks the programs and libraries from the build's bin folder into `dir`.
fn extract_ffmpeg(zip_path: &Path, dir: &Path) -> Result<()> {
    let tmp = dir.with_extension("tmp");
    let _ = std::fs::remove_dir_all(&tmp);
    std::fs::create_dir_all(&tmp)?;
    let mut zip = zip::ZipArchive::new(std::fs::File::open(zip_path)?)?;
    for i in 0..zip.len() {
        let mut entry = zip.by_index(i)?;
        let name = entry.name()?.replace('\\', "/");
        let Some(file) = name.split("/bin/").nth(1).filter(|f| !f.is_empty() && !f.contains('/')) else { continue };
        if file.eq_ignore_ascii_case("ffplay.exe") {
            continue;
        }
        let mut out = std::fs::File::create(tmp.join(file))?;
        std::io::copy(&mut entry, &mut out)?;
    }
    if !tmp.join("ffmpeg.exe").is_file() {
        bail!("the ffmpeg download had no ffmpeg.exe");
    }
    let _ = std::fs::remove_dir_all(dir);
    std::fs::rename(&tmp, dir)?;
    Ok(())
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
                // YouTube Music playlists (Liked music) list music.youtube.com links, which
                // yt-dlp only reaches by redirecting.
                if !u.starts_with("http") || (u.contains("music.youtube.com/") && !id.is_empty()) {
                    if id.is_empty() {
                        return None;
                    }
                    u = format!("https://www.youtube.com/watch?v={id}");
                }
                Some(Entry { url: u, id, title: if t.is_empty() { "Untitled".into() } else { t }, artist: str_field(e, &["channel", "uploader"]) })
            })
            .collect();
        Probe { title, is_playlist: true, entries, choices: youtube::playlist_presets() }
    } else {
        let u = str_field(v, &["webpage_url", "original_url"]);
        Probe {
            title: title.clone(),
            is_playlist: false,
            choices: youtube::video_choices_from(v),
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
                {"id":"c3","title":"Three","uploader":"Up"},
                {"id":"d4","url":"https://music.youtube.com/watch?v=d4","title":"Four"}
            ]}),
            "https://youtube.com/playlist?list=x",
        );
        assert!(p.is_playlist);
        assert_eq!(p.title, "Mix");
        assert_eq!(p.entries.len(), 3);
        assert_eq!(p.entries[2].url, "https://www.youtube.com/watch?v=d4");
        assert_eq!(p.entries[1].url, "https://www.youtube.com/watch?v=c3");
        assert_eq!(p.entries[1].artist, "Up");
        assert_eq!(p.entries[0].id, "a1");

        let v = parse_probe(&json!({"id":"z","title":"Song","channel":"Ch","webpage_url":"https://www.youtube.com/watch?v=z"}), "u");
        assert!(!v.is_playlist);
        assert_eq!(v.entries[0].title, "Song");
        assert_eq!(v.entries[0].artist, "Ch");
        assert_eq!(v.entries[0].id, "z");
        assert_eq!(v.choices, vec![Choice::default_audio()]);
        assert_eq!(p.choices, youtube::playlist_presets());
    }

    #[test]
    fn adds_cover_art_only_where_it_fits() {
        let mut c = Choice::default_audio();
        assert!(ffmpeg_extras(&c).contains(&"-x"));
        assert!(ffmpeg_extras(&c).contains(&"--embed-thumbnail"));
        c.ext = "webm".into();
        assert!(!ffmpeg_extras(&c).contains(&"--embed-thumbnail"));
        c.video = true;
        c.ext = "mp4".into();
        assert!(!ffmpeg_extras(&c).contains(&"-x"));
        assert!(ffmpeg_extras(&c).contains(&"--embed-thumbnail"));
    }
}
