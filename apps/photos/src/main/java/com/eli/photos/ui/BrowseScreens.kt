package com.eli.photos.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Face
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PhotoAlbum
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.eli.photos.data.MediaItem
import com.eli.photos.ui.gallery.MediaGridItem
import com.eli.photos.ui.gallery.createVideoAwareImageLoader
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView

private fun countLabel(count: Int): String? = when (count) {
    0 -> null
    1 -> "1 item"
    else -> "$count items"
}

@Composable
fun BrowseTabScreen(
    viewModel: MediaViewModel,
    onOpen: (String) -> Unit
) {
    val mediaItems by viewModel.mediaItems.collectAsState()
    val trashed by viewModel.trashedItems.collectAsState()
    LaunchedEffect(Unit) { viewModel.loadTrashed() }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val favourites = remember(mediaItems) { mediaItems.count { it.isFavorite } }
    val videos = remember(mediaItems) {
        mediaItems.count { it.mimeType.startsWith("video", ignoreCase = true) }
    }
    val albumCount = remember(mediaItems) {
        mediaItems.map { it.bucketName }.filter { it.isNotBlank() }.distinct().size
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = StuffSpace.gutter,
            end = StuffSpace.gutter,
            top = topInset + StuffSpace.header + StuffSpace.gap,
            bottom = bottomInset + 92.dp
        ),
        verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
    ) {
        item {
            BrowseRow("Favourites", countLabel(favourites), Icons.Rounded.Favorite) { onOpen("favourites") }
        }
        item {
            BrowseRow("Albums", countLabel(albumCount), Icons.Rounded.PhotoAlbum) { onOpen("albums") }
        }
        item {
            BrowseRow("Recently deleted", countLabel(trashed.size), Icons.Rounded.Delete) { onOpen("bin") }
        }
        item {
            BrowseRow("Videos", countLabel(videos), Icons.Rounded.Videocam) { onOpen("videos") }
        }
        item {
            BrowseRow("Locked", null, Icons.Rounded.Lock) { onOpen("locked") }
        }
        item {
            BrowseRow("Archives", null, Icons.Rounded.Archive) { onOpen("archives") }
        }
        item {
            BrowseRow("Faces", null, Icons.Rounded.Face) { onOpen("faces") }
        }
    }
}

@Composable
private fun BrowseRow(
    title: String,
    subtitle: String?,
    icon: ImageVector,
    onClick: () -> Unit
) {
    StuffListRow(
        title = title,
        subtitle = subtitle,
        leading = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        trailing = {
            Icon(
                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        onClick = onClick
    )
}

@Composable
fun CollectionScreen(
    viewModel: MediaViewModel,
    title: String,
    filter: (MediaItem) -> Boolean,
    onBack: () -> Unit,
    onMediaClick: (Int) -> Unit
) {
    val all by viewModel.mediaItems.collectAsState()
    val selectedIds by viewModel.selectedIds.collectAsState()
    val selectionMode by viewModel.selectionMode.collectAsState()
    val items = all.filter(filter)
    val selectedInCollection = remember(items, selectedIds) {
        items.filter { it.id in selectedIds }
    }
    val context = LocalContext.current
    val imageLoader = remember(context) { createVideoAwareImageLoader(context) }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    androidx.activity.compose.BackHandler(enabled = selectionMode) {
        viewModel.clearSelection()
    }

    StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            StuffMiniAppHeader(
                title = if (selectionMode) "${selectedIds.size} selected" else title,
                onBack = {
                    if (selectionMode) viewModel.clearSelection() else onBack()
                },
                actions = {
                    if (selectionMode && selectedInCollection.isNotEmpty()) {
                        androidx.compose.material3.TextButton(onClick = {
                            selectedInCollection.forEach { media ->
                                com.yilai.stuff.core.StuffSuperHubStore.addUri(
                                    context = context,
                                    uriString = media.uri.toString(),
                                    mimeType = media.mimeType,
                                    title = media.displayName,
                                    sourceAppId = "photos"
                                )
                            }
                            android.widget.Toast.makeText(
                                context,
                                "Staged ${selectedInCollection.size} in SuperHub",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                            viewModel.clearSelection()
                        }) {
                            androidx.compose.material3.Text("SuperHub")
                        }
                    }
                    androidx.compose.material3.TextButton(onClick = {
                        if (selectionMode) viewModel.clearSelection() else viewModel.enterSelectionMode()
                    }) {
                        androidx.compose.material3.Text(if (selectionMode) "Done" else "Select")
                    }
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) { sourceModifier ->
        if (items.isEmpty()) {
            Box(modifier = sourceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StuffStateView(
                    state = StuffScreenState.Empty(Icons.Rounded.Image, "Nothing here."),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                modifier = sourceModifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = 8.dp,
                    end = 8.dp,
                    top = topInset + StuffSpace.header + StuffSpace.gap + 8.dp,
                    bottom = bottomInset + 24.dp
                ),
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                itemsIndexed(items, key = { _, item -> item.id }) { _, item ->
                    val isSelected = item.id in selectedIds
                    val batch = when {
                        selectionMode && isSelected -> selectedInCollection
                        selectionMode && selectedInCollection.isNotEmpty() -> selectedInCollection + item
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
                                val index = all.indexOfFirst { it.id == item.id }
                                if (index >= 0) onMediaClick(index)
                            }
                        }
                    )
                }
            }
        }
    }
}

@Composable
fun AlbumsScreen(
    viewModel: MediaViewModel,
    onBack: () -> Unit,
    onOpenAlbum: (String) -> Unit
) {
    val all by viewModel.mediaItems.collectAsState()
    val albums = remember(all) {
        all.filter { it.bucketName.isNotBlank() }
            .groupBy { it.bucketName }
            .toList()
            .sortedBy { it.first.lowercase() }
    }
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            StuffMiniAppHeader(
                title = "Albums",
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) { sourceModifier ->
        if (albums.isEmpty()) {
            Box(modifier = sourceModifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                StuffStateView(
                    state = StuffScreenState.Empty(Icons.Rounded.PhotoAlbum, "No albums yet."),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        } else {
            LazyColumn(
                modifier = sourceModifier.fillMaxSize(),
                contentPadding = PaddingValues(
                    start = StuffSpace.gutter,
                    end = StuffSpace.gutter,
                    top = topInset + StuffSpace.header + StuffSpace.gap,
                    bottom = bottomInset + 24.dp
                ),
                verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
            ) {
                items(albums, key = { it.first }) { (name, items) ->
                    StuffListRow(
                        title = name,
                        subtitle = countLabel(items.size),
                        leading = {
                            Icon(
                                imageVector = Icons.Rounded.PhotoAlbum,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailing = {
                            Icon(
                                imageVector = Icons.AutoMirrored.Rounded.KeyboardArrowRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        onClick = { onOpenAlbum(name) }
                    )
                }
            }
        }
    }
}

@Composable
fun PhotosEmptyScreen(
    title: String,
    message: String,
    icon: ImageVector,
    onBack: () -> Unit
) {
    StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            StuffMiniAppHeader(
                title = title,
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    ) { sourceModifier ->
        Box(
            modifier = sourceModifier
                .fillMaxSize()
                .padding(top = StuffSpace.header),
            contentAlignment = Alignment.Center
        ) {
            StuffStateView(
                state = StuffScreenState.Empty(icon, message),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}