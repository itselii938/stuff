package com.eli.sms.ui

import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.VibrationEffect
import android.os.VibratorManager
import android.provider.Settings
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import androidx.compose.material3.TextButton
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

fun performSmsHaptic(context: Context, enabled: Boolean, heavy: Boolean = false) {
    if (!enabled) return
    val performed = runCatching {
        val decor = (context as? android.app.Activity)?.window?.decorView ?: return@runCatching false
        val constant = if (heavy) {
            android.view.HapticFeedbackConstants.LONG_PRESS
        } else {
            android.view.HapticFeedbackConstants.KEYBOARD_TAP
        }
        decor.performHapticFeedback(
            constant,
            android.view.HapticFeedbackConstants.FLAG_IGNORE_VIEW_SETTING
        )
    }.getOrDefault(false)
    if (!performed) {
        runCatching {
            val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            val vib = vm?.defaultVibrator ?: return
            if (!vib.hasVibrator()) return
            val effect = if (heavy) {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_HEAVY_CLICK)
            } else {
                VibrationEffect.createPredefined(VibrationEffect.EFFECT_CLICK)
            }
            vib.vibrate(effect)
        }
    }
}

val SMS_REACTION_CHOICES = listOf("👍", "❤️", "😂", "‼️", "❓", "👎")

@Composable
fun SmsReactionRow(
    reactions: List<String>,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    if (reactions.isEmpty()) return
    val counts = remember(reactions) { reactions.groupingBy { it }.eachCount() }
    Row(
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        modifier = modifier.padding(top = 3.dp)
    ) {
        counts.forEach { (emoji, count) ->
            Surface(
                onClick = onClick,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
            ) {
                Text(
                    text = if (count > 1) "$emoji $count" else emoji,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                )
            }
        }
    }
}

@Composable
fun SmsReactionPickerDialog(
    onPick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                SMS_REACTION_CHOICES.forEach { emoji ->
                    Surface(
                        onClick = { onPick(emoji) },
                        shape = CircleShape,
                        color = Color.Transparent,
                        modifier = Modifier.size(40.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(emoji, fontSize = 22.sp)
                        }
                    }
                }
            }
        }
    }
}

data class SmsChatCommand(
    val command: String,
    val description: String,
    val takesArgs: Boolean = false
)

val SMS_CHAT_COMMANDS = listOf(
    SmsChatCommand("/help", "List commands"),
    SmsChatCommand("/schedule", "Send later (e.g. 17:30)", takesArgs = true),
    SmsChatCommand("/pin", "Pin or unpin chat"),
    SmsChatCommand("/mute", "Mute notifications"),
    SmsChatCommand("/lock", "Lock with biometrics"),
    SmsChatCommand("/export", "Export transcript"),
    SmsChatCommand("/archive", "Archive chat"),
    SmsChatCommand("/delete", "Move to Bin"),
    SmsChatCommand("/devmode", "enable or disable developer options", takesArgs = true)
)

