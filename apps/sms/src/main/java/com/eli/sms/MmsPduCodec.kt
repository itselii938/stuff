package com.eli.sms

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.util.Base64

class MmsPduException(message: String) : Exception(message)

data class MmsNotificationInd(
    val transactionId: String,
    val contentLocation: String,
    val from: String? = null,
    val subject: String? = null,
    val messageSize: Long = 0L,
    val expirySeconds: Long = 0L,
    val dateSeconds: Long = 0L
)

data class MmsPartData(
    val contentType: String,
    val name: String? = null,
    val fileName: String? = null,
    val contentId: String? = null,
    val contentLocation: String? = null,
    val charsetMibEnum: Int? = null,
    val data: ByteArray,
    val text: String? = null
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MmsPartData) return false
        return contentType == other.contentType &&
            name == other.name &&
            fileName == other.fileName &&
            contentId == other.contentId &&
            contentLocation == other.contentLocation &&
            charsetMibEnum == other.charsetMibEnum &&
            data.contentEquals(other.data) &&
            text == other.text
    }

    override fun hashCode(): Int {
        var result = contentType.hashCode()
        result = 31 * result + (name?.hashCode() ?: 0)
        result = 31 * result + (fileName?.hashCode() ?: 0)
        result = 31 * result + (contentId?.hashCode() ?: 0)
        result = 31 * result + (contentLocation?.hashCode() ?: 0)
        result = 31 * result + (charsetMibEnum ?: 0)
        result = 31 * result + data.contentHashCode()
        result = 31 * result + (text?.hashCode() ?: 0)
        return result
    }
}

data class MmsRetrieveConf(
    val transactionId: String? = null,
    val messageId: String? = null,
    val dateSeconds: Long = 0L,
    val from: String? = null,
    val to: List<String> = emptyList(),
    val cc: List<String> = emptyList(),
    val subject: String? = null,
    val retrieveStatus: Int? = null,
    val contentType: String,
    val parts: List<MmsPartData> = emptyList()
)

data class MmsSendConf(
    val transactionId: String? = null,
    val responseStatus: Int,
    val messageId: String? = null
)

data class MmsSendReqInput(
    val transactionId: String,
    val dateSeconds: Long = System.currentTimeMillis() / 1000L,
    val to: List<String>,
    val subject: String? = null,
    val parts: List<MmsPartData>,
    val useRelatedWithSmil: Boolean = true
)

data class MmsSendReqDecoded(
    val transactionId: String?,
    val dateSeconds: Long,
    val to: List<String>,
    val subject: String?,
    val contentType: String,
    val parts: List<MmsPartData>
)

/**
 * Pure-Kotlin OMA MMS binary PDU encoder & decoder.
 * Implements strict bounds checking on every read to guard against malformed/truncated PDUs.
 */
object MmsPduCodec {

    // PDU Message Types (Header 0x8C)
    const val MESSAGE_TYPE_SEND_REQ = 0x80
    const val MESSAGE_TYPE_SEND_CONF = 0x81
    const val MESSAGE_TYPE_NOTIFICATION_IND = 0x82
    const val MESSAGE_TYPE_NOTIFYRESP_IND = 0x83
    const val MESSAGE_TYPE_RETRIEVE_CONF = 0x84

    // MMS Header Field Tags
    private const val HDR_BCC = 0x81
    private const val HDR_CC = 0x82
    private const val HDR_CONTENT_LOCATION = 0x83
    private const val HDR_CONTENT_TYPE = 0x84
    private const val HDR_DATE = 0x85
    private const val HDR_DELIVERY_REPORT = 0x86
    private const val HDR_EXPIRY = 0x88
    private const val HDR_FROM = 0x89
    private const val HDR_MESSAGE_CLASS = 0x8A
    private const val HDR_MESSAGE_ID = 0x8B
    private const val HDR_MESSAGE_TYPE = 0x8C
    private const val HDR_MMS_VERSION = 0x8D
    private const val HDR_MESSAGE_SIZE = 0x8E
    private const val HDR_PRIORITY = 0x8F
    private const val HDR_READ_REPORT = 0x90
    private const val HDR_RESPONSE_STATUS = 0x92
    private const val HDR_RESPONSE_TEXT = 0x93
    private const val HDR_SENDER_VISIBILITY = 0x94
    private const val HDR_STATUS = 0x95
    private const val HDR_SUBJECT = 0x96
    private const val HDR_TO = 0x97
    private const val HDR_TRANSACTION_ID = 0x98
    private const val HDR_RETRIEVE_STATUS = 0x99
    private const val HDR_RETRIEVE_TEXT = 0x9A

    // From-value tokens
    private const val FROM_ADDRESS_PRESENT = 0x80
    private const val FROM_INSERT_ADDRESS = 0x81

    // Expiry tokens
    private const val TOKEN_ABSOLUTE = 0x80
    private const val TOKEN_RELATIVE = 0x81

    // Charset MIBenum
    const val CHARSET_UTF8 = 0x6A // 106

    // Part Header Tags
    private const val PART_CONTENT_LOCATION = 0x8E
    private const val PART_CONTENT_ID = 0xC0
    private const val PART_CONTENT_DISPOSITION_DEP = 0xAE
    private const val PART_CONTENT_DISPOSITION = 0xC5
    private const val PART_CONTENT_TRANSFER_ENCODING = 0xA7

