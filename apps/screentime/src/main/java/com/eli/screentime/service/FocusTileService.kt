package com.eli.screentime.service

import android.app.PendingIntent
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import com.eli.screentime.MainActivity
import com.eli.screentime.R
import com.eli.screentime.ScreenTimeApp
import com.eli.screentime.data.db.TimeUtils
import com.eli.screentime.widget.WidgetUpdater
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch

/**
 * Quick Settings Tile allowing one-tap toggle of a 30-minute Focus Session
 * blocking all currently limited apps & groups straight from the notification shade.
 */
class FocusTileService : TileService() {

    private var tileScope: CoroutineScope? = null

    override fun onStartListening() {
        super.onStartListening()
        tileScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
        refreshTile()
    }

    override fun onStopListening() {
        super.onStopListening()
        tileScope?.cancel()
        tileScope = null
    }

    override fun onClick() {
        super.onClick()
        val app = applicationContext as? ScreenTimeApp ?: return
        if (!app.isUserUnlocked()) return

        tileScope?.launch {
            val settings = app.settingsStore.getSettings()
            val active = settings.activeFocusSession?.takeIf { it.isActive() }
            if (active != null) {
                if (settings.hasPin) {
                    val launchIntent = Intent(applicationContext, MainActivity::class.java).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                    }
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                        val pi = PendingIntent.getActivity(
                            applicationContext,
                            0,
                            launchIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        startActivityAndCollapse(pi)
                    } else {
                        @Suppress("DEPRECATION")
                        startActivityAndCollapse(launchIntent)
                    }
                    return@launch
                }
                app.ruleRepository.stopFocusSession()
            } else {
                val limits = app.ruleRepository.getAllLimits().filter { it.enabled }.map { it.packageName }.toSet()
                val groups = app.ruleRepository.getAllGroups().filter { it.enabled }.map { it.id }.toSet()
                app.ruleRepository.startFocusSession(
                    durationMinutes = 30,
                    packages = limits,
                    groupIds = groups,
                    label = "Quick Focus (30m)"
                )
            }
            WidgetUpdater.updateAll(applicationContext)
            refreshTile()
        }
    }

    private fun refreshTile() {
        val app = applicationContext as? ScreenTimeApp ?: return
        val tile = qsTile ?: return
        if (!app.isUserUnlocked()) {
            tile.state = Tile.STATE_UNAVAILABLE
            tile.updateTile()
            return
        }

        tileScope?.launch {
            val active = app.settingsStore.getSettings().activeFocusSession?.takeIf { it.isActive() }
            tile.icon = Icon.createWithResource(applicationContext, R.drawable.ic_stat_screentime)
            if (active != null) {
                tile.state = Tile.STATE_ACTIVE
                tile.label = "Focus On"
                tile.subtitle = "${TimeUtils.formatDuration(active.remainingMillis())} left"
            } else {
                tile.state = Tile.STATE_INACTIVE
                tile.label = "Focus Mode"
                tile.subtitle = "Tap for 30m"
            }
            tile.updateTile()
        }
    }
}
