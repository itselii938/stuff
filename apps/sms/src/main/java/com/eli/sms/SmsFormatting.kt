package com.eli.sms

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class SmsSegmentEstimate(
    val segmentCount: Int,
    val codeUnitsUsed: Int,
    val remainingInCurrentSegment: Int,
    val isUnicode: Boolean,
    val maxPerSegment: Int
)

object SmsFormatting {

    private val GSM_BASIC_CHARS: Set<Char> = (
        "@£\$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞ" +
            "\u001BÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?" +
            "¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§" +
            "¿abcdefghijklmnopqrstuvwxyzäöñüà"
        ).toSet()

    private val GSM_EXTENDED_CHARS: Set<Char> = setOf(
        '^', '{', '}', '\\', '[', '~', ']', '|', '€', '\u000C'
    )

    fun isGsm7Char(ch: Char): Boolean = ch in GSM_BASIC_CHARS || ch in GSM_EXTENDED_CHARS

    fun estimateSegments(text: String): SmsSegmentEstimate {
        if (text.isEmpty()) {
            return SmsSegmentEstimate(
                segmentCount = 0,
                codeUnitsUsed = 0,
                remainingInCurrentSegment = 160,
                isUnicode = false,
                maxPerSegment = 160
            )
        }

        var isUnicode = false
        var gsmSeptets = 0
        for (ch in text) {
            if (ch in GSM_BASIC_CHARS) {
                gsmSeptets += 1
            } else if (ch in GSM_EXTENDED_CHARS) {
                gsmSeptets += 2
            } else {
                isUnicode = true
                break
            }
        }

        if (!isUnicode) {
            return if (gsmSeptets <= 160) {
                SmsSegmentEstimate(
                    segmentCount = 1,
                    codeUnitsUsed = gsmSeptets,
                    remainingInCurrentSegment = 160 - gsmSeptets,
                    isUnicode = false,
                    maxPerSegment = 160
                )
            } else {
                val maxPer = 153
                val segments = (gsmSeptets + maxPer - 1) / maxPer
                val usedInLast = gsmSeptets % maxPer
                val remaining = if (usedInLast == 0) 0 else maxPer - usedInLast
                SmsSegmentEstimate(
                    segmentCount = segments,
                    codeUnitsUsed = gsmSeptets,
                    remainingInCurrentSegment = remaining,
                    isUnicode = false,
                    maxPerSegment = maxPer
                )
            }
        } else {
            val units = text.length
            return if (units <= 70) {
                SmsSegmentEstimate(
                    segmentCount = 1,
                    codeUnitsUsed = units,
                    remainingInCurrentSegment = 70 - units,
                    isUnicode = true,
                    maxPerSegment = 70
                )
            } else {
                val maxPer = 67
                val segments = (units + maxPer - 1) / maxPer
                val usedInLast = units % maxPer
                val remaining = if (usedInLast == 0) 0 else maxPer - usedInLast
                SmsSegmentEstimate(
                    segmentCount = segments,
                    codeUnitsUsed = units,
                    remainingInCurrentSegment = remaining,
                    isUnicode = true,
                    maxPerSegment = maxPer
                )
            }
        }
    }

    fun formatSegmentCounter(text: String): String {
        val est = estimateSegments(text)
        if (est.segmentCount == 0) return "0/160"
        val encodingPrefix = if (est.isUnicode) "Unicode · " else ""
        val unitText = "${est.remainingInCurrentSegment}/${est.maxPerSegment}"
        return if (est.segmentCount > 1 || est.isUnicode) {
            "$encodingPrefix$unitText · ${est.segmentCount} SMS"
        } else {
            "$unitText · 1 SMS"
        }
    }

    fun normalizePhoneForComparison(phone: String?): String {
        if (phone.isNullOrBlank()) return ""
        val trimmed = phone.trim()
        val hasLetters = trimmed.any { it.isLetter() }
        if (hasLetters) return trimmed.lowercase(Locale.ROOT)
        val digits = buildString {
            for (ch in trimmed) {
                if (ch.isDigit()) append(ch)
            }
        }
        if (digits.isEmpty()) return ""
        return if (digits.length > 10 && digits.startsWith("1") && digits.length == 11) {
            digits.substring(1)
        } else if (digits.length >= 10) {
            digits.takeLast(10)
        } else {
            digits
        }
    }

    fun stripPhoneFormatting(phone: String): String {
        val trimmed = phone.trim()
        if (trimmed.isEmpty()) return ""
        if (trimmed.any { it.isLetter() }) return trimmed
        return buildString {
            trimmed.forEachIndexed { idx, ch ->
                if (ch.isDigit() || (ch == '+' && idx == 0) || ch == '*' || ch == '#') {
                    append(ch)
                }
            }
        }
    }

