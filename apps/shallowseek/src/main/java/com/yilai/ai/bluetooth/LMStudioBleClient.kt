package com.yilai.ai.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCallback
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.BluetoothStatusCodes
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanFilter
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.os.ParcelUuid
import android.os.PowerManager
import android.util.Log
import com.yilai.ai.data.DeviceTools
import com.yilai.ai.data.SettingsRepository
import com.yilai.ai.data.WorkerChat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.onSubscription
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import java.nio.charset.StandardCharsets
import java.util.concurrent.atomic.AtomicInteger

import kotlin.time.Duration.Companion.milliseconds

private const val TAG = "LMStudioBleClient"

@SuppressLint("MissingPermission")
class LMStudioBleClient(private val context: Context) : AiTransport {
    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val adapter: BluetoothAdapter? get() = bluetoothManager?.adapter

    private var gatt: BluetoothGatt? = null
    private var rxChar: BluetoothGattCharacteristic? = null
    private var ctrlChar: BluetoothGattCharacteristic? = null
    private var txChar: BluetoothGattCharacteristic? = null

    private var currentMtu = 23
    /** Set when the user taps disconnect, so we do not fight them by reconnecting. */
    @Volatile private var userInitiatedDisconnect = false
    @Volatile private var reconnectAttempts = 0
    private var reconnectJob: Job? = null
    private var keepAliveJob: Job? = null
    private var lastKnownDevice: BluetoothDevice? = null
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val writeMutex = Mutex()
    private val rpcMutex = Mutex()
    @Volatile private var writeAck: CompletableDeferred<Int>? = null

    private val _connectionState = MutableStateFlow(ConnectionStatus.DISCONNECTED)
    override val connectionState = _connectionState.asStateFlow()

    // ---- Ordered token pipeline ----
    // BLE notifications arrive serially on one binder thread. We drop raw deltas into an
    // unlimited FIFO channel (never blocking that thread) and a single consumer forwards
    // them in strict order. This replaces the old "one coroutine per packet" approach whose
    // coroutines could be reordered / coalesced (the cause of text appearing all at once).
    private val tokenChannel = Channel<String>(capacity = Channel.UNLIMITED)
    private val _streamedTokens = MutableSharedFlow<String>(replay = 0, extraBufferCapacity = 256)
    override val streamedTokens = _streamedTokens.asSharedFlow()
    private val streamUtf8 = IncrementalUtf8Decoder()
    private val reasoningUtf8 = IncrementalUtf8Decoder()

    private val _isGenerating = MutableStateFlow(value = false)
    override val isGenerating = _isGenerating.asStateFlow()

    private val pendingTokensAtomic = AtomicInteger(0)
    private val _pendingTokenCount = MutableStateFlow(0)
    override val pendingTokenCount = _pendingTokenCount.asStateFlow()

    override fun onTokenConsumed() {
        while (true) {
            val cur = pendingTokensAtomic.get()
            if (cur <= 0) {
                _pendingTokenCount.value = 0
                return
            }
            if (pendingTokensAtomic.compareAndSet(cur, cur - 1)) {
                _pendingTokenCount.value = cur - 1
                return
            }
        }
    }

    private fun enqueueToken(piece: String) {
        if (piece.isNotEmpty()) {
            _pendingTokenCount.value = pendingTokensAtomic.incrementAndGet()
            tokenChannel.trySend(piece)
        }
    }

    private val _availableModels = MutableStateFlow<List<String>>(emptyList())
    override val availableModels = _availableModels.asStateFlow()

    private val _remoteModelCatalog = MutableStateFlow<List<BleProtocol.RemoteModelOption>>(emptyList())
    override val remoteModelCatalog = _remoteModelCatalog.asStateFlow()

    @Volatile private var peerTurnWakeLock: PowerManager.WakeLock? = null

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    override val connectedDeviceName = _connectedDeviceName.asStateFlow()

    // ---- Account / chat server responses ----
    private val _authResult = MutableSharedFlow<BleProtocol.AuthResponse>(extraBufferCapacity = 8)
    @Suppress("unused")
    val authResult = _authResult.asSharedFlow()
    private val _logoutResult = MutableSharedFlow<BleProtocol.SimpleOk>(extraBufferCapacity = 8)
    @Suppress("unused")
    val logoutResult = _logoutResult.asSharedFlow()
    private val _chatSummaries = MutableStateFlow<List<BleProtocol.ChatSummary>>(emptyList())
    override val chatSummaries = _chatSummaries.asStateFlow()
    private val _chatListResult = MutableSharedFlow<List<BleProtocol.ChatSummary>>(extraBufferCapacity = 8)
    private val _loadedChat = MutableSharedFlow<BleProtocol.StoredChat>(extraBufferCapacity = 8)
    @Suppress("unused")
    val loadedChat = _loadedChat.asSharedFlow()
    private val _createChatResult = MutableSharedFlow<BleProtocol.CreateChatResponse>(extraBufferCapacity = 8)
    private val _deleteChatResult = MutableSharedFlow<BleProtocol.DeleteChatResponse>(extraBufferCapacity = 8)
    private val _devicesResult = MutableSharedFlow<BleProtocol.DevicesResponse>(extraBufferCapacity = 8)
    private val _signOutDeviceResult = MutableSharedFlow<BleProtocol.SimpleOk>(extraBufferCapacity = 8)
    private val _renameDeviceResult = MutableSharedFlow<BleProtocol.RenameDeviceResponse>(extraBufferCapacity = 8)
    private val _turnPersisted = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val turnPersisted = _turnPersisted.asSharedFlow()
    private val _outputStarted = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    override val outputStarted = _outputStarted.asSharedFlow()
    /** Transient banner text (model routing, permission use). */
    private val _banner = MutableStateFlow<String?>(null)
    override val banner = _banner.asStateFlow()

