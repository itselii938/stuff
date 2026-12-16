package com.eli.photos.ui

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

private val WEEKDAY = DateTimeFormatter.ofPattern("EEE", Locale.UK)
private val DAY_MONTH = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)
private val FULL_DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.UK)

fun photoDateLabel(itemMillis: Long, nowMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
    val date = Instant.ofEpochMilli(itemMillis).atZone(zone).toLocalDate()
    val today = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(date, today)
    return when {
        days == 0L -> "Today"
        days == 1L -> "Yesterday"
        days in 2..6 -> date.format(WEEKDAY)
        date.year == today.year -> date.format(DAY_MONTH)
        else -> date.format(FULL_DATE)
    }
}

fun daysLeftLabel(expiresMillis: Long, nowMillis: Long): String? {
    if (expiresMillis <= 0L) return null
    val remaining = expiresMillis - nowMillis
    if (remaining <= 0L) return "Deleting soon"
    val days = ((remaining + 86_399_999L) / 86_400_000L).toInt()
    return if (days == 1) "1 day left" else "$days days left"
}