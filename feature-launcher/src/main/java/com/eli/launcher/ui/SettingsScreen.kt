package com.eli.launcher.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedCard
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.launcher.LauncherViewModel
import com.eli.launcher.R
import com.eli.launcher.data.IconShape
import com.eli.launcher.ui.shapes.getIconShape

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: LauncherViewModel,
    isDefaultLauncher: Boolean,
    isAccessibilityEnabled: Boolean,
    isNotificationAccessEnabled: Boolean,
    onBack: () -> Unit,
    onRequestDefault: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    val allApps by viewModel.allApps.collectAsState()
    val context = LocalContext.current

    var showChangePinDialog by remember { mutableStateOf(false) }
    var newPin by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        uri?.let {
            try {
                context.contentResolver.takePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            } catch (_: Exception) {
            }
            viewModel.savePickedWallpaper(it)
        }
    }

    if (showChangePinDialog) {
        AlertDialog(
            onDismissRequest = {
                showChangePinDialog = false
                newPin = ""
                pinError = null
            },
            title = { Text("Set Custom Unlock PIN") },
            text = {
                Column {
                    Text(
                        "Used as fallback to exit High Security Mode (4–8 digits).",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Spacer(Modifier.height(12.dp))
                    OutlinedTextField(
                        value = newPin,
                        onValueChange = { value ->
                            if (value.length <= 8 && value.all { it.isDigit() }) {
                                newPin = value
                                pinError = null
                            }
                        },
                        label = { Text("New PIN") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        isError = pinError != null,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    pinError?.let { err ->
                        Spacer(Modifier.height(4.dp))
                        Text(err, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                Button(onClick = {
                    if (newPin.length < 4) {
                        pinError = "PIN must be at least 4 digits"
                    } else {
                        viewModel.updateCustomPin(newPin)
                        showChangePinDialog = false
                        newPin = ""
                        pinError = null
                        Toast.makeText(context, "Custom PIN updated", Toast.LENGTH_SHORT).show()
                    }
                }) {
                    Text("Save")
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    showChangePinDialog = false
                    newPin = ""
                    pinError = null
                }) {
                    Text("Cancel")
                }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Launcher Settings") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            painter = painterResource(R.drawable.ic_arrow_back),
                            contentDescription = "Back"
                        )
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(16.dp)
        ) {
            if (!isDefaultLauncher) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text("System Default", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("Ensure this app is your home screen for the best experience.")
                        Spacer(Modifier.height(16.dp))
                        Button(
                            onClick = onRequestDefault,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Text("Set as Default Launcher")
                        }
                    }
                }
                Spacer(Modifier.height(24.dp))
            }

            Text("Permissions & Services", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(Modifier.padding(16.dp)) {
                    ServiceStatusRow(
                        title = "Accessibility Service",
                        subtitle = "Double-tap to sleep & High Security Mode",
                        isEnabled = isAccessibilityEnabled,
                        onConfigure = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, "Unable to open Accessibility Settings", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    HorizontalDivider(Modifier.padding(vertical = 12.dp))
                    ServiceStatusRow(
                        title = "Notification Access",
                        subtitle = "Show unread notification badges on app icons",
                        isEnabled = isNotificationAccessEnabled,
                        onConfigure = {
                            try {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            } catch (_: ActivityNotFoundException) {
                                Toast.makeText(context, "Unable to open Notification Access Settings", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                }
            }

            Spacer(Modifier.height(24.dp))

            // High Security Mode
            Text("Security", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(24.dp)
            ) {
                Column(Modifier.padding(16.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("High Security Mode", fontWeight = FontWeight.Medium)
                            Text(
                                "Locks home screen to allowed apps only",
                                fontSize = 12.sp,
                                color = Color.Gray
                            )
                        }
                        Switch(
                            checked = settings.isHighSecurityMode,
                            onCheckedChange = { enabled ->
                                if (enabled && !isAccessibilityEnabled) {
                                    Toast.makeText(
                                        context,
                                        "Enable Accessibility Service to block other apps",
                                        Toast.LENGTH_LONG
                                    ).show()
                                }
                                viewModel.setHighSecurityMode(enabled)
                            }
                        )
                    }

                    Spacer(Modifier.height(12.dp))
                    OutlinedButton(
                        onClick = { showChangePinDialog = true },
                        shape = RoundedCornerShape(24.dp)
                    ) {
                        Text("Change Custom Unlock PIN")
                    }

                    if (settings.isHighSecurityMode) {
                        Spacer(Modifier.height(16.dp))
                        Text("Allowed Apps (Max 5)", style = MaterialTheme.typography.labelLarge)
                        Spacer(Modifier.height(8.dp))

                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(
                                items = allApps,
                                key = { "hs_chip_${it.uniqueKey}" }
                            ) { app ->
                                val isSelected = settings.highSecurityApps.contains(app.appId) ||
                                    settings.highSecurityApps.contains(app.packageName)
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        val current = settings.highSecurityApps.toMutableList()
                                        if (isSelected) {
                                            current.removeAll { it == app.appId || it == app.packageName }
                                        } else if (current.size < 5) {
                                            current.add(app.appId)
                                        }
                                        viewModel.updateHighSecurityApps(current)
                                    },
                                    label = { Text(app.label) }
                                )
                            }
                        }

                        Spacer(Modifier.height(16.dp))
                        Text("Wake Events (Last 10)", style = MaterialTheme.typography.labelLarge)
                        if (settings.wakeEvents.isEmpty()) {
                            Text("No wake events recorded yet", fontSize = 14.sp, color = Color.Gray)
                        } else {
                            settings.wakeEvents.take(10).forEach { wake ->
                                Text(wake, fontSize = 14.sp, color = Color.Gray)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // Icon Shapes
            Text("Icon Shape", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(16.dp),
                contentPadding = PaddingValues(horizontal = 4.dp)
            ) {
                items(IconShape.entries) { shape ->
                    val isSelected = settings.iconShape == shape
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .background(
                                if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else Color.Transparent
                            )
                            .clickable { viewModel.updateIconShape(shape) },
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(getIconShape(shape))
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.outline
                                )
                        )
                    }
                }
            }

            Spacer(Modifier.height(24.dp))

            // Wallpaper
            Text("Wallpaper", fontWeight = FontWeight.Bold, fontSize = 18.sp)
            Spacer(Modifier.height(12.dp))
            OutlinedCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { photoPickerLauncher.launch(arrayOf("image/*")) },
                shape = RoundedCornerShape(24.dp)
            ) {
                Row(
                    Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        painter = painterResource(R.drawable.ic_image),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(16.dp))
                    Column {
                        Text("Custom Wallpaper", fontWeight = FontWeight.Medium)
                        Text("Pick an image from your library", fontSize = 12.sp, color = Color.Gray)
                    }
                }
            }

            if (settings.wallpaperUri != null) {
                Spacer(Modifier.height(8.dp))
                TextButton(onClick = { viewModel.updateWallpaper(null) }) {
                    Text("Reset to Theme Background", color = Color.Red)
                }
            }
        }
    }
}

@Composable
private fun ServiceStatusRow(
    title: String,
    subtitle: String,
    isEnabled: Boolean,
    onConfigure: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, fontWeight = FontWeight.Medium)
            Text(subtitle, fontSize = 12.sp, color = Color.Gray)
            Text(
                text = if (isEnabled) "Enabled" else "Not enabled",
                fontSize = 12.sp,
                color = if (isEnabled) Color(0xFF4CAF50) else MaterialTheme.colorScheme.error,
                fontWeight = FontWeight.Medium
            )
        }
        Spacer(Modifier.width(12.dp))
        OutlinedButton(
            onClick = onConfigure,
            shape = RoundedCornerShape(24.dp)
        ) {
            Text(if (isEnabled) "Manage" else "Enable")
        }
    }
}
