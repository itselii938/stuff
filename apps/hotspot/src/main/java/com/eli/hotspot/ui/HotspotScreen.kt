package com.eli.hotspot

import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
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

/**
 * Embedded Hotspot host/join panel for Settings -> Connections.
 */
@Composable
fun HotspotConnectionsPanel(activity: ComponentActivity) {
    var controllerRef by remember { mutableStateOf<HotspotController?>(null) }
    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val perms = results.keys.toTypedArray()
        val grants = results.values.map { granted ->
            if (granted) android.content.pm.PackageManager.PERMISSION_GRANTED
            else android.content.pm.PackageManager.PERMISSION_DENIED
        }.toIntArray()
        controllerRef?.onRequestPermissionsResult(HotspotController.REQUEST_CODE_PERMISSIONS, grants)
    }
    val controller = remember(activity) {
        HotspotController(activity) { perms -> permLauncher.launch(perms) }
    }
    controllerRef = controller
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, controller) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> controller.onStart()
                Lifecycle.Event.ON_STOP -> controller.onStop()
                Lifecycle.Event.ON_DESTROY -> controller.onDestroy()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            controller.onStart()
        }
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            controller.onStop()
        }
    }

    val ui = controller.state
    var showIdentity by remember { mutableStateOf(false) }
    var joinTarget by remember { mutableStateOf<String?>(null) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HotspotToggleRow(
            ui = ui,
            onToggle = controller::setToggle,
            trailingExtra = {
                StuffGlassIconButton(
                    icon = Icons.Rounded.Settings,
                    contentDescription = "Hotspot identity",
                    onClick = { showIdentity = true }
                )
            }
        )
        if (ui.loading) {
            StuffStateView(state = StuffScreenState.Loading, modifier = Modifier.fillMaxWidth())
        } else {
            HotspotBodyCards(
                ui = ui,
                onToggle = controller::setToggle,
                onRetry = controller::retry,
                onSelectJoin = { joinTarget = it }
            )
        }
    }

    HotspotDialogs(
        ui = ui,
        identityName = controller.identityName,
        identityPass = controller.identityPass,
        showIdentity = showIdentity,
        joinTarget = joinTarget,
        onDismissIdentity = { showIdentity = false },
        onSaveIdentity = controller::saveIdentity,
        onDismissJoin = { joinTarget = null },
        onJoinNearby = controller::joinNearby,
        onRetryJoin = controller::submitJoinPassword,
        onDismissJoinRetry = controller::dismissJoinRetry
    )
}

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
    var showIdentity by remember { mutableStateOf(false) }
    var joinTarget by remember { mutableStateOf<String?>(null) }

    val screenState = if (ui.loading) StuffScreenState.Loading else StuffScreenState.Ready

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
            HotspotToggleRow(ui = ui, onToggle = onToggle)
        }
        item(key = "body") {
            HotspotBodyCards(
                ui = ui,
                onToggle = onToggle,
                onRetry = onRetry,
                onSelectJoin = { joinTarget = it }
            )
        }
    }

    HotspotDialogs(
        ui = ui,
        identityName = identityName,
        identityPass = identityPass,
        showIdentity = showIdentity,
        joinTarget = joinTarget,
        onDismissIdentity = { showIdentity = false },
        onSaveIdentity = onSaveIdentity,
        onDismissJoin = { joinTarget = null },
        onJoinNearby = onJoinNearby,
        onRetryJoin = onRetryJoin,
        onDismissJoinRetry = onDismissJoinRetry
    )
}

@Composable
private fun HotspotToggleRow(
    ui: HotspotUiState,
    onToggle: (Boolean) -> Unit,
    trailingExtra: (@Composable () -> Unit)? = null
) {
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                trailingExtra?.invoke()
                Switch(
                    checked = ui.running || ui.starting,
                    onCheckedChange = onToggle,
                    enabled = !ui.starting
                )
            }
        }
    )
}

@Composable
private fun HotspotBodyCards(
    ui: HotspotUiState,
    onToggle: (Boolean) -> Unit,
    onRetry: () -> Unit,
    onSelectJoin: (String) -> Unit
) {
    val clipboard = LocalClipboardManager.current
    val nearby = ui.nearbyName
    val qr = ui.qr

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        ui.error?.let { message ->
            StuffStateView(
                state = StuffScreenState.Error(message = message, onRetry = onRetry),
                modifier = Modifier.fillMaxWidth()
            )
        }

        if (ui.permissionsMissing && !ui.running && !ui.starting) {
            StuffStateView(
                state = StuffScreenState.Denied(
                    message = "Hotspot needs Location, Nearby & Bluetooth and Notifications.",
                    onGrant = { onToggle(true) }
                ),
                modifier = Modifier.fillMaxWidth(),
                compact = true
            )
        }

        if (ui.running) {
            StuffListRow(
                title = ui.ssid,
                subtitle = "Network name. Tap to copy.",
                trailing = { CopyIcon() },
                onClick = { clipboard.setText(AnnotatedString(ui.ssid)) }
            )
            StuffListRow(
                title = ui.passphrase,
                subtitle = "Password. Tap to copy.",
                trailing = { CopyIcon() },
                onClick = { clipboard.setText(AnnotatedString(ui.passphrase)) }
            )
            if (qr != null) {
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
            if (ui.instructions.isNotBlank()) {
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
        } else if (nearby != null) {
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
                    onClick = { onSelectJoin(nearby) },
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
        } else if (ui.scanning) {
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

@Composable
private fun HotspotDialogs(
    ui: HotspotUiState,
    identityName: String,
    identityPass: String,
    showIdentity: Boolean,
    joinTarget: String?,
    onDismissIdentity: () -> Unit,
    onSaveIdentity: (String, String) -> Unit,
    onDismissJoin: () -> Unit,
    onJoinNearby: (String) -> Unit,
    onRetryJoin: (String) -> Unit,
    onDismissJoinRetry: () -> Unit
) {
    if (showIdentity) {
        var name by remember { mutableStateOf(identityName) }
        var pass by remember { mutableStateOf(identityPass) }
        var reveal by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onDismissIdentity,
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
                        onDismissIdentity()
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = onDismissIdentity) { Text("Cancel") }
            }
        )
    }

    joinTarget?.let { name ->
        var pass by remember(name) { mutableStateOf("") }
        var reveal by remember(name) { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = onDismissJoin,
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
                        onDismissJoin()
                        onJoinNearby(pass)
                    }
                ) { Text("Connect") }
            },
            dismissButton = {
                TextButton(onClick = onDismissJoin) { Text("Cancel") }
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