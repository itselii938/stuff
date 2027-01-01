package com.eli.sms

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Telephony
import android.telephony.SmsManager
import android.telephony.SubscriptionManager
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicInteger

interface SmsGateway {
    suspend fun sendSms(
        recipients: List<String>,
        body: String,
        subId: Int,
        existingThreadId: Long?
    ): Result<Long>

    suspend fun sendMms(
        recipients: List<String>,
        body: String,
        attachments: List<DraftAttachment>,
        subId: Int,
        existingThreadId: Long?
    ): Result<Long>

    suspend fun retryMessage(message: SmsMmsMessage): Result<Unit>
}

object SmsSendPartTracker {
    data class State(
        val totalParts: Int,
        var remainingParts: Int,
        var firstErrorCode: Int = 0,
        var anyFailed: Boolean = false
    )

    private val map = ConcurrentHashMap<Long, State>()

    fun register(msgId: Long, totalParts: Int) {
        map[msgId] = State(totalParts = totalParts, remainingParts = totalParts)
    }

    /**
     * Returns null while more parts are still pending; returns Pair(allSucceeded, errorCode) when complete.
     */
    fun recordPartResult(msgId: Long, resultCode: Int, errorCode: Int): Pair<Boolean, Int>? {
        val state = map[msgId] ?: return (resultCode == Activity.RESULT_OK) to errorCode
        synchronized(state) {
            if (resultCode != Activity.RESULT_OK) {
                state.anyFailed = true
                if (state.firstErrorCode == 0) {
                    state.firstErrorCode = if (errorCode != 0) errorCode else resultCode
                }
            }
            state.remainingParts -= 1
            if (state.remainingParts <= 0) {
                map.remove(msgId)
                return (!state.anyFailed) to state.firstErrorCode
            }
            return null
        }
    }
}

