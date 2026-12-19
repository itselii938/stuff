package com.eli.notes.domain

import com.eli.notes.data.DrawingStroke
import com.eli.notes.data.StrokePoint
import kotlin.math.sqrt

/**
 * Pure JVM markup drawing math: normalized stroke coordinates, segment-distance erasing, and undo/redo.
 */
object DrawingLogic {

    data class StrokeHistoryState(
        val strokes: List<DrawingStroke> = emptyList(),
        val undoStack: List<List<DrawingStroke>> = emptyList(),
        val redoStack: List<List<DrawingStroke>> = emptyList()
    ) {
        val canUndo: Boolean get() = undoStack.isNotEmpty()
        val canRedo: Boolean get() = redoStack.isNotEmpty()
    }

    fun normalizePoint(
        xPx: Float,
        yPx: Float,
        canvasWidthPx: Float,
        density: Float
    ): StrokePoint {
        val safeW = canvasWidthPx.coerceAtLeast(1f)
        val safeDensity = density.coerceAtLeast(0.5f)
        return StrokePoint(
            x = (xPx / safeW).coerceIn(0f, 1f),
            y = (yPx / safeDensity).coerceAtLeast(0f)
        )
    }

    fun denormalizeX(normalizedX: Float, canvasWidthPx: Float): Float =
        normalizedX.coerceIn(0f, 1f) * canvasWidthPx.coerceAtLeast(1f)

    fun denormalizeY(yDp: Float, density: Float): Float =
        yDp * density.coerceAtLeast(0.5f)

    fun pushSnapshot(
        state: StrokeHistoryState,
        nextStrokes: List<DrawingStroke>
    ): StrokeHistoryState {
        if (nextStrokes == state.strokes) return state
        return StrokeHistoryState(
            strokes = nextStrokes,
            undoStack = (state.undoStack + listOf(state.strokes)).takeLast(40),
            redoStack = emptyList()
        )
    }

    fun undo(state: StrokeHistoryState): StrokeHistoryState {
        if (state.undoStack.isEmpty()) return state
        val previous = state.undoStack.last()
        return StrokeHistoryState(
            strokes = previous,
            undoStack = state.undoStack.dropLast(1),
            redoStack = (state.redoStack + listOf(state.strokes)).takeLast(40)
        )
    }

    fun redo(state: StrokeHistoryState): StrokeHistoryState {
        if (state.redoStack.isEmpty()) return state
        val restored = state.redoStack.last()
        return StrokeHistoryState(
            strokes = restored,
            undoStack = (state.undoStack + listOf(state.strokes)).takeLast(40),
            redoStack = state.redoStack.dropLast(1)
        )
    }

    fun clear(state: StrokeHistoryState): StrokeHistoryState {
        if (state.strokes.isEmpty()) return state
        return pushSnapshot(state, emptyList())
    }

    fun eraseStrokesAt(
        strokes: List<DrawingStroke>,
        xDp: Float,
        yDp: Float,
        canvasWidthDp: Float,
        eraserRadiusDp: Float = 16f
    ): List<DrawingStroke> {
        if (strokes.isEmpty()) return strokes
        val safeW = canvasWidthDp.coerceAtLeast(1f)
        return strokes.filterNot { stroke ->
            strokeHitsPoint(
                stroke = stroke,
                px = xDp,
                py = yDp,
                canvasWidthDp = safeW,
                thresholdDp = eraserRadiusDp + (stroke.widthDp * 0.5f)
            )
        }
    }

    fun strokeHitsPoint(
        stroke: DrawingStroke,
        px: Float,
        py: Float,
        canvasWidthDp: Float,
        thresholdDp: Float
    ): Boolean {
        val pts = stroke.points
        if (pts.isEmpty()) return false
        val thresholdSq = thresholdDp * thresholdDp
        if (pts.size == 1) {
            val ax = pts[0].x * canvasWidthDp
            val ay = pts[0].y
            val dx = px - ax
            val dy = py - ay
            return (dx * dx + dy * dy) <= thresholdSq
        }
        for (i in 0 until pts.lastIndex) {
            val ax = pts[i].x * canvasWidthDp
            val ay = pts[i].y
            val bx = pts[i + 1].x * canvasWidthDp
            val by = pts[i + 1].y
            if (pointToSegmentDistanceSq(px, py, ax, ay, bx, by) <= thresholdSq) {
                return true
            }
        }
        return false
    }

    fun pointToSegmentDistanceSq(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float
    ): Float {
        val abx = bx - ax
        val aby = by - ay
        val lenSq = abx * abx + aby * aby
        if (lenSq <= 1e-6f) {
            val dx = px - ax
            val dy = py - ay
            return dx * dx + dy * dy
        }
        val t = (((px - ax) * abx + (py - ay) * aby) / lenSq).coerceIn(0f, 1f)
        val cx = ax + t * abx
        val cy = ay + t * aby
        val dx = px - cx
        val dy = py - cy
        return dx * dx + dy * dy
    }

    fun pointToSegmentDistance(
        px: Float,
        py: Float,
        ax: Float,
        ay: Float,
        bx: Float,
        by: Float
    ): Float = sqrt(pointToSegmentDistanceSq(px, py, ax, ay, bx, by))
}
