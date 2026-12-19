package com.yilai.stuff.core

import android.app.Application
import android.content.Context
import android.content.Intent
import com.yilai.stuff.core.profiles.StuffProfileIds
import com.yilai.stuff.core.profiles.StuffProfileRegistry
import com.yilai.stuff.core.profiles.StuffSessionStore
import com.yilai.stuff.core.profiles.StuffStorage
import com.yilai.stuff.core.profiles.StuffSystemContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * The BIOS.
 *
 * Runs before miniOS in two explicit scopes:
 *  - System scope (`stuff_boot_system`): guards the `:boot` supervisor process itself. If `:boot`
 *    fails repeatedly, hands off to `:recovery` in System Mode.
 *  - Profile scope (`p_<profileId>__stuff_boot_guard`): guards each profile's shell independently
 *    with the 5-tier recovery ladder (tiers 0..4 repair, tier 5 `:recovery` in Profile Mode).
 *    A crash loop in Profile A never affects Profile B.
 */
object StuffBootGate {

    private const val PREFS_LOGICAL = "stuff_boot_guard"
    private const val PREFS_SYSTEM = "stuff_boot_system"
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
    private const val KEY_WIPE_PROFILE = "wipe_profile_id"

    const val EXTRA_RECOVERY_SCOPE = "stuff_recovery_scope"
    const val EXTRA_PROFILE_ID = "stuff_recovery_profile_id"
    const val SCOPE_PROFILE = "profile"
    const val SCOPE_SYSTEM = "system"

    /** Last repair tier: every settings store for the profile is cleared by this one. */
    const val TIER_MAX = 4

    /** The recovery screen. miniOS is not started at all. */
    const val TIER_RECOVERY = 5

    private const val HUB_STATE = "stuff_hub_state.json"
    private const val HUB_STATE_BAD = "stuff_hub_state.bad.json"

    private val KEEP_LOGICAL_PREFS = setOf(PREFS_LOGICAL, "stuff_boot_recovery")

    private val DATA_DIRS = listOf("files", "databases", "shared_prefs", "cache", "code_cache", "no_backup", StuffProfileIds.PROFILES_DIR, StuffProfileIds.SYSTEM_DIR)

    private const val APP_DEATH_SLACK_MS = 5_000L
    private const val EARLY_START_MS = 15_000L

    @Volatile
    private var openedThisProcess = false

    @Volatile
    private var handlerInstalled = false

    @Volatile
    private var openedAtElapsed = 0L

    @Volatile
    private var healthyThisProcess = false

    @Volatile
    private var launchingThisProcess = false

    fun noteLaunch() {
        launchingThisProcess = true
    }

    private fun resolveProfileId(context: Context, profileId: String?): String =
        profileId?.takeIf { StuffProfileIds.isValid(it) }
            ?: StuffSessionStore.activeProfileId(context)
            ?: StuffProfileIds.DEFAULT

    private fun profilePrefs(context: Context, profileId: String? = null): android.content.SharedPreferences? {
        val id = resolveProfileId(context, profileId)
        return runCatching { StuffSystemContext.systemPrefs(context, "p_${id}__$PREFS_LOGICAL") }.getOrNull()
    }

    private fun systemPrefs(context: Context): android.content.SharedPreferences? =
        runCatching { StuffSystemContext.systemPrefs(context, PREFS_SYSTEM) }.getOrNull()

    // --- System boot gate queries (`:boot` supervisor) ------------------------------------------

    fun systemRecoveryOnly(context: Context): Boolean =
        systemPrefs(context)?.getBoolean(KEY_RECOVERY_ONLY, false) ?: false

    fun systemLastExitReason(context: Context): String =
        systemPrefs(context)?.getString(KEY_LAST_REASON, "")?.takeIf { it.isNotBlank() } ?: "unknown"

