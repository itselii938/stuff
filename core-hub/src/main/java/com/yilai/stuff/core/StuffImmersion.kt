package com.yilai.stuff.core

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

data class StuffImmersionState(
    val enabled: Boolean = false,
    val targetLang: String = "zh",
    val intensity: Float = 0.5f,
    val learnedWordsByLang: Map<String, Map<String, String>> = emptyMap()
) {
    val activeWords: Map<String, String>
        get() = learnedWordsByLang[targetLang].orEmpty()
}

object StuffImmersionEngine {
    private val WORD_REGEX = Regex("\\b[A-Za-z]{2,}\\b")
    private val SENSITIVE_TOKENS = setOf(
        "pin", "passcode", "password", "vault", "authenticator",
        "totp", "otp", "seed", "recovery", "biometric", "backup"
    )

    fun isExcluded(text: String): Boolean {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed.all { it.isDigit() || it in ".-+:/ " }) return true
        if (trimmed.contains("://") || trimmed.contains('/') || trimmed.contains('\\') ||
            trimmed.contains('@') || trimmed.contains("0x")
        ) return true
        val lower = trimmed.lowercase()
        return SENSITIVE_TOKENS.any { token ->
            Regex("\\b$token\\b").containsMatchIn(lower)
        }
    }

    fun apply(text: String, state: StuffImmersionState): String {
        if (!state.enabled || state.intensity <= 0f) return text
        val dict = state.activeWords
        if (dict.isEmpty() || isExcluded(text)) return text
        val threshold = (state.intensity.coerceIn(0f, 1f) * 100f).toInt()
        if (threshold <= 0) return text
        return WORD_REGEX.replace(text) { match ->
            val key = match.value.lowercase()
            val target = dict[key] ?: return@replace match.value
            val bucket = abs(key.hashCode()) % 100
            if (bucket < threshold) target else match.value
        }
    }
}

object StuffImmersionStore {
    private const val FILE_NAME = "stuff_immersion.json"
    private val _stateFlow = MutableStateFlow(StuffImmersionState())
    val stateFlow: StateFlow<StuffImmersionState> = _stateFlow.asStateFlow()

    private fun storeFile(context: Context): File =
        File(context.applicationContext.filesDir, FILE_NAME)

    fun load(context: Context): StuffImmersionState {
        val file = storeFile(context)
        if (!file.exists()) return _stateFlow.value
        val parsed = runCatching {
            val obj = JSONObject(file.readText())
            val enabled = obj.optBoolean("enabled", false)
            val lang = obj.optString("targetLang", "zh").ifBlank { "zh" }
            val intensity = obj.optDouble("intensity", 0.5).toFloat().coerceIn(0f, 1f)
            val langsObj = obj.optJSONObject("words") ?: JSONObject()
            val map = buildMap<String, Map<String, String>> {
                langsObj.keys().forEach { lKey ->
                    val wObj = langsObj.optJSONObject(lKey) ?: return@forEach
                    val wMap = buildMap<String, String> {
                        wObj.keys().forEach { en ->
                            val target = wObj.optString(en)
                            if (en.isNotBlank() && target.isNotBlank()) {
                                put(en.lowercase(), target)
                            }
                        }
                    }
                    put(lKey, wMap)
                }
            }
            StuffImmersionState(enabled, lang, intensity, map)
        }.getOrNull()
        if (parsed != null) {
            _stateFlow.value = parsed
        }
        return _stateFlow.value
    }

    private fun save(context: Context, state: StuffImmersionState) {
        _stateFlow.value = state
        runCatching {
            val root = JSONObject().apply {
                put("enabled", state.enabled)
                put("targetLang", state.targetLang)
                put("intensity", state.intensity.toDouble())
                val langsObj = JSONObject()
                state.learnedWordsByLang.forEach { (lang, words) ->
                    val wObj = JSONObject()
                    words.forEach { (k, v) -> wObj.put(k, v) }
                    langsObj.put(lang, wObj)
                }
                put("words", langsObj)
            }
            storeFile(context).writeText(root.toString())
        }
    }

    fun setConfig(
        context: Context,
        enabled: Boolean = _stateFlow.value.enabled,
        targetLang: String = _stateFlow.value.targetLang,
        intensity: Float = _stateFlow.value.intensity
    ) {
        val current = load(context)
        save(
            context,
            current.copy(
                enabled = enabled,
                targetLang = targetLang,
                intensity = intensity.coerceIn(0f, 1f)
            )
        )
    }

    fun updateLearnedWords(context: Context, lang: String, words: Map<String, String>) {
        val current = load(context)
        val merged = current.learnedWordsByLang.toMutableMap()
        merged[lang] = words.mapKeys { it.key.lowercase() }
        save(context, current.copy(learnedWordsByLang = merged))
    }
}

fun stuffImmerse(text: String): String =
    StuffImmersionEngine.apply(text, StuffImmersionStore.stateFlow.value)

@Composable
fun rememberImmersed(text: String): String {
    val state by StuffImmersionStore.stateFlow.collectAsState()
    return StuffImmersionEngine.apply(text, state)
}
