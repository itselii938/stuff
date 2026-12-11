package com.eli.music

import android.Manifest
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FavoriteBorder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.RepeatOne
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import com.yilai.stuff.core.StuffFloatingNavBar
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassFab
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassPillButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffNavTab
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.core.rememberStuffPermissionLauncher
import kotlinx.coroutines.launch

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        setContent {
            com.yilai.stuff.core.StuffThemeRoot {
                MusicAppRoot()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicAppRoot(
    viewModel: MusicViewModel = MusicViewModel.obtain(
        LocalContext.current.applicationContext as android.app.Application
    )
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val uiState by viewModel.uiState.collectAsState()
    val snackbarHostState = remember { SnackbarHostState() }

    val audioPermLauncher = rememberStuffPermissionLauncher("music") { granted ->
        viewModel.setHasAudioPermission(granted)
    }

    val openAudioLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            viewModel.importAudioUris(uris)
        }
    }

    LaunchedEffect(Unit) {
        val granted = StuffPermissionBroker.hasEffectivePermission(
            context,
            "music",
            Manifest.permission.READ_MEDIA_AUDIO
        )
        viewModel.setHasAudioPermission(granted)
        if (!granted) {
            audioPermLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO)
        }
    }

    LaunchedEffect(uiState.errorMessage) {
        val msg = uiState.errorMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.dismissError()
    }

    var selectedTab by remember { mutableIntStateOf(0) }
    val libraryListState = androidx.compose.foundation.lazy.rememberLazyListState()
    // The big title belongs to the page, not to the chrome: fade it out as rows reach it so the
    // glass pieces are the only things pinned to the top.
    val titleAlpha = if (selectedTab == 0) {
        val offset = when {
            libraryListState.firstVisibleItemIndex > 0 -> 1f
            else -> (libraryListState.firstVisibleItemScrollOffset / 360f).coerceIn(0f, 1f)
        }
        1f - offset
    } else 1f
    var showSortMenu by remember { mutableStateOf(false) }
    var showStatsSheet by remember { mutableStateOf(false) }
    val listeningStats by viewModel.listeningStats.collectAsState()
    var showNowPlayingSheet by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var trackForPlaylistDialog by remember { mutableStateOf<AudioTrack?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    val selectedPlaylist = remember(uiState.playlists, selectedPlaylistId) {
        selectedPlaylistId?.let { id -> uiState.playlists.firstOrNull { it.id == id } }
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        androidx.activity.compose.BackHandler(
            enabled = showNowPlayingSheet || uiState.selectedGroupFilter != null || selectedPlaylistId != null
        ) {
            when {
                showNowPlayingSheet -> showNowPlayingSheet = false
                uiState.selectedGroupFilter != null -> viewModel.onSelectGroupFilter(null)
                selectedPlaylistId != null -> selectedPlaylistId = null
            }
        }
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(top = 6.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 20.dp, end = 16.dp, top = 2.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = if (selectedTab == 0) "Music" else selectedPlaylist?.name ?: "Playlists",
                            fontWeight = FontWeight.Bold,
                            fontSize = 28.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier
                                .weight(1f)
                                .alpha(titleAlpha)
                        )
                        if (selectedTab == 0) {
                            StuffGlassIconButton(
                                icon = Icons.Default.BarChart,
                                contentDescription = "Listening Stats",
                                onClick = { showStatsSheet = true }
                            )
                            Spacer(Modifier.width(8.dp))
                            Box {
                                StuffGlassIconButton(
                                    icon = Icons.AutoMirrored.Filled.Sort,
                                    contentDescription = "Sort",
                                    onClick = { showSortMenu = true }
                                )
                                DropdownMenu(
                                    expanded = showSortMenu,
                                    onDismissRequest = { showSortMenu = false }
                                ) {
                                    SortOrder.entries.forEach { order ->
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    order.label,
                                                    fontWeight = if (uiState.sortOrder == order) FontWeight.Bold else FontWeight.Normal
                                                )
                                            },
                                            onClick = {
                                                viewModel.onSortOrderChange(order)
                                                showSortMenu = false
                                            }
                                        )
                                    }
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                        }
                        StuffGlassIconButton(
                            icon = Icons.Default.FolderOpen,
                            contentDescription = "Open MP3 / Audio",
                            onClick = { openAudioLauncher.launch(arrayOf("audio/*")) }
                        )
                    }

                    if (selectedTab == 0) {
                        StuffFloatingSearchBar(
                            query = uiState.searchQuery,
                            onQueryChange = viewModel::onSearchQueryChange,
                            placeholder = "Search songs, artists, albums",
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        StuffFloatingPillRow(
                            modifier = Modifier.padding(horizontal = 16.dp)
                        ) {
                            LibraryBrowseTab.entries.forEach { tab ->
                                StuffGlassSegmentTab(
                                    label = tab.label,
                                    selected = uiState.browseTab == tab,
                                    onClick = { viewModel.onBrowseTabSelected(tab) }
                                )
                            }
                        }

                        val browsingGroups = (uiState.browseTab == LibraryBrowseTab.ALBUMS ||
                            uiState.browseTab == LibraryBrowseTab.ARTISTS ||
                            uiState.browseTab == LibraryBrowseTab.FOLDERS) &&
                            uiState.selectedGroupFilter == null &&
                            uiState.searchQuery.isBlank()
                        if (!browsingGroups && uiState.visibleTracks.isNotEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                StuffLiquidGlassSurface(shape = CircleShape) {
                                    Text(
                                        text = if (uiState.visibleTracks.size == 1) "1 track"
                                        else "${uiState.visibleTracks.size} tracks",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                                    )
                                }
                                StuffGlassPillButton(
                                    label = "Shuffle All",
                                    leadingIcon = Icons.Default.Shuffle,
                                    onClick = { viewModel.shuffleAll(uiState.visibleTracks) }
                                )
                            }
                        }
                    }
                }

                if (selectedTab == 1 && selectedPlaylist == null) {
                    StuffGlassFab(
                        icon = Icons.Default.Add,
                        contentDescription = "New Playlist",
                        onClick = { showCreatePlaylistDialog = true },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 20.dp, bottom = if (uiState.currentTrack != null) 164.dp else 84.dp)
                    )
                }

                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                ) {
                    uiState.currentTrack?.let { current ->
                        MiniPlayerBar(
                            track = current,
                            isPlaying = uiState.isPlaying,
                            positionMs = uiState.positionMs,
                            durationMs = uiState.durationMs,
                            onTogglePlay = { viewModel.togglePlayPause() },
                            onNext = { viewModel.skipNext() },
                            onClick = { showNowPlayingSheet = true }
                        )
                    }
                    StuffFloatingNavBar(
                        tabs = listOf(
                            StuffNavTab("library", "Library", Icons.Default.LibraryMusic),
                            StuffNavTab("playlists", "Playlists", Icons.AutoMirrored.Filled.QueueMusic)
                        ),
                        selectedId = if (selectedTab == 0) "library" else "playlists",
                        onSelect = { id ->
                            if (id == "library") {
                                selectedTab = 0
                                selectedPlaylistId = null
                            } else {
                                selectedTab = 1
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.CenterHorizontally)
                            .padding(horizontal = 24.dp, vertical = 10.dp)
                    )
                }
            }
        ) { sourceModifier ->
            Box(modifier = sourceModifier.fillMaxSize()) {
                if (selectedTab == 0) {
                    LibraryTab(
                        uiState = uiState,
                        listState = libraryListState,
                        onSearchChange = viewModel::onSearchQueryChange,
                        onBrowseTabSelected = viewModel::onBrowseTabSelected,
                        onSelectGroupFilter = viewModel::onSelectGroupFilter,
                        onShuffleAll = { viewModel.shuffleAll(uiState.visibleTracks) },
                        onRequestPermission = { audioPermLauncher.launch(Manifest.permission.READ_MEDIA_AUDIO) },
                        onOpenFiles = { openAudioLauncher.launch(arrayOf("audio/*")) },
                        onPlayTrack = { track -> viewModel.playTrack(track, uiState.visibleTracks) },
                        onPlayNext = { track ->
                            viewModel.playNext(track)
                            scope.launch { snackbarHostState.showSnackbar("Playing '${track.title}' next") }
                        },
                        onAddToQueue = { track ->
                            viewModel.addToQueue(track)
                            scope.launch { snackbarHostState.showSnackbar("Added '${track.title}' to queue") }
                        },
                        onToggleFavorite = viewModel::toggleFavorite,
                        onAddToPlaylist = { track -> trackForPlaylistDialog = track }
                    )
                } else {
                    PlaylistsTab(
                        playlists = uiState.playlists,
                        allTracks = uiState.allTracks,
                        selectedPlaylist = selectedPlaylist,
                        currentTrackUri = uiState.currentTrack?.uriString,
                        onSelectPlaylist = { selectedPlaylistId = it.id },
                        onBackToList = { selectedPlaylistId = null },
                        onDeletePlaylist = { pl ->
                            viewModel.deletePlaylist(pl.id)
                            if (selectedPlaylistId == pl.id) selectedPlaylistId = null
                        },
                        onPlayPlaylist = { pl, startTrack ->
                            val tracks = pl.trackUris.mapNotNull { uri ->
                                uiState.allTracks.firstOrNull { it.uriString == uri }
                            }
                            if (tracks.isNotEmpty()) {
                                viewModel.playTrack(startTrack ?: tracks.first(), tracks)
                            }
                        },
                        onRemoveTrack = { plId, uri ->
                            viewModel.removeTrackFromPlaylist(plId, uri)
                        }
                    )
                }
            }
        }
    }

    if (showStatsSheet) {
        ModalBottomSheet(onDismissRequest = { showStatsSheet = false }) {
            ListeningStatsSheetContent(stats = listeningStats)
        }
    }

    if (showNowPlayingSheet && uiState.currentTrack != null) {
        val sheetArt = rememberTrackArtColor(uiState.currentTrack?.albumArtUri)
        ModalBottomSheet(
            onDismissRequest = { showNowPlayingSheet = false },
            containerColor = if (sheetArt == null) MaterialTheme.colorScheme.surfaceContainerLow
            else androidx.compose.ui.graphics.lerp(
                MaterialTheme.colorScheme.surfaceContainerLow, sheetArt, 0.22f
            )
        ) {
            NowPlayingSheetContent(
                uiState = uiState,
                onTogglePlay = viewModel::togglePlayPause,
                onNext = viewModel::skipNext,
                onPrev = viewModel::skipPrevious,
                onSeek = viewModel::seekTo,
                onToggleShuffle = viewModel::toggleShuffle,
                onCycleRepeat = viewModel::cycleRepeatMode,
                onCycleSpeed = viewModel::cyclePlaybackSpeed,
                onToggleFavorite = { uiState.currentTrack?.let(viewModel::toggleFavorite) },
                onSetEqPreset = viewModel::setEqPreset,
                onSetSleepTimer = viewModel::setSleepTimer,
                onJumpToQueueIndex = viewModel::jumpToQueueIndex
            )
        }
    }

    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = { Text("New Playlist") },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Playlist name") },
                    singleLine = true
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.createPlaylist(name)
                        showCreatePlaylistDialog = false
                    },
                    enabled = name.isNotBlank()
                ) { Text("Create") }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePlaylistDialog = false }) { Text("Cancel") }
            }
        )
    }

    trackForPlaylistDialog?.let { track ->
        AlertDialog(
            onDismissRequest = { trackForPlaylistDialog = null },
            title = { Text("Add to Playlist") },
            text = {
                if (uiState.playlists.isEmpty()) {
                    Text("No playlists.")
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        uiState.playlists.forEach { pl ->
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                tonalElevation = 2.dp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        viewModel.addTrackToPlaylist(pl.id, track)
                                        trackForPlaylistDialog = null
                                    }
                            ) {
                                Text(
                                    text = pl.name,
                                    modifier = Modifier.padding(12.dp),
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { trackForPlaylistDialog = null }) { Text("Close") }
            }
        )
    }
}

