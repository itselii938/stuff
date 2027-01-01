package com.eli.learn.domain

import java.time.Instant
import java.time.ZoneId
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.pow
import kotlin.math.roundToLong

/**
 * Pure Kotlin FSRS-style adaptive spaced repetition scheduler.
 * Learning steps: 1m -> 10m; Relearning step: 10m.
 */
object FsrsScheduler {
    private const val MIN_MS = 60_000L
    private const val DAY_MS = 86_400_000L
    private val LEARNING_STEPS_MS = longArrayOf(1L * MIN_MS, 10L * MIN_MS)
    private const val RELEARN_STEP_MS = 10L * MIN_MS

    fun epochDay(nowMs: Long): Long =
        Instant.ofEpochMilli(nowMs).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    fun schedule(
        progress: CardProgress,
        quality: ReviewQuality,
        nowMs: Long,
        targetRetention: Double = 0.90
    ): CardProgress {
        val retention = targetRetention.coerceIn(0.80, 0.97)
        return when (progress.state) {
            CardState.NEW, CardState.LEARNING -> scheduleLearning(progress, quality, nowMs, retention)
            CardState.REVIEW -> scheduleReview(progress, quality, nowMs, retention)
            CardState.RELEARNING -> scheduleRelearning(progress, quality, nowMs, retention)
        }
    }

    private fun scheduleLearning(
        p: CardProgress,
        q: ReviewQuality,
        nowMs: Long,
        retention: Double
    ): CardProgress {
        return when (q) {
            ReviewQuality.AGAIN -> p.copy(
                state = CardState.LEARNING,
                stepIndex = 0,
                reps = p.reps + 1,
                dueAtMs = nowMs + LEARNING_STEPS_MS[0],
                lastReviewedAtMs = nowMs
            )
            ReviewQuality.HARD -> {
                val step = p.stepIndex.coerceIn(0, LEARNING_STEPS_MS.lastIndex)
                val wait = if (step == 0) (LEARNING_STEPS_MS[0] + LEARNING_STEPS_MS[1]) / 2 else LEARNING_STEPS_MS[step]
                p.copy(
                    state = CardState.LEARNING,
                    stepIndex = step,
                    reps = p.reps + 1,
                    dueAtMs = nowMs + wait,
                    lastReviewedAtMs = nowMs
                )
            }
            ReviewQuality.GOOD -> {
                val nextStep = p.stepIndex + 1
                if (nextStep < LEARNING_STEPS_MS.size) {
                    p.copy(
                        state = CardState.LEARNING,
                        stepIndex = nextStep,
                        reps = p.reps + 1,
                        dueAtMs = nowMs + LEARNING_STEPS_MS[nextStep],
                        lastReviewedAtMs = nowMs
                    )
                } else {
                    val s = initialStability(ReviewQuality.GOOD)
                    val d = initialDifficulty(ReviewQuality.GOOD)
                    val days = nextIntervalDays(s, retention)
                    p.copy(
                        state = CardState.REVIEW,
                        stabilityDays = s,
                        difficulty = d,
                        stepIndex = 0,
                        reps = p.reps + 1,
                        dueAtMs = nowMs + days * DAY_MS,
                        lastReviewedAtMs = nowMs
                    )
                }
            }
            ReviewQuality.EASY -> {
                val s = initialStability(ReviewQuality.EASY)
                val d = initialDifficulty(ReviewQuality.EASY)
                val days = nextIntervalDays(s, retention).coerceAtLeast(4L)
                p.copy(
                    state = CardState.REVIEW,
                    stabilityDays = s,
                    difficulty = d,
                    stepIndex = 0,
                    reps = p.reps + 1,
                    dueAtMs = nowMs + days * DAY_MS,
                    lastReviewedAtMs = nowMs
                )
            }
        }
    }

    private fun scheduleRelearning(
        p: CardProgress,
        q: ReviewQuality,
        nowMs: Long,
        retention: Double
    ): CardProgress {
        return when (q) {
            ReviewQuality.AGAIN -> p.copy(
                state = CardState.RELEARNING,
                stepIndex = 0,
                reps = p.reps + 1,
                dueAtMs = nowMs + LEARNING_STEPS_MS[0],
                lastReviewedAtMs = nowMs
            )
            ReviewQuality.HARD -> p.copy(
                state = CardState.RELEARNING,
                reps = p.reps + 1,
                dueAtMs = nowMs + RELEARN_STEP_MS,
                lastReviewedAtMs = nowMs
            )
            ReviewQuality.GOOD, ReviewQuality.EASY -> {
                val s = p.stabilityDays.coerceAtLeast(1.0) * if (q == ReviewQuality.EASY) 1.3 else 1.0
                val days = nextIntervalDays(s, retention)
                p.copy(
                    state = CardState.REVIEW,
                    stabilityDays = s,
                    stepIndex = 0,
                    reps = p.reps + 1,
                    dueAtMs = nowMs + days * DAY_MS,
                    lastReviewedAtMs = nowMs
                )
            }
        }
    }

