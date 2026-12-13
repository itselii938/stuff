package com.yilai.ai.bluetooth

import android.content.Context
import android.util.Log
import com.yilai.ai.bluetooth.BleProtocol.AccountDevice
import com.yilai.ai.bluetooth.BleProtocol.AuthResponse
import com.yilai.ai.bluetooth.BleProtocol.ChatMessagePayload
import com.yilai.ai.bluetooth.BleProtocol.ChatSummary
import com.yilai.ai.bluetooth.BleProtocol.StoredChat
import com.yilai.ai.bluetooth.BleProtocol.UsageLimits
import com.yilai.ai.data.DeviceTools
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Talks to the `/ai` service over HTTPS — the Mac reachable over the network instead of Bluetooth.
 *
 * Exposes the exact same reactive flows and methods as [LMStudioBleClient] via [AiTransport].
 */
class HttpAiClient(
    baseUrl: String = DEFAULT_BASE_URL,
    @Volatile private var deviceId: String? = null,
    @Volatile private var deviceName: String? = null,
    private val context: Context? = null,
) : AiTransport {

    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    private val _connectionState = MutableStateFlow(LMStudioBleClient.ConnectionStatus.DISCONNECTED)
    override val connectionState = _connectionState.asStateFlow()

    private val _isGenerating = MutableStateFlow(false)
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

    private val _availableModels = MutableStateFlow(listOf(DEFAULT_MODEL))
    override val availableModels = _availableModels.asStateFlow()

    private val _connectedDeviceName = MutableStateFlow<String?>(null)
    override val connectedDeviceName = _connectedDeviceName.asStateFlow()

    private val _chatSummaries = MutableStateFlow<List<ChatSummary>>(emptyList())
    override val chatSummaries = _chatSummaries.asStateFlow()

    private val _streamedTokens = MutableSharedFlow<String>(replay = 0, extraBufferCapacity = 256)
    override val streamedTokens = _streamedTokens.asSharedFlow()

    private val _reasoning = MutableStateFlow("")
    override val reasoning = _reasoning.asStateFlow()

    private val _banner = MutableStateFlow<String?>(null)
    override val banner = _banner.asStateFlow()

    private val _usage = MutableStateFlow<UsageLimits?>(null)
    override val usage = _usage.asStateFlow()

    override val upstreamOnline: StateFlow<Boolean?> = MutableStateFlow<Boolean?>(null).asStateFlow()

    private val _serverError = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val serverError = _serverError.asSharedFlow()

    private val _sessionExpired = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val sessionExpired = _sessionExpired.asSharedFlow()

    private val _turnPersisted = MutableSharedFlow<String>(extraBufferCapacity = 8)
    override val turnPersisted = _turnPersisted.asSharedFlow()

    private val _outputStarted = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    override val outputStarted = _outputStarted.asSharedFlow()

    @Volatile
    private var streamCall: HttpURLConnection? = null
    private var base: String = baseUrl.trim().trimEnd('/').ifEmpty { DEFAULT_BASE_URL }

    fun setDeviceIdentity(id: String, name: String) {
        deviceId = id
        deviceName = name
    }

    override fun resetReasoning() {
        _reasoning.value = ""
    }

    fun updateBaseUrl(url: String) {
        base = url.trim().trimEnd('/').ifEmpty { DEFAULT_BASE_URL }
    }

    override fun startScanAndConnect() {
        scope.launch {
            _connectionState.value = LMStudioBleClient.ConnectionStatus.CONNECTING
            val healthy = runCatching {
                val connection = open("/ai/health", "GET")
                try {
                    connection.responseCode in 200..299
                } finally {
                    connection.disconnect()
                }
            }.getOrDefault(false)
            if (healthy) {
                _connectionState.value = LMStudioBleClient.ConnectionStatus.READY
                _connectedDeviceName.value = base.removePrefix("https://").removePrefix("http://")
            } else {
                _connectionState.value = LMStudioBleClient.ConnectionStatus.ERROR
                _connectedDeviceName.value = null
            }
        }
    }

    override fun disconnect() {
        cancelGeneration()
        _connectionState.value = LMStudioBleClient.ConnectionStatus.DISCONNECTED
        _connectedDeviceName.value = null
    }

    override fun close() {
        disconnect()
        scope.cancel()
    }

    override suspend fun login(username: String, password: String): AuthResponse? =
        auth("login", username, password)

    override suspend fun register(username: String, password: String): AuthResponse? =
        auth("register", username, password)

    private suspend fun auth(action: String, username: String, password: String): AuthResponse? =
        withContext(Dispatchers.IO) {
            runCatching {
                val body = buildJsonObject {
                    put("username", username)
                    put("password", password)
                    deviceId?.let { put("device_id", it) }
                    deviceName?.let { put("device_name", it) }
                }.toString()
                val response = post("/ai/auth/$action", body, token = null)
                val root = json.parseToJsonElement(response).jsonObject
                AuthResponse(
                    ok = root["ok"]?.jsonPrimitive?.booleanOrNull ?: false,
                    token = root["token"]?.jsonPrimitive?.contentOrNull,
                    username = root["username"]?.jsonPrimitive?.contentOrNull,
                    error = root["error"]?.jsonPrimitive?.contentOrNull,
                )
            }.getOrNull()
        }

    override suspend fun logout(token: String?) {
        withContext(Dispatchers.IO) {
            runCatching { post("/ai/auth/logout", "{}", token) }
        }
    }

    override suspend fun requestDevices(token: String): List<AccountDevice>? = withContext(Dispatchers.IO) {
        runCatching {
            val raw = get("/ai/devices", token)
            val root = json.parseToJsonElement(raw).jsonObject
            val array = root["devices"] as? JsonArray ?: return@runCatching null
            array.mapNotNull { element ->
                val item = element.jsonObject
                val id = item["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                val caps = (item["capabilities"] as? JsonArray)?.mapNotNull { it.jsonPrimitive.contentOrNull }.orEmpty()
                val permsObj = item["permissions"] as? JsonObject
                val perms = permsObj?.let {
                    BleProtocol.DevicePermissionsPayload(
                        granted = (it["granted"] as? JsonArray)?.mapNotNull { p -> p.jsonPrimitive.contentOrNull }.orEmpty(),
                        missing = (it["missing"] as? JsonArray)?.mapNotNull { p -> p.jsonPrimitive.contentOrNull }.orEmpty(),
                    )
                }
                AccountDevice(
                    id = id,
                    name = item["name"]?.jsonPrimitive?.contentOrNull ?: "",
                    alias = item["alias"]?.jsonPrimitive?.contentOrNull ?: "",
                    systemName = item["systemName"]?.jsonPrimitive?.contentOrNull ?: "",
                    platform = item["platform"]?.jsonPrimitive?.contentOrNull ?: "android",
                    online = item["online"]?.jsonPrimitive?.booleanOrNull ?: false,
                    lastSeen = item.double("lastSeen"),
                    isCurrent = item["isCurrent"]?.jsonPrimitive?.booleanOrNull
                        ?: (deviceId != null && id == deviceId),
                    capabilities = caps,
                    permissions = perms,
                    appVersion = item["appVersion"]?.jsonPrimitive?.contentOrNull,
                )
            }
        }.getOrNull()
    }

    override suspend fun renameDevice(token: String, deviceId: String, alias: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("device_id", deviceId)
                put("alias", alias)
            }.toString()
            val raw = post("/ai/devices/rename", body, token)
            val root = json.parseToJsonElement(raw).jsonObject
            if (root["ok"]?.jsonPrimitive?.booleanOrNull == true) {
                (root["device"] as? JsonObject)?.get("alias")?.jsonPrimitive?.contentOrNull ?: alias
            } else null
        }.getOrNull()
    }

    override suspend fun signOutDevice(token: String, deviceId: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                put("device_id", deviceId)
                put("deviceId", deviceId)
            }.toString()
            val raw = post("/ai/devices/signout", body, token)
            val root = json.parseToJsonElement(raw).jsonObject
            root["ok"]?.jsonPrimitive?.booleanOrNull ?: false
        }.getOrDefault(false)
    }

    override suspend fun requestChatList(token: String): List<ChatSummary>? = withContext(Dispatchers.IO) {
        runCatching {
            val root = json.parseToJsonElement(get("/ai/chats", token))
            // The worker answers {"chats": [...]}; older builds answered a bare array.
            val array = (root as? JsonArray)
                ?: (root as? JsonObject)?.get("chats") as? JsonArray
                ?: return@runCatching null
            val chats = array.mapNotNull { element ->
                val item = element.jsonObject
                val id = item["id"]?.jsonPrimitive?.contentOrNull ?: return@mapNotNull null
                ChatSummary(
                    id = id,
                    title = item["title"]?.jsonPrimitive?.contentOrNull ?: "Chat",
                    createdAt = item.double("createdAt"),
                    updatedAt = item.double("updatedAt"),
                    messageCount = item["messageCount"]?.jsonPrimitive?.intOrNull ?: 0,
                )
            }
            _chatSummaries.value = chats
            chats
        }.getOrNull()
    }

    override suspend fun createChat(token: String, title: String?): ChatSummary? = withContext(Dispatchers.IO) {
        runCatching {
            val body = buildJsonObject {
                if (title == null) put("title", JsonNull) else put("title", title)
            }.toString()
            val root = json.parseToJsonElement(post("/ai/chats", body, token)).jsonObject
            val chat = root["chat"]?.jsonObject ?: return@runCatching null
            ChatSummary(
                id = chat["id"]?.jsonPrimitive?.contentOrNull ?: return@runCatching null,
                title = chat["title"]?.jsonPrimitive?.contentOrNull ?: "New Chat",
                createdAt = chat.double("createdAt"),
                updatedAt = chat.double("updatedAt"),
                messageCount = 0,
            )
        }.getOrNull()
    }

    override suspend fun requestMessages(token: String, chatId: String): StoredChat? = withContext(Dispatchers.IO) {
        runCatching {
            val parsed = json.parseToJsonElement(get("/ai/chats/$chatId", token))
            // The worker answers {"chat": {...}}; fall back to the flat shape as well.
            val root = ((parsed as? JsonObject)?.get("chat") as? JsonObject)
                ?: (parsed as? JsonObject)
                ?: return@runCatching null
            val messages = (root["messages"] as? JsonArray)?.mapNotNull { element ->
                val item = element.jsonObject
                BleProtocol.StoredMessage(
                    id = item["id"]?.jsonPrimitive?.contentOrNull ?: "",
                    role = item["role"]?.jsonPrimitive?.contentOrNull ?: "user",
                    content = item["content"]?.jsonPrimitive?.contentOrNull ?: "",
                    timestamp = item.double("timestamp"),
                )
            } ?: emptyList()
            StoredChat(
                id = root["id"]?.jsonPrimitive?.contentOrNull ?: chatId,
                title = root["title"]?.jsonPrimitive?.contentOrNull ?: "Chat",
                createdAt = root.double("createdAt"),
                updatedAt = root.double("updatedAt"),
                messages = messages,
            )
        }.getOrNull()
    }

    override suspend fun deleteChat(token: String, chatId: String): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            request("DELETE", "/ai/chats/$chatId", null, token) != null
        }.getOrDefault(false)
    }

    override fun requestUsage(token: String?) {
        if (token == null) return
        scope.launch {
            runCatching {
                val root = json.parseToJsonElement(get("/ai/usage", token)).jsonObject
                val fiveHourTokens = root["fiveHourTokens"]?.jsonPrimitive?.intOrNull ?: 0
                val fiveHourLimit = root["fiveHourLimit"]?.jsonPrimitive?.intOrNull ?: 0
                val weekTokens = root["weekTokens"]?.jsonPrimitive?.intOrNull ?: 0
                val weekLimit = root["weekLimit"]?.jsonPrimitive?.intOrNull ?: 0
                val fiveHourResetIn = root.double("fiveHourResetIn")
                val weekResetIn = root.double("weekResetIn")
                _usage.value = UsageLimits(
                    fiveHourTokens = fiveHourTokens,
                    fiveHourLimit = fiveHourLimit,
                    weekTokens = weekTokens,
                    weekLimit = weekLimit,
                    fiveHourResetIn = fiveHourResetIn,
                    weekResetIn = weekResetIn,
                )
                context?.let {
                    com.yilai.stuff.core.StuffHubPrefs.updateAiQuotaSnapshot(
                        context = it,
                        fiveHourTokens = fiveHourTokens,
                        fiveHourLimit = fiveHourLimit,
                        fiveHourResetIn = fiveHourResetIn,
                        weekTokens = weekTokens,
                        weekLimit = weekLimit,
                        weekResetIn = weekResetIn
                    )
                }
            }
        }
    }

    override fun fetchAvailableModels() {
        scope.launch {
            runCatching {
                val root = json.parseToJsonElement(get("/ai/models", token = null)).jsonObject
                val models = (root["models"] as? JsonArray)
                    ?.mapNotNull { it.jsonPrimitive.contentOrNull }
                if (!models.isNullOrEmpty()) _availableModels.value = models
            }
        }
    }

    override fun sendPrompt(
        prompt: String,
        systemPrompt: String?,
        model: String?,
        provider: String?,
        messages: List<ChatMessagePayload>?,
        temperature: Double?,
        maxTokens: Int?,
        token: String?,
        chatId: String?,
        memoryEnabled: Boolean?,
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
        val isTemp = tempChat == true
        val effectiveChatId = if (isTemp) (chatId ?: "__temp__") else chatId
        if (token == null || effectiveChatId == null) return false
        _isGenerating.value = true

        val toolList = DeviceTools.CLIENT_CAPABILITY_TAGS
        val ctx = this.context
        val caps = ctx?.let { DeviceTools.localCapabilities(it) } ?: toolList
        val perms = ctx?.let { DeviceTools.summarizePermissions(it) }
        val appVer = ctx?.let {
            runCatching { it.packageManager.getPackageInfo(it.packageName, 0).versionName }.getOrNull()
        }
        val body = buildJsonObject {
            put("prompt", prompt)
            put("messages", JsonArray((messages ?: emptyList()).map { msg ->
                buildJsonObject {
                    put("role", msg.role)
                    put("content", msg.content)
                }
            }))
            put("chat_id", effectiveChatId)
            put("thinking", thinkingLevel ?: "low")
            put("tools", JsonArray(toolList.map { JsonPrimitive(it) }))
            put("capabilities", JsonArray(caps.map { JsonPrimitive(it) }))
            perms?.let { p ->
                put("permissions", buildJsonObject {
                    put("granted", JsonArray(p.granted.map { JsonPrimitive(it) }))
                    put("missing", JsonArray(p.missing.map { JsonPrimitive(it) }))
                })
            }
            appVer?.let { put("app_version", it) }
            systemPrompt?.let { put("system_prompt", it) }
            model?.let { put("model", it) }
            provider?.let { put("provider", it) }
            val effectiveMemory = if (isTemp) false else memoryEnabled
            effectiveMemory?.let { put("memory", it) }
            tempChat?.let { put("temp_chat", it) }
            textingMode?.let { put("texting_mode", it) }
            deviceId?.let { put("device_id", it) }
            deviceName?.let { put("device_name", it) }
            imageBase64?.let { put("image_base64", it) }
            imageMediaType?.let { put("image_media_type", it) }
            imageLabel?.let { put("image_label", it) }
            apiKey?.let { put("api_key", it) }
            context?.let { put("context", it) }
            temperature?.let { put("temperature", it) }
            maxTokens?.let { put("max_tokens", it) }
        }.toString()

        scope.launch {
            try {
                val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
                val connection = open("/ai/chat", "POST", token).apply {
                    doOutput = true
                    setRequestProperty("Content-Type", "application/json")
                    setRequestProperty("Accept", "text/event-stream")
                    setFixedLengthStreamingMode(bodyBytes.size)
                }
                streamCall = connection
                connection.outputStream.use { it.write(bodyBytes) }
                if (connection.responseCode == 401) {
                    _sessionExpired.tryEmit("This device was signed out from your account.")
                    _isGenerating.value = false
                    return@launch
                }
                if (connection.responseCode !in 200..299) {
                    val message = runCatching { connection.errorStream?.bufferedReader()?.readText() }
                        .getOrNull().orEmpty()
                    _serverError.tryEmit(extractError(message) ?: "The AI service refused the request.")
                    _isGenerating.value = false
                    return@launch
                }
                var frameChars = 0
                BufferedReader(connection.inputStream.reader(StandardCharsets.UTF_8)).use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break
                        if (!line.startsWith("data:")) continue
                        val payload = line.removePrefix("data:").trim()
                        if (payload == "[DONE]") break
                        frameChars += payload.length
                        handleFrame(payload)
                    }
                }
                val estTokens = ((body.length + frameChars) / 8).coerceAtLeast(1)
                this@HttpAiClient.context?.let {
                    com.yilai.stuff.core.StuffHubPrefs.recordAiUsage(it, "shallowfind", estTokens)
                    requestUsage(token)
                }
                // Allow the main-thread token collector to drain before ending generation
                withContext(Dispatchers.Main) {
                    delay(50)
                }
            } catch (t: Throwable) {
                if (!isCancelled(t)) {
                    _serverError.tryEmit("Connection to the AI service failed.")
                    Log.d(TAG, "stream ended: ${t.javaClass.simpleName}")
                }
            } finally {
                withContext(Dispatchers.Main) {
                    _isGenerating.value = false
                }
                streamCall = null
            }
        }
        return true
    }

    private fun isCancelled(t: Throwable): Boolean =
        t is java.io.IOException && !_isGenerating.value

    private suspend fun handleFrame(payload: String) {
        val root = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: return
        if (root["started"]?.jsonPrimitive?.booleanOrNull == true) {
            _outputStarted.tryEmit(Unit)
        }
        root["delta"]?.jsonPrimitive?.contentOrNull?.let { text ->
            if (text.isNotEmpty()) {
                _outputStarted.tryEmit(Unit)
                _pendingTokenCount.value = pendingTokensAtomic.incrementAndGet()
                _streamedTokens.emit(text)
            }
        }
        root["reasoning"]?.jsonPrimitive?.contentOrNull?.let { text ->
            if (text.isNotEmpty()) {
                _outputStarted.tryEmit(Unit)
                _reasoning.value += text
            }
        }
        root["notice"]?.jsonPrimitive?.contentOrNull?.let { text ->
            if (text.isNotEmpty()) showBanner(text)
        }
        root["error"]?.jsonPrimitive?.contentOrNull?.let { text ->
            if (text.contains("session has expired", ignoreCase = true) ||
                text.contains("not signed in", ignoreCase = true) ||
                text.contains("signed out", ignoreCase = true)
            ) {
                _sessionExpired.tryEmit(text)
            } else {
                _serverError.tryEmit(text)
            }
        }
        if (root["done"]?.jsonPrimitive?.booleanOrNull == true) {
            root["chat_id"]?.jsonPrimitive?.contentOrNull?.let { _turnPersisted.tryEmit(it) }
        }
    }

    override fun cancelGeneration() {
        _isGenerating.value = false
        pendingTokensAtomic.set(0)
        _pendingTokenCount.value = 0
        runCatching { streamCall?.disconnect() }
        streamCall = null
    }

    override fun showBanner(text: String, seconds: Long) {
        val lower = text.lowercase()
        val normalized = if ((lower.contains("mac") && lower.contains("internet")) ||
            lower.contains("phone's internet") ||
            lower.contains("phones internet") ||
            lower.contains("phone's connection") ||
            lower.contains("phones connection") ||
            (lower.contains("using your phone") && (lower.contains("internet") || lower.contains("connection")))
        ) {
            "Using your phone's internet connection"
        } else {
            text
        }
        _banner.value = normalized
        scope.launch {
            delay(seconds * 1000)
            if (_banner.value == normalized) _banner.value = null
        }
    }

    override fun dismissBanner() {
        _banner.value = null
    }

    private fun open(path: String, method: String, token: String? = null): HttpURLConnection =
        (URL("$base$path").openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 12_000
            readTimeout = 195_000
            setRequestProperty("Accept", "application/json")
            deviceId?.let { setRequestProperty("X-Device-Id", it) }
            deviceName?.let { setRequestProperty("X-Device-Name", it) }
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
        }

    private fun get(path: String, token: String?): String {
        val connection = open(path, "GET", token)
        return try {
            if (connection.responseCode == 401 && token != null) {
                _sessionExpired.tryEmit("This device was signed out from your account.")
            }
            val stream = if (connection.responseCode in 200..299) connection.inputStream
            else connection.errorStream
            stream?.bufferedReader()?.use { it.readText() } ?: error("HTTP ${connection.responseCode}")
        } finally {
            connection.disconnect()
        }
    }

    private fun post(path: String, body: String, token: String?): String {
        val bodyBytes = body.toByteArray(StandardCharsets.UTF_8)
        val connection = open(path, "POST", token).apply {
            doOutput = true
            setRequestProperty("Content-Type", "application/json")
        }
        return try {
            connection.outputStream.use { it.write(bodyBytes) }
            if (connection.responseCode == 401 && token != null && !path.endsWith("/logout")) {
                _sessionExpired.tryEmit("This device was signed out from your account.")
            }
            val stream = if (connection.responseCode in 200..299) connection.inputStream
            else connection.errorStream
            stream?.bufferedReader()?.use { it.readText() } ?: error("HTTP ${connection.responseCode}")
        } finally {
            connection.disconnect()
        }
    }

    private fun request(method: String, path: String, body: String?, token: String?): String? {
        val connection = open(path, method, token)
        return try {
            if (body != null) {
                connection.doOutput = true
                connection.outputStream.use { it.write(body.toByteArray(StandardCharsets.UTF_8)) }
            }
            if (connection.responseCode == 401 && token != null) {
                _sessionExpired.tryEmit("This device was signed out from your account.")
            }
            if (connection.responseCode in 200..299) {
                connection.inputStream?.bufferedReader()?.use { it.readText() }
            } else {
                null
            }
        } finally {
            connection.disconnect()
        }
    }

    private fun extractError(raw: String): String? =
        runCatching {
            json.parseToJsonElement(raw).jsonObject["error"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()

    private fun JsonObject.double(key: String): Double =
        this[key]?.jsonPrimitive?.contentOrNull?.toDoubleOrNull() ?: 0.0

    companion object {
        const val DEFAULT_BASE_URL = "https://stuff-shallowfind-worker.elicampbell938.workers.dev"
        private const val DEFAULT_MODEL = "deepseek-flash"
        private const val TAG = "HttpAiClient"
    }
}
