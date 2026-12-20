#![cfg_attr(not(debug_assertions), windows_subsystem = "windows")]

mod player;
mod queue;
mod signin;
mod theme;
mod ytdlp;

use std::cell::RefCell;
use std::collections::{HashMap, HashSet};
use std::os::windows::process::CommandExt;
use std::path::{Path, PathBuf};
use std::rc::Rc;
use std::sync::{Arc, Mutex, RwLock};
use std::time::Duration;

use slint::{ComponentHandle, Model, ModelRc, Rgba8Pixel, SharedPixelBuffer, Timer, TimerMode, VecModel};
use songsgate_core::art::{self, Cached};
use songsgate_core::db::Db;
use songsgate_core::filter::{Facet, Filter};
use songsgate_core::library::{self, ImportMode, ImportOutcome, MEDIA_EXTENSIONS};
use songsgate_core::mdns::{self, ServiceDaemon};
use songsgate_core::model::{Track, TrackRow};
use songsgate_core::sort::{self, SortBy};
use songsgate_core::server::{self, Hub};
use songsgate_core::youtube::{self, Choice, Details, Hit};
use songsgate_core::{DEFAULT_PORT, now_ms};

use crate::player::{Cmd, Load, Player};
use crate::queue::{Queue, Repeat};
use crate::ytdlp::{Probe, YtDlp};

slint::include_modules!();

thread_local! {
    static APP: RefCell<Option<Rc<App>>> = const { RefCell::new(None) };
}

/// Runs `f` with the app, on the UI thread.
fn with_app(f: impl FnOnce(&Rc<App>)) {
    let app = APP.with(|a| a.borrow().clone());
    if let Some(app) = app {
        f(&app);
    }
}

/// Schedules `f` on the UI thread from any thread.
fn post(f: impl FnOnce(&Rc<App>) + Send + 'static) {
    let _ = slint::invoke_from_event_loop(move || with_app(f));
}

const REPO_URL: &str = "https://github.com/Shadow-Hussein/songs-gate";

/// yt-dlp processes that look up search results' channels and views at the same time.
const DETAIL_WORKERS: usize = 4;

struct Paths {
    covers: PathBuf,
    /// Small cover art for song lists.
    art: PathBuf,
    downloads: PathBuf,
    thumbs: PathBuf,
    /// The YouTube sign-in, as a cookies file for yt-dlp.
    cookies: PathBuf,
    /// WebView2's own files for the sign-in page.
    webview: PathBuf,
}

/// What the YouTube page's results list shows.
enum Listing {
    Search(String),
    /// The signed-in user's recommendations.
    ForYou,
}

/// The YouTube page's lists of videos or playlists, each with its own model and generation.
#[derive(Clone, Copy, PartialEq)]
enum Shelf {
    Results,
    ForYou,
    Playlists,
}

impl Shelf {
    fn of(for_you: bool) -> Self {
        if for_you { Shelf::ForYou } else { Shelf::Results }
    }
}

/// Runs when the user confirms a question.
type OnYes = Box<dyn FnOnce(&App)>;
/// Runs with the name the user typed.
type OnName = Box<dyn FnOnce(&App, String)>;

struct Cleared {
    queue: Queue,
    id: String,
    position_ms: i64,
    playing: bool,
}

#[derive(Default)]
struct State {
    /// Track ids of the rows on screen, in order.
    view_ids: Vec<String>,
    /// For a playlist page: each row's position in the playlist.
    view_pl_index: Vec<usize>,
    /// What playing a row queues: the rows on screen, or on a playlist page the songs the
    /// filter leaves even while a search hides some of them. `view_play_at` is each row's place in it.
    play_ids: Vec<String>,
    view_play_at: Vec<usize>,
    /// Ids of the selected songs, and the row Shift+click extends from.
    checked: HashSet<String>,
    anchor: Option<usize>,
    ticks: u64,
    queue: Queue,
    now: Option<String>,
    /// What "Clear all" took away, while its Undo is on screen.
    undo: Option<Cleared>,
    seen: (u64, u64, u64, u64),
    duration_ms: i64,
    position_ms: i64,
    toast_until: i64,
    hub_status: String,
    last_code: String,
    /// The YouTube search results, and the recommendations, on screen.
    hits: Vec<Hit>,
    rec_hits: Vec<Hit>,
    /// The signed-in user's playlists, as cards.
    playlists: Vec<Hit>,
    /// Bumped by each search, each fetch of the recommendations and each format lookup, so late
    /// answers to older ones are dropped.
    search_gen: u64,
    rec_gen: u64,
    pl_gen: u64,
    picker_gen: u64,
    /// The link whose file types are offered, and what yt-dlp said about it.
    pending: Option<(String, Probe)>,
    /// What to do if the user confirms the question on screen.
    confirm: Option<OnYes>,
    /// What to do with the name typed in the name dialog.
    name: Option<OnName>,
    /// For each row of the queue's "next up" list, its position in the play order.
    queue_rows: Vec<usize>,
    /// Thumbnails made so far (`None`: the song has no cover art), and those being made.
    thumbs: HashMap<String, Option<slint::Image>>,
    thumbs_pending: HashSet<String>,
}

/// A song whose list thumbnail is wanted.
struct ThumbJob {
    id: String,
    path: Option<PathBuf>,
    file_name: String,
}

/// A finished thumbnail job: `None` when it can't be known yet (the file hasn't synced).
type ThumbDone = (String, Option<Option<SharedPixelBuffer<Rgba8Pixel>>>);

struct App {
    ui: slint::Weak<AppWindow>,
    db: Arc<Mutex<Db>>,
    root: Arc<RwLock<PathBuf>>,
    hub: Arc<Hub>,
    player: Player,
    rt: tokio::runtime::Runtime,
    yt: YtDlp,
    yt_lock: Arc<tokio::sync::Mutex<()>>,
    paths: Paths,
    tracks: Rc<VecModel<TrackItem>>,
    filter_rows: Rc<VecModel<FilterRow>>,
    queue_next: Rc<VecModel<TrackItem>>,
    downloads: Rc<VecModel<DownloadItem>>,
    results: Rc<VecModel<ResultItem>>,
    recs: Rc<VecModel<ResultItem>>,
    playlists: Rc<VecModel<ResultItem>>,
    mdns: RefCell<Option<ServiceDaemon>>,
    sign_in: RefCell<Option<signin::SignIn>>,
    state: RefCell<State>,
}

fn default_root() -> PathBuf {
    dirs::audio_dir()
        .or_else(|| dirs::home_dir().map(|h| h.join("Music")))
        .unwrap_or_else(|| PathBuf::from("."))
        .join("SongsGate")
}

fn fmt_ms(ms: i64) -> String {
    let s = (ms.max(0) / 1000) as u64;
    if s >= 3600 { format!("{}:{:02}:{:02}", s / 3600, (s / 60) % 60, s % 60) } else { format!("{}:{:02}", s / 60, s % 60) }
}

fn ago(ms: i64) -> String {
    if ms <= 0 {
        return "never synced".into();
    }
    let m = (now_ms() - ms).max(0) / 60_000;
    match m {
        0 => "synced just now".into(),
        1..=59 => format!("synced {m} min ago"),
        60..=1439 => format!("synced {} h ago", m / 60),
        _ => format!("synced {} days ago", m / 1440),
    }
}

fn local_ip() -> Option<std::net::IpAddr> {
    // Connecting a UDP socket sends nothing; it only picks the outgoing interface.
    let s = std::net::UdpSocket::bind("0.0.0.0:0").ok()?;
    s.connect("8.8.8.8:80").ok()?;
    Some(s.local_addr().ok()?.ip())
}

/// `SONGSGATE_HOME` keeps all data (database and library) in one folder, for testing.
fn test_home() -> Option<PathBuf> {
    std::env::var_os("SONGSGATE_HOME").map(PathBuf::from)
}

/// `SONGSGATE_PORT` moves the sync server off 52801, so a test copy can run beside the real app.
fn port() -> u16 {
    std::env::var("SONGSGATE_PORT").ok().and_then(|p| p.parse().ok()).unwrap_or(DEFAULT_PORT)
}

/// `SONGSGATE_BIND=127.0.0.1` serves only this PC (an Android emulator reaches it as 10.0.2.2).
fn bind_addr() -> String {
    std::env::var("SONGSGATE_BIND").unwrap_or_else(|_| "0.0.0.0".into())
}

fn main() -> anyhow::Result<()> {
    let data = match test_home() {
        Some(h) => h.join("data"),
        None => dirs::data_local_dir().unwrap_or_else(|| PathBuf::from(".")).join("SongsGate"),
    };
    let paths = Paths {
        covers: data.join("covers"),
        art: data.join("art"),
        downloads: data.join("downloads"),
        thumbs: data.join("thumbs"),
        cookies: data.join("youtube-cookies.txt"),
        webview: data.join("webview"),
    };
    std::fs::create_dir_all(&paths.covers)?;
    std::fs::create_dir_all(&paths.art)?;
    std::fs::create_dir_all(&paths.thumbs)?;

    let db = Db::open(&data.join("library.db"))?;
    let root = db
        .meta("library_root")?
        .map(PathBuf::from)
        .unwrap_or_else(|| test_home().map(|h| h.join("Music")).unwrap_or_else(default_root));
    let _ = std::fs::create_dir_all(&root);
    let volume: f32 = db.meta("volume")?.and_then(|v| v.parse().ok()).unwrap_or(0.8);
    let shuffle = db.meta("shuffle")?.as_deref() == Some("1");
    let repeat = match db.meta("repeat")?.as_deref() {
        Some("1") => Repeat::All,
        Some("2") => Repeat::One,
        _ => Repeat::Off,
    };
    let db = Arc::new(Mutex::new(db));
    let root = Arc::new(RwLock::new(root));

    let rt = tokio::runtime::Builder::new_multi_thread().worker_threads(2).enable_all().build()?;
    let hub = Arc::new(Hub::new(db.clone(), root.clone(), || post(|a| a.refresh_all())));
    let ui = AppWindow::new()?;
    let tracks = Rc::new(VecModel::<TrackItem>::default());
    let filter_rows = Rc::new(VecModel::<FilterRow>::default());
    let queue_next = Rc::new(VecModel::<TrackItem>::default());
    let downloads = Rc::new(VecModel::<DownloadItem>::default());
    let results = Rc::new(VecModel::<ResultItem>::default());
    let recs = Rc::new(VecModel::<ResultItem>::default());
    let playlists = Rc::new(VecModel::<ResultItem>::default());
    ui.set_tracks(ModelRc::from(tracks.clone()));
    ui.set_filter_rows(ModelRc::from(filter_rows.clone()));
    ui.set_queue_next(ModelRc::from(queue_next.clone()));
    ui.set_downloads(ModelRc::from(downloads.clone()));
    ui.set_results(ModelRc::from(results.clone()));
    ui.set_yt_recs(ModelRc::from(recs.clone()));
    ui.set_yt_playlists(ModelRc::from(playlists.clone()));
    ui.set_volume(volume);
    ui.set_shuffle(shuffle);
    ui.set_repeat_mode(repeat.as_int());
    ui.set_yt_signed_in(std::fs::read_to_string(&paths.cookies).is_ok_and(|t| youtube::signed_in(&t)));
    let theme_mode = theme::mode_from_meta(db.lock().unwrap().meta("theme").ok().flatten().as_deref());
    ui.global::<Theme>().set_mode(theme_mode);
    ui.global::<Theme>().set_system_dark(theme::system_dark());

    let player = Player::start();
    player.send(Cmd::Volume(volume as f64));
    let mut state = State::default();
    state.queue.shuffle = shuffle;
    state.queue.repeat = repeat;

    let app = Rc::new(App {
        ui: ui.as_weak(),
        db,
        root,
        hub,
        player,
        rt,
        yt: YtDlp::new(&data.join("bin")),
        yt_lock: Arc::new(tokio::sync::Mutex::new(())),
        paths,
        tracks,
        filter_rows,
        queue_next,
        downloads,
        results,
        recs,
        playlists,
        mdns: RefCell::new(None),
        sign_in: RefCell::new(None),
        state: RefCell::new(state),
    });
    APP.with(|a| *a.borrow_mut() = Some(app.clone()));

    wire(&ui);
    theme::watch(|dark| post(move |a| a.set_system_dark(dark)));
    app.start_hub();
    app.refresh_all();
    ui.set_device_name(app.db.lock().unwrap().device_name()?.into());
    ui.set_app_version(env!("CARGO_PKG_VERSION").into());
    app.rescan(false);
    app.load_ytdlp_version();

    app.title_bars(0);
    let timer = Timer::default();
    timer.start(TimerMode::Repeated, Duration::from_millis(250), || with_app(|a| a.tick()));

    ui.run()?;

    {
        let db = app.db.lock().unwrap();
        let st = app.state.borrow();
        let _ = db.set_meta("volume", &ui.get_volume().to_string());
        let _ = db.set_meta("shuffle", if st.queue.shuffle { "1" } else { "0" });
        let _ = db.set_meta("repeat", &st.queue.repeat.as_int().to_string());
    }
    // Skip slow teardown of the player, server and downloads.
    std::process::exit(0);
}

