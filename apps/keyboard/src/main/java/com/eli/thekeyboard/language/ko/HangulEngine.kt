package com.eli.thekeyboard.language.ko

/**
 * Korean 2-Beolsik (두벌식) Hangul Syllable Automaton & Predictor.
 *
 * Implements full Unicode Hangul Syllable block (U+AC00..U+D7A3) composition,
 * compound vowels (ㅘ ㅙ ㅚ ㅝ ㅞ ㅟ ㅢ), compound batchim (ㄳ ㄵ ㄶ ㄺ ㄻ ㄼ ㄽ ㄾ ㄿ ㅀ ㅄ),
 * batchim liaison migration when followed by a vowel (한+ㅏ -> 하나, 값+ㅏ -> 갑사),
 * optional twin-consonant double tap (ㄱ+ㄱ -> ㄲ), and step-by-step jamo backspace.
 */
class HangulEngine {

    data class InputResult(
        val committedPrefix: String = "",
        val composingSyllable: String = ""
    )

    private var cho: Char? = null
    private var jung: Char? = null
    private var jong: Char? = null
    private var lastJamoTimeMs: Long = 0L
    private val userWordCounts = mutableMapOf<String, Int>()

    fun recordCommittedWord(word: String, incognito: Boolean = false) {
        if (incognito) return
        val clean = word.trim()
        if (clean.length < 2) return
        userWordCounts[clean] = (userWordCounts[clean] ?: 0) + 1
    }

    fun forgetWord(word: String) {
        userWordCounts.remove(word.trim())
    }

    fun clearLearned() {
        userWordCounts.clear()
    }

    val isComposing: Boolean
        get() = cho != null || jung != null || jong != null

    fun currentSyllable(): String {
        val c = cho
        val v = jung
        val f = jong
        return when {
            c != null && v != null -> composeSyllable(c, v, f)?.toString() ?: "$c$v${f ?: ""}"
            c != null -> c.toString()
            v != null -> v.toString()
            else -> ""
        }
    }

    fun reset() {
        cho = null
        jung = null
        jong = null
    }

