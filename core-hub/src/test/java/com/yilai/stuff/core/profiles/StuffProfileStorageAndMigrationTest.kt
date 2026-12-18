package com.yilai.stuff.core.profiles

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StuffProfileStorageAndMigrationTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun prefKeyScopesByProfileAndBlocksSystemOrCrossProfile() {
        assertEquals("p_default__weather", StuffStoragePolicy.prefKey("default", "weather"))
        assertEquals("p_p_work__clock_prefs", StuffStoragePolicy.prefKey("p_work", "clock_prefs", appId = "clock"))
        // Already-prefixed own profile passes through.
        assertEquals("p_default__weather", StuffStoragePolicy.prefKey("default", "p_default__weather"))
    }

    @Test(expected = SecurityException::class)
    fun prefKeyBlocksCrossProfilePrefix() {
        StuffStoragePolicy.prefKey("p_work", "p_default__weather", appId = "weather")
    }

    @Test(expected = SecurityException::class)
    fun prefKeyBlocksReservedSystemPrefs() {
        StuffStoragePolicy.prefKey("default", "stuff_boot_system")
    }

    @Test(expected = SecurityException::class)
    fun prefKeyBlocksMiniAppReadingBootGuardPrefs() {
        StuffStoragePolicy.prefKey("default", "stuff_boot_guard", appId = "notes")
    }

    @Test(expected = SecurityException::class)
    fun jailedFileRejectsPathTraversal() {
        val root = tempFolder.newFolder("profiles", "default")
        StuffStoragePolicy.resolveJailedFile(root, "files", "../../other/secret.txt", appId = "notes")
    }

    @Test(expected = SecurityException::class)
    fun miniAppCannotOpenHubStateFile() {
        val root = tempFolder.newFolder("profiles", "default")
        StuffStoragePolicy.resolveJailedFile(root, "files", "stuff_hub_state.json", appId = "notes")
    }

    @Test(expected = SecurityException::class)
    fun miniAppCannotOpenAnotherAppsVault() {
        val root = tempFolder.newFolder("profiles", "default")
        StuffStoragePolicy.resolveJailedFile(root, "files", "passwords.enc", appId = "notes")
    }

    @Test
    fun ownerAppCanOpenItsOwnVaultAndSubDir() {
        val root = tempFolder.newFolder("profiles", "default")
        val f = StuffStoragePolicy.resolveJailedFile(root, "files", "passwords.enc", appId = "passwords")
        assertTrue(f.path.endsWith("files/passwords.enc"))
        val appDir = StuffStoragePolicy.resolveAppSubDir(root, "notes")
        assertTrue(appDir.path.endsWith("apps/notes"))
    }

    @Test
    fun legacyMigratorMovesUserDataIntoDefaultProfileAndLeavesSystemFilesAtRoot() {
        val raw = tempFolder.newFolder("data_dir")
        val filesDir = File(raw, "files").apply { mkdirs() }
        val dbsDir = File(raw, "databases").apply { mkdirs() }
        val prefsDir = File(raw, "shared_prefs").apply { mkdirs() }

        File(filesDir, "stuff_hub_state.json").writeText("""{"accountDisplayName":"Eli"}""")
        File(filesDir, "notes").apply { mkdirs() }.let { File(it, "n1.md").writeText("hello") }
        File(filesDir, "passwords.enc").writeText("sealed")
        File(filesDir, "crash_history.json").writeText("[]")
        File(dbsDir, "local_chats.db").writeText("sqlite")
        File(prefsDir, "weather.xml").writeText("<map/>")
        File(prefsDir, "stuff_boot_guard.xml").writeText("<map/>")
        File(prefsDir, "stuff_crash_sent.xml").writeText("<map/>")

        StuffLegacyMigrator.migrateDataDir(raw)

        val defaultRoot = File(raw, "profiles/default")
        assertTrue(File(defaultRoot, "files/stuff_hub_state.json").isFile)
        assertEquals("hello", File(defaultRoot, "files/notes/n1.md").readText())
        assertTrue(File(defaultRoot, "files/passwords.enc").isFile)
        assertTrue(File(defaultRoot, "databases/local_chats.db").isFile)
        assertTrue(File(prefsDir, "p_default__weather.xml").isFile)
        assertTrue(File(prefsDir, "p_default__stuff_boot_guard.xml").isFile)

        // System files remain untouched at root.
        assertTrue(File(filesDir, "crash_history.json").isFile)
        assertTrue(File(prefsDir, "stuff_crash_sent.xml").isFile)
        assertFalse(File(defaultRoot, "files/crash_history.json").exists())

        // Registry seeded with Owner name from legacy hub state.
        val regFile = File(raw, "stuff_system/profiles.json")
        assertTrue(regFile.isFile)
        assertTrue(regFile.readText().contains("\"Eli\""))

        // Idempotent on second run.
        StuffLegacyMigrator.migrateDataDir(raw)
        assertEquals("hello", File(defaultRoot, "files/notes/n1.md").readText())
    }
}
