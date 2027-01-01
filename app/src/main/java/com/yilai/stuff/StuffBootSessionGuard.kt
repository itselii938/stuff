package com.yilai.stuff

import android.app.Activity
import android.app.Application
import android.os.Bundle
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.Window
import com.yilai.minios.StuffRecoveryActivity
import com.yilai.minios.boot.StuffBootActivity
import com.yilai.minios.recovery.StuffRecoveryEnvActivity
import com.yilai.stuff.core.StuffLockedSessionExemptions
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
        val session = runCatching { StuffSessionStore.read(activity) }.getOrNull()
        if (session == null || !session.isLoggedIn) {
            activity.finish()
            StuffSessionSupervisor.launchBoot(activity, StuffSessionSupervisor.MODE_BOOT)
            return
        }
        if (session.isLocked) {
            activity.finish()
            StuffSessionSupervisor.launchBoot(activity, StuffSessionSupervisor.MODE_LOCK)
            return
        }
        val win = activity.window
        val existing = win?.callback
        if (existing != null && existing !is InteractionWindowCallback) {
            win.callback = InteractionWindowCallback(activity, existing)
        }
    }

    override fun onActivityResumed(activity: Activity) {
        if (isExempt(activity)) return
        val session = runCatching { StuffSessionStore.read(activity) }.getOrNull()
        if (session == null || !session.isLoggedIn) {
            activity.finish()
            StuffSessionSupervisor.launchBoot(activity, StuffSessionSupervisor.MODE_BOOT)
            return
        }
        if (StuffSessionSupervisor.checkInactivityOnResume(activity)) {
            return
        }
        StuffSessionStore.recordInteraction(activity)
    }

    private class InteractionWindowCallback(
        private val activity: Activity,
        private val delegate: Window.Callback,
    ) : Window.Callback by delegate {
        override fun dispatchTouchEvent(event: MotionEvent?): Boolean {
            StuffSessionStore.recordInteraction(activity)
            return delegate.dispatchTouchEvent(event)
        }

        override fun dispatchKeyEvent(event: KeyEvent?): Boolean {
            StuffSessionStore.recordInteraction(activity)
            return delegate.dispatchKeyEvent(event)
        }
    }

    private fun isExempt(activity: Activity): Boolean =
        activity is StuffBootActivity ||
            activity is StuffRecoveryActivity ||
            activity is StuffRecoveryEnvActivity ||
            // The type check stays first: boot and recovery must never depend on a name a
            // miniapp could shadow. Everything else is an exact class name match.
            StuffLockedSessionExemptions.isExempt(activity.javaClass.name)

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}
