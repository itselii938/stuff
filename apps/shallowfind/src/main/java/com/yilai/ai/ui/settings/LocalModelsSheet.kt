package com.yilai.ai.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.yilai.ai.data.local.DownloadValidator
import com.yilai.ai.data.local.HfModelDownloadWorker
import com.yilai.ai.data.local.LocalBackendPref
import com.yilai.ai.data.local.LocalEngineState
import com.yilai.ai.data.local.LocalModelCatalog
import com.yilai.ai.data.local.LocalModelEntry
import com.yilai.ai.data.local.LocalModelSpec
import com.yilai.ai.data.local.LocalToolsMode
import com.yilai.ai.data.local.ModelInstallStatus
import com.yilai.ai.data.local.RamFit
import com.yilai.ai.ui.ChatViewModel
import com.yilai.stuff.core.launchFilePicker
import kotlinx.coroutines.launch

/**
 * Full management dialog for on-device LiteRT-LM models:
 * device RAM/storage telemetry, crash sentinel recovery, Hugging Face repo browser,
 * resumable WorkManager downloads, local `.litertlm`/`.task` SAF import, and engine tuning.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun LocalModelsDialog(
    viewModel: ChatViewModel,
    onDismiss: () -> Unit,
) {
    val context = LocalContext.current
    val entries by viewModel.localModelEntries.collectAsStateWithLifecycle()
    val downloadInfos by viewModel.localDownloadInfos.collectAsStateWithLifecycle()
    val engineState by viewModel.localEngineState.collectAsStateWithLifecycle()
    val selectedModelId by viewModel.localModelId.collectAsStateWithLifecycle(initialValue = "")
    val backendPrefRaw by viewModel.localBackendPref.collectAsStateWithLifecycle(initialValue = "auto")
    val maxContextTokens by viewModel.localMaxContextTokens.collectAsStateWithLifecycle(initialValue = 2048)
    val thinkingEnabled by viewModel.localThinkingEnabled.collectAsStateWithLifecycle(initialValue = true)
    val toolsModeRaw by viewModel.localToolsMode.collectAsStateWithLifecycle(initialValue = "basic")
    val wifiOnlyDownload by viewModel.localWifiOnlyDownload.collectAsStateWithLifecycle(initialValue = true)
    val tempFallback by viewModel.localTempFallback.collectAsStateWithLifecycle(initialValue = false)
    val savedHfUrl by viewModel.hfBaseUrl.collectAsStateWithLifecycle(initialValue = LocalModelCatalog.DEFAULT_HF_BASE_URL)
    val savedHfToken by viewModel.hfToken.collectAsStateWithLifecycle(initialValue = "")
    val crashedModelId by viewModel.crashedLocalModelId.collectAsStateWithLifecycle()
    val isLocalMode by viewModel.isLocalMode.collectAsStateWithLifecycle()

    val ramProfile = remember(entries, engineState) { viewModel.getDeviceRamProfile() }
    val freeStorageBytes = remember(entries, downloadInfos) { viewModel.getLocalFreeStorageBytes() }

    val scope = rememberCoroutineScope()
    var repoInput by remember { mutableStateOf(LocalModelCatalog.STARTER_MODELS.first().repoId) }
    var isSearchingRepo by remember { mutableStateOf(false) }
    var repoStatusText by remember { mutableStateOf<String?>(null) }
    var isImportingFile by remember { mutableStateOf(false) }
    var importStatusText by remember { mutableStateOf<String?>(null) }

    var hfUrlInput by remember { mutableStateOf(savedHfUrl) }
    var hfTokenInput by remember { mutableStateOf(savedHfToken) }
    var showHfToken by remember { mutableStateOf(false) }
    var showAdvancedConfig by remember { mutableStateOf(false) }
    var pendingDeleteEntry by remember { mutableStateOf<LocalModelEntry?>(null) }

    LaunchedEffect(savedHfUrl) { hfUrlInput = savedHfUrl }
    LaunchedEffect(savedHfToken) { hfTokenInput = savedHfToken }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        isImportingFile = true
        importStatusText = "Copying model into private storage…"
        viewModel.importLocalModelUri(uri) { result ->
            isImportingFile = false
            importStatusText = result.fold(
                onSuccess = { spec -> "Imported ${spec.displayName}" },
                onFailure = { err -> err.message ?: "Import failed" },
            )
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.Memory,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                    )
                    Text("Local AI Models", style = MaterialTheme.typography.titleLarge)
                }
                if (engineState is LocalEngineState.Loaded) {
                    TextButton(onClick = { viewModel.unloadLocalModel() }) {
                        Text("Unload", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 520.dp)
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                if (crashedModelId != null) {
                    CrashSentinelBanner(
                        crashedModelId = crashedModelId.orEmpty(),
                        onSafeRetry = { viewModel.retryAfterCrashSentinel() },
                        onDismiss = { viewModel.dismissCrashSentinel() },
                    )
                }

                DeviceTelemetryCard(
                    totalRamMb = ramProfile.totalRamMb,
                    availRamMb = ramProfile.availableRamMb,
                    freeStorageBytes = freeStorageBytes,
                    recommendedLabel = "${ramProfile.recommendedBackend.prefValue.uppercase()} · ctx ${ramProfile.recommendedContextTokens}",
                    engineState = engineState,
                )

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Import or discover models on Hugging Face
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Get or Import Model",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    OutlinedTextField(
                        value = repoInput,
                        onValueChange = { repoInput = it },
                        singleLine = true,
                        label = { Text("Model URL or Hugging Face repo") },
                        placeholder = { Text("https://.../model.gguf, hf://..., or org/repo") },
                        textStyle = MaterialTheme.typography.bodySmall,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        LocalModelCatalog.SUGGESTED_HF_REPOS.forEach { repo ->
                            val short = repo.substringAfter('/')
                            val isChosen = repoInput.trim().equals(repo, ignoreCase = true)
                            ChoiceChipPill(
                                label = short,
                                selected = isChosen,
                                onClick = { repoInput = repo },
                            )
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        OutlinedButton(
                            onClick = {
                                if (isSearchingRepo) return@OutlinedButton
                                isSearchingRepo = true
                                repoStatusText = null
                                scope.launch {
                                    when (val outcome = viewModel.submitModelUrlOrRepo(repoInput)) {
                                        is ChatViewModel.ModelInputOutcome.DownloadStarted -> {
                                            repoStatusText = "Started downloading ${outcome.spec.displayName} (${outcome.spec.modelFormat().label})."
                                        }
                                        is ChatViewModel.ModelInputOutcome.RepoBrowsed -> {
                                            repoStatusText = if (outcome.models.isEmpty()) {
                                                "No mobile .gguf/.litertlm/.task files found in ${outcome.repoId}."
                                            } else {
                                                "Found ${outcome.models.size} compatible model file(s)."
                                            }
                                        }
                                        is ChatViewModel.ModelInputOutcome.Error -> {
                                            repoStatusText = outcome.message
                                        }
                                    }
                                    isSearchingRepo = false
                                }
                            },
                            enabled = !isSearchingRepo && repoInput.isNotBlank(),
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (isSearchingRepo) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Fetch / Download", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { importLauncher.launchFilePicker(context, arrayOf("*/*")) },
                            enabled = !isImportingFile,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            if (isImportingFile) {
                                CircularProgressIndicator(modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Default.FolderOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                            Spacer(Modifier.width(6.dp))
                            Text("Import File", maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                    }
                    repoStatusText?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    importStatusText?.let { status ->
                        Text(
                            text = status,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Text(
                    "Available Models (${entries.size})",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )

                entries.forEach { entry ->
                    val workInfo = downloadInfos.firstOrNull { info ->
                        info.tags.contains("model_${entry.spec.id}")
                    }
                    ModelEntryCard(
                        entry = entry,
                        workInfo = workInfo,
                        isSelected = selectedModelId == entry.spec.id,
                        isActiveLoaded = engineState is LocalEngineState.Loaded &&
                            (engineState as LocalEngineState.Loaded).modelId == entry.spec.id,
                        isLoadingThis = engineState is LocalEngineState.Loading &&
                            (engineState as LocalEngineState.Loading).modelId == entry.spec.id,
                        wifiOnlyDownload = wifiOnlyDownload,
                        onDownloadOrResume = { viewModel.startModelDownload(entry.spec) },
                        onPauseDownload = { viewModel.pauseModelDownload(entry.spec.id) },
                        onCancelPartial = { viewModel.cancelAndDeletePartialDownload(entry.spec.id) },
                        onLoadModel = { viewModel.selectAndLoadLocalModel(entry.spec) },
                        onRequestDelete = { pendingDeleteEntry = entry },
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Runtime settings toggle
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAdvancedConfig = !showAdvancedConfig }
                        .padding(vertical = 4.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        "Runtime, Context & Hugging Face Auth",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )
                    Text(
                        if (showAdvancedConfig) "Hide" else "Configure",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }

                AnimatedVisibility(visible = showAdvancedConfig) {
                    LocalRuntimeSettingsSection(
                        backendPref = LocalBackendPref.fromPref(backendPrefRaw),
                        maxContextTokens = maxContextTokens,
                        thinkingEnabled = thinkingEnabled,
                        toolsMode = LocalToolsMode.fromPref(toolsModeRaw),
                        wifiOnlyDownload = wifiOnlyDownload,
                        tempFallback = tempFallback,
                        hfUrlInput = hfUrlInput,
                        onHfUrlChange = { hfUrlInput = it },
                        onSaveHfUrl = { viewModel.setHfBaseUrl(hfUrlInput) },
                        hfTokenInput = hfTokenInput,
                        onHfTokenChange = { hfTokenInput = it },
                        showHfToken = showHfToken,
                        onToggleShowHfToken = { showHfToken = !showHfToken },
                        onSaveHfToken = { viewModel.setHfToken(hfTokenInput) },
                        onBackendSelected = { viewModel.setLocalBackendPref(it) },
                        onContextSelected = { viewModel.setLocalMaxContextTokens(it) },
                        onThinkingToggle = { viewModel.setLocalThinkingEnabled(it) },
                        onToolsModeSelected = { viewModel.setLocalToolsMode(it) },
                        onWifiOnlyToggle = { viewModel.setLocalWifiOnlyDownload(it) },
                        onTempFallbackToggle = { viewModel.setLocalTempFallback(it) },
                    )
                }
            }
        },
        dismissButton = {
            if (!isLocalMode) {
                TextButton(onClick = onDismiss) {
                    Text("Close")
                }
            }
        },
        confirmButton = {
            if (!isLocalMode) {
                Button(
                    onClick = {
                        viewModel.enterLocalMode()
                        onDismiss()
                    },
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text("Use Local Chat")
                }
            } else {
                TextButton(onClick = onDismiss) {
                    Text("Done")
                }
            }
        },
    )

    pendingDeleteEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntry = null },
            shape = RoundedCornerShape(18.dp),
            title = { Text("Delete ${entry.spec.displayName}?") },
            text = {
                Text(
                    "Removes ${DownloadValidator.formatBytes(entry.downloadedBytes)} from private app storage. Your local chat history is preserved.",
                    style = MaterialTheme.typography.bodySmall,
                )
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteEntry = null }) {
                    Text("Cancel")
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.deleteDownloadedModel(entry.spec.id)
                        pendingDeleteEntry = null
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                ) {
                    Text("Delete")
                }
            },
        )
    }
}

