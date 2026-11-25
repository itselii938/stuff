package com.eli.che1.shared

import java.util.Locale
import kotlin.math.roundToInt

enum class ObdTransportMode {
    CLASSIC_RFCOMM,
    BLE_GATT,
    DEMO_SIMULATED
}

interface ObdTransport {
    val name: String
    val isConnected: Boolean
    val isSimulated: Boolean
    val mode: ObdTransportMode
    suspend fun connect()
    suspend fun sendCommand(command: String, timeoutMs: Long = 2000L): String
    suspend fun disconnect()
}

/**
 * Deterministic demo/simulated ELM327 adapter for offline testing and explicit user-triggered Demo Mode.
 * Always marked [isSimulated] = true and NEVER auto-triggered as a fallback when real Bluetooth fails.
 */
class SimulatedObdTransport(
    override val name: String = "Demo OBD-II Adapter (Simulated)",
    private val initialDtcs: List<String> = listOf("0300", "0420")
) : ObdTransport {
    override val isSimulated: Boolean = true
    override val mode: ObdTransportMode = ObdTransportMode.DEMO_SIMULATED

    private var connected = false
    private var pollTick = 0
    private val activeDtcs = initialDtcs.toMutableList()

    override val isConnected: Boolean
        get() = connected

    override suspend fun connect() {
        connected = true
        pollTick = 0
        if (activeDtcs.isEmpty()) {
            activeDtcs.addAll(initialDtcs)
        }
    }

    override suspend fun sendCommand(command: String, timeoutMs: Long): String {
        check(connected) { "Simulated OBD-II transport is not connected" }
        val normalized = command.trim().uppercase(Locale.US).replace(" ", "")
        return when (normalized) {
            "ATZ" -> "ELM327 v1.5 (SIMULATED)\r\r>"
            "ATE0", "ATL0", "ATS0", "ATSP0" -> "OK\r\r>"
            "ATRV" -> {
                val volts = 13.8 + ((pollTick % 5) * 0.1)
                String.format(Locale.US, "%.1fV\r\r>", volts)
            }
            "010C" -> {
                pollTick++
                val rpm = 820 + ((pollTick % 6) * 210)
                val scaled = rpm * 4
                val a = (scaled shr 8) and 0xFF
                val b = scaled and 0xFF
                String.format(Locale.US, "41 0C %02X %02X\r\r>", a, b)
            }
            "010D" -> {
                val speed = (pollTick % 8) * 12
                String.format(Locale.US, "41 0D %02X\r\r>", speed and 0xFF)
            }
            "0105" -> {
                val coolantC = 82 + (pollTick % 7)
                val a = coolantC + 40
                String.format(Locale.US, "41 05 %02X\r\r>", a and 0xFF)
            }
            "03" -> {
                if (activeDtcs.isEmpty()) {
                    "43 00\r\r>"
                } else {
                    val countHex = String.format(Locale.US, "%02X", activeDtcs.size)
                    val pairs = activeDtcs.joinToString(" ") { hex4 ->
                        val padded = hex4.padStart(4, '0').take(4)
                        "${padded.substring(0, 2)} ${padded.substring(2, 4)}"
                    }
                    "43 $countHex $pairs\r\r>"
                }
            }
            "04" -> {
                activeDtcs.clear()
                "44\r\r>"
            }
            else -> "NO DATA\r\r>"
        }
    }

    override suspend fun disconnect() {
        connected = false
    }
}

object Elm327Protocol {
    val INIT_COMMANDS: List<String> = listOf("ATZ", "ATE0", "ATL0", "ATS0", "ATSP0")

    private val ERROR_TOKENS = listOf(
        "UNABLE TO CONNECT",
        "CAN ERROR",
        "BUS ERROR",
        "BUS INIT: ...ERROR",
        "BUS INIT: ERROR",
        "DATA ERROR",
        "FB ERROR",
        "STOPPED",
        "?"
    )

    private val NOISE_PREFIXES = listOf(
        "SEARCHING...",
        "BUS INIT...",
        "BUS INIT: ...OK"
    )

