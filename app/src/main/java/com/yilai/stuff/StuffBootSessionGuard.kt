package com.yilai.stuff

import android.app.Activity
import android.app.Application
import android.os.Bundle
import com.yilai.minios.StuffRecoveryActivity
import com.yilai.minios.boot.StuffBootActivity
import com.yilai.minios.recovery.StuffRecoveryEnvActivity
import com.yilai.stuff.core.profiles.StuffSessionStore
import com.yilai.stuff.core.profiles.StuffSessionSupervisor

/**
 * Enforces the `:boot` pre-login and lock boundary across every activity in main and `:iso_*`.
 *
 * No miniapp, share target, or settings window may open while Stuff is logged out or locked:
 * anything launched directly is closed and routed to `:boot` (`StuffLauncherActivity`).
 */
class StuffBootSessionGuard : Application.ActivityLifecycleCallbacks {

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (isExempt(activity)) return
        val session = runCatching { StuffSessionStore.read(activity) }.getOrNull() ?: return
        if (!session.isLoggedIn) {
            activity.finish()
            StuffSessionSupervisor.launchBoot(activity, StuffSessionSupervisor.MODE_BOOT)
            return
        }
        if (session.isLocked) {
            activity.finish()
            StuffSessionSupervisor.launchBoot(activity, StuffSessionSupervisor.MODE_LOCK)
        }
    }

    override fun onActivityResumed(activity: Activity) {
        if (isExempt(activity)) return
        val session = runCatching { StuffSessionStore.read(activity) }.getOrNull()
        if (session != null && !session.isLoggedIn) {
            activity.finish()
            StuffSessionSupervisor.launchBoot(activity, StuffSessionSupervisor.MODE_BOOT)
            return
        }
        if (StuffSessionSupervisor.checkInactivityOnResume(activity)) {
            return
        }
    }

    private fun isExempt(activity: Activity): Boolean =
        activity is StuffBootActivity ||
            activity is StuffRecoveryActivity ||
            activity is StuffRecoveryEnvActivity

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
