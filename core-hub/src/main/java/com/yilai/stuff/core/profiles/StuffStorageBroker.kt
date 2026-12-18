package com.yilai.stuff.core.profiles

import android.content.Context
import java.io.File

/**
 * miniOS-owned storage broker.
 *
 * Miniapps and platform services ask this broker for profile-jailed roots and per-app sub-roots
 * instead of touching `applicationInfo.dataDir` or raw paths directly.
 */
object StuffStorage {

    /** Private directory inside the active profile jailed to one miniapp (`profiles/<id>/apps/<appId>/`). */
    fun appFilesDir(context: Context, appId: String): File {
        val profileId = StuffSessionStore.activeProfileId(context)
            ?: throw SecurityException("No active profile session")
        val callingApp = (context as? StuffProfileContext)?.appId
        if (callingApp != null && callingApp != appId) {
            throw SecurityException("Miniapp '$callingApp' cannot access storage for '$appId'")
        }
        val root = StuffSystemContext.profileDir(context, profileId)
        return StuffStoragePolicy.resolveAppSubDir(root, appId).apply { mkdirs() }
    }

    /** Active profile's root directory (`<rawDataDir>/profiles/<activeProfileId>`). For miniOS/backup only. */
    fun activeProfileRoot(context: Context): File {
        val profileId = StuffSessionStore.activeProfileId(context) ?: StuffProfileIds.DEFAULT
        return StuffSystemContext.profileDir(context, profileId).apply { mkdirs() }
    }

    /** Active profile's SharedPreferences XML file for a logical preference name (for backup/restore). */
    fun prefFile(context: Context, logicalName: String, profileId: String? = null): File {
        val id = profileId ?: StuffSessionStore.activeProfileId(context) ?: StuffProfileIds.DEFAULT
        val scoped = StuffStoragePolicy.prefKey(id, logicalName)
        return File(File(StuffSystemContext.rawDataDir(context), "shared_prefs"), "$scoped.xml")
    }

    /** Deletes all files, databases, caches, and namespaced prefs belonging strictly to [profileId]. */
    fun deleteProfileStorage(context: Context, profileId: String) {
        require(StuffProfileIds.isValid(profileId)) { "Invalid profile id: $profileId" }
        val profileDir = StuffSystemContext.profileDir(context, profileId)
        if (profileDir.exists()) {
            runCatching { profileDir.deleteRecursively() }
        }
        val prefix = "p_${profileId}__"
        val prefsDir = File(StuffSystemContext.rawDataDir(context), "shared_prefs")
        prefsDir.listFiles()?.forEach { file ->
            if (file.name.startsWith(prefix)) {
                runCatching { file.delete() }
            }
        }
    }

    /** Deletes only settings (prefs + quarantined hub state) for [profileId], preserving user data. */
    fun clearProfileSettings(context: Context, profileId: String, keepLogicalPrefs: Set<String>) {
        require(StuffProfileIds.isValid(profileId)) { "Invalid profile id: $profileId" }
        val prefix = "p_${profileId}__"
        val keepFiles = keepLogicalPrefs.map { "${prefix}${it}.xml" }.toSet()
        val prefsDir = File(StuffSystemContext.rawDataDir(context), "shared_prefs")
        prefsDir.listFiles()?.forEach { file ->
            if (file.name.startsWith(prefix) && file.name !in keepFiles) {
                runCatching { file.delete() }
            }
        }
    }
}
