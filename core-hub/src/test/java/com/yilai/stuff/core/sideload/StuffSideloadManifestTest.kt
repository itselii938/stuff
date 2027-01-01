package com.yilai.stuff.core.sideload

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StuffSideloadManifestTest {

    @Test
    fun `parse valid web manifest filters allowed capabilities`() {
        val raw = """
            {
              "id": "demo.pad",
              "name": "Demo Pad",
              "version": "1.2.0",
              "kind": "web",
              "entry": "app/index.html",
              "capabilities": ["storage", "theme", "haptics", "clipboard", "capsule", "ai", "immersion", "root_shell"]
            }
        """.trimIndent()
        val parsed = StuffSideloadManifest.parse(raw)
        assertNotNull(parsed)
        assertEquals("demo.pad", parsed!!.id)
        assertEquals(
            setOf("storage", "theme", "haptics", "clipboard", "capsule", "immersion"),
            parsed.capabilities,
        )
    }

    @Test
    fun `ai capability is rejected because the bridge has no ai method`() {
        val raw = """
            {
              "id": "demo.ai",
              "name": "Demo AI",
              "capabilities": ["ai"]
            }
        """.trimIndent()
        val parsed = StuffSideloadManifest.parse(raw)
        assertNotNull(parsed)
        assertEquals(emptySet<String>(), parsed!!.capabilities)
    }

    @Test
    fun `rejects invalid id and path traversal entry`() {
        assertNull(
            StuffSideloadManifest.parse("""{"id":"../bad","name":"Bad","entry":"index.html"}""")
        )
        assertNull(
            StuffSideloadManifest.parse("""{"id":"ok.app","name":"Bad","entry":"../secret.html"}""")
        )
        assertNull(
            StuffSideloadManifest.parse("""{"id":"ok.app","name":"Bad","entry":"/etc/passwd"}""")
        )
    }

    @Test
    fun `apk manifest requires packageName`() {
        assertNull(
            StuffSideloadManifest.parse("""{"id":"apk.test","name":"Test","kind":"apk"}""")
        )
        val ok = StuffSideloadManifest.parse(
            """{"id":"apk.test","name":"Test","kind":"apk","packageName":"com.example.test","certSha256":"abcd"}"""
        )
        assertNotNull(ok)
        assertEquals("com.example.test", ok!!.packageName)
    }

    @Test
    fun `uninstall guard rejects traversal and slot picker reuses lowest hole`() {
        val root = java.io.File(System.getProperty("java.io.tmpdir"), "stuff_sideload_test")
        assertEquals(false, StuffSideloadStore.isSafeUninstallTarget(root, "../escape"))
        assertEquals(false, StuffSideloadStore.isSafeUninstallTarget(root, ""))
        assertEquals(false, StuffSideloadStore.isSafeUninstallTarget(root, "a/b"))
        assertEquals(true, StuffSideloadStore.isSafeUninstallTarget(root, "demo.pad"))

        assertEquals(0, StuffSideloadStore.pickLowestUnusedSlot(emptySet()))
        assertEquals(1, StuffSideloadStore.pickLowestUnusedSlot(setOf(0, 2, 3)))
        assertEquals(0, StuffSideloadStore.pickLowestUnusedSlot(setOf(0, 1, 2, 3)))
    }
}
