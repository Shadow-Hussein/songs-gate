import Foundation

/// A synced track. `id` is the lowercase hex SHA-256 of the file (see docs/sync-protocol.md).
public struct Track: Codable, Equatable, Hashable, Identifiable, Sendable {
    public var id: String
    public var fileName: String
    public var title: String
    public var artist: String
    public var album: String
    public var durationMs: Int64
    public var size: Int64
    public var addedAt: Int64
    public var updatedAt: Int64
    public var updatedBy: String
    public var deleted: Bool

    public init(
        id: String, fileName: String, title: String, artist: String = "", album: String = "",
        durationMs: Int64 = 0, size: Int64 = 0, addedAt: Int64 = 0, updatedAt: Int64 = 0,
        updatedBy: String = "", deleted: Bool = false
    ) {
        self.id = id
        self.fileName = fileName
        self.title = title
        self.artist = artist
        self.album = album
        self.durationMs = durationMs
        self.size = size
        self.addedAt = addedAt
        self.updatedAt = updatedAt
        self.updatedBy = updatedBy
        self.deleted = deleted
    }

    enum CodingKeys: String, CodingKey {
        case id, title, artist, album, size, deleted
        case fileName = "file_name"
        case durationMs = "duration_ms"
        case addedAt = "added_at"
        case updatedAt = "updated_at"
        case updatedBy = "updated_by"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        fileName = try c.decodeIfPresent(String.self, forKey: .fileName) ?? "track"
        title = try c.decodeIfPresent(String.self, forKey: .title) ?? ""
        artist = try c.decodeIfPresent(String.self, forKey: .artist) ?? ""
        album = try c.decodeIfPresent(String.self, forKey: .album) ?? ""
        durationMs = try c.decodeIfPresent(Int64.self, forKey: .durationMs) ?? 0
        size = try c.decodeIfPresent(Int64.self, forKey: .size) ?? 0
        addedAt = try c.decodeIfPresent(Int64.self, forKey: .addedAt) ?? 0
        updatedAt = try c.decode(Int64.self, forKey: .updatedAt)
        updatedBy = try c.decode(String.self, forKey: .updatedBy)
        deleted = try c.decodeIfPresent(Bool.self, forKey: .deleted) ?? false
    }
}

/// A track plus its file in the library folder (null = not downloaded yet). The path is relative
/// to the library folder, since an iPhone app's container moves when the app is updated.
public struct TrackRow: Equatable, Hashable, Identifiable, Sendable {
    public var track: Track
    public var path: String?
    public var id: String { track.id }

    public init(track: Track, path: String?) {
        self.track = track
        self.path = path
    }
}

public struct Playlist: Codable, Equatable, Hashable, Identifiable, Sendable {
    public var id: String
    public var name: String
    public var trackIds: [String]
    public var sourceUrl: String
    public var updatedAt: Int64
    public var updatedBy: String
    public var deleted: Bool

    public init(
        id: String, name: String, trackIds: [String] = [], sourceUrl: String = "",
        updatedAt: Int64 = 0, updatedBy: String = "", deleted: Bool = false
    ) {
        self.id = id
        self.name = name
        self.trackIds = trackIds
        self.sourceUrl = sourceUrl
        self.updatedAt = updatedAt
        self.updatedBy = updatedBy
        self.deleted = deleted
    }

    enum CodingKeys: String, CodingKey {
        case id, name, deleted
        case trackIds = "track_ids"
        case sourceUrl = "source_url"
        case updatedAt = "updated_at"
        case updatedBy = "updated_by"
    }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        id = try c.decode(String.self, forKey: .id)
        name = try c.decodeIfPresent(String.self, forKey: .name) ?? ""
        trackIds = try c.decodeIfPresent([String].self, forKey: .trackIds) ?? []
        sourceUrl = try c.decodeIfPresent(String.self, forKey: .sourceUrl) ?? ""
        updatedAt = try c.decode(Int64.self, forKey: .updatedAt)
        updatedBy = try c.decode(String.self, forKey: .updatedBy)
        deleted = try c.decodeIfPresent(Bool.self, forKey: .deleted) ?? false
    }
}

public struct ChangeSet: Codable, Equatable, Sendable {
    public var tracks: [Track]
    public var playlists: [Playlist]

    public init(tracks: [Track] = [], playlists: [Playlist] = []) {
        self.tracks = tracks
        self.playlists = playlists
    }

    public var isEmpty: Bool { tracks.isEmpty && playlists.isEmpty }

    public init(from decoder: Decoder) throws {
        let c = try decoder.container(keyedBy: CodingKeys.self)
        tracks = try c.decodeIfPresent([Track].self, forKey: .tracks) ?? []
        playlists = try c.decodeIfPresent([Playlist].self, forKey: .playlists) ?? []
    }
}

/// Now, as the protocol's unix milliseconds.
public func nowMs() -> Int64 { Int64((Date().timeIntervalSince1970 * 1000).rounded()) }
