package com.songsgate.player.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.songsgate.player.data.TrackRow
import com.songsgate.player.yt.Formats
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Collections

/** Video thumbnails for search results, kept in memory while the app runs. */
object Thumbnails {
    private val client by lazy { OkHttpClient() }
    private val cache = LruCache<String, ImageBitmap>(80)

    fun cached(url: String): ImageBitmap? = cache.get(url)

    suspend fun load(url: String): ImageBitmap? = cached(url) ?: withContext(Dispatchers.IO) {
        fetch(url)?.let { BitmapFactory.decodeByteArray(it, 0, it.size)?.asImageBitmap() }?.also { cache.put(url, it) }
    }

    /** Downloads `url`; call off the main thread. */
    fun fetch(url: String): ByteArray? = runCatching {
        client.newCall(Request.Builder().url(url).build()).execute().use { r -> if (r.isSuccessful) r.body?.bytes() else null }
    }.getOrNull()
}

/**
 * Small square cover art for song lists, made once per track and kept in the cache folder.
 * Track ids are file hashes, so a cached picture never goes stale.
 */
object Covers {
    private const val SIZE = 160
    /** The lock screen and notification picture's longest side. */
    private const val LARGE = 512
    private val mem = LruCache<String, ImageBitmap>(400)
    // Tracks known to have no picture this run (no art, or offline for a YouTube thumbnail).
    private val none = Collections.synchronizedSet(HashSet<String>())
    // A few at a time, so scrolling a long list doesn't open dozens of files at once.
    private val io = Dispatchers.IO.limitedParallelism(2)

    fun cached(id: String): ImageBitmap? = mem.get(id)

    suspend fun load(context: Context, row: TrackRow): ImageBitmap? {
        val id = row.track.id
        mem.get(id)?.let { return it }
        if (id in none) return null
        return withContext(io) {
            val (bmp, known) = make(context, row)
            if (bmp == null) {
                if (known) none += id
                null
            } else bmp.asImageBitmap().also { mem.put(id, it) }
        }
    }

    /** The picture, and whether a missing one is final (false while the file hasn't synced). */
    private fun make(context: Context, row: TrackRow): Pair<Bitmap?, Boolean> {
        val dir = File(context.cacheDir, "art").apply { mkdirs() }
        val jpg = File(dir, "${row.track.id}.jpg")
        val marker = File(dir, "${row.track.id}.none")
        if (jpg.exists()) BitmapFactory.decodeFile(jpg.path)?.let { return it to true }
        if (marker.exists()) return null to true
        val file = row.path?.let(::File)?.takeIf { it.exists() }
        val embedded = file?.let { embeddedPicture(it) }
        val video = Formats.fileVideoId(row.track.fileName)
        // Downloads made on the phone have no cover art; the video's thumbnail stands in.
        val bytes = embedded ?: video?.let { Thumbnails.fetch(Formats.thumbnailUrl(it)) }
        val thumb = bytes?.let { square(it, SIZE) }
        when {
            thumb != null -> runCatching { jpg.outputStream().use { thumb.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
            // Offline: tried again next run.
            video != null -> return null to true
            file != null -> runCatching { marker.createNewFile() }
            else -> return null to false
        }
        return thumb to true
    }

    /**
     * A bigger picture for the lock screen and notification: [embedded] (the file's cover art as
     * the player read it) or the file's own, or for a YouTube download, its video's thumbnail.
     * Call off the main thread.
     */
    fun large(context: Context, row: TrackRow, embedded: ByteArray?): Bitmap? {
        embedded?.let { decode(it, LARGE) }?.let { return it }
        row.path?.let(::File)?.takeIf { it.exists() }?.let { embeddedPicture(it) }?.let { decode(it, LARGE) }?.let { return it }
        val video = Formats.fileVideoId(row.track.fileName) ?: return null
        val cached = File(File(context.cacheDir, "art").apply { mkdirs() }, "${row.track.id}.large.jpg")
        val bytes = cached.takeIf { it.exists() }?.readBytes()
            ?: (Thumbnails.fetch(Formats.largeThumbnailUrl(video)) ?: Thumbnails.fetch(Formats.thumbnailUrl(video)))
                ?.also { b -> runCatching { cached.writeBytes(b) } }
            ?: return null
        return square(bytes, LARGE)
    }

    /** Cover art bytes at the lock screen's size. Call off the main thread. */
    fun large(bytes: ByteArray): Bitmap? = decode(bytes, LARGE)

    /** Decodes at about [max] pixels on the longest side, keeping the shape. */
    private fun decode(bytes: ByteArray, max: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= max) sample *= 2
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val scale = max.toFloat() / maxOf(src.width, src.height)
        if (scale >= 1f) return src
        return Bitmap.createScaledBitmap(src, (src.width * scale).toInt().coerceAtLeast(1), (src.height * scale).toInt().coerceAtLeast(1), true)
    }

    private fun embeddedPicture(file: File): ByteArray? {
        val r = MediaMetadataRetriever()
        return try {
            r.setDataSource(file.path)
            r.embeddedPicture
        } catch (_: Exception) {
            null
        } finally {
            runCatching { r.release() }
        }
    }

    /** Decodes at about the needed size, then crops the middle square, [size] pixels at most. */
    private fun square(bytes: ByteArray, size: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= size) sample *= 2
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val side = minOf(src.width, src.height)
        val crop = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        return Bitmap.createScaledBitmap(crop, minOf(size, side), minOf(size, side), true)
    }
}

/** A song's cover art, or a note icon while there is none. */
@Composable
fun TrackThumb(row: TrackRow?, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current.applicationContext
    val id = row?.track?.id
    // Keyed on the path too, so a song that just synced gets its picture. What loads is tagged with
    // its song, as the state outlives a change of song: another song's picture is never shown.
    val loaded by produceState<Pair<String, ImageBitmap?>?>(null, id, row?.path) {
        if (row != null && Covers.cached(row.track.id) == null) value = row.track.id to Covers.load(ctx, row)
    }
    val bmp = id?.let { Covers.cached(it) } ?: loaded?.takeIf { it.first == id }?.second
    val m = modifier.size(size).clip(RoundedCornerShape(6.dp))
    if (bmp != null) {
        Image(bmp, null, m, contentScale = ContentScale.Crop)
    } else {
        Box(m.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.MusicNote, null, Modifier.size(size / 2), tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
fun Thumbnail(url: String, modifier: Modifier) {
    // Tagged with its link, like TrackThumb's, so a reused card never shows the last one's picture.
    val loaded by produceState<Pair<String, ImageBitmap?>?>(null, url) {
        if (url.isNotEmpty() && Thumbnails.cached(url) == null) value = url to Thumbnails.load(url)
    }
    val bmp = Thumbnails.cached(url) ?: loaded?.takeIf { it.first == url }?.second
    if (bmp != null) {
        Image(bmp, null, modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Movie, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
