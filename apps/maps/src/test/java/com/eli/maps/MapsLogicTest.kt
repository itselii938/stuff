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
}
