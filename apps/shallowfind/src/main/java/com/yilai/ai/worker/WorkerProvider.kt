package com.yilai.ai.worker

import android.content.ContentProvider
import android.content.ContentValues
import android.content.pm.PackageManager
import android.database.Cursor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Binder
import android.os.Bundle
import android.os.Process
import com.yilai.ai.worker.chat.ChatJobs
import com.yilai.ai.worker.chat.ChatRequest
import org.json.JSONArray
import org.json.JSONObject

/**
 * The contract surface for `com.yilai.ai` (see WORKER-PROTOCOL.md).
 *
 * - `describe` / `fetch`: context items and service capabilities.
 * - `chat.status` / `chat.start` / `chat.poll` / `chat.cancel`: runs a model request on this phone's
 *   internet connection when the Mac bridge has none.
 * - `account.sync` / `device.info` / `cmd.run`: syncs account & device identity and runs deep actions.
 */
class WorkerProvider : ContentProvider() {

    private val settings by lazy { WorkerSettings(requireNotNull(context)) }

    override fun onCreate(): Boolean {
        context?.let { ctx ->
            val ws = WorkerSettings(ctx)
            if (ws.lastRefusedCaller == "com.android.shell") {
                ws.lastRefusedCaller = null
            }
        }
        return true
    }

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? = when (method) {
        METHOD_DESCRIBE -> payload(describe())
        METHOD_FETCH -> guarded { payload(fetchItem(arg, extras)) }
        METHOD_DEVICE_INFO -> guarded { payload(deviceInfo()) }
        METHOD_CHAT_STATUS -> guarded { payload(chatStatus()) }
        METHOD_CHAT_START -> guarded { payload(chatStart(arg)) }
        METHOD_CHAT_POLL -> guarded { payload(chatPoll(arg, extras)) }
        METHOD_CHAT_CANCEL -> guarded { ChatJobs.cancel(arg); payload(JSONObject().put("ok", true)) }
        METHOD_ACCOUNT_SYNC -> guarded { payload(accountSync(arg, extras)) }
        METHOD_CMD_RUN -> guarded { payload(cmdRun(arg, extras)) }
        METHOD_PEER_MODELS_CHANGED -> guarded {
            context?.let { WorkerDaemonService.notifyModelsChanged(it) }
            payload(JSONObject().put("ok", true))
        }
        METHOD_UPDATE_START -> guarded {
            val ctx = context ?: return@guarded payload(JSONObject().put("ok", false).put("error", "no_context"))
            payload(WorkerApkUpdater.startUpdates(ctx, arg.orEmpty()))
        }
        METHOD_UPDATE_STATUS -> guarded { payload(WorkerApkUpdater.getStatus(context).toJson()) }
        METHOD_UPDATE_INSTALL -> guarded {
            val ctx = context ?: return@guarded payload(JSONObject().put("ok", false).put("error", "no_context"))
            payload(WorkerApkUpdater.installReady(ctx))
        }
        METHOD_UPDATE_DISMISS -> guarded {
            WorkerApkUpdater.dismiss(context)
            payload(JSONObject().put("ok", true))
        }
        else -> null
    }

    private fun payload(json: JSONObject) = Bundle().apply { putString(KEY_PAYLOAD, json.toString()) }

    private inline fun guarded(block: () -> Bundle): Bundle =
        if (callerAllowed()) block() else payload(JSONObject().put("error", "caller_not_allowed"))

    private fun describe(): JSONObject = JSONObject()
        .put("protocol", PROTOCOL)
        .put("items", JSONArray())
        .put("services", JSONArray().put("chat").put("cmd"))
        .put("deviceId", settings.deviceId)
        .put("alias", settings.deviceAlias)
        .put("systemName", settings.systemDeviceName)
        .put("capabilities", JSONArray().apply {
            DeviceActionExecutor.SUPPORTED_CAPABILITIES.forEach { put(it) }
        })

