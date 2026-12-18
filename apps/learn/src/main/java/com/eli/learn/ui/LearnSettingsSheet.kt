package com.eli.learn.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.eli.learn.domain.LearnPrefs
import com.eli.learn.domain.PinyinDisplayMode
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffImmersionEngine
import com.yilai.stuff.core.StuffImmersionStore
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.kit.stuffHairline
import kotlin.math.abs
import kotlin.math.roundToInt

private val tabular = TextStyle(fontFeatureSettings = "tnum")

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LearnSettingsSheet(
    prefs: LearnPrefs,
    onUpdatePrefs: ((LearnPrefs) -> LearnPrefs) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val immersion by StuffImmersionStore.stateFlow.collectAsState()
    val activeLang = if (prefs.activeLang == "ko") "ko" else "zh"
    var dailyDraft by remember(prefs.dailyNewLimit) { mutableFloatStateOf(prefs.dailyNewLimit.toFloat()) }
    var intensityDraft by remember(immersion.intensity) { mutableFloatStateOf(immersion.intensity) }
    val preview = remember(intensityDraft, immersion) {
        StuffImmersionEngine.apply(
            "Search notes, files, messages and today settings",
            immersion.copy(intensity = intensityDraft)
        )
    }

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
            BackHandler(onBack = onDismiss)
            StuffLiquidGlassSurface(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.86f)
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
                        text = "Study settings",
                        style = StuffType.title,
                        color = MaterialTheme.colorScheme.onSurface
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                        Text(
                            text = "Pinyin display (Mandarin)",
                            style = StuffType.label,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        StuffFloatingPillRow {
                            PinyinDisplayMode.entries.forEach { mode ->
                                StuffGlassSegmentTab(
                                    label = mode.label,
                                    selected = prefs.pinyinMode == mode,
                                    onClick = { onUpdatePrefs { it.copy(pinyinMode = mode) } }
                                )
                            }
                        }
                    }

                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Daily new cards",
                                style = StuffType.label,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${dailyDraft.roundToInt()}",
                                style = StuffType.label.merge(tabular),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Slider(
                            value = dailyDraft,
                            onValueChange = { dailyDraft = it },
                            onValueChangeFinished = {
                                onUpdatePrefs { it.copy(dailyNewLimit = dailyDraft.roundToInt()) }
                            },
                            valueRange = 5f..60f
                        )
                    }

                    Column(verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Target retention",
                                style = StuffType.label,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = "${(prefs.targetRetention * 100).roundToInt()}%",
                                style = StuffType.label.merge(tabular),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        StuffFloatingPillRow {
                            listOf(0.85, 0.90, 0.95).forEach { r ->
                                StuffGlassSegmentTab(
                                    label = "${(r * 100).roundToInt()}%",
                                    selected = abs(prefs.targetRetention - r) < 0.01,
                                    onClick = { onUpdatePrefs { it.copy(targetRetention = r) } }
                                )
                            }
                        }
                    }

                    HorizontalDivider(thickness = StuffSpace.hairline, color = stuffHairline())

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                text = "UI word immersion",
                                style = StuffType.body,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = "${immersion.activeWords.size} words eligible",
                                style = StuffType.secondary.merge(tabular),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = immersion.enabled,
                            onCheckedChange = { enabled ->
                                StuffImmersionStore.setConfig(context, enabled = enabled, targetLang = activeLang)
                            }
                        )
                    }

                    if (immersion.enabled) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(
                                    text = "Intensity",
                                    style = StuffType.label,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Text(
                                    text = "${(intensityDraft * 100).roundToInt()}%",
                                    style = StuffType.label.merge(tabular),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Slider(
                                value = intensityDraft,
                                onValueChange = { intensityDraft = it },
                                onValueChangeFinished = {
                                    StuffImmersionStore.setConfig(
                                        context,
                                        intensity = intensityDraft,
                                        targetLang = activeLang
                                    )
                                },
                                valueRange = 0f..1f
                            )
                        }
                        Text(
                            text = "Preview: $preview",
                            style = StuffType.secondary,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (immersion.mutedWords.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)) {
                                Text(
                                    text = "Muted words",
                                    style = StuffType.label,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    immersion.mutedWords.forEach { word ->
                                        OutlinedButton(
                                            onClick = { StuffImmersionStore.toggleMutedWord(context, word) },
                                            shape = StuffRadii.pillShape,
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                                        ) {
                                            Text(word, maxLines = 1)
                                            Spacer(Modifier.width(4.dp))
                                            Icon(
                                                imageVector = Icons.Rounded.Close,
                                                contentDescription = "Unmute $word",
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = onDismiss,
                        shape = StuffRadii.pillShape,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Done")
                    }
                }
            }
        }
    }
}