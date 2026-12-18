package com.yilai.stuff.core

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.VpnService
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import com.yilai.stuff.core.hotspot.HotspotClientVpnService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.net.Inet4Address
import java.net.InetSocketAddress
import java.util.UUID
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

/**
 * Join another Stuff phone's hotspot over BLE or NFC, announce this device to the host,
 * and route internet traffic automatically through a local VpnService bound to the Wi-Fi link.
 */
@SuppressLint("MissingPermission")
object StuffHotspotLink {
    private val SERVICE_UUID: UUID = UUID.fromString("00001234-0000-1000-8000-00805f9b34fb")
    private val CHAR_UUID: UUID = UUID.fromString("00005678-0000-1000-8000-00805f9b34fb")

    private val main = Handler(Looper.getMainLooper())
    private val bgExecutor: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor()
    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private var activeWifiCallback: ConnectivityManager.NetworkCallback? = null
    private var activeWifiNetwork: Network? = null
    private var activeCreds: Credentials? = null
    private var resolvedHostIp: String = ""
    private var heartbeatFuture: ScheduledFuture<*>? = null

    private val _connectedHostName = MutableStateFlow<String?>(null)
    val connectedHostName: StateFlow<String?> = _connectedHostName.asStateFlow()

    val vpnActive: StateFlow<Boolean> = HotspotClientVpnService.isRunning

    private val _pendingVpnConsent = MutableStateFlow<Intent?>(null)
    val pendingVpnConsent: StateFlow<Intent?> = _pendingVpnConsent.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    data class Host(val device: BluetoothDevice, val name: String)
    data class Credentials(
        val ssid: String,
        val passphrase: String,
        val hostIp: String,
        val name: String,
        val httpPort: Int = 8080,
        val socksPort: Int = 1080,
        val dnsPort: Int = 5353
    )

    fun isAvailable(context: Context): Boolean {
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return false
        val adapter = bm.adapter ?: return false
        return adapter.isEnabled && hasPermissions(context)
    }

    fun hasPermissions(context: Context): Boolean {
        val needed = if (Build.VERSION.SDK_INT >= 31) {
            listOf(android.Manifest.permission.BLUETOOTH_SCAN, android.Manifest.permission.BLUETOOTH_CONNECT)
        } else {
            listOf(android.Manifest.permission.ACCESS_FINE_LOCATION)
        }
        return needed.all {
            StuffPermissionBroker.hasEffectivePermission(context, "hotspot", it)
        }
    }

