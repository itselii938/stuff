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
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.QueueMusic
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AudioFile
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LibraryMusic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Repeat
import androidx.compose.material.icons.rounded.RepeatOne
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Timer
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
import androidx.compose.ui.semantics.Role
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
import com.yilai.stuff.kit.stuffHeaderHeight
import com.yilai.stuff.kit.rememberStuffChromeFraction
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffSearchSpec
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffCollapseDistance
import androidx.compose.ui.unit.lerp
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.ColumnScope
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffRadii
import androidx.compose.runtime.derivedStateOf
import kotlinx.coroutines.launch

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
    // The header owns the title and the search. The fold follows the library list, same formula
    // and same spring as every other mini-app, so Music does not collapse at its own pace.
    val collapse by remember(libraryListState) {
        derivedStateOf {
            if (libraryListState.firstVisibleItemIndex > 0) 1f
            else (libraryListState.firstVisibleItemScrollOffset / StuffCollapseDistance)
                .coerceIn(0f, 1f)
        }
    }
    var searchFocused by remember { mutableStateOf(false) }
    val chromeT = rememberStuffChromeFraction(
        collapse = collapse,
        pinned = searchFocused || uiState.searchQuery.isNotEmpty()
    )
    var showMoreMenu by remember { mutableStateOf(false) }
    var showStatsSheet by remember { mutableStateOf(false) }
    val listeningStats by viewModel.listeningStats.collectAsState()
    var showNowPlayingSheet by remember { mutableStateOf(false) }
    var showCreatePlaylistDialog by remember { mutableStateOf(false) }
    var trackForPlaylistDialog by remember { mutableStateOf<AudioTrack?>(null) }
    var selectedPlaylistId by remember { mutableStateOf<String?>(null) }
    var playlistToDelete by remember { mutableStateOf<MusicPlaylist?>(null) }
    var trackToRemove by remember { mutableStateOf<Pair<String, String>?>(null) }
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
                StuffMiniAppHeader(
                    title = if (selectedTab == 0) {
                        "Music"
                    } else {
                        selectedPlaylist?.name ?: "Playlists"
                    },
                    onBack = if (selectedPlaylistId != null) {
                        ({ selectedPlaylistId = null })
                    } else null,
                    search = if (selectedTab == 0) {
                        StuffSearchSpec(
                            query = uiState.searchQuery,
                            onQueryChange = viewModel::onSearchQueryChange,
                            placeholder = "Songs, artists, albums"
                        )
                    } else null,
                    collapse = collapse,
                    onFocusChange = { searchFocused = it },
                    actions = {
                        Box {
                            StuffGlassIconButton(
                                icon = Icons.Rounded.MoreVert,
                                contentDescription = "More",
                                onClick = { showMoreMenu = true }
                            )
                            DropdownMenu(
                                expanded = showMoreMenu,
                                onDismissRequest = { showMoreMenu = false }
                            ) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                order.label,
                                                fontWeight = if (uiState.sortOrder == order) {
                                                    FontWeight.Bold
                                                } else {
                                                    FontWeight.Normal
                                                }
                                            )
                                        },
                                        onClick = {
                                            viewModel.onSortOrderChange(order)
                                            showMoreMenu = false
                                        }
                                    )
                                }
                                HorizontalDivider(Modifier.padding(vertical = 4.dp))
                                DropdownMenuItem(
                                    text = { Text("Listening stats") },
                                    onClick = {
                                        showMoreMenu = false
                                        showStatsSheet = true
                                    }
                                )
                                DropdownMenuItem(
                                    text = { Text("Import audio") },
                                    onClick = {
                                        showMoreMenu = false
                                        openAudioLauncher.launch(arrayOf("audio/*"))
                                    }
                                )
                            }
                        }
                    }
                )

                if (selectedTab == 1 && selectedPlaylist == null) {
                    StuffGlassFab(
                        icon = Icons.Rounded.Add,
                        contentDescription = "New playlist",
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
                            StuffNavTab("library", "Library", Icons.Rounded.LibraryMusic),
                            StuffNavTab("playlists", "Playlists", Icons.AutoMirrored.Rounded.QueueMusic)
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
                        chromeFraction = chromeT,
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
                        onDeletePlaylist = { pl -> playlistToDelete = pl },
                        onPlayPlaylist = { pl, startTrack ->
                            val tracks = pl.trackUris.mapNotNull { uri ->
                                uiState.allTracks.firstOrNull { it.uriString == uri }
                            }
                            if (tracks.isNotEmpty()) {
                                viewModel.playTrack(startTrack ?: tracks.first(), tracks)
                            }
                        },
                        onRemoveTrack = { plId, uri -> trackToRemove = plId to uri }
                    )
                }
            }
        }
    }

    if (showStatsSheet) {
        GlassSheet(onDismiss = { showStatsSheet = false }, heightFraction = 0.82f) {
            ListeningStatsSheetContent(stats = listeningStats)
        }
    }

    if (showNowPlayingSheet && uiState.currentTrack != null) {
        GlassSheet(onDismiss = { showNowPlayingSheet = false }, heightFraction = 0.90f) {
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

    playlistToDelete?.let { pl ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { playlistToDelete = null },
            title = "Delete ${pl.name}?",
            message = "The playlist is removed. Your audio files stay on this device.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                viewModel.deletePlaylist(pl.id)
                if (selectedPlaylistId == pl.id) selectedPlaylistId = null
                playlistToDelete = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { playlistToDelete = null },
        )
    }

    trackToRemove?.let { (plId, uri) ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { trackToRemove = null },
            title = "Remove from playlist?",
            message = "The song stays in your library.",
            primaryLabel = "Remove",
            destructive = true,
            onPrimaryClick = {
                viewModel.removeTrackFromPlaylist(plId, uri)
                trackToRemove = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { trackToRemove = null },
        )
    }

    if (showCreatePlaylistDialog) {
        var name by remember { mutableStateOf("") }
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showCreatePlaylistDialog = false },
            title = "New playlist",
            primaryLabel = "Create",
            primaryEnabled = name.isNotBlank(),
            onPrimaryClick = {
                viewModel.createPlaylist(name)
                showCreatePlaylistDialog = false
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showCreatePlaylistDialog = false },
        ) {
            OutlinedTextField(
                value = name,
                onValueChange = { name = it },
                label = { Text("Playlist name") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    trackForPlaylistDialog?.let { track ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { trackForPlaylistDialog = null },
            title = "Add to playlist",
            secondaryLabel = "Close",
            onSecondaryClick = { trackForPlaylistDialog = null },
        ) {
            if (uiState.playlists.isEmpty()) {
                Text("No playlists.")
            } else {
                uiState.playlists.forEach { pl ->
                    Surface(
                        shape = StuffRadii.smallShape,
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
    }
}

@Composable
private fun LibraryTab(
    uiState: MusicUiState,
    listState: androidx.compose.foundation.lazy.LazyListState,
    chromeFraction: Float,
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
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = StuffSpace.gutter,
            end = StuffSpace.gutter,
            top = topInset + lerp(stuffHeaderHeight(hasSearch = true), StuffSpace.header, chromeFraction) +
                StuffSpace.gap,
            bottom = bottomInset + (if (uiState.currentTrack != null) 168.dp else 92.dp)
        ),
        verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
    ) {
        // The filter strip belongs to the content, so it scrolls with the list and keeps the
        // header to one action. It stays even when there is nothing to filter.
        item(key = "browse") {
            StuffFloatingPillRow(modifier = Modifier.fillMaxWidth()) {
                LibraryBrowseTab.entries.forEach { tab ->
                    StuffGlassSegmentTab(
                        label = tab.label,
                        selected = uiState.browseTab == tab,
                        onClick = { onBrowseTabSelected(tab) }
                    )
                }
            }
        }
        item(key = "count") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (uiState.visibleTracks.size == 1) {
                        "1 track"
                    } else {
                        "${uiState.visibleTracks.size} tracks"
                    },
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (uiState.visibleTracks.isNotEmpty()) {
                    StuffGlassPillButton(
                        label = "Shuffle",
                        leadingIcon = Icons.Rounded.Shuffle,
                        onClick = onShuffleAll
                    )
                }
            }
        }
        if (!uiState.hasAudioPermission) {
            item(key = "permission") {
                StuffStateView(
                    state = StuffScreenState.Denied(
                        message = "Stuff needs audio access to list your songs.",
                        onGrant = onRequestPermission,
                        onNotNow = onOpenFiles
                    ),
                    compact = true
                )
            }
        }

        when {
            showGroupBrowser -> {
                if (groups.isEmpty()) {
                    item(key = "empty_groups") {
                        StuffStateView(
                            state = StuffScreenState.Empty(
                                glyph = Icons.Rounded.AudioFile,
                                message = "No ${uiState.browseTab.label.lowercase()} yet.",
                                actionLabel = "Import",
                                onAction = onOpenFiles
                            )
                        )
                    }
                } else {
                    items(groups, key = { it.key }) { entry ->
                        val groupName = entry.key
                        val groupTracks = entry.value
                        StuffListRow(
                            title = groupName,
                            subtitle = if (groupTracks.size == 1) "1 track"
                            else "${groupTracks.size} tracks",
                            leading = {
                                TrackArtwork(
                                    artUri = groupTracks.firstOrNull()?.albumArtUri,
                                    sizeDp = 44
                                )
                            },
                            leadingSize = 44.dp,
                            onClick = { onSelectGroupFilter(groupName) }
                        )
                    }
                }
            }

            tracks.isEmpty() -> {
                item(key = "empty") {
                    StuffStateView(
                        state = StuffScreenState.Empty(
                            glyph = Icons.Rounded.AudioFile,
                            message = when {
                                uiState.searchQuery.isNotBlank() -> "Nothing matches."
                                uiState.browseTab == LibraryBrowseTab.FAVOURITES -> "No favourites yet."
                                else -> "No audio yet."
                            },
                            actionLabel = if (uiState.searchQuery.isNotBlank()) null else "Import",
                            onAction = if (uiState.searchQuery.isNotBlank()) null else onOpenFiles
                        )
                    )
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
                                Icon(
                                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                                    contentDescription = "Back",
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("All ${uiState.browseTab.label}")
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
    StuffListRow(
        title = track.title,
        subtitle = "${track.artist} · ${MusicQueueLogic.formatDuration(track.durationMs)}",
        leading = { TrackArtwork(artUri = track.albumArtUri, sizeDp = 44) },
        leadingSize = 44.dp,
        selected = isCurrent,
        trailing = {
            Box {
                IconButton(onClick = { menuOpen = true }) {
                    Icon(
                        Icons.Rounded.MoreVert,
                        contentDescription = "More",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text(if (isFavorite) "Remove favourite" else "Favourite") },
                        onClick = {
                            menuOpen = false
                            onToggleFavorite()
                        }
                    )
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
        },
        onClick = onClick
    )
}

@Composable
private fun TrackArtwork(artUri: String?, sizeDp: Int) {
    Surface(
        shape = StuffRadii.smallShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.size(sizeDp.dp)
    ) {
        // Placeholder stays underneath the artwork. A URI that fails to decode then falls back
        // to a note glyph instead of an empty grey square.
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            Icon(
                Icons.Rounded.MusicNote,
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
    val shape = StuffRadii.largeShape
    val hairline = MaterialTheme.colorScheme.onSurface

    // Floating glass capsule instead of the full width slab that used to sit on the nav bar.
    com.yilai.stuff.core.StuffLiquidGlassSurface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 6.dp)
            .heightIn(min = 64.dp),
        shape = shape
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 64.dp)
                .clip(shape)
                .clickable(onClick = onClick)
                .padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(modifier = Modifier.size(44.dp).clip(StuffRadii.mediumShape)) {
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
                    if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play",
                    modifier = Modifier.size(24.dp)
                )
            }
            IconButton(onClick = onNext, modifier = Modifier.size(42.dp)) {
                Icon(
                    Icons.Rounded.SkipNext,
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
    val onAccent = if (accent.luminance() > 0.55f) Color.Black else Color.White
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
                Text("Up next (${uiState.queue.size})", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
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
                        shape = StuffRadii.smallShape,
                        color = if (current) MaterialTheme.colorScheme.surfaceContainerHigh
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
                    imageVector = if (isFavorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    contentDescription = "Favourite",
                    tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        Spacer(Modifier.height(12.dp))
        var scrubPosMs by remember(track.uriString) { mutableStateOf<Float?>(null) }
        val displayedPosMs = scrubPosMs?.toLong() ?: uiState.positionMs
        Slider(
            value = (scrubPosMs ?: uiState.positionMs.toFloat()).coerceIn(0f, duration.toFloat()),
            onValueChange = { scrubPosMs = it },
            onValueChangeFinished = {
                scrubPosMs?.let { onSeek(it.toLong()) }
                scrubPosMs = null
            },
            valueRange = 0f..duration.toFloat(),
            colors = androidx.compose.material3.SliderDefaults.colors(
                thumbColor = accent,
                activeTrackColor = accent,
                inactiveTrackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.14f)
            )
        )
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(MusicQueueLogic.formatDuration(displayedPosMs), style = MaterialTheme.typography.labelSmall)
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
                    Icons.Rounded.Shuffle,
                    contentDescription = "Shuffle",
                    tint = if (uiState.shuffleEnabled) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            IconButton(onClick = onPrev) {
                Icon(Icons.Rounded.SkipPrevious, contentDescription = "Previous", modifier = Modifier.size(34.dp))
            }
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .clip(CircleShape)
                    .background(accent)
                    .clickable(role = Role.Button, onClick = onTogglePlay),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    if (uiState.isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (uiState.isPlaying) "Pause" else "Play",
                    tint = onAccent,
                    modifier = Modifier.size(34.dp)
                )
            }
            IconButton(onClick = onNext) {
                Icon(Icons.Rounded.SkipNext, contentDescription = "Next", modifier = Modifier.size(34.dp))
            }
            IconButton(onClick = onCycleRepeat) {
                Icon(
                    if (uiState.repeatMode == RepeatMode.ONE) Icons.Rounded.RepeatOne else Icons.Rounded.Repeat,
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
                    Icon(Icons.Rounded.Equalizer, contentDescription = null, modifier = Modifier.size(16.dp))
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
                    Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(16.dp))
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
                Icon(Icons.AutoMirrored.Rounded.QueueMusic, contentDescription = null, modifier = Modifier.size(16.dp))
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
    onDeletePlaylist: (MusicPlaylist) -> Unit,
    onPlayPlaylist: (MusicPlaylist, AudioTrack?) -> Unit,
    onRemoveTrack: (String, String) -> Unit
) {
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val listPadding = PaddingValues(
        start = StuffSpace.gutter,
        end = StuffSpace.gutter,
        top = topInset + StuffSpace.header + StuffSpace.gap,
        bottom = bottomInset + 168.dp
    )

    if (selectedPlaylist != null) {
        val currentPl = playlists.firstOrNull { it.id == selectedPlaylist.id } ?: selectedPlaylist
        val tracks = currentPl.trackUris.mapNotNull { uri ->
            allTracks.firstOrNull { it.uriString == uri }
        }
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = listPadding,
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
        ) {
            if (tracks.isNotEmpty()) {
                item(key = "play_all") {
                    StuffGlassPillButton(
                        label = "Play all",
                        leadingIcon = Icons.Rounded.PlayArrow,
                        onClick = { onPlayPlaylist(currentPl, null) }
                    )
                }
            }
            if (tracks.isEmpty()) {
                item(key = "empty") {
                    StuffStateView(
                        state = StuffScreenState.Empty(
                            glyph = Icons.AutoMirrored.Rounded.QueueMusic,
                            message = "Nothing in this playlist yet."
                        )
                    )
                }
            } else {
                items(tracks, key = { it.id }) { track ->
                    StuffListRow(
                        title = track.title,
                        subtitle = track.artist,
                        leading = { TrackArtwork(artUri = track.albumArtUri, sizeDp = 44) },
                        leadingSize = 44.dp,
                        selected = track.uriString == currentTrackUri,
                        trailing = {
                            IconButton(onClick = { onRemoveTrack(currentPl.id, track.uriString) }) {
                                Icon(
                                    Icons.Rounded.DeleteOutline,
                                    contentDescription = "Remove",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        },
                        onClick = { onPlayPlaylist(currentPl, track) }
                    )
                }
            }
        }
        return
    }

    if (playlists.isEmpty()) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(top = topInset + StuffSpace.header + StuffSpace.gap),
            contentAlignment = Alignment.TopCenter
        ) {
            StuffStateView(
                state = StuffScreenState.Empty(
                    glyph = Icons.AutoMirrored.Rounded.QueueMusic,
                    message = "Playlists you make show up here."
                )
            )
        }
    } else {
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = listPadding,
            verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
        ) {
            items(playlists, key = { it.id }) { pl ->
                StuffListRow(
                    title = pl.name,
                    subtitle = if (pl.trackUris.size == 1) "1 track"
                    else "${pl.trackUris.size} tracks",
                    trailing = {
                        IconButton(onClick = { onDeletePlaylist(pl) }) {
                            Icon(
                                Icons.Rounded.DeleteOutline,
                                contentDescription = "Delete playlist",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    },
                    onClick = { onSelectPlaylist(pl) }
                )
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
            text = "Listening stats",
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
                shape = StuffRadii.largeShape,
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
                                        .clip(StuffRadii.smallShape)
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
            Text("Top tracks", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
            Text("Top artists", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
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
        shape = StuffRadii.mediumShape,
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

@Composable
private fun GlassSheet(
    onDismiss: () -> Unit,
    heightFraction: Float = 0.86f,
    content: @Composable ColumnScope.() -> Unit
) {
    androidx.activity.compose.BackHandler { onDismiss() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        StuffLiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(heightFraction)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = StuffRadii.largeShape,
            variant = StuffGlassVariant.SHEET
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
            ) {
                content()
            }
        }
    }
}
