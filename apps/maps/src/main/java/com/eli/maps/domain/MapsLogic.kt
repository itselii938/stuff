package com.eli.maps.domain

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class LatLon(val lat: Double, val lon: Double)

data class RouteStepData(
    val instruction: String,
    val distanceMeters: Double,
    val lat: Double,
    val lon: Double
)

data class MapRouteData(
    val points: List<LatLon>,
    val distanceMeters: Double,
    val durationSeconds: Double,
    val steps: List<RouteStepData>
)

data class SavedPlaceData(
    val displayName: String,
    val lat: Double,
    val lon: Double,
    val savedAtMs: Long = System.currentTimeMillis()
)

sealed interface NavAdvanceResult {
    data object Unchanged : NavAdvanceResult
    data class StepChanged(val stepIndex: Int, val step: RouteStepData) : NavAdvanceResult
    data class Arrived(val stepIndex: Int, val step: RouteStepData) : NavAdvanceResult
}

class NavigationStepTracker(
    private val steps: List<RouteStepData>,
    private val triggerRadiusMeters: Double = 35.0
) {
    var currentIndex: Int = 0
        private set

    fun currentStep(): RouteStepData? = steps.getOrNull(currentIndex)

    fun advance(currentLat: Double, currentLon: Double): NavAdvanceResult {
        if (steps.isEmpty() || currentIndex >= steps.size) return NavAdvanceResult.Unchanged
        var matchedIdx = currentIndex
        for (idx in (currentIndex + 1)..steps.lastIndex) {
            val step = steps[idx]
            if (MapsLogic.haversineMeters(currentLat, currentLon, step.lat, step.lon) <= triggerRadiusMeters) {
                matchedIdx = idx
            }
        }
        if (matchedIdx == currentIndex) {
            val last = steps.last()
            val isAtFinal = currentIndex == steps.lastIndex &&
                MapsLogic.haversineMeters(currentLat, currentLon, last.lat, last.lon) <= triggerRadiusMeters
            return if (isAtFinal) NavAdvanceResult.Arrived(currentIndex, last) else NavAdvanceResult.Unchanged
        }
        currentIndex = matchedIdx
        val step = steps[currentIndex]
        return if (currentIndex == steps.lastIndex) {
            NavAdvanceResult.Arrived(currentIndex, step)
        } else {
            NavAdvanceResult.StepChanged(currentIndex, step)
        }
    }
}

object MapsLogic {

    fun parseOsrmRoutesJson(
        raw: String,
        fallbackLat: Double,
        fallbackLon: Double
    ): List<MapRouteData> {
        val root = runCatching { MiniJson.parse(raw) as? Map<*, *> }.getOrNull() ?: return emptyList()
        val routes = root["routes"] as? List<*> ?: return emptyList()
        val out = mutableListOf<MapRouteData>()
        for (rItem in routes) {
            val r = rItem as? Map<*, *> ?: continue
            val geom = r["geometry"] as? Map<*, *> ?: continue
            val coords = geom["coordinates"] as? List<*> ?: continue
            val pts = ArrayList<LatLon>(coords.size)
            for (cItem in coords) {
                val c = cItem as? List<*> ?: continue
                if (c.size >= 2) {
                    val lon = (c[0] as? Number)?.toDouble() ?: continue
                    val lat = (c[1] as? Number)?.toDouble() ?: continue
                    pts.add(LatLon(lat, lon))
                }
            }
            val steps = mutableListOf<RouteStepData>()
            val legs = r["legs"] as? List<*>
            val firstLeg = legs?.firstOrNull() as? Map<*, *>
            val rawSteps = firstLeg?.get("steps") as? List<*>
            if (rawSteps != null) {
                for (sItem in rawSteps) {
                    val s = sItem as? Map<*, *> ?: continue
                    val maneuver = s["maneuver"] as? Map<*, *>
                    val type = (maneuver?.get("type") as? String).orEmpty()
                    val mod = (maneuver?.get("modifier") as? String).orEmpty()
                    val name = (s["name"] as? String).orEmpty()
                    val loc = maneuver?.get("location") as? List<*>
                    val lat = if (loc != null && loc.size >= 2) {
                        (loc[1] as? Number)?.toDouble() ?: pts.firstOrNull()?.lat ?: fallbackLat
                    } else pts.firstOrNull()?.lat ?: fallbackLat
                    val lon = if (loc != null && loc.size >= 2) {
                        (loc[0] as? Number)?.toDouble() ?: pts.firstOrNull()?.lon ?: fallbackLon
                    } else pts.firstOrNull()?.lon ?: fallbackLon
                    steps.add(
                        RouteStepData(
                            instruction = buildInstruction(type, mod, name),
                            distanceMeters = (s["distance"] as? Number)?.toDouble() ?: 0.0,
                            lat = lat,
                            lon = lon
                        )
                    )
                }
            }
            out.add(
                MapRouteData(
                    points = pts,
                    distanceMeters = (r["distance"] as? Number)?.toDouble() ?: 0.0,
                    durationSeconds = (r["duration"] as? Number)?.toDouble() ?: 0.0,
                    steps = steps
                )
            )
        }
        return out
    }

