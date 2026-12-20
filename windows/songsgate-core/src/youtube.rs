//! Reading yt-dlp's JSON: search results and the file types and qualities a video can be saved in.
//! The Android app does the same in `yt/Formats.kt`; both run `docs/test-vectors/youtube.json`.

use serde_json::Value;

/// One way to save a video: what to pass to yt-dlp and what comes out.
#[derive(Clone, Debug, PartialEq)]
pub struct Choice {
    pub label: String,
    pub video: bool,
    /// The extension of the saved file.
    pub ext: String,
    /// Bytes, when yt-dlp knows or it can be worked out from the bitrate.
    pub size: Option<u64>,
    /// The size is an estimate.
    pub approx: bool,
    /// yt-dlp's `-f` value.
    pub format: String,
    /// Always passed to yt-dlp.
    pub args: Vec<String>,
    /// Merging or converting needs ffmpeg.
    pub needs_ffmpeg: bool,
}

const MP3_RATES: [u64; 3] = [320, 192, 128];
const PRESET_HEIGHTS: [u32; 4] = [1080, 720, 480, 360];

fn args(a: &[&str]) -> Vec<String> {
    a.iter().map(|s| s.to_string()).collect()
}

impl Choice {
    /// Best audio as m4a: what downloads use when no choice was made, since m4a plays on both devices.
    pub fn default_audio() -> Choice {
        Choice {
            label: "M4A · best quality".into(),
            video: false,
            ext: "m4a".into(),
            size: None,
            approx: false,
            format: "bestaudio[ext=m4a]/bestaudio/best".into(),
            args: vec![],
            needs_ffmpeg: false,
        }
    }

    fn mp3(kbps: u64, duration: Option<f64>) -> Choice {
        Choice {
            label: format!("MP3 · {kbps} kbps"),
            video: false,
            ext: "mp3".into(),
            size: duration.map(|d| (kbps as f64 * 125.0 * d).round() as u64),
            approx: true,
            format: "bestaudio".into(),
            args: args(&["-x", "--audio-format", "mp3", "--audio-quality", &format!("{kbps}K")]),
            needs_ffmpeg: true,
        }
    }

    /// The size as people read it, e.g. "≈ 41.2 MB".
    pub fn size_text(&self) -> String {
        match self.size {
            Some(s) if self.approx => format!("≈ {}", fmt_size(s)),
            Some(s) => fmt_size(s),
            None => "size varies".into(),
        }
    }
}

/// Choices without sizes, for a whole playlist.
pub fn playlist_presets() -> Vec<Choice> {
    let mut v = vec![Choice::default_audio()];
    v.extend(MP3_RATES.iter().map(|&k| Choice::mp3(k, None)));
    v.push(Choice {
        label: "Opus · best quality".into(),
        video: false,
        ext: "webm".into(),
        size: None,
        approx: false,
        format: "bestaudio[acodec=opus]/bestaudio".into(),
        args: vec![],
        needs_ffmpeg: false,
    });
    for h in PRESET_HEIGHTS {
        v.push(Choice {
            label: format!("MP4 · up to {h}p"),
            video: true,
            ext: "mp4".into(),
            size: None,
            approx: false,
            format: format!("bv*[ext=mp4][vcodec^=avc1][height<={h}]+ba[ext=m4a]/b[ext=mp4][height<={h}]/b[height<={h}]"),
            args: args(&["--merge-output-format", "mp4"]),
            needs_ffmpeg: true,
        });
    }
    for h in [1080, 720] {
        v.push(Choice {
            label: format!("WebM · up to {h}p"),
            video: true,
            ext: "webm".into(),
            size: None,
            approx: false,
            format: format!("bv*[ext=webm][height<={h}]+ba[ext=webm]/b[ext=webm][height<={h}]/b[height<={h}]"),
            args: args(&["--merge-output-format", "webm"]),
            needs_ffmpeg: true,
        });
    }
    v
}

fn s<'a>(f: &'a Value, k: &str) -> &'a str {
    f[k].as_str().unwrap_or("")
}

