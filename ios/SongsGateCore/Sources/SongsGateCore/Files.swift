import CryptoKit
import Foundation

/// File helpers shared by the library and the sync client.
public enum Files {
    public static let mediaExtensions: Set<String> = [
        "mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "wma", "aiff", "aif", "alac",
        "mp4", "m4v", "mkv", "webm", "mov", "avi", "wmv", "3gp", "caf",
    ]

    public static func isMedia(_ name: String) -> Bool { mediaExtensions.contains(fileType(name)) }

    /// Lowercase hex SHA-256 of the file and its size: a track's id.
    public static func hash(_ url: URL) throws -> (String, Int64) {
        let h = try FileHandle(forReadingFrom: url)
        defer { try? h.close() }
        var sha = SHA256()
        var size: Int64 = 0
        while true {
            let chunk = try h.read(upToCount: 1 << 16) ?? Data()
            if chunk.isEmpty { break }
            sha.update(data: chunk)
            size += Int64(chunk.count)
        }
        return (sha.finalize().map { String(format: "%02x", $0) }.joined(), size)
    }

    /// A name that is safe on every device.
    public static func sanitize(_ name: String) -> String {
        let bad: Set<Character> = ["<", ">", ":", "\"", "/", "\\", "|", "?", "*"]
        var s = String(name.map { c in
            c.unicodeScalars.allSatisfy({ $0.properties.generalCategory == .control }) || bad.contains(c) ? "_" : c
        }).trimmingCharacters(in: .whitespaces)
        while s.hasSuffix(".") { s.removeLast() }
        return s.isEmpty ? "track" : s
    }

    /// `name` in `dir`, or "name (2).ext" and so on if that is taken.
    public static func unique(in dir: URL, name: String) -> URL {
        let clean = sanitize(name)
        let fm = FileManager.default
        let first = dir.appendingPathComponent(clean)
        if !fm.fileExists(atPath: first.path) { return first }
        let ext = (clean as NSString).pathExtension
        let stem = (clean as NSString).deletingPathExtension
        var n = 2
        while true {
            let candidate = dir.appendingPathComponent(ext.isEmpty ? "\(stem) (\(n))" : "\(stem) (\(n)).\(ext)")
            if !fm.fileExists(atPath: candidate.path) { return candidate }
            n += 1
        }
    }

    /// The YouTube video id at the end of a downloaded file's name ("Song [dQw4w9WgXcQ].m4a").
    public static func youTubeId(_ fileName: String) -> String? {
        let stem = (fileName as NSString).deletingPathExtension
        guard stem.hasSuffix("]"), let open = stem.lastIndex(of: "[") else { return nil }
        let id = stem[stem.index(after: open)..<stem.index(before: stem.endIndex)]
        guard id.count == 11, id.allSatisfy({ $0.isASCII && ($0.isLetter || $0.isNumber || $0 == "-" || $0 == "_") }) else {
            return nil
        }
        return String(id)
    }
}
