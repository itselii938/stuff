package com.eli.learn.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.eli.learn.domain.CardProgress
import com.eli.learn.domain.LearnCard
import com.yilai.stuff.core.StuffRadii

@Composable
fun CardEditorDialog(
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initialCard == null) "New card" else "Card details") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (initialCard == null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = lang == "zh", onClick = { lang = "zh" }, label = { Text("Mandarin") })
                        FilterChip(selected = lang == "ko", onClick = { lang = "ko" }, label = { Text("Korean") })
                    }
                }
                OutlinedTextField(
                    value = front,
                    onValueChange = { front = it },
                    label = { Text(if (lang == "ko") "Hangul" else "Hanzi") },
                    singleLine = true,
                    shape = StuffRadii.smallShape,
                    modifier = Modifier.fillMaxWidth()
                )
                if (lang != "ko") {
                    OutlinedTextField(
                        value = reading,
                        onValueChange = { reading = it },
                        label = { Text("Pinyin") },
                        singleLine = true,
                        shape = StuffRadii.smallShape,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                OutlinedTextField(
                    value = back,
                    onValueChange = { back = it },
                    label = { Text("English meaning") },
                    singleLine = true,
                    shape = StuffRadii.smallShape,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = example,
                    onValueChange = { example = it },
                    label = { Text("Example sentence") },
                    shape = StuffRadii.smallShape,
                    modifier = Modifier.fillMaxWidth()
                )
                if (initialCard != null) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(
                            onClick = { onToggleSuspend(initialCard.id); onDismiss() },
                            shape = StuffRadii.pillShape,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text(if (initialProgress?.suspended == true) "Unsuspend" else "Suspend")
                        }
                        OutlinedButton(
                            onClick = { onResetProgress(initialCard.id); onDismiss() },
                            shape = StuffRadii.pillShape,
                            modifier = Modifier.weight(1f)
                        ) { Text("Reset SRS") }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    val f = front.trim()
                    val b = back.trim()
                    if (f.isNotEmpty() && b.isNotEmpty()) {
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
                    }
                    onDismiss()
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
