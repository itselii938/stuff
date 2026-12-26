package com.yilai.stuff.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StuffLockedSessionExemptionsTest {

    @Test
    fun `an incoming call is exempt`() {
        assertTrue(StuffLockedSessionExemptions.isExempt("com.eli.phone.InCallActivity"))
    }

    @Test
    fun `an alarm is exempt`() {
        assertTrue(StuffLockedSessionExemptions.isExempt("com.eli.clock.ui.alarm.AlarmActivity"))
    }

    @Test
    fun `the full screen app lock is exempt`() {
        assertTrue(StuffLockedSessionExemptions.isExempt("com.yilai.lock.ui.lock.LockActivity"))
    }

    @Test
    fun `the popup app lock is exempt`() {
        assertTrue(StuffLockedSessionExemptions.isExempt("com.yilai.lock.ui.lock.PopupLockActivity"))
    }

    @Test
    fun `a name that only starts like an exempt one is not exempt`() {
        assertFalse(StuffLockedSessionExemptions.isExempt("com.eli.phone.InCallActivityX"))
    }

    @Test
    fun `the package alone is not exempt`() {
        assertFalse(StuffLockedSessionExemptions.isExempt("com.eli.phone"))
    }

    @Test
    fun `the same class name in another package is not exempt`() {
        assertFalse(StuffLockedSessionExemptions.isExempt("com.eli.phone.ui.InCallActivity"))
    }

    @Test
    fun `no name is not exempt`() {
        assertFalse(StuffLockedSessionExemptions.isExempt(null))
    }

    @Test
    fun `an ordinary miniapp activity is not exempt`() {
        assertFalse(StuffLockedSessionExemptions.isExempt("com.eli.notes.MainActivity"))
        assertFalse(StuffLockedSessionExemptions.isExempt("com.yilai.stuff.MainActivity"))
    }
}