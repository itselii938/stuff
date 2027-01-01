package com.eli.maps.ui

import android.Manifest
import android.annotation.SuppressLint
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Build
import android.os.Handler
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
import androidx.compose.material.icons.rounded.Bookmarks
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.eli.maps.MapPlace
import com.eli.maps.MapRoute
import com.eli.maps.MapsClient
import com.eli.maps.MapsNavigationService
import com.eli.maps.MapsStorage
import com.eli.maps.MapsStoreSnapshot
import com.eli.maps.NavigationStateHolder
import com.eli.maps.TravelMode
import com.eli.maps.domain.MapsLogic
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffShareSheet
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSearchSpec
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.stuffHeaderHeight
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.osmdroid.events.MapEventsReceiver
import org.osmdroid.tileprovider.tilesource.TileSourceFactory
import org.osmdroid.util.BoundingBox
import org.osmdroid.util.GeoPoint
import org.osmdroid.views.MapView
import org.osmdroid.views.overlay.MapEventsOverlay
import org.osmdroid.views.overlay.Marker
import org.osmdroid.views.overlay.Polyline
import java.util.Locale

private const val SearchDebounceMs = 350L

@Composable
internal fun MapsScreen() {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val focusManager = LocalFocusManager.current
    val accent = MaterialTheme.colorScheme.primary
    val storage = remember(context) { MapsStorage(context) }

    var storeSnapshot by remember { mutableStateOf(storage.load()) }
    var mapViewRef by remember { mutableStateOf<MapView?>(null) }
    var query by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var searchState by remember { mutableStateOf<PlaceSearchState>(PlaceSearchState.Idle) }
    var searchAttempt by remember { mutableIntStateOf(0) }
    var selectedPlace by remember { mutableStateOf<MapPlace?>(null) }
    var routes by remember { mutableStateOf<List<MapRoute>>(emptyList()) }
    var selectedRouteIndex by remember { mutableIntStateOf(0) }
    var routeLoading by remember { mutableStateOf(false) }
    var routeJob by remember { mutableStateOf<Job?>(null) }
    var pendingLocationListener by remember { mutableStateOf<LocationListener?>(null) }
    var travelMode by remember { mutableStateOf(TravelMode.DRIVE) }
    var showOfflineDialog by remember { mutableStateOf(false) }
    val offlineController = remember { OfflineDownloadController() }
    var offlineDownloadState by remember { mutableStateOf(OfflineDownloadState()) }
    var showSavedSheet by remember { mutableStateOf(false) }
    var locationDenied by remember { mutableStateOf(false) }

    val isNavigating by NavigationStateHolder.isNavigating.collectAsState()
    val activeStep by NavigationStateHolder.activeStep.collectAsState()

    @SuppressLint("MissingPermission")
    fun lastKnownPoint(): GeoPoint? {
        if (!hasLocationPermission(context)) return null
        val lm = context.getSystemService(LocationManager::class.java) ?: return null
        val providers = buildList {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) add(LocationManager.FUSED_PROVIDER)
            add(LocationManager.GPS_PROVIDER)
            add(LocationManager.NETWORK_PROVIDER)
            add(LocationManager.PASSIVE_PROVIDER)
        }
        for (p in providers) {
            val loc = runCatching { lm.getLastKnownLocation(p) }.getOrNull()
            if (loc != null) return GeoPoint(loc.latitude, loc.longitude)
        }
        return null
    }

    fun currentLocationOrCenter(): GeoPoint =
        lastKnownPoint()
            ?: (mapViewRef?.mapCenter as? GeoPoint)
            ?: GeoPoint(-36.8485, 174.7633)

    @SuppressLint("MissingPermission")
    fun centerOnDevice(mv: MapView?, showMissingToast: Boolean = false) {
        val target = mv ?: return
        if (!hasLocationPermission(context)) return
        val lm = context.getSystemService(LocationManager::class.java) ?: return
        val provider = when {
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
                lm.isProviderEnabled(LocationManager.FUSED_PROVIDER) -> LocationManager.FUSED_PROVIDER
            lm.isProviderEnabled(LocationManager.GPS_PROVIDER) -> LocationManager.GPS_PROVIDER
            lm.isProviderEnabled(LocationManager.NETWORK_PROVIDER) -> LocationManager.NETWORK_PROVIDER
            else -> null
        }
        val cached = lastKnownPoint()
        if (cached != null) {
            target.controller.setZoom(15.5)
            target.controller.animateTo(cached)
        }
        if (provider == null) {
            if (cached == null && showMissingToast) {
                Toast.makeText(context, "Location unavailable on this device.", Toast.LENGTH_SHORT).show()
            }
            return
        }
        runCatching {
            pendingLocationListener?.let { lm.removeUpdates(it) }
            val listener = object : LocationListener {
                override fun onLocationChanged(location: Location) {
                    pendingLocationListener = null
                    target.controller.animateTo(GeoPoint(location.latitude, location.longitude))
                }
            }
            pendingLocationListener = listener
            lm.requestSingleUpdate(provider, listener, Looper.getMainLooper())
        }
    }

    val locPermLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { granted ->
        if (granted.values.any { it }) {
            locationDenied = false
            centerOnDevice(mapViewRef, showMissingToast = true)
        } else {
            locationDenied = true
        }
    }

    LaunchedEffect(Unit) {
        delay(500)
        if (hasLocationPermission(context)) {
            centerOnDevice(mapViewRef, showMissingToast = false)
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
        } catch (_: Exception) {
            PlaceSearchState.Failed(offline = !isOnline(context))
        }
    }

    DisposableEffect(lifecycleOwner, mapViewRef) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> mapViewRef?.onResume()
                Lifecycle.Event.ON_PAUSE -> mapViewRef?.onPause()
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    DisposableEffect(Unit) {
        val cm = context.getSystemService(ConnectivityManager::class.java)
        val mainHandler = Handler(Looper.getMainLooper())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                mainHandler.post { mapViewRef?.setUseDataConnection(true) }
            }

            override fun onLost(network: Network) {
                mainHandler.post { mapViewRef?.setUseDataConnection(cm?.activeNetwork != null) }
            }
        }
        runCatching { cm?.registerDefaultNetworkCallback(callback) }
        onDispose {
            runCatching { cm?.unregisterNetworkCallback(callback) }
            pendingLocationListener?.let { listener ->
                runCatching { context.getSystemService(LocationManager::class.java)?.removeUpdates(listener) }
                pendingLocationListener = null
            }
            routeJob?.cancel()
            routeJob = null
            offlineController.cancel()
            mapViewRef?.onDetach()
        }
    }

    fun renderMapOverlays(
        mv: MapView,
        place: MapPlace?,
        allRoutes: List<MapRoute>,
        selectedIdx: Int,
        routeColor: Color,
        onLongPressPoint: (GeoPoint) -> Unit
    ) {
        mv.overlays.clear()
        val eventsOverlay = MapEventsOverlay(object : MapEventsReceiver {
            override fun singleTapConfirmedHelper(p: GeoPoint?): Boolean = false
            override fun longPressHelper(p: GeoPoint?): Boolean {
                if (p != null) onLongPressPoint(p)
                return true
            }
        })
        mv.overlays.add(eventsOverlay)

        allRoutes.forEachIndexed { idx, route ->
            if (idx != selectedIdx && route.points.isNotEmpty()) {
                mv.overlays.add(
                    Polyline().apply {
                        setPoints(route.points)
                        outlinePaint.color = routeColor.copy(alpha = 0.35f).toArgb()
                        outlinePaint.strokeWidth = 9f
                    }
                )
            }
        }
        allRoutes.getOrNull(selectedIdx)?.takeIf { it.points.isNotEmpty() }?.let { active ->
            mv.overlays.add(
                Polyline().apply {
                    setPoints(active.points)
                    outlinePaint.color = routeColor.toArgb()
                    outlinePaint.strokeWidth = 13f
                }
            )
        }
        if (place != null) {
            mv.overlays.add(
                Marker(mv).apply {
                    position = GeoPoint(place.lat, place.lon)
                    title = place.displayName
                }
            )
        }
        mv.invalidate()
    }

    fun selectPlace(place: MapPlace, recordRecent: String? = null) {
        selectedPlace = place
        routes = emptyList()
        selectedRouteIndex = 0
        if (!recordRecent.isNullOrBlank()) {
            val next = MapsStoreSnapshot(
                savedPlaces = storeSnapshot.savedPlaces,
                recentSearches = MapsLogic.pushRecentSearch(storeSnapshot.recentSearches, recordRecent)
            )
            storeSnapshot = next
            scope.launch(Dispatchers.IO) { storage.save(next) }
        }
        query = ""
        searchFocused = false
        focusManager.clearFocus()
        mapViewRef?.let { mv ->
            val pt = GeoPoint(place.lat, place.lon)
            mv.controller.setZoom(15.0)
            mv.controller.animateTo(pt)
            renderMapOverlays(mv, place, emptyList(), 0, accent) { dropPt ->
                scope.launch {
                    val dropped = MapsClient.reverseGeocode(dropPt.latitude, dropPt.longitude)
                    selectPlace(dropped)
                }
            }
        }
    }

    fun buildRouteTo(place: MapPlace, mode: TravelMode = travelMode) {
        routeJob?.cancel()
        routeLoading = true
        routeJob = scope.launch {
            val from = currentLocationOrCenter()
            val to = GeoPoint(place.lat, place.lon)
            val fetched = MapsClient.routes(from, to, mode)
            routeLoading = false
            if (fetched.isNotEmpty()) {
                routes = fetched
                selectedRouteIndex = 0
                mapViewRef?.let { mv ->
                    renderMapOverlays(mv, place, fetched, 0, accent) { dropPt ->
                        scope.launch {
                            val dropped = MapsClient.reverseGeocode(dropPt.latitude, dropPt.longitude)
                            selectPlace(dropped)
                        }
                    }
                    val pts = fetched.first().points
                    if (pts.size >= 2) {
                        runCatching { mv.zoomToBoundingBox(BoundingBox.fromGeoPoints(pts), true, 120) }
                    } else {
                        mv.controller.animateTo(to)
                    }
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
                    onFocusChange = { searchFocused = it },
                    actions = {
                        StuffGlassIconButton(
                            icon = Icons.Rounded.Bookmarks,
                            contentDescription = "Saved places",
                            onClick = { showSavedSheet = true }
                        )
                        StuffGlassIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = "Offline maps",
                            onClick = { showOfflineDialog = true }
                        )
                    }
                )

                val showRecents = searchFocused && query.isBlank() && storeSnapshot.recentSearches.isNotEmpty()
                if (showBanner || locationDenied || query.isNotBlank() || showRecents) {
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
                        if (query.isNotBlank() || showRecents) {
                            PlaceSearchPanel(
                                state = searchState,
                                query = query.trim(),
                                recentSearches = storeSnapshot.recentSearches,
                                onRecentClick = { recent -> query = recent },
                                onPlaceClick = { place -> selectPlace(place, recordRecent = query.trim()) },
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
                            if (!hasLocationPermission(context)) {
                                locPermLauncher.launch(
                                    arrayOf(
                                        Manifest.permission.ACCESS_FINE_LOCATION,
                                        Manifest.permission.ACCESS_COARSE_LOCATION
                                    )
                                )
                            } else {
                                centerOnDevice(mapViewRef, showMissingToast = true)
                            }
                        }
                    )

                    selectedPlace?.let { place ->
                        val isSaved = MapsLogic.isSavedPlace(storeSnapshot.savedPlaces, place.lat, place.lon)
                        SelectedPlaceCard(
                            place = place,
                            isSaved = isSaved,
                            routes = routes,
                            selectedRouteIndex = selectedRouteIndex,
                            routeLoading = routeLoading,
                            travelMode = travelMode,
                            onTravelModeChange = { mode ->
                                travelMode = mode
                                if (routes.isNotEmpty()) buildRouteTo(place, mode)
                            },
                            onSelectRouteIndex = { idx ->
                                selectedRouteIndex = idx
                                mapViewRef?.let { mv ->
                                    renderMapOverlays(mv, place, routes, idx, accent) { dropPt ->
                                        scope.launch {
                                            val dropped = MapsClient.reverseGeocode(dropPt.latitude, dropPt.longitude)
                                            selectPlace(dropped)
                                        }
                                    }
                                }
                            },
                            onToggleSave = {
                                val nextSaved = MapsLogic.toggleSavedPlace(
                                    storeSnapshot.savedPlaces,
                                    place.displayName,
                                    place.lat,
                                    place.lon
                                )
                                val next = storeSnapshot.copy(savedPlaces = nextSaved)
                                storeSnapshot = next
                                scope.launch(Dispatchers.IO) { storage.save(next) }
                            },
                            onShare = {
                                val text = "${place.displayName}\nhttps://maps.openstreetmap.org/?mlat=${place.lat}&mlon=${place.lon}"
                                StuffShareSheet.shareText(context, text, place.displayName)
                            },
                            onCopy = {
                                val coords = String.format(Locale.US, "%.5f, %.5f", place.lat, place.lon)
                                val cm = context.getSystemService(ClipboardManager::class.java)
                                cm?.setPrimaryClip(ClipData.newPlainText("Location", "${place.displayName} ($coords)"))
                                Toast.makeText(context, "Location copied", Toast.LENGTH_SHORT).show()
                            },
                            onClose = {
                                routeJob?.cancel()
                                routeJob = null
                                routeLoading = false
                                selectedPlace = null
                                routes = emptyList()
                                mapViewRef?.let { mv ->
                                    renderMapOverlays(mv, null, emptyList(), 0, accent) { dropPt ->
                                        scope.launch {
                                            val dropped = MapsClient.reverseGeocode(dropPt.latitude, dropPt.longitude)
                                            selectPlace(dropped)
                                        }
                                    }
                                }
                            },
                            onDirections = { buildRouteTo(place) },
                            onStartNavigation = {
                                if (!hasLocationPermission(context)) {
                                    locationDenied = true
                                    locPermLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                    Toast.makeText(context, "Allow location permission to start navigation.", Toast.LENGTH_SHORT).show()
                                    return@SelectedPlaceCard
                                }
                                routes.getOrNull(selectedRouteIndex)?.let { r ->
                                    NavigationStateHolder.currentSteps = r.steps
                                    val navIntent = Intent(context, MapsNavigationService::class.java).apply {
                                        putStringArrayListExtra(
                                            MapsNavigationService.EXTRA_STEP_INSTRUCTIONS,
                                            ArrayList(r.steps.map { it.instruction })
                                        )
                                        putExtra(
                                            MapsNavigationService.EXTRA_STEP_DISTANCES,
                                            r.steps.map { it.distanceMeters }.toDoubleArray()
                                        )
                                        putExtra(
                                            MapsNavigationService.EXTRA_STEP_LATS,
                                            r.steps.map { it.location.latitude }.toDoubleArray()
                                        )
                                        putExtra(
                                            MapsNavigationService.EXTRA_STEP_LONS,
                                            r.steps.map { it.location.longitude }.toDoubleArray()
                                        )
                                    }
                                    ContextCompat.startForegroundService(context, navIntent)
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
                        renderMapOverlays(this, selectedPlace, routes, selectedRouteIndex, accent) { dropPt ->
                            scope.launch {
                                val dropped = MapsClient.reverseGeocode(dropPt.latitude, dropPt.longitude)
                                selectPlace(dropped)
                            }
                        }
                        mapViewRef = this
                    }
                }
            )
        }
    }

    if (showSavedSheet) {
        SavedPlacesSheet(
            savedPlaces = storeSnapshot.savedPlaces,
            onSelect = { saved ->
                selectPlace(MapPlace(saved.displayName, saved.lat, saved.lon))
            },
            onRemove = { saved ->
                val next = storeSnapshot.copy(
                    savedPlaces = MapsLogic.toggleSavedPlace(
                        storeSnapshot.savedPlaces,
                        saved.displayName,
                        saved.lat,
                        saved.lon
                    )
                )
                storeSnapshot = next
                scope.launch(Dispatchers.IO) { storage.save(next) }
            },
            onDismiss = { showSavedSheet = false }
        )
    }

    if (showOfflineDialog) {
        OfflineMapsDialog(
            mapView = mapViewRef,
            controller = offlineController,
            downloadState = offlineDownloadState,
            onDownloadStateChange = { offlineDownloadState = it },
            onDismiss = { showOfflineDialog = false }
        )
    }
}

private fun hasLocationPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) ==
        PackageManager.PERMISSION_GRANTED

private fun isOnline(context: Context): Boolean = runCatching {
    val cm = context.getSystemService(ConnectivityManager::class.java) ?: return@runCatching false
    val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return@runCatching false
    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(false)
