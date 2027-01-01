package com.eli.notes.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.eli.notes.data.DrawingStroke
import com.eli.notes.data.DrawingTool
import com.eli.notes.data.StrokePoint
import com.eli.notes.domain.DrawingLogic
import java.util.UUID

enum class MarkupTool { PEN, HIGHLIGHTER, ERASER }

enum class MarkupWidthPreset(val label: String, val widthDp: Float) {
    FINE("Fine", 2.5f),
    MEDIUM("Medium", 5f),
    THICK("Thick", 10f)
}

object MarkupPalette {
    val swatches: List<Long> = listOf(
        0xFF17181A,
        0xFF1A3FAE,
        0xFF1E5B41,
        0xFFC24E2F,
        0xFF7C2D3A,
        0xFF9A6B1F
    )
}

@Composable
fun NoteMarkupCanvas(
    strokes: List<DrawingStroke>,
    activeStroke: DrawingStroke?,
    isDrawMode: Boolean,
    activeTool: MarkupTool,
    brushColorArgb: Long,
    brushWidthDp: Float,
    onActiveStrokeChange: (DrawingStroke?) -> Unit,
    onCommitStroke: (DrawingStroke) -> Unit,
    onEraseAt: (xDp: Float, yDp: Float, canvasWidthDp: Float) -> Unit,
    onFinishEraseGesture: () -> Unit,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    val currentTool by rememberUpdatedState(activeTool)
    val currentColor by rememberUpdatedState(brushColorArgb)
    val currentWidth by rememberUpdatedState(brushWidthDp)
    val currentOnActiveChange by rememberUpdatedState(onActiveStrokeChange)
    val currentOnCommit by rememberUpdatedState(onCommitStroke)
    val currentOnErase by rememberUpdatedState(onEraseAt)
    val currentOnFinishErase by rememberUpdatedState(onFinishEraseGesture)

    val gestureModifier = if (isDrawMode) {
        Modifier.pointerInput(isDrawMode) {
            awaitEachGesture {
                val down = awaitFirstDown(requireUnconsumed = false)
                down.consume()
                val widthPx = size.width.toFloat().coerceAtLeast(1f)
                val widthDp = widthPx / density

                if (currentTool == MarkupTool.ERASER) {
                    try {
                        currentOnErase(down.position.x / density, down.position.y / density, widthDp)
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            currentOnErase(change.position.x / density, change.position.y / density, widthDp)
                        }
                    } finally {
                        currentOnFinishErase()
                    }
                } else {
                    val tool = if (currentTool == MarkupTool.HIGHLIGHTER) {
                        DrawingTool.HIGHLIGHTER
                    } else {
                        DrawingTool.PEN
                    }
                    val effectiveWidth = if (tool == DrawingTool.HIGHLIGHTER) {
                        (currentWidth * 2.4f).coerceAtLeast(10f)
                    } else {
                        currentWidth
                    }
                    val points = mutableListOf(
                        DrawingLogic.normalizePoint(down.position.x, down.position.y, widthPx, density)
                    )
                    var draft = DrawingStroke(
                        id = UUID.randomUUID().toString(),
                        tool = tool,
                        colorArgb = currentColor,
                        widthDp = effectiveWidth,
                        points = points.toList()
                    )
                    currentOnActiveChange(draft)

                    try {
                        while (true) {
                            val event = awaitPointerEvent()
                            val change = event.changes.firstOrNull { it.id == down.id } ?: break
                            if (!change.pressed) {
                                change.consume()
                                break
                            }
                            change.consume()
                            val nextPt = DrawingLogic.normalizePoint(
                                change.position.x,
                                change.position.y,
                                widthPx,
                                density
                            )
                            val prevPt = points.last()
                            val dx = (nextPt.x - prevPt.x) * widthPx
                            val dy = (nextPt.y - prevPt.y) * density
                            if (dx * dx + dy * dy >= 4f) {
                                points.add(nextPt)
                                draft = draft.copy(points = points.toList())
                                currentOnActiveChange(draft)
                            }
                        }
                    } finally {
                        currentOnActiveChange(null)
                        currentOnCommit(draft)
                    }
                }
            }
        }
    } else {
        Modifier
    }

    Canvas(
        modifier = modifier
            .then(gestureModifier)
            .testTag("note_markup_canvas")
    ) {
        strokes.forEach { stroke ->
            drawMarkupStroke(stroke, density)
        }
        if (activeStroke != null) {
            drawMarkupStroke(activeStroke, density)
        }
    }
}

@Composable
fun ReadOnlyMarkupOverlay(
    strokes: List<DrawingStroke>,
    modifier: Modifier = Modifier
) {
    val density = LocalDensity.current.density
    Canvas(modifier = modifier.testTag("note_markup_readonly")) {
        strokes.forEach { stroke ->
            drawMarkupStroke(stroke, density)
        }
    }
}

private fun DrawScope.drawMarkupStroke(stroke: DrawingStroke, density: Float) {
    val pts = stroke.points
    if (pts.isEmpty()) return
    val baseColor = Color(stroke.colorArgb.toInt())
    val alpha = if (stroke.tool == DrawingTool.HIGHLIGHTER) 0.35f else 1f
    val color = baseColor.copy(alpha = alpha)
    val strokePx = stroke.widthDp.dp.toPx()

    if (pts.size == 1) {
        val cx = DrawingLogic.denormalizeX(pts[0].x, size.width)
        val cy = DrawingLogic.denormalizeY(pts[0].y, density)
        drawCircle(
            color = color,
            radius = strokePx * 0.5f,
            center = androidx.compose.ui.geometry.Offset(cx, cy)
        )
        return
    }

    val path = Path().apply {
        var prevX = DrawingLogic.denormalizeX(pts[0].x, size.width)
        var prevY = DrawingLogic.denormalizeY(pts[0].y, density)
        moveTo(prevX, prevY)
        for (i in 1 until pts.size) {
            val curX = DrawingLogic.denormalizeX(pts[i].x, size.width)
            val curY = DrawingLogic.denormalizeY(pts[i].y, density)
            val midX = (prevX + curX) * 0.5f
            val midY = (prevY + curY) * 0.5f
            quadraticTo(prevX, prevY, midX, midY)
            prevX = curX
            prevY = curY
        }
        lineTo(prevX, prevY)
    }

    drawPath(
        path = path,
        color = color,
        style = Stroke(
            width = strokePx,
            cap = StrokeCap.Round,
            join = StrokeJoin.Round
        )
    )
}
