package com.eli.feedback


import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Lightbulb
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.StuffFloatingPillRow
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassPillButton
import com.yilai.stuff.core.StuffGlassSegmentTab
import com.yilai.stuff.core.StuffThemeRoot
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSkeletonRows
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffSpace
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

data class PollOptionUi(val id: String, val label: String, val votes: Int)
data class PollUi(
    val id: String,
    val title: String,
    val description: String,
    val options: List<PollOptionUi>
)

private const val DEFAULT_WORKER_URL = "https://stuff-feedback-worker.elicampbell938.workers.dev"

@Composable
internal fun FeedbackScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val prefs = remember { context.getSharedPreferences("stuff_feedback", android.content.Context.MODE_PRIVATE) }
    val http = remember { OkHttpClient() }

    var workerUrl by remember {
        mutableStateOf(
            prefs.getString("worker_url", "").orEmpty().ifBlank { DEFAULT_WORKER_URL }
        )
    }
    var tab by remember { mutableStateOf("feedback") } // "feedback" | "polls"
    var kind by remember { mutableStateOf("feature") } // "feature" | "bug"
    var title by remember { mutableStateOf("") }
    var details by remember { mutableStateOf("") }
    var submitting by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var pollsLoading by remember { mutableStateOf(false) }
    var pollsAttempt by remember { mutableStateOf(0) }

    var polls by remember {
        mutableStateOf(
            listOf(
                PollUi(
                    id = "next-miniapp-v17",
                    title = "Next major focus for Stuff?",
                    description = "Optional community poll. Only your vote count is recorded.",
                    options = listOf(
                        PollOptionUi("maps-ar", "AR Walking Directions in Maps", 0),
                        PollOptionUi("terminal", "Full Terminal Mini-App", 0),
                        PollOptionUi("sync", "Optional Encrypted Sync", 0)
                    )
                )
            )
        )
    }
    var votedPolls by remember { mutableStateOf(prefs.getStringSet("voted_polls", emptySet()) ?: emptySet()) }

    // Granted and non-empty, because the caption under the fields promises records it can actually
    // attach. A grant with nothing in the buffer says nothing, like any other empty report.
    val diagnosticsAllowed = remember {
        com.yilai.stuff.core.StuffCapabilities.readCrashes(context, "feedback").isNotEmpty()
    }
    val deviceInfo = "${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE})"
    val appVersion = runCatching {
        context.packageManager.getPackageInfo(context.packageName, 0).versionName ?: "1.6.0"
    }.getOrDefault("1.6.0")

    LaunchedEffect(workerUrl) {
        if (workerUrl.isBlank()) return@LaunchedEffect
        withContext(Dispatchers.IO) {
            val saved = JSONArray(prefs.getString("local_queue", "[]") ?: "[]")
            if (saved.length() == 0) return@withContext
            val remaining = JSONArray()
            for (i in 0 until saved.length()) {
                val item = saved.optJSONObject(i) ?: continue
                val ok = runCatching {
                    val req = Request.Builder()
                        .url("${workerUrl.trimEnd('/')}/submit")
                        .post(item.toString().toRequestBody("application/json".toMediaType()))
                        .build()
                    http.newCall(req).execute().use { it.isSuccessful }
                }.getOrDefault(false)
                if (!ok) remaining.put(item)
            }
            prefs.edit().putString("local_queue", remaining.toString()).apply()
        }
    }

    LaunchedEffect(tab, workerUrl, pollsAttempt) {
        if (tab == "polls" && workerUrl.isNotBlank()) {
            pollsLoading = true
            withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder().url("${workerUrl.trimEnd('/')}/polls").build()
                    http.newCall(req).execute().use { resp ->
                        if (resp.isSuccessful) {
                            val arr = JSONObject(resp.body?.string().orEmpty()).optJSONArray("polls") ?: return@use
                            val loaded = (0 until arr.length()).map { i ->
                                val o = arr.getJSONObject(i)
                                val optsArr = o.getJSONArray("options")
                                val opts = (0 until optsArr.length()).map { j ->
                                    val op = optsArr.getJSONObject(j)
                                    PollOptionUi(op.getString("id"), op.getString("label"), op.optInt("votes"))
                                }
                                PollUi(o.getString("id"), o.getString("title"), o.optString("description"), opts)
                            }
                            if (loaded.isNotEmpty()) polls = loaded
                        }
                    }
                }
            }
            pollsLoading = false
        }
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                Column(modifier = Modifier.fillMaxWidth().align(Alignment.TopCenter)) {
                    StuffMiniAppHeader(
                        title = "Feedback",
                        actions = {
                            StuffGlassIconButton(
                                icon = Icons.Rounded.Settings,
                                contentDescription = "Worker URL",
                                onClick = { showSettings = true }
                            )
                        }
                    )
                    StuffFloatingPillRow(modifier = Modifier.padding(horizontal = StuffSpace.gutter, vertical = 4.dp)) {
                        StuffGlassSegmentTab(label = "Submit", selected = tab == "feedback", onClick = { tab = "feedback" })
                        StuffGlassSegmentTab(label = "Polls", selected = tab == "polls", onClick = { tab = "polls" })
                    }
                }
            }
        ) { sourceModifier ->
            Column(
                modifier = sourceModifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(
                        top = StuffSpace.header + StuffSpace.gapTight + 44.dp + StuffSpace.gap,
                        bottom = 32.dp,
                        start = StuffSpace.gutter,
                        end = StuffSpace.gutter
                    ),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (tab == "feedback") {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = kind == "feature",
                            onClick = { kind = "feature" },
                            leadingIcon = { Icon(Icons.Rounded.Lightbulb, null) },
                            label = { Text("Feature request") }
                        )
                        FilterChip(
                            selected = kind == "bug",
                            onClick = { kind = "bug" },
                            leadingIcon = { Icon(Icons.Rounded.BugReport, null) },
                            label = { Text("Bug report") }
                        )
                    }
                    OutlinedTextField(
                        value = title,
                        onValueChange = { title = it },
                        label = { Text("Summary") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = details,
                        onValueChange = { details = it },
                        label = { Text("Details or steps to reproduce") },
                        minLines = 5,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        "Attached: $deviceInfo • v$appVersion",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Only when the grant is there: a line saying crash logs are attached when they
                    // are not is worse than no line at all.
                    if (diagnosticsAllowed) {
                        Text(
                            "Crash logs attached",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    StuffGlassPillButton(
                        label = if (submitting) "Sending…" else "Submit",
                        leadingIcon = Icons.AutoMirrored.Rounded.Send,
                        onClick = {
                            if (submitting || title.isBlank() || details.isBlank()) return@StuffGlassPillButton
                            submitting = true
                            scope.launch {
                                val res = withContext(Dispatchers.IO) {
                                    runCatching {
                                        val payload = JSONObject()
                                            .put("type", kind)
                                            .put("title", title.trim())
                                            .put("details", details.trim())
                                            .put("device", deviceInfo)
                                            .put("appVersion", appVersion)
                                        // Read here, inside the grant check, so a revoked capability
                                        // cannot ride along on a payload built earlier in the session.
                                        val diagnostics = com.yilai.stuff.core.StuffCapabilities
                                            .readCrashes(context, "feedback")
                                        if (diagnostics.isNotEmpty()) {
                                            payload.put(
                                                "diagnostics",
                                                diagnostics.joinToString("\n\n") {
                                                    com.yilai.stuff.core.StuffCrashScrub.reportText(it)
                                                }
                                            )
                                        }
                                        if (workerUrl.isBlank()) {
                                            val saved = JSONArray(prefs.getString("local_queue", "[]") ?: "[]")
                                            saved.put(payload)
                                            prefs.edit().putString("local_queue", saved.toString()).apply()
                                            "Queued. It will send when Stuff can reach the network."
                                        } else {
                                            val req = Request.Builder()
                                                .url("${workerUrl.trimEnd('/')}/submit")
                                                .post(payload.toString().toRequestBody("application/json".toMediaType()))
                                                .build()
                                            http.newCall(req).execute().use { resp ->
                                                if (!resp.isSuccessful) error("HTTP ${resp.code}")
                                                "Submitted! Thank you."
                                            }
                                        }
                                    }
                                }
                                res.onSuccess { msg ->
                                    title = ""; details = ""
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                }.onFailure {
                                    Toast.makeText(context, "Failed: ${it.message}", Toast.LENGTH_SHORT).show()
                                }
                                submitting = false
                            }
                        }
                    )
                } else if (pollsLoading && polls.isEmpty()) {
                    StuffSkeletonRows(count = 3)
                } else if (polls.isEmpty()) {
                    StuffStateView(
                        state = StuffScreenState.Empty(
                            glyph = Icons.Rounded.Lightbulb,
                            message = "No polls yet.",
                            actionLabel = "Refresh",
                            onAction = { pollsAttempt++ }
                        )
                    )
                } else {
                    polls.forEach { poll ->
                        val hasVoted = poll.id in votedPolls
                        val total = poll.options.sumOf { it.votes }.coerceAtLeast(1)
                        Card(
                            shape = StuffRadii.largeShape,
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                        ) {
                            Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text(poll.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                                Text(poll.description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                poll.options.forEach { opt ->
                                    if (hasVoted) {
                                        val pct = opt.votes.toFloat() / total.toFloat()
                                        Column {
                                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                                Text(opt.label, style = MaterialTheme.typography.bodyMedium)
                                                Text("${(pct * 100).toInt()}%", style = MaterialTheme.typography.labelMedium)
                                            }
                                            Spacer(Modifier.height(4.dp))
                                            LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                                        }
                                    } else {
                                        OutlinedButton(
                                            modifier = Modifier.fillMaxWidth(),
                                            onClick = {
                                                val nextVoted = votedPolls + poll.id
                                                votedPolls = nextVoted
                                                prefs.edit().putStringSet("voted_polls", nextVoted).apply()
                                                polls = polls.map { p ->
                                                    if (p.id != poll.id) p
                                                    else p.copy(options = p.options.map { o ->
                                                        if (o.id == opt.id) o.copy(votes = o.votes + 1) else o
                                                    })
                                                }
                                                if (workerUrl.isNotBlank()) {
                                                    scope.launch(Dispatchers.IO) {
                                                        runCatching {
                                                            val body = JSONObject().put("optionId", opt.id).toString()
                                                            val req = Request.Builder()
                                                                .url("${workerUrl.trimEnd('/')}/polls/${poll.id}/vote")
                                                                .post(body.toRequestBody("application/json".toMediaType()))
                                                                .build()
                                                            http.newCall(req).execute().close()
                                                        }
                                                    }
                                                }
                                            }
                                        ) { Text(opt.label) }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showSettings) {
        var url by remember { mutableStateOf(workerUrl) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Feedback worker URL") },
            text = {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("Worker URL") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    workerUrl = url.trim()
                    prefs.edit().putString("worker_url", workerUrl).apply()
                    showSettings = false
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Cancel") } }
        )
    }
}
