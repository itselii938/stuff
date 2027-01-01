package com.eli.calendar.domain

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.YearMonth
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale

data class CalendarEventItem(
    val id: String,
    val title: String,
    val notes: String = "",
    val startMillis: Long,
    val endMillis: Long,
    val remindMinutesBefore: Int = 15,
    val isFromSystemCalendar: Boolean = false,
    val isAllDay: Boolean = false
)

object CalendarLogic {

    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm", Locale.UK)
    private val shortDateFmt = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

    fun buildMonthGridDays(month: YearMonth): List<LocalDate?> {
        val firstDay = month.atDay(1)
        val leadingEmpty = firstDay.dayOfWeek.value % 7 // Sunday = 0
        val totalDays = month.lengthOfMonth()
        val cells = ArrayList<LocalDate?>(42)
        repeat(leadingEmpty) { cells.add(null) }
        for (d in 1..totalDays) {
            cells.add(month.atDay(d))
        }
        while (cells.size % 7 != 0) {
            cells.add(null)
        }
        return cells
    }

    fun eventLocalDateRange(
        event: CalendarEventItem,
        zone: ZoneId = ZoneId.systemDefault()
    ): Pair<LocalDate, LocalDate> {
        val effectiveZone = if (event.isAllDay && event.isFromSystemCalendar) ZoneOffset.UTC else zone
        val startDate = Instant.ofEpochMilli(event.startMillis).atZone(effectiveZone).toLocalDate()
        val endInstantMillis = (event.endMillis - 1L).coerceAtLeast(event.startMillis)
        val endDate = Instant.ofEpochMilli(endInstantMillis).atZone(effectiveZone).toLocalDate()
        return startDate to endDate
    }

    fun eventDatesInRange(
        events: List<CalendarEventItem>,
        zone: ZoneId = ZoneId.systemDefault()
    ): Set<LocalDate> {
        val dates = mutableSetOf<LocalDate>()
        for (event in events) {
            val (startDate, endDate) = eventLocalDateRange(event, zone)
            var d = startDate
            var steps = 0
            while (!d.isAfter(endDate) && steps < 366) {
                dates.add(d)
                d = d.plusDays(1)
                steps++
            }
        }
        return dates
    }

    fun eventsForDate(
        events: List<CalendarEventItem>,
        date: LocalDate,
        zone: ZoneId = ZoneId.systemDefault()
    ): List<CalendarEventItem> {
        val startOfDay = date.atStartOfDay(zone).toInstant().toEpochMilli()
        val endOfDay = date.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()
        return events
            .filter { event ->
                if (event.isAllDay && event.isFromSystemCalendar) {
                    val (startDate, endDate) = eventLocalDateRange(event, zone)
                    !date.isBefore(startDate) && !date.isAfter(endDate)
                } else {
                    event.startMillis < endOfDay && event.endMillis > startOfDay
                }
            }
            .sortedWith(compareByDescending<CalendarEventItem> { it.isAllDay }.thenBy { it.startMillis })
    }

    fun nextUpcomingEvent(
        events: List<CalendarEventItem>,
        nowMillis: Long = System.currentTimeMillis()
    ): CalendarEventItem? {
        return events
            .filter { it.endMillis >= nowMillis }
            .minByOrNull { it.startMillis }
    }

    fun formatEventTimeRange(
        startMillis: Long,
        endMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): String {
        val s = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalTime()
        val e = Instant.ofEpochMilli(endMillis).atZone(zone).toLocalTime()
        return "${s.format(timeFmt)} to ${e.format(timeFmt)}"
    }

    fun formatEventSchedule(
        event: CalendarEventItem,
        zone: ZoneId = ZoneId.systemDefault()
    ): String = if (event.isAllDay) "All day" else formatEventTimeRange(event.startMillis, event.endMillis, zone)

    fun formatEventDate(
        startMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): String = Instant.ofEpochMilli(startMillis).atZone(zone).toLocalDate().format(shortDateFmt)

    fun reminderTriggerMillis(event: CalendarEventItem): Long? {
        if (event.remindMinutesBefore < 0) return null
        return event.startMillis - event.remindMinutesBefore * 60_000L
    }

    fun filterEvents(events: List<CalendarEventItem>, query: String): List<CalendarEventItem> {
        val q = query.trim()
        if (q.isEmpty()) return emptyList()
        return events.filter {
            it.title.contains(q, ignoreCase = true) ||
                it.notes.contains(q, ignoreCase = true)
        }
    }

    fun combineDateAndTime(
        date: LocalDate,
        hour: Int,
        minute: Int,
        zone: ZoneId = ZoneId.systemDefault()
    ): Long {
        val time = LocalTime.of(hour.coerceIn(0, 23), minute.coerceIn(0, 59))
        return date.atTime(time).atZone(zone).toInstant().toEpochMilli()
    }
}
