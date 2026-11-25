package com.eli.thekeyboard.layout

import com.eli.thekeyboard.LanguageMode

enum class KeyLayer {
    ALPHA,
    SYMBOLS_1,
    SYMBOLS_2,
    NUMBER_PAD,
    PHONE_PAD
}

enum class InputVariationMode {
    NORMAL,
    EMAIL,
    URL,
    PASSWORD,
    NUMBER,
    DECIMAL,
    PHONE
}

enum class ImeActionType(val label: String) {
    ENTER("↵"),
    SEARCH("Search"),
    SEND("Send"),
    NEXT("Next"),
    DONE("Done"),
    GO("Go"),
    PREVIOUS("Prev")
}

data class KeySpec(
    val id: String,
    val label: String,
    val outputText: String = label,
    val secondaryLabel: String? = null,
    val longPressOptions: List<String> = emptyList(),
    val weight: Float = 1f,
    val isModifier: Boolean = false,
    val isAction: Boolean = false
)

object KeyboardLayoutData {

    val numberRowDigits: List<KeySpec> = listOf(
        KeySpec("num_1", "1", "1", "!", listOf("!", "¹", "½", "⅓", "¼")),
        KeySpec("num_2", "2", "2", "@", listOf("@", "²", "⅔")),
        KeySpec("num_3", "3", "3", "#", listOf("#", "³", "¾", "⅜")),
        KeySpec("num_4", "4", "4", "$", listOf("$", "€", "£", "¥", "₩", "¢")),
        KeySpec("num_5", "5", "5", "%", listOf("%", "‰", "⅝")),
        KeySpec("num_6", "6", "6", "^", listOf("^", "↑")),
        KeySpec("num_7", "7", "7", "&", listOf("&", "⅞")),
        KeySpec("num_8", "8", "8", "*", listOf("*", "∞", "×")),
        KeySpec("num_9", "9", "9", "(", listOf("(", "[", "{", "<")),
        KeySpec("num_0", "0", "0", ")", listOf(")", "]", "}", ">", "°", "∅"))
    )

