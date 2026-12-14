package com.yilai.ai.worker.chat

import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.net.UnknownHostException
import javax.net.ssl.SSLException

/** A model request as the AI app hands it over (already prepared by the Mac bridge). */
data class ChatRequest(
    val model: String,
    val messages: JSONArray,
    val temperature: Double,
    val maxTokens: Int?,
    /** "off" disables thinking, "low" asks for little; anything else leaves the default. */
    val thinking: String?,
) {
    companion object {
        /** Returns null when the JSON is not a usable request. */
        fun parse(raw: String?): ChatRequest? {
            val json = runCatching { JSONObject(raw ?: return null) }.getOrNull() ?: return null
            val messages = json.optJSONArray("messages") ?: return null
            if (messages.length() == 0) return null
            val model = (if (json.isNull("model")) "" else json.optString("model", "")).ifBlank { "deepseek-chat" }
            val maxTokens = if (json.has("max_tokens") && !json.isNull("max_tokens")) json.optInt("max_tokens", 0) else 0
            return ChatRequest(
                model = model,
                messages = messages,
                temperature = json.optDouble("temperature", 0.7),
                maxTokens = maxTokens.takeIf { it > 0 },
                thinking = (if (json.isNull("thinking")) "" else json.optString("thinking", "")).takeIf { it.isNotBlank() },
            )
        }
    }
}

/**
 * Streams one chat completion from DeepSeek into a [ChatJob].
 *
 * The request body matches the Mac bridge's `LMStudioClient` so a relayed turn behaves like a
 * direct one. Error messages carry the HTTP status only: provider error bodies can echo account
 * details, and these messages end up on screen. The key and the prompt are never logged.
 */
object DeepSeekStreamer {
    const val BASE_URL = "https://api.deepseek.com"

    /** Builds OpenAI-compatible messages, merging consecutive same-role non-system entries cleanly. */
    fun buildApiMessages(rawMessages: JSONArray): Pair<JSONArray, Boolean> {
        val rawOut = mutableListOf<JSONObject>()
        var hasImage = false
        for (i in 0 until rawMessages.length()) {
            val msg = rawMessages.optJSONObject(i) ?: continue
            val role = msg.optString("role", "user")
            val b64 = if (msg.isNull("image_base64")) "" else msg.optString("image_base64", "").trim()
            val mime = (if (msg.isNull("image_media_type")) "" else msg.optString("image_media_type", "")).trim()
                .ifEmpty { "image/jpeg" }
            val rawContent = msg.opt("content")
            val nextContent: Any = if (b64.isNotEmpty() && role.equals("user", ignoreCase = true)) {
                hasImage = true
                val text = (rawContent as? String).orEmpty().ifBlank { "Please inspect the attached image." }
                JSONArray()
                    .put(JSONObject().put("type", "text").put("text", text))
                    .put(
                        JSONObject()
                            .put("type", "image_url")
                            .put("image_url", JSONObject().put("url", "data:$mime;base64,$b64")),
                    )
            } else {
                if (rawContent is JSONArray) hasImage = true
                rawContent ?: ""
            }

            val prev = rawOut.lastOrNull()
            if (prev != null && prev.optString("role") == role && !role.equals("system", ignoreCase = true)) {
                val sep = if (role.equals("assistant", ignoreCase = true)) " <break> " else "\n"
                val prevC = prev.opt("content")
                if (prevC is JSONArray || nextContent is JSONArray) {
                    val parts = JSONArray()
                    fun appendTextPart(txt: String) {
                        if (txt.isEmpty()) return
                        val lastIdx = parts.length() - 1
                        val lastPart = if (lastIdx >= 0) parts.optJSONObject(lastIdx) else null
                        if (lastPart?.optString("type") == "text") {
                            lastPart.put("text", lastPart.optString("text") + sep + txt)
                        } else {
                            parts.put(JSONObject().put("type", "text").put("text", txt))
                        }
                    }
                    fun appendAny(src: Any) {
                        if (src is JSONArray) {
                            for (j in 0 until src.length()) {
                                val elem = src.optJSONObject(j)
                                if (elem?.optString("type") == "text") {
                                    appendTextPart(elem.optString("text"))
                                } else {
                                    parts.put(src.get(j))
                                }
                            }
                        } else {
                            appendTextPart(src.toString())
                        }
                    }
                    appendAny(prevC ?: "")
                    appendAny(nextContent)
                    prev.put("content", parts)
                } else {
                    val mergedText = listOf(prevC?.toString().orEmpty(), nextContent.toString())
                        .filter { it.isNotEmpty() }
                        .joinToString(sep)
                    prev.put("content", mergedText)
                }
            } else {
                rawOut.add(JSONObject().put("role", role).put("content", nextContent))
            }
        }
        val out = JSONArray()
        rawOut.forEach { out.put(it) }
        return out to hasImage
    }