fn has(f: &Value, k: &str) -> bool {
    let c = s(f, k);
    !c.is_empty() && c != "none"
}

/// Bytes and whether that is an estimate.
fn size_of(f: &Value, duration: Option<f64>) -> Option<(u64, bool)> {
    if let Some(n) = f["filesize"].as_f64().filter(|n| *n > 0.0) {
        return Some((n as u64, false));
    }
    if let Some(n) = f["filesize_approx"].as_f64().filter(|n| *n > 0.0) {
        return Some((n as u64, true));
    }
    let kbps = f["tbr"].as_f64().or_else(|| f["abr"].as_f64())?;
    Some(((kbps * 125.0 * duration?).round() as u64, true))
}

fn add(a: Option<(u64, bool)>, b: Option<(u64, bool)>) -> Option<(u64, bool)> {
    match (a, b) {
        (Some((x, p)), Some((y, q))) => Some((x + y, p || q)),
        _ => None,
    }
}

fn rank(f: &Value, duration: Option<f64>) -> f64 {
    f["abr"].as_f64().or_else(|| f["tbr"].as_f64()).unwrap_or(0.0) * 1e9
        + size_of(f, duration).map(|s| s.0 as f64).unwrap_or(0.0) / 1e6
}

/// Audio-only formats with the given codec, best first, one per bitrate.
fn audio_formats<'a>(formats: &'a [Value], codec: &str, duration: Option<f64>) -> Vec<&'a Value> {
    let mut v: Vec<&Value> = formats
        .iter()
        .filter(|f| !has(f, "vcodec") && s(f, "acodec").starts_with(codec) && !s(f, "format_id").contains("drc"))
        .collect();
    v.sort_by(|a, b| rank(b, duration).total_cmp(&rank(a, duration)));
    let mut seen = vec![];
    v.retain(|f| {
        let k = f["abr"].as_f64().unwrap_or(0.0).round() as i64;
        let fresh = !seen.contains(&k);
        seen.push(k);
        fresh
    });
    v
}

fn video_choices(formats: &[Value], duration: Option<f64>, ext: &str, name: &str, codecs: &[&str], audio: Option<&Value>) -> Vec<Choice> {
    let candidates: Vec<&Value> = formats
        .iter()
        .filter(|f| s(f, "ext") == ext && codecs.iter().any(|c| s(f, "vcodec").starts_with(c)) && f["height"].as_u64().is_some())
        .collect();
    let mut heights: Vec<u64> = candidates.iter().filter_map(|f| f["height"].as_u64()).collect();
    heights.sort_unstable_by(|a, b| b.cmp(a));
    heights.dedup();
    heights
        .into_iter()
        .filter_map(|h| {
            let at: Vec<&Value> = candidates.iter().copied().filter(|f| f["height"].as_u64() == Some(h)).collect();
            fn best(list: Vec<&Value>, duration: Option<f64>) -> Option<&Value> {
                list.into_iter().max_by(|a, b| rank(a, duration).total_cmp(&rank(b, duration)))
            }
            // A format with sound needs no merging, so it works without ffmpeg.
            if let Some(f) = best(at.iter().copied().filter(|f| has(f, "acodec")).collect(), duration) {
                let size = size_of(f, duration);
                return Some(Choice {
                    label: format!("{name} · {h}p"),
                    video: true,
                    ext: ext.into(),
                    size: size.map(|s| s.0),
                    approx: size.is_some_and(|s| s.1),
                    format: s(f, "format_id").into(),
                    args: vec![],
                    needs_ffmpeg: false,
                });
            }
            let f = best(at, duration)?;
            let (fmt, size) = match audio {
                Some(a) => (format!("{}+{}", s(f, "format_id"), s(a, "format_id")), add(size_of(f, duration), size_of(a, duration))),
                None => (format!("{}+bestaudio", s(f, "format_id")), None),
            };
            Some(Choice {
                label: format!("{name} · {h}p"),
                video: true,
                ext: ext.into(),
                size: size.map(|s| s.0),
                approx: size.is_some_and(|s| s.1),
                format: fmt,
                args: args(&["--merge-output-format", ext]),
                needs_ffmpeg: true,
            })
        })
        .collect()
}

