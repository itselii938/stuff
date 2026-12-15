package com.yilai.stuff.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rule from item 5: miniOS state has one owner, and it is a field on the app spec rather than a
 * comparison against the id "settings".
 */
class StuffMiniOsPolicyTest {

    private fun spec(id: String, controls: Boolean = false, role: MiniAppRole = MiniAppRole.USER) =
        MiniAppSpec(
            id = id,
            name = id,
            defaultFolder = "System",
            mainActivityClass = "com.example.$id.Main",
            isolatedActivityClass = "com.example.$id.Isolated",
            iconRes = 0,
            role = role,
            controlsMiniOs = controls
        )

    @After
    fun tearDown() {
        MiniAppRegistry.registerAll(emptyList())
    }

    @Test
    fun `the shell has no window in front and may always write`() {
        MiniAppRegistry.registerAll(listOf(spec("settings", controls = true)))
        assertTrue(StuffMiniOsPolicy.canChange(null))
        assertTrue(StuffMiniOsPolicy.canChange(""))
        assertTrue(StuffMiniOsPolicy.canChange("   "))
    }

    @Test
    fun `the controller may write and nothing else may`() {
        MiniAppRegistry.registerAll(
            listOf(
                spec("settings", controls = true, role = MiniAppRole.SYSTEM),
                spec("camera"),
                spec("notes")
            )
        )
        assertTrue(StuffMiniOsPolicy.canChange("settings"))
        assertFalse(StuffMiniOsPolicy.canChange("camera"))
        assertFalse(StuffMiniOsPolicy.canChange("notes"))
    }

    @Test
    fun `an app that is not registered is not allowed`() {
        MiniAppRegistry.registerAll(listOf(spec("settings", controls = true)))
        assertFalse(StuffMiniOsPolicy.canChange("sideloaded.thing"))
    }

    @Test
    fun `no controller registered means only the shell writes`() {
        MiniAppRegistry.registerAll(listOf(spec("camera"), spec("notes")))
        assertTrue(StuffMiniOsPolicy.canChange(null))
        assertFalse(StuffMiniOsPolicy.canChange("camera"))
        assertNull(MiniAppRegistry.miniOsController())
    }

    @Test
    fun `two apps claiming the state fails registration instead of picking one`() {
        val error = assertThrows(IllegalArgumentException::class.java) {
            MiniAppRegistry.registerAll(
                listOf(
                    spec("settings", controls = true),
                    spec("other", controls = true)
                )
            )
        }
        assertTrue(error.message.orEmpty().contains("settings"))
        assertTrue(error.message.orEmpty().contains("other"))
    }

    @Test
    fun `the controller is found by field, not by name`() {
        MiniAppRegistry.registerAll(listOf(spec("preferences", controls = true, role = MiniAppRole.SYSTEM)))
        assertEquals("preferences", MiniAppRegistry.miniOsController()?.id)
        assertTrue(StuffMiniOsPolicy.canChange("preferences"))
        assertFalse(StuffMiniOsPolicy.canChange("settings"))
    }
}