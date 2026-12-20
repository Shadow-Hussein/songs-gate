package com.songsgate.player

import com.songsgate.player.yt.Formats
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** Runs the same YouTube cases as the Windows app (docs/test-vectors/youtube.json). */
class FormatsTest {
    private val vectors: JSONObject by lazy {
        val f = listOf("../../docs/test-vectors/youtube.json", "../docs/test-vectors/youtube.json")
            .map { File(it) }.first { it.exists() }
        JSONObject(f.readText())
    }

    @Test
    fun offersTheExpectedChoices() {
        val got = Formats.videoChoices(vectors.getJSONObject("video"))
        val want = vectors.getJSONArray("choices")
        assertEquals(got.toString(), want.length(), got.size)
        got.forEachIndexed { i, g ->
            val w = want.getJSONObject(i)
            assertEquals(w.getString("label"), g.label)
            assertEquals(g.label, w.getBoolean("video"), g.video)
            assertEquals(g.label, w.getString("ext"), g.ext)
            assertEquals(g.label, w.getString("format"), g.format)
            assertEquals(g.label, w.getLong("size"), g.size)
            assertEquals(g.label, w.getBoolean("approx"), g.approx)
            assertEquals(g.label, w.getBoolean("needs_ffmpeg"), g.needsFfmpeg)
        }
        assertEquals(listOf("-x", "--audio-format", "mp3", "--audio-quality", "320K"), got[2].args)
        assertEquals(listOf("--merge-output-format", "mp4"), got[7].args)
    }

    @Test
    fun fallsBackToBestAudioWithoutFormats() {
        assertEquals(listOf(Formats.defaultAudio), Formats.videoChoices(JSONObject("""{"title":"x"}""")))
    }

    @Test
    fun parsesSearchResults() {
        val got = Formats.parseSearch(vectors.getJSONObject("search"))
        val want = vectors.getJSONArray("hits")
        assertEquals(want.length(), got.size)
        got.forEachIndexed { i, g ->
            val w = want.getJSONObject(i)
            assertEquals(w.getString("id"), g.id)
            assertEquals(w.getString("url"), g.url)
            assertEquals(w.getString("title"), g.title)
            assertEquals(w.getString("channel"), g.channel)
            assertEquals(w.getString("info"), g.info)
            assertEquals(w.getString("thumbnail"), g.thumbnail)
        }
    }

    @Test
    fun fillsInDetails() {
        val hits = Formats.parseSearch(vectors.getJSONObject("search")).toMutableList()
        val cases = vectors.getJSONArray("details")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val d = Formats.parseDetails(c.getString("line"))!!
            assertEquals(c.getString("id"), d.id)
            assertEquals(c.getString("channel"), d.channel)
            assertEquals(if (c.isNull("views")) null else c.getLong("views"), d.views)
            assertEquals(if (c.isNull("duration")) null else c.getDouble("duration"), d.duration)
            val k = hits.indexOfFirst { it.id == d.id }
            hits[k] = hits[k].withDetails(d)
            assertEquals(c.getString("then_channel"), hits[k].channel)
            assertEquals(c.getString("then_info"), hits[k].info)
        }
        assertEquals(null, Formats.parseDetails("\tx\t1"))
    }

    @Test
    fun listsAccountPlaylists() {
        val got = Formats.parseAccountPlaylists(vectors.getJSONObject("account_playlists"))
        val want = vectors.getJSONArray("account_playlist_hits")
        assertEquals(want.length(), got.size)
        for (i in got.indices) {
            val w = want.getJSONObject(i)
            assertEquals(w.getString("id"), got[i].id)
            assertEquals(w.getString("url"), got[i].url)
            assertEquals(w.getString("title"), got[i].title)
            assertEquals(w.getString("owner"), got[i].channel)
            assertEquals(w.getString("thumbnail"), got[i].thumbnail)
        }
    }

    @Test
    fun givesRecommendationsWatchLinks() {
        val got = Formats.parseRecommended(vectors.getJSONObject("recommended"))
        val want = vectors.getJSONArray("recommended_hits")
        assertEquals(want.length(), got.size)
        for (i in got.indices) {
            val w = want.getJSONObject(i)
            assertEquals(w.getString("id"), got[i].id)
            assertEquals(w.getString("url"), got[i].url)
            assertEquals(w.getString("title"), got[i].title)
            assertEquals(w.getString("thumbnail"), got[i].thumbnail)
        }
    }

    @Test
    fun formatsSizesAndViews() {
        val sizes = vectors.getJSONArray("sizes")
        for (i in 0 until sizes.length()) {
            val c = sizes.getJSONArray(i)
            assertEquals(c.getString(1), Formats.size(c.getLong(0)))
        }
        val views = vectors.getJSONArray("views")
        for (i in 0 until views.length()) {
            val c = views.getJSONArray(i)
            assertEquals(c.getString(1), Formats.views(c.getLong(0)))
        }
        assertEquals("1:02:05", Formats.duration(3725.0))
    }

    @Test
    fun presetsCoverAudioAndVideo() {
        val p = Formats.playlistPresets()
        assertEquals(Formats.defaultAudio, p[0])
        assertTrue(p.any { it.ext == "mp3" && it.needsFfmpeg })
        assertTrue(p.any { it.video && it.ext == "mp4" })
        assertTrue(p.all { it.size == null })
    }

    @Test
    fun findsTheVideoIdInFileNames() {
        val cases = vectors.getJSONArray("file_ids")
        for (i in 0 until cases.length()) {
            val c = cases.getJSONObject(i)
            val want = if (c.isNull("id")) null else c.getString("id")
            assertEquals(c.getString("file"), want, Formats.fileVideoId(c.getString("file")))
        }
    }
}
