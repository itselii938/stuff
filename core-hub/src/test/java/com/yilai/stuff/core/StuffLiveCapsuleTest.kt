package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffLiveCapsuleTest {

    @Test
    fun effectiveProgress_interpolatesMusicPlaybackAndCountdownTimer() {
        val music = StuffLiveCapsule(
            id = "music",
            appId = "music",
            priority = 70,
            title = "Track",
            durationMs = 100_000L,
            positionMs = 20_000L,
            positionUpdatedAtMs = 1_000L,
            isRunning = true,
            updatedAtMs = 1_000L
        )
        assertEquals(0.30f, StuffLiveCapsuleProgress.effectiveProgress(music, nowMs = 11_000L) ?: 0f, 0.001f)

        val pausedMusic = music.copy(isRunning = false)
        assertEquals(0.20f, StuffLiveCapsuleProgress.effectiveProgress(pausedMusic, nowMs = 11_000L) ?: 0f, 0.001f)

        val timer = StuffLiveCapsule(
            id = "clock_timer",
            appId = "clock",
            priority = 85,
            title = "Timer",
            durationMs = 60_000L,
            chronometerBaseMs = 70_000L,
            chronometerCountDown = true,
            isRunning = true,
            updatedAtMs = 10_000L
        )
        assertEquals(0.50f, StuffLiveCapsuleProgress.effectiveProgress(timer, nowMs = 40_000L) ?: 0f, 0.001f)
    }

    @Test
    fun isExpired_handlesNormalStaleAndOrphanedPausedChronometer() {
        val now = 20L * 60L * 60L * 1000L
        val normalStale = StuffLiveCapsule(
            id = "sms",
            appId = "sms",
            priority = 90,
            title = "Msg",
            updatedAtMs = now - (7L * 60L * 60L * 1000L)
        )
        assertTrue(StuffLiveCapsuleStore.isExpired(normalStale, now))

        val runningChrono = StuffLiveCapsule(
            id = "clock_stopwatch",
            appId = "clock",
            priority = 60,
            title = "Stopwatch",
            chronometerBaseMs = 1_000L,
            isRunning = true,
            updatedAtMs = now - (13L * 60L * 60L * 1000L)
        )
        assertFalse(StuffLiveCapsuleStore.isExpired(runningChrono, now))

        val orphanedPausedChrono = runningChrono.copy(isRunning = false)
        assertTrue(StuffLiveCapsuleStore.isExpired(orphanedPausedChrono, now))
    }
}
