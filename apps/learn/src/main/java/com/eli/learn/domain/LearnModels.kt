package com.eli.learn.domain

enum class CardState {
    NEW,
    LEARNING,
    REVIEW,
    RELEARNING
}

enum class ReviewQuality(val score: Int, val label: String) {
    AGAIN(1, "Again"),
    HARD(2, "Hard"),
    GOOD(3, "Good"),
    EASY(4, "Easy")
}

enum class PinyinDisplayMode(val label: String) {
    ALL_WORDS("All words"),
    NEW_AND_LEARNING("New and learning"),
    REVEAL_ONLY("Reveal only")
}

enum class StudyMode(val label: String) {
    FLASHCARDS("Flashcards"),
    CLOZE_QUIZ("Cloze"),
    LISTEN("Listen"),
    BREAKDOWN("Breakdown")
}

data class LearnCard(
    val id: String,
    val deckId: String,
    val lang: String,
    val level: Int,
    val front: String,
    val reading: String = "",
    val pos: String = "",
    val back: String,
    val example: String = "",
    val audioPath: String? = null,
    val tags: List<String> = emptyList()
)

data class CardProgress(
    val cardId: String,
    val state: CardState = CardState.NEW,
    val stabilityDays: Double = 0.0,
    val difficulty: Double = 5.0,
    val reps: Int = 0,
    val lapses: Int = 0,
    val stepIndex: Int = 0,
    val dueAtMs: Long = 0L,
    val lastReviewedAtMs: Long = 0L,
    val suspended: Boolean = false,
    val buriedUntilDay: Long = 0L
) {
    val isLeech: Boolean get() = lapses >= 8
    val isKnown: Boolean get() = state == CardState.REVIEW && stabilityDays >= 3.0
    val isMature: Boolean get() = state == CardState.REVIEW && stabilityDays >= 21.0
}

data class LearnDeck(
    val id: String,
    val title: String,
    val lang: String,
    val level: Int,
    val isBuiltIn: Boolean,
    val isUnlocked: Boolean,
    val totalCount: Int,
    val newCount: Int,
    val learningCount: Int,
    val dueCount: Int,
    val knownCount: Int
) {
    val masteryFraction: Float
        get() = if (totalCount == 0) 0f else (knownCount.toFloat() / totalCount.toFloat()).coerceIn(0f, 1f)
}

data class LearnReviewEvent(
    val cardId: String,
    val quality: ReviewQuality,
    val timestampMs: Long,
    val previous: CardProgress
)

data class LearnPrefs(
    val activeLang: String = "zh",
    val activeDeckId: String = "zh_hsk_1",
    val pinyinMode: PinyinDisplayMode = PinyinDisplayMode.NEW_AND_LEARNING,
    val dailyNewLimit: Int = 20,
    val dailyReviewLimit: Int = 120,
    val targetRetention: Double = 0.90,
    val ttsRate: Float = 1.0f,
    val unlockedLevelsOverride: Set<String> = emptySet()
)
