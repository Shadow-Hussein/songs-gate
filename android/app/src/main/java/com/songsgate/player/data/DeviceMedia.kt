package com.songsgate.player.data

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import java.io.File

/** An audio or video file somewhere on the phone, from Android's media list. */
data class DeviceFile(
    val uri: Uri,
    val name: String,
    val title: String,
    val artist: String,
    val durationMs: Long,
    val size: Long,
    /** The folder it is in, e.g. "Download" or "WhatsApp/Media". */
    val folder: String,
    val path: String,
    val video: Boolean,
)

/** Finds songs and videos stored anywhere on the phone, so they can be copied into the library. */
object DeviceMedia {
    fun permissions(): Array<String> =
        if (Build.VERSION.SDK_INT >= 33) arrayOf(Manifest.permission.READ_MEDIA_AUDIO, Manifest.permission.READ_MEDIA_VIDEO)
        else arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)

    /** Either kind is enough: with only one, or limited access to videos, the list shows what is allowed. */
    fun hasPermission(context: Context): Boolean =
        permissions().any { context.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED } ||
            (Build.VERSION.SDK_INT >= 30 && Library.hasStorageAccess(context))

    fun list(context: Context): List<DeviceFile> {
        val audio = if (Build.VERSION.SDK_INT >= 29) MediaStore.Audio.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Audio.Media.EXTERNAL_CONTENT_URI
        val video = if (Build.VERSION.SDK_INT >= 29) MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL)
        else MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        return (query(context, audio, false) + query(context, video, true)).sortedBy { it.title.lowercase() }
    }

    // Column names as strings: some constants only exist on newer Android versions, the columns on all.
    private fun query(context: Context, collection: Uri, video: Boolean): List<DeviceFile> {
        val cols = arrayOf("_id", "_display_name", "title", "artist", "duration", "_size", "_data")
        val out = mutableListOf<DeviceFile>()
        runCatching {
            context.contentResolver.query(collection, cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    val name = c.getString(1) ?: continue
                    if (!Library.isMedia(name)) continue
                    val path = c.getString(6) ?: ""
                    out += DeviceFile(
                        uri = ContentUris.withAppendedId(collection, c.getLong(0)),
                        name = name,
                        title = c.getString(2)?.takeIf { it.isNotBlank() } ?: name.substringBeforeLast('.'),
                        artist = c.getString(3)?.takeIf { it != "<unknown>" } ?: "",
                        durationMs = c.getLong(4),
                        size = c.getLong(5),
                        folder = File(path).parentFile?.let { folderLabel(it) } ?: "",
                        path = path,
                        video = video,
                    )
                }
            }
        }
        return out
    }

    /** A folder as people know it: the part after the storage root. */
    private fun folderLabel(dir: File): String {
        val p = dir.absolutePath
        val m = Regex("^/storage/(emulated/\\d+|[^/]+)/?").find(p) ?: return p
        return p.substring(m.range.last + 1).ifEmpty { "Phone storage" }
    }
}
