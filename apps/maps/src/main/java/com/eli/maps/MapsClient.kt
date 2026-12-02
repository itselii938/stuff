package com.eli.maps

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import org.osmdroid.util.GeoPoint
import java.net.URLEncoder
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

    suspend fun search(query: String): List<MapPlace> = withContext(Dispatchers.IO) {
        if (query.isBlank()) return@withContext emptyList()
        val encoded = URLEncoder.encode(query.trim(), "UTF-8")
        val req = Request.Builder()
            .url("https://nominatim.openstreetmap.org/search?q=$encoded&format=jsonv2&limit=8")
            .header("User-Agent", "StuffSuperApp/1.6 (https://github.com/itselii938/stuff)")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext emptyList()
            val arr = JSONArray(resp.body?.string().orEmpty())
            (0 until arr.length()).mapNotNull { i ->
                val o = arr.getJSONObject(i)
                val lat = o.optString("lat").toDoubleOrNull() ?: return@mapNotNull null
                val lon = o.optString("lon").toDoubleOrNull() ?: return@mapNotNull null
                MapPlace(o.optString("display_name"), lat, lon)
            }
        }
    }

    suspend fun route(
        from: GeoPoint,
        to: GeoPoint,
        mode: TravelMode
    ): MapRoute? = withContext(Dispatchers.IO) {
        val url = "https://router.project-osrm.org/route/v1/${mode.osrmProfile}/" +
            "${from.longitude},${from.latitude};${to.longitude},${to.latitude}" +
            "?overview=full&geometries=geojson&steps=true"
        val req = Request.Builder()
            .url(url)
            .header("User-Agent", "StuffSuperApp/1.6")
            .build()
        http.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) return@withContext null
            val root = JSONObject(resp.body?.string().orEmpty())
            val routes = root.optJSONArray("routes") ?: return@withContext null
            if (routes.length() == 0) return@withContext null
            val r = routes.getJSONObject(0)
            val coords = r.getJSONObject("geometry").getJSONArray("coordinates")
            val pts = ArrayList<GeoPoint>(coords.length())
            for (i in 0 until coords.length()) {
                val c = coords.getJSONArray(i)
                pts.add(GeoPoint(c.getDouble(1), c.getDouble(0)))
            }
            val steps = mutableListOf<RouteStep>()
            val legs = r.optJSONArray("legs")
            if (legs != null && legs.length() > 0) {
                val rawSteps = legs.getJSONObject(0).optJSONArray("steps")
                if (rawSteps != null) {
                    for (i in 0 until rawSteps.length()) {
                        val s = rawSteps.getJSONObject(i)
                        val maneuver = s.optJSONObject("maneuver")
                        val type = maneuver?.optString("type").orEmpty()
                        val mod = maneuver?.optString("modifier").orEmpty()
                        val name = s.optString("name").orEmpty()
                        val loc = maneuver?.optJSONArray("location")
                        val pt = if (loc != null && loc.length() >= 2) {
                            GeoPoint(loc.getDouble(1), loc.getDouble(0))
                        } else {
                            pts.firstOrNull() ?: from
                        }
                        val instr = buildInstruction(type, mod, name)
                        steps.add(RouteStep(instr, s.optDouble("distance"), pt))
                    }
                }
            }
            MapRoute(
                points = pts,
                distanceMeters = r.optDouble("distance"),
                durationSeconds = r.optDouble("duration"),
                steps = steps
            )
        }
    }

    private fun buildInstruction(type: String, modifier: String, street: String): String {
        val action = when (type) {
            "depart" -> "Head"
            "arrive" -> "Arrive at destination"
            "turn" -> "Turn $modifier"
            "roundabout" -> "Enter roundabout"
            "merge" -> "Merge $modifier"
            else -> type.replaceFirstChar { it.uppercase() }.ifBlank { "Continue" }
        }
        return if (street.isNotBlank() && type != "arrive") "$action onto $street" else action
    }
}