    fun isDialableAddress(address: String?): Boolean {
        if (address.isNullOrBlank()) return false
        val trimmed = address.trim()
        if (trimmed.contains('@')) return trimmed.length >= 3
        val digits = trimmed.count { it.isDigit() }
        if (digits >= 3) return true
        return trimmed.all { it.isLetterOrDigit() || it == '+' || it == '-' || it == '_' } &&
            trimmed.any { it.isDigit() }
    }

    /**
     * Telephony.Sms.DATE is in milliseconds, while Telephony.Mms.DATE is in seconds since epoch.
     */
    fun normalizeTimestampMs(rawTimestamp: Long, isMms: Boolean): Long {
        if (rawTimestamp <= 0L) return 0L
        return if (isMms) rawTimestamp * 1000L else rawTimestamp
    }

    fun mergeAndSortMessages(
        smsMessages: List<SmsMmsMessage>,
        mmsMessages: List<SmsMmsMessage>
    ): List<SmsMmsMessage> {
        return (smsMessages + mmsMessages).sortedWith(
            compareBy<SmsMmsMessage>(
                { it.timestampMs },
                { if (it.isMms) 1 else 0 },
                { it.id }
            )
        )
    }

    fun concatMultipartBodies(parts: List<String?>): String {
        if (parts.isEmpty()) return ""
        val sb = StringBuilder()
        for (part in parts) {
            if (!part.isNullOrEmpty()) {
                sb.append(part)
            }
        }
        return sb.toString()
    }

    fun formatFileSize(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        return when {
            bytes < 1024L -> "$bytes B"
            bytes < 1024L * 1024L -> "${bytes / 1024L} KB"
            else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
        }
    }

    fun formatConversationTime(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return ""
        val diff = nowMs - timestampMs
        val dayMs = 24L * 60L * 60L * 1000L
        val pattern = when {
            isSameCalendarDay(timestampMs, nowMs) || (diff < dayMs && diff >= -dayMs) -> "HH:mm"
            diff < 7L * dayMs -> "EEE"
            else -> "d MMM"
        }
        return SimpleDateFormat(pattern, Locale.UK).format(Date(timestampMs))
    }

    fun formatMessageTime(timestampMs: Long): String {
        if (timestampMs <= 0L) return ""
        return SimpleDateFormat("HH:mm", Locale.UK).format(Date(timestampMs))
    }

    fun isSameCalendarDay(aMs: Long, bMs: Long): Boolean {
        if (aMs <= 0L || bMs <= 0L) return false
        val calA = Calendar.getInstance(Locale.UK).apply { timeInMillis = aMs }
        val calB = Calendar.getInstance(Locale.UK).apply { timeInMillis = bMs }
        return calA.get(Calendar.YEAR) == calB.get(Calendar.YEAR) &&
            calA.get(Calendar.DAY_OF_YEAR) == calB.get(Calendar.DAY_OF_YEAR)
    }

