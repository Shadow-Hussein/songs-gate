# Graph Report - songs-gate  (2026-12-20)

## Corpus Check
- 106 files · ~159,936 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 1877 nodes · 4437 edges · 86 communities (71 shown, 11 thin omitted)
- Extraction: 96% EXTRACTED · 4% INFERRED · 0% AMBIGUOUS · INFERRED: 187 edges (avg confidence: 0.84)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `ad5a03c1`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- filter.rs
- server.rs
- Db
- FakeStore
- CLAUDE.md
- Library
- SyncManager
- Library
- YouTube
- ytdlp.rs
- Screens.kt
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
- .yt_list
- SyncManager
- Player
- Theme.kt
- SortBy
- PlayQueue
- SignIn
- SongFilter
- mdns.rs
- theme.rs
- make_logo.py
- .refresh_view
- .ui
- render_png.js
- logo/README.md
- App
- String
- wire
- SyncClient
- PlayerController
- Row
- PlaylistScreen
- .remember
- SortBy
- View
- Track
- FormatsTest
- PlaylistView
- AppUI
- VectorTests
- SongsGateApp
- Foundation
- Image
- RepeatMode
- compareUTF16
- ThemeMode
- SyncClientTest.kt
- YtTab
- PlaylistSortTest.kt
- Package.swift
- SyncStore
- .jump
- lib.rs
- LibraryView
- formatTime

## God Nodes (most connected - your core abstractions)
1. `App` - 126 edges
2. `wire()` - 55 edges
3. `Library` - 51 edges
4. `Library` - 45 edges
5. `Db` - 41 edges
6. `Db` - 34 edges
7. `Player` - 34 edges
8. `Db` - 33 edges
9. `PlaylistScreen()` - 30 edges
10. `YouTube` - 30 edges

## Surprising Connections (you probably didn't know these)
- `SongsGateApp` --implements--> `App`  [EXTRACTED]
  ios/SongsGate/SongsGateApp.swift → windows/songsgate-app/src/main.rs