/**
 * Confirmation dialog shown when the user starts a multi-gigabyte Hugging Face download
 * over a metered (cellular/hotspot) network while Wi-Fi-only preference is active.
 */
@Composable
fun MeteredDownloadConfirmDialog(
    spec: LocalModelSpec,
    onDismiss: () -> Unit,
    onConfirm: (downloadOverCellularNow: Boolean) -> Unit,
) {
    val sizeText = if (spec.expectedBytes > 0L) DownloadValidator.formatBytes(spec.expectedBytes) else "large model file"
    AlertDialog(
        onDismissRequest = onDismiss,
        shape = RoundedCornerShape(20.dp),
        title = { Text("Metered connection detected") },
        text = {
            Text(
                "${spec.displayName} is ~$sizeText. Download over cellular/metered data now, or queue it until unmetered Wi-Fi is available?",
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        dismissButton = {
            TextButton(onClick = { onConfirm(false) }) {
                Text("Wait for Wi-Fi")
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(true) },
                shape = RoundedCornerShape(10.dp),
            ) {
                Text("Download Now")
            }
        },
    )
}

@Composable
private fun CrashSentinelBanner(
    crashedModelId: String,
    onSafeRetry: () -> Unit,
    onDismiss: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.errorContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.WarningAmber,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onErrorContainer,
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    "Previous model load exited unexpectedly",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onErrorContainer,
                )
            }
            Text(
                "Loading '$crashedModelId' terminated before finishing (likely low device memory). Retry safely on CPU with 2048 context?",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onErrorContainer,
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onSafeRetry,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text("Safe CPU Retry")
                }
                TextButton(onClick = onDismiss) {
                    Text("Dismiss", color = MaterialTheme.colorScheme.onErrorContainer)
                }
            }
        }
    }
}

