package com.eli.lan.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.Window
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebView
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.eli.lan.SavedArchive
import com.eli.lan.SearchEngine
import com.eli.lan.SettingsManager
import com.eli.lan.WebArchiveManager
import com.eli.lan.data.db.LanDatabase
import com.eli.lan.data.db.entities.BookmarkEntity
import com.eli.lan.data.db.entities.TabEntity
import com.eli.lan.data.repository.TabSessionStorage
import com.eli.lan.engine.LanWebChromeClient
import com.eli.lan.engine.LanWebViewClient
import com.eli.lan.engine.ProfileManager
import com.eli.lan.engine.WebViewPool
import com.eli.lan.engine.download.BlobDownloadInterface
import com.eli.lan.engine.download.LanDownloadManager
import com.eli.lan.engine.reader.ReaderModeManager
import com.eli.lan.engine.shield.AdBlockEngine
import com.eli.lan.models.TabModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

sealed class JsDialogState {
    data class Alert(val message: String, val onConfirm: () -> Unit) : JsDialogState()
    data class Confirm(val message: String, val onConfirm: () -> Unit, val onCancel: () -> Unit) : JsDialogState()
    data class Prompt(val message: String, val defaultValue: String, val onConfirm: (String) -> Unit, val onCancel: () -> Unit) : JsDialogState()
}

