package com.eli.photos.ui.detail

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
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
    val density = LocalDensity.current
    val threshold = remember { with(density) { 100.dp.toPx() } }
    val context = LocalContext.current

    val metadata by viewModel.metadata.collectAsState()
    val sheetState = rememberModalBottomSheetState()
    var showSheet by remember { mutableStateOf(false) }

    LaunchedEffect(metadata) {
        showSheet = metadata != null
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF121212))
            .pointerInput(Unit) {
                detectVerticalDragGestures(
                    onDragEnd = {
                        if (offsetY > threshold) {
                            onBack()
                        } else {
                            offsetY = 0f
                        }
                    },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        offsetY += dragAmount
                    }
                )
            }
            .graphicsLayer {
                translationY = offsetY.coerceAtLeast(0f)
                alpha = 1f - (offsetY / (threshold * 3)).coerceIn(0f, 1f)
            }
    ) {
        com.yilai.stuff.core.StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                val currentItem = mediaItems.getOrNull(pagerState.currentPage)
                Row(
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DetailControlButton(
                        icon = Icons.Default.ArrowBack,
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
                if (currentItem != null) {
                    DetailControls(
                        item = currentItem,
                        onFavorite = { viewModel.onFavoriteClicked(currentItem) },
                        onEdit = { onEdit(pagerState.currentPage) },
                        onInfo = { viewModel.onInfoClicked(currentItem) },
                        onShare = {
                            val sendIntent: Intent = Intent().apply {
                                action = Intent.ACTION_SEND
                                putExtra(Intent.EXTRA_STREAM, currentItem.uri)
                                type = currentItem.mimeType
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            val shareIntent = Intent.createChooser(sendIntent, null)
                            context.startActivity(shareIntent)
                        },
                        onDelete = { viewModel.onDeleteClicked(currentItem) },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        ) { sourceModifier ->
            HorizontalPager(
                state = pagerState,
                modifier = sourceModifier.fillMaxSize()
            ) { page ->
                val item = mediaItems[page]
                if (item.mimeType.startsWith("video")) {
                    VideoPlayer(item)
                } else {
                    ImageViewer(item)
                }
            }
        }
    }

    if (showSheet && metadata != null) {
        ModalBottomSheet(
            onDismissRequest = {
                showSheet = false
                viewModel.clearMetadata()
            },
            sheetState = sheetState
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp)
            ) {
                Text(
                    text = "Info",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(bottom = 16.dp)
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
            .padding(bottom = 32.dp)
            .padding(horizontal = 16.dp),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        DetailControlButton(
            icon = if (item.isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
            contentDescription = "Favourite",
            onClick = onFavorite,
            iconTint = if (item.isFavorite) Color(0xFFC07A76) else Color.White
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
    com.yilai.stuff.core.StuffLiquidGlassSurface(
        modifier = Modifier.size(48.dp),
        shape = CircleShape
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = iconTint,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
fun ImageViewer(item: MediaItem) {
    AsyncImage(
        model = item.uri,
        contentDescription = item.displayName,
        modifier = Modifier.fillMaxSize()
    )
}

@Composable
fun VideoPlayer(item: MediaItem) {
    val context = LocalContext.current
    val exoPlayer = remember {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(Media3Item.fromUri(item.uri))
            prepare()
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            exoPlayer.release()
        }
    }

    AndroidView(
        factory = {
            PlayerView(context).apply {
                player = exoPlayer
            }
        },
        modifier = Modifier.fillMaxSize()
    )
}
