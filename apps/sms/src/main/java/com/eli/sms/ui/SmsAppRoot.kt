package com.eli.sms.ui

import android.Manifest
import android.app.role.RoleManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.eli.sms.SmsRoute
import com.eli.sms.SmsViewModel
import com.google.accompanist.permissions.ExperimentalPermissionsApi
import com.google.accompanist.permissions.rememberMultiplePermissionsState
import com.yilai.stuff.core.StuffChannels
import com.yilai.stuff.core.StuffPermissionBroker
import com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher
import com.yilai.stuff.core.launchFilePicker

private val CORE_SMS_PERMISSIONS = listOf(
    Manifest.permission.READ_SMS,
    Manifest.permission.SEND_SMS,
    Manifest.permission.RECEIVE_SMS,
    Manifest.permission.RECEIVE_MMS,
    Manifest.permission.RECEIVE_WAP_PUSH
)

private val OPTIONAL_SMS_PERMISSIONS = arrayOf(
    Manifest.permission.READ_CONTACTS,
    Manifest.permission.READ_PHONE_STATE,
    Manifest.permission.POST_NOTIFICATIONS
)

@OptIn(ExperimentalPermissionsApi::class)
@Composable
fun SmsAppRoot(viewModel: SmsViewModel) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsState()
    val route by viewModel.route.collectAsState()

    val corePermissionsState = rememberMultiplePermissionsState(CORE_SMS_PERMISSIONS)
    var sessionBrokerGranted by remember {
        mutableStateOf(
            CORE_SMS_PERMISSIONS.all { StuffPermissionBroker.hasEffectivePermission(context, "sms", it) }
        )
    }
    val permissionPrefs = remember { context.getSharedPreferences("sms_permissions", Context.MODE_PRIVATE) }
    var hasRequestedOnce by remember { mutableStateOf(permissionPrefs.getBoolean("requested_once", false)) }

    val corePermissionLauncher = rememberStuffMultiplePermissionsLauncher("sms") { results ->
        hasRequestedOnce = true
        permissionPrefs.edit().putBoolean("requested_once", true).apply()
        val coreOk = CORE_SMS_PERMISSIONS.all {
            results[it] == true || StuffPermissionBroker.isOsGranted(context, it)
        }
        if (coreOk) {
            sessionBrokerGranted = true
            viewModel.onResume()
        }
    }

    val optionalPermissionLauncher = rememberStuffMultiplePermissionsLauncher("sms") {
        viewModel.onResume()
    }

    val roleLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        viewModel.markDefaultSmsAttempted()
        viewModel.onResume()
    }

    val pickVisualMediaLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.addAttachmentUri(uri)
        }
    }

    val pickFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                context.contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION
                )
            }
            viewModel.addAttachmentUri(uri)
        }
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        if (CORE_SMS_PERMISSIONS.all { StuffPermissionBroker.hasEffectivePermission(context, "sms", it) }) {
            sessionBrokerGranted = true
        }
        viewModel.onResume()
    }

    LifecycleEventEffect(Lifecycle.Event.ON_PAUSE) {
        viewModel.onPause()
    }

    val requestDefaultSmsRole: () -> Unit = {
        val roleManager = context.getSystemService(RoleManager::class.java)
        if (roleManager != null && roleManager.isRoleAvailable(RoleManager.ROLE_SMS)) {
            if (!roleManager.isRoleHeld(RoleManager.ROLE_SMS)) {
                roleLauncher.launch(roleManager.createRequestRoleIntent(RoleManager.ROLE_SMS))
            } else {
                viewModel.onResume()
            }
        } else {
            viewModel.showMessage("Default SMS role is not available on this device.")
        }
    }

    val hasCoreAccess = corePermissionsState.allPermissionsGranted && sessionBrokerGranted

    Surface(modifier = Modifier.fillMaxSize()) {
        if (!hasCoreAccess) {
            SmsPermissionRationaleScreen(
                attempted = hasRequestedOnce,
                showSettingsFallback = hasRequestedOnce && !corePermissionsState.shouldShowRationale,
                onRequestPermissions = {
                    hasRequestedOnce = true
                    permissionPrefs.edit().putBoolean("requested_once", true).apply()
                    corePermissionLauncher.launch(CORE_SMS_PERMISSIONS.toTypedArray())
                },
                onOpenSettings = {
                    val settingsIntent = Intent(
                        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                        Uri.fromParts("package", context.packageName, null)
                    )
                    context.startActivity(settingsIntent)
                }
            )
            return@Surface
        }

        when (val activeRoute = route) {
            SmsRoute.Inbox -> {
                ConversationListScreen(
                    state = uiState,
                    onConversationClick = { convo ->
                        viewModel.openThread(convo.threadId, convo.addresses)
                    },
                    onNewMessageClick = { viewModel.openNewMessage() },
                    onRequestDefaultSms = requestDefaultSmsRole,
                    onDismissNonDefaultBanner = { viewModel.dismissNonDefaultBanner() },
                    onRequestOptionalPermissions = {
                        optionalPermissionLauncher.launch(OPTIONAL_SMS_PERMISSIONS)
                    },
                    onDismissOptionalBanner = { viewModel.dismissOptionalBanner() },
                    onFilterSelected = { viewModel.setFilter(it) },
                    onSearchQueryChange = { viewModel.setSearchQuery(it) },
                    onTogglePin = { viewModel.togglePin(it) },
                    onToggleArchive = { tid, archived -> viewModel.setArchived(tid, archived) },
                    onMarkRead = { tid, read -> viewModel.markThreadRead(tid, read) },
                    onDeleteThread = { viewModel.deleteThread(it) },
                    onRestoreThread = { viewModel.restoreFromBin(it) },
                    onEmptyBin = { viewModel.emptyBin() },
                    onOpenSettings = { viewModel.openSettings() },
                    onDismissSnackbar = { viewModel.clearSnackbar() },
                    onToggleMute = { viewModel.toggleMute(it) },
                    onToggleLock = { viewModel.toggleLock(it) }
                )
            }

            SmsRoute.Settings -> {
                BackHandler { viewModel.navigateBackToInbox() }
                SmsSettingsScreen(
                    settings = uiState.settings,
                    blockedAddresses = uiState.blockedAddresses,
                    archivedCount = uiState.archivedCount,
                    binnedCount = uiState.binnedCount,
                    isDefaultSmsApp = uiState.isDefaultSmsApp,
                    onBack = { viewModel.navigateBackToInbox() },
                    onUpdateSettings = { viewModel.updateSettings(it) },
                    onUnblockAddress = { viewModel.unblockAddress(it) },
                    onOpenFolderFilter = { filter -> viewModel.openInboxFilter(filter) },
                    onEmptyBin = { viewModel.emptyBin() },
                    onRequestDefaultSms = requestDefaultSmsRole,
                    onOpenNotificationSettings = {
                        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                            putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
                        }
                        context.startActivity(intent)
                    }
                )
            }

            is SmsRoute.Thread -> {
                BackHandler { viewModel.navigateBackToInbox() }
                val activeThreadSummary = uiState.conversations.firstOrNull { it.threadId == activeRoute.threadId }
                val threadScheduled = uiState.scheduledMessages.filter {
                    it.threadId == activeRoute.threadId || it.recipients == activeRoute.recipients
                }
                ThreadScreen(
                    title = uiState.activeThreadTitle,
                    subtitle = uiState.activeThreadSubtitle,
                    photoUri = uiState.activeThreadPhotoUri,
                    messages = uiState.activeThreadMessages,
                    composerText = uiState.composerText,
                    composerAttachments = uiState.composerAttachments,
                    activeSubscriptions = uiState.activeSubscriptions,
                    selectedSubscriptionId = uiState.selectedSubscriptionId,
                    isSending = uiState.isSending,
                    isDefaultSmsApp = uiState.isDefaultSmsApp,
                    defaultSmsAttempted = uiState.defaultSmsAttempted,
                    snackbarMessage = uiState.snackbarMessage,
                    onBack = { viewModel.navigateBackToInbox() },
                    onDial = { number ->
                        val dialIntent = Intent(Intent.ACTION_DIAL, Uri.parse("tel:$number"))
                        runCatching { context.startActivity(dialIntent) }
                    },
                    onDeleteThread = {
                        activeRoute.threadId?.let { viewModel.deleteThread(it) }
                    },
                    onRequestDefaultSms = requestDefaultSmsRole,
                    onComposerTextChange = { viewModel.updateComposerText(it) },
                    onCycleSim = { viewModel.cycleSelectedSubscription() },
                    onPickPhotoVideo = {
                        pickVisualMediaLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    },
                    onPickFile = { pickFileLauncher.launchFilePicker(context, arrayOf("*/*")) },
                    onRemoveAttachment = { viewModel.removeAttachment(it) },
                    onDropAttachmentUri = { uri -> viewModel.addAttachmentUri(uri) },
                    onSend = { viewModel.sendCurrentMessage() },
                    onRetryMessage = { viewModel.retryMessage(it) },
                    onDeleteMessage = { viewModel.deleteMessage(it) },
                    settings = uiState.settings,
                    onDismissSnackbar = { viewModel.clearSnackbar() },
                    isThreadPinned = activeThreadSummary?.isPinned == true,
                    isThreadMuted = activeThreadSummary?.isMuted == true,
                    isThreadLocked = activeThreadSummary?.isLocked == true,
                    conversations = uiState.conversations,
                    messageReactions = uiState.messageReactions,
                    scheduledMessages = threadScheduled,
                    onTogglePin = { activeRoute.threadId?.let { viewModel.togglePin(it) } },
                    onToggleMute = { activeRoute.threadId?.let { viewModel.toggleMute(it) } },
                    onToggleLock = { activeRoute.threadId?.let { viewModel.toggleLock(it) } },
                    onToggleArchive = {
                        activeRoute.threadId?.let { tid ->
                            viewModel.setArchived(tid, !(activeThreadSummary?.isArchived ?: false))
                            viewModel.navigateBackToInbox()
                        }
                    },
                    onToggleReaction = { msg, emoji -> viewModel.toggleReaction(msg, emoji) },
                    onHeartMessage = { msg -> viewModel.heartMessage(msg) },
                    onDeleteMessages = { msgs -> viewModel.deleteMessages(msgs) },
                    onForwardMessages = { addr, tid, body -> viewModel.forwardMessagesTo(addr, tid, body) },
                    contactSuggestions = uiState.contactSuggestions,
                    onSearchContacts = { viewModel.loadContactSuggestions(it) },
                    onScheduleMessage = { raw -> viewModel.scheduleMessage(activeRoute.threadId, activeRoute.recipients, raw) },
                    onCancelScheduled = { id -> viewModel.cancelScheduledMessage(id) },
                    onSendScheduledNow = { id -> viewModel.sendScheduledNow(id) },
                    onAddVoiceRecording = { file -> viewModel.addVoiceRecordingFile(file) }
                )
            }

            is SmsRoute.NewMessage -> {
                BackHandler { viewModel.navigateBackToInbox() }
                NewMessageSheet(
                    initialRecipients = activeRoute.initialRecipients,
                    composerText = uiState.composerText,
                    composerAttachments = uiState.composerAttachments,
                    contactSuggestions = uiState.contactSuggestions,
                    hasContactsPermission = uiState.hasReadContactsPermission,
                    activeSubscriptions = uiState.activeSubscriptions,
                    selectedSubscriptionId = uiState.selectedSubscriptionId,
                    isSending = uiState.isSending,
                    onBack = { viewModel.navigateBackToInbox() },
                    onRecipientQueryChange = { viewModel.loadContactSuggestions(it) },
                    onComposerTextChange = { viewModel.updateComposerText(it) },
                    onCycleSim = { viewModel.cycleSelectedSubscription() },
                    onPickPhotoVideo = {
                        pickVisualMediaLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo)
                        )
                    },
                    onPickFile = { pickFileLauncher.launchFilePicker(context, arrayOf("*/*")) },
                    onRemoveAttachment = { viewModel.removeAttachment(it) },
                    onSendToRecipients = { recipients ->
                        viewModel.sendCurrentMessage(recipientsOverride = recipients)
                    },
                    onRequestContactsPermission = {
                        optionalPermissionLauncher.launch(arrayOf(Manifest.permission.READ_CONTACTS))
                    }
                )
            }
        }
    }
}

