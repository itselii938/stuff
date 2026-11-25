package com.yilai.ai.data

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import org.json.JSONObject

/**
 * Reads what `com.yilai.ai.worker` offers, if that app is installed, and dispatches local
 * deep device actions (`cmd.run`) and account/device identity sync (`account.sync`, `device.info`).
 */
class WorkerBridge(private val context: Context) {

    data class DeviceIdentity(
        val deviceId: String,
        val alias: String,
        val systemName: String,
        val hasAccount: Boolean = false,
        val username: String = "",
    )

    data class CommandResult(
        val ok: Boolean,
        val text: String,
    )

    data class WorkerUpdateStatus(
        val active: Boolean,
        val stage: String,
        val packageName: String,
        val displayName: String,
        val versionName: String,
        val downloadedBytes: Long,
        val totalBytes: Long,
        val apkPath: String?,
        val statusText: String?,
    )

    private val authorityAuthority = WorkerContract.AUTHORITY
    private val capabilitiesUri = Uri.parse("content://$authorityAuthority")

    @Volatile
    private var cachedCapabilities: List<WorkerContract.Capability>? = null

    @Volatile
    private var cachedAt: Long = 0L

    /** True only when the worker's provider actually resolves. */
    fun isAvailable(): Boolean = runCatching {
        context.contentResolver.acquireContentProviderClient(capabilitiesUri)?.use { true } ?: false
    }.getOrDefault(false)

    fun isInstalled(): Boolean = isAvailable()

    fun capabilities(forceRefresh: Boolean = false): List<WorkerContract.Capability> {
        val now = System.currentTimeMillis()
        val cached = cachedCapabilities
        if (!forceRefresh && cached != null && now - cachedAt < CAPABILITY_TTL_MS) return cached
        val raw = call(WorkerContract.METHOD_DESCRIBE, null, null)
            ?.getString(WorkerContract.KEY_CAPABILITIES)
        val parsed = WorkerContract.parseCapabilities(raw)
        cachedCapabilities = parsed
        cachedAt = now
        return parsed
    }

    fun fetch(id: String, params: String? = null): WorkerContract.Item? {
        if (id.isBlank()) return null
        val extras = Bundle().apply {
            params?.let { putString(WorkerContract.KEY_PARAMS, it) }
        }
        val raw = call(WorkerContract.METHOD_FETCH, id, extras)
            ?.getString(WorkerContract.KEY_PAYLOAD)
        return WorkerContract.parseItem(raw)
    }

    /** Queries the worker's stable device ID, alias, and linked account so ShallowSeek and Worker stay in sync. */
    fun deviceIdentity(): DeviceIdentity? = runCatching {
        val raw = call("device.info", null, null)?.getString(WorkerContract.KEY_PAYLOAD) ?: return null
        val obj = JSONObject(raw)
        val id = obj.optString("deviceId", "").trim()
        if (id.isEmpty()) return null
        val sys = obj.optString("systemName", android.os.Build.MODEL ?: "Android Device")
        val alias = obj.optString("alias", sys).ifEmpty { sys }
        val hasAcct = obj.optBoolean("hasAccount", false)
        val user = obj.optString("username", "").trim()
        DeviceIdentity(id, alias, sys, hasAccount = hasAcct, username = user)
    }.getOrNull()

    /** True when AI Worker is installed and linked to the same signed-in account. */
    fun isLinkedToAccount(expectedUsername: String?): Boolean {
        val ident = deviceIdentity() ?: return false
        if (!ident.hasAccount) return false
        val expected = expectedUsername?.trim().orEmpty()
        return expected.isEmpty() || ident.username.equals(expected, ignoreCase = true)
    }

    /** Syncs account credentials (or clears them on sign-out) with the Worker daemon. */
    fun syncAccount(
        token: String?,
        username: String?,
        serverUrl: String?,
        apiKey: String?,
        clear: Boolean = false,
    ): DeviceIdentity? = runCatching {
        val cleanKey = apiKey?.let { SettingsRepository.sanitizeApiKey(it) }
        val extras = Bundle().apply {
            if (clear) {
                putBoolean("clear", true)
            } else {
                token?.let { putString("token", it) }
                username?.let { putString("username", it) }
                serverUrl?.let { putString("server_url", it) }
                cleanKey?.let {
                    putString("api_key", it)
                    if (it.isEmpty()) putBoolean("clear_api_key", true)
                }
            }
        }
        val raw = call("account.sync", token, extras)?.getString(WorkerContract.KEY_PAYLOAD) ?: return null
        val obj = JSONObject(raw)
        val id = obj.optString("deviceId", "").trim()
        if (id.isEmpty()) return null
        val sys = obj.optString("systemName", android.os.Build.MODEL ?: "Android Device")
        val alias = obj.optString("alias", sys).ifEmpty { sys }
        DeviceIdentity(id, alias, sys)
    }.getOrNull()

