import Foundation

/// The merge rule and clock from docs/sync-protocol.md.
public enum Merge {
    /// Last writer wins: should the remote version replace the local one (nil = none)?
    public static func shouldApply(localAt: Int64?, localBy: String?, remoteAt: Int64, remoteBy: String) -> Bool {
        guard let localAt, let localBy else { return true }
        if remoteAt != localAt { return remoteAt > localAt }
        return compareBytes(remoteBy, localBy) > 0
    }

    /// Byte-wise comparison of UTF-8 strings, like Rust's `str` ordering.
    public static func compareBytes(_ a: String, _ b: String) -> Int {
        let x = Array(a.utf8), y = Array(b.utf8)
        for i in 0..<min(x.count, y.count) where x[i] != y[i] {
            return Int(x[i]) - Int(y[i])
        }
        return x.count - y.count
    }

    public static func stamp(last: Int64, now: Int64) -> Int64 { max(now, last + 1) }
}

/// Compares like Kotlin's `String.compareTo` (UTF-16 code units), so lists sort the same as on Android.
func compareUTF16(_ a: String, _ b: String) -> Int {
    let x = Array(a.utf16), y = Array(b.utf16)
    for i in 0..<min(x.count, y.count) where x[i] != y[i] {
        return Int(x[i]) - Int(y[i])
    }
    return x.count - y.count
}
