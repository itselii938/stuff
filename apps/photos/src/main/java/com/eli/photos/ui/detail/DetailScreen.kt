package com.eli.photos.ui.detail

import android.content.Intent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.rounded.BrokenImage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.eli.photos.data.MediaItem
import com.eli.photos.ui.MediaViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DetailScreen(
    viewModel: MediaViewModel,
    initialIndex: Int,
    onBack: () -> Unit,
    onEdit: (Int) -> Unit
) {
    val mediaItems by viewModel.mediaItems.collectAsState()
    LaunchedEffect(mediaItems.size) {
        if (mediaItems.isEmpty()) onBack()
    }
    if (mediaItems.isEmpty()) return

    val pagerState = rememberPagerState(initialPage = initialIndex.coerceIn(0, mediaItems.lastIndex)) { mediaItems.size }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var controlsVisible by remember { mutableStateOf(true) }
    var currentZoomScale by remember { mutableFloatStateOf(1f) }
    val density = LocalDensity.current
    val threshold = remember { with(density) { 100.dp.toPx() } }
    val context = LocalContext.current

    val metadata by viewModel.metadata.collectAsState()
    val sheetState = rememberModalBottomSheetState()
    var showSheet by remember { mutableStateOf(false) }
    var pendingDeleteItem by remember { mutableStateOf<MediaItem?>(null) }

    LaunchedEffect(metadata) {
        showSheet = metadata != null
    }

    LaunchedEffect(pagerState.currentPage) {
        currentZoomScale = 1f
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
            .pointerInput(currentZoomScale) {
                if (currentZoomScale <= 1.02f) {
                    detectVerticalDragGestures(
                        onDragEnd = {
                            if (offsetY > threshold) {
                                onBack()
                            } else {
                                offsetY = 0f
                            }
                        },
                        onDragCancel = { offsetY = 0f },
                        onVerticalDrag = { change, dragAmount ->
                            if (offsetY > 0f || dragAmount > 0f) {
                                change.consume()
                                offsetY = (offsetY + dragAmount).coerceAtLeast(0f)
                            }
                        }
                    )
                }
            }
            .graphicsLayer {
                translationY = offsetY.coerceAtLeast(0f)
                val dismissProgress = (offsetY / (threshold * 3)).coerceIn(0f, 1f)
                alpha = 1f - dismissProgress
                val s = 1f - (dismissProgress * 0.12f)
                scaleX = s
                scaleY = s
            }
    ) {
        com.yilai.stuff.core.StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                val currentItem = mediaItems.getOrNull(pagerState.currentPage)
                AnimatedVisibility(
                    visible = controlsVisible,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier.align(Alignment.TopStart)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        DetailControlButton(
                            icon = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            onClick = onBack
                        )
                        com.yilai.stuff.core.StuffLiquidGlassSurface(
                            shape = RoundedCornerShape(50),
                            modifier = Modifier.height(36.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .padding(horizontal = 14.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    text = "${pagerState.currentPage + 1} / ${mediaItems.size}",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = Color.White,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                AnimatedVisibility(
                    visible = controlsVisible && currentItem != null,
                    enter = fadeIn(tween(180)),
                    exit = fadeOut(tween(180)),
                    modifier = Modifier.align(Alignment.BottomCenter)
                ) {
                    if (currentItem != null) {
                        DetailControls(
                            item = currentItem,
                            onFavorite = { viewModel.onFavoriteClicked(currentItem) },
                            onEdit = { onEdit(pagerState.currentPage) },
                            onInfo = { viewModel.onInfoClicked(currentItem) },
                            onShare = {
                                val sendIntent = Intent(Intent.ACTION_SEND).apply {
                                    putExtra(Intent.EXTRA_STREAM, currentItem.uri)
                                    type = currentItem.mimeType
                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                }
                                com.yilai.stuff.core.StuffShareSheet.shareIntent(context, sendIntent, "Share media")
                            },
                            onDelete = { pendingDeleteItem = currentItem }
                        )
                    }
                }
            }
        ) { sourceModifier ->
            HorizontalPager(
                state = pagerState,
                userScrollEnabled = currentZoomScale <= 1.02f,
                modifier = sourceModifier.fillMaxSize()
            ) { page ->
                val item = mediaItems.getOrNull(page) ?: return@HorizontalPager
                if (item.mimeType.startsWith("video")) {
                    VideoPlayer(
                        item = item,
                        isActivePage = page == pagerState.currentPage,
                        onToggleControls = { controlsVisible = !controlsVisible }
                    )
                } else {
                    ImageViewer(
                        item = item,
                        onToggleControls = { controlsVisible = !controlsVisible },
                        onScaleChange = { scale ->
                            if (page == pagerState.currentPage) {
                                currentZoomScale = scale
                            }
                        }
                    )
                }
            }
        }
    }

    pendingDeleteItem?.let { itemToDelete ->
        val isVideo = itemToDelete.mimeType.startsWith("video", ignoreCase = true)
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { pendingDeleteItem = null },
            title = if (isVideo) "Delete video?" else "Delete photo?",
            message = "\"${itemToDelete.displayName}\" moves to the bin and deletes after 30 days.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                pendingDeleteItem = null
                viewModel.onDeleteClicked(itemToDelete)
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { pendingDeleteItem = null },
        )
    }

    if (showSheet && metadata != null) {
        com.yilai.stuff.core.StuffPopupSheet(
            onDismissRequest = {
                showSheet = false
                viewModel.clearMetadata()
            },
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    text = "Info",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 12.dp)
                )
                metadata?.forEach { (key, value) ->
                    ListItem(
                        headlineContent = { Text(text = key) },
                        supportingContent = { Text(text = value) }
                    )
                }
            }
        }
    }
}