    fun getAlphaRows(
        language: LanguageMode,
        shiftState: Int,
        showNumberRow: Boolean
    ): List<List<KeySpec>> {
        val shifted = shiftState > 0
        return when (language) {
            LanguageMode.EN_US, LanguageMode.ZH_CN -> {
                val isZh = language == LanguageMode.ZH_CN
                val row1 = listOf(
                    alphaKey("q", "1", listOf("1", "%"), shifted, showNumberRow, isZh),
                    alphaKey("w", "2", listOf("2", "~"), shifted, showNumberRow, isZh),
                    alphaKey("e", "3", if (isZh) listOf("3", "€", "é", "è") else listOf("3", "é", "è", "ê", "ë", "ē"), shifted, showNumberRow, isZh),
                    alphaKey("r", "4", listOf("4", "®"), shifted, showNumberRow, isZh),
                    alphaKey("t", "5", listOf("5", "™", "þ"), shifted, showNumberRow, isZh),
                    alphaKey("y", "6", listOf("6", "ý", "ÿ", "¥"), shifted, showNumberRow, isZh),
                    alphaKey("u", "7", if (isZh) listOf("7", "ü", "ú", "ù") else listOf("7", "ú", "ù", "û", "ü", "ū"), shifted, showNumberRow, isZh),
                    alphaKey("i", "8", listOf("8", "í", "ì", "î", "ï", "ī"), shifted, showNumberRow, isZh),
                    alphaKey("o", "9", listOf("9", "ó", "ò", "ô", "ö", "œ", "ø", "ō"), shifted, showNumberRow, isZh),
                    alphaKey("p", "0", listOf("0", "¶", "="), shifted, showNumberRow, isZh)
                )
                val row2 = listOf(
                    alphaKey("a", "@", if (isZh) listOf("@", "ā", "á", "ǎ", "à") else listOf("@", "à", "á", "â", "ä", "æ", "ã", "å", "ā"), shifted, false, isZh),
                    alphaKey("s", "#", listOf("#", "ß", "ś", "š", "$"), shifted, false, isZh),
                    alphaKey("d", if (isZh) "￥" else "$", listOf("$", "€", "£", "¥", "₩"), shifted, false, isZh),
                    alphaKey("f", "%", listOf("%", "_"), shifted, false, isZh),
                    alphaKey("g", "&", listOf("&", "°"), shifted, false, isZh),
                    alphaKey("h", "-", listOf("-", "—", "–", "_"), shifted, false, isZh),
                    alphaKey("j", "+", listOf("+", "±", "="), shifted, false, isZh),
                    alphaKey("k", if (isZh) "（" else "(", listOf("(", "[", "{", "<", "（"), shifted, false, isZh),
                    alphaKey("l", if (isZh) "）" else ")", listOf(")", "]", "}", ">", "）", "ł"), shifted, false, isZh)
                )
                val row3 = listOf(
                    alphaKey("z", "*", listOf("*", "ž", "ź", "ż"), shifted, false, isZh),
                    alphaKey("x", "\"", if (isZh) listOf("“", "”", "\"") else listOf("\"", "“", "”", "«", "»"), shifted, false, isZh),
                    alphaKey("c", "'", if (isZh) listOf("'", "‘", "’", "ç") else listOf("'", "’", "ç", "ć", "č"), shifted, false, isZh),
                    alphaKey("v", ":", if (isZh) listOf("：", ":", "、") else listOf(":", "/", "\\"), shifted, false, isZh),
                    alphaKey("b", ";", if (isZh) listOf("；", ";") else listOf(";", "|"), shifted, false, isZh),
                    alphaKey("n", "!", if (isZh) listOf("！", "!", "ñ") else listOf("!", "ñ", "ń", "¡"), shifted, false, isZh),
                    alphaKey("m", "?", if (isZh) listOf("？", "?", "…") else listOf("?", "¿", "/"), shifted, false, isZh)
                )
                listOf(row1, row2, row3)
            }

            LanguageMode.KO_KR -> {
                val row1 = listOf(
                    koKey("q", "ㅂ", "ㅃ", "1", shifted),
                    koKey("w", "ㅈ", "ㅉ", "2", shifted),
                    koKey("e", "ㄷ", "ㄸ", "3", shifted),
                    koKey("r", "ㄱ", "ㄲ", "4", shifted),
                    koKey("t", "ㅅ", "ㅆ", "5", shifted),
                    koKey("y", "ㅛ", null, if (showNumberRow) null else "6", shifted),
                    koKey("u", "ㅕ", null, if (showNumberRow) null else "7", shifted),
                    koKey("i", "ㅑ", null, if (showNumberRow) null else "8", shifted),
                    koKey("o", "ㅐ", "ㅒ", "9", shifted),
                    koKey("p", "ㅔ", "ㅖ", "0", shifted)
                )
                val row2 = listOf(
                    koKey("a", "ㅁ", null, "@", shifted),
                    koKey("s", "ㄴ", null, "#", shifted),
                    koKey("d", "ㅇ", null, "₩", shifted),
                    koKey("f", "ㄹ", null, "%", shifted),
                    koKey("g", "ㅎ", null, "&", shifted),
                    koKey("h", "ㅗ", null, "-", shifted),
                    koKey("j", "ㅓ", null, "+", shifted),
                    koKey("k", "ㅏ", null, "(", shifted),
                    koKey("l", "ㅣ", null, ")", shifted)
                )
                val row3 = listOf(
                    koKey("z", "ㅋ", null, "*", shifted),
                    koKey("x", "ㅌ", null, "\"", shifted),
                    koKey("c", "ㅊ", null, "'", shifted),
                    koKey("v", "ㅍ", null, ":", shifted),
                    koKey("b", "ㅠ", null, ";", shifted),
                    koKey("n", "ㅜ", null, "!", shifted),
                    koKey("m", "ㅡ", null, "?", shifted)
                )
                listOf(row1, row2, row3)
            }
        }
    }

