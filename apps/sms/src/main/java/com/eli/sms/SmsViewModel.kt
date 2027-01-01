package com.eli.sms

import android.Manifest
import android.app.Application
import android.content.Intent
import com.yilai.stuff.core.StuffAppIntents
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class SmsViewModel(
    application: Application,
    val repository: SmsRepository,
    val smsGateway: SmsGateway,
    val localStateStore: SmsLocalStateStore,
    private val savedStateHandle: androidx.lifecycle.SavedStateHandle = androidx.lifecycle.SavedStateHandle()
) : AndroidViewModel(application) {

    private val _uiState = MutableStateFlow(SmsUiState())
    val uiState: StateFlow<SmsUiState> = _uiState.asStateFlow()

    private val _route = MutableStateFlow<SmsRoute>(SmsRoute.Inbox)
    val route: StateFlow<SmsRoute> = _route.asStateFlow()

    private var observerJob: Job? = null
    private var debounceRefreshJob: Job? = null
    private var draftSaveJob: Job? = null
    private var searchJob: Job? = null

    init {
        startObservingTelephony()
        startSchedulerLoop()
    }

    private fun startSchedulerLoop() {
        viewModelScope.launch {
            while (true) {
                flushDueScheduledMessages()
                delay(15_000L)
            }
        }
    }

    private suspend fun flushDueScheduledMessages() {
        if (!repository.isDefaultSmsApp()) return
        val now = System.currentTimeMillis()
        val due = localStateStore.getScheduledMessages().filter { it.scheduledAtMs <= now }
        if (due.isEmpty()) return
        due.forEach { item ->
            smsGateway.sendSms(
                recipients = item.recipients,
                body = item.body,
                subId = _uiState.value.selectedSubscriptionId,
                existingThreadId = item.threadId
            ).onSuccess {
                localStateStore.removeScheduledMessage(item.id)
            }
        }
        val remaining = localStateStore.getScheduledMessages()
        _uiState.update { it.copy(scheduledMessages = remaining) }
        refreshConversationsInternal()
        val curRoute = _route.value
        if (curRoute is SmsRoute.Thread && curRoute.threadId != null) {
            loadThreadMessagesInternal(curRoute.threadId)
        }
    }

    private fun startObservingTelephony() {
        observerJob?.cancel()
        observerJob = viewModelScope.launch {
            repository.observeChanges().collect {
                debounceRefreshJob?.cancel()
                debounceRefreshJob = launch {
                    delay(200L)
                    refreshConversationsInternal()
                    val currentRoute = _route.value
                    if (currentRoute is SmsRoute.Thread && currentRoute.threadId != null) {
                        loadThreadMessagesInternal(currentRoute.threadId)
                    }
                }
            }
        }
    }

    fun onResume() {
        val ctx = getApplication<Application>()
        val isDefault = repository.isDefaultSmsApp()
        val isRoleAvail = repository.isRoleSmsAvailable()
        val hasContacts = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CONTACTS) ==
            PackageManager.PERMISSION_GRANTED
        val hasPhoneState = ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_PHONE_STATE) ==
            PackageManager.PERMISSION_GRANTED
        val hasNotifs = ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED
        val subs = repository.getActiveSubscriptions()
        val defaultSub = repository.getDefaultSmsSubscriptionId()

        _uiState.update { state ->
            val selectedSub = when {
                subs.any { it.subscriptionId == state.selectedSubscriptionId } -> state.selectedSubscriptionId
                subs.any { it.subscriptionId == defaultSub } -> defaultSub
                subs.isNotEmpty() -> subs.first().subscriptionId
                else -> defaultSub
            }
            state.copy(
                isDefaultSmsApp = isDefault,
                isRoleSmsAvailable = isRoleAvail,
                hasReadContactsPermission = hasContacts,
                hasReadPhoneStatePermission = hasPhoneState,
                hasPostNotificationsPermission = hasNotifs,
                activeSubscriptions = subs,
                selectedSubscriptionId = selectedSub,
                showDefaultSmsPromptBanner = !isDefault,
                settings = localStateStore.getSettings(),
                blockedAddresses = localStateStore.getBlockedAddresses(),
                messageReactions = localStateStore.getReactionsMap(),
                scheduledMessages = localStateStore.getScheduledMessages()
            )
        }

        viewModelScope.launch {
            flushDueScheduledMessages()
            val currentSettings = localStateStore.getSettings()
            if (currentSettings.autoEmptyBin30Days && repository.isDefaultSmsApp()) {
                localStateStore.expiredBinnedThreadIds().forEach { tid ->
                    repository.deleteThread(tid).onSuccess {
                        localStateStore.restoreFromBin(tid)
                        localStateStore.clearDraft(SmsStateLogic.draftKeyForThread(tid))
                    }
                }
            }
            refreshConversationsInternal()
            val curRoute = _route.value
            if (curRoute is SmsRoute.Thread && curRoute.threadId != null) {
                loadThreadMessagesInternal(curRoute.threadId)
            }
        }
    }

    fun onPause() {
        flushPendingDraft()
    }

    fun markDefaultSmsAttempted() {
        _uiState.update {
            it.copy(
                defaultSmsAttempted = true,
                isDefaultSmsApp = repository.isDefaultSmsApp(),
                nonDefaultBannerDismissed = false
            )
        }
    }

    fun dismissNonDefaultBanner() {
        _uiState.update { it.copy(nonDefaultBannerDismissed = true) }
    }

    fun dismissOptionalBanner() {
        _uiState.update { it.copy(optionalBannerDismissed = true) }
    }

    fun clearSnackbar() {
        _uiState.update { it.copy(snackbarMessage = null) }
    }

    fun showMessage(msg: String) {
        _uiState.update { it.copy(snackbarMessage = msg) }
    }

    fun handleIntent(intent: Intent?, isInitialLaunch: Boolean = false) {
        if (intent == null) return
        val target = SmsIntentParser.parseIntent(intent)
        when (target) {
            SmsNavTarget.Inbox -> {
                if (isInitialLaunch) {
                    _route.value = SmsRoute.Inbox
                }
            }
            is SmsNavTarget.OpenThread -> {
                val recipients = listOfNotNull(target.address?.takeIf { it.isNotBlank() })
                openThread(threadId = target.threadId, recipients = recipients)
            }
            is SmsNavTarget.Compose -> {
                viewModelScope.launch {
                    val attachments = target.attachmentUris.mapNotNull { uriStr ->
                        resolveDraftAttachment(Uri.parse(uriStr))
                    }
                    if (target.recipients.isNotEmpty()) {
                        val existingId = repository.findThreadIdForRecipients(target.recipients)
                        openThreadInternal(
                            threadId = existingId,
                            recipients = target.recipients,
                            initialBody = target.body,
                            initialAttachments = attachments
                        )
                    } else {
                        openNewMessageInternal(
                            initialRecipients = emptyList(),
                            initialBody = target.body,
                            initialAttachments = attachments
                        )
                    }
                    // The assistant fills the composer by default and stops there. It only
                    // sends on its own when the user said to just send it.
                    if (StuffAppIntents.wantsSendNow(intent)) {
                        sendCurrentMessage()
                    }
                }
            }
        }
    }

    fun refreshConversations() {
        viewModelScope.launch {
            refreshConversationsInternal()
        }
    }

    private suspend fun refreshConversationsInternal() {
        val loaded = repository.loadConversations()
        _uiState.update { state ->
            val visible = SmsStateLogic.filterAndSortConversations(
                conversations = loaded,
                filter = state.activeFilter,
                query = state.searchQuery,
                matchingThreadIdsFromBodies = state.searchMatchedThreadIds
            )
            state.copy(
                conversations = loaded,
                visibleConversations = visible,
                archivedCount = loaded.count { it.isArchived && !it.isBinned },
                binnedCount = loaded.count { it.isBinned }
            )
        }
    }

    fun setFilter(filter: ConversationFilter) {
        _uiState.update { state ->
            val visible = SmsStateLogic.filterAndSortConversations(
                conversations = state.conversations,
                filter = filter,
                query = state.searchQuery,
                matchingThreadIdsFromBodies = state.searchMatchedThreadIds
            )
            state.copy(
                activeFilter = filter,
                visibleConversations = visible
            )
        }
    }

    fun setSearchQuery(query: String) {
        _uiState.update { state ->
            val clearedMatches = if (query.isBlank()) emptySet() else state.searchMatchedThreadIds
            val visible = SmsStateLogic.filterAndSortConversations(
                conversations = state.conversations,
                filter = state.activeFilter,
                query = query,
                matchingThreadIdsFromBodies = clearedMatches
            )
            state.copy(
                searchQuery = query,
                searchMatchedThreadIds = clearedMatches,
                visibleConversations = visible
            )
        }

        searchJob?.cancel()
        if (query.isNotBlank()) {
            searchJob = viewModelScope.launch {
                delay(150L)
                val bodyThreadIds = repository.searchThreadIds(query)
                _uiState.update { state ->
                    if (state.searchQuery != query) return@update state
                    val visible = SmsStateLogic.filterAndSortConversations(
                        conversations = state.conversations,
                        filter = state.activeFilter,
                        query = query,
                        matchingThreadIdsFromBodies = bodyThreadIds
                    )
                    state.copy(
                        searchMatchedThreadIds = bodyThreadIds,
                        visibleConversations = visible
                    )
                }
            }
        }
    }

    fun openThread(
        threadId: Long?,
        recipients: List<String>,
        initialBody: String = "",
        initialAttachments: List<DraftAttachment> = emptyList()
    ) {
        viewModelScope.launch {
            openThreadInternal(threadId, recipients, initialBody, initialAttachments)
        }
    }

    private suspend fun openThreadInternal(
        threadId: Long?,
        recipients: List<String>,
        initialBody: String,
        initialAttachments: List<DraftAttachment>
    ) {
        if (threadId != null) savedStateHandle["selected_thread_id"] = threadId
        flushPendingDraft()
        val convo = threadId?.let { tid ->
            _uiState.value.conversations.firstOrNull { it.threadId == tid }
        }
        val resolvedRecipients = recipients.ifEmpty { convo?.addresses.orEmpty() }
        val draftKey = currentDraftKey(threadId, resolvedRecipients)
        val savedDraft = draftKey?.let { localStateStore.getDraft(it) }.orEmpty()
        val bodyToUse = initialBody.ifBlank { savedDraft }

        val title = when {
            convo != null && convo.displayName.isNotBlank() -> convo.displayName
            resolvedRecipients.size == 1 -> {
                val info = repository.lookupContactInfo(resolvedRecipients.first())
                info.displayName ?: resolvedRecipients.first()
            }
            resolvedRecipients.isNotEmpty() -> resolvedRecipients.joinToString(", ")
            else -> "Conversation"
        }
        val subtitle = resolvedRecipients.joinToString(", ")
        val photo = convo?.photoUri ?: if (resolvedRecipients.size == 1) {
            repository.lookupContactInfo(resolvedRecipients.first()).photoUri
        } else null

        _route.value = SmsRoute.Thread(
            threadId = threadId,
            recipients = resolvedRecipients,
            initialBody = bodyToUse,
            initialAttachments = initialAttachments.map { it.uriString }
        )

        _uiState.update {
            it.copy(
                activeThreadMessages = emptyList(),
                activeThreadTitle = title,
                activeThreadSubtitle = subtitle,
                activeThreadPhotoUri = photo,
                composerText = bodyToUse,
                composerAttachments = initialAttachments
            )
        }

        if (threadId != null) {
            ActiveThreadTracker.setActiveThread(threadId)
            SmsNotificationHelper.cancelThreadNotification(getApplication(), threadId)
            loadThreadMessagesInternal(threadId)
            if (repository.isDefaultSmsApp()) {
                repository.markThreadRead(threadId, read = true)
                refreshConversationsInternal()
            }
        }
    }

    private suspend fun loadThreadMessagesInternal(threadId: Long) {
        val raw = repository.loadThreadMessages(threadId)
        val normal = ArrayList<SmsMmsMessage>(raw.size)
        val tapbacks = ArrayList<Pair<SmsMmsMessage, SmsFormatting.SmsTapback>>()
        for (msg in raw) {
            val tb = SmsFormatting.parseTapback(msg.body)
            if (tb != null) tapbacks.add(msg to tb) else normal.add(msg)
        }
        if (tapbacks.isNotEmpty()) {
            for ((tbMsg, tb) in tapbacks) {
                val target = normal.lastOrNull { it.body.trim() == tb.quotedText && it.timestampMs <= tbMsg.timestampMs }
                    ?: normal.lastOrNull { it.body.trim() == tb.quotedText }
                if (target != null) {
                    val key = SmsFormatting.messageReactionKey(target.isMms, target.id)
                    if (tb.removed) localStateStore.removeReaction(key, tb.emoji)
                    else localStateStore.addReaction(key, tb.emoji)
                }
            }
        }
        _uiState.update {
            it.copy(
                activeThreadMessages = normal,
                messageReactions = localStateStore.getReactionsMap()
            )
        }
    }

    fun openNewMessage(
        initialRecipients: List<String> = emptyList(),
        initialBody: String = "",
        initialAttachments: List<DraftAttachment> = emptyList()
    ) {
        viewModelScope.launch {
            openNewMessageInternal(initialRecipients, initialBody, initialAttachments)
        }
    }

    private suspend fun openNewMessageInternal(
        initialRecipients: List<String>,
        initialBody: String,
        initialAttachments: List<DraftAttachment>
    ) {
        flushPendingDraft()
        ActiveThreadTracker.setActiveThread(null)
        _route.value = SmsRoute.NewMessage(
            initialRecipients = initialRecipients,
            initialBody = initialBody,
            initialAttachments = initialAttachments.map { it.uriString }
        )
        _uiState.update {
            it.copy(
                composerText = initialBody,
                composerAttachments = initialAttachments
            )
        }
        loadContactSuggestions("")
    }

    fun loadContactSuggestions(query: String) {
        viewModelScope.launch {
            val suggestions = repository.lookupContactSuggestions(query)
            _uiState.update { it.copy(contactSuggestions = suggestions) }
        }
    }

    fun openSettings() {
        _uiState.update {
            it.copy(
                settings = localStateStore.getSettings(),
                blockedAddresses = localStateStore.getBlockedAddresses()
            )
        }
        _route.value = SmsRoute.Settings
    }

    fun updateSettings(transform: (SmsSettings) -> SmsSettings) {
        val updated = localStateStore.updateSettings(transform)
        _uiState.update { it.copy(settings = updated) }
    }

    fun unblockAddress(address: String) {
        localStateStore.setBlocked(address, false)
        _uiState.update { it.copy(blockedAddresses = localStateStore.getBlockedAddresses()) }
        viewModelScope.launch { refreshConversationsInternal() }
    }

    fun navigateBackToInbox() {
        flushPendingDraft()
        ActiveThreadTracker.setActiveThread(null)
        _route.value = SmsRoute.Inbox
        _uiState.update {
            it.copy(
                activeThreadMessages = emptyList(),
                composerText = "",
                composerAttachments = emptyList()
            )
        }
        refreshConversations()
    }

    fun updateComposerText(text: String) {
        _uiState.update { it.copy(composerText = text) }
        draftSaveJob?.cancel()
        val key = activeDraftKey() ?: return
        draftSaveJob = viewModelScope.launch {
            delay(300L)
            localStateStore.setDraft(key, text)
        }
    }

    fun flushPendingDraft() {
        draftSaveJob?.cancel()
        val key = activeDraftKey() ?: return
        localStateStore.setDraft(key, _uiState.value.composerText)
    }

    private fun activeDraftKey(): String? {
        return when (val r = _route.value) {
            is SmsRoute.Thread -> currentDraftKey(r.threadId, r.recipients)
            is SmsRoute.NewMessage -> {
                if (r.initialRecipients.isNotEmpty()) {
                    SmsStateLogic.draftKeyForRecipients(r.initialRecipients)
                } else null
            }
            SmsRoute.Inbox, SmsRoute.Settings -> null
        }
    }

    private fun currentDraftKey(threadId: Long?, recipients: List<String>): String? {
        return when {
            threadId != null && threadId > 0L -> SmsStateLogic.draftKeyForThread(threadId)
            recipients.isNotEmpty() -> SmsStateLogic.draftKeyForRecipients(recipients)
            else -> null
        }
    }

    fun cycleSelectedSubscription() {
        val subs = _uiState.value.activeSubscriptions
        if (subs.size <= 1) return
        val currentIdx = subs.indexOfFirst { it.subscriptionId == _uiState.value.selectedSubscriptionId }
        val next = subs[(currentIdx + 1) % subs.size]
        _uiState.update { it.copy(selectedSubscriptionId = next.subscriptionId) }
    }

    fun selectSubscription(subId: Int) {
        _uiState.update { it.copy(selectedSubscriptionId = subId) }
    }

    fun addAttachmentUri(uri: Uri) {
        viewModelScope.launch {
            val att = resolveDraftAttachment(uri)
            if (att == null) {
                showMessage("Unable to read selected attachment.")
                return@launch
            }
            _uiState.update { state ->
                if (state.composerAttachments.any { it.uriString == att.uriString }) {
                    state
                } else {
                    state.copy(composerAttachments = state.composerAttachments + att)
                }
            }
        }
    }

    fun removeAttachment(attachment: DraftAttachment) {
        _uiState.update { state ->
            state.copy(
                composerAttachments = state.composerAttachments.filterNot {
                    it.uriString == attachment.uriString
                }
            )
        }
    }

    private suspend fun resolveDraftAttachment(uri: Uri): DraftAttachment? = withContext(Dispatchers.IO) {
        val resolver = getApplication<Application>().contentResolver
        val mime = resolver.getType(uri) ?: "application/octet-stream"
        var name = uri.lastPathSegment ?: "attachment"
        var size = 0L
        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { c ->
                if (c.moveToFirst()) {
                    val nameIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIdx = c.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIdx >= 0) c.getString(nameIdx)?.let { name = it }
                    if (sizeIdx >= 0 && !c.isNull(sizeIdx)) size = c.getLong(sizeIdx)
                }
            }
        }
        DraftAttachment(
            uriString = uri.toString(),
            displayName = name,
            mimeType = mime,
            sizeBytes = size,
            isImage = mime.startsWith("image/", ignoreCase = true)
        )
    }

    fun sendCurrentMessage(recipientsOverride: List<String>? = null) {
        val currentRoute = _route.value
        val recipients = recipientsOverride ?: when (currentRoute) {
            is SmsRoute.Thread -> currentRoute.recipients
            is SmsRoute.NewMessage -> currentRoute.initialRecipients
            SmsRoute.Inbox, SmsRoute.Settings -> emptyList()
        }
        val state = _uiState.value
        val rawBody = state.composerText
        val sig = state.settings.signatureText.trim()
        val body = if (state.settings.signatureEnabled && sig.isNotEmpty() && rawBody.isNotBlank()) {
            "$rawBody\n- $sig"
        } else {
            rawBody
        }
        val attachments = state.composerAttachments

        val validation = SmsStateLogic.validateOutgoingMessage(
            recipients = recipients,
            body = body,
            hasAttachments = attachments.isNotEmpty()
        )
        if (validation.isFailure) {
            showMessage(validation.exceptionOrNull()?.message ?: "Invalid message.")
            return
        }

        if (!repository.isDefaultSmsApp()) {
            _uiState.update {
                it.copy(
                    snackbarMessage = "Set Messages as default SMS app to send messages.",
                    showDefaultSmsPromptBanner = true,
                    nonDefaultBannerDismissed = false
                )
            }
            return
        }

        val existingThreadId = (currentRoute as? SmsRoute.Thread)?.threadId
        val subId = state.selectedSubscriptionId

        viewModelScope.launch {
            _uiState.update { it.copy(isSending = true) }
            val result = if (attachments.isNotEmpty()) {
                smsGateway.sendMms(recipients, body, attachments, subId, existingThreadId)
            } else {
                smsGateway.sendSms(recipients, body, subId, existingThreadId)
            }
            result.onSuccess { resolvedThreadId ->
                draftSaveJob?.cancel()
                currentDraftKey(existingThreadId, recipients)?.let { localStateStore.clearDraft(it) }
                localStateStore.clearDraft(SmsStateLogic.draftKeyForThread(resolvedThreadId))

                val title = if (currentRoute is SmsRoute.Thread) {
                    _uiState.value.activeThreadTitle
                } else {
                    recipients.joinToString(", ")
                }
                ActiveThreadTracker.setActiveThread(resolvedThreadId)
                _route.value = SmsRoute.Thread(
                    threadId = resolvedThreadId,
                    recipients = recipients
                )
                _uiState.update {
                    it.copy(
                        isSending = false,
                        composerText = "",
                        composerAttachments = emptyList(),
                        activeThreadTitle = title,
                        activeThreadSubtitle = recipients.joinToString(", ")
                    )
                }
                loadThreadMessagesInternal(resolvedThreadId)
                refreshConversationsInternal()
            }.onFailure { err ->
                _uiState.update {
                    it.copy(
                        isSending = false,
                        snackbarMessage = err.message ?: "Failed to send message."
                    )
                }
            }
        }
    }

    fun retryMessage(message: SmsMmsMessage) {
        if (!repository.isDefaultSmsApp()) {
            showRoleGuardMessage("retry message")
            return
        }
        viewModelScope.launch {
            smsGateway.retryMessage(message)
                .onSuccess {
                    loadThreadMessagesInternal(message.threadId)
                    refreshConversationsInternal()
                }
                .onFailure { err ->
                    showMessage(err.message ?: "Retry failed.")
                }
        }
    }

    fun togglePin(threadId: Long) {
        val pinned = localStateStore.togglePin(threadId)
        showMessage(if (pinned) "Pinned conversation" else "Unpinned conversation")
        refreshConversations()
    }

    fun toggleMute(threadId: Long) {
        val muted = localStateStore.toggleMute(threadId)
        showMessage(if (muted) "Muted notifications" else "Notifications unmuted")
        refreshConversations()
    }

    fun toggleLock(threadId: Long) {
        val locked = localStateStore.toggleLock(threadId)
        showMessage(if (locked) "Chat locked behind biometrics" else "Chat unlocked")
        refreshConversations()
    }

    fun toggleReaction(message: SmsMmsMessage, emoji: String) {
        val key = SmsFormatting.messageReactionKey(message.isMms, message.id)
        val updated = localStateStore.toggleReaction(key, emoji)
        _uiState.update { it.copy(messageReactions = updated) }
    }

    /**
     * Double tap on a bubble. Toggles the heart locally and sends the matching tapback text so
     * the other side sees a real reaction on Stuff and plain text everywhere else.
     */
    fun heartMessage(message: SmsMmsMessage) {
        val key = SmsFormatting.messageReactionKey(message.isMms, message.id)
        val had = localStateStore.getReactionsMap()[key].orEmpty().contains("❤️")
        val updated = localStateStore.toggleReaction(key, "❤️")
        _uiState.update { it.copy(messageReactions = updated) }

        val route = _route.value as? SmsRoute.Thread ?: return
        if (!repository.isDefaultSmsApp()) return
        if (message.body.isBlank()) return
        val body = SmsFormatting.formatTapback("❤️", message.body, removed = had)
        viewModelScope.launch {
            smsGateway.sendSms(
                recipients = route.recipients,
                body = body,
                subId = _uiState.value.selectedSubscriptionId,
                existingThreadId = route.threadId
            )
        }
    }

    fun scheduleMessage(threadId: Long?, recipients: List<String>, rawArgs: String): Boolean {
        val parsed = SmsFormatting.parseScheduleInput(rawArgs) ?: run {
            showMessage("Usage: /schedule 17:30 message or /schedule 25m message")
            return false
        }
        val cleanRecipients = recipients.filter { it.isNotBlank() }
        if (cleanRecipients.isEmpty()) {
            showMessage("No recipient for scheduled message.")
            return false
        }
        val item = ScheduledSmsItem(
            id = UUID.randomUUID().toString(),
            threadId = threadId,
            recipients = cleanRecipients,
            body = parsed.second,
            scheduledAtMs = parsed.first
        )
        val updated = localStateStore.addScheduledMessage(item)
        _uiState.update {
            it.copy(
                scheduledMessages = updated,
                composerText = ""
            )
        }
        currentDraftKey(threadId, cleanRecipients)?.let { localStateStore.clearDraft(it) }
        showMessage("Scheduled for ${SmsFormatting.formatMessageTime(parsed.first)}")
        return true
    }

    fun cancelScheduledMessage(id: String) {
        val updated = localStateStore.removeScheduledMessage(id)
        _uiState.update { it.copy(scheduledMessages = updated) }
        showMessage("Scheduled message cancelled")
    }

    fun sendScheduledNow(id: String) {
        val item = localStateStore.getScheduledMessages().firstOrNull { it.id == id } ?: return
        if (!repository.isDefaultSmsApp()) {
            showRoleGuardMessage("send message")
            return
        }
        viewModelScope.launch {
            smsGateway.sendSms(
                recipients = item.recipients,
                body = item.body,
                subId = _uiState.value.selectedSubscriptionId,
                existingThreadId = item.threadId
            ).onSuccess { resolvedThreadId ->
                val updated = localStateStore.removeScheduledMessage(id)
                _uiState.update { it.copy(scheduledMessages = updated) }
                loadThreadMessagesInternal(resolvedThreadId)
                refreshConversationsInternal()
                showMessage("Scheduled message sent")
            }.onFailure { err ->
                showMessage(err.message ?: "Failed to send scheduled message.")
            }
        }
    }

    fun addVoiceRecordingFile(file: File) {
        val uri = Uri.fromFile(file)
        val attachment = DraftAttachment(
            uriString = uri.toString(),
            displayName = file.name,
            mimeType = "audio/mp4",
            sizeBytes = file.length(),
            isImage = false
        )
        _uiState.update { state ->
            state.copy(composerAttachments = state.composerAttachments + attachment)
        }
    }

    fun setArchived(threadId: Long, archived: Boolean) {
        localStateStore.setArchived(threadId, archived)
        refreshConversations()
    }

    fun markThreadRead(threadId: Long, read: Boolean) {
        if (!repository.isDefaultSmsApp()) {
            showRoleGuardMessage("mark conversation read")
            return
        }
        viewModelScope.launch {
            repository.markThreadRead(threadId, read)
                .onSuccess { refreshConversationsInternal() }
                .onFailure { err -> showMessage(err.message ?: "Unable to update read status.") }
        }
    }

    fun deleteThread(threadId: Long) {
        if (!localStateStore.isBinned(threadId)) {
            localStateStore.moveToBin(threadId)
            showMessage("Moved conversation to Bin")
            if ((_route.value as? SmsRoute.Thread)?.threadId == threadId) {
                navigateBackToInbox()
            } else {
                refreshConversations()
            }
            return
        }
        deleteThreadForever(threadId)
    }

    fun restoreFromBin(threadId: Long) {
        localStateStore.restoreFromBin(threadId)
        showMessage("Conversation restored")
        refreshConversations()
    }

    fun deleteThreadForever(threadId: Long) {
        if (!repository.isDefaultSmsApp()) {
            showRoleGuardMessage("permanently delete conversation")
            return
        }
        viewModelScope.launch {
            repository.deleteThread(threadId)
                .onSuccess {
                    localStateStore.restoreFromBin(threadId)
                    localStateStore.clearDraft(SmsStateLogic.draftKeyForThread(threadId))
                    if ((_route.value as? SmsRoute.Thread)?.threadId == threadId) {
                        navigateBackToInbox()
                    } else {
                        refreshConversationsInternal()
                    }
                }
                .onFailure { err -> showMessage(err.message ?: "Delete failed.") }
        }
    }

    fun emptyBin() {
        val ids = localStateStore.getBinnedThreadIds().toList()
        if (ids.isEmpty()) return
        if (!repository.isDefaultSmsApp()) {
            showRoleGuardMessage("empty Bin")
            return
        }
        viewModelScope.launch {
            var deleted = 0
            var failed = 0
            ids.forEach { tid ->
                repository.deleteThread(tid)
                    .onSuccess {
                        localStateStore.restoreFromBin(tid)
                        localStateStore.clearDraft(SmsStateLogic.draftKeyForThread(tid))
                        deleted++
                    }
                    .onFailure {
                        failed++
                    }
            }
            val msg = when {
                failed == 0 -> "Bin emptied"
                deleted == 0 -> "Failed to empty Bin ($failed failed)"
                else -> "Deleted $deleted, $failed failed"
            }
            showMessage(msg)
            refreshConversationsInternal()
        }
    }

    fun openInboxFilter(filter: ConversationFilter) {
        setFilter(filter)
        _route.value = SmsRoute.Inbox
    }

    fun deleteMessage(message: SmsMmsMessage) {
        deleteMessages(listOf(message))
    }

    fun deleteMessages(messages: List<SmsMmsMessage>) {
        if (messages.isEmpty()) return
        if (!repository.isDefaultSmsApp()) {
            showRoleGuardMessage("delete message")
            return
        }
        viewModelScope.launch {
            var firstError: Throwable? = null
            messages.forEach { msg ->
                repository.deleteMessage(msg).onFailure {
                    if (firstError == null) firstError = it
                }
            }
            loadThreadMessagesInternal(messages.first().threadId)
            refreshConversationsInternal()
            firstError?.let { showMessage(it.message ?: "Delete failed.") }
        }
    }

    fun forwardMessagesTo(targetAddress: String, targetThreadId: Long?, combinedBody: String) {
        val clean = combinedBody.trim()
        if (clean.isEmpty() || targetAddress.isBlank()) return
        // Forward opens the target chat with the text pre-filled so it can be edited before sending.
        openThread(targetThreadId, listOf(targetAddress), initialBody = clean)
    }

    private fun showRoleGuardMessage(actionLabel: String) {
        _uiState.update {
            it.copy(
                snackbarMessage = "Set Messages as default SMS app to $actionLabel.",
                showDefaultSmsPromptBanner = true,
                nonDefaultBannerDismissed = false
            )
        }
    }

    override fun onCleared() {
        flushPendingDraft()
        ActiveThreadTracker.setActiveThread(null)
    }
}

class SmsViewModelFactory(
    private val application: Application
) : ViewModelProvider.Factory {
    @Suppress("UNCHECKED_CAST")
    override fun <T : ViewModel> create(modelClass: Class<T>): T {
        val localStore = SmsLocalStateStore(application)
        val repository = TelephonySmsRepository(application, localStore)
        val gateway = SmsSender(application, repository)
        return SmsViewModel(application, repository, gateway, localStore) as T
    }
}
