package com.songsgate.player.data

import org.json.JSONArray
import org.json.JSONObject

/** A synced track. `id` is the lowercase hex SHA-256 of the file (see docs/sync-protocol.md). */
data class Track(
    val id: String,
    val fileName: String,
    val title: String,
    val artist: String = "",
    val album: String = "",
    val durationMs: Long = 0,
    val size: Long = 0,
    val addedAt: Long = 0,
    val updatedAt: Long = 0,
    val updatedBy: String = "",
    val deleted: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("file_name", fileName)
        .put("title", title)
        .put("artist", artist)
        .put("album", album)
        .put("duration_ms", durationMs)
        .put("size", size)
        .put("added_at", addedAt)
        .put("updated_at", updatedAt)
        .put("updated_by", updatedBy)
        .put("deleted", deleted)

    companion object {
        fun fromJson(o: JSONObject) = Track(
            id = o.getString("id"),
            fileName = o.optString("file_name", "track"),
            title = o.optString("title", ""),
            artist = o.optString("artist", ""),
            album = o.optString("album", ""),
            durationMs = o.optLong("duration_ms", 0),
            size = o.optLong("size", 0),
            addedAt = o.optLong("added_at", 0),
            updatedAt = o.getLong("updated_at"),
            updatedBy = o.getString("updated_by"),
            deleted = o.optBoolean("deleted", false),
        )
    }
}

/** A track plus where its file is on this phone (null = not downloaded yet). */
data class TrackRow(val track: Track, val path: String?)

data class Playlist(
    val id: String,
    val name: String,
    val trackIds: List<String> = emptyList(),
    val sourceUrl: String = "",
    val updatedAt: Long = 0,
    val updatedBy: String = "",
    val deleted: Boolean = false,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("id", id)
        .put("name", name)
        .put("track_ids", JSONArray(trackIds))
        .put("source_url", sourceUrl)
        .put("updated_at", updatedAt)
        .put("updated_by", updatedBy)
        .put("deleted", deleted)

    companion object {
        fun fromJson(o: JSONObject): Playlist {
            val arr = o.optJSONArray("track_ids") ?: JSONArray()
            return Playlist(
                id = o.getString("id"),
                name = o.optString("name", ""),
                trackIds = List(arr.length()) { arr.getString(it) },
                sourceUrl = o.optString("source_url", ""),
                updatedAt = o.getLong("updated_at"),
                updatedBy = o.getString("updated_by"),
                deleted = o.optBoolean("deleted", false),
            )
        }
    }
}

data class ChangeSet(val tracks: List<Track> = emptyList(), val playlists: List<Playlist> = emptyList()) {
    fun isEmpty() = tracks.isEmpty() && playlists.isEmpty()

    fun toJson(): JSONObject = JSONObject()
        .put("tracks", JSONArray(tracks.map { it.toJson() }))
        .put("playlists", JSONArray(playlists.map { it.toJson() }))

    companion object {
        fun fromJson(o: JSONObject): ChangeSet {
            val t = o.optJSONArray("tracks") ?: JSONArray()
            val p = o.optJSONArray("playlists") ?: JSONArray()
            return ChangeSet(
                List(t.length()) { Track.fromJson(t.getJSONObject(it)) },
                List(p.length()) { Playlist.fromJson(p.getJSONObject(it)) },
            )
        }
    }
}
