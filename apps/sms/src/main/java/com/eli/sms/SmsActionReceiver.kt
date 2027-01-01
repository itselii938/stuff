package com.eli.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.RemoteInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val action = intent.action ?: return
        // Capsule actions deliver extras as strings; system RemoteInput uses typed extras.
        val threadId = intent.getLongExtra(
            SmsNotificationHelper.EXTRA_THREAD_ID,
            intent.getStringExtra(SmsNotificationHelper.EXTRA_THREAD_ID)?.toLongOrNull() ?: -1L
        )
        if (threadId <= 0L) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val localStore = SmsLocalStateStore(appContext)
                val repo = TelephonySmsRepository(appContext, localStore)

                when (action) {
                    SmsNotificationHelper.ACTION_MARK_READ -> {
                        repo.markThreadRead(threadId, read = true)
                        SmsNotificationHelper.cancelThreadNotification(appContext, threadId)
                    }

                    SmsNotificationHelper.ACTION_INLINE_REPLY -> {
                        val replyText = (
                            RemoteInput.getResultsFromIntent(intent)
                                ?.getCharSequence(SmsNotificationHelper.KEY_TEXT_REPLY)
                                ?.toString()
                                ?: intent.getStringExtra(SmsNotificationHelper.KEY_TEXT_REPLY)
                            )?.trim()
                        val address = intent.getStringExtra(SmsNotificationHelper.EXTRA_ADDRESS)
                        val subId = intent.getIntExtra(
                            SmsNotificationHelper.EXTRA_SUB_ID,
                            intent.getStringExtra(SmsNotificationHelper.EXTRA_SUB_ID)?.toIntOrNull() ?: -1
                        )

                        if (!replyText.isNullOrBlank() && !address.isNullOrBlank()) {
                            val sender = SmsSender(appContext, repo)
                            val res = sender.sendSms(
                                recipients = listOf(address),
                                body = replyText,
                                subId = subId,
                                existingThreadId = threadId
                            )
                            if (res.isSuccess) {
                                repo.markThreadRead(threadId, read = true)
                                SmsNotificationHelper.cancelThreadNotification(appContext, threadId)
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
