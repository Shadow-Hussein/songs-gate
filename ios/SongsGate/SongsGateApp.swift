import SongsGateCore
import SwiftUI

@main
struct SongsGateApp: App {
    @StateObject private var library: Library
    @StateObject private var player: Player
    @StateObject private var sync: SyncManager
    @StateObject private var ui = AppUI()
    @Environment(\.scenePhase) private var phase
    @AppStorage("theme") private var theme = ThemeMode.system.rawValue

    init() {
        let lib = Library()
        _library = StateObject(wrappedValue: lib)
        _player = StateObject(wrappedValue: Player(library: lib))
        _sync = StateObject(wrappedValue: SyncManager(library: lib))
    }

    var body: some Scene {
        WindowGroup {
            RootView()
                .environmentObject(library)
                .environmentObject(player)
                .environmentObject(sync)
                .environmentObject(sync.discovery)
                .environmentObject(ui)
                .preferredColorScheme(ThemeMode(rawValue: theme)?.scheme)
        }
        .onChange(of: phase) { _, p in
            switch p {
            case .active:
                Task {
                    await library.rescan()
                    sync.appeared()
                }
            case .background:
                sync.stopLive()
            default:
                break
            }
        }
    }
}

/// Light, dark, or following the iPhone. Kept on this iPhone only, never synced.
enum ThemeMode: String, CaseIterable, Identifiable {
    case system, light, dark

    var id: String { rawValue }
    var label: String { rawValue.capitalized }

    var scheme: ColorScheme? {
        switch self {
        case .system: return nil
        case .light: return .light
        case .dark: return .dark
        }
    }
}

/// Screen state shared across tabs: the player sheet and the message at the bottom.
final class AppUI: ObservableObject {
    struct Toast: Identifiable {
        let id = UUID()
        let text: String
        let undo: (() -> Void)?
    }

    @Published var showPlayer = false
    @Published var toast: Toast?

    /// Shows `text` for a few seconds, 10 with an Undo.
    func show(_ text: String, undo: (() -> Void)? = nil) {
        let t = Toast(text: text, undo: undo)
        toast = t
        DispatchQueue.main.asyncAfter(deadline: .now() + (undo == nil ? 3 : 10)) { [weak self] in
            if self?.toast?.id == t.id { self?.toast = nil }
        }
    }
}

/// "3:05" or "1:02:03".
func formatTime(_ seconds: Double) -> String {
    guard seconds.isFinite, seconds > 0 else { return "0:00" }
    let s = Int(seconds.rounded(.down))
    return s >= 3600 ? String(format: "%d:%02d:%02d", s / 3600, s / 60 % 60, s % 60) : String(format: "%d:%02d", s / 60, s % 60)
}
