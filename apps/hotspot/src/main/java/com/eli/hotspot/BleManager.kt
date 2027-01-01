package com.eli.hotspot

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import java.util.*
import java.util.concurrent.atomic.AtomicBoolean

@SuppressLint("MissingPermission")
class BleManager(private val context: Context) {
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? = bluetoothManager?.adapter
    private var advertiser: BluetoothLeAdvertiser? = null
    private var scanner: BluetoothLeScanner? = null
    private var gattServer: BluetoothGattServer? = null

    private val serviceUuid = UUID.fromString("00001234-0000-1000-8000-00805f9b34fb")
    private val characteristicUuid = UUID.fromString("00005678-0000-1000-8000-00805f9b34fb")

    interface BleListener {
        fun onConnectionRequest(device: BluetoothDevice, onResult: (Boolean) -> Unit)
        fun onHostFound(device: BluetoothDevice, ssid: String?)
    }

    var listener: BleListener? = null
    private var hotspotInfo: HotspotManager.HotspotInfo? = null

    fun isBluetoothSupported(): Boolean = adapter != null

    fun isBluetoothEnabled(): Boolean = adapter?.isEnabled == true

    fun startAdvertising(info: HotspotManager.HotspotInfo) {
        try {
            val adapter = adapter ?: return
            if (!adapter.isEnabled) return

            hotspotInfo = info
            advertiser = adapter.bluetoothLeAdvertiser
            if (advertiser == null) {
                Log.e("BleManager", "BLE Advertising not supported on this device")
                return
            }
            val settings = AdvertiseSettings.Builder()
                .setAdvertiseMode(AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY)
                .setConnectable(true)
                .build()

            val data = AdvertiseData.Builder()
                .addServiceUuid(ParcelUuid(serviceUuid))
                .setIncludeDeviceName(false)
                .build()

            // Friendly Stuff name rides in the scan response so joiners see it before auth.
            // 128-bit service data leaves ~13 bytes in the 31-byte packet; truncate to fit.
            val friendly = HotspotIdentity.name(context).toByteArray(Charsets.UTF_8)
            val scanResponse = AdvertiseData.Builder()
                .addServiceData(ParcelUuid(serviceUuid), friendly.copyOf(minOf(friendly.size, 13)))
                .build()

            advertiser?.startAdvertising(settings, data, scanResponse, advertiseCallback)
            startGattServer()
        } catch (e: SecurityException) {
            Log.e("BleManager", "SecurityException starting advertising", e)
        }
    }

    fun stopAdvertising() {
        try {
            val currentAdvertiser = advertiser
            if (currentAdvertiser != null && adapter?.isEnabled == true) {
                currentAdvertiser.stopAdvertising(advertiseCallback)
            }
        } catch (e: SecurityException) {
            Log.e("BleManager", "SecurityException stopping advertising", e)
        } catch (e: Exception) {
            Log.e("BleManager", "Error stopping advertising", e)
        } finally {
            gattServer?.close()
            gattServer = null
            advertiser = null
        }
    }

    /** Returns true when a scan actually started. */
    fun startDiscovery(): Boolean {
        try {
            val adapter = adapter ?: return false
            if (!adapter.isEnabled) return false

            scanner = adapter.bluetoothLeScanner
            if (scanner == null) {
                Log.e("BleManager", "BLE Scanning not supported on this device")
                return false
            }
            val filter = ScanFilter.Builder()
                .setServiceUuid(ParcelUuid(serviceUuid))
                .build()
            val settings = ScanSettings.Builder()
                .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
                .build()
            scanner?.startScan(listOf(filter), settings, scanCallback)
            return true
        } catch (e: SecurityException) {
            Log.e("BleManager", "SecurityException starting discovery", e)
            return false
        }
    }

    fun stopDiscovery() {
        try {
            val currentScanner = scanner
            if (currentScanner != null && adapter?.isEnabled == true) {
                currentScanner.stopScan(scanCallback)
            }
        } catch (e: SecurityException) {
            Log.e("BleManager", "SecurityException stopping discovery", e)
        } catch (e: Exception) {
            Log.e("BleManager", "Error stopping discovery", e)
        } finally {
            scanner = null
        }
    }

