package com.yilai.stuff.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import com.yilai.stuff.core.telemetry.StuffTelemetry
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/** Device list plus whether the account rejected this phone's token outright. */
data class StuffDeviceList(
    val devices: List<StuffDevice>,
    val unauthorized: Boolean = false
)

data class StuffDevice(
    val id: String,
    val alias: String,
    val platform: String,
    val online: Boolean,
    val lastSeen: Long,
    val appVersion: String?,
    val hasToken: Boolean,
    val isThisDevice: Boolean
)

/** Account device list and per-device revocation. */
object StuffAccountApi {

    suspend fun listDevices(context: Context): StuffDeviceList? = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) return@withContext null
        val base = state.aiWorkerBaseUrl.trimEnd('/')
        val thisDevice = runCatching { StuffTelemetry.installId(context) }.getOrNull()
        runCatching {
            val connection = (URL("$base/ai/devices").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (connection.responseCode == 401) {
                    return@runCatching StuffDeviceList(emptyList(), unauthorized = true)
                }
                if (connection.responseCode !in 200..299) return@runCatching null
                val raw = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                val array = JSONObject(raw).optJSONArray("devices")
                    ?: return@runCatching StuffDeviceList(emptyList())
                StuffDeviceList(buildList<StuffDevice> {
                    for (i in 0 until array.length()) {
                        val item = array.optJSONObject(i) ?: continue
                        val id = item.optString("id")
                        add(
                            StuffDevice(
                                id = id,
                                alias = item.optString("alias").ifBlank {
                                    item.optString("name", "Android device")
                                },
                                platform = item.optString("platform", "android"),
                                online = item.optBoolean("online", false),
                                lastSeen = item.optLong("lastSeen", 0L),
                                appVersion = item.optString("appVersion").takeIf { it.isNotBlank() },
                                hasToken = item.optBoolean("hasToken", false),
                                isThisDevice = thisDevice != null && id == thisDevice
                            )
                        )
                    }
                })
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    suspend fun revokeDevice(context: Context, deviceId: String): Boolean = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) return@withContext false
        val base = state.aiWorkerBaseUrl.trimEnd('/')
        runCatching {
            val payload = JSONObject().put("device_id", deviceId).toString()
                .toByteArray(StandardCharsets.UTF_8)
            val connection = (URL("$base/ai/devices/signout").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
                setFixedLengthStreamingMode(payload.size)
            }
            try {
                connection.outputStream.use { it.write(payload) }
                connection.responseCode in 200..299
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }
}
