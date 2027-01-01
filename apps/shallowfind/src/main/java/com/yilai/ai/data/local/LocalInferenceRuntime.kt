package com.yilai.ai.data.local

import android.app.Application
import android.content.Context
import com.yilai.ai.data.SettingsRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex

/**
 * Process-wide singleton owner of [ModelStoreRepository] and [HybridLocalLlmEngine] so both
 * the chat UI ([com.yilai.ai.bluetooth.LocalAiTransport]) and background [com.yilai.ai.peer.PeerInferenceService]
 * share a single resident native model session and serialize access cleanly.
 */
object LocalInferenceRuntime {

    const val ACTION_LOCAL_MODELS_CHANGED = "com.yilai.ai.ACTION_LOCAL_MODELS_CHANGED"
    const val WORKER_PACKAGE = "com.yilai.ai.worker"

    @Volatile
    private var modelStoreInstance: ModelStoreRepository? = null

    @Volatile
    private var engineInstance: HybridLocalLlmEngine? = null

    /** Serializes active generation turns (on-device UI or incoming BLE peer inference). */
    val inferenceMutex: Mutex = Mutex()

    fun getModelStore(context: Context): ModelStoreRepository {
        return modelStoreInstance ?: synchronized(this) {
            modelStoreInstance ?: ModelStoreRepository(context.applicationContext).also {
                modelStoreInstance = it
            }
        }
    }

    fun getEngine(context: Context): HybridLocalLlmEngine {
        return engineInstance ?: synchronized(this) {
            val app = context.applicationContext as Application
            val store = getModelStore(app)
            engineInstance ?: HybridLocalLlmEngine(app, store).also {
                engineInstance = it
            }
        }
    }

    /** Notifies `ShallowFind` on this device that installed local models changed on disk. */
    fun notifyWorkerModelsChanged(context: Context) {
        val appCtx = context.applicationContext
        runCatching {
            val uri = android.net.Uri.parse("content://${appCtx.packageName}.worker.provider")
            appCtx.contentResolver.call(uri, "peer.models_changed", null, null)
        }
    }

    /**
     * Resolves context size + backend preference and loads [spec] into [engine] using shared
     * crash-sentinel protection and RAM profile limits.
     */
    suspend fun loadModelSpec(
        modelStore: ModelStoreRepository,
        engine: LocalLlmEngine,
        settingsRepo: SettingsRepository,
        spec: LocalModelSpec,
        forceReload: Boolean = false,
        backendOverride: LocalBackendPref? = null,
    ): Result<LocalEngineState.Loaded> {
        val crashedId = modelStore.getCrashedLoadModelId()
        if (crashedId == spec.id) {
            return Result.failure(
                IllegalStateException(
                    "Previous attempt to load ${spec.displayName} crashed or ran out of RAM. " +
                        "Lower context size or switch to CPU in Local Model settings.",
                ),
            )
        }

        val current = engine.state.value
        if (!forceReload && current is LocalEngineState.Loaded && current.modelId == spec.id) {
            if (backendOverride == null || current.backendUsed.equals(backendOverride.name, ignoreCase = true)) {
                return Result.success(current)
            }
        }

        val file = modelStore.modelFileFor(spec)
        if (!file.isFile || file.length() < 1024L) {
            return Result.failure(IllegalStateException("Model file not found on disk: ${spec.displayName}"))
        }

        val ramProfile = modelStore.getDeviceRamProfile()
        val prefCtx = settingsRepo.localMaxContextTokens.first()
        val effectiveCtx = if (prefCtx > 0) {
            prefCtx.coerceIn(512, spec.maxContextTokens)
        } else {
            ramProfile.recommendedContextTokens.coerceIn(512, spec.maxContextTokens)
        }
        val backendPref = backendOverride ?: LocalBackendPref.fromPref(settingsRepo.localBackendPref.first())

        return engine.loadModel(
            LocalLoadConfig(
                spec = spec,
                modelFile = file,
                backendPref = backendPref,
                maxContextTokens = effectiveCtx,
                enableVision = spec.supportsVision,
            ),
        )
    }
}
