package com.yilai.stuff.core

import android.content.Context
import com.yilai.stuff.core.profiles.StuffSessionStore

/**
 * Turning on miniOS.
 *
 * Nothing in here runs until something asks for it. The gate decides, the shell asks, and only then
 * does miniOS exist: the app components it manages, the push channel, the connectivity watcher, and
 * the beta channel's own reporting and update scheduling. Before this change all of it ran inside
 * `Application.onCreate`, which meant a throw in any of them killed the process before the recovery
 * screen could exist. The screen cannot protect a boot it is inside of.
 *
 * Two entry points, because not everything that wakes the process wants a screen:
 *   [start] is the shell, and adds the parts that only make sense with a UI.
 *   [startHeadless] is a broadcast, a worker or an isolated process: the channel, push, connectivity.
 *
 * Every slice is guarded on its own. One broken subsystem should cost the user that subsystem, not
 * the whole app, and the gate would rather report a working app than a crash it caused.
 */
object StuffMiniOs {

    @Volatile
    private var headlessStarted = false

    @Volatile
    private var started = false

    /** The shell is about to run. */
    fun start(context: Context) {
        if (StuffSessionStore.activeProfileId(context) == null) return
        // Checked before `started`, not after: Settings can open in the main process without the
        // shell, and marking the shell as started from there would skip the miniapp sweep forever.
        if (android.app.Application.getProcessName() != context.packageName) {
            startHeadless(context)
            return
        }
        if (started) return
        started = true
        startHeadless(context)
        val overrides = StuffBootGate.overrides(context)
        if (overrides.preloadOff) return
        runCatching { MiniAppController.applyAll(context) }
    }

    /** Something woke the process and needs miniOS, but not a window. */
    fun startHeadless(context: Context) {
        // Pre-login gate: nothing may touch profile data or launch headless services while logged out.
        if (StuffSessionStore.activeProfileId(context) == null) return
        if (headlessStarted) return
        headlessStarted = true
        val overrides = StuffBootGate.overrides(context)
        val hubState = runCatching { StuffHubPrefs.refresh(context) }.getOrDefault(StuffHubPrefs.stateFlow.value)
        runCatching { StuffChannels.current.install(context) }
        if (android.app.Application.getProcessName() != context.packageName) return
        if (!overrides.pushOff) {
            runCatching {
                StuffPush.ensureChannels(context)
                if (hubState.aiSessionToken.isNotBlank()) {
                    StuffPush.schedule(context)
                }
            }
        }
        if (!overrides.connectivityOff) {
            runCatching { StuffConnectivityWatcher.attach(context) }
        }
        // The AI side is miniOS's to start, not the chat screen's. The daemon, the model and the
        // queue still live in `:ai` and `:worker`; this is the only place that asks for them.
        if (hubState.aiFeaturesEnabled) {
            runCatching { StuffAiRuntime.ensureRunning() }
        }
    }
}