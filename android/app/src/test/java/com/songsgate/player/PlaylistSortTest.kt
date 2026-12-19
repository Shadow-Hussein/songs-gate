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
    fun movesAnEntry() {
        val v = listOf("a", "b", "c", "d")
        assertEquals(listOf("b", "c", "a", "d"), PlaylistSort.moved(v, 0, 2))
        assertEquals(listOf("d", "a", "b", "c"), PlaylistSort.moved(v, 3, 0))
        assertEquals(v, PlaylistSort.moved(v, 1, 1))
        assertEquals(null, PlaylistSort.moved(v, 4, 0))
        assertEquals(null, PlaylistSort.moved(v, 0, 4))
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

    @Test
    fun queuedSongsGoNextOrLast() {
        // List 0..4 shuffled as 2,0,4,1,3 and playing 4; two songs go in after it at list index 5.
        val order = intArrayOf(2, 0, 4, 1, 3)
        assertEquals(listOf(2, 0, 4, 5, 6, 1, 3), ShuffleOrders.inserted(order, 4, 5, 2, next = true).toList())
        assertEquals(listOf(2, 0, 4, 1, 3, 5, 6), ShuffleOrders.inserted(order, 4, 5, 2, next = false).toList())
        // Put in the middle of the list: later indices move up.
        assertEquals(listOf(3, 0, 1, 2, 5, 4), ShuffleOrders.inserted(intArrayOf(2, 0, 1, 4, 3), 1, 2, 1, next = true).toList())
    }
}
