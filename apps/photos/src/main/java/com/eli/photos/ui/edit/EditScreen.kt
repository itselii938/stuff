package com.eli.photos.ui.edit

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas as AndroidCanvas
import android.graphics.ColorMatrix as AndroidColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path as AndroidPath
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.RotateLeft
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Crop
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Done
import androidx.compose.material.icons.filled.Flip
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.eli.photos.ui.MediaViewModel
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffRadii
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private enum class EditorTab { ADJUST, CROP, FILTERS, MARKUP }

private enum class CropAspect(val label: String, val ratio: Float?) {
    ORIGINAL("Original", null),
    SQUARE("1:1", 1f),
    FOUR_THREE("4:3", 4f / 3f),
    THREE_FOUR("3:4", 3f / 4f),
    SIXTEEN_NINE("16:9", 16f / 9f),
    NINE_SIXTEEN("9:16", 9f / 16f)
}

private enum class PhotoFilter(val label: String) {
    NONE("Original"),
    VIVID("Vivid"),
    WARM("Warm"),
    COOL("Cool"),
    BW("B&W"),
    NOIR("Noir"),
    FADE("Fade"),
    SEPIA("Sepia"),
    CINEMA("Cinema")
}

private data class DrawStroke(
    val points: List<Offset>, // normalized 0..1 relative to canvas
    val color: Color,
    val widthPx: Float
)

