package com.eli.feedback.data

import android.content.Context
import com.eli.feedback.domain.FeedbackKind
import com.eli.feedback.domain.FeedbackLogic
import com.eli.feedback.domain.FeedbackPoll
import com.eli.feedback.domain.FeedbackSubmissionRecord
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.UUID
import java.util.concurrent.TimeUnit

class FeedbackRepository(private val context: Context) {

    private val http = OkHttpClient.Builder()
        .connectTimeout(12, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .writeTimeout(15, TimeUnit.SECONDS)
        .build()

    private val historyFile: File
        get() = File(context.filesDir, "feedback_history.json")

    suspend fun loadHistory(): List<FeedbackSubmissionRecord> = withContext(Dispatchers.IO) {
        runCatching {
            if (!historyFile.exists()) emptyList()
            else FeedbackLogic.parseHistoryJson(historyFile.readText())
        }.getOrDefault(emptyList())
    }

    suspend fun clearHistory(): List<FeedbackSubmissionRecord> = withContext(Dispatchers.IO) {
        runCatching { historyFile.delete() }
        emptyList()
    }

    private fun saveHistorySync(records: List<FeedbackSubmissionRecord>) {
        runCatching {
            val tmp = File(context.filesDir, "feedback_history.json.tmp")
            tmp.writeText(FeedbackLogic.encodeHistoryJson(records.take(50)))
            if (!tmp.renameTo(historyFile)) {
                historyFile.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    suspend fun fetchPolls(workerUrl: String): Result<List<FeedbackPoll>> = withContext(Dispatchers.IO) {
        runCatching {
            val base = workerUrl.trim().trimEnd('/')
            require(base.startsWith("http://") || base.startsWith("https://")) {
                "Invalid Feedback server URL."
            }
            val req = Request.Builder().url("$base/polls").get().build()
            http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(body).optString("error") }.getOrNull().orEmpty()
                    error(msg.ifBlank { "Unable to load polls (${resp.code})." })
                }
                FeedbackLogic.parsePollsJson(body)
            }
        }
    }

    suspend fun votePoll(workerUrl: String, pollId: String, optionId: String): Result<FeedbackPoll> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = workerUrl.trim().trimEnd('/')
                require(base.startsWith("http://") || base.startsWith("https://")) {
                    "Invalid Feedback server URL."
                }
                val encodedPollId = URLEncoder.encode(pollId, "UTF-8")
                val payload = JSONObject().put("optionId", optionId).toString()
                val req = Request.Builder()
                    .url("$base/polls/$encodedPollId/vote")
                    .post(payload.toRequestBody(JSON_MEDIA_TYPE))
                    .build()
                http.newCall(req).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        val msg = runCatching { JSONObject(body).optString("error") }.getOrNull().orEmpty()
                        error(msg.ifBlank { "Unable to record vote (${resp.code})." })
                    }
                    FeedbackLogic.parseSinglePollJson(body) ?: error("Invalid poll response from server.")
                }
            }
        }

    suspend fun submitFeedback(
        workerUrl: String,
        kind: FeedbackKind,
        title: String,
        details: String,
        device: String,
        appVersion: String,
        diagnosticsBlock: String?
    ): Result<FeedbackSubmissionRecord> = withContext(Dispatchers.IO) {
        runCatching {
            val base = workerUrl.trim().trimEnd('/')
            require(base.startsWith("http://") || base.startsWith("https://")) {
                "Invalid Feedback server URL."
            }
            val cleanTitle = title.trim().take(FeedbackLogic.MAX_TITLE_CHARS)
            val composedDetails = FeedbackLogic.composeDetailsWithDiagnostics(
                details = details,
                diagnosticsBlock = diagnosticsBlock
            )
            val wireType = kind.wireValue
            val payload = JSONObject()
                .put("type", wireType)
                .put("category", kind.wireValue)
                .put("title", cleanTitle)
                .put("details", composedDetails)
                .put("device", device)
                .put("appVersion", appVersion)
            if (!diagnosticsBlock.isNullOrBlank()) {
                payload.put("diagnostics", diagnosticsBlock.take(1500))
            }

            val req = Request.Builder()
                .url("$base/submit")
                .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
                .build()
            val submittedId = http.newCall(req).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val msg = runCatching { JSONObject(body).optString("error") }.getOrNull().orEmpty()
                    error(msg.ifBlank { "Unable to send feedback (${resp.code})." })
                }
                runCatching { JSONObject(body).optString("id") }.getOrNull()
                    ?.takeIf { it.isNotBlank() }
                    ?: UUID.randomUUID().toString()
            }

            val record = FeedbackSubmissionRecord(
                id = submittedId,
                kind = kind,
                title = cleanTitle,
                details = details.trim(),
                includedDiagnostics = !diagnosticsBlock.isNullOrBlank(),
                createdAtMs = System.currentTimeMillis()
            )
            val existing = if (historyFile.exists()) {
                FeedbackLogic.parseHistoryJson(runCatching { historyFile.readText() }.getOrDefault(""))
            } else emptyList()
            saveHistorySync(listOf(record) + existing)
            record
        }
    }

    companion object {
        const val DEFAULT_WORKER_URL = "https://stuff-feedback-worker.elicampbell938.workers.dev"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()
    }
}