/// The file types and qualities offered for one video, from `yt-dlp -J`: audio first, then video.
pub fn video_choices_from(v: &Value) -> Vec<Choice> {
    let duration = v["duration"].as_f64();
    let empty = vec![];
    let formats: Vec<Value> = v["formats"]
        .as_array()
        .unwrap_or(&empty)
        .iter()
        .filter(|f| {
            let p = s(f, "protocol");
            !p.starts_with("m3u8") && p != "mhtml" && !s(f, "format_id").is_empty()
        })
        .cloned()
        .collect();
    let m4a = audio_formats(&formats, "mp4a", duration);
    let opus = audio_formats(&formats, "opus", duration);
    let audio_choice = |f: &Value, name: &str| {
        let size = size_of(f, duration);
        Choice {
            label: format!("{name} · {} kbps", f["abr"].as_f64().unwrap_or(0.0).round() as i64),
            video: false,
            ext: s(f, "ext").into(),
            size: size.map(|s| s.0),
            approx: size.is_some_and(|s| s.1),
            format: s(f, "format_id").into(),
            args: vec![],
            needs_ffmpeg: false,
        }
    };
    if formats.is_empty() {
        return vec![Choice::default_audio()];
    }
    let mut out: Vec<Choice> = m4a.iter().map(|f| audio_choice(f, "M4A")).collect();
    out.extend(MP3_RATES.iter().map(|&k| Choice::mp3(k, duration)));
    out.extend(opus.iter().map(|f| audio_choice(f, "Opus")));
    out.extend(video_choices(&formats, duration, "mp4", "MP4", &["avc1"], m4a.first().copied()));
    out.extend(video_choices(&formats, duration, "webm", "WebM", &["vp9", "vp09"], opus.first().copied()));
    out
}

/// A video found by a search.
#[derive(Clone, Debug, PartialEq)]
pub struct Hit {
    pub id: String,
    pub url: String,
    pub title: String,
    pub channel: String,
    /// Views and length, e.g. "1.5M views · 3:33".
    pub info: String,
    pub thumbnail: String,
    pub views: Option<u64>,
    pub duration: Option<f64>,
}

/// What `yt-dlp -O` prints per video to fill in a search result or a recommendation: flat
/// searches no longer carry the channel or the views, and YouTube Music mixes not even the length.
pub const DETAILS_TEMPLATE: &str = "%(id)s\t%(channel,uploader|)s\t%(view_count|)s\t%(duration|)s";

/// What a details lookup found about one video.
#[derive(Clone, Debug, PartialEq)]
pub struct Details {
    pub id: String,
    pub channel: String,
    pub views: Option<u64>,
    pub duration: Option<f64>,
}

/// The details in one line printed with [`DETAILS_TEMPLATE`].
pub fn parse_details(line: &str) -> Option<Details> {
    let mut p = line.trim_end_matches(['\r', '\n']).split('\t');
    let id = p.next()?.trim();
    let channel = p.next()?.trim();
    let views = p.next()?.trim().parse().ok();
    let duration = p.next().and_then(|d| d.trim().parse().ok());
    if id.is_empty() {
        return None;
    }
    let channel = if channel == "NA" { "" } else { channel };
    Some(Details { id: id.to_string(), channel: channel.to_string(), views, duration })
}

fn info_text(views: Option<u64>, duration: Option<f64>) -> String {
    let mut info = vec![];
    if let Some(n) = views {
        info.push(fmt_views(n));
    }
    if let Some(d) = duration.filter(|d| *d > 0.0) {
        info.push(fmt_duration(d));
    }
    info.join(" · ")
}

impl Hit {
    /// Adds what a details lookup found, keeping what the search already had.
    pub fn add_details(&mut self, d: &Details) {
        if !d.channel.is_empty() {
            self.channel = d.channel.clone();
        }
        if d.views.is_some() {
            self.views = d.views;
        }
        if d.duration.is_some() {
            self.duration = d.duration;
        }
        self.info = info_text(self.views, self.duration);
    }
}

