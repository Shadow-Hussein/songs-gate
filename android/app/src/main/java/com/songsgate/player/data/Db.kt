package com.songsgate.player.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import com.songsgate.player.sync.Merge
import org.json.JSONArray
import java.util.UUID

/** The phone's library database. Same tables as the Windows app (docs/sync-protocol.md). */
class Db(context: Context) : SQLiteOpenHelper(context, "library.db", null, 1) {

    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE IF NOT EXISTS meta(key TEXT PRIMARY KEY, value TEXT NOT NULL)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS tracks(
                id TEXT PRIMARY KEY, file_name TEXT NOT NULL, title TEXT NOT NULL,
                artist TEXT NOT NULL DEFAULT '', album TEXT NOT NULL DEFAULT '',
                duration_ms INTEGER NOT NULL DEFAULT 0, size INTEGER NOT NULL DEFAULT 0,
                added_at INTEGER NOT NULL, updated_at INTEGER NOT NULL, updated_by TEXT NOT NULL,
                deleted INTEGER NOT NULL DEFAULT 0, path TEXT, seq INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS tracks_seq ON tracks(seq)")
        db.execSQL(
            """CREATE TABLE IF NOT EXISTS playlists(
                id TEXT PRIMARY KEY, name TEXT NOT NULL, track_ids TEXT NOT NULL DEFAULT '[]',
                source_url TEXT NOT NULL DEFAULT '', updated_at INTEGER NOT NULL,
                updated_by TEXT NOT NULL, deleted INTEGER NOT NULL DEFAULT 0,
                seq INTEGER NOT NULL DEFAULT 0)"""
        )
        db.execSQL("CREATE INDEX IF NOT EXISTS playlists_seq ON playlists(seq)")
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {}

    val deviceId: String by lazy {
        meta("device_id") ?: UUID.randomUUID().toString().also { setMeta("device_id", it) }
    }

    // ---------- meta ----------

    @Synchronized
    fun meta(key: String): String? =
        readableDatabase.rawQuery("SELECT value FROM meta WHERE key = ?", arrayOf(key)).use {
            if (it.moveToFirst()) it.getString(0) else null
        }

    /** Every meta value whose key starts with [prefix], by key. */
    @Synchronized
    fun metaWithPrefix(prefix: String): Map<String, String> =
        readableDatabase.rawQuery(
            "SELECT key, value FROM meta WHERE substr(key, 1, ?) = ?", arrayOf(prefix.length.toString(), prefix),
        ).use {
            buildMap { while (it.moveToNext()) put(it.getString(0), it.getString(1)) }
        }

    @Synchronized
    fun setMeta(key: String, value: String?) {
        if (value == null) {
            writableDatabase.delete("meta", "key = ?", arrayOf(key))
        } else {
            writableDatabase.insertWithOnConflict(
                "meta", null,
                ContentValues().apply { put("key", key); put("value", value) },
                SQLiteDatabase.CONFLICT_REPLACE,
            )
        }
    }

    private fun metaLong(key: String) = meta(key)?.toLongOrNull() ?: 0L

    @Synchronized
    private fun stamp(): Long {
        val v = Merge.stamp(metaLong("clock_last"), System.currentTimeMillis())
        setMeta("clock_last", v.toString())
        return v
    }

    @Synchronized
    private fun observe(remote: Long) {
        if (remote > metaLong("clock_last")) setMeta("clock_last", remote.toString())
    }

    @Synchronized
    private fun nextSeq(): Long {
        val v = metaLong("seq") + 1
        setMeta("seq", v.toString())
        return v
    }

    // ---------- tracks ----------

    private val trackCols =
        "id, file_name, title, artist, album, duration_ms, size, added_at, updated_at, updated_by, deleted, path, seq"

    private fun Cursor.toTrackRow() = TrackRow(
        Track(
            id = getString(0), fileName = getString(1), title = getString(2), artist = getString(3),
            album = getString(4), durationMs = getLong(5), size = getLong(6), addedAt = getLong(7),
            updatedAt = getLong(8), updatedBy = getString(9), deleted = getInt(10) != 0,
        ),
        if (isNull(11)) null else getString(11),
    )

    @Synchronized
    fun tracks(): List<TrackRow> =
        readableDatabase.rawQuery(
            "SELECT $trackCols FROM tracks WHERE deleted = 0 ORDER BY title COLLATE NOCASE", null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.toTrackRow()) } }

    @Synchronized
    fun track(id: String): TrackRow? =
        readableDatabase.rawQuery("SELECT $trackCols FROM tracks WHERE id = ?", arrayOf(id)).use {
            if (it.moveToFirst()) it.toTrackRow() else null
        }

    private fun writeTrack(t: Track, path: String?, seq: Long) {
        writableDatabase.insertWithOnConflict(
            "tracks", null,
            ContentValues().apply {
                put("id", t.id); put("file_name", t.fileName); put("title", t.title)
                put("artist", t.artist); put("album", t.album); put("duration_ms", t.durationMs)
                put("size", t.size); put("added_at", t.addedAt); put("updated_at", t.updatedAt)
                put("updated_by", t.updatedBy); put("deleted", if (t.deleted) 1 else 0)
                put("path", path); put("seq", seq)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /** Records a file this phone now has. Returns false if the track was already here. */
    @Synchronized
    fun addLocalTrack(t: Track, path: String): Boolean {
        val existing = track(t.id)
        if (existing != null && !existing.track.deleted) {
            if (existing.path != null) return false
            setTrackPath(t.id, path)
            return true
        }
        val stamped = t.copy(
            updatedAt = stamp(), updatedBy = deviceId, deleted = false,
            addedAt = if (t.addedAt == 0L) System.currentTimeMillis() else t.addedAt,
        )
        writeTrack(stamped, path, nextSeq())
        return true
    }

    @Synchronized
    fun setTrackPath(id: String, path: String?) {
        writableDatabase.update("tracks", ContentValues().apply { put("path", path) }, "id = ?", arrayOf(id))
    }

    /** Tombstones the track and removes it from playlists. Returns its file path, if any. */
    @Synchronized
    fun deleteTrack(id: String): String? {
        val row = track(id) ?: return null
        val db = writableDatabase
        db.beginTransaction()
        try {
            writeTrack(row.track.copy(deleted = true, updatedAt = stamp(), updatedBy = deviceId), null, nextSeq())
            for (p in playlists()) {
                if (id in p.trackIds) savePlaylist(p.copy(trackIds = p.trackIds.filter { it != id }))
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return row.path
    }

    @Synchronized
    fun missingTracks(): List<Track> =
        readableDatabase.rawQuery("SELECT $trackCols FROM tracks WHERE deleted = 0 AND path IS NULL", null)
            .use { c -> buildList { while (c.moveToNext()) add(c.toTrackRow().track) } }

    @Synchronized
    fun knownPaths(): List<Pair<String, String>> =
        readableDatabase.rawQuery("SELECT id, path FROM tracks WHERE path IS NOT NULL", null)
            .use { c -> buildList { while (c.moveToNext()) add(c.getString(0) to c.getString(1)) } }

    // ---------- playlists ----------

    private val playlistCols = "id, name, track_ids, source_url, updated_at, updated_by, deleted"

    private fun Cursor.toPlaylist(): Playlist {
        val arr = runCatching { JSONArray(getString(2)) }.getOrDefault(JSONArray())
        return Playlist(
            id = getString(0), name = getString(1), trackIds = List(arr.length()) { arr.getString(it) },
            sourceUrl = getString(3), updatedAt = getLong(4), updatedBy = getString(5), deleted = getInt(6) != 0,
        )
    }

    @Synchronized
    fun playlists(): List<Playlist> =
        readableDatabase.rawQuery(
            "SELECT $playlistCols FROM playlists WHERE deleted = 0 ORDER BY name COLLATE NOCASE", null,
        ).use { c -> buildList { while (c.moveToNext()) add(c.toPlaylist()) } }

    @Synchronized
    fun playlist(id: String): Playlist? =
        readableDatabase.rawQuery("SELECT $playlistCols FROM playlists WHERE id = ?", arrayOf(id)).use {
            if (it.moveToFirst()) it.toPlaylist() else null
        }

    @Synchronized
    fun playlistBySource(url: String): Playlist? =
        readableDatabase.rawQuery(
            "SELECT $playlistCols FROM playlists WHERE deleted = 0 AND source_url = ?", arrayOf(url),
        ).use { if (it.moveToFirst()) it.toPlaylist() else null }

    private fun writePlaylist(p: Playlist, seq: Long) {
        writableDatabase.insertWithOnConflict(
            "playlists", null,
            ContentValues().apply {
                put("id", p.id); put("name", p.name); put("track_ids", JSONArray(p.trackIds).toString())
                put("source_url", p.sourceUrl); put("updated_at", p.updatedAt); put("updated_by", p.updatedBy)
                put("deleted", if (p.deleted) 1 else 0); put("seq", seq)
            },
            SQLiteDatabase.CONFLICT_REPLACE,
        )
    }

    /** Stamps and stores a local change. */
    @Synchronized
    fun savePlaylist(p: Playlist): Playlist {
        val stamped = p.copy(updatedAt = stamp(), updatedBy = deviceId)
        writePlaylist(stamped, nextSeq())
        return stamped
    }

    fun createPlaylist(name: String, sourceUrl: String = ""): Playlist =
        savePlaylist(Playlist(id = UUID.randomUUID().toString(), name = name, sourceUrl = sourceUrl))

    /** Applies `f` to a live playlist; `f` returns null to leave it unchanged. */
    @Synchronized
    fun editPlaylist(id: String, f: (Playlist) -> Playlist?) {
        val p = playlist(id)?.takeIf { !it.deleted } ?: return
        f(p)?.let { savePlaylist(it) }
    }

    fun deletePlaylist(id: String) = editPlaylist(id) { it.copy(deleted = true, trackIds = emptyList()) }

    // ---------- sync ----------

    @Synchronized
    fun localChanges(sinceSeq: Long): Pair<Long, ChangeSet> {
        var max = sinceSeq
        val tracks = readableDatabase.rawQuery(
            "SELECT $trackCols FROM tracks WHERE seq > ? ORDER BY seq", arrayOf(sinceSeq.toString()),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(c.toTrackRow().track); max = maxOf(max, c.getLong(12))
                }
            }
        }
        val playlists = readableDatabase.rawQuery(
            "SELECT $playlistCols, seq FROM playlists WHERE seq > ? ORDER BY seq", arrayOf(sinceSeq.toString()),
        ).use { c ->
            buildList {
                while (c.moveToNext()) {
                    add(c.toPlaylist()); max = maxOf(max, c.getLong(7))
                }
            }
        }
        return max to ChangeSet(tracks, playlists)
    }

    data class Applied(val count: Int, val removedPaths: List<String>)

    /** Merges hub records. Applied records get seq 0: they came from the hub and are never pushed back. */
    @Synchronized
    fun applyRemote(changes: ChangeSet): Applied {
        var count = 0
        val removed = mutableListOf<String>()
        val db = writableDatabase
        db.beginTransaction()
        try {
            for (r in changes.tracks) {
                observe(r.updatedAt)
                val local = track(r.id)
                if (!Merge.shouldApply(local?.track?.updatedAt, local?.track?.updatedBy, r.updatedAt, r.updatedBy)) continue
                var path = local?.path
                if (r.deleted && path != null) {
                    removed += path
                    path = null
                }
                writeTrack(r, path, 0)
                count++
            }
            for (r in changes.playlists) {
                observe(r.updatedAt)
                val local = playlist(r.id)
                if (!Merge.shouldApply(local?.updatedAt, local?.updatedBy, r.updatedAt, r.updatedBy)) continue
                writePlaylist(r, 0)
                count++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        return Applied(count, removed)
    }
}
