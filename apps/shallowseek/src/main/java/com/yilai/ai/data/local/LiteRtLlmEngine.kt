package com.yilai.ai.data.local

import android.content.ComponentCallbacks2
import android.content.Context
import android.os.Looper
import com.google.ai.edge.litertlm.Backend
import com.google.ai.edge.litertlm.Content
import com.google.ai.edge.litertlm.Contents
import com.google.ai.edge.litertlm.Conversation
import com.google.ai.edge.litertlm.ConversationConfig
import com.google.ai.edge.litertlm.Engine
import com.google.ai.edge.litertlm.EngineConfig
import com.google.ai.edge.litertlm.LogSeverity
import com.google.ai.edge.litertlm.Message
import com.google.ai.edge.litertlm.MessageCallback
import com.google.ai.edge.litertlm.SamplerConfig
import com.google.ai.edge.litertlm.ThinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference

/**
 * LiteRT-LM backed [LocalLlmEngine] tuned for 4–6 GB Android phones.
 *
 * Key safeguards:
 * - Single-writer mutex so JNI engine load/inference/unload never race.
 * - Conservative thread count (`<= 4`) & strict `maxNumTokens` cap (e.g. 2048/4096) to constrain KV cache.
 * - Optional GPU backend with automatic fallback to CPU if OpenCL/ML-Drift init fails on device GPU.
 * - Skips loading vision/audio encoders unless `enableVision` is requested and supported by the model.
 * - Writes synchronous [ModelStoreRepository] crash sentinel before native `Engine.initialize()` to prevent
 *   boot/load OOM crash loops.
 * - Closes per-turn `Conversation` right after completion/cancel (releasing idle KV buffer) and honors
 *   `onTrimMemory` + idle timeout to unload mmap/weight memory under pressure.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class LiteRtLlmEngine(
    context: Context,
    private val modelStore: ModelStoreRepository,
) : LocalLlmEngine {

    private val appContext = context.applicationContext
    private val cacheDirPath: String = File(appContext.cacheDir, "litertlm_cache").apply { mkdirs() }.absolutePath
    private val engineDispatcher = Dispatchers.IO.limitedParallelism(1)
    private val mutex = Mutex()
    private val scope = CoroutineScope(SupervisorJob() + engineDispatcher)

    private var nativeEngine: Engine? = null
    private var loadedConfig: LocalLoadConfig? = null
    private var idleUnloadJob: Job? = null
    private val activeConversation = AtomicReference<Conversation?>(null)
    private val generatingFlag = AtomicBoolean(false)

    private val _state = MutableStateFlow<LocalEngineState>(LocalEngineState.Unloaded)
    override val state: StateFlow<LocalEngineState> = _state.asStateFlow()

    private val _lastNotice = MutableStateFlow<String?>(null)
    override val lastNotice: StateFlow<String?> = _lastNotice.asStateFlow()

    init {
        runCatching { Engine.setNativeMinLogSeverity(LogSeverity.WARNING) }
    }

    override fun activeModelId(): String? =
        (state.value as? LocalEngineState.Loaded)?.modelId

    override fun dismissNotice() {
        _lastNotice.value = null
    }

    override suspend fun loadModel(config: LocalLoadConfig): Result<LocalEngineState.Loaded> =
        withContext(engineDispatcher) {
            mutex.withLock {
                cancelIdleTimer()

                val currentLoaded = _state.value as? LocalEngineState.Loaded
                val currentCfg = loadedConfig
                if (nativeEngine != null &&
                    currentLoaded != null &&
                    currentCfg != null &&
                    currentCfg.spec.id == config.spec.id &&
                    currentCfg.modelFile.absolutePath == config.modelFile.absolutePath &&
                    currentCfg.backendPref == config.backendPref &&
                    currentCfg.maxContextTokens == config.maxContextTokens &&
                    currentCfg.enableVision == config.enableVision
                ) {
                    return@withContext Result.success(currentLoaded)
                }

                unloadInternalLocked()

                if (!config.modelFile.isFile || config.modelFile.length() < 1024L) {
                    val msg = "Model file missing or incomplete: ${config.spec.displayName}"
                    _state.value = LocalEngineState.Error(config.spec.id, msg)
                    return@withContext Result.failure(IllegalStateException(msg))
                }

                _state.value = LocalEngineState.Loading(config.spec.id, config.spec.displayName)
                val probe = modelStore.probeModelCapabilities(config.modelFile)
                val supportsVision = (probe?.supportsVision ?: config.spec.supportsVision) && config.enableVision
                val supportsThinking = probe?.supportsThinking ?: config.spec.supportsThinking
                val cappedCtx = config.maxContextTokens
                    .coerceAtMost(probe?.maxContextTokens ?: config.spec.maxContextTokens)
                    .coerceIn(512, 8192)

                val ramProfile = modelStore.getDeviceRamProfile()
                val wantGpu = when (config.backendPref) {
                    LocalBackendPref.GPU -> true
                    LocalBackendPref.CPU -> false
                    LocalBackendPref.AUTO -> ramProfile.recommendedBackend == LocalBackendPref.GPU
                }

                modelStore.setCrashSentinelLoading(config.spec.id)
                try {
                    val (engine, backendLabel, fallbackNotice) = initializeWithFallback(
                        modelPath = config.modelFile.absolutePath,
                        wantGpu = wantGpu,
                        enableVision = supportsVision,
                        maxNumTokens = cappedCtx,
                    )
                    if (fallbackNotice != null) {
                        _lastNotice.value = fallbackNotice
                    }
                    nativeEngine = engine
                    loadedConfig = config
                    val loaded = LocalEngineState.Loaded(
                        modelId = config.spec.id,
                        displayName = config.spec.displayName,
                        backendUsed = backendLabel,
                        maxContextTokens = cappedCtx,
                        supportsVision = supportsVision,
                        supportsThinking = supportsThinking,
                    )
                    _state.value = loaded
                    scheduleIdleUnloadLocked()
                    Result.success(loaded)
                } catch (t: Throwable) {
                    unloadInternalLocked()
                    val msg = buildFriendlyLoadError(config.spec.displayName, t)
                    _state.value = LocalEngineState.Error(config.spec.id, msg)
                    Result.failure(t)
                } finally {
                    // Reached if process did not die natively (SIGKILL/OOM).
                    modelStore.clearCrashSentinel()
                }
            }
        }

    override fun generateStream(request: LocalGenerateRequest): Flow<LocalStreamEvent> = callbackFlow {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            trySend(LocalStreamEvent.Failed("Internal error: inference started on main thread"))
            close()
            return@callbackFlow
        }

        val cancelledLocally = AtomicBoolean(false)
        mutex.withLock {
            cancelIdleTimer()
            val engine = nativeEngine
            val loadedState = _state.value as? LocalEngineState.Loaded
            if (engine == null || !engine.isInitialized() || loadedState == null) {
                trySend(LocalStreamEvent.Failed("No local model is loaded"))
                close()
                return@callbackFlow
            }

            generatingFlag.set(true)
            var conversation: Conversation? = null
            val finishedSignal = AtomicBoolean(false)

            try {
                val initialMessages = request.history.map { turn ->
                    when (turn.role.lowercase()) {
                        "model", "assistant" -> Message.model(turn.content)
                        else -> Message.user(turn.content)
                    }
                }
                val sampler = request.temperature?.let { temp ->
                    SamplerConfig(
                        topK = 40,
                        topP = 0.95,
                        temperature = temp.coerceIn(0.0, 2.0),
                        seed = 0,
                    )
                }
                val thinkingCfg = if (loadedState.supportsThinking) {
                    ThinkingConfig(
                        enableThinking = request.enableThinking,
                        thinkingTokenBudget = if (request.enableThinking) request.thinkingTokenBudget else 0,
                    )
                } else {
                    null
                }

                val convConfig = ConversationConfig(
                    systemInstruction = request.systemInstruction.takeIf { it.isNotBlank() }?.let { Contents.of(it) },
                    initialMessages = initialMessages,
                    tools = emptyList(),
                    samplerConfig = sampler,
                    automaticToolCalling = false,
                    channels = null,
                    extraContext = emptyMap(),
                    loraConfig = null,
                    prefillPrefaceOnInit = false,
                    maxOutputToken = request.maxOutputTokens?.takeIf { it > 0 },
                    thinkingConfig = thinkingCfg,
                )

                conversation = engine.createConversation(convConfig)
                activeConversation.set(conversation)

                val userContents = buildUserContents(
                    prompt = request.userPrompt,
                    imageBytes = request.imageBytes?.takeIf { loadedState.supportsVision },
                )
                val userMessage = Message.user(userContents)
                val thinkFilter = ThinkStreamFilter(initialInThink = false)

                val doneLatch = java.util.concurrent.CountDownLatch(1)
                conversation.sendMessageAsync(
                    userMessage,
                    object : MessageCallback {
                        override fun onMessage(message: Message) {
                            if (cancelledLocally.get() || finishedSignal.get()) return
                            val channelThought = extractThoughtChannel(message.channels)
                            if (channelThought.isNotEmpty()) {
                                trySend(LocalStreamEvent.ReasoningDelta(channelThought))
                            }
                            val textChunk = extractTextContent(message.contents)
                            if (textChunk.isNotEmpty()) {
                                val delta = thinkFilter.feed(textChunk)
                                if (delta.reasoningDelta.isNotEmpty()) {
                                    trySend(LocalStreamEvent.ReasoningDelta(delta.reasoningDelta))
                                }
                                if (delta.answerDelta.isNotEmpty()) {
                                    trySend(LocalStreamEvent.AnswerDelta(delta.answerDelta))
                                }
                            }
                        }

                        override fun onDone() {
                            if (!finishedSignal.compareAndSet(false, true)) {
                                doneLatch.countDown()
                                return
                            }
                            val tail = thinkFilter.finish()
                            if (tail.reasoningDelta.isNotEmpty()) {
                                trySend(LocalStreamEvent.ReasoningDelta(tail.reasoningDelta))
                            }
                            if (tail.answerDelta.isNotEmpty()) {
                                trySend(LocalStreamEvent.AnswerDelta(tail.answerDelta))
                            }
                            if (cancelledLocally.get()) {
                                trySend(LocalStreamEvent.Cancelled)
                            } else {
                                trySend(LocalStreamEvent.Completed)
                            }
                            doneLatch.countDown()
                        }

                        override fun onError(throwable: Throwable) {
                            if (!finishedSignal.compareAndSet(false, true)) {
                                doneLatch.countDown()
                                return
                            }
                            if (cancelledLocally.get() || throwable is CancellationException) {
                                trySend(LocalStreamEvent.Cancelled)
                            } else {
                                trySend(LocalStreamEvent.Failed(throwable.message ?: "Local inference failed"))
                            }
                            doneLatch.countDown()
                        }
                    },
                )

                // Wait off the main thread while callback streams chunks; cancellation interrupts conversation.
                while (!doneLatch.await(150L, java.util.concurrent.TimeUnit.MILLISECONDS)) {
                    if (isClosedForSend) {
                        cancelledLocally.set(true)
                        runCatching { conversation.cancelProcess() }
                        break
                    }
                }
            } catch (ce: CancellationException) {
                cancelledLocally.set(true)
                runCatching { conversation?.cancelProcess() }
                if (finishedSignal.compareAndSet(false, true)) {
                    trySend(LocalStreamEvent.Cancelled)
                }
            } catch (t: Throwable) {
                if (finishedSignal.compareAndSet(false, true)) {
                    trySend(LocalStreamEvent.Failed(t.message ?: "Failed to start local inference"))
                }
            } finally {
                generatingFlag.set(false)
                activeConversation.compareAndSet(conversation, null)
                runCatching { conversation?.close() }
                scheduleIdleUnloadLocked()
                close()
            }
        }

        awaitClose {
            cancelledLocally.set(true)
            runCatching { activeConversation.get()?.cancelProcess() }
        }
    }.flowOn(engineDispatcher)

    override fun cancelActiveGeneration() {
        runCatching { activeConversation.get()?.cancelProcess() }
    }

    override suspend fun unloadModel() {
        withContext(engineDispatcher) {
            cancelActiveGeneration()
            mutex.withLock {
                cancelIdleTimer()
                unloadInternalLocked()
                _state.value = LocalEngineState.Unloaded
            }
        }
    }

    override fun onTrimMemory(level: Int) {
        if (generatingFlag.get()) return
        val isSevereTrim = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
            level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (isSevereTrim && nativeEngine != null) {
            scope.launch {
                mutex.withLock {
                    if (!generatingFlag.get() && nativeEngine != null) {
                        unloadInternalLocked()
                        _state.value = LocalEngineState.Unloaded
                        _lastNotice.value = "Unloaded local model to free system RAM."
                    }
                }
            }
        }
    }

    private fun initializeWithFallback(
        modelPath: String,
        wantGpu: Boolean,
        enableVision: Boolean,
        maxNumTokens: Int,
    ): Triple<Engine, String, String?> {
        if (wantGpu) {
            val gpuConfig = EngineConfig(
                modelPath = modelPath,
                backend = Backend.GPU(),
                visionBackend = if (enableVision) Backend.GPU() else null,
                audioBackend = null,
                maxNumTokens = maxNumTokens,
                maxNumImages = if (enableVision) 1 else null,
                cacheDir = cacheDirPath,
            )
            var gpuEngine: Engine? = null
            try {
                gpuEngine = Engine(gpuConfig)
                gpuEngine.initialize()
                return Triple(gpuEngine, "GPU", null)
            } catch (t: Throwable) {
                runCatching { gpuEngine?.close() }
                val cpuEngine = initCpuEngine(modelPath, enableVision, maxNumTokens)
                return Triple(
                    cpuEngine,
                    "CPU",
                    "GPU backend unavailable (${t.javaClass.simpleName}); switched to CPU.",
                )
            }
        }
        val cpuEngine = initCpuEngine(modelPath, enableVision, maxNumTokens)
        return Triple(cpuEngine, "CPU", null)
    }

    private fun initCpuEngine(
        modelPath: String,
        enableVision: Boolean,
        maxNumTokens: Int,
    ): Engine {
        val threads = optimalCpuThreads()
        val config = EngineConfig(
            modelPath = modelPath,
            backend = Backend.CPU(threadCount = threads),
            visionBackend = if (enableVision) Backend.CPU(threadCount = threads) else null,
            audioBackend = null,
            maxNumTokens = maxNumTokens,
            maxNumImages = if (enableVision) 1 else null,
            cacheDir = cacheDirPath,
        )
        val engine = Engine(config)
        engine.initialize()
        return engine
    }

    private fun optimalCpuThreads(): Int {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        return (cores / 2).coerceIn(2, 4)
    }

    private fun buildUserContents(prompt: String, imageBytes: ByteArray?): Contents {
        if (imageBytes == null || imageBytes.isEmpty()) {
            return Contents.of(prompt)
        }
        return Contents.of(
            listOf(
                Content.ImageBytes(imageBytes),
                Content.Text(prompt),
            ),
        )
    }

    private fun extractThoughtChannel(channels: Map<String, String>): String {
        if (channels.isEmpty()) return ""
        return channels["thought"]
            ?: channels["thinking"]
            ?: channels.entries.firstOrNull { it.key.equals("thought", ignoreCase = true) }?.value
            ?: ""
    }

    private fun extractTextContent(contents: Contents): String {
        val items = contents.contents
        if (items.isEmpty()) return ""
        return buildString {
            for (item in items) {
                if (item is Content.Text) {
                    append(item.text)
                }
            }
        }
    }

    private fun unloadInternalLocked() {
        runCatching { activeConversation.getAndSet(null)?.close() }
        runCatching { nativeEngine?.close() }
        nativeEngine = null
        loadedConfig = null
    }

    private fun scheduleIdleUnloadLocked() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(IDLE_UNLOAD_DELAY_MS)
            mutex.withLock {
                if (!generatingFlag.get() && nativeEngine != null) {
                    unloadInternalLocked()
                    _state.value = LocalEngineState.Unloaded
                }
            }
        }
    }

    private fun cancelIdleTimer() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
    }

    private fun buildFriendlyLoadError(displayName: String, t: Throwable): String {
        val detail = t.message?.takeIf { it.isNotBlank() } ?: t.javaClass.simpleName
        return "Failed to load $displayName: $detail"
    }

    companion object {
        private const val IDLE_UNLOAD_DELAY_MS = 3 * 60 * 1000L
    }
}
