package com.eli.hotspot

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.net.wifi.WifiNetworkSpecifier
import android.provider.Settings
import android.util.Log
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.lifecycleScope
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.time.Duration.Companion.milliseconds

/** Everything the hotspot screen draws, in one snapshot. */
data class HotspotUiState(
    val running: Boolean = false,
    val ssid: String = "",
    val passphrase: String = "",
    val ip: String = "",
    val clients: Int = 0,
    val nearbyName: String? = null,
    val qr: Bitmap? = null,
    val instructions: String = ""
)

/**
 * All of the hotspot's behaviour, pulled out of the activity so the screen can be Compose and the
 * activity can stay a host. Nothing here knows about views.
 */
class HotspotController(private val activity: MainActivity) {

    var state by mutableStateOf(HotspotUiState())
        private set
    var identityName by mutableStateOf(HotspotIdentity.name(activity))
        private set
    var identityPass by mutableStateOf(HotspotIdentity.password(activity))
        private set

    private var hotspotService: HotspotForegroundService? = null
    private var isBound = false
    private var prefs: SharedPreferences =
        activity.getSharedPreferences("hotspot_prefs", Context.MODE_PRIVATE)
    private val bleManager = BleManager(activity)
    private val clientCountFlow = MutableStateFlow(0)
    private var nearbyDevice: BluetoothDevice? = null
    private var activeWifiCallback: ConnectivityManager.NetworkCallback? = null
    private var proxyApplied = false

    private val serviceListener = object : HotspotForegroundService.ServiceListener {
        override fun onHotspotStatusChanged(running: Boolean, info: HotspotManager.HotspotInfo?) {
            activity.runOnUiThread { render(running, info) }
        }

        override fun onClientCountChanged(count: Int) {
            clientCountFlow.value = count
        }

        override fun onError(error: Int) {
            activity.runOnUiThread {
                Toast.makeText(activity, "Hotspot error: $error", Toast.LENGTH_LONG).show()
                state = state.copy(running = false)
            }
        }
    }

    private val connection = object : android.content.ServiceConnection {
        override fun onServiceConnected(name: android.content.ComponentName?, service: android.os.IBinder?) {
            val binder = service as HotspotForegroundService.LocalBinder
            val s = binder.getService()
            hotspotService = s
            isBound = true
            s.listener = serviceListener
            render(s.isServiceRunning, s.hotspotInfo)
            state = state.copy(clients = s.getActiveClientCount())
        }

        override fun onServiceDisconnected(name: android.content.ComponentName?) {
            isBound = false
            hotspotService = null
        }
    }

    init {
        activity.lifecycleScope.launch {
            @OptIn(kotlinx.coroutines.FlowPreview::class)
            clientCountFlow.debounce(300.milliseconds).collectLatest { count ->
                state = state.copy(clients = count)
            }
        }
    }

    fun onStart() {
        val intent = Intent(activity, HotspotForegroundService::class.java)
        activity.bindService(intent, connection, Context.BIND_AUTO_CREATE)
    }

    fun onStop() {
        bleManager.stopDiscovery()
        if (isBound) {
            hotspotService?.listener = null
            runCatching { activity.unbindService(connection) }
            isBound = false
        }
    }

    fun onDestroy() {
        clearHotspotProxy()
    }

    fun saveIdentity(name: String, pass: String) {
        HotspotIdentity.save(activity, name, pass)
        identityName = HotspotIdentity.name(activity)
        identityPass = HotspotIdentity.password(activity)
        Toast.makeText(activity, "Stuff hotspot identity saved", Toast.LENGTH_SHORT).show()
    }

    fun setToggle(on: Boolean) {
        if (on) {
            if (hotspotService?.isServiceRunning == true) return
            checkPermissionsAndStart()
        } else {
            if (hotspotService?.isServiceRunning == false) return
            toggleHotspot(false)
            state = state.copy(running = false)
        }
    }

