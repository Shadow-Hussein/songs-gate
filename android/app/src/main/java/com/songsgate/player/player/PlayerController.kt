package com.songsgate.player.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionToken
import com.songsgate.player.data.TrackRow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.io.File

data class NowPlaying(
    val trackId: String? = null,
    val title: String = "",
    val artist: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val shuffle: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val artwork: ByteArray? = null,
)

/** A track as the player's list item; the URI also travels in requestMetadata, as controllers drop it. */
internal fun trackItem(id: String, path: String, title: String, artist: String, album: String): MediaItem {
    val uri = Uri.fromFile(File(path))
    return MediaItem.Builder()
        .setMediaId(id)
        .setUri(uri)
        .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build())
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(title)
                .setArtist(artist.ifEmpty { null })
                .setAlbumTitle(album.ifEmpty { null })
                .setExtras(Bundle().apply { putString(CoverLoader.TRACK_ID, id) })
                .build()
        )
        .build()
}

/** The songs of an "add to queue" command, sent to [PlaybackService] as plain arrays. */
internal object Enqueue {
    const val NEXT = "next"
    private const val IDS = "ids"
    private const val PATHS = "paths"
    private const val TITLES = "titles"
    private const val ARTISTS = "artists"
    private const val ALBUMS = "albums"

    fun args(rows: List<TrackRow>, next: Boolean) = Bundle().apply {
        putBoolean(NEXT, next)
        putStringArray(IDS, rows.map { it.track.id }.toTypedArray())
        putStringArray(PATHS, rows.map { it.path!! }.toTypedArray())
        putStringArray(TITLES, rows.map { it.track.title }.toTypedArray())
        putStringArray(ARTISTS, rows.map { it.track.artist }.toTypedArray())
        putStringArray(ALBUMS, rows.map { it.track.album }.toTypedArray())
    }

    fun items(b: Bundle): List<MediaItem> {
        val ids = b.getStringArray(IDS) ?: return emptyList()
        val paths = b.getStringArray(PATHS) ?: return emptyList()
        val titles = b.getStringArray(TITLES) ?: return emptyList()
        val artists = b.getStringArray(ARTISTS) ?: return emptyList()
        val albums = b.getStringArray(ALBUMS) ?: return emptyList()
        return ids.indices.map { trackItem(ids[it], paths[it], titles[it], artists[it], albums[it]) }
    }
}

/** A song coming up. `index` is its place in the player's list, which shuffle plays out of order. */
data class QueueItem(val index: Int, val id: String, val title: String, val artist: String)

/** The app's handle on the playback service. */
class PlayerController(context: Context, scope: CoroutineScope) {
    private var controller: MediaController? = null
    private val _state = MutableStateFlow(NowPlaying())
    val state: StateFlow<NowPlaying> = _state
    private val _queue = MutableStateFlow<List<QueueItem>>(emptyList())
    /** The songs after the current one, in the order they will play. */
    val queue: StateFlow<List<QueueItem>> = _queue

    init {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        future.addListener({
            controller = future.get().also {
                it.addListener(object : Player.Listener {
                    override fun onEvents(player: Player, events: Player.Events) {
                        update()
                        if (events.containsAny(
                                Player.EVENT_TIMELINE_CHANGED,
                                Player.EVENT_MEDIA_ITEM_TRANSITION,
                                Player.EVENT_SHUFFLE_MODE_ENABLED_CHANGED,
                            )
                        ) updateQueue()
                    }
                })
            }
            update()
            updateQueue()
        }, ContextCompat.getMainExecutor(context))
        scope.launch {
            while (true) {
                delay(500)
                if (controller?.isPlaying == true) update()
            }
        }
    }

    private fun update() {
        val c = controller ?: return
        val md = c.mediaMetadata
        _state.value = NowPlaying(
            trackId = c.currentMediaItem?.mediaId,
            title = md.title?.toString() ?: "",
            artist = md.artist?.toString() ?: "",
            isPlaying = c.isPlaying,
            positionMs = c.currentPosition.coerceAtLeast(0),
            durationMs = c.duration.takeIf { it > 0 } ?: 0,
            shuffle = c.shuffleModeEnabled,
            repeatMode = c.repeatMode,
            artwork = md.artworkData,
        )
    }

