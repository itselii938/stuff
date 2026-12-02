package com.eli.lan.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.eli.lan.SavedArchive
import com.eli.lan.SearchEngine
import com.eli.lan.SettingsManager
import com.eli.lan.WebArchiveManager
import com.eli.lan.data.db.LanDatabase
import kotlinx.coroutines.launch
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settingsManager: SettingsManager,
    onBack: () -> Unit,
    onClearData: () -> Unit,
    onOpenArchive: (SavedArchive) -> Unit = {}
) {
    val coroutineScope = rememberCoroutineScope()
    val context = LocalContext.current
    val archiveManager = remember { WebArchiveManager(context) }

    val currentSearchEngine by settingsManager.searchEngineFlow.collectAsState(SearchEngine.GOOGLE)
    val homepageUrl by settingsManager.homepageUrlFlow.collectAsState("lan://home")
    val forceDarkMode by settingsManager.forceDarkModeFlow.collectAsState(false)
    val userAgentType by settingsManager.userAgentTypeFlow.collectAsState("Mobile")
    val maxTabsInMemory by settingsManager.maxTabsInMemoryFlow.collectAsState(5)
    val adBlockEnabled by settingsManager.adBlockEnabledFlow.collectAsState(true)
    val adBlockCount by settingsManager.adBlockCountFlow.collectAsState(0L)
    val doNotTrack by settingsManager.doNotTrackFlow.collectAsState(true)
    val httpsOnly by settingsManager.httpsOnlyFlow.collectAsState(false)
    val readerTheme by settingsManager.readerThemeFlow.collectAsState("Sepia")

    var showHomepageDialog by remember { mutableStateOf(false) }
    var showMaxTabsDialog by remember { mutableStateOf(false) }
    var showReaderThemeDialog by remember { mutableStateOf(false) }
    var showOfflineArchivesDialog by remember { mutableStateOf(false) }
    var showClearDataDialog by remember { mutableStateOf(false) }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            com.yilai.stuff.core.StuffFloatingTopBar(
                title = "Settings",
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) { sourceModifier ->
        LazyColumn(
            modifier = sourceModifier.fillMaxSize(),
            contentPadding = PaddingValues(top = topInset + 68.dp, bottom = bottomInset + 24.dp)
        ) {
            item { SettingHeader("Search") }
            item {
                SearchEngineSetting(
                    current = currentSearchEngine,
                    onSelect = { coroutineScope.launch { settingsManager.saveSearchEngine(it) } }
                )
            }

            item { SettingHeader("Privacy & Lan Shield") }
            item {
                SettingsSwitchItem(
                    title = "Lan Shield Ad & Tracker Blocker",
                    subtitle = if (adBlockEnabled) "Active ($adBlockCount blocked)" else "Disabled",
                    icon = Icons.Default.Security,
                    checked = adBlockEnabled,
                    onCheckedChange = { coroutineScope.launch { settingsManager.saveAdBlockEnabled(it) } }
                )
            }
            item {
                SettingsSwitchItem(
                    title = "Do Not Track (DNT) & GPC",
                    subtitle = "Request websites not to sell or track your browsing activity",
                    icon = Icons.Default.PrivacyTip,
                    checked = doNotTrack,
                    onCheckedChange = { coroutineScope.launch { settingsManager.saveDoNotTrack(it) } }
                )
            }
            item {
                SettingsSwitchItem(
                    title = "HTTPS-Only Mode",
                    subtitle = "Automatically upgrade connections to secure HTTPS",
                    icon = Icons.Default.Lock,
                    checked = httpsOnly,
                    onCheckedChange = { coroutineScope.launch { settingsManager.saveHttpsOnly(it) } }
                )
            }

            item { SettingHeader("Appearance & Reading") }
            item {
                SettingsSwitchItem(
                    title = "Force Dark Mode",
                    subtitle = "Renders dark themes on web pages via Algorithmic Darkening",
                    icon = Icons.Default.Palette,
                    checked = forceDarkMode,
                    onCheckedChange = { coroutineScope.launch { settingsManager.saveForceDarkMode(it) } }
                )
            }
            item {
                SettingsListItem(
                    title = "Reader Mode Theme",
                    subtitle = readerTheme,
                    icon = Icons.Default.MenuBook,
                    onClick = { showReaderThemeDialog = true }
                )
            }

            item { SettingHeader("General") }
            item {
                SettingsListItem(
                    title = "Homepage",
                    subtitle = if (homepageUrl == "lan://home") "览 Start Page" else homepageUrl,
                    icon = Icons.Default.Home,
                    onClick = { showHomepageDialog = true }
                )
            }
            item {
                SettingsListItem(
                    title = "Default User Agent",
                    subtitle = userAgentType,
                    icon = Icons.Default.Devices,
                    onClick = {
                        coroutineScope.launch {
                            val next = if (userAgentType == "Mobile") "Desktop" else "Mobile"
                            settingsManager.saveUserAgentType(next)
                        }
                    }
                )
            }
            item {
                SettingsListItem(
                    title = "Max Tabs in Memory",
                    subtitle = if (maxTabsInMemory < 0) "Unlimited" else "$maxTabsInMemory tabs",
                    icon = Icons.Default.Storage,
                    onClick = { showMaxTabsDialog = true }
                )
            }
            item {
                SettingsListItem(
                    title = "Saved Offline Pages",
                    subtitle = "View and manage downloaded MHTML pages",
                    icon = Icons.Default.SaveAlt,
                    onClick = { showOfflineArchivesDialog = true }
                )
            }

            item { SettingHeader("Data & Storage") }
            item {
                SettingsListItem(
                    title = "Clear Browsing Data",
                    subtitle = "Cookies, cache, history, and offline storage",
                    icon = Icons.Default.Delete,
                    onClick = { showClearDataDialog = true },
                    textColor = MaterialTheme.colorScheme.error
                )
            }

            item { SettingHeader("About") }
            item {
                val versionName = try {
                    context.packageManager.getPackageInfo(context.packageName, 0).versionName
                } catch (_: Exception) { "1.2.0" }

                SettingsListItem(
                    title = "Lan Browser",
                    subtitle = "Version $versionName",
                    icon = Icons.Default.Info,
                    onClick = {}
                )
            }
        }
    }

    if (showHomepageDialog) {
        var text by remember { mutableStateOf(homepageUrl) }
        AlertDialog(
            onDismissRequest = { showHomepageDialog = false },
            title = { Text("Set Homepage") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = text,
                        onValueChange = { text = it },
                        label = { Text("URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(onClick = { text = "lan://home" }) {
                        Text("Use Default 览 Start Page")
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    coroutineScope.launch { settingsManager.saveHomepageUrl(text) }
                    showHomepageDialog = false
                }) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { showHomepageDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showMaxTabsDialog) {
        AlertDialog(
            onDismissRequest = { showMaxTabsDialog = false },
            title = { Text("Max Tabs in Memory") },
            text = {
                Column {
                    listOf(2, 5, 10, -1).forEach { limit ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    coroutineScope.launch { settingsManager.saveMaxTabsInMemory(limit) }
                                    showMaxTabsDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            RadioButton(selected = maxTabsInMemory == limit, onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (limit < 0) "Unlimited" else "$limit tabs")
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    if (showReaderThemeDialog) {
        AlertDialog(
            onDismissRequest = { showReaderThemeDialog = false },
            title = { Text("Reader Mode Theme") },
            text = {
                Column {
                    listOf("Light", "Sepia", "Dark", "Black").forEach { theme ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    coroutineScope.launch { settingsManager.saveReaderTheme(theme) }
                                    showReaderThemeDialog = false
                                }
                                .padding(vertical = 10.dp),
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                        ) {
                            RadioButton(selected = readerTheme.equals(theme, ignoreCase = true), onClick = null)
                            Spacer(Modifier.width(8.dp))
                            Text(theme)
                        }
                    }
                }
            },
            confirmButton = {}
        )
    }

    if (showClearDataDialog) {
        var clearHistory by remember { mutableStateOf(true) }
        var clearCookies by remember { mutableStateOf(true) }
        var clearCache by remember { mutableStateOf(true) }

        AlertDialog(
            onDismissRequest = { showClearDataDialog = false },
            title = { Text("Clear Browsing Data") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = clearHistory, onCheckedChange = { clearHistory = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Browsing history")
                    }
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = clearCookies, onCheckedChange = { clearCookies = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Cookies & site data")
                    }
                    Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                        Checkbox(checked = clearCache, onCheckedChange = { clearCache = it })
                        Spacer(Modifier.width(8.dp))
                        Text("Cached images and files")
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        coroutineScope.launch {
                            if (clearHistory) {
                                LanDatabase.getDatabase(context).historyDao().clearAll()
                            }
                            if (clearCookies) {
                                CookieManager.getInstance().removeAllCookies(null)
                            }
                            if (clearCache) {
                                WebView(context).clearCache(true)
                            }
                            Toast.makeText(context, "Data cleared", Toast.LENGTH_SHORT).show()
                            showClearDataDialog = false
                        }
                    }
                ) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDataDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showOfflineArchivesDialog) {
        var archives by remember { mutableStateOf<List<SavedArchive>>(emptyList()) }
        LaunchedEffect(Unit) {
            archives = archiveManager.getSavedArchives()
        }

        AlertDialog(
            onDismissRequest = { showOfflineArchivesDialog = false },
            title = { Text("Saved Offline Pages (${archives.size})") },
            text = {
                if (archives.isEmpty()) {
                    Text("No saved pages found")
                } else {
                    LazyColumn(modifier = Modifier.heightIn(max = 350.dp)) {
                        items(archives.size) { idx ->
                            val archive = archives[idx]
                            ListItem(
                                headlineContent = { Text(archive.title, maxLines = 1) },
                                supportingContent = { Text("Tap to open offline · ${archive.sizeBytes / 1024} KB") },
                                modifier = Modifier.clickable {
                                    onOpenArchive(archive)
                                    showOfflineArchivesDialog = false
                                },
                                trailingContent = {
                                    IconButton(onClick = {
                                        coroutineScope.launch {
                                            archiveManager.deleteArchive(archive.file)
                                            archives = archiveManager.getSavedArchives()
                                        }
                                    }) {
                                        Icon(Icons.Default.Delete, contentDescription = "Delete")
                                    }
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showOfflineArchivesDialog = false }) { Text("Close") }
            }
        )
    }
}

@Composable
fun SettingHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(start = 16.dp, top = 20.dp, bottom = 6.dp)
    )
}

@Composable
fun SettingsListItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    onClick: () -> Unit,
    textColor: androidx.compose.ui.graphics.Color = MaterialTheme.colorScheme.onSurface
) {
    ListItem(
        headlineContent = { Text(title, color = textColor) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, contentDescription = null) },
        modifier = Modifier.clickable { onClick() }
    )
}

@Composable
fun SettingsSwitchItem(
    title: String,
    subtitle: String,
    icon: ImageVector,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    ListItem(
        headlineContent = { Text(title) },
        supportingContent = { Text(subtitle) },
        leadingContent = { Icon(icon, contentDescription = null) },
        trailingContent = {
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        },
        modifier = Modifier.clickable { onCheckedChange(!checked) }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchEngineSetting(
    current: SearchEngine,
    onSelect: (SearchEngine) -> Unit
) {
    val engines = SearchEngine.entries
    Column(Modifier.padding(horizontal = 16.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            engines.take(3).forEachIndexed { index, engine ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 3),
                    onClick = { onSelect(engine) },
                    selected = current == engine,
                    label = { Text(engine.displayName) }
                )
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            engines.drop(3).take(3).forEachIndexed { index, engine ->
                SegmentedButton(
                    shape = SegmentedButtonDefaults.itemShape(index = index, count = 3),
                    onClick = { onSelect(engine) },
                    selected = current == engine,
                    label = { Text(engine.displayName) }
                )
            }
        }
    }
}
