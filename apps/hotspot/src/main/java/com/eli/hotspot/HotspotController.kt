package com.eli.hotspot

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.wifi.WifiManager
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.yilai.stuff.core.StuffHotspotLink
import com.yilai.stuff.core.hotspot.HotspotNfcCodec
import com.yilai.stuff.core.hotspot.HotspotNfcPayload
import com.yilai.stuff.core.hotspot.HotspotNfcReader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Everything the hotspot screen draws, in one snapshot. */
data class HotspotUiState(
    val loading: Boolean = true,
    val running: Boolean = false,
    val starting: Boolean = false,
    val ssid: String = "",
    val passphrase: String = "",
    val ip: String = "",
    val clients: Int = 0,
    val connectedClients: List<String> = emptyList(),
    val nearbyName: String? = null,
    val scanning: Boolean = false,
    val joining: Boolean = false,
    val connectedHost: String? = null,
    val vpnActive: Boolean = false,
    val nfcReady: Boolean = false,
    val nfcStatus: String? = null,
    val qr: Bitmap? = null,
    val error: String? = null,
    val permissionsMissing: Boolean = false,
    val joinRetry: JoinRetry? = null
)

/** A nearby host whose auto-join failed and is waiting for its password to be typed in again. */
data class JoinRetry(val displayName: String)

/**
 * Hotspot controller shared by the standalone Hotspot screen and Settings -> Connections.
 */