    // Content-Type Parameters
    private const val PARAM_CHARSET = 0x81
    private const val PARAM_CT_MR_TYPE_DEP = 0x89
    private const val PARAM_START_DEP = 0x8A
    private const val PARAM_NAME_DEP = 0x85
    private const val PARAM_FILENAME_DEP = 0x86
    private const val PARAM_TYPE = 0x83
    private const val PARAM_NAME = 0x97
    private const val PARAM_FILENAME = 0x98
    private const val PARAM_START = 0x99

    private const val MMS_VERSION_1_2 = 0x92 // 1.2 | 0x80

    private const val MAX_PARTS = 64
    private const val MAX_PART_SIZE = 10 * 1024 * 1024 // 10 MB
    private const val MAX_HEADER_LEN = 64 * 1024 // 64 KB
    private const val MAX_VALUE_LEN = 128 * 1024

    // Subset of OMA WSP / MMS well-known content-types (index -> MIME)
    private val WELL_KNOWN_CONTENT_TYPES = arrayOf(
        "*/*", // 0x00
        "text/*", // 0x01
        "text/html", // 0x02
        "text/plain", // 0x03
        "text/x-hdml", // 0x04
        "text/x-ttml", // 0x05
        "text/x-vCalendar", // 0x06
        "text/x-vCard", // 0x07
        "text/vnd.wap.wml", // 0x08
        "text/vnd.wap.wmlscript", // 0x09
        "text/vnd.wap.wta-event", // 0x0A
        "multipart/*", // 0x0B
        "multipart/mixed", // 0x0C
        "multipart/form-data", // 0x0D
        "multipart/byteranges", // 0x0E
        "multipart/alternative", // 0x0F
        "application/*", // 0x10
        "application/java-vm", // 0x11
        "application/x-www-form-urlencoded", // 0x12
        "application/x-hdmlc", // 0x13
        "application/vnd.wap.wmlc", // 0x14
        "application/vnd.wap.wmlscriptc", // 0x15
        "application/vnd.wap.wta-eventc", // 0x16
        "application/vnd.wap.uaprof", // 0x17
        "application/vnd.wap.wtls-ca-certificate", // 0x18
        "application/vnd.wap.wtls-user-certificate", // 0x19
        "application/x-x509-ca-cert", // 0x1A
        "application/x-x509-user-cert", // 0x1B
        "image/*", // 0x1C
        "image/gif", // 0x1D
        "image/jpeg", // 0x1E
        "image/tiff", // 0x1F
        "image/png", // 0x20
        "image/vnd.wap.wbmp", // 0x21
        "application/vnd.wap.multipart.*", // 0x22
        "application/vnd.wap.multipart.mixed", // 0x23
        "application/vnd.wap.multipart.form-data", // 0x24
        "application/vnd.wap.multipart.byteranges", // 0x25
        "application/vnd.wap.multipart.alternative", // 0x26
        "application/xml", // 0x27
        "text/xml", // 0x28
        "application/vnd.wap.wbxml", // 0x29
        "application/x-x968-cross-cert", // 0x2A
        "application/x-x968-ca-cert", // 0x2B
        "application/x-x968-user-cert", // 0x2C
        "text/vnd.wap.si", // 0x2D
        "application/vnd.wap.sic", // 0x2E
        "text/vnd.wap.sl", // 0x2F
        "application/vnd.wap.slc", // 0x30
        "text/vnd.wap.co", // 0x31
        "application/vnd.wap.coc", // 0x32
        "application/vnd.wap.multipart.related", // 0x33
        "application/vnd.wap.sia", // 0x34
        "text/vnd.wap.connectivity-xml", // 0x35
        "application/vnd.wap.connectivity-wbxml", // 0x36
        "application/pkcs7-mime", // 0x37
        "application/vnd.wap.hashed-certificate", // 0x38
        "application/vnd.wap.signed-certificate", // 0x39
        "application/vnd.wap.cert-response", // 0x3A
        "application/xhtml+xml", // 0x3B
        "application/wml+xml", // 0x3C
        "text/css", // 0x3D
        "application/vnd.wap.mms-message", // 0x3E
        "application/vnd.wap.rollover-certificate", // 0x3F
        "application/vnd.wap.locc+wbxml", // 0x40
        "application/vnd.wap.loc+xml", // 0x41
        "application/vnd.syncml.dm+wbxml", // 0x42
        "application/vnd.syncml.dm+xml", // 0x43
        "application/vnd.syncml.notification", // 0x44
        "application/vnd.wap.xhtml+xml", // 0x45
        "application/vnd.wv.csp.cir", // 0x46
        "application/vnd.oma.dd+xml", // 0x47
        "application/vnd.oma.drm.message", // 0x48
        "application/vnd.oma.drm.content", // 0x49
        "application/vnd.oma.drm.rights+xml", // 0x4A
        "application/vnd.oma.drm.rights+wbxml", // 0x4B
        "application/vnd.oma.drm.dcf", // 0x4C
        "application/vnd.oma.drm.queued-content", // 0x4D
        "application/vnd.oma.drm.silent-download", // 0x4E
        "application/vnd.oma.drm.silent-download-ro", // 0x4F
        "application/smil" // 0x50 (note: in AOSP SMIL is typically text-string; handled below)
    )

