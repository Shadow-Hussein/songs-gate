import Foundation

/// Narrowing a song list by artist, album, file type or missing file, and the library's own order.
/// Each list keeps its filter on this device only; nothing here syncs. The other apps do the same
/// in `songsgate-core/src/filter.rs` and Android `SongFilter.kt`; all run `docs/test-vectors/filter.json`.
public enum Facet: String, CaseIterable, Sendable {
    case artist, album, type

    public func of(_ t: Track) -> String {
        switch self {
        case .artist: return t.artist
        case .album: return t.album
        case .type: return fileType(t.fileName)
        }
    }

    public var title: String {
        switch self {
        case .artist: return "Artists"
        case .album: return "Albums"
        case .type: return "File types"
        }
    }
}

/// The extension in lowercase, or empty.
public func fileType(_ fileName: String) -> String {
    guard let dot = fileName.lastIndex(of: ".") else { return "" }
    let ext = fileName[fileName.index(after: dot)...]
    if ext.isEmpty || ext.contains(where: { $0 == "/" || $0 == "\\" || $0 == " " }) { return "" }
    return ext.lowercased()
}

/// One value a facet can be ticked to, with the songs in the list that have it.
public struct FacetCount: Equatable, Sendable {
    public let value: String
    public let count: Int
    public let checked: Bool

    public init(value: String, count: Int, checked: Bool) {
        self.value = value
        self.count = count
        self.checked = checked
    }
}

public struct SongFilter: Equatable, Sendable {
    public var artists: Set<String> = []
    public var albums: Set<String> = []
    public var types: Set<String> = []
    /// Only songs whose file isn't on this device.
    public var missing = false
    /// The library's order, a `SortBy` key; empty means by title. Playlists keep their own order.
    public var sort = ""

    public init(artists: Set<String> = [], albums: Set<String> = [], types: Set<String> = [], missing: Bool = false, sort: String = "") {
        self.artists = artists
        self.albums = albums
        self.types = types
        self.missing = missing
        self.sort = sort
    }

    /// Whether any song can be hidden. The sort alone hides nothing.
    public var isActive: Bool { !artists.isEmpty || !albums.isEmpty || !types.isEmpty || missing }

    /// Drops everything that hides songs and keeps the sort.
    public func cleared() -> SongFilter { SongFilter(sort: sort) }

    public func values(_ f: Facet) -> Set<String> {
        switch f {
        case .artist: return artists
        case .album: return albums
        case .type: return types
        }
    }

    public func toggled(_ f: Facet, _ value: String) -> SongFilter {
        var s = values(f)
        if s.contains(value) { s.remove(value) } else { s.insert(value) }
        var c = self
        switch f {
        case .artist: c.artists = s
        case .album: c.albums = s
        case .type: c.types = s
        }
        return c
    }

    /// `present`: the song's file is on this device.
    public func matches(_ t: Track, present: Bool) -> Bool {
        Facet.allCases.allSatisfy { f in values(f).isEmpty || values(f).contains(f.of(t)) } && (!missing || !present)
    }

    /// The values of `f` in the list, counted without any filter, plus ticked values no song has,
    /// so they can still be unticked.
    public func facet(_ f: Facet, _ tracks: [Track]) -> [FacetCount] {
        var counts: [String: Int] = [:]
        for t in tracks { counts[f.of(t), default: 0] += 1 }
        let ticked = values(f)
        for v in ticked where counts[v] == nil { counts[v] = 0 }
        return counts.map { FacetCount(value: $0.key, count: $0.value, checked: ticked.contains($0.key)) }
            .sorted { SongFilter.order($0.value, $1.value) < 0 }
    }

    /// The library's order. Reverse only makes sense for a playlist, so it reads as title.
    public var sortBy: SortBy {
        if let s = SortBy.parse(sort), s != .reverse { return s }
        return .title
    }

    public func toJson() -> String {
        var o: [String: Any] = [:]
        if !artists.isEmpty { o["artists"] = artists.sorted() }
        if !albums.isEmpty { o["albums"] = albums.sorted() }
        if !types.isEmpty { o["types"] = types.sorted() }
        if missing { o["missing"] = true }
        if !sort.isEmpty { o["sort"] = sort }
        let data = (try? JSONSerialization.data(withJSONObject: o, options: [.sortedKeys])) ?? Data("{}".utf8)
        return String(decoding: data, as: UTF8.self)
    }

    /// A stored filter; anything unreadable is no filter, so songs never stay hidden by mistake.
    public static func fromJson(_ s: String?) -> SongFilter {
        guard let s, !s.isEmpty,
              let o = (try? JSONSerialization.jsonObject(with: Data(s.utf8))) as? [String: Any]
        else { return SongFilter() }
        func strings(_ k: String) -> Set<String> { Set((o[k] as? [String]) ?? []) }
        return SongFilter(
            artists: strings("artists"),
            albums: strings("albums"),
            types: strings("types"),
            missing: (o["missing"] as? Bool) ?? false,
            sort: (o["sort"] as? String) ?? ""
        )
    }

    public static let libraryKey = "filter:library"
    public static func playlistKey(_ id: String) -> String { "filter:playlist:\(id)" }

    /// Ignoring case, then exactly, so values differing only in case keep a fixed order; empty last.
    static func order(_ a: String, _ b: String) -> Int {
        if a.isEmpty && b.isEmpty { return 0 }
        if a.isEmpty { return 1 }
        if b.isEmpty { return -1 }
        let c = compareUTF16(a.lowercased(), b.lowercased())
        return c != 0 ? c : compareUTF16(a, b)
    }
}
