package com.yilai.minios.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import kotlin.math.abs

/** Repairs app ids saved before the ShallowSeek to ShallowFind rename. */
private fun String.currentAppId(): String = if (this == "shallowseek") "shallowfind" else this

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "launcher_settings")

enum class IconShape {
    CIRCLE,
    SQUIRCLE,
    FLOWER,
    SCALLOPED,
    ARCH
}

enum class QuickPanelSliderStyle {
    VERTICAL,
    HORIZONTAL
}

data class QuickPanelConfig(
    val sliderStyle: QuickPanelSliderStyle = QuickPanelSliderStyle.VERTICAL,
    val enabledTiles: List<String> = DEFAULT_TILES,
    val showBrightnessSlider: Boolean = true,
    val showVolumeSlider: Boolean = true,
    val showCompassLevel: Boolean = true,
    val showNowPlaying: Boolean = true
) {
    companion object {
        val ALL_TILES = listOf(
            "wifi",
            "mobile_data",
            "bluetooth",
            "hotspot",
            "torch",
            "qr_scanner",
            "auto_rotate",
            "dnd"
        )
        val DEFAULT_TILES = ALL_TILES
    }
}

data class LauncherSettings(
    val iconShape: IconShape = IconShape.SQUIRCLE,
    val wallpaperUri: String? = null,
    val useParticlesWallpaper: Boolean = false,
    val homePageCount: Int = 1,
    val quickPanelConfig: QuickPanelConfig = QuickPanelConfig(),
    val pinnedApps: List<PinnedApp> = emptyList(),
    val folders: List<LauncherFolder> = emptyList(),
    val dockApps: List<String> = emptyList(),
    val showDock: Boolean = true,
    val isDockCustomized: Boolean = false,
    val isHighSecurityMode: Boolean = false,
    val highSecurityApps: List<String> = emptyList(),
    val wakeEvents: List<String> = emptyList(),
    val customPin: String = "1234",
    val drawerPages: List<List<String>> = emptyList(),
    val showWeatherWidget: Boolean = true,
    val showMusicWidget: Boolean = true,
    val showCalendarWidget: Boolean = true,
    val showNotesWidget: Boolean = true,
    val widgetPositions: List<WidgetPosition> = emptyList(),
    val isDevOptionsUnlocked: Boolean = false
)

data class WidgetPosition(
    val id: String,
    val col: Int,
    val row: Int,
    val page: Int = 0,
    val colSpan: Int = 2,
    val rowSpan: Int = 2,
)

object StuffWidgetGridPolicy {
    fun effectiveSpan(pos: WidgetPosition): Pair<Int, Int> =
        if (pos.id.startsWith("aw:")) pos.colSpan.coerceIn(1, 2) to pos.rowSpan.coerceIn(1, 4)
        else 1 to 1

    fun iconCellsForWidget(
        id: String,
        col: Int,
        row: Int,
        colSpan: Int,
        rowSpan: Int,
        widgetColumns: Int = 2,
        iconColumns: Int = 4,
    ): Set<Pair<Int, Int>> {
        val effColSpan = if (id.startsWith("aw:")) colSpan.coerceIn(1, widgetColumns) else 1
        val effRowSpan = if (id.startsWith("aw:")) rowSpan.coerceIn(1, 4) else 1
        val spanPerCol = (iconColumns / widgetColumns).coerceAtLeast(1)
        return buildSet {
            for (wc in col until (col + effColSpan).coerceAtMost(widgetColumns)) {
                for (wr in row until (row + effRowSpan)) {
                    for (dx in 0 until spanPerCol) {
                        add((wc * spanPerCol + dx) to wr)
                    }
                }
            }
        }
    }
}

data class PinnedApp(
    val packageName: String,
    val col: Int,
    val row: Int,
    val page: Int = 0
)

data class LauncherFolder(
    val id: String,
    val name: String,
    val appIds: List<String>,
    val col: Int,
    val row: Int,
    val page: Int = 0
)

class SettingsRepository(private val context: Context) {
    private val ICON_SHAPE = stringPreferencesKey("icon_shape")
    private val WALLPAPER_URI = stringPreferencesKey("wallpaper_uri")
    private val USE_PARTICLES_WALLPAPER = booleanPreferencesKey("use_particles_wallpaper")
    private val HOME_PAGE_COUNT = intPreferencesKey("home_page_count")
    private val QUICK_PANEL_CONFIG = stringPreferencesKey("quick_panel_config")
    private val PINNED_APPS = stringPreferencesKey("pinned_apps")
    private val FOLDERS = stringPreferencesKey("folders")
    private val WIDGET_POSITIONS = stringPreferencesKey("widget_positions")
    private val DOCK_APPS = stringPreferencesKey("dock_apps")
    private val SHOW_DOCK = booleanPreferencesKey("show_dock")
    private val DOCK_CUSTOMIZED = booleanPreferencesKey("dock_customized")
    private val HIGH_SECURITY_MODE = booleanPreferencesKey("high_security_mode")
    private val HIGH_SECURITY_APPS = stringPreferencesKey("high_security_apps")
    private val WAKE_EVENTS = stringPreferencesKey("wake_events")
    private val CUSTOM_PIN = stringPreferencesKey("custom_pin")
    private val DRAWER_PAGES = stringPreferencesKey("drawer_pages")
    private val SHOW_WEATHER_WIDGET = booleanPreferencesKey("show_weather_widget")
    private val SHOW_MUSIC_WIDGET = booleanPreferencesKey("show_music_widget")
    private val SHOW_CALENDAR_WIDGET = booleanPreferencesKey("show_calendar_widget")
    private val SHOW_NOTES_WIDGET = booleanPreferencesKey("show_notes_widget")
    private val DEV_OPTIONS_UNLOCKED = booleanPreferencesKey("dev_options_unlocked")
    private val WIDGET_LAYOUT_VERSION = intPreferencesKey("widget_layout_version")

