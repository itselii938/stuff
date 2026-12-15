package com.yilai.stuff.core

/**
 * Who may change miniOS state.
 *
 * Every mini-app is the same uid in the same APK, so "which app is asking" is never a uid check and
 * never a package check. It is whichever mini-app has a window in front in this process, which is
 * what [StuffAppHealth] records for the crash handler. No fronting app means the shell itself, and
 * the shell is the thing that draws this state, so it is always allowed.
 *
 * The controller is a field on the app spec ([MiniAppSpec.controlsMiniOs]) rather than a comparison
 * against the id "settings", so renaming or replacing the settings app does not silently take the
 * rule with it.
 */
object StuffMiniOsPolicy {

    /** Pure decision, so the rule can be tested without a device. */
    fun canChange(frontingAppId: String?): Boolean {
        if (frontingAppId.isNullOrBlank()) return true
        return MiniAppRegistry.byId(frontingAppId)?.controlsMiniOs == true
    }

    /** The same question for the process this code is running in. */
    fun canChangeHere(): Boolean = canChange(StuffAppHealth.foregroundApp())
}