@Composable
private fun LibraryTab(
    uiState: MusicUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    onSearchChange: (String) -> Unit,
    onBrowseTabSelected: (LibraryBrowseTab) -> Unit,
    onSelectGroupFilter: (String?) -> Unit,
    onShuffleAll: () -> Unit,
    onRequestPermission: () -> Unit,
    onOpenFiles: () -> Unit,
    onPlayTrack: (AudioTrack) -> Unit,
    onPlayNext: (AudioTrack) -> Unit,
    onAddToQueue: (AudioTrack) -> Unit,
    onToggleFavorite: (AudioTrack) -> Unit,
    onAddToPlaylist: (AudioTrack) -> Unit
) {
    val tracks = uiState.visibleTracks
    val showGroupBrowser = (uiState.browseTab == LibraryBrowseTab.ALBUMS ||
        uiState.browseTab == LibraryBrowseTab.ARTISTS ||
        uiState.browseTab == LibraryBrowseTab.FOLDERS) &&
        uiState.selectedGroupFilter == null &&
        uiState.searchQuery.isBlank()

    val groups = remember(uiState.allTracks, uiState.browseTab) {
        uiState.allTracks.groupBy {
            when (uiState.browseTab) {
                LibraryBrowseTab.ALBUMS -> it.album
                LibraryBrowseTab.ARTISTS -> it.artist
                LibraryBrowseTab.FOLDERS -> it.folderName
                LibraryBrowseTab.TRACKS, LibraryBrowseTab.FAVOURITES -> ""
            }
        }.entries.sortedBy { it.key.lowercase() }
    }

    // The list owns the whole screen and reserves the floating chrome with padding, so rows keep
    // scrolling underneath the glass instead of stopping at the bottom edge of the header.
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = topInset + 216.dp,
            bottom = 150.dp
        ),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        if (!uiState.hasAudioPermission) {
            item {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Audio permission needed", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Grant access to scan MP3s, or open files directly.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        TextButton(onClick = onRequestPermission) { Text("Grant") }
                    }
                }
            }
        }

        when {
            showGroupBrowser -> {
                if (groups.isEmpty()) {
                    item {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(220.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                "No ${uiState.browseTab.label.lowercase()} found",
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(groups, key = { it.key }) { entry ->
                        val groupName = entry.key
                        val groupTracks = entry.value
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelectGroupFilter(groupName) }
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                TrackArtwork(artUri = groupTracks.firstOrNull()?.albumArtUri, sizeDp = 42)
                                Spacer(Modifier.width(12.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        groupName,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        if (groupTracks.size == 1) "1 track" else "${groupTracks.size} tracks",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }

            tracks.isEmpty() -> {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(240.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Default.AudioFile,
                                contentDescription = null,
                                modifier = Modifier.size(48.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(12.dp))
                            Text(
                                text = if (uiState.searchQuery.isNotBlank()) {
                                    "No matching tracks"
                                } else if (uiState.browseTab == LibraryBrowseTab.FAVOURITES) {
                                    "No favourites"
                                } else {
                                    "No audio files"
                                },
                                style = MaterialTheme.typography.titleMedium
                            )
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = onOpenFiles) {
                                Icon(Icons.Default.FolderOpen, contentDescription = null)
                                Spacer(Modifier.width(8.dp))
                                Text("Open Audio File")
                            }
                        }
                    }
                }
            }

            else -> {
                if (uiState.selectedGroupFilter != null) {
                    item {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TextButton(onClick = { onSelectGroupFilter(null) }) {
                                Text("← All ${uiState.browseTab.label}")
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                uiState.selectedGroupFilter,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                items(tracks, key = { it.id }) { track ->
                    val isCurrent = uiState.currentTrack?.uriString == track.uriString
                    val isFavorite = track.uriString in uiState.favoriteUris
                    TrackRow(
                        track = track,
                        isCurrent = isCurrent,
                        isFavorite = isFavorite,
                        onClick = { onPlayTrack(track) },
                        onPlayNext = { onPlayNext(track) },
                        onAddToQueue = { onAddToQueue(track) },
                        onToggleFavorite = { onToggleFavorite(track) },
                        onAddToPlaylist = { onAddToPlaylist(track) }
                    )
                }
            }
        }
    }
}
@Composable
private fun TrackRow(
    track: AudioTrack,
    isCurrent: Boolean,
    isFavorite: Boolean,
    onClick: () -> Unit,
    onPlayNext: () -> Unit,
    onAddToQueue: () -> Unit,
    onToggleFavorite: () -> Unit,
    onAddToPlaylist: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    Surface(
        shape = RoundedCornerShape(14.dp),
        tonalElevation = if (isCurrent) 4.dp else 1.dp,
        color = if (isCurrent) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        else MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TrackArtwork(artUri = track.albumArtUri, sizeDp = 46)
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = track.title,
                    fontWeight = if (isCurrent) FontWeight.Bold else FontWeight.Medium,
                    color = if (isCurrent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${track.artist} • ${MusicQueueLogic.formatDuration(track.durationMs)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = if (isFavorite) "Remove favourite" else "Favourite",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("Play next") },
                        onClick = {
                            menuOpen = false
                            onPlayNext()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to queue") },
                        onClick = {
                            menuOpen = false
                            onAddToQueue()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Add to playlist") },
                        onClick = {
                            menuOpen = false
                            onAddToPlaylist()
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun TrackArtwork(artUri: String?, sizeDp: Int) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(sizeDp.dp)
    ) {
        // Placeholder stays underneath the artwork. A URI that fails to decode then falls back
        // to a note glyph instead of an empty grey square.
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                Icons.Default.MusicNote,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (artUri != null) {
                AsyncImage(
                    model = artUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
        }
    }
}

@Composable
private fun MiniPlayerBar(
    track: AudioTrack,
    isPlaying: Boolean,
    positionMs: Long,
    durationMs: Long,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onClick: () -> Unit
) {
    val progress = if (durationMs > 0L) (positionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f) else 0f
    val shape = RoundedCornerShape(24.dp)
    val hairline = MaterialTheme.colorScheme.onSurface

    // Floating glass capsule instead of the full width slab that used to sit on the nav bar.
    com.yilai.stuff.core.StuffLiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .height(64.dp),
        shape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .clip(shape)
                .clickable(onClick = onClick)
                .padding(start = 10.dp, end = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(44.dp).clip(RoundedCornerShape(12.dp))) {
                TrackArtwork(artUri = track.albumArtUri, sizeDp = 44)
            }
            Spacer(Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    track.title,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    track.artist,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            IconButton(onClick = onTogglePlay, modifier = Modifier.size(42.dp)) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(42.dp)) {
                Icon(
                    Icons.Default.SkipNext,
                    contentDescription = "Next",
                    modifier = Modifier.size(22.dp)
                )
            }
        }
        Box(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .padding(horizontal = 14.dp)
                .height(2.dp)
                .clip(CircleShape)
                .background(hairline.copy(alpha = 0.12f))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .fillMaxHeight()
                    .clip(CircleShape)
                    .background(hairline.copy(alpha = 0.55f))
            )
        }
    }
}

@Composable
private fun NowPlayingSheetContent(
    uiState: MusicUiState,
    onTogglePlay: () -> Unit,
    onNext: () -> Unit,
    onPrev: () -> Unit,
    onSeek: (Long) -> Unit,
    onToggleShuffle: () -> Unit,
    onCycleRepeat: () -> Unit,
    onCycleSpeed: () -> Unit,
    onToggleFavorite: () -> Unit,
    onSetEqPreset: (EqualizerPreset) -> Unit,
    onSetSleepTimer: (Int?) -> Unit,
    onJumpToQueueIndex: (Int) -> Unit
) {
    val track = uiState.currentTrack ?: return
    val duration = uiState.durationMs.coerceAtLeast(1L)
    val isFavorite = track.uriString in uiState.favoriteUris
    val artColor = rememberTrackArtColor(track.albumArtUri)
    val accent = artColor ?: MaterialTheme.colorScheme.primary
    val onAccent = if (accent.luminance() > 0.55f) Color(0xFF101215) else Color.White
    var showEqMenu by remember { mutableStateOf(false) }
    var showSleepMenu by remember { mutableStateOf(false) }
    var showQueue by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(
                androidx.compose.ui.graphics.Brush.verticalGradient(
                    listOf(
                        artColor?.copy(alpha = 0.10f) ?: Color.Transparent,
                        Color.Transparent
                    )
                )
            )
            .padding(horizontal = 24.dp, vertical = 12.dp)
            .navigationBarsPadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (showQueue) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("Up Next (${uiState.queue.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                TextButton(onClick = { showQueue = false }) { Text("Player") }
            }
            HorizontalDivider()
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(300.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
                contentPadding = PaddingValues(vertical = 8.dp)
            ) {
                itemsIndexed(uiState.queue) { idx, qTrack ->
                    val current = idx == uiState.currentQueueIndex
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (current) MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f)
                        else MaterialTheme.colorScheme.surfaceContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onJumpToQueueIndex(idx) }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("${idx + 1}.", style = MaterialTheme.typography.labelMedium, modifier = Modifier.width(26.dp))
                            Column(Modifier.weight(1f)) {
                                Text(qTrack.title, fontWeight = if (current) FontWeight.Bold else FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(qTrack.artist, style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Text(MusicQueueLogic.formatDuration(qTrack.durationMs), style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
            }
            return
        }

        TrackArtwork(artUri = track.albumArtUri, sizeDp = 168)
        Spacer(Modifier.height(16.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(track.title, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${track.artist} • ${track.album}", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            IconButton(onClick = onToggleFavorite) {
                Icon(
                    imageVector = if (isFavorite) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                    contentDescription = "Favourite",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        Slider(
            value = uiState.positionMs.toFloat().coerceIn(0f, duration.toFloat()),
            onValueChange = { onSeek(it.toLong()) },
            valueRange = 0f..duration.toFloat(),
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
            )
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(MusicQueueLogic.formatDuration(uiState.positionMs), style = MaterialTheme.typography.labelSmall)
            Text(MusicQueueLogic.formatDuration(duration), style = MaterialTheme.typography.labelSmall)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onToggleShuffle) {
                Icon(
                    Icons.Default.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (uiState.shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onPrev) {
                Icon(Icons.Default.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
            }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(accent)
                    .clickable(onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (uiState.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                    tint = onAccent,
                    modifier = Modifier.size(34.dp)
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Default.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = onCycleRepeat) {
                Icon(
                    if (uiState.repeatMode == RepeatMode.ONE) Icons.Default.RepeatOne else Icons.Default.Repeat,
                    contentDescription = "Repeat",
                    tint = if (uiState.repeatMode != RepeatMode.OFF) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally)
        ) {
            TextButton(onClick = onCycleSpeed) {
                Text("${uiState.playbackSpeed}x")
            }
            Box {
                TextButton(onClick = { showEqMenu = true }) {
                    Icon(Icons.Default.Equalizer, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("EQ: ${uiState.eqPreset.label}")
                }
                DropdownMenu(expanded = showEqMenu, onDismissRequest = { showEqMenu = false }) {
                    EqualizerPreset.entries.forEach { preset ->
                        DropdownMenuItem(
                            text = { Text(preset.label, fontWeight = if (preset == uiState.eqPreset) FontWeight.Bold else FontWeight.Normal) },
                            onClick = {
                                onSetEqPreset(preset)
                                showEqMenu = false
                            }
                        )
                    }
                }
            }
            Box {
                val sleepLabel = if (uiState.sleepTimerRemainingSec > 0) {
                    "Sleep: ${(uiState.sleepTimerRemainingSec + 59) / 60}m"
                } else {
                    "Sleep"
                }
                TextButton(onClick = { showSleepMenu = true }) {
                    Icon(Icons.Default.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(sleepLabel)
                }
                DropdownMenu(expanded = showSleepMenu, onDismissRequest = { showSleepMenu = false }) {
                    listOf(null to "Off", 15 to "15 min", 30 to "30 min", 45 to "45 min", 60 to "60 min").forEach { (mins, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                onSetSleepTimer(mins)
                                showSleepMenu = false
                            }
                        )
                    }
                }
            }
            TextButton(onClick = { showQueue = true }) {
                Icon(Icons.AutoMirrored.Filled.QueueMusic, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Queue (${uiState.queue.size})")
            }
        }
    }
}

@Composable
private fun PlaylistsTab(
    playlists: List<MusicPlaylist>,
    allTracks: List<AudioTrack>,
    selectedPlaylist: MusicPlaylist?,
    currentTrackUri: String?,
    onSelectPlaylist: (MusicPlaylist) -> Unit,
    onBackToList: () -> Unit,
    onDeletePlaylist: (MusicPlaylist) -> Unit,
    onPlayPlaylist: (MusicPlaylist, AudioTrack?) -> Unit,
    onRemoveTrack: (String, String) -> Unit
) {
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    if (selectedPlaylist != null) {
        val currentPl = playlists.firstOrNull { it.id == selectedPlaylist.id } ?: selectedPlaylist
        val tracks = currentPl.trackUris.mapNotNull { uri -> allTracks.firstOrNull { it.uriString == uri } }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + 72.dp,
                bottom = bottomInset + 168.dp
            ),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    TextButton(onClick = onBackToList) { Text("← All Playlists") }
                    Spacer(Modifier.weight(1f))
                    if (tracks.isNotEmpty()) {
                        Button(onClick = { onPlayPlaylist(currentPl, null) }) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null)
                            Spacer(Modifier.width(4.dp))
                            Text("Play All")
                        }
                    }
                }
            }
            if (tracks.isEmpty()) {
                item {
                    Box(modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp), contentAlignment = Alignment.Center) {
                        Text("No tracks in '${currentPl.name}'. Add songs from the Library tab.")
                    }
                }
            } else {
                items(tracks, key = { it.id }) { track ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        tonalElevation = 2.dp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onPlayPlaylist(currentPl, track) }
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            TrackArtwork(artUri = track.albumArtUri, sizeDp = 42)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    track.title,
                                    fontWeight = if (track.uriString == currentTrackUri) FontWeight.Bold else FontWeight.Medium
                                )
                                Text(track.artist, style = MaterialTheme.typography.bodySmall)
                            }
                            IconButton(onClick = { onRemoveTrack(currentPl.id, track.uriString) }) {
                                Icon(Icons.Default.DeleteOutline, contentDescription = "Remove")
                            }
                        }
                    }
                }
            }
        }
        return
    }

    if (playlists.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text("Playlists you make show up here.")
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = topInset + 72.dp,
                bottom = bottomInset + 168.dp
            ),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            items(playlists, key = { it.id }) { pl ->
                Card(
                    onClick = { onSelectPlaylist(pl) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(pl.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                            Text(
                                if (pl.trackUris.size == 1) "1 track" else "${pl.trackUris.size} tracks",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        IconButton(onClick = { onDeletePlaylist(pl) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Delete playlist")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ListeningStatsSheetContent(stats: ListeningStatsSummary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text(
            text = "Listening Stats",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            StatMetricCard(
                label = "Today",
                value = "${stats.todayMinutes}m",
                sub = "${stats.todayPlays} plays",
                modifier = Modifier.weight(1f)
            )
            StatMetricCard(
                label = "Streak",
                value = "${stats.streakDays}d",
                sub = "daily",
                modifier = Modifier.weight(1f)
            )
            StatMetricCard(
                label = "All-time",
                value = "${stats.totalMinutes}m",
                sub = "${stats.totalPlays} plays",
                modifier = Modifier.weight(1f)
            )
        }

        if (stats.last7Days.isNotEmpty()) {
            val maxMin = (stats.last7Days.maxOfOrNull { it.minutes } ?: 1).coerceAtLeast(1)
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Last 7 days (minutes)", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Bottom
                    ) {
                        stats.last7Days.forEach { day ->
                            val frac = (day.minutes.toFloat() / maxMin.toFloat()).coerceIn(0.06f, 1f)
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Bottom
                            ) {
                                Text(
                                    text = if (day.minutes > 0) "${day.minutes}" else "",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Box(
                                    modifier = Modifier
                                        .width(20.dp)
                                        .height((50f * frac).dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(
                                            if (day.minutes > 0) MaterialTheme.colorScheme.primary
                                            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)
                                        )
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = day.shortLabel,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        }

        if (stats.topTracks.isNotEmpty()) {
            Text("Top Tracks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            stats.topTracks.forEach { (title, count) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(title, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("$count plays", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        if (stats.topArtists.isNotEmpty()) {
            Text("Top Artists", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            stats.topArtists.forEach { (artist, count) ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(artist, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                    Text("$count plays", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.primary)
                }
            }
        }

        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StatMetricCard(
    label: String,
    value: String,
    sub: String,
    modifier: Modifier = Modifier
) {
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
            Text(sub, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}