    private fun alphaKey(
        base: String,
        secondary: String,
        alternates: List<String>,
        shifted: Boolean,
        hideDigitSecondary: Boolean,
        isZh: Boolean
    ): KeySpec {
        val display = if (shifted && !isZh) base.uppercase() else base
        val casedAlternates = if (shifted && !isZh) {
            alternates.map { if (it.length == 1 && it[0].isLetter()) it.uppercase() else it }
        } else {
            alternates
        }
        val sec = if (hideDigitSecondary && secondary.length == 1 && secondary[0].isDigit()) null else secondary
        return KeySpec(
            id = "key_$base",
            label = display,
            outputText = display,
            secondaryLabel = sec,
            longPressOptions = (listOfNotNull(sec) + casedAlternates).distinct()
        )
    }

    private fun koKey(
        id: String,
        normalJamo: String,
        shiftJamo: String?,
        secondarySymbol: String?,
        shifted: Boolean
    ): KeySpec {
        val activeJamo = if (shifted && shiftJamo != null) shiftJamo else normalJamo
        val topRightHint = shiftJamo ?: secondarySymbol
        val options = listOfNotNull(shiftJamo, secondarySymbol).distinct()
        return KeySpec(
            id = "ko_$id",
            label = activeJamo,
            outputText = activeJamo,
            secondaryLabel = if (shifted && shiftJamo != null) normalJamo else topRightHint,
            longPressOptions = options
        )
    }

    fun getSymbolsPage1(language: LanguageMode): List<List<KeySpec>> {
        val isZh = language == LanguageMode.ZH_CN
        val row1 = listOf("1", "2", "3", "4", "5", "6", "7", "8", "9", "0").map {
            KeySpec("sym1_$it", it, it)
        }
        val row2 = if (isZh) {
            listOf("@", "#", "￥", "_", "&", "—", "+", "（", "）", "/").map {
                KeySpec("sym1_$it", it, it)
            }
        } else {
            listOf(
                KeySpec("sym1_at", "@", "@"),
                KeySpec("sym1_hash", "#", "#"),
                KeySpec("sym1_dollar", "$", "$", "€", listOf("€", "£", "¥", "₩", "¢", "₹")),
                KeySpec("sym1_under", "_", "_"),
                KeySpec("sym1_amp", "&", "&"),
                KeySpec("sym1_dash", "-", "-", "—", listOf("—", "–", "•")),
                KeySpec("sym1_plus", "+", "+", "±", listOf("±", "=")),
                KeySpec("sym1_lparen", "(", "(", "[", listOf("[", "{", "<")),
                KeySpec("sym1_rparen", ")", ")", "]", listOf("]", "}", ">")),
                KeySpec("sym1_slash", "/", "/", "\\", listOf("\\", "|"))
            )
        }
        val row3 = if (isZh) {
            listOf("……", "“", "”", "‘", "’", "：", "；", "！", "？").map {
                KeySpec("sym1_$it", it, it)
            }
        } else {
            listOf(
                KeySpec("sym1_star", "*", "*", "†", listOf("†", "‡", "★")),
                KeySpec("sym1_dquote", "\"", "\"", "“", listOf("“", "”", "«", "»")),
                KeySpec("sym1_squote", "'", "'", "’", listOf("‘", "’", "`")),
                KeySpec("sym1_colon", ":", ":"),
                KeySpec("sym1_semi", ";", ";"),
                KeySpec("sym1_excl", "!", "!", "¡", listOf("¡")),
                KeySpec("sym1_quest", "?", "?", "¿", listOf("¿"))
            )
        }
        return listOf(row1, row2, row3)
    }

