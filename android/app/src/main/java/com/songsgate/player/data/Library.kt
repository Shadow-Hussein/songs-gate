package com.songsgate.player.data

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Environment
import android.provider.OpenableColumns
import com.songsgate.player.sync.SyncStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.security.MessageDigest

/** The phone's songs and playlists: files in the app's music folder plus the database. */
class Library(private val context: Context, val db: Db) : SyncStore {

    val dir: File = File(
        context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: File(context.filesDir, "music"),
        "SongsGate",
    ).apply { mkdirs() }

    private val partDir = File(context.cacheDir, "parts").apply { mkdirs() }

    private val _tracks = MutableStateFlow<List<TrackRow>>(emptyList())
    val tracks: StateFlow<List<TrackRow>> = _tracks
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists

    fun refresh() {
        _tracks.value = db.tracks()
        _playlists.value = db.playlists()
    }

    data class Meta(val title: String, val artist: String = "", val album: String = "", val durationMs: Long = 0)

    // ---------- files ----------

    /** Matches the database with the folder: tracks whose file vanished become "not downloaded". */
    suspend fun rescan() = withContext(Dispatchers.IO) {
        val known = mutableSetOf<String>()
        for ((id, path) in db.knownPaths()) {
            if (File(path).exists()) known += File(path).absolutePath else db.setTrackPath(id, null)
        }
        dir.listFiles()?.filter { it.isFile && it.absolutePath !in known && isMedia(it.name) }?.forEach { f ->
            runCatching {
                val (id, size) = hashFile(f)
                db.addLocalTrack(trackFor(id, f, size, readMeta(f)), f.absolutePath)
            }
        }
        refresh()
    }

    data class ImportReport(val added: Int, val duplicates: Int, val failed: Int)

    /** Copies picked files into the library. */
    suspend fun importUris(uris: List<Uri>): ImportReport = withContext(Dispatchers.IO) {
        var added = 0; var dupes = 0; var failed = 0
        for (uri in uris) {
            try {
                val name = displayName(uri) ?: "track"
                val tmp = File(partDir, "import-${System.nanoTime()}.part")
                val (id, size) = context.contentResolver.openInputStream(uri)!!.use { copyHashing(it, tmp) }
                if (addFile(id, size, tmp, name, null)) added++ else dupes++
            } catch (e: Exception) {
                failed++
            }
        }
        refresh()
        ImportReport(added, dupes, failed)
    }

    /** Moves a finished file (e.g. a YouTube download) into the library. Returns the track id. */
    fun importFile(src: File, meta: Meta?): String {
        val (id, size) = hashFile(src)
        addFile(id, size, src, src.name, meta)
        refresh()
        return id
    }

    /** Puts `tmp` into the library under `name` unless the track is already here. */
    private fun addFile(id: String, size: Long, tmp: File, name: String, meta: Meta?): Boolean {
        val existing = db.track(id)
        if (existing != null && !existing.track.deleted && existing.path?.let { File(it).exists() } == true) {
            tmp.delete()
            return false
        }
        val dest = uniqueFile(dir, name)
        moveFile(tmp, dest)
        val m = meta ?: readMeta(dest)
        db.addLocalTrack(trackFor(id, dest, size, m), dest.absolutePath)
        return true
    }

    private fun trackFor(id: String, f: File, size: Long, m: Meta) = Track(
        id = id, fileName = f.name, title = m.title, artist = m.artist, album = m.album,
        durationMs = m.durationMs, size = size,
    )

