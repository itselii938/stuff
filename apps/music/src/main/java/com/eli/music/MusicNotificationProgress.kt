package com.eli.music

/**
 * Pure JVM helper for MediaSession metadata caching, playback state timing, and notification accent fallback.
 */
object MusicNotificationProgress {

    fun metadataKey(
        title: String,
        artist: String,
        album: String,
        trackUri: String,
        albumArtUri: String?,
        durationMs: Long
    ): String = "$trackUri|${albumArtUri.orEmpty()}|$title|$artist|$album|${durationMs.coerceAtLeast(0L)}"

    fun shouldPublishMetadata(previousKey: String?, nextKey: String): Boolean =
        previousKey != nextKey

    fun clampPositionMs(positionMs: Long, durationMs: Long): Long {
        val pos = positionMs.coerceAtLeast(0L)
        return if (durationMs > 0L) pos.coerceAtMost(durationMs) else pos
    }

    fun playbackSpeedForState(isPlaying: Boolean, playbackSpeed: Float): Float =
        if (isPlaying) playbackSpeed.coerceAtLeast(0.25f) else 0f

    fun resolveAccentArgb(artArgb: Int?, themePrimaryArgb: Int): Int =
        artArgb ?: themePrimaryArgb
}
