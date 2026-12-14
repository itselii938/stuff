package com.yilai.ai.worker.peer

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothGatt
import android.bluetooth.BluetoothGattCharacteristic
import android.bluetooth.BluetoothGattDescriptor
import android.bluetooth.BluetoothGattServer
import android.bluetooth.BluetoothGattServerCallback
import android.bluetooth.BluetoothGattService
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.bluetooth.le.AdvertiseCallback
import android.bluetooth.le.AdvertiseData
import android.bluetooth.le.AdvertiseSettings
import android.bluetooth.le.BluetoothLeAdvertiser
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import android.os.ParcelUuid
import android.util.Log
import androidx.core.content.ContextCompat
import com.yilai.ai.peer.IPeerStreamCallback
import com.yilai.ai.worker.WorkerSettings
import com.yilai.ai.worker.chat.ChatJobs
import com.yilai.ai.worker.chat.ChatRequest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.nio.charset.StandardCharsets
import java.util.concurrent.ConcurrentHashMap

data class PeerHostUiState(
    val isAdvertising: Boolean = false,
    val connectedBridges: Int = 0,
    val installedModelCount: Int = 0,
    val installedModelNames: List<String> = emptyList(),
    val isBusy: Boolean = false,
    val activeModelId: String? = null,
    val statusMessage: String = "Idle",
)

/**
 * Runs the background BLE Peer GATT Server inside `ShallowFind` (`A8430001-...`).
 *
 * Strictly enforces:
 * 1. Device must be signed into an account (`settings.accountToken != null`) and have at least
 *    one local model installed in `ShallowFind`.
 * 2. Outbound token streams are UTF-8 coalesced (16 ms / MTU-bounded) and strictly paced
 *    through `onNotificationSent` so high-speed local tokens never overflow BLE queues.
 * 3. Active generations abort cleanly if the connected Mac Bridge disconnects mid-turn.
 */
