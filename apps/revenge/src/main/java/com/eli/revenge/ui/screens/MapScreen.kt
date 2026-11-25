package com.eli.revenge.ui.screens

import android.os.Bundle
import android.text.format.DateUtils
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.eli.revenge.data.RevengeDevice
import com.eli.revenge.ui.MainViewModel
import org.maplibre.android.MapLibre
import org.maplibre.android.annotations.MarkerOptions
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.geometry.LatLngBounds
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapView

@Composable
fun MapScreen(viewModel: MainViewModel) {
    val session by viewModel.currentSession.collectAsState()
    val devicesMap by viewModel.devices.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    remember { MapLibre.getInstance(context) }
    val mapView = remember { MapView(context) }
    var mapLibreInstance by remember { mutableStateOf<MapLibreMap?>(null) }

    val devicesList = remember(devicesMap) { devicesMap.values.toList() }
    val validLocations = remember(devicesList) {
        devicesList.filter { dev ->
            val loc = dev.location
            loc != null && (loc.lat != 0.0 || loc.lng != 0.0) &&
                    (loc.lat >= -90.0 && loc.lat <= 90.0) &&
                    (loc.lng >= -180.0 && loc.lng <= 180.0)
        }
    }

    DisposableEffect(lifecycleOwner, mapView) {
        mapView.onCreate(Bundle())
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) {
            mapView.onStart()
        }
        if (lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) {
            mapView.onResume()
        }
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> mapView.onStart()
                Lifecycle.Event.ON_RESUME -> mapView.onResume()
                Lifecycle.Event.ON_PAUSE -> mapView.onPause()
                Lifecycle.Event.ON_STOP -> mapView.onStop()
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            runCatching { mapView.onPause() }
            runCatching { mapView.onStop() }
            runCatching { mapView.onDestroy() }
        }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { mapView },
            update = { view ->
                view.getMapAsync { map ->
                    mapLibreInstance = map
                    if (map.style == null) {
                        map.setStyle("https://demotiles.maplibre.org/style.json") {
                            updateMapMarkersAndCamera(map, validLocations, settings.deviceId, firstLoad = true)
                        }
                    } else {
                        updateMapMarkersAndCamera(map, validLocations, settings.deviceId, firstLoad = false)
                    }
                }
            }
        )

        // Center Button overlay
        FloatingActionButton(
            onClick = {
                mapLibreInstance?.let { map ->
                    focusOnDevices(map, validLocations)
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(24.dp)
        ) {
            Icon(Icons.Default.MyLocation, contentDescription = "Focus Devices")
        }

        // Overlay status banner if no valid GPS fixes yet
        if (!session.isLoggedIn) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(16.dp)
            ) {
                Text(
                    "Sign in on the Receiver or Temp Sign In to view devices on map.",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        } else if (validLocations.isEmpty()) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .padding(16.dp)
            ) {
                Text(
                    "No location fixes reported yet for @${session.username}'s devices. Ensure location permissions are granted on receiver devices.",
                    modifier = Modifier.padding(12.dp),
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}

private fun updateMapMarkersAndCamera(
    map: MapLibreMap,
    devices: List<RevengeDevice>,
    localDeviceId: String,
    firstLoad: Boolean
) {
    map.clear()
    devices.forEach { dev ->
        val loc = dev.location ?: return@forEach
        val isLocal = dev.id == localDeviceId
        val title = if (isLocal) "You (${dev.name})" else dev.name
        val timeStr = if (loc.timestamp > 0) DateUtils.getRelativeTimeSpanString(loc.timestamp).toString() else "Unknown"
        val batteryStr = dev.battery?.let { " • Battery: ${it.level}%" } ?: ""
        val snippet = "Status: ${if (dev.isOnline) "Online" else "Offline"}$batteryStr\nUpdated: $timeStr"

        map.addMarker(
            MarkerOptions()
                .position(LatLng(loc.lat, loc.lng))
                .title(title)
                .snippet(snippet)
        )
    }

    if (firstLoad && devices.isNotEmpty()) {
        focusOnDevices(map, devices)
    }
}

private fun focusOnDevices(map: MapLibreMap, devices: List<RevengeDevice>) {
    if (devices.isEmpty()) return

    if (devices.size == 1) {
        val loc = devices.first().location ?: return
        val pos = CameraPosition.Builder()
            .target(LatLng(loc.lat, loc.lng))
            .zoom(15.0)
            .build()
        map.animateCamera(CameraUpdateFactory.newCameraPosition(pos))
    } else {
        val boundsBuilder = LatLngBounds.Builder()
        devices.forEach { dev ->
            dev.location?.let {
                boundsBuilder.include(LatLng(it.lat, it.lng))
            }
        }
        try {
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(boundsBuilder.build(), 120))
        } catch (_: Exception) {}
    }
}
