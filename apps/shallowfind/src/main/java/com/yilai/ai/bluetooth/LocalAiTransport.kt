package com.yilai.ai.bluetooth

import android.content.Context
import android.util.Base64
import com.yilai.ai.data.DeviceTools
import com.yilai.ai.data.SettingsRepository
import com.yilai.ai.data.local.LocalBackendPref
import com.yilai.ai.data.local.LocalChatStore
import com.yilai.ai.data.local.LocalEngineState
import com.yilai.ai.data.local.LocalGenerateRequest
import com.yilai.ai.data.local.LocalInferenceRuntime
import com.yilai.ai.data.local.LocalLlmEngine
import com.yilai.ai.data.local.LocalLoadConfig
import com.yilai.ai.data.local.LocalModelSpec
import com.yilai.ai.data.local.LocalPromptBudgeter
import com.yilai.ai.data.local.LocalPromptTurn
import com.yilai.ai.data.local.LocalStreamEvent
import com.yilai.ai.data.local.LocalToolsMode
import com.yilai.ai.data.local.ModelInstallStatus
import com.yilai.ai.data.local.ModelStoreRepository
import com.yilai.ai.ui.ToolDirectiveFilter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger

/**
 * Offline on-device [AiTransport] powered by [LocalLlmEngine] (LiteRT-LM) and [LocalChatStore].
 *
 * Mirrors [HttpAiClient]'s streaming and `pendingTokenCount` backpressure contract so
 * [com.yilai.ai.ui.ChatViewModel], tool directives, `<break/>` bubbles, and thinking traces work
 * seamlessly without network or bridge connectivity.
 */
