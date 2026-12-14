package com.yilai.stuff.core

import android.content.Context

/**
 * The shell's last line of defence.
 *
 * Anything that makes the home screen unusable at launch, a bad layout value, a broken render
 * path, a provider that throws while the shell is being built, would otherwise leave the phone
 * with an unopenable launcher and no way back in. This records start attempts before the process
 * has done any real work, records the crash that killed the last attempt, and escalates through
 * three recovery tiers so a single wedged preference cannot keep defeating it.
 *
 * Tier 0: normal.
 * Tier 1: island geometry back to defaults, island stays on.
 * Tier 2: island off entirely, path tracer off, unified status bar off, resume off.
 * Tier 3: a minimal recovery screen replaces the shell until the user picks a way out.
 *
 * Counting only ever moves for a death the app caused. The system asks [StuffProcessExit] why the
 * previous process ended, and an update, a low-memory kill, a force stop or the user swiping us
 * away resets the streak instead of climbing the ladder. Telling a cold boot apart from a cold boot
 * after a crash is the entire job; without it the launcher claims to have recovered every time the
 * phone does something ordinary.
 *
 * It only touches display preferences. Messages, photos, notes, accounts and app data are never
 * read, moved or cleared here.
 */
object StuffSafeBoot {

    private const val PREFS = "stuff_boot_guard"
    private const val KEY_ATTEMPTS = "attempts"
    private const val KEY_TIER = "tier"
    private const val KEY_NOTICE = "notice_pending"
    private const val KEY_SAFE_MODE = "safe_mode"
    private const val KEY_LAST_START = "last_start_ms"
    private const val KEY_LAST_EXIT = "last_exit_ms"
    private const val KEY_LAST_REASON = "last_exit_reason"

    private const val MAX_TIER = 3

    @Volatile
    private var countedThisProcess = false

    @Volatile
    private var captureInstalled = false

    // --- read by the shell surfaces -------------------------------------------------------------

    fun tier(context: Context): Int = prefs(context)?.getInt(KEY_TIER, 0) ?: 0

    /** True when the shell should show the recovery screen instead of the home screen. */
    fun safeMode(context: Context): Boolean = prefs(context)?.getBoolean(KEY_SAFE_MODE, false) ?: false

    /** The crashes on file, newest first, for the recovery screen and the report. */
    fun crashes(context: Context): List<StuffCrash> = StuffCrashLog.all(context)

    /** What the system said about the run before this one. Shown so the screen can be specific. */
    fun lastExitReason(context: Context): String =
        prefs(context)?.getString(KEY_LAST_REASON, "")?.takeIf { it.isNotBlank() } ?: "unknown"

    // --- earliest possible entry points ---------------------------------------------------------

    /**
     * Called from [StuffBootGuardProvider], which the framework instantiates before
     * Application.onCreate. The crash handler is installed here too, so a throw anywhere after
     * this point, including inside Application.onCreate, still gets recorded.
     */
    fun onProcessCreate(context: Context) {
        installCrashCapture(context)
        bumpIfMainProcess(context)
    }

    /** Fallback for the provider never running. No-ops once this process has counted. */
    fun bumpIfMainProcess(context: Context) {
        if (context.applicationInfo.processName != context.packageName) return
        countAttempt(context)
    }

    private fun countAttempt(context: Context) {
        if (countedThisProcess) return
        countedThisProcess = true
        val p = prefs(context) ?: return
        val now = System.currentTimeMillis()
        val previousStart = p.getLong(KEY_LAST_START, 0L)
        val exit = StuffProcessExit.lastMainProcessExit(context, previousStart)
        val freshExit = exit.whenMs > 0 && exit.whenMs > p.getLong(KEY_LAST_EXIT, 0L)
        // Our own handler is the other witness. When the system has nothing to say, a record it
        // wrote during the previous run still proves the shell died of its own fault.
        val logged = if (previousStart > 0) {
            StuffCrashLog.all(context).firstOrNull { it.whenMs >= previousStart }
        } else {
            null
        }
        val verdict = when {
            freshExit -> exit.verdict
            logged != null -> StuffProcessExit.Verdict.CRASH
            else -> StuffProcessExit.Verdict.UNKNOWN
        }
        val evidence = freshExit || logged != null
        val next = StuffBootGuardDecision.next(p.getInt(KEY_ATTEMPTS, 0), verdict, evidence)
        val attempts = next.attempts

        if (next.clearTier) {
            runCatching { p.edit().putInt(KEY_TIER, 0).putBoolean(KEY_NOTICE, false).commit() }
        } else if (freshExit && exit.verdict != StuffProcessExit.Verdict.CLEAN) {
            // Native crashes and ANRs never reach our handler, so the system's word is the only
            // record that will exist for those. Write it before the buffer moves past them.
            if (!StuffCrashLog.has(context, exit.whenMs)) {
                StuffCrashLog.record(
                    context,
                    StuffCrash(
                        whenMs = exit.whenMs,
                        exception = "ProcessExit",
                        message = exit.reason,
                        frames = emptyList(),
                        layer = null,
                        tier = p.getInt(KEY_TIER, 0),
                        exitReason = exit.reason,
                        version = StuffCrashLog.version(context),
                    )
                )
            }
        }

        p.edit()
            .putInt(KEY_ATTEMPTS, attempts)
            .putLong(KEY_LAST_START, now)
            .putLong(KEY_LAST_EXIT, maxOf(exit.whenMs, p.getLong(KEY_LAST_EXIT, 0L)))
            .putString(KEY_LAST_REASON, if (!freshExit && logged != null) "crash" else exit.reason)
            .commit()

        if (attempts < next.threshold) return
        runCatching { escalate(context, p) }
    }

