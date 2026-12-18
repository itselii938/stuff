package com.yilai.stuff.core

import android.content.Context
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.runtime.Composable

/**
 * Everything that genuinely differs between the two apps.
 *
 * The stable app is built for F-Droid, which owns its updates, and it sends nothing anywhere. The
 * beta app updates itself from our own server and reports usage. Those are different installs, not
 * a setting the stable app turns off at runtime, so the shell asks this interface and each flavour
 * supplies its own implementation before anything runs. There is no channel string to compare in
 * shared code: either the build ships an implementation that offers updates, or it does not.
 */
interface StuffChannel {
    /** What the app calls itself in About. */
    val appLabel: String

    /** Where updates come from, for About. */
    val sourceLabel: String

    /** Does this build check for and install its own updates. */
    val offersSelfUpdate: Boolean

    /** Does this build collect and upload usage reports. */
    val reportsUsage: Boolean

    /** Does this build show a once-per-minor What's New screen (stable only). */
    val showsWhatsNew: Boolean get() = false

    /** Called once from Application.onCreate, before anything else of ours. */
    fun install(context: Context) {}

    /** A mini-app came back to the foreground. */
    fun onReturnFromApp(context: Context) {}

    /** A mini-app was opened. */
    fun onAppLaunch(context: Context, appId: String) {}

    /** Something worth remembering happened, used for odds and ends like first-time discoveries. */
    fun onDiscovery(context: Context, id: String) {}

    /** A game round ended. */
    fun onGameFinished(context: Context, victory: Boolean) {}

    /** A permission group was answered. */
    fun onPermissionDecision(context: Context, groupId: String, granted: Boolean) {}

    /** Is the user currently opted into usage reports. */
    fun isUsageOptedIn(context: Context): Boolean = false

    /** Change that opt-in. */
    fun setUsageOptedIn(context: Context, optedIn: Boolean) {}

    /** File a report right now, for the developer section. Null means nothing was sent. */
    suspend fun sendUsageReportNow(context: Context): String? = null

    /**
     * Hand one crash to whatever this build does with crashes.
     *
     * Null when nothing was sent, and the reasons are all legitimate: a store-owned build has
     * nowhere to send it, the user has reporting off, or this exact death on this build was already
     * filed. The recovery screen reads null as "the copy button is what you have", which is true in
     * every one of those cases.
     */
    suspend fun submitCrash(context: Context, crash: StuffCrash): String? = null

    /**
     * Forget which crashes have already been filed, so the next start files them again.
     *
     * Developer options only. Without it, re-testing a submission means deleting the app's data by
     * hand, which is a lot of ceremony for one boolean-shaped thing.
     */
    fun clearSentCrashReports(context: Context) {}

    /**
     * The software update panel, when this build has updates at all. Stable returns null, so the
     * settings screen renders nothing there and the update UI does not exist in that APK.
     */
    val updatePanel: (@Composable (versionName: String, contentPadding: PaddingValues, onOpenPrivacy: () -> Unit) -> Unit)?
        get() = null

    /**
     * Called at a handful of fixed points during start-up, and does nothing at all unless this
     * build has a crash injector that has been armed from developer options. Stable has none, so
     * this is an empty call there and no throwing code exists in that APK.
     *
     * It is deliberately a plain call and not a try/catch: a deliberate crash has to be
     * indistinguishable from a real one, including in how little can be done about it.
     */
    fun onStartupStage(layer: StuffStartupStage) {}

    /**
     * Every settings store is about to be cleared.
     *
     * A build with a crash injector keeps its armed file in `filesDir` on purpose, so the gate
     * resetting its own counters cannot disarm the fault being watched. Clearing settings is the
     * one action that has to disarm it: otherwise every retry after the reset dies for the same
     * reason, and the only way out is Android's Clear storage.
     */
    fun onSettingsCleared(context: Context) {}

    /** The crash injector's controls, when this build has one. */
    val developerExtras: (@Composable () -> Unit)?
        get() = null

    /**
     * How this build reinstalls itself, for the recovery environment.
     *
     * Null when a store owns updates: a build that cannot download its own APK has nothing to call
     * here, and the recovery environment says so instead of pretending to offer it. Nothing about
     * this is miniOS: the recovery environment uses it before the shell has ever started.
     */
    val reinstaller: StuffReinstaller?
        get() = null
}

/**
 * Reinstalling from the build's own update channel, in two questions.
 *
 * Kept as an interface with no Compose and no coroutine plumbing in the caller, because the one
 * place that needs it is a screen built out of plain views in a process that may have nothing else
 * working.
 */
interface StuffReinstaller {

    /** What the channel would install, for the button's caption. Null when nothing newer exists. */
    suspend fun newest(context: Context): String?

    /** Download it and hand it to the system installer. Returns a line the screen can show. */
    suspend fun reinstall(context: Context): String
}

object StuffChannels {

    /**
     * Closed by default. A build that forgets to install one still updates nothing and sends
     * nothing, which is the safe direction to fail in.
     */
    @Volatile
    var current: StuffChannel = Closed
        private set

    fun install(channel: StuffChannel) {
        current = channel
    }

    private object Closed : StuffChannel {
        override val appLabel: String = "Stuff"
        override val sourceLabel: String = "F-Droid"
        override val offersSelfUpdate: Boolean = false
        override val reportsUsage: Boolean = false
        override val showsWhatsNew: Boolean = true
    }
}

object StuffVersionUtil {
    fun minorKey(versionName: String): String {
        val base = versionName.substringBefore('-').trim()
        val parts = base.split('.')
        return when {
            parts.size >= 2 -> "${parts[0]}.${parts[1]}"
            parts.size == 1 && parts[0].isNotBlank() -> parts[0]
            else -> base
        }
    }
}
