import SongsGateCore
import SwiftUI

/// One song in a list: picture, title, artist and length. A song whose file hasn't reached this
/// iPhone yet is dimmed, with a cloud.
struct SongRow: View {
    let row: TrackRow
    @EnvironmentObject private var library: Library
    @EnvironmentObject private var player: Player

    var body: some View {
        let present = library.isPresent(row)
        let playing = player.queue.current == row.id
        HStack(spacing: 12) {
            ArtworkView(row: row, size: 44)
            VStack(alignment: .leading, spacing: 2) {
                Text(row.track.title)
                    .font(.body)
                    .foregroundStyle(playing ? Color.accentColor : Color.primary)
                    .lineLimit(1)
                Text(subtitle).font(.caption).foregroundStyle(.secondary).lineLimit(1)
            }
            Spacer(minLength: 0)
            if !present {
                Image(systemName: "icloud.and.arrow.down").foregroundStyle(.secondary)
                    .accessibilityLabel("Not on this iPhone yet")
            } else if playing && player.isPlaying {
                Image(systemName: "speaker.wave.2.fill").foregroundStyle(Color.accentColor)
            }
        }
        .opacity(present ? 1 : 0.55)
        .contentShape(Rectangle())
    }

    private var subtitle: String {
        var parts: [String] = []
        if !row.track.artist.isEmpty { parts.append(row.track.artist) }
        if row.track.durationMs > 0 { parts.append(formatTime(Double(row.track.durationMs) / 1000)) }
        return parts.joined(separator: " · ")
    }
}

/// Play next, Add to queue and Add to playlist, for one song or a selection.
struct SongActions: View {
    let rows: [TrackRow]
    @Binding var addingToPlaylist: [TrackRow]?
    @EnvironmentObject private var player: Player

    var body: some View {
        Button { player.enqueue(rows, next: true) } label: { Label("Play next", systemImage: "text.insert") }
        Button { player.enqueue(rows, next: false) } label: { Label("Add to queue", systemImage: "text.append") }
        Button { addingToPlaylist = rows } label: { Label("Add to playlist…", systemImage: "music.note.list") }
    }
}

/// Picks a playlist (or makes a new one) for the songs.
struct AddToPlaylistSheet: View {
    let rows: [TrackRow]
    @EnvironmentObject private var library: Library
    @EnvironmentObject private var ui: AppUI
    @Environment(\.dismiss) private var dismiss
    @State private var newName = ""

    var body: some View {
        NavigationStack {
            List {
                Section {
                    HStack {
                        TextField("New playlist", text: $newName)
                        Button("Create") {
                            let p = library.createPlaylist(newName)
                            add(to: p)
                        }
                        .disabled(newName.trimmingCharacters(in: .whitespaces).isEmpty)
                    }
                }
                Section("Playlists") {
                    ForEach(library.playlists) { p in
                        Button {
                            add(to: p)
                        } label: {
                            HStack {
                                Text(p.name).foregroundStyle(Color.primary)
                                Spacer()
                                Text("\(p.trackIds.count)").foregroundStyle(.secondary)
                            }
                        }
                    }
                }
            }
            .navigationTitle(rows.count == 1 ? "Add to playlist" : "Add \(rows.count) songs")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) { Button("Cancel") { dismiss() } }
            }
        }
    }

    private func add(to p: Playlist) {
        let n = library.addToPlaylist(p.id, rows.map(\.id))
        ui.show(n == 0 ? "Already in \(p.name)" : "Added to \(p.name)")
        dismiss()
    }
}

/// Ticks artists, albums and file types, and "only songs not on this iPhone". The library also
/// picks its order here.
struct FilterSheet: View {
    let key: String
    let tracks: [TrackRow]
    let showsSort: Bool
    @EnvironmentObject private var library: Library
    @Environment(\.dismiss) private var dismiss

    var body: some View {
        let f = library.filter(key)
        NavigationStack {
            List {
                if showsSort {
                    Section("Sort by") {
                        Picker("Sort by", selection: Binding(
                            get: { f.sortBy },
                            set: { s in
                                var g = library.filter(key)
                                g.sort = s == .title ? "" : s.rawValue
                                library.setFilter(key, g)
                            }
                        )) {
                            ForEach(SortBy.allCases.filter { $0 != .reverse }) { s in Text(s.label).tag(s) }
                        }
                        .pickerStyle(.inline)
                        .labelsHidden()
                    }
                }
                Section {
                    Toggle("Only songs not on this iPhone", isOn: Binding(
                        get: { f.missing },
                        set: { v in
                            var g = library.filter(key)
                            g.missing = v
                            library.setFilter(key, g)
                        }
                    ))
                }
                ForEach(Facet.allCases, id: \.self) { facet in
                    Section(facet.title) {
                        ForEach(f.facet(facet, tracks.map(\.track)), id: \.value) { c in
                            Button {
                                library.setFilter(key, library.filter(key).toggled(facet, c.value))
                            } label: {
                                HStack {
                                    Image(systemName: c.checked ? "checkmark.square.fill" : "square")
                                        .foregroundStyle(c.checked ? Color.accentColor : Color.secondary)
                                    Text(c.value.isEmpty ? "Unknown" : (facet == .type ? c.value.uppercased() : c.value))
                                        .foregroundStyle(Color.primary)
                                    Spacer()
                                    Text("\(c.count)").foregroundStyle(.secondary)
                                }
                            }
                        }
                    }
                }
            }
            .navigationTitle("Filter")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("Clear") { library.setFilter(key, f.cleared()) }.disabled(!f.isActive)
                }
                ToolbarItem(placement: .confirmationAction) { Button("Done") { dismiss() } }
            }
        }
    }
}

/// "Showing 3 of 40 songs · Clear filters", while a filter hides songs.
struct FilterBanner: View {
    let key: String
    let shown: Int
    let total: Int
    @EnvironmentObject private var library: Library

    var body: some View {
        let f = library.filter(key)
        if f.isActive {
            HStack {
                Text("Showing \(shown) of \(total) songs").font(.footnote).foregroundStyle(.secondary)
                Spacer()
                Button("Clear filters") { library.setFilter(key, f.cleared()) }.font(.footnote)
            }
        }
    }
}

extension TrackRow {
    /// Whether the title, artist or album contains `text` (ignoring case).
    func matches(_ text: String) -> Bool {
        let t = text.trimmingCharacters(in: .whitespaces)
        if t.isEmpty { return true }
        return [track.title, track.artist, track.album].contains { $0.localizedCaseInsensitiveContains(t) }
    }
}
