package com.eli.che1.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.BluetoothLeScanner
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.eli.che1.permissions.CHE1_MINI_APP_ID
import com.eli.che1.permissions.Che1Permissions
import com.eli.che1.shared.ObdTransport
import com.eli.che1.shared.ObdTransportMode
import com.eli.che1.shared.SimulatedObdTransport
import com.yilai.stuff.core.StuffPermissionGroup
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.concurrent.ConcurrentHashMap

data class ObdDeviceCandidate(
    val name: String,
    val address: String,
    val transportMode: ObdTransportMode,
    val isBonded: Boolean
)

sealed interface ObdAvailability {
    data object Ready : ObdAvailability
    data object PermissionRequired : ObdAvailability
    data object AdapterUnavailable : ObdAvailability
    data object BluetoothDisabled : ObdAvailability
}

interface ObdTransportFactory {
    fun checkAvailability(allowSessionOnce: Boolean): ObdAvailability
    fun bondedDevices(allowSessionOnce: Boolean): List<ObdDeviceCandidate>
    fun scanDevices(allowSessionOnce: Boolean): Flow<ObdDeviceCandidate>
    fun createTransport(candidate: ObdDeviceCandidate): Result<ObdTransport>
    fun createDemoTransport(): ObdTransport
}

class AndroidObdTransportFactory(
    context: Context
) : ObdTransportFactory {

    private val appContext = context.applicationContext
    private val deviceCache = ConcurrentHashMap<String, BluetoothDevice>()

    private fun bluetoothAdapter(): BluetoothAdapter? =
        appContext.getSystemService(BluetoothManager::class.java)?.adapter

    override fun checkAvailability(allowSessionOnce: Boolean): ObdAvailability {
        val osScan = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_SCAN
        ) == PackageManager.PERMISSION_GRANTED
        val osConnect = ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED
        val sessionOnce = if (allowSessionOnce) setOf(StuffPermissionGroup.NEARBY_BLUETOOTH) else emptySet()

        if (!osScan || !osConnect || !Che1Permissions.hasBluetoothPermissions(appContext, sessionOnce)) {
            return ObdAvailability.PermissionRequired
        }

        val adapter = bluetoothAdapter() ?: return ObdAvailability.AdapterUnavailable
        if (!adapter.isEnabled) {
            return ObdAvailability.BluetoothDisabled
        }
        return ObdAvailability.Ready
    }

    @SuppressLint("MissingPermission")
    override fun bondedDevices(allowSessionOnce: Boolean): List<ObdDeviceCandidate> {
        if (checkAvailability(allowSessionOnce) != ObdAvailability.Ready) return emptyList()
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }
        val adapter = bluetoothAdapter() ?: return emptyList()
        return runCatching {
            adapter.bondedDevices.orEmpty().map { device ->
                deviceCache[device.address] = device
                val mode = when (device.type) {
                    BluetoothDevice.DEVICE_TYPE_LE -> ObdTransportMode.BLE_GATT
                    else -> ObdTransportMode.CLASSIC_RFCOMM
                }
                ObdDeviceCandidate(
                    name = device.name?.takeIf { it.isNotBlank() } ?: "BT Device (${device.address})",
                    address = device.address,
                    transportMode = mode,
                    isBonded = true
                )
            }.sortedWith(
                compareByDescending<ObdDeviceCandidate> {
                    val lower = it.name.lowercase()
                    lower.contains("obd") || lower.contains("elm") || lower.contains("veepeak") || lower.contains("vlink")
                }.thenBy { it.name }
            )
        }.getOrDefault(emptyList())
    }

    @SuppressLint("MissingPermission")
    override fun scanDevices(allowSessionOnce: Boolean): Flow<ObdDeviceCandidate> = callbackFlow {
        if (checkAvailability(allowSessionOnce) != ObdAvailability.Ready) {
            close()
            return@callbackFlow
        }
        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) != PackageManager.PERMISSION_GRANTED ||
            ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            close(SecurityException("Bluetooth scan/connect permission required"))
            return@callbackFlow
        }

        val adapter = bluetoothAdapter()
        if (adapter == null || !adapter.isEnabled) {
            close()
            return@callbackFlow
        }

        bondedDevices(allowSessionOnce).forEach { trySend(it) }

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context, intent: Intent) {
                when (intent.action) {
                    BluetoothDevice.ACTION_FOUND -> {
                        val device = intent.getParcelableExtra(
                            BluetoothDevice.EXTRA_DEVICE,
                            BluetoothDevice::class.java
                        ) ?: return
                        if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                            return
                        }
                        deviceCache[device.address] = device
                        val mode = if (device.type == BluetoothDevice.DEVICE_TYPE_LE) {
                            ObdTransportMode.BLE_GATT
                        } else {
                            ObdTransportMode.CLASSIC_RFCOMM
                        }
                        trySend(
                            ObdDeviceCandidate(
                                name = device.name?.takeIf { it.isNotBlank() } ?: "BT (${device.address})",
                                address = device.address,
                                transportMode = mode,
                                isBonded = device.bondState == BluetoothDevice.BOND_BONDED
                            )
                        )
                    }
                }
            }
        }

        val filter = IntentFilter(BluetoothDevice.ACTION_FOUND)
        ContextCompat.registerReceiver(appContext, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)

        val scanner: BluetoothLeScanner? = adapter.bluetoothLeScanner
        val bleCallback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val device = result.device ?: return
                if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED) {
                    return
                }
                deviceCache[device.address] = device
                val advertisedName = result.scanRecord?.deviceName ?: device.name
                trySend(
                    ObdDeviceCandidate(
                        name = advertisedName?.takeIf { it.isNotBlank() } ?: "BLE (${device.address})",
                        address = device.address,
                        transportMode = ObdTransportMode.BLE_GATT,
                        isBonded = device.bondState == BluetoothDevice.BOND_BONDED
                    )
                )
            }
        }

        runCatching { adapter.startDiscovery() }
        runCatching {
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner?.startScan(null, settings, bleCallback)
        }

        awaitClose {
            runCatching { appContext.unregisterReceiver(receiver) }
            if (ContextCompat.checkSelfPermission(appContext, Manifest.permission.BLUETOOTH_SCAN) == PackageManager.PERMISSION_GRANTED) {
                runCatching { adapter.cancelDiscovery() }
                runCatching { scanner?.stopScan(bleCallback) }
            }
        }
    }

    @SuppressLint("MissingPermission")
    override fun createTransport(candidate: ObdDeviceCandidate): Result<ObdTransport> = runCatching {
        if (candidate.transportMode == ObdTransportMode.DEMO_SIMULATED) {
            return@runCatching createDemoTransport()
        }
        val adapter = bluetoothAdapter() ?: error("Bluetooth adapter unavailable on device")
        if (!adapter.isEnabled) error("Bluetooth is turned off")
        val device = deviceCache[candidate.address]
            ?: runCatching { adapter.getRemoteDevice(candidate.address) }.getOrNull()
            ?: error("Device ${candidate.address} is no longer available")
        when (candidate.transportMode) {
            ObdTransportMode.BLE_GATT -> BleGattObdTransport(appContext, device, candidate.name)
            ObdTransportMode.CLASSIC_RFCOMM -> ClassicRfcommObdTransport(appContext, adapter, device, candidate.name)
            ObdTransportMode.DEMO_SIMULATED -> createDemoTransport()
        }
    }

    override fun createDemoTransport(): ObdTransport = SimulatedObdTransport()
}
