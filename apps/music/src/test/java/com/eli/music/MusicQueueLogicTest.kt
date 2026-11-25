package com.eli.music

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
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
}
