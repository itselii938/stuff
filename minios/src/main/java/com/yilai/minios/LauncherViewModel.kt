package com.yilai.minios

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Context
import android.content.Intent
import android.content.pm.ApplicationInfo
import android.content.pm.LauncherApps
import android.content.pm.PackageManager
import android.graphics.Canvas
import android.graphics.drawable.AdaptiveIconDrawable
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.UserHandle
import android.os.UserManager
import android.provider.CalendarContract
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import android.widget.Toast
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.core.content.ContextCompat
import androidx.core.graphics.createBitmap
import androidx.core.graphics.scale
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.yilai.minios.data.IconShape
import com.yilai.minios.data.LauncherFolder
import com.yilai.minios.data.LauncherSettings
import com.yilai.minios.data.PinnedApp
import com.yilai.minios.data.SettingsRepository
import com.yilai.minios.model.AppInfo
import com.yilai.minios.model.FileSearchResult
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.StuffHubPrefs
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffLiveCardStore
import com.yilai.stuff.core.StuffLiveCardsSnapshot
import com.yilai.stuff.core.StuffLocationHelper
import com.yilai.stuff.core.StuffPermissionBroker
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

@OptIn(FlowPreview::class)
class LauncherViewModel(context: Context) : ViewModel() {

    private val appContext = context.applicationContext
    private val repository = SettingsRepository(appContext)
    private val iconCache = LruCache<String, ImageBitmap>(250)
    private val isRefreshing = AtomicBoolean(false)
    private val refreshQueued = AtomicBoolean(false)

    private val _allApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val allApps: StateFlow<List<AppInfo>> = _allApps

    val settings: StateFlow<LauncherSettings> = repository.settingsFlow
        .stateIn(viewModelScope, SharingStarted.Eagerly, LauncherSettings())

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery

    private val _fileResults = MutableStateFlow<List<FileSearchResult>>(emptyList())
    val fileResults: StateFlow<List<FileSearchResult>> = _fileResults

    private val _notificationCounts = MutableStateFlow<Map<String, Int>>(emptyMap())
    val notificationCounts: StateFlow<Map<String, Int>> = _notificationCounts

    private val _pinnedApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val pinnedApps: StateFlow<List<AppInfo>> = _pinnedApps

    private val _folders = MutableStateFlow<List<ResolvedFolder>>(emptyList())
    val folders: StateFlow<List<ResolvedFolder>> = _folders

    private val _dockApps = MutableStateFlow<List<AppInfo>>(emptyList())
    val dockApps: StateFlow<List<AppInfo>> = _dockApps

    private val _drawerPages = MutableStateFlow<List<List<AppInfo>>>(emptyList())
    val drawerPages: StateFlow<List<List<AppInfo>>> = _drawerPages

    private val _liveCards = MutableStateFlow(StuffLiveCardStore.read(appContext))
    val liveCards: StateFlow<StuffLiveCardsSnapshot> = _liveCards.asStateFlow()

    private val isRefreshingWidgets = AtomicBoolean(false)

    val filteredApps: StateFlow<List<AppInfo>> = combine(
        _allApps,
        _searchQuery.debounce(100)
    ) { apps, query ->
        val trimmed = query.trim()
        if (trimmed.isBlank()) apps
        else apps
            .filter { it.label.contains(trimmed, ignoreCase = true) }
            .sortedWith(
                compareBy<AppInfo> { !it.label.startsWith(trimmed, ignoreCase = true) }
                    .thenBy { it.label.lowercase() }
            )
    }.stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private var isAppsLoaded = false

    private val packageCallback = object : LauncherApps.Callback() {
        override fun onPackageRemoved(packageName: String, user: UserHandle) {
            evictPackageIcons(packageName)
            refreshApps()
        }

        override fun onPackageAdded(packageName: String, user: UserHandle) {
            evictPackageIcons(packageName)
            refreshApps()
        }

        override fun onPackageChanged(packageName: String, user: UserHandle) {
            evictPackageIcons(packageName)
            refreshApps()
        }

        override fun onPackagesAvailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean
        ) {
            packageNames.forEach(::evictPackageIcons)
            refreshApps()
        }