fn wire(ui: &AppWindow) {
    ui.on_play_index(|i| with_app(|a| a.play_index(i as usize)));
    ui.on_play_all(|| with_app(|a| a.play_all()));
    ui.on_toggle_play(|| with_app(|a| a.toggle_play()));
    ui.on_next(|| with_app(|a| a.advance(false)));
    ui.on_prev(|| with_app(|a| a.prev()));
    ui.on_seek(|v| with_app(|a| a.seek(v)));
    ui.on_set_volume(|v| with_app(|a| a.player.send(Cmd::Volume(v as f64))));
    ui.on_toggle_shuffle(|| with_app(|a| a.toggle_shuffle()));
    ui.on_cycle_repeat(|| with_app(|a| a.cycle_repeat()));
    ui.on_toggle_queue(|| {
        with_app(|a| {
            let ui = a.ui();
            ui.set_queue_open(!ui.get_queue_open());
            // One side panel at a time, so the song list keeps its room.
            if ui.get_queue_open() {
                ui.set_filter_open(false);
            }
            a.refresh_queue();
        })
    });
    ui.on_toggle_filter(|| {
        with_app(|a| {
            let ui = a.ui();
            ui.set_filter_open(!ui.get_filter_open());
            if ui.get_filter_open() {
                ui.set_queue_open(false);
            }
            a.refresh_view();
        })
    });
    ui.on_filter_toggle(|facet, value| {
        with_app(|a| {
            let Some(facet) = Facet::parse(&facet) else { return };
            a.edit_filter(|f| f.toggle(facet, &value));
        })
    });
    ui.on_filter_set_missing(|on| with_app(|a| a.edit_filter(|f| f.missing = on)));
    ui.on_filter_clear(|| with_app(|a| a.edit_filter(Filter::clear)));
    ui.on_set_library_sort(|by| with_app(|a| a.edit_filter(|f| f.sort = by.to_string())));
    ui.on_queue_play(|i| with_app(|a| a.queue_play(i as usize)));
    ui.on_queue_remove(|i| with_app(|a| a.queue_remove(i as usize)));
    ui.on_queue_clear(|| {
        with_app(|a| {
            a.state.borrow_mut().queue.clear();
            a.refresh_queue();
        })
    });
    ui.on_queue_clear_all(|| with_app(|a| a.clear_all()));
    ui.on_toast_act(|| with_app(|a| a.undo_clear()));
    ui.on_search_changed(|_| with_app(|a| a.refresh_view()));
    ui.on_show_library(|| with_app(|a| a.show_library()));
    ui.on_show_playlist(|id| with_app(|a| a.show_playlist(&id)));
    ui.on_show_playlists(|| {
        with_app(|a| {
            a.ui().set_page(4);
            a.clear_selection();
        })
    });
    ui.on_show_sync(|| {
        with_app(|a| {
            a.ui().set_page(3);
            a.refresh_peers();
        })
    });
    ui.on_ask_new_playlist(|| with_app(|a| a.ask_new_playlist()));
    ui.on_ask_rename_playlist(|| with_app(|a| a.ask_rename_playlist()));
    ui.on_delete_playlist(|id| with_app(|a| a.delete_playlist(&id)));
    ui.on_row_click(|i, ctrl, shift| with_app(|a| a.row_click(i as usize, ctrl, shift)));
    ui.on_row_toggle(|i| with_app(|a| a.row_click(i as usize, true, false)));
    ui.on_select_all(|| with_app(|a| a.select_all()));
    ui.on_clear_selection(|| with_app(|a| a.clear_selection()));
    ui.on_play_rows(|i| with_app(|a| a.play_rows(i)));
    ui.on_queue_rows(|i, next| with_app(|a| a.queue_rows(i, next)));
    ui.on_add_rows_to_playlist(|i, p| with_app(|a| a.add_rows_to_playlist(i, &p)));
    ui.on_new_playlist_with(|i| with_app(|a| a.new_playlist_with(i)));
    ui.on_remove_rows(|i| with_app(|a| a.remove_rows(i)));
    ui.on_delete_rows(|i| with_app(|a| a.delete_rows(i)));
    ui.on_move_in_playlist(|i, j| with_app(|a| a.move_in_playlist(i as usize, j as usize)));
    ui.on_move_to_end(|i, top| with_app(|a| a.move_to_end(i as usize, top)));
    ui.on_sort_playlist(|by| with_app(|a| a.sort_playlist(&by)));
    ui.on_sync_now(|| with_app(|a| a.sync_now()));
    ui.on_confirm_answer(|yes| {
        with_app(|a| {
            let then = a.state.borrow_mut().confirm.take();
            a.ui().set_confirm_open(false);
            if let (true, Some(then)) = (yes, then) {
                then(a);
            }
        })
    });
    ui.on_name_answer(|yes| {
        with_app(|a| {
            let then = a.state.borrow_mut().name.take();
            let ui = a.ui();
            ui.set_name_open(false);
            let name = ui.get_name_value().trim().to_string();
            if let (true, Some(then)) = (yes && !name.is_empty(), then) {
                then(a, name);
            }
        })
    });
    ui.on_set_theme(|mode| with_app(|a| a.set_theme(mode)));
    ui.on_show_in_folder(|id| with_app(|a| a.show_in_folder(&id)));
    ui.on_import_files(|| with_app(|a| a.import_files()));
    ui.on_rescan(|| with_app(|a| a.rescan(true)));
    ui.on_yt_submit(|text| with_app(|a| a.yt_submit(text.to_string())));
    ui.on_yt_open_result(|for_you, i| with_app(|a| a.yt_open_result(for_you, i as usize)));
    ui.on_yt_pick(|i| with_app(|a| a.yt_pick(i as usize)));
    ui.on_yt_close_picker(|| {
        with_app(|a| {
            let mut st = a.state.borrow_mut();
            st.picker_gen += 1;
            st.pending = None;
            a.ui().set_picker_open(false);
        })
    });
    ui.on_update_ytdlp(|| with_app(|a| a.update_ytdlp()));
    ui.on_yt_sign_in(|| with_app(|a| a.yt_sign_in()));
    ui.on_yt_sign_out(|| with_app(|a| a.yt_sign_out()));
    ui.on_yt_for_you(|| with_app(|a| a.yt_list(Listing::ForYou)));
    ui.on_yt_load_playlists(|refresh| with_app(|a| a.yt_load_playlists(refresh)));
    ui.on_yt_open_playlist(|i| with_app(|a| a.yt_open_playlist(i as usize)));
    ui.on_show_youtube(|| with_app(|a| a.show_youtube()));
    ui.on_choose_library_folder(|| with_app(|a| a.choose_library_folder()));
    ui.on_open_library_folder(|| {
        with_app(|a| {
            let root = a.root.read().unwrap().clone();
            let _ = std::process::Command::new("explorer").arg(root).spawn();
        })
    });
    ui.on_save_device_name(|n| with_app(|a| a.save_device_name(&n)));
    ui.on_open_repo(|| {
        let _ = std::process::Command::new("explorer").arg(REPO_URL).spawn();
    });
    ui.on_unpair(|id| {
        with_app(|a| {
            let _ = a.db.lock().unwrap().remove_peer(&id);
            a.refresh_peers();
        })
    });
}

impl App {
    fn ui(&self) -> AppWindow {
        self.ui.upgrade().expect("window alive")
    }

    /// A file dialog owned by the main window, so it stays in front of it.
    fn file_dialog(&self) -> rfd::FileDialog {
        rfd::FileDialog::new().set_parent(&self.ui().window().window_handle())
    }

    /// Asks a yes/no question inside the window and runs `then` on yes.
    fn confirm(&self, title: &str, text: String, action: &str, then: impl FnOnce(&App) + 'static) {
        self.state.borrow_mut().confirm = Some(Box::new(then));
        let ui = self.ui();
        ui.set_confirm_title(title.into());
        ui.set_confirm_text(text.into());
        ui.set_confirm_action(action.into());
        ui.set_confirm_open(true);
    }

    /// Asks for a name inside the window and runs `then` with it, trimmed and not empty.
    fn ask_name(&self, title: &str, value: &str, action: &str, then: impl FnOnce(&App, String) + 'static) {
        self.state.borrow_mut().name = Some(Box::new(then));
        let ui = self.ui();
        ui.set_name_title(title.into());
        ui.set_name_value(value.into());
        ui.set_name_action(action.into());
        ui.set_name_open(true);
    }

    /// Light, dark or following Windows; kept on this PC only.
    fn set_theme(&self, mode: i32) {
        self.ui().global::<Theme>().set_mode(mode);
        let _ = self.db.lock().unwrap().set_meta("theme", theme::mode_to_meta(mode));
        if let Some(s) = self.sign_in.borrow().as_ref() {
            s.window.global::<Theme>().set_mode(mode);
        }
        self.title_bars(0);
    }

    fn set_system_dark(&self, dark: bool) {
        self.ui().global::<Theme>().set_system_dark(dark);
        if let Some(s) = self.sign_in.borrow().as_ref() {
            s.window.global::<Theme>().set_system_dark(dark);
        }
        self.title_bars(0);
    }

    /// Matches the title bars to the theme, waiting for Windows to make the main window first.
    fn title_bars(&self, tries: u32) {
        let ui = self.ui();
        let dark = ui.global::<Theme>().get_dark();
        if !theme::title_bar(ui.window(), dark) && tries < 100 {
            Timer::single_shot(Duration::from_millis(50), move || with_app(|a| a.title_bars(tries + 1)));
        }
        if let Some(s) = self.sign_in.borrow().as_ref() {
            theme::title_bar(s.window.window(), dark);
        }
    }

    fn toast(&self, msg: impl Into<String>) {
        self.toast_with(msg, "");
    }

    /// A message with a link such as "Undo". A newer message replaces it, and the Undo with it.
    fn toast_with(&self, msg: impl Into<String>, action: &str) {
        let ui = self.ui();
        ui.set_toast(msg.into().into());
        ui.set_toast_action(action.into());
        let mut st = self.state.borrow_mut();
        // Longer with a link, so there's time to reach it.
        st.toast_until = now_ms() + if action.is_empty() { 5000 } else { 10_000 };
        st.undo = None;
    }

    fn hide_toast(&self) {
        let ui = self.ui();
        ui.set_toast("".into());
        ui.set_toast_action("".into());
        let mut st = self.state.borrow_mut();
        st.toast_until = 0;
        st.undo = None;
    }

    // ---------- server ----------

