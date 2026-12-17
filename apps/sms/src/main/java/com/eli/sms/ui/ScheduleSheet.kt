package com.eli.sms.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType

/**
 * Send later, reached by holding the send button.
 *
 * The scheduling engine and its queue already existed; this is only the way in. Each preset is a
 * token the existing parser understands, so a scheduled message survives a restart exactly like
 * one created by the slash command.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScheduleSheet(
    body: String,
    onDismiss: () -> Unit,
    onSchedule: (String) -> Unit
) {
    var customTime by remember { mutableStateOf("") }
    val trimmedBody = body.trim()
    val customValid = Regex("^([01]?\\d|2[0-3]):[0-5]\\d$").matches(customTime.trim())

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        androidx.compose.foundation.layout.Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f))
                .clickable { onDismiss() },
            contentAlignment = androidx.compose.ui.Alignment.BottomCenter
        ) {
            androidx.activity.compose.BackHandler(onBack = onDismiss)
            com.yilai.stuff.core.StuffLiquidGlassSurface(
                modifier = Modifier.fillMaxWidth(),
                shape = StuffRadii.largeShape,
                variant = com.yilai.stuff.core.StuffGlassVariant.SHEET
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = StuffSpace.gutter)
                        .padding(top = 20.dp, bottom = StuffSpace.gutter + 8.dp),
                    verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                ) {
            Text(
                text = "Send later",
                style = StuffType.title,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = "Holding send queues the message instead of sending it now. It arrives exactly once, like a normal send.",
                style = StuffType.secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            val presets = listOf(
                "In 15 minutes" to "15m",
                "In 1 hour" to "1h",
                "In 3 hours" to "3h",
                "In 8 hours" to "8h"
            )
            presets.forEach { (label, token) ->
                StuffListRow(
                    title = label,
                    subtitle = trimmedBody.take(48).ifBlank { "Nothing typed yet" },
                    onClick = { onSchedule("$token $trimmedBody") }
                )
            }

            OutlinedTextField(
                value = customTime,
                onValueChange = { input ->
                    customTime = input.filter { it.isDigit() || it == ':' }.take(5)
                },
                label = { Text("Or pick a time, 24 hour") },
                placeholder = { Text("17:30") },
                singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "A time already passed today schedules for tomorrow.",
                style = StuffType.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            Button(
                onClick = { onSchedule("${customTime.trim()} $trimmedBody") },
                enabled = customValid && trimmedBody.isNotBlank(),
                shape = StuffRadii.pillShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Schedule", style = StuffType.secondary)
            }
                }
            }
        }
    }
}
