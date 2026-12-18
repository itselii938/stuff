package com.yilai.stuff.core.hotspot

/**
 * Minimal pure-Kotlin IPv4 + TCP/UDP packet parser and builder for the zero-root client VPN tunnel.
 */
object HotspotIpv4Packet {
    const val PROTO_TCP = 6
    const val PROTO_UDP = 17

    const val TCP_FIN = 0x01
    const val TCP_SYN = 0x02
    const val TCP_RST = 0x04
    const val TCP_PSH = 0x08
    const val TCP_ACK = 0x10

    data class IpHeader(
        val protocol: Int,
        val headerLength: Int,
        val totalLength: Int,
        val srcIp: Int,
        val dstIp: Int
    )

    data class TcpSegment(
        val srcPort: Int,
        val dstPort: Int,
        val seq: Long,
        val ack: Long,
        val flags: Int,
        val window: Int,
        val payload: ByteArray
    )

    data class UdpDatagram(
        val srcPort: Int,
        val dstPort: Int,
        val payload: ByteArray
    )

    fun parseIpv4(packet: ByteArray, length: Int = packet.size): IpHeader? {
        if (length < 20 || length > packet.size) return null
        val version = (packet[0].toInt() ushr 4) and 0x0F
        if (version != 4) return null
        val ihl = (packet[0].toInt() and 0x0F) * 4
        if (ihl < 20 || length < ihl) return null
        val totalLen = readU16(packet, 2).coerceAtMost(length)
        if (totalLen < ihl) return null
        val proto = packet[9].toInt() and 0xFF
        val srcIp = readI32(packet, 12)
        val dstIp = readI32(packet, 16)
        return IpHeader(proto, ihl, totalLen, srcIp, dstIp)
    }

    fun parseTcp(packet: ByteArray, ip: IpHeader): TcpSegment? {
        val offset = ip.headerLength
        if (ip.totalLength < offset + 20) return null
        val dataOffset = ((packet[offset + 12].toInt() ushr 4) and 0x0F) * 4
        if (dataOffset < 20 || ip.totalLength < offset + dataOffset) return null
        val srcPort = readU16(packet, offset)
        val dstPort = readU16(packet, offset + 2)
        val seq = readU32(packet, offset + 4)
        val ack = readU32(packet, offset + 8)
        val flags = packet[offset + 13].toInt() and 0x3F
        val window = readU16(packet, offset + 14)
        val payloadStart = offset + dataOffset
        val payload = if (ip.totalLength > payloadStart) {
            packet.copyOfRange(payloadStart, ip.totalLength)
        } else {
            ByteArray(0)
        }
        return TcpSegment(srcPort, dstPort, seq, ack, flags, window, payload)
    }

    fun parseUdp(packet: ByteArray, ip: IpHeader): UdpDatagram? {
        val offset = ip.headerLength
        if (ip.totalLength < offset + 8) return null
        val srcPort = readU16(packet, offset)
        val dstPort = readU16(packet, offset + 2)
        val udpLen = readU16(packet, offset + 4).coerceAtMost(ip.totalLength - offset)
        if (udpLen < 8) return null
        val payload = packet.copyOfRange(offset + 8, offset + udpLen)
        return UdpDatagram(srcPort, dstPort, payload)
    }

    fun buildTcpPacket(
        srcIp: Int,
        dstIp: Int,
        srcPort: Int,
        dstPort: Int,
        seq: Long,
        ack: Long,
        flags: Int,
        window: Int,
        payload: ByteArray = ByteArray(0),
        mssOption: Int? = null
    ): ByteArray {
        val optLen = if (mssOption != null) 4 else 0
        val tcpHeaderLen = 20 + optLen
        val totalLen = 20 + tcpHeaderLen + payload.size
        val out = ByteArray(totalLen)

        writeIpv4Header(out, totalLen, PROTO_TCP, srcIp, dstIp)

        val t = 20
        writeU16(out, t, srcPort)
        writeU16(out, t + 2, dstPort)
        writeU32(out, t + 4, seq)
        writeU32(out, t + 8, ack)
        out[t + 12] = ((tcpHeaderLen / 4) shl 4).toByte()
        out[t + 13] = (flags and 0x3F).toByte()
        writeU16(out, t + 14, window.coerceIn(0, 65535))
        if (mssOption != null) {
            out[t + 20] = 0x02
            out[t + 21] = 0x04
            writeU16(out, t + 22, mssOption.coerceIn(536, 1460))
        }
        if (payload.isNotEmpty()) {
            System.arraycopy(payload, 0, out, 20 + tcpHeaderLen, payload.size)
        }

        val tcpCsum = transportChecksum(srcIp, dstIp, PROTO_TCP, out, 20, tcpHeaderLen + payload.size)
        writeU16(out, t + 16, tcpCsum)
        return out
    }

