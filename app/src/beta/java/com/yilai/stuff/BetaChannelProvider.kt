package com.yilai.stuff

import android.content.ContentProvider
import android.content.ContentValues
import android.database.Cursor
import android.net.Uri

/**
 * Puts the beta channel in place before anything else in the process runs.
 *
 * The boot guard provider has to be able to ask the channel whether to crash at process start, and
 * Application.onCreate is far too late for that. Providers are created in initOrder order, so this
 * one is declared ahead of the guard and the channel is installed by the time it looks. Stable
 * ships neither this provider nor a channel that can throw.
 */
class BetaChannelProvider : ContentProvider() {

    override fun onCreate(): Boolean {
        context?.let { ctx -> runCatching { ChannelInstaller.install(ctx) } }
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