        override fun onPackagesUnavailable(
            packageNames: Array<out String>,
            user: UserHandle,
            replacing: Boolean
        ) {
            packageNames.forEach(::evictPackageIcons)
            refreshApps()
        }
    }

    init {
        refreshApps()
        viewModelScope.launch { repository.migrateWidgetLayout() }

        // Turning a mini-app off in settings has to remove it from home, dock, drawer and search
        // immediately, not on the next process start.
        viewModelScope.launch {
            StuffHubPrefs.stateFlow
                .map { it.disabledAppIds }
                .distinctUntilChanged()
                .collect { refreshApps() }
        }

        // A .stuffapp installed or removed from the store or settings has to reach the drawer
        // while the shell is still alive; each screen owns its own view model and registry read.
        viewModelScope.launch {
            MiniAppRegistry.revision.collect { refreshApps() }
        }

        // Search files safely on IO
        viewModelScope.launch(Dispatchers.IO) {
            _searchQuery
                .debounce(350)
                .collectLatest { query ->
                    if (query.isBlank() || query.length < 2) {
                        _fileResults.value = emptyList()
                    } else {
                        _fileResults.value = performFileSearch(query.trim())
                    }
                }
        }

        // Reconcile pinned apps & dock apps from settings
        viewModelScope.launch {
            combine(settings, _allApps) { currentSettings, all ->
                currentSettings to all
            }.collectLatest { (currentSettings, all) ->
                if (all.isEmpty()) {
                    _pinnedApps.value = emptyList()
                    _dockApps.value = emptyList()
                    return@collectLatest
                }

                val byId = all.associateBy { it.appId }
                val byPackage = all.groupBy { it.packageName }

                fun resolveApp(savedId: String): AppInfo? {
                    return byId[savedId] ?: byPackage[savedId]?.firstOrNull()
                }

                // Pinned apps
                val resolvedPinned = mutableListOf<AppInfo>()
                val cleanedPinned = mutableListOf<PinnedApp>()
                val seenPinnedIds = mutableSetOf<String>()

                for (pinned in currentSettings.pinnedApps) {
                    val app = resolveApp(pinned.packageName) ?: continue
                    if (seenPinnedIds.add(app.appId)) {
                        val col = pinned.col.coerceIn(0, HOME_COLUMNS - 1)
                        val row = pinned.row.coerceIn(0, HOME_ROWS - 1)
                        val page = pinned.page.coerceIn(0, 5)
                        resolvedPinned.add(app.copy(homeScreenPos = IntOffset(col, row), homeScreenPage = page))
                        cleanedPinned.add(PinnedApp(app.appId, col, row, page))
                    }
                }
                _pinnedApps.value = resolvedPinned

                if (cleanedPinned != currentSettings.pinnedApps) {
                    repository.updatePinnedApps(cleanedPinned)
                }

                // Folders
                val resolvedFolders = mutableListOf<ResolvedFolder>()
                val cleanedFolders = mutableListOf<LauncherFolder>()
                for (folder in currentSettings.folders) {
                    val appsInFolder = folder.appIds.mapNotNull(::resolveApp).distinctBy { it.appId }
                    if (appsInFolder.isNotEmpty()) {
                        val col = folder.col.coerceIn(0, HOME_COLUMNS - 1)
                        val row = folder.row.coerceIn(0, HOME_ROWS - 1)
                        val page = folder.page.coerceIn(0, 5)
                        resolvedFolders.add(
                            ResolvedFolder(
                                id = folder.id,
                                name = folder.name,
                                apps = appsInFolder,
                                col = col,
                                row = row,
                                page = page
                            )
                        )
                        cleanedFolders.add(folder.copy(appIds = appsInFolder.map { it.appId }, col = col, row = row, page = page))
                    }
                }
                _folders.value = resolvedFolders
                if (cleanedFolders != currentSettings.folders) {
                    repository.updateFolders(cleanedFolders)
                }

                // Seed default Stuff folders on very first launch
                if (currentSettings.pinnedApps.isEmpty() && currentSettings.folders.isEmpty()) {
                    val grouped = MiniAppRegistry.drawerApps().groupBy { it.defaultFolder }
                    val folderOrder = listOf("AI", "Utilities", "Media", "Games", "System")
                    val seeded = folderOrder.mapIndexedNotNull { idx, folderName ->
                        val ids = grouped[folderName]?.map { it.id }.orEmpty()
                        if (ids.isEmpty()) null
                        else LauncherFolder(
                            id = "default_${folderName.lowercase()}",
                            name = folderName,
                            appIds = ids,
                            col = idx % HOME_COLUMNS,
                            row = idx / HOME_COLUMNS
                        )
                    }
                    if (seeded.isNotEmpty()) {
                        repository.updateFolders(seeded)
                    }
                }

                // Dock apps
                if (!currentSettings.isDockCustomized && currentSettings.dockApps.isEmpty()) {
                    val defaultDockIds = listOf("shallowfind", "lan", "camera", "files", "clock")
                    val defaultDock = defaultDockIds.mapNotNull(::resolveApp)
                    _dockApps.value = defaultDock.ifEmpty { all.take(5) }
                } else {
                    val resolvedDock = currentSettings.dockApps.mapNotNull(::resolveApp).distinctBy { it.appId }
                    _dockApps.value = resolvedDock
                    val cleanedDockIds = resolvedDock.map { it.appId }
                    if (cleanedDockIds != currentSettings.dockApps) {
                        repository.updateDockApps(cleanedDockIds, markCustomized = currentSettings.isDockCustomized)
                    }
                }
            }
        }

        // Reconcile drawer pages
        viewModelScope.launch {
            combine(settings, _allApps) { currentSettings, all ->
                currentSettings.drawerPages to all
            }.collectLatest { (savedPages, all) ->
                if (all.isEmpty()) {
                    _drawerPages.value = emptyList()
                    return@collectLatest
                }

                val byId = all.associateBy { it.appId }
                val byPackage = all.groupBy { it.packageName }
                val seenAppIds = mutableSetOf<String>()

                val currentPages = savedPages.map { page ->
                    page.mapNotNull { savedId ->
                        val app = byId[savedId] ?: byPackage[savedId]?.firstOrNull()
                        if (app != null && seenAppIds.add(app.appId)) app else null
                    }.toMutableList()
                }.toMutableList()

                if (currentPages.isEmpty()) {
                    currentPages.add(mutableListOf())
                }

                val newApps = all.filter { it.appId !in seenAppIds }
                if (newApps.isNotEmpty()) {
                    currentPages[currentPages.lastIndex].addAll(newApps)
                }

                _drawerPages.value = currentPages

                val reconciledIds = currentPages.map { page -> page.map { it.appId } }
                if (reconciledIds != savedPages) {
                    repository.updateDrawerPages(reconciledIds)
                }
            }
        }
    }

    fun loadApps() {
        if (isAppsLoaded) return
        refreshApps()
    }

    fun refreshApps() {
        if (!isRefreshing.compareAndSet(false, true)) {
            refreshQueued.set(true)
            return
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                // The sideloaded list lives on disk, so another process (an isolated store) can
                // have changed it since this one last looked.
                runCatching { MiniAppRegistry.syncSideloaded(appContext, MiniAppRegistry.byId("appstore")?.iconRes ?: 0) }
                val appList = MiniAppRegistry.drawerApps().map { spec ->
                    val cachedBitmap = iconCache.get(spec.id) ?: run {
                        val decoded = if (spec.role == com.yilai.stuff.core.MiniAppRole.SIDELOADED) {
                            loadSideloadedIconBitmap(spec)
                        } else {
                            try {
                                ContextCompat.getDrawable(appContext, spec.iconRes)
                                    ?.let { drawableToImageBitmap(it) }
                            } catch (_: Exception) {
                                null
                            }
                        }
                        if (decoded != null) {
                            iconCache.put(spec.id, decoded)
                        }
                        decoded
                    }
                    AppInfo(
                        label = spec.name,
                        packageName = appContext.packageName,
                        appId = spec.id,
                        uniqueKey = spec.id,
                        componentName = null,
                        userHandle = null,
                        isWorkProfile = false,
                        iconBitmap = cachedBitmap,
                        isUninstallable = false
                    )
                }.sortedBy { it.label.lowercase() }

                val disabled = MiniAppRegistry.effectiveDisabledIds(StuffHubPrefs.stateFlow.value.disabledAppIds)
                _allApps.value = appList.filter { it.appId !in disabled }
                isAppsLoaded = true
            } catch (e: Exception) {
                Log.e(TAG, "Error loading bundled mini-apps", e)
            } finally {
                isRefreshing.set(false)
                if (refreshQueued.compareAndSet(true, false)) refreshApps()
            }
        }
    }

    private fun loadSideloadedIconBitmap(spec: com.yilai.stuff.core.MiniAppSpec): ImageBitmap? {
        if (spec.sideloadKind != com.yilai.stuff.core.sideload.StuffSideloadManifest.KIND_APK) {
            return null
        }
        val pm = appContext.packageManager
        val pkg = spec.sideloadPackage
        if (!pkg.isNullOrBlank()) {
            val installedDrawable = runCatching { pm.getApplicationIcon(pkg) }.getOrNull()
            if (installedDrawable != null) {
                return runCatching { drawableToImageBitmap(installedDrawable) }.getOrNull()
            }
        }
        val rootDir = spec.sideloadRootDir?.takeIf { it.isNotBlank() } ?: return null
        val apkFile = File(rootDir, com.yilai.stuff.core.sideload.StuffSideloadStore.APK_COPY_NAME)
        if (!apkFile.isFile) return null
        return runCatching {
            val info = pm.getPackageArchiveInfo(apkFile.absolutePath, 0) ?: return null
            val appInfo = info.applicationInfo ?: return null
            appInfo.sourceDir = apkFile.absolutePath
            appInfo.publicSourceDir = apkFile.absolutePath
            drawableToImageBitmap(appInfo.loadIcon(pm))
        }.getOrNull()
    }

    private fun evictPackageIcons(packageName: String) {
        val keysToRemove = iconCache.snapshot().keys.filter { key ->
            key.startsWith("$packageName/")
        }
        keysToRemove.forEach { iconCache.remove(it) }
    }

    private fun drawableToImageBitmap(drawable: Drawable): ImageBitmap {
        val maxSize = 192
        val rawWidth = drawable.intrinsicWidth.takeIf { it > 0 } ?: maxSize
        val rawHeight = drawable.intrinsicHeight.takeIf { it > 0 } ?: maxSize
        val scale = minOf(1f, maxSize.toFloat() / maxOf(rawWidth, rawHeight))
        val targetWidth = (rawWidth * scale).toInt().coerceAtLeast(1)
        val targetHeight = (rawHeight * scale).toInt().coerceAtLeast(1)

        if (drawable is BitmapDrawable && drawable.bitmap != null) {
            val src = drawable.bitmap
            if (src.width <= maxSize && src.height <= maxSize) {
                return src.asImageBitmap()
            }
            return src.scale(targetWidth, targetHeight).asImageBitmap()
        }

        if (drawable is AdaptiveIconDrawable) {
            val bitmap = createBitmap(targetWidth, targetHeight)
            val canvas = Canvas(bitmap)
            // Draw AdaptiveIconDrawable layers without the system's OEM icon mask so LauncherTheme
            // squircle clipping applies uniformly to both PNG and vector/XML mini-app icons.
            val insetX = targetWidth / 4
            val insetY = targetHeight / 4
            drawable.background?.let { bg ->
                bg.setBounds(-insetX, -insetY, targetWidth + insetX, targetHeight + insetY)
                bg.draw(canvas)
            }
            drawable.foreground?.let { fg ->
                fg.setBounds(-insetX, -insetY, targetWidth + insetX, targetHeight + insetY)
                fg.draw(canvas)
            }
            return bitmap.asImageBitmap()
        }

        val bitmap = createBitmap(targetWidth, targetHeight)
        val canvas = Canvas(bitmap)
        drawable.setBounds(0, 0, targetWidth, targetHeight)
        drawable.draw(canvas)
        return bitmap.asImageBitmap()
    }

    private fun registerPackageCallback() {
        val launcherApps = appContext.getSystemService(Context.LAUNCHER_APPS_SERVICE) as LauncherApps
        launcherApps.registerCallback(packageCallback, Handler(Looper.getMainLooper()))
    }

    fun launchApp(context: Context, app: AppInfo) {
        com.yilai.stuff.core.StuffChannels.current.onAppLaunch(context, app.appId)
        MiniAppWindowLauncher.launch(context, app.appId)
    }

    fun updateIconShape(shape: IconShape) {
        viewModelScope.launch { repository.updateIconShape(shape) }
    }

    fun updateWallpaper(uri: String?) {
        viewModelScope.launch {
            if (uri == null) {
                withContext(Dispatchers.IO) {
                    File(appContext.filesDir, WALLPAPER_FILE_NAME).delete()
                }
            }
            repository.updateWallpaperUri(uri)
        }
    }

    fun savePickedWallpaper(uri: Uri) {
        viewModelScope.launch {
            val persistedUri = withContext(Dispatchers.IO) {
                try {
                    val destFile = File(appContext.filesDir, WALLPAPER_FILE_NAME)
                    appContext.contentResolver.openInputStream(uri)?.use { input ->
                        destFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    if (destFile.exists() && destFile.length() > 0L) {
                        Uri.fromFile(destFile).toString()
                    } else {
                        uri.toString()
                    }
                } catch (e: Exception) {
                    Log.w(TAG, "Could not copy wallpaper locally, using source URI", e)
                    uri.toString()
                }
            }
            repository.updateWallpaperUri(persistedUri)
        }
    }

    fun onSearchQueryChanged(query: String) {
        _searchQuery.value = query
    }

    fun pinApp(appId: String, position: IntOffset, mergeIntoFolder: Boolean = true, page: Int = 0) {
        viewModelScope.launch {
            repository.pinApp(appId, position.x, position.y, HOME_COLUMNS, HOME_ROWS, mergeIntoFolder, page)
        }
    }

    fun unpinApp(appId: String) {
        viewModelScope.launch {
            repository.unpinApp(appId)
        }
    }

    fun setDevOptionsUnlocked(unlocked: Boolean) {
        viewModelScope.launch { repository.setDevOptionsUnlocked(unlocked) }
    }

    fun setUseParticlesWallpaper(enabled: Boolean) {
        viewModelScope.launch { repository.setUseParticlesWallpaper(enabled) }
    }

    fun setHomePageCount(count: Int) {
        viewModelScope.launch { repository.setHomePageCount(count) }
    }

    fun updateQuickPanelConfig(config: com.yilai.minios.data.QuickPanelConfig) {
        viewModelScope.launch { repository.updateQuickPanelConfig(config) }
    }

    fun createFolder(name: String, appIds: List<String>, position: IntOffset = IntOffset(0, 0), page: Int = 0) {
        viewModelScope.launch {
            repository.createFolder(name, appIds, position.x, position.y, HOME_COLUMNS, HOME_ROWS, page)
        }
    }

    fun moveWidget(widgetId: String, col: Int, row: Int, page: Int = 0) {
        viewModelScope.launch {
            repository.moveWidget(widgetId, col, row, WIDGET_COLUMNS, WIDGET_ROWS, HOME_COLUMNS, page)
        }
    }

    fun moveFolder(folderId: String, position: IntOffset, page: Int = 0) {
        viewModelScope.launch {
            repository.moveFolder(folderId, position.x, position.y, HOME_COLUMNS, HOME_ROWS, page)
        }
    }

    fun renameFolder(folderId: String, newName: String) {
        viewModelScope.launch {
            repository.renameFolder(folderId, newName)
        }
    }

    fun addAppToFolder(folderId: String, appId: String) {
        viewModelScope.launch {
            repository.addAppToFolder(folderId, appId)
        }
    }

    fun removeAppFromFolder(folderId: String, appId: String, pinToHome: Boolean = false) {
        viewModelScope.launch {
            repository.removeAppFromFolder(folderId, appId, pinToHome, HOME_COLUMNS, HOME_ROWS)
        }
    }

    fun deleteFolder(folderId: String) {
        viewModelScope.launch {
            repository.deleteFolder(folderId)
        }
    }

    fun setShowDock(show: Boolean) {
        viewModelScope.launch { repository.setShowDock(show) }
    }

    fun updateDockApps(appIds: List<String>) {
        viewModelScope.launch { repository.updateDockApps(appIds, markCustomized = true) }
    }

    fun resetDockToDefault() {
        viewModelScope.launch { repository.resetDockToDefault() }
    }

    fun moveAppOutOfFolder(sourceFolderId: String, appId: String, position: IntOffset, page: Int = 0) {
        viewModelScope.launch {
            repository.moveAppOutOfFolder(sourceFolderId, appId, position.x, position.y, HOME_COLUMNS, HOME_ROWS, page)
        }
    }

    fun pinToDock(appId: String) {
        viewModelScope.launch {
            repository.pinToDock(appId)
        }
    }

    fun unpinFromDock(appId: String) {
        viewModelScope.launch {
            repository.unpinFromDock(appId)
        }
    }

    fun updateNotificationCounts(counts: Map<String, Int>) {
        _notificationCounts.value = counts
    }

    private fun performFileSearch(query: String): List<FileSearchResult> {
        if (!StuffPermissionBroker.allowsDeviceSharedData(appContext)) return emptyList()
        val results = mutableListOf<FileSearchResult>()
        val escaped = query
            .replace("\\", "\\\\")
            .replace("%", "\\%")
            .replace("_", "\\_")

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.MIME_TYPE
        )
        val selection = "${MediaStore.Files.FileColumns.DISPLAY_NAME} LIKE ? ESCAPE '\\'"
        val selectionArgs = arrayOf("%$escaped%")
        val baseUri = MediaStore.Files.getContentUri("external")

        try {
            appContext.contentResolver.query(
                baseUri,
                projection,
                selection,
                selectionArgs,
                "${MediaStore.Files.FileColumns.DATE_MODIFIED} DESC"
            )?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val nameIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MIME_TYPE)
                while (cursor.moveToNext() && results.size < 40) {
                    val name = cursor.getString(nameIdx) ?: continue
                    val id = cursor.getLong(idIdx)
                    val mime = cursor.getString(mimeIdx)
                    results.add(
                        FileSearchResult(
                            displayName = name,
                            uri = ContentUris.withAppendedId(baseUri, id),
                            mimeType = mime
                        )
                    )
                }
            }
        } catch (e: SecurityException) {
            Log.w(TAG, "Missing media permission for file search", e)
        } catch (e: Exception) {
            Log.e(TAG, "Error searching files", e)
        }
        return results
            .sortedWith(
                compareBy<FileSearchResult> { !it.displayName.startsWith(query, ignoreCase = true) }
                    .thenBy { it.displayName.lowercase() }
            )
            .take(10)
    }

    fun openFileResult(context: Context, file: FileSearchResult) {
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(file.uri, file.mimeType ?: "*/*")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No app available to open ${file.displayName}", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to open file ${file.displayName}", e)
            Toast.makeText(context, "Unable to open file", Toast.LENGTH_SHORT).show()
        }
    }

    fun setHighSecurityMode(enabled: Boolean) {
        viewModelScope.launch { repository.setHighSecurityMode(enabled) }
    }

    fun updateHighSecurityApps(apps: List<String>) {
        viewModelScope.launch { repository.updateHighSecurityApps(apps) }
    }

    fun addWakeEvent(timestamp: String) {
        viewModelScope.launch { repository.addWakeEvent(timestamp) }
    }

    fun updateCustomPin(pin: String) {
        viewModelScope.launch { repository.updateCustomPin(pin) }
    }

    fun verifyPin(input: String): Boolean {
        return SettingsRepository.verifyCustomPin(input, settings.value.customPin)
    }

    fun reorderAppInDrawer(fromPage: Int, fromIndex: Int, toPage: Int, toIndex: Int) {
        val current = _drawerPages.value.map { it.toMutableList() }.toMutableList()
        if (fromPage !in current.indices || toPage !in current.indices) return
        if (fromIndex !in current[fromPage].indices) return

        val app = current[fromPage].removeAt(fromIndex)
        val targetIndex = toIndex.coerceIn(0, current[toPage].size)
        current[toPage].add(targetIndex, app)

        while (current.size > 1 && current.last().isEmpty()) {
            current.removeAt(current.lastIndex)
        }

        viewModelScope.launch {
            repository.updateDrawerPages(current.map { page -> page.map { it.appId } })
        }
    }

    fun createNewDrawerPage() {
        val current = _drawerPages.value.map { it.toMutableList() }.toMutableList()
        current.add(mutableListOf())
        viewModelScope.launch {
            repository.updateDrawerPages(current.map { page -> page.map { it.appId } })
        }
    }

    fun removeEmptyDrawerPage(pageIndex: Int) {
        val current = _drawerPages.value.map { it.toMutableList() }.toMutableList()
        if (current.size <= 1 || pageIndex !in current.indices || current[pageIndex].isNotEmpty()) return
        current.removeAt(pageIndex)
        viewModelScope.launch {
            repository.updateDrawerPages(current.map { page -> page.map { it.appId } })
        }
    }

    fun sortDrawerAlphabetically() {
        val currentPages = _drawerPages.value
        if (currentPages.isEmpty()) return
        // Sort alphabetically *within each page* so the user's page grouping is preserved.
        val sortedPages = currentPages.map { page ->
            page.sortedBy { it.label.lowercase() }.map { it.appId }
        }
        viewModelScope.launch {
            repository.updateDrawerPages(sortedPages)
        }
    }

    private val settingsUiPrefs by lazy {
        appContext.getSharedPreferences("stuff_settings_ui", Context.MODE_PRIVATE)
    }

    val settingsScrollIndex: Int
        get() = settingsUiPrefs.getInt("scroll_index", 0)

    val settingsScrollOffset: Int
        get() = settingsUiPrefs.getInt("scroll_offset", 0)

    fun setWidgetVisibility(widgetId: String, visible: Boolean) {
        viewModelScope.launch { repository.setWidgetVisibility(widgetId, visible) }
    }

    fun addAppWidget(appWidgetId: Int) {
        viewModelScope.launch {
            val placed = repository.addAppWidget("aw:$appWidgetId")
            if (!placed) {
                // No free two-row band on any page: drop the binding instead of leaking it.
                com.yilai.minios.AppWidgetBridge.deleteId(appContext, appWidgetId)
                android.widget.Toast.makeText(
                    appContext,
                    "No room on the home screen for this widget",
                    android.widget.Toast.LENGTH_LONG
                ).show()
            }
        }
    }

    fun resizeWidget(widgetId: String, colSpan: Int, rowSpan: Int) {
        viewModelScope.launch {
            val ok = repository.resizeWidget(
                widgetId = widgetId,
                colSpan = colSpan,
                rowSpan = rowSpan,
                columns = WIDGET_COLUMNS,
                rows = WIDGET_ROWS,
                iconColumns = HOME_COLUMNS
            )
            if (!ok) {
                android.widget.Toast.makeText(
                    appContext,
                    "Not enough free grid space to resize",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            }
        }
    }

    fun removeAppWidget(appWidgetId: Int) {
        viewModelScope.launch { repository.removeWidget("aw:$appWidgetId") }
        com.yilai.minios.AppWidgetBridge.deleteId(appContext, appWidgetId)
    }

    fun refreshLiveCards(forceWeather: Boolean = false) {
        _liveCards.value = StuffLiveCardStore.read(appContext)
        if (!isRefreshingWidgets.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            try {
                refreshLatestNoteWidget()
                refreshCalendarNextEventWidget()
                _liveCards.value = StuffLiveCardStore.read(appContext)
                refreshWeatherWidgetIfNeeded(forceWeather)
                _liveCards.value = StuffLiveCardStore.read(appContext)
            } finally {
                isRefreshingWidgets.set(false)
            }
        }
    }

    fun sendMusicWidgetAction(action: String) {
        runCatching {
            val intent = Intent(action).apply {
                setClassName(appContext.packageName, "com.eli.music.MusicPlaybackService")
            }
            appContext.startService(intent)
        }
        viewModelScope.launch {
            kotlinx.coroutines.delay(300L)
            _liveCards.value = StuffLiveCardStore.read(appContext)
        }
    }

    private fun refreshLatestNoteWidget() {
        val file = File(appContext.filesDir, "notes/notes_store.json")
        if (!file.exists()) {
            StuffLiveCardStore.updateLatestNote(appContext, null, null)
            return
        }
        runCatching {
            val arr = JSONObject(file.readText()).optJSONArray("notes")
            if (arr == null || arr.length() == 0) {
                StuffLiveCardStore.updateLatestNote(appContext, null, null)
                return
            }
            var bestUpdated = Long.MIN_VALUE
            var bestPinned = false
            var bestTitle: String? = null
            var bestPreview: String? = null
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val pinned = obj.optBoolean("isPinned", false)
                val updated = obj.optLong("updatedAt", 0L)
                val take = bestTitle == null ||
                    (pinned && !bestPinned) ||
                    (pinned == bestPinned && updated > bestUpdated)
                if (take) {
                    bestPinned = pinned
                    bestUpdated = updated
                    val rawTitle = obj.optString("title", "").trim()
                    val rawContent = obj.optString("content", "").trim()
                    bestTitle = rawTitle.ifBlank { "Untitled Note" }
                    bestPreview = rawContent.lineSequence().firstOrNull { it.isNotBlank() }?.take(48)
                        ?: "Tap to edit"
                }
            }
            StuffLiveCardStore.updateLatestNote(appContext, bestTitle, bestPreview)
        }
    }

    private fun refreshCalendarNextEventWidget() {
        val hasCal = ContextCompat.checkSelfPermission(appContext, Manifest.permission.READ_CALENDAR) ==
            PackageManager.PERMISSION_GRANTED
        if (!hasCal) {
            StuffLiveCardStore.updateNextEvent(appContext, null, null)
            return
        }
        val now = System.currentTimeMillis()
        val end = now + 7L * 24L * 60L * 60L * 1000L
        runCatching {
            val builder = CalendarContract.Instances.CONTENT_URI.buildUpon()
            ContentUris.appendId(builder, now)
            ContentUris.appendId(builder, end)
            appContext.contentResolver.query(
                builder.build(),
                arrayOf(CalendarContract.Instances.TITLE, CalendarContract.Instances.BEGIN),
                null,
                null,
                "${CalendarContract.Instances.BEGIN} ASC"
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val title = cursor.getString(0)?.takeIf { it.isNotBlank() } ?: "Event"
                    val begin = cursor.getLong(1)
                    val timeLabel = SimpleDateFormat("EEE HH:mm", Locale.UK).format(Date(begin))
                    StuffLiveCardStore.updateNextEvent(appContext, title, timeLabel)
                } else {
                    StuffLiveCardStore.updateNextEvent(appContext, null, null)
                }
            }
        }
    }

    @Volatile
    private var lastWeatherAttemptMs = 0L

    private suspend fun refreshWeatherWidgetIfNeeded(force: Boolean) {
        val current = StuffLiveCardStore.read(appContext)
        val powerSave = (appContext.getSystemService(Context.POWER_SERVICE) as? android.os.PowerManager)
            ?.isPowerSaveMode == true
        val thresholdMs = if (powerSave) 2L * 60L * 60L * 1000L else 30L * 60L * 1000L
        val stale = current.weatherTemp.isNullOrBlank() ||
            System.currentTimeMillis() - current.weatherUpdatedAtMs > thresholdMs
        if (!force && !stale) return
        val nowMs = System.currentTimeMillis()
        if (!force && nowMs - lastWeatherAttemptMs < 5L * 60L * 1000L) return
        lastWeatherAttemptMs = nowMs

        var lat: Double? = null
        var lon: Double? = null
        var cityLabel = current.weatherCity ?: "Local Weather"

        val cacheFile = File(appContext.filesDir, "weather_cache.json")
        if (cacheFile.exists()) {
            runCatching {
                val obj = JSONObject(cacheFile.readText())
                val c = obj.optString("city")
                if (c.isNotBlank()) cityLabel = c
                if (obj.has("lat") && obj.has("lon")) {
                    lat = obj.getDouble("lat")
                    lon = obj.getDouble("lon")
                }
            }
        }

        if (StuffLocationHelper.hasLocationPermission(appContext)) {
            val fresh = StuffLocationHelper.getFreshLocation(appContext, timeoutMs = 4_000L, allowCachedFallback = true)
            if (fresh != null) {
                lat = fresh.latitude
                lon = fresh.longitude
            }
        }

        val resolvedLat = lat ?: return
        val resolvedLon = lon ?: return
        runCatching {
            val url = "https://api.open-meteo.com/v1/forecast?latitude=$resolvedLat&longitude=$resolvedLon" +
                "&current=temperature_2m,weather_code,is_day&timezone=auto"
            val conn = (URL(url).openConnection() as HttpURLConnection).apply {
                connectTimeout = 5_000
                readTimeout = 5_000
            }
            val body = try {
                conn.inputStream.bufferedReader().use { it.readText() }
            } finally {
                conn.disconnect()
            }
            val curObj = JSONObject(body).optJSONObject("current") ?: return
            val tempC = curObj.optDouble("temperature_2m", Double.NaN)
            val code = curObj.optInt("weather_code", 0)
            val isDay = curObj.optInt("is_day", 1) == 1
            if (!tempC.isNaN()) {
                StuffLiveCardStore.updateWeather(
                    appContext,
                    "${tempC.roundToInt()}°C",
                    weatherCodeLabel(code),
                    cityLabel,
                    code,
                    isDay
                )
            }
        }
    }

    private fun weatherCodeLabel(code: Int): String = when (code) {
        0 -> "Clear"
        1, 2, 3 -> "Cloudy"
        45, 48 -> "Fog"
        51, 53, 55, 61, 63, 65, 80, 81, 82 -> "Rain"
        71, 73, 75, 85, 86 -> "Snow"
        95, 96, 99 -> "Thunder"
        else -> "Weather"
    }

    fun updateSettingsScrollPosition(index: Int, offset: Int) {
        settingsUiPrefs.edit()
            .putInt("scroll_index", index.coerceAtLeast(0))
            .putInt("scroll_offset", offset.coerceAtLeast(0))
            .apply()
    }

    override fun onCleared() = Unit

    data class ResolvedFolder(
        val id: String,
        val name: String,
        val apps: List<AppInfo>,
        val col: Int,
        val row: Int,
        val page: Int = 0
    )

    private data class RawAppEntry(
        val label: String,
        val packageName: String,
        val componentName: android.content.ComponentName,
        val userHandle: UserHandle,
        val userSerial: Long,
        val isWorkProfile: Boolean,
        val uniqueKey: String,
        val isUninstallable: Boolean,
        val drawableProvider: () -> Drawable
    )

    companion object {
        private const val TAG = "LauncherViewModel"
        private const val WALLPAPER_FILE_NAME = "custom_wallpaper"
        const val WIDGET_COLUMNS = 2
        const val WIDGET_ROWS = 5
        const val HOME_COLUMNS = 4
        const val HOME_ROWS = 5
    }
}
