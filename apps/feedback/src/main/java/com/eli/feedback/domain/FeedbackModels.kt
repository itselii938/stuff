package com.eli.feedback.domain

enum class FeedbackTab(val label: String) {
    SEND("Send"),
    POLLS("Polls"),
    HISTORY("History")
}

enum class FeedbackKind(val wireValue: String, val label: String) {
    FEATURE("feature", "Feature"),
    BUG("bug", "Bug"),
    GENERAL("general", "General")
}

data class PollOption(
    val id: String,
    val label: String,
    val votes: Int
)

data class FeedbackPoll(
    val id: String,
    val title: String,
    val description: String,
    val options: List<PollOption>
) {
    val totalVotes: Int get() = options.sumOf { it.votes.coerceAtLeast(0) }
}

data class FeedbackSubmissionRecord(
    val id: String,
    val kind: FeedbackKind,
    val title: String,
    val details: String,
    val includedDiagnostics: Boolean,
    val createdAtMs: Long
)

object FeedbackLogic {
    const val MAX_TITLE_CHARS = 200
    const val MAX_DETAILS_CHARS = 4000

    fun validateForm(title: String, details: String): String? {
        if (title.trim().isEmpty()) return "Please enter a short summary."
        if (details.trim().isEmpty()) return "Please add a few details."
        return null
    }

    fun scrubDiagnostics(raw: String, maxChars: Int = 1200): String {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return ""
        val scrubbed = trimmed
            .replace(Regex("""[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\.[A-Za-z]{2,}"""), "[redacted-email]")
            .replace(Regex("""Bearer\s+[A-Za-z0-9._-]+""", RegexOption.IGNORE_CASE), "Bearer [redacted]")
        return if (scrubbed.length <= maxChars) scrubbed else scrubbed.take(maxChars) + "\n...[truncated]"
    }

    fun composeDetailsWithDiagnostics(
        details: String,
        diagnosticsBlock: String?,
        maxTotalChars: Int = MAX_DETAILS_CHARS
    ): String {
        val cleanDetails = details.trim()
        val cleanDiag = diagnosticsBlock?.trim().orEmpty()
        if (cleanDiag.isEmpty()) return cleanDetails.take(maxTotalChars)
        val separator = "\n\n[Diagnostics]\n"
        if (cleanDetails.length + separator.length + cleanDiag.length <= maxTotalChars) {
            return cleanDetails + separator + cleanDiag
        }
        val remainingForDiag = (maxTotalChars - cleanDetails.length - separator.length).coerceAtLeast(0)
        if (remainingForDiag < 64) {
            return cleanDetails.take(maxTotalChars)
        }
        return cleanDetails + separator + cleanDiag.take(remainingForDiag)
    }

    fun parsePollsJson(raw: String): List<FeedbackPoll> {
        val root = JsonReader.parse(raw) as? Map<*, *> ?: return emptyList()
        val arr = root["polls"] as? List<*> ?: return emptyList()
        return arr.mapNotNull { item ->
            (item as? Map<*, *>)?.let(::parsePollMap)
        }
    }

    fun parseSinglePollJson(raw: String): FeedbackPoll? {
        val root = JsonReader.parse(raw) as? Map<*, *> ?: return null
        val obj = root["poll"] as? Map<*, *> ?: return null
        return parsePollMap(obj)
    }

    private fun parsePollMap(obj: Map<*, *>): FeedbackPoll? {
        val id = (obj["id"] as? String).orEmpty().trim()
        val title = (obj["title"] as? String).orEmpty().trim()
        if (id.isEmpty() || title.isEmpty()) return null
        val description = (obj["description"] as? String).orEmpty().trim()
        val opts = (obj["options"] as? List<*>)?.mapNotNull { entry ->
            val o = entry as? Map<*, *> ?: return@mapNotNull null
            val optId = (o["id"] as? String).orEmpty().trim()
            val label = (o["label"] as? String).orEmpty().trim()
            val votes = (o["votes"] as? Number)?.toInt()?.coerceAtLeast(0) ?: 0
            if (optId.isNotEmpty() && label.isNotEmpty()) {
                PollOption(id = optId, label = label, votes = votes)
            } else null
        }.orEmpty()
        if (opts.isEmpty()) return null
        return FeedbackPoll(id = id, title = title, description = description, options = opts)
    }

