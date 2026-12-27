package com.joe.watchbeam.discovery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoReconnectMatcherTest {

    @Test
    fun picksExactIpMatchWithRandomizedPortAndIgnoresPairingServices() {
        val services = listOf(
            DiscoveredWatchService("adb-watch-pair", "192.168.1.42", 37111, AdbServiceKind.PAIRING),
            DiscoveredWatchService("adb-other-watch", "192.168.1.99", 40123, AdbServiceKind.CONNECT),
            DiscoveredWatchService("adb-watch8", "192.168.1.42", 44889, AdbServiceKind.CONNECT)
        )

        val picked = AutoReconnectMatcher.pickConnectCandidate(
            services = services,
            lastWatchIp = "192.168.1.42",
            hasPairedBefore = true
        )

        assertEquals("192.168.1.42", picked?.host)
        assertEquals(44889, picked?.port)
        assertEquals(AdbServiceKind.CONNECT, picked?.kind)
    }

    @Test
    fun picksSingleConnectServiceAfterWifiToHotspotIpChangeWhenPreviouslyPaired() {
        val services = listOf(
            DiscoveredWatchService("adb-watch8", "192.168.43.88", 39201, AdbServiceKind.CONNECT)
        )

        val picked = AutoReconnectMatcher.pickConnectCandidate(
            services = services,
            lastWatchIp = "192.168.1.42",
            hasPairedBefore = true
        )

        assertEquals("192.168.43.88", picked?.host)
        assertEquals(39201, picked?.port)
    }

    @Test
    fun returnsNullWhenMultipleUnknownDevicesPresent() {
        val services = listOf(
            DiscoveredWatchService("adb-a", "10.0.0.12", 41001, AdbServiceKind.CONNECT),
            DiscoveredWatchService("adb-b", "10.0.0.15", 41002, AdbServiceKind.CONNECT)
        )

        val picked = AutoReconnectMatcher.pickConnectCandidate(
            services = services,
            lastWatchIp = "192.168.1.42",
            hasPairedBefore = true
        )

        assertNull(picked)
    }

    @Test
    fun returnsNullWhenNeverPairedAndIpDoesNotMatch() {
        val services = listOf(
            DiscoveredWatchService("adb-a", "192.168.1.50", 41001, AdbServiceKind.CONNECT)
        )

        val picked = AutoReconnectMatcher.pickConnectCandidate(
            services = services,
            lastWatchIp = "",
            hasPairedBefore = false
        )

        assertNull(picked)
    }
}
