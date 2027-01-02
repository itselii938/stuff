package com.eli.phone

import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.Calendar
import java.util.Locale

class PhoneLogicTest {

    private val contacts = listOf(
        PhoneContact(1L, "Alice Johnson", listOf("+1 555-0101")),
        PhoneContact(2L, "Bob Smith", listOf("555-0199")),
        PhoneContact(3L, "Charlie", listOf("021 123 4567"))
    )

    @Test
    fun toT9Digits_mapsLettersAndNumbers() {
        assertEquals("25423", PhoneLogic.toT9Digits("Alice"))
        assertEquals("262", PhoneLogic.toT9Digits("Bob"))
    }

    @Test
    fun matchT9_findsByNameOrNumber() {
        assertEquals(listOf("Alice Johnson"), PhoneLogic.matchT9(contacts, "254").map { it.displayName })
        assertEquals(listOf("Bob Smith"), PhoneLogic.matchT9(contacts, "0199").map { it.displayName })
        assertEquals(emptyList<PhoneContact>(), PhoneLogic.matchT9(contacts, ""))
    }

    @Test
    fun formatCallDuration_formatsMinutesSeconds() {
        assertEquals("0:00", PhoneLogic.formatCallDuration(-3L))
        assertEquals("1:05", PhoneLogic.formatCallDuration(65L))
    }

    @Test
    fun contactInitialsAndSections_workProperly() {
        assertEquals("AJ", PhoneLogic.contactInitials("Alice Johnson"))
        assertEquals("C", PhoneLogic.contactInitials("Charlie"))
        assertEquals("#", PhoneLogic.contactInitials("1234"))
        assertEquals("A", PhoneLogic.contactSectionLetter("alice"))
        assertEquals("#", PhoneLogic.contactSectionLetter("0800 111"))
    }

    @Test
    fun groupCallLogsByDay_groupsTodayYesterdayAndClustersSameCalls() {
        val now = Calendar.getInstance(Locale.UK).apply {
            set(2026, Calendar.NOVEMBER, 26, 15, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis

        val todayCall1 = CallLogEntry(1L, "021123456", "Alice", CallDirection.MISSED, now - 10_000L, 0L)
        val todayCall2 = CallLogEntry(2L, "021123456", "Alice", CallDirection.MISSED, now - 60_000L, 0L)
        val todayCall3 = CallLogEntry(3L, "021999999", "Bob", CallDirection.OUTGOING, now - 120_000L, 45L)
        val yesterdayCall = CallLogEntry(4L, "021999999", "Bob", CallDirection.INCOMING, now - 24L * 3600_000L, 12L)

        val sections = PhoneLogic.groupCallLogsByDay(
            entries = listOf(todayCall1, todayCall2, todayCall3, yesterdayCall),
            nowMs = now
        )

        assertEquals(2, sections.size)
        assertEquals("Today", sections[0].label)
        assertEquals(2, sections[0].clusters.size)
        assertEquals(2, sections[0].clusters[0].count)
        assertEquals("Yesterday", sections[1].label)
        assertEquals(1, sections[1].clusters.size)
    }

    @Test
    fun filterAndT9_matchNicknameCompanyJobTitleEmailAndNotes() {
        val richContacts = listOf(
            PhoneContact(
                id = 10L,
                displayName = "Hannah Lee",
                numbers = listOf("021 777 8888"),
                emails = listOf("hannah@acme.nz"),
                nickname = "Han",
                company = "Acme Robotics",
                department = "Hardware",
                jobTitle = "Lead Engineer",
                notes = "Met at Auckland summit"
            ),
            PhoneContact(
                id = 11L,
                displayName = "David Park",
                numbers = listOf("022 333 4444"),
                emails = listOf("david@studio.io"),
                company = "North Studio"
            )
        )

        assertEquals(listOf("Hannah Lee"), PhoneLogic.filterContacts(richContacts, "acme").map { it.displayName })
        assertEquals(listOf("Hannah Lee"), PhoneLogic.filterContacts(richContacts, "engineer").map { it.displayName })
        assertEquals(listOf("Hannah Lee"), PhoneLogic.filterContacts(richContacts, "auckland").map { it.displayName })
        assertEquals(listOf("David Park"), PhoneLogic.filterContacts(richContacts, "studio.io").map { it.displayName })

        // T9 for "Acme" (2263) and "Han" (426)
        assertEquals(listOf("Hannah Lee"), PhoneLogic.matchT9(richContacts, "2263").map { it.displayName })
        assertEquals(listOf("Hannah Lee"), PhoneLogic.matchT9(richContacts, "426").map { it.displayName })
    }

    @Test
    fun formatDayHeader_returnsYesterdayAcrossYearBoundary() {
        val jan1 = Calendar.getInstance(Locale.UK).apply {
            set(2027, Calendar.JANUARY, 1, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        val dec31 = Calendar.getInstance(Locale.UK).apply {
            set(2026, Calendar.DECEMBER, 31, 23, 30, 0)
            set(Calendar.MILLISECOND, 0)
        }.timeInMillis
        assertEquals("Yesterday", PhoneLogic.formatDayHeader(dec31, jan1))
    }

    @Test
    fun secretCodePattern_matchesStandardAndroidCodesOnly() {
        val pattern = Regex("^\\*#\\*#([0-9]+)#\\*#\\*$")
        assertEquals("4636", pattern.matchEntire("*#*#4636#*#*")?.groupValues?.get(1))
        assertEquals(null, pattern.matchEntire("*#1234#"))
        assertEquals(null, pattern.matchEntire("0211234567"))
    }
}
