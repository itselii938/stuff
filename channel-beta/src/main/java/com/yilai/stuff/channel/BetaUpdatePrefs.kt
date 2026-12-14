package com.yilai.stuff.channel

import android.content.Context
import com.yilai.stuff.core.StuffUrls

/** How often the beta app is allowed to pull its own updates. */
enum class StuffAutoUpdateMode(val label: String) {
    OFF("Off"),
    WIFI_ONLY("Wi-Fi only"),
    ALWAYS("Always")
}

/**
 * Update settings for the beta app only. Stable has no concept of an update server, so this
 * state lives inside the beta module instead of the shared hub state.
 */
object BetaUpdatePrefs {

    /** Where the beta builds and the OTA service live. */
    const val DEFAULT_BASE_URL = "https://ota-wogongzuo.cloud.run"

    private const val FILE = "stuff_beta_updates"
    private const val KEY_BASE_URL = "base_url"
    private const val KEY_MODE = "mode"

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(FILE, Context.MODE_PRIVATE)

    fun baseUrl(context: Context): String {
        val raw = prefs(context).getString(KEY_BASE_URL, null).orEmpty()
        return StuffUrls.normaliseBaseUrl(raw, DEFAULT_BASE_URL)
    }

    fun setBaseUrl(context: Context, url: String) {
        prefs(context).edit()
            .putString(KEY_BASE_URL, StuffUrls.normaliseBaseUrl(url, DEFAULT_BASE_URL))
            .apply()
    }

    fun mode(context: Context): StuffAutoUpdateMode {
        val raw = prefs(context).getString(KEY_MODE, null)
        return runCatching { StuffAutoUpdateMode.valueOf(raw.orEmpty()) }
            .getOrDefault(StuffAutoUpdateMode.OFF)
    }

    fun setMode(context: Context, mode: StuffAutoUpdateMode) {
        prefs(context).edit().putString(KEY_MODE, mode.name).apply()
    }
}
