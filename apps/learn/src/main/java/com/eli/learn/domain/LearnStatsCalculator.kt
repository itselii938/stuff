package com.eli.learn.domain

data class LearnStatsSnapshot(
    val todayReviews: Int,
    val streakDays: Int,
    val retentionPercent: Int,
    val newCount: Int,
    val learningCount: Int,
    val youngCount: Int,
    val matureCount: Int,
    val leechCount: Int,
    val heatmapCounts: List<Int> // 84 days (12 weeks), oldest -> today
)

object LearnStatsCalculator {
    private const val DAY_MS = 86_400_000L

    fun compute(
        cards: List<LearnCard>,
        progressMap: Map<String, CardProgress>,
        events: List<LearnReviewEvent>,
        nowMs: Long
    ): LearnStatsSnapshot {
        val today = nowMs / DAY_MS
        val byDay = HashMap<Long, Int>()
        var todayPassed = 0
        var totalRated = 0
        var passedTotal = 0

        events.forEach { ev ->
            val d = ev.timestampMs / DAY_MS
            byDay[d] = (byDay[d] ?: 0) + 1
            totalRated++
            if (ev.quality != ReviewQuality.AGAIN) passedTotal++
            if (d == today && ev.quality != ReviewQuality.AGAIN) todayPassed++
        }
        val todayReviews = byDay[today] ?: 0
        val retention = if (totalRated == 0) 0 else ((passedTotal * 100.0) / totalRated).toInt()

        var streak = 0
        var cursor = if (todayReviews > 0) today else today - 1
        while ((byDay[cursor] ?: 0) > 0) {
            streak++
            cursor--
        }

        var newCount = 0
        var learningCount = 0
        var youngCount = 0
        var matureCount = 0
        var leechCount = 0

        cards.forEach { c ->
            val p = progressMap[c.id]
            if (p == null || p.state == CardState.NEW) {
                newCount++
            } else {
                if (p.isLeech) leechCount++
                when (p.state) {
                    CardState.NEW -> newCount++
                    CardState.LEARNING, CardState.RELEARNING -> learningCount++
                    CardState.REVIEW -> if (p.isMature) matureCount++ else youngCount++
                }
            }
        }

        val heatmap = (83 downTo 0).map { offset ->
            byDay[today - offset] ?: 0
        }

        return LearnStatsSnapshot(
            todayReviews = todayReviews,
            streakDays = streak,
            retentionPercent = retention,
            newCount = newCount,
            learningCount = learningCount,
            youngCount = youngCount,
            matureCount = matureCount,
            leechCount = leechCount,
            heatmapCounts = heatmap
        )
    }
}
