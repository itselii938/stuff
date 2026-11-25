package com.eli.sms

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.IBinder
import androidx.core.content.ContextCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

class HeadlessSmsSendService : Service() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent == null) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val parsed = SmsIntentParser.parseIntent(intent)
        val recipients: List<String>
        val body: String
        when (parsed) {
            is SmsNavTarget.Compose -> {
                recipients = parsed.recipients
                body = parsed.body
            }
            else -> {
                recipients = emptyList()
                body = ""
            }
        }

        if (recipients.isEmpty() || body.isBlank() ||
            ContextCompat.checkSelfPermission(this, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED
        ) {
            stopSelf(startId)
            return START_NOT_STICKY
        }

        val appContext = applicationContext
        serviceScope.launch {
            try {
                val localStore = SmsLocalStateStore(appContext)
                val repo = TelephonySmsRepository(appContext, localStore)
                val sender = SmsSender(appContext, repo)
                val subId = repo.getDefaultSmsSubscriptionId()
                if (repo.isDefaultSmsApp()) {
                    sender.sendSms(recipients, body, subId, existingThreadId = null)
                } else {
                    val smsMgr = SmsSender.getSmsManagerForSub(appContext, subId)
                    if (smsMgr != null) {
                        for (dest in recipients) {
                            val clean = SmsFormatting.stripPhoneFormatting(dest).ifBlank { dest }
                            val parts = smsMgr.divideMessage(body)
                            if (parts.size <= 1) {
                                smsMgr.sendTextMessage(clean, null, body, null, null)
                            } else {
                                smsMgr.sendMultipartTextMessage(clean, null, parts, null, null)
                            }
                        }
                    }
                }
            } finally {
                stopSelf(startId)
            }
        }

        return START_NOT_STICKY
    }

    override fun onDestroy() {
        super.onDestroy()
        serviceScope.cancel()
    }
}
