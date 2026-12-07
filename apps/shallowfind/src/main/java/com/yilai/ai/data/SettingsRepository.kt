package com.yilai.ai.data

import android.content.Context
import android.os.Build
import android.provider.Settings
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import java.util.UUID

private val Context.dataStore by preferencesDataStore(name = "shallowfind_settings")

class SettingsRepository(private val context: Context) {
    init {
        migrateLegacySettingsFile()
    }

    /**
     * The settings file predates the ShallowSeek to ShallowFind rename. Move it before DataStore opens
     * the new name so sign-in, model choice and chat preferences survive the upgrade.
     */
    private fun migrateLegacySettingsFile() {
        val dir = context.filesDir.resolve("datastore")
        val legacy = dir.resolve("shallowseek_settings.preferences_pb")
        val current = dir.resolve("shallowfind_settings.preferences_pb")
        if (legacy.exists() && !current.exists()) {
            runCatching { legacy.renameTo(current) }
        }
    }

    private object PreferencesKeys {
        val FLASH_MODEL = stringPreferencesKey("flash_model")
        val SESSION_TOKEN = stringPreferencesKey("session_token")
        val USERNAME = stringPreferencesKey("username")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val UPDATE_BASE_URL = stringPreferencesKey("update_base_url")
        val DEEPSEEK_KEY = stringPreferencesKey("deepseek_api_key")
        val TRANSPORT = stringPreferencesKey("transport")
        val TEXTING_MODE = booleanPreferencesKey("texting_mode")
        val LOCAL_MODEL_ID = stringPreferencesKey("local_model_id")
        val LOCAL_BACKEND_PREF = stringPreferencesKey("local_backend_pref")
        val LOCAL_MAX_CONTEXT_TOKENS = androidx.datastore.preferences.core.intPreferencesKey("local_max_context_tokens")
        val LOCAL_THINKING_ENABLED = booleanPreferencesKey("local_thinking_enabled")
        val LOCAL_TOOLS_MODE = stringPreferencesKey("local_tools_mode")
        val LOCAL_WIFI_ONLY_DOWNLOAD = booleanPreferencesKey("local_wifi_only_download")
        val LOCAL_TEMP_FALLBACK = booleanPreferencesKey("local_temp_fallback")
        val HF_BASE_URL = stringPreferencesKey("hf_base_url")
        val HF_TOKEN = stringPreferencesKey("hf_token")
        val REMOTE_MODEL_ROUTE_ID = stringPreferencesKey("remote_model_route_id")
    }

    private val fastPrefs = context.getSharedPreferences("auth_fast_cache", Context.MODE_PRIVATE)

    /**
     * Returns a stable unique device ID for this phone, shared with AI-worker if installed.
     */
    fun getOrCreateDeviceId(): String {
        val worker = WorkerBridge(context)
        if (worker.isInstalled()) {
            worker.deviceIdentity()?.deviceId?.takeIf { it.isNotBlank() }?.let { id ->
                fastPrefs.edit().putString("device_id", id).apply()
                return id
            }
        }
        val cached = fastPrefs.getString("device_id", null)
        if (!cached.isNullOrBlank()) return cached
        val androidId = runCatching {
            Settings.Secure.getString(context.contentResolver, Settings.Secure.ANDROID_ID)
        }.getOrNull()?.takeIf { it.isNotBlank() }
        val generated = if (androidId != null) "android-$androidId" else "android-${UUID.randomUUID()}"
        fastPrefs.edit().putString("device_id", generated).apply()
        return generated
    }

    fun getDeviceName(): String {
        val mfr = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        return if (model.startsWith(mfr, ignoreCase = true)) model else "$mfr $model"
    }

    /**
     * Fast, synchronous check for an active session to allow instant UI composition on cold start
     * without waiting for DataStore disk I/O.
     */
    fun hasFastSession(): Boolean {
        if (fastPrefs.contains("has_session")) {
            return fastPrefs.getBoolean("has_session", false)
        }
        // Fallback for app upgrade: if settings datastore file exists and has content, assume returning user
        val dataStoreFile = context.filesDir.resolve("datastore/shallowfind_settings.preferences_pb")
        return dataStoreFile.exists() && dataStoreFile.length() > 0
    }

    fun getFastUsername(): String? = fastPrefs.getString("username", null)

    val flashModel: Flow<String?> = context.dataStore.data.map { it[PreferencesKeys.FLASH_MODEL] }

    /** OTA server base; empty means the built-in default. */
    val updateBaseUrl: Flow<String?> = context.dataStore.data.map { it[PreferencesKeys.UPDATE_BASE_URL] }

