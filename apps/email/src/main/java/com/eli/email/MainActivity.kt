package com.eli.email

import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Email
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffFloatingTopBar
import com.yilai.stuff.core.StuffGlassFab
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffThemeRoot
import com.yilai.stuff.vault.VaultCrypto
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        val db = EmailDatabase.get(applicationContext)
        setContent {
            StuffThemeRoot {
                EmailAppScreen(db.dao())
            }
        }
    }
}

@Composable
private fun EmailAppScreen(dao: EmailDao) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val accounts by dao.observeAccounts().collectAsState(initial = emptyList())
    var selectedAccountId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id) }
    val activeAccount = accounts.firstOrNull { it.id == selectedAccountId } ?: accounts.firstOrNull()

    var folder by remember { mutableStateOf("INBOX") } // INBOX, STARRED, Sent, Trash
    var query by remember { mutableStateOf("") }
    var syncing by remember { mutableStateOf(false) }
    var errorDialogMessage by remember { mutableStateOf<String?>(null) }
    var selectedMessage by remember { mutableStateOf<EmailMessageEntity?>(null) }
    var showAccountDialog by remember { mutableStateOf(false) }
    var showCompose by remember { mutableStateOf(false) }

    val messagesFlow = remember(activeAccount?.id, folder) {
        val acc = activeAccount ?: return@remember flowOf(emptyList())
        if (folder == "STARRED") dao.observeStarred(acc.id)
        else dao.observeFolder(acc.id, folder)
    }
    val messages by messagesFlow.collectAsState(initial = emptyList())
    val filtered = remember(messages, query) {
        if (query.isBlank()) messages
        else {
            val q = query.lowercase()
            messages.filter {
                it.subject.lowercase().contains(q) ||
                    it.fromAddr.lowercase().contains(q) ||
                    it.snippet.lowercase().contains(q)
            }
        }
    }

    fun syncNow(accOverride: EmailAccountEntity? = null) {
        val acc = accOverride ?: activeAccount ?: return
        if (folder == "STARRED") return
        scope.launch {
            syncing = true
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
                errorDialogMessage = raw + hint
            }
            syncing = false
        }
    }

    selectedMessage?.let { msg ->
        Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            StuffGlassHost(
                modifier = Modifier.fillMaxSize(),
                overlay = {
                    StuffFloatingTopBar(
                        title = msg.subject,
                        subtitle = msg.fromAddr,
                        onBack = { selectedMessage = null },
                        modifier = Modifier.align(Alignment.TopCenter),
                        actions = {
                            StuffGlassIconButton(
                                icon = if (msg.isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                contentDescription = "Star",
                                onClick = {
                                    scope.launch { dao.setStarred(msg.key, !msg.isStarred) }
                                    selectedMessage = msg.copy(isStarred = !msg.isStarred)
                                }
                            )
                            StuffGlassIconButton(
                                icon = Icons.Rounded.Delete,
                                contentDescription = "Delete",
                                onClick = {
                                    scope.launch { dao.deleteMessage(msg.key) }
                                    selectedMessage = null
                                }
                            )
                        }
                    )
                }
            ) { sourceMod ->
                Column(
                    modifier = sourceMod
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(top = 104.dp, bottom = 32.dp, start = 18.dp, end = 18.dp)
                ) {
                    Text("From: ${msg.fromAddr}", style = MaterialTheme.typography.labelLarge)
                    if (msg.toAddr.isNotBlank()) {
                        Text("To: ${msg.toAddr}", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Spacer(Modifier.height(16.dp))
                    Text(msg.body, style = MaterialTheme.typography.bodyLarge)
                }
            }
        }
        return
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                Column(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                    StuffFloatingTopBar(
                        title = "Email",
                        subtitle = activeAccount?.email ?: "No account",
                        actions = {
                            if (syncing) {
                                CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
                            } else {
                                StuffGlassIconButton(
                                    icon = Icons.Rounded.Refresh,
                                    contentDescription = "Sync",
                                    onClick = { syncNow() }
                                )
                            }
                            StuffGlassIconButton(
                                icon = Icons.Rounded.AccountCircle,
                                contentDescription = "Accounts",
                                onClick = { showAccountDialog = true }
                            )
                        }
                    )
                    StuffFloatingSearchBar(
                        query = query,
                        onQueryChange = { query = it },
                        placeholder = "Search mail…",
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                    )
                    StuffFloatingPillRow(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
                        listOf("INBOX" to "Inbox", "STARRED" to "Starred", "Sent" to "Sent", "Trash" to "Trash").forEach { (id, label) ->
                            StuffGlassSegmentTab(
                                label = label,
                                selected = folder == id,
                                onClick = { folder = id }
                            )
                        }
                    }
                }

                if (activeAccount != null) {
                    StuffGlassFab(
                        icon = Icons.Rounded.Edit,
                        contentDescription = "Compose",
                        onClick = { showCompose = true },
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .navigationBarsPadding()
                            .padding(20.dp)
                    )
                }
            }
        ) { sourceModifier ->
            if (activeAccount == null) {
                Box(modifier = sourceModifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Icon(Icons.Rounded.Email, null, tint = MaterialTheme.colorScheme.primary.copy(alpha = 0.6f), modifier = Modifier.size(48.dp))
                        Spacer(Modifier.height(12.dp))
                        Text("Add an IMAP/SMTP account", style = MaterialTheme.typography.titleMedium)
                        Spacer(Modifier.height(8.dp))
                        TextButton(onClick = { showAccountDialog = true }) {
                            Icon(Icons.Rounded.Add, null)
                            Text(" Connect Email")
                        }
                    }
                }
            } else if (filtered.isEmpty()) {
                Box(modifier = sourceModifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("No messages in $folder", style = MaterialTheme.typography.titleMedium)
                        TextButton(onClick = { syncNow() }) { Text("Sync now") }
                    }
                }
            } else {
                LazyColumn(
                    modifier = sourceModifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 200.dp, bottom = 96.dp, start = 16.dp, end = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(filtered, key = { it.key }) { msg ->
                        Card(
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
                            modifier = Modifier.clickable {
                                scope.launch { dao.setRead(msg.key, true) }
                                selectedMessage = msg.copy(isRead = true)
                            }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth().padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        msg.fromAddr,
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = if (msg.isRead) FontWeight.Normal else FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        msg.subject,
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = if (msg.isRead) FontWeight.Normal else FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        msg.snippet,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(onClick = { scope.launch { dao.setStarred(msg.key, !msg.isStarred) } }) {
                                    Icon(
                                        if (msg.isStarred) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                                        contentDescription = "Star"
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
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
        var to by remember { mutableStateOf("") }
        var subject by remember { mutableStateOf("") }
        var body by remember { mutableStateOf("") }
        var sending by remember { mutableStateOf(false) }
        AlertDialog(
            onDismissRequest = { if (!sending) showCompose = false },
            title = { Text("New Email") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(value = to, onValueChange = { to = it }, label = { Text("To") }, singleLine = true)
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("Subject") }, singleLine = true)
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("Message") }, minLines = 4)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !sending && to.contains("@"),
                    onClick = {
                        sending = true
                        scope.launch {
                            runCatching {
                                ImapSmtpClient.sendEmail(activeAccount, to, subject, body)
                            }.onSuccess {
                                Toast.makeText(context, "Sent!", Toast.LENGTH_SHORT).show()
                                showCompose = false
                            }.onFailure { err ->
                                errorDialogMessage = err.message ?: "Send failed"
                            }
                            sending = false
                        }
                    }
                ) {
                    Icon(Icons.AutoMirrored.Rounded.Send, null)
                    Text(" Send")
                }
            },
            dismissButton = { TextButton(onClick = { showCompose = false }) { Text("Cancel") } }
        )
    }

    errorDialogMessage?.let { msg ->
        AlertDialog(
            onDismissRequest = { errorDialogMessage = null },
            title = { Text("Email Error") },
            text = {
                Text(
                    text = msg,
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                TextButton(onClick = { errorDialogMessage = null }) { Text("OK") }
            }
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

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Email Accounts") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (accounts.isNotEmpty()) {
                    accounts.forEach { acc ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                acc.email,
                                modifier = Modifier.weight(1f).clickable { onSelect(acc) },
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                            IconButton(onClick = { onDelete(acc) }) { Icon(Icons.Rounded.Delete, null) }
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
                OutlinedTextField(value = email, onValueChange = { email = it }, label = { Text("Email Address") }, singleLine = true)
                OutlinedTextField(
                    value = appPassword,
                    onValueChange = { appPassword = it },
                    label = { Text("App Password") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true
                )
                OutlinedTextField(value = imapHost, onValueChange = { imapHost = it }, label = { Text("IMAP Host") }, singleLine = true)
                OutlinedTextField(value = imapPort, onValueChange = { imapPort = it }, label = { Text("IMAP Port") }, singleLine = true)
                OutlinedTextField(value = smtpHost, onValueChange = { smtpHost = it }, label = { Text("SMTP Host") }, singleLine = true)
                OutlinedTextField(value = smtpPort, onValueChange = { smtpPort = it }, label = { Text("SMTP Port") }, singleLine = true)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("SMTP STARTTLS", modifier = Modifier.weight(1f))
                    Switch(checked = startTls, onCheckedChange = { startTls = it })
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = email.contains("@") && appPassword.isNotBlank() && imapHost.isNotBlank() && smtpHost.isNotBlank(),
                onClick = {
                    onSave(
                        EmailAccountEntity(
                            label = preset.name,
                            email = email.trim(),
                            encryptedPassword = VaultCrypto.encryptString(appPassword.replace(" ", "")),
                            imapHost = imapHost.trim(),
                            imapPort = imapPort.toIntOrNull() ?: 993,
                            smtpHost = smtpHost.trim(),
                            smtpPort = smtpPort.toIntOrNull() ?: 465,
                            smtpStartTls = startTls
                        )
                    )
                }
            ) { Text("Save Account") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}
