package com.yilai.stuff

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.os.Bundle
import com.yilai.minios.StuffRecoveryActivity
import com.yilai.minios.boot.StuffBootActivity
import com.yilai.minios.recovery.StuffRecoveryEnvActivity
import com.yilai.stuff.core.StuffBootGate
import com.yilai.stuff.core.profiles.StuffSessionStore

class StuffRecoveryGuard : Application.ActivityLifecycleCallbacks {

    override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) {
        if (activity is StuffBootActivity || activity is StuffRecoveryActivity || activity is StuffRecoveryEnvActivity) return
        val profileId = runCatching { StuffSessionStore.activeProfileId(activity) }.getOrNull() ?: return
        if (!runCatching { StuffBootGate.recoveryOnly(activity, profileId) }.getOrDefault(false)) return
        activity.finish()
        StuffBootGate.launchRecovery(activity, scope = StuffBootGate.SCOPE_PROFILE, profileId = profileId)
    }

    override fun onActivityStarted(activity: Activity) = Unit
    override fun onActivityResumed(activity: Activity) = Unit
    override fun onActivityPaused(activity: Activity) = Unit
    override fun onActivityStopped(activity: Activity) = Unit
    override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
    override fun onActivityDestroyed(activity: Activity) = Unit
}