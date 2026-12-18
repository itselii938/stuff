package com.yilai.stuff.core.profiles

import android.content.Context
import org.json.JSONObject
import java.io.File

/**
 * One-time, crash-resumable migration of legacy single-user Stuff data into `profiles/default/`.
 *
 * Runs inside `:boot` Stage 1 before `StuffHubProvider`, Room DBs, or any miniapp opens.
 * Also wipes any leftover `profiles/guest/` storage on every `:boot` startup so an interrupted
 * Guest session can never leak data.
 */
object StuffLegacyMigrator {

    private const val DONE_MARKER = "migration_v1.done"
    private const val JOURNAL_FILE = "migration_v1.journal"

    /** Files in `<rawDataDir>/files/` that remain system-wide (not moved into `profiles/default/`). */
    private fun isSystemFile(name: String): Boolean = name.startsWith("crash_")

    /** Prefs XML base names in `<rawDataDir>/shared_prefs/` that remain system-wide. */
    private val SYSTEM_PREFS: Set<String> = setOf(
        "stuff_boot_system",
        "stuff_profiles",
        "stuff_session",
        "stuff_crash_sent",
    )

    fun runIfNeeded(context: Context) {
        val rawDataDir = StuffSystemContext.rawDataDir(context)
        migrateDataDir(rawDataDir)
        cleanupStaleGuest(context)
    }

    fun cleanupStaleGuest(context: Context) {
        val session = StuffSessionStore.read(context)
        if (session.activeProfileId != StuffProfileIds.GUEST) {
            StuffStorage.deleteProfileStorage(context, StuffProfileIds.GUEST)
        }
    }

    /**
     * Pure filesystem migration on [rawDataDir] so it can be thoroughly tested on the JVM without
     * Android framework dependencies.
     */
    fun migrateDataDir(rawDataDir: File) {
        val systemDir = File(rawDataDir, StuffProfileIds.SYSTEM_DIR).apply { mkdirs() }
        val doneFile = File(systemDir, DONE_MARKER)
        val profilesFile = File(systemDir, "profiles.json")
        if (doneFile.exists() && profilesFile.exists()) return

        val journal = File(systemDir, JOURNAL_FILE)
        runCatching { journal.writeText("started=${System.currentTimeMillis()}\n") }

        val defaultRoot = File(File(rawDataDir, StuffProfileIds.PROFILES_DIR), StuffProfileIds.DEFAULT)
        val targetFiles = File(defaultRoot, "files").apply { mkdirs() }
        val targetDbs = File(defaultRoot, "databases").apply { mkdirs() }
        val targetNoBackup = File(defaultRoot, "no_backup").apply { mkdirs() }

        // 1. Move legacy files/ entries (excluding system files and any nested profiles/system dir).
        val legacyFiles = File(rawDataDir, "files")
        if (legacyFiles.isDirectory) {
            legacyFiles.listFiles()?.forEach { entry ->
                if (isSystemFile(entry.name)) return@forEach
                if (entry.name == StuffProfileIds.SYSTEM_DIR || entry.name == StuffProfileIds.PROFILES_DIR) return@forEach
                moveEntry(entry, File(targetFiles, entry.name))
            }
        }

        // 2. Move legacy databases/ entries (including -wal and -shm companions).
        val legacyDbs = File(rawDataDir, "databases")
        if (legacyDbs.isDirectory) {
            legacyDbs.listFiles()?.forEach { entry ->
                moveEntry(entry, File(targetDbs, entry.name))
            }
        }

        // 3. Move legacy no_backup/ entries (excluding androidx work/system markers if needed).
        val legacyNoBackup = File(rawDataDir, "no_backup")
        if (legacyNoBackup.isDirectory) {
            legacyNoBackup.listFiles()?.forEach { entry ->
                if (entry.name.startsWith("androidx.work")) return@forEach
                moveEntry(entry, File(targetNoBackup, entry.name))
            }
        }

        // 4. Rename legacy shared_prefs/*.xml -> p_default__<name>.xml (skipping system and already-scoped prefs).
        val legacyPrefs = File(rawDataDir, "shared_prefs")
        if (legacyPrefs.isDirectory) {
            legacyPrefs.listFiles()?.forEach { entry ->
                if (!entry.isFile || !entry.name.endsWith(".xml")) return@forEach
                val base = entry.name.removeSuffix(".xml")
                if (base in SYSTEM_PREFS) return@forEach
                if (base.startsWith("p_") && base.contains("__")) return@forEach
                val dest = File(legacyPrefs, "p_${StuffProfileIds.DEFAULT}__${entry.name}")
                if (!dest.exists()) {
                    moveEntry(entry, dest)
                }
            }
        }

        // 5. Seed profiles.json if not already present, reading existing accountDisplayName if available.
        if (!profilesFile.exists()) {
            val ownerName = readLegacyOwnerName(File(targetFiles, "stuff_hub_state.json")) ?: "Owner"
            val state = StuffProfileRegistryState.defaultState(ownerName = ownerName)
            val tmp = File(systemDir, "profiles.json.tmp")
            tmp.writeText(state.toJson().toString())
            if (!tmp.renameTo(profilesFile)) {
                profilesFile.writeText(state.toJson().toString())
                tmp.delete()
            }
        }

        runCatching { doneFile.writeText("v1\n") }
        runCatching { journal.delete() }
    }

    private fun readLegacyOwnerName(hubStateFile: File): String? {
        if (!hubStateFile.isFile) return null
        return runCatching {
            val obj = JSONObject(hubStateFile.readText())
            obj.optString("accountDisplayName").trim().takeIf { it.isNotBlank() }
                ?: obj.optString("accountUsername").trim().takeIf { it.isNotBlank() }
        }.getOrNull()
    }

    private fun moveEntry(src: File, dst: File) {
        if (!src.exists()) return
        if (dst.exists()) {
            if (src.isDirectory && dst.isDirectory) {
                src.listFiles()?.forEach { child -> moveEntry(child, File(dst, child.name)) }
                if (src.listFiles().isNullOrEmpty()) runCatching { src.delete() }
            }
            return
        }
        dst.parentFile?.mkdirs()
        if (src.renameTo(dst)) return
        // Cross-mount or directory fallback: copy then delete.
        runCatching {
            if (src.isDirectory) {
                src.copyRecursively(dst, overwrite = false)
                src.deleteRecursively()
            } else {
                src.copyTo(dst, overwrite = false)
                src.delete()
            }
        }
    }
}
