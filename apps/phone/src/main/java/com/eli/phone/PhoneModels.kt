package com.eli.phone

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

enum class CallDirection {
    INCOMING,
    OUTGOING,
    MISSED,
    REJECTED,
    UNKNOWN
}

data class ContactFieldValue(
    val value: String,
    val label: String = "Other",
    val type: Int = 0
)

data class ContactDraft(
    val displayName: String,
    val phones: List<ContactFieldValue> = emptyList(),
    val emails: List<ContactFieldValue> = emptyList(),
    val nickname: String = "",
    val company: String = "",
    val department: String = "",
    val jobTitle: String = "",
    val address: String = "",
    val website: String = "",
    val birthday: String = "",
    val notes: String = ""
)

data class PhoneContact(
    val id: Long,
    val displayName: String,
    val numbers: List<String>,
    val emails: List<String> = emptyList(),
    val isFavorite: Boolean = false,
    val photoUri: String? = null,
    val labeledPhones: List<ContactFieldValue> = numbers.map { ContactFieldValue(it, "Mobile", 2) },
    val labeledEmails: List<ContactFieldValue> = emails.map { ContactFieldValue(it, "Home", 1) },
    val nickname: String = "",
    val company: String = "",
    val department: String = "",
    val jobTitle: String = "",
    val address: String = "",
    val website: String = "",
    val birthday: String = "",
    val notes: String = ""
) {
    val primaryNumber: String get() = numbers.firstOrNull().orEmpty()
    val organizationSummary: String
        get() = listOf(jobTitle, company, department)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .joinToString(" · ")
}

data class CallLogEntry(
    val id: Long,
    val number: String,
    val cachedName: String?,
    val direction: CallDirection,
    val timestampMs: Long,
    val durationSec: Long,
    val photoUri: String? = null
)

data class CallLogCluster(
    val primary: CallLogEntry,
    val entries: List<CallLogEntry>
) {
    val count: Int get() = entries.size
}

data class CallDaySection(
    val dayKey: Long,
    val label: String,
    val clusters: List<CallLogCluster>
)

object PhoneLogic {
    fun toT9Digits(input: String): String = buildString(input.length) {
        for (ch in input.lowercase()) {
            when (ch) {
                in '0'..'9', '*', '#' -> append(ch)
                'a', 'b', 'c' -> append('2')
                'd', 'e', 'f' -> append('3')
                'g', 'h', 'i' -> append('4')
                'j', 'k', 'l' -> append('5')
                'm', 'n', 'o' -> append('6')
                'p', 'q', 'r', 's' -> append('7')
                't', 'u', 'v' -> append('8')
                'w', 'x', 'y', 'z' -> append('9')
            }
        }
    }

    fun matchT9(contacts: List<PhoneContact>, query: String): List<PhoneContact> {
        val q = toT9Digits(query)
        if (q.isEmpty()) return emptyList()
        return contacts.filter { contact ->
            toT9Digits(contact.displayName).contains(q) ||
                (contact.nickname.isNotBlank() && toT9Digits(contact.nickname).contains(q)) ||
                (contact.company.isNotBlank() && toT9Digits(contact.company).contains(q)) ||
                (contact.jobTitle.isNotBlank() && toT9Digits(contact.jobTitle).contains(q)) ||
                contact.numbers.any { num -> toT9Digits(num).contains(q) }
        }
    }

    fun filterContacts(contacts: List<PhoneContact>, query: String): List<PhoneContact> {
        val q = query.trim().lowercase()
        if (q.isEmpty()) return contacts
        val digitsQuery = q.filter { it.isDigit() || it == '+' }
        return contacts.filter { contact ->
            contact.displayName.lowercase().contains(q) ||
                contact.nickname.lowercase().contains(q) ||
                contact.company.lowercase().contains(q) ||
                contact.department.lowercase().contains(q) ||
                contact.jobTitle.lowercase().contains(q) ||
                contact.notes.lowercase().contains(q) ||
                contact.emails.any { it.lowercase().contains(q) } ||
                contact.numbers.any { num ->
                    num.lowercase().contains(q) ||
                        (digitsQuery.isNotEmpty() && num.filter { it.isDigit() || it == '+' }.contains(digitsQuery))
                }
        }
    }

