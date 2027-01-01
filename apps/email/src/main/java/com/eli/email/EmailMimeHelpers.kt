package com.eli.email

import java.io.ByteArrayOutputStream
import java.nio.charset.Charset
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Locale

data class EmailAttachmentMeta(
    val filename: String,
    val mimeType: String,
    val partSection: String,
    val encoding: String,
    val sizeBytes: Int = 0
)

data class OutboundAttachment(
    val filename: String,
    val mimeType: String,
    val bytes: ByteArray
)

data class ParsedEmailBody(
    val textBody: String,
    val attachments: List<EmailAttachmentMeta>
)

data class ReplyDraft(
    val to: String,
    val cc: String,
    val subject: String,
    val body: String
)

object EmailMimeHelpers {

    private val ENCODED_WORD_REGEX = Regex("""=\?([^?]+)\?([BQbq])\?([^?]*)\?=""")

    fun unfoldHeaders(raw: String): String =
        raw.replace("\r\n", "\n").replace(Regex("\n[ \t]+"), " ")

    fun decodeRfc2047(raw: String): String {
        if (!raw.contains("=?")) return raw.trim()
        val collapsed = raw.replace(Regex("""\?=\s+=\?"""), "?==?")
        return ENCODED_WORD_REGEX.replace(collapsed) { match ->
            val charsetName = match.groupValues[1].trim()
            val encoding = match.groupValues[2].uppercase(Locale.US)
            val payload = match.groupValues[3]
            val cs = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
            when (encoding) {
                "B" -> runCatching {
                    String(Base64.getMimeDecoder().decode(payload), cs)
                }.getOrDefault(match.value)
                "Q" -> decodeQuotedPrintable(payload.replace('_', ' '), charsetName)
                else -> match.value
            }
        }.trim()
    }

    fun decodeQuotedPrintable(raw: String, charsetName: String = "UTF-8"): String {
        val cleaned = raw.replace("=\r\n", "").replace("=\n", "")
        val out = ByteArrayOutputStream(cleaned.length)
        var i = 0
        while (i < cleaned.length) {
            val ch = cleaned[i]
            if (ch == '=' && i + 2 < cleaned.length) {
                val hex = cleaned.substring(i + 1, i + 3)
                val b = hex.toIntOrNull(16)
                if (b != null) {
                    out.write(b)
                    i += 3
                    continue
                }
            }
            out.write(ch.code and 0xFF)
            i++
        }
        val cs = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        return String(out.toByteArray(), cs)
    }

    fun decodeBase64Bytes(raw: String): ByteArray =
        runCatching {
            Base64.getMimeDecoder().decode(raw.replace(Regex("\\s+"), ""))
        }.getOrDefault(ByteArray(0))

    fun decodeBase64Text(raw: String, charsetName: String = "UTF-8"): String {
        val bytes = decodeBase64Bytes(raw)
        if (bytes.isEmpty()) return ""
        val cs = runCatching { Charset.forName(charsetName) }.getOrDefault(Charsets.UTF_8)
        return String(bytes, cs)
    }

    fun parseEmailDate(raw: String, fallbackMs: Long = System.currentTimeMillis()): Long {
        val trimmed = raw.substringBefore(" (").trim()
        if (trimmed.isEmpty()) return fallbackMs
        val formats = listOf(
            "EEE, dd MMM yyyy HH:mm:ss Z",
            "EEE, d MMM yyyy HH:mm:ss Z",
            "dd MMM yyyy HH:mm:ss Z",
            "d MMM yyyy HH:mm:ss Z",
            "EEE, dd MMM yyyy HH:mm Z",
            "EEE, d MMM yyyy HH:mm Z",
            "EEE, dd MMM yyyy HH:mm:ss z",
            "dd MMM yyyy HH:mm:ss z"
        )
        for (fmt in formats) {
            runCatching {
                val parsed = SimpleDateFormat(fmt, Locale.US).parse(trimmed)
                if (parsed != null) return parsed.time
            }
        }
        return fallbackMs
    }

