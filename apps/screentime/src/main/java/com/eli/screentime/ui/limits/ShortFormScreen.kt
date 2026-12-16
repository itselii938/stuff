package com.eli.screentime.ui.limits

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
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
import com.eli.screentime.data.db.ShortFormAction
import com.eli.screentime.data.db.ShortFormRule
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.shortform.ShortFormPlatform
import com.eli.screentime.ui.ScreenTimeUiState
import com.eli.screentime.ui.components.DurationPickerDialog

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ShortFormScreen(
    state: ScreenTimeUiState,
    onBack: () -> Unit,
    onSaveRule: (ShortFormRule) -> Unit,
    onSetDailyBudget: (Int) -> Unit,
    requirePinIfProtected: (() -> Unit) -> Unit
) {
    var showBudgetPicker by remember { mutableStateOf(false) }

    val budgetMinutes = state.settings.shortFormDailyBudgetMinutes
    val usedMillis = state.todayShortFormSeconds * 1000L
    val budgetMillis = budgetMinutes.coerceAtLeast(1) * 60_000L
    val ratio = (usedMillis.toFloat() / budgetMillis.toFloat()).coerceIn(0f, 1f)

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            com.yilai.stuff.kit.StuffMiniAppHeader(
                title = "Short-Form Blocker",
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) { sourceModifier ->
        LazyColumn(
            modifier = sourceModifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + com.yilai.stuff.kit.stuffHeaderHeight(false) + 8.dp,
                bottom = bottomInset + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Shared Daily Budget Card
            item(key = "budget_card") {
                Card(
                    shape = com.yilai.stuff.core.StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "Shared Short-Form Budget",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                Text(
                                    text = "${TimeUtils.formatDuration(usedMillis, includeSecondsWhenShort = true)} used of ${TimeUtils.formatMinutes(budgetMinutes)} today",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            FilledTonalButton(
                                onClick = { showBudgetPicker = true },
                                colors = ButtonDefaults.filledTonalButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surface,
                                    contentColor = MaterialTheme.colorScheme.onSurface
                                )
                            ) {
                                Text(TimeUtils.formatMinutes(budgetMinutes))
                            }
                        }
                        Spacer(modifier = Modifier.height(10.dp))
                        LinearProgressIndicator(
                            progress = { ratio },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(com.yilai.stuff.core.StuffRadii.pillShape),
                            trackColor = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.18f)
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = "Works only inside enabled apps, and skips chats, DMs and long videos.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
                        )
                    }
                }
            }

            items(ShortFormPlatform.entries, key = { it.id }) { platform ->
                val rule = state.shortFormRules[platform.id] ?: ShortFormRule(platform.id)
                Card(
                    shape = com.yilai.stuff.core.StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = platform.displayName,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = platform.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = rule.enabled,
                                onCheckedChange = { checked ->
                                    if (!checked) {
                                        requirePinIfProtected { onSaveRule(rule.copy(enabled = false)) }
                                    } else {
                                        onSaveRule(rule.copy(enabled = true))
                                    }
                                }
                            )
                        }

                        if (rule.enabled) {
                            Spacer(modifier = Modifier.height(10.dp))
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                SegmentedButton(
                                    selected = rule.action == ShortFormAction.BLOCK_IMMEDIATELY,
                                    onClick = { onSaveRule(rule.copy(action = ShortFormAction.BLOCK_IMMEDIATELY)) },
                                    shape = SegmentedButtonDefaults.itemShape(0, 2),
                                    label = { Text("Block Immediately") }
                                )
                                SegmentedButton(
                                    selected = rule.action == ShortFormAction.DAILY_BUDGET,
                                    onClick = {
                                        requirePinIfProtected {
                                            onSaveRule(rule.copy(action = ShortFormAction.DAILY_BUDGET))
                                        }
                                    },
                                    shape = SegmentedButtonDefaults.itemShape(1, 2),
                                    label = { Text("Shared Budget") }
                                )
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showBudgetPicker) {
        DurationPickerDialog(
            title = "Shared Short-Form Budget",
            initialMinutes = budgetMinutes,
            presets = listOf(5, 10, 15, 20, 30, 45),
            onDismiss = { showBudgetPicker = false },
            onConfirm = { mins ->
                showBudgetPicker = false
                if (mins > budgetMinutes) {
                    requirePinIfProtected { onSetDailyBudget(mins) }
                } else {
                    onSetDailyBudget(mins)
                }
            }
        )
    }
}
