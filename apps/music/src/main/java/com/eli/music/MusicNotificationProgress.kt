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

    data class RestoredQueue(
        val queue: List<AudioTrack>,
        val currentIndex: Int,
        val positionMs: Long
    )

    fun resolveRestoredQueue(
        availableTracks: List<AudioTrack>,
        lastTrack: AudioTrack?,
        lastQueueUris: List<String>,
        lastPositionMs: Long
    ): RestoredQueue {
        val byUri = LinkedHashMap<String, AudioTrack>()
        availableTracks.forEach { byUri.putIfAbsent(it.uriString, it) }
        if (lastTrack != null) {
            byUri.putIfAbsent(lastTrack.uriString, lastTrack)
        }
        val rebuiltQueue = if (lastQueueUris.isNotEmpty()) {
            lastQueueUris.mapNotNull { byUri[it] }.distinctBy { it.uriString }
        } else {
            emptyList()
        }
        val queue = when {
            rebuiltQueue.isNotEmpty() && lastTrack != null && rebuiltQueue.none { it.uriString == lastTrack.uriString } ->
                listOf(lastTrack) + rebuiltQueue
            rebuiltQueue.isNotEmpty() -> rebuiltQueue
            lastTrack != null && availableTracks.any { it.uriString == lastTrack.uriString } -> availableTracks
            lastTrack != null -> listOf(lastTrack)
            else -> availableTracks
        }
        if (queue.isEmpty()) {
            return RestoredQueue(emptyList(), -1, 0L)
        }
        val idx = lastTrack?.let { target ->
            queue.indexOfFirst { it.uriString == target.uriString }
        }?.takeIf { it >= 0 } ?: 0
        val dur = queue[idx].durationMs
        val pos = clampPositionMs(lastPositionMs, dur)
        return RestoredQueue(queue = queue, currentIndex = idx, positionMs = pos)
    }
}
