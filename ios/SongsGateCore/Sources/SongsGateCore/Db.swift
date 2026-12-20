import Foundation

/// The iPhone's library database. Same tables as the other apps (docs/sync-protocol.md), except
/// that `path` is relative to the library folder. Safe to use from any thread.
public final class Db: @unchecked Sendable {
    private let sql: SQLite
    private let lock = NSRecursiveLock()

    public init(path: String) throws {
        sql = try SQLite(path: path)
        try sql.run("PRAGMA journal_mode=WAL")
        try sql.run("CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        try sql.run("""
            CREATE TABLE IF NOT EXISTS tracks(
                id TEXT PRIMARY KEY, file_name TEXT NOT NULL, title TEXT NOT NULL,
                artist TEXT NOT NULL DEFAULT '', album TEXT NOT NULL DEFAULT '',
                duration_ms INTEGER NOT NULL DEFAULT 0, size INTEGER NOT NULL DEFAULT 0,
                added_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, updated_by TEXT NOT NULL,
                deleted INTEGER NOT NULL DEFAULT 0, path TEXT, seq INTEGER NOT NULL DEFAULT 0)
            """)
        try sql.run("CREATE INDEX IF NOT EXISTS tracks_seq ON tracks(seq)")
        try sql.run("""
            CREATE TABLE IF NOT EXISTS playlists(
                id TEXT PRIMARY KEY, name TEXT NOT NULL, track_ids TEXT NOT NULL DEFAULT '[]',
                source_url TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL,
                updated_by TEXT NOT NULL, deleted INTEGER NOT NULL DEFAULT 0,
                seq INTEGER NOT NULL DEFAULT 0)
            """)
        try sql.run("CREATE INDEX IF NOT EXISTS playlists_seq ON playlists(seq)")
        if let id = meta("device_id") {
            deviceId = id
        } else {
            deviceId = UUID().uuidString.lowercased()
            setMeta("device_id", deviceId)
        }
    }

    private func locked<T>(_ f: () throws -> T) rethrows -> T {
        lock.lock()
        defer { lock.unlock() }
        return try f()
    }

    private func query(_ s: String, _ args: [SQLValue] = []) -> [[SQLValue]] {
        locked { (try? sql.query(s, args)) ?? [] }
    }

    private func run(_ s: String, _ args: [SQLValue] = []) {
        locked { _ = try? sql.run(s, args) }
    }

    private func transaction(_ f: () -> Void) {
        locked { () -> Void in
            run("BEGIN")
            f()
            run("COMMIT")
        }
    }

    /// This device's id, made once and kept.
    public private(set) var deviceId = ""

    // MARK: meta

    public func meta(_ key: String) -> String? {
        query("SELECT value FROM meta WHERE key = ?", [.text(key)]).first?.first?.text
    }

    /// Every meta value whose key starts with `prefix`, by key.
    public func meta(prefix: String) -> [String: String] {
        var out: [String: String] = [:]
        for r in query("SELECT key, value FROM meta WHERE substr(key, 1, ?) = ?", [.int(Int64(prefix.count)), .text(prefix)]) {
            if let k = r[0].text, let v = r[1].text { out[k] = v }
        }
        return out
    }

    public func setMeta(_ key: String, _ value: String?) {
        if let value {
            run("INSERT OR REPLACE INTO meta(key, value) VALUES(?, ?)", [.text(key), .text(value)])
        } else {
            run("DELETE FROM meta WHERE key = ?", [.text(key)])
        }
    }

    private func metaLong(_ key: String) -> Int64 { meta(key).flatMap { Int64($0) } ?? 0 }

    private func stamp() -> Int64 {
        locked { () -> Int64 in
            let v = Merge.stamp(last: metaLong("clock_last"), now: nowMs())
            setMeta("clock_last", String(v))
            return v
        }
    }

    private func observe(_ remote: Int64) {
        locked { () -> Void in
            if remote > metaLong("clock_last") { setMeta("clock_last", String(remote)) }
        }
    }

    private func nextSeq() -> Int64 {
        locked { () -> Int64 in
            let v = metaLong("seq") + 1
            setMeta("seq", String(v))
            return v
        }
    }

    // MARK: tracks

    private let trackCols =
        "id, file_name, title, artist, album, duration_ms, size, added_at, updated_at, updated_by, deleted, path, seq"

    private func trackRow(_ r: [SQLValue]) -> TrackRow {
        TrackRow(
            track: Track(
                id: r[0].text ?? "", fileName: r[1].text ?? "", title: r[2].text ?? "",
                artist: r[3].text ?? "", album: r[4].text ?? "", durationMs: r[5].int, size: r[6].int,
                addedAt: r[7].int, updatedAt: r[8].int, updatedBy: r[9].text ?? "", deleted: r[10].int != 0
            ),
            path: r[11].text
        )
    }

    public func tracks() -> [TrackRow] {
        query("SELECT \(trackCols) FROM tracks WHERE deleted = 0 ORDER BY title COLLATE NOCASE").map(trackRow)
    }

    public func track(_ id: String) -> TrackRow? {
        query("SELECT \(trackCols) FROM tracks WHERE id = ?", [.text(id)]).first.map(trackRow)
    }

    private func writeTrack(_ t: Track, path: String?, seq: Int64) {
        run(
            "INSERT OR REPLACE INTO tracks(\(trackCols)) VALUES(?,?,?,?,?,?,?,?,?,?,?,?,?)",
            [
                .text(t.id), .text(t.fileName), .text(t.title), .text(t.artist), .text(t.album),
                .int(t.durationMs), .int(t.size), .int(t.addedAt), .int(t.updatedAt), .text(t.updatedBy),
                .int(t.deleted ? 1 : 0), path.map { .text($0) } ?? .null, .int(seq),
            ]
        )
    }

    /// Records a file this device now has. Returns false if the track was already here.
    @discardableResult
    public func addLocalTrack(_ t: Track, path: String) -> Bool {
        locked { () -> Bool in
            if let existing = track(t.id), !existing.track.deleted {
                if existing.path != nil { return false }
                setTrackPath(t.id, path)
                return true
            }
            var stamped = t
            stamped.updatedAt = stamp()
            stamped.updatedBy = deviceId
            stamped.deleted = false
            if stamped.addedAt == 0 { stamped.addedAt = nowMs() }
            writeTrack(stamped, path: path, seq: nextSeq())
            return true
        }
    }

    public func setTrackPath(_ id: String, _ path: String?) {
        run("UPDATE tracks SET path = ? WHERE id = ?", [path.map { .text($0) } ?? .null, .text(id)])
    }

    /// Tombstones the track and removes it from playlists. Returns its file path, if any.
    @discardableResult
    public func deleteTrack(_ id: String) -> String? {
        locked { () -> String? in
            guard let row = track(id) else { return nil }
            transaction {
                var t = row.track
                t.deleted = true
                t.updatedAt = stamp()
                t.updatedBy = deviceId
                writeTrack(t, path: nil, seq: nextSeq())
                for p in playlists() where p.trackIds.contains(id) {
                    var q = p
                    q.trackIds.removeAll { $0 == id }
                    savePlaylist(q)
                }
            }
            return row.path
        }
    }

    public func missingTracks() -> [Track] {
        query("SELECT \(trackCols) FROM tracks WHERE deleted = 0 AND path IS NULL").map { trackRow($0).track }
    }

    public func knownPaths() -> [(String, String)] {
        query("SELECT id, path FROM tracks WHERE path IS NOT NULL").compactMap { r in
            guard let id = r[0].text, let p = r[1].text else { return nil }
            return (id, p)
        }
    }

    // MARK: playlists

    private let playlistCols = "id, name, track_ids, source_url, updated_at, updated_by, deleted"

    private func playlistRow(_ r: [SQLValue]) -> Playlist {
        let ids = (r[2].text.flatMap { try? JSONDecoder().decode([String].self, from: Data($0.utf8)) }) ?? []
        return Playlist(
            id: r[0].text ?? "", name: r[1].text ?? "", trackIds: ids, sourceUrl: r[3].text ?? "",
            updatedAt: r[4].int, updatedBy: r[5].text ?? "", deleted: r[6].int != 0
        )
    }

    public func playlists() -> [Playlist] {
        query("SELECT \(playlistCols) FROM playlists WHERE deleted = 0 ORDER BY name COLLATE NOCASE").map(playlistRow)
    }

    public func playlist(_ id: String) -> Playlist? {
        query("SELECT \(playlistCols) FROM playlists WHERE id = ?", [.text(id)]).first.map(playlistRow)
    }

    private func writePlaylist(_ p: Playlist, seq: Int64) {
        let ids = String(decoding: (try? JSONEncoder().encode(p.trackIds)) ?? Data("[]".utf8), as: UTF8.self)
        run(
            "INSERT OR REPLACE INTO playlists(\(playlistCols), seq) VALUES(?,?,?,?,?,?,?,?)",
            [
                .text(p.id), .text(p.name), .text(ids), .text(p.sourceUrl), .int(p.updatedAt),
                .text(p.updatedBy), .int(p.deleted ? 1 : 0), .int(seq),
            ]
        )
    }

    /// Stamps and stores a local change.
    @discardableResult
    public func savePlaylist(_ p: Playlist) -> Playlist {
        locked { () -> Playlist in
            var s = p
            s.updatedAt = stamp()
            s.updatedBy = deviceId
            writePlaylist(s, seq: nextSeq())
            return s
        }
    }

    @discardableResult
    public func createPlaylist(_ name: String) -> Playlist {
        savePlaylist(Playlist(id: UUID().uuidString.lowercased(), name: name))
    }

    /// Applies `f` to a live playlist; `f` returns nil to leave it unchanged.
    public func editPlaylist(_ id: String, _ f: (Playlist) -> Playlist?) {
        locked { () -> Void in
            guard let p = playlist(id), !p.deleted, let changed = f(p) else { return }
            savePlaylist(changed)
        }
    }

    public func deletePlaylist(_ id: String) {
        editPlaylist(id) { p in
            var q = p
            q.deleted = true
            q.trackIds = []
            return q
        }
    }

    // MARK: sync

    /// Local changes with seq above `since`, and the highest seq included.
    public func localChanges(since: Int64) -> (Int64, ChangeSet) {
        locked { () -> (Int64, ChangeSet) in
            var maxSeq = since
            let tracks = query("SELECT \(trackCols) FROM tracks WHERE seq > ? ORDER BY seq", [.int(since)]).map { r -> Track in
                maxSeq = max(maxSeq, r[12].int)
                return trackRow(r).track
            }
            let playlists = query("SELECT \(playlistCols), seq FROM playlists WHERE seq > ? ORDER BY seq", [.int(since)]).map { r -> Playlist in
                maxSeq = max(maxSeq, r[7].int)
                return playlistRow(r)
            }
            return (maxSeq, ChangeSet(tracks: tracks, playlists: playlists))
        }
    }

    /// Merges hub records. Applied records get seq 0: they came from the hub and are never pushed
    /// back. Returns how many were applied and the paths of files whose track was deleted.
    public func applyRemote(_ changes: ChangeSet) -> (count: Int, removedPaths: [String]) {
        locked { () -> (count: Int, removedPaths: [String]) in
            var count = 0
            var removed: [String] = []
            transaction {
                for r in changes.tracks {
                    observe(r.updatedAt)
                    let local = track(r.id)
                    guard Merge.shouldApply(localAt: local?.track.updatedAt, localBy: local?.track.updatedBy, remoteAt: r.updatedAt, remoteBy: r.updatedBy) else { continue }
                    var path = local?.path
                    if r.deleted, let p = path {
                        removed.append(p)
                        path = nil
                    }
                    writeTrack(r, path: path, seq: 0)
                    count += 1
                }
                for r in changes.playlists {
                    observe(r.updatedAt)
                    let local = playlist(r.id)
                    guard Merge.shouldApply(localAt: local?.updatedAt, localBy: local?.updatedBy, remoteAt: r.updatedAt, remoteBy: r.updatedBy) else { continue }
                    writePlaylist(r, seq: 0)
                    count += 1
                }
            }
            return (count, removed)
        }
    }
}
