package com.eli.recorder

import java.util.Locale

data class VoiceMemo(
    val path: String,
    val name: String,
    val sizeBytes: Long,
    val lastModifiedMs: Long,
    val durationMs: Long = 0L
)

object RecorderLogic {

    fun formatElapsed(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSec = safe / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        val tenths = (safe % 1000L) / 100L
        return String.format(Locale.UK, "%02d:%02d.%d", mins, secs, tenths)
    }

    fun formatSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> "${safe / 1024L} KB"
            else -> String.format(Locale.UK, "%.1f MB", safe / (1024.0 * 1024.0))
        }
    }

    fun sanitizeFilename(raw: String): String {
        val cleaned = raw.trim().replace(Regex("[^A-Za-z0-9._ -]"), "_")
        return cleaned.ifBlank { "Recording" }
    }

    fun normalizeAmplitude(maxAmp: Int): Float {
        if (maxAmp <= 0) return 0.05f
        return (maxAmp / 32767f).coerceIn(0.05f, 1.0f)
    }
}
