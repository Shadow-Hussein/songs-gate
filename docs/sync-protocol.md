# Songs;Gate sync protocol (v1)

Both apps implement this document. If code and this document disagree, fix one of them.

## Roles

- **Hub:** the Windows app. It runs an HTTP server on TCP port **52801** and advertises it over mDNS.
- **Client:** the Android and iPhone apps. A client finds the hub, pairs once, and then drives every sync run.

The result is a full two-way mirror. Every track file and every playlist ends up on both devices, and a deletion on either side is applied on the other.

## Records

Two kinds of records are synced. Field names are the JSON names used on the wire.

### Track

| field | type | notes |
|---|---|---|
| `id` | string | lowercase hex **SHA-256 of the file's bytes**. The same file imported on two devices is therefore one track. |
| `file_name` | string | preferred file name, e.g. `Song.m4a`. A device may store the file under another name if this one is taken. |
| `title` | string | |
| `artist` | string | may be empty |
| `album` | string | may be empty |
| `duration_ms` | int64 | 0 when unknown |
| `size` | int64 | bytes |
| `added_at` | int64 | unix ms |
| `updated_at` | int64 | clock value, see below |
| `updated_by` | string | device id that made this version |
| `deleted` | bool | tombstone |

### Playlist

| field | type | notes |
|---|---|---|
| `id` | string | random UUID v4 |
| `name` | string | |
| `track_ids` | string[] | ordered track ids. A playlist may name tracks that are deleted or not downloaded yet; apps hide those. |
| `source_url` | string | YouTube playlist URL it came from, or empty |
| `updated_at` | int64 | |
| `updated_by` | string | |
| `deleted` | bool | tombstone |

Local-only columns that are **never** sent: the file's path on this device (the iPhone stores it relative to its library folder), whether the file is present, and the local change sequence `seq`.

## Clock

Each device keeps `last` (int64, persisted). To stamp a local change:

```
updated_at = max(now_unix_ms, last + 1); last = updated_at
```

When a remote record is received: `last = max(last, remote.updated_at)`.

## Merge rule (last writer wins, per record)

For a remote record `r` and the local record `l` with the same `id` (kind is tracks or playlists, never mixed):

- no `l` → apply `r`
- `(r.updated_at, r.updated_by) > (l.updated_at, l.updated_by)` → apply `r` (compare `updated_at` numerically, then `updated_by` as a plain byte-wise string)
- otherwise → keep `l`

Applying a whole record replaces every synced field, including `deleted`. Equal versions are a no-op, so pushing the same record twice is harmless.

When a track is applied with `deleted = true`, the device deletes its file. When a local user deletes a track, the device also removes that id from every playlist that contains it (one playlist change each).

`docs/test-vectors/merge.json` lists cases that both test suites run.

## Change sequence

Every device keeps a local integer `seq` per record.

- The hub sets `seq = ++counter` on every local change and every applied remote record.
- The client sets `seq = ++counter` on every local change, and `seq = 0` on applied remote records (they came from the hub, so they never need pushing back).

## Pairing

The hub shows a 6-digit code in its Sync screen. It changes every 5 minutes, after a successful pairing, and after 5 wrong attempts.

```
POST /pair        {"code":"123456","device_id":"<client id>","device_name":"Pixel 8"}
200               {"token":"<64 hex chars>","hub_id":"<hub id>","hub_name":"Desktop"}
403               {"error":"bad code"}
```

The client stores the token in its private app storage. The hub stores only the token's SHA-256. Every other endpoint except `/info` needs `Authorization: Bearer <token>`, otherwise `401`.

The hub answers only requests from loopback, private (10/8, 172.16/12, 192.168/16), link-local, or IPv6 unique-local addresses. Others get `403`.

## Endpoints (hub)

All bodies are JSON (`application/json; charset=utf-8`), except file bodies.

### `GET /info` (no auth)
```
{"app":"songs-gate","protocol":1,"hub_id":"...","hub_name":"..."}
```

### `GET /changes?since=<seq>`
Returns every record whose hub `seq > since`, except records whose `updated_by` is the calling device (it already has that version or a newer one).
```
{"cursor": <hub's highest seq>, "tracks":[Track...], "playlists":[Playlist...]}
```

### `POST /changes`
Body `{"tracks":[...],"playlists":[...]}`. The hub merges each record with the merge rule.
```
{"applied": <number of records applied>}
```

### `GET /missing`
Ids of non-deleted tracks whose file the hub does not have.
```
{"track_ids":["..."]}
```

### `GET /wait?after=<token>`
Long poll that tells an open client when to sync. Answers at once if the current token differs from `after` (or `after` is missing), otherwise when it changes, or after 25 seconds with the same token.
```
{"token":"<seq>.<n>"}
```
The token is opaque to the client: compare it for equality only. It changes when the hub has something new for the caller (the highest seq among versions not made by the caller grows) and when the user clicks **Sync now** on the PC. A hub without this endpoint answers `404`; the client then just doesn't listen. A device that made a request in the last 40 seconds is shown as connected on the PC.

### `GET /files/{id}`
The file's bytes. Supports `Range: bytes=N-` (returns `206`), so the client can resume a download. `404` if the hub has no file for that track.

### `PUT /files/{id}`
Body is the raw file. The hub writes it to a temp file, checks that its SHA-256 equals `id`, then moves it into the library folder under the track's `file_name` (or a free variant). `400` on hash mismatch, `404` if the track record is unknown (push the record first).

## One sync run (client)

1. `GET /info`; stop if `hub_id` is not the paired hub.
2. `GET /changes?since=<pulled>`; merge every record; remember `cursor`.
3. `POST /changes` with every local record whose `seq > <pushed>`; then set `pushed` to the highest seq sent.
4. `GET /missing`; `PUT` each listed file the client has.
5. For each non-deleted track whose file the client lacks: `GET /files/{id}` into `<name>.part`, resuming with `Range` if the part exists, verify SHA-256, then move it into place.
6. Set `pulled = cursor` from step 2, and save the time of the last sync.

A run happens when the user taps **Sync now** on the phone, when the app opens and finds the hub, a few seconds after the user changes the library on the phone, every 6 hours on unmetered Wi-Fi (Android only), and, while the app is open, when `GET /wait` returns a new token (a change on the PC, or **Sync now** clicked on the PC). The client keeps one `/wait` request open while the app is on screen, sending the last token it got.

## Discovery

The hub advertises `_songsgate._tcp.local.` on port 52801 with TXT `id=<hub id>`, `name=<hub name>`, `proto=1`. The client browses for that type and falls back to an address the user types.
