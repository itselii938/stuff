package com.eli.learn.domain

import org.json.JSONArray
import java.io.InputStream
import java.util.zip.GZIPInputStream

object LearnParsers {

    fun parseTsvGzip(
        input: InputStream,
        lang: String,
        deckPrefix: String
    ): List<LearnCard> {
        return GZIPInputStream(input).bufferedReader(Charsets.UTF_8).useLines { lines ->
            lines.mapNotNull { line ->
                if (line.isBlank()) return@mapNotNull null
                val cols = line.split('\t')
                if (cols.size < 6) return@mapNotNull null
                val id = cols[0].trim()
                val level = cols[1].trim().toIntOrNull() ?: 1
                val front = cols[2].trim()
                val reading = if (lang == "ko") "" else cols[3].trim()
                val pos = cols[4].trim()
                val back = cols[5].trim()
                val example = cols.getOrNull(6)?.trim().orEmpty()
                if (id.isEmpty() || front.isEmpty() || back.isEmpty()) return@mapNotNull null
                LearnCard(
                    id = id,
                    deckId = "${deckPrefix}_$level",
                    lang = lang,
                    level = level,
                    front = front,
                    reading = reading,
                    pos = pos,
                    back = back,
                    example = example
                )
            }.toList()
        }
    }

    fun parseJsonDeck(raw: String, deckId: String, fallbackLang: String = "zh"): List<LearnCard> {
        val arr = JSONArray(raw)
        return buildList {
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val front = obj.optString("front").trim()
                val back = obj.optString("back").trim()
                if (front.isEmpty() || back.isEmpty()) continue
                val lang = obj.optString("lang", fallbackLang).ifBlank { fallbackLang }
                val level = obj.optInt("level", 1).coerceIn(1, 6)
                val id = obj.optString("id").ifBlank { "${deckId}_$i" }
                add(
                    LearnCard(
                        id = id,
                        deckId = deckId,
                        lang = lang,
                        level = level,
                        front = front,
                        reading = if (lang == "ko") "" else obj.optString("reading").trim(),
                        pos = obj.optString("pos").trim(),
                        back = back,
                        example = obj.optString("example").trim()
                    )
                )
            }
        }
    }

    fun parseCsvOrTsvDeck(raw: String, deckId: String, fallbackLang: String = "zh"): List<LearnCard> {
        val sep = if (raw.lineSequence().firstOrNull()?.contains('\t') == true) '\t' else ','
        return raw.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") }
            .mapIndexedNotNull { idx, line ->
                val cols = line.split(sep).map { it.trim().trim('"') }
                if (cols.size < 2) return@mapIndexedNotNull null
                if (idx == 0 && cols[0].equals("front", ignoreCase = true)) return@mapIndexedNotNull null
                val front = cols[0]
                val back = cols[1]
                if (front.isEmpty() || back.isEmpty()) return@mapIndexedNotNull null
                val lang = cols.getOrNull(4)?.ifBlank { fallbackLang } ?: fallbackLang
                val reading = if (lang == "ko") "" else cols.getOrNull(2).orEmpty()
                val example = cols.getOrNull(3).orEmpty()
                LearnCard(
                    id = "${deckId}_$idx",
                    deckId = deckId,
                    lang = lang,
                    level = 1,
                    front = front,
                    reading = reading,
                    back = back,
                    example = example
                )
            }
            .toList()
    }

    fun buildQuizChoices(target: LearnCard, pool: List<LearnCard>, count: Int = 4): List<String> {
        val distractors = pool.asSequence()
            .filter { it.id != target.id && !it.back.equals(target.back, ignoreCase = true) }
            .map { it.back }
            .distinct()
            .take((count - 1).coerceAtLeast(0))
            .toList()
        return (distractors + target.back).sortedBy { it.hashCode() xor target.id.hashCode() }
    }

    /**
     * Masks [card.front] inside [card.example] when available so Cloze Quiz tests contextual recall.
     */
    fun buildClozeSentence(card: LearnCard): String? {
        val ex = card.example.trim()
        if (ex.isEmpty() || ex.startsWith("Radical:")) return null
        return if (ex.contains(card.front)) ex.replace(card.front, "____") else ex
    }
}