    fun buildUdpPacket(
        srcIp: Int,
        dstIp: Int,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLen = 8 + payload.size
        val totalLen = 20 + udpLen
        val out = ByteArray(totalLen)

        writeIpv4Header(out, totalLen, PROTO_UDP, srcIp, dstIp)

        val u = 20
        writeU16(out, u, srcPort)
        writeU16(out, u + 2, dstPort)
        writeU16(out, u + 4, udpLen)
        if (payload.isNotEmpty()) {
            System.arraycopy(payload, 0, out, u + 8, payload.size)
        }

        val udpCsum = transportChecksum(srcIp, dstIp, PROTO_UDP, out, 20, udpLen)
        writeU16(out, u + 6, if (udpCsum == 0) 0xFFFF else udpCsum)
        return out
    }

    fun ipv4ToInt(ip: String): Int? {
        val parts = ip.trim().split('.')
        if (parts.size != 4) return null
        var acc = 0
        for (p in parts) {
            val octet = p.toIntOrNull() ?: return null
            if (octet !in 0..255) return null
            acc = (acc shl 8) or octet
        }
        return acc
    }

    fun intToIpv4(ip: Int): String =
        "${(ip ushr 24) and 0xFF}.${(ip ushr 16) and 0xFF}.${(ip ushr 8) and 0xFF}.${ip and 0xFF}"

    fun intToBytes(ip: Int): ByteArray = byteArrayOf(
        ((ip ushr 24) and 0xFF).toByte(),
        ((ip ushr 16) and 0xFF).toByte(),
        ((ip ushr 8) and 0xFF).toByte(),
        (ip and 0xFF).toByte()
    )

    private fun writeIpv4Header(out: ByteArray, totalLen: Int, proto: Int, srcIp: Int, dstIp: Int) {
        out[0] = 0x45
        out[1] = 0x00
        writeU16(out, 2, totalLen)
        out[6] = 0x40 // DF
        out[8] = 64 // TTL
        out[9] = proto.toByte()
        writeI32(out, 12, srcIp)
        writeI32(out, 16, dstIp)
        val csum = rfc1071Checksum(out, 0, 20, initialSum = 0L)
        writeU16(out, 10, csum)
    }

    private fun transportChecksum(
        srcIp: Int,
        dstIp: Int,
        proto: Int,
        buf: ByteArray,
        offset: Int,
        len: Int
    ): Int {
        var sum = 0L
        sum += ((srcIp ushr 16) and 0xFFFF)
        sum += (srcIp and 0xFFFF)
        sum += ((dstIp ushr 16) and 0xFFFF)
        sum += (dstIp and 0xFFFF)
        sum += (proto and 0xFF)
        sum += (len and 0xFFFF)
        return rfc1071Checksum(buf, offset, len, sum)
    }

    private fun rfc1071Checksum(buf: ByteArray, offset: Int, len: Int, initialSum: Long): Int {
        var sum = initialSum
        var i = offset
        val end = offset + len
        while (i + 1 < end) {
            val word = ((buf[i].toInt() and 0xFF) shl 8) or (buf[i + 1].toInt() and 0xFF)
            sum += word
            i += 2
        }
        if (i < end) {
            sum += (buf[i].toInt() and 0xFF) shl 8
        }
        while ((sum ushr 16) != 0L) {
            sum = (sum and 0xFFFF) + (sum ushr 16)
        }
        return (sum.toInt() xor 0xFFFF) and 0xFFFF
    }

    private fun readU16(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 8) or (b[o + 1].toInt() and 0xFF)

    private fun readI32(b: ByteArray, o: Int): Int =
        ((b[o].toInt() and 0xFF) shl 24) or
            ((b[o + 1].toInt() and 0xFF) shl 16) or
            ((b[o + 2].toInt() and 0xFF) shl 8) or
            (b[o + 3].toInt() and 0xFF)

    private fun readU32(b: ByteArray, o: Int): Long = readI32(b, o).toLong() and 0xFFFFFFFFL

    private fun writeU16(b: ByteArray, o: Int, v: Int) {
        b[o] = ((v ushr 8) and 0xFF).toByte()
        b[o + 1] = (v and 0xFF).toByte()
    }

    private fun writeI32(b: ByteArray, o: Int, v: Int) {
        b[o] = ((v ushr 24) and 0xFF).toByte()
        b[o + 1] = ((v ushr 16) and 0xFF).toByte()
        b[o + 2] = ((v ushr 8) and 0xFF).toByte()
        b[o + 3] = (v and 0xFF).toByte()
    }

    private fun writeU32(b: ByteArray, o: Int, v: Long) {
        writeI32(b, o, v.toInt())
    }
}