    fun markBootHealthy(context: Context) {
        healthyThisProcess = true
        launchingThisProcess = false
        systemPrefs(context)?.edit()
            ?.putInt(KEY_ATTEMPTS, 0)
            ?.putInt(KEY_TIER, 0)
            ?.putBoolean(KEY_RECOVERY_ONLY, false)
            ?.putInt(KEY_RESTARTS, 0)
            ?.putString(KEY_STEPS, "")
            ?.commit()
    }

    fun clearSystemRecovery(context: Context) {
        systemPrefs(context)?.edit()
            ?.putInt(KEY_ATTEMPTS, 0)
            ?.putInt(KEY_TIER, 0)
            ?.putInt(KEY_PENDING_TIER, 0)
            ?.putBoolean(KEY_RECOVERY_ONLY, false)
            ?.putInt(KEY_RESTARTS, 0)
            ?.putString(KEY_STEPS, "")
            ?.commit()
    }

    // --- Per-profile boot gate queries ----------------------------------------------------------

    fun tier(context: Context, profileId: String? = null): Int =
        profilePrefs(context, profileId)?.getInt(KEY_TIER, 0) ?: 0

    fun recoveryOnly(context: Context, profileId: String? = null): Boolean =
        profilePrefs(context, profileId)?.getBoolean(KEY_RECOVERY_ONLY, false) ?: false

    fun overrides(context: Context, profileId: String? = null): StuffBootOverrides =
        StuffBootOverrides.of(tier(context, profileId))

    fun crashes(context: Context, profileId: String? = null): List<StuffCrash> {
        val allShell = StuffCrashLog.all(context).filter { it.fromShellProcess }
        if (profileId.isNullOrBlank()) return allShell
        val scoped = allShell.filter { it.profileId == profileId || it.profileId.isBlank() }
        return scoped
    }

    fun bootCrashes(context: Context): List<StuffCrash> =
        StuffCrashLog.all(context).filter { it.process == StuffProfileIds.BOOT_PROCESS_SUFFIX }

    fun lastExitReason(context: Context, profileId: String? = null): String =
        profilePrefs(context, profileId)?.getString(KEY_LAST_REASON, "")?.takeIf { it.isNotBlank() } ?: "unknown"

    data class Step(val tier: Int, val at: Long, val why: String)