    fun startScan(context: Context, onFound: (Host) -> Unit): Boolean {
        stopScan(context)
        val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager ?: return false
        val adapter = bm.adapter ?: return false
        if (!adapter.isEnabled || !hasPermissions(context)) return false
        val le = adapter.bluetoothLeScanner ?: return false
        val cb = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val friendly = result.scanRecord?.getServiceData(android.os.ParcelUuid(SERVICE_UUID))
                    ?.toString(Charsets.UTF_8)?.takeIf { it.isNotBlank() }
                val name = friendly
                    ?: runCatching { result.device.name }.getOrNull()?.takeIf { it.isNotBlank() }
                    ?: "Stuff Hotspot"
                main.post { onFound(Host(result.device, name)) }
            }
        }
        val filter = ScanFilter.Builder().setServiceUuid(android.os.ParcelUuid(SERVICE_UUID)).build()
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        return runCatching {
            le.startScan(listOf(filter), settings, cb)
            scanner = le
            scanCallback = cb
            true
        }.getOrDefault(false)
    }

    fun stopScan(context: Context) {
        val cb = scanCallback ?: return
        runCatching { scanner?.stopScan(cb) }
        scanner = null
        scanCallback = null
    }

    /** Ask the host for real credentials, proving knowledge of the friendly password. */
    fun requestCredentials(
        context: Context,
        device: BluetoothDevice,
        password: String,
        onResult: (Credentials?) -> Unit
    ) {
        val appCtx = context.applicationContext
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        var gattRef: BluetoothGatt? = null
        val done = { creds: Credentials? ->
            if (finished.compareAndSet(false, true)) {
                main.post { onResult(creds) }
            }
        }
        main.postDelayed({
            done(null)
            runCatching { gattRef?.disconnect() }
        }, 15_000)
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    runCatching { gatt.close() }
                }
            }

            override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
                if (!gatt.requestMtu(256)) writeRequest(gatt)
            }

            override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
                writeRequest(gatt)
            }

            private fun writeRequest(gatt: BluetoothGatt) {
                val char = gatt.getService(SERVICE_UUID)?.getCharacteristic(CHAR_UUID)
                if (char == null) {
                    done(null)
                    runCatching { gatt.disconnect() }
                    return
                }
                val payload = "REQUEST:$password".toByteArray()
                if (Build.VERSION.SDK_INT >= 33) {
                    gatt.writeCharacteristic(char, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                } else {
                    @Suppress("DEPRECATION")
                    char.value = payload
                    @Suppress("DEPRECATION")
                    gatt.writeCharacteristic(char)
                }
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    gatt.readCharacteristic(characteristic)
                } else {
                    done(null)
                    runCatching { gatt.disconnect() }
                }
            }

            override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                val creds = if (status == BluetoothGatt.GATT_SUCCESS) {
                    val parts = String(value).split("|")
                    if (parts.size >= 2) {
                        Credentials(
                            ssid = parts[0].trim(),
                            passphrase = parts[1].trim(),
                            hostIp = parts.getOrNull(2)?.trim().orEmpty(),
                            name = parts.getOrNull(3)?.trim().orEmpty().ifBlank { parts[0].trim() }
                        )
                    } else null
                } else null
                done(creds)
                runCatching { gatt.disconnect() }
            }
        }
        runCatching {
            gattRef = device.connectGatt(appCtx, false, callback, BluetoothDevice.TRANSPORT_LE)
        }.onFailure { done(null) }
    }

    /** Join the host network, register this client with the host, and start the VPN internet tunnel. */
    fun join(context: Context, creds: Credentials, onStatus: (String) -> Unit): Boolean {
        val appCtx = context.applicationContext
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val specifier = WifiNetworkSpecifier.Builder()
            .setSsid(creds.ssid)
            .setWpa2Passphrase(creds.passphrase)
            .build()
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .setNetworkSpecifier(specifier)
            .build()
        leave(appCtx)
        activeCreds = creds
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                activeWifiNetwork = network
                _connectedHostName.value = creds.name
                _statusMessage.value = "Connected to ${creds.name}"
                main.post { onStatus("Connected to ${creds.name}") }

                bgExecutor.execute {
                    val hostIp = resolveWorkingHostIp(cm, network, creds)
                    resolvedHostIp = hostIp
                    sendControlRequest(network, hostIp, creds.httpPort, "POST", "/_stuff/hello")
                    startHeartbeat(network, hostIp, creds.httpPort)
                    main.post {
                        if (activeWifiNetwork == network) {
                            startOrRequestVpn(appCtx, network, hostIp, creds)
                        }
                    }
                }
            }

            override fun onLost(network: Network) {
                stopHeartbeat()
                stopVpn(appCtx)
                activeWifiNetwork = null
                _connectedHostName.value = null
                _pendingVpnConsent.value = null
                _statusMessage.value = "Disconnected"
                main.post { onStatus("Disconnected from ${creds.name}") }
            }

            override fun onUnavailable() {
                activeWifiNetwork = null
                _connectedHostName.value = null
                _statusMessage.value = "Could not join ${creds.name}"
                main.post { onStatus("Could not join ${creds.name}") }
            }
        }
        activeWifiCallback = cb
        return runCatching {
            cm.requestNetwork(request, cb)
            _statusMessage.value = "Connecting to ${creds.name}…"
            main.post { onStatus("Connecting to ${creds.name}…") }
            true
        }.getOrDefault(false)
    }

    fun onVpnConsentResult(context: Context, granted: Boolean) {
        val appCtx = context.applicationContext
        _pendingVpnConsent.value = null
        val net = activeWifiNetwork ?: return
        val creds = activeCreds ?: return
        val ip = resolvedHostIp.ifBlank { creds.hostIp }
        if (granted && ip.isNotBlank()) {
            startVpnService(appCtx, net, ip, creds)
        } else {
            _statusMessage.value = "Connected without VPN internet"
        }
    }

    fun leave(context: Context) {
        val appCtx = context.applicationContext
        val net = activeWifiNetwork
        val ip = resolvedHostIp
        val port = activeCreds?.httpPort ?: 8080
        stopHeartbeat()
        if (net != null && ip.isNotBlank()) {
            bgExecutor.execute {
                sendControlRequest(net, ip, port, "POST", "/_stuff/bye")
            }
        }
        stopVpn(appCtx)
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        activeWifiCallback?.let { cb ->
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        activeWifiCallback = null
        activeWifiNetwork = null
        activeCreds = null
        resolvedHostIp = ""
        _connectedHostName.value = null
        _pendingVpnConsent.value = null
        _statusMessage.value = null
    }

    private fun startOrRequestVpn(appCtx: Context, network: Network, hostIp: String, creds: Credentials) {
        if (hostIp.isBlank()) return
        val prep = runCatching { VpnService.prepare(appCtx) }.getOrNull()
        if (prep == null) {
            startVpnService(appCtx, network, hostIp, creds)
        } else {
            _pendingVpnConsent.value = prep
        }
    }

    private fun startVpnService(appCtx: Context, network: Network, hostIp: String, creds: Credentials) {
        HotspotClientVpnService.activeConfig = HotspotClientVpnService.TunnelConfig(
            wifiNetwork = network,
            hostIp = hostIp,
            httpPort = creds.httpPort,
            socksPort = creds.socksPort,
            dnsPort = creds.dnsPort
        )
        HotspotClientVpnService.onRevokedCallback = {
            _statusMessage.value = "VPN stopped"
        }
        val intent = Intent(appCtx, HotspotClientVpnService::class.java).apply {
            action = HotspotClientVpnService.ACTION_START
        }
        runCatching { appCtx.startService(intent) }
    }

    private fun stopVpn(appCtx: Context) {
        HotspotClientVpnService.activeConfig = null
        runCatching {
            appCtx.startService(
                Intent(appCtx, HotspotClientVpnService::class.java).apply {
                    action = HotspotClientVpnService.ACTION_STOP
                }
            )
        }
    }

    private fun resolveWorkingHostIp(cm: ConnectivityManager, network: Network, creds: Credentials): String {
        val candidates = linkedSetOf<String>()
        val lp = runCatching { cm.getLinkProperties(network) }.getOrNull()
        lp?.dhcpServerAddress?.hostAddress?.takeIf { it.isNotBlank() && it != "0.0.0.0" }?.let { candidates.add(it) }
        lp?.routes?.forEach { route ->
            val gw = route.gateway?.hostAddress?.takeIf { it.isNotBlank() && it != "0.0.0.0" }
            if (gw != null) candidates.add(gw)
        }
        lp?.linkAddresses?.firstOrNull { it.address is Inet4Address }?.address?.hostAddress?.let { local ->
            val octets = local.split('.')
            if (octets.size == 4) {
                candidates.add("${octets[0]}.${octets[1]}.${octets[2]}.1")
            }
        }
        creds.hostIp.trim().takeIf { it.isNotBlank() && it != "0.0.0.0" }?.let { candidates.add(it) }
        candidates.add("192.168.43.1")

        for (candidate in candidates) {
            if (probeHostPort(network, candidate, creds.httpPort)) {
                return candidate
            }
        }
        return candidates.firstOrNull().orEmpty()
    }

    private fun probeHostPort(network: Network, hostIp: String, port: Int): Boolean {
        return runCatching {
            network.socketFactory.createSocket().use { sock ->
                sock.connect(InetSocketAddress(hostIp, port), 1500)
                true
            }
        }.getOrDefault(false)
    }

    private fun startHeartbeat(network: Network, hostIp: String, port: Int) {
        stopHeartbeat()
        if (hostIp.isBlank()) return
        heartbeatFuture = bgExecutor.scheduleWithFixedDelay({
            sendControlRequest(network, hostIp, port, "GET", "/_stuff/ping")
        }, 12, 12, TimeUnit.SECONDS)
    }

    private fun stopHeartbeat() {
        heartbeatFuture?.cancel(true)
        heartbeatFuture = null
    }

    private fun sendControlRequest(network: Network, hostIp: String, port: Int, method: String, path: String) {
        if (hostIp.isBlank()) return
        runCatching {
            network.socketFactory.createSocket().use { sock ->
                sock.soTimeout = 2500
                sock.connect(InetSocketAddress(hostIp, port), 2000)
                val deviceName = Build.MODEL?.takeIf { it.isNotBlank() } ?: "Stuff Phone"
                val req = "$method $path HTTP/1.1\r\n" +
                    "Host: $hostIp:$port\r\n" +
                    "X-Stuff-Device: $deviceName\r\n" +
                    "Connection: close\r\n\r\n"
                val out = sock.getOutputStream()
                out.write(req.toByteArray(Charsets.UTF_8))
                out.flush()
                sock.getInputStream().read(ByteArray(256))
            }
        }
    }
}
