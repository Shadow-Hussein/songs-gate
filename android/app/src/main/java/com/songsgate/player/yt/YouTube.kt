package com.songsgate.player.yt

import android.content.Context
import com.songsgate.player.data.Library
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONObject
import java.io.File

/** [id] is the video id; downloaded files carry it in their name as "[id]". */
data class YtEntry(val url: String, val title: String, val artist: String, val id: String = "")
data class YtProbe(val title: String, val isPlaylist: Boolean, val entries: List<YtEntry>)
data class DownloadUi(val key: Long, val title: String, val status: String, val progress: Float)

/** YouTube downloads with yt-dlp (bundled by youtubedl-android, which can update it in place). */
class YouTube(private val context: Context, private val library: Library, private val scope: CoroutineScope) {
    private val initLock = Mutex()
    private val queueLock = Mutex()
    private var ready = false
    private val workDir = File(context.cacheDir, "yt").apply { mkdirs() }

    private val _items = MutableStateFlow<List<DownloadUi>>(emptyList())
    val items: StateFlow<List<DownloadUi>> = _items
    private val _status = MutableStateFlow("")
    val status: StateFlow<String> = _status
    private val _version = MutableStateFlow("")
    val version: StateFlow<String> = _version

    private suspend fun ensureReady() = initLock.withLock {
        if (!ready) {
            YoutubeDL.getInstance().init(context)
            ready = true
            autoUpdate()
            _version.value = YoutubeDL.getInstance().version(context) ?: ""
        }
    }

