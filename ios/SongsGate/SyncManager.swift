import Foundation
import SongsGateCore
import UIKit

/// Runs syncs one at a time and keeps the Sync screen's state. The iPhone syncs when the app
/// opens, a few seconds after a change here, when Sync now is tapped, and, while the app is on
/// screen, as soon as the PC has something new (a `GET /wait` long poll).
final class SyncManager: ObservableObject {
    let client: SyncClient
    let discovery = Discovery()
    private let library: Library

    @Published private(set) var paired = false
    @Published private(set) var hubName = ""
    @Published private(set) var hubAddress = ""
    @Published private(set) var running = false
    @Published private(set) var message = ""
    @Published private(set) var lastSync: Int64 = 0

    private var live: Task<Void, Never>?
    private var soon: Task<Void, Never>?
    private let lock = NSLock()
    private var busy = false

    init(library: Library) {
        self.library = library
        client = SyncClient(store: library)
        refreshUi()
        library.onLocalChange = { [weak self] in self?.changedLocally() }
    }

    private func refreshUi(_ msg: String? = nil, running: Bool? = nil) {
        let h = client.hub
        let last = client.lastSync
        onMain {
            self.paired = h != nil
            self.hubName = h?.name ?? ""
            self.hubAddress = h.map { "\($0.host):\($0.port)" } ?? ""
            if let running { self.running = running }
            if let msg { self.message = msg }
            self.lastSync = last
        }
    }

    var deviceName: String {
        get { library.meta("device_name") ?? UIDevice.current.name }
        set {
            let t = newValue.trimmingCharacters(in: .whitespaces)
            library.setMeta("device_name", t.isEmpty ? nil : t)
            objectWillChange.send()
        }
    }

    /// Splits "192.168.1.5" or "192.168.1.5:52811" into host and port.
    static func parseAddress(_ text: String) -> (String, Int) {
        let t = text.trimmingCharacters(in: .whitespaces)
        if t.hasPrefix("["), let end = t.firstIndex(of: "]") {
            let host = String(t[t.index(after: t.startIndex)..<end])
            let rest = t[t.index(after: end)...]
            return (host, rest.hasPrefix(":") ? Int(rest.dropFirst()) ?? SyncClient.defaultPort : SyncClient.defaultPort)
        }
        let parts = t.split(separator: ":")
        if parts.count == 2, let port = Int(parts[1]) { return (String(parts[0]), port) }
        return (t, SyncClient.defaultPort)
    }

    func pair(host: String, port: Int, code: String) async -> Bool {
        refreshUi("Pairing…", running: true)
        do {
            try await client.pair(host: host, port: port, code: code, deviceName: deviceName)
            refreshUi("Paired. Syncing…", running: false)
            startLive()
            syncNow()
            return true
        } catch {
            refreshUi(Self.describe(error), running: false)
            return false
        }
    }

    func unpair() {
        stopLive()
        client.unpair()
        refreshUi("Unpaired")
    }

    /// The app came on screen: sync, and listen for changes on the PC.
    func appeared() {
        guard client.hub != nil else { return }
        syncNow(quiet: true)
        startLive()
    }

    func startLive() {
        guard live == nil, client.hub != nil else { return }
        live = Task { [weak self] in
            var token: String?
            var failures = 0
            while !Task.isCancelled {
                guard let self, self.client.hub != nil else { return }
                do {
                    guard let next = try await self.client.waitForChange(after: token) else { return } // a PC without /wait
                    failures = 0
                    if let token, next != token { await self.runOnce(quiet: true) }
                    token = next
                } catch {
                    // The PC is closed or out of reach: try again, more slowly each time.
                    failures += 1
                    try? await Task.sleep(nanoseconds: UInt64(min(60, 5 * failures)) * 1_000_000_000)
                }
            }
        }
    }

    func stopLive() {
        live?.cancel()
        live = nil
    }

    /// The user changed the library here: sync a few seconds later, so a burst of edits goes in one run.
    private func changedLocally() {
        guard client.hub != nil else { return }
        onMain {
            self.soon?.cancel()
            self.soon = Task { [weak self] in
                try? await Task.sleep(nanoseconds: 3_000_000_000)
                if Task.isCancelled { return }
                self?.syncNow(quiet: true)
            }
        }
    }

    /// Starts a sync in the background unless one is running.
    func syncNow(quiet: Bool = false) {
        guard client.hub != nil else { return }
        Task { await runOnce(quiet: quiet) }
    }

    /// One sync run. If the PC moved to a new address, finds it again over Bonjour.
    @discardableResult
    func runOnce(quiet: Bool = false) async -> Bool {
        guard client.hub != nil else { return false }
        let start = lock.withLock { () -> Bool in
            if busy { return false }
            busy = true
            return true
        }
        guard start else { return false }
        defer { lock.withLock { busy = false } }

        // Lets a sync started just before the app leaves the screen finish.
        let bg = await MainActor.run { UIApplication.shared.beginBackgroundTask(withName: "sync", expirationHandler: nil) }
        defer { Task { @MainActor in UIApplication.shared.endBackgroundTask(bg) } }

        refreshUi(quiet ? nil : "Connecting…", running: true)
        let progress: @Sendable (String) -> Void = { [weak self] m in self?.refreshUi(m, running: true) }
        do {
            let result: SyncResult
            do {
                result = try await client.sync(progress: progress)
            } catch let e as SyncError {
                throw e
            } catch {
                guard let hub = client.hub else { throw error }
                refreshUi("Looking for \(hub.name) on the network…", running: true)
                guard let found = await discovery.find(id: hub.id, timeout: 8) else {
                    throw SyncError("Can't reach \(hub.name). Is Songs;Gate open on the PC, on the same Wi-Fi?")
                }
                client.updateAddress(host: found.host, port: found.port)
                result = try await client.sync(progress: progress)
            }
            var parts: [String] = []
            if result.downloaded > 0 { parts.append("\(result.downloaded) songs received") }
            if result.uploaded > 0 { parts.append("\(result.uploaded) sent") }
            if result.pulled + result.pushed > 0 && parts.isEmpty { parts.append("library updated") }
            if result.failed > 0 { parts.append("\(result.failed) couldn't be copied, will retry") }
            let text = parts.isEmpty ? "Everything is in sync" : parts.joined(separator: ", ")
            refreshUi(text.prefix(1).uppercased() + text.dropFirst(), running: false)
            return true
        } catch {
            refreshUi(Self.describe(error), running: false)
            return false
        }
    }

    static func describe(_ error: Error) -> String {
        if let e = error as? SyncError { return e.message }
        if let e = error as? URLError {
            switch e.code {
            case .timedOut, .cannotConnectToHost, .cannotFindHost, .networkConnectionLost, .notConnectedToInternet:
                return "Can't reach the PC. Is Songs;Gate open on it, on the same Wi-Fi? Check that the iPhone may use the local network (Settings → Privacy & Security → Local Network)."
            default: break
            }
        }
        return error.localizedDescription
    }
}