    /** Per-account DeepSeek key typed by the user; blank means "use the server's default". */
    val deepSeekKey: Flow<String?> = context.dataStore.data.map { it[PreferencesKeys.DEEPSEEK_KEY] }

    /** "http" (/ai service over internet), or "local" (on-device LiteRT-LM). */
    val transport: Flow<String> = context.dataStore.data.map {
        val raw = it[PreferencesKeys.TRANSPORT] ?: "http"
        if (raw == "ble") "http" else raw
    }

    val localModelId: Flow<String> = context.dataStore.data.map { it[PreferencesKeys.LOCAL_MODEL_ID] ?: "" }
    val localBackendPref: Flow<String> = context.dataStore.data.map { it[PreferencesKeys.LOCAL_BACKEND_PREF] ?: "auto" }
    val localMaxContextTokens: Flow<Int> = context.dataStore.data.map { it[PreferencesKeys.LOCAL_MAX_CONTEXT_TOKENS] ?: 0 }
    val localThinkingEnabled: Flow<Boolean> = context.dataStore.data.map { it[PreferencesKeys.LOCAL_THINKING_ENABLED] ?: true }
    val localToolsMode: Flow<String> = context.dataStore.data.map { it[PreferencesKeys.LOCAL_TOOLS_MODE] ?: "basic" }
    val localWifiOnlyDownload: Flow<Boolean> = context.dataStore.data.map { it[PreferencesKeys.LOCAL_WIFI_ONLY_DOWNLOAD] ?: true }
    val localTempFallback: Flow<Boolean> = context.dataStore.data.map { it[PreferencesKeys.LOCAL_TEMP_FALLBACK] ?: false }
    val hfBaseUrl: Flow<String> = context.dataStore.data.map { it[PreferencesKeys.HF_BASE_URL] ?: "https://huggingface.co" }
    val hfToken: Flow<String> = context.dataStore.data.map { it[PreferencesKeys.HF_TOKEN] ?: "" }
    val remoteModelRouteId: Flow<String> = context.dataStore.data.map { it[PreferencesKeys.REMOTE_MODEL_ROUTE_ID] ?: "" }

    fun getCachedRemoteModelRouteId(): String =
        fastPrefs.getString("remote_model_route_id", "") ?: ""

    suspend fun setRemoteModelRouteId(routeId: String) {
        val clean = routeId.trim()
        fastPrefs.edit().apply {
            if (clean.isEmpty()) remove("remote_model_route_id")
            else putString("remote_model_route_id", clean)
        }.apply()
        context.dataStore.edit { prefs ->
            if (clean.isEmpty()) prefs.remove(PreferencesKeys.REMOTE_MODEL_ROUTE_ID)
            else prefs[PreferencesKeys.REMOTE_MODEL_ROUTE_ID] = clean
        }
    }

    suspend fun setDeepSeekKey(key: String) {
        val cleaned = sanitizeApiKey(key)
        context.dataStore.edit { prefs ->
            if (cleaned.isEmpty()) prefs.remove(PreferencesKeys.DEEPSEEK_KEY)
            else prefs[PreferencesKeys.DEEPSEEK_KEY] = cleaned
        }
    }

    suspend fun setTransport(value: String) {
        fastPrefs.edit().putString("transport", value).apply()
        context.dataStore.edit { it[PreferencesKeys.TRANSPORT] = value }
    }

    fun getCachedTransport(): String {
        val raw = fastPrefs.getString("transport", "http") ?: "http"
        return if (raw == "ble") "http" else raw
    }

    suspend fun getTransport(): String = transport.first()

    suspend fun getDeepSeekKey(): String? = sanitizeApiKey(deepSeekKey.first()).takeIf { it.isNotEmpty() }

    companion object {
        fun sanitizeApiKey(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            var cleaned = raw.trim()
                .replace("\u200B", "")
                .replace("\uFEFF", "")
                .trim('"', '\'')
                .trim()
            if (cleaned.startsWith("Bearer ", ignoreCase = true)) {
                cleaned = cleaned.substring(7).trim()
            }
            return cleaned.filterNot { it.isWhitespace() || it.isISOControl() }
        }
    }

    suspend fun setUpdateBaseUrl(url: String) {
        context.dataStore.edit { prefs ->
            if (url.isBlank()) prefs.remove(PreferencesKeys.UPDATE_BASE_URL)
            else prefs[PreferencesKeys.UPDATE_BASE_URL] = url.trim()
        }
    }

