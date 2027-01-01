package com.eli.music

import android.Manifest
import android.app.Application
import android.content.BroadcastReceiver
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.ServiceConnection
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.PlaybackParams
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.net.Uri
import android.os.IBinder
import androidx.core.net.toUri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.yilai.stuff.core.StuffLiveCardStore
import com.yilai.stuff.core.StuffPermissionBroker
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

data class MusicUiState(
    val allTracks: List<AudioTrack> = emptyList(),
    val playlists: List<MusicPlaylist> = emptyList(),
    val favoriteUris: Set<String> = emptySet(),
    val browseTab: LibraryBrowseTab = LibraryBrowseTab.TRACKS,
    val selectedGroupFilter: String? = null,
    val searchQuery: String = "",
    val sortOrder: SortOrder = SortOrder.TITLE,
    val queue: List<AudioTrack> = emptyList(),
    val currentQueueIndex: Int = -1,
    val isPlaying: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val shuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.ALL,
    val playbackSpeed: Float = 1.0f,
    val eqPreset: EqualizerPreset = EqualizerPreset.NORMAL,
    val sleepTimerRemainingSec: Int = 0,
    val hasAudioPermission: Boolean = false,
    val isScanning: Boolean = false,
    val errorMessage: String? = null
) {
    val currentTrack: AudioTrack?
        get() = queue.getOrNull(currentQueueIndex)

    val visibleTracks: List<AudioTrack>
        get() {
            val base = when (browseTab) {
                LibraryBrowseTab.TRACKS -> allTracks
                LibraryBrowseTab.FAVOURITES -> allTracks.filter { it.uriString in favoriteUris }
                LibraryBrowseTab.ALBUMS -> selectedGroupFilter?.let { album ->
                    allTracks.filter { it.album == album }
                } ?: allTracks
                LibraryBrowseTab.ARTISTS -> selectedGroupFilter?.let { artist ->
                    allTracks.filter { it.artist == artist }
                } ?: allTracks
                LibraryBrowseTab.FOLDERS -> selectedGroupFilter?.let { folder ->
                    allTracks.filter { it.folderName == folder }
                } ?: allTracks
            }
            return MusicQueueLogic.sortTracks(
                MusicQueueLogic.filterTracks(base, searchQuery),
                sortOrder
            )
        }
}

/**
 * Playback outlives the screen. This model is held for the process rather than the activity, so
 * backing out of Music keeps the queue, the player and the notification alive. The activity scoped
 * model this replaced was cleared on finish, which killed the song the first time you left.
 */
