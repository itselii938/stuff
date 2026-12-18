package com.eli.learn.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.eli.learn.domain.CardProgress
import com.eli.learn.domain.CardState
import com.eli.learn.domain.LearnCard
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType

enum class BrowseFilter(val label: String) {
    ALL("All"),
    NEW("New"),
    LEARNING("Learning"),
    KNOWN("Known"),
    LEECH("Leeches"),
    SUSPENDED("Suspended")
}

fun LazyListScope.browseTabItems(
    cards: List<LearnCard>,
    progressMap: Map<String, CardProgress>,
    query: String,
    filter: BrowseFilter,
    onQueryChange: (String) -> Unit,
    onFilterChange: (BrowseFilter) -> Unit,
    onCardClick: (LearnCard) -> Unit
) {
    item(key = "browse_search") {
        OutlinedTextField(
            value = query,
            onValueChange = onQueryChange,
            placeholder = { Text("Search word, reading, meaning") },
            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
            singleLine = true,
            shape = StuffRadii.smallShape,
            modifier = Modifier.fillMaxWidth()
        )
    }

    item(key = "browse_filters") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BrowseFilter.entries.take(4).forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { onFilterChange(f) },
                    label = { Text(f.label, maxLines = 1) }
                )
            }
        }
    }
    item(key = "browse_filters_2") {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            BrowseFilter.entries.drop(4).forEach { f ->
                FilterChip(
                    selected = filter == f,
                    onClick = { onFilterChange(f) },
                    label = { Text(f.label, maxLines = 1) }
                )
            }
        }
    }

    val q = query.trim().lowercase()
    val filtered = cards.asSequence()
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
        .take(150)
        .toList()

    if (filtered.isEmpty()) {
        item(key = "browse_empty") {
            StuffStateView(
                state = StuffScreenState.Empty(
                    glyph = Icons.Rounded.Search,
                    message = "No matching cards."
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    } else {
        items(filtered, key = { it.id }) { card ->
            val p = progressMap[card.id]
            val badge = when {
                p == null || p.state == CardState.NEW -> "New"
                p.suspended -> "Suspended"
                p.isLeech -> "Leech"
                p.isKnown -> "${p.stabilityDays.toInt()}d"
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
                        badge,
                        style = StuffType.label.merge(TextStyle(fontFeatureSettings = "tnum")),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                onClick = { onCardClick(card) }
            )
        }
    }
}
