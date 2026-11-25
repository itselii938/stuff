package com.eli.sms

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

class MmsPduCodecTest {

    @Test
    fun encodeAndDecodeSendReqRoundTripWithTextAndBinaryImage() {
        val jpegPayload = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte(), 1, 2, 3, 4)
        val input = MmsSendReqInput(
            transactionId = "tx-12345",
            dateSeconds = 1_700_000_123L,
            to = listOf("+15550100", "+15550200"),
            subject = "Photo update",
            parts = listOf(
                MmsPartData(
                    contentType = "text/plain",
                    name = "body.txt",
                    contentId = "<text0>",
                    contentLocation = "body.txt",
                    charsetMibEnum = MmsPduCodec.CHARSET_UTF8,
                    data = "Hello MMS 世界".toByteArray(Charsets.UTF_8),
                    text = "Hello MMS 世界"
                ),
                MmsPartData(
                    contentType = "image/jpeg",
                    name = "pic.jpg",
                    contentId = "<img0>",
                    contentLocation = "pic.jpg",
                    data = jpegPayload
                )
            ),
            useRelatedWithSmil = true
        )

        val encoded = MmsPduCodec.encodeSendReq(input)
        assertTrue(encoded.isSuccess)
        val pdu = encoded.getOrThrow()

        val decodedRes = MmsPduCodec.parseSendReq(pdu)
        assertTrue("Decode failed: ${decodedRes.exceptionOrNull()}", decodedRes.isSuccess)
        val decoded = decodedRes.getOrThrow()

