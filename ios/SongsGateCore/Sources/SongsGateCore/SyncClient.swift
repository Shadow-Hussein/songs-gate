import Foundation

public struct SyncError: LocalizedError, Sendable {
    public let message: String
    public init(_ message: String) { self.message = message }
    public var errorDescription: String? { message }
}

/// What the sync client needs from the iPhone's library.
public protocol SyncStore: AnyObject, Sendable {
    var deviceId: String { get }
    func meta(_ key: String) -> String?
    func setMeta(_ key: String, _ value: String?)
    /// Local changes with seq above `since`, and the highest seq included.
    func localChanges(since: Int64) -> (Int64, ChangeSet)
    /// Merges hub records; deletes files of tracks that became tombstones. Returns records applied.
    func applyRemote(_ changes: ChangeSet) -> Int
    /// Live tracks whose file is not on this device.
    func tracksMissingFile() -> [Track]
    /// The file for a track, if it is here.
    func fileFor(_ trackId: String) -> URL?
    /// Where to download a track's bytes before they are checked.
    func partFileFor(_ track: Track) -> URL
    /// Checks the hash of a finished download and moves it into the library.
    func completeDownload(_ track: Track, part: URL) -> Bool
}

/// The hub this device is paired with, as saved in the meta table.
public struct HubInfo: Equatable, Sendable {
    public var id: String
    public var name: String
    public var host: String
    public var port: Int
    public var token: String
}

public struct SyncResult: Sendable {
    public var pulled = 0, pushed = 0, downloaded = 0, uploaded = 0, failed = 0
}

/// Talks to the Windows hub (docs/sync-protocol.md).
public final class SyncClient: @unchecked Sendable {
    public static let defaultPort = 52801
    private let store: SyncStore
    private let session: URLSession

    public init(store: SyncStore) {
        self.store = store
        let cfg = URLSessionConfiguration.ephemeral
        cfg.timeoutIntervalForRequest = 60
        cfg.timeoutIntervalForResource = 60 * 60
        cfg.waitsForConnectivity = false
        session = URLSession(configuration: cfg)
    }

    public private(set) var hub: HubInfo? {
        get {
            guard let token = store.meta(K.token), let id = store.meta(K.id), let host = store.meta(K.host) else { return nil }
            return HubInfo(
                id: id, name: store.meta(K.name) ?? "PC", host: host,
                port: store.meta(K.port).flatMap { Int($0) } ?? Self.defaultPort, token: token
            )
        }
        set {
            store.setMeta(K.id, newValue?.id)
            store.setMeta(K.name, newValue?.name)
            store.setMeta(K.host, newValue?.host)
            store.setMeta(K.port, newValue.map { String($0.port) })
            store.setMeta(K.token, newValue?.token)
        }
    }

    public var lastSync: Int64 { store.meta(K.last).flatMap { Int64($0) } ?? 0 }

    public static func base(_ host: String, _ port: Int) -> String {
        let h = host.contains(":") && !host.hasPrefix("[") ? "[\(host)]" : host
        return "http://\(h):\(port)"
    }

    private func request(_ url: String, token: String?, method: String = "GET", timeout: TimeInterval = 20) throws -> URLRequest {
        guard let u = URL(string: url) else { throw SyncError("That address isn't valid") }
        var r = URLRequest(url: u, timeoutInterval: timeout)
        r.httpMethod = method
        if let token { r.setValue("Bearer \(token)", forHTTPHeaderField: "Authorization") }
        return r
    }

    /// Fails with a readable message unless the answer is a success.
    private func check(_ data: Data, _ response: URLResponse) throws {
        let code = (response as? HTTPURLResponse)?.statusCode ?? 0
        guard !(200..<300).contains(code) else { return }
        let msg = ((try? JSONSerialization.jsonObject(with: data)) as? [String: Any])?["error"] as? String
        if code == 401 { throw SyncError("The PC doesn't recognize this iPhone any more. Pair again.") }
        if let msg, !msg.isEmpty { throw SyncError(msg) }
        throw SyncError("The PC answered with error \(code)")
    }