    fun buildBody(request: ChatRequest): String {
        val (apiMessages, _) = buildApiMessages(request.messages)
        val body = JSONObject()
            .put("model", request.model)
            .put("messages", apiMessages)
            .put("temperature", request.temperature)
            .put("stream", true)
            .put("stream_options", JSONObject().put("include_usage", true))
        when ((request.thinking ?: "low").lowercase()) {
            "off", "none", "disabled" -> body.put("thinking", JSONObject().put("type", "disabled"))
        }
        request.maxTokens?.let { body.put("max_tokens", it) }
        return body.toString()
    }

    /** Blocks until the stream ends. Always leaves the job finished. */
    fun run(job: ChatJob, request: ChatRequest, apiKey: String) {
        val cleanKey = com.yilai.ai.worker.WorkerSettings.sanitizeApiKey(apiKey)
        if (cleanKey.isEmpty()) {
            job.finish("no_key")
            return
        }
        // DeepSeek serves no vision model at all, so an attached photo cannot be answered here.
        // Say so instead of shipping the bytes to a model id that doesn't exist.
        val wantsImage = (0 until request.messages.length()).any { i ->
            request.messages.optJSONObject(i)?.optString("image_base64").orEmpty().isNotBlank()
        }
        if (wantsImage) {
            job.finish("no_vision")
            return
        }
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$BASE_URL/v1/chat/completions").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                // Thinking can be silent for a while; DeepSeek sends keep-alive comments meanwhile.
                readTimeout = 120_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "text/event-stream")
                setRequestProperty("Authorization", "Bearer $cleanKey")
            }
            job.connection = connection
            if (job.cancelled) return

            connection.outputStream.use { it.write(buildBody(request).toByteArray(Charsets.UTF_8)) }

            val status = connection.responseCode
            if (status !in 200..299) {
                job.finish(describeHttpFailure(status), httpStatus = status)
                return
            }
            BufferedReader(InputStreamReader(connection.inputStream, Charsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    ChatStreamParser.parseLine(line)?.let { job.apply(it) }
                }
            }
            job.finish()
        } catch (e: Exception) {
            if (job.cancelled) {
                job.finish("cancelled")
            } else {
                job.finish(describeFailure(e))
            }
        } finally {
            runCatching { connection?.disconnect() }
        }
    }

    fun describeHttpFailure(status: Int): String = when (status) {
        401 -> "DeepSeek rejected the API key (HTTP 401). Check the key in Settings or in the worker app."
        402 -> "The DeepSeek account is out of balance (HTTP 402)."
        429 -> "DeepSeek is rate-limiting this key (HTTP 429). Try again shortly."
        else -> "The model server returned HTTP $status."
    }

    fun describeFailure(e: Exception): String = when (e) {
        is UnknownHostException -> "The phone could not reach the model server (no internet connection)."
        is SocketTimeoutException -> "The model server took too long to respond."
        is SSLException -> "The secure connection to the model server failed. This network may be intercepting it."
        is IOException -> "The connection to the model server dropped (${e.javaClass.simpleName})."
        else -> "The worker could not complete the request (${e.javaClass.simpleName})."
    }
}