    fn start_hub(&self) {
        let (id, name) = {
            let db = self.db.lock().unwrap();
            (db.device_id().to_string(), db.device_name().unwrap_or_default())
        };
        let bind = bind_addr();
        let lan = bind == "0.0.0.0";
        if lan {
            *self.mdns.borrow_mut() = mdns::advertise(&id, &name, port()).ok();
        }
        let hub = self.hub.clone();
        self.rt.spawn(async move {
            match tokio::net::TcpListener::bind((bind.as_str(), port())).await {
                Ok(listener) => {
                    let ip = if lan { local_ip().map(|i| i.to_string()) } else { Some(bind.clone()) }
                        .unwrap_or_else(|| "this PC".into());
                    post(move |a| {
                        a.state.borrow_mut().hub_status =
                            format!("Ready for your phone at {ip}:{}. If it can't find this PC, type that address on the phone.", port());
                        a.refresh_peers();
                    });
                    if let Err(e) = server::serve(hub, listener).await {
                        post(move |a| a.state.borrow_mut().hub_status = format!("Sync server stopped: {e}"));
                    }
                }
                Err(e) => post(move |a| {
                    a.state.borrow_mut().hub_status = format!(
                        "Can't sync: port {} is in use ({e}). Is Songs;Gate already open?", port()
                    );
                    a.refresh_peers();
                }),
            }
        });
    }

    // ---------- views ----------

    fn refresh_all(&self) {
        self.refresh_playlists();
        self.refresh_view();
        self.refresh_queue();
        self.refresh_peers();
        self.ui().set_library_path(self.root.read().unwrap().to_string_lossy().to_string().into());
    }

    fn refresh_playlists(&self) {
        let db = self.db.lock().unwrap();
        let live: std::collections::HashSet<String> =
            db.tracks().unwrap_or_default().into_iter().map(|r| r.track.id).collect();
        let items: Vec<PlaylistItem> = db
            .playlists()
            .unwrap_or_default()
            .into_iter()
            .map(|p| PlaylistItem {
                count: p.track_ids.iter().filter(|t| live.contains(*t)).count() as i32,
                id: p.id.into(),
                name: p.name.into(),
            })
            .collect();
        self.ui().set_playlists(ModelRc::new(VecModel::from(items)));
    }

    /// Where the open list's filter is kept: the library's, or the open playlist's.
    fn filter_key(&self) -> String {
        let ui = self.ui();
        if ui.get_page() == 1 {
            format!("filter:playlist:{}", ui.get_current_playlist_id())
        } else {
            "filter:library".into()
        }
    }

    /// Changes the open list's filter, keeps it on this PC, and redraws the list.
    fn edit_filter(&self, edit: impl FnOnce(&mut Filter)) {
        let key = self.filter_key();
        {
            let db = self.db.lock().unwrap();
            let mut f = db.meta(&key).ok().flatten().map(|s| Filter::from_json(&s)).unwrap_or_default();
            edit(&mut f);
            let _ = if f == Filter::default() { db.delete_meta(&key) } else { db.set_meta(&key, &f.to_json()) };
        }
        self.refresh_view();
    }

    fn refresh_view(&self) {
        let ui = self.ui();
        let search = ui.get_search().to_lowercase();
        let (mut rows, pl_index, filter): (Vec<TrackRow>, Vec<usize>, Filter) = {
            let db = self.db.lock().unwrap();
            let all = db.tracks().unwrap_or_default();
            let (rows, pl_index) = if ui.get_page() == 1 {
                match db.playlist(&ui.get_current_playlist_id()).ok().flatten().filter(|p| !p.deleted) {
                    Some(p) => {
                        let map: HashMap<&str, &TrackRow> = all.iter().map(|r| (r.track.id.as_str(), r)).collect();
                        p.track_ids
                            .iter()
                            .enumerate()
                            .filter_map(|(k, id)| map.get(id.as_str()).map(|r| ((*r).clone(), k)))
                            .unzip()
                    }
                    None => {
                        ui.set_page(0);
                        (all, vec![])
                    }
                }
            } else {
                (all, vec![])
            };
            let filter = db.meta(&self.filter_key()).ok().flatten().map(|s| Filter::from_json(&s)).unwrap_or_default();
            (rows, pl_index, filter)
        };
        let in_playlist = ui.get_page() == 1;
        if !in_playlist {
            let ids: Vec<String> = rows.iter().map(|r| r.track.id.clone()).collect();
            let order = {
                let map: HashMap<&str, &Track> = rows.iter().map(|r| (r.track.id.as_str(), &r.track)).collect();
                sort::sort_playlist(&ids, &map, filter.sort_by())
            };
            let mut by_id: HashMap<String, TrackRow> = rows.into_iter().map(|r| (r.track.id.clone(), r)).collect();
            rows = order.iter().filter_map(|id| by_id.remove(id)).collect();
        }
        if ui.get_filter_open() {
            self.set_filter_rows(&filter, &rows);
        }
        let mut ids = vec![];
        let mut pl = vec![];
        let mut play_ids = vec![];
        let mut play_at = vec![];
        let mut items = vec![];
        let mut shown = vec![];
        for (k, r) in rows.iter().enumerate() {
            if !filter.matches(&r.track, r.path.is_some()) {
                continue;
            }
            play_ids.push(r.track.id.clone());
            let found = search.is_empty()
                || [&r.track.title, &r.track.artist, &r.track.album].iter().any(|f| f.to_lowercase().contains(&search));
            if !found {
                continue;
            }
            play_at.push(if in_playlist { play_ids.len() - 1 } else { ids.len() });
            ids.push(r.track.id.clone());
            if let Some(&p) = pl_index.get(k) {
                pl.push(p);
            }
            items.push(self.track_item(r));
            shown.push(r);
        }
        self.want_thumbs(shown);
        let count = {
            let mut st = self.state.borrow_mut();
            // Songs hidden by the filter, the search or a sync drop out of the selection.
            let shown: HashSet<&String> = ids.iter().collect();
            st.checked.retain(|id| shown.contains(id));
            for item in &mut items {
                item.checked = st.checked.contains(item.id.as_str());
            }
            st.play_ids = if in_playlist { play_ids } else { ids.clone() };
            st.view_ids = ids;
            st.view_pl_index = pl;
            st.view_play_at = play_at;
            if st.anchor.is_some_and(|a| a >= st.view_ids.len()) {
                st.anchor = None;
            }
            st.checked.len()
        };
        self.tracks.set_vec(items);
        ui.set_selected_count(count as i32);
        ui.set_list_total(rows.len() as i32);
        ui.set_filtered(filter.is_active());
        ui.set_filter_missing(filter.missing);
        ui.set_library_sort(filter.sort_by().key().into());
    }

    /// The filter panel's ticks, with the songs of the whole list counted.
    fn set_filter_rows(&self, filter: &Filter, rows: &[TrackRow]) {
        let mut items = vec![];
        for (facet, heading) in [(Facet::Artist, "ARTIST"), (Facet::Album, "ALBUM"), (Facet::Type, "FILE TYPE")] {
            let counts = filter.facet(facet, rows.iter().map(|r| &r.track));
            if counts.is_empty() {
                continue;
            }
            items.push(FilterRow { header: true, label: heading.into(), ..Default::default() });
            for c in counts {
                let label = match (facet, c.value.as_str()) {
                    (Facet::Artist, "") => "Unknown artist".to_string(),
                    (Facet::Album, "") => "No album".to_string(),
                    (Facet::Type, "") => "Other".to_string(),
                    (Facet::Type, v) => v.to_uppercase(),
                    (_, v) => v.to_string(),
                };
                items.push(FilterRow {
                    header: false,
                    facet: facet.key().into(),
                    value: c.value.into(),
                    label: label.into(),
                    count: c.count as i32,
                    checked: c.checked,
                });
            }
        }
        // Row by row when the list keeps its shape, so ticking a box doesn't scroll the panel.
        let m = &self.filter_rows;
        if m.row_count() == items.len() {
            for (i, item) in items.into_iter().enumerate() {
                if m.row_data(i).as_ref() != Some(&item) {
                    m.set_row_data(i, item);
                }
            }
        } else {
            m.set_vec(items);
        }
    }

    fn track_item(&self, r: &TrackRow) -> TrackItem {
        let st = self.state.borrow();
        let thumb = st.thumbs.get(&r.track.id).cloned().flatten();
        TrackItem {
            id: r.track.id.clone().into(),
            title: r.track.title.clone().into(),
            artist: r.track.artist.clone().into(),
            album: r.track.album.clone().into(),
            duration: if r.track.duration_ms > 0 { fmt_ms(r.track.duration_ms) } else { String::new() }.into(),
            missing: r.path.is_none(),
            playing: st.now.as_deref() == Some(r.track.id.as_str()),
            checked: false,
            has_thumb: thumb.is_some(),
            thumb: thumb.unwrap_or_default(),
        }
    }

    // ---------- thumbnails ----------

