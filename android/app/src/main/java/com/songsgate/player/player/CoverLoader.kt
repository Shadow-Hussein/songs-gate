package com.songsgate.player.player

import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaMetadata
import androidx.media3.common.util.BitmapLoader
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.songsgate.player.SongsGateApp
import com.songsgate.player.ui.Covers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.guava.future

/**
 * Cover art for the notification and the lock screen. Media3 alone only shows pictures it reads
 * from the file; this also finds the ones Android's own reader does, and for YouTube downloads
 * without one, the video's thumbnail, as the app's song lists do. Pictures are scaled down, since
 * a full-size one can be too big to hand to the system.
 */
@OptIn(UnstableApi::class)
internal class CoverLoader(private val context: Context) : BitmapLoader {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO.limitedParallelism(1))

    // The notification asks again on every update (play, pause, seek), so the last answer is kept.
    private var lastKey: Any? = null
    private var last: ListenableFuture<Bitmap>? = null

    override fun supportsMimeType(mimeType: String) = Util.isBitmapFactorySupportedMimeType(mimeType)

    override fun decodeBitmap(data: ByteArray): ListenableFuture<Bitmap> = remember(data.size to data.contentHashCode()) {
        Covers.large(data)
    }

    override fun loadBitmap(uri: Uri): ListenableFuture<Bitmap> =
        Futures.immediateFailedFuture(UnsupportedOperationException("Songs;Gate covers come from the song"))

    override fun loadBitmapFromMetadata(metadata: MediaMetadata): ListenableFuture<Bitmap>? {
        val id = metadata.extras?.getString(TRACK_ID) ?: return metadata.artworkData?.let { decodeBitmap(it) }
        val embedded = metadata.artworkData
        // The player reads the file's picture a moment after the song starts: asked again then.
        return remember(id to embedded?.size) {
            val row = (context.applicationContext as SongsGateApp).library.db.track(id)
            row?.let { Covers.large(context, it, embedded) }
        }
    }

    @Synchronized
    private fun remember(key: Any, make: () -> Bitmap?): ListenableFuture<Bitmap> {
        if (key == lastKey) last?.let { return it }
        val f = scope.future { make() ?: throw IllegalStateException("No cover art") }
        lastKey = key
        last = f
        return f
    }

    companion object {
        /** The song's id, in its metadata's extras, so its cover can be found. */
        const val TRACK_ID = "songsgate.track"
    }
}
