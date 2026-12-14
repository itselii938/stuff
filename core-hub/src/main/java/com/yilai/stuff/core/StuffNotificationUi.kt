package com.yilai.stuff.core

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.drawable.Drawable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * The originating app's real icon: bundled mini-app drawable for Stuff notifications, the
 * installed app's launcher icon for external ones. Falls back to nothing when neither resolves.
 */
@Composable
fun StuffNotificationAppIcon(
    appId: String,
    sourcePackage: String,
    isExternal: Boolean,
    size: Dp = 20.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val specIcon = if (!isExternal && appId.isNotBlank()) MiniAppRegistry.byId(appId)?.iconRes ?: 0 else 0
    // Always rasterise through drawableToBitmap: painterResource only handles VectorDrawable
    // and raster assets, and crashes on adaptive icons (IllegalArgumentException).
    val bitmap = remember(sourcePackage, isExternal, specIcon) {
        val drawable = when {
            specIcon != 0 -> runCatching { context.getDrawable(specIcon) }.getOrNull()
            isExternal && sourcePackage.isNotBlank() ->
                runCatching { context.packageManager.getApplicationIcon(sourcePackage) }.getOrNull()
            else -> null
        }
        drawable?.let { runCatching { drawableToBitmap(it) }.getOrNull() }
    }
    if (bitmap != null) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = null,
            modifier = modifier.size(size).clip(RoundedCornerShape(size / 4))
        )
    }
}

private fun drawableToBitmap(drawable: Drawable): Bitmap {
    // AdaptiveIconDrawable reports -1 intrinsic sizes; fall back to a sane raster size.
    val w = if (drawable.intrinsicWidth > 0) drawable.intrinsicWidth else 256
    val h = if (drawable.intrinsicHeight > 0) drawable.intrinsicHeight else 256
    val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    drawable.setBounds(0, 0, canvas.width, canvas.height)
    drawable.draw(canvas)
    return bitmap
}