    fun formatThreadDayHeader(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return ""
        val calNow = Calendar.getInstance(Locale.UK).apply { timeInMillis = nowMs }
        val calTarget = Calendar.getInstance(Locale.UK).apply { timeInMillis = timestampMs }
        val calYesterday = (calNow.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val sameYear = calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR)
        val isToday = sameYear && calNow.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR)
        val isYesterday = calYesterday.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
            calYesterday.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR)
        return when {
            isToday -> "Today"
            isYesterday -> "Yesterday"
            sameYear -> SimpleDateFormat("EEEE, d MMM", Locale.UK).format(Date(timestampMs))
            else -> SimpleDateFormat("d MMM yyyy", Locale.UK).format(Date(timestampMs))
        }
    }

    private val OTP_KEYWORD_REGEX = Regex(
        "\\b(code|otp|pin|verify|verification|passcode|2fa|one[- ]time|security|login|sign[- ]?in)\\b",
        RegexOption.IGNORE_CASE
    )
    private val OTP_DIGITS_REGEX = Regex("(?<!\\d)(\\d{4,8})(?!\\d)")

    fun extractVerificationCode(body: String): String? {
        if (body.isBlank() || !OTP_KEYWORD_REGEX.containsMatchIn(body)) return null
        val candidates = OTP_DIGITS_REGEX.findAll(body).map { it.groupValues[1] }.toList()
        if (candidates.isEmpty()) return null
        val nonYear = candidates.firstOrNull { token ->
            val asInt = token.toIntOrNull() ?: 0
            !(token.length == 4 && asInt in 1990..2099)
        }
        return nonYear ?: candidates.firstOrNull()
    }

    fun messageReactionKey(isMms: Boolean, id: Long): String = "${if (isMms) "m" else "s"}_$id"

    data class SmsTapback(val emoji: String, val quotedText: String, val removed: Boolean)

    private val TAPBACK_VERBS = mapOf(
        "liked" to "\uD83D\uDC4D",
        "loved" to "❤️",
        "disliked" to "\uD83D\uDC4E",
        "laughed at" to "\uD83D\uDE02",
        "emphasized" to "‼️",
        "questioned" to "❓"
    )

    private val TAPBACK_ADD_REGEX = Regex(
        "^(liked|loved|disliked|laughed at|emphasized|questioned)\\s+[“\"](.+)[”\"]\\s*$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val TAPBACK_REMOVE_REGEX = Regex(
        "^removed\\s+(?:a|an)\\s+(.+?)\\s+from\\s+[“\"](.+)[”\"]\\s*$",
        setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
    )

    private val TAPBACK_REMOVE_NOUNS = mapOf(
        "heart" to "❤️", "like" to "\uD83D\uDC4D", "dislike" to "\uD83D\uDC4E",
        "laugh" to "\uD83D\uDE02", "emphasis" to "‼️", "question" to "❓"
    )

    /**
     * Detects an incoming tapback-style SMS (iOS / Google Messages reaction sent as plain text)
     * such as `Loved "nice one"` or `Removed a heart from "nice one"`. Returns null for normal messages.
     */
    fun parseTapback(body: String): SmsTapback? {
        val trimmed = body.trim()
        TAPBACK_ADD_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = TAPBACK_VERBS[m.groupValues[1].lowercase()] ?: return null
            return SmsTapback(emoji, m.groupValues[2].trim(), removed = false)
        }
        TAPBACK_REMOVE_REGEX.matchEntire(trimmed)?.let { m ->
            val emoji = TAPBACK_REMOVE_NOUNS[m.groupValues[1].lowercase()] ?: return null
            return SmsTapback(emoji, m.groupValues[2].trim(), removed = true)
        }
        return null
    }

    /**
     * Inverse of [parseTapback]. Goes out as a normal SMS so non-Stuff recipients read it as
     * text, while other Stuff phones turn it back into a reaction on the quoted message.
     */
    fun formatTapback(emoji: String, quotedText: String, removed: Boolean = false): String {
        val verb = TAPBACK_VERBS.entries.firstOrNull { it.value == emoji }?.key ?: "liked"
        val noun = TAPBACK_REMOVE_NOUNS.entries.firstOrNull { it.value == emoji }?.key ?: "like"
        val quote = quotedText.trim().ifBlank { "message" }
        return if (removed) {
            "Removed a $noun from \u201C$quote\u201D"
        } else {
            verb.replaceFirstChar { it.uppercase() } + " \u201C$quote\u201D"
        }
    }

    /**
     * Parses `/schedule` arguments like `"17:30 Pick up milk"`, `"25m Check in"`, or `"2h Call back"`.
     * Returns pair of (targetEpochMs, messageBody), or null if invalid.
     */
    fun parseScheduleInput(rawArgs: String, nowMs: Long = System.currentTimeMillis()): Pair<Long, String>? {
        val trimmed = rawArgs.trim()
        val firstSpace = trimmed.indexOf(' ')
        if (firstSpace <= 0) return null
        val timeToken = trimmed.substring(0, firstSpace).trim()
        val body = trimmed.substring(firstSpace + 1).trim()
        if (body.isEmpty()) return null

        val relMatch = Regex("^(\\d+)([mh])$", RegexOption.IGNORE_CASE).matchEntire(timeToken)
        if (relMatch != null) {
            val amount = relMatch.groupValues[1].toLongOrNull() ?: return null
            if (amount <= 0L) return null
            val unitMs = if (relMatch.groupValues[2].equals("h", ignoreCase = true)) 3_600_000L else 60_000L
            return (nowMs + amount * unitMs) to body
        }

        val clockMatch = Regex("^(\\d{1,2}):(\\d{2})$").matchEntire(timeToken)
        if (clockMatch != null) {
            val hour = clockMatch.groupValues[1].toIntOrNull() ?: return null
            val min = clockMatch.groupValues[2].toIntOrNull() ?: return null
            if (hour !in 0..23 || min !in 0..59) return null
            val targetCal = Calendar.getInstance(Locale.UK).apply {
                timeInMillis = nowMs
                set(Calendar.HOUR_OF_DAY, hour)
                set(Calendar.MINUTE, min)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= nowMs) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
            return targetCal.timeInMillis to body
        }
        return null
    }
}