    private func send(_ r: URLRequest) async throws -> Data {
        let (data, response) = try await session.data(for: r)
        try check(data, response)
        return data
    }

    private func getJson<T: Decodable>(_ url: String, token: String?, as type: T.Type) async throws -> T {
        try JSONDecoder().decode(T.self, from: try await send(try request(url, token: token)))
    }

    private func postJson<T: Decodable>(_ url: String, body: Data, token: String?, as type: T.Type) async throws -> T {
        var r = try request(url, token: token, method: "POST", timeout: 60)
        r.setValue("application/json; charset=utf-8", forHTTPHeaderField: "Content-Type")
        r.httpBody = body
        return try JSONDecoder().decode(T.self, from: try await send(r))
    }

    private struct Info: Decodable {
        let app: String?
        let hub_id: String
        let hub_name: String?
    }

    /// `GET /info`: the hub's id and name, or an error if nothing answers.
    public func info(host: String, port: Int) async throws -> (id: String, name: String) {
        let o = try await getJson("\(Self.base(host, port))/info", token: nil, as: Info.self)
        guard o.app == "songs-gate" else { throw SyncError("That address isn't a Songs;Gate PC") }
        return (o.hub_id, o.hub_name ?? "PC")
    }

    private struct PairAnswer: Decodable {
        let token: String
        let hub_id: String
        let hub_name: String?
    }

    @discardableResult
    public func pair(host: String, port: Int, code: String, deviceName: String) async throws -> HubInfo {
        let body = try JSONSerialization.data(withJSONObject: [
            "code": code.filter(\.isNumber),
            "device_id": store.deviceId,
            "device_name": deviceName,
        ])
        let o: PairAnswer
        do {
            o = try await postJson("\(Self.base(host, port))/pair", body: body, token: nil, as: PairAnswer.self)
        } catch let e as SyncError {
            throw SyncError(e.message == "bad code" ? "Wrong code. Check the code shown on the PC." : e.message)
        }
        let info = HubInfo(id: o.hub_id, name: o.hub_name ?? "PC", host: host, port: port, token: o.token)
        hub = info
        store.setMeta(K.pulled, "0")
        store.setMeta(K.pushed, "0")
        return info
    }

    public func unpair() {
        hub = nil
        store.setMeta(K.pulled, nil)
        store.setMeta(K.pushed, nil)
    }

    /// Remembers a new address for the paired hub (found again by discovery).
    public func updateAddress(host: String, port: Int) {
        guard var h = hub else { return }
        h.host = host
        h.port = port
        hub = h
    }

    private struct WaitAnswer: Decodable { let token: String }

    /// `GET /wait`: the hub's token once it differs from `after` (the PC changed something or
    /// asked for a sync), or after about 25 seconds. Nil when the PC is too old to offer it.
    public func waitForChange(after: String?) async throws -> String? {
        guard let h = hub else { throw SyncError("Not paired with a PC yet") }
        var url = "\(Self.base(h.host, h.port))/wait"
        if let after, let q = after.addingPercentEncoding(withAllowedCharacters: .alphanumerics) { url += "?after=\(q)" }
        let (data, response) = try await session.data(for: try request(url, token: h.token, timeout: 45))
        if (response as? HTTPURLResponse)?.statusCode == 404 { return nil }
        try check(data, response)
        return try JSONDecoder().decode(WaitAnswer.self, from: data).token
    }

    private struct Changes: Decodable {
        let cursor: Int64
        let tracks: [Track]?
        let playlists: [Playlist]?
    }

    private struct Applied: Decodable { let applied: Int? }
    private struct Missing: Decodable { let track_ids: [String]? }

