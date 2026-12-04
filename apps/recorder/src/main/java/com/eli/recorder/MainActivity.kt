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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.StuffThemeHelper
import com.yilai.stuff.core.rememberStuffPermissionLauncher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val scheme = com.yilai.stuff.core.rememberStuffColorScheme(this)
            MaterialTheme(colorScheme = scheme) {
                RecorderAppRoot()
            }
        }
    }
}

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
        ?.map { VoiceMemo(it.absolutePath, it.nameWithoutExtension, it.length(), it.lastModified()) }
        .orEmpty()

    var hasMicPermission by remember {
        mutableStateOf(
            StuffPermissionBroker.hasEffectivePermission(context, "recorder", Manifest.permission.RECORD_AUDIO)
        )
    }
    val micLauncher = rememberStuffPermissionLauncher("recorder") { hasMicPermission = it }

    var memos by remember { mutableStateOf<List<VoiceMemo>>(emptyList()) }
    LaunchedEffect(Unit) {
        memos = withContext(Dispatchers.IO) { loadMemosSync() }
    }
    var isRecording by remember { mutableStateOf(false) }
    var isPaused by remember { mutableStateOf(false) }
    var elapsedMs by remember { mutableLongStateOf(0L) }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    var activeOutFile by remember { mutableStateOf<File?>(null) }
    val waveBars = remember { mutableStateListOf<Float>() }

    var playingPath by remember { mutableStateOf<String?>(null) }
    var mediaPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var renamingMemo by remember { mutableStateOf<VoiceMemo?>(null) }
    var renameDraft by remember { mutableStateOf("") }
    var trimmingMemo by remember { mutableStateOf<VoiceMemo?>(null) }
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
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.UK).format(Date())
        val out = File(recDir, "Memo_$stamp.m4a")
        val mr = MediaRecorder(context)
        try {
            mr.apply {
                setAudioSource(MediaRecorder.AudioSource.MIC)
                setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
                setOutputFile(out.absolutePath)
                prepare()
                start()
            }
            recorder = mr
            activeOutFile = out
            elapsedMs = 0L
            waveBars.clear()
            isRecording = true
            isPaused = false
        } catch (e: Exception) {
            runCatching { mr.release() }
            runCatching { if (out.exists() && out.length() == 0L) out.delete() }
            Toast.makeText(context, "Unable to start recording", Toast.LENGTH_SHORT).show()
        }
    }

    fun stopRecording() {
        val stopOk = runCatching { recorder?.stop() }.isSuccess
        runCatching { recorder?.release() }
        recorder = null
        isRecording = false
        isPaused = false
        val out = activeOutFile
        activeOutFile = null
        scope.launch {
            memos = withContext(Dispatchers.IO) {
                if (!stopOk && out != null && out.exists() && out.length() == 0L) {
                    out.delete()
                }
                loadMemosSync()
            }
        }
    }

    LaunchedEffect(isRecording, isPaused) {
        if (isRecording) {
            com.yilai.stuff.core.StuffLiveCapsuleStore.upsert(
                context,
                com.yilai.stuff.core.StuffLiveCapsule(
                    id = "recorder",
                    appId = "recorder",
                    priority = 90,
                    title = "Recording",
                    subtitle = if (isPaused) "Paused" else "Voice memo",
                    iconKey = "mic",
                    accentArgb = 0xFFFF5A6E,
                    chronometerBaseMs = if (!isPaused) System.currentTimeMillis() - elapsedMs else elapsedMs,
                    chronometerCountDown = false,
                    isRunning = !isPaused
                )
            )
        } else {
            com.yilai.stuff.core.StuffLiveCapsuleStore.remove(context, "recorder")
        }
        while (isRecording && !isPaused) {
            delay(100L)
            elapsedMs += 100L
            val amp = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)
            waveBars.add(RecorderLogic.normalizeAmplitude(amp))
            if (waveBars.size > 40) waveBars.removeAt(0)
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            com.yilai.stuff.core.StuffLiveCapsuleStore.remove(context, "recorder")
            runCatching { recorder?.release() }
            stopPlayback()
        }
    }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                com.yilai.stuff.core.StuffFloatingTopBar(
                    title = "Voice Recorder"
                )
                com.yilai.stuff.core.StuffFloatingSearchBar(
                    query = searchQuery,
                    onQueryChange = { searchQuery = it },
                    placeholder = "Search recordings",
                    modifier = Modifier.padding(horizontal = 16.dp)
                )
            }
        }
    ) { sourceModifier ->
        Column(
            modifier = sourceModifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
                .padding(top = topInset + 124.dp, bottom = bottomInset)
        ) {
            if (!hasMicPermission) {
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
                    modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp)
                ) {
                    Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("Microphone access needed", modifier = Modifier.weight(1f))
                        Button(onClick = { micLauncher.launch(Manifest.permission.RECORD_AUDIO) }) {
                            Text("Grant")
                        }
                    }
                }
            }

            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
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
                                        .clip(RoundedCornerShape(2.dp))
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
                                        runCatching { recorder?.resume() }
                                        isPaused = false
                                    } else {
                                        runCatching { recorder?.pause() }
                                        isPaused = true
                                    }
                                },
                                modifier = Modifier.size(52.dp).clip(CircleShape).background(MaterialTheme.colorScheme.secondaryContainer)
                            ) {
                                Icon(if (isPaused) Icons.Default.PlayArrow else Icons.Default.Pause, contentDescription = "Pause/Resume")
                            }
                            IconButton(
                                onClick = { stopRecording() },
                                modifier = Modifier.size(64.dp).clip(CircleShape).background(Color(0xFFDC2626))
                            ) {
                                Icon(Icons.Default.Stop, contentDescription = "Stop", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                        } else {
                            IconButton(
                                onClick = { runCatching { startRecording() } },
                                modifier = Modifier.size(64.dp).clip(CircleShape).background(Color(0xFFDC2626))
                            ) {
                                Icon(Icons.Default.Mic, contentDescription = "Record", tint = Color.White, modifier = Modifier.size(30.dp))
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(16.dp))
            Text(
                if (searchQuery.isBlank()) "Recordings (${memos.size})" else "Matches (${filteredMemos.size})",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onBackground
            )
            Spacer(Modifier.height(8.dp))

            if (filteredMemos.isEmpty()) {
                Column(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    Text(
                        if (searchQuery.isBlank()) "No recordings" else "No matching recordings",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 6.dp)
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(vertical = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filteredMemos, key = { it.path }) { memo ->
                        val isPlayingThis = playingPath == memo.path
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            tonalElevation = 1.dp,
                            modifier = Modifier.fillMaxWidth().clickable {
                                if (isPlayingThis) {
                                    stopPlayback()
                                } else {
                                    stopPlayback()
                                    val mp = MediaPlayer()
                                    val started = runCatching {
                                        mp.setDataSource(memo.path)
                                        mp.setOnCompletionListener { stopPlayback() }
                                        mp.prepare()
                                        mp.start()
                                    }.isSuccess
                                    if (started) {
                                        mediaPlayer = mp
                                        playingPath = memo.path
                                    } else {
                                        runCatching { mp.release() }
                                        Toast.makeText(context, "Unable to play this recording", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        ) {
                            Row(modifier = Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    if (isPlayingThis) Icons.Default.Pause else Icons.Default.PlayArrow,
                                    contentDescription = "Play",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                                Spacer(Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(memo.name, fontWeight = FontWeight.SemiBold, maxLines = 1)
                                    Text(
                                        "${RecorderLogic.formatSize(memo.sizeBytes)} • ${dateFormat.format(Date(memo.lastModifiedMs))}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        renamingMemo = memo
                                        renameDraft = memo.name
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Edit, contentDescription = "Rename", modifier = Modifier.size(19.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (isPlayingThis) stopPlayback()
                                        scope.launch {
                                            val dur = withContext(Dispatchers.IO) { AudioTrimmer.getDurationMs(memo.path) }
                                            if (dur < 500L) {
                                                Toast.makeText(context, "Recording too short to trim", Toast.LENGTH_SHORT).show()
                                            } else {
                                                trimDurationMs = dur
                                                trimRange = 0f..1f
                                                trimmingMemo = memo
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.ContentCut, contentDescription = "Trim", modifier = Modifier.size(19.dp))
                                }
                                IconButton(
                                    onClick = {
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
                                            com.yilai.stuff.core.StuffShareSheet.shareIntent(context, share, "Share Voice Memo")
                                        }
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.Share, contentDescription = "Share", modifier = Modifier.size(19.dp))
                                }
                                IconButton(
                                    onClick = {
                                        if (isPlayingThis) stopPlayback()
                                        scope.launch {
                                            memos = withContext(Dispatchers.IO) {
                                                File(memo.path).delete()
                                                loadMemosSync()
                                            }
                                        }
                                    },
                                    modifier = Modifier.size(36.dp)
                                ) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(19.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Rename Recording Dialog
    renamingMemo?.let { target ->
        AlertDialog(
            onDismissRequest = { renamingMemo = null },
            title = { Text("Rename recording") },
            text = {
                OutlinedTextField(
                    value = renameDraft,
                    onValueChange = { renameDraft = it },
                    singleLine = true,
                    label = { Text("Name") },
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val sanitized = renameDraft.trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
                        if (sanitized.isBlank()) return@TextButton
                        val src = File(target.path)
                        val dst = File(src.parentFile, "$sanitized.${src.extension}")
                        if (dst.exists() && dst.absolutePath != src.absolutePath) {
                            Toast.makeText(context, "A recording with that name already exists", Toast.LENGTH_SHORT).show()
                            return@TextButton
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
                    }
                ) { Text("Save") }
            },
            dismissButton = {
                TextButton(onClick = { renamingMemo = null }) { Text("Cancel") }
            }
        )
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

        AlertDialog(
            onDismissRequest = {
                if (!isTrimming) {
                    stopPreview()
                    trimmingMemo = null
                }
            },
            title = { Text("Trim \"${target.name}\"") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "${RecorderLogic.formatElapsed(startMs)}  →  ${RecorderLogic.formatElapsed(endMs)}  (${RecorderLogic.formatElapsed((endMs - startMs).coerceAtLeast(0L))})",
                        style = MaterialTheme.typography.titleSmall,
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
                                        previewPlayer.prepare()
                                        previewPlayer.seekTo(startMs.toInt())
                                        previewPlayer.setOnCompletionListener { stopPreview() }
                                        previewPlayer.start()
                                        previewPosMs = startMs
                                        isPreviewPlaying = true
                                    }.onFailure {
                                        stopPreview()
                                        Toast.makeText(context, "Unable to preview segment", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            }
                        ) {
                            Icon(
                                imageVector = if (isPreviewPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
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
                        text = "Saves a lossless trimmed copy next to the original.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !isTrimming && endMs > startMs + 200L,
                    onClick = {
                        stopPreview()
                        isTrimming = true
                        scope.launch {
                            val src = File(target.path)
                            val stamp = SimpleDateFormat("HHmmss", Locale.UK).format(Date())
                            val dst = File(recDir, "${target.name}_trim_$stamp.m4a")
                            val ok = withContext(Dispatchers.IO) {
                                AudioTrimmer.trimAudio(src, dst, startMs, endMs)
                            }
                            isTrimming = false
                            if (ok) {
                                memos = withContext(Dispatchers.IO) { loadMemosSync() }
                                trimmingMemo = null
                                Toast.makeText(context, "Saved trimmed recording", Toast.LENGTH_SHORT).show()
                            } else {
                                Toast.makeText(context, "Unable to trim recording", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                ) { Text(if (isTrimming) "Trimming…" else "Save Copy") }
            },
            dismissButton = {
                TextButton(
                    enabled = !isTrimming,
                    onClick = {
                        stopPreview()
                        trimmingMemo = null
                    }
                ) { Text("Cancel") }
            }
        )
    }
}