    fun getSymbolsPage2(language: LanguageMode): List<List<KeySpec>> {
        val isZh = language == LanguageMode.ZH_CN
        val row1 = listOf("~", "`", "|", "•", "√", "π", "÷", "×", "§", "Δ").map {
            KeySpec("sym2_$it", it, it)
        }
        val row2 = listOf("£", "€", "¥", "₩", "^", "°", "=", "{", "}", "\\").map {
            KeySpec("sym2_$it", it, it)
        }
        val row3 = if (isZh) {
            listOf("%", "、", "《", "》", "【", "】", "『", "』").map {
                KeySpec("sym2_$it", it, it)
            }
        } else {
            listOf("%", "©", "®", "™", "✓", "[", "]", "<", ">").map {
                KeySpec("sym2_$it", it, it)
            }
        }
        return listOf(row1, row2, row3)
    }

    val numberPadRows: List<List<KeySpec>> = listOf(
        listOf(
            KeySpec("np_1", "1", "1", weight = 1f),
            KeySpec("np_2", "2", "2", "ABC", weight = 1f),
            KeySpec("np_3", "3", "3", "DEF", weight = 1f),
            KeySpec("np_dash", "-", "-", weight = 0.8f, isModifier = true)
        ),
        listOf(
            KeySpec("np_4", "4", "4", "GHI", weight = 1f),
            KeySpec("np_5", "5", "5", "JKL", weight = 1f),
            KeySpec("np_6", "6", "6", "MNO", weight = 1f),
            KeySpec("np_space", "␣", " ", weight = 0.8f, isModifier = true)
        ),
        listOf(
            KeySpec("np_7", "7", "7", "PQRS", weight = 1f),
            KeySpec("np_8", "8", "8", "TUV", weight = 1f),
            KeySpec("np_9", "9", "9", "WXYZ", weight = 1f),
            KeySpec("np_del", "⌫", "BACKSPACE", weight = 0.8f, isModifier = true)
        ),
        listOf(
            KeySpec("np_comma", ",", ",", null, listOf("+", "*", "#"), weight = 1f, isModifier = true),
            KeySpec("np_0", "0", "0", "+", listOf("+"), weight = 1f),
            KeySpec("np_dot", ".", ".", weight = 1f, isModifier = true),
            KeySpec("np_enter", "↵", "ENTER", weight = 0.8f, isAction = true)
        )
    )

    val phonePadRows: List<List<KeySpec>> = listOf(
        listOf(
            KeySpec("ph_1", "1", "1", " "),
            KeySpec("ph_2", "2", "2", "ABC"),
            KeySpec("ph_3", "3", "3", "DEF"),
            KeySpec("ph_del", "⌫", "BACKSPACE", weight = 0.8f, isModifier = true)
        ),
        listOf(
            KeySpec("ph_4", "4", "4", "GHI"),
            KeySpec("ph_5", "5", "5", "JKL"),
            KeySpec("ph_6", "6", "6", "MNO"),
            KeySpec("ph_pause", ",", ",", "Pause", weight = 0.8f, isModifier = true)
        ),
        listOf(
            KeySpec("ph_7", "7", "7", "PQRS"),
            KeySpec("ph_8", "8", "8", "TUV"),
            KeySpec("ph_9", "9", "9", "WXYZ"),
            KeySpec("ph_wait", ";", ";", "Wait", weight = 0.8f, isModifier = true)
        ),
        listOf(
            KeySpec("ph_star", "*", "*"),
            KeySpec("ph_0", "0", "0", "+", listOf("+")),
            KeySpec("ph_hash", "#", "#"),
            KeySpec("ph_enter", "↵", "ENTER", weight = 0.8f, isAction = true)
        )
    )

    fun getPeriodLongPressOptions(
        language: LanguageMode,
        variation: InputVariationMode
    ): List<String> {
        val base = when (language) {
            LanguageMode.ZH_CN -> listOf("？", "！", "，", "、", "；", "：", "“", "”", "……", ".")
            else -> listOf("?", "!", ",", ";", ":", "'", "\"", "-", "/", "@", "…")
        }
        return when (variation) {
            InputVariationMode.EMAIL, InputVariationMode.URL -> listOf(".com", ".org", ".net", ".edu", ".co") + base
            else -> base
        }
    }
}
