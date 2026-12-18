package com.eli.learn.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CollectionsBookmark
import androidx.compose.material.icons.rounded.FileUpload
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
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
import androidx.compose.ui.unit.dp
import com.eli.learn.domain.LearnDeck
import com.eli.learn.domain.LearnPrefs
import com.eli.learn.domain.LearnStatsSnapshot
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffSectionLabel
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.kit.StuffScreenState

private val tabular = TextStyle(fontFeatureSettings = "tnum")

fun LazyListScope.decksTabItems(
    decks: List<LearnDeck>,
    activeDeck: LearnDeck?,
    prefs: LearnPrefs,
    stats: LearnStatsSnapshot,
    onSelectLang: (String) -> Unit,
    onStudyDeck: (LearnDeck) -> Unit,
    onUnlockDeck: (String) -> Unit,
    onImportClick: () -> Unit,
    onNewCardClick: () -> Unit
) {
    item(key = "lang_filter") {
        StuffFloatingPillRow {
            StuffGlassSegmentTab(
                label = "Mandarin HSK",
                selected = prefs.activeLang == "zh",
                onClick = { onSelectLang("zh") }
            )
            StuffGlassSegmentTab(
                label = "Korean TOPIK",
                selected = prefs.activeLang == "ko",
                onClick = { onSelectLang("ko") }
            )
            StuffGlassSegmentTab(
                label = "Custom",
                selected = prefs.activeLang == "custom",
                onClick = { onSelectLang("custom") }
            )
        }
    }

    val visibleDecks = if (prefs.activeLang == "custom") {
        decks.filter { !it.isBuiltIn }
    } else {
        decks.filter { it.isBuiltIn && it.lang == prefs.activeLang }
    }

    if (activeDeck != null) {
        item(key = "today_header") {
            StuffSectionLabel("Today's queue")
        }
        item(key = "today_summary") {
            val goal = (prefs.dailyNewLimit + 20).coerceAtLeast(1)
            val frac = (stats.todayReviews.toFloat() / goal.toFloat()).coerceIn(0f, 1f)
            StuffCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            activeDeck.title,
                            style = StuffType.title,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "${activeDeck.newCount} new · ${activeDeck.learningCount} learning · ${activeDeck.dueCount} due",
                            style = StuffType.secondary.merge(tabular),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        onClick = { onStudyDeck(activeDeck) },
                        shape = StuffRadii.pillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Icon(Icons.Rounded.PlayArrow, contentDescription = null)
                        Spacer(Modifier.width(4.dp))
                        Text("Study")
                    }
                }
                LinearProgressIndicator(
                    progress = { frac },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceContainerHigh
                )
                Text(
                    "${stats.todayReviews} / $goal reviewed today · ${stats.streakDays} day streak",
                    style = StuffType.label.merge(tabular),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    item(key = "decks_header") {
        StuffSectionLabel(if (prefs.activeLang == "custom") "Imported and custom decks" else "Levels")
    }

    if (visibleDecks.isEmpty()) {
        item(key = "no_decks") {
            StuffStateView(
                state = StuffScreenState.Empty(
                    glyph = Icons.Rounded.CollectionsBookmark,
                    message = if (prefs.activeLang == "custom") "No custom decks yet." else "No decks in this language."
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
    } else {
        itemsIndexed(visibleDecks, key = { _, deck -> deck.id }) { index, deck ->
            DeckRow(
                deck = deck,
                previousTitle = visibleDecks.getOrNull(index - 1)?.title,
                isActive = deck.id == activeDeck?.id,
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
                Spacer(Modifier.width(6.dp))
                Text("Import deck", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = onNewCardClick,
                shape = StuffRadii.pillShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("New card", maxLines = 1, softWrap = false)
            }
        }
    }
}

@Composable
private fun DeckRow(
    deck: LearnDeck,
    previousTitle: String?,
    isActive: Boolean,
    onStudy: () -> Unit,
    onUnlock: () -> Unit
) {
    val pct = (deck.masteryFraction * 100f).toInt()
    val subtitle = if (deck.isUnlocked) {
        "${deck.knownCount}/${deck.totalCount} known ($pct%) · ${deck.dueCount} due · ${deck.newCount} new"
    } else if (previousTitle != null) {
        "Locked until $previousTitle reaches 80%"
    } else {
        "Locked until the previous level reaches 80%"
    }
    StuffListRow(
        title = deck.title,
        subtitle = subtitle,
        selected = isActive,
        leading = {
            Icon(
                imageVector = if (deck.isUnlocked) Icons.Rounded.Book else Icons.Rounded.Lock,
                contentDescription = null,
                tint = if (deck.isUnlocked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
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
                    style = StuffType.secondary.merge(tabular),
                    color = MaterialTheme.colorScheme.primary
                )
            }
        },
        onClick = { if (deck.isUnlocked) onStudy() else onUnlock() }
    )
}