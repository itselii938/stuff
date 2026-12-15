package com.yilai.stuff

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import com.yilai.minios.StuffRecoveryActivity
import com.yilai.minios.recovery.StuffRecoveryEnvActivity
import com.yilai.stuff.core.StuffBootGate

/**
 * The last gate between a broken miniOS and an app that still opens.
 *
 * miniOS is the thing every mini-app runs on. When the gate has decided it cannot start, there is
 * nothing underneath an app to run on, so an app that still opens is an app writing into state that
 * was just quarantined and reading settings nobody has loaded. The four screens that are allowed
 * through are the ones that exist to fix this: the recovery screen, the recovery environment, and their own
 * dialogs, which are all part of the recovery rather than miniOS.
 *
 * This is one callback instead of a check in thirty activities. Every activity in the app, in any
 * process, goes through it, including the isolated ones and anything added later.
 */
class StuffRecoveryGuard : Application.ActivityLifecycleCallbacks {

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity is StuffRecoveryActivity || activity is StuffRecoveryEnvActivity) return
        if (!runCatching { StuffBootGate.recoveryOnly(activity) }.getOrDefault(false)) return
        activity.finish()
        runCatching {
            activity.startActivity(
                Intent(activity, StuffRecoveryActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
        }
    }

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}