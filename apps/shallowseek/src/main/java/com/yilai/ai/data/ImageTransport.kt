package com.yilai.ai.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.net.Uri
import android.util.Base64
import java.io.ByteArrayOutputStream
import java.io.File

/** An image the phone captured for the model, downscaled and ready for the BLE request. */
data class CapturedImage(
    val base64: String,
    val mediaType: String,
    val label: String,
    val width: Int,
    val height: Int,
    val byteCount: Int,
)

/**
 * Prepares captures for transport. Images cross the radio inside the request JSON, so the
 * size cap is a throughput decision as much as a memory one: 120 KB of JPEG is roughly 340
 * BLE packets, about three seconds.
 */
object ImageTransport {
    private const val MAX_EDGE = 1080
    private const val MAX_BYTES = 120_000

    fun fromFile(file: File, label: String): CapturedImage? {
        if (!file.exists() || file.length() == 0L) return null
        val decoded = decodeScaled(file) ?: return null
        val upright = applyExifRotation(decoded, file)
        return encode(upright, label)
    }

    fun fromUri(context: Context, uri: Uri, label: String): CapturedImage? {
        return runCatching {
            val resolver = context.contentResolver
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, bounds)
            }
            if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

            var sample = 1
            while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
            val opts = BitmapFactory.Options().apply { inSampleSize = sample }
            val decoded = resolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, opts)
            } ?: return null

            val rotationDegrees = runCatching {
                resolver.openInputStream(uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                }
            }.getOrNull() ?: 0f

            val upright = if (rotationDegrees != 0f) {
                val matrix = Matrix().apply { postRotate(rotationDegrees) }
                val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, matrix, true)
                if (rotated !== decoded) decoded.recycle()
                rotated
            } else {
                decoded
            }

            encode(upright, label)
        }.getOrNull()
    }

    fun fromBitmap(bitmap: Bitmap, label: String): CapturedImage? = encode(bitmap, label)

    private fun decodeScaled(file: File): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.path, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= MAX_EDGE) sample *= 2
        val opts = BitmapFactory.Options().apply { inSampleSize = sample }
        return BitmapFactory.decodeFile(file.path, opts)
    }

    private fun applyExifRotation(bitmap: Bitmap, file: File): Bitmap {
        val degrees = runCatching {
            when (ExifInterface(file.path).getAttributeInt(
                ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL
            )) {
                ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                else -> 0f
            }
        }.getOrDefault(0f)
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun encode(source: Bitmap, label: String): CapturedImage? {
        var bitmap = source
        repeat(4) {
            val longest = maxOf(bitmap.width, bitmap.height)
            if (longest > MAX_EDGE) {
                val ratio = MAX_EDGE.toFloat() / longest
                bitmap = rescaled(bitmap, ratio)
            }
            for (quality in intArrayOf(80, 70, 60, 50, 40, 30)) {
                val bytes = ByteArrayOutputStream().use { out ->
                    bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
                    out.toByteArray()
                }
                if (bytes.size <= MAX_BYTES) {
                    val image = CapturedImage(
                        base64 = Base64.encodeToString(bytes, Base64.NO_WRAP),
                        mediaType = "image/jpeg",
                        label = label,
                        width = bitmap.width,
                        height = bitmap.height,
                        byteCount = bytes.size,
                    )
                    bitmap.recycle()
                    return image
                }
            }
            // Still too large at the lowest quality: shrink further and try again.
            bitmap = rescaled(bitmap, 0.7f)
        }
        bitmap.recycle()
        return null
    }

    private fun rescaled(bitmap: Bitmap, ratio: Float): Bitmap {
        val scaled = Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
        if (scaled !== bitmap) bitmap.recycle()
        return scaled
    }
}
