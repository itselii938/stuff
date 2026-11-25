package com.yilai.lock

import com.yilai.lock.data.UnlockSessionManager
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class UnlockSessionManagerTest {

    private var now = 10_000L

    @Before
    fun setUp() {
        UnlockSessionManager.clearAll(keepForeground = false)
        UnlockSessionManager.clockMs = { now }
    }

    @After
    fun tearDown() {
        UnlockSessionManager.clearAll(keepForeground = false)
    }

    @Test
    fun strictMode_relocksImmediatelyAfterLeaving() {
        val app = "com.example.bank"
        val launcher = "com.sec.android.app.launcher"

        assertFalse(UnlockSessionManager.isUnlocked(app))
        UnlockSessionManager.markUnlocked(app)
        UnlockSessionManager.onForegroundPackageChanged(app, graceMs = 0L)
        assertTrue(UnlockSessionManager.isUnlocked(app))

        UnlockSessionManager.onForegroundPackageChanged(launcher, graceMs = 0L)
        UnlockSessionManager.onForegroundPackageChanged(app, graceMs = 0L)
        assertFalse(UnlockSessionManager.isUnlocked(app))
    }

    @Test
    fun balancedMode_survivesAShortTripToThePicker() {
        val app = "com.example.notes"
        val picker = "com.google.android.photopicker"

        UnlockSessionManager.markUnlocked(app)
        UnlockSessionManager.onForegroundPackageChanged(app, graceMs = 20_000L)

        now += 1_000L
        UnlockSessionManager.onForegroundPackageChanged(picker, graceMs = 20_000L)
        now += 2_000L
        UnlockSessionManager.onForegroundPackageChanged(app, graceMs = 20_000L)

        assertTrue(UnlockSessionManager.isUnlocked(app))
    }

    @Test
    fun balancedMode_relocksAfterTheGraceWindow() {
        val app = "com.example.notes"
        val other = "com.example.browser"

        UnlockSessionManager.markUnlocked(app)
        UnlockSessionManager.onForegroundPackageChanged(app, graceMs = 20_000L)
        UnlockSessionManager.onForegroundPackageChanged(other, graceMs = 20_000L)

        now += 21_000L
        UnlockSessionManager.onForegroundPackageChanged(app, graceMs = 20_000L)

        assertFalse(UnlockSessionManager.isUnlocked(app))
    }

    @Test
    fun screenOffOnlyMode_keepsUnlockUntilClearAll() {
        val app = "com.example.notes"
        val other = "com.example.browser"

        UnlockSessionManager.markUnlocked(app)
        UnlockSessionManager.onForegroundPackageChanged(app, graceMs = Long.MAX_VALUE)
        UnlockSessionManager.onForegroundPackageChanged(other, graceMs = Long.MAX_VALUE)

        now += 3_600_000L
        UnlockSessionManager.onForegroundPackageChanged(app, graceMs = Long.MAX_VALUE)
        assertTrue(UnlockSessionManager.isUnlocked(app))

        UnlockSessionManager.clearAll(keepForeground = true)
        assertFalse(UnlockSessionManager.isUnlocked(app))
    }

    @Test
    fun clearAll_keepsForegroundForScreenOnRelock() {
        val app = "com.example.bank"
        UnlockSessionManager.markUnlocked(app)
        UnlockSessionManager.clearAll(keepForeground = true)
        assertEquals(app, UnlockSessionManager.lastForegroundPackage())
    }

    @Test
    fun shouldLaunchLock_suppressesDuplicatesUntilHidden() {
        val app = "com.example.notes"

        assertTrue(UnlockSessionManager.shouldLaunchLock(app))
        assertFalse(UnlockSessionManager.shouldLaunchLock(app))

        UnlockSessionManager.onLockUiVisible(app)
        assertFalse(UnlockSessionManager.shouldLaunchLock(app))

        UnlockSessionManager.onLockUiHidden(app)
        assertTrue(UnlockSessionManager.shouldLaunchLock(app))
    }

    @Test
    fun markUnlocked_clearsPendingLockAndVisibleFlag() {
        val app = "com.example.notes"
        assertTrue(UnlockSessionManager.shouldLaunchLock(app))
        UnlockSessionManager.onLockUiVisible(app)
        assertTrue(UnlockSessionManager.isLockUiVisibleNow())

        UnlockSessionManager.markUnlocked(app)
        assertFalse(UnlockSessionManager.isLockUiVisibleNow())
        assertFalse(UnlockSessionManager.isLockUiStartingOrActive())
    }

    @Test
    fun syncVisiblePackages_keepsMultipleOpenPopupsUnlockedWhileSwitchingFocusInImmediateMode() {
        val popupA = "com.example.whatsapp"
        val popupB = "com.example.telegram"
        val fullscreen = "com.example.browser"

        UnlockSessionManager.markUnlocked(popupA)
        UnlockSessionManager.markUnlocked(popupB)

        // Focus shifts from A to B while both remain open in multi-window.
        UnlockSessionManager.syncVisiblePackages(
            visiblePackages = setOf(fullscreen, popupA, popupB),
            focusedPackage = popupB,
            graceMs = 0L
        )
        assertTrue(UnlockSessionManager.isUnlocked(popupA))
        assertTrue(UnlockSessionManager.isUnlocked(popupB))

        // Focus shifts to the full-screen app behind while both pop-ups remain open.
        UnlockSessionManager.syncVisiblePackages(
            visiblePackages = setOf(fullscreen, popupA, popupB),
            focusedPackage = fullscreen,
            graceMs = 0L
        )
        assertTrue(UnlockSessionManager.isUnlocked(popupA))
        assertTrue(UnlockSessionManager.isUnlocked(popupB))

        // Closing pop-up B revokes B immediately in Strict (0L) mode while A stays unlocked.
        UnlockSessionManager.syncVisiblePackages(
            visiblePackages = setOf(fullscreen, popupA),
            focusedPackage = fullscreen,
            graceMs = 0L
        )
        assertTrue(UnlockSessionManager.isUnlocked(popupA))
        assertFalse(UnlockSessionManager.isUnlocked(popupB))
    }

    @Test
    fun syncVisiblePackages_appliesGraceWindowOnlyAfterPopupClosesInBalancedMode() {
        val popupA = "com.example.whatsapp"
        val popupB = "com.example.telegram"
        UnlockSessionManager.markUnlocked(popupA)
        UnlockSessionManager.markUnlocked(popupB)

        // Switch focus to popupB with both visible -> no departure timer for popupA.
        UnlockSessionManager.syncVisiblePackages(
            visiblePackages = setOf(popupA, popupB),
            focusedPackage = popupB,
            graceMs = 20_000L
        )
        now += 25_000L
        assertTrue(UnlockSessionManager.isUnlocked(popupA))
        assertTrue(UnlockSessionManager.isUnlocked(popupB))

        // Close popupA -> grace timer starts for popupA and survives within 20s, expires after 20s upon reopen.
        UnlockSessionManager.syncVisiblePackages(
            visiblePackages = setOf(popupB),
            focusedPackage = popupB,
            graceMs = 20_000L
        )
        assertTrue(UnlockSessionManager.isUnlocked(popupA))
        now += 20_001L
        UnlockSessionManager.syncVisiblePackages(
            visiblePackages = setOf(popupA, popupB),
            focusedPackage = popupA,
            graceMs = 20_000L
        )
        assertFalse(UnlockSessionManager.isUnlocked(popupA))
        assertTrue(UnlockSessionManager.isUnlocked(popupB))

        // Screen off clears all multi-window unlocks.
        UnlockSessionManager.clearAll(keepForeground = false)
        assertFalse(UnlockSessionManager.isUnlocked(popupB))
    }
}