    /** The yt-dlp inside the app ages quickly as YouTube changes, so update it on first use and then weekly. */
    private fun autoUpdate() {
        val last = library.db.meta(KEY_UPDATED)?.toLongOrNull() ?: 0L
        if (System.currentTimeMillis() - last < UPDATE_EVERY_MS) return
        val before = _status.value
        _status.value = "Updating yt-dlp…"
        runCatching { YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE) }
            .onSuccess { library.db.setMeta(KEY_UPDATED, System.currentTimeMillis().toString()) }
        _status.value = before
    }

    fun loadVersion() = scope.launch(Dispatchers.IO) { runCatching { ensureReady() } }

    fun update() = scope.launch(Dispatchers.IO) {
        _status.value = "Updating yt-dlp…"
        _status.value = try {
            ensureReady()
            val r = YoutubeDL.getInstance().updateYoutubeDL(context, YoutubeDL.UpdateChannel.STABLE)
            library.db.setMeta(KEY_UPDATED, System.currentTimeMillis().toString())
            _version.value = YoutubeDL.getInstance().version(context) ?: ""
            if (r == YoutubeDL.UpdateStatus.ALREADY_UP_TO_DATE) "yt-dlp is up to date" else "yt-dlp updated"
        } catch (e: Exception) {
            "Update failed: ${e.message}"
        }
    }

    private fun setItem(key: Long, status: String? = null, progress: Float? = null) = _items.update { list ->
        list.map { if (it.key == key) it.copy(status = status ?: it.status, progress = progress ?: it.progress) else it }
    }

    /** Looks a link up, then downloads every video's audio into the library. */
    fun fetch(rawUrl: String) = scope.launch(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!url.startsWith("http")) {
            _status.value = "That doesn't look like a link."
            return@launch
        }
        _status.value = if (ready) "Looking up the link…" else "Preparing yt-dlp (first time only)…"
        val probe = try {
            ensureReady()
            probe(url)
        } catch (e: Exception) {
            _status.value = "Couldn't read that link: ${cleanError(e.message)}"
            return@launch
        }
        if (probe.entries.isEmpty()) {
            _status.value = "No videos found at that link."
            return@launch
        }
        val playlistId = if (probe.isPlaylist) {
            (library.db.playlistBySource(url) ?: library.db.createPlaylist(probe.title, url)).id.also { library.refresh() }
        } else null
        val base = System.nanoTime()
        val keys = probe.entries.indices.map { base + it }
        _items.update { it + probe.entries.mapIndexed { i, e -> DownloadUi(keys[i], e.title, "Waiting", 0f) } }
        _status.value = if (probe.isPlaylist) "Downloading ${probe.entries.size} songs from \"${probe.title}\"" else "Downloading…"

        queueLock.withLock {
            var ok = 0
            var skipped = 0
            var failed = 0
            probe.entries.forEachIndexed { i, e ->
                val key = keys[i]
                // Skip videos downloaded before, on this phone or on the PC.
                val existing = existingDownload(e.id)
                if (existing != null) {
                    playlistId?.let { library.addToPlaylist(it, existing) }
                    setItem(key, "Already in your library", 1f)
                    skipped++
                    return@forEachIndexed
                }
                setItem(key, "Downloading", 0f)
                try {
                    val file = download(e.url, key.toString()) { p -> setItem(key, "Downloading ${(p * 100).toInt()}%", p) }
                    val meta = library.readMeta(file).let { m ->
                        m.copy(title = e.title, artist = m.artist.takeIf { it.isNotBlank() && it != "NA" } ?: e.artist)
                    }
                    val existed = library.db.track(Library.hashFile(file).first)?.let { !it.track.deleted && it.path != null } == true
                    val id = library.importFile(file, meta)
                    playlistId?.let { library.addToPlaylist(it, id) }
                    setItem(key, if (existed) "Already in your library" else "Done", 1f)
                    if (existed) skipped++ else ok++
                } catch (ex: Exception) {
                    setItem(key, "Failed: ${cleanError(ex.message)}", 0f)
                    failed++
                }
            }
            _status.value = finishedMessage(ok, skipped, failed)
        }
    }

    private fun existingDownload(videoId: String): String? {
        if (videoId.isEmpty()) return null
        val tag = "[$videoId]"
        return library.db.tracks().firstOrNull { tag in it.track.fileName }?.track?.id
    }

    private fun probe(url: String): YtProbe {
        val req = YoutubeDLRequest(url).addOption("-J").addOption("--flat-playlist").addOption("--no-warnings")
        val res = YoutubeDL.getInstance().execute(req)
        return parseProbe(JSONObject(res.out), url)
    }

    private fun download(url: String, id: String, progress: (Float) -> Unit): File {
        val dir = File(workDir, id).apply { deleteRecursively(); mkdirs() }
        val pathFile = File(dir, "path.txt")
        val req = YoutubeDLRequest(url)
            .addOption("-f", "bestaudio[ext=m4a]/bestaudio/best")
            .addOption("--no-playlist")
            .addOption("--newline")
            .addOption("-o", "${dir.absolutePath}/%(title).120B [%(id)s].%(ext)s")
            .addOption("--print-to-file", "after_move:filepath")
            .addOption(pathFile.absolutePath)
        YoutubeDL.getInstance().execute(req, id) { p, _, _ -> if (p >= 0) progress(p / 100f) }
        val path = pathFile.takeIf { it.exists() }?.readLines()?.lastOrNull { it.isNotBlank() }?.trim()
        val file = path?.let { File(it) }?.takeIf { it.exists() }
            ?: dir.listFiles()?.firstOrNull { Library.isMedia(it.name) }
            ?: throw IllegalStateException("yt-dlp finished without a file")
        // Move out of the per-download folder before it is cleaned up.
        val out = File(workDir, file.name)
        Library.moveFile(file, out)
        dir.deleteRecursively()
        return out
    }

    companion object {
        private const val KEY_UPDATED = "ytdlp_updated"
        private const val UPDATE_EVERY_MS = 7L * 24 * 60 * 60 * 1000

        fun finishedMessage(ok: Int, skipped: Int, failed: Int): String {
            val parts = listOfNotNull(
                "$ok downloaded",
                "$skipped already in your library".takeIf { skipped > 0 },
                "$failed failed".takeIf { failed > 0 },
            )
            val msg = "Finished: ${parts.joinToString(", ")}."
            return if (failed > 0) "$msg Updating yt-dlp often fixes failures." else msg
        }

        fun cleanError(msg: String?): String {
            val line = msg?.lines()?.lastOrNull { it.contains("ERROR") } ?: msg?.lines()?.lastOrNull { it.isNotBlank() }
            return line?.substringAfter("ERROR:")?.trim()?.take(200) ?: "unknown error"
        }

        private fun str(o: JSONObject, vararg keys: String): String =
            keys.firstNotNullOfOrNull { k -> o.optString(k, "").takeIf { it.isNotEmpty() && it != "null" } } ?: ""

        fun parseProbe(v: JSONObject, url: String): YtProbe {
            val title = str(v, "title", "id")
            if (v.optString("_type") == "playlist") {
                val arr = v.optJSONArray("entries")
                val entries = (0 until (arr?.length() ?: 0)).mapNotNull { i ->
                    val e = arr!!.getJSONObject(i)
                    val t = str(e, "title")
                    if (t == "[Private video]" || t == "[Deleted video]") return@mapNotNull null
                    val id = str(e, "id")
                    var u = str(e, "url", "webpage_url")
                    if (!u.startsWith("http")) {
                        if (id.isEmpty()) return@mapNotNull null
                        u = "https://www.youtube.com/watch?v=$id"
                    }
                    YtEntry(u, t.ifEmpty { "Untitled" }, str(e, "channel", "uploader"), id)
                }
                return YtProbe(title, true, entries)
            }
            val u = str(v, "webpage_url", "original_url").ifEmpty { url }
            return YtProbe(title, false, listOf(YtEntry(u, title, str(v, "artist", "channel", "uploader"), str(v, "id"))))
        }
    }
}
