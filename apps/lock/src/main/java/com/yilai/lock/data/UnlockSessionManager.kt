package com.yilai.lock.data

import android.os.SystemClock
import java.util.concurrent.ConcurrentHashMap

/**
 * Tracks which apps are currently unlocked and how long an unlock survives after the
 * user leaves the app.
 *
 * A plain set of unlocked packages is either too aggressive (drop the unlock the
 * moment anything else comes forward, so a file picker re-locks the app) or too lazy
 * (never drop it, so the app stays open all day). Instead every unlock carries the
 * time it happened and the time the user left the app:
 *
 *  - Strict mode ([graceMs] = 0) revokes the unlock as soon as the app leaves.
 *  - Balanced mode keeps it for a short grace window, so system pickers, camera
 *    intents and quick app hops don't force another biometric prompt.
 *  - Screen-off-only mode never expires on app switches; ACTION_SCREEN_OFF clears it.
 */
object UnlockSessionManager {

    private val unlockedAt: ConcurrentHashMap<String, Long> = ConcurrentHashMap()
    private val departedAt: ConcurrentHashMap<String, Long> = ConcurrentHashMap()

    @Volatile
    private var activeForegroundPackage: String? = null

    @Volatile
    private var pendingLockPackage: String? = null

    @Volatile
    private var lastLockLaunchElapsedMs: Long = 0L

    @Volatile
    private var isLockUiVisible: Boolean = false

    internal var clockMs: () -> Long = { SystemClock.elapsedRealtime() }

    fun isUnlocked(packageName: String): Boolean {
        return unlockedAt.containsKey(packageName)
    }

    fun markUnlocked(packageName: String) {
        unlockedAt[packageName] = clockMs()
        departedAt.remove(packageName)
        activeForegroundPackage = packageName
        if (pendingLockPackage == packageName) {
            pendingLockPackage = null
            isLockUiVisible = false
        }
    }

    fun revokeUnlock(packageName: String) {
        unlockedAt.remove(packageName)
        departedAt.remove(packageName)
        if (activeForegroundPackage == packageName) {
            activeForegroundPackage = null
        }
    }

    /**
     * Drops every unlock. [keepForeground] is true for screen off because the screen-on
     * path needs to know which app the user was in so it can show the lock again.
     */
    fun clearAll(keepForeground: Boolean = true) {
        unlockedAt.clear()
        departedAt.clear()
        pendingLockPackage = null
        isLockUiVisible = false
        if (!keepForeground) {
            activeForegroundPackage = null
        }
    }

    /**
     * Must be called on every foreground app change, before asking [isUnlocked].
     *
     * @param graceMs how long an unlock survives after the user leaves the app.
     *   Use 0 for strict mode and [Long.MAX_VALUE] for screen-off-only mode.
     */
    /**
     * Multi-window / pop-up-aware foreground sync:
     * An unlocked app that remains visible on screen (e.g. a pop-up or split-screen pane
     * alongside another active app) has NOT been exited and must stay unlocked across focus
     * switches between active windows. Only once it disappears from [visiblePackages] (closed,
     * minimised, or covered fullscreen) does its departure timer / immediate lock begin.
     */
    fun syncVisiblePackages(
        visiblePackages: Set<String>,
        focusedPackage: String?,
        graceMs: Long
    ) {
        val now = clockMs()

        val unlockedSnapshot = unlockedAt.keys.toList()
        for (pkg in unlockedSnapshot) {
            if (pkg in visiblePackages || pkg == focusedPackage) {
                val departed = departedAt.remove(pkg)
                if (departed != null && graceMs < Long.MAX_VALUE && now - departed > graceMs) {
                    unlockedAt.remove(pkg)
                }
            } else {
                if (graceMs <= 0L) {
                    unlockedAt.remove(pkg)
                    departedAt.remove(pkg)
                } else {
                    departedAt.putIfAbsent(pkg, now)
                }
            }
        }

        if (focusedPackage != null) {
            activeForegroundPackage = focusedPackage
            val departed = departedAt.remove(focusedPackage)
            if (departed != null && graceMs < Long.MAX_VALUE && now - departed > graceMs) {
                unlockedAt.remove(focusedPackage)
            }
        }
    }

    fun onForegroundPackageChanged(packageName: String, graceMs: Long) {
        val now = clockMs()
        val previous = activeForegroundPackage

        if (previous != null && previous != packageName && unlockedAt.containsKey(previous)) {
            if (graceMs <= 0L) {
                unlockedAt.remove(previous)
                departedAt.remove(previous)
            } else {
                departedAt[previous] = now
            }
        }

        activeForegroundPackage = packageName

        val departed = departedAt.remove(packageName) ?: return
        if (graceMs < Long.MAX_VALUE && now - departed > graceMs) {
            unlockedAt.remove(packageName)
        }
    }

    fun lastForegroundPackage(): String? = activeForegroundPackage

    fun isLockUiVisibleNow(): Boolean = isLockUiVisible

    /**
     * True while our own lock UI is up, and for a short startup window after we asked
     * for it. The accessibility event for the lock activity can arrive before its
     * onResume, and on many OEM builds that event's class name is just FrameLayout,
     * so class-name checks can't tell our lock screen from any other Stuff window.
     */
    fun isLockUiStartingOrActive(): Boolean {
        if (isLockUiVisible) return true
        val pending = pendingLockPackage ?: return false
        return clockMs() - lastLockLaunchElapsedMs < LOCK_UI_STARTUP_WINDOW_MS
    }

    fun shouldLaunchLock(packageName: String): Boolean {
        if (isLockUiVisible) return false
        // Duplicate window events for the same app while the lock UI is being brought
        // up must not stack another LockActivity on top. The startup window is also a
        // retry guard: if the activity never actually appeared, let a later event for
        // the same app try again instead of leaving it unlocked forever.
        if (pendingLockPackage == packageName) {
            return clockMs() - lastLockLaunchElapsedMs >= LOCK_UI_STARTUP_WINDOW_MS
        }
        pendingLockPackage = packageName
        lastLockLaunchElapsedMs = clockMs()
        return true
    }

    fun onLockUiVisible(packageName: String) {
        pendingLockPackage = packageName
        isLockUiVisible = true
    }

    fun onLockUiHidden(packageName: String) {
        if (pendingLockPackage == packageName) {
            pendingLockPackage = null
            isLockUiVisible = false
        }
    }

    private const val LOCK_UI_STARTUP_WINDOW_MS = 10_000L
}
