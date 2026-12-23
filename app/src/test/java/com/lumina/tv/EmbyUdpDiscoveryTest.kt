package com.lumina.tv

import com.lumina.tv.lan.EmbyUdpDiscovery
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EmbyUdpDiscoveryTest {

    @Test
    fun normalizeDiscoveredAddress_rewritesLoopbackToSenderHost() {
        assertEquals(
            "http://10.0.2.2:8096",
            EmbyUdpDiscovery.normalizeDiscoveredAddress("http://127.0.0.1:8096", "10.0.2.2")
        )
        assertEquals(
            "http://192.168.1.97:8096/emby",
            EmbyUdpDiscovery.normalizeDiscoveredAddress("http://localhost:8096/emby/", "192.168.1.97")
        )
        assertEquals(
            "https://192.168.1.10:8920",
            EmbyUdpDiscovery.normalizeDiscoveredAddress("https://0.0.0.0:8920/", "192.168.1.10")
        )
    }

    @Test
    fun normalizeDiscoveredAddress_leavesNonLoopbackUntouched() {
        assertEquals(
            "http://192.168.1.50:8096",
            EmbyUdpDiscovery.normalizeDiscoveredAddress("http://192.168.1.50:8096/", "192.168.1.97")
        )
        assertEquals(
            "http://127.0.0.1:8096",
            EmbyUdpDiscovery.normalizeDiscoveredAddress("http://127.0.0.1:8096", "127.0.0.1")
        )
    }

    @Test
    fun buildProbeTargets_deduplicatesAndHandlesEmulatorFlag() {
        val lanTargets = EmbyUdpDiscovery.buildProbeTargets(
            subnetBroadcasts = listOf("192.168.1.255", "192.168.1.255", "255.255.255.255", "127.0.0.1", "0.0.0.0", " "),
            hasEmulatorNatInterface = false
        )
        assertEquals(listOf("255.255.255.255", "192.168.1.255"), lanTargets)
        assertFalse(lanTargets.contains("10.0.2.2"))

        val emuTargets = EmbyUdpDiscovery.buildProbeTargets(
            subnetBroadcasts = listOf("10.0.2.255"),
            hasEmulatorNatInterface = true
        )
        assertTrue(emuTargets.contains("255.255.255.255"))
        assertTrue(emuTargets.contains("10.0.2.255"))
        assertTrue(emuTargets.contains("10.0.2.2"))
    }
}
