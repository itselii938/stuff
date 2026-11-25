package com.eli.sms

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.telephony.SmsManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.io.File

class SmsSentReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent == null) return
        val action = intent.action ?: return
        val resultCode = resultCode
        val errorCode = intent.getIntExtra("errorCode", 0)

        val pendingResult = goAsync()
        val appContext = context.applicationContext

        CoroutineScope(Dispatchers.IO).launch {
            try {
                val localStore = SmsLocalStateStore(appContext)
                val repo = TelephonySmsRepository(appContext, localStore)

                when (action) {
                    SmsSender.ACTION_SMS_SENT -> {
                        val smsUriStr = intent.getStringExtra(SmsSender.EXTRA_SMS_URI) ?: return@launch
                        val smsId = intent.getLongExtra(SmsSender.EXTRA_SMS_ID, -1L)
                        val smsUri = Uri.parse(smsUriStr)
                        val completion = if (smsId > 0L) {
                            SmsSendPartTracker.recordPartResult(smsId, resultCode, errorCode)
                        } else {
                            (resultCode == Activity.RESULT_OK) to errorCode
                        }
                        if (completion != null) {
                            val (success, finalErr) = completion
                            repo.updateSmsSendResult(smsUri, success = success, errorCode = finalErr)
                        }
                    }

                    SmsSender.ACTION_MMS_SENT -> {
                        val mmsUriStr = intent.getStringExtra(SmsSender.EXTRA_MMS_URI)
                        val pduPath = intent.getStringExtra(SmsSender.EXTRA_PDU_FILE_PATH)
                        val pduContentUriStr = intent.getStringExtra(SmsSender.EXTRA_PDU_CONTENT_URI)
                        try {
                            if (!mmsUriStr.isNullOrBlank()) {
                                val respBytes = intent.getByteArrayExtra(SmsManager.EXTRA_MMS_DATA)
                                val sendConf = respBytes?.let { MmsPduCodec.parseSendConf(it).getOrNull() }
                                val isOk = resultCode == Activity.RESULT_OK &&
                                    (sendConf == null || sendConf.responseStatus == 0x80)
                                repo.updateMmsStatus(
                                    mmsUri = Uri.parse(mmsUriStr),
                                    isSent = isOk,
                                    responseStatus = sendConf?.responseStatus ?: if (isOk) 0x80 else resultCode,
                                    messageId = sendConf?.messageId
                                )
                            }
                        } finally {
                            pduPath?.let { runCatching { File(it).delete() } }
                            pduContentUriStr?.let { SmsSender.revokeMmsServicePermission(appContext, Uri.parse(it)) }
                        }
                    }

                    SmsSender.ACTION_MMS_DOWNLOADED -> {
                        val pduPath = intent.getStringExtra(SmsSender.EXTRA_PDU_FILE_PATH)
                        val pduContentUriStr = intent.getStringExtra(SmsSender.EXTRA_PDU_CONTENT_URI)
                        val fallbackThreadId = intent.getLongExtra(SmsSender.EXTRA_THREAD_ID, -1L)
                        val subId = intent.getIntExtra(SmsSender.EXTRA_SUB_ID, -1)
                        val fallbackFrom = intent.getStringExtra(SmsSender.EXTRA_FROM_ADDRESS) ?: "Unknown"
                        val contentLocation = intent.getStringExtra(SmsSender.EXTRA_CONTENT_LOCATION)
                        try {
                            val pduFile = pduPath?.let { File(it) }
                            val bytes = if (pduFile != null && pduFile.exists()) pduFile.readBytes() else ByteArray(0)

                            if (resultCode == Activity.RESULT_OK && bytes.isNotEmpty()) {
                                val conf = MmsPduCodec.parseRetrieveConf(bytes).getOrNull()
                                if (conf != null) {
                                    val sender = conf.from?.takeIf { it.isNotBlank() } ?: fallbackFrom
                                    val threadId = if (fallbackThreadId > 0L) {
                                        fallbackThreadId
                                    } else {
                                        repo.resolveOrCreateThreadId(listOf(sender)) ?: -1L
                                    }
                                    if (threadId > 0L) {
                                        val isBlocked = localStore.isBlocked(sender)
                                        val dateSec = if (conf.dateSeconds > 0L) {
                                            conf.dateSeconds
                                        } else {
                                            System.currentTimeMillis() / 1000L
                                        }
                                        repo.insertMms(
                                            isInbox = true,
                                            threadId = threadId,
                                            dateSeconds = dateSec,
                                            subject = conf.subject,
                                            fromAddress = sender,
                                            toAddresses = conf.to,
                                            parts = conf.parts,
                                            subId = subId,
                                            transactionId = conf.transactionId,
                                            messageId = conf.messageId,
                                            messageSize = bytes.size.toLong(),
                                            read = isBlocked,
                                            isFailed = false,
                                            contentLocation = contentLocation
                                        )
                                        if (!isBlocked) {
                                            val snippet = conf.parts
                                                .firstOrNull { it.contentType.startsWith("text/") && !it.text.isNullOrBlank() }
                                                ?.text
                                                ?: conf.subject
                                                ?: "MMS attachment"
                                            val contact = repo.lookupContactInfo(sender)
                                            SmsNotificationHelper.notifyIncomingMessage(
                                                context = appContext,
                                                threadId = threadId,
                                                senderAddress = sender,
                                                senderDisplayName = contact.displayName ?: sender,
                                                messageBody = snippet,
                                                timestampMs = dateSec * 1000L,
                                                subId = subId
                                            )
                                        }
                                    }
                                }
                            } else {
                                val threadId = if (fallbackThreadId > 0L) {
                                    fallbackThreadId
                                } else {
                                    repo.resolveOrCreateThreadId(listOf(fallbackFrom)) ?: -1L
                                }
                                if (threadId > 0L) {
                                    val failPart = MmsPartData(
                                        contentType = "text/plain",
                                        name = "error.txt",
                                        data = "MMS download failed".toByteArray(Charsets.UTF_8),
                                        text = "MMS download failed"
                                    )
                                    repo.insertMms(
                                        isInbox = true,
                                        threadId = threadId,
                                        dateSeconds = System.currentTimeMillis() / 1000L,
                                        subject = null,
                                        fromAddress = fallbackFrom,
                                        toAddresses = emptyList(),
                                        parts = listOf(failPart),
                                        subId = subId,
                                        transactionId = null,
                                        messageId = null,
                                        messageSize = 0L,
                                        read = false,
                                        isFailed = true,
                                        contentLocation = contentLocation
                                    )
                                }
                            }
                        } finally {
                            pduPath?.let { runCatching { File(it).delete() } }
                            pduContentUriStr?.let { SmsSender.revokeMmsServicePermission(appContext, Uri.parse(it)) }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
