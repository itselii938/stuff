package com.eli.calendar.data

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

class CalendarBootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            CalendarRepository(context).rescheduleUpcomingReminders()
        }
    }
}
