package com.eli.learn.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.learn.domain.LearnDeck
import com.eli.learn.domain.LearnPrefs
import com.eli.learn.domain.LearnStatsSnapshot
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffSectionLabel
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType

fun LazyListScope.decksTabItems(
    decks: List<LearnDeck>,
    prefs: LearnPrefs,
    stats: LearnStatsSnapshot,
    onSelectLang: (String) -> Unit,
    onStudyDeck: (LearnDeck) -> Unit,
    onUnlockDeck: (String) -> Unit,
    onImportClick: () -> Unit,
    onNewCardClick: () -> Unit
) {
    item(key = "lang_filter") {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(
                selected = prefs.activeLang == "zh",
                onClick = { onSelectLang("zh") },
                label = { Text("Mandarin HSK", maxLines = 1, softWrap = false) }
            )
            FilterChip(
                selected = prefs.activeLang == "ko",
                onClick = { onSelectLang("ko") },
                label = { Text("Korean TOPIK", maxLines = 1, softWrap = false) }
            )
            FilterChip(
                selected = prefs.activeLang == "custom",
                onClick = { onSelectLang("custom") },
                label = { Text("Custom", maxLines = 1, softWrap = false) }
            )
        }
    }

    val visibleDecks = when (prefs.activeLang) {
        "custom" -> decks.filter { !it.isBuiltIn }
        else -> decks.filter { it.isBuiltIn && it.lang == prefs.activeLang }
    }
    val activeDeck = decks.firstOrNull { it.id == prefs.activeDeckId } ?: visibleDecks.firstOrNull()

    item(key = "today_summary") {
        StuffCard {
            Text("TODAY'S QUEUE", style = StuffType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        activeDeck?.title ?: "Select a deck",
                        style = StuffType.title,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        if (activeDeck != null) {
                            "${activeDeck.newCount} new · ${activeDeck.learningCount} learning · ${activeDeck.dueCount} due"
                        } else {
                            "Import an .apkg, CSV, or JSON deck"
                        },
                        style = StuffType.secondary.merge(TextStyle(fontFeatureSettings = "tnum")),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (activeDeck != null) {
                    Button(
                        onClick = { onStudyDeck(activeDeck) },
                        shape = StuffRadii.pillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Text("Study", modifier = Modifier.padding(start = 4.dp))
                    }
                }
            }
            val goal = (prefs.dailyNewLimit + 20).coerceAtLeast(1)
            val frac = (stats.todayReviews.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
            LinearProgressIndicator(
                progress = { frac },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(6.dp),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
            )
            Text(
                "${stats.todayReviews} reviewed today · ${stats.streakDays}d streak",
                style = StuffType.label.merge(TextStyle(fontFeatureSettings = "tnum")),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }

    item(key = "decks_header") {
        StuffSectionLabel(
            if (prefs.activeLang == "custom") "Imported & custom decks" else "Levels (80% known unlocks next)"
        )
    }

    if (visibleDecks.isEmpty()) {
        item(key = "no_custom_decks") {
            StuffCard {
                Text("No custom decks yet", style = StuffType.body, fontWeight = FontWeight.Medium)
                Text(
                    "Import an Anki .apkg package (with audio), CSV, TSV, or JSON deck, or create cards manually.",
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    } else {
        items(visibleDecks, key = { it.id }) { deck ->
            DeckRow(
                deck = deck,
                isActive = deck.id == prefs.activeDeckId,
                onStudy = { onStudyDeck(deck) },
                onUnlock = { onUnlockDeck(deck.id) }
            )
        }
    }

    item(key = "deck_actions") {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
        ) {
            OutlinedButton(
                onClick = onImportClick,
                shape = StuffRadii.pillShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.FileUpload, contentDescription = null)
                Text("Import deck", modifier = Modifier.padding(start = 6.dp), maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = onNewCardClick,
                shape = StuffRadii.pillShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Text("New card", modifier = Modifier.padding(start = 6.dp), maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun DeckRow(
    deck: LearnDeck,
    isActive: Boolean,
    onStudy: () -> Unit,
    onUnlock: () -> Unit
) {
    val pct = (deck.masteryFraction * 100f).toInt()
    val subtitle = if (deck.isUnlocked) {
        "${deck.knownCount}/${deck.totalCount} known ($pct%) · ${deck.dueCount} due · ${deck.newCount} new"
    } else {
        "Locked until previous level reaches 80% (${deck.totalCount} words)"
    }
    StuffListRow(
        title = deck.title,
        subtitle = subtitle,
        selected = isActive,
        leading = {
            Icon(
                imageVector = if (deck.isUnlocked) Icons.Rounded.Book else Icons.Rounded.Lock,
                contentDescription = null,
                tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailing = {
            if (!deck.isUnlocked) {
                TextButton(onClick = onUnlock) {
                    Text("Unlock")
                }
            } else {
                Text(
                    "$pct%",
                    style = StuffType.secondary.merge(TextStyle(fontFeatureSettings = "tnum")),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        onClick = { if (deck.isUnlocked) onStudy() else onUnlock() }
    )
}
