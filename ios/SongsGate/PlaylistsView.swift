import SongsGateCore
import SwiftUI

/// Every playlist with its song count, and New playlist.
struct PlaylistsView: View {
    @EnvironmentObject private var library: Library
    @State private var naming = false
    @State private var newName = ""

    var body: some View {
        List {
            ForEach(library.playlists) { p in
                NavigationLink(value: p.id) {
                    HStack {
                        Image(systemName: "music.note.list").foregroundStyle(Color.accentColor).frame(width: 28)
                        Text(p.name)
                        Spacer()
                        Text("\(visibleCount(p))").foregroundStyle(.secondary)
                    }
                }
            }
        }
        .overlay {
            if library.playlists.isEmpty {
                ContentUnavailableView {
                    Label("No playlists", systemImage: "music.note.list")
                } description: {
                    Text("Playlists made on your PC arrive here when you sync.")
                } actions: {
                    Button("New playlist") { naming = true }
                }
            }
        }
        .navigationTitle("Playlists")
        .navigationDestination(for: String.self) { id in PlaylistView(id: id) }
        .toolbar {
            ToolbarItem(placement: .topBarTrailing) {
                Button { naming = true } label: { Image(systemName: "plus") }
                    .accessibilityLabel("New playlist")
            }
        }
        .alert("New playlist", isPresented: $naming) {
            TextField("Name", text: $newName)
            Button("Cancel", role: .cancel) { newName = "" }
            Button("Create") {
                if !newName.trimmingCharacters(in: .whitespaces).isEmpty { library.createPlaylist(newName) }
                newName = ""
            }
        }
    }

    private func visibleCount(_ p: Playlist) -> Int {
        let live = Set(library.tracks.map(\.id))
        return p.trackIds.filter { live.contains($0) }.count
    }
}

/// One playlist: its songs in order, drag to reorder, swipe to remove.
struct PlaylistView: View {
    let id: String
    @EnvironmentObject private var library: Library
    @EnvironmentObject private var player: Player
    @EnvironmentObject private var ui: AppUI
    @Environment(\.dismiss) private var dismiss
    @State private var search = ""
    @State private var showFilter = false
    @State private var renaming = false
    @State private var newName = ""
    @State private var confirmDelete = false
    @State private var addingToPlaylist: [TrackRow]?

    /// A song at a position in the playlist. Positions count hidden entries too.
    private struct Entry: Identifiable {
        let position: Int
        let row: TrackRow
        var id: String { "\(position)-\(row.id)" }
    }

    private var playlist: Playlist? { library.playlists.first { $0.id == id } }
    private var key: String { SongFilter.playlistKey(id) }

    /// Songs of the playlist that exist, without deleted or unknown ones.
    private var entries: [Entry] {
        guard let p = playlist else { return [] }
        let byId = Dictionary(library.tracks.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        return p.trackIds.enumerated().compactMap { i, tid in byId[tid].map { Entry(position: i, row: $0) } }
    }

    var body: some View {
        let all = entries
        let f = library.filter(key)
        let shown = all.filter { $0.row.matches(search) && f.matches($0.row.track, present: library.isPresent($0.row)) }
        // Songs between the ones shown are hidden while searching or filtering, so no dragging then.
        let canMove = search.trimmingCharacters(in: .whitespaces).isEmpty && !f.isActive
        List {
            if !all.isEmpty {
                Section {
                    PlayButtons(rows: shown.map(\.row))
                    FilterBanner(key: key, shown: shown.count, total: all.count)
                }
            }
            Section {
                ForEach(shown) { e in
                    Button {
                        player.play(shown.map(\.row), startId: e.row.id)
                    } label: { SongRow(row: e.row) }
                        .buttonStyle(.plain)
                        .contextMenu {
                            SongActions(rows: [e.row], addingToPlaylist: $addingToPlaylist)
                            Button { library.movePlaylistItem(id, from: e.position, to: 0) } label: {
                                Label("Move to top", systemImage: "arrow.up.to.line")
                            }
                            Button { library.movePlaylistItem(id, from: e.position, to: Int.max) } label: {
                                Label("Move to bottom", systemImage: "arrow.down.to.line")
                            }
                            Button(role: .destructive) { library.removeFromPlaylist(id, positions: [e.position]) } label: {
                                Label("Remove from playlist", systemImage: "minus.circle")
                            }
                        }
                }
                .onMove(perform: canMove ? mover(shown) : nil)
                .onDelete { offsets in
                    library.removeFromPlaylist(id, positions: Set(offsets.map { shown[$0].position }))
                }
            }
        }
        .listStyle(.plain)
        .overlay {
            if all.isEmpty {
                ContentUnavailableView(
                    "No songs", systemImage: "music.note",
                    description: Text("Add songs from the library: hold a song, then Add to playlist.")
                )
            } else if shown.isEmpty {
                ContentUnavailableView.search
            }
        }
        .searchable(text: $search, prompt: "Search this playlist")
        .navigationTitle(playlist?.name ?? "")
        .toolbar {
            ToolbarItemGroup(placement: .topBarTrailing) {
                Button { showFilter = true } label: {
                    Image(systemName: "line.3.horizontal.decrease.circle" + (f.isActive ? ".fill" : ""))
                }
                .accessibilityLabel("Filter")
                Menu {
                    Menu {
                        ForEach(SortBy.allCases) { s in
                            Button(s.label) { library.sortPlaylist(id, by: s) }
                        }
                    } label: { Label("Sort", systemImage: "arrow.up.arrow.down") }
                    Button {
                        newName = playlist?.name ?? ""
                        renaming = true
                    } label: { Label("Rename", systemImage: "pencil") }
                    Button(role: .destructive) { confirmDelete = true } label: {
                        Label("Delete playlist", systemImage: "trash")
                    }
                } label: { Image(systemName: "ellipsis.circle") }
                    .accessibilityLabel("More")
            }
        }
        .sheet(isPresented: $showFilter) { FilterSheet(key: key, tracks: all.map(\.row), showsSort: false) }
        .sheet(item: Binding(get: { addingToPlaylist.map(RowsBox.init) }, set: { addingToPlaylist = $0?.rows })) { box in
            AddToPlaylistSheet(rows: box.rows)
        }
        .alert("Rename playlist", isPresented: $renaming) {
            TextField("Name", text: $newName)
            Button("Cancel", role: .cancel) {}
            Button("Rename") {
                if !newName.trimmingCharacters(in: .whitespaces).isEmpty { library.renamePlaylist(id, newName) }
            }
        }
        .confirmationDialog("Delete \(playlist?.name ?? "this playlist")?", isPresented: $confirmDelete, titleVisibility: .visible) {
            Button("Delete playlist", role: .destructive) {
                library.deletePlaylist(id)
                dismiss()
            }
        } message: {
            Text("The songs stay in the library.")
        }
        .onChange(of: playlist == nil) { _, gone in
            if gone { dismiss() }
        }
    }

    private func mover(_ shown: [Entry]) -> (IndexSet, Int) -> Void {
        { from, to in move(shown, from: from, to: to) }
    }

    /// SwiftUI gives the place before which to insert, among the songs shown.
    private func move(_ shown: [Entry], from: IndexSet, to: Int) {
        guard let src = from.first, shown.indices.contains(src) else { return }
        let target = min(to > src ? to - 1 : to, shown.count - 1)
        guard target != src else { return }
        library.movePlaylistItem(id, from: shown[src].position, to: shown[target].position)
    }
}
