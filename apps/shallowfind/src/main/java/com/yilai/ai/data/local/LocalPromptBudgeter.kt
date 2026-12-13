package com.yilai.ai.data.local

data class LocalPromptTurn(
    val role: String,
    val content: String,
)

data class BudgetedPrompt(
    val systemInstruction: String,
    val historyTurns: List<LocalPromptTurn>,
    val currentPrompt: String,
    val estimatedInputTokens: Int,
    val droppedHistoryCount: Int,
    val truncatedCurrentPrompt: Boolean,
)

/**
 * Pure-Kotlin prompt constructor & context-window budgeter for constrained on-device models.
 *
 * Ensures the prompt never overflows 2048/4096-token KV caches on 4–6 GB devices while stripping
 * cloud-only directives (server memory, unsupported vision tools) and truncating huge attachments
 * or tool outputs.
 */
object LocalPromptBudgeter {
    private val SERVER_ONLY_TOOLS = setOf(
        "save_memory",
        "search_memory",
        "list_memories",
        "delete_memory",
        "mac_shell",
        "mac_applescript",
        "mac_screenshot",
    )

    private val VISION_TOOLS = setOf("camera", "screen")

    private val STATUS_FLAGS = setOf(
        "worker_installed",
        "store_appstore",
        "store_appstore_lite",
        "store_playstore",
    )

    private val BASIC_SAFE_TOOLS = setOf(
        "clock",
        "battery",
        "web_search",
        "fetch_url",
        "calculator",
        "timer",
        "alarm",
        "maps",
        "open_appstore",
        "open_files",
    )

    private val THOUGHT_BLOCK_REGEX = Regex(
        """<\|channel>thought[\s\S]*?<channel\|>|<think>[\s\S]*?</think>""",
        setOf(RegexOption.IGNORE_CASE),
    )

    private val HALLUCINATED_TOOL_OUTPUT_REGEX = Regex(
        """<tool-output\b[^>]*>[\s\S]*?</tool-output>""",
        setOf(RegexOption.IGNORE_CASE),
    )

    private val TOOL_OUTPUT_BLOCK_REGEX = Regex(
        """(<tool-output\b[^>]*>)([\s\S]*?)(</tool-output>)""",
        setOf(RegexOption.IGNORE_CASE),
    )

    private val FILE_BLOCK_REGEX = Regex(
        """(\[Attached file[^\]]*\]|<file\b[^>]*>)([\s\S]*?)(</file>|\[End of attached file[^\]]*\])""",
        setOf(RegexOption.IGNORE_CASE),
    )

    fun estimateTokens(text: String): Int {
        if (text.isEmpty()) return 0
        return ((text.length + 2) / 3) + 4
    }

    private val TOOL_HINTS = mapOf(
        "calendar" to "<calendar>today|tomorrow|week</calendar> reads the user's calendar",
        "calendar_add" to "<calendar_add>YYYY-MM-DD HH:MM | duration_minutes | title</calendar_add> adds an event",
        "timer" to "<timer>5m | optional label</timer>",
        "alarm" to "<alarm>07:30 | optional label</alarm>",
        "notify" to "<notify>Title | Body</notify>, or <notify>stop</notify>",
        "maps" to "<maps>place or address</maps>",
        "web_search" to "<web_search>query or https://url</web_search>",
        "contacts" to "<contacts>name</contacts>",
        "dial" to "<dial>number or contact name</dial>",
        "sms_send" to "<sms_send>recipient | message</sms_send> fills the composer so the user can check it",
        "note_add" to "<note_add>title | body</note_add>",
        "translate" to "<translate>text</translate>",
        "email_send" to "<email_send>to | subject | body</email_send>",
        "app_open" to "<app_open>app name or settings|wifi|bluetooth|camera|clock|calculator|calendar</app_open>",
        "flashlight" to "<flashlight>on|off|toggle|status|sos|stop</flashlight>",
        "vibrate" to "<vibrate>500ms|2s|sos|stop</vibrate>",
        "camera" to "<camera>back or front | what to capture</camera>",
        "screen" to "<screen>what to look for</screen>",
        "device_cmd" to "<device_cmd action=\"...\" value=\"...\"/> for hardware and system actions",
        "location" to "<location>current</location>",
        "health" to "<health>steps</health>",
    )