    private class MiniJson(private val src: String) {
        private var pos = 0

        companion object {
            fun parse(input: String): Any? = MiniJson(input).parseValue()
        }

        private fun skipWs() {
            while (pos < src.length && src[pos].isWhitespace()) pos++
        }

        private fun parseValue(): Any? {
            skipWs()
            if (pos >= src.length) return null
            return when (src[pos]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't', 'f' -> parseBoolean()
                'n' -> { pos += 4; null }
                else -> parseNumber()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            val map = LinkedHashMap<String, Any?>()
            pos++
            skipWs()
            if (pos < src.length && src[pos] == '}') { pos++; return map }
            while (pos < src.length) {
                skipWs()
                val key = parseString()
                skipWs()
                if (pos < src.length && src[pos] == ':') pos++
                map[key] = parseValue()
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                if (pos < src.length && src[pos] == '}') { pos++; break }
                break
            }
            return map
        }

        private fun parseArray(): List<Any?> {
            val list = ArrayList<Any?>()
            pos++
            skipWs()
            if (pos < src.length && src[pos] == ']') { pos++; return list }
            while (pos < src.length) {
                list.add(parseValue())
                skipWs()
                if (pos < src.length && src[pos] == ',') { pos++; continue }
                if (pos < src.length && src[pos] == ']') { pos++; break }
                break
            }
            return list
        }

        private fun parseString(): String {
            if (pos >= src.length || src[pos] != '"') return ""
            pos++
            val sb = StringBuilder()
            while (pos < src.length) {
                val ch = src[pos++]
                if (ch == '"') break
                if (ch == '\\' && pos < src.length) {
                    when (val esc = src[pos++]) {
                        '"', '\\', '/' -> sb.append(esc)
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> if (pos + 4 <= src.length) {
                            sb.append(src.substring(pos, pos + 4).toInt(16).toChar())
                            pos += 4
                        }
                        else -> sb.append(esc)
                    }
                } else sb.append(ch)
            }
            return sb.toString()
        }

        private fun parseBoolean(): Boolean =
            if (src.startsWith("true", pos)) { pos += 4; true } else { pos += 5; false }

        private fun parseNumber(): Number {
            val start = pos
            while (pos < src.length && (src[pos].isDigit() || src[pos] in "-+.eE")) pos++
            val token = src.substring(start, pos)
            return token.toLongOrNull() ?: token.toDoubleOrNull() ?: 0.0
        }
    }

    fun buildInstruction(type: String, modifier: String, street: String): String {
        val action = when (type) {
            "depart" -> "Head"
            "arrive" -> "Arrive at destination"
            "turn" -> if (modifier.isNotBlank()) "Turn $modifier" else "Turn"
            "roundabout" -> "Enter roundabout"
            "merge" -> if (modifier.isNotBlank()) "Merge $modifier" else "Merge"
            else -> type.replaceFirstChar { it.uppercase() }.ifBlank { "Continue" }
        }
        return if (street.isNotBlank() && type != "arrive") "$action onto $street" else action
    }

