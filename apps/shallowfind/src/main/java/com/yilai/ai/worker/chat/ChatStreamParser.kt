package com.yilai.ai.worker.chat

import org.json.JSONObject

/** One parsed `data:` event from an OpenAI-style streaming completion. */
data class ChatChunk(
    val text: String = "",
    val reasoning: String = "",
    val finishReason: String? = null,
    /** Cache-miss prompt tokens plus completion tokens, when the provider sent a usage block. */
    val billableTokens: Int? = null,
)

/**
 * Pure SSE line parsing, kept free of Android types so it can be unit-tested on the JVM.
 * Mirrors what the Mac bridge's `StreamingDelegate` accepts, because the two must agree about what
 * counts as reply text.
 */
object ChatStreamParser {

    /** Returns null for blank lines, comments, `event:` lines, `[DONE]` and anything unreadable. */
    fun parseLine(rawLine: String): ChatChunk? {
        val line = rawLine.trim()
        if (line.isEmpty() || line.startsWith(":") || line.startsWith("event:")) return null
        if (!line.startsWith("data:")) return null
        val payload = line.removePrefix("data:").trim()
        if (payload.isEmpty() || payload == "[DONE]") return null

        val json = runCatching { JSONObject(payload) }.getOrNull() ?: return null
        val billable = json.optJSONObject("usage")?.let { usage ->
            val completion = usage.optInt("completion_tokens", 0)
            // DeepSeek splits the prompt into cache hits and misses; only misses cost full price.
            if (usage.has("prompt_cache_miss_tokens")) usage.optInt("prompt_cache_miss_tokens", 0) + completion
            else usage.optInt("prompt_tokens", 0) + completion
        }
        val first = json.optJSONArray("choices")?.optJSONObject(0)
        if (first == null) return if (billable != null) ChatChunk(billableTokens = billable) else null

        val delta = first.optJSONObject("delta")
        var text = delta.stringOrEmpty("content")
        if (text.isEmpty()) {
            // Some servers answer a non-streaming-shaped message in a single event.
            text = first.optJSONObject("message").stringOrEmpty("content")
        }
        val reasoning = delta.stringOrEmpty("reasoning_content")
        val finish = first.stringOrEmpty("finish_reason").takeIf { it.isNotEmpty() }
        return ChatChunk(text = text, reasoning = reasoning, finishReason = finish, billableTokens = billable)
    }

    /**
     * Android's built-in `org.json.JSONObject.optString(key, fallback)` converts `JSONObject.NULL`
     * (an explicit JSON `null`) into the literal 4-character string `"null"`, instead of returning
     * `fallback`. DeepSeek emits `"content": null` while streaming `reasoning_content` and
     * `"reasoning_content": null` while streaming `content`.
     */
    private fun JSONObject?.stringOrEmpty(key: String): String {
        if (this == null || isNull(key)) return ""
        return optString(key, "")
    }
}
