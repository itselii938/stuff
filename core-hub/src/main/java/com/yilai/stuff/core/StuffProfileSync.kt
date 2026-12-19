package com.yilai.stuff.core

import android.content.Context
import android.util.Base64
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import kotlin.math.roundToInt

data class ThemeCodePreview(
    val themeMode: String?,
    val dynamicColor: Boolean?,
    val accent: String?,
    val surfacePalette: String?,
    val glassDarkness: Float?,
    val glassBlurDp: Float?,
    val iconShape: String?,
    val hasWallpaper: Boolean,
    val useParticlesWallpaper: Boolean?,
) {
    fun summaryLines(): List<String> = buildList {
        themeMode?.let { add("Mode: ${it.lowercase().replaceFirstChar(Char::uppercase)}") }
        accent?.let { add("Accent: ${it.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)}") }
        surfacePalette?.let { add("Palette: ${it.lowercase().replaceFirstChar(Char::uppercase)}") }
        if (glassDarkness != null || glassBlurDp != null) {
            val darkPct = glassDarkness?.let { "${(it * 100f).roundToInt()}% darkness" }
            val blur = glassBlurDp?.let { "${it.roundToInt()}dp blur" }
            add("Glass: ${listOfNotNull(darkPct, blur).joinToString(", ")}")
        }
        iconShape?.let { add("Icon shape: ${it.lowercase().replace('_', ' ').replaceFirstChar(Char::uppercase)}") }
        if (useParticlesWallpaper == true) {
            add("Wallpaper: Particles")
        } else if (hasWallpaper) {
            add("Wallpaper: Custom image")
        }
    }
}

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

    /** Decodes and validates a shared theme code without applying it. Returns null if invalid. */
    fun inspectSharedCode(code: String): ThemeCodePreview? {
        val trimmed = code.trim()
        if (trimmed.isEmpty()) return null
        val json = runCatching {
            val bytes = java.util.Base64.getDecoder().decode(trimmed)
            JSONObject(String(bytes, StandardCharsets.UTF_8))
        }.getOrNull() ?: return null
        if (!json.has("themeMode") && !json.has("accent")) return null

        val mode = json.optString("themeMode").takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { StuffThemeMode.valueOf(name).name }.getOrNull() }
        val accent = json.optString("accent").takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { StuffAccent.valueOf(name).name }.getOrNull() }
        if (mode == null && accent == null) return null

        val palette = json.optString("surfacePalette").takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { StuffSurfacePalette.valueOf(name).name }.getOrNull() }
        val dynamic = if (json.has("dynamicColor")) json.optBoolean("dynamicColor") else null
        val darkness = if (json.has("glassDarkness")) json.optDouble("glassDarkness").toFloat().takeIf { it.isFinite() } else null
        val blur = if (json.has("glassBlurDp")) json.optDouble("glassBlurDp").toFloat().takeIf { it.isFinite() } else null
        val iconShape = json.optString("iconShape").takeIf { it.isNotBlank() && it != "null" }
        val wallpaperRaw = if (json.has("wallpaperUri") && !json.isNull("wallpaperUri")) json.optString("wallpaperUri") else ""
        val useParticles = if (json.has("useParticlesWallpaper")) json.optBoolean("useParticlesWallpaper") else null

        return ThemeCodePreview(
            themeMode = mode,
            dynamicColor = dynamic,
            accent = accent,
            surfacePalette = palette,
            glassDarkness = darkness,
            glassBlurDp = blur,
            iconShape = iconShape,
            hasWallpaper = wallpaperRaw.isNotBlank(),
            useParticlesWallpaper = useParticles,
        )
    }

    /** Applies a shared theme code. Returns false when the code is not a valid appearance blob. */
    fun applySharedCode(context: Context, code: String): Boolean {
        if (inspectSharedCode(code) == null) return false
        val json = runCatching {
            JSONObject(String(java.util.Base64.getDecoder().decode(code.trim()), StandardCharsets.UTF_8))
        }.getOrNull() ?: return false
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
        val device = runCatching { StuffDeviceId.get(context) }.getOrNull()
        val payload = JSONObject().apply {
            put("data", appearanceJson(state))
            if (device != null) put("device", device)
        }
        pushToEndpoint(base, token, payload)
    }

    internal fun pushToEndpoint(base: String, token: String, payload: JSONObject): Boolean = runCatching {
        val connection = (URL("${base.trimEnd('/')}/account/profile").openConnection() as HttpURLConnection).apply {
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

    /** Pulls the stored look and applies it locally. Returns true when something was applied. */
    suspend fun pull(context: Context): Boolean = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        if (!state.profileSyncEnabled) return@withContext false
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) return@withContext false
        val base = state.aiWorkerBaseUrl.trimEnd('/')
        val remote = pullFromEndpoint(base, token) ?: return@withContext false
        applyRemotePayload(context, remote)
        true
    }

    internal fun pullFromEndpoint(base: String, token: String): JSONObject? = runCatching {
        val connection = (URL("${base.trimEnd('/')}/account/profile").openConnection() as HttpURLConnection).apply {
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
    }.getOrNull()

    internal fun applyRemotePayload(context: Context, remote: JSONObject) {
        applyingRemote = true
        try {
            applyRemote(context, remote)
        } finally {
            applyingRemote = false
        }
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
            StuffHubPrefs.setTheme(context, mode, dynamic, skipSync = true)
        }
        val palette = remote.optString("surfacePalette").takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { StuffSurfacePalette.valueOf(name) }.getOrNull() }
        if (palette != null && palette != current.surfacePalette) {
            StuffHubPrefs.setSurfacePalette(context, palette, skipSync = true)
        }
        val accent = remote.optString("accent").takeIf { it.isNotBlank() }
            ?.let { name -> runCatching { StuffAccent.valueOf(name) }.getOrNull() }
        if (accent != null && accent != current.accent) {
            StuffHubPrefs.setAccent(context, accent, skipSync = true)
        }
        val darkness = if (remote.has("glassDarkness")) remote.optDouble("glassDarkness", current.glassDarkness.toDouble()).toFloat() else current.glassDarkness
        val blur = if (remote.has("glassBlurDp")) remote.optDouble("glassBlurDp", current.glassBlurDp.toDouble()).toFloat() else current.glassBlurDp
        if (darkness != current.glassDarkness || blur != current.glassBlurDp) {
            StuffHubPrefs.setGlass(context, darkness.coerceIn(0f, 1f), blur.coerceIn(0f, 40f), skipSync = true)
        }
        runCatching { extrasApplier?.invoke(remote) }
    }
}
