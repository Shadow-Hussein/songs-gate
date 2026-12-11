package com.songsgate.player

import android.app.Application
import com.songsgate.player.data.Db
import com.songsgate.player.data.Library
import com.songsgate.player.player.PlayerController
import com.songsgate.player.sync.SyncManager
import com.songsgate.player.yt.YouTube
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class SongsGateApp : Application() {
    val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    lateinit var library: Library
        private set
    lateinit var sync: SyncManager
        private set
    lateinit var youtube: YouTube
        private set
    val player: PlayerController by lazy { PlayerController(this, scope) }

    override fun onCreate() {
        super.onCreate()
        library = Library(this, Db(this))
        library.refresh()
        sync = SyncManager(this, library, scope)
        youtube = YouTube(this, library, scope)
        scope.launch { library.rescan() }
        if (sync.client.hub != null) SyncManager.schedulePeriodic(this)
    }
}
