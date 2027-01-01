package com.eli.sms

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class SmsMultipartAndFormattingTest {

    @Test
    fun estimateSegmentsGsm7SingleAndMultipartBoundaries() {
        val empty = SmsFormatting.estimateSegments("")
        assertEquals(0, empty.segmentCount)
        assertEquals(160, empty.remainingInCurrentSegment)
        assertFalse(empty.isUnicode)

        val exact160 = SmsFormatting.estimateSegments("a".repeat(160))
        assertEquals(1, exact160.segmentCount)
        assertEquals(0, exact160.remainingInCurrentSegment)
        assertFalse(exact160.isUnicode)

        val chars161 = SmsFormatting.estimateSegments("a".repeat(161))
        assertEquals(2, chars161.segmentCount)
        assertEquals(153, chars161.maxPerSegment)
        assertFalse(chars161.isUnicode)

        val exact306 = SmsFormatting.estimateSegments("a".repeat(306))
        assertEquals(2, exact306.segmentCount)

        val chars307 = SmsFormatting.estimateSegments("a".repeat(307))
        assertEquals(3, chars307.segmentCount)
    }

    @Test
    fun estimateSegmentsCountsGsmExtendedCharsAsTwoSeptets() {
        // 80 euro signs = 160 septets -> 1 segment
        val eightyEuros = SmsFormatting.estimateSegments("€".repeat(80))
        assertFalse(eightyEuros.isUnicode)
        assertEquals(1, eightyEuros.segmentCount)
        assertEquals(160, eightyEuros.codeUnitsUsed)

        // 81 euro signs = 162 septets -> 2 segments
        val eightyOneEuros = SmsFormatting.estimateSegments("€".repeat(81))
        assertFalse(eightyOneEuros.isUnicode)
        assertEquals(2, eightyOneEuros.segmentCount)
    }

    @Test
    fun estimateSegmentsUcs2UnicodeAndEmoji() {
        val exact70 = SmsFormatting.estimateSegments("你".repeat(70))
        assertTrue(exact70.isUnicode)
        assertEquals(1, exact70.segmentCount)
        assertEquals(0, exact70.remainingInCurrentSegment)

        val chars71 = SmsFormatting.estimateSegments("你".repeat(71))
        assertTrue(chars71.isUnicode)
        assertEquals(2, chars71.segmentCount)
        assertEquals(67, chars71.maxPerSegment)

        val emoji = SmsFormatting.estimateSegments("Hello 😀")
        assertTrue(emoji.isUnicode)
        assertEquals(1, emoji.segmentCount)
    }

    @Test
    fun normalizePhoneForComparisonMatchesEquivalentFormats() {
        assertEquals(
            SmsFormatting.normalizePhoneForComparison("+1 (555) 010-2345"),
            SmsFormatting.normalizePhoneForComparison("15550102345")
        )
        assertEquals("5550100", SmsFormatting.normalizePhoneForComparison("555-0100"))
        assertEquals("10086", SmsFormatting.normalizePhoneForComparison("10086"))
        assertEquals("", SmsFormatting.normalizePhoneForComparison("   "))
        assertEquals("", SmsFormatting.normalizePhoneForComparison(null))
    }

    @Test
    fun normalizeTimestampMsConvertsMmsSecondsAndSortsChronologically() {
        val mmsSec = 1_700_000_050L
        val mmsMs = SmsFormatting.normalizeTimestampMs(mmsSec, isMms = true)
        assertEquals(1_700_000_050_000L, mmsMs)

        val sms1 = SmsMmsMessage(
            id = 1L,
            threadId = 10L,
            isMms = false,
            address = "+15550101",
            body = "First",
            timestampMs = SmsFormatting.normalizeTimestampMs(1_700_000_000_000L, isMms = false),
            isOutgoing = false,
            status = MessageDeliveryStatus.RECEIVED
        )
        val mms2 = SmsMmsMessage(
            id = 2L,
            threadId = 10L,
            isMms = true,
            address = "+15550101",
            body = "Middle MMS",
            timestampMs = mmsMs,
            isOutgoing = true,
            status = MessageDeliveryStatus.SENT
        )
        val sms3 = SmsMmsMessage(
            id = 3L,
            threadId = 10L,
            isMms = false,
            address = "+15550101",
            body = "Last",
            timestampMs = 1_700_000_100_000L,
            isOutgoing = false,
            status = MessageDeliveryStatus.RECEIVED
        )

        val merged = SmsFormatting.mergeAndSortMessages(listOf(sms3, sms1), listOf(mms2))
        assertEquals(listOf("First", "Middle MMS", "Last"), merged.map { it.body })
    }

    @Test
    fun concatMultipartBodiesJoinsSafely() {
        assertEquals("Hello World!", SmsFormatting.concatMultipartBodies(listOf("Hello ", null, "World!", "")))
        assertEquals("", SmsFormatting.concatMultipartBodies(emptyList()))
    }

    @Test
    fun extractVerificationCodeDetectsOtpAndIgnoresNormalNumbers() {
        assertEquals("482910", SmsFormatting.extractVerificationCode("Your verification code is 482910. Do not share."))
        assertEquals("9104", SmsFormatting.extractVerificationCode("PIN: 9104 for bank login"))
        assertNull(SmsFormatting.extractVerificationCode("See you at 1430 at 2245 Queen Street"))
    }

    @Test
    fun formatThreadDayHeaderReturnsTodayAndYesterday() {
        val now = Calendar.getInstance(Locale.UK).apply {
            set(2026, Calendar.NOVEMBER, 26, 10, 0, 0)
        }.timeInMillis
        assertEquals("Today", SmsFormatting.formatThreadDayHeader(now - 30_000L, now))
        assertEquals("Yesterday", SmsFormatting.formatThreadDayHeader(now - 24L * 3600_000L, now))
        assertTrue(SmsFormatting.isSameCalendarDay(now, now - 30_000L))
        assertFalse(SmsFormatting.isSameCalendarDay(now, now - 24L * 3600_000L))
    }

    @Test
    fun formatThreadDayHeaderReturnsYesterdayAcrossYearBoundary() {
        val jan1 = Calendar.getInstance(Locale.UK).apply {
            set(2027, Calendar.JANUARY, 1, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec31 = Calendar.getInstance(Locale.UK).apply {
            set(2026, Calendar.DECEMBER, 31, 23, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("Yesterday", SmsFormatting.formatThreadDayHeader(dec31, jan1))
    }

    @Test
    fun parseScheduleInputParsesRelativeAndClockTimes() {
        val now = Calendar.getInstance(Locale.UK).apply {
            set(2026, Calendar.NOVEMBER, 26, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val relMins = SmsFormatting.parseScheduleInput("25m Check in", now)
        assertEquals(now + 25L * 60_000L, relMins?.first)
        assertEquals("Check in", relMins?.second)

        val relHours = SmsFormatting.parseScheduleInput("2h Call later", now)
        assertEquals(now + 2L * 3_600_000L, relHours?.first)
        assertEquals("Call later", relHours?.second)

        val clockLaterToday = SmsFormatting.parseScheduleInput("17:30 Dinner", now)
        assertTrue((clockLaterToday?.first ?: 0L) > now)
        assertEquals("Dinner", clockLaterToday?.second)

        assertNull(SmsFormatting.parseScheduleInput("99:00 bad", now))
        assertNull(SmsFormatting.parseScheduleInput("15m", now))
    }
}
