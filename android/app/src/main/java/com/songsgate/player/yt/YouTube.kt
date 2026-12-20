package com.songsgate.player.yt

import android.content.Context
import com.songsgate.player.data.Library
import com.yausername.ffmpeg.FFmpeg
import com.yausername.youtubedl_android.YoutubeDL
import com.yausername.youtubedl_android.YoutubeDLRequest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File

/** [id] is the video id; downloaded files carry it in their name as "[id]". */
data class YtEntry(val url: String, val title: String, val artist: String, val id: String = "")
/** [choices] are the file types and qualities to offer: with sizes for one video, general ones for a playlist. */
data class YtProbe(val title: String, val isPlaylist: Boolean, val entries: List<YtEntry>, val choices: List<Choice>)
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
    private val _hits = MutableStateFlow<List<YtHit>>(emptyList())
    val hits: StateFlow<List<YtHit>> = _hits
    private val _searching = MutableStateFlow(false)
    val searching: StateFlow<Boolean> = _searching
    private val searchLock = Mutex()
    /** Bumped by each search, so late details for older results are dropped. */
    @Volatile private var searchGen = 0

    /** The songs YouTube Music picked for the signed-in user, and a note about them (loading, none, failed). */
    private val _recs = MutableStateFlow<List<YtHit>>(emptyList())
    val recs: StateFlow<List<YtHit>> = _recs
    private val _recsLoading = MutableStateFlow(false)
    val recsLoading: StateFlow<Boolean> = _recsLoading
    private val _recsNote = MutableStateFlow("")
    val recsNote: StateFlow<String> = _recsNote
    private val recsLock = Mutex()
    @Volatile private var recsGen = 0

    /** The signed-in user's YouTube playlists, after Liked music, and a note about them. */
    private val _playlists = MutableStateFlow<List<YtHit>>(emptyList())
    val playlists: StateFlow<List<YtHit>> = _playlists
    private val _playlistsLoading = MutableStateFlow(false)
    val playlistsLoading: StateFlow<Boolean> = _playlistsLoading
    private val _playlistsNote = MutableStateFlow("")
    val playlistsNote: StateFlow<String> = _playlistsNote
    private val playlistsLock = Mutex()

    /** The YouTube sign-in, as a cookies file for yt-dlp. */
    private val cookies = File(context.filesDir, "youtube-cookies.txt")
    private val _signedIn = MutableStateFlow(runCatching { Account.signedIn(cookies.readText()) }.getOrDefault(false))
    val signedIn: StateFlow<Boolean> = _signedIn

    /** Saves the sign-in page's YouTube cookies. False when they aren't a signed-in session yet. */
    fun saveSignIn(cookieHeader: String?): Boolean {
        val file = Account.cookieFile(Account.fromCookieHeader(cookieHeader, System.currentTimeMillis() / 1000))
        if (!Account.signedIn(file)) return false
        cookies.writeText(file)
        _signedIn.value = true
        return true
    }

    fun signOut() {
        cookies.delete()
        _signedIn.value = false
        recsGen++
        _recs.value = emptyList()
        _recsNote.value = ""
        _playlists.value = emptyList()
        _playlistsNote.value = ""
    }

    /** Takes a video out of For you once it is in the library. */
    private fun dropRec(videoId: String) = _recs.update { l -> l.filter { it.id != videoId } }

    /** The YouTube videos in the library, by the "[id]" that ends their file names. */
    private fun libraryVideoIds(): Set<String> =
        library.db.tracks().mapNotNullTo(HashSet()) { Formats.fileVideoId(it.track.fileName) }

    /** Loads the songs YouTube Music picked for the signed-in user into [recs]. */
    fun loadRecommended() = scope.launch(Dispatchers.IO) {
        if (!_signedIn.value) return@launch
        recsLock.withLock {
            _recsLoading.value = true
            _recsNote.value = if (ready) "" else "Preparing yt-dlp (first time only)…"
            try {
                ensureReady()
                // yt-dlp also saves back any cookies YouTube changes.
                val req = YoutubeDLRequest(Account.RECOMMENDED_FEED)
                    .addOption("-J").addOption("--flat-playlist").addOption("--no-warnings")
                    .addOption("-I", "1:$RECOMMENDED_RESULTS").addOption("--cookies", cookies.absolutePath)
                val found = Formats.parseRecommended(JSONObject(YoutubeDL.getInstance().execute(req).out))
                // Signed out meanwhile.
                if (!_signedIn.value) return@withLock
                if (sessionEnded()) return@withLock
                val gen = ++recsGen
                // Songs already in the library aren't worth recommending.
                val have = libraryVideoIds()
                val fresh = found.filter { it.id !in have }
                _recs.value = fresh
                _recsNote.value = when {
                    found.isEmpty() ->
                        "YouTube Music has no mix for this account yet. It makes one from the music you play on YouTube and YouTube Music."
                    fresh.isEmpty() ->
                        "You already have every song in your YouTube Music mix. YouTube Music changes it now and then; Refresh to look again."
                    else -> ""
                }
                _recsLoading.value = false
                // Channels, views and lengths fill in as the lookups come back, without holding up Refresh.
                scope.launch(Dispatchers.IO) {
                    lookUpDetails(fresh, REC_DETAIL_WORKERS) { d ->
                        if (recsGen == gen) _recs.update { l -> l.map { if (it.id == d.id) it.withDetails(d) else it } }
                    }
                }
            } catch (e: Exception) {
                _recsNote.value = "Couldn't get your recommendations: ${cleanError(e.message)}. Updating yt-dlp often fixes this."
            } finally {
                _recsLoading.value = false
            }
        }
    }

    private suspend fun ensureReady() = initLock.withLock {
        if (!ready) {
            YoutubeDL.getInstance().init(context)
            // Merging video with audio and converting to mp3 need ffmpeg; yt-dlp is pointed at it automatically.
            FFmpeg.getInstance().init(context)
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

    /** Searches YouTube; results land in [hits]. */
    fun search(rawQuery: String) = scope.launch(Dispatchers.IO) {
        val query = rawQuery.trim()
        if (query.isEmpty()) return@launch
        searchLock.withLock {
            _searching.value = true
            _status.value = if (ready) "" else "Preparing yt-dlp (first time only)…"
            try {
                ensureReady()
                val req = YoutubeDLRequest("ytsearch$SEARCH_RESULTS:$query")
                    .addOption("-J").addOption("--flat-playlist").addOption("--no-warnings")
                val found = Formats.parseSearch(JSONObject(YoutubeDL.getInstance().execute(req).out))
                val gen = ++searchGen
                _hits.value = found
                _status.value = if (found.isEmpty()) "No videos found." else ""
                scope.launch {
                    lookUpDetails(found, DETAIL_WORKERS) { d ->
                        if (searchGen == gen) _hits.update { l -> l.map { if (it.id == d.id) it.withDetails(d) else it } }
                    }
                }
            } catch (e: Exception) {
                _status.value = "Search failed: ${cleanError(e.message)}. Updating yt-dlp often fixes this."
            } finally {
                _searching.value = false
            }
        }
    }

    /** Looks up channels, views and categories a few at a time, top results first; returns when all are done. */
    private suspend fun lookUpDetails(found: List<YtHit>, workers: Int, onDetails: (YtDetails) -> Unit) = coroutineScope {
        found.indices.groupBy { it % workers }.values.forEach { part ->
            launch(Dispatchers.IO) {
                fun onLine(line: String) {
                    Formats.parseDetails(line)?.let(onDetails)
                }
                val req = YoutubeDLRequest(part.map { found[it].url })
                    .addOption("--skip-download").addOption("--ignore-no-formats-error").addOption("--no-warnings")
                    .addOption("-O", Formats.DETAILS_TEMPLATE)
                runCatching { YoutubeDL.getInstance().execute(req, null) { _, _, line -> onLine(line) } }
                    .onSuccess { r -> r.out.lines().forEach { onLine(it) } }
            }
        }
    }

    /** Loads the signed-in user's YouTube playlists into [playlists]. */
    fun loadPlaylists() = scope.launch(Dispatchers.IO) {
        if (!_signedIn.value) return@launch
        playlistsLock.withLock {
            _playlistsLoading.value = true
            _playlistsNote.value = if (ready) "" else "Preparing yt-dlp (first time only)…"
            try {
                ensureReady()
                // yt-dlp also saves back any cookies YouTube changes.
                val req = YoutubeDLRequest(Account.ACCOUNT_PLAYLISTS)
                    .addOption("-J").addOption("--flat-playlist").addOption("--no-warnings")
                    .addOption("--cookies", cookies.absolutePath)
                val found = Formats.parseAccountPlaylists(JSONObject(YoutubeDL.getInstance().execute(req).out))
                if (!_signedIn.value) return@withLock
                if (sessionEnded()) return@withLock
                _playlists.value = found
                _playlistsNote.value = ""
            } catch (e: Exception) {
                _playlistsNote.value = "Couldn't get your playlists: ${cleanError(e.message)}. Updating yt-dlp often fixes this."
            } finally {
                _playlistsLoading.value = false
            }
        }
    }

    /**
     * Signs out if YouTube ended the session; yt-dlp then saves the cookies without the account.
     * Said in [status], as signing out leaves the For you and Playlists tabs.
     */
    private fun sessionEnded(): Boolean {
        if (runCatching { Account.signedIn(cookies.readText()) }.getOrDefault(false)) return false
        signOut()
        _status.value = SESSION_ENDED
        return true
    }

    /**
     * Looks a link up: its videos and the file types and qualities to offer. [signedIn] looks it
     * up with the account's cookies, for its private playlists (Watch later, Liked videos).
     */
    suspend fun lookup(rawUrl: String, signedIn: Boolean = false): Result<YtProbe> = withContext(Dispatchers.IO) {
        val url = rawUrl.trim()
        if (!url.startsWith("http")) return@withContext Result.failure(IllegalArgumentException("That doesn't look like a link."))
        runCatching {
            ensureReady()
            val withCookies = signedIn && _signedIn.value
            probe(url, withCookies).also { if (withCookies && sessionEnded()) throw IllegalStateException(SESSION_ENDED) }
        }.mapCatching { if (it.entries.isEmpty()) throw IllegalStateException("No videos found at that link.") else it }
    }

    /** Downloads every video of [probe] into the library, saved as [choice] says. */
    fun download(url: String, probe: YtProbe, choice: Choice) = scope.launch(Dispatchers.IO) {
        val playlistId = if (probe.isPlaylist) {
            (library.db.playlistBySource(url) ?: library.db.createPlaylist(probe.title, url)).id.also { library.refresh() }
        } else null
        // Only a deliberate choice of another format downloads a video again.
        val sameExt = choice.ext.takeIf { choice != Formats.defaultAudio }
        val base = System.nanoTime()
        val keys = probe.entries.indices.map { base + it }
        _items.update { it + probe.entries.mapIndexed { i, e -> DownloadUi(keys[i], e.title, "Waiting · ${choice.label}", 0f) } }
        _status.value = if (probe.isPlaylist) "Downloading ${probe.entries.size} videos from \"${probe.title}\"" else "Downloading…"

        queueLock.withLock {
            var ok = 0
            var skipped = 0
            var failed = 0
            probe.entries.forEachIndexed { i, e ->
                val key = keys[i]
                // Skip videos downloaded before, on this phone or on the PC.
                val existing = existingDownload(e.id, sameExt)
                if (existing != null) {
                    playlistId?.let { library.addToPlaylist(it, listOf(existing)) }
                    setItem(key, "Already in your library", 1f)
                    dropRec(e.id)
                    skipped++
                    return@forEachIndexed
                }
                setItem(key, "Downloading", 0f)
                try {
                    val file = download(e.url, key.toString(), choice) { p -> setItem(key, "Downloading ${(p * 100).toInt()}%", p) }
                    val meta = library.readMeta(file).let { m ->
                        m.copy(title = e.title, artist = m.artist.takeIf { it.isNotBlank() && it != "NA" } ?: e.artist)
                    }
                    val existed = library.db.track(Library.hashFile(file).first)?.let { !it.track.deleted && it.path != null } == true
                    val id = library.importFile(file, meta)
                    playlistId?.let { library.addToPlaylist(it, listOf(id)) }
                    setItem(key, if (existed) "Already in your library" else "Done", 1f)
                    dropRec(e.id)
                    if (existed) skipped++ else ok++
                } catch (ex: Exception) {
                    setItem(key, "Failed: ${cleanError(ex.message)}", 0f)
                    failed++
                }
            }
            _status.value = finishedMessage(ok, skipped, failed)
        }
    }

    /** The track made from this video before, found by the "[id]" in its file name; of type [ext] when given. */
    private fun existingDownload(videoId: String, ext: String?): String? {
        if (videoId.isEmpty()) return null
        val tag = "[$videoId]"
        return library.db.tracks().firstOrNull { r ->
            tag in r.track.fileName && (ext == null || r.track.fileName.lowercase().endsWith(".${ext.lowercase()}"))
        }?.track?.id
    }

    private fun probe(url: String, withCookies: Boolean): YtProbe {
        val req = YoutubeDLRequest(url).addOption("-J").addOption("--flat-playlist").addOption("--no-warnings")
        // yt-dlp also saves back any cookies YouTube changes.
        if (withCookies) req.addOption("--cookies", cookies.absolutePath)
        val res = YoutubeDL.getInstance().execute(req)
        return parseProbe(JSONObject(res.out), url)
    }

    private fun download(url: String, id: String, choice: Choice, progress: (Float) -> Unit): File {
        val dir = File(workDir, id).apply { deleteRecursively(); mkdirs() }
        val pathFile = File(dir, "path.txt")
        val req = YoutubeDLRequest(url)
            .addOption("-f", choice.format)
            .addOption("--no-playlist")
            .addOption("--embed-metadata")
            .addOption("--newline")
            .addOption("-o", "${dir.absolutePath}/%(title).120B [%(id)s].%(ext)s")
            .addOption("--print-to-file", "after_move:filepath")
            .addOption(pathFile.absolutePath)
        req.addCommands(choice.args)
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
        private const val SEARCH_RESULTS = 20
        /** More than For you shows: only the songs among them are kept. */
        private const val SESSION_ENDED = "YouTube ended the sign-in. Sign in again to see your recommendations and playlists."
        private const val RECOMMENDED_RESULTS = 40
        /** yt-dlp runs that look up search results' channels and views at the same time. */
        private const val DETAIL_WORKERS = 2
        /** The same for For you, which waits on its lookups to know which videos are songs. */
        private const val REC_DETAIL_WORKERS = 3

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
                    // YouTube Music playlists (Liked music) list music.youtube.com links, which
                    // yt-dlp only reaches by redirecting.
                    if (!u.startsWith("http") || ("music.youtube.com/" in u && id.isNotEmpty())) {
                        if (id.isEmpty()) return@mapNotNull null
                        u = "https://www.youtube.com/watch?v=$id"
                    }
                    YtEntry(u, t.ifEmpty { "Untitled" }, str(e, "channel", "uploader"), id)
                }
                return YtProbe(title, true, entries, Formats.playlistPresets())
            }
            val u = str(v, "webpage_url", "original_url").ifEmpty { url }
            val entry = YtEntry(u, title, str(v, "artist", "channel", "uploader"), str(v, "id"))
            return YtProbe(title, false, listOf(entry), Formats.videoChoices(v))
        }
    }
}
