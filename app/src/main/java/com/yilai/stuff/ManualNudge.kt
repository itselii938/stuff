package com.yilai.stuff

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import com.yilai.minios.StuffSettingsActivity

/**
 * On the very first launch, wait five seconds and point at the manual once.
 * One shot, remembered in a pref, so it never becomes nagging.
 */
internal object ManualNudge {

    private const val PREFS = "stuff_manual_nudge"
    private const val KEY_SHOWN = "shown"
    private const val CHANNEL_ID = "stuff_manual"
    private const val NOTIFICATION_ID = 1201
    private const val DELAY_MS = 5_000L

    fun scheduleFirstRun(context: Context) {
        val app = context.applicationContext
        val prefs = app.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SHOWN, false)) return
        Handler(Looper.getMainLooper()).postDelayed({ post(app) }, DELAY_MS)
    }

    private fun post(context: Context) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        if (prefs.getBoolean(KEY_SHOWN, false)) return
        if (!com.yilai.stuff.core.StuffHubPrefs.stateFlow.value.onboardingDone) return
        if (android.os.Build.VERSION.SDK_INT >= 33 &&
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) != android.content.pm.PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        runCatching {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(
                    NotificationChannel(
                        CHANNEL_ID,
                        "Stuff manual",
                        NotificationManager.IMPORTANCE_DEFAULT
                    ).apply { description = "The one-time pointer at the Stuff manual" }
                )
            }
            val intent = Intent(context, StuffSettingsActivity::class.java).apply {
                putExtra(StuffSettingsActivity.EXTRA_INITIAL_SECTION, "ABOUT")
                putExtra(StuffSettingsActivity.EXTRA_OPEN_MANUAL, true)
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            val pending = PendingIntent.getActivity(
                context,
                NOTIFICATION_ID,
                intent,
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            val notification = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("The Stuff manual")
                .setContentText("Everything Stuff can do, in one place.")
                .setContentIntent(pending)
                .setAutoCancel(true)
                .build()
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
            prefs.edit().putBoolean(KEY_SHOWN, true).apply()
        }
    }
}
