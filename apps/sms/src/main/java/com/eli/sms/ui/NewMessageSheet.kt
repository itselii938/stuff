package com.eli.sms.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Person
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.eli.sms.ContactSuggestion
import com.eli.sms.DraftAttachment
import com.eli.sms.SimSubscriptionInfo
import com.eli.sms.SmsFormatting

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NewMessageSheet(
    initialRecipients: List<String>,
    composerText: String,
    composerAttachments: List<DraftAttachment>,
    contactSuggestions: List<ContactSuggestion>,
    hasContactsPermission: Boolean,
    activeSubscriptions: List<SimSubscriptionInfo>,
    selectedSubscriptionId: Int,
    isSending: Boolean,
    onBack: () -> Unit,
    onRecipientQueryChange: (String) -> Unit,
    onComposerTextChange: (String) -> Unit,
    onCycleSim: () -> Unit,
    onPickPhotoVideo: () -> Unit,
    onPickFile: () -> Unit,
    onRemoveAttachment: (DraftAttachment) -> Unit,
    onSendToRecipients: (List<String>) -> Unit,
    onRequestContactsPermission: () -> Unit = {}
) {
    val recipients = remember(initialRecipients) {
        mutableStateListOf<String>().apply { addAll(initialRecipients) }
    }
    var recipientInput by remember { mutableStateOf("") }
    var recipientError by remember { mutableStateOf<String?>(null) }

    fun commitRecipientTokens(raw: String): Boolean {
        val tokens = raw.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }
        if (tokens.isEmpty()) return false
        var addedAny = false
        for (token in tokens) {
            if (SmsFormatting.isDialableAddress(token)) {
                if (token !in recipients) {
                    recipients.add(token)
                }
                addedAny = true
                recipientError = null
            } else {
                recipientError = "Enter a valid phone number or address."
                return false
            }
        }
        if (addedAny) {
            recipientInput = ""
            onRecipientQueryChange("")
        }
        return addedAny
    }

    val filteredSuggestions = remember(contactSuggestions, recipientInput) {
        val q = recipientInput.trim()
        if (q.isEmpty()) {
            contactSuggestions
        } else {
            contactSuggestions.filter {
                it.displayName.contains(q, ignoreCase = true) ||
                    it.phoneNumber.contains(q, ignoreCase = true)
            }
        }
    }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.ime),
        overlay = {
            Column(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                com.yilai.stuff.core.StuffFloatingTopBar(
                    title = "New message",
                    onBack = onBack
                )
                if (recipients.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp)
                    ) {
                        recipients.forEach { addr ->
                            InputChip(
                                selected = true,
                                onClick = {},
                                label = { Text(addr) },
                                trailingIcon = {
                                    IconButton(
                                        onClick = { recipients.remove(addr) },
                                        modifier = Modifier.size(18.dp)
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Remove $addr",
                                            modifier = Modifier.size(14.dp)
                                        )
                                    }
                                }
                            )
                        }
                    }
                }
                com.yilai.stuff.core.StuffFloatingSearchBar(
                    query = recipientInput,
                    onQueryChange = { newText ->
                        recipientError = null
                        if (newText.contains(',') || newText.contains(';')) {
                            commitRecipientTokens(newText)
                        } else {
                            recipientInput = newText
                            onRecipientQueryChange(newText)
                        }
                    },
                    placeholder = "To: name or phone number",
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Text,
                        imeAction = ImeAction.Done
                    ),
                    keyboardActions = KeyboardActions(
                        onDone = {
                            if (recipientInput.isNotBlank()) {
                                commitRecipientTokens(recipientInput)
                            }
                        }
                    ),
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .testTag(SmsTestTags.COMPOSE_RECIPIENT_FIELD)
                )
                recipientError?.let { err ->
                    Text(
                        text = err,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                        modifier = Modifier
                            .padding(horizontal = 24.dp)
                            .testTag(SmsTestTags.COMPOSE_RECIPIENT_ERROR)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
            ) {
                val hasContent = composerText.isNotBlank() || composerAttachments.isNotEmpty()
                MessageComposerBar(
                    composerText = composerText,
                    composerAttachments = composerAttachments,
                    activeSubscriptions = activeSubscriptions,
                    selectedSubscriptionId = selectedSubscriptionId,
                    isSending = isSending,
                    sendEnabled = hasContent && !isSending,
                    onComposerTextChange = onComposerTextChange,
                    onCycleSim = onCycleSim,
                    onPickPhotoVideo = onPickPhotoVideo,
                    onPickFile = onPickFile,
                    onRemoveAttachment = onRemoveAttachment,
                    onSend = {
                        if (recipientInput.isNotBlank()) {
                            val ok = commitRecipientTokens(recipientInput)
                            if (!ok) return@MessageComposerBar
                        }
                        if (recipients.isEmpty()) {
                            recipientError = "Enter at least one valid recipient."
                            return@MessageComposerBar
                        }
                        onSendToRecipients(recipients.toList())
                    }
                )
            }
        }
    ) { sourceModifier ->
        LazyColumn(
            modifier = sourceModifier
                .fillMaxSize()
                .testTag(SmsTestTags.COMPOSE_CONTACT_SUGGESTIONS),
            contentPadding = androidx.compose.foundation.layout.PaddingValues(
                top = topInset + 132.dp,
                bottom = bottomInset + 96.dp
            )
        ) {
            if (!hasContactsPermission && contactSuggestions.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                        ) {
                            Text(
                                text = "Grant Contacts permission for name lookup.",
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = onRequestContactsPermission) {
                                Text("Allow")
                            }
                        }
                    }
                }
            }
            items(
                items = filteredSuggestions,
                key = { "${it.contactId}_${it.phoneNumber}" }
            ) { suggestion ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            if (suggestion.phoneNumber !in recipients) {
                                recipients.add(suggestion.phoneNumber)
                            }
                            recipientInput = ""
                            recipientError = null
                            onRecipientQueryChange("")
                        }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    SmsContactAvatar(
                        displayName = suggestion.displayName,
                        photoUri = suggestion.photoUri,
                        size = 42.dp
                    )
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = suggestion.displayName,
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = suggestion.phoneNumber,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
