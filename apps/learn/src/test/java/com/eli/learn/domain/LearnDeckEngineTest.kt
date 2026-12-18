package com.eli.learn.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LearnDeckEngineTest {

    @Test
    fun `schedule resets repetitions on AGAIN and grows interval on GOOD and EASY`() {
        val card = LearnCard(id = "c1", lang = "zh", front = "水", back = "water")
        val t0 = 1_000_000L
        val firstGood = LearnDeckEngine.schedule(card, ReviewQuality.GOOD, t0)
        assertEquals(1, firstGood.repetitions)
        assertEquals(1, firstGood.intervalDays)

        val secondGood = LearnDeckEngine.schedule(firstGood, ReviewQuality.GOOD, t0)
        assertEquals(2, secondGood.repetitions)
        assertEquals(6, secondGood.intervalDays)

        val reset = LearnDeckEngine.schedule(secondGood, ReviewQuality.AGAIN, t0)
        assertEquals(0, reset.repetitions)
        assertEquals(0, reset.intervalDays)
        assertTrue(reset.easeFactor >= 1.3)
    }

    @Test
    fun `parseJsonDeck strips reading for Korean Hangul-only cards`() {
        val json = """
            [
              {"id":"k1","lang":"ko","front":"물","reading":"mul","back":"water"},
              {"id":"z1","lang":"zh","front":"水","reading":"shui","back":"water"}
            ]
        """.trimIndent()
        val parsed = LearnDeckEngine.parseJsonDeck(json)
        assertEquals(2, parsed.size)
        assertEquals("", parsed[0].reading)
        assertEquals("shui", parsed[1].reading)
    }

    @Test
    fun `parseCsvDeck skips header and parses rows`() {
        val csv = """
            front,back,reading,example,lang
            你好,hello,ni hao,你好！,zh
            朋友,friend,peng you,,zh
        """.trimIndent()
        val parsed = LearnDeckEngine.parseCsvDeck(csv, "zh")
        assertEquals(2, parsed.size)
        assertEquals("你好", parsed[0].front)
        assertEquals("hello", parsed[0].back)
    }

    @Test
    fun `masteredImmersionMap only includes cards with intervalDays at least 3`() {
        val cards = listOf(
            LearnCard("1", "zh", "水", back = "water", intervalDays = 3),
            LearnCard("2", "zh", "今天", back = "today", intervalDays = 1)
        )
        val map = LearnDeckEngine.masteredImmersionMap(cards, "zh")
        assertEquals(mapOf("water" to "水"), map)
    }
}
