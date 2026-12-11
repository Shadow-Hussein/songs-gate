package com.songsgate.player.sync

import com.songsgate.player.data.ChangeSet
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.FileOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

class SyncException(message: String) : IOException(message)

/** The hub this phone is paired with, as saved in the library's meta table. */
data class HubInfo(val id: String, val name: String, val host: String, val port: Int, val token: String)

data class SyncResult(val pulled: Int, val pushed: Int, val downloaded: Int, val uploaded: Int, val failed: Int)

/**
 * Talks to the Windows hub (docs/sync-protocol.md). Blocking calls: run them off the main thread.
 */
class SyncClient(
    private val store: SyncStore,
    private val http: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build(),
) {
    private val json = "application/json; charset=utf-8".toMediaType()

    var hub: HubInfo?
        get() {
            val token = store.meta(K_TOKEN) ?: return null
            return HubInfo(
                id = store.meta(K_ID) ?: return null,
                name = store.meta(K_NAME) ?: "PC",
                host = store.meta(K_HOST) ?: return null,
                port = store.meta(K_PORT)?.toIntOrNull() ?: DEFAULT_PORT,
                token = token,
            )
        }
        private set(value) {
            store.setMeta(K_ID, value?.id)
            store.setMeta(K_NAME, value?.name)
            store.setMeta(K_HOST, value?.host)
            store.setMeta(K_PORT, value?.port?.toString())
            store.setMeta(K_TOKEN, value?.token)
        }

    val lastSync: Long get() = store.meta(K_LAST)?.toLongOrNull() ?: 0

    private fun base(host: String, port: Int): String {
        val h = if (host.contains(':') && !host.startsWith("[")) "[$host]" else host
        return "http://$h:$port"
    }

    private fun call(req: Request): Response {
        val res = http.newCall(req).execute()
        if (!res.isSuccessful) {
            val msg = runCatching { JSONObject(res.body!!.string()).optString("error") }.getOrNull()
            val code = res.code
            res.close()
            throw SyncException(
                when {
                    code == 401 -> "The PC doesn't recognize this phone any more. Pair again."
                    !msg.isNullOrEmpty() -> msg
                    else -> "The PC answered with error $code"
                }
            )
        }
        return res
    }

    private fun getJson(url: String, token: String?): JSONObject {
        val b = Request.Builder().url(url)
        token?.let { b.header("Authorization", "Bearer $it") }
        return call(b.build()).use { JSONObject(it.body!!.string()) }
    }

    private fun postJson(url: String, body: JSONObject, token: String?): JSONObject {
        val b = Request.Builder().url(url).post(body.toString().toRequestBody(json))
        token?.let { b.header("Authorization", "Bearer $it") }
        return call(b.build()).use { JSONObject(it.body!!.string()) }
    }

    /** `GET /info`: the hub's id and name, or an exception if nothing answers. */
    fun info(host: String, port: Int): Pair<String, String> {
        val o = getJson("${base(host, port)}/info", null)
        if (o.optString("app") != "songs-gate") throw SyncException("That address isn't a Songs;Gate PC")
        return o.getString("hub_id") to o.optString("hub_name", "PC")
    }

    fun pair(host: String, port: Int, code: String, deviceName: String): HubInfo {
        val body = JSONObject()
            .put("code", code.filter { it.isDigit() })
            .put("device_id", store.deviceId)
            .put("device_name", deviceName)
        val o = try {
            postJson("${base(host, port)}/pair", body, null)
        } catch (e: SyncException) {
            throw SyncException(if (e.message == "bad code") "Wrong code. Check the code shown on the PC." else e.message ?: "Pairing failed")
        }
        val info = HubInfo(o.getString("hub_id"), o.optString("hub_name", "PC"), host, port, o.getString("token"))
        hub = info
        store.setMeta(K_PULLED, "0")
        store.setMeta(K_PUSHED, "0")
        return info
    }

    fun unpair() {
        hub = null
        store.setMeta(K_PULLED, null)
        store.setMeta(K_PUSHED, null)
    }

    /** Remembers a new address for the paired hub (found again by discovery). */
    fun updateAddress(host: String, port: Int) {
        hub?.let { hub = it.copy(host = host, port = port) }
    }

    /**
     * `GET /wait`: returns the hub's token once it differs from `after` (the PC changed something or
     * asked for a sync), or after about 25 seconds. Null when the PC is too old to offer it.
     */
    fun waitForChange(after: String?): String? {
        val h = hub ?: throw SyncException("Not paired with a PC yet")
        val query = after?.let { "?after=" + java.net.URLEncoder.encode(it, "UTF-8") } ?: ""
        val req = Request.Builder().url("${base(h.host, h.port)}/wait$query")
            .header("Authorization", "Bearer ${h.token}").build()
        http.newCall(req).execute().use { res ->
            if (res.code == 404) return null
            if (!res.isSuccessful) throw SyncException("The PC answered with error ${res.code}")
            return JSONObject(res.body!!.string()).getString("token")
        }
    }

    /** One full sync run. `progress` receives short status lines. */
    fun sync(progress: (String) -> Unit = {}): SyncResult {
        val h = hub ?: throw SyncException("Not paired with a PC yet")
        val url = base(h.host, h.port)
        val (hubId, _) = info(h.host, h.port)
        if (hubId != h.id) throw SyncException("A different PC answered at ${h.host}. Pair again.")

        progress("Getting changes from ${h.name}…")
        val pulledCursor = store.meta(K_PULLED)?.toLongOrNull() ?: 0
        val remote = getJson("$url/changes?since=$pulledCursor", h.token)
        val cursor = remote.getLong("cursor")
        val pulled = store.applyRemote(ChangeSet.fromJson(remote))

        val pushedCursor = store.meta(K_PUSHED)?.toLongOrNull() ?: 0
        val (maxSeq, mine) = store.localChanges(pushedCursor)
        var pushed = 0
        if (!mine.isEmpty()) {
            progress("Sending changes…")
            pushed = postJson("$url/changes", mine.toJson(), h.token).optInt("applied")
        }
        store.setMeta(K_PUSHED, maxSeq.toString())

        var uploaded = 0
        var downloaded = 0
        var failed = 0
        val missing = getJson("$url/missing", h.token).optJSONArray("track_ids")
        val toUpload = List(missing?.length() ?: 0) { missing!!.getString(it) }.mapNotNull { id ->
            store.fileFor(id)?.let { id to it }
        }
        toUpload.forEachIndexed { i, (id, file) ->
            progress("Sending songs to the PC (${i + 1}/${toUpload.size})…")
            try {
                call(
                    Request.Builder().url("$url/files/$id")
                        .header("Authorization", "Bearer ${h.token}")
                        .put(file.asRequestBody("application/octet-stream".toMediaType()))
                        .build()
                ).close()
                uploaded++
            } catch (e: IOException) {
                failed++
            }
        }

        val toDownload = store.tracksMissingFile()
        toDownload.forEachIndexed { i, track ->
            progress("Getting songs from the PC (${i + 1}/${toDownload.size})…")
            try {
                if (download(url, h.token, track)) downloaded++ else failed++
            } catch (e: IOException) {
                failed++
            }
        }

        store.setMeta(K_PULLED, cursor.toString())
        store.setMeta(K_LAST, System.currentTimeMillis().toString())
        return SyncResult(pulled, pushed, downloaded, uploaded, failed)
    }

    /** Downloads one track, resuming a partial download with a Range request. */
    private fun download(url: String, token: String, track: com.songsgate.player.data.Track): Boolean {
        val part = store.partFileFor(track)
        val have = if (part.exists()) part.length() else 0L
        val b = Request.Builder().url("$url/files/${track.id}").header("Authorization", "Bearer $token")
        if (have > 0) b.header("Range", "bytes=$have-")
        val res = http.newCall(b.build()).execute()
        res.use {
            when (it.code) {
                404 -> return false // the hub doesn't have the file either (yet)
                416 -> { // part already complete
                }
                200, 206 -> {
                    val append = it.code == 206
                    FileOutputStream(part, append).use { out -> it.body!!.byteStream().copyTo(out) }
                }
                else -> throw SyncException("Download failed with error ${it.code}")
            }
        }
        return store.completeDownload(track, part)
    }

    companion object {
        const val DEFAULT_PORT = 52801
        private const val K_ID = "hub_id"
        private const val K_NAME = "hub_name"
        private const val K_HOST = "hub_host"
        private const val K_PORT = "hub_port"
        private const val K_TOKEN = "hub_token"
        private const val K_PULLED = "hub_pulled"
        private const val K_PUSHED = "hub_pushed"
        private const val K_LAST = "hub_last_sync"
    }
}