    private val CONTENT_TYPE_TO_INDEX: Map<String, Int> by lazy {
        buildMap {
            WELL_KNOWN_CONTENT_TYPES.forEachIndexed { idx, mime ->
                if (idx <= 0x4F) put(mime.lowercase(), idx)
            }
            put("image/jpg", 0x1E)
        }
    }

    fun parseNotificationInd(pdu: ByteArray): Result<MmsNotificationInd> = runCatching {
        if (pdu.isEmpty()) throw MmsPduException("Empty M-Notification.ind PDU")
        val reader = PduReader(pdu)
        val headers = parseHeaders(reader, stopAtContentType = false)
        if (headers.messageType != MESSAGE_TYPE_NOTIFICATION_IND) {
            throw MmsPduException("Expected M-Notification.ind (0x82), got 0x${headers.messageType?.toString(16)}")
        }
        val location = headers.contentLocation
            ?: throw MmsPduException("Missing Content-Location in M-Notification.ind")
        val txId = headers.transactionId
            ?: throw MmsPduException("Missing Transaction-Id in M-Notification.ind")
        MmsNotificationInd(
            transactionId = txId,
            contentLocation = location,
            from = headers.from,
            subject = headers.subject,
            messageSize = headers.messageSize,
            expirySeconds = headers.expirySeconds,
            dateSeconds = headers.dateSeconds
        )
    }

    fun parseSendConf(pdu: ByteArray): Result<MmsSendConf> = runCatching {
        if (pdu.isEmpty()) throw MmsPduException("Empty M-Send.conf PDU")
        val reader = PduReader(pdu)
        val headers = parseHeaders(reader, stopAtContentType = false)
        if (headers.messageType != MESSAGE_TYPE_SEND_CONF) {
            throw MmsPduException("Expected M-Send.conf (0x81), got 0x${headers.messageType?.toString(16)}")
        }
        val status = headers.responseStatus
            ?: throw MmsPduException("Missing Response-Status in M-Send.conf")
        MmsSendConf(
            transactionId = headers.transactionId,
            responseStatus = status,
            messageId = headers.messageId
        )
    }

    fun parseRetrieveConf(pdu: ByteArray): Result<MmsRetrieveConf> = runCatching {
        if (pdu.isEmpty()) throw MmsPduException("Empty M-Retrieve.conf PDU")
        val reader = PduReader(pdu)
        val headers = parseHeaders(reader, stopAtContentType = true)
        if (headers.messageType != MESSAGE_TYPE_RETRIEVE_CONF) {
            throw MmsPduException("Expected M-Retrieve.conf (0x84), got 0x${headers.messageType?.toString(16)}")
        }
        val topContentType = headers.contentType ?: "application/vnd.wap.multipart.mixed"
        val parts = if (reader.hasRemaining()) {
            parseMultipartBody(reader)
        } else {
            emptyList()
        }
        MmsRetrieveConf(
            transactionId = headers.transactionId,
            messageId = headers.messageId,
            dateSeconds = headers.dateSeconds,
            from = headers.from,
            to = headers.to,
            cc = headers.cc,
            subject = headers.subject,
            retrieveStatus = headers.retrieveStatus,
            contentType = topContentType,
            parts = parts
        )
    }

    fun parseSendReq(pdu: ByteArray): Result<MmsSendReqDecoded> = runCatching {
        if (pdu.isEmpty()) throw MmsPduException("Empty M-Send.req PDU")
        val reader = PduReader(pdu)
        val headers = parseHeaders(reader, stopAtContentType = true)
        if (headers.messageType != MESSAGE_TYPE_SEND_REQ) {
            throw MmsPduException("Expected M-Send.req (0x80), got 0x${headers.messageType?.toString(16)}")
        }
        val topContentType = headers.contentType ?: "application/vnd.wap.multipart.mixed"
        val parts = if (reader.hasRemaining()) {
            parseMultipartBody(reader)
        } else {
            emptyList()
        }
        MmsSendReqDecoded(
            transactionId = headers.transactionId,
            dateSeconds = headers.dateSeconds,
            to = headers.to,
            subject = headers.subject,
            contentType = topContentType,
            parts = parts
        )
    }

