package com.yilai.ai.worker.chat

import java.net.HttpURLConnection

/** One model request in flight (or recently finished), polled by the AI app with a cursor. */
class ChatJob(val id: String) {
    private val text = StringBuilder()
    private val reasoning = StringBuilder()

    @Volatile var done = false
        private set
    @Volatile var error: String? = null
        private set
    @Volatile var httpStatus: Int? = null
        private set
    @Volatile var finishReason: String? = null
        private set
    @Volatile var billableTokens: Int = 0
        private set
    @Volatile var cancelled = false
        private set
    @Volatile var connection: HttpURLConnection? = null
    val createdAt: Long = System.currentTimeMillis()
    @Volatile var finishedAt: Long = 0L
        private set

    @Synchronized fun appendText(piece: String) { text.append(piece) }
    @Synchronized fun appendReasoning(piece: String) { reasoning.append(piece) }

    @Synchronized fun apply(chunk: ChatChunk) {
        if (chunk.text.isNotEmpty()) text.append(chunk.text)
        if (chunk.reasoning.isNotEmpty()) reasoning.append(chunk.reasoning)
        chunk.finishReason?.let { finishReason = it }
        chunk.billableTokens?.let { billableTokens = it }
    }

    @Synchronized fun finish(failure: String? = null, httpStatus: Int? = null) {
        if (done) return
        error = failure
        this.httpStatus = httpStatus
        done = true
        finishedAt = System.currentTimeMillis()
    }

    fun cancel() {
        cancelled = true
        // Closing the socket is what actually interrupts a blocked read.
        runCatching { connection?.disconnect() }
        finish("cancelled")
    }

    /** Everything after the given cursors, plus the new cursors. The cursors make polls idempotent. */
    @Synchronized
    fun snapshot(textCursor: Int, reasoningCursor: Int): Snapshot {
        val t = textCursor.coerceIn(0, text.length)
        val r = reasoningCursor.coerceIn(0, reasoning.length)
        return Snapshot(
            text = text.substring(t),
            reasoning = reasoning.substring(r),
            textLength = text.length,
            reasoningLength = reasoning.length,
            done = done,
            error = error,
            httpStatus = httpStatus,
            finishReason = finishReason,
            billableTokens = billableTokens,
        )
    }

    data class Snapshot(
        val text: String,
        val reasoning: String,
        val textLength: Int,
        val reasoningLength: Int,
        val done: Boolean,
        val error: String?,
        val httpStatus: Int?,
        val finishReason: String?,
        val billableTokens: Int,
    )
}
