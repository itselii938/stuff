package com.eli.weather

import android.Manifest
import android.content.Context
import android.location.Geocoder
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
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
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
            val isDark = StuffThemeHelper.isDarkTheme()
            val scheme = if (isDark) dynamicDarkColorScheme(this) else dynamicLightColorScheme(this)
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
        "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code" +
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
            addr?.locality
                ?: addr?.subAdminArea
                ?: addr?.adminArea
                ?: "Current Location"
        }.getOrDefault("Current Location")
    }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WeatherAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var cityQuery by remember { mutableStateOf("") }
    var searchResults by remember { mutableStateOf<List<CityOption>>(emptyList()) }
    var selectedCity by remember { mutableStateOf("Auckland") }
    var selectedLat by remember { mutableStateOf(-36.8485) }
    var selectedLon by remember { mutableStateOf(174.7633) }
    var usingCurrentLocation by remember { mutableStateOf(true) }
    var forecast by remember { mutableStateOf<WeatherForecast?>(null) }
    var isLoading by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf<String?>(null) }

    fun loadCity(name: String, lat: Double, lon: Double, isLiveGps: Boolean = false) {
        usingCurrentLocation = isLiveGps
        selectedCity = name
        selectedLat = lat
        selectedLon = lon
        scope.launch {
            isLoading = true
            errorMessage = null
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
            val loc = StuffLocationHelper.getFreshLocation(context, timeoutMs = 6_000L, allowCachedFallback = true)
            val fresh = if (loc != null) {
                val label = resolveLocationLabel(context, loc.latitude, loc.longitude)
                selectedCity = label
                selectedLat = loc.latitude
                selectedLon = loc.longitude
                fetchForecast(context, label, loc.latitude, loc.longitude)
            } else {
                fetchForecast(context, selectedCity, selectedLat, selectedLon)
            }
            if (fresh != null) {
                forecast = fresh
            } else {
                errorMessage = "Unable to load forecast. Check your connection and try again."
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
            loadCity(selectedCity, selectedLat, selectedLon, isLiveGps = false)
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
        val cached = withContext(Dispatchers.IO) {
            val cacheFile = File(context.filesDir, "weather_cache.json")
            if (!cacheFile.exists()) return@withContext null
            runCatching {
                val o = JSONObject(cacheFile.readText())
                val city = o.optString("city", "Auckland")
                val lat = o.optDouble("lat", -36.8485)
                val lon = o.optDouble("lon", 174.7633)
                val parsed = WeatherParser.parseOpenMeteoForecast(city, o.getString("json"))
                Triple(city, lat to lon, parsed)
            }.getOrNull()
        }
        if (cached != null) {
            selectedCity = cached.first
            selectedLat = cached.second.first
            selectedLon = cached.second.second
            forecast = cached.third
        }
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

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Weather", fontWeight = FontWeight.Bold) },
                actions = {
                    IconButton(onClick = {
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
                        Icon(Icons.Default.MyLocation, contentDescription = "Use Current Location")
                    }
                    IconButton(onClick = {
                        if (usingCurrentLocation && StuffLocationHelper.hasLocationPermission(context)) {
                            pollAndLoadLiveLocation()
                        } else {
                            loadCity(selectedCity, selectedLat, selectedLon, isLiveGps = false)
                        }
                    }) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(horizontal = 16.dp)
        ) {
            OutlinedTextField(
                value = cityQuery,
                onValueChange = { cityQuery = it },
                placeholder = { Text("Search city...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                trailingIcon = {
                    if (cityQuery.isNotEmpty()) {
                        IconButton(onClick = {
                            cityQuery = ""
                            searchResults = emptyList()
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Clear search")
                        }
                    }
                },
                singleLine = true,
                shape = CircleShape,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp)
            )

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(bottom = 12.dp),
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
                                loadCity(opt.name, opt.latitude, opt.longitude)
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
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Text(
                                text = errorMessage.orEmpty(),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                style = MaterialTheme.typography.bodyMedium
                            )
                            Button(onClick = {
                                if (usingCurrentLocation && StuffLocationHelper.hasLocationPermission(context)) {
                                    pollAndLoadLiveLocation()
                                } else {
                                    loadCity(selectedCity, selectedLat, selectedLon, isLiveGps = false)
                                }
                            }) {
                                Text("Retry")
                            }
                        }
                    }
                }
            }

            forecast?.let { f ->
                item {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(20.dp)) {
                            Text(f.cityName, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(WeatherParser.formatTemp(f.currentTempC), fontSize = 48.sp, fontWeight = FontWeight.Bold)
                            Text(WeatherParser.wmoLabel(f.weatherCode), style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Feels like ${WeatherParser.formatTemp(f.apparentTempC)} • Humidity ${f.humidityPercent}% • Wind ${f.windKmh.roundToInt()} km/h",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                }

                item {
                    Text("Next 24 Hours", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Spacer(Modifier.height(6.dp))
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(f.hourly) { h ->
                            Surface(shape = RoundedCornerShape(14.dp), tonalElevation = 2.dp) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(h.hourLabel, style = MaterialTheme.typography.labelSmall)
                                    Spacer(Modifier.height(4.dp))
                                    Text(WeatherParser.formatTemp(h.tempC), fontWeight = FontWeight.Bold)
                                    Text(WeatherParser.wmoLabel(h.weatherCode), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                }

                item {
                    Text("7-Day Forecast", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                }

                items(f.daily) { d ->
                    Surface(shape = RoundedCornerShape(14.dp), tonalElevation = 1.dp, modifier = Modifier.fillMaxWidth()) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(d.dateLabel, fontWeight = FontWeight.SemiBold)
                                Text(WeatherParser.wmoLabel(d.weatherCode), style = MaterialTheme.typography.bodySmall)
                            }
                            Text(
                                "${WeatherParser.formatTemp(d.minC)} / ${WeatherParser.formatTemp(d.maxC)}",
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
            }
        }
    }
}
