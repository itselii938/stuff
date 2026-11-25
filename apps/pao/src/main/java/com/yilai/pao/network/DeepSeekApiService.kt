package com.yilai.pao.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.TimeUnit

class DeepSeekApiService {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    suspend fun generateChatCompletion(
        apiKey: String,
        model: String = "deepseek-chat",
        systemPrompt: String,
        userPrompt: String
    ): Result<String> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(
                IllegalArgumentException("DeepSeek API key is missing. Please add your key in Settings.")
            )
        }

        try {
            val messagesArray = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", systemPrompt)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userPrompt)
                })
            }

            val requestBodyJson = JSONObject().apply {
                put("model", model.ifBlank { "deepseek-chat" })
                put("messages", messagesArray)
                put("temperature", 0.7)
                put("max_tokens", 2000)
            }

            val request = Request.Builder()
                .url("https://api.deepseek.com/v1/chat/completions")
                .addHeader("Authorization", "Bearer ${apiKey.trim()}")
                .addHeader("Content-Type", "application/json")
                .post(requestBodyJson.toString().toRequestBody("application/json".toMediaType()))
                .build()

            client.newCall(request).execute().use { response ->
                val bodyString = response.body?.string() ?: ""
                if (!response.isSuccessful) {
                    val errorMsg = try {
                        val errorJson = JSONObject(bodyString)
                        errorJson.optJSONObject("error")?.optString("message") ?: "API Error ${response.code}"
                    } catch (e: Exception) {
                        "HTTP ${response.code}: $bodyString"
                    }
                    return@withContext Result.failure(Exception("DeepSeek API Error: $errorMsg"))
                }

                val jsonResponse = JSONObject(bodyString)
                val choices = jsonResponse.getJSONArray("choices")
                if (choices.length() > 0) {
                    val choice = choices.getJSONObject(0)
                    val content = choice.getJSONObject("message").getString("content")
                    Result.success(content)
                } else {
                    Result.failure(Exception("No content returned from DeepSeek API"))
                }
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
