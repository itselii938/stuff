package com.eli.screentime.service

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.eli.screentime.MainActivity
import com.eli.screentime.R
import com.eli.screentime.data.db.TimeUtils
import java.util.concurrent.ConcurrentHashMap

class WarningNotifier(private val context: Context) {

    private val sentKeys = ConcurrentHashMap.newKeySet<String>()

    fun ensureChannels() {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val warningChannel = NotificationChannel(
            CHANNEL_WARNINGS,
            "App Limit Warnings",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Heads-up alerts 5 minutes and 1 minute before an app is blocked."
        }
        val goalChannel = NotificationChannel(
            CHANNEL_GOAL,
            "Daily Screen Time Goal",
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply {
            description = "Gentle alert when you pass your daily screen time goal."
        }
        nm.createNotificationChannel(warningChannel)
        nm.createNotificationChannel(goalChannel)
    }

    fun hasNotificationPermission(): Boolean {
        return ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.POST_NOTIFICATIONS
        ) == PackageManager.PERMISSION_GRANTED
    }

    fun notifyLimitWarning(
        dayKey: String,
        packageName: String,
        appLabel: String,
        minutesLeft: Int
    ) {
        if (!hasNotificationPermission()) return
        val dedupeKey = "$dayKey:$packageName:$minutesLeft"
        if (!sentKeys.add(dedupeKey)) return

        val title = if (minutesLeft == 1) {
            "1 minute left for $appLabel"
        } else {
            "$minutesLeft minutes left for $appLabel"
        }
        val body = "Wrap up, $appLabel pauses soon."

        val openIntent = PendingIntent.getActivity(
            context,
            packageName.hashCode(),
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_WARNINGS)
            .setSmallIcon(R.drawable.ic_stat_screentime)
            .setContentTitle(title)
            .setContentText(body)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        com.yilai.stuff.core.stuffPostBannerOrNotify(
            context = context,
            appId = "screentime",
            title = title,
            body = body
        ) {
            runCatching {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                    NotificationManagerCompat.from(context).notify(dedupeKey.hashCode(), notification)
                }
            }
        }
    }

    fun notifyDailyGoalReached(dayKey: String, totalMillis: Long, goalMinutes: Int) {
        if (!hasNotificationPermission() && !com.yilai.stuff.core.StuffForeground.isAnyStuffForeground(context)) return
        val dedupeKey = "goal:$dayKey"
        if (!sentKeys.add(dedupeKey)) return

        val goalTitle = "Daily screen time goal reached"
        val goalBody = "You've used ${TimeUtils.formatDuration(totalMillis)} today (goal: ${TimeUtils.formatMinutes(goalMinutes)})."

        val openIntent = PendingIntent.getActivity(
            context,
            9001,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_GOAL)
            .setSmallIcon(R.drawable.ic_stat_screentime)
            .setContentTitle(goalTitle)
            .setContentText(goalBody)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setAutoCancel(true)
            .setContentIntent(openIntent)
            .build()

        com.yilai.stuff.core.stuffPostBannerOrNotify(
            context = context,
            appId = "screentime",
            title = goalTitle,
            body = goalBody
        ) {
            runCatching {
                if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED) {
                    NotificationManagerCompat.from(context).notify(NOTIFICATION_ID_GOAL, notification)
                }
            }
        }
    }

    fun clearDayCacheIfNeeded(currentDayKey: String) {
        sentKeys.removeIf { !it.contains(currentDayKey) }
    }

    companion object {
        const val CHANNEL_WARNINGS = "limit_warnings"
        const val CHANNEL_GOAL = "daily_goal"
        private const val NOTIFICATION_ID_GOAL = 41001
    }
}
