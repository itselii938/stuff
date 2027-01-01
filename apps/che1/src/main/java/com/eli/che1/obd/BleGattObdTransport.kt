package com.eli.che1.obd

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.eli.che1.shared.ObdTransport
import com.eli.che1.shared.ObdTransportMode
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import java.util.UUID

/**
 * API 33+ BLE GATT ELM327 transport using exclusively non-deprecated Android 13+ GATT APIs:
 * - `connectGatt(context, false, callback, BluetoothDevice.TRANSPORT_LE)`
 * - 3-arg `gatt.writeCharacteristic(characteristic, bytes, writeType)`
 * - 2-arg `gatt.writeDescriptor(descriptor, value)`
 * - 3-arg `onCharacteristicChanged(gatt, characteristic, value)`
 */
class BleGattObdTransport(
    context: Context,
    private val device: BluetoothDevice,
    override val name: String
) : ObdTransport {

    private val appContext = context.applicationContext
    override val isSimulated: Boolean = false
    override val mode: ObdTransportMode = ObdTransportMode.BLE_GATT

    private val commandMutex = Mutex()
    private val incomingChunks = Channel<String>(capacity = Channel.UNLIMITED)

    private var gatt: BluetoothGatt? = null
    private var writeChar: BluetoothGattCharacteristic? = null
    private var notifyChar: BluetoothGattCharacteristic? = null
    private var negotiatedMtu: Int = 23

    @Volatile
    private var connected: Boolean = false

    @Volatile
    private var readyDeferred: CompletableDeferred<Unit>? = null

    @Volatile
    private var writeDeferred: CompletableDeferred<Int>? = null

    @Volatile
    private var descriptorDeferred: CompletableDeferred<Int>? = null

    override val isConnected: Boolean
        get() = connected && gatt != null && writeChar != null && notifyChar != null

    private val gattCallback = object : BluetoothGattCallback() {
        @SuppressLint("MissingPermission")
        override fun onConnectionStateChange(gatt: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                connected = false
                readyDeferred?.completeExceptionally(
                    IOException("BLE GATT error status=$status")
                )
                incomingChunks.close(IOException("BLE GATT connection failed ($status)"))
                return
            }
            when (newState) {
                BluetoothProfile.STATE_CONNECTED -> {
                    if (!hasConnectPermission()) {
                        readyDeferred?.completeExceptionally(SecurityException("BLUETOOTH_CONNECT denied"))
                        return
                    }
                    gatt.requestMtu(185)
                }
                BluetoothProfile.STATE_DISCONNECTED -> {
                    connected = false
                    readyDeferred?.completeExceptionally(IOException("BLE GATT disconnected"))
                    incomingChunks.close(IOException("BLE GATT disconnected"))
                }
            }
        }

        @SuppressLint("MissingPermission")
        override fun onMtuChanged(gatt: BluetoothGatt, mtu: Int, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && mtu >= 23) {
                negotiatedMtu = mtu
            }
            if (hasConnectPermission()) {
                gatt.discoverServices()
            }
        }

        override fun onServicesDiscovered(gatt: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                readyDeferred?.completeExceptionally(IOException("Service discovery failed ($status)"))
                return
            }
            val pair = resolveObdCharacteristics(gatt)
            if (pair == null) {
                readyDeferred?.completeExceptionally(
                    IOException("No compatible ELM327 GATT write/notify characteristics found")
                )
                return
            }
            writeChar = pair.first
            notifyChar = pair.second
            readyDeferred?.complete(Unit)
        }

        override fun onDescriptorWrite(
            gatt: BluetoothGatt,
            descriptor: BluetoothGattDescriptor,
            status: Int
        ) {
            descriptorDeferred?.complete(status)
        }

        override fun onCharacteristicWrite(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            status: Int
        ) {
            writeDeferred?.complete(status)
        }

        override fun onCharacteristicChanged(
            gatt: BluetoothGatt,
            characteristic: BluetoothGattCharacteristic,
            value: ByteArray
        ) {
            if (value.isNotEmpty()) {
                incomingChunks.trySend(value.toString(Charsets.US_ASCII))
            }
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun connect() {
        withContext(Dispatchers.IO) {
            if (!hasConnectPermission()) {
                throw SecurityException("BLUETOOTH_CONNECT permission is required")
            }
            val ready = CompletableDeferred<Unit>()
            readyDeferred = ready

            val activeGatt = device.connectGatt(
                appContext,
                false,
                gattCallback,
                BluetoothDevice.TRANSPORT_LE
            ) ?: throw IOException("Failed to open BLE GATT client for $name")
            gatt = activeGatt

            val discoveryOk = withTimeoutOrNull(CONNECT_TIMEOUT_MS) {
                ready.await()
                true
            }
            if (discoveryOk != true) {
                disconnect()
                throw IOException("BLE GATT connect/service discovery timed out for $name")
            }

            val notify = notifyChar ?: throw IOException("Notify characteristic unavailable")
            if (!activeGatt.setCharacteristicNotification(notify, true)) {
                disconnect()
                throw IOException("Failed to enable BLE notifications")
            }
            val cccd = notify.getDescriptor(CCCD_UUID)
            if (cccd != null) {
                val enableValue = if ((notify.properties and BluetoothGattCharacteristic.PROPERTY_NOTIFY) != 0) {
                    BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
                } else {
                    BluetoothGattDescriptor.ENABLE_INDICATION_VALUE
                }
                val descSignal = CompletableDeferred<Int>()
                descriptorDeferred = descSignal
                val writeStatus = activeGatt.writeDescriptor(cccd, enableValue)
                if (writeStatus != BluetoothStatusCodes.SUCCESS) {
                    disconnect()
                    throw IOException("writeDescriptor failed ($writeStatus)")
                }
                val cccdStatus = withTimeoutOrNull(3_000L) { descSignal.await() }
                if (cccdStatus != BluetoothGatt.GATT_SUCCESS) {
                    disconnect()
                    throw IOException("CCCD write failed ($cccdStatus)")
                }
            }
            connected = true
        }
    }

    @SuppressLint("MissingPermission")
    override suspend fun sendCommand(command: String, timeoutMs: Long): String =
        commandMutex.withLock {
            withContext(Dispatchers.IO) {
                if (!hasConnectPermission()) {
                    throw SecurityException("BLUETOOTH_CONNECT permission is required")
                }
                val activeGatt = gatt ?: throw IOException("BLE GATT not connected")
                val targetChar = writeChar ?: throw IOException("BLE write characteristic missing")
                if (!connected) throw IOException("BLE GATT disconnected")

                while (incomingChunks.tryReceive().isSuccess) {
                    // flush stale notifications
                }

                val payload = (command.trim() + "\r").toByteArray(Charsets.US_ASCII)
                val maxChunk = (negotiatedMtu - 3).coerceAtLeast(20)
                val writeType = if ((targetChar.properties and BluetoothGattCharacteristic.PROPERTY_WRITE) != 0) {
                    BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                } else {
                    BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE
                }

                var offset = 0
                while (offset < payload.size) {
                    val end = (offset + maxChunk).coerceAtMost(payload.size)
                    val chunk = payload.copyOfRange(offset, end)
                    val ack = CompletableDeferred<Int>()
                    writeDeferred = ack
                    val status = activeGatt.writeCharacteristic(targetChar, chunk, writeType)
                    if (status != BluetoothStatusCodes.SUCCESS) {
                        throw IOException("BLE writeCharacteristic failed ($status)")
                    }
                    val writeResult = withTimeoutOrNull(2_000L) { ack.await() }
                    if (writeResult == null) {
                        throw IOException("BLE characteristic write timed out")
                    }
                    if (writeResult != BluetoothGatt.GATT_SUCCESS) {
                        throw IOException("BLE characteristic write error ($writeResult)")
                    }
                    offset = end
                }

                val response = StringBuilder()
                val done = withTimeoutOrNull(timeoutMs) {
                    while (true) {
                        val next = incomingChunks.receiveCatching()
                        val text = next.getOrNull()
                            ?: throw (next.exceptionOrNull() ?: IOException("BLE notification stream closed"))
                        response.append(text)
                        if (text.contains('>')) {
                            return@withTimeoutOrNull true
                        }
                    }
                    @Suppress("UNREACHABLE_CODE")
                    false
                }
                if (done != true && response.isEmpty()) {
                    throw IOException("Timed out waiting for BLE ELM327 response to $command")
                }
                response.toString()
            }
        }

    @SuppressLint("MissingPermission")
    override suspend fun disconnect() {
        withContext(Dispatchers.IO) {
            connected = false
            readyDeferred?.cancel()
            readyDeferred = null
            writeDeferred?.cancel()
            writeDeferred = null
            descriptorDeferred?.cancel()
            descriptorDeferred = null
            incomingChunks.close()
            if (hasConnectPermission()) {
                runCatching { gatt?.disconnect() }
            }
            runCatching { gatt?.close() }
            gatt = null
            writeChar = null
            notifyChar = null
        }
    }

    private fun hasConnectPermission(): Boolean =
        ContextCompat.checkSelfPermission(
            appContext,
            Manifest.permission.BLUETOOTH_CONNECT
        ) == PackageManager.PERMISSION_GRANTED

    private fun resolveObdCharacteristics(
        gatt: BluetoothGatt
    ): Pair<BluetoothGattCharacteristic, BluetoothGattCharacteristic>? {
        val services = gatt.services.orEmpty()
        // 1. Known ELM327 BLE services (FFF0, FFE0, Nordic NUS)
        val fff0 = services.firstOrNull { it.uuid == UUID_SERVICE_FFF0 }
        if (fff0 != null) {
            val notify = fff0.getCharacteristic(UUID_CHAR_FFF1)
            val write = fff0.getCharacteristic(UUID_CHAR_FFF2) ?: notify
            if (write != null && notify != null && isWritable(write) && isNotifiable(notify)) {
                return write to notify
            }
        }
        val ffe0 = services.firstOrNull { it.uuid == UUID_SERVICE_FFE0 }
        if (ffe0 != null) {
            val ch = ffe0.getCharacteristic(UUID_CHAR_FFE1)
            if (ch != null && isWritable(ch) && isNotifiable(ch)) {
                return ch to ch
            }
        }
        val nus = services.firstOrNull { it.uuid == UUID_SERVICE_NUS }
        if (nus != null) {
            val write = nus.getCharacteristic(UUID_CHAR_NUS_RX)
            val notify = nus.getCharacteristic(UUID_CHAR_NUS_TX)
            if (write != null && notify != null && isWritable(write) && isNotifiable(notify)) {
                return write to notify
            }
        }

        // 2. Generic fallback excluding GAP (1800) / GATT (1801)
        for (service in services) {
            if (service.uuid == UUID_GENERIC_ACCESS || service.uuid == UUID_GENERIC_ATTRIBUTE) continue
            val write = service.characteristics.firstOrNull(::isWritable)
            val notify = service.characteristics.firstOrNull(::isNotifiable)
            if (write != null && notify != null) {
                return write to notify
            }
        }
        return null
    }

    private fun isWritable(char: BluetoothGattCharacteristic): Boolean =
        (char.properties and (BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE)) != 0

    private fun isNotifiable(char: BluetoothGattCharacteristic): Boolean =
        (char.properties and (BluetoothGattCharacteristic.PROPERTY_NOTIFY or BluetoothGattCharacteristic.PROPERTY_INDICATE)) != 0

    companion object {
        private val CCCD_UUID = UUID.fromString("00002902-0000-1000-8000-00805f9b34fb")
        private val UUID_GENERIC_ACCESS = UUID.fromString("00001800-0000-1000-8000-00805f9b34fb")
        private val UUID_GENERIC_ATTRIBUTE = UUID.fromString("00001801-0000-1000-8000-00805f9b34fb")
        private val UUID_SERVICE_FFF0 = UUID.fromString("0000fff0-0000-1000-8000-00805f9b34fb")
        private val UUID_CHAR_FFF1 = UUID.fromString("0000fff1-0000-1000-8000-00805f9b34fb")
        private val UUID_CHAR_FFF2 = UUID.fromString("0000fff2-0000-1000-8000-00805f9b34fb")
        private val UUID_SERVICE_FFE0 = UUID.fromString("0000ffe0-0000-1000-8000-00805f9b34fb")
        private val UUID_CHAR_FFE1 = UUID.fromString("0000ffe1-0000-1000-8000-00805f9b34fb")
        private val UUID_SERVICE_NUS = UUID.fromString("6e400001-b5a3-f393-e0a9-e50e24dcca9e")
        private val UUID_CHAR_NUS_RX = UUID.fromString("6e400002-b5a3-f393-e0a9-e50e24dcca9e")
        private val UUID_CHAR_NUS_TX = UUID.fromString("6e400003-b5a3-f393-e0a9-e50e24dcca9e")
        private const val CONNECT_TIMEOUT_MS = 10_000L
    }
}
