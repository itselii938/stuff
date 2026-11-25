package com.eli.revenge.ui.screens

import android.text.format.DateUtils
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import com.eli.revenge.data.RevengeDevice
import com.eli.revenge.ui.MainViewModel
import com.eli.revenge.ui.liquidCard

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControllerScreen(viewModel: MainViewModel) {
    val session by viewModel.currentSession.collectAsState()
    val devicesMap by viewModel.devices.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val uiError by viewModel.uiError.collectAsState()

    val devicesList = remember(devicesMap) { devicesMap.values.toList() }
    val selectedDeviceIds = remember { mutableStateListOf<String>() }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        if (!session.isLoggedIn) {
            item {
                Column(
                    modifier = Modifier
                        .liquidCard()
                        .fillMaxWidth()
                ) {
                    Text("Authentication Required", style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "You must sign in with your Revenge account to control your devices. Go to the Receiver tab or use the Temp Sign In button at the top.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
        } else {
            item {
                Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                    Text(
                        if (session.isTemp) "Remote Control (Temp Mode)" else "Remote Control",
                        style = MaterialTheme.typography.headlineMedium
                    )
                    Text(
                        "Signed in as @${session.username} — ${devicesList.size} registered devices",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (uiError != null) {
                item {
                    Card(
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                uiError!!,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            IconButton(onClick = { viewModel.clearUiError() }) {
                                Icon(Icons.Default.Close, contentDescription = "Dismiss")
                            }
                        }
                    }
                }
            }

            // Target Devices selection row
            item {
                Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Select Targets", style = MaterialTheme.typography.titleMedium)
                        if (devicesList.isNotEmpty()) {
                            Row {
                                TextButton(onClick = {
                                    selectedDeviceIds.clear()
                                    selectedDeviceIds.addAll(devicesList.map { it.id })
                                }) {
                                    Text("All")
                                }
                                if (selectedDeviceIds.isNotEmpty()) {
                                    TextButton(onClick = { selectedDeviceIds.clear() }) {
                                        Text("None")
                                    }
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    if (devicesList.isEmpty()) {
                        Text(
                            "No devices found for @${session.username}. Start the Receiver service on a device to register it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.Gray
                        )
                    } else {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            devicesList.forEach { dev ->
                                val isSelected = selectedDeviceIds.contains(dev.id)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        if (isSelected) selectedDeviceIds.remove(dev.id)
                                        else selectedDeviceIds.add(dev.id)
                                    },
                                    leadingIcon = {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(CircleShape)
                                                .background(if (dev.isOnline) Color(0xFF00E676) else Color.Gray)
                                        )
                                    },
                                    label = { Text(dev.name) }
                                )
                            }
                        }
                    }
                }
            }

            // Batch Actions on Selected Devices
            if (selectedDeviceIds.isNotEmpty()) {
                item {
                    Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                        Text(
                            "Commands (${selectedDeviceIds.size} Selected)",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Spacer(modifier = Modifier.height(12.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = { viewModel.maxChaosDevices(selectedDeviceIds) },
                                modifier = Modifier.weight(1f),
                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                            ) {
                                Icon(Icons.Default.Warning, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("MAX CHAOS")
                            }

                            FilledTonalButton(
                                onClick = { viewModel.emergencyStopDevices(selectedDeviceIds) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("ALL STOP")
                            }
                        }
                    }
                }
            }

            // Device details & individual control list
            items(devicesList, key = { it.id }) { device ->
                DeviceCard(
                    device = device,
                    isSelected = selectedDeviceIds.contains(device.id),
                    onToggleSelect = {
                        if (selectedDeviceIds.contains(device.id)) selectedDeviceIds.remove(device.id)
                        else selectedDeviceIds.add(device.id)
                    },
                    onUpdateToggle = { toggleKey, value ->
                        viewModel.updateTogglesForDevice(device.id, mapOf(toggleKey to value))
                    },
                    onEmergencyStop = {
                        viewModel.emergencyStopDevices(listOf(device.id))
                    },
                    onRemove = {
                        viewModel.removeDevice(device.id)
                    }
                )
            }

            // Notification Frequency Configuration
            item {
                Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                    Text("Settings", style = MaterialTheme.typography.titleMedium)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "Notification Rate: ${settings.notificationFrequencyMs}ms",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Slider(
                        value = settings.notificationFrequencyMs.toFloat(),
                        onValueChange = {
                            viewModel.updateSettings(
                                settings.deviceName,
                                settings.pollIntervalMs,
                                it.toLong()
                            )
                        },
                        valueRange = 1000f..10000f,
                        steps = 8
                    )
                }
            }
        }
    }
}

@Composable
fun DeviceCard(
    device: RevengeDevice,
    isSelected: Boolean,
    onToggleSelect: () -> Unit,
    onUpdateToggle: (String, Boolean) -> Unit,
    onEmergencyStop: () -> Unit,
    onRemove: () -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    val timeAgo = if (device.lastSeen > 0) {
        DateUtils.getRelativeTimeSpanString(device.lastSeen).toString()
    } else {
        "Never"
    }

    Column(
        modifier = Modifier
            .liquidCard()
            .fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(if (device.isOnline) Color(0xFF00E676) else Color.Gray)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Column {
                    Text(device.name, style = MaterialTheme.typography.titleMedium)
                    Text(
                        "Last seen: $timeAgo • ${if (device.isOnline) "Online" else "Offline"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                // Battery indicator
                device.battery?.let { b ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(end = 4.dp)
                    ) {
                        Icon(
                            if (b.isCharging) Icons.Default.BatteryChargingFull else Icons.Default.BatteryStd,
                            contentDescription = "Battery",
                            modifier = Modifier.size(16.dp),
                            tint = if (b.level < 20) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface
                        )
                        Text("${b.level}%", style = MaterialTheme.typography.labelSmall)
                    }
                }

                IconButton(onClick = { expanded = !expanded }) {
                    Icon(
                        if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                        contentDescription = "Expand"
                    )
                }
            }
        }

        if (expanded) {
            Spacer(modifier = Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(modifier = Modifier.height(10.dp))

            // Control Toggles
            ToggleRow(
                label = "Loud Siren Alarm",
                checked = device.toggles.alarm,
                onCheckedChange = { onUpdateToggle("alarm", it) }
            )
            ToggleRow(
                label = "Infinite Vibration",
                checked = device.toggles.vibrate,
                onCheckedChange = { onUpdateToggle("vibrate", it) }
            )
            ToggleRow(
                label = "Notification Spam",
                checked = device.toggles.notifications,
                onCheckedChange = { onUpdateToggle("notifications", it) }
            )
            ToggleRow(
                label = "Force Max Volume",
                checked = device.toggles.volumeMax,
                onCheckedChange = { onUpdateToggle("volumeMax", it) }
            )
            ToggleRow(
                label = "DND Override",
                checked = device.toggles.dndOverride,
                onCheckedChange = { onUpdateToggle("dndOverride", it) }
            )
            ToggleRow(
                label = "Remote Screen Lock",
                checked = device.toggles.screenLock,
                onCheckedChange = { onUpdateToggle("screenLock", it) }
            )

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                OutlinedButton(
                    onClick = onEmergencyStop,
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Emergency Stop")
                }

                TextButton(
                    onClick = onRemove,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Icon(Icons.Default.Delete, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Remove Device")
                }
            }
        }
    }
}

@Composable
fun ToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange
        )
    }
}
