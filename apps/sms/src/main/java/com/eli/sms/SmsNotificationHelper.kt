package com.eli.sms

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.app.NotificationCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat

object SmsNotificationHelper {

    const val CHANNEL_ID = "sms_messages"
    const val CHANNEL_NAME = "Messages"
    const val KEY_TEXT_REPLY = "key_sms_text_reply"

    const val ACTION_INLINE_REPLY = "com.eli.sms.action.INLINE_REPLY"
    const val ACTION_MARK_READ = "com.eli.sms.action.MARK_READ"

    const val EXTRA_THREAD_ID = SmsIntentParser.EXTRA_THREAD_ID
    const val EXTRA_ADDRESS = SmsIntentParser.EXTRA_ADDRESS
    const val EXTRA_SUB_ID = "sub_id"

    fun ensureChannel(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        val existing = nm.getNotificationChannel(CHANNEL_ID)
        if (existing == null) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                CHANNEL_NAME,
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Incoming SMS and MMS notifications"
                enableVibration(true)
            }
            nm.createNotificationChannel(channel)
        }
    }

    fun notifyIncomingMessage(
        context: Context,
        threadId: Long,
        senderAddress: String,
        senderDisplayName: String,
        messageBody: String,
        timestampMs: Long,
        subId: Int
    ) {
        if (ActiveThreadTracker.activeThreadId.value == threadId) {
            return
        }
        val settings = SmsLocalStateStore(context).getSettings()
        if (!settings.notificationsEnabled) {
            return
        }
        val displayBody = if (settings.showNotificationPreview) messageBody else "New message"
        // Live capsule with inline reply, shown in the live deck regardless of foreground state.
        com.yilai.stuff.core.StuffLiveCapsuleStore.upsert(
            context,
            com.yilai.stuff.core.StuffLiveCapsule(
                id = "sms_$threadId",
                appId = "sms",
                priority = 90,
                title = senderDisplayName.ifBlank { senderAddress },
                subtitle = displayBody,
                iconKey = "message",
                accentArgb = 0xFF4F8BFF,
                actions = listOf(
                    com.yilai.stuff.core.StuffCapsuleAction(
                        id = "reply",
                        label = "Reply",
                        iconKey = "reply",
                        receiverClass = SmsActionReceiver::class.java.name,
                        action = ACTION_INLINE_REPLY,
                        inputLabel = "Reply",
                        inputExtraKey = KEY_TEXT_REPLY,
                        extras = mapOf(
                            EXTRA_THREAD_ID to threadId.toString(),
                            EXTRA_ADDRESS to senderAddress,
                            EXTRA_SUB_ID to subId.toString()
                        ),
                        removesCapsule = true
                    ),
                    com.yilai.stuff.core.StuffCapsuleAction(
                        id = "read",
                        label = "Mark read",
                        iconKey = "check",
                        receiverClass = SmsActionReceiver::class.java.name,
                        action = ACTION_MARK_READ,
                        extras = mapOf(EXTRA_THREAD_ID to threadId.toString()),
                        removesCapsule = true
                    )
                )
            )
        )
        if (com.yilai.stuff.core.StuffForeground.isAnyStuffForeground(context)) {
            val extras = android.os.Bundle().apply {
                putLong(EXTRA_THREAD_ID, threadId)
                putString(EXTRA_ADDRESS, senderAddress)
            }
            com.yilai.stuff.core.StuffBanners.postAcrossProcesses(
                context = context,
                appId = "sms",
                title = senderDisplayName.ifBlank { senderAddress },
                body = displayBody,
                deepLinkAction = Intent.ACTION_VIEW,
                deepLinkData = "stuff-sms://thread/$threadId",
                deepLinkExtras = extras
            )
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        ensureChannel(context)
        val nm = context.getSystemService(NotificationManager::class.java) ?: return

        val notifId = threadIdToNotificationId(threadId)

        val tapIntent = Intent(context, MainActivity::class.java).apply {
            action = Intent.ACTION_VIEW
            data = Uri.parse("stuff-sms://thread/$threadId")
            putExtra(EXTRA_THREAD_ID, threadId)
            putExtra(EXTRA_ADDRESS, senderAddress)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val tapPendingIntent = PendingIntent.getActivity(
            context,
            notifId,
            tapIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val remoteInput = RemoteInput.Builder(KEY_TEXT_REPLY)
            .setLabel("Reply")
            .build()
        val replyIntent = Intent(context, SmsActionReceiver::class.java).apply {
            action = ACTION_INLINE_REPLY
            data = Uri.parse("stuff-sms://reply/$threadId")
            putExtra(EXTRA_THREAD_ID, threadId)
            putExtra(EXTRA_ADDRESS, senderAddress)
            putExtra(EXTRA_SUB_ID, subId)
        }
        val replyPendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 10_000,
            replyIntent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val replyAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_send,
            "Reply",
            replyPendingIntent
        ).addRemoteInput(remoteInput).build()

        val markReadIntent = Intent(context, SmsActionReceiver::class.java).apply {
            action = ACTION_MARK_READ
            data = Uri.parse("stuff-sms://read/$threadId")
            putExtra(EXTRA_THREAD_ID, threadId)
        }
        val markReadPendingIntent = PendingIntent.getBroadcast(
            context,
            notifId + 20_000,
            markReadIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val markReadAction = NotificationCompat.Action.Builder(
            android.R.drawable.ic_menu_view,
            "Mark Read",
            markReadPendingIntent
        ).build()

        val mePerson = Person.Builder().setName("Me").build()
        val senderPerson = Person.Builder()
            .setName(senderDisplayName.ifBlank { senderAddress })
            .setKey(senderAddress)
            .build()

        val style = NotificationCompat.MessagingStyle(mePerson)
            .addMessage(displayBody, timestampMs, senderPerson)

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.sym_action_chat)
            .setContentTitle(senderDisplayName.ifBlank { senderAddress })
            .setContentText(displayBody)
            .setStyle(style)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(tapPendingIntent)
            .addAction(replyAction)
            .addAction(markReadAction)
            .build()

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            == PackageManager.PERMISSION_GRANTED
        ) {
            nm.notify(notifId, notification)
        }
    }

    fun cancelThreadNotification(context: Context, threadId: Long) {
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.cancel(threadIdToNotificationId(threadId))
        com.yilai.stuff.core.StuffLiveCapsuleStore.remove(context, "sms_$threadId")
    }

    private fun threadIdToNotificationId(threadId: Long): Int =
        ((threadId xor (threadId ushr 32)).toInt() and 0x0FFF_FFFF).coerceAtLeast(1)
}
