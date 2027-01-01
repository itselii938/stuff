package com.yilai.minios.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.util.lerp
import androidx.core.net.toUri
import coil.compose.AsyncImage
import com.yilai.minios.LauncherViewModel
import com.yilai.minios.ui.components.DragPayload
import com.yilai.minios.ui.components.HomeParticlesWallpaper
import com.yilai.minios.ui.components.LocalDragController
import com.yilai.minios.ui.components.ParticlesTouchState
import com.yilai.minios.ui.components.rememberDragController
import com.yilai.minios.ui.components.withDragTracking
import com.yilai.stuff.core.StuffGlassHost
import dev.chrisbanes.haze.hazeSource
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt

enum class DrawerState {
    Collapsed,
    Expanded
}

// How long an app must rest over another app icon before the drop merges them into a folder.
private const val FOLDER_MERGE_DWELL_MS = 550L

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainLayout(
    viewModel: LauncherViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    homeNonce: Int = 0
) {
    val density = LocalDensity.current
    val viewConfiguration = LocalViewConfiguration.current
    val snapAnimationSpec = remember { tween<Float>(durationMillis = 260) }
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsState()
    val hubState by com.yilai.stuff.core.StuffHubPrefs.stateFlow.collectAsState()
    val liveCards by viewModel.liveCards.collectAsState()
    val pinnedApps by viewModel.pinnedApps.collectAsState()
    val folders by viewModel.folders.collectAsState()
    val latestPinnedApps by rememberUpdatedState(pinnedApps)
    val latestFolders by rememberUpdatedState(folders)

    var isSearchFocused by remember { mutableStateOf(false) }
    // Unified vertical sheet offset:
    //  0f               -> Home Screen
    // +screenHeightPx   -> Quick Panel fully open
    // -screenHeightPx   -> App Drawer fully open
    val sheetOffset = remember { Animatable(0f) }
    LaunchedEffect(homeNonce) {
        if (homeNonce > 0) {
            isSearchFocused = false
            sheetOffset.snapTo(0f)
        }
    }
    var lastScreenHeightPx by remember { mutableStateOf(1f) }
    var gestureZone by remember { mutableIntStateOf(0) } // 0=undecided, 1=QuickPanel, -1=AppDrawer
    val particlesTouch = remember { ParticlesTouchState() }
    val dragController = rememberDragController(viewConfiguration.touchSlop)

    val quickPanelProgress by remember {
        derivedStateOf {
            if (lastScreenHeightPx > 1f) (sheetOffset.value / lastScreenHeightPx).coerceIn(0f, 1f) else 0f
        }
    }
    val drawerProgress by remember {
        derivedStateOf {
            if (lastScreenHeightPx > 1f) (-sheetOffset.value / lastScreenHeightPx).coerceIn(0f, 1f) else 0f
        }
    }
    val isDrawerExpanded by remember {
        derivedStateOf { drawerProgress > 0.5f }
    }
    // Backdrop for the drawer's Liquid Glass sheet. Permanently attached to wallpaper + HomeScreen
    // so dragging the drawer open refracts the real wallpaper without first-frame tree swaps.
    val homeHazeState = dev.chrisbanes.haze.rememberHazeState()

    CompositionLocalProvider(LocalDragController provides dragController) {
        BoxWithConstraints(
            modifier = modifier.fillMaxSize()
        ) {
            val screenHeightPx = with(density) { maxHeight.toPx() }.coerceAtLeast(1f)
            val screenWidthPx = with(density) { maxWidth.toPx() }.coerceAtLeast(1f)
            LaunchedEffect(screenHeightPx) {
                lastScreenHeightPx = screenHeightPx
            }
            val velocityThresholdPx = with(density) { 100.dp.toPx() }

            // Force-collapse drawer / quick panel if High Security Mode turns on
            LaunchedEffect(settings.isHighSecurityMode) {
                if (settings.isHighSecurityMode && sheetOffset.value != 0f) {
                    isSearchFocused = false
                    sheetOffset.animateTo(0f, snapAnimationSpec)
                }
            }

            val nestedScrollConnection = remember(sheetOffset, settings.isHighSecurityMode, screenHeightPx, velocityThresholdPx) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        val delta = available.y
                        if (settings.isHighSecurityMode) return Offset.Zero
                        if (delta < 0f && sheetOffset.value < 0f && sheetOffset.value > -screenHeightPx) {
                            val next = (sheetOffset.value + delta).coerceIn(-screenHeightPx, 0f)
                            val consumed = next - sheetOffset.value
                            scope.launch { sheetOffset.snapTo(next) }
                            return Offset(0f, consumed)
                        }
                        return Offset.Zero
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        val delta = available.y
                        if (settings.isHighSecurityMode) return Offset.Zero
                        // Only pull drawer down toward Home (never cross 0f into Quick Panel from nested scroll)
                        if (delta > 0f && sheetOffset.value < 0f) {
                            val next = (sheetOffset.value + delta).coerceIn(-screenHeightPx, 0f)
                            val used = next - sheetOffset.value
                            scope.launch { sheetOffset.snapTo(next) }
                            return Offset(0f, used)
                        }
                        return Offset.Zero
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (settings.isHighSecurityMode) return Velocity.Zero
                        if (sheetOffset.value < 0f && sheetOffset.value > -screenHeightPx) {
                            val target = when {
                                available.y > velocityThresholdPx -> 0f
                                available.y < -velocityThresholdPx -> -screenHeightPx
                                sheetOffset.value > -screenHeightPx * 0.28f -> 0f
                                else -> -screenHeightPx
                            }
                            sheetOffset.animateTo(target, snapAnimationSpec)
                        }
                        return super.onPostFling(consumed, available)
                    }
                }
            }

            BackHandler(enabled = isDrawerExpanded) {
                scope.launch {
                    isSearchFocused = false
                    sheetOffset.animateTo(0f, snapAnimationSpec)
                }
            }

            LaunchedEffect(isDrawerExpanded) {
                if (!isDrawerExpanded) {
                    isSearchFocused = false
                    viewModel.onSearchQueryChanged("")
                }
            }

            val rootDragTracker = remember(dragController, sheetOffset, settings.isHighSecurityMode) {
                object : DragAndDropTarget {
                    override fun onEnded(event: DragAndDropEvent) {
                        dragController.onDragEnded(event.toAndroidDragEvent().result)
                    }

                    override fun onMoved(event: DragAndDropEvent) {
                        val de = event.toAndroidDragEvent()
                        val coords = dragController.homeGridCoordinates
                        if (coords == null || !coords.isAttached ||
                            coords.size.width <= 0 || coords.size.height <= 0
                        ) {
                            dragController.onDragHoverCell(null, false)
                            return
                        }
                        val local = coords.localPositionOf(coords.findRootCoordinates(), Offset(de.x, de.y))
                        if (local.x !in 0f..coords.size.width.toFloat() ||
                            local.y !in 0f..coords.size.height.toFloat()
                        ) {
                            dragController.onDragHoverCell(null, false)
                            return
                        }
                        val cols = LauncherViewModel.HOME_COLUMNS
                        val rows = LauncherViewModel.HOME_ROWS
                        val c = (local.x / (coords.size.width.toFloat() / cols)).toInt().coerceIn(0, cols - 1)
                        val r = (local.y / (coords.size.height.toFloat() / rows)).toInt().coerceIn(0, rows - 1)
                        val page = dragController.currentHomePage
                        val draggedId = dragController.activePayload?.appId
                        val occupied = latestPinnedApps.any {
                            it.homeScreenPage == page &&
                                it.homeScreenPos?.x == c && it.homeScreenPos?.y == r &&
                                it.appId != draggedId && it.packageName != draggedId
                        } || latestFolders.any { it.page == page && it.col == c && it.row == r }
                        dragController.onDragHoverCell("$page:$c:$r", occupied)
                    }

                    override fun onDrop(event: DragAndDropEvent): Boolean {
                        if (settings.isHighSecurityMode) return false
                        if (sheetOffset.value < -lastScreenHeightPx * 0.5f) return false
                        if (!dragController.hasMovedBeyondSlop) return false

                        val dragEvent = event.toAndroidDragEvent()
                        val clipText = dragEvent.clipData
                            ?.takeIf { it.itemCount > 0 }
                            ?.getItemAt(0)
                            ?.text
                            ?.toString()
                        val payload = (dragEvent.localState as? DragPayload)
                            ?: DragPayload.fromClipText(clipText)
                            ?: return false

                        val rootOffset = Offset(dragEvent.x, dragEvent.y)

                        val dockCoords = dragController.dockCoordinates
                        if (settings.showDock &&
                            payload !is DragPayload.HomeFolder &&
                            payload !is DragPayload.HomeWidget &&
                            dockCoords != null && dockCoords.isAttached &&
                            dockCoords.size.width > 0 && dockCoords.size.height > 0
                        ) {
                            val localDock = dockCoords.localPositionOf(dockCoords.findRootCoordinates(), rootOffset)
                            if (localDock.x in 0f..dockCoords.size.width.toFloat() &&
                                localDock.y in 0f..dockCoords.size.height.toFloat()
                            ) {
                                if (payload is DragPayload.FolderApp) {
                                    viewModel.removeAppFromFolder(payload.folderId, payload.appId, pinToHome = false)
                                }
                                viewModel.pinToDock(payload.appId)
                                return true
                            }
                        }

                        val gridCoords = dragController.homeGridCoordinates
                        if (gridCoords != null && gridCoords.isAttached &&
                            gridCoords.size.width > 0 && gridCoords.size.height > 0
                        ) {
                            val localGrid = gridCoords.localPositionOf(gridCoords.findRootCoordinates(), rootOffset)
                            if (localGrid.x in 0f..gridCoords.size.width.toFloat() &&
                                localGrid.y in 0f..gridCoords.size.height.toFloat()
                            ) {
                                val targetPage = dragController.currentHomePage
                                if (payload is DragPayload.HomeWidget) {
                                    val wCols = LauncherViewModel.WIDGET_COLUMNS
                                    val wRows = LauncherViewModel.WIDGET_ROWS
                                    val wCol = (localGrid.x / (gridCoords.size.width.toFloat() / wCols))
                                        .toInt().coerceIn(0, wCols - 1)
                                    val wRow = (localGrid.y / (gridCoords.size.height.toFloat() / wRows))
                                        .toInt().coerceIn(0, wRows - 1)
                                    viewModel.moveWidget(payload.widgetId, wCol, wRow, page = targetPage)
                                    return true
                                }
                                val columns = LauncherViewModel.HOME_COLUMNS
                                val rows = LauncherViewModel.HOME_ROWS
                                val col = (localGrid.x / (gridCoords.size.width.toFloat() / columns))
                                    .toInt().coerceIn(0, columns - 1)
                                val row = (localGrid.y / (gridCoords.size.height.toFloat() / rows))
                                    .toInt().coerceIn(0, rows - 1)
                                when (payload) {
                                    is DragPayload.HomeFolder -> viewModel.moveFolder(payload.folderId, IntOffset(col, row), page = targetPage)
                                    is DragPayload.FolderApp -> viewModel.moveAppOutOfFolder(payload.folderId, payload.appId, IntOffset(col, row), page = targetPage)
                                    else -> {
                                        // Only merge into a folder when the drag rested over the
                                        // target icon long enough; a quick drop just reorders.
                                        val dwelled = dragController.isDwelled(
                                            "$targetPage:$col:$row",
                                            FOLDER_MERGE_DWELL_MS
                                        )
                                        viewModel.pinApp(
                                            payload.appId,
                                            IntOffset(col, row),
                                            mergeIntoFolder = dwelled,
                                            page = targetPage
                                        )
                                    }
                                }
                                return true
                            }
                        }

                        return false
                    }
                }.withDragTracking(dragController)
            }

            Box(
                Modifier
                    .fillMaxSize()
                    .pointerInput(dragController, settings.useParticlesWallpaper, settings.isHighSecurityMode) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                val pos = event.changes.firstOrNull()?.position
                                when (event.type) {
                                    PointerEventType.Press -> {
                                        if (pos != null && dragController.activeInstanceKey == null) {
                                            dragController.recordTouchDown(pos.x, pos.y)
                                            if (settings.useParticlesWallpaper && sheetOffset.value == 0f) {
                                                particlesTouch.update(pos.x, pos.y, true)
                                            }
                                        }
                                    }
                                    PointerEventType.Move -> {
                                        if (pos != null && dragController.activePayload == null &&
                                            settings.useParticlesWallpaper && sheetOffset.value == 0f
                                        ) {
                                            particlesTouch.update(pos.x, pos.y, true)
                                        }
                                    }
                                    PointerEventType.Release -> {
                                        particlesTouch.update(0f, 0f, false)
                                    }
                                    else -> Unit
                                }
                            }
                        }
                    }
                    .pointerInput(settings.isHighSecurityMode, screenHeightPx, screenWidthPx, hubState.unifiedStatusBarEnabled) {
                        if (settings.isHighSecurityMode) return@pointerInput
                        var lastDelta = 0f
                        var dragStartX = 0f
                        var trackingUnifiedShade = false
                        detectVerticalDragGestures(
                            onDragStart = { offset ->
                                lastDelta = 0f
                                dragStartX = offset.x
                                trackingUnifiedShade = false
                                gestureZone = when {
                                    sheetOffset.value > 4f -> 1
                                    sheetOffset.value < -4f -> -1
                                    else -> 0
                                }
                            },
                            onVerticalDrag = { change, dragAmount ->
                                if (dragController.activePayload != null) return@detectVerticalDragGestures
                                change.consume()
                                lastDelta = dragAmount
                                if (gestureZone == 0) {
                                    gestureZone = if (dragAmount > 0f) 1 else -1
                                }
                                if (gestureZone == 1 && sheetOffset.value >= 0f) {
                                    if (!hubState.unifiedStatusBarEnabled) {
                                        gestureZone = 0
                                        return@detectVerticalDragGestures
                                    }
                                    if (!trackingUnifiedShade) {
                                        trackingUnifiedShade = true
                                        com.yilai.stuff.core.StuffOsShell.startShadeDrag(
                                            if (dragStartX < screenWidthPx * 0.5f) 0 else 1
                                        )
                                    }
                                    com.yilai.stuff.core.StuffOsShell.dragShadeBy(
                                        dragAmount * com.yilai.stuff.core.StuffOsShell.SHADE_DRAG_MULTIPLIER / screenHeightPx
                                    )
                                    return@detectVerticalDragGestures
                                }
                                val minBound = if (gestureZone == 1) 0f else -screenHeightPx
                                val maxBound = if (gestureZone == -1) 0f else screenHeightPx
                                val next = (sheetOffset.value + dragAmount).coerceIn(minBound, maxBound)
                                scope.launch { sheetOffset.snapTo(next) }
                            },
                            onDragEnd = {
                                if (trackingUnifiedShade) {
                                    com.yilai.stuff.core.StuffOsShell.endShadeDrag(lastDelta)
                                    trackingUnifiedShade = false
                                    gestureZone = 0
                                    return@detectVerticalDragGestures
                                }
                                val target = when {
                                    gestureZone == 1 -> when {
                                        lastDelta < -12f -> 0f
                                        lastDelta > 12f -> screenHeightPx
                                        sheetOffset.value < screenHeightPx * 0.5f -> 0f
                                        else -> screenHeightPx
                                    }
                                    gestureZone == -1 && (sheetOffset.value < -screenHeightPx * 0.15f || lastDelta < -12f) -> -screenHeightPx
                                    else -> 0f
                                }
                                gestureZone = 0
                                scope.launch { sheetOffset.animateTo(target, snapAnimationSpec) }
                            },
                            onDragCancel = {
                                if (trackingUnifiedShade) {
                                    com.yilai.stuff.core.StuffOsShell.endShadeDrag(-20f)
                                    trackingUnifiedShade = false
                                }
                                gestureZone = 0
                                scope.launch { sheetOffset.animateTo(0f, snapAnimationSpec) }
                            }
                        )
                    }
                    .dragAndDropTarget(
                        shouldStartDragAndDrop = { !settings.isHighSecurityMode },
                        target = rootDragTracker
                    )
                    .nestedScroll(nestedScrollConnection)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .hazeSource(homeHazeState)
                ) {
                    val wallpaperUri = settings.wallpaperUri
                    Box(
                        Modifier
                            .fillMaxSize()
                            .background(MaterialTheme.colorScheme.background)
                    )
                    if (hubState.pathTracedUi) {
                        com.yilai.stuff.core.StuffPathTracedBackground(modifier = Modifier.fillMaxSize())
                    } else if (settings.useParticlesWallpaper) {
                        HomeParticlesWallpaper(
                            touchState = particlesTouch,
                            active = quickPanelProgress < 0.05f && !isDrawerExpanded
                        )
                    } else if (wallpaperUri != null) {
                        AsyncImage(
                            model = wallpaperUri.toUri(),
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }

                    HomeScreen(
                        viewModel = viewModel,
                        onLongPressBackground = onOpenSettings,
                        modifier = Modifier.graphicsLayer {
                            val scale = lerp(1f, 0.92f, drawerProgress)
                            scaleX = scale
                            scaleY = scale
                        }
                    )

                    // Scrim drawn directly in draw phase without triggering recomposition.
                    // Kept light on purpose: it is part of the glass backdrop, so a heavy scrim
                    // turns the drawer into a black slab with nothing left to refract.
                    Box(
                        Modifier
                            .fillMaxSize()
                            .drawBehind {
                                if (drawerProgress > 0f) {
                                    drawRect(Color.Black.copy(alpha = lerp(0f, 0.34f, drawerProgress)))
                                }
                            }
                    )
                }

                if (!settings.isHighSecurityMode) {
                    AppDrawer(
                        viewModel = viewModel,
                        isExpanded = isDrawerExpanded,
                        isSearchFocused = isSearchFocused,
                        hazeState = homeHazeState,
                        onAppClick = {
                            scope.launch {
                                isSearchFocused = false
                                sheetOffset.animateTo(0f, snapAnimationSpec)
                            }
                        },
                        onOpenSettings = onOpenSettings,
                        onDragToHome = {
                            scope.launch {
                                isSearchFocused = false
                                sheetOffset.animateTo(0f, snapAnimationSpec)
                            }
                        },
                        modifier = Modifier.offset {
                            IntOffset(0, ((1f - drawerProgress) * screenHeightPx).roundToInt())
                        }
                    )
                }
            }
        }
    }
}
