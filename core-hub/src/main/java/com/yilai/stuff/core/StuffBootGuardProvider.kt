package com.yilai.stuff.core

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri

/**
 * Runs before [android.app.Application.onCreate] in every process, which is the earliest code
 * Stuff can execute. Its jobs are to let the boot guard write its attempt counter and install the
 * crash handler before any of the real start-up work has a chance to throw, so a crash in provider
 * setup, registry building, telemetry or push scheduling is still remembered instead of vanishing.
 *
 * It stores nothing but counters in its own prefs file and never reads app data.
 */
class StuffBootGuardProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        val ctx = context ?: return true
        // The handler first. A death at this layer has to be caught by us, or it is the platform that
        // handles it: the app closes with nothing recorded and nothing relaunched, which is the one
        // outcome the whole design exists to prevent.
        runCatching { StuffBootGate.onProviderCreate(ctx) }
        // Not wrapped in runCatching, on purpose: an armed crash injector has to kill the process
        // here exactly as a real fault would, before the guard gets to soften anything.
        StuffChannels.current.onStartupStage(StuffStartupStage.PROCESS_START)
        runCatching { StuffBootGate.onProcessCreate(ctx) }
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? = null

    override fun getType(uri: Uri): String? = null

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = 0
}
