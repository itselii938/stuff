package com.eli.sms.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.sms.ConversationFilter
import com.eli.sms.SmsMessageTextSize
import com.eli.sms.SmsSettings
import com.eli.sms.SmsThemeMode
import com.eli.sms.ui.theme.XIN_ACCENT_PRESETS

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SmsSettingsScreen(
    settings: SmsSettings,
    blockedAddresses: Set<String>,
    archivedCount: Int,
    binnedCount: Int,
    isDefaultSmsApp: Boolean,
    onBack: () -> Unit,
    onUpdateSettings: ((SmsSettings) -> SmsSettings) -> Unit,
    onUnblockAddress: (String) -> Unit,
    onOpenFolderFilter: (ConversationFilter) -> Unit,
    onEmptyBin: () -> Unit,
    onRequestDefaultSms: () -> Unit,
    onOpenNotificationSettings: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Messages Settings", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            item {
                SettingsSectionHeader(icon = Icons.Default.Palette, title = "Appearance")
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text("Theme", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SmsThemeMode.entries.forEachIndexed { index, mode ->
                                SegmentedButton(
                                    selected = settings.themeMode == mode,
                                    onClick = { onUpdateSettings { it.copy(themeMode = mode) } },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = SmsThemeMode.entries.size
                                    ),
                                    modifier = Modifier.testTag("sms_theme_${mode.name.lowercase()}")
                                ) {
                                    Text(mode.label)
                                }
                            }
                        }
                        Text("Accent colour", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(vertical = 2.dp)
                        ) {
                            val isSys = settings.accentColor.equals("System", ignoreCase = true)
                            Surface(
                                onClick = { onUpdateSettings { it.copy(accentColor = "System") } },
                                shape = CircleShape,
                                color = if (isSys) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.border(
                                    width = if (isSys) 2.dp else 1.dp,
                                    color = if (isSys) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = CircleShape
                                )
                            ) {
                                Text(
                                    text = "Dynamic",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                )
                            }
                            XIN_ACCENT_PRESETS.forEach { preset ->
                                val selected = settings.accentColor.equals(preset.key, ignoreCase = true)
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(preset.color)
                                        .border(
                                            width = if (selected) 3.dp else 1.dp,
                                            color = if (selected) MaterialTheme.colorScheme.onSurface else Color.Gray.copy(alpha = 0.4f),
                                            shape = CircleShape
                                        )
                                        .clickable { onUpdateSettings { it.copy(accentColor = preset.key) } }
                                )
                            }
                        }
                        SettingsSwitchRow(
                            title = "OLED pure black",
                            subtitle = "Use true black backgrounds when in dark theme",
                            checked = settings.oledBlackMode,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(oledBlackMode = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Glass & motion UI",
                            subtitle = "Translucent Xin-style cards, collapsing headers, and spring motion",
                            checked = settings.glassUiEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(glassUiEnabled = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Haptic feedback",
                            subtitle = "Subtle vibrations on key presses, swipes, and bubble taps",
                            checked = settings.vibrationsEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(vibrationsEnabled = v) } }
                        )
                        Text("Message text size", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            SmsMessageTextSize.entries.forEachIndexed { index, sz ->
                                SegmentedButton(
                                    selected = settings.fontSize == sz,
                                    onClick = { onUpdateSettings { it.copy(fontSize = sz) } },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = SmsMessageTextSize.entries.size
                                    )
                                ) {
                                    Text(sz.label)
                                }
                            }
                        }
                        SettingsSwitchRow(
                            title = "Show message timestamps",
                            subtitle = "Display exact send/receive times under bubbles",
                            checked = settings.showTimestamps,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(showTimestamps = v) } }
                        )
                    }
                }
            }

            item {
                SettingsSectionHeader(icon = Icons.Default.Sms, title = "Messaging & QoL")
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsSwitchRow(
                            title = "Enter key sends message",
                            subtitle = "Pressing Enter in the composer sends instead of adding a newline",
                            checked = settings.enterToSend,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(enterToSend = v) } }
                        )
                        SettingsSwitchRow(
                            title = "SMS delivery reports",
                            subtitle = "Request carrier delivery confirmation when supported",
                            checked = settings.deliveryReportsEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(deliveryReportsEnabled = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Confirm before deleting",
                            subtitle = "Ask before moving conversations to Bin or deleting forever",
                            checked = settings.confirmDelete,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(confirmDelete = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Append signature",
                            subtitle = "Automatically add a custom signature to outgoing messages",
                            checked = settings.signatureEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(signatureEnabled = v) } }
                        )
                        if (settings.signatureEnabled) {
                            OutlinedTextField(
                                value = settings.signatureText,
                                onValueChange = { txt -> onUpdateSettings { it.copy(signatureText = txt) } },
                                label = { Text("Signature text") },
                                placeholder = { Text("Sent from Stuff") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                }
            }

            item {
                SettingsSectionHeader(icon = Icons.Default.Archive, title = "Archived & Bin")
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onOpenFolderFilter(ConversationFilter.ARCHIVED) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Archived ($archivedCount)")
                            }
                            OutlinedButton(
                                onClick = { onOpenFolderFilter(ConversationFilter.BIN) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Bin ($binnedCount)")
                            }
                        }
                        SettingsSwitchRow(
                            title = "Auto-empty Bin after 30 days",
                            subtitle = "Automatically purge deleted conversations older than 30 days",
                            checked = settings.autoEmptyBin30Days,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(autoEmptyBin30Days = v) } }
                        )
                        if (binnedCount > 0) {
                            OutlinedButton(
                                onClick = onEmptyBin,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = null)
                                Text("  Empty Bin ($binnedCount)")
                            }
                        }
                    }
                }
            }

            item {
                SettingsSectionHeader(icon = Icons.Default.Notifications, title = "Notifications & Default App")
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsSwitchRow(
                            title = "Incoming message notifications",
                            subtitle = "Show notification alerts for new SMS and MMS",
                            checked = settings.notificationsEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(notificationsEnabled = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Show message preview",
                            subtitle = "Hide sender message text in notifications when turned off",
                            checked = settings.showNotificationPreview,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(showNotificationPreview = v) } }
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (isDefaultSmsApp) "Default SMS app: Active" else "Default SMS app: Not set",
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            if (!isDefaultSmsApp) {
                                Button(onClick = onRequestDefaultSms) {
                                    Text("Set Default")
                                }
                            } else {
                                OutlinedButton(onClick = onOpenNotificationSettings) {
                                    Text("System Alerts")
                                }
                            }
                        }
                    }
                }
            }

            item {
                SettingsSectionHeader(icon = Icons.Default.Block, title = "Blocked Contacts (${blockedAddresses.size})")
                Card(
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (blockedAddresses.isEmpty()) {
                            Text(
                                text = "No blocked numbers.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            blockedAddresses.sorted().forEach { addr ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(addr, style = MaterialTheme.typography.bodyMedium)
                                    TextButton(onClick = { onUnblockAddress(addr) }) {
                                        Text("Unblock")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun SettingsSectionHeader(icon: ImageVector, title: String) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.padding(vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SettingsSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
