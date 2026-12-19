package com.songsgate.player.data

import org.json.JSONArray
import org.json.JSONObject

/**
 * Narrowing a song list by artist, album, file type or missing file, and the library's own
 * order. Each list keeps its filter on this phone only; nothing here syncs. The Windows app
 * does the same in `songsgate-core/src/filter.rs`; both run `docs/test-vectors/filter.json`.
 */
enum class Facet(val key: String) {
    ARTIST("artist"),
    ALBUM("album"),
    TYPE("type");

    fun of(t: Track): String = when (this) {
        ARTIST -> t.artist
        ALBUM -> t.album
        TYPE -> fileType(t.fileName)
    }
}

/** The extension in lowercase, or empty. */
fun fileType(fileName: String): String {
    val dot = fileName.lastIndexOf('.')
    if (dot < 0) return ""
    val ext = fileName.substring(dot + 1)
    return if (ext.isEmpty() || ext.any { it == '/' || it == '\\' || it == ' ' }) "" else ext.lowercase()
}

/** One value a facet can be ticked to, with the songs in the list that have it. */
data class FacetCount(val value: String, val count: Int, val checked: Boolean)

data class SongFilter(
    val artists: Set<String> = emptySet(),
    val albums: Set<String> = emptySet(),
    val types: Set<String> = emptySet(),
    /** Only songs whose file isn't on this phone. */
    val missing: Boolean = false,
    /** The library's order, a [SortBy] key; empty means by title. Playlists keep their own order. */
    val sort: String = "",
) {
    /** Whether any song can be hidden. The sort alone hides nothing. */
    val isActive: Boolean get() = artists.isNotEmpty() || albums.isNotEmpty() || types.isNotEmpty() || missing

    /** Drops everything that hides songs and keeps the sort. */
    fun cleared() = SongFilter(sort = sort)

    private fun set(f: Facet) = when (f) {
        Facet.ARTIST -> artists
        Facet.ALBUM -> albums
        Facet.TYPE -> types
    }

    fun toggled(f: Facet, value: String): SongFilter {
        val s = set(f).let { if (value in it) it - value else it + value }
        return when (f) {
            Facet.ARTIST -> copy(artists = s)
            Facet.ALBUM -> copy(albums = s)
            Facet.TYPE -> copy(types = s)
        }
    }

    /** [present]: the song's file is on this phone. */
    fun matches(t: Track, present: Boolean): Boolean =
        Facet.entries.all { f -> set(f).let { it.isEmpty() || f.of(t) in it } } && (!missing || !present)

    /**
     * The values of [f] in the list, counted without any filter, plus ticked values no song
     * has, so they can still be unticked.
     */
    fun facet(f: Facet, tracks: Iterable<Track>): List<FacetCount> {
        val counts = HashMap<String, Int>()
        for (t in tracks) counts.merge(f.of(t), 1, Int::plus)
        val ticked = set(f)
        for (v in ticked) counts.putIfAbsent(v, 0)
        return counts.map { (v, n) -> FacetCount(v, n, v in ticked) }.sortedWith { a, b -> order(a.value, b.value) }
    }

    /** The library's order. Reverse only makes sense for a playlist, so it reads as title. */
    val sortBy: SortBy get() = SortBy.parse(sort)?.takeIf { it != SortBy.REVERSE } ?: SortBy.TITLE

    fun toJson(): String = JSONObject().apply {
        if (artists.isNotEmpty()) put("artists", JSONArray(artists.sorted()))
        if (albums.isNotEmpty()) put("albums", JSONArray(albums.sorted()))
        if (types.isNotEmpty()) put("types", JSONArray(types.sorted()))
        if (missing) put("missing", true)
        if (sort.isNotEmpty()) put("sort", sort)
    }.toString()

    companion object {
        /** A stored filter; anything unreadable is no filter, so songs never stay hidden by mistake. */
        fun fromJson(s: String?): SongFilter {
            if (s.isNullOrEmpty()) return SongFilter()
            return try {
                val o = JSONObject(s)
                fun strings(k: String) = o.optJSONArray(k)?.let { a -> (0 until a.length()).map { a.getString(it) }.toSet() }
                    ?: emptySet()
                SongFilter(
                    artists = strings("artists"),
                    albums = strings("albums"),
                    types = strings("types"),
                    missing = o.optBoolean("missing", false),
                    sort = o.optString("sort", ""),
                )
            } catch (e: Exception) {
                SongFilter()
            }
        }

        const val LIBRARY_KEY = "filter:library"
        fun playlistKey(id: String) = "filter:playlist:$id"

        /** Ignoring case, then exactly, so values differing only in case keep a fixed order; empty last. */
        private fun order(a: String, b: String): Int = when {
            a.isEmpty() && b.isEmpty() -> 0
            a.isEmpty() -> 1
            b.isEmpty() -> -1
            else -> a.lowercase().compareTo(b.lowercase()).let { if (it != 0) it else a.compareTo(b) }
        }
    }
}
