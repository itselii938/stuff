package com.eli.learn.domain

data class BreakdownUnit(
    val glyph: String,
    val detail: String
)

object CharacterBreakdown {
    private val CHOSEONG = arrayOf(
        "ㄱ", "ㄲ", "ㄴ", "ㄷ", "ㄸ", "ㄹ", "ㅁ", "ㅂ", "ㅃ", "ㅅ",
        "ㅆ", "ㅇ", "ㅈ", "ㅉ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"
    )
    private val JUNGSEONG = arrayOf(
        "ㅏ", "ㅐ", "ㅑ", "ㅒ", "ㅓ", "ㅔ", "ㅕ", "ㅖ", "ㅗ", "ㅘ",
        "ㅙ", "ㅚ", "ㅛ", "ㅜ", "ㅝ", "ㅞ", "ㅟ", "ㅠ", "ㅡ", "ㅢ", "ㅣ"
    )
    private val JONGSEONG = arrayOf(
        "", "ㄱ", "ㄲ", "ㄳ", "ㄴ", "ㄵ", "ㄶ", "ㄷ", "ㄹ", "ㄺ",
        "ㄻ", "ㄼ", "ㄽ", "ㄾ", "ㄿ", "ㅀ", "ㅁ", "ㅂ", "ㅄ", "ㅅ",
        "ㅆ", "ㅇ", "ㅈ", "ㅊ", "ㅋ", "ㅌ", "ㅍ", "ㅎ"
    )

    fun decomposeHangul(word: String): List<BreakdownUnit> {
        return word.mapNotNull { ch ->
            val code = ch.code
            if (code in 0xAC00..0xD7A3) {
                val base = code - 0xAC00
                val cho = base / (21 * 28)
                val jung = (base % (21 * 28)) / 28
                val jong = base % 28
                val parts = buildList {
                    add(CHOSEONG[cho])
                    add(JUNGSEONG[jung])
                    if (jong > 0) add(JONGSEONG[jong])
                }.joinToString(" + ")
                BreakdownUnit(ch.toString(), parts)
            } else if (!ch.isWhitespace()) {
                BreakdownUnit(ch.toString(), "Symbol")
            } else null
        }
    }

    fun decomposeMandarin(
        word: String,
        reading: String,
        singleCharHints: Map<String, String>
    ): List<BreakdownUnit> {
        val syllables = reading.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
        val chars = word.filter { !it.isWhitespace() }
        return chars.mapIndexed { idx, ch ->
            val syl = syllables.getOrNull(idx).orEmpty()
            val hint = singleCharHints[ch.toString()].orEmpty()
            val detail = listOf(syl, hint).filter { it.isNotBlank() }.joinToString(" · ")
                .ifBlank { "Character" }
            BreakdownUnit(ch.toString(), detail)
        }
    }
}