@Composable
private fun DeviceTelemetryCard(
    totalRamMb: Long,
    availRamMb: Long,
    freeStorageBytes: Long,
    recommendedLabel: String,
    engineState: LocalEngineState,
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Text(
                text = "RAM: ${availRamMb} MB free / ${totalRamMb} MB total  ·  Disk free: ${DownloadValidator.formatBytes(freeStorageBytes)}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = "Recommended runtime: $recommendedLabel",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            val statusLine = when (engineState) {
                is LocalEngineState.Loaded ->
                    "Loaded: ${engineState.displayName} (${engineState.backendUsed}, ctx ${engineState.maxContextTokens})"
                is LocalEngineState.Loading ->
                    "Loading ${engineState.displayName}…"
                is LocalEngineState.Error ->
                    "Engine error: ${engineState.message}"
                LocalEngineState.Unloaded ->
                    "Engine idle, loads on first message or Load button"
            }
            Text(
                text = statusLine,
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.Medium,
                color = if (engineState is LocalEngineState.Error) {
                    MaterialTheme.colorScheme.error
                } else {
                    MaterialTheme.colorScheme.primary
                },
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ModelEntryCard(
    entry: LocalModelEntry,
    workInfo: WorkInfo?,
    isSelected: Boolean,
    isActiveLoaded: Boolean,
    isLoadingThis: Boolean,
    wifiOnlyDownload: Boolean,
    onDownloadOrResume: () -> Unit,
    onPauseDownload: () -> Unit,
    onCancelPartial: () -> Unit,
    onLoadModel: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val workState = workInfo?.state
    val isDownloading = workState == WorkInfo.State.RUNNING ||
        workState == WorkInfo.State.ENQUEUED ||
        workState == WorkInfo.State.BLOCKED

    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (isActiveLoaded || isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            text = entry.spec.displayName,
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                        if (isActiveLoaded) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Active model",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    Text(
                        text = if (entry.spec.isLocalImport) {
                            "Imported file · ${entry.spec.fileName}"
                        } else {
                            "${entry.spec.repoId} · ${entry.spec.fileName}"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                Spacer(Modifier.width(8.dp))

                RamFitBadge(ramFit = entry.ramFit)
            }

            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                MetaTag(entry.spec.modelFormat().label)
                val displayBytes = when {
                    entry.status == ModelInstallStatus.INSTALLED -> entry.downloadedBytes
                    entry.spec.expectedBytes > 0L -> entry.spec.expectedBytes
                    else -> entry.downloadedBytes
                }
                if (displayBytes > 0L) {
                    MetaTag(DownloadValidator.formatBytes(displayBytes))
                }
                if (entry.spec.supportsThinking) MetaTag("Thinking")
                if (entry.spec.supportsVision) MetaTag("Vision")
                MetaTag("~${entry.spec.estimatedRuntimeRamMb} MB RAM")
            }

            if (isDownloading) {
                val dlBytes = workInfo.progress.getLong(HfModelDownloadWorker.KEY_DOWNLOADED_BYTES, entry.downloadedBytes)
                val totalBytes = workInfo.progress.getLong(HfModelDownloadWorker.KEY_TOTAL_BYTES, entry.spec.expectedBytes)
                val percent = workInfo.progress.getInt(HfModelDownloadWorker.KEY_PERCENT, 0)
                val stage = workInfo.progress.getString(HfModelDownloadWorker.KEY_STAGE) ?: "queued"

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (workState == WorkInfo.State.ENQUEUED || workState == WorkInfo.State.BLOCKED) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = if (wifiOnlyDownload) "Queued (waiting for Wi-Fi / storage)…" else "Queued…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else if (stage == "verifying") {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        Text(
                            text = "Verifying SHA-256 checksum…",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    } else {
                        if (totalBytes > 0L) {
                            LinearProgressIndicator(
                                progress = { (percent / 100f).coerceIn(0f, 1f) },
                                modifier = Modifier.fillMaxWidth(),
                            )
                        } else {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                        val progressText = if (totalBytes > 0L) {
                            "${DownloadValidator.formatBytes(dlBytes)} / ${DownloadValidator.formatBytes(totalBytes)} ($percent%)"
                        } else {
                            "${DownloadValidator.formatBytes(dlBytes)} downloaded"
                        }
                        Text(
                            text = progressText,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = onPauseDownload,
                            shape = RoundedCornerShape(8.dp),
                        ) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Pause")
                        }
                        TextButton(onClick = onCancelPartial) {
                            Text("Cancel")
                        }
                    }
                }
            } else {
                if (workState == WorkInfo.State.FAILED) {
                    val err = workInfo.outputData.getString(HfModelDownloadWorker.KEY_ERROR)
                    if (!err.isNullOrBlank() && err != "Paused") {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error,
                        )
                    }
                }

                when (entry.status) {
                    ModelInstallStatus.INSTALLED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Button(
                                onClick = onLoadModel,
                                enabled = !isLoadingThis && !isActiveLoaded,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                if (isLoadingThis) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(14.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text("Loading…")
                                } else if (isActiveLoaded) {
                                    Text("Active")
                                } else {
                                    Text(if (isSelected) "Load Model" else "Select & Load")
                                }
                            }
                            IconButton(onClick = onRequestDelete) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete model",
                                    tint = MaterialTheme.colorScheme.error,
                                )
                            }
                        }
                    }

                    ModelInstallStatus.PARTIAL -> {
                        Text(
                            text = "Paused: ${DownloadValidator.formatBytes(entry.downloadedBytes)} saved",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = onDownloadOrResume,
                                shape = RoundedCornerShape(10.dp),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resume")
                            }
                            TextButton(onClick = onCancelPartial) {
                                Text("Discard")
                            }
                        }
                    }

                    ModelInstallStatus.NOT_INSTALLED -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (!entry.spec.isLocalImport) {
                                OutlinedButton(
                                    onClick = onDownloadOrResume,
                                    shape = RoundedCornerShape(10.dp),
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(6.dp))
                                    Text("Download")
                                }
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }
                            if (!entry.spec.isStarterPreset) {
                                IconButton(onClick = onRequestDelete) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Remove model",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun RamFitBadge(ramFit: RamFit) {
    val (bg, fg) = when (ramFit) {
        RamFit.RECOMMENDED -> MaterialTheme.colorScheme.secondaryContainer to MaterialTheme.colorScheme.onSecondaryContainer
        RamFit.TIGHT -> MaterialTheme.colorScheme.tertiaryContainer to MaterialTheme.colorScheme.onTertiaryContainer
        RamFit.TOO_LARGE -> MaterialTheme.colorScheme.errorContainer to MaterialTheme.colorScheme.onErrorContainer
    }
    Surface(shape = RoundedCornerShape(8.dp), color = bg) {
        Text(
            text = ramFit.label,
            style = MaterialTheme.typography.labelSmall,
            color = fg,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
        )
    }
}

