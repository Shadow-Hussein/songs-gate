import Foundation
import Network

/// A Songs;Gate PC found on the Wi-Fi.
struct FoundHub: Identifiable, Equatable {
    let id: String
    let name: String
    let host: String
    let port: Int
}

/// Finds PCs that advertise `_songsgate._tcp` over mDNS (Bonjour).
final class Discovery: ObservableObject {
    @Published private(set) var hubs: [FoundHub] = []
    private var browser: NWBrowser?
    private var resolving: [NWEndpoint: NWConnection] = [:]
    private let queue = DispatchQueue(label: "songsgate.discovery")

    func start() {
        guard browser == nil else { return }
        let b = NWBrowser(for: .bonjourWithTXTRecord(type: "_songsgate._tcp", domain: nil), using: .tcp)
        b.browseResultsChangedHandler = { [weak self] results, _ in
            for r in results { self?.resolve(r) }
        }
        b.start(queue: queue)
        browser = b
    }

    func stop() {
        browser?.cancel()
        browser = nil
        queue.async {
            self.resolving.values.forEach { $0.cancel() }
            self.resolving = [:]
        }
    }

    /// Waits up to `timeout` seconds for the PC with this id.
    func find(id: String, timeout: Double) async -> FoundHub? {
        onMain { self.start() }
        let deadline = Date().addingTimeInterval(timeout)
        while Date() < deadline {
            let hit = await MainActor.run { self.hubs.first { $0.id == id } }
            if let hit { return hit }
            try? await Task.sleep(nanoseconds: 300_000_000)
        }
        return nil
    }

    /// Connects briefly to learn the PC's IPv4 address and port. Runs on `queue`.
    private func resolve(_ r: NWBrowser.Result) {
        guard case .bonjour(let txt) = r.metadata, let id = txt["id"], resolving[r.endpoint] == nil else { return }
        var serviceName = "PC"
        if case .service(let name, _, _, _) = r.endpoint { serviceName = name }
        let name = txt["name"] ?? serviceName
        let params = NWParameters.tcp
        if let ip = params.defaultProtocolStack.internetProtocol as? NWProtocolIP.Options { ip.version = .v4 }
        let c = NWConnection(to: r.endpoint, using: params)
        resolving[r.endpoint] = c
        c.stateUpdateHandler = { [weak self, weak c] state in
            guard let self, let c else { return }
            switch state {
            case .ready:
                if case .some(.hostPort(let host, let port)) = c.currentPath?.remoteEndpoint {
                    let found = FoundHub(id: id, name: name, host: Self.text(host), port: Int(port.rawValue))
                    onMain {
                        self.hubs.removeAll { $0.id == found.id }
                        self.hubs.append(found)
                    }
                }
                c.cancel()
            case .failed, .cancelled:
                self.resolving[r.endpoint] = nil
            default:
                break
            }
        }
        c.start(queue: queue)
    }

    private static func text(_ host: NWEndpoint.Host) -> String {
        let s: String
        switch host {
        case .ipv4(let a): s = a.debugDescription
        case .ipv6(let a): s = a.debugDescription
        case .name(let n, _): s = n
        @unknown default: s = "\(host)"
        }
        // Drops an interface suffix such as "%en0".
        return s.split(separator: "%").first.map(String.init) ?? s
    }
}
