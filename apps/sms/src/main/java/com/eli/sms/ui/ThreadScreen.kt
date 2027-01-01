package com.eli.sms.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.rounded.AddCircleOutline
import androidx.compose.material.icons.rounded.AddReaction
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Call
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.DoneAll
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PlayCircleOutline
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SimCard
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SmallFloatingActionButton
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import coil.compose.AsyncImage
import com.eli.sms.ContactSuggestion
import com.eli.sms.ConversationSummary
import com.eli.sms.DraftAttachment
import com.eli.sms.MessageDeliveryStatus
import com.eli.sms.MmsAttachmentPart
import androidx.compose.material.icons.rounded.Person
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffSearchSpec
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffType
import com.eli.sms.ScheduledSmsItem
import com.eli.sms.SimSubscriptionInfo
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffLiquidGlassSurface
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import com.eli.sms.SmsFormatting
import com.eli.sms.SmsMmsMessage
import com.eli.sms.SmsSettings
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import kotlinx.coroutines.launch
import java.io.File
import java.util.Locale

private const val GROUP_THRESHOLD_MS = 3 * 60 * 1000L

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ThreadScreen(
    title: String,
    subtitle: String,
    photoUri: String?,
    messages: List<SmsMmsMessage>,
    composerText: String,
    composerAttachments: List<DraftAttachment>,
    activeSubscriptions: List<SimSubscriptionInfo>,
    selectedSubscriptionId: Int,
    isSending: Boolean,
    isDefaultSmsApp: Boolean,
    defaultSmsAttempted: Boolean,
    snackbarMessage: String?,
    onBack: () -> Unit,
    onDial: (String) -> Unit,
    onDeleteThread: () -> Unit,
    onRequestDefaultSms: () -> Unit,
    onComposerTextChange: (String) -> Unit,
    onCycleSim: () -> Unit,
    onPickPhotoVideo: () -> Unit,
    onPickFile: () -> Unit,
    onRemoveAttachment: (DraftAttachment) -> Unit,
    onDropAttachmentUri: (Uri) -> Unit = {},
    onSend: () -> Unit,
    onRetryMessage: (SmsMmsMessage) -> Unit,
    onDeleteMessage: (SmsMmsMessage) -> Unit,
    settings: SmsSettings = SmsSettings(),
    onDismissSnackbar: () -> Unit = {},
    isThreadPinned: Boolean = false,
    isThreadMuted: Boolean = false,
    isThreadLocked: Boolean = false,
    conversations: List<ConversationSummary> = emptyList(),
    contactSuggestions: List<ContactSuggestion> = emptyList(),
    onSearchContacts: (String) -> Unit = {},
    messageReactions: Map<String, List<String>> = emptyMap(),
    scheduledMessages: List<ScheduledSmsItem> = emptyList(),
    onTogglePin: () -> Unit = {},
    onToggleMute: () -> Unit = {},
    onToggleLock: () -> Unit = {},
    onToggleArchive: () -> Unit = {},
    onToggleReaction: (SmsMmsMessage, String) -> Unit = { _, _ -> },
    onHeartMessage: (SmsMmsMessage) -> Unit = {},
    onDeleteMessages: (List<SmsMmsMessage>) -> Unit = { list -> list.forEach(onDeleteMessage) },
    onForwardMessages: (targetAddress: String, targetThreadId: Long?, combinedBody: String) -> Unit = { _, _, _ -> },
    onScheduleMessage: (String) -> Unit = {},
    onCancelScheduled: (String) -> Unit = {},
    onSendScheduledNow: (String) -> Unit = {},
    onAddVoiceRecording: (File) -> Unit = {},
    threadId: Long? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    val glassUi = settings.glassUiEnabled
    val vibrations = settings.vibrationsEnabled

    val lifecycleOwner = LocalLifecycleOwner.current
    var chatUnlocked by remember(threadId, isThreadLocked) { mutableStateOf(!isThreadLocked) }
    DisposableEffect(lifecycleOwner, isThreadLocked) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && isThreadLocked) {
                val changingConfig = (context as? android.app.Activity)?.isChangingConfigurations == true
                if (!changingConfig) {
                    chatUnlocked = false
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    if (isThreadLocked && !chatUnlocked) {
        SmsChatLockGate(
            contactTitle = title.ifBlank { subtitle },
            onUnlocked = { chatUnlocked = true },
            onCancel = onBack
        )
        return
    }

    var overflowExpanded by remember { mutableStateOf(false) }
    var showContactCard by remember { mutableStateOf(false) }
    var deleteThreadConfirm by remember { mutableStateOf(false) }
    var pendingDeleteMessages by remember { mutableStateOf<List<SmsMmsMessage>?>(null) }
    var fullscreenImageUri by remember { mutableStateOf<String?>(null) }
    var revealedTimestampMsgId by remember { mutableStateOf<String?>(null) }
    var selectedMessageIds by remember { mutableStateOf<Set<String>>(emptySet()) }
    var composerHeightPx by remember { mutableIntStateOf(0) }
    val density = LocalDensity.current
    var previewDialogText by remember { mutableStateOf<String?>(null) }
    var showForwardDialog by remember { mutableStateOf(false) }
    var forwardQuery by remember { mutableStateOf("") }
    var reactingTarget by remember { mutableStateOf<SmsMmsMessage?>(null) }
    var showHelpDialog by remember { mutableStateOf(false) }
    var showScheduleSheet by remember { mutableStateOf(false) }

    var searchQuery by remember { mutableStateOf("") }
    var searchMatchCursor by remember { mutableIntStateOf(0) }

    BackHandler(enabled = fullscreenImageUri != null || selectedMessageIds.isNotEmpty() || searchQuery.isNotEmpty() || overflowExpanded) {
        when {
            fullscreenImageUri != null -> fullscreenImageUri = null
            selectedMessageIds.isNotEmpty() -> selectedMessageIds = emptySet()
            searchQuery.isNotEmpty() -> searchQuery = ""
            overflowExpanded -> overflowExpanded = false
        }
    }

    val matchedIndices = remember(messages, searchQuery) {
        if (searchQuery.isBlank()) emptyList()
        else messages.mapIndexedNotNull { idx, m ->
            if (m.body.contains(searchQuery, ignoreCase = true)) idx else null
        }
    }

    var voiceSession by remember { mutableStateOf<VoiceRecorderSession?>(null) }
    var isDictating by remember { mutableStateOf(false) }
    var pendingAudioAction by remember { mutableStateOf<String?>(null) }

    val speechRecognizer = remember(context) {
        runCatching { SpeechRecognizer.createSpeechRecognizer(context) }.getOrNull()
    }
    val recognizerIntent = remember {
        Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, Locale.getDefault())
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
        }
    }

    val currentComposerText by rememberUpdatedState(composerText)
    val currentOnComposerTextChange by rememberUpdatedState(onComposerTextChange)

    DisposableEffect(Unit) {
        speechRecognizer?.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { isDictating = true }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { isDictating = false }
            override fun onError(error: Int) { isDictating = false }
            override fun onResults(results: Bundle?) {
                isDictating = false
                val text = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                if (!text.isNullOrBlank()) {
                    val existing = currentComposerText
                    val merged = if (existing.isBlank()) text else "$existing $text"
                    currentOnComposerTextChange(merged)
                }
            }
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        onDispose {
            runCatching { speechRecognizer?.destroy() }
            voiceSession?.cancel()
        }
    }

    fun startVoiceNoteCapture() {
        val session = VoiceRecorderSession(context)
        if (session.start()) {
            voiceSession = session
        } else {
            Toast.makeText(context, "Unable to start microphone recorder.", Toast.LENGTH_SHORT).show()
        }
    }

    fun startSpeechDictation() {
        val sr = speechRecognizer
        if (sr == null || !SpeechRecognizer.isRecognitionAvailable(context)) {
            Toast.makeText(context, "Speech recognition unavailable on this device.", Toast.LENGTH_SHORT).show()
            return
        }
        if (isDictating) sr.stopListening() else sr.startListening(recognizerIntent)
    }

    val audioPermissionLauncher = rememberStuffMultiplePermissionsLauncher("sms") { res ->
        val ok = res[Manifest.permission.RECORD_AUDIO] == true ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        if (ok) {
            when (pendingAudioAction) {
                "voice_note" -> startVoiceNoteCapture()
                "dictate" -> startSpeechDictation()
            }
        } else {
            Toast.makeText(context, "Microphone permission denied.", Toast.LENGTH_SHORT).show()
        }
        pendingAudioAction = null
    }

    fun handleSendOrCommand() {
        val trimmed = composerText.trim()
        if (trimmed.startsWith("/") && composerAttachments.isEmpty()) {
            val lower = trimmed.lowercase(Locale.ROOT)
            when {
                lower == "/devmode enable" || lower == "/devmode disable" -> {
                    onComposerTextChange("")
                    val enable = lower.endsWith("enable")
                    com.yilai.stuff.core.StuffHubPrefs.setDevOptionsUnlocked(context, enable)
                    Toast.makeText(
                        context,
                        if (enable) "Developer options enabled" else "Developer options disabled",
                        Toast.LENGTH_SHORT
                    ).show()
                    return
                }
                lower == "/help" -> {
                    onComposerTextChange("")
                    showHelpDialog = true
                    return
                }
                lower == "/pin" || lower == "/unpin" -> {
                    onComposerTextChange("")
                    onTogglePin()
                    return
                }
                lower == "/mute" || lower == "/unmute" -> {
                    onComposerTextChange("")
                    onToggleMute()
                    return
                }
                lower == "/lock" || lower == "/unlock" -> {
                    onComposerTextChange("")
                    onToggleLock()
                    return
                }
                lower == "/archive" -> {
                    onComposerTextChange("")
                    onToggleArchive()
                    return
                }
                lower == "/delete" -> {
                    onComposerTextChange("")
                    deleteThreadConfirm = true
                    return
                }
                lower == "/export" -> {
                    onComposerTextChange("")
                    val transcript = buildString {
                        appendLine("Messages export: ${title.ifBlank { subtitle }}")
                        appendLine()
                        messages.forEach { msg ->
                            val who = if (msg.isOutgoing) "You" else title.ifBlank { msg.address }
                            val t = SmsFormatting.formatMessageTime(msg.timestampMs)
                            appendLine("[$t] $who: ${msg.body}")
                        }
                    }
                    val shareIntent = Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_SUBJECT, "Chat with ${title.ifBlank { subtitle }}")
                        putExtra(Intent.EXTRA_TEXT, transcript)
                    }
                    runCatching { context.startActivity(Intent.createChooser(shareIntent, "Export chat")) }
                    return
                }
                lower.startsWith("/schedule") -> {
                    val args = trimmed.removePrefix("/schedule").trim()
                    onScheduleMessage(args)
                    return
                }
            }
        }
        onSend()
    }

    val inSelectionMode = selectedMessageIds.isNotEmpty()
    val hubTheme by com.yilai.stuff.core.StuffHubPrefs.stateFlow.collectAsState()
    // Material You counts as a custom theme: white ring. Curated accents get a darker primary.
    val selectionRingColor = if (hubTheme.dynamicColor) Color.White
        else lerp(MaterialTheme.colorScheme.primary, Color.Black, 0.28f)
    val selectedItems = messages.filter { SmsFormatting.messageReactionKey(it.isMms, it.id) in selectedMessageIds }
    val primaryDial = subtitle.split(",").firstOrNull()?.trim().orEmpty()
    val canSend = (composerText.isNotBlank() || composerAttachments.isNotEmpty()) && !isSending

    val showScrollToBottom by remember {
        derivedStateOf {
            messages.isNotEmpty() &&
                listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index != messages.lastIndex
        }
    }

    LaunchedEffect(snackbarMessage) {
        if (snackbarMessage != null) {
            snackbarHostState.showSnackbar(snackbarMessage)
            onDismissSnackbar()
        }
    }

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty() && searchQuery.isBlank()) {
            listState.animateScrollToItem(messages.lastIndex)
        }
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    val smsDropTarget = remember(composerText) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val clip = event.toAndroidDragEvent().clipData ?: return false
                var handled = false
                for (i in 0 until clip.itemCount) {
                    val item = clip.getItemAt(i) ?: continue
                    val uri = item.uri
                    val text = item.text?.toString()
                    if (uri != null) {
                        onDropAttachmentUri(uri)
                        handled = true
                    } else if (!text.isNullOrBlank()) {
                        onComposerTextChange(if (composerText.isBlank()) text else "$composerText\n$text")
                        handled = true
                    }
                }
                return handled
            }
        }
    }

    if (showScheduleSheet) {
        ScheduleSheet(
            body = composerText,
            onDismiss = { showScheduleSheet = false },
            onSchedule = { raw ->
                showScheduleSheet = false
                onScheduleMessage(raw)
            }
        )
    }

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        StuffGlassHost(
            modifier = Modifier
                .fillMaxSize()
                .dragAndDropTarget(
                    shouldStartDragAndDrop = { true },
                    target = smsDropTarget
                )
                .windowInsetsPadding(WindowInsets.ime),
            overlay = {
                StuffMiniAppHeader(
                    title = if (inSelectionMode) {
                        "${selectedMessageIds.size} selected"
                    } else {
                        title.ifBlank { "Conversation" }
                    },
                    subtitle = if (inSelectionMode) {
                        null
                    } else {
                        subtitle.takeIf { it.isNotBlank() && it != title }
                    },
                    onBack = {
                        performSmsHaptic(context, vibrations)
                        onBack()
                    },
                    search = if (inSelectionMode) {
                        null
                    } else {
                        StuffSearchSpec(
                            query = searchQuery,
                            onQueryChange = {
                                searchQuery = it
                                searchMatchCursor = 0
                            },
                            placeholder = "Search this chat"
                        )
                    },
                    actions = {
                        if (inSelectionMode) {
                            StuffGlassIconButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = "Cancel selection",
                                onClick = { selectedMessageIds = emptySet() }
                            )
                        } else {
                            Box {
                                StuffGlassIconButton(
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = "More",
                                    onClick = { overflowExpanded = true }
                                )
                                DropdownMenu(
                                    expanded = overflowExpanded,
                                    onDismissRequest = { overflowExpanded = false }
                                ) {
                                    DropdownMenuItem(
                                        text = { Text("Contact info") },
                                        leadingIcon = { Icon(Icons.Rounded.Person, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            showContactCard = true
                                        }
                                    )
                                    if (primaryDial.isNotBlank()) {
                                        DropdownMenuItem(
                                            text = { Text("Call ${title.ifBlank { primaryDial }}") },
                                            leadingIcon = { Icon(Icons.Rounded.Call, contentDescription = null) },
                                            onClick = {
                                                overflowExpanded = false
                                                onDial(primaryDial)
                                            }
                                        )
                                    }
                                    DropdownMenuItem(
                                        text = { Text(if (isThreadPinned) "Unpin from top" else "Pin to top") },
                                        leadingIcon = { Icon(Icons.Rounded.PushPin, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            onTogglePin()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (isThreadMuted) "Unmute notifications" else "Mute notifications") },
                                        leadingIcon = {
                                            Icon(
                                                if (isThreadMuted) Icons.Rounded.NotificationsActive else Icons.AutoMirrored.Rounded.VolumeOff,
                                                contentDescription = null
                                            )
                                        },
                                        onClick = {
                                            overflowExpanded = false
                                            onToggleMute()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text(if (isThreadLocked) "Unlock chat" else "Lock chat") },
                                        leadingIcon = {
                                            Icon(
                                                if (isThreadLocked) Icons.Rounded.LockOpen else Icons.Rounded.Lock,
                                                contentDescription = null
                                            )
                                        },
                                        onClick = {
                                            overflowExpanded = false
                                            onToggleLock()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export chat (.txt)") },
                                        leadingIcon = { Icon(Icons.Rounded.Share, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            val transcript = buildString {
                                                appendLine("Messages export: ${title.ifBlank { subtitle }}")
                                                appendLine()
                                                messages.forEach { msg ->
                                                    val who = if (msg.isOutgoing) "You" else title.ifBlank { msg.address }
                                                    appendLine("[${SmsFormatting.formatMessageTime(msg.timestampMs)}] $who: ${msg.body}")
                                                }
                                            }
                                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                                type = "text/plain"
                                                putExtra(Intent.EXTRA_SUBJECT, "Chat with ${title.ifBlank { subtitle }}")
                                                putExtra(Intent.EXTRA_TEXT, transcript)
                                            }
                                            runCatching { context.startActivity(Intent.createChooser(shareIntent, "Export chat")) }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Archive") },
                                        leadingIcon = { Icon(Icons.Rounded.Archive, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            onToggleArchive()
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Delete conversation") },
                                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null) },
                                        onClick = {
                                            overflowExpanded = false
                                            deleteThreadConfirm = true
                                        }
                                    )
                                }
                            }
                        }
                    },
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                AnimatedVisibility(
                    visible = inSelectionMode,
                    enter = slideInVertically { -it } + fadeIn(),
                    exit = slideOutVertically { -it } + fadeOut(),
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = topInset + StuffSpace.header + 4.dp, end = 16.dp)
                ) {
                    StuffFloatingPillRow {
                        if (selectedItems.size == 1) {
                            StuffGlassIconButton(
                                icon = Icons.Rounded.AddReaction,
                                contentDescription = "React",
                                size = 40.dp,
                                iconSize = 18.dp,
                                onClick = { reactingTarget = selectedItems.first() }
                            )
                        }
                        StuffGlassIconButton(
                            icon = Icons.Rounded.Visibility,
                            contentDescription = "Preview",
                            size = 40.dp,
                            iconSize = 18.dp,
                            onClick = {
                                previewDialogText = selectedItems.joinToString("\n") { it.body }.trim()
                            }
                        )
                        StuffGlassIconButton(
                            icon = Icons.Rounded.ContentCopy,
                            contentDescription = "Copy",
                            size = 40.dp,
                            iconSize = 18.dp,
                            onClick = {
                                val combined = selectedItems.joinToString("\n") { it.body }.trim()
                                if (combined.isNotEmpty()) {
                                    copySmsText(context, "Messages", combined)
                                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                }
                                selectedMessageIds = emptySet()
                            }
                        )
                        StuffGlassIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = "Save",
                            size = 40.dp,
                            iconSize = 18.dp,
                            onClick = {
                                val toSave = selectedItems
                                selectedMessageIds = emptySet()
                                scope.launch {
                                    val line = saveSmsMessages(context, toSave)
                                    Toast.makeText(context, line, Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                        if (conversations.isNotEmpty()) {
                            StuffGlassIconButton(
                                icon = Icons.AutoMirrored.Rounded.Forward,
                                contentDescription = "Forward",
                                size = 40.dp,
                                iconSize = 18.dp,
                                onClick = { showForwardDialog = true }
                            )
                        }
                        StuffGlassIconButton(
                            icon = Icons.Rounded.Delete,
                            contentDescription = "Delete selected",
                            size = 40.dp,
                            iconSize = 18.dp,
                            tint = MaterialTheme.colorScheme.error,
                            onClick = {
                                if (settings.confirmDelete) {
                                    pendingDeleteMessages = selectedItems
                                } else {
                                    onDeleteMessages(selectedItems)
                                    selectedMessageIds = emptySet()
                                }
                            }
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .onSizeChanged { composerHeightPx = it.height }
                ) {
                    if (!inSelectionMode && searchQuery.isNotBlank()) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.End)
                                .padding(end = 16.dp, bottom = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            StuffFloatingPillRow {
                                if (matchedIndices.isNotEmpty()) {
                                    val cur = searchMatchCursor.coerceIn(0, matchedIndices.lastIndex)
                                    StuffGlassIconButton(
                                        icon = Icons.Rounded.KeyboardArrowUp,
                                        contentDescription = "Previous match",
                                        size = 36.dp,
                                        iconSize = 18.dp,
                                        onClick = {
                                            val next = (cur - 1 + matchedIndices.size) % matchedIndices.size
                                            searchMatchCursor = next
                                            scope.launch { listState.animateScrollToItem(matchedIndices[next]) }
                                        }
                                    )
                                    Text(
                                        text = "${cur + 1}/${matchedIndices.size}",
                                        style = StuffType.label,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 4.dp)
                                    )
                                    StuffGlassIconButton(
                                        icon = Icons.Rounded.KeyboardArrowDown,
                                        contentDescription = "Next match",
                                        size = 36.dp,
                                        iconSize = 18.dp,
                                        onClick = {
                                            val next = (cur + 1) % matchedIndices.size
                                            searchMatchCursor = next
                                            scope.launch { listState.animateScrollToItem(matchedIndices[next]) }
                                        }
                                    )
                                } else {
                                    Text(
                                        text = "No matches",
                                        style = StuffType.label,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 14.dp)
                                    )
                                }
                            }
                        }
                    }
                    AnimatedVisibility(
                        visible = showScrollToBottom && !inSelectionMode,
                        modifier = Modifier
                            .align(Alignment.End)
                            .padding(end = 16.dp, bottom = 8.dp)
                    ) {
                        StuffGlassIconButton(
                            icon = Icons.Rounded.KeyboardArrowDown,
                            contentDescription = "Scroll to latest",
                            onClick = {
                                scope.launch {
                                    if (messages.isNotEmpty()) {
                                        listState.animateScrollToItem(messages.lastIndex)
                                    }
                                }
                            }
                        )
                    }
                    AnimatedVisibility(
                        visible = !inSelectionMode,
                        enter = slideInVertically { it } + fadeIn(),
                        exit = slideOutVertically { it } + fadeOut()
                    ) {
                        Column {
                            SmsCommandSuggestionsBar(
                                inputText = composerText,
                                onSelectCommand = { cmd ->
                                    performSmsHaptic(context, vibrations)
                                    if (cmd.takesArgs) {
                                        onComposerTextChange("${cmd.command} ")
                                    } else {
                                        onComposerTextChange(cmd.command)
                                    }
                                }
                            )

                            val activeVoice = voiceSession
                            if (activeVoice != null) {
                                SmsVoiceRecordingBar(
                                    session = activeVoice,
                                    accentColor = MaterialTheme.colorScheme.primary,
                                    onCancel = {
                                        activeVoice.cancel()
                                        voiceSession = null
                                    },
                                    onSend = {
                                        val file = activeVoice.stop()
                                        voiceSession = null
                                        if (file != null) {
                                            onAddVoiceRecording(file)
                                            Toast.makeText(context, "Voice note attached, tap Send", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "Recording too short", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                )
                            } else {
                                MessageComposerBar(
                                    composerText = composerText,
                                    composerAttachments = composerAttachments,
                                    activeSubscriptions = activeSubscriptions,
                                    selectedSubscriptionId = selectedSubscriptionId,
                                    isSending = isSending,
                                    sendEnabled = canSend,
                                    enterToSend = settings.enterToSend,
                                    isDictating = isDictating,
                                    onComposerTextChange = onComposerTextChange,
                                    onCycleSim = onCycleSim,
                                    onPickPhotoVideo = onPickPhotoVideo,
                                    onPickFile = onPickFile,
                                    onRecordVoice = {
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                            startVoiceNoteCapture()
                                        } else {
                                            pendingAudioAction = "voice_note"
                                            audioPermissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                        }
                                    },
                                    onDictate = {
                                        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                                            startSpeechDictation()
                                        } else {
                                            pendingAudioAction = "dictate"
                                            audioPermissionLauncher.launch(arrayOf(Manifest.permission.RECORD_AUDIO))
                                        }
                                    },
                                    onRemoveAttachment = onRemoveAttachment,
                                    onSend = {
                                        performSmsHaptic(context, vibrations)
                                        handleSendOrCommand()
                                    },
                                    onScheduleRequest = {
                                        performSmsHaptic(context, vibrations)
                                        showScheduleSheet = true
                                    }
                                )
                            }
                        }
                    }
                }
            }
        ) { sourceModifier ->
            Box(modifier = sourceModifier.fillMaxSize()) {
                if (messages.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(SmsTestTags.THREAD_MESSAGE_LIST)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            SmsContactAvatar(
                                displayName = title.ifBlank { subtitle },
                                photoUri = photoUri,
                                size = 68.dp
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = "Start a conversation with ${title.ifBlank { subtitle }}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                        val measuredComposerDp = with(density) { composerHeightPx.toDp() }
                        val listBottomPadding = maxOf(bottomInset + 86.dp, measuredComposerDp + 16.dp)
                        LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(
                            start = 12.dp,
                            end = 12.dp,
                            top = topInset + (if (searchQuery.isBlank()) 68.dp else 112.dp),
                            bottom = listBottomPadding
                        ),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(SmsTestTags.THREAD_MESSAGE_LIST)
                    ) {
                        if (!isDefaultSmsApp) {
                            item(key = "thread_banner_default") {
                                Surface(
                                    shape = com.yilai.stuff.core.StuffRadii.mediumShape,
                                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 8.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                    ) {
                                        Text(
                                            text = if (defaultSmsAttempted) "Read-only: tap Retry to reply"
                                            else "Set Messages as default SMS app to reply",
                                            style = MaterialTheme.typography.bodySmall,
                                            modifier = Modifier.weight(1f)
                                        )
                                        TextButton(onClick = onRequestDefaultSms) {
                                            Text(if (defaultSmsAttempted) "Retry" else "Set Default")
                                        }
                                    }
                                }
                            }
                        }

                        items(scheduledMessages, key = { "sched_${it.id}" }) { sched ->
                            StuffCard(modifier = Modifier.padding(bottom = StuffSpace.gapTight)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Rounded.Schedule,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(StuffSpace.gapTight))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Scheduled ${SmsFormatting.formatMessageTime(sched.scheduledAtMs)}",
                                            style = StuffType.label,
                                            fontWeight = FontWeight.SemiBold,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                        Text(
                                            text = sched.body,
                                            style = StuffType.secondary,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    TextButton(onClick = { onSendScheduledNow(sched.id) }) {
                                        Text("Send", style = StuffType.secondary)
                                    }
                                    IconButton(
                                        onClick = { onCancelScheduled(sched.id) },
                                        modifier = Modifier.size(28.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = "Cancel scheduled",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                }
                            }
                        }

                        itemsIndexed(
                            items = messages,
                            key = { _, it -> "${if (it.isMms) "m" else "s"}_${it.id}" }
                        ) { index, msg ->
                            val prev = messages.getOrNull(index - 1)
                            val next = messages.getOrNull(index + 1)

                            val showDayDivider = prev == null ||
                                !SmsFormatting.isSameCalendarDay(prev.timestampMs, msg.timestampMs)

                            val connectedToPrev = !showDayDivider &&
                                prev.isOutgoing == msg.isOutgoing &&
                                (msg.timestampMs - prev.timestampMs) in 0L..GROUP_THRESHOLD_MS

                            val nextDaySame = next != null &&
                                SmsFormatting.isSameCalendarDay(msg.timestampMs, next.timestampMs)

                            val connectedToNext = nextDaySame &&
                                next.isOutgoing == msg.isOutgoing &&
                                (next.timestampMs - msg.timestampMs) in 0L..GROUP_THRESHOLD_MS

                            if (showDayDivider && msg.timestampMs > 0L) {
                                ThreadDaySeparator(SmsFormatting.formatThreadDayHeader(msg.timestampMs))
                            }

                            if (!connectedToPrev && !showDayDivider) {
                                Spacer(Modifier.height(10.dp))
                            } else if (connectedToPrev) {
                                Spacer(Modifier.height(2.dp))
                            }

                            val reactionKey = SmsFormatting.messageReactionKey(msg.isMms, msg.id)
                            val showFooter = !connectedToNext ||
                                msg.status == MessageDeliveryStatus.FAILED ||
                                msg.status == MessageDeliveryStatus.SENDING ||
                                revealedTimestampMsgId == reactionKey

                            val reactionsForMsg = messageReactions[reactionKey].orEmpty()

                            MessageBubbleItem(
                                message = msg,
                                connectedToPrev = connectedToPrev,
                                connectedToNext = connectedToNext,
                                showFooter = showFooter,
                                showTimestamps = settings.showTimestamps,
                                textFontSizeSp = settings.fontSize.sp,
                                glassUi = glassUi,
                                vibrations = vibrations,
                                isSelected = reactionKey in selectedMessageIds,
                                selectionRingColor = selectionRingColor,
                                isSearchMatch = index in matchedIndices,
                                reactions = reactionsForMsg,
                                onBubbleClick = {
                                    performSmsHaptic(context, vibrations)
                                    if (inSelectionMode) {
                                        selectedMessageIds = if (reactionKey in selectedMessageIds) {
                                            selectedMessageIds - reactionKey
                                        } else {
                                            selectedMessageIds + reactionKey
                                        }
                                    } else {
                                        revealedTimestampMsgId = if (revealedTimestampMsgId == reactionKey) null else reactionKey
                                    }
                                },
                                onBubbleLongClick = {
                                    performSmsHaptic(context, vibrations, heavy = true)
                                    selectedMessageIds = if (reactionKey in selectedMessageIds) {
                                        selectedMessageIds - reactionKey
                                    } else {
                                        selectedMessageIds + reactionKey
                                    }
                                },
                                onBubbleDoubleClick = { onHeartMessage(msg) },
                                onReactionRowClick = { reactingTarget = msg },
                                onImageClick = { uri -> fullscreenImageUri = uri },
                                onAttachmentClick = { att ->
                                    val openIntent = Intent(Intent.ACTION_VIEW).apply {
                                        setDataAndType(Uri.parse(att.contentUri), att.mimeType)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    runCatching { context.startActivity(openIntent) }.onFailure {
                                        Toast.makeText(context, "No app available to open this attachment.", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onRetry = { onRetryMessage(msg) },
                                onCopyCode = { code ->
                                    copySmsText(context, "Verification code", code)
                                    Toast.makeText(context, "Copied $code", Toast.LENGTH_SHORT).show()
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showContactCard) {
        val primaryDial = subtitle.split(",").firstOrNull()?.trim().orEmpty()
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showContactCard = false },
            title = title.ifBlank { subtitle.ifBlank { "Unknown" } },
            primaryLabel = if (primaryDial.isNotBlank()) "Call" else "Done",
            onPrimaryClick = {
                showContactCard = false
                if (primaryDial.isNotBlank()) onDial(primaryDial)
            },
            secondaryLabel = if (primaryDial.isNotBlank()) "Copy number" else null,
            onSecondaryClick = if (primaryDial.isNotBlank()) {
                {
                    copySmsText(context, "Number", primaryDial)
                    Toast.makeText(context, "Number copied", Toast.LENGTH_SHORT).show()
                    showContactCard = false
                }
            } else null,
            tertiaryLabel = if (primaryDial.isNotBlank()) "Done" else null,
            onTertiaryClick = if (primaryDial.isNotBlank()) { { showContactCard = false } } else null,
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                SmsContactAvatar(
                    displayName = title.ifBlank { subtitle },
                    photoUri = photoUri,
                    size = 56.dp
                )
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (subtitle.isNotBlank() && subtitle != title) {
                        Text(
                            text = subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = if (messages.size == 1) "1 message in this thread"
                        else "${messages.size} messages in this thread",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    reactingTarget?.let { target ->
        SmsReactionPickerDialog(
            onPick = { emoji ->
                performSmsHaptic(context, vibrations)
                onToggleReaction(target, emoji)
                reactingTarget = null
                selectedMessageIds = emptySet()
            },
            onDismiss = { reactingTarget = null }
        )
    }

    previewDialogText?.let { preview ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { previewDialogText = null },
            title = "Message preview",
            primaryLabel = "Done",
            onPrimaryClick = { previewDialogText = null },
        ) {
            SelectionContainer {
                Text(preview)
            }
        }
    }

    if (showForwardDialog) {
        val selectedBody = messages
            .filter { SmsFormatting.messageReactionKey(it.isMms, it.id) in selectedMessageIds && it.body.isNotBlank() }
            .joinToString("\n") { it.body }
            .trim()
        val recentTargets = conversations.filterNot { it.isBinned }.take(5)
        val contactMatches = remember(forwardQuery, contactSuggestions) {
            val q = forwardQuery.trim()
            if (q.isEmpty()) emptyList()
            else contactSuggestions.filter {
                it.displayName.contains(q, ignoreCase = true) || it.phoneNumber.contains(q)
            }
        }
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showForwardDialog = false; forwardQuery = "" },
            title = "Forward to",
            secondaryLabel = "Cancel",
            onSecondaryClick = { showForwardDialog = false; forwardQuery = "" },
            scrollableContent = false,
        ) {
            OutlinedTextField(
                value = forwardQuery,
                onValueChange = {
                    forwardQuery = it
                    onSearchContacts(it)
                },
                placeholder = { Text("Search contacts") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            LazyColumn(modifier = Modifier.heightIn(max = 320.dp)) {
                if (forwardQuery.isBlank()) {
                    items(recentTargets, key = { it.threadId }) { convo ->
                        val label = convo.displayName.ifBlank { convo.addresses.joinToString(", ") }
                        val targetAddr = convo.addresses.firstOrNull().orEmpty()
                        ListItem(
                            headlineContent = { Text(label, fontWeight = FontWeight.SemiBold) },
                            supportingContent = { if (targetAddr != label) Text(targetAddr) },
                            leadingContent = {
                                SmsContactAvatar(displayName = label, photoUri = convo.photoUri, size = 36.dp)
                            },
                            modifier = Modifier.clickable {
                                if (targetAddr.isNotBlank() && selectedBody.isNotEmpty()) {
                                    onForwardMessages(targetAddr, convo.threadId, selectedBody)
                                }
                                showForwardDialog = false
                                forwardQuery = ""
                                selectedMessageIds = emptySet()
                            }
                        )
                    }
                } else {
                    items(contactMatches, key = { it.contactId to it.phoneNumber }) { contact ->
                        ListItem(
                            headlineContent = { Text(contact.displayName, fontWeight = FontWeight.SemiBold) },
                            supportingContent = { Text(contact.phoneNumber) },
                            leadingContent = {
                                SmsContactAvatar(displayName = contact.displayName, photoUri = contact.photoUri, size = 36.dp)
                            },
                            modifier = Modifier.clickable {
                                if (selectedBody.isNotEmpty()) {
                                    onForwardMessages(contact.phoneNumber, null, selectedBody)
                                }
                                showForwardDialog = false
                                forwardQuery = ""
                                selectedMessageIds = emptySet()
                            }
                        )
                    }
                }
            }
        }
    }

    if (showHelpDialog) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showHelpDialog = false },
            title = "Slash commands",
            primaryLabel = "Got it",
            onPrimaryClick = { showHelpDialog = false },
        ) {
            SMS_CHAT_COMMANDS.forEach { cmd ->
                Row {
                    Text(
                        text = cmd.command,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.width(96.dp)
                    )
                    Text(cmd.description, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }

    if (deleteThreadConfirm) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { deleteThreadConfirm = false },
            title = "Delete conversation?",
            message = "Move this conversation to Bin and return to the inbox?",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                deleteThreadConfirm = false
                onDeleteThread()
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { deleteThreadConfirm = false },
        )
    }

    pendingDeleteMessages?.let { targets ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { pendingDeleteMessages = null },
            title = if (targets.size > 1) "Delete ${targets.size} messages?" else "Delete message?",
            message = "Remove selected message(s) from this thread?",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                onDeleteMessages(targets)
                pendingDeleteMessages = null
                selectedMessageIds = emptySet()
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { pendingDeleteMessages = null },
        )
    }

    fullscreenImageUri?.let { imageUri ->
        SmsImageViewer(imageUri = imageUri, onDismiss = { fullscreenImageUri = null })
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun MessageBubbleItem(
    message: SmsMmsMessage,
    connectedToPrev: Boolean,
    connectedToNext: Boolean,
    showFooter: Boolean,
    showTimestamps: Boolean,
    textFontSizeSp: Int,
    glassUi: Boolean,
    vibrations: Boolean,
    isSelected: Boolean,
    selectionRingColor: Color,
    isSearchMatch: Boolean,
    reactions: List<String>,
    onBubbleClick: () -> Unit,
    onBubbleDoubleClick: () -> Unit,
    onBubbleLongClick: () -> Unit,
    onReactionRowClick: () -> Unit,
    onImageClick: (String) -> Unit,
    onAttachmentClick: (MmsAttachmentPart) -> Unit,
    onRetry: () -> Unit,
    onCopyCode: (String) -> Unit
) {
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (pressed && glassUi) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "bubble_scale"
    )

    val bubbleBg = when {
        message.status == MessageDeliveryStatus.FAILED -> MaterialTheme.colorScheme.errorContainer
        message.isOutgoing -> if (glassUi) MaterialTheme.colorScheme.primary.copy(alpha = 0.52f)
        else MaterialTheme.colorScheme.surfaceContainerHigh
        else -> if (glassUi) MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.72f)
        else MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val bubbleFg = when {
        message.status == MessageDeliveryStatus.FAILED -> MaterialTheme.colorScheme.onErrorContainer
        message.isOutgoing -> if (glassUi) Color.White else MaterialTheme.colorScheme.onSurface
        else -> MaterialTheme.colorScheme.onSurface
    }
    val linkColor = if (message.isOutgoing && glassUi) MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.95f) else MaterialTheme.colorScheme.primary

    val tight = com.yilai.stuff.core.StuffRadii.small
    val wide = if (glassUi) com.yilai.stuff.core.StuffRadii.large else com.yilai.stuff.core.StuffRadii.large
    val bubbleShape = if (message.isOutgoing) {
        RoundedCornerShape(
            topStart = wide,
            bottomStart = wide,
            topEnd = if (connectedToPrev) tight else wide,
            bottomEnd = if (connectedToNext) tight else com.yilai.stuff.core.StuffRadii.small
        )
    } else {
        RoundedCornerShape(
            topEnd = wide,
            bottomEnd = wide,
            topStart = if (connectedToPrev) tight else wide,
            bottomStart = if (connectedToNext) tight else com.yilai.stuff.core.StuffRadii.small
        )
    }

    val otpCode = remember(message.body, message.isOutgoing) {
        if (!message.isOutgoing) SmsFormatting.extractVerificationCode(message.body) else null
    }

    val borderStroke = when {
        isSelected -> BorderStroke(2.5.dp, selectionRingColor)
        isSearchMatch -> BorderStroke(2.dp, MaterialTheme.colorScheme.tertiary)
        glassUi -> BorderStroke(1.dp, Color.White.copy(alpha = 0.24f))
        else -> null
    }

    Column(
        horizontalAlignment = if (message.isOutgoing) Alignment.End else Alignment.Start,
        modifier = Modifier.fillMaxWidth()
    ) {
        Surface(
            shape = bubbleShape,
            color = bubbleBg,
            border = borderStroke,
            modifier = Modifier
                .widthIn(max = 310.dp)
                .graphicsLayer {
                    scaleX = pressScale
                    scaleY = pressScale
                }
                .clip(bubbleShape)
                .combinedClickable(
                    interactionSource = interaction,
                    indication = androidx.compose.foundation.LocalIndication.current,
                    onClick = onBubbleClick,
                    onDoubleClick = {
                        performSmsHaptic(context, vibrations, heavy = true)
                        onBubbleDoubleClick()
                    },
                    onLongClick = {
                        performSmsHaptic(context, vibrations, heavy = true)
                        haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                        onBubbleLongClick()
                    }
                )
        ) {
            Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)) {
                if (!message.subject.isNullOrBlank()) {
                    Text(
                        text = message.subject,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = bubbleFg
                    )
                    Spacer(Modifier.height(4.dp))
                }

                message.attachments.forEach { att ->
                    when {
                        att.isImage -> {
                            AsyncImage(
                                model = att.contentUri,
                                contentDescription = att.fileName ?: "Image attachment",
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(190.dp)
                                    .clip(com.yilai.stuff.core.StuffRadii.mediumShape)
                                    .clickable { onImageClick(att.contentUri) }
                            )
                            Spacer(Modifier.height(6.dp))
                        }
                        att.isVideo -> {
                            Surface(
                                shape = com.yilai.stuff.core.StuffRadii.mediumShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAttachmentClick(att) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Icon(Icons.Rounded.PlayCircleOutline, contentDescription = null)
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = att.fileName ?: "Video attachment",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                        att.isAudio -> {
                            SmsAudioBubble(
                                uriString = att.contentUri,
                                tint = bubbleFg
                            )
                            Spacer(Modifier.height(4.dp))
                        }
                        else -> {
                            Surface(
                                shape = com.yilai.stuff.core.StuffRadii.mediumShape,
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onAttachmentClick(att) }
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(10.dp)
                                ) {
                                    Icon(Icons.Rounded.AttachFile, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Column {
                                        Text(
                                            text = att.fileName ?: att.mimeType,
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        if (att.sizeBytes > 0L) {
                                            Text(
                                                text = SmsFormatting.formatFileSize(att.sizeBytes),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                        }
                    }
                }

                if (message.body.isNotBlank()) {
                    LinkifiedChatText(
                        text = message.body,
                        color = bubbleFg,
                        linkColor = linkColor,
                        fontSize = textFontSizeSp.sp,
                        lineHeight = (textFontSizeSp + 5).sp,
                        context = context
                    )
                }
            }
        }

        if (reactions.isNotEmpty()) {
            SmsReactionRow(reactions = reactions, onClick = onReactionRowClick)
        }

        if (otpCode != null) {
            OtpCopyChip(code = otpCode, onCopy = { onCopyCode(otpCode) })
        }

        if (showFooter) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp),
                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
            ) {
                if (showTimestamps && message.timestampMs > 0L) {
                    Text(
                        text = SmsFormatting.formatMessageTime(message.timestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (message.isMms) {
                    Text(
                        text = "MMS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (message.isOutgoing) {
                    when (message.status) {
                        MessageDeliveryStatus.SENDING -> Text(
                            text = "Sending…",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        MessageDeliveryStatus.DELIVERED -> Icon(
                            imageVector = Icons.Rounded.DoneAll,
                            contentDescription = "Delivered",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp)
                        )
                        MessageDeliveryStatus.FAILED -> {
                            Icon(
                                imageVector = Icons.Rounded.ErrorOutline,
                                contentDescription = "Failed",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "Not sent · Retry",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier
                                    .clickable { onRetry() }
                                    .testTag(SmsTestTags.retryMessageButton(message.id))
                            )
                            IconButton(
                                onClick = onRetry,
                                modifier = Modifier.size(18.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Refresh,
                                    contentDescription = "Retry",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                        else -> Unit
                    }
                }
            }
        }
    }
}

@Composable
private fun ThreadGlassCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    onClick: () -> Unit
) {
    StuffLiquidGlassSurface(
        modifier = Modifier
            .padding(vertical = 6.dp)
            .size(40.dp),
        shape = CircleShape
    ) {
        IconButton(onClick = onClick, modifier = Modifier.size(40.dp)) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                modifier = Modifier.size(19.dp)
            )
        }
    }
}

@Composable
fun MessageComposerBar(
    composerText: String,
    composerAttachments: List<DraftAttachment>,
    activeSubscriptions: List<SimSubscriptionInfo>,
    selectedSubscriptionId: Int,
    isSending: Boolean,
    sendEnabled: Boolean,
    enterToSend: Boolean = false,
    isDictating: Boolean = false,
    onComposerTextChange: (String) -> Unit,
    onCycleSim: () -> Unit,
    onPickPhotoVideo: () -> Unit,
    onPickFile: () -> Unit,
    onRecordVoice: (() -> Unit)? = null,
    onDictate: (() -> Unit)? = null,
    onRemoveAttachment: (DraftAttachment) -> Unit,
    onSend: () -> Unit,
    onScheduleRequest: (() -> Unit)? = null
) {
    var attachMenuExpanded by remember { mutableStateOf(false) }
    val activeSim = activeSubscriptions.firstOrNull { it.subscriptionId == selectedSubscriptionId }
        ?: activeSubscriptions.firstOrNull()

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (composerAttachments.isNotEmpty()) {
            LazyRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .testTag(SmsTestTags.COMPOSER_ATTACHMENTS)
            ) {
                items(composerAttachments, key = { it.uriString }) { att ->
                    InputChip(
                        selected = true,
                        onClick = {},
                        label = {
                            Text(
                                text = if (att.sizeBytes > 0) {
                                    "${att.displayName} (${SmsFormatting.formatFileSize(att.sizeBytes)})"
                                } else {
                                    att.displayName
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        },
                        trailingIcon = {
                            IconButton(
                                onClick = { onRemoveAttachment(att) },
                                modifier = Modifier
                                    .size(18.dp)
                                    .testTag(SmsTestTags.removeAttachmentButton(att.uriString))
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Remove attachment", modifier = Modifier.size(14.dp))
                            }
                        }
                    )
                }
            }
        }

        if (composerText.isNotEmpty() && composerAttachments.isEmpty()) {
            val est = remember(composerText) { SmsFormatting.estimateSegments(composerText) }
            if (est.segmentCount > 1 || est.isUnicode || est.remainingInCurrentSegment <= 30) {
                Text(
                    text = SmsFormatting.formatSegmentCounter(composerText),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(start = 16.dp, bottom = 4.dp)
                )
            }
        }

        Row(
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box {
                StuffLiquidGlassSurface(modifier = Modifier.size(48.dp), shape = CircleShape) {
                    IconButton(
                        onClick = { attachMenuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag(SmsTestTags.BTN_ATTACH)
                    ) {
                        Icon(Icons.Rounded.AddCircleOutline, contentDescription = "Attach or pick SIM")
                    }
                }
                DropdownMenu(
                    expanded = attachMenuExpanded,
                    onDismissRequest = { attachMenuExpanded = false }
                ) {
                    if (activeSubscriptions.size > 1 && activeSim != null) {
                        DropdownMenuItem(
                            text = { Text("Send from ${activeSim.label}") },
                            leadingIcon = { Icon(Icons.Rounded.SimCard, contentDescription = null) },
                            onClick = {
                                attachMenuExpanded = false
                                onCycleSim()
                            }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("Photo / Video") },
                        leadingIcon = { Icon(Icons.Rounded.Image, contentDescription = null) },
                        onClick = { attachMenuExpanded = false; onPickPhotoVideo() }
                    )
                    if (onDictate != null) {
                        DropdownMenuItem(
                            text = { Text(if (isDictating) "Stop dictation" else "Dictate speech") },
                            leadingIcon = { Icon(Icons.Rounded.Mic, contentDescription = null) },
                            onClick = { attachMenuExpanded = false; onDictate() }
                        )
                    }
                    DropdownMenuItem(
                        text = { Text("File") },
                        leadingIcon = { Icon(Icons.Rounded.AttachFile, contentDescription = null) },
                        onClick = { attachMenuExpanded = false; onPickFile() }
                    )
                }
            }

            StuffLiquidGlassSurface(
                modifier = Modifier.weight(1f),
                shape = com.yilai.stuff.core.StuffRadii.largeShape
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 13.dp)
                ) {
                    if (composerText.isEmpty()) {
                        Text(
                            when {
                                isDictating -> "Listening…"
                                composerAttachments.isNotEmpty() -> "Add caption (MMS)"
                                else -> "Text message"
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = composerText,
                        onValueChange = onComposerTextChange,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            color = MaterialTheme.colorScheme.onSurface
                        ),
                        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                        maxLines = 5,
                        keyboardOptions = KeyboardOptions(
                            imeAction = if (enterToSend) ImeAction.Send else ImeAction.Default
                        ),
                        keyboardActions = KeyboardActions(
                            onSend = { if (enterToSend && sendEnabled) onSend() }
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag(SmsTestTags.COMPOSER_TEXT_FIELD)
                    )
                }
            }

            val showMicAction = !sendEnabled && onRecordVoice != null
            StuffLiquidGlassSurface(modifier = Modifier.size(48.dp), shape = CircleShape) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .combinedClickable(
                            enabled = !isSending && (sendEnabled || showMicAction),
                            onClick = {
                                if (sendEnabled) onSend()
                                else onRecordVoice?.invoke()
                            },
                            onLongClick = {
                                if (sendEnabled && onScheduleRequest != null) onScheduleRequest()
                                else if (!sendEnabled) onRecordVoice?.invoke()
                            }
                        )
                        .testTag(SmsTestTags.BTN_SEND_MESSAGE),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (showMicAction) Icons.Rounded.Mic else Icons.AutoMirrored.Rounded.Send,
                        contentDescription = if (showMicAction) "Voice note" else "Send, hold to schedule",
                        tint = if (!isSending && (sendEnabled || showMicAction)) {
                            MaterialTheme.colorScheme.onSurface
                        } else {
                            MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f)
                        },
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
        }
    }
}