    fun buildSystemPrompt(
        toolsMode: LocalToolsMode,
        allowedClientTools: Collection<String>,
        supportsVision: Boolean,
        textingMode: Boolean,
        deviceTimeSummary: String? = null,
    ): String {
        val sb = StringBuilder()
        sb.appendLine("You are ShallowFind running locally on the user's Android device.")
        sb.appendLine("Be accurate, concise, and helpful. Never fabricate tool results or <tool-output> blocks.")
        sb.appendLine("Never use em dashes (U+2014, the long dash) or en dashes (U+2013) anywhere in your replies. Use commas, full stops, or short sentences instead.")
        if (!deviceTimeSummary.isNullOrBlank()) {
            sb.appendLine("Device context: $deviceTimeSummary")
        }
        if (textingMode) {
            sb.appendLine(
                "Reply naturally in short chat-style bubbles; use <break/> only between distinct short replies. " +
                    "You do not need to reply to every message: if the user appears mid-thought or you intentionally " +
                    "want to leave them on read with no reply bubble, output ONLY `<no_reply/>`."
            )
        }

        val filteredTools = filterTools(toolsMode, allowedClientTools, supportsVision)
        if (filteredTools.isNotEmpty()) {
            val normalizedCaps = allowedClientTools.map { it.trim().lowercase() }.toSet()
            sb.appendLine()
            sb.appendLine("Available phone tools: ${filteredTools.joinToString(", ")}.")
            sb.appendLine("Only call a tool when truly needed using `<TAG>argument</TAG>` and wait for <tool-output>.")
            val hints = filteredTools.mapNotNull { TOOL_HINTS[it] }
            if (hints.isNotEmpty()) {
                sb.appendLine("How the common ones look:")
                hints.forEach { sb.appendLine("- $it") }
                sb.appendLine("Calendar, alarms, timers, notes, maps, contacts, camera, flashlight, vibration and notifications all work here. Never claim you have no calendar or no device access.")
            }
            if ("timer" in filteredTools) {
                sb.appendLine("Example: <timer>5m</timer>")
            }
            if ("web_search" in filteredTools) {
                sb.appendLine("Example: <web_search>query</web_search>")
            }
            if ("worker_installed" !in normalizedCaps && toolsMode != LocalToolsMode.OFF) {
                val hint = when {
                    "store_appstore" in normalizedCaps -> "App Store is installed; offer <open_appstore>full</open_appstore>."
                    "store_appstore_lite" in normalizedCaps -> "App Store Lite is installed; offer <open_appstore>lite</open_appstore>."
                    else -> "Neither store is installed; AI Worker cannot be installed from this phone."
                }
                sb.appendLine(
                    "Note: AI Worker is not installed, so SMS, call logs, background photos, full app list, APK installs, and screen/brightness controls are unavailable directly. $hint"
                )
            }
        }
        return sb.toString().trim()
    }

    fun filterTools(
        toolsMode: LocalToolsMode,
        allowedClientTools: Collection<String>,
        supportsVision: Boolean,
    ): List<String> {
        if (toolsMode == LocalToolsMode.OFF) return emptyList()
        return allowedClientTools
            .asSequence()
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .filterNot { it in SERVER_ONLY_TOOLS }
            .filterNot { it in STATUS_FLAGS }
            .filter { supportsVision || it !in VISION_TOOLS }
            .filter { toolsMode == LocalToolsMode.ALL || it in BASIC_SAFE_TOOLS }
            .distinct()
            .toList()
    }

