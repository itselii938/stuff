package com.yilai.ai.peer

import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Binder
import android.os.IBinder
import android.os.PowerManager
import android.os.Process
import android.util.Base64
import android.util.Log
import com.yilai.ai.data.SettingsRepository
import com.yilai.ai.data.local.LocalBackendPref
import com.yilai.ai.data.local.LocalEngineState
import com.yilai.ai.data.local.LocalGenerateRequest
import com.yilai.ai.data.local.LocalInferenceRuntime
import com.yilai.ai.data.local.LocalModelSpec
import com.yilai.ai.data.local.LocalPromptBudgeter
import com.yilai.ai.data.local.LocalPromptTurn
import com.yilai.ai.data.local.LocalStreamEvent
import com.yilai.ai.data.local.LocalToolsMode
import com.yilai.ai.data.local.ModelInstallStatus
import com.yilai.ai.data.local.RamFitEstimator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

/**
 * Bound AIDL service exposed exclusively to signature-matched `com.yilai.ai.worker`.
 *
 * Lets Device 1 (`ShallowFind`) enumerate downloaded local models (`Gemma 4`, etc.) and execute
 * background inference via [LocalInferenceRuntime] while streaming reasoning/answer deltas back
 * over BLE without bringing Device 1's UI to the foreground.
 */
