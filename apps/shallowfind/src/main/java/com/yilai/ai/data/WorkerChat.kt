package com.yilai.ai.data

import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.util.Log
import com.yilai.ai.bluetooth.BleProtocol
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Runs a model request through `com.yilai.ai.worker` when the Mac bridge has no internet.
 *
 * A provider call cannot stream, so the worker exposes `chat.start` (returns a job id),
 * `chat.poll` (new text since a cursor) and `chat.cancel`; see WORKER-PROTOCOL.md §8. Nothing here
 * logs prompt or reply text, and no key is kept: whatever key is used is passed per request.
 */
class WorkerChat(private val context: Context) {

    data class Status(val ready: Boolean, val hasKey: Boolean)

    sealed interface Outcome {
        data class Done(val finishReason: String?, val billableTokens: Int) : Outcome
        /** [message] is written for the user and safe to show as-is. */
        data class Failed(val message: String, val httpStatus: Int? = null) : Outcome
    }

    // Same app, same provider: resolve against the running package id.
    private val uri: Uri = Uri.parse("content://${context.packageName}.worker.provider")
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /** Null when the worker is missing, disabled, or refuses this app. */
    fun status(): Status? = runCatching {
        context.contentResolver.acquireContentProviderClient(uri)?.use { client ->
            val reply = parse(client.call(WorkerContract.METHOD_CHAT_STATUS, null, null)) ?: return@use null
            if (reply["error"] != null) return@use null
            Status(
                ready = reply["ready"]?.jsonPrimitive?.booleanOrNull ?: false,
                hasKey = reply["hasKey"]?.jsonPrimitive?.booleanOrNull ?: false,
            )
        }
    }.getOrNull()

    /**
     * Starts the request and streams it into [onText] / [onReasoning] until it ends. Cancelling the
     * calling coroutine cancels the request on the worker too.
     */
    suspend fun run(
        request: BleProtocol.RelayRequest,
        apiKey: String?,
        onText: (String) -> Unit,
        onReasoning: (String) -> Unit,
        onOutputStarted: () -> Unit = {},
    ): Outcome = withContext(Dispatchers.IO) {
        val client = try {
            context.contentResolver.acquireContentProviderClient(uri)
        } catch (_: Throwable) { null }
            ?: return@withContext Outcome.Failed(NO_WORKER)

        var jobId: String? = null
        try {
            val started = parse(client.call(WorkerContract.METHOD_CHAT_START, requestJson(request, apiKey), null))
                ?: return@withContext Outcome.Failed(NO_WORKER)
            started["error"]?.jsonPrimitive?.contentOrNull?.let { return@withContext Outcome.Failed(explain(it)) }
            jobId = started["id"]?.jsonPrimitive?.contentOrNull
                ?: return@withContext Outcome.Failed(NO_WORKER)

            var textCursor = 0
            var reasoningCursor = 0
            var startedNotified = false
            val deadline = System.currentTimeMillis() + MAX_TURN_MS
            while (true) {
                currentCoroutineContext().ensureActive()
                if (System.currentTimeMillis() > deadline) {
                    return@withContext Outcome.Failed("The worker took too long to answer.")
                }
                val extras = Bundle().apply {
                    putInt(WorkerContract.EXTRA_TEXT_CURSOR, textCursor)
                    putInt(WorkerContract.EXTRA_REASONING_CURSOR, reasoningCursor)
                }
                val reply = parse(client.call(WorkerContract.METHOD_CHAT_POLL, jobId, extras))
                    ?: return@withContext Outcome.Failed("The worker app stopped responding.")
                reply["error"]?.jsonPrimitive?.contentOrNull?.let { err ->
                    if (reply["done"] == null) return@withContext Outcome.Failed(explain(err))
                }

                val text = reply["text"]?.jsonPrimitive?.contentOrNull.orEmpty()
                val reasoning = reply["reasoning"]?.jsonPrimitive?.contentOrNull.orEmpty()
                if (!startedNotified && (reasoning.isNotEmpty() || text.isNotEmpty())) {
                    startedNotified = true
                    onOutputStarted()
                }
                if (reasoning.isNotEmpty()) onReasoning(reasoning)
                if (text.isNotEmpty()) onText(text)
                textCursor = reply["text_length"]?.jsonPrimitive?.intOrNull ?: textCursor
                reasoningCursor = reply["reasoning_length"]?.jsonPrimitive?.intOrNull ?: reasoningCursor

                if (reply["done"]?.jsonPrimitive?.booleanOrNull == true) {
                    val failure = reply["error"]?.jsonPrimitive?.contentOrNull
                    val httpStatus = reply["http_status"]?.jsonPrimitive?.intOrNull
                    return@withContext if (failure != null) Outcome.Failed(explain(failure), httpStatus)
                    else Outcome.Done(
                        finishReason = reply["finish_reason"]?.jsonPrimitive?.contentOrNull,
                        billableTokens = reply["billable_tokens"]?.jsonPrimitive?.intOrNull ?: 0,
                    )
                }
                delay(POLL_MS)
            }
            @Suppress("UNREACHABLE_CODE")
            Outcome.Failed("unreachable")
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            // DeadObjectException when the worker process is killed mid-answer, among others.
            Log.d(TAG, "relay failed (${e.javaClass.simpleName})")
            Outcome.Failed("The worker app stopped unexpectedly.")
        } finally {
            val id = jobId
            withContext(NonCancellable) {
                if (id != null) runCatching { client.call(WorkerContract.METHOD_CHAT_CANCEL, id, null) }
                runCatching { client.close() }
            }
        }
    }

