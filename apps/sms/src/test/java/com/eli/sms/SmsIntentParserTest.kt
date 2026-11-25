package com.eli.sms

import android.content.Intent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SmsIntentParserTest {

    @Test
    fun parseSendToPreservesLiteralPlusInE164() {
        val target = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SENDTO,
                dataUriString = "sms:+1-555-0100"
            )
        )
        assertTrue(target is SmsNavTarget.Compose)
        val compose = target as SmsNavTarget.Compose
        assertEquals(listOf("+1-555-0100"), compose.recipients)
        assertEquals("", compose.body)
    }

    @Test
    fun parseSendToDecodesPercentEncodedRecipientAndBodyAndPreservesPlusText() {
        val target = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SENDTO,
                dataUriString = "smsto:%2B15551234567?body=C%2B%2B%20is%20great%20100%25+test"
            )
        )
        val compose = target as SmsNavTarget.Compose
        assertEquals(listOf("+15551234567"), compose.recipients)
        assertEquals("C++ is great 100%+test", compose.body)
    }

    @Test
    fun parseSendToMultipleRecipientsCommaSemicolonDeduplicated() {
        val target = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SENDTO,
                dataUriString = "mms:111,222;333,111?body=Group%20Chat"
            )
        )
        val compose = target as SmsNavTarget.Compose
        assertEquals(listOf("111", "222", "333"), compose.recipients)
        assertEquals("Group Chat", compose.body)
    }

    @Test
    fun parseSendToWithDoubleSlashAuthorityPrefix() {
        val target = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SENDTO,
                dataUriString = "mmsto://+447700900077"
            )
        )
        val compose = target as SmsNavTarget.Compose
        assertEquals(listOf("+447700900077"), compose.recipients)
    }

    @Test
    fun parseSendToEmptyUriOpensComposeSafely() {
        val target = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SENDTO,
                dataUriString = "smsto:"
            )
        )
        val compose = target as SmsNavTarget.Compose
        assertTrue(compose.recipients.isEmpty())
        assertEquals("", compose.body)
    }

    @Test
    fun parseSendToMalformedPercentEncodingDoesNotThrow() {
        val target = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SENDTO,
                dataUriString = "smsto:12345?body=100%ZZ%"
            )
        )
        val compose = target as SmsNavTarget.Compose
        assertEquals(listOf("12345"), compose.recipients)
        assertEquals("100%ZZ%", compose.body)
    }

    @Test
    fun parseSendToSmsBodyExtraFallbackVsQueryPriority() {
        val fromExtra = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SENDTO,
                dataUriString = "smsto:5550101",
                smsBodyExtra = "From extra"
            )
        ) as SmsNavTarget.Compose
        assertEquals("From extra", fromExtra.body)

        val fromQuery = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SENDTO,
                dataUriString = "smsto:5550101?body=From%20query",
                smsBodyExtra = "From extra"
            )
        ) as SmsNavTarget.Compose
        assertEquals("From query", fromQuery.body)
    }

    @Test
    fun parseActionSendAndSendMultipleWithAttachments() {
        val single = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SEND,
                dataUriString = null,
                extraText = "Check this out",
                streamUris = listOf("content://media/external/images/1")
            )
        ) as SmsNavTarget.Compose
        assertEquals("Check this out", single.body)
        assertEquals(listOf("content://media/external/images/1"), single.attachmentUris)

        val multi = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_SEND_MULTIPLE,
                dataUriString = null,
                addressExtra = "+15550199",
                streamUris = listOf("content://media/1", "content://media/2")
            )
        ) as SmsNavTarget.Compose
        assertEquals(listOf("+15550199"), multi.recipients)
        assertEquals(listOf("content://media/1", "content://media/2"), multi.attachmentUris)
    }

    @Test
    fun parseNotificationTapExtrasAndDefaultInbox() {
        val threadTarget = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_VIEW,
                dataUriString = "stuff-sms://thread/42",
                threadIdExtra = 42L,
                addressExtra = "+15550142"
            )
        )
        assertEquals(SmsNavTarget.OpenThread(42L, "+15550142"), threadTarget)

        val inboxTarget = SmsIntentParser.parse(
            SmsRawIntentData(
                action = Intent.ACTION_MAIN,
                dataUriString = null,
                threadIdExtra = -1L
            )
        )
        assertEquals(SmsNavTarget.Inbox, inboxTarget)
    }
}
