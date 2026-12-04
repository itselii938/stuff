package com.yilai.stuff.core

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

enum class StuffQuickSliderStyle {
    VERTICAL,
    HORIZONTAL
}

data class StuffQuickPanelConfig(
    val enabledTiles: List<String> = DEFAULT_TILES,
    val sliderStyle: StuffQuickSliderStyle = StuffQuickSliderStyle.VERTICAL,
    val showBrightnessSlider: Boolean = true,
    val showVolumeSlider: Boolean = true,
    val showCompassLevel: Boolean = true,
    val showNowPlaying: Boolean = true
) {
    companion object {
        val DEFAULT_TILES = listOf(
            "wifi",
            "mobile_data",
            "bluetooth",
            "hotspot",
            "torch",
            "qr_scanner",
            "auto_rotate",
            "dnd"
        )
        val ALL_TILES = DEFAULT_TILES

        private const val PREFS = "stuff_quick_panel_prefs"
        private const val KEY_JSON = "config_json"

        fun load(context: Context): StuffQuickPanelConfig {
            val raw = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_JSON, null)
                ?: return StuffQuickPanelConfig()
            return runCatching {
                val obj = JSONObject(raw)
                val arr = obj.optJSONArray("enabledTiles")
                val tiles = if (arr != null) {
                    buildList {
                        for (i in 0 until arr.length()) {
                            val s = arr.optString(i)
                            if (s in ALL_TILES) add(s)
                        }
                    }
                } else DEFAULT_TILES
                val style = runCatching {
                    StuffQuickSliderStyle.valueOf(obj.optString("sliderStyle", StuffQuickSliderStyle.VERTICAL.name))
                }.getOrDefault(StuffQuickSliderStyle.VERTICAL)
                StuffQuickPanelConfig(
                    enabledTiles = tiles,
                    sliderStyle = style,
                    showBrightnessSlider = obj.optBoolean("showBrightnessSlider", true),
                    showVolumeSlider = obj.optBoolean("showVolumeSlider", true),
                    showCompassLevel = obj.optBoolean("showCompassLevel", true),
                    showNowPlaying = obj.optBoolean("showNowPlaying", true)
                )
            }.getOrDefault(StuffQuickPanelConfig())
        }

        fun save(context: Context, config: StuffQuickPanelConfig) {
            val obj = JSONObject().apply {
                val arr = JSONArray()
                config.enabledTiles.forEach { arr.put(it) }
                put("enabledTiles", arr)
                put("sliderStyle", config.sliderStyle.name)
                put("showBrightnessSlider", config.showBrightnessSlider)
                put("showVolumeSlider", config.showVolumeSlider)
                put("showCompassLevel", config.showCompassLevel)
                put("showNowPlaying", config.showNowPlaying)
            }
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_JSON, obj.toString())
                .apply()
        }
    }
}
