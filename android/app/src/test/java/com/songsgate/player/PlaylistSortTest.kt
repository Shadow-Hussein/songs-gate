package com.songsgate.player

import com.songsgate.player.data.PlaylistSort
import com.songsgate.player.data.SortBy
import com.songsgate.player.data.Track
import com.songsgate.player.player.ShuffleOrders
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.random.Random

/** Runs the same playlist sort cases as the Windows app (docs/test-vectors/sort.json). */
class PlaylistSortTest {
    @Test
    fun sortVectors() {
        val f = listOf("../../docs/test-vectors/sort.json", "../docs/test-vectors/sort.json")
            .map { File(it) }.first { it.exists() }
        val v = JSONObject(f.readText())
        val tracks = v.getJSONArray("tracks").let { a ->
            (0 until a.length()).map { a.getJSONObject(it) }.map {
                Track(
                    id = it.getString("id"), fileName = "", title = it.getString("title"),
                    artist = it.getString("artist"), album = it.getString("album"),
                    durationMs = it.getLong("duration_ms"), addedAt = it.getLong("added_at"),
                )
            }.associateBy { it.id }
        }
        val ids = v.getJSONArray("playlist").let { a -> (0 until a.length()).map { a.getString(it) } }
        val cases = v.getJSONArray("cases")
        assertTrue(cases.length() > 0)
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val by = c.getString("by")
            val expect = c.getJSONArray("expect").let { a -> (0 until a.length()).map { a.getString(it) } }
            assertEquals(by, expect, PlaylistSort.sort(ids, tracks, SortBy.parse(by)!!))
        }
    }

    @Test
    fun shuffleStartsWithCurrentAndCoversAll() {
        for (seed in 0 until 20) {
            val order = ShuffleOrders.currentFirst(10, 4, Random(seed))
            assertEquals(4, order[0])
            assertEquals((0 until 10).toList(), order.sorted())
        }
        assertEquals(0, ShuffleOrders.currentFirst(0, 0).size)
        assertEquals(listOf(0), ShuffleOrders.currentFirst(1, 3).toList())
    }
}