    /// Makes the list thumbnails of `rows` that aren't known yet, in the background and in order.
    fn want_thumbs<'a>(&self, rows: impl IntoIterator<Item = &'a TrackRow>) {
        let jobs: Vec<ThumbJob> = {
            let mut st = self.state.borrow_mut();
            let st = &mut *st;
            rows.into_iter()
                .filter(|r| !st.thumbs.contains_key(&r.track.id) && st.thumbs_pending.insert(r.track.id.clone()))
                .map(|r| ThumbJob { id: r.track.id.clone(), path: r.path.clone().map(PathBuf::from), file_name: r.track.file_name.clone() })
                .collect()
        };
        if jobs.is_empty() {
            return;
        }
        let dir = self.paths.art.clone();
        self.rt.spawn(async move {
            let mut done: Vec<ThumbDone> = vec![];
            let mut flushed = std::time::Instant::now();
            for job in jobs {
                let id = job.id.clone();
                let img = make_thumb(dir.clone(), job).await;
                done.push((id, img.map(|i| i.map(|i| SharedPixelBuffer::clone_from_slice(i.as_raw(), i.width(), i.height())))));
                // Show what's ready a few times a second rather than row by row.
                if flushed.elapsed() > Duration::from_millis(150) {
                    let batch = std::mem::take(&mut done);
                    post(move |a| a.set_thumbs(batch));
                    flushed = std::time::Instant::now();
                }
            }
            post(move |a| a.set_thumbs(done));
        });
    }

    fn set_thumbs(&self, batch: Vec<ThumbDone>) {
        let mut found: HashMap<String, slint::Image> = HashMap::new();
        {
            let mut st = self.state.borrow_mut();
            for (id, img) in batch {
                st.thumbs_pending.remove(&id);
                if let Some(img) = img {
                    let img = img.map(slint::Image::from_rgba8);
                    if let Some(i) = &img {
                        found.insert(id.clone(), i.clone());
                    }
                    st.thumbs.insert(id, img);
                }
            }
        }
        if found.is_empty() {
            return;
        }
        for model in [&self.tracks, &self.queue_next] {
            for i in 0..model.row_count() {
                let mut row = model.row_data(i).unwrap();
                if let (false, Some(img)) = (row.has_thumb, found.get(row.id.as_str())) {
                    row.thumb = img.clone();
                    row.has_thumb = true;
                    model.set_row_data(i, row);
                }
            }
        }
        let ui = self.ui();
        let mut now = ui.get_queue_now();
        if let (false, Some(img)) = (now.has_thumb, found.get(now.id.as_str())) {
            now.thumb = img.clone();
            now.has_thumb = true;
            ui.set_queue_now(now);
        }
        // Songs without embedded art (such as YouTube downloads made on the phone) get theirs here.
        let playing = self.state.borrow().now.clone();
        if let (false, Some(img)) = (ui.get_np_has_cover(), playing.and_then(|id| found.get(&id))) {
            ui.set_np_cover(img.clone());
            ui.set_np_has_cover(true);
        }
    }

    // ---------- queue ----------

    /// Fills the queue panel, while it is open.
    fn refresh_queue(&self) {
        let ui = self.ui();
        if !ui.get_queue_open() {
            return;
        }
        let (order, pos) = self.state.borrow().queue.in_order();
        let all: HashMap<String, TrackRow> =
            self.db.lock().unwrap().tracks().unwrap_or_default().into_iter().map(|r| (r.track.id.clone(), r)).collect();
        let playing = self.state.borrow().now.is_some();
        let current = order.get(pos).and_then(|id| all.get(id)).filter(|_| playing);
        let next: Vec<(usize, &TrackRow)> =
            order.iter().enumerate().skip(pos + 1).filter_map(|(k, id)| all.get(id).map(|r| (k, r))).collect();
        ui.set_queue_has_now(current.is_some());
        ui.set_queue_now(current.map(|r| self.track_item(r)).unwrap_or_default());
        self.queue_next.set_vec(next.iter().map(|(_, r)| self.track_item(r)).collect::<Vec<_>>());
        self.state.borrow_mut().queue_rows = next.iter().map(|(k, _)| *k).collect();
        self.want_thumbs(current.into_iter().chain(next.iter().map(|(_, r)| *r)));
    }

    /// Stops the music and empties the whole queue, the playing song too.
    fn clear_all(&self) {
        let Some(id) = self.state.borrow().now.clone() else { return };
        let playing = self.player.status().playing;
        let queue = {
            let mut st = self.state.borrow_mut();
            let q = st.queue.clone();
            st.queue.clear_all();
            q
        };
        let position_ms = self.state.borrow().position_ms;
        self.stop_now();
        self.refresh_queue();
        self.toast_with("Cleared the queue and the playing song.", "Undo");
        self.state.borrow_mut().undo = Some(Cleared { queue, id, position_ms, playing });
    }

    /// Brings back what "Clear all" took away: the queue, the song and where it was, playing or paused.
    fn undo_clear(&self) {
        let Some(c) = self.state.borrow_mut().undo.take() else { return };
        self.hide_toast();
        let (shuffle, repeat) = (c.queue.shuffle, c.queue.repeat);
        self.state.borrow_mut().queue = c.queue;
        let ui = self.ui();
        ui.set_shuffle(shuffle);
        ui.set_repeat_mode(repeat.as_int());
        if !self.play_id_from(&c.id, c.position_ms, !c.playing) {
            self.refresh_queue();
        }
    }

    /// Stops playback and shows the player as it is before anything plays.
    fn stop_now(&self) {
        self.player.send(Cmd::Stop);
        self.state.borrow_mut().now = None;
        let ui = self.ui();
        ui.set_np_title("Nothing playing".into());
        ui.set_np_artist("".into());
        ui.set_np_has_cover(false);
        ui.set_position(0.0);
        ui.set_pos_text("0:00".into());
        ui.set_dur_text("0:00".into());
        self.mark_playing();
    }

    fn queue_play(&self, row: usize) {
        let Some(at) = self.state.borrow().queue_rows.get(row).copied() else { return };
        if self.state.borrow_mut().queue.jump(at).is_some() {
            self.play_current_or_skip();
        }
    }

    fn queue_remove(&self, row: usize) {
        let Some(at) = self.state.borrow().queue_rows.get(row).copied() else { return };
        self.state.borrow_mut().queue.remove(at);
        self.refresh_queue();
    }

    // ---------- selection ----------

    /// A plain click selects only that row, Ctrl+click toggles it, Shift+click selects a range.
    fn row_click(&self, i: usize, ctrl: bool, shift: bool) {
        {
            let mut st = self.state.borrow_mut();
            let Some(id) = st.view_ids.get(i).cloned() else { return };
            if shift {
                let a = st.anchor.unwrap_or(i);
                if !ctrl {
                    st.checked.clear();
                }
                let range: Vec<String> = st.view_ids[a.min(i)..=a.max(i)].to_vec();
                st.checked.extend(range);
            } else if ctrl {
                if !st.checked.remove(&id) {
                    st.checked.insert(id);
                }
                st.anchor = Some(i);
            } else {
                st.checked.clear();
                st.checked.insert(id);
                st.anchor = Some(i);
            }
        }
        self.show_checks();
    }

    fn select_all(&self) {
        {
            let mut st = self.state.borrow_mut();
            let all: Vec<String> = st.view_ids.clone();
            st.checked.extend(all);
        }
        self.show_checks();
    }

    fn clear_selection(&self) {
        {
            let mut st = self.state.borrow_mut();
            st.checked.clear();
            st.anchor = None;
        }
        self.show_checks();
    }

    fn show_checks(&self) {
        let st = self.state.borrow();
        for i in 0..self.tracks.row_count() {
            let mut row = self.tracks.row_data(i).unwrap();
            let checked = st.checked.contains(row.id.as_str());
            if row.checked != checked {
                row.checked = checked;
                self.tracks.set_row_data(i, row);
            }
        }
        self.ui().set_selected_count(st.checked.len() as i32);
    }

    /// The rows an action applies to: the selection when `row` is -1 or selected, else just `row`.
    fn targets(&self, row: i32) -> Vec<usize> {
        let st = self.state.borrow();
        let selected = |i: usize| st.view_ids.get(i).is_some_and(|id| st.checked.contains(id));
        if row < 0 || selected(row as usize) {
            (0..st.view_ids.len()).filter(|&i| selected(i)).collect()
        } else if (row as usize) < st.view_ids.len() {
            vec![row as usize]
        } else {
            vec![]
        }
    }

    /// Track ids of the target rows, in order and without repeats.
    fn target_ids(&self, row: i32) -> Vec<String> {
        let rows = self.targets(row);
        let st = self.state.borrow();
        let mut seen = HashSet::new();
        rows.into_iter().filter_map(|i| st.view_ids.get(i).cloned()).filter(|id| seen.insert(id.clone())).collect()
    }

    fn mark_playing(&self) {
        let now = self.state.borrow().now.clone();
        for i in 0..self.tracks.row_count() {
            let mut row = self.tracks.row_data(i).unwrap();
            let playing = now.as_deref() == Some(row.id.as_str());
            if row.playing != playing {
                row.playing = playing;
                self.tracks.set_row_data(i, row);
            }
        }
    }

    fn refresh_peers(&self) {
        let online: HashSet<String> = self.hub.online().into_iter().collect();
        let peers: Vec<PeerItem> = self
            .db
            .lock()
            .unwrap()
            .peers()
            .unwrap_or_default()
            .into_iter()
            .map(|p| PeerItem {
                online: online.contains(&p.device_id),
                id: p.device_id.into(),
                name: p.name.into(),
                last_sync: ago(p.last_sync).into(),
            })
            .collect();
        let ui = self.ui();
        ui.set_peers(ModelRc::new(VecModel::from(peers)));
        ui.set_hub_status(self.state.borrow().hub_status.clone().into());
    }

    fn show_library(&self) {
        let ui = self.ui();
        ui.set_page(0);
        self.clear_selection();
        self.refresh_view();
    }

    fn show_playlist(&self, id: &str) {
        let Some(p) = self.db.lock().unwrap().playlist(id).ok().flatten() else { return };
        let ui = self.ui();
        ui.set_current_playlist_id(p.id.into());
        ui.set_current_playlist_name(p.name.into());
        // Left-over search text would hide songs and shorten the queue, unlike on the phone.
        ui.set_search("".into());
        ui.set_search_open(false);
        ui.set_page(1);
        self.clear_selection();
        self.refresh_view();
    }

    // ---------- playback ----------

    /// Plays row `i`, queueing what `play_ids` holds from that song on.
    fn play_index(&self, i: usize) {
        let Some(at) = self.state.borrow().view_play_at.get(i).copied() else { return };
        self.play_from(at);
    }

    fn play_from(&self, at: usize) {
        let ids = self.state.borrow().play_ids.clone();
        if at >= ids.len() {
            return;
        }
        self.state.borrow_mut().queue.set(ids, at);
        self.play_current_or_skip();
    }

    fn play_all(&self) {
        let len = self.state.borrow().play_ids.len();
        if len == 0 {
            return;
        }
        let start = if self.state.borrow().queue.shuffle { (now_ms() as usize) % len } else { 0 };
        self.play_from(start);
    }

    fn play_current_or_skip(&self) {
        let first = self.state.borrow().queue.current().map(str::to_string);
        if let Some(id) = first {
            if self.play_id(&id) {
                return;
            }
            self.advance(false);
        }
    }

    /// Moves through the queue until a track whose file is here plays.
    fn advance(&self, auto: bool) {
        let tries = self.state.borrow().queue.len().max(1);
        let mut auto = auto;
        for _ in 0..tries {
            let next = self.state.borrow_mut().queue.next(auto);
            match next {
                Some(id) => {
                    if self.play_id(&id) {
                        return;
                    }
                    auto = false;
                }
                None => {
                    self.player.send(Cmd::Pause);
                    return;
                }
            }
        }
    }

    fn prev(&self) {
        if self.state.borrow().position_ms > 3000 {
            self.player.send(Cmd::Seek(0));
            return;
        }
        let id = self.state.borrow_mut().queue.prev();
        if let Some(id) = id {
            self.play_id(&id);
        }
    }

    fn play_id(&self, id: &str) -> bool {
        self.play_id_from(id, 0, false)
    }

    fn play_id_from(&self, id: &str, start_ms: i64, paused: bool) -> bool {
        // Playing something else leaves nothing to undo.
        if self.state.borrow().undo.is_some() {
            self.hide_toast();
        }
        let Some(row) = self.db.lock().unwrap().track(id).ok().flatten() else { return false };
        let Some(path) = row.path.clone().filter(|p| Path::new(p).exists()) else { return false };
        let cover = self.cover_for(id, Path::new(&path));
        self.player.send(Cmd::Load(Load {
            path,
            title: row.track.title.clone(),
            artist: row.track.artist.clone(),
            album: row.track.album.clone(),
            cover: cover.as_ref().map(|c| c.to_string_lossy().to_string()),
            start_ms,
            paused,
        }));
        self.state.borrow_mut().now = Some(id.to_string());
        let ui = self.ui();
        ui.set_np_title(row.track.title.into());
        ui.set_np_artist(row.track.artist.into());
        let thumb = self.state.borrow().thumbs.get(id).cloned().flatten();
        match cover.and_then(|c| slint::Image::load_from_path(&c).ok()).or(thumb) {
            Some(img) => {
                ui.set_np_cover(img);
                ui.set_np_has_cover(true);
            }
            None => ui.set_np_has_cover(false),
        }
        self.mark_playing();
        self.refresh_queue();
        true
    }

    /// Cover art cached as a file (the Windows media overlay needs a file too).
    fn cover_for(&self, id: &str, path: &Path) -> Option<PathBuf> {
        for ext in ["jpg", "png"] {
            let p = self.paths.covers.join(format!("{id}.{ext}"));
            if p.exists() {
                return Some(p);
            }
        }
        let none = self.paths.covers.join(format!("{id}.none"));
        if none.exists() {
            return None;
        }
        match library::cover_art(path) {
            Some(bytes) => {
                let ext = if bytes.starts_with(b"\x89PNG") { "png" } else { "jpg" };
                let p = self.paths.covers.join(format!("{id}.{ext}"));
                std::fs::write(&p, bytes).ok()?;
                Some(p)
            }
            None => {
                let _ = std::fs::write(none, b"");
                None
            }
        }
    }

    fn toggle_play(&self) {
        if self.state.borrow().now.is_none() {
            self.play_all();
        } else {
            self.player.send(Cmd::Toggle);
        }
    }

    fn seek(&self, v: f32) {
        let dur = self.state.borrow().duration_ms;
        if dur > 0 {
            self.player.send(Cmd::Seek((v as f64 * dur as f64) as i64));
        }
    }

    fn toggle_shuffle(&self) {
        let on = {
            let mut st = self.state.borrow_mut();
            let on = !st.queue.shuffle;
            st.queue.set_shuffle(on);
            on
        };
        self.ui().set_shuffle(on);
        self.refresh_queue();
    }

    fn cycle_repeat(&self) {
        let r = {
            let mut st = self.state.borrow_mut();
            st.queue.repeat = st.queue.repeat.cycle();
            st.queue.repeat
        };
        self.ui().set_repeat_mode(r.as_int());
    }

    fn tick(&self) {
        let ui = self.ui();
        let s = self.player.status();
        ui.set_is_playing(s.playing);
        if !ui.get_scrubbing() {
            ui.set_position(if s.duration_ms > 0 { s.position_ms as f32 / s.duration_ms as f32 } else { 0.0 });
            ui.set_pos_text(fmt_ms(s.position_ms).into());
        }
        ui.set_dur_text(fmt_ms(s.duration_ms).into());
        let (ended, next, prev, failed) = {
            let mut st = self.state.borrow_mut();
            st.duration_ms = s.duration_ms;
            st.position_ms = s.position_ms;
            let seen = st.seen;
            st.seen = (s.ended, s.next_requests, s.prev_requests, s.failures);
            (s.ended != seen.0, s.next_requests != seen.1, s.prev_requests != seen.2, s.failures != seen.3)
        };
        if failed {
            let now = self.state.borrow().now.clone();
            let ext = now
                .and_then(|id| self.db.lock().unwrap().track(&id).ok().flatten())
                .and_then(|r| r.path)
                .and_then(|p| Path::new(&p).extension().map(|e| e.to_string_lossy().to_lowercase()))
                .unwrap_or_default();
            let hint = if ["webm", "opus", "ogg", "oga", "mkv"].contains(&ext.as_str()) {
                " Installing \"Web Media Extensions\" from the Microsoft Store adds this format."
            } else {
                ""
            };
            self.toast(format!("Can't play this file: {}.{hint}", s.last_error.trim_end_matches('.')));
        }
        if ended {
            self.advance(true);
        }
        if next {
            self.advance(false);
        }
        if prev {
            self.prev();
        }

        let (code, secs) = self.hub.pair_code();
        ui.set_pair_seconds(secs as i32);
        let changed_code = self.state.borrow().last_code != code;
        if changed_code {
            ui.set_pair_code(format!("{} {}", &code[..3], &code[3..]).into());
            self.state.borrow_mut().last_code = code;
        }
        // "Connected" fades out when a phone stops checking in.
        let ticks = {
            let mut st = self.state.borrow_mut();
            st.ticks += 1;
            st.ticks
        };
        if ticks % 20 == 0 && ui.get_page() == 3 {
            self.refresh_peers();
        }
        let until = self.state.borrow().toast_until;
        if until != 0 && now_ms() > until {
            self.hide_toast();
        }
    }

    // ---------- playlists ----------

    fn ask_new_playlist(&self) {
        let name = self.free_playlist_name();
        self.ask_name("New playlist", &name, "Create", |a, name| a.new_playlist(&name));
    }

    fn ask_rename_playlist(&self) {
        let ui = self.ui();
        let id = ui.get_current_playlist_id().to_string();
        self.ask_name("Rename playlist", &ui.get_current_playlist_name(), "Rename", move |a, name| {
            a.rename_playlist(&id, &name)
        });
    }

    /// "New playlist", or "New playlist 2" and so on when that name is taken.
    fn free_playlist_name(&self) -> String {
        let taken: HashSet<String> = self
            .db
            .lock()
            .unwrap()
            .playlists()
            .unwrap_or_default()
            .into_iter()
            .filter(|p| !p.deleted)
            .map(|p| p.name)
            .collect();
        (1..)
            .map(|n| if n == 1 { "New playlist".to_string() } else { format!("New playlist {n}") })
            .find(|n| !taken.contains(n))
            .unwrap()
    }

    fn new_playlist(&self, name: &str) {
        let p = self.db.lock().unwrap().create_playlist(name, "");
        match p {
            Ok(p) => {
                self.refresh_playlists();
                self.show_playlist(&p.id);
            }
            Err(e) => self.toast(format!("Could not create the playlist: {e}")),
        }
    }

    fn rename_playlist(&self, id: &str, name: &str) {
        let name = name.trim().to_string();
        if name.is_empty() {
            return;
        }
        let _ = self.db.lock().unwrap().edit_playlist(id, |p| {
            p.name = name.clone();
            true
        });
        self.refresh_playlists();
        if self.ui().get_current_playlist_id() == id {
            self.ui().set_current_playlist_name(name.into());
        }
        self.toast("Playlist renamed");
    }

    fn delete_playlist(&self, id: &str) {
        let name = self.db.lock().unwrap().playlist(id).ok().flatten().map(|p| p.name).unwrap_or_default();
        let id = id.to_string();
        self.confirm(
            "Delete playlist",
            format!("Delete the playlist \"{name}\"? The songs stay in your library. This also deletes it on your phone."),
            "Delete",
            move |a| {
                {
                    let db = a.db.lock().unwrap();
                    let _ = db.delete_playlist(&id);
                    let _ = db.delete_meta(&format!("filter:playlist:{id}"));
                }
                a.refresh_playlists();
                a.ui().set_page(4);
                a.clear_selection();
            },
        );
    }

    fn add_rows_to_playlist(&self, row: i32, playlist: &str) {
        let ids = self.target_ids(row);
        if ids.is_empty() {
            return;
        }
        let mut added = 0;
        let mut name = String::new();
        let _ = self.db.lock().unwrap().edit_playlist(playlist, |p| {
            name = p.name.clone();
            for id in &ids {
                if !p.track_ids.contains(id) {
                    p.track_ids.push(id.clone());
                    added += 1;
                }
            }
            added > 0
        });
        self.toast(added_message(added, ids.len(), &name));
        self.refresh_playlists();
        if self.ui().get_page() == 1 {
            self.refresh_view();
        }
    }

    /// Asks for a name, then makes a playlist of the target songs and opens it.
    fn new_playlist_with(&self, row: i32) {
        let ids = self.target_ids(row);
        if ids.is_empty() {
            return;
        }
        let name = self.free_playlist_name();
        self.ask_name("New playlist", &name, "Create", move |a, name| a.make_playlist_with(&name, ids));
    }

    fn make_playlist_with(&self, name: &str, ids: Vec<String>) {
        let made = {
            let db = self.db.lock().unwrap();
            db.create_playlist(name, "").and_then(|p| {
                db.edit_playlist(&p.id, |pl| {
                    pl.track_ids = ids.clone();
                    true
                })?;
                Ok(p)
            })
        };
        match made {
            Ok(p) => {
                self.refresh_playlists();
                self.show_playlist(&p.id);
                self.toast(format!("Made \"{}\" with {}", p.name, songs(ids.len())));
            }
            Err(e) => self.toast(format!("Could not create the playlist: {e}")),
        }
    }

    fn remove_rows(&self, row: i32) {
        if self.ui().get_page() != 1 {
            return;
        }
        let positions: HashSet<usize> = {
            let rows = self.targets(row);
            let st = self.state.borrow();
            rows.iter().filter_map(|&i| st.view_pl_index.get(i).copied()).collect()
        };
        if positions.is_empty() {
            return;
        }
        let id = self.ui().get_current_playlist_id().to_string();
        let _ = self.db.lock().unwrap().edit_playlist(&id, |p| {
            let mut k = 0;
            p.track_ids.retain(|_| {
                k += 1;
                !positions.contains(&(k - 1))
            });
            true
        });
        self.clear_selection();
        self.refresh_playlists();
        self.refresh_view();
    }

    /// Moves the song in row `from` to where row `to` is, as dragging it there shows.
    fn move_in_playlist(&self, from: usize, to: usize) {
        let pos = {
            let st = self.state.borrow();
            match (st.view_pl_index.get(from), st.view_pl_index.get(to)) {
                (Some(&a), Some(&b)) => Some((a, b)),
                _ => None,
            }
        };
        if let Some((a, b)) = pos {
            self.move_entry(a, |_| b);
        }
    }

    fn move_to_end(&self, row: usize, top: bool) {
        let a = self.state.borrow().view_pl_index.get(row).copied();
        if let Some(a) = a {
            self.move_entry(a, |len| if top { 0 } else { len.saturating_sub(1) });
        }
    }

    /// Moves the open playlist's entry at position `from` to the position `to` gives for its length.
    fn move_entry(&self, from: usize, to: impl FnOnce(usize) -> usize) {
        let id = self.ui().get_current_playlist_id().to_string();
        let _ = self.db.lock().unwrap().edit_playlist(&id, |p| {
            let to = to(p.track_ids.len());
            from != to && sort::move_entry(&mut p.track_ids, from, to)
        });
        self.clear_selection();
        self.refresh_view();
    }

    /// Rewrites the open playlist's order, so it plays and syncs that way.
    fn sort_playlist(&self, by: &str) {
        let Some(by) = SortBy::parse(by) else { return };
        let id = self.ui().get_current_playlist_id().to_string();
        {
            let db = self.db.lock().unwrap();
            let rows = db.tracks().unwrap_or_default();
            let map: HashMap<&str, &Track> = rows.iter().map(|r| (r.track.id.as_str(), &r.track)).collect();
            let _ = db.edit_playlist(&id, |p| {
                let sorted = sort::sort_playlist(&p.track_ids, &map, by);
                let changed = sorted != p.track_ids;
                p.track_ids = sorted;
                changed
            });
        }
        self.clear_selection();
        self.refresh_view();
    }

    // ---------- library ----------

    fn play_rows(&self, row: i32) {
        let ids: Vec<String> = {
            let rows = self.targets(row);
            let st = self.state.borrow();
            rows.iter().filter_map(|&i| st.view_ids.get(i).cloned()).collect()
        };
        if ids.is_empty() {
            return;
        }
        self.state.borrow_mut().queue.set(ids, 0);
        self.play_current_or_skip();
    }

    /// Puts songs after the current one (`next`) or at the end of the queue. With nothing
    /// playing they start now.
    fn queue_rows(&self, row: i32, next: bool) {
        let ids = self.target_ids(row);
        if ids.is_empty() {
            return;
        }
        let title = match ids.as_slice() {
            [one] => self.db.lock().unwrap().track(one).ok().flatten().map(|r| format!("\"{}\"", r.track.title)),
            _ => None,
        }
        .unwrap_or_else(|| songs(ids.len()));
        if self.state.borrow().now.is_none() {
            self.state.borrow_mut().queue.set(ids, 0);
            self.play_current_or_skip();
            return;
        }
        self.state.borrow_mut().queue.enqueue(ids, next);
        self.refresh_queue();
        self.toast(if next { format!("{title} will play next") } else { format!("Added {title} to the queue") });
    }

    fn delete_rows(&self, row: i32) {
        let ids = self.target_ids(row);
        let question = match ids.as_slice() {
            [] => return,
            [one] => {
                let title = self.db.lock().unwrap().track(one).ok().flatten().map(|r| r.track.title).unwrap_or_default();
                format!("Delete \"{title}\" from the library? The file is deleted on this PC and, at the next sync, on your phone too.")
            }
            many => format!(
                "Delete {} from the library? Their files are deleted on this PC and, at the next sync, on your phone too.",
                songs(many.len())
            ),
        };
        let title = if ids.len() == 1 { "Delete song" } else { "Delete songs" };
        self.confirm(title, question, "Delete", move |a| a.delete_ids(ids));
    }

    fn delete_ids(&self, ids: Vec<String>) {
        let playing = self.state.borrow().now.clone();
        if playing.as_ref().is_some_and(|id| ids.contains(id)) {
            self.stop_now();
        }
        let mut paths = vec![];
        let mut failed = None;
        {
            let db = self.db.lock().unwrap();
            for id in &ids {
                match db.delete_track(id) {
                    Ok(Some(p)) => paths.push(p),
                    Ok(None) => {}
                    Err(e) => failed = Some(e),
                }
            }
        }
        if let Some(e) = failed {
            self.toast(format!("Could not delete: {e}"));
        }
        // Give the media engine a moment to release a file it was playing.
        self.rt.spawn(async move {
            for _ in 0..10 {
                paths.retain(|p| std::fs::remove_file(p).is_err() && Path::new(p).exists());
                if paths.is_empty() {
                    return;
                }
                tokio::time::sleep(Duration::from_millis(300)).await;
            }
        });
        let gone: HashSet<&String> = ids.iter().collect();
        self.state.borrow_mut().queue.retain(|t| !gone.contains(&t.to_string()));
        self.clear_selection();
        self.refresh_all();
    }

    // ---------- sync ----------

    /// Asks the connected phones to sync right away (they wait on `GET /wait`).
    fn sync_now(&self) {
        let online: HashSet<String> = self.hub.online().into_iter().collect();
        let peers = self.db.lock().unwrap().peers().unwrap_or_default();
        let names: Vec<String> = peers.into_iter().filter(|p| online.contains(&p.device_id)).map(|p| p.name).collect();
        if names.is_empty() {
            self.toast("Your phone isn't connected. Open Songs;Gate on it, on the same Wi-Fi: it syncs as soon as it opens.");
        } else {
            self.hub.request_sync();
            self.toast(format!("Asked {} to sync", names.join(" and ")));
        }
    }

    fn show_in_folder(&self, id: &str) {
        if let Some(p) = self.db.lock().unwrap().track(id).ok().flatten().and_then(|r| r.path) {
            let _ = std::process::Command::new("explorer").raw_arg(format!("/select,\"{p}\"")).spawn();
        }
    }

    fn import_files(&self) {
        let files = self
            .file_dialog()
            .set_title("Import songs or videos")
            .add_filter("Audio and video", MEDIA_EXTENSIONS);
        let Some(files) = with_visible_dialogs(|| files.pick_files()) else {
            return;
        };
        let db = self.db.clone();
        let root = self.root.read().unwrap().clone();
        self.toast(format!("Importing {} files…", files.len()));
        self.rt.spawn_blocking(move || {
            let (mut added, mut dupes, mut failed) = (0, 0, 0);
            for f in files {
                let out = {
                    let db = db.lock().unwrap();
                    library::import_file(&db, &root, &f, None, ImportMode::Copy)
                };
                match out {
                    Ok(ImportOutcome::Added(_)) => added += 1,
                    Ok(ImportOutcome::Duplicate(_)) => dupes += 1,
                    Err(_) => failed += 1,
                }
            }
            post(move |a| {
                let mut msg = format!("Imported {added} songs");
                if dupes > 0 {
                    msg += &format!(", {dupes} already in the library");
                }
                if failed > 0 {
                    msg += &format!(", {failed} failed");
                }
                a.toast(msg);
                a.refresh_all();
            });
        });
    }

    fn rescan(&self, announce: bool) {
        let db = self.db.clone();
        let root = self.root.read().unwrap().clone();
        self.rt.spawn_blocking(move || {
            let report = library::scan(&db, &root);
            post(move |a| {
                match report {
                    Ok(r) if announce || r.added > 0 => a.toast(format!(
                        "Found {} new songs{}",
                        r.added,
                        if r.missing > 0 { format!(", {} files missing (sync will restore them)", r.missing) } else { String::new() }
                    )),
                    Err(e) => a.toast(format!("Could not scan the library folder: {e}")),
                    _ => {}
                }
                a.refresh_all();
            });
        });
    }

    fn choose_library_folder(&self) {
        let Some(dir) = with_visible_dialogs(|| self.file_dialog().set_title("Choose the library folder").pick_folder()) else { return };
        let _ = self.db.lock().unwrap().set_meta("library_root", &dir.to_string_lossy());
        *self.root.write().unwrap() = dir;
        self.refresh_all();
        self.rescan(true);
    }

    fn save_device_name(&self, name: &str) {
        let name = name.trim();
        if name.is_empty() {
            return;
        }
        let id = {
            let db = self.db.lock().unwrap();
            let _ = db.set_meta("device_name", name);
            db.device_id().to_string()
        };
        if let Some(old) = self.mdns.borrow_mut().take() {
            let _ = old.shutdown();
            *self.mdns.borrow_mut() = mdns::advertise(&id, name, port()).ok();
        }
        self.toast("Name saved");
    }

    // ---------- YouTube ----------

    fn load_ytdlp_version(&self) {
        let yt = self.yt.clone();
        self.rt.spawn(async move {
            if let Some(v) = yt.version().await {
                post(move |a| a.ui().set_ytdlp_version(v.into()));
            }
        });
    }

    fn update_ytdlp(&self) {
        let yt = self.yt.clone();
        self.ui().set_yt_status("Updating yt-dlp…".into());
        self.rt.spawn(async move {
            let r = yt.update().await;
            post(move |a| {
                a.ui().set_yt_status(
                    match r {
                        Ok(msg) => msg,
                        Err(e) => format!("Update failed: {e}"),
                    }
                    .into(),
                );
                a.load_ytdlp_version();
            });
        });
    }

    fn yt_sign_in(&self) {
        if let Some(s) = self.sign_in.borrow().as_ref() {
            let _ = s.window.show();
            return;
        }
        match signin::SignIn::open(&self.paths.webview, || post(|a| drop(a.sign_in.borrow_mut().take()))) {
            Ok(s) => {
                let ui = self.ui();
                let (from, to) = (ui.global::<Theme>(), s.window.global::<Theme>());
                to.set_mode(from.get_mode());
                to.set_system_dark(from.get_system_dark());
                *self.sign_in.borrow_mut() = Some(s);
                self.attach_sign_in(0);
            }
            Err(e) => self.toast(format!("Couldn't open the sign-in page: {e}")),
        }
    }

    /// Puts the page in the sign-in window, waiting for Windows to make the window first.
    fn attach_sign_in(&self, tries: u32) {
        // WebView2 runs the message loop while it starts, so the window is taken out of its cell
        // meanwhile (as in `check_sign_in`).
        let Some(mut s) = self.sign_in.borrow_mut().take() else { return };
        match s.attach(|url| post(move |a| a.check_sign_in(&url))) {
            Ok(false) if tries < 100 => {
                Timer::single_shot(Duration::from_millis(50), move || with_app(|a| a.attach_sign_in(tries + 1)));
            }
            Ok(true) => {
                theme::title_bar(s.window.window(), self.ui().global::<Theme>().get_dark());
            }
            r => {
                let _ = s.window.hide();
                let e = r.err().map_or("the window didn't open".to_string(), |e| e.to_string());
                self.toast(format!("Couldn't open the sign-in page: {e}"));
                return;
            }
        }
        if !s.closed() {
            *self.sign_in.borrow_mut() = Some(s);
        }
    }

    /// Saves the sign-in once the page has reached YouTube signed in, from the page with no scripts.
    fn check_sign_in(&self, url: &str) {
        // Reading cookies runs the message loop, so take the window out first: a click handled
        // meanwhile then can't find the cell borrowed.
        let Some(s) = self.sign_in.borrow_mut().take() else { return };
        let file = match s.cookie_file() {
            Some(file) if url.starts_with(youtube::PARK_URL) => file,
            signed_in => {
                if signed_in.is_some() {
                    s.park();
                }
                if !s.closed() {
                    *self.sign_in.borrow_mut() = Some(s);
                }
                return;
            }
        };
        let _ = s.window.hide();
        drop(s);
        match std::fs::write(&self.paths.cookies, file) {
            Ok(()) => {
                self.ui().set_yt_signed_in(true);
                self.toast("Signed in to YouTube");
                self.yt_list(Listing::ForYou);
            }
            Err(e) => self.toast(format!("Couldn't save the sign-in: {e}")),
        }
    }

    fn yt_sign_out(&self) {
        match std::fs::remove_file(&self.paths.cookies) {
            Err(e) if e.kind() != std::io::ErrorKind::NotFound => self.toast(format!("Couldn't sign out: {e}")),
            _ => {
                self.signed_out();
                self.toast("Signed out of YouTube");
            }
        }
    }

    /// Drops the recommendations, which belong to the account, and leaves the For you tab.
    fn signed_out(&self) {
        {
            let mut st = self.state.borrow_mut();
            st.rec_gen += 1;
            st.rec_hits.clear();
            st.pl_gen += 1;
            st.playlists.clear();
        }
        self.recs.set_vec(Vec::new());
        self.playlists.set_vec(Vec::new());
        let ui = self.ui();
        ui.set_yt_signed_in(false);
        ui.set_yt_recs_loading(false);
        ui.set_yt_recs_note("".into());
        ui.set_yt_pls_loading(false);
        ui.set_yt_pls_note("".into());
        if matches!(ui.get_yt_tab(), 0 | 3) {
            ui.set_yt_tab(1);
        }
    }

    /// YouTube can end a session; yt-dlp then saves the cookies without the account.
    fn session_ended(&self) {
        if !self.ui().get_yt_signed_in() {
            return;
        }
        let _ = std::fs::remove_file(&self.paths.cookies);
        self.signed_out();
        self.ui().set_yt_status("YouTube ended the sign-in. Sign in again to see your recommendations and playlists.".into());
    }

    fn set_download(&self, index: usize, status: Option<String>, progress: Option<f32>) {
        if let Some(mut row) = self.downloads.row_data(index) {
            if let Some(s) = status {
                row.status = s.into();
            }
            if let Some(p) = progress {
                row.progress = p;
            }
            self.downloads.set_row_data(index, row);
        }
    }

    /// A link opens the file type choice; anything else searches YouTube.
    fn yt_submit(&self, text: String) {
        let text = text.trim().to_string();
        if text.is_empty() {
            return;
        }
        if text.starts_with("http") {
            self.ui().set_yt_query("".into());
            self.open_picker(text, String::new(), false);
        } else {
            self.yt_list(Listing::Search(text));
        }
    }

    /// Opens on the recommendations when signed in, fetching them the first time.
    fn show_youtube(&self) {
        let ui = self.ui();
        if !ui.get_yt_signed_in() {
            if ui.get_yt_tab() == 0 {
                ui.set_yt_tab(1);
            }
            return;
        }
        if self.results.row_count() == 0 && !ui.get_yt_searching() && ui.get_yt_tab() == 1 {
            ui.set_yt_tab(0);
        }
        if self.recs.row_count() == 0 && !ui.get_yt_recs_loading() {
            self.yt_list(Listing::ForYou);
        }
    }

    fn first_use_note(&self, doing: &str) -> slint::SharedString {
        if self.yt.installed() { doing.into() } else { "Getting yt-dlp (first time only)…".into() }
    }

    /// Fills the Results tab with a search, or the For you tab with the user's recommendations.
    fn yt_list(&self, what: Listing) {
        let for_you = matches!(what, Listing::ForYou);
        let token = {
            let mut st = self.state.borrow_mut();
            let g = if for_you { &mut st.rec_gen } else { &mut st.search_gen };
            *g += 1;
            *g
        };
        let ui = self.ui();
        match &what {
            Listing::ForYou => {
                ui.set_yt_tab(0);
                ui.set_yt_recs_loading(true);
                ui.set_yt_recs_note(self.first_use_note(""));
            }
            Listing::Search(q) => {
                ui.set_yt_tab(1);
                ui.set_yt_status(self.first_use_note("Searching…"));
                ui.set_yt_searching(true);
                ui.set_yt_heading(format!("Results for \u{201c}{q}\u{201d}").into());
            }
        }
        let yt = self.yt.clone();
        let cookies = self.paths.cookies.clone();
        let db = self.db.clone();
        self.rt.spawn(async move {
            let res = match &what {
                Listing::Search(q) => yt.search(q).await,
                Listing::ForYou => yt.recommended(&cookies).await,
            };
            // YouTube can end a session; yt-dlp then saves the cookies without the account.
            let still_signed_in = !for_you
                || tokio::fs::read_to_string(&cookies).await.is_ok_and(|t| youtube::signed_in(&t));
            let hits = match res {
                Ok(h) if still_signed_in => h,
                Ok(_) => {
                    return post(move |a| {
                        // Another listing started meanwhile.
                        if a.state.borrow().rec_gen == token {
                            a.session_ended();
                        }
                    });
                }
                Err(e) => {
                    return post(move |a| {
                        if !a.current(Shelf::of(for_you), token) {
                            return;
                        }
                        let ui = a.ui();
                        if for_you {
                            ui.set_yt_recs_loading(false);
                            ui.set_yt_recs_note(
                                format!("Couldn't get your recommendations: {e}. Updating yt-dlp often fixes this.").into(),
                            );
                        } else {
                            ui.set_yt_searching(false);
                            ui.set_yt_status(format!("Search failed: {e}. Updating yt-dlp often fixes this.").into());
                        }
                    });
                }
            };
            let any = !hits.is_empty();
            let hits: Vec<Hit> = if for_you {
                // Songs already in the library aren't worth recommending.
                let have = library_video_ids(&db.lock().unwrap());
                hits.into_iter().filter(|h| !have.contains(&h.id)).collect()
            } else {
                hits
            };
            let urls: Vec<String> = hits.iter().map(|h| h.url.clone()).collect();
            post(move |a| {
                if !a.current(Shelf::of(for_you), token) {
                    return;
                }
                let ui = a.ui();
                if for_you {
                    ui.set_yt_recs_loading(false);
                    ui.set_yt_recs_note(
                        if !any {
                            "YouTube Music has no mix for this account yet. It makes one from the music you play on YouTube and YouTube Music."
                        } else if hits.is_empty() {
                            "You already have every song in your YouTube Music mix. YouTube Music changes it now and then; Refresh to look again."
                        } else {
                            ""
                        }
                        .into(),
                    );
                } else {
                    ui.set_yt_searching(false);
                    ui.set_yt_status(if hits.is_empty() { "No videos found." } else { "" }.into());
                }
                let model = a.model(Shelf::of(for_you));
                model.set_vec(hits.iter().map(result_row).collect::<Vec<_>>());
                for h in &hits {
                    a.load_thumb(Shelf::of(for_you), token, h);
                }
                let mut st = a.state.borrow_mut();
                *(if for_you { &mut st.rec_hits } else { &mut st.hits }) = hits;
            });
            // Fill in channels, views and lengths a few at a time, top results first.
            for w in 0..DETAIL_WORKERS {
                let urls: Vec<String> = urls.iter().skip(w).step_by(DETAIL_WORKERS).cloned().collect();
                let yt = yt.clone();
                tokio::spawn(async move {
                    let _ = yt.details(&urls, |d| post(move |a| a.set_details(for_you, token, d))).await;
                });
            }
        });
    }

    /// Fetches a result's thumbnail, or takes it from the cache, and shows it.
    fn load_thumb(&self, shelf: Shelf, token: u64, hit: &Hit) {
        if hit.thumbnail.is_empty() {
            return;
        }
        let (url, id) = (hit.thumbnail.clone(), hit.id.clone());
        let path = self.paths.thumbs.join(format!("{}.jpg", file_key(&id)));
        self.rt.spawn(async move {
            if !path.exists() && ytdlp::fetch_to(&url, &path).await.is_err() {
                return;
            }
            post(move |a| a.set_thumb(shelf, token, &id, &path));
        });
    }

    /// Whether `token` is still the latest listing of `shelf`.
    fn current(&self, shelf: Shelf, token: u64) -> bool {
        let st = self.state.borrow();
        token
            == match shelf {
                Shelf::Results => st.search_gen,
                Shelf::ForYou => st.rec_gen,
                Shelf::Playlists => st.pl_gen,
            }
    }

    fn model(&self, shelf: Shelf) -> &VecModel<ResultItem> {
        match shelf {
            Shelf::Results => &self.results,
            Shelf::ForYou => &self.recs,
            Shelf::Playlists => &self.playlists,
        }
    }

    fn set_details(&self, for_you: bool, token: u64, d: Details) {
        if !self.current(Shelf::of(for_you), token) {
            return;
        }
        let updated = {
            let mut st = self.state.borrow_mut();
            let hits = if for_you { &mut st.rec_hits } else { &mut st.hits };
            hits.iter().position(|h| h.id == d.id).map(|i| {
                hits[i].add_details(&d);
                (i, hits[i].clone())
            })
        };
        let Some((i, hit)) = updated else { return };
        let model = self.model(Shelf::of(for_you));
        if let Some(mut row) = model.row_data(i) {
            row.channel = hit.channel.into();
            row.info = hit.info.into();
            model.set_row_data(i, row);
        }
    }

    /// Takes a video out of For you once it is in the library.
    fn drop_rec(&self, video_id: &str) {
        let at = {
            let mut st = self.state.borrow_mut();
            let at = st.rec_hits.iter().position(|h| h.id == video_id);
            if let Some(i) = at {
                st.rec_hits.remove(i);
            }
            at
        };
        if let Some(i) = at {
            self.recs.remove(i);
        }
    }

    fn set_thumb(&self, shelf: Shelf, token: u64, id: &str, path: &Path) {
        if !self.current(shelf, token) {
            return;
        }
        let index = {
            let st = self.state.borrow();
            let hits = match shelf {
                Shelf::Results => &st.hits,
                Shelf::ForYou => &st.rec_hits,
                Shelf::Playlists => &st.playlists,
            };
            hits.iter().position(|h| h.id == id)
        };
        let Some(index) = index else { return };
        let model = self.model(shelf);
        let (Some(mut row), Ok(img)) = (model.row_data(index), slint::Image::load_from_path(path)) else { return };
        row.thumb = img;
        row.has_thumb = true;
        model.set_row_data(index, row);
    }

    fn yt_open_result(&self, for_you: bool, index: usize) {
        let hit = {
            let st = self.state.borrow();
            if for_you { st.rec_hits.get(index).cloned() } else { st.hits.get(index).cloned() }
        };
        if let Some(h) = hit {
            self.open_picker(h.url, h.title, false);
        }
    }

    /// Shows the Playlists tab, fetching the account's playlists the first time or on `refresh`.
    fn yt_load_playlists(&self, refresh: bool) {
        let ui = self.ui();
        ui.set_yt_tab(3);
        if ui.get_yt_pls_loading() || (!refresh && self.playlists.row_count() > 0) {
            return;
        }
        let token = {
            let mut st = self.state.borrow_mut();
            st.pl_gen += 1;
            st.pl_gen
        };
        ui.set_yt_pls_loading(true);
        ui.set_yt_pls_note(self.first_use_note(""));
        let yt = self.yt.clone();
        let cookies = self.paths.cookies.clone();
        self.rt.spawn(async move {
            let res = yt.account_playlists(&cookies).await;
            let still_signed_in = tokio::fs::read_to_string(&cookies).await.is_ok_and(|t| youtube::signed_in(&t));
            post(move |a| {
                if !a.current(Shelf::Playlists, token) {
                    return;
                }
                let ui = a.ui();
                ui.set_yt_pls_loading(false);
                let hits = match res {
                    Ok(_) if !still_signed_in => return a.session_ended(),
                    Ok(h) => h,
                    Err(e) => {
                        return ui.set_yt_pls_note(
                            format!("Couldn't get your playlists: {e}. Updating yt-dlp often fixes this.").into(),
                        );
                    }
                };
                ui.set_yt_pls_note("".into());
                a.playlists.set_vec(hits.iter().map(result_row).collect::<Vec<_>>());
                for h in &hits {
                    a.load_thumb(Shelf::Playlists, token, h);
                }
                a.state.borrow_mut().playlists = hits;
            });
        });
    }

    /// Opens one of the account's playlists in the picker, signed in so private ones open too.
    fn yt_open_playlist(&self, index: usize) {
        let hit = self.state.borrow().playlists.get(index).cloned();
        if let Some(h) = hit {
            self.open_picker(h.url, h.title, true);
        }
    }

    /// Looks the link up and shows the file types and qualities it can be saved in. `signed_in`
    /// looks it up with the account's cookies, for its private playlists.
    fn open_picker(&self, url: String, title: String, signed_in: bool) {
        let token = {
            let mut st = self.state.borrow_mut();
            st.picker_gen += 1;
            st.pending = None;
            st.picker_gen
        };
        let ui = self.ui();
        ui.set_picker_title(if title.is_empty() { "Looking up the link…".into() } else { title.into() });
        ui.set_picker_note(self.first_use_note("Getting the available formats…"));
        ui.set_picker_choices(ModelRc::new(VecModel::<ChoiceItem>::default()));
        ui.set_picker_loading(true);
        ui.set_picker_open(true);
        let yt = self.yt.clone();
        let cookies = signed_in.then(|| self.paths.cookies.clone());
        self.rt.spawn(async move {
            let res = yt.probe(&url, cookies.as_deref()).await;
            let ended = match &cookies {
                Some(c) => !tokio::fs::read_to_string(c).await.is_ok_and(|t| youtube::signed_in(&t)),
                None => false,
            };
            let has_ffmpeg = yt.has_ffmpeg();
            post(move |a| {
                if a.state.borrow().picker_gen != token {
                    return;
                }
                let ui = a.ui();
                if ended {
                    ui.set_picker_open(false);
                    return a.session_ended();
                }
                ui.set_picker_loading(false);
                let probe = match res {
                    Ok(p) if !p.entries.is_empty() => p,
                    Ok(_) => return ui.set_picker_note("No videos found at that link.".into()),
                    Err(e) => return ui.set_picker_note(format!("Couldn't read that link: {e}").into()),
                };
                let items: Vec<ChoiceItem> = probe
                    .choices
                    .iter()
                    .map(|c| ChoiceItem {
                        label: c.label.clone().into(),
                        size: if probe.is_playlist { String::new() } else { c.size_text() }.into(),
                        note: if c.needs_ffmpeg && !has_ffmpeg { "gets ffmpeg first (about 90 MB, once)" } else { "" }.into(),
                        video: c.video,
                    })
                    .collect();
                ui.set_picker_title(probe.title.clone().into());
                ui.set_picker_note(
                    if probe.is_playlist {
                        format!(
                            "Playlist with {} videos. Each video is saved in the format you pick, and a matching playlist is made.",
                            probe.entries.len()
                        )
                    } else {
                        "Pick a file type and quality. Video files play as sound in Songs;Gate, and every file syncs to your phone.".into()
                    }
                    .into(),
                );
                ui.set_picker_choices(ModelRc::new(VecModel::from(items)));
                a.state.borrow_mut().pending = Some((url, probe));
            });
        });
    }

    fn yt_pick(&self, index: usize) {
        let Some((url, probe)) = self.state.borrow_mut().pending.take() else { return };
        let Some(choice) = probe.choices.get(index).cloned() else { return };
        self.ui().set_picker_open(false);
        self.yt_download(url, probe, choice);
    }

    fn yt_download(&self, url: String, probe: Probe, choice: Choice) {
        let yt = self.yt.clone();
        let db = self.db.clone();
        let root = self.root.clone();
        let lock = self.yt_lock.clone();
        let dl_dir = self.paths.downloads.join(uuid_like());
        // Only a deliberate choice of another format downloads a video again.
        let same_ext = (choice != Choice::default_audio()).then(|| choice.ext.clone());
        self.rt.spawn(async move {
            let playlist_id = if probe.is_playlist {
                let db = db.lock().unwrap();
                match db.playlist_by_source(&url).ok().flatten() {
                    Some(p) => Some(p.id),
                    None => db.create_playlist(&probe.title, &url).ok().map(|p| p.id),
                }
            } else {
                None
            };
            let (tx, rx) = std::sync::mpsc::channel::<usize>();
            let entries = probe.entries.clone();
            let title = probe.title.clone();
            let is_pl = probe.is_playlist;
            post(move |a| {
                let base = a.downloads.row_count();
                for e in &entries {
                    a.downloads.push(DownloadItem {
                        title: e.title.clone().into(),
                        status: "Waiting".into(),
                        progress: 0.0,
                    });
                }
                let _ = tx.send(base);
                a.ui().set_yt_tab(2);
                a.ui().set_yt_status(
                    if is_pl {
                        format!("Downloading {} songs from \"{title}\"", entries.len())
                    } else {
                        "Downloading…".to_string()
                    }
                    .into(),
                );
                if is_pl {
                    a.refresh_playlists();
                }
            });
            let base = tokio::task::spawn_blocking(move || rx.recv().unwrap_or(0)).await.unwrap_or(0);
            let _guard = lock.lock().await;
            if choice.needs_ffmpeg && !yt.has_ffmpeg() {
                post(|a| a.ui().set_yt_status("Getting ffmpeg (first time only)…".into()));
                let last = std::sync::atomic::AtomicU32::new(0);
                let got = yt
                    .ensure_ffmpeg(|p| {
                        let pct = (p * 100.0) as u32;
                        if pct != last.swap(pct, std::sync::atomic::Ordering::Relaxed) {
                            post(move |a| a.ui().set_yt_status(format!("Getting ffmpeg (first time only)… {pct}%").into()));
                        }
                    })
                    .await;
                if let Err(e) = got {
                    let n = probe.entries.len();
                    return post(move |a| {
                        for k in 0..n {
                            a.set_download(base + k, Some("Not downloaded: ffmpeg is missing".into()), Some(0.0));
                        }
                        a.ui().set_yt_status(format!("Couldn't get ffmpeg: {e}. Pick M4A or Opus, which don't need it.").into());
                    });
                }
            }
            let (mut ok, mut skipped, mut failed) = (0, 0, 0);
            for (k, e) in probe.entries.iter().enumerate() {
                let row = base + k;
                // Skip videos downloaded before, on this PC or on the phone.
                let existing = existing_download(&db.lock().unwrap(), &e.id, same_ext.as_deref());
                if let Some(id) = existing {
                    if let Some(pl) = &playlist_id {
                        let db = db.lock().unwrap();
                        let _ = add_to_playlist(&db, pl, &id);
                    }
                    skipped += 1;
                    let video = e.id.clone();
                    post(move |a| {
                        a.set_download(row, Some("Already in your library".into()), Some(1.0));
                        a.drop_rec(&video);
                        a.refresh_all();
                    });
                    continue;
                }
                post(move |a| a.set_download(row, Some("Downloading".into()), Some(0.0)));
                let last = std::sync::atomic::AtomicU32::new(0);
                let res = yt
                    .download(&e.url, &dl_dir, &choice, |p| {
                        let pct = (p * 100.0) as u32;
                        if pct != last.swap(pct, std::sync::atomic::Ordering::Relaxed) {
                            post(move |a| a.set_download(row, Some(format!("Downloading {pct}%")), Some(p)));
                        }
                    })
                    .await;
                let outcome = match res {
                    Ok(file) => {
                        let db = db.clone();
                        let root = root.read().unwrap().clone();
                        let (title, artist) = (e.title.clone(), e.artist.clone());
                        let pl = playlist_id.clone();
                        tokio::task::spawn_blocking(move || -> anyhow::Result<bool> {
                            let mut meta = library::read_meta(&file);
                            meta.title = title;
                            if meta.artist.is_empty() || meta.artist == "NA" {
                                meta.artist = artist;
                            }
                            let db = db.lock().unwrap();
                            let out = library::import_file(&db, &root, &file, Some(meta), ImportMode::Move)?;
                            let (id, fresh) = match out {
                                ImportOutcome::Added(id) => (id, true),
                                ImportOutcome::Duplicate(id) => (id, false),
                            };
                            if let Some(pl) = pl {
                                add_to_playlist(&db, &pl, &id)?;
                            }
                            Ok(fresh)
                        })
                        .await
                        .map_err(anyhow::Error::from)
                        .and_then(|r| r)
                    }
                    Err(err) => Err(err),
                };
                let in_library = outcome.is_ok();
                let status = match outcome {
                    Ok(true) => {
                        ok += 1;
                        "Done".to_string()
                    }
                    Ok(false) => {
                        skipped += 1;
                        "Already in your library".to_string()
                    }
                    Err(err) => {
                        failed += 1;
                        format!("Failed: {err}")
                    }
                };
                let video = e.id.clone();
                post(move |a| {
                    a.set_download(row, Some(status), Some(1.0));
                    if in_library {
                        a.drop_rec(&video);
                    }
                    a.refresh_all();
                });
            }
            let _ = tokio::fs::remove_dir_all(&dl_dir).await;
            post(move |a| {
                a.ui().set_yt_status(finished_message(ok, skipped, failed).into());
                a.load_ytdlp_version();
            });
        });
    }
}

