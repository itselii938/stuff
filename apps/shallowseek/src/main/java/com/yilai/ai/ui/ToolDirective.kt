package com.yilai.ai.ui

/**
 * Strips `<tag>argument</tag>`, `<tag attr="x">argument</tag>`, and `<tag .../>` directives out of
 * a streamed reply and records what the model asked for.
 *
 * Mirrors the bridge's `DirectiveFilter.swift` and `server.py` so the same grammar works everywhere,
 * holding back partial `<prefix` tails across chunk boundaries so tool tags never leak into the bubble.
 */
class ToolDirectiveFilter(
    tags: List<String> = DEFAULT_TAGS,
) {
    data class Directive(
        val tag: String,
        val value: String,
        val attrs: Map<String, String> = emptyMap(),
    )

    private val names: List<String> = tags.map { it.lowercase() }
    private val openRegex: Regex = run {
        val alt = names.joinToString("|") { Regex.escape(it) }
        Regex(
            "<($alt)(?:\\s+([^>]*?))?\\s*/>|<($alt)(?:\\s+([^>]*?))?\\s*>",
            RegexOption.IGNORE_CASE,
        )
    }

    private val buffer = StringBuilder()
    private val rawBuilder = StringBuilder()
    private var openTag: String? = null
    private var openAttrs: Map<String, String> = emptyMap()
    private val found = mutableListOf<Directive>()

    var visibleText: String = ""
        private set

    /** The complete raw text fed into this filter, preserving tool directives. */
    val rawText: String get() = rawBuilder.toString()

    fun feed(chunk: String): String {
        rawBuilder.append(chunk)
        buffer.append(chunk)
        val out = StringBuilder()

        while (true) {
            val current = openTag
            if (current != null) {
                val closer = "</$current>"
                val closeIdx = buffer.indexOf(closer, ignoreCase = true)
                if (closeIdx >= 0) {
                    val value = buffer.substring(0, closeIdx).trim()
                    found.add(Directive(current, value, openAttrs))
                    buffer.delete(0, closeIdx + closer.length)
                    openTag = null
                    openAttrs = emptyMap()
                    continue
                }
                if (buffer.length > MAX_HOLD) {
                    out.append(buffer)
                    buffer.setLength(0)
                    openTag = null
                    openAttrs = emptyMap()
                }
                break
            }

            val match = openRegex.find(buffer)
            if (match != null) {
                val beforeEnd = match.range.first
                val afterStart = match.range.last + 1
                val precededByBacktick = (beforeEnd > 0 && buffer[beforeEnd - 1] == '`') ||
                    (beforeEnd == 0 && (visibleText + out.toString()).endsWith("`"))
                if (precededByBacktick && afterStart >= buffer.length) {
                    if (beforeEnd > 0) {
                        out.append(buffer, 0, beforeEnd)
                        buffer.delete(0, beforeEnd)
                    }
                    break
                }
                val followedByBacktick = afterStart < buffer.length && buffer[afterStart] == '`'
                if (precededByBacktick && followedByBacktick) {
                    out.append(buffer, 0, afterStart)
                    buffer.delete(0, afterStart)
                    continue
                }
                out.append(buffer, 0, beforeEnd)
                val selfClosing = match.groups[1] != null
                val name = (match.groups[1]?.value ?: match.groups[3]!!.value).lowercase()
                val rawAttrStr = (if (selfClosing) match.groups[2]?.value else match.groups[4]?.value)?.trim().orEmpty()
                val attrs = parseAttributes(rawAttrStr)
                buffer.delete(0, afterStart)
                if (selfClosing) {
                    // If self-closing tag had a bare word like <location current/>, keep it as value
                    val inlineValue = attrs["arg"] ?: attrs["value"] ?: if (attrs.isEmpty()) rawAttrStr else ""
                    found.add(Directive(name, inlineValue, attrs))
                } else {
                    openTag = name
                    openAttrs = attrs
                }
                continue
            }

            val hold = possiblePrefixLength()
            if (hold == 0) {
                out.append(buffer)
                buffer.setLength(0)
            } else {
                val cut = buffer.length - hold
                out.append(buffer, 0, cut)
                buffer.delete(0, cut)
            }
            break
        }

        val piece = out.toString()
        visibleText += piece
        return piece
    }

    fun finish(): String {
        val rest = buffer.toString()
        buffer.setLength(0)
        val unclosed = openTag
        if (unclosed != null) {
            val unclosedAttrs = openAttrs
            openTag = null
            openAttrs = emptyMap()
            if (unclosed == "device_cmd" &&
                (unclosedAttrs["action"] ?: "").isEmpty() &&
                (unclosedAttrs["command"] ?: "").isEmpty() &&
                !rest.contains("|")
            ) {
                val rebuilt = "<$unclosed>$rest"
                visibleText += rebuilt
                return rebuilt
            }
            // If the model emitted a trailing unclosed tag at the end of its turn (e.g. <update_check> or <location>current),
            // capture it as a directive instead of dropping it silently!
            if (rest.length <= 400) {
                found.add(Directive(unclosed, rest.trim(), unclosedAttrs))
            }
            return ""
        }
        visibleText += rest
        return rest
    }

    fun values(tag: String): List<String> {
        val t = tag.lowercase()
        return found.filter { it.tag == t }.map { it.value }
    }

    /** All directives in the order the model emitted them. */
    fun directives(): List<Directive> = found.toList()

    /** Backwards-compatible (tag, encodedArgument) pairs in emission order. */
    fun requests(): List<Pair<String, String>> = found
        .filter { it.tag !in STRIP_ONLY_TAGS }
        .mapNotNull { d ->
        if (d.tag == "device_cmd" && d.attrs.isNotEmpty()) {
            val action = d.attrs["action"] ?: d.attrs["command"] ?: ""
            val device = d.attrs["device"] ?: d.attrs["target"] ?: ""
            val argVal = d.value.ifEmpty { d.attrs["arg"] ?: d.attrs["value"] ?: "" }
            "device_cmd" to "$device|$action|$argVal"
        } else if (d.tag == "tool") {
            val toolName = (d.attrs["name"] ?: d.attrs["action"] ?: "").trim().lowercase()
            if (toolName.isEmpty()) return@mapNotNull null
            val argVal = d.value.ifEmpty { d.attrs["arg"] ?: d.attrs["value"] ?: "" }
            when (toolName) {
                "battery", "stats", "network", "ping" -> "device_cmd" to "|$toolName|$argVal"
                "clock" -> "app_open" to "clock"
                else -> toolName to argVal
            }
        } else {
            val argVal = d.value.ifEmpty { d.attrs["arg"] ?: d.attrs["value"] ?: d.attrs["action"] ?: "" }
            d.tag to argVal
        }
    }

    fun hasNoReply(): Boolean = found.any { it.tag in NO_REPLY_TAGS }

    fun clear() {
        buffer.setLength(0)
        rawBuilder.setLength(0)
        openTag = null
        openAttrs = emptyMap()
        found.clear()
        visibleText = ""
    }

    private fun possiblePrefixLength(): Int {
        // Holds back anything from the last `<` that could still finish as one of our tags,
        // including after the tag name (`<update_check/` before `/>` arrives).
        val lastOpen = buffer.lastIndexOf('<')
        if (lastOpen < 0) return 0
        val candidate = buffer.substring(lastOpen).lowercase()
        if (candidate.endsWith(">")) return 0
        val body = candidate.drop(1)
        val tagPart = body.takeWhile { !it.isWhitespace() && it != '/' }
        for (name in names) {
            if (body.startsWith(name) || name.startsWith(tagPart)) {
                return candidate.length
            }
        }
        return 0
    }

    companion object {
        private const val MAX_HOLD = 2000

        private val ATTR_REGEX = Regex("""([a-zA-Z_0-9-]+)\s*=\s*(?:"([^"]*)"|'([^']*)'|([^\s/>]+))""")

        fun parseAttributes(raw: String): Map<String, String> {
            if (raw.isBlank()) return emptyMap()
            val out = LinkedHashMap<String, String>()
            for (m in ATTR_REGEX.findAll(raw)) {
                val key = m.groupValues[1].lowercase()
                val v = m.groups[2]?.value ?: m.groups[3]?.value ?: m.groups[4]?.value ?: ""
                out[key] = v
            }
            return out
        }

        val DEFAULT_TAGS = listOf(
            "timer", "alarm",
            "clipboard_copy", "clipboard",
            "calendar", "calendar_add",
            "dial", "call_answer", "call_reject",
            "sms_send", "email_send",
            "maps", "web_search", "flashlight", "app_open",
            "location", "contacts", "sms", "calls",
            "photos", "health",
            "camera", "screen", "worker",
            "device_cmd", "vibrate", "notify", "tool",
            "server_note", "tool-output",
            "no_reply", "blank", "leave_on_read",
            "update_check", "update_start",
            "install_worker", "open_appstore", "download_appstore", "open_files",
            "remember",
            "memory_edit", "edit_memory", "update_memory",
            "memory_delete", "delete_memory", "forget",
        )

        private val NO_REPLY_TAGS = setOf("no_reply", "blank", "leave_on_read")
        private val STRIP_ONLY_TAGS = NO_REPLY_TAGS + "tool-output"
    }
}