    fun parseMimeBody(rawMime: String): ParsedEmailBody {
        val normalized = rawMime.replace("\r\n", "\n")
        val splitIdx = normalized.indexOf("\n\n")
        if (splitIdx < 0) {
            return ParsedEmailBody(stripHtmlIfNeeded(normalized.trim(), isHtml = false), emptyList())
        }
        val headerBlock = unfoldHeaders(normalized.substring(0, splitIdx))
        val bodyBlock = normalized.substring(splitIdx + 2)
        val contentType = extractHeader(headerBlock, "Content-Type").ifBlank { "text/plain" }
        val encoding = extractHeader(headerBlock, "Content-Transfer-Encoding").lowercase(Locale.US)
        val boundary = extractParam(contentType, "boundary")

        if (contentType.lowercase(Locale.US).startsWith("multipart/") && boundary.isNotBlank()) {
            val parts = splitMultipart(bodyBlock, boundary)
            var plainText: String? = null
            var htmlText: String? = null
            val attachments = mutableListOf<EmailAttachmentMeta>()

            parts.forEachIndexed { idx, partRaw ->
                val partSection = (idx + 1).toString()
                val pSplit = partRaw.indexOf("\n\n")
                val pHeaders = if (pSplit >= 0) unfoldHeaders(partRaw.substring(0, pSplit)) else ""
                val pBody = if (pSplit >= 0) partRaw.substring(pSplit + 2) else partRaw
                val pType = extractHeader(pHeaders, "Content-Type").ifBlank { "text/plain" }
                val pMime = pType.substringBefore(';').trim().lowercase(Locale.US)
                val pEncoding = extractHeader(pHeaders, "Content-Transfer-Encoding").lowercase(Locale.US)
                val pDisp = extractHeader(pHeaders, "Content-Disposition")
                val pCharset = extractParam(pType, "charset").ifBlank { "UTF-8" }
                val filename = extractParam(pDisp, "filename")
                    .ifBlank { extractParam(pType, "name") }
                    .let(::decodeRfc2047)

                if (pMime.startsWith("multipart/")) {
                    val nested = parseMimeBody(partRaw)
                    if (plainText.isNullOrBlank() && nested.textBody.isNotBlank()) {
                        plainText = nested.textBody
                    }
                    attachments.addAll(
                        nested.attachments.mapIndexed { subIdx, att ->
                            att.copy(partSection = "$partSection.${subIdx + 1}")
                        }
                    )
                } else if (filename.isNotBlank() || pDisp.lowercase(Locale.US).startsWith("attachment")) {
                    attachments.add(
                        EmailAttachmentMeta(
                            filename = filename.ifBlank { "attachment-$partSection" },
                            mimeType = pMime.ifBlank { "application/octet-stream" },
                            partSection = partSection,
                            encoding = pEncoding.ifBlank { "base64" },
                            sizeBytes = pBody.trim().length
                        )
                    )
                } else if (pMime == "text/plain" && plainText == null) {
                    plainText = decodeTextPayload(pBody, pEncoding, pCharset).trim()
                } else if (pMime == "text/html" && htmlText == null) {
                    htmlText = stripHtmlIfNeeded(decodeTextPayload(pBody, pEncoding, pCharset), isHtml = true).trim()
                }
            }

            val resolved = plainText?.takeIf { it.isNotBlank() }
                ?: htmlText?.takeIf { it.isNotBlank() }
                ?: "(Empty body)"
            return ParsedEmailBody(resolved, attachments)
        }

        val charset = extractParam(contentType, "charset").ifBlank { "UTF-8" }
        val mime = contentType.substringBefore(';').trim().lowercase(Locale.US)
        val decoded = decodeTextPayload(bodyBlock, encoding, charset)
        val text = stripHtmlIfNeeded(decoded, isHtml = mime == "text/html").trim()
        return ParsedEmailBody(text.ifBlank { "(Empty body)" }, emptyList())
    }

    fun decodeTextPayload(body: String, encoding: String, charsetName: String = "UTF-8"): String {
        return when (encoding.trim().lowercase(Locale.US)) {
            "base64" -> decodeBase64Text(body, charsetName)
            "quoted-printable" -> decodeQuotedPrintable(body, charsetName)
            else -> body
        }
    }

