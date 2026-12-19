package com.eli.email

import android.util.Base64
import com.yilai.stuff.vault.VaultCrypto
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.net.InetSocketAddress
import java.net.Socket
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

data class EmailProviderPreset(
    val name: String,
    val imapHost: String,
    val imapPort: Int,
    val smtpHost: String,
    val smtpPort: Int,
    val smtpStartTls: Boolean
)

val EMAIL_PRESETS = listOf(
    EmailProviderPreset("Gmail", "imap.gmail.com", 993, "smtp.gmail.com", 465, false),
    EmailProviderPreset("Outlook", "outlook.office365.com", 993, "smtp.office365.com", 587, true),
    EmailProviderPreset("iCloud", "imap.mail.me.com", 993, "smtp.mail.me.com", 587, true),
    EmailProviderPreset("Fastmail", "imap.fastmail.com", 993, "smtp.fastmail.com", 465, false),
    EmailProviderPreset("Custom", "", 993, "", 465, false)
)

object ImapSmtpClient {

    suspend fun fetchRecent(
        account: EmailAccountEntity,
        folder: String = "INBOX",
        limit: Int = 25
    ): List<EmailMessageEntity> = withContext(Dispatchers.IO) {
        val password = VaultCrypto.decryptString(account.encryptedPassword)
        val remoteFolder = EmailMimeHelpers.mapRemoteFolder(account.imapHost, folder)
        val socket = (SSLSocketFactory.getDefault().createSocket() as SSLSocket).apply {
            connect(InetSocketAddress(account.imapHost, account.imapPort), 12_000)
            soTimeout = 15_000
            startHandshake()
        }
        socket.use { sock ->
            val reader = BufferedReader(InputStreamReader(BufferedInputStream(sock.getInputStream()), Charsets.UTF_8))
            val writer = PrintWriter(OutputStreamWriter(BufferedOutputStream(sock.getOutputStream()), Charsets.UTF_8), true)
            var tagNum = 1
            fun nextTag() = "A${tagNum++}"

            fun readUntilTagged(tag: String): List<String> {
                val lines = mutableListOf<String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    lines.add(line)
                    if (line.startsWith("$tag ")) break
                }
                return lines
            }

            reader.readLine() // greeting

            val loginTag = nextTag()
            val escUser = account.email.replace("\\", "\\\\").replace("\"", "\\\"")
            val escPass = password.replace("\\", "\\\\").replace("\"", "\\\"")
            writer.print("$loginTag LOGIN \"$escUser\" \"$escPass\"\r\n")
            writer.flush()
            val loginResp = readUntilTagged(loginTag)
            if (loginResp.lastOrNull()?.startsWith("$loginTag OK") != true) {
                error("IMAP login failed: ${loginResp.lastOrNull().orEmpty()}")
            }

            val selTag = nextTag()
            val escFolder = remoteFolder.replace("\\", "\\\\").replace("\"", "\\\"")
            writer.print("$selTag SELECT \"$escFolder\"\r\n")
            writer.flush()
            val selResp = readUntilTagged(selTag)
            val selStatus = selResp.lastOrNull().orEmpty()
            if (!selStatus.startsWith("$selTag OK")) {
                val outTag = nextTag()
                writer.print("$outTag LOGOUT\r\n"); writer.flush()
                if (folder != "INBOX") return@withContext emptyList()
                error("IMAP SELECT $remoteFolder failed: $selStatus")
            }

            val exists = selResp.firstOrNull { it.contains(" EXISTS") }
                ?.removePrefix("* ")?.substringBefore(" EXISTS")?.trim()?.toIntOrNull() ?: 0
            if (exists <= 0) {
                val outTag = nextTag()
                writer.print("$outTag LOGOUT\r\n"); writer.flush()
                return@withContext emptyList()
            }

            val startSeq = (exists - limit + 1).coerceAtLeast(1)
            val fetchTag = nextTag()
            writer.print("$fetchTag FETCH $startSeq:$exists (UID FLAGS BODY.PEEK[]<0.65536>)\r\n")
            writer.flush()
            val fetchLines = readUntilTagged(fetchTag)

            val outTag = nextTag()
            writer.print("$outTag LOGOUT\r\n"); writer.flush()

            parseImapFetch(account.id, folder, fetchLines)
        }
    }

    suspend fun downloadAttachmentBytes(
        account: EmailAccountEntity,
        folder: String,
        uid: Long,
        partSection: String,
        encoding: String
    ): ByteArray = withContext(Dispatchers.IO) {
        val password = VaultCrypto.decryptString(account.encryptedPassword)
        val remoteFolder = EmailMimeHelpers.mapRemoteFolder(account.imapHost, folder)
        val socket = (SSLSocketFactory.getDefault().createSocket() as SSLSocket).apply {
            connect(InetSocketAddress(account.imapHost, account.imapPort), 12_000)
            soTimeout = 20_000
            startHandshake()
        }
        socket.use { sock ->
            val reader = BufferedReader(InputStreamReader(BufferedInputStream(sock.getInputStream()), Charsets.UTF_8))
            val writer = PrintWriter(OutputStreamWriter(BufferedOutputStream(sock.getOutputStream()), Charsets.UTF_8), true)
            var tagNum = 1
            fun nextTag() = "A${tagNum++}"
            fun readUntilTagged(tag: String): List<String> {
                val lines = mutableListOf<String>()
                while (true) {
                    val line = reader.readLine() ?: break
                    lines.add(line)
                    if (line.startsWith("$tag ")) break
                }
                return lines
            }

            reader.readLine()
            val loginTag = nextTag()
            val escUser = account.email.replace("\\", "\\\\").replace("\"", "\\\"")
            val escPass = password.replace("\\", "\\\\").replace("\"", "\\\"")
            writer.print("$loginTag LOGIN \"$escUser\" \"$escPass\"\r\n"); writer.flush()
            val loginResp = readUntilTagged(loginTag)
            if (loginResp.lastOrNull()?.startsWith("$loginTag OK") != true) {
                error("IMAP login failed")
            }

            val selTag = nextTag()
            val escFolder = remoteFolder.replace("\\", "\\\\").replace("\"", "\\\"")
            writer.print("$selTag SELECT \"$escFolder\"\r\n"); writer.flush()
            val selResp = readUntilTagged(selTag)
            if (selResp.lastOrNull()?.startsWith("$selTag OK") != true) {
                error("Folder not available")
            }

            val fetchTag = nextTag()
            writer.print("$fetchTag UID FETCH $uid BODY.PEEK[$partSection]\r\n"); writer.flush()
            val lines = readUntilTagged(fetchTag)
            val outTag = nextTag()
            writer.print("$outTag LOGOUT\r\n"); writer.flush()

            val joined = lines.joinToString("\n")
            val rawPart = joined.substringAfter("BODY[$partSection]", "")
                .substringAfter("\n", "")
                .substringBeforeLast(")", "")
                .trim()
            if (encoding.equals("base64", ignoreCase = true)) {
                EmailMimeHelpers.decodeBase64Bytes(rawPart)
            } else {
                rawPart.toByteArray(Charsets.UTF_8)
            }
        }
    }

    private fun parseImapFetch(
        accountId: Long,
        folder: String,
        lines: List<String>
    ): List<EmailMessageEntity> {
        val result = mutableListOf<EmailMessageEntity>()
        val joined = lines.joinToString("\n")
        val blocks = joined.split(Regex("(?=\\* \\d+ FETCH )"))
        for (block in blocks) {
            if (!block.startsWith("* ")) continue
            val uid = Regex("UID (\\d+)").find(block)?.groupValues?.get(1)?.toLongOrNull() ?: continue
            val isRead = block.contains("\\Seen", ignoreCase = true)
            val isStarred = block.contains("\\Flagged", ignoreCase = true)
            val rawPayload = block.substringAfter("BODY[]", "")
                .substringAfter("\n", "")
                .substringBeforeLast(")", "")
            val splitIdx = rawPayload.indexOf("\n\n")
            val rawHeaders = if (splitIdx >= 0) EmailMimeHelpers.unfoldHeaders(rawPayload.substring(0, splitIdx)) else EmailMimeHelpers.unfoldHeaders(block)
            val from = EmailMimeHelpers.decodeRfc2047(EmailMimeHelpers.extractHeader(rawHeaders, "From"))
            val to = EmailMimeHelpers.decodeRfc2047(EmailMimeHelpers.extractHeader(rawHeaders, "To"))
            val cc = EmailMimeHelpers.decodeRfc2047(EmailMimeHelpers.extractHeader(rawHeaders, "Cc"))
            val subject = EmailMimeHelpers.decodeRfc2047(EmailMimeHelpers.extractHeader(rawHeaders, "Subject"))
                .ifBlank { "(No subject)" }
            val dateStr = EmailMimeHelpers.extractHeader(rawHeaders, "Date")
            val parsedBody = EmailMimeHelpers.parseMimeBody(rawPayload)
            val cleanBody = parsedBody.textBody.replace(Regex("\\s+"), " ").trim()
            val snippet = cleanBody.take(140)
            result.add(
                EmailMessageEntity(
                    key = "$accountId:$folder:$uid",
                    accountId = accountId,
                    folder = folder,
                    uid = uid,
                    fromAddr = from.ifBlank { "Unknown sender" },
                    toAddr = to,
                    subject = subject,
                    snippet = snippet.ifBlank { dateStr },
                    body = parsedBody.textBody,
                    dateMs = EmailMimeHelpers.parseEmailDate(dateStr),
                    isRead = isRead,
                    isStarred = isStarred,
                    ccAddr = cc,
                    attachmentsJson = EmailMimeHelpers.encodeAttachmentsJson(parsedBody.attachments)
                )
            )
        }
        return result.sortedByDescending { it.uid }
    }

    suspend fun sendEmail(
        account: EmailAccountEntity,
        to: String,
        subject: String,
        body: String,
        cc: String = "",
        attachments: List<OutboundAttachment> = emptyList()
    ) = withContext(Dispatchers.IO) {
        val password = VaultCrypto.decryptString(account.encryptedPassword)
        val rawSocket: Socket = if (account.smtpStartTls) {
            Socket().apply {
                connect(InetSocketAddress(account.smtpHost, account.smtpPort), 12_000)
                soTimeout = 15_000
            }
        } else {
            (SSLSocketFactory.getDefault().createSocket() as SSLSocket).apply {
                connect(InetSocketAddress(account.smtpHost, account.smtpPort), 12_000)
                soTimeout = 15_000
                startHandshake()
            }
        }
        rawSocket.use { initial ->
            var sock = initial
            var reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
            var writer = PrintWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8), true)

            fun readSmtpReply(): String {
                val sb = StringBuilder()
                while (true) {
                    val line = reader.readLine() ?: break
                    sb.append(line).append('\n')
                    if (line.length >= 4 && line[3] == ' ') break
                }
                return sb.toString()
            }

            fun cmd(line: String): String {
                writer.print("$line\r\n"); writer.flush()
                return readSmtpReply()
            }

            readSmtpReply() // 220
            cmd("EHLO stuff.local")
            if (account.smtpStartTls) {
                val st = cmd("STARTTLS")
                if (!st.startsWith("220")) error("STARTTLS failed: $st")
                val tls = ((SSLSocketFactory.getDefault() as SSLSocketFactory).createSocket(sock, account.smtpHost, account.smtpPort, true) as SSLSocket)
                tls.soTimeout = 15_000
                tls.startHandshake()
                sock = tls
                reader = BufferedReader(InputStreamReader(sock.getInputStream(), Charsets.UTF_8))
                writer = PrintWriter(OutputStreamWriter(sock.getOutputStream(), Charsets.UTF_8), true)
                cmd("EHLO stuff.local")
            }

            val authToken = Base64.encodeToString("\u0000${account.email}\u0000$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP)
            val authResp = cmd("AUTH PLAIN $authToken")
            if (!authResp.startsWith("235")) error("SMTP auth failed: $authResp")

            val mailResp = cmd("MAIL FROM:<${EmailMimeHelpers.sanitizeHeader(account.email)}>")
            if (!mailResp.startsWith("250")) error("MAIL FROM failed: $mailResp")

            val recipients = (to.split(',') + cc.split(','))
                .map { EmailMimeHelpers.sanitizeHeader(it) }
                .filter { it.contains("@") }
                .distinct()
            if (recipients.isEmpty()) error("At least one recipient email is required.")
            recipients.forEach { rcpt ->
                val rcptResp = cmd("RCPT TO:<$rcpt>")
                if (!rcptResp.startsWith("250")) error("RCPT TO failed ($rcpt): $rcptResp")
            }

            val dataResp = cmd("DATA")
            if (!dataResp.startsWith("354")) error("DATA failed: $dataResp")

            val rfcDate = SimpleDateFormat("EEE, dd MMM yyyy HH:mm:ss Z", Locale.US).format(Date())
            val rawMessage = EmailMimeHelpers.buildSmtpRawMessage(
                fromEmail = account.email,
                toEmail = to,
                ccEmail = cc,
                subject = subject,
                body = body,
                rfcDate = rfcDate,
                attachments = attachments
            )
            writer.print(rawMessage)
            writer.print("\r\n.\r\n")
            writer.flush()
            val endResp = readSmtpReply()
            if (!endResp.startsWith("250")) error("Send failed: $endResp")
            cmd("QUIT")
        }
    }
}
