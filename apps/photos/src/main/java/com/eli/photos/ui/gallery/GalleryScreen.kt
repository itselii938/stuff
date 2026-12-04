package com.eli.photos.ui.gallery

import android.content.Context
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.util.Size
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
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
    onMediaClick: (Int) -> Unit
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
                }
            }
        }
    }
}

@Composable
fun MediaGridItem(
    item: MediaItem,
    imageLoader: ImageLoader,
    onClick: () -> Unit
) {
    val isVideo = item.mimeType.startsWith("video", ignoreCase = true)
    Box(
        modifier = Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainer)
            .clickable(onClick = onClick)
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
