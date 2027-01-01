package com.eli.learn.domain

/**
 * Pure JVM helpers for card overlay routing, deck counts, and review log undo/restore.
 */
object LearnCardStoreLogic {
    data class CardEditOutcome(
        val isBuiltInOverride: Boolean,
        val updatedCard: LearnCard,
        val nextOverrides: Map<String, LearnCard>,
        val nextCustomCards: List<LearnCard>
    )

    fun mergeCards(
        builtInCards: List<LearnCard>,
        overrides: Map<String, LearnCard>,
        customCards: List<LearnCard>
    ): List<LearnCard> {
        val overlaid = builtInCards.map { c -> overrides[c.id] ?: c }
        val builtInIds = builtInCards.mapTo(HashSet(builtInCards.size)) { it.id }
        val filteredCustom = customCards.filterNot { it.id in builtInIds }
        return overlaid + filteredCustom
    }

    fun applyCardEdit(
        card: LearnCard,
        builtInCards: List<LearnCard>,
        currentOverrides: Map<String, LearnCard>,
        currentCustomCards: List<LearnCard>
    ): CardEditOutcome {
        val existingBuiltIn = builtInCards.firstOrNull { it.id == card.id }
        if (existingBuiltIn != null) {
            val fixed = card.copy(
                deckId = existingBuiltIn.deckId,
                lang = existingBuiltIn.lang,
                level = existingBuiltIn.level
            )
            val nextOverrides = currentOverrides.toMutableMap().apply { put(fixed.id, fixed) }
            return CardEditOutcome(
                isBuiltInOverride = true,
                updatedCard = fixed,
                nextOverrides = nextOverrides,
                nextCustomCards = currentCustomCards
            )
        }
        val deckId = card.deckId.ifBlank { "custom_${card.lang}" }
        val fixed = card.copy(deckId = deckId)
        val nextCustom = currentCustomCards.filterNot { it.id == fixed.id } + fixed
        return CardEditOutcome(
            isBuiltInOverride = false,
            updatedCard = fixed,
            nextOverrides = currentOverrides,
            nextCustomCards = nextCustom
        )
    }

    fun wasNewReview(previous: CardProgress): Boolean =
        previous.state == CardState.NEW || previous.reps == 0

    fun restorePreviousProgress(
        cardId: String,
        prevStateName: String?,
        wasNewFlag: Boolean?
    ): CardProgress {
        val parsedState = prevStateName?.takeIf { it.isNotBlank() }?.let {
            runCatching { CardState.valueOf(it) }.getOrNull()
        }
        val wasNew = wasNewFlag ?: (parsedState == CardState.NEW)
        val resolvedState = parsedState ?: if (wasNew) CardState.NEW else CardState.REVIEW
        val resolvedReps = if (wasNew) 0 else 1
        return CardProgress(cardId = cardId, state = resolvedState, reps = resolvedReps)
    }

    fun removeReviewEvent(
        events: List<LearnReviewEvent>,
        cardId: String,
        timestampMs: Long
    ): List<LearnReviewEvent> {
        val idx = events.indexOfLast { it.cardId == cardId && it.timestampMs == timestampMs }
        if (idx < 0) return events
        return events.toMutableList().apply { removeAt(idx) }
    }

    data class DeckCounts(
        val newCount: Int,
        val learningCount: Int,
        val dueCount: Int,
        val knownCount: Int
    )

    fun computeDeckCounts(
        deckCards: List<LearnCard>,
        progress: Map<String, CardProgress>,
        todayEpochDay: Long,
        nowMs: Long
    ): DeckCounts {
        var newC = 0
        var learnC = 0
        var dueC = 0
        var knownC = 0
        deckCards.forEach { c ->
            val p = progress[c.id]
            if (p == null) {
                newC++
            } else if (!p.suspended) {
                if (p.isKnown) knownC++
                if (p.buriedUntilDay < todayEpochDay) {
                    when (p.state) {
                        CardState.NEW -> newC++
                        CardState.LEARNING, CardState.RELEARNING -> learnC++
                        CardState.REVIEW -> if (p.dueAtMs <= nowMs) dueC++
                    }
                }
            }
        }
        return DeckCounts(newC, learnC, dueC, knownC)
    }
}
