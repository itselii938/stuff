package com.eli.translate

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class TranslateLang(val code: String, val name: String)

val SUPPORTED_LANGUAGES = listOf(
    TranslateLang("en", "English"),
    TranslateLang("zh", "Chinese"),
    TranslateLang("es", "Spanish"),
    TranslateLang("fr", "French"),
    TranslateLang("de", "German"),
    TranslateLang("ja", "Japanese"),
    TranslateLang("ko", "Korean"),
    TranslateLang("pt", "Portuguese"),
    TranslateLang("it", "Italian"),
    TranslateLang("ru", "Russian"),
    TranslateLang("ar", "Arabic"),
    TranslateLang("hi", "Hindi")
)

data class OfflinePackInfo(
    val lang: TranslateLang,
    val downloaded: Boolean,
    val sizeBytes: Long
)

class TranslateRepository(private val context: Context) {
    private val prefs = context.getSharedPreferences("stuff_translate", Context.MODE_PRIVATE)
    private val packDir = File(context.filesDir, "translate_packs").apply { mkdirs() }
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    var workerUrl: String
        get() = prefs.getString("worker_url", "").orEmpty()
        set(value) = prefs.edit().putString("worker_url", value.trim().trimEnd('/')).apply()

    fun listOfflinePacks(): List<OfflinePackInfo> =
        SUPPORTED_LANGUAGES.filter { it.code != "en" }.map { lang ->
            val f = File(packDir, "en_${lang.code}.json")
            OfflinePackInfo(lang, f.exists(), if (f.exists()) f.length() else 0L)
        }

    suspend fun downloadOfflinePack(targetCode: String): Boolean = withContext(Dispatchers.IO) {
        val corePhrases = listOf(
            "hello", "goodbye", "please", "thank you", "yes", "no", "sorry",
            "excuse me", "where is", "how much", "help", "water", "food",
            "bathroom", "hospital", "police", "train", "airport", "hotel", "good morning"
        )
        val dict = JSONObject()
        for (phrase in corePhrases) {
            val translated = translateOnline(phrase, "en", targetCode).getOrNull()
            if (!translated.isNullOrBlank()) {
                dict.put(phrase, translated)
            }
        }
        if (dict.length() == 0) return@withContext false
        val targetFile = File(packDir, "en_${targetCode}.json")
        val tmpFile = File(packDir, "en_${targetCode}.json.tmp")
        val payload = dict.toString()
        tmpFile.writeText(payload)
        if (!tmpFile.renameTo(targetFile)) {
            targetFile.writeText(payload)
            tmpFile.delete()
        }
        true
    }

    fun deleteOfflinePack(targetCode: String) {
        File(packDir, "en_${targetCode}.json").delete()
    }

    suspend fun translate(text: String, source: String, target: String, offlineOnly: Boolean): Result<Pair<String, String>> {
        if (text.isBlank()) return Result.success("" to "idle")
        if (!offlineOnly) {
            val online = translateOnline(text, source, target)
            if (online.isSuccess) return online.map { it to "online" }
        }
        val offline = translateOffline(text, source, target)
        return if (offline != null) Result.success(offline to "offline-pack")
        else Result.failure(IllegalStateException("Offline & no matching phrase in downloaded pack"))
    }

    private fun translateOffline(text: String, source: String, target: String): String? {
        val code = if (source == "en") target else if (target == "en") source else return null
        val f = File(packDir, "en_${code}.json")
        if (!f.exists()) return null
        val dict = runCatching { JSONObject(f.readText()) }.getOrNull() ?: return null
        val needle = text.trim().lowercase()
        if (source == "en") {
            return dict.optString(needle).ifBlank { null }
        } else {
            for (k in dict.keys()) {
                if (dict.optString(k).equals(text.trim(), ignoreCase = true)) return k
            }
            return null
        }
    }

    private suspend fun translateOnline(text: String, source: String, target: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val base = workerUrl
                if (isValidWorkerUrl(base)) {
                    runCatching {
                        val payload = JSONObject()
                            .put("text", text)
                            .put("source", source)
                            .put("target", target)
                            .toString()
                        val req = Request.Builder()
                            .url("$base/translate")
                            .post(payload.toRequestBody("application/json".toMediaType()))
                            .build()
                        http.newCall(req).execute().use { resp ->
                            if (resp.isSuccessful) {
                                val out = JSONObject(resp.body?.string().orEmpty()).optString("translatedText")
                                if (out.isNotBlank()) return@runCatching out
                            }
                        }
                    }
                }
                val mmUrl = "https://api.mymemory.translated.net/get?q=${URLEncoder.encode(text, "UTF-8")}&langpair=$source|$target"
                val mmReq = Request.Builder().url(mmUrl).build()
                http.newCall(mmReq).execute().use { resp ->
                    if (!resp.isSuccessful) error("HTTP ${resp.code}")
                    parseMyMemoryResponse(resp.body?.string().orEmpty()).getOrThrow()
                }
            }
        }

    fun loadHistory(): List<String> {
        val raw = prefs.getString("history", "[]") ?: "[]"
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { arr.getString(it) }
        }.getOrDefault(emptyList())
    }

    fun addHistory(entry: String) {
        val list = (listOf(entry) + loadHistory()).distinct().take(20)
        prefs.edit().putString("history", JSONArray(list).toString()).apply()
    }

    companion object {
        fun isValidWorkerUrl(url: String): Boolean {
            val trimmed = url.trim()
            if (trimmed.isEmpty()) return false
            return trimmed.startsWith("http://", ignoreCase = true) ||
                trimmed.startsWith("https://", ignoreCase = true)
        }

        fun parseMyMemoryResponse(body: String): Result<String> = runCatching {
            val root = JSONObject(body)
            val status = root.optInt("responseStatus", 200)
            if (status != 200) {
                val details = root.optString("responseDetails").ifBlank { "HTTP $status" }
                error(details)
            }
            val out = root.optJSONObject("responseData")
                ?.optString("translatedText")
                .orEmpty()
            if (out.isBlank()) error("Empty translation")
            out
        }
    }
}
