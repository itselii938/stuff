package com.blooket.td2.bridge

import android.webkit.JavascriptInterface
import com.blooket.td2.data.CanvasBounds
import com.blooket.td2.data.LiveGameState
import org.json.JSONObject

class BlooketJsBridge(
    private val onStateReceived: (LiveGameState, Boolean, String) -> Unit,
    private val onMapDifficultyDetected: (String, String) -> Unit
) {

    @JavascriptInterface
    fun onGameStateUpdated(jsonStr: String) {
        try {
            val root = JSONObject(jsonStr)
            val isActive = root.optBoolean("isActive", false)
            val screenPhase = root.optString("screenPhase", "OTHER")
            val round = root.optInt("round", 1)
            val coins = root.optInt("coins", 50)
            val health = root.optInt("health", 100)
            val mapName = root.optString("mapName", "Sunny Meadow")
            val difficulty = root.optString("difficulty", "easy")
            val hasQuestion = root.optBoolean("hasQuestion", false)

            var canvasBounds: CanvasBounds? = null
            if (root.has("canvasBounds") && !root.isNull("canvasBounds")) {
                val cb = root.getJSONObject("canvasBounds")
                canvasBounds = CanvasBounds(
                    left = cb.optDouble("left", 0.0).toFloat(),
                    top = cb.optDouble("top", 0.0).toFloat(),
                    width = cb.optDouble("width", 0.0).toFloat(),
                    height = cb.optDouble("height", 0.0).toFloat(),
                    devicePixelRatio = cb.optDouble("dpr", 1.0).toFloat()
                )
            }

            val state = LiveGameState(
                isActive = isActive,
                screenPhase = screenPhase,
                mapName = mapName,
                difficulty = difficulty,
                round = round,
                coins = coins,
                lives = health,
                canvasBounds = canvasBounds
            )

            onStateReceived(state, hasQuestion, screenPhase)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    @JavascriptInterface
    fun onMapSelected(mapName: String) {
        onMapDifficultyDetected(mapName, "")
    }

    @JavascriptInterface
    fun onDifficultySelected(difficulty: String) {
        onMapDifficultyDetected("", difficulty)
    }

    @JavascriptInterface
    fun onMapDifficultySelected(mapName: String, difficulty: String) {
        onMapDifficultyDetected(mapName, difficulty)
    }
}