    fun haversineMeters(lat1: Double, lon1: Double, lat2: Double, lon2: Double): Double {
        val r = 6_371_000.0
        val dLat = Math.toRadians(lat2 - lat1)
        val dLon = Math.toRadians(lon2 - lon1)
        val a = sin(dLat / 2) * sin(dLat / 2) +
            cos(Math.toRadians(lat1)) * cos(Math.toRadians(lat2)) *
            sin(dLon / 2) * sin(dLon / 2)
        return r * 2.0 * atan2(sqrt(a), sqrt(1.0 - a))
    }

    fun buildSearchViewbox(lat: Double, lon: Double, deltaDeg: Double = 1.5): String {
        val safeDelta = deltaDeg.coerceIn(0.05, 45.0)
        val west = (lon - safeDelta).coerceIn(-180.0, 180.0)
        val east = (lon + safeDelta).coerceIn(-180.0, 180.0)
        val south = (lat - safeDelta).coerceIn(-85.0, 85.0)
        val north = (lat + safeDelta).coerceIn(-85.0, 85.0)
        return String.format(java.util.Locale.US, "%.5f,%.5f,%.5f,%.5f", west, north, east, south)
    }

    fun <T> sortByDistance(
        items: List<T>,
        refLat: Double,
        refLon: Double,
        latOf: (T) -> Double,
        lonOf: (T) -> Double
    ): List<T> = items.sortedBy { haversineMeters(refLat, refLon, latOf(it), lonOf(it)) }

    fun samePlace(aLat: Double, aLon: Double, bLat: Double, bLon: Double): Boolean =
        haversineMeters(aLat, aLon, bLat, bLon) <= 15.0

    fun isSavedPlace(saved: List<SavedPlaceData>, lat: Double, lon: Double): Boolean =
        saved.any { samePlace(it.lat, it.lon, lat, lon) }

    fun toggleSavedPlace(
        saved: List<SavedPlaceData>,
        displayName: String,
        lat: Double,
        lon: Double,
        nowMs: Long = System.currentTimeMillis()
    ): List<SavedPlaceData> {
        return if (isSavedPlace(saved, lat, lon)) {
            saved.filterNot { samePlace(it.lat, it.lon, lat, lon) }
        } else {
            listOf(SavedPlaceData(displayName = displayName, lat = lat, lon = lon, savedAtMs = nowMs)) + saved
        }
    }

    fun pushRecentSearch(
        recents: List<String>,
        query: String,
        maxItems: Int = 15
    ): List<String> {
        val clean = query.trim()
        if (clean.isEmpty()) return recents
        val deduped = recents.filterNot { it.equals(clean, ignoreCase = true) }
        return (listOf(clean) + deduped).take(maxItems)
    }

    fun chooseOfflineZoomMax(
        zoomMin: Int,
        maxPreferred: Int,
        maxTiles: Int,
        countForZoom: (Int) -> Int
    ): Int {
        var zMax = maxPreferred.coerceAtLeast(zoomMin)
        while (zMax > zoomMin && countForZoom(zMax) > maxTiles) {
            zMax--
        }
        return zMax
    }

    fun formatCacheSize(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        if (safe < 1024L) return "$safe B"
        val kb = safe / 1024.0
        if (kb < 1024.0) return "${kb.toInt().coerceAtLeast(1)} KB"
        val mb = kb / 1024.0
        return String.format(java.util.Locale.US, "%.1f MB", mb)
    }

    fun offlineMapsMessage(
        allowsBulkDownload: Boolean,
        zoomMin: Int,
        zoomMax: Int,
        tileEstimate: Int,
        cachedBytes: Long?
    ): String {
        if (!allowsBulkDownload) {
            return if (cachedBytes != null && cachedBytes > 0L) {
                "OpenStreetMap tiles can't be bulk downloaded. Viewed areas are saved on this phone (${formatCacheSize(cachedBytes)} cached)."
            } else {
                "OpenStreetMap tiles can't be bulk downloaded. Viewed areas are saved on this phone as you browse."
            }
        }
        return "Download tiles for the visible area? Zoom $zoomMin to $zoomMax, about $tileEstimate tiles."
    }
}
