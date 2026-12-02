package com.eli.weather

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.TextButton
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.ui.unit.sp
import com.yilai.stuff.core.StuffLiveCardStore
import com.yilai.stuff.core.StuffLocationHelper
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import kotlin.math.roundToInt

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val scheme = com.yilai.stuff.core.rememberStuffColorScheme(this)
            MaterialTheme(colorScheme = scheme) {
                WeatherAppRoot()
            }
        }
    }
}

private suspend fun httpGet(urlString: String): String = withContext(Dispatchers.IO) {
    val conn = URL(urlString).openConnection() as HttpURLConnection
    conn.connectTimeout = 8_000
    conn.readTimeout = 8_000
    try {
        conn.inputStream.bufferedReader().use { it.readText() }
    } finally {
        conn.disconnect()
    }
}

private suspend fun fetchForecast(context: Context, city: String, lat: Double, lon: Double): WeatherForecast? {
    val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
        "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day" +
        "&hourly=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,weather_code&timezone=auto"
    return runCatching {
        val body = httpGet(url)
        withContext(Dispatchers.IO) {
            val cacheFile = File(context.filesDir, "weather_cache.json")
            cacheFile.writeText(JSONObject().apply {
                put("city", city)
                put("lat", lat)
                put("lon", lon)
                put("json", body)
            }.toString())
        }
        val parsed = WeatherParser.parseOpenMeteoForecast(city, body)
        if (parsed != null) {
            StuffLiveCardStore.updateWeather(
                context,
                WeatherParser.formatTemp(parsed.currentTempC),
                WeatherParser.wmoLabel(parsed.weatherCode),
                parsed.cityName
            )
        }
        parsed
    }.getOrNull()
}

private suspend fun searchCities(query: String): List<CityOption> {
    val q = query.trim()
    if (q.length < 2) return emptyList()
    return runCatching {
        val url = "https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(q)}&count=6&language=en&format=json"
        val body = httpGet(url)
        val arr = JSONObject(body).optJSONArray("results") ?: return emptyList()
        buildList {
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                add(
                    CityOption(
                        name = o.getString("name"),
                        country = o.optString("country", ""),
                        latitude = o.getDouble("latitude"),
                        longitude = o.getDouble("longitude")
                    )
                )
            }
        }
    }.getOrDefault(emptyList())
}

@Suppress("DEPRECATION")
private suspend fun resolveLocationLabel(context: Context, lat: Double, lon: Double): String =
    withContext(Dispatchers.IO) {
        if (!Geocoder.isPresent()) return@withContext "Current Location"
        runCatching {
            val addr = Geocoder(context, Locale.UK).getFromLocation(lat, lon, 1)?.firstOrNull()
            val suburb = addr?.subLocality?.takeIf { it.isNotBlank() }
            val city = addr?.locality?.takeIf { it.isNotBlank() }
            val district = addr?.subAdminArea?.takeIf { it.isNotBlank() }
            when {
                suburb != null && city != null && !city.equals(suburb, ignoreCase = true) -> "$suburb, $city"
                suburb != null -> suburb
                city != null -> city
                district != null -> district
                else -> addr?.adminArea ?: "Current Location"
            }
        }.getOrDefault("Current Location")
    }

@OptIn(ExperimentalMaterial3Api::class)
private val dayFmt = java.time.format.DateTimeFormatter.ofPattern("EEE d MMM", java.util.Locale.UK)

fun relDay(iso: String): String {
    val d = runCatching { java.time.LocalDate.parse(iso) }.getOrNull() ?: return iso
    val today = java.time.LocalDate.now()
    return when (d) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> d.format(dayFmt)
    }
}

