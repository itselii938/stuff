package com.eli.learn.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Style
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.learn.domain.CardProgress
import com.eli.learn.domain.CharacterBreakdown
import com.eli.learn.domain.FsrsScheduler
import com.eli.learn.domain.LearnCard
import com.eli.learn.domain.LearnParsers
import com.eli.learn.domain.LearnPrefs
import com.eli.learn.domain.ReviewQuality
import com.eli.learn.domain.StudyMode
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType

fun LazyListScope.studyTabItems(
    deckTitle: String,
    queue: List<LearnCard>,
    pool: List<LearnCard>,
    progressMap: Map<String, CardProgress>,
    prefs: LearnPrefs,
    singleCharHints: Map<String, String>,
    studyMode: StudyMode,
    canUndo: Boolean,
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
    item(key = "study_controls") {
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "$deckTitle · ${queue.size} left",
                    style = StuffType.secondary.merge(TextStyle(fontFeatureSettings = "tnum")),
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onUndo, enabled = canUndo) {
                        Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                    }
                    val current = queue.firstOrNull()
                    if (current != null) {
                        var menuOpen by remember { mutableStateOf(false) }
                        IconButton(onClick = { menuOpen = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Card actions")
                        }
                        DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                            DropdownMenuItem(
                                text = { Text("Bury until tomorrow") },
                                onClick = { menuOpen = false; onBury(current.id) }
                            )
                            DropdownMenuItem(
                                text = { Text("Suspend card") },
                                onClick = { menuOpen = false; onSuspend(current.id) }
                            )
                            DropdownMenuItem(
                                text = { Text("Mute from UI immersion") },
                                onClick = {
                                    menuOpen = false
                                    onMuteImmersion(current.back.substringBefore(';').substringBefore(','))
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
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                StudyMode.entries.forEach { mode ->
                    FilterChip(
                        selected = studyMode == mode,
                        onClick = { onModeChange(mode) },
                        label = { Text(mode.label, maxLines = 1, softWrap = false) }
                    )
                }
            }
        }
    }

    val current = queue.firstOrNull()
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

@Composable
private fun FlashcardStudyCard(
    card: LearnCard,
    progress: CardProgress,
    prefs: LearnPrefs,
    intervals: Map<ReviewQuality, String>,
    onPlayAudio: () -> Unit,
    onRate: (ReviewQuality) -> Unit
) {
    var revealed by remember(card.id, progress.reps) { mutableStateOf(false) }
    val showFrontPinyin = FsrsScheduler.shouldShowPinyinOnFront(card.lang, progress, prefs.pinyinMode)

    StuffCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (card.pos.isNotBlank()) {
                Text(
                    card.pos.uppercase(),
                    style = StuffType.label,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                card.front,
                fontSize = 40.sp,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center
            )
            if (card.lang != "ko" && card.reading.isNotBlank() && (showFrontPinyin || revealed)) {
                Text(
                    card.reading,
                    style = StuffType.body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = onPlayAudio, shape = StuffRadii.pillShape) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                Text(" Listen", modifier = Modifier.padding(start = 6.dp))
            }
            if (revealed) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    card.back,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
                if (card.example.isNotBlank()) {
                    Text(
                        card.example,
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                RatingRow(intervals = intervals, onRate = { q -> revealed = false; onRate(q) })
            } else {
                Button(
                    onClick = { revealed = true },
                    shape = StuffRadii.pillShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Show answer") }
            }
        }
    }
}

@Composable
private fun ClozeQuizStudyCard(
    card: LearnCard,
    progress: CardProgress,
    pool: List<LearnCard>,
    prefs: LearnPrefs,
    intervals: Map<ReviewQuality, String>,
    onRate: (ReviewQuality) -> Unit
) {
    var typedMode by remember { mutableStateOf(false) }
    var typed by remember(card.id, progress.reps) { mutableStateOf("") }
    var answered by remember(card.id, progress.reps) { mutableStateOf<Boolean?>(null) }
    val cloze = remember(card.id) { LearnParsers.buildClozeSentence(card) }
    val choices = remember(card.id, pool.size) { LearnParsers.buildQuizChoices(card, pool) }

    StuffCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(if (cloze != null) "Cloze context" else "Meaning quiz", style = StuffType.label)
            FilterChip(
                selected = typedMode,
                onClick = { typedMode = !typedMode },
                label = { Text(if (typedMode) "Typed" else "4-choice") }
            )
        }
        Text(
            cloze ?: card.front,
            fontSize = if (cloze != null) 20.sp else 36.sp,
            fontWeight = FontWeight.SemiBold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
        )
        if (cloze != null && card.lang != "ko" && card.reading.isNotBlank() && prefs.pinyinMode == com.eli.learn.domain.PinyinDisplayMode.ALL_WORDS) {
            Text(card.reading, style = StuffType.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (answered == null) {
            if (!typedMode) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    choices.forEach { choice ->
                        OutlinedButton(
                            onClick = { answered = choice.equals(card.back, ignoreCase = true) },
                            shape = StuffRadii.pillShape,
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(choice, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                    }
                }
            } else {
                OutlinedTextField(
                    value = typed,
                    onValueChange = { typed = it },
                    label = { Text("English meaning or word") },
                    singleLine = true,
                    shape = StuffRadii.smallShape,
                    modifier = Modifier.fillMaxWidth()
                )
                Button(
                    onClick = {
                        val clean = typed.trim()
                        answered = clean.equals(card.back.trim(), ignoreCase = true) ||
                            clean.equals(card.front.trim(), ignoreCase = true)
                    },
                    shape = StuffRadii.pillShape,
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Check") }
            }
        } else {
            Text(
                if (answered == true) "Correct: ${card.front} · ${card.back}" else "Answer: ${card.front} · ${card.back}",
                style = StuffType.body,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary
            )
            RatingRow(intervals = intervals, onRate = onRate)
        }
    }
}

@Composable
private fun ListenStudyCard(
    card: LearnCard,
    progress: CardProgress,
    prefs: LearnPrefs,
    intervals: Map<ReviewQuality, String>,
    onPlayAudio: (Float) -> Unit,
    onRate: (ReviewQuality) -> Unit
) {
    var revealed by remember(card.id, progress.reps) { mutableStateOf(false) }

    StuffCard {
        Text("LISTENING DRILL", style = StuffType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            "Listen first, recall the meaning, then reveal.",
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { onPlayAudio(prefs.ttsRate) },
                shape = StuffRadii.pillShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                Text(" Play", modifier = Modifier.padding(start = 6.dp), maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = { onPlayAudio(0.7f) },
                shape = StuffRadii.pillShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) { Text("0.7x Slow", maxLines = 1, softWrap = false) }
        }
        if (revealed) {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Text(card.front, fontSize = 32.sp, fontWeight = FontWeight.Bold)
            if (card.lang != "ko" && card.reading.isNotBlank()) {
                Text(card.reading, style = StuffType.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(card.back, style = StuffType.title, color = MaterialTheme.colorScheme.primary)
            RatingRow(intervals = intervals, onRate = { q -> revealed = false; onRate(q) })
        } else {
            OutlinedButton(
                onClick = { revealed = true },
                shape = StuffRadii.pillShape,
                modifier = Modifier.fillMaxWidth()
            ) { Text("Reveal script") }
        }
    }
}

@Composable
private fun BreakdownStudyCard(
    card: LearnCard,
    prefs: LearnPrefs,
    singleCharHints: Map<String, String>,
    intervals: Map<ReviewQuality, String>,
    onPlayAudio: () -> Unit,
    onRate: (ReviewQuality) -> Unit
) {
    val units = remember(card.id, singleCharHints) {
        if (card.lang == "ko") CharacterBreakdown.decomposeHangul(card.front)
        else CharacterBreakdown.decomposeMandarin(card.front, card.reading, singleCharHints)
    }

    StuffCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                if (card.lang == "ko") "HANGUL JAMO BREAKDOWN" else "CHARACTER BREAKDOWN",
                style = StuffType.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            IconButton(onClick = onPlayAudio) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Listen")
            }
        }
        Text(card.front, fontSize = 34.sp, fontWeight = FontWeight.Bold)
        Text(card.back, style = StuffType.body, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Medium)
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            units.forEach { u ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(u.glyph, style = StuffType.title, fontWeight = FontWeight.SemiBold)
                    Text(u.detail, style = StuffType.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
        if (card.example.isNotBlank()) {
            Text(card.example, style = StuffType.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RatingRow(intervals = intervals, onRate = onRate)
    }
}

@Composable
private fun RatingRow(
    intervals: Map<ReviewQuality, String>,
    onRate: (ReviewQuality) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ReviewQuality.entries.forEach { q ->
            OutlinedButton(
                onClick = { onRate(q) },
                shape = StuffRadii.pillShape,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 10.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minWidth = 1.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(q.label, fontSize = 12.sp, maxLines = 1, softWrap = false)
                    Text(
                        intervals[q].orEmpty(),
                        fontSize = 10.sp,
                        style = TextStyle(fontFeatureSettings = "tnum"),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}
