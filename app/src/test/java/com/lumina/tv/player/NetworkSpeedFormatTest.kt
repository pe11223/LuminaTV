package com.lumina.tv.player

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkSpeedFormatTest {
    @Test
    fun formatsZeroAndNegativeAsZeroKb() {
        assertEquals("0 KB/s", formatNetworkSpeed(0L))
        assertEquals("0 KB/s", formatNetworkSpeed(-10L))
    }

    @Test
    fun formatsBytesPerSec() {
        assertEquals("512 B/s", formatNetworkSpeed(512L))
    }

    @Test
    fun formatsKilobytesPerSec() {
        assertEquals("1 KB/s", formatNetworkSpeed(1024L))
        assertEquals("512 KB/s", formatNetworkSpeed(512L * 1024L))
    }

    @Test
    fun formatsMegabytesPerSec() {
        assertEquals("1.50 MB/s", formatNetworkSpeed(1536L * 1024L))
        assertEquals("15.0 MB/s", formatNetworkSpeed(15L * 1024L * 1024L))
    }
}
