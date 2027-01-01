package com.eli.music

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.ConcurrentHashMap

/**
 * Pulls one usable accent colour out of embedded album art. No Palette library, just a
 * coarse histogram that prefers saturated buckets so a grey photo does not wash the UI out.
 */
object TrackArtColors {

    private const val MAX_SAMPLE_SIZE_PX = 64
    private const val NO_COLOR_SENTINEL = 0
    private val cache = ConcurrentHashMap<String, Int>()

    fun cachedArgb(context: Context, uriString: String?): Int? {
        if (uriString.isNullOrBlank()) return null
        val existing = cache[uriString]
        if (existing != null) return existing.takeIf { it != NO_COLOR_SENTINEL }
        return null
    }

    fun resolveAndCacheArgb(context: Context, uriString: String?): Int? {
        if (uriString.isNullOrBlank()) return null
        val existing = cache[uriString]
        if (existing != null) return existing.takeIf { it != NO_COLOR_SENTINEL }
        val argb = runCatching { dominantArgb(context, uriString) }.getOrNull()
        cache[uriString] = argb ?: NO_COLOR_SENTINEL
        return argb
    }

    fun cachedArgbFromBitmap(cacheKey: String, bitmap: Bitmap?): Int? {
        if (bitmap == null || cacheKey.isBlank()) return null
        val existing = cache[cacheKey]
        if (existing != null) return existing.takeIf { it != NO_COLOR_SENTINEL }
        val argb = runCatching { dominantArgbFromBitmap(bitmap) }.getOrNull()
        cache[cacheKey] = argb ?: NO_COLOR_SENTINEL
        return argb
    }

    fun computeInSampleSize(width: Int, height: Int, maxDimPx: Int): Int {
        if (width <= 0 || height <= 0 || maxDimPx <= 0) return 1
        var sample = 1
        while (width / sample > maxDimPx || height / sample > maxDimPx) {
            sample *= 2
        }
        return sample.coerceAtLeast(1)
    }

    fun dominantArgb(context: Context, uriString: String): Int? {
        val uri = Uri.parse(uriString)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
        }
        val opts = BitmapFactory.Options().apply {
            inSampleSize = computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_SAMPLE_SIZE_PX)
        }
        val bitmap = runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            }
        }.getOrNull() ?: return null
        return dominantArgbFromBitmap(bitmap).also {
            bitmap.recycle()
        }
    }

    fun dominantArgbFromBitmap(bitmap: Bitmap): Int? {
        val small = if (bitmap.width > 48 || bitmap.height > 48) {
            Bitmap.createScaledBitmap(bitmap, 40, 40, true)
        } else bitmap

        val buckets = HashMap<Int, IntArray>()
        for (y in 0 until small.height) {
            for (x in 0 until small.width) {
                val p = small.getPixel(x, y)
                val a = (p ushr 24) and 0xFF
                if (a < 200) continue
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                val max = maxOf(r, g, b)
                val min = minOf(r, g, b)
                val sat = (max - min).toFloat() / maxOf(max, 1)
                val bright = (r + g + b) / 3
                if (bright > 236 || bright < 18) continue
                val weight = 1 + (sat * 6).toInt()
                val key = ((r / 32) shl 12) or ((g / 32) shl 6) or (b / 32)
                val slot = buckets.getOrPut(key) { intArrayOf(0, 0, 0, 0) }
                slot[0] += r * weight
                slot[1] += g * weight
                slot[2] += b * weight
                slot[3] += weight
            }
        }
        if (buckets.isEmpty()) {
            if (small !== bitmap) small.recycle()
            return null
        }
        val best = buckets.values.maxByOrNull { it[3] }!!
        val argb = (0xFF shl 24) or
            ((best[0] / best[3]).coerceIn(0, 255) shl 16) or
            ((best[1] / best[3]).coerceIn(0, 255) shl 8) or
            (best[2] / best[3]).coerceIn(0, 255)
        if (small !== bitmap) small.recycle()
        return argb
    }
}

@Composable
fun rememberTrackArtColor(uriString: String?): Color? {
    val context = LocalContext.current.applicationContext
    val key = remember(uriString) { uriString }
    val state by produceState<Color?>(initialValue = null, key) {
        value = withContext(Dispatchers.IO) {
            runCatching { TrackArtColors.dominantArgb(context, key ?: "")?.let { Color(it) } }.getOrNull()
        }
    }
    return state
}