@Composable
fun SmsPermissionRationaleScreen(
    attempted: Boolean,
    showSettingsFallback: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenSettings: () -> Unit
) {
    var showSteps by remember { mutableStateOf(false) }
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.Message,
                contentDescription = null,
                modifier = Modifier.size(56.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "SMS & MMS Permissions Required",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Messages needs SMS access to read, send and receive texts.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )

            if (!attempted) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = "Heads up before you tap",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "Android will likely say “This app was denied access to SMS”. " +
                                "${StuffChannels.current.appLabel} came from an APK, not Play, so " +
                                "Android blocks SMS until you " +
                                "allow restricted settings once. Nothing is broken.",
style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (showSettingsFallback) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "Android blocked the request",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "1. Tap Open App Info below.\n" +
                                "2. Tap the three-dot menu in the top right.\n" +
                                "3. Tap Allow restricted settings.\n" +
                                "4. Come back and tap Grant SMS Permissions again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "If that menu has no such entry, the app already has unrestricted settings. " +
                                "Use App permissions on the same screen instead.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            } else if (showSteps) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = "If Android blocks it",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold
                        )
                        Text(
                            text = "1. Open App info for ${StuffChannels.current.appLabel}.\n" +
                                "2. Tap the three-dot menu in the top right.\n" +
                                "3. Tap Allow restricted settings.\n" +
                                "4. Return here and grant SMS again.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (showSettingsFallback) {
                Button(onClick = onOpenSettings, modifier = Modifier.fillMaxWidth()) {
                    Text("Open App Info")
                }
                OutlinedButton(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                    Text("Try again")
                }
            } else {
                Button(onClick = onRequestPermissions, modifier = Modifier.fillMaxWidth()) {
                    Text(if (attempted) "Grant SMS Permissions Again" else "Grant SMS Permissions")
                }
                TextButton(onClick = { showSteps = !showSteps }) {
                    Text(if (showSteps) "Hide the steps" else "Show me the steps if it gets blocked")
                }
            }
        }
    }
}
