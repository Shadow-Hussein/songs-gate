# CLAUDE.md

Songs;Gate is an audio player for Windows, Android and iPhone that keeps songs and playlists the same on every device over the home Wi-Fi. It plays audio only (video files play as sound); the PC and Android apps also download audio from YouTube. See [README.md](README.md) for features, building and releasing, and [docs/sync-protocol.md](docs/sync-protocol.md) for how sync works.

## Git branches

- Don't commit until the user says so. Leave changes uncommitted when a task is done, and commit only when asked.
- Work directly on `main`. Commit to `main`, and don't create feature branches.
- Use a different branch only when explicitly told to work in that branch.

## Names

"Songs;Gate" is the name users see: window title, app label, notifications, README. A semicolon isn't allowed in repo names, Android package ids or many paths, so identifiers use `songs-gate` (repo), `SongsGate` (folders, file names) and `songsgate` (crates, package `com.songsgate.player`, mDNS `_songsgate._tcp`).

## Commands

From the repo root, in PowerShell.

| Command | What it does |
| --- | --- |
| `cd windows; cargo test --workspace` | Windows unit tests (core and app) |
| `cd windows; cargo clippy --workspace --all-targets -- -D warnings` | Windows lints |
| `cd windows; cargo run -p songsgate-app` | Run the Windows app (debug) |
| `cd windows; cargo build --release -p songsgate-app` | Release exe in `windows\target\release` |
| `cd android; .\gradlew :app:testDebugUnitTest` | Android unit tests |
| `cd android; .\gradlew :app:assembleDebug` | Debug APK |
| `cd android; .\gradlew :app:assembleRelease` | Release APK, shrunk with R8 and signed with the key in `android\signing\` |
| `cd ios/SongsGateCore; swift test` | iPhone core tests (macOS only) |
| `cd ios; xcodegen generate` | Makes `SongsGate.xcodeproj` from `project.yml` (macOS only) |

Gradle needs JDK 17 or newer; Android Studio's is at `C:\Program Files\Android\Android Studio\jbr` (set `JAVA_HOME` to it).

Before calling a change done, run what CI runs ([ci.yml](.github/workflows/ci.yml)): the Windows clippy and tests, and the Android unit tests and `assembleRelease`. All must pass. The iPhone app can't be built on this Windows PC: CI's `ios` job (macOS runner) runs its core tests and builds it, so check that job after pushing iPhone changes.

## Layout

- `docs/sync-protocol.md` is the single source of truth for sync. Both apps implement it; if code and the document disagree, fix one of them.
- `docs/test-vectors/merge.json` holds merge and clock cases that both the Rust and the Kotlin tests run; `youtube.json` does the same for YouTube search results, the For you mix, the account's playlists, format choices and the sign-in cookies file.
- `windows/songsgate-core`: no UI. Database (`db.rs`, SQLite), clock (`clock.rs`), merge (`merge.rs`), library import and scan (`library.rs`), the sync hub's HTTP server (`server.rs`, axum), mDNS advertising (`mdns.rs`) and yt-dlp output parsing (`youtube.rs`). All unit tested.
- `windows/songsgate-app`: the Slint UI (`ui/app.slint`), the app (`main.rs`), the player (`player.rs`, WinRT `MediaPlayer` on its own thread), the play queue (`queue.rs`), yt-dlp and ffmpeg handling (`ytdlp.rs`) and the YouTube sign-in window (`signin.rs`, WebView2 through wry).
- `android/app/src/main/java/com/songsgate/player`: `data/` (SQLite, the library folder, the phone's media list), `sync/` (merge, sync client, NSD discovery, WorkManager job), `player/` (Media3 service and controller), `yt/` (youtubedl-android with its ffmpeg, format choices, YouTube sign-in cookies in `Account.kt`), `ui/` (Compose screens).
- `ios/SongsGateCore`: Swift package with no UI, tested with `swift test` against the shared test vectors: models, merge and clock, sort, filter, the play queue (`PlayQueue.swift`), the database (`Db.swift`, SQLite3) and the sync client.
- `ios/SongsGate`: the SwiftUI app: library folder (`Library.swift`), AVPlayer playback (`Player.swift`), Bonjour discovery (`Discovery.swift`), `SyncManager.swift` and the screens. `ios/project.yml` is the XcodeGen spec; the `.xcodeproj` is generated and gitignored. No YouTube on iPhone (yt-dlp can't run there).

## Architecture

- **The PC is the hub, the phones are clients** (Android and iPhone work the same way). The Windows app runs the HTTP server on port 52801 and advertises it over mDNS. The phone finds it, pairs once with a 6-digit code, and drives every sync run: pull changes, push its own, download and upload missing files, delete files whose tracks are tombstoned.
- **A track's id is the SHA-256 of its file**, so the same file added on both devices is one track. Playlists have UUIDs and an ordered list of track ids.
- **Live sync:** while the phone app is on screen it keeps a `GET /wait` long poll open. The hub answers when it has a newer record for that phone, or when **Sync now** is clicked on the PC, and the phone then runs a normal sync. Library changes on the phone (`Library.onLocalChange`) sync after a 3-second pause.
- **Last writer wins per record**, by a hybrid logical clock stamp, with the device id breaking ties. Deletions are tombstones and are never removed, so they can sync.
- **Windows UI thread:** the `App` lives in a thread-local. `with_app` runs code with it on the UI thread; `post` schedules code onto the UI thread from any other thread (tokio tasks, the player thread). Database access goes through `Arc<Mutex<Db>>`; hold the lock briefly and never across an `.await`.
- **Playback is audio only by design:** Windows never attaches a video surface to the `MediaPlayer`, and Android disables video tracks in ExoPlayer. Keep it that way.
- **YouTube downloads** are saved as m4a unless the user picks another file type and quality. Only offer formats both devices play (no WMV). The choices and search parsing live in `songsgate-core/src/youtube.rs` and Android `yt/Formats.kt`, checked by the shared `docs/test-vectors/youtube.json`; change both together. File names end in `[video id]`, and both apps use that to skip videos already in the library (of the same file type, when a format was picked); keep the id in the output template.
- **Android library folder** is the app's own folder unless the user picks one, which needs "All files access" (`MANAGE_EXTERNAL_STORAGE`) so `java.io.File` paths keep working. `Library.rescan` does nothing while that access is missing, so a revoked permission never marks every song as missing.

## Conventions

### Changing the sync protocol

1. Update `docs/sync-protocol.md` first.
2. Change both apps: `songsgate-core` (`server.rs`, `db.rs`, `merge.rs`) and Android `sync/` and `data/Db.kt`.
3. Add cases to `docs/test-vectors/merge.json` when merge or clock rules change; both test suites pick them up.
4. Keep old clients working, or bump `PROTOCOL` in `songsgate-core/src/lib.rs` and handle the mismatch.

### Releasing

Push a tag like `v0.2.0`; the [Release workflow](.github/workflows/release.yml) builds, tests and publishes both apps. The tag sets the version of both (Android `versionCode` = major × 10000 + minor × 100 + patch), so each release needs a higher version. Bump `version` in `windows/songsgate-app/Cargo.toml`, the fallback in `android/app/build.gradle.kts` and `MARKETING_VERSION`/`CURRENT_PROJECT_VERSION` in `ios/project.yml` to match in the same commit. Each build job uploads its file straight to a draft release, published once all three are built; nothing goes to Actions artifacts (CI uploads none either).

The iPhone `.ipa` is unsigned (no Apple Developer account); users install it with AltStore or Sideloadly, which sign it with their Apple ID.

### Signing

Every Android release must be signed with the same key, or phones refuse the update. The key is in `android/signing/` (git-ignored) and in the repository secrets `SONGSGATE_KEYSTORE_BASE64`, `SONGSGATE_KEYSTORE_PASSWORD`, `SONGSGATE_KEY_ALIAS` and `SONGSGATE_KEY_PASSWORD`. Never commit the `signing` folder, print its passwords, or replace the key.

### Code style

- Comments explain why, not what, and are short.
- Keep logic that can be tested without a UI (merge, clock, parsing, database) in `songsgate-core` or Android `data/` and `sync/`, with tests next to it.
- Commit subjects are imperative and plain ("Skip YouTube videos already in the library"); the body says what changed and why. Update `README.md` in the same commit when user-visible behavior changes.

## Testing on one PC

- `SONGSGATE_HOME=<folder>` keeps the Windows app's database and library in that folder, away from the real library.
- `SONGSGATE_BIND=127.0.0.1` serves only this PC; an Android emulator reaches it at `10.0.2.2:52801`. Pair by typing the address: the emulator may discover the real PC over mDNS, so don't pick that one.
- `SONGSGATE_PORT=52811` runs a test copy beside the real app (which holds 52801); pair with `10.0.2.2:52811`.
- After any change that could be affected by R8 (new library, reflection, serialization), install the **release** APK and run it; the debug build doesn't shrink code.

## Gotchas

- yt-dlp writes in the Windows code page when its output is piped, which breaks titles with characters like "–". Always pass `--encoding utf-8` (done in `YtDlp::command`) and read its output as bytes.
- YouTube breaks old yt-dlp versions quickly. Windows fetches the latest `yt-dlp.exe` on first use; Android updates its bundled copy on first use and weekly. HTTP 403 errors on download usually mean yt-dlp is out of date.
- R8 strips constructors that libraries create by reflection. WorkManager's Room database needed a keep rule in `proguard-rules.pro`; youtubedl-android, Jackson and commons-compress (youtubedl-android unzips Python and ffmpeg with it) are kept there too.
- Flat yt-dlp searches (`ytsearchN:` with `--flat-playlist`) no longer include the channel or the view count. Both apps fill them in afterwards with `-O` lookups of a few videos at a time (`DETAILS_TEMPLATE`, which also gives the length).
- For you is YouTube Music's "My Supermix" playlist (`RECOMMENDED_FEED`), minus videos whose id is already in a library file name. The home page feed (`:ytrec`) was almost all non-music for a real account, and yt-dlp can't read YouTube Music's home page. yt-dlp lists the mix's songs with `music.youtube.com/shorts/` links, so `parse_recommended` / `Formats.parseRecommended` turn them into watch links.
- The Playlists tab lists `ACCOUNT_PLAYLISTS` (`feed/playlists`) after Liked music (`LIKED_MUSIC_URL`, which that page leaves out), parsed by `parse_account_playlists` / `Formats.parseAccountPlaylists`; Saved Shorts is left out. Opening one looks it up with the cookies, since Watch later, Liked videos and private playlists need them, but its videos download without them.
- On Android, a Media3 custom command can reach the session before a `setMediaItems` sent just ahead of it. `PlaybackService` therefore redraws the shuffle order (picked song first) when the new list lands in the player, flagged in `onSetMediaItems`, not from a command sent by `PlayerController`.
- `if let Some(x) = f(&db.lock().unwrap())` keeps the lock for the whole block. Bind the result to a variable first, or locking again inside deadlocks.
- In Slint, list rows inside a `ContextMenuArea` collapse unless the area has an explicit height.
- A new Slint window has no native handle right after `show()`; the sign-in window retries attaching WebView2 on a timer until it does. WebView2 and reading its cookies run the message loop, so take the `SignIn` out of its `RefCell` first.
- Save YouTube sign-in cookies only from `PARK_URL` (`robots.txt`, no scripts). Cookies copied while a YouTube page was still running got the session ended by Google the first time yt-dlp used them. Only the recommendations (`RECOMMENDED_FEED`), the account's playlists and looking one of them up pass `--cookies`; yt-dlp writes changed cookies back to the file, and both apps sign out if the account cookies are gone afterwards.
- With a very long checkout path, the MSVC linker fails with LNK1104. Set `CARGO_TARGET_DIR` to a short folder.
- If Gradle fails to connect to the Kotlin daemon, add `-Pkotlin.compiler.execution.strategy=in-process`.
- iPhone paths in the database are relative to the Documents folder, since an iOS app's container path changes when the app is updated. The app needs `NSBonjourServices` and `NSLocalNetworkUsageDescription` in `Info.plist` for discovery and LAN access, and `UIFileSharingEnabled` so the Files app shows the library folder.
- `windows/target/` and Android `build/` folders are generated and gitignored. Don't edit or commit them.
- The graphify graph in `graphify-out/` is committed (only its cache, `manifest.json` and dated backups are ignored). Never edit it by hand: after changing code, run `graphify update .` and commit the updated graph with the change.
- Graphify's Kotlin parser treats `open` as the keyword even where Kotlin allows it as a name, and then drops the whole file from the graph. Don't name variables or parameters `open` in Kotlin (use `menuOpen`, `onOpen`).

## graphify

This project has a knowledge graph at graphify-out/ with god nodes, community structure, and cross-file relationships.

Rules:
- For codebase questions, first run `graphify query "<question>"` when graphify-out/graph.json exists. Use `graphify path "<A>" "<B>"` for relationships and `graphify explain "<concept>"` for focused concepts. These return a scoped subgraph, usually much smaller than GRAPH_REPORT.md or raw grep output.
- If graphify-out/wiki/index.md exists, use it for broad navigation instead of raw source browsing.
- Read graphify-out/GRAPH_REPORT.md only for broad architecture review or when query/path/explain do not surface enough context.
- After modifying code, run `graphify update .` to keep the graph current (AST-only, no API cost).
