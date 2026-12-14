package com.yilai.stuff.core

/**
 * How much a start attempt counts, given what the system said about the previous one.
 *
 * Split out from the boot guard so it can be checked without a device, because this is the part
 * that decides whether the user gets told the app "recovered from a crash" after the system simply
 * reclaimed it. A wrong answer here is a launcher that cries wolf on every low-memory kill.
 */
internal object StuffBootGuardDecision {

    /** Two dead launches in a row mean the shell is stuck. */
    const val SAFE_THRESHOLD = 2

    /** A death nobody can explain takes one more proof. */
    const val BLIND_THRESHOLD = 3

    data class Next(
        val attempts: Int,
        val threshold: Int,
        /** Wipe the escalation ladder: the previous run ended for a reason that was not ours. */
        val clearTier: Boolean,
    )

    /**
     * @param attempts the streak so far.
     * @param verdict what the system said about the run before this one.
     * @param fresh whether that verdict describes the run before this one at all. A record older
     *   than our previous start belongs to an earlier life and says nothing about this start.
     */
    fun next(attempts: Int, verdict: StuffProcessExit.Verdict, fresh: Boolean): Next = when {
        // No evidence, no counting. A launcher that climbs the recovery ladder because it cannot
        // see what happened is the same bug as one that calls every low-memory kill a crash.
        !fresh -> Next(attempts, SAFE_THRESHOLD, clearTier = false)
        verdict == StuffProcessExit.Verdict.CLEAN -> Next(0, SAFE_THRESHOLD, clearTier = true)
        verdict == StuffProcessExit.Verdict.CRASH -> Next(attempts + 1, SAFE_THRESHOLD, clearTier = false)
        else -> Next(attempts + 1, BLIND_THRESHOLD, clearTier = false)
    }
}