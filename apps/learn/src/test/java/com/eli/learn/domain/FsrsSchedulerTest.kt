package com.eli.learn.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.GZIPOutputStream

class FsrsSchedulerTest {

    @Test
    fun `learning steps advance 1m to 10m to review on GOOD`() {
        val t0 = 1_000_000_000L
        val p0 = CardProgress("zh_1_1")
        val p1 = FsrsScheduler.schedule(p0, ReviewQuality.GOOD, t0)
        assertEquals(CardState.LEARNING, p1.state)
        assertEquals(1, p1.stepIndex)
        assertEquals("10m", FsrsScheduler.formatDelay(p1.dueAtMs - t0))

        val p2 = FsrsScheduler.schedule(p1, ReviewQuality.GOOD, t0 + 600_000L)
        assertEquals(CardState.REVIEW, p2.state)
        assertTrue(p2.stabilityDays >= 3.0)
        assertTrue(p2.isKnown)
    }

    @Test
    fun `review AGAIN triggers relearning and increments lapses`() {
        val t0 = 1_000_000_000L
        val review = CardProgress(
            cardId = "zh_1_2",
            state = CardState.REVIEW,
            stabilityDays = 12.0,
            difficulty = 5.0,
            reps = 4,
            lapses = 7,
            dueAtMs = t0,
            lastReviewedAtMs = t0 - 10 * 86_400_000L
        )
        val lapsed = FsrsScheduler.schedule(review, ReviewQuality.AGAIN, t0)
        assertEquals(CardState.RELEARNING, lapsed.state)
        assertEquals(8, lapsed.lapses)
        assertTrue(lapsed.isLeech)
        assertTrue(lapsed.stabilityDays < 12.0)
    }

    @Test
    fun `pinyin 3-way display respects mode and Korean never shows reading`() {
        val newCard = CardProgress("c1", state = CardState.NEW)
        val reviewCard = CardProgress("c2", state = CardState.REVIEW, stabilityDays = 5.0)

        assertTrue(FsrsScheduler.shouldShowPinyinOnFront("zh", reviewCard, PinyinDisplayMode.ALL_WORDS))
        assertTrue(FsrsScheduler.shouldShowPinyinOnFront("zh", newCard, PinyinDisplayMode.NEW_AND_LEARNING))
        assertFalse(FsrsScheduler.shouldShowPinyinOnFront("zh", reviewCard, PinyinDisplayMode.NEW_AND_LEARNING))
        assertFalse(FsrsScheduler.shouldShowPinyinOnFront("zh", newCard, PinyinDisplayMode.REVEAL_ONLY))
        assertFalse(FsrsScheduler.shouldShowPinyinOnFront("ko", newCard, PinyinDisplayMode.ALL_WORDS))
    }

    @Test
    fun `level unlocks at 80 percent known or via manual override`() {
        assertTrue(FsrsScheduler.isLevelUnlocked(1, 0, 100, "zh_hsk_1", emptySet()))
        assertFalse(FsrsScheduler.isLevelUnlocked(2, 79, 100, "zh_hsk_2", emptySet()))
        assertTrue(FsrsScheduler.isLevelUnlocked(2, 80, 100, "zh_hsk_2", emptySet()))
        assertTrue(FsrsScheduler.isLevelUnlocked(5, 0, 100, "zh_hsk_5", setOf("zh_hsk_5")))
    }

    @Test
    fun `decomposeHangul splits Hangul syllables into jamo without romanization`() {
        val units = CharacterBreakdown.decomposeHangul("한글")
        assertEquals(2, units.size)
        assertEquals("한", units[0].glyph)
        assertEquals("ㅎ + ㅏ + ㄴ", units[0].detail)
        assertEquals("글", units[1].glyph)
        assertEquals("ㄱ + ㅡ + ㄹ", units[1].detail)
    }

    @Test
    fun `parseTsvGzip parses compressed HSK and TOPIK rows`() {
        val raw = "zh_1_1\t1\t水\tshuǐ\tn\twater\t一杯水\nko_1_1\t1\t물\tignored\tn\twater\t물 마셔요"
        val baos = ByteArrayOutputStream()
        GZIPOutputStream(baos).use { it.write(raw.toByteArray(Charsets.UTF_8)) }

        val zh = LearnParsers.parseTsvGzip(baos.toByteArray().inputStream(), "zh", "zh_hsk")
        assertEquals(2, zh.size)
        assertEquals("shuǐ", zh[0].reading)

        val ko = LearnParsers.parseTsvGzip(baos.toByteArray().inputStream(), "ko", "ko_topik")
        assertEquals("", ko[1].reading)
    }
}
