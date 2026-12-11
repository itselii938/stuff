package com.yilai.stuff.core

import android.content.Context
import android.util.Base64
import com.yilai.stuff.core.telemetry.StuffTelemetry
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Appearance-only profile blob. The account stores how Stuff should look (theme, accent,
 * palette, glass) so a second phone lands on the same look. Nothing else goes up here:
 * no app list, no chat, no search history.
 */
object StuffProfileSync {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /** Set while remote values are being written locally, so the write does not bounce back up. */
    @Volatile
    private var applyingRemote = false

    fun isApplyingRemote(): Boolean = applyingRemote

    /**
     * Launcher-owned appearance values (wallpaper, icon shape) live in a DataStore this module
     * cannot see. The launcher registers these hooks so they ride along in the same blob and
     * in shared theme codes, now and for any field added later.
     */
    @Volatile
    var extrasProvider: (() -> JSONObject)? = null

    @Volatile
    var extrasApplier: ((JSONObject) -> Unit)? = null

    /** Base64 of the full appearance blob, for QR / clipboard theme sharing. */
    fun sharedCode(context: Context): String {
        val json = appearanceJson(StuffHubPrefs.refresh(context))
        return Base64.encodeToString(json.toString().toByteArray(StandardCharsets.UTF_8), Base64.NO_WRAP)
    }

    /** Applies a shared theme code. Returns false when the code is not a valid appearance blob. */
    fun applySharedCode(context: Context, code: String): Boolean {
        val json = runCatching {
            JSONObject(String(Base64.decode(code.trim(), Base64.NO_WRAP), StandardCharsets.UTF_8))
        }.getOrNull() ?: return false
        if (!json.has("themeMode") && !json.has("accent")) return false
        applyingRemote = true
        try {
            applyRemote(context, json)
        } finally {
            applyingRemote = false
        }
        return true
    }

    fun pushAsync(context: Context) {
        val app = context.applicationContext
        scope.launch { runCatching { push(app) } }
    }

    suspend fun push(context: Context): Boolean = withContext(Dispatchers.IO) {
        if (applyingRemote) return@withContext false
        val state = StuffHubPrefs.refresh(context)
        if (!state.profileSyncEnabled) return@withContext false
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) return@withContext false
        val base = state.aiWorkerBaseUrl.trimEnd('/')
        val device = runCatching { StuffTelemetry.installId(context) }.getOrNull()
        val payload = JSONObject().apply {
            put("data", appearanceJson(state))
            if (device != null) put("device", device)
        }
        runCatching {
            val connection = (URL("$base/account/profile").openConnection() as HttpURLConnection).apply {
                requestMethod = "PUT"
                doOutput = true
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
            }
            connection.outputStream.use { it.write(payload.toString().toByteArray(StandardCharsets.UTF_8)) }
            try {
                connection.responseCode in 200..299
            } finally {
                connection.disconnect()
            }
        }.getOrDefault(false)
    }

    /** Pulls the stored look and applies it locally. Returns true when something was applied. */
    suspend fun pull(context: Context): Boolean = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        if (!state.profileSyncEnabled) return@withContext false
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) return@withContext false
        val base = state.aiWorkerBaseUrl.trimEnd('/')
        val remote = runCatching {
            val connection = (URL("$base/account/profile").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }
            try {
                if (connection.responseCode !in 200..299) return@runCatching null
                val raw = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
                JSONObject(raw).optJSONObject("profile")
            } finally {
                connection.disconnect()
            }
        }.getOrNull() ?: return@withContext false

        applyingRemote = true
        try {
            applyRemote(context, remote)
        } finally {
            applyingRemote = false
        }
        true
    }

    private fun appearanceJson(state: StuffHubState): JSONObject = JSONObject().apply {
        put("themeMode", state.themeMode.name)
        put("dynamicColor", state.dynamicColor)
        put("accent", state.accent.name)
        put("surfacePalette", state.surfacePalette.name)
        put("glassDarkness", state.glassDarkness.toDouble())
        put("glassBlurDp", state.glassBlurDp.toDouble())
        extrasProvider?.invoke()?.let { extra ->
            extra.keys().forEach { key -> put(key, extra.get(key)) }
        }
        put("v", 2)
    }

    private fun applyRemote(context: Context, remote: JSONObject) {
        val current = StuffHubPrefs.refresh(context)
        val mode = remote.optString("themeMode").takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { StuffThemeMode.valueOf(name) }.getOrNull() }
        val dynamic = if (remote.has("dynamicColor")) remote.optBoolean("dynamicColor") else current.dynamicColor
        if (mode != null && (mode != current.themeMode || dynamic != current.dynamicColor)) {
            StuffHubPrefs.setTheme(context, mode, dynamic)
        }
        val palette = remote.optString("surfacePalette").takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { StuffSurfacePalette.valueOf(name) }.getOrNull() }
        if (palette != null && palette != current.surfacePalette) {
            StuffHubPrefs.setSurfacePalette(context, palette)
        }
        val accent = remote.optString("accent").takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { StuffAccent.valueOf(name) }.getOrNull() }
        if (accent != null && accent != current.accent) {
            StuffHubPrefs.setAccent(context, accent)
        }
        val darkness = if (remote.has("glassDarkness")) remote.optDouble("glassDarkness", current.glassDarkness.toDouble()).toFloat() else current.glassDarkness
        val blur = if (remote.has("glassBlurDp")) remote.optDouble("glassBlurDp", current.glassBlurDp.toDouble()).toFloat() else current.glassBlurDp
        if (darkness != current.glassDarkness || blur != current.glassBlurDp) {
            StuffHubPrefs.setGlass(context, darkness.coerceIn(0f, 1f), blur.coerceIn(0f, 40f))
        }
        runCatching { extrasApplier?.invoke(remote) }
    }
}
