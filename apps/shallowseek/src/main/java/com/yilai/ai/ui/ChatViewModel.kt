package com.yilai.ai.ui

import android.app.Application
import android.content.Context
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.mutableStateListOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import com.yilai.ai.bluetooth.AiTransport
import com.yilai.ai.bluetooth.BleProtocol
import com.yilai.ai.bluetooth.HttpAiClient
import com.yilai.ai.bluetooth.LMStudioBleClient
import com.yilai.ai.bluetooth.LocalAiTransport
import com.yilai.ai.data.AppUpdater
import com.yilai.ai.data.CapturedImage
import com.yilai.ai.data.DeviceTools
import com.yilai.ai.data.DirectDeepSeekClient
import com.yilai.ai.data.SettingsRepository
import com.yilai.ai.data.WorkerBridge
import com.yilai.ai.data.WorkerChat
import com.yilai.ai.data.local.DeviceRamProfile
import com.yilai.ai.data.local.DownloadValidator
import com.yilai.ai.data.local.HfModelDownloadWorker
import com.yilai.ai.data.local.LiteRtLlmEngine
import com.yilai.ai.data.local.LocalBackendPref
import com.yilai.ai.data.local.LocalChatStore
import com.yilai.ai.data.local.LocalEngineState
import com.yilai.ai.data.local.LocalLlmEngine
import com.yilai.ai.data.local.LocalModelCatalog
import com.yilai.ai.data.local.LocalModelEntry
import com.yilai.ai.data.local.LocalModelSpec
import com.yilai.ai.data.local.LocalInferenceRuntime
import com.yilai.ai.data.local.ParsedModelInput
import com.yilai.ai.data.local.LocalToolsMode
import com.yilai.ai.data.local.ModelInstallStatus
import com.yilai.ai.data.local.ModelStoreRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import java.net.HttpURLConnection
import java.net.URL
import java.util.UUID
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.seconds

data class AttachmentItem(
    val uri: Uri? = null,
    val name: String,
    val isImage: Boolean,
    val image: CapturedImage? = null,
    val textSnippet: String? = null,
)

data class ChatMessage(
    val id: String = UUID.randomUUID().toString(),
    val content: String,
    val isAssistant: Boolean,
    /** Rendered as a compact failure card rather than as assistant text. */
    val isError: Boolean = false,
    /** Optional reasoning ("thinking") trace captured during this turn. */
    val reasoning: String = "",
    /** Optional model/tier badge for assistant replies. */
    val modelLabel: String? = null,
    /** User-provided attachment (photo/file) if any. */
    val attachment: AttachmentItem? = null,
    /** True once the AI has started producing any output (visible or hidden) after this message. */
    val isRead: Boolean = false,
)

enum class AuthState { LOADING, SIGNED_OUT, SIGNING_IN, SIGNED_IN }

data class AppUpdatesCheckState(
    val checking: Boolean = false,
    val shallowSeekInstalledVersion: String = "",
    val workerInstalledVersion: String? = null,
    val shallowSeekUpdate: AppUpdater.AvailableAppUpdate? = null,
    val workerUpdate: AppUpdater.AvailableAppUpdate? = null,
    val statusMessage: String? = null,
    val hasChecked: Boolean = false,
)

enum class UpdateBannerStage { DOWNLOADING, READY_TO_INSTALL, ERROR }

data class AppUpdateBannerState(
    val displayName: String,
    val packageName: String,
    val versionName: String,
    val stage: UpdateBannerStage,
    val downloadedBytes: Long = 0L,
    val totalBytes: Long = 0L,
    val apkPath: String? = null,
    val statusText: String? = null,
    val isDownloadsFile: Boolean = false,
)

data class WorkerSetupOffer(
    val featureLabel: String,
    val stores: AppUpdater.StoreAvailability,
)

