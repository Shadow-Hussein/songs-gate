package com.songsgate.player

import com.songsgate.player.sync.Merge
import com.songsgate.player.yt.YouTube
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Runs the same merge cases as the Windows app (docs/test-vectors/merge.json). */
class MergeTest {
    private val vectors: JSONObject by lazy {
        val f = listOf("../../docs/test-vectors/merge.json", "../docs/test-vectors/merge.json")
            .map { File(it) }.first { it.exists() }
        JSONObject(f.readText())
    }

    @Test
    fun mergeVectors() {
        val cases = vectors.getJSONArray("cases")
        assertTrue(cases.length() > 0)
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val local = c.optJSONObject("local")
            val remote = c.getJSONObject("remote")
            val got = Merge.shouldApply(
                local?.getLong("updated_at"), local?.getString("updated_by"),
                remote.getLong("updated_at"), remote.getString("updated_by"),
            )
            assertEquals(c.getString("name"), c.getBoolean("apply"), got)
        }
    }

    @Test
    fun clockVectors() {
        val cases = vectors.getJSONArray("clock")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            assertEquals(c.getString("name"), c.getLong("stamp"), Merge.stamp(c.getLong("last"), c.getLong("now")))
        }
    }

    @Test
    fun parsesYouTubePlaylists() {
        val p = YouTube.parseProbe(
            JSONObject(
                """{"_type":"playlist","title":"Mix","entries":[
                {"id":"a1","url":"https://www.youtube.com/watch?v=a1","title":"One","channel":"Band"},
                {"id":"b2","title":"[Private video]"},
                {"id":"c3","title":"Three","uploader":"Up"},
                {"id":"d4","url":"https://music.youtube.com/watch?v=d4","title":"Four"}]}"""
            ),
            "u",
        )
        assertTrue(p.isPlaylist)
        assertEquals(3, p.entries.size)
        assertEquals("https://www.youtube.com/watch?v=d4", p.entries[2].url)
        assertEquals("https://www.youtube.com/watch?v=c3", p.entries[1].url)
        assertEquals("Up", p.entries[1].artist)
        assertEquals("a1", p.entries[0].id)
    }
}
