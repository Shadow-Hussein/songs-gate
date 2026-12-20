# Graph Report - songs-gate  (2026-12-20)

## Corpus Check
- 106 files · ~158,300 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 1857 nodes · 4315 edges · 81 communities (67 shown, 10 thin omitted)
- Extraction: 96% EXTRACTED · 4% INFERRED · 0% AMBIGUOUS · INFERRED: 166 edges (avg confidence: 0.84)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `01738d6c`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- filter.rs
- server.rs
- Db
- SyncClientTest.kt
- CLAUDE.md
- Library
- SyncManager
- Library
- YouTube
- ytdlp.rs
- PlaylistScreen
- PlaybackService.kt
- library.rs
- What You Must Do When Invoked
- Queue
- Player
- merge.rs
- youtube.rs
- Thumbnail.kt
- graphify reference: extra exports and benchmark
- graphify reference: query, path, explain
- Db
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
- Db
- post
- art.rs
- App
- SyncManager
- Player
- Theme.kt
- Handoff: Songs;Gate to-do list
- .toast
- SignIn
- SongFilter
- mdns.rs
- theme.rs
- make_logo.py
- PlayQueue
- wire
- render_png.js
- logo/README.md
- .want_thumbs
- String
- .tick
- String
- PlayerController
- Row
- FilterSheet.kt
- Screens.kt
- SortBy
- .body
- SyncClient
- Track
- PlaylistView
- Image
- VectorTests
- CodingKeys
- SongsGateCore
- .image
- View
- compareUTF16
- ThemeMode
- RepeatMode
- SongsGateApp
- YtTab
- Package.swift

## God Nodes (most connected - your core abstractions)
1. `App` - 123 edges
2. `wire()` - 53 edges
3. `Library` - 51 edges
4. `Library` - 45 edges
5. `Db` - 41 edges
6. `Db` - 34 edges
7. `Player` - 34 edges
8. `Db` - 33 edges
9. `PlaylistScreen()` - 29 edges
10. `SyncClient` - 29 edges

## Surprising Connections (you probably didn't know these)
- `fileType()` --calls--> `fileName`  [INFERRED]
  ios/SongsGateCore/Sources/SongsGateCore/SongFilter.swift → ios/SongsGateCore/Sources/SongsGateCore/Models.swift
- `SongsGateApp` --implements--> `App`  [EXTRACTED]
  ios/SongsGate/SongsGateApp.swift → windows/songsgate-app/src/main.rs
