# Graph Report - hopeful-leavitt-16f042  (2026-12-20)

## Corpus Check
- 79 files · ~139,887 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 1303 nodes · 3011 edges · 56 communities (43 shown, 9 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 59 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `59d4571e`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- filter.rs
- server.rs
- Db
- SyncClient
- CLAUDE.md
- Library
- DiscoveryListener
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
- wire
- SortBy
- sort.rs
- Theme.kt
- lib.rs
- .toast
- SignIn
- SongFilter
- mdns.rs
- theme.rs
- make_logo.py
- .refresh_view
- .tick
- render_png.js
- logo/README.md

## God Nodes (most connected - your core abstractions)
1. `App` - 119 edges
2. `Library` - 54 edges
3. `wire()` - 53 edges
4. `Db` - 41 edges
5. `Db` - 34 edges
6. `PlayerController` - 29 edges
7. `PlaylistScreen()` - 29 edges
8. `YouTube` - 27 edges
9. `SongsGateApp` - 26 edges
10. `Formats` - 25 edges

## Surprising Connections (you probably didn't know these)
- `SyncManager` --calls--> `Discovery`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/sync/SyncManager.kt → android/app/src/main/java/com/songsgate/player/sync/Discovery.kt
- `SyncManager` --calls--> `SyncClient`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/sync/SyncManager.kt → android/app/src/main/java/com/songsgate/player/sync/SyncClient.kt
- `YouTubeScreen()` --calls--> `Tab`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/YouTubeScreen.kt → android/app/src/main/java/com/songsgate/player/ui/Screens.kt
- `SignInDialog()` --calls--> `Header()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/SignInDialog.kt → android/app/src/main/java/com/songsgate/player/ui/Screens.kt
- `EmptyState()` --calls--> `BrushLine()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/Screens.kt → android/app/src/main/java/com/songsgate/player/ui/Theme.kt

## Import Cycles
- None detected.

## Communities (56 total, 9 thin omitted)

### Community 0 - "filter.rs"
Cohesion: 0.12
Nodes (22): BTreeSet, Count, Facet, .ALL, facet_vectors(), file_type(), file_type_vectors(), Filter (+14 more)

### Community 1 - "server.rs"
Cohesion: 0.07
Nodes (69): ApiError, AtomicU64, Body, ConnectInfo, Display, Duration, HeaderMap, Instant (+61 more)

### Community 2 - "Db"
Cohesion: 0.08
Nodes (34): Applied, Connection, add_delete_and_tombstone_flow(), concurrent_playlist_rename_later_wins(), Db, default_device_name(), PLAYLIST_COLS, playlist_from_row() (+26 more)

### Community 3 - "SyncClient"
Cohesion: 0.06
Nodes (28): ChangeSet, JSONObject, Playlist, Track, HubInfo, JSONObject, Request, Response (+20 more)

### Community 4 - "CLAUDE.md"
Cohesion: 0.04
Nodes (43): Architecture, Changing the sync protocol, Code style, Commands, Conventions, Git branches, Gotchas, graphify (+35 more)

### Community 5 - "Library"
Cohesion: 0.09
Nodes (12): ImportReport, ChangeSet, Context, Playlist, SortBy, StateFlow, Track, TrackRow (+4 more)

### Community 6 - "DiscoveryListener"
Cohesion: 0.22
Nodes (5): Discovery, DiscoveryListener, FoundHub, Flow, NsdServiceInfo

### Community 7 - "Db"
Cohesion: 0.09
Nodes (11): Applied, Db, ChangeSet, Playlist, Track, TrackRow, Merge, JSONObject (+3 more)

### Community 8 - "YouTube"
Cohesion: 0.08
Nodes (20): Context, Result, StateFlow, SyncManager, SyncUi, SyncWorker, DownloadUi, Choice (+12 more)

### Community 9 - "ytdlp.rs"
Cohesion: 0.11
Nodes (30): Client, Command, CREATE_NO_WINDOW, DOWNLOAD_URL, Entry, extract_ffmpeg(), fetch(), fetch_to() (+22 more)

### Community 10 - "Screens.kt"
Cohesion: 0.05
Nodes (83): android, TrackRow, Enqueue, Bundle, MediaItem, StateFlow, TrackRow, NowPlaying (+75 more)

### Community 11 - "PlaybackService"
Cohesion: 0.11
Nodes (17): Cleared, Bundle, IntArray, Intent, MediaItem, PlaybackService, Callback, Listener (+9 more)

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
Nodes (12): Covers, ByteArray, Context, Dp, Modifier, TrackRow, Thumbnail(), Thumbnails (+4 more)

### Community 19 - "graphify reference: extra exports and benchmark"
Cohesion: 0.22
Nodes (8): graphify reference: extra exports and benchmark, Step 6b - Wiki (only if --wiki flag), Step 7 - Neo4j export (only if --neo4j or --neo4j-push flag), Step 7a - FalkorDB export (only if --falkordb or --falkordb-push flag), Step 7b - SVG export (only if --svg flag), Step 7c - GraphML export (only if --graphml flag), Step 7d - MCP server (only if --mcp flag), Step 8 - Token reduction benchmark (only if total_words > 5000)

### Community 20 - "graphify reference: query, path, explain"
Cohesion: 0.33
Nodes (5): For /graphify explain, For /graphify path, graphify reference: query, path, explain, Step 0 — Constrained query expansion (REQUIRED before traversal), Step 1 — Traversal

### Community 21 - "Formats"
Cohesion: 0.12
Nodes (6): Choice, Formats, JSONObject, Size, FormatsTest, JSONObject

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
Cohesion: 0.13
Nodes (25): RefCell, add_to_playlist(), bind_addr(), Cleared, default_root(), DETAIL_WORKERS, existing_download(), file_key() (+17 more)

### Community 35 - ".query"
Cohesion: 0.42
Nodes (4): DeviceFile, DeviceMedia, Context, Uri

### Community 37 - "Account"
Cohesion: 0.19
Nodes (7): WebView, SignInDialog(), WebViewClient, Account, WebCookie, AccountTest, JSONObject

### Community 38 - "App"
Cohesion: 0.12
Nodes (14): DownloadItem, FilterRow, ResultItem, Runtime, SharedString, VecModel, Weak, App (+6 more)

### Community 39 - "post"
Cohesion: 0.18
Nodes (9): FileDialog, main(), post(), FnOnce, Rc, Send, T, with_app() (+1 more)

### Community 40 - "art.rs"
Cohesion: 0.28
Nodes (13): Cached, crops_to_a_square(), image_path(), none_path(), png(), Option, Path, PathBuf (+5 more)

### Community 42 - "SortBy"
Cohesion: 0.09
Nodes (13): T, Track, PlaylistSort, SortBy, ADDED, ALBUM, ARTIST, DURATION (+5 more)

### Community 43 - "sort.rs"
Cohesion: 0.17
Nodes (11): move_entry(), HashMap, Option, Ordering, String, T, Track, Vec (+3 more)

### Community 44 - "Theme.kt"
Cohesion: 0.13
Nodes (18): Bundle, Intent, MainActivity, BrushLine(), Context, Dp, Modifier, Mark() (+10 more)

### Community 45 - "lib.rs"
Cohesion: 0.40
Nodes (4): APP_NAME, DEFAULT_PORT, PROTOCOL, SERVICE_TYPE

### Community 46 - ".toast"
Cohesion: 0.13
Nodes (4): Into, added_message(), port(), Vec

### Community 47 - "SignIn"
Cohesion: 0.18
Nodes (11): Cell, SignInWindow, WebContext, Fn, Option, Path, Rc, Result (+3 more)

### Community 48 - "SongFilter"
Cohesion: 0.12
Nodes (11): Facet, ALBUM, ARTIST, TYPE, FacetCount, fileType(), SortBy, Track (+3 more)

### Community 49 - "mdns.rs"
Cohesion: 0.83
Nodes (3): advertise(), Result, ServiceDaemon

### Community 50 - "theme.rs"
Cohesion: 0.13
Nodes (15): BOOL, HWND, LPARAM, UISettings, Window, reveal_dialog(), is_dark(), mode_from_meta() (+7 more)

### Community 51 - "make_logo.py"
Cohesion: 0.31
Nodes (12): brush(), circ(), head(), icon(), icon_small(), main(), mark(), Builds the Songs;Gate logo files in this folder. The wordmark's letters are… (+4 more)

### Community 52 - ".refresh_view"
Cohesion: 0.19
Nodes (6): ThumbDone, TrackItem, fmt_ms(), IntoIterator, Item, TrackRow

### Community 54 - "render_png.js"
Cohesion: 0.40
Nodes (4): { chromium }, fs, jobs, path

## Knowledge Gaps
- **126 isolated node(s):** `TITLE`, `ARTIST`, `ALBUM`, `ADDED`, `DURATION` (+121 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 291 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **9 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `State` connect `server.rs` to `App`, `ytdlp.rs`, `Screens.kt`, `.toast`, `Queue`, `youtube.rs`, `Thumbnail.kt`, `main.rs`?**
  _High betweenness centrality (0.244) - this node is a cross-community bridge._
- **Why does `App` connect `App` to `server.rs`, `post`, `wire`, `ytdlp.rs`, `.toast`, `Player`, `SignIn`, `.refresh_view`, `.tick`, `main.rs`?**
  _High betweenness centrality (0.162) - this node is a cross-community bridge._
- **Why does `Hub` connect `server.rs` to `Screens.kt`, `App`?**
  _High betweenness centrality (0.128) - this node is a cross-community bridge._
- **What connects `TITLE`, `ARTIST`, `ALBUM` to the rest of the system?**
  _126 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `filter.rs` be split into smaller, more focused modules?**
  _Cohesion score 0.11932773109243698 - nodes in this community are weakly interconnected._
- **Should `server.rs` be split into smaller, more focused modules?**
  _Cohesion score 0.06815968841285297 - nodes in this community are weakly interconnected._
- **Should `Db` be split into smaller, more focused modules?**
  _Cohesion score 0.07997038134024435 - nodes in this community are weakly interconnected._