    private fun requestJson(request: BleProtocol.RelayRequest, apiKey: String?): String {
        val hasImage = request.messages.any { !it.imageBase64.isNullOrBlank() && it.role.equals("user", ignoreCase = true) }
        // Vision only exists on the Flash model. deepseek-chat answers a request that carries
        // image blocks with a 400, so an attached image moves the turn there on its own.
        val effectiveModel = if (hasImage) "deepseek-flash" else request.model
        val cleanKey = SettingsRepository.sanitizeApiKey(apiKey)
        return buildJsonObject {
            put("model", effectiveModel)
            put("messages", JsonArray(request.messages.map {
                buildJsonObject {
                    put("role", it.role)
                    put("content", it.content)
                    if (!it.imageBase64.isNullOrBlank()) {
                        put("image_base64", it.imageBase64)
                        put("image_media_type", it.imageMediaType ?: "image/jpeg")
                    }
                }
            }))
            request.temperature?.let { put("temperature", it) }
            request.maxTokens?.let { put("max_tokens", it) }
            request.thinking?.let { put("thinking", it) }
            cleanKey.takeIf { it.isNotEmpty() }?.let { put("api_key", it) }
        }.toString()
    }

    private fun parse(bundle: Bundle?): JsonObject? {
        val raw = bundle?.getString(WorkerContract.KEY_PAYLOAD) ?: return null
        return runCatching { json.parseToJsonElement(raw).jsonObject }.getOrNull()
    }

    companion object {
        private const val TAG = "WorkerChat"
        private const val POLL_MS = 80L
        private const val MAX_TURN_MS = 10 * 60_000L
        const val NO_WORKER = "The worker app isn't available."

        /** Turns a worker error code into something to show the user. Unknown text passes through. */
        fun explain(code: String): String = when (code) {
            "no_key" -> "No DeepSeek API key is set. Add one in this app's Settings, or in the worker app."
            "offline" -> "The phone has no internet connection either, so the worker can't reach the upstream server."
            "busy" -> "The worker is already answering other requests. Try again in a moment."
            "bad_request" -> "The worker couldn't read the request."
            "caller_not_allowed" -> "The worker app refused this app. Both must be signed with the same key."
            "unknown_job" -> "The worker lost track of the request."
            "cancelled" -> "The request was cancelled."
            else -> code
        }
    }
}