class TabViewModel(
    application: Application,
    val settingsManager: SettingsManager
) : AndroidViewModel(application) {

    private val db = LanDatabase.getDatabase(application)
    private val tabDao = db.tabDao()
    private val historyDao = db.historyDao()
    private val bookmarkDao = db.bookmarkDao()

    val sessionStorage = TabSessionStorage(application)
    val webViewPool = WebViewPool(application, sessionStorage)
    val adBlockEngine = AdBlockEngine()
    val downloadManager = LanDownloadManager(application)
    val readerManager = ReaderModeManager()
    val archiveManager = WebArchiveManager(application)

    private val _tabs = mutableStateListOf<TabModel>()
    val tabs: List<TabModel> get() = _tabs

    val selectedTabIndex = mutableIntStateOf(0)
    private val savedStateHandle = androidx.lifecycle.SavedStateHandle()
    val currentTab: TabModel? get() = _tabs.getOrNull(selectedTabIndex.intValue)

    // Fullscreen HTML5 video state
    var fullscreenCustomView = mutableStateOf<View?>(null)
    private var customViewCallback: WebChromeClient.CustomViewCallback? = null

    // Find in page state
    var isFindInPageActive = mutableStateOf(false)
    var findQuery = mutableStateOf("")
    var findCurrentMatch = mutableIntStateOf(0)
    var findTotalMatches = mutableIntStateOf(0)

    // JS Dialog state
    var activeJsDialog = mutableStateOf<JsDialogState?>(null)

    // File chooser callback
    var filePathCallback: ValueCallback<Array<Uri>>? = null

    init {
        viewModelScope.launch {
            loadSavedTabs()
        }
    }

    private suspend fun loadSavedTabs() {
        val saved = withContext(Dispatchers.IO) { tabDao.getNormalTabsSync() }
        if (saved.isNotEmpty()) {
            _tabs.clear()
            saved.forEachIndexed { index, tabEntity ->
                _tabs.add(
                    TabModel(
                        id = tabEntity.id,
                        url = tabEntity.url,
                        title = tabEntity.title,
                        isIncognito = false,
                        lastAccessed = tabEntity.lastAccessed
                    )
                )
                if (tabEntity.isSelected) {
                    selectedTabIndex.intValue = index
                }
            }
            if (selectedTabIndex.intValue >= _tabs.size) {
                selectedTabIndex.intValue = 0
            }
        } else {
            addNewTab("lan://home")
        }
    }

    fun addNewTab(url: String = "lan://home", isIncognito: Boolean = false) {
        val newTab = TabModel(url = url, isIncognito = isIncognito)
        _tabs.add(newTab)
        selectedTabIndex.intValue = _tabs.size - 1
        persistTabs()
    }

    fun closeTab(index: Int) {
        if (index !in _tabs.indices) return
        val tab = _tabs.removeAt(index)
        webViewPool.destroyWebView(tab.id)

        if (_tabs.isEmpty()) {
            addNewTab("lan://home")
            return
        }

        if (selectedTabIndex.intValue >= _tabs.size) {
            selectedTabIndex.intValue = _tabs.size - 1
        }
        persistTabs()
    }

    fun closeAllTabs(incognitoOnly: Boolean = false) {
        if (incognitoOnly) {
            val toRemove = _tabs.filter { it.isIncognito }
            toRemove.forEach { tab ->
                val idx = _tabs.indexOf(tab)
                if (idx != -1) closeTab(idx)
            }
            ProfileManager.clearIncognitoData()
        } else {
            _tabs.forEach { webViewPool.destroyWebView(it.id) }
            _tabs.clear()
            addNewTab("lan://home")
        }
        persistTabs()
    }

    fun selectTab(index: Int) {
        if (index in _tabs.indices) {
            selectedTabIndex.intValue = index
            savedStateHandle["selected_tab_index"] = index
            val tab = _tabs[index]
            webViewPool.touchTab(tab.id)
            persistTabs()
        }
    }

    fun switchToNextTab() {
        if (_tabs.size > 1) {
            val next = (selectedTabIndex.intValue + 1) % _tabs.size
            selectTab(next)
        }
    }

    fun switchToPreviousTab() {
        if (_tabs.size > 1) {
            val prev = if (selectedTabIndex.intValue - 1 < 0) _tabs.size - 1 else selectedTabIndex.intValue - 1
            selectTab(prev)
        }
    }

    fun loadUrl(url: String) {
        val tab = currentTab ?: return
        if (isFindInPageActive.value) {
            clearFindInPage()
        }
        val cleanUrl = if (url.startsWith("file://")) url else adBlockEngine.cleanTrackingParameters(url)
        updateTab(selectedTabIndex.intValue) { it.copy(url = cleanUrl) }

        val webView = webViewPool.getWebView(tab.id)
        if (webView != null && cleanUrl != "lan://home" && !cleanUrl.startsWith("lan://")) {
            webView.settings.allowFileAccess = archiveManager.isArchiveUri(cleanUrl)
            webView.loadUrl(cleanUrl)
        }
    }

    fun openSavedArchive(archive: SavedArchive) {
        val fileUrl = Uri.fromFile(archive.file).toString()
        val tab = currentTab
        if (tab == null || (tab.url != "lan://home" && tab.url.isNotBlank())) {
            addNewTab(url = fileUrl, isIncognito = false)
            updateTab(selectedTabIndex.intValue) { it.copy(title = archive.title) }
        } else {
            updateTab(selectedTabIndex.intValue) { it.copy(title = archive.title, url = fileUrl) }
            webViewPool.getWebView(tab.id)?.let { wv ->
                wv.settings.allowFileAccess = archiveManager.isArchiveUri(fileUrl)
                wv.loadUrl(fileUrl)
            }
        }
    }

    fun reload() {
        val tab = currentTab ?: return
        val webView = webViewPool.getWebView(tab.id)
        webView?.reload()
    }

    fun goBack() {
        val tab = currentTab ?: return
        val webView = webViewPool.getWebView(tab.id)
        if (webView?.canGoBack() == true) {
            webView.goBack()
        }
    }

    fun goForward() {
        val tab = currentTab ?: return
        val webView = webViewPool.getWebView(tab.id)
        if (webView?.canGoForward() == true) {
            webView.goForward()
        }
    }

    fun stopLoading() {
        val tab = currentTab ?: return
        val webView = webViewPool.getWebView(tab.id)
        webView?.stopLoading()
    }

    fun updateTab(index: Int, transform: (TabModel) -> TabModel) {
        if (index in _tabs.indices) {
            val old = _tabs[index]
            val updated = transform(old)
            _tabs[index] = updated
            persistTabs()
        }
    }

    fun updateTabById(tabId: String, transform: (TabModel) -> TabModel) {
        val index = _tabs.indexOfFirst { it.id == tabId }
        if (index != -1) {
            updateTab(index, transform)
        }
    }

    fun recordHistoryVisit(tabId: String, url: String?) {
        val tab = _tabs.firstOrNull { it.id == tabId } ?: return
        val visitUrl = url?.takeIf { it.isNotBlank() } ?: tab.url
        if (visitUrl.isNotBlank() &&
            visitUrl != "lan://home" &&
            !visitUrl.startsWith("file://") &&
            !visitUrl.startsWith("lan://") &&
            !tab.isIncognito
        ) {
            val title = tab.title
            viewModelScope.launch(Dispatchers.IO) {
                historyDao.recordVisit(visitUrl, title)
            }
        }
    }

    fun toggleDesktopMode() {
        val index = selectedTabIndex.intValue
        val tab = currentTab ?: return
        val newDesktop = !tab.isDesktopMode
        updateTab(index) { it.copy(isDesktopMode = newDesktop) }

        val webView = webViewPool.getWebView(tab.id) ?: return
        viewModelScope.launch {
            val forceDark = settingsManager.forceDarkModeFlow.first()
            val js = settingsManager.javascriptEnabledFlow.first()
            webViewPool.applySettings(webView, forceDark, newDesktop, js)
            webView.reload()
        }
    }

    fun toggleReaderMode() {
        val tab = currentTab ?: return
        val webView = webViewPool.getWebView(tab.id) ?: return

        if (tab.isReaderModeActive) {
            // Revert back to original URL
            updateTab(selectedTabIndex.intValue) {
                it.copy(isReaderModeActive = false, readerArticle = null)
            }
            webView.loadUrl(tab.url)
        } else {
            readerManager.extractArticle(webView) { article ->
                if (article != null) {
                    viewModelScope.launch {
                        val theme = settingsManager.readerThemeFlow.first()
                        val fontSize = settingsManager.readerFontSizeFlow.first()
                        val html = readerManager.generateReaderHtml(article, theme, fontSize)
                        updateTab(selectedTabIndex.intValue) {
                            it.copy(isReaderModeActive = true, readerArticle = article)
                        }
                        webView.loadDataWithBaseURL(tab.url, html, "text/html", "UTF-8", null)
                    }
                }
            }
        }
    }

    fun bookmarkCurrentPage(isSpeedDial: Boolean = false, onResult: (Boolean) -> Unit) {
        val tab = currentTab ?: return
        if (tab.url.isBlank() || tab.url == "lan://home") return

        viewModelScope.launch(Dispatchers.IO) {
            val existing = bookmarkDao.getBookmarkByUrl(tab.url)
            if (existing != null) {
                bookmarkDao.delete(existing)
                withContext(Dispatchers.Main) { onResult(false) } // Removed
            } else {
                bookmarkDao.insert(
                    BookmarkEntity(
                        title = tab.title.ifBlank { tab.url },
                        url = tab.url,
                        isSpeedDial = isSpeedDial
                    )
                )
                withContext(Dispatchers.Main) { onResult(true) } // Added
            }
        }
    }

    fun captureActiveTabThumbnail(window: Window?) {
        val activeTab = currentTab ?: return
        if (activeTab.isIncognito) return
        val webView = webViewPool.getWebView(activeTab.id) ?: return
        if (window == null || webView.width <= 0 || webView.height <= 0) return

        try {
            val location = IntArray(2)
            webView.getLocationInWindow(location)
            val rect = Rect(location[0], location[1], location[0] + webView.width, location[1] + webView.height)

            val targetWidth = (webView.width * 0.45).toInt().coerceAtLeast(1)
            val targetHeight = (webView.height * 0.45).toInt().coerceAtLeast(1)
            val bitmap = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.ARGB_8888)

            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                PixelCopy.request(
                    window,
                    rect,
                    bitmap,
                    { result ->
                        if (result == PixelCopy.SUCCESS) {
                            viewModelScope.launch {
                                sessionStorage.saveThumbnail(activeTab.id, bitmap)
                            }
                        }
                    },
                    Handler(Looper.getMainLooper())
                )
            }
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    fun setFullscreenCustomView(view: View?, callback: WebChromeClient.CustomViewCallback?) {
        fullscreenCustomView.value = view
        customViewCallback = callback
    }

    fun exitFullscreen() {
        customViewCallback?.onCustomViewHidden()
        fullscreenCustomView.value = null
        customViewCallback = null
    }

    fun findInPage(query: String) {
        val tab = currentTab ?: return
        val webView = webViewPool.getWebView(tab.id) ?: return
        findQuery.value = query
        if (query.isNotBlank()) {
            webView.setFindListener { active, count, _ ->
                findCurrentMatch.intValue = if (count > 0) active + 1 else 0
                findTotalMatches.intValue = count
            }
            webView.findAllAsync(query)
        } else {
            webView.clearMatches()
            findCurrentMatch.intValue = 0
            findTotalMatches.intValue = 0
        }
    }

    fun findNext(forward: Boolean) {
        val tab = currentTab ?: return
        val webView = webViewPool.getWebView(tab.id) ?: return
        webView.findNext(forward)
    }

    fun clearFindInPage() {
        val tab = currentTab ?: return
        val webView = webViewPool.getWebView(tab.id)
        webView?.clearMatches()
        isFindInPageActive.value = false
        findQuery.value = ""
        findCurrentMatch.intValue = 0
        findTotalMatches.intValue = 0
    }

    private fun persistTabs() {
        val selectedIndex = selectedTabIndex.intValue
        val entities = _tabs
            .filter { !it.isIncognito }
            .mapIndexed { index, tab ->
                TabEntity(
                    id = tab.id,
                    url = tab.url,
                    title = tab.title,
                    isIncognito = false,
                    orderIndex = index,
                    lastAccessed = tab.lastAccessed,
                    isSelected = index == selectedIndex
                )
            }
        viewModelScope.launch(Dispatchers.IO) {
            tabDao.clearAll()
            tabDao.insertAll(entities)
        }
    }

    override fun onCleared() {
        super.onCleared()
        webViewPool.destroyAll()
    }
}