/// The list thumbnail of a song: from the disk cache, its cover art, or for a YouTube
/// download without art, the video's thumbnail. `None` when it can't be known yet.
async fn make_thumb(dir: PathBuf, job: ThumbJob) -> Option<Option<art::RgbaImage>> {
    enum Step {
        Done(Option<art::RgbaImage>),
        Fetch(String),
        NotYet,
    }
    let here = job.path.as_ref().is_some_and(|p| p.exists());
    let step = {
        let dir = dir.clone();
        let (id, path, file_name) = (job.id.clone(), job.path.clone(), job.file_name.clone());
        tokio::task::spawn_blocking(move || match art::cached(&dir, &id) {
            Cached::Image(img) => Step::Done(Some(img)),
            Cached::NoArt => Step::Done(None),
            Cached::Unknown => {
                if let Some(cover) = path.filter(|_| here).and_then(|p| library::cover_art(&p)) {
                    return Step::Done(art::store(&dir, &id, Some(&cover)));
                }
                match youtube::file_video_id(&file_name) {
                    Some(v) => Step::Fetch(youtube::thumbnail_url(v)),
                    None if here => Step::Done(art::store(&dir, &id, None)),
                    None => Step::NotYet,
                }
            }
        })
        .await
        .ok()?
    };
    match step {
        Step::Done(img) => Some(img),
        Step::NotYet => None,
        Step::Fetch(url) => match ytdlp::fetch(&url).await {
            Ok(bytes) => tokio::task::spawn_blocking(move || art::store(&dir, &job.id, Some(&bytes))).await.ok(),
            // Offline: no thumbnail this time, and no note on disk, so it's tried again next run.
            Err(_) => Some(None),
        },
    }
}