    fun encodeSendReq(input: MmsSendReqInput): Result<ByteArray> = runCatching {
        if (input.transactionId.isBlank()) {
            throw MmsPduException("Transaction-Id cannot be blank")
        }
        val cleanRecipients = input.to.map { it.trim() }.filter { it.isNotEmpty() }
        if (cleanRecipients.isEmpty()) {
            throw MmsPduException("At least one recipient is required for M-Send.req")
        }
        if (input.parts.isEmpty()) {
            throw MmsPduException("At least one part is required for M-Send.req")
        }

        val out = ByteArrayOutputStream()

        // 1. X-Mms-Message-Type: M-Send.req (0x80)
        out.write(HDR_MESSAGE_TYPE)
        out.write(MESSAGE_TYPE_SEND_REQ)

        // 2. X-Mms-Transaction-ID
        out.write(HDR_TRANSACTION_ID)
        writeTextString(out, input.transactionId)

        // 3. X-Mms-MMS-Version: 1.2 (0x92)
        out.write(HDR_MMS_VERSION)
        out.write(MMS_VERSION_1_2)

        // 4. Date
        if (input.dateSeconds > 0L) {
            out.write(HDR_DATE)
            writeLongInteger(out, input.dateSeconds)
        }

        // 5. From: insert-address-token (0x01 0x81)
        out.write(HDR_FROM)
        out.write(0x01)
        out.write(FROM_INSERT_ADDRESS)

        // 6. To recipients
        for (recipient in cleanRecipients) {
            out.write(HDR_TO)
            writeEncodedStringValue(out, formatMmsAddress(recipient), CHARSET_UTF8)
        }

        // 7. Subject
        if (!input.subject.isNullOrBlank()) {
            out.write(HDR_SUBJECT)
            writeEncodedStringValue(out, input.subject, CHARSET_UTF8)
        }

        // Build final part list (optionally prepend SMIL for multipart.related)
        val hasExistingSmil = input.parts.any { it.contentType.equals("application/smil", ignoreCase = true) }
        val finalParts = if (input.useRelatedWithSmil && !hasExistingSmil) {
            val smilXml = buildSmilXml(input.parts)
            val smilPart = MmsPartData(
                contentType = "application/smil",
                name = "smil.xml",
                contentId = "<smil>",
                contentLocation = "smil.xml",
                data = smilXml.toByteArray(Charsets.UTF_8),
                text = smilXml
            )
            listOf(smilPart) + input.parts
        } else {
            input.parts
        }

        // 8. Content-Type (terminates header block)
        out.write(HDR_CONTENT_TYPE)
        val ctBuf = ByteArrayOutputStream()
        if (input.useRelatedWithSmil || hasExistingSmil) {
            // application/vnd.wap.multipart.related (0x33 | 0x80 = 0xB3)
            ctBuf.write(0x33 or 0x80)
            // P_CT_MR_TYPE (0x89) -> "application/smil"
            ctBuf.write(PARAM_CT_MR_TYPE_DEP)
            writeTextString(ctBuf, "application/smil")
            // P_START (0x8A) -> "<smil>"
            val startCid = finalParts.firstOrNull {
                it.contentType.equals("application/smil", ignoreCase = true)
            }?.contentId ?: "<smil>"
            ctBuf.write(PARAM_START_DEP)
            writeTextString(ctBuf, startCid)
        } else {
            // application/vnd.wap.multipart.mixed (0x23 | 0x80 = 0xA3)
            ctBuf.write(0x23 or 0x80)
        }
        val ctBytes = ctBuf.toByteArray()
        writeValueLength(out, ctBytes.size)
        out.write(ctBytes)

        // 9. Multipart body
        writeUintvar(out, finalParts.size)
        for ((idx, part) in finalParts.withIndex()) {
            val partHeadersBuf = ByteArrayOutputStream()
            writePartContentType(partHeadersBuf, part, idx)

            val loc = part.contentLocation ?: part.fileName ?: part.name
            if (!loc.isNullOrBlank()) {
                partHeadersBuf.write(PART_CONTENT_LOCATION)
                writeTextString(partHeadersBuf, loc)
            }
            val cid = part.contentId
            if (!cid.isNullOrBlank()) {
                partHeadersBuf.write(PART_CONTENT_ID)
                writeTextString(partHeadersBuf, cid)
            }

            val partHeaders = partHeadersBuf.toByteArray()
            val payload = part.data
            writeUintvar(out, partHeaders.size)
            writeUintvar(out, payload.size)
            out.write(partHeaders)
            out.write(payload)
        }

        out.toByteArray()
    }

    private fun buildSmilXml(parts: List<MmsPartData>): String {
        val sb = StringBuilder()
        sb.append("<smil><head><layout><root-layout/></layout></head><body>")
        for ((idx, part) in parts.withIndex()) {
            val src = part.contentLocation ?: part.fileName ?: part.name ?: "part_$idx"
            val tag = when {
                part.contentType.startsWith("image/", ignoreCase = true) -> "img"
                part.contentType.startsWith("video/", ignoreCase = true) -> "video"
                part.contentType.startsWith("audio/", ignoreCase = true) -> "audio"
                part.contentType.startsWith("text/", ignoreCase = true) -> "text"
                else -> "ref"
            }
            sb.append("<par dur=\"5000ms\"><").append(tag).append(" src=\"").append(escapeXmlAttr(src)).append("\"/></par>")
        }
        sb.append("</body></smil>")
        return sb.toString()
    }

    private fun escapeXmlAttr(value: String): String =
        value.replace("&", "&amp;")
            .replace("\"", "&quot;")
            .replace("<", "&lt;")
            .replace(">", "&gt;")

    private fun formatMmsAddress(address: String): String {
        val trimmed = address.trim()
        if (trimmed.contains('/')) return trimmed
        if (trimmed.contains('@')) return trimmed
        return "$trimmed/TYPE=PLMN"
    }

    private fun stripAddressTypeSuffix(address: String): String {
        val idx = address.indexOf("/TYPE=", ignoreCase = true)
        return if (idx >= 0) address.substring(0, idx) else address
    }