    private fun updateQueue() {
        val c = controller ?: return
        val timeline = c.currentTimeline
        val out = mutableListOf<QueueItem>()
        if (!timeline.isEmpty) {
            // Without repeat, so the list ends after the last song instead of going round.
            fun after(i: Int) = timeline.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, c.shuffleModeEnabled)
            var i = after(c.currentMediaItemIndex)
            while (i != C.INDEX_UNSET && out.size < timeline.windowCount) {
                val item = c.getMediaItemAt(i)
                out += QueueItem(
                    i, item.mediaId,
                    item.mediaMetadata.title?.toString() ?: "",
                    item.mediaMetadata.artist?.toString() ?: "",
                )
                i = after(i)
            }
        }
        _queue.value = out
    }

    /** Plays the queue's song at player index `index`. */
    fun playQueueItem(index: Int) {
        val c = controller ?: return
        if (index !in 0 until c.mediaItemCount) return
        c.seekToDefaultPosition(index)
        c.play()
    }

    fun removeQueueItem(index: Int) {
        val c = controller ?: return
        if (index in 0 until c.mediaItemCount && index != c.currentMediaItemIndex) c.removeMediaItem(index)
    }

    /** Empties the queue except for the current song, which plays to its end. */
    fun clearQueue() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        val cur = c.currentMediaItemIndex
        c.removeMediaItems(cur + 1, c.mediaItemCount)
        c.removeMediaItems(0, cur)
    }

    /** Stops and empties the whole queue, the playing song too. [undoClear] brings it back. */
    fun clearAll() {
        controller?.sendCustomCommand(SessionCommand(PlaybackService.CLEAR_ALL, Bundle.EMPTY), Bundle.EMPTY)
    }

    fun undoClear() {
        controller?.sendCustomCommand(SessionCommand(PlaybackService.UNDO_CLEAR, Bundle.EMPTY), Bundle.EMPTY)
    }

    /** Plays `rows` from `index`. Tracks whose file isn't here yet are left out. */
    fun play(rows: List<TrackRow>, index: Int) {
        val c = controller ?: return
        val playable = rows.withIndex().filter { it.value.path?.let { p -> File(p).exists() } == true }
        if (playable.isEmpty()) return
        val start = playable.indexOfFirst { it.index >= index }.coerceAtLeast(0)
        val items = playable.map { (_, r) -> trackItem(r.track.id, r.path!!, r.track.title, r.track.artist, r.track.album) }
        c.setMediaItems(items, start, 0)
        c.prepare()
        c.play()
    }

    /**
     * Queues `rows` to play after the current song (`next`) or at the end of the queue; with
     * nothing playing they start now. Returns how many were queued: songs not on this phone are left out.
     */
    fun enqueue(rows: List<TrackRow>, next: Boolean): Int {
        val c = controller ?: return 0
        val playable = rows.filter { it.path?.let { p -> File(p).exists() } == true }
        if (playable.isEmpty()) return 0
        c.sendCustomCommand(SessionCommand(PlaybackService.ENQUEUE, Bundle.EMPTY), Enqueue.args(playable, next))
        return playable.size
    }

    /** Plays all of `rows`: from the top, or from a random song when shuffle is on (as on the PC). */
    fun playAll(rows: List<TrackRow>) {
        val c = controller ?: return
        val playable = rows.indices.filter { rows[it].path?.let { p -> File(p).exists() } == true }
        if (playable.isEmpty()) return
        play(rows, if (c.shuffleModeEnabled) playable.random() else 0)
    }

    fun toggle() {
        val c = controller ?: return
        if (c.isPlaying) c.pause() else c.play()
    }

    /** Skips ahead. After the last song it goes back to the first, whatever the repeat mode, as on the PC. */
    fun next() {
        val c = controller ?: return
        if (c.mediaItemCount == 0) return
        if (c.hasNextMediaItem()) c.seekToNextMediaItem()
        else c.seekToDefaultPosition(c.currentTimeline.getFirstWindowIndex(c.shuffleModeEnabled))
    }

    fun previous() = controller?.seekToPrevious()
    fun seekTo(ms: Long) = controller?.seekTo(ms)

    fun toggleShuffle() {
        controller?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled }
    }

    fun cycleRepeat() {
        controller?.let {
            it.repeatMode = when (it.repeatMode) {
                Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                else -> Player.REPEAT_MODE_OFF
            }
        }
    }

    /** Stops if the current track was deleted. */
    fun forget(trackId: String) {
        val c = controller ?: return
        for (i in c.mediaItemCount - 1 downTo 0) {
            if (c.getMediaItemAt(i).mediaId == trackId) c.removeMediaItem(i)
        }
    }
}
