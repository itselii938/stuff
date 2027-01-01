package com.eli.learn.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.eli.learn.domain.CardProgress
import com.eli.learn.domain.FsrsScheduler
import com.eli.learn.domain.LearnCard
import com.eli.learn.domain.LearnPrefs
import com.eli.learn.domain.ReviewQuality
import com.eli.learn.domain.StudyMode
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView

fun LazyListScope.studyTabItems(
    deckTitle: String,
    queue: List<LearnCard>,
    pool: List<LearnCard>,
    progressMap: Map<String, CardProgress>,
    prefs: LearnPrefs,
    singleCharHints: Map<String, String>,
    studyMode: StudyMode,
    canUndo: Boolean,
    mutedWords: Set<String> = emptySet(),
    onModeChange: (StudyMode) -> Unit,
    onPlayAudio: (LearnCard, Float) -> Unit,
    onRate: (String, ReviewQuality) -> Unit,
    onUndo: () -> Unit,
    onBury: (String) -> Unit,
    onSuspend: (String) -> Unit,
    onMuteImmersion: (String) -> Unit,
    onEditCard: (LearnCard) -> Unit,
    onOpenDecks: () -> Unit
) {
    val current = queue.firstOrNull()

    item(key = "study_controls") {
        Column(verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onUndo, enabled = canUndo) {
                    Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo last review")
                }
                if (current != null) {
                    var menuOpen by remember { mutableStateOf(false) }
                    IconButton(onClick = { menuOpen = true }) {
                        Icon(Icons.Rounded.MoreVert, contentDescription = "Card actions")
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text("Bury until tomorrow") },
                            leadingIcon = { Icon(Icons.Rounded.Bedtime, contentDescription = null) },
                            onClick = { menuOpen = false; onBury(current.id) }
                        )
                        DropdownMenuItem(
                            text = { Text("Suspend card") },
                            leadingIcon = { Icon(Icons.Rounded.Pause, contentDescription = null) },
                            onClick = { menuOpen = false; onSuspend(current.id) }
                        )
                        val immersionWord = current.back.substringBefore(';').substringBefore(',')
                        val isMuted = immersionWord.trim().lowercase() in mutedWords
                        DropdownMenuItem(
                            text = { Text(if (isMuted) "Unmute in UI word immersion" else "Mute in UI word immersion") },
                            leadingIcon = { Icon(Icons.AutoMirrored.Rounded.VolumeOff, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onMuteImmersion(immersionWord)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Edit card") },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = { menuOpen = false; onEditCard(current) }
                        )
                    }
                }
            }
            StuffFloatingPillRow {
                StudyMode.entries.forEach { mode ->
                    StuffGlassSegmentTab(
                        label = mode.label,
                        selected = studyMode == mode,
                        onClick = { onModeChange(mode) }
                    )
                }
            }
        }
    }

    if (current == null) {
        item(key = "study_empty") {
            StuffStateView(
                state = StuffScreenState.Empty(
                    glyph = Icons.Rounded.Style,
                    message = "You finished today's queue for $deckTitle.",
                    actionLabel = "Choose deck",
                    onAction = onOpenDecks
                ),
                modifier = Modifier.fillMaxWidth()
            )
        }
        return
    }

    val progress = progressMap[current.id] ?: CardProgress(current.id)
    val intervals = FsrsScheduler.previewIntervals(progress, System.currentTimeMillis(), prefs.targetRetention)

    item(key = "study_card_${current.id}_${studyMode.name}") {
        when (studyMode) {
            StudyMode.FLASHCARDS -> FlashcardStudyCard(
                card = current,
                progress = progress,
                prefs = prefs,
                intervals = intervals,
                onPlayAudio = { onPlayAudio(current, prefs.ttsRate) },
                onRate = { q -> onRate(current.id, q) }
            )
            StudyMode.CLOZE_QUIZ -> ClozeQuizStudyCard(
                card = current,
                progress = progress,
                pool = pool,
                prefs = prefs,
                intervals = intervals,
                onRate = { q -> onRate(current.id, q) }
            )
            StudyMode.LISTEN -> ListenStudyCard(
                card = current,
                progress = progress,
                prefs = prefs,
                intervals = intervals,
                onPlayAudio = { rate -> onPlayAudio(current, rate) },
                onRate = { q -> onRate(current.id, q) }
            )
            StudyMode.BREAKDOWN -> BreakdownStudyCard(
                card = current,
                prefs = prefs,
                singleCharHints = singleCharHints,
                intervals = intervals,
                onPlayAudio = { onPlayAudio(current, prefs.ttsRate) },
                onRate = { q -> onRate(current.id, q) }
            )
        }
    }
}