@Composable
fun DetailControls(
    item: MediaItem,
    onFavorite: () -> Unit,
    onEdit: () -> Unit,
    onInfo: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(bottom = 20.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DetailControlButton(
            icon = if (item.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            contentDescription = "Favourite",
            onClick = onFavorite,
            iconTint = if (item.isFavorite) Color(0xFFFF5A6E) else Color.White
        )
        if (!item.mimeType.startsWith("video", ignoreCase = true)) {
            DetailControlButton(
                icon = Icons.Default.Edit,
                contentDescription = "Edit",
                onClick = onEdit
            )
        }
        DetailControlButton(
            icon = Icons.Default.Info,
            contentDescription = "Info",
            onClick = onInfo
        )
        DetailControlButton(
            icon = Icons.Default.Share,
            contentDescription = "Share",
            onClick = onShare
        )
        DetailControlButton(
            icon = Icons.Default.Delete,
            contentDescription = "Delete",
            onClick = onDelete
        )
    }
}

@Composable
fun DetailControlButton(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    iconTint: Color = Color.White
) {
    com.yilai.stuff.core.StuffGlassIconButton(
        icon = icon,
        contentDescription = contentDescription,
        onClick = onClick,
        size = 48.dp,
        iconSize = 22.dp,
        tint = iconTint,
        variant = com.yilai.stuff.core.StuffGlassVariant.CLEAR
    )
}

@Composable
fun ImageViewer(
    item: MediaItem,
    onToggleControls: () -> Unit,
    onScaleChange: (Float) -> Unit
) {
    var scale by remember(item.uri) { mutableFloatStateOf(1f) }
    var offset by remember(item.uri) { mutableStateOf(Offset.Zero) }
    var containerSize by remember { mutableStateOf(IntSize.Zero) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .onSizeChanged { containerSize = it }
            .pointerInput(item.uri) {
                detectTapGestures(
                    onTap = { onToggleControls() },
                    onDoubleTap = { tapOffset ->
                        if (scale > 1.05f) {
                            scale = 1f
                            offset = Offset.Zero
                        } else {
                            scale = 2.6f
                            val cx = containerSize.width / 2f
                            val cy = containerSize.height / 2f
                            val maxX = cx * (scale - 1f)
                            val maxY = cy * (scale - 1f)
                            offset = Offset(
                                x = ((cx - tapOffset.x) * (scale - 1f)).coerceIn(-maxX, maxX),
                                y = ((cy - tapOffset.y) * (scale - 1f)).coerceIn(-maxY, maxY)
                            )
                        }
                        onScaleChange(scale)
                    }
                )
            }
            .pointerInput(item.uri) {
                awaitEachGesture {
                    awaitFirstDown(requireUnconsumed = false)
                    do {
                        val event = awaitPointerEvent()
                        val pressedCount = event.changes.count { it.pressed }
                        if (pressedCount >= 2) {
                            val zoom = event.calculateZoom()
                            val pan = event.calculatePan()
                            val newScale = (scale * zoom).coerceIn(1f, 5f)
                            if (newScale > 1.02f) {
                                val maxX = (containerSize.width * (newScale - 1f)) / 2f
                                val maxY = (containerSize.height * (newScale - 1f)) / 2f
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + pan.y).coerceIn(-maxY, maxY)
                                )
                            } else {
                                offset = Offset.Zero
                            }
                            scale = newScale
                            onScaleChange(newScale)
                            event.changes.forEach { it.consume() }
                        } else if (scale > 1.02f) {
                            val pan = event.calculatePan()
                            if (pan != Offset.Zero) {
                                val maxX = (containerSize.width * (scale - 1f)) / 2f
                                val maxY = (containerSize.height * (scale - 1f)) / 2f
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxX, maxX),
                                    y = (offset.y + pan.y).coerceIn(-maxY, maxY)
                                )
                                event.changes.forEach { it.consume() }
                            }
                        }
                    } while (event.changes.any { it.pressed })
                }
            },
        contentAlignment = Alignment.Center
    ) {
        var loadFailed by remember(item.uri) { mutableStateOf(false) }
        AsyncImage(
            model = item.uri,
            contentDescription = item.displayName,
            contentScale = ContentScale.Fit,
            onError = { loadFailed = true },
            onSuccess = { loadFailed = false },
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = offset.x
                    translationY = offset.y
                }
        )
        if (loadFailed) {
            androidx.compose.material3.Icon(
                imageVector = Icons.Rounded.BrokenImage,
                contentDescription = "Unable to load image",
                tint = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.align(Alignment.Center)
            )
        }
    }
}

@Composable
fun VideoPlayer(
    item: MediaItem,
    isActivePage: Boolean = true,
    onToggleControls: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val exoPlayer = remember(item.uri) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(Media3Item.fromUri(item.uri))
            prepare()
            playWhenReady = isActivePage
        }
    }

    LaunchedEffect(isActivePage, exoPlayer) {
        if (!isActivePage) {
            exoPlayer.pause()
        }
    }

    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            exoPlayer.release()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) { detectTapGestures(onTap = { onToggleControls() }) }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = true
                }
            },
            modifier = Modifier.fillMaxSize()
        )
    }
}
