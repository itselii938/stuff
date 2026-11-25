package com.eli.sms.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Archive
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MarkChatRead
import androidx.compose.material.icons.filled.MarkChatUnread
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.RestoreFromTrash
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.SimCard
import androidx.compose.material.icons.filled.Unarchive
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.eli.sms.ConversationFilter
import com.eli.sms.ConversationSummary
import com.eli.sms.SmsFormatting
import com.eli.sms.SmsStateLogic
import com.eli.sms.SmsUiState
import kotlin.math.min

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConversationListScreen(
    state: SmsUiState,
    onConversationClick: (ConversationSummary) -> Unit,
    onNewMessageClick: () -> Unit,
    onRequestDefaultSms: () -> Unit,
    onDismissNonDefaultBanner: () -> Unit,
    onRequestOptionalPermissions: () -> Unit,
    onDismissOptionalBanner: () -> Unit,
    onFilterSelected: (ConversationFilter) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onTogglePin: (Long) -> Unit,
    onToggleArchive: (Long, Boolean) -> Unit,
    onMarkRead: (Long, Boolean) -> Unit,
    onDeleteThread: (Long) -> Unit,
    onRestoreThread: (Long) -> Unit = {},
    onEmptyBin: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onDismissSnackbar: () -> Unit = {},
    onToggleMute: (Long) -> Unit = {},
    onToggleLock: (Long) -> Unit = {}
) {
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val listState = rememberLazyListState()
    var pendingDelete by remember { mutableStateOf<ConversationSummary?>(null) }
    var selectedThreadIds by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var emptyBinConfirm by remember { mutableStateOf(false) }

    val glassUi = state.settings.glassUiEnabled
    val vibrations = state.settings.vibrationsEnabled
    val inSelectionMode = selectedThreadIds.isNotEmpty()
    val visibleIds = remember(state.visibleConversations) {
        state.visibleConversations.map { it.threadId }.toSet()
    }

    LaunchedEffect(visibleIds) {
        selectedThreadIds = selectedThreadIds intersect visibleIds
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage
        if (msg != null) {
            snackbarHostState.showSnackbar(msg)
            onDismissSnackbar()
        }
    }

    val scrollProgress by remember {
        derivedStateOf {
            val offset = if (listState.firstVisibleItemIndex > 0) 400f else listState.firstVisibleItemScrollOffset.toFloat()
            min(1f, offset / 260f)
        }
    }

    val fabInteraction = remember { MutableInteractionSource() }
    val fabPressed by fabInteraction.collectIsPressedAsState()
    val fabScale by animateFloatAsState(
        targetValue = if (fabPressed && glassUi) 0.88f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "fab_scale"
    )

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            if (inSelectionMode) {
                TopAppBar(
                    navigationIcon = {
                        IconButton(onClick = { selectedThreadIds = emptySet() }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel selection")
                        }
                    },
                    title = { Text("${selectedThreadIds.size} selected", fontWeight = FontWeight.SemiBold) },
                    actions = {
                        IconButton(onClick = {
                            performXinHaptic(context, vibrations)
                            selectedThreadIds.forEach { onTogglePin(it) }
                            selectedThreadIds = emptySet()
                        }) {
                            Icon(Icons.Default.PushPin, contentDescription = "Pin or unpin")
                        }
                        if (state.activeFilter != ConversationFilter.BIN) {
                            IconButton(onClick = {
                                performXinHaptic(context, vibrations)
                                val nextArchive = state.activeFilter != ConversationFilter.ARCHIVED
                                selectedThreadIds.forEach { onToggleArchive(it, nextArchive) }
                                selectedThreadIds = emptySet()
                            }) {
                                Icon(
                                    if (state.activeFilter == ConversationFilter.ARCHIVED) Icons.Default.Unarchive else Icons.Default.Archive,
                                    contentDescription = "Archive or unarchive"
                                )
                            }
                        }
                        IconButton(onClick = {
                            performXinHaptic(context, vibrations)
                            selectedThreadIds.forEach { onMarkRead(it, true) }
                            selectedThreadIds = emptySet()
                        }) {
                            Icon(Icons.Default.MarkChatRead, contentDescription = "Mark read")
                        }
                        IconButton(onClick = {
                            performXinHaptic(context, vibrations, heavy = true)
                            selectedThreadIds.forEach { onDeleteThread(it) }
                            selectedThreadIds = emptySet()
                        }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete selected")
                        }
                    }
                )
            } else {
                val bg = MaterialTheme.colorScheme.background
                val heroPhoto = remember(state.conversations) {
                    state.conversations.firstOrNull { !it.photoUri.isNullOrBlank() }?.photoUri
                }
                val titleFontSize = lerp(38.sp, 22.sp, scrollProgress)
                val headerTopPad = lerp(10.dp, 2.dp, scrollProgress)

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(bg)
                ) {
                    if (glassUi && heroPhoto != null && scrollProgress < 0.95f) {
                        AsyncImage(
                            model = heroPhoto,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .matchParentSize()
                                .alpha((1f - scrollProgress) * 0.28f)
                                .blur(16.dp)
                        )
                        Box(
                            modifier = Modifier
                                .matchParentSize()
                                .background(
                                    Brush.verticalGradient(
                                        listOf(Color.Transparent, bg)
                                    )
                                )
                        )
                    }
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(start = 20.dp, end = 8.dp, top = headerTopPad, bottom = 6.dp)
                    ) {
                        Text(
                            text = when (state.activeFilter) {
                                ConversationFilter.ARCHIVED -> "Archived"
                                ConversationFilter.BIN -> "Bin"
                                else -> "Messages"
                            },
                            fontSize = titleFontSize,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f)
                        )
                        if (state.activeSubscriptions.size > 1) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                modifier = Modifier
                                    .padding(end = 4.dp)
                                    .testTag(SmsTestTags.MULTI_SIM_BADGE)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                                ) {
                                    Icon(
                                        Icons.Default.SimCard,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(14.dp)
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "${state.activeSubscriptions.size} SIMs",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.primary,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        }
                        if (state.activeFilter == ConversationFilter.BIN && state.visibleConversations.isNotEmpty()) {
                            IconButton(onClick = { emptyBinConfirm = true }) {
                                Icon(Icons.Default.DeleteSweep, contentDescription = "Empty Bin")
                            }
                        }
                        IconButton(onClick = {
                            performXinHaptic(context, vibrations)
                            onOpenSettings()
                        }) {
                            Icon(Icons.Default.Settings, contentDescription = "Messages settings")
                        }
                    }
                }
            }
        },
        floatingActionButton = {
            if (!inSelectionMode) {
                FloatingActionButton(
                    onClick = {
                        performXinHaptic(context, vibrations)
                        onNewMessageClick()
                    },
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    shape = CircleShape,
                    interactionSource = fabInteraction,
                    modifier = Modifier
                        .size(62.dp)
                        .graphicsLayer {
                            scaleX = fabScale
                            scaleY = fabScale
                        }
                        .testTag(SmsTestTags.FAB_NEW_MESSAGE)
                ) {
                    Icon(Icons.Default.Add, contentDescription = "New message", modifier = Modifier.size(30.dp))
                }
            }
        }
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                if (!state.isDefaultSmsApp && !state.nonDefaultBannerDismissed) {
                    NonDefaultSmsBanner(
                        defaultSmsAttempted = state.defaultSmsAttempted,
                        isRoleSmsAvailable = state.isRoleSmsAvailable,
                        onRequestDefaultSms = onRequestDefaultSms,
                        onDismiss = onDismissNonDefaultBanner
                    )
                }

                if (state.isDefaultSmsApp &&
                    (!state.hasReadContactsPermission || !state.hasPostNotificationsPermission) &&
                    !state.optionalBannerDismissed
                ) {
                    OptionalPermissionsBanner(
                        onAllow = onRequestOptionalPermissions,
                        onDismiss = onDismissOptionalBanner
                    )
                }

                OutlinedTextField(
                    value = state.searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search messages & contacts") },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (state.searchQuery.isNotEmpty()) {
                            IconButton(
                                onClick = { onSearchQueryChange("") },
                                modifier = Modifier.testTag(SmsTestTags.BTN_CLEAR_SEARCH)
                            ) {
                                Icon(Icons.Default.Close, contentDescription = "Clear search")
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(
                            alpha = if (glassUi) 0.72f else 1f
                        ),
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer.copy(
                            alpha = if (glassUi) 0.6f else 1f
                        ),
                        focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.55f),
                        unfocusedBorderColor = Color.Gray.copy(alpha = 0.25f)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp)
                        .testTag(SmsTestTags.INBOX_SEARCH_FIELD)
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                ) {
                    FilterChip(
                        selected = state.activeFilter == ConversationFilter.ALL,
                        onClick = { onFilterSelected(ConversationFilter.ALL) },
                        label = { Text("All") },
                        shape = CircleShape,
                        modifier = Modifier.testTag(SmsTestTags.FILTER_ALL)
                    )
                    FilterChip(
                        selected = state.activeFilter == ConversationFilter.UNREAD,
                        onClick = { onFilterSelected(ConversationFilter.UNREAD) },
                        label = { Text("Unread") },
                        shape = CircleShape,
                        modifier = Modifier.testTag(SmsTestTags.FILTER_UNREAD)
                    )
                    FilterChip(
                        selected = state.activeFilter == ConversationFilter.ARCHIVED,
                        onClick = { onFilterSelected(ConversationFilter.ARCHIVED) },
                        label = {
                            Text(if (state.archivedCount > 0) "Archived (${state.archivedCount})" else "Archived")
                        },
                        shape = CircleShape,
                        modifier = Modifier.testTag(SmsTestTags.FILTER_ARCHIVED)
                    )
                    FilterChip(
                        selected = state.activeFilter == ConversationFilter.BIN,
                        onClick = { onFilterSelected(ConversationFilter.BIN) },
                        label = {
                            Text(if (state.binnedCount > 0) "Bin (${state.binnedCount})" else "Bin")
                        },
                        shape = CircleShape,
                        modifier = Modifier.testTag(SmsTestTags.FILTER_BIN)
                    )
                }

                AnimatedVisibility(visible = state.isLoading && state.conversations.isEmpty()) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (state.visibleConversations.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(32.dp)
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = when (state.activeFilter) {
                                    ConversationFilter.BIN -> Icons.Default.DeleteSweep
                                    ConversationFilter.ARCHIVED -> Icons.Default.Archive
                                    else -> Icons.Default.MarkChatUnread
                                },
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(44.dp)
                            )
                            Spacer(Modifier.height(10.dp))
                            Text(
                                text = when {
                                    state.searchQuery.isNotBlank() -> "No matching conversations"
                                    state.activeFilter == ConversationFilter.UNREAD -> "All caught up — no unread messages"
                                    state.activeFilter == ConversationFilter.ARCHIVED -> "No archived conversations"
                                    state.activeFilter == ConversationFilter.BIN -> "Bin is empty"
                                    else -> "No messages yet"
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = 4.dp, bottom = 104.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(SmsTestTags.CONVERSATION_LIST)
                    ) {
                        items(
                            items = state.visibleConversations,
                            key = { it.threadId }
                        ) { convo ->
                            val isSelected = convo.threadId in selectedThreadIds
                            val dismissState = rememberSwipeToDismissBoxState(
                                confirmValueChange = { value ->
                                    when (value) {
                                        SwipeToDismissBoxValue.StartToEnd -> {
                                            if (state.activeFilter != ConversationFilter.BIN) {
                                                performXinHaptic(context, vibrations)
                                                onToggleArchive(convo.threadId, !convo.isArchived)
                                            }
                                            false
                                        }
                                        SwipeToDismissBoxValue.EndToStart -> {
                                            performXinHaptic(context, vibrations, heavy = true)
                                            pendingDelete = convo
                                            false
                                        }
                                        else -> false
                                    }
                                }
                            )

                            SwipeToDismissBox(
                                state = dismissState,
                                enableDismissFromStartToEnd = !inSelectionMode && state.activeFilter != ConversationFilter.BIN,
                                enableDismissFromEndToStart = !inSelectionMode,
                                backgroundContent = {
                                    val dir = dismissState.dismissDirection
                                    val pillShape = RoundedCornerShape(if (glassUi) 30.dp else 18.dp)
                                    val bgTint = when (dir) {
                                        SwipeToDismissBoxValue.StartToEnd -> Color(0xFF1E88E5)
                                        SwipeToDismissBoxValue.EndToStart -> Color(0xFFDC2626)
                                        else -> Color.Transparent
                                    }
                                    val align = when (dir) {
                                        SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                                        SwipeToDismissBoxValue.EndToStart -> Alignment.CenterEnd
                                        else -> Alignment.Center
                                    }
                                    val icon = when (dir) {
                                        SwipeToDismissBoxValue.StartToEnd ->
                                            if (convo.isArchived) Icons.Default.Unarchive else Icons.Default.Archive
                                        SwipeToDismissBoxValue.EndToStart -> Icons.Default.Delete
                                        else -> null
                                    }
                                    Box(
                                        contentAlignment = align,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .padding(horizontal = 12.dp)
                                            .clip(pillShape)
                                            .background(bgTint.copy(alpha = 0.9f))
                                            .padding(horizontal = 24.dp)
                                    ) {
                                        if (icon != null) {
                                            Icon(icon, contentDescription = null, tint = Color.White)
                                        }
                                    }
                                }
                            ) {
                                ConversationRowItem(
                                    convo = convo,
                                    inBin = state.activeFilter == ConversationFilter.BIN,
                                    isSelected = isSelected,
                                    glassUi = glassUi,
                                    vibrations = vibrations,
                                    onClick = {
                                        performXinHaptic(context, vibrations)
                                        if (inSelectionMode) {
                                            selectedThreadIds = if (isSelected) {
                                                selectedThreadIds - convo.threadId
                                            } else {
                                                selectedThreadIds + convo.threadId
                                            }
                                        } else {
                                            onConversationClick(convo)
                                        }
                                    },
                                    onLongClick = {
                                        selectedThreadIds = if (isSelected) {
                                            selectedThreadIds - convo.threadId
                                        } else {
                                            selectedThreadIds + convo.threadId
                                        }
                                    },
                                    onTogglePin = { onTogglePin(convo.threadId) },
                                    onToggleMute = { onToggleMute(convo.threadId) },
                                    onToggleLock = { onToggleLock(convo.threadId) },
                                    onToggleArchive = { onToggleArchive(convo.threadId, !convo.isArchived) },
                                    onToggleRead = { onMarkRead(convo.threadId, convo.unreadCount > 0) },
                                    onRestore = { onRestoreThread(convo.threadId) },
                                    onDeleteRequest = { pendingDelete = convo }
                                )
                            }
                        }
                    }
                }
            }

            if (glassUi) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp)
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, MaterialTheme.colorScheme.background.copy(alpha = 0.88f))
                            )
                        )
                )
            }
        }
    }

    pendingDelete?.let { target ->
        val permanent = state.activeFilter == ConversationFilter.BIN || target.isBinned
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(if (permanent) "Delete permanently?" else "Delete conversation?") },
            text = {
                val label = target.displayName.ifBlank { target.addresses.joinToString(", ") }
                Text(
                    if (permanent) {
                        "Permanently delete messages with $label? This cannot be undone."
                    } else {
                        "Move conversation with $label to Bin?"
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onDeleteThread(target.threadId)
                        pendingDelete = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) { Text("Cancel") }
            }
        )
    }

    if (emptyBinConfirm) {
        AlertDialog(
            onDismissRequest = { emptyBinConfirm = false },
            title = { Text("Empty Bin?") },
            text = { Text("Permanently delete all conversations in Bin? This cannot be undone.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        onEmptyBin()
                        emptyBinConfirm = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Empty Bin") }
            },
            dismissButton = {
                TextButton(onClick = { emptyBinConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun NonDefaultSmsBanner(
    defaultSmsAttempted: Boolean,
    isRoleSmsAvailable: Boolean,
    onRequestDefaultSms: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)),
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .testTag(SmsTestTags.NON_DEFAULT_SMS_BANNER)
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "Messages is in read-only mode",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Spacer(Modifier.height(4.dp))
            Text(
                text = if (!isRoleSmsAvailable) {
                    "This device cannot hold the default SMS role (multi-user or restricted profile)."
                } else if (defaultSmsAttempted) {
                    "Sending & deleting SMS/MMS require Messages to be your default SMS app."
                } else {
                    "Set Messages as your default SMS app to send replies and manage threads."
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Row(
                horizontalArrangement = Arrangement.End,
                modifier = Modifier.fillMaxWidth()
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Not now")
                }
                if (isRoleSmsAvailable) {
                    Spacer(Modifier.width(8.dp))
                    Button(
                        onClick = onRequestDefaultSms,
                        modifier = Modifier.testTag(SmsTestTags.BTN_SET_DEFAULT_SMS)
                    ) {
                        Text(if (defaultSmsAttempted) "Retry Default SMS" else "Set as Default SMS")
                    }
                }
            }
        }
    }
}

@Composable
private fun OptionalPermissionsBanner(
    onAllow: () -> Unit,
    onDismiss: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        ) {
            Text(
                text = "Grant Contacts & Notification access to show contact names and alerts.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onDismiss) { Text("Hide") }
            TextButton(onClick = onAllow) { Text("Allow") }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ConversationRowItem(
    convo: ConversationSummary,
    inBin: Boolean,
    isSelected: Boolean,
    glassUi: Boolean,
    vibrations: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit,
    onTogglePin: () -> Unit,
    onToggleMute: () -> Unit,
    onToggleLock: () -> Unit,
    onToggleArchive: () -> Unit,
    onToggleRead: () -> Unit,
    onRestore: () -> Unit,
    onDeleteRequest: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed && glassUi) 0.97f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow),
        label = "row_scale"
    )

    val title = convo.displayName.ifBlank { convo.addresses.joinToString(", ").ifBlank { "Unknown" } }
    val (previewText, isDraft) = SmsStateLogic.formatConversationSnippet(convo.snippet, convo.draftText)
    val isUnread = convo.unreadCount > 0
    val cardShape = RoundedCornerShape(if (glassUi) 30.dp else 18.dp)

    Surface(
        shape = cardShape,
        color = when {
            isSelected -> MaterialTheme.colorScheme.primary.copy(alpha = 0.2f)
            glassUi -> MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.62f)
            convo.isPinned -> MaterialTheme.colorScheme.surfaceContainer
            else -> MaterialTheme.colorScheme.surfaceContainerLow
        },
        border = BorderStroke(
            width = if (isSelected) 1.5.dp else 1.dp,
            color = when {
                isSelected -> MaterialTheme.colorScheme.primary
                glassUi -> Color.Gray.copy(alpha = 0.28f)
                else -> Color.Transparent
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(cardShape)
            .combinedClickable(
                interactionSource = interaction,
                indication = androidx.compose.foundation.LocalIndication.current,
                onClick = onClick,
                onLongClick = {
                    performXinHaptic(context, vibrations, heavy = true)
                    haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                    onLongClick()
                }
            )
            .testTag(SmsTestTags.conversationRow(convo.threadId))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 13.dp)
        ) {
            SmsContactAvatar(
                displayName = title,
                photoUri = convo.photoUri,
                size = 52.dp,
                unreadDot = isUnread,
                isSelected = isSelected
            )

            Spacer(Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = if (isUnread) FontWeight.Bold else FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    if (convo.isLocked && !inBin) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = "Locked",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp).padding(end = 2.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                    }
                    if (convo.isMuted && !inBin) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.VolumeOff,
                            contentDescription = "Muted",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp).padding(end = 2.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                    }
                    if (convo.isPinned && !inBin) {
                        Icon(
                            imageVector = Icons.Default.PushPin,
                            contentDescription = "Pinned",
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(14.dp).padding(end = 2.dp)
                        )
                        Spacer(Modifier.width(3.dp))
                    }
                    Text(
                        text = SmsFormatting.formatConversationTime(convo.timestampMs),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = if (isUnread) FontWeight.Bold else FontWeight.Normal,
                        color = if (isUnread) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(3.dp))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = if (convo.isLocked) {
                            "Locked conversation"
                        } else {
                            previewText.ifBlank { if (convo.hasAttachment) "MMS attachment" else "" }
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = if (isUnread) FontWeight.SemiBold else FontWeight.Normal,
                        color = when {
                            convo.isLocked -> MaterialTheme.colorScheme.onSurfaceVariant
                            isDraft -> MaterialTheme.colorScheme.error
                            isUnread -> MaterialTheme.colorScheme.onSurface
                            else -> MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )

                    if (isUnread) {
                        Spacer(Modifier.width(8.dp))
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primary)
                                .padding(horizontal = 7.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = convo.unreadCount.toString(),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.testTag(SmsTestTags.conversationMenu(convo.threadId))
                ) {
                    Icon(
                        imageVector = Icons.Default.MoreVert,
                        contentDescription = "Conversation actions",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false }
                ) {
                    if (inBin) {
                        DropdownMenuItem(
                            text = { Text("Restore") },
                            leadingIcon = { Icon(Icons.Default.RestoreFromTrash, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onRestore()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete Forever") },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDeleteRequest()
                            }
                        )
                    } else {
                        DropdownMenuItem(
                            text = { Text(if (convo.isPinned) "Unpin" else "Pin") },
                            leadingIcon = { Icon(Icons.Default.PushPin, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onTogglePin()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (convo.isMuted) "Unmute notifications" else "Mute notifications") },
                            leadingIcon = {
                                Icon(
                                    if (convo.isMuted) Icons.Default.NotificationsActive else Icons.AutoMirrored.Filled.VolumeOff,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleMute()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (convo.isLocked) "Unlock chat" else "Lock chat") },
                            leadingIcon = {
                                Icon(
                                    if (convo.isLocked) Icons.Default.LockOpen else Icons.Default.Lock,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleLock()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (convo.isArchived) "Unarchive" else "Archive") },
                            leadingIcon = {
                                Icon(
                                    if (convo.isArchived) Icons.Default.Unarchive else Icons.Default.Archive,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleArchive()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isUnread) "Mark read" else "Mark unread") },
                            leadingIcon = {
                                Icon(
                                    if (isUnread) Icons.Default.MarkChatRead else Icons.Default.MarkChatUnread,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                menuExpanded = false
                                onToggleRead()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Delete") },
                            leadingIcon = { Icon(Icons.Default.Delete, contentDescription = null) },
                            onClick = {
                                menuExpanded = false
                                onDeleteRequest()
                            }
                        )
                    }
                }
            }
        }
    }
}
