package com.eli.email

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EmailMimeHelpersTest {

    @Test
    fun decodeRfc2047_decodesBase64AndQuotedPrintable() {
        val b64 = "=?UTF-8?B?SGVsbG8gV29ybGQ=?="
        val qp = "=?UTF-8?Q?Caf=C3=A9_Menu?="
        assertEquals("Hello World", EmailMimeHelpers.decodeRfc2047(b64))
        assertEquals("Café Menu", EmailMimeHelpers.decodeRfc2047(qp))
    }

    @Test
    fun parseMimeBody_extractsPlainTextAndAttachmentMetadata() {
        val raw = """
            Content-Type: multipart/mixed; boundary="abc123"

            --abc123
            Content-Type: text/plain; charset="UTF-8"
            Content-Transfer-Encoding: quoted-printable

            Hello=20Team!
            --abc123
            Content-Type: application/pdf; name="invoice.pdf"
            Content-Disposition: attachment; filename="invoice.pdf"
            Content-Transfer-Encoding: base64

            JVBERi0xLjQK
            --abc123--
        """.trimIndent()

        val parsed = EmailMimeHelpers.parseMimeBody(raw)
        assertEquals("Hello Team!", parsed.textBody)
        assertEquals(1, parsed.attachments.size)
        assertEquals("invoice.pdf", parsed.attachments.first().filename)
        assertEquals("application/pdf", parsed.attachments.first().mimeType)
        assertEquals("2", parsed.attachments.first().partSection)

        val encoded = EmailMimeHelpers.encodeAttachmentsJson(parsed.attachments)
        assertEquals(parsed.attachments, EmailMimeHelpers.decodeAttachmentsJson(encoded))
    }

    @Test
    fun parseEmailDate_supportsFoldedAndVariedRfc5322Dates() {
        val t1 = EmailMimeHelpers.parseEmailDate("Wed, 5 Nov 2026 09:15:30 +0000", fallbackMs = -1L)
        val t2 = EmailMimeHelpers.parseEmailDate("05 Nov 2026 09:15:30 +0000 (UTC)", fallbackMs = -1L)
        assertTrue(t1 > 0L)
        assertEquals(t1, t2)
    }

    @Test
    fun replyAndForwardDraftBuilders_buildExpectedRecipientsAndQuote() {
        val reply = EmailMimeHelpers.buildReplyDraft(
            fromAddr = "alice@example.com",
            toAddr = "me@example.com, bob@example.com",
            ccAddr = "carol@example.com",
            subject = "Design review",
            body = "Looks good!",
            accountEmail = "me@example.com",
            replyAll = true
        )
        assertEquals("alice@example.com", reply.to)
        assertEquals("bob@example.com, carol@example.com", reply.cc)
        assertEquals("Re: Design review", reply.subject)
        assertTrue(reply.body.contains("> Looks good!"))

        val fwd = EmailMimeHelpers.buildForwardDraft("alice@example.com", "Design review", "Looks good!")
        assertEquals("", fwd.to)
        assertEquals("Fwd: Design review", fwd.subject)
        assertTrue(fwd.body.contains("Forwarded message"))
    }

    @Test
    fun smtpBuilder_sanitizesHeadersAndDotStuffsBody() {
        val msg = EmailMimeHelpers.buildSmtpRawMessage(
            fromEmail = "me@example.com",
            toEmail = "bob@example.com",
            ccEmail = "",
            subject = "Line1\r\nBcc: evil@example.com",
            body = ".\nHello\n.world",
            rfcDate = "Wed, 5 Nov 2026 09:15:30 +0000"
        )
        assertTrue(!msg.contains("\r\nBcc:"))
        assertTrue(msg.contains("..\r\nHello\r\n..world"))
    }
}
