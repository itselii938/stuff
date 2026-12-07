package com.yilai.ai.data.local

import android.app.Application
import android.content.ComponentCallbacks2
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.buffer
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * On-device GGUF runtime backed by `llama.cpp` JNI + ARM KleidiAI.
 *
 * Tuned for 4-6 GB Android devices (e.g., Gemma 4 E2B Q4_K_S):
 * - Memory-mapped weights (`mmap = true`) so kernel pages Per-Layer Embeddings from flash
 * - Capped context window (2048 or 4096) with `q8_0` KV cache quantization (graceful F16 fallback)
 * - Small activation scratch batch (`n_batch = 128`, `n_ubatch = 32`)
 * - Text-only execution without `mmproj` encoders
 */
class LlamaCppEngine(
    private val application: Application,
    private val modelStore: ModelStoreRepository,
) : LocalLlmEngine {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val engineDispatcher = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, "shallowfind-llama").apply { isDaemon = true }
    }.asCoroutineDispatcher()
    private val stateMutex = Mutex()

    private val _state = MutableStateFlow<LocalEngineState>(LocalEngineState.Unloaded)
    override val state: StateFlow<LocalEngineState> = _state.asStateFlow()

    private val _lastNotice = MutableStateFlow<String?>(null)
    override val lastNotice: StateFlow<String?> = _lastNotice.asStateFlow()

    private var loadedModelId: String? = null
    private var loadedPath: String? = null
    private var loadedRequestedCtx: Int = 0
    private var idleUnloadJob: Job? = null

    private val cancelRequested = AtomicBoolean(false)
    private val activeRunSeq = AtomicInteger(0)

    override fun activeModelId(): String? =
        (_state.value as? LocalEngineState.Loaded)?.modelId ?: loadedModelId

    override suspend fun loadModel(config: LocalLoadConfig): Result<LocalEngineState.Loaded> {
        cancelIdleUnload()
        val path = config.modelFile.absolutePath
        if (!config.modelFile.exists() || !config.modelFile.isFile) {
            return Result.failure(IllegalStateException("GGUF file not found on disk: ${config.modelFile.name}"))
        }
        val requestedCtx = config.maxContextTokens.coerceIn(512, config.spec.maxContextTokens.coerceAtLeast(512))

        stateMutex.withLock {
            val currentState = _state.value
            if (currentState is LocalEngineState.Loaded &&
                loadedModelId == config.spec.id &&
                loadedPath == path &&
                loadedRequestedCtx == requestedCtx
            ) {
                scheduleIdleUnload()
                return Result.success(currentState)
            }

            _state.value = LocalEngineState.Loading(config.spec.id, config.spec.displayName)
            modelStore.setCrashSentinelLoading(config.spec.id)

            return try {
                val info = withContext(engineDispatcher) {
                    val threads = chooseWorkerThreads()
                    LlamaBridge.loadModel(
                        context = application,
                        modelPath = path,
                        requestedCtx = requestedCtx,
                        nBatch = DEFAULT_BATCH_SIZE,
                        nUbatch = DEFAULT_UBATCH_SIZE,
                        nThreads = threads,
                        useMmap = true,
                        useQ8Kv = true,
                    )
                }

                modelStore.clearCrashSentinel()

                val backendSummary = buildString {
                    append("GGUF ")
                    append(if (info.mmap) "mmap" else "RAM")
                    append(" • KV ")
                    append(info.kvK.uppercase())
                    if (!info.kvV.equals(info.kvK, ignoreCase = true)) {
                        append("/")
                        append(info.kvV.uppercase())
                    }
                    append(" • ")
                    append(info.nThreads)
                    append("T")
                }

                if (info.actualCtx < requestedCtx) {
                    _lastNotice.value =
                        "Context capped to ${info.actualCtx} tokens (${config.spec.displayName}) to fit available RAM."
                } else if (info.kvK != "q8_0" || info.kvV != "q8_0") {
                    _lastNotice.value =
                        "KV cache using ${info.kvK.uppercase()}/${info.kvV.uppercase()} fallback for this GGUF model."
                }

                val loaded = LocalEngineState.Loaded(
                    modelId = config.spec.id,
                    displayName = config.spec.displayName,
                    backendUsed = backendSummary,
                    maxContextTokens = info.actualCtx.coerceAtLeast(512),
                    supportsVision = false,
                    supportsThinking = config.spec.supportsThinking || info.supportsThinking,
                )
                loadedModelId = config.spec.id
                loadedPath = path
                loadedRequestedCtx = requestedCtx
                _state.value = loaded
                scheduleIdleUnload()
                Result.success(loaded)
            } catch (t: Throwable) {
                modelStore.clearCrashSentinel()
                withContext(NonCancellable + engineDispatcher) {
                    runCatching { LlamaBridge.unloadModel() }
                }
                loadedModelId = null
                loadedPath = null
                loadedRequestedCtx = 0
                val msg = formatLoadFailure(config.spec, config.modelFile, t)
                _state.value = LocalEngineState.Error(config.spec.id, msg)
                Result.failure(IllegalStateException(msg, t))
            }
        }
    }

    override fun generateStream(request: LocalGenerateRequest): Flow<LocalStreamEvent> = channelFlow {
        cancelIdleUnload()
        cancelRequested.set(false)
        val runId = activeRunSeq.incrementAndGet()

        val roles = mutableListOf<String>()
        val contents = mutableListOf<ByteArray>()

        if (request.systemInstruction.isNotBlank()) {
            roles += "system"
            contents += request.systemInstruction.encodeToByteArray()
        }
        for (turn in request.history) {
            if (turn.content.isBlank()) continue
            val role = when (turn.role.lowercase()) {
                "assistant", "model" -> "assistant"
                "system" -> "system"
                else -> "user"
            }
            roles += role
            contents += turn.content.encodeToByteArray()
        }
        roles += "user"
        contents += request.userPrompt.encodeToByteArray()

        if (request.imageBytes != null) {
            _lastNotice.value = "GGUF engine is text-only for lower memory use; attached image was skipped."
        }

        val cancelHook = coroutineContext[Job]?.invokeOnCompletion { cause ->
            if (cause != null && activeRunSeq.get() == runId) {
                cancelRequested.set(true)
                LlamaBridge.cancelGeneration()
            }
        }

        val thinkFilter = ThinkStreamFilter(initialInThink = false)
        var emittedAnswerOrThinking = false

        try {
            val resultCode = withContext(engineDispatcher) {
                stateMutex.withLock {
                    if (_state.value !is LocalEngineState.Loaded) {
                        return@withLock -1
                    }
                    LlamaBridge.generateStream(
                        roles = roles.toTypedArray(),
                        contentsUtf8 = contents.toTypedArray(),
                        enableThinking = request.enableThinking,
                        temperature = (request.temperature ?: 0.7).toFloat(),
                        maxOutputTokens = (request.maxOutputTokens ?: 1024).coerceIn(32, 4096),
                        callback = object : LlamaBridge.StreamCallback {
                            override fun onDelta(thinkingUtf8: ByteArray, contentUtf8: ByteArray) {
                                if (thinkingUtf8.isNotEmpty()) {
                                    val chunk = thinkingUtf8.decodeToString()
                                    if (chunk.isNotEmpty()) {
                                        emittedAnswerOrThinking = true
                                        trySend(LocalStreamEvent.ReasoningDelta(chunk))
                                    }
                                }
                                if (contentUtf8.isNotEmpty()) {
                                    val parsed = thinkFilter.feed(contentUtf8.decodeToString())
                                    if (parsed.reasoningDelta.isNotEmpty()) {
                                        emittedAnswerOrThinking = true
                                        trySend(LocalStreamEvent.ReasoningDelta(parsed.reasoningDelta))
                                    }
                                    if (parsed.answerDelta.isNotEmpty()) {
                                        emittedAnswerOrThinking = true
                                        trySend(LocalStreamEvent.AnswerDelta(parsed.answerDelta))
                                    }
                                }
                            }
                        },
                    )
                }
            }

            val tail = thinkFilter.finish()
            if (tail.reasoningDelta.isNotEmpty()) {
                emittedAnswerOrThinking = true
                trySend(LocalStreamEvent.ReasoningDelta(tail.reasoningDelta))
            }
            if (tail.answerDelta.isNotEmpty()) {
                emittedAnswerOrThinking = true
                trySend(LocalStreamEvent.AnswerDelta(tail.answerDelta))
            }

            when {
                cancelRequested.get() || resultCode == 1 -> {
                    trySend(LocalStreamEvent.Cancelled)
                }
                resultCode == 0 -> {
                    if (!emittedAnswerOrThinking) {
                        trySend(LocalStreamEvent.AnswerDelta(""))
                    }
                    trySend(LocalStreamEvent.Completed)
                }
                else -> {
                    val nativeErr = LlamaBridge.getLastError().ifBlank { "GGUF generation error ($resultCode)" }
                    trySend(LocalStreamEvent.Failed(nativeErr))
                }
            }
        } catch (t: Throwable) {
            if (cancelRequested.get()) {
                trySend(LocalStreamEvent.Cancelled)
            } else {
                trySend(LocalStreamEvent.Failed(t.message ?: "GGUF inference failed"))
            }
        } finally {
            cancelHook?.dispose()
            scheduleIdleUnload()
        }
    }.buffer(Channel.UNLIMITED)

    override fun cancelActiveGeneration() {
        cancelRequested.set(true)
        LlamaBridge.cancelGeneration()
    }

    override suspend fun unloadModel() {
        cancelIdleUnload()
        cancelActiveGeneration()
        stateMutex.withLock {
            withContext(NonCancellable + engineDispatcher) {
                runCatching { LlamaBridge.unloadModel() }
            }
            loadedModelId = null
            loadedPath = null
            loadedRequestedCtx = 0
            _state.value = LocalEngineState.Unloaded
        }
    }

    override fun onTrimMemory(level: Int) {
        val severe = level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_CRITICAL ||
            level == ComponentCallbacks2.TRIM_MEMORY_COMPLETE ||
            level == ComponentCallbacks2.TRIM_MEMORY_BACKGROUND
        if (!severe) return
        if (_state.value is LocalEngineState.Loaded || _state.value is LocalEngineState.Loading) {
            scope.launch {
                unloadModel()
                _lastNotice.value = "Unloaded GGUF model to free memory for Android."
            }
        }
    }

    override fun dismissNotice() {
        _lastNotice.value = null
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(IDLE_UNLOAD_DELAY_MS)
            if (!stateMutex.isLocked && _state.value is LocalEngineState.Loaded) {
                unloadModel()
                _lastNotice.value = "Unloaded idle local GGUF model to save memory."
            }
        }
    }

    private fun cancelIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = null
    }

    private fun chooseWorkerThreads(): Int {
        val cores = Runtime.getRuntime().availableProcessors().coerceAtLeast(2)
        return when {
            cores >= 8 -> 4
            cores >= 4 -> 3
            else -> 2
        }
    }

    private fun formatLoadFailure(spec: LocalModelSpec, file: File, error: Throwable): String {
        val msg = error.message.orEmpty()
        return when {
            error is UnsatisfiedLinkError ->
                "Native GGUF runtime unavailable on this ABI: ${msg.ifBlank { "missing library" }}"
            error is OutOfMemoryError || msg.contains("memory", ignoreCase = true) || msg.contains("alloc", ignoreCase = true) ->
                "Not enough free RAM to load ${spec.displayName}. Try lowering Context Window in Local Models or closing other apps."
            else ->
                "Could not load ${file.name}: ${msg.ifBlank { error::class.java.simpleName }}"
        }
    }

    companion object {
        const val DEFAULT_BATCH_SIZE = 128
        const val DEFAULT_UBATCH_SIZE = 32
        private const val IDLE_UNLOAD_DELAY_MS = 3 * 60 * 1000L
    }
}