    private val VOLTAGE_REGEX = Regex("""(\d+(?:\.\d+)?)\s*V?""", RegexOption.IGNORE_CASE)
    private val HEX_ONLY_REGEX = Regex("""^[0-9A-Fa-f]+$""")
    private val ISOTP_FRAME_REGEX = Regex("""^([0-9A-Fa-f]+):(.*)$""")

    private val KNOWN_DTC_DESCRIPTIONS = mapOf(
        "P0100" to "Mass or Volume Air Flow Circuit Malfunction",
        "P0113" to "Intake Air Temperature Sensor 1 Circuit High",
        "P0133" to "O2 Sensor Circuit Slow Response (Bank 1 Sensor 1)",
        "P0171" to "System Too Lean (Bank 1)",
        "P0172" to "System Too Rich (Bank 1)",
        "P0300" to "Random/Multiple Cylinder Misfire Detected",
        "P0301" to "Cylinder 1 Misfire Detected",
        "P0302" to "Cylinder 2 Misfire Detected",
        "P0303" to "Cylinder 3 Misfire Detected",
        "P0304" to "Cylinder 4 Misfire Detected",
        "P0420" to "Catalyst System Efficiency Below Threshold (Bank 1)",
        "P0442" to "Evaporative Emission System Leak Detected (Small Leak)",
        "P0455" to "Evaporative Emission System Leak Detected (Large Leak)",
        "P0500" to "Vehicle Speed Sensor A Malfunction",
        "P0562" to "System Voltage Low",
        "P0A80" to "Replace Hybrid/EV Battery Pack",
        "C0035" to "Left Front Wheel Speed Sensor Circuit",
        "B1000" to "ECU Malfunction / Body Control Module",
        "U0100" to "Lost Communication With ECM/PCM A",
        "U0121" to "Lost Communication With Anti-Lock Brake System (ABS) Module"
    )

    fun sanitizeResponse(raw: String, sentCommand: String? = null): List<String> {
        val normalizedCmd = sentCommand?.trim()?.uppercase(Locale.US)?.replace(" ", "")
        return raw
            .replace("\r", "\n")
            .split('\n')
            .map { it.replace(">", "").trim() }
            .filter { line ->
                if (line.isBlank()) return@filter false
                val upper = line.uppercase(Locale.US)
                if (NOISE_PREFIXES.any { upper == it || upper.startsWith("SEARCHING") }) {
                    return@filter false
                }
                if (normalizedCmd != null && upper.replace(" ", "") == normalizedCmd) {
                    return@filter false
                }
                true
            }
    }

    fun isNoData(lines: List<String>): Boolean =
        lines.any { it.equals("NO DATA", ignoreCase = true) }

    fun isConnectionError(lines: List<String>): Boolean =
        lines.any { line ->
            val upper = line.uppercase(Locale.US)
            ERROR_TOKENS.any { token ->
                if (token == "?") upper == "?" else upper.contains(token)
            }
        }

    fun parsePid010C(raw: String): Int? {
        val bytes = extractMode01DataBytes(raw, sentCommand = "010C", pidHex = "0C", minDataBytes = 2)
            ?: return null
        val a = bytes[0]
        val b = bytes[1]
        return ((a * 256) + b) / 4
    }

    fun parsePid010D(raw: String): Int? {
        val bytes = extractMode01DataBytes(raw, sentCommand = "010D", pidHex = "0D", minDataBytes = 1)
            ?: return null
        return bytes[0]
    }

    fun parsePid0105(raw: String): Int? {
        val bytes = extractMode01DataBytes(raw, sentCommand = "0105", pidHex = "05", minDataBytes = 1)
            ?: return null
        return bytes[0] - 40
    }

    fun parseAtrv(raw: String): Double? {
        val lines = sanitizeResponse(raw, sentCommand = "ATRV")
        if (lines.isEmpty() || isNoData(lines) || isConnectionError(lines)) return null
        for (line in lines) {
            val match = VOLTAGE_REGEX.find(line) ?: continue
            val value = match.groupValues[1].toDoubleOrNull() ?: continue
            if (value in 0.0..100.0) {
                return (value * 100.0).roundToInt() / 100.0
            }
        }
        return null
    }

