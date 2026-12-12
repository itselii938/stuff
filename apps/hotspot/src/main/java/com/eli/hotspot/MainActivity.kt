package com.eli.hotspot

import android.Manifest
import android.bluetooth.BluetoothDevice
import android.content.*
import android.content.res.Configuration
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.provider.Settings
import android.widget.EditText
import androidx.appcompat.app.AlertDialog
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Bundle
import android.os.IBinder
import android.util.Log
import android.transition.ChangeBounds
import android.transition.Fade
import android.transition.TransitionManager
import android.transition.TransitionSet
import android.view.View
import android.view.animation.BounceInterpolator
import android.view.animation.LinearInterpolator
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.eli.hotspot.databinding.ActivityMainBinding
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.debounce
import kotlin.time.Duration.Companion.milliseconds

open class MainActivity : AppCompatActivity() {
    private lateinit var binding: ActivityMainBinding
    private var hotspotService: HotspotForegroundService? = null
    private var isBound = false
    private var isUpdatingToggle = false
    private lateinit var prefs: SharedPreferences
    private lateinit var bleManager: BleManager
    private val clientCountFlow = MutableStateFlow(0)

    private val bounceTransition: TransitionSet by lazy {
        TransitionSet()
            .addTransition(Fade().setDuration(200).setInterpolator(LinearInterpolator()))
            .addTransition(ChangeBounds().setDuration(500).setInterpolator(BounceInterpolator()))
            .setOrdering(TransitionSet.ORDERING_TOGETHER)
    }

    private val serviceListener = object : HotspotForegroundService.ServiceListener {
        override fun onHotspotStatusChanged(running: Boolean, info: HotspotManager.HotspotInfo?) {
            runOnUiThread {
                updateUI(running, info)
            }
        }

        override fun onClientCountChanged(count: Int) {
            clientCountFlow.value = count
        }

        override fun onError(error: Int) {
            runOnUiThread {
                Toast.makeText(this@MainActivity, "Hotspot error: $error", Toast.LENGTH_LONG).show()
                binding.hotspotToggle.isChecked = false
            }
        }
    }

