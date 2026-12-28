package com.eli.clock.logic

import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Pins the id AlarmActivity cancels, without an Android runtime. The regression this guards
 * against is the screen cancelling 999 whatever is ringing.
 */
class AlarmNotificationIdsTest {

    @Test
    fun `stopping an alarm cancels the alarm notification`() {
        val id = AlarmNotificationIds.cancelTarget(
            isTimer = false,
            alarmId = 42,
            timerId = AlarmNotificationIds.TIMER_NOTIFICATION_ID
        )
        assertEquals(42, id)
    }

    @Test
    fun `stopping a timer keeps the timer notification id`() {
        val id = AlarmNotificationIds.cancelTarget(
            isTimer = true,
            alarmId = -1,
            timerId = AlarmNotificationIds.TIMER_NOTIFICATION_ID
        )
        assertEquals(999, id)
    }

    @Test
    fun `an alarm whose row id happens to be the timer id cancels that id`() {
        // The two ids collide here, so the answer is 999 either way and the cancel stays harmless:
        // NotificationManager.cancel on an id that is not posted does nothing.
        val id = AlarmNotificationIds.cancelTarget(
            isTimer = false,
            alarmId = 999,
            timerId = AlarmNotificationIds.TIMER_NOTIFICATION_ID
        )
        assertEquals(999, id)
    }

    @Test
    fun `the alarm branch never falls back to the timer id`() {
        val id = AlarmNotificationIds.cancelTarget(isTimer = false, alarmId = 7, timerId = 1234)
        assertEquals(7, id)
    }
}