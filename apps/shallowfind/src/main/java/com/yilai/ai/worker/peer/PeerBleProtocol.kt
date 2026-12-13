package com.yilai.ai.worker.peer

import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

/**
 * Dedicated BLE GATT protocol constants & framing shared between Device 1's `ShallowFind`
 * peripheral and Mac `LM Studio Bridge`'s `BLEPeerCentralManager`.
 *
 * Uses service UUID `A8430001-...` (distinct from Mac Bridge `A8420001-...`) so client phones
 * scanning for the bridge never mistake a peer compute phone for the bridge itself.
 */
object PeerBleProtocol {
    val PEER_SERVICE_UUID: UUID = UUID.fromString("A8430001-B5A3-F393-E0A9-E50E24DCCA9E")
    val PEER_SHORT_SERVICE_UUID: UUID = UUID.fromString("0000A843-0000-1000-8000-00805F9B34FB")
    val PEER_INFO_CHAR_UUID: UUID = UUID.fromString("A8430002-B5A3-F393-E0A9-E50E24DCCA9E")
    val PEER_RX_CHAR_UUID: UUID = UUID.fromString("A8430003-B5A3-F393-E0A9-E50E24DCCA9E")
    val PEER_TX_CHAR_UUID: UUID = UUID.fromString("A8430004-B5A3-F393-E0A9-E50E24DCCA9E")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")

    const val MAGIC_BYTE: Byte = 0xAA.toByte()

    const val TYPE_PEER_HELLO: Byte = 0x50
    const val TYPE_PEER_HELLO_ACK: Byte = 0x51
    const val TYPE_PEER_MODELS_REFRESH: Byte = 0x52
    const val TYPE_PEER_MODELS_UPDATE: Byte = 0x53
    const val TYPE_PEER_PROMPT_CHUNK: Byte = 0x54
    const val TYPE_PEER_PROMPT_COMPLETE: Byte = 0x55
    const val TYPE_PEER_STREAM_REASONING: Byte = 0x56
    const val TYPE_PEER_STREAM_ANSWER: Byte = 0x57
    const val TYPE_PEER_STREAM_DONE: Byte = 0x58
    const val TYPE_PEER_STREAM_ERROR: Byte = 0x59
    const val TYPE_PEER_CANCEL: Byte = 0x5A
    const val TYPE_PEER_BUSY_STATE: Byte = 0x5B
    const val TYPE_PEER_API_RELAY_CHUNK: Byte = 0x5C
    const val TYPE_PEER_API_RELAY_COMPLETE: Byte = 0x5D

    data class Packet(
        val type: Byte,
        val seq: Int,
        val reqIdOrTotal: Int,
        val payload: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as Packet
            return type == other.type &&
                seq == other.seq &&
                reqIdOrTotal == other.reqIdOrTotal &&
                payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var r = type.toInt()
            r = 31 * r + seq
            r = 31 * r + reqIdOrTotal
            r = 31 * r + payload.contentHashCode()
            return r
        }
    }

    fun pack(packet: Packet): ByteArray {
        val buf = ByteBuffer.allocate(6 + packet.payload.size).order(ByteOrder.BIG_ENDIAN)
        buf.put(MAGIC_BYTE)
        buf.put(packet.type)
        buf.putShort((packet.seq and 0xFFFF).toShort())
        buf.putShort((packet.reqIdOrTotal and 0xFFFF).toShort())
        buf.put(packet.payload)
        return buf.array()
    }

    fun unpack(data: ByteArray): Packet? {
        if (data.size < 6 || data[0] != MAGIC_BYTE) return null
        val buf = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        buf.get()
        val type = buf.get()
        val seq = buf.getShort().toInt() and 0xFFFF
        val reqIdOrTotal = buf.getShort().toInt() and 0xFFFF
        val payload = ByteArray(data.size - 6)
        buf.get(payload, 0, payload.size)
        return Packet(type, seq, reqIdOrTotal, payload)
    }

    class PacketReassembler {
        private val stream = ByteArrayOutputStream()
        private var expectedTotal = 0
        private var expectedNextSeq = 0

        @Synchronized
        fun reset() {
            stream.reset()
            expectedTotal = 0
            expectedNextSeq = 0
        }

        @Synchronized
        fun append(packet: Packet): ByteArray? {
            if (packet.seq == 0) {
                stream.reset()
                expectedTotal = packet.reqIdOrTotal
                expectedNextSeq = 0
            } else if (packet.seq != expectedNextSeq) {
                reset()
                return null
            }
            stream.write(packet.payload)
            expectedNextSeq = packet.seq + 1
            val isTerminal = packet.type == TYPE_PEER_PROMPT_COMPLETE
            if (isTerminal || expectedTotal in 1..expectedNextSeq) {
                val out = stream.toByteArray()
                reset()
                return out
            }
            return null
        }
    }
}