    /** Syncs only the DeepSeek API key with Worker, even while signed out of Mac/internet. */
    fun syncApiKey(apiKey: String): Boolean = runCatching {
        val cleanKey = SettingsRepository.sanitizeApiKey(apiKey)
        val extras = Bundle().apply {
            putBoolean("sync_api_key_only", true)
            putString("api_key", cleanKey)
            putBoolean("clear_api_key", cleanKey.isEmpty())
        }
        val raw = call("account.sync", null, extras)?.getString(WorkerContract.KEY_PAYLOAD) ?: return@runCatching false
        JSONObject(raw).optBoolean("ok", false)
    }.getOrDefault(false)

    /** Runs a deep hardware/system command (`cmd.run`) through the Worker app's `DeviceActionExecutor`. */
    fun runCommand(action: String, arg: String = ""): CommandResult = runCatching {
        val extras = Bundle().apply {
            putString("action", action)
            putString("arg", arg)
        }
        val payloadJson = JSONObject().apply {
            put("action", action)
            put("arg", arg)
        }.toString()
        val raw = call("cmd.run", payloadJson, extras)?.getString(WorkerContract.KEY_PAYLOAD)
            ?: return@runCatching CommandResult(false, "")
        val obj = JSONObject(raw)
        val ok = obj.optBoolean("ok", false)
        val text = obj.optString("result", obj.optString("text", ""))
        CommandResult(ok, text)
    }.getOrElse { CommandResult(false, "") }

    fun startAppUpdates(targets: List<AppUpdater.AvailableAppUpdate>): Boolean = runCatching {
        val raw = call("update.start", AppUpdater.serializeTargets(targets), null)
            ?.getString(WorkerContract.KEY_PAYLOAD) ?: return@runCatching false
        JSONObject(raw).optBoolean("ok", false)
    }.getOrDefault(false)

    fun pollAppUpdateStatus(): WorkerUpdateStatus? = runCatching {
        val raw = call("update.status", null, null)?.getString(WorkerContract.KEY_PAYLOAD) ?: return@runCatching null
        val obj = JSONObject(raw)
        WorkerUpdateStatus(
            active = obj.optBoolean("active", false),
            stage = obj.optString("stage", "IDLE"),
            packageName = obj.optString("packageName", ""),
            displayName = obj.optString("displayName", ""),
            versionName = obj.optString("versionName", ""),
            downloadedBytes = obj.optLong("downloadedBytes", 0L),
            totalBytes = obj.optLong("totalBytes", 0L),
            apkPath = obj.optString("apkPath", "").takeIf { it.isNotEmpty() && !obj.isNull("apkPath") },
            statusText = obj.optString("statusText", "").takeIf { it.isNotEmpty() && !obj.isNull("statusText") },
        )
    }.getOrNull()

    fun installReadyAppUpdate(): Boolean = runCatching {
        val raw = call("update.install", null, null)?.getString(WorkerContract.KEY_PAYLOAD) ?: return@runCatching false
        JSONObject(raw).optBoolean("ok", false)
    }.getOrDefault(false)

    fun dismissAppUpdate() {
        call("update.dismiss", null, null)
    }

    /** Everything the worker wants attached to this turn, minus anything oversized. */
    fun contextForTurn(): String {
        val capabilities = capabilities()
        if (capabilities.isEmpty()) return ""
        val items = mutableListOf<WorkerContract.Item>()
        for (capability in WorkerContract.autoCandidates(capabilities)) {
            val item = fetch(capability.id) ?: continue
            if (WorkerContract.tooLargeForAuto(item.text)) continue
            items.add(item)
        }
        return WorkerContract.contextBlock(items)
    }

    private fun call(method: String, arg: String?, extras: Bundle?): Bundle? = runCatching {
        context.contentResolver.call(capabilitiesUri, method, arg, extras)
    }.onFailure { error ->
        Log.d(TAG, "worker $method unavailable (${error.javaClass.simpleName})")
    }.getOrNull()

    companion object {
        private const val TAG = "WorkerBridge"
        private const val CAPABILITY_TTL_MS = 60_000L
        const val WORKER_PACKAGE = "com.yilai.ai.worker"
    }
}
