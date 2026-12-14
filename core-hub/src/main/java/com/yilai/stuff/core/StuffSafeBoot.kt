package com.yilai.stuff.core

import android.content.Context

/**
 * Last-resort boot guard. Every main-process start bumps a counter that is cleared once the
 * launcher has actually been on screen for a couple of seconds. Two starts in a row that never
 * reach that point mean the home screen is stuck crashing on launch, so the next start drops the
 * risky UI settings back to their defaults and leaves a notice telling the user what happened.
 *
 * It deliberately touches only display preferences, never app data, accounts, messages or photos.
 */
object StuffSafeBoot {

    private const val PREFS = "stuff_boot_guard"
    private const val KEY_ATTEMPTS = "attempts"
    private const val KEY_NOTICE = "notice_pending"

    /** Attempts beyond this many means the previous two starts never reached a healthy UI. */
    private const val SAFE_THRESHOLD = 3

    @Volatile
    private var recoveredThisRun = false

    @Volatile
    private var countedThisProcess = false

    val recovered: Boolean
        get() = recoveredThisRun

    /**
     * Called from [StuffBootGuardProvider], which the framework instantiates before
     * Application.onCreate. Mini-app processes are ignored so their starts cannot inflate the
     * streak and reset display settings for no reason.
     */
    fun bumpIfMainProcess(context: Context) {
        if (context.applicationInfo.processName != context.packageName) return
        onMainProcessStart(context)
    }

    fun onMainProcessStart(context: Context) {
        if (countedThisProcess) return
        countedThisProcess = true
        val prefs = runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull() ?: return
        val attempts = prefs.getInt(KEY_ATTEMPTS, 0) + 1
        prefs.edit().putInt(KEY_ATTEMPTS, attempts).commit()
        if (attempts < SAFE_THRESHOLD) return
        runCatching { recover(context) }
            .onSuccess {
                recoveredThisRun = true
                prefs.edit().putInt(KEY_ATTEMPTS, 0).putBoolean(KEY_NOTICE, true).commit()
            }
    }

    /** The launcher is alive and stable. Reset the streak. */
    fun markHealthy(context: Context) {
        runCatching {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit().putInt(KEY_ATTEMPTS, 0).commit()
        }
    }

    /** True once, for the run right after a recovery, so the launcher can explain itself. */
    fun consumeNotice(context: Context): Boolean {
        val prefs = runCatching { context.getSharedPreferences(PREFS, Context.MODE_PRIVATE) }.getOrNull() ?: return false
        if (!prefs.getBoolean(KEY_NOTICE, false)) return false
        prefs.edit().putBoolean(KEY_NOTICE, false).commit()
        return true
    }

    private fun recover(context: Context) {
        // Geometry is the setting that most easily wedges the home screen, so it goes back to a
        // known-good shape first, then the heavier rendering switches.
        StuffHubPrefs.setDynamicIsland(context, true)
        StuffHubPrefs.setDynamicIslandIdlePill(context, true)
        StuffHubPrefs.setDynamicIslandGeometry(context, 0f, 1f, 34f)
        runCatching { StuffHubPrefs.setPathTracedUi(context, false) }
        runCatching { StuffHubPrefs.setResumeWhereYouLeftOff(context, false) }
    }
}
