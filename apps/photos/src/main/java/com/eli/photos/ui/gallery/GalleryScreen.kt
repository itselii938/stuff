package com.eli.photos.ui.gallery

import android.content.ClipData
import android.content.ClipDescription
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Point
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.os.Build
import android.util.Size
import android.view.View
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.DataSource
import coil.decode.VideoFrameDecoder
import coil.fetch.DrawableResult
import coil.fetch.FetchResult
import coil.fetch.Fetcher
import coil.request.Options
import com.eli.photos.data.MediaItem
import com.eli.photos.ui.MediaViewModel
import com.eli.photos.ui.photoDateLabel
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffStateView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

@Composable
fun PhotosTabScreen(
    viewModel: MediaViewModel,
    onMediaClick: (Int) -> Unit,
    onRequestPermission: () -> Unit = {}
) {
    val context = LocalContext.current
    val mediaItems by viewModel.mediaItems.collectAsState()
    val hasPermission by viewModel.hasPermission.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val selectionMode by viewModel.selectionMode.collectAsState()
    val gridState = rememberLazyGridState()
    val imageLoader = remember(context) { createVideoAwareImageLoader(context) }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    BackHandler(enabled = selectionMode) {
        viewModel.clearSelection()
    }

    val selectedList = remember(mediaItems, selectedIds) {
        mediaItems.filter { it.id in selectedIds }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (!hasPermission && mediaItems.isEmpty()) {
            StuffStateView(
                state = StuffScreenState.Denied(
                    message = "Photos needs access to your photos and videos to show your library.",
                    onGrant = onRequestPermission
                ),
                modifier = Modifier.fillMaxSize()
            )
        } else if (mediaItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = "Photos and videos will appear here.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 2.dp,
                    end = 2.dp,
                    top = topInset + 4.dp,
                    bottom = bottomInset + 92.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                itemsIndexed(mediaItems, key = { _, item -> item.id }) { index, item ->
                    val isSelected = item.id in selectedIds
                    val batch = when {
                        selectionMode && isSelected -> selectedList
                        selectionMode && selectedList.isNotEmpty() -> selectedList + item
                        else -> listOf(item)
                    }
                    MediaGridItem(
                        item = item,
                        imageLoader = imageLoader,
                        selectionMode = selectionMode,
                        isSelected = isSelected,
                        dragItems = batch,
                        onClick = {
                            if (selectionMode) {
                                viewModel.toggleSelection(item.id)
                            } else {
                                onMediaClick(index)
                            }
                        }
                    )
                }
            }

            val label by remember(mediaItems) {
                derivedStateOf {
                    val index = gridState.firstVisibleItemIndex.coerceIn(0, mediaItems.lastIndex)
                    photoDateLabel(mediaItems[index].dateTakenMillis, System.currentTimeMillis())
                }
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                StuffLiquidGlassSurface(
                    shape = CircleShape,
                    elevation = 6.dp
                ) {
                    Text(
                        text = if (selectionMode) "${selectedIds.size} selected" else label,
                        style = MaterialTheme.typography.labelLarge,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (selectionMode && selectedList.isNotEmpty()) {
                        StuffLiquidGlassSurface(
                            shape = CircleShape,
                            elevation = 6.dp
                        ) {
                            Text(
                                text = "SuperHub",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.85f), CircleShape)
                                    .clickable {
                                        selectedList.forEach { media ->
                                            com.yilai.stuff.core.StuffSuperHubStore.addUri(
                                                context = context,
                                                uriString = media.uri.toString(),
                                                mimeType = media.mimeType,
                                                title = media.displayName,
                                                sourceAppId = "photos"
                                            )
                                        }
                                        Toast.makeText(
                                            context,
                                            "Staged ${selectedList.size} in SuperHub",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        viewModel.clearSelection()
                                    }
                                    .padding(horizontal = 14.dp, vertical = 7.dp)
                            )
                        }
                    }
                    StuffLiquidGlassSurface(
                        shape = CircleShape,
                        elevation = 6.dp
                    ) {
                        Row(
                            modifier = Modifier
                                .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                                .clickable {
                                    if (selectionMode) viewModel.clearSelection()
                                    else viewModel.enterSelectionMode()
                                }
                                .padding(horizontal = 14.dp, vertical = 7.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            if (selectionMode) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Cancel selection",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                            Text(
                                text = if (selectionMode) "Done" else "Select",
                                style = MaterialTheme.typography.labelLarge,
                                color = Color.White,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }
        }
    }
}

private class SinglePhotoDragShadowBuilder(
    private val bitmap: Bitmap?,
    private val itemCount: Int,
    private val density: Float
) : View.DragShadowBuilder() {
    private val sizePx = (76f * density).toInt().coerceAtLeast(64)

    override fun onProvideShadowMetrics(outShadowSize: Point, outShadowTouchPoint: Point) {
        outShadowSize.set(sizePx, sizePx)
        outShadowTouchPoint.set(sizePx / 2, sizePx / 2)
    }

    override fun onDrawShadow(canvas: Canvas) {
        val radius = 14f * density
        val rect = RectF(0f, 0f, sizePx.toFloat(), sizePx.toFloat())
        val clipPath = Path().apply { addRoundRect(rect, radius, radius, Path.Direction.CW) }
        val saveCount = canvas.save()
        canvas.clipPath(clipPath)
        if (bitmap != null && !bitmap.isRecycled) {
            val side = min(bitmap.width, bitmap.height)
            val left = (bitmap.width - side) / 2
            val top = (bitmap.height - side) / 2
            val src = Rect(left, top, left + side, top + side)
            val dst = Rect(0, 0, sizePx, sizePx)
            canvas.drawBitmap(bitmap, src, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        } else {
            val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2B2D32.toInt() }
            canvas.drawRoundRect(rect, radius, radius, bgPaint)
        }
        canvas.restoreToCount(saveCount)
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.5f * density
            color = 0xB3FFFFFF.toInt()
        }
        canvas.drawRoundRect(
            RectF(1f, 1f, sizePx - 1f, sizePx - 1f),
            radius,
            radius,
            strokePaint
        )
        if (itemCount > 1) {
            val badgeR = 12f * density
            val cx = sizePx - badgeR - 3f * density
            val cy = badgeR + 3f * density
            val badgeBg = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF1D4ED8.toInt() }
            canvas.drawCircle(cx, cy, badgeR, badgeBg)
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.WHITE
                textAlign = Paint.Align.CENTER
                textSize = 11f * density
                isFakeBoldText = true
            }
            val textY = cy - (textPaint.descent() + textPaint.ascent()) / 2f
            canvas.drawText(itemCount.toString(), cx, textY, textPaint)
        }
    }
}

