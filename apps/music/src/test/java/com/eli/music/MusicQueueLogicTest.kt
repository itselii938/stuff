package com.eli.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MusicQueueLogicTest {

    private val sample = listOf(
        AudioTrack("1", "u1", "Zebra", "Beta", "A1", 125_000L, dateAddedSec = 10L),
        AudioTrack("2", "u2", "Alpha", "Charlie", "A2", 65_000L, dateAddedSec = 30L),
        AudioTrack("3", "u3", "Mango", "Alpha", "A3", 3_661_000L, dateAddedSec = 20L)
    )

    @Test
    fun formatDuration_formatsMinutesAndHours() {
        assertEquals("0:00", MusicQueueLogic.formatDuration(-50L))
        assertEquals("2:05", MusicQueueLogic.formatDuration(125_000L))
        assertEquals("1:01:01", MusicQueueLogic.formatDuration(3_661_000L))
    }

    @Test
    fun filterAndSortTracks_workAcrossFields() {
        assertEquals(1, MusicQueueLogic.filterTracks(sample, "charlie").size)
        assertEquals(3, MusicQueueLogic.filterTracks(sample, "   ").size)
        assertEquals(listOf("Alpha", "Mango", "Zebra"), MusicQueueLogic.sortTracks(sample, SortOrder.TITLE).map { it.title })
        assertEquals(listOf("3", "1", "2"), MusicQueueLogic.sortTracks(sample, SortOrder.DURATION).map { it.id })
    }

    @Test
    fun nextAndPreviousIndex_respectRepeatAndShuffle() {
        assertEquals(1, MusicQueueLogic.nextIndex(0, 3, RepeatMode.OFF, shuffle = false))
        assertNull(MusicQueueLogic.nextIndex(2, 3, RepeatMode.OFF, shuffle = false))
        assertEquals(0, MusicQueueLogic.nextIndex(2, 3, RepeatMode.ALL, shuffle = false))
        assertEquals(2, MusicQueueLogic.nextIndex(2, 3, RepeatMode.ONE, shuffle = false))
        assertEquals(2, MusicQueueLogic.previousIndex(0, 3, RepeatMode.ALL))
        assertEquals(0, MusicQueueLogic.previousIndex(0, 3, RepeatMode.OFF))
        // Shuffle avoids repeating same index when queue > 1
        assertEquals(1, MusicQueueLogic.nextIndex(0, 3, RepeatMode.OFF, shuffle = true) { 0 })
    }

    @Test
    fun insertPlayNextAndAppendToQueue_updateOrderSafely() {
        val (nextQ, nextIdx) = MusicQueueLogic.insertPlayNext(sample, currentIndex = 0, track = sample[2])
        assertEquals(listOf("1", "3", "2"), nextQ.map { it.id })
        assertEquals(0, nextIdx)

        val extra = AudioTrack("4", "u4", "Extra", "Delta", "A4", 45_000L)
        val (appendedQ, appendedIdx) = MusicQueueLogic.appendToQueue(nextQ, nextIdx, extra)
        assertEquals(listOf("1", "3", "2", "4"), appendedQ.map { it.id })
        assertEquals(0, appendedIdx)
    }

    @Test
    fun notificationProgress_cachesMetadataClampsPositionAndResolvesAccent() {
        val key1 = MusicNotificationProgress.metadataKey("Song", "Artist", "Album", "content://1", "content://art1", 180_000L)
        val key2 = MusicNotificationProgress.metadataKey("Song", "Artist", "Album", "content://1", "content://art1", 180_000L)
        val key3 = MusicNotificationProgress.metadataKey("Song 2", "Artist", "Album", "content://2", "content://art1", 180_000L)
        assertTrue(MusicNotificationProgress.shouldPublishMetadata(null, key1))
        assertFalse(MusicNotificationProgress.shouldPublishMetadata(key1, key2))
        assertTrue(MusicNotificationProgress.shouldPublishMetadata(key1, key3))

        assertEquals(0L, MusicNotificationProgress.clampPositionMs(-100L, 120_000L))
        assertEquals(120_000L, MusicNotificationProgress.clampPositionMs(150_000L, 120_000L))
        assertEquals(42_000L, MusicNotificationProgress.clampPositionMs(42_000L, 0L))

        assertEquals(0f, MusicNotificationProgress.playbackSpeedForState(isPlaying = false, playbackSpeed = 1.5f), 0.001f)
        assertEquals(1.5f, MusicNotificationProgress.playbackSpeedForState(isPlaying = true, playbackSpeed = 1.5f), 0.001f)

        assertEquals(0xFF112233.toInt(), MusicNotificationProgress.resolveAccentArgb(0xFF112233.toInt(), 0xFF1A3FAE.toInt()))
        assertEquals(0xFF1A3FAE.toInt(), MusicNotificationProgress.resolveAccentArgb(null, 0xFF1A3FAE.toInt()))
    }

    @Test
    fun resolveRestoredQueue_restoresLastTrackQueueAndClampsPosition() {
        val restored = MusicNotificationProgress.resolveRestoredQueue(
            availableTracks = sample,
            lastTrack = sample[1],
            lastQueueUris = listOf("u3", "u2"),
            lastPositionMs = 999_000L
        )
        assertEquals(listOf("u3", "u2"), restored.queue.map { it.uriString })
        assertEquals(1, restored.currentIndex)
        assertEquals(65_000L, restored.positionMs)

        val fallbackToLastOnly = MusicNotificationProgress.resolveRestoredQueue(
            availableTracks = emptyList(),
            lastTrack = sample[0],
            lastQueueUris = listOf("missing1", "u1"),
            lastPositionMs = 12_000L
        )
        assertEquals(listOf("u1"), fallbackToLastOnly.queue.map { it.uriString })
        assertEquals(0, fallbackToLastOnly.currentIndex)
        assertEquals(12_000L, fallbackToLastOnly.positionMs)

        val fallbackToLibrary = MusicNotificationProgress.resolveRestoredQueue(
            availableTracks = sample,
            lastTrack = null,
            lastQueueUris = emptyList(),
            lastPositionMs = 5_000L
        )
        assertEquals(3, fallbackToLibrary.queue.size)
        assertEquals(0, fallbackToLibrary.currentIndex)
        assertEquals(5_000L, fallbackToLibrary.positionMs)
    }
}
