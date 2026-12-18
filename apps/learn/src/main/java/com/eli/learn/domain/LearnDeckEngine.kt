package com.eli.learn.domain

import org.json.JSONArray
import kotlin.math.roundToInt

enum class ReviewQuality(val score: Int, val label: String) {
    AGAIN(1, "Again"),
    HARD(3, "Hard"),
    GOOD(4, "Good"),
    EASY(5, "Easy")
}

data class LearnCard(
    val id: String,
    val lang: String,
    val front: String,
    val reading: String = "",
    val back: String,
    val example: String = "",
    val repetitions: Int = 0,
    val intervalDays: Int = 0,
    val easeFactor: Double = 2.5,
    val dueAtMs: Long = 0L
)

/**
 * Pure Kotlin SM-2 spaced repetition engine and JSON/CSV deck parser.
 */
object LearnDeckEngine {
    private const val DAY_MS = 86_400_000L

    fun schedule(card: LearnCard, quality: ReviewQuality, nowMs: Long): LearnCard {
        val q = quality.score
        val efPrime = (card.easeFactor + (0.1 - (5 - q) * (0.08 + (5 - q) * 0.02)))
            .coerceAtLeast(1.3)
        if (q < 3) {
            return card.copy(
                repetitions = 0,
                intervalDays = 0,
                easeFactor = efPrime,
                dueAtMs = nowMs + 60_000L
            )
        }
        val nextReps = card.repetitions + 1
        val nextInterval = when (nextReps) {
            1 -> 1
            2 -> 6
            else -> (card.intervalDays * efPrime).roundToInt().coerceAtLeast(1)
        }
        val bonus = if (quality == ReviewQuality.EASY) 1 else 0
        val finalDays = (nextInterval + bonus).coerceAtLeast(1)
        return card.copy(
            repetitions = nextReps,
            intervalDays = finalDays,
            easeFactor = efPrime,
            dueAtMs = nowMs + finalDays * DAY_MS
        )
    }

    fun dueCards(cards: List<LearnCard>, lang: String, nowMs: Long): List<LearnCard> =
        cards.filter { it.lang == lang && it.dueAtMs <= nowMs }
            .sortedBy { it.dueAtMs }

    fun masteredImmersionMap(cards: List<LearnCard>, lang: String): Map<String, String> =
        cards.asSequence()
            .filter { it.lang == lang && it.intervalDays >= 3 }
            .mapNotNull { c ->
                val en = c.back.trim().lowercase().takeIf { it.matches(Regex("[a-z]{2,}")) }
                val target = c.front.trim().takeIf { it.isNotEmpty() }
                if (en != null && target != null) en to target else null
            }
            .toMap()

    fun buildQuizChoices(target: LearnCard, pool: List<LearnCard>, count: Int = 4): List<String> {
        val distractors = pool
            .asSequence()
            .filter { it.id != target.id && it.back.lowercase() != target.back.lowercase() }
            .map { it.back }
            .distinct()
            .take((count - 1).coerceAtLeast(0))
            .toList()
        return (distractors + target.back).sortedBy { it.hashCode() xor target.id.hashCode() }
    }

    fun parseJsonDeck(raw: String, fallbackLang: String = "zh"): List<LearnCard> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val front = obj.optString("front").trim()
                val back = obj.optString("back").trim()
                if (front.isEmpty() || back.isEmpty()) continue
                val lang = obj.optString("lang", fallbackLang).ifBlank { fallbackLang }
                val id = obj.optString("id").ifBlank { "${lang}_imp_$i" }
                add(
                    LearnCard(
                        id = id,
                        lang = lang,
                        front = front,
                        reading = if (lang == "ko") "" else obj.optString("reading").trim(),
                        back = back,
                        example = obj.optString("example").trim()
                    )
                )
            }
        }
    }

    /**
     * Parses CSV lines: `front,back[,reading[,example[,lang]]]` (header optional).
     */
    fun parseCsvDeck(raw: String, fallbackLang: String = "zh"): List<LearnCard> {
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapIndexedNotNull { idx, line ->
                val cols = line.split(',').map { it.trim().trim('"') }
                if (cols.size < 2) return@mapIndexedNotNull null
                if (idx == 0 && cols[0].equals("front", ignoreCase = true)) return@mapIndexedNotNull null
                val front = cols[0]
                val back = cols[1]
                if (front.isEmpty() || back.isEmpty()) return@mapIndexedNotNull null
                val lang = cols.getOrNull(4)?.ifBlank { fallbackLang } ?: fallbackLang
                val reading = if (lang == "ko") "" else cols.getOrNull(2).orEmpty()
                val example = cols.getOrNull(3).orEmpty()
                LearnCard(
                    id = "${lang}_csv_$idx",
                    lang = lang,
                    front = front,
                    reading = reading,
                    back = back,
                    example = example
                )
            }
            .toList()
    }
}