fn finished_message(ok: usize, skipped: usize, failed: usize) -> String {
    let mut parts = vec![format!("{ok} downloaded")];
    if skipped > 0 {
        parts.push(format!("{skipped} already in your library"));
    }
    if failed > 0 {
        parts.push(format!("{failed} failed"));
    }
    let mut msg = format!("Finished: {}.", parts.join(", "));
    if failed > 0 {
        msg.push_str(" Updating yt-dlp often fixes failures.");
    }
    msg
}

/// The track already made from this YouTube video, found by the "[id]" in its file name,
/// and when `ext` is given, only a file of that type.
fn existing_download(db: &Db, video_id: &str, ext: Option<&str>) -> Option<String> {
    if video_id.is_empty() {
        return None;
    }
    let tag = format!("[{video_id}]");
    let suffix = ext.map(|e| format!(".{}", e.to_ascii_lowercase()));
    db.tracks()
        .ok()?
        .into_iter()
        .find(|t| {
            t.track.file_name.contains(&tag)
                && suffix.as_ref().is_none_or(|s| t.track.file_name.to_ascii_lowercase().ends_with(s.as_str()))
        })
        .map(|t| t.track.id)
}

/// The YouTube videos in the library, by the "[id]" that ends their file names.
fn library_video_ids(db: &Db) -> HashSet<String> {
    db.tracks()
        .unwrap_or_default()
        .iter()
        .filter_map(|t| youtube::file_video_id(&t.track.file_name))
        .map(str::to_string)
        .collect()
}

