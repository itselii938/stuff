package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffBootGuardDecisionTest {

    private fun next(
        attempts: Int,
        verdict: StuffProcessExit.Verdict,
        fresh: Boolean = true,
    ) = StuffBootGuardDecision.next(attempts, verdict, fresh)

    @Test
    fun `a low memory kill resets the streak instead of counting`() {
        val result = next(attempts = 1, verdict = StuffProcessExit.Verdict.CLEAN)
        assertEquals(0, result.attempts)
        assertTrue(result.clearTier)
    }

    @Test
    fun `an update restart resets the streak`() {
        val result = next(attempts = 1, verdict = StuffProcessExit.Verdict.CLEAN)
        assertEquals(0, result.attempts)
        assertTrue(result.clearTier)
    }

    @Test
    fun `one clean restart wipes a climb that was already underway`() {
        val result = next(attempts = 1, verdict = StuffProcessExit.Verdict.CLEAN)
        assertEquals(0, result.attempts)
        assertTrue("the tier has to fall back too", result.clearTier)
    }

    @Test
    fun `two real crashes in a row reach the threshold`() {
        val first = next(attempts = 0, verdict = StuffProcessExit.Verdict.CRASH)
        assertEquals(1, first.attempts)
        assertEquals(StuffBootGuardDecision.SAFE_THRESHOLD, first.threshold)
        assertFalse(first.clearTier)

        val second = next(attempts = first.attempts, verdict = StuffProcessExit.Verdict.CRASH)
        assertEquals(2, second.attempts)
        assertTrue(second.attempts >= second.threshold)
    }

    @Test
    fun `a crash then a clean kill does not escalate`() {
        val crashed = next(attempts = 0, verdict = StuffProcessExit.Verdict.CRASH)
        val killed = next(attempts = crashed.attempts, verdict = StuffProcessExit.Verdict.CLEAN)
        assertEquals(0, killed.attempts)
        assertTrue(killed.attempts < killed.threshold)
    }

    @Test
    fun `a start with nothing to go on is not counted at all`() {
        val result = next(attempts = 0, verdict = StuffProcessExit.Verdict.UNKNOWN, fresh = false)
        assertEquals(0, result.attempts)
        assertTrue(result.attempts < result.threshold)
        assertFalse(result.clearTier)
    }

    @Test
    fun `no evidence never climbs the ladder however many launches happen`() {
        var attempts = 0
        repeat(6) {
            attempts = next(attempts, StuffProcessExit.Verdict.UNKNOWN, fresh = false).attempts
        }
        assertEquals(0, attempts)
    }

    @Test
    fun `an unexplained but real death needs three before escalating`() {
        var attempts = 0
        repeat(2) {
            attempts = next(attempts, StuffProcessExit.Verdict.UNKNOWN, fresh = true).attempts
        }
        assertEquals(2, attempts)
        assertTrue(attempts < StuffBootGuardDecision.BLIND_THRESHOLD)

        val third = next(attempts, StuffProcessExit.Verdict.UNKNOWN, fresh = true)
        assertEquals(3, third.attempts)
        assertTrue(third.attempts >= third.threshold)
    }

    @Test
    fun `no reason is described as a crash unless it is one`() {
        assertTrue(StuffProcessExit.readsAsCrash("crash"))
        assertTrue(StuffProcessExit.readsAsCrash("native crash"))
        assertTrue(StuffProcessExit.readsAsCrash("not responding"))
        assertFalse(StuffProcessExit.readsAsCrash("out of memory"))
        assertFalse(StuffProcessExit.readsAsCrash("updated"))
        assertFalse(StuffProcessExit.readsAsCrash("stopped by you"))
    }
}