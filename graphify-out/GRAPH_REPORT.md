# Graph Report - songs-gate  (2026-12-19)

## Corpus Check
- 69 files · ~88,961 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 1153 nodes · 2686 edges · 54 communities (41 shown, 9 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 46 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `a4527500`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- PlayerController
- server.rs
- Db
- SyncClient
- CLAUDE.md
- Library
- SyncManager
- Db
- YouTube
- ytdlp.rs
- Screens.kt
- PlaybackService
- library.rs
- What You Must Do When Invoked
- Queue
- Player
- merge.rs
- youtube.rs
- Thumbnail.kt
- graphify reference: extra exports and benchmark
- graphify reference: query, path, explain
- Formats
- gradlew
- graphify reference: add a URL and watch a folder
- graphify reference: commit hook and native CLAUDE.md integration
- main.rs
- graphify reference: GitHub clone and cross-repo merge
- graphify reference: transcribe video and audio
- graphify
- extraction-spec.md
- songsgate-app
- .query
- clock.rs
- Account
- App
- post
- art.rs
- .ui
- SortBy
- sort.rs
- MainActivity
- lib.rs
- wire
- SignIn
- .toast
- mdns.rs
- .yt_list
- Row
- NowPlaying
- SignInDialog.kt

## God Nodes (most connected - your core abstractions)
1. `App` - 105 edges
2. `Library` - 52 edges
3. `wire()` - 51 edges
4. `Db` - 40 edges
5. `Db` - 33 edges
6. `PlayerController` - 29 edges
7. `YouTube` - 27 edges
8. `SongsGateApp` - 25 edges
9. `Formats` - 25 edges
10. `Hub` - 24 edges

## Surprising Connections (you probably didn't know these)
- `SyncManager` --calls--> `SyncClient`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/sync/SyncManager.kt → android/app/src/main/java/com/songsgate/player/sync/SyncClient.kt
- `FindOnPhoneScreen()` --calls--> `fmtMs()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/PhoneFiles.kt → android/app/src/main/java/com/songsgate/player/ui/Screens.kt
- `LibraryFolderCard()` --calls--> `toast()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/PhoneFiles.kt → android/app/src/main/java/com/songsgate/player/ui/Screens.kt
- `SyncScreen()` --calls--> `LibraryFolderCard()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/Screens.kt → android/app/src/main/java/com/songsgate/player/ui/PhoneFiles.kt
- `YouTubeScreen()` --calls--> `Tab`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/YouTubeScreen.kt → android/app/src/main/java/com/songsgate/player/ui/Screens.kt

## Import Cycles
- None detected.

## Communities (54 total, 9 thin omitted)

### Community 0 - "PlayerController"
Cohesion: 0.11
Nodes (11): Enqueue, Bundle, MediaItem, StateFlow, TrackRow, onEvents(), PlayerController, QueueItem (+3 more)

### Community 1 - "server.rs"
Cohesion: 0.07
Nodes (68): ApiError, AtomicU64, Body, ConnectInfo, Display, Duration, HeaderMap, Instant (+60 more)

### Community 2 - "Db"
Cohesion: 0.08
Nodes (34): Applied, Connection, add_delete_and_tombstone_flow(), concurrent_playlist_rename_later_wins(), Db, default_device_name(), PLAYLIST_COLS, playlist_from_row() (+26 more)

### Community 3 - "SyncClient"
Cohesion: 0.05
Nodes (29): ChangeSet, JSONObject, Playlist, Track, TrackRow, HubInfo, JSONObject, Request (+21 more)

### Community 4 - "CLAUDE.md"
Cohesion: 0.04
Nodes (43): Architecture, Changing the sync protocol, Code style, Commands, Conventions, Git branches, Gotchas, graphify (+35 more)

### Community 5 - "Library"
Cohesion: 0.09
Nodes (13): ImportReport, ChangeSet, Context, Playlist, StateFlow, Track, TrackRow, Uri (+5 more)

### Community 6 - "SyncManager"
Cohesion: 0.11
Nodes (13): Discovery, DiscoveryListener, FoundHub, Context, Result, StateFlow, SyncManager, SyncUi (+5 more)

### Community 7 - "Db"
Cohesion: 0.14
Nodes (8): Applied, Db, ChangeSet, Playlist, Track, TrackRow, SQLiteDatabase, SQLiteOpenHelper

### Community 8 - "YouTube"
Cohesion: 0.09
Nodes (14): Merge, DownloadUi, Choice, JSONObject, Result, StateFlow, YouTube, YtEntry (+6 more)

### Community 9 - "ytdlp.rs"
Cohesion: 0.11
Nodes (30): Client, Command, CREATE_NO_WINDOW, DOWNLOAD_URL, Entry, extract_ffmpeg(), fetch(), fetch_to() (+22 more)

### Community 10 - "Screens.kt"
Cohesion: 0.17
Nodes (28): android, SongsGateApp, FindOnPhoneScreen(), AboutCard(), AddToPlaylistDialog(), ago(), AppRoot(), ConfirmDialog() (+20 more)

### Community 11 - "PlaybackService"
Cohesion: 0.12
Nodes (16): Cleared, Bundle, IntArray, Intent, MediaItem, PlaybackService, Callback, Listener (+8 more)

### Community 12 - "library.rs"
Cohesion: 0.18
Nodes (24): cover_art(), hash_file(), import_file(), import_hashes_dedupes_and_scans(), ImportMode, ImportOutcome, is_media(), MEDIA_EXTENSIONS (+16 more)

### Community 13 - "What You Must Do When Invoked"
Cohesion: 0.08
Nodes (24): For /graphify add and --watch, For /graphify query, For the commit hook and native CLAUDE.md integration, For --update and --cluster-only, /graphify, Honesty Rules, Interpreter guard for subcommands, Part A - Structural extraction for code files (+16 more)

### Community 14 - "Queue"
Cohesion: 0.15
Nodes (15): clear_all_empties_the_queue(), enqueue_next_and_last(), enqueue_while_shuffled(), ids(), jump_remove_and_clear(), plays_in_order_and_stops(), Queue, remove_keeps_shuffled_order() (+7 more)

### Community 15 - "Player"
Cohesion: 0.23
Nodes (15): MediaPlayer, Receiver, Sender, Cmd, handle(), Load, Player, Arc (+7 more)

### Community 16 - "merge.rs"
Cohesion: 0.33
Nodes (8): Version, compare(), merge_vectors(), Option, Ordering, Value, should_apply(), vectors()

### Community 17 - "youtube.rs"
Cohesion: 0.11
Nodes (44): add(), args(), audio_formats(), AUTH_COOKIES, Choice, cookie_file(), DETAILS_TEMPLATE, file_video_id() (+36 more)

### Community 18 - "Thumbnail.kt"
Cohesion: 0.22
Nodes (12): Covers, ByteArray, Context, Modifier, TrackRow, Thumbnail(), Thumbnails, TrackThumb() (+4 more)

### Community 19 - "graphify reference: extra exports and benchmark"
Cohesion: 0.22
Nodes (8): graphify reference: extra exports and benchmark, Step 6b - Wiki (only if --wiki flag), Step 7 - Neo4j export (only if --neo4j or --neo4j-push flag), Step 7a - FalkorDB export (only if --falkordb or --falkordb-push flag), Step 7b - SVG export (only if --svg flag), Step 7c - GraphML export (only if --graphml flag), Step 7d - MCP server (only if --mcp flag), Step 8 - Token reduction benchmark (only if total_words > 5000)

### Community 20 - "graphify reference: query, path, explain"
Cohesion: 0.33
Nodes (5): For /graphify explain, For /graphify path, graphify reference: query, path, explain, Step 0 — Constrained query expansion (REQUIRED before traversal), Step 1 — Traversal

### Community 21 - "Formats"
Cohesion: 0.12
Nodes (7): Choice, Formats, JSONObject, Size, YtHit, FormatsTest, JSONObject

### Community 22 - "gradlew"
Cohesion: 0.83
Nodes (3): gradlew script, die(), warn()

### Community 23 - "graphify reference: add a URL and watch a folder"
Cohesion: 0.50
Nodes (3): For /graphify add, For --watch, graphify reference: add a URL and watch a folder

### Community 24 - "graphify reference: commit hook and native CLAUDE.md integration"
Cohesion: 0.50
Nodes (3): For git commit hook, For native CLAUDE.md integration, graphify reference: commit hook and native CLAUDE.md integration

### Community 25 - "main.rs"
Cohesion: 0.10
Nodes (28): RefCell, add_to_playlist(), added_message(), ago(), bind_addr(), Cleared, default_root(), DETAIL_WORKERS (+20 more)

### Community 35 - ".query"
Cohesion: 0.42
Nodes (4): DeviceFile, DeviceMedia, Context, Uri

### Community 37 - "Account"
Cohesion: 0.26
Nodes (4): Account, WebCookie, AccountTest, JSONObject

### Community 38 - "App"
Cohesion: 0.12
Nodes (11): DownloadItem, ResultItem, Runtime, VecModel, Weak, App, Arc, Mutex (+3 more)

### Community 39 - "post"
Cohesion: 0.13
Nodes (15): BOOL, FileDialog, HWND, LPARAM, main(), post(), reveal_dialog(), Choice (+7 more)

### Community 40 - "art.rs"
Cohesion: 0.28
Nodes (13): Cached, crops_to_a_square(), image_path(), none_path(), png(), Option, Path, PathBuf (+5 more)

### Community 41 - ".ui"
Cohesion: 0.14
Nodes (7): AppWindow, IntoIterator, Item, ThumbDone, TrackItem, fmt_ms(), TrackRow

### Community 42 - "SortBy"
Cohesion: 0.09
Nodes (13): T, Track, PlaylistSort, SortBy, ADDED, ALBUM, ARTIST, DURATION (+5 more)

### Community 43 - "sort.rs"
Cohesion: 0.19
Nodes (11): move_entry(), HashMap, Option, Ordering, String, T, Track, Vec (+3 more)

### Community 44 - "MainActivity"
Cohesion: 0.38
Nodes (5): Bundle, Intent, MainActivity, SongsGateTheme(), ComponentActivity

### Community 45 - "lib.rs"
Cohesion: 0.40
Nodes (4): APP_NAME, DEFAULT_PORT, PROTOCOL, SERVICE_TYPE

### Community 47 - "SignIn"
Cohesion: 0.18
Nodes (11): Cell, SignInWindow, WebContext, Fn, Option, Path, Rc, Result (+3 more)

### Community 49 - "mdns.rs"
Cohesion: 0.83
Nodes (3): advertise(), Result, ServiceDaemon

### Community 51 - "Row"
Cohesion: 0.22
Nodes (15): LibraryFolderCard(), MoveDialog(), Tab, FormatSheet(), HitRow(), MutableState, PickFor, YouTubeScreen() (+7 more)

### Community 52 - "NowPlaying"
Cohesion: 0.30
Nodes (12): NowPlaying, Artwork(), fmtMs(), ByteArray, Modifier, TrackRow, MiniPlayer(), NowPlayingSheet() (+4 more)

### Community 53 - "SignInDialog.kt"
Cohesion: 0.80
Nodes (3): WebView, SignInDialog(), WebViewClient

## Knowledge Gaps
- **114 isolated node(s):** `TITLE`, `ARTIST`, `ALBUM`, `ADDED`, `DURATION` (+109 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 251 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **9 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `App` connect `App` to `server.rs`, `post`, `.ui`, `ytdlp.rs`, `wire`, `Player`, `.toast`, `SignIn`, `.yt_list`, `main.rs`?**
  _High betweenness centrality (0.167) - this node is a cross-community bridge._
- **Why does `State` connect `server.rs` to `App`, `ytdlp.rs`, `Screens.kt`, `Queue`, `youtube.rs`, `Thumbnail.kt`, `main.rs`?**
  _High betweenness centrality (0.155) - this node is a cross-community bridge._
- **Why does `SongsGateApp` connect `Screens.kt` to `PlayerController`, `Library`, `SyncManager`, `YouTube`, `MainActivity`, `Row`?**
  _High betweenness centrality (0.144) - this node is a cross-community bridge._
- **What connects `TITLE`, `ARTIST`, `ALBUM` to the rest of the system?**
  _114 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `PlayerController` be split into smaller, more focused modules?**
  _Cohesion score 0.10887096774193548 - nodes in this community are weakly interconnected._
- **Should `server.rs` be split into smaller, more focused modules?**
  _Cohesion score 0.0695970695970696 - nodes in this community are weakly interconnected._
- **Should `Db` be split into smaller, more focused modules?**
  _Cohesion score 0.08143074581430745 - nodes in this community are weakly interconnected._