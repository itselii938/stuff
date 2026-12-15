package com.yilai.stuff.core

import android.content.Context
import android.content.Intent
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The BIOS.
 *
 * This runs before miniOS, decides whether miniOS is allowed to start, and when it is not, says so
 * on a screen that has nothing to do with miniOS. Everything else in the app is miniOS or an app on
 * top of it, and any of that can be broken by a bad preference, a bad layout value or a bad build.
 * This cannot be broken by those, because it does not use them: no Compose, no hub state, no
 * mini-app registry, no theme, no resources beyond its own strings. Its whole vocabulary is a
 * SharedPreferences file, one JSON array of crashes, and the files it may move aside.
 *
 * It is deliberately dull. A boot gate that is clever is a boot gate that can be the fault.
 *
 * One neighbour, and only because the handler needs it: [StuffAppHealth] is a single preferences
 * file of counters, no Compose and no hub state, so a mini-app's death can be counted without the
 * gate touching anything a mini-app owns.
 *
 * Tiers, each one a decision miniOS is told to honour before it composes anything:
 *   0  nothing.
 *   1  island geometry back to defaults.
 *   2  island off, path tracing off, unified status bar off, resume off, glass blur off.
 *   3  hub state quarantined and rebuilt, mini-app preload off, widgets left unbound, push and
 *      connectivity skipped for this run.
 *   4  every settings store cleared. Settings only: what the user wrote is untouched.
 *   5  the recovery screen: miniOS does not start, and the recovery screen is all there is.
 *
 * Nothing here deletes anything the user typed. Notes, messages, photos, calendar, passwords,
 * authenticator seeds and screen time are never opened.
 */
object StuffBootGate {

    private const val PREFS = "stuff_boot_guard"
    private const val KEY_ATTEMPTS = "attempts"
    private const val KEY_TIER = "tier"
    private const val KEY_NOTICE = "notice_pending"
    private const val KEY_RECOVERY_ONLY = "safe_mode"
    private const val KEY_LAST_START = "last_start_ms"
    private const val KEY_LAST_EXIT = "last_exit_ms"
    private const val KEY_LAST_REASON = "last_exit_reason"
    private const val KEY_PENDING_TIER = "pending_tier"
    private const val KEY_PENDING_WHY = "pending_why"
    private const val KEY_RESTARTS = "restarts"
    private const val KEY_RESTART_WINDOW = "restart_window_ms"
    private const val KEY_STEPS = "steps"
    private const val KEY_WIPE = "wipe_pending"

    /** Last repair tier: every settings store is cleared by this one. */
    const val TIER_MAX = 4

    /** The recovery screen. miniOS is not started at all. */
    const val TIER_RECOVERY = 5

    private const val HUB_STATE = "stuff_hub_state.json"
    private const val HUB_STATE_BAD = "stuff_hub_state.bad.json"

    /**
     * Preferences files the gate must never clear.
     *
     * The gate lives in one of them. The other holds what the user had before the recovery started
     * changing things: this rung does not mean the user asked for defaults, it means the ladder ran
     * out, and the six visual settings are still theirs to get back.
     */
    private val KEEP_PREFS = setOf(PREFS, "stuff_boot_recovery")

    /** The data directories a wipe clears. Named one by one so nothing outside the sandbox is at risk. */
    private val DATA_DIRS = listOf("files", "databases", "shared_prefs", "cache", "code_cache", "no_backup")

    /**
     * How close a mini-app's death record has to sit to the system's exit record to be the same
     * death. The handler writes before the process goes, so the two are always within a second.
     */
    private const val APP_DEATH_SLACK_MS = 5_000L

    @Volatile
    private var openedThisProcess = false

    @Volatile
    private var handlerInstalled = false

    /** When this process reached the gate, used only when the platform will not say if it is visible. */
    @Volatile
    private var openedAtElapsed = 0L