    fun joinNearby(password: String) {
        val device = nearbyDevice ?: return
        Toast.makeText(activity, "Requesting Stuff hotspot credentials…", Toast.LENGTH_SHORT).show()
        bleManager.requestConnection(device, password) { result ->
            activity.runOnUiThread {
                if (result == null) {
                    Toast.makeText(activity, "Wrong password or host unavailable", Toast.LENGTH_SHORT).show()
                    return@runOnUiThread
                }
                val parts = result.split("|")
                if (parts.size >= 2) {
                    val ssid = parts[0].trim()
                    val realPass = parts[1].trim()
                    val hostIp = parts.getOrNull(2)?.trim().orEmpty()
                    val friendlyName = parts.getOrNull(3)?.trim().orEmpty().ifBlank { ssid }
                    val friendlyPass = parts.getOrNull(4)?.trim().orEmpty()
                    joinStuffHotspotWifi(ssid, realPass, hostIp, friendlyName, friendlyPass)
                }
            }
        }
    }

    private fun checkPermissionsAndStart() {
        val permissions = mutableListOf(
            Manifest.permission.ACCESS_FINE_LOCATION,
            Manifest.permission.ACCESS_COARSE_LOCATION,
            Manifest.permission.BLUETOOTH_SCAN,
            Manifest.permission.BLUETOOTH_ADVERTISE,
            Manifest.permission.BLUETOOTH_CONNECT,
            Manifest.permission.NEARBY_WIFI_DEVICES,
            Manifest.permission.POST_NOTIFICATIONS
        )
        val missing = permissions.filter {
            !com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(activity, "hotspot", it)
        }
        if (missing.isEmpty()) {
            toggleHotspot(true)
        } else {
            com.yilai.stuff.core.requestStuffPermissionsDialog(
                activity = activity,
                miniAppId = "hotspot",
                permissions = missing.toTypedArray(),
                requestCode = 9002,
                onGranted = { toggleHotspot(true) },
                onDenied = { state = state.copy(running = false) }
            )
        }
    }

    private fun toggleHotspot(start: Boolean) {
        val intent = Intent(activity, HotspotForegroundService::class.java)
        if (start) {
            intent.action = HotspotForegroundService.ACTION_START
            activity.startForegroundService(intent)
            activity.bindService(intent, connection, Context.BIND_AUTO_CREATE)
        } else {
            intent.action = HotspotForegroundService.ACTION_STOP
            activity.startService(intent)
        }
    }

    private fun render(running: Boolean, info: HotspotManager.HotspotInfo?) {
        if (running && info != null) {
            state = state.copy(
                running = true,
                ssid = info.ssid,
                passphrase = info.passphrase,
                ip = info.ipAddress,
                instructions = instructionsFor(info.ssid, info.ipAddress)
            )
            generateQRCode(info.ssid, info.passphrase)
        } else {
            state = state.copy(
                running = false,
                ssid = "",
                passphrase = "",
                ip = "",
                qr = null,
                instructions = ""
            )
            startBleDiscovery()
        }
    }

