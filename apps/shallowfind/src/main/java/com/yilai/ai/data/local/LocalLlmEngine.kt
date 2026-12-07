package com.yilai.ai.data.local

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import java.io.File

sealed interface LocalEngineState {
    data object Unloaded : LocalEngineState
    data class Loading(val modelId: String, val displayName: String) : LocalEngineState
    data class Loaded(
        val modelId: String,
        val displayName: String,
        val backendUsed: String,
        val maxContextTokens: Int,
        val supportsVision: Boolean,
        val supportsThinking: Boolean,
    ) : LocalEngineState
    data class Error(val modelId: String?, val message: String) : LocalEngineState
}

sealed interface LocalStreamEvent {
    data class ReasoningDelta(val text: String) : LocalStreamEvent
    data class AnswerDelta(val text: String) : LocalStreamEvent
    data object Completed : LocalStreamEvent
    data class Failed(val message: String) : LocalStreamEvent
    data object Cancelled : LocalStreamEvent
}

data class LocalLoadConfig(
    val spec: LocalModelSpec,
    val modelFile: File,
    val backendPref: LocalBackendPref,
    val maxContextTokens: Int,
    val enableVision: Boolean,
)

data class LocalGenerateRequest(
    val systemInstruction: String,
    val history: List<LocalPromptTurn>,
    val userPrompt: String,
    val imageBytes: ByteArray? = null,
    val enableThinking: Boolean = true,
    val thinkingTokenBudget: Int = 512,
    val maxOutputTokens: Int? = null,
    val temperature: Double? = null,
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is LocalGenerateRequest) return false
        return systemInstruction == other.systemInstruction &&
            history == other.history &&
            userPrompt == other.userPrompt &&
            (imageBytes contentEquals other.imageBytes) &&
            enableThinking == other.enableThinking &&
            thinkingTokenBudget == other.thinkingTokenBudget &&
            maxOutputTokens == other.maxOutputTokens &&
            temperature == other.temperature
    }

    override fun hashCode(): Int {
        var result = systemInstruction.hashCode()
        result = 31 * result + history.hashCode()
        result = 31 * result + userPrompt.hashCode()
        result = 31 * result + (imageBytes?.contentHashCode() ?: 0)
        result = 31 * result + enableThinking.hashCode()
        result = 31 * result + thinkingTokenBudget
        result = 31 * result + (maxOutputTokens ?: 0)
        result = 31 * result + (temperature?.hashCode() ?: 0)
        return result
    }
}

/**
 * Runtime abstraction for on-device LLM inference.
 * Keeps UI, transport, and tests independent of the underlying native engine (`LiteRT-LM` today).
 */
interface LocalLlmEngine {
    val state: StateFlow<LocalEngineState>
    val lastNotice: StateFlow<String?>

    fun activeModelId(): String?
    suspend fun loadModel(config: LocalLoadConfig): Result<LocalEngineState.Loaded>
    fun generateStream(request: LocalGenerateRequest): Flow<LocalStreamEvent>
    fun cancelActiveGeneration()
    suspend fun unloadModel()
    fun onTrimMemory(level: Int)
    fun dismissNotice()
}
