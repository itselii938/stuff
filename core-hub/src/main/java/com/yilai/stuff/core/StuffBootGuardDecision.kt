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

    /**
     * How many times the gate may relaunch a dying process inside one window.
     *
     * One more than the number of repair tiers, so the last rung (clear the settings) actually gets
     * a run before the recovery screen goes up. Every extra relaunch costs the user a moment of
     * launch, and a ladder that cannot reach its own last rung is worth less than the moment it saves.
     */
    const val RESTART_BUDGET = 6

    /** Long enough to get through every tier, short enough that an old spree does not count. */
    const val RESTART_WINDOW_MS = 60_000L

    enum class Restart {
        SHELL,
        RECOVERY,

        /**
         * Nothing this process can start. No longer chosen by [restart]: the recovery screen moved
         * to its own process, so restarting is always possible from the shell. Kept because the
         * caller still needs a branch for "this process cannot help", which happens when the
         * platform refuses the activity start.
         */
        GIVE_UP,
    }

    data class RestartPlan(
        val action: Restart,
        val nextTier: Int,
        val restartsUsed: Int,
        val freshWindow: Boolean,
    )

    /**
     * What to do when the process is about to die with no working screen.
     *
     * The aim is that a launch crash is never seen as a crash: the process asks for one tier higher
     * and starts again. The budget is what stops a fault that survives every tier from turning into
     * a relaunch loop, and the window is what stops three unrelated crashes an hour apart from
     * adding up to the recovery screen.
     *
     * Once the recovery screen is the answer there is nothing left to climb to. A shell that dies at
     * that point did not fail to reach the screen, it failed to keep anything else alive, so the
     * screen is put back up: it runs in a process of its own and cannot share this fault. A crash
     * *in* that process never gets here, because only the shell's process is ever restarted.
     *
     * @param windowAgeMs how long ago the current restart spree began, or [RESTART_WINDOW_MS] + 1
     *   when there is no spree.
     */
    fun restart(
        currentTier: Int,
        restartsUsed: Int,
        windowAgeMs: Long,
        recoveryTier: Int = StuffBootGate.TIER_RECOVERY,
    ): RestartPlan {
        val freshWindow = windowAgeMs > RESTART_WINDOW_MS
        val used = if (freshWindow) 0 else restartsUsed
        // Nothing left to climb to: show the screen, whatever the shell was doing when it died.
        if (currentTier >= recoveryTier) {
            return RestartPlan(Restart.RECOVERY, recoveryTier, used, freshWindow)
        }
        val next = (currentTier + 1).coerceAtMost(recoveryTier)
        if (used >= RESTART_BUDGET || next >= recoveryTier) {
            return RestartPlan(Restart.RECOVERY, next, used, freshWindow)
        }
        return RestartPlan(
            action = Restart.SHELL,
            nextTier = next,
            restartsUsed = used + 1,
            freshWindow = freshWindow,
        )
    }
}