/// Videos from `yt-dlp -J --flat-playlist "ytsearchN:…"`.
pub fn parse_search(v: &Value) -> Vec<Hit> {
    let empty = vec![];
    v["entries"]
        .as_array()
        .unwrap_or(&empty)
        .iter()
        .filter_map(|e| {
            let id = s(e, "id");
            let title = s(e, "title");
            let url = s(e, "url");
            if id.is_empty() || title == "[Private video]" || title == "[Deleted video]" {
                return None;
            }
            // Searches can also return channels and playlists.
            if s(e, "ie_key") == "YoutubeTab" || url.contains("/channel/") || url.contains("/playlist") {
                return None;
            }
            let url = if url.starts_with("http") { url.to_string() } else { format!("https://www.youtube.com/watch?v={id}") };
            let thumbnail = if id.len() == 11 && url.contains("youtube.com/") {
                // A small JPEG that always exists; the listed ones are often WebP.
                format!("https://i.ytimg.com/vi/{id}/mqdefault.jpg")
            } else {
                e["thumbnails"].as_array().and_then(|t| t.last()).map(|t| s(t, "url").to_string()).unwrap_or_default()
            };
            let views = e["view_count"].as_u64();
            let duration = e["duration"].as_f64();
            let channel = ["channel", "uploader"].iter().map(|k| s(e, k)).find(|c| !c.is_empty()).unwrap_or("");
            Some(Hit {
                id: id.into(),
                url,
                title: if title.is_empty() { "Untitled".into() } else { title.into() },
                channel: channel.into(),
                info: info_text(views, duration),
                thumbnail,
                views,
                duration,
            })
        })
        .collect()
}

/// Songs from the recommendations mix ([`RECOMMENDED_FEED`]). yt-dlp gives each one a
/// music.youtube.com/shorts/ link although they are full songs, so they get a normal watch link.
pub fn parse_recommended(v: &Value) -> Vec<Hit> {
    let mut hits = parse_search(v);
    for h in &mut hits {
        h.url = format!("https://www.youtube.com/watch?v={}", h.id);
        h.thumbnail = format!("https://i.ytimg.com/vi/{}/mqdefault.jpg", h.id);
    }
    hits
}

/// The signed-in user's playlists page: Watch later, Liked videos, their own playlists and the
/// ones they saved. Reading it, and opening the private ones, needs the account's cookies.
pub const ACCOUNT_PLAYLISTS: &str = "https://www.youtube.com/feed/playlists";

/// YouTube Music's Liked music, which the playlists page leaves out.
pub const LIKED_MUSIC_URL: &str = "https://music.youtube.com/playlist?list=LM";

/// What the playlists page shows instead of an owner on the user's own playlists.
const OWN_PLAYLIST_MARK: &str = "View full playlist";

/// Saved Shorts: clips, not songs.
const SAVED_SHORTS: &str = "YS";

/// The user's playlists from `yt-dlp -J --flat-playlist` of [`ACCOUNT_PLAYLISTS`], after Liked
/// music. Each is a [`Hit`] whose channel is the owner, or "Yours".
pub fn parse_account_playlists(v: &Value) -> Vec<Hit> {
    let liked = Hit {
        id: "LM".into(),
        url: LIKED_MUSIC_URL.into(),
        title: "Liked music".into(),
        channel: "YouTube Music".into(),
        info: String::new(),
        thumbnail: String::new(),
        views: None,
        duration: None,
    };
    let empty = vec![];
    let found = v["entries"].as_array().unwrap_or(&empty).iter().filter_map(|e| {
        let id = s(e, "id");
        let url = s(e, "url");
        if id.is_empty() || id == SAVED_SHORTS || !url.contains("list=") {
            return None;
        }
        let owner = s(e, "channel");
        Some(Hit {
            id: id.into(),
            url: url.into(),
            title: if s(e, "title").is_empty() { "Untitled".into() } else { s(e, "title").into() },
            channel: if owner.is_empty() || owner == OWN_PLAYLIST_MARK { "Yours".into() } else { owner.into() },
            info: String::new(),
            // The largest is listed last.
            thumbnail: e["thumbnails"].as_array().and_then(|t| t.last()).map(|t| s(t, "url").to_string()).unwrap_or_default(),
            views: None,
            duration: None,
        })
    });
    std::iter::once(liked).chain(found).collect()
}

