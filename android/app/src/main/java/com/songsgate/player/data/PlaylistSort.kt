package com.songsgate.player.data

/**
 * Sorting a playlist's songs. The Windows app does the same in `songsgate-core/src/sort.rs`;
 * both run `docs/test-vectors/sort.json`.
 */
enum class SortBy(val key: String, val label: String) {
    TITLE("title", "Title"),
    ARTIST("artist", "Artist"),
    ALBUM("album", "Album"),
    ADDED("added", "Date added (newest first)"),
    DURATION("duration", "Length (shortest first)"),
    REVERSE("reverse", "Reverse order");

    companion object {
        fun parse(key: String): SortBy? = entries.firstOrNull { it.key == key }
    }
}

object PlaylistSort {
    /**
     * The list with the entry at `from` taken out and put back at `to`, the ones between shifting
     * by one (dragging a song in a playlist), as on the PC; null if either is outside the list.
     */
    fun <T> moved(list: List<T>, from: Int, to: Int): List<T>? {
        if (from !in list.indices || to !in list.indices) return null
        return list.toMutableList().apply { add(to, removeAt(from)) }
    }

    /** Ignores case; empty text goes after everything else. */
    private fun text(a: String, b: String): Int = when {
        a.isEmpty() && b.isEmpty() -> 0
        a.isEmpty() -> 1
        b.isEmpty() -> -1
        else -> a.lowercase().compareTo(b.lowercase())
    }

    private val byTitle = Comparator<Track> { a, b -> text(a.title, b.title) }

    /** The playlist's ids in the new order. Ids without a known track stay at the end. */
    fun sort(ids: List<String>, tracks: Map<String, Track>, by: SortBy): List<String> {
        val (known, unknown) = ids.partition { it in tracks }
        val sorted = if (by == SortBy.REVERSE) known.reversed() else {
            val c: Comparator<Track> = when (by) {
                SortBy.TITLE -> byTitle.then { a, b -> text(a.artist, b.artist) }
                SortBy.ARTIST -> Comparator<Track> { a, b -> text(a.artist, b.artist) }
                    .then { a, b -> text(a.album, b.album) }.then(byTitle)
                SortBy.ALBUM -> Comparator<Track> { a, b -> text(a.album, b.album) }.then(byTitle)
                SortBy.ADDED -> compareByDescending<Track> { it.addedAt }.then(byTitle)
                SortBy.DURATION -> compareBy<Track> { it.durationMs }.then(byTitle)
                SortBy.REVERSE -> error("handled above")
            }
            // sortedWith is stable, so ties keep the old order.
            known.sortedWith { a, b -> c.compare(tracks.getValue(a), tracks.getValue(b)) }
        }
        return sorted + unknown
    }
}