    val sessionToken: Flow<String?> = context.dataStore.data.map { it[PreferencesKeys.SESSION_TOKEN] }
    val username: Flow<String?> = context.dataStore.data.map { it[PreferencesKeys.USERNAME] }

    // Memory defaults to ON; the server still gates on its own master switch.
    val memoryEnabled: Flow<Boolean> = context.dataStore.data.map { it[PreferencesKeys.MEMORY_ENABLED] ?: true }

    // Texting-style UI mode (separate chat bubbles, <break> tag support, typing indicator between bubbles).
    val textingMode: Flow<Boolean> = context.dataStore.data.map { it[PreferencesKeys.TEXTING_MODE] ?: false }

    suspend fun setTextingMode(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.TEXTING_MODE] = enabled }
    }

    suspend fun getTextingMode(): Boolean = textingMode.first()

    suspend fun updateFlashModel(model: String) {
        context.dataStore.edit { it[PreferencesKeys.FLASH_MODEL] = model }
    }

    suspend fun saveSession(token: String?, username: String?) {
        fastPrefs.edit()
            .putBoolean("has_session", !token.isNullOrEmpty())
            .putString("username", username)
            .apply()
        context.dataStore.edit { prefs ->
            if (token == null) prefs.remove(PreferencesKeys.SESSION_TOKEN) else prefs[PreferencesKeys.SESSION_TOKEN] = token
            if (username == null) prefs.remove(PreferencesKeys.USERNAME) else prefs[PreferencesKeys.USERNAME] = username
        }
        com.yilai.stuff.core.StuffHubPrefs.syncAiCredentials(
            context = context,
            baseUrl = "https://stuff-shallowfind-worker.elicampbell938.workers.dev",
            token = token
        )
        com.yilai.stuff.core.StuffHubPrefs.setAccountProfile(
            context = context,
            username = username.orEmpty()
        )
    }

    suspend fun getSessionToken(): String? = sessionToken.first()
    suspend fun getUsername(): String? = username.first()

    suspend fun setMemoryEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.MEMORY_ENABLED] = enabled }
    }

    fun getCachedLocalModelIdOrNull(): String? =
        fastPrefs.getString("local_model_id", null)?.takeIf { it.isNotBlank() }

    suspend fun setLocalModelId(modelId: String) {
        fastPrefs.edit().apply {
            if (modelId.isBlank()) remove("local_model_id")
            else putString("local_model_id", modelId.trim())
        }.apply()
        context.dataStore.edit { prefs ->
            if (modelId.isBlank()) prefs.remove(PreferencesKeys.LOCAL_MODEL_ID)
            else prefs[PreferencesKeys.LOCAL_MODEL_ID] = modelId.trim()
        }
    }

    suspend fun setLocalBackendPref(pref: String) {
        context.dataStore.edit { it[PreferencesKeys.LOCAL_BACKEND_PREF] = pref.trim() }
    }

    suspend fun setLocalMaxContextTokens(tokens: Int) {
        context.dataStore.edit { it[PreferencesKeys.LOCAL_MAX_CONTEXT_TOKENS] = tokens }
    }

    suspend fun setLocalThinkingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.LOCAL_THINKING_ENABLED] = enabled }
    }

    suspend fun setLocalToolsMode(mode: String) {
        context.dataStore.edit { it[PreferencesKeys.LOCAL_TOOLS_MODE] = mode.trim() }
    }

    suspend fun setLocalWifiOnlyDownload(wifiOnly: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.LOCAL_WIFI_ONLY_DOWNLOAD] = wifiOnly }
    }

    suspend fun setLocalTempFallback(enabled: Boolean) {
        context.dataStore.edit { it[PreferencesKeys.LOCAL_TEMP_FALLBACK] = enabled }
    }

    suspend fun setHfBaseUrl(url: String) {
        context.dataStore.edit { prefs ->
            val clean = url.trim().trimEnd('/')
            if (clean.isBlank()) prefs.remove(PreferencesKeys.HF_BASE_URL)
            else prefs[PreferencesKeys.HF_BASE_URL] = clean
        }
    }

    suspend fun setHfToken(token: String) {
        context.dataStore.edit { prefs ->
            if (token.isBlank()) prefs.remove(PreferencesKeys.HF_TOKEN)
            else prefs[PreferencesKeys.HF_TOKEN] = token.trim()
        }
    }

    suspend fun clearSession() {
        fastPrefs.edit().remove("has_session").remove("username").apply()
        saveSession(null, null)
    }
}