        assertEquals("tx-12345", decoded.transactionId)
        assertEquals(1_700_000_123L, decoded.dateSeconds)
        assertEquals(listOf("+15550100", "+15550200"), decoded.to)
        assertEquals("Photo update", decoded.subject)
        assertEquals("application/vnd.wap.multipart.related", decoded.contentType)
        // SMIL + text + jpeg = 3 parts
        assertEquals(3, decoded.parts.size)
        assertEquals("application/smil", decoded.parts[0].contentType)
        assertEquals("text/plain", decoded.parts[1].contentType)
        assertEquals("Hello MMS 世界", decoded.parts[1].text)
        assertEquals("image/jpeg", decoded.parts[2].contentType)
        assertArrayEquals(jpegPayload, decoded.parts[2].data)
    }

    @Test
    fun parseNotificationIndExtractsFields() {
        val buf = ByteArrayOutputStream()
        // X-Mms-Message-Type: M-Notification.ind (0x82)
        buf.write(0x8C); buf.write(0x82)
        // X-Mms-Transaction-ID: "ntx99"
        buf.write(0x98); buf.write("ntx99".toByteArray()); buf.write(0x00)
        // X-Mms-MMS-Version: 1.2 (0x92)
        buf.write(0x8D); buf.write(0x92)
        // From: +15550199/TYPE=PLMN (Value-length, 0x80 Address-present, UTF-8 encoded string)
        val addrInner = ByteArrayOutputStream().apply {
            write(0x80) // address present
            val encStr = ByteArrayOutputStream().apply {
                write(0xEA) // UTF-8
                write("+15550199/TYPE=PLMN".toByteArray())
                write(0x00)
            }.toByteArray()
            write(encStr.size)
            write(encStr)
        }.toByteArray()
        buf.write(0x89)
        buf.write(addrInner.size)
        buf.write(addrInner)
        // X-Mms-Message-Size: 2048 (Long-integer: len=2, 0x08, 0x00)
        buf.write(0x8E); buf.write(0x02); buf.write(0x08); buf.write(0x00)
        // X-Mms-Content-Location: http://mmsc.example.com/msg/99
        buf.write(0x83); buf.write("http://mmsc.example.com/msg/99".toByteArray()); buf.write(0x00)

        val res = MmsPduCodec.parseNotificationInd(buf.toByteArray())
        assertTrue(res.isSuccess)
        val notif = res.getOrThrow()
        assertEquals("ntx99", notif.transactionId)
        assertEquals("+15550199", notif.from)
        assertEquals(2048L, notif.messageSize)
        assertEquals("http://mmsc.example.com/msg/99", notif.contentLocation)
    }

    @Test
    fun parseRetrieveConfDecodesHeadersAndMultipartContent() {
        val pngBytes = byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A)
        val textBytes = "Hi from MMS!".toByteArray(Charsets.UTF_8)

        val buf = ByteArrayOutputStream()
        buf.write(0x8C); buf.write(0x84) // M-Retrieve.conf
        buf.write(0x98); buf.write("rtx-1".toByteArray()); buf.write(0x00)
        buf.write(0x8D); buf.write(0x92) // v1.2
        // Date = 1_700_000_000 (0x6553F100 -> 4 bytes)
        buf.write(0x85); buf.write(4); buf.write(0x65); buf.write(0x53); buf.write(0xF1); buf.write(0x00)
        // Content-Type: application/vnd.wap.multipart.mixed (0x23 | 0x80 = 0xA3)
        buf.write(0x84); buf.write(0xA3)

        // Multipart body: 2 parts
        buf.write(2)
        // Part 1: text/plain (0x83 with charset param)
        val p1Hdr = byteArrayOf(
            0x03, // Value-length 3
            0x83.toByte(), // text/plain
            0x81.toByte(), 0xEA.toByte() // charset=UTF-8
        )
        buf.write(p1Hdr.size)
        buf.write(textBytes.size)
        buf.write(p1Hdr)
        buf.write(textBytes)

        // Part 2: image/png (0x20 | 0x80 = 0xA0)
        val p2Hdr = byteArrayOf(0xA0.toByte())
        buf.write(p2Hdr.size)
        buf.write(pngBytes.size)
        buf.write(p2Hdr)
        buf.write(pngBytes)

        val res = MmsPduCodec.parseRetrieveConf(buf.toByteArray())
        assertTrue("RetrieveConf failed: ${res.exceptionOrNull()}", res.isSuccess)
        val conf = res.getOrThrow()
        assertEquals("rtx-1", conf.transactionId)
        assertEquals(1_700_000_000L, conf.dateSeconds)
        assertEquals(2, conf.parts.size)
        assertEquals("text/plain", conf.parts[0].contentType)
        assertEquals("Hi from MMS!", conf.parts[0].text)
        assertEquals("image/png", conf.parts[1].contentType)
        assertArrayEquals(pngBytes, conf.parts[1].data)
    }

    @Test
    fun parseSendConfExtractsStatusAndMessageId() {
        val buf = ByteArrayOutputStream()
        buf.write(0x8C); buf.write(0x81) // M-Send.conf
        buf.write(0x98); buf.write("stx-7".toByteArray()); buf.write(0x00)
        buf.write(0x92); buf.write(0x80) // Response-Status: OK
        buf.write(0x8B); buf.write("msg-abc".toByteArray()); buf.write(0x00)

        val res = MmsPduCodec.parseSendConf(buf.toByteArray())
        assertTrue(res.isSuccess)
        val conf = res.getOrThrow()
        assertEquals("stx-7", conf.transactionId)
        assertEquals(0x80, conf.responseStatus)
        assertEquals("msg-abc", conf.messageId)
    }

    @Test
    fun malformedAndTruncatedPdusReturnCleanFailuresWithoutCrashing() {
        assertTrue(MmsPduCodec.parseNotificationInd(ByteArray(0)).isFailure)
        assertTrue(MmsPduCodec.parseRetrieveConf(ByteArray(0)).isFailure)
        assertTrue(MmsPduCodec.parseSendConf(ByteArray(0)).isFailure)

        // Wrong message type
        assertTrue(MmsPduCodec.parseNotificationInd(byteArrayOf(0x8C.toByte(), 0x80.toByte())).isFailure)

        // Truncated part length claiming 999999 bytes
        val truncatedRetrieve = byteArrayOf(
            0x8C.toByte(), 0x84.toByte(),
            0x84.toByte(), 0xA3.toByte(),
            0x01, // 1 part
            0x01, // header len 1
            0xFF.toByte(), 0xFF.toByte(), 0x0F // huge uintvar data len
        )
        val res = MmsPduCodec.parseRetrieveConf(truncatedRetrieve)
        assertTrue(res.isFailure)
        assertTrue(res.exceptionOrNull() is MmsPduException)
    }
}
