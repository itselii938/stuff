package com.eli.learn.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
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
import com.eli.learn.domain.CardProgress
import com.eli.learn.domain.CharacterBreakdown
import com.eli.learn.domain.FsrsScheduler
import com.eli.learn.domain.LearnCard
import com.eli.learn.domain.LearnParsers
import com.eli.learn.domain.LearnPrefs
import com.eli.learn.domain.PinyinDisplayMode
import com.eli.learn.domain.ReviewQuality
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.kit.stuffHairline

private val tabularStyle = TextStyle(fontFeatureSettings = "tnum")

@Composable
private fun CardLabel(text: String) {
    Text(
        text = text,
        style = StuffType.label,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun CardDivider() {
    HorizontalDivider(thickness = StuffSpace.hairline, color = stuffHairline())
}

@Composable
internal fun FlashcardStudyCard(
    card: LearnCard,
    progress: CardProgress,
    prefs: LearnPrefs,
    intervals: Map<ReviewQuality, String>,
    onPlayAudio: () -> Unit,
    onRate: (ReviewQuality) -> Unit
) {
    var revealed by remember(card.id, progress.reps) { mutableStateOf(false) }
    var rated by remember(card.id, progress.reps) { mutableStateOf(false) }
    val showFrontPinyin = FsrsScheduler.shouldShowPinyinOnFront(card.lang, progress, prefs.pinyinMode)

    StuffCard {
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (card.pos.isNotBlank()) {
                CardLabel(card.pos.replace(",", ", "))
            }
            Text(
                text = card.front,
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.Bold,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (card.lang != "ko" && card.reading.isNotBlank() && (showFrontPinyin || revealed)) {
                Text(
                    text = card.reading,
                    style = StuffType.body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = onPlayAudio, shape = StuffRadii.pillShape) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Listen")
            }
            if (revealed) {
                CardDivider()
                Text(
                    text = card.back,
                    style = StuffType.title,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.Center
                )
                if (card.example.isNotBlank()) {
                    Text(
                        text = card.example,
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
                RatingRow(
                    intervals = intervals,
                    enabled = !rated,
                    onRate = { q ->
                        if (!rated) {
                            rated = true
                            revealed = false
                            onRate(q)
                        }
                    }
                )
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
internal fun ClozeQuizStudyCard(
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
    var rated by remember(card.id, progress.reps) { mutableStateOf(false) }
    val cloze = remember(card.id) { LearnParsers.buildClozeSentence(card) }
    val choices = remember(card.id, pool.size) { LearnParsers.buildQuizChoices(card, pool) }

    StuffCard {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            CardLabel(if (cloze != null) "Cloze context" else "Meaning quiz")
            StuffFloatingPillRow {
                StuffGlassSegmentTab(label = "Choices", selected = !typedMode, onClick = { typedMode = false })
                StuffGlassSegmentTab(label = "Typed", selected = typedMode, onClick = { typedMode = true })
            }
        }
        Text(
            text = cloze ?: card.front,
            style = if (cloze != null) MaterialTheme.typography.titleLarge else MaterialTheme.typography.displaySmall,
            fontWeight = if (cloze != null) FontWeight.SemiBold else FontWeight.Bold,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp)
        )
        if (cloze != null && card.lang != "ko" && card.reading.isNotBlank() && prefs.pinyinMode == PinyinDisplayMode.ALL_WORDS) {
            Text(card.reading, style = StuffType.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (answered == null) {
            if (!typedMode) {
                Column(verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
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
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = stuffHairline()
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(StuffSpace.gapTight))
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
                text = if (answered == true) "Correct: ${card.front} · ${card.back}" else "Answer: ${card.front} · ${card.back}",
                style = StuffType.body,
                fontWeight = FontWeight.SemiBold,
                color = if (answered == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error
            )
            RatingRow(
                intervals = intervals,
                enabled = !rated,
                onRate = { q ->
                    if (!rated) {
                        rated = true
                        onRate(q)
                    }
                }
            )
        }
    }
}

@Composable
internal fun ListenStudyCard(
    card: LearnCard,
    progress: CardProgress,
    prefs: LearnPrefs,
    intervals: Map<ReviewQuality, String>,
    onPlayAudio: (Float) -> Unit,
    onRate: (ReviewQuality) -> Unit
) {
    var revealed by remember(card.id, progress.reps) { mutableStateOf(false) }
    var rated by remember(card.id, progress.reps) { mutableStateOf(false) }

    StuffCard {
        CardLabel("Listening drill")
        Text(
            text = "Play, recall the meaning, then reveal.",
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight), modifier = Modifier.fillMaxWidth()) {
            Button(
                onClick = { onPlayAudio(prefs.ttsRate) },
                shape = StuffRadii.pillShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Play", maxLines = 1, softWrap = false)
            }
            OutlinedButton(
                onClick = { onPlayAudio(0.7f) },
                shape = StuffRadii.pillShape,
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                modifier = Modifier.weight(1f)
            ) { Text("Play slow", maxLines = 1, softWrap = false) }
        }
        if (revealed) {
            CardDivider()
            Text(
                text = card.front,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (card.lang != "ko" && card.reading.isNotBlank()) {
                Text(card.reading, style = StuffType.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(card.back, style = StuffType.title, color = MaterialTheme.colorScheme.primary)
            RatingRow(
                intervals = intervals,
                enabled = !rated,
                onRate = { q ->
                    if (!rated) {
                        rated = true
                        revealed = false
                        onRate(q)
                    }
                }
            )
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
internal fun BreakdownStudyCard(
    card: LearnCard,
    prefs: LearnPrefs,
    singleCharHints: Map<String, String>,
    intervals: Map<ReviewQuality, String>,
    onPlayAudio: () -> Unit,
    onRate: (ReviewQuality) -> Unit
) {
    var rated by remember(card.id) { mutableStateOf(false) }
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
            CardLabel(if (card.lang == "ko") "Hangul breakdown" else "Character breakdown")
            IconButton(onClick = onPlayAudio) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, contentDescription = "Listen")
            }
        }
        Text(
            text = card.front,
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = card.back,
            style = StuffType.body,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.Medium
        )
        CardDivider()
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            units.forEach { u ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(StuffSpace.gap),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = u.glyph,
                        style = StuffType.title,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = u.detail,
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.End,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        if (card.example.isNotBlank()) {
            Text(card.example, style = StuffType.secondary, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        RatingRow(
            intervals = intervals,
            enabled = !rated,
            onRate = { q ->
                if (!rated) {
                    rated = true
                    onRate(q)
                }
            }
        )
    }
}

@Composable
private fun RatingRow(
    intervals: Map<ReviewQuality, String>,
    enabled: Boolean = true,
    onRate: (ReviewQuality) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        ReviewQuality.entries.forEach { q ->
            OutlinedButton(
                onClick = { onRate(q) },
                enabled = enabled,
                shape = StuffRadii.pillShape,
                contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                modifier = Modifier
                    .weight(1f)
                    .defaultMinSize(minWidth = 1.dp)
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = q.label,
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                    Text(
                        text = intervals[q].orEmpty(),
                        style = StuffType.label.merge(tabularStyle),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}