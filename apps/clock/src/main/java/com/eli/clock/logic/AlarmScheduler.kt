package com.eli.clock.logic

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import com.eli.clock.data.Alarm
import java.util.Calendar

class AlarmScheduler(private val context: Context) {
    private val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager

    fun schedule(alarm: Alarm) {
        if (!alarm.isEnabled) return

        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("ALARM_ID", alarm.id)
            putExtra("ALARM_LABEL", alarm.label)
            putExtra("CHALLENGE_TYPE", alarm.challengeType)
            putExtra("SNOOZE_DURATION", alarm.snoozeDuration)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarm.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, alarm.hour)
            set(Calendar.MINUTE, alarm.minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)

            if (alarm.daysOfWeek.isEmpty()) {
                // One-time alarm
                if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            } else {
                // Repeating alarm
                val days = alarm.daysOfWeek.split(",").mapNotNull { it.trim().toIntOrNull() }
                if (days.isNotEmpty()) {
                    val currentDay = get(Calendar.DAY_OF_WEEK)
                    
                    // Find next day
                    var daysToAdd = 0
                    while (daysToAdd < 7) {
                        val checkDay = (currentDay + daysToAdd - 1) % 7 + 1
                        if (days.contains(checkDay)) {
                            if (daysToAdd == 0 && timeInMillis > System.currentTimeMillis()) {
                                break
                            } else if (daysToAdd > 0) {
                                break
                            }
                        }
                        daysToAdd++
                    }
                    if (daysToAdd == 0 && timeInMillis <= System.currentTimeMillis()) {
                        daysToAdd = 7
                        for (i in 1..7) {
                            val checkDay = (currentDay + i - 1) % 7 + 1
                            if (days.contains(checkDay)) {
                                daysToAdd = i
                                break
                            }
                        }
                    }
                    add(Calendar.DAY_OF_YEAR, daysToAdd)
                } else if (timeInMillis <= System.currentTimeMillis()) {
                    add(Calendar.DAY_OF_YEAR, 1)
                }
            }
        }

        scheduleExactOrFallback(calendar.timeInMillis, pendingIntent)
    }

    private fun scheduleExactOrFallback(triggerTimeMillis: Long, pendingIntent: PendingIntent) {
        val canExact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || alarmManager.canScheduleExactAlarms()
        if (canExact) {
            try {
                alarmManager.setExactAndAllowWhileIdle(
                    AlarmManager.RTC_WAKEUP,
                    triggerTimeMillis,
                    pendingIntent
                )
                return
            } catch (_: SecurityException) {
                // Fall back to inexact alarm when exact permission is denied at runtime.
            }
        }
        alarmManager.setAndAllowWhileIdle(
            AlarmManager.RTC_WAKEUP,
            triggerTimeMillis,
            pendingIntent
        )
    }

    fun cancel(alarm: Alarm) {
        val intent = Intent(context, AlarmReceiver::class.java)
        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarm.id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        alarmManager.cancel(pendingIntent)
    }

    fun snooze(alarmId: Int, label: String, challengeType: String, snoozeDuration: Int) {
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            putExtra("ALARM_ID", alarmId)
            putExtra("ALARM_LABEL", label)
            putExtra("CHALLENGE_TYPE", challengeType)
            putExtra("SNOOZE_DURATION", snoozeDuration)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            alarmId,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val triggerTime = System.currentTimeMillis() + (snoozeDuration * 60 * 1000L)

        scheduleExactOrFallback(triggerTime, pendingIntent)
    }
}