    /** Reasoning ("thinking") text for the turn in flight; cleared at each boundary. */
    private val _reasoning = MutableStateFlow("")
    override val reasoning = _reasoning.asStateFlow()

    private val _usage = MutableStateFlow<BleProtocol.UsageLimits?>(null)
    override val usage = _usage.asStateFlow()

    private val _serverError = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val serverError = _serverError.asSharedFlow()

    private val _sessionExpired = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val sessionExpired = _sessionExpired.asSharedFlow()

    /** Whether the Mac can reach the model provider; null until it tells us. */
    private val _upstreamOnline = MutableStateFlow<Boolean?>(null)
    override val upstreamOnline = _upstreamOnline.asStateFlow()

    /** The relayed request currently being answered by the worker app, if any. */
    private var relayJob: Job? = null
    /** Key from Settings for the turn in flight; beats the account's stored key for a relay. */
    @Volatile private var lastApiKey: String? = null

    private val json = Json { ignoreUnknownKeys = true }

    // One reassembler per multipart message type.
    private val reassemblers = HashMap<Byte, BleProtocol.PacketReassembler>()
    private val connLock = Any()
    @Volatile private var isScanning = false
    private var scanTimeoutJob: Job? = null
    private var connectJob: Job? = null

    enum class ConnectionStatus { DISCONNECTED, SCANNING, CONNECTING, READY, ERROR }

    init {
        // Single ordered consumer for streamed tokens.
        scope.launch {
            for (token in tokenChannel) {
                _streamedTokens.emit(token)
            }
        }
    }

    // Connection

    override fun startScanAndConnect() {
        val scanner = synchronized(connLock) {
            userInitiatedDisconnect = false
            val current = _connectionState.value
            if (isScanning || (current == ConnectionStatus.CONNECTING) || (current == ConnectionStatus.READY)) {
                return
            }
            Log.d(TAG, "Initiating Bluetooth LE scan...")
            val bluetoothAdapter = adapter
            if (bluetoothAdapter == null || !bluetoothAdapter.isEnabled) {
                _connectionState.value = ConnectionStatus.ERROR
                return
            }
            val leScanner = bluetoothAdapter.bluetoothLeScanner
            if (leScanner == null) {
                _connectionState.value = ConnectionStatus.ERROR
                return
            }
            _connectionState.value = ConnectionStatus.SCANNING
            isScanning = true
            leScanner
        }

        val filters = mutableListOf(
            ScanFilter.Builder().setServiceUuid(ParcelUuid(BleProtocol.SERVICE_UUID)).build(),
            ScanFilter.Builder().setServiceUuid(ParcelUuid(BleProtocol.SHORT_SERVICE_UUID)).build(),
            ScanFilter.Builder().setDeviceName("LMBridge").build(),
            ScanFilter.Builder().setDeviceName("LMStudioBridge").build(),
        )
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY)
            .setMatchMode(ScanSettings.MATCH_MODE_AGGRESSIVE)
            .setNumOfMatches(ScanSettings.MATCH_NUM_MAX_ADVERTISEMENT)
            .setReportDelay(0)
            .build()

        try {
            scanner.startScan(filters, settings, scanCallback)
        } catch (_: Exception) {
            try {
                scanner.startScan(null, settings, scanCallback)
            } catch (_: Exception) {
                synchronized(connLock) {
                    _connectionState.value = ConnectionStatus.ERROR
                    isScanning = false
                }
            }
        }

