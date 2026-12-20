import SongsGateCore
import SwiftUI

/// The same sections as the PC and Android apps, minus YouTube: Library, Playlists, and
/// Sync & settings, with the player bar above the tab bar.
struct RootView: View {
    @EnvironmentObject private var player: Player
    @EnvironmentObject private var ui: AppUI

    var body: some View {
        TabView {
            NavigationStack { LibraryView() }
                .safeAreaInset(edge: .bottom) { MiniPlayer() }
                .tabItem { Label("Library", systemImage: "music.note.list") }
            NavigationStack { PlaylistsView() }
                .safeAreaInset(edge: .bottom) { MiniPlayer() }
                .tabItem { Label("Playlists", systemImage: "list.bullet.rectangle") }
            NavigationStack { SyncView() }
                .safeAreaInset(edge: .bottom) { MiniPlayer() }
                .tabItem { Label("Sync & settings", systemImage: "arrow.triangle.2.circlepath") }
        }
        .sheet(isPresented: $ui.showPlayer) { PlayerSheet() }
        .overlay(alignment: .top) {
            if let t = ui.toast {
                HStack(spacing: 12) {
                    Text(t.text).font(.subheadline)
                    if let undo = t.undo {
                        Button("Undo") {
                            undo()
                            ui.toast = nil
                        }
                        .font(.subheadline.bold())
                    }
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 10)
                .background(.regularMaterial, in: Capsule())
                .padding(.top, 4)
                .transition(.move(edge: .top).combined(with: .opacity))
            }
        }
        .animation(.easeInOut(duration: 0.2), value: ui.toast?.id)
        .onChange(of: player.notice) { _, n in
            if let n {
                ui.show(n)
                player.notice = nil
            }
        }
    }
}

/// The playing song, with play/pause and next. Tapping it opens the player.
struct MiniPlayer: View {
    @EnvironmentObject private var player: Player
    @EnvironmentObject private var ui: AppUI

    var body: some View {
        if let row = player.currentRow {
            VStack(spacing: 0) {
                ProgressView(value: player.duration > 0 ? min(player.position / player.duration, 1) : 0)
                    .progressViewStyle(.linear)
                    .scaleEffect(x: 1, y: 0.5)
                HStack(spacing: 12) {
                    ArtworkView(row: row, size: 40)
                    VStack(alignment: .leading, spacing: 2) {
                        Text(row.track.title).font(.subheadline.weight(.semibold)).lineLimit(1)
                        if !row.track.artist.isEmpty {
                            Text(row.track.artist).font(.caption).foregroundStyle(.secondary).lineLimit(1)
                        }
                    }
                    Spacer()
                    Button { player.toggle() } label: {
                        Image(systemName: player.isPlaying ? "pause.fill" : "play.fill").font(.title2)
                    }
                    .accessibilityLabel(player.isPlaying ? "Pause" : "Play")
                    Button { player.next() } label: {
                        Image(systemName: "forward.fill").font(.title3)
                    }
                    .accessibilityLabel("Next")
                }
                .padding(.horizontal, 16)
                .padding(.vertical, 8)
            }
            .background(.bar)
            .contentShape(Rectangle())
            .onTapGesture { ui.showPlayer = true }
        }
    }
}
