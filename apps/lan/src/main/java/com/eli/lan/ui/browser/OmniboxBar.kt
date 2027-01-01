package com.eli.lan.ui.browser

import android.net.Uri
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.lan.SearchEngine
import com.eli.lan.models.TabModel
import com.eli.lan.ui.TabViewModel
import kotlin.math.abs

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OmniboxBar(
    tab: TabModel?,
    tabCount: Int,
    searchEngine: SearchEngine,
    tabViewModel: TabViewModel,
    onNavigate: (String) -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenHistory: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenSettings: () -> Unit,
    onSaveOffline: () -> Unit,
    onFindInPage: () -> Unit
) {
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val clipboardManager = LocalClipboardManager.current

    var isFocused by remember { mutableStateOf(false) }
    var menuExpanded by remember { mutableStateOf(false) }
    var showSiteInfoSheet by remember { mutableStateOf(false) }

    val rawUrl = tab?.url ?: ""
    val isHome = rawUrl.isBlank() || rawUrl == "lan://home"
    val isHttps = rawUrl.startsWith("https://")

    var textState by remember(tab?.id, rawUrl) {
        val initialText = if (isHome) "" else rawUrl
        mutableStateOf(TextFieldValue(initialText))
    }

    var totalDragX by remember { mutableFloatStateOf(0f) }
    var totalDragY by remember { mutableFloatStateOf(0f) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.ime)
    ) {
        // Autocomplete & Quick Input Toolbar when Omnibox is Focused
        if (isFocused) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 6.dp,
                modifier = Modifier.fillMaxWidth()
            ) {
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    val quickTokens = listOf("https://", "www.", ".com", ".org", "/", ":")
                    items(quickTokens) { token ->
                        SuggestionChip(
                            onClick = {
                                val current = textState.text
                                val newText = current + token
                                textState = TextFieldValue(newText, selection = TextRange(newText.length))
                            },
                            label = { Text(token, style = MaterialTheme.typography.labelSmall) }
                        )
                    }

                    if (clipboardManager.hasText()) {
                        item {
                            SuggestionChip(
                                onClick = {
                                    val clip = clipboardManager.getText()?.text ?: ""
                                    if (clip.isNotBlank()) {
                                        onNavigate(formatUrl(clip, searchEngine))
                                        focusManager.clearFocus()
                                    }
                                },
                                label = { Text("Paste & Go", fontWeight = FontWeight.Bold) },
                                colors = SuggestionChipDefaults.suggestionChipColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                )
                            )
                        }
                    }
                }
            }
        }

        // Floating Liquid Glass Omnibox Bar with Gesture Swiping
        com.yilai.stuff.core.StuffLiquidGlassSurface(
            shape = com.yilai.stuff.core.StuffRadii.pillShape,
            elevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp)
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = {
                            if (abs(totalDragX) > 150f && abs(totalDragX) > abs(totalDragY)) {
                                if (totalDragX > 0) {
                                    tabViewModel.switchToPreviousTab()
                                } else {
                                    tabViewModel.switchToNextTab()
                                }
                            } else if (totalDragY < -150f && abs(totalDragY) > abs(totalDragX)) {
                                onOpenTabSwitcher()
                            }
                            totalDragX = 0f
                            totalDragY = 0f
                        },
                        onDragCancel = {
                            totalDragX = 0f
                            totalDragY = 0f
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            totalDragX += dragAmount.x
                            totalDragY += dragAmount.y
                        }
                    )
                }
        ) {
            Column {
                // Animated Web Loading Progress Bar
                if (tab?.isLoading == true && tab.progress in 1..99) {
                    LinearProgressIndicator(
                        progress = { tab.progress / 100f },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.5.dp),
                        color = MaterialTheme.colorScheme.primary,
                        trackColor = Color.Transparent
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Security Padlock / Home Icon
                    IconButton(
                        onClick = {
                            if (!isHome) {
                                showSiteInfoSheet = true
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        if (isHome) {
                            Icon(
                                Icons.Rounded.Search,
                                contentDescription = "Home",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else if (isHttps) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = "Secure",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                        } else {
                            Icon(
                                Icons.Rounded.Warning,
                                contentDescription = "Insecure",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Omnibox URL / Search TextField
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 4.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        TextField(
                            value = textState,
                            onValueChange = { textState = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(focusRequester)
                                .onFocusChanged { focus ->
                                    isFocused = focus.isFocused
                                    if (focus.isFocused && textState.text.isNotEmpty()) {
                                        textState = textState.copy(selection = TextRange(0, textState.text.length))
                                    }
                                },
                            placeholder = {
                                Text(
                                    text = "Search or type URL",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium
                                )
                            },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
                            keyboardActions = KeyboardActions(
                                onGo = {
                                    val query = textState.text.trim()
                                    if (query.isNotBlank()) {
                                        onNavigate(formatUrl(query, searchEngine))
                                    }
                                    focusManager.clearFocus()
                                }
                            ),
                            colors = TextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerLow.copy(alpha = 0.6f),
                                focusedIndicatorColor = Color.Transparent,
                                unfocusedIndicatorColor = Color.Transparent
                            ),
                            shape = com.yilai.stuff.core.StuffRadii.mediumShape,
                            trailingIcon = {
                                if (isFocused && textState.text.isNotEmpty()) {
                                    IconButton(onClick = { textState = TextFieldValue("") }) {
                                        Icon(Icons.Rounded.Clear, contentDescription = "Clear", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        )
                    }

                    // Reader Mode Icon
                    if (!isHome) {
                        IconButton(
                            onClick = { tabViewModel.toggleReaderMode() },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(
                                Icons.Rounded.MenuBook,
                                contentDescription = "Reader Mode",
                                tint = if (tab?.isReaderModeActive == true) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }

                    // Reload / Stop Loading Icon
                    IconButton(
                        onClick = {
                            if (tab?.isLoading == true) {
                                tabViewModel.stopLoading()
                            } else {
                                tabViewModel.reload()
                            }
                        },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(
                            if (tab?.isLoading == true) Icons.Rounded.Close else Icons.Rounded.Refresh,
                            contentDescription = if (tab?.isLoading == true) "Stop" else "Reload",
                            modifier = Modifier.size(20.dp)
                        )
                    }

                    // Tab Count Switcher Pill
                    IconButton(
                        onClick = onOpenTabSwitcher,
                        modifier = Modifier.size(36.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.Square,
                                contentDescription = "Tabs",
                                modifier = Modifier.size(24.dp)
                            )
                            Text(
                                text = if (tabCount > 99) "∞" else tabCount.toString(),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }

                    // Overflow Menu
                    Box {
                        IconButton(
                            onClick = { menuExpanded = true },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "Options")
                        }

                        DropdownMenu(
                            expanded = menuExpanded,
                            onDismissRequest = { menuExpanded = false }
                        ) {
                            // Forward & Back Row
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                IconButton(
                                    onClick = { tabViewModel.goBack(); menuExpanded = false },
                                    enabled = tab?.canGoBack == true
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                                }
                                IconButton(
                                    onClick = { tabViewModel.goForward(); menuExpanded = false },
                                    enabled = tab?.canGoForward == true
                                ) {
                                    Icon(Icons.AutoMirrored.Rounded.ArrowForward, contentDescription = "Forward")
                                }
                                IconButton(
                                    onClick = {
                                        tabViewModel.bookmarkCurrentPage { isAdded -> }
                                        menuExpanded = false
                                    }
                                ) {
                                    Icon(Icons.Rounded.StarBorder, contentDescription = "Bookmark")
                                }
                            }

                            HorizontalDivider()

                            DropdownMenuItem(
                                text = { Text("New tab") },
                                onClick = { tabViewModel.addNewTab("lan://home"); menuExpanded = false },
                                leadingIcon = { Icon(Icons.Rounded.Add, null) }
                            )
                            DropdownMenuItem(
                                text = { Text("New Incognito Tab") },
                                onClick = { tabViewModel.addNewTab("lan://home", isIncognito = true); menuExpanded = false },
                                leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null) }
                            )

                            HorizontalDivider()

                            DropdownMenuItem(
                                text = { Text("Bookmarks") },
                                onClick = { onOpenBookmarks(); menuExpanded = false },
                                leadingIcon = { Icon(Icons.Rounded.Bookmark, null) }
                            )
                            DropdownMenuItem(
                                text = { Text("History") },
                                onClick = { onOpenHistory(); menuExpanded = false },
                                leadingIcon = { Icon(Icons.Rounded.History, null) }
                            )
                            DropdownMenuItem(
                                text = { Text("Downloads") },
                                onClick = { onOpenDownloads(); menuExpanded = false },
                                leadingIcon = { Icon(Icons.Rounded.Download, null) }
                            )

                            HorizontalDivider()

                            DropdownMenuItem(
                                text = { Text("Find in Page") },
                                onClick = { onFindInPage(); menuExpanded = false },
                                leadingIcon = { Icon(Icons.Rounded.FindInPage, null) }
                            )
                            DropdownMenuItem(
                                text = { Text("Desktop Site") },
                                onClick = { tabViewModel.toggleDesktopMode(); menuExpanded = false },
                                leadingIcon = { Icon(Icons.Rounded.Computer, null) },
                                trailingIcon = {
                                    if (tab?.isDesktopMode == true) {
                                        Icon(Icons.Rounded.Check, null, tint = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            )
                            DropdownMenuItem(
                                text = { Text("Save for Offline") },
                                onClick = { onSaveOffline(); menuExpanded = false },
                                leadingIcon = { Icon(Icons.Rounded.SaveAlt, null) }
                            )

                            HorizontalDivider()

                            DropdownMenuItem(
                                text = { Text("Settings") },
                                onClick = { onOpenSettings(); menuExpanded = false },
                                leadingIcon = { Icon(Icons.Rounded.Settings, null) }
                            )
                        }
                    }
                }
            }
        }
    }

    // Site Security & Lan Shield Bottom Sheet
    if (showSiteInfoSheet && !isHome) {
        val host = try { Uri.parse(rawUrl).host ?: rawUrl } catch (e: Exception) { rawUrl }
        var siteShieldEnabled by remember { mutableStateOf(!tabViewModel.adBlockEngine.isSiteWhitelisted(host)) }

        com.yilai.stuff.core.StuffPopupSheet(onDismissRequest = { showSiteInfoSheet = false }) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (isHttps) Icons.Rounded.Lock else Icons.Rounded.Warning,
                        contentDescription = null,
                        tint = if (isHttps) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(32.dp)
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Column {
                        Text(host, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Text(
                            if (isHttps) "Connection is secure" else "Connection is not private",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isHttps) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error
                        )
                    }
                }

                HorizontalDivider()

                // Lan Shield Toggle for this site
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Lan Shield Ad & Tracker Blocker", fontWeight = FontWeight.SemiBold)
                        Text("Block ads and trackers on this website", style = MaterialTheme.typography.bodySmall)
                    }
                    Switch(
                        checked = siteShieldEnabled,
                        onCheckedChange = { checked ->
                            siteShieldEnabled = checked
                            tabViewModel.adBlockEngine.setSiteException(host, allowAds = !checked)
                            tabViewModel.reload()
                        }
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

fun formatUrl(input: String, searchEngine: SearchEngine): String {
    val clean = input.trim()
    return if (clean.startsWith("http://", ignoreCase = true) ||
        clean.startsWith("https://", ignoreCase = true) ||
        clean.startsWith("file://", ignoreCase = true) ||
        clean.startsWith("about:", ignoreCase = true) ||
        clean.startsWith("lan://", ignoreCase = true)
    ) {
        clean
    } else if (clean.contains(".") && !clean.contains(" ")) {
        "https://$clean"
    } else {
        val encoded = try {
            java.net.URLEncoder.encode(clean, "UTF-8")
        } catch (e: Exception) {
            clean
        }
        searchEngine.baseUrl + encoded
    }
}
