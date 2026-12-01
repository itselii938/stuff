package com.eli.launcher.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.foundation.gestures.AnchoredDraggableDefaults
import androidx.compose.foundation.gestures.AnchoredDraggableState
import androidx.compose.foundation.gestures.DraggableAnchors
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.anchoredDraggable
import androidx.compose.foundation.gestures.animateTo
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.eli.launcher.LauncherViewModel
import com.eli.launcher.ui.components.DragPayload
import com.eli.launcher.ui.components.LocalDragController
import com.eli.launcher.ui.components.rememberDragController
import com.eli.launcher.ui.components.withDragTracking
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class DrawerState {
    Collapsed,
    Expanded
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun MainLayout(
    viewModel: LauncherViewModel,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current
    val viewConfiguration = LocalViewConfiguration.current
    val snapAnimationSpec = remember { tween<Float>(durationMillis = 300) }
    val scope = rememberCoroutineScope()
    val settings by viewModel.settings.collectAsState()

    var isSearchFocused by remember { mutableStateOf(false) }
    val dragController = rememberDragController(viewConfiguration.touchSlop)

    CompositionLocalProvider(LocalDragController provides dragController) {
        BoxWithConstraints(
            modifier = modifier.fillMaxSize()
        ) {
            val wallpaperUri = settings.wallpaperUri
            Box(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
            )
            if (wallpaperUri != null) {
                AsyncImage(
                    model = wallpaperUri.toUri(),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }

            val screenHeightPx = with(density) { maxHeight.toPx() }
            val velocityThresholdPx = with(density) { 100.dp.toPx() }

            val state = remember {
                AnchoredDraggableState(initialValue = DrawerState.Collapsed)
            }

            val flingBehavior = AnchoredDraggableDefaults.flingBehavior(
                state = state,
                positionalThreshold = { distance -> distance * 0.4f },
                animationSpec = snapAnimationSpec
            )

            LaunchedEffect(screenHeightPx) {
                state.updateAnchors(
                    DraggableAnchors {
                        DrawerState.Collapsed at screenHeightPx
                        DrawerState.Expanded at 0f
                    }
                )
            }

            // Force-collapse drawer if High Security Mode turns on
            LaunchedEffect(settings.isHighSecurityMode) {
                if (settings.isHighSecurityMode && state.currentValue != DrawerState.Collapsed) {
                    isSearchFocused = false
                    state.animateTo(DrawerState.Collapsed, snapAnimationSpec)
                }
            }

            val nestedScrollConnection = remember(state, settings.isHighSecurityMode, screenHeightPx, velocityThresholdPx) {
                object : NestedScrollConnection {
                    override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                        val delta = available.y
                        if (settings.isHighSecurityMode) return Offset.Zero

                        val offset = state.offset
                        return if (delta < 0 && !offset.isNaN() && offset > 0f) {
                            state.dispatchRawDelta(delta).toOffset()
                        } else {
                            Offset.Zero
                        }
                    }

                    override fun onPostScroll(
                        consumed: Offset,
                        available: Offset,
                        source: NestedScrollSource
                    ): Offset {
                        val delta = available.y
                        if (settings.isHighSecurityMode) return Offset.Zero

                        val offset = state.offset
                        if (source == NestedScrollSource.UserInput &&
                            delta > 20f &&
                            !screenHeightPx.isNaN() &&
                            !offset.isNaN() &&
                            offset >= (screenHeightPx - 1f) &&
                            !isSearchFocused
                        ) {
                            isSearchFocused = true
                            scope.launch { state.animateTo(DrawerState.Expanded, snapAnimationSpec) }
                            return Offset(0f, delta)
                        }

                        return if (delta > 0) {
                            state.dispatchRawDelta(delta).toOffset()
                        } else {
                            Offset.Zero
                        }
                    }

                    override suspend fun onPostFling(consumed: Velocity, available: Velocity): Velocity {
                        if (settings.isHighSecurityMode) return Velocity.Zero
                        val currentOffset = currentOffsetOr(state, screenHeightPx)
                        if (currentOffset < screenHeightPx - 1f) {
                            val target = when {
                                available.y > velocityThresholdPx -> DrawerState.Collapsed
                                available.y < -velocityThresholdPx -> DrawerState.Expanded
                                currentOffset > screenHeightPx * 0.4f -> DrawerState.Collapsed
                                else -> DrawerState.Expanded
                            }
                            state.animateTo(target, snapAnimationSpec)
                        }
                        return super.onPostFling(consumed, available)
                    }
                }
            }

            val isDrawerExpanded by remember {
                derivedStateOf { state.currentValue == DrawerState.Expanded }
            }

            BackHandler(enabled = isDrawerExpanded) {
                scope.launch {
                    isSearchFocused = false
                    state.animateTo(DrawerState.Collapsed, snapAnimationSpec)
                }
            }

            LaunchedEffect(isDrawerExpanded) {
                if (!isDrawerExpanded) {
                    isSearchFocused = false
                    viewModel.onSearchQueryChanged("")
                }
            }

            val rootDragTracker = remember(dragController, state, settings.isHighSecurityMode) {
                object : DragAndDropTarget {
                    override fun onEnded(event: DragAndDropEvent) {
                        dragController.onDragEnded(event.toAndroidDragEvent().result)
                    }

                    override fun onDrop(event: DragAndDropEvent): Boolean {
                        if (settings.isHighSecurityMode) return false
                        if (state.targetValue != DrawerState.Collapsed) return false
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
                                if (payload is DragPayload.HomeWidget) {
                                    val wCols = LauncherViewModel.WIDGET_COLUMNS
                                    val wRows = LauncherViewModel.WIDGET_ROWS
                                    val wCol = (localGrid.x / (gridCoords.size.width.toFloat() / wCols))
                                        .toInt().coerceIn(0, wCols - 1)
                                    val wRow = (localGrid.y / (gridCoords.size.height.toFloat() / wRows))
                                        .toInt().coerceIn(0, wRows - 1)
                                    viewModel.moveWidget(payload.widgetId, wCol, wRow)
                                    return true
                                }
                                val columns = LauncherViewModel.HOME_COLUMNS
                                val rows = LauncherViewModel.HOME_ROWS
                                val col = (localGrid.x / (gridCoords.size.width.toFloat() / columns))
                                    .toInt().coerceIn(0, columns - 1)
                                val row = (localGrid.y / (gridCoords.size.height.toFloat() / rows))
                                    .toInt().coerceIn(0, rows - 1)
                                when (payload) {
                                    is DragPayload.HomeFolder -> viewModel.moveFolder(payload.folderId, IntOffset(col, row))
                                    is DragPayload.FolderApp -> viewModel.moveAppOutOfFolder(payload.folderId, payload.appId, IntOffset(col, row))
                                    else -> viewModel.pinApp(payload.appId, IntOffset(col, row))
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
                    .pointerInput(dragController) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                if (event.type == PointerEventType.Press && dragController.activeInstanceKey == null) {
                                    val pos = event.changes.firstOrNull()?.position
                                    if (pos != null) {
                                        dragController.recordTouchDown(pos.x, pos.y)
                                    }
                                }
                            }
                        }
                    }
                    .dragAndDropTarget(
                        shouldStartDragAndDrop = { !settings.isHighSecurityMode },
                        target = rootDragTracker
                    )
                    .anchoredDraggable(
                        state = state,
                        orientation = Orientation.Vertical,
                        enabled = !settings.isHighSecurityMode,
                        flingBehavior = flingBehavior
                    )
                    .nestedScroll(nestedScrollConnection)
            ) {
                HomeScreen(
                    viewModel = viewModel,
                    onLongPressBackground = onOpenSettings,
                    modifier = Modifier.graphicsLayer {
                        val o = currentOffsetOr(state, screenHeightPx)
                        val progress = if (screenHeightPx > 0f) {
                            ((screenHeightPx - o) / screenHeightPx).coerceIn(0f, 1f)
                        } else 0f
                        val scale = lerp(1f, 0.92f, progress)
                        scaleX = scale
                        scaleY = scale
                    }
                )

                // Scrim drawn directly in draw phase without triggering recomposition
                Box(
                    Modifier
                        .fillMaxSize()
                        .drawBehind {
                            val o = currentOffsetOr(state, screenHeightPx)
                            val progress = if (screenHeightPx > 0f) {
                                ((screenHeightPx - o) / screenHeightPx).coerceIn(0f, 1f)
                            } else 0f
                            if (progress > 0f) {
                                drawRect(Color.Black.copy(alpha = lerp(0f, 0.6f, progress)))
                            }
                        }
                )

                if (!settings.isHighSecurityMode) {
                    AppDrawer(
                        viewModel = viewModel,
                        isExpanded = isDrawerExpanded,
                        isSearchFocused = isSearchFocused,
                        onAppClick = {
                            scope.launch {
                                isSearchFocused = false
                                state.animateTo(DrawerState.Collapsed, snapAnimationSpec)
                            }
                        },
                        onOpenSettings = onOpenSettings,
                        onDragToHome = {
                            scope.launch {
                                isSearchFocused = false
                                state.animateTo(DrawerState.Collapsed, snapAnimationSpec)
                            }
                        },
                        modifier = Modifier.offset {
                            IntOffset(0, currentOffsetOr(state, screenHeightPx).roundToInt())
                        }
                    )
                }
            }
        }
    }
}

private fun currentOffsetOr(state: AnchoredDraggableState<DrawerState>, fallback: Float): Float {
    val offset = state.offset
    return if (offset.isNaN()) fallback else offset
}

fun Float.toOffset() = Offset(0f, this)