fn result_row(h: &Hit) -> ResultItem {
    ResultItem {
        title: h.title.clone().into(),
        channel: h.channel.clone().into(),
        info: h.info.clone().into(),
        views: h.views.map(youtube::fmt_views).unwrap_or_default().into(),
        length: h.duration.filter(|d| *d > 0.0).map(youtube::fmt_duration).unwrap_or_default().into(),
        thumb: Default::default(),
        has_thumb: false,
    }
}

/// A video id made safe for a file name.
fn file_key(id: &str) -> String {
    id.chars().map(|c| if c.is_ascii_alphanumeric() || c == '-' || c == '_' { c } else { '_' }).collect()
}

/// Runs a native dialog and meanwhile makes sure Windows shows it. Started from some
/// launchers, the app's dialogs came up hidden, leaving it waiting on a window nobody could see.
fn with_visible_dialogs<T>(f: impl FnOnce() -> T) -> T {
    use std::sync::atomic::{AtomicBool, Ordering};
    use windows::Win32::Foundation::LPARAM;
    use windows::Win32::System::Threading::GetCurrentThreadId;
    use windows::Win32::UI::WindowsAndMessaging::EnumThreadWindows;

    let thread = unsafe { GetCurrentThreadId() };
    let done = Arc::new(AtomicBool::new(false));
    let watching = done.clone();
    std::thread::spawn(move || {
        while !watching.load(Ordering::Relaxed) {
            unsafe {
                let _ = EnumThreadWindows(thread, Some(reveal_dialog), LPARAM(0));
            }
            std::thread::sleep(Duration::from_millis(150));
        }
    });
    let out = f();
    done.store(true, Ordering::Relaxed);
    out
}

