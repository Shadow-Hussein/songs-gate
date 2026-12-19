package com.songsgate.player.player

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.songsgate.player.ui.MainActivity

/**
 * Plays in the background with notification and lock-screen controls.
 * Video tracks are disabled, so video files play as audio only.
 *
 * Shuffle, repeat and skipping work like the Windows app: a shuffled queue starts with the song
 * picked and plays every other song once in random order, a new random order is drawn each time
 * the queue goes round, and shuffle and repeat are remembered between runs.
 */
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    /** Set when a controller sends a new list, so the shuffle order is redrawn once the player has it. */
    private var newQueue = false

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(),
                true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        player.trackSelectionParameters = player.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, true)
            .build()
        player.shuffleModeEnabled = prefs.getBoolean(KEY_SHUFFLE, false)
        player.repeatMode = prefs.getInt(KEY_REPEAT, Player.REPEAT_MODE_OFF)
        player.addListener(object : Player.Listener {
            // A file that can't be played (deleted, unsupported) is skipped instead of stopping the queue.
            override fun onPlayerError(error: PlaybackException) {
                if (player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
            }

            override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                prefs.edit().putBoolean(KEY_SHUFFLE, shuffleModeEnabled).apply()
                if (shuffleModeEnabled) shuffleFromCurrent(player)
            }

            // Reordering here, not in a separate command, so it can't run before the new list arrives
            // and leave the picked song in the middle of the order with only part of the list after it.
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED || !newQueue) return
                newQueue = false
                if (player.shuffleModeEnabled) shuffleFromCurrent(player)
            }

            override fun onRepeatModeChanged(repeatMode: Int) {
                prefs.edit().putInt(KEY_REPEAT, repeatMode).apply()
            }

            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo,
                newPosition: Player.PositionInfo,
                reason: Int,
            ) {
                if (reason != Player.DISCONTINUITY_REASON_AUTO_TRANSITION && reason != Player.DISCONTINUITY_REASON_SEEK) return
                val t = player.currentTimeline
                if (!player.shuffleModeEnabled || t.windowCount < 2) return
                // Gone round from the last song to the first: draw a new order, like the PC does.
                if (oldPosition.mediaItemIndex == t.getLastWindowIndex(true) &&
                    newPosition.mediaItemIndex == t.getFirstWindowIndex(true)
                ) shuffleFromCurrent(player)
            }

            // Skipping to another song starts playing it, as on the PC.
            override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK && !player.playWhenReady) player.play()
            }
        })
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                override fun onConnect(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): MediaSession.ConnectionResult = MediaSession.ConnectionResult.AcceptedResultBuilder(session)
                    .setAvailableSessionCommands(
                        MediaSession.ConnectionResult.DEFAULT_SESSION_COMMANDS.buildUpon()
                            .add(SessionCommand(ENQUEUE, Bundle.EMPTY)).build(),
                    )
                    .build()

                override fun onCustomCommand(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    customCommand: SessionCommand,
                    args: Bundle,
                ): ListenableFuture<SessionResult> {
                    if (customCommand.customAction != ENQUEUE) {
                        return Futures.immediateFuture(SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED))
                    }
                    enqueue(player, Enqueue.items(args), args.getBoolean(Enqueue.NEXT))
                    return Futures.immediateFuture(SessionResult(SessionResult.RESULT_SUCCESS))
                }

                override fun onSetMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                    startIndex: Int,
                    startPositionMs: Long,
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                    newQueue = true
                    return super.onSetMediaItems(mediaSession, controller, mediaItems, startIndex, startPositionMs)
                }

                // Controllers send items without their URI; it travels in requestMetadata.
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> = Futures.immediateFuture(
                    mediaItems.map { it.buildUpon().setUri(it.requestMetadata.mediaUri).build() }.toMutableList()
                )
            })
            .build()
    }

    /**
     * Adds songs after the current one (`next`) or at the end, in the shuffled order too, as on
     * the PC. Done here in one go: ExoPlayer would put added songs at random places in the shuffle.
     */
    private fun enqueue(player: ExoPlayer, items: List<MediaItem>, next: Boolean) {
        if (items.isEmpty()) return
        if (player.mediaItemCount == 0) {
            player.setMediaItems(items)
            if (player.shuffleModeEnabled) shuffleFromCurrent(player)
            player.prepare()
            player.play()
            return
        }
        val t = player.currentTimeline
        val order = mutableListOf<Int>()
        var i = t.getFirstWindowIndex(true)
        while (i != C.INDEX_UNSET && order.size < t.windowCount) {
            order += i
            i = t.getNextWindowIndex(i, Player.REPEAT_MODE_OFF, true)
        }
        val cur = player.currentMediaItemIndex
        val at = if (next) cur + 1 else player.mediaItemCount
        player.addMediaItems(at, items)
        val newOrder = ShuffleOrders.inserted(order.toIntArray(), cur, at, items.size, next)
        player.setShuffleOrder(DefaultShuffleOrder(newOrder, System.nanoTime()))
    }

    /** The current song first, then every other song once in a new random order. */
    private fun shuffleFromCurrent(player: ExoPlayer) {
        val count = player.mediaItemCount
        if (count == 0) return
        val order = ShuffleOrders.currentFirst(count, player.currentMediaItemIndex)
        player.setShuffleOrder(DefaultShuffleOrder(order, System.nanoTime()))
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        private const val PREFS = "player"
        private const val KEY_SHUFFLE = "shuffle"
        private const val KEY_REPEAT = "repeat"
        const val ENQUEUE = "com.songsgate.player.ENQUEUE"
    }
}
