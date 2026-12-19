package com.songsgate.player.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.media.MediaMetadataRetriever
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.songsgate.player.sync.SyncStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.MessageDigest

/** The phone's songs and playlists: files in the library folder plus the database. */
class Library(private val context: Context, val db: Db) : SyncStore {

    /** The app's own folder: needs no permission, but other apps can't see it and uninstalling deletes it. */
    val defaultDir: File = File(
        context.getExternalFilesDir(Environment.DIRECTORY_MUSIC) ?: File(context.filesDir, "music"),
        "SongsGate",
    ).apply { mkdirs() }

    /** Where synced and downloaded songs are saved: [defaultDir] or a folder the user chose. */
    @Volatile
    var dir: File = (db.meta(KEY_DIR)?.let { File(it) } ?: defaultDir).also { it.mkdirs() }
        private set

    private val _dirPath = MutableStateFlow(dir.absolutePath)
    val dirPath: StateFlow<String> = _dirPath

    val usesOwnDir: Boolean get() = isAppPrivate(dir)

    private val partDir = File(context.cacheDir, "parts").apply { mkdirs() }

    /** Called after the user changes the library on this phone, so it can be synced soon. */
    var onLocalChange: () -> Unit = {}

    private val _tracks = MutableStateFlow<List<TrackRow>>(emptyList())
    val tracks: StateFlow<List<TrackRow>> = _tracks
    private val _playlists = MutableStateFlow<List<Playlist>>(emptyList())
    val playlists: StateFlow<List<Playlist>> = _playlists

    private val _filters = MutableStateFlow(
        db.metaWithPrefix("filter:").mapValues { SongFilter.fromJson(it.value) }
    )
    /** Each list's filter on this phone, by [SongFilter.LIBRARY_KEY] or [SongFilter.playlistKey]. */
    val filters: StateFlow<Map<String, SongFilter>> = _filters

    /** Keeps [f] as the filter of the list [key]; never synced. */
    fun setFilter(key: String, f: SongFilter) {
        db.setMeta(key, if (f == SongFilter()) null else f.toJson())
        _filters.value = if (f == SongFilter()) _filters.value - key else _filters.value + (key to f)
    }

    fun refresh() {
        _tracks.value = db.tracks()
        _playlists.value = db.playlists()
    }

    data class Meta(val title: String, val artist: String = "", val album: String = "", val durationMs: Long = 0)

    // ---------- files ----------

    private fun isAppPrivate(f: File): Boolean =
        listOfNotNull(context.getExternalFilesDir(null)?.parentFile, context.filesDir.parentFile)
            .any { f.absolutePath.startsWith(it.absolutePath) }

    /** Whether the app may read and write [f]: always for its own folder, otherwise with storage access. */
    fun hasAccess(f: File = dir): Boolean = isAppPrivate(f) || hasStorageAccess(context)

    /**
     * Saves songs in [target] from now on, or in the app's own folder when null. With [move], songs
     * already in the old folder go along. Media files already in [target] join the library.
     * Returns how many files were moved.
     */
    suspend fun changeDir(target: File?, move: Boolean): Int = withContext(Dispatchers.IO) {
        val newDir = target ?: defaultDir
        newDir.mkdirs()
        if (!newDir.isDirectory || !newDir.canWrite()) throw IOException("Can't save files in ${newDir.path}")
        val oldPrefix = dir.absolutePath + File.separator
        val newPrefix = newDir.absolutePath + File.separator
        var moved = 0
        if (move) {
            for ((id, path) in db.knownPaths()) {
                val f = File(path)
                if (!f.exists() || !f.absolutePath.startsWith(oldPrefix) || f.absolutePath.startsWith(newPrefix)) continue
                val dest = uniqueFile(newDir, f.name)
                moveFile(f, dest)
                db.setTrackPath(id, dest.absolutePath)
                announce(f)
                announce(dest)
                moved++
            }
        }
        db.setMeta(KEY_DIR, if (target == null) null else newDir.absolutePath)
        dir = newDir
        _dirPath.value = newDir.absolutePath
        rescan()
        moved
    }

    /** Lets other apps (and the phone's own media list) see a file added to or removed from a shared folder. */
    private fun announce(f: File) {
        if (!isAppPrivate(f)) MediaScannerConnection.scanFile(context, arrayOf(f.absolutePath), null, null)
    }

