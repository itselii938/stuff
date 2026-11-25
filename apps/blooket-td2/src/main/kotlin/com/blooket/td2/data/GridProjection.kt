package com.blooket.td2.data

import kotlin.math.min

/**
 * Exact Blooket Tower Defense 2 (Phaser 3) grid-to-viewport coordinate projection.
 * Mirrors TD2's production camera sizing (`updateCameraZoom`) so overlay highlights
 * and Auto-Pilot tap dispatches align accurately on both mobile (<900px) and desktop layouts.
 */
object GridProjection {

    fun computeGridBoundsCss(
        viewportWidthCss: Float,
        viewportHeightCss: Float,
        canvasLeftCss: Float = 0f,
        canvasTopCss: Float = 0f,
        canvasWidthCss: Float = viewportWidthCss,
        canvasHeightCss: Float = viewportHeightCss,
        cols: Int = BlooketConstants.GRID_COLS,
        rows: Int = BlooketConstants.GRID_ROWS
    ): RectCss {
        if (viewportWidthCss <= 0f || viewportHeightCss <= 0f || cols <= 0 || rows <= 0) {
            return RectCss(canvasLeftCss, canvasTopCss, canvasWidthCss, canvasHeightCss)
        }

        val isMobile = viewportWidthCss < 900f
        var marginCols = 1.5f
        var marginRows = 1.5f
        if (viewportWidthCss > 1250f && viewportHeightCss > 750f && !isMobile) {
            marginCols = 2.5f
            marginRows = 2.5f
        }

        val reservedW = if (isMobile) 0f else 480f
        val reservedH = if (isMobile) 100f else 0f

        val tileCssW = (viewportWidthCss - reservedW) * ((cols - marginCols) / cols) / cols
        val tileCssH = (viewportHeightCss - reservedH) * ((rows - marginRows) / rows) / rows
        val tileCss = min(tileCssW, tileCssH).coerceAtLeast(1f)

        val gridW = cols * tileCss
        val gridH = rows * tileCss
        val gridLeft = canvasLeftCss + (canvasWidthCss - gridW) / 2f
        val gridTop = canvasTopCss + (canvasHeightCss - gridH) / 2f

        return RectCss(left = gridLeft, top = gridTop, width = gridW, height = gridH)
    }

    fun tileCenterScreenPx(
        row: Int,
        col: Int,
        bounds: CanvasBounds,
        cols: Int = BlooketConstants.GRID_COLS,
        rows: Int = BlooketConstants.GRID_ROWS
    ): Pair<Float, Float> {
        val tileW = bounds.width / cols
        val tileH = bounds.height / rows
        val cssX = bounds.left + (col + 0.5f) * tileW
        val cssY = bounds.top + (row + 0.5f) * tileH
        return Pair(cssX * bounds.devicePixelRatio, cssY * bounds.devicePixelRatio)
    }

    data class RectCss(
        val left: Float,
        val top: Float,
        val width: Float,
        val height: Float
    )
}
