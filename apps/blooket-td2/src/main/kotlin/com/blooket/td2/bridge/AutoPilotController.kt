package com.blooket.td2.bridge

import android.os.SystemClock
import android.view.MotionEvent
import android.webkit.WebView
import com.blooket.td2.data.AgentDecision
import com.blooket.td2.data.BlooketConstants
import com.blooket.td2.data.BoardStateTracker
import com.blooket.td2.data.CanvasBounds
import com.blooket.td2.data.GridProjection
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

class AutoPilotController(
    private val scope: CoroutineScope,
    private val webViewProvider: () -> WebView?,
    private val board: BoardStateTracker
) {

    @Volatile
    private var isExecutingAction = false

    @Volatile
    private var lastActionTime = 0L

    @Volatile
    var lastAutoBoardMutationTime = 0L
        private set

    fun onQuestionDetected() {
        val wv = webViewProvider() ?: return
        scope.launch(Dispatchers.Main) {
            wv.evaluateJavascript(JsScripts.answerQuestionJs(), null)
        }
    }

    fun executeDecision(decision: AgentDecision, bounds: CanvasBounds?) {
        val now = System.currentTimeMillis()
        if (isExecutingAction || (now - lastActionTime < 550L)) return
        val wv = webViewProvider() ?: return

        when (decision) {
            is AgentDecision.Place -> {
                if (!decision.isAffordable) return
                isExecutingAction = true
                scope.launch {
                    try {
                        // 1. Open shop (if mobile drawer closed) and select the target Blook
                        val selected = evaluateJsBool(wv, JsScripts.selectBlookInShopJs(decision.blookName))
                        if (!selected) return@launch
                        delay(160)

                        // 2. If mobile modal appeared, click "Buy" to enter placement mode
                        val enteredMobilePlacement = evaluateJsBool(wv, JsScripts.clickMobileEnterPlacementJs())
                        if (enteredMobilePlacement) {
                            delay(140)
                        }

                        // 3. Tap the exact tile coordinates on the Phaser grid
                        tapGridTile(wv, decision.row, decision.col, bounds)
                        delay(160)

                        // 4. Confirm purchase in mobile top placement bar if present
                        val confirmedMobile = evaluateJsBool(wv, JsScripts.confirmMobilePlacementBuyJs())
                        if (confirmedMobile || !enteredMobilePlacement) {
                            board.placeTower(decision.blookName, decision.row, decision.col, decision.targetingMode)
                            lastAutoBoardMutationTime = System.currentTimeMillis()
                        }
                    } finally {
                        lastActionTime = System.currentTimeMillis()
                        isExecutingAction = false
                    }
                }
            }

            is AgentDecision.Upgrade -> {
                if (!decision.isAffordable) return
                isExecutingAction = true
                scope.launch {
                    try {
                        // 1. Tap tower on canvas
                        tapGridTile(wv, decision.row, decision.col, bounds)
                        delay(200)

                        // 2. Click upgrade button (#upgradeButton or mobile upgradeContainer)
                        val upgraded = evaluateJsBool(wv, JsScripts.clickUpgradeJs())
                        delay(100)
                        evaluateJsBool(wv, JsScripts.closeMobileModalJs())

                        if (upgraded) {
                            board.upgradeTowerAt(decision.row, decision.col)
                            lastAutoBoardMutationTime = System.currentTimeMillis()
                        }
                    } finally {
                        lastActionTime = System.currentTimeMillis()
                        isExecutingAction = false
                    }
                }
            }

            is AgentDecision.ChangeTarget -> {
                isExecutingAction = true
                scope.launch {
                    try {
                        tapGridTile(wv, decision.row, decision.col, bounds)
                        delay(180)
                        val modeName = BlooketConstants.TARGET_MODE_NAMES.getOrElse(decision.newTargetMode) { "First" }
                        val changed = evaluateJsBool(wv, JsScripts.clickTargetModeJs(modeName))
                        delay(100)
                        evaluateJsBool(wv, JsScripts.closeMobileModalJs())
                        if (changed) {
                            board.setTargetingModeAt(decision.row, decision.col, decision.newTargetMode)
                            lastAutoBoardMutationTime = System.currentTimeMillis()
                        }
                    } finally {
                        lastActionTime = System.currentTimeMillis()
                        isExecutingAction = false
                    }
                }
            }

            is AgentDecision.Sell -> {
                isExecutingAction = true
                scope.launch {
                    try {
                        tapGridTile(wv, decision.row, decision.col, bounds)
                        delay(180)
                        val sold = evaluateJsBool(wv, JsScripts.clickSellJs())
                        delay(100)
                        evaluateJsBool(wv, JsScripts.closeMobileModalJs())
                        if (sold) {
                            board.sellTowerAt(decision.row, decision.col)
                            lastAutoBoardMutationTime = System.currentTimeMillis()
                        }
                    } finally {
                        lastActionTime = System.currentTimeMillis()
                        isExecutingAction = false
                    }
                }
            }

            is AgentDecision.Pass -> {
                isExecutingAction = true
                scope.launch {
                    try {
                        evaluateJsBool(wv, JsScripts.clickNextRoundJs())
                    } finally {
                        lastActionTime = System.currentTimeMillis()
                        isExecutingAction = false
                    }
                }
            }
        }
    }

    private suspend fun tapGridTile(wv: WebView, row: Int, col: Int, bounds: CanvasBounds?) {
        withContext(Dispatchers.Main) {
            val coords = mapGridToScreenCoords(row, col, bounds, wv)
            if (coords != null) {
                dispatchTap(wv, coords.first, coords.second)
            } else {
                wv.evaluateJavascript(JsScripts.dispatchTileClickJs(row, col), null)
            }
        }
    }

    private suspend fun evaluateJsBool(wv: WebView, script: String): Boolean =
        withContext(Dispatchers.Main) {
            suspendCancellableCoroutine { cont ->
                wv.evaluateJavascript(script) { value ->
                    if (cont.isActive) {
                        cont.resume(value == "true")
                    }
                }
            }
        }

    internal fun mapGridToScreenCoords(
        row: Int,
        col: Int,
        bounds: CanvasBounds?,
        wv: WebView
    ): Pair<Float, Float>? {
        if (bounds != null && bounds.width > 0f && bounds.height > 0f) {
            return GridProjection.tileCenterScreenPx(row, col, bounds)
        }
        val dpr = wv.resources.displayMetrics.density.coerceAtLeast(1f)
        val viewW = wv.width.toFloat()
        val viewH = wv.height.toFloat()
        if (viewW <= 0f || viewH <= 0f) return null
        val cssRect = GridProjection.computeGridBoundsCss(viewW / dpr, viewH / dpr)
        val fallbackBounds = CanvasBounds(
            left = cssRect.left,
            top = cssRect.top,
            width = cssRect.width,
            height = cssRect.height,
            devicePixelRatio = dpr
        )
        return GridProjection.tileCenterScreenPx(row, col, fallbackBounds)
    }

    private fun dispatchTap(view: WebView, x: Float, y: Float) {
        val downTime = SystemClock.uptimeMillis()
        val downEvent = MotionEvent.obtain(downTime, downTime, MotionEvent.ACTION_DOWN, x, y, 0)
        val upEvent = MotionEvent.obtain(downTime, downTime + 45, MotionEvent.ACTION_UP, x, y, 0)
        view.dispatchTouchEvent(downEvent)
        view.dispatchTouchEvent(upEvent)
        downEvent.recycle()
        upEvent.recycle()
    }
}
