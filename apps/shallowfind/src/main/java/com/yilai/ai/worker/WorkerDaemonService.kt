package com.yilai.ai.worker

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.bluetooth.BluetoothAdapter
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.content.ContextCompat
import com.yilai.ai.worker.peer.PeerGattServerManager
import com.yilai.ai.worker.peer.PeerHostUiState
import com.yilai.ai.worker.peer.PeerShallowFindBridge
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.URL

/**
 * Always-on background daemon service:
 * - Runs with a clean, minimal notification ("ShallowFind · Connected")
 * - Registers device presence and capabilities on the user account
 * - Syncs the Worker DeepSeek API key bidirectionally
 * - Polls for and executes cross-device actions in the background
 * - Automatically clears credentials if remotely signed out (401)
 */
class WorkerDaemonService : Service() {

    private val serviceJob = Job()
    private val scope = CoroutineScope(Dispatchers.IO + serviceJob)
    private val settings by lazy { WorkerSettings(this) }
    private lateinit var shallowFindBridge: PeerShallowFindBridge
    private lateinit var peerGattServer: PeerGattServerManager
    private val wakeSignal = Channel<Unit>(Channel.CONFLATED)
    private var networkCallback: ConnectivityManager.NetworkCallback? = null
    private var btReceiverRegistered = false

