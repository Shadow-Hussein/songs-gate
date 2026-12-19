//! Playback through the Windows media engine (`Windows.Media.Playback.MediaPlayer`).
//! It uses the codecs Windows already has, plays video files as audio (no video surface
//! is ever attached), and shows up in the Windows media overlay with media-key support.

use std::sync::{Arc, Mutex, mpsc};
use std::time::Duration;

use windows::Foundation::TypedEventHandler;
use windows::Media::Core::MediaSource;
use windows::Media::MediaPlaybackType;
use windows::Media::Playback::{
    IMediaPlaybackSource, MediaCommandEnablingRule, MediaPlaybackItem, MediaPlaybackState, MediaPlayer, MediaPlayerAudioCategory,
};
use windows::Storage::StorageFile;
use windows::Storage::Streams::RandomAccessStreamReference;
use windows::Win32::System::WinRT::{RO_INIT_MULTITHREADED, RoInitialize};
use windows_core::HSTRING;
use windows_time::TimeSpan;

pub struct Load {
    pub path: String,
    pub title: String,
    pub artist: String,
    pub album: String,
    pub cover: Option<String>,
    /// Where to start, and whether to wait paused there (used by Undo after clearing).
    pub start_ms: i64,
    pub paused: bool,
}

pub enum Cmd {
    Load(Load),
    Pause,
    Toggle,
    Seek(i64),
    Volume(f64),
    Stop,
}

#[derive(Clone, Default)]
pub struct Status {
    pub playing: bool,
    pub position_ms: i64,
    pub duration_ms: i64,
    /// Counters bumped by events; the UI compares them with the last values it saw.
    pub ended: u64,
    pub next_requests: u64,
    pub prev_requests: u64,
    pub failures: u64,
    pub last_error: String,
}

pub struct Player {
    tx: mpsc::Sender<Cmd>,
    status: Arc<Mutex<Status>>,
}

impl Player {
    pub fn start() -> Player {
        let (tx, rx) = mpsc::channel();
        let status = Arc::new(Mutex::new(Status::default()));
        let s = status.clone();
        std::thread::Builder::new()
            .name("player".into())
            .spawn(move || run(rx, s))
            .expect("start player thread");
        Player { tx, status }
    }

    pub fn send(&self, cmd: Cmd) {
        let _ = self.tx.send(cmd);
    }

    pub fn status(&self) -> Status {
        self.status.lock().unwrap().clone()
    }
}

fn run(rx: mpsc::Receiver<Cmd>, status: Arc<Mutex<Status>>) {
    unsafe {
        let _ = RoInitialize(RO_INIT_MULTITHREADED);
    }
    let player = match setup(&status) {
        Ok(p) => p,
        Err(e) => {
            status.lock().unwrap().last_error = format!("Windows media player unavailable: {e}");
            return;
        }
    };
    loop {
        match rx.recv_timeout(Duration::from_millis(200)) {
            Ok(cmd) => {
                if let Err(e) = handle(&player, cmd) {
                    let mut s = status.lock().unwrap();
                    s.failures += 1;
                    s.last_error = e.message().to_string();
                }
            }
            Err(mpsc::RecvTimeoutError::Timeout) => {}
            Err(mpsc::RecvTimeoutError::Disconnected) => break,
        }
        if let Ok(session) = player.PlaybackSession() {
            let state = session.PlaybackState().unwrap_or(MediaPlaybackState::None);
            let mut s = status.lock().unwrap();
            s.playing = matches!(
                state,
                MediaPlaybackState::Playing | MediaPlaybackState::Opening | MediaPlaybackState::Buffering
            );
            s.position_ms = session.Position().map(|t| t.duration / 10_000).unwrap_or(0);
            s.duration_ms = session.NaturalDuration().map(|t| t.duration / 10_000).unwrap_or(0);
        }
    }
    let _ = player.Close();
}

