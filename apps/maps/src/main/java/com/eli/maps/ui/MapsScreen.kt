package com.eli.maps.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Looper
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import com.eli.maps.MapPlace
import com.eli.maps.MapRoute
import com.eli.maps.MapsClient
import com.eli.maps.MapsNavigationService
import com.eli.maps.NavigationStateHolder
import com.eli.maps.TravelMode
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSearchSpec
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.stuffHeaderHeight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline

private const val SearchDebounceMs = 450L

@Composable
internal fun MapsScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val accent = MaterialTheme.colorScheme.primary
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var query by remember { mutableStateOf("") }
    var searchState by remember { mutableStateOf<PlaceSearchState>(PlaceSearchState.Idle) }
    var searchAttempt by remember { mutableIntStateOf(0) }
    var selectedPlace by remember { mutableStateOf<MapPlace?>(null) }
    var activeRoute by remember { mutableStateOf<MapRoute?>(null) }
    var travelMode by remember { mutableStateOf(TravelMode.DRIVE) }
    var showOfflineDialog by remember { mutableStateOf(false) }
    var locationDenied by remember { mutableStateOf(false) }

    val isNavigating by NavigationStateHolder.isNavigating.collectAsState()
    val activeStep by NavigationStateHolder.activeStep.collectAsState()

    fun lastKnownPoint(): GeoPoint? {
        if (!hasFineLocation(context)) return null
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
        if (!hasFineLocation(context)) return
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
        if (granted.values.any { it }) {
            locationDenied = false
            centerOnDevice(mapViewRef)
        } else {
            locationDenied = true
        }
    }

    LaunchedEffect(Unit) {
        delay(500)
        if (hasFineLocation(context)) {
            centerOnDevice(mapViewRef)
        } else {
            locPermLauncher.launch(
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION)
            )
        }
    }

    LaunchedEffect(query, searchAttempt) {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            searchState = PlaceSearchState.Idle
            return@LaunchedEffect
        }
        searchState = PlaceSearchState.Searching
        delay(SearchDebounceMs)
        searchState = try {
            val places = MapsClient.search(trimmed)
            if (places.isEmpty()) PlaceSearchState.Empty else PlaceSearchState.Results(places)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            PlaceSearchState.Failed(offline = !isOnline(context))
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

    fun renderMapOverlays(mv: MapView, place: MapPlace?, route: MapRoute?, routeColor: Color) {
        mv.overlays.clear()
        if (route != null) {
            val poly = Polyline().apply {
                setPoints(route.points)
                outlinePaint.color = routeColor.toArgb()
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
                    renderMapOverlays(mv, place, r, accent)
                    mv.controller.animateTo(to)
                }
            } else {
                Toast.makeText(context, "Could not calculate route", Toast.LENGTH_SHORT).show()
            }
        }
    }

    fun selectPlace(place: MapPlace) {
        selectedPlace = place
        activeRoute = null
        query = ""
        focusManager.clearFocus()
        mapViewRef?.let { mv ->
            val pt = GeoPoint(place.lat, place.lon)
            mv.controller.setZoom(15.0)
            mv.controller.animateTo(pt)
            renderMapOverlays(mv, place, null, accent)
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
                val step = activeStep
                val showBanner = isNavigating && step != null

                StuffMiniAppHeader(
                    title = "Maps",
                    modifier = Modifier.align(Alignment.TopCenter),
                    search = StuffSearchSpec(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "Search places"
                    ),
                    actions = {
                        StuffGlassIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = "Offline maps",
                            onClick = { showOfflineDialog = true }
                        )
                    }
                )

                if (showBanner || locationDenied || query.isNotBlank()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .padding(
                                top = topInset + stuffHeaderHeight(hasSearch = true) + StuffSpace.gap,
                                start = StuffSpace.gutter,
                                end = StuffSpace.gutter
                            ),
                        verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
                    ) {
                        if (showBanner) {
                            NavigationBanner(
                                instruction = step.instruction,
                                onStop = {
                                    context.startService(
                                        Intent(context, MapsNavigationService::class.java)
                                            .setAction(MapsNavigationService.ACTION_STOP)
                                    )
                                }
                            )
                        }
                        if (locationDenied) {
                            StuffStateView(
                                state = StuffScreenState.Denied(
                                    message = "Location is off. Allow it to center the map on you.",
                                    onGrant = {
                                        locPermLauncher.launch(
                                            arrayOf(
                                                Manifest.permission.ACCESS_FINE_LOCATION,
                                                Manifest.permission.ACCESS_COARSE_LOCATION
                                            )
                                        )
                                    },
                                    onNotNow = { locationDenied = false }
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                compact = true
                            )
                        }
                        if (query.isNotBlank()) {
                            PlaceSearchPanel(
                                state = searchState,
                                query = query.trim(),
                                onPlaceClick = ::selectPlace,
                                onRetry = { searchAttempt++ }
                            )
                        }
                    }
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(StuffSpace.gutter),
                    verticalArrangement = Arrangement.spacedBy(StuffSpace.gap),
                    horizontalAlignment = Alignment.End
                ) {
                    StuffGlassIconButton(
                        icon = Icons.Rounded.MyLocation,
                        contentDescription = "My location",
                        onClick = {
                            if (!hasFineLocation(context)) {
                                locPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            } else {
                                val pt = currentLocationOrCenter()
                                mapViewRef?.controller?.setZoom(16.0)
                                mapViewRef?.controller?.animateTo(pt)
                            }
                        }
                    )

                    selectedPlace?.let { place ->
                        SelectedPlaceCard(
                            place = place,
                            route = activeRoute,
                            travelMode = travelMode,
                            onTravelModeChange = { mode ->
                                travelMode = mode
                                if (activeRoute != null) buildRouteTo(place, mode)
                            },
                            onDirections = { buildRouteTo(place) },
                            onStartNavigation = {
                                activeRoute?.let { r ->
                                    NavigationStateHolder.currentSteps = r.steps
                                    ContextCompat.startForegroundService(
                                        context,
                                        Intent(context, MapsNavigationService::class.java)
                                    )
                                }
                            }
                        )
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
        OfflineMapsDialog(
            mapView = mapViewRef,
            onDismiss = { showOfflineDialog = false }
        )
    }
}

private fun hasFineLocation(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

private fun isOnline(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(false)