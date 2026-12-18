package com.yilai.minios.ui

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.Intent
import android.provider.Settings
import android.widget.Toast
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import com.yilai.stuff.core.StuffHandoffs
import com.yilai.stuff.core.StuffLiveCardsSnapshot
import com.yilai.stuff.core.uiSlab
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.yilai.minios.LauncherViewModel
import com.yilai.minios.ui.components.AppIcon
import com.yilai.minios.ui.components.DragPayload
import com.yilai.minios.ui.components.FolderDialog
import com.yilai.minios.ui.components.FolderIcon
import com.yilai.minios.ui.components.LocalDragController
import com.yilai.minios.ui.components.SecurityChallenge
import com.yilai.minios.ui.components.withDragTracking
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun HomeScreen(
    viewModel: LauncherViewModel,
    onLongPressBackground: () -> Unit,
    modifier: Modifier = Modifier
) {
    val allApps by viewModel.allApps.collectAsState()
    val pinnedApps by viewModel.pinnedApps.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val dockApps by viewModel.dockApps.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val notificationCounts by viewModel.notificationCounts.collectAsState()
    val context = LocalContext.current
    val dragController = LocalDragController.current

    var showPinChallenge by remember { mutableStateOf(false) }
    var showWidgetPicker by remember { mutableStateOf(false) }
    var selectedWidgetForMenu by remember { mutableStateOf<com.yilai.minios.data.WidgetPosition?>(null) }
    var resizingWidget by remember { mutableStateOf<com.yilai.minios.data.WidgetPosition?>(null) }
    var openFolderId by remember { mutableStateOf<String?>(null) }
    var openFolderInRenameMode by remember { mutableStateOf(false) }

    val hasWallpaper = settings.wallpaperUri != null
    val labelColor = if (hasWallpaper) Color.White else MaterialTheme.colorScheme.onBackground
    val labelShadow = remember(hasWallpaper) {
        if (hasWallpaper) {
            Shadow(color = Color.Black.copy(alpha = 0.75f), offset = Offset(0f, 2f), blurRadius = 4f)
        } else {
            null
        }
    }

    val highSecurityAllowedApps = remember(allApps, settings.highSecurityApps) {
        val byId = allApps.associateBy { it.appId }
        val byPkg = allApps.groupBy { it.packageName }
        settings.highSecurityApps
            .mapNotNull { id -> byId[id] ?: byPkg[id]?.firstOrNull() }
            .distinctBy { it.uniqueKey }
    }

    val columns = LauncherViewModel.HOME_COLUMNS
    val rows = LauncherViewModel.HOME_ROWS

    fun triggerHighSecurityUnlock() {
        val activity = context as? FragmentActivity
        if (activity == null) {
            showPinChallenge = true
            return
        }

        val biometricManager = BiometricManager.from(activity)
        val canAuth = biometricManager.canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or
                BiometricManager.Authenticators.BIOMETRIC_WEAK
        )

        if (canAuth == BiometricManager.BIOMETRIC_SUCCESS) {
            val executor = ContextCompat.getMainExecutor(activity)
            val biometricPrompt = BiometricPrompt(
                activity,
                executor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                        viewModel.setHighSecurityMode(false)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (errorCode == BiometricPrompt.ERROR_NEGATIVE_BUTTON ||
                            errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS ||
                            errorCode == BiometricPrompt.ERROR_HW_UNAVAILABLE ||
                            errorCode == BiometricPrompt.ERROR_LOCKOUT ||
                            errorCode == BiometricPrompt.ERROR_LOCKOUT_PERMANENT
                        ) {
                            showPinChallenge = true
                        }
                    }
                }
            )
            val promptInfo = BiometricPrompt.PromptInfo.Builder()
                .setTitle("Disable High Security Mode")
                .setSubtitle("Confirm identity to unlock launcher")
                .setNegativeButtonText("Use PIN")
                .build()
            biometricPrompt.authenticate(promptInfo)
        } else {
            showPinChallenge = true
        }
    }

    Box(
        modifier = modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(androidx.compose.ui.input.pointer.PointerEventPass.Initial)
                        val p = event.changes.firstOrNull()?.position
                        if (p != null && size.width > 0 && size.height > 0) {
                            com.yilai.stuff.core.StuffUiScene.setTouchLight(
                                p.x / size.width.toFloat(),
                                p.y / size.height.toFloat()
                            )
                        }
                    }
                }
            }
            .pointerInput(settings.isHighSecurityMode) {
                detectTapGestures(
                    onDoubleTap = {
                        if (!settings.isHighSecurityMode) {
                            val homeIntent = Intent(Intent.ACTION_MAIN).apply {
                                addCategory(Intent.CATEGORY_HOME)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            runCatching { context.startActivity(homeIntent) }
                        }
                    },
                    onLongPress = {
                        if (settings.isHighSecurityMode) {
                            triggerHighSecurityUnlock()
                        } else {
                            showWidgetPicker = true
                        }
                    }
                )
            }
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
        ) {
            if (settings.isHighSecurityMode) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (highSecurityAllowedApps.isNotEmpty()) {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(
                                items = highSecurityAllowedApps,
                                key = { "hs_${it.uniqueKey}" }
                            ) { app ->
                                AppIcon(
                                    app = app,
                                    iconShape = settings.iconShape,
                                    notificationCount = notificationCounts[app.packageName] ?: 0,
                                    labelColor = labelColor,
                                    labelShadow = labelShadow,
                                    enableDrag = false,
                                    onClick = { viewModel.launchApp(context, app) }
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "High Security Mode • Long-press background to unlock",
                    color = labelColor.copy(alpha = 0.6f),
                    fontSize = 12.sp,
                    modifier = Modifier
                        .align(Alignment.CenterHorizontally)
                        .padding(bottom = 20.dp)
                )
            } else {
                val liveCards by viewModel.liveCards.collectAsState()
                val lifecycleOwner = LocalLifecycleOwner.current
                DisposableEffect(lifecycleOwner) {
                    val observer = LifecycleEventObserver { _, event ->
                        if (event == Lifecycle.Event.ON_RESUME) {
                            viewModel.refreshLiveCards()
                        }
                    }
                    lifecycleOwner.lifecycle.addObserver(observer)
                    onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
                }
                LaunchedEffect(Unit) {
                    while (true) {
                        viewModel.refreshLiveCards()
                        delay(15_000L)
                    }
                }
                val homePageCount = settings.homePageCount.coerceIn(1, 6)
                val homePagerState = rememberPagerState(pageCount = { homePageCount })
                val pagerScope = rememberCoroutineScope()

                LaunchedEffect(homePagerState.currentPage) {
                    dragController?.currentHomePage = homePagerState.currentPage
                }
                LaunchedEffect(homePageCount) {
                    if (homePagerState.currentPage >= homePageCount) {
                        homePagerState.scrollToPage((homePageCount - 1).coerceAtLeast(0))
                    }
                }

                // Multi-page Home Screen pager (above dock)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .onGloballyPositioned { dragController?.homeGridCoordinates = it }
                ) {
                    HorizontalPager(
                        state = homePagerState,
                        modifier = Modifier.fillMaxSize()
                    ) { pageIndex ->
                        val pagePinnedApps = pinnedApps.filter { it.homeScreenPage == pageIndex }
                        val pageFolders = folders.filter { it.page == pageIndex }
                        LaunchedEffect(pageFolders.map { it.id }) {
                            com.yilai.stuff.core.StuffUiScene.removeStale(
                                "folder:$pageIndex:",
                                pageFolders.map { "folder:$pageIndex:${it.id}" }.toSet()
                            )
                        }
                        DisposableEffect(pageIndex) {
                            onDispose {
                                com.yilai.stuff.core.StuffUiScene.removeStale("folder:$pageIndex:", emptySet())
                            }
                        }

                        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                            val pageWidth = maxWidth
                            val cellWidth = pageWidth / columns
                            // Split-screen and freeform windows hand the launcher a sliver of a
                            // screen. Keep the grid's cells at a usable size and let the page
                            // scroll instead of crushing every icon and widget to fit.
                            val minCellHeight = 88.dp
                            val cellHeight = maxOf(maxHeight / rows, minCellHeight)
                            val contentHeight = cellHeight * rows
                            val pageScroll = rememberScrollState()
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .verticalScroll(pageScroll, enabled = contentHeight > maxHeight)
                            ) {
                            Box(modifier = Modifier.fillMaxWidth().height(contentHeight)) {

                            pagePinnedApps.forEach { app ->
                                key(app.uniqueKey) {
                                    val pos = app.homeScreenPos ?: IntOffset.Zero
                                    Box(
                                        modifier = Modifier
                                            .size(cellWidth, cellHeight)
                                            .offset(
                                                x = cellWidth * pos.x,
                                                y = cellHeight * pos.y
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 12.dp, vertical = 14.dp)
                                                .uiSlab(
                                                    "icon:$pageIndex:${app.uniqueKey}",
                                                    color = Color(0xFF2B2D38),
                                                    height = 0.010f,
                                                    corner = 0.025f
                                                )
                                        )
                                        AppIcon(
                                            app = app,
                                            iconShape = settings.iconShape,
                                            notificationCount = notificationCounts[app.packageName] ?: 0,
                                            labelColor = labelColor,
                                            labelShadow = labelShadow,
                                            instanceKey = "home_${app.uniqueKey}",
                                            dragPayload = DragPayload.HomeApp(app.appId),
                                            showRemoveOption = true,
                                            onRemove = { viewModel.unpinApp(app.appId) },
                                            showPinToDockOption = dockApps.none { it.appId == app.appId },
                                            onPinToDock = { viewModel.pinToDock(app.appId) },
                                            onClick = { viewModel.launchApp(context, app) }
                                        )
                                    }
                                }
                            }

                            pageFolders.forEach { folder ->
                                key(folder.id) {
                                    Box(
                                        modifier = Modifier
                                            .size(cellWidth, cellHeight)
                                            .offset(
                                                x = cellWidth * folder.col,
                                                y = cellHeight * folder.row
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        // The traced plate has to hug the folder tile, not the whole
                                        // cell, or the wall turns into a grid of big bright panels.
                                        Box(
                                            Modifier
                                                .fillMaxSize()
                                                .padding(horizontal = 12.dp, vertical = 16.dp)
                                                .uiSlab(
                                                    "folder:$pageIndex:${folder.id}",
                                                    color = Color(0xFF26272E),
                                                    height = 0.016f,
                                                    corner = 0.055f
                                                )
                                        )
                                        val badgeSum = folder.apps.sumOf { notificationCounts[it.packageName] ?: 0 }
                                        FolderIcon(
                                            folder = folder,
                                            iconShape = settings.iconShape,
                                            notificationCount = badgeSum,
                                            labelColor = labelColor,
                                            labelShadow = labelShadow,
                                            onClick = {
                                                openFolderInRenameMode = false
                                                openFolderId = folder.id
                                            },
                                            onRenameRequest = {
                                                openFolderInRenameMode = true
                                                openFolderId = folder.id
                                            },
                                            onDeleteFolder = { viewModel.deleteFolder(folder.id) }
                                        )
                                    }
                                }
                            }

                            HomeWidgetLayer(
                                pageIndex = pageIndex,
                                cellWidth = pageWidth / LauncherViewModel.WIDGET_COLUMNS,
                                cellHeight = contentHeight / LauncherViewModel.WIDGET_ROWS,
                                snapshot = liveCards,
                                settings = settings,
                                onMusicPlayPause = { viewModel.sendMusicWidgetAction("com.eli.music.ACTION_PLAY_PAUSE") },
                                onMusicNext = { viewModel.sendMusicWidgetAction("com.eli.music.ACTION_NEXT") },
                                onOpenMiniApp = { id -> StuffHandoffs.openMiniApp(context, id) }
                            )
                            AppWidgetLayer(
                                pageIndex = pageIndex,
                                cellWidth = pageWidth / LauncherViewModel.WIDGET_COLUMNS,
                                cellHeight = contentHeight / LauncherViewModel.WIDGET_ROWS,
                                settings = settings,
                                onWidgetLongPress = { pos -> selectedWidgetForMenu = pos }
                            )
                            }
                            }
                        }
                    }

                    // Drag-to-edge page flip zones (also auto-adds a new Home page on right edge up to 6)
                    if (dragController?.activePayload != null) {
                        var leftHoverJob by remember { mutableStateOf<Job?>(null) }
                        var rightHoverJob by remember { mutableStateOf<Job?>(null) }
                        Row(Modifier.fillMaxSize()) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(44.dp)
                                    .dragAndDropTarget(
                                        shouldStartDragAndDrop = { homePagerState.currentPage > 0 },
                                        target = remember(dragController, homePagerState) {
                                            object : DragAndDropTarget {
                                                override fun onEntered(event: DragAndDropEvent) {
                                                    if (leftHoverJob?.isActive == true) return
                                                    leftHoverJob = pagerScope.launch {
                                                        delay(400)
                                                        if (homePagerState.currentPage > 0) {
                                                            homePagerState.animateScrollToPage(homePagerState.currentPage - 1)
                                                        }
                                                    }
                                                }
                                                override fun onExited(event: DragAndDropEvent) {
                                                    leftHoverJob?.cancel()
                                                    leftHoverJob = null
                                                }
                                                override fun onEnded(event: DragAndDropEvent) {
                                                    leftHoverJob?.cancel()
                                                    leftHoverJob = null
                                                }
                                                override fun onDrop(event: DragAndDropEvent): Boolean = false
                                            }.withDragTracking(dragController)
                                        }
                                    )
                            )
                            Spacer(Modifier.weight(1f))
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .width(44.dp)
                                    .dragAndDropTarget(
                                        shouldStartDragAndDrop = { homePagerState.currentPage < 5 },
                                        target = remember(dragController, homePagerState, homePageCount) {
                                            object : DragAndDropTarget {
                                                override fun onEntered(event: DragAndDropEvent) {
                                                    if (rightHoverJob?.isActive == true) return
                                                    rightHoverJob = pagerScope.launch {
                                                        delay(400)
                                                        val next = homePagerState.currentPage + 1
                                                        if (next < homePageCount) {
                                                            homePagerState.animateScrollToPage(next)
                                                        } else if (homePageCount < 6) {
                                                            viewModel.setHomePageCount(homePageCount + 1)
                                                            delay(120)
                                                            homePagerState.animateScrollToPage(next)
                                                        }
                                                    }
                                                }
                                                override fun onExited(event: DragAndDropEvent) {
                                                    rightHoverJob?.cancel()
                                                    rightHoverJob = null
                                                }
                                                override fun onEnded(event: DragAndDropEvent) {
                                                    rightHoverJob?.cancel()
                                                    rightHoverJob = null
                                                }
                                                override fun onDrop(event: DragAndDropEvent): Boolean = false
                                            }.withDragTracking(dragController)
                                        }
                                    )
                            )
                        }
                    }
                }

                if (homePageCount > 1) {
                    Row(
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        repeat(homePageCount) { idx ->
                            val selected = homePagerState.currentPage == idx
                            Box(
                                modifier = Modifier
                                    .size(if (selected) 7.dp else 5.dp)
                                    .background(
                                        color = if (selected) labelColor else labelColor.copy(alpha = 0.35f),
                                        shape = CircleShape
                                    )
                            )
                        }
                    }
                }

                LaunchedEffect(settings.showDock) {
                    if (!settings.showDock) {
                        com.yilai.stuff.core.StuffUiScene.removeExact("dock")
                    }
                }

                // Dock at the bottom (toggleable in Settings)
                if (settings.showDock) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .uiSlab("dock", glass = true, color = Color(0xFF8E98A8), height = 0.006f, corner = 0.06f)
                            .onGloballyPositioned { dragController?.dockCoordinates = it }
                            .padding(horizontal = 16.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (dockApps.isEmpty()) {
                            Spacer(Modifier.height(72.dp))
                        } else {
                            dockApps.forEach { app ->
                                key("dock_${app.uniqueKey}") {
                                    AppIcon(
                                        app = app,
                                        iconShape = settings.iconShape,
                                        notificationCount = notificationCounts[app.packageName] ?: 0,
                                        labelColor = labelColor,
                                        labelShadow = labelShadow,
                                        showLabel = false,
                                        instanceKey = "dock_${app.uniqueKey}",
                                        dragPayload = DragPayload.HomeApp(app.appId),
                                        showPinToHomeOption = pinnedApps.none { it.appId == app.appId },
                                        onPinToHome = { viewModel.pinApp(app.appId, IntOffset(0, 0)) },
                                        showRemoveFromDockOption = true,
                                        onRemoveFromDock = { viewModel.unpinFromDock(app.appId) },
                                        onClick = { viewModel.launchApp(context, app) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        val activeFolder = folders.firstOrNull { it.id == openFolderId }
        if (activeFolder != null) {
            FolderDialog(
                folder = activeFolder,
                allApps = allApps,
                iconShape = settings.iconShape,
                notificationCounts = notificationCounts,
                startInRenameMode = openFolderInRenameMode,
                onDismiss = {
                    openFolderId = null
                    openFolderInRenameMode = false
                },
                onLaunchApp = { app -> viewModel.launchApp(context, app) },
                onRenameFolder = { newName -> viewModel.renameFolder(activeFolder.id, newName) },
                onAddApp = { appId -> viewModel.addAppToFolder(activeFolder.id, appId) },
                onRemoveApp = { appId, pinToHome -> viewModel.removeAppFromFolder(activeFolder.id, appId, pinToHome) }
            )
        }

        if (showPinChallenge) {
            SecurityChallenge(
                title = "Disable High Security Mode",
                subtitle = "Enter your custom PIN to unlock the launcher.",
                onVerifyPin = { pin -> viewModel.verifyPin(pin) },
                onSuccess = {
                    showPinChallenge = false
                    viewModel.setHighSecurityMode(false)
                },
                onCancel = { showPinChallenge = false }
            )
        }

        StuffWidgetPickerHost(
            visible = showWidgetPicker,
            viewModel = viewModel,
            onDismiss = { showWidgetPicker = false }
        )

        selectedWidgetForMenu?.let { pos ->
            val widgetId = pos.id.removePrefix("aw:").toIntOrNull()
            val label = remember(pos.id) {
                widgetId?.let { com.yilai.minios.AppWidgetBridge.widgetLabel(context, it) } ?: "Widget"
            }
            val hasConfigure = remember(pos.id) {
                widgetId != null && com.yilai.minios.AppWidgetBridge.configureIntent(context, widgetId) != null
            }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { selectedWidgetForMenu = null },
                title = { Text(label) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        androidx.compose.material3.TextButton(
                            onClick = {
                                selectedWidgetForMenu = null
                                resizingWidget = pos
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Resize") }
                        if (hasConfigure && widgetId != null) {
                            androidx.compose.material3.TextButton(
                                onClick = {
                                    selectedWidgetForMenu = null
                                    val activity = context as? android.app.Activity
                                    val configure = com.yilai.minios.AppWidgetBridge.configureIntent(context, widgetId)
                                    val launched = configure != null && runCatching {
                                        context.startActivity(configure)
                                        true
                                    }.getOrDefault(false)
                                    if (!launched && activity != null) {
                                        com.yilai.minios.AppWidgetBridge.launchConfigure(activity, widgetId, 4413)
                                    }
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("Configure") }
                        }
                        androidx.compose.material3.TextButton(
                            onClick = {
                                selectedWidgetForMenu = null
                                if (widgetId != null) viewModel.removeAppWidget(widgetId)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Remove", color = MaterialTheme.colorScheme.error) }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(onClick = { selectedWidgetForMenu = null }) {
                        Text("Close")
                    }
                }
            )
        }

        resizingWidget?.let { pos ->
            val initialSpan = com.yilai.minios.data.StuffWidgetGridPolicy.effectiveSpan(pos)
            var colSpan by remember(pos.id) { mutableStateOf(initialSpan.first) }
            var rowSpan by remember(pos.id) { mutableStateOf(initialSpan.second) }
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { resizingWidget = null },
                title = { Text("Resize widget") },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text("Width (columns)", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (1..LauncherViewModel.WIDGET_COLUMNS).forEach { w ->
                                androidx.compose.material3.FilterChip(
                                    selected = colSpan == w,
                                    onClick = { colSpan = w },
                                    label = { Text("${w}x") }
                                )
                            }
                        }
                        Text("Height (rows)", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            (1..LauncherViewModel.WIDGET_ROWS).forEach { h ->
                                androidx.compose.material3.FilterChip(
                                    selected = rowSpan == h,
                                    onClick = { rowSpan = h },
                                    label = { Text("${h}r") }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    androidx.compose.material3.TextButton(
                        onClick = {
                            viewModel.resizeWidget(pos.id, colSpan, rowSpan)
                            resizingWidget = null
                        }
                    ) { Text("Apply") }
                },
                dismissButton = {
                    androidx.compose.material3.TextButton(onClick = { resizingWidget = null }) { Text("Cancel") }
                }
            )
        }
    }
}

private data class BottomWidgetItem(
    val appId: String,
    val title: String,
    val subtitle: String,
    val isMusicControls: Boolean = false,
    val skin: WidgetSkin? = null
)

private data class WidgetSkin(
    val start: Color,
    val end: Color,
    val content: Color,
    val border: Color
)

/**
 * Home widgets sit on their own coarse grid and can be long pressed and dragged anywhere on the
 * home screen, the same way icons and folders move. Positions persist per widget.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun HomeWidgetLayer(
    pageIndex: Int,
    cellWidth: androidx.compose.ui.unit.Dp,
    cellHeight: androidx.compose.ui.unit.Dp,
    snapshot: StuffLiveCardsSnapshot,
    settings: com.yilai.minios.data.LauncherSettings,
    onMusicPlayPause: () -> Unit,
    onMusicNext: () -> Unit,
    onOpenMiniApp: (String) -> Unit
) {
    val isDark = com.yilai.stuff.core.StuffThemeHelper.isDarkTheme()
    val containerColor = if (isDark) Color(0xEC18181B) else Color(0xF5FFFFFF)
    val titleColor = if (isDark) Color(0xFFFAFAFA) else Color(0xFF18181B)
    val subColor = if (isDark) Color(0xFFD4D4D8) else Color(0xFF52525B)
    val borderColor = if (isDark) Color.White.copy(alpha = 0.18f) else Color.Black.copy(alpha = 0.12f)

    val cards = buildList {
        if (settings.showWeatherWidget) {
            if (!snapshot.weatherTemp.isNullOrBlank()) {
                val skin = if (snapshot.weatherCode >= 0) {
                    val (start, end) = com.yilai.stuff.core.StuffWeatherPalette.gradient(
                        com.yilai.stuff.core.StuffWeatherPalette.moodFor(snapshot.weatherCode),
                        snapshot.weatherIsDay,
                        isDark
                    )
                    WidgetSkin(
                        start = start,
                        end = end,
                        content = com.yilai.stuff.core.StuffWeatherPalette.contentColor(start, end),
                        border = Color.White.copy(alpha = 0.14f)
                    )
                } else null
                add(
                    BottomWidgetItem(
                        appId = "weather",
                        title = "${snapshot.weatherTemp} • ${snapshot.weatherCity.orEmpty()}",
                        subtitle = snapshot.weatherSummary ?: "Weather",
                        skin = skin
                    )
                )
            } else {
                add(BottomWidgetItem("weather", "Weather", "Tap for forecast"))
            }
        }
        if (settings.showMusicWidget) {
            if (!snapshot.musicTitle.isNullOrBlank()) {
                val art = snapshot.musicArtColor?.let { Color(it) }
                val artSkin = art?.let {
                    val start = androidx.compose.ui.graphics.lerp(it, Color.Black, if (isDark) 0.30f else 0.20f)
                    val end = androidx.compose.ui.graphics.lerp(it, Color.Black, if (isDark) 0.62f else 0.46f)
                    WidgetSkin(
                        start = start,
                        end = end,
                        content = if (start.luminance() > 0.55f) Color(0xFF101215) else Color.White,
                        border = Color.White.copy(alpha = 0.16f)
                    )
                }
                add(
                    BottomWidgetItem(
                        appId = "music",
                        title = snapshot.musicTitle!!,
                        subtitle = snapshot.musicSubtitle ?: "Music",
                        isMusicControls = true,
                        skin = artSkin
                    )
                )
            } else {
                add(BottomWidgetItem("music", "Music", "Nothing playing"))
            }
        }
        if (settings.showCalendarWidget) {
            if (!snapshot.nextEventTitle.isNullOrBlank()) {
                add(
                    BottomWidgetItem(
                        appId = "calendar",
                        title = snapshot.nextEventTitle!!,
                        subtitle = snapshot.nextEventTime ?: "Upcoming"
                    )
                )
            } else {
                add(BottomWidgetItem("calendar", "Calendar", "No upcoming events"))
            }
        }
        if (settings.showNotesWidget) {
            add(
                BottomWidgetItem(
                    appId = "notes",
                    title = snapshot.latestNoteTitle ?: "Quick Note",
                    subtitle = snapshot.latestNotePreview ?: "Tap to write"
                )
            )
        }
    }
    if (cards.isEmpty()) return

    val dragController = LocalDragController.current
    val defaults = mapOf(
        "weather" to IntOffset(0, 3),
        "music" to IntOffset(1, 3),
        "calendar" to IntOffset(0, 4),
        "notes" to IntOffset(1, 4)
    )
    val stored = settings.widgetPositions.associateBy { it.id }
    val visibleWidgetIds = cards
        .filter { (stored[it.appId]?.page ?: 0) == pageIndex }
        .map { "widget:$pageIndex:${it.appId}" }
        .toSet()
    LaunchedEffect(visibleWidgetIds) {
        com.yilai.stuff.core.StuffUiScene.removeStale("widget:$pageIndex:", visibleWidgetIds)
    }
    DisposableEffect(pageIndex) {
        onDispose {
            com.yilai.stuff.core.StuffUiScene.removeStale("widget:$pageIndex:", emptySet())
        }
    }

    cards.forEach { card ->
        val widgetPage = stored[card.appId]?.page ?: 0
        if (widgetPage != pageIndex) return@forEach
        key(card.appId) {
            val pos = stored[card.appId]?.let { IntOffset(it.col, it.row) }
                ?: defaults[card.appId]
                ?: IntOffset(0, 4)
            val isDragging = dragController?.activeInstanceKey == "widget_${card.appId}"
            val payload = remember(card.appId) { DragPayload.HomeWidget(card.appId) }
            val skin = card.skin
            val labelColor = skin?.content ?: titleColor
            val subLabelColor = skin?.content?.copy(alpha = 0.72f) ?: subColor

            Box(
                modifier = Modifier
                    .size(cellWidth, cellHeight)
                    .offset(x = cellWidth * pos.x, y = cellHeight * pos.y)
                    .padding(4.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (skin == null) containerColor else Color.Transparent,
                    contentColor = labelColor,
                    border = BorderStroke(1.dp, skin?.border ?: borderColor),
                    modifier = Modifier
                        .fillMaxWidth()
                        .uiSlab("widget:$pageIndex:${card.appId}", color = skin?.start ?: containerColor, height = 0.014f)
                        .graphicsLayer {
                            alpha = if (isDragging) 0.45f else 1f
                            scaleX = if (isDragging) 0.94f else 1f
                            scaleY = if (isDragging) 0.94f else 1f
                        }
                        .dragAndDropSource(
                            block = {
                            detectTapGestures(
                                onTap = { onOpenMiniApp(card.appId) },
                                onLongPress = {
                                    val controller = dragController ?: return@detectTapGestures
                                    controller.onDragInitiated("widget_${card.appId}", payload)
                                    startTransfer(
                                        DragAndDropTransferData(
                                            clipData = ClipData.newPlainText("launcher_widget", payload.toClipText()),
                                            localState = payload,
                                            flags = 0
                                        )
                                    )
                                }
                            )
                            }
                        )
                ) {
                    Row(
                        modifier = Modifier
                            .then(
                                if (skin == null) Modifier
                                else Modifier.background(
                                    Brush.linearGradient(listOf(skin.start, skin.end))
                                )
                            )
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                card.title,
                                style = MaterialTheme.typography.labelLarge,
                                color = labelColor,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                            Text(
                                card.subtitle,
                                style = MaterialTheme.typography.labelSmall,
                                color = subLabelColor,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                        if (card.isMusicControls) {
                            IconButton(onClick = onMusicPlayPause, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    imageVector = if (snapshot.musicPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                    contentDescription = if (snapshot.musicPlaying) "Pause" else "Play",
                                    tint = labelColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            IconButton(onClick = onMusicNext, modifier = Modifier.size(28.dp)) {
                                Icon(
                                    imageVector = Icons.Rounded.SkipNext,
                                    contentDescription = "Next track",
                                    tint = labelColor,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

/**
 * Third-party Android widgets on the home screen. Each occupies 2 widget columns x 2 rows
 * (the full widget-band width). Long press starts a drag like the built-in widgets; the
 * widget itself keeps normal touch handling for its own controls.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun AppWidgetLayer(
    pageIndex: Int,
    cellWidth: androidx.compose.ui.unit.Dp,
    cellHeight: androidx.compose.ui.unit.Dp,
    settings: com.yilai.minios.data.LauncherSettings,
    onWidgetLongPress: (com.yilai.minios.data.WidgetPosition) -> Unit
) {
    val context = LocalContext.current
    val dragController = LocalDragController.current
    val widgets = settings.widgetPositions.filter {
        it.id.startsWith("aw:") && it.page == pageIndex
    }
    widgets.forEach { pos ->
        val appWidgetId = pos.id.removePrefix("aw:").toIntOrNull() ?: return@forEach
        key(pos.id) {
            val (colSpan, rowSpan) = com.yilai.minios.data.StuffWidgetGridPolicy.effectiveSpan(pos)
            val col = pos.col.coerceIn(0, (LauncherViewModel.WIDGET_COLUMNS - colSpan).coerceAtLeast(0))
            val row = pos.row.coerceIn(0, (LauncherViewModel.WIDGET_ROWS - rowSpan).coerceAtLeast(0))
            val widthDp = cellWidth * colSpan
            val heightDp = cellHeight * rowSpan
            val isDragging = dragController?.activeInstanceKey == "widget_${pos.id}"
            val payload = remember(pos.id) { DragPayload.HomeWidget(pos.id) }
            val hostView = remember(appWidgetId) {
                com.yilai.minios.AppWidgetBridge.createView(
                    context = context,
                    appWidgetId = appWidgetId,
                    widthDp = widthDp.value,
                    heightDp = heightDp.value
                )
            }
            DisposableEffect(hostView, pos) {
                val stuffHost = hostView as? com.yilai.minios.StuffAppWidgetHostView
                stuffHost?.onLongPress = { onWidgetLongPress(pos) }
                onDispose { stuffHost?.onLongPress = null }
            }
            LaunchedEffect(hostView, widthDp, heightDp) {
                if (hostView != null) {
                    com.yilai.minios.AppWidgetBridge.updateSize(hostView, widthDp.value, heightDp.value)
                }
            }
            Box(
                modifier = Modifier
                    .size(widthDp, heightDp)
                    .offset(x = cellWidth * col, y = cellHeight * row)
                    .padding(4.dp)
                    .graphicsLayer {
                        alpha = if (isDragging) 0.45f else 1f
                        scaleX = if (isDragging) 0.96f else 1f
                        scaleY = if (isDragging) 0.96f else 1f
                    }
                    .dragAndDropSource(
                        block = {
                            detectDragGesturesAfterLongPress(
                                onDragStart = {
                                    val controller = dragController ?: return@detectDragGesturesAfterLongPress
                                    controller.onDragInitiated("widget_${pos.id}", payload)
                                    startTransfer(
                                        DragAndDropTransferData(
                                            clipData = ClipData.newPlainText("launcher_widget", payload.toClipText()),
                                            localState = payload,
                                            flags = 0
                                        )
                                    )
                                },
                                onDrag = { change, _ -> change.consume() },
                                onDragEnd = {},
                                onDragCancel = {}
                            )
                        }
                    )
            ) {
                if (hostView != null) {
                    androidx.compose.ui.viewinterop.AndroidView(
                        factory = { hostView },
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    com.yilai.stuff.core.StuffLiquidGlassSurface(
                        modifier = Modifier.fillMaxSize(),
                        shape = RoundedCornerShape(16.dp),
                        variant = com.yilai.stuff.core.StuffGlassVariant.REGULAR
                    ) {
                        androidx.compose.foundation.layout.Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "Widget unavailable",
                                style = MaterialTheme.typography.labelMedium,
                                color = Color.White.copy(alpha = 0.6f)
                            )
                        }
                    }
                }
            }
        }
    }
}
