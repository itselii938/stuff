package com.yilai.minios

import android.app.Activity
import android.appwidget.AppWidgetHost
import android.appwidget.AppWidgetHostView
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.SizeF
import android.view.MotionEvent
import android.view.ViewConfiguration
import kotlin.math.abs

/**
 * HostView subclass that detects long-presses before interactive child Views swallow touch events.
 */
class StuffAppWidgetHostView(context: Context) : AppWidgetHostView(context) {
    var onLongPress: (() -> Unit)? = null
    private var downX = 0f
    private var downY = 0f
    private var longPressed = false
    private val handler = Handler(Looper.getMainLooper())
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private val longPressTimeout = ViewConfiguration.getLongPressTimeout().toLong()
    private val longPressRunnable = Runnable {
        longPressed = true
        onLongPress?.invoke()
    }

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.x
                downY = ev.y
                longPressed = false
                handler.removeCallbacks(longPressRunnable)
                if (onLongPress != null) {
                    handler.postDelayed(longPressRunnable, longPressTimeout)
                }
            }
            MotionEvent.ACTION_MOVE -> {
                if (abs(ev.x - downX) > touchSlop || abs(ev.y - downY) > touchSlop) {
                    handler.removeCallbacks(longPressRunnable)
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                handler.removeCallbacks(longPressRunnable)
                if (longPressed) return true
            }
        }
        return super.onInterceptTouchEvent(ev)
    }
}

/**
 * Third-party home screen widgets. One fixed host id keeps allocated appWidgetIds
 * stable across reboots, so only the ids we placed need to be persisted (as
 * WidgetPosition entries with "aw:" ids in SettingsRepository).
 */
object AppWidgetBridge {
    private const val HOST_ID = 0x53545546 // "STUF"
    private const val PREFS = "stuff_widget_bridge"
    private const val KEY_PENDING_ADD_ID = "pending_add_id"

    @Volatile
    private var pendingAddIdCache: Int = Int.MIN_VALUE

    fun getPendingAddId(context: Context): Int {
        if (pendingAddIdCache != Int.MIN_VALUE) return pendingAddIdCache
        val stored = context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getInt(KEY_PENDING_ADD_ID, -1)
        pendingAddIdCache = stored
        return stored
    }

    fun setPendingAddId(context: Context, id: Int) {
        pendingAddIdCache = id
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putInt(KEY_PENDING_ADD_ID, id)
            .apply()
    }

    private var host: AppWidgetHost? = null

    private fun host(context: Context): AppWidgetHost {
        host?.let { return it }
        val appCtx = context.applicationContext
        return object : AppWidgetHost(appCtx, HOST_ID) {
            override fun onCreateView(
                context: Context,
                appWidgetId: Int,
                appWidget: AppWidgetProviderInfo?
            ): AppWidgetHostView = StuffAppWidgetHostView(context)
        }.also { host = it }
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

    fun launchConfigure(activity: Activity, appWidgetId: Int, requestCode: Int): Boolean {
        return runCatching {
            host(activity).startAppWidgetConfigureActivityForResult(
                activity,
                appWidgetId,
                0,
                requestCode,
                null
            )
            true
        }.getOrDefault(false)
    }

    fun providerInfo(context: Context, appWidgetId: Int): AppWidgetProviderInfo? =
        runCatching { AppWidgetManager.getInstance(context).getAppWidgetInfo(appWidgetId) }.getOrNull()

    fun createView(
        context: Context,
        appWidgetId: Int,
        widthDp: Float = 300f,
        heightDp: Float = 180f,
    ): AppWidgetHostView? {
        val info = providerInfo(context, appWidgetId) ?: return null
        return runCatching {
            host(context).createView(context, appWidgetId, info).apply {
                setAppWidget(appWidgetId, info)
                updateSize(this, widthDp, heightDp)
            }
        }.getOrNull()
    }

    fun updateSize(hostView: AppWidgetHostView, widthDp: Float, heightDp: Float) {
        runCatching {
            hostView.updateAppWidgetSize(
                Bundle(),
                listOf(SizeF(widthDp.coerceAtLeast(40f), heightDp.coerceAtLeast(40f)))
            )
        }
    }

    fun widgetLabel(context: Context, appWidgetId: Int): String {
        val info = providerInfo(context, appWidgetId)
        return info?.loadLabel(context.packageManager)?.toString()
            ?: info?.provider?.shortClassName
            ?: "Widget"
    }
}
