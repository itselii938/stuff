package com.yilai.stuff.core

import android.content.Context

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

    /** Called once from Application.onCreate, before anything else of ours. */
    fun install(context: Context) {}

    /** A mini-app came back to the foreground. */
    fun onReturnFromApp(context: Context) {}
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
    }
}
