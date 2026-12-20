import AVFoundation
import Foundation
import SongsGateCore

/// Runs `f` on the main thread, now if already there.
func onMain(_ f: @escaping () -> Void) {
    if Thread.isMainThread { f() } else { DispatchQueue.main.async(execute: f) }
}

/// The iPhone's songs and playlists: files in the app's Documents folder (visible in the Files
/// app under On My iPhone → Songs;Gate) plus the database.
final class Library: ObservableObject, SyncStore, @unchecked Sendable {
    let db: Db
    /// Where songs are kept. Paths in the database are relative to it.
    let dir: URL
    private let partDir: URL

    @Published private(set) var tracks: [TrackRow] = []
    @Published private(set) var playlists: [Playlist] = []
    @Published private(set) var filters: [String: SongFilter] = [:]

    /// Called after the user changes the library on this iPhone, so it can be synced soon.
    var onLocalChange: () -> Void = {}

    struct Meta {
        var title: String
        var artist = ""
        var album = ""
        var durationMs: Int64 = 0
    }

    init() {
        let fm = FileManager.default
        dir = fm.urls(for: .documentDirectory, in: .userDomainMask)[0]
        let support = fm.urls(for: .applicationSupportDirectory, in: .userDomainMask)[0]
        partDir = fm.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("parts")
        try? fm.createDirectory(at: support, withIntermediateDirectories: true)
        try? fm.createDirectory(at: partDir, withIntermediateDirectories: true)
        do {
            db = try Db(path: support.appendingPathComponent("library.db").path)
        } catch {
            fatalError("Can't open the library database: \(error)")
        }
        filters = db.meta(prefix: "filter:").mapValues { SongFilter.fromJson($0) }
        reload()
    }

    /// Reads the lists again from the database.
    func reload() {
        let t = db.tracks()
        let p = db.playlists()
        onMain {
            self.tracks = t
            self.playlists = p
        }
    }

    func url(for row: TrackRow) -> URL? { row.path.map { dir.appendingPathComponent($0) } }

    func row(_ id: String) -> TrackRow? { tracks.first { $0.id == id } ?? db.track(id) }

    func isPresent(_ row: TrackRow) -> Bool {
        guard let u = url(for: row) else { return false }
        return FileManager.default.fileExists(atPath: u.path)
    }

    /// Keeps `f` as the filter of the list `key`; never synced.
    func setFilter(_ key: String, _ f: SongFilter) {
        db.setMeta(key, f == SongFilter() ? nil : f.toJson())
        if f == SongFilter() { filters.removeValue(forKey: key) } else { filters[key] = f }
    }

    func filter(_ key: String) -> SongFilter { filters[key] ?? SongFilter() }

    // MARK: files

    /// The file's path relative to the library folder.
    private func relative(_ url: URL) -> String {
        let base = dir.resolvingSymlinksInPath().standardizedFileURL.pathComponents
        let comps = url.resolvingSymlinksInPath().standardizedFileURL.pathComponents
        if comps.count > base.count, Array(comps.prefix(base.count)) == base {
            return comps.dropFirst(base.count).joined(separator: "/")
        }
        return url.lastPathComponent
    }

    /// Media files in the library folder and its folders, skipping hidden ones and the Inbox.
    private func mediaFiles() -> [URL] {
        guard let e = FileManager.default.enumerator(
            at: dir, includingPropertiesForKeys: [.isRegularFileKey], options: [.skipsHiddenFiles]
        ) else { return [] }
        var out: [URL] = []
        for case let u as URL in e {
            if u.lastPathComponent == "Inbox" {
                e.skipDescendants()
                continue
            }
            if (try? u.resourceValues(forKeys: [.isRegularFileKey]).isRegularFile) == true, Files.isMedia(u.lastPathComponent) {
                out.append(u)
            }
        }
        return out
    }

