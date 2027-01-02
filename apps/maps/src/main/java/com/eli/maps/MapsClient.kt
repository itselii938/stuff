package com.eli.maps

import com.eli.maps.domain.MapsLogic
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.io.IOException
import java.net.URLEncoder
import java.util.Locale
import java.util.concurrent.TimeUnit

data class MapPlace(
    val displayName: String,
    val lat: Double,
    val lon: Double
)

data class RouteStep(
    val instruction: String,
    val distanceMeters: Double,
    val location: GeoPoint
)

data class MapRoute(
    val points: List<GeoPoint>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val steps: List<RouteStep>
)

enum class TravelMode(val osrmProfile: String, val label: String) {
    DRIVE("driving", "Drive"),
    WALK("foot", "Walk"),
    BIKE("cycling", "Bike")
}

object MapsClient {
    private val http = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun search(query: String, near: GeoPoint? = null): List<MapPlace> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val viewboxQuery = near?.let {
            "&viewbox=${MapsLogic.buildSearchViewbox(it.latitude, it.longitude)}&bounded=0"
        }.orEmpty()
        val req = Request.Builder()
            .url("https://nominatim.openstreetmap.org/search?q=$encoded&format=jsonv2&limit=15$viewboxQuery")
            .header("User-Agent", "StuffSuperApp/1.6 (https://github.com/itselii938/stuff)")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) throw IOException("HTTP ${resp.code}")
            val arr = JSONArray(resp.body?.string().orEmpty())
            val places = (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val lat = o.optString("lat").toDoubleOrNull() ?: return@mapNotNull null
                val lon = o.optString("lon").toDoubleOrNull() ?: return@mapNotNull null
                MapPlace(o.optString("display_name"), lat, lon)
            }
            if (near != null) {
                MapsLogic.sortByDistance(places, near.latitude, near.longitude, { it.lat }, { it.lon }).take(10)
            } else {
                places.take(10)
            }
        }
    }

    suspend fun reverseGeocode(lat: Double, lon: Double): MapPlace = withContext(Dispatchers.IO) {
        val fallbackName = String.format(Locale.US, "Dropped pin (%.4f, %.4f)", lat, lon)
        val resolvedName = runCatching {
            val req = Request.Builder()
                .url("https://nominatim.openstreetmap.org/reverse?lat=$lat&lon=$lon&format=jsonv2")
                .header("User-Agent", "StuffSuperApp/1.6 (https://github.com/itselii938/stuff)")
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use null
                val obj = JSONObject(resp.body?.string().orEmpty())
                obj.optString("display_name").trim().takeIf { it.isNotEmpty() }
            }
        }.getOrNull()
        MapPlace(displayName = resolvedName ?: fallbackName, lat = lat, lon = lon)
    }

    suspend fun routes(
        from: GeoPoint,
        to: GeoPoint,
        mode: TravelMode
    ): List<MapRoute> = withContext(Dispatchers.IO) {
        runCatching {
            val url = "https://router.project-osrm.org/route/v1/${mode.osrmProfile}/" +
                "${from.longitude},${from.latitude};${to.longitude},${to.latitude}" +
                "?overview=full&geometries=geojson&steps=true&alternatives=true"
            val req = Request.Builder()
                .url(url)
                .header("User-Agent", "StuffSuperApp/1.6")
                .build()
            http.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList()
                val raw = resp.body?.string().orEmpty()
                MapsLogic.parseOsrmRoutesJson(raw, from.latitude, from.longitude).map { data ->
                    MapRoute(
                        points = data.points.map { GeoPoint(it.lat, it.lon) },
                        distanceMeters = data.distanceMeters,
                        durationSeconds = data.durationSeconds,
                        steps = data.steps.map { s ->
                            RouteStep(
                                instruction = s.instruction,
                                distanceMeters = s.distanceMeters,
                                location = GeoPoint(s.lat, s.lon)
                            )
                        }
                    )
                }
            }
        }.getOrDefault(emptyList())
    }

    suspend fun route(
        from: GeoPoint,
        to: GeoPoint,
        mode: TravelMode
    ): MapRoute? = routes(from, to, mode).firstOrNull()
}
