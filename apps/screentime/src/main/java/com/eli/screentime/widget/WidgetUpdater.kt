package com.eli.screentime.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.view.View
import android.widget.RemoteViews
import androidx.core.content.ContextCompat
import com.eli.screentime.MainActivity
import com.eli.screentime.R
import com.eli.screentime.ScreenTimeApp
import com.eli.screentime.data.db.TimeUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

object WidgetUpdater {

    const val ACTION_TOGGLE_FOCUS = "com.eli.screentime.ACTION_WIDGET_TOGGLE_FOCUS"

    suspend fun updateAll(context: Context) = withContext(Dispatchers.IO) {
        val app = context.applicationContext as? ScreenTimeApp ?: return@withContext
        if (!app.isUserUnlocked()) return@withContext

        val manager = AppWidgetManager.getInstance(context)
        val compactIds = manager.getAppWidgetIds(ComponentName(context, CompactScreenTimeWidget::class.java))
        val mediumIds = manager.getAppWidgetIds(ComponentName(context, MediumScreenTimeWidget::class.java))
        if (compactIds.isEmpty() && mediumIds.isEmpty()) return@withContext

        val settings = app.settingsStore.getSettings()
        val summary = app.usageRepository.getTodaySummary(forceSyncToday = true)
        val goalMillis = settings.dailyGoalMinutes.coerceAtLeast(1) * 60_000L
        val progress = (summary.totalMillis.toFloat() / goalMillis.toFloat()).coerceIn(0f, 1f)
        val overGoal = summary.totalMillis > goalMillis
        val ringBitmap = renderProgressRing(context, progress, overGoal)
        val totalText = TimeUtils.formatDuration(summary.totalMillis)
        val goalText = "Goal ${TimeUtils.formatMinutes(settings.dailyGoalMinutes)}"
        val openAppIntent = PendingIntent.getActivity(
            context,
            7100,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        if (compactIds.isNotEmpty()) {
            val views = RemoteViews(context.packageName, R.layout.widget_compact).apply {
                setImageViewBitmap(R.id.widget_ring_image, ringBitmap)
                setTextViewText(R.id.widget_total_time, totalText)
                setTextViewText(R.id.widget_goal_caption, goalText)
                setOnClickPendingIntent(R.id.widget_compact_root, openAppIntent)
            }
            for (id in compactIds) {
                manager.updateAppWidget(id, views)
            }
        }

        if (mediumIds.isNotEmpty()) {
            val activeFocus = settings.activeFocusSession?.takeIf { it.isActive() }
            val focusLabel = if (activeFocus != null) {
                "Stop Focus (${TimeUtils.formatDuration(activeFocus.remainingMillis())})"
            } else {
                "Focus 30m"
            }
            val toggleIntent = PendingIntent.getBroadcast(
                context,
                7101,
                Intent(context, MediumScreenTimeWidget::class.java).apply {
                    action = ACTION_TOGGLE_FOCUS
                },
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
            )

            val topApps = summary.apps.filterNot { it.isExcluded }.take(3)
            val rowIds = listOf(
                Triple(R.id.widget_row_1, R.id.widget_app_icon_1, Pair(R.id.widget_app_name_1, R.id.widget_app_time_1)),
                Triple(R.id.widget_row_2, R.id.widget_app_icon_2, Pair(R.id.widget_app_name_2, R.id.widget_app_time_2)),
                Triple(R.id.widget_row_3, R.id.widget_app_icon_3, Pair(R.id.widget_app_name_3, R.id.widget_app_time_3))
            )

            val views = RemoteViews(context.packageName, R.layout.widget_medium).apply {
                setImageViewBitmap(R.id.widget_medium_ring, ringBitmap)
                setTextViewText(R.id.widget_medium_total, totalText)
                setTextViewText(R.id.widget_medium_goal, goalText)
                setTextViewText(R.id.widget_focus_btn, focusLabel)
                setOnClickPendingIntent(R.id.widget_medium_root, openAppIntent)
                setOnClickPendingIntent(R.id.widget_focus_btn, toggleIntent)

                for (i in 0 until 3) {
                    val (rowId, iconId, textIds) = rowIds[i]
                    val item = topApps.getOrNull(i)
                    if (item == null) {
                        setViewVisibility(rowId, View.GONE)
                    } else {
                        setViewVisibility(rowId, View.VISIBLE)
                        val icon = app.installedAppsProvider.loadIconBitmapSync(item.packageName, 48)
                        if (icon != null) setImageViewBitmap(iconId, icon)
                        setTextViewText(textIds.first, item.label)
                        setTextViewText(textIds.second, TimeUtils.formatDuration(item.usageMillis))
                    }
                }
            }
            for (id in mediumIds) {
                manager.updateAppWidget(id, views)
            }
        }
    }

    private fun renderProgressRing(context: Context, progress: Float, overGoal: Boolean): Bitmap {
        val size = 180
        val stroke = 16f
        val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val rect = RectF(stroke, stroke, size - stroke, size - stroke)

        val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = ContextCompat.getColor(context, R.color.widget_ring_track)
            strokeCap = Paint.Cap.ROUND
        }
        val progressPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = stroke
            color = if (overGoal) 0xFFE57373.toInt() else ContextCompat.getColor(context, R.color.widget_accent)
            strokeCap = Paint.Cap.ROUND
        }

        canvas.drawArc(rect, 0f, 360f, false, trackPaint)
        if (progress > 0.005f) {
            canvas.drawArc(rect, -90f, 360f * progress, false, progressPaint)
        }
        return bitmap
    }
}
