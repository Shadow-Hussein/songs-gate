import SongsGateCore
import SwiftUI

/// The playing song with its controls, and Up next.
struct PlayerSheet: View {
    @EnvironmentObject private var player: Player
    @EnvironmentObject private var ui: AppUI
    @Environment(\.dismiss) private var dismiss
    @State private var scrubbing: Double?

    var body: some View {
        NavigationStack {
            List {
                if let row = player.currentRow {
                    Section {
                        VStack(spacing: 16) {
                            ArtworkView(row: row, size: 260)
                                .shadow(radius: 8, y: 4)
                            VStack(spacing: 4) {
                                Text(row.track.title).font(.title3.bold()).multilineTextAlignment(.center)
                                if !row.track.artist.isEmpty {
                                    Text(row.track.artist).foregroundStyle(.secondary)
                                }
                            }
                            slider
                            controls
                        }
                        .frame(maxWidth: .infinity)
                        .padding(.vertical, 8)
                        .listRowSeparator(.hidden)
                    }
                    upNext
                } else {
                    ContentUnavailableView("Nothing playing", systemImage: "music.note")
                }
            }
            .listStyle(.plain)
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button { dismiss() } label: { Image(systemName: "chevron.down") }
                        .accessibilityLabel("Close")
                }
            }
        }
    }

    private var slider: some View {
        let total = max(player.duration, 0.1)
        return VStack(spacing: 2) {
            Slider(
                value: Binding(get: { min(scrubbing ?? player.position, total) }, set: { scrubbing = $0 }),
                in: 0...total,
                onEditingChanged: { editing in
                    if !editing, let s = scrubbing {
                        player.seek(to: s)
                        scrubbing = nil
                    }
                }
            )
            HStack {
                Text(formatTime(scrubbing ?? player.position))
                Spacer()
                Text(formatTime(player.duration))
            }
            .font(.caption.monospacedDigit())
            .foregroundStyle(.secondary)
        }
    }

    private var controls: some View {
        HStack {
            Button { player.setShuffle(!player.queue.shuffle) } label: {
                Image(systemName: "shuffle").foregroundStyle(player.queue.shuffle ? Color.accentColor : Color.secondary)
            }
            .accessibilityLabel(player.queue.shuffle ? "Shuffle on" : "Shuffle off")
            Spacer()
            Button { player.previous() } label: { Image(systemName: "backward.fill").font(.title) }
                .accessibilityLabel("Previous")
            Spacer()
            Button { player.toggle() } label: {
                Image(systemName: player.isPlaying ? "pause.circle.fill" : "play.circle.fill").font(.system(size: 64))
            }
            .accessibilityLabel(player.isPlaying ? "Pause" : "Play")
            Spacer()
            Button { player.next() } label: { Image(systemName: "forward.fill").font(.title) }
                .accessibilityLabel("Next")
            Spacer()
            Button { player.cycleRepeat() } label: {
                Image(systemName: player.repeatMode == .one ? "repeat.1" : "repeat")
                    .foregroundStyle(player.repeatMode == .off ? Color.secondary : Color.accentColor)
            }
            .accessibilityLabel("Repeat \(player.repeatMode.rawValue)")
        }
        .buttonStyle(.borderless)
        .padding(.horizontal, 8)
    }

    private var upNext: some View {
        let rows = player.upNextRows
        return Section {
            ForEach(Array(rows.enumerated()), id: \.offset) { i, row in
                Button { player.jump(upNext: i) } label: { SongRow(row: row) }
                    .buttonStyle(.plain)
            }
            .onDelete { offsets in
                for o in offsets.sorted(by: >) { player.remove(upNext: o) }
            }
        } header: {
            HStack {
                Text("Up next")
                Spacer()
                Button("Clear") { player.clearUpNext() }.disabled(rows.isEmpty)
                Button("Clear all") {
                    player.clearAll()
                    dismiss()
                    ui.show("Player cleared", undo: { player.undo() })
                }
                .padding(.leading, 12)
            }
            .buttonStyle(.borderless)
            .font(.subheadline)
        }
    }
}
