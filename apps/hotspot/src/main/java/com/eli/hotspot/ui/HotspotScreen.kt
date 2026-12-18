package com.eli.hotspot

import android.app.Activity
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Nfc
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffHotspotLink
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.hotspot.HotspotNfcReader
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
    HotspotSideEffects(
        activity = activity,
        isHosting = ui.running || ui.starting,
        onNfcPayload = controller::onNfcPayload
    )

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
                onSelectJoin = { joinTarget = it },
                onDisconnectClient = controller::disconnectClient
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
    onDismissJoinRetry: () -> Unit,
    onNfcPayload: (com.yilai.stuff.core.hotspot.HotspotNfcPayload) -> Unit = {},
    onDisconnectClient: () -> Unit = {}
) {
    val activity = LocalContext.current as? Activity
    if (activity != null) {
        HotspotSideEffects(
            activity = activity,
            isHosting = ui.running || ui.starting,
            onNfcPayload = onNfcPayload
        )
    }

    var showIdentity by remember { mutableStateOf(false) }
    var joinTarget by remember { mutableStateOf<String?>(null) }

    val screenState = if (ui.loading) StuffScreenState.Loading else StuffScreenState.Ready

    StuffMiniAppScreen(
        title = "Hotspot",
        subtitle = when {
            ui.starting -> "Starting"
            ui.running && ui.clients == 1 -> "1 connected"
            ui.running && ui.clients > 1 -> "${ui.clients} connected"
            ui.running -> "Ready"
            ui.connectedHost != null -> ui.connectedHost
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
                onSelectJoin = { joinTarget = it },
                onDisconnectClient = onDisconnectClient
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
private fun HotspotSideEffects(
    activity: Activity,
    isHosting: Boolean,
    onNfcPayload: (com.yilai.stuff.core.hotspot.HotspotNfcPayload) -> Unit
) {
    val pendingConsent by StuffHotspotLink.pendingVpnConsent.collectAsState()
    val vpnConsentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        StuffHotspotLink.onVpnConsentResult(activity, result.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(pendingConsent) {
        val intent = pendingConsent ?: return@LaunchedEffect
        runCatching { vpnConsentLauncher.launch(intent) }
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, activity, isHosting) {
        val updateReader = {
            if (!isHosting && lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
                HotspotNfcReader.enable(activity, onPayload = onNfcPayload)
            } else {
                HotspotNfcReader.disable(activity)
            }
        }
        val observer = LifecycleEventObserver { _, _ -> updateReader() }
        lifecycleOwner.lifecycle.addObserver(observer)
        updateReader()
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            HotspotNfcReader.disable(activity)
        }
    }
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
            ui.starting -> "Starting"
            ui.running && ui.clients == 1 -> "1 connected"
            ui.running && ui.clients > 1 -> "${ui.clients} connected"
            ui.running -> "Ready"
            else -> "Off"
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
    onSelectJoin: (String) -> Unit,
    onDisconnectClient: () -> Unit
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
                    message = "Location, Nearby, Bluetooth, and Notifications needed.",
                    onGrant = { onToggle(true) }
                ),
                modifier = Modifier.fillMaxWidth(),
                compact = true
            )
        }

        if (ui.running) {
            if (ui.connectedClients.isNotEmpty()) {
                StuffCard {
                    Text(
                        text = if (ui.connectedClients.size == 1) "Connected phone" else "Connected phones (${ui.connectedClients.size})",
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        text = ui.connectedClients.joinToString("\n"),
                        style = StuffType.body,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
            if (ui.nfcReady) {
                StuffListRow(
                    title = ui.nfcStatus ?: "NFC ready",
                    subtitle = "Tap phones together to share",
                    leading = {
                        Icon(
                            imageVector = Icons.Rounded.Nfc,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                )
            }
            StuffListRow(
                title = ui.ssid,
                subtitle = "Network",
                trailing = { CopyIcon() },
                onClick = { clipboard.setText(AnnotatedString(ui.ssid)) }
            )
            StuffListRow(
                title = ui.passphrase,
                subtitle = "Password",
                trailing = { CopyIcon() },
                onClick = { clipboard.setText(AnnotatedString(ui.passphrase)) }
            )
            if (ui.ip.isNotBlank() && ui.ip != "0.0.0.0") {
                StuffListRow(
                    title = "${ui.ip}:8080",
                    subtitle = "HTTP :8080 · SOCKS5 :1080",
                    trailing = { CopyIcon() },
                    onClick = { clipboard.setText(AnnotatedString("${ui.ip}:8080")) }
                )
            }
            if (qr != null) {
                StuffCard {
                    Box(
                        modifier = Modifier.fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Image(
                            bitmap = qr.asImageBitmap(),
                            contentDescription = "Wi-Fi QR",
                            modifier = Modifier.size(200.dp)
                        )
                    }
                }
            }
        } else {
            if (ui.connectedHost != null) {
                StuffCard {
                    Text(
                        text = "Connected to ${ui.connectedHost}",
                        style = StuffType.body,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (ui.vpnActive) "Internet active" else "Setting up internet…",
                        style = StuffType.secondary,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onDisconnectClient,
                        shape = StuffRadii.pillShape,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Text("Disconnect", style = StuffType.secondary.copy(fontSize = 14.sp))
                    }
                }
            } else if (ui.nfcReady) {
                StuffListRow(
                    title = ui.nfcStatus ?: "Tap to join",
                    subtitle = "Hold top of phones together",
                    leading = {
                        Icon(
                            imageVector = Icons.Rounded.Nfc,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                )
            }

            if (nearby != null && ui.connectedHost == null) {
                StuffCard {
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
            } else if (ui.scanning && ui.connectedHost == null) {
                StuffStateView(
                    state = StuffScreenState.Empty(
                        glyph = Icons.Rounded.WifiFind,
                        message = "No nearby hotspots"
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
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
                OutlinedTextField(
                    value = pass,
                    onValueChange = { pass = it },
                    label = { Text("Password") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    modifier = Modifier.fillMaxWidth()
                )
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
