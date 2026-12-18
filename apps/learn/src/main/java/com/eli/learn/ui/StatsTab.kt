package com.eli.learn.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.learn.domain.LearnDeck
import com.eli.learn.domain.LearnStatsSnapshot
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffSectionLabel
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType

private val tabular = TextStyle(fontFeatureSettings = "tnum")

fun LazyListScope.statsTabItems(
    stats: LearnStatsSnapshot,
    decks: List<LearnDeck>
) {
    item(key = "stats_overview_hdr") {
        StuffSectionLabel("Overview")
    }
    item(key = "stats_overview") {
        StuffCard {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                StatCell("Streak", "${stats.streakDays}d", Modifier.weight(1f))
                StatCell("Today", "${stats.todayReviews}", Modifier.weight(1f))
                StatCell("Retention", "${stats.retentionPercent}%", Modifier.weight(1f))
                StatCell("Mature", "${stats.matureCount}", Modifier.weight(1f))
            }
            Text(
                text = "New ${stats.newCount} · Learning ${stats.learningCount} · Young ${stats.youngCount} · Leeches ${stats.leechCount}",
                style = StuffType.secondary.merge(tabular),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    item(key = "stats_heatmap_hdr") {
        StuffSectionLabel("Last 12 weeks")
    }
    item(key = "stats_heatmap") {
        val accent = MaterialTheme.colorScheme.primary
        val emptyColor = MaterialTheme.colorScheme.surfaceContainerHigh
        StuffCard {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(92.dp)
                    .semantics { contentDescription = "Review activity for the last 12 weeks" }
            ) {
                val cols = 12
                val rows = 7
                val gap = 4.dp.toPx()
                val cellW = (size.width - gap * (cols - 1)) / cols
                val cellH = (size.height - gap * (rows - 1)) / rows
                val cell = minOf(cellW, cellH)
                val radius = CornerRadius(3.dp.toPx(), 3.dp.toPx())
                stats.heatmapCounts.forEachIndexed { idx, count ->
                    val col = idx / rows
                    val row = idx % rows
                    val color = when {
                        count <= 0 -> emptyColor
                        count < 10 -> accent.copy(alpha = 0.28f)
                        count < 25 -> accent.copy(alpha = 0.55f)
                        count < 50 -> accent.copy(alpha = 0.80f)
                        else -> accent
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(col * (cell + gap), row * (cell + gap)),
                        size = Size(cell, cell),
                        cornerRadius = radius
                    )
                }
            }
        }
    }

    item(key = "stats_levels_hdr") {
        StuffSectionLabel("Level mastery")
    }

    item(key = "stats_levels") {
        StuffCard {
            Column(verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                decks.filter { it.isBuiltIn }.forEach { deck ->
                    val pct = (deck.masteryFraction * 100).toInt()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(deck.title, style = StuffType.secondary, fontWeight = FontWeight.Medium)
                        Text(
                            text = "${deck.knownCount}/${deck.totalCount} ($pct%)",
                            style = StuffType.label.merge(tabular),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    LinearProgressIndicator(
                        progress = { deck.masteryFraction },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(5.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                    )
                }
            }
        }
    }
}

@Composable
private fun StatCell(label: String, value: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier) {
        Text(
            text = value,
            style = StuffType.title.merge(tabular),
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary
        )
        Text(
            text = label,
            style = StuffType.label,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}