    private val connection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val binder = service as HotspotForegroundService.LocalBinder
            val s = binder.getService()
            hotspotService = s
            isBound = true
            s.listener = serviceListener
            updateUI(s.isServiceRunning, s.hotspotInfo)
            binding.clientCountText.text = getString(R.string.connected_clients, s.getActiveClientCount())
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            isBound = false
            hotspotService = null
        }
    }

    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        val essentialGranted = permissions.all { it.value }

        if (essentialGranted) {
            toggleHotspot(true)
        } else {
            val missing = permissions.filter { !it.value }.keys.joinToString("\n")
            Log.w("MainActivity", "Missing permissions:\n$missing")
            Toast.makeText(this, "Required permissions denied", Toast.LENGTH_SHORT).show()
            binding.hotspotToggle.isChecked = false
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        setTheme(R.style.Theme_Hotspot)
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        val nightMode = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !nightMode
            isAppearanceLightNavigationBars = !nightMode
        }
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        binding.friendlyNameInput.setText(HotspotIdentity.name(this))
        binding.friendlyPassInput.setText(HotspotIdentity.password(this))
        binding.saveIdentityBtn.setOnClickListener {
            HotspotIdentity.save(
                this,
                binding.friendlyNameInput.text.toString(),
                binding.friendlyPassInput.text.toString()
            )
            binding.friendlyNameInput.setText(HotspotIdentity.name(this))
            binding.friendlyPassInput.setText(HotspotIdentity.password(this))
            Toast.makeText(this, "Stuff hotspot identity saved", Toast.LENGTH_SHORT).show()
        }

        prefs = getSharedPreferences("hotspot_prefs", MODE_PRIVATE)
        bleManager = BleManager(this)
        // settings disabled as they had no backend effect
        
        binding.hotspotToggleCard.setOnClickListener {
            binding.hotspotToggle.isChecked = !binding.hotspotToggle.isChecked
        }

        binding.hotspotToggle.setOnCheckedChangeListener { _, isChecked ->
            if (isUpdatingToggle) return@setOnCheckedChangeListener
            if (isChecked) {
                if (hotspotService?.isServiceRunning == true) return@setOnCheckedChangeListener
                checkPermissionsAndStart()
            } else {
                if (hotspotService?.isServiceRunning == false) return@setOnCheckedChangeListener
                toggleHotspot(false)
            }
        }

        binding.howToConnectBtn.setOnClickListener {
            TransitionManager.beginDelayedTransition(binding.mainContainer, bounceTransition)
            if (binding.instructionsCard.visibility == View.VISIBLE) {
                binding.instructionsCard.visibility = View.GONE
                binding.howToConnectBtn.setCompoundDrawablesWithIntrinsicBounds(0, 0, android.R.drawable.arrow_down_float, 0)
            } else {
                binding.instructionsCard.visibility = View.VISIBLE
                binding.howToConnectBtn.setCompoundDrawablesWithIntrinsicBounds(0, 0, android.R.drawable.arrow_up_float, 0)
            }
        }

        binding.wifiDetailsCard.setOnClickListener {
            toggleDetails(true)
        }

        binding.proxyDetailsCard.setOnClickListener {
            toggleDetails(false)
        }



        binding.qrCodeCard.setOnClickListener {
            TransitionManager.beginDelayedTransition(binding.mainContainer, bounceTransition)
            val isVisible = binding.qrCodeImage.visibility == View.VISIBLE
            binding.qrCodeImage.visibility = if (isVisible) View.GONE else View.VISIBLE
        }

        binding.connectNearbyBtn.setOnClickListener {
            val device = it.tag as? BluetoothDevice ?: return@setOnClickListener
            val input = EditText(this).apply {
                hint = "Stuff password"
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
                setSingleLine()
            }
            AlertDialog.Builder(this)
                .setTitle("Join Stuff hotspot")
                .setMessage("Enter the Stuff password set on the host phone.")
                .setView(input)
                .setPositiveButton("Connect") { _, _ ->
                    val pass = input.text.toString().trim()
                    Toast.makeText(this, "Requesting Stuff hotspot credentials…", Toast.LENGTH_SHORT).show()
                    bleManager.requestConnection(device, pass) { result ->
                        runOnUiThread {
                            if (result != null) {
                                val parts = result.split("|")
                                if (parts.size >= 2) {
                                    val ssid = parts[0].trim()
                                    val realPass = parts[1].trim()
                                    val hostIp = parts.getOrNull(2)?.trim().orEmpty()
                                    val friendlyName = parts.getOrNull(3)?.trim().orEmpty().ifBlank { ssid }
                                    val friendlyPass = parts.getOrNull(4)?.trim().orEmpty()
                                    joinStuffHotspotWifi(ssid, realPass, hostIp, friendlyName, friendlyPass)
                                }
                            } else {
                                Toast.makeText(this, "Wrong password or host unavailable", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                .setNegativeButton("Cancel", null)
                .show()
        }

        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                @OptIn(kotlinx.coroutines.FlowPreview::class)
                clientCountFlow
                    .debounce(300.milliseconds)
                    .collectLatest { count ->
                        binding.clientCountText.text = getString(R.string.connected_clients, count)
                    }
            }
        }
    }

    private var activeWifiCallback: ConnectivityManager.NetworkCallback? = null

    private var proxyApplied = false

    private fun joinStuffHotspotWifi(
        ssid: String,
        passphrase: String,
        hostIp: String = "",
        displayName: String = ssid,
        friendlyPass: String = "",
        allowRetry: Boolean = true
    ) {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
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
                runOnUiThread {
                    Toast.makeText(this@MainActivity, "Connected to $displayName!", Toast.LENGTH_LONG).show()
                }
            }
            override fun onLost(network: Network) {
                clearHotspotProxy()
                runCatching { cm.bindProcessToNetwork(null) }
            }
            override fun onUnavailable() {
                runOnUiThread {
                    if (allowRetry) {
                        showManualJoinDialog(ssid, passphrase, hostIp, displayName, friendlyPass)
                    } else {
                        ClipboardGuard.copyPassword(this@MainActivity, "Hotspot Password", passphrase)
                        Toast.makeText(this@MainActivity, "Could not auto-join $displayName (password copied)", Toast.LENGTH_LONG).show()
                    }
                }
            }
        }
        activeWifiCallback = cb
        runCatching {
            cm.requestNetwork(request, cb)
            Toast.makeText(this, "Connecting to $displayName…", Toast.LENGTH_SHORT).show()
        }.onFailure {
            Toast.makeText(this, "Received credentials for $displayName", Toast.LENGTH_LONG).show()
        }
    }

    /** Manual join shows the friendly Stuff name; the friendly password is swapped for the real one. */
    private fun showManualJoinDialog(
        ssid: String,
        realPass: String,
        hostIp: String,
        displayName: String,
        friendlyPass: String
    ) {
        val input = EditText(this).apply {
            hint = "Password"
            inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD
            setSingleLine()
        }
        AlertDialog.Builder(this)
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
     * LocalOnlyHotspot has no NAT, so internet on the joining phone goes through the host's
     * proxy. Set the system HTTP proxy automatically while connected (needs "modify system
     * settings", requested once) and clear it on disconnect.
     */
    private fun applyHotspotProxy(network: Network, hostIp: String) {
        val cm = getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val ip = hostIp.ifBlank {
            cm.getLinkProperties(network)?.routes
                ?.firstOrNull { it.isDefaultRoute }?.gateway?.hostAddress.orEmpty()
        }
        if (ip.isBlank()) return
        if (!Settings.System.canWrite(this)) {
            runCatching {
                startActivity(
                    Intent(Settings.ACTION_MANAGE_WRITE_SETTINGS, Uri.parse("package:$packageName"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            Toast.makeText(this, "Allow \u201cmodify system settings\u201d to auto-set the proxy", Toast.LENGTH_LONG).show()
            return
        }
        runCatching {
            Settings.Global.putString(contentResolver, Settings.Global.HTTP_PROXY, "$ip:8080")
            proxyApplied = true
        }
    }

    private fun clearHotspotProxy() {
        if (proxyApplied && Settings.System.canWrite(this)) {
            runCatching {
                Settings.Global.putString(contentResolver, Settings.Global.HTTP_PROXY, null)
            }
            proxyApplied = false
        }
    }

    override fun onDestroy() {
        clearHotspotProxy()
        super.onDestroy()
    }

    private fun toggleDetails(showWifi: Boolean) {
        TransitionManager.beginDelayedTransition(binding.mainContainer, bounceTransition)
        if (showWifi) {
            val isVisible = binding.wifiDetailsContent.visibility == View.VISIBLE
            if (isVisible) {
                binding.wifiDetailsContent.visibility = View.GONE
            } else {
                binding.wifiDetailsContent.visibility = View.VISIBLE
                binding.proxyDetailsContent.visibility = View.GONE
            }
        } else {
            val isVisible = binding.proxyDetailsContent.visibility == View.VISIBLE
            if (isVisible) {
                binding.proxyDetailsContent.visibility = View.GONE
            } else {
                binding.proxyDetailsContent.visibility = View.VISIBLE
                binding.wifiDetailsContent.visibility = View.GONE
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

        val missingPermissions = permissions.filter {
            !com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(this, "hotspot", it)
        }

        if (missingPermissions.isEmpty()) {
            toggleHotspot(true)
        } else {
            com.yilai.stuff.core.requestStuffPermissionsDialog(
                activity = this,
                miniAppId = "hotspot",
                permissions = missingPermissions.toTypedArray(),
                requestCode = 9002,
                onGranted = { toggleHotspot(true) },
                onDenied = { binding.hotspotToggle.isChecked = false }
            )
        }
    }

    private fun toggleHotspot(start: Boolean) {
        val intent = Intent(this, HotspotForegroundService::class.java)
        if (start) {
            intent.action = HotspotForegroundService.ACTION_START
            
            startForegroundService(intent)
            bindService(intent, connection, BIND_AUTO_CREATE)
        } else {
            intent.action = HotspotForegroundService.ACTION_STOP
            startService(intent)
        }
    }

    private fun updateUI(running: Boolean, info: HotspotManager.HotspotInfo?) {
        TransitionManager.beginDelayedTransition(binding.mainContainer, bounceTransition)
        isUpdatingToggle = true
        binding.hotspotToggle.isChecked = running
        isUpdatingToggle = false
        if (running && info != null) {
            binding.infoLayout.visibility = View.VISIBLE
            binding.hotspotHint.visibility = View.GONE
            binding.statusText.text = getString(R.string.status_enabled)
            binding.ssidText.text = "SSID: ${info.ssid}"
            binding.passphraseText.text = "Password: ${info.passphrase}"
            binding.proxyPortText.text = "Ports: 8080 (HTTP), 1080 (SOCKS)"
            
            generateQRCode(info.ssid, info.passphrase)
            updateInstructions(info.ipAddress)
            
            // Auto-expand proxy details
            binding.proxyDetailsContent.visibility = View.VISIBLE
            binding.wifiDetailsContent.visibility = View.GONE
        } else {
            binding.infoLayout.visibility = View.GONE
            binding.hotspotHint.visibility = View.VISIBLE
            binding.statusText.text = getString(R.string.status_disabled)
            binding.qrCodeImage.setImageBitmap(null)
            
            // Start scanning for hosts when not running
            startBleDiscovery()
        }
    }

    private fun startBleDiscovery() {
        if (!bleManager.isBluetoothSupported()) {
            Log.w("MainActivity", "Bluetooth not supported, skipping discovery")
            return
        }
        
        if (!hasBluetoothPermissions()) {
            Log.w("MainActivity", "Bluetooth permissions missing, skipping discovery")
            return
        }

        bleManager.listener = object : BleManager.BleListener {
            override fun onConnectionRequest(device: BluetoothDevice, onResult: (Boolean) -> Unit) {
                // Usually host logic
            }

            override fun onHostFound(device: BluetoothDevice, ssid: String?) {
                runOnUiThread {
                    TransitionManager.beginDelayedTransition(binding.mainContainer, bounceTransition)
                    binding.nearbyHostCard.visibility = View.VISIBLE
                    binding.nearbyHostText.text = getString(R.string.nearby_host_found) + ": $ssid"
                    binding.connectNearbyBtn.tag = device
                }
            }
        }
        runCatching { bleManager.startDiscovery() }
    }

    private fun hasBluetoothPermissions(): Boolean {
        return com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(this, "hotspot", Manifest.permission.BLUETOOTH_SCAN) &&
            com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(this, "hotspot", Manifest.permission.BLUETOOTH_CONNECT) &&
            com.yilai.stuff.core.StuffPermissionBroker.hasEffectivePermission(this, "hotspot", Manifest.permission.BLUETOOTH_ADVERTISE)
    }

    private fun generateQRCode(ssid: String, pass: String) {
        lifecycleScope.launch(Dispatchers.Default) {
            try {
                val content = "WIFI:S:$ssid;T:WPA;P:$pass;;"
                val size = 1024

                val hints = mutableMapOf<EncodeHintType, Any>()
                hints[EncodeHintType.MARGIN] = 0
                hints[EncodeHintType.ERROR_CORRECTION] = com.google.zxing.qrcode.decoder.ErrorCorrectionLevel.H
                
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

                fun isFinder(x: Int, y: Int): Boolean {
                    return (x < 7 && y < 7) || 
                           (x >= matrixWidth - 7 && y < 7) || 
                           (x < 7 && y >= matrixHeight - 7)
                }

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
                    binding.qrCodeImage.setImageBitmap(bitmap)
                }
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    private fun updateInstructions(ip: String) {
        val displayIp = if (ip == "0.0.0.0") "WAITING FOR IP..." else ip
        val instructions = """
            Android / iOS (Recommended):
            1. Connect to Wi-Fi '${binding.ssidText.text.toString().removePrefix("SSID: ")}'
            2. Wi-Fi Settings -> Proxy -> Manual
            3. Host: $displayIp, Port: 8080
            
            Windows / macOS (SOCKS5):
            1. Network Settings -> Proxy
            2. Protocol: SOCKS5
            3. Server: $displayIp, Port: 1080
            
            Note: If internet doesn't work, ensure mobile data is switched on.
        """.trimIndent()
        binding.instructionsText.text = instructions
        
        if (ip == "0.0.0.0") {
            binding.proxyIpText.setTextColor(Color.RED)
            binding.proxyIpText.text = "IP: Detecting..."
        } else {
            binding.proxyIpText.setTextColor(Color.WHITE)
            binding.proxyIpText.text = "IP: $ip"
        }
    }

    override fun onStart() {
        super.onStart()
        val intent = Intent(this, HotspotForegroundService::class.java)
        bindService(intent, connection, BIND_AUTO_CREATE)
    }

    override fun onStop() {
        super.onStop()
        bleManager.stopDiscovery()
        if (isBound) {
            hotspotService?.listener = null
            unbindService(connection)
            isBound = false
        }
    }
}