class SmsSender(
    private val context: Context,
    private val repository: SmsRepository
) : SmsGateway {

    companion object {
        const val ACTION_SMS_SENT = "com.eli.sms.action.SMS_SENT"
        const val ACTION_MMS_SENT = "com.eli.sms.action.MMS_SENT"
        const val ACTION_MMS_DOWNLOADED = "com.eli.sms.action.MMS_DOWNLOADED"

        const val EXTRA_SMS_URI = "extra_sms_uri"
        const val EXTRA_SMS_ID = "extra_sms_id"
        const val EXTRA_MMS_URI = "extra_mms_uri"
        const val EXTRA_PDU_FILE_PATH = "extra_pdu_file_path"
        const val EXTRA_PDU_CONTENT_URI = "extra_pdu_content_uri"
        const val EXTRA_THREAD_ID = "extra_thread_id"
        const val EXTRA_SUB_ID = "extra_sub_id"
        const val EXTRA_FROM_ADDRESS = "extra_from_address"
        const val EXTRA_CONTENT_LOCATION = "extra_content_location"

        private val requestCodeGen = AtomicInteger(1000)

        fun nextRequestCode(): Int = requestCodeGen.incrementAndGet() and 0x7FFF_FFFF

        fun getSmsManagerForSub(context: Context, subId: Int): SmsManager? {
            val base = context.getSystemService(SmsManager::class.java) ?: return null
            return if (subId >= 0) {
                runCatching { base.createForSubscriptionId(subId) }.getOrDefault(base)
            } else {
                val defaultSub = runCatching { SubscriptionManager.getDefaultSmsSubscriptionId() }
                    .getOrDefault(SubscriptionManager.INVALID_SUBSCRIPTION_ID)
                if (defaultSub >= 0) {
                    runCatching { base.createForSubscriptionId(defaultSub) }.getOrDefault(base)
                } else {
                    base
                }
            }
        }

        fun grantMmsServicePermission(context: Context, uri: Uri, write: Boolean) {
            val flags = if (write) {
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            } else {
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            }
            listOf("com.android.mms.service", "com.android.phone").forEach { pkg ->
                runCatching { context.grantUriPermission(pkg, uri, flags) }
            }
        }

        fun revokeMmsServicePermission(context: Context, uri: Uri) {
            runCatching {
                context.revokeUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
        }
    }

    override suspend fun sendSms(
        recipients: List<String>,
        body: String,
        subId: Int,
        existingThreadId: Long?
    ): Result<Long> = withContext(Dispatchers.IO) {
        val cleanRecipients = recipients.map { it.trim() }.filter { it.isNotEmpty() }
        val validation = SmsStateLogic.validateOutgoingMessage(cleanRecipients, body, hasAttachments = false)
        if (validation.isFailure) return@withContext Result.failure(validation.exceptionOrNull()!!)

        val roleCheck = SmsStateLogic.requireDefaultSmsRole(repository.isDefaultSmsApp(), "send SMS")
        if (roleCheck.isFailure) return@withContext Result.failure(roleCheck.exceptionOrNull()!!)

        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return@withContext Result.failure(SecurityException("SEND_SMS permission is required."))
        }

        if (!context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY_MESSAGING) &&
            !context.packageManager.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        ) {
            return@withContext Result.failure(UnsupportedOperationException("SMS messaging is unavailable on this device."))
        }

        val smsManager = getSmsManagerForSub(context, subId)
            ?: return@withContext Result.failure(IllegalStateException("SmsManager unavailable."))

        val threadId = existingThreadId ?: repository.resolveOrCreateThreadId(cleanRecipients)
            ?: return@withContext Result.failure(IllegalStateException("Unable to resolve thread ID."))

        var lastError: Throwable? = null
        var sentCount = 0
        for (recipient in cleanRecipients) {
            val dest = SmsFormatting.stripPhoneFormatting(recipient).ifBlank { recipient }
            val inserted = repository.insertOutgoingSms(
                address = dest,
                body = body,
                subId = subId,
                threadId = threadId,
                asSent = false
            )
            if (inserted.isFailure) {
                lastError = inserted.exceptionOrNull()
                continue
            }
            val (smsUri, _) = inserted.getOrThrow()
            val msgId = ContentUris.parseId(smsUri)

            runCatching {
                val parts = smsManager.divideMessage(body)
                val partCount = parts.size.coerceAtLeast(1)
                SmsSendPartTracker.register(msgId, partCount)

                if (partCount <= 1) {
                    val sentPi = buildSmsSentPendingIntent(smsUri, msgId, partIndex = 0, threadId = threadId)
                    smsManager.sendTextMessage(dest, null, body, sentPi, null)
                } else {
                    val sentIntents = ArrayList<PendingIntent>(partCount)
                    for (idx in 0 until partCount) {
                        sentIntents.add(buildSmsSentPendingIntent(smsUri, msgId, partIndex = idx, threadId = threadId))
                    }
                    smsManager.sendMultipartTextMessage(dest, null, parts, sentIntents, null)
                }
            }.onSuccess {
                sentCount++
            }.onFailure { err ->
                lastError = err
                repository.updateSmsSendResult(smsUri, success = false, errorCode = -1)
            }
        }

        val err = lastError
        if (sentCount == 0 && err != null) {
            Result.failure(err)
        } else {
            Result.success(threadId)
        }
    }

    override suspend fun sendMms(
        recipients: List<String>,
        body: String,
        attachments: List<DraftAttachment>,
        subId: Int,
        existingThreadId: Long?
    ): Result<Long> = withContext(Dispatchers.IO) {
        val cleanRecipients = recipients.map { it.trim() }.filter { it.isNotEmpty() }
        val validation = SmsStateLogic.validateOutgoingMessage(
            cleanRecipients,
            body,
            hasAttachments = attachments.isNotEmpty()
        )
        if (validation.isFailure) return@withContext Result.failure(validation.exceptionOrNull()!!)

        val roleCheck = SmsStateLogic.requireDefaultSmsRole(repository.isDefaultSmsApp(), "send MMS")
        if (roleCheck.isFailure) return@withContext Result.failure(roleCheck.exceptionOrNull()!!)

        val smsManager = getSmsManagerForSub(context, subId)
            ?: return@withContext Result.failure(IllegalStateException("SmsManager unavailable."))

        val threadId = existingThreadId ?: repository.resolveOrCreateThreadId(cleanRecipients)
            ?: return@withContext Result.failure(IllegalStateException("Unable to resolve thread ID."))

        val carrierValues = runCatching { smsManager.carrierConfigValues }.getOrNull()
        val maxMessageSize = carrierValues?.getInt(
            SmsManager.MMS_CONFIG_MAX_MESSAGE_SIZE,
            300 * 1024
        )?.coerceAtLeast(100 * 1024) ?: (300 * 1024)

        val parts = mutableListOf<MmsPartData>()
        if (body.isNotBlank()) {
            parts.add(
                MmsPartData(
                    contentType = "text/plain",
                    name = "body.txt",
                    fileName = "body.txt",
                    contentId = "<text_0>",
                    contentLocation = "body.txt",
                    charsetMibEnum = MmsPduCodec.CHARSET_UTF8,
                    data = body.toByteArray(Charsets.UTF_8),
                    text = body
                )
            )
        }

        val attachmentBudgetTotal = (maxMessageSize - 8192).coerceAtLeast(32 * 1024)
        val perAttachmentBudget = attachmentBudgetTotal / attachments.size.coerceAtLeast(1)

        for ((idx, att) in attachments.withIndex()) {
            val loaded = loadAndOptimizeAttachment(att, perAttachmentBudget, idx)
            if (loaded.isFailure) {
                return@withContext Result.failure(loaded.exceptionOrNull()!!)
            }
            parts.add(loaded.getOrThrow())
        }

        val txId = "T${UUID.randomUUID().toString().replace("-", "").take(16)}"
        val nowSec = System.currentTimeMillis() / 1000L

        val encodedResult = MmsPduCodec.encodeSendReq(
            MmsSendReqInput(
                transactionId = txId,
                dateSeconds = nowSec,
                to = cleanRecipients,
                parts = parts,
                useRelatedWithSmil = true
            )
        )
        if (encodedResult.isFailure) {
            return@withContext Result.failure(encodedResult.exceptionOrNull()!!)
        }
        val pduBytes = encodedResult.getOrThrow()
        if (pduBytes.size > maxMessageSize) {
            return@withContext Result.failure(
                IllegalArgumentException("MMS exceeds carrier limit (${SmsFormatting.formatFileSize(maxMessageSize.toLong())}).")
            )
        }

        val inserted = repository.insertMms(
            isInbox = false,
            threadId = threadId,
            dateSeconds = nowSec,
            subject = null,
            fromAddress = null,
            toAddresses = cleanRecipients,
            parts = parts,
            subId = subId,
            transactionId = txId,
            messageId = null,
            messageSize = pduBytes.size.toLong(),
            read = true,
            isFailed = false
        )
        if (inserted.isFailure) {
            return@withContext Result.failure(inserted.exceptionOrNull()!!)
        }
        val (mmsUri, _) = inserted.getOrThrow()

        val pduDir = File(context.cacheDir, "mms_pdu").apply { mkdirs() }
        val pduFile = File(pduDir, "send_${txId}.pdu")
        return@withContext runCatching {
            pduFile.writeBytes(pduBytes)
            val contentUri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                pduFile
            )
            grantMmsServicePermission(context, contentUri, write = false)

            val sentIntent = Intent(context, SmsSentReceiver::class.java).apply {
                action = ACTION_MMS_SENT
                data = Uri.parse("stuff-sms://mms-sent/$txId")
                putExtra(EXTRA_MMS_URI, mmsUri.toString())
                putExtra(EXTRA_PDU_FILE_PATH, pduFile.absolutePath)
                putExtra(EXTRA_PDU_CONTENT_URI, contentUri.toString())
                putExtra(EXTRA_THREAD_ID, threadId)
            }
            val sentPi = PendingIntent.getBroadcast(
                context,
                nextRequestCode(),
                sentIntent,
                PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )
            smsManager.sendMultimediaMessage(context, contentUri, null, null, sentPi)
            threadId
        }.onFailure {
            pduFile.delete()
            repository.updateMmsStatus(mmsUri, isSent = false, responseStatus = -1)
        }
    }

    override suspend fun retryMessage(message: SmsMmsMessage): Result<Unit> {
        val roleCheck = SmsStateLogic.requireDefaultSmsRole(repository.isDefaultSmsApp(), "retry message")
        if (roleCheck.isFailure) return roleCheck

        val subId = message.subId ?: repository.getDefaultSmsSubscriptionId()
        if (!message.isOutgoing && message.isMms && !message.contentLocation.isNullOrBlank()) {
            return retryMmsDownload(message, subId)
        }
        return if (!message.isMms) {
            val res = sendSms(
                recipients = listOf(message.address),
                body = message.body,
                subId = subId,
                existingThreadId = message.threadId
            )
            if (res.isSuccess) {
                repository.deleteMessage(message)
            }
            res.map { }
        } else {
            val draftAtts = message.attachments.map { part ->
                DraftAttachment(
                    uriString = part.contentUri,
                    displayName = part.fileName ?: "attachment",
                    mimeType = part.mimeType,
                    sizeBytes = part.sizeBytes,
                    isImage = part.isImage
                )
            }
            val res = sendMms(
                recipients = listOf(message.address).filter { it.isNotBlank() },
                body = message.body,
                attachments = draftAtts,
                subId = subId,
                existingThreadId = message.threadId
            )
            if (res.isSuccess) {
                repository.deleteMessage(message)
            }
            res.map { }
        }
    }

    private suspend fun retryMmsDownload(message: SmsMmsMessage, subId: Int): Result<Unit> =
        withContext(Dispatchers.IO) {
            val location = message.contentLocation
                ?: return@withContext Result.failure(IllegalArgumentException("Missing MMS content location"))
            val smsManager = getSmsManagerForSub(context, subId)
                ?: return@withContext Result.failure(IllegalStateException("SmsManager unavailable."))
            runCatching {
                val pduDir = File(context.cacheDir, "mms_pdu").apply { mkdirs() }
                val dlId = UUID.randomUUID().toString().replace("-", "").take(12)
                val pduFile = File(pduDir, "dl_$dlId.pdu")
                val contentUri = FileProvider.getUriForFile(
                    context,
                    "${context.packageName}.fileprovider",
                    pduFile
                )
                grantMmsServicePermission(context, contentUri, write = true)

                val downloadedIntent = Intent(context, SmsSentReceiver::class.java).apply {
                    action = ACTION_MMS_DOWNLOADED
                    data = Uri.parse("stuff-sms://mms-dl/$dlId")
                    putExtra(EXTRA_PDU_FILE_PATH, pduFile.absolutePath)
                    putExtra(EXTRA_PDU_CONTENT_URI, contentUri.toString())
                    putExtra(EXTRA_THREAD_ID, message.threadId)
                    putExtra(EXTRA_SUB_ID, subId)
                    putExtra(EXTRA_FROM_ADDRESS, message.address.ifBlank { "Unknown" })
                    putExtra(EXTRA_CONTENT_LOCATION, location)
                }
                val downloadedPi = PendingIntent.getBroadcast(
                    context,
                    nextRequestCode(),
                    downloadedIntent,
                    PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
                )
                smsManager.downloadMultimediaMessage(
                    context,
                    location,
                    contentUri,
                    null,
                    downloadedPi
                )
                repository.deleteMessage(message)
                Unit
            }
        }

    private fun buildSmsSentPendingIntent(
        smsUri: Uri,
        msgId: Long,
        partIndex: Int,
        threadId: Long
    ): PendingIntent {
        val intent = Intent(context, SmsSentReceiver::class.java).apply {
            action = ACTION_SMS_SENT
            data = Uri.parse("stuff-sms://sms-sent/$msgId/$partIndex")
            putExtra(EXTRA_SMS_URI, smsUri.toString())
            putExtra(EXTRA_SMS_ID, msgId)
            putExtra(EXTRA_THREAD_ID, threadId)
        }
        return PendingIntent.getBroadcast(
            context,
            nextRequestCode(),
            intent,
            PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
    }

    private fun readStreamWithCap(input: java.io.InputStream, maxCapBytes: Int): ByteArray {
        val baos = ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        var total = 0
        while (true) {
            val read = input.read(buffer)
            if (read == -1) break
            total += read
            if (total > maxCapBytes) {
                throw IllegalArgumentException(
                    "Attachment exceeds maximum allowed size (${SmsFormatting.formatFileSize(maxCapBytes.toLong())})."
                )
            }
            baos.write(buffer, 0, read)
        }
        return baos.toByteArray()
    }

    private fun loadAndOptimizeAttachment(
        att: DraftAttachment,
        maxBytes: Int,
        index: Int
    ): Result<MmsPartData> = runCatching {
        val uri = Uri.parse(att.uriString)
        val resolver = context.contentResolver
        // Cap non-image streams directly at the MMS budget; allow images more headroom for downscaling.
        val readCap = if (att.isImage) maxOf(maxBytes, 15 * 1024 * 1024) else maxBytes
        val rawBytes = resolver.openInputStream(uri)?.use { readStreamWithCap(it, readCap) }
            ?: throw IllegalStateException("Cannot read attachment ${att.displayName}")

        if (att.isImage && rawBytes.size > maxBytes) {
            val compressed = compressImageBytes(rawBytes, maxBytes)
            val name = att.displayName.substringBeforeLast('.').ifBlank { "image_$index" } + ".jpg"
            return@runCatching MmsPartData(
                contentType = "image/jpeg",
                name = name,
                fileName = name,
                contentId = "<img_$index>",
                contentLocation = name,
                data = compressed
            )
        }

        if (rawBytes.size > maxBytes) {
            throw IllegalArgumentException(
                "${att.displayName} (${SmsFormatting.formatFileSize(rawBytes.size.toLong())}) exceeds MMS limit."
            )
        }

        val mime = att.mimeType.ifBlank { resolver.getType(uri) ?: "application/octet-stream" }
        val safeName = att.displayName.ifBlank { "part_$index" }
        MmsPartData(
            contentType = mime,
            name = safeName,
            fileName = safeName,
            contentId = "<part_$index>",
            contentLocation = safeName,
            data = rawBytes
        )
    }

    private fun compressImageBytes(rawBytes: ByteArray, maxBytes: Int): ByteArray {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, bounds)
        var sampleSize = 1
        val maxDim = maxOf(bounds.outWidth, bounds.outHeight)
        while (maxDim / sampleSize > 1280) {
            sampleSize *= 2
        }

        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        var bitmap: Bitmap = BitmapFactory.decodeByteArray(rawBytes, 0, rawBytes.size, decodeOpts)
            ?: return rawBytes

        try {
            val baos = ByteArrayOutputStream()
            for (quality in intArrayOf(85, 70, 55, 40, 28)) {
                baos.reset()
                bitmap.compress(Bitmap.CompressFormat.JPEG, quality, baos)
                if (baos.size() <= maxBytes) {
                    return baos.toByteArray()
                }
            }
            // Further downscale if still over budget
            while (baos.size() > maxBytes && bitmap.width > 240 && bitmap.height > 240) {
                val scaled = Bitmap.createScaledBitmap(
                    bitmap,
                    (bitmap.width * 0.7f).toInt().coerceAtLeast(160),
                    (bitmap.height * 0.7f).toInt().coerceAtLeast(160),
                    true
                )
                if (scaled !== bitmap) {
                    bitmap.recycle()
                    bitmap = scaled
                }
                baos.reset()
                bitmap.compress(Bitmap.CompressFormat.JPEG, 45, baos)
            }
            return baos.toByteArray()
        } finally {
            bitmap.recycle()
        }
    }
}