    fun steps(context: Context, profileId: String? = null): List<Step> {
        val raw = profilePrefs(context, profileId)?.getString(KEY_STEPS, "") ?: return emptyList()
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

    fun tierLabel(tier: Int): String = when (tier) {
        0 -> "Recovery tier 0"
        1 -> "Recovery tier 1"
        2 -> "Recovery tier 2"
        3 -> "Recovery tier 3"
        4 -> "Recovery tier 4"
        else -> "recovery screen"
    }

    // --- Earliest code Stuff runs ---------------------------------------------------------------

    fun onProviderCreate(context: Context) {
        StuffSystemContext.init(context)
        installHandler(context)
    }

    fun onProcessCreate(context: Context) {
        StuffSystemContext.init(context)
        installHandler(context)
        when {
            isBootProcess(context) -> openSystem(context)
            isMainProcess(context) -> {
                val active = StuffSessionStore.activeProfileId(context) ?: return
                openProfile(context, active)
            }
        }
    }

    fun bumpIfMainProcess(context: Context) {
        if (!isMainProcess(context)) return
        val active = StuffSessionStore.activeProfileId(context) ?: return
        openProfile(context, active)
    }

    private fun isMainProcess(context: Context): Boolean =
        Application.getProcessName() == context.packageName

    private fun isBootProcess(context: Context): Boolean =
        Application.getProcessName() == "${context.packageName}${StuffProfileIds.BOOT_PROCESS_SUFFIX}"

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

    fun evictBootProcess(context: Context) {
        runCatching {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager ?: return
            val mine = android.os.Process.myPid()
            val bootName = "${context.packageName}${StuffProfileIds.BOOT_PROCESS_SUFFIX}"
            am.runningAppProcesses.orEmpty().forEach { proc ->
                if (proc.pid != mine && proc.processName == bootName) {
                    android.os.Process.killProcess(proc.pid)
                }
            }
        }
    }

    /** Executes pending system-wide wipe or evaluates `:boot` process exit health. */
    private fun openSystem(context: Context) {
        if (openedThisProcess) return
        openedThisProcess = true
        if (openedAtElapsed == 0L) openedAtElapsed = android.os.SystemClock.elapsedRealtime()
        val p = systemPrefs(context) ?: return
        val now = System.currentTimeMillis()
        val previousStart = p.getLong(KEY_LAST_START, 0L)

        // Pending full wipe requested from `:recovery`.
        if (p.getBoolean(KEY_WIPE, false)) {
            wipeAllDataNow(context, p)
            p.edit()
                .putLong(KEY_LAST_START, now)
                .putLong(KEY_LAST_EXIT, now)
                .commit()
            return
        }

        // Pending single-profile wipe requested from `:recovery`.
        val wipeProfileId = p.getString(KEY_WIPE_PROFILE, "").orEmpty()
        if (wipeProfileId.isNotBlank() && StuffProfileIds.isValid(wipeProfileId)) {
            runCatching { StuffStorage.deleteProfileStorage(context, wipeProfileId) }
            runCatching { StuffProfileRegistry.onDeleteProfileKey?.invoke(wipeProfileId) }
            p.edit().remove(KEY_WIPE_PROFILE).commit()
        }

        val bootProc = "${context.packageName}${StuffProfileIds.BOOT_PROCESS_SUFFIX}"
        val exit = StuffProcessExit.lastProcessExit(context, bootProc, previousStart)
        val freshExit = exit.whenMs > 0 && exit.whenMs > p.getLong(KEY_LAST_EXIT, 0L)
        val logged = if (previousStart > 0) {
            bootCrashes(context).firstOrNull { it.whenMs >= previousStart }
        } else {
            null
        }
        val verdict = when {
            freshExit -> exit.verdict
            logged != null -> StuffProcessExit.Verdict.CRASH
            else -> StuffProcessExit.Verdict.UNKNOWN
        }
        val next = StuffBootGuardDecision.next(p.getInt(KEY_ATTEMPTS, 0), verdict, freshExit || logged != null)
        if (next.clearTier && !p.getBoolean(KEY_RECOVERY_ONLY, false)) {
            p.edit().putInt(KEY_TIER, 0).putInt(KEY_ATTEMPTS, 0).commit()
        }
        p.edit()
            .putInt(KEY_ATTEMPTS, next.attempts)
            .putLong(KEY_LAST_START, now)
            .putLong(KEY_LAST_EXIT, maxOf(exit.whenMs, p.getLong(KEY_LAST_EXIT, 0L)))
            .putString(KEY_LAST_REASON, if (!freshExit && logged != null) "crash" else exit.reason)
            .commit()

        if (next.attempts >= next.threshold) {
            p.edit()
                .putInt(KEY_TIER, TIER_RECOVERY)
                .putInt(KEY_ATTEMPTS, 0)
                .putBoolean(KEY_RECOVERY_ONLY, true)
                .commit()
        }
    }

    /** Evaluates and advances the 5-tier recovery ladder for [profileId] inside main process. */
    private fun openProfile(context: Context, profileId: String) {
        if (openedThisProcess) return
        openedThisProcess = true
        if (openedAtElapsed == 0L) openedAtElapsed = android.os.SystemClock.elapsedRealtime()
        val p = profilePrefs(context, profileId) ?: return
        val now = System.currentTimeMillis()
        val previousStart = p.getLong(KEY_LAST_START, 0L)

        val pending = p.getInt(KEY_PENDING_TIER, 0)
        if (pending > 0) {
            val why = p.getString(KEY_PENDING_WHY, "").orEmpty().ifBlank { "restart" }
            applyTier(context, profileId, p, pending.coerceAtMost(TIER_RECOVERY), why = why)
            p.edit()
                .putInt(KEY_PENDING_TIER, 0)
                .putString(KEY_PENDING_WHY, "")
                .putInt(KEY_ATTEMPTS, 0)
                .putBoolean(KEY_NOTICE, why != "user")
                .putLong(KEY_LAST_START, now)
                .putLong(KEY_LAST_EXIT, now)
                .commit()
            return
        }

        val exit = StuffProcessExit.lastMainProcessExit(context, previousStart)
        val freshExit = exit.whenMs > 0 && exit.whenMs > p.getLong(KEY_LAST_EXIT, 0L)
        val logged = if (previousStart > 0) {
            crashes(context, profileId).firstOrNull { it.whenMs >= previousStart }
        } else {
            null
        }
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
            StuffCrashLog.record(context, systemRecord(context, exit, p.getInt(KEY_TIER, 0), profileId))
        }

        p.edit()
            .putInt(KEY_ATTEMPTS, next.attempts)
            .putLong(KEY_LAST_START, now)
            .putLong(KEY_LAST_EXIT, maxOf(exit.whenMs, p.getLong(KEY_LAST_EXIT, 0L)))
            .putString(KEY_LAST_REASON, if (!freshExit && logged != null) "crash" else exit.reason)
            .commit()

        if (next.attempts >= next.threshold) {
            runCatching { applyTier(context, profileId, p, p.getInt(KEY_TIER, 0) + 1, why = "crash") }
        }
    }