    private fun deviceInfo(): JSONObject = JSONObject()
        .put("ok", true)
        .put("deviceId", settings.deviceId)
        .put("alias", settings.deviceAlias)
        .put("systemName", settings.systemDeviceName)
        .put("hasKey", settings.apiKey != null)
        .put("hasAccount", !settings.accountToken.isNullOrBlank() && !settings.username.isNullOrBlank())
        .put("username", settings.username ?: "")

    private fun chatStatus(): JSONObject {
        val online = isOnline()
        return JSONObject()
            .put("protocol", PROTOCOL)
            .put("ready", online)
            .put("online", online)
            .put("hasKey", settings.apiKey != null)
    }

    private fun chatStart(arg: String?): JSONObject {
        val request = ChatRequest.parse(arg) ?: return JSONObject().put("error", "bad_request")
        val suppliedKey = runCatching {
            val obj = JSONObject(arg ?: "")
            if (obj.isNull("api_key")) "" else WorkerSettings.sanitizeApiKey(obj.optString("api_key", ""))
        }.getOrDefault("")
        val key = suppliedKey.ifEmpty { settings.apiKey.orEmpty() }
        if (key.isEmpty()) return JSONObject().put("error", "no_key")
        if (!isOnline()) return JSONObject().put("error", "offline")
        val job = ChatJobs.start(request, key) ?: return JSONObject().put("error", "busy")
        return JSONObject().put("id", job.id)
    }

    private fun chatPoll(id: String?, extras: Bundle?): JSONObject {
        val job = ChatJobs.get(id) ?: return JSONObject().put("error", "unknown_job")
        val s = job.snapshot(
            textCursor = extras?.getInt(EXTRA_TEXT_CURSOR, 0) ?: 0,
            reasoningCursor = extras?.getInt(EXTRA_REASONING_CURSOR, 0) ?: 0,
        )
        return JSONObject()
            .put("text", s.text)
            .put("reasoning", s.reasoning)
            .put("text_length", s.textLength)
            .put("reasoning_length", s.reasoningLength)
            .put("done", s.done)
            .put("error", s.error ?: JSONObject.NULL)
            .put("http_status", s.httpStatus ?: JSONObject.NULL)
            .put("finish_reason", s.finishReason ?: JSONObject.NULL)
            .put("billable_tokens", s.billableTokens)
    }

    private fun accountSync(arg: String?, extras: Bundle?): JSONObject {
        val json = runCatching { JSONObject(arg ?: "") }.getOrNull()
        val clear = (json?.optBoolean("clear", false) == true) || (extras?.getBoolean("clear", false) == true)
        if (clear) {
            settings.accountToken = null
            settings.username = null
            context?.let { WorkerDaemonService.refreshPeer(it) }
            return JSONObject()
                .put("ok", true)
                .put("cleared", true)
                .put("deviceId", settings.deviceId)
                .put("alias", settings.deviceAlias)
                .put("systemName", settings.systemDeviceName)
        }

        val clearApiKey = (json?.optBoolean("clear_api_key", false) == true) || (extras?.getBoolean("clear_api_key", false) == true)
        val syncApiKeyOnly = (json?.optBoolean("sync_api_key_only", false) == true) || (extras?.getBoolean("sync_api_key_only", false) == true)
        val rawApiKey = if (json?.has("api_key") == true && !json.isNull("api_key")) {
            json.optString("api_key", "")
        } else {
            extras?.getString("api_key")
        }
        val apiKey = rawApiKey?.let { WorkerSettings.sanitizeApiKey(it) }?.ifEmpty { null }

        if (clearApiKey) {
            settings.apiKey = null
        } else if (apiKey != null) {
            settings.apiKey = apiKey
        }

        if (!syncApiKeyOnly) {
            val token = json?.optString("token", "")?.ifEmpty { null } ?: extras?.getString("token")
            val username = json?.optString("username", "")?.ifEmpty { null } ?: extras?.getString("username")
            val serverUrl = json?.optString("server_url", "")?.ifEmpty { null } ?: extras?.getString("server_url")

            token?.let { settings.accountToken = it }
            username?.let { settings.username = it }
            serverUrl?.let { settings.serverUrl = it }

            context?.let { ctx ->
                WorkerDaemonService.refreshPeer(ctx)
            }
        }

        return JSONObject()
            .put("ok", true)
            .put("deviceId", settings.deviceId)
            .put("alias", settings.deviceAlias)
            .put("systemName", settings.systemDeviceName)
            .put("hasKey", settings.apiKey != null)
    }

