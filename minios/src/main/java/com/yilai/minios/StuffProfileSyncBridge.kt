package com.yilai.minios

import android.content.Context
import android.graphics.Bitmap
import com.yilai.minios.data.IconShape
import com.yilai.minios.data.SettingsRepository
import com.google.zxing.BarcodeFormat
import com.google.zxing.EncodeHintType
import com.google.zxing.qrcode.QRCodeWriter
import com.yilai.stuff.core.StuffProfileSync
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject

/**
 * Bridges launcher-owned appearance settings (icon shape, wallpaper) into the account profile
 * blob and shared theme codes. Registered once per process from the launcher entry points.
 */
object StuffProfileSyncBridge {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun install(context: Context) {
        if (StuffProfileSync.extrasProvider != null) return
        val app = context.applicationContext
        val repo = SettingsRepository(app)
        StuffProfileSync.extrasProvider = {
            val settings = runBlocking { repo.settingsFlow.first() }
            val hub = com.yilai.stuff.core.StuffHubPrefs.stateFlow.value
            JSONObject().apply {
                put("iconShape", settings.iconShape.name)
                put("wallpaperUri", settings.wallpaperUri ?: JSONObject.NULL)
                put("useParticlesWallpaper", settings.useParticlesWallpaper)
                put("pathLightX", hub.pathLightX)
                put("pathLightY", hub.pathLightY)
                put("pathLightZ", hub.pathLightZ)
            }
        }
        StuffProfileSync.extrasApplier = { json ->
            runBlocking(Dispatchers.IO) {
                if (json.has("iconShape")) {
                    runCatching { IconShape.valueOf(json.optString("iconShape")) }.getOrNull()
                        ?.let { repo.updateIconShape(it) }
                }
                if (json.has("wallpaperUri")) {
                    val value = json.opt("wallpaperUri")
                    repo.updateWallpaperUri(
                        if (value == null || value == JSONObject.NULL) null else value.toString()
                    )
                }
                if (json.has("useParticlesWallpaper")) {
                    repo.setUseParticlesWallpaper(json.optBoolean("useParticlesWallpaper"))
                }
                if (json.has("pathLightX")) {
                    val hubNow = com.yilai.stuff.core.StuffHubPrefs.stateFlow.value
                    com.yilai.stuff.core.StuffHubPrefs.setPathLight(
                        app,
                        json.optDouble("pathLightX", hubNow.pathLightX.toDouble()).toFloat(),
                        json.optDouble("pathLightY", hubNow.pathLightY.toDouble()).toFloat(),
                        json.optDouble("pathLightZ", hubNow.pathLightZ.toDouble()).toFloat(),
                        skipSync = true,
                    )
                }
            }
        }
    }
}

/** QR bitmap for a shared theme code, or null when encoding fails. */
fun stuffThemeQrBitmap(content: String, size: Int = 512): Bitmap? = runCatching {
    val hints = mapOf(EncodeHintType.MARGIN to 1, EncodeHintType.CHARACTER_SET to "UTF-8")
    val matrix = QRCodeWriter().encode(content, BarcodeFormat.QR_CODE, size, size, hints)
    val bitmap = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
    for (x in 0 until size) {
        for (y in 0 until size) {
            bitmap.setPixel(x, y, if (matrix[x, y]) android.graphics.Color.BLACK else android.graphics.Color.WHITE)
        }
    }
    bitmap
}.getOrNull()