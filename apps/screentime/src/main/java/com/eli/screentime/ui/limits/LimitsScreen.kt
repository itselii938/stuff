package com.eli.screentime.ui.limits

import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.PlayDisabled
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.screentime.data.db.AppGroup
import com.eli.screentime.data.db.AppLimit
import com.eli.screentime.data.db.BlockSchedule
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.data.usage.InstalledAppsProvider
import com.eli.screentime.ui.ScreenTimeUiState
import com.eli.screentime.ui.components.AppPickerBottomSheet
import com.eli.screentime.ui.components.AsyncAppIcon
import com.eli.screentime.ui.components.DurationPickerDialog
import java.time.DayOfWeek

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun LimitsScreen(
    state: ScreenTimeUiState,
    appsProvider: InstalledAppsProvider,
    onOpenShortForm: () -> Unit,
    onOpenAppDetail: (String) -> Unit,
    onStartQuickFocus: (Int) -> Unit,
    onStopFocus: () -> Unit,
    onSaveLimit: (AppLimit) -> Unit,
    onRemoveLimit: (String) -> Unit,
    onSaveGroup: (AppGroup) -> Unit,
    onDeleteGroup: (Long) -> Unit,
    onSaveSchedule: (BlockSchedule) -> Unit,
    onDeleteSchedule: (Long) -> Unit,
    requirePinIfProtected: (() -> Unit) -> Unit
) {
    var selectedSection by remember { mutableIntStateOf(0) } // 0 = Apps, 1 = Groups, 2 = Schedules
    var showAddAppLimitPicker by remember { mutableStateOf(false) }
    var pendingLimitPackage by remember { mutableStateOf<String?>(null) }
    var editingGroup by remember { mutableStateOf<AppGroup?>(null) }
    var editingSchedule by remember { mutableStateOf<BlockSchedule?>(null) }

    val activeFocus = state.settings.activeFocusSession?.takeIf { it.isActive() }
    val enabledShortFormCount = state.shortFormRules.values.count { it.enabled }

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
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Focus Mode Quick Card
            item(key = "focus_card") {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = com.yilai.stuff.core.StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(
                        containerColor = if (activeFocus != null) {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        } else {
                            MaterialTheme.colorScheme.surfaceContainerHigh
                        }
                    )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Rounded.Bolt, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = if (activeFocus != null) activeFocus.label else "One-Tap Focus Mode",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        if (activeFocus != null) {
                            Text(
                                text = "Blocking distracted apps • ${TimeUtils.formatDuration(activeFocus.remainingMillis(), includeSecondsWhenShort = true)} left",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Button(onClick = { requirePinIfProtected(onStopFocus) }) {
                                Text("End Focus Session")
                            }
                        } else {
                            Text(
                                text = "Immediately blocks all your limited apps & groups (or top 5 apps if none set).",
                                style = MaterialTheme.typography.bodySmall
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(25, 45, 60, 120).forEach { mins ->
                                    FilledTonalButton(
                                        onClick = { onStartQuickFocus(mins) },
                                        colors = ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.surface,
                                            contentColor = MaterialTheme.colorScheme.onSurface
                                        )
                                    ) {
                                        Text(TimeUtils.formatMinutes(mins))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Short-Form Content Blocker Entry Card
            item(key = "short_form_card") {
                Card(
                    shape = com.yilai.stuff.core.StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClick = onOpenShortForm)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.PlayDisabled,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(28.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Short-Form Video Blocker",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = if (enabledShortFormCount > 0) {
                                    "$enabledShortFormCount platform${if (enabledShortFormCount > 1) "s" else ""} active • Keeps Chats & DMs working"
                                } else {
                                    "YouTube Shorts, Reels, WeChat Channels, TikTok & more"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                    }
                }
            }

            // Section Selector
            item(key = "section_tabs") {
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    listOf("Apps (${state.limits.size})", "Groups (${state.groups.size})", "Schedules (${state.schedules.size})")
                        .forEachIndexed { idx, title ->
                            SegmentedButton(
                                selected = selectedSection == idx,
                                onClick = { selectedSection = idx },
                                shape = SegmentedButtonDefaults.itemShape(index = idx, count = 3),
                                label = { Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                            )
                        }
                }
            }

            when (selectedSection) {
                0 -> {
                    item(key = "add_app_limit_btn") {
                        OutlinedButton(
                            onClick = { showAddAppLimitPicker = true },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add Limit to Any Installed App")
                        }
                    }

                    if (state.limits.isEmpty()) {
                        item(key = "no_limits") {
                            EmptySectionCard("No limits.")
                        }
                    } else {
                        items(state.limits, key = { it.packageName }) { limit ->
                            val label = appsProvider.getAppLabel(limit.packageName)
                            Card(
                                shape = com.yilai.stuff.core.StuffRadii.largeShape,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenAppDetail(limit.packageName) }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncAppIcon(limit.packageName, appsProvider, size = 40.dp)
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(label, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.SemiBold)
                                        val weekendStr = limit.weekendLimitMinutes?.let { " • Wknd ${TimeUtils.formatMinutes(it)}" }.orEmpty()
                                        val pauseStr = if (limit.mindfulPauseEnabled) " • Mindful pause" else ""
                                        Text(
                                            text = "${TimeUtils.formatMinutes(limit.dailyLimitMinutes)}/day$weekendStr$pauseStr",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = limit.enabled,
                                        onCheckedChange = { checked ->
                                            if (!checked) {
                                                requirePinIfProtected { onSaveLimit(limit.copy(enabled = false)) }
                                            } else {
                                                onSaveLimit(limit.copy(enabled = true))
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                1 -> {
                    item(key = "add_group_btn") {
                        OutlinedButton(
                            onClick = {
                                editingGroup = AppGroup(name = "Social Media", dailyLimitMinutes = 45, enabled = true)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create Shared Quota Group")
                        }
                    }
                    if (state.groups.isEmpty()) {
                        item(key = "no_groups") {
                            EmptySectionCard("Group apps like Instagram + TikTok + Reddit into one shared daily time pool.")
                        }
                    } else {
                        items(state.groups, key = { it.id }) { group ->
                            Card(
                                shape = com.yilai.stuff.core.StuffRadii.largeShape,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editingGroup = group }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(group.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "${TimeUtils.formatMinutes(group.dailyLimitMinutes)}/day shared • ${group.packages.size} apps",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = group.enabled,
                                        onCheckedChange = { checked ->
                                            if (!checked) {
                                                requirePinIfProtected { onSaveGroup(group.copy(enabled = false)) }
                                            } else {
                                                onSaveGroup(group.copy(enabled = true))
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                2 -> {
                    item(key = "add_schedule_btn") {
                        OutlinedButton(
                            onClick = {
                                editingSchedule = BlockSchedule(
                                    name = "Bedtime",
                                    startMinuteOfDay = 23 * 60,
                                    endMinuteOfDay = 7 * 60,
                                    daysOfWeekMask = BlockSchedule.ALL_DAYS_MASK,
                                    enabled = true
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null)
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Create Block Schedule")
                        }
                    }
                    if (state.schedules.isEmpty()) {
                        item(key = "no_schedules") {
                            EmptySectionCard("Create recurring downtime windows like Bedtime (23:00 to 07:00) or Work/Study (09:00 to 17:00).")
                        }
                    } else {
                        items(state.schedules, key = { it.id }) { schedule ->
                            Card(
                                shape = com.yilai.stuff.core.StuffRadii.largeShape,
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { editingSchedule = schedule }
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(schedule.name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                                        Text(
                                            text = "${TimeUtils.formatMinuteOfDay(schedule.startMinuteOfDay)} to ${TimeUtils.formatMinuteOfDay(schedule.endMinuteOfDay)} • ${schedule.packages.size} apps, ${schedule.groupIds.size} groups",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = schedule.enabled,
                                        onCheckedChange = { checked ->
                                            if (!checked) {
                                                requirePinIfProtected { onSaveSchedule(schedule.copy(enabled = false)) }
                                            } else {
                                                onSaveSchedule(schedule.copy(enabled = true))
                                            }
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }

    if (showAddAppLimitPicker) {
        AppPickerBottomSheet(
            title = "Select App to Limit",
            installedApps = state.installedApps,
            appsProvider = appsProvider,
            singleSelect = true,
            onDismiss = { showAddAppLimitPicker = false },
            onConfirm = { picked ->
                showAddAppLimitPicker = false
                picked.firstOrNull()?.let { pendingLimitPackage = it }
            }
        )
    }

    pendingLimitPackage?.let { pkg ->
        val existing = state.limits.firstOrNull { it.packageName == pkg }
        DurationPickerDialog(
            title = "Daily Limit for ${appsProvider.getAppLabel(pkg)}",
            initialMinutes = existing?.dailyLimitMinutes ?: 30,
            allowRemove = existing != null,
            onDismiss = { pendingLimitPackage = null },
            onRemove = {
                pendingLimitPackage = null
                requirePinIfProtected { onRemoveLimit(pkg) }
            },
            onConfirm = { mins ->
                pendingLimitPackage = null
                val updated = existing?.copy(dailyLimitMinutes = mins, enabled = true)
                    ?: AppLimit(packageName = pkg, dailyLimitMinutes = mins, enabled = true)
                if (existing != null && mins > existing.dailyLimitMinutes) {
                    requirePinIfProtected { onSaveLimit(updated) }
                } else {
                    onSaveLimit(updated)
                }
            }
        )
    }

    editingGroup?.let { group ->
        GroupEditorDialog(
            initial = group,
            installedApps = state.installedApps,
            appsProvider = appsProvider,
            onDismiss = { editingGroup = null },
            onDelete = if (group.id > 0L) {
                {
                    editingGroup = null
                    requirePinIfProtected { onDeleteGroup(group.id) }
                }
            } else null,
            onSave = { saved ->
                editingGroup = null
                if (group.id > 0L && saved.dailyLimitMinutes > group.dailyLimitMinutes) {
                    requirePinIfProtected { onSaveGroup(saved) }
                } else {
                    onSaveGroup(saved)
                }
            }
        )
    }

    editingSchedule?.let { schedule ->
        ScheduleEditorDialog(
            initial = schedule,
            installedApps = state.installedApps,
            groups = state.groups,
            appsProvider = appsProvider,
            onDismiss = { editingSchedule = null },
            onDelete = if (schedule.id > 0L) {
                {
                    editingSchedule = null
                    requirePinIfProtected { onDeleteSchedule(schedule.id) }
                }
            } else null,
            onSave = { saved ->
                editingSchedule = null
                onSaveSchedule(saved)
            }
        )
    }
}

@Composable
private fun EmptySectionCard(text: String) {
    Card(
        shape = com.yilai.stuff.core.StuffRadii.largeShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(18.dp)
        )
    }
}

@Composable
private fun GroupEditorDialog(
    initial: AppGroup,
    installedApps: List<com.eli.screentime.data.db.InstalledApp>,
    appsProvider: InstalledAppsProvider,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (AppGroup) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var minutes by remember { mutableIntStateOf(initial.dailyLimitMinutes) }
    var selectedPackages by remember { mutableStateOf(initial.packages.toSet()) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showDurationPicker by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id > 0L) "Edit app group" else "New app group") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Group Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedButton(
                    onClick = { showDurationPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Shared Daily Limit: ${TimeUtils.formatMinutes(minutes)}")
                }
                OutlinedButton(
                    onClick = { showAppPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Select Apps (${selectedPackages.size} chosen)")
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim().ifBlank { "App Group" },
                            dailyLimitMinutes = minutes,
                            packages = selectedPackages.toList()
                        )
                    )
                },
                enabled = selectedPackages.isNotEmpty()
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (showDeleteDialog && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete app group?") },
            text = { Text(initial.name.ifBlank { "This group" }) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDelete()
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showDurationPicker) {
        DurationPickerDialog(
            title = "Shared Daily Limit",
            initialMinutes = minutes,
            onDismiss = { showDurationPicker = false },
            onConfirm = {
                minutes = it
                showDurationPicker = false
            }
        )
    }

    if (showAppPicker) {
        AppPickerBottomSheet(
            title = "Apps in ${name.ifBlank { "Group" }}",
            installedApps = installedApps,
            appsProvider = appsProvider,
            initiallySelected = selectedPackages,
            onDismiss = { showAppPicker = false },
            onConfirm = {
                selectedPackages = it
                showAppPicker = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ScheduleEditorDialog(
    initial: BlockSchedule,
    installedApps: List<com.eli.screentime.data.db.InstalledApp>,
    groups: List<AppGroup>,
    appsProvider: InstalledAppsProvider,
    onDismiss: () -> Unit,
    onDelete: (() -> Unit)?,
    onSave: (BlockSchedule) -> Unit
) {
    var name by remember { mutableStateOf(initial.name) }
    var startMin by remember { mutableIntStateOf(initial.startMinuteOfDay) }
    var endMin by remember { mutableIntStateOf(initial.endMinuteOfDay) }
    var daysMask by remember { mutableIntStateOf(initial.daysOfWeekMask) }
    var selectedPackages by remember { mutableStateOf(initial.packages.toSet()) }
    var selectedGroupIds by remember { mutableStateOf(initial.groupIds.toSet()) }
    var showAppPicker by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }

    val dayLabels = listOf(
        DayOfWeek.MONDAY to "M",
        DayOfWeek.TUESDAY to "T",
        DayOfWeek.WEDNESDAY to "W",
        DayOfWeek.THURSDAY to "T",
        DayOfWeek.FRIDAY to "F",
        DayOfWeek.SATURDAY to "S",
        DayOfWeek.SUNDAY to "S"
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial.id > 0L) "Edit schedule" else "New block schedule") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Schedule Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                // Time Window adjusters (+/- 30m)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Start: ${TimeUtils.formatMinuteOfDay(startMin)}", fontWeight = FontWeight.SemiBold)
                    Row {
                        TextButton(onClick = { startMin = (startMin - 30 + 1440) % 1440 }) { Text("-30m") }
                        TextButton(onClick = { startMin = (startMin + 30) % 1440 }) { Text("+30m") }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("End:   ${TimeUtils.formatMinuteOfDay(endMin)}", fontWeight = FontWeight.SemiBold)
                    Row {
                        TextButton(onClick = { endMin = (endMin - 30 + 1440) % 1440 }) { Text("-30m") }
                        TextButton(onClick = { endMin = (endMin + 30) % 1440 }) { Text("+30m") }
                    }
                }

                // Day chips
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    dayLabels.forEach { (dow, short) ->
                        val bit = BlockSchedule.dayBit(dow)
                        val checked = (daysMask and bit) != 0
                        FilterChip(
                            selected = checked,
                            onClick = { daysMask = if (checked) daysMask and bit.inv() else daysMask or bit },
                            label = { Text(short) }
                        )
                    }
                }

                OutlinedButton(
                    onClick = { showAppPicker = true },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Target Apps (${selectedPackages.size})")
                }

                if (groups.isNotEmpty()) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        groups.forEach { g ->
                            val picked = g.id in selectedGroupIds
                            FilterChip(
                                selected = picked,
                                onClick = {
                                    selectedGroupIds = if (picked) selectedGroupIds - g.id else selectedGroupIds + g.id
                                },
                                label = { Text(g.name) }
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    onSave(
                        initial.copy(
                            name = name.trim().ifBlank { "Schedule" },
                            startMinuteOfDay = startMin,
                            endMinuteOfDay = endMin,
                            daysOfWeekMask = if (daysMask == 0) BlockSchedule.ALL_DAYS_MASK else daysMask,
                            packages = selectedPackages.toList(),
                            groupIds = selectedGroupIds.toList()
                        )
                    )
                },
                enabled = selectedPackages.isNotEmpty() || selectedGroupIds.isNotEmpty()
            ) { Text("Save") }
        },
        dismissButton = {
            Row {
                if (onDelete != null) {
                    IconButton(onClick = { showDeleteDialog = true }) {
                        Icon(Icons.Rounded.Delete, contentDescription = "Delete", tint = MaterialTheme.colorScheme.error)
                    }
                }
                TextButton(onClick = onDismiss) { Text("Cancel") }
            }
        }
    )

    if (showDeleteDialog && onDelete != null) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete schedule?") },
            text = { Text(initial.name.ifBlank { "This schedule" }) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteDialog = false
                    onDelete()
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showAppPicker) {
        AppPickerBottomSheet(
            title = "Apps Blocked by ${name.ifBlank { "Schedule" }}",
            installedApps = installedApps,
            appsProvider = appsProvider,
            initiallySelected = selectedPackages,
            onDismiss = { showAppPicker = false },
            onConfirm = {
                selectedPackages = it
                showAppPicker = false
            }
        )
    }
}
