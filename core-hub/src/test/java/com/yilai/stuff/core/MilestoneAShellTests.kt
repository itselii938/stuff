package com.yilai.stuff.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MilestoneAShellTests {

    @Test
    fun versionUtil_extractsMinorAcrossStableAndBetaFormats() {
        assertEquals("1.7", StuffVersionUtil.minorKey("1.7.0"))
        assertEquals("1.7", StuffVersionUtil.minorKey("1.7.0-beta21"))
        assertEquals("1.6", StuffVersionUtil.minorKey("1.6.1-smp5"))
        assertEquals("2.0", StuffVersionUtil.minorKey("2.0"))
    }

    @Test
    fun superHubSearch_ranksExactPrefixWordContainsAndExcludesDisabled() {
        fun spec(id: String, name: String) = MiniAppSpec(
            id = id,
            name = name,
            mainActivityClass = "com.eli.$id.MainActivity",
            isolatedActivityClass = "com.yilai.stuff.${id}IsolatedActivity",
            iconRes = 0,
            defaultFolder = "Utilities"
        )
        val apps = listOf(
            spec("a1", "Screen Time"),
            spec("a2", "Notes"),
            spec("a3", "Note Pad"),
            spec("a4", "Voice Note"),
            spec("a5", "Music Notes")
        )
        val hits = StuffSuperHubSearch.rankMiniApps(
            apps = apps,
            disabledIds = setOf("a5"),
            query = "note"
        )
        assertEquals(listOf("a3", "a2", "a4"), hits.map { it.id })
        assertFalse(hits.any { it.id == "a5" })

        val exactHits = StuffSuperHubSearch.rankMiniApps(apps, emptySet(), "Notes")
        assertEquals("a2", exactHits.first().id)
        assertTrue(StuffSuperHubSearch.rankMiniApps(apps, emptySet(), "   ").isEmpty())
    }

    @Test
    fun resumeBackDecision_instantPopAndDoubleBackPark() {
        // First press on subscreen pops immediately.
        assertEquals(
            StuffResume.BackAction.POP_SUBSCREEN,
            StuffResume.decideBackAction(
                nowMs = 1_000L,
                lastPressMs = 0L,
                previousWasRoot = true,
                isTaskRoot = false
            )
        )
        // Second press within 350ms after non-root pop parks task.
        assertEquals(
            StuffResume.BackAction.PARK_TASK,
            StuffResume.decideBackAction(
                nowMs = 1_250L,
                lastPressMs = 1_000L,
                previousWasRoot = false,
                isTaskRoot = true
            )
        )
        // Press outside 350ms window on root exits cleanly.
        assertEquals(
            StuffResume.BackAction.POP_ROOT,
            StuffResume.decideBackAction(
                nowMs = 2_000L,
                lastPressMs = 1_000L,
                previousWasRoot = false,
                isTaskRoot = true
            )
        )
        // Single Back directly on root pops root without parking.
        assertEquals(
            StuffResume.BackAction.POP_ROOT,
            StuffResume.decideBackAction(
                nowMs = 1_000L,
                lastPressMs = 0L,
                previousWasRoot = true,
                isTaskRoot = true
            )
        )
        // Second press on a nested subscreen still pops subscreen rather than parking.
        assertEquals(
            StuffResume.BackAction.POP_SUBSCREEN,
            StuffResume.decideBackAction(
                nowMs = 1_200L,
                lastPressMs = 1_000L,
                previousWasRoot = false,
                isTaskRoot = false
            )
        )
    }
}
