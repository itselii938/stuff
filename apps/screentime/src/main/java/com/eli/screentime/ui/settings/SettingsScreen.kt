package com.eli.screentime.ui.settings

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.screentime.data.db.EnforcementMode
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.usage.InstalledAppsProvider
import com.eli.screentime.ui.ScreenTimeUiState
import com.eli.screentime.ui.components.AppPickerBottomSheet
import com.eli.screentime.ui.components.DurationPickerDialog
import com.eli.screentime.ui.components.PinDialog

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: ScreenTimeUiState,
    appsProvider: InstalledAppsProvider,
    onSetDailyGoal: (Int) -> Unit,
    onSetDayStartHour: (Int) -> Unit,
    onSetEnforcementMode: (EnforcementMode) -> Unit,
    onSetPin: (String?) -> Unit,
    onSetWarningPrefs: (Boolean, Boolean, Boolean) -> Unit,
    onSetExcludedPackages: (Set<String>) -> Unit,
    onRequestBatteryExemption: () -> Unit,
    onOpenAccessibilitySettings: () -> Unit,
    onOpenUsageSettings: () -> Unit,
    onRequestNotifications: () -> Unit,
    onExportBackup: () -> Unit,
    onImportBackup: () -> Unit,
    requirePinIfProtected: (() -> Unit) -> Unit
) {
    var showGoalPicker by remember { mutableStateOf(false) }
    var showPinSetup by remember { mutableStateOf(false) }
    var showExcludedPicker by remember { mutableStateOf(false) }

    val settings = state.settings
    val perms = state.permissions
    val isSamsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    Box(modifier = Modifier.fillMaxSize()) {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + 68.dp,
                bottom = bottomInset + 104.dp
            ),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Goals & Day Boundary
            item(key = "goals") {
                SectionCard(title = "Goals & Day Reset") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Daily Screen Time Goal", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                TimeUtils.formatMinutes(settings.dailyGoalMinutes),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(onClick = { showGoalPicker = true }) {
                            Text("Change")
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("Day Reset Hour", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Choose when a new logical day begins (helpful if you stay up past midnight).",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        (0..5).forEach { hour ->
                            FilterChip(
                                selected = settings.dayStartHour == hour,
                                onClick = { onSetDayStartHour(hour) },
                                label = { Text("%02d:00".format(hour)) }
                            )
                        }
                    }
                }
            }

            // Enforcement & PIN Lock
            item(key = "enforcement") {
                SectionCard(title = "Enforcement & Security") {
                    Text("Default Blocking Mode", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        if (settings.enforcementMode == EnforcementMode.STRICT) {
                            "Strict: No snooze buttons when time is up."
                        } else {
                            "Gentle: Up to ${settings.maxGentleSnoozesPerDay}× +5m snoozes/day behind a 5s deliberate countdown."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                        SegmentedButton(
                            selected = settings.enforcementMode == EnforcementMode.STRICT,
                            onClick = { onSetEnforcementMode(EnforcementMode.STRICT) },
                            shape = SegmentedButtonDefaults.itemShape(0, 2),
                            label = { Text("Strict") }
                        )
                        SegmentedButton(
                            selected = settings.enforcementMode == EnforcementMode.GENTLE,
                            onClick = {
                                requirePinIfProtected { onSetEnforcementMode(EnforcementMode.GENTLE) }
                            },
                            shape = SegmentedButtonDefaults.itemShape(1, 2),
                            label = { Text("Gentle") }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                            Icon(Icons.Rounded.Lock, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Column {
                                Text("PIN Lock", style = MaterialTheme.typography.bodyLarge)
                                Text(
                                    if (settings.hasPin) "Required to loosen/remove limits or end Focus" else "Off, tap to protect your rules",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        if (settings.hasPin) {
                            OutlinedButton(onClick = { requirePinIfProtected { onSetPin(null) } }) {
                                Text("Remove")
                            }
                        } else {
                            FilledTonalButton(onClick = { showPinSetup = true }) {
                                Text("Set PIN")
                            }
                        }
                    }
                }
            }

            // Notifications
            item(key = "notifications") {
                SectionCard(title = "Notifications") {
                    ToggleRow(
                        title = "5-minute warning",
                        subtitle = "Heads-up notification 5 minutes before an app pauses",
                        checked = settings.warnFiveMinutes,
                        onCheckedChange = {
                            onSetWarningPrefs(it, settings.warnOneMinute, settings.dailyGoalAlert)
                        }
                    )
                    ToggleRow(
                        title = "1-minute warning",
                        subtitle = "Final heads-up 1 minute before cutoff",
                        checked = settings.warnOneMinute,
                        onCheckedChange = {
                            onSetWarningPrefs(settings.warnFiveMinutes, it, settings.dailyGoalAlert)
                        }
                    )
                    ToggleRow(
                        title = "Daily Screen Time goal alert",
                        subtitle = "Gentle nudge once per day when crossing your daily goal",
                        checked = settings.dailyGoalAlert,
                        onCheckedChange = {
                            onSetWarningPrefs(settings.warnFiveMinutes, settings.warnOneMinute, it)
                        }
                    )
                }
            }

            // Excluded Apps
            item(key = "excluded") {
                SectionCard(title = "Excluded Utility Apps") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Excluded from Daily Total", style = MaterialTheme.typography.bodyLarge)
                            Text(
                                "${settings.excludedPackages.size} app${if (settings.excludedPackages.size == 1) "" else "s"} excluded (e.g., Maps, Phone, Clock)",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        FilledTonalButton(onClick = { showExcludedPicker = true }) {
                            Text("Manage")
                        }
                    }
                }
            }

            // Service & Background Health
            item(key = "health") {
                SectionCard(title = "Service & Background Health") {
                    HealthRow("Usage Data Access", perms.hasUsageStats, onOpenUsageSettings)
                    HealthRow(
                        label = if (perms.isAccessibilityRunning) "Accessibility Service (Running)" else "Accessibility Service",
                        ok = perms.hasAccessibilityEnabled && perms.isAccessibilityRunning,
                        onFix = onOpenAccessibilitySettings
                    )
                    HealthRow("Notifications Permission", perms.hasNotifications, onRequestNotifications)
                    HealthRow("Battery Unrestricted", perms.isIgnoringBatteryOptimizations, onRequestBatteryExemption)

                    if (isSamsung) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "One UI tip: Settings → Battery → Background usage limits → Never auto sleeping apps, add Screen Time. Otherwise it may stop overnight.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            // Local Backup & About
            item(key = "backup") {
                SectionCard(title = "Local Backup & Privacy") {
                    Text(
                        "Export or restore your limits, groups, schedules, short-form rules, and settings as a local JSON file. 100% offline.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        FilledTonalButton(
                            onClick = onExportBackup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Upload, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Export JSON")
                        }
                        OutlinedButton(
                            onClick = onImportBackup,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Import JSON")
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = "Screen Time v3.0.0 • Offline • Direct-Boot Safe",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showGoalPicker) {
        DurationPickerDialog(
            title = "Daily Screen Time Goal",
            initialMinutes = settings.dailyGoalMinutes,
            presets = listOf(60, 120, 180, 240, 300, 360),
            onDismiss = { showGoalPicker = false },
            onConfirm = { mins ->
                showGoalPicker = false
                onSetDailyGoal(mins)
            }
        )
    }

    if (showPinSetup) {
        PinDialog(
            title = "Set 4-Digit PIN",
            subtitle = "This PIN will be required to loosen or remove active limits, disable Strict Mode, or stop an active Focus Session.",
            onDismiss = { showPinSetup = false },
            onSubmit = { pin ->
                showPinSetup = false
                onSetPin(pin)
            }
        )
    }

    if (showExcludedPicker) {
        AppPickerBottomSheet(
            title = "Exclude from Daily Total",
            installedApps = state.installedApps,
            appsProvider = appsProvider,
            initiallySelected = settings.excludedPackages,
            onDismiss = { showExcludedPicker = false },
            onConfirm = { picked ->
                showExcludedPicker = false
                onSetExcludedPackages(picked)
            }
        )
    }
}

@Composable
private fun SectionCard(
    title: String,
    content: @Composable () -> Unit
) {
    Card(
        shape = com.yilai.stuff.core.StuffRadii.largeShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(modifier = Modifier.height(10.dp))
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Spacer(modifier = Modifier.width(8.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun HealthRow(
    label: String,
    ok: Boolean,
    onFix: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = if (ok) Icons.Rounded.CheckCircle else Icons.Rounded.Warning,
            contentDescription = null,
            tint = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f)
        )
        if (!ok) {
            FilledTonalButton(onClick = onFix) {
                Text("Fix")
            }
        }
    }
}
