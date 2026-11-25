package com.eli.sms

import android.content.Intent
import android.net.Uri
import androidx.core.content.IntentCompat

sealed interface SmsNavTarget {
    data object Inbox : SmsNavTarget

    data class OpenThread(
        val threadId: Long,
        val address: String? = null
    ) : SmsNavTarget

    data class Compose(
        val recipients: List<String> = emptyList(),
        val body: String = "",
        val attachmentUris: List<String> = emptyList()
    ) : SmsNavTarget
}

data class SmsRawIntentData(
    val action: String?,
    val dataUriString: String?,
    val smsBodyExtra: String? = null,
    val extraText: String? = null,
    val extraPhoneNumber: String? = null,
    val addressExtra: String? = null,
    val threadIdExtra: Long = -1L,
    val streamUris: List<String> = emptyList()
)

object SmsIntentParser {

    const val EXTRA_THREAD_ID = "thread_id"
    const val EXTRA_ADDRESS = "address"
    const val EXTRA_SMS_BODY = "sms_body"

    private val SMS_SCHEMES = setOf("sms", "smsto", "mms", "mmsto")

    fun parseIntent(intent: Intent?): SmsNavTarget {
        if (intent == null) return SmsNavTarget.Inbox
        val streams = mutableListOf<String>()
        IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.let {
            streams.add(it.toString())
        }
        IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java)?.forEach {
            val s = it.toString()
            if (s !in streams) streams.add(s)
        }
        val raw = SmsRawIntentData(
            action = intent.action,
            dataUriString = intent.dataString,
            smsBodyExtra = intent.getStringExtra(EXTRA_SMS_BODY),
            extraText = intent.getStringExtra(Intent.EXTRA_TEXT),
            extraPhoneNumber = intent.getStringExtra(Intent.EXTRA_PHONE_NUMBER),
            addressExtra = intent.getStringExtra(EXTRA_ADDRESS),
            threadIdExtra = intent.getLongExtra(EXTRA_THREAD_ID, -1L),
            streamUris = streams
        )
        return parse(raw)
    }

    fun parse(raw: SmsRawIntentData): SmsNavTarget {
        if (raw.threadIdExtra > 0L) {
            return SmsNavTarget.OpenThread(
                threadId = raw.threadIdExtra,
                address = raw.addressExtra?.trim()?.takeIf { it.isNotEmpty() }
            )
        }

        val uriStr = raw.dataUriString?.trim()
        val scheme = uriStr?.substringBefore(':', missingDelimiterValue = "")?.lowercase()
        val isSmsUri = scheme != null && scheme in SMS_SCHEMES && uriStr.contains(':')

        if (raw.action == Intent.ACTION_SENDTO || isSmsUri) {
            var recipients = emptyList<String>()
            var queryBody: String? = null
            if (uriStr != null && uriStr.contains(':')) {
                var remainder = uriStr.substringAfter(':')
                if (remainder.startsWith("//")) {
                    remainder = remainder.removePrefix("//")
                }
                val qIdx = remainder.indexOf('?')
                val rawRecipients = if (qIdx >= 0) remainder.substring(0, qIdx) else remainder
                val rawQuery = if (qIdx >= 0) remainder.substring(qIdx + 1) else ""
                recipients = splitRecipients(rawRecipients)
                queryBody = extractQueryParam(rawQuery, "body")
            } else if (!raw.addressExtra.isNullOrBlank()) {
                recipients = splitRecipients(raw.addressExtra)
            }
            val body = listOfNotNull(queryBody, raw.smsBodyExtra, raw.extraText)
                .firstOrNull { it.isNotEmpty() } ?: ""
            return SmsNavTarget.Compose(
                recipients = recipients,
                body = body,
                attachmentUris = raw.streamUris
            )
        }

        if (raw.action == Intent.ACTION_SEND || raw.action == Intent.ACTION_SEND_MULTIPLE) {
            val recipientSource = raw.addressExtra?.takeIf { it.isNotBlank() }
                ?: raw.extraPhoneNumber?.takeIf { it.isNotBlank() }
            val recipients = if (recipientSource != null) splitRecipients(recipientSource) else emptyList()
            val body = raw.extraText ?: raw.smsBodyExtra ?: ""
            return SmsNavTarget.Compose(
                recipients = recipients,
                body = body,
                attachmentUris = raw.streamUris
            )
        }

        if (raw.action == null && !raw.addressExtra.isNullOrBlank()) {
            return SmsNavTarget.Compose(
                recipients = splitRecipients(raw.addressExtra),
                body = raw.smsBodyExtra ?: raw.extraText ?: ""
            )
        }

        return SmsNavTarget.Inbox
    }

    fun splitRecipients(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        val seen = LinkedHashSet<String>()
        raw.split(',', ';').forEach { token ->
            val decoded = percentDecode(token).trim()
            if (decoded.isNotEmpty()) {
                seen.add(decoded)
            }
        }
        return seen.toList()
    }

    private fun extractQueryParam(rawQuery: String, targetKey: String): String? {
        if (rawQuery.isEmpty()) return null
        for (pair in rawQuery.split('&')) {
            if (pair.isEmpty()) continue
            val eqIdx = pair.indexOf('=')
            val key = if (eqIdx >= 0) pair.substring(0, eqIdx) else pair
            if (percentDecode(key).equals(targetKey, ignoreCase = true)) {
                val value = if (eqIdx >= 0) pair.substring(eqIdx + 1) else ""
                return percentDecode(value)
            }
        }
        return null
    }

    /**
     * RFC 3986 percent-decoder that preserves literal '+' (crucial for E.164 numbers and text).
     */
    fun percentDecode(input: String): String {
        if (!input.contains('%')) return input
        val out = StringBuilder(input.length)
        val byteBuffer = ByteArray(input.length)
        var i = 0
        while (i < input.length) {
            val c = input[i]
            if (c == '%' && i + 2 < input.length) {
                var byteLen = 0
                var pos = i
                while (pos + 2 < input.length && input[pos] == '%') {
                    val hi = hexDigit(input[pos + 1])
                    val lo = hexDigit(input[pos + 2])
                    if (hi < 0 || lo < 0) break
                    byteBuffer[byteLen++] = ((hi shl 4) or lo).toByte()
                    pos += 3
                }
                if (byteLen > 0) {
                    out.append(String(byteBuffer, 0, byteLen, Charsets.UTF_8))
                    i = pos
                    continue
                }
            }
            out.append(c)
            i++
        }
        return out.toString()
    }

    private fun hexDigit(ch: Char): Int = when (ch) {
        in '0'..'9' -> ch - '0'
        in 'a'..'f' -> ch - 'a' + 10
        in 'A'..'F' -> ch - 'A' + 10
        else -> -1
    }
}