@OptIn(ExperimentalCoroutinesApi::class)
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val bleClient = LMStudioBleClient(application)
    private val settingsRepo = SettingsRepository(application)
    private val httpClient = HttpAiClient(
        deviceId = settingsRepo.getOrCreateDeviceId(),
        deviceName = settingsRepo.getDeviceName(),
        context = application,
    )
    val localChatStore = LocalChatStore(application)
    val modelStore = LocalInferenceRuntime.getModelStore(application)
    private val localEngine: LocalLlmEngine = LocalInferenceRuntime.getEngine(application)
    private val localClient = LocalAiTransport(
        context = application,
        settingsRepo = settingsRepo,
        modelStore = modelStore,
        localChatStore = localChatStore,
        engine = localEngine,
        scope = viewModelScope,
    )

    private val activeTransportFlow = MutableStateFlow<AiTransport>(bleClient)
    private val transport: AiTransport get() = activeTransportFlow.value

    private val _directGenerating = MutableStateFlow(false)
    private val _directReasoning = MutableStateFlow("")
    private val _isRunningTurn = MutableStateFlow(false)
    private val _localBanner = MutableStateFlow<String?>(null)
    private var activeTurnJob: Job? = null

    val connectionState: StateFlow<LMStudioBleClient.ConnectionStatus> =
        activeTransportFlow.flatMapLatest { it.connectionState }
            .stateIn(viewModelScope, SharingStarted.Eagerly, LMStudioBleClient.ConnectionStatus.DISCONNECTED)

    val isGenerating: StateFlow<Boolean> = combine(
        activeTransportFlow.flatMapLatest { it.isGenerating },
        _directGenerating,
        httpClient.isGenerating,
        localClient.isGenerating,
        _isRunningTurn,
    ) { primaryGen, directGen, fallbackHttpGen, fallbackLocalGen, runningTurn ->
        primaryGen || directGen || fallbackHttpGen || fallbackLocalGen || runningTurn
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val availableModels: StateFlow<List<String>> =
        activeTransportFlow.flatMapLatest { it.availableModels }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val remoteModelCatalog: StateFlow<List<BleProtocol.RemoteModelOption>> =
        activeTransportFlow.flatMapLatest { it.remoteModelCatalog }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val selectedRemoteRouteId: StateFlow<String> = settingsRepo.remoteModelRouteId
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepo.getCachedRemoteModelRouteId())

    private val _workerLinkedSameAccount = MutableStateFlow(false)
    val workerLinkedSameAccount: StateFlow<Boolean> = _workerLinkedSameAccount.asStateFlow()

    val selectedRemoteModelOption: StateFlow<BleProtocol.RemoteModelOption?> = combine(
        remoteModelCatalog,
        selectedRemoteRouteId,
    ) { catalog, routeId ->
        if (routeId.isBlank()) null else catalog.firstOrNull { it.routeId == routeId }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val connectedDeviceName: StateFlow<String?> =
        activeTransportFlow.flatMapLatest { it.connectedDeviceName }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val chatSummaries: StateFlow<List<BleProtocol.ChatSummary>> =
        activeTransportFlow.flatMapLatest { it.chatSummaries }
            .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val usage: StateFlow<BleProtocol.UsageLimits?> =
        activeTransportFlow.flatMapLatest { it.usage }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val banner: StateFlow<String?> = combine(
        activeTransportFlow.flatMapLatest { it.banner },
        _localBanner,
    ) { transportBanner, local ->
        val raw = local ?: transportBanner
        if (raw == null) null else normalizeBannerText(raw)
    }.stateIn(viewModelScope, SharingStarted.Eagerly, null)

    private fun normalizeBannerText(raw: String): String {
        val lower = raw.lowercase()
        val isPhoneRelayNotice = (lower.contains("mac") && lower.contains("internet")) ||
            lower.contains("phone's internet") ||
            lower.contains("phones internet") ||
            lower.contains("phone's connection") ||
            lower.contains("phones connection") ||
            (lower.contains("using your phone") && (lower.contains("internet") || lower.contains("connection")))
        return if (isPhoneRelayNotice) "Using your phone's internet connection" else raw
    }

    val thinking: StateFlow<String> = combine(
        activeTransportFlow.flatMapLatest { it.reasoning },
        localClient.reasoning,
        _directReasoning,
    ) { transportReasoning, localReasoning, directReasoning ->
        when {
            directReasoning.isNotEmpty() -> directReasoning
            usingLocalTempFallback && localReasoning.isNotEmpty() -> localReasoning
            else -> transportReasoning
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, "")

    private val upstreamOnlineFlow: StateFlow<Boolean?> =
        activeTransportFlow.flatMapLatest { it.upstreamOnline }
            .stateIn(viewModelScope, SharingStarted.Eagerly, null)

    val updateBaseUrl = settingsRepo.updateBaseUrl
    val deepSeekKey = settingsRepo.deepSeekKey
    val transportPreference = settingsRepo.transport

    val isLocalMode: StateFlow<Boolean> = settingsRepo.transport
        .map { it == "local" }
        .stateIn(viewModelScope, SharingStarted.Eagerly, settingsRepo.getCachedTransport() == "local")

    val localEngineState: StateFlow<LocalEngineState> = localEngine.state
    val localModelId = settingsRepo.localModelId
    val localBackendPref = settingsRepo.localBackendPref
    val localMaxContextTokens = settingsRepo.localMaxContextTokens
    val localThinkingEnabled = settingsRepo.localThinkingEnabled
    val localToolsMode = settingsRepo.localToolsMode
    val localWifiOnlyDownload = settingsRepo.localWifiOnlyDownload
    val localTempFallback = settingsRepo.localTempFallback
    val hfBaseUrl = settingsRepo.hfBaseUrl
    val hfToken = settingsRepo.hfToken

    val localModelEntries: StateFlow<List<LocalModelEntry>> = combine(
        modelStore.catalogModels,
        modelStore.revisionTick,
    ) { _, _ ->
        modelStore.buildEntries()
    }.stateIn(viewModelScope, SharingStarted.Eagerly, modelStore.buildEntries())

    val localDownloadInfos: StateFlow<List<WorkInfo>> =
        HfModelDownloadWorker.observeAllDownloads(application)
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _crashedLocalModelId = MutableStateFlow(modelStore.getCrashedLoadModelId())
    val crashedLocalModelId: StateFlow<String?> = _crashedLocalModelId.asStateFlow()

    private val _showLocalModelsSheet = MutableStateFlow(false)
    val showLocalModelsSheet: StateFlow<Boolean> = _showLocalModelsSheet.asStateFlow()

    private val _pendingMeteredDownloadSpec = MutableStateFlow<LocalModelSpec?>(null)
    val pendingMeteredDownloadSpec: StateFlow<LocalModelSpec?> = _pendingMeteredDownloadSpec.asStateFlow()

    private val _appUpdatesCheckState = MutableStateFlow(
        AppUpdatesCheckState(
            shallowSeekInstalledVersion = AppUpdater.installedVersion(application, AppUpdater.SHALLOWSEEK_PACKAGE)?.versionName.orEmpty(),
            workerInstalledVersion = AppUpdater.installedVersion(application, AppUpdater.WORKER_PACKAGE)?.versionName,
        ),
    )
    val appUpdatesCheckState: StateFlow<AppUpdatesCheckState> = _appUpdatesCheckState.asStateFlow()

    private val _appUpdateBanner = MutableStateFlow<AppUpdateBannerState?>(null)
    val appUpdateBanner: StateFlow<AppUpdateBannerState?> = _appUpdateBanner.asStateFlow()
    private var appUpdateDownloadJob: Job? = null

    private val _workerSetupOffer = MutableStateFlow<WorkerSetupOffer?>(null)
    val workerSetupOffer: StateFlow<WorkerSetupOffer?> = _workerSetupOffer.asStateFlow()

    val localActiveSupportsVision: StateFlow<Boolean> = combine(
        localEngine.state,
        localModelEntries,
        settingsRepo.localModelId,
    ) { eng, entries, prefId ->
        when (eng) {
            is LocalEngineState.Loaded -> eng.supportsVision
            else -> {
                val installed = entries.filter { it.status == ModelInstallStatus.INSTALLED }
                val target = if (prefId.isNotBlank()) installed.firstOrNull { it.spec.id == prefId } else installed.firstOrNull()
                target?.spec?.supportsVision == true
            }
        }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    private val _messages = mutableStateListOf<ChatMessage>()
    val messages: List<ChatMessage> = _messages

    /**
     * Optimistically set to SIGNED_IN if a fast session cache exists, avoiding any blocking
     * or loading splash during cold startup. Confirmed asynchronously against DataStore.
     */
    private val _authState = MutableStateFlow(
        if (settingsRepo.hasFastSession()) AuthState.SIGNED_IN else AuthState.SIGNED_OUT,
    )
    val authState = _authState.asStateFlow()

    /** Allows opening Temp Chat even when signed out or when the bridge cannot be contacted. */
    private val _guestTempMode = MutableStateFlow(false)
    val guestTempMode = _guestTempMode.asStateFlow()

    private val _username = MutableStateFlow<String?>(settingsRepo.getFastUsername())
    val username = _username.asStateFlow()

    private val _currentChatId = MutableStateFlow<String?>(null)
    val currentChatId = _currentChatId.asStateFlow()

    private val _isLoadingChat = MutableStateFlow(value = false)
    val isLoadingChat = _isLoadingChat.asStateFlow()

    private val _authError = MutableStateFlow<String?>(null)
    val authError = _authError.asStateFlow()

    private val _notice = MutableStateFlow<String?>(null)
    val notice = _notice.asStateFlow()

    val memoryEnabled = settingsRepo.memoryEnabled
    val textingMode = settingsRepo.textingMode

    /** Random greeting chosen once at app launch to display on the empty chat screen. */
    val launchGreeting: String = LAUNCH_GREETINGS.random()

    private val _isTempChat = MutableStateFlow(false)
    val isTempChat: StateFlow<Boolean> = _isTempChat.asStateFlow()

    private val _accountDevices = MutableStateFlow<List<BleProtocol.AccountDevice>>(emptyList())
    val accountDevices: StateFlow<List<BleProtocol.AccountDevice>> = _accountDevices.asStateFlow()

    private val _isLoadingDevices = MutableStateFlow(false)
    val isLoadingDevices: StateFlow<Boolean> = _isLoadingDevices.asStateFlow()

    val currentDeviceId: String get() = settingsRepo.getOrCreateDeviceId()
    val currentDeviceName: String get() = settingsRepo.getDeviceName()
    val isWorkerInstalled: Boolean get() = workerBridge.isInstalled()

    /** True while pausing between `<break>` bubbles so the UI can show a typing indicator. */
    private val _isTypingNextBubble = MutableStateFlow(false)
    val isTypingNextBubble: StateFlow<Boolean> = _isTypingNextBubble.asStateFlow()

    /** True once the AI has started generating any token (visible, tag, or reasoning) for the active turn. */
    private val _currentTurnOutputStarted = MutableStateFlow(false)
    val currentTurnOutputStarted: StateFlow<Boolean> = _currentTurnOutputStarted.asStateFlow()

    private val _isProcessingStream = MutableStateFlow(false)
    private val breakFilter = BreakStreamFilter()
    private var awaitingNewBubbleAfterBreak = false
    private var turnGenerationId = 0L

    private var authToken: String? = null

    private val workerBridge = WorkerBridge(application)
    private val workerChat = WorkerChat(application)

    /** True while the worker app can answer for a Mac that has no internet. */
    private val _workerReady = MutableStateFlow(false)

    val usageExhaustedMessage: StateFlow<String?> = usage.map { limits ->
        if (limits == null) null
        else {
            val fiveHourHit = limits.fiveHourLimit > 0 && limits.fiveHourTokens >= limits.fiveHourLimit
            val weekHit = limits.weekLimit > 0 && limits.weekTokens >= limits.weekLimit
            if (fiveHourHit || weekHit) {
                val window = if (fiveHourHit) "5-hour" else "weekly"
                val resetIn = if (fiveHourHit) limits.fiveHourResetIn else limits.weekResetIn
                val minutes = maxOf(1, (resetIn / 60).toInt())
                "$window limit reached. Your limits will reset in $minutes minutes."
            } else null
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    private val baseUpstreamGateFlow = combine(
        upstreamOnlineFlow,
        _workerReady,
        usageExhaustedMessage,
        _isTempChat,
        isLocalMode,
    ) { online, workerReady, usageBlocked, isTemp, localMode ->
        when {
            localMode -> null
            isTemp -> null
            usageBlocked != null -> usageBlocked
            online == false && !workerReady -> UPSTREAM_ISSUE
            else -> null
        }
    }

    private val peerSelectionStatusFlow = combine(
        remoteModelCatalog,
        selectedRemoteRouteId,
        _workerLinkedSameAccount,
        _authState,
        connectionState,
    ) { catalog, routeId, workerLinked, auth, conn ->
        if (!routeId.startsWith("peer:")) {
            null
        } else {
            val opt = catalog.firstOrNull { it.routeId == routeId }
            when {
                auth != AuthState.SIGNED_IN -> "Sign in to use another device's local models."
                !workerLinked -> "AI Worker must be installed and linked on both devices to run peer inference."
                conn != LMStudioBleClient.ConnectionStatus.READY -> null
                opt == null || !opt.available -> "Selected peer device is offline or disconnected from Bluetooth server."
                opt.busy -> "${opt.peerDeviceName ?: "Peer device"} is busy generating another response."
                else -> "" // empty string sentinel = explicitly unblocked by offline peer
            }
        }
    }

    val upstreamIssue: StateFlow<String?> = combine(
        baseUpstreamGateFlow,
        peerSelectionStatusFlow,
        usageExhaustedMessage,
        _isTempChat,
        isLocalMode,
    ) { baseIssue, peerGate, usageBlocked, isTemp, localMode ->
        when {
            localMode -> null
            peerGate == "" -> null
            peerGate != null -> peerGate
            isTemp -> null
            usageBlocked != null -> usageBlocked
            else -> baseIssue
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    /** Worker context for the turn in flight; computed once, never persisted. */
    private var turnWorkerContext: String = ""

    /** Active filter for client-executed device tools in this turn. */
    private var toolFilter: ToolDirectiveFilter? = null

    /** True only when a turn originates from the device-assistant entry point. */
    var assistantMode: Boolean = false
    /** Set by the UI so a tool can request a runtime permission. */
    var permissionRequester: (suspend (String) -> Boolean)? = null
    /** Set by the UI so a tool can launch the camera and return the encoded frame. */
    var imageCaptureRequester: (suspend (String) -> CapturedImage?)? = null
    /** Set by the UI so a tool can ask for screen-capture consent and grab one frame. */
    var screenCaptureRequester: (suspend () -> CapturedImage?)? = null
    private var activeTurnModelLabel: String? = null

    /** Frame captured during this turn; rides on the request that follows. */
    private var pendingImage: CapturedImage? = null

    /** Tracks whether the current turn is streaming over `httpClient` as a Temp Chat fallback. */
    @Volatile
    private var usingHttpTempFallback = false

    /** Tracks whether the current turn is streaming over `localClient` as an offline Temp Chat fallback. */
    @Volatile
    private var usingLocalTempFallback = false

    init {
        httpClient.setDeviceIdentity(settingsRepo.getOrCreateDeviceId(), settingsRepo.getDeviceName())
        DeviceTools.onStartInAppUpdates = { updates -> startAppUpdates(updates) }
        DeviceTools.onOfferWorkerSetup = { label, stores ->
            _workerSetupOffer.value = WorkerSetupOffer(label, stores)
        }
        DeviceTools.onStartAppStoreDownload = { pkg ->
            saveAppStoreToDownloads(pkg)
        }

        // Reactively bind whichever transport ("ble", "http", or "local") is selected in Settings,
        // without blocking startup or requiring an Activity process kill.
        viewModelScope.launch {
            var initialized = false
            settingsRepo.transport.distinctUntilChanged().collect { pref ->
                val next: AiTransport = when (pref) {
                    "http" -> httpClient
                    "local" -> localClient
                    else -> bleClient
                }
                val previous = activeTransportFlow.value
                val crossingCloudLocal = (previous === localClient) != (next === localClient)
                if (initialized && previous !== next) {
                    cancel()
                    if (crossingCloudLocal) {
                        _currentChatId.value = null
                        _isTempChat.value = false
                        _messages.clear()
                    }
                    previous.disconnect()
                    activeTransportFlow.value = next
                    next.startScanAndConnect()
                } else {
                    activeTransportFlow.value = next
                    if (pref == "http" || pref == "local") {
                        next.startScanAndConnect()
                    }
                }
                initialized = true
            }
        }

        viewModelScope.launch {
            settingsRepo.updateBaseUrl.collect { customUrl ->
                httpClient.updateBaseUrl(AppUpdater.normalizeBaseUrl(customUrl))
            }
        }

        // Restore an existing session, then wire reactive streams.
        viewModelScope.launch {
            authToken = settingsRepo.getSessionToken()
            val savedUsername = settingsRepo.getUsername()
            if (!savedUsername.isNullOrEmpty()) {
                _username.value = savedUsername
            }
            val resolvedState = if (!authToken.isNullOrEmpty()) AuthState.SIGNED_IN else AuthState.SIGNED_OUT
            _authState.value = resolvedState
            if (!authToken.isNullOrEmpty()) {
                syncAccountWithWorker()
            }
            if ((resolvedState == AuthState.SIGNED_IN) &&
                (connectionState.value == LMStudioBleClient.ConnectionStatus.READY)
            ) {
                refreshChatList()
                fetchUsage()
            }
        }

        // While the Mac has no internet, keep checking whether the worker app can stand in.
        viewModelScope.launch {
            upstreamOnlineFlow.collectLatest { online ->
                if (online == false) {
                    while (true) {
                        _workerReady.value = withContext(Dispatchers.IO) {
                            runCatching { workerChat.status()?.ready == true }.getOrDefault(false)
                        }
                        delay(3.seconds)
                    }
                } else {
                    _workerReady.value = false
                }
            }
        }

        // Live token stream from active transport (or httpClient during BLE-offline Temp Chat fallback).
        // Collect directly on Dispatchers.Main.immediate and decrement pendingTokenCount in finally
        // so awaitTransportGeneration never exits before all buffered tokens have been processed.
        viewModelScope.launch(Dispatchers.Main.immediate) {
            bleClient.streamedTokens.collect { token ->
                try {
                    if (!usingHttpTempFallback && !usingLocalTempFallback && transport === bleClient) {
                        consumeIncomingToken(token)
                    }
                } finally {
                    bleClient.onTokenConsumed()
                }
            }
        }
        viewModelScope.launch(Dispatchers.Main.immediate) {
            httpClient.streamedTokens.collect { token ->
                try {
                    if ((!usingLocalTempFallback && transport === httpClient) || usingHttpTempFallback) {
                        consumeIncomingToken(token)
                    }
                } finally {
                    httpClient.onTokenConsumed()
                }
            }
        }
        viewModelScope.launch(Dispatchers.Main.immediate) {
            localClient.streamedTokens.collect { token ->
                try {
                    if (transport === localClient || usingLocalTempFallback) {
                        consumeIncomingToken(token)
                    }
                } finally {
                    localClient.onTokenConsumed()
                }
            }
        }

        // Track the earliest moment the model starts emitting any token (visible, tag, or reasoning)
        // so "Delivered" flips to "Read" strictly when output actually begins.
        viewModelScope.launch(Dispatchers.Main.immediate) {
            activeTransportFlow.flatMapLatest { it.outputStarted }.collect {
                if (_isRunningTurn.value || isGenerating.value) {
                    markCurrentUserMessagesRead()
                }
            }
        }
        viewModelScope.launch(Dispatchers.Main.immediate) {
            httpClient.outputStarted.collect {
                if (usingHttpTempFallback && transport !== httpClient) {
                    markCurrentUserMessagesRead()
                }
            }
        }
        viewModelScope.launch(Dispatchers.Main.immediate) {
            localClient.outputStarted.collect {
                if (usingLocalTempFallback && transport !== localClient) {
                    markCurrentUserMessagesRead()
                }
            }
        }

        // Keep reasoning synchronized on the assistant message if answer tokens have already started,
        // without overwriting a completed round's bubble while waiting for the next round's bubble.
        viewModelScope.launch {
            thinking.collect { reasoningText ->
                if (reasoningText.isNotEmpty()) {
                    if (_isRunningTurn.value || isGenerating.value) {
                        markCurrentUserMessagesRead()
                    }
                    if (!awaitingNewBubbleAfterBreak) {
                        val last = _messages.lastOrNull()
                        if ((last != null) && (last.isAssistant) && (!last.isError) && (last.reasoning != reasoningText)) {
                            _messages[_messages.size - 1] = last.copy(reasoning = reasoningText)
                        }
                    }
                }
            }
        }

        // Whenever the active link becomes READY, refresh models + the server/local chat list.
        viewModelScope.launch {
            connectionState.collect { state ->
                if (state == LMStudioBleClient.ConnectionStatus.READY) {
                    if (transport === localClient) {
                        refreshChatList()
                    } else if (_authState.value == AuthState.SIGNED_IN) {
                        refreshChatList()
                        fetchUsage()
                        refreshRemoteModelCatalog()
                    } else {
                        transport.fetchRemoteModelCatalog(null, currentDeviceId, false)
                    }
                }
            }
        }

        // A turn was persisted on the server -> refresh list ordering/titles when turn completes.
        viewModelScope.launch {
            activeTransportFlow.flatMapLatest { it.turnPersisted }.collect {
                if (!_isRunningTurn.value) refreshChatList()
            }
        }

        // Remote session expiration / sign-out from another device.
        viewModelScope.launch {
            activeTransportFlow.flatMapLatest { it.sessionExpired }.collect { msg ->
                handleRemoteSessionExpired(msg)
            }
        }
        viewModelScope.launch {
            httpClient.sessionExpired.collect { msg ->
                if (transport !== httpClient) handleRemoteSessionExpired(msg)
            }
        }

        // Failures become their own card in the thread instead of a toast or spliced text.
        viewModelScope.launch {
            activeTransportFlow.flatMapLatest { it.serverError }.collect { message ->
                appendErrorCard(message)
            }
        }
        viewModelScope.launch {
            httpClient.serverError.collect { message ->
                if (usingHttpTempFallback && transport !== httpClient) {
                    appendErrorCard(message)
                }
            }
        }
        viewModelScope.launch {
            localClient.serverError.collect { message ->
                if (usingLocalTempFallback && transport !== localClient) {
                    appendErrorCard(message)
                }
            }
        }
        viewModelScope.launch {
            modelStore.revisionTick.collect {
                _crashedLocalModelId.value = modelStore.getCrashedLoadModelId()
                LocalInferenceRuntime.notifyWorkerModelsChanged(application)
            }
        }
    }

    private fun markCurrentUserMessagesRead() {
        _currentTurnOutputStarted.value = true
        var idx = _messages.lastIndex
        while (idx >= 0) {
            val m = _messages[idx]
            if (m.isError) {
                idx--
                continue
            }
            if (m.isAssistant) break
            if (!m.isRead) {
                _messages[idx] = m.copy(isRead = true)
            }
            idx--
        }
    }

    private suspend fun consumeIncomingToken(token: String) {
        if (token.isNotEmpty()) markCurrentUserMessagesRead()
        _isProcessingStream.value = true
        try {
            val filter = toolFilter ?: return
            val visible = filter.feed(token)
            if (visible.isEmpty()) return
            val segments = breakFilter.feed(visible)
            appendBreakSegments(segments)
        } finally {
            _isProcessingStream.value = false
        }
    }

    private fun appendErrorCard(message: String) {
        val last = _messages.lastOrNull()
        if ((last == null) || (!last.isError) || (last.content != message)) {
            _messages.add(ChatMessage(content = message, isAssistant = true, isError = true))
        }
    }

    private fun showLocalBanner(text: String, seconds: Long = 5) {
        _localBanner.value = text
        viewModelScope.launch {
            delay(seconds.seconds)
            if (_localBanner.value == text) _localBanner.value = null
        }
    }

    fun dismissBanner() {
        _localBanner.value = null
        transport.dismissBanner()
    }

    fun checkForAppUpdates() {
        val ctx = getApplication<Application>()
        val ssInstalled = AppUpdater.installedVersion(ctx, AppUpdater.SHALLOWSEEK_PACKAGE)
        val workerInstalled = AppUpdater.installedVersion(ctx, AppUpdater.WORKER_PACKAGE)
        if (_appUpdatesCheckState.value.checking) return
        _appUpdatesCheckState.value = _appUpdatesCheckState.value.copy(
            checking = true,
            shallowSeekInstalledVersion = ssInstalled?.versionName.orEmpty(),
            workerInstalledVersion = workerInstalled?.versionName,
            statusMessage = null,
        )
        viewModelScope.launch(Dispatchers.IO) {
            val baseUrl = AppUpdater.normalizeBaseUrl(settingsRepo.updateBaseUrl.first())
            val ssResult = ssInstalled?.let { runCatching { AppUpdater.checkUpdate(baseUrl, it) } }
            val workerResult = workerInstalled?.let { runCatching { AppUpdater.checkUpdate(baseUrl, it) } }

            val err = ssResult?.exceptionOrNull()?.message ?: workerResult?.exceptionOrNull()?.message
            val ssUpd = ssResult?.getOrNull()
            val workerUpd = workerResult?.getOrNull()
            val msg = when {
                err != null && ssUpd == null && workerUpd == null -> err
                ssUpd == null && workerUpd == null -> "All installed apps are up to date"
                else -> null
            }
            _appUpdatesCheckState.value = AppUpdatesCheckState(
                checking = false,
                shallowSeekInstalledVersion = ssInstalled?.versionName.orEmpty(),
                workerInstalledVersion = workerInstalled?.versionName,
                shallowSeekUpdate = ssUpd,
                workerUpdate = workerUpd,
                statusMessage = msg,
                hasChecked = true,
            )
        }
    }

    fun startAppUpdates(targets: List<AppUpdater.AvailableAppUpdate>) {
        if (targets.isEmpty()) return
        val ctx = getApplication<Application>()
        val stores = AppUpdater.detectStores(ctx)
        if (!stores.hasWorker) {
            _workerSetupOffer.value = WorkerSetupOffer("App updates", stores)
            return
        }
        val ordered = targets.sortedBy { if (it.packageName == AppUpdater.WORKER_PACKAGE) 0 else 1 }
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = viewModelScope.launch(Dispatchers.IO) {
            try {
                val started = workerBridge.startAppUpdates(ordered)
                if (!started) {
                    _workerSetupOffer.value = WorkerSetupOffer("Updating AI Worker", stores)
                    _appUpdateBanner.value = AppUpdateBannerState(
                        displayName = ordered.first().displayName,
                        packageName = ordered.first().packageName,
                        versionName = ordered.first().versionName,
                        stage = UpdateBannerStage.ERROR,
                        statusText = "Installed AI Worker couldn't start the update automatically. Update AI Worker from App Store or Downloads.",
                    )
                    return@launch
                }
                var emptyPolls = 0
                while (emptyPolls < 40) {
                    delay(250.milliseconds)
                    val st = workerBridge.pollAppUpdateStatus()
                    if (st == null || !st.active) {
                        emptyPolls++
                        continue
                    }
                    emptyPolls = 0
                    val stage = when (st.stage) {
                        "READY_TO_INSTALL" -> UpdateBannerStage.READY_TO_INSTALL
                        "ERROR" -> UpdateBannerStage.ERROR
                        else -> UpdateBannerStage.DOWNLOADING
                    }
                    _appUpdateBanner.value = AppUpdateBannerState(
                        displayName = st.displayName,
                        packageName = st.packageName,
                        versionName = st.versionName,
                        stage = stage,
                        downloadedBytes = st.downloadedBytes,
                        totalBytes = st.totalBytes,
                        apkPath = st.apkPath,
                        statusText = st.statusText,
                        isDownloadsFile = false,
                    )
                    if (stage != UpdateBannerStage.DOWNLOADING) break
                }
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                val cur = ordered.first()
                _appUpdateBanner.value = AppUpdateBannerState(
                    displayName = cur.displayName,
                    packageName = cur.packageName,
                    versionName = cur.versionName,
                    stage = UpdateBannerStage.ERROR,
                    statusText = t.message ?: "Update download failed.",
                )
            }
        }
    }

    fun saveAppStoreToDownloads(packageName: String = AppUpdater.APPSTORE_PACKAGE) {
        val label = if (packageName == AppUpdater.APPSTORE_LITE_PACKAGE) "App Store Lite" else "App Store"
        val fileName = if (packageName == AppUpdater.APPSTORE_LITE_PACKAGE) "AppStoreLite.apk" else "AppStore.apk"
        _workerSetupOffer.value = null
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            try {
                val baseUrl = AppUpdater.normalizeBaseUrl(settingsRepo.updateBaseUrl.first())
                _appUpdateBanner.value = AppUpdateBannerState(
                    displayName = label,
                    packageName = packageName,
                    versionName = "latest",
                    stage = UpdateBannerStage.DOWNLOADING,
                    statusText = "Saving $fileName to Downloads…",
                    isDownloadsFile = true,
                )
                val savedName = AppUpdater.downloadAppStoreToDownloads(ctx, baseUrl, packageName) { dl, tot ->
                    _appUpdateBanner.value = AppUpdateBannerState(
                        displayName = label,
                        packageName = packageName,
                        versionName = "latest",
                        stage = UpdateBannerStage.DOWNLOADING,
                        downloadedBytes = dl,
                        totalBytes = tot,
                        statusText = "Saving $fileName to Downloads…",
                        isDownloadsFile = true,
                    )
                }
                _appUpdateBanner.value = AppUpdateBannerState(
                    displayName = label,
                    packageName = packageName,
                    versionName = "latest",
                    stage = UpdateBannerStage.READY_TO_INSTALL,
                    statusText = "Saved $savedName to Downloads — open Files to install App Store, then AI Worker",
                    isDownloadsFile = true,
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                _appUpdateBanner.value = AppUpdateBannerState(
                    displayName = label,
                    packageName = packageName,
                    versionName = "latest",
                    stage = UpdateBannerStage.ERROR,
                    statusText = t.message ?: "Could not save $fileName to Downloads.",
                    isDownloadsFile = true,
                )
            }
        }
    }

    fun installReadyAppUpdate() {
        val state = _appUpdateBanner.value ?: return
        val ctx = getApplication<Application>()
        if (state.isDownloadsFile) {
            if (!AppUpdater.openFilesApp(ctx)) {
                _notice.value = "Open your Files app -> Downloads to install ${state.displayName}."
            }
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            val launched = workerBridge.installReadyAppUpdate()
            if (!launched) {
                _appUpdateBanner.value = state.copy(
                    stage = UpdateBannerStage.ERROR,
                    statusText = "Could not hand off installer to AI Worker.",
                )
            }
        }
    }

    fun dismissAppUpdateBanner() {
        appUpdateDownloadJob?.cancel()
        appUpdateDownloadJob = null
        val cur = _appUpdateBanner.value
        _appUpdateBanner.value = null
        if (cur != null && !cur.isDownloadsFile && workerBridge.isInstalled()) {
            viewModelScope.launch(Dispatchers.IO) { workerBridge.dismissAppUpdate() }
        }
    }

    fun currentStoreAvailability(): AppUpdater.StoreAvailability =
        AppUpdater.detectStores(getApplication())

    fun openAppStore(variant: String = "full") {
        val ctx = getApplication<Application>()
        _workerSetupOffer.value = null
        val ok = when (variant) {
            "play" -> AppUpdater.openPlayStoreForApp(ctx)
            "lite" -> AppUpdater.openPackage(ctx, AppUpdater.APPSTORE_LITE_PACKAGE)
            else -> AppUpdater.openPackage(ctx, AppUpdater.APPSTORE_PACKAGE)
        }
        if (!ok) {
            _notice.value = "Could not open the selected store app."
        }
    }

    fun dismissWorkerSetupOffer() {
        _workerSetupOffer.value = null
    }

    fun setDeepSeekKey(key: String) {
        viewModelScope.launch {
            settingsRepo.setDeepSeekKey(key)
            withContext(Dispatchers.IO) {
                workerBridge.syncApiKey(key)
            }
            syncAccountWithWorker()
        }
    }

    private fun syncAccountWithWorker(clear: Boolean = false) {
        viewModelScope.launch(Dispatchers.IO) {
            if (clear) {
                workerBridge.syncAccount(token = null, username = null, serverUrl = null, apiKey = null, clear = true)
                _workerLinkedSameAccount.value = false
                return@launch
            }
            val token = authToken
            if (token.isNullOrEmpty()) {
                _workerLinkedSameAccount.value = false
                return@launch
            }
            val user = _username.value ?: settingsRepo.getUsername() ?: ""
            val baseUrl = AppUpdater.normalizeBaseUrl(settingsRepo.updateBaseUrl.first())
            val key = settingsRepo.getDeepSeekKey()
            val synced = workerBridge.syncAccount(token = token, username = user, serverUrl = baseUrl, apiKey = key, clear = false)
            _workerLinkedSameAccount.value = synced != null
            if (connectionState.value == LMStudioBleClient.ConnectionStatus.READY && transport !== localClient) {
                transport.fetchRemoteModelCatalog(token, currentDeviceId, synced != null)
            }
        }
    }

    fun refreshRemoteModelCatalog() {
        viewModelScope.launch(Dispatchers.IO) {
            val token = authToken
            val expectedUser = _username.value ?: settingsRepo.getUsername()
            val linked = if (!token.isNullOrBlank()) {
                var ok = workerBridge.isLinkedToAccount(expectedUser)
                if (!ok && workerBridge.isInstalled()) {
                    val baseUrl = AppUpdater.normalizeBaseUrl(settingsRepo.updateBaseUrl.first())
                    val key = settingsRepo.getDeepSeekKey()
                    ok = workerBridge.syncAccount(token, expectedUser, baseUrl, key, clear = false) != null
                }
                ok
            } else {
                false
            }
            _workerLinkedSameAccount.value = linked
            if (transport !== localClient) {
                transport.fetchRemoteModelCatalog(token, currentDeviceId, linked)
            }
        }
    }

    fun setRemoteModelRoute(routeId: String) {
        viewModelScope.launch {
            if (routeId.startsWith("peer:")) {
                if (_authState.value != AuthState.SIGNED_IN) {
                    showLocalBanner("Sign in to use another device's local model.")
                    return@launch
                }
                if (!workerBridge.isInstalled()) {
                    showLocalBanner("AI Worker must be installed on both devices for peer models.")
                    return@launch
                }
            }
            settingsRepo.setRemoteModelRouteId(routeId)
            refreshRemoteModelCatalog()
        }
    }

    fun openWorkerPermissions() {
        val app = getApplication<Application>()
        if (!com.yilai.stuff.core.MiniAppWindowLauncher.launch(app, "worker")) {
            _notice.value = "Unable to open AI Worker."
        }
    }

    fun fetchAccountDevices() {
        val token = authToken ?: return
        viewModelScope.launch {
            _isLoadingDevices.value = true
            try {
                val list = transport.requestDevices(token)
                    ?: if (transport !== httpClient) httpClient.requestDevices(token) else null
                if (list != null) {
                    _accountDevices.value = list
                }
            } finally {
                _isLoadingDevices.value = false
            }
        }
    }

    fun signOutDevice(deviceId: String) {
        val myId = settingsRepo.getOrCreateDeviceId()
        if (deviceId == myId) {
            logout()
            return
        }
        val token = authToken ?: return
        viewModelScope.launch {
            val ok = transport.signOutDevice(token, deviceId) ||
                (transport !== httpClient && httpClient.signOutDevice(token, deviceId))
            if (ok) {
                _accountDevices.value = _accountDevices.value.filterNot { it.id == deviceId }
                fetchAccountDevices()
            } else {
                _notice.value = "Could not sign out device."
            }
        }
    }

    fun renameDevice(deviceId: String, newAlias: String) {
        val clean = newAlias.trim()
        if (clean.isEmpty()) return
        val token = authToken ?: return
        viewModelScope.launch {
            val saved = transport.renameDevice(token, deviceId, clean)
                ?: if (transport !== httpClient) httpClient.renameDevice(token, deviceId, clean) else null
            if (saved != null) {
                _accountDevices.value = _accountDevices.value.map {
                    if (it.id == deviceId) it.copy(alias = saved) else it
                }
                fetchAccountDevices()
            } else {
                _notice.value = "Could not rename device."
            }
        }
    }

    fun summarizeLocalPermissions(): BleProtocol.DevicePermissionsPayload =
        DeviceTools.summarizePermissions(getApplication())

    private fun handleRemoteSessionExpired(reason: String) {
        if (_authState.value == AuthState.SIGNED_OUT && authToken == null) return
        cancel()
        viewModelScope.launch {
            settingsRepo.clearSession()
            settingsRepo.setRemoteModelRouteId("")
            syncAccountWithWorker(clear = true)
            authToken = null
            _username.value = null
            _currentChatId.value = null
            _accountDevices.value = emptyList()
            _guestTempMode.value = false
            _isTempChat.value = false
            _messages.clear()
            _authState.value = AuthState.SIGNED_OUT
            _notice.value = reason.ifBlank { "This device was signed out from your account." }
        }
    }

    fun setTransportPreference(value: String) {
        viewModelScope.launch { settingsRepo.setTransport(value) }
    }

    fun fetchUsage() {
        transport.requestUsage(authToken)
    }

    fun fetchModels() = transport.fetchAvailableModels()

    fun consumeNotice() { _notice.value = null }
    fun consumeAuthError() { _authError.value = null }

    // Connection management

    fun connect() = transport.startScanAndConnect()
    fun disconnect() = transport.disconnect()

    fun ensureConnected() {
        val state = connectionState.value
        if ((state == LMStudioBleClient.ConnectionStatus.DISCONNECTED) ||
            (state == LMStudioBleClient.ConnectionStatus.ERROR)
        ) {
            transport.startScanAndConnect()
        }
    }

    // Guest Temp Chat (available from LoginScreen without signing in or contacting bridge)

    fun enterGuestTempChat() {
        cancel()
        _guestTempMode.value = true
        _isTempChat.value = true
        _currentChatId.value = null
        _messages.clear()
    }

    fun exitGuestTempChat() {
        cancel()
        _guestTempMode.value = false
        _isTempChat.value = false
        _messages.clear()
    }

    // Authentication

    fun authenticate(username: String, password: String, isRegister: Boolean) {
        val u = username.trim()
        if (u.isEmpty() || password.isEmpty()) {
            _authError.value = "Enter both a username and a password."
            return
        }
        if (connectionState.value != LMStudioBleClient.ConnectionStatus.READY) {
            _authError.value = "Not connected yet."
            ensureConnected()
            return
        }
        viewModelScope.launch {
            _authState.value = AuthState.SIGNING_IN
            _authError.value = null
            val response = try {
                if (isRegister) transport.register(u, password) else transport.login(u, password)
            } catch (t: Throwable) {
                _authError.value = "Request failed: ${t.message ?: t::class.simpleName}"
                _authState.value = AuthState.SIGNED_OUT
                return@launch
            }
            when {
                response == null -> {
                    _authError.value = "Server did not respond."
                    _authState.value = AuthState.SIGNED_OUT
                }
                !response.ok -> {
                    _authError.value = response.error ?: "Authentication failed."
                    _authState.value = AuthState.SIGNED_OUT
                }
                else -> {
                    authToken = response.token
                    _username.value = response.username ?: u
                    settingsRepo.saveSession(response.token, response.username ?: u)
                    _guestTempMode.value = false
                    _authState.value = AuthState.SIGNED_IN
                    syncAccountWithWorker()
                    refreshChatList()
                    fetchUsage()
                    refreshRemoteModelCatalog()
                }
            }
        }
    }

    fun logout() {
        cancel()
        viewModelScope.launch {
            val token = authToken
            transport.logout(token)
            settingsRepo.clearSession()
            settingsRepo.setRemoteModelRouteId("")
            syncAccountWithWorker(clear = true)
            authToken = null
            _username.value = null
            _currentChatId.value = null
            _accountDevices.value = emptyList()
            _guestTempMode.value = false
            _isTempChat.value = false
            _messages.clear()
            _authState.value = AuthState.SIGNED_OUT
        }
    }

    // Server-side chats & Temp Chat controls

    fun refreshChatList() {
        val token = authToken ?: if (transport === localClient) "__local__" else return
        viewModelScope.launch { transport.requestChatList(token) }
    }

    fun openChat(chat: BleProtocol.ChatSummary) {
        val isLocal = transport === localClient
        val token = authToken ?: if (isLocal) "__local__" else return
        cancel()
        _isTempChat.value = false
        _currentTurnOutputStarted.value = false
        _isTypingNextBubble.value = false
        awaitingNewBubbleAfterBreak = false
        breakFilter.clear()
        _currentChatId.value = chat.id
        _isLoadingChat.value = true
        viewModelScope.launch {
            try {
                if (isLocal) {
                    val localMsgs = withContext(Dispatchers.IO) { localChatStore.getLocalMessages(chat.id) }
                    if (_currentChatId.value == chat.id) {
                        _messages.clear()
                        val lastAsstIdx = localMsgs.indexOfLast {
                            it.role == "assistant" && (it.content.isNotBlank() || it.reasoning.isNotBlank())
                        }
                        localMsgs.forEachIndexed { mIdx, msg ->
                            if (msg.role == "assistant") {
                                val parts = BreakStreamFilter.splitOnBreaks(msg.content)
                                val label = msg.modelLabel.ifBlank { localClient.activeModelLabel() }
                                parts.forEachIndexed { idx, part ->
                                    _messages.add(
                                        ChatMessage(
                                            id = if (idx == 0 && msg.id.isNotEmpty()) msg.id else UUID.randomUUID().toString(),
                                            content = part,
                                            isAssistant = true,
                                            reasoning = if (idx == 0) msg.reasoning else "",
                                            modelLabel = label,
                                        ),
                                    )
                                }
                            } else {
                                val wasRead = msg.isRead || mIdx < lastAsstIdx
                                _messages.add(
                                    ChatMessage(
                                        id = msg.id.ifEmpty { UUID.randomUUID().toString() },
                                        content = msg.content,
                                        isAssistant = false,
                                        isRead = wasRead,
                                    ),
                                )
                            }
                        }
                    }
                    return@launch
                }

                val stored = transport.requestMessages(token, chat.id)
                if (_currentChatId.value == chat.id) {
                    _messages.clear()
                    val rawList = stored?.messages.orEmpty()
                    val lastAsstIdx = rawList.indexOfLast {
                        it.role == "assistant" && it.content.isNotBlank()
                    }
                    rawList.forEachIndexed { mIdx, msg ->
                        if (msg.role == "assistant") {
                            val parts = BreakStreamFilter.splitOnBreaks(msg.content)
                            parts.forEachIndexed { idx, part ->
                                _messages.add(
                                    ChatMessage(
                                        id = if (idx == 0 && msg.id.isNotEmpty()) msg.id else UUID.randomUUID().toString(),
                                        content = part,
                                        isAssistant = true,
                                        modelLabel = "ShallowSeek",
                                    )
                                )
                            }
                        } else {
                            val wasRead = msg.isRead ?: (mIdx < lastAsstIdx)
                            _messages.add(
                                ChatMessage(
                                    id = msg.id.ifEmpty { UUID.randomUUID().toString() },
                                    content = msg.content,
                                    isAssistant = false,
                                    isRead = wasRead,
                                )
                            )
                        }
                    }
                }
            } finally {
                if (_currentChatId.value == chat.id) {
                    _isLoadingChat.value = false
                }
            }
        }
    }

    fun startNewChat() {
        if (_guestTempMode.value && authToken == null && !isLocalMode.value) {
            exitGuestTempChat()
            return
        }
        cancel()
        _isTempChat.value = false
        _isTypingNextBubble.value = false
        awaitingNewBubbleAfterBreak = false
        breakFilter.clear()
        _currentChatId.value = null
        _isLoadingChat.value = false
        _messages.clear()
    }

    fun startTempChat() {
        cancel()
        _isTempChat.value = true
        _isTypingNextBubble.value = false
        awaitingNewBubbleAfterBreak = false
        breakFilter.clear()
        _currentChatId.value = null
        _isLoadingChat.value = false
        _messages.clear()
    }

    fun toggleTempChat() {
        if (_isTempChat.value) {
            if (_guestTempMode.value && authToken == null) {
                exitGuestTempChat()
            } else {
                startNewChat()
            }
        } else {
            startTempChat()
        }
    }

    fun deleteChat(chat: BleProtocol.ChatSummary) {
        val token = authToken ?: if (transport === localClient) "__local__" else return
        viewModelScope.launch {
            transport.deleteChat(token, chat.id)
            if (_currentChatId.value == chat.id) startNewChat()
            refreshChatList()
        }
    }

    fun setMemoryEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setMemoryEnabled(enabled) }
    }

    fun setTextingMode(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setTextingMode(enabled) }
    }

    fun toggleTextingMode() {
        viewModelScope.launch {
            val current = settingsRepo.getTextingMode()
            settingsRepo.setTextingMode(!current)
        }
    }

    private suspend fun appendBreakSegments(segments: List<StreamSegment>) {
        for (seg in segments) {
            when (seg) {
                is StreamSegment.Text -> {
                    val last = _messages.lastOrNull()
                    val shouldStartNewBubble =
                        awaitingNewBubbleAfterBreak || last == null || !last.isAssistant || last.isError
                    if (shouldStartNewBubble) {
                        val textToStart = seg.text.trimStart()
                        if (textToStart.isEmpty()) continue
                        awaitingNewBubbleAfterBreak = false
                        _isTypingNextBubble.value = false
                        _messages.add(
                            ChatMessage(
                                content = textToStart,
                                isAssistant = true,
                                reasoning = thinking.value,
                                modelLabel = activeTurnModelLabel,
                            ),
                        )
                    } else {
                        _messages[_messages.size - 1] = last.copy(
                            content = last.content + seg.text,
                            reasoning = thinking.value.ifEmpty { last.reasoning }
                        )
                    }
                }
                is StreamSegment.Break -> {
                    val last = _messages.lastOrNull()
                    if (last != null && last.isAssistant && !last.isError && last.content.isNotBlank()) {
                        _messages[_messages.size - 1] = last.copy(content = last.content.trimEnd())
                        _directReasoning.value = ""
                        transport.resetReasoning()
                        awaitingNewBubbleAfterBreak = true
                        _isTypingNextBubble.value = true
                        delay(450.milliseconds)
                    }
                }
            }
        }
    }

    private fun buildConversationHistory(): MutableList<BleProtocol.ChatMessagePayload> {
        val merged = mutableListOf<BleProtocol.ChatMessagePayload>()
        for ((_, content, isAssistant, isError) in _messages) {
            if (isError) continue
            val role = if (isAssistant) "assistant" else "user"
            val prev = merged.lastOrNull()
            if (prev != null && prev.role == "assistant" && role == "assistant") {
                merged[merged.size - 1] = prev.copy(content = "${prev.content} <break> $content")
            } else {
                merged.add(BleProtocol.ChatMessagePayload(role = role, content = content))
            }
        }
        return merged
    }

    fun setUpdateBaseUrl(url: String) {
        viewModelScope.launch {
            settingsRepo.setUpdateBaseUrl(url)
        }
    }

    // Sending & Regenerating (including Offline / Bridge-Free Temp Chat)

    fun sendMessage(
        text: String,
        attachment: AttachmentItem? = null,
        onAccepted: () -> Unit = {},
    ) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() && attachment == null) return
        val isTemp = _isTempChat.value
        val isLocal = transport === localClient
        val rawToken = authToken
        val effectiveToken = if (isLocal) (rawToken ?: "__local__") else rawToken

        if (!isTemp) {
            if (effectiveToken == null) {
                _notice.value = "Please sign in first."
                return
            }
            if (isLocal) {
                if (!localClient.hasInstallableOrLoadedModel()) {
                    _notice.value = "No local model installed. Open Settings to download or select one."
                    return
                }
            } else if (connectionState.value != LMStudioBleClient.ConnectionStatus.READY) {
                _notice.value = "Not connected. Reconnecting…"
                ensureConnected()
                return
            }
            upstreamIssue.value?.let {
                _notice.value = it
                return
            }
        } else if (connectionState.value != LMStudioBleClient.ConnectionStatus.READY) {
            // Kick off background reconnect gently without blocking Temp Chat from sending immediately.
            ensureConnected()
        }

        onAccepted()

        val previousJob = activeTurnJob
        val generationId = ++turnGenerationId
        cancelInFlightGeneration()
        _isRunningTurn.value = true

        while (_messages.isNotEmpty() && _messages.last().isError) {
            _messages.removeAt(_messages.size - 1)
        }

        if (attachment?.image != null) {
            pendingImage = attachment.image
        }

        val promptContent = when {
            attachment?.textSnippet != null -> {
                if (trimmed.isNotEmpty()) "[Attached file: ${attachment.name}]\n${attachment.textSnippet}\n\n$trimmed"
                else "[Attached file: ${attachment.name}]\n${attachment.textSnippet}"
            }
            trimmed.isNotEmpty() -> trimmed
            attachment?.isImage == true -> "What is in this image?"
            else -> trimmed
        }

        val displayContent = if (trimmed.isNotEmpty()) trimmed else {
            if (attachment?.isImage == true) "Shared an image" else "Attached ${attachment?.name ?: "file"}"
        }

        _messages.add(ChatMessage(content = displayContent, isAssistant = false, attachment = attachment))

        activeTurnJob = viewModelScope.launch {
            runCatching { previousJob?.join() }
            if (generationId != turnGenerationId) return@launch

            turnWorkerContext = if (isTemp || isLocal) "" else withContext(Dispatchers.IO) {
                runCatching { workerBridge.contextForTurn() }.getOrDefault("")
            }
            if (generationId != turnGenerationId) return@launch

            var chatId = if (isTemp) "__temp__" else _currentChatId.value
            if (!isTemp && chatId == null) {
                val created = transport.createChat(effectiveToken!!, title = null)
                if (created == null) {
                    _messages.add(
                        ChatMessage(
                            content = "Could not create a new chat.",
                            isAssistant = true,
                            isError = true
                        )
                    )
                    if (generationId == turnGenerationId) _isRunningTurn.value = false
                    return@launch
                }
                chatId = created.id
                _currentChatId.value = chatId
                refreshChatList()
            }
            if (generationId != turnGenerationId) return@launch

            val history = buildConversationHistory()
            if (promptContent != displayContent && history.isNotEmpty()) {
                val lastIdx = history.lastIndex
                if (history[lastIdx].role == "user") {
                    history[lastIdx] = history[lastIdx].copy(content = promptContent)
                }
            }
            if (assistantMode) {
                while (history.size > 6) history.removeAt(0)
            }

            runTurnWithTools(history, effectiveToken, chatId ?: "__temp__", generationId)
        }
    }

    fun regenerateLastResponse() {
        if (isGenerating.value) return
        val isTemp = _isTempChat.value
        val isLocal = transport === localClient
        val effectiveToken = if (isLocal) (authToken ?: "__local__") else authToken
        val chatId = if (isTemp) "__temp__" else (_currentChatId.value ?: return)

        if (!isTemp) {
            if (effectiveToken == null) return
            if (isLocal) {
                if (!localClient.hasInstallableOrLoadedModel()) {
                    _notice.value = "No local model installed. Open Settings to download or select one."
                    return
                }
            } else if (connectionState.value != LMStudioBleClient.ConnectionStatus.READY) {
                _notice.value = "Not connected. Reconnecting…"
                ensureConnected()
                return
            }
            upstreamIssue.value?.let {
                _notice.value = it
                return
            }
        }

        val previousJob = activeTurnJob
        val generationId = ++turnGenerationId
        cancelInFlightGeneration()
        _isRunningTurn.value = true

        activeTurnJob = viewModelScope.launch {
            runCatching { previousJob?.join() }
            if (generationId != turnGenerationId) return@launch

            while (_messages.isNotEmpty() && (_messages.last().isAssistant || _messages.last().isError)) {
                _messages.removeAt(_messages.size - 1)
            }
            for (i in _messages.indices.reversed()) {
                val msg = _messages[i]
                if (msg.isAssistant) break
                if (msg.isRead) _messages[i] = msg.copy(isRead = false)
            }
            if (_messages.none { !it.isAssistant }) {
                if (generationId == turnGenerationId) _isRunningTurn.value = false
                return@launch
            }
            val history = buildConversationHistory()

            runTurnWithTools(history, effectiveToken, chatId, generationId)
        }
    }

    private fun cancelInFlightGeneration() {
        activeTurnJob?.cancel()
        activeTurnJob = null
        _directGenerating.value = false
        _directReasoning.value = ""
        _currentTurnOutputStarted.value = false
        _isTypingNextBubble.value = false
        awaitingNewBubbleAfterBreak = false
        breakFilter.clear()
        if (usingHttpTempFallback) {
            usingHttpTempFallback = false
            httpClient.cancelGeneration()
        }
        if (usingLocalTempFallback) {
            usingLocalTempFallback = false
            localClient.cancelGeneration()
        }
        transport.cancelGeneration()
    }

    fun cancel() {
        ++turnGenerationId
        cancelInFlightGeneration()
        _isRunningTurn.value = false
    }

    /**
     * Executes a turn and services any phone-side device tools (`<timer>`, `<alarm>`,
     * `<clipboard_copy>`, `<calendar>`, etc.).
     *
     * When `isTempChat == true` and the active bridge cannot be contacted, falls back seamlessly
     * to on-device `WorkerChat` / `DirectDeepSeekClient` (or `httpClient` if signed in over internet),
     * because Temp Chats never persist history, never read/write memory, and never run server shell code.
     */
    private suspend fun runTurnWithTools(
        history: MutableList<BleProtocol.ChatMessagePayload>,
        token: String?,
        chatId: String,
        generationId: Long,
    ) {
        var promptText = history.lastOrNull()?.content.orEmpty()
        var rounds = 0
        _isRunningTurn.value = true
        _currentTurnOutputStarted.value = false
        _directReasoning.value = ""
        transport.resetReasoning()
        httpClient.resetReasoning()
        toolFilter = ToolDirectiveFilter()
        breakFilter.clear()
        awaitingNewBubbleAfterBreak = false
        _isTypingNextBubble.value = false
        activeTurnModelLabel = "ShallowSeek"

        try {
            val seenToolCalls = mutableSetOf<Pair<String, String>>()
            val maxRounds = if (transport === localClient) 3 else 5
            while (rounds < maxRounds) {
                val isTemp = _isTempChat.value
                val targetIsLocal = transport === localClient
                val peerOpt = selectedRemoteModelOption.value
                val isPeerSelectedReady = transport === bleClient &&
                    token != null &&
                    _authState.value == AuthState.SIGNED_IN &&
                    selectedRemoteRouteId.value.startsWith("peer:") &&
                    peerOpt?.provider == "peer_ble" &&
                    peerOpt.available &&
                    _workerLinkedSameAccount.value
                val bridgeReady = when {
                    targetIsLocal -> localClient.hasInstallableOrLoadedModel()
                    else -> token != null &&
                        connectionState.value == LMStudioBleClient.ConnectionStatus.READY &&
                        (upstreamOnlineFlow.value != false || isPeerSelectedReady)
                }

                rounds++
                if (!isTemp || bridgeReady) {
                    val sent = dispatchPromptToTransport(
                        targetTransport = transport,
                        promptText = promptText,
                        history = history,
                        token = token ?: "",
                        chatId = chatId,
                    )
                    if (!sent) break
                    awaitTransportGeneration(transport)
                } else {
                    val ranOffline = runBridgeFreeTempRound(promptText = promptText, history = history, token = token)
                    if (!ranOffline) break
                }

                val filter = toolFilter ?: return
                val tail = filter.finish()
                val tailSegments = mutableListOf<StreamSegment>()
                if (tail.isNotEmpty()) {
                    tailSegments.addAll(breakFilter.feed(tail))
                }
                tailSegments.addAll(breakFilter.finish())
                if (tailSegments.isNotEmpty()) {
                    appendBreakSegments(tailSegments)
                }

                val serverNotes = filter.values("server_note").filter { it.isNotBlank() }
                val requests = filter.requests().filter { (tag, _) ->
                    tag !in SERVER_MEMORY_TAGS && tag != "server_note"
                }
                if (requests.isEmpty()) {
                    _isTypingNextBubble.value = false
                    awaitingNewBubbleAfterBreak = false
                    break
                }

                if (rounds > 1 && requests.all { it in seenToolCalls }) {
                    _isTypingNextBubble.value = false
                    awaitingNewBubbleAfterBreak = false
                    break
                }
                seenToolCalls.addAll(requests)

                val assistantTurnContent = filter.rawText.ifBlank { filter.visibleText }
                filter.clear()

                // Prepare a new assistant bubble (with its own thinking trace) for the next tool round
                // if this round already produced an assistant bubble. If this round only emitted thinking + tool tag,
                // keep the thinking visible while the tool executes so the next round's answer inherits it.
                val lastMsg = _messages.lastOrNull()
                if (lastMsg != null && lastMsg.isAssistant && !lastMsg.isError && lastMsg.content.isNotBlank()) {
                    _messages[_messages.size - 1] = lastMsg.copy(content = lastMsg.content.trimEnd())
                    awaitingNewBubbleAfterBreak = true
                    _isTypingNextBubble.value = true
                    _directReasoning.value = ""
                    transport.resetReasoning()
                    httpClient.resetReasoning()
                }

                val outputs = executePhoneToolRequests(requests, isTemp = isTemp)
                val combinedOutputs = buildList {
                    if (serverNotes.isNotEmpty()) {
                        add("<tool-output>\n[Prior server / other-device results]:\n" + serverNotes.joinToString("\n\n") + "\n</tool-output>")
                    }
                    addAll(outputs)
                }
                history.add(BleProtocol.ChatMessagePayload(role = "assistant", content = assistantTurnContent))
                promptText = combinedOutputs.joinToString("\n\n") +
                    "\n\nContinue answering using this data. Do not request the same data again."
                history.add(BleProtocol.ChatMessagePayload(role = "user", content = promptText))
                toolFilter = ToolDirectiveFilter()
            }

            // If the turn completed without creating any assistant bubble (e.g. model emitted only thinking
            // or left the user on read in texting mode), only show a retry card outside intentional blank mode.
            val isTexting = settingsRepo.getTextingMode()
            val sawExplicitNoReply = toolFilter?.hasNoReply() == true
            val finalLast = _messages.lastOrNull()
            if (finalLast == null || !finalLast.isAssistant) {
                val leftoverReasoning = thinking.value.trim()
                if (leftoverReasoning.isNotEmpty() && !isTexting && !sawExplicitNoReply) {
                    _messages.add(
                        ChatMessage(
                            content = "(Tool or response did not complete — tap Regenerate to retry.)",
                            isAssistant = true,
                            reasoning = leftoverReasoning,
                            modelLabel = activeTurnModelLabel,
                        )
                    )
                }
            }
        } catch (ce: CancellationException) {
            throw ce
        } finally {
            if (generationId == turnGenerationId) {
                val wasTemp = _isTempChat.value
                usingHttpTempFallback = false
                usingLocalTempFallback = false
                _isRunningTurn.value = false
                _currentTurnOutputStarted.value = false
                _directGenerating.value = false
                _directReasoning.value = ""
                transport.resetReasoning()
                httpClient.resetReasoning()
                localClient.resetReasoning()
                _isTypingNextBubble.value = false
                awaitingNewBubbleAfterBreak = false
                toolFilter = null
                if (!wasTemp && (_authState.value == AuthState.SIGNED_IN || transport === localClient)) {
                    refreshChatList()
                }
            }
        }
    }

    /**
     * Runs one Temp Chat round when the active bridge cannot be contacted:
     * 1. If the phone has a DeepSeek API key in Settings OR `com.yilai.ai.worker` holds a key,
     *    executes directly on the phone (`WorkerChat` first, `DirectDeepSeekClient` fallback).
     * 2. Otherwise, if signed in and BLE is disconnected, tries the `/ai` HTTPS service if reachable.
     * 3. Otherwise, calls `WorkerChat` / surfaces a clear, actionable prompt to set an API key in Settings.
     */
    private suspend fun runBridgeFreeTempRound(
        promptText: String,
        history: List<BleProtocol.ChatMessagePayload>,
        token: String?,
    ): Boolean {
        val isTexting = settingsRepo.getTextingMode()
        val userKey = settingsRepo.getDeepSeekKey()?.trim()?.takeIf { it.isNotEmpty() }
        val workerStatus = withContext(Dispatchers.IO) { workerChat.status() }
        val hasOnDeviceKey = userKey != null || workerStatus?.hasKey == true

        // If no key is stored on the phone yet, try the internet /ai endpoint for Temp Chat if signed in.
        if (!hasOnDeviceKey && token != null && transport !== httpClient && isHttpAiReachable()) {
            usingHttpTempFallback = true
            showLocalBanner("Bridge offline — answering Temp Chat via internet service")
            val sent = dispatchPromptToTransport(
                targetTransport = httpClient,
                promptText = promptText,
                history = history,
                token = token,
                chatId = "__temp__",
            )
            if (sent) {
                awaitTransportGeneration(httpClient)
                usingHttpTempFallback = false
                return true
            }
            usingHttpTempFallback = false
        }

        // Direct on-device execution (WorkerChat or DirectDeepSeekClient) — zero server / bridge dependency!
        val currentImage = pendingImage
        val preparedMessages = buildDirectTempMessages(
            history = history,
            textingMode = isTexting,
            attachedImage = currentImage,
        )
        val thinkingMode = if (assistantMode) "off" else "low"
        val effectiveModel = if (currentImage != null) VISION_MODEL else EXPERT_MODEL

        _directReasoning.value = ""
        _directGenerating.value = true
        showLocalBanner("Temp Chat · Direct mode (bridge offline)", seconds = 4)

        val relayReq = BleProtocol.RelayRequest(
            requestId = UUID.randomUUID().toString(),
            model = effectiveModel,
            messages = preparedMessages,
            temperature = 0.7,
            maxTokens = null,
            thinking = thinkingMode,
            apiKey = userKey,
            allowBlank = isTexting,
        )

        val streamedChars = StringBuilder()
        var workerFailedMessage: String? = null
        var directStarted = false

        if (workerStatus != null) {
            if (currentImage != null) pendingImage = null
            val workerOutcome = workerChat.run(
                request = relayReq,
                apiKey = userKey,
                onText = { piece ->
                    streamedChars.append(piece)
                    viewModelScope.launch { consumeIncomingToken(piece) }
                },
                onReasoning = { piece ->
                    _directReasoning.value += piece
                },
                onOutputStarted = {
                    if (!directStarted) {
                        directStarted = true
                        viewModelScope.launch(Dispatchers.Main.immediate) {
                            markCurrentUserMessagesRead()
                        }
                    }
                },
            )
            when (workerOutcome) {
                is WorkerChat.Outcome.Done -> {
                    // Drain any queued token coroutines before finishing round.
                    delay(120.milliseconds)
                    _directGenerating.value = false
                    if (streamedChars.isBlank()) {
                        if (isTexting || toolFilter?.hasNoReply() == true) {
                            markCurrentUserMessagesRead()
                            return true
                        }
                        appendErrorCard("The model returned no text. Please try again.")
                        return false
                    }
                    return true
                }
                is WorkerChat.Outcome.Failed -> {
                    workerFailedMessage = workerOutcome.message
                }
            }
        }

        // Fallback to DirectDeepSeekClient if the user entered a DeepSeek API key in Settings.
        if (userKey != null && streamedChars.isEmpty()) {
            if (currentImage != null) pendingImage = null
            val directOutcome = DirectDeepSeekClient.stream(
                apiKey = userKey,
                model = effectiveModel,
                messages = preparedMessages,
                temperature = 0.7,
                thinking = thinkingMode,
                onText = { piece ->
                    streamedChars.append(piece)
                    consumeIncomingToken(piece)
                },
                onReasoning = { piece ->
                    _directReasoning.value += piece
                },
                onOutputStarted = {
                    if (!directStarted) {
                        directStarted = true
                        viewModelScope.launch(Dispatchers.Main.immediate) {
                            markCurrentUserMessagesRead()
                        }
                    }
                },
            )
            _directGenerating.value = false
            return when (directOutcome) {
                is DirectDeepSeekClient.Outcome.Done -> {
                    if (streamedChars.isBlank()) {
                        if (isTexting || toolFilter?.hasNoReply() == true) {
                            markCurrentUserMessagesRead()
                            true
                        } else {
                            appendErrorCard("The model returned no text. Please try again.")
                            false
                        }
                    } else true
                }
                is DirectDeepSeekClient.Outcome.Failed -> {
                    appendErrorCard(directOutcome.message)
                    false
                }
            }
        }

        _directGenerating.value = false
        if (!hasOnDeviceKey &&
            settingsRepo.localTempFallback.first() &&
            localClient.hasInstallableOrLoadedModel()
        ) {
            usingLocalTempFallback = true
            showLocalBanner("Offline — answering Temp Chat via local model", seconds = 4)
            val sentLocal = dispatchPromptToTransport(
                targetTransport = localClient,
                promptText = promptText,
                history = history,
                token = token ?: "",
                chatId = "__temp__",
            )
            if (sentLocal) {
                awaitTransportGeneration(localClient)
                usingLocalTempFallback = false
                return true
            }
            usingLocalTempFallback = false
        }

        val friendly = if (!hasOnDeviceKey) {
            "The bridge cannot be contacted, and no DeepSeek API key is saved. " +
                "Add your DeepSeek API key " +
                "to use temporary Chat anytime."
        } else {
            workerFailedMessage ?: "Could not reach upstream server. Check your phone's internet connection or API key."
        }
        appendErrorCard(friendly)
        return false
    }

    private suspend fun isHttpAiReachable(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val base = AppUpdater.normalizeBaseUrl(settingsRepo.updateBaseUrl.first())
            val conn = (URL("$base/ai/health").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 2_500
                readTimeout = 2_500
            }
            try {
                conn.responseCode in 200..299
            } finally {
                conn.disconnect()
            }
        }.getOrDefault(false)
    }

    private fun buildDirectTempMessages(
        history: List<BleProtocol.ChatMessagePayload>,
        textingMode: Boolean,
        attachedImage: CapturedImage? = null,
    ): List<BleProtocol.ChatMessagePayload> {
        val systemParts = mutableListOf(
            "You are ShallowSeek, a helpful and intelligent AI assistant.",
            "Always answer in the language the user wrote in; keep tool tags in English.",
        )
        if (textingMode) {
            systemParts.add(
                "TEXTING MODE (ACTIVE): Split your reply into natural short conversational messages " +
                    "separated by <break> (typically 2 to 4 bubbles per turn). " +
                    "The user may send multiple messages in a row without waiting. " +
                    "You do NOT have to reply to every message: if the user appears unfinished " +
                    "(e.g. \"waitwait i have a idea\", \"hold on\") OR you purposely want to leave them on read " +
                    "with no reply bubble, output ONLY `<no_reply/>` and nothing else. Never mention <break> or <no_reply/>."
            )
        }
        val ctx = getApplication<Application>()
        val stores = AppUpdater.detectStores(ctx)
        val caps = DeviceTools.localCapabilities(ctx)
        val tagList = caps.sorted().joinToString(", ") { "<$it>" }
        val storeLines = buildString {
            appendLine("COMPANION & STORE STATUS ON THIS PHONE:")
            appendLine("- AI Worker installed: ${stores.hasWorker} (holds REQUEST_INSTALL_PACKAGES, READ/SEND_SMS, READ_CALL_LOG, QUERY_ALL_PACKAGES apps_list/open_app, READ_MEDIA_IMAGES, WRITE_SETTINGS, CALL_PHONE, ANSWER_PHONE_CALLS)")
            appendLine("- Full App Store installed: ${stores.hasAppStore}, App Store Lite installed: ${stores.hasAppStoreLite}, Google Play Store installed: ${stores.hasPlayStore}")
            if (!stores.hasWorker) {
                appendLine("- IMPORTANT: If the user asks for SMS reading, call logs, listing/opening arbitrary apps, background photo browsing, changing system brightness/timeout/auto-rotate, or in-app APK updates, do NOT pretend you can access them directly. Explain clearly that those permissions live in the AI Worker app (to keep ShallowSeek Play-Store-safe), and offer:")
                when {
                    stores.hasAppStore -> appendLine("  * Open App Store (<open_appstore>full</open_appstore>) so they can download AI Worker.")
                    stores.hasAppStoreLite -> appendLine("  * Open App Store Lite (<open_appstore>lite</open_appstore>) to install full App Store, OR save AppStore.apk to Downloads (<download_appstore/>).")
                    else -> appendLine("  * Download AppStore.apk into their Downloads folder (<download_appstore/>) so they can open Files, install App Store, and then install AI Worker (or <open_appstore>play</open_appstore> for ShallowSeek Play Store updates).")
                }
            }
        }
        systemParts.add(
            storeLines + "\nPHONE DATA & ASSISTANT ACTIONS (executed on the user's Android phone): $tagList\n" +
                "Emit a tag on its own line when needed; the phone runs it and supplies <tool-output>...</tool-output>. " +
                "NEVER write <tool-output> tags yourself — only emit the action tag and wait for the result:\n" +
                "- <timer>duration | optional label</timer> (e.g. <timer>5m | Pasta</timer> or <timer>300</timer>)\n" +
                "- <alarm>HH:MM | optional label</alarm> (e.g. <alarm>07:30 | Wake up</alarm>)\n" +
                "- <clipboard_copy>exact text to copy</clipboard_copy> (copies text to the user's phone clipboard)\n" +
                "- <calendar>today|tomorrow|week</calendar> or <calendar_add>YYYY-MM-DD HH:MM | duration_min | title</calendar_add>\n" +
                "- <dial>number_or_contact_name</dial>, <sms_send>recipient | message</sms_send>, <email_send>to | subject | body</email_send>\n" +
                "- <maps>place or address</maps>, <web_search>query or https://url</web_search>\n" +
                "- <camera>back or front | what to capture</camera> (takes a photo and attaches it visually via vision model), " +
                "<screen>what to look for</screen> (captures phone screen for visual inspection)\n" +
                "- <flashlight>on|off|toggle|status|on for 10s|on 1s, off 0.2s, repeat 10|sos|strobe|stop</flashlight>\n" +
                "- <vibrate>500ms|2s|on 1s, off 0.2s, repeat 5|sos|pulse|double|heartbeat|stop</vibrate>\n" +
                "- <notify>Title | Body</notify> or <notify>every 5s for 30s | random</notify> or <notify>stop</notify>\n" +
                "- <device_cmd action=\"...\" value=\"...\"/> (hardware & Worker actions)\n" +
                "- <app_open>settings|wifi|bluetooth|camera|clock|calculator|calendar|messages|maps|browser or app name (via Worker)</app_open>\n" +
                "- <location>current</location>, <contacts>name</contacts>, <health>steps</health>" +
                (if (stores.hasWorker) ", <sms>recent</sms>, <calls>recent</calls>, <photos>recent</photos>" else "") + "\n" +
                "- <update_check/>, <update_start/>, <open_appstore>full|lite|play</open_appstore>, <download_appstore/>, <open_files/>\n" +
                "Note: This is a Temp Chat — chat history is not saved, long-term memory is off, and server code execution is disabled."
        )
        val out = mutableListOf(
            BleProtocol.ChatMessagePayload(role = "system", content = systemParts.joinToString("\n\n"))
        )
        if (attachedImage != null && history.isNotEmpty()) {
            val lastUserIdx = history.indexOfLast { it.role.equals("user", ignoreCase = true) }
            history.forEachIndexed { idx, msg ->
                if (idx == lastUserIdx) {
                    out.add(
                        msg.copy(
                            imageBase64 = attachedImage.base64,
                            imageMediaType = attachedImage.mediaType,
                        )
                    )
                } else {
                    out.add(msg)
                }
            }
        } else {
            out.addAll(history)
        }
        return out
    }

    private suspend fun executePhoneToolRequests(
        requests: List<Pair<String, String>>,
        isTemp: Boolean,
    ): List<String> {
        val outputs = mutableListOf<String>()
        for ((tag, argument) in requests) {
            if (tag == "worker") {
                if (isTemp) {
                    outputs.add("<tool-output>Worker context items are disabled in Temp Chat.</tool-output>")
                    continue
                }
                val item = withContext(Dispatchers.IO) {
                    runCatching { workerBridge.fetch(argument.trim()) }.getOrNull()
                }
                outputs.add(
                    if (item == null) "<tool-output>No worker item '${argument.trim()}' is available.</tool-output>"
                    else "<tool-output>${item.label}\n${item.text.take(8_000)}</tool-output>"
                )
                continue
            }
            if (tag == "camera" || tag == "screen") {
                val permission = DeviceTools.requiredPermission(getApplication(), tag)
                if (permission != null && !DeviceTools.isGranted(getApplication(), permission)) {
                    val granted = permissionRequester?.invoke(permission) ?: false
                    if (!granted) {
                        outputs.add("<tool-output>${DeviceTools.labelFor(tag)}: the user declined access</tool-output>")
                        continue
                    }
                }
                val captured = captureFor(tag, argument)
                if (captured == null) {
                    outputs.add(
                        "<tool-output>${DeviceTools.labelFor(tag)}: nothing was captured " +
                            "(the user cancelled, access was declined, or the camera could not open)</tool-output>"
                    )
                } else {
                    pendingImage = captured
                    showLocalBanner("Used ${DeviceTools.labelFor(tag)} for this answer")
                    outputs.add(
                        "<tool-output>Attached a ${if (tag == "camera") "photo" else "screen capture"} " +
                            "(${captured.width}x${captured.height}, ${captured.byteCount / 1024} KB).</tool-output>"
                    )
                }
                continue
            }
            val permission = DeviceTools.requiredPermissionForRequest(getApplication(), tag, argument)
            if (permission != null && !DeviceTools.isGranted(getApplication(), permission)) {
                val granted = permissionRequester?.invoke(permission) ?: false
                if (!granted) {
                    outputs.add("<tool-output>${DeviceTools.labelFor(tag)}: the user declined access</tool-output>")
                    continue
                }
            }
            val result = DeviceTools.run(getApplication(), tag, argument)
            result.permissionLabel?.let { showLocalBanner("Used $it for this answer") }
            outputs.add("<tool-output>${result.text}</tool-output>")
        }
        return outputs
    }

    private suspend fun dispatchPromptToTransport(
        targetTransport: AiTransport,
        promptText: String,
        history: List<BleProtocol.ChatMessagePayload>,
        token: String,
        chatId: String,
    ): Boolean {
        val isTemp = _isTempChat.value
        val memoryOn = !isTemp && settingsRepo.memoryEnabled.first()
        val isTexting = settingsRepo.getTextingMode()
        val userKey = settingsRepo.getDeepSeekKey()?.trim()?.takeIf { it.isNotEmpty() }

        val selectedRouteId = selectedRemoteRouteId.value
        val usePeerRoute = targetTransport !== localClient && selectedRouteId.startsWith("peer:")
        val peerOpt = if (usePeerRoute) selectedRemoteModelOption.value else null

        if (usePeerRoute) {
            if (_authState.value != AuthState.SIGNED_IN || token.isBlank()) {
                appendErrorCard("Sign in to your account to run inference on another device.")
                return false
            }
            if (!_workerLinkedSameAccount.value) {
                appendErrorCard("AI Worker must be installed and signed into the same account on both devices.")
                return false
            }
            if (peerOpt == null || !peerOpt.available) {
                appendErrorCard("The selected peer device is offline or not connected over Bluetooth. Switch models or reconnect.")
                return false
            }
        }

        val chosenModel = when {
            usePeerRoute && peerOpt != null -> peerOpt.model
            pendingImage != null -> VISION_MODEL
            else -> EXPERT_MODEL
        }
        val chosenProvider = if (usePeerRoute) "peer_ble" else EXPERT_PROVIDER
        val chosenPeerId = if (usePeerRoute) peerOpt?.peerDeviceId else null

        activeTurnModelLabel = when {
            targetTransport === localClient -> localClient.activeModelLabel()
            usePeerRoute && peerOpt != null -> "${peerOpt.peerDeviceName ?: "Peer"} · ${peerOpt.displayName}"
            else -> "ShallowSeek"
        }

        val sent = targetTransport.sendPrompt(
            prompt = promptText,
            model = chosenModel,
            provider = chosenProvider,
            messages = history,
            token = token,
            chatId = chatId,
            memoryEnabled = memoryOn,
            thinkingLevel = if (assistantMode) "off" else "low",
            imageBase64 = pendingImage?.base64,
            imageMediaType = pendingImage?.mediaType,
            imageLabel = pendingImage?.label,
            apiKey = userKey,
            context = if (isTemp) null else turnWorkerContext.takeIf { it.isNotBlank() },
            tempChat = isTemp,
            textingMode = isTexting,
            peerDeviceId = chosenPeerId,
            hasWorker = _workerLinkedSameAccount.value,
        )
        if (sent) pendingImage = null
        if (!sent && !isTemp) {
            if (targetTransport === localClient) {
                appendErrorCard("No local model installed or ready. Open Settings to download or select one.")
            } else {
                appendErrorCard("Connection was lost before message could send.")
            }
        }
        return sent
    }


    private suspend fun captureFor(tag: String, argument: String): CapturedImage? = try {
        when (tag) {
            "camera" -> imageCaptureRequester?.invoke(argument)
            "screen" -> screenCaptureRequester?.invoke()
            else -> null
        }
    } catch (t: Throwable) {
        android.util.Log.w("ToolLoop", "capture $tag failed", t)
        null
    }

    private suspend fun awaitTransportGeneration(targetTransport: AiTransport, timeoutMs: Long = 180_000) {
        val start = System.currentTimeMillis()
        while (!targetTransport.isGenerating.value &&
            targetTransport.pendingTokenCount.value == 0 &&
            System.currentTimeMillis() - start < 4_000
        ) {
            delay(30.milliseconds)
        }
        while ((targetTransport.isGenerating.value ||
                targetTransport.pendingTokenCount.value > 0 ||
                _isProcessingStream.value) &&
            System.currentTimeMillis() - start < timeoutMs
        ) {
            delay(40.milliseconds)
        }
        // Final main-thread yield so any pending Main.immediate dispatch completes
        yield()
    }

    // Local LLM controls & Hugging Face model management

    fun getCachedTransport(): String = settingsRepo.getCachedTransport()

    fun onTrimMemory(level: Int) {
        localEngine.onTrimMemory(level)
    }

    fun getDeviceRamProfile(): DeviceRamProfile = modelStore.getDeviceRamProfile()

    fun getLocalFreeStorageBytes(): Long = modelStore.getUsableFreeBytes()

    fun enterLocalMode() {
        cancel()
        _guestTempMode.value = false
        _isTempChat.value = false
        _currentChatId.value = null
        _messages.clear()
        viewModelScope.launch {
            settingsRepo.setTransport("local")
            if (!localClient.hasInstallableOrLoadedModel()) {
                _notice.value = "No local model installed. Open Settings to download or import one."
            }
        }
    }

    fun exitLocalModeToLogin(nextTransport: String = "http") {
        cancel()
        _isTempChat.value = false
        _currentChatId.value = null
        _messages.clear()
        viewModelScope.launch {
            settingsRepo.setTransport(nextTransport)
        }
    }

    fun openLocalModelsSheet() {
        modelStore.notifyFilesChanged()
        _crashedLocalModelId.value = modelStore.getCrashedLoadModelId()
        _showLocalModelsSheet.value = true
    }

    fun closeLocalModelsSheet() {
        _showLocalModelsSheet.value = false
    }

    fun notifyLocalModelsManagedInSettings() {
        _notice.value = "Download, switch, or delete local models in Settings."
    }

    fun selectAndLoadLocalModel(spec: LocalModelSpec) {
        viewModelScope.launch {
            settingsRepo.setLocalModelId(spec.id)
            if (transport === localClient) {
                localClient.reloadIfConfigChanged()
            } else {
                _notice.value = "Selected ${spec.displayName} for Local (On-Device) mode."
            }
        }
    }

    sealed interface ModelInputOutcome {
        data class DownloadStarted(val spec: LocalModelSpec) : ModelInputOutcome
        data class RepoBrowsed(val repoId: String, val models: List<LocalModelSpec>) : ModelInputOutcome
        data class Error(val message: String) : ModelInputOutcome
    }

    suspend fun submitModelUrlOrRepo(rawInput: String): ModelInputOutcome {
        val base = LocalModelCatalog.normalizeHfBaseUrl(settingsRepo.hfBaseUrl.first())
        return when (val parsed = LocalModelCatalog.parseModelInput(rawInput, base)) {
            is ParsedModelInput.Invalid -> ModelInputOutcome.Error(parsed.reason)
            is ParsedModelInput.HfRepo -> {
                browseHfRepo(parsed.repoId, parsed.revision).fold(
                    onSuccess = { list -> ModelInputOutcome.RepoBrowsed(parsed.repoId, list) },
                    onFailure = { err -> ModelInputOutcome.Error(err.message ?: "Repo check failed.") },
                )
            }
            is ParsedModelInput.DirectFile -> {
                val matched = modelStore.upsertOrMatchSpec(parsed.spec)
                startModelDownload(matched)
                ModelInputOutcome.DownloadStarted(matched)
            }
        }
    }

    fun unloadLocalModel() {
        viewModelScope.launch { localEngine.unloadModel() }
    }

    fun retryAfterCrashSentinel() {
        localClient.forceSafeRetryAfterCrash()
        _crashedLocalModelId.value = null
    }

    fun dismissCrashSentinel() {
        modelStore.clearCrashSentinel()
        _crashedLocalModelId.value = null
    }

    fun startModelDownload(spec: LocalModelSpec, bypassMeteredPrompt: Boolean = false) {
        val app = getApplication<Application>()
        val existingBytes = modelStore.partFileFor(spec).takeIf { it.isFile }?.length() ?: 0L
        if (!DownloadValidator.hasEnoughStorage(modelStore.getUsableFreeBytes(), spec.expectedBytes, existingBytes)) {
            _notice.value = "Not enough free space (need model size + 512 MB spare)."
            return
        }

        val cm = app.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        val isMetered = cm?.isActiveNetworkMetered == true
        if (isMetered && !bypassMeteredPrompt) {
            _pendingMeteredDownloadSpec.value = spec
            return
        }

        viewModelScope.launch {
            val base = LocalModelCatalog.normalizeHfBaseUrl(settingsRepo.hfBaseUrl.first())
            val wifiOnly = if (bypassMeteredPrompt) false else settingsRepo.localWifiOnlyDownload.first()
            HfModelDownloadWorker.enqueueDownload(app, spec, base, wifiOnly = wifiOnly)
        }
    }

    fun dismissMeteredDownloadPrompt() {
        _pendingMeteredDownloadSpec.value = null
    }

    fun confirmMeteredDownload(downloadOverCellularNow: Boolean) {
        val spec = _pendingMeteredDownloadSpec.value ?: return
        _pendingMeteredDownloadSpec.value = null
        val app = getApplication<Application>()
        viewModelScope.launch {
            val base = LocalModelCatalog.normalizeHfBaseUrl(settingsRepo.hfBaseUrl.first())
            HfModelDownloadWorker.enqueueDownload(
                context = app,
                spec = spec,
                hfBaseUrl = base,
                wifiOnly = !downloadOverCellularNow,
            )
        }
    }

    fun pauseModelDownload(modelId: String) {
        HfModelDownloadWorker.pauseDownload(getApplication(), modelId)
    }

    fun cancelAndDeletePartialDownload(modelId: String) {
        HfModelDownloadWorker.pauseDownload(getApplication(), modelId)
        modelStore.deletePartialDownload(modelId)
    }

    fun deleteDownloadedModel(modelId: String) {
        viewModelScope.launch {
            HfModelDownloadWorker.pauseDownload(getApplication(), modelId)
            if (localEngine.activeModelId() == modelId && isGenerating.value) {
                cancel()
            }
            val wasSelected = settingsRepo.localModelId.first() == modelId
            modelStore.deleteModelFiles(modelId) { id ->
                if (localEngine.activeModelId() == id) {
                    localEngine.unloadModel()
                }
            }
            if (wasSelected) {
                val nextInstalled = modelStore.buildEntries()
                    .firstOrNull { it.status == com.yilai.ai.data.local.ModelInstallStatus.INSTALLED }
                    ?.spec?.id
                    .orEmpty()
                settingsRepo.setLocalModelId(nextInstalled)
                if (transport === localClient && nextInstalled.isNotEmpty()) {
                    localClient.reloadIfConfigChanged()
                }
            }
            localClient.fetchAvailableModels()
        }
    }

    fun importLocalModelUri(uri: Uri, onComplete: (Result<LocalModelSpec>) -> Unit) {
        viewModelScope.launch {
            val res = modelStore.importModelFromUri(uri)
            res.onSuccess { spec ->
                settingsRepo.setLocalModelId(spec.id)
                localClient.fetchAvailableModels()
                if (transport === localClient) {
                    localClient.reloadIfConfigChanged()
                }
            }
            onComplete(res)
        }
    }

    suspend fun browseHfRepo(repoInput: String, revision: String = "main"): Result<List<LocalModelSpec>> {
        val base = LocalModelCatalog.normalizeHfBaseUrl(settingsRepo.hfBaseUrl.first())
        val token = settingsRepo.hfToken.first().trim().takeIf { it.isNotEmpty() }
        val res = modelStore.fetchHfRepoModels(repoInput, revision, base, token)
        res.onSuccess { list ->
            modelStore.addDiscoveredSpecs(list)
        }
        return res
    }

    fun setLocalBackendPref(pref: LocalBackendPref) {
        viewModelScope.launch {
            settingsRepo.setLocalBackendPref(pref.prefValue)
            if (transport === localClient && localEngine.activeModelId() != null) {
                localEngine.unloadModel()
                localClient.reloadIfConfigChanged()
            }
        }
    }

    fun setLocalMaxContextTokens(tokens: Int) {
        viewModelScope.launch {
            settingsRepo.setLocalMaxContextTokens(tokens)
            if (transport === localClient && localEngine.activeModelId() != null) {
                localEngine.unloadModel()
                localClient.reloadIfConfigChanged()
            }
        }
    }

    fun setLocalThinkingEnabled(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setLocalThinkingEnabled(enabled) }
    }

    fun setLocalToolsMode(mode: LocalToolsMode) {
        viewModelScope.launch { settingsRepo.setLocalToolsMode(mode.prefValue) }
    }

    fun setLocalWifiOnlyDownload(wifiOnly: Boolean) {
        viewModelScope.launch { settingsRepo.setLocalWifiOnlyDownload(wifiOnly) }
    }

    fun setLocalTempFallback(enabled: Boolean) {
        viewModelScope.launch { settingsRepo.setLocalTempFallback(enabled) }
    }

    fun setHfBaseUrl(url: String) {
        viewModelScope.launch { settingsRepo.setHfBaseUrl(url) }
    }

    fun setHfToken(token: String) {
        viewModelScope.launch { settingsRepo.setHfToken(token) }
    }

    override fun onCleared() {
        permissionRequester = null
        imageCaptureRequester = null
        screenCaptureRequester = null
        bleClient.close()
        httpClient.close()
        localClient.close()
    }

    companion object {
        const val EXPERT_PROVIDER = "deepseek"
        const val EXPERT_MODEL = "deepseek-chat"
        const val VISION_MODEL = "deepseek-flash"

        private val SERVER_MEMORY_TAGS = setOf(
            "remember", "memory_edit", "edit_memory", "update_memory",
            "memory_delete", "delete_memory", "forget",
        )

        const val UPSTREAM_ISSUE =
            "There's an issue connecting to the upstream server. Messages will not send."

        val LAUNCH_GREETINGS = listOf(
            "How can I help you today?",
            "Where should we begin?",
            "What's on your mind?",
            "Ready when you are.",
            "What would you like to explore?",
            "Ask me anything.",
            "What are we working on today?",
            "Good to see you! How can I help?",
            "What can I do for you today?",
            "Got a question? Let's dive in.",
        )
    }
}