    private fun escalate(context: Context, p: android.content.SharedPreferences) {
        val nextTier = (p.getInt(KEY_TIER, 0) + 1).coerceAtMost(MAX_TIER)
        applyTier(context, nextTier)
        p.edit()
            .putInt(KEY_TIER, nextTier)
            .putInt(KEY_ATTEMPTS, 0)
            .putBoolean(KEY_NOTICE, nextTier < MAX_TIER)
            .putBoolean(KEY_SAFE_MODE, nextTier >= MAX_TIER)
            .commit()
    }

    private fun applyTier(context: Context, tier: Int) {
        runCatching {
            if (tier >= 1) {
                StuffHubPrefs.setDynamicIslandGeometry(
                    context,
                    StuffIslandGeometry.DEFAULT.offsetY,
                    StuffIslandGeometry.DEFAULT.widthScale,
                    StuffIslandGeometry.DEFAULT.heightDp
                )
            }
            if (tier >= 2) {
                StuffHubPrefs.setDynamicIslandIdlePill(context, true)
                StuffHubPrefs.setDynamicIsland(context, false)
                StuffHubPrefs.setPathTracedUi(context, false)
                StuffHubPrefs.setUnifiedStatusBar(context, false)
                StuffHubPrefs.setResumeWhereYouLeftOff(context, false)
            }
        }
    }

    /** The shell is alive and stable. Reset the streak and the ladder. */
    fun markHealthy(context: Context) {
        val p = prefs(context) ?: return
        p.edit().putInt(KEY_ATTEMPTS, 0).putInt(KEY_TIER, 0).commit()
    }

    /** Manual way out of the recovery screen. */
    fun clearSafeMode(context: Context, resetVisuals: Boolean) {
        if (resetVisuals) {
            runCatching {
                StuffHubPrefs.setDynamicIslandGeometry(
                    context,
                    StuffIslandGeometry.DEFAULT.offsetY,
                    StuffIslandGeometry.DEFAULT.widthScale,
                    StuffIslandGeometry.DEFAULT.heightDp
                )
                StuffHubPrefs.setDynamicIslandIdlePill(context, true)
                StuffHubPrefs.setDynamicIsland(context, true)
                StuffHubPrefs.setPathTracedUi(context, false)
                StuffHubPrefs.setUnifiedStatusBar(context, true)
                StuffHubPrefs.setResumeWhereYouLeftOff(context, false)
            }
        }
        prefs(context)?.edit()
            ?.putBoolean(KEY_SAFE_MODE, false)
            ?.putInt(KEY_TIER, 0)
            ?.putInt(KEY_ATTEMPTS, 0)
            ?.putBoolean(KEY_NOTICE, false)
            ?.commit()
    }

    // --- notice ---------------------------------------------------------------------------------

    /**
     * A recovery happened, or it did not. [fromCrash] is what the system said, not what we assumed:
     * an escalation after an unexplained death must not be described as a crash.
     */
    data class Notice(val tier: Int, val fromCrash: Boolean, val exitReason: String, val crash: StuffCrash?)

    /** True once, for the run right after a recovery, so the shell can explain itself. */
    fun consumeNotice(context: Context): Notice? {
        val p = prefs(context) ?: return null
        if (!p.getBoolean(KEY_NOTICE, false)) return null
        p.edit().putBoolean(KEY_NOTICE, false).commit()
        val reason = lastExitReason(context)
        return Notice(
            tier = p.getInt(KEY_TIER, 0),
            fromCrash = StuffProcessExit.readsAsCrash(reason),
            exitReason = reason,
            crash = StuffCrashLog.latest(context),
        )
    }

    // --- crash capture --------------------------------------------------------------------------

    private fun installCrashCapture(context: Context) {
        if (captureInstalled) return
        captureInstalled = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { StuffCrashLog.capture(app, thread, error) }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    /** Short human-readable summary of the newest crash, for anything that only wants one line. */
    fun lastCrashSummary(context: Context): String? = StuffCrashLog.latest(context)?.summary()

    fun clearCrash(context: Context) {
        StuffCrashLog.clear(context)
    }

    private fun prefs(context: Context): android.content.SharedPreferences? =
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()
}