    /** Matches the database with the folder: tracks whose file vanished become "not downloaded". */
    suspend fun rescan() = withContext(Dispatchers.IO) {
        // Without storage access every file looks gone; leave the library alone until access is back.
        if (!hasAccess()) {
            refresh()
            return@withContext
        }
        val known = mutableSetOf<String>()
        for ((id, path) in db.knownPaths()) {
            if (File(path).exists()) known += File(path).absolutePath else db.setTrackPath(id, null)
        }
        var added = false
        mediaFiles(dir).filter { it.absolutePath !in known }.forEach { f ->
            runCatching {
                val (id, size) = hashFile(f)
                if (db.addLocalTrack(trackFor(id, f, size, readMeta(f)), f.absolutePath)) added = true
            }
        }
        refresh()
        if (added) onLocalChange()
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
        announce(dest)
        onLocalChange()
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

    fun deleteTracks(ids: Collection<String>) {
        for (id in ids) db.deleteTrack(id)?.let { File(it).delete(); announce(File(it)) }
        refresh()
        onLocalChange()
    }

    fun createPlaylist(name: String): Playlist = db.createPlaylist(name.trim()).also { refresh(); onLocalChange() }

    fun renamePlaylist(id: String, name: String) {
        db.editPlaylist(id) { it.copy(name = name.trim()) }
        refresh()
        onLocalChange()
    }

    fun deletePlaylist(id: String) {
        db.deletePlaylist(id)
        setFilter(SongFilter.playlistKey(id), SongFilter())
        refresh()
        onLocalChange()
    }

    /** Adds the songs not in the playlist yet, in order. Returns how many were added. */
    fun addToPlaylist(playlistId: String, trackIds: List<String>): Int {
        var added = 0
        db.editPlaylist(playlistId) { p ->
            val new = trackIds.distinct().filter { it !in p.trackIds }
            added = new.size
            if (new.isEmpty()) null else p.copy(trackIds = p.trackIds + new)
        }
        refresh()
        if (added > 0) onLocalChange()
        return added
    }

    /** Removes the entries at these positions in the playlist. */
    fun removeFromPlaylist(playlistId: String, positions: Set<Int>) {
        db.editPlaylist(playlistId) { p ->
            if (positions.none { it in p.trackIds.indices }) null
            else p.copy(trackIds = p.trackIds.filterIndexed { i, _ -> i !in positions })
        }
        refresh()
        onLocalChange()
    }

    /**
     * Moves the song at position `from` to position `to` (past the end means last), the songs
     * between shifting by one, as dragging it there shows.
     */
    fun movePlaylistItem(playlistId: String, from: Int, to: Int) {
        var changed = false
        db.editPlaylist(playlistId) { p ->
            PlaylistSort.moved(p.trackIds, from, to.coerceAtMost(p.trackIds.lastIndex))
                ?.takeIf { it != p.trackIds }
                ?.let { changed = true; p.copy(trackIds = it) }
        }
        if (changed) {
            refresh()
            onLocalChange()
        }
    }

    /** Rewrites the playlist's order, so it plays and syncs that way. */
    fun sortPlaylist(playlistId: String, by: SortBy) {
        val tracks = db.tracks().associate { it.track.id to it.track }
        var changed = false
        db.editPlaylist(playlistId) { p ->
            val sorted = PlaylistSort.sort(p.trackIds, tracks, by)
            changed = sorted != p.trackIds
            if (changed) p.copy(trackIds = sorted) else null
        }
        if (changed) {
            refresh()
            onLocalChange()
        }
    }

    // ---------- SyncStore ----------

    override val deviceId: String get() = db.deviceId
    override fun meta(key: String) = db.meta(key)
    override fun setMeta(key: String, value: String?) = db.setMeta(key, value)
    override fun localChanges(sinceSeq: Long) = db.localChanges(sinceSeq)

    override fun applyRemote(changes: ChangeSet): Int {
        val applied = db.applyRemote(changes)
        applied.removedPaths.forEach { File(it).delete(); announce(File(it)) }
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
        announce(dest)
        refresh()
        return true
    }

    companion object {
        private const val KEY_DIR = "library_dir"

        /** Storage access for folders outside the app's own: "All files access" on Android 11 and newer. */
        fun hasStorageAccess(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= 30) Environment.isExternalStorageManager()
            else context.checkSelfPermission(Manifest.permission.WRITE_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED

        /** The folder behind a folder picked with the system picker, when it is on the phone or an SD card. */
        fun folderFor(tree: Uri): File? {
            val docId = runCatching { DocumentsContract.getTreeDocumentId(tree) }.getOrNull() ?: return null
            if (docId.startsWith("raw:")) return File(docId.removePrefix("raw:"))
            val volume = docId.substringBefore(':', "")
            if (volume.isEmpty()) return null
            val rel = docId.substringAfter(':', "")
            val base = if (volume.equals("primary", ignoreCase = true)) Environment.getExternalStorageDirectory()
            else File("/storage/$volume")
            return if (rel.isEmpty()) base else File(base, rel)
        }

        /** Media files in [root] and its folders, skipping hidden ones and Android's app data. */
        fun mediaFiles(root: File): Sequence<File> = root.walkTopDown()
            .onEnter { it == root || (!it.name.startsWith(".") && it.name != "Android") }
            .filter { it.isFile && isMedia(it.name) }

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
