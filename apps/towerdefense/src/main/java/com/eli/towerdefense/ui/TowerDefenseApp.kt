package com.eli.towerdefense.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import com.eli.towerdefense.gl.BattlefieldSession

private enum class TdScreenRoute {
    MAIN_MENU,
    MAP_SELECT,
    FIELD_MANUAL,
    SETTINGS,
    BATTLEFIELD
}

@Composable
internal fun TowerDefenseApp(onExitApp: () -> Unit) {
    val context = LocalContext.current
    var route by remember { mutableStateOf(TdScreenRoute.MAIN_MENU) }
    var sandboxTab by remember { mutableStateOf(false) }
    var activeMapIndex by remember { mutableIntStateOf(0) }
    var refreshNonce by remember { mutableIntStateOf(0) }

    val progress = remember(refreshNonce, route) {
        TowerDefensePrefs.loadProgressMap(context)
    }
    val settings = remember(refreshNonce, route) {
        TowerDefensePrefs.loadSettings(context).also {
            BattlefieldSession.settings = it
        }
    }

    when (route) {
        TdScreenRoute.MAIN_MENU -> MainMenuScreen(
            progress = progress,
            onQuickDeploy = { idx ->
                activeMapIndex = idx
                route = TdScreenRoute.BATTLEFIELD
            },
            onOpenMapSelect = { isSandbox ->
                sandboxTab = isSandbox
                route = TdScreenRoute.MAP_SELECT
            },
            onOpenFieldManual = { route = TdScreenRoute.FIELD_MANUAL },
            onOpenSettings = { route = TdScreenRoute.SETTINGS },
            onBackToShell = onExitApp
        )
        TdScreenRoute.MAP_SELECT -> MapSelectScreen(
            progress = progress,
            initialSandboxTab = sandboxTab,
            onSelectMap = { idx ->
                activeMapIndex = idx
                route = TdScreenRoute.BATTLEFIELD
            },
            onBack = { route = TdScreenRoute.MAIN_MENU }
        )
        TdScreenRoute.FIELD_MANUAL -> FieldManualScreen(
            onBack = { route = TdScreenRoute.MAIN_MENU }
        )
        TdScreenRoute.SETTINGS -> TdSettingsScreen(
            initialSettings = settings,
            onSettingsChanged = { updated ->
                TowerDefensePrefs.saveSettings(context, updated)
                BattlefieldSession.settings = updated
                refreshNonce++
            },
            onResetProgress = {
                TowerDefensePrefs.resetProgress(context)
                refreshNonce++
            },
            onBack = { route = TdScreenRoute.MAIN_MENU }
        )
        TdScreenRoute.BATTLEFIELD -> BattlefieldScreen(
            mapIndex = activeMapIndex,
            onExitToMenu = {
                refreshNonce++
                route = TdScreenRoute.MAIN_MENU
            },
            onOpenNextMap = { nextIdx ->
                activeMapIndex = nextIdx
                refreshNonce++
            }
        )
    }
}