    private fun scheduleReview(
        p: CardProgress,
        q: ReviewQuality,
        nowMs: Long,
        retention: Double
    ): CardProgress {
        val elapsedDays = if (p.lastReviewedAtMs > 0L) {
            ((nowMs - p.lastReviewedAtMs).coerceAtLeast(0L) / DAY_MS.toDouble()).coerceAtLeast(0.1)
        } else {
            p.stabilityDays.coerceAtLeast(1.0)
        }
        val curS = p.stabilityDays.coerceAtLeast(0.5)
        val r = retrievability(elapsedDays, curS)
        val nextD = updateDifficulty(p.difficulty, q)

        if (q == ReviewQuality.AGAIN) {
            val postLapseS = (0.28 * curS.pow(0.6) * exp(0.12 * (1.0 - r))).coerceIn(0.4, curS * 0.7)
            return p.copy(
                state = CardState.RELEARNING,
                stabilityDays = postLapseS,
                difficulty = nextD,
                reps = p.reps + 1,
                lapses = p.lapses + 1,
                stepIndex = 0,
                dueAtMs = nowMs + RELEARN_STEP_MS,
                lastReviewedAtMs = nowMs
            )
        }

        val mult = when (q) {
            ReviewQuality.HARD -> 0.78
            ReviewQuality.GOOD -> 1.0
            ReviewQuality.EASY -> 1.32
            ReviewQuality.AGAIN -> 0.5
        }
        val dFactor = (11.0 - nextD).coerceAtLeast(1.0)
        val gain = 1.0 + exp(0.35) * dFactor * curS.pow(-0.2) * (exp(1.2 * (1.0 - r)) - 1.0) * mult
        val nextS = (curS * max(1.05, gain)).coerceAtMost(3650.0)
        val baseDays = nextIntervalDays(nextS, retention)
        val finalDays = when (q) {
            ReviewQuality.HARD -> baseDays.coerceAtLeast(1L)
            ReviewQuality.GOOD -> baseDays.coerceAtLeast(2L)
            ReviewQuality.EASY -> (baseDays + 1L).coerceAtLeast(4L)
            ReviewQuality.AGAIN -> 1L
        }
        return p.copy(
            state = CardState.REVIEW,
            stabilityDays = nextS,
            difficulty = nextD,
            reps = p.reps + 1,
            stepIndex = 0,
            dueAtMs = nowMs + finalDays * DAY_MS,
            lastReviewedAtMs = nowMs
        )
    }

    fun retrievability(elapsedDays: Double, stabilityDays: Double): Double {
        if (stabilityDays <= 0.0) return 0.9
        return (1.0 + elapsedDays / (9.0 * stabilityDays)).pow(-1.0).coerceIn(0.05, 1.0)
    }

    fun nextIntervalDays(stabilityDays: Double, targetRetention: Double): Long {
        val raw = 9.0 * stabilityDays * ((1.0 / targetRetention) - 1.0)
        return raw.roundToLong().coerceIn(1L, 3650L)
    }

    private fun initialStability(q: ReviewQuality): Double = when (q) {
        ReviewQuality.AGAIN -> 0.4
        ReviewQuality.HARD -> 1.2
        ReviewQuality.GOOD -> 3.1
        ReviewQuality.EASY -> 6.0
    }

    private fun initialDifficulty(q: ReviewQuality): Double = when (q) {
        ReviewQuality.AGAIN -> 7.2
        ReviewQuality.HARD -> 6.1
        ReviewQuality.GOOD -> 5.0
        ReviewQuality.EASY -> 3.4
    }

    private fun updateDifficulty(d: Double, q: ReviewQuality): Double {
        val delta = when (q) {
            ReviewQuality.AGAIN -> 1.15
            ReviewQuality.HARD -> 0.45
            ReviewQuality.GOOD -> -0.10
            ReviewQuality.EASY -> -0.75
        }
        // Mean reversion toward 5.0
        val reverted = 0.92 * (d + delta) + 0.08 * 5.0
        return reverted.coerceIn(1.0, 10.0)
    }

    fun previewIntervals(
        progress: CardProgress,
        nowMs: Long,
        targetRetention: Double = 0.90
    ): Map<ReviewQuality, String> {
        return ReviewQuality.entries.associateWith { q ->
            val next = schedule(progress, q, nowMs, targetRetention)
            formatDelay(next.dueAtMs - nowMs)
        }
    }

    fun formatDelay(deltaMs: Long): String {
        val mins = (deltaMs / MIN_MS).coerceAtLeast(1L)
        if (mins < 60L) return "${mins}m"
        val hours = mins / 60L
        if (hours < 24L) return "${hours}h"
        val days = (deltaMs.toDouble() / DAY_MS.toDouble()).roundToLong().coerceAtLeast(1L)
        if (days < 14L) return "${days}d"
        if (days < 60L) return "${(days / 7.0).roundToLong()}w"
        if (days < 365L) return "${(days / 30.0).roundToLong()}mo"
        return "${"%.1f".format(days / 365.0)}y"
    }

    fun shouldShowPinyinOnFront(
        lang: String,
        progress: CardProgress,
        mode: PinyinDisplayMode
    ): Boolean {
        if (lang == "ko") return false
        return when (mode) {
            PinyinDisplayMode.ALL_WORDS -> true
            PinyinDisplayMode.NEW_AND_LEARNING -> progress.state != CardState.REVIEW
            PinyinDisplayMode.REVEAL_ONLY -> false
        }
    }

    fun isLevelUnlocked(
        level: Int,
        knownInPreviousLevel: Int,
        totalInPreviousLevel: Int,
        deckId: String,
        overrides: Set<String>
    ): Boolean {
        if (level <= 1 || deckId in overrides) return true
        if (totalInPreviousLevel <= 0) return true
        return knownInPreviousLevel * 10 >= totalInPreviousLevel * 8
    }
}
