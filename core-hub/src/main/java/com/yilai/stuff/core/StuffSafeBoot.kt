package com.yilai.stuff.core

import android.content.Context
import android.os.Build
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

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
 * It only touches display preferences. Messages, photos, notes, accounts and app data are never
 * read, moved or cleared here.
 */
object StuffSafeBoot {

    private const val PREFS = "stuff_boot_guard"
    private const val KEY_ATTEMPTS = "attempts"
    private const val KEY_TIER = "tier"
    private const val KEY_NOTICE = "notice_pending"
    private const val KEY_SAFE_MODE = "safe_mode"
    private const val CRASH_FILE = "last_crash.json"

    /** Two launches that never reached a drawn frame mean the shell is stuck. */
    private const val SAFE_THRESHOLD = 2
    private const val MAX_TIER = 3

    @Volatile
    private var countedThisProcess = false

    @Volatile
    private var captureInstalled = false

    // --- read by the shell surfaces -------------------------------------------------------------

    fun tier(context: Context): Int = prefs(context)?.getInt(KEY_TIER, 0) ?: 0

    /** True when the shell should show the recovery screen instead of the home screen. */
    fun safeMode(context: Context): Boolean = prefs(context)?.getBoolean(KEY_SAFE_MODE, false) ?: false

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
        val attempts = p.getInt(KEY_ATTEMPTS, 0) + 1
        p.edit().putInt(KEY_ATTEMPTS, attempts).commit()
        if (attempts < SAFE_THRESHOLD) return
        runCatching { escalate(context, p) }
    }

    private fun escalate(context: Context, p: android.content.SharedPreferences) {
        val nextTier = (p.getInt(KEY_TIER, 0) + 1).coerceAtMost(MAX_TIER)
        applyTier(context, nextTier)
        p.edit()
            .putInt(KEY_TIER, nextTier)
            .putInt(KEY_ATTEMPTS, 0)
            .putBoolean(KEY_NOTICE, true)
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
            ?.commit()
    }

    // --- notice ---------------------------------------------------------------------------------

    data class Notice(val tier: Int, val crash: String?)

    /** True once, for the run right after a recovery, so the shell can explain itself. */
    fun consumeNotice(context: Context): Notice? {
        val p = prefs(context) ?: return null
        if (!p.getBoolean(KEY_NOTICE, false)) return null
        p.edit().putBoolean(KEY_NOTICE, false).commit()
        return Notice(tier = p.getInt(KEY_TIER, 0), crash = lastCrashSummary(context))
    }

    // --- crash capture --------------------------------------------------------------------------

    private fun installCrashCapture(context: Context) {
        if (captureInstalled) return
        captureInstalled = true
        val app = context.applicationContext
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching { writeCrash(app, thread, error) }
            if (previous != null) {
                previous.uncaughtException(thread, error)
            } else {
                android.os.Process.killProcess(android.os.Process.myPid())
            }
        }
    }

    private fun writeCrash(context: Context, thread: Thread, error: Throwable) {
        val state = StuffHubPrefs.stateFlow.value
        val frames = JSONArray().apply {
            error.stackTrace.take(16).forEach { put(it.toString()) }
        }
        val root = JSONObject()
            .put("ts", System.currentTimeMillis())
            .put("process", context.applicationInfo.processName)
            .put("thread", thread.name)
            .put("exception", error.javaClass.name)
            .put("message", error.message ?: "")
            .put("sdk", Build.VERSION.SDK_INT)
            .put("tier", tier(context))
            .put("islandOffsetY", state.dynamicIslandOffsetY.toDouble())
            .put("islandWidthScale", state.dynamicIslandWidthScale.toDouble())
            .put("islandHeightDp", state.dynamicIslandHeightDp.toDouble())
            .put("frames", frames)
        error.cause?.let { root.put("cause", it.javaClass.name + ": " + (it.message ?: "")) }
        File(context.filesDir, CRASH_FILE).writeText(root.toString())
    }

    /** Short human-readable summary for the recovery screen and the post-recovery notice. */
    fun lastCrashSummary(context: Context): String? {
        val file = File(context.filesDir, CRASH_FILE)
        if (!file.exists()) return null
        return runCatching {
            val json = JSONObject(file.readText())
            val exception = json.optString("exception").substringAfterLast('.')
            val message = json.optString("message").take(120)
            val top = json.optJSONArray("frames")?.optString(0).orEmpty().take(120)
            buildString {
                append(exception)
                if (message.isNotBlank()) append(": ").append(message)
                if (top.isNotBlank()) append("\n  at ").append(top)
            }
        }.getOrNull()
    }

    fun clearCrash(context: Context) {
        runCatching { File(context.filesDir, CRASH_FILE).delete() }
    }

    private fun prefs(context: Context): android.content.SharedPreferences? =
        runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull()
}