    /**
     * Feeds a single Compatibility Jamo into the 2-beolsik state machine.
     */
    fun inputJamo(
        jamo: Char,
        allowDoubleTapTwin: Boolean = true,
        nowMs: Long = System.currentTimeMillis()
    ): InputResult {
        val isConsonant = jamo in CONSONANTS
        val isVowel = jamo in VOWELS
        if (!isConsonant && !isVowel) {
            val prev = flush()
            return InputResult(committedPrefix = prev + jamo, composingSyllable = "")
        }

        val rapidRepeat = (nowMs - lastJamoTimeMs) in 1..380
        lastJamoTimeMs = nowMs

        if (isConsonant) {
            val c = cho
            val v = jung
            val f = jong
            return when {
                // S0: Empty -> S1 (Choseong)
                c == null && v == null -> {
                    cho = jamo
                    InputResult(composingSyllable = currentSyllable())
                }
                // S1: Only Choseong -> check twin consonant (ㄱ+ㄱ->ㄲ) or commit & start new Choseong
                c != null && v == null -> {
                    val twin = if (allowDoubleTapTwin && rapidRepeat && c == jamo) TWIN_CONSONANT[c] else null
                    if (twin != null) {
                        cho = twin
                        InputResult(composingSyllable = currentSyllable())
                    } else {
                        val committed = currentSyllable()
                        reset()
                        cho = jamo
                        InputResult(committedPrefix = committed, composingSyllable = currentSyllable())
                    }
                }
                // Standalone vowel -> commit standalone vowel, start new Choseong
                c == null && v != null -> {
                    val committed = currentSyllable()
                    reset()
                    cho = jamo
                    InputResult(committedPrefix = committed, composingSyllable = currentSyllable())
                }
                // S2: Choseong + Jungseong (no Jongseong yet)
                c != null && v != null && f == null -> {
                    if (jamo in JONG_INDEX) {
                        jong = jamo
                        InputResult(composingSyllable = currentSyllable())
                    } else {
                        // ㄸ, ㅃ, ㅉ cannot be batchim -> finalize current syllable and start next Choseong
                        val committed = currentSyllable()
                        reset()
                        cho = jamo
                        InputResult(committedPrefix = committed, composingSyllable = currentSyllable())
                    }
                }
                // S3: Choseong + Jungseong + Jongseong
                c != null && v != null && f != null -> {
                    // Check twin batchim on rapid repeat (ㄱ+ㄱ->ㄲ, ㅅ+ㅅ->ㅆ) or compound batchim (ㄹ+ㄱ->ㄺ)
                    val twinJong = if (allowDoubleTapTwin && rapidRepeat && f == jamo && TWIN_CONSONANT[f] in JONG_INDEX) {
                        TWIN_CONSONANT[f]
                    } else null
                    val compound = twinJong ?: COMPOUND_JONG[f to jamo]
                    if (compound != null) {
                        jong = compound
                        InputResult(composingSyllable = currentSyllable())
                    } else {
                        val committed = currentSyllable()
                        reset()
                        cho = jamo
                        InputResult(committedPrefix = committed, composingSyllable = currentSyllable())
                    }
                }
                else -> InputResult(composingSyllable = currentSyllable())
            }
        } else {
            // Input is a Vowel
            val c = cho
            val v = jung
            val f = jong
            return when {
                // S0: Empty -> standalone vowel
                c == null && v == null -> {
                    jung = jamo
                    InputResult(composingSyllable = currentSyllable())
                }
                // Standalone vowel + vowel -> try compound vowel (ㅗ+ㅏ=ㅘ)
                c == null && v != null -> {
                    val compound = COMPOUND_JUNG[v to jamo]
                    if (compound != null) {
                        jung = compound
                        InputResult(composingSyllable = currentSyllable())
                    } else {
                        val committed = currentSyllable()
                        reset()
                        jung = jamo
                        InputResult(committedPrefix = committed, composingSyllable = currentSyllable())
                    }
                }
                // S1: Choseong + Vowel -> S2
                c != null && v == null -> {
                    jung = jamo
                    InputResult(composingSyllable = currentSyllable())
                }
                // S2: Choseong + Jungseong (no Jongseong) + Vowel -> try compound vowel
                c != null && v != null && f == null -> {
                    val compound = COMPOUND_JUNG[v to jamo]
                    if (compound != null) {
                        jung = compound
                        InputResult(composingSyllable = currentSyllable())
                    } else {
                        val committed = currentSyllable()
                        reset()
                        jung = jamo
                        InputResult(committedPrefix = committed, composingSyllable = currentSyllable())
                    }
                }
                // S3: Choseong + Jungseong + Jongseong + Vowel -> Liaison migration (연음)!
                c != null && v != null && f != null -> {
                    val split = SPLIT_JONG[f]
                    if (split != null) {
                        // Compound batchim (e.g. 값 + ㅏ -> 갑 + 사)
                        jong = split.first
                        val committed = currentSyllable()
                        reset()
                        cho = split.second
                        jung = jamo
                        InputResult(committedPrefix = committed, composingSyllable = currentSyllable())
                    } else {
                        // Single batchim (e.g. 한 + ㅏ -> 하 + 나)
                        jong = null
                        val committed = currentSyllable()
                        reset()
                        cho = f
                        jung = jamo
                        InputResult(committedPrefix = committed, composingSyllable = currentSyllable())
                    }
                }
                else -> InputResult(composingSyllable = currentSyllable())
            }
        }
    }

    /**
     * Reverses one jamo step inside the currently composing syllable.
     * Returns true if a jamo was consumed from the active syllable, false if already empty.
     */
    fun backspace(): Boolean {
        val f = jong
        val v = jung
        val c = cho
        return when {
            f != null -> {
                val split = SPLIT_JONG[f]
                jong = split?.first
                true
            }
            v != null -> {
                val split = SPLIT_JUNG[v]
                jung = split?.first
                true
            }
            c != null -> {
                cho = null
                true
            }
            else -> false
        }
    }

    fun flush(): String {
        val out = currentSyllable()
        reset()
        return out
    }