@Composable
fun SmsCommandSuggestionsBar(
    inputText: String,
    onSelectCommand: (SmsChatCommand) -> Unit
) {
    val trimmed = inputText.trimStart()
    if (!trimmed.startsWith("/")) return
    val token = trimmed.substringBefore(' ').lowercase(Locale.ROOT)
    val matches = remember(token) {
        SMS_CHAT_COMMANDS.filter { it.command.startsWith(token) || token == "/" }
    }
    AnimatedVisibility(visible = matches.isNotEmpty() && !trimmed.contains(' ')) {
        Surface(
            shape = com.yilai.stuff.core.StuffRadii.largeShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 4.dp,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            LazyColumn(
                modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                contentPadding = PaddingValues(vertical = 2.dp)
            ) {
                items(matches.take(5), key = { it.command }) { cmd ->
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelectCommand(cmd) }
                            .padding(horizontal = 14.dp, vertical = 9.dp)
                    ) {
                        Text(
                            text = cmd.command,
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(12.dp))
                        Text(
                            text = cmd.description,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}

class VoiceRecorderSession(private val context: Context) {
    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    var isRecording: Boolean = false
        private set

    @Suppress("DEPRECATION")
    fun start(): Boolean {
        if (isRecording) return true
        val file = File(context.cacheDir, "voice_${System.currentTimeMillis()}.m4a")
        return runCatching {
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(96_000)
            mr.setAudioSamplingRate(44_100)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            outputFile = file
            isRecording = true
            true
        }.getOrElse {
            runCatching { file.delete() }
            false
        }
    }

    fun amplitudeNormalized(): Float {
        if (!isRecording) return 0f
        return runCatching {
            val raw = recorder?.maxAmplitude ?: 0
            (raw / 24_000f).coerceIn(0.08f, 1f)
        }.getOrDefault(0.1f)
    }

    fun stop(): File? {
        if (!isRecording) return null
        isRecording = false
        val mr = recorder
        val file = outputFile
        recorder = null
        outputFile = null
        runCatching {
            mr?.stop()
        }
        runCatching { mr?.release() }
        return if (file != null && file.exists() && file.length() > 512L) {
            file
        } else {
            runCatching { file?.delete() }
            null
        }
    }

    fun cancel() {
        isRecording = false
        runCatching { recorder?.stop() }
        runCatching { recorder?.release() }
        recorder = null
        runCatching { outputFile?.delete() }
        outputFile = null
    }
}

@Composable
fun SmsVoiceRecordingBar(
    session: VoiceRecorderSession,
    accentColor: Color,
    onCancel: () -> Unit,
    onSend: () -> Unit
) {
    val amplitudes = remember { mutableStateListOf<Float>() }
    var elapsedMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(session) {
        val started = System.currentTimeMillis()
        while (true) {
            amplitudes.add(session.amplitudeNormalized())
            if (amplitudes.size > 40) amplitudes.removeAt(0)
            elapsedMs = System.currentTimeMillis() - started
            delay(80L)
        }
    }

    Surface(
        tonalElevation = 3.dp,
        shape = com.yilai.stuff.core.StuffRadii.largeShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
        ) {
            IconButton(onClick = onCancel) {
                Icon(Icons.Rounded.Close, contentDescription = "Cancel recording")
            }
            Text(
                text = formatVoiceMillis(elapsedMs),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = accentColor,
                modifier = Modifier.padding(end = 8.dp)
            )
            Canvas(
                modifier = Modifier
                    .weight(1f)
                    .height(28.dp)
            ) {
                val barCount = 40
                val step = size.width / barCount
                val barW = (step * 0.56f).coerceAtLeast(2f)
                val offset = barCount - amplitudes.size
                amplitudes.forEachIndexed { idx, amp ->
                    val h = (amp * size.height).coerceAtLeast(4f)
                    val x = (idx + offset) * step
                    val y = (size.height - h) / 2f
                    drawRoundRect(
                        color = accentColor,
                        topLeft = Offset(x, y),
                        size = Size(barW, h),
                        cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                onClick = onSend,
                shape = CircleShape,
                color = accentColor,
                contentColor = Color.White,
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Rounded.Check, contentDescription = "Attach voice note", modifier = Modifier.size(18.dp))
                }
            }
        }
    }
}

@Composable
fun SmsAudioBubble(
    uriString: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(false) }
    var durationMs by remember { mutableIntStateOf(0) }
    var positionMs by remember { mutableIntStateOf(0) }
    val playerHolder = remember { arrayOfNulls<MediaPlayer>(1) }

    DisposableEffect(uriString) {
        onDispose {
            runCatching { playerHolder[0]?.release() }
            playerHolder[0] = null
        }
    }

    LaunchedEffect(uriString) {
        val resolved = withContext(Dispatchers.IO) {
            runCatching {
                val probe = MediaPlayer()
                try {
                    probe.setDataSource(context, Uri.parse(uriString))
                    probe.prepare()
                    probe.duration
                } finally {
                    probe.release()
                }
            }.getOrDefault(0)
        }
        if (resolved > 0) durationMs = resolved
    }

    LaunchedEffect(isPlaying) {
        while (isPlaying) {
            val mp = playerHolder[0]
            if (mp != null) {
                positionMs = runCatching { mp.currentPosition }.getOrDefault(positionMs)
                if (!mp.isPlaying) isPlaying = false
            }
            delay(100L)
        }
    }

    val bars = remember(uriString) {
        val h = uriString.hashCode()
        List(28) { i -> 0.25f + (((h ushr (i % 16)) and 0x7) / 10f) }
    }
    val fraction = if (durationMs > 0) (positionMs.toFloat() / durationMs).coerceIn(0f, 1f) else 0f

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 2.dp)
    ) {
        Surface(
            onClick = {
                val cur = playerHolder[0]
                if (isPlaying && cur != null) {
                    runCatching { cur.pause() }
                    isPlaying = false
                } else if (cur != null) {
                    runCatching { cur.start() }
                    isPlaying = true
                } else {
                    runCatching {
                        val mp = MediaPlayer().apply {
                            setDataSource(context, Uri.parse(uriString))
                            setOnPreparedListener { prepared ->
                                if (playerHolder[0] === prepared) {
                                    durationMs = prepared.duration.coerceAtLeast(1)
                                    prepared.start()
                                    isPlaying = true
                                } else {
                                    runCatching { prepared.release() }
                                }
                            }
                            setOnCompletionListener {
                                isPlaying = false
                                positionMs = 0
                            }
                            setOnErrorListener { failed, _, _ ->
                                if (playerHolder[0] === failed) {
                                    playerHolder[0] = null
                                }
                                runCatching { failed.release() }
                                isPlaying = false
                                true
                            }
                            prepareAsync()
                        }
                        playerHolder[0] = mp
                    }
                }
            },
            shape = CircleShape,
            color = tint.copy(alpha = 0.2f),
            modifier = Modifier.size(36.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = if (isPlaying) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                    contentDescription = if (isPlaying) "Pause voice clip" else "Play voice clip",
                    tint = tint
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Canvas(
            modifier = Modifier
                .weight(1f)
                .height(24.dp)
        ) {
            val step = size.width / bars.size
            val barW = (step * 0.55f).coerceAtLeast(2f)
            bars.forEachIndexed { i, amp ->
                val h = (amp * size.height).coerceAtLeast(4f)
                val x = i * step
                val y = (size.height - h) / 2f
                val active = (i.toFloat() / bars.size) <= fraction
                drawRoundRect(
                    color = if (active) tint else tint.copy(alpha = 0.35f),
                    topLeft = Offset(x, y),
                    size = Size(barW, h),
                    cornerRadius = CornerRadius(barW / 2f, barW / 2f)
                )
            }
        }
        Spacer(Modifier.width(8.dp))
        Text(
            text = formatVoiceMillis(if (isPlaying || positionMs > 0) positionMs.toLong() else durationMs.toLong()),
            style = MaterialTheme.typography.labelSmall,
            color = tint
        )
    }
}

private fun formatVoiceMillis(millis: Long): String {
    val safe = millis.coerceAtLeast(0L)
    val mins = TimeUnit.MILLISECONDS.toMinutes(safe)
    val secs = TimeUnit.MILLISECONDS.toSeconds(safe) % 60
    return String.format(Locale.UK, "%d:%02d", mins, secs)
}

@Composable
fun SmsImageViewer(imageUri: String, onDismiss: () -> Unit) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offsetX by remember { mutableFloatStateOf(0f) }
    var offsetY by remember { mutableFloatStateOf(0f) }
    var dismissOffset by remember { mutableFloatStateOf(0f) }

    val animatedDismissY by animateFloatAsState(
        targetValue = dismissOffset,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label = "viewer_dismiss"
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = (1f - (dismissOffset / 900f)).coerceIn(0.25f, 1f)))
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        scale = (scale * zoom).coerceIn(1f, 5f)
                        if (scale > 1f) {
                            offsetX += pan.x
                            offsetY += pan.y
                        } else {
                            offsetX = 0f
                            offsetY = 0f
                        }
                    }
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDrag = { change, drag ->
                            change.consume()
                            if (scale <= 1.02f) {
                                dismissOffset = (dismissOffset + drag.y).coerceAtLeast(0f)
                            } else {
                                offsetX += drag.x
                                offsetY += drag.y
                            }
                        },
                        onDragEnd = {
                            if (dismissOffset > 280f) onDismiss() else dismissOffset = 0f
                        }
                    )
                }
        ) {
            AsyncImage(
                model = imageUri,
                contentDescription = "Fullscreen image",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .offset { IntOffset(offsetX.roundToInt(), (offsetY + animatedDismissY).roundToInt()) }
                    .graphicsLayer(scaleX = scale, scaleY = scale)
            )
            IconButton(
                onClick = onDismiss,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
                    .background(Color.Black.copy(alpha = 0.55f), CircleShape)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = "Close", tint = Color.White)
            }
        }
    }
}