class HotspotController(
    private val activity: androidx.activity.ComponentActivity,
    private val scope: CoroutineScope = activity.lifecycleScope,
    private val permissionRequester: ((Array<String>) -> Unit)? = null
) {
    var state by mutableStateOf(HotspotUiState())
        private set
    var identityName by mutableStateOf(HotspotIdentity.name(activity))
        private set
    var identityPass by mutableStateOf(HotspotIdentity.password(activity))
        private set

    private var hotspotService: HotspotForegroundService? = null
    private var isBound = false
    private val bleManager = BleManager(activity)
    private var nearbyDevice: BluetoothDevice? = null
    private var pendingJoin: PendingJoin? = null
    private var nfcReceiverRegistered = false
    private val trackedJobs = mutableListOf<Job>()
    private var qrJob: Job? = null

    private class PendingJoin(
        val creds: StuffHotspotLink.Credentials,
        val friendlyPass: String
    )

    private val nfcSharedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            state = state.copy(nfcStatus = "Shared over NFC")
        }
    }

    private val serviceListener = object : HotspotForegroundService.ServiceListener {
        override fun onHotspotStatusChanged(running: Boolean, info: HotspotManager.HotspotInfo?) {
            activity.runOnUiThread { render(running, info) }
        }

        override fun onClientsChanged(count: Int, names: List<String>) {
            activity.runOnUiThread {
                state = state.copy(clients = count, connectedClients = names)
            }
        }

        override fun onError(error: Int) {
            activity.runOnUiThread {
                val message = when (error) {
                    WifiManager.LocalOnlyHotspotCallback.ERROR_NO_CHANNEL ->
                        "No Wi-Fi channel available for hotspot right now."
                    WifiManager.LocalOnlyHotspotCallback.ERROR_INCOMPATIBLE_MODE ->
                        "Hotspot is incompatible with the current Wi-Fi mode."
                    WifiManager.LocalOnlyHotspotCallback.ERROR_TETHERING_DISALLOWED ->
                        "Hotspot tethering is disallowed on this device."
                    WifiManager.LocalOnlyHotspotCallback.ERROR_GENERIC ->
                        "Hotspot failed to start. Try again."
                    else -> "Hotspot failed to start."
                }
                state = state.copy(running = false, starting = false, error = message)
            }
        }
    }

    private val connection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName?, service: android.os.IBinder?) {
            if (!isBound) return
            val binder = service as? HotspotForegroundService.LocalBinder
            if (binder == null) {
                state = state.copy(loading = false, error = "Hotspot service unavailable")
                return
            }
            val s = binder.getService()
            hotspotService = s
            s.listener = serviceListener
            render(s.isServiceRunning, s.hotspotInfo)
            state = state.copy(
                clients = s.getActiveClientCount(),
                connectedClients = s.getConnectedClientNames()
            )
            refreshPermissions()
        }

        override fun onServiceDisconnected(name: android.content.ComponentName?) {
            hotspotService = null
            state = state.copy(running = false, starting = false, connectedClients = emptyList(), clients = 0)
        }
    }

    init {
        trackedJobs += scope.launch {
            StuffHotspotLink.connectedHostName.collectLatest { host ->
                state = state.copy(connectedHost = host, joining = false)
            }
        }
        trackedJobs += scope.launch {
            StuffHotspotLink.vpnActive.collectLatest { active ->
                state = state.copy(vpnActive = active)
            }
        }
        trackedJobs += scope.launch {
            StuffHotspotLink.statusMessage.collectLatest { msg ->
                if (msg != null && msg.startsWith("Could not")) {
                    state = state.copy(joining = false, error = msg)
                }
            }
        }
    }

    fun onStart() {
        identityName = HotspotIdentity.name(activity)
        identityPass = HotspotIdentity.password(activity)
        refreshPermissions()
        state = state.copy(nfcReady = HotspotNfcReader.isNfcEnabled(activity))
        registerNfcReceiver()
        bindService()
    }

    fun onStop() {
        bleManager.stopDiscovery()
        if (state.scanning) state = state.copy(scanning = false)
        unregisterNfcReceiver()
        if (isBound) {
            hotspotService?.listener = null
            runCatching { activity.unbindService(connection) }
            isBound = false
            hotspotService = null
        }
    }

    fun onDestroy() {
        qrJob?.cancel()
        qrJob = null
        trackedJobs.forEach { it.cancel() }
        trackedJobs.clear()
        unregisterNfcReceiver()
        if (isBound) {
            hotspotService?.listener = null
            runCatching { activity.unbindService(connection) }
            isBound = false
            hotspotService = null
        }
    }

    private fun registerNfcReceiver() {
        if (nfcReceiverRegistered) return
        val filter = IntentFilter(HotspotNfcCodec.ACTION_NFC_SHARED)
        ContextCompat.registerReceiver(
            activity,
            nfcSharedReceiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
        nfcReceiverRegistered = true
    }

    private fun unregisterNfcReceiver() {
        if (!nfcReceiverRegistered) return
        runCatching { activity.unregisterReceiver(nfcSharedReceiver) }
        nfcReceiverRegistered = false
    }

    private fun bindService() {
        if (isBound) return
        val intent = Intent(activity, HotspotForegroundService::class.java)
        val ok = runCatching {
            activity.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        }.getOrDefault(false)
        if (ok) {
            isBound = true
        } else {
            state = state.copy(loading = false, error = "Hotspot service unavailable")
        }
    }

    fun retry() {
        if (!isBound) {
            state = state.copy(error = null, loading = true)
            bindService()
            return
        }
        state = state.copy(error = null)
        setToggle(true)
    }

    fun saveIdentity(name: String, pass: String) {
        HotspotIdentity.save(activity, name, pass)
        identityName = HotspotIdentity.name(activity)
        identityPass = HotspotIdentity.password(activity)
        Toast.makeText(activity, "Saved", Toast.LENGTH_SHORT).show()
    }

    fun setToggle(on: Boolean) {
        if (on) {
            if (state.running || state.starting) return
            if (hotspotService?.isServiceRunning == true) return
            state = state.copy(error = null, nfcStatus = null)
            checkPermissionsAndStart()
        } else {
            if (!state.running) return
            toggleHotspot(false)
        }
    }

    private fun requiredPermissions(): List<String> = listOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION,
        Manifest.permission.BLUETOOTH_SCAN,
        Manifest.permission.BLUETOOTH_ADVERTISE,
        Manifest.permission.BLUETOOTH_CONNECT,
        Manifest.permission.NEARBY_WIFI_DEVICES,
        Manifest.permission.POST_NOTIFICATIONS
    )

    private fun refreshPermissions() {
        val missing = requiredPermissions().any {
            !com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(activity, "hotspot", it)
        }
        if (state.permissionsMissing != missing) {
            state = state.copy(permissionsMissing = missing)
        }
    }

    private fun checkPermissionsAndStart() {
        val missing = requiredPermissions().filter {
            !com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(activity, "hotspot", it)
        }
        if (missing.isEmpty()) {
            toggleHotspot(true)
        } else if (permissionRequester != null) {
            permissionRequester.invoke(missing.toTypedArray())
        } else {
            com.yilai.stuff.core.requestStuffPermissionsDialog(
                activity = activity,
                miniAppId = "hotspot",
                permissions = missing.toTypedArray(),
                requestCode = REQUEST_CODE_PERMISSIONS,
                onGranted = { toggleHotspot(true) },
                onDenied = {
                    state = state.copy(running = false, starting = false)
                    refreshPermissions()
                }
            )
        }
    }

    fun onRequestPermissionsResult(requestCode: Int, grantResults: IntArray) {
        if (requestCode != REQUEST_CODE_PERMISSIONS) return
        if (grantResults.isNotEmpty() && grantResults.all { it == PackageManager.PERMISSION_GRANTED }) {
            toggleHotspot(true)
        } else {
            state = state.copy(running = false, starting = false)
        }
        refreshPermissions()
    }

    private fun toggleHotspot(start: Boolean) {
        val intent = Intent(activity, HotspotForegroundService::class.java)
        if (start) {
            intent.action = HotspotForegroundService.ACTION_START
            state = state.copy(starting = true, error = null)
            runCatching { activity.startForegroundService(intent) }.onFailure {
                state = state.copy(starting = false, error = "Hotspot failed to start")
            }
        } else {
            intent.action = HotspotForegroundService.ACTION_STOP
            state = state.copy(running = false, starting = false, connectedClients = emptyList(), clients = 0)
            runCatching { activity.startService(intent) }
        }
    }

    fun onNfcPayload(payload: HotspotNfcPayload) {
        if (state.running || state.starting) return
        state = state.copy(joining = true, error = null, nfcStatus = "Joining ${payload.name}…")
        val creds = StuffHotspotLink.Credentials(
            ssid = payload.ssid,
            passphrase = payload.passphrase,
            hostIp = payload.hostIp,
            name = payload.name,
            httpPort = payload.httpPort,
            socksPort = payload.socksPort,
            dnsPort = payload.dnsPort
        )
        joinWithCredentials(creds, friendlyPass = "", allowRetry = true)
    }

    fun joinNearby(password: String) {
        val device = nearbyDevice ?: return
        if (state.joining) return
        state = state.copy(joining = true, joinRetry = null, error = null)
        val requested = runCatching {
            bleManager.requestConnection(device, password) { result ->
                activity.runOnUiThread {
                    if (result == null) {
                        state = state.copy(joining = false)
                        Toast.makeText(activity, "Wrong password", Toast.LENGTH_SHORT).show()
                        return@runOnUiThread
                    }
                    val parts = result.split("|")
                    if (parts.size >= 2) {
                        val ssid = parts[0].trim()
                        val realPass = parts[1].trim()
                        val hostIp = parts.getOrNull(2)?.trim().orEmpty()
                        val friendlyName = parts.getOrNull(3)?.trim().orEmpty().ifBlank { ssid }
                        val friendlyPass = parts.getOrNull(4)?.trim().orEmpty()
                        val creds = StuffHotspotLink.Credentials(
                            ssid = ssid,
                            passphrase = realPass,
                            hostIp = hostIp,
                            name = friendlyName
                        )
                        joinWithCredentials(creds, friendlyPass, allowRetry = true)
                    } else {
                        state = state.copy(joining = false)
                    }
                }
            }
        }.isSuccess
        if (!requested) {
            state = state.copy(joining = false)
            Toast.makeText(activity, "Host unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    fun submitJoinPassword(entered: String) {
        val join = pendingJoin ?: return
        val password = entered.trim()
        val actual = if (join.friendlyPass.isNotBlank() && password == join.friendlyPass) {
            join.creds.passphrase
        } else {
            password
        }
        pendingJoin = null
        state = state.copy(joinRetry = null, joining = true)
        joinWithCredentials(join.creds.copy(passphrase = actual), join.friendlyPass, allowRetry = false)
    }

    fun dismissJoinRetry() {
        pendingJoin = null
        state = state.copy(joinRetry = null)
    }

    fun disconnectClient() {
        StuffHotspotLink.leave(activity)
        state = state.copy(connectedHost = null, vpnActive = false, nfcStatus = null)
    }

    private fun joinWithCredentials(
        creds: StuffHotspotLink.Credentials,
        friendlyPass: String,
        allowRetry: Boolean
    ) {
        val started = StuffHotspotLink.join(activity, creds) { status ->
            if (status.startsWith("Connected")) {
                state = state.copy(joining = false, nfcStatus = null)
            } else if (status.startsWith("Could not")) {
                state = state.copy(joining = false, nfcStatus = null)
                if (allowRetry) {
                    pendingJoin = PendingJoin(creds, friendlyPass)
                    state = state.copy(joinRetry = JoinRetry(creds.name))
                } else {
                    ClipboardGuard.copyPassword(activity, "Hotspot Password", creds.passphrase)
                    Toast.makeText(activity, "Connection failed. Password copied.", Toast.LENGTH_SHORT).show()
                }
            }
        }
        if (!started) {
            state = state.copy(joining = false, error = "Could not connect")
        }
    }

    private fun render(running: Boolean, info: HotspotManager.HotspotInfo?) {
        if (running && info != null) {
            bleManager.stopDiscovery()
            state = state.copy(
                loading = false,
                running = true,
                starting = false,
                scanning = false,
                error = null,
                ssid = info.ssid,
                passphrase = info.passphrase,
                ip = info.ipAddress
            )
            generateQRCode(info.ssid, info.passphrase)
        } else if (running) {
            state = state.copy(loading = false, running = false, starting = true, error = null)
        } else {
            state = state.copy(
                loading = false,
                running = false,
                starting = false,
                ssid = "",
                passphrase = "",
                ip = "",
                clients = 0,
                connectedClients = emptyList(),
                qr = null
            )
            startBleDiscovery()
        }
    }

    private fun startBleDiscovery() {
        if (!bleManager.isBluetoothSupported()) return
        if (!hasBluetoothPermissions()) return
        bleManager.listener = object : BleManager.BleListener {
            override fun onConnectionRequest(device: BluetoothDevice, onResult: (Boolean) -> Unit) = Unit

            override fun onHostFound(device: BluetoothDevice, ssid: String?) {
                activity.runOnUiThread {
                    nearbyDevice = device
                    state = state.copy(nearbyName = ssid.orEmpty())
                }
            }
        }
        val started = runCatching { bleManager.startDiscovery() }.getOrDefault(false)
        if (started && !state.scanning) {
            state = state.copy(scanning = true)
        }
    }

    private fun hasBluetoothPermissions(): Boolean =
        com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(
            activity,
            "hotspot",
            Manifest.permission.BLUETOOTH_SCAN
        ) &&
            com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(
                activity,
                "hotspot",
                Manifest.permission.BLUETOOTH_CONNECT
            ) &&
            com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(
                activity,
                "hotspot",
                Manifest.permission.BLUETOOTH_ADVERTISE
            )

    private fun escapeWifiQr(value: String): String =
        value
            .replace("\\", "\\\\")
            .replace(";", "\\;")
            .replace(",", "\\,")
            .replace(":", "\\:")
            .replace("\"", "\\\"")

    private fun generateQRCode(ssid: String, pass: String) {
        qrJob?.cancel()
        qrJob = scope.launch(Dispatchers.Default) {
            try {
                val safeSsid = escapeWifiQr(ssid)
                val safePass = escapeWifiQr(pass)
                val content = "WIFI:S:$safeSsid;T:WPA;P:$safePass;;"
                val size = 1024
                val hints = mutableMapOf<EncodeHintType, Any>()
                hints[EncodeHintType.MARGIN] = 0
                hints[EncodeHintType.ERROR_CORRECTION] =
                    com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.H

                val bitMatrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, 0, 0, hints)
                val matrixWidth = bitMatrix.width
                val matrixHeight = bitMatrix.height
                val marginModules = 4
                val totalModules = matrixWidth + (marginModules * 2)
                val moduleSize = size.toFloat() / totalModules

                val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
                val canvas = Canvas(bitmap)
                val paint = Paint(Paint.ANTI_ALIAS_FLAG)
                canvas.drawColor(Color.WHITE)
                val offset = marginModules * moduleSize

                fun isFinder(x: Int, y: Int): Boolean =
                    (x < 7 && y < 7) ||
                        (x >= matrixWidth - 7 && y < 7) ||
                        (x < 7 && y >= matrixHeight - 7)

                paint.color = Color.BLACK
                val dotRadius = moduleSize / 2 * 0.95f
                for (x in 0 until matrixWidth) {
                    for (y in 0 until matrixHeight) {
                        if (bitMatrix.get(x, y) && !isFinder(x, y)) {
                            val centerX = offset + (x * moduleSize) + (moduleSize / 2)
                            val centerY = offset + (y * moduleSize) + (moduleSize / 2)
                            canvas.drawCircle(centerX, centerY, dotRadius, paint)
                        }
                    }
                }

                fun drawCircularFinder(moduleX: Int, moduleY: Int) {
                    val centerX = offset + (moduleX + 3.5f) * moduleSize
                    val centerY = offset + (moduleY + 3.5f) * moduleSize
                    paint.color = Color.BLACK
                    canvas.drawCircle(centerX, centerY, moduleSize * 3.5f, paint)
                    paint.color = Color.WHITE
                    canvas.drawCircle(centerX, centerY, moduleSize * 2.5f, paint)
                    paint.color = Color.BLACK
                    canvas.drawCircle(centerX, centerY, moduleSize * 1.5f, paint)
                }

                drawCircularFinder(0, 0)
                drawCircularFinder(matrixWidth - 7, 0)
                drawCircularFinder(0, matrixHeight - 7)

                withContext(Dispatchers.Main) {
                    if (state.running && state.ssid == ssid) {
                        state = state.copy(qr = bitmap)
                    }
                }
            } catch (e: Exception) {
                Log.w("HotspotController", "QR generation failed", e)
            }
        }
    }

    companion object {
        const val REQUEST_CODE_PERMISSIONS = 9002
    }
}
