package com.eli.che1.shared

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Elm327ProtocolTest {

    @Test
    fun parsePid010C_handlesSpacedAndSpacelessWithEchoAndSearching() {
        val spaced = "010C\rSEARCHING...\r41 0C 1A F8\r\r>"
        assertEquals(1726, Elm327Protocol.parsePid010C(spaced))

        val spaceless = "410C0FA0>"
        assertEquals(1000, Elm327Protocol.parsePid010C(spaceless))
    }

    @Test
    fun parsePid010C_returnsNullOnNoDataOrErrors() {
        assertNull(Elm327Protocol.parsePid010C("NO DATA\r>"))
        assertNull(Elm327Protocol.parsePid010C("UNABLE TO CONNECT\r>"))
        assertNull(Elm327Protocol.parsePid010C("CAN ERROR\r>"))
        assertNull(Elm327Protocol.parsePid010C("41 0C 1A"))
    }

    @Test
    fun parsePid010D_and_parsePid0105_parseSpeedAndCoolant() {
        assertEquals(64, Elm327Protocol.parsePid010D("41 0D 40\r>"))
        assertEquals(0, Elm327Protocol.parsePid010D("410D00>"))
        assertEquals(85, Elm327Protocol.parsePid0105("41 05 7D\r>"))
        assertEquals(-40, Elm327Protocol.parsePid0105("410500>"))
        assertNull(Elm327Protocol.parsePid010D("NO DATA"))
        assertNull(Elm327Protocol.parsePid0105("STOPPED"))
    }

    @Test
    fun parseAtrv_parsesVoltageWithOrWithoutSuffix() {
        assertEquals(14.2, Elm327Protocol.parseAtrv("ATRV\r14.2V\r>") ?: 0.0, 0.001)
        assertEquals(12.6, Elm327Protocol.parseAtrv("12.6\r>") ?: 0.0, 0.001)
        assertNull(Elm327Protocol.parseAtrv("NO DATA"))
    }

    @Test
    fun parseMode03Dtcs_handlesCanCountAndLegacyKwpAndIsoTpAndAllCategories() {
        // CAN single-frame with count byte (02) -> P0300, P0420
        val canSingle = Elm327Protocol.parseMode03Dtcs("43 02 03 00 04 20\r>")
        assertEquals(listOf("P0300", "P0420"), canSingle.map { it.code })
        assertEquals(DtcCategory.POWERTRAIN, canSingle[0].category)
        assertTrue(canSingle[0].description.contains("Misfire", ignoreCase = true))

        // Legacy KWP even-byte pairs with 0000 padding -> P0133
        val legacyKwp = Elm327Protocol.parseMode03Dtcs("43 01 33 00 00 00 00\r>")
        assertEquals(listOf("P0133"), legacyKwp.map { it.code })

        // ISO-TP multi-frame with 3-hex-digit length header -> 4 DTCs across P, C, B, U
        val isoTp = """
            00A
            0: 43 04 01 33 40 35
            1: 90 00 C1 00 00 00
            >
        """.trimIndent()
        val decodedIsoTp = Elm327Protocol.parseMode03Dtcs(isoTp)
        assertEquals(listOf("P0133", "C0035", "B1000", "U0100"), decodedIsoTp.map { it.code })
        assertEquals(
            listOf(DtcCategory.POWERTRAIN, DtcCategory.CHASSIS, DtcCategory.BODY, DtcCategory.NETWORK),
            decodedIsoTp.map { it.category }
        )

        // Empty / No DTCs
        assertTrue(Elm327Protocol.parseMode03Dtcs("43 00\r>").isEmpty())
        assertTrue(Elm327Protocol.parseMode03Dtcs("43 00 00 00 00 00 00\r>").isEmpty())
        assertTrue(Elm327Protocol.parseMode03Dtcs("NO DATA\r>").isEmpty())
    }

    @Test
    fun parseMode04Clear_and_SimulatedTransport_exerciseFullProtocolFlow() = runBlocking {
        assertTrue(Elm327Protocol.parseMode04Clear("44\r>"))
        assertTrue(Elm327Protocol.parseMode04Clear("OK\r>"))
        assertFalse(Elm327Protocol.parseMode04Clear("UNABLE TO CONNECT\r>"))

        val sim = SimulatedObdTransport()
        assertTrue(sim.isSimulated)
        sim.connect()
        assertTrue(sim.isConnected)

        val initResult = Elm327Protocol.initialize(sim)
        assertTrue(initResult.isSuccess)

        val snap = Elm327Protocol.pollSnapshot(sim, nowEpochMs = 1000L)
        assertTrue((snap.rpm ?: 0) > 0)
        assertTrue(snap.isSimulated)
        assertTrue((snap.batteryVoltage ?: 0.0) > 10.0)

        val dtcsBefore = Elm327Protocol.readDtcs(sim).getOrThrow()
        assertEquals(listOf("P0300", "P0420"), dtcsBefore.map { it.code })

        val clearRes = Elm327Protocol.clearDtcs(sim)
        assertTrue(clearRes.isSuccess)

        val dtcsAfter = Elm327Protocol.readDtcs(sim).getOrThrow()
        assertTrue(dtcsAfter.isEmpty())

        sim.disconnect()
        assertFalse(sim.isConnected)
    }
}
