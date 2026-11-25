package com.yilai.ai.bluetooth

import kotlinx.serialization.Serializable
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.UUID

object BleProtocol {
    val SERVICE_UUID: UUID = UUID.fromString("A8420001-B5A3-F393-E0A9-E50E24DCCA9E")
    val SHORT_SERVICE_UUID: UUID = UUID.fromString("0000A842-0000-1000-8000-00805f9b34fb")
    val RX_CHAR_UUID: UUID = UUID.fromString("A8420002-B5A3-F393-E0A9-E50E24DCCA9E")
    val TX_CHAR_UUID: UUID = UUID.fromString("A8420003-B5A3-F393-E0A9-E50E24DCCA9E")
    val CTRL_CHAR_UUID: UUID = UUID.fromString("A8420004-B5A3-F393-E0A9-E50E24DCCA9E")
    val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")

    const val MAGIC_BYTE: Byte = 0xAA.toByte()
    const val TYPE_PROMPT_CHUNK: Byte = 0x01
    const val TYPE_PROMPT_COMPLETE: Byte = 0x02
    const val TYPE_RESPONSE_STREAM: Byte = 0x03
    const val TYPE_RESPONSE_COMPLETE: Byte = 0x04
    const val TYPE_RESPONSE_ERROR: Byte = 0x05
    const val TYPE_REQUEST_MODEL_LIST: Byte = 0x06
    const val TYPE_RESPONSE_MODEL_LIST: Byte = 0x07
    const val TYPE_CANCEL_GENERATION: Byte = 0x08
    const val TYPE_PING: Byte = 0x09
    const val TYPE_PONG: Byte = 0x0A
    const val TYPE_UPDATE_AVAILABLE: Byte = 0x10
    const val TYPE_REQUEST_UPDATE: Byte = 0x11
    const val TYPE_DECLINE_UPDATE: Byte = 0x12
    const val TYPE_OTA_START: Byte = 0x13
    const val TYPE_OTA_CHUNK: Byte = 0x14
    const val TYPE_OTA_COMPLETE: Byte = 0x15
    const val TYPE_OTA_CANCEL: Byte = 0x16
    const val TYPE_OTA_ACK: Byte = 0x17

    // Accounts / Authentication
    const val TYPE_REASONING_STREAM: Byte = 0x2F
    const val TYPE_ROUTING_NOTICE: Byte = 0x30

    // Worker relay: when the Mac has no internet, the phone's worker app talks to the provider.
    /** Mac -> phone: whether the Mac can reach the model provider. */
    const val TYPE_UPSTREAM_STATUS: Byte = 0x31
    /** Mac -> phone: a fully prepared model request for the worker app. */
    const val TYPE_RELAY_REQUEST: Byte = 0x32
    /** Phone -> Mac: the finished reply, so the Mac can save the turn. */
    const val TYPE_RELAY_RESULT: Byte = 0x33

    const val TYPE_REQUEST_USAGE: Byte = 0x2D
    const val TYPE_RESPONSE_USAGE: Byte = 0x2E

    const val TYPE_AUTH_REQUEST: Byte = 0x20
    const val TYPE_AUTH_RESPONSE: Byte = 0x21
    const val TYPE_LOGOUT_REQUEST: Byte = 0x22
    const val TYPE_LOGOUT_RESPONSE: Byte = 0x23

    // Server-side chat storage
    const val TYPE_REQUEST_CHAT_LIST: Byte = 0x24
    const val TYPE_RESPONSE_CHAT_LIST: Byte = 0x25
    const val TYPE_REQUEST_MESSAGES: Byte = 0x26
    const val TYPE_RESPONSE_MESSAGES: Byte = 0x27
    const val TYPE_CREATE_CHAT: Byte = 0x28
    const val TYPE_CREATE_CHAT_RESPONSE: Byte = 0x29
    const val TYPE_DELETE_CHAT: Byte = 0x2A
    const val TYPE_DELETE_CHAT_RESPONSE: Byte = 0x2B
    const val TYPE_TURN_PERSISTED: Byte = 0x2C
    const val TYPE_REQUEST_DEVICES: Byte = 0x34
    const val TYPE_RESPONSE_DEVICES: Byte = 0x35
    const val TYPE_SIGNOUT_DEVICE: Byte = 0x36
    const val TYPE_SIGNOUT_DEVICE_RESPONSE: Byte = 0x37
    const val TYPE_RENAME_DEVICE: Byte = 0x38
    const val TYPE_RENAME_DEVICE_RESPONSE: Byte = 0x39

    /** Message types whose payloads may span several packets and must be reassembled. */
    @Suppress("unused")
    const val TYPE_REQUEST_MODEL_CATALOG: Byte = 0x3A
    const val TYPE_RESPONSE_MODEL_CATALOG: Byte = 0x3B
    const val TYPE_OUTPUT_STARTED: Byte = 0x3C