@Composable
fun MediaGridItem(
    item: MediaItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    dragItems: List<MediaItem> = listOf(item)
) {
    val context = LocalContext.current
    val view = LocalView.current
    val haptic = LocalHapticFeedback.current
    val density = LocalDensity.current
    val isVideo = item.mimeType.startsWith("video", ignoreCase = true)
    var isHolding by remember { mutableStateOf(false) }

    val thumbBitmap by produceState<Bitmap?>(initialValue = null, key1 = item.uri) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    context.contentResolver.loadThumbnail(item.uri, Size(192, 192), null)
                } else {
                    context.contentResolver.openInputStream(item.uri)?.use { stream ->
                        BitmapFactory.decodeStream(
                            stream,
                            null,
                            BitmapFactory.Options().apply { inSampleSize = 4 }
                        )
                    }
                }
            }.getOrNull()
        }
    }

    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .scale(if (isHolding) 0.94f else 1f)
            .clip(StuffRadii.smallShape)
            .then(
                when {
                    isHolding || isSelected -> Modifier.border(2.5.dp, MaterialTheme.colorScheme.primary, StuffRadii.smallShape)
                    else -> Modifier
                }
            )
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .pointerInput(item.uri, onClick, thumbBitmap, dragItems) {
                val dragStartThresholdPx = with(density) { 18.dp.toPx() }
                val batch = dragItems.ifEmpty { listOf(item) }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val longPressTimeout = viewConfiguration.longPressTimeoutMillis
                    val touchSlop = viewConfiguration.touchSlop
                    var cancelledOrTapped = false
                    var holdAnchor = down.position

                    withTimeoutOrNull(longPressTimeout) {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                cancelledOrTapped = true
                                onClick()
                                break
                            }
                            if ((change.position - down.position).getDistance() >= touchSlop) {
                                // User is scrolling the grid; bail out cleanly without consuming.
                                cancelledOrTapped = true
                                break
                            }
                            holdAnchor = change.position
                        }
                    }

                    if (!cancelledOrTapped) {
                        isHolding = true
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        com.yilai.stuff.core.StuffSuperHubStore.beginHoldBatch(
                            context = context,
                            entries = batch.map { media ->
                                com.yilai.stuff.core.StuffSuperHubHoldEntry(
                                    uriString = media.uri.toString(),
                                    mimeType = media.mimeType,
                                    title = media.displayName,
                                    sourceAppId = "photos"
                                )
                            }
                        )
                        var dragStarted = false
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Main)
                            val change = event.changes.firstOrNull { it.id == down.id }
                            if (change == null || !change.pressed) {
                                isHolding = false
                                break
                            }
                            if (!dragStarted) {
                                change.consume()
                                if ((change.position - holdAnchor).getDistance() > dragStartThresholdPx) {
                                    dragStarted = true
                                    runCatching {
                                        val first = batch.first()
                                        val mimes = batch.map { it.mimeType }.distinct().toTypedArray()
                                        val clipData = ClipData(
                                            ClipDescription(
                                                if (batch.size == 1) first.displayName else "${batch.size} items",
                                                mimes
                                            ),
                                            ClipData.Item(first.uri)
                                        )
                                        for (extra in batch.drop(1)) {
                                            clipData.addItem(context.contentResolver, ClipData.Item(extra.uri))
                                        }
                                        view.startDragAndDrop(
                                            clipData,
                                            SinglePhotoDragShadowBuilder(thumbBitmap, batch.size, density.density),
                                            null,
                                            View.DRAG_FLAG_GLOBAL or View.DRAG_FLAG_GLOBAL_URI_READ
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
    ) {
        if (isVideo) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(26.dp)
            )
        }
        AsyncImage(
            model = item.uri,
            imageLoader = imageLoader,
            contentDescription = item.displayName,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )

        if (selectionMode) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(5.dp)
                    .size(22.dp)
                    .background(
                        color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.45f),
                        shape = CircleShape
                    )
                    .border(
                        width = 1.5.dp,
                        color = Color.White,
                        shape = CircleShape
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (isSelected) {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                }
            }
        }

        if (item.isFavorite) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
                    .padding(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Favorite,
                    contentDescription = "Favourite",
                    tint = Color(0xFFFF5A6E),
                    modifier = Modifier.size(12.dp)
                )
            }
        }

        if (isVideo) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(4.dp)
                    .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                    .padding(horizontal = 5.dp, vertical = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.PlayArrow,
                    contentDescription = "Video",
                    tint = Color.White,
                    modifier = Modifier.size(12.dp)
                )
                if (item.durationMs > 0L) {
                    val totalSec = (item.durationMs / 1000L).coerceAtLeast(1L)
                    val mins = totalSec / 60L
                    val secs = totalSec % 60L
                    Text(
                        text = String.format(java.util.Locale.UK, "%d:%02d", mins, secs),
                        color = Color.White,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    }
}

internal fun createVideoAwareImageLoader(context: Context): ImageLoader {
    val appContext = context.applicationContext
    val videoThumbFetcherFactory = Fetcher.Factory<Uri> { data, options, _ ->
        val uriStr = data.toString()
        val isVideoUri = uriStr.contains("/video/") ||
            (appContext.contentResolver.getType(data)?.startsWith("video") == true)
        if (!isVideoUri) return@Factory null

        object : Fetcher {
            override suspend fun fetch(): FetchResult? = withContext(Dispatchers.IO) {
                val bmp = runCatching {
                    appContext.contentResolver.loadThumbnail(data, Size(512, 512), null)
                }.getOrNull() ?: return@withContext null
                DrawableResult(
                    drawable = BitmapDrawable(options.context.resources, bmp),
                    isSampled = true,
                    dataSource = DataSource.DISK
                )
            }
        }
    }

    return ImageLoader.Builder(appContext)
        .components {
            add(videoThumbFetcherFactory)
            add(VideoFrameDecoder.Factory())
        }
        .build()
}