    val settingsFlow: Flow<LauncherSettings> = context.dataStore.data.map { preferences ->
        val shapeName = preferences[ICON_SHAPE] ?: IconShape.SQUIRCLE.name
        val iconShape = try {
            IconShape.valueOf(shapeName)
        } catch (_: IllegalArgumentException) {
            IconShape.SQUIRCLE
        }
        val wallpaperUri = preferences[WALLPAPER_URI]
        val useParticlesWallpaper = preferences[USE_PARTICLES_WALLPAPER] ?: false
        val pinnedApps = decodePinnedApps(preferences[PINNED_APPS].orEmpty())
        val folders = decodeFolders(preferences[FOLDERS].orEmpty())
        val widgetPositions = decodeWidgetPositions(preferences[WIDGET_POSITIONS].orEmpty())
        val maxUsedPage = maxOf(
            pinnedApps.maxOfOrNull { it.page } ?: 0,
            folders.maxOfOrNull { it.page } ?: 0,
            widgetPositions.maxOfOrNull { it.page } ?: 0
        )
        val homePageCount = maxOf(preferences[HOME_PAGE_COUNT] ?: 1, maxUsedPage + 1).coerceIn(1, 6)
        val quickPanelConfig = decodeQuickPanelConfig(preferences[QUICK_PANEL_CONFIG].orEmpty())
        val dockApps = decodeStringList(preferences[DOCK_APPS])
        val showDock = preferences[SHOW_DOCK] ?: true
        val isDockCustomized = preferences[DOCK_CUSTOMIZED] ?: false
        val isHighSecurity = preferences[HIGH_SECURITY_MODE] ?: false
        val hsApps = decodeStringList(preferences[HIGH_SECURITY_APPS])
        val wakes = decodeStringList(preferences[WAKE_EVENTS])
        val pin = preferences[CUSTOM_PIN] ?: "1234"
        val drawerPages = decodeDrawerPages(preferences[DRAWER_PAGES].orEmpty())

        LauncherSettings(
            iconShape = iconShape,
            wallpaperUri = wallpaperUri,
            useParticlesWallpaper = useParticlesWallpaper,
            homePageCount = homePageCount,
            quickPanelConfig = quickPanelConfig,
            pinnedApps = pinnedApps,
            folders = folders,
            widgetPositions = widgetPositions,
            dockApps = dockApps,
            showDock = showDock,
            isDockCustomized = isDockCustomized,
            isHighSecurityMode = isHighSecurity,
            highSecurityApps = hsApps,
            wakeEvents = wakes,
            customPin = pin,
            drawerPages = drawerPages,
            showWeatherWidget = preferences[SHOW_WEATHER_WIDGET] ?: true,
            showMusicWidget = preferences[SHOW_MUSIC_WIDGET] ?: true,
            showCalendarWidget = preferences[SHOW_CALENDAR_WIDGET] ?: true,
            showNotesWidget = preferences[SHOW_NOTES_WIDGET] ?: true,
            isDevOptionsUnlocked = preferences[DEV_OPTIONS_UNLOCKED] ?: false
        )
    }

    suspend fun updateIconShape(shape: IconShape) {
        context.dataStore.edit { preferences ->
            preferences[ICON_SHAPE] = shape.name
        }
    }

    suspend fun updateWallpaperUri(uri: String?) {
        context.dataStore.edit { preferences ->
            if (uri == null) preferences.remove(WALLPAPER_URI)
            else preferences[WALLPAPER_URI] = uri
        }
    }