    /// Matches the database with the folder: tracks whose file vanished become "not downloaded",
    /// and media files put in the folder (with the Files app, say) join the library.
    func rescan() async {
        let fm = FileManager.default
        var known = Set<String>()
        for (id, path) in db.knownPaths() {
            if fm.fileExists(atPath: dir.appendingPathComponent(path).path) { known.insert(path) } else { db.setTrackPath(id, nil) }
        }
        var added = false
        for f in mediaFiles() where !known.contains(relative(f)) {
            guard let h = try? Files.hash(f) else { continue }
            let (id, size) = h
            let meta = await Self.readMeta(f)
            if db.addLocalTrack(trackFor(id: id, file: f, size: size, meta: meta), path: relative(f)) { added = true }
        }
        reload()
        if added { onLocalChange() }
    }

    struct ImportReport {
        var added = 0, duplicates = 0, failed = 0
    }

    /// Copies files picked in the Files app into the library.
    func importFiles(_ urls: [URL]) async -> ImportReport {
        var report = ImportReport()
        for u in urls {
            let scoped = u.startAccessingSecurityScopedResource()
            defer { if scoped { u.stopAccessingSecurityScopedResource() } }
            do {
                let tmp = partDir.appendingPathComponent("import-\(UUID().uuidString).part")
                try FileManager.default.copyItem(at: u, to: tmp)
                let (id, size) = try Files.hash(tmp)
                if try await addFile(id: id, size: size, tmp: tmp, name: u.lastPathComponent) {
                    report.added += 1
                } else {
                    report.duplicates += 1
                }
            } catch {
                report.failed += 1
            }
        }
        reload()
        if report.added > 0 { onLocalChange() }
        return report
    }

    /// Puts `tmp` into the library under `name` unless the track is already here.
    private func addFile(id: String, size: Int64, tmp: URL, name: String) async throws -> Bool {
        let fm = FileManager.default
        if let existing = db.track(id), !existing.track.deleted, isPresent(existing) {
            try? fm.removeItem(at: tmp)
            return false
        }
        let dest = Files.unique(in: dir, name: name)
        try fm.moveItem(at: tmp, to: dest)
        let meta = await Self.readMeta(dest)
        db.addLocalTrack(trackFor(id: id, file: dest, size: size, meta: meta), path: relative(dest))
        return true
    }

    private func trackFor(id: String, file: URL, size: Int64, meta: Meta) -> Track {
        Track(
            id: id, fileName: file.lastPathComponent, title: meta.title, artist: meta.artist,
            album: meta.album, durationMs: meta.durationMs, size: size
        )
    }

    static func readMeta(_ url: URL) async -> Meta {
        var m = Meta(title: url.deletingPathExtension().lastPathComponent)
        let asset = AVURLAsset(url: url)
        if let items = try? await asset.load(.commonMetadata) {
            func text(_ id: AVMetadataIdentifier) async -> String {
                guard let item = AVMetadataItem.metadataItems(from: items, filteredByIdentifier: id).first,
                      let v = try? await item.load(.stringValue) else { return "" }
                return v.trimmingCharacters(in: .whitespacesAndNewlines)
            }
            let title = await text(.commonIdentifierTitle)
            if !title.isEmpty { m.title = title }
            m.artist = await text(.commonIdentifierArtist)
            m.album = await text(.commonIdentifierAlbumName)
        }
        if let d = try? await asset.load(.duration), d.isNumeric {
            m.durationMs = Int64((d.seconds * 1000).rounded())
        }
        return m
    }

    // MARK: edits

    func deleteTracks(_ ids: [String]) {
        for id in ids {
            if let path = db.deleteTrack(id) { try? FileManager.default.removeItem(at: dir.appendingPathComponent(path)) }
        }
        reload()
        onLocalChange()
    }

    @discardableResult
    func createPlaylist(_ name: String) -> Playlist {
        let p = db.createPlaylist(name.trimmingCharacters(in: .whitespaces))
        reload()
        onLocalChange()
        return p
    }