    val MULTIPART_TYPES: Set<Byte> = setOf(
        TYPE_RESPONSE_MODEL_LIST,
        TYPE_RESPONSE_CHAT_LIST,
        TYPE_RESPONSE_MESSAGES,
        TYPE_CREATE_CHAT_RESPONSE,
        TYPE_DELETE_CHAT_RESPONSE,
        TYPE_AUTH_RESPONSE,
        TYPE_LOGOUT_RESPONSE,
        TYPE_RELAY_REQUEST,
        TYPE_RESPONSE_DEVICES,
        TYPE_SIGNOUT_DEVICE_RESPONSE,
        TYPE_RENAME_DEVICE_RESPONSE,
        TYPE_RESPONSE_MODEL_CATALOG,
    )

    @Serializable
    data class ChatMessagePayload(
        val role: String,
        val content: String,
        @kotlinx.serialization.SerialName("image_base64") val imageBase64: String? = null,
        @kotlinx.serialization.SerialName("image_media_type") val imageMediaType: String? = null,
    )

    /** Merges adjacent non-system messages of the same role before LLM API calls. */
    fun mergeConsecutiveMessages(messages: List<ChatMessagePayload>): List<ChatMessagePayload> {
        val merged = mutableListOf<ChatMessagePayload>()
        for (msg in messages) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.role == msg.role && !msg.role.equals("system", ignoreCase = true)) {
                val sep = if (msg.role.equals("assistant", ignoreCase = true)) " <break> " else "\n"
                val joined = listOf(prev.content, msg.content).filter { it.isNotEmpty() }.joinToString(sep)
                merged[merged.size - 1] = prev.copy(
                    content = joined,
                    imageBase64 = msg.imageBase64 ?: prev.imageBase64,
                    imageMediaType = msg.imageMediaType ?: prev.imageMediaType,
                )
            } else {
                merged.add(msg)
            }
        }
        return merged
    }

    @Suppress("PropertyName")
    @Serializable
    data class ChatRequest(
        val prompt: String,
        val system_prompt: String? = null,
        val model: String? = null,
        /**
         * Backend selector understood by the server. deepseek requests the
         * Expert tier; the server holds the API key, so none is sent here.
         */
        val provider: String? = null,
        val stream: Boolean = true,
        val temperature: Double? = null,
        val max_tokens: Int? = null,
        val messages: List<ChatMessagePayload>? = null,
        val token: String? = null,
        val chat_id: String? = null,
        val tools: List<String>? = null,
        val thinking: String? = null,
        @kotlinx.serialization.SerialName("client_version") val clientVersion: Int? = null,
        val memory: Boolean? = null,
        /** Base64 JPEG the phone captured for this turn (camera or screen). */
        @kotlinx.serialization.SerialName("image_base64") val imageBase64: String? = null,
        @kotlinx.serialization.SerialName("image_media_type") val imageMediaType: String? = null,
        @kotlinx.serialization.SerialName("image_label") val imageLabel: String? = null,
        /** Per-account DeepSeek key typed in Settings; blank means the server's own key. */
        @kotlinx.serialization.SerialName("api_key") val apiKey: String? = null,
        /** Extra context for this turn (worker app data). Shown to the model, never stored. */
        val context: String? = null,
        /**
         * True when this client can run a [RelayRequest] through the worker app. Without it the
         * bridge answers a no-internet turn with a plain error instead of waiting for a relay.
         */
        val relay: Boolean? = null,
        /** Ephemeral temp chat: not saved anywhere, no memory access/updates, no code execution. */
        @kotlinx.serialization.SerialName("temp_chat") val tempChat: Boolean? = null,
        /** Texting-style UI mode: model splits replies into multiple messages using <break>. */
        @kotlinx.serialization.SerialName("texting_mode") val textingMode: Boolean? = null,
        @kotlinx.serialization.SerialName("device_id") val deviceId: String? = null,
        @kotlinx.serialization.SerialName("device_name") val deviceName: String? = null,
        @kotlinx.serialization.SerialName("device_alias") val deviceAlias: String? = null,
        val capabilities: List<String>? = null,
        val permissions: DevicePermissionsPayload? = null,
        @kotlinx.serialization.SerialName("app_version") val appVersion: String? = null,
        @kotlinx.serialization.SerialName("peer_device_id") val peerDeviceId: String? = null,
        @kotlinx.serialization.SerialName("has_worker") val hasWorker: Boolean? = null,
    )

    @Suppress("PropertyName")
    @Serializable
    data class ModelCatalogRequest(
        val token: String? = null,
        @kotlinx.serialization.SerialName("device_id") val deviceId: String? = null,
        @kotlinx.serialization.SerialName("has_worker") val hasWorker: Boolean = false,
    )

    @Suppress("PropertyName")
    @Serializable
    data class RemoteModelOption(
        @kotlinx.serialization.SerialName("route_id") val routeId: String,
        val model: String,
        val provider: String,
        @kotlinx.serialization.SerialName("peer_device_id") val peerDeviceId: String? = null,
        @kotlinx.serialization.SerialName("peer_device_name") val peerDeviceName: String? = null,
        @kotlinx.serialization.SerialName("display_name") val displayName: String,
        @kotlinx.serialization.SerialName("source_label") val sourceLabel: String = "",
        @kotlinx.serialization.SerialName("requires_internet") val requiresInternet: Boolean = true,
        val available: Boolean = true,
        val busy: Boolean = false,
        @kotlinx.serialization.SerialName("unavailable_reason") val unavailableReason: String? = null,
        @kotlinx.serialization.SerialName("supports_vision") val supportsVision: Boolean = false,
        @kotlinx.serialization.SerialName("supports_tools") val supportsTools: Boolean = true,
        val format: String? = null,
    )

    @Serializable
    data class DevicePermissionsPayload(
        val granted: List<String> = emptyList(),
        val missing: List<String> = emptyList(),
    )

    // ---- Worker relay DTOs ----

    @Serializable
    data class UpstreamStatus(val online: Boolean = true, val reason: String? = null)

    /** A model request prepared by the bridge, to be run through the worker app. */
    @Suppress("PropertyName")
    @Serializable
    data class RelayRequest(
        @kotlinx.serialization.SerialName("request_id") val requestId: String,
        val model: String = "deepseek-chat",
        val messages: List<ChatMessagePayload> = emptyList(),
        val temperature: Double? = null,
        @kotlinx.serialization.SerialName("max_tokens") val maxTokens: Int? = null,
        val thinking: String? = null,
        /** The account's own stored key, if any. The server's key never travels here. */
        @kotlinx.serialization.SerialName("api_key") val apiKey: String? = null,
        /** True when the Mac bridge can fail over to another connected device if this relay fails. */
        @kotlinx.serialization.SerialName("allow_failover") val allowFailover: Boolean? = null,
        /** True in Texting Mode when an intentional blank / `<no_reply/>` turn is valid. */
        @kotlinx.serialization.SerialName("allow_blank") val allowBlank: Boolean? = null,
    )

    /** What the phone reports back once the worker has finished (or failed) a relayed request. */
    @Serializable
    data class RelayResult(
        @kotlinx.serialization.SerialName("request_id") val requestId: String,
        val ok: Boolean,
        val text: String? = null,
        val error: String? = null,
        @kotlinx.serialization.SerialName("billable_tokens") val billableTokens: Int? = null,
        @kotlinx.serialization.SerialName("finish_reason") val finishReason: String? = null,
        @kotlinx.serialization.SerialName("http_status") val httpStatus: Int? = null,
    )

    // ---- Accounts & server-side chat DTOs ----

    @Serializable
    data class AuthRequest(
        val action: String,           // "login" or "register"
        val username: String,
        val password: String,
        @kotlinx.serialization.SerialName("device_id") val deviceId: String? = null,
        @kotlinx.serialization.SerialName("device_name") val deviceName: String? = null,
        @kotlinx.serialization.SerialName("device_alias") val deviceAlias: String? = null,
        val capabilities: List<String>? = null,
        val permissions: DevicePermissionsPayload? = null,
        @kotlinx.serialization.SerialName("app_version") val appVersion: String? = null,
    )

    @Serializable
    data class AuthResponse(
        val ok: Boolean = false,
        val token: String? = null,
        val username: String? = null,
        val error: String? = null,
    )

    @Serializable
    data class TokenPayload(
        val token: String? = null,
        @kotlinx.serialization.SerialName("device_id") val deviceId: String? = null,
        @kotlinx.serialization.SerialName("device_name") val deviceName: String? = null,
        val capabilities: List<String>? = null,
        val permissions: DevicePermissionsPayload? = null,
        @kotlinx.serialization.SerialName("app_version") val appVersion: String? = null,
    )

    @Serializable
    data class AccountDevice(
        val id: String,
        val name: String = "",
        val alias: String = "",
        val systemName: String = "",
        val platform: String = "android",
        val online: Boolean = false,
        val lastSeen: Double = 0.0,
        val isCurrent: Boolean = false,
        val capabilities: List<String> = emptyList(),
        val permissions: DevicePermissionsPayload? = null,
        val appVersion: String? = null,
    )

    @Serializable
    data class DevicesResponse(
        val devices: List<AccountDevice> = emptyList(),
    )

    @Serializable
    data class SignOutDeviceRequest(
        val token: String? = null,
        @kotlinx.serialization.SerialName("device_id") val deviceId: String,
    )

    @Serializable
    data class RenameDeviceRequest(
        val token: String? = null,
        @kotlinx.serialization.SerialName("device_id") val deviceId: String,
        val alias: String,
    )

    @Serializable
    data class RenameDeviceResponse(
        val ok: Boolean = false,
        @kotlinx.serialization.SerialName("device_id") val deviceId: String? = null,
        val alias: String? = null,
        val error: String? = null,
    )

    /** Token usage reported by the bridge for the two rolling windows. */
    @Serializable
    data class UsageLimits(
        val fiveHourTokens: Int = 0,
        val fiveHourLimit: Int = 0,
        val weekTokens: Int = 0,
        val weekLimit: Int = 0,
        val fiveHourResetIn: Double = 0.0,
        val weekResetIn: Double = 0.0,
    )

    @Suppress("PropertyName")
    @Serializable
    data class MessagesRequest(val token: String? = null, val chat_id: String? = null)

    @Serializable
    data class CreateChatRequest(val token: String? = null, val title: String? = null)

    @Suppress("PropertyName")
    @Serializable
    data class DeleteChatRequest(val token: String? = null, val chat_id: String? = null)

    @Serializable
    data class StoredMessage(
        val id: String = "",
        val role: String,
        val content: String,
        val timestamp: Double = 0.0,
        val isRead: Boolean? = null,
    )

    @Serializable
    data class ChatSummary(
        val id: String,
        val title: String,
        val createdAt: Double = 0.0,
        val updatedAt: Double = 0.0,
        val messageCount: Int = 0
    )

    @Serializable
    data class StoredChat(
        val id: String,
        val title: String,
        val createdAt: Double = 0.0,
        val updatedAt: Double = 0.0,
        val messages: List<StoredMessage> = emptyList()
    )

    @Serializable
    data class CreateChatResponse(
        val ok: Boolean = false,
        val chat: ChatSummary? = null,
        val error: String? = null
    )

    @Suppress("PropertyName")
    @Serializable
    data class DeleteChatResponse(
        val ok: Boolean = false,
        val chat_id: String? = null,
        val error: String? = null,
    )

    @Suppress("PropertyName")
    @Serializable
    data class TurnPersisted(val chat_id: String)

    @Serializable
    data class SimpleOk(val ok: Boolean = true, val error: String? = null)

    data class Packet(
        val type: Byte,
        val seq: Int,
        val total: Int,
        val payload: ByteArray
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (javaClass != other?.javaClass) return false
            other as Packet
            return type == other.type && seq == other.seq && total == other.total && payload.contentEquals(other.payload)
        }

        override fun hashCode(): Int {
            var result = type.toInt()
            result = (31 * result) + seq
            result = (31 * result) + total
            result = (31 * result) + payload.contentHashCode()
            return result
        }
    }

    fun pack(packet: Packet): ByteArray {
        val buffer = ByteBuffer.allocate(6 + packet.payload.size).order(ByteOrder.BIG_ENDIAN)
        buffer.put(MAGIC_BYTE)
        buffer.put(packet.type)
        buffer.putShort((packet.seq and 0xFFFF).toShort())
        buffer.putShort((packet.total and 0xFFFF).toShort())
        buffer.put(packet.payload)
        return buffer.array()
    }

    fun unpack(data: ByteArray): Packet? {
        if ((data.size < 6) || (data[0] != MAGIC_BYTE)) return null
        val buffer = ByteBuffer.wrap(data).order(ByteOrder.BIG_ENDIAN)
        buffer.get() // skip magic
        val type = buffer.get()
        val seq = buffer.getShort().toInt() and 0xFFFF
        val total = buffer.getShort().toInt() and 0xFFFF
        val payload = ByteArray(data.size - 6)
        @Suppress("ReplaceGetOrSet")
        buffer.get(payload, 0, payload.size)
        return Packet(type, seq, total, payload)
    }

    class PacketReassembler {
        private val stream = ByteArrayOutputStream()
        private var expectedTotal: Int = 0
        private var expectedNextSeq: Int = 0

        fun reset() {
            stream.reset()
            expectedTotal = 0
            expectedNextSeq = 0
        }

        @Synchronized
        fun append(packet: Packet): ByteArray? {
            if (packet.seq == 0) {
                stream.reset()
                expectedTotal = packet.total
                expectedNextSeq = 0
            } else if (packet.seq != expectedNextSeq) {
                // Dropped or out-of-order BLE packet; discard partial state so we never
                // emit truncated JSON.
                reset()
                return null
            }
            stream.write(packet.payload)
            expectedNextSeq = packet.seq + 1

            val isCompleteType = packet.type == TYPE_PROMPT_COMPLETE || packet.type == TYPE_RESPONSE_COMPLETE
            if (isCompleteType || expectedTotal in 1..expectedNextSeq) {
                val complete = stream.toByteArray()
                reset()
                return complete
            }
            return null
        }
    }
}
