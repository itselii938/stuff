package com.eli.music

import java.util.Locale

enum class RepeatMode {
    OFF, ALL, ONE;

    fun next(): RepeatMode = when (this) {
        OFF -> ALL
        ALL -> ONE
        ONE -> OFF
    }
}

enum class SortOrder(val label: String) {
    TITLE("Title"),
    ARTIST("Artist"),
    DURATION("Duration"),
    DATE_ADDED("Recently Added")
}

enum class LibraryBrowseTab(val label: String) {
    TRACKS("Tracks"),
    FAVOURITES("Favourites"),
    ALBUMS("Albums"),
    ARTISTS("Artists"),
    FOLDERS("Folders")
}

enum class EqualizerPreset(
    val label: String,
    val bandGainWeights: List<Float>,
    val bassBoostStrength: Short
) {
    NORMAL("Normal", listOf(0f, 0f, 0f, 0f, 0f), 0),
    BASS_BOOST("Bass Boost", listOf(0.85f, 0.5f, 0.05f, 0f, 0.2f), 750),
    POP("Pop", listOf(-0.15f, 0.35f, 0.55f, 0.35f, -0.15f), 200),
    ROCK("Rock", listOf(0.5f, 0.25f, -0.15f, 0.35f, 0.55f), 400),
    JAZZ("Jazz", listOf(0.35f, 0.1f, 0.2f, 0.3f, 0.4f), 250),
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f), 0)
}

data class AudioTrack(
    val id: String,
    val uriString: String,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val albumArtUri: String? = null,
    val dateAddedSec: Long = 0L,
    val isImported: Boolean = false,
    val folderName: String = "Local"
)

data class MusicPlaylist(
    val id: String,
    val name: String,
    val trackUris: List<String> = emptyList(),
    val createdAtMs: Long = System.currentTimeMillis()
)

object MusicQueueLogic {

    fun formatDuration(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        val totalSeconds = safe / 1000L
        val hours = totalSeconds / 3600L
        val minutes = (totalSeconds % 3600L) / 60L
        val seconds = totalSeconds % 60L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%d:%02d", minutes, seconds)
        }
    }

    fun filterTracks(tracks: List<AudioTrack>, query: String): List<AudioTrack> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return tracks
        return tracks.filter { track ->
            track.title.contains(trimmed, ignoreCase = true) ||
                track.artist.contains(trimmed, ignoreCase = true) ||
                track.album.contains(trimmed, ignoreCase = true) ||
                track.folderName.contains(trimmed, ignoreCase = true)
        }
    }

    fun sortTracks(tracks: List<AudioTrack>, order: SortOrder): List<AudioTrack> = when (order) {
        SortOrder.TITLE -> tracks.sortedBy { it.title.lowercase(Locale.US) }
        SortOrder.ARTIST -> tracks.sortedWith(
            compareBy<AudioTrack> { it.artist.lowercase(Locale.US) }
                .thenBy { it.title.lowercase(Locale.US) }
        )
        SortOrder.DURATION -> tracks.sortedByDescending { it.durationMs }
        SortOrder.DATE_ADDED -> tracks.sortedByDescending { it.dateAddedSec }
    }

    fun insertPlayNext(
        queue: List<AudioTrack>,
        currentIndex: Int,
        track: AudioTrack
    ): Pair<List<AudioTrack>, Int> {
        if (queue.isEmpty() || currentIndex !in queue.indices) {
            return listOf(track) to 0
        }
        val currentTrackUri = queue[currentIndex].uriString
        val mutable = queue.filterNot { it.uriString == track.uriString }.toMutableList()
        if (track.uriString == currentTrackUri) {
            return queue to currentIndex
        }
        val adjustedCurrentIdx = mutable.indexOfFirst { it.uriString == currentTrackUri }.coerceAtLeast(0)
        val insertAt = (adjustedCurrentIdx + 1).coerceAtMost(mutable.size)
        mutable.add(insertAt, track)
        return mutable to adjustedCurrentIdx
    }

    fun appendToQueue(
        queue: List<AudioTrack>,
        currentIndex: Int,
        track: AudioTrack
    ): Pair<List<AudioTrack>, Int> {
        if (queue.isEmpty()) return listOf(track) to 0
        if (queue.any { it.uriString == track.uriString }) return queue to currentIndex
        return (queue + track) to currentIndex
    }

    fun nextIndex(
        currentIndex: Int,
        queueSize: Int,
        repeatMode: RepeatMode,
        shuffle: Boolean,
        randomIndexProvider: (Int) -> Int = { size -> (0 until size).random() }
    ): Int? {
        if (queueSize <= 0) return null
        if (repeatMode == RepeatMode.ONE && currentIndex in 0 until queueSize) {
            return currentIndex
        }
        if (shuffle && queueSize > 1) {
            var candidate = randomIndexProvider(queueSize).coerceIn(0, queueSize - 1)
            if (candidate == currentIndex) {
                candidate = (currentIndex + 1) % queueSize
            }
            return candidate
        }
        val next = currentIndex + 1
        return when {
            next < queueSize -> next
            repeatMode == RepeatMode.ALL -> 0
            else -> null
        }
    }

    fun previousIndex(currentIndex: Int, queueSize: Int, repeatMode: RepeatMode): Int? {
        if (queueSize <= 0) return null
        val prev = currentIndex - 1
        return when {
            prev >= 0 -> prev
            repeatMode == RepeatMode.ALL -> queueSize - 1
            else -> 0
        }
    }
}