    suspend fun setUseParticlesWallpaper(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[USE_PARTICLES_WALLPAPER] = enabled
        }
    }

    suspend fun setHomePageCount(count: Int) {
        context.dataStore.edit { preferences ->
            preferences[HOME_PAGE_COUNT] = count.coerceIn(1, 6)
        }
    }

    suspend fun updateQuickPanelConfig(config: QuickPanelConfig) {
        context.dataStore.edit { preferences ->
            preferences[QUICK_PANEL_CONFIG] = encodeQuickPanelConfig(config)
        }
    }

    suspend fun updatePinnedApps(apps: List<PinnedApp>) {
        context.dataStore.edit { preferences ->
            preferences[PINNED_APPS] = encodePinnedApps(apps)
        }
    }

    suspend fun pinApp(
        appId: String,
        col: Int,
        row: Int,
        columns: Int = 4,
        rows: Int = 5,
        mergeIntoFolder: Boolean = true,
        page: Int = 0
    ) {
        context.dataStore.edit { preferences ->
            val current = decodePinnedApps(preferences[PINNED_APPS].orEmpty()).toMutableList()
            val folders = decodeFolders(preferences[FOLDERS].orEmpty()).toMutableList()
            val targetCol = col.coerceIn(0, columns - 1)
            val targetRow = row.coerceIn(0, rows - 1)
            val targetPage = page.coerceIn(0, 5)

            // Check if target cell has an existing folder on this page
            val folderIdx = folders.indexOfFirst { it.page == targetPage && it.col == targetCol && it.row == targetRow }
            if (folderIdx >= 0 && mergeIntoFolder) {
                val targetFolder = folders[folderIdx]
                if (appId !in targetFolder.appIds) {
                    folders[folderIdx] = targetFolder.copy(appIds = targetFolder.appIds + appId)
                }
                current.removeAll { it.packageName == appId }
                preferences[PINNED_APPS] = encodePinnedApps(current)
                preferences[FOLDERS] = encodeFolders(folders)
                return@edit
            }

            // Check if target cell has another pinned app on this page -> create a folder!
            val occupantIdx = current.indexOfFirst {
                it.packageName != appId && it.page == targetPage && it.col == targetCol && it.row == targetRow
            }
            if (occupantIdx >= 0 && mergeIntoFolder) {
                val occupant = current[occupantIdx]
                current.removeAll { it.packageName == appId || it.packageName == occupant.packageName }
                val newFolder = LauncherFolder(
                    id = "folder_${System.currentTimeMillis()}",
                    name = "Folder",
                    appIds = listOf(occupant.packageName, appId).distinct(),
                    col = targetCol,
                    row = targetRow,
                    page = targetPage
                )
                folders.add(newFolder)
                preferences[PINNED_APPS] = encodePinnedApps(current)
                preferences[FOLDERS] = encodeFolders(folders)
                return@edit
            }

            val occupiedCells = current.filter { it.page == targetPage }.map { it.col to it.row } +
                folders.filter { it.page == targetPage }.map { it.col to it.row }
            val resolvedCell = if ((targetCol to targetRow) in occupiedCells &&
                current.none { it.packageName == appId && it.page == targetPage && it.col == targetCol && it.row == targetRow }
            ) {
                findNearestFreeCellFromPairs(occupiedCells, targetCol, targetRow, columns, rows)
            } else {
                targetCol to targetRow
            } ?: return@edit

            current.removeAll { it.packageName == appId }
            current.add(PinnedApp(appId, resolvedCell.first, resolvedCell.second, targetPage))
            preferences[PINNED_APPS] = encodePinnedApps(current)
            val existingPages = preferences[HOME_PAGE_COUNT] ?: 1
            if (targetPage + 1 > existingPages) {
                preferences[HOME_PAGE_COUNT] = (targetPage + 1).coerceIn(1, 6)
            }
        }
    }

    suspend fun updateFolders(folders: List<LauncherFolder>) {
        context.dataStore.edit { preferences ->
            preferences[FOLDERS] = encodeFolders(folders)
        }
    }

    suspend fun createFolder(
        name: String,
        appIds: List<String>,
        col: Int,
        row: Int,
        columns: Int = 4,
        rows: Int = 5,
        page: Int = 0
    ) {
        context.dataStore.edit { preferences ->
            val current = decodePinnedApps(preferences[PINNED_APPS].orEmpty()).toMutableList()
            val folders = decodeFolders(preferences[FOLDERS].orEmpty()).toMutableList()
            val targetPage = page.coerceIn(0, 5)
            val occupied = current.filter { it.page == targetPage }.map { it.col to it.row } +
                folders.filter { it.page == targetPage }.map { it.col to it.row } +
                widgetCoveredCells(preferences, columns, page = targetPage)
            val targetCol = col.coerceIn(0, columns - 1)
            val targetRow = row.coerceIn(0, rows - 1)
            val cell = if ((targetCol to targetRow) in occupied) {
                findNearestFreeCellFromPairs(occupied, targetCol, targetRow, columns, rows)
            } else {
                targetCol to targetRow
            } ?: return@edit

            folders.add(
                LauncherFolder(
                    id = "folder_${System.currentTimeMillis()}_${folders.size}",
                    name = name.ifBlank { "Folder" },
                    appIds = appIds.distinct(),
                    col = cell.first,
                    row = cell.second,
                    page = targetPage
                )
            )
            preferences[FOLDERS] = encodeFolders(folders)
            val existingPages = preferences[HOME_PAGE_COUNT] ?: 1
            if (targetPage + 1 > existingPages) {
                preferences[HOME_PAGE_COUNT] = (targetPage + 1).coerceIn(1, 6)
            }
        }
    }

    suspend fun moveFolder(folderId: String, col: Int, row: Int, columns: Int = 4, rows: Int = 5, page: Int = 0) {
        context.dataStore.edit { preferences ->
            val current = decodePinnedApps(preferences[PINNED_APPS].orEmpty()).toMutableList()
            val folders = decodeFolders(preferences[FOLDERS].orEmpty()).toMutableList()
            val idx = folders.indexOfFirst { it.id == folderId }
            if (idx < 0) return@edit
            val moving = folders[idx]
            val targetCol = col.coerceIn(0, columns - 1)
            val targetRow = row.coerceIn(0, rows - 1)
            val targetPage = page.coerceIn(0, 5)
            if (moving.page == targetPage && moving.col == targetCol && moving.row == targetRow) return@edit
            // A folder may never be dropped on top of a widget on the same page.
            if ((targetCol to targetRow) in widgetCoveredCells(preferences, columns, page = targetPage)) return@edit

            val otherFolderIdx = folders.indexOfFirst {
                it.id != folderId && it.page == targetPage && it.col == targetCol && it.row == targetRow
            }
            val otherAppIdx = current.indexOfFirst {
                it.page == targetPage && it.col == targetCol && it.row == targetRow
            }

            if (otherFolderIdx >= 0) {
                folders[otherFolderIdx] = folders[otherFolderIdx].copy(col = moving.col, row = moving.row, page = moving.page)
            } else if (otherAppIdx >= 0) {
                current[otherAppIdx] = current[otherAppIdx].copy(col = moving.col, row = moving.row, page = moving.page)
            }
            folders[idx] = moving.copy(col = targetCol, row = targetRow, page = targetPage)

            preferences[PINNED_APPS] = encodePinnedApps(current)
            preferences[FOLDERS] = encodeFolders(folders)
            val existingPages = preferences[HOME_PAGE_COUNT] ?: 1
            if (targetPage + 1 > existingPages) {
                preferences[HOME_PAGE_COUNT] = (targetPage + 1).coerceIn(1, 6)
            }
        }
    }

    suspend fun renameFolder(folderId: String, newName: String) {
        context.dataStore.edit { preferences ->
            val folders = decodeFolders(preferences[FOLDERS].orEmpty()).map {
                if (it.id == folderId) it.copy(name = newName.trim().ifBlank { "Folder" }) else it
            }
            preferences[FOLDERS] = encodeFolders(folders)
        }
    }

    suspend fun addAppToFolder(folderId: String, appId: String) {
        context.dataStore.edit { preferences ->
            val current = decodePinnedApps(preferences[PINNED_APPS].orEmpty()).toMutableList()
            val folders = decodeFolders(preferences[FOLDERS].orEmpty()).map {
                if (it.id == folderId && appId !in it.appIds) it.copy(appIds = it.appIds + appId) else it
            }
            current.removeAll { it.packageName == appId }
            preferences[PINNED_APPS] = encodePinnedApps(current)
            preferences[FOLDERS] = encodeFolders(folders)
        }
    }

    suspend fun removeAppFromFolder(folderId: String, appId: String, pinToHome: Boolean = false, columns: Int = 4, rows: Int = 5) {
        context.dataStore.edit { preferences ->
            val current = decodePinnedApps(preferences[PINNED_APPS].orEmpty()).toMutableList()
            val folders = decodeFolders(preferences[FOLDERS].orEmpty()).toMutableList()
            val idx = folders.indexOfFirst { it.id == folderId }
            if (idx < 0) return@edit
            val folder = folders[idx]
            val remaining = folder.appIds.filter { it != appId }

            if (remaining.size <= 1) {
                folders.removeAt(idx)
                if (remaining.size == 1) {
                    current.removeAll { it.packageName == remaining[0] }
                    current.add(PinnedApp(remaining[0], folder.col, folder.row, folder.page))
                }
            } else {
                folders[idx] = folder.copy(appIds = remaining)
            }

            if (pinToHome && current.none { it.packageName == appId }) {
                val occupied = current.filter { it.page == folder.page }.map { it.col to it.row } +
                    folders.filter { it.page == folder.page }.map { it.col to it.row }
                val cell = findNearestFreeCellFromPairs(occupied, folder.col, folder.row, columns, rows)
                if (cell != null) {
                    current.add(PinnedApp(appId, cell.first, cell.second, folder.page))
                }
            }

            preferences[PINNED_APPS] = encodePinnedApps(current)
            preferences[FOLDERS] = encodeFolders(folders)
        }
    }

    suspend fun deleteFolder(folderId: String) {
        context.dataStore.edit { preferences ->
            val folders = decodeFolders(preferences[FOLDERS].orEmpty()).filter { it.id != folderId }
            preferences[FOLDERS] = encodeFolders(folders)
        }
    }

    suspend fun unpinApp(appId: String) {
        context.dataStore.edit { preferences ->
            val current = decodePinnedApps(preferences[PINNED_APPS].orEmpty())
                .filter { it.packageName != appId }
            preferences[PINNED_APPS] = encodePinnedApps(current)
        }
    }

    suspend fun setShowDock(show: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[SHOW_DOCK] = show
        }
    }

    /** Widgets live on their own coarse 2 x 5 grid so a card spans half the screen width. */

    /**
     * Icon-grid cells covered by the home widgets. Widgets live on a coarser 2-column grid, so a
     * single widget sits on two icon columns. Folders may never share those cells.
     */
    private fun widgetCoveredCells(
        preferences: androidx.datastore.preferences.core.Preferences,
        iconColumns: Int,
        widgetColumns: Int = 2,
        page: Int = 0
    ): Set<Pair<Int, Int>> {
        val span = (iconColumns / widgetColumns).coerceAtLeast(1)
        return decodeWidgetPositions(preferences[WIDGET_POSITIONS].orEmpty())
            .filter { it.page == page }
            .flatMap { w ->
                if (w.id.startsWith("aw:")) {
                    // Third-party widgets span the full icon width and two widget rows.
                    (0 until iconColumns).flatMap { cx -> listOf(cx to w.row, cx to (w.row + 1)) }
                } else {
                    (0 until span).map { dx -> (w.col * span + dx) to w.row }
                }
            }
            .toSet()
    }

    /** Icon-grid cells a widget covers. */
    private fun widgetFootprint(
        id: String,
        col: Int,
        row: Int,
        colSpan: Int = if (id.startsWith("aw:")) 2 else 1,
        rowSpan: Int = if (id.startsWith("aw:")) 2 else 1,
        columns: Int = 2,
        iconColumns: Int = 4
    ): Set<Pair<Int, Int>> = StuffWidgetGridPolicy.iconCellsForWidget(id, col, row, colSpan, rowSpan, columns, iconColumns)

    /**
     * Place a freshly added third-party widget at the first free two-row band. The widget spans
     * the full icon width, so a band is free only when no folder, app icon or other widget sits in
     * either of its two rows. Prefers the requested page, then any other existing page.
     */
    suspend fun addAppWidget(widgetId: String, page: Int = 0): Boolean {
        var placed = false
        context.dataStore.edit { preferences ->
            val current = decodeWidgetPositions(preferences[WIDGET_POSITIONS].orEmpty())
            if (current.any { it.id == widgetId }) return@edit
            val defaults = mapOf(
                "weather" to Triple(0, 3, 0),
                "music" to Triple(1, 3, 0),
                "calendar" to Triple(0, 4, 0),
                "notes" to Triple(1, 4, 0)
            )
            val visibleIds = buildSet {
                if (preferences[SHOW_WEATHER_WIDGET] ?: true) add("weather")
                if (preferences[SHOW_MUSIC_WIDGET] ?: true) add("music")
                if (preferences[SHOW_CALENDAR_WIDGET] ?: true) add("calendar")
                if (preferences[SHOW_NOTES_WIDGET] ?: true) add("notes")
            }
            val foldersNow = decodeFolders(preferences[FOLDERS].orEmpty())
            val pinnedNow = decodePinnedApps(preferences[PINNED_APPS].orEmpty())
            val pageCount = (preferences[HOME_PAGE_COUNT] ?: 1).coerceIn(1, 6)
            val targetPage = page.coerceIn(0, 5)
            // Prefer the page the user picked, then any other page with a free two-row band,
            // then a brand new page appended at the end.
            val pageOrder = listOf(targetPage) + (0 until pageCount).filter { it != targetPage } +
                if (pageCount < 6) listOf(pageCount) else emptyList()

            fun blockedRows(targetPage: Int): Set<Int> {
                val rows = mutableSetOf<Int>()
                current.filter { it.page == targetPage }.forEach { w ->
                    val (_, rSpan) = StuffWidgetGridPolicy.effectiveSpan(w)
                    for (dr in 0 until rSpan) rows += w.row + dr
                }
                visibleIds.filter { id -> current.none { p -> p.id == id } }
                    .forEach { id ->
                        defaults[id]?.let { (_, r, p) -> if (p == targetPage) rows += r }
                    }
                foldersNow.filter { it.page == targetPage }.forEach { rows += it.row }
                pinnedNow.filter { it.page == targetPage }.forEach { rows += it.row }
                return rows
            }

            for (candidatePage in pageOrder) {
                val blocked = blockedRows(candidatePage)
                for (row in 0..3) {
                    if (row !in blocked && (row + 1) !in blocked) {
                        preferences[WIDGET_POSITIONS] = encodeWidgetPositions(
                            current + WidgetPosition(widgetId, 0, row, candidatePage)
                        )
                        if (candidatePage >= pageCount) {
                            preferences[HOME_PAGE_COUNT] = pageCount + 1
                        }
                        placed = true
                        return@edit
                    }
                }
            }
        }
        return placed
    }

    suspend fun removeWidget(widgetId: String) {
        context.dataStore.edit { preferences ->
            val current = decodeWidgetPositions(preferences[WIDGET_POSITIONS].orEmpty())
            if (current.none { it.id == widgetId }) return@edit
            preferences[WIDGET_POSITIONS] = encodeWidgetPositions(current.filterNot { it.id == widgetId })
        }
    }

    suspend fun moveWidget(
        widgetId: String,
        col: Int,
        row: Int,
        columns: Int = 2,
        rows: Int = 5,
        iconColumns: Int = 4,
        page: Int = 0
    ) {
        context.dataStore.edit { preferences ->
            val current = decodeWidgetPositions(preferences[WIDGET_POSITIONS].orEmpty())
            val storedById = current.associateBy { it.id }
            val existing = storedById[widgetId]
            val isThirdParty = widgetId.startsWith("aw:")
            val colSpan = if (isThirdParty) (existing?.colSpan ?: 2).coerceIn(1, columns) else 1
            val rowSpan = if (isThirdParty) (existing?.rowSpan ?: 2).coerceIn(1, rows) else 1
            val targetCol = col.coerceIn(0, (columns - colSpan).coerceAtLeast(0))
            val targetRow = row.coerceIn(0, (rows - rowSpan).coerceAtLeast(0))
            val targetPage = page.coerceIn(0, 5)
            val covered = widgetFootprint(widgetId, targetCol, targetRow, colSpan, rowSpan, columns, iconColumns)
            val foldersNow = decodeFolders(preferences[FOLDERS].orEmpty())
            if (foldersNow.any { it.page == targetPage && (it.col to it.row) in covered }) return@edit
            val pinnedNow = decodePinnedApps(preferences[PINNED_APPS].orEmpty())
            if (pinnedNow.any { it.page == targetPage && (it.col to it.row) in covered }) return@edit
            val defaults = mapOf(
                "weather" to WidgetPosition("weather", 0, 3, 0, 1, 1),
                "music" to WidgetPosition("music", 1, 3, 0, 1, 1),
                "calendar" to WidgetPosition("calendar", 0, 4, 0, 1, 1),
                "notes" to WidgetPosition("notes", 1, 4, 0, 1, 1)
            )
            val visibleIds = buildSet {
                if (preferences[SHOW_WEATHER_WIDGET] ?: true) add("weather")
                if (preferences[SHOW_MUSIC_WIDGET] ?: true) add("music")
                if (preferences[SHOW_CALENDAR_WIDGET] ?: true) add("calendar")
                if (preferences[SHOW_NOTES_WIDGET] ?: true) add("notes")
                current.filter { it.page == targetPage }.forEach { add(it.id) }
            }
            val occupiedByOtherWidget = visibleIds
                .filter { it != widgetId }
                .any { otherId ->
                    val otherPos = storedById[otherId] ?: defaults[otherId] ?: return@any false
                    if (otherPos.page != targetPage) return@any false
                    val (oColSpan, oRowSpan) = StuffWidgetGridPolicy.effectiveSpan(otherPos)
                    widgetFootprint(otherId, otherPos.col, otherPos.row, oColSpan, oRowSpan, columns, iconColumns)
                        .any { it in covered }
                }
            if (occupiedByOtherWidget) return@edit

            val next = current.filterNot { it.id == widgetId } + WidgetPosition(
                id = widgetId,
                col = targetCol,
                row = targetRow,
                page = targetPage,
                colSpan = colSpan,
                rowSpan = rowSpan
            )
            preferences[WIDGET_POSITIONS] = encodeWidgetPositions(next)
            val existingPages = preferences[HOME_PAGE_COUNT] ?: 1
            if (targetPage + 1 > existingPages) {
                preferences[HOME_PAGE_COUNT] = (targetPage + 1).coerceIn(1, 6)
            }
        }
    }

    suspend fun resizeWidget(
        widgetId: String,
        colSpan: Int,
        rowSpan: Int,
        columns: Int = 2,
        rows: Int = 5,
        iconColumns: Int = 4,
    ): Boolean {
        if (!widgetId.startsWith("aw:")) return false
        var resized = false
        context.dataStore.edit { preferences ->
            val current = decodeWidgetPositions(preferences[WIDGET_POSITIONS].orEmpty())
            val storedById = current.associateBy { it.id }
            val existing = storedById[widgetId] ?: return@edit
            val newColSpan = colSpan.coerceIn(1, columns)
            val newRowSpan = rowSpan.coerceIn(1, rows.coerceAtLeast(1))
            val adjustedCol = existing.col.coerceIn(0, (columns - newColSpan).coerceAtLeast(0))
            val adjustedRow = existing.row.coerceIn(0, (rows - newRowSpan).coerceAtLeast(0))
            val covered = widgetFootprint(widgetId, adjustedCol, adjustedRow, newColSpan, newRowSpan, columns, iconColumns)
            val foldersNow = decodeFolders(preferences[FOLDERS].orEmpty())
            if (foldersNow.any { it.page == existing.page && (it.col to it.row) in covered }) return@edit
            val pinnedNow = decodePinnedApps(preferences[PINNED_APPS].orEmpty())
            if (pinnedNow.any { it.page == existing.page && (it.col to it.row) in covered }) return@edit
            val defaults = mapOf(
                "weather" to WidgetPosition("weather", 0, 3, 0, 1, 1),
                "music" to WidgetPosition("music", 1, 3, 0, 1, 1),
                "calendar" to WidgetPosition("calendar", 0, 4, 0, 1, 1),
                "notes" to WidgetPosition("notes", 1, 4, 0, 1, 1)
            )
            val visibleIds = buildSet {
                if (preferences[SHOW_WEATHER_WIDGET] ?: true) add("weather")
                if (preferences[SHOW_MUSIC_WIDGET] ?: true) add("music")
                if (preferences[SHOW_CALENDAR_WIDGET] ?: true) add("calendar")
                if (preferences[SHOW_NOTES_WIDGET] ?: true) add("notes")
                current.filter { it.page == existing.page }.forEach { add(it.id) }
            }
            val occupied = visibleIds
                .filter { it != widgetId }
                .any { otherId ->
                    val otherPos = storedById[otherId] ?: defaults[otherId] ?: return@any false
                    if (otherPos.page != existing.page) return@any false
                    val (oColSpan, oRowSpan) = StuffWidgetGridPolicy.effectiveSpan(otherPos)
                    widgetFootprint(otherId, otherPos.col, otherPos.row, oColSpan, oRowSpan, columns, iconColumns)
                        .any { it in covered }
                }
            if (occupied) return@edit
            val next = current.filterNot { it.id == widgetId } + existing.copy(
                col = adjustedCol,
                row = adjustedRow,
                colSpan = newColSpan,
                rowSpan = newRowSpan
            )
            preferences[WIDGET_POSITIONS] = encodeWidgetPositions(next)
            resized = true
        }
        return resized
    }

    suspend fun setDevOptionsUnlocked(unlocked: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[DEV_OPTIONS_UNLOCKED] = unlocked
        }
    }

    /**
     * One-time nudge for the widget band: older builds stored widgets wherever they were last
     * dragged, which left them floating mid-screen after an update. Version 2 drops those and
     * lets every widget fall back to its bottom-row default; later drags persist as usual.
     */
    suspend fun migrateWidgetLayout() {
        context.dataStore.edit { preferences ->
            val version = preferences[WIDGET_LAYOUT_VERSION] ?: 0
            if (version >= 2) return@edit
            preferences.remove(WIDGET_POSITIONS)
            preferences[WIDGET_LAYOUT_VERSION] = 2
        }
    }

    suspend fun setWidgetVisibility(widgetId: String, visible: Boolean) {
        val key = when (widgetId) {
            "weather" -> SHOW_WEATHER_WIDGET
            "music" -> SHOW_MUSIC_WIDGET
            "calendar" -> SHOW_CALENDAR_WIDGET
            "notes" -> SHOW_NOTES_WIDGET
            else -> return
        }
        context.dataStore.edit { preferences ->
            preferences[key] = visible
        }
    }

    suspend fun resetDockToDefault() {
        context.dataStore.edit { preferences ->
            preferences.remove(DOCK_APPS)
            preferences[DOCK_CUSTOMIZED] = false
        }
    }

    suspend fun moveAppOutOfFolder(
        sourceFolderId: String,
        appId: String,
        targetCol: Int,
        targetRow: Int,
        columns: Int = 4,
        rows: Int = 5,
        page: Int = 0
    ) {
        context.dataStore.edit { preferences ->
            val current = decodePinnedApps(preferences[PINNED_APPS].orEmpty()).toMutableList()
            val folders = decodeFolders(preferences[FOLDERS].orEmpty()).toMutableList()
            val targetPage = page.coerceIn(0, 5)

            val srcIdx = folders.indexOfFirst { it.id == sourceFolderId }
            if (srcIdx >= 0) {
                val src = folders[srcIdx]
                // If dropped right back onto its own folder cell on the same page, no-op
                if (src.page == targetPage && src.col == targetCol && src.row == targetRow) return@edit
                val remaining = src.appIds.filter { it != appId }
                if (remaining.size <= 1) {
                    folders.removeAt(srcIdx)
                    if (remaining.size == 1) {
                        current.removeAll { it.packageName == remaining[0] }
                        current.add(PinnedApp(remaining[0], src.col, src.row, src.page))
                    }
                } else {
                    folders[srcIdx] = src.copy(appIds = remaining)
                }
            }

            val col = targetCol.coerceIn(0, columns - 1)
            val row = targetRow.coerceIn(0, rows - 1)

            // Target cell has another folder -> add directly into that folder
            val dstFolderIdx = folders.indexOfFirst { it.page == targetPage && it.col == col && it.row == row }
            if (dstFolderIdx >= 0) {
                val dst = folders[dstFolderIdx]
                if (appId !in dst.appIds) {
                    folders[dstFolderIdx] = dst.copy(appIds = dst.appIds + appId)
                }
                current.removeAll { it.packageName == appId }
            } else {
                // Target cell has another pinned app -> create a new folder with both
                val occupantIdx = current.indexOfFirst { it.packageName != appId && it.page == targetPage && it.col == col && it.row == row }
                if (occupantIdx >= 0) {
                    val occupant = current[occupantIdx]
                    current.removeAll { it.packageName == appId || it.packageName == occupant.packageName }
                    folders.add(
                        LauncherFolder(
                            id = "folder_${System.currentTimeMillis()}",
                            name = "Folder",
                            appIds = listOf(occupant.packageName, appId).distinct(),
                            col = col,
                            row = row,
                            page = targetPage
                        )
                    )
                } else {
                    current.removeAll { it.packageName == appId }
                    current.add(PinnedApp(appId, col, row, targetPage))
                }
            }

            preferences[PINNED_APPS] = encodePinnedApps(current)
            preferences[FOLDERS] = encodeFolders(folders)
            val existingPages = preferences[HOME_PAGE_COUNT] ?: 1
            if (targetPage + 1 > existingPages) {
                preferences[HOME_PAGE_COUNT] = (targetPage + 1).coerceIn(1, 6)
            }
        }
    }

    suspend fun updateDockApps(apps: List<String>, markCustomized: Boolean = true) {
        context.dataStore.edit { preferences ->
            preferences[DOCK_APPS] = encodeStringList(apps.distinct().take(5))
            if (markCustomized) {
                preferences[DOCK_CUSTOMIZED] = true
            }
        }
    }

    suspend fun pinToDock(appId: String) {
        context.dataStore.edit { preferences ->
            val current = decodeStringList(preferences[DOCK_APPS]).toMutableList()
            if (appId !in current) {
                if (current.size >= 5) {
                    current.removeAt(current.lastIndex)
                }
                current.add(appId)
                preferences[DOCK_APPS] = encodeStringList(current)
            }
            preferences[DOCK_CUSTOMIZED] = true
        }
    }

    suspend fun unpinFromDock(appId: String) {
        context.dataStore.edit { preferences ->
            val current = decodeStringList(preferences[DOCK_APPS]).filter { it != appId }
            preferences[DOCK_APPS] = encodeStringList(current)
            preferences[DOCK_CUSTOMIZED] = true
        }
    }

    suspend fun setHighSecurityMode(enabled: Boolean) {
        context.dataStore.edit { preferences ->
            preferences[HIGH_SECURITY_MODE] = enabled
        }
    }

    suspend fun updateHighSecurityApps(apps: List<String>) {
        context.dataStore.edit { preferences ->
            preferences[HIGH_SECURITY_APPS] = encodeStringList(apps.distinct().take(5))
        }
    }

    suspend fun addWakeEvent(timestamp: String) {
        if (timestamp.isBlank()) return
        context.dataStore.edit { preferences ->
            val current = decodeStringList(preferences[WAKE_EVENTS]).toMutableList()
            current.add(0, timestamp)
            if (current.size > 100) {
                current.subList(100, current.size).clear()
            }
            preferences[WAKE_EVENTS] = encodeStringList(current)
        }
    }

    suspend fun updateCustomPin(pin: String) {
        context.dataStore.edit { preferences ->
            preferences[CUSTOM_PIN] = hashPin(pin)
        }
    }

    suspend fun updateDrawerPages(pages: List<List<String>>) {
        context.dataStore.edit { preferences ->
            preferences[DRAWER_PAGES] = encodeDrawerPages(pages)
        }
    }

    companion object {
        private const val SHA256_PREFIX = "sha256:"

        fun hashPin(pin: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(pin.toByteArray(Charsets.UTF_8))
            return SHA256_PREFIX + digest.joinToString("") { "%02x".format(it) }
        }

        fun verifyCustomPin(input: String, stored: String): Boolean {
            if (input.isEmpty()) return false
            val expectedBytes = stored.toByteArray(Charsets.UTF_8)
            val actualBytes = if (stored.startsWith(SHA256_PREFIX)) {
                hashPin(input).toByteArray(Charsets.UTF_8)
            } else {
                input.toByteArray(Charsets.UTF_8)
            }
            return MessageDigest.isEqual(actualBytes, expectedBytes)
        }

        internal fun findNearestFreeCell(
            occupied: List<PinnedApp>,
            targetCol: Int,
            targetRow: Int,
            columns: Int,
            rows: Int
        ): Pair<Int, Int>? = findNearestFreeCellFromPairs(
            occupied.map { it.col to it.row },
            targetCol,
            targetRow,
            columns,
            rows
        )

        internal fun findNearestFreeCellFromPairs(
            occupied: List<Pair<Int, Int>>,
            targetCol: Int,
            targetRow: Int,
            columns: Int,
            rows: Int
        ): Pair<Int, Int>? {
            val taken = occupied.toSet()
            val candidates = buildList {
                for (r in 0 until rows) {
                    for (c in 0 until columns) {
                        if ((c to r) !in taken) {
                            add(c to r)
                        }
                    }
                }
            }
            return candidates.minByOrNull { (c, r) -> abs(c - targetCol) + abs(r - targetRow) }
        }

        internal fun encodeQuickPanelConfig(config: QuickPanelConfig): String {
            val arr = JSONArray()
            config.enabledTiles.forEach { arr.put(it) }
            return JSONObject()
                .put("sliderStyle", config.sliderStyle.name)
                .put("enabledTiles", arr)
                .put("showBrightnessSlider", config.showBrightnessSlider)
                .put("showVolumeSlider", config.showVolumeSlider)
                .put("showCompassLevel", config.showCompassLevel)
                .put("showNowPlaying", config.showNowPlaying)
                .toString()
        }

        internal fun decodeQuickPanelConfig(data: String): QuickPanelConfig {
            if (data.isBlank()) return QuickPanelConfig()
            return runCatching {
                val obj = JSONObject(data)
                val style = runCatching {
                    QuickPanelSliderStyle.valueOf(obj.optString("sliderStyle", QuickPanelSliderStyle.VERTICAL.name))
                }.getOrDefault(QuickPanelSliderStyle.VERTICAL)
                val tilesArr = obj.optJSONArray("enabledTiles")
                val tiles = if (tilesArr != null) {
                    buildList {
                        for (i in 0 until tilesArr.length()) {
                            val id = tilesArr.optString(i)
                            if (id.isNotBlank() && id in QuickPanelConfig.ALL_TILES) add(id)
                        }
                    }
                } else {
                    QuickPanelConfig.DEFAULT_TILES
                }
                QuickPanelConfig(
                    sliderStyle = style,
                    enabledTiles = tiles,
                    showBrightnessSlider = obj.optBoolean("showBrightnessSlider", true),
                    showVolumeSlider = obj.optBoolean("showVolumeSlider", true),
                    showCompassLevel = obj.optBoolean("showCompassLevel", true),
                    showNowPlaying = obj.optBoolean("showNowPlaying", true)
                )
            }.getOrDefault(QuickPanelConfig())
        }

        internal fun encodeWidgetPositions(positions: List<WidgetPosition>): String {
            val array = JSONArray()
            positions.forEach { pos ->
                array.put(
                    JSONObject()
                        .put("id", pos.id)
                        .put("col", pos.col)
                        .put("row", pos.row)
                        .put("page", pos.page)
                        .put("colSpan", pos.colSpan)
                        .put("rowSpan", pos.rowSpan)
                )
            }
            return array.toString()
        }

        internal fun decodeWidgetPositions(data: String): List<WidgetPosition> {
            if (data.isBlank()) return emptyList()
            return runCatching {
                val array = JSONArray(data)
                (0 until array.length()).mapNotNull { i ->
                    val obj = array.optJSONObject(i) ?: return@mapNotNull null
                    val id = obj.optString("id")
                    if (id.isBlank()) return@mapNotNull null
                    val defSpan = if (id.startsWith("aw:")) 2 else 1
                    WidgetPosition(
                        id = id,
                        col = obj.optInt("col", 0),
                        row = obj.optInt("row", 0),
                        page = obj.optInt("page", 0),
                        colSpan = obj.optInt("colSpan", defSpan).coerceIn(1, 4),
                        rowSpan = obj.optInt("rowSpan", defSpan).coerceIn(1, 4)
                    )
                }
            }.getOrDefault(emptyList())
        }

        internal fun encodeFolders(folders: List<LauncherFolder>): String {
            val array = JSONArray()
            folders.forEach { folder ->
                val appsArr = JSONArray()
                folder.appIds.forEach { if (it.isNotBlank()) appsArr.put(it) }
                val obj = JSONObject()
                    .put("id", folder.id)
                    .put("name", folder.name)
                    .put("apps", appsArr)
                    .put("col", folder.col)
                    .put("row", folder.row)
                    .put("page", folder.page)
                array.put(obj)
            }
            return array.toString()
        }

        internal fun decodeFolders(data: String): List<LauncherFolder> {
            if (data.isBlank()) return emptyList()
            val trimmed = data.trim()
            if (!trimmed.startsWith("[")) return emptyList()
            return try {
                val array = JSONArray(trimmed)
                buildList(array.length()) {
                    for (i in 0 until array.length()) {
                        val obj = array.optJSONObject(i) ?: continue
                        val id = obj.optString("id")
                        val name = obj.optString("name", "Folder")
                        val appsArr = obj.optJSONArray("apps") ?: JSONArray()
                        val appIds = buildList(appsArr.length()) {
                            for (j in 0 until appsArr.length()) {
                                val appId = appsArr.optString(j)
                                if (appId.isNotBlank()) add(appId.currentAppId())
                            }
                        }
                        if (id.isNotBlank() && appIds.isNotEmpty()) {
                            add(LauncherFolder(id, name, appIds, obj.optInt("col", 0), obj.optInt("row", 0), obj.optInt("page", 0)))
                        }
                    }
                }
            } catch (_: Exception) {
                emptyList()
            }
        }

        internal fun encodeStringList(items: List<String>): String {
            val array = JSONArray()
            items.forEach { if (it.isNotBlank()) array.put(it) }
            return array.toString()
        }

        internal fun decodeStringList(data: String?): List<String> {
            if (data.isNullOrBlank()) return emptyList()
            val trimmed = data.trim()
            if (trimmed.startsWith("[")) {
                return try {
                    val array = JSONArray(trimmed)
                    buildList(array.length()) {
                        for (i in 0 until array.length()) {
                            val item = array.optString(i)
                            if (item.isNotBlank()) add(item.currentAppId())
                        }
                    }
                } catch (_: Exception) {
                    emptyList()
                }
            }
            return data.split("|").filter { it.isNotBlank() }.map { it.currentAppId() }
        }

        internal fun encodeDrawerPages(pages: List<List<String>>): String {
            val outer = JSONArray()
            pages.forEach { page ->
                val inner = JSONArray()
                page.forEach { id -> if (id.isNotBlank()) inner.put(id) }
                outer.put(inner)
            }
            return outer.toString()
        }

        internal fun decodeDrawerPages(data: String): List<List<String>> {
            if (data.isBlank()) return emptyList()
            val trimmed = data.trim()
            if (trimmed.startsWith("[")) {
                return try {
                    val outer = JSONArray(trimmed)
                    buildList(outer.length()) {
                        for (i in 0 until outer.length()) {
                            val inner = outer.optJSONArray(i) ?: continue
                            val page = buildList(inner.length()) {
                                for (j in 0 until inner.length()) {
                                    val id = inner.optString(j)
                                    if (id.isNotBlank()) add(id.currentAppId())
                                }
                            }
                            add(page)
                        }
                    }
                } catch (_: Exception) {
                    emptyList()
                }
            }
            return data.split("|").map { page -> page.split(",").filter { pkg -> pkg.isNotBlank() }.map { it.currentAppId() } }
        }

        internal fun encodePinnedApps(apps: List<PinnedApp>): String {
            val array = JSONArray()
            apps.forEach { app ->
                val obj = JSONObject()
                    .put("id", app.packageName)
                    .put("col", app.col)
                    .put("row", app.row)
                    .put("page", app.page)
                array.put(obj)
            }
            return array.toString()
        }

        internal fun decodePinnedApps(data: String): List<PinnedApp> {
            if (data.isBlank()) return emptyList()
            val trimmed = data.trim()
            if (trimmed.startsWith("[")) {
                return try {
                    val array = JSONArray(trimmed)
                    buildList(array.length()) {
                        for (i in 0 until array.length()) {
                            val obj = array.optJSONObject(i) ?: continue
                            val id = obj.optString("id")
                            if (id.isNotBlank()) {
                                add(PinnedApp(id, obj.optInt("col", 0), obj.optInt("row", 0), obj.optInt("page", 0)))
                            }
                        }
                    }
                } catch (_: Exception) {
                    emptyList()
                }
            }
            return data.split("|").mapNotNull { entry ->
                val parts = entry.split(":")
                if (parts.size == 3 && parts[0].isNotBlank()) {
                    val col = parts[1].toIntOrNull()
                    val row = parts[2].toIntOrNull()
                    if (col != null && row != null) PinnedApp(parts[0], col, row) else null
                } else {
                    null
                }
            }
        }
    }
}
