package com.eli.music

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadata
import android.media.MediaMetadataRetriever
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Binder
import android.os.IBinder
import android.os.SystemClock
import com.yilai.stuff.core.StuffAccent
import com.yilai.stuff.core.StuffHubPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.concurrent.atomic.AtomicLong

/**
 * Foreground MediaSession service for Stuff Music so playback controls appear in
 * the system notification shade and lockscreen with album art and seekbar while switching mini-apps.
 */
class MusicPlaybackService : Service() {

    inner class LocalBinder : Binder() {
        fun getService(): MusicPlaybackService = this@MusicPlaybackService
    }

    private val binder = LocalBinder()
    private var mediaSession: MediaSession? = null
    private var lastArtKey: String? = null
    private var cachedArtBitmap: Bitmap? = null
    private var lastMetadataKey: String? = null

    var onActionPlay: (() -> Unit)? = null
    var onActionPause: (() -> Unit)? = null
    var onActionPlayPause: (() -> Unit)? = null
    var onActionNext: (() -> Unit)? = null
    var onActionPrev: (() -> Unit)? = null
    var onActionSeekTo: ((Long) -> Unit)? = null
    var onActionStop: (() -> Unit)? = null

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var notificationJob: Job? = null
    private val notificationSeq = AtomicLong(0L)
    private var foregroundStarted = false