    private fun fetchItem(id: String?, extras: Bundle?): JSONObject {
        val ctx = context ?: return JSONObject()
        val action = id?.trim().orEmpty()
        if (action.isEmpty()) return JSONObject()
        val params = extras?.getString("params").orEmpty()
        val output = kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeoutOrNull(PROVIDER_CMD_TIMEOUT_MS) {
                DeviceActionExecutor.execute(ctx, action, params)
            } ?: "Timed out waiting for $action"
        }
        return JSONObject()
            .put("id", action)
            .put("kind", "text")
            .put("label", action)
            .put("data", output)
            .put("updatedAt", System.currentTimeMillis())
    }

    private fun cmdRun(arg: String?, extras: Bundle?): JSONObject {
        val ctx = context ?: return JSONObject().put("error", "no_context")
        val json = runCatching { JSONObject(arg ?: "") }.getOrNull()
        val action = json?.optString("action", "")?.ifEmpty { null } ?: extras?.getString("action") ?: arg.orEmpty()
        val argument = json?.optString("arg", "") ?: extras?.getString("arg") ?: ""

        val result = kotlinx.coroutines.runBlocking {
            kotlinx.coroutines.withTimeoutOrNull(PROVIDER_CMD_TIMEOUT_MS) {
                DeviceActionExecutor.execute(ctx, action, argument)
            } ?: "Timed out waiting for $action"
        }
        settings.lastCommandSummary = "$action: $result"
        return JSONObject()
            .put("ok", true)
            .put("result", result)
    }

    private fun isOnline(): Boolean {
        val manager = context?.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = manager.getNetworkCapabilities(manager.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    private fun callerAllowed(): Boolean {
        val ctx = context ?: return false
        val uid = Binder.getCallingUid()
        // Allow own process, root (0), and adb shell (2000 = Process.SHELL_UID)
        if (uid == Process.myUid() || uid == 0 || uid == Process.SHELL_UID) return true
        val packages = ctx.packageManager.getPackagesForUid(uid).orEmpty()
        if (packages.contains("com.android.shell")) return true
        // Device control lives in this app, so nothing outside it needs the provider.
        settings.lastRefusedCaller = packages.firstOrNull() ?: "uid $uid"
        return false
    }

    // Not a data provider: everything below is intentionally inert.
    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0

    companion object {
        const val PROTOCOL = 1
        const val AI_APP_PACKAGE = "com.yilai.ai"
        const val KEY_PAYLOAD = "payload"
        const val METHOD_DESCRIBE = "describe"
        const val METHOD_FETCH = "fetch"
        const val METHOD_DEVICE_INFO = "device.info"
        const val METHOD_CHAT_STATUS = "chat.status"
        const val METHOD_CHAT_START = "chat.start"
        const val METHOD_CHAT_POLL = "chat.poll"
        const val METHOD_CHAT_CANCEL = "chat.cancel"
        const val METHOD_ACCOUNT_SYNC = "account.sync"
        const val METHOD_CMD_RUN = "cmd.run"
        const val METHOD_PEER_MODELS_CHANGED = "peer.models_changed"
        const val METHOD_UPDATE_START = "update.start"
        const val METHOD_UPDATE_STATUS = "update.status"
        const val METHOD_UPDATE_INSTALL = "update.install"
        const val METHOD_UPDATE_DISMISS = "update.dismiss"
        const val EXTRA_TEXT_CURSOR = "text_cursor"
        const val EXTRA_REASONING_CURSOR = "reasoning_cursor"
        private const val PROVIDER_CMD_TIMEOUT_MS = 15_000L
    }
}