    private fun startBleDiscovery() {
        if (!bleManager.isBluetoothSupported()) return
        if (!hasBluetoothPermissions()) return
        bleManager.listener = object : BleManager.BleListener {
            override fun onConnectionRequest(device: BluetoothDevice, onResult: (Boolean) -> Unit) {
                // host side
            }

            override fun onHostFound(device: BluetoothDevice, ssid: String?) {
                activity.runOnUiThread {
                    nearbyDevice = device
                    state = state.copy(nearbyName = ssid.orEmpty())
                }
            }
        }
        runCatching { bleManager.startDiscovery() }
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

    private fun instructionsFor(ssid: String, ip: String): String {
        val displayIp = if (ip == "0.0.0.0") "WAITING FOR IP..." else ip
        return """
            Android / iOS:
            1. Connect to Wi-Fi '$ssid'
            2. Wi-Fi settings, Proxy, Manual
            3. Host $displayIp, port 8080

            Windows / macOS:
            1. Network settings, Proxy
            2. Protocol SOCKS5
            3. Server $displayIp, port 1080

            If the internet does not work, check mobile data is on.
        """.trimIndent()
    }

    private fun joinStuffHotspotWifi(
        ssid: String,
        passphrase: String,
        hostIp: String = "",
        displayName: String = ssid,
        friendlyPass: String = "",
        allowRetry: Boolean = true
    ) {
        val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val specifier = WifiNetworkSpecifier.Builder()
            .setSsid(ssid)
            .setWpa2Passphrase(passphrase)
            .build()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .setNetworkSpecifier(specifier)
            .build()
        activeWifiCallback?.let { runCatching { cm.unregisterNetworkCallback(it) } }
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                cm.bindProcessToNetwork(network)
                applyHotspotProxy(network, hostIp)
                activity.runOnUiThread {
                    Toast.makeText(activity, "Connected to $displayName!", Toast.LENGTH_LONG).show()
                }
            }

            override fun onLost(network: Network) {
                clearHotspotProxy()
                runCatching { cm.bindProcessToNetwork(null) }
            }

            override fun onUnavailable() {
                activity.runOnUiThread {
                    if (allowRetry) {
                        showManualJoinDialog(ssid, passphrase, hostIp, displayName, friendlyPass)
                    } else {
                        ClipboardGuard.copyPassword(activity, "Hotspot Password", passphrase)
                        Toast.makeText(
                            activity,
                            "Could not auto-join $displayName (password copied)",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        }
        activeWifiCallback = cb
        runCatching {
            cm.requestNetwork(request, cb)
            Toast.makeText(activity, "Connecting to $displayName…", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(activity, "Received credentials for $displayName", Toast.LENGTH_LONG).show()
        }
    }

    private fun showManualJoinDialog(
        ssid: String,
        realPass: String,
        hostIp: String,
        displayName: String,
        friendlyPass: String
    ) {
        val input = EditText(activity).apply {
            hint = "Password"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or
                android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            setSingleLine()
        }
        AlertDialog.Builder(activity)
            .setTitle("Join $displayName")
            .setMessage("Auto-join failed. Enter the hotspot password to try again.")
            .setView(input)
            .setPositiveButton("Join") { _, _ ->
                val entered = input.text.toString().trim()
                val actual = if (friendlyPass.isNotBlank() && entered == friendlyPass) realPass else entered
                joinStuffHotspotWifi(ssid, actual, hostIp, displayName, friendlyPass, allowRetry = false)
            }
            .setNegativeButton("Cancel", null)
            .show()
    }

    /**
     * LocalOnlyHotspot has no NAT, so the joining phone reaches the internet through the host's
     * proxy. Set the system HTTP proxy while connected and clear it on disconnect.
     */
    private fun applyHotspotProxy(network: Network, hostIp: String) {
        val cm = activity.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val ip = hostIp.ifBlank {
            cm.getLinkProperties(network)?.routes
                ?.firstOrNull { it.isDefaultRoute }?.gateway?.hostAddress.orEmpty()
        }
        if (ip.isBlank()) return
        if (!Settings.System.canWrite(activity)) {
            runCatching {
                activity.startActivity(
                    Intent(
                        Settings.ACTION_MANAGE_WRITE_SETTINGS,
                        Uri.parse("package:${activity.packageName}")
                    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            Toast.makeText(
                activity,
                "Allow \u201cmodify system settings\u201d to auto-set the proxy",
                Toast.LENGTH_LONG
            ).show()
            return
        }
        runCatching {
            Settings.Global.putString(activity.contentResolver, Settings.Global.HTTP_PROXY, "$ip:8080")
            proxyApplied = true
        }
    }

    private fun clearHotspotProxy() {
        if (proxyApplied && Settings.System.canWrite(activity)) {
            runCatching {
                Settings.Global.putString(activity.contentResolver, Settings.Global.HTTP_PROXY, null)
            }
            proxyApplied = false
        }
    }

    private fun generateQRCode(ssid: String, pass: String) {
        activity.lifecycleScope.launch(Dispatchers.Default) {
            try {
                val content = "WIFI:S:$ssid;T:WPA;P:$pass;;"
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
                    state = state.copy(qr = bitmap)
                }
            } catch (e: Exception) {
                Log.w("HotspotController", "QR generation failed", e)
            }
        }
    }
}
