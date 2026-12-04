package com.yilai.stuff.core

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.util.Calendar

object StuffAutoUpdateScheduler {
    const val ACTION_AUTO_UPDATE_CHECK = "com.yilai.stuff.ACTION_AUTO_UPDATE_CHECK"
    private const val CHANNEL_ID = "stuff_auto_updates"
    private const val NOTIF_ID = 44019
    private const val REQ_CODE = 44019

    fun scheduleNextCheck(context: Context) {
        val am = context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val pi = PendingIntent.getBroadcast(
            context,
            REQ_CODE,
            Intent(context, StuffAutoUpdateReceiver::class.java).setAction(ACTION_AUTO_UPDATE_CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val mode = StuffHubPrefs.refresh(context).autoUpdateMode
        if (mode == StuffAutoUpdateMode.OFF) {
            am.cancel(pi)
            return
        }
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, 23)
            set(Calendar.MINUTE, 59)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis() + 5_000L) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        runCatching {
            am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, cal.timeInMillis, pi)
        }
    }

    internal fun postUpdateNotification(context: Context, title: String, body: String) {
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "Software updates", NotificationManager.IMPORTANCE_DEFAULT)
            )
        }
        val openIntent = Intent().apply {
            component = ComponentName(context.packageName, "com.eli.launcher.StuffSettingsActivity")
            putExtra("com.eli.launcher.EXTRA_INITIAL_SECTION", "UPDATES")
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        }
        val pi = PendingIntent.getActivity(
            context,
            REQ_CODE + 1,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .setContentIntent(pi)
            .build()
        runCatching { nm.notify(NOTIF_ID, notif) }
    }
}

class StuffAutoUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action == Intent.ACTION_BOOT_COMPLETED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED
        ) {
            StuffAutoUpdateScheduler.scheduleNextCheck(context)
            return
        }
        if (action != StuffAutoUpdateScheduler.ACTION_AUTO_UPDATE_CHECK) return

        StuffAutoUpdateScheduler.scheduleNextCheck(context)
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val mode = StuffHubPrefs.refresh(context).autoUpdateMode
                if (mode == StuffAutoUpdateMode.OFF) return@launch

                val release = StuffOtaUpdater.checkForUpdate(context).getOrNull() ?: return@launch
                val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                val caps = cm?.getNetworkCapabilities(cm.activeNetwork)
                val onWifi = caps?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) == true

                when {
                    mode == StuffAutoUpdateMode.WIFI_ONLY && !onWifi -> {
                        StuffAutoUpdateScheduler.postUpdateNotification(
                            context = context,
                            title = "Update available to download",
                            body = "Stuff ${release.versionName} is available. Connect to Wi-Fi to download it."
                        )
                    }
                    mode == StuffAutoUpdateMode.ALWAYS || (mode == StuffAutoUpdateMode.WIFI_ONLY && onWifi) -> {
                        val dl = StuffOtaUpdater.downloadOnly(context, release)
                        if (dl.isSuccess) {
                            StuffAutoUpdateScheduler.postUpdateNotification(
                                context = context,
                                title = "Update ready to install",
                                body = "Stuff ${release.versionName} has been downloaded and is ready to install."
                            )
                        }
                    }
                }
            } finally {
                pending.finish()
            }
        }
    }
}