    fun buildPrompt(
        systemInstruction: String,
        history: List<LocalPromptTurn>,
        currentUserPrompt: String,
        maxContextTokens: Int,
        reservedOutputTokens: Int = 512,
    ): BudgetedPrompt {
        val safeMaxCtx = maxContextTokens.coerceAtLeast(768)
        val safeReserve = reservedOutputTokens.coerceIn(256, safeMaxCtx / 2)
        val inputBudget = (safeMaxCtx - safeReserve).coerceAtLeast(384)

        val systemTokens = estimateTokens(systemInstruction)
        val maxPromptChars = ((inputBudget - systemTokens - 32).coerceAtLeast(200)) * 3

        val cleanedCurrent = truncateLargeBlocks(currentUserPrompt, maxBlockChars = minOf(2400, maxPromptChars))
        var finalCurrent = cleanedCurrent
        var truncatedCurrent = cleanedCurrent != currentUserPrompt
        if (estimateTokens(finalCurrent) > inputBudget - systemTokens) {
            val allowedChars = ((inputBudget - systemTokens - 24).coerceAtLeast(120)) * 3
            finalCurrent = truncateMiddleOrTail(finalCurrent, allowedChars)
            truncatedCurrent = true
        }

        val currentTokens = estimateTokens(finalCurrent)
        val remainingForHistory = (inputBudget - systemTokens - currentTokens).coerceAtLeast(0)

        val normalized = normalizeHistoryTurns(history, remainingForHistory)
        val selectedReversed = mutableListOf<LocalPromptTurn>()
        var usedHistoryTokens = 0
        var dropped = 0

        for (i in normalized.indices.reversed()) {
            val turn = normalized[i]
            val cost = estimateTokens(turn.content) + 4
            if (usedHistoryTokens + cost <= remainingForHistory) {
                selectedReversed.add(turn)
                usedHistoryTokens += cost
            } else {
                dropped += i + 1
                break
            }
        }

        val selected = selectedReversed.asReversed().toMutableList()
        while (selected.isNotEmpty() && selected.first().role != "user") {
            selected.removeAt(0)
            dropped++
        }

        val totalEstimated = systemTokens + usedHistoryTokens + currentTokens
        return BudgetedPrompt(
            systemInstruction = systemInstruction,
            historyTurns = selected,
            currentPrompt = finalCurrent,
            estimatedInputTokens = totalEstimated,
            droppedHistoryCount = dropped,
            truncatedCurrentPrompt = truncatedCurrent,
        )
    }

    private fun normalizeHistoryTurns(
        history: List<LocalPromptTurn>,
        remainingBudgetTokens: Int,
    ): List<LocalPromptTurn> {
        val historyPerTurnCap = (remainingBudgetTokens * 2).coerceIn(400, 1800)
        val cleaned = mutableListOf<LocalPromptTurn>()
        for (raw in history) {
            val mappedRole = when (raw.role.trim().lowercase()) {
                "assistant", "model" -> "model"
                else -> "user"
            }
            var text = raw.content
            if (mappedRole == "model") {
                text = THOUGHT_BLOCK_REGEX.replace(text, "")
                text = HALLUCINATED_TOOL_OUTPUT_REGEX.replace(text, "")
            } else {
                text = truncateLargeBlocks(text, maxBlockChars = historyPerTurnCap)
            }
            text = text.trim()
            if (text.isEmpty()) continue
            if (text.length > historyPerTurnCap) {
                text = truncateMiddleOrTail(text, historyPerTurnCap)
            }

            val prev = cleaned.lastOrNull()
            if (prev != null && prev.role == mappedRole) {
                cleaned[cleaned.lastIndex] = prev.copy(content = "${prev.content}\n\n$text")
            } else {
                cleaned.add(LocalPromptTurn(mappedRole, text))
            }
        }
        // Avoid trailing unpaired user message right before we append the new user prompt.
        while (cleaned.isNotEmpty() && cleaned.last().role == "user") {
            cleaned.removeAt(cleaned.lastIndex)
        }
        return cleaned
    }

    internal fun truncateLargeBlocks(text: String, maxBlockChars: Int): String {
        if (text.length <= maxBlockChars) return text
        var updated = TOOL_OUTPUT_BLOCK_REGEX.replace(text) { m ->
            val inner = m.groupValues[2]
            if (inner.length <= maxBlockChars) m.value
            else "${m.groupValues[1]}${truncateMiddleOrTail(inner, maxBlockChars)}${m.groupValues[3]}"
        }
        updated = FILE_BLOCK_REGEX.replace(updated) { m ->
            val inner = m.groupValues[2]
            if (inner.length <= maxBlockChars) m.value
            else "${m.groupValues[1]}${truncateMiddleOrTail(inner, maxBlockChars)}${m.groupValues[3]}"
        }
        return updated
    }

    internal fun truncateMiddleOrTail(text: String, maxChars: Int): String {
        if (maxChars <= 0) return ""
        if (text.length <= maxChars) return text
        val notice = "\n[... truncated for local context limit ...]\n"
        if (maxChars <= notice.length + 32) {
            return text.take(maxChars.coerceAtLeast(1))
        }
        val keep = maxChars - notice.length
        val head = (keep * 2) / 3
        val tail = keep - head
        return buildString(maxChars) {
            append(text, 0, head)
            append(notice)
            if (tail > 0) {
                append(text, text.length - tail, text.length)
            }
        }
    }
}
