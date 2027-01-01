package com.eli.recorder

import android.Manifest
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.kit.StuffType
import com.yilai.stuff.core.rememberStuffPermissionLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale


@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RecorderAppRoot() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val recDir = remember { File(context.filesDir, "recordings").apply { mkdirs() } }
    val dateFormat = remember { SimpleDateFormat("d MMM, HH:mm", Locale.UK) }

    fun loadMemosSync(): List<VoiceMemo> = recDir.listFiles()
        ?.filter { it.isFile && it.extension.lowercase(Locale.ROOT) in setOf("m4a", "mp4", "aac") && it.length() > 0L }
        ?.sortedByDescending { it.lastModified() }
        ?.map {
            val dur = runCatching { AudioTrimmer.getDurationMs(it.absolutePath) }.getOrDefault(0L).coerceAtLeast(0L)
            VoiceMemo(it.absolutePath, it.nameWithoutExtension, it.length(), it.lastModified(), dur)
        }
        .orEmpty()

    var hasMicPermission by remember {
        mutableStateOf(
            StuffPermissionBroker.hasEffectivePermission(context, "recorder", Manifest.permission.RECORD_AUDIO)
        )
    }
    val micLauncher = rememberStuffPermissionLauncher("recorder") { hasMicPermission = it }

    var memos by remember { mutableStateOf<List<VoiceMemo>>(emptyList()) }
    val completedVersion by RecorderForegroundService.completedVersion.collectAsState()
    val serviceError by RecorderForegroundService.errorMessage.collectAsState()
    LaunchedEffect(completedVersion) {
        memos = withContext(Dispatchers.IO) { loadMemosSync() }
    }
    LaunchedEffect(serviceError) {
        val msg = serviceError ?: return@LaunchedEffect
        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
        RecorderForegroundService.clearError()
    }
    val isRecording by RecorderForegroundService.isRecording.collectAsState()
    val isPaused by RecorderForegroundService.isPaused.collectAsState()
    val elapsedMs by RecorderForegroundService.elapsedMs.collectAsState()
    val currentAmp by RecorderForegroundService.amplitude.collectAsState()
    val waveBars = remember { mutableStateListOf<Float>() }

    var playingPath by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var renamingMemo by remember { mutableStateOf<VoiceMemo?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var trimmingMemo by remember { mutableStateOf<VoiceMemo?>(null) }
    var deletingMemo by remember { mutableStateOf<VoiceMemo?>(null) }
    var trimDurationMs by remember { mutableLongStateOf(0L) }
    var trimRange by remember { mutableStateOf(0f..1f) }
    var isTrimming by remember { mutableStateOf(false) }

    val filteredMemos = remember(memos, searchQuery) {
        val q = searchQuery.trim()
        if (q.isEmpty()) memos else memos.filter { it.name.contains(q, ignoreCase = true) }
    }

    fun stopPlayback() {
        runCatching { mediaPlayer?.stop() }
        runCatching { mediaPlayer?.release() }
        mediaPlayer = null
        playingPath = null
    }

    fun startRecording() {
        if (!hasMicPermission) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        stopPlayback()
        waveBars.clear()
        RecorderForegroundService.start(context)
    }

    fun stopRecording() {
        RecorderForegroundService.stop(context)
    }

    LaunchedEffect(elapsedMs, isRecording, isPaused) {
        if (!isRecording) {
            waveBars.clear()
        } else if (!isPaused) {
            waveBars.add(currentAmp)
            if (waveBars.size > 40) waveBars.removeAt(0)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            stopPlayback()
        }
    }

    com.yilai.stuff.kit.StuffMiniAppScreen(
        title = "Recorder",
        subtitle = when {
            isRecording && isPaused -> "Paused"
            isRecording -> "Recording"
            filteredMemos.isEmpty() -> if (searchQuery.isBlank()) "No recordings" else "No matches"
            else -> "${filteredMemos.size} recordings"
        },
        search = com.yilai.stuff.kit.StuffSearchSpec(
            query = searchQuery,
            onQueryChange = { searchQuery = it },
            placeholder = "Search recordings"
        ),
        listContent = {
            if (!hasMicPermission) {
                item(key = "mic") {
                    com.yilai.stuff.kit.StuffStateView(
                        state = com.yilai.stuff.kit.StuffScreenState.Denied(
                            message = "Recorder needs the microphone",
                            onGrant = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }
                        ),
                        compact = true
                    )
                }
            }
            item(key = "deck") {
                Card(
                    shape = com.yilai.stuff.core.StuffRadii.largeShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = RecorderLogic.formatElapsed(elapsedMs),
                            fontSize = 34.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (isRecording) {
                            Spacer(Modifier.height(12.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth().height(48.dp),
                                horizontalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterHorizontally),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                waveBars.forEach { level ->
                                    Box(
                                        modifier = Modifier
                                            .width(4.dp)
                                            .height((level * 44).dp.coerceAtLeast(4.dp))
                                            .clip(com.yilai.stuff.core.StuffRadii.smallShape)
                                            .background(MaterialTheme.colorScheme.primary)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(18.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(20.dp), verticalAlignment = Alignment.CenterVertically) {
                            if (isRecording) {
                                IconButton(
                                    onClick = {
                                        if (isPaused) {
                                            RecorderForegroundService.resume(context)
                                        } else {
                                            RecorderForegroundService.pause(context)
                                        }
                                    },
                                    modifier = Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceContainerHigh)
                                ) {
                                    Icon(
                                        if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.Pause,
                                        contentDescription = if (isPaused) "Resume" else "Pause"
                                    )
                                }
                                IconButton(
                                    onClick = { stopRecording() },
                                    modifier = Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error)
                                ) {
                                    Icon(Icons.Rounded.Stop, contentDescription = "Stop", tint = MaterialTheme.colorScheme.onError, modifier = Modifier.size(30.dp))
                                }
                            } else {
                                IconButton(
                                    onClick = { runCatching { startRecording() } },
                                    modifier = Modifier.size(64.dp).clip(CircleShape).background(MaterialTheme.colorScheme.error)
                                ) {
                                    Icon(Icons.Rounded.Mic, contentDescription = "Record", tint = MaterialTheme.colorScheme.onError, modifier = Modifier.size(30.dp))
                                }
                            }
                        }
                    }
                }
            }
            if (filteredMemos.isEmpty()) {
                item(key = "empty") {
                    com.yilai.stuff.kit.StuffStateView(
                        state = com.yilai.stuff.kit.StuffScreenState.Empty(
                            glyph = Icons.Rounded.Mic,
                            message = if (searchQuery.isBlank()) {
                                "Nothing recorded yet"
                            } else {
                                "No recording matches that"
                            },
                            actionLabel = if (searchQuery.isBlank()) "Start recording" else null,
                            onAction = if (searchQuery.isBlank()) {
                                { startRecording() }
                            } else {
                                null
                            }
                        )
                    )
                }
            } else {
                items(filteredMemos, key = { it.path }) { memo ->
                    val isPlayingThis = playingPath == memo.path
                    var rowMenu by remember(memo.path) { mutableStateOf(false) }
                    val durPart = if (memo.durationMs > 0L) {
                        "${RecorderLogic.formatElapsed(memo.durationMs)}  •  "
                    } else {
                        ""
                    }
                    com.yilai.stuff.kit.StuffListRow(
                        title = memo.name,
                        subtitle = "$durPart${RecorderLogic.formatSize(memo.sizeBytes)}  •  " +
                            dateFormat.format(Date(memo.lastModifiedMs)),
                        selected = isPlayingThis,
                        leading = {
                            Icon(
                                imageVector = if (isPlayingThis) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                        },
                        trailing = {
                            Box {
                                com.yilai.stuff.core.StuffGlassIconButton(
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = "Recording actions",
                                    onClick = { rowMenu = true }
                                )
                                DropdownMenu(
                                    expanded = rowMenu,
                                    onDismissRequest = { rowMenu = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Rename") },
                                        onClick = {
                                            rowMenu = false
                                            renamingMemo = memo
                                            renameDraft = memo.name
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Trim") },
                                        onClick = {
                                            rowMenu = false
                                            if (isPlayingThis) stopPlayback()
                                            scope.launch {
                                                val dur = withContext(Dispatchers.IO) {
                                                    AudioTrimmer.getDurationMs(memo.path)
                                                }
                                                if (dur < 500L) {
                                                    Toast.makeText(
                                                        context,
                                                        "Recording too short to trim",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                } else {
                                                    trimDurationMs = dur
                                                    trimRange = 0f..1f
                                                    trimmingMemo = memo
                                                }
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Share") },
                                        onClick = {
                                            rowMenu = false
                                            runCatching {
                                                val uri = FileProvider.getUriForFile(
                                                    context,
                                                    "${context.packageName}.fileprovider",
                                                    File(memo.path)
                                                )
                                                val share = Intent(Intent.ACTION_SEND).apply {
                                                    type = "audio/mp4"
                                                    putExtra(Intent.EXTRA_STREAM, uri)
                                                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                                }
                                                com.yilai.stuff.core.StuffShareSheet.shareIntent(
                                                    context,
                                                    share,
                                                    "Share Voice Memo"
                                                )
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete") },
                                        onClick = {
                                            rowMenu = false
                                            deletingMemo = memo
                                        }
                                    )
                                }
                            }
                        },
                        onClick = {
                            if (isPlayingThis) {
                                stopPlayback()
                            } else {
                                stopPlayback()
                                val mp = MediaPlayer()
                                mediaPlayer = mp
                                playingPath = memo.path
                                val started = runCatching {
                                    mp.setDataSource(memo.path)
                                    mp.setOnCompletionListener {
                                        if (mediaPlayer === mp) stopPlayback()
                                    }
                                    mp.setOnErrorListener { _, _, _ ->
                                        if (mediaPlayer === mp) stopPlayback()
                                        Toast.makeText(
                                            context,
                                            "Unable to play this recording",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                        true
                                    }
                                    mp.setOnPreparedListener { prepared ->
                                        if (mediaPlayer === prepared) {
                                            prepared.start()
                                        }
                                    }
                                    mp.prepareAsync()
                                }.isSuccess
                                if (!started) {
                                    stopPlayback()
                                    Toast.makeText(
                                        context,
                                        "Unable to play this recording",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    )
                }
            }
        }
    )

    deletingMemo?.let { memo ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { deletingMemo = null },
            title = "Delete ${memo.name}?",
            message = "The recording is removed from this device.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                if (playingPath == memo.path) stopPlayback()
                deletingMemo = null
                scope.launch {
                    memos = withContext(Dispatchers.IO) {
                        File(memo.path).delete()
                        loadMemosSync()
                    }
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { deletingMemo = null },
        )
    }

    // Rename Recording Dialog
    renamingMemo?.let { target ->
        val validRename = renameDraft.trim().let { it.isNotBlank() && it.any { ch -> ch != '.' } }
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { renamingMemo = null },
            title = "Rename recording",
            primaryLabel = "Save",
            primaryEnabled = validRename,
            onPrimaryClick = {
                val sanitized = RecorderLogic.sanitizeFilename(renameDraft)
                if (!validRename || sanitized.isBlank() || sanitized.all { it == '.' }) return@StuffPopup
                val src = File(target.path)
                val dst = File(src.parentFile, "$sanitized.${src.extension}")
                if (dst.exists() && dst.absolutePath != src.absolutePath) {
                    Toast.makeText(context, "A recording with that name already exists", Toast.LENGTH_SHORT).show()
                    return@StuffPopup
                }
                if (playingPath == target.path) stopPlayback()
                scope.launch {
                    val ok = withContext(Dispatchers.IO) { src.renameTo(dst) }
                    if (ok) {
                        memos = withContext(Dispatchers.IO) { loadMemosSync() }
                        renamingMemo = null
                    } else {
                        Toast.makeText(context, "Unable to rename recording", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { renamingMemo = null },
        ) {
            OutlinedTextField(
                value = renameDraft,
                onValueChange = { renameDraft = it },
                singleLine = true,
                label = { Text("Name") },
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    // Trim Recording Dialog
    trimmingMemo?.let { target ->
        val startMs = (trimRange.start * trimDurationMs).toLong()
        val endMs = (trimRange.endInclusive * trimDurationMs).toLong()
        var isPreviewPlaying by remember(target.path) { mutableStateOf(false) }
        var previewPosMs by remember(target.path) { mutableLongStateOf(startMs) }
        val previewPlayer = remember(target.path) { MediaPlayer() }

        fun stopPreview() {
            runCatching {
                if (previewPlayer.isPlaying) previewPlayer.stop()
                previewPlayer.reset()
            }
            isPreviewPlaying = false
            previewPosMs = startMs
        }

        DisposableEffect(target.path) {
            onDispose {
                runCatching { previewPlayer.stop() }
                runCatching { previewPlayer.release() }
            }
        }

        LaunchedEffect(isPreviewPlaying, startMs, endMs) {
            if (!isPreviewPlaying) return@LaunchedEffect
            while (isPreviewPlaying) {
                val pos = runCatching { previewPlayer.currentPosition.toLong() }.getOrDefault(endMs)
                previewPosMs = pos.coerceIn(startMs, endMs)
                if (pos >= endMs) {
                    stopPreview()
                    break
                }
                kotlinx.coroutines.delay(50L)
            }
        }

        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = {
                if (!isTrimming) {
                    stopPreview()
                    trimmingMemo = null
                }
            },
            title = "Trim \"${target.name}\"",
            primaryLabel = if (isTrimming) "Trimming..." else "Save",
            primaryEnabled = !isTrimming && endMs > startMs + 200L,
            onPrimaryClick = {
                stopPreview()
                isTrimming = true
                scope.launch {
                    val src = File(target.path)
                    // Trim into the cache first, then replace the original, so a failed
                    // trim never leaves a half written memo where the recording used to be.
                    val staging = File(context.cacheDir, "recorder_trim_${System.currentTimeMillis()}.m4a")
                    val ok = withContext(Dispatchers.IO) {
                        if (!AudioTrimmer.trimAudio(src, staging, startMs, endMs)) {
                            false
                        } else {
                            runCatching { staging.copyTo(src, overwrite = true) }.isSuccess
                        }
                    }
                    withContext(Dispatchers.IO) { staging.delete() }
                    isTrimming = false
                    if (ok) {
                        memos = withContext(Dispatchers.IO) { loadMemosSync() }
                        trimmingMemo = null
                        Toast.makeText(context, "Trimmed in place", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Unable to trim recording", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            secondaryLabel = "Cancel",
            secondaryEnabled = !isTrimming,
            onSecondaryClick = {
                stopPreview()
                trimmingMemo = null
            },
            dismissOnBackPress = !isTrimming,
            dismissOnScrimClick = !isTrimming,
        ) {
            Text(
                text = "${RecorderLogic.formatElapsed(startMs)} to ${RecorderLogic.formatElapsed(endMs)} (${RecorderLogic.formatElapsed((endMs - startMs).coerceAtLeast(0L))})",
                style = StuffType.body,
                fontWeight = FontWeight.SemiBold
            )
            RangeSlider(
                value = trimRange,
                onValueChange = { r ->
                    if (r.endInclusive - r.start >= 0.02f) {
                        if (isPreviewPlaying) stopPreview()
                        trimRange = r
                        previewPosMs = (r.start * trimDurationMs).toLong()
                    }
                },
                valueRange = 0f..1f
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                OutlinedButton(
                    enabled = !isTrimming && endMs > startMs + 200L,
                    onClick = {
                        if (isPreviewPlaying) {
                            stopPreview()
                        } else {
                            stopPlayback()
                            runCatching {
                                previewPlayer.reset()
                                previewPlayer.setDataSource(target.path)
                                previewPlayer.setOnCompletionListener { stopPreview() }
                                previewPlayer.setOnErrorListener { _, _, _ ->
                                    stopPreview()
                                    Toast.makeText(context, "Unable to preview segment", Toast.LENGTH_SHORT).show()
                                    true
                                }
                                previewPlayer.setOnPreparedListener { mp ->
                                    mp.seekTo(startMs.toInt())
                                    mp.start()
                                    previewPosMs = startMs
                                    isPreviewPlaying = true
                                }
                                previewPlayer.prepareAsync()
                            }.onFailure {
                                stopPreview()
                                Toast.makeText(context, "Unable to preview segment", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) {
                    Icon(
                        imageVector = if (isPreviewPlaying) Icons.Rounded.Stop else Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(if (isPreviewPlaying) "Stop" else "Preview")
                }
                val segLen = (endMs - startMs).coerceAtLeast(1L).toFloat()
                val progress = ((previewPosMs - startMs) / segLen).coerceIn(0f, 1f)
                LinearProgressIndicator(
                    progress = { if (isPreviewPlaying) progress else 0f },
                    modifier = Modifier.weight(1f)
                )
            }
            Text(
                text = "Trims the recording in place. What is outside the selection is gone.",
                style = StuffType.secondary,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