    /// One full sync run. `progress` receives short status lines.
    public func sync(progress: @escaping @Sendable (String) -> Void = { _ in }) async throws -> SyncResult {
        guard let h = hub else { throw SyncError("Not paired with a PC yet") }
        let url = Self.base(h.host, h.port)
        let (hubId, _) = try await info(host: h.host, port: h.port)
        guard hubId == h.id else { throw SyncError("A different PC answered at \(h.host). Pair again.") }
        var result = SyncResult()

        progress("Getting changes from \(h.name)…")
        let pulledCursor = store.meta(K.pulled).flatMap { Int64($0) } ?? 0
        let remote = try await getJson("\(url)/changes?since=\(pulledCursor)", token: h.token, as: Changes.self)
        result.pulled = store.applyRemote(ChangeSet(tracks: remote.tracks ?? [], playlists: remote.playlists ?? []))

        let pushedCursor = store.meta(K.pushed).flatMap { Int64($0) } ?? 0
        let (maxSeq, mine) = store.localChanges(since: pushedCursor)
        if !mine.isEmpty {
            progress("Sending changes…")
            let body = try JSONEncoder().encode(mine)
            result.pushed = try await postJson("\(url)/changes", body: body, token: h.token, as: Applied.self).applied ?? 0
        }
        store.setMeta(K.pushed, String(maxSeq))

        let missing = try await getJson("\(url)/missing", token: h.token, as: Missing.self).track_ids ?? []
        let toUpload = missing.compactMap { id in store.fileFor(id).map { (id, $0) } }
        for (i, (id, file)) in toUpload.enumerated() {
            progress("Sending songs to the PC (\(i + 1)/\(toUpload.count))…")
            do {
                var r = try request("\(url)/files/\(id)", token: h.token, method: "PUT", timeout: 120)
                r.setValue("application/octet-stream", forHTTPHeaderField: "Content-Type")
                let (data, response) = try await session.upload(for: r, fromFile: file)
                try check(data, response)
                result.uploaded += 1
            } catch {
                result.failed += 1
            }
        }

        let toDownload = store.tracksMissingFile()
        for (i, track) in toDownload.enumerated() {
            progress("Getting songs from the PC (\(i + 1)/\(toDownload.count))…")
            do {
                if try await download(url, token: h.token, track: track) {
                    result.downloaded += 1
                } else {
                    result.failed += 1
                }
            } catch {
                result.failed += 1
            }
        }

        store.setMeta(K.pulled, String(remote.cursor))
        store.setMeta(K.last, String(nowMs()))
        return result
    }

    /// Downloads one track, resuming a partial download with a Range request.
    private func download(_ url: String, token: String, track: Track) async throws -> Bool {
        let part = store.partFileFor(track)
        let fm = FileManager.default
        let have = ((try? fm.attributesOfItem(atPath: part.path))?[.size] as? NSNumber)?.int64Value ?? 0
        var r = try request("\(url)/files/\(track.id)", token: token, timeout: 120)
        if have > 0 { r.setValue("bytes=\(have)-", forHTTPHeaderField: "Range") }
        let (tmp, response) = try await session.download(for: r)
        defer { try? fm.removeItem(at: tmp) }
        switch (response as? HTTPURLResponse)?.statusCode ?? 0 {
        case 404:
            return false // the hub doesn't have the file either (yet)
        case 416:
            break // the part is already complete
        case 206 where have > 0:
            let out = try FileHandle(forWritingTo: part)
            defer { try? out.close() }
            try out.seekToEnd()
            let input = try FileHandle(forReadingFrom: tmp)
            defer { try? input.close() }
            while let chunk = try input.read(upToCount: 1 << 20), !chunk.isEmpty {
                try out.write(contentsOf: chunk)
            }
        case 200, 206:
            try? fm.removeItem(at: part)
            try fm.moveItem(at: tmp, to: part)
        case let code:
            throw SyncError("Download failed with error \(code)")
        }
        return store.completeDownload(track, part: part)
    }

    private enum K {
        static let id = "hub_id"
        static let name = "hub_name"
        static let host = "hub_host"
        static let port = "hub_port"
        static let token = "hub_token"
        static let pulled = "hub_pulled"
        static let pushed = "hub_pushed"
        static let last = "hub_last_sync"
    }
}