    private val btStateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == BluetoothAdapter.ACTION_STATE_CHANGED) {
                lastPeerRefreshTime = 0L
                wakeSignal.trySend(Unit)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        DeviceActionExecutor.init(this)
        shallowFindBridge = PeerShallowFindBridge(this)
        peerGattServer = PeerGattServerManager(this, settings, shallowFindBridge)
        scope.launch {
            peerGattServer.uiState.collect { st ->
                _peerState.value = st
            }
        }
        createNotificationChannel()
        startForegroundNotification(allowConnectedDevice = false)
        registerSystemWakeSignals()
        peerGattServer.startOrRefresh()
        startDaemonLoop()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val fromBoot = intent?.getBooleanExtra(EXTRA_FROM_BOOT, false) == true
        startForegroundNotification(allowConnectedDevice = !fromBoot)
        when (intent?.action) {
            ACTION_MODELS_CHANGED -> peerGattServer.onModelsChanged()
            ACTION_REFRESH_PEER -> {
                lastPeerRefreshTime = 0L
                peerGattServer.boostHighPowerAdvertising()
            }
            else -> {
                lastPeerRefreshTime = 0L
                if (!fromBoot) {
                    peerGattServer.boostHighPowerAdvertising()
                } else {
                    peerGattServer.startOrRefresh()
                }
            }
        }
        wakeSignal.trySend(Unit)
        return START_STICKY
    }

    override fun onDestroy() {
        unregisterSystemWakeSignals()
        peerGattServer.close()
        serviceJob.cancel()
        super.onDestroy()
    }

    private fun registerSystemWakeSignals() {
        val cm = getSystemService(ConnectivityManager::class.java)
        if (cm != null && networkCallback == null) {
            val cb = object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    lastPeerRefreshTime = 0L
                    wakeSignal.trySend(Unit)
                }
                override fun onLost(network: Network) {
                    lastPeerRefreshTime = 0L
                    wakeSignal.trySend(Unit)
                }
            }
            if (runCatching { cm.registerDefaultNetworkCallback(cb) }.isSuccess) {
                networkCallback = cb
            }
        }
        if (!btReceiverRegistered) {
            runCatching {
                registerReceiver(btStateReceiver, IntentFilter(BluetoothAdapter.ACTION_STATE_CHANGED))
                btReceiverRegistered = true
            }
        }
    }

    private fun unregisterSystemWakeSignals() {
        networkCallback?.let { cb ->
            runCatching { getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(cb) }
            networkCallback = null
        }
        if (btReceiverRegistered) {
            runCatching { unregisterReceiver(btStateReceiver) }
            btReceiverRegistered = false
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Worker Service",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Keeps the AI background worker active"
                setShowBadge(false)
            }
            val nm = getSystemService(NotificationManager::class.java)
            nm?.createNotificationChannel(channel)
        }
    }

    private fun postBluetoothPermissionReminder() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName) ?: return
        val pi = PendingIntent.getActivity(
            this,
            1,
            launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val nm = getSystemService(NotificationManager::class.java) ?: return
        val notif = Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Enable Nearby BLE Model Hosting")
            .setContentText("Tap to grant Bluetooth Advertise permission so your other devices can use this phone's models.")
            .setSmallIcon(com.yilai.ai.R.mipmap.ic_miniapp_shallowfind)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()
        runCatching { nm.notify(NOTIFICATION_ID + 1, notif) }
    }

    private fun startForegroundNotification(allowConnectedDevice: Boolean = true) {
        val launchIntent = packageManager.getLaunchIntentForPackage(packageName)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, launchIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("ShallowFind")
                .setContentText("Connected")
                .setSmallIcon(com.yilai.ai.R.mipmap.ic_miniapp_shallowfind)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("ShallowFind")
                .setContentText("Connected")
                .setSmallIcon(com.yilai.ai.R.mipmap.ic_miniapp_shallowfind)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val hasBt = allowConnectedDevice && settings.peerHostingEnabled &&
                (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
                    (ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_CONNECT) == PackageManager.PERMISSION_GRANTED &&
                        ContextCompat.checkSelfPermission(this, Manifest.permission.BLUETOOTH_ADVERTISE) == PackageManager.PERMISSION_GRANTED))

            // Keep idle foreground type minimal (avoid holding permanent LOCATION type when idle).
            var fgType = ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            if (hasBt && Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                fgType = fgType or ServiceInfo.FOREGROUND_SERVICE_TYPE_CONNECTED_DEVICE
            }
            runCatching {
                startForeground(NOTIFICATION_ID, notification, fgType)
            }.onFailure {
                runCatching {
                    startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
                }
            }
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    @Volatile private var lastPeerRefreshTime = 0L
    @Volatile private var lastRegisterSignature: String? = null
    @Volatile private var lastSyncedToken: String? = null
    private var promptedBtPermission = false

    private fun startDaemonLoop() {
        scope.launch {
            var pollBackoffMs = ERROR_BACKOFF_MIN_MS
            while (isActive) {
                var didLongPoll = false
                try {
                    val now = System.currentTimeMillis()
                    if (now - lastPeerRefreshTime >= PEER_REFRESH_INTERVAL_MS) {
                        lastPeerRefreshTime = now
                        if (settings.peerHostingEnabled && !settings.accountToken.isNullOrBlank()) {
                            if (!peerGattServer.hasRequiredBlePermissions() && !promptedBtPermission) {
                                promptedBtPermission = true
                                postBluetoothPermissionReminder()
                            } else {
                                if (!peerGattServer.uiState.value.isAdvertising && peerGattServer.uiState.value.connectedBridges == 0) {
                                    startForegroundNotification(allowConnectedDevice = true)
                                }
                                peerGattServer.startOrRefresh()
                            }
                        }
                    }

                    val token = settings.accountToken
                    val base = settings.serverUrl.trimEnd('/')
                    if (!token.isNullOrBlank() && isOnline()) {
                        if (token != lastSyncedToken) {
                            lastSyncedToken = token
                            lastRegisterTime = 0L
                            settings.lastSyncTimestamp = 0L
                        }
                        // 1. Register device only when permissions/alias/version change or every 10 minutes
                        registerDevice(base, token)

                        // 2. Sync API key infrequently (every 30 minutes) unless token just changed
                        if (settings.accountToken != null) {
                            syncApiKey(base, token)
                        }

                        // 3. Long-poll commands (?wait=50) so commands still arrive immediately with ~70% fewer requests
                        if (settings.accountToken != null) {
                            didLongPoll = pollAndExecuteCommands(base, token)
                        }
                    }
                } catch (_: Throwable) {
                    // Silent retry with backoff below
                }
                if (didLongPoll) {
                    pollBackoffMs = ERROR_BACKOFF_MIN_MS
                    withTimeoutOrNull(15_000L) { wakeSignal.receive() }
                } else {
                    val sleepMs = if (settings.accountToken.isNullOrBlank() || !isOnline()) {
                        pollBackoffMs = ERROR_BACKOFF_MIN_MS
                        IDLE_OFFLINE_WAIT_MS
                    } else {
                        val cur = pollBackoffMs
                        pollBackoffMs = (pollBackoffMs * 2).coerceAtMost(ERROR_BACKOFF_MAX_MS)
                        cur
                    }
                    withTimeoutOrNull(sleepMs) { wakeSignal.receive() }
                }
            }
        }
    }

    private fun isOnline(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    private fun handleRemoteSignOut() {
        settings.accountToken = null
        settings.username = null
        settings.lastCommandSummary = "Signed out remotely from account"
        lastRegisterTime = 0L
        lastRegisterSignature = null
        lastSyncedToken = null
    }

    private fun registerDevice(base: String, token: String) {
        val now = System.currentTimeMillis()
        val audit = DeviceActionExecutor.auditPermissions(this)
        val verName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "2.4.1"
        }.getOrDefault("2.4.1")
        val signature = "${settings.deviceAlias}|$verName|${audit.granted.joinToString(",")}|${audit.missing.joinToString(",")}"
        if (signature == lastRegisterSignature && (now - lastRegisterTime) < REGISTER_INTERVAL_MS) return

        val body = JSONObject().apply {
            put("id", settings.deviceId)
            put("alias", settings.deviceAlias)
            put("systemName", settings.systemDeviceName)
            put("platform", "android")
            put("appVersion", verName)
            put("capabilities", JSONArray().apply {
                DeviceActionExecutor.SUPPORTED_CAPABILITIES.forEach { put(it) }
            })
            put("permissions", JSONObject().apply {
                put("granted", JSONArray(audit.granted))
                put("missing", JSONArray(audit.missing))
            })
        }

        val resp = postJson("$base/ai/devices/register", body.toString(), token)
        if (resp != null) {
            val serverAlias = resp.optString("serverAlias", "").trim()
            if (serverAlias.isNotEmpty() && serverAlias != settings.deviceAlias) {
                settings.deviceAlias = serverAlias
            }
            lastRegisterTime = now
            lastRegisterSignature = signature
        }
    }

    private fun syncApiKey(base: String, token: String) {
        val now = System.currentTimeMillis()
        val dirty = settings.apiKeyDirtyForServer
        if (!dirty && now - settings.lastSyncTimestamp < KEY_SYNC_INTERVAL_MS) return

        val localKey = settings.apiKey.orEmpty()
        if (dirty) {
            val pushed = postJson("$base/ai/worker/key", JSONObject().put("api_key", localKey).toString(), token)
            if (pushed != null) {
                settings.apiKeyDirtyForServer = false
                settings.lastSyncTimestamp = now
            }
            return
        }
        val serverResp = getJson("$base/ai/worker/key", token)
        if (serverResp != null) {
            val serverKey = com.yilai.ai.worker.WorkerSettings.sanitizeApiKey(serverResp.optString("key", ""))
            if (serverKey.isNotEmpty() && localKey.isEmpty()) {
                settings.applyServerApiKey(serverKey)
            } else if (localKey.isNotEmpty() && serverKey.isEmpty()) {
                postJson("$base/ai/worker/key", JSONObject().put("api_key", localKey).toString(), token)
            }
            settings.lastSyncTimestamp = now
        }
    }

    private fun pollAndExecuteCommands(base: String, token: String): Boolean {
        val url = "$base/ai/devices/poll?deviceId=${settings.deviceId}&wait=0"
        val resp = getJson(url, token, readTimeoutMs = 15_000) ?: return false
        val serverAlias = resp.optString("serverAlias", "").trim()
        if (serverAlias.isNotEmpty() && serverAlias != settings.deviceAlias) {
            settings.deviceAlias = serverAlias
        }
        val commands = resp.optJSONArray("commands") ?: return true
        val pm = getSystemService(PowerManager::class.java)

        for (i in 0 until commands.length()) {
            val cmd = commands.optJSONObject(i) ?: continue
            val cmdId = cmd.optString("cmdId", "")
            val action = cmd.optString("action", "")
            val arg = cmd.optString("arg", "")

            if (cmdId.isNotEmpty() && action.isNotEmpty()) {
                scope.launch {
                    val wakeMs = if (action == "api_relay") 150_000L else 30_000L
                    val wl = runCatching {
                        pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Worker:Cmd:$cmdId")?.apply {
                            setReferenceCounted(false)
                            acquire(wakeMs)
                        }
                    }.getOrNull()
                    try {
                        val output = DeviceActionExecutor.execute(this@WorkerDaemonService, action, arg)
                        settings.lastCommandSummary = "$action: $output"

                        val resultPayload = JSONObject().apply {
                            put("cmdId", cmdId)
                            put("status", "ok")
                            put("result", output)
                        }
                        postJson("$base/ai/devices/command_result", resultPayload.toString(), token)
                    } catch (t: Throwable) {
                        val errPayload = JSONObject().apply {
                            put("cmdId", cmdId)
                            put("status", "error")
                            put("result", "Execution error: ${t.message ?: t.javaClass.simpleName}")
                        }
                        postJson("$base/ai/devices/command_result", errPayload.toString(), token)
                    } finally {
                        runCatching { if (wl?.isHeld == true) wl.release() }
                    }
                }
            }
        }
        return true
    }

    private fun postJson(urlStr: String, json: String, token: String): JSONObject? = runCatching {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 8_000
                readTimeout = 8_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("X-Device-Id", settings.deviceId)
                setRequestProperty("X-Device-Name", settings.deviceAlias)
            }
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            if (code == 401) {
                handleRemoteSignOut()
                null
            } else if (code in 200..299) {
                val reply = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                JSONObject(reply)
            } else null
        } finally {
            conn?.disconnect()
        }
    }.getOrNull()

    private fun getJson(urlStr: String, token: String, readTimeoutMs: Int = 8_000): JSONObject? = runCatching {
        var conn: HttpURLConnection? = null
        try {
            conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 8_000
                readTimeout = readTimeoutMs
                setRequestProperty("Accept", "application/json")
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("X-Device-Id", settings.deviceId)
                setRequestProperty("X-Device-Name", settings.deviceAlias)
            }
            val code = conn.responseCode
            if (code == 401) {
                handleRemoteSignOut()
                null
            } else if (code in 200..299) {
                val reply = BufferedReader(InputStreamReader(conn.inputStream, Charsets.UTF_8)).use { it.readText() }
                JSONObject(reply)
            } else null
        } finally {
            conn?.disconnect()
        }
    }.getOrNull()

    companion object {
        private const val CHANNEL_ID = "ai_worker_daemon"
        private const val NOTIFICATION_ID = 2026
        private const val IDLE_OFFLINE_WAIT_MS = 60_000L
        private const val ERROR_BACKOFF_MIN_MS = 5_000L
        private const val ERROR_BACKOFF_MAX_MS = 60_000L
        private const val PEER_REFRESH_INTERVAL_MS = 180_000L
        private const val REGISTER_INTERVAL_MS = 600_000L
        private const val KEY_SYNC_INTERVAL_MS = 1_800_000L
        private const val EXTRA_FROM_BOOT = "from_boot"
        const val ACTION_REFRESH_PEER = "com.yilai.ai.worker.ACTION_REFRESH_PEER"
        const val ACTION_MODELS_CHANGED = "com.yilai.ai.worker.ACTION_MODELS_CHANGED"

        @Volatile private var lastRegisterTime = 0L

        private val _peerState = MutableStateFlow(PeerHostUiState())
        val peerState: StateFlow<PeerHostUiState> = _peerState.asStateFlow()

        fun start(context: Context, fromBoot: Boolean = false) {
            val intent = Intent(context, WorkerDaemonService::class.java).apply {
                putExtra(EXTRA_FROM_BOOT, fromBoot)
            }
            startCompat(context, intent)
        }

        /** miniOS switching AI off is the one caller: nothing else should take the daemon down. */
        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, WorkerDaemonService::class.java)) }
        }

        fun refreshPeer(context: Context) {
            val intent = Intent(context, WorkerDaemonService::class.java).apply {
                action = ACTION_REFRESH_PEER
            }
            startCompat(context, intent)
        }

        fun notifyModelsChanged(context: Context) {
            val intent = Intent(context, WorkerDaemonService::class.java).apply {
                action = ACTION_MODELS_CHANGED
            }
            startCompat(context, intent)
        }

        private fun startCompat(context: Context, intent: Intent) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    context.startForegroundService(intent)
                } else {
                    context.startService(intent)
                }
            }
        }
    }
}
