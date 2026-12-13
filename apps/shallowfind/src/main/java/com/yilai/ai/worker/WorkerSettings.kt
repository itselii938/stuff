package com.yilai.ai.worker

import android.content.Context
import android.os.Build
import java.util.UUID

/**
 * Settings and state for the ShallowFind daemon:
 * - Local & synced API key
 * - Authenticated account session token, username, and server base URL
 * - Stable device identity & user-renameable alias
 * - Last activity and refused callers
 */
class WorkerSettings(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences("worker_settings", Context.MODE_PRIVATE)

    var apiKey: String?
        get() = sanitizeApiKey(prefs.getString(KEY_API, null)).takeIf { it.isNotEmpty() }
        set(value) {
            val cleaned = sanitizeApiKey(value).takeIf { it.isNotEmpty() }
            prefs.edit()
                .putString(KEY_API, cleaned)
                .putBoolean(KEY_API_DIRTY_FOR_SERVER, true)
                .apply()
        }

    var apiKeyDirtyForServer: Boolean
        get() = prefs.getBoolean(KEY_API_DIRTY_FOR_SERVER, false)
        set(value) { prefs.edit().putBoolean(KEY_API_DIRTY_FOR_SERVER, value).apply() }

    /** Updates apiKey from server sync without marking it dirty for re-upload. */
    fun applyServerApiKey(value: String?) {
        val cleaned = sanitizeApiKey(value).takeIf { it.isNotEmpty() }
        prefs.edit()
            .putString(KEY_API, cleaned)
            .putBoolean(KEY_API_DIRTY_FOR_SERVER, false)
            .apply()
    }

    var accountToken: String?
        get() = prefs.getString(KEY_TOKEN, null)?.trim()?.takeIf { it.isNotEmpty() }
        set(value) { prefs.edit().putString(KEY_TOKEN, value?.trim()?.takeIf { it.isNotEmpty() }).apply() }

    var username: String?
        get() = prefs.getString(KEY_USERNAME, null)?.trim()?.takeIf { it.isNotEmpty() }
        set(value) { prefs.edit().putString(KEY_USERNAME, value?.trim()?.takeIf { it.isNotEmpty() }).apply() }

    var serverUrl: String
        get() = prefs.getString(KEY_SERVER_URL, null)?.trim()?.takeIf { it.isNotEmpty() }
            ?: DEFAULT_SERVER_URL
        set(value) { prefs.edit().putString(KEY_SERVER_URL, value.trim()).apply() }

    /** Stable unique device ID for this phone on the account. */
    val deviceId: String
        get() {
            var id = prefs.getString(KEY_DEVICE_ID, null)
            if (id.isNullOrBlank()) {
                id = "dev_" + UUID.randomUUID().toString().replace("-", "").take(12)
                prefs.edit().putString(KEY_DEVICE_ID, id).apply()
            }
            return id
        }

    /** System device model name (e.g. "Galaxy A06", "SM-A065F"). */
    val systemDeviceName: String
        get() = Build.MODEL ?: "Android Device"

    /** User-editable device alias (defaults to system model name). */
    var deviceAlias: String
        get() = prefs.getString(KEY_ALIAS, null)?.trim()?.takeIf { it.isNotEmpty() } ?: systemDeviceName
        set(value) {
            val v = value.trim()
            if (v.isEmpty() || v == systemDeviceName) {
                prefs.edit().remove(KEY_ALIAS).apply()
            } else {
                prefs.edit().putString(KEY_ALIAS, v).apply()
            }
        }

    var lastRefusedCaller: String?
        get() = prefs.getString(KEY_REFUSED, null)
        set(value) { prefs.edit().putString(KEY_REFUSED, value).apply() }

    var lastCommandSummary: String?
        get() = prefs.getString(KEY_LAST_CMD, null)
        set(value) { prefs.edit().putString(KEY_LAST_CMD, value).apply() }

    var lastSyncTimestamp: Long
        get() = prefs.getLong(KEY_LAST_SYNC, 0L)
        set(value) { prefs.edit().putLong(KEY_LAST_SYNC, value).apply() }

    /** Allows other signed-in devices on the same account to run inference on this phone over BLE. */
    var peerHostingEnabled: Boolean
        get() = prefs.getBoolean(KEY_PEER_HOSTING_ENABLED, true)
        set(value) { prefs.edit().putBoolean(KEY_PEER_HOSTING_ENABLED, value).apply() }

    companion object {
        const val DEFAULT_SERVER_URL = "https://stuff-shallowfind-worker.elicampbell938.workers.dev"
        private const val KEY_API = "deepseek_key"
        private const val KEY_API_DIRTY_FOR_SERVER = "deepseek_key_dirty_for_server"
        private const val KEY_TOKEN = "account_token"
        private const val KEY_USERNAME = "account_username"
        private const val KEY_SERVER_URL = "server_url"
        private const val KEY_DEVICE_ID = "device_id"
        private const val KEY_ALIAS = "device_alias"
        private const val KEY_REFUSED = "last_refused_caller"
        private const val KEY_LAST_CMD = "last_cmd_summary"
        private const val KEY_LAST_SYNC = "last_sync_timestamp"
        private const val KEY_PEER_HOSTING_ENABLED = "peer_hosting_enabled"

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
}
