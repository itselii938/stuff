package com.yilai.stuff.core

import android.app.Notification
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification

class StuffNotificationListenerService : NotificationListenerService() {

    private val actionReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                StuffNotificationStore.ACTION_CANCEL_EXTERNAL_NOTIF -> {
                    val key = intent.getStringExtra(StuffNotificationStore.EXTRA_KEY) ?: return
                    runCatching { cancelNotification(key) }
                }
                StuffNotificationStore.ACTION_CLEAR_EXTERNAL_NOTIFS -> {
                    runCatching { cancelAllNotifications() }
                }
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        val filter = IntentFilter().apply {
            addAction(StuffNotificationStore.ACTION_CANCEL_EXTERNAL_NOTIF)
            addAction(StuffNotificationStore.ACTION_CLEAR_EXTERNAL_NOTIFS)
        }
        runCatching {
            registerReceiver(actionReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        }
    }

    override fun onDestroy() {
        runCatching { unregisterReceiver(actionReceiver) }
        super.onDestroy()
    }

    override fun onListenerConnected() {
        super.onListenerConnected()
        syncActiveNotifications()
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        syncActiveNotifications()
    }

    override fun onNotificationRemoved(sbn: StatusBarNotification?) {
        syncActiveNotifications()
    }

    private fun syncActiveNotifications() {
        val active = runCatching { activeNotifications }.getOrNull() ?: return
        val pm = packageManager
        val items = active.mapNotNull { sbn ->
            if (sbn.packageName == packageName) return@mapNotNull null
            val notif = sbn.notification ?: return@mapNotNull null
            if ((notif.flags and Notification.FLAG_GROUP_SUMMARY) != 0) return@mapNotNull null
            val extras = notif.extras
            val title = extras?.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
            val body = (extras?.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras?.getCharSequence(Notification.EXTRA_TEXT))?.toString().orEmpty()
            if (title.isBlank() && body.isBlank()) return@mapNotNull null
            val appName = runCatching {
                val ai = pm.getApplicationInfo(sbn.packageName, 0)
                pm.getApplicationLabel(ai).toString()
            }.getOrDefault(sbn.packageName)

            StuffNotificationItem(
                id = sbn.key,
                sourcePackage = sbn.packageName,
                appId = "",
                appName = appName,
                title = title,
                body = body,
                timestampMs = sbn.postTime,
                isExternal = true
            )
        }
        StuffNotificationStore.replaceExternalNotifications(this, items)
    }
}
