package com.yilai.stuff.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MiniAppRegistryRevisionTest {

    private fun spec(id: String, role: MiniAppRole = MiniAppRole.USER) =
        MiniAppSpec(
            id = id,
            name = id,
            defaultFolder = "System",
            mainActivityClass = "com.example.$id.Main",
            isolatedActivityClass = "com.example.$id.Isolated",
            iconRes = 0,
            role = role
        )

    @After
    fun tearDown() {
        MiniAppRegistry.registerAll(emptyList())
    }

    @Test
    fun `revision moves when the app list changes`() {
        MiniAppRegistry.registerAll(listOf(spec("a")))
        val before = MiniAppRegistry.revision.value
        MiniAppRegistry.registerAll(listOf(spec("a"), spec("b", MiniAppRole.SIDELOADED)))
        assertTrue(MiniAppRegistry.revision.value > before)
    }

    @Test
    fun `revision does not move when the same list is registered again`() {
        val apps = listOf(spec("a"), spec("b"))
        MiniAppRegistry.registerAll(apps)
        val before = MiniAppRegistry.revision.value
        MiniAppRegistry.registerAll(apps)
        assertEquals(before, MiniAppRegistry.revision.value)
    }

    @Test
    fun `sideloaded apps are listed and can be switched off`() {
        MiniAppRegistry.registerAll(
            listOf(
                spec("settings", MiniAppRole.SYSTEM),
                spec("notes", MiniAppRole.USER),
                spec("dev.probe", MiniAppRole.SIDELOADED)
            )
        )
        assertTrue(MiniAppRegistry.userFacingApps().any { it.id == "dev.probe" })
        assertTrue(MiniAppRegistry.drawerApps().any { it.id == "dev.probe" })
        assertEquals(
            setOf("notes", "dev.probe"),
            MiniAppRegistry.effectiveDisabledIds(setOf("notes", "dev.probe", "settings"))
        )
    }
}
