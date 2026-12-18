package com.eli.learn.domain

/**
 * Pure study queue builder for a deck.
 *
 * Separates learning cards that are actually due now from recently rated learning cards
 * (`soonLearning`), and counts distinct new cards introduced today in this deck so the
 * daily new limit and `"X left"` counter decrement accurately on every rating.
 */
object LearnQueueBuilder {
    private const val LEARNING_LOOKAHEAD_MS = 20L * 60_000L

    fun buildQueue(
        deckCards: List<LearnCard>,
        progressMap: Map<String, CardProgress>,
        reviewEvents: List<LearnReviewEvent>,
        prefs: LearnPrefs,
        nowMs: Long,
        lastReviewedCardId: String? = null
    ): List<LearnCard> {
        val today = FsrsScheduler.epochDay(nowMs)
        val deckCardIds = deckCards.mapTo(HashSet(deckCards.size)) { it.id }

        // Earliest event per card today determines if the card was introduced as NEW today.
        val earliestTodayByCard = HashMap<String, LearnReviewEvent>()
        reviewEvents.forEach { event ->
            if (event.cardId in deckCardIds && FsrsScheduler.epochDay(event.timestampMs) == today) {
                val prev = earliestTodayByCard[event.cardId]
                if (prev == null || event.timestampMs < prev.timestampMs) {
                    earliestTodayByCard[event.cardId] = event
                }
            }
        }
        val newIntroducedToday = earliestTodayByCard.values.count {
            it.previous.state == CardState.NEW || it.previous.reps == 0
        }
        val remainingNew = (prefs.dailyNewLimit - newIntroducedToday).coerceAtLeast(0)

        val dueNowLearning = mutableListOf<Pair<CardProgress, LearnCard>>()
        val soonLearning = mutableListOf<Pair<CardProgress, LearnCard>>()
        val dueReviews = mutableListOf<Pair<CardProgress, LearnCard>>()
        val newCards = mutableListOf<LearnCard>()

        deckCards.forEach { card ->
            val p = progressMap[card.id]
            if (p == null) {
                newCards.add(card)
            } else if (!p.suspended && p.buriedUntilDay < today) {
                when (p.state) {
                    CardState.NEW -> newCards.add(card)
                    CardState.LEARNING, CardState.RELEARNING -> {
                        if (p.dueAtMs <= nowMs) {
                            dueNowLearning.add(p to card)
                        } else if (p.dueAtMs <= nowMs + LEARNING_LOOKAHEAD_MS) {
                            soonLearning.add(p to card)
                        }
                    }
                    CardState.REVIEW -> {
                        if (p.dueAtMs <= nowMs) {
                            dueReviews.add(p to card)
                        }
                    }
                }
            }
        }

        val sortedDueLearning = dueNowLearning
            .sortedBy { it.first.dueAtMs }
            .map { it.second }
        val sortedReviews = dueReviews
            .sortedBy { it.first.dueAtMs }
            .take(prefs.dailyReviewLimit)
            .map { it.second }
        val limitedNew = newCards.take(remainingNew)

        val sortedSoonLearning = soonLearning
            .sortedWith(compareBy<Pair<CardProgress, LearnCard>> { it.first.dueAtMs }.thenBy { it.first.lastReviewedAtMs })
            .map { it.second }
            .toMutableList()
        if (sortedSoonLearning.size > 1 && sortedSoonLearning.first().id == lastReviewedCardId) {
            val justReviewed = sortedSoonLearning.removeAt(0)
            sortedSoonLearning.add(justReviewed)
        }

        return sortedDueLearning + sortedReviews + limitedNew + sortedSoonLearning
    }
}
