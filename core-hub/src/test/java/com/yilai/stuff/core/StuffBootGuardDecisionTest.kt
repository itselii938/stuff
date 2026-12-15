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
class StuffBootRestartTest {

    private fun restart(tier: Int, used: Int, age: Long = 0L) =
        StuffBootGuardDecision.restart(tier, used, age)

    @Test
    fun `a crash with budget left asks for one tier higher and a relaunch`() {
        val plan = restart(tier = 0, used = 0)
        assertEquals(StuffBootGuardDecision.Restart.SHELL, plan.action)
        assertEquals(1, plan.nextTier)
        assertEquals(1, plan.restartsUsed)
    }

    @Test
    fun `the ladder climbs one rung per crash, through every repair tier`() {
        var tier = 0
        for (expected in 1..StuffBootGate.TIER_MAX) {
            val plan = restart(tier = tier, used = tier)
            assertEquals(StuffBootGuardDecision.Restart.SHELL, plan.action)
            assertEquals(expected, plan.nextTier)
            tier = plan.nextTier
        }
    }

    @Test
    fun `the last repair tier gets a run before the curtain`() {
        val plan = restart(tier = StuffBootGate.TIER_MAX - 1, used = 3)
        assertEquals(StuffBootGuardDecision.Restart.SHELL, plan.action)
        assertEquals(StuffBootGate.TIER_MAX, plan.nextTier)
    }

    @Test
    fun `crashed once more after the last repair and the curtain comes up`() {
        val plan = restart(tier = StuffBootGate.TIER_MAX, used = 4)
        assertEquals(StuffBootGuardDecision.Restart.CURTAIN, plan.action)
        assertEquals(StuffBootGate.TIER_CURTAIN, plan.nextTier)
    }

    @Test
    fun `a spent budget goes straight to the curtain`() {
        val plan = restart(tier = 1, used = StuffBootGuardDecision.RESTART_BUDGET)
        assertEquals(StuffBootGuardDecision.Restart.CURTAIN, plan.action)
    }

    @Test
    fun `the curtain never relaunches itself`() {
        // The last screen there is. Relaunching it would be a loop with no repair in it, one
        // flashing process per second until the platform gives up on the app.
        val plan = restart(tier = StuffBootGate.TIER_CURTAIN, used = 0)
        assertEquals(StuffBootGuardDecision.Restart.GIVE_UP, plan.action)
        assertEquals(StuffBootGate.TIER_CURTAIN, plan.nextTier)
    }

    @Test
    fun `a spent budget with the curtain already up still gives up`() {
        val plan = restart(tier = StuffBootGate.TIER_CURTAIN, used = StuffBootGuardDecision.RESTART_BUDGET)
        assertEquals(StuffBootGuardDecision.Restart.GIVE_UP, plan.action)
    }

    @Test
    fun `an old spree starts counting again`() {
        val plan = restart(tier = 0, used = 9, age = StuffBootGuardDecision.RESTART_WINDOW_MS + 1)
        assertTrue(plan.freshWindow)
        assertEquals(1, plan.restartsUsed)
        assertEquals(StuffBootGuardDecision.Restart.SHELL, plan.action)
    }

    @Test
    fun `a spree inside the window keeps its count`() {
        val plan = restart(tier = 1, used = 2, age = 1_000L)
        assertFalse(plan.freshWindow)
        assertEquals(3, plan.restartsUsed)
    }
}

class StuffBootOverridesTest {

    @Test
    fun `a healthy boot is told nothing`() {
        assertEquals(StuffBootOverrides(), StuffBootOverrides.of(0))
    }

    @Test
    fun `tier one only puts the island back`() {
        val o = StuffBootOverrides.of(1)
        assertTrue(o.islandGeometryReset)
        assertFalse(o.islandOff)
        assertFalse(o.pushOff)
    }

    @Test
    fun `tier two turns the heavy surfaces off`() {
        val o = StuffBootOverrides.of(2)
        assertTrue(o.islandOff)
        assertTrue(o.pathTracerOff)
        assertTrue(o.unifiedStatusBarOff)
        assertTrue(o.resumeOff)
        assertTrue(o.glassOff)
        assertFalse(o.pushOff)
    }

    @Test
    fun `tier three drops the things that do not have to run`() {
        val o = StuffBootOverrides.of(3)
        assertTrue(o.preloadOff)
        assertTrue(o.widgetsOff)
        assertTrue(o.pushOff)
        assertTrue(o.connectivityOff)
    }

    @Test
    fun `clearing the settings keeps every system off as well`() {
        for (tier in StuffBootGate.TIER_MAX..StuffBootGate.TIER_CURTAIN) {
            assertEquals(StuffBootOverrides.of(3), StuffBootOverrides.of(tier))
        }
    }
}
