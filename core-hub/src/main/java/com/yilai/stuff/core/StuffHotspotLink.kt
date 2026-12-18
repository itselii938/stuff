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
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.wifi.WifiNetworkSpecifier
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.widget.Toast
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.UUID

/**
 * Join another Stuff phone's hotspot without opening the Hotspot app.
 * Discovery and credential exchange run over BLE with the same service/characteristic
 * UUIDs the Hotspot app advertises. The joiner proves knowledge of the friendly Stuff
 * password; the host only then releases the real system hotspot credentials.
 */
@SuppressLint("MissingPermission")
object StuffHotspotLink {
    private val SERVICE_UUID: UUID = UUID.fromString("00001234-0000-1000-8000-00805f9b34fb")
    private val CHAR_UUID: UUID = UUID.fromString("00005678-0000-1000-8000-00805f9b34fb")

    private val main = Handler(Looper.getMainLooper())
    private var scanner: android.bluetooth.le.BluetoothLeScanner? = null
    private var scanCallback: ScanCallback? = null
    private var activeWifiCallback: ConnectivityManager.NetworkCallback? = null
    private var proxyApplied = false
    private var proxyAppliedViaShizuku = false

    private val _connectedHostName = MutableStateFlow<String?>(null)
    val connectedHostName: StateFlow<String?> = _connectedHostName.asStateFlow()

    data class Host(val device: BluetoothDevice, val name: String)
    data class Credentials(val ssid: String, val passphrase: String, val hostIp: String, val name: String)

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
                // Credentials exceed the default 23-byte ATT MTU; negotiate before writing.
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

    /** Join the host network and route traffic through its proxy. Returns false if the request failed to start. */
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
        val cb = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                runCatching { cm.bindProcessToNetwork(network) }
                applyProxy(appCtx, network, creds.hostIp)
                _connectedHostName.value = creds.name
                main.post { onStatus("Connected to ${creds.name}") }
            }

            override fun onLost(network: Network) {
                clearProxy(appCtx)
                _connectedHostName.value = null
                runCatching { cm.bindProcessToNetwork(null) }
                main.post { onStatus("Disconnected from ${creds.name}") }
            }

            override fun onUnavailable() {
                _connectedHostName.value = null
                main.post { onStatus("Could not join ${creds.name}") }
            }
        }
        activeWifiCallback = cb
        return runCatching {
            cm.requestNetwork(request, cb)
            main.post { onStatus("Connecting to ${creds.name}…") }
            true
        }.getOrDefault(false)
    }

    fun leave(context: Context) {
        val appCtx = context.applicationContext
        val cm = appCtx.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        activeWifiCallback?.let { cb ->
            runCatching { cm?.unregisterNetworkCallback(cb) }
        }
        activeWifiCallback = null
        _connectedHostName.value = null
        clearProxy(appCtx)
        runCatching { cm?.bindProcessToNetwork(null) }
    }

    private fun applyProxy(context: Context, network: Network, hostIp: String) {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return
        val ip = hostIp.ifBlank {
            cm.getLinkProperties(network)?.routes
                ?.firstOrNull { it.isDefaultRoute }?.gateway?.hostAddress.orEmpty()
        }
        if (ip.isBlank()) return
        val proxy = "$ip:8080"
        if (Settings.System.canWrite(context)) {
            val wrote = runCatching {
                Settings.Global.putString(context.contentResolver, Settings.Global.HTTP_PROXY, proxy)
            }.getOrDefault(false)
            if (wrote) {
                proxyApplied = true
                return
            }
        }
        if (runShizukuShell("settings put global http_proxy $proxy")) {
            proxyAppliedViaShizuku = true
            return
        }
        main.post {
            runCatching {
                val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                clip?.setPrimaryClip(android.content.ClipData.newPlainText("Stuff Hotspot Proxy", proxy))
            }
            Toast.makeText(
                context,
                "Connected. Copied proxy $proxy; set it in Wi-Fi settings for internet",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    private fun clearProxy(context: Context) {
        if (proxyApplied && Settings.System.canWrite(context)) {
            runCatching {
                Settings.Global.putString(context.contentResolver, Settings.Global.HTTP_PROXY, null)
            }
            proxyApplied = false
        }
        if (proxyAppliedViaShizuku) {
            runShizukuShell("settings delete global http_proxy")
            proxyAppliedViaShizuku = false
        }
    }

    private fun runShizukuShell(command: String): Boolean {
        return runCatching {
            val cls = Class.forName("rikka.shizuku.Shizuku")
            val ping = cls.getMethod("pingBinder").invoke(null) as? Boolean ?: false
            if (!ping) return false
            val perm = cls.getMethod("checkSelfPermission").invoke(null) as? Int ?: -1
            if (perm != android.content.pm.PackageManager.PERMISSION_GRANTED) return false
            val newProcess = cls.getDeclaredMethod(
                "newProcess",
                Array<String>::class.java,
                Array<String>::class.java,
                String::class.java
            ).apply { isAccessible = true }
            val process = newProcess.invoke(null, arrayOf("sh", "-c", command), null, null) as Process
            process.waitFor() == 0
        }.getOrDefault(false)
    }

}