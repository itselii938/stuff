package com.yilai.ai.data.local

/**
 * Splits streamed local LLM text chunks into separate reasoning and visible answer deltas.
 *
 * Supports both Gemma 4 channel tags (`<|channel>thought ... <channel|>`) and standard
 * `<think> ... </think>` blocks across arbitrary chunk boundaries.
 */
class ThinkStreamFilter(
    initialInThink: Boolean = false,
) {
    data class ThinkDelta(
        val reasoningDelta: String = "",
        val answerDelta: String = "",
    )

    private enum class Mode {
        ANSWER,
        THINK_GEMMA4,
        THINK_XML,
    }

    private var mode: Mode = if (initialInThink) Mode.THINK_XML else Mode.ANSWER
    private val pending = StringBuilder()
    private var trimLeadingNewlineInCurrentSegment = false
    private var emittedAnyAnswer = false

    fun feed(chunk: String): ThinkDelta {
        if (chunk.isEmpty()) return ThinkDelta()
        pending.append(chunk)
        return drain(flushTail = false)
    }

    fun finish(): ThinkDelta {
        val delta = drain(flushTail = true)
        trimLeadingNewlineInCurrentSegment = false
        return delta
    }

    private fun drain(flushTail: Boolean): ThinkDelta {
        val reasoningOut = StringBuilder()
        val answerOut = StringBuilder()

        while (pending.isNotEmpty()) {
            if (trimLeadingNewlineInCurrentSegment) {
                if (consumeLeadingNewlines(flushTail)) {
                    break
                }
            }

            when (mode) {
                Mode.ANSWER -> {
                    val buf = pending.toString()
                    val gemmaIdx = buf.indexOf(TAG_GEMMA4_OPEN)
                    val xmlIdx = buf.indexOf(TAG_XML_OPEN)
                    val match = pickEarliestTag(gemmaIdx, TAG_GEMMA4_OPEN, xmlIdx, TAG_XML_OPEN)

                    if (match != null) {
                        val (idx, tag, nextMode) = match
                        if (idx > 0) {
                            val slice = buf.substring(0, idx)
                            answerOut.append(slice)
                            emittedAnyAnswer = true
                        }
                        pending.delete(0, idx + tag.length)
                        mode = nextMode
                        trimLeadingNewlineInCurrentSegment = true
                    } else {
                        val holdLen = if (flushTail) 0 else longestTrailingPrefixLength(buf, OPEN_TAGS)
                        val emitLen = buf.length - holdLen
                        if (emitLen > 0) {
                            answerOut.append(buf, 0, emitLen)
                            emittedAnyAnswer = true
                            pending.delete(0, emitLen)
                        }
                        break
                    }
                }

                Mode.THINK_GEMMA4, Mode.THINK_XML -> {
                    val closeTag = if (mode == Mode.THINK_GEMMA4) TAG_GEMMA4_CLOSE else TAG_XML_CLOSE
                    val buf = pending.toString()
                    val closeIdx = buf.indexOf(closeTag)
                    if (closeIdx >= 0) {
                        if (closeIdx > 0) {
                            reasoningOut.append(buf, 0, closeIdx)
                        }
                        pending.delete(0, closeIdx + closeTag.length)
                        mode = Mode.ANSWER
                        trimLeadingNewlineInCurrentSegment = !emittedAnyAnswer
                    } else {
                        val holdLen = if (flushTail) 0 else longestTrailingPrefixLength(buf, listOf(closeTag))
                        val emitLen = buf.length - holdLen
                        if (emitLen > 0) {
                            reasoningOut.append(buf, 0, emitLen)
                            pending.delete(0, emitLen)
                        }
                        break
                    }
                }
            }
        }

        return ThinkDelta(
            reasoningDelta = reasoningOut.toString(),
            answerDelta = answerOut.toString(),
        )
    }

    /**
     * Strips all leading '\r'/'\n' characters right after an opening or closing tag across chunks.
     * Returns true when we need more data before emitting (buffer exhausted while stripping newlines).
     */
    private fun consumeLeadingNewlines(flushTail: Boolean): Boolean {
        while (pending.isNotEmpty()) {
            when (pending[0]) {
                '\n' -> pending.deleteCharAt(0)
                '\r' -> {
                    if (pending.length == 1 && !flushTail) {
                        return true
                    }
                    pending.deleteCharAt(0)
                    if (pending.isNotEmpty() && pending[0] == '\n') {
                        pending.deleteCharAt(0)
                    }
                }
                else -> {
                    trimLeadingNewlineInCurrentSegment = false
                    return false
                }
            }
        }
        return !flushTail
    }

    private fun pickEarliestTag(
        idx1: Int,
        tag1: String,
        idx2: Int,
        tag2: String,
    ): Triple<Int, String, Mode>? {
        return when {
            idx1 < 0 && idx2 < 0 -> null
            idx1 >= 0 && (idx2 < 0 || idx1 <= idx2) -> Triple(idx1, tag1, Mode.THINK_GEMMA4)
            else -> Triple(idx2, tag2, Mode.THINK_XML)
        }
    }

    private fun longestTrailingPrefixLength(text: String, tags: List<String>): Int {
        var best = 0
        for (tag in tags) {
            val maxCheck = minOf(text.length, tag.length - 1)
            for (len in maxCheck downTo 1) {
                if (len <= best) break
                if (text.regionMatches(text.length - len, tag, 0, len)) {
                    best = len
                    break
                }
            }
        }
        return best
    }

    companion object {
        const val TAG_GEMMA4_OPEN = "<|channel>thought"
        const val TAG_GEMMA4_CLOSE = "<channel|>"
        const val TAG_XML_OPEN = "<think>"
        const val TAG_XML_CLOSE = "</think>"

        private val OPEN_TAGS = listOf(TAG_GEMMA4_OPEN, TAG_XML_OPEN)
    }
}