- `LibraryScreen()` --calls--> `FilterSheet()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/Screens.kt → android/app/src/main/java/com/songsgate/player/ui/FilterSheet.kt
- `PlaylistScreen()` --calls--> `FilterSheet()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/Screens.kt → android/app/src/main/java/com/songsgate/player/ui/FilterSheet.kt
- `LibraryScreen()` --calls--> `FilteredBar()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/Screens.kt → android/app/src/main/java/com/songsgate/player/ui/FilterSheet.kt

## Import Cycles
- None detected.

## Communities (81 total, 10 thin omitted)

### Community 0 - "filter.rs"
Cohesion: 0.07
Nodes (33): BTreeSet, Count, Facet, .ALL, facet_vectors(), file_type(), file_type_vectors(), Filter (+25 more)

### Community 1 - "server.rs"
Cohesion: 0.07
Nodes (69): ApiError, AtomicU64, Body, ConnectInfo, Display, Duration, HeaderMap, Instant (+61 more)

### Community 2 - "Db"
Cohesion: 0.07
Nodes (39): Applied, Connection, add_delete_and_tombstone_flow(), concurrent_playlist_rename_later_wins(), Db, default_device_name(), PLAYLIST_COLS, playlist_from_row() (+31 more)

### Community 3 - "SyncClientTest.kt"
Cohesion: 0.06
Nodes (22): ChangeSet, JSONObject, Playlist, Track, TrackRow, ChangeSet, Track, SyncStore (+14 more)

### Community 4 - "CLAUDE.md"
Cohesion: 0.05
Nodes (40): Architecture, Changing the sync protocol, Code style, Commands, Conventions, Git branches, Gotchas, graphify (+32 more)

### Community 5 - "Library"
Cohesion: 0.08
Nodes (14): ImportReport, ChangeSet, Context, Playlist, SongFilter, SortBy, StateFlow, SyncStore (+6 more)

### Community 6 - "SyncManager"
Cohesion: 0.08
Nodes (22): Discovery, DiscoveryListener, FoundHub, HubInfo, JSONObject, Request, Response, SyncClient (+14 more)

### Community 7 - "Library"
Cohesion: 0.09
Nodes (24): ImportReport, Library, .deviceId, Meta, Bool, ChangeSet, Db, Int (+16 more)

### Community 8 - "YouTube"
Cohesion: 0.08
Nodes (18): Library, SyncManager, SongsGateApp, Merge, DownloadUi, Choice, JSONObject, Result (+10 more)

### Community 9 - "ytdlp.rs"
Cohesion: 0.11
Nodes (30): Client, Command, CREATE_NO_WINDOW, DOWNLOAD_URL, Entry, extract_ffmpeg(), fetch(), fetch_to() (+22 more)

### Community 10 - "PlaylistScreen"
Cohesion: 0.17
Nodes (22): android, AddToPlaylistDialog(), ConfirmDialog(), countText(), DeleteSongsDialog(), DeviceNameCard(), EmptyState(), FilterButton() (+14 more)

### Community 11 - "PlaybackService.kt"
Cohesion: 0.12
Nodes (17): Cleared, Bundle, IntArray, Intent, MediaItem, Player, PlaybackService, Callback (+9 more)

### Community 12 - "library.rs"
Cohesion: 0.18
Nodes (24): cover_art(), hash_file(), import_file(), import_hashes_dedupes_and_scans(), ImportMode, ImportOutcome, is_media(), MEDIA_EXTENSIONS (+16 more)

### Community 13 - "What You Must Do When Invoked"
Cohesion: 0.08
Nodes (24): For /graphify add and --watch, For /graphify query, For the commit hook and native CLAUDE.md integration, For --update and --cluster-only, /graphify, Honesty Rules, Interpreter guard for subcommands, Part A - Structural extraction for code files (+16 more)

### Community 14 - "Queue"
Cohesion: 0.14
Nodes (16): Cleared, clear_all_empties_the_queue(), enqueue_next_and_last(), enqueue_while_shuffled(), ids(), jump_remove_and_clear(), plays_in_order_and_stops(), Queue (+8 more)

### Community 15 - "Player"
Cohesion: 0.23
Nodes (15): MediaPlayer, Receiver, Sender, Cmd, handle(), Load, Player, Arc (+7 more)

### Community 16 - "merge.rs"
Cohesion: 0.33
Nodes (8): Version, compare(), merge_vectors(), Option, Ordering, Value, should_apply(), vectors()

### Community 17 - "youtube.rs"
Cohesion: 0.09
Nodes (47): add(), args(), audio_formats(), AUTH_COOKIES, Choice, cookie_file(), Details, DETAILS_TEMPLATE (+39 more)

### Community 18 - "Thumbnail.kt"
Cohesion: 0.23
Nodes (11): Covers, ByteArray, Context, Dp, Modifier, TrackRow, Thumbnail(), Thumbnails (+3 more)

### Community 19 - "graphify reference: extra exports and benchmark"
Cohesion: 0.22
Nodes (8): graphify reference: extra exports and benchmark, Step 6b - Wiki (only if --wiki flag), Step 7 - Neo4j export (only if --neo4j or --neo4j-push flag), Step 7a - FalkorDB export (only if --falkordb or --falkordb-push flag), Step 7b - SVG export (only if --svg flag), Step 7c - GraphML export (only if --graphml flag), Step 7d - MCP server (only if --mcp flag), Step 8 - Token reduction benchmark (only if total_words > 5000)

### Community 20 - "graphify reference: query, path, explain"
Cohesion: 0.33
Nodes (5): For /graphify explain, For /graphify path, graphify reference: query, path, explain, Step 0 — Constrained query expansion (REQUIRED before traversal), Step 1 — Traversal

### Community 21 - "Db"
Cohesion: 0.06
Nodes (15): Applied, Db, ChangeSet, Playlist, Track, TrackRow, Choice, Formats (+7 more)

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
Cohesion: 0.11
Nodes (26): RefCell, add_to_playlist(), bind_addr(), default_root(), DETAIL_WORKERS, existing_download(), file_key(), finished_message() (+18 more)

### Community 35 - ".query"
Cohesion: 0.42
Nodes (4): DeviceFile, DeviceMedia, Context, Uri

### Community 37 - "Account"
Cohesion: 0.19
Nodes (7): WebView, SignInDialog(), WebViewClient, Account, WebCookie, AccountTest, JSONObject

### Community 38 - "Db"
Cohesion: 0.10
Nodes (23): CustomStringConvertible, Error, Db, Bool, ChangeSet, Int, Int64, Playlist (+15 more)

### Community 39 - "post"
Cohesion: 0.15
Nodes (12): FileDialog, LPARAM, main(), post(), reveal_dialog(), BOOL, FnOnce, Rc (+4 more)

### Community 40 - "art.rs"
Cohesion: 0.28
Nodes (13): Cached, crops_to_a_square(), image_path(), none_path(), png(), Option, Path, PathBuf (+5 more)

### Community 41 - "App"
Cohesion: 0.09
Nodes (16): DownloadItem, FilterRow, ResultItem, Runtime, SharedString, TrackItem, VecModel, Weak (+8 more)

### Community 42 - "SyncManager"
Cohesion: 0.08
Nodes (31): Discovery, Discovery, FoundHub, Double, Int, String, onMain(), Void (+23 more)

### Community 43 - "Player"
Cohesion: 0.16
Nodes (11): Player, Snapshot, Any, Bool, Double, Int, Library, String (+3 more)

### Community 44 - "Theme.kt"
Cohesion: 0.13
Nodes (18): Bundle, Intent, MainActivity, BrushLine(), Context, Dp, Modifier, Mark() (+10 more)

### Community 45 - "Handoff: Songs;Gate to-do list"
Cohesion: 0.17
Nodes (11): Add filters (built, uncommitted), Android emulator, Ground rules, Handoff: Songs;Gate to-do list, Parked: "Remove" wording for the playing song, PC test copy, Testing notes from this work, Uncommitted right now (+3 more)

### Community 46 - ".toast"
Cohesion: 0.13
Nodes (4): Into, added_message(), port(), Vec

### Community 47 - "SignIn"
Cohesion: 0.18
Nodes (11): Cell, SignInWindow, WebContext, Fn, Option, Path, Rc, Result (+3 more)

### Community 48 - "SongFilter"
Cohesion: 0.05
Nodes (24): T, Track, PlaylistSort, SortBy, ADDED, ALBUM, ARTIST, DURATION (+16 more)

### Community 49 - "mdns.rs"
Cohesion: 0.83
Nodes (3): advertise(), Result, ServiceDaemon

### Community 50 - "theme.rs"
Cohesion: 0.16
Nodes (12): HWND, UISettings, Window, is_dark(), mode_from_meta(), Fn, Option, Send (+4 more)

### Community 51 - "make_logo.py"
Cohesion: 0.31
Nodes (12): brush(), circ(), head(), icon(), icon_small(), main(), mark(), Builds the Songs;Gate logo files in this folder. The wordmark's letters are… (+4 more)

### Community 52 - "PlayQueue"
Cohesion: 0.15
Nodes (11): G, .currentRow, .upNextRows, PlayQueue, .current, .isEmpty, .upNext, ShuffleOrders (+3 more)

### Community 54 - "render_png.js"
Cohesion: 0.40
Nodes (4): { chromium }, fs, jobs, path

### Community 56 - ".want_thumbs"
Cohesion: 0.29
Nodes (4): ThumbDone, IntoIterator, Item, TrackRow

### Community 57 - "String"
Cohesion: 0.15
Nodes (16): Facet, album, artist, .title, type, FacetCount, fileType(), SongFilter (+8 more)

### Community 59 - "String"
Cohesion: 0.20
Nodes (12): Data, HubInfo, Bool, Int, String, T, SyncError, .errorDescription (+4 more)

### Community 60 - "PlayerController"
Cohesion: 0.11
Nodes (11): Enqueue, Bundle, MediaItem, Player, StateFlow, TrackRow, onEvents(), PlayerController (+3 more)

### Community 61 - "Row"
Cohesion: 0.24
Nodes (18): FindOnPhoneScreen(), SongsGateApp, LibraryFolderCard(), MoveDialog(), Empty(), Header(), Tab, FormatSheet() (+10 more)

### Community 62 - "FilterSheet.kt"
Cohesion: 0.31
Nodes (9): CheckRow(), facetHeading(), facetLabel(), FilteredBar(), FilterSheet(), SongFilter, TrackRow, SectionLabel() (+1 more)

### Community 63 - "Screens.kt"
Cohesion: 0.20
Nodes (23): NowPlaying, QueueItem, AboutCard(), ago(), AppearanceCard(), AppRoot(), Artwork(), fmtMs() (+15 more)

### Community 64 - "SortBy"
Cohesion: 0.12
Nodes (15): CryptoKit, Foundation, PlaylistSort, SortBy, added, album, artist, duration (+7 more)

### Community 65 - ".body"
Cohesion: 0.16
Nodes (20): .body, .shown, .body, AddToPlaylistSheet, .body, FilterBanner, .body, FilterSheet (+12 more)

### Community 66 - "SyncClient"
Cohesion: 0.13
Nodes (19): AnyObject, Decodable, Applied, Changes, Info, K, Missing, PairAnswer (+11 more)

### Community 67 - "Track"
Cohesion: 0.26
Nodes (15): Codable, Decoder, Equatable, Hashable, Identifiable, ChangeSet, .isEmpty, nowMs() (+7 more)

### Community 68 - "PlaylistView"
Cohesion: 0.17
Nodes (16): IndexSet, Entry, .id, PlaylistsView, .body, PlaylistView, .entries, .key (+8 more)

### Community 69 - "Image"
Cohesion: 0.16
Nodes (17): Image, PlayerSheet, .body, .controls, .upNext, Double, Player, MiniPlayer (+9 more)

### Community 70 - "VectorTests"
Cohesion: 0.18
Nodes (8): DbTests, Any, Db, Int64, String, VectorTests, XCTest, XCTestCase

### Community 71 - "CodingKeys"
Cohesion: 0.12
Nodes (16): CodingKey, CodingKeys, addedAt, album, artist, deleted, durationMs, fileName (+8 more)

### Community 72 - "SongsGateCore"
Cohesion: 0.20
Nodes (8): AVFoundation, .slider, formatTime(), Double, .subtitle, SongsGateCore, SwiftUI, UIKit

### Community 73 - ".image"
Cohesion: 0.32
Nodes (9): CGFloat, Artwork, ArtworkView, .body, Library, String, TrackRow, URL (+1 more)

### Community 74 - "View"
Cohesion: 0.21
Nodes (12): LibraryView, PlayButtons, .body, RowsBox, .id, Library, Player, String (+4 more)

### Community 75 - "compareUTF16"
Cohesion: 0.31
Nodes (6): compareUTF16(), Merge, Bool, Int, Int64, String

### Community 76 - "ThemeMode"
Cohesion: 0.25
Nodes (8): ColorScheme, ThemeMode, dark, .id, .label, light, .scheme, system

### Community 77 - "RepeatMode"
Cohesion: 0.33
Nodes (6): CaseIterable, RepeatMode, all, .next, off, one

### Community 78 - "SongsGateApp"
Cohesion: 0.53
Nodes (5): SongsGateApp, Library, Player, SyncManager, Scene

### Community 79 - "YtTab"
Cohesion: 0.50
Nodes (4): YtTab, Downloads, ForYou, Results

## Knowledge Gaps
- **195 isolated node(s):** `TITLE`, `ARTIST`, `ALBUM`, `ADDED`, `DURATION` (+190 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 427 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **10 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `App` connect `App` to `server.rs`, `post`, `ytdlp.rs`, `.toast`, `SongsGateApp`, `SignIn`, `wire`, `.want_thumbs`, `main.rs`, `.tick`?**
  _High betweenness centrality (0.201) - this node is a cross-community bridge._
- **Why does `State` connect `server.rs` to `Image`, `App`, `PlaylistScreen`, `ytdlp.rs`, `Queue`, `.toast`, `youtube.rs`, `main.rs`?**
  _High betweenness centrality (0.200) - this node is a cross-community bridge._
- **Why does `SongsGateApp` connect `SongsGateApp` to `SongsGateCore`, `App`, `Image`?**
  _High betweenness centrality (0.101) - this node is a cross-community bridge._
- **What connects `TITLE`, `ARTIST`, `ALBUM` to the rest of the system?**
  _195 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `filter.rs` be split into smaller, more focused modules?**
  _Cohesion score 0.07294117647058823 - nodes in this community are weakly interconnected._
- **Should `server.rs` be split into smaller, more focused modules?**
  _Cohesion score 0.06815968841285297 - nodes in this community are weakly interconnected._
- **Should `Db` be split into smaller, more focused modules?**
  _Cohesion score 0.07056962025316456 - nodes in this community are weakly interconnected._