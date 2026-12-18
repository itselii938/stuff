package com.eli.learn.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.eli.learn.domain.CardProgress
import com.eli.learn.domain.LearnCard
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.kit.stuffHairline

@Composable
fun CardEditorSheet(
    initialCard: LearnCard?,
    initialProgress: CardProgress?,
    defaultLang: String,
    defaultDeckId: String,
    onSaveCard: (LearnCard) -> Unit,
    onToggleSuspend: (String) -> Unit,
    onResetProgress: (String) -> Unit,
    onDismiss: () -> Unit
) {
    var lang by remember(initialCard) { mutableStateOf(initialCard?.lang ?: if (defaultLang == "ko") "ko" else "zh") }
    var front by remember(initialCard) { mutableStateOf(initialCard?.front.orEmpty()) }
    var reading by remember(initialCard) { mutableStateOf(initialCard?.reading.orEmpty()) }
    var back by remember(initialCard) { mutableStateOf(initialCard?.back.orEmpty()) }
    var example by remember(initialCard) { mutableStateOf(initialCard?.example.orEmpty()) }
    var confirmReset by remember { mutableStateOf(false) }
    val canSave = front.isNotBlank() && back.isNotBlank()
    val fieldShape = StuffRadii.smallShape

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onDismiss
                ),
            contentAlignment = Alignment.BottomCenter
        ) {
            BackHandler(enabled = !confirmReset, onBack = onDismiss)
            StuffLiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.90f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {}
                    ),
                shape = StuffRadii.largeShape,
                variant = StuffGlassVariant.SHEET
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .imePadding()
                        .navigationBarsPadding()
                        .padding(horizontal = StuffSpace.gutter)
                        .padding(top = StuffSpace.gutter, bottom = 28.dp),
                    verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
                ) {
                    Text(
                        text = if (initialCard == null) "New card" else "Card details",
                        style = StuffType.title,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    if (initialCard == null) {
                        StuffFloatingPillRow {
                            StuffGlassSegmentTab(label = "Chinese", selected = lang == "zh", onClick = { lang = "zh" })
                            StuffGlassSegmentTab(label = "Korean", selected = lang == "ko", onClick = { lang = "ko" })
                        }
                    }

                    OutlinedTextField(
                        value = front,
                        onValueChange = { front = it },
                        label = { Text(if (lang == "ko") "Korean" else "Chinese") },
                        singleLine = true,
                        shape = fieldShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = stuffHairline()
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (lang != "ko") {
                        OutlinedTextField(
                            value = reading,
                            onValueChange = { reading = it },
                            label = { Text("Pinyin") },
                            singleLine = true,
                            shape = fieldShape,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = stuffHairline()
                            ),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    OutlinedTextField(
                        value = back,
                        onValueChange = { back = it },
                        label = { Text("English meaning") },
                        singleLine = true,
                        shape = fieldShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = stuffHairline()
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = example,
                        onValueChange = { example = it },
                        label = { Text("Example sentence") },
                        shape = fieldShape,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary,
                            unfocusedBorderColor = stuffHairline()
                        ),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (initialCard != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                        ) {
                            OutlinedButton(
                                onClick = { onToggleSuspend(initialCard.id); onDismiss() },
                                shape = StuffRadii.pillShape,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(if (initialProgress?.suspended == true) "Unsuspend" else "Suspend")
                            }
                            OutlinedButton(
                                onClick = { confirmReset = true },
                                shape = StuffRadii.pillShape,
                                modifier = Modifier.weight(1f)
                            ) { Text("Reset progress") }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                    ) {
                        OutlinedButton(
                            onClick = onDismiss,
                            shape = StuffRadii.pillShape,
                            modifier = Modifier.weight(1f)
                        ) { Text("Cancel") }
                        Button(
                            onClick = {
                                val f = front.trim()
                                val b = back.trim()
                                val card = initialCard?.copy(
                                    front = f,
                                    reading = if (lang == "ko") "" else reading.trim(),
                                    back = b,
                                    example = example.trim()
                                ) ?: LearnCard(
                                    id = "custom_${System.currentTimeMillis()}",
                                    deckId = if (defaultDeckId.startsWith("imp_") || defaultDeckId.startsWith("custom_")) defaultDeckId else "custom_$lang",
                                    lang = lang,
                                    level = 1,
                                    front = f,
                                    reading = if (lang == "ko") "" else reading.trim(),
                                    back = b,
                                    example = example.trim()
                                )
                                onSaveCard(card)
                                onDismiss()
                            },
                            enabled = canSave,
                            shape = StuffRadii.pillShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            ),
                            modifier = Modifier.weight(1f)
                        ) { Text("Save") }
                    }
                }
            }

            if (confirmReset && initialCard != null) {
                BackHandler { confirmReset = false }
                Box(
                    modifier = Modifier
                        .matchParentSize()
                        .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = { confirmReset = false }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    ConfirmCard(
                        title = "Reset progress for ${initialCard.front}?",
                        body = "The card goes back to new and loses its review schedule.",
                        confirmLabel = "Reset",
                        onConfirm = {
                            confirmReset = false
                            onResetProgress(initialCard.id)
                            onDismiss()
                        },
                        onDismiss = { confirmReset = false }
                    )
                }
            }
        }
    }
}

@Composable
private fun ConfirmCard(
    title: String,
    body: String,
    confirmLabel: String,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val shape: RoundedCornerShape = StuffRadii.largeShape
    Column(
        modifier = Modifier
            .padding(horizontal = 28.dp)
            .fillMaxWidth()
            .clip(shape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .border(StuffSpace.hairline, stuffHairline(), shape)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {}
            )
            .padding(StuffSpace.gutter),
        verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
    ) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = body,
            style = StuffType.secondary,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            TextButton(onClick = onConfirm) {
                Text(confirmLabel, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}