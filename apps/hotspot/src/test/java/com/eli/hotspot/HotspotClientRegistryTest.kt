package com.eli.hotspot

import org.junit.Assert.assertEquals
import org.junit.Test

class HotspotClientRegistryTest {

    @Test
    fun helloTouchAndByeDeduplicateByIpAndPreserveDeviceName() {
        var lastCount = -1
        var lastNames = emptyList<String>()
        val registry = HotspotClientRegistry(staleTimeoutMs = 45_000L) { c, names ->
            lastCount = c
            lastNames = names
        }

        registry.register("192.168.43.10", "Pixel 9", nowMs = 1_000L)
        assertEquals(1, lastCount)
        assertEquals(listOf("Pixel 9"), lastNames)

        // Proxy/DNS traffic from the same IP must not double-count or overwrite the device name.
        registry.touch("192.168.43.10", nowMs = 5_000L)
        assertEquals(1, registry.count())
        assertEquals(listOf("Pixel 9"), registry.clientNames())

        // ARP scan for the same IP must not duplicate.
        registry.syncArpPeers(setOf("192.168.43.10", "192.168.43.20"), nowMs = 6_000L)
        assertEquals(2, registry.count())
        assertEquals(listOf("192.168.43.20", "Pixel 9"), registry.clientNames())

        registry.unregister("192.168.43.10")
        assertEquals(1, registry.count())
        assertEquals(listOf("192.168.43.20"), registry.clientNames())
    }

    @Test
    fun staleClientsArePrunedAfterTimeout() {
        val registry = HotspotClientRegistry(staleTimeoutMs = 10_000L)
        registry.register("192.168.43.10", "Phone A", nowMs = 1_000L)
        registry.register("192.168.43.11", "Phone B", nowMs = 8_000L)

        registry.pruneStale(nowMs = 12_000L)
        assertEquals(1, registry.count())
        assertEquals(listOf("Phone B"), registry.clientNames())
    }
}