    fun contactInitials(name: String): String {
        val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "#"
        val first = parts.first().firstOrNull()?.uppercaseChar() ?: '#'
        if (!first.isLetter()) return "#"
        val second = parts.getOrNull(1)?.firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar()
        return if (second != null) "$first$second" else "$first"
    }

    fun contactSectionLetter(name: String): String {
        val first = name.trim().firstOrNull()?.uppercaseChar() ?: return "#"
        return if (first in 'A'..'Z') first.toString() else "#"
    }

    fun formatCallDuration(durationSec: Long): String {
        val safe = durationSec.coerceAtLeast(0L)
        val mins = safe / 60L
        val secs = safe % 60L
        return "%d:%02d".format(mins, secs)
    }

    fun formatCallDurationReadable(durationSec: Long): String {
        val safe = durationSec.coerceAtLeast(0L)
        if (safe == 0L) return "Not answered"
        val hours = safe / 3600L
        val mins = (safe % 3600L) / 60L
        val secs = safe % 60L
        return when {
            hours > 0 -> "${hours}h ${mins}m ${secs}s"
            mins > 0 -> "${mins}m ${secs}s"
            else -> "${secs}s"
        }
    }

    fun normalizeNumberKey(number: String): String {
        val digits = number.filter { it.isDigit() || it == '+' }
        return if (digits.length > 9) digits.takeLast(9) else digits.ifBlank { number.trim() }
    }

    fun formatDayHeader(timestampMs: Long, nowMs: Long = System.currentTimeMillis()): String {
        if (timestampMs <= 0L) return "Earlier"
        val calNow = Calendar.getInstance(Locale.UK).apply { timeInMillis = nowMs }
        val calTarget = Calendar.getInstance(Locale.UK).apply { timeInMillis = timestampMs }
        val calYesterday = (calNow.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, -1) }
        val isToday = calNow.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
            calNow.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR)
        val isYesterday = calYesterday.get(Calendar.YEAR) == calTarget.get(Calendar.YEAR) &&
            calYesterday.get(Calendar.DAY_OF_YEAR) == calTarget.get(Calendar.DAY_OF_YEAR)
        return when {
            isToday -> "Today"
            isYesterday -> "Yesterday"
            else -> SimpleDateFormat("EEE, d MMM", Locale.UK).format(Date(timestampMs))
        }
    }

    fun formatTime24OrShort(timestampMs: Long): String {
        if (timestampMs <= 0L) return ""
        return SimpleDateFormat("HH:mm", Locale.UK).format(Date(timestampMs))
    }

    fun groupCallLogsByDay(
        entries: List<CallLogEntry>,
        nowMs: Long = System.currentTimeMillis()
    ): List<CallDaySection> {
        if (entries.isEmpty()) return emptyList()
        val cal = Calendar.getInstance(Locale.UK)
        fun dayBucket(ts: Long): Long {
            cal.timeInMillis = ts
            cal.set(Calendar.HOUR_OF_DAY, 0)
            cal.set(Calendar.MINUTE, 0)
            cal.set(Calendar.SECOND, 0)
            cal.set(Calendar.MILLISECOND, 0)
            return cal.timeInMillis
        }

        val sorted = entries.sortedByDescending { it.timestampMs }
        val dayMap = linkedMapOf<Long, MutableList<CallLogEntry>>()
        for (entry in sorted) {
            dayMap.getOrPut(dayBucket(entry.timestampMs)) { mutableListOf() }.add(entry)
        }

        return dayMap.map { (dayKey, dayEntries) ->
            val clusters = mutableListOf<CallLogCluster>()
            var currentGroup = mutableListOf<CallLogEntry>()

            for (entry in dayEntries) {
                val prev = currentGroup.firstOrNull()
                val sameContactAndDir = prev != null &&
                    prev.direction == entry.direction &&
                    normalizeNumberKey(prev.number) == normalizeNumberKey(entry.number)
                if (sameContactAndDir) {
                    currentGroup.add(entry)
                } else {
                    if (currentGroup.isNotEmpty()) {
                        clusters.add(CallLogCluster(currentGroup.first(), currentGroup.toList()))
                    }
                    currentGroup = mutableListOf(entry)
                }
            }
            if (currentGroup.isNotEmpty()) {
                clusters.add(CallLogCluster(currentGroup.first(), currentGroup.toList()))
            }

            CallDaySection(
                dayKey = dayKey,
                label = formatDayHeader(dayEntries.first().timestampMs, nowMs),
                clusters = clusters
            )
        }
    }
}
