package com.eli.launcher.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.layout.LayoutCoordinates
import kotlin.math.hypot

sealed interface DragPayload {
    val appId: String

    data class HomeApp(override val appId: String) : DragPayload
    data class HomeFolder(val folderId: String) : DragPayload {
        override val appId: String get() = folderId
    }
    data class FolderApp(val folderId: String, override val appId: String) : DragPayload
    data class HomeWidget(val widgetId: String) : DragPayload {
        override val appId: String get() = widgetId
    }
    data class DrawerApp(
        override val appId: String,
        val fromPage: Int,
        val fromIndex: Int
    ) : DragPayload

    fun toClipText(): String = when (this) {
        is HomeApp -> "home:$appId"
        is HomeFolder -> "folder:$folderId"
        is FolderApp -> "folderapp:$folderId:$appId"
        is HomeWidget -> "widget:$widgetId"
        is DrawerApp -> "reorder:$fromPage:$fromIndex:$appId"
    }

    companion object {
        fun fromClipText(text: String?): DragPayload? {
            if (text.isNullOrBlank()) return null
            return when {
                text.startsWith("home:") -> {
                    val id = text.removePrefix("home:")
                    if (id.isNotBlank()) HomeApp(id) else null
                }
                text.startsWith("widget:") -> {
                    val id = text.removePrefix("widget:")
                    if (id.isNotBlank()) HomeWidget(id) else null
                }
                text.startsWith("folderapp:") -> {
                    val parts = text.split(":", limit = 3)
                    if (parts.size == 3 && parts[1].isNotBlank() && parts[2].isNotBlank()) {
                        FolderApp(parts[1], parts[2])
                    } else null
                }
                text.startsWith("folder:") -> {
                    val id = text.removePrefix("folder:")
                    if (id.isNotBlank()) HomeFolder(id) else null
                }
                text.startsWith("reorder:") -> {
                    val parts = text.split(":", limit = 4)
                    if (parts.size == 4) {
                        val page = parts[1].toIntOrNull()
                        val index = parts[2].toIntOrNull()
                        val id = parts[3]
                        if (page != null && index != null && id.isNotBlank()) {
                            DrawerApp(id, page, index)
                        } else null
                    } else null
                }
                else -> HomeApp(text)
            }
        }
    }
}

@Stable
class DragController(private val touchSlopPx: Float) {
    var activeInstanceKey by mutableStateOf<String?>(null)
        private set

    var activePayload by mutableStateOf<DragPayload?>(null)
        private set

    var menuInstanceKey by mutableStateOf<String?>(null)
        private set

    var hasMovedBeyondSlop by mutableStateOf(false)
        private set

    var homeGridCoordinates: LayoutCoordinates? = null
    var dockCoordinates: LayoutCoordinates? = null
    var currentHomePage by mutableStateOf(0)

    // Folder-merge dwell tracking. Dropping an app onto an occupied cell only merges
    // into a folder once the pointer has rested over that cell for a moment; a quick
    // drop is treated as a plain reorder instead so reordering never spawns folders.
    private var hoverCellId: String? = null
    private var hoverStartMs: Long = 0L

    fun onDragHoverCell(cellId: String?, occupied: Boolean) {
        if (cellId == null || !occupied) {
            hoverCellId = null
            return
        }
        if (hoverCellId != cellId) {
            hoverCellId = cellId
            hoverStartMs = System.currentTimeMillis()
        }
    }

    fun hoverElapsedMs(): Long =
        if (hoverCellId == null) 0L else System.currentTimeMillis() - hoverStartMs

    fun isDwelled(cellId: String, thresholdMs: Long): Boolean =
        hoverCellId == cellId && hoverElapsedMs() >= thresholdMs

    private var lastTouchDownOffset: Offset? = null
    private var initialPointerOffset: Offset? = null

    fun recordTouchDown(x: Float, y: Float) {
        lastTouchDownOffset = Offset(x, y)
    }

    fun onDragInitiated(instanceKey: String, payload: DragPayload) {
        menuInstanceKey = null
        activeInstanceKey = instanceKey
        activePayload = payload
        hasMovedBeyondSlop = false
        initialPointerOffset = lastTouchDownOffset
        hoverCellId = null
    }

    fun onDragMoved(x: Float, y: Float) {
        val current = Offset(x, y)
        val start = initialPointerOffset
        if (start == null) {
            initialPointerOffset = current
            return
        }
        if (!hasMovedBeyondSlop && hypot(current.x - start.x, current.y - start.y) > touchSlopPx) {
            hasMovedBeyondSlop = true
        }
    }

    fun onDragEnded(dropped: Boolean) {
        val instanceKey = activeInstanceKey
        val moved = hasMovedBeyondSlop
        activeInstanceKey = null
        activePayload = null
        initialPointerOffset = null
        lastTouchDownOffset = null
        hasMovedBeyondSlop = false

        if (!moved && !dropped && instanceKey != null) {
            menuInstanceKey = instanceKey
        }
    }

    fun openMenu(instanceKey: String) {
        menuInstanceKey = instanceKey
    }

    fun dismissMenu() {
        menuInstanceKey = null
    }
}

/**
 * Wraps a [DragAndDropTarget] so pointer coordinates in child drop targets update [dragController]
 * before `onEntered`, `onMoved`, or `onDrop` inspect [DragController.hasMovedBeyondSlop].
 */
fun DragAndDropTarget.withDragTracking(dragController: DragController?): DragAndDropTarget {
    if (dragController == null) return this
    val delegate = this
    return object : DragAndDropTarget {
        override fun onStarted(event: DragAndDropEvent) {
            delegate.onStarted(event)
        }

        override fun onEntered(event: DragAndDropEvent) {
            val androidEvent = event.toAndroidDragEvent()
            dragController.onDragMoved(androidEvent.x, androidEvent.y)
            delegate.onEntered(event)
        }

        override fun onMoved(event: DragAndDropEvent) {
            val androidEvent = event.toAndroidDragEvent()
            dragController.onDragMoved(androidEvent.x, androidEvent.y)
            delegate.onMoved(event)
        }

        override fun onExited(event: DragAndDropEvent) {
            delegate.onExited(event)
        }

        override fun onChanged(event: DragAndDropEvent) {
            delegate.onChanged(event)
        }

        override fun onEnded(event: DragAndDropEvent) {
            delegate.onEnded(event)
        }

        override fun onDrop(event: DragAndDropEvent): Boolean {
            val androidEvent = event.toAndroidDragEvent()
            dragController.onDragMoved(androidEvent.x, androidEvent.y)
            return delegate.onDrop(event)
        }
    }
}

val LocalDragController = compositionLocalOf<DragController?> { null }

@Composable
fun rememberDragController(touchSlopPx: Float): DragController {
    return remember(touchSlopPx) { DragController(touchSlopPx) }
}