        scanTimeoutJob?.cancel()
        scanTimeoutJob = scope.launch {
            delay(20_000.milliseconds)
            if (isScanning && _connectionState.value == ConnectionStatus.SCANNING) {
                stopScan()
                _connectionState.value = ConnectionStatus.DISCONNECTED
            }
        }
    }

    private fun stopScan() {
        synchronized(connLock) {
            if (!isScanning) return
            isScanning = false
        }
        scanTimeoutJob?.cancel()
        scanTimeoutJob = null
        try { adapter?.bluetoothLeScanner?.stopScan(scanCallback) } catch (_: Exception) {}
    }

    private val scanCallback = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult?) {
            if (!isScanning) return
            val scanRecord = result?.scanRecord
            val device = result?.device ?: return
            val devName = device.name ?: scanRecord?.deviceName ?: ""
            val matchesUuid = scanRecord?.serviceUuids?.any {
                it.uuid == BleProtocol.SERVICE_UUID || it.uuid == BleProtocol.SHORT_SERVICE_UUID
            } == true
            val matchesName = devName.contains("LMBridge", ignoreCase = true) ||
                devName.contains("LMStudio", ignoreCase = true)
            if (matchesUuid || matchesName) {
                synchronized(connLock) {
                    if (!isScanning || _connectionState.value != ConnectionStatus.SCANNING) return
                    isScanning = false
                    _connectionState.value = ConnectionStatus.CONNECTING
                }
                scanTimeoutJob?.cancel()
                scanTimeoutJob = null
                try { adapter?.bluetoothLeScanner?.stopScan(this) } catch (_: Exception) {}
                _connectedDeviceName.value = devName.ifEmpty { "LM Studio Bridge" }
                connectJob?.cancel()
                connectJob = scope.launch {
                    delay(80)
                    connectToGatt(device)
                }
            }
        }

        override fun onScanFailed(errorCode: Int) {
            synchronized(connLock) {
                isScanning = false
                _connectionState.value = ConnectionStatus.ERROR
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun connectToGatt(device: BluetoothDevice) {
        synchronized(connLock) {
            try {
                lastKnownDevice = device
                val old = gatt
                gatt = null
                try { old?.disconnect() } catch (_: Exception) {}
                try { old?.close() } catch (_: Exception) {}
                @Suppress("DEPRECATION")
                gatt = device.connectGatt(context, false, gattCallback, BluetoothDevice.TRANSPORT_LE)
            } catch (_: Exception) {
                _connectionState.value = ConnectionStatus.ERROR
            }
        }
    }

    private val gattCallback = object : BluetoothGattCallback() {
        override fun onConnectionStateChange(g: BluetoothGatt?, status: Int, newState: Int) {
            if (g == null || g !== gatt) {
                try { g?.close() } catch (_: Exception) {}
                return
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                // Calling the hidden BluetoothGatt.refresh() here used to break the link
                // on some devices; it is now only a fallback when service discovery fails.
                _connectionState.value = ConnectionStatus.CONNECTING
                runCatching { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) }
                val requested = g.requestMtu(512)
                if (!requested) g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                releasePeerWakeLock()
                _isGenerating.value = false
                _connectedDeviceName.value = null
                _upstreamOnline.value = null
                _remoteModelCatalog.value = emptyList()
                relayJob?.cancel()
                rxChar = null; txChar = null; ctrlChar = null
                writeAck?.complete(BluetoothGatt.GATT_FAILURE)
                writeAck = null
                streamUtf8.reset()
                reasoningUtf8.reset()
                synchronized(reassemblers) { reassemblers.values.forEach { it.reset() } }
                keepAliveJob?.cancel()
                synchronized(connLock) {
                    if (gatt === g) gatt = null
                }
                try { g.close() } catch (_: Exception) {}

                if (!userInitiatedDisconnect) {
                    scheduleReconnect()
                } else {
                    _connectionState.value = ConnectionStatus.DISCONNECTED
                }
            }
        }

        override fun onCharacteristicWrite(
            g: BluetoothGatt?,
            characteristic: BluetoothGattCharacteristic?,
            status: Int,
        ) {
            if (g !== gatt) return
            writeAck?.complete(status)
        }

        override fun onMtuChanged(g: BluetoothGatt?, mtu: Int, status: Int) {
            if (g == null || (g !== gatt)) return
            currentMtu = if (status == BluetoothGatt.GATT_SUCCESS) mtu else 23
            g.discoverServices()
        }

        override fun onServicesDiscovered(g: BluetoothGatt?, status: Int) {
            if (g == null || (g !== gatt)) return
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _connectionState.value = ConnectionStatus.ERROR; return
            }
            val service = g.getService(BleProtocol.SERVICE_UUID)
            if (service == null) {
                // Stale GATT cache is the usual reason; nudge it once and retry.
                if (refreshGattCache(g)) { g.discoverServices(); return }
                _connectionState.value = ConnectionStatus.ERROR; return
            }
            rxChar = service.getCharacteristic(BleProtocol.RX_CHAR_UUID)
            txChar = service.getCharacteristic(BleProtocol.TX_CHAR_UUID)
            ctrlChar = service.getCharacteristic(BleProtocol.CTRL_CHAR_UUID)
            if (rxChar == null || txChar == null) {
                _connectionState.value = ConnectionStatus.ERROR; return
            }
            enableNotifications(g, txChar!!)
        }

        override fun onDescriptorWrite(g: BluetoothGatt?, descriptor: BluetoothGattDescriptor?, status: Int) {
            if (g == null || (g !== gatt)) return
            reconnectAttempts = 0
            scope.launch {
                // Give Android's internal GATT mDeviceBusy lock a brief moment to settle
                // after descriptor write completes before firing initial characteristic writes.
                delay(40.milliseconds)
                if (g === gatt) {
                    runCatching { g.requestConnectionPriority(BluetoothGatt.CONNECTION_PRIORITY_HIGH) }
                    if (adapter?.isLeCodedPhySupported == true) {
                        val mask = BluetoothDevice.PHY_LE_1M_MASK or BluetoothDevice.PHY_LE_CODED_MASK
                        runCatching { g.setPreferredPhy(mask, mask, BluetoothDevice.PHY_OPTION_S8) }
                    }
                    _connectionState.value = ConnectionStatus.READY
                    startKeepAlive()
                    fetchAvailableModels()
                }
            }
        }

        @Deprecated("Deprecated in Java")
        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            if (g !== gatt) return
            @Suppress("DEPRECATION")
            characteristic.value?.let { handleIncomingPacket(it) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, value: ByteArray) {
            if (g !== gatt) return
            handleIncomingPacket(value)
        }
    }

    private fun refreshGattCache(gatt: BluetoothGatt?): Boolean {
        return try {
            val m = gatt?.javaClass?.getMethod("refresh")
            (m?.invoke(gatt) as? Boolean) ?: false
        } catch (_: Exception) { false }
    }

    private fun enableNotifications(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
        g.setCharacteristicNotification(characteristic, true)
        val cccd = characteristic.getDescriptor(BleProtocol.CCCD_UUID)
        if (cccd != null) {
            try {
                g.writeDescriptor(cccd, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
            } catch (_: Exception) {
                _connectionState.value = ConnectionStatus.READY
                fetchAvailableModels()
            }
        } else {
            _connectionState.value = ConnectionStatus.READY
            fetchAvailableModels()
        }
    }

    // ===================================================================================
    // Incoming packets
    // ===================================================================================

    private fun handleIncomingPacket(value: ByteArray) {
        val packet = BleProtocol.unpack(value) ?: return

        when (packet.type) {
            BleProtocol.TYPE_OUTPUT_STARTED -> {
                _outputStarted.tryEmit(Unit)
            }
            BleProtocol.TYPE_RESPONSE_STREAM -> {
                // Feed raw bytes through the incremental UTF-8 decoder so multibyte
                // characters split across BLE packets never corrupt.
                val piece = streamUtf8.add(packet.payload)
                if (piece.isNotEmpty()) _outputStarted.tryEmit(Unit)
                enqueueToken(piece)
            }
            BleProtocol.TYPE_ROUTING_NOTICE -> {
                val text = String(packet.payload, StandardCharsets.UTF_8)
                if (text.isNotBlank()) showBanner(text)
            }
            BleProtocol.TYPE_UPSTREAM_STATUS -> {
                try {
                    _upstreamOnline.value = json.decodeFromString<BleProtocol.UpstreamStatus>(
                        String(packet.payload, StandardCharsets.UTF_8)
                    ).online
                } catch (e: Exception) { Log.w(TAG, "upstream status parse", e) }
            }
            BleProtocol.TYPE_RELAY_REQUEST -> collectMultipart(packet)?.let { bytes ->
                try {
                    startRelay(json.decodeFromString<BleProtocol.RelayRequest>(String(bytes, StandardCharsets.UTF_8)))
                } catch (e: Exception) {
                    Log.e(TAG, "relay request parse", e)
                    _serverError.tryEmit("Unreadable worker response.")
                    _isGenerating.value = false
                }
            }
            BleProtocol.TYPE_REASONING_STREAM -> {
                val piece = reasoningUtf8.add(packet.payload)
                if (piece.isNotEmpty()) {
                    _outputStarted.tryEmit(Unit)
                    _reasoning.value += piece
                }
            }
            BleProtocol.TYPE_RESPONSE_COMPLETE -> {
                releasePeerWakeLock()
                reasoningUtf8.reset()

                val tail = streamUtf8.flush()
                enqueueToken(tail)
                streamUtf8.reset()
                if (packet.payload.isNotEmpty()) {
                    val piece = streamUtf8.add(packet.payload)
                    val end = streamUtf8.flush()
                    enqueueToken(piece)
                    enqueueToken(end)
                    streamUtf8.reset()
                }
                scope.launch(Dispatchers.Main) {
                    delay(120)
                    _isGenerating.value = false
                }
            }
            BleProtocol.TYPE_RESPONSE_ERROR -> {
                releasePeerWakeLock()
                streamUtf8.reset()
                reasoningUtf8.reset()
                _reasoning.value = ""
                val msg = String(packet.payload, StandardCharsets.UTF_8)
                Log.e(TAG, "Server error: $msg")
                if (msg.contains("session has expired", ignoreCase = true) ||
                    msg.contains("not signed in", ignoreCase = true) ||
                    msg.contains("signed out", ignoreCase = true)
                ) {
                    _sessionExpired.tryEmit(msg)
                } else {
                    _serverError.tryEmit(msg)
                }
                _isGenerating.value = false
            }
            BleProtocol.TYPE_RESPONSE_USAGE -> {
                collectMultipart(packet)?.let { bytes ->
                    try {
                        val parsed = json.decodeFromString<BleProtocol.UsageLimits>(String(bytes, StandardCharsets.UTF_8))
                        _usage.value = parsed
                    } catch (e: Exception) { Log.w(TAG, "usage parse", e) }
                }
            }
            BleProtocol.TYPE_RESPONSE_MODEL_LIST -> {
                collectMultipart(packet)?.let { bytes ->
                    try {
                        _availableModels.value = json.decodeFromString<List<String>>(String(bytes, StandardCharsets.UTF_8))
                    } catch (e: Exception) { Log.e(TAG, "model list parse", e) }
                }
            }
            BleProtocol.TYPE_RESPONSE_MODEL_CATALOG -> {
                collectMultipart(packet)?.let { bytes ->
                    try {
                        _remoteModelCatalog.value =
                            json.decodeFromString<List<BleProtocol.RemoteModelOption>>(String(bytes, StandardCharsets.UTF_8))
                    } catch (e: Exception) { Log.e(TAG, "model catalog parse", e) }
                }
            }

            // ---- Account / chat multipart responses ----
            BleProtocol.TYPE_AUTH_RESPONSE -> collectMultipart(packet)?.let { emitDecoded(it, _authResult) }
            BleProtocol.TYPE_LOGOUT_RESPONSE -> collectMultipart(packet)?.let { emitDecoded(it, _logoutResult) }
            BleProtocol.TYPE_RESPONSE_CHAT_LIST -> collectMultipart(packet)?.let { bytes ->
                try {
                    val list = json.decodeFromString<List<BleProtocol.ChatSummary>>(String(bytes, StandardCharsets.UTF_8))
                    _chatSummaries.value = list
                    _chatListResult.tryEmit(list)
                } catch (e: Exception) { Log.e(TAG, "chat list parse", e) }
            }
            BleProtocol.TYPE_RESPONSE_MESSAGES -> collectMultipart(packet)?.let { emitDecoded(it, _loadedChat) }
            BleProtocol.TYPE_CREATE_CHAT_RESPONSE -> collectMultipart(packet)?.let { emitDecoded(it, _createChatResult) }
            BleProtocol.TYPE_DELETE_CHAT_RESPONSE -> collectMultipart(packet)?.let { emitDecoded(it, _deleteChatResult) }
            BleProtocol.TYPE_RESPONSE_DEVICES -> collectMultipart(packet)?.let { bytes ->
                try {
                    val str = String(bytes, StandardCharsets.UTF_8).trim()
                    val parsed = if (str.startsWith("[")) {
                        BleProtocol.DevicesResponse(json.decodeFromString<List<BleProtocol.AccountDevice>>(str))
                    } else {
                        json.decodeFromString<BleProtocol.DevicesResponse>(str)
                    }
                    _devicesResult.tryEmit(parsed)
                } catch (e: Exception) { Log.e(TAG, "devices parse", e) }
            }
            BleProtocol.TYPE_SIGNOUT_DEVICE_RESPONSE -> collectMultipart(packet)?.let { emitDecoded(it, _signOutDeviceResult) }
            BleProtocol.TYPE_RENAME_DEVICE_RESPONSE -> collectMultipart(packet)?.let { emitDecoded(it, _renameDeviceResult) }
            BleProtocol.TYPE_TURN_PERSISTED -> {
                try {
                    _turnPersisted.tryEmit(json.decodeFromString<BleProtocol.TurnPersisted>(String(packet.payload, StandardCharsets.UTF_8)).chat_id)
                } catch (_: Exception) {}
            }

            // ---- OTA ----
            // Legacy BLE APK transfer packets are ignored.
            BleProtocol.TYPE_UPDATE_AVAILABLE,
            BleProtocol.TYPE_OTA_START,
            BleProtocol.TYPE_OTA_CHUNK,
            BleProtocol.TYPE_OTA_COMPLETE,
            BleProtocol.TYPE_OTA_CANCEL -> {
                Log.d(TAG, "Ignoring legacy BLE OTA packet (${packet.type})")
            }
            BleProtocol.TYPE_PONG -> { /* heartbeat */ }
        }
    }

    private inline fun <reified T> emitDecoded(bytes: ByteArray, flow: MutableSharedFlow<T>) {
        try {
            flow.tryEmit(json.decodeFromString(String(bytes, StandardCharsets.UTF_8)))
        } catch (e: Exception) { Log.e(TAG, "decode ${T::class.simpleName}", e) }
    }

    /** Append a packet to the reassembler for its type; returns the full bytes when complete. */
    private fun collectMultipart(packet: BleProtocol.Packet): ByteArray? {
        if ((packet.total <= 1) && (packet.seq == 0)) return packet.payload
        val r = synchronized(reassemblers) {
            reassemblers.getOrPut(packet.type) { BleProtocol.PacketReassembler() }
        }
        return r.append(packet)
    }

    // ===================================================================================
    // Outgoing writes
    // ===================================================================================

    private suspend fun writeCharacteristicBytes(
        g: BluetoothGatt,
        characteristic: BluetoothGattCharacteristic,
        data: ByteArray,
    ): Boolean {
        val writeType = if (characteristic.properties and BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE != 0)
            BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE else BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT

        repeat(5) { attempt ->
            val ack = CompletableDeferred<Int>()
            writeAck = ack
            val status = try {
                g.writeCharacteristic(characteristic, data, writeType)
            } catch (t: Throwable) {
                Log.w(TAG, "BLE writeCharacteristic threw (${data.size} bytes): ${t.message}")
                writeAck = null
                return false
            }
            if (status == BluetoothStatusCodes.SUCCESS) {
                val timeoutMs = if (writeType == BluetoothGattCharacteristic.WRITE_TYPE_NO_RESPONSE) 180.milliseconds else 1200.milliseconds
                withTimeoutOrNull(timeoutMs) { ack.await() }
                return true
            }
            // Stack busy (e.g. ERROR_GATT_WRITE_REQUEST_BUSY): back off briefly and retry.
            delay(15L * (attempt + 1))
        }
        Log.w(TAG, "BLE writeCharacteristic failed after retries (${data.size} bytes)")
        return false
    }

    /**
     * Encode and write a small JSON control/request object as a single packet (suspend for ordering).
     * Must be `reified inline`: with a plain `Any?` parameter kotlinx.serialization resolves the
     * serializer for `Any` (which doesn't exist) and crashes at runtime. Reified captures the
     * concrete DTO type at the call site. Pass `null` to send an empty payload (ping/model list).
     */
    private suspend inline fun <reified T> sendObject(type: Byte, payload: T) {
        val g = gatt ?: return
        val target = ctrlChar ?: rxChar ?: return
        val bytes = when (payload) {
            null -> ByteArray(0)
            else -> json.encodeToString(payload).toByteArray(StandardCharsets.UTF_8)
        }
        sendBytesMultipart(g, target, type, bytes)
    }

    private suspend fun sendBytesMultipart(
        g: BluetoothGatt,
        target: BluetoothGattCharacteristic,
        type: Byte,
        bytes: ByteArray,
    ) {
        if (bytes.isEmpty()) {
            val packet = BleProtocol.Packet(type, 0, 1, ByteArray(0))
            writeMutex.withLock { writeCharacteristicBytes(g, target, BleProtocol.pack(packet)) }
            return
        }
        val maxPayload = maxOf(14, minOf(480, currentMtu - 9))
        val totalChunks = ((bytes.size + maxPayload - 1) / maxPayload).coerceAtLeast(1)
        writeMutex.withLock {
            var offset = 0
            var seq = 0
            while (offset < bytes.size) {
                val end = minOf(bytes.size, offset + maxPayload)
                val chunk = bytes.copyOfRange(offset, end)
                val packet = BleProtocol.Packet(type, seq, totalChunks, chunk)
                if (!writeCharacteristicBytes(g, target, BleProtocol.pack(packet))) {
                    break
                }
                offset = end
                seq++
                if (offset < bytes.size) delay(8.milliseconds)
            }
        }
    }

    override fun sendPrompt(
        prompt: String,
        systemPrompt: String?,
        model: String?,
        provider: String?,
        messages: List<BleProtocol.ChatMessagePayload>?,
        temperature: Double?,
        maxTokens: Int?,
        token: String?,
        chatId: String?,
        memoryEnabled: Boolean?,
        /** "low" for chat, "off" for the assistant path. */
        thinkingLevel: String?,
        imageBase64: String?,
        imageMediaType: String?,
        imageLabel: String?,
        apiKey: String?,
        context: String?,
        tempChat: Boolean?,
        textingMode: Boolean?,
        peerDeviceId: String?,
        hasWorker: Boolean?,
    ): Boolean {
        val rx = rxChar ?: return false
        val g = gatt ?: return false

        if (!peerDeviceId.isNullOrBlank()) {
            acquirePeerWakeLock()
        } else {
            releasePeerWakeLock()
        }
        streamUtf8.reset()
        reasoningUtf8.reset()
        _isGenerating.value = true
        lastApiKey = apiKey
        val repo = SettingsRepository(this.context)
        val request = BleProtocol.ChatRequest(
            prompt = prompt,
            system_prompt = systemPrompt,
            model = model,
            provider = provider,
            stream = true,
            temperature = temperature,
            max_tokens = maxTokens,
            messages = messages,
            token = token,
            chat_id = chatId,
            tools = DeviceTools.CLIENT_CAPABILITY_TAGS,
            thinking = thinkingLevel,
            clientVersion = installedVersionCode(),
            memory = if (tempChat == true) false else memoryEnabled,
            imageBase64 = imageBase64,
            imageMediaType = imageMediaType,
            imageLabel = imageLabel,
            apiKey = apiKey,
            context = context,
            // This build can answer a no-internet turn through the worker app.
            relay = true,
            tempChat = tempChat,
            textingMode = textingMode,
            deviceId = repo.getOrCreateDeviceId(),
            deviceName = repo.getDeviceName(),
            capabilities = DeviceTools.localCapabilities(this.context),
            permissions = DeviceTools.summarizePermissions(this.context),
            appVersion = runCatching { this.context.packageManager.getPackageInfo(this.context.packageName, 0).versionName }.getOrNull(),
            peerDeviceId = peerDeviceId,
            hasWorker = hasWorker,
        )
        val jsonBytes = json.encodeToString(request).toByteArray(StandardCharsets.UTF_8)
        val maxPayload = maxOf(14, minOf(480, currentMtu - 9))
        val totalChunks = (jsonBytes.size + maxPayload - 1) / maxPayload

        scope.launch {
            writeMutex.withLock {
                var offset = 0
                var seq = 0
                while (offset < jsonBytes.size) {
                    if (gatt == null || !_isGenerating.value) break
                    val length = minOf(maxPayload, jsonBytes.size - offset)
                    val chunk = jsonBytes.copyOfRange(offset, offset + length)
                    val isLast = offset + length >= jsonBytes.size
                    val type = if (isLast) BleProtocol.TYPE_PROMPT_COMPLETE else BleProtocol.TYPE_PROMPT_CHUNK
                    val ok = writeCharacteristicBytes(g, rx, BleProtocol.pack(BleProtocol.Packet(type, seq, totalChunks, chunk)))
                    if (!ok) {
                        _isGenerating.value = false
                        _serverError.tryEmit("Bluetooth write failed while sending prompt.")
                        break
                    }
                    offset += length
                    seq++
                    if (!isLast) delay(8.milliseconds)
                }
            }
        }
        return true
    }

    override fun cancelGeneration() {
        // Stops the worker too: the bridge drops its pending relay when it gets the cancel below.
        releasePeerWakeLock()
        relayJob?.cancel()
        _isGenerating.value = false
        pendingTokensAtomic.set(0)
        _pendingTokenCount.value = 0
        streamUtf8.reset()
        reasoningUtf8.reset()
        scope.launch {
            val g = gatt ?: return@launch
            val ctrl = ctrlChar ?: rxChar ?: return@launch
            writeMutex.withLock {
                writeCharacteristicBytes(g, ctrl, BleProtocol.pack(BleProtocol.Packet(BleProtocol.TYPE_CANCEL_GENERATION, 0, 1, ByteArray(0))))
            }
        }
    }

    // ===================================================================================
    // Worker relay: the Mac has no internet, so the worker app answers and the Mac only saves
    // ===================================================================================

    private fun startRelay(request: BleProtocol.RelayRequest) {
        relayJob?.cancel()
        relayJob = scope.launch {
            val answer = StringBuilder()
            var outputSignalSent = false
            val outcome = try {
                WorkerChat(context).run(
                    request = request,
                    // Settings key first, then the account's own key from the Mac, then the
                    // worker's stored one (an empty key makes the worker fall back to that).
                    apiKey = lastApiKey?.trim()?.takeIf { it.isNotEmpty() } ?: request.apiKey,
                    onOutputStarted = {
                        if (!outputSignalSent) {
                            outputSignalSent = true
                            _outputStarted.tryEmit(Unit)
                        }
                    },
                    onText = { piece ->
                        answer.append(piece)
                        enqueueToken(piece)
                    },
                    onReasoning = { piece -> _reasoning.value += piece },
                )
            } catch (e: CancellationException) {
                // User pressed stop (or the link dropped); the Mac drops its side on its own.
                throw e
            }

            when (outcome) {
                is WorkerChat.Outcome.Done -> {
                    if (answer.isBlank()) {
                        if (request.allowBlank == true) {
                            if (!outputSignalSent) {
                                outputSignalSent = true
                                _outputStarted.tryEmit(Unit)
                            }
                            sendRelayResult(
                                BleProtocol.RelayResult(
                                    requestId = request.requestId,
                                    ok = true,
                                    text = "",
                                    billableTokens = outcome.billableTokens,
                                    finishReason = outcome.finishReason,
                                )
                            )
                        } else {
                            val why = if (outcome.finishReason == "length") {
                                "The model used its whole allowance thinking and returned no text. Try again."
                            } else {
                                "The model returned no text. Please try again."
                            }
                            _serverError.tryEmit(why)
                            sendRelayResult(BleProtocol.RelayResult(request.requestId, ok = false, error = why))
                        }
                    } else {
                        sendRelayResult(
                            BleProtocol.RelayResult(
                                requestId = request.requestId,
                                ok = true,
                                text = answer.toString(),
                                billableTokens = outcome.billableTokens,
                                finishReason = outcome.finishReason,
                            )
                        )
                    }
                    delay(200)
                    _isGenerating.value = false
                }
                is WorkerChat.Outcome.Failed -> {
                    if (request.allowFailover != true) {
                        _serverError.tryEmit(outcome.message)
                    }
                    sendRelayResult(
                        BleProtocol.RelayResult(
                            requestId = request.requestId,
                            ok = false,
                            error = outcome.message,
                            httpStatus = outcome.httpStatus,
                        )
                    )
                    if (request.allowFailover != true) {
                        delay(200)
                        _isGenerating.value = false
                    }
                }
            }
        }
    }

    /** Writes the result to the Mac in order, split like a prompt (it can be as long as a reply). */
    private suspend fun sendRelayResult(result: BleProtocol.RelayResult) {
        val g = gatt ?: return
        val rx = rxChar ?: return
        val bytes = json.encodeToString(result).toByteArray(StandardCharsets.UTF_8)
        val maxPayload = maxOf(14, minOf(480, currentMtu - 9))
        val totalChunks = (bytes.size + maxPayload - 1) / maxPayload
        writeMutex.withLock {
            var offset = 0
            var seq = 0
            while (offset < bytes.size) {
                val length = minOf(maxPayload, bytes.size - offset)
                val chunk = bytes.copyOfRange(offset, offset + length)
                val packet = BleProtocol.Packet(BleProtocol.TYPE_RELAY_RESULT, seq, totalChunks, chunk)
                if (!writeCharacteristicBytes(g, rx, BleProtocol.pack(packet))) {
                    _serverError.tryEmit("Bluetooth write failed while saving.")
                    return
                }
                offset += length
                seq++
                if (offset < bytes.size) delay(8.milliseconds)
            }
        }
    }

    // ===================================================================================
    // Account / chat request API (suspend, request-then-await-response with timeout)
    // ===================================================================================

    override suspend fun login(username: String, password: String): BleProtocol.AuthResponse? =
        authTransaction("login", username, password)

    override suspend fun register(username: String, password: String): BleProtocol.AuthResponse? =
        authTransaction("register", username, password)

    private suspend fun authTransaction(action: String, username: String, password: String): BleProtocol.AuthResponse? =
        rpcMutex.withLock {
            val repo = SettingsRepository(context)
            withTimeoutOrNull(10_000.milliseconds) {
                _authResult
                    .onSubscription {
                        sendObject(
                            BleProtocol.TYPE_AUTH_REQUEST,
                            BleProtocol.AuthRequest(
                                action = action,
                                username = username,
                                password = password,
                                deviceId = repo.getOrCreateDeviceId(),
                                deviceName = repo.getDeviceName(),
                            ),
                        )
                    }
                    .first()
            }
        }

    override suspend fun logout(token: String?) {
        rpcMutex.withLock {
            withTimeoutOrNull(4_000.milliseconds) {
                _logoutResult
                    .onSubscription {
                        sendObject(BleProtocol.TYPE_LOGOUT_REQUEST, BleProtocol.TokenPayload(token))
                    }
                    .first()
            }
        }
    }

    override suspend fun requestDevices(token: String): List<BleProtocol.AccountDevice>? =
        rpcMutex.withLock {
            val repo = SettingsRepository(context)
            val myId = repo.getOrCreateDeviceId()
            val reqPayload = BleProtocol.TokenPayload(
                token = token,
                deviceId = myId,
                deviceName = repo.getDeviceName(),
                capabilities = DeviceTools.localCapabilities(context),
                permissions = DeviceTools.summarizePermissions(context),
                appVersion = runCatching { context.packageManager.getPackageInfo(context.packageName, 0).versionName }.getOrNull(),
            )
            withTimeoutOrNull(8_000.milliseconds) {
                _devicesResult
                    .onSubscription {
                        sendObject(BleProtocol.TYPE_REQUEST_DEVICES, reqPayload)
                    }
                    .first()
            }?.devices?.map { dev ->
                val resolvedAlias = dev.alias.ifBlank { dev.name.ifBlank { dev.systemName } }
                val base = if (dev.alias != resolvedAlias) dev.copy(alias = resolvedAlias) else dev
                if (base.id == myId) base.copy(isCurrent = true) else base
            }
        }

    override suspend fun signOutDevice(token: String, deviceId: String): Boolean =
        rpcMutex.withLock {
            withTimeoutOrNull(8_000.milliseconds) {
                _signOutDeviceResult
                    .onSubscription {
                        sendObject(BleProtocol.TYPE_SIGNOUT_DEVICE, BleProtocol.SignOutDeviceRequest(token, deviceId))
                    }
                    .first()
            }?.ok == true
        }

    override suspend fun renameDevice(token: String, deviceId: String, alias: String): String? =
        rpcMutex.withLock {
            val resp = withTimeoutOrNull(8_000.milliseconds) {
                _renameDeviceResult
                    .onSubscription {
                        sendObject(BleProtocol.TYPE_RENAME_DEVICE, BleProtocol.RenameDeviceRequest(token, deviceId, alias))
                    }
                    .first()
            }
            if (resp?.ok == true) resp.alias ?: alias else null
        }

    override fun resetReasoning() {
        reasoningUtf8.reset()
        _reasoning.value = ""
    }

    override suspend fun requestChatList(token: String): List<BleProtocol.ChatSummary>? =
        rpcMutex.withLock {
            withTimeoutOrNull(10_000.milliseconds) {
                _chatListResult
                    .onSubscription {
                        sendObject(BleProtocol.TYPE_REQUEST_CHAT_LIST, BleProtocol.TokenPayload(token))
                    }
                    .first()
            }
        }

    override suspend fun requestMessages(token: String, chatId: String): BleProtocol.StoredChat? =
        rpcMutex.withLock {
            withTimeoutOrNull(10_000.milliseconds) {
                _loadedChat
                    .onSubscription {
                        sendObject(BleProtocol.TYPE_REQUEST_MESSAGES, BleProtocol.MessagesRequest(token, chatId))
                    }
                    .first()
            }
        }

    override suspend fun createChat(token: String, title: String?): BleProtocol.ChatSummary? =
        rpcMutex.withLock {
            withTimeoutOrNull(8_000.milliseconds) {
                _createChatResult
                    .onSubscription {
                        sendObject(BleProtocol.TYPE_CREATE_CHAT, BleProtocol.CreateChatRequest(token, title))
                    }
                    .first()
            }?.chat
        }

    override suspend fun deleteChat(token: String, chatId: String): Boolean =
        rpcMutex.withLock {
            withTimeoutOrNull(8_000.milliseconds) {
                _deleteChatResult
                    .onSubscription {
                        sendObject(BleProtocol.TYPE_DELETE_CHAT, BleProtocol.DeleteChatRequest(token, chatId))
                    }
                    .first()
            }?.ok == true
        }

    // ===================================================================================
    // Banners / models / ping
    // ===================================================================================

    /** Shows a banner for a few seconds; in-app only, never a system toast. */
    override fun showBanner(text: String, seconds: Long) {
        val normalized = normalizeRoutingBanner(text)
        _banner.value = normalized
        scope.launch {
            delay(seconds * 1000)
            if (_banner.value == normalized) _banner.value = null
        }
    }

    private fun normalizeRoutingBanner(raw: String): String {
        val lower = raw.lowercase()
        val isPhoneRelayNotice = (lower.contains("mac") && lower.contains("internet")) ||
            lower.contains("phone's internet") ||
            lower.contains("phones internet") ||
            lower.contains("phone's connection") ||
            lower.contains("phones connection") ||
            (lower.contains("using your phone") && (lower.contains("internet") || lower.contains("connection")))
        return if (isPhoneRelayNotice) "Using your phone's internet connection" else raw
    }

    override fun dismissBanner() { _banner.value = null }

    /** This app's installed versionCode, for the bridge's update check. */
    private fun installedVersionCode(): Int = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).longVersionCode.toInt()
    }.getOrDefault(0)

    override fun requestUsage(token: String?) {
        scope.launch { sendObject(BleProtocol.TYPE_REQUEST_USAGE, BleProtocol.TokenPayload(token)) }
    }

    override fun fetchAvailableModels() {
        scope.launch { sendObject<String?>(BleProtocol.TYPE_REQUEST_MODEL_LIST, null) }
    }

    override fun fetchRemoteModelCatalog(token: String?, deviceId: String?, hasWorker: Boolean) {
        scope.launch {
            sendObject(
                BleProtocol.TYPE_REQUEST_MODEL_CATALOG,
                BleProtocol.ModelCatalogRequest(token = token, deviceId = deviceId, hasWorker = hasWorker),
            )
        }
    }

    private fun acquirePeerWakeLock() {
        releasePeerWakeLock()
        val pm = context.getSystemService(PowerManager::class.java) ?: return
        peerTurnWakeLock = runCatching {
            pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ShallowSeek:BlePeerTurn").apply {
                setReferenceCounted(false)
                acquire(10 * 60 * 1000L)
            }
        }.getOrNull()
    }

    private fun releasePeerWakeLock() {
        runCatching {
            peerTurnWakeLock?.let { if (it.isHeld) it.release() }
        }
        peerTurnWakeLock = null
    }

    fun sendPing() {
        scope.launch { sendObject<String?>(BleProtocol.TYPE_PING, null) }
    }

    override fun disconnect() {
        userInitiatedDisconnect = true
        releasePeerWakeLock()
        reconnectJob?.cancel()
        keepAliveJob?.cancel()
        stopScan()
        try { gatt?.disconnect() } catch (_: Exception) {}
        _remoteModelCatalog.value = emptyList()
        _connectionState.value = ConnectionStatus.DISCONNECTED
    }

    override fun close() {
        disconnect()
        try { gatt?.close() } catch (_: Exception) {}
        gatt = null
        tokenChannel.close()
        scope.cancel()
    }

    /**
     * The link can drop on its own (screen off, radio hiccup, bridge restart). Retry with
     * backoff instead of leaving the user stranded on "Tap circle to connect".
     */
    private fun scheduleReconnect() {
        if (userInitiatedDisconnect) return
        // Keep trying for as long as the app is alive: a backgrounded or screen-off
        // phone drops the link, and giving up left the user stuck on "Tap circle".
        reconnectAttempts += 1
        val attempt = reconnectAttempts
        _connectionState.value = ConnectionStatus.CONNECTING
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            delay((if (attempt <= 4) minOf(1000L * attempt, 4000L) else 15_000L).milliseconds)
            if (userInitiatedDisconnect) return@launch
            val device = lastKnownDevice
            if (device != null) {
                connectToGatt(device)
            } else {
                startScanAndConnect()
            }
        }
    }

    /** A light ping keeps the supervision timer on both ends happy. */
    private fun startKeepAlive() {
        keepAliveJob?.cancel()
        keepAliveJob = scope.launch {
            while (true) {
                delay(25_000)
                if (_connectionState.value != ConnectionStatus.READY) return@launch
                runCatching { sendPing() }
            }
        }
    }
}

