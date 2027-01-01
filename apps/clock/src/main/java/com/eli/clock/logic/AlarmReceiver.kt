package com.eli.clock.logic

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.eli.clock.R
import com.eli.clock.data.AlarmDatabase
import com.eli.clock.data.AlarmRepository
import com.eli.clock.ui.alarm.AlarmActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> rescheduleAlarms(context)
            else -> {
                val alarmId = intent.getIntExtra("ALARM_ID", -1)
                val label = intent.getStringExtra("ALARM_LABEL") ?: "Alarm"
                val challengeType = intent.getStringExtra("CHALLENGE_TYPE") ?: "NONE"
                val snoozeDuration = intent.getIntExtra("SNOOZE_DURATION", 5)
                showNotification(context, alarmId, label, challengeType, snoozeDuration)
            }
        }
    }

    private fun rescheduleAlarms(context: Context) {
        val database = AlarmDatabase.getDatabase(context)
        val repository = AlarmRepository(database.alarmDao())
        val scheduler = AlarmScheduler(context)

        CoroutineScope(Dispatchers.IO).launch {
            val alarms = repository.allAlarms.first()
            alarms.filter { it.isEnabled }.forEach {
                scheduler.schedule(it)
            }
        }
    }

    private fun showNotification(context: Context, alarmId: Int, label: String, challengeType: String, snoozeDuration: Int) {
        val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channelId = "alarm_channel"

        val channel = NotificationChannel(channelId, "Alarms", NotificationManager.IMPORTANCE_HIGH)
        notificationManager.createNotificationChannel(channel)

        val fullScreenIntent = Intent(context, AlarmActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            putExtra("ALARM_ID", alarmId)
            putExtra("ALARM_LABEL", label)
            putExtra("CHALLENGE_TYPE", challengeType)
            putExtra("SNOOZE_DURATION", snoozeDuration)
        }
        val fullScreenPendingIntent = PendingIntent.getActivity(
            context,
            alarmId,
            fullScreenIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, channelId)
            .setSmallIcon(R.drawable.ic_miniapp_clock_foreground)
            .setContentTitle("Alarm")
            .setContentText(label)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setFullScreenIntent(fullScreenPendingIntent, true)
            .setAutoCancel(true)
            .build()

        val canPostNotifications = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (canPostNotifications) {
            notificationManager.notify(alarmId, notification)
        }

        context.startActivity(fullScreenIntent)
    }
}
