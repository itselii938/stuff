package com.yilai.stuff.core

/**
 * The activities that may reach the user while the Stuff session is locked.
 *
 * Four screens have a reason to exist in front of a lock screen: an incoming call, an alarm,
 * and the two per app lock overlays the Lock miniapp puts over a locked app. Everything else,
 * including every other miniapp and every share target, still gets closed and sent to `:boot`.
 *
 * Names are matched exactly, never by prefix, so a class cannot buy an exemption by sitting in
 * the same package as one of these. Boot and recovery are deliberately not listed: `:app`
 * matches those by type, and that fallback must not depend on a name a miniapp could shadow.
 */
object StuffLockedSessionExemptions {

    private val exemptClassNames: Set<String> = setOf(
        "com.eli.phone.InCallActivity",
        "com.eli.clock.ui.alarm.AlarmActivity",
        "com.yilai.lock.ui.lock.LockActivity",
        "com.yilai.lock.ui.lock.PopupLockActivity",
    )

    /** True only for an exact class name match. Null, blank, and near misses are not exempt. */
    fun isExempt(className: String?): Boolean =
        className != null && className in exemptClassNames
}