    private fun applyTier(
        context: Context,
        profileId: String,
        p: android.content.SharedPreferences,
        requested: Int,
        why: String,
    ) {
        val tier = requested.coerceIn(0, TIER_RECOVERY)
        if (tier >= 3) quarantineHubState(context, profileId)
        if (tier >= TIER_MAX) resetSettingsStores(context, profileId)
        val steps = (steps(context, profileId) + Step(tier, System.currentTimeMillis(), why)).takeLast(8)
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

    private fun quarantineHubState(context: Context, profileId: String) {
        runCatching {
            val filesDir = File(StuffSystemContext.profileDir(context, profileId), "files")
            val good = File(filesDir, HUB_STATE)
            if (good.exists()) {
                val bad = File(filesDir, HUB_STATE_BAD)
                if (bad.exists()) bad.delete()
                good.renameTo(bad)
            }
        }
    }

    private fun resetSettingsStores(context: Context, profileId: String) {
        runCatching { StuffChannels.current.onSettingsCleared(context) }
        runCatching { StuffStorage.clearProfileSettings(context, profileId, KEEP_LOGICAL_PREFS) }
        quarantineHubState(context, profileId)
    }

    /** Request wiping ALL Stuff data (all profiles + system) on next `:boot` start. */
    fun requestWipe(context: Context) {
        systemPrefs(context)?.edit()?.putBoolean(KEY_WIPE, true)?.commit()
    }

    /** Request wiping only [profileId] on next `:boot` start (preserving other profiles). */
    fun requestWipeProfile(context: Context, profileId: String) {
        require(StuffProfileIds.isValid(profileId)) { "Invalid profile id: $profileId" }
        systemPrefs(context)?.edit()?.putString(KEY_WIPE_PROFILE, profileId)?.commit()
    }

    private fun wipeAllDataNow(context: Context, p: android.content.SharedPreferences) {
        runCatching {
            val data = StuffSystemContext.rawDataDir(context)
            DATA_DIRS.forEach { name ->
                File(data, name).listFiles()?.forEach { entry ->
                    runCatching { entry.deleteRecursively() }
                }
            }
        }
        runCatching {
            StuffSystemContext.unwrap(context).getExternalFilesDir(null)?.parentFile?.listFiles()?.forEach {
                runCatching { it.deleteRecursively() }
            }
        }
        runCatching { com.yilai.stuff.core.profiles.StuffSessionBiometricStore.clear(context) }
        runCatching { p.edit().clear().commit() }
    }

    fun clearSettings(context: Context, profileId: String? = null) {
        val id = resolveProfileId(context, profileId)
        resetSettingsStores(context, id)
        StuffBootRecovery.forget(context, id)
        profilePrefs(context, id)?.edit()
            ?.putInt(KEY_TIER, 0)
            ?.putInt(KEY_ATTEMPTS, 0)
            ?.putInt(KEY_PENDING_TIER, 0)
            ?.putBoolean(KEY_RECOVERY_ONLY, false)
            ?.putString(KEY_STEPS, "")
            ?.commit()
    }

    fun markHealthy(context: Context, profileId: String? = null) {
        healthyThisProcess = true
        launchingThisProcess = false
        val p = profilePrefs(context, profileId) ?: return
        p.edit()
            .putInt(KEY_ATTEMPTS, 0)
            .putInt(KEY_TIER, 0)
            .putBoolean(KEY_RECOVERY_ONLY, false)
            .putBoolean(KEY_NOTICE, false)
            .putInt(KEY_RESTARTS, 0)
            .putString(KEY_STEPS, "")
            .commit()
    }

    fun retryWithEverythingOff(context: Context, profileId: String? = null) {
        val p = profilePrefs(context, profileId) ?: return
        p.edit()
            .putInt(KEY_PENDING_TIER, 3)
            .putString(KEY_PENDING_WHY, "user")
            .putBoolean(KEY_RECOVERY_ONLY, false)
            .putBoolean(KEY_NOTICE, false)
            .putInt(KEY_RESTARTS, 0)
            .putInt(KEY_ATTEMPTS, 0)
            .commit()
    }

    fun resetSettingsAndRetry(context: Context, profileId: String? = null) {
        val id = resolveProfileId(context, profileId)
        val p = profilePrefs(context, id) ?: return
        resetSettingsStores(context, id)
        StuffBootRecovery.forget(context, id)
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

    data class Notice(
        val tier: Int,
        val fromCrash: Boolean,
        val exitReason: String,
        val crash: StuffCrash?,
    )

    fun consumeNotice(context: Context, profileId: String? = null): Notice? {
        val id = resolveProfileId(context, profileId)
        val p = profilePrefs(context, id) ?: return null
        if (!p.getBoolean(KEY_NOTICE, false)) return null
        p.edit().putBoolean(KEY_NOTICE, false).commit()
        val reason = lastExitReason(context, id)
        return Notice(
            tier = p.getInt(KEY_TIER, 0),
            fromCrash = StuffProcessExit.readsAsCrash(reason),
            exitReason = reason,
            crash = crashes(context, id).firstOrNull(),
        )
    }

    // --- Crash capture --------------------------------------------------------------------------

    private fun installHandler(context: Context) {
        if (handlerInstalled) return
        handlerInstalled = true
        if (openedAtElapsed == 0L) {
            openedAtElapsed = android.os.SystemClock.elapsedRealtime()
        }
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            val miniApp = runCatching {
                StuffAppHealth.processAppId(app) ?: StuffAppHealth.foregroundApp()
            }.getOrNull()
            runCatching { StuffCrashLog.capture(app, thread, error, app = miniApp.orEmpty()) }
            if (miniApp != null) {
                runCatching { StuffAppHealth.crash(app, miniApp) }
                runCatching { StuffAppHealth.noteClosed(app, miniApp) }
            }

            // `:boot` process dying falls back directly to framework-only `:recovery` (System Mode).
            if (isBootProcess(app)) {
                runCatching {
                    systemPrefs(app)?.edit()?.putBoolean(KEY_RECOVERY_ONLY, true)?.commit()
                    launchRecovery(app, scope = SCOPE_SYSTEM, profileId = null)
                }
                android.os.Process.killProcess(android.os.Process.myPid())
                return@setDefaultUncaughtExceptionHandler
            }

            val visible = runCatching { visibleToUser(app) }.getOrDefault(false)
            val restarted = runCatching { restartOutOfHarmsWay(app, visible) }.getOrDefault(false)
            val contained = !restarted && miniApp != null && runCatching {
                MiniAppWindowLauncher.closeMiniAppTask(app, miniApp)
                launchShell(app)
            }.getOrDefault(false)
            if (!restarted && !contained) {
                if (visible) runCatching { markRecoveryNext(app) }
                previous?.uncaughtException(thread, error)
            }
            android.os.Process.killProcess(android.os.Process.myPid())
        }
    }

    private fun restartOutOfHarmsWay(context: Context, visible: Boolean): Boolean {
        if (!isMainProcess(context)) return false
        if (healthyThisProcess || !visible) return false
        val profileId = StuffSessionStore.activeProfileId(context) ?: return false
        val p = profilePrefs(context, profileId) ?: return false
        val now = System.currentTimeMillis()
        val window = p.getLong(KEY_RESTART_WINDOW, 0L)
        val age = if (window <= 0L) Long.MAX_VALUE else now - window
        val current = maxOf(tier(context, profileId), p.getInt(KEY_PENDING_TIER, 0))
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
            StuffBootGuardDecision.Restart.RECOVERY -> launchRecovery(context, scope = SCOPE_PROFILE, profileId = profileId)
            StuffBootGuardDecision.Restart.GIVE_UP -> false
        }
    }

