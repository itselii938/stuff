package com.eli.learn.ui

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import com.eli.learn.domain.CardProgress
import com.eli.learn.domain.CardState
import com.eli.learn.domain.LearnCard
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType

private const val BROWSE_PAGE_SIZE = 150

private val tabular = TextStyle(fontFeatureSettings = "tnum")

enum class BrowseFilter(val label: String) {
    ALL("All"),
    NEW("New"),
    LEARNING("Learning"),
    KNOWN("Known"),
    LEECH("Leeches"),
    SUSPENDED("Suspended")
}

fun filterBrowseCards(
    cards: List<LearnCard>,
    progressMap: Map<String, CardProgress>,
    query: String,
    filter: BrowseFilter
): List<LearnCard> {
    val q = query.trim().lowercase()
    return cards.asSequence()
        .filter { card ->
            val p = progressMap[card.id]
            val matchesFilter = when (filter) {
                BrowseFilter.ALL -> true
                BrowseFilter.NEW -> p == null || p.state == CardState.NEW
                BrowseFilter.LEARNING -> p != null && (p.state == CardState.LEARNING || p.state == CardState.RELEARNING)
                BrowseFilter.KNOWN -> p != null && p.isKnown
                BrowseFilter.LEECH -> p != null && p.isLeech
                BrowseFilter.SUSPENDED -> p != null && p.suspended
            }
            if (!matchesFilter) return@filter false
            if (q.isEmpty()) return@filter true
            card.front.lowercase().contains(q) ||
                card.back.lowercase().contains(q) ||
                card.reading.lowercase().contains(q)
        }
        .toList()
}

fun LazyListScope.browseTabItems(
    matches: List<LearnCard>,
    progressMap: Map<String, CardProgress>,
    query: String,
    filter: BrowseFilter,
    onFilterChange: (BrowseFilter) -> Unit,
    onCardClick: (LearnCard) -> Unit
) {
    item(key = "browse_filters") {
        StuffFloatingPillRow {
            BrowseFilter.entries.forEach { f ->
                StuffGlassSegmentTab(
                    label = f.label,
                    selected = filter == f,
                    onClick = { onFilterChange(f) }
                )
            }
        }
    }

    val q = query.trim().lowercase()

    if (matches.isEmpty()) {
        item(key = "browse_empty") {
            StuffStateView(
                state = StuffScreenState.Empty(
                    glyph = Icons.Rounded.Search,
                    message = if (q.isNotEmpty()) "No cards match your search." else "No cards in this list."
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    items(matches.take(BROWSE_PAGE_SIZE), key = { it.id }) { card ->
        val p = progressMap[card.id]
        val badge = when {
            p == null || p.state == CardState.NEW -> "New"
            p.suspended -> "Suspended"
            p.isLeech -> "Leech"
            p.isKnown -> "Known ${p.stabilityDays.toInt()}d"
            else -> "Learning"
        }
        val sub = buildString {
            if (card.lang != "ko" && card.reading.isNotBlank()) {
                append(card.reading).append(" · ")
            }
            append(card.back)
        }
        StuffListRow(
            title = card.front,
            subtitle = sub,
            trailing = {
                Text(
                    text = badge,
                    style = StuffType.label.merge(tabular),
                    color = if (p != null && p.isKnown && !p.suspended) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            },
            onClick = { onCardClick(card) }
        )
    }
    if (matches.size > BROWSE_PAGE_SIZE) {
        item(key = "browse_limit") {
            Text(
                text = "First $BROWSE_PAGE_SIZE of ${matches.size} cards. Narrow the search to see the rest.",
                style = StuffType.secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}