@Composable
fun EditScreen(
    viewModel: MediaViewModel,
    index: Int,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val mediaItems by viewModel.mediaItems.collectAsState()
    val item = mediaItems.getOrNull(index) ?: return

    var activeTab by remember { mutableStateOf(EditorTab.ADJUST) }

    // Adjust controls
    var brightness by remember { mutableFloatStateOf(0f) }   // -100..100
    var contrast by remember { mutableFloatStateOf(1f) }     // 0.5..1.8
    var saturation by remember { mutableFloatStateOf(1f) }   // 0..2
    var warmth by remember { mutableFloatStateOf(0f) }       // -1..1
    var activeAdjustParam by remember { mutableStateOf("Brightness") }

    // Crop & transform
    var rotation by remember { mutableFloatStateOf(0f) }
    var straighten by remember { mutableFloatStateOf(0f) }
    var flipH by remember { mutableStateOf(false) }
    var flipV by remember { mutableStateOf(false) }
    var cropAspect by remember { mutableStateOf(CropAspect.ORIGINAL) }

    // Filter
    var selectedFilter by remember { mutableStateOf(PhotoFilter.NONE) }

    // Markup strokes
    val strokes = remember { mutableStateListOf<DrawStroke>() }
    var currentStrokePoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var brushColor by remember { mutableStateOf(Color(0xFFFF3B30)) }
    var brushWidth by remember { mutableFloatStateOf(10f) }
    var canvasSize by remember { mutableStateOf(IntSize.Zero) }

    var isSaving by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    val combinedColorMatrix = remember(brightness, contrast, saturation, warmth, selectedFilter) {
        buildAndroidColorMatrix(brightness, contrast, saturation, warmth, selectedFilter)
    }

    fun resetAll() {
        brightness = 0f
        contrast = 1f
        saturation = 1f
        warmth = 0f
        rotation = 0f
        straighten = 0f
        flipH = false
        flipV = false
        cropAspect = CropAspect.ORIGINAL
        selectedFilter = PhotoFilter.NONE
        strokes.clear()
        currentStrokePoints = emptyList()
    }

    StuffGlassHost(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
        overlay = {
            // Top Liquid Glass Bar
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StuffGlassIconButton(
                    icon = Icons.Default.Close,
                    contentDescription = "Cancel",
                    onClick = onBack,
                    tint = Color.White,
                    variant = StuffGlassVariant.CLEAR
                )
                Spacer(Modifier.weight(1f))
                StuffGlassIconButton(
                    icon = Icons.Default.Refresh,
                    contentDescription = "Reset all",
                    onClick = ::resetAll,
                    tint = Color.White,
                    variant = StuffGlassVariant.CLEAR
                )
                if (isSaving) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(32.dp),
                        color = Color.White,
                        strokeWidth = 2.5.dp
                    )
                } else {
                    StuffGlassIconButton(
                        icon = Icons.Default.Done,
                        contentDescription = "Save copy",
                        onClick = {
                            isSaving = true
                            val strokesSnapshot = strokes.toList()
                            scope.launch {
                                val edited = withContext(Dispatchers.Default) {
                                    renderEditedBitmap(
                                        context = context,
                                        uri = item.uri,
                                        angle = rotation + straighten,
                                        flipH = flipH,
                                        flipV = flipV,
                                        cropAspect = cropAspect,
                                        colorMatrix = combinedColorMatrix,
                                        strokes = strokesSnapshot
                                    )
                                }
                                if (edited != null) {
                                    viewModel.saveEditedImage(
                                        item = item,
                                        bitmap = edited,
                                        onError = { msg ->
                                            isSaving = false
                                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                        },
                                        onSuccess = {
                                            isSaving = false
                                            Toast.makeText(context, "Saved edited copy", Toast.LENGTH_SHORT).show()
                                            onBack()
                                        }
                                    )
                                } else {
                                    isSaving = false
                                    Toast.makeText(context, "Failed to save image", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        tint = Color(0xFF4ADE80),
                        variant = StuffGlassVariant.REGULAR
                    )
                }
            }

            // Bottom Liquid Glass Tool Dock
            StuffLiquidGlassSurface(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 10.dp),
                shape = StuffRadii.largeShape,
                variant = StuffGlassVariant.REGULAR
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (activeTab) {
                        EditorTab.ADJUST -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                listOf("Brightness", "Contrast", "Saturation", "Warmth").forEach { param ->
                                    FilterChip(
                                        selected = activeAdjustParam == param,
                                        onClick = { activeAdjustParam = param },
                                        label = { Text(param) }
                                    )
                                }
                            }
                            when (activeAdjustParam) {
                                "Brightness" -> {
                                    Text("Brightness ${brightness.roundToInt()}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                    Slider(value = brightness, onValueChange = { brightness = it }, valueRange = -80f..80f)
                                }
                                "Contrast" -> {
                                    Text("Contrast ${(contrast * 100).roundToInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                    Slider(value = contrast, onValueChange = { contrast = it }, valueRange = 0.5f..1.8f)
                                }
                                "Saturation" -> {
                                    Text("Saturation ${(saturation * 100).roundToInt()}%", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                    Slider(value = saturation, onValueChange = { saturation = it }, valueRange = 0f..2f)
                                }
                                "Warmth" -> {
                                    Text("Warmth ${(warmth * 100).roundToInt()}", color = Color.White, style = MaterialTheme.typography.labelMedium)
                                    Slider(value = warmth, onValueChange = { warmth = it }, valueRange = -1f..1f)
                                }
                            }
                        }

                        EditorTab.CROP -> {
                            Text("Straighten ${straighten.roundToInt()}°", color = Color.White, style = MaterialTheme.typography.labelMedium)
                            Slider(value = straighten, onValueChange = { straighten = it }, valueRange = -45f..45f)
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CropAspect.entries.forEach { aspect ->
                                    FilterChip(
                                        selected = cropAspect == aspect,
                                        onClick = { cropAspect = aspect },
                                        label = { Text(aspect.label) }
                                    )
                                }
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly
                            ) {
                                StuffGlassIconButton(
                                    icon = Icons.AutoMirrored.Filled.RotateLeft,
                                    contentDescription = "Rotate left",
                                    onClick = { rotation = (rotation - 90f + 360f) % 360f },
                                    tint = Color.White
                                )
                                StuffGlassIconButton(
                                    icon = Icons.AutoMirrored.Filled.RotateRight,
                                    contentDescription = "Rotate right",
                                    onClick = { rotation = (rotation + 90f) % 360f },
                                    tint = Color.White
                                )
                                StuffGlassIconButton(
                                    icon = Icons.Default.Flip,
                                    contentDescription = "Flip horizontal",
                                    onClick = { flipH = !flipH },
                                    tint = if (flipH) MaterialTheme.colorScheme.primary else Color.White
                                )
                            }
                        }

                        EditorTab.FILTERS -> {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .horizontalScroll(rememberScrollState()),
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                PhotoFilter.entries.forEach { filter ->
                                    FilterChip(
                                        selected = selectedFilter == filter,
                                        onClick = { selectedFilter = filter },
                                        label = { Text(filter.label) }
                                    )
                                }
                            }
                        }

                        EditorTab.MARKUP -> {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    listOf(
                                        Color(0xFFFF3B30),
                                        Color(0xFFFFCC00),
                                        Color(0xFF34C759),
                                        Color(0xFF007AFF),
                                        Color.White,
                                        Color.Black
                                    ).forEach { color ->
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(CircleShape)
                                                .background(color)
                                                .border(
                                                    width = if (brushColor == color) 2.5.dp else 1.dp,
                                                    color = if (brushColor == color) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.4f),
                                                    shape = CircleShape
                                                )
                                                .clickable { brushColor = color }
                                        )
                                    }
                                }
                                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                    StuffGlassIconButton(
                                        icon = Icons.AutoMirrored.Filled.Undo,
                                        contentDescription = "Undo stroke",
                                        onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) },
                                        size = 38.dp,
                                        iconSize = 18.dp,
                                        tint = Color.White
                                    )
                                    StuffGlassIconButton(
                                        icon = Icons.Default.DeleteSweep,
                                        contentDescription = "Clear markup",
                                        onClick = { strokes.clear() },
                                        size = 38.dp,
                                        iconSize = 18.dp,
                                        tint = Color.White
                                    )
                                }
                            }
                            Slider(value = brushWidth, onValueChange = { brushWidth = it }, valueRange = 4f..28f)
                        }
                    }

                    // Bottom Tab Selector
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        EditorTabItem(Icons.Default.Tune, "Adjust", activeTab == EditorTab.ADJUST) { activeTab = EditorTab.ADJUST }
                        EditorTabItem(Icons.Default.Crop, "Crop", activeTab == EditorTab.CROP) { activeTab = EditorTab.CROP }
                        EditorTabItem(Icons.Default.AutoFixHigh, "Filters", activeTab == EditorTab.FILTERS) { activeTab = EditorTab.FILTERS }
                        EditorTabItem(Icons.Default.Brush, "Markup", activeTab == EditorTab.MARKUP) { activeTab = EditorTab.MARKUP }
                    }
                }
            }
        }
    ) { glassSource ->
        Box(
            modifier = glassSource
                .fillMaxSize()
                .padding(top = 72.dp, bottom = 230.dp, start = 16.dp, end = 16.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { canvasSize = it }
                    .pointerInput(activeTab, brushColor, brushWidth, canvasSize) {
                        if (activeTab == EditorTab.MARKUP) {
                            detectDragGestures(
                                onDragStart = { start ->
                                    if (canvasSize.width > 0 && canvasSize.height > 0) {
                                        currentStrokePoints = listOf(
                                            Offset(start.x / canvasSize.width, start.y / canvasSize.height)
                                        )
                                    }
                                },
                                onDrag = { change, _ ->
                                    change.consume()
                                    if (canvasSize.width > 0 && canvasSize.height > 0) {
                                        currentStrokePoints = currentStrokePoints + Offset(
                                            (change.position.x / canvasSize.width).coerceIn(0f, 1f),
                                            (change.position.y / canvasSize.height).coerceIn(0f, 1f)
                                        )
                                    }
                                },
                                onDragEnd = {
                                    if (currentStrokePoints.size >= 2) {
                                        strokes.add(DrawStroke(currentStrokePoints, brushColor, brushWidth))
                                    }
                                    currentStrokePoints = emptyList()
                                }
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                AsyncImage(
                    model = item.uri,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    colorFilter = ColorFilter.colorMatrix(ColorMatrix(combinedColorMatrix.array)),
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            rotationZ = rotation + straighten
                            scaleX = if (flipH) -1f else 1f
                            scaleY = if (flipV) -1f else 1f
                        }
                )

                // Live Markup Canvas
                if (strokes.isNotEmpty() || currentStrokePoints.isNotEmpty()) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        fun drawOne(pts: List<Offset>, color: Color, width: Float) {
                            if (pts.size < 2) return
                            val path = Path().apply {
                                moveTo(pts[0].x * size.width, pts[0].y * size.height)
                                for (i in 1 until pts.size) {
                                    lineTo(pts[i].x * size.width, pts[i].y * size.height)
                                }
                            }
                            drawPath(
                                path = path,
                                color = color,
                                style = Stroke(width = width, cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                        strokes.forEach { drawOne(it.points, it.color, it.widthPx) }
                        if (currentStrokePoints.size >= 2) {
                            drawOne(currentStrokePoints, brushColor, brushWidth)
                        }
                    }
                }

                // Live Crop Aspect Frame
                val cropRatio = cropAspect.ratio
                if (activeTab == EditorTab.CROP && cropRatio != null) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val targetW: Float
                        val targetH: Float
                        if (size.width / size.height > cropRatio) {
                            targetH = size.height * 0.88f
                            targetW = targetH * cropRatio
                        } else {
                            targetW = size.width * 0.88f
                            targetH = targetW / cropRatio
                        }
                        val left = (size.width - targetW) / 2f
                        val top = (size.height - targetH) / 2f
                        drawRect(
                            color = Color.White,
                            topLeft = Offset(left, top),
                            size = androidx.compose.ui.geometry.Size(targetW, targetH),
                            style = Stroke(width = 2.dp.toPx())
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun EditorTabItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val tint = if (selected) MaterialTheme.colorScheme.primary else Color.White.copy(alpha = 0.72f)
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(StuffRadii.smallShape)
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 4.dp)
    ) {
        Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = tint
        )
    }
}

private fun buildAndroidColorMatrix(
    brightness: Float,
    contrast: Float,
    saturation: Float,
    warmth: Float,
    filter: PhotoFilter
): AndroidColorMatrix {
    val cm = AndroidColorMatrix()

    // Base filter preset
    val preset = AndroidColorMatrix()
    when (filter) {
        PhotoFilter.NONE -> Unit
        PhotoFilter.VIVID -> {
            preset.setSaturation(1.45f)
            val c = AndroidColorMatrix(
                floatArrayOf(
                    1.1f, 0f, 0f, 0f, -10f,
                    0f, 1.1f, 0f, 0f, -10f,
                    0f, 0f, 1.1f, 0f, -10f,
                    0f, 0f, 0f, 1f, 0f
                )
            )
            preset.postConcat(c)
        }
        PhotoFilter.WARM -> preset.set(
            floatArrayOf(
                1.12f, 0f, 0f, 0f, 8f,
                0f, 1.03f, 0f, 0f, 2f,
                0f, 0f, 0.88f, 0f, -6f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        PhotoFilter.COOL -> preset.set(
            floatArrayOf(
                0.90f, 0f, 0f, 0f, -6f,
                0f, 1.02f, 0f, 0f, 2f,
                0f, 0f, 1.15f, 0f, 10f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        PhotoFilter.BW -> preset.setSaturation(0f)
        PhotoFilter.NOIR -> {
            preset.setSaturation(0f)
            preset.postConcat(
                AndroidColorMatrix(
                    floatArrayOf(
                        1.35f, 0f, 0f, 0f, -40f,
                        0f, 1.35f, 0f, 0f, -40f,
                        0f, 0f, 1.35f, 0f, -40f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }
        PhotoFilter.FADE -> preset.set(
            floatArrayOf(
                0.92f, 0f, 0f, 0f, 22f,
                0f, 0.92f, 0f, 0f, 20f,
                0f, 0f, 0.96f, 0f, 26f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        PhotoFilter.SEPIA -> preset.set(
            floatArrayOf(
                0.393f, 0.769f, 0.189f, 0f, 0f,
                0.349f, 0.686f, 0.168f, 0f, 0f,
                0.272f, 0.534f, 0.131f, 0f, 0f,
                0f, 0f, 0f, 1f, 0f
            )
        )
        PhotoFilter.CINEMA -> preset.set(
            floatArrayOf(
                1.08f, 0f, 0f, 0f, -8f,
                0f, 1.04f, 0f, 0f, 0f,
                0f, 0f, 1.12f, 0f, 8f,
                0f, 0f, 0f, 1f, 0f
            )
        )
    }
    cm.postConcat(preset)

    // Saturation
    val satMat = AndroidColorMatrix().apply { setSaturation(saturation) }
    cm.postConcat(satMat)

    // Contrast & brightness + warmth
    val translate = (-0.5f * contrast + 0.5f) * 255f + brightness
    val rScale = contrast * (1f + warmth * 0.12f)
    val bScale = contrast * (1f - warmth * 0.12f)
    val adjustMat = AndroidColorMatrix(
        floatArrayOf(
            rScale, 0f, 0f, 0f, translate,
            0f, contrast, 0f, 0f, translate,
            0f, 0f, bScale, 0f, translate,
            0f, 0f, 0f, 1f, 0f
        )
    )
    cm.postConcat(adjustMat)
    return cm
}

private fun renderEditedBitmap(
    context: Context,
    uri: Uri,
    angle: Float,
    flipH: Boolean,
    flipV: Boolean,
    cropAspect: CropAspect,
    colorMatrix: AndroidColorMatrix,
    strokes: List<DrawStroke>
): Bitmap? {
    val maxDimPx = 2560
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    runCatching {
        context.contentResolver.openInputStream(uri)?.use { stream ->
            BitmapFactory.decodeStream(stream, null, bounds)
        }
    }
    var sampleSize = 1
    while (bounds.outWidth / sampleSize > maxDimPx || bounds.outHeight / sampleSize > maxDimPx) {
        sampleSize *= 2
    }
    val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sampleSize.coerceAtLeast(1) }
    val original = context.contentResolver.openInputStream(uri)?.use { stream ->
        BitmapFactory.decodeStream(stream, null, decodeOpts)
    } ?: return null

    // 1. Apply rotation & flips
    val matrix = Matrix().apply {
        if (flipH || flipV) {
            postScale(if (flipH) -1f else 1f, if (flipV) -1f else 1f, original.width / 2f, original.height / 2f)
        }
        if (angle != 0f) {
            postRotate(angle)
        }
    }
    var transformed = Bitmap.createBitmap(original, 0, 0, original.width, original.height, matrix, true)
    if (transformed !== original && !original.isRecycled) {
        original.recycle()
    }

    // 2. Apply aspect ratio crop if selected
    val targetRatio = cropAspect.ratio
    if (targetRatio != null && transformed.width > 0 && transformed.height > 0) {
        val curRatio = transformed.width.toFloat() / transformed.height.toFloat()
        val cropW: Int
        val cropH: Int
        if (curRatio > targetRatio) {
            cropH = transformed.height
            cropW = (cropH * targetRatio).roundToInt().coerceIn(1, transformed.width)
        } else {
            cropW = transformed.width
            cropH = (cropW / targetRatio).roundToInt().coerceIn(1, transformed.height)
        }
        val x = ((transformed.width - cropW) / 2).coerceAtLeast(0)
        val y = ((transformed.height - cropH) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(transformed, x, y, cropW, cropH)
        if (cropped !== transformed && !transformed.isRecycled) {
            transformed.recycle()
        }
        transformed = cropped
    }

    // 3. Apply color adjustments/filter + markup strokes onto mutable output bitmap
    val out = Bitmap.createBitmap(transformed.width, transformed.height, Bitmap.Config.ARGB_8888)
    val canvas = AndroidCanvas(out)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        colorFilter = ColorMatrixColorFilter(colorMatrix)
    }
    canvas.drawBitmap(transformed, 0f, 0f, paint)
    if (!transformed.isRecycled) {
        transformed.recycle()
    }

    if (strokes.isNotEmpty()) {
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        val scaleFactor = (out.width / 800f).coerceAtLeast(1f)
        strokes.forEach { stroke ->
            if (stroke.points.size >= 2) {
                strokePaint.color = stroke.color.toArgb()
                strokePaint.strokeWidth = stroke.widthPx * scaleFactor
                val p = AndroidPath().apply {
                    moveTo(stroke.points[0].x * out.width, stroke.points[0].y * out.height)
                    for (i in 1 until stroke.points.size) {
                        lineTo(stroke.points[i].x * out.width, stroke.points[i].y * out.height)
                    }
                }
                canvas.drawPath(p, strokePaint)
            }
        }
    }

    return out
}
