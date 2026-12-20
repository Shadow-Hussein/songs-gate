package com.songsgate.player.yt

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import kotlin.math.roundToLong

/**
 * One way to save a video: what to pass to yt-dlp and what comes out.
 * The Windows app does the same in songsgate-core/src/youtube.rs; both run docs/test-vectors/youtube.json.
 */
data class Choice(
    val label: String,
    val video: Boolean,
    /** The extension of the saved file. */
    val ext: String,
    /** Bytes, when yt-dlp knows or it can be worked out from the bitrate. */
    val size: Long?,
    /** The size is an estimate. */
    val approx: Boolean,
    /** yt-dlp's `-f` value. */
    val format: String,
    val args: List<String> = emptyList(),
    val needsFfmpeg: Boolean = false,
) {
    fun sizeText(): String = when {
        size == null -> "size varies"
        approx -> "≈ ${Formats.size(size)}"
        else -> Formats.size(size)
    }
}

/** A video found by a search. [info] is views and length, e.g. "1.5M views · 3:33". */
data class YtHit(
    val id: String,
    val url: String,
    val title: String,
    val channel: String,
    val info: String,
    val thumbnail: String,
    val views: Long? = null,
    val duration: Double? = null,
) {
    /** Adds what a details lookup found, keeping what the search already had. */
    fun withDetails(d: YtDetails): YtHit {
        val v = d.views ?: views
        val len = d.duration ?: duration
        return copy(channel = d.channel.ifEmpty { channel }, views = v, duration = len, info = Formats.info(v, len))
    }
}

/** What a details lookup found about one video. */
data class YtDetails(val id: String, val channel: String, val views: Long?, val duration: Double?)

object Formats {
    private val MP3_RATES = listOf(320L, 192L, 128L)
    private val PRESET_HEIGHTS = listOf(1080, 720, 480, 360)

    /** Best audio as m4a: what downloads use when no choice was made, since m4a plays on both devices. */
    val defaultAudio = Choice("M4A · best quality", false, "m4a", null, false, "bestaudio[ext=m4a]/bestaudio/best")

    private fun mp3(kbps: Long, duration: Double?) = Choice(
        "MP3 · $kbps kbps", false, "mp3", duration?.let { (kbps * 125.0 * it).roundToLong() }, true, "bestaudio",
        listOf("-x", "--audio-format", "mp3", "--audio-quality", "${kbps}K"), needsFfmpeg = true,
    )

    /** Choices without sizes, for a whole playlist. */
    fun playlistPresets(): List<Choice> = buildList {
        add(defaultAudio)
        MP3_RATES.forEach { add(mp3(it, null)) }
        add(Choice("Opus · best quality", false, "webm", null, false, "bestaudio[acodec=opus]/bestaudio"))
        PRESET_HEIGHTS.forEach { h ->
            add(Choice(
                "MP4 · up to ${h}p", true, "mp4", null, false,
                "bv*[ext=mp4][vcodec^=avc1][height<=$h]+ba[ext=m4a]/b[ext=mp4][height<=$h]/b[height<=$h]",
                listOf("--merge-output-format", "mp4"), needsFfmpeg = true,
            ))
        }
        listOf(1080, 720).forEach { h ->
            add(Choice(
                "WebM · up to ${h}p", true, "webm", null, false,
                "bv*[ext=webm][height<=$h]+ba[ext=webm]/b[ext=webm][height<=$h]/b[height<=$h]",
                listOf("--merge-output-format", "webm"), needsFfmpeg = true,
            ))
        }
    }

    private fun JSONObject.s(k: String): String = optString(k, "").takeIf { it != "null" } ?: ""
    private fun JSONObject.num(k: String): Double? = if (has(k) && !isNull(k)) optDouble(k).takeIf { !it.isNaN() } else null
    private fun has(f: JSONObject, k: String) = f.s(k).let { it.isNotEmpty() && it != "none" }

    private data class Size(val bytes: Long, val approx: Boolean)

    private fun sizeOf(f: JSONObject, duration: Double?): Size? {
        f.num("filesize")?.takeIf { it > 0 }?.let { return Size(it.toLong(), false) }
        f.num("filesize_approx")?.takeIf { it > 0 }?.let { return Size(it.toLong(), true) }
        val kbps = f.num("tbr") ?: f.num("abr") ?: return null
        return Size((kbps * 125.0 * (duration ?: return null)).roundToLong(), true)
    }

    private fun add(a: Size?, b: Size?) = if (a != null && b != null) Size(a.bytes + b.bytes, a.approx || b.approx) else null

    private fun rank(f: JSONObject, duration: Double?): Double =
        (f.num("abr") ?: f.num("tbr") ?: 0.0) * 1e9 + (sizeOf(f, duration)?.bytes?.toDouble() ?: 0.0) / 1e6

    private fun abr(f: JSONObject) = Math.round(f.num("abr") ?: 0.0)