pub fn fmt_size(bytes: u64) -> String {
    const MB: f64 = 1024.0 * 1024.0;
    let b = bytes as f64;
    if b < MB {
        format!("{:.0} KB", b / 1024.0)
    } else if b < 1024.0 * MB {
        format!("{:.1} MB", b / MB)
    } else {
        format!("{:.2} GB", b / (1024.0 * MB))
    }
}

/// "1 view", "999 views", "1.2K views", "12K views", "1.5M views". Rounds down, like YouTube.
pub fn fmt_views(n: u64) -> String {
    if n == 1 {
        return "1 view".into();
    }
    let (unit, suffix) = match n {
        0..=999 => return format!("{n} views"),
        1_000..=999_999 => (1_000, "K"),
        1_000_000..=999_999_999 => (1_000_000, "M"),
        _ => (1_000_000_000, "B"),
    };
    let tenths = n * 10 / unit;
    if tenths < 100 && !tenths.is_multiple_of(10) {
        format!("{}.{}{suffix} views", tenths / 10, tenths % 10)
    } else {
        format!("{}{suffix} views", tenths / 10)
    }
}

pub fn fmt_duration(secs: f64) -> String {
    let s = secs.round() as u64;
    if s >= 3600 { format!("{}:{:02}:{:02}", s / 3600, (s / 60) % 60, s % 60) } else { format!("{}:{:02}", s / 60, s % 60) }
}

/// The video id of a downloaded file, from the "[id]" that ends its name.
pub fn file_video_id(file_name: &str) -> Option<&str> {
    let stem = file_name.rsplit_once('.').map_or(file_name, |(s, _)| s);
    let id = stem.strip_suffix(']')?.rsplit_once('[')?.1;
    (id.len() == 11 && id.chars().all(|c| c.is_ascii_alphanumeric() || c == '-' || c == '_')).then_some(id)
}

/// A medium-size thumbnail of a video, for downloads saved without cover art.
pub fn thumbnail_url(video_id: &str) -> String {
    format!("https://i.ytimg.com/vi/{video_id}/mqdefault.jpg")
}

/// Google's sign-in page, which goes on to YouTube once the user has signed in.
pub const SIGN_IN_URL: &str = "https://accounts.google.com/ServiceLogin?service=youtube&continue=https%3A%2F%2Fwww.youtube.com%2Fsignin%3Faction_handle_signin%3Dtrue%26next%3D%252F";

/// A YouTube page with no scripts. The sign-in page goes here before its cookies are saved:
/// YouTube's own pages swap in new cookies now and then, and once the saved copy is out of date,
/// Google ends the session.
pub const PARK_URL: &str = "https://www.youtube.com/robots.txt";

/// YouTube Music's "My Supermix": songs picked for the signed-in account from what it listens to.
/// The home page feed (`:ytrec`) was mostly other videos, and yt-dlp can't read YouTube Music's
/// home page. Without the account's cookies YouTube says this playlist doesn't exist.
pub const RECOMMENDED_FEED: &str = "https://music.youtube.com/playlist?list=RDTMAK5uy_kset8DisdE7LSD4TNjEVvrKRTmG7a56sY";

/// The cookie yt-dlp checks to treat a cookies file as signed in, or one of its variants.
const AUTH_COOKIES: [&str; 3] = ["SAPISID", "__Secure-3PAPISID", "__Secure-1PAPISID"];

/// A cookie from the sign-in page, to be saved for yt-dlp.
#[derive(Clone, Debug, PartialEq)]
pub struct WebCookie {
    pub name: String,
    pub value: String,
    /// Without a leading dot.
    pub domain: String,
    pub path: String,
    pub secure: bool,
    /// Unix seconds; 0 for a cookie that lasts the session.
    pub expires: i64,
}