    fun readMeta(f: File): Meta {
        val fallback = f.nameWithoutExtension
        return runCatching {
            val r = MediaMetadataRetriever()
            try {
                r.setDataSource(f.absolutePath)
                Meta(
                    title = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)?.trim()
                        ?.takeIf { it.isNotEmpty() } ?: fallback,
                    artist = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)?.trim() ?: "",
                    album = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)?.trim() ?: "",
                    durationMs = r.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0,
                )
            } finally {
                r.release()
            }
        }.getOrDefault(Meta(fallback))
    }

    private fun displayName(uri: Uri): String? =
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    // ---------- edits ----------

    fun deleteTrack(id: String) {
        db.deleteTrack(id)?.let { File(it).delete() }
        refresh()
    }

    fun createPlaylist(name: String): Playlist = db.createPlaylist(name.trim()).also { refresh() }

    fun renamePlaylist(id: String, name: String) {
        db.editPlaylist(id) { it.copy(name = name.trim()) }
        refresh()
    }

    fun deletePlaylist(id: String) {
        db.deletePlaylist(id)
        refresh()
    }

    /** Returns false if the track was already in the playlist. */
    fun addToPlaylist(playlistId: String, trackId: String): Boolean {
        var added = false
        db.editPlaylist(playlistId) { p ->
            if (trackId in p.trackIds) null else p.copy(trackIds = p.trackIds + trackId).also { added = true }
        }
        refresh()
        return added
    }

    fun removeFromPlaylist(playlistId: String, index: Int) {
        db.editPlaylist(playlistId) { p ->
            if (index !in p.trackIds.indices) null
            else p.copy(trackIds = p.trackIds.toMutableList().apply { removeAt(index) })
        }
        refresh()
    }

    fun movePlaylistItem(playlistId: String, from: Int, to: Int) {
        db.editPlaylist(playlistId) { p ->
            if (from !in p.trackIds.indices || to !in p.trackIds.indices) null
            else p.copy(trackIds = p.trackIds.toMutableList().apply { add(to, removeAt(from)) })
        }
        refresh()
    }

    // ---------- SyncStore ----------

    override val deviceId: String get() = db.deviceId
    override fun meta(key: String) = db.meta(key)
    override fun setMeta(key: String, value: String?) = db.setMeta(key, value)
    override fun localChanges(sinceSeq: Long) = db.localChanges(sinceSeq)

    override fun applyRemote(changes: ChangeSet): Int {
        val applied = db.applyRemote(changes)
        applied.removedPaths.forEach { File(it).delete() }
        if (applied.count > 0) refresh()
        return applied.count
    }

    override fun tracksMissingFile(): List<Track> = db.missingTracks()

    override fun fileFor(trackId: String): File? =
        db.track(trackId)?.path?.let { File(it) }?.takeIf { it.exists() }

    override fun partFileFor(track: Track) = File(partDir, "${track.id}.part")

    override fun completeDownload(track: Track, part: File): Boolean {
        val (id, _) = hashFile(part)
        if (id != track.id) {
            part.delete()
            return false
        }
        val dest = uniqueFile(dir, track.fileName)
        moveFile(part, dest)
        db.setTrackPath(track.id, dest.absolutePath)
        refresh()
        return true
    }

    companion object {
        val MEDIA_EXTENSIONS = setOf(
            "mp3", "m4a", "aac", "flac", "wav", "ogg", "oga", "opus", "wma", "aiff", "aif", "alac",
            "mp4", "m4v", "mkv", "webm", "mov", "avi", "wmv", "3gp",
        )

        fun isMedia(name: String) = name.substringAfterLast('.', "").lowercase() in MEDIA_EXTENSIONS

        fun hashFile(f: File): Pair<String, Long> = f.inputStream().use { hashStream(it, null) }

        fun copyHashing(input: InputStream, dest: File): Pair<String, Long> =
            dest.outputStream().use { out -> hashStream(input, out) }

        private fun hashStream(input: InputStream, out: java.io.OutputStream?): Pair<String, Long> {
            val md = MessageDigest.getInstance("SHA-256")
            val buf = ByteArray(1 shl 16)
            var size = 0L
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                md.update(buf, 0, n)
                out?.write(buf, 0, n)
                size += n
            }
            return md.digest().joinToString("") { "%02x".format(it) } to size
        }

        fun sanitize(name: String): String {
            val s = name.map { if (it.isISOControl() || it in "<>:\"/\\|?*") '_' else it }.joinToString("")
                .trim().trimEnd('.')
            return s.ifEmpty { "track" }
        }

        fun uniqueFile(dir: File, name: String): File {
            val clean = sanitize(name)
            val first = File(dir, clean)
            if (!first.exists()) return first
            val stem = clean.substringBeforeLast('.', clean)
            val ext = clean.substringAfterLast('.', "").let { if (it.isEmpty()) "" else ".$it" }
            return generateSequence(2) { it + 1 }.map { File(dir, "$stem ($it)$ext") }.first { !it.exists() }
        }

        fun moveFile(src: File, dest: File) {
            if (!src.renameTo(dest)) {
                src.copyTo(dest, overwrite = true)
                src.delete()
            }
        }
    }
}