class MusicViewModel(
    application: Application,
    private val savedStateHandle: androidx.lifecycle.SavedStateHandle = androidx.lifecycle.SavedStateHandle()
) : AndroidViewModel(application) {

    companion object {
        @Volatile
        private var instance: MusicViewModel? = null

        fun obtain(app: Application): MusicViewModel =
            instance ?: synchronized(this) {
                instance ?: MusicViewModel(app).also { instance = it }
            }

        fun peek(): MusicViewModel? = instance
    }

    private val repository = MusicRepository(application)
    private val statsStore = ListeningStatsStore(application)
    private val audioManager = application.getSystemService(AudioManager::class.java)
    private val initialLoadDone = CompletableDeferred<Unit>()
    private var lastRestoredTrack: AudioTrack? = null
    private var lastRestoredQueueUris: List<String> = emptyList()
    private var lastRestoredPositionMs: Long = 0L

    private val _uiState = MutableStateFlow(MusicUiState())
    val uiState: StateFlow<MusicUiState> = _uiState.asStateFlow()

    private val _listeningStats = MutableStateFlow(ListeningStatsSummary())
    val listeningStats: StateFlow<ListeningStatsSummary> = _listeningStats.asStateFlow()
    private var lastRecordedPlayUri: String? = null

    private var mediaPlayer: MediaPlayer? = null
    private var isPlayerPrepared: Boolean = false
    private var pausedForFocusLoss: Boolean = false
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null
    private var tickerJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var importedTracks: List<AudioTrack> = emptyList()
    private var playbackService: MusicPlaybackService? = null
    private var serviceBound = false

    private val serviceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, service: IBinder?) {
            val svc = (service as? MusicPlaybackService.LocalBinder)?.getService() ?: return
            attachPlaybackService(svc)
            syncMediaNotification()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            playbackService = null
        }
    }

    fun attachPlaybackService(svc: MusicPlaybackService) {
        svc.onActionPlay = { play() }
        svc.onActionPause = { pause() }
        svc.onActionPlayPause = { handleExternalAction(MusicPlaybackService.ACTION_PLAY_PAUSE) }
        svc.onActionNext = { handleExternalAction(MusicPlaybackService.ACTION_NEXT) }
        svc.onActionPrev = { handleExternalAction(MusicPlaybackService.ACTION_PREV) }
        svc.onActionSeekTo = { pos -> handleExternalAction(MusicPlaybackService.ACTION_SEEK_TO, pos) }
        svc.onActionStop = { stopPlayback() }
        playbackService = svc
    }

    fun detachPlaybackService(svc: MusicPlaybackService) {
        if (playbackService === svc) {
            playbackService = null
        }
    }

    private val audioFocusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                pausedForFocusLoss = false
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                if (_uiState.value.isPlaying) {
                    pausedForFocusLoss = true
                    pause()
                }
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                runCatching { mediaPlayer?.setVolume(0.25f, 0.25f) }
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                runCatching { mediaPlayer?.setVolume(1.0f, 1.0f) }
                if (pausedForFocusLoss) {
                    pausedForFocusLoss = false
                    play()
                }
            }
        }
    }

    private val focusRequest: AudioFocusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                .build()
        )
        .setOnAudioFocusChangeListener(audioFocusListener)
        .build()

    private val controlReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.getStringExtra(MusicPlaybackService.EXTRA_CONTROL_ACTION)) {
                MusicPlaybackService.ACTION_PLAY_PAUSE -> togglePlayPause()
                MusicPlaybackService.ACTION_NEXT -> skipNext()
                MusicPlaybackService.ACTION_PREV -> skipPrevious()
                MusicPlaybackService.ACTION_SEEK_TO -> {
                    val posMs = intent.getLongExtra(MusicPlaybackService.EXTRA_SEEK_POSITION_MS, -1L)
                    if (posMs >= 0L) seekTo(posMs)
                }
                MusicPlaybackService.ACTION_STOP -> stopPlayback()
            }
        }
    }

    init {
        val app = getApplication<Application>()
        runCatching {
            app.registerReceiver(
                controlReceiver,
                IntentFilter(MusicPlaybackService.BROADCAST_CONTROL),
                Context.RECEIVER_NOT_EXPORTED
            )
        }
        runCatching {
            val svcIntent = Intent(app, MusicPlaybackService::class.java)
            app.bindService(svcIntent, serviceConnection, Context.BIND_AUTO_CREATE)
            serviceBound = true
        }
        viewModelScope.launch(Dispatchers.IO) {
            try {
                _listeningStats.value = statsStore.loadSummary()
                val persisted = repository.loadPersistedState()
                importedTracks = persisted.importedTracks
                lastRestoredTrack = persisted.lastTrack
                lastRestoredQueueUris = persisted.lastQueueUris
                lastRestoredPositionMs = persisted.lastPositionMs
                val restored = MusicNotificationProgress.resolveRestoredQueue(
                    availableTracks = persisted.importedTracks,
                    lastTrack = persisted.lastTrack,
                    lastQueueUris = persisted.lastQueueUris,
                    lastPositionMs = persisted.lastPositionMs
                )
                _uiState.update { state ->
                    val shouldRestoreQueue = state.queue.isEmpty() && restored.queue.isNotEmpty()
                    state.copy(
                        playlists = persisted.playlists,
                        allTracks = persisted.importedTracks,
                        favoriteUris = persisted.favoriteUris,
                        eqPreset = persisted.eqPreset,
                        queue = if (shouldRestoreQueue) restored.queue else state.queue,
                        currentQueueIndex = if (shouldRestoreQueue) restored.currentIndex else state.currentQueueIndex,
                        positionMs = if (shouldRestoreQueue) restored.positionMs else state.positionMs,
                        durationMs = if (shouldRestoreQueue) {
                            restored.queue.getOrNull(restored.currentIndex)?.durationMs ?: state.durationMs
                        } else state.durationMs
                    )
                }
            } finally {
                initialLoadDone.complete(Unit)
            }
        }
    }

    fun setHasAudioPermission(granted: Boolean) {
        val changed = _uiState.value.hasAudioPermission != granted
        _uiState.update { it.copy(hasAudioPermission = granted) }
        if (granted && (changed || _uiState.value.allTracks.none { !it.isImported })) {
            refreshLibrary()
        }
    }

    fun refreshLibrary() {
        viewModelScope.launch {
            _uiState.update { it.copy(isScanning = true, errorMessage = null) }
            val mediaTracks = withContext(Dispatchers.IO) {
                if (_uiState.value.hasAudioPermission) repository.scanDeviceAudio() else emptyList()
            }
            val merged = (mediaTracks + importedTracks).distinctBy { it.uriString }
            _uiState.update { state ->
                val expandRestored = lastRestoredQueueUris.size > state.queue.size &&
                    !state.isPlaying &&
                    (state.queue.isEmpty() || state.queue.size == 1)
                if (expandRestored) {
                    val restored = MusicNotificationProgress.resolveRestoredQueue(
                        availableTracks = merged,
                        lastTrack = state.currentTrack ?: lastRestoredTrack,
                        lastQueueUris = lastRestoredQueueUris,
                        lastPositionMs = state.positionMs.takeIf { it > 0L } ?: lastRestoredPositionMs
                    )
                    state.copy(
                        allTracks = merged,
                        isScanning = false,
                        queue = restored.queue,
                        currentQueueIndex = restored.currentIndex,
                        positionMs = restored.positionMs,
                        durationMs = restored.queue.getOrNull(restored.currentIndex)?.durationMs ?: state.durationMs
                    )
                } else {
                    state.copy(allTracks = merged, isScanning = false)
                }
            }
        }
    }

    fun importAudioUris(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            val (validTracks, rejectedCount) = withContext(Dispatchers.IO) {
                val accepted = mutableListOf<AudioTrack>()
                var rejected = 0
                uris.forEach { uri ->
                    runCatching {
                        getApplication<Application>().contentResolver.takePersistableUriPermission(
                            uri,
                            Intent.FLAG_GRANT_READ_URI_PERMISSION
                        )
                    }
                    val track = runCatching { repository.extractTrackFromUri(uri) }.getOrNull()
                    if (track == null || track.durationMs <= 0L) {
                        rejected++
                    } else {
                        accepted.add(track)
                    }
                }
                accepted to rejected
            }
            val rejectionMsg = when {
                rejectedCount == 0 -> null
                rejectedCount == 1 -> "Skipped 1 unreadable or empty audio file."
                else -> "Skipped $rejectedCount unreadable or empty audio files."
            }
            if (validTracks.isEmpty()) {
                _uiState.update { it.copy(errorMessage = rejectionMsg ?: "No playable audio files found.") }
                return@launch
            }
            importedTracks = (importedTracks + validTracks).distinctBy { it.uriString }
            val merged = (_uiState.value.allTracks + validTracks).distinctBy { it.uriString }
            _uiState.update { it.copy(allTracks = merged, errorMessage = rejectionMsg) }
            persistStateAsync()
            if (_uiState.value.currentTrack == null && validTracks.isNotEmpty()) {
                playTrack(validTracks.first(), merged)
            }
        }
    }

    fun onSearchQueryChange(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun onSortOrderChange(order: SortOrder) {
        _uiState.update { it.copy(sortOrder = order) }
    }

    fun onBrowseTabSelected(tab: LibraryBrowseTab) {
        _uiState.update { it.copy(browseTab = tab, selectedGroupFilter = null) }
    }

    fun onSelectGroupFilter(groupName: String?) {
        _uiState.update { it.copy(selectedGroupFilter = groupName) }
    }

    fun shuffleAll(tracks: List<AudioTrack> = _uiState.value.visibleTracks) {
        if (tracks.isEmpty()) return
        val shuffled = tracks.shuffled()
        _uiState.update {
            it.copy(
                shuffleEnabled = true,
                queue = shuffled,
                currentQueueIndex = 0,
                positionMs = 0L,
                durationMs = shuffled.first().durationMs,
                errorMessage = null
            )
        }
        startMediaPlayer(shuffled.first())
        persistStateAsync()
    }

    fun playTrack(track: AudioTrack, queueSource: List<AudioTrack> = _uiState.value.visibleTracks) {
        val queue = if (queueSource.any { it.uriString == track.uriString }) {
            queueSource
        } else {
            listOf(track) + queueSource
        }
        val idx = queue.indexOfFirst { it.uriString == track.uriString }.coerceAtLeast(0)
        _uiState.update {
            it.copy(
                queue = queue,
                currentQueueIndex = idx,
                positionMs = 0L,
                durationMs = track.durationMs,
                errorMessage = null
            )
        }
        startMediaPlayer(track)
        persistStateAsync()
    }

    fun playNext(track: AudioTrack) {
        val state = _uiState.value
        if (state.queue.isEmpty() || state.currentTrack == null) {
            playTrack(track)
            return
        }
        val (updatedQueue, updatedIdx) = MusicQueueLogic.insertPlayNext(
            state.queue,
            state.currentQueueIndex,
            track
        )
        _uiState.update { it.copy(queue = updatedQueue, currentQueueIndex = updatedIdx) }
    }

    fun addToQueue(track: AudioTrack) {
        val state = _uiState.value
        if (state.queue.isEmpty() || state.currentTrack == null) {
            playTrack(track)
            return
        }
        val (updatedQueue, updatedIdx) = MusicQueueLogic.appendToQueue(
            state.queue,
            state.currentQueueIndex,
            track
        )
        _uiState.update { it.copy(queue = updatedQueue, currentQueueIndex = updatedIdx) }
    }

    fun jumpToQueueIndex(index: Int) {
        val track = _uiState.value.queue.getOrNull(index) ?: return
        _uiState.update { it.copy(currentQueueIndex = index, positionMs = 0L, durationMs = track.durationMs) }
        startMediaPlayer(track)
        persistStateAsync()
    }

    fun toggleFavorite(track: AudioTrack) {
        _uiState.update { state ->
            val nextFavs = if (track.uriString in state.favoriteUris) {
                state.favoriteUris - track.uriString
            } else {
                state.favoriteUris + track.uriString
            }
            state.copy(favoriteUris = nextFavs)
        }
        persistStateAsync()
    }

    fun setSleepTimer(minutes: Int?) {
        sleepTimerJob?.cancel()
        if (minutes == null || minutes <= 0) {
            _uiState.update { it.copy(sleepTimerRemainingSec = 0) }
            return
        }
        _uiState.update { it.copy(sleepTimerRemainingSec = minutes * 60) }
        sleepTimerJob = viewModelScope.launch {
            while (_uiState.value.sleepTimerRemainingSec > 0) {
                delay(1_000L)
                val next = (_uiState.value.sleepTimerRemainingSec - 1).coerceAtLeast(0)
                _uiState.update { it.copy(sleepTimerRemainingSec = next) }
                if (next == 0) {
                    pause()
                    break
                }
            }
        }
    }

    fun setEqPreset(preset: EqualizerPreset) {
        _uiState.update { it.copy(eqPreset = preset) }
        applyAudioEffects(preset)
        persistStateAsync()
    }

    private fun attachAudioEffects(sessionId: Int) {
        releaseAudioEffects()
        runCatching {
            equalizer = Equalizer(0, sessionId).apply { enabled = true }
        }
        runCatching {
            bassBoost = BassBoost(0, sessionId).apply { enabled = true }
        }
        applyAudioEffects(_uiState.value.eqPreset)
    }

    private fun applyAudioEffects(preset: EqualizerPreset) {
        runCatching {
            equalizer?.let { eq ->
                val range = eq.bandLevelRange
                val minLevel = range[0].toInt()
                val maxLevel = range[1].toInt()
                val bands = eq.numberOfBands.toInt()
                for (band in 0 until bands) {
                    val weight = preset.bandGainWeights.getOrElse(band) { 0f }
                    val targetMb = if (weight >= 0f) {
                        (weight * maxLevel).toInt()
                    } else {
                        (-weight * minLevel).toInt()
                    }.coerceIn(minLevel, maxLevel)
                    eq.setBandLevel(band.toShort(), targetMb.toShort())
                }
            }
        }
        runCatching {
            bassBoost?.let { bb ->
                if (bb.strengthSupported) {
                    bb.setStrength(preset.bassBoostStrength.coerceIn(0, 1000))
                }
            }
        }
    }

    private fun releaseAudioEffects() {
        runCatching { equalizer?.release() }
        equalizer = null
        runCatching { bassBoost?.release() }
        bassBoost = null
    }

    private fun startMediaPlayer(track: AudioTrack, startPositionMs: Long = 0L) {
        stopMediaPlayerOnly()
        val app = getApplication<Application>()
        audioManager?.requestAudioFocus(focusRequest)

        val player = MediaPlayer()
        runCatching {
            player.setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            player.setDataSource(app, track.uriString.toUri())
            player.setOnPreparedListener { mp ->
                if (mediaPlayer !== mp) return@setOnPreparedListener
                isPlayerPrepared = true
                val speed = _uiState.value.playbackSpeed
                if (speed != 1.0f) {
                    runCatching { mp.playbackParams = PlaybackParams().setSpeed(speed) }
                }
                val resolvedDuration = mp.duration.toLong().coerceAtLeast(track.durationMs)
                val maxSeek = (resolvedDuration - 1_000L).coerceAtLeast(0L)
                val seekTarget = startPositionMs.coerceIn(0L, maxSeek)
                if (seekTarget > 0L) {
                    runCatching { mp.seekTo(seekTarget.toInt()) }
                }
                attachAudioEffects(mp.audioSessionId)
                mp.start()
                _uiState.update {
                    it.copy(
                        isPlaying = true,
                        durationMs = resolvedDuration,
                        positionMs = seekTarget
                    )
                }
                syncMediaNotification()
                persistStateAsync()
                startTicker()
            }
            player.setOnCompletionListener { onTrackCompleted() }
            player.setOnErrorListener { mp, what, extra ->
                tickerJob?.cancel()
                if (mediaPlayer === mp) {
                    releaseAudioEffects()
                    runCatching { mp.release() }
                    mediaPlayer = null
                    isPlayerPrepared = false
                }
                _uiState.update {
                    it.copy(
                        isPlaying = false,
                        errorMessage = "Unable to play '${track.title}' (code $what/$extra)"
                    )
                }
                syncMediaNotification()
                true
            }
            isPlayerPrepared = false
            mediaPlayer = player
            player.prepareAsync()
        }.onFailure { err ->
            runCatching { player.release() }
            _uiState.update {
                it.copy(
                    isPlaying = false,
                    errorMessage = "Failed to open audio: ${err.localizedMessage ?: "Unknown error"}"
                )
            }
        }
    }

    private fun onTrackCompleted() {
        val state = _uiState.value
        val nextIdx = MusicQueueLogic.nextIndex(
            currentIndex = state.currentQueueIndex,
            queueSize = state.queue.size,
            repeatMode = state.repeatMode,
            shuffle = state.shuffleEnabled
        )
        if (nextIdx != null) {
            val nextTrack = state.queue[nextIdx]
            _uiState.update { it.copy(currentQueueIndex = nextIdx, positionMs = 0L) }
            startMediaPlayer(nextTrack)
        } else {
            tickerJob?.cancel()
            _uiState.update { it.copy(isPlaying = false, positionMs = 0L) }
            syncMediaNotification()
        }
    }

    fun play() {
        if (!_uiState.value.isPlaying) {
            togglePlayPause()
        }
    }

    fun handleExternalAction(action: String, seekPositionMs: Long = -1L) {
        if (action == MusicPlaybackService.ACTION_STOP) {
            stopPlayback()
            return
        }
        val stateNow = _uiState.value
        if (initialLoadDone.isCompleted && stateNow.queue.isNotEmpty()) {
            dispatchReadyExternalAction(action, seekPositionMs)
            return
        }
        viewModelScope.launch {
            ensureSessionReadyForExternalAction()
            dispatchReadyExternalAction(action, seekPositionMs)
        }
    }

    private suspend fun ensureSessionReadyForExternalAction() {
        initialLoadDone.await()
        val app = getApplication<Application>()
        val granted = StuffPermissionBroker.hasEffectivePermission(
            app,
            "music",
            Manifest.permission.READ_MEDIA_AUDIO
        )
        if (_uiState.value.hasAudioPermission != granted) {
            _uiState.update { it.copy(hasAudioPermission = granted) }
        }
        val needsScan = granted && _uiState.value.allTracks.none { !it.isImported }
        if (needsScan) {
            val mediaTracks = withContext(Dispatchers.IO) { repository.scanDeviceAudio() }
            val merged = (mediaTracks + importedTracks).distinctBy { it.uriString }
            _uiState.update { state ->
                val restored = MusicNotificationProgress.resolveRestoredQueue(
                    availableTracks = merged,
                    lastTrack = state.currentTrack ?: lastRestoredTrack,
                    lastQueueUris = lastRestoredQueueUris,
                    lastPositionMs = state.positionMs.takeIf { it > 0L } ?: lastRestoredPositionMs
                )
                state.copy(
                    allTracks = merged,
                    queue = if (!state.isPlaying && restored.queue.size > state.queue.size) restored.queue else state.queue,
                    currentQueueIndex = if (!state.isPlaying && restored.queue.size > state.queue.size) restored.currentIndex else state.currentQueueIndex,
                    positionMs = if (state.queue.isEmpty()) restored.positionMs else state.positionMs,
                    durationMs = if (state.queue.isEmpty()) {
                        restored.queue.getOrNull(restored.currentIndex)?.durationMs ?: state.durationMs
                    } else state.durationMs
                )
            }
        } else if (_uiState.value.queue.isEmpty()) {
            val restored = MusicNotificationProgress.resolveRestoredQueue(
                availableTracks = _uiState.value.allTracks,
                lastTrack = lastRestoredTrack,
                lastQueueUris = lastRestoredQueueUris,
                lastPositionMs = lastRestoredPositionMs
            )
            if (restored.queue.isNotEmpty()) {
                _uiState.update { state ->
                    state.copy(
                        queue = restored.queue,
                        currentQueueIndex = restored.currentIndex,
                        positionMs = restored.positionMs,
                        durationMs = restored.queue.getOrNull(restored.currentIndex)?.durationMs ?: state.durationMs
                    )
                }
            }
        }
    }

    private fun dispatchReadyExternalAction(action: String, seekPositionMs: Long) {
        when (action) {
            MusicPlaybackService.ACTION_PLAY_PAUSE -> togglePlayPause()
            MusicPlaybackService.ACTION_NEXT -> skipNext()
            MusicPlaybackService.ACTION_PREV -> skipPrevious()
            MusicPlaybackService.ACTION_SEEK_TO -> if (seekPositionMs >= 0L) seekTo(seekPositionMs)
            MusicPlaybackService.ACTION_SYNC -> syncMediaNotification()
            MusicPlaybackService.ACTION_STOP -> stopPlayback()
        }
    }

    fun togglePlayPause() {
        val player = mediaPlayer
        val state = _uiState.value
        if (player == null || !isPlayerPrepared) {
            state.currentTrack?.let { startMediaPlayer(it, startPositionMs = state.positionMs) }
                ?: state.visibleTracks.firstOrNull()?.let { playTrack(it) }
            return
        }
        if (state.isPlaying) {
            pausedForFocusLoss = false
            pause()
        } else {
            audioManager?.requestAudioFocus(focusRequest)
            runCatching {
                val speed = _uiState.value.playbackSpeed
                if (speed != 1.0f) {
                    player.playbackParams = PlaybackParams().setSpeed(speed)
                }
                player.start()
                _uiState.update { it.copy(isPlaying = true) }
                syncMediaNotification()
                startTicker()
            }.onFailure {
                state.currentTrack?.let { startMediaPlayer(it, startPositionMs = state.positionMs) }
            }
        }
    }

    fun pause() {
        tickerJob?.cancel()
        val finalPos = runCatching { mediaPlayer?.currentPosition?.toLong() }.getOrNull()
        runCatching {
            if (mediaPlayer?.isPlaying == true) {
                mediaPlayer?.pause()
            }
        }
        _uiState.update { state ->
            state.copy(
                isPlaying = false,
                positionMs = finalPos?.let {
                    MusicNotificationProgress.clampPositionMs(it, state.durationMs)
                } ?: state.positionMs
            )
        }
        syncMediaNotification()
        persistStateAsync()
    }

    fun skipNext() {
        val state = _uiState.value
        val nextIdx = MusicQueueLogic.nextIndex(
            currentIndex = state.currentQueueIndex,
            queueSize = state.queue.size,
            repeatMode = if (state.repeatMode == RepeatMode.ONE) RepeatMode.ALL else state.repeatMode,
            shuffle = state.shuffleEnabled
        ) ?: return
        val track = state.queue[nextIdx]
        _uiState.update { it.copy(currentQueueIndex = nextIdx, positionMs = 0L, durationMs = track.durationMs) }
        startMediaPlayer(track)
        persistStateAsync()
    }

    fun skipPrevious() {
        val state = _uiState.value
        if (state.positionMs > 3_000L) {
            seekTo(0L)
            return
        }
        val prevIdx = MusicQueueLogic.previousIndex(
            currentIndex = state.currentQueueIndex,
            queueSize = state.queue.size,
            repeatMode = state.repeatMode
        ) ?: return
        val track = state.queue[prevIdx]
        _uiState.update { it.copy(currentQueueIndex = prevIdx, positionMs = 0L, durationMs = track.durationMs) }
        startMediaPlayer(track)
        persistStateAsync()
    }

    fun seekTo(positionMs: Long) {
        val clamped = positionMs.coerceIn(0L, _uiState.value.durationMs.coerceAtLeast(0L))
        runCatching { mediaPlayer?.seekTo(clamped.toInt()) }
        _uiState.update { it.copy(positionMs = clamped) }
        syncMediaNotification()
        persistStateAsync()
    }

    fun toggleShuffle() {
        _uiState.update { state ->
            val nextShuffle = !state.shuffleEnabled
            if (nextShuffle && state.queue.size > 2) {
                val cur = state.currentTrack
                val rest = state.queue.filterNot { it.uriString == cur?.uriString }.shuffled()
                val rebuilt = if (cur != null) listOf(cur) + rest else rest
                state.copy(shuffleEnabled = true, queue = rebuilt, currentQueueIndex = if (cur != null) 0 else state.currentQueueIndex)
            } else {
                state.copy(shuffleEnabled = nextShuffle)
            }
        }
    }

    fun cycleRepeatMode() {
        _uiState.update { it.copy(repeatMode = it.repeatMode.next()) }
    }

    fun cyclePlaybackSpeed() {
        val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
        val current = _uiState.value.playbackSpeed
        val idx = speeds.indexOfFirst { it == current }
        val next = speeds[(idx + 1) % speeds.size]
        _uiState.update { it.copy(playbackSpeed = next) }
        runCatching {
            mediaPlayer?.let { mp ->
                if (_uiState.value.isPlaying) {
                    mp.playbackParams = PlaybackParams().setSpeed(next)
                }
            }
        }
        syncMediaNotification()
    }

    fun createPlaylist(name: String) {
        val clean = name.trim()
        if (clean.isEmpty()) return
        val pl = MusicPlaylist(id = UUID.randomUUID().toString(), name = clean)
        _uiState.update { it.copy(playlists = it.playlists + pl) }
        persistStateAsync()
    }

    fun deletePlaylist(playlistId: String) {
        _uiState.update { state ->
            state.copy(playlists = state.playlists.filterNot { it.id == playlistId })
        }
        persistStateAsync()
    }

    fun addTrackToPlaylist(playlistId: String, track: AudioTrack) {
        _uiState.update { state ->
            val updated = state.playlists.map { pl ->
                if (pl.id == playlistId && track.uriString !in pl.trackUris) {
                    pl.copy(trackUris = pl.trackUris + track.uriString)
                } else pl
            }
            state.copy(playlists = updated)
        }
        persistStateAsync()
    }

    fun removeTrackFromPlaylist(playlistId: String, uriString: String) {
        _uiState.update { state ->
            val updated = state.playlists.map { pl ->
                if (pl.id == playlistId) {
                    pl.copy(trackUris = pl.trackUris.filterNot { it == uriString })
                } else pl
            }
            state.copy(playlists = updated)
        }
        persistStateAsync()
    }

    fun dismissError() {
        _uiState.update { it.copy(errorMessage = null) }
    }

    private fun persistStateAsync() {
        val state = _uiState.value
        val lastTrack = state.currentTrack ?: lastRestoredTrack
        val lastQueueUris = if (state.queue.isNotEmpty()) {
            state.queue.map { it.uriString }.take(200)
        } else {
            lastRestoredQueueUris
        }
        val lastPos = if (state.currentTrack != null) state.positionMs else lastRestoredPositionMs
        lastRestoredTrack = lastTrack
        lastRestoredQueueUris = lastQueueUris
        lastRestoredPositionMs = lastPos
        viewModelScope.launch(Dispatchers.IO) {
            repository.savePersistedState(
                playlists = state.playlists,
                importedTracks = importedTracks,
                favoriteUris = state.favoriteUris,
                eqPreset = state.eqPreset,
                lastTrack = lastTrack,
                lastQueueUris = lastQueueUris,
                lastPositionMs = lastPos
            )
        }
    }

    private fun startTicker() {
        tickerJob?.cancel()
        tickerJob = viewModelScope.launch {
            var sinceSync = 0L
            var sinceStats = 0L
            while (_uiState.value.isPlaying) {
                val mp = mediaPlayer ?: break
                val track = _uiState.value.currentTrack
                if (track != null && track.uriString != lastRecordedPlayUri) {
                    lastRecordedPlayUri = track.uriString
                    withContext(Dispatchers.IO) {
                        _listeningStats.value = statsStore.recordTrackPlay(track)
                    }
                }
                val pos = runCatching { mp.currentPosition.toLong() }.getOrDefault(_uiState.value.positionMs)
                _uiState.update { it.copy(positionMs = pos) }
                // The notification and the home card used to keep the position from the last
                // play/pause tap, so the seekbar drifted away from what was actually playing.
                sinceSync += 250L
                sinceStats += 250L
                if (sinceSync >= 1_000L) {
                    sinceSync = 0L
                    syncMediaNotification()
                }
                if (sinceStats >= 5_000L) {
                    sinceStats = 0L
                    withContext(Dispatchers.IO) {
                        _listeningStats.value = statsStore.recordListeningSeconds(5)
                    }
                }
                delay(250L)
            }
        }
    }

    /** Full stop, used by the notification's dismiss and stop actions. */
    fun stopPlayback() {
        stopFromService()
        val svc = playbackService
        if (svc != null) {
            svc.stopNotificationAndSession()
            svc.stopSelf()
            return
        }
        val app = getApplication<Application>()
        runCatching {
            app.startService(
                Intent(app, MusicPlaybackService::class.java).apply {
                    action = MusicPlaybackService.ACTION_STOP
                }
            )
        }
    }

    /** Stops playback without re-sending ACTION_STOP to the service. */
    fun stopFromService() {
        pausedForFocusLoss = false
        tickerJob?.cancel()
        stopMediaPlayerOnly()
        _uiState.update { it.copy(isPlaying = false, positionMs = 0L) }
        val app = getApplication<Application>()
        StuffLiveCardStore.updateMusic(app, null, null, false, null)
        persistStateAsync()
    }

    private fun stopMediaPlayerOnly() {
        tickerJob?.cancel()
        releaseAudioEffects()
        isPlayerPrepared = false
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
    }

    private fun syncMediaNotification() {
        val state = _uiState.value
        val track = state.currentTrack ?: return
        val app = getApplication<Application>()
        val artColor = TrackArtColors.cachedArgb(app, track.albumArtUri)
        StuffLiveCardStore.updateMusic(app, track.title, track.artist, state.isPlaying, artColor)
        runCatching {
            val svc = playbackService
            if (svc == null) {
                app.startForegroundService(
                    Intent(app, MusicPlaybackService::class.java).apply {
                        action = MusicPlaybackService.ACTION_SYNC
                    }
                )
            } else {
                svc.updatePlaybackNotification(
                    title = track.title,
                    artist = track.artist,
                    album = track.album,
                    trackUri = track.uriString,
                    albumArtUri = track.albumArtUri,
                    isPlaying = state.isPlaying,
                    positionMs = state.positionMs,
                    durationMs = state.durationMs,
                    playbackSpeed = state.playbackSpeed
                )
            }
        }
    }

    override fun onCleared() {
        sleepTimerJob?.cancel()
        stopMediaPlayerOnly()
        audioManager?.abandonAudioFocusRequest(focusRequest)
        runCatching { getApplication<Application>().unregisterReceiver(controlReceiver) }
        if (serviceBound) {
            runCatching { getApplication<Application>().unbindService(serviceConnection) }
            serviceBound = false
        }
        super.onCleared()
    }
}
