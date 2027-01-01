package com.eli.screentime.widget

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import com.eli.screentime.MainActivity
import com.eli.screentime.ScreenTimeApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class MediumScreenTimeWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                WidgetUpdater.updateAll(context)
            } finally {
                pendingResult.finish()
            }
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetUpdater.ACTION_TOGGLE_FOCUS) {
            val pendingResult = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val app = context.applicationContext as? ScreenTimeApp ?: return@launch
                    if (!app.isUserUnlocked()) return@launch
                    val settings = app.settingsStore.getSettings()
                    val active = settings.activeFocusSession?.takeIf { it.isActive() }
                    if (active != null) {
                        if (settings.hasPin) {
                            val launchIntent = Intent(context, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                            }
                            runCatching { context.startActivity(launchIntent) }
                            return@launch
                        }
                        app.ruleRepository.stopFocusSession()
                    } else {
                        val limits = app.ruleRepository.getAllLimits().filter { it.enabled }.map { it.packageName }.toSet()
                        val groups = app.ruleRepository.getAllGroups().filter { it.enabled }.map { it.id }.toSet()
                        app.ruleRepository.startFocusSession(30, limits, groups, "Quick Focus (30m)")
                    }
                    WidgetUpdater.updateAll(context)
                } finally {
                    pendingResult.finish()
                }
            }
        }
    }
}