    /**
     * How young a start has to be for "no screen and nobody said" to count as a launch.
     *
     * A start that dies within this many milliseconds either was a launch or was a background job at
     * start-up, and between those two the recovery screen is the safer guess. Later than this, with
     * nothing on screen and the platform refusing to answer, it is a background death.
     */
    private const val EARLY_START_MS = 15_000L

    /** Once the shell has drawn and stayed up, a crash is not a launch crash and is left alone. */
    @Volatile
    private var healthyThisProcess = false

    /**
     * True from the moment the shell's activity is created until it has drawn and stayed up.
     *
     * Without it every death in the main process looked like a failed launch: a broadcast receiver,
     * an alarm, a push worker and a miniapp all die in this process too, and none of them means the
     * home screen cannot start. Relaunching the shell for those takes the screen away from whatever
     * the user was doing, and climbs a ladder that cannot repair the thing that actually broke.
     */
    @Volatile
    private var launchingThisProcess = false

    /** The shell is being started. Called before it composes anything, so a crash here counts. */
    fun noteLaunch() {
        launchingThisProcess = true
    }

    // --- what the shell asks before it composes -------------------------------------------------

    fun tier(context: Context): Int = prefs(context)?.getInt(KEY_TIER, 0) ?: 0

    /** True when miniOS must not start and the recovery screen takes the screen instead. */
    fun recoveryOnly(context: Context): Boolean = prefs(context)?.getBoolean(KEY_RECOVERY_ONLY, false) ?: false

    /** What miniOS has to switch off this time. Derived from the tier, never stored twice. */
    fun overrides(context: Context): StuffBootOverrides = StuffBootOverrides.of(tier(context))

    /**
     * Crashes that say something about miniOS, which is what the recovery screen is about.
     *
     * The buffer is shared by every process, so a notes crash in its own process would otherwise be
     * shown as the reason the home screen is being held back, and the real shell failure would be
     * pushed out of the buffer before anyone read it.
     */
    fun crashes(context: Context): List<StuffCrash> =
        StuffCrashLog.all(context).filter { it.fromShellProcess }

    fun lastExitReason(context: Context): String =
        prefs(context)?.getString(KEY_LAST_REASON, "")?.takeIf { it.isNotBlank() } ?: "unknown"

    // --- the ladder, as the user gets to see it -------------------------------------------------

    /** One rung: what was switched off, when, and what made the gate climb. */
    data class Step(val tier: Int, val at: Long, val why: String)

