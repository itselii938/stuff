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

    @Test
    fun visibleAccentArgb_liftsDarkColoursWhilePreservingBrightOnes() {
        val paperInk = StuffLiveCapsuleProgress.visibleAccentArgb(0xFF17181AL)
        val r = ((paperInk shr 16) and 0xFFL).toInt()
        val g = ((paperInk shr 8) and 0xFFL).toInt()
        val b = (paperInk and 0xFFL).toInt()
        val lum = (0.2126f * r + 0.7152f * g + 0.0722f * b) / 255f
        assertEquals(0xFFL, (paperInk ushr 24) and 0xFFL)
        assertTrue("Expected lifted luminance >= 0.40, got $lum", lum >= 0.40f)

        val cobalt = StuffLiveCapsuleProgress.visibleAccentArgb(0xFF1A3FAEL)
        val cbR = ((cobalt shr 16) and 0xFFL).toInt()
        val cbG = ((cobalt shr 8) and 0xFFL).toInt()
        val cbB = (cobalt and 0xFFL).toInt()
        assertTrue("Expected cobalt blue channel to remain dominant", cbB > cbG && cbB > cbR)

        val brightRed = 0xFFE53935L
        assertEquals(brightRed, StuffLiveCapsuleProgress.visibleAccentArgb(brightRed))
        val brightAmber = 0xFFFFB300L
        assertEquals(brightAmber, StuffLiveCapsuleProgress.visibleAccentArgb(brightAmber))
    }

    @Test
    fun effectiveProgress_resetsOnTrackChangeAndJumpsOnSeek() {
        val trackA = StuffLiveCapsule(
            id = "music",
            appId = "music",
            priority = 70,
            title = "A",
            durationMs = 100_000L,
            positionMs = 50_000L,
            positionUpdatedAtMs = 1_000L,
            isRunning = true,
            updatedAtMs = 1_000L
        )
        assertEquals(0.50f, StuffLiveCapsuleProgress.effectiveProgress(trackA, 1_000L) ?: 0f, 0.001f)
        val seeked = trackA.copy(positionMs = 80_000L, positionUpdatedAtMs = 2_000L)
        assertEquals(0.82f, StuffLiveCapsuleProgress.effectiveProgress(seeked, 4_000L) ?: 0f, 0.001f)
        val trackB = trackA.copy(title = "B", durationMs = 200_000L, positionMs = 0L, positionUpdatedAtMs = 5_000L)
        assertEquals(0.0f, StuffLiveCapsuleProgress.effectiveProgress(trackB, 5_000L) ?: -1f, 0.001f)
    }

    @Test
    fun effectiveProgress_sanitizesNonFiniteValues() {
        val nanCap = StuffLiveCapsule(
            id = "nan",
            appId = "music",
            priority = 10,
            title = "NaN",
            progress = Float.NaN
        )
        assertEquals(null, StuffLiveCapsuleProgress.effectiveProgress(nanCap, 1_000L))
        val infCap = nanCap.copy(progress = Float.POSITIVE_INFINITY)
        assertEquals(null, StuffLiveCapsuleProgress.effectiveProgress(infCap, 1_000L))
    }

    @Test
    fun isExpired_expiresStaleRunningCountdownAndIdleChronometer() {
        val now = 48L * 60L * 60L * 1000L
        val staleCountdown = StuffLiveCapsule(
            id = "timer_stale",
            appId = "clock",
            priority = 80,
            title = "Timer",
            chronometerBaseMs = now - (11L * 60L * 1000L),
            chronometerCountDown = true,
            isRunning = true,
            updatedAtMs = now - (12L * 60L * 1000L)
        )
        assertTrue(StuffLiveCapsuleStore.isExpired(staleCountdown, now))

        val recentCountdown = staleCountdown.copy(chronometerBaseMs = now - (2L * 60L * 1000L))
        assertFalse(StuffLiveCapsuleStore.isExpired(recentCountdown, now))

        val idleStopwatch = StuffLiveCapsule(
            id = "sw_idle",
            appId = "clock",
            priority = 60,
            title = "Stopwatch",
            chronometerBaseMs = 1_000L,
            chronometerCountDown = false,
            isRunning = true,
            updatedAtMs = now - (25L * 60L * 60L * 1000L)
        )
        assertTrue(StuffLiveCapsuleStore.isExpired(idleStopwatch, now))
    }
}
