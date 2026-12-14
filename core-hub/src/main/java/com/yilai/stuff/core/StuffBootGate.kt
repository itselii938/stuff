package com.yilai.stuff.core

import android.content.Context
import android.content.Intent

/**
 * The BIOS.
 *
 * This runs before miniOS, decides whether miniOS is allowed to start, and when it is not, says so
 * on a screen that has nothing to do with miniOS. Everything else in the app is miniOS or an app on
 * top of it, and any of that can be broken by a bad preference, a bad layout value or a bad build.
 * This cannot be broken by those, because it does not use them: no Compose, no hub state, no
 * mini-app registry, no theme, no resources beyond its own strings. Its whole vocabulary is a
 * SharedPreferences file, one JSON array of crashes, and three files it may move aside.
 *
 * It is deliberately dull. A boot gate that is clever is a boot gate that can be the fault.
 *
 * Tiers. Each one is a decision miniOS is told to honour before it composes anything:
 *   0  nothing.
 *   1  island geometry back to defaults, cached drawer order and app index dropped.
 *   2  island off, path tracing off, unified status bar off, resume off, glass blur off.
 *   3  hub state quarantined and rebuilt, mini-app preload off, widgets left unbound.
 *   4  the curtain: miniOS does not start, and the recovery screen is all there is.
 *
 * Nothing here deletes anything the user typed. Notes, messages, photos, calendar, passwords,
 * authenticator seeds and screen time are never opened. The hub state file can be moved aside at
 * tier 3 because it is derived: every value in it is either a setting or rebuildable state.
 */
object StuffBootGate {

    private const val PREFS = "stuff_boot_guard"
    private const val KEY_ATTEMPTS = "attempts"
    private const val KEY_TIER = "tier"
    private const val KEY_NOTICE = "notice_pending"
    private const val KEY_CURTAIN = "safe_mode"
    private const val KEY_LAST_START = "last_start_ms"
    private const val KEY_LAST_EXIT = "last_exit_ms"
    private const val KEY_LAST_REASON = "last_exit_reason"
    private const val KEY_PENDING_TIER = "pending_tier"
    private const val KEY_RESTARTS = "restarts"
    private const val KEY_RESTART_WINDOW = "restart_window_ms"

    /** Last repair tier. Above this the curtain comes up. */
    const val TIER_MAX = 3

    /** The curtain. miniOS is not started at all. */
    const val TIER_CURTAIN = 4

    private const val HUB_STATE = "stuff_hub_state.json"
    private const val HUB_STATE_BAD = "stuff_hub_state.bad.json"

    @Volatile
    private var openedThisProcess = false

    @Volatile
    private var handlerInstalled = false

    /** Once the shell has drawn and stayed up, a crash is not a launch crash and is left alone. */
    @Volatile
    private var healthyThisProcess = false

    // --- what the shell asks before it composes -------------------------------------------------

    fun tier(context: Context): Int = prefs(context)?.getInt(KEY_TIER, 0) ?: 0

    /** True when miniOS must not start and the recovery screen takes the screen instead. */
    fun curtain(context: Context): Boolean = prefs(context)?.getBoolean(KEY_CURTAIN, false) ?: false

    /** What miniOS has to switch off this time. Derived from the tier, never stored twice. */
    fun overrides(context: Context): StuffBootOverrides = StuffBootOverrides.of(tier(context))

    fun crashes(context: Context): List<StuffCrash> = StuffCrashLog.all(context)

    fun lastExitReason(context: Context): String =
        prefs(context)?.getString(KEY_LAST_REASON, "")?.takeIf { it.isNotBlank() } ?: "unknown"

    // --- the earliest code Stuff runs ------------------------------------------------------------

    /**
     * Called from [StuffBootGuardProvider], which the framework instantiates before
     * Application.onCreate, before the hub provider, and before any of the app's own classes.
     */
    fun onProcessCreate(context: Context) {
        installHandler(context)
        if (context.applicationInfo.processName != context.packageName) return
        open(context)
    }

    /** Fallback for the provider never running. No-ops once this process has opened the gate. */
    fun bumpIfMainProcess(context: Context) {
        if (context.applicationInfo.processName != context.packageName) return
        open(context)
    }

