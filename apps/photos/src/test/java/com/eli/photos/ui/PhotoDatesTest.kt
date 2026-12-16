package com.eli.photos.ui

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.ZoneId
import java.time.ZonedDateTime

class PhotoDatesTest {
    private val zone = ZoneId.of("Pacific/Auckland")
    private fun millis(y: Int, m: Int, d: Int, h: Int = 12): Long =
        ZonedDateTime.of(y, m, d, h, 0, 0, 0, zone).toInstant().toEpochMilli()

    @Test
    fun labelStepThroughWeekToDateToYear() {
        val now = millis(2026, 12, 16)
        assertEquals("Today", photoDateLabel(millis(2026, 12, 16, 9), now, zone))
        assertEquals("Yesterday", photoDateLabel(millis(2026, 12, 15), now, zone))
        assertEquals("Mon", photoDateLabel(millis(2026, 12, 14), now, zone))
        assertEquals("Thu", photoDateLabel(millis(2026, 12, 10), now, zone))
        assertEquals("Tue 8 Dec", photoDateLabel(millis(2026, 12, 8), now, zone))
        assertEquals("Wed 31 Dec 2025", photoDateLabel(millis(2025, 12, 31), now, zone))
    }

    @Test
    fun daysLeftRoundsUpAndStopsAtZero() {
        val now = 1_000_000_000L
        assertEquals("30 days left", daysLeftLabel(now + 30L * 86_400_000L - 1, now))
        assertEquals("1 day left", daysLeftLabel(now + 3_600_000L, now))
        assertEquals("Deleting soon", daysLeftLabel(now - 1, now))
        assertEquals(null, daysLeftLabel(0L, now))
    }
}