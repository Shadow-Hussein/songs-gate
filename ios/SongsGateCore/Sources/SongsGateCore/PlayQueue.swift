import Foundation

/// Shuffle orders that work like the Windows app's queue (`songsgate-app/src/queue.rs`) and
/// Android's `ShuffleOrders.kt`.
public enum ShuffleOrders {
    /// Indices `0..<count` with `first` first and the rest in random order, so a shuffled queue
    /// plays every song once starting from the current one.
    public static func currentFirst<G: RandomNumberGenerator>(count: Int, first: Int, using rng: inout G) -> [Int] {
        guard count > 0 else { return [] }
        let start = min(max(first, 0), count - 1)
        return [start] + (0..<count).filter { $0 != start }.shuffled(using: &rng)
    }

    public static func currentFirst(count: Int, first: Int) -> [Int] {
        var rng = SystemRandomNumberGenerator()
        return currentFirst(count: count, first: first, using: &rng)
    }

    /// The order after `count` songs were put into the list at index `at`: right after the
    /// `current` song when `next`, else last. The rest keep their order.
    public static func inserted(_ order: [Int], current: Int, at: Int, count: Int, next: Bool) -> [Int] {
        var moved = order.map { $0 >= at ? $0 + count : $0 }
        let added = Array(at..<(at + count))
        var pos = moved.count
        if next {
            let cur = current >= at ? current + count : current
            pos = (moved.firstIndex(of: cur) ?? -1) + 1
        }
        moved.insert(contentsOf: added, at: min(max(pos, 0), moved.count))
        return moved
    }
}

public enum RepeatMode: String, CaseIterable, Sendable {
    case off, all, one

    public var next: RepeatMode {
        switch self {
        case .off: return .all
        case .all: return .one
        case .one: return .off
        }
    }
}

/// What plays and in which order: the list as it was started (`items`), the order it plays in
/// (`order`, shuffled or not) and the place in that order. No player here, so it can be tested.
public struct PlayQueue: Equatable, Sendable {
    public private(set) var items: [String] = []
    public private(set) var order: [Int] = []
    public private(set) var position = 0
    public var shuffle = false

    public init() {}

    public var isEmpty: Bool { items.isEmpty }

    /// The id of the song playing now.
    public var current: String? {
        order.indices.contains(position) ? items[order[position]] : nil
    }

    /// The songs after the current one, in the order they will play.
    public var upNext: [String] { position + 1 < order.count ? order[(position + 1)...].map { items[$0] } : [] }

    /// Starts `ids` at `index`. With shuffle, that song plays first and the rest in random order.
    public mutating func start(_ ids: [String], at index: Int) {
        items = ids
        if shuffle {
            order = ShuffleOrders.currentFirst(count: ids.count, first: index)
            position = 0
        } else {
            order = Array(ids.indices)
            position = min(max(index, 0), max(ids.count - 1, 0))
        }
    }

    public mutating func setShuffle(_ on: Bool) {
        shuffle = on
        guard let cur = order.indices.contains(position) ? order[position] : nil else { return }
        if on {
            order = ShuffleOrders.currentFirst(count: items.count, first: cur)
            position = 0
        } else {
            order = Array(items.indices)
            position = cur
        }
    }

    /// Moves on, after the last song back to the first (in a new order when shuffled).
    /// `wrap` false stops at the end instead: returns false then.
    @discardableResult
    public mutating func advance(wrap: Bool = true) -> Bool {
        guard !order.isEmpty else { return false }
        if position + 1 < order.count {
            position += 1
            return true
        }
        guard wrap else { return false }
        if shuffle { order = Array(items.indices).shuffled() }
        position = 0
        return true
    }

    /// Goes back one song; at the first song it stays there.
    public mutating func back() {
        if position > 0 { position -= 1 }
    }

    /// Jumps to the `offset`-th song of `upNext`.
    public mutating func jump(upNext offset: Int) {
        let p = position + 1 + offset
        if order.indices.contains(p) { position = p }
    }

    /// Takes the `offset`-th song of `upNext` out of the queue.
    public mutating func remove(upNext offset: Int) {
        let p = position + 1 + offset
        guard order.indices.contains(p) else { return }
        let idx = order.remove(at: p)
        items.remove(at: idx)
        order = order.map { $0 > idx ? $0 - 1 : $0 }
    }

    /// Puts `ids` right after the current song (`next`) or after everything queued.
    public mutating func enqueue(_ ids: [String], next: Bool) {
        guard !ids.isEmpty else { return }
        guard let cur = order.indices.contains(position) ? order[position] : nil else {
            start(ids, at: 0)
            return
        }
        let at = next ? cur + 1 : items.count
        items.insert(contentsOf: ids, at: at)
        order = ShuffleOrders.inserted(order, current: cur, at: at, count: ids.count, next: next)
        if position < order.count, order[position] != (cur >= at ? cur + ids.count : cur) {
            position = order.firstIndex(of: cur >= at ? cur + ids.count : cur) ?? position
        }
    }

    /// Empties what comes after the current song; songs already played stay for Previous.
    public mutating func clearUpNext() {
        guard order.indices.contains(position) else { return }
        items = order[...position].map { items[$0] }
        order = Array(items.indices)
    }

    /// Removes everything.
    public mutating func clearAll() {
        items = []
        order = []
        position = 0
    }
}
