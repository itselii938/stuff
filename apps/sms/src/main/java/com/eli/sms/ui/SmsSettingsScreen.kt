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
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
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
    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()
    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            com.yilai.stuff.kit.StuffMiniAppHeader(
                title = "Messages settings",
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) { sourceModifier ->
        LazyColumn(
            modifier = sourceModifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = topInset + 56.dp + 12.dp,
                bottom = bottomInset + 24.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item { Spacer(Modifier.height(4.dp)) }

            item {
                SettingsSectionHeader(icon = Icons.Default.Palette, title = "Display & Haptics")
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsSwitchRow(
                            title = "Haptic feedback",
                            subtitle = "Tactile taps and swipes",
                            checked = settings.vibrationsEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(vibrationsEnabled = v) } }
                        )
                        Text("Text size", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
                            title = "Timestamps",
                            subtitle = "Show time under bubbles",
                            checked = settings.showTimestamps,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(showTimestamps = v) } }
                        )
                    }
                }
            }

            item {
                SettingsSectionHeader(icon = Icons.Default.Sms, title = "Messaging")
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        SettingsSwitchRow(
                            title = "Enter sends message",
                            subtitle = "Send instead of newline",
                            checked = settings.enterToSend,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(enterToSend = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Delivery reports",
                            subtitle = "Carrier confirmation",
                            checked = settings.deliveryReportsEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(deliveryReportsEnabled = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Confirm delete",
                            subtitle = "Prompt before deleting",
                            checked = settings.confirmDelete,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(confirmDelete = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Signature",
                            subtitle = "Append to outgoing SMS",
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
                            title = "Auto-empty Bin (30d)",
                            subtitle = "Purge old Bin chats",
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
                            title = "Notifications",
                            subtitle = "Alert on new SMS/MMS",
                            checked = settings.notificationsEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(notificationsEnabled = v) } }
                        )
                        SettingsSwitchRow(
                            title = "Message preview",
                            subtitle = "Show text in alerts",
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