    private class ParsedHeaders {
        var messageType: Int? = null
        var transactionId: String? = null
        var messageId: String? = null
        var contentLocation: String? = null
        var contentType: String? = null
        var dateSeconds: Long = 0L
        var messageSize: Long = 0L
        var expirySeconds: Long = 0L
        var from: String? = null
        val to = mutableListOf<String>()
        val cc = mutableListOf<String>()
        var subject: String? = null
        var responseStatus: Int? = null
        var retrieveStatus: Int? = null
    }

    private fun parseHeaders(reader: PduReader, stopAtContentType: Boolean): ParsedHeaders {
        val headers = ParsedHeaders()
        while (reader.hasRemaining()) {
            val fieldByte = reader.peekByte()
            if (fieldByte < 0x80) {
                // Non-well-known header name (Text-string) + value (Text-string)
                reader.readTextString()
                if (reader.hasRemaining()) reader.readTextString()
                continue
            }
            val field = reader.readUnsignedByte()
            when (field) {
                HDR_MESSAGE_TYPE -> {
                    headers.messageType = reader.readUnsignedByte()
                }
                HDR_TRANSACTION_ID, HDR_MESSAGE_ID, HDR_CONTENT_LOCATION -> {
                    val v = reader.readTextString()
                    when (field) {
                        HDR_TRANSACTION_ID -> headers.transactionId = v
                        HDR_MESSAGE_ID -> headers.messageId = v
                        HDR_CONTENT_LOCATION -> headers.contentLocation = v
                    }
                }
                HDR_MMS_VERSION, HDR_PRIORITY, HDR_DELIVERY_REPORT,
                HDR_READ_REPORT, HDR_SENDER_VISIBILITY, HDR_STATUS -> {
                    reader.readUnsignedByte()
                }
                HDR_RESPONSE_STATUS -> {
                    headers.responseStatus = reader.readUnsignedByte()
                }
                HDR_RETRIEVE_STATUS -> {
                    headers.retrieveStatus = reader.readUnsignedByte()
                }
                HDR_DATE -> {
                    headers.dateSeconds = reader.readLongInteger()
                }
                HDR_MESSAGE_SIZE -> {
                    headers.messageSize = reader.readLongInteger()
                }
                HDR_EXPIRY -> {
                    val len = reader.readValueLength()
                    val end = reader.position + len
                    reader.ensureAvailable(len)
                    if (len > 0) {
                        val token = reader.readUnsignedByte()
                        if (token == TOKEN_ABSOLUTE || token == TOKEN_RELATIVE) {
                            headers.expirySeconds = reader.readLongInteger()
                        }
                    }
                    reader.skipTo(end)
                }
                HDR_FROM -> {
                    val len = reader.readValueLength()
                    val end = reader.position + len
                    reader.ensureAvailable(len)
                    if (len > 0) {
                        val token = reader.readUnsignedByte()
                        if (token == FROM_ADDRESS_PRESENT && reader.position < end) {
                            headers.from = stripAddressTypeSuffix(reader.readEncodedStringValue(end))
                        }
                    }
                    reader.skipTo(end)
                }
                HDR_TO -> {
                    val addr = stripAddressTypeSuffix(reader.readEncodedStringValue())
                    if (addr.isNotBlank()) headers.to.add(addr)
                }
                HDR_CC -> {
                    val addr = stripAddressTypeSuffix(reader.readEncodedStringValue())
                    if (addr.isNotBlank()) headers.cc.add(addr)
                }
                HDR_BCC -> {
                    reader.readEncodedStringValue()
                }
                HDR_SUBJECT -> {
                    headers.subject = reader.readEncodedStringValue()
                }
                HDR_RESPONSE_TEXT, HDR_RETRIEVE_TEXT -> {
                    reader.readEncodedStringValue()
                }
                HDR_MESSAGE_CLASS -> {
                    val next = reader.peekByte()
                    if (next >= 0x80) reader.readUnsignedByte() else reader.readTextString()
                }
                HDR_CONTENT_TYPE -> {
                    val (ct, _) = readContentType(reader)
                    headers.contentType = ct
                    if (stopAtContentType) return headers
                }
                else -> {
                    // Best-effort skip unknown header field based on value byte range
                    if (reader.hasRemaining()) {
                        val next = reader.peekByte()
                        when {
                            next < 31 -> {
                                val len = reader.readValueLength()
                                reader.skipBytes(len)
                            }
                            next == 31 -> {
                                val len = reader.readValueLength()
                                reader.skipBytes(len)
                            }
                            next >= 0x80 -> reader.readUnsignedByte()
                            else -> reader.readTextString()
                        }
                    }
                }
            }
        }
        return headers
    }