    fun encodeHistoryJson(records: List<FeedbackSubmissionRecord>): String {
        return records.joinToString(prefix = "[", postfix = "]", separator = ",") { rec ->
            buildString {
                append("{")
                append("\"id\":\"").append(escapeJson(rec.id)).append("\",")
                append("\"kind\":\"").append(escapeJson(rec.kind.name)).append("\",")
                append("\"title\":\"").append(escapeJson(rec.title)).append("\",")
                append("\"details\":\"").append(escapeJson(rec.details)).append("\",")
                append("\"includedDiagnostics\":").append(rec.includedDiagnostics).append(",")
                append("\"createdAtMs\":").append(rec.createdAtMs)
                append("}")
            }
        }
    }

    fun parseHistoryJson(raw: String): List<FeedbackSubmissionRecord> {
        if (raw.isBlank()) return emptyList()
        val arr = runCatching { JsonReader.parse(raw) as? List<*> }.getOrNull() ?: return emptyList()
        return arr.mapNotNull { entry ->
            val obj = entry as? Map<*, *> ?: return@mapNotNull null
            val id = (obj["id"] as? String).orEmpty().trim()
            val title = (obj["title"] as? String).orEmpty().trim()
            val details = (obj["details"] as? String).orEmpty().trim()
            if (id.isEmpty() || title.isEmpty()) return@mapNotNull null
            val kindName = (obj["kind"] as? String).orEmpty()
            val kind = runCatching { FeedbackKind.valueOf(kindName) }.getOrDefault(FeedbackKind.FEATURE)
            val includedDiag = (obj["includedDiagnostics"] as? Boolean) ?: false
            val createdAtMs = (obj["createdAtMs"] as? Number)?.toLong() ?: 0L
            FeedbackSubmissionRecord(
                id = id,
                kind = kind,
                title = title,
                details = details,
                includedDiagnostics = includedDiag,
                createdAtMs = createdAtMs
            )
        }
    }

    private fun escapeJson(s: String): String = buildString(s.length + 8) {
        for (ch in s) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (ch.code < 0x20) append("\\u%04x".format(ch.code)) else append(ch)
            }
        }
    }

    private class JsonReader(private val src: String) {
        private var pos = 0

        companion object {
            fun parse(input: String): Any? = JsonReader(input).parseValue()
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> { pos += 4; null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            pos++ // '{'
            skipWs()
            if (pos < src.length && src[pos] == '}') { pos++; return map }
            while (pos < src.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos < src.length && src[pos] == ':') pos++
                map[key] = parseValue()
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                if (pos < src.length && src[pos] == '}') { pos++; break }
                break
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            val list = ArrayList<Any?>()
            pos++ // '['
            skipWs()
            if (pos < src.length && src[pos] == ']') { pos++; return list }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                if (pos < src.length && src[pos] == ']') { pos++; break }
                break
            }
            return list
        }

        private fun parseString(): String {
            if (pos >= src.length || src[pos] != '"') return ""
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') break
                if (ch == '\\' && pos < src.length) {
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'u' -> {
                            if (pos + 4 <= src.length) {
                                sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                                pos += 4
                            }
                        }
                        else -> sb.append(esc)
                    }
                } else {
                    sb.append(ch)
                }
            }
            return sb.toString()
        }

        private fun parseBoolean(): Boolean {
            return if (src.startsWith("true", pos)) {
                pos += 4; true
            } else {
                pos += 5; false
            }
        }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] in "-+.eE")) pos++
            val token = src.substring(start, pos)
            return token.toLongOrNull() ?: token.toDoubleOrNull() ?: 0L
        }
    }
}
