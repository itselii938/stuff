package com.eli.learn

import com.eli.learn.domain.CardProgress
import com.eli.learn.domain.CardState
import com.eli.learn.domain.FsrsScheduler
import com.eli.learn.domain.LearnCard
import com.eli.learn.domain.LearnPrefs
import com.eli.learn.domain.LearnQueueBuilder
import com.eli.learn.domain.LearnReviewEvent
import com.eli.learn.domain.ReviewQuality
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnQueueBuilderTest {

    private fun sampleDeck(count: Int): List<LearnCard> = (1..count).map { i ->
        LearnCard(
            id = "c$i",
            deckId = "zh_hsk_1",
            lang = "zh",
            level = 1,
            front = "词$i",
            reading = "ci$i",
            back = "word $i"
        )
    }

    @Test
    fun ratingAgainHardOrGoodAdvancesToNextCardImmediately() {
        val deck = sampleDeck(10)
        val prefs = LearnPrefs(dailyNewLimit = 10)
        val t0 = 1_700_000_000_000L

        listOf(ReviewQuality.AGAIN, ReviewQuality.HARD, ReviewQuality.GOOD).forEach { quality ->
            val p0 = CardProgress("c1")
            val next = FsrsScheduler.schedule(p0, quality, t0, prefs.targetRetention)
            val events = listOf(LearnReviewEvent("c1", quality, t0, p0))

            val queue = LearnQueueBuilder.buildQueue(
                deckCards = deck,
                progressMap = mapOf("c1" to next),
                reviewEvents = events,
                prefs = prefs,
                nowMs = t0 + 1_000L,
                lastReviewedCardId = "c1"
            )
            assertTrue(queue.isNotEmpty())
            assertNotEquals("Card c1 must not stay stuck at index 0 for $quality", "c1", queue.first().id)
            assertEquals("c2", queue.first().id)
        }
    }

    @Test
    fun easyReviewsDecrementQueueToZeroWithoutBeingStuckAtTen() {
        val deck = sampleDeck(30)
        val prefs = LearnPrefs(dailyNewLimit = 10)
        var now = 1_700_000_000_000L
        val progressMap = mutableMapOf<String, CardProgress>()
        val events = mutableListOf<LearnReviewEvent>()

        var queue = LearnQueueBuilder.buildQueue(deck, progressMap, events, prefs, now)
        assertEquals(10, queue.size)

        repeat(10) { step ->
            val top = queue.first()
            val prev = progressMap[top.id] ?: CardProgress(top.id)
            progressMap[top.id] = FsrsScheduler.schedule(prev, ReviewQuality.EASY, now, prefs.targetRetention)
            events.add(LearnReviewEvent(top.id, ReviewQuality.EASY, now, prev))
            now += 1_000L

            queue = LearnQueueBuilder.buildQueue(deck, progressMap, events, prefs, now, lastReviewedCardId = top.id)
            assertEquals(10 - (step + 1), queue.size)
        }
        assertTrue(queue.isEmpty())
    }

    @Test
    fun goodTwiceGraduatesLearningCardAndDecrementsToZero() {
        val deck = sampleDeck(2)
        val prefs = LearnPrefs(dailyNewLimit = 2)
        var now = 1_700_000_000_000L
        val progressMap = mutableMapOf<String, CardProgress>()
        val events = mutableListOf<LearnReviewEvent>()

        fun rate(id: String, q: ReviewQuality) {
            val prev = progressMap[id] ?: CardProgress(id)
            progressMap[id] = FsrsScheduler.schedule(prev, q, now, prefs.targetRetention)
            events.add(LearnReviewEvent(id, q, now, prev))
        }

        rate("c1", ReviewQuality.GOOD) // LEARNING +10m
        now += 1_000L
        val q1 = LearnQueueBuilder.buildQueue(deck, progressMap, events, prefs, now, lastReviewedCardId = "c1")
        assertEquals(listOf("c2", "c1"), q1.map { it.id })

        rate("c2", ReviewQuality.GOOD) // LEARNING +10m
        now += 1_000L
        val q2 = LearnQueueBuilder.buildQueue(deck, progressMap, events, prefs, now, lastReviewedCardId = "c2")
        assertEquals(listOf("c1", "c2"), q2.map { it.id })

        rate("c1", ReviewQuality.GOOD) // graduates to REVIEW (+1d+)
        assertEquals(CardState.REVIEW, progressMap["c1"]?.state)
        now += 1_000L
        val q3 = LearnQueueBuilder.buildQueue(deck, progressMap, events, prefs, now, lastReviewedCardId = "c1")
        assertEquals(listOf("c2"), q3.map { it.id })

        rate("c2", ReviewQuality.GOOD) // graduates to REVIEW (+1d+)
        now += 1_000L
        val q4 = LearnQueueBuilder.buildQueue(deck, progressMap, events, prefs, now, lastReviewedCardId = "c2")
        assertTrue(q4.isEmpty())
    }

    @Test
    fun dueLearningCardReturnsToFrontWhenTimerElapses() {
        val deck = sampleDeck(3)
        val prefs = LearnPrefs(dailyNewLimit = 3)
        val t0 = 1_700_000_000_000L
        val p1 = FsrsScheduler.schedule(CardProgress("c1"), ReviewQuality.AGAIN, t0, prefs.targetRetention)
        val events = listOf(LearnReviewEvent("c1", ReviewQuality.AGAIN, t0, CardProgress("c1")))

        val queueLater = LearnQueueBuilder.buildQueue(
            deckCards = deck,
            progressMap = mapOf("c1" to p1),
            reviewEvents = events,
            prefs = prefs,
            nowMs = t0 + 90_000L,
            lastReviewedCardId = "c2"
        )
        assertEquals("c1", queueLater.first().id)
    }
}