sealed interface StreamSegment {
    data class Text(val text: String) : StreamSegment
    data object Break : StreamSegment
}

/**
 * Splits a streaming text reply on `<break>` / `<break/>` tags into [StreamSegment.Text] and
 * [StreamSegment.Break] items, holding back partial `<bre...` prefixes across chunk boundaries.
 */
class BreakStreamFilter {
    private val buffer = StringBuilder()
    private val breakRegex = Regex("<break\\s*/?>", RegexOption.IGNORE_CASE)

    fun feed(chunk: String): List<StreamSegment> {
        buffer.append(chunk)
        val out = mutableListOf<StreamSegment>()

        while (true) {
            val match = breakRegex.find(buffer)
            if (match != null) {
                if (match.range.first > 0) {
                    out.add(StreamSegment.Text(buffer.substring(0, match.range.first)))
                }
                out.add(StreamSegment.Break)
                buffer.delete(0, match.range.last + 1)
                continue
            }

            val hold = possibleBreakPrefixLength()
            if (hold == 0) {
                if (buffer.isNotEmpty()) {
                    out.add(StreamSegment.Text(buffer.toString()))
                    buffer.setLength(0)
                }
            } else {
                val cut = buffer.length - hold
                if (cut > 0) {
                    out.add(StreamSegment.Text(buffer.substring(0, cut)))
                    buffer.delete(0, cut)
                }
            }
            break
        }
        return out
    }

    fun finish(): List<StreamSegment> {
        if (buffer.isEmpty()) return emptyList()
        val rest = buffer.toString()
        buffer.setLength(0)
        return listOf(StreamSegment.Text(rest))
    }

    fun clear() {
        buffer.setLength(0)
    }

    private fun possibleBreakPrefixLength(): Int {
        val lastOpen = buffer.lastIndexOf('<')
        if (lastOpen < 0) return 0
        val candidate = buffer.substring(lastOpen).lowercase()
        if (candidate.endsWith(">")) return 0
        val body = candidate.drop(1).trimEnd()
        if ("break".startsWith(body) || body.startsWith("break")) {
            return candidate.length
        }
        return 0
    }

    companion object {
        private val STATIC_BREAK_REGEX = Regex("<break\\s*/?>", RegexOption.IGNORE_CASE)

        fun splitOnBreaks(text: String): List<String> {
            if (text.isBlank()) return emptyList()
            val parts = STATIC_BREAK_REGEX.split(text)
                .map { it.trim() }
                .filter { it.isNotEmpty() }
            return if (parts.isEmpty()) listOf(text) else parts
        }
    }
}