    /** Audio-only formats with the given codec, best first, one per bitrate. */
    private fun audioFormats(formats: List<JSONObject>, codec: String, duration: Double?): List<JSONObject> =
        formats.filter { !has(it, "vcodec") && it.s("acodec").startsWith(codec) && "drc" !in it.s("format_id") }
            .sortedByDescending { rank(it, duration) }
            .distinctBy { abr(it) }

    private fun videoChoices(
        formats: List<JSONObject>, duration: Double?, ext: String, name: String, codecs: List<String>, audio: JSONObject?,
    ): List<Choice> {
        val candidates = formats.filter { f ->
            f.s("ext") == ext && codecs.any { f.s("vcodec").startsWith(it) } && f.num("height") != null
        }
        val heights = candidates.map { it.num("height")!!.toLong() }.distinct().sortedDescending()
        return heights.mapNotNull { h ->
            val at = candidates.filter { it.num("height")!!.toLong() == h }
            // A format with sound needs no merging, so it works without ffmpeg.
            at.filter { has(it, "acodec") }.maxByOrNull { rank(it, duration) }?.let { f ->
                val size = sizeOf(f, duration)
                return@mapNotNull Choice("$name · ${h}p", true, ext, size?.bytes, size?.approx == true, f.s("format_id"))
            }
            val f = at.maxByOrNull { rank(it, duration) } ?: return@mapNotNull null
            val (fmt, size) = if (audio != null) {
                "${f.s("format_id")}+${audio.s("format_id")}" to add(sizeOf(f, duration), sizeOf(audio, duration))
            } else {
                "${f.s("format_id")}+bestaudio" to null
            }
            Choice(
                "$name · ${h}p", true, ext, size?.bytes, size?.approx == true, fmt,
                listOf("--merge-output-format", ext), needsFfmpeg = true,
            )
        }
    }

    /** The file types and qualities offered for one video, from `yt-dlp -J`: audio first, then video. */
    fun videoChoices(v: JSONObject): List<Choice> {
        val duration = v.num("duration")
        val arr = v.optJSONArray("formats") ?: JSONArray()
        val formats = (0 until arr.length()).map { arr.getJSONObject(it) }.filter { f ->
            val p = f.s("protocol")
            !p.startsWith("m3u8") && p != "mhtml" && f.s("format_id").isNotEmpty()
        }
        if (formats.isEmpty()) return listOf(defaultAudio)
        val m4a = audioFormats(formats, "mp4a", duration)
        val opus = audioFormats(formats, "opus", duration)
        fun audioChoice(f: JSONObject, name: String): Choice {
            val size = sizeOf(f, duration)
            return Choice("$name · ${abr(f)} kbps", false, f.s("ext"), size?.bytes, size?.approx == true, f.s("format_id"))
        }
        return buildList {
            m4a.forEach { add(audioChoice(it, "M4A")) }
            MP3_RATES.forEach { add(mp3(it, duration)) }
            opus.forEach { add(audioChoice(it, "Opus")) }
            addAll(videoChoices(formats, duration, "mp4", "MP4", listOf("avc1"), m4a.firstOrNull()))
            addAll(videoChoices(formats, duration, "webm", "WebM", listOf("vp9", "vp09"), opus.firstOrNull()))
        }
    }

    /**
     * What `yt-dlp -O` prints per video to fill in a search result or a recommendation: flat
     * searches no longer carry the channel or the views, and YouTube Music mixes not even the length.
     */
    const val DETAILS_TEMPLATE = "%(id)s\t%(channel,uploader|)s\t%(view_count|)s\t%(duration|)s"

    /** The details in one line printed with [DETAILS_TEMPLATE]. */
    fun parseDetails(line: String): YtDetails? {
        val p = line.trimEnd('\r', '\n').split('\t')
        if (p.size < 3) return null
        val id = p[0].trim()
        if (id.isEmpty()) return null
        fun na(s: String) = s.trim().takeIf { it != "NA" } ?: ""
        return YtDetails(id, na(p[1]), p[2].trim().toLongOrNull(), p.getOrElse(3) { "" }.trim().toDoubleOrNull())
    }

    /**
     * Songs from the recommendations mix ([Account.RECOMMENDED_FEED]). yt-dlp gives each one a
     * music.youtube.com/shorts/ link although they are full songs, so they get a normal watch link.
     */
    fun parseRecommended(v: JSONObject): List<YtHit> = parseSearch(v).map {
        it.copy(url = "https://www.youtube.com/watch?v=${it.id}", thumbnail = thumbnailUrl(it.id))
    }

    fun info(viewCount: Long?, seconds: Double?): String = listOfNotNull(
        viewCount?.let { views(it) },
        seconds?.takeIf { it > 0 }?.let { duration(it) },
    ).joinToString(" · ")

    /** What the playlists page shows instead of an owner on the user's own playlists. */
    private const val OWN_PLAYLIST_MARK = "View full playlist"

    /** Saved Shorts: clips, not songs. */
    private const val SAVED_SHORTS = "YS"

