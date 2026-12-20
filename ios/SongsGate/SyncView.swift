import SongsGateCore
import SwiftUI

/// Pairing with the PC, Appearance, this iPhone's name and folder, and About, in that order.
struct SyncView: View {
    @EnvironmentObject private var sync: SyncManager
    @EnvironmentObject private var discovery: Discovery
    @EnvironmentObject private var library: Library
    @AppStorage("theme") private var theme = ThemeMode.system.rawValue
    @State private var address = ""
    @State private var code = ""
    @State private var pairing = false
    @State private var confirmUnpair = false
    @State private var name = ""

    var body: some View {
        Form {
            if sync.paired { pairedSection } else { pairSection }
            Section("Appearance") {
                Picker("Theme", selection: $theme) {
                    ForEach(ThemeMode.allCases) { Text($0.label).tag($0.rawValue) }
                }
                .pickerStyle(.segmented)
            }
            Section {
                TextField("Name", text: $name)
                    .onSubmit { sync.deviceName = name }
                LabeledContent("Songs", value: "\(library.tracks.count)")
                Button("Look for new files") { Task { await library.rescan() } }
            } header: {
                Text("This iPhone")
            } footer: {
                Text("Songs are kept in the Files app under On My iPhone → Songs;Gate. Files you put there join the library. The PC sees this name.")
            }
            Section("About") {
                LabeledContent("Version", value: Bundle.main.object(forInfoDictionaryKey: "CFBundleShortVersionString") as? String ?? "")
                Link("Songs;Gate on GitHub", destination: URL(string: "https://github.com/Shadow-Hussein/songs-gate")!)
            }
        }
        .navigationTitle("Sync & settings")
        .onAppear {
            name = sync.deviceName
            if !sync.paired { discovery.start() }
        }
        .onDisappear {
            sync.deviceName = name
            discovery.stop()
        }
        .confirmationDialog("Unpair from \(sync.hubName)?", isPresented: $confirmUnpair, titleVisibility: .visible) {
            Button("Unpair", role: .destructive) { sync.unpair() }
        } message: {
            Text("Songs and playlists stay on this iPhone. Pair again to sync.")
        }
    }

    private var pairedSection: some View {
        Section {
            LabeledContent("Paired with", value: sync.hubName)
            LabeledContent("Address", value: sync.hubAddress)
            if sync.lastSync > 0 {
                LabeledContent("Last sync") {
                    Text(Date(timeIntervalSince1970: Double(sync.lastSync) / 1000), style: .relative) + Text(" ago")
                }
            }
            HStack {
                Button("Sync now") { sync.syncNow() }.disabled(sync.running)
                Spacer()
                if sync.running { ProgressView() }
            }
            Button("Unpair", role: .destructive) { confirmUnpair = true }
        } header: {
            Text("Sync with your PC")
        } footer: {
            if !sync.message.isEmpty { Text(sync.message) }
        }
    }

    private var pairSection: some View {
        Section {
            if !discovery.hubs.isEmpty {
                ForEach(discovery.hubs) { h in
                    Button {
                        address = h.port == SyncClient.defaultPort ? h.host : "\(h.host):\(h.port)"
                    } label: {
                        HStack {
                            Image(systemName: "desktopcomputer")
                            VStack(alignment: .leading) {
                                Text(h.name).foregroundStyle(Color.primary)
                                Text(h.host).font(.caption).foregroundStyle(.secondary)
                            }
                            Spacer()
                            if SyncManager.parseAddress(address).0 == h.host {
                                Image(systemName: "checkmark").foregroundStyle(Color.accentColor)
                            }
                        }
                    }
                }
            } else {
                HStack {
                    ProgressView()
                    Text("Looking for your PC…").foregroundStyle(.secondary).padding(.leading, 8)
                }
            }
            TextField("PC address, like 192.168.1.20", text: $address)
                .keyboardType(.numbersAndPunctuation)
                .textInputAutocapitalization(.never)
                .autocorrectionDisabled()
            TextField("6-digit code from the PC", text: $code)
                .keyboardType(.numberPad)
            HStack {
                Button("Pair") {
                    pairing = true
                    let (host, port) = SyncManager.parseAddress(address)
                    Task {
                        let ok = await sync.pair(host: host, port: port, code: code)
                        onMain {
                            pairing = false
                            if ok {
                                code = ""
                                discovery.stop()
                            }
                        }
                    }
                }
                .disabled(pairing || address.trimmingCharacters(in: .whitespaces).isEmpty || code.filter(\.isNumber).count != 6)
                Spacer()
                if pairing { ProgressView() }
            }
        } header: {
            Text("Sync with your PC")
        } footer: {
            VStack(alignment: .leading, spacing: 6) {
                Text("Open Songs;Gate on your PC, on the same Wi-Fi. Pick the PC (or type its address), then enter the code shown on the PC under Sync & settings.")
                if !sync.message.isEmpty { Text(sync.message).foregroundStyle(Color.accentColor) }
            }
        }
    }
}
