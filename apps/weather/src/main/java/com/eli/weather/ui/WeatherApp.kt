package com.eli.weather.ui

import android.Manifest
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.MyLocation
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.weather.CityOption
import com.eli.weather.WeatherForecast
import com.eli.weather.WeatherParser
import com.eli.weather.data.WeatherRepository
import com.yilai.stuff.core.StuffLocationHelper
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.core.StuffWeatherPalette
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSearchSpec
import com.yilai.stuff.kit.StuffSectionLabel
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

private val dayFormat = DateTimeFormatter.ofPattern("EEE d MMM", Locale.UK)

private fun relativeDay(iso: String): String {
    val date = runCatching { LocalDate.parse(iso) }.getOrNull() ?: return iso
    val today = LocalDate.now()
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> date.format(dayFormat)
    }
}

@Composable
fun WeatherApp() {
    val context = LocalContext.current
    val repo = remember(context) { WeatherRepository(context) }
    val scope = rememberCoroutineScope()

    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<CityOption>>(emptyList()) }
    var searching by remember { mutableStateOf(false) }
    var city by remember { mutableStateOf("") }
    var lat by remember { mutableStateOf(0.0) }
    var lon by remember { mutableStateOf(0.0) }
    var forecast by remember { mutableStateOf<WeatherForecast?>(null) }
    var loading by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var failureDetail by remember { mutableStateOf<String?>(null) }
    var showingCache by remember { mutableStateOf(false) }
    var cacheTimestampMillis by remember { mutableStateOf<Long?>(null) }
    var usingLiveLocation by remember { mutableStateOf(false) }
    var permissionAsked by remember { mutableStateOf(false) }
    var activeLoadJob by remember { mutableStateOf<Job?>(null) }

    fun loadCity(name: String, latitude: Double, longitude: Double, rememberChoice: Boolean) {
        if (name.isBlank()) return
        activeLoadJob?.cancel()
        city = name
        lat = latitude
        lon = longitude
        usingLiveLocation = false
        if (rememberChoice) repo.rememberCity(name, latitude, longitude)
        activeLoadJob = scope.launch {
            loading = true
            failure = null
            failureDetail = null
            val fresh = withContext(Dispatchers.IO) { repo.fetch(name, latitude, longitude) }
            if (fresh != null) {
                forecast = fresh
                showingCache = false
                cacheTimestampMillis = null
            } else {
                val cached = withContext(Dispatchers.IO) { repo.cachedWithTimestamp(name) }
                if (cached != null) {
                    forecast = cached.forecast
                    showingCache = true
                    cacheTimestampMillis = cached.fetchedAtMillis
                } else {
                    failure = "Could not load the forecast."
                    failureDetail = "No connection, and nothing saved for $name yet."
                }
            }
            loading = false
        }
    }

    fun loadHere() {
        activeLoadJob?.cancel()
        usingLiveLocation = true
        activeLoadJob = scope.launch {
            loading = true
            failure = null
            failureDetail = null
            val fix = withContext(Dispatchers.IO) {
                StuffLocationHelper.getFreshLocation(context, timeoutMs = 6_000L, allowCachedFallback = true)
            }
            if (fix == null) {
                failure = "No location fix yet."
                failureDetail = repo.locationDiagnostics()
                loading = false
                return@launch
            }
            val label = withContext(Dispatchers.IO) { repo.resolveLocationLabel(fix.latitude, fix.longitude) }
            city = label
            lat = fix.latitude
            lon = fix.longitude
            val fresh = withContext(Dispatchers.IO) { repo.fetch(label, fix.latitude, fix.longitude) }
            if (fresh != null) {
                forecast = fresh
                showingCache = false
                cacheTimestampMillis = null
            } else {
                val cached = withContext(Dispatchers.IO) { repo.cachedWithTimestamp(label) }
                if (cached != null) {
                    forecast = cached.forecast
                    showingCache = true
                    cacheTimestampMillis = cached.fetchedAtMillis
                } else {
                    failure = "Could not load the forecast."
                    failureDetail = "The location worked, the forecast request did not."
                }
            }
            loading = false
        }
    }

    val locationLauncher = rememberStuffMultiplePermissionsLauncher("weather") { granted ->
        permissionAsked = true
        if (granted[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            granted[Manifest.permission.ACCESS_COARSE_LOCATION] == true
        ) {
            loadHere()
        } else if (city.isBlank()) {
            failure = null
        }
    }

    fun requestLocation() {
        locationLauncher.launch(
            arrayOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
        )
    }

    LaunchedEffect(Unit) {
        val saved = repo.savedCity()
        if (!saved.isNullOrBlank()) {
            val (savedLat, savedLon) = repo.savedCoords()
            city = saved
            lat = savedLat
            lon = savedLon
            val cached = withContext(Dispatchers.IO) { repo.cached(saved) }
            if (cached != null) forecast = cached
            loadCity(saved, savedLat, savedLon, rememberChoice = false)
        } else if (repo.hasLocationPermission()) {
            loadHere()
        }
    }

    LaunchedEffect(query) {
        val trimmed = query.trim()
        if (trimmed.length < 2) {
            results = emptyList()
            searching = false
            return@LaunchedEffect
        }
        searching = true
        delay(250)
        results = withContext(Dispatchers.IO) { repo.searchCities(trimmed) }
        searching = false
    }

    val permissionMissing = permissionAsked && !repo.hasLocationPermission() && city.isBlank()

    val state: StuffScreenState = when {
        loading && forecast == null -> StuffScreenState.Loading
        failure != null -> StuffScreenState.Error(
            listOfNotNull(failure, failureDetail).joinToString("\n")
        ) {
            failure = null
            if (usingLiveLocation) loadHere() else loadCity(city, lat, lon, rememberChoice = false)
        }
        else -> StuffScreenState.Ready
    }

    StuffMiniAppScreen(
        title = "Weather",
        subtitle = forecast?.cityName ?: city.ifBlank { null },
        search = StuffSearchSpec(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Search city"
        ),
        actions = {
            StuffGlassIconButton(
                icon = Icons.Rounded.MyLocation,
                contentDescription = "Use my location",
                onClick = {
                    if (repo.hasLocationPermission()) loadHere() else requestLocation()
                }
            )
        },
        state = state,
        offline = if (showingCache) {
            val savedTime = cacheTimestampMillis?.let { ts ->
                val fmt = DateTimeFormatter.ofPattern("d MMM HH:mm", Locale.UK)
                " (updated ${Instant.ofEpochMilli(ts).atZone(ZoneId.systemDefault()).format(fmt)})"
            }.orEmpty()
            "Showing the last forecast saved on this phone$savedTime"
        } else null
    ) {
        if (query.isNotBlank()) {
            if (searching) {
                item(key = "search_loading") {
                    StuffStateView(state = StuffScreenState.Loading)
                }
            } else if (results.isEmpty()) {
                item(key = "search_wait") {
                    StuffStateView(
                        state = StuffScreenState.Empty(
                            glyph = Icons.Rounded.SearchOff,
                            message = "No city matches \"$query\"."
                        )
                    )
                }
            } else {
                items(results.size, key = { "result-$it" }) { index ->
                    val option = results[index]
                    StuffListRow(
                        title = option.name,
                        subtitle = option.country,
                        onClick = {
                            query = ""
                            results = emptyList()
                            loadCity(option.name, option.latitude, option.longitude, rememberChoice = true)
                        }
                    )
                }
            }
            item(key = "search_bottom") { Spacer(Modifier.height(StuffSpace.gap)) }
            return@StuffMiniAppScreen
        }

        if (permissionMissing) {
            item(key = "denied") {
                StuffStateView(
                    state = StuffScreenState.Denied(
                        message = "Location is off. Turn it on to get weather where you are, or search for a city.",
                        onGrant = { requestLocation() }
                    ),
                    modifier = Modifier.fillMaxWidth(),
                    compact = true
                )
            }
        }

        if (forecast == null && !loading && failure == null) {
            item(key = "empty") {
                StuffStateView(
                    state = StuffScreenState.Empty(
                        glyph = Icons.Rounded.MyLocation,
                        message = "No weather yet. Search for a city, or use where you are.",
                        actionLabel = "Use my location",
                        onAction = {
                            if (repo.hasLocationPermission()) loadHere() else requestLocation()
                        }
                    )
                )
            }
        }

        forecast?.let { f ->
            item(key = "hero") {
                HeroCard(
                    forecast = f,
                    onRefresh = {
                        if (usingLiveLocation) loadHere()
                        else loadCity(city, lat, lon, rememberChoice = false)
                    }
                )
            }

            item(key = "stats") {
                StuffCard {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Stat("Feels like", WeatherParser.formatTemp(f.apparentTempC))
                        Stat("Humidity", "${f.humidityPercent}%")
                        Stat("Wind", "${f.windKmh.roundToInt()} km/h")
                    }
                }
            }

            item(key = "hourly_label") { StuffSectionLabel("Next 24 hours") }
            item(key = "hourly") {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                ) {
                    items(f.hourly) { point ->
                        Column(
                            modifier = Modifier
                                .clip(StuffRadii.mediumShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Text(
                                text = point.hourLabel,
                                style = StuffType.label,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = WeatherParser.formatTemp(point.tempC),
                                style = StuffType.body,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Text(
                                text = WeatherParser.wmoLabel(point.weatherCode),
                                style = StuffType.label,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            item(key = "daily_label") { StuffSectionLabel("Forecast") }
            val days = f.daily.filter { it.dateLabel >= LocalDate.now().toString() }
            items(days.size, key = { "day-$it" }) { index ->
                val day = days[index]
                StuffListRow(
                    title = relativeDay(day.dateLabel),
                    subtitle = WeatherParser.wmoLabel(day.weatherCode),
                    trailing = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = WeatherParser.formatTemp(day.maxC),
                                style = StuffType.body,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = WeatherParser.formatTemp(day.minC),
                                style = StuffType.body,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                )
            }
        }

        item(key = "bottom") { Spacer(Modifier.height(StuffSpace.gutter)) }
    }
}

@Composable
private fun Stat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(text = value, style = StuffType.body, fontWeight = FontWeight.Medium, color = MaterialTheme.colorScheme.onSurface)
        Text(text = label, style = StuffType.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun HeroCard(forecast: WeatherForecast, onRefresh: () -> Unit) {
    val dark = StuffThemeHelper.isDarkTheme()
    val (skyStart, skyEnd) = StuffWeatherPalette.gradient(
        StuffWeatherPalette.moodFor(forecast.weatherCode),
        forecast.isDay,
        dark
    )
    val onSky = StuffWeatherPalette.contentColor(skyStart, skyEnd)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(StuffRadii.largeShape)
            .background(Brush.linearGradient(listOf(skyStart, skyEnd)))
            .padding(StuffSpace.gutter)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = forecast.cityName,
                style = StuffType.label,
                color = onSky.copy(alpha = 0.75f),
                modifier = Modifier.weight(1f)
            )
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(StuffRadii.pillShape)
                    .background(onSky.copy(alpha = 0.12f))
                    .clickable { onRefresh() },
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Rounded.Refresh,
                    contentDescription = "Refresh",
                    tint = onSky,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = WeatherParser.formatTemp(forecast.currentTempC),
            fontSize = 52.sp,
            fontWeight = FontWeight.Light,
            color = onSky
        )
        Text(
            text = WeatherParser.wmoLabel(forecast.weatherCode),
            style = StuffType.body,
            color = onSky
        )
    }
}
