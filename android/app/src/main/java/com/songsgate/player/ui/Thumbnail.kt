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
        val thumb = bytes?.let { square(it) }
        when {
            thumb != null -> runCatching { jpg.outputStream().use { thumb.compress(Bitmap.CompressFormat.JPEG, 90, it) } }
            // Offline: tried again next run.
            video != null -> return null to true
            file != null -> runCatching { marker.createNewFile() }
            else -> return null to false
        }
        return thumb to true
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

    /** Decodes at about the needed size, then crops the middle square. */
    private fun square(bytes: ByteArray): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        var sample = 1
        while (minOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= SIZE) sample *= 2
        val src = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
            ?: return null
        val side = minOf(src.width, src.height)
        val crop = Bitmap.createBitmap(src, (src.width - side) / 2, (src.height - side) / 2, side, side)
        return Bitmap.createScaledBitmap(crop, minOf(SIZE, side), minOf(SIZE, side), true)
    }
}

/** A song's cover art, or a note icon while there is none. */
@Composable
fun TrackThumb(row: TrackRow?, size: Dp, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current.applicationContext
    val id = row?.track?.id
    // Keyed on the path too, so a song that just synced gets its picture.
    val img by produceState(id?.let { Covers.cached(it) }, id, row?.path) {
        if (value == null && row != null) value = Covers.load(ctx, row)
    }
    val bmp = img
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
    val img by produceState(Thumbnails.cached(url), url) {
        if (value == null && url.isNotEmpty()) value = Thumbnails.load(url)
    }
    val bmp = img
    if (bmp != null) {
        Image(bmp, null, modifier, contentScale = ContentScale.Crop)
    } else {
        Box(modifier.background(MaterialTheme.colorScheme.surfaceVariant), contentAlignment = Alignment.Center) {
            Icon(Icons.Filled.Movie, null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
