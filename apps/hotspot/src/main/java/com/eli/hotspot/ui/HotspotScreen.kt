package com.eli.hotspot

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSpace

@Composable
internal fun HotspotScreen(
    ui: HotspotUiState,
    identityName: String,
    identityPass: String,
    onSaveIdentity: (String, String) -> Unit,
    onToggle: (Boolean) -> Unit,
    onJoinNearby: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    var showIdentity by remember { mutableStateOf(false) }
    var joinTarget by remember { mutableStateOf<String?>(null) }

    StuffMiniAppScreen(
        title = "Hotspot",
        subtitle = when {
            ui.running && ui.ip.isNotBlank() -> "Sharing on ${ui.ip}"
            ui.running -> "Starting"
            else -> "Off"
        },
        actions = {
            StuffGlassIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Hotspot identity",
                onClick = { showIdentity = true }
            )
        },
        state = if (!ui.running && ui.nearbyName == null) {
            StuffScreenState.Ready
        } else {
            StuffScreenState.Ready
        }
    ) {
        item(key = "switch") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerLow,
                        StuffRadii.largeShape
                    )
                    .padding(horizontal = StuffSpace.gutterTight, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(StuffSpace.gap)
            ) {
                Icon(
                    imageVector = Icons.Rounded.WifiTethering,
                    contentDescription = null,
                    tint = if (ui.running) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Stuff hotspot",
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = when {
                            ui.running && ui.clients > 0 -> "${ui.clients} connected"
                            ui.running -> "Waiting for a phone"
                            else -> "Off. Turn on to share the connection."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = ui.running, onCheckedChange = onToggle)
            }
        }

        if (ui.running) {
            item(key = "ssid") {
                StuffListRow(
                    title = ui.ssid,
                    subtitle = "Network name. Tap to copy.",
                    trailing = {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = { clipboard.setText(androidx.compose.ui.text.AnnotatedString(ui.ssid)) }
                )
            }
            item(key = "pass") {
                StuffListRow(
                    title = ui.passphrase,
                    subtitle = "Password. Tap to copy.",
                    trailing = {
                        Icon(
                            imageVector = Icons.Rounded.ContentCopy,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    },
                    onClick = {
                        clipboard.setText(androidx.compose.ui.text.AnnotatedString(ui.passphrase))
                    }
                )
            }
            if (ui.qr != null) {
                item(key = "qr") {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerLow,
                                StuffRadii.largeShape
                            )
                            .padding(StuffSpace.gutterTight),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = ui.qr.asImageBitmap(),
                            contentDescription = "Wi-Fi join code",
                            modifier = Modifier.size(200.dp)
                        )
                    }
                }
            }
            if (ui.instructions.isNotBlank()) {
                item(key = "how") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceContainerLow,
                                StuffRadii.largeShape
                            )
                            .padding(StuffSpace.gutterTight),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Getting online",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = ui.instructions,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        } else if (ui.nearbyName != null) {
            item(key = "nearby") {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            MaterialTheme.colorScheme.surfaceContainerLow,
                            StuffRadii.largeShape
                        )
                        .padding(StuffSpace.gutterTight),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Nearby host",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = ui.nearbyName,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.Medium
                    )
                    Button(onClick = { joinTarget = ui.nearbyName }) {
                        Text("Join")
                    }
                }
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
        AlertDialog(
            onDismissRequest = { joinTarget = null },
            title = { Text("Join $name") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Enter the Stuff password set on the host phone.",
                        style = MaterialTheme.typography.bodySmall,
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
}
