package com.yilai.stuff.core.profiles

import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import java.io.File

/**
 * Explicit escape hatch to the raw unwrapped Android Context for system-level subsystems only:
 * boot gate, profile registry, session store, crash log, and legacy migration.
 *
 * Miniapps under the apps directory are forbidden from importing or calling this (enforced by check_design.sh).
 */
object StuffSystemContext {

    @Volatile
    private var rawBase: Context? = null

    fun init(base: Context) {
        if (rawBase == null) {
            rawBase = unwrap(base)
        }
    }

    fun unwrap(context: Context): Context {
        var cur: Context = context
        var guard = 0
        while (cur is ContextWrapper && guard < 16) {
            if (cur is StuffProfileContext) {
                cur = cur.baseContext
            } else {
                val app = runCatching { cur.applicationContext }.getOrNull()
                if (app is StuffProfileContext) {
                    cur = app.baseContext
                } else {
                    break
                }
            }
            guard++
        }
        return rawBase ?: cur
    }

    fun rawDataDir(context: Context): File = File(unwrap(context).applicationInfo.dataDir)

    fun systemDir(context: Context): File =
        File(rawDataDir(context), StuffProfileIds.SYSTEM_DIR).apply { mkdirs() }

    fun profilesRootDir(context: Context): File =
        File(rawDataDir(context), StuffProfileIds.PROFILES_DIR).apply { mkdirs() }

    fun profileDir(context: Context, profileId: String): File {
        require(StuffProfileIds.isValid(profileId)) { "Invalid profile id: $profileId" }
        return File(profilesRootDir(context), profileId)
    }

    fun systemPrefs(context: Context, name: String): SharedPreferences =
        unwrap(context).getSharedPreferences(name, Context.MODE_PRIVATE)
}
