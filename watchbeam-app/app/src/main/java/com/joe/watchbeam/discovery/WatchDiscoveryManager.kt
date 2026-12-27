package com.joe.watchbeam.discovery

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.NetworkInterface
import java.util.Collections
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors

enum class AdbServiceKind {
    PAIRING,
    CONNECT
}

data class DiscoveredWatchService(
    val serviceName: String,
    val host: String,
    val port: Int,
    val kind: AdbServiceKind
) {
    val key: String get() = "${kind.name}:$host:$port"
}

/**
 * Discovers REMOTE Wear OS watches broadcasting Wireless Debugging mDNS services
 * (`_adb-tls-pairing._tcp.` and `_adb-tls-connect._tcp.`) on the same Wi-Fi or Hotspot.
 * Intentionally filters out the phone's own local IPs (unlike libadb-android's default AdbMdns).
 */
class WatchDiscoveryManager(context: Context) {

    companion object {
        private const val TYPE_PAIRING = "_adb-tls-pairing._tcp."
        private const val TYPE_CONNECT = "_adb-tls-connect._tcp."
    }

    private val appContext = context.applicationContext
    private val nsdManager = appContext.getSystemService(Context.NSD_SERVICE) as NsdManager
    private val wifiManager = appContext.getSystemService(Context.WIFI_SERVICE) as WifiManager
    private val executor = Executors.newSingleThreadExecutor()

    private val discoveredMap = ConcurrentHashMap<String, DiscoveredWatchService>()
    private val _services = MutableStateFlow<List<DiscoveredWatchService>>(emptyList())
    val services: StateFlow<List<DiscoveredWatchService>> = _services.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private var multicastLock: WifiManager.MulticastLock? = null
    private var pairingListener: NsdManager.DiscoveryListener? = null
    private var connectListener: NsdManager.DiscoveryListener? = null
    private val activeInfoCallbacks = mutableListOf<NsdManager.ServiceInfoCallback>()

    fun start() {
        if (_isScanning.value) return
        discoveredMap.clear()
        publishList()

        runCatching {
            val lock = wifiManager.createMulticastLock("watchbeam_mdns_lock")
            lock.setReferenceCounted(false)
            lock.acquire()
            multicastLock = lock
        }

        val pListener = createDiscoveryListener(AdbServiceKind.PAIRING)
        val cListener = createDiscoveryListener(AdbServiceKind.CONNECT)
        pairingListener = pListener
        connectListener = cListener

        runCatching {
            nsdManager.discoverServices(TYPE_PAIRING, NsdManager.PROTOCOL_DNS_SD, pListener)
            nsdManager.discoverServices(TYPE_CONNECT, NsdManager.PROTOCOL_DNS_SD, cListener)
            _isScanning.value = true
        }.onFailure {
            stop()
        }
    }

    fun stop() {
        _isScanning.value = false
        pairingListener?.let { runCatching { nsdManager.stopServiceDiscovery(it) } }
        connectListener?.let { runCatching { nsdManager.stopServiceDiscovery(it) } }
        pairingListener = null
        connectListener = null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            synchronized(activeInfoCallbacks) {
                activeInfoCallbacks.forEach { cb ->
                    runCatching { nsdManager.unregisterServiceInfoCallback(cb) }
                }
                activeInfoCallbacks.clear()
            }
        }

        multicastLock?.let {
            if (it.isHeld) runCatching { it.release() }
        }
        multicastLock = null
    }

    fun shutdown() {
        stop()
        executor.shutdownNow()
    }

    private fun createDiscoveryListener(kind: AdbServiceKind): NsdManager.DiscoveryListener {
        return object : NsdManager.DiscoveryListener {
            override fun onDiscoveryStarted(regType: String) = Unit
            override fun onDiscoveryStopped(serviceType: String) = Unit
            override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) = Unit
            override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

            override fun onServiceFound(serviceInfo: NsdServiceInfo) {
                resolveServiceInfo(serviceInfo, kind)
            }

            override fun onServiceLost(serviceInfo: NsdServiceInfo) {
                val removed = discoveredMap.values.filter {
                    it.serviceName == serviceInfo.serviceName && it.kind == kind
                }
                removed.forEach { discoveredMap.remove(it.key) }
                if (removed.isNotEmpty()) publishList()
            }
        }
    }

    private fun resolveServiceInfo(serviceInfo: NsdServiceInfo, kind: AdbServiceKind) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            val cb = object : NsdManager.ServiceInfoCallback {
                override fun onServiceInfoCallbackRegistrationFailed(errorCode: Int) = Unit
                override fun onServiceUpdated(updated: NsdServiceInfo) {
                    val ipv4 = updated.hostAddresses
                        .firstOrNull { it is Inet4Address && !it.isLoopbackAddress }
                        ?.hostAddress
                        ?: updated.hostAddresses.firstOrNull()?.hostAddress
                    if (ipv4 != null && updated.port > 0) {
                        recordResolved(updated.serviceName, ipv4, updated.port, kind)
                    }
                }
                override fun onServiceLost() = Unit
                override fun onServiceInfoCallbackUnregistered() = Unit
            }
            synchronized(activeInfoCallbacks) { activeInfoCallbacks.add(cb) }
            runCatching { nsdManager.registerServiceInfoCallback(serviceInfo, executor, cb) }
        } else {
            @Suppress("DEPRECATION")
            runCatching {
                nsdManager.resolveService(serviceInfo, object : NsdManager.ResolveListener {
                    override fun onResolveFailed(info: NsdServiceInfo, errorCode: Int) = Unit
                    override fun onServiceResolved(info: NsdServiceInfo) {
                        @Suppress("DEPRECATION")
                        val host = info.host?.hostAddress ?: return
                        if (info.port > 0) {
                            recordResolved(info.serviceName, host, info.port, kind)
                        }
                    }
                })
            }
        }
    }

    private fun recordResolved(serviceName: String, host: String, port: Int, kind: AdbServiceKind) {
        val localIps = getLocalIpAddresses()
        // Exclude the phone's own Wireless Debugging port so we only show remote watches
        if (host in localIps || host == "127.0.0.1" || host == "::1") return

        val entry = DiscoveredWatchService(serviceName, host, port, kind)
        discoveredMap[entry.key] = entry
        publishList()
    }

    private fun publishList() {
        _services.value = discoveredMap.values
            .sortedWith(compareBy<DiscoveredWatchService> { it.kind.ordinal }.thenBy { it.host }.thenBy { it.port })
    }

    private fun getLocalIpAddresses(): Set<String> {
        val ips = mutableSetOf<String>()
        runCatching {
            for (ni in Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (addr in Collections.list(ni.inetAddresses)) {
                    addr.hostAddress?.substringBefore('%')?.let { ips.add(it) }
                }
            }
        }
        return ips
    }
}
