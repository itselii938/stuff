package com.yilai.stuff.core

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets

sealed class StuffAiResult {
    data class Success(val text: String, val estimatedTokens: Int) : StuffAiResult()
    data class Disabled(val reason: String) : StuffAiResult()
    data class Error(val message: String) : StuffAiResult()
}

/**
 * Shared AI backend broker for all Stuff mini-apps (e.g. Email rewrites, Health/Pao summaries,
 * Keyboard predictions). Enforces master & per-app AI toggles and tracks weekly quota usage
 * into the shared Stuff quota pool.
 */
object StuffAiBroker {

    suspend fun complete(
        context: Context,
        appId: String,
        prompt: String,
        systemPrompt: String? = null,
        maxTokens: Int = 512,
        temperature: Double = 0.4
    ): StuffAiResult = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        if (!state.aiFeaturesEnabled) {
            return@withContext StuffAiResult.Disabled("AI features are turned off in Stuff Settings.")
        }
        if (appId in state.aiDisabledAppIds) {
            return@withContext StuffAiResult.Disabled("AI features are disabled for this mini-app.")
        }
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) {
            return@withContext StuffAiResult.Error("Sign in to ShallowFind to enable cloud AI features.")
        }

        val messages = JSONArray().apply {
            if (!systemPrompt.isNullOrBlank()) {
                put(JSONObject().put("role", "system").put("content", systemPrompt))
            }
            put(JSONObject().put("role", "user").put("content", prompt))
        }
        val body = JSONObject().apply {
            put("messages", messages)
            put("max_tokens", maxTokens)
            put("temperature", temperature)
            put("source_app", appId)
        }.toString()

        val baseUrl = state.aiWorkerBaseUrl.trimEnd('/')
        var connection: HttpURLConnection? = null
        try {
            val bytes = body.toByteArray(StandardCharsets.UTF_8)
            connection = (URL("$baseUrl/ai/chat").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 45_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "text/event-stream")
                setFixedLengthStreamingMode(bytes.size)
            }
            connection.outputStream.use { it.write(bytes) }
            val code = connection.responseCode
            if (code !in 200..299) {
                val errBody = runCatching { connection.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                return@withContext StuffAiResult.Error(
                    errBody.ifBlank { "AI request failed (HTTP $code)" }
                )
            }

            val output = StringBuilder()
            BufferedReader(connection.inputStream.reader(StandardCharsets.UTF_8)).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    if (!line.startsWith("data:")) continue
                    val payload = line.removePrefix("data:").trim()
                    if (payload == "[DONE]") break
                    runCatching {
                        val obj = JSONObject(payload)
                        val tokenChunk = obj.optString("token", "")
                            .ifEmpty { obj.optString("content", "") }
                            .ifEmpty {
                                obj.optJSONArray("choices")
                                    ?.optJSONObject(0)
                                    ?.optJSONObject("delta")
                                    ?.optString("content", "")
                                    .orEmpty()
                            }
                        if (tokenChunk.isNotEmpty()) output.append(tokenChunk)
                    }
                }
            }
            val text = output.toString().trim()
            val estTokens = ((prompt.length + text.length) / 4).coerceAtLeast(1)
            StuffHubPrefs.recordAiUsage(context, appId, estTokens)
            runCatching { refreshUsage(context) }
            StuffAiResult.Success(text = text, estimatedTokens = estTokens)
        } catch (t: Throwable) {
            StuffAiResult.Error(t.message ?: "Unable to reach AI backend")
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun summarize(context: Context, appId: String, text: String): StuffAiResult =
        complete(
            context = context,
            appId = appId,
            prompt = text,
            systemPrompt = "Summarize the following concisely in plain text.",
            maxTokens = 320,
            temperature = 0.3
        )

    suspend fun rewrite(
        context: Context,
        appId: String,
        text: String,
        tone: String = "clear and concise"
    ): StuffAiResult =
        complete(
            context = context,
            appId = appId,
            prompt = text,
            systemPrompt = "Rewrite the following in a $tone tone. Return only the rewritten text.",
            maxTokens = 512,
            temperature = 0.4
        )

    suspend fun predictNext(context: Context, appId: String, textBeforeCursor: String): StuffAiResult =
        complete(
            context = context,
            appId = appId,
            prompt = textBeforeCursor,
            systemPrompt = "Predict the next few words or short completion naturally. Return only the continuation.",
            maxTokens = 48,
            temperature = 0.25
        )

    suspend fun refreshUsage(context: Context): Boolean = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) return@withContext false
        val baseUrl = state.aiWorkerBaseUrl.trimEnd('/')
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$baseUrl/ai/usage").openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 10_000
                readTimeout = 15_000
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Accept", "application/json")
            }
            if (connection.responseCode !in 200..299) return@withContext false
            val raw = connection.inputStream.bufferedReader(StandardCharsets.UTF_8).readText()
            val root = JSONObject(raw)
            StuffHubPrefs.updateAiQuotaSnapshot(
                context = context,
                fiveHourTokens = root.optInt("fiveHourTokens", 0),
                fiveHourLimit = root.optInt("fiveHourLimit", 0),
                fiveHourResetIn = root.optDouble("fiveHourResetIn", 0.0),
                weekTokens = root.optInt("weekTokens", 0),
                weekLimit = root.optInt("weekLimit", 0),
                weekResetIn = root.optDouble("weekResetIn", 0.0)
            )
            true
        } catch (_: Throwable) {
            false
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun authenticate(
        context: Context,
        username: String,
        password: String,
        isRegister: Boolean,
        onRecoveryCode: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        val baseUrl = state.aiWorkerBaseUrl.trimEnd('/')
        val endpoint = if (isRegister) "/ai/auth/register" else "/ai/auth/login"
        val deviceId = runCatching { com.yilai.stuff.core.telemetry.StuffTelemetry.installId(context) }
            .getOrNull().orEmpty()
        val deviceName = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        var connection: HttpURLConnection? = null
        try {
            val payload = JSONObject().apply {
                put("username", username.trim())
                put("password", password)
                if (deviceId.isNotBlank()) {
                    put("device_id", deviceId)
                    put("device_name", deviceName)
                }
            }.toString().toByteArray(StandardCharsets.UTF_8)
            connection = (URL("$baseUrl$endpoint").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(payload.size)
            }
            connection.outputStream.use { it.write(payload) }
            val code = connection.responseCode
            val raw = runCatching {
                (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(StandardCharsets.UTF_8)?.readText()
            }.getOrNull().orEmpty()
            val obj = runCatching { JSONObject(raw) }.getOrNull()
            val ok = code in 200..299 && (obj?.optBoolean("ok", true) == true)
            val token = obj?.optString("token", "").orEmpty()
            if (!ok || token.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException(obj?.optString("error")?.takeIf { it.isNotBlank() } ?: "Authentication failed")
                )
            }
            val resolvedUser = obj?.optString("username")?.takeIf { it.isNotBlank() } ?: username.trim()
            obj?.optString("recoveryCode")?.takeIf { it.isNotBlank() }?.let { onRecoveryCode?.invoke(it) }
            StuffHubPrefs.syncAiCredentials(context, baseUrl, token)
            StuffHubPrefs.setAccountProfile(context, username = resolvedUser)
            runCatching { refreshUsage(context) }
            runCatching { StuffPush.registerDevice(context) }
            runCatching { StuffPush.schedule(context) }
            runCatching { StuffPush.pollNow(context) }
            runCatching { StuffProfileSync.pull(context) }
            Result.success(resolvedUser)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun recoverAccount(
        context: Context,
        username: String,
        recoveryCode: String,
        newPassword: String,
        onRecoveryCode: ((String) -> Unit)? = null
    ): Result<String> = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        val baseUrl = state.aiWorkerBaseUrl.trimEnd('/')
        val deviceId = runCatching { com.yilai.stuff.core.telemetry.StuffTelemetry.installId(context) }
            .getOrNull().orEmpty()
        val deviceName = "${android.os.Build.MANUFACTURER} ${android.os.Build.MODEL}".trim()
        var connection: HttpURLConnection? = null
        try {
            val payload = JSONObject().apply {
                put("username", username.trim())
                put("code", recoveryCode.trim())
                put("new_password", newPassword)
                if (deviceId.isNotBlank()) {
                    put("device_id", deviceId)
                    put("device_name", deviceName)
                }
            }.toString().toByteArray(StandardCharsets.UTF_8)
            connection = (URL("$baseUrl/ai/auth/recover").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(payload.size)
            }
            connection.outputStream.use { it.write(payload) }
            val code = connection.responseCode
            val raw = runCatching {
                (if (code in 200..299) connection.inputStream else connection.errorStream)
                    ?.bufferedReader(StandardCharsets.UTF_8)?.readText()
            }.getOrNull().orEmpty()
            val obj = runCatching { JSONObject(raw) }.getOrNull()
            val token = obj?.optString("token", "").orEmpty()
            if (code !in 200..299 || token.isBlank()) {
                return@withContext Result.failure(
                    IllegalStateException(
                        obj?.optString("error")?.takeIf { it.isNotBlank() }
                            ?: "Could not recover the account (HTTP $code)"
                    )
                )
            }
            val resolvedUser = obj?.optString("username")?.takeIf { it.isNotBlank() } ?: username.trim()
            obj?.optString("recoveryCode")?.takeIf { it.isNotBlank() }?.let { onRecoveryCode?.invoke(it) }
            StuffHubPrefs.syncAiCredentials(context, baseUrl, token)
            StuffHubPrefs.setAccountProfile(context, username = resolvedUser)
            runCatching { refreshUsage(context) }
            runCatching { StuffPush.registerDevice(context) }
            runCatching { StuffPush.schedule(context) }
            runCatching { StuffProfileSync.pull(context) }
            Result.success(resolvedUser)
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun signOut(context: Context) = withContext(Dispatchers.IO) {        val state = StuffHubPrefs.refresh(context)
        val token = state.aiSessionToken.trim()
        if (token.isNotEmpty()) {
            runCatching {
                val baseUrl = state.aiWorkerBaseUrl.trimEnd('/')
                val conn = (URL("$baseUrl/ai/auth/logout").openConnection() as HttpURLConnection).apply {
                    requestMethod = "POST"
                    connectTimeout = 8_000
                    readTimeout = 8_000
                    doOutput = true
                    setRequestProperty("Authorization", "Bearer $token")
                    setRequestProperty("Content-Type", "application/json")
                }
                conn.outputStream.use { it.write("{}".toByteArray(StandardCharsets.UTF_8)) }
                conn.responseCode
                conn.disconnect()
            }
        }
        StuffHubPrefs.syncAiCredentials(context, state.aiWorkerBaseUrl, "")
        StuffHubPrefs.setAccountProfile(context, username = "")
        runCatching { StuffPush.cancel(context) }
    }

    /** Revokes every device token on the account, including this one. */
    suspend fun signOutEverywhere(context: Context): Result<Int> = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Not signed in"))
        }
        val baseUrl = state.aiWorkerBaseUrl.trimEnd('/')
        var connection: HttpURLConnection? = null
        try {
            connection = (URL("$baseUrl/ai/auth/signout_all").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 10_000
                readTimeout = 15_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
            }
            connection.outputStream.use { it.write("{}".toByteArray(StandardCharsets.UTF_8)) }
            val code = connection.responseCode
            val raw = runCatching { connection.inputStream.bufferedReader().readText() }.getOrNull().orEmpty()
            val revoked = runCatching { JSONObject(raw).optInt("revoked", 0) }.getOrDefault(0)
            if (code in 200..299) {
                StuffHubPrefs.syncAiCredentials(context, state.aiWorkerBaseUrl, "")
                StuffHubPrefs.setAccountProfile(context, username = "")
                runCatching { StuffPush.cancel(context) }
                Result.success(revoked)
            } else {
                Result.failure(IllegalStateException("Could not sign out every device (HTTP $code)"))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            connection?.disconnect()
        }
    }

    suspend fun changePassword(
        context: Context,
        currentPassword: String,
        newPassword: String
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val state = StuffHubPrefs.refresh(context)
        val token = state.aiSessionToken.trim()
        if (token.isEmpty()) {
            return@withContext Result.failure(IllegalStateException("Sign in first to change password."))
        }
        val baseUrl = state.aiWorkerBaseUrl.trimEnd('/')
        var connection: HttpURLConnection? = null
        try {
            val payload = JSONObject().apply {
                put("current_password", currentPassword)
                put("new_password", newPassword)
            }.toString().toByteArray(StandardCharsets.UTF_8)
            connection = (URL("$baseUrl/ai/auth/change-password").openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Authorization", "Bearer $token")
                setRequestProperty("Content-Type", "application/json")
                setFixedLengthStreamingMode(payload.size)
            }
            connection.outputStream.use { it.write(payload) }
            val code = connection.responseCode
            if (code in 200..299) {
                Result.success(Unit)
            } else {
                val err = runCatching { connection.errorStream?.bufferedReader()?.readText() }.getOrNull().orEmpty()
                val msg = runCatching { JSONObject(err).optString("error") }.getOrNull()
                    ?.takeIf { it.isNotBlank() } ?: "Could not change password (HTTP $code)"
                Result.failure(IllegalStateException(msg))
            }
        } catch (t: Throwable) {
            Result.failure(t)
        } finally {
            connection?.disconnect()
        }
    }
}
