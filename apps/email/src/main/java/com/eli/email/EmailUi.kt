package com.eli.email

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Forward
import androidx.compose.material.icons.automirrored.rounded.Reply
import androidx.compose.material.icons.automirrored.rounded.ReplyAll
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Drafts
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.MarkEmailRead
import androidx.compose.material.icons.rounded.MarkEmailUnread
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.RestoreFromTrash
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.core.content.FileProvider
import com.yilai.stuff.core.StuffPopupSheet
import com.yilai.stuff.core.StuffRadii
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import java.io.ByteArrayOutputStream
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.background
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Inbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.unit.lerp
import com.yilai.stuff.kit.StuffCollapseDistance
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSearchSpec
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.rememberStuffChromeFraction
import com.yilai.stuff.kit.stuffHeaderHeight
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffFloatingTopBar
import com.yilai.stuff.core.StuffGlassFab
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffThemeRoot
import com.yilai.stuff.vault.VaultCrypto
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

@Composable
internal fun EmailAppScreen(dao: EmailDao) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accounts by dao.observeAccounts().collectAsState(initial = emptyList())
    var selectedAccountId by remember { mutableStateOf<Long?>(null) }
    LaunchedEffect(accounts) {
        if (selectedAccountId == null || accounts.none { it.id == selectedAccountId }) {
            selectedAccountId = accounts.firstOrNull()?.id
        }
    }
    val activeAccount = accounts.firstOrNull { it.id == selectedAccountId } ?: accounts.firstOrNull()

    var folder by remember { mutableStateOf("INBOX") } // INBOX, STARRED, DRAFTS, Sent, Trash
    var query by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var listMenu by remember { mutableStateOf(false) }
    var messageMenu by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            val offset = if (listState.firstVisibleItemIndex > 0) StuffCollapseDistance
            else listState.firstVisibleItemScrollOffset.toFloat()
            (offset / StuffCollapseDistance).coerceIn(0f, 1f)
        }
    }
    val chromeT = rememberStuffChromeFraction(collapse, searchFocused || query.isNotEmpty())
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var syncing by remember { mutableStateOf(false) }
    var folderError by remember { mutableStateOf<String?>(null) }
    var errorDialogMessage by remember { mutableStateOf<String?>(null) }
    var selectedMessage by remember { mutableStateOf<EmailMessageEntity?>(null) }
    var confirmDeleteMessage by remember { mutableStateOf<EmailMessageEntity?>(null) }
    var confirmDiscardDraft by remember { mutableStateOf<EmailDraftEntity?>(null) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var showCompose by remember { mutableStateOf(false) }
    var composeTo by remember { mutableStateOf("") }
    var composeCc by remember { mutableStateOf("") }
    var composeSubject by remember { mutableStateOf("") }
    var composeBody by remember { mutableStateOf("") }
    var editingDraftId by remember { mutableStateOf<Long?>(null) }
    var composeAttachments by remember { mutableStateOf<List<OutboundAttachment>>(emptyList()) }
    var downloadingPartSection by remember { mutableStateOf<String?>(null) }

    val attachPickerLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch(Dispatchers.IO) {
                var skippedLarge = 0
                val loaded = uris.mapNotNull { uri ->
                    runCatching {
                        val name = queryFileName(context, uri) ?: "attachment"
                        val mime = context.contentResolver.getType(uri) ?: "application/octet-stream"
                        val bytes = context.contentResolver.openInputStream(uri)?.use { stream ->
                            readStreamCapped(stream, MAX_ATTACHMENT_BYTES)
                        } ?: run {
                            skippedLarge++
                            return@runCatching null
                        }
                        OutboundAttachment(name, mime, bytes)
                    }.getOrNull()
                }
                withContext(Dispatchers.Main) {
                    composeAttachments = composeAttachments + loaded
                    if (skippedLarge > 0) {
                        Toast.makeText(context, "Skipped $skippedLarge file(s) over 10 MB", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        }
    }

    val messagesFlow = remember(activeAccount?.id, folder) {
        val acc = activeAccount ?: return@remember flowOf(emptyList())
        when (folder) {
            "STARRED" -> dao.observeStarred(acc.id)
            "DRAFTS" -> flowOf(emptyList())
            else -> dao.observeFolder(acc.id, folder)
        }
    }
    val draftsFlow = remember(activeAccount?.id) {
        val acc = activeAccount ?: return@remember flowOf(emptyList())
        dao.observeDrafts(acc.id)
    }
    val messages by messagesFlow.collectAsState(initial = emptyList())
    val drafts by draftsFlow.collectAsState(initial = emptyList())
    val filtered = remember(messages, query) {
        if (query.isBlank()) messages
        else {
            val q = query.lowercase()
            messages.filter {
                it.subject.lowercase().contains(q) ||
                    it.fromAddr.lowercase().contains(q) ||
                    it.toAddr.lowercase().contains(q) ||
                    it.snippet.lowercase().contains(q) ||
                    it.body.lowercase().contains(q)
            }
        }
    }
    val filteredDrafts = remember(drafts, query) {
        if (query.isBlank()) drafts
        else {
            val q = query.lowercase()
            drafts.filter {
                it.subject.lowercase().contains(q) ||
                    it.toAddr.lowercase().contains(q) ||
                    it.body.lowercase().contains(q)
            }
        }
    }

    fun openComposeWith(
        to: String = "",
        cc: String = "",
        subject: String = "",
        body: String = "",
        draftId: Long? = null,
        draftAttachmentsJson: String = ""
    ) {
        composeTo = to
        composeCc = cc
        composeSubject = subject
        composeBody = body
        editingDraftId = draftId
        composeAttachments = emptyList()
        if (draftAttachmentsJson.isNotBlank()) {
            val metas = EmailMimeHelpers.decodeAttachmentsJson(draftAttachmentsJson)
            scope.launch(Dispatchers.IO) {
                val cacheDir = File(context.filesDir, "email_draft_attachments")
                val restored = metas.mapNotNull { meta ->
                    val f = File(cacheDir, EmailMimeHelpers.sanitizeAttachmentFilename(meta.partSection))
                    if (f.exists() && f.canonicalPath.startsWith(cacheDir.canonicalPath + File.separator)) {
                        runCatching { OutboundAttachment(meta.filename, meta.mimeType, f.readBytes()) }.getOrNull()
                    } else null
                }
                withContext(Dispatchers.Main) {
                    if (editingDraftId == draftId) composeAttachments = restored
                }
            }
        }
        showCompose = true
    }

    fun syncNow(accOverride: EmailAccountEntity? = null) {
        if (syncing) return
        val acc = accOverride ?: activeAccount ?: return
        if (folder == "STARRED" || folder == "DRAFTS") return
        scope.launch {
            syncing = true
            folderError = null
            runCatching {
                val fetched = ImapSmtpClient.fetchRecent(acc, folder)
                dao.upsertMessages(fetched)
            }.onFailure { err ->
                val raw = err.message ?: err.javaClass.simpleName
                val hint = if (acc.imapHost.contains("gmail", ignoreCase = true) &&
                    (raw.contains("AUTH", ignoreCase = true) || raw.contains("NO", ignoreCase = true))
                ) {
                    "\n\nTip for Gmail: Use a 16-character Google App Password (requires 2-Step Verification), not your regular Google password."
                } else ""
                folderError = raw + hint
                errorDialogMessage = raw + hint
            }
            syncing = false
        }
    }

    BackHandler(enabled = selectedMessage != null) {
        selectedMessage = null
    }

    val currentMsg = selectedMessage
    if (currentMsg != null) {
        val attachments = remember(currentMsg.attachmentsJson) {
            EmailMimeHelpers.decodeAttachmentsJson(currentMsg.attachmentsJson)
        }
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            StuffGlassHost(
                modifier = Modifier.fillMaxSize(),
                overlay = {
                    StuffMiniAppHeader(
                        title = currentMsg.subject,
                        subtitle = currentMsg.fromAddr,
                        onBack = { selectedMessage = null },
                        modifier = Modifier.align(Alignment.TopCenter),
                        actions = {
                            StuffGlassIconButton(
                                icon = if (currentMsg.isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = if (currentMsg.isStarred) "Unstar" else "Star",
                                onClick = {
                                    scope.launch { dao.setStarred(currentMsg.key, !currentMsg.isStarred) }
                                    selectedMessage = currentMsg.copy(isStarred = !currentMsg.isStarred)
                                }
                            )
                            Box {
                                StuffGlassIconButton(
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = "More",
                                    onClick = { messageMenu = true }
                                )
                                DropdownMenu(expanded = messageMenu, onDismissRequest = { messageMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text(if (currentMsg.isRead) "Mark unread" else "Mark read") },
                                        leadingIcon = {
                                            Icon(
                                                if (currentMsg.isRead) Icons.Rounded.MarkEmailUnread else Icons.Rounded.MarkEmailRead,
                                                null
                                            )
                                        },
                                        onClick = {
                                            messageMenu = false
                                            val nextRead = !currentMsg.isRead
                                            scope.launch { dao.setRead(currentMsg.key, nextRead) }
                                            selectedMessage = currentMsg.copy(isRead = nextRead)
                                        }
                                    )
                                    if (currentMsg.folder == "Trash") {
                                        DropdownMenuItem(
                                            text = { Text("Restore") },
                                            leadingIcon = { Icon(Icons.Rounded.RestoreFromTrash, null) },
                                            onClick = {
                                                messageMenu = false
                                                val target = currentMsg.previousFolder.ifBlank { "INBOX" }
                                                scope.launch { dao.restoreFromTrash(currentMsg.key, target) }
                                                selectedMessage = null
                                            }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Delete forever") },
                                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                            onClick = {
                                                messageMenu = false
                                                confirmDeleteMessage = currentMsg
                                            }
                                        )
                                    } else {
                                        DropdownMenuItem(
                                            text = { Text("Move to Trash") },
                                            leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                            onClick = {
                                                messageMenu = false
                                                scope.launch { dao.moveToTrash(currentMsg.key, currentMsg.folder) }
                                                selectedMessage = null
                                                Toast.makeText(context, "Moved to Trash", Toast.LENGTH_SHORT).show()
                                            }
                                        )
                                    }
                                }
                            }
                        }
                    )
                }
            ) { sourceMod ->
                Column(
                    modifier = sourceMod
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(
                            top = topInset + stuffHeaderHeight(false) + StuffSpace.gap,
                            bottom = 32.dp,
                            start = StuffSpace.gutter,
                            end = StuffSpace.gutter
                        )
                ) {
                    Text("From: ${currentMsg.fromAddr}", style = MaterialTheme.typography.labelLarge)
                    if (currentMsg.toAddr.isNotBlank()) {
                        Text("To: ${currentMsg.toAddr}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (currentMsg.ccAddr.isNotBlank()) {
                        Text("Cc: ${currentMsg.ccAddr}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(onClick = {
                            val draft = EmailMimeHelpers.buildReplyDraft(
                                fromAddr = currentMsg.fromAddr,
                                toAddr = currentMsg.toAddr,
                                ccAddr = currentMsg.ccAddr,
                                subject = currentMsg.subject,
                                body = currentMsg.body,
                                accountEmail = activeAccount?.email.orEmpty(),
                                replyAll = false
                            )
                            openComposeWith(draft.to, draft.cc, draft.subject, draft.body)
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.Reply, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reply")
                        }
                        OutlinedButton(onClick = {
                            val draft = EmailMimeHelpers.buildReplyDraft(
                                fromAddr = currentMsg.fromAddr,
                                toAddr = currentMsg.toAddr,
                                ccAddr = currentMsg.ccAddr,
                                subject = currentMsg.subject,
                                body = currentMsg.body,
                                accountEmail = activeAccount?.email.orEmpty(),
                                replyAll = true
                            )
                            openComposeWith(draft.to, draft.cc, draft.subject, draft.body)
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.ReplyAll, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Reply all")
                        }
                        OutlinedButton(onClick = {
                            val draft = EmailMimeHelpers.buildForwardDraft(
                                fromAddr = currentMsg.fromAddr,
                                subject = currentMsg.subject,
                                body = currentMsg.body
                            )
                            openComposeWith(draft.to, draft.cc, draft.subject, draft.body)
                        }) {
                            Icon(Icons.AutoMirrored.Rounded.Forward, null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Forward")
                        }
                    }

                    if (attachments.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        Text("Attachments", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.height(6.dp))
                        attachments.forEach { att ->
                            val isBusy = downloadingPartSection == att.partSection
                            OutlinedButton(
                                onClick = {
                                    val acc = activeAccount ?: return@OutlinedButton
                                    if (isBusy) return@OutlinedButton
                                    downloadingPartSection = att.partSection
                                    scope.launch {
                                        runCatching {
                                            val bytes = ImapSmtpClient.downloadAttachmentBytes(
                                                account = acc,
                                                folder = currentMsg.folder,
                                                uid = currentMsg.uid,
                                                partSection = att.partSection,
                                                encoding = att.encoding
                                            )
                                            val cacheDir = File(context.cacheDir, "email_attachments").apply { mkdirs() }
                                            val safeName = EmailMimeHelpers.sanitizeAttachmentFilename(att.filename)
                                            val file = File(cacheDir, safeName)
                                            require(file.canonicalPath.startsWith(cacheDir.canonicalPath + File.separator)) {
                                                "Invalid attachment filename"
                                            }
                                            withContext(Dispatchers.IO) { file.writeBytes(bytes) }
                                            val uri = FileProvider.getUriForFile(
                                                context,
                                                "${context.packageName}.fileprovider",
                                                file
                                            )
                                            val viewIntent = Intent(Intent.ACTION_VIEW).apply {
                                                setDataAndType(uri, att.mimeType)
                                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                            }
                                            context.startActivity(Intent.createChooser(viewIntent, att.filename))
                                        }.onFailure { err ->
                                            Toast.makeText(context, err.message ?: "Unable to open attachment", Toast.LENGTH_SHORT).show()
                                        }
                                        downloadingPartSection = null
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                            ) {
                                Icon(Icons.Rounded.AttachFile, null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(if (isBusy) "Downloading ${att.filename}..." else att.filename)
                            }
                        }
                    }

                    Spacer(Modifier.height(16.dp))
                    HorizontalDivider()
                    Spacer(Modifier.height(16.dp))
                    Text(currentMsg.body, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
    } else {
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            StuffGlassHost(
                modifier = Modifier.fillMaxSize(),
                overlay = {
                    Column(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                        StuffMiniAppHeader(
                            title = "Email",
                            subtitle = activeAccount?.email ?: "No account",
                            search = StuffSearchSpec(
                                query = query,
                                onQueryChange = { query = it },
                                placeholder = "Search mail"
                            ),
                            collapse = chromeT,
                            onFocusChange = { searchFocused = it },
                            actions = {
                                if (syncing) {
                                    Text(
                                        "Syncing",
                                        style = com.yilai.stuff.kit.StuffType.secondary,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.padding(horizontal = 6.dp)
                                    )
                                }
                                Box {
                                    StuffGlassIconButton(
                                        icon = Icons.Rounded.MoreVert,
                                        contentDescription = "More",
                                        onClick = { listMenu = true }
                                    )
                                    DropdownMenu(expanded = listMenu, onDismissRequest = { listMenu = false }) {
                                        DropdownMenuItem(
                                            text = { Text("Sync now") },
                                            onClick = { listMenu = false; syncNow() }
                                        )
                                        DropdownMenuItem(
                                            text = { Text("Accounts") },
                                            onClick = { listMenu = false; showAccountDialog = true }
                                        )
                                    }
                                }
                            }
                        )
                        StuffFloatingPillRow(
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            listOf(
                                "INBOX" to "Inbox",
                                "STARRED" to "Starred",
                                "DRAFTS" to "Drafts",
                                "Sent" to "Sent",
                                "Trash" to "Trash"
                            ).forEach { (id, label) ->
                                StuffGlassSegmentTab(
                                    label = label,
                                    selected = folder == id,
                                    onClick = {
                                        folder = id
                                        folderError = null
                                    }
                                )
                            }
                        }
                    }

                    if (activeAccount != null) {
                        StuffGlassFab(
                            icon = Icons.Rounded.Edit,
                            contentDescription = "Compose",
                            onClick = { openComposeWith() },
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .navigationBarsPadding()
                                .padding(20.dp)
                        )
                    }
                }
            ) { sourceModifier ->
                val stateTopPadding = topInset + lerp(stuffHeaderHeight(true), stuffHeaderHeight(false), chromeT) +
                    StuffSpace.gapTight + StuffSpace.control + StuffSpace.gapTight
                if (activeAccount == null) {
                    Box(
                        modifier = sourceModifier
                            .fillMaxSize()
                            .padding(top = stateTopPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        StuffStateView(
                            state = StuffScreenState.Empty(
                                glyph = Icons.Rounded.Email,
                                message = "No account yet.",
                                actionLabel = "Add account",
                                onAction = { showAccountDialog = true }
                            )
                        )
                    }
                } else if (folder == "DRAFTS") {
                    if (filteredDrafts.isEmpty()) {
                        Box(
                            modifier = sourceModifier
                                .fillMaxSize()
                                .padding(top = stateTopPadding),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            StuffStateView(
                                state = StuffScreenState.Empty(
                                    glyph = Icons.Rounded.Drafts,
                                    message = if (query.isNotBlank()) "Nothing matches \"$query\"." else "No saved drafts."
                                )
                            )
                        }
                    } else {
                        LazyColumn(
                            modifier = sourceModifier.fillMaxSize(),
                            state = listState,
                            contentPadding = PaddingValues(
                                top = stateTopPadding,
                                bottom = 96.dp,
                                start = StuffSpace.gutter,
                                end = StuffSpace.gutter
                            ),
                            verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                        ) {
                            items(filteredDrafts, key = { "draft_${it.id}" }) { draft ->
                                StuffListRow(
                                    title = draft.toAddr.ifBlank { "No recipient" },
                                    subtitle = draft.subject.ifBlank { "(No subject)" },
                                    trailing = {
                                        IconButton(
                                            onClick = { confirmDiscardDraft = draft },
                                            modifier = Modifier.size(StuffSpace.control)
                                        ) {
                                            Icon(Icons.Rounded.Delete, contentDescription = "Discard draft")
                                        }
                                    },
                                    onClick = {
                                        openComposeWith(
                                            to = draft.toAddr,
                                            cc = draft.ccAddr,
                                            subject = draft.subject,
                                            body = draft.body,
                                            draftId = draft.id,
                                            draftAttachmentsJson = draft.attachmentsJson
                                        )
                                    }
                                )
                            }
                        }
                    }
                } else if (folderError != null && filtered.isEmpty()) {
                    Box(
                        modifier = sourceModifier
                            .fillMaxSize()
                            .padding(top = stateTopPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        StuffStateView(
                            state = StuffScreenState.Error(
                                message = folderError!!,
                                onRetry = { syncNow() }
                            )
                        )
                    }
                } else if (filtered.isEmpty()) {
                    Box(
                        modifier = sourceModifier
                            .fillMaxSize()
                            .padding(top = stateTopPadding),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        StuffStateView(
                            state = if (query.isNotBlank()) {
                                StuffScreenState.Empty(
                                    glyph = Icons.Rounded.Inbox,
                                    message = "Nothing matches \"$query\"."
                                )
                            } else {
                                StuffScreenState.Empty(
                                    glyph = Icons.Rounded.Inbox,
                                    message = when (folder) {
                                        "STARRED" -> "No starred mail."
                                        "Sent" -> "No sent mail synced yet."
                                        "Trash" -> "Trash is empty."
                                        else -> "Nothing in Inbox."
                                    },
                                    actionLabel = if (folder == "STARRED") null else "Sync",
                                    onAction = if (folder == "STARRED") null else ({ syncNow() })
                                )
                            }
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = sourceModifier.fillMaxSize(),
                        state = listState,
                        contentPadding = PaddingValues(
                            top = stateTopPadding,
                            bottom = 96.dp,
                            start = StuffSpace.gutter,
                            end = StuffSpace.gutter
                        ),
                        verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                    ) {
                        items(filtered, key = { it.key }) { msg ->
                            val isUnread = !msg.isRead
                            Surface(
                                shape = StuffRadii.largeShape,
                                color = MaterialTheme.colorScheme.surfaceContainerLow,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(StuffRadii.largeShape)
                                    .clickable {
                                        scope.launch { dao.setRead(msg.key, true) }
                                        selectedMessage = msg.copy(isRead = true)
                                    }
                                    .then(
                                        if (isUnread) Modifier.semantics { contentDescription = "Unread" }
                                        else Modifier
                                    )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = StuffSpace.gap, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    if (isUnread) {
                                        Box(
                                            modifier = Modifier
                                                .size(8.dp)
                                                .clip(androidx.compose.foundation.shape.CircleShape)
                                                .background(MaterialTheme.colorScheme.primary)
                                        )
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = msg.fromAddr,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = if (isUnread) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = if (msg.snippet.isBlank()) msg.subject else "${msg.subject} · ${msg.snippet}",
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = if (isUnread) FontWeight.Bold else FontWeight.Normal,
                                            color = if (isUnread) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        IconButton(
                                            onClick = { scope.launch { dao.setRead(msg.key, !msg.isRead) } },
                                            modifier = Modifier.size(StuffSpace.control)
                                        ) {
                                            Icon(
                                                imageVector = if (msg.isRead) Icons.Rounded.MarkEmailUnread else Icons.Rounded.MarkEmailRead,
                                                contentDescription = if (msg.isRead) "Mark unread" else "Mark read",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(
                                            onClick = { scope.launch { dao.setStarred(msg.key, !msg.isStarred) } },
                                            modifier = Modifier.size(StuffSpace.control)
                                        ) {
                                            Icon(
                                                imageVector = if (msg.isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                                contentDescription = if (msg.isStarred) "Unstar" else "Star",
                                                tint = if (msg.isStarred) MaterialTheme.colorScheme.primary
                                                else MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    confirmDiscardDraft?.let { draft ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { confirmDiscardDraft = null },
            title = "Discard draft?",
            message = "This draft and its saved attachments are removed.",
            primaryLabel = "Discard",
            destructive = true,
            onPrimaryClick = {
                scope.launch {
                    withContext(Dispatchers.IO) {
                        val cacheDir = File(context.filesDir, "email_draft_attachments")
                        EmailMimeHelpers.decodeAttachmentsJson(draft.attachmentsJson).forEach { meta ->
                            File(cacheDir, EmailMimeHelpers.sanitizeAttachmentFilename(meta.partSection)).delete()
                        }
                    }
                    dao.deleteDraft(draft.id)
                }
                confirmDiscardDraft = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { confirmDiscardDraft = null },
        )
    }

    confirmDeleteMessage?.let { msg ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { confirmDeleteMessage = null },
            title = "Delete this message?",
            message = "${msg.subject.ifBlank { "No subject" }} from ${msg.fromAddr} is removed.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                scope.launch { dao.deleteMessage(msg.key) }
                confirmDeleteMessage = null
                selectedMessage = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { confirmDeleteMessage = null },
        )
    }

    if (showAccountDialog) {
        AddEmailAccountDialog(
            accounts = accounts,
            onSelect = { selectedAccountId = it.id; showAccountDialog = false },
            onDelete = { scope.launch { dao.deleteAccount(it.id) } },
            onSave = { entity ->
                scope.launch {
                    val id = dao.insertAccount(entity)
                    selectedAccountId = id
                    showAccountDialog = false
                    syncNow(entity.copy(id = id))
                }
            },
            onDismiss = { showAccountDialog = false }
        )
    }

    if (showCompose && activeAccount != null) {
        var sending by remember { mutableStateOf(false) }
        StuffPopupSheet(
            onDismissRequest = { if (!sending) showCompose = false }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 560.dp)
                    .imePadding()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (editingDraftId != null) "Edit draft" else "New email",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedTextField(
                    value = composeTo,
                    onValueChange = { composeTo = it },
                    label = { Text("To") },
                    singleLine = true,
                    shape = StuffRadii.mediumShape,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = composeCc,
                    onValueChange = { composeCc = it },
                    label = { Text("Cc (optional)") },
                    singleLine = true,
                    shape = StuffRadii.mediumShape,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = composeSubject,
                    onValueChange = { composeSubject = it },
                    label = { Text("Subject") },
                    singleLine = true,
                    shape = StuffRadii.mediumShape,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = composeBody,
                    onValueChange = { composeBody = it },
                    label = { Text("Message") },
                    minLines = 4,
                    shape = StuffRadii.mediumShape,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = { attachPickerLauncher.launch(arrayOf("*/*")) }) {
                        Icon(Icons.Rounded.AttachFile, null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Attach files (${composeAttachments.size})")
                    }
                    TextButton(
                        onClick = {
                            scope.launch {
                                val attJson = withContext(Dispatchers.IO) {
                                    if (composeAttachments.isEmpty()) ""
                                    else {
                                        val cacheDir = File(context.filesDir, "email_draft_attachments").apply { mkdirs() }
                                        val stamp = System.currentTimeMillis()
                                        val metas = composeAttachments.mapIndexed { idx, att ->
                                            val key = "draft_${stamp}_$idx"
                                            File(cacheDir, key).writeBytes(att.bytes)
                                            EmailAttachmentMeta(
                                                filename = att.filename,
                                                mimeType = att.mimeType,
                                                partSection = key,
                                                encoding = "binary",
                                                sizeBytes = att.bytes.size
                                            )
                                        }
                                        EmailMimeHelpers.encodeAttachmentsJson(metas)
                                    }
                                }
                                dao.upsertDraft(
                                    EmailDraftEntity(
                                        id = editingDraftId ?: 0L,
                                        accountId = activeAccount.id,
                                        toAddr = composeTo.trim(),
                                        ccAddr = composeCc.trim(),
                                        subject = composeSubject.trim(),
                                        body = composeBody,
                                        attachmentsJson = attJson,
                                        updatedAt = System.currentTimeMillis()
                                    )
                                )
                                showCompose = false
                                Toast.makeText(context, "Draft saved", Toast.LENGTH_SHORT).show()
                            }
                        }
                    ) {
                        Text("Save draft")
                    }
                }
                if (composeAttachments.isNotEmpty()) {
                    composeAttachments.forEachIndexed { idx, att ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(att.filename, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                            TextButton(onClick = {
                                composeAttachments = composeAttachments.toMutableList().also { it.removeAt(idx) }
                            }) {
                                Text("Remove")
                            }
                        }
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = { if (!sending) showCompose = false },
                        enabled = !sending,
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Cancel")
                    }
                    Button(
                        onClick = {
                            sending = true
                            scope.launch {
                                runCatching {
                                    ImapSmtpClient.sendEmail(
                                        account = activeAccount,
                                        to = composeTo,
                                        subject = composeSubject,
                                        body = composeBody,
                                        cc = composeCc,
                                        attachments = composeAttachments
                                    )
                                    val now = System.currentTimeMillis()
                                    dao.upsertMessages(
                                        listOf(
                                            EmailMessageEntity(
                                                key = "${activeAccount.id}:Sent:$now",
                                                accountId = activeAccount.id,
                                                folder = "Sent",
                                                uid = now,
                                                fromAddr = activeAccount.email,
                                                toAddr = composeTo.trim(),
                                                subject = composeSubject.ifBlank { "(No subject)" },
                                                snippet = composeBody.trim().take(140),
                                                body = composeBody,
                                                dateMs = now,
                                                isRead = true,
                                                isStarred = false,
                                                ccAddr = composeCc.trim()
                                            )
                                        )
                                    )
                                    editingDraftId?.let { dao.deleteDraft(it) }
                                }.onSuccess {
                                    Toast.makeText(context, "Sent!", Toast.LENGTH_SHORT).show()
                                    showCompose = false
                                }.onFailure { err ->
                                    errorDialogMessage = err.message ?: "Send failed"
                                }
                                sending = false
                            }
                        },
                        enabled = !sending && composeTo.contains("@"),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (sending) "Sending..." else "Send")
                    }
                }
            }
        }
    }

    errorDialogMessage?.let { msg ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { errorDialogMessage = null },
            title = "Email error",
            message = msg,
            primaryLabel = "OK",
            onPrimaryClick = { errorDialogMessage = null },
        )
    }
}

@Composable
private fun AddEmailAccountDialog(
    accounts: List<EmailAccountEntity>,
    onSelect: (EmailAccountEntity) -> Unit,
    onDelete: (EmailAccountEntity) -> Unit,
    onSave: (EmailAccountEntity) -> Unit,
    onDismiss: () -> Unit
) {
    var preset by remember { mutableStateOf(EMAIL_PRESETS.first()) }
    var email by remember { mutableStateOf("") }
    var appPassword by remember { mutableStateOf("") }
    var imapHost by remember { mutableStateOf(preset.imapHost) }
    var imapPort by remember { mutableStateOf(preset.imapPort.toString()) }
    var smtpHost by remember { mutableStateOf(preset.smtpHost) }
    var smtpPort by remember { mutableStateOf(preset.smtpPort.toString()) }
    var startTls by remember { mutableStateOf(preset.smtpStartTls) }
    var pendingDelete by remember { mutableStateOf<EmailAccountEntity?>(null) }
    var formError by remember { mutableStateOf<String?>(null) }
    val imapPortInt = imapPort.trim().toIntOrNull()
    val smtpPortInt = smtpPort.trim().toIntOrNull()
    val portsValid = imapPortInt in 1..65535 && smtpPortInt in 1..65535

    com.yilai.stuff.core.StuffPopup(
        onDismissRequest = onDismiss,
        title = "Email Accounts",
        primaryLabel = "Save account",
        primaryEnabled = email.contains("@") && appPassword.isNotBlank() && imapHost.isNotBlank() && smtpHost.isNotBlank() && portsValid,
        onPrimaryClick = {
            val safeImapPort = imapPortInt ?: run {
                formError = "IMAP port must be between 1 and 65535."
                return@StuffPopup
            }
            val safeSmtpPort = smtpPortInt ?: run {
                formError = "SMTP port must be between 1 and 65535."
                return@StuffPopup
            }
            val encrypted = runCatching {
                VaultCrypto.encryptString(appPassword.replace(" ", ""))
            }.getOrElse { err ->
                formError = "Failed to encrypt password: ${err.message ?: "keystore error"}"
                return@StuffPopup
            }
            formError = null
            onSave(
                EmailAccountEntity(
                    label = preset.name,
                    email = email.trim(),
                    encryptedPassword = encrypted,
                    imapHost = imapHost.trim(),
                    imapPort = safeImapPort,
                    smtpHost = smtpHost.trim(),
                    smtpPort = safeSmtpPort,
                    smtpStartTls = startTls
                )
            )
        },
        secondaryLabel = "Close",
        onSecondaryClick = onDismiss,
    ) {
        formError?.let {
            Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }
        if (accounts.isNotEmpty()) {
            accounts.forEach { acc ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        acc.email,
                        modifier = Modifier.weight(1f).clickable { onSelect(acc) },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium
                    )
                    IconButton(onClick = { pendingDelete = acc }) { Icon(Icons.Rounded.Delete, contentDescription = "Delete ${acc.email}") }
                }
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EMAIL_PRESETS.take(3).forEach { p ->
                FilterChip(
                    selected = preset.name == p.name,
                    onClick = {
                        preset = p; imapHost = p.imapHost; imapPort = p.imapPort.toString()
                        smtpHost = p.smtpHost; smtpPort = p.smtpPort.toString(); startTls = p.smtpStartTls
                    },
                    label = { Text(p.name) }
                )
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            EMAIL_PRESETS.drop(3).forEach { p ->
                FilterChip(
                    selected = preset.name == p.name,
                    onClick = {
                        preset = p; imapHost = p.imapHost; imapPort = p.imapPort.toString()
                        smtpHost = p.smtpHost; smtpPort = p.smtpPort.toString(); startTls = p.smtpStartTls
                    },
                    label = { Text(p.name) }
                )
            }
        }
        OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Address") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(
            value = appPassword,
            onValueChange = { appPassword = it },
            label = { Text("App Password") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(value = imapHost, onValueChange = { imapHost = it }, label = { Text("IMAP Host") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = imapPort, onValueChange = { imapPort = it }, label = { Text("IMAP Port") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = smtpHost, onValueChange = { smtpHost = it }, label = { Text("SMTP Host") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        OutlinedTextField(value = smtpPort, onValueChange = { smtpPort = it }, label = { Text("SMTP Port") }, singleLine = true, modifier = Modifier.fillMaxWidth())
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("SMTP STARTTLS", modifier = Modifier.weight(1f))
            Switch(checked = startTls, onCheckedChange = { startTls = it })
        }
    }

    pendingDelete?.let { acc ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { pendingDelete = null },
            title = "Delete ${acc.email}?",
            message = "The account and its saved mail on this device are removed.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                onDelete(acc)
                pendingDelete = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { pendingDelete = null },
        )
    }
}

private const val MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024

private fun readStreamCapped(stream: java.io.InputStream, maxBytes: Int): ByteArray? {
    val out = ByteArrayOutputStream()
    val buf = ByteArray(16 * 1024)
    var total = 0
    while (true) {
        val read = stream.read(buf)
        if (read == -1) break
        total += read
        if (total > maxBytes) return null
        out.write(buf, 0, read)
    }
    return out.toByteArray()
}

private fun queryFileName(context: android.content.Context, uri: Uri): String? {
    var result: String? = null
    runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) result = c.getString(0)
        }
    }
    return result ?: uri.lastPathSegment?.substringAfterLast('/')
}
