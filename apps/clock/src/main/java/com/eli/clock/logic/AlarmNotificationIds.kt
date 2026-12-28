package com.eli.clock.logic

/**
 * Which notification belongs to the screen that is ringing right now.
 *
 * AlarmActivity serves both the alarm and the timer. An alarm posts with its own row id
 * ([alarmId], AlarmReceiver) and a finished timer posts with [TIMER_NOTIFICATION_ID]
 * (TimerReceiver). Stop has to cancel the one that is ringing: cancelling the timer id from an
 * alarm kills a countdown the user is watching and leaves the alarm's own notification behind.
 *
 * Cancelling an id that is not posted is a no-op, so a notification already gone by the time Stop
 * runs needs no special case here.
 */
object AlarmNotificationIds {

    /** The id TimerReceiver posts a finished timer under, and TimerManager clears. */
    const val TIMER_NOTIFICATION_ID = 999

    /** The id to cancel when the ringing screen stops or is snoozed. */
    fun cancelTarget(isTimer: Boolean, alarmId: Int, timerId: Int): Int =
        if (isTimer) timerId else alarmId
}