    fun parseMode03Dtcs(raw: String): List<DtcCode> {
        val lines = sanitizeResponse(raw, sentCommand = "03")
        if (lines.isEmpty() || isNoData(lines) || isConnectionError(lines)) return emptyList()

        val hasIsoTpFrames = lines.any { ISOTP_FRAME_REGEX.matches(it) }
        val result = linkedMapOf<String, DtcCode>()

        if (hasIsoTpFrames) {
            var expectedByteLength: Int? = null
            val hexBuffer = StringBuilder()
            for (line in lines) {
                val frameMatch = ISOTP_FRAME_REGEX.matchEntire(line)
                if (frameMatch != null) {
                    val payloadHex = frameMatch.groupValues[2].replace(" ", "").uppercase(Locale.US)
                    if (HEX_ONLY_REGEX.matches(payloadHex)) {
                        hexBuffer.append(payloadHex)
                    }
                } else {
                    val clean = line.replace(" ", "").uppercase(Locale.US)
                    if (clean.length == 3 && HEX_ONLY_REGEX.matches(clean) && expectedByteLength == null) {
                        expectedByteLength = clean.toIntOrNull(16)
                    } else if (clean.startsWith("43") && HEX_ONLY_REGEX.matches(clean)) {
                        hexBuffer.append(clean)
                    }
                }
            }
            val rawBytes = hexToBytes(hexBuffer.toString())
            val trimmedBytes = if (expectedByteLength != null && expectedByteLength in 1..rawBytes.size) {
                rawBytes.subList(0, expectedByteLength)
            } else {
                rawBytes
            }
            decodeMode03ByteStream(trimmedBytes, isIsoTp = true).forEach { dtc ->
                result[dtc.code] = dtc
            }
        } else {
            for (line in lines) {
                val clean = line.replace(" ", "").uppercase(Locale.US)
                if (!HEX_ONLY_REGEX.matches(clean)) continue
                val bytes = hexToBytes(clean)
                decodeMode03ByteStream(bytes, isIsoTp = false).forEach { dtc ->
                    result[dtc.code] = dtc
                }
            }
        }

        return result.values.toList()
    }

    fun parseMode04Clear(raw: String): Boolean {
        val lines = sanitizeResponse(raw, sentCommand = "04")
        if (lines.isEmpty() || isConnectionError(lines) || isNoData(lines)) return false
        return lines.any { line ->
            val compact = line.replace(" ", "").uppercase(Locale.US)
            compact.startsWith("44") || compact == "OK"
        }
    }

    suspend fun initialize(transport: ObdTransport): Result<String> = runCatching {
        var adapterBanner = ""
        for (cmd in INIT_COMMANDS) {
            val response = transport.sendCommand(cmd)
            val lines = sanitizeResponse(response, sentCommand = cmd)
            if (cmd != "ATZ" && isConnectionError(lines)) {
                error("ELM327 init failed on $cmd: ${lines.joinToString(" ")}")
            }
            if (cmd == "ATZ") {
                adapterBanner = lines.firstOrNull().orEmpty().ifBlank { "ELM327" }
            }
        }
        adapterBanner
    }

    suspend fun pollSnapshot(
        transport: ObdTransport,
        deviceName: String = transport.name,
        nowEpochMs: Long = System.currentTimeMillis()
    ): ObdSnapshot {
        val rpm = runCatching { parsePid010C(transport.sendCommand("010C")) }.getOrNull()
        val speed = runCatching { parsePid010D(transport.sendCommand("010D")) }.getOrNull()
        val coolant = runCatching { parsePid0105(transport.sendCommand("0105")) }.getOrNull()
        val voltage = runCatching { parseAtrv(transport.sendCommand("ATRV")) }.getOrNull()
        return ObdSnapshot(
            rpm = rpm,
            speedKmh = speed,
            coolantTempC = coolant,
            batteryVoltage = voltage,
            deviceName = deviceName,
            isSimulated = transport.isSimulated,
            updatedAtEpochMs = nowEpochMs
        )
    }