    @Suppress("DEPRECATION")
    private fun visibleToUser(context: Context): Boolean {
        if (!isMainProcess(context)) return false
        if (!openedThisProcess) return true
        if (launchingThisProcess) return true
        val profileId = StuffSessionStore.activeProfileId(context)
        if (profileId != null && midSpree(context, profileId)) return true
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

    private fun midSpree(context: Context, profileId: String): Boolean {
        val p = profilePrefs(context, profileId) ?: return false
        return p.getInt(KEY_RESTARTS, 0) > 0 ||
            p.getInt(KEY_TIER, 0) > 0 ||
            p.getInt(KEY_PENDING_TIER, 0) > 0
    }

    private fun markRecoveryNext(context: Context) {
        val id = StuffSessionStore.activeProfileId(context) ?: return
        profilePrefs(context, id)?.edit()?.putInt(KEY_PENDING_TIER, TIER_RECOVERY)?.commit()
    }

    private fun launchShell(context: Context): Boolean = runCatching {
        context.startActivity(
            Intent()
                .setClassName(context.packageName, SHELL_CLASS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        true
    }.getOrDefault(false)

    fun launchRecovery(context: Context, scope: String = SCOPE_PROFILE, profileId: String? = null): Boolean = runCatching {
        context.startActivity(
            Intent()
                .setClassName(context.packageName, RECOVERY_CLASS)
                .putExtra(EXTRA_RECOVERY_SCOPE, scope)
                .apply { if (profileId != null) putExtra(EXTRA_PROFILE_ID, profileId) }
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        true
    }.getOrDefault(false)

    private fun systemRecord(
        context: Context,
        exit: StuffProcessExit.Last,
        tier: Int,
        profileId: String,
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
        profileId = profileId,
    )

    fun lastCrashSummary(context: Context, profileId: String? = null): String? =
        crashes(context, profileId).firstOrNull()?.summary()

    fun clearCrash(context: Context) {
        StuffCrashLog.clear(context)
    }

    private const val TAG = "StuffBootGate"

    /** Launcher entry point (`:boot` supervisor). */
    const val ENTRY_CLASS = "com.yilai.stuff.StuffLauncherActivity"

    /** Active user session shell (main process). */
    const val SHELL_CLASS = "com.yilai.stuff.StuffShellActivity"

    /** The recovery screen (`:recovery`, framework views only). */
    const val RECOVERY_CLASS = "com.yilai.minios.StuffRecoveryActivity"
}
