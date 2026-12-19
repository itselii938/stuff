package com.eli.calendar.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset

class CalendarLogicTest {

    @Test
    fun buildMonthGridDays_divisibleBy7AndHasAllDays() {
        val cells = CalendarLogic.buildMonthGridDays(YearMonth.of(2026, 11))
        assertEquals(0, cells.size % 7)
        assertEquals(30, cells.filterNotNull().size)
    }

    @Test
    fun eventsForDate_andNextUpcomingEvent_filterAndSort() {
        val zone = ZoneOffset.UTC
        val d1 = LocalDate.of(2026, 11, 25)
        val e1 = CalendarEventItem("1", "Standup", "", CalendarLogic.combineDateAndTime(d1, 9, 0, zone), CalendarLogic.combineDateAndTime(d1, 9, 30, zone))
        val e2 = CalendarEventItem("2", "Lunch", "", CalendarLogic.combineDateAndTime(d1, 12, 0, zone), CalendarLogic.combineDateAndTime(d1, 13, 0, zone))
        val dayEvents = CalendarLogic.eventsForDate(listOf(e2, e1), d1, zone)
        assertEquals(listOf("1", "2"), dayEvents.map { it.id })

        val next = CalendarLogic.nextUpcomingEvent(listOf(e2, e1), CalendarLogic.combineDateAndTime(d1, 10, 0, zone))
        assertEquals("2", next?.id)
        assertNull(CalendarLogic.nextUpcomingEvent(listOf(e1), CalendarLogic.combineDateAndTime(d1, 10, 0, zone)))
    }

    @Test
    fun allDayEvents_sortFirstFormatAsAllDayAndComputeReminderTriggers() {
        val zone = ZoneOffset.UTC
        val d1 = LocalDate.of(2026, 11, 25)
        val timed = CalendarEventItem(
            id = "t1",
            title = "Meeting",
            notes = "Room B",
            startMillis = CalendarLogic.combineDateAndTime(d1, 9, 0, zone),
            endMillis = CalendarLogic.combineDateAndTime(d1, 10, 0, zone),
            remindMinutesBefore = 15,
            isAllDay = false
        )
        val allDay = CalendarEventItem(
            id = "a1",
            title = "Public holiday",
            notes = "",
            startMillis = CalendarLogic.combineDateAndTime(d1, 10, 0, zone),
            endMillis = CalendarLogic.combineDateAndTime(d1, 23, 59, zone),
            remindMinutesBefore = -1,
            isAllDay = true
        )

        val sorted = CalendarLogic.eventsForDate(listOf(timed, allDay), d1, zone)
        assertEquals(listOf("a1", "t1"), sorted.map { it.id })
        assertEquals("All day", CalendarLogic.formatEventSchedule(allDay, zone))
        assertEquals(timed.startMillis - 15 * 60_000L, CalendarLogic.reminderTriggerMillis(timed))
        assertNull(CalendarLogic.reminderTriggerMillis(allDay))
        assertEquals(listOf("t1"), CalendarLogic.filterEvents(listOf(timed, allDay), "room").map { it.id })
    }
}
