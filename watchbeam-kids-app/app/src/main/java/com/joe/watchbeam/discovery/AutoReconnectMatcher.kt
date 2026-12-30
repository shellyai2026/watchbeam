package com.joe.watchbeam.discovery

/**
 * Selects the best remote Wear OS `CONNECT` service candidate for 1-tap / automatic reconnect.
 *
 * Because Wear OS 5/6 randomizes the Wireless Debugging port on every toggle (and changes IP when
 * switching between home Wi-Fi and phone Mobile Hotspot), this matcher safely resolves:
 *  1. An exact IP match against the previously connected watch (even with a brand-new port).
 *  2. If the user has previously paired a watch and there is exactly ONE remote `_adb-tls-connect._tcp.`
 *     device advertising on the LAN/hotspot, that single watch (handles Wi-Fi -> Hotspot IP change).
 *  3. Otherwise null (never blindly auto-connects when multiple unknown devices are present).
 */
object AutoReconnectMatcher {

    fun pickConnectCandidate(
        services: List<DiscoveredWatchService>,
        lastWatchIp: String?,
        hasPairedBefore: Boolean
    ): DiscoveredWatchService? {
        val connectServices = services.filter { it.kind == AdbServiceKind.CONNECT }
        if (connectServices.isEmpty()) return null

        val cleanLastIp = lastWatchIp?.trim().orEmpty()
        if (cleanLastIp.isNotEmpty()) {
            connectServices.firstOrNull { it.host == cleanLastIp }?.let { return it }
        }

        if (hasPairedBefore && connectServices.size == 1) {
            return connectServices.first()
        }

        return null
    }
}