- `FindOnPhoneScreen()` --calls--> `fmtMs()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/PhoneFiles.kt → android/app/src/main/java/com/songsgate/player/ui/Screens.kt
- `FindOnPhoneScreen()` --calls--> `toast()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/PhoneFiles.kt → android/app/src/main/java/com/songsgate/player/ui/Screens.kt
- `LibraryScreen()` --calls--> `FindOnPhoneScreen()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/Screens.kt → android/app/src/main/java/com/songsgate/player/ui/PhoneFiles.kt
- `LibraryFolderCard()` --calls--> `toast()`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/PhoneFiles.kt → android/app/src/main/java/com/songsgate/player/ui/Screens.kt

## Import Cycles
- None detected.

## Communities (86 total, 11 thin omitted)

### Community 0 - "filter.rs"
Cohesion: 0.07
Nodes (33): BTreeSet, Count, Facet, .ALL, facet_vectors(), file_type(), file_type_vectors(), Filter (+25 more)

### Community 1 - "server.rs"
Cohesion: 0.07
Nodes (69): ApiError, AtomicU64, Body, ConnectInfo, Display, Duration, HeaderMap, Instant (+61 more)

### Community 2 - "Db"
Cohesion: 0.08
Nodes (34): Applied, Connection, add_delete_and_tombstone_flow(), concurrent_playlist_rename_later_wins(), Db, default_device_name(), PLAYLIST_COLS, playlist_from_row() (+26 more)

### Community 3 - "FakeStore"
Cohesion: 0.21
Nodes (6): FakeStore, ByteArray, ChangeSet, SyncStore, Track, sha256()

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
Cohesion: 0.09
Nodes (14): Merge, DownloadUi, Choice, JSONObject, Result, StateFlow, YouTube, YtEntry (+6 more)

### Community 9 - "ytdlp.rs"
Cohesion: 0.11
Nodes (30): Client, Command, CREATE_NO_WINDOW, DOWNLOAD_URL, Entry, extract_ffmpeg(), fetch(), fetch_to() (+22 more)

### Community 10 - "Screens.kt"
Cohesion: 0.14
Nodes (34): android, AboutCard(), AddToPlaylistDialog(), ago(), AppearanceCard(), AppRoot(), Artwork(), ConfirmDialog() (+26 more)

### Community 11 - "PlaybackService.kt"
Cohesion: 0.12
Nodes (17): Cleared, Bundle, IntArray, Intent, ListenableFuture, MediaItem, Player, PlaybackService (+9 more)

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
Cohesion: 0.09
Nodes (53): ACCOUNT_PLAYLISTS, add(), args(), audio_formats(), AUTH_COOKIES, Choice, cookie_file(), Details (+45 more)

### Community 18 - "Thumbnail.kt"
Cohesion: 0.24
Nodes (11): Covers, Bitmap, ByteArray, Context, Dp, Modifier, TrackRow, Thumbnail() (+3 more)

### Community 19 - "graphify reference: extra exports and benchmark"
Cohesion: 0.22
Nodes (8): graphify reference: extra exports and benchmark, Step 6b - Wiki (only if --wiki flag), Step 7 - Neo4j export (only if --neo4j or --neo4j-push flag), Step 7a - FalkorDB export (only if --falkordb or --falkordb-push flag), Step 7b - SVG export (only if --svg flag), Step 7c - GraphML export (only if --graphml flag), Step 7d - MCP server (only if --mcp flag), Step 8 - Token reduction benchmark (only if total_words > 5000)

### Community 20 - "graphify reference: query, path, explain"
Cohesion: 0.33
Nodes (5): For /graphify explain, For /graphify path, graphify reference: query, path, explain, Step 0 — Constrained query expansion (REQUIRED before traversal), Step 1 — Traversal

### Community 21 - "Db"
Cohesion: 0.08
Nodes (14): Applied, Db, ChangeSet, Playlist, Track, TrackRow, Choice, Formats (+6 more)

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
Nodes (29): RefCell, add_to_playlist(), bind_addr(), Cleared, default_root(), DETAIL_WORKERS, existing_download(), file_key() (+21 more)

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
Nodes (13): FileDialog, LPARAM, main(), post(), reveal_dialog(), BOOL, FnOnce, Rc (+5 more)

### Community 40 - "art.rs"
Cohesion: 0.28
Nodes (13): Cached, crops_to_a_square(), image_path(), none_path(), png(), Option, Path, PathBuf (+5 more)

### Community 41 - ".yt_list"
Cohesion: 0.18
Nodes (6): ResultItem, SharedString, VecModel, result_row(), Self, Shelf

### Community 42 - "SyncManager"
Cohesion: 0.09
Nodes (30): Discovery, Discovery, FoundHub, Double, Int, String, onMain(), Void (+22 more)

### Community 43 - "Player"
Cohesion: 0.18
Nodes (10): Player, Snapshot, Any, Bool, Double, Library, String, TrackRow (+2 more)

### Community 44 - "Theme.kt"
Cohesion: 0.13
Nodes (18): Bundle, Intent, MainActivity, BrushLine(), Context, Dp, Modifier, Mark() (+10 more)

### Community 45 - "SortBy"
Cohesion: 0.15
Nodes (10): T, Track, PlaylistSort, SortBy, ADDED, ALBUM, ARTIST, DURATION (+2 more)

### Community 46 - "PlayQueue"
Cohesion: 0.15
Nodes (11): G, .currentRow, .upNextRows, PlayQueue, .current, .isEmpty, .upNext, ShuffleOrders (+3 more)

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
Cohesion: 0.16
Nodes (12): HWND, UISettings, Window, is_dark(), mode_from_meta(), Fn, Option, Send (+4 more)

### Community 51 - "make_logo.py"
Cohesion: 0.31
Nodes (12): brush(), circ(), head(), icon(), icon_small(), main(), mark(), Builds the Songs;Gate logo files in this folder. The wordmark's letters are… (+4 more)

### Community 52 - ".refresh_view"
Cohesion: 0.24
Nodes (5): TrackItem, fmt_ms(), IntoIterator, Item, TrackRow

### Community 54 - "render_png.js"
Cohesion: 0.40
Nodes (4): { chromium }, fs, jobs, path

### Community 56 - "App"
Cohesion: 0.10
Nodes (12): DownloadItem, FilterRow, Runtime, ThumbDone, Weak, added_message(), App, Arc (+4 more)

### Community 57 - "String"
Cohesion: 0.14
Nodes (17): fileName, Facet, album, artist, .title, type, FacetCount, fileType() (+9 more)

### Community 58 - "wire"
Cohesion: 0.15
Nodes (3): ago(), wire(), now_ms()

### Community 59 - "SyncClient"
Cohesion: 0.05
Nodes (64): AnyObject, Codable, CodingKey, Data, Decodable, Decoder, Equatable, Hashable (+56 more)

### Community 60 - "PlayerController"
Cohesion: 0.11
Nodes (13): Enqueue, Bundle, MediaItem, Player, StateFlow, TrackRow, NowPlaying, onEvents() (+5 more)

### Community 61 - "Row"
Cohesion: 0.25
Nodes (17): FindOnPhoneScreen(), SongsGateApp, LibraryFolderCard(), MoveDialog(), Empty(), Header(), Tab, FormatSheet() (+9 more)

### Community 62 - "PlaylistScreen"
Cohesion: 0.16
Nodes (18): CheckRow(), facetHeading(), facetLabel(), FilteredBar(), FilterSheet(), SongFilter, TrackRow, SectionLabel() (+10 more)

### Community 63 - ".remember"
Cohesion: 0.36
Nodes (7): CoverLoader, Bitmap, ByteArray, ListenableFuture, Uri, BitmapLoader, MediaMetadata

### Community 64 - "SortBy"
Cohesion: 0.15
Nodes (13): PlaylistSort, SortBy, added, album, artist, duration, .id, .label (+5 more)

### Community 65 - "View"
Cohesion: 0.18
Nodes (19): .body, .body, AddToPlaylistSheet, .body, FilterBanner, .body, FilterSheet, SongActions (+11 more)

### Community 66 - "Track"
Cohesion: 0.25
Nodes (5): ChangeSet, JSONObject, Playlist, Track, TrackRow

### Community 68 - "PlaylistView"
Cohesion: 0.18
Nodes (16): IndexSet, Entry, .id, PlaylistsView, .body, PlaylistView, .entries, .key (+8 more)

### Community 69 - "AppUI"
Cohesion: 0.21
Nodes (13): PlayerSheet, .controls, .upNext, Double, Player, MiniPlayer, RootView, .body (+5 more)

### Community 70 - "VectorTests"
Cohesion: 0.39
Nodes (4): Any, Int64, String, VectorTests

### Community 71 - "SongsGateApp"
Cohesion: 0.60
Nodes (4): Library, SyncManager, SongsGateApp, Application

### Community 72 - "Foundation"
Cohesion: 0.16
Nodes (8): AVFoundation, CryptoKit, Foundation, SongsGateCore, SwiftUI, UIKit, UniformTypeIdentifiers, XCTest

### Community 73 - "Image"
Cohesion: 0.22
Nodes (14): CGFloat, Image, Artwork, ArtworkView, .body, Library, String, TrackRow (+6 more)

### Community 74 - "RepeatMode"
Cohesion: 0.33
Nodes (6): CaseIterable, RepeatMode, all, .next, off, one

### Community 75 - "compareUTF16"
Cohesion: 0.31
Nodes (6): compareUTF16(), Merge, Bool, Int, Int64, String

### Community 76 - "ThemeMode"
Cohesion: 0.16
Nodes (14): ColorScheme, SongsGateApp, .body, Library, Player, SyncManager, ThemeMode, dark (+6 more)

### Community 77 - "SyncClientTest.kt"
Cohesion: 0.27
Nodes (8): FakeHub, JSONObject, SyncClient, SyncClientTest, Dispatcher, MockResponse, MockWebServer, RecordedRequest

### Community 78 - "YtTab"
Cohesion: 0.40
Nodes (5): YtTab, Downloads, ForYou, Playlists, Results

### Community 79 - "PlaylistSortTest.kt"
Cohesion: 0.20
Nodes (3): IntArray, ShuffleOrders, PlaylistSortTest

### Community 81 - "SyncStore"
Cohesion: 0.24
Nodes (3): ChangeSet, Track, SyncStore

### Community 83 - "lib.rs"
Cohesion: 0.40
Nodes (4): APP_NAME, DEFAULT_PORT, PROTOCOL, SERVICE_TYPE

### Community 84 - "LibraryView"
Cohesion: 0.20
Nodes (11): LibraryView, .shown, PlayButtons, .body, RowsBox, .id, Library, Player (+3 more)

### Community 85 - "formatTime"
Cohesion: 0.50
Nodes (4): .slider, formatTime(), Double, .subtitle

## Knowledge Gaps
- **191 isolated node(s):** `TITLE`, `ARTIST`, `ALBUM`, `ADDED`, `DURATION` (+186 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 421 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **11 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `App` connect `App` to `server.rs`, `post`, `.yt_list`, `ytdlp.rs`, `ThemeMode`, `SignIn`, `.refresh_view`, `.ui`, `main.rs`, `wire`?**
  _High betweenness centrality (0.213) - this node is a cross-community bridge._
- **Why does `State` connect `server.rs` to `Image`, `ytdlp.rs`, `Queue`, `youtube.rs`, `App`, `main.rs`, `PlaylistScreen`?**
  _High betweenness centrality (0.186) - this node is a cross-community bridge._
- **Why does `SongsGateApp` connect `ThemeMode` to `Foundation`, `App`, `AppUI`?**
  _High betweenness centrality (0.104) - this node is a cross-community bridge._
- **What connects `TITLE`, `ARTIST`, `ALBUM` to the rest of the system?**
  _191 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `filter.rs` be split into smaller, more focused modules?**
  _Cohesion score 0.07294117647058823 - nodes in this community are weakly interconnected._
- **Should `server.rs` be split into smaller, more focused modules?**
  _Cohesion score 0.06815968841285297 - nodes in this community are weakly interconnected._
- **Should `Db` be split into smaller, more focused modules?**
  _Cohesion score 0.07997038134024435 - nodes in this community are weakly interconnected._