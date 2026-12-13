package com.yilai.ai.ui.chat

import android.app.Activity
import android.content.Intent
import android.media.projection.MediaProjectionManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Chat
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Menu
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.yilai.ai.bluetooth.LMStudioBleClient
import com.yilai.ai.data.CapturedImage
import com.yilai.ai.data.ImageTransport
import com.yilai.ai.data.ScreenCaptureBridge
import com.yilai.ai.data.ScreenCaptureService
import com.yilai.ai.data.local.DownloadValidator
import com.yilai.ai.data.local.LocalEngineState
import com.yilai.ai.ui.AttachmentItem
import com.yilai.ai.ui.AuthState
import com.yilai.ai.ui.ChatViewModel
import com.yilai.ai.ui.components.BrandMark
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(
    onOpenDrawer: () -> Unit,
    onOpenSettings: () -> Unit,
    viewModel: ChatViewModel,
    modifier: Modifier = Modifier,
) {
    val connectionState by viewModel.connectionState.collectAsStateWithLifecycle()
    val isGenerating by viewModel.isGenerating.collectAsStateWithLifecycle()
    val thinking by viewModel.thinking.collectAsStateWithLifecycle()
    val banner by viewModel.banner.collectAsStateWithLifecycle()
    val upstreamIssue by viewModel.upstreamIssue.collectAsStateWithLifecycle()
    val deviceName by viewModel.connectedDeviceName.collectAsStateWithLifecycle()
    val currentChatId by viewModel.currentChatId.collectAsStateWithLifecycle()
    val chatSummaries by viewModel.chatSummaries.collectAsStateWithLifecycle()
    val isLoadingChat by viewModel.isLoadingChat.collectAsStateWithLifecycle()
    val isTempChat by viewModel.isTempChat.collectAsStateWithLifecycle()
    val textingMode by viewModel.textingMode.collectAsStateWithLifecycle(initialValue = false)
    val isTypingNextBubble by viewModel.isTypingNextBubble.collectAsStateWithLifecycle()
    val aiOutputStarted by viewModel.currentTurnOutputStarted.collectAsStateWithLifecycle()
    val isLocalMode by viewModel.isLocalMode.collectAsStateWithLifecycle()
    val localEngineState by viewModel.localEngineState.collectAsStateWithLifecycle()
    val crashedLocalModelId by viewModel.crashedLocalModelId.collectAsStateWithLifecycle()
    val localActiveSupportsVision by viewModel.localActiveSupportsVision.collectAsStateWithLifecycle()
    val remoteCatalog by viewModel.remoteModelCatalog.collectAsStateWithLifecycle()
    val selectedRemoteRouteId by viewModel.selectedRemoteRouteId.collectAsStateWithLifecycle()
    val selectedRemoteOption by viewModel.selectedRemoteModelOption.collectAsStateWithLifecycle()
    val workerLinked by viewModel.workerLinkedSameAccount.collectAsStateWithLifecycle()
    val authState by viewModel.authState.collectAsStateWithLifecycle()
    val transportPref by viewModel.transportPreference.collectAsStateWithLifecycle(initialValue = "http")

    val appContext = LocalContext.current
    val focusManager = LocalFocusManager.current

    // Runtime permission prompt for device tools
    var pendingPermission by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    val permissionLauncher = com.yilai.stuff.core.rememberStuffPermissionLauncher("shallowfind") { granted ->
        pendingPermission?.complete(granted)
        pendingPermission = null
    }
    LaunchedEffect(Unit) {
        viewModel.permissionRequester = { permission ->
            val deferred = CompletableDeferred<Boolean>()
            pendingPermission = deferred
            permissionLauncher.launch(permission)
            deferred.await()
        }
    }

    // Camera capture
    var captureDeferred by remember { mutableStateOf<CompletableDeferred<Boolean>?>(null) }
    var captureFile by remember { mutableStateOf<File?>(null) }
    val cameraLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { captured ->
        captureDeferred?.complete(captured)
        captureDeferred = null
    }
    LaunchedEffect(Unit) {
        viewModel.imageCaptureRequester = { label ->
            val deferred = CompletableDeferred<Boolean>()
            captureDeferred = deferred
            val dir = File(appContext.cacheDir, "images").apply { mkdirs() }
            val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
            captureFile = file
            cameraLauncher.launch(
                FileProvider.getUriForFile(appContext, "${appContext.packageName}.fileprovider", file),
            )
            val captured = deferred.await()
            val target = captureFile
            captureFile = null
            if (!captured || target == null) {
                null
            } else {
                withContext(Dispatchers.IO) {
                    ImageTransport.fromFile(target, label)
                }
            }
        }
    }

    // Screen capture consent
    var screenDeferred by remember { mutableStateOf<CompletableDeferred<CapturedImage?>?>(null) }
    val screenLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult(),
    ) { result ->
        val deferred = screenDeferred
        screenDeferred = null
        val data = result.data
        if (result.resultCode != Activity.RESULT_OK || data == null) {
            deferred?.complete(null)
        } else {
            ScreenCaptureBridge.request = deferred
            ContextCompat.startForegroundService(
                appContext,
                Intent(appContext, ScreenCaptureService::class.java).apply {
                    putExtra(ScreenCaptureService.EXTRA_RESULT_CODE, result.resultCode)
                    putExtra(ScreenCaptureService.EXTRA_DATA, data)
                },
            )
        }
    }
    LaunchedEffect(Unit) {
        viewModel.screenCaptureRequester = {
            val manager = appContext.getSystemService(MediaProjectionManager::class.java)
            if (manager == null) {
                null
            } else {
                val deferred = CompletableDeferred<CapturedImage?>()
                screenDeferred = deferred
                screenLauncher.launch(manager.createScreenCaptureIntent())
                deferred.await()
            }
        }
    }

    var inputText by remember { mutableStateOf("") }
    var stagedAttachment by remember { mutableStateOf<AttachmentItem?>(null) }

    val pendingSharedText by viewModel.pendingSharedText.collectAsStateWithLifecycle()
    val pendingSharedAttachment by viewModel.pendingSharedAttachment.collectAsStateWithLifecycle()
    LaunchedEffect(pendingSharedText, pendingSharedAttachment) {
        if (pendingSharedText != null || pendingSharedAttachment != null) {
            pendingSharedText?.let { shared ->
                inputText = if (inputText.isBlank()) shared else "$inputText\n$shared"
            }
            pendingSharedAttachment?.let { att ->
                stagedAttachment = att
            }
            viewModel.consumeSharedContent()
        }
    }

    val activeChatTitle = remember(currentChatId, chatSummaries, isTempChat, textingMode) {
        when {
            isTempChat -> "Temp Chat"
            textingMode -> "ShallowFind"
            currentChatId == null -> "ShallowFind"
            else -> chatSummaries.firstOrNull { it.id == currentChatId }?.title?.ifBlank { "Chat" } ?: "Chat"
        }
    }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    val dropTarget = remember(viewModel, appContext) {
        object : DragAndDropTarget {
            override fun onDrop(event: DragAndDropEvent): Boolean {
                val clip = event.toAndroidDragEvent().clipData ?: return false
                val mime = clip.description?.let { if (it.mimeTypeCount > 0) it.getMimeType(0) else null }
                var handled = false
                for (i in 0 until clip.itemCount) {
                    val item = clip.getItemAt(i) ?: continue
                    val uri = item.uri
                    val text = item.text?.toString()
                    if (uri != null) {
                        viewModel.stageSharedUri(appContext, uri, appContext.contentResolver.getType(uri) ?: mime)
                        handled = true
                    } else if (!text.isNullOrBlank()) {
                        viewModel.stageSharedText(text)
                        handled = true
                    }
                }
                return handled
            }
        }
    }

    com.yilai.stuff.core.StuffGlassHost(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .dragAndDropTarget(
                shouldStartDragAndDrop = { true },
                target = dropTarget
            )
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
            ) {
                focusManager.clearFocus()
            },
        overlay = {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = Icons.Default.Menu,
                        contentDescription = "Menu",
                        onClick = onOpenDrawer,
                    )

                    com.yilai.stuff.core.StuffLiquidGlassSurface(
                        modifier = Modifier
                            .weight(1f)
                            .height(44.dp),
                        shape = CircleShape,
                    ) {
                        if (textingMode) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(horizontal = 8.dp),
                            ) {
                                BrandMark(
                                    size = 30.dp,
                                    circular = true,
                                    isTempChat = isTempChat,
                                )
                                Column {
                                    Text(
                                        text = if (isTempChat) "ShallowFind · Temp" else "ShallowFind",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = when {
                                            (isGenerating && aiOutputStarted) || isTypingNextBubble -> "typing…"
                                            isTempChat -> "Not saved"
                                            isLocalMode -> when {
                                                crashedLocalModelId != null -> "Safe mode"
                                                localEngineState is LocalEngineState.Loaded ->
                                                    "Local · ${(localEngineState as LocalEngineState.Loaded).displayName}"
                                                localEngineState is LocalEngineState.Loading -> "Loading model…"
                                                localEngineState is LocalEngineState.Error -> "Load error"
                                                else -> "Local offline ready"
                                            }
                                            connectionState == LMStudioBleClient.ConnectionStatus.READY -> "Online"
                                            else -> "Offline"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if ((isGenerating && aiOutputStarted) || isTypingNextBubble) MaterialTheme.colorScheme.primary
                                        else MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        } else {
                            Column(
                                modifier = Modifier
                                    .align(Alignment.CenterStart)
                                    .padding(horizontal = 16.dp),
                            ) {
                                Text(
                                    text = activeChatTitle,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                if (isTempChat) {
                                    Text(
                                        text = "Not saved",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = Icons.Default.VisibilityOff,
                        contentDescription = "Temp Chat",
                        size = 42.dp,
                        iconSize = 18.dp,
                        tint = if (isTempChat) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        tintColor = if (isTempChat) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else null,
                        onClick = { viewModel.toggleTempChat() },
                    )

                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = if (textingMode) Icons.AutoMirrored.Filled.Chat else Icons.AutoMirrored.Outlined.Chat,
                        contentDescription = if (textingMode) "Switch to normal mode" else "Switch to texting mode",
                        size = 42.dp,
                        iconSize = 18.dp,
                        tint = if (textingMode) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        tintColor = if (textingMode) MaterialTheme.colorScheme.primary.copy(alpha = 0.22f) else null,
                        onClick = { viewModel.toggleTextingMode() },
                    )

                    if ((currentChatId != null) || viewModel.messages.isNotEmpty()) {
                        com.yilai.stuff.core.StuffGlassIconButton(
                            icon = Icons.Default.EditNote,
                            contentDescription = "New chat",
                            size = 42.dp,
                            iconSize = 20.dp,
                            onClick = { viewModel.startNewChat() },
                        )
                    }
                }

                banner?.let { text ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { viewModel.dismissBanner() },
                    ) {
                        Text(
                            text = text,
                            fontSize = 12.sp,
                            color = MaterialTheme.colorScheme.onTertiaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        )
                    }
                }

                val showRemotePicker = !isLocalMode &&
                    transportPref == "ble" &&
                    authState == AuthState.SIGNED_IN &&
                    (remoteCatalog.any { it.provider == "peer_ble" } || selectedRemoteRouteId.startsWith("peer:"))

                if (showRemotePicker) {
                    var modelMenuExpanded by remember { mutableStateOf(false) }
                    val currentChipLabel = when {
                        selectedRemoteRouteId.startsWith("peer:") && selectedRemoteOption != null ->
                            "${selectedRemoteOption!!.peerDeviceName ?: "Peer"} · ${selectedRemoteOption!!.displayName}"
                        selectedRemoteRouteId.startsWith("peer:") ->
                            "Peer Device (Offline)"
                        else -> "ShallowFind (Cloud)"
                    }
                    Box(modifier = Modifier.fillMaxWidth()) {
                        com.yilai.stuff.core.StuffGlassPillButton(
                            label = currentChipLabel,
                            leadingIcon = Icons.Default.Memory,
                            selected = selectedRemoteRouteId.startsWith("peer:"),
                            onClick = {
                                viewModel.refreshRemoteModelCatalog()
                                modelMenuExpanded = true
                            },
                        )

                        DropdownMenu(
                            expanded = modelMenuExpanded,
                            onDismissRequest = { modelMenuExpanded = false },
                        ) {
                            DropdownMenuItem(
                                text = {
                                    val cloudOpt = remoteCatalog.firstOrNull { it.provider != "peer_ble" }
                                    Column {
                                        Text("ShallowFind (Cloud)", fontWeight = FontWeight.Medium)
                                        Text(
                                            text = cloudOpt?.unavailableReason
                                                ?: (cloudOpt?.sourceLabel?.ifBlank { "DeepSeek Cloud" } ?: "DeepSeek Cloud"),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                },
                                trailingIcon = {
                                    if (!selectedRemoteRouteId.startsWith("peer:")) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                    }
                                },
                                onClick = {
                                    modelMenuExpanded = false
                                    viewModel.setRemoteModelRoute("")
                                },
                            )

                            val peerOptions = remoteCatalog.filter { it.provider == "peer_ble" }
                            for (opt in peerOptions) {
                                val selected = selectedRemoteRouteId == opt.routeId
                                DropdownMenuItem(
                                    enabled = workerLinked,
                                    text = {
                                        Column {
                                            Text(
                                                text = "${opt.peerDeviceName ?: "Peer"} · ${opt.displayName}",
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Text(
                                                text = when {
                                                    !workerLinked -> "Requires the same account on both devices"
                                                    opt.busy -> "Busy generating…"
                                                    else -> "Bluetooth Offline · Running in background"
                                                },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    },
                                    trailingIcon = {
                                        if (selected) {
                                            Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                        }
                                    },
                                    onClick = {
                                        modelMenuExpanded = false
                                        viewModel.setRemoteModelRoute(opt.routeId)
                                    },
                                )
                            }
                        }
                    }
                }

                if (!isTempChat || selectedRemoteRouteId.startsWith("peer:")) {
                    upstreamIssue?.let { text ->
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.errorContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text(
                                    text = text,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.weight(1f),
                                )
                                if (selectedRemoteRouteId.startsWith("peer:")) {
                                    TextButton(onClick = { viewModel.setRemoteModelRoute("") }) {
                                        Text("Use Cloud", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            ChatInput(
                text = inputText,
                onTextChange = { inputText = it },
                onSend = {
                    viewModel.sendMessage(inputText, stagedAttachment) {
                        inputText = ""
                        stagedAttachment = null
                    }
                },
                onCancel = { viewModel.cancel() },
                isGenerating = isGenerating,
                enabled = (isTempChat && !selectedRemoteRouteId.startsWith("peer:")) || upstreamIssue == null,
                stagedAttachment = stagedAttachment,
                onAttachmentChange = { stagedAttachment = it },
                supportsImageAttachment = !isLocalMode || localActiveSupportsVision,
                textingMode = textingMode,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        },
    ) { sourceModifier ->
        Box(modifier = sourceModifier.fillMaxSize()) {
            if (isLoadingChat) {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 2.5.dp)
                        Text(
                            text = "Loading conversation…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            } else {
                ChatList(
                    messages = viewModel.messages,
                    isGenerating = isGenerating,
                    isTypingNextBubble = isTypingNextBubble,
                    aiOutputStarted = aiOutputStarted,
                    thinking = thinking,
                    connectionState = connectionState,
                    isTempChat = isTempChat,
                    textingMode = textingMode,
                    greeting = viewModel.launchGreeting,
                    needsLocalModel = isLocalMode && localEngineState !is LocalEngineState.Loaded && crashedLocalModelId == null,
                    onOpenSettings = onOpenSettings,
                    onRegenerate = { viewModel.regenerateLastResponse() },
                    topContentPadding = topInset + 68.dp,
                    bottomContentPadding = bottomInset + 84.dp,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