    /**
     * The user's playlists from `yt-dlp -J --flat-playlist` of [Account.ACCOUNT_PLAYLISTS], after
     * Liked music. Each is a [YtHit] whose channel is the owner, or "Yours".
     */
    fun parseAccountPlaylists(v: JSONObject): List<YtHit> {
        val liked = YtHit("LM", Account.LIKED_MUSIC_URL, "Liked music", "YouTube Music", "", "")
        val arr = v.optJSONArray("entries") ?: JSONArray()
        val found = (0 until arr.length()).mapNotNull { i ->
            val e = arr.getJSONObject(i)
            val id = e.s("id")
            val url = e.s("url")
            if (id.isEmpty() || id == SAVED_SHORTS || "list=" !in url) return@mapNotNull null
            val owner = e.s("channel")
            // The largest thumbnail is listed last.
            val thumbnail = e.optJSONArray("thumbnails")?.let { t -> if (t.length() > 0) t.getJSONObject(t.length() - 1).s("url") else null } ?: ""
            YtHit(id, url, e.s("title").ifEmpty { "Untitled" }, if (owner.isEmpty() || owner == OWN_PLAYLIST_MARK) "Yours" else owner, "", thumbnail)
        }
        return listOf(liked) + found
    }

    /** Videos from `yt-dlp -J --flat-playlist "ytsearchN:…"`. */
    /** The video id of a downloaded file, from the "[id]" that ends its name. */
    fun fileVideoId(fileName: String): String? {
        val stem = fileName.substringBeforeLast('.')
        if (!stem.endsWith(']') || '[' !in stem) return null
        val id = stem.substring(stem.lastIndexOf('[') + 1, stem.length - 1)
        return id.takeIf { it.length == 11 && it.all { c -> c.isLetterOrDigit() && c.code < 128 || c == '-' || c == '_' } }
    }

    /** A medium-size thumbnail of a video, for downloads saved without cover art. */
    fun thumbnailUrl(videoId: String) = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"

    /** The video's largest thumbnail, for the lock screen; missing for videos never shown in HD. */
    fun largeThumbnailUrl(videoId: String) = "https://i.ytimg.com/vi/$videoId/maxresdefault.jpg"

    fun parseSearch(v: JSONObject): List<YtHit> {
        val arr = v.optJSONArray("entries") ?: return emptyList()
        return (0 until arr.length()).mapNotNull { i ->
            val e = arr.getJSONObject(i)
            val id = e.s("id")
            val title = e.s("title")
            val rawUrl = e.s("url")
            if (id.isEmpty() || title == "[Private video]" || title == "[Deleted video]") return@mapNotNull null
            // Searches can also return channels and playlists.
            if (e.s("ie_key") == "YoutubeTab" || "/channel/" in rawUrl || "/playlist" in rawUrl) return@mapNotNull null
            val url = if (rawUrl.startsWith("http")) rawUrl else "https://www.youtube.com/watch?v=$id"
            val thumbnail = if (id.length == 11 && "youtube.com/" in url) {
                // A small JPEG that always exists; the listed ones are often WebP.
                "https://i.ytimg.com/vi/$id/mqdefault.jpg"
            } else {
                e.optJSONArray("thumbnails")?.let { t -> if (t.length() > 0) t.getJSONObject(t.length() - 1).s("url") else null } ?: ""
            }
            val views = e.num("view_count")?.toLong()
            val duration = e.num("duration")
            val channel = e.s("channel").ifEmpty { e.s("uploader") }
            YtHit(id, url, title.ifEmpty { "Untitled" }, channel, info(views, duration), thumbnail, views, duration)
        }
    }

    fun size(bytes: Long): String {
        val mb = 1024.0 * 1024.0
        return when {
            bytes < mb -> String.format(Locale.ROOT, "%.0f KB", bytes / 1024.0)
            bytes < 1024 * mb -> String.format(Locale.ROOT, "%.1f MB", bytes / mb)
            else -> String.format(Locale.ROOT, "%.2f GB", bytes / (1024 * mb))
        }
    }

    /** "1 view", "999 views", "1.2K views", "12K views", "1.5M views". Rounds down, like YouTube. */
    fun views(n: Long): String {
        if (n == 1L) return "1 view"
        val (unit, suffix) = when {
            n < 1_000 -> return "$n views"
            n < 1_000_000 -> 1_000L to "K"
            n < 1_000_000_000 -> 1_000_000L to "M"
            else -> 1_000_000_000L to "B"
        }
        val tenths = n * 10 / unit
        return if (tenths < 100 && tenths % 10 != 0L) "${tenths / 10}.${tenths % 10}$suffix views" else "${tenths / 10}$suffix views"
    }

    fun duration(secs: Double): String {
        val s = Math.round(secs)
        return if (s >= 3600) String.format(Locale.ROOT, "%d:%02d:%02d", s / 3600, (s / 60) % 60, s % 60)
        else String.format(Locale.ROOT, "%d:%02d", s / 60, s % 60)
    }
}