class LocalAiTransport(
    private val context: Context,
    private val settingsRepo: SettingsRepository,
    private val modelStore: ModelStoreRepository,
    private val localChatStore: LocalChatStore,
    private val engine: LocalLlmEngine,
    private val scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO),
) : AiTransport {

    private val _isGenerating = MutableStateFlow(false)
    override val isGenerating: StateFlow<Boolean> = _isGenerating.asStateFlow()

    private val pendingTokensAtomic = AtomicInteger(0)
    private val _pendingTokenCount = MutableStateFlow(0)
    override val pendingTokenCount: StateFlow<Int> = _pendingTokenCount.asStateFlow()

    private val _availableModels = MutableStateFlow<List<String>>(emptyList())
    override val availableModels: StateFlow<List<String>> = _availableModels.asStateFlow()

    private val _chatSummaries = MutableStateFlow<List<BleProtocol.ChatSummary>>(localChatStore.listChatSummaries())
    override val chatSummaries: StateFlow<List<BleProtocol.ChatSummary>> = _chatSummaries.asStateFlow()

    private val _streamedTokens = MutableSharedFlow<String>(extraBufferCapacity = 1024)
    override val streamedTokens: SharedFlow<String> = _streamedTokens.asSharedFlow()

    private val _reasoning = MutableStateFlow("")
    override val reasoning: StateFlow<String> = _reasoning.asStateFlow()

    private val _localBanner = MutableStateFlow<String?>(null)
    override val banner: StateFlow<String?> = combine(_localBanner, engine.lastNotice) { local, eng ->
        local ?: eng
    }.stateIn(scope, SharingStarted.Eagerly, null)

    override val usage: StateFlow<BleProtocol.UsageLimits?> = MutableStateFlow<BleProtocol.UsageLimits?>(null).asStateFlow()

    private val _serverError = MutableSharedFlow<String>(extraBufferCapacity = 16)
    override val serverError: SharedFlow<String> = _serverError.asSharedFlow()

    private val _sessionExpired = MutableSharedFlow<String>(extraBufferCapacity = 4)
    override val sessionExpired: SharedFlow<String> = _sessionExpired.asSharedFlow()

    private val _turnPersisted = MutableSharedFlow<String>(extraBufferCapacity = 16)
    override val turnPersisted: SharedFlow<String> = _turnPersisted.asSharedFlow()

    private val _outputStarted = MutableSharedFlow<Unit>(extraBufferCapacity = 16)
    override val outputStarted: SharedFlow<Unit> = _outputStarted.asSharedFlow()

    override val upstreamOnline: StateFlow<Boolean?> = MutableStateFlow<Boolean?>(true).asStateFlow()

    override val connectionState: StateFlow<LMStudioBleClient.ConnectionStatus> = combine(
        engine.state,
        modelStore.revisionTick,
        settingsRepo.localModelId,
    ) { engState, _, preferredId ->
        val crashModelId = modelStore.getCrashedLoadModelId()
        val targetSpec = resolveTargetSpec(preferredId)
        when (engState) {
            is LocalEngineState.Loaded -> LMStudioBleClient.ConnectionStatus.READY
            is LocalEngineState.Loading -> LMStudioBleClient.ConnectionStatus.CONNECTING
            is LocalEngineState.Error -> LMStudioBleClient.ConnectionStatus.ERROR
            is LocalEngineState.Unloaded -> {
                if (crashModelId != null && (targetSpec == null || crashModelId == targetSpec.id)) {
                    LMStudioBleClient.ConnectionStatus.ERROR
                } else {
                    LMStudioBleClient.ConnectionStatus.DISCONNECTED
                }
            }
        }
    }.stateIn(scope, SharingStarted.Eagerly, LMStudioBleClient.ConnectionStatus.DISCONNECTED)

    override val connectedDeviceName: StateFlow<String?> = combine(
        engine.state,
        modelStore.revisionTick,
        settingsRepo.localModelId,
    ) { engState, _, preferredId ->
        val crashModelId = modelStore.getCrashedLoadModelId()
        val targetSpec = resolveTargetSpec(preferredId)
        when (engState) {
            is LocalEngineState.Loaded -> "${engState.displayName} (${engState.backendUsed})"
            is LocalEngineState.Loading -> "Loading ${engState.displayName}..."
            is LocalEngineState.Error -> engState.message
            is LocalEngineState.Unloaded -> {
                if (crashModelId != null && (targetSpec == null || crashModelId == targetSpec.id)) {
                    "Crash sentinel: lower ctx or switch CPU"
                } else if (targetSpec != null) {
                    "${targetSpec.displayName} (Ready)"
                } else {
                    "No local model installed"
                }
            }
        }
    }.stateIn(scope, SharingStarted.Eagerly, null)

    private var bannerJob: Job? = null
    private var loadJob: Job? = null
    private var activeGenJob: Job? = null

    init {
        refreshInstalledModelNames()
    }

    override fun onTokenConsumed() {
        val next = pendingTokensAtomic.decrementAndGet().coerceAtLeast(0)
        if (pendingTokensAtomic.get() < 0) pendingTokensAtomic.set(0)
        _pendingTokenCount.value = next
    }

    override fun startScanAndConnect() {
        refreshChatSummariesFromDisk()
        refreshInstalledModelNames()

        if (loadJob?.isActive == true) return
        loadJob = scope.launch {
            ensureActiveModelLoaded(forceReload = false)
        }
    }

    fun forceSafeRetryAfterCrash() {
        modelStore.clearCrashSentinel()
        startScanAndConnect()
    }

    fun hasInstallableOrLoadedModel(preferredId: String = ""): Boolean {
        if (engine.state.value is LocalEngineState.Loaded) return true
        val target = resolveTargetSpec(preferredId.ifBlank { settingsRepo.getCachedLocalModelIdOrNull().orEmpty() })
        return target != null && modelStore.getCrashedLoadModelId() != target.id
    }

    fun activeModelLabel(): String {
        val loaded = engine.state.value as? LocalEngineState.Loaded
        return loaded?.let { "Local · ${it.displayName}" } ?: "Local"
    }

    fun activeSupportsVision(): Boolean {
        val loaded = engine.state.value as? LocalEngineState.Loaded
        if (loaded != null) return loaded.supportsVision
        val target = resolveTargetSpec(settingsRepo.getCachedLocalModelIdOrNull().orEmpty())
        return target?.supportsVision == true
    }

    suspend fun reloadIfConfigChanged() {
        if (_isGenerating.value) return
        ensureActiveModelLoaded(forceReload = false)
    }

    override fun disconnect() {
        cancelGeneration()
        loadJob?.cancel()
        scope.launch { engine.unloadModel() }
    }

    override fun close() {
        cancelGeneration()
        loadJob?.cancel()
        scope.launch {
            engine.unloadModel()
            scope.cancel()
        }
    }

    override suspend fun login(username: String, password: String): BleProtocol.AuthResponse? = null

    override suspend fun register(username: String, password: String): BleProtocol.AuthResponse? = null

    override suspend fun logout(token: String?) = Unit

    override suspend fun requestChatList(token: String): List<BleProtocol.ChatSummary> {
        val list = localChatStore.listChatSummaries()
        _chatSummaries.value = list
        return list
    }

    override suspend fun createChat(token: String, title: String?): BleProtocol.ChatSummary {
        val created = localChatStore.createChat(
            title = title,
            modelId = engine.activeModelId() ?: settingsRepo.localModelId.first(),
        )
        refreshChatSummariesFromDisk()
        return created
    }

    override suspend fun requestMessages(token: String, chatId: String): BleProtocol.StoredChat? =
        localChatStore.getChat(chatId)

    override suspend fun deleteChat(token: String, chatId: String): Boolean {
        val ok = localChatStore.deleteChat(chatId)
        refreshChatSummariesFromDisk()
        return ok
    }

    // Returning null allows ChatViewModel to fall back cleanly to httpClient when signed into cloud.
    override suspend fun requestDevices(token: String): List<BleProtocol.AccountDevice>? = null

    override suspend fun signOutDevice(token: String, deviceId: String): Boolean = false

    override fun resetReasoning() {
        _reasoning.value = ""
    }

    override fun requestUsage(token: String?) = Unit

    override fun fetchAvailableModels() {
        refreshInstalledModelNames()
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
        if (_isGenerating.value) {
            cancelGeneration()
        }

        val currentPreferred = settingsRepo.getCachedLocalModelIdOrNull().orEmpty()
        val hasTarget = engine.state.value is LocalEngineState.Loaded ||
            resolveTargetSpec(currentPreferred) != null
        if (!hasTarget) {
            return false
        }

        _isGenerating.value = true
        _reasoning.value = ""
        pendingTokensAtomic.set(0)
        _pendingTokenCount.value = 0

        activeGenJob = scope.launch {
            LocalInferenceRuntime.inferenceMutex.withLock {
            val rawAnswer = StringBuilder()
            val rawReasoning = StringBuilder()
            var aborted = false
            var failedMessage: String? = null
            var loadedModelLabel = activeModelLabel()
            var loadedModelId: String? = engine.activeModelId()

            try {
                val loadedResult = ensureActiveModelLoaded(forceReload = false)
                val loadedState = loadedResult.getOrElse { t ->
                    val err = t.message ?: "Could not load local model"
                    aborted = true
                    _serverError.emit(err)
                    return@launch
                }
                loadedModelLabel = "Local · ${loadedState.displayName}"
                loadedModelId = loadedState.modelId

                val toolsMode = LocalToolsMode.fromPref(settingsRepo.localToolsMode.first())
                val thinkingPrefEnabled = settingsRepo.localThinkingEnabled.first()
                val enableThinking = thinkingPrefEnabled && !thinkingLevel.equals("off", ignoreCase = true)

                val imageBytes = if (!imageBase64.isNullOrBlank()) {
                    if (loadedState.supportsVision) {
                        runCatching { Base64.decode(imageBase64, Base64.DEFAULT) }.getOrNull()
                    } else {
                        showBanner("Current local model is text-only; image skipped.", seconds = 4)
                        null
                    }
                } else {
                    null
                }

                val sysPrompt = systemPrompt?.takeIf { it.isNotBlank() } ?: LocalPromptBudgeter.buildSystemPrompt(
                    toolsMode = toolsMode,
                    allowedClientTools = DeviceTools.localCapabilities(this@LocalAiTransport.context),
                    supportsVision = loadedState.supportsVision,
                    textingMode = textingMode == true,
                    deviceTimeSummary = buildDeviceTimeSummary(),
                )

                val mergedMessages = BleProtocol.mergeConsecutiveMessages(
                    messages ?: listOf(BleProtocol.ChatMessagePayload(role = "user", content = prompt)),
                )
                val effectivePrompt: String
                val trimmedHistory: List<LocalPromptTurn>
                if (mergedMessages.lastOrNull()?.role.equals("user", ignoreCase = true)) {
                    effectivePrompt = mergedMessages.last().content
                    trimmedHistory = mergedMessages.dropLast(1).map {
                        LocalPromptTurn(role = it.role, content = it.content)
                    }
                } else {
                    effectivePrompt = prompt
                    trimmedHistory = mergedMessages.map {
                        LocalPromptTurn(role = it.role, content = it.content)
                    }
                }

                val reservedOut = minOf(maxTokens ?: 512, loadedState.maxContextTokens / 3).coerceAtLeast(256)
                val budgeted = LocalPromptBudgeter.buildPrompt(
                    systemInstruction = sysPrompt,
                    history = trimmedHistory,
                    currentUserPrompt = effectivePrompt,
                    maxContextTokens = loadedState.maxContextTokens,
                    reservedOutputTokens = reservedOut,
                )

                val genReq = LocalGenerateRequest(
                    systemInstruction = budgeted.systemInstruction,
                    history = budgeted.historyTurns,
                    userPrompt = budgeted.currentPrompt,
                    imageBytes = imageBytes,
                    enableThinking = enableThinking && loadedState.supportsThinking,
                    thinkingTokenBudget = (loadedState.maxContextTokens / 4).coerceIn(256, 768),
                    maxOutputTokens = maxTokens,
                    temperature = temperature,
                )

                var outputStartedSent = false
                engine.generateStream(genReq).collect { event ->
                    when (event) {
                        is LocalStreamEvent.ReasoningDelta -> {
                            if (event.text.isNotEmpty() && !outputStartedSent) {
                                outputStartedSent = true
                                _outputStarted.tryEmit(Unit)
                            }
                            rawReasoning.append(event.text)
                            _reasoning.value = rawReasoning.toString()
                        }
                        is LocalStreamEvent.AnswerDelta -> {
                            if (event.text.isNotEmpty() && !outputStartedSent) {
                                outputStartedSent = true
                                _outputStarted.tryEmit(Unit)
                            }
                            rawAnswer.append(event.text)
                            _pendingTokenCount.value = pendingTokensAtomic.incrementAndGet()
                            _streamedTokens.emit(event.text)
                        }
                        is LocalStreamEvent.Failed -> {
                            failedMessage = event.message
                            aborted = true
                        }
                        LocalStreamEvent.Cancelled -> {
                            aborted = true
                        }
                        LocalStreamEvent.Completed -> {
                            if (!aborted && textingMode == true && !outputStartedSent) {
                                outputStartedSent = true
                                _outputStarted.tryEmit(Unit)
                            }
                        }
                    }
                }

                failedMessage?.let { err ->
                    _serverError.emit(err)
                    return@launch
                }

                if (!aborted && tempChat != true && !chatId.isNullOrBlank() && chatId != "__temp__") {
                    val lastAsstIdx = messages?.indexOfLast { it.role.equals("assistant", ignoreCase = true) } ?: -1
                    val trailingUsers = messages.orEmpty().drop(lastAsstIdx + 1)
                        .filter { it.role.equals("user", ignoreCase = true) }
                        .map { it.content }
                    persistCompletedTurn(
                        chatId = chatId,
                        prompt = prompt,
                        trailingUserPrompts = trailingUsers,
                        userIsRead = outputStartedSent,
                        rawAssistantOutput = rawAnswer.toString(),
                        reasoning = rawReasoning.toString(),
                        modelLabel = loadedModelLabel,
                        modelId = loadedModelId,
                    )
                }
            } catch (ce: CancellationException) {
                aborted = true
                throw ce
            } catch (t: Throwable) {
                _serverError.emit(t.message ?: "Local inference error")
            } finally {
                if (failedMessage != null) {
                    // Already emitted above; ensure stream drains cleanly.
                }
                _isGenerating.value = false
            }
            }
        }
        return true
    }

    override fun cancelGeneration() {
        engine.cancelActiveGeneration()
        activeGenJob?.cancel()
        activeGenJob = null
        _isGenerating.value = false
    }

    override fun showBanner(text: String, seconds: Long) {
        bannerJob?.cancel()
        _localBanner.value = text
        if (seconds > 0L) {
            bannerJob = scope.launch {
                delay(seconds * 1000L)
                if (_localBanner.value == text) {
                    _localBanner.value = null
                }
            }
        }
    }

    override fun dismissBanner() {
        bannerJob?.cancel()
        _localBanner.value = null
        engine.dismissNotice()
    }

    private suspend fun ensureActiveModelLoaded(forceReload: Boolean): kotlin.Result<LocalEngineState.Loaded> {
        val preferredId = settingsRepo.localModelId.first()
        val spec = resolveTargetSpec(preferredId)
            ?: return kotlin.Result.failure(IllegalStateException("No downloaded local model found."))
        return LocalInferenceRuntime.loadModelSpec(
            modelStore = modelStore,
            engine = engine,
            settingsRepo = settingsRepo,
            spec = spec,
            forceReload = forceReload,
        )
    }

    private suspend fun persistCompletedTurn(
        chatId: String,
        prompt: String,
        trailingUserPrompts: List<String>,
        userIsRead: Boolean,
        rawAssistantOutput: String,
        reasoning: String,
        modelLabel: String,
        modelId: String?,
    ) {
        val isToolContinuation = prompt.trimStart().startsWith("<tool-output", ignoreCase = true)
        val cleanAnswer = stripToolTagsForStorage(rawAssistantOutput)
        val userToSave = if (isToolContinuation) "" else prompt
        val usersToSave = if (isToolContinuation) emptyList() else trailingUserPrompts

        if (userToSave.isBlank() && usersToSave.isEmpty() && cleanAnswer.isBlank() && reasoning.isBlank()) return

        val persistedId = localChatStore.appendTurn(
            chatId = chatId,
            userPrompt = userToSave,
            assistantReply = cleanAnswer,
            reasoning = if (cleanAnswer.isNotBlank()) reasoning else "",
            modelLabel = modelLabel,
            modelId = modelId,
            userPrompts = usersToSave,
            userIsRead = userIsRead || cleanAnswer.isNotBlank(),
        )
        refreshChatSummariesFromDisk()
        _turnPersisted.emit(persistedId)
    }

    private fun refreshChatSummariesFromDisk() {
        _chatSummaries.value = localChatStore.listChatSummaries()
    }

    private fun refreshInstalledModelNames() {
        val installed = modelStore.buildEntries()
            .filter { it.status == ModelInstallStatus.INSTALLED }
            .map { it.spec.displayName }
        _availableModels.value = installed
    }

    private fun resolveTargetSpec(preferredId: String): LocalModelSpec? {
        val installedEntries = modelStore.buildEntries()
            .filter { it.status == ModelInstallStatus.INSTALLED }
        if (installedEntries.isEmpty()) return null
        if (preferredId.isNotBlank()) {
            installedEntries.firstOrNull { it.spec.id == preferredId }?.let { return it.spec }
        }
        return installedEntries.first().spec
    }

    private fun stripToolTagsForStorage(raw: String): String {
        val filter = ToolDirectiveFilter(ToolDirectiveFilter.DEFAULT_TAGS)
        val visible = buildString {
            append(filter.feed(raw))
            append(filter.finish())
        }
        return BREAK_TAG_REGEX.replace(visible, "\n").trim()
    }

    private fun buildDeviceTimeSummary(): String {
        val fmt = SimpleDateFormat("EEE yyyy-MM-dd HH:mm", Locale.US)
        return fmt.format(Date())
    }

    companion object {
        private val BREAK_TAG_REGEX = Regex("""<break\s*/?>""", RegexOption.IGNORE_CASE)
    }
}
