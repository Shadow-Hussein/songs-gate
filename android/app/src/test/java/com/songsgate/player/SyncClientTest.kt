package com.songsgate.player

import com.songsgate.player.data.ChangeSet
import com.songsgate.player.data.Playlist
import com.songsgate.player.data.Track
import com.songsgate.player.sync.Merge
import com.songsgate.player.sync.SyncClient
import com.songsgate.player.sync.SyncStore
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import okio.Buffer
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.File
import java.nio.file.Files
import java.security.MessageDigest

private fun sha256(b: ByteArray) = MessageDigest.getInstance("SHA-256").digest(b).joinToString("") { "%02x".format(it) }

/** An in-memory phone library. */
private class FakeStore(val dir: File) : SyncStore {
    override val deviceId = "phone-1"
    val metaMap = mutableMapOf<String, String>()
    val tracks = mutableMapOf<String, Pair<Track, File?>>()
    val playlists = mutableMapOf<String, Pair<Playlist, Long>>()
    val trackSeq = mutableMapOf<String, Long>()
    var seq = 0L

    override fun meta(key: String) = metaMap[key]
    override fun setMeta(key: String, value: String?) {
        if (value == null) metaMap.remove(key) else metaMap[key] = value
    }

    fun addLocal(bytes: ByteArray, name: String): Track {
        val f = File(dir, name).apply { writeBytes(bytes) }
        val t = Track(sha256(bytes), name, name, updatedAt = 1000, updatedBy = deviceId, size = bytes.size.toLong())
        tracks[t.id] = t to f
        trackSeq[t.id] = ++seq
        return t
    }

    override fun localChanges(sinceSeq: Long): Pair<Long, ChangeSet> {
        val t = tracks.filter { (trackSeq[it.key] ?: 0) > sinceSeq }.values.map { it.first }
        val p = playlists.values.filter { it.second > sinceSeq }.map { it.first }
        return seq to ChangeSet(t, p)
    }

    override fun applyRemote(changes: ChangeSet): Int {
        var n = 0
        for (r in changes.tracks) {
            val l = tracks[r.id]?.first
            if (!Merge.shouldApply(l?.updatedAt, l?.updatedBy, r.updatedAt, r.updatedBy)) continue
            var f = tracks[r.id]?.second
            if (r.deleted) { f?.delete(); f = null }
            tracks[r.id] = r to f
            trackSeq[r.id] = 0
            n++
        }
        for (r in changes.playlists) {
            val l = playlists[r.id]?.first
            if (!Merge.shouldApply(l?.updatedAt, l?.updatedBy, r.updatedAt, r.updatedBy)) continue
            playlists[r.id] = r to 0L
            n++
        }
        return n
    }

    override fun tracksMissingFile() = tracks.values.filter { !it.first.deleted && it.second == null }.map { it.first }
    override fun fileFor(trackId: String) = tracks[trackId]?.second
    override fun partFileFor(track: Track) = File(dir, "${track.id}.part")
    override fun completeDownload(track: Track, part: File): Boolean {
        if (sha256(part.readBytes()) != track.id) return false
        val dest = File(dir, track.fileName)
        part.renameTo(dest)
        tracks[track.id] = track to dest
        return true
    }
}

/** A minimal stand-in for the Windows hub. */
private class FakeHub : Dispatcher() {
    val token = "t".repeat(64)
    val files = mutableMapOf<String, ByteArray>()
    val records = mutableListOf<JSONObject>()
    val pushed = mutableListOf<JSONObject>()
    val uploaded = mutableMapOf<String, ByteArray>()
    var lastRange: String? = null