    override fun onCreate() {
        super.onCreate()
        val nm = getSystemService(NotificationManager::class.java)
        nm?.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ID,
                "Music Playback",
                NotificationManager.IMPORTANCE_LOW
            )
        )
        mediaSession = MediaSession(this, "StuffMusicSession").apply {
            setCallback(object : MediaSession.Callback() {
                override fun onPlay() {
                    (onActionPlay ?: onActionPlayPause)?.invoke()
                }

                override fun onPause() {
                    (onActionPause ?: onActionPlayPause)?.invoke()
                }

                override fun onStop() {
                    onActionStop?.invoke()
                }

                override fun onSkipToNext() {
                    onActionNext?.invoke()
                }

                override fun onSkipToPrevious() {
                    onActionPrev?.invoke()
                }

                override fun onSeekTo(pos: Long) {
                    onActionSeekTo?.invoke(pos)
                }
            })
            isActive = true
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val act = intent?.action
        val vm = MusicViewModel.obtain(application)
        vm.attachPlaybackService(this)
        if (act == null) {
            ensureForegroundPlaceholder()
            if (vm.uiState.value.currentTrack == null) {
                stopNotificationAndSession()
                stopSelf()
            } else {
                vm.handleExternalAction(ACTION_SYNC)
            }
            return START_NOT_STICKY
        }
        when (act) {
            ACTION_PLAY_PAUSE, ACTION_NEXT, ACTION_PREV -> {
                ensureForegroundPlaceholder()
                vm.handleExternalAction(act)
            }
            ACTION_SEEK_TO -> {
                ensureForegroundPlaceholder()
                val posMs = intent.getLongExtra(EXTRA_SEEK_POSITION_MS, -1L)
                if (posMs >= 0L) {
                    vm.handleExternalAction(act, posMs)
                }
            }
            ACTION_SYNC -> {
                ensureForegroundPlaceholder()
                vm.handleExternalAction(ACTION_SYNC)
            }
            ACTION_STOP -> {
                vm.stopFromService()
                stopNotificationAndSession()
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun ensureForegroundPlaceholder() {
        if (foregroundStarted) return
        val contentIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val placeholder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Music")
            .setContentText("Preparing playback")
            .setContentIntent(contentIntent)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .build()
        runCatching {
            startForeground(NOTIFICATION_ID, placeholder)
            foregroundStarted = true
        }
    }

    override fun onBind(intent: Intent?): IBinder = binder

    fun stopNotificationAndSession() {
        lastMetadataKey = null
        mediaSession?.let { session ->
            runCatching {
                session.setPlaybackState(
                    PlaybackState.Builder()
                        .setActions(0L)
                        .setState(PlaybackState.STATE_STOPPED, 0L, 0f, SystemClock.elapsedRealtime())
                        .build()
                )
                session.isActive = false
            }
        }
        com.yilai.stuff.core.StuffLiveCapsuleStore.remove(this, "music")
        foregroundStarted = false
        runCatching { getSystemService(NotificationManager::class.java)?.cancel(NOTIFICATION_ID) }
        runCatching { stopForeground(STOP_FOREGROUND_REMOVE) }
    }

    fun updatePlaybackNotification(
        title: String,
        artist: String,
        album: String,
        trackUri: String,
        albumArtUri: String?,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        playbackSpeed: Float = 1f
    ) {
        val seq = notificationSeq.incrementAndGet()
        notificationJob?.cancel()
        notificationJob = serviceScope.launch {
            val art = resolveArtwork(albumArtUri, trackUri)
            val artArgb = TrackArtColors.resolveAndCacheArgb(this@MusicPlaybackService, albumArtUri)
                ?: TrackArtColors.cachedArgbFromBitmap("embedded|$trackUri", art)
            withContext(Dispatchers.Main) {
                if (seq != notificationSeq.get()) return@withContext
                postPlaybackNotification(
                    title = title,
                    artist = artist,
                    album = album,
                    trackUri = trackUri,
                    albumArtUri = albumArtUri,
                    art = art,
                    artArgb = artArgb,
                    isPlaying = isPlaying,
                    positionMs = positionMs,
                    durationMs = durationMs,
                    playbackSpeed = playbackSpeed
                )
            }
        }
    }

    private fun postPlaybackNotification(
        title: String,
        artist: String,
        album: String,
        trackUri: String,
        albumArtUri: String?,
        art: Bitmap?,
        artArgb: Int?,
        isPlaying: Boolean,
        positionMs: Long,
        durationMs: Long,
        playbackSpeed: Float
    ) {
        val session = mediaSession ?: return
        session.isActive = true
        val clampedPos = MusicNotificationProgress.clampPositionMs(positionMs, durationMs)
        val nextMetadataKey = MusicNotificationProgress.metadataKey(
            title = title,
            artist = artist,
            album = album,
            trackUri = trackUri,
            albumArtUri = albumArtUri,
            durationMs = durationMs
        )
        if (MusicNotificationProgress.shouldPublishMetadata(lastMetadataKey, nextMetadataKey)) {
            val metaBuilder = MediaMetadata.Builder()
                .putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist)
                .putString(MediaMetadata.METADATA_KEY_ALBUM, album)
                .putLong(MediaMetadata.METADATA_KEY_DURATION, durationMs.coerceAtLeast(0L))
            if (art != null) {
                metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, art)
                metaBuilder.putBitmap(MediaMetadata.METADATA_KEY_ART, art)
            }
            session.setMetadata(metaBuilder.build())
            lastMetadataKey = nextMetadataKey
        }

        val stateCode = if (isPlaying) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
        val effectiveSpeed = MusicNotificationProgress.playbackSpeedForState(isPlaying, playbackSpeed)
        session.setPlaybackState(
            PlaybackState.Builder()
                .setActions(
                    PlaybackState.ACTION_PLAY or
                        PlaybackState.ACTION_PAUSE or
                        PlaybackState.ACTION_PLAY_PAUSE or
                        PlaybackState.ACTION_SKIP_TO_NEXT or
                        PlaybackState.ACTION_SKIP_TO_PREVIOUS or
                        PlaybackState.ACTION_SEEK_TO or
                        PlaybackState.ACTION_STOP
                )
                .setState(stateCode, clampedPos, effectiveSpeed, SystemClock.elapsedRealtime())
                .build()
        )

        val accentArgb = MusicNotificationProgress.resolveAccentArgb(
            artArgb = artArgb,
            themePrimaryArgb = themePrimaryFallbackArgb()
        )

        val contentIntent = PendingIntent.getActivity(
            this,
            10,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_NEW_TASK)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val prevPi = actionPendingIntent(ACTION_PREV, 1)
        val playPausePi = actionPendingIntent(ACTION_PLAY_PAUSE, 2)
        val nextPi = actionPendingIntent(ACTION_NEXT, 3)

        val builder = Notification.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle(title)
            .setContentText("$artist • $album")
            .setContentIntent(contentIntent)
            .setColor(accentArgb)
            .setColorized(true)
            .setOnlyAlertOnce(true)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_previous,
                    "Previous",
                    prevPi
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    if (isPlaying) android.R.drawable.ic_media_pause else android.R.drawable.ic_media_play,
                    if (isPlaying) "Pause" else "Play",
                    playPausePi
                ).build()
            )
            .addAction(
                Notification.Action.Builder(
                    android.R.drawable.ic_media_next,
                    "Next",
                    nextPi
                ).build()
            )
            .setStyle(
                Notification.MediaStyle()
                    .setMediaSession(session.sessionToken)
                    .setShowActionsInCompactView(0, 1, 2)
            )
            .setOngoing(isPlaying)
            .setDeleteIntent(actionPendingIntent(ACTION_STOP, 4))
        val total = durationMs.coerceIn(1L, Int.MAX_VALUE.toLong()).toInt()
        val elapsed = clampedPos.coerceIn(0L, total.toLong()).toInt()
        builder.setProgress(total, elapsed, false)
        if (art != null) {
            builder.setLargeIcon(art)
        }

        val notification = builder.build()
        // startForeground is only legal while the app is in the foreground on modern Android.
        // Calling it on every position tick threw once Music was backgrounded, which froze the
        // notification on whatever state it had when the user left the screen.
        if (!foregroundStarted) {
            runCatching {
                startForeground(NOTIFICATION_ID, notification)
                foregroundStarted = true
            }.onFailure {
                runCatching {
                    getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
                }
            }
        } else {
            runCatching {
                getSystemService(NotificationManager::class.java)?.notify(NOTIFICATION_ID, notification)
            }
        }

        com.yilai.stuff.core.StuffLiveCapsuleStore.upsert(
            this,
            com.yilai.stuff.core.StuffLiveCapsule(
                id = "music",
                appId = "music",
                priority = 70,
                title = title.ifBlank { "Music" },
                subtitle = artist,
                badgeText = title.ifBlank { "Music" },
                iconKey = "music",
                accentArgb = accentArgb.toLong() and 0xFFFFFFFFL,
                progress = if (durationMs > 0L) (clampedPos.toFloat() / durationMs).coerceIn(0f, 1f) else null,
                durationMs = durationMs.takeIf { it > 0L },
                positionMs = clampedPos.takeIf { durationMs > 0L },
                positionUpdatedAtMs = System.currentTimeMillis(),
                isRunning = isPlaying,
                actions = listOf(
                    com.yilai.stuff.core.StuffCapsuleAction(
                        id = "prev",
                        label = "Previous",
                        iconKey = "prev",
                        serviceClass = MusicPlaybackService::class.java.name,
                        action = ACTION_PREV
                    ),
                    com.yilai.stuff.core.StuffCapsuleAction(
                        id = "play_pause",
                        label = if (isPlaying) "Pause" else "Play",
                        iconKey = if (isPlaying) "pause" else "play",
                        serviceClass = MusicPlaybackService::class.java.name,
                        action = ACTION_PLAY_PAUSE
                    ),
                    com.yilai.stuff.core.StuffCapsuleAction(
                        id = "next",
                        label = "Next",
                        iconKey = "next",
                        serviceClass = MusicPlaybackService::class.java.name,
                        action = ACTION_NEXT
                    )
                )
            )
        )
    }

    private fun resolveArtwork(albumArtUri: String?, trackUri: String): Bitmap? {
        val cacheKey = "${albumArtUri.orEmpty()}|$trackUri"
        if (lastArtKey == cacheKey && cachedArtBitmap != null) return cachedArtBitmap
        var loaded: Bitmap? = null
        if (!albumArtUri.isNullOrBlank()) {
            val uri = Uri.parse(albumArtUri)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, bounds)
                }
            }
            val opts = BitmapFactory.Options().apply {
                inSampleSize = TrackArtColors.computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_NOTIFICATION_ART_PX)
            }
            loaded = runCatching {
                contentResolver.openInputStream(uri)?.use { input ->
                    BitmapFactory.decodeStream(input, null, opts)
                }
            }.getOrNull()
        }
        if (loaded == null && trackUri.isNotBlank()) {
            val retriever = MediaMetadataRetriever()
            loaded = runCatching {
                retriever.setDataSource(this, Uri.parse(trackUri))
                retriever.embeddedPicture?.let { bytes ->
                    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                    val opts = BitmapFactory.Options().apply {
                        inSampleSize = TrackArtColors.computeInSampleSize(bounds.outWidth, bounds.outHeight, MAX_NOTIFICATION_ART_PX)
                    }
                    BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
                }
            }.getOrNull()
            runCatching { retriever.release() }
        }
        lastArtKey = cacheKey
        cachedArtBitmap = loaded
        return loaded
    }

    private fun themePrimaryFallbackArgb(): Int {
        val accent = runCatching { StuffHubPrefs.refresh(this).accent }.getOrDefault(StuffAccent.PAPER_INK)
        return when (accent) {
            StuffAccent.PAPER_INK -> 0xFF17181A.toInt()
            StuffAccent.COBALT_DEEP -> 0xFF1A3FAE.toInt()
            StuffAccent.RACING_GREEN -> 0xFF1E5B41.toInt()
            StuffAccent.BURNT_EMBER -> 0xFFC24E2F.toInt()
            StuffAccent.OXBLOOD -> 0xFF7C2D3A.toInt()
            StuffAccent.AGED_BRASS -> 0xFF9A6B1F.toInt()
        }
    }

    private fun actionPendingIntent(action: String, reqCode: Int): PendingIntent {
        val intent = Intent(this, MusicPlaybackService::class.java).apply { this.action = action }
        return PendingIntent.getService(
            this,
            reqCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    override fun onDestroy() {
        notificationJob?.cancel()
        serviceScope.cancel()
        MusicViewModel.peek()?.detachPlaybackService(this)
        com.yilai.stuff.core.StuffLiveCapsuleStore.remove(this, "music")
        foregroundStarted = false
        mediaSession?.isActive = false
        mediaSession?.release()
        mediaSession = null
        cachedArtBitmap = null
        super.onDestroy()
    }

    companion object {
        private const val MAX_NOTIFICATION_ART_PX = 512
        const val CHANNEL_ID = "stuff_music_playback"
        const val NOTIFICATION_ID = 4101
        const val ACTION_PLAY_PAUSE = "com.eli.music.ACTION_PLAY_PAUSE"
        const val ACTION_NEXT = "com.eli.music.ACTION_NEXT"
        const val ACTION_PREV = "com.eli.music.ACTION_PREV"
        const val ACTION_SEEK_TO = "com.eli.music.ACTION_SEEK_TO"
        const val ACTION_STOP = "com.eli.music.ACTION_STOP"
        const val ACTION_SYNC = "com.eli.music.ACTION_SYNC"
        const val BROADCAST_CONTROL = "com.eli.music.BROADCAST_CONTROL"
        const val EXTRA_CONTROL_ACTION = "control_action"
        const val EXTRA_SEEK_POSITION_MS = "seek_position_ms"
    }
}