class PeerInferenceService : Service() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val modelStore by lazy { LocalInferenceRuntime.getModelStore(applicationContext) }
    private val engine by lazy { LocalInferenceRuntime.getEngine(applicationContext) }
    private val settingsRepo by lazy { SettingsRepository(applicationContext) }

    private val activeJobs = ConcurrentHashMap<String, Job>()
    private val jobLock = Any()
    @Volatile private var activeRequestId: String? = null
    @Volatile private var idleUnloadJob: Job? = null

    private val binder = object : IPeerInferenceService.Stub() {

        override fun getModelsJson(): String {
            enforceAuthorizedCaller()
            return buildModelsPayload().toString()
        }

        override fun startInference(requestJson: String?, callback: IPeerStreamCallback?): Boolean {
            enforceAuthorizedCaller()
            if (callback == null || requestJson.isNullOrBlank()) return false

            val parsed = runCatching { JSONObject(requestJson) }.getOrNull() ?: return false
            val requestId = parsed.optString("request_id", "").trim()
            val modelId = parsed.optString("model_id", "").trim()
            if (requestId.isEmpty() || modelId.isEmpty()) return false

            if (!LocalInferenceRuntime.inferenceMutex.tryLock()) {
                runCatching {
                    callback.onError(requestId, "busy", "This device is already running local inference.")
                }
                return false
            }

            idleUnloadJob?.cancel()
            activeRequestId = requestId

            val job = scope.launch {
                runPeerInference(requestId, modelId, parsed, callback)
            }
            activeJobs[requestId] = job
            return true
        }

        override fun cancelInference(requestId: String?) {
            enforceAuthorizedCaller()
            val targetId = requestId?.trim().orEmpty()
            synchronized(jobLock) {
                if (targetId.isEmpty() || targetId == activeRequestId) {
                    engine.cancelActiveGeneration()
                }
            }
            if (targetId.isNotEmpty()) {
                activeJobs.remove(targetId)?.cancel()
            } else {
                activeJobs.values.forEach { it.cancel() }
                activeJobs.clear()
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onDestroy() {
        activeJobs.values.forEach { it.cancel() }
        activeJobs.clear()
        idleUnloadJob?.cancel()
        engine.cancelActiveGeneration()
        scope.cancel()
        super.onDestroy()
    }

    private fun enforceAuthorizedCaller() {
        val uid = Binder.getCallingUid()
        if (uid == Process.myUid()) return
        val packages = packageManager.getPackagesForUid(uid).orEmpty()
        val sigMatch = packages.contains(LocalInferenceRuntime.WORKER_PACKAGE) &&
            packageManager.checkSignatures(uid, Process.myUid()) == PackageManager.SIGNATURE_MATCH
        if (!sigMatch) {
            throw SecurityException("Unauthorized caller UID=$uid")
        }
    }

    private fun buildModelsPayload(): JSONObject {
        val profile = modelStore.getDeviceRamProfile()
        val entries = modelStore.buildEntries().filter { it.status == ModelInstallStatus.INSTALLED }
        val loadedState = engine.state.value as? LocalEngineState.Loaded

        val modelsArr = JSONArray()
        for (entry in entries) {
            val fit = RamFitEstimator.assessFit(entry.spec, profile)
            modelsArr.put(
                JSONObject().apply {
                    put("id", entry.spec.id)
                    put("display_name", entry.spec.displayName)
                    put("format", entry.spec.modelFormat().name.lowercase(Locale.US))
                    put("supports_vision", entry.spec.supportsVision)
                    put("supports_thinking", entry.spec.supportsThinking)
                    put("max_context_tokens", entry.spec.maxContextTokens)
                    put("min_total_ram_mb", entry.spec.minTotalRamMb)
                    put("estimated_runtime_ram_mb", entry.spec.estimatedRuntimeRamMb)
                    put("ram_fit", fit.name.lowercase(Locale.US))
                },
            )
        }

        return JSONObject().apply {
            put("busy", LocalInferenceRuntime.inferenceMutex.isLocked)
            put("active_model_id", loadedState?.modelId ?: JSONObject.NULL)
            put("ram_total_mb", profile.totalRamMb)
            put("ram_avail_mb", profile.availableRamMb)
            put("models", modelsArr)
        }
    }

    private suspend fun runPeerInference(
        requestId: String,
        modelId: String,
        reqJson: JSONObject,
        callback: IPeerStreamCallback,
    ) {
        val pm = getSystemService(PowerManager::class.java)
        val wakeLock = runCatching {
            pm?.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "ShallowFind:PeerInference:$requestId")?.apply {
                setReferenceCounted(false)
                acquire(WAKE_LOCK_TIMEOUT_MS)
            }
        }.getOrNull()

        val startedAt = System.currentTimeMillis()
        try {
            val spec = resolveInstalledSpec(modelId)
            if (spec == null) {
                runCatching {
                    callback.onError(requestId, "model_not_found", "Requested model '$modelId' is not installed on this device.")
                }
                return
            }

            val loadedResult = loadWithBackgroundCpuFallback(spec, pm)
            val loaded = loadedResult.getOrNull()
            if (loaded == null) {
                val errMsg = loadedResult.exceptionOrNull()?.message ?: "Failed to load ${spec.displayName} in background."
                runCatching { callback.onError(requestId, "load_failed", errMsg) }
                return
            }

            val historyArr = reqJson.optJSONArray("messages")
            val historyTurns = mutableListOf<LocalPromptTurn>()
            var lastPrompt = reqJson.optString("prompt", "")
            var imageBase64 = reqJson.optString("image_base64", "").trim()
            if (historyArr != null && historyArr.length() > 0) {
                val rawList = mutableListOf<LocalPromptTurn>()
                for (i in 0 until historyArr.length()) {
                    val item = historyArr.optJSONObject(i) ?: continue
                    val role = item.optString("role", "user")
                    val content = item.optString("content", "")
                    if (role.equals("user", ignoreCase = true)) {
                        val itemB64 = item.optString("image_base64", "").trim()
                        if (itemB64.isNotEmpty()) imageBase64 = itemB64
                    }
                    if (role.equals("system", ignoreCase = true)) continue
                    if (content.isNotBlank()) {
                        val prev = rawList.lastOrNull()
                        if (prev != null && prev.role.equals(role, ignoreCase = true)) {
                            val sep = if (role.equals("assistant", ignoreCase = true)) " <break> " else "\n"
                            rawList[rawList.size - 1] = LocalPromptTurn(prev.role, "${prev.content}$sep$content")
                        } else {
                            rawList.add(LocalPromptTurn(role, content))
                        }
                    }
                }
                if (rawList.isNotEmpty() && rawList.last().role.equals("user", ignoreCase = true)) {
                    lastPrompt = rawList.last().content
                    historyTurns.addAll(rawList.dropLast(1))
                } else {
                    historyTurns.addAll(rawList)
                }
            }

            val imageBytes = if (imageBase64.isNotEmpty() && loaded.supportsVision) {
                runCatching { Base64.decode(imageBase64, Base64.DEFAULT) }.getOrNull()
            } else {
                null
            }

            val systemPromptRaw = reqJson.optString("system_prompt", "").trim()
            val baseSystemPrompt = if (systemPromptRaw.isNotEmpty()) {
                systemPromptRaw
            } else {
                val timeSummary = SimpleDateFormat("EEE yyyy-MM-dd HH:mm", Locale.US).format(Date())
                LocalPromptBudgeter.buildSystemPrompt(
                    toolsMode = LocalToolsMode.OFF,
                    allowedClientTools = emptyList(),
                    supportsVision = loaded.supportsVision && imageBytes != null,
                    textingMode = false,
                    deviceTimeSummary = timeSummary,
                )
            }

            val maxTokens = reqJson.optInt("max_tokens", -1).takeIf { it > 0 }
            val temp = reqJson.optDouble("temperature", Double.NaN).takeIf { !it.isNaN() }
            val thinkingArg = reqJson.optString("thinking", "low")
            val enableThinking = !thinkingArg.equals("off", ignoreCase = true)

            val reservedOut = (maxTokens ?: 512).coerceIn(256, loaded.maxContextTokens / 2)
            val budgeted = LocalPromptBudgeter.buildPrompt(
                systemInstruction = baseSystemPrompt,
                history = historyTurns,
                currentUserPrompt = lastPrompt,
                maxContextTokens = loaded.maxContextTokens,
                reservedOutputTokens = reservedOut,
            )

            val genReq = LocalGenerateRequest(
                systemInstruction = budgeted.systemInstruction,
                history = budgeted.historyTurns,
                userPrompt = budgeted.currentPrompt,
                imageBytes = imageBytes,
                enableThinking = enableThinking && loaded.supportsThinking,
                thinkingTokenBudget = (loaded.maxContextTokens / 4).coerceIn(256, 768),
                maxOutputTokens = maxTokens,
                temperature = temp,
            )

            var streamFailure: String? = null
            var cancelled = false
            var approxTokens = 0

            engine.generateStream(genReq).collect { event ->
                when (event) {
                    is LocalStreamEvent.ReasoningDelta -> {
                        if (event.text.isNotEmpty()) {
                            runCatching { callback.onReasoning(requestId, event.text) }
                        }
                    }
                    is LocalStreamEvent.AnswerDelta -> {
                        if (event.text.isNotEmpty()) {
                            approxTokens++
                            runCatching { callback.onAnswer(requestId, event.text) }
                        }
                    }
                    is LocalStreamEvent.Failed -> streamFailure = event.message
                    LocalStreamEvent.Cancelled -> cancelled = true
                    LocalStreamEvent.Completed -> Unit
                }
            }

            if (cancelled) {
                runCatching { callback.onError(requestId, "cancelled", "Generation cancelled.") }
            } else if (streamFailure != null) {
                runCatching { callback.onError(requestId, "inference_failed", streamFailure) }
            } else {
                val elapsedMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(1L)
                runCatching {
                    callback.onDone(requestId, "stop", loaded.backendUsed, approxTokens, elapsedMs)
                }
            }
        } catch (_: CancellationException) {
            engine.cancelActiveGeneration()
            runCatching { callback.onError(requestId, "cancelled", "Generation cancelled.") }
        } catch (t: Throwable) {
            Log.e(TAG, "Peer inference crashed cleanly", t)
            runCatching { callback.onError(requestId, "internal_error", t.message ?: "Peer inference error") }
        } finally {
            activeJobs.remove(requestId)
            if (activeRequestId == requestId) activeRequestId = null
            runCatching { if (wakeLock?.isHeld == true) wakeLock.release() }
            if (LocalInferenceRuntime.inferenceMutex.isLocked) {
                runCatching { LocalInferenceRuntime.inferenceMutex.unlock() }
            }
            scheduleIdleUnload()
        }
    }

    private suspend fun loadWithBackgroundCpuFallback(
        spec: LocalModelSpec,
        pm: PowerManager?,
    ): Result<LocalEngineState.Loaded> {
        val first = LocalInferenceRuntime.loadModelSpec(
            modelStore = modelStore,
            engine = engine,
            settingsRepo = settingsRepo,
            spec = spec,
            forceReload = false,
            backendOverride = null,
        )
        if (first.isSuccess) return first

        val pref = LocalBackendPref.fromPref(settingsRepo.localBackendPref.first())
        val screenOff = pm != null && !pm.isInteractive
        // Many Android GPUs suspend OpenCL/Vulkan shader allocations when the screen is off.
        if (pref != LocalBackendPref.CPU) {
            Log.w(TAG, "Background load (${if (screenOff) "screen off" else "bg"}) failed for ${spec.id}; retrying CPU backend")
            if (modelStore.getCrashedLoadModelId() == spec.id) {
                modelStore.clearCrashSentinel()
            }
            return LocalInferenceRuntime.loadModelSpec(
                modelStore = modelStore,
                engine = engine,
                settingsRepo = settingsRepo,
                spec = spec,
                forceReload = true,
                backendOverride = LocalBackendPref.CPU,
            )
        }
        return first
    }

    private fun resolveInstalledSpec(modelId: String): LocalModelSpec? {
        val installed = modelStore.buildEntries().filter { it.status == ModelInstallStatus.INSTALLED }
        return installed.firstOrNull { it.spec.id == modelId }?.spec
    }

    private fun scheduleIdleUnload() {
        idleUnloadJob?.cancel()
        idleUnloadJob = scope.launch {
            delay(IDLE_UNLOAD_DELAY_MS)
            if (!LocalInferenceRuntime.inferenceMutex.isLocked && activeJobs.isEmpty()) {
                engine.unloadModel()
                Log.d(TAG, "Unloaded idle local model after peer cooldown")
            }
        }
    }

    companion object {
        private const val TAG = "PeerInferenceService"
        private const val WAKE_LOCK_TIMEOUT_MS = 10 * 60 * 1000L
        private const val IDLE_UNLOAD_DELAY_MS = 5 * 60 * 1000L
    }
}
