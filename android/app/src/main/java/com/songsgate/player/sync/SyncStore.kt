package com.songsgate.player.sync

import com.songsgate.player.data.ChangeSet
import com.songsgate.player.data.Track
import java.io.File

/** What the sync client needs from the phone's library. */
interface SyncStore {
    val deviceId: String

    fun meta(key: String): String?
    fun setMeta(key: String, value: String?)

    /** Local changes with seq above `sinceSeq`, and the highest seq included. */
    fun localChanges(sinceSeq: Long): Pair<Long, ChangeSet>

    /** Merges hub records; deletes files of tracks that became tombstones. Returns records applied. */
    fun applyRemote(changes: ChangeSet): Int

    /** Live tracks whose file is not on this phone. */
    fun tracksMissingFile(): List<Track>

    /** The file for a track, if it is here. */
    fun fileFor(trackId: String): File?

    /** Where to download a track's bytes before they are checked. */
    fun partFileFor(track: Track): File

    /** Checks the hash of a finished download and moves it into the library. */
    fun completeDownload(track: Track, part: File): Boolean
}
