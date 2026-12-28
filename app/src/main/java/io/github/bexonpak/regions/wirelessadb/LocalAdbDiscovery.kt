package io.github.bexonpak.regions.wirelessadb

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.net.InetAddress
import java.net.NetworkInterface
import java.util.ArrayDeque
import java.util.Collections

/** Own two NSD listeners and serialize resolution on Android versions with one resolve slot. */
internal class LocalAdbDiscovery(
    context: Context,
    private val onChanged: (AdbServiceKind, LocalAdbEndpoint?) -> Unit,
    private val kinds: Set<AdbServiceKind>,
    private val onFailure: () -> Unit
) {
    private val manager = context.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifi = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val lock = wifi.createMulticastLock("RegionsWiFiAdb").apply { setReferenceCounted(false) }
    private val main = Handler(Looper.getMainLooper())
    private data class Pending(val kind: AdbServiceKind, val info: NsdServiceInfo, val attempt: Int = 1)
    private val pending = ArrayDeque<Pending>()
    private val found = mutableSetOf<Pair<AdbServiceKind, String>>()
    private val endpoints = mutableMapOf<AdbServiceKind, LocalAdbEndpoint>()
    private val listeners = mutableListOf<NsdManager.DiscoveryListener>()
    private var running = false
    private var resolving = false

    fun start() {
        if (running) return
        running = true
        try {
            lock.acquire()
            for (kind in kinds) {
                val listener = listener(kind)
                listeners += listener
                manager.discoverServices(kind.type, NsdManager.PROTOCOL_DNS_SD, listener)
            }
        } catch (_: Exception) {
            stop()
            onFailure()
        }
    }

    fun stop() {
        if (!running) return
        running = false
        listeners.forEach { runCatching { manager.stopServiceDiscovery(it) } }
        listeners.clear()
        pending.clear()
        found.clear()
        endpoints.clear()
        if (lock.isHeld) lock.release()
    }

    private fun listener(kind: AdbServiceKind) = object : NsdManager.DiscoveryListener {
        override fun onDiscoveryStarted(serviceType: String) {
            main.post {
                if (!running) runCatching { manager.stopServiceDiscovery(this) }
                else Log.d("RegionsWiFiAdb", "Started discovery for " + kind.name)
            }
        }
        override fun onDiscoveryStopped(serviceType: String) = Unit
        override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
            main.post { if (running) { stop(); onFailure() } }
        }
        override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
        override fun onServiceFound(serviceInfo: NsdServiceInfo) {
            main.post {
                if (!running || !kind.matches(serviceInfo.serviceType) ||
                    !serviceInfo.serviceName.startsWith("adb-")) return@post
                if (found.add(kind to serviceInfo.serviceName)) {
                    pending.add(Pending(kind, serviceInfo))
                    resolveNext()
                }
            }
        }
        override fun onServiceLost(serviceInfo: NsdServiceInfo) {
            main.post {
                if (!running) return@post
                found.remove(kind to serviceInfo.serviceName)
                if (endpoints[kind]?.name == serviceInfo.serviceName) {
                    endpoints.remove(kind)
                    onChanged(kind, null)
                }
            }
        }
    }

    private fun resolveNext() {
        if (!running || resolving || pending.isEmpty()) return
        val next = pending.removeFirst()
        if ((next.kind to next.info.serviceName) !in found) {
            resolveNext()
            return
        }
        resolving = true
        try {
            manager.resolveService(next.info, object : NsdManager.ResolveListener {
                override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) {
                    main.post {
                        resolving = false
                        if (running) Log.w("RegionsWiFiAdb", "NSD resolve failed for " + next.kind.name + ": " + errorCode)
                        if (running && next.attempt < 3 && (next.kind to next.info.serviceName) in found) {
                            main.postDelayed({
                                if (running && (next.kind to next.info.serviceName) in found) {
                                    pending.add(next.copy(attempt = next.attempt + 1))
                                    resolveNext()
                                }
                            }, 500)
                        }
                        resolveNext()
                    }
                }
                override fun onServiceResolved(serviceInfo: NsdServiceInfo) {
                    main.post {
                        resolving = false
                        if (!running) return@post
                        if ((next.kind to next.info.serviceName) in found) {
                            val endpoint = LocalAdbEndpoint.resolve(
                                next.kind, serviceInfo.serviceName, serviceInfo.serviceType,
                                serviceInfo.port, serviceInfo.host, localAddresses()
                            )
                            if (endpoint == null) Log.w("RegionsWiFiAdb", "Rejected NSD endpoint for " + next.kind.name)
                            if (endpoint != null && endpoints[next.kind] != endpoint) {
                                Log.d("RegionsWiFiAdb", "Verified local NSD endpoint for " + next.kind.name)
                                endpoints[next.kind] = endpoint
                                onChanged(next.kind, endpoint)
                            }
                        }
                        resolveNext()
                    }
                }
            })
        } catch (_: Exception) {
            resolving = false
            found.remove(next.kind to next.info.serviceName)
            resolveNext()
        }
    }

    private fun localAddresses(): Set<InetAddress> = runCatching {
        Collections.list(NetworkInterface.getNetworkInterfaces()).flatMap {
            Collections.list(it.inetAddresses)
        }.toSet()
    }.getOrDefault(emptySet())
}