    private val advertiseCallback = object : AdvertiseCallback() {
        override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
            Log.d("BleManager", "Advertising started")
        }
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            val serviceData = result.scanRecord?.getServiceData(ParcelUuid(serviceUuid))
            val friendly = serviceData?.toString(Charsets.UTF_8)?.takeIf { it.isNotBlank() }
            listener?.onHostFound(result.device, friendly ?: result.device.name)
        }
    }

    private fun startGattServer() {
        if (adapter == null || !adapter.isEnabled || bluetoothManager == null) return
        gattServer = bluetoothManager.openGattServer(context, gattServerCallback)
        val service = BluetoothGattService(serviceUuid, BluetoothGattService.SERVICE_TYPE_PRIMARY)
        val char = BluetoothGattCharacteristic(
            characteristicUuid,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_READ,
            BluetoothGattCharacteristic.PERMISSION_WRITE or BluetoothGattCharacteristic.PERMISSION_READ
        )
        service.addCharacteristic(char)
        gattServer?.addService(service)
    }

    private val pendingResponses = java.util.concurrent.ConcurrentHashMap<String, ByteArray>()

    private val gattServerCallback = object : BluetoothGattServerCallback() {
        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray
        ) {
            super.onCharacteristicWriteRequest(device, requestId, characteristic, preparedWrite, responseNeeded, offset, value)

            val request = String(value)
            // Joiners prove knowledge of the friendly Stuff password; a correct password is
            // the approval, so no host-side tap is needed. Bare "REQUEST" (old builds) is denied.
            if (request.startsWith("REQUEST:") &&
                request.removePrefix("REQUEST:") == HotspotIdentity.password(context) &&
                hotspotInfo != null
            ) {
                val info = hotspotInfo!!
                pendingResponses[device.address] = (
                    "${info.ssid}|${info.passphrase}|${info.ipAddress}" +
                        "|${HotspotIdentity.name(context)}|${HotspotIdentity.password(context)}"
                    ).toByteArray()
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
                }
            } else {
                pendingResponses.remove(device.address)
                if (responseNeeded) {
                    gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, 0, null)
                }
            }
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic
        ) {
            super.onCharacteristicReadRequest(device, requestId, offset, characteristic)
            val response = pendingResponses.remove(device.address)
            if (response != null && characteristic.uuid == characteristicUuid) {
                val slice = if (offset > 0 && offset < response.size) response.copyOfRange(offset, response.size) else if (offset == 0) response else ByteArray(0)
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
            } else {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_FAILURE, 0, null)
            }
        }
    }

    fun requestConnection(device: BluetoothDevice, password: String, onResult: (String?) -> Unit) {
        val delivered = AtomicBoolean(false)
        fun deliver(result: String?) {
            if (delivered.compareAndSet(false, true)) {
                onResult(result)
            }
        }
        val callback = object : BluetoothGattCallback() {
            override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
                if (newState == BluetoothProfile.STATE_CONNECTED) {
                    gatt.discoverServices()
                } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                    deliver(null)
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
                val service = gatt.getService(serviceUuid)
                val char = service?.getCharacteristic(characteristicUuid)
                if (char != null) {
                    val payload = "REQUEST:$password".toByteArray()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        gatt.writeCharacteristic(char, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
                    } else {
                        @Suppress("DEPRECATION")
                        char.value = payload
                        @Suppress("DEPRECATION")
                        gatt.writeCharacteristic(char)
                    }
                } else {
                    deliver(null)
                    gatt.disconnect()
                }
            }

            override fun onCharacteristicWrite(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    gatt.readCharacteristic(characteristic)
                } else {
                    deliver(null)
                    gatt.disconnect()
                }
            }

            override fun onCharacteristicRead(gatt: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray, status: Int) {
                if (status == BluetoothGatt.GATT_SUCCESS) {
                    deliver(String(value))
                } else {
                    deliver(null)
                }
                gatt.disconnect()
            }
        }

        device.connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)
    }
}
