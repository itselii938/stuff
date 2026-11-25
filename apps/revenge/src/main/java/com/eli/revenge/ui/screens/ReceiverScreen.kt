package com.eli.revenge.ui.screens

import android.content.Intent
import android.os.PowerManager
import android.provider.Settings as AndroidSettings
import android.text.format.DateUtils
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.eli.revenge.service.RevengeService
import com.eli.revenge.ui.MainViewModel
import com.eli.revenge.ui.liquidCard

@Composable
fun ReceiverScreen(viewModel: MainViewModel) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsState()
    val isRunning by viewModel.isServiceRunning.collectAsState()
    val lastHeartbeat by viewModel.lastHeartbeatTime.collectAsState()
    val serviceError by viewModel.serviceError.collectAsState()

    var deviceNameInput by remember(settings.deviceName) { mutableStateOf(settings.deviceName) }

    // Primary account auth form state
    var authTab by remember { mutableIntStateOf(0) } // 0 = Sign In, 1 = Register
    var usernameInput by remember { mutableStateOf("") }
    var passwordInput by remember { mutableStateOf("") }
    var authError by remember { mutableStateOf<String?>(null) }
    var authLoading by remember { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                Text("Receiver Status", style = MaterialTheme.typography.headlineMedium)
                Text(
                    "Background tracking and command listener",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Service Status Card
        item {
            Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (isRunning) "ACTIVE" else "STOPPED",
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (isRunning) Color(0xFF00E676) else Color.Gray
                        )
                        Text(
                            if (isRunning) "Background service is running and reporting status."
                            else "Service is stopped. Turn on to allow remote location & actions.",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Switch(
                        checked = isRunning,
                        onCheckedChange = { running ->
                            val intent = Intent(context, RevengeService::class.java)
                            if (running) {
                                context.startForegroundService(intent)
                            } else {
                                context.stopService(intent)
                            }
                        }
                    )
                }

                if (lastHeartbeat > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Last Heartbeat: ${DateUtils.getRelativeTimeSpanString(lastHeartbeat)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }

                if (serviceError != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        "Service notice: $serviceError",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        }

        // Primary Account Card
        item {
            Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                Text("Primary Account", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))

                if (settings.isLoggedIn) {
                    Text(
                        "This device is registered to @${settings.primaryUsername}. Commands from @${settings.primaryUsername} will be received here.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    OutlinedButton(
                        onClick = { viewModel.logoutPrimary() },
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Logout, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Sign Out Primary Account")
                    }
                } else {
                    Text(
                        "Sign in or register an account to bind this phone as your receiver device.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(modifier = Modifier.height(10.dp))

                    TabRow(selectedTabIndex = authTab) {
                        Tab(
                            selected = authTab == 0,
                            onClick = { authTab = 0; authError = null },
                            text = { Text("Sign In") }
                        )
                        Tab(
                            selected = authTab == 1,
                            onClick = { authTab = 1; authError = null },
                            text = { Text("Register") }
                        )
                    }

                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = usernameInput,
                        onValueChange = { usernameInput = it },
                        label = { Text("Username") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )

                    Spacer(modifier = Modifier.height(8.dp))

                    OutlinedTextField(
                        value = passwordInput,
                        onValueChange = { passwordInput = it },
                        label = { Text("Password") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth()
                    )

                    if (authError != null) {
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            authError!!,
                            color = MaterialTheme.colorScheme.error,
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    Button(
                        onClick = {
                            authLoading = true
                            authError = null
                            val u = usernameInput.trim()
                            val p = passwordInput
                            if (authTab == 0) {
                                viewModel.loginPrimary(u, p) { ok, err ->
                                    authLoading = false
                                    if (!ok) authError = err ?: "Login failed"
                                }
                            } else {
                                viewModel.registerPrimary(u, p) { ok, err ->
                                    authLoading = false
                                    if (!ok) authError = err ?: "Registration failed"
                                }
                            }
                        },
                        enabled = !authLoading && usernameInput.isNotBlank() && passwordInput.isNotBlank(),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            if (authLoading) "Processing..."
                            else if (authTab == 0) "Sign In"
                            else "Create Account"
                        )
                    }
                }
            }
        }

        // Device Info & Configuration
        item {
            Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                Text("Device Identity", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = deviceNameInput,
                    onValueChange = { deviceNameInput = it },
                    label = { Text("Device Name (e.g. Eli's Pixel)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    "Device ID: ${settings.deviceId.ifBlank { "Auto-generated" }}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.Gray
                )

                Spacer(modifier = Modifier.height(10.dp))

                Button(
                    onClick = {
                        viewModel.updateSettings(
                            deviceName = deviceNameInput,
                            pollMs = settings.pollIntervalMs,
                            notifMs = settings.notificationFrequencyMs
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Save Device Name")
                }
            }
        }

        // Optimizations Card
        item {
            Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                Text("System Optimizations", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "To prevent Android from killing the receiver service when your phone is locked, exclude Revenge from battery optimizations.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(modifier = Modifier.height(12.dp))
                FilledTonalButton(
                    onClick = {
                        val pm = context.getSystemService(PowerManager::class.java)
                        if (pm != null && !pm.isIgnoringBatteryOptimizations(context.packageName)) {
                            val intent = Intent(AndroidSettings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                                data = "package:${context.packageName}".toUri()
                            }
                            context.startActivity(intent)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.BatteryAlert, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Disable Battery Optimization")
                }
            }
        }

        // Backend Information Card
        item {
            Column(modifier = Modifier.liquidCard().fillMaxWidth()) {
                Text("Connected Infrastructure", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    "Backend: https://wogongzuo.cloud.run/revenge/*\nOTA Server: https://ota-wogongzuo.cloud.run",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
