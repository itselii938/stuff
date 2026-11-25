package com.yilai.ai.data.local

import android.app.Application
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

/**
 * Coordinates both on-device backends behind [LocalLlmEngine]:
 * - `.gguf` -> [LlamaCppEngine] (llama.cpp JNI + KleidiAI + mmap + Q8_0 KV)
 * - `.litertlm` / `.task` -> [LiteRtLlmEngine] (LiteRT-LM)
 *
 * Strictly enforces single-residency: switching formats unloads the inactive backend first
 * so two model weights/KV caches are never resident in memory simultaneously.
 */
@OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
class HybridLocalLlmEngine(
    private val liteRtEngine: LocalLlmEngine,
    private val llamaEngine: LocalLlmEngine,
) : LocalLlmEngine {

    constructor(
        application: Application,
        modelStore: ModelStoreRepository,
    ) : this(
        liteRtEngine = LiteRtLlmEngine(application, modelStore),
        llamaEngine = LlamaCppEngine(application, modelStore),
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
    private val switchMutex = Mutex()
    private val activeEngineFlow = MutableStateFlow(liteRtEngine)

    private val _state = MutableStateFlow<LocalEngineState>(LocalEngineState.Unloaded)
    override val state: StateFlow<LocalEngineState> = _state.asStateFlow()

    private val _lastNotice = MutableStateFlow<String?>(null)
    override val lastNotice: StateFlow<String?> = _lastNotice.asStateFlow()

    init {
        scope.launch {
            activeEngineFlow.flatMapLatest { it.state }.collect { _state.value = it }
        }
        scope.launch {
            combine(liteRtEngine.lastNotice, llamaEngine.lastNotice) { liteNotice, llamaNotice ->
                llamaNotice ?: liteNotice
            }.collect { _lastNotice.value = it }
        }
    }

    override fun activeModelId(): String? = activeEngineFlow.value.activeModelId()

    override suspend fun loadModel(config: LocalLoadConfig): Result<LocalEngineState.Loaded> =
        switchMutex.withLock {
            val target = selectEngineFor(config)
            val other = if (target === llamaEngine) liteRtEngine else llamaEngine

            if (other.activeModelId() != null || other.state.value !is LocalEngineState.Unloaded) {
                other.unloadModel()
            }
            activeEngineFlow.value = target
            target.loadModel(config)
        }

    override fun generateStream(request: LocalGenerateRequest): Flow<LocalStreamEvent> =
        activeEngineFlow.value.generateStream(request)

    override fun cancelActiveGeneration() {
        liteRtEngine.cancelActiveGeneration()
        llamaEngine.cancelActiveGeneration()
    }

    override suspend fun unloadModel() {
        switchMutex.withLock {
            liteRtEngine.unloadModel()
            llamaEngine.unloadModel()
        }
    }

    override fun onTrimMemory(level: Int) {
        activeEngineFlow.value.onTrimMemory(level)
    }

    override fun dismissNotice() {
        liteRtEngine.dismissNotice()
        llamaEngine.dismissNotice()
    }

    internal fun selectEngineFor(config: LocalLoadConfig): LocalLlmEngine {
        val fileName = config.modelFile.name.ifBlank {
            config.spec.localFileName ?: config.spec.fileName
        }
        return if (fileName.endsWith(".gguf", ignoreCase = true)) {
            llamaEngine
        } else {
            liteRtEngine
        }
    }
}
