package com.songsgate.player.sync

import android.content.Context
import android.os.Build
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.songsgate.player.SongsGateApp
import com.songsgate.player.data.Library
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.concurrent.TimeUnit

data class SyncUi(
    val paired: Boolean = false,
    val hubName: String = "",
    val hubAddress: String = "",
    val running: Boolean = false,
    val message: String = "",
    val lastSync: Long = 0,
)

/** Runs syncs one at a time and keeps the Sync screen's state. */
class SyncManager(private val context: Context, private val library: Library, private val scope: CoroutineScope) {
    val client = SyncClient(library)
    val discovery = Discovery(context)
    private val lock = Mutex()

    private val _ui = MutableStateFlow(SyncUi())
    val ui: StateFlow<SyncUi> = _ui

    private var live: Job? = null
    private var soon: Job? = null

    init {
        refreshUi()
        library.onLocalChange = ::changedLocally
    }

    private fun refreshUi(message: String? = null, running: Boolean = false) {
        val h = client.hub
        _ui.value = SyncUi(
            paired = h != null,
            hubName = h?.name ?: "",
            hubAddress = h?.let { "${it.host}:${it.port}" } ?: "",
            running = running,
            message = message ?: _ui.value.message,
            lastSync = client.lastSync,
        )
    }

    val deviceName: String
        get() = library.meta("device_name") ?: "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"

    fun setDeviceName(name: String) = library.setMeta("device_name", name.trim().ifEmpty { null })

    suspend fun pair(host: String, port: Int, code: String): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            lock.withLock { client.pair(host.trim(), port, code, deviceName) }
            schedulePeriodic(context)
            startLive()
            refreshUi("Paired. Syncing…")
        }.onFailure { refreshUi(it.message ?: "Pairing failed") }.map { syncNow() }
    }

    fun unpair() {
        stopLive()
        client.unpair()
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        refreshUi("Unpaired")
    }

    /**
     * While the app is on screen, keeps a `GET /wait` request open so a change on the PC, or
     * Sync now clicked there, starts a sync here within a second or two.
     */
    fun startLive() {
        if (live?.isActive == true || client.hub == null) return
        live = scope.launch(Dispatchers.IO) {
            var token: String? = null
            var failures = 0
            while (isActive && client.hub != null) {
                val next = try {
                    runInterruptible { client.waitForChange(token) }.also { failures = 0 }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // The PC is closed or out of reach: try again, more slowly each time.
                    failures++
                    delay(minOf(60_000L, 5_000L * failures))
                    continue
                }
                if (next == null) break // a PC without /wait
                if (token != null && next != token) runOnce(quiet = true)
                token = next
            }
        }
    }

    fun stopLive() {
        live?.cancel()
        live = null
    }

    /** The user changed the library here: sync a few seconds later, so a burst of edits goes in one run. */
    private fun changedLocally() {
        if (client.hub == null) return
        soon?.cancel()
        soon = scope.launch {
            delay(3_000)
            // Started apart from `soon`, so a later edit can't cancel a run halfway.
            scope.launch { runOnce(quiet = true) }
        }
    }

    /** Starts a sync in the background unless one is running. */
    fun syncNow(quiet: Boolean = false) {
        if (client.hub == null || lock.isLocked) return
        scope.launch { runOnce(quiet) }
    }

    /** One sync run. If the PC moved to a new address, finds it again over mDNS. */
    suspend fun runOnce(quiet: Boolean = false): Boolean = withContext(Dispatchers.IO) {
        if (client.hub == null) return@withContext false
        lock.withLock {
            refreshUi(if (quiet) null else "Connecting…", running = true)
            try {
                val result = try {
                    client.sync { refreshUi(it, running = true) }
                } catch (e: IOException) {
                    if (e is SyncException) throw e
                    val hub = client.hub!!
                    refreshUi("Looking for ${hub.name} on the network…", running = true)
                    val found = withTimeoutOrNull(8_000) { discovery.hubs().first { it.id == hub.id } }
                        ?: throw SyncException("Can't reach ${hub.name}. Is Songs;Gate open on the PC, on the same Wi-Fi?")
                    client.updateAddress(found.host, found.port)
                    client.sync { refreshUi(it, running = true) }
                }
                val parts = buildList {
                    if (result.downloaded > 0) add("${result.downloaded} songs received")
                    if (result.uploaded > 0) add("${result.uploaded} sent")
                    if (result.pulled + result.pushed > 0 && isEmpty()) add("library updated")
                    if (result.failed > 0) add("${result.failed} couldn't be copied, will retry")
                }
                refreshUi(if (parts.isEmpty()) "Everything is in sync" else parts.joinToString(", ").replaceFirstChar { it.uppercase() })
                true
            } catch (e: Exception) {
                refreshUi(e.message ?: "Sync failed")
                false
            }
        }
    }

    companion object {
        private const val WORK_NAME = "songsgate-sync"

        /** Background sync every 6 hours on unmetered Wi-Fi. */
        fun schedulePeriodic(context: Context) {
            val req = PeriodicWorkRequestBuilder<SyncWorker>(6, TimeUnit.HOURS)
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.UNMETERED).build())
                .build()
            WorkManager.getInstance(context)
                .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, req)
        }
    }
}

class SyncWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val app = applicationContext as SongsGateApp
        return if (app.sync.runOnce(quiet = true)) Result.success() else Result.retry()
    }
}