    private fun parseMultipartBody(reader: PduReader): List<MmsPartData> {
        val partCount = reader.readUintvar()
        if (partCount < 0 || partCount > MAX_PARTS) {
            throw MmsPduException("Invalid MMS part count: $partCount")
        }
        val parts = ArrayList<MmsPartData>(partCount)
        for (i in 0 until partCount) {
            val headerLen = reader.readUintvar()
            val dataLen = reader.readUintvar()
            if (headerLen < 0 || headerLen > MAX_HEADER_LEN) {
                throw MmsPduException("Invalid MMS part header length: $headerLen")
            }
            if (dataLen < 0 || dataLen > MAX_PART_SIZE) {
                throw MmsPduException("Invalid MMS part data length: $dataLen")
            }
            reader.ensureAvailable(headerLen)
            val headerEnd = reader.position + headerLen

            val (contentType, ctParams) = if (headerLen > 0) {
                readContentType(reader, limit = headerEnd)
            } else {
                "application/octet-stream" to emptyMap()
            }

            var contentId: String? = null
            var contentLocation: String? = null
            var fileName: String? = ctParams["filename"] ?: ctParams["name"]
            var transferEncoding: String? = null

            while (reader.position < headerEnd) {
                val tag = reader.readUnsignedByte()
                when (tag) {
                    PART_CONTENT_LOCATION -> {
                        contentLocation = reader.readTextString(limit = headerEnd)
                    }
                    PART_CONTENT_ID -> {
                        val next = if (reader.position < headerEnd) reader.peekByte() else 0
                        contentId = if (next == 0x22) {
                            reader.readQuotedString(limit = headerEnd)
                        } else {
                            reader.readTextString(limit = headerEnd)
                        }
                    }
                    PART_CONTENT_TRANSFER_ENCODING -> {
                        transferEncoding = if (reader.position < headerEnd && reader.peekByte() >= 0x80) {
                            when (reader.readUnsignedByte()) {
                                0x80 -> "7bit"
                                0x81 -> "8bit"
                                0x82 -> "binary"
                                0x83 -> "base64"
                                0x84 -> "quoted-printable"
                                else -> null
                            }
                        } else {
                            reader.readTextString(limit = headerEnd)
                        }
                    }
                    PART_CONTENT_DISPOSITION, PART_CONTENT_DISPOSITION_DEP -> {
                        if (reader.position < headerEnd) {
                            val dispLen = reader.readValueLength()
                            val dispEnd = minOf(headerEnd, reader.position + dispLen)
                            if (reader.position < dispEnd) {
                                // disposition value (short-int or text)
                                if (reader.peekByte() >= 0x80) reader.readUnsignedByte()
                                else reader.readTextString(limit = dispEnd)
                            }
                            while (reader.position < dispEnd) {
                                val paramTag = reader.readUnsignedByte()
                                when (paramTag) {
                                    PARAM_FILENAME, PARAM_FILENAME_DEP -> {
                                        fileName = reader.readTextString(limit = dispEnd)
                                    }
                                    else -> {
                                        if (reader.position < dispEnd) {
                                            if (reader.peekByte() >= 0x80) reader.readUnsignedByte()
                                            else reader.readTextString(limit = dispEnd)
                                        }
                                    }
                                }
                            }
                            reader.skipTo(dispEnd)
                        }
                    }
                    else -> {
                        if (reader.position < headerEnd) {
                            val next = reader.peekByte()
                            if (next >= 0x80) reader.readUnsignedByte()
                            else reader.readTextString(limit = headerEnd)
                        }
                    }
                }
            }
            reader.skipTo(headerEnd)

            reader.ensureAvailable(dataLen)
            val rawBytes = reader.readBytes(dataLen)
            val decodedBytes = decodeTransferEncoding(rawBytes, transferEncoding)

            val charsetMib = ctParams["charset"]?.toIntOrNull()
            val textValue = if (contentType.startsWith("text/", ignoreCase = true) ||
                contentType.equals("application/smil", ignoreCase = true)
            ) {
                decodeTextBytes(decodedBytes, charsetMib)
            } else {
                null
            }

            parts.add(
                MmsPartData(
                    contentType = contentType,
                    name = ctParams["name"],
                    fileName = fileName,
                    contentId = contentId,
                    contentLocation = contentLocation,
                    charsetMibEnum = charsetMib,
                    data = decodedBytes,
                    text = textValue
                )
            )
        }
        return parts
    }

    private fun decodeTransferEncoding(bytes: ByteArray, encoding: String?): ByteArray {
        if (encoding == null) return bytes
        return when (encoding.lowercase()) {
            "base64" -> runCatching {
                val cleaned = String(bytes, Charsets.US_ASCII).replace("\\s+".toRegex(), "")
                Base64.getDecoder().decode(cleaned)
            }.getOrDefault(bytes)
            "quoted-printable" -> decodeQuotedPrintable(bytes)
            else -> bytes
        }
    }

    private fun decodeQuotedPrintable(bytes: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(bytes.size)
        var i = 0
        while (i < bytes.size) {
            val b = bytes[i].toInt() and 0xFF
            if (b == '='.code) {
                if (i + 1 < bytes.size && bytes[i + 1] == '\r'.code.toByte() &&
                    i + 2 < bytes.size && bytes[i + 2] == '\n'.code.toByte()
                ) {
                    i += 3
                    continue
                }
                if (i + 1 < bytes.size && bytes[i + 1] == '\n'.code.toByte()) {
                    i += 2
                    continue
                }
                if (i + 2 < bytes.size) {
                    val hi = Character.digit(bytes[i + 1].toInt().toChar(), 16)
                    val lo = Character.digit(bytes[i + 2].toInt().toChar(), 16)
                    if (hi >= 0 && lo >= 0) {
                        out.write((hi shl 4) or lo)
                        i += 3
                        continue
                    }
                }
            }
            out.write(b)
            i++
        }
        return out.toByteArray()
    }