@SuppressLint("MissingPermission")
class PeerGattServerManager(
    private val context: Context,
    private val settings: WorkerSettings,
    private val shallowFindBridge: PeerShallowFindBridge,
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val bluetoothManager = context.getSystemService(BluetoothManager::class.java)
    private val lifecycleMutex = Mutex()

    private val _uiState = MutableStateFlow(PeerHostUiState())
    val uiState: StateFlow<PeerHostUiState> = _uiState.asStateFlow()

    private var gattServer: BluetoothGattServer? = null
    private var advertiser: BluetoothLeAdvertiser? = null
    private var txChar: BluetoothGattCharacteristic? = null

    private val connectedDevices = ConcurrentHashMap<String, BluetoothDevice>()
    private val subscribedDevices = ConcurrentHashMap<String, BluetoothDevice>()
    private val deviceMtus = ConcurrentHashMap<String, Int>()
    private val reassemblers = ConcurrentHashMap<String, PeerBleProtocol.PacketReassembler>()

    private data class OutboundNotification(
        val device: BluetoothDevice,
        val bytes: ByteArray,
    )

    private val notifyChannel = Channel<OutboundNotification>(capacity = 512)
    @Volatile private var notifyAck: CompletableDeferred<Int>? = null
    private var notifyPumpJob: Job? = null

    @Volatile private var activeRequestId: String? = null
    @Volatile private var activeReqTag: Int = 0
    @Volatile private var activeCentralAddress: String? = null

    private val deltaLock = Any()
    private val flushMutex = Mutex()
    private val pendingReasoning = StringBuilder()
    private val pendingAnswer = StringBuilder()
    private var flushJob: Job? = null

    @Volatile private var advertiseCallback: AdvertiseCallback? = null
    @Volatile private var isHostingStarted = false
    @Volatile private var isHighPowerAdv = false
    @Volatile private var highPowerBoostUntilMs = 0L
    private var boostStepDownJob: Job? = null
    @Volatile private var cachedModelsSnapshot: JSONObject? = null
    @Volatile private var cachedModels: List<String> = emptyList()
    @Volatile private var lastBroadcastHasInternet: Boolean? = null
    private val apiRelayJobs = ConcurrentHashMap<String, Job>()
    private val apiRelayChatIds = ConcurrentHashMap<String, String>()

    fun hasInternetConnection(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val net = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(net) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun hasRequiredBlePermissions(): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return true
        val connect = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
            PackageManager.PERMISSION_GRANTED
        val advertise = ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_ADVERTISE) ==
            PackageManager.PERMISSION_GRANTED
        return connect && advertise
    }

    fun startOrRefresh() {
        scope.launch {
            lifecycleMutex.withLock {
                refreshHostingInternal()
            }
        }
    }

    /** Temporarily boosts BLE advertising to max TX power / low latency for active discovery. */
    fun boostHighPowerAdvertising(durationMs: Long = HIGH_POWER_BOOST_MS) {
        scheduleBoostStepDown(durationMs)
        scope.launch {
            lifecycleMutex.withLock {
                if (!isHostingStarted) {
                    refreshHostingInternal()
                } else if (subscribedDevices.isEmpty()) {
                    val adapter = bluetoothManager?.adapter
                    if (adapter != null && adapter.isEnabled && settings.peerHostingEnabled && !isHighPowerAdv) {
                        stopAdvertiseLocked()
                        startAdvertisingLocked(adapter, cachedModels)
                    }
                }
            }
        }
    }

    private fun scheduleBoostStepDown(durationMs: Long) {
        highPowerBoostUntilMs = maxOf(highPowerBoostUntilMs, System.currentTimeMillis() + durationMs)
        boostStepDownJob?.cancel()
        boostStepDownJob = scope.launch {
            delay(durationMs + 250L)
            lifecycleMutex.withLock {
                if (isHostingStarted && subscribedDevices.isEmpty() && isHighPowerAdv &&
                    System.currentTimeMillis() >= highPowerBoostUntilMs
                ) {
                    val adapter = bluetoothManager?.adapter
                    if (adapter != null && adapter.isEnabled && settings.peerHostingEnabled) {
                        stopAdvertiseLocked()
                        startAdvertisingLocked(adapter, cachedModels)
                    }
                }
            }
        }
    }

    fun onModelsChanged() {
        scope.launch {
            val snapshot = shallowFindBridge.fetchModelsSnapshot()
            if (snapshot != null) {
                cachedModelsSnapshot = snapshot
            }
            lifecycleMutex.withLock {
                refreshHostingInternal(cachedSnapshot = snapshot)
            }
            if (snapshot != null && isHostingStarted && subscribedDevices.isNotEmpty()) {
                pushModelsUpdateToSubscribers(snapshot)
            }
        }
    }

    fun stop() {
        scope.launch {
            lifecycleMutex.withLock {
                stopHostingInternal("Peer hosting disabled")
            }
        }
    }

    fun close() {
        boostStepDownJob?.cancel()
        runCatching { stopAdvertiseLocked() }
        notifyPumpJob?.cancel()
        flushJob?.cancel()
        runCatching { gattServer?.close() }
        gattServer = null
        shallowFindBridge.unbind()
        scope.cancel()
    }

    private suspend fun refreshHostingInternal(cachedSnapshot: JSONObject? = null) {
        if (!settings.peerHostingEnabled) {
            Log.d(TAG, "Peer hosting disabled in settings")
            stopHostingInternal("Sharing disabled in Worker settings")
            return
        }
        val token = settings.accountToken
        val user = settings.username
        if (token.isNullOrBlank() || user.isNullOrBlank()) {
            Log.d(TAG, "Peer hosting idle: account not signed in")
            stopHostingInternal("Sign in via ShallowFind to share local models")
            return
        }
        if (!hasRequiredBlePermissions()) {
            Log.w(TAG, "Peer hosting blocked: BLUETOOTH_ADVERTISE / BLUETOOTH_CONNECT missing")
            stopHostingInternal("Bluetooth Advertise/Connect permissions required")
            return
        }
        val adapter = bluetoothManager?.adapter
        if (adapter == null || !adapter.isEnabled) {
            Log.d(TAG, "Peer hosting idle: Bluetooth adapter disabled")
            stopHostingInternal("Bluetooth is turned off")
            return
        }
        val hasShallowFind = shallowFindBridge.isShallowFindInstalled()
        val online = hasInternetConnection()
        val snapshot = if (hasShallowFind) {
            (cachedSnapshot ?: cachedModelsSnapshot ?: shallowFindBridge.fetchModelsSnapshot())?.also {
                cachedModelsSnapshot = it
            }
        } else {
            cachedModelsSnapshot = null
            null
        }
        val models = parseModelNames(snapshot)
        cachedModels = models
        if (models.isEmpty() && !online) {
            Log.d(TAG, "Peer hosting idle: 0 local models and no internet")
            stopHostingInternal(
                if (hasShallowFind) "No local models installed and offline" else "ShallowFind missing and offline"
            )
            return
        }

        if (!isHostingStarted) {
            lastBroadcastHasInternet = online
            openGattAndStartAdvertising(adapter, models)
        } else {
            val netChanged = lastBroadcastHasInternet != online
            lastBroadcastHasInternet = online
            if (netChanged && subscribedDevices.isNotEmpty()) {
                pushModelsUpdateToSubscribers(snapshot ?: JSONObject())
            }
            if (subscribedDevices.isEmpty() &&
                (advertiseCallback == null || (isHighPowerAdv && System.currentTimeMillis() >= highPowerBoostUntilMs))
            ) {
                if (advertiseCallback != null) stopAdvertiseLocked()
                startAdvertisingLocked(adapter, models)
            }
            updateUiState(
                models = models,
                status = when {
                    subscribedDevices.isNotEmpty() -> "Connected to Mac Bridge"
                    models.isEmpty() && online -> "Advertising internet relay over BLE"
                    else -> "Advertising over BLE"
                },
            )
        }
    }

    private fun stopHostingInternal(reason: String) {
        val reqId = activeRequestId
        if (!reqId.isNullOrBlank()) {
            activeRequestId = null
            scope.launch { shallowFindBridge.cancelInference(reqId) }
        }
        apiRelayChatIds.values.forEach { ChatJobs.cancel(it) }
        apiRelayChatIds.clear()
        apiRelayJobs.values.forEach { it.cancel() }
        apiRelayJobs.clear()
        lastBroadcastHasInternet = null
        flushJob?.cancel()
        synchronized(deltaLock) {
            pendingReasoning.setLength(0)
            pendingAnswer.setLength(0)
        }
        stopAdvertiseLocked()
        notifyPumpJob?.cancel()
        notifyPumpJob = null
        runCatching { gattServer?.close() }
        gattServer = null
        txChar = null
        connectedDevices.clear()
        subscribedDevices.clear()
        deviceMtus.clear()
        reassemblers.clear()
        isHostingStarted = false
        _uiState.value = PeerHostUiState(
            isAdvertising = false,
            connectedBridges = 0,
            installedModelCount = 0,
            installedModelNames = emptyList(),
            isBusy = false,
            statusMessage = reason,
        )
    }

    private fun openGattAndStartAdvertising(adapter: BluetoothAdapter, models: List<String>) {
        val mgr = bluetoothManager ?: return
        val server = mgr.openGattServer(context, gattCallback)
        if (server == null) {
            updateUiState(models = models, status = "Failed to open BLE GATT Server")
            return
        }

        val service = BluetoothGattService(
            PeerBleProtocol.PEER_SERVICE_UUID,
            BluetoothGattService.SERVICE_TYPE_PRIMARY,
        )
        val infoCharacteristic = BluetoothGattCharacteristic(
            PeerBleProtocol.PEER_INFO_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ,
            BluetoothGattCharacteristic.PERMISSION_READ,
        )
        val rxCharacteristic = BluetoothGattCharacteristic(
            PeerBleProtocol.PEER_RX_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_WRITE or BluetoothGattCharacteristic.PROPERTY_WRITE_NO_RESPONSE,
            BluetoothGattCharacteristic.PERMISSION_WRITE,
        )
        val txCharacteristic = BluetoothGattCharacteristic(
            PeerBleProtocol.PEER_TX_CHAR_UUID,
            BluetoothGattCharacteristic.PROPERTY_READ or BluetoothGattCharacteristic.PROPERTY_NOTIFY,
            BluetoothGattCharacteristic.PERMISSION_READ,
        )
        val cccd = BluetoothGattDescriptor(
            PeerBleProtocol.CCCD_UUID,
            BluetoothGattDescriptor.PERMISSION_READ or BluetoothGattDescriptor.PERMISSION_WRITE,
        )
        txCharacteristic.addDescriptor(cccd)

        service.addCharacteristic(infoCharacteristic)
        service.addCharacteristic(rxCharacteristic)
        service.addCharacteristic(txCharacteristic)

        gattServer = server
        txChar = txCharacteristic
        server.clearServices()
        server.addService(service)

        startNotifyPump()
        startAdvertisingLocked(adapter, models)
    }

    private fun startAdvertisingLocked(adapter: BluetoothAdapter, models: List<String>) {
        if (advertiseCallback != null) return
        val leAdvertiser = adapter.bluetoothLeAdvertiser
        if (leAdvertiser == null) {
            isHostingStarted = true
            updateUiState(models = models, isAdvertising = false, status = "GATT ready (no BLE Advertiser hardware)")
            return
        }
        advertiser = leAdvertiser
        val highPower = System.currentTimeMillis() < highPowerBoostUntilMs
        isHighPowerAdv = highPower
        val advSettings = AdvertiseSettings.Builder()
            .setAdvertiseMode(
                if (highPower) AdvertiseSettings.ADVERTISE_MODE_LOW_LATENCY
                else AdvertiseSettings.ADVERTISE_MODE_BALANCED,
            )
            .setTxPowerLevel(
                if (highPower) AdvertiseSettings.ADVERTISE_TX_POWER_HIGH
                else AdvertiseSettings.ADVERTISE_TX_POWER_MEDIUM,
            )
            .setConnectable(true)
            .setTimeout(0)
            .build()
        // Keep primary adv payload within 31 bytes: 128-bit UUID only; put device name in scan response.
        val advData = AdvertiseData.Builder()
            .setIncludeDeviceName(false)
            .setIncludeTxPowerLevel(false)
            .addServiceUuid(ParcelUuid(PeerBleProtocol.PEER_SERVICE_UUID))
            .build()
        val scanResponse = AdvertiseData.Builder()
            .setIncludeDeviceName(true)
            .build()

        val cb = object : AdvertiseCallback() {
            override fun onStartSuccess(settingsInEffect: AdvertiseSettings?) {
                isHostingStarted = true
                val statusMsg = if (subscribedDevices.isNotEmpty()) "Connected to Mac Bridge" else "Advertising over BLE"
                updateUiState(models = models, isAdvertising = true, status = statusMsg)
                Log.i(TAG, "Peer BLE advertising started (${models.size} model(s))")
            }

            override fun onStartFailure(errorCode: Int) {
                advertiseCallback = null
                isHostingStarted = true
                updateUiState(models = models, isAdvertising = false, status = "BLE Advertise error ($errorCode)")
                Log.w(TAG, "BLE advertise failed code=$errorCode")
            }
        }
        advertiseCallback = cb
        leAdvertiser.startAdvertising(advSettings, advData, scanResponse, cb)
    }

    private fun stopAdvertiseLocked() {
        val cb = advertiseCallback ?: return
        advertiseCallback = null
        isHighPowerAdv = false
        runCatching { advertiser?.stopAdvertising(cb) }
    }

    private fun startNotifyPump() {
        notifyPumpJob?.cancel()
        notifyPumpJob = scope.launch {
            for (item in notifyChannel) {
                val server = gattServer ?: continue
                val tx = txChar ?: continue
                if (!subscribedDevices.containsKey(item.device.address)) continue

                repeat(3) { attempt ->
                    val ack = CompletableDeferred<Int>()
                    notifyAck = ack
                    val started = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        server.notifyCharacteristicChanged(item.device, tx, false, item.bytes) ==
                            android.bluetooth.BluetoothStatusCodes.SUCCESS
                    } else {
                        @Suppress("DEPRECATION")
                        run {
                            tx.value = item.bytes
                            server.notifyCharacteristicChanged(item.device, tx, false)
                        }
                    }
                    if (started) {
                        val st = withTimeoutOrNull(1_500L) { ack.await() }
                        notifyAck = null
                        if (st == null || st == BluetoothGatt.GATT_SUCCESS) break
                    } else {
                        notifyAck = null
                    }
                    delay(15L * (attempt + 1))
                }
            }
        }
    }

    private val gattCallback = object : BluetoothGattServerCallback() {
        override fun onConnectionStateChange(device: BluetoothDevice, status: Int, newState: Int) {
            val addr = device.address ?: return
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                connectedDevices[addr] = device
                deviceMtus.putIfAbsent(addr, 185)
                if (bluetoothManager?.adapter?.isLeCodedPhySupported == true) {
                    val mask = BluetoothDevice.PHY_LE_1M_MASK or BluetoothDevice.PHY_LE_CODED_MASK
                    runCatching { gattServer?.setPreferredPhy(device, mask, mask, BluetoothDevice.PHY_OPTION_S8) }
                }
                updateConnectionCount()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                connectedDevices.remove(addr)
                subscribedDevices.remove(addr)
                deviceMtus.remove(addr)
                reassemblers.remove(addr)
                if (addr == activeCentralAddress) {
                    val reqId = activeRequestId
                    activeRequestId = null
                    activeCentralAddress = null
                    if (!reqId.isNullOrBlank()) {
                        scope.launch { shallowFindBridge.cancelInference(reqId) }
                    }
                }
                if (subscribedDevices.isEmpty()) {
                    scheduleBoostStepDown(60_000L)
                }
                updateConnectionCount()
            }
        }

        override fun onMtuChanged(device: BluetoothDevice, mtu: Int) {
            device.address?.let { deviceMtus[it] = mtu.coerceIn(23, 517) }
        }

        override fun onDescriptorWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            descriptor: BluetoothGattDescriptor,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            if (descriptor.uuid == PeerBleProtocol.CCCD_UUID) {
                val enabled = value != null && value.contentEquals(BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
                if (enabled) {
                    subscribedDevices[device.address] = device
                } else {
                    subscribedDevices.remove(device.address)
                }
                updateConnectionCount()
            }
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, value)
            }
        }

        override fun onCharacteristicReadRequest(
            device: BluetoothDevice,
            requestId: Int,
            offset: Int,
            characteristic: BluetoothGattCharacteristic,
        ) {
            val bytes = when (characteristic.uuid) {
                PeerBleProtocol.PEER_INFO_CHAR_UUID -> {
                    JSONObject().apply {
                        put("protocol", 1)
                        put("device_id", settings.deviceId)
                        put("device_name", settings.deviceAlias)
                        put("signed_in", !settings.accountToken.isNullOrBlank())
                        put("busy", !activeRequestId.isNullOrBlank())
                        put("has_internet", hasInternetConnection())
                    }.toString().toByteArray(StandardCharsets.UTF_8)
                }
                PeerBleProtocol.PEER_TX_CHAR_UUID -> ByteArray(0)
                else -> ByteArray(0)
            }
            val slice = if (offset >= bytes.size) ByteArray(0) else bytes.copyOfRange(offset, bytes.size)
            gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, offset, slice)
        }

        override fun onCharacteristicWriteRequest(
            device: BluetoothDevice,
            requestId: Int,
            characteristic: BluetoothGattCharacteristic,
            preparedWrite: Boolean,
            responseNeeded: Boolean,
            offset: Int,
            value: ByteArray?,
        ) {
            if (responseNeeded) {
                gattServer?.sendResponse(device, requestId, BluetoothGatt.GATT_SUCCESS, 0, null)
            }
            if (characteristic.uuid != PeerBleProtocol.PEER_RX_CHAR_UUID || value == null || value.isEmpty()) return
            handleIncomingPacket(device, value)
        }

        override fun onNotificationSent(device: BluetoothDevice, status: Int) {
            notifyAck?.complete(status)
        }
    }

    private fun handleIncomingPacket(device: BluetoothDevice, data: ByteArray) {
        val packet = PeerBleProtocol.unpack(data) ?: return
        val addr = device.address ?: return
        when (packet.type) {
            PeerBleProtocol.TYPE_PEER_HELLO -> {
                scope.launch { respondToHello(device) }
            }
            PeerBleProtocol.TYPE_PEER_MODELS_REFRESH -> {
                scope.launch {
                    val snapshot = if (shallowFindBridge.isShallowFindInstalled()) {
                        shallowFindBridge.fetchModelsSnapshot() ?: JSONObject()
                    } else {
                        JSONObject()
                    }
                    sendMultipartJson(device, PeerBleProtocol.TYPE_PEER_MODELS_UPDATE, buildModelsPayload(snapshot))
                }
            }
            PeerBleProtocol.TYPE_PEER_PROMPT_CHUNK,
            PeerBleProtocol.TYPE_PEER_PROMPT_COMPLETE -> {
                val reassembler = reassemblers.getOrPut("$addr:llm") { PeerBleProtocol.PacketReassembler() }
                reassembler.append(packet)?.let { fullBytes ->
                    scope.launch { handlePeerPrompt(device, fullBytes) }
                }
            }
            PeerBleProtocol.TYPE_PEER_API_RELAY_CHUNK,
            PeerBleProtocol.TYPE_PEER_API_RELAY_COMPLETE -> {
                val reassembler = reassemblers.getOrPut("$addr:api") { PeerBleProtocol.PacketReassembler() }
                reassembler.append(packet)?.let { fullBytes ->
                    scope.launch { handlePeerApiRelay(device, fullBytes) }
                }
            }
            PeerBleProtocol.TYPE_PEER_CANCEL -> {
                val obj = runCatching { JSONObject(String(packet.payload, StandardCharsets.UTF_8)) }.getOrNull()
                val reqId = obj?.optString("request_id", "")?.ifBlank { null } ?: activeRequestId.orEmpty()
                if (reqId.isNotEmpty() && reqId == activeRequestId) {
                    activeRequestId = null
                    scope.launch { shallowFindBridge.cancelInference(reqId) }
                }
                if (reqId.isNotEmpty()) {
                    apiRelayChatIds.remove(reqId)?.let { ChatJobs.cancel(it) }
                    apiRelayJobs.remove(reqId)?.cancel()
                }
            }
        }
    }

    private suspend fun respondToHello(device: BluetoothDevice) {
        val token = settings.accountToken
        val user = settings.username
        if (!settings.peerHostingEnabled || token.isNullOrBlank() || user.isNullOrBlank()) {
            val denied = JSONObject().apply {
                put("accepted", false)
                put("reason", "This device is signed out or has peer hosting disabled.")
                put("device_id", settings.deviceId)
                put("device_name", settings.deviceAlias)
            }
            sendMultipartJson(device, PeerBleProtocol.TYPE_PEER_HELLO_ACK, denied)
            return
        }
        val snapshot = if (shallowFindBridge.isShallowFindInstalled()) {
            shallowFindBridge.fetchModelsSnapshot()
        } else {
            null
        }
        val online = hasInternetConnection()
        lastBroadcastHasInternet = online
        val ack = JSONObject().apply {
            put("accepted", true)
            put("device_id", settings.deviceId)
            put("device_name", settings.deviceAlias)
            put("token", token)
            put("busy", snapshot?.optBoolean("busy", false) == true)
            put("has_internet", online)
            put("active_model_id", snapshot?.opt("active_model_id") ?: JSONObject.NULL)
            put("models", snapshot?.optJSONArray("models") ?: JSONArray())
        }
        sendMultipartJson(device, PeerBleProtocol.TYPE_PEER_HELLO_ACK, ack)
    }

    private suspend fun pushModelsUpdateToSubscribers(snapshot: JSONObject) {
        val payload = buildModelsPayload(snapshot)
        for (dev in subscribedDevices.values) {
            sendMultipartJson(dev, PeerBleProtocol.TYPE_PEER_MODELS_UPDATE, payload)
        }
    }

    private fun buildModelsPayload(snapshot: JSONObject): JSONObject = JSONObject().apply {
        put("device_id", settings.deviceId)
        put("device_name", settings.deviceAlias)
        put("busy", snapshot.optBoolean("busy", !activeRequestId.isNullOrBlank()))
        put("has_internet", hasInternetConnection())
        put("active_model_id", snapshot.opt("active_model_id") ?: JSONObject.NULL)
        put("models", snapshot.optJSONArray("models") ?: JSONArray())
    }

    private suspend fun handlePeerApiRelay(device: BluetoothDevice, fullBytes: ByteArray) {
        val raw = String(fullBytes, StandardCharsets.UTF_8)
        val reqObj = runCatching { JSONObject(raw) }.getOrNull() ?: return
        val reqId = reqObj.optString("request_id", "").trim()
        val reqTag = reqObj.optInt("req_tag", 1).coerceIn(1, 65535)
        if (reqId.isEmpty()) return

        if (!settings.peerHostingEnabled || settings.accountToken.isNullOrBlank()) {
            sendError(device, reqId, reqTag, "unauthorized", "Peer device is signed out or sharing is disabled.")
            return
        }
        if (!hasInternetConnection()) {
            sendError(device, reqId, reqTag, "offline", "Peer device '${settings.deviceAlias}' has no internet connection.")
            return
        }
        val chatReq = ChatRequest.parse(raw)
        if (chatReq == null) {
            sendError(device, reqId, reqTag, "bad_request", "Unreadable API relay request.")
            return
        }
        val effectiveKey = reqObj.optString("api_key", "").trim()
            .ifEmpty { settings.apiKey.orEmpty().trim() }
        if (effectiveKey.isEmpty()) {
            sendError(device, reqId, reqTag, "no_key", "No DeepSeek API key is available on '${settings.deviceAlias}'.")
            return
        }
        val job = ChatJobs.start(chatReq, effectiveKey)
        if (job == null) {
            sendError(device, reqId, reqTag, "busy", "'${settings.deviceAlias}' is busy with other requests.")
            return
        }
        apiRelayChatIds[reqId] = job.id
        val pollJob = scope.launch {
            var textCursor = 0
            var reasoningCursor = 0
            val startedAt = System.currentTimeMillis()
            try {
                while (isActive) {
                    val snap = job.snapshot(textCursor, reasoningCursor)
                    if (snap.reasoning.isNotEmpty()) {
                        enqueueUtf8TextPackets(device, PeerBleProtocol.TYPE_PEER_STREAM_REASONING, reqTag, snap.reasoning)
                    }
                    if (snap.text.isNotEmpty()) {
                        enqueueUtf8TextPackets(device, PeerBleProtocol.TYPE_PEER_STREAM_ANSWER, reqTag, snap.text)
                    }
                    textCursor = snap.textLength
                    reasoningCursor = snap.reasoningLength
                    if (snap.done) {
                        val fail = snap.error
                        if (fail != null) {
                            val code = snap.httpStatus?.let { "http_$it" } ?: "upstream_error"
                            sendError(device, reqId, reqTag, code, fail, httpStatus = snap.httpStatus)
                        } else {
                            val doneObj = JSONObject().apply {
                                put("request_id", reqId)
                                put("req_tag", reqTag)
                                put("finish_reason", snap.finishReason ?: "stop")
                                put("used_backend", "peer_internet")
                                put("eval_tokens", snap.billableTokens)
                                put("elapsed_ms", (System.currentTimeMillis() - startedAt).coerceAtLeast(0L))
                            }
                            sendMultipartJson(device, PeerBleProtocol.TYPE_PEER_STREAM_DONE, doneObj)
                        }
                        break
                    }
                    delay(50L)
                }
            } finally {
                apiRelayChatIds.remove(reqId)
                apiRelayJobs.remove(reqId)
            }
        }
        apiRelayJobs[reqId] = pollJob
    }

    private suspend fun handlePeerPrompt(device: BluetoothDevice, fullBytes: ByteArray) {
        val reqObj = runCatching { JSONObject(String(fullBytes, StandardCharsets.UTF_8)) }.getOrNull() ?: return
        val reqId = reqObj.optString("request_id", "").trim()
        val reqTag = reqObj.optInt("req_tag", 1).coerceIn(1, 65535)
        val modelId = reqObj.optString("model_id", "").trim()
        if (reqId.isEmpty() || modelId.isEmpty()) return

        if (!settings.peerHostingEnabled || settings.accountToken.isNullOrBlank()) {
            sendError(device, reqId, reqTag, "unauthorized", "Peer device is signed out or sharing is disabled.")
            return
        }
        if (!activeRequestId.isNullOrBlank()) {
            sendError(device, reqId, reqTag, "busy", "${settings.deviceAlias} is busy generating another response.")
            return
        }

        activeRequestId = reqId
        activeReqTag = reqTag
        activeCentralAddress = device.address
        broadcastBusyState(busy = true, modelId = modelId)
        updateUiState(isBusy = true, activeModelId = modelId, status = "Running $modelId for bridge...")

        val callback = object : IPeerStreamCallback.Stub() {
            override fun onReasoning(requestId: String?, delta: String?) {
                if (requestId != activeRequestId || delta.isNullOrEmpty()) return
                synchronized(deltaLock) { pendingReasoning.append(delta) }
                scheduleDeltaFlush(device, reqTag)
            }

            override fun onAnswer(requestId: String?, delta: String?) {
                if (requestId != activeRequestId || delta.isNullOrEmpty()) return
                synchronized(deltaLock) { pendingAnswer.append(delta) }
                scheduleDeltaFlush(device, reqTag)
            }

            override fun onDone(
                requestId: String?,
                finishReason: String?,
                usedBackend: String?,
                evalTokens: Int,
                elapsedMs: Long,
            ) {
                if (requestId != activeRequestId) return
                scope.launch {
                    val inflightFlush = flushJob
                    flushJob = null
                    inflightFlush?.join()
                    flushPendingDeltas(device, reqTag)
                    val doneObj = JSONObject().apply {
                        put("request_id", requestId)
                        put("req_tag", reqTag)
                        put("finish_reason", finishReason ?: "stop")
                        put("used_backend", usedBackend ?: "")
                        put("eval_tokens", evalTokens)
                        put("elapsed_ms", elapsedMs)
                    }
                    sendMultipartJson(device, PeerBleProtocol.TYPE_PEER_STREAM_DONE, doneObj)
                    finishActiveTurn(modelId = null)
                }
            }

            override fun onError(requestId: String?, code: String?, message: String?) {
                if (requestId != activeRequestId) return
                scope.launch {
                    val inflightFlush = flushJob
                    flushJob = null
                    inflightFlush?.join()
                    flushPendingDeltas(device, reqTag)
                    sendError(device, requestId ?: reqId, reqTag, code ?: "error", message ?: "Peer inference error")
                    finishActiveTurn(modelId = null)
                }
            }
        }

        val started = shallowFindBridge.startInference(reqObj.toString(), callback)
        if (!started) {
            sendError(device, reqId, reqTag, "unavailable", "ShallowFind inference service could not start.")
            finishActiveTurn(modelId = null)
        }
    }

    private fun scheduleDeltaFlush(device: BluetoothDevice, reqTag: Int) {
        if (flushJob?.isActive == true) return
        flushJob = scope.launch {
            delay(STREAM_COALESCE_MS)
            flushPendingDeltas(device, reqTag)
        }
    }

    private suspend fun flushPendingDeltas(device: BluetoothDevice, reqTag: Int) {
        flushMutex.withLock {
            val maxPayload = maxChunkPayloadFor(device)
            while (true) {
                val reasonText: String
                val answerText: String
                synchronized(deltaLock) {
                    reasonText = takeUtf8Bounded(pendingReasoning, maxPayload)
                    answerText = takeUtf8Bounded(pendingAnswer, maxPayload)
                }
                if (reasonText.isEmpty() && answerText.isEmpty()) break
                if (reasonText.isNotEmpty()) {
                    enqueuePacket(
                        device,
                        PeerBleProtocol.Packet(
                            PeerBleProtocol.TYPE_PEER_STREAM_REASONING,
                            0,
                            reqTag,
                            reasonText.toByteArray(StandardCharsets.UTF_8),
                        ),
                    )
                }
                if (answerText.isNotEmpty()) {
                    enqueuePacket(
                        device,
                        PeerBleProtocol.Packet(
                            PeerBleProtocol.TYPE_PEER_STREAM_ANSWER,
                            0,
                            reqTag,
                            answerText.toByteArray(StandardCharsets.UTF_8),
                        ),
                    )
                }
            }
        }
    }

    private fun finishActiveTurn(modelId: String?) {
        activeRequestId = null
        activeReqTag = 0
        activeCentralAddress = null
        broadcastBusyState(busy = false, modelId = modelId)
        updateUiState(
            isBusy = false,
            activeModelId = modelId,
            status = if (subscribedDevices.isNotEmpty()) "Connected to Mac Bridge" else "Advertising over BLE",
        )
    }

    private fun broadcastBusyState(busy: Boolean, modelId: String?) {
        val json = JSONObject().apply {
            put("busy", busy)
            put("active_model_id", modelId ?: JSONObject.NULL)
        }
        scope.launch {
            for (dev in subscribedDevices.values) {
                sendMultipartJson(dev, PeerBleProtocol.TYPE_PEER_BUSY_STATE, json)
            }
        }
    }

    private suspend fun enqueueUtf8TextPackets(
        device: BluetoothDevice,
        type: Byte,
        reqTag: Int,
        rawText: String,
    ) {
        if (rawText.isEmpty()) return
        val maxPayload = maxChunkPayloadFor(device)
        val sb = StringBuilder(rawText)
        while (sb.isNotEmpty()) {
            val slice = takeUtf8Bounded(sb, maxPayload)
            if (slice.isEmpty()) break
            enqueuePacket(
                device,
                PeerBleProtocol.Packet(
                    type,
                    0,
                    reqTag,
                    slice.toByteArray(StandardCharsets.UTF_8),
                ),
            )
        }
    }

    private suspend fun sendError(
        device: BluetoothDevice,
        reqId: String,
        reqTag: Int,
        code: String,
        message: String,
        httpStatus: Int? = null,
    ) {
        val obj = JSONObject().apply {
            put("request_id", reqId)
            put("req_tag", reqTag)
            put("code", code)
            put("message", message)
            httpStatus?.let { put("http_status", it) }
        }
        sendMultipartJson(device, PeerBleProtocol.TYPE_PEER_STREAM_ERROR, obj)
    }

    private suspend fun sendMultipartJson(device: BluetoothDevice, type: Byte, json: JSONObject) {
        val bytes = json.toString().toByteArray(StandardCharsets.UTF_8)
        val maxPayload = maxChunkPayloadFor(device)
        val total = ((bytes.size + maxPayload - 1) / maxPayload).coerceAtLeast(1)
        var offset = 0
        var seq = 0
        while (offset < bytes.size || seq == 0) {
            val end = minOf(bytes.size, offset + maxPayload)
            val slice = if (bytes.isEmpty()) ByteArray(0) else bytes.copyOfRange(offset, end)
            enqueuePacket(device, PeerBleProtocol.Packet(type, seq, total, slice))
            offset = end
            seq++
            if (offset >= bytes.size) break
        }
    }

    private suspend fun enqueuePacket(device: BluetoothDevice, packet: PeerBleProtocol.Packet) {
        notifyChannel.send(OutboundNotification(device, PeerBleProtocol.pack(packet)))
    }

    private fun maxChunkPayloadFor(device: BluetoothDevice): Int {
        val mtu = deviceMtus[device.address] ?: 185
        return maxOf(12, minOf(200, mtu - 9))
    }

    private fun takeUtf8Bounded(sb: StringBuilder, maxBytes: Int): String {
        if (sb.isEmpty()) return ""
        var charCount = 0
        var bytesCount = 0
        while (charCount < sb.length) {
            val ch = sb[charCount]
            val utfBytes = when {
                ch.code < 0x80 -> 1
                ch.code < 0x800 -> 2
                Character.isHighSurrogate(ch) && charCount + 1 < sb.length -> 4
                else -> 3
            }
            if (charCount > 0 && bytesCount + utfBytes > maxBytes) break
            bytesCount += utfBytes
            charCount += if (utfBytes == 4) 2 else 1
        }
        val slice = sb.substring(0, charCount)
        sb.delete(0, charCount)
        return slice
    }

    private fun parseModelNames(snapshot: JSONObject?): List<String> {
        val arr = snapshot?.optJSONArray("models") ?: return emptyList()
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val name = arr.optJSONObject(i)?.optString("display_name", "")?.trim().orEmpty()
            if (name.isNotEmpty()) list.add(name)
        }
        return list
    }

    private fun updateConnectionCount() {
        val count = subscribedDevices.size
        // Save BLE radio power while already connected to the Mac Bridge; resume as soon as idle.
        if (count > 0 && advertiseCallback != null) {
            stopAdvertiseLocked()
        } else if (count == 0 && isHostingStarted && advertiseCallback == null) {
            val adapter = bluetoothManager?.adapter
            if (adapter != null && adapter.isEnabled && settings.peerHostingEnabled) {
                startAdvertisingLocked(adapter, cachedModels)
            }
        }
        val cur = _uiState.value
        _uiState.value = cur.copy(
            connectedBridges = count,
            isAdvertising = advertiseCallback != null,
            statusMessage = when {
                cur.isBusy -> cur.statusMessage
                count > 0 -> "Connected to Mac Bridge"
                advertiseCallback != null -> "Advertising over BLE"
                else -> cur.statusMessage
            },
        )
    }

    private fun updateUiState(
        models: List<String>? = null,
        isAdvertising: Boolean? = null,
        isBusy: Boolean? = null,
        activeModelId: String? = null,
        status: String? = null,
    ) {
        val cur = _uiState.value
        val modelList = models ?: cur.installedModelNames
        _uiState.value = cur.copy(
            isAdvertising = isAdvertising ?: cur.isAdvertising,
            installedModelCount = modelList.size,
            installedModelNames = modelList,
            isBusy = isBusy ?: cur.isBusy,
            activeModelId = activeModelId,
            statusMessage = status ?: cur.statusMessage,
        )
    }

    companion object {
        private const val TAG = "PeerGattServerManager"
        private const val STREAM_COALESCE_MS = 16L
        private const val HIGH_POWER_BOOST_MS = 90_000L
    }
}