    private fun open(context: Context) {
        if (openedThisProcess) return
        openedThisProcess = true
        val p = prefs(context) ?: return
        val now = System.currentTimeMillis()
        val previousStart = p.getLong(KEY_LAST_START, 0L)

        // A restart the gate asked for carries its own tier. Honour it, and let this start count as
        // the recovery attempt rather than as a fresh death of the same crash.
        val pending = p.getInt(KEY_PENDING_TIER, 0)
        if (pending > 0) {
            applyTier(context, p, pending.coerceAtMost(TIER_CURTAIN))
            p.edit()
                .putInt(KEY_PENDING_TIER, 0)
                .putInt(KEY_ATTEMPTS, 0)
                .putLong(KEY_LAST_START, now)
                .putLong(KEY_LAST_EXIT, now)
                .commit()
            return
        }

        val exit = StuffProcessExit.lastMainProcessExit(context, previousStart)
        val freshExit = exit.whenMs > 0 && exit.whenMs > p.getLong(KEY_LAST_EXIT, 0L)
        // Our own handler is the other witness, for the deaths the system reports late or not at all.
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
        val next = StuffBootGuardDecision.next(p.getInt(KEY_ATTEMPTS, 0), verdict, freshExit || logged != null)

        if (next.clearTier) {
            runCatching { p.edit().putInt(KEY_TIER, 0).putBoolean(KEY_NOTICE, false).commit() }
        } else if (freshExit && exit.verdict != StuffProcessExit.Verdict.CLEAN && !StuffCrashLog.has(context, exit.whenMs)) {
            // Native crashes and ANRs never reach our handler, so the system's word is the only
            // record that will exist for those.
            StuffCrashLog.record(context, systemRecord(context, exit, p.getInt(KEY_TIER, 0)))
        }

        p.edit()
            .putInt(KEY_ATTEMPTS, next.attempts)
            .putLong(KEY_LAST_START, now)
            .putLong(KEY_LAST_EXIT, maxOf(exit.whenMs, p.getLong(KEY_LAST_EXIT, 0L)))
            .putString(KEY_LAST_REASON, if (!freshExit && logged != null) "crash" else exit.reason)
            .commit()

        if (next.attempts >= next.threshold) {
            runCatching { applyTier(context, p, p.getInt(KEY_TIER, 0) + 1) }
        }
    }

    private fun applyTier(context: Context, p: android.content.SharedPreferences, requested: Int) {
        val tier = requested.coerceAtMost(TIER_CURTAIN)
        if (tier >= 3) quarantineHubState(context)
        p.edit()
            .putInt(KEY_TIER, tier)
            .putInt(KEY_ATTEMPTS, 0)
            .putBoolean(KEY_NOTICE, tier in 1..TIER_MAX)
            .putBoolean(KEY_CURTAIN, tier >= TIER_CURTAIN)
            .commit()
    }

    /**
     * Move the hub state file aside so miniOS rebuilds it. Only ever derived values live there, and
     * a file that will not parse is the one thing in miniOS that can fail before any screen exists.
     * Guarded by the tier, so it happens once per escalation and never on a healthy boot.
     */
    private fun quarantineHubState(context: Context) {
        runCatching {
            val good = java.io.File(context.filesDir, HUB_STATE)
            if (good.exists()) {
                val bad = java.io.File(context.filesDir, HUB_STATE_BAD)
                if (bad.exists()) bad.delete()
                good.renameTo(bad)
            }
        }
    }

    /** The shell drew and stayed up. The ladder goes back to zero. */
    fun markHealthy(context: Context) {
        healthyThisProcess = true
        val p = prefs(context) ?: return
        p.edit()
            .putInt(KEY_ATTEMPTS, 0)
            .putInt(KEY_TIER, 0)
            .putBoolean(KEY_CURTAIN, false)
            .putBoolean(KEY_NOTICE, false)
            .putInt(KEY_RESTARTS, 0)
            .commit()
    }