    /** Every rung this install has climbed, oldest first, so the screen can show the ladder. */
    fun steps(context: Context): List<Step> {
        val raw = prefs(context)?.getString(KEY_STEPS, "") ?: return emptyList()
        if (raw.isBlank()) return emptyList()
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { i ->
                arr.optJSONObject(i)?.let {
                    Step(it.optInt("tier"), it.optLong("at"), it.optString("why"))
                }
            }
        }.getOrDefault(emptyList())
    }

    /** Short name for a tier, used by the recovery screen and by developer options. */
    fun tierLabel(tier: Int): String = when (tier) {
        0 -> "nothing switched off"
        1 -> "island back to its default size"
        2 -> "island and the heavy effects off"
        3 -> "settings rebuilt, extras skipped"
        4 -> "all settings cleared"
        else -> "recovery screen only"
    }

    // --- the earliest code Stuff runs ------------------------------------------------------------

    /**
     * The first line of [StuffBootGuardProvider], before the crash injector's first stage.
     *
     * The handler used to be installed by [onProcessCreate], which runs after the injection point.
     * A deliberate or real crash at process start was therefore handled by the platform instead of
     * by us: nothing recorded, nothing relaunched, and the app simply closed. Installing the handler
     * first is what makes the earliest layer recoverable at all.
     */
    fun onProviderCreate(context: Context) {
        installHandler(context)
    }

    /**
     * Called from [StuffBootGuardProvider], which the framework instantiates before
     * Application.onCreate, before the hub provider, and before any of the app's own classes.
     */
    fun onProcessCreate(context: Context) {
        installHandler(context)
        if (!isMainProcess(context)) return
        open(context)
    }

    /** Fallback for the provider never running. No-ops once this process has opened the gate. */
    fun bumpIfMainProcess(context: Context) {
        if (!isMainProcess(context)) return
        open(context)
    }

    /**
     * applicationInfo.processName is the app's main process name in every process; only
     * Application.getProcessName() says which one this is. Comparing the wrong one made every
     * process (worker, isolated mini-apps, the recovery screen) open the gate and rewrite its state.
     */
    private fun isMainProcess(context: Context): Boolean =
        android.app.Application.getProcessName() == context.packageName

    /**
     * Recovery runs in its own process, so the main process can still be cached with its own copy of
     * the gate preferences. Every write made from the recovery screen (retry, clear settings, wipe)
     * would be invisible to that copy until it dies; killing it here means the next launcher start is
     * a fresh process that reads what the user just asked for.
     */
    fun evictMainProcess(context: Context) {
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
            val mine = android.os.Process.myPid()
            am.runningAppProcesses.orEmpty().forEach { proc ->
                if (proc.pid != mine && proc.processName == context.packageName) {
                    android.os.Process.killProcess(proc.pid)
                }
            }
        }
    }

    private fun open(context: Context) {
        if (openedThisProcess) return
        openedThisProcess = true
        if (openedAtElapsed == 0L) openedAtElapsed = android.os.SystemClock.elapsedRealtime()
        val p = prefs(context) ?: return
        val now = System.currentTimeMillis()
        val previousStart = p.getLong(KEY_LAST_START, 0L)

        // A wipe the user asked for from the recovery environment. Deleting the app's own files from
        // the process that has them open is a coin toss, so the request is written down, the process
        // is killed, and the deletion happens here in the next one, before miniOS exists.
        if (p.getBoolean(KEY_WIPE, false)) {
            wipeData(context, p)
            openedThisProcess = true
            p.edit()
                .putLong(KEY_LAST_START, now)
                .putLong(KEY_LAST_EXIT, now)
                .commit()
            return
        }

        // A restart the gate asked for carries its own tier. Honour it, and let this start count as
        // the recovery attempt rather than as a fresh death of the same crash.
        val pending = p.getInt(KEY_PENDING_TIER, 0)
        if (pending > 0) {
            val why = p.getString(KEY_PENDING_WHY, "").orEmpty().ifBlank { "restart" }
            applyTier(context, p, pending.coerceAtMost(TIER_RECOVERY), why = why)
            p.edit()
                .putInt(KEY_PENDING_TIER, 0)
                .putString(KEY_PENDING_WHY, "")
                .putInt(KEY_ATTEMPTS, 0)
                // The user just tapped retry. They already know what happened; the crash toast is for
                // the restarts the gate did on its own.
                .putBoolean(KEY_NOTICE, why != "user")
                .putLong(KEY_LAST_START, now)
                .putLong(KEY_LAST_EXIT, now)
                .commit()
            return
        }

        val exit = StuffProcessExit.lastMainProcessExit(context, previousStart)
        val freshExit = exit.whenMs > 0 && exit.whenMs > p.getLong(KEY_LAST_EXIT, 0L)
        // Our own handler is the other witness, for the deaths the system reports late or not at all.
        // Only the shell's own process counts: a mini-app dying in its own process says nothing
        // about whether the home screen can start.
        val logged = if (previousStart > 0) {
            crashes(context).firstOrNull { it.whenMs >= previousStart }
        } else {
            null
        }
        // A death already attributed to a mini-app belongs to that app. The system still reports it
        // as a crash of our process, because an app that is not isolated dies in the shell's own
        // process, so without this one broken mini-app climbs the whole ladder on its own.
        val appDeath = if (previousStart > 0) {
            StuffCrashLog.all(context)
                .firstOrNull { it.whenMs >= previousStart && it.app.isNotBlank() }
        } else {
            null
        }
        val explainedByApp = appDeath != null &&
            (!freshExit || kotlin.math.abs(exit.whenMs - appDeath.whenMs) <= APP_DEATH_SLACK_MS)
        val verdict = when {
            explainedByApp -> StuffProcessExit.Verdict.CLEAN
            freshExit -> exit.verdict
            logged != null -> StuffProcessExit.Verdict.CRASH
            else -> StuffProcessExit.Verdict.UNKNOWN
        }
        val next = StuffBootGuardDecision.next(
            p.getInt(KEY_ATTEMPTS, 0), verdict, (freshExit || logged != null) && !explainedByApp
        )

        if (next.clearTier) {
            runCatching {
                if (p.getBoolean(KEY_RECOVERY_ONLY, false)) {
                    // The recovery screen is a stop the gate chose on purpose. A clean death next to it
                    // (a swipe away, low memory, an update) does not make the evidence for it go
                    // away, and clearing the tier under it would leave a screen that says nothing
                    // was tried while it is still holding the home screen back.
                    p.edit().putInt(KEY_ATTEMPTS, 0).commit()
                } else {
                    p.edit()
                        .putInt(KEY_TIER, 0)
                        .putBoolean(KEY_NOTICE, false)
                        .putString(KEY_STEPS, "")
                        .commit()
                }
            }
        } else if (freshExit && exit.verdict != StuffProcessExit.Verdict.CLEAN &&
            !explainedByApp && !StuffCrashLog.has(context, exit.whenMs)
        ) {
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
            runCatching { applyTier(context, p, p.getInt(KEY_TIER, 0) + 1, why = "crash") }
        }
    }

    private fun applyTier(
        context: Context,
        p: android.content.SharedPreferences,
        requested: Int,
        why: String,
    ) {
        val tier = requested.coerceIn(0, TIER_RECOVERY)
        if (tier >= 3) quarantineHubState(context)
        if (tier >= TIER_MAX) resetSettingsStores(context)
        val steps = (steps(context) + Step(tier, System.currentTimeMillis(), why)).takeLast(8)
        p.edit()
            .putInt(KEY_TIER, tier)
            .putInt(KEY_ATTEMPTS, 0)
            .putBoolean(KEY_NOTICE, tier in 1 until TIER_RECOVERY)
            .putBoolean(KEY_RECOVERY_ONLY, tier >= TIER_RECOVERY)
            .putString(KEY_STEPS, encodeSteps(steps))
            .commit()
    }

    private fun encodeSteps(steps: List<Step>): String {
        val arr = JSONArray()
        steps.forEach {
            arr.put(JSONObject().put("tier", it.tier).put("at", it.at).put("why", it.why))
        }
        return arr.toString()
    }

    /**
     * Move the hub state file aside so miniOS rebuilds it. Only ever settings and rebuildable state
     * live there, and a file that will not parse is the one thing in miniOS that can fail before a
     * screen exists.
     */
    private fun quarantineHubState(context: Context) {
        runCatching {
            val good = File(context.filesDir, HUB_STATE)
            if (good.exists()) {
                val bad = File(context.filesDir, HUB_STATE_BAD)
                if (bad.exists()) bad.delete()
                good.renameTo(bad)
            }
        }
    }

    /**
     * The last rung before the recovery screen: every preference file cleared except the gate's own.
     *
     * Preferences are settings, so nothing here can lose what the user wrote. The worst it costs is
     * signing in again and putting the island back where it was.
     */
    private fun resetSettingsStores(context: Context) {
        // Anything the build kept outside the settings stores goes with them, including a dev
        // build's armed crash injector. Without this, a reset leaves the cause in place and every
        // retry fails for the same reason.
        runCatching { StuffChannels.current.onSettingsCleared(context) }
        runCatching {
            val dir = File(context.applicationInfo.dataDir, "shared_prefs")
            dir.listFiles()?.forEach { file ->
                val name = file.name.removeSuffix(".xml")
                if (name !in KEEP_PREFS) file.delete()
            }
        }
        quarantineHubState(context)
    }

    /**
     * Everything, including what the user wrote. Only reachable from the recovery environment, and
     * only behind a confirmation there: this is the same thing as Settings > Clear storage.
     */
    fun requestWipe(context: Context) {
        prefs(context)?.edit()?.putBoolean(KEY_WIPE, true)?.commit()
    }

    /** Delete the app's own data directories. The gate prefs go with them, so the next start is clean. */
    private fun wipeData(context: Context, p: android.content.SharedPreferences) {
        runCatching {
            val data = File(context.applicationInfo.dataDir)
            DATA_DIRS.forEach { name ->
                File(data, name).listFiles()?.forEach { entry ->
                    runCatching { entry.deleteRecursively() }
                }
            }
        }
        runCatching {
            // The fallback for a refused clearApplicationUserData(): take the external app dir too.
            context.getExternalFilesDir(null)?.parentFile?.listFiles()?.forEach {
                runCatching { it.deleteRecursively() }
            }
        }
        runCatching { p.edit().clear().commit() }
    }

    /** Clear every setting, without launching anything. The recovery environment owns the relaunch. */
    fun clearSettings(context: Context) {
        resetSettingsStores(context)
        // Asked for defaults, so the offer to put the old ones back goes with them.
        StuffBootRecovery.forget(context)
        prefs(context)?.edit()
            ?.putInt(KEY_TIER, 0)
            ?.putInt(KEY_ATTEMPTS, 0)
            ?.putInt(KEY_PENDING_TIER, 0)
            ?.putBoolean(KEY_RECOVERY_ONLY, false)
            ?.putString(KEY_STEPS, "")
            ?.commit()
    }

    /** The shell drew and stayed up. The ladder goes back to zero. */
    fun markHealthy(context: Context) {
        healthyThisProcess = true
        launchingThisProcess = false
        val p = prefs(context) ?: return
        p.edit()
            .putInt(KEY_ATTEMPTS, 0)
            .putInt(KEY_TIER, 0)
            .putBoolean(KEY_RECOVERY_ONLY, false)
            .putBoolean(KEY_NOTICE, false)
            .putInt(KEY_RESTARTS, 0)
            .putString(KEY_STEPS, "")
            .commit()
    }

    // --- ways out of the recovery screen ----------------------------------------------------------------

    /**
     * Try again with every optional surface off. This is the honest version of "start normally": it
     * changes the conditions, so a shell that crashed for a reason tier 3 covers gets a genuinely
     * different attempt instead of the same one that just failed.
     */
    fun retryWithEverythingOff(context: Context) {
        val p = prefs(context) ?: return
        // Armed as a pending tier rather than applied here: the next fresh process opens the gate
        // before MainActivity reads recoveryOnly, applies tier 3 there, and only then starts miniOS.
        // Applying it directly loses to the clean exit the evicted main process leaves behind, which
        // clears the tier again on the way in.
        p.edit()
            .putInt(KEY_PENDING_TIER, 3)
            .putString(KEY_PENDING_WHY, "user")
            .putBoolean(KEY_RECOVERY_ONLY, false)
            .putBoolean(KEY_NOTICE, false)
            .putInt(KEY_RESTARTS, 0)
            .putInt(KEY_ATTEMPTS, 0)
            .commit()
    }

    /** Clear every setting and start from a clean one. Content is untouched. */
    fun resetSettingsAndRetry(context: Context) {
        val p = prefs(context) ?: return
        resetSettingsStores(context)
        StuffBootRecovery.forget(context)
        p.edit()
            .putBoolean(KEY_RECOVERY_ONLY, false)
            .putBoolean(KEY_NOTICE, false)
            .putInt(KEY_TIER, 0)
            .putInt(KEY_ATTEMPTS, 0)
            .putInt(KEY_PENDING_TIER, 0)
            .putInt(KEY_RESTARTS, 0)
            .putString(KEY_STEPS, "")
            .commit()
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
            crash = crashes(context).firstOrNull(),
        )
    }

    // --- crash capture --------------------------------------------------------------------------

    private fun installHandler(context: Context) {
        if (handlerInstalled) return
        handlerInstalled = true
        // The clock starts here, not in open(). This runs first in the provider, and a crash between
        // the two has to be able to tell how young the process is: that is the whole fallback when
        // the platform will not say whether anyone can see it.
        if (openedAtElapsed == 0L) {
            openedAtElapsed = android.os.SystemClock.elapsedRealtime()
        }
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            // Which app, if any, this death belongs to. The process name answers that for an isolated
            // app; inside the shell's own process the mini-app that was in front answers it.
            val miniApp = runCatching {
                StuffAppHealth.processAppId(app) ?: StuffAppHealth.foregroundApp()
            }.getOrNull()
            runCatching { StuffCrashLog.capture(app, thread, error, app = miniApp.orEmpty()) }
            if (miniApp != null) {
                runCatching { StuffAppHealth.crash(app, miniApp) }
                runCatching { StuffAppHealth.noteClosed(app, miniApp) }
            }
            // Whether anyone could see this. A launch that dies at the provider or in onCreate has no
            // activity and no window yet, so the only witness is the process's own importance.
            val visible = runCatching { visibleToUser(app) }.getOrDefault(false)
            val restarted = runCatching { restartOutOfHarmsWay(app, visible) }.getOrDefault(false)
            // An app that dies costs only itself: its task goes, the shell comes back, and the user
            // lands on the home screen with that app missing instead of on a dead screen with the
            // system's "Stuff keeps stopping" over it. Never the ladder: the home screen is fine,
            // and resetting the island because Camera threw is nonsense.
            val contained = !restarted && miniApp != null && runCatching {
                MiniAppWindowLauncher.closeMiniAppTask(app, miniApp)
                launchShell(app)
            }.getOrDefault(false)
            if (!restarted && !contained) {
                // The process could not start anything itself. Leave the gate a note so the next open
                // is the recovery screen instead of the same launch that just died. A background
                // death that nobody saw gets no note: there is no screen to explain.
                if (visible) runCatching { markRecoveryNext(app) }
                previous?.uncaughtException(thread, error)
            }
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
    private fun restartOutOfHarmsWay(context: Context, visible: Boolean): Boolean {
        // Only the process the shell lives in can be relaunched. Every other process (the worker,
        // and one per isolated mini-app) has this handler too, and a mini-app dying says nothing
        // about whether the home screen can start. Letting those climb the ladder is how one broken
        // app ends up clearing every setting on the phone while the app itself is untouched.
        if (!isMainProcess(context)) return false
        // Only launch crashes get hidden. If the shell was already up, the user was doing something,
        // and relaunching the home screen underneath them would be worse than the crash. If nobody
        // could see this process, it is a receiver or a worker and there is no launch to rescue.
        if (healthyThisProcess || !visible) return false
        val p = prefs(context) ?: return false
        val now = System.currentTimeMillis()
        val window = p.getLong(KEY_RESTART_WINDOW, 0L)
        val age = if (window <= 0L) Long.MAX_VALUE else now - window
        // A tier written by a process that died before it could open the gate has not been applied
        // yet, so the ladder would climb the same rung forever without counting it here.
        val current = maxOf(tier(context), p.getInt(KEY_PENDING_TIER, 0))
        val plan = StuffBootGuardDecision.restart(
            currentTier = current,
            restartsUsed = p.getInt(KEY_RESTARTS, 0),
            windowAgeMs = age,
        )
        if (plan.action == StuffBootGuardDecision.Restart.GIVE_UP) return false
        p.edit()
            .putInt(KEY_PENDING_TIER, plan.nextTier)
            .putInt(KEY_RESTARTS, plan.restartsUsed)
            .putLong(KEY_RESTART_WINDOW, if (plan.freshWindow) now else window)
            .commit()
        return when (plan.action) {
            StuffBootGuardDecision.Restart.SHELL -> launchShell(context)
            StuffBootGuardDecision.Restart.RECOVERY -> launchRecovery(context)
            StuffBootGuardDecision.Restart.GIVE_UP -> false
        }
    }

    /**
     * Is this death one the user could have seen.
     *
     * A launch is on screen, so its importance is foreground. A broadcast receiver, an alarm or a
     * push job is not, and taking the screen away from the user because one of those died is worse
     * than the death. When the platform will not answer, a start that is seconds old is treated as a
     * launch: a recovery screen nobody needed costs one tap, a silent close costs the app.
     */
    @Suppress("DEPRECATION")
    private fun visibleToUser(context: Context): Boolean {
        if (!isMainProcess(context)) return false
        // Died before the gate could even run. Nothing in this app can have been up without it, so
        // this is a start that never started, whatever woke the process. Importance is useless here:
        // a process woken by an alarm and killed in its provider looks exactly like a background job.
        if (!openedThisProcess) return true
        if (launchingThisProcess) return true
        // A spree already under way means the shell has been failing to start. Importance says
        // little at that point: the next process to die may have been woken by a job rather than by
        // the icon, and quitting the climb because of that leaves the user on a launcher that does
        // nothing when tapped. The ladder is already the answer, so keep climbing it.
        if (midSpree(context)) return true
        val am = runCatching {
            context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
        }.getOrNull()
        val me = runCatching {
            am?.runningAppProcesses?.firstOrNull { it.pid == android.os.Process.myPid() }
        }.getOrNull()
        if (me != null) {
            val visible = me.importance <= android.app.ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE
            android.util.Log.w(
                TAG,
                "death: opened=$openedThisProcess launching=$launchingThisProcess " +
                    "importance=${me.importance} visible=$visible"
            )
            return visible
        }
        val opened = openedAtElapsed
        return opened > 0L && android.os.SystemClock.elapsedRealtime() - opened < EARLY_START_MS
    }

    /** Has this install's ladder already moved off the bottom rung. */
    private fun midSpree(context: Context): Boolean {
        val p = prefs(context) ?: return false
        return p.getInt(KEY_RESTARTS, 0) > 0 ||
            p.getInt(KEY_TIER, 0) > 0 ||
            p.getInt(KEY_PENDING_TIER, 0) > 0
    }

    /**
     * The next open must be the recovery screen, not the shell.
     *
     * Written from a dying process for the case where that process cannot start anything itself.
     * The next launch reads it in the provider, before miniOS exists, and puts the screen up there
     * instead of repeating the launch that just died.
     */
    private fun markRecoveryNext(context: Context) {
        prefs(context)?.edit()?.putInt(KEY_PENDING_TIER, TIER_RECOVERY)?.commit()
    }

    private fun launchShell(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent()
                .setClassName(context.packageName, ENTRY_CLASS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        true
    }.getOrDefault(false)

    private fun launchRecovery(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent()
                .setClassName(context.packageName, RECOVERY_CLASS)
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
        process = StuffCrash.MAIN_PROCESS,
    )

    fun lastCrashSummary(context: Context): String? = crashes(context).firstOrNull()?.summary()

    fun clearCrash(context: Context) {
        StuffCrashLog.clear(context)
    }

    private fun prefs(context: Context): android.content.SharedPreferences? =
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()

    private const val TAG = "StuffBootGate"

    /** The class the system starts when the user taps Stuff. Kept as a string: no class loading. */
    private const val ENTRY_CLASS = "com.yilai.stuff.StuffLauncherActivity"

    /** The recovery screen, by name, so the gate never links against it. */
    private const val RECOVERY_CLASS = "com.yilai.minios.StuffRecoveryActivity"
}