    private func edit(_ id: String, _ f: (Playlist) -> Playlist?) {
        var changed = false
        db.editPlaylist(id) { p in
            let n = f(p)
            changed = n != nil
            return n
        }
        if changed {
            reload()
            onLocalChange()
        }
    }

    func renamePlaylist(_ id: String, _ name: String) {
        edit(id) { p in
            var q = p
            q.name = name.trimmingCharacters(in: .whitespaces)
            return q
        }
    }

    func deletePlaylist(_ id: String) {
        db.deletePlaylist(id)
        setFilter(SongFilter.playlistKey(id), SongFilter())
        reload()
        onLocalChange()
    }

    /// Adds the songs not in the playlist yet, in order. Returns how many were added.
    @discardableResult
    func addToPlaylist(_ id: String, _ trackIds: [String]) -> Int {
        var added = 0
        edit(id) { p in
            var seen = Set(p.trackIds)
            let new = trackIds.filter { seen.insert($0).inserted }
            added = new.count
            guard !new.isEmpty else { return nil }
            var q = p
            q.trackIds += new
            return q
        }
        return added
    }

    /// Removes the entries at these positions in the playlist.
    func removeFromPlaylist(_ id: String, positions: Set<Int>) {
        edit(id) { p in
            guard positions.contains(where: { p.trackIds.indices.contains($0) }) else { return nil }
            var q = p
            q.trackIds = p.trackIds.enumerated().filter { !positions.contains($0.offset) }.map(\.element)
            return q
        }
    }

    /// Moves the song at position `from` to position `to`, the songs between shifting by one.
    func movePlaylistItem(_ id: String, from: Int, to: Int) {
        edit(id) { p in
            guard let m = PlaylistSort.moved(p.trackIds, from: from, to: min(to, p.trackIds.count - 1)), m != p.trackIds else { return nil }
            var q = p
            q.trackIds = m
            return q
        }
    }

    /// Rewrites the playlist's order, so it plays and syncs that way.
    func sortPlaylist(_ id: String, by: SortBy) {
        let all = Dictionary(db.tracks().map { ($0.track.id, $0.track) }, uniquingKeysWith: { a, _ in a })
        edit(id) { p in
            let sorted = PlaylistSort.sort(p.trackIds, tracks: all, by: by)
            guard sorted != p.trackIds else { return nil }
            var q = p
            q.trackIds = sorted
            return q
        }
    }

    // MARK: SyncStore

    var deviceId: String { db.deviceId }
    func meta(_ key: String) -> String? { db.meta(key) }
    func setMeta(_ key: String, _ value: String?) { db.setMeta(key, value) }
    func localChanges(since: Int64) -> (Int64, ChangeSet) { db.localChanges(since: since) }

    func applyRemote(_ changes: ChangeSet) -> Int {
        let applied = db.applyRemote(changes)
        for p in applied.removedPaths { try? FileManager.default.removeItem(at: dir.appendingPathComponent(p)) }
        if applied.count > 0 { reload() }
        return applied.count
    }

    func tracksMissingFile() -> [Track] { db.missingTracks() }

    func fileFor(_ trackId: String) -> URL? {
        guard let row = db.track(trackId), isPresent(row) else { return nil }
        return url(for: row)
    }

    func partFileFor(_ track: Track) -> URL { partDir.appendingPathComponent("\(track.id).part") }

    func completeDownload(_ track: Track, part: URL) -> Bool {
        guard let h = try? Files.hash(part), h.0 == track.id else {
            try? FileManager.default.removeItem(at: part)
            return false
        }
        let dest = Files.unique(in: dir, name: track.fileName)
        do {
            try FileManager.default.moveItem(at: part, to: dest)
        } catch {
            return false
        }
        db.setTrackPath(track.id, relative(dest))
        reload()
        return true
    }
}