@Composable
fun SmsChatLockGate(
    contactTitle: String,
    onUnlocked: () -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val activity = context as? FragmentActivity
    val lifecycleOwner = LocalLifecycleOwner.current
    var statusError by remember { mutableStateOf<String?>(null) }
    var needsSetup by remember { mutableStateOf(false) }
    var autoPrompted by remember { mutableStateOf(false) }
    val authenticators = BiometricManager.Authenticators.BIOMETRIC_WEAK or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun triggerPrompt() {
        if (activity == null) {
            statusError = "Can't verify identity in this window."
            return
        }
        when (BiometricManager.from(context).canAuthenticate(authenticators)) {
            BiometricManager.BIOMETRIC_SUCCESS -> Unit
            BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> {
                needsSetup = true
                statusError = "No screen lock set up. Add a PIN or fingerprint first."
                return
            }
            else -> {
                statusError = "Screen lock is unavailable right now. Try again."
                return
            }
        }
        needsSetup = false
        statusError = null
        val executor = ContextCompat.getMainExecutor(context)
        val prompt = BiometricPrompt(
            activity,
            executor,
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    onUnlocked()
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    when (errorCode) {
                        BiometricPrompt.ERROR_CANCELED,
                        BiometricPrompt.ERROR_USER_CANCELED,
                        BiometricPrompt.ERROR_NEGATIVE_BUTTON -> statusError = null
                        BiometricPrompt.ERROR_NO_BIOMETRICS,
                        BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL -> {
                            needsSetup = true
                            statusError = "No screen lock set up. Add a PIN or fingerprint first."
                        }
                        BiometricPrompt.ERROR_HW_UNAVAILABLE,
                        BiometricPrompt.ERROR_HW_NOT_PRESENT ->
                            statusError = "Screen lock is unavailable right now. Try again."
                        else -> statusError = errString.toString().ifBlank { "Couldn't verify. Try again." }
                    }
                }
            }
        )
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle("Unlock chat")
            .setSubtitle(contactTitle)
            .setAllowedAuthenticators(authenticators)
            .build()
        runCatching { prompt.authenticate(info) }.onFailure {
            statusError = "Couldn't open the identity check. Try again."
        }
    }

    LaunchedEffect(Unit) {
        lifecycleOwner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!autoPrompted) {
                autoPrompted = true
                triggerPrompt()
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        IconButton(
            onClick = onCancel,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(8.dp)
        ) {
            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
            modifier = Modifier
                .align(Alignment.Center)
                .padding(24.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                modifier = Modifier.size(72.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(34.dp)
                    )
                }
            }
            Text(
                text = "Locked conversation",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Verify your identity to view messages with $contactTitle.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            statusError?.let { err ->
                Text(err, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(4.dp))
            if (needsSetup) {
                Button(onClick = {
                    val intent = Intent(Settings.ACTION_BIOMETRIC_ENROLL).apply {
                        putExtra(Settings.EXTRA_BIOMETRIC_AUTHENTICATORS_ALLOWED, authenticators)
                    }
                    runCatching { context.startActivity(intent) }.onFailure {
                        runCatching { context.startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS)) }
                    }
                }) {
                    Text("Set up screen lock")
                }
                TextButton(onClick = { triggerPrompt() }) {
                    Text("Unlock")
                }
            } else {
                Button(onClick = { triggerPrompt() }) {
                    Text("Unlock")
                }
            }
        }
    }
}
