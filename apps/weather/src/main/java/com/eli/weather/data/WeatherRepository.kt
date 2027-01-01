package com.eli.weather.data

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Geocoder
import android.location.LocationManager
import android.net.Uri
import com.eli.weather.CityOption
import com.eli.weather.WeatherForecast
import com.eli.weather.WeatherParser
import com.yilai.stuff.core.StuffLiveCardStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale

/**
 * Everything that touches network, disk or the location stack. The UI never calls a URL.
 */
class WeatherRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("weather", Context.MODE_PRIVATE)

    fun savedCity(): String? = prefs.getString("city", null)

    fun savedCoords(): Pair<Double, Double> =
        prefs.getFloat("lat", 0f).toDouble() to prefs.getFloat("lon", 0f).toDouble()

    fun rememberCity(name: String, lat: Double, lon: Double) {
        prefs.edit()
            .putString("city", name)
            .putFloat("lat", lat.toFloat())
            .putFloat("lon", lon.toFloat())
            .apply()
    }

    private suspend fun httpGet(urlString: String): String = withContext(Dispatchers.IO) {
        val conn = URL(urlString).openConnection() as HttpURLConnection
        conn.connectTimeout = 8_000
        conn.readTimeout = 8_000
        try {
            val code = conn.responseCode
            if (code !in 200..299) {
                throw java.io.IOException("HTTP $code")
            }
            conn.inputStream.bufferedReader().use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    data class CachedForecast(
        val forecast: WeatherForecast,
        val fetchedAtMillis: Long
    )

    suspend fun fetch(city: String, lat: Double, lon: Double): WeatherForecast? = runCatching {
        val url = "https://api.open-meteo.com/v1/forecast?latitude=$lat&longitude=$lon" +
            "&current=temperature_2m,apparent_temperature,relative_humidity_2m,wind_speed_10m,weather_code,is_day" +
            "&hourly=temperature_2m,weather_code&daily=temperature_2m_max,temperature_2m_min,weather_code&timezone=auto"
        val body = httpGet(url)
        val fetchedAt = System.currentTimeMillis()
        withContext(Dispatchers.IO) {
            val cacheFile = File(context.filesDir, "weather_cache.json")
            val tmpFile = File(context.filesDir, "weather_cache.json.tmp")
            val payload = JSONObject().apply {
                put("city", city)
                put("lat", lat)
                put("lon", lon)
                put("fetchedAtMillis", fetchedAt)
                put("json", body)
            }.toString()
            tmpFile.writeText(payload)
            if (!tmpFile.renameTo(cacheFile)) {
                cacheFile.writeText(payload)
                tmpFile.delete()
            }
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

    /** Last forecast on disk, so a dead connection still shows something honest. */
    suspend fun cachedWithTimestamp(city: String): CachedForecast? = withContext(Dispatchers.IO) {
        val file = File(context.filesDir, "weather_cache.json")
        if (!file.exists()) return@withContext null
        runCatching {
            val root = JSONObject(file.readText())
            if (root.optString("city") != city) return@runCatching null
            val parsed = WeatherParser.parseOpenMeteoForecast(city, root.getString("json"))
                ?: return@runCatching null
            val fetchedAt = root.optLong("fetchedAtMillis", file.lastModified())
            CachedForecast(parsed, fetchedAt)
        }.getOrNull()
    }

    suspend fun cached(city: String): WeatherForecast? = cachedWithTimestamp(city)?.forecast

    suspend fun searchCities(query: String): List<CityOption> {
        val trimmed = query.trim()
        if (trimmed.length < 2) return emptyList()
        return runCatching {
            val url = "https://geocoding-api.open-meteo.com/v1/search?name=${Uri.encode(trimmed)}" +
                "&count=6&language=en&format=json"
            val arr = JSONObject(httpGet(url)).optJSONArray("results") ?: return emptyList()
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
    suspend fun resolveLocationLabel(lat: Double, lon: Double): String = withContext(Dispatchers.IO) {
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

    fun hasLocationPermission(): Boolean =
        context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
            context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED

    fun locationDiagnostics(): String {
        val lm = context.getSystemService(LocationManager::class.java)
        val fine = context.checkSelfPermission(Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val coarse = context.checkSelfPermission(Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        val gps = runCatching { lm?.isProviderEnabled(LocationManager.GPS_PROVIDER) == true }.getOrDefault(false)
        val network = runCatching { lm?.isProviderEnabled(LocationManager.NETWORK_PROVIDER) == true }.getOrDefault(false)
        val last = listOf(LocationManager.GPS_PROVIDER, LocationManager.NETWORK_PROVIDER, LocationManager.PASSIVE_PROVIDER)
            .mapNotNull { p -> runCatching { lm?.getLastKnownLocation(p) }.getOrNull() }
            .maxByOrNull { it.time }
        val age = last?.let { "${((System.currentTimeMillis() - it.time) / 60_000L).coerceAtLeast(0)} min old" } ?: "none"
        return "Permission: ${if (fine) "fine" else if (coarse) "coarse" else "none"}. " +
            "GPS: ${if (gps) "on" else "off"}. Network: ${if (network) "on" else "off"}. Last cached fix: $age."
    }
}
