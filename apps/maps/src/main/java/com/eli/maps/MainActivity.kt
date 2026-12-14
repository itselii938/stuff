package com.eli.maps

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.preference.PreferenceManager
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Directions
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Navigation
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassPillButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffThemeRoot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.config.Configuration
import org.osmdroid.tileprovider.cachemanager.CacheManager
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import kotlin.math.roundToInt

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        Configuration.getInstance().load(applicationContext, PreferenceManager.getDefaultSharedPreferences(applicationContext))
        Configuration.getInstance().userAgentValue = "StuffSuperApp/1.6"
        setContent {
            StuffThemeRoot {
                MapsScreen()
            }
        }
    }
}

@Composable
private fun MapsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<MapPlace>>(emptyList()) }
    var selectedPlace by remember { mutableStateOf<MapPlace?>(null) }
    var activeRoute by remember { mutableStateOf<MapRoute?>(null) }
    var travelMode by remember { mutableStateOf(TravelMode.DRIVE) }
    var showOfflineDialog by remember { mutableStateOf(false) }

    val isNavigating by NavigationStateHolder.isNavigating.collectAsState()
    val activeStep by NavigationStateHolder.activeStep.collectAsState()


    fun lastKnownPoint(): GeoPoint? {
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) return null
        val lm = context.getSystemService(LocationManager::class.java)
        val loc = lm.getLastKnownLocation(LocationManager.GPS_PROVIDER)
            ?: lm.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)
        return loc?.let { GeoPoint(it.latitude, it.longitude) }
    }

    fun currentLocationOrCenter(): GeoPoint =
        lastKnownPoint()
            ?: (mapViewRef?.mapCenter as? GeoPoint)
            ?: GeoPoint(-36.8485, 174.7633)

    /** Pulls one fresh fix on open so the map starts where the phone is, not where it last was. */
    fun centerOnDevice(mv: MapView?) {
        val target = mv ?: return
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (!hasFine) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val provider = when {
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        } ?: return
        lastKnownPoint()?.let { target.controller.setCenter(it) }
        runCatching {
            lm.requestSingleUpdate(
                provider,
                object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        target.controller.animateTo(GeoPoint(location.latitude, location.longitude))
                        android.util.Log.i("StuffMaps", "centered on ${location.latitude},${location.longitude}")
                    }
                },
                Looper.getMainLooper()
            )
        }
    }

    val locPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) centerOnDevice(mapViewRef)
    }

    LaunchedEffect(Unit) {
        delay(500)
        val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        if (hasFine) {
            centerOnDevice(mapViewRef)
        } else {
            locPermLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    // Tiles come from the cache when there is no network, so the map keeps its last shape
    // instead of turning into a grey grid.
    DisposableEffect(Unit) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mapViewRef?.setUseDataConnection(true)
            }

            override fun onLost(network: Network) {
                mapViewRef?.setUseDataConnection(cm?.activeNetwork != null)
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(callback) }
        onDispose { runCatching { cm?.unregisterNetworkCallback(callback) } }
    }

    fun renderMapOverlays(mv: MapView, place: MapPlace?, route: MapRoute?) {
        mv.overlays.clear()
        if (route != null) {
            val poly = Polyline().apply {
                setPoints(route.points)
                outlinePaint.color = AndroidColor.parseColor("#0A84FF")
                outlinePaint.strokeWidth = 12f
            }
            mv.overlays.add(poly)
        }
        if (place != null) {
            val marker = Marker(mv).apply {
                position = GeoPoint(place.lat, place.lon)
                title = place.displayName
            }
            mv.overlays.add(marker)
        }
        mv.invalidate()
    }

    fun buildRouteTo(place: MapPlace, mode: TravelMode = travelMode) {
        scope.launch {
            val from = currentLocationOrCenter()
            val to = GeoPoint(place.lat, place.lon)
            val r = MapsClient.route(from, to, mode)
            if (r != null) {
                activeRoute = r
                mapViewRef?.let { mv ->
                    renderMapOverlays(mv, place, r)
                    mv.controller.animateTo(to)
                }
            } else {
                Toast.makeText(context, "Could not calculate route", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(top = 44.dp, start = 16.dp, end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isNavigating && activeStep != null) {
                        StuffLiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Rounded.Navigation, null, tint = MaterialTheme.colorScheme.primary)
                                Spacer(Modifier.size(10.dp))
                                Text(
                                    activeStep!!.instruction,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.weight(1f)
                                )
                                StuffGlassIconButton(
                                    icon = Icons.Rounded.Close,
                                    contentDescription = "Stop navigation",
                                    onClick = {
                                        context.startService(
                                            Intent(context, MapsNavigationService::class.java)
                                                .setAction(MapsNavigationService.ACTION_STOP)
                                        )
                                    }
                                )
                            }
                        }
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StuffFloatingSearchBar(
                                query = query,
                                onQueryChange = { query = it },
                                placeholder = "Search places (OSM)…",
                                modifier = Modifier.weight(1f),
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                                keyboardActions = KeyboardActions(onSearch = {
                                    scope.launch { results = MapsClient.search(query) }
                                })
                            )
                            StuffGlassIconButton(
                                icon = Icons.Rounded.Download,
                                contentDescription = "Offline Maps",
                                onClick = { showOfflineDialog = true }
                            )
                        }
                    }

                    if (results.isNotEmpty()) {
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.94f))
                        ) {
                            LazyColumn(modifier = Modifier.height(220.dp)) {
                                items(results) { place ->
                                    Text(
                                        place.displayName,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                        style = MaterialTheme.typography.bodyMedium,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable {
                                                selectedPlace = place
                                                results = emptyList()
                                                activeRoute = null
                                                mapViewRef?.let { mv ->
                                                    val pt = GeoPoint(place.lat, place.lon)
                                                    mv.controller.setZoom(15.0)
                                                    mv.controller.animateTo(pt)
                                                    renderMapOverlays(mv, place, null)
                                                }
                                            }
                                            .padding(horizontal = 14.dp, vertical = 10.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalAlignment = Alignment.End
                ) {
                    StuffGlassIconButton(
                        icon = Icons.Rounded.MyLocation,
                        contentDescription = "My Location",
                        onClick = {
                            val hasFine = ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
                            if (!hasFine) {
                                locPermLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                            } else {
                                val pt = currentLocationOrCenter()
                                mapViewRef?.controller?.setZoom(16.0)
                                mapViewRef?.controller?.animateTo(pt)
                            }
                        }
                    )

                    selectedPlace?.let { place ->
                        StuffLiquidGlassSurface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(24.dp)
                        ) {
                            Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(
                                    place.displayName,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                                StuffFloatingPillRow {
                                    TravelMode.entries.forEach { m ->
                                        StuffGlassSegmentTab(
                                            label = m.label,
                                            selected = travelMode == m,
                                            onClick = {
                                                travelMode = m
                                                if (activeRoute != null) buildRouteTo(place, m)
                                            }
                                        )
                                    }
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    val r = activeRoute
                                    if (r != null) {
                                        val km = (r.distanceMeters / 100.0).roundToInt() / 10.0
                                        val min = (r.durationSeconds / 60.0).roundToInt().coerceAtLeast(1)
                                        Text("$km km • $min min", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                                        StuffGlassPillButton(
                                            label = "Start Nav",
                                            leadingIcon = Icons.Rounded.Navigation,
                                            onClick = {
                                                NavigationStateHolder.currentSteps = r.steps
                                                ContextCompat.startForegroundService(
                                                    context,
                                                    Intent(context, MapsNavigationService::class.java)
                                                )
                                            }
                                        )
                                    } else {
                                        Text("${place.lat.toString().take(7)}, ${place.lon.toString().take(7)}", style = MaterialTheme.typography.bodySmall)
                                        StuffGlassPillButton(
                                            label = "Directions",
                                            leadingIcon = Icons.Rounded.Directions,
                                            onClick = { buildRouteTo(place) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        ) { sourceModifier ->
            AndroidView(
                modifier = sourceModifier.fillMaxSize(),
                factory = { ctx ->
                    MapView(ctx).apply {
                        setTileSource(TileSourceFactory.MAPNIK)
                        setMultiTouchControls(true)
                        controller.setZoom(13.0)
                        controller.setCenter(lastKnownPoint() ?: GeoPoint(-36.8485, 174.7633))
                        setUseDataConnection(context.getSystemService(ConnectivityManager::class.java)?.activeNetwork != null)
                        mapViewRef = this
                    }
                }
            )
        }
    }

    if (showOfflineDialog) {
        val mv = mapViewRef
        val bbox = mv?.boundingBox
        val cm = remember(mv) { mv?.let { runCatching { CacheManager(it) }.getOrNull() } }
        val chosenZoomMax = remember(bbox, cm) {
            if (bbox == null || cm == null) 14
            else {
                var zMax = 15
                while (zMax > 11 && cm.possibleTilesInArea(bbox, 11, zMax) > 1200) {
                    zMax--
                }
                zMax
            }
        }
        val tileEstimate = remember(bbox, cm, chosenZoomMax) {
            if (bbox == null || cm == null) 0 else cm.possibleTilesInArea(bbox, 11, chosenZoomMax)
        }

        AlertDialog(
            onDismissRequest = { showOfflineDialog = false },
            title = { Text("Offline Map Area") },
            text = {
                Text(
                    "Download OpenStreetMap tiles for the visible region (zoom 11–$chosenZoomMax, ~$tileEstimate tiles) for offline use?"
                )
            },
            confirmButton = {
                Button(onClick = {
                    showOfflineDialog = false
                    if (mv == null || bbox == null || cm == null) return@Button
                    val mainHandler = Handler(Looper.getMainLooper())
                    fun showToast(msg: String) {
                        mainHandler.post { Toast.makeText(context, msg, Toast.LENGTH_SHORT).show() }
                    }
                    runCatching {
                        cm.downloadAreaAsync(context, bbox, 11, chosenZoomMax, object : CacheManager.CacheManagerCallback {
                            override fun onTaskComplete() {
                                showToast("Offline tiles downloaded ($tileEstimate tiles)!")
                            }
                            override fun updateProgress(progress: Int, currentZoomLevel: Int, zoomMin: Int, zoomMax: Int) {}
                            override fun downloadStarted() {
                                showToast("Downloading ~$tileEstimate offline tiles…")
                            }
                            override fun setPossibleTilesInArea(total: Int) {}
                            override fun onTaskFailed(errors: Int) {
                                showToast("Tile download finished with $errors errors")
                            }
                        })
                    }.onFailure { err ->
                        showToast("Offline download failed: ${err.message}")
                    }
                }) { Text("Download Area") }
            },
            dismissButton = { TextButton(onClick = { showOfflineDialog = false }) { Text("Cancel") } }
        )
    }
}