fn setup(status: &Arc<Mutex<Status>>) -> windows_core::Result<MediaPlayer> {
    let player = MediaPlayer::new()?;
    player.SetAudioCategory(MediaPlayerAudioCategory::Media)?;
    player.SetAutoPlay(false)?;

    let cm = player.CommandManager()?;
    cm.SetIsEnabled(true)?;
    cm.NextBehavior()?.SetEnablingRule(MediaCommandEnablingRule::Always)?;
    cm.PreviousBehavior()?.SetEnablingRule(MediaCommandEnablingRule::Always)?;
    let s = status.clone();
    cm.NextReceived(&TypedEventHandler::new(move |_, _| {
        s.lock().unwrap().next_requests += 1;
        Ok(())
    }))?;
    let s = status.clone();
    cm.PreviousReceived(&TypedEventHandler::new(move |_, _| {
        s.lock().unwrap().prev_requests += 1;
        Ok(())
    }))?;

    let s = status.clone();
    player.MediaEnded(&TypedEventHandler::new(move |_, _| {
        s.lock().unwrap().ended += 1;
        Ok(())
    }))?;
    let s = status.clone();
    player.MediaFailed(&TypedEventHandler::new(
        move |_, args: windows_core::Ref<windows::Media::Playback::MediaPlayerFailedEventArgs>| {
            let msg = args
                .as_ref()
                .and_then(|a| a.ErrorMessage().ok())
                .map(|m| m.to_string_lossy())
                .unwrap_or_else(|| "This file can't be played".into());
            let mut st = s.lock().unwrap();
            st.failures += 1;
            st.last_error = msg;
            Ok(())
        },
    ))?;
    Ok(player)
}

fn handle(player: &MediaPlayer, cmd: Cmd) -> windows_core::Result<()> {
    match cmd {
        Cmd::Load(l) => {
            load(player, &l)?;
            if !l.paused {
                player.Play()?;
            }
        }
        Cmd::Pause => player.Pause()?,
        Cmd::Toggle => {
            let state = player.PlaybackSession()?.PlaybackState()?;
            if state == MediaPlaybackState::Playing {
                player.Pause()?
            } else {
                player.Play()?
            }
        }
        Cmd::Seek(ms) => player.PlaybackSession()?.SetPosition(TimeSpan::from_ticks(ms.max(0) * 10_000))?,
        Cmd::Volume(v) => player.SetVolume(v.clamp(0.0, 1.0))?,
        Cmd::Stop => {
            player.Pause()?;
            player.SetSource(None::<&IMediaPlaybackSource>)?;
        }
    }
    Ok(())
}

fn load(player: &MediaPlayer, l: &Load) -> windows_core::Result<()> {
    let file = StorageFile::GetFileFromPathAsync(&HSTRING::from(l.path.as_str()))?.join()?;
    let source = MediaSource::CreateFromStorageFile(&file)?;
    let item = if l.start_ms > 0 {
        MediaPlaybackItem::CreateWithStartTime(&source, TimeSpan::from_ticks(l.start_ms * 10_000))?
    } else {
        MediaPlaybackItem::Create(&source)?
    };
    let props = item.GetDisplayProperties()?;
    props.SetType(MediaPlaybackType::Music)?;
    let music = props.MusicProperties()?;
    music.SetTitle(&HSTRING::from(l.title.as_str()))?;
    music.SetArtist(&HSTRING::from(l.artist.as_str()))?;
    music.SetAlbumTitle(&HSTRING::from(l.album.as_str()))?;
    if let Some(cover) = &l.cover
        && let Ok(f) = StorageFile::GetFileFromPathAsync(&HSTRING::from(cover.as_str())).and_then(|op| op.join()) {
            props.SetThumbnail(&RandomAccessStreamReference::CreateFromFile(&f)?)?;
        }
    item.ApplyDisplayProperties(&props)?;
    player.SetSource(&item)?;
    Ok(())
}