    fun getSuggestions(
        currentWord: String,
        previousWord: String = "",
        blockedSuggestions: Set<String> = emptySet()
    ): List<String> {
        val clean = currentWord.trim()
        if (clean.isEmpty()) {
            val base = NEXT_WORD_MAP[previousWord] ?: DEFAULT_SUGGESTIONS
            return base.filter { it.lowercase() !in blockedSuggestions }.take(3)
        }
        val matches = mutableListOf<String>()
        matches.add(clean)

        // Include user-learned Korean words only if typed >= 3 times
        val learnedMatches = userWordCounts.entries
            .filter { it.value >= 3 && it.key != clean && it.key.startsWith(clean) && it.key.lowercase() !in blockedSuggestions }
            .sortedByDescending { it.value }
            .map { it.key }
        matches.addAll(learnedMatches.take(2))

        for (word in KOREAN_LEXICON) {
            if (word != clean && word.startsWith(clean) && word !in matches && word.lowercase() !in blockedSuggestions) {
                matches.add(word)
                if (matches.size >= 8) break
            }
        }
        if (matches.size < 4 && clean.length == 1 && clean[0] in CHO_MAP_EXAMPLES) {
            for (cand in CHO_MAP_EXAMPLES[clean[0]].orEmpty()) {
                if (cand !in matches && cand.lowercase() !in blockedSuggestions) matches.add(cand)
            }
        }
        return matches.take(6)
    }