/// The YouTube cookies as a Netscape cookies file, which yt-dlp reads with `--cookies`.
pub fn cookie_file(cookies: &[WebCookie]) -> String {
    let mut out = String::from("# Netscape HTTP Cookie File\n");
    for c in cookies.iter().filter(|c| is_youtube_host(&c.domain)) {
        // "__Host-" cookies belong to one host only; the rest cover every subdomain.
        let (domain, subdomains) =
            if c.name.starts_with("__Host-") { (c.domain.clone(), "FALSE") } else { (format!(".{}", c.domain), "TRUE") };
        let path = if c.path.is_empty() { "/" } else { &c.path };
        let secure = if c.secure { "TRUE" } else { "FALSE" };
        out.push_str(&format!("{domain}\t{subdomains}\t{path}\t{secure}\t{}\t{}\t{}\n", c.expires.max(0), c.name, c.value));
    }
    out
}

/// Whether a cookies file holds a signed-in YouTube session.
pub fn signed_in(cookie_file: &str) -> bool {
    cookie_file.lines().any(|line| {
        let line = line.strip_prefix("#HttpOnly_").unwrap_or(line);
        let f: Vec<&str> = line.split('\t').collect();
        f.len() == 7
            && !line.starts_with('#')
            && is_youtube_host(f[0].trim_start_matches('.'))
            && AUTH_COOKIES.contains(&f[5])
            && !f[6].trim().is_empty()
    })
}

fn is_youtube_host(host: &str) -> bool {
    host == "youtube.com" || host.ends_with(".youtube.com")
}

