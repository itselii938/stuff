package com.eli.photos.ui.gallery

import android.content.ClipData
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
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.unit.lerp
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.min

@Composable
fun GalleryScreen(
    viewModel: MediaViewModel,
    onMediaClick: (Int) -> Unit,
    onOpenBin: () -> Unit = {}
) {
    val context = LocalContext.current
    val mediaItems by viewModel.mediaItems.collectAsState()
    var showFavoritesOnly by remember { mutableStateOf(false) }
    val favCount = remember(mediaItems) { mediaItems.count { it.isFavorite } }
    val displayedItems = remember(mediaItems, showFavoritesOnly) {
        if (showFavoritesOnly) mediaItems.filter { it.isFavorite } else mediaItems
    }
    val gridState = rememberLazyGridState()
    val imageLoader = remember(context) { createVideoAwareImageLoader(context) }

    val scrollProgress by remember {
        derivedStateOf {
            val offset = if (gridState.firstVisibleItemIndex > 0) 400f
            else gridState.firstVisibleItemScrollOffset.toFloat()
            min(1f, offset / 200f)
        }
    }

    // The grid runs edge to edge so photos scroll up behind the status bar, where the window
    // level edge fade softens them. A fixed header used to stop the grid short of that fade.
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        if (displayedItems.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Text(
                    text = if (showFavoritesOnly) "No favourited photos yet." else "Photos and videos will appear here.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 15.sp
                )
            }
        } else {
            val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
            val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                state = gridState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 16.dp,
                    end = 16.dp,
                    top = topInset + 116.dp,
                    bottom = bottomInset + 24.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(displayedItems, key = { _, item -> item.id }) { _, item ->
                    MediaGridItem(
                        item = item,
                        imageLoader = imageLoader,
                        onClick = {
                            val realIndex = mediaItems.indexOfFirst { it.id == item.id }.coerceAtLeast(0)
                            onMediaClick(realIndex)
                        }
                    )
                }
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.TopStart)
                .fillMaxWidth()
                .windowInsetsPadding(WindowInsets.statusBars)
                .padding(horizontal = 20.dp)
                .padding(top = lerp(10.dp, 2.dp, scrollProgress), bottom = 8.dp)
        ) {
            Text(
                "Photos",
                fontSize = lerp(34.sp, 20.sp, scrollProgress),
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
            if (scrollProgress < 0.6f) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        when {
                            displayedItems.isEmpty() -> if (showFavoritesOnly) "No favourites" else "No photos yet"
                            displayedItems.size == 1 -> "1 item"
                            else -> "${displayedItems.size} items"
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1
                    )
                    FilterChip(
                        selected = !showFavoritesOnly,
                        onClick = { showFavoritesOnly = false },
                        label = { Text("All") }
                    )
                    FilterChip(
                        selected = showFavoritesOnly,
                        onClick = { showFavoritesOnly = true },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = null,
                                tint = Color(0xFFFF5A6E),
                                modifier = Modifier.size(14.dp)
                            )
                        },
                        label = { Text(if (favCount > 0) "Favourites ($favCount)" else "Favourites") }
                    )
                    TextButton(onClick = onOpenBin) {
                        Text("Bin", style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

private class SinglePhotoDragShadowBuilder(
    private val bitmap: Bitmap?,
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
    }
}

@Composable
fun MediaGridItem(
    item: MediaItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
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
            .clip(RoundedCornerShape(10.dp))
            .then(
                if (isHolding) {
                    Modifier.border(2.dp, MaterialTheme.colorScheme.primary, RoundedCornerShape(10.dp))
                } else {
                    Modifier
                }
            )
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .pointerInput(item.uri, onClick, thumbBitmap) {
                val dragStartThresholdPx = with(density) { 18.dp.toPx() }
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
                        com.yilai.stuff.core.StuffSuperHubStore.beginHold(
                            context = context,
                            uriString = item.uri.toString(),
                            mimeType = item.mimeType,
                            title = item.displayName,
                            sourceAppId = "photos"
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
                                        view.startDragAndDrop(
                                            ClipData.newUri(context.contentResolver, item.displayName, item.uri),
                                            SinglePhotoDragShadowBuilder(thumbBitmap, density.density),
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

private fun createVideoAwareImageLoader(context: Context): ImageLoader {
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
