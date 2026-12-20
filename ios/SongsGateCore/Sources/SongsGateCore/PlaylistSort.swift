import Foundation

/// Sorting a playlist's songs, as `songsgate-core/src/sort.rs` and Android `PlaylistSort.kt` do;
/// all three run `docs/test-vectors/sort.json`.
public enum SortBy: String, CaseIterable, Identifiable, Sendable {
    case title, artist, album
    case added
    case duration
    case reverse

    public var id: String { rawValue }

    public var label: String {
        switch self {
        case .title: return "Title"
        case .artist: return "Artist"
        case .album: return "Album"
        case .added: return "Date added (newest first)"
        case .duration: return "Length (shortest first)"
        case .reverse: return "Reverse order"
        }
    }

    public static func parse(_ key: String) -> SortBy? { SortBy(rawValue: key) }
}

public enum PlaylistSort {
    /// The list with the entry at `from` taken out and put back at `to`, the ones between shifting
    /// by one (dragging a song in a playlist); nil if either is outside the list.
    public static func moved<T>(_ list: [T], from: Int, to: Int) -> [T]? {
        guard list.indices.contains(from), list.indices.contains(to) else { return nil }
        var l = list
        l.insert(l.remove(at: from), at: to)
        return l
    }

    /// Ignores case; empty text goes after everything else.
    static func text(_ a: String, _ b: String) -> Int {
        if a.isEmpty && b.isEmpty { return 0 }
        if a.isEmpty { return 1 }
        if b.isEmpty { return -1 }
        return compareUTF16(a.lowercased(), b.lowercased())
    }

    static func compare(_ a: Track, _ b: Track, by: SortBy) -> Int {
        func chain(_ parts: [() -> Int]) -> Int {
            for p in parts {
                let c = p()
                if c != 0 { return c }
            }
            return 0
        }
        let title = { text(a.title, b.title) }
        switch by {
        case .title: return chain([title, { text(a.artist, b.artist) }])
        case .artist: return chain([{ text(a.artist, b.artist) }, { text(a.album, b.album) }, title])
        case .album: return chain([{ text(a.album, b.album) }, title])
        case .added: return chain([{ b.addedAt < a.addedAt ? -1 : (b.addedAt > a.addedAt ? 1 : 0) }, title])
        case .duration: return chain([{ a.durationMs < b.durationMs ? -1 : (a.durationMs > b.durationMs ? 1 : 0) }, title])
        case .reverse: return 0
        }
    }

    /// Sorts tracks, ties keeping their old order.
    public static func sorted(_ tracks: [Track], by: SortBy) -> [Track] {
        if by == .reverse { return tracks.reversed() }
        return tracks.enumerated().sorted { x, y in
            let c = compare(x.element, y.element, by: by)
            return c != 0 ? c < 0 : x.offset < y.offset
        }.map(\.element)
    }

    /// The playlist's ids in the new order. Ids without a known track stay at the end.
    public static func sort(_ ids: [String], tracks: [String: Track], by: SortBy) -> [String] {
        let known = ids.filter { tracks[$0] != nil }
        let unknown = ids.filter { tracks[$0] == nil }
        return sorted(known.map { tracks[$0]! }, by: by).map(\.id) + unknown
    }
}
