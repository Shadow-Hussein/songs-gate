package com.songsgate.player.sync

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean

/** A Songs;Gate PC found on the Wi-Fi. */
data class FoundHub(val id: String, val name: String, val host: String, val port: Int)

/** Finds PCs that advertise `_songsgate._tcp` over mDNS. */
class Discovery(context: Context) {
    private val nsd = context.getSystemService(Context.NSD_SERVICE) as NsdManager

    fun hubs(): Flow<FoundHub> = callbackFlow {
        // Older Android versions resolve one service at a time, so resolves are queued.
        val queue = ConcurrentLinkedQueue<NsdServiceInfo>()
        val resolving = AtomicBoolean(false)

        fun next() {
            if (!resolving.compareAndSet(false, true)) return
            val info = queue.poll() ?: run { resolving.set(false); return }
            @Suppress("DEPRECATION")
            nsd.resolveService(info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    resolving.set(false); next()
                }

                override fun onServiceResolved(s: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    val host = s.host?.hostAddress
                    val attrs = s.attributes
                    val id = attrs["id"]?.let { String(it) }
                    val name = attrs["name"]?.let { String(it) } ?: s.serviceName
                    if (host != null && id != null) trySend(FoundHub(id, name, host, s.port))
                    resolving.set(false); next()
                }
            })
        }

        val listener = object : NsdManager.DiscoveryListener {
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) { close() }
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) {}
            override fun onDiscoveryStarted(serviceType: String) {}
            override fun onDiscoveryStopped(serviceType: String) {}
            override fun onServiceLost(serviceInfo: NsdServiceInfo) {}
            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                queue.add(serviceInfo); next()
            }
        }
        nsd.discoverServices(SERVICE_TYPE, NsdManager.PROTOCOL_DNS_SD, listener)
        awaitClose { runCatching { nsd.stopServiceDiscovery(listener) } }
    }

    companion object {
        const val SERVICE_TYPE = "_songsgate._tcp."
    }
}