    /**
     * One of the two ways out on the curtain. Both of them only clear gate state, because that is
     * all the gate is allowed to know about.
     *
     * @param forgetSettings also drop the tier counter and the hub state, for the case where the
     *   user wants the shell to come back exactly as it was before anything went wrong.
     */
    fun release(context: Context, forgetSettings: Boolean) {
        if (forgetSettings) runCatching { java.io.File(context.filesDir, HUB_STATE_BAD).delete() }
        prefs(context)?.edit()
            ?.putBoolean(KEY_CURTAIN, false)
            ?.putInt(KEY_TIER, 0)
            ?.putInt(KEY_ATTEMPTS, 0)
            ?.putBoolean(KEY_NOTICE, false)
            ?.putInt(KEY_PENDING_TIER, 0)
            ?.commit()
    }

    // --- notice ---------------------------------------------------------------------------------

    data class Notice(
        val tier: Int,
        val fromCrash: Boolean,
        val exitReason: String,
        val crash: StuffCrash?,
    )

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

    private fun installHandler(context: Context) {
        if (handlerInstalled) return
        handlerInstalled = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { StuffCrashLog.capture(app, thread, error) }
            val restarted = runCatching { restartOutOfHarmsWay(app) }.getOrDefault(false)
            if (!restarted) previous?.uncaughtException(thread, error)
            // A restart was launched, or there was no previous handler: either way the dying
            // process must not linger next to the one that is taking over.
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    /**
     * The whole point of the gate: the user should not see a launch crash, they should see a launch.
     *
     * The dying process asks for one tier higher and relaunches the entry activity, inside a small
     * budget so a fault that survives every tier cannot become a spin. Android only honours an
     * activity start from a process that was recently foreground, which is why this cannot be a
     * guarantee: when it is refused, the user sees the launcher and opening Stuff again lands them
     * on the next tier anyway.
     */
    private fun restartOutOfHarmsWay(context: Context): Boolean {
        // Only launch crashes get hidden. If the shell was already up, the user was doing something,
        // and relaunching the home screen underneath them would be worse than the crash.
        if (healthyThisProcess) return false
        val p = prefs(context) ?: return false
        val now = System.currentTimeMillis()
        val window = p.getLong(KEY_RESTART_WINDOW, 0L)
        val age = if (window <= 0L) Long.MAX_VALUE else now - window
        val plan = StuffBootGuardDecision.restart(
            currentTier = tier(context),
            restartsUsed = p.getInt(KEY_RESTARTS, 0),
            windowAgeMs = age,
        )
        p.edit()
            .putInt(KEY_PENDING_TIER, plan.nextTier)
            .putInt(KEY_RESTARTS, plan.restartsUsed)
            .putLong(KEY_RESTART_WINDOW, if (plan.freshWindow) now else window)
            .commit()
        return when (plan.action) {
            StuffBootGuardDecision.Restart.SHELL -> launchShell(context)
            StuffBootGuardDecision.Restart.CURTAIN -> launchCurtain(context)
            StuffBootGuardDecision.Restart.GIVE_UP -> false
        }
    }

    private fun launchShell(context: Context): Boolean = runCatching {
        val intent = Intent()
            .setClassName(context.packageName, ENTRY_CLASS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    private fun launchCurtain(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent()
                .setClassName(context.packageName, CURTAIN_CLASS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        true
    }.getOrDefault(false)

    // --- small helpers --------------------------------------------------------------------------

    private fun systemRecord(
        context: Context,
        exit: StuffProcessExit.Last,
        tier: Int,
    ): StuffCrash = StuffCrash(
        whenMs = exit.whenMs,
        exception = "ProcessExit",
        message = exit.reason,
        frames = emptyList(),
        layer = null,
        tier = tier,
        exitReason = exit.reason,
        version = StuffCrashLog.version(context),
    )

    fun lastCrashSummary(context: Context): String? = StuffCrashLog.latest(context)?.summary()

    fun clearCrash(context: Context) {
        StuffCrashLog.clear(context)
    }

    private fun prefs(context: Context): android.content.SharedPreferences? =
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()

    /** The class the system starts when the user taps Stuff. Kept as a string: no class loading. */
    private const val ENTRY_CLASS = "com.yilai.stuff.StuffLauncherActivity"

    /** The curtain, by name, so the gate never links against it. */
    private const val CURTAIN_CLASS = "com.eli.launcher.StuffRecoveryActivity"
}