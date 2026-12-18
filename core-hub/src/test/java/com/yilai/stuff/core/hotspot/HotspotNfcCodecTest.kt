package com.yilai.stuff.core.hotspot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HotspotNfcCodecTest {

    @Test
    fun selectAidApduMatchesExpectedAid() {
        assertTrue(HotspotNfcCodec.isSelectAid(HotspotNfcCodec.SELECT_AID_APDU))
        assertFalse(HotspotNfcCodec.isSelectAid(byteArrayOf(0x00, 0xA4.toByte(), 0x04, 0x00, 0x02, 0x01, 0x02)))
        assertTrue(HotspotNfcCodec.isGetCreds(HotspotNfcCodec.GET_CREDS_APDU))
    }

    @Test
    fun encodeAndDecodeRespectsSingleApduLimit() {
        val longName = "VeryLongStuffPhoneHotspotName".repeat(12)
        val payload = HotspotNfcPayload(
            ssid = "AndroidShare_1234",
            passphrase = "secret-passphrase-99",
            hostIp = "192.168.43.1",
            name = longName,
            httpPort = 8080,
            socksPort = 1080,
            dnsPort = 5353
        )
        val encoded = HotspotNfcCodec.encode(payload)
        assertTrue("Encoded APDU payload must fit <= 230 bytes, was ${encoded.size}", encoded.size <= 230)

        val decoded = HotspotNfcCodec.decode(encoded)
        assertNotNull(decoded)
        assertEquals("AndroidShare_1234", decoded!!.ssid)
        assertEquals("secret-passphrase-99", decoded.passphrase)
        assertEquals("192.168.43.1", decoded.hostIp)
        assertEquals(8080, decoded.httpPort)
        assertEquals(1080, decoded.socksPort)
        assertEquals(5353, decoded.dnsPort)
    }

    @Test
    fun malformedOrIncompletePayloadsReturnNull() {
        assertNull(HotspotNfcCodec.decode(ByteArray(0)))
        assertNull(HotspotNfcCodec.decode("not-json".toByteArray()))
        assertNull(HotspotNfcCodec.decode("""{"s":"only_ssid"}""".toByteArray()))
    }
}
