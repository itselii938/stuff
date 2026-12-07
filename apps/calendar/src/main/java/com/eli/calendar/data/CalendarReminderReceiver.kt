package com.eli.calendar.data

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.eli.calendar.MainActivity

class CalendarReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val title = intent.getStringExtra(EXTRA_TITLE)?.takeIf { it.isNotBlank() } ?: "Upcoming Event"
        val timeLabel = intent.getStringExtra(EXTRA_TIME).orEmpty()
        val eventId = intent.getStringExtra(EXTRA_EVENT_ID) ?: title
        val body = if (timeLabel.isNotBlank()) timeLabel else "Scheduled reminder"

        val extras = android.os.Bundle().apply {
            putString(EXTRA_EVENT_ID, eventId)
        }
        com.yilai.stuff.core.stuffPostBannerOrNotify(
            context = context,
            appId = "calendar",
            title = title,
            body = body,
            deepLinkExtras = extras
        ) {
            val nm = context.getSystemService(NotificationManager::class.java) ?: return@stuffPostBannerOrNotify
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Calendar Reminders",
                NotificationManager.IMPORTANCE_HIGH
            )
            nm.createNotificationChannel(channel)

            if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                != PackageManager.PERMISSION_GRANTED
            ) {
                return@stuffPostBannerOrNotify
            }

            val tapIntent = Intent(context, MainActivity::class.java).apply {
                putExtra(EXTRA_EVENT_ID, eventId)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val tapPi = android.app.PendingIntent.getActivity(
                context,
                eventId.hashCode(),
                tapIntent,
                android.app.PendingIntent.FLAG_IMMUTABLE or android.app.PendingIntent.FLAG_UPDATE_CURRENT
            )

            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_my_calendar)
                .setContentTitle(title)
                .setContentText(body)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setContentIntent(tapPi)
                .setAutoCancel(true)
                .build()

            NotificationManagerCompat.from(context).notify(eventId.hashCode(), notification)
        }
    }

    companion object {
        const val CHANNEL_ID = "stuff_calendar_reminders"
        const val EXTRA_EVENT_ID = "event_id"
        const val EXTRA_TITLE = "title"
        const val EXTRA_TIME = "time"
    }
}
