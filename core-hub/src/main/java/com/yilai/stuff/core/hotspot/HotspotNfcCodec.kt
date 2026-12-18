package com.yilai.stuff.core.hotspot

import android.content.Context
import org.json.JSONObject
import java.io.File

data class HotspotNfcPayload(
    val ssid: String,
    val passphrase: String,
    val hostIp: String,
    val name: String,
    val httpPort: Int = 8080,
    val socksPort: Int = 1080,
    val dnsPort: Int = 5353
)

object HotspotNfcCodec {
    const val AID_HEX = "F053545546464853"
    const val ACTION_NFC_SHARED = "com.yilai.hotspot.NFC_SHARED"
    private const val MAX_PAYLOAD_BYTES = 230

    val AID_BYTES: ByteArray = hexToBytes(AID_HEX)
    val SELECT_AID_APDU: ByteArray = byteArrayOf(
        0x00.toByte(),
        0xA4.toByte(),
        0x04.toByte(),
        0x00.toByte(),
        AID_BYTES.size.toByte()
    ) + AID_BYTES + byteArrayOf(0x00.toByte())

    val GET_CREDS_APDU: ByteArray = byteArrayOf(
        0x80.toByte(),
        0x01.toByte(),
        0x00.toByte(),
        0x00.toByte(),
        0x00.toByte()
    )

    val SW_OK: ByteArray = byteArrayOf(0x90.toByte(), 0x00.toByte())
    val SW_NOT_FOUND: ByteArray = byteArrayOf(0x6A.toByte(), 0x82.toByte())

    fun isSelectAid(apdu: ByteArray): Boolean {
        if (apdu.size < 5) return false
        if (apdu[0] != 0x00.toByte() || apdu[1] != 0xA4.toByte() || apdu[2] != 0x04.toByte()) return false
        val lc = apdu[4].toInt() and 0xFF
        if (apdu.size < 5 + lc || lc != AID_BYTES.size) return false
        for (i in AID_BYTES.indices) {
            if (apdu[5 + i] != AID_BYTES[i]) return false
        }
        return true
    }

    fun isGetCreds(apdu: ByteArray): Boolean =
        apdu.size >= 4 && apdu[0] == 0x80.toByte() && apdu[1] == 0x01.toByte()

    fun encode(payload: HotspotNfcPayload): ByteArray {
        fun buildJson(nameValue: String): ByteArray = JSONObject()
            .put("s", payload.ssid)
            .put("p", payload.passphrase)
            .put("i", payload.hostIp)
            .put("n", nameValue)
            .put("h", payload.httpPort)
            .put("k", payload.socksPort)
            .put("d", payload.dnsPort)
            .toString()
            .toByteArray(Charsets.UTF_8)

        var name = payload.name
        var bytes = buildJson(name)
        while (bytes.size > MAX_PAYLOAD_BYTES && name.isNotEmpty()) {
            name = name.dropLast(1)
            bytes = buildJson(name)
        }
        return bytes
    }

    fun decode(bytes: ByteArray): HotspotNfcPayload? = runCatching {
        if (bytes.isEmpty() || bytes.size > 512) return null
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        val ssid = json.optString("s").trim()
        val pass = json.optString("p")
        val ip = json.optString("i").trim()
        if (ssid.isBlank() || pass.isBlank() || ip.isBlank()) return null
        val name = json.optString("n").trim().ifBlank { ssid }
        HotspotNfcPayload(
            ssid = ssid,
            passphrase = pass,
            hostIp = ip,
            name = name,
            httpPort = json.optInt("h", 8080).coerceIn(1, 65535),
            socksPort = json.optInt("k", 1080).coerceIn(1, 65535),
            dnsPort = json.optInt("d", 5353).coerceIn(1, 65535)
        )
    }.getOrNull()

    private fun hexToBytes(hex: String): ByteArray {
        val out = ByteArray(hex.length / 2)
        for (i in out.indices) {
            out[i] = hex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
        }
        return out
    }
}

object HotspotActiveSession {
    private const val SESSION_FILE = "stuff_hotspot_nfc.json"

    @Volatile
    private var cached: HotspotNfcPayload? = null

    fun set(context: Context, payload: HotspotNfcPayload) {
        cached = payload
        runCatching {
            val file = File(context.applicationContext.filesDir, SESSION_FILE)
            file.writeBytes(HotspotNfcCodec.encode(payload))
        }
    }

    fun get(context: Context): HotspotNfcPayload? {
        cached?.let { return it }
        val disk = runCatching {
            val file = File(context.applicationContext.filesDir, SESSION_FILE)
            if (!file.exists()) return null
            HotspotNfcCodec.decode(file.readBytes())
        }.getOrNull()
        cached = disk
        return disk
    }

    fun clear(context: Context) {
        cached = null
        runCatching {
            File(context.applicationContext.filesDir, SESSION_FILE).delete()
        }
    }
}
