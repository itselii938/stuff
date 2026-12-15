package com.yilai.stuff.core

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

class StuffCapabilityTest {

    private fun spec(id: String, capabilities: List<StuffCapability> = emptyList()) = MiniAppSpec(
        id = id,
        name = id,
        defaultFolder = "System",
        mainActivityClass = "com.eli.$id.MainActivity",
        isolatedActivityClass = "com.yilai.stuff.${id}IsolatedActivity",
        iconRes = 0,
        capabilities = capabilities,
    )

    @After
    fun tearDown() {
        MiniAppRegistry.registerAll(emptyList())
    }

    @Test
    fun `a capability key cannot collide with a permission group`() {
        // Both live in the same decision map, so the prefix is the only thing keeping them apart.
        assertEquals("cap:diagnostics", StuffCapabilities.key(StuffCapability.DIAGNOSTICS))
        assertEquals(null, StuffPermissionGroup.byId("cap:diagnostics"))
    }

    @Test
    fun `only the app that declared it declares it`() {
        MiniAppRegistry.registerAll(
            listOf(
                spec("feedback", listOf(StuffCapability.DIAGNOSTICS)),
                spec("notes"),
            )
        )
        assertEquals(listOf(StuffCapability.DIAGNOSTICS), StuffCapabilities.declared("feedback"))
        assertEquals(emptyList<StuffCapability>(), StuffCapabilities.declared("notes"))
        // An app id nobody registered declares nothing rather than everything.
        assertEquals(emptyList<StuffCapability>(), StuffCapabilities.declared("does-not-exist"))
        assertEquals(listOf("feedback"), StuffCapabilities.declaringApps().map { it.id })
    }

    @Test
    fun `every capability has a distinct id`() {
        val ids = StuffCapability.entries.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
        assertEquals(StuffCapability.DIAGNOSTICS, StuffCapability.byId("diagnostics"))
    }
}