/// Whether the sign-in page has reached YouTube, where its cookies can be read.
pub fn is_youtube_page(url: &str) -> bool {
    let rest = url.strip_prefix("https://").unwrap_or("");
    let host = rest.split(['/', '?', '#']).next().unwrap_or("");
    is_youtube_host(host)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn vectors() -> Value {
        let path = concat!(env!("CARGO_MANIFEST_DIR"), "/../../docs/test-vectors/youtube.json");
        serde_json::from_str(&std::fs::read_to_string(path).expect("read youtube.json")).unwrap()
    }

    #[test]
    fn offers_the_expected_choices() {
        let t = vectors();
        let got = video_choices_from(&t["video"]);
        let want = t["choices"].as_array().unwrap();
        assert_eq!(got.len(), want.len(), "{got:#?}");
        for (g, w) in got.iter().zip(want) {
            assert_eq!(g.label, s(w, "label"));
            assert_eq!(g.video, w["video"].as_bool().unwrap(), "{}", g.label);
            assert_eq!(g.ext, s(w, "ext"), "{}", g.label);
            assert_eq!(g.format, s(w, "format"), "{}", g.label);
            assert_eq!(g.size, w["size"].as_u64(), "{}", g.label);
            assert_eq!(g.approx, w["approx"].as_bool().unwrap(), "{}", g.label);
            assert_eq!(g.needs_ffmpeg, w["needs_ffmpeg"].as_bool().unwrap(), "{}", g.label);
        }
        assert_eq!(got[2].args, ["-x", "--audio-format", "mp3", "--audio-quality", "320K"]);
        assert_eq!(got[7].args, ["--merge-output-format", "mp4"]);
    }

    #[test]
    fn falls_back_to_best_audio_without_formats() {
        assert_eq!(video_choices_from(&serde_json::json!({"title": "x"})), vec![Choice::default_audio()]);
    }

    #[test]
    fn parses_search_results() {
        let t = vectors();
        let got = parse_search(&t["search"]);
        let want = t["hits"].as_array().unwrap();
        assert_eq!(got.len(), want.len());
        for (g, w) in got.iter().zip(want) {
            assert_eq!(g.id, s(w, "id"));
            assert_eq!(g.url, s(w, "url"));
            assert_eq!(g.title, s(w, "title"));
            assert_eq!(g.channel, s(w, "channel"));
            assert_eq!(g.info, s(w, "info"));
            assert_eq!(g.thumbnail, s(w, "thumbnail"));
        }
    }

    #[test]
    fn fills_in_details() {
        let t = vectors();
        let mut hits = parse_search(&t["search"]);
        for c in t["details"].as_array().unwrap() {
            let d = parse_details(c["line"].as_str().unwrap()).unwrap();
            assert_eq!(d.id, s(c, "id"));
            assert_eq!(d.channel, s(c, "channel"));
            assert_eq!(d.views, c["views"].as_u64());
            assert_eq!(d.duration, c["duration"].as_f64());
            let hit = hits.iter_mut().find(|h| h.id == d.id).unwrap();
            hit.add_details(&d);
            assert_eq!(hit.channel, s(c, "then_channel"));
            assert_eq!(hit.info, s(c, "then_info"));
        }
        assert_eq!(parse_details("\tx\t1"), None);
    }

    #[test]
    fn lists_account_playlists() {
        let t = vectors();
        let got = parse_account_playlists(&t["account_playlists"]);
        let want = t["account_playlist_hits"].as_array().unwrap();
        assert_eq!(got.len(), want.len());
        for (g, w) in got.iter().zip(want) {
            assert_eq!(g.id, s(w, "id"));
            assert_eq!(g.url, s(w, "url"));
            assert_eq!(g.title, s(w, "title"));
            assert_eq!(g.channel, s(w, "owner"));
            assert_eq!(g.thumbnail, s(w, "thumbnail"));
        }
    }

    #[test]
    fn gives_recommendations_watch_links() {
        let t = vectors();
        let got = parse_recommended(&t["recommended"]);
        let want = t["recommended_hits"].as_array().unwrap();
        assert_eq!(got.len(), want.len());
        for (g, w) in got.iter().zip(want) {
            assert_eq!(g.id, s(w, "id"));
            assert_eq!(g.url, s(w, "url"));
            assert_eq!(g.title, s(w, "title"));
            assert_eq!(g.thumbnail, s(w, "thumbnail"));
        }
    }

    #[test]
    fn formats_sizes_and_views() {
        let t = vectors();
        for c in t["sizes"].as_array().unwrap() {
            assert_eq!(fmt_size(c[0].as_u64().unwrap()), c[1].as_str().unwrap());
        }
        for c in t["views"].as_array().unwrap() {
            assert_eq!(fmt_views(c[0].as_u64().unwrap()), c[1].as_str().unwrap());
        }
        assert_eq!(fmt_duration(3725.0), "1:02:05");
    }

    #[test]
    fn presets_cover_audio_and_video() {
        let p = playlist_presets();
        assert_eq!(p[0], Choice::default_audio());
        assert!(p.iter().any(|c| c.ext == "mp3" && c.needs_ffmpeg));
        assert!(p.iter().any(|c| c.video && c.ext == "mp4"));
        assert!(p.iter().all(|c| c.size.is_none()));
    }

    #[test]
    fn saves_sign_in_cookies_for_yt_dlp() {
        let t = vectors();
        let cookies: Vec<WebCookie> = t["cookies"]
            .as_array()
            .unwrap()
            .iter()
            .map(|c| WebCookie {
                name: s(c, "name").into(),
                value: s(c, "value").into(),
                domain: s(c, "domain").into(),
                path: s(c, "path").into(),
                secure: c["secure"].as_bool().unwrap(),
                expires: c["expires"].as_i64().unwrap(),
            })
            .collect();
        let file = cookie_file(&cookies);
        assert_eq!(file, s(&t, "cookie_file"));
        assert!(signed_in(&file));
        for c in t["signed_in"].as_array().unwrap() {
            assert_eq!(signed_in(s(c, "file")), c["signed_in"].as_bool().unwrap(), "{:?}", s(c, "file"));
        }
        for c in t["youtube_pages"].as_array().unwrap() {
            let url = c[0].as_str().unwrap();
            assert_eq!(is_youtube_page(url), c[1].as_bool().unwrap(), "{url}");
        }
    }

    #[test]
    fn finds_the_video_id_in_file_names() {
        for c in vectors()["file_ids"].as_array().unwrap() {
            let file = c["file"].as_str().unwrap();
            assert_eq!(file_video_id(file), c["id"].as_str(), "{file}");
        }
    }
}
