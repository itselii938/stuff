package com.yilai.ai.data.local

import java.util.Locale

enum class RangeAction {
    APPEND_PARTIAL,
    RESTART_FULL,
    ALREADY_COMPLETE,
    ERROR,
}

data class ServerResponseCheck(
    val action: RangeAction,
    val totalExpectedBytes: Long,
    val errorMessage: String = "",
)

/**
 * Pure-Kotlin HTTP download state and validation helpers for Hugging Face / CDN transfers.
 */
object DownloadValidator {
    const val DEFAULT_SAFETY_RESERVE_BYTES: Long = 512L * 1024L * 1024L

    fun isRedirectStatus(code: Int): Boolean =
        code == 301 || code == 302 || code == 303 || code == 307 || code == 308

    /**
     * Never leak a user's Hugging Face token to third-party CDN hosts (Xet/S3/R2) on 302 redirects.
     */
    fun shouldForwardAuthHeader(originHost: String?, targetHost: String?): Boolean {
        val origin = originHost?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        val target = targetHost?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        return origin == target
    }

    fun validateResumeResponse(
        httpCode: Int,
        contentRangeHeader: String?,
        contentLengthHeader: Long,
        responseEtag: String?,
        savedEtag: String?,
        existingPartBytes: Long,
        knownExpectedBytes: Long,
    ): ServerResponseCheck {
        return when (httpCode) {
            206 -> {
                val etagChanged = !savedEtag.isNullOrBlank() &&
                    !responseEtag.isNullOrBlank() &&
                    savedEtag.trim('"') != responseEtag.trim('"')
                if (etagChanged) {
                    return ServerResponseCheck(
                        action = RangeAction.RESTART_FULL,
                        totalExpectedBytes = parseContentRangeTotal(contentRangeHeader) ?: knownExpectedBytes,
                    )
                }
                val parsed = parseContentRange(contentRangeHeader)
                if (existingPartBytes > 0L) {
                    if (parsed == null || parsed.firstStart != existingPartBytes) {
                        return ServerResponseCheck(
                            action = RangeAction.RESTART_FULL,
                            totalExpectedBytes = parsed?.total ?: knownExpectedBytes,
                        )
                    }
                }
                val total = parsed?.total
                    ?: if (contentLengthHeader > 0L) existingPartBytes + contentLengthHeader else knownExpectedBytes
                ServerResponseCheck(
                    action = RangeAction.APPEND_PARTIAL,
                    totalExpectedBytes = total,
                )
            }

            200 -> {
                val total = contentLengthHeader.takeIf { it > 0L } ?: knownExpectedBytes
                if (existingPartBytes > 0L) {
                    ServerResponseCheck(
                        action = RangeAction.RESTART_FULL,
                        totalExpectedBytes = total,
                    )
                } else {
                    ServerResponseCheck(
                        action = RangeAction.APPEND_PARTIAL,
                        totalExpectedBytes = total,
                    )
                }
            }

            416 -> {
                val total = parseContentRangeTotal(contentRangeHeader) ?: knownExpectedBytes
                if (total > 0L && existingPartBytes == total) {
                    ServerResponseCheck(
                        action = RangeAction.ALREADY_COMPLETE,
                        totalExpectedBytes = total,
                    )
                } else {
                    ServerResponseCheck(
                        action = RangeAction.RESTART_FULL,
                        totalExpectedBytes = total,
                    )
                }
            }

            401, 403 -> ServerResponseCheck(
                action = RangeAction.ERROR,
                totalExpectedBytes = knownExpectedBytes,
                errorMessage = "Hugging Face auth required (HTTP $httpCode). Add an HF Read Token in Local Model settings and accept the model license if gated.",
            )

            404 -> ServerResponseCheck(
                action = RangeAction.ERROR,
                totalExpectedBytes = knownExpectedBytes,
                errorMessage = "Model file not found on server (HTTP 404). Verify the URL or tap 'Check Repo Files'.",
            )

            else -> ServerResponseCheck(
                action = RangeAction.ERROR,
                totalExpectedBytes = knownExpectedBytes,
                errorMessage = "Download failed with HTTP $httpCode.",
            )
        }
    }

    internal data class ParsedRange(val firstStart: Long, val lastEnd: Long, val total: Long?)

    internal fun parseContentRange(header: String?): ParsedRange? {
        if (header.isNullOrBlank()) return null
        val match = Regex("""bytes\s+(\d+)-(\d+)/(\d+|\*)""", RegexOption.IGNORE_CASE).find(header.trim())
            ?: return null
        val start = match.groupValues[1].toLongOrNull() ?: return null
        val end = match.groupValues[2].toLongOrNull() ?: return null
        val total = match.groupValues[3].toLongOrNull()
        return ParsedRange(start, end, total)
    }

    internal fun parseContentRangeTotal(header: String?): Long? {
        if (header.isNullOrBlank()) return null
        val slash = header.substringAfter('/', "").trim()
        return slash.toLongOrNull()
    }

    fun hasEnoughStorage(
        usableFreeBytes: Long,
        totalExpectedBytes: Long,
        alreadyDownloadedBytes: Long,
        safetyReserveBytes: Long = DEFAULT_SAFETY_RESERVE_BYTES,
    ): Boolean {
        val remaining = if (totalExpectedBytes > 0L) {
            (totalExpectedBytes - alreadyDownloadedBytes).coerceAtLeast(0L)
        } else {
            safetyReserveBytes
        }
        return usableFreeBytes >= remaining + safetyReserveBytes
    }

    fun verifySha256Hex(actualHex: String?, expectedHex: String?): Boolean {
        val exp = expectedHex?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return true
        val act = actualHex?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return false
        return act == exp
    }

    fun looksLikeHtmlOrErrorPayload(headBytes: ByteArray): Boolean {
        if (headBytes.isEmpty()) return true
        val prefix = headBytes
            .copyOfRange(0, minOf(headBytes.size, 256))
            .decodeToString()
            .trimStart()
            .lowercase(Locale.US)
        return prefix.startsWith("<!doctype") ||
            prefix.startsWith("<html") ||
            prefix.startsWith("{\"error") ||
            prefix.startsWith("access denied") ||
            prefix.startsWith("repository not found") ||
            prefix.startsWith("invalid username or password")
    }

    fun isValidGgufHeader(headBytes: ByteArray): Boolean =
        headBytes.size >= 4 &&
            headBytes[0] == 'G'.code.toByte() &&
            headBytes[1] == 'G'.code.toByte() &&
            headBytes[2] == 'U'.code.toByte() &&
            headBytes[3] == 'F'.code.toByte()

    fun isValidGgufFile(file: java.io.File): Boolean {
        if (!file.isFile || file.length() < 4L) return false
        return runCatching {
            java.io.FileInputStream(file).use { input ->
                val head = ByteArray(4)
                val read = input.read(head)
                read == 4 && isValidGgufHeader(head)
            }
        }.getOrDefault(false)
    }

    fun formatBytes(bytes: Long): String {
        if (bytes <= 0L) return "0 B"
        val kb = 1024.0
        val mb = kb * 1024.0
        val gb = mb * 1024.0
        return when {
            bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
            bytes >= mb -> String.format(Locale.US, "%.0f MB", bytes / mb)
            bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
            else -> "$bytes B"
        }
    }
}
