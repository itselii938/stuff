package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffAppHealthTest {

    private val t0 = 1_000_000L

    @Test
    fun `one death is not a pattern`() {
        val book = StreakBook.bump("", "camera", t0)
        assertEquals(1, StreakBook.count(book, "camera", t0))
        assertTrue(StreakBook.count(book, "camera", t0) < StuffAppHealth.OFFENDER)
    }

    @Test
    fun `a second death in a row makes it an offender`() {
        val once = StreakBook.bump("", "camera", t0)
        val twice = StreakBook.bump(once, "camera", t0 + 5_000)
        assertEquals(2, StreakBook.count(twice, "camera", t0 + 5_000))
        assertTrue(StreakBook.count(twice, "camera", t0 + 5_000) >= StuffAppHealth.OFFENDER)
    }

    @Test
    fun `opening the app clears what it did`() {
        val twice = StreakBook.bump(StreakBook.bump("", "camera", t0), "camera", t0)
        val cleared = StreakBook.forget(twice, "camera")
        assertEquals(0, StreakBook.count(cleared, "camera", t0))
    }

    @Test
    fun `a streak nobody added to goes stale`() {
        // Otherwise one bad afternoon leaves an app opening fresh for the rest of the install.
        val old = StreakBook.bump("", "camera", t0)
        val later = t0 + StuffAppHealth.MEMORY_MS + 1
        assertEquals(0, StreakBook.count(old, "camera", later))
    }

    @Test
    fun `a stale death does not stack onto a fresh one`() {
        val old = StreakBook.bump("", "camera", t0)
        val fresh = StreakBook.bump(old, "camera", t0 + StuffAppHealth.MEMORY_MS + 1)
        assertEquals(1, StreakBook.count(fresh, "camera", t0 + StuffAppHealth.MEMORY_MS + 1))
    }

    @Test
    fun `apps do not share a streak`() {
        val one = StreakBook.bump("", "camera", t0)
        val two = StreakBook.bump(one, "notes", t0)
        assertEquals(1, StreakBook.count(two, "camera", t0))
        assertEquals(1, StreakBook.count(two, "notes", t0))
    }

    @Test
    fun `a file that will not parse reads as empty and still records`() {
        val half = "{\"camera\":[1,"
        assertEquals(0, StreakBook.count(half, "camera", t0))
        val next = StreakBook.bump(half, "camera", t0)
        assertEquals(1, StreakBook.count(next, "camera", t0))
    }

    @Test
    fun `stale entries are dropped instead of kept forever`() {
        val old = StreakBook.bump(StreakBook.bump("", "camera", t0), "notes", t0)
        val later = t0 + StuffAppHealth.MEMORY_MS + 1
        val next = StreakBook.bump(old, "weather", later)
        assertEquals(0, StreakBook.count(next, "camera", later))
        assertEquals(0, StreakBook.count(next, "notes", later))
        assertEquals(1, StreakBook.count(next, "weather", later))
    }
}