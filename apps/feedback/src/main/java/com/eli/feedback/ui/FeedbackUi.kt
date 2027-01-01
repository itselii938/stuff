package com.eli.feedback

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.ChatBubbleOutline
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Poll
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.eli.feedback.data.FeedbackRepository
import com.eli.feedback.domain.FeedbackKind
import com.eli.feedback.domain.FeedbackLogic
import com.eli.feedback.domain.FeedbackPoll
import com.eli.feedback.domain.FeedbackSubmissionRecord
import com.eli.feedback.domain.FeedbackTab
import com.yilai.stuff.core.StuffCapabilities
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffPopup
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.StuffShareSheet
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSectionLabel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date

@Composable
internal fun FeedbackScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("stuff_feedback", Context.MODE_PRIVATE) }
    val repo = remember { FeedbackRepository(context) }

    var workerUrl by remember {
        mutableStateOf(
            prefs.getString("worker_url", "").orEmpty().ifBlank { FeedbackRepository.DEFAULT_WORKER_URL }
        )
    }
    var activeTab by remember { mutableStateOf(FeedbackTab.SEND) }
    var kind by remember { mutableStateOf(FeedbackKind.FEATURE) }
    var title by rememberSaveable { mutableStateOf("") }
    var details by rememberSaveable { mutableStateOf("") }
    var includeDiagnostics by remember { mutableStateOf(true) }
    var submitting by remember { mutableStateOf(false) }
    var submitError by remember { mutableStateOf<String?>(null) }
    var validationError by remember { mutableStateOf<String?>(null) }
    var lastSubmitted by remember { mutableStateOf<FeedbackSubmissionRecord?>(null) }

    var showSettings by remember { mutableStateOf(false) }
    var showClearHistoryConfirm by remember { mutableStateOf(false) }

    var polls by remember { mutableStateOf<List<FeedbackPoll>>(emptyList()) }
    var pollsState by remember { mutableStateOf<StuffScreenState>(StuffScreenState.Loading) }
    var pollsAttempt by remember { mutableStateOf(0) }
    var lastLoadedPollsUrl by remember { mutableStateOf<String?>(null) }
    var lastLoadedPollsAttempt by remember { mutableStateOf(-1) }
    var votingOptionKey by remember { mutableStateOf<String?>(null) }
    var votedPolls by remember { mutableStateOf(prefs.getStringSet("voted_polls", emptySet()) ?: emptySet()) }

    var history by remember { mutableStateOf<List<FeedbackSubmissionRecord>>(emptyList()) }

    var crashSummary by remember { mutableStateOf("") }
    val deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})"
    val appVersion = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.6.0"
    }.getOrDefault("1.6.0")

    LaunchedEffect(Unit) {
        crashSummary = withContext(Dispatchers.IO) {
            val crashes = StuffCapabilities.readCrashes(context, "feedback")
            if (crashes.isEmpty()) {
                ""
            } else {
                val formatted = crashes.take(3).joinToString("\n") { crash ->
                    val msg = crash.message.take(160)
                    val topFrame = crash.frames.firstOrNull().orEmpty()
                    "${crash.exception}: $msg ($topFrame)"
                }
                FeedbackLogic.scrubDiagnostics(formatted)
            }
        }
    }

    LaunchedEffect(Unit) {
        history = repo.loadHistory()
    }

    LaunchedEffect(activeTab, workerUrl, pollsAttempt) {
        if (activeTab == FeedbackTab.POLLS) {
            if (polls.isNotEmpty() && lastLoadedPollsUrl == workerUrl && lastLoadedPollsAttempt == pollsAttempt) {
                return@LaunchedEffect
            }
            pollsState = StuffScreenState.Loading
            repo.fetchPolls(workerUrl)
                .onSuccess { list ->
                    val deduped = list.distinctBy { it.id }
                    polls = deduped
                    lastLoadedPollsUrl = workerUrl
                    lastLoadedPollsAttempt = pollsAttempt
                    pollsState = if (deduped.isEmpty()) {
                        StuffScreenState.Empty(
                            glyph = Icons.Rounded.Poll,
                            message = "No active polls right now.",
                            actionLabel = "Refresh",
                            onAction = { pollsAttempt += 1 }
                        )
                    } else {
                        StuffScreenState.Ready
                    }
                }
                .onFailure { err ->
                    pollsState = StuffScreenState.Error(
                        message = err.message ?: "Unable to load polls.",
                        onRetry = { pollsAttempt += 1 }
                    )
                }
        }
    }

    fun buildDiagnosticsText(): String {
        return buildString {
            appendLine("Device: $deviceInfo")
            appendLine("App version: $appVersion")
            if (crashSummary.isNotBlank()) {
                appendLine("Recent crash logs:")
                append(crashSummary)
            }
        }.trim()
    }

    fun performSubmit() {
        val err = FeedbackLogic.validateForm(title, details)
        if (err != null) {
            validationError = err
            return
        }
        validationError = null
        submitError = null
        submitting = true
        val diag = if (includeDiagnostics) buildDiagnosticsText() else null
        scope.launch {
            repo.submitFeedback(
                workerUrl = workerUrl,
                kind = kind,
                title = title,
                details = details,
                device = deviceInfo,
                appVersion = appVersion,
                diagnosticsBlock = diag
            ).onSuccess { record ->
                submitting = false
                lastSubmitted = record
                history = listOf(record) + history
                title = ""
                details = ""
            }.onFailure { failure ->
                submitting = false
                submitError = failure.message ?: "Could not reach the feedback server."
            }
        }
    }

    val headerSubtitle = when (activeTab) {
        FeedbackTab.SEND -> "Report bugs or request features"
        FeedbackTab.POLLS -> "Vote on upcoming Stuff work"
        FeedbackTab.HISTORY -> "Saved locally on this device"
    }

    val screenState: StuffScreenState = when (activeTab) {
        FeedbackTab.SEND -> StuffScreenState.Ready
        FeedbackTab.POLLS -> pollsState
        FeedbackTab.HISTORY -> if (history.isEmpty()) {
            StuffScreenState.Empty(
                glyph = Icons.Rounded.History,
                message = "No feedback sent from this device yet."
            )
        } else {
            StuffScreenState.Ready
        }
    }

    StuffMiniAppScreen(
        title = "Feedback",
        subtitle = headerSubtitle,
        state = screenState,
        actions = {
            if (activeTab == FeedbackTab.POLLS) {
                StuffGlassIconButton(
                    icon = Icons.Rounded.Refresh,
                    contentDescription = "Refresh polls",
                    onClick = { pollsAttempt += 1 }
                )
            }
            StuffGlassIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Feedback settings",
                onClick = { showSettings = true }
            )
        },
        bottomBar = {
            StuffFloatingPillRow(
                scrollable = false,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                FeedbackTab.entries.forEach { tab ->
                    StuffGlassSegmentTab(
                        label = tab.label,
                        selected = activeTab == tab,
                        onClick = { activeTab = tab },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
    ) {
        when (activeTab) {
            FeedbackTab.SEND -> {
                if (lastSubmitted != null) {
                    item(key = "submitted_banner") {
                        val submitted = lastSubmitted!!
                        Card(
                            shape = StuffRadii.largeShape,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 6.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(18.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Rounded.CheckCircle,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(Modifier.width(10.dp))
                                    Text(
                                        text = "Feedback sent",
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                                Text(
                                    text = "Saved locally as \"${submitted.title}\".",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                OutlinedButton(onClick = { lastSubmitted = null }) {
                                    Text("Send another")
                                }
                            }
                        }
                    }
                }

                item(key = "send_form") {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StuffSectionLabel("Category")
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FeedbackKind.entries.forEach { option ->
                                val selected = kind == option
                                val icon = when (option) {
                                    FeedbackKind.FEATURE -> Icons.Rounded.Lightbulb
                                    FeedbackKind.BUG -> Icons.Rounded.BugReport
                                    FeedbackKind.GENERAL -> Icons.Rounded.ChatBubbleOutline
                                }
                                Surface(
                                    shape = StuffRadii.pillShape,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHigh
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(StuffRadii.pillShape)
                                        .clickable { kind = option }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.Center
                                    ) {
                                        Icon(
                                            imageVector = icon,
                                            contentDescription = null,
                                            tint = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            },
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text(
                                            text = option.label,
                                            style = MaterialTheme.typography.labelLarge,
                                            color = if (selected) {
                                                MaterialTheme.colorScheme.primary
                                            } else {
                                                MaterialTheme.colorScheme.onSurfaceVariant
                                            }
                                        )
                                    }
                                }
                            }
                        }

                        OutlinedTextField(
                            value = title,
                            onValueChange = {
                                title = it.take(FeedbackLogic.MAX_TITLE_CHARS)
                                validationError = null
                            },
                            label = { Text("Summary") },
                            singleLine = true,
                            shape = StuffRadii.mediumShape,
                            modifier = Modifier.fillMaxWidth()
                        )

                        OutlinedTextField(
                            value = details,
                            onValueChange = {
                                details = it.take(FeedbackLogic.MAX_DETAILS_CHARS)
                                validationError = null
                            },
                            label = { Text("Details or steps to reproduce") },
                            minLines = 4,
                            shape = StuffRadii.mediumShape,
                            modifier = Modifier.fillMaxWidth()
                        )

                        if (validationError != null) {
                            Text(
                                text = validationError!!,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }

                        if (submitError != null) {
                            Card(
                                shape = StuffRadii.mediumShape,
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh
                                ),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = submitError!!,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.error
                                    )
                                    OutlinedButton(
                                        onClick = { performSubmit() },
                                        enabled = !submitting
                                    ) {
                                        Text("Retry")
                                    }
                                }
                            }
                        }

                        Card(
                            shape = StuffRadii.mediumShape,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = "Include device and crash diagnostics",
                                            style = MaterialTheme.typography.titleSmall,
                                            fontWeight = FontWeight.Medium
                                        )
                                        Text(
                                            text = "$deviceInfo · v$appVersion",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Switch(
                                        checked = includeDiagnostics,
                                        onCheckedChange = { includeDiagnostics = it }
                                    )
                                }
                                if (crashSummary.isNotBlank()) {
                                    Text(
                                        text = crashSummary,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 4
                                    )
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        TextButton(onClick = {
                                            val cm = context.getSystemService(ClipboardManager::class.java)
                                            cm?.setPrimaryClip(ClipData.newPlainText("Stuff diagnostics", buildDiagnosticsText()))
                                            Toast.makeText(context, "Diagnostics copied", Toast.LENGTH_SHORT).show()
                                        }) {
                                            Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Copy")
                                        }
                                        TextButton(onClick = {
                                            StuffShareSheet.shareText(context, buildDiagnosticsText(), "Stuff diagnostics")
                                        }) {
                                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                            Spacer(Modifier.width(6.dp))
                                            Text("Share")
                                        }
                                    }
                                } else {
                                    Text(
                                        text = "No recent crashes recorded on this device.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        Button(
                            onClick = { performSubmit() },
                            enabled = !submitting && title.isNotBlank() && details.isNotBlank(),
                            shape = StuffRadii.pillShape,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.Send, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(if (submitting) "Sending..." else "Submit feedback")
                        }
                        Spacer(Modifier.height(16.dp))
                    }
                }
            }

            FeedbackTab.POLLS -> {
                items(polls, key = { it.id }) { poll ->
                    val alreadyVoted = poll.id in votedPolls
                    Card(
                        shape = StuffRadii.largeShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 6.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(
                                text = poll.title,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.SemiBold
                            )
                            if (poll.description.isNotBlank()) {
                                Text(
                                    text = poll.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            val totalVotes = poll.totalVotes.coerceAtLeast(1)
                            poll.options.forEach { opt ->
                                val pct = ((opt.votes * 100f) / totalVotes).toInt()
                                val isBusy = votingOptionKey == "${poll.id}:${opt.id}"
                                OutlinedButton(
                                    onClick = {
                                        if (alreadyVoted || votingOptionKey != null) return@OutlinedButton
                                        votingOptionKey = "${poll.id}:${opt.id}"
                                        scope.launch {
                                            repo.votePoll(workerUrl, poll.id, opt.id)
                                                .onSuccess { updatedPoll ->
                                                    polls = polls.map {
                                                        if (it.id == updatedPoll.id) updatedPoll else it
                                                    }
                                                    val nextVoted = votedPolls + poll.id
                                                    votedPolls = nextVoted
                                                    prefs.edit().putStringSet("voted_polls", nextVoted).apply()
                                                    Toast.makeText(context, "Vote recorded", Toast.LENGTH_SHORT).show()
                                                }
                                                .onFailure { err ->
                                                    Toast.makeText(
                                                        context,
                                                        err.message ?: "Unable to vote right now",
                                                        Toast.LENGTH_SHORT
                                                    ).show()
                                                }
                                            votingOptionKey = null
                                        }
                                    },
                                    enabled = !alreadyVoted && votingOptionKey == null,
                                    shape = StuffRadii.mediumShape,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = if (isBusy) "Voting..." else opt.label,
                                            modifier = Modifier.weight(1f)
                                        )
                                        Text(
                                            text = "${opt.votes} ($pct%)",
                                            style = MaterialTheme.typography.labelMedium
                                        )
                                    }
                                }
                            }
                            if (alreadyVoted) {
                                Text(
                                    text = "You voted in this poll.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }

            FeedbackTab.HISTORY -> {
                item(key = "history_header") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        StuffSectionLabel("Submitted (${history.size})")
                        TextButton(onClick = { showClearHistoryConfirm = true }) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Clear")
                        }
                    }
                }
                items(history, key = { it.id }) { item ->
                    val dateStr = remember(item.createdAtMs) {
                        DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT)
                            .format(Date(item.createdAtMs))
                    }
                    Card(
                        shape = StuffRadii.mediumShape,
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp, vertical = 5.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = item.kind.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary
                                )
                                Text(
                                    text = dateStr,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text(
                                text = item.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = item.details,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 3
                            )
                        }
                    }
                }
            }
        }
    }

    if (showClearHistoryConfirm) {
        StuffPopup(
            onDismissRequest = { showClearHistoryConfirm = false },
            title = "Clear feedback history?",
            message = "This removes your saved submission log from this device.",
            primaryLabel = "Clear",
            destructive = true,
            onPrimaryClick = {
                showClearHistoryConfirm = false
                scope.launch {
                    history = repo.clearHistory()
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showClearHistoryConfirm = false }
        )
    }

    if (showSettings) {
        var draftUrl by remember(workerUrl) { mutableStateOf(workerUrl) }
        var urlError by remember(workerUrl) { mutableStateOf<String?>(null) }
        StuffPopup(
            onDismissRequest = { showSettings = false },
            title = "Feedback server",
            primaryLabel = "Save",
            primaryEnabled = draftUrl.isNotBlank(),
            onPrimaryClick = {
                val cleaned = draftUrl.trim().trimEnd('/')
                if (!cleaned.startsWith("http://") && !cleaned.startsWith("https://")) {
                    urlError = "URL must start with http:// or https://"
                    return@StuffPopup
                }
                urlError = null
                workerUrl = cleaned
                prefs.edit().putString("worker_url", cleaned).apply()
                showSettings = false
                pollsAttempt += 1
            },
            secondaryLabel = "Reset default",
            onSecondaryClick = {
                workerUrl = FeedbackRepository.DEFAULT_WORKER_URL
                prefs.edit().putString("worker_url", FeedbackRepository.DEFAULT_WORKER_URL).apply()
                showSettings = false
                pollsAttempt += 1
            }
        ) {
            OutlinedTextField(
                value = draftUrl,
                onValueChange = {
                    draftUrl = it
                    urlError = null
                },
                label = { Text("Worker URL") },
                isError = urlError != null,
                supportingText = urlError?.let { msg -> { Text(msg) } },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
