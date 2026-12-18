package com.yilai.stuff.core.hotspot

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class HotspotIpv4PacketTest {

    @Test
    fun tcpPacketRoundTripsHeaderPayloadAndMss() {
        val srcIp = HotspotIpv4Packet.ipv4ToInt("10.214.0.1")!!
        val dstIp = HotspotIpv4Packet.ipv4ToInt("10.214.0.2")!!
        val payload = "HTTP/1.1 200 OK\r\n\r\n".toByteArray(Charsets.UTF_8)

        val raw = HotspotIpv4Packet.buildTcpPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = 8080,
            dstPort = 51234,
            seq = 123456L,
            ack = 654321L,
            flags = HotspotIpv4Packet.TCP_PSH or HotspotIpv4Packet.TCP_ACK,
            window = 65535,
            payload = payload,
            mssOption = 1360
        )

        val ip = HotspotIpv4Packet.parseIpv4(raw)
        assertNotNull(ip)
        assertEquals(HotspotIpv4Packet.PROTO_TCP, ip!!.protocol)
        assertEquals("10.214.0.1", HotspotIpv4Packet.intToIpv4(ip.srcIp))
        assertEquals("10.214.0.2", HotspotIpv4Packet.intToIpv4(ip.dstIp))

        val tcp = HotspotIpv4Packet.parseTcp(raw, ip)
        assertNotNull(tcp)
        assertEquals(8080, tcp!!.srcPort)
        assertEquals(51234, tcp.dstPort)
        assertEquals(123456L, tcp.seq)
        assertEquals(654321L, tcp.ack)
        assertEquals(HotspotIpv4Packet.TCP_PSH or HotspotIpv4Packet.TCP_ACK, tcp.flags)
        assertEquals(65535, tcp.window)
        assertArrayEquals(payload, tcp.payload)
    }

    @Test
    fun udpPacketRoundTripsHeaderAndPayload() {
        val srcIp = HotspotIpv4Packet.ipv4ToInt("10.214.0.1")!!
        val dstIp = HotspotIpv4Packet.ipv4ToInt("10.214.0.2")!!
        val dnsPayload = byteArrayOf(0x12, 0x34, 0x01, 0x00, 0x00, 0x01)

        val raw = HotspotIpv4Packet.buildUdpPacket(
            srcIp = srcIp,
            dstIp = dstIp,
            srcPort = 53,
            dstPort = 44556,
            payload = dnsPayload
        )

        val ip = HotspotIpv4Packet.parseIpv4(raw)!!
        assertEquals(HotspotIpv4Packet.PROTO_UDP, ip.protocol)
        val udp = HotspotIpv4Packet.parseUdp(raw, ip)!!
        assertEquals(53, udp.srcPort)
        assertEquals(44556, udp.dstPort)
        assertArrayEquals(dnsPayload, udp.payload)
    }

    @Test
    fun rejectsTruncatedOrNonIpv4Packets() {
        assertNull(HotspotIpv4Packet.parseIpv4(byteArrayOf(0x60, 0x00)))
        val ipv6 = ByteArray(40).apply { this[0] = 0x60 }
        assertNull(HotspotIpv4Packet.parseIpv4(ipv6))
    }
}
