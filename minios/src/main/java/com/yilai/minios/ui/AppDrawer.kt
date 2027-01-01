package com.yilai.minios.ui

import android.app.SearchManager
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Calculate
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.zIndex
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffSprings
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.yilai.minios.LauncherViewModel
import com.yilai.minios.R
import com.yilai.minios.data.IconShape
import com.yilai.minios.model.AppInfo
import com.yilai.minios.ui.components.AppIcon
import com.yilai.minios.ui.components.DragController
import com.yilai.minios.ui.components.DragPayload
import com.yilai.minios.ui.components.FolderDialog
import com.yilai.minios.ui.components.FolderIcon
import com.yilai.minios.ui.components.LocalDragController
import com.yilai.minios.ui.components.withDragTracking
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppDrawer(
    viewModel: LauncherViewModel,
    isExpanded: Boolean,
    modifier: Modifier = Modifier,
    isSearchFocused: Boolean = false,
    hazeState: dev.chrisbanes.haze.HazeState? = null,
    onAppClick: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onDragToHome: () -> Unit
) {
    val drawerPages by viewModel.drawerPages.collectAsState()
    val allApps by viewModel.allApps.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val filteredApps by viewModel.filteredApps.collectAsState()
    val searchQuery by viewModel.searchQuery.collectAsState()
    val fileResults by viewModel.fileResults.collectAsState()
    val noteMatches = rememberGlobalNoteMatches(LocalContext.current, searchQuery)
    val settingsMatches = remember(searchQuery) { searchStuffSettings(searchQuery).take(4) }
    val hubState by com.yilai.stuff.core.StuffHubPrefs.stateFlow.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val pinnedApps by viewModel.pinnedApps.collectAsState()
    val dockApps by viewModel.dockApps.collectAsState()
    val notificationCounts by viewModel.notificationCounts.collectAsState()

    var openDrawerFolderId by remember { mutableStateOf<String?>(null) }
    var openDrawerFolderRename by remember { mutableStateOf(false) }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val dragController = LocalDragController.current

    val pageCount = drawerPages.size.coerceAtLeast(1)
    val pagerState = rememberPagerState { pageCount }

    LaunchedEffect(drawerPages.size) {
        if (drawerPages.isNotEmpty() && pagerState.currentPage >= drawerPages.size) {
            pagerState.scrollToPage(drawerPages.lastIndex)
        }
    }

    LaunchedEffect(isExpanded, isSearchFocused) {
        if (isExpanded) {
            if (isSearchFocused) {
                focusRequester.requestFocus()
            }
        } else {
            focusManager.clearFocus()
        }
    }

    val collapseTarget = remember(dragController, onDragToHome) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                if (dragController?.hasMovedBeyondSlop == true &&
                    dragController.activePayload != null
                ) {
                    onDragToHome()
                }
            }

            override fun onMoved(event: DragAndDropEvent) {
                if (dragController?.hasMovedBeyondSlop == true &&
                    dragController.activePayload != null
                ) {
                    onDragToHome()
                }
            }

            override fun onDrop(event: DragAndDropEvent): Boolean = false
        }.withDragTracking(dragController)
    }

    fun launchOrOpenSettings(app: AppInfo) {
        viewModel.launchApp(context, app)
        onAppClick(app.appId)
    }

    fun openSettingsSection(sectionName: String) {
        val intent = Intent(context, com.yilai.minios.StuffSettingsActivity::class.java).apply {
            putExtra(com.yilai.minios.StuffSettingsActivity.EXTRA_INITIAL_SECTION, sectionName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(intent) }
        onAppClick("settings")
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val imeVisible = WindowInsets.ime.getBottom(LocalDensity.current) > 0
    var isBarFocused by remember { mutableStateOf(false) }
    var wasImeVisible by remember { mutableStateOf(false) }
    LaunchedEffect(imeVisible) {
        if (wasImeVisible && !imeVisible && isBarFocused) {
            focusManager.clearFocus()
        }
        wasImeVisible = imeVisible
    }
    val searchBarWidthFraction by animateFloatAsState(
        targetValue = if (isBarFocused || searchQuery.isNotEmpty()) 1f else 0.56f,
        animationSpec = StuffSprings.spatial(),
        label = "drawerSearchWidth"
    )

    val mathResult = remember(searchQuery) {
        if (searchQuery.isBlank()) null else com.yilai.stuff.core.StuffSpotlightMath.evaluate(searchQuery)
    }
    var matchingHubItems by remember { mutableStateOf<List<com.yilai.stuff.core.StuffSuperHubItem>>(emptyList()) }
    LaunchedEffect(searchQuery, isExpanded) {
        val q = searchQuery.trim()
        if (q.isBlank() || !isExpanded) {
            matchingHubItems = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(150L)
        matchingHubItems = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                com.yilai.stuff.core.StuffSuperHubStore.readAll(context).filter {
                    it.title.contains(q, ignoreCase = true) ||
                        it.text.contains(q, ignoreCase = true)
                }.take(3)
            }.getOrDefault(emptyList())
        }
    }

    StuffGlassHost(
        modifier = modifier.fillMaxSize(),
        overlay = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            ) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .height(48.dp)
                        .dragAndDropTarget(
                            shouldStartDragAndDrop = { true },
                            target = collapseTarget
                        )
                )

                Box(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth(searchBarWidthFraction)
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                        .zIndex(2f)
                ) {
                    StuffFloatingSearchBar(
                        query = searchQuery,
                        onQueryChange = { viewModel.onSearchQueryChanged(it) },
                        placeholder = "Search",
                        focusRequester = focusRequester,
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        keyboardActions = KeyboardActions(
                            onSearch = {
                                if (searchQuery.isNotBlank()) {
                                    var handled = false
                                    for (sec in hubState.searchSectionOrder) {
                                        if (handled) break
                                        when (sec) {
                                            "apps" -> filteredApps.firstOrNull()?.let {
                                                launchOrOpenSettings(it)
                                                handled = true
                                            }
                                            "superhub" -> matchingHubItems.firstOrNull()?.let {
                                                com.yilai.stuff.core.StuffOsShell.openSuperHub()
                                                handled = true
                                            }
                                            "files" -> fileResults.firstOrNull()?.let {
                                                viewModel.openFileResult(context, it)
                                                handled = true
                                            }
                                            "notes" -> noteMatches.firstOrNull()?.let {
                                                com.yilai.stuff.core.StuffHandoffs.openMiniApp(context, "notes")
                                                handled = true
                                            }
                                            "settings" -> settingsMatches.firstOrNull()?.let {
                                                openSettingsSection(it.sectionName)
                                                handled = true
                                            }
                                            "math" -> mathResult?.let { res ->
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Calculation", res))
                                                Toast.makeText(context, "Copied $res", Toast.LENGTH_SHORT).show()
                                                handled = true
                                            }
                                            "ask_ai" -> {
                                                com.yilai.stuff.core.launchShallowFindPrompt(context, searchQuery)
                                                handled = true
                                            }
                                            "web" -> {
                                                launchWebSearch(context, searchQuery)
                                                handled = true
                                            }
                                        }
                                    }
                                    if (!handled) {
                                        launchWebSearch(context, searchQuery)
                                    }
                                }
                            }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusProperties { canFocus = isExpanded }
                            .onFocusChanged { isBarFocused = it.isFocused }
                    )
                }
            }
        }
    ) { glassSource ->
        val imeBottomDp = WindowInsets.ime.asPaddingValues().calculateBottomPadding()
        val sheetBackdropInput = remember(hazeState) {
            hazeState?.let {
                dev.chrisbanes.haze.HazeInput.Sources(
                    state = it,
                    selection = dev.chrisbanes.haze.HazeSourceSelection.All
                )
            }
        }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(glassSource)
        ) {
            // The sheet itself: Liquid Glass refracting the home screen + wallpaper behind the drawer.
            StuffLiquidGlassSurface(
                modifier = Modifier.fillMaxSize(),
                shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp),
                variant = StuffGlassVariant.SHEET,
                hazeState = hazeState,
                input = sheetBackdropInput
            ) {}

            if (searchQuery.isNotBlank()) {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(4),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = topInset + 16.dp,
                        bottom = (if (imeVisible) imeBottomDp else bottomInset) + 112.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.Bottom),
                    modifier = Modifier.fillMaxSize()
                ) {
                    hubState.searchSectionOrder.asReversed().forEach { sectionKey ->
                        when (sectionKey) {
                            "web" -> item(span = { GridItemSpan(4) }, key = "sec_web") {
                                StuffLiquidGlassSurface(
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                        .fillMaxWidth()
                                        .clickable { launchWebSearch(context, searchQuery) },
                                    shape = RoundedCornerShape(20.dp),
                                    variant = StuffGlassVariant.REGULAR
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 13.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Icon(
                                            painter = painterResource(R.drawable.ic_language),
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.onSurface,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        Text(
                                            text = "Search web for \"$searchQuery\"",
                                            style = MaterialTheme.typography.bodyMedium,
                                            color = MaterialTheme.colorScheme.onSurface
                                        )
                                    }
                                }
                            }

                            "ask_ai" -> item(span = { GridItemSpan(4) }, key = "sec_ask_ai") {
                                StuffLiquidGlassSurface(
                                    modifier = Modifier
                                        .padding(horizontal = 4.dp, vertical = 2.dp)
                                        .fillMaxWidth()
                                        .clickable { com.yilai.stuff.core.launchShallowFindPrompt(context, searchQuery) },
                                    shape = RoundedCornerShape(20.dp),
                                    variant = StuffGlassVariant.REGULAR
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(34.dp)
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.22f), CircleShape),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Rounded.AutoAwesome,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Ask ShallowFind",
                                                style = MaterialTheme.typography.titleSmall,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                text = "\"$searchQuery\"",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            "math" -> if (mathResult != null) {
                                item(span = { GridItemSpan(4) }, key = "sec_math") {
                                    StuffLiquidGlassSurface(
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                            .fillMaxWidth()
                                            .clickable {
                                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                                cm?.setPrimaryClip(ClipData.newPlainText("Calculation", mathResult))
                                                Toast.makeText(context, "Copied $mathResult", Toast.LENGTH_SHORT).show()
                                            },
                                        shape = RoundedCornerShape(20.dp),
                                        variant = StuffGlassVariant.REGULAR
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.Calculate,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(22.dp)
                                            )
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "= $mathResult",
                                                    style = MaterialTheme.typography.titleLarge,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                Text(
                                                    text = "Tap to copy result",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            Icon(
                                                Icons.Rounded.ContentCopy,
                                                contentDescription = "Copy",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            "settings" -> if (settingsMatches.isNotEmpty()) {
                                item(span = { GridItemSpan(4) }, key = "sec_settings_hdr") {
                                    Text(
                                        text = "Settings",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                item(span = { GridItemSpan(4) }, key = "sec_settings_card") {
                                    StuffLiquidGlassSurface(
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                        variant = StuffGlassVariant.REGULAR
                                    ) {
                                        Column {
                                            settingsMatches.forEach { sMatch ->
                                                ListItem(
                                                    headlineContent = { Text(sMatch.title, color = MaterialTheme.colorScheme.onSurface) },
                                                    leadingContent = {
                                                        Icon(
                                                            Icons.Rounded.Settings,
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.primary
                                                        )
                                                    },
                                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                                    modifier = Modifier.clickable { openSettingsSection(sMatch.sectionName) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            "notes" -> if (noteMatches.isNotEmpty()) {
                                item(span = { GridItemSpan(4) }, key = "sec_notes_hdr") {
                                    Text(
                                        text = "Notes",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                items(
                                    items = noteMatches,
                                    key = { "note_${it.first}" },
                                    span = { GridItemSpan(4) }
                                ) { (_, title) ->
                                    ListItem(
                                        headlineContent = { Text(title, color = MaterialTheme.colorScheme.onSurface) },
                                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                        modifier = Modifier.clickable {
                                            com.yilai.stuff.core.StuffHandoffs.openMiniApp(context, "notes")
                                        }
                                    )
                                }
                            }

                            "files" -> if (fileResults.isNotEmpty()) {
                                item(span = { GridItemSpan(4) }, key = "sec_files_hdr") {
                                    Text(
                                        text = "Files",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                item(span = { GridItemSpan(4) }, key = "sec_files_card") {
                                    StuffLiquidGlassSurface(
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .fillMaxWidth(),
                                        shape = RoundedCornerShape(20.dp),
                                        variant = StuffGlassVariant.REGULAR
                                    ) {
                                        Column {
                                            fileResults.forEach { file ->
                                                ListItem(
                                                    headlineContent = { Text(file.displayName, color = MaterialTheme.colorScheme.onSurface) },
                                                    leadingContent = {
                                                        Icon(
                                                            painter = painterResource(R.drawable.ic_file),
                                                            contentDescription = null,
                                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                                        )
                                                    },
                                                    colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                                                    modifier = Modifier.clickable { viewModel.openFileResult(context, file) }
                                                )
                                            }
                                        }
                                    }
                                }
                            }

                            "superhub" -> if (matchingHubItems.isNotEmpty()) {
                                item(span = { GridItemSpan(4) }, key = "sec_hub_hdr") {
                                    Text(
                                        text = "SuperHub",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                items(
                                    items = matchingHubItems,
                                    key = { "drawer_hub_${it.id}" },
                                    span = { GridItemSpan(4) }
                                ) { hubItem ->
                                    StuffLiquidGlassSurface(
                                        modifier = Modifier
                                            .padding(horizontal = 4.dp)
                                            .fillMaxWidth()
                                            .clickable { com.yilai.stuff.core.StuffOsShell.openSuperHub() },
                                        shape = RoundedCornerShape(18.dp),
                                        variant = StuffGlassVariant.REGULAR
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Rounded.Layers,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(18.dp)
                                            )
                                            Text(
                                                text = hubItem.title,
                                                style = MaterialTheme.typography.bodyMedium,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = hubItem.sourceAppId.uppercase(),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }

                            "apps" -> if (filteredApps.isNotEmpty()) {
                                item(span = { GridItemSpan(4) }, key = "sec_apps_hdr") {
                                    Text(
                                        text = "Apps",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                items(
                                    items = filteredApps,
                                    key = { "search_${it.uniqueKey}" }
                                ) { app ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(106.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        AppIcon(
                                            app = app,
                                            iconShape = settings.iconShape,
                                            notificationCount = notificationCounts[app.packageName] ?: 0,
                                            instanceKey = "search_${app.uniqueKey}",
                                            dragPayload = DragPayload.HomeApp(app.appId),
                                            showPinToHomeOption = pinnedApps.none { it.appId == app.appId },
                                            onPinToHome = {
                                                viewModel.pinApp(app.appId, IntOffset(0, 0))
                                                onAppClick(app.packageName)
                                            },
                                            showPinToDockOption = dockApps.none { it.appId == app.appId },
                                            onPinToDock = { viewModel.pinToDock(app.appId) },
                                            onUninstalled = { viewModel.refreshApps() },
                                            onClick = { launchOrOpenSettings(app) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { pageIndex ->
                    val pageApps = drawerPages.getOrNull(pageIndex) ?: emptyList()

                    val backgroundDropTarget = remember(pageIndex, pageApps.size, dragController) {
                        object : DragAndDropTarget {
                            override fun onDrop(event: DragAndDropEvent): Boolean {
                                if (dragController != null && !dragController.hasMovedBeyondSlop) {
                                    return false
                                }
                                val androidEvent = event.toAndroidDragEvent()
                                val clipText = androidEvent.clipData
                                    ?.takeIf { it.itemCount > 0 }
                                    ?.getItemAt(0)
                                    ?.text
                                    ?.toString()
                                val payload = (androidEvent.localState as? DragPayload.DrawerApp)
                                    ?: (DragPayload.fromClipText(clipText) as? DragPayload.DrawerApp)
                                    ?: return false

                                viewModel.reorderAppInDrawer(
                                    payload.fromPage,
                                    payload.fromIndex,
                                    pageIndex,
                                    pageApps.size
                                )
                                return true
                            }
                        }.withDragTracking(dragController)
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .dragAndDropTarget(
                                shouldStartDragAndDrop = { true },
                                target = backgroundDropTarget
                            )
                    ) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = topInset + 16.dp, bottom = bottomInset + 116.dp),
                            modifier = Modifier.fillMaxSize()
                        ) {
                            if (pageIndex == 0 && folders.isNotEmpty()) {
                                item(span = { GridItemSpan(4) }, key = "drawer_folders_header") {
                                    Text(
                                        text = "Folders",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                                items(
                                    items = folders,
                                    key = { "drawer_folder_${it.id}" }
                                ) { folder ->
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(106.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        FolderIcon(
                                            folder = folder,
                                            iconShape = settings.iconShape,
                                            notificationCount = 0,
                                            labelColor = MaterialTheme.colorScheme.onSurface,
                                            labelShadow = null,
                                            onClick = {
                                                openDrawerFolderRename = false
                                                openDrawerFolderId = folder.id
                                            },
                                            onRenameRequest = {
                                                openDrawerFolderRename = true
                                                openDrawerFolderId = folder.id
                                            },
                                            onDeleteFolder = { viewModel.deleteFolder(folder.id) }
                                        )
                                    }
                                }
                                item(span = { GridItemSpan(4) }, key = "drawer_apps_header") {
                                    Text(
                                        text = "All Apps",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(start = 8.dp, end = 8.dp, top = 12.dp, bottom = 4.dp)
                                    )
                                }
                            }

                            itemsIndexed(
                                items = pageApps,
                                key = { _, app -> "drawer_${app.uniqueKey}" }
                            ) { index, app ->
                                Box(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(106.dp),
                                    contentAlignment = Alignment.TopCenter
                                ) {
                                    AppIconWithReorder(
                                        app = app,
                                        iconShape = settings.iconShape,
                                        notificationCount = notificationCounts[app.packageName] ?: 0,
                                        pageIndex = pageIndex,
                                        index = index,
                                        dragController = dragController,
                                        showPinToHomeOption = pinnedApps.none { it.appId == app.appId },
                                        onPinToHome = {
                                            viewModel.pinApp(app.appId, IntOffset(0, 0))
                                            onAppClick(app.packageName)
                                        },
                                        showPinToDockOption = dockApps.none { it.appId == app.appId },
                                        onPinToDock = { viewModel.pinToDock(app.appId) },
                                        onReorder = { fromPage, fromIndex, toPage, toIndex ->
                                            viewModel.reorderAppInDrawer(fromPage, fromIndex, toPage, toIndex)
                                        },
                                        onClick = { launchOrOpenSettings(app) }
                                    )
                                }
                            }

                            if (pageIndex == drawerPages.size - 1) {
                                item(key = "add_page_button") {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(106.dp)
                                            .padding(top = 8.dp),
                                        contentAlignment = Alignment.TopCenter
                                    ) {
                                        IconButton(
                                            onClick = { viewModel.createNewDrawerPage() },
                                            modifier = Modifier
                                                .size(56.dp)
                                                .background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape)
                                        ) {
                                            Icon(
                                                painter = painterResource(R.drawable.ic_add),
                                                contentDescription = "Add Page",
                                                tint = MaterialTheme.colorScheme.onSurface
                                            )
                                        }
                                    }
                                }
                            }
                        }

                        if (pageApps.isEmpty() && drawerPages.size > 1) {
                            OutlinedButton(
                                onClick = { viewModel.removeEmptyDrawerPage(pageIndex) },
                                modifier = Modifier.align(Alignment.Center)
                            ) {
                                Text("Remove Empty Page", color = MaterialTheme.colorScheme.onSurface)
                            }
                        }

                        // Page Edge Targets for Reordering (narrow edges only so center grid items stay drop-reachable)
                        Row(Modifier.fillMaxSize()) {
                            // Left Edge
                            var leftHoverJob by remember(pageIndex) { mutableStateOf<Job?>(null) }
                            fun scheduleLeftFlip() {
                                if (leftHoverJob?.isActive == true) return
                                if (dragController?.hasMovedBeyondSlop != true ||
                                    dragController.activePayload !is DragPayload.DrawerApp
                                ) return
                                leftHoverJob = scope.launch {
                                    delay(320)
                                    if (pageIndex > 0) {
                                        pagerState.animateScrollToPage(pageIndex - 1)
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(48.dp)
                                    .dragAndDropTarget(
                                        shouldStartDragAndDrop = { pageIndex > 0 },
                                        target = remember(pageIndex, dragController) {
                                            object : DragAndDropTarget {
                                                override fun onEntered(event: DragAndDropEvent) {
                                                    scheduleLeftFlip()
                                                }

                                                override fun onMoved(event: DragAndDropEvent) {
                                                    scheduleLeftFlip()
                                                }

                                                override fun onExited(event: DragAndDropEvent) {
                                                    leftHoverJob?.cancel()
                                                    leftHoverJob = null
                                                }

                                                override fun onEnded(event: DragAndDropEvent) {
                                                    leftHoverJob?.cancel()
                                                    leftHoverJob = null
                                                }

                                                override fun onDrop(event: DragAndDropEvent): Boolean {
                                                    leftHoverJob?.cancel()
                                                    leftHoverJob = null
                                                    return false
                                                }
                                            }.withDragTracking(dragController)
                                        }
                                    )
                            )

                            Spacer(modifier = Modifier.weight(1f))

                            // Right Edge
                            var rightHoverJob by remember(pageIndex) { mutableStateOf<Job?>(null) }
                            fun scheduleRightFlip() {
                                if (rightHoverJob?.isActive == true) return
                                if (dragController?.hasMovedBeyondSlop != true ||
                                    dragController.activePayload !is DragPayload.DrawerApp
                                ) return
                                rightHoverJob = scope.launch {
                                    delay(320)
                                    if (pageIndex < drawerPages.size - 1) {
                                        pagerState.animateScrollToPage(pageIndex + 1)
                                    } else {
                                        viewModel.createNewDrawerPage()
                                        delay(100)
                                        pagerState.animateScrollToPage(pageIndex + 1)
                                    }
                                }
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(48.dp)
                                    .dragAndDropTarget(
                                        shouldStartDragAndDrop = { true },
                                        target = remember(pageIndex, drawerPages.size, dragController) {
                                            object : DragAndDropTarget {
                                                override fun onEntered(event: DragAndDropEvent) {
                                                    scheduleRightFlip()
                                                }

                                                override fun onMoved(event: DragAndDropEvent) {
                                                    scheduleRightFlip()
                                                }

                                                override fun onExited(event: DragAndDropEvent) {
                                                    rightHoverJob?.cancel()
                                                    rightHoverJob = null
                                                }

                                                override fun onEnded(event: DragAndDropEvent) {
                                                    rightHoverJob?.cancel()
                                                    rightHoverJob = null
                                                }

                                                override fun onDrop(event: DragAndDropEvent): Boolean {
                                                    rightHoverJob?.cancel()
                                                    rightHoverJob = null
                                                    return false
                                                }
                                            }.withDragTracking(dragController)
                                        }
                                    )
                            )
                        }
                    }
                }

                // Page Indicator
                if (drawerPages.size > 1) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(bottom = 16.dp),
                        horizontalArrangement = Arrangement.Center
                    ) {
                        repeat(drawerPages.size) { i ->
                            val color = if (pagerState.currentPage == i) {
                                MaterialTheme.colorScheme.onSurface
                            } else {
                                MaterialTheme.colorScheme.outline
                            }
                            Box(
                                modifier = Modifier
                                    .padding(4.dp)
                                    .size(6.dp)
                                    .background(color, CircleShape)
                            )
                        }
                    }
                }
            }

            val activeDrawerFolder = folders.firstOrNull { it.id == openDrawerFolderId }
            if (activeDrawerFolder != null) {
                FolderDialog(
                    folder = activeDrawerFolder,
                    allApps = allApps,
                    iconShape = settings.iconShape,
                    notificationCounts = notificationCounts,
                    startInRenameMode = openDrawerFolderRename,
                    enableDragOut = false,
                    onDismiss = {
                        openDrawerFolderId = null
                        openDrawerFolderRename = false
                    },
                    onLaunchApp = { app -> launchOrOpenSettings(app) },
                    onRenameFolder = { newName -> viewModel.renameFolder(activeDrawerFolder.id, newName) },
                    onAddApp = { appId -> viewModel.addAppToFolder(activeDrawerFolder.id, appId) },
                    onRemoveApp = { appId, pinToHome ->
                        viewModel.removeAppFromFolder(activeDrawerFolder.id, appId, pinToHome)
                    }
                )
            }

            // Edge fades are gone: the sheet is glass now, so an opaque surface-coloured
            // band would read as a smear over the refraction.
            }
        }
    }

@Composable
private fun rememberGlobalNoteMatches(context: Context, query: String): List<Pair<String, String>> {
    val q = query.trim()
    var matches by remember { mutableStateOf<List<Pair<String, String>>>(emptyList()) }
    LaunchedEffect(q) {
        if (q.length < 2) {
            matches = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(150L)
        matches = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val file = java.io.File(context.filesDir, "notes/notes_store.json")
            if (!file.exists()) return@withContext emptyList()
            runCatching {
                val root = org.json.JSONObject(file.readText())
                val arr = root.optJSONArray("notes") ?: return@runCatching emptyList()
                buildList {
                    for (i in 0 until arr.length()) {
                        val o = arr.getJSONObject(i)
                        val id = o.optString("id")
                        val title = o.optString("title").ifBlank { "Untitled" }
                        val content = o.optString("content")
                        if (title.contains(q, ignoreCase = true) || content.contains(q, ignoreCase = true)) {
                            add(id to title)
                        }
                        if (size >= 5) break
                    }
                }
            }.getOrDefault(emptyList())
        }
    }
    return matches
}

private fun launchWebSearch(context: Context, query: String) {
    val searchIntent = Intent(Intent.ACTION_WEB_SEARCH).apply {
        putExtra(SearchManager.QUERY, query)
    }
    try {
        context.startActivity(searchIntent)
    } catch (_: ActivityNotFoundException) {
        val browserIntent = Intent(
            Intent.ACTION_VIEW,
            "https://www.google.com/search?q=${Uri.encode(query)}".toUri()
        )
        try {
            context.startActivity(browserIntent)
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(context, "No browser or search app available", Toast.LENGTH_SHORT).show()
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AppIconWithReorder(
    app: AppInfo,
    iconShape: IconShape,
    notificationCount: Int,
    pageIndex: Int,
    index: Int,
    dragController: DragController?,
    showPinToHomeOption: Boolean,
    onPinToHome: () -> Unit,
    showPinToDockOption: Boolean,
    onPinToDock: () -> Unit,
    onReorder: (Int, Int, Int, Int) -> Unit,
    onUninstalled: (() -> Unit)? = null,
    onClick: () -> Unit
) {
    var isDragHovered by remember(pageIndex, index) { mutableStateOf(false) }
    val dropTarget = remember(pageIndex, index, onReorder, dragController) {
        object : DragAndDropTarget {
            override fun onEntered(event: DragAndDropEvent) {
                isDragHovered = true
            }

            override fun onExited(event: DragAndDropEvent) {
                isDragHovered = false
            }

            override fun onEnded(event: DragAndDropEvent) {
                isDragHovered = false
            }

            override fun onDrop(event: DragAndDropEvent): Boolean {
                isDragHovered = false
                if (dragController != null && !dragController.hasMovedBeyondSlop) return false

                val androidEvent = event.toAndroidDragEvent()
                val clipText = androidEvent.clipData
                    ?.takeIf { it.itemCount > 0 }
                    ?.getItemAt(0)
                    ?.text
                    ?.toString()
                val payload = (androidEvent.localState as? DragPayload.DrawerApp)
                    ?: (DragPayload.fromClipText(clipText) as? DragPayload.DrawerApp)
                    ?: return false

                onReorder(payload.fromPage, payload.fromIndex, pageIndex, index)
                return true
            }
        }.withDragTracking(dragController)
    }

    Box(
        modifier = Modifier
            .then(
                if (isDragHovered) {
                    Modifier.background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f),
                        RoundedCornerShape(18.dp)
                    )
                } else {
                    Modifier
                }
            )
            .dragAndDropTarget(
                shouldStartDragAndDrop = { true },
                target = dropTarget
            )
    ) {
        AppIcon(
            app = app,
            iconShape = iconShape,
            notificationCount = notificationCount,
            instanceKey = "drawer_${app.uniqueKey}",
            dragPayload = DragPayload.DrawerApp(app.appId, pageIndex, index),
            showPinToHomeOption = showPinToHomeOption,
            onPinToHome = onPinToHome,
            showPinToDockOption = showPinToDockOption,
            onPinToDock = onPinToDock,
            onUninstalled = onUninstalled,
            onClick = onClick
        )
    }
}
