package com.eli.learn.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.learn.domain.LearnPrefs
import com.eli.learn.domain.PinyinDisplayMode
import com.yilai.stuff.core.StuffImmersionEngine
import com.yilai.stuff.core.StuffImmersionStore
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearnSettingsDialog(
    prefs: LearnPrefs,
    onUpdatePrefs: ((LearnPrefs) -> LearnPrefs) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val immersion by StuffImmersionStore.stateFlow.collectAsState()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Study & Immersion") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 460.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("PINYIN DISPLAY (MANDARIN)", style = StuffType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PinyinDisplayMode.entries.forEach { mode ->
                        FilterChip(
                            selected = prefs.pinyinMode == mode,
                            onClick = { onUpdatePrefs { it.copy(pinyinMode = mode) } },
                            label = { Text(mode.label) }
                        )
                    }
                }

                Text("DAILY NEW CARDS: ${prefs.dailyNewLimit}", style = StuffType.label.merge(TextStyle(fontFeatureSettings = "tnum")))
                Slider(
                    value = prefs.dailyNewLimit.toFloat(),
                    onValueChange = { v -> onUpdatePrefs { it.copy(dailyNewLimit = v.toInt()) } },
                    valueRange = 5f..60f
                )

                Text("TARGET RETENTION: ${(prefs.targetRetention * 100).toInt()}%", style = StuffType.label.merge(TextStyle(fontFeatureSettings = "tnum")))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(0.85, 0.90, 0.95).forEach { r ->
                        FilterChip(
                            selected = kotlin.math.abs(prefs.targetRetention - r) < 0.01,
                            onClick = { onUpdatePrefs { it.copy(targetRetention = r) } },
                            label = { Text("${(r * 100).toInt()}%") }
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text("UI word immersion", style = StuffType.body, fontWeight = FontWeight.Medium)
                        Text(
                            "${immersion.activeWords.size} known words eligible",
                            style = StuffType.secondary.merge(TextStyle(fontFeatureSettings = "tnum")),
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = immersion.enabled,
                        onCheckedChange = { enabled ->
                            val lang = if (prefs.activeLang == "ko") "ko" else "zh"
                            StuffImmersionStore.setConfig(context, enabled = enabled, targetLang = lang)
                        }
                    )
                }

                if (immersion.enabled) {
                    Text(
                        "Intensity: ${(immersion.intensity * 100).toInt()}%",
                        style = StuffType.label.merge(TextStyle(fontFeatureSettings = "tnum"))
                    )
                    Slider(
                        value = immersion.intensity,
                        onValueChange = { v ->
                            val lang = if (prefs.activeLang == "ko") "ko" else "zh"
                            StuffImmersionStore.setConfig(context, intensity = v, targetLang = lang)
                        },
                        valueRange = 0f..1f
                    )
                    val preview = StuffImmersionEngine.apply("Search notes, files, messages and today settings", immersion)
                    Text("Preview: $preview", style = StuffType.secondary, color = MaterialTheme.colorScheme.primary)
                    if (immersion.mutedWords.isNotEmpty()) {
                        Text("Muted words (tap to unmute)", style = StuffType.label)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            immersion.mutedWords.forEach { w ->
                                OutlinedButton(
                                    onClick = { StuffImmersionStore.toggleMutedWord(context, w) },
                                    shape = StuffRadii.pillShape
                                ) { Text("$w x") }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}