    suspend fun readDtcs(transport: ObdTransport): Result<List<DtcCode>> = runCatching {
        val raw = transport.sendCommand("03", timeoutMs = 4000L)
        val lines = sanitizeResponse(raw, sentCommand = "03")
        if (isConnectionError(lines)) {
            error("OBD-II error reading DTCs: ${lines.joinToString(" ")}")
        }
        parseMode03Dtcs(raw)
    }

    suspend fun clearDtcs(transport: ObdTransport): Result<Unit> = runCatching {
        val raw = transport.sendCommand("04", timeoutMs = 4000L)
        if (!parseMode04Clear(raw)) {
            val lines = sanitizeResponse(raw, sentCommand = "04")
            error("Failed to clear DTCs: ${lines.joinToString(" ").ifBlank { "No confirmation" }}")
        }
    }

    private fun extractMode01DataBytes(
        raw: String,
        sentCommand: String,
        pidHex: String,
        minDataBytes: Int
    ): List<Int>? {
        val lines = sanitizeResponse(raw, sentCommand = sentCommand)
        if (lines.isEmpty() || isNoData(lines) || isConnectionError(lines)) return null
        val targetPrefix = "41${pidHex.uppercase(Locale.US)}"
        for (line in lines) {
            val clean = line.replace(" ", "").uppercase(Locale.US)
            val idx = clean.indexOf(targetPrefix)
            if (idx >= 0) {
                val dataHex = clean.substring(idx + targetPrefix.length)
                if (!HEX_ONLY_REGEX.matches(dataHex) || dataHex.length < minDataBytes * 2) continue
                return hexToBytes(dataHex)
            }
        }
        return null
    }

    private fun decodeMode03ByteStream(bytes: List<Int>, isIsoTp: Boolean): List<DtcCode> {
        if (bytes.isEmpty() || bytes[0] != 0x43) return emptyList()
        val payload = bytes.drop(1)
        if (payload.isEmpty()) return emptyList()

        val pairBytes = if (isIsoTp || payload.size % 2 == 1) {
            val expectedCount = payload[0]
            if (expectedCount == 0) return emptyList()
            val afterCount = payload.drop(1)
            val maxBytes = (expectedCount * 2).coerceAtMost(afterCount.size)
            if (isIsoTp) afterCount.take(maxBytes) else afterCount
        } else {
            payload
        }

        val dtcs = mutableListOf<DtcCode>()
        var i = 0
        while (i + 1 < pairBytes.size) {
            val hi = pairBytes[i]
            val lo = pairBytes[i + 1]
            i += 2
            if (hi == 0 && lo == 0) continue
            dtcs.add(decodeDtcPair(hi, lo))
        }
        return dtcs
    }

    private fun decodeDtcPair(hi: Int, lo: Int): DtcCode {
        val (prefixChar, category) = when ((hi shr 6) and 0x03) {
            0 -> 'P' to DtcCategory.POWERTRAIN
            1 -> 'C' to DtcCategory.CHASSIS
            2 -> 'B' to DtcCategory.BODY
            else -> 'U' to DtcCategory.NETWORK
        }
        val d2 = (hi shr 4) and 0x03
        val d3 = hi and 0x0F
        val d4 = (lo shr 4) and 0x0F
        val d5 = lo and 0x0F
        val code = String.format(Locale.US, "%c%d%X%X%X", prefixChar, d2, d3, d4, d5)
        val desc = KNOWN_DTC_DESCRIPTIONS[code] ?: "${category.label} Diagnostic Trouble Code ($code)"
        return DtcCode(code = code, category = category, description = desc)
    }

    private fun hexToBytes(hex: String): List<Int> {
        val evenLen = hex.length - (hex.length % 2)
        if (evenLen <= 0) return emptyList()
        val out = ArrayList<Int>(evenLen / 2)
        var i = 0
        while (i < evenLen) {
            val byteVal = hex.substring(i, i + 2).toIntOrNull(16) ?: return emptyList()
            out.add(byteVal)
            i += 2
        }
        return out
    }
}
