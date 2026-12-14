package com.eli.che1.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.TextField
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.eli.che1.CarSuiteUiState
import com.eli.che1.permissions.Che1GroupPermissionStatus
import com.eli.che1.permissions.Che1Permissions
import com.eli.che1.permissions.Che1PermissionsState
import com.eli.che1.shared.CarSuiteFormatters
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun ParkingTab(
    uiState: CarSuiteUiState,
    permissionsState: Che1PermissionsState,
    hasCameraHardware: Boolean,
    onRequestLocationPermission: () -> Unit,
    onRequestCameraPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onSaveWithGps: (floorOrZone: String, note: String) -> Unit,
    onSaveManual: (floorOrZone: String, note: String, lat: String, lng: String) -> Unit,
    onTakePhoto: () -> Unit,
    onRemovePhoto: () -> Unit,
    onClearSpot: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val spot = uiState.persistedState.parkingSpot

    var floorInput by rememberSaveable { mutableStateOf(spot?.floorOrZone.orEmpty()) }
    var noteInput by rememberSaveable { mutableStateOf(spot?.note.orEmpty()) }
    var latInput by rememberSaveable { mutableStateOf("") }
    var lngInput by rememberSaveable { mutableStateOf("") }
    var showManualEntry by rememberSaveable { mutableStateOf(false) }
    var showFullPhoto by remember { mutableStateOf(false) }

    var nowMs by remember(spot?.savedAtEpochMs) { mutableLongStateOf(System.currentTimeMillis()) }
    LaunchedEffect(spot?.savedAtEpochMs) {
        if (spot != null) {
            while (true) {
                nowMs = System.currentTimeMillis()
                delay(1_000L)
            }
        }
    }

    if (showFullPhoto && spot?.photoPath != null) {
        AlertDialog(
            onDismissRequest = { showFullPhoto = false },
            title = { Text("Parked Car Photo") },
            text = {
                AsyncImage(
                    model = File(spot.photoPath!!),
                    contentDescription = "Full parking photo",
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(320.dp)
                        .clip(RoundedCornerShape(12.dp)),
                    contentScale = ContentScale.Fit
                )
            },
            confirmButton = {
                TextButton(onClick = { showFullPhoto = false }) {
                    Text("Close")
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
            text = "Parking Spot",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold
        )

        // Active Spot Card
        if (spot != null) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag(Che1TestTags.PARKING_ACTIVE_CARD),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer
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
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(Icons.Default.DirectionsCar, contentDescription = null)
                            Text(
                                text = spot.floorOrZone.ifBlank { "Active Parking Spot" },
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.primary
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Default.Timer,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = spot.formatElapsed(nowMs),
                                    color = MaterialTheme.colorScheme.onPrimary,
                                    style = MaterialTheme.typography.labelLarge,
                                    modifier = Modifier.testTag(Che1TestTags.PARKING_TIMER_TEXT)
                                )
                            }
                        }
                    }

                    if (spot.hasValidCoordinates) {
                        Text(
                            text = CarSuiteFormatters.formatCoordinates(spot.latitude, spot.longitude) +
                                (spot.accuracyMeters?.let { acc -> " (±${acc.toInt()}m)" } ?: ""),
                            style = MaterialTheme.typography.bodyMedium
                        )
                    } else {
                        Text(
                            text = "Floor/note spot (no GPS coordinates)",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }

                    if (spot.note.isNotBlank()) {
                        Text(
                            text = "Note: ${spot.note}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }

                    val photoFile = spot.photoPath?.let(::File)?.takeIf { it.exists() && it.length() > 0L }
                    if (photoFile != null) {
                        AsyncImage(
                            model = photoFile,
                            contentDescription = "Parking spot photo",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(160.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { showFullPhoto = true },
                            contentScale = ContentScale.Crop
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (spot.hasValidCoordinates) {
                            Button(
                                onClick = {
                                    openInMapsWithFallback(
                                        context = context,
                                        latitude = spot.latitude,
                                        longitude = spot.longitude,
                                        label = spot.floorOrZone.ifBlank { "Parked Car" },
                                        onFeedback = onShowMessage
                                    )
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag(Che1TestTags.PARKING_OPEN_MAPS_BTN)
                            ) {
                                Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Maps")
                            }
                        }
                        if (photoFile != null) {
                            OutlinedButton(
                                onClick = onRemovePhoto,
                                modifier = Modifier.testTag(Che1TestTags.PARKING_REMOVE_PHOTO_BTN)
                            ) {
                                Text("Remove Photo")
                            }
                        }
                        OutlinedButton(
                            onClick = onClearSpot,
                            modifier = Modifier.testTag(Che1TestTags.PARKING_CLEAR_BTN)
                        ) {
                            Icon(Icons.Default.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear")
                        }
                    }
                }
            }
        } else {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = "No spot saved",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Save where you parked to start the timer.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Permission / Location-off banners
        if (!permissionsState.locationGranted) {
            PermissionActionCard(
                title = when (permissionsState.locationStatus) {
                    Che1GroupPermissionStatus.HUB_DENIED -> "Location denied in Stuff"
                    Che1GroupPermissionStatus.OS_PERMANENTLY_DENIED -> "Location permanently denied in Settings"
                    else -> "Location needed"
                },
                body = "Needed for GPS. You can save manually instead.",
                primaryLabel = if (permissionsState.locationStatus == Che1GroupPermissionStatus.OS_PERMANENTLY_DENIED) {
                    "App Settings"
                } else {
                    "Grant Location"
                },
                onPrimaryClick = {
                    if (permissionsState.locationStatus == Che1GroupPermissionStatus.OS_PERMANENTLY_DENIED) {
                        Che1Permissions.openAppSettings(context)
                    } else {
                        onRequestLocationPermission()
                    }
                }
            )
        }

        if (uiState.locationBannerError != null) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = uiState.locationBannerError,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall
                    )
                    if (uiState.locationServicesOff) {
                        OutlinedButton(onClick = { Che1Permissions.openLocationSettings(context) }) {
                            Text("Open Location Settings")
                        }
                    }
                }
            }
        }

        // Input fields + Actions
        Column(
            modifier = Modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
                val fieldColors = TextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    focusedIndicatorColor = Color.Transparent,
                    unfocusedIndicatorColor = Color.Transparent
                )
                TextField(
                    value = floorInput,
                    onValueChange = { floorInput = it },
                    label = { Text("Floor / Zone / Bay") },
                    placeholder = { Text("B2 · Pillar 14") },
                    singleLine = true,
                    shape = RoundedCornerShape(20.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(Che1TestTags.PARKING_FLOOR_INPUT)
                )

                TextField(
                    value = noteInput,
                    onValueChange = { noteInput = it },
                    label = { Text("Notes") },
                    placeholder = { Text("Near north elevator") },
                    maxLines = 2,
                    shape = RoundedCornerShape(20.dp),
                    colors = fieldColors,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag(Che1TestTags.PARKING_NOTE_INPUT)
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = { onSaveWithGps(floorInput, noteInput) },
                        enabled = !uiState.isFetchingLocation,
                        modifier = Modifier
                            .weight(1f)
                            .testTag(Che1TestTags.PARKING_SAVE_GPS_BTN)
                    ) {
                        if (uiState.isFetchingLocation) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(Icons.Default.MyLocation, contentDescription = null, modifier = Modifier.size(18.dp))
                        }
                        Spacer(Modifier.width(6.dp))
                        Text(if (uiState.isFetchingLocation) "Locating..." else "Save GPS Spot")
                    }

                    OutlinedButton(
                        onClick = {
                            if (!hasCameraHardware) {
                                onShowMessage("No camera hardware available on this device")
                            } else if (!permissionsState.cameraGranted) {
                                if (permissionsState.cameraStatus == Che1GroupPermissionStatus.OS_PERMANENTLY_DENIED) {
                                    Che1Permissions.openAppSettings(context)
                                } else {
                                    onRequestCameraPermission()
                                }
                            } else {
                                onTakePhoto()
                            }
                        },
                        modifier = Modifier.testTag(Che1TestTags.PARKING_TAKE_PHOTO_BTN)
                    ) {
                        Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Photo")
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(
                        onClick = { showManualEntry = !showManualEntry },
                        modifier = Modifier.testTag(Che1TestTags.PARKING_MANUAL_TOGGLE)
                    ) {
                        Icon(Icons.Default.LocationOn, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (showManualEntry) "Hide Manual Entry" else "Manual / Underground Save")
                    }

                    if (!permissionsState.notificationsGranted) {
                        TextButton(onClick = onRequestNotificationPermission) {
                            Icon(Icons.Default.Notifications, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Alerts")
                        }
                    }
                }

                if (showManualEntry) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedTextField(
                            value = latInput,
                            onValueChange = { latInput = it },
                            label = { Text("Lat (optional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(Che1TestTags.PARKING_LAT_INPUT)
                        )
                        OutlinedTextField(
                            value = lngInput,
                            onValueChange = { lngInput = it },
                            label = { Text("Lng (optional)") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                            singleLine = true,
                            modifier = Modifier
                                .weight(1f)
                                .testTag(Che1TestTags.PARKING_LNG_INPUT)
                        )
                    }
                    OutlinedButton(
                        onClick = { onSaveManual(floorInput, noteInput, latInput, lngInput) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(Che1TestTags.PARKING_SAVE_MANUAL_BTN)
                    ) {
                        Text("Save Manual Spot")
                    }
                }
            }
    }
}

@Composable
internal fun PermissionActionCard(
    title: String,
    body: String,
    primaryLabel: String,
    onPrimaryClick: () -> Unit
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f).padding(end = 8.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                Text(body, style = MaterialTheme.typography.bodySmall)
            }
            Button(onClick = onPrimaryClick) {
                Text(primaryLabel)
            }
        }
    }
}

private fun openInMapsWithFallback(
    context: Context,
    latitude: Double,
    longitude: Double,
    label: String,
    onFeedback: (String) -> Unit
) {
    val encodedLabel = Uri.encode(label)
    val geoUri = Uri.parse("geo:$latitude,$longitude?q=$latitude,$longitude($encodedLabel)")
    val intent = Intent(Intent.ACTION_VIEW, geoUri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    val launched = runCatching {
        context.startActivity(intent)
        true
    }.getOrDefault(false)

    if (!launched) {
        val clipboard = context.getSystemService(ClipboardManager::class.java)
        val coords = "$latitude, $longitude"
        clipboard?.setPrimaryClip(ClipData.newPlainText("Parking Coordinates", coords))
        onFeedback("No Maps app installed; copied coordinates ($coords)")
    }
}