    private fun decodeTextBytes(bytes: ByteArray, mibEnum: Int?): String {
        val charset: Charset = when (mibEnum) {
            3 -> Charsets.US_ASCII
            4 -> Charsets.ISO_8859_1
            106 -> Charsets.UTF_8
            1015 -> Charsets.UTF_16
            else -> Charsets.UTF_8
        }
        return String(bytes, charset)
    }

    private fun readContentType(
        reader: PduReader,
        limit: Int = reader.length
    ): Pair<String, Map<String, String>> {
        if (reader.position >= limit) return "application/octet-stream" to emptyMap()
        val first = reader.peekByte()
        val params = mutableMapOf<String, String>()
        return when {
            first >= 0x80 -> {
                val idx = reader.readUnsignedByte() and 0x7F
                val mime = WELL_KNOWN_CONTENT_TYPES.getOrElse(idx) { "application/octet-stream" }
                mime to params
            }
            first <= 31 -> {
                val len = reader.readValueLength()
                val end = minOf(limit, reader.position + len)
                val mime = if (reader.position < end) {
                    val mediaFirst = reader.peekByte()
                    if (mediaFirst >= 0x80) {
                        val idx = reader.readUnsignedByte() and 0x7F
                        WELL_KNOWN_CONTENT_TYPES.getOrElse(idx) { "application/octet-stream" }
                    } else {
                        reader.readTextString(limit = end)
                    }
                } else {
                    "application/octet-stream"
                }
                while (reader.position < end) {
                    val paramTag = reader.readUnsignedByte()
                    when (paramTag) {
                        PARAM_CHARSET -> {
                            if (reader.position < end) {
                                val next = reader.peekByte()
                                val mib = if (next >= 0x80) {
                                    reader.readUnsignedByte() and 0x7F
                                } else {
                                    reader.readIntegerValue(limit = end).toInt()
                                }
                                params["charset"] = mib.toString()
                            }
                        }
                        PARAM_NAME, PARAM_NAME_DEP -> {
                            params["name"] = reader.readTextString(limit = end)
                        }
                        PARAM_FILENAME, PARAM_FILENAME_DEP -> {
                            params["filename"] = reader.readTextString(limit = end)
                        }
                        PARAM_CT_MR_TYPE_DEP, PARAM_TYPE -> {
                            if (reader.position < end) {
                                val next = reader.peekByte()
                                params["type"] = if (next >= 0x80) {
                                    val idx = reader.readUnsignedByte() and 0x7F
                                    WELL_KNOWN_CONTENT_TYPES.getOrElse(idx) { "" }
                                } else {
                                    reader.readTextString(limit = end)
                                }
                            }
                        }
                        PARAM_START, PARAM_START_DEP -> {
                            params["start"] = reader.readTextString(limit = end)
                        }
                        else -> {
                            if (reader.position < end) {
                                if (reader.peekByte() >= 0x80) reader.readUnsignedByte()
                                else reader.readTextString(limit = end)
                            }
                        }
                    }
                }
                reader.skipTo(end)
                mime to params
            }
            else -> {
                val mime = reader.readTextString(limit = limit)
                mime to params
            }
        }
    }

    private fun writePartContentType(out: ByteArrayOutputStream, part: MmsPartData, index: Int) {
        val mime = part.contentType.lowercase()
        val wellKnownIndex = CONTENT_TYPE_TO_INDEX[mime]
        val partName = part.name ?: part.fileName ?: "part_$index"
        val isText = mime.startsWith("text/")

        val buf = ByteArrayOutputStream()
        if (wellKnownIndex != null) {
            buf.write(wellKnownIndex or 0x80)
        } else {
            writeTextString(buf, mime)
        }

        if (isText) {
            buf.write(PARAM_CHARSET)
            buf.write(CHARSET_UTF8 or 0x80)
        }
        buf.write(PARAM_NAME_DEP)
        writeTextString(buf, partName)

        val content = buf.toByteArray()
        writeValueLength(out, content.size)
        out.write(content)
    }