    companion object {
        private val CHO_LIST = charArrayOf(
            'ㄱ', 'ㄲ', 'ㄴ', 'ㄷ', 'ㄸ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅃ', 'ㅅ',
            'ㅆ', 'ㅇ', 'ㅈ', 'ㅉ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
        )
        private val JUNG_LIST = charArrayOf(
            'ㅏ', 'ㅐ', 'ㅑ', 'ㅒ', 'ㅓ', 'ㅔ', 'ㅕ', 'ㅖ', 'ㅗ', 'ㅘ',
            'ㅙ', 'ㅚ', 'ㅛ', 'ㅜ', 'ㅝ', 'ㅞ', 'ㅟ', 'ㅠ', 'ㅡ', 'ㅢ', 'ㅣ'
        )
        private val JONG_LIST = charArrayOf(
            '\u0000', 'ㄱ', 'ㄲ', 'ㄳ', 'ㄴ', 'ㄵ', 'ㄶ', 'ㄷ', 'ㄹ', 'ㄺ',
            'ㄻ', 'ㄼ', 'ㄽ', 'ㄾ', 'ㄿ', 'ㅀ', 'ㅁ', 'ㅂ', 'ㅄ', 'ㅅ',
            'ㅆ', 'ㅇ', 'ㅈ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ'
        )

        private val CHO_INDEX = CHO_LIST.withIndex().associate { (i, c) -> c to i }
        private val JUNG_INDEX = JUNG_LIST.withIndex().associate { (i, c) -> c to i }
        private val JONG_INDEX = JONG_LIST.drop(1).withIndex().associate { (i, c) -> c to (i + 1) }

        val CONSONANTS = CHO_INDEX.keys
        val VOWELS = JUNG_INDEX.keys

        val TWIN_CONSONANT = mapOf(
            'ㄱ' to 'ㄲ',
            'ㄷ' to 'ㄸ',
            'ㅂ' to 'ㅃ',
            'ㅅ' to 'ㅆ',
            'ㅈ' to 'ㅉ'
        )

        val SHIFT_MAP = mapOf(
            'ㅂ' to 'ㅃ',
            'ㅈ' to 'ㅉ',
            'ㄷ' to 'ㄸ',
            'ㄱ' to 'ㄲ',
            'ㅅ' to 'ㅆ',
            'ㅐ' to 'ㅒ',
            'ㅔ' to 'ㅖ'
        )

        val COMPOUND_JUNG = mapOf(
            ('ㅗ' to 'ㅏ') to 'ㅘ',
            ('ㅗ' to 'ㅐ') to 'ㅙ',
            ('ㅗ' to 'ㅣ') to 'ㅚ',
            ('ㅜ' to 'ㅓ') to 'ㅝ',
            ('ㅜ' to 'ㅔ') to 'ㅞ',
            ('ㅜ' to 'ㅣ') to 'ㅟ',
            ('ㅡ' to 'ㅣ') to 'ㅢ'
        )

        val SPLIT_JUNG = COMPOUND_JUNG.entries.associate { (k, v) -> v to k }

        val COMPOUND_JONG = mapOf(
            ('ㄱ' to 'ㅅ') to 'ㄳ',
            ('ㄴ' to 'ㅈ') to 'ㄵ',
            ('ㄴ' to 'ㅎ') to 'ㄶ',
            ('ㄹ' to 'ㄱ') to 'ㄺ',
            ('ㄹ' to 'ㅁ') to 'ㄻ',
            ('ㄹ' to 'ㅂ') to 'ㄼ',
            ('ㄹ' to 'ㅅ') to 'ㄽ',
            ('ㄹ' to 'ㅌ') to 'ㄾ',
            ('ㄹ' to 'ㅍ') to 'ㄿ',
            ('ㄹ' to 'ㅎ') to 'ㅀ',
            ('ㅂ' to 'ㅅ') to 'ㅄ'
        )

        val SPLIT_JONG = COMPOUND_JONG.entries.associate { (k, v) -> v to k }

        fun composeSyllable(cho: Char, jung: Char, jong: Char?): Char? {
            val choIdx = CHO_INDEX[cho] ?: return null
            val jungIdx = JUNG_INDEX[jung] ?: return null
            val jongIdx = if (jong == null) 0 else (JONG_INDEX[jong] ?: return null)
            val code = 0xAC00 + (choIdx * 21 * 28) + (jungIdx * 28) + jongIdx
            return code.toChar()
        }

        private val DEFAULT_SUGGESTIONS = listOf("안녕하세요", "감사합니다", "오늘", "지금", "좋아요")

        private val NEXT_WORD_MAP = mapOf(
            "안녕" to listOf("하세요", "히", "오늘"),
            "안녕하세요" to listOf("반갑습니다", "오늘", "저는"),
            "감사" to listOf("합니다", "해요", "드립니다"),
            "오늘" to listOf("은", "도", "날씨", "저녁", "점심"),
            "내일" to listOf("봐요", "만나요", "은", "시간"),
            "지금" to listOf("어디야", "뭐해", "바로", "갈게"),
            "우리" to listOf("같이", "집에", "내일", "만나자"),
            "너무" to listOf("좋아요", "맛있어요", "보고싶어", "고마워")
        )

        private val CHO_MAP_EXAMPLES = mapOf(
            'ㅇ' to listOf("안녕하세요", "오늘", "우리", "알겠어요"),
            'ㄱ' to listOf("감사합니다", "괜찮아요", "그리고", "그래요"),
            'ㅈ' to listOf("지금", "정말", "좋아요", "죄송합니다"),
            'ㅎ' to listOf("한국어", "화이팅", "하지만", "함께"),
            'ㅅ' to listOf("사랑해요", "시간", "생각", "사실"),
            'ㅂ' to listOf("반갑습니다", "보고싶어요", "바로", "부탁합니다"),
            'ㅁ' to listOf("맞아요", "맛있어요", "미안해요", "뭐해요"),
            'ㄴ' to listOf("네", "내일", "너무", "나중에")
        )

        private val KOREAN_LEXICON = listOf(
            "안녕하세요", "안녕", "안녕히", "감사합니다", "감사해요", "고마워요", "고마워",
            "반갑습니다", "반가워요", "죄송합니다", "미안해요", "미안해", "괜찮아요", "괜찮아",
            "좋아요", "좋아", "좋은", "정말", "진짜", "너무", "많이", "조금", "아주",
            "오늘", "오늘은", "오늘도", "내일", "내일은", "어제", "지금", "지금은", "나중에", "이따가",
            "우리", "제가", "나는", "너는", "당신", "여러분", "친구", "가족", "사람", "마음",
            "사랑해요", "사랑해", "보고싶어요", "보고싶어", "축하합니다", "축하해요", "화이팅", "응원합니다",
            "맛있어요", "맛있게", "먹었어요", "배고파요", "커피", "점심", "저녁", "아침", "음식",
            "어디예요", "어디야", "뭐해요", "뭐해", "언제", "어떻게", "왜요", "누구", "무엇",
            "알겠습니다", "알겠어요", "알겠어", "맞아요", "맞아", "아니요", "아니야", "네", "예", "응",
            "갈게요", "갈게", "오고있어요", "도착했어요", "출발했어요", "집에", "회사", "학교",
            "한국", "한국어", "서울", "시간", "약속", "주말", "휴일", "날씨", "비", "눈",
            "행복하세요", "건강하세요", "수고하셨습니다", "수고했어요", "고생했어요", "잘자요", "좋은꿈",
            "생각", "문제", "질문", "답변", "확인", "연락", "메시지", "전화", "사진", "영상",
            "컴퓨터", "핸드폰", "키보드", "인터넷", "게임", "음악", "영화", "책", "공부", "운동"
        )
    }
}