unsafe extern "system" fn reveal_dialog(
    hwnd: windows::Win32::Foundation::HWND,
    _: windows::Win32::Foundation::LPARAM,
) -> windows::core::BOOL {
    use windows::Win32::UI::WindowsAndMessaging::{GetClassNameW, IsWindowVisible, SW_SHOW, SetForegroundWindow, ShowWindow};
    let mut class = [0u16; 16];
    let n = unsafe { GetClassNameW(hwnd, &mut class) };
    // "#32770" is the class of standard dialogs, the file picker included.
    if String::from_utf16_lossy(&class[..n.max(0) as usize]) == "#32770" && !unsafe { IsWindowVisible(hwnd) }.as_bool() {
        unsafe {
            let _ = ShowWindow(hwnd, SW_SHOW);
            let _ = SetForegroundWindow(hwnd);
        }
    }
    true.into()
}

fn songs(n: usize) -> String {
    if n == 1 { "1 song".into() } else { format!("{n} songs") }
}

fn added_message(added: usize, asked: usize, playlist: &str) -> String {
    match (added, asked) {
        (0, 1) => format!("Already in {playlist}"),
        (0, _) => format!("All of them are already in {playlist}"),
        (1, 1) => format!("Added to {playlist}"),
        (a, n) if a == n => format!("Added {} to {playlist}", songs(a)),
        (a, n) => format!("Added {} to {playlist} ({} already there)", songs(a), n - a),
    }
}

fn add_to_playlist(db: &Db, playlist_id: &str, track_id: &str) -> anyhow::Result<()> {
    db.edit_playlist(playlist_id, |p| {
        if p.track_ids.iter().any(|t| t == track_id) {
            false
        } else {
            p.track_ids.push(track_id.to_string());
            true
        }
    })
}

fn uuid_like() -> String {
    format!("{:x}", now_ms())
}