    override fun dispatch(request: RecordedRequest): MockResponse {
        val path = request.path ?: ""
        if (path == "/info") return json(JSONObject().put("app", "songs-gate").put("protocol", 1).put("hub_id", "hub-1").put("hub_name", "Desk"))
        if (path == "/pair") {
            val body = JSONObject(request.body.readUtf8())
            return if (body.getString("code") == "123456") json(JSONObject().put("token", token).put("hub_id", "hub-1").put("hub_name", "Desk"))
            else MockResponse().setResponseCode(403).setBody("""{"error":"bad code"}""")
        }
        if (request.getHeader("Authorization") != "Bearer $token") return MockResponse().setResponseCode(401)
        return when {
            path.startsWith("/changes") && request.method == "GET" ->
                json(JSONObject().put("cursor", 7).put("tracks", JSONArray(records)).put("playlists", JSONArray()))
            path == "/changes" -> {
                val body = JSONObject(request.body.readUtf8())
                pushed += body
                json(JSONObject().put("applied", body.getJSONArray("tracks").length() + body.getJSONArray("playlists").length()))
            }
            path == "/missing" -> json(JSONObject().put("track_ids", JSONArray(pushed.flatMap { b ->
                val a = b.getJSONArray("tracks"); (0 until a.length()).map { a.getJSONObject(it).getString("id") }
            })))
            path.startsWith("/files/") && request.method == "GET" -> {
                val id = path.removePrefix("/files/")
                val bytes = files[id] ?: return MockResponse().setResponseCode(404)
                val range = request.getHeader("Range")
                lastRange = range
                if (range != null) {
                    val from = range.removePrefix("bytes=").removeSuffix("-").toInt()
                    MockResponse().setResponseCode(206).setBody(Buffer().write(bytes.copyOfRange(from, bytes.size)))
                } else MockResponse().setBody(Buffer().write(bytes))
            }
            path.startsWith("/files/") && request.method == "PUT" -> {
                uploaded[path.removePrefix("/files/")] = request.body.readByteArray()
                json(JSONObject().put("stored", true))
            }
            else -> MockResponse().setResponseCode(404)
        }
    }

    private fun json(o: JSONObject) = MockResponse().setHeader("Content-Type", "application/json").setBody(o.toString())
}

class SyncClientTest {
    private lateinit var server: MockWebServer
    private lateinit var hub: FakeHub
    private lateinit var store: FakeStore
    private lateinit var client: SyncClient

    @Before
    fun setUp() {
        hub = FakeHub()
        server = MockWebServer().apply { dispatcher = hub; start() }
        store = FakeStore(Files.createTempDirectory("sg").toFile())
        client = SyncClient(store)
    }

    @After
    fun tearDown() = server.shutdown()

    @Test
    fun pairRejectsWrongCode() {
        val e = runCatching { client.pair(server.hostName, server.port, "000000", "Phone") }.exceptionOrNull()
        assertNotNull(e)
        assertTrue(e!!.message!!.contains("Wrong code"))
        assertEquals(null, client.hub)
    }

    @Test
    fun fullSyncPullsPushesAndTransfersFiles() {
        client.pair(server.hostName, server.port, "123 456", "Phone")
        assertEquals("Desk", client.hub!!.name)

        // The hub has one song; the phone already has part of its file (resume).
        val hubBytes = "hub song bytes".toByteArray()
        val hubId = sha256(hubBytes)
        hub.files[hubId] = hubBytes
        hub.records += Track(hubId, "hub.m4a", "Hub song", updatedAt = 500, updatedBy = "hub-1").toJson()
        store.partFileFor(Track(hubId, "hub.m4a", "")).writeBytes(hubBytes.copyOfRange(0, 4))

        // The phone has one song of its own.
        val mine = store.addLocal("phone bytes".toByteArray(), "phone.mp3")

        val r = client.sync()
        assertEquals(1, r.pulled)
        assertEquals(1, r.pushed)
        assertEquals(1, r.downloaded)
        assertEquals(1, r.uploaded)
        assertEquals(0, r.failed)
        assertEquals("bytes=4-", hub.lastRange)
        assertTrue(store.fileFor(hubId)!!.readBytes().contentEquals(hubBytes))
        assertTrue(hub.uploaded[mine.id]!!.contentEquals("phone bytes".toByteArray()))
        // Pulled records are not pushed back.
        assertFalse(hub.pushed.single().toString().contains(hubId))
        assertEquals("7", store.meta("hub_pulled"))

        // A second run sends nothing new.
        hub.pushed.clear()
        client.sync()
        assertTrue(hub.pushed.isEmpty())
    }

    @Test
    fun hubTombstoneDeletesLocalFile() {
        client.pair(server.hostName, server.port, "123456", "Phone")
        val t = store.addLocal("doomed".toByteArray(), "doomed.mp3")
        val file = store.fileFor(t.id)!!
        hub.records += t.copy(deleted = true, updatedAt = 99_999, updatedBy = "hub-1").toJson()
        client.sync()
        assertFalse(file.exists())
        assertTrue(store.tracksMissingFile().isEmpty())
    }
}
