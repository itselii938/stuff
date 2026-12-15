package com.yilai.stuff.channel

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Update mechanics belong with the only build that has an update server. */
class StuffOtaUpdaterTest {

    @Test
    fun extractApkFromZip_extractsValidApkAndRejectsPathTraversal() {
        val tempDir = java.nio.file.Files.createTempDirectory("stuff_ota_zip_test").toFile()
        try {
            val zipFile = java.io.File(tempDir, "app.apk.zip")
            java.util.zip.ZipOutputStream(zipFile.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("META-INF/note.txt"))
                zos.write("ignore".toByteArray())
                zos.closeEntry()
                zos.putNextEntry(java.util.zip.ZipEntry("app.apk"))
                zos.write("fake-apk-payload".toByteArray())
                zos.closeEntry()
            }
            val destApk = java.io.File(tempDir, "extracted.apk")
            val out = StuffOtaUpdater.extractApkFromZip(zipFile, destApk)
            assertEquals("fake-apk-payload", out?.readText())
            assertTrue(StuffOtaUpdater.isZipArchive(zipFile))
            assertFalse(StuffOtaUpdater.isApkArchive(zipFile))

            val unsafeZip = java.io.File(tempDir, "unsafe.apk.zip")
            java.util.zip.ZipOutputStream(unsafeZip.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("../evil.apk"))
                zos.write("bad".toByteArray())
                zos.closeEntry()
            }
            assertEquals(null, StuffOtaUpdater.extractApkFromZip(unsafeZip, java.io.File(tempDir, "unsafe.apk")))
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun prepareApk_acceptsWrappedAndBareApks() {
        val tempDir = java.nio.file.Files.createTempDirectory("stuff_prepare_apk").toFile()
        try {
            fun apkBytes(): ByteArray {
                val out = java.io.ByteArrayOutputStream()
                java.util.zip.ZipOutputStream(out).use { zos ->
                    zos.putNextEntry(java.util.zip.ZipEntry("AndroidManifest.xml"))
                    zos.write("manifest".toByteArray())
                    zos.closeEntry()
                    zos.putNextEntry(java.util.zip.ZipEntry("classes.dex"))
                    zos.write(ByteArray(256))
                    zos.closeEntry()
                }
                return out.toByteArray()
            }

            val bare = java.io.File(tempDir, "bare.apk").apply { writeBytes(apkBytes()) }
            val bareOut = StuffOtaUpdater.prepareApk(bare, java.io.File(tempDir, "bare_ready.apk"))
            assertTrue(StuffOtaUpdater.isApkArchive(bareOut))

            val wrapped = java.io.File(tempDir, "wrapped.apk.zip")
            java.util.zip.ZipOutputStream(wrapped.outputStream()).use { zos ->
                zos.putNextEntry(java.util.zip.ZipEntry("app.apk"))
                zos.write(apkBytes())
                zos.closeEntry()
            }
            val wrappedOut = StuffOtaUpdater.prepareApk(wrapped, java.io.File(tempDir, "wrapped_ready.apk"))
            assertTrue(StuffOtaUpdater.isApkArchive(wrappedOut))

            val page = java.io.File(tempDir, "portal.html").apply { writeText("<html>blocked</html>") }
            var rejected = false
            try {
                StuffOtaUpdater.prepareApk(page, java.io.File(tempDir, "page.apk"))
            } catch (_: IllegalStateException) {
                rejected = true
            }
            assertTrue(rejected)
        } finally {
            tempDir.deleteRecursively()
        }
    }

    @Test
    fun parseDeltas_readsSeveralPreviousVersionsAndFallsBackToLegacyDelta() {
        val multi = org.json.JSONObject(
            """
            {
              "deltas": [
                {"fromVersionCode": 132, "url": "https://files.wogongzuo.dev/com.yilai.stuff.beta/1.7.0-beta15/delta-132.patch?v=aaa", "sha256": "b", "fileSize": 700},
                {"fromVersionCode": 134, "url": "https://files.wogongzuo.dev/com.yilai.stuff.beta/1.7.0-beta15/delta-134.patch?v=ccc", "sha256": "a", "fileSize": 500},
                {"fromVersionCode": 0, "url": "https://files.wogongzuo.dev/ignored.patch"},
                {"fromVersionCode": 130, "url": "not a url"}
              ]
            }
            """.trimIndent()
        )
        val deltas = StuffOtaUpdater.parseDeltas(multi, "https://files.wogongzuo.dev")
        assertEquals(listOf(134, 132), deltas.map { it.fromVersionCode })

        val release = StuffOtaRelease(
            versionName = "1.7.0-beta15",
            versionCode = 135,
            apkUrl = "https://files.wogongzuo.dev/com.yilai.stuff.beta/1.7.0-beta15/app.apk.zip",
            changelog = "",
            deltas = deltas
        )
        assertEquals(132, StuffOtaUpdater.pickDelta(release, 132)?.fromVersionCode)
        assertEquals(500L, StuffOtaUpdater.pickDelta(release, 134)?.size)
        assertEquals(null, StuffOtaUpdater.pickDelta(release, 120))

        val legacy = org.json.JSONObject(
            """{"delta": {"fromVersionCode": 134, "url": "https://files.wogongzuo.dev/d.patch", "sha256": "x", "size": 42}}"""
        )
        val one = StuffOtaUpdater.parseDeltas(legacy, "https://files.wogongzuo.dev")
        assertEquals(1, one.size)
        assertEquals(42L, one[0].size)
    }

    @Test
    fun otaUrlsAreNormalisedAndValidated() {
        assertEquals(
            StuffOtaUpdater.DEFAULT_PROXY_BASE,
            StuffOtaUpdater.normaliseBaseUrl("not a url", StuffOtaUpdater.DEFAULT_PROXY_BASE)
        )
        assertEquals(
            StuffOtaUpdater.DEFAULT_PROXY_BASE,
            StuffOtaUpdater.normaliseBaseUrl("ftp://example.com", StuffOtaUpdater.DEFAULT_PROXY_BASE)
        )
        assertEquals(
            "http://127.0.0.1:3001",
            StuffOtaUpdater.normaliseBaseUrl(" http://127.0.0.1:3001/ ", StuffOtaUpdater.DEFAULT_PROXY_BASE)
        )
        assertEquals(
            "https://files.wogongzuo.dev/com.yilai.stuff.beta/app.apk.zip",
            StuffOtaUpdater.resolveUrl("/com.yilai.stuff.beta/app.apk.zip", "https://files.wogongzuo.dev/")
        )
        assertEquals(null, StuffOtaUpdater.resolveUrl("javascript:alert(1)", "https://files.wogongzuo.dev"))
        assertEquals(null, StuffOtaUpdater.resolveUrl("relative/path.zip", "https://files.wogongzuo.dev"))
    }
}