    private fun stripHtmlIfNeeded(raw: String, isHtml: Boolean): String {
        if (!isHtml && !raw.contains("<html", ignoreCase = true) && !raw.contains("<div", ignoreCase = true)) {
            return raw
        }
        return raw
            .replace(Regex("(?is)<style.*?>.*?</style>"), " ")
            .replace(Regex("(?is)<script.*?>.*?</script>"), " ")
            .replace(Regex("(?i)<br\\s*/?>"), "\n")
            .replace(Regex("(?i)</p>|</div>|</tr>|</li>"), "\n")
            .replace(Regex("<[^>]+>"), " ")
            .replace("&nbsp;", " ")
            .replace("&amp;", "&")
            .replace("&lt;", "<")
            .replace("&gt;", ">")
            .replace(Regex("[ \t]+"), " ")
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    private fun splitMultipart(body: String, boundary: String): List<String> {
        val marker = "--$boundary"
        return body.split(marker)
            .drop(1)
            .map { it.trimStart('\r', '\n') }
            .filter { it.isNotBlank() && !it.startsWith("--") }
    }

    fun extractHeader(unfoldedHeaders: String, name: String): String {
        val match = Regex("(?im)^${Regex.escape(name)}:\\s*(.+)$").find(unfoldedHeaders)
        return match?.groupValues?.get(1)?.trim().orEmpty()
    }

    fun extractParam(headerValue: String, paramName: String): String {
        val match = Regex("""(?i)\b${Regex.escape(paramName)}\s*=\s*(?:"([^"]*)"|([^;\s]+))""").find(headerValue)
        return (match?.groupValues?.get(1)?.takeIf { it.isNotEmpty() } ?: match?.groupValues?.get(2)).orEmpty().trim()
    }

    fun extractBareEmail(raw: String): String {
        val cleaned = sanitizeHeader(raw)
        val angleMatch = Regex("""<([^>]+)>""").find(cleaned)
        val candidate = (angleMatch?.groupValues?.get(1) ?: cleaned).trim()
        return candidate.replace("<", "").replace(">", "").trim()
    }

    fun sanitizeAttachmentFilename(raw: String): String {
        val stripped = raw
            .replace('\\', '_')
            .replace('/', '_')
            .replace(Regex("[^A-Za-z0-9._-]"), "_")
            .replace(Regex("\\.{2,}"), "_")
            .trim('_', '.')
        return stripped.ifBlank { "attachment" }
    }

    fun encodeAttachmentsJson(items: List<EmailAttachmentMeta>): String {
        if (items.isEmpty()) return ""
        return items.joinToString(prefix = "[", postfix = "]", separator = ",") { att ->
            "{\"filename\":\"${escapeJson(att.filename)}\",\"mimeType\":\"${escapeJson(att.mimeType)}\",\"partSection\":\"${escapeJson(att.partSection)}\",\"encoding\":\"${escapeJson(att.encoding)}\",\"sizeBytes\":${att.sizeBytes}}"
        }
    }

    fun decodeAttachmentsJson(raw: String): List<EmailAttachmentMeta> {
        if (raw.isBlank()) return emptyList()
        val objects = splitTopLevelJsonObjects(raw)
        return objects.mapNotNull { obj ->
            val fn = extractJsonString(obj, "filename") ?: return@mapNotNull null
            val mime = extractJsonString(obj, "mimeType") ?: "application/octet-stream"
            val part = extractJsonString(obj, "partSection") ?: "1"
            val enc = extractJsonString(obj, "encoding") ?: "base64"
            val size = Regex(""""sizeBytes"\s*:\s*(\d+)""").find(obj)?.groupValues?.get(1)?.toIntOrNull() ?: 0
            EmailAttachmentMeta(fn, mime, part, enc, size)
        }
    }

    private fun splitTopLevelJsonObjects(raw: String): List<String> {
        val objects = mutableListOf<String>()
        var inString = false
        var escaped = false
        var depth = 0
        var startIdx = -1
        for (i in raw.indices) {
            val ch = raw[i]
            if (inString) {
                when {
                    escaped -> escaped = false
                    ch == '\\' -> escaped = true
                    ch == '"' -> inString = false
                }
            } else {
                when (ch) {
                    '"' -> inString = true
                    '{' -> {
                        if (depth == 0) startIdx = i
                        depth++
                    }
                    '}' -> {
                        if (depth > 0) {
                            depth--
                            if (depth == 0 && startIdx >= 0) {
                                objects.add(raw.substring(startIdx, i + 1))
                                startIdx = -1
                            }
                        }
                    }
                }
            }
        }
        return objects
    }

    private fun extractJsonString(obj: String, key: String): String? {
        val m = Regex(""""${Regex.escape(key)}"\s*:\s*"((?:[^"\\]|\\.)*)"""").find(obj) ?: return null
        return m.groupValues[1].replace("\\\"", "\"").replace("\\\\", "\\")
    }

    private fun escapeJson(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")

    fun buildReplyDraft(
        fromAddr: String,
        toAddr: String,
        ccAddr: String,
        subject: String,
        body: String,
        accountEmail: String,
        replyAll: Boolean
    ): ReplyDraft {
        val cleanSubject = if (subject.trim().lowercase(Locale.US).startsWith("re:")) {
            subject.trim()
        } else {
            "Re: ${subject.trim()}"
        }
        val quoted = body.lines().joinToString("\n") { "> $it" }
        val replyBody = "\n\nOn reply from $fromAddr:\n$quoted"
        if (!replyAll) {
            return ReplyDraft(to = fromAddr.trim(), cc = "", subject = cleanSubject, body = replyBody)
        }
        val self = accountEmail.trim().lowercase(Locale.US)
        val extraRecipients = (toAddr.split(',') + ccAddr.split(','))
            .map { it.trim() }
            .filter {
                it.isNotEmpty() &&
                    (self.isEmpty() || !it.lowercase(Locale.US).contains(self)) &&
                    !it.equals(fromAddr.trim(), ignoreCase = true)
            }
            .distinct()
        return ReplyDraft(
            to = fromAddr.trim(),
            cc = extraRecipients.joinToString(", "),
            subject = cleanSubject,
            body = replyBody
        )
    }

    fun buildForwardDraft(fromAddr: String, subject: String, body: String): ReplyDraft {
        val cleanSubject = if (subject.trim().lowercase(Locale.US).startsWith("fwd:")) {
            subject.trim()
        } else {
            "Fwd: ${subject.trim()}"
        }
        val fwdBody = "\n\n---------- Forwarded message ----------\nFrom: $fromAddr\nSubject: $subject\n\n$body"
        return ReplyDraft(to = "", cc = "", subject = cleanSubject, body = fwdBody)
    }

    fun sanitizeHeader(value: String): String =
        value.replace("\r", " ").replace("\n", " ").trim()

    fun encodeSubjectHeader(subject: String): String {
        val clean = sanitizeHeader(subject)
        val needsEncoding = clean.any { it.code > 126 }
        if (!needsEncoding) return clean
        val b64 = Base64.getEncoder().encodeToString(clean.toByteArray(Charsets.UTF_8))
        return "=?UTF-8?B?$b64?="
    }

    fun dotStuffSmtpBody(raw: String): String {
        val crlf = raw.replace("\r\n", "\n").replace("\r", "\n").replace("\n", "\r\n")
        val stuffed = crlf.replace("\r\n.", "\r\n..")
        return if (stuffed.startsWith(".")) ".$stuffed" else stuffed
    }

    fun buildSmtpRawMessage(
        fromEmail: String,
        toEmail: String,
        ccEmail: String,
        subject: String,
        body: String,
        rfcDate: String,
        attachments: List<OutboundAttachment> = emptyList()
    ): String = buildString {
        append("From: <").append(sanitizeHeader(fromEmail)).append(">\r\n")
        append("To: ").append(sanitizeHeader(toEmail)).append("\r\n")
        if (ccEmail.isNotBlank()) {
            append("Cc: ").append(sanitizeHeader(ccEmail)).append("\r\n")
        }
        append("Subject: ").append(encodeSubjectHeader(subject)).append("\r\n")
        append("Date: ").append(sanitizeHeader(rfcDate)).append("\r\n")
        append("MIME-Version: 1.0\r\n")

        if (attachments.isEmpty()) {
            append("Content-Type: text/plain; charset=UTF-8\r\n\r\n")
            append(dotStuffSmtpBody(body))
        } else {
            val boundary = "stuff_bound_${System.nanoTime()}"
            append("Content-Type: multipart/mixed; boundary=\"$boundary\"\r\n\r\n")
            append("--$boundary\r\n")
            append("Content-Type: text/plain; charset=UTF-8\r\n")
            append("Content-Transfer-Encoding: 8bit\r\n\r\n")
            append(dotStuffSmtpBody(body))
            append("\r\n")
            attachments.forEach { att ->
                val safeName = sanitizeHeader(att.filename).replace("\"", "")
                val b64 = Base64.getMimeEncoder(76, "\r\n".toByteArray()).encodeToString(att.bytes)
                append("--$boundary\r\n")
                append("Content-Type: ${sanitizeHeader(att.mimeType)}; name=\"$safeName\"\r\n")
                append("Content-Disposition: attachment; filename=\"$safeName\"\r\n")
                append("Content-Transfer-Encoding: base64\r\n\r\n")
                append(b64).append("\r\n")
            }
            append("--$boundary--\r\n")
        }
    }

    fun mapRemoteFolder(imapHost: String, logicalFolder: String): String {
        val host = imapHost.lowercase(Locale.US)
        return when (logicalFolder) {
            "Sent" -> when {
                "gmail" in host -> "[Gmail]/Sent Mail"
                "icloud" in host || "me.com" in host -> "Sent Messages"
                else -> "Sent"
            }
            "Trash" -> when {
                "gmail" in host -> "[Gmail]/Trash"
                "outlook" in host || "office365" in host -> "Deleted"
                "icloud" in host || "me.com" in host -> "Deleted Messages"
                else -> "Trash"
            }
            else -> logicalFolder
        }
    }
}
