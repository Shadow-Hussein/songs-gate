# Graph Report - songs-gate  (2026-12-11)

## Corpus Check
- 59 files · ~46,575 words
- Verdict: corpus is large enough that graph structure adds value.

## Summary
- 877 nodes · 1988 edges · 38 communities (28 shown, 6 thin omitted)
- Extraction: 98% EXTRACTED · 2% INFERRED · 0% AMBIGUOUS · INFERRED: 32 edges (avg confidence: 0.85)
- Token cost: 0 input · 0 output

## Graph Freshness
- Built from commit: `a22ebe34`
- Run `git rev-parse HEAD` and compare to check if the graph is stale.
- Run `graphify update .` after code changes (no API cost).

## Community Hubs (Navigation)
- App
- server.rs
- Db
- SyncClientTest.kt
- CLAUDE.md
- Library
- SyncClient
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
- DiscoveryListener
- graphify reference: GitHub clone and cross-repo merge
- graphify reference: transcribe video and audio
- graphify
- extraction-spec.md
- songsgate-app
- .query
- clock.rs
- mdns.rs

## God Nodes (most connected - your core abstractions)
1. `App` - 70 edges
2. `Library` - 50 edges
3. `Db` - 39 edges
4. `Db` - 33 edges
5. `wire()` - 33 edges
6. `SongsGateApp` - 24 edges
7. `YouTube` - 23 edges
8. `Formats` - 22 edges
9. `PlayerController` - 18 edges
10. `YtDlp` - 18 edges

## Surprising Connections (you probably didn't know these)
- `SyncManager` --calls--> `Discovery`  [INFERRED]
  android/app/src/main/java/com/songsgate/player/sync/SyncManager.kt → android/app/src/main/java/com/songsgate/player/sync/Discovery.kt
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

## Communities (38 total, 6 thin omitted)

### Community 0 - "App"
Cohesion: 0.06
Nodes (43): AppWindow, DownloadItem, Into, Rc, RefCell, ResultItem, Runtime, SharedString (+35 more)

### Community 1 - "server.rs"
Cohesion: 0.09
Nodes (55): ApiError, Body, ConnectInfo, Display, HeaderMap, Instant, Json, Next (+47 more)

### Community 2 - "Db"
Cohesion: 0.09
Nodes (29): Applied, Connection, add_delete_and_tombstone_flow(), concurrent_playlist_rename_later_wins(), Db, default_device_name(), PLAYLIST_COLS, playlist_from_row() (+21 more)

### Community 3 - "SyncClientTest.kt"
Cohesion: 0.07
Nodes (19): ChangeSet, JSONObject, Playlist, Track, ChangeSet, Track, SyncStore, FakeHub (+11 more)

### Community 4 - "CLAUDE.md"
Cohesion: 0.05
Nodes (41): Architecture, Changing the sync protocol, Code style, Commands, Conventions, Git branches, Gotchas, graphify (+33 more)

### Community 5 - "Library"
Cohesion: 0.10
Nodes (11): ImportReport, ChangeSet, Context, Playlist, StateFlow, Track, TrackRow, Uri (+3 more)

### Community 6 - "SyncClient"
Cohesion: 0.12
Nodes (16): HubInfo, JSONObject, Request, Response, SyncClient, SyncException, SyncResult, Context (+8 more)

### Community 7 - "Db"
Cohesion: 0.14
Nodes (8): Applied, Db, ChangeSet, Playlist, Track, TrackRow, SQLiteDatabase, SQLiteOpenHelper

### Community 8 - "YouTube"
Cohesion: 0.09
Nodes (15): Merge, YtHit, DownloadUi, Choice, JSONObject, Result, StateFlow, YouTube (+7 more)

### Community 9 - "ytdlp.rs"
Cohesion: 0.11
Nodes (28): Client, Command, CREATE_NO_WINDOW, DOWNLOAD_URL, Entry, extract_ffmpeg(), fetch_to(), ffmpeg_extras() (+20 more)

