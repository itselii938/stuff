package com.eli.launcher

import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle

/**
 * Third-party home screen widgets. One fixed host id keeps allocated appWidgetIds
 * stable across reboots, so only the ids we placed need to be persisted (as
 * WidgetPosition entries with "aw:" ids in SettingsRepository).
 */
object AppWidgetBridge {
    private const val HOST_ID = 0x53545546 // "STUF"

    /**
     * App widget id whose bind/configure round trip is still open. Lives outside any activity so
     * the id survives the settings screen being destroyed behind the system's bind dialog.
     */
    @Volatile
    var pendingAddId: Int = -1

    private var host: AppWidgetHost? = null

    private fun host(context: Context): AppWidgetHost {
        host?.let { return it }
        return AppWidgetHost(context.applicationContext, HOST_ID).also { host = it }
    }

    fun startListening(context: Context) {
        runCatching { host(context).startListening() }
    }

    fun stopListening(context: Context) {
        runCatching { host(context).stopListening() }
    }

    fun installedProviders(context: Context): List<AppWidgetProviderInfo> =
        AppWidgetManager.getInstance(context).installedProviders
            .sortedBy { it.loadLabel(context.packageManager).toString().lowercase() }

    fun allocateId(context: Context): Int = host(context).allocateAppWidgetId()

    fun deleteId(context: Context, appWidgetId: Int) {
        runCatching { host(context).deleteAppWidgetId(appWidgetId) }
    }

    fun bindAllowed(context: Context, appWidgetId: Int, provider: ComponentName): Boolean =
        runCatching {
            AppWidgetManager.getInstance(context).bindAppWidgetIdIfAllowed(appWidgetId, provider)
        }.getOrDefault(false)

    /** System bind confirmation screen, for when bindAppWidgetIdIfAllowed is refused. */
    fun bindIntent(appWidgetId: Int, provider: ComponentName): Intent =
        Intent(AppWidgetManager.ACTION_APPWIDGET_BIND).apply {
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER, provider)
        }

    fun configureIntent(context: Context, appWidgetId: Int): Intent? {
        val info = providerInfo(context, appWidgetId) ?: return null
        val configure = info.configure ?: return null
        return Intent(AppWidgetManager.ACTION_APPWIDGET_CONFIGURE).apply {
            component = configure
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
        }
    }

    fun providerInfo(context: Context, appWidgetId: Int): AppWidgetProviderInfo? =
        runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId) }.getOrNull()

    fun createView(context: Context, appWidgetId: Int): AppWidgetHostView? {
        val info = providerInfo(context, appWidgetId) ?: return null
        return runCatching {
            host(context).createView(context, appWidgetId, info).apply {
                setAppWidget(appWidgetId, info)
                updateAppWidgetOptions(Bundle())
            }
        }.getOrNull()
    }

    fun widgetLabel(context: Context, appWidgetId: Int): String {
        val info = providerInfo(context, appWidgetId)
        return info?.loadLabel(context.packageManager)?.toString()
            ?: info?.provider?.shortClassName
            ?: "Widget"
    }
}