/**
 * Incrementally decodes a BLE byte stream as UTF-8, holding back any incomplete trailing
 * multibyte sequence until the rest arrives. This prevents split emoji/CJK characters from
 * becoming replacement characters.
 */
internal class IncrementalUtf8Decoder {
    private var pending = ByteArray(0)

    fun reset() { pending = ByteArray(0) }

    fun add(bytes: ByteArray): String {
        val all = pending + bytes
        var validLen = all.size
        if (all.isNotEmpty()) {
            // Walk back over trailing continuation bytes to the candidate lead byte.
            var idx = all.size - 1
            if ((all[idx].toInt() and 0xC0) == 0x80) {
                while ((idx > 0) && ((all[idx - 1].toInt() and 0xC0) == 0x80)) idx--
            }
            val lead = all[idx].toInt() and 0xFF
            val expected = when {
                (lead and 0xE0) == 0xC0 -> 2
                (lead and 0xF0) == 0xE0 -> 3
                (lead and 0xF8) == 0xF0 -> 4
                else -> 1
            }
            if (expected > 1 && all.size - idx < expected) validLen = idx
        }
        val out = all.copyOfRange(0, validLen)
        pending = all.copyOfRange(validLen, all.size)
        return String(out, StandardCharsets.UTF_8)
    }

    /** Decode whatever is pending (used at stream end; normally empty). */
    fun flush(): String {
        if (pending.isEmpty()) return ""
        val out = String(pending, StandardCharsets.UTF_8)
        pending = ByteArray(0)
        return out
    }
}