    private fun writeEncodedStringValue(out: ByteArrayOutputStream, text: String, charsetMib: Int) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        val isAscii = bytes.all { (it.toInt() and 0xFF) < 0x80 }
        if (isAscii && charsetMib == CHARSET_UTF8) {
            // Even for ASCII, encoding with UTF-8 MIBenum ensures consistent round-trip
        }
        val inner = ByteArrayOutputStream()
        inner.write(charsetMib or 0x80)
        writeTextBytes(inner, bytes)
        val innerBytes = inner.toByteArray()
        writeValueLength(out, innerBytes.size)
        out.write(innerBytes)
    }

    private fun writeTextString(out: ByteArrayOutputStream, text: String) {
        writeTextBytes(out, text.toByteArray(Charsets.UTF_8))
    }

    private fun writeTextBytes(out: ByteArrayOutputStream, bytes: ByteArray) {
        if (bytes.isNotEmpty() && (bytes[0].toInt() and 0xFF) >= 0x80) {
            out.write(0x7F)
        }
        out.write(bytes)
        out.write(0x00)
    }

    private fun writeValueLength(out: ByteArrayOutputStream, length: Int) {
        if (length <= 30) {
            out.write(length)
        } else {
            out.write(31)
            writeUintvar(out, length)
        }
    }

    private fun writeUintvar(out: ByteArrayOutputStream, value: Int) {
        var v = value
        val temp = IntArray(5)
        var count = 0
        do {
            temp[count++] = v and 0x7F
            v = v ushr 7
        } while (v > 0 && count < 5)
        for (i in count - 1 downTo 0) {
            val b = if (i > 0) (temp[i] or 0x80) else temp[i]
            out.write(b)
        }
    }

    private fun writeLongInteger(out: ByteArrayOutputStream, value: Long) {
        var v = value
        val buf = ByteArray(8)
        var count = 0
        do {
            buf[count++] = (v and 0xFFL).toByte()
            v = v ushr 8
        } while (v > 0L && count < 8)
        out.write(count)
        for (i in count - 1 downTo 0) {
            out.write(buf[i].toInt() and 0xFF)
        }
    }

    private class PduReader(private val data: ByteArray) {
        var position: Int = 0
            private set

        val length: Int
            get() = data.size

        fun hasRemaining(): Boolean = position < data.size

        fun ensureAvailable(count: Int) {
            if (count < 0 || position.toLong() + count.toLong() > data.size.toLong()) {
                throw MmsPduException("Truncated MMS PDU at pos=$position, needed=$count, size=${data.size}")
            }
        }

        fun peekByte(): Int {
            ensureAvailable(1)
            return data[position].toInt() and 0xFF
        }

        fun readUnsignedByte(): Int {
            ensureAvailable(1)
            return data[position++].toInt() and 0xFF
        }

        fun readBytes(count: Int): ByteArray {
            ensureAvailable(count)
            val slice = data.copyOfRange(position, position + count)
            position += count
            return slice
        }

        fun skipBytes(count: Int) {
            ensureAvailable(count)
            position += count
        }

        fun skipTo(targetPos: Int) {
            if (targetPos < position) return
            if (targetPos > data.size) {
                throw MmsPduException("Truncated MMS PDU skipTo=$targetPos > size=${data.size}")
            }
            position = targetPos
        }

        fun readUintvar(): Int {
            var result = 0L
            for (i in 0 until 5) {
                val b = readUnsignedByte()
                result = (result shl 7) or (b and 0x7F).toLong()
                if (result > Int.MAX_VALUE) {
                    throw MmsPduException("Uintvar overflow in MMS PDU")
                }
                if ((b and 0x80) == 0) {
                    return result.toInt()
                }
            }
            throw MmsPduException("Uintvar exceeded 5 bytes in MMS PDU")
        }

        fun readValueLength(): Int {
            val first = readUnsignedByte()
            return when {
                first <= 30 -> first
                first == 31 -> {
                    val len = readUintvar()
                    if (len > MAX_VALUE_LEN) {
                        throw MmsPduException("Value length too large: $len")
                    }
                    len
                }
                else -> throw MmsPduException("Invalid Value-length token: 0x${first.toString(16)}")
            }
        }

        fun readLongInteger(): Long {
            val len = readUnsignedByte()
            if (len !in 1..8) {
                throw MmsPduException("Invalid Long-integer length: $len")
            }
            ensureAvailable(len)
            var result = 0L
            for (i in 0 until len) {
                result = (result shl 8) or (data[position++].toInt() and 0xFF).toLong()
            }
            return result
        }

        fun readIntegerValue(limit: Int = data.size): Long {
            if (position >= limit) return 0L
            val next = peekByte()
            return if (next >= 0x80) {
                (readUnsignedByte() and 0x7F).toLong()
            } else {
                readLongInteger()
            }
        }

        fun readTextString(limit: Int = data.size): String {
            if (position >= limit) return ""
            if (peekByte() == 0x7F) {
                readUnsignedByte()
            }
            val start = position
            while (position < limit && data[position] != 0.toByte()) {
                position++
            }
            val text = String(data, start, position - start, Charsets.UTF_8)
            if (position < limit && data[position] == 0.toByte()) {
                position++
            }
            return text
        }

        fun readQuotedString(limit: Int = data.size): String {
            if (position >= limit) return ""
            if (peekByte() == 0x22) readUnsignedByte()
            return readTextString(limit)
        }

        fun readEncodedStringValue(limit: Int = data.size): String {
            if (position >= limit) return ""
            val first = peekByte()
            return if (first <= 31) {
                val len = readValueLength()
                val end = minOf(limit, position + len)
                var charsetMib: Int? = null
                if (position < end) {
                    val csByte = peekByte()
                    charsetMib = if (csByte >= 0x80) {
                        readUnsignedByte() and 0x7F
                    } else {
                        readIntegerValue(end).toInt()
                    }
                }
                if (position < end && peekByte() == 0x7F) readUnsignedByte()
                val start = position
                while (position < end && data[position] != 0.toByte()) {
                    position++
                }
                val bytes = data.copyOfRange(start, position)
                skipTo(end)
                decodeTextBytes(bytes, charsetMib)
            } else {
                readTextString(limit)
            }
        }
    }
}
