package com.songsgate.player

import com.songsgate.player.data.Facet
import com.songsgate.player.data.FacetCount
import com.songsgate.player.data.SongFilter
import com.songsgate.player.data.SortBy
import com.songsgate.player.data.Track
import com.songsgate.player.data.fileType
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Runs the same song filter cases as the Windows app (docs/test-vectors/filter.json). */
class SongFilterTest {
    private val v = JSONObject(
        listOf("../../docs/test-vectors/filter.json", "../docs/test-vectors/filter.json")
            .map { File(it) }.first { it.exists() }.readText()
    )

    private val tracks: List<Pair<Track, Boolean>> = v.getJSONArray("tracks").let { a ->
        (0 until a.length()).map { a.getJSONObject(it) }.map {
            Track(
                id = it.getString("id"), fileName = it.getString("file_name"), title = "",
                artist = it.getString("artist"), album = it.getString("album"),
            ) to !it.getBoolean("missing")
        }
    }

    @Test
    fun filterVectors() {
        val cases = v.getJSONArray("cases")
        assertTrue(cases.length() > 0)
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val f = SongFilter.fromJson(c.getJSONObject("filter").toString())
            val expect = c.getJSONArray("shown").let { a -> (0 until a.length()).map { a.getString(it) } }
            val label = c.getJSONObject("filter").toString()
            assertEquals(label, expect, tracks.filter { (t, present) -> f.matches(t, present) }.map { it.first.id })
            assertEquals(label, c.getBoolean("active"), f.isActive)
            // Storing and reading it back changes nothing.
            assertEquals(label, f, SongFilter.fromJson(f.toJson()))
        }
    }

    @Test
    fun facetVectors() {
        val fv = v.getJSONObject("facets")
        val f = SongFilter.fromJson(fv.getJSONObject("filter").toString())
        for (facet in Facet.entries) {
            val a = fv.getJSONArray(facet.key)
            val expect = (0 until a.length()).map { a.getJSONArray(it) }
                .map { FacetCount(it.getString(0), it.getInt(1), it.getBoolean(2)) }
            assertEquals(facet.key, expect, f.facet(facet, tracks.map { it.first }))
        }
    }

    @Test
    fun fileTypeVectors() {
        val a = v.getJSONArray("file_types")
        for (i in 0 until a.length()) {
            val e = a.getJSONArray(i)
            assertEquals(e.getString(0), e.getString(1), fileType(e.getString(0)))
        }
    }

    @Test
    fun togglesAndClearsButKeepsTheSort() {
        var f = SongFilter(sort = "artist").toggled(Facet.ARTIST, "Queen").toggled(Facet.TYPE, "m4a").copy(missing = true)
        assertTrue(f.isActive)
        f = f.toggled(Facet.TYPE, "m4a")
        assertTrue(f.types.isEmpty())
        f = f.cleared()
        assertEquals(SongFilter(sort = "artist"), f)
        assertEquals(SortBy.ARTIST, f.sortBy)
        assertEquals(SongFilter(), SongFilter.fromJson("not json"))
        assertEquals(SortBy.TITLE, SongFilter(sort = "reverse").sortBy)
    }
}
