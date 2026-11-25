package com.eli.sms

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Telephony
import android.telephony.SubscriptionManager
import androidx.core.content.FileProvider
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File
import java.util.UUID

class MmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Telephony.Sms.Intents.WAP_PUSH_DELIVER_ACTION) return
        if (intent.type != "application/vnd.wap.mms-message") return

        val pduData = intent.getByteArrayExtra("data") ?: return
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val subId = intent.getIntExtra(
            SubscriptionManager.EXTRA_SUBSCRIPTION_INDEX,
            SubscriptionManager.INVALID_SUBSCRIPTION_ID
        )

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val notifInd = MmsPduCodec.parseNotificationInd(pduData).getOrNull() ?: return@launch
                val localStore = SmsLocalStateStore(appContext)
                val repo = TelephonySmsRepository(appContext, localStore)
                if (!repo.isDefaultSmsApp()) return@launch

                val fromAddr = notifInd.from?.takeIf { it.isNotBlank() } ?: "Unknown"
                val threadId = repo.resolveOrCreateThreadId(listOf(fromAddr)) ?: -1L
                val smsManager = SmsSender.getSmsManagerForSub(appContext, subId) ?: return@launch

                val pduDir = File(appContext.cacheDir, "mms_pdu").apply { mkdirs() }
                val dlId = UUID.randomUUID().toString().replace("-", "").take(12)
                val pduFile = File(pduDir, "dl_$dlId.pdu")
                val contentUri = FileProvider.getUriForFile(
                    appContext,
                    "${appContext.packageName}.fileprovider",
                    pduFile
                )
                SmsSender.grantMmsServicePermission(appContext, contentUri, write = true)

                val downloadedIntent = Intent(appContext, SmsSentReceiver::class.java).apply {
                    action = SmsSender.ACTION_MMS_DOWNLOADED
                    data = Uri.parse("stuff-sms://mms-dl/$dlId")
                    putExtra(SmsSender.EXTRA_PDU_FILE_PATH, pduFile.absolutePath)
                    putExtra(SmsSender.EXTRA_PDU_CONTENT_URI, contentUri.toString())
                    putExtra(SmsSender.EXTRA_THREAD_ID, threadId)
                    putExtra(SmsSender.EXTRA_SUB_ID, subId)
                    putExtra(SmsSender.EXTRA_FROM_ADDRESS, fromAddr)
                    putExtra(SmsSender.EXTRA_CONTENT_LOCATION, notifInd.contentLocation)
                }
                val downloadedPi = PendingIntent.getBroadcast(
                    appContext,
                    SmsSender.nextRequestCode(),
                    downloadedIntent,
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )

                smsManager.downloadMultimediaMessage(
                    appContext,
                    notifInd.contentLocation,
                    contentUri,
                    null,
                    downloadedPi
                )
            } finally {
                pendingResult.finish()
            }
        }
    }
}
