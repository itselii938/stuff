package com.eli.che1.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.BluetoothSearching
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.che1.CarSuiteUiState
import com.eli.che1.ObdConnectionUiState
import com.eli.che1.obd.ObdDeviceCandidate
import com.eli.che1.permissions.Che1GroupPermissionStatus
import com.eli.che1.permissions.Che1Permissions
import com.eli.che1.permissions.Che1PermissionsState
import com.eli.che1.shared.ObdTransportMode
import java.util.Locale

@Composable
fun ObdTab(
    uiState: CarSuiteUiState,
    permissionsState: Che1PermissionsState,
    onRequestBluetoothPermission: () -> Unit,
    onRequestEnableBluetooth: () -> Unit,
    onStartScan: () -> Unit,
    onStopScan: () -> Unit,
    onConnectDevice: (ObdDeviceCandidate) -> Unit,
    onStartDemoMode: () -> Unit,
    onDisconnect: () -> Unit,
    onReadDtcs: () -> Unit,
    onRequestClearDtcs: () -> Unit,
    onConfirmClearDtcs: () -> Unit,
    onDismissClearDtcs: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val conn = uiState.obdConnectionState
    val snapshot = uiState.persistedState.lastObdSnapshot

    if (uiState.showClearDtcConfirm) {
        AlertDialog(
            onDismissRequest = onDismissClearDtcs,
            icon = { Icon(Icons.Default.Warning, contentDescription = null) },
            title = { Text("Clear Diagnostic Trouble Codes?") },
            text = {
                Text(
                    "Sending OBD-II Mode 04 clears stored trouble codes and turns off the Check Engine Light. " +
                        "Only clear codes after diagnosing the fault."
                )
            },
            confirmButton = {
                Button(
                    onClick = onConfirmClearDtcs,
                    modifier = Modifier.testTag(Che1TestTags.OBD_CLEAR_CONFIRM_BTN)
                ) {
                    Text("Clear Codes")
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissClearDtcs) {
                    Text("Cancel")
                }
            }
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text(
            text = "OBD-II ELM327 Diagnostics",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )

        // Connection Status Card
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .testTag(Che1TestTags.OBD_STATUS_CARD),
            colors = CardDefaults.cardColors(
                containerColor = when (conn) {
                    is ObdConnectionUiState.Connected -> if (conn.isSimulated) {
                        MaterialTheme.colorScheme.tertiaryContainer
                    } else {
                        MaterialTheme.colorScheme.primaryContainer
                    }
                    is ObdConnectionUiState.Error -> MaterialTheme.colorScheme.errorContainer
                    else -> MaterialTheme.colorScheme.surfaceVariant
                }
            )
        ) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Default.Bluetooth, contentDescription = null)
                        Text(
                            text = when (conn) {
                                ObdConnectionUiState.Disconnected -> "Disconnected"
                                ObdConnectionUiState.PermissionRequired -> "Bluetooth Permission Required"
                                ObdConnectionUiState.AdapterUnavailable -> "Bluetooth Hardware Unavailable"
                                ObdConnectionUiState.BluetoothDisabled -> "Bluetooth Turned Off"
                                ObdConnectionUiState.Scanning -> "Scanning for Adapters..."
                                is ObdConnectionUiState.Connecting -> "Connecting to ${conn.deviceName}..."
                                is ObdConnectionUiState.Connected -> "Connected: ${conn.deviceName}"
                                is ObdConnectionUiState.Error -> "Connection Error"
                            },
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (conn is ObdConnectionUiState.Connected && conn.isSimulated) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.testTag(Che1TestTags.OBD_DEMO_BADGE)
                        ) {
                            Text(
                                text = "DEMO / SIMULATED",
                                color = MaterialTheme.colorScheme.onTertiary,
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }

                when (conn) {
                    is ObdConnectionUiState.Error -> {
                        Text(
                            text = conn.message,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer
                        )
                    }
                    is ObdConnectionUiState.Connected -> {
                        Text(
                            text = "${conn.banner} • Mode: ${conn.mode.name}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    ObdConnectionUiState.PermissionRequired -> {
                        Text(
                            text = when (permissionsState.bluetoothStatus) {
                                Che1GroupPermissionStatus.HUB_DENIED ->
                                    "Nearby & Bluetooth permission was denied in Stuff."
                                Che1GroupPermissionStatus.OS_PERMANENTLY_DENIED ->
                                    "Bluetooth permission permanently denied in Android Settings."
                                else ->
                                    "Grant Nearby Bluetooth permissions to scan and connect to ELM327 adapters."
                            },
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    ObdConnectionUiState.BluetoothDisabled -> {
                        Text(
                            text = "Enable device Bluetooth to scan Classic SPP or BLE OBD-II dongles.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    ObdConnectionUiState.AdapterUnavailable -> {
                        Text(
                            text = "No Bluetooth adapter detected. You can still test protocol parsing with Demo Mode.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                    else -> {
                        uiState.obdStatusMessage?.let {
                            Text(text = it, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }

                // Action buttons row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    when (conn) {
                        ObdConnectionUiState.PermissionRequired -> {
                            Button(
                                onClick = {
                                    if (permissionsState.bluetoothStatus == Che1GroupPermissionStatus.OS_PERMANENTLY_DENIED) {
                                        Che1Permissions.openAppSettings(context)
                                    } else {
                                        onRequestBluetoothPermission()
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    if (permissionsState.bluetoothStatus == Che1GroupPermissionStatus.OS_PERMANENTLY_DENIED) {
                                        "Open Settings"
                                    } else {
                                        "Grant Bluetooth"
                                    }
                                )
                            }
                        }
                        ObdConnectionUiState.BluetoothDisabled -> {
                            Button(
                                onClick = onRequestEnableBluetooth,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("Enable Bluetooth")
                            }
                        }
                        ObdConnectionUiState.Scanning -> {
                            OutlinedButton(
                                onClick = onStopScan,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(Che1TestTags.OBD_SCAN_BTN)
                            ) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Stop Scan")
                            }
                        }
                        is ObdConnectionUiState.Connected, is ObdConnectionUiState.Connecting -> {
                            OutlinedButton(
                                onClick = onDisconnect,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(Che1TestTags.OBD_DISCONNECT_BTN)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Disconnect")
                            }
                        }
                        else -> {
                            Button(
                                onClick = onStartScan,
                                enabled = conn != ObdConnectionUiState.AdapterUnavailable,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(Che1TestTags.OBD_SCAN_BTN)
                            ) {
                                Icon(Icons.Default.BluetoothSearching, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Scan Bluetooth")
                            }
                        }
                    }

                    if (conn !is ObdConnectionUiState.Connected && conn !is ObdConnectionUiState.Connecting) {
                        OutlinedButton(
                            onClick = onStartDemoMode,
                            modifier = Modifier.testTag(Che1TestTags.OBD_DEMO_BTN)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Demo Mode")
                        }
                    }
                }
            }
        }

        // Discovered / Paired Devices List (when not connected)
        if (conn !is ObdConnectionUiState.Connected && uiState.discoveredDevices.isNotEmpty()) {
            Card(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Bluetooth Devices (${uiState.discoveredDevices.size})",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    uiState.discoveredDevices.forEach { device ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = device.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Medium
                                )
                                val typeLabel = when (device.transportMode) {
                                    ObdTransportMode.BLE_GATT -> "BLE GATT"
                                    ObdTransportMode.CLASSIC_RFCOMM -> "Classic SPP"
                                    ObdTransportMode.DEMO_SIMULATED -> "Demo"
                                }
                                Text(
                                    text = "${device.address} • $typeLabel" +
                                        if (device.isBonded) " • Paired" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Button(onClick = { onConnectDevice(device) }) {
                                Text("Connect")
                            }
                        }
                    }
                }
            }
        }

        // Live Gauges Grid (2x2)
        Text(
            text = "Live Telemetry",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.SemiBold
        )
        if (snapshot?.isSimulated == true && conn !is ObdConnectionUiState.Connected) {
            Text(
                text = "Last recorded snapshot (DEMO / SIMULATED)",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.tertiary
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GaugeTile(
                label = "Engine RPM",
                value = snapshot?.rpm?.let { "$it" } ?: "--",
                unit = "rpm",
                modifier = Modifier
                    .weight(1f)
                    .testTag(Che1TestTags.OBD_GAUGE_RPM)
            )
            GaugeTile(
                label = "Vehicle Speed",
                value = snapshot?.speedKmh?.let { "$it" } ?: "--",
                unit = "km/h",
                modifier = Modifier
                    .weight(1f)
                    .testTag(Che1TestTags.OBD_GAUGE_SPEED)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            GaugeTile(
                label = "Coolant Temp",
                value = snapshot?.coolantTempC?.let { "$it" } ?: "--",
                unit = "°C",
                modifier = Modifier
                    .weight(1f)
                    .testTag(Che1TestTags.OBD_GAUGE_COOLANT)
            )
            GaugeTile(
                label = "Battery Voltage",
                value = snapshot?.batteryVoltage?.let { String.format(Locale.US, "%.1f", it) } ?: "--",
                unit = "V",
                modifier = Modifier
                    .weight(1f)
                    .testTag(Che1TestTags.OBD_GAUGE_VOLTAGE)
            )
        }

        // DTC Reader & Clearer
        Card(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Build, contentDescription = null)
                    Text(
                        text = "Diagnostic Trouble Codes (DTC)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = onReadDtcs,
                        enabled = conn is ObdConnectionUiState.Connected && !uiState.busyObdCommand,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(Che1TestTags.OBD_READ_DTCS_BTN)
                    ) {
                        Text("Read DTCs")
                    }
                    OutlinedButton(
                        onClick = onRequestClearDtcs,
                        enabled = conn is ObdConnectionUiState.Connected && !uiState.busyObdCommand,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(Che1TestTags.OBD_CLEAR_DTCS_BTN)
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Clear DTCs")
                    }
                }

                val dtcs = uiState.persistedState.dtcCodes
                if (dtcs.isEmpty()) {
                    Text(
                        text = "No active fault codes stored.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.testTag(Che1TestTags.OBD_DTC_EMPTY)
                    )
                } else {
                    dtcs.forEach { dtc ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(modifier = Modifier.padding(10.dp)) {
                                Text(
                                    text = "${dtc.code} • ${dtc.category.label}",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold
                                )
                                if (dtc.description.isNotBlank()) {
                                    Text(
                                        text = dtc.description,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun GaugeTile(
    label: String,
    value: String,
    unit: String,
    modifier: Modifier = Modifier
) {
    Card(modifier = modifier) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    Icons.Default.Speed,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp),
                    tint = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.Bottom) {
                Text(
                    text = value,
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold
                )
                Spacer(Modifier.width(4.dp))
                Text(
                    text = unit,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
        }
    }
}