@Composable
private fun MetaTag(text: String) {
    Surface(
        shape = RoundedCornerShape(6.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp),
        )
    }
}

@Composable
private fun ChoiceChipPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(9.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier
            .clip(RoundedCornerShape(9.dp))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun LocalRuntimeSettingsSection(
    backendPref: LocalBackendPref,
    maxContextTokens: Int,
    thinkingEnabled: Boolean,
    toolsMode: LocalToolsMode,
    wifiOnlyDownload: Boolean,
    tempFallback: Boolean,
    hfUrlInput: String,
    onHfUrlChange: (String) -> Unit,
    onSaveHfUrl: () -> Unit,
    hfTokenInput: String,
    onHfTokenChange: (String) -> Unit,
    showHfToken: Boolean,
    onToggleShowHfToken: () -> Unit,
    onSaveHfToken: () -> Unit,
    onBackendSelected: (LocalBackendPref) -> Unit,
    onContextSelected: (Int) -> Unit,
    onThinkingToggle: (Boolean) -> Unit,
    onToolsModeSelected: (LocalToolsMode) -> Unit,
    onWifiOnlyToggle: (Boolean) -> Unit,
    onTempFallbackToggle: (Boolean) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Inference Backend", style = MaterialTheme.typography.labelMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LocalBackendPref.entries.forEach { pref ->
                ChoiceChipPill(
                    label = pref.label,
                    selected = backendPref == pref,
                    onClick = { onBackendSelected(pref) },
                )
            }
        }

        Text("Context Window (KV Cache RAM)", style = MaterialTheme.typography.labelMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(1024, 2048, 4096).forEach { ctx ->
                val label = if (ctx == 2048) "2048 (Rec)" else "$ctx"
                ChoiceChipPill(
                    label = label,
                    selected = maxContextTokens == ctx,
                    onClick = { onContextSelected(ctx) },
                )
            }
        }

        Text("Phone Tools (Local Model)", style = MaterialTheme.typography.labelMedium)
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            LocalToolsMode.entries.forEach { mode ->
                ChoiceChipPill(
                    label = mode.label,
                    selected = toolsMode == mode,
                    onClick = { onToolsModeSelected(mode) },
                )
            }
        }

        ToggleRow(
            title = "Show Thinking Process",
            subtitle = "Gemma 4 thought tokens (off = lower latency)",
            checked = thinkingEnabled,
            onCheckedChange = onThinkingToggle,
        )
        ToggleRow(
            title = "Wi-Fi Only Model Downloads",
            subtitle = "Pause large multi-GB transfers on cellular",
            checked = wifiOnlyDownload,
            onCheckedChange = onWifiOnlyToggle,
        )
        ToggleRow(
            title = "Offline Temp-Chat Fallback",
            subtitle = "Use loaded local model when cloud server is offline",
            checked = tempFallback,
            onCheckedChange = onTempFallbackToggle,
        )

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("HF Base URL / Mirror", style = MaterialTheme.typography.labelMedium)
                Text(
                    "Save",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onSaveHfUrl),
                )
            }
            OutlinedTextField(
                value = hfUrlInput,
                onValueChange = onHfUrlChange,
                singleLine = true,
                placeholder = { Text(LocalModelCatalog.DEFAULT_HF_BASE_URL) },
                textStyle = MaterialTheme.typography.bodySmall,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("HF Read Token (Gated Repos Only)", style = MaterialTheme.typography.labelMedium)
                Text(
                    "Save",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.clickable(onClick = onSaveHfToken),
                )
            }
            OutlinedTextField(
                value = hfTokenInput,
                onValueChange = onHfTokenChange,
                singleLine = true,
                visualTransformation = if (showHfToken) VisualTransformation.None else PasswordVisualTransformation(),
                trailingIcon = {
                    IconButton(onClick = onToggleShowHfToken, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (showHfToken) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                            contentDescription = if (showHfToken) "Hide token" else "Show token",
                            modifier = Modifier.size(18.dp),
                        )
                    }
                },
                placeholder = { Text("hf_… (never forwarded to CDN hosts)") },
                textStyle = MaterialTheme.typography.bodySmall,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