private fun locationDiagnostics(context: Context): String {
    val lm = context.getSystemService(LocationManager::class.java)
    val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val coarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
    val gps = runCatching { lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)
    val network = runCatching { lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true }.getOrDefault(false)
    val fused = runCatching { lm?.isProviderEnabled(LocationManager.FUSED_PROVIDER) == true }.getOrDefault(false)
    val last = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
        .mapNotNull { p -> runCatching { lm?.getLastKnownLocation(p) }.getOrNull() }
        .maxByOrNull { it.time }
    val age = last?.let { "${((System.currentTimeMillis() - it.time) / 60_000L).coerceAtLeast(0)} min old" } ?: "none"
    return "Permission: ${if (fine) "fine" else if (coarse) "coarse" else "none"}. GPS: ${if (gps) "on" else "off"}. Network: ${if (network) "on" else "off"}. Fused: ${if (fused) "on" else "off"}. Last cached fix: $age."
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val weatherPrefs = remember { context.getSharedPreferences("weather", Context.MODE_PRIVATE) }
    var cityQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<CityOption>>(emptyList()) }
    var selectedCity by remember { mutableStateOf("") }
    var selectedLat by remember { mutableStateOf(0.0) }
    var selectedLon by remember { mutableStateOf(0.0) }
    var usingCurrentLocation by remember { mutableStateOf(false) }
    var forecast by remember { mutableStateOf<WeatherForecast?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var errorDetail by remember { mutableStateOf<String?>(null) }
    var errorDetailsOpen by remember { mutableStateOf(false) }

    fun loadCity(
        name: String,
        lat: Double,
        lon: Double,
        isLiveGps: Boolean = false,
        rememberManual: Boolean = false,
    ) {
        if (name.isBlank()) return
        usingCurrentLocation = isLiveGps
        selectedCity = name
        selectedLat = lat
        selectedLon = lon
        if (rememberManual) {
            weatherPrefs.edit().putString("city", name).putFloat("lat", lat.toFloat()).putFloat("lon", lon.toFloat()).apply()
        }
        scope.launch {
            isLoading = true
            errorMessage = null
            errorDetail = null
            errorDetailsOpen = false
            val fresh = fetchForecast(context, name, lat, lon)
            if (fresh != null) {
                forecast = fresh
            } else {
                errorMessage = "Unable to load forecast. Check your connection and try again."
            }
            isLoading = false
        }
    }

    fun pollAndLoadLiveLocation() {
        if (!StuffLocationHelper.hasLocationPermission(context)) return
        usingCurrentLocation = true
        scope.launch {
            isLoading = true
            errorMessage = null
            errorDetail = null
            errorDetailsOpen = false
            val loc = StuffLocationHelper.getFreshLocation(context, timeoutMs = 6_000L, allowCachedFallback = true)
            val fresh = if (loc != null) {
                val label = resolveLocationLabel(context, loc.latitude, loc.longitude)
                selectedCity = label
                selectedLat = loc.latitude
                selectedLon = loc.longitude
                fetchForecast(context, label, loc.latitude, loc.longitude)
            } else {
                null
            }
            if (fresh != null) {
                forecast = fresh
            } else {
                forecast = null
                errorMessage = if (loc == null) {
                    "No fresh location fix. Search for a city above, or try again."
                } else {
                    "Unable to load forecast. Check your connection and try again."
                }
                errorDetail = if (loc == null) locationDiagnostics(context) else "Forecast request failed."
            }
            isLoading = false
        }
    }

    val locLauncher = rememberStuffMultiplePermissionsLauncher("weather") { results ->
        val granted = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            results[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted) {
            pollAndLoadLiveLocation()
        } else {
            usingCurrentLocation = false
            if (selectedCity.isBlank()) {
                forecast = null
                errorMessage = "Location permission is off. Search for a city above, or allow location access."
                errorDetail = locationDiagnostics(context)
            }
        }
    }

    LaunchedEffect(cityQuery) {
        val trimmed = cityQuery.trim()
        if (trimmed.length < 2) {
            searchResults = emptyList()
            return@LaunchedEffect
        }
        delay(250L)
        searchResults = searchCities(trimmed)
    }

    LaunchedEffect(Unit) {
        val savedCity = weatherPrefs.getString("city", null)
        if (!savedCity.isNullOrBlank()) {
            val lat = weatherPrefs.getFloat("lat", 0f).toDouble()
            val lon = weatherPrefs.getFloat("lon", 0f).toDouble()
            val cached = withContext(Dispatchers.IO) {
                val cacheFile = File(context.filesDir, "weather_cache.json")
                if (!cacheFile.exists()) return@withContext null
                runCatching {
                    val o = JSONObject(cacheFile.readText())
                    if (o.optString("city") != savedCity) return@runCatching null
                    WeatherParser.parseOpenMeteoForecast(savedCity, o.getString("json"))
                }.getOrNull()
            }
            selectedCity = savedCity
            selectedLat = lat
            selectedLon = lon
            forecast = cached
            loadCity(savedCity, lat, lon)
        } else if (StuffLocationHelper.hasLocationPermission(context)) {
            pollAndLoadLiveLocation()
        } else {
            locLauncher.launch(
                arrayOf(
                    Manifest.permission.ACCESS_FINE_LOCATION,
                    Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val weatherListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val weatherTitleAlpha = remember(weatherListState) {
        androidx.compose.runtime.derivedStateOf {
            if (weatherListState.firstVisibleItemIndex > 0) 0f
            else (1f - weatherListState.firstVisibleItemScrollOffset / 96f).coerceIn(0f, 1f)
        }
    }.value
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        com.yilai.stuff.core.StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Weather",
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .graphicsLayer { alpha = weatherTitleAlpha }
                        )
                        com.yilai.stuff.core.StuffGlassIconButton(
                            icon = Icons.Default.MyLocation,
                            contentDescription = "Use Current Location",
                            onClick = {
                                if (StuffLocationHelper.hasLocationPermission(context)) {
                                    pollAndLoadLiveLocation()
                                } else {
                                    locLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            }
                        )
                        Spacer(Modifier.width(8.dp))
                        com.yilai.stuff.core.StuffGlassIconButton(
                            icon = Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            onClick = {
                                if (usingCurrentLocation && StuffLocationHelper.hasLocationPermission(context)) {
                                    pollAndLoadLiveLocation()
                                } else if (selectedCity.isNotBlank()) {
                                    loadCity(selectedCity, selectedLat, selectedLon, isLiveGps = false)
                                }
                            }
                        )
                    }

                    com.yilai.stuff.core.StuffFloatingSearchBar(
                        query = cityQuery,
                        onQueryChange = {
                            cityQuery = it
                            if (it.isEmpty()) searchResults = emptyList()
                        },
                        placeholder = "Search city"
                    )
                }
            }
        ) { glassSource ->
            LazyColumn(
                state = weatherListState,
                modifier = Modifier
                    .fillMaxSize()
                    .then(glassSource),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topInset + 124.dp,
                    bottom = bottomInset + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {

            if (searchResults.isNotEmpty()) {
                items(searchResults) { opt ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                cityQuery = ""
                                searchResults = emptyList()
                                loadCity(opt.name, opt.latitude, opt.longitude, rememberManual = true)
                            }
                    ) {
                        Text(
                            text = "${opt.name}, ${opt.country}",
                            modifier = Modifier.padding(12.dp),
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            if (isLoading && forecast == null) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator()
                    }
                }
            }

            if (errorMessage != null && !isLoading) {
                item {
                    Card(
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                color = MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(onClick = {
                                if (usingCurrentLocation && StuffLocationHelper.hasLocationPermission(context)) {
                                    pollAndLoadLiveLocation()
                                } else if (selectedCity.isNotBlank()) {
                                    loadCity(selectedCity, selectedLat, selectedLon, isLiveGps = false)
                                }
                            }) {
                                Text("Retry")
                            }
                            errorDetail?.let { detail ->
                                TextButton(
                                    onClick = { errorDetailsOpen = !errorDetailsOpen },
                                    contentPadding = PaddingValues(0.dp)
                                ) {
                                    Text(if (errorDetailsOpen) "Hide details" else "Details", style = MaterialTheme.typography.bodySmall)
                                }
                                if (errorDetailsOpen) {
                                    Text(
                                        detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            if (forecast == null && errorMessage == null && !isLoading) {
                item {
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(22.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.MyLocation,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(28.dp)
                            )
                            Text(
                                "No weather yet",
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "Search for a city above, or use your current location.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Button(onClick = {
                                if (StuffLocationHelper.hasLocationPermission(context)) {
                                    pollAndLoadLiveLocation()
                                } else {
                                    locLauncher.launch(
                                        arrayOf(
                                            Manifest.permission.ACCESS_FINE_LOCATION,
                                            Manifest.permission.ACCESS_COARSE_LOCATION
                                        )
                                    )
                                }
                            }) {
                                Text("Use my location")
                            }
                        }
                    }
                }
            }

            forecast?.let { f ->
                item {
                    val dark = com.yilai.stuff.core.StuffThemeHelper.isDarkTheme()
                    val (skyStart, skyEnd) = com.yilai.stuff.core.StuffWeatherPalette.gradient(
                        com.yilai.stuff.core.StuffWeatherPalette.moodFor(f.weatherCode),
                        f.isDay,
                        dark
                    )
                    val onSky = com.yilai.stuff.core.StuffWeatherPalette.contentColor(skyStart, skyEnd)
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(skyStart, skyEnd)))
                                .padding(22.dp)
                        ) {
                            Text(
                                f.cityName,
                                style = MaterialTheme.typography.titleMedium,
                                color = onSky.copy(alpha = 0.72f)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                WeatherParser.formatTemp(f.currentTempC),
                                fontSize = 52.sp,
                                fontWeight = FontWeight.Light,
                                color = onSky
                            )
                            Text(
                                WeatherParser.wmoLabel(f.weatherCode),
                                style = MaterialTheme.typography.titleSmall,
                                color = onSky
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                "Feels like ${WeatherParser.formatTemp(f.apparentTempC)} · Humidity ${f.humidityPercent}% · Wind ${f.windKmh.roundToInt()} km/h",
                                style = MaterialTheme.typography.bodySmall,
                                color = onSky.copy(alpha = 0.78f)
                            )
                        }
                    }
                }

                item {
                    Text(
                        "Next 24 hours",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    Box(modifier = Modifier.fillMaxWidth()) {
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(end = 8.dp)
                    ) {
                        items(f.hourly) { h ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(h.hourLabel, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                    Spacer(Modifier.height(6.dp))
                                    Text(WeatherParser.formatTemp(h.tempC), fontWeight = FontWeight.Medium)
                                    Text(
                                        WeatherParser.wmoLabel(h.weatherCode),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .fillMaxHeight()
                            .width(28.dp)
                            .background(
                                Brush.horizontalGradient(
                                    listOf(Color.Transparent, MaterialTheme.colorScheme.background)
                                )
                            )
                    )
                    }
                }

                item {
                    Text(
                        "Forecast",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                items(f.daily.filter { it.dateLabel >= java.time.LocalDate.now().toString() }) { d ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(relDay(d.dateLabel), fontWeight = FontWeight.SemiBold)
                                Text(
                                    WeatherParser.wmoLabel(d.weatherCode),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                WeatherParser.formatTemp(d.maxC),
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                "  ${WeatherParser.formatTemp(d.minC)}",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        }
    }
}