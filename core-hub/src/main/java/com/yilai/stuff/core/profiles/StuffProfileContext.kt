package com.yilai.stuff.core.profiles

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.database.DatabaseErrorHandler
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream

/**
 * Pure path and access-control rules enforced by [StuffProfileContext] and [StuffStorage].
 * Kept Android-free so every rule is unit-tested directly on the JVM.
 */
object StuffStoragePolicy {

    /** Preference files owned exclusively by the boot/profile supervisor, never reachable from profile space. */
    val RESERVED_SYSTEM_PREFS: Set<String> = setOf(
        "stuff_boot_system",
        "stuff_profiles",
        "stuff_session",
        "stuff_crash_sent",
    )

    /** Profile files the per-app ACL blocks on wrapped appId-tagged calls; miniOS and Hub own them. */
    private val MINIOS_ONLY_FILES: Set<String> = setOf(
        "stuff_hub_state.json",
        "stuff_hub_state.json.tmp",
        "stuff_hub_state.bad.json",
        "stuff_live_capsules.json",
        "mini_app_closed.txt",
    )

    /** Vault files owned by a single miniapp (plus miniOS backup, where appId == null). */
    private val EXCLUSIVE_APP_FILES: Map<String, String> = mapOf(
        "passwords.enc" to "passwords",
        "totp.enc" to "authenticator",
    )

    private val PROFILE_PREF_PREFIX_REGEX = Regex("^p_([a-z0-9_]+)__.*")

    fun prefKey(profileId: String, name: String, appId: String? = null): String {
        require(StuffProfileIds.isValid(profileId)) { "Invalid profile id" }
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name.contains("..")) {
            throw SecurityException("Illegal preference name: $name")
        }
        if (name in RESERVED_SYSTEM_PREFS) {
            throw SecurityException("System preference '$name' is not accessible inside profile '$profileId'")
        }
        val existingMatch = PROFILE_PREF_PREFIX_REGEX.matchEntire(name)
        if (existingMatch != null) {
            val targetProfile = existingMatch.groupValues[1]
            if (targetProfile != profileId) {
                throw SecurityException("Cross-profile preference access denied: '$name' from '$profileId'")
            }
            return name
        }
        if (appId != null && (name == "stuff_boot_guard" || name == "stuff_boot_recovery" || name == "stuff_app_health")) {
            throw SecurityException("Miniapp '$appId' cannot access miniOS preference '$name'")
        }
        return "p_${profileId}__$name"
    }

    fun resolveJailedFile(profileRoot: File, subdir: String, relativeName: String, appId: String? = null): File {
        if (relativeName.isBlank() || relativeName.contains("..")) {
            throw SecurityException("Path traversal denied: $relativeName")
        }
        val base = File(profileRoot, subdir).canonicalFile
        val candidate = File(base, relativeName).canonicalFile
        val basePath = base.path.trimEnd(File.separatorChar) + File.separatorChar
        if (candidate.path != base.path && !candidate.path.startsWith(basePath)) {
            throw SecurityException("Path escapes profile root: $relativeName")
        }
        if (appId != null && subdir == "files") {
            val rel = candidate.path.removePrefix(basePath).replace(File.separatorChar, '/')
            enforceFileAcl(rel, appId)
        }
        return candidate
    }

    fun enforceFileAcl(relativePath: String, appId: String) {
        val normalized = relativePath.trimStart('/')
        val topName = normalized.substringBefore('/')
        if (normalized in MINIOS_ONLY_FILES || topName in MINIOS_ONLY_FILES) {
            throw SecurityException("Miniapp '$appId' cannot access miniOS file '$normalized'")
        }
        val owner = EXCLUSIVE_APP_FILES[normalized] ?: EXCLUSIVE_APP_FILES[topName]
        if (owner != null && owner != appId) {
            throw SecurityException("Miniapp '$appId' cannot access '$normalized' owned by '$owner'")
        }
    }

    fun resolveAppSubDir(profileRoot: File, appId: String): File {
        if (!StuffProfileIds.isValid(appId)) {
            throw SecurityException("Invalid appId for storage jail: $appId")
        }
        val appsBase = File(profileRoot, "apps").canonicalFile
        val target = File(appsBase, appId).canonicalFile
        val basePath = appsBase.path.trimEnd(File.separatorChar) + File.separatorChar
        if (!target.path.startsWith(basePath)) {
            throw SecurityException("App storage escapes jail: $appId")
        }
        return target
    }
}

/**
 * Profile-scoped ContextWrapper injected via [attachBaseContext] in Application, miniapp
 * Activities, and Services.
 *
 * Routes files, databases (Room/SQLite), DataStore, caches, and SharedPreferences into
 * `<rawDataDir>/profiles/<profileId>/` (and `p_<profileId>__<name>` for prefs) with canonical
 * path jails on openFileInput, openFileOutput, deleteFile and getDatabasePath.
 *
 * The per-app ACL runs only on those wrapped calls. All miniapps share the app UID, so code that
 * reads `File(context.filesDir, ...)` directly still reaches the other shared files in the
 * profile; this is a profile boundary, not per-app isolation.
 */
class StuffProfileContext(
    base: Context,
    val profileId: String,
    val appId: String? = null,
) : ContextWrapper(base) {

    private val rawDataDir: File = File(StuffSystemContext.unwrap(base).applicationInfo.dataDir)
    val profileRoot: File = File(File(rawDataDir, StuffProfileIds.PROFILES_DIR), profileId).apply { mkdirs() }

    private fun subdir(name: String): File = File(profileRoot, name).apply { mkdirs() }

    override fun getFilesDir(): File = subdir("files")

    override fun getCacheDir(): File = subdir("cache")

    override fun getCodeCacheDir(): File = subdir("code_cache")

    override fun getNoBackupFilesDir(): File = subdir("no_backup")

    override fun getDataDir(): File = profileRoot

    override fun getDir(name: String, mode: Int): File {
        if (name.isBlank() || name.contains('/') || name.contains('\\') || name.contains("..")) {
            throw SecurityException("Illegal dir name: $name")
        }
        return File(profileRoot, "app_$name").apply { mkdirs() }
    }

    override fun openFileInput(name: String): FileInputStream {
        val file = StuffStoragePolicy.resolveJailedFile(profileRoot, "files", name, appId)
        return FileInputStream(file)
    }

    override fun openFileOutput(name: String, mode: Int): FileOutputStream {
        val file = StuffStoragePolicy.resolveJailedFile(profileRoot, "files", name, appId)
        file.parentFile?.mkdirs()
        return FileOutputStream(file, (mode and Context.MODE_APPEND) != 0)
    }

    override fun deleteFile(name: String): Boolean {
        val file = StuffStoragePolicy.resolveJailedFile(profileRoot, "files", name, appId)
        return file.delete()
    }

    override fun fileList(): Array<String> =
        filesDir.list() ?: emptyArray()

    override fun getDatabasePath(name: String): File {
        if (name.startsWith(File.separator)) {
            val canonical = File(name).canonicalFile
            val rootPath = profileRoot.canonicalFile.path.trimEnd(File.separatorChar) + File.separatorChar
            if (!canonical.path.startsWith(rootPath)) {
                throw SecurityException("Cross-profile database path denied: $name")
            }
            canonical.parentFile?.mkdirs()
            return canonical
        }
        val dbFile = StuffStoragePolicy.resolveJailedFile(profileRoot, "databases", name, appId)
        dbFile.parentFile?.mkdirs()
        return dbFile
    }

    override fun openOrCreateDatabase(
        name: String,
        mode: Int,
        factory: SQLiteDatabase.CursorFactory?,
    ): SQLiteDatabase = openOrCreateDatabase(name, mode, factory, null)

    override fun openOrCreateDatabase(
        name: String,
        mode: Int,
        factory: SQLiteDatabase.CursorFactory?,
        errorHandler: DatabaseErrorHandler?,
    ): SQLiteDatabase {
        val dbFile = getDatabasePath(name)
        val flags = SQLiteDatabase.CREATE_IF_NECESSARY or
            if ((mode and Context.MODE_ENABLE_WRITE_AHEAD_LOGGING) != 0) {
                SQLiteDatabase.ENABLE_WRITE_AHEAD_LOGGING
            } else {
                0
            }
        return SQLiteDatabase.openDatabase(dbFile.path, factory, flags, errorHandler)
    }

    override fun deleteDatabase(name: String): Boolean {
        val dbFile = getDatabasePath(name)
        return SQLiteDatabase.deleteDatabase(dbFile)
    }

    override fun databaseList(): Array<String> =
        File(profileRoot, "databases").list() ?: emptyArray()

    override fun getSharedPreferences(name: String, mode: Int): SharedPreferences {
        val scoped = StuffStoragePolicy.prefKey(profileId, name, appId)
        return super.getSharedPreferences(scoped, mode)
    }

    override fun deleteSharedPreferences(name: String): Boolean {
        val scoped = StuffStoragePolicy.prefKey(profileId, name, appId)
        return super.deleteSharedPreferences(scoped)
    }

    companion object {
        /**
         * Wraps [base] into a [StuffProfileContext] for the active profile when running in a user
         * session process. Leaves `:boot` and `:recovery` processes unwrapped.
         */
        fun wrap(base: Context, appId: String? = null): Context {
            StuffSystemContext.init(base)
            if (base is StuffProfileContext && base.appId == appId) return base
            val proc = runCatching { Application.getProcessName() }.getOrDefault("")
            val pkg = base.packageName
            if (proc == "$pkg${StuffProfileIds.BOOT_PROCESS_SUFFIX}" ||
                proc == "$pkg${StuffProfileIds.RECOVERY_PROCESS_SUFFIX}"
            ) {
                return base
            }
            val activeId = StuffSessionStore.activeProfileId(base) ?: return base
            val effectiveAppId = appId ?: extractIsoAppId(proc, pkg)
            val unwrapped = if (base is StuffProfileContext) base.baseContext else base
            return StuffProfileContext(unwrapped, activeId, effectiveAppId)
        }

        fun extractIsoAppId(processName: String, packageName: String): String? {
            val prefix = "$packageName:iso_"
            if (!processName.startsWith(prefix)) return null
            return processName.removePrefix(prefix).takeIf { StuffProfileIds.isValid(it) }
        }
    }
}
