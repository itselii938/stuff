package com.yilai.ai.data

import com.yilai.ai.bluetooth.BleProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

/**
 * Direct HTTPS SSE client for `https://api.deepseek.com/chat/completions`.
 *
 * Used strictly as an on-device fallback for Temp Chat when the Mac bridge cannot be contacted
 * and `com.yilai.ai.worker` is not installed or unavailable, using the user's own DeepSeek API key
 * from Settings. Never persists history, memory, or keys.
 */
object DirectDeepSeekClient {

    sealed interface Outcome {
        data class Done(val finishReason: String?) : Outcome
        data class Failed(val message: String, val httpStatus: Int? = null) : Outcome
    }

    private const val ENDPOINT = "https://api.deepseek.com/chat/completions"
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    fun buildRequestBody(
        model: String,
        messages: List<BleProtocol.ChatMessagePayload>,
        temperature: Double = 0.7,
        thinking: String = "low",
    ): String {
        val normalized = BleProtocol.mergeConsecutiveMessages(messages)
        val hasImage = normalized.any { !it.imageBase64.isNullOrBlank() && it.role.equals("user", ignoreCase = true) }
        // Vision only exists on the Flash model. deepseek-chat answers a request that carries
        // image blocks with a 400, so an attached image moves the turn there on its own.
        val effectiveModel = if (hasImage) "deepseek-flash" else model
        return buildJsonObject {
            put("model", effectiveModel)
            put(
                "messages",
                JsonArray(
                    normalized.map { msg ->
                        buildJsonObject {
                            put("role", msg.role)
                            val b64 = msg.imageBase64?.takeIf { it.isNotBlank() }
                            if (b64 != null && msg.role.equals("user", ignoreCase = true)) {
                                val mime = msg.imageMediaType?.takeIf { it.isNotBlank() } ?: "image/jpeg"
                                put(
                                    "content",
                                    JsonArray(
                                        listOf(
                                            buildJsonObject {
                                                put("type", "text")
                                                put("text", msg.content.ifBlank { "Please inspect the attached image." })
                                            },
                                            buildJsonObject {
                                                put("type", "image_url")
                                                put(
                                                    "image_url",
                                                    buildJsonObject { put("url", "data:$mime;base64,$b64") },
                                                )
                                            },
                                        ),
                                    ),
                                )
                            } else {
                                put("content", msg.content)
                            }
                        }
                    },
                ),
            )
            put("stream", true)
            put("temperature", temperature)
            if (thinking.equals("off", ignoreCase = true)) {
                put("thinking", buildJsonObject { put("type", "disabled") })
            }
        }.toString()
    }

    suspend fun stream(
        apiKey: String,
        model: String,
        messages: List<BleProtocol.ChatMessagePayload>,
        temperature: Double = 0.7,
        thinking: String = "low",
        onText: suspend (String) -> Unit,
        onReasoning: suspend (String) -> Unit,
        onOutputStarted: () -> Unit = {},
    ): Outcome = withContext(Dispatchers.IO) {
        val cleanKey = SettingsRepository.sanitizeApiKey(apiKey)
        if (cleanKey.isEmpty()) {
            return@withContext Outcome.Failed("No valid DeepSeek API key is saved in Settings.")
        }
        val body = buildRequestBody(model, messages, temperature, thinking)

        val bytes = body.toByteArray(StandardCharsets.UTF_8)
        var conn: HttpURLConnection? = null
        try {
            val connection = (URL(ENDPOINT).openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 180_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $cleanKey")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "text/event-stream")
                setFixedLengthStreamingMode(bytes.size)
            }
            conn = connection
            connection.outputStream.use { it.write(bytes) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val errText = runCatching {
                    connection.errorStream?.bufferedReader(StandardCharsets.UTF_8)?.readText()
                }.getOrNull().orEmpty()
                val msg = when (code) {
                    401, 403 -> "The DeepSeek API key in Settings was rejected (HTTP $code)."
                    402 -> "DeepSeek API quota or balance exhausted (HTTP 402)."
                    429 -> "DeepSeek rate limit reached (HTTP 429). Try again in a moment."
                    else -> extractApiError(errText) ?: "DeepSeek returned HTTP $code."
                }
                return@withContext Outcome.Failed(msg, httpStatus = code)
            }

            var finishReason: String? = null
            var startedNotified = false
            BufferedReader(connection.inputStream.reader(StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = reader.readLine() ?: break
                    val trimmed = line.trim()
                    if (!trimmed.startsWith("data:")) continue
                    val payload = trimmed.removePrefix("data:").trim()
                    if (payload == "[DONE]") break
                    val chunk = runCatching { json.parseToJsonElement(payload).jsonObject }.getOrNull() ?: continue
                    val choices = chunk["choices"]?.jsonArray ?: continue
                    for (choiceEl in choices) {
                        val choice = choiceEl.jsonObject
                        choice["finish_reason"]?.jsonPrimitive?.contentOrNull?.let { finishReason = it }
                        val delta = choice["delta"]?.jsonObject ?: continue
                        val reasoning = delta["reasoning_content"]?.jsonPrimitive?.contentOrNull
                        if (!reasoning.isNullOrEmpty()) {
                            if (!startedNotified) {
                                startedNotified = true
                                onOutputStarted()
                            }
                            onReasoning(reasoning)
                        }
                        val content = delta["content"]?.jsonPrimitive?.contentOrNull
                        if (!content.isNullOrEmpty()) {
                            if (!startedNotified) {
                                startedNotified = true
                                onOutputStarted()
                            }
                            onText(content)
                        }
                    }
                }
            }
            Outcome.Done(finishReason)
        } catch (ce: CancellationException) {
            runCatching { conn?.disconnect() }
            throw ce
        } catch (t: Throwable) {
            Outcome.Failed(
                "Could not reach DeepSeek directly from this phone (${t.javaClass.simpleName}). " +
                    "Check Wi-Fi / mobile data or your API key in Settings."
            )
        } finally {
            runCatching { conn?.disconnect() }
        }
    }

    private fun extractApiError(raw: String): String? = runCatching {
        val obj = json.parseToJsonElement(raw).jsonObject
        obj["error"]?.jsonObject?.get("message")?.jsonPrimitive?.contentOrNull
            ?: obj["error"]?.jsonPrimitive?.contentOrNull
    }.getOrNull()
}
