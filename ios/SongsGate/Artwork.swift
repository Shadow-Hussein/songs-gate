import AVFoundation
import SongsGateCore
import SwiftUI
import UIKit

/// Song pictures: the cover art in the file, or for a YouTube download without one, the video's
/// thumbnail (the "[id]" at the end of its file name), fetched once and kept in the cache folder.
final class Artwork: @unchecked Sendable {
    static let shared = Artwork()

    private let memory = NSCache<NSString, UIImage>()
    private let lock = NSLock()
    private var none = Set<String>()
    private let thumbDir: URL = {
        let d = FileManager.default.urls(for: .cachesDirectory, in: .userDomainMask)[0].appendingPathComponent("thumbnails")
        try? FileManager.default.createDirectory(at: d, withIntermediateDirectories: true)
        return d
    }()

    func cached(_ id: String) -> UIImage? { memory.object(forKey: id as NSString) }

    func image(for row: TrackRow, library: Library?) async -> UIImage? {
        if let i = cached(row.id) { return i }
        let present = library.map { $0.isPresent(row) } ?? false
        // Remembered per file state, so a song that arrives later is looked at again.
        let key = "\(row.id)-\(present)"
        let known = lock.withLock { none.contains(key) }
        if known { return nil }
        var image: UIImage?
        if present, let library, let url = library.url(for: row) {
            image = await embedded(url)
        }
        if image == nil, let vid = Files.youTubeId(row.track.fileName) {
            image = await thumbnail(vid)
        }
        if let image {
            memory.setObject(image, forKey: row.id as NSString)
        } else {
            lock.withLock { _ = none.insert(key) }
        }
        return image
    }

    private func embedded(_ url: URL) async -> UIImage? {
        let asset = AVURLAsset(url: url)
        guard let items = try? await asset.load(.commonMetadata),
              let item = AVMetadataItem.metadataItems(from: items, filteredByIdentifier: .commonIdentifierArtwork).first,
              let data = try? await item.load(.dataValue) else { return nil }
        return UIImage(data: data)
    }

    private func thumbnail(_ videoId: String) async -> UIImage? {
        let file = thumbDir.appendingPathComponent("\(videoId).jpg")
        if let data = try? Data(contentsOf: file), let i = UIImage(data: data) { return i }
        guard let url = URL(string: "https://i.ytimg.com/vi/\(videoId)/mqdefault.jpg"),
              let got = try? await URLSession.shared.data(from: url),
              (got.1 as? HTTPURLResponse)?.statusCode == 200,
              let i = UIImage(data: got.0) else { return nil }
        let data = got.0
        try? data.write(to: file)
        return i
    }
}

/// A song's picture, or a note icon while there is none.
struct ArtworkView: View {
    let row: TrackRow?
    var size: CGFloat = 44
    @EnvironmentObject private var library: Library
    @State private var image: UIImage?

    var body: some View {
        ZStack {
            RoundedRectangle(cornerRadius: size * 0.12).fill(Color(.secondarySystemBackground))
            if let image {
                Image(uiImage: image).resizable().scaledToFill()
            } else {
                Image(systemName: "music.note").font(.system(size: size * 0.4)).foregroundStyle(.secondary)
            }
        }
        .frame(width: size, height: size)
        .clipShape(RoundedRectangle(cornerRadius: size * 0.12))
        .task(id: row?.id) {
            guard let row else {
                image = nil
                return
            }
            image = Artwork.shared.cached(row.id)
            if image == nil { image = await Artwork.shared.image(for: row, library: library) }
        }
    }
}