### Community 10 - "Screens.kt"
Cohesion: 0.08
Nodes (49): android, TrackRow, StateFlow, TrackRow, NowPlaying, onEvents(), PlayerController, SongsGateApp (+41 more)

### Community 11 - "PlaybackService.kt"
Cohesion: 0.15
Nodes (14): Intent, PlaybackService, Callback, Listener, Intent, MainActivity, SongsGateTheme(), Bundle (+6 more)

### Community 12 - "library.rs"
Cohesion: 0.18
Nodes (24): cover_art(), hash_file(), import_file(), import_hashes_dedupes_and_scans(), ImportMode, ImportOutcome, is_media(), MEDIA_EXTENSIONS (+16 more)

### Community 13 - "What You Must Do When Invoked"
Cohesion: 0.08
Nodes (24): For /graphify add and --watch, For /graphify query, For the commit hook and native CLAUDE.md integration, For --update and --cluster-only, /graphify, Honesty Rules, Interpreter guard for subcommands, Part A - Structural extraction for code files (+16 more)

### Community 14 - "Queue"
Cohesion: 0.17
Nodes (10): ids(), plays_in_order_and_stops(), Queue, Repeat, repeat_modes(), Fn, Option, String (+2 more)

### Community 15 - "Player"
Cohesion: 0.20
Nodes (17): Duration, MediaPlayer, Receiver, Sender, Cmd, handle(), Load, Player (+9 more)

### Community 16 - "merge.rs"
Cohesion: 0.33
Nodes (8): Ordering, Version, compare(), merge_vectors(), Option, Value, should_apply(), vectors()

### Community 17 - "youtube.rs"
Cohesion: 0.16
Nodes (31): add(), args(), audio_formats(), Choice, DETAILS_TEMPLATE, fills_in_details(), fmt_duration(), fmt_size() (+23 more)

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
Cohesion: 0.13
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

### Community 25 - "DiscoveryListener"
Cohesion: 0.22
Nodes (5): Discovery, DiscoveryListener, FoundHub, Flow, NsdServiceInfo

### Community 35 - ".query"
Cohesion: 0.42
Nodes (4): DeviceFile, DeviceMedia, Context, Uri

### Community 37 - "mdns.rs"
Cohesion: 0.83
Nodes (3): advertise(), Result, ServiceDaemon

## Knowledge Gaps
- **96 isolated node(s):** `songsgate-app`, `DETAIL_WORKERS`, `DOWNLOAD_URL`, `FFMPEG_URL`, `SEARCH_RESULTS` (+91 more)
  These have ≤1 connection - possible missing edges or undocumented components. (Counts symbols only; 199 node(s) total have ≤1 connection when file, concept and rationale nodes are included.)
- **6 thin communities (<3 nodes) omitted from report** — run `graphify query` to explore isolated nodes.

## Suggested Questions
_Questions this graph is uniquely positioned to answer:_

- **Why does `SongsGateApp` connect `Screens.kt` to `YouTube`, `PlaybackService.kt`, `Library`, `SyncClient`?**
  _High betweenness centrality (0.141) - this node is a cross-community bridge._
- **Why does `App` connect `App` to `server.rs`, `ytdlp.rs`, `Player`?**
  _High betweenness centrality (0.135) - this node is a cross-community bridge._
- **Why does `Library` connect `Library` to `YouTube`, `Screens.kt`, `SyncClientTest.kt`, `SyncClient`?**
  _High betweenness centrality (0.122) - this node is a cross-community bridge._
- **What connects `songsgate-app`, `DETAIL_WORKERS`, `DOWNLOAD_URL` to the rest of the system?**
  _96 weakly-connected nodes found - possible documentation gaps or missing edges._
- **Should `App` be split into smaller, more focused modules?**
  _Cohesion score 0.06466916354556804 - nodes in this community are weakly interconnected._
- **Should `server.rs` be split into smaller, more focused modules?**
  _Cohesion score 0.08852459016393442 - nodes in this community are weakly interconnected._
- **Should `Db` be split into smaller, more focused modules?**
  _Cohesion score 0.08729081863410222 - nodes in this community are weakly interconnected._