package com.eli.maps

import com.eli.maps.domain.MapsLogic
import com.eli.maps.domain.NavAdvanceResult
import com.eli.maps.domain.NavigationStepTracker
import com.eli.maps.domain.RouteStepData
import com.eli.maps.domain.SavedPlaceData
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MapsLogicTest {

    @Test
    fun parseOsrmRoutesJson_parsesMultipleAlternativesAndSteps() {
        val raw = """
            {
              "routes": [
                {
                  "distance": 1200.0,
                  "duration": 180.0,
                  "geometry": {"coordinates": [[174.76, -36.84], [174.77, -36.85]]},
                  "legs": [{"steps": [{"distance": 400.0, "name": "Queen St", "maneuver": {"type": "depart", "location": [174.76, -36.84]}}]}]
                },
                {
                  "distance": 1500.0,
                  "duration": 240.0,
                  "geometry": {"coordinates": [[174.76, -36.84], [174.78, -36.86]]},
                  "legs": [{"steps": [{"distance": 500.0, "name": "Symonds St", "maneuver": {"type": "turn", "modifier": "left", "location": [174.77, -36.85]}}]}]
                }
              ]
            }
        """.trimIndent()
        val parsed = MapsLogic.parseOsrmRoutesJson(raw, -36.84, 174.76)
        assertEquals(2, parsed.size)
        assertEquals(1200.0, parsed[0].distanceMeters, 0.1)
        assertEquals("Head onto Queen St", parsed[0].steps.first().instruction)
        assertEquals("Turn left onto Symonds St", parsed[1].steps.first().instruction)
    }

    @Test
    fun navigationStepTracker_advancesSkipsAndDetectsArrival() {
        val steps = listOf(
            RouteStepData("Head onto Queen St", 100.0, -36.8400, 174.7600),
            RouteStepData("Turn left onto Mayoral Dr", 100.0, -36.8500, 174.7600),
            RouteStepData("Arrive at destination", 0.0, -36.8600, 174.7600)
        )
        val tracker = NavigationStepTracker(steps, triggerRadiusMeters = 40.0)
        assertEquals(NavAdvanceResult.Unchanged, tracker.advance(-36.8420, 174.7600))
        val res = tracker.advance(-36.8500, 174.7600)
        assertTrue(res is NavAdvanceResult.StepChanged)
        assertEquals(1, tracker.currentIndex)

        val arrived = tracker.advance(-36.8600, 174.7600)
        assertTrue(arrived is NavAdvanceResult.Arrived)
    }

    @Test
    fun savedPlacesAndRecents_deduplicateAndRespectCap() {
        var saved = emptyList<SavedPlaceData>()
        saved = MapsLogic.toggleSavedPlace(saved, "Sky Tower", -36.8484, 174.7622, 1L)
        assertTrue(MapsLogic.isSavedPlace(saved, -36.84845, 174.76225))
        saved = MapsLogic.toggleSavedPlace(saved, "Sky Tower", -36.84845, 174.76225, 2L)
        assertFalse(MapsLogic.isSavedPlace(saved, -36.8484, 174.7622))

        var recents = emptyList<String>()
        for (i in 1..18) {
            recents = MapsLogic.pushRecentSearch(recents, "Place $i")
        }
        assertEquals(15, recents.size)
        assertEquals("Place 18", recents.first())
        recents = MapsLogic.pushRecentSearch(recents, "place 10")
        assertEquals(15, recents.size)
        assertEquals("place 10", recents.first())
    }

    @Test
    fun offlineMapsHelpers_respectPolicyAndFormatCache() {
        assertEquals("0 B", MapsLogic.formatCacheSize(-5))
        assertEquals("512 B", MapsLogic.formatCacheSize(512))
        assertEquals("12 KB", MapsLogic.formatCacheSize(12 * 1024L))
        assertEquals("1.5 MB", MapsLogic.formatCacheSize((1.5 * 1024 * 1024).toLong()))

        val disallowedWithCache = MapsLogic.offlineMapsMessage(
            allowsBulkDownload = false,
            zoomMin = 11,
            zoomMax = 14,
            tileEstimate = 300,
            cachedBytes = 1_572_864L
        )
        assertTrue(disallowedWithCache.contains("can't be bulk downloaded"))
        assertTrue(disallowedWithCache.contains("1.5 MB cached"))

        val disallowedEmpty = MapsLogic.offlineMapsMessage(
            allowsBulkDownload = false,
            zoomMin = 11,
            zoomMax = 14,
            tileEstimate = 300,
            cachedBytes = 0L
        )
        assertTrue(disallowedEmpty.contains("as you browse"))

        val allowed = MapsLogic.offlineMapsMessage(
            allowsBulkDownload = true,
            zoomMin = 11,
            zoomMax = 14,
            tileEstimate = 365,
            cachedBytes = null
        )
        assertEquals("Download tiles for the visible area? Zoom 11 to 14, about 365 tiles.", allowed)

        val chosen = MapsLogic.chooseOfflineZoomMax(
            zoomMin = 11,
            maxPreferred = 15,
            maxTiles = 1200,
            countForZoom = { z -> when (z) { 15 -> 1600; 14 -> 400; else -> 100 } }
        )
        assertEquals(14, chosen)
    }

    @Test
    fun placeSearchHelpers_sortByDistanceAndBuildValidViewbox() {
        val auckland = -36.8485 to 174.7633
        val brazilMaccas = Triple("McDonald's Sao Paulo", -23.5505, -46.6333)
        val aucklandMaccas = Triple("McDonald's Queen St, Auckland", -36.8489, 174.7654)
        val wellingtonMaccas = Triple("McDonald's Wellington", -41.2865, 174.7762)

        val sorted = MapsLogic.sortByDistance(
            items = listOf(brazilMaccas, wellingtonMaccas, aucklandMaccas),
            refLat = auckland.first,
            refLon = auckland.second,
            latOf = { it.second },
            lonOf = { it.third }
        )
        assertEquals(
            listOf("McDonald's Queen St, Auckland", "McDonald's Wellington", "McDonald's Sao Paulo"),
            sorted.map { it.first }
        )

        val viewbox = MapsLogic.buildSearchViewbox(-36.8485, 174.7633, deltaDeg = 1.5)
        val parts = viewbox.split(",").map { it.toDouble() }
        assertEquals(4, parts.size)
        assertTrue(parts[0] < parts[2])
        assertTrue(parts[1] > parts[3])
    }
}
