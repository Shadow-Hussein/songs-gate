import SongsGateCore
import SwiftUI
import UniformTypeIdentifiers

/// Every song, with search, a filter and the library's own order. Playing a song queues the
/// songs shown.
struct LibraryView: View {
    @EnvironmentObject private var library: Library
    @EnvironmentObject private var player: Player
    @EnvironmentObject private var sync: SyncManager
    @EnvironmentObject private var ui: AppUI
    @State private var search = ""
    @State private var selecting = false
    @State private var selection = Set<String>()
    @State private var showFilter = false
    @State private var importing = false
    @State private var addingToPlaylist: [TrackRow]?
    @State private var deleting: [TrackRow]?

    private let key = SongFilter.libraryKey

    private var shown: [TrackRow] {
        let f = library.filter(key)
        let rows = library.tracks.filter { $0.matches(search) && f.matches($0.track, present: library.isPresent($0)) }
        guard f.sortBy != .title else { return rows }
        let byId = Dictionary(rows.map { ($0.id, $0) }, uniquingKeysWith: { a, _ in a })
        return PlaylistSort.sorted(rows.map(\.track), by: f.sortBy).compactMap { byId[$0.id] }
    }

    var body: some View {
        let rows = shown
        List(selection: $selection) {
            if !library.tracks.isEmpty {
                Section {
                    PlayButtons(rows: rows)
                    FilterBanner(key: key, shown: rows.count, total: library.tracks.count)
                }
            }
            Section {
                ForEach(rows) { row in
                    Group {
                        if selecting {
                            SongRow(row: row)
                        } else {
                            Button { player.play(rows, startId: row.id) } label: { SongRow(row: row) }
                                .buttonStyle(.plain)
                        }
                    }
                    .tag(row.id)
                    .contextMenu {
                        SongActions(rows: [row], addingToPlaylist: $addingToPlaylist)
                        Button(role: .destructive) { deleting = [row] } label: { Label("Delete", systemImage: "trash") }
                    }
                    .swipeActions {
                        Button(role: .destructive) { deleting = [row] } label: { Label("Delete", systemImage: "trash") }
                    }
                }
            }
        }
        .listStyle(.plain)
        .environment(\.editMode, .constant(selecting ? .active : .inactive))
        .overlay {
            if library.tracks.isEmpty {
                ContentUnavailableView {
                    Label("No songs yet", systemImage: "music.note")
                } description: {
                    Text("Pair with Songs;Gate on your PC under Sync & settings, or import songs with the + button. Songs put in the Songs;Gate folder in the Files app show up here too.")
                }
            } else if rows.isEmpty {
                ContentUnavailableView.search
            }
        }
        .searchable(text: $search, prompt: "Search title, artist, album")
        .navigationTitle("Library")
        .refreshable {
            await library.rescan()
            sync.syncNow()
        }
        .toolbar { toolbar(rows) }
        .sheet(isPresented: $showFilter) { FilterSheet(key: key, tracks: library.tracks, showsSort: true) }
        .sheet(item: Binding(get: { addingToPlaylist.map(RowsBox.init) }, set: { addingToPlaylist = $0?.rows })) { box in
            AddToPlaylistSheet(rows: box.rows)
        }
        .fileImporter(isPresented: $importing, allowedContentTypes: [.audio, .movie], allowsMultipleSelection: true) { result in
            guard case .success(let urls) = result else { return }
            Task {
                let r = await library.importFiles(urls)
                var parts = ["\(r.added) added"]
                if r.duplicates > 0 { parts.append("\(r.duplicates) already here") }
                if r.failed > 0 { parts.append("\(r.failed) failed") }
                onMain { ui.show(parts.joined(separator: ", ")) }
            }
        }
        .confirmationDialog(
            deleting.map { $0.count == 1 ? "Delete \($0[0].track.title)?" : "Delete \($0.count) songs?" } ?? "",
            isPresented: Binding(get: { deleting != nil }, set: { if !$0 { deleting = nil } }),
            titleVisibility: .visible
        ) {
            Button("Delete from both devices", role: .destructive) {
                if let d = deleting { library.deleteTracks(d.map(\.id)) }
                selection.removeAll()
                selecting = false
                deleting = nil
            }
        } message: {
            Text("The songs are deleted on this iPhone and on your PC at the next sync.")
        }
    }

    @ToolbarContentBuilder
    private func toolbar(_ rows: [TrackRow]) -> some ToolbarContent {
        ToolbarItem(placement: .topBarLeading) {
            Button(selecting ? "Done" : "Select") {
                selecting.toggle()
                selection.removeAll()
            }
            .disabled(library.tracks.isEmpty)
        }
        ToolbarItemGroup(placement: .topBarTrailing) {
            Button { showFilter = true } label: {
                Image(systemName: "line.3.horizontal.decrease.circle" + (library.filter(key).isActive || library.filter(key).sortBy != .title ? ".fill" : ""))
            }
            .accessibilityLabel("Filter and sort")
            Button { importing = true } label: { Image(systemName: "plus") }
                .accessibilityLabel("Import songs")
        }
        if selecting {
            ToolbarItemGroup(placement: .bottomBar) {
                let picked = rows.filter { selection.contains($0.id) }
                Button { player.play(picked) } label: { Image(systemName: "play.fill") }
                    .accessibilityLabel("Play")
                    .disabled(picked.isEmpty)
                Spacer()
                Menu {
                    SongActions(rows: picked, addingToPlaylist: $addingToPlaylist)
                } label: { Image(systemName: "text.badge.plus") }
                    .accessibilityLabel("Queue or add to playlist")
                    .disabled(picked.isEmpty)
                Spacer()
                Button(selection.count == rows.count ? "None" : "All") {
                    selection = selection.count == rows.count ? [] : Set(rows.map(\.id))
                }
                Spacer()
                Button(role: .destructive) { deleting = picked } label: { Image(systemName: "trash") }
                    .accessibilityLabel("Delete")
                    .disabled(picked.isEmpty)
            }
        }
    }
}

/// Play all and Shuffle, at the top of a song list.
struct PlayButtons: View {
    let rows: [TrackRow]
    @EnvironmentObject private var player: Player

    var body: some View {
        HStack(spacing: 12) {
            Button {
                player.play(rows)
            } label: {
                Label("Play all", systemImage: "play.fill").frame(maxWidth: .infinity)
            }
            .buttonStyle(.borderedProminent)
            Button {
                player.setShuffle(true)
                player.play(rows)
            } label: {
                Label("Shuffle", systemImage: "shuffle").frame(maxWidth: .infinity)
            }
            .buttonStyle(.bordered)
        }
        .disabled(rows.isEmpty)
        .listRowSeparator(.hidden)
    }
}

/// Lets a list of songs drive `.sheet(item:)`.
struct RowsBox: Identifiable {
    let rows: [TrackRow]
    var id: String { rows.map(\.id).joined(separator: ",") }
}
