# Graph Report - songs-gate  (2026-12-11)

## Corpus Check
- 60 files · ~53,099 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 991 nodes · 2319 edges · 42 communities (32 shown, 6 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 39 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `21a23ef8`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- wire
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
- PlaybackService.kt
- library.rs
- What You Must Do When Invoked
- Queue
- Player
- merge.rs
- youtube.rs
- model.rs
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
- mdns.rs
- App
- post
- art.rs
- .want_thumbs

## God Nodes (most connected - your core abstractions)
1. `App` - 88 edges
2. `Library` - 50 edges
3. `wire()` - 42 edges
4. `Db` - 40 edges
5. `Db` - 33 edges
6. `Formats` - 25 edges
7. `SongsGateApp` - 24 edges
8. `PlayerController` - 24 edges
9. `Hub` - 24 edges
10. `YouTube` - 23 edges

## Surprising Connections (you probably didn't know these)
- `SyncManager` --calls--> `SyncClient`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/sync/SyncManager.kt → android/app/src/main/java/com/songsgate/player/sync/SyncClient.kt
- `YouTubeScreen()` --calls--> `Tab`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/ui/YouTubeScreen.kt → android/app/src/main/java/com/songsgate/player/ui/Screens.kt
- `router()` --calls--> `post()`  [INFERRED]
  windows/songsgate-core/src/server.rs → windows/songsgate-app/src/main.rs
- `ago()` --calls--> `now_ms()`  [INFERRED]
  windows/songsgate-app/src/main.rs → windows/songsgate-core/src/lib.rs
- `put_file()` --calls--> `unique_path()`  [INFERRED]
  windows/songsgate-core/src/server.rs → windows/songsgate-core/src/library.rs

## Import Cycles
- None detected.

## Communities (42 total, 6 thin omitted)

### Community 0 - "wire"
Cohesion: 0.12
Nodes (6): AppWindow, Into, ThumbDone, added_message(), Vec, wire()

### Community 1 - "server.rs"
Cohesion: 0.07
Nodes (68): ApiError, AtomicU64, Body, ConnectInfo, Display, Duration, HeaderMap, Instant (+60 more)

### Community 2 - "Db"
Cohesion: 0.09
Nodes (29): Applied, Connection, add_delete_and_tombstone_flow(), concurrent_playlist_rename_later_wins(), Db, default_device_name(), PLAYLIST_COLS, playlist_from_row() (+21 more)

### Community 3 - "SyncClient"
Cohesion: 0.06
Nodes (27): ChangeSet, JSONObject, Playlist, Track, HubInfo, JSONObject, Request, Response (+19 more)

### Community 4 - "CLAUDE.md"
Cohesion: 0.04
Nodes (42): Architecture, Changing the sync protocol, Code style, Commands, Conventions, Git branches, Gotchas, graphify (+34 more)

### Community 5 - "Library"
Cohesion: 0.09
Nodes (12): ImportReport, ChangeSet, Context, Playlist, StateFlow, Track, TrackRow, Uri (+4 more)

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
Nodes (29): Client, Command, CREATE_NO_WINDOW, DOWNLOAD_URL, Entry, extract_ffmpeg(), fetch(), fetch_to() (+21 more)

### Community 10 - "Screens.kt"
Cohesion: 0.06
Nodes (65): android, TrackRow, StateFlow, TrackRow, NowPlaying, onEvents(), PlayerController, QueueItem (+57 more)

### Community 11 - "PlaybackService.kt"
Cohesion: 0.14
Nodes (14): Intent, PlaybackService, Callback, Listener, Intent, MainActivity, SongsGateTheme(), Bundle (+6 more)

### Community 12 - "library.rs"
Cohesion: 0.18
Nodes (24): cover_art(), hash_file(), import_file(), import_hashes_dedupes_and_scans(), ImportMode, ImportOutcome, is_media(), MEDIA_EXTENSIONS (+16 more)

### Community 13 - "What You Must Do When Invoked"
Cohesion: 0.08
Nodes (24): For /graphify add and --watch, For /graphify query, For the commit hook and native CLAUDE.md integration, For --update and --cluster-only, /graphify, Honesty Rules, Interpreter guard for subcommands, Part A - Structural extraction for code files (+16 more)

### Community 14 - "Queue"
Cohesion: 0.16
Nodes (12): ids(), jump_remove_and_clear(), plays_in_order_and_stops(), Queue, remove_keeps_shuffled_order(), Repeat, repeat_modes(), Fn (+4 more)

### Community 15 - "Player"
Cohesion: 0.23
Nodes (15): MediaPlayer, Receiver, Sender, Cmd, handle(), Load, Player, Arc (+7 more)

### Community 16 - "merge.rs"
Cohesion: 0.33
Nodes (8): Ordering, Version, compare(), merge_vectors(), Option, Value, should_apply(), vectors()

### Community 17 - "youtube.rs"
Cohesion: 0.14
Nodes (34): add(), args(), audio_formats(), Choice, DETAILS_TEMPLATE, file_video_id(), fills_in_details(), finds_the_video_id_in_file_names() (+26 more)

### Community 18 - "model.rs"
Cohesion: 0.40
Nodes (10): Applied, ChangeSet, ChangesResponse, Peer, Playlist, Option, String, Vec (+2 more)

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
Cohesion: 0.12
Nodes (26): RefCell, add_to_playlist(), ago(), bind_addr(), default_root(), DETAIL_WORKERS, existing_download(), file_key() (+18 more)

### Community 35 - ".query"
Cohesion: 0.42
Nodes (4): DeviceFile, DeviceMedia, Context, Uri

### Community 37 - "mdns.rs"
Cohesion: 0.83
Nodes (3): advertise(), Result, ServiceDaemon

### Community 38 - "App"
Cohesion: 0.11
Nodes (12): DownloadItem, ResultItem, Runtime, SharedString, VecModel, Weak, App, Arc (+4 more)

### Community 39 - "post"
Cohesion: 0.18
Nodes (13): BOOL, FileDialog, HWND, LPARAM, Rc, T, main(), post() (+5 more)

### Community 40 - "art.rs"
Cohesion: 0.28
Nodes (13): Cached, crops_to_a_square(), image_path(), none_path(), png(), Option, Path, PathBuf (+5 more)

### Community 41 - ".want_thumbs"
Cohesion: 0.29
Nodes (5): IntoIterator, Item, TrackItem, fmt_ms(), TrackRow

## Knowledge Gaps
- **99 isolated node(s):** `songsgate-app`, `REPO_URL`, `DETAIL_WORKERS`, `DOWNLOAD_URL`, `FFMPEG_URL` (+94 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 217 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **6 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `State` connect `server.rs` to `wire`, `App`, `ytdlp.rs`, `Screens.kt`, `Queue`, `youtube.rs`, `main.rs`?**
  _High betweenness centrality (0.165) - this node is a cross-community bridge._
- **Why does `SongsGateApp` connect `Screens.kt` to `YouTube`, `PlaybackService.kt`, `Library`, `SyncManager`?**
  _High betweenness centrality (0.145) - this node is a cross-community bridge._
- **Why does `App` connect `App` to `wire`, `server.rs`, `post`, `.want_thumbs`, `ytdlp.rs`, `Player`, `main.rs`?**
  _High betweenness centrality (0.136) - this node is a cross-community bridge._
- **What connects `songsgate-app`, `REPO_URL`, `DETAIL_WORKERS` to the rest of the system?**
  _99 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `wire` be split into smaller, more focused modules?**
  _Cohesion score 0.11666666666666667 - nodes in this community are weakly interconnected._
- **Should `server.rs` be split into smaller, more focused modules?**
  _Cohesion score 0.0695970695970696 - nodes in this community are weakly interconnected._
- **Should `Db` be split into smaller, more focused modules?**
  _Cohesion score 0.08604038630377524 - nodes in this community are weakly interconnected._