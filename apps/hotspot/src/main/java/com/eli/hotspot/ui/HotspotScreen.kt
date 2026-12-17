package com.eli.hotspot

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiFind
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType

@Composable
internal fun HotspotScreen(
    ui: HotspotUiState,
    identityName: String,
    identityPass: String,
    onSaveIdentity: (String, String) -> Unit,
    onToggle: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onJoinNearby: (String) -> Unit,
    onRetryJoin: (String) -> Unit,
    onDismissJoinRetry: () -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showIdentity by remember { mutableStateOf(false) }
    var joinTarget by remember { mutableStateOf<String?>(null) }

    val screenState = if (ui.loading) StuffScreenState.Loading else StuffScreenState.Ready
    val nearby = ui.nearbyName
    val qr = ui.qr

    StuffMiniAppScreen(
        title = "Hotspot",
        subtitle = when {
            ui.starting -> "Starting"
            ui.running && ui.ip.isNotBlank() && ui.ip != "0.0.0.0" -> "Sharing on ${ui.ip}"
            ui.running -> "Sharing"
            else -> "Off"
        },
        actions = {
            StuffGlassIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Hotspot identity",
                onClick = { showIdentity = true }
            )
        },
        state = screenState
    ) {
        item(key = "switch") {
            StuffListRow(
                title = "Stuff hotspot",
                subtitle = when {
                    ui.starting -> "Starting the hotspot"
                    ui.running && ui.clients == 1 -> "1 phone connected"
                    ui.running && ui.clients > 1 -> "${ui.clients} phones connected"
                    ui.running -> "Waiting for a phone"
                    else -> "Off. Turn on to share the connection."
                },
                leading = {
                    Icon(
                        imageVector = Icons.Rounded.WifiTethering,
                        contentDescription = null,
                        tint = if (ui.running || ui.starting) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                },
                trailing = {
                    Switch(
                        checked = ui.running || ui.starting,
                        onCheckedChange = onToggle,
                        enabled = !ui.starting
                    )
                }
            )
        }

        ui.error?.let { message ->
            item(key = "error") {
                StuffStateView(
                    state = StuffScreenState.Error(message = message, onRetry = onRetry),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (ui.permissionsMissing && !ui.running && !ui.starting) {
            item(key = "permissions") {
                StuffStateView(
                    state = StuffScreenState.Denied(
                        message = "Hotspot needs Location, Nearby & Bluetooth and Notifications.",
                        onGrant = { onToggle(true) }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    compact = true
                )
            }
        }

        if (ui.running) {
            item(key = "ssid") {
                StuffListRow(
                    title = ui.ssid,
                    subtitle = "Network name. Tap to copy.",
                    trailing = { CopyIcon() },
                    onClick = { clipboard.setText(AnnotatedString(ui.ssid)) }
                )
            }
            item(key = "pass") {
                StuffListRow(
                    title = ui.passphrase,
                    subtitle = "Password. Tap to copy.",
                    trailing = { CopyIcon() },
                    onClick = { clipboard.setText(AnnotatedString(ui.passphrase)) }
                )
            }
            if (qr != null) {
                item(key = "qr") {
                    StuffCard {
                        Box(
                            modifier = Modifier.fillMaxWidth(),
                            contentAlignment = Alignment.Center
                        ) {
                            Image(
                                bitmap = qr.asImageBitmap(),
                                contentDescription = "Wi-Fi join code",
                                modifier = Modifier.size(200.dp)
                            )
                        }
                    }
                }
            }
            if (ui.instructions.isNotBlank()) {
                item(key = "how") {
                    StuffCard {
                        Text(
                            text = "Getting online",
                            style = StuffType.body,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = ui.instructions,
                            style = StuffType.secondary,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (nearby != null) {
            item(key = "nearby") {
                StuffCard {
                    Text(
                        text = "Nearby host",
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = nearby,
                        style = StuffType.body,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Button(
                        onClick = { joinTarget = nearby },
                        enabled = !ui.joining,
                        shape = StuffRadii.pillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary
                        )
                    ) {
                        Text(
                            text = if (ui.joining) "Connecting" else "Join",
                            style = StuffType.secondary.copy(fontSize = 14.sp)
                        )
                    }
                }
            }
        } else if (ui.scanning) {
            item(key = "nearby_empty") {
                StuffStateView(
                    state = StuffScreenState.Empty(
                        glyph = Icons.Rounded.WifiFind,
                        message = "No nearby Stuff hotspot found."
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
    }

    if (showIdentity) {
        var name by remember { mutableStateOf(identityName) }
        var pass by remember { mutableStateOf(identityPass) }
        var reveal by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { showIdentity = false },
            title = { Text("Hotspot identity") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text("Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = if (reveal) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { reveal = !reveal }) {
                        Text(if (reveal) "Hide password" else "Show password")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onSaveIdentity(name, pass)
                        showIdentity = false
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showIdentity = false }) { Text("Cancel") }
            }
        )
    }

    joinTarget?.let { name ->
        var pass by remember(name) { mutableStateOf("") }
        var reveal by remember(name) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { joinTarget = null },
            title = { Text("Join $name") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter the Stuff password set on the host phone.",
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = if (reveal) {
                            VisualTransformation.None
                        } else {
                            PasswordVisualTransformation()
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { reveal = !reveal }) {
                        Text(if (reveal) "Hide password" else "Show password")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        joinTarget = null
                        onJoinNearby(pass)
                    }
                ) { Text("Connect") }
            },
            dismissButton = {
                TextButton(onClick = { joinTarget = null }) { Text("Cancel") }
            }
        )
    }

    ui.joinRetry?.let { retry ->
        var pass by remember(retry) { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = onDismissJoinRetry,
            title = { Text("Join ${retry.displayName}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Auto-join failed. Enter the hotspot password to try again.",
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pass,
                        onValueChange = { pass = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { onRetryJoin(pass) }) { Text("Connect") }
            },
            dismissButton = {
                TextButton(onClick = onDismissJoinRetry) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun CopyIcon() {
    Icon(
        imageVector = Icons.Rounded.ContentCopy,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant
    )
}