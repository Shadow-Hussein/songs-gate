package com.songsgate.player.sync

/** The merge rule and clock from docs/sync-protocol.md. */
object Merge {
    /** Last writer wins: should the remote version replace the local one (null = none)? */
    fun shouldApply(localAt: Long?, localBy: String?, remoteAt: Long, remoteBy: String): Boolean {
        if (localAt == null || localBy == null) return true
        if (remoteAt != localAt) return remoteAt > localAt
        return compareBytes(remoteBy, localBy) > 0
    }

    /** Byte-wise comparison of UTF-8 strings, like Rust's `str` ordering. */
    fun compareBytes(a: String, b: String): Int {
        val x = a.toByteArray(Charsets.UTF_8)
        val y = b.toByteArray(Charsets.UTF_8)
        for (i in 0 until minOf(x.size, y.size)) {
            val c = (x[i].toInt() and 0xff) - (y[i].toInt() and 0xff)
            if (c != 0) return c
        }
        return x.size - y.size
    }

    fun stamp(last: Long, now: Long): Long = maxOf(now, last + 1)
}
