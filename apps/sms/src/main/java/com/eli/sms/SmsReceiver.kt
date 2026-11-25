package com.eli.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import android.telephony.SubscriptionManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class SmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Telephony.Sms.Intents.SMS_DELIVER_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val subId = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            SubscriptionManager.INVALID_SUBSCRIPTION_ID
        )

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val localStore = SmsLocalStateStore(appContext)
                val repo = TelephonySmsRepository(appContext, localStore)

                // Group multipart PDUs by originating address preserving arrival order
                val grouped = LinkedHashMap<String, MutableList<Pair<String?, Long>>>()
                for (sms in messages) {
                    val sender = sms.displayOriginatingAddress ?: sms.originatingAddress ?: ""
                    if (sender.isBlank()) continue
                    val list = grouped.getOrPut(sender) { mutableListOf() }
                    list.add((sms.displayMessageBody ?: sms.messageBody) to sms.timestampMillis)
                }

                for ((sender, parts) in grouped) {
                    val fullBody = SmsFormatting.concatMultipartBodies(parts.map { it.first })
                    val timestampMs = parts.firstOrNull()?.second?.takeIf { it > 0L }
                        ?: System.currentTimeMillis()
                    val isBlocked = localStore.isBlocked(sender)

                    val inserted = repo.insertIncomingSms(
                        address = sender,
                        body = fullBody,
                        timestampMs = timestampMs,
                        subId = subId,
                        read = isBlocked
                    )

                    inserted.onSuccess { (_, threadId) ->
                        if (!isBlocked && !localStore.isMuted(threadId)) {
                            val contact = repo.lookupContactInfo(sender)
                            SmsNotificationHelper.notifyIncomingMessage(
                                context = appContext,
                                threadId = threadId,
                                senderAddress = sender,
                                senderDisplayName = contact.displayName ?: sender,
                                messageBody = fullBody,
                                timestampMs = timestampMs,
                                subId = subId
                            )
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
