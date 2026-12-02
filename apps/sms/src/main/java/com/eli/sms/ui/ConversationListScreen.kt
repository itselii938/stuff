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
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffGlassFab
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassPillButton
import com.yilai.stuff.core.StuffLiquidGlassSurface
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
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

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    Scaffold(
        snackbarHost = { SnackbarHost(snackbarHostState) },
        containerColor = MaterialTheme.colorScheme.background,
        contentWindowInsets = WindowInsets(0, 0, 0, 0)
    ) { _ ->
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                if (inSelectionMode) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        StuffGlassIconButton(
                            icon = Icons.Default.Close,
                            contentDescription = "Cancel selection",
                            onClick = { selectedThreadIds = emptySet() }
                        )
                        StuffLiquidGlassSurface(
                            modifier = Modifier.height(44.dp),
                            shape = CircleShape
                        ) {
                            Box(
                                modifier = Modifier.padding(horizontal = 16.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(
                                    "${selectedThreadIds.size} selected",
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Spacer(Modifier.weight(1f))
                        StuffGlassIconButton(
                            icon = Icons.Default.PushPin,
                            contentDescription = "Pin or unpin",
                            onClick = {
                                performSmsHaptic(context, vibrations)
                                selectedThreadIds.forEach { onTogglePin(it) }
                                selectedThreadIds = emptySet()
                            }
                        )
                        if (state.activeFilter != ConversationFilter.BIN) {
                            StuffGlassIconButton(
                                icon = if (state.activeFilter == ConversationFilter.ARCHIVED) Icons.Default.Unarchive else Icons.Default.Archive,
                                contentDescription = "Archive or unarchive",
                                onClick = {
                                    performSmsHaptic(context, vibrations)
                                    val nextArchive = state.activeFilter != ConversationFilter.ARCHIVED
                                    selectedThreadIds.forEach { onToggleArchive(it, nextArchive) }
                                    selectedThreadIds = emptySet()
                                }
                            )
                        }
                        StuffGlassIconButton(
                            icon = Icons.Default.MarkChatRead,
                            contentDescription = "Mark read",
                            onClick = {
                                performSmsHaptic(context, vibrations)
                                selectedThreadIds.forEach { onMarkRead(it, true) }
                                selectedThreadIds = emptySet()
                            }
                        )
                        StuffGlassIconButton(
                            icon = Icons.Default.Delete,
                            contentDescription = "Delete selected",
                            onClick = {
                                performSmsHaptic(context, vibrations, heavy = true)
                                selectedThreadIds.forEach { onDeleteThread(it) }
                                selectedThreadIds = emptySet()
                            }
                        )
                    }
                } else {
                    val titleFontSize = lerp(34.sp, 22.sp, scrollProgress)
                    val titleAlpha = (1f - scrollProgress).coerceIn(0f, 1f)
                    Column(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(start = 20.dp, end = 16.dp)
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
                                modifier = Modifier
                                    .weight(1f)
                                    .alpha(titleAlpha)
                            )
                            if (state.activeSubscriptions.size > 1) {
                                StuffLiquidGlassSurface(
                                    shape = CircleShape,
                                    modifier = Modifier.testTag(SmsTestTags.MULTI_SIM_BADGE)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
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
                                StuffGlassIconButton(
                                    icon = Icons.Default.DeleteSweep,
                                    contentDescription = "Empty Bin",
                                    onClick = { emptyBinConfirm = true }
                                )
                            }
                            StuffGlassIconButton(
                                icon = Icons.Default.Settings,
                                contentDescription = "Messages settings",
                                onClick = {
                                    performSmsHaptic(context, vibrations)
                                    onOpenSettings()
                                }
                            )
                        }

                        StuffFloatingSearchBar(
                            query = state.searchQuery,
                            onQueryChange = onSearchQueryChange,
                            placeholder = "Search messages or contacts",
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            ConversationFilter.entries.forEach { filter ->
                                val selected = state.activeFilter == filter
                                val filterLabel = when (filter) {
                                    ConversationFilter.ALL -> "All"
                                    ConversationFilter.UNREAD -> "Unread"
                                    ConversationFilter.ARCHIVED -> "Archived"
                                    ConversationFilter.BIN -> "Bin"
                                }
                                val badge = when (filter) {
                                    ConversationFilter.ALL -> null
                                    ConversationFilter.UNREAD -> state.conversations.count {
                                        it.unreadCount > 0 && !it.isArchived && !it.isBinned
                                    }.takeIf { it > 0 }
                                    ConversationFilter.ARCHIVED -> state.archivedCount.takeIf { it > 0 }
                                    ConversationFilter.BIN -> state.binnedCount.takeIf { it > 0 }
                                }
                                StuffGlassPillButton(
                                    label = if (badge != null) "$filterLabel ($badge)" else filterLabel,
                                    selected = selected,
                                    onClick = { onFilterSelected(filter) }
                                )
                            }
                        }
                    }

                    StuffGlassFab(
                        icon = Icons.Default.Add,
                        contentDescription = "New message",
                        onClick = {
                            performSmsHaptic(context, vibrations)
                            onNewMessageClick()
                        },
                        size = 58.dp,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(end = 20.dp, bottom = 20.dp)
                            .graphicsLayer {
                                scaleX = fabScale
                                scaleY = fabScale
                            }
                            .testTag(SmsTestTags.FAB_NEW_MESSAGE)
                    )
                }
            }
        ) { sourceModifier ->
            Box(modifier = sourceModifier.fillMaxSize()) {
                androidx.compose.animation.AnimatedVisibility(
                    visible = state.isLoading && state.conversations.isEmpty(),
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = topInset + 168.dp)
                ) {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }

                if (state.visibleConversations.isEmpty()) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(top = topInset + 168.dp, start = 32.dp, end = 32.dp, bottom = bottomInset + 32.dp)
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
                                    state.activeFilter == ConversationFilter.UNREAD -> "Nothing unread"
                                    state.activeFilter == ConversationFilter.ARCHIVED -> "No archived conversations"
                                    state.activeFilter == ConversationFilter.BIN -> "Bin is empty"
                                    else -> "No messages"
                                },
                                style = MaterialTheme.typography.bodyLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    LazyColumn(
                        state = listState,
                        contentPadding = PaddingValues(top = topInset + 172.dp, bottom = bottomInset + 104.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .fillMaxSize()
                            .testTag(SmsTestTags.CONVERSATION_LIST)
                    ) {
                        if (!state.isDefaultSmsApp && !state.nonDefaultBannerDismissed) {
                            item(key = "banner_non_default") {
                                NonDefaultSmsBanner(
                                    defaultSmsAttempted = state.defaultSmsAttempted,
                                    isRoleSmsAvailable = state.isRoleSmsAvailable,
                                    onRequestDefaultSms = onRequestDefaultSms,
                                    onDismiss = onDismissNonDefaultBanner
                                )
                            }
                        }

                        if (state.isDefaultSmsApp &&
                            (!state.hasReadContactsPermission || !state.hasPostNotificationsPermission) &&
                            !state.optionalBannerDismissed
                        ) {
                            item(key = "banner_optional_perms") {
                                OptionalPermissionsBanner(
                                    onAllow = onRequestOptionalPermissions,
                                    onDismiss = onDismissOptionalBanner
                                )
                            }
                        }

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
                                                performSmsHaptic(context, vibrations)
                                                onToggleArchive(convo.threadId, !convo.isArchived)
                                            }
                                            false
                                        }
                                        SwipeToDismissBoxValue.EndToStart -> {
                                            performSmsHaptic(context, vibrations, heavy = true)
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
                                        performSmsHaptic(context, vibrations)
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
                    performSmsHaptic(context, vibrations, heavy = true)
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
