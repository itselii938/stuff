package com.yilai.ai.ui.settings

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.ui.window.DialogProperties
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffSettingsIconTile
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.work.WorkInfo
import com.yilai.ai.bluetooth.BleProtocol
import com.yilai.ai.bluetooth.HttpAiClient
import com.yilai.ai.data.local.DownloadValidator
import com.yilai.ai.data.local.HfModelDownloadWorker
import com.yilai.ai.data.local.LocalEngineState
import com.yilai.ai.data.local.LocalModelEntry
import com.yilai.ai.data.local.ModelInstallStatus
import com.yilai.ai.data.voice.WhisperEngine
import com.yilai.ai.data.voice.WhisperModelDownloader
import com.yilai.ai.ui.ChatViewModel
import kotlinx.coroutines.launch

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsDialog(
    onDismiss: () -> Unit,
    viewModel: ChatViewModel,
) {
    val memoryOn by viewModel.memoryEnabled.collectAsStateWithLifecycle(initialValue = true)
    val textingMode by viewModel.textingMode.collectAsStateWithLifecycle(initialValue = false)
    val username by viewModel.username.collectAsStateWithLifecycle()
    val usage by viewModel.usage.collectAsStateWithLifecycle()
    val transportPref by viewModel.transportPreference.collectAsStateWithLifecycle(initialValue = "ble")
    val isLocalMode by viewModel.isLocalMode.collectAsStateWithLifecycle()
    val localEngineState by viewModel.localEngineState.collectAsStateWithLifecycle()
    val localModelEntries by viewModel.localModelEntries.collectAsStateWithLifecycle()
    val localDownloadInfos by viewModel.localDownloadInfos.collectAsStateWithLifecycle()
    val selectedLocalModelId by viewModel.localModelId.collectAsStateWithLifecycle(initialValue = "")
    val accountDevices by viewModel.accountDevices.collectAsStateWithLifecycle()
    val isLoadingDevices by viewModel.isLoadingDevices.collectAsStateWithLifecycle()
    val remoteCatalog by viewModel.remoteModelCatalog.collectAsStateWithLifecycle()
    val selectedRemoteRouteId by viewModel.selectedRemoteRouteId.collectAsStateWithLifecycle()
    val workerLinked by viewModel.workerLinkedSameAccount.collectAsStateWithLifecycle()
    val updatesState by viewModel.appUpdatesCheckState.collectAsStateWithLifecycle()
    val activeUpdateBanner by viewModel.appUpdateBanner.collectAsStateWithLifecycle()
    val voiceModelState by WhisperModelDownloader.state.collectAsState()
    val settingsContext = LocalContext.current

    val scope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current
    var resumeTick by remember { mutableIntStateOf(0) }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                resumeTick++
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }
    var modelUrlInput by remember { mutableStateOf("") }
    var isSubmittingUrl by remember { mutableStateOf(false) }
    var urlStatusMessage by remember { mutableStateOf<String?>(null) }
    var urlStatusError by remember { mutableStateOf(false) }
    var pendingDeleteEntry by remember { mutableStateOf<LocalModelEntry?>(null) }

    var keyInput by remember { mutableStateOf("") }
    var showKey by remember { mutableStateOf(false) }
    val savedKey by viewModel.deepSeekKey.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(savedKey) { keyInput = savedKey ?: "" }

    var updateUrl by remember { mutableStateOf("") }
    val savedUpdateUrl by viewModel.updateBaseUrl.collectAsStateWithLifecycle(initialValue = null)
    LaunchedEffect(savedUpdateUrl) { updateUrl = savedUpdateUrl ?: "" }

    LaunchedEffect(Unit) {
        viewModel.fetchUsage()
        viewModel.checkForAppUpdates()
        if (username != null) {
            viewModel.fetchAccountDevices()
            viewModel.refreshRemoteModelCatalog()
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false),
        modifier = Modifier
            .fillMaxWidth(0.94f)
            .widthIn(max = 520.dp),
        shape = RoundedCornerShape(22.dp),
        containerColor = MaterialTheme.colorScheme.surface,
        title = {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text("Settings", style = MaterialTheme.typography.titleLarge)
                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.secondaryContainer,
                ) {
                    Text(
                        text = username ?: if (isLocalMode) "Local" else "Guest",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                // Live transport switcher (no app restart needed).
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        "Connection",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        listOf("ble" to "Bluetooth", "http" to "Internet", "local" to "Local (On-Device)").forEach { (value, label) ->
                            val selected = transportPref == value
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (selected) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        if (transportPref != value) {
                                            viewModel.setTransportPreference(value)
                                        }
                                    },
                            ) {
                                Text(
                                    label,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary
                                    else MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                )
                            }
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            StuffSettingsIconTile(icon = Icons.Default.RecordVoiceOver)
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    "Voice (whisper.cpp)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    when {
                                        voiceModelState.running ->
                                            "Downloading ${(voiceModelState.progress * 100).toInt()}%"
                                        voiceModelState.error != null -> voiceModelState.error!!
                                        voiceModelState.ready -> "Offline dictation ready"
                                        else -> "One-time download, runs on device"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (voiceModelState.error != null) MaterialTheme.colorScheme.error
                                    else MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            if (!voiceModelState.ready) {
                                TextButton(
                                    onClick = { WhisperModelDownloader.start(settingsContext) },
                                    enabled = !voiceModelState.running,
                                ) {
                                    Text(if (voiceModelState.running) "Downloading" else "Download")
                                }
                            }
                        }
                    }

                    LaunchedEffect(resumeTick) { WhisperModelDownloader.refresh(settingsContext) }

                    val installedCount = localModelEntries.count {
                        it.status == ModelInstallStatus.INSTALLED
                    }
                    val localSubtitle = when (val eng = localEngineState) {
                        is LocalEngineState.Loaded -> "Active: ${eng.displayName} (${eng.backendUsed})"
                        is LocalEngineState.Loading -> "Loading ${eng.displayName}…"
                        is LocalEngineState.Error -> "Error: ${eng.message}"
                        LocalEngineState.Unloaded -> if (installedCount > 0) {
                            "$installedCount model(s) installed · Select below to use"
                        } else {
                            "Paste a .gguf / .litertlm URL or download below"
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(12.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.weight(1f),
                                ) {
                                    StuffSettingsIconTile(icon = Icons.Default.Memory)
                                    Spacer(Modifier.width(10.dp))
                                    Column {
                                        Text(
                                            "Local Models (.gguf & .litertlm)",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                        Text(
                                            localSubtitle,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                                if (localEngineState is LocalEngineState.Loaded) {
                                    TextButton(onClick = { viewModel.unloadLocalModel() }) {
                                        Text("Unload")
                                    }
                                }
                            }

                            OutlinedTextField(
                                value = modelUrlInput,
                                onValueChange = {
                                    modelUrlInput = it
                                    if (urlStatusMessage != null) urlStatusMessage = null
                                },
                                singleLine = true,
                                label = { Text("Paste model URL or HF repo") },
                                placeholder = { Text("https://.../model.gguf or hf://org/repo/file.gguf") },
                                textStyle = MaterialTheme.typography.bodySmall,
                                trailingIcon = {
                                    if (modelUrlInput.isNotEmpty()) {
                                        IconButton(onClick = { modelUrlInput = "" }) {
                                            Icon(
                                                imageVector = Icons.Default.Close,
                                                contentDescription = "Clear URL",
                                                modifier = Modifier.size(16.dp),
                                            )
                                        }
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier.fillMaxWidth(),
                            )

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Button(
                                    onClick = {
                                        if (isSubmittingUrl) return@Button
                                        isSubmittingUrl = true
                                        urlStatusMessage = null
                                        scope.launch {
                                            when (val outcome = viewModel.submitModelUrlOrRepo(modelUrlInput)) {
                                                is ChatViewModel.ModelInputOutcome.DownloadStarted -> {
                                                    modelUrlInput = ""
                                                    urlStatusError = false
                                                    urlStatusMessage = "Downloading ${outcome.spec.displayName} (${outcome.spec.modelFormat().label})."
                                                }
                                                is ChatViewModel.ModelInputOutcome.RepoBrowsed -> {
                                                    urlStatusError = outcome.models.isEmpty()
                                                    urlStatusMessage = "Found ${outcome.models.size} model(s) in ${outcome.repoId}."
                                                }
                                                is ChatViewModel.ModelInputOutcome.Error -> {
                                                    urlStatusError = true
                                                    urlStatusMessage = outcome.message
                                                }
                                            }
                                            isSubmittingUrl = false
                                        }
                                    },
                                    enabled = !isSubmittingUrl && modelUrlInput.isNotBlank(),
                                    shape = RoundedCornerShape(10.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    if (isSubmittingUrl) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(14.dp),
                                            strokeWidth = 2.dp,
                                            color = MaterialTheme.colorScheme.onPrimary,
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Checking…")
                                    } else {
                                        Icon(
                                            imageVector = Icons.Default.CloudDownload,
                                            contentDescription = null,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(Modifier.width(6.dp))
                                        Text("Download URL / Repo")
                                    }
                                }
                            }

                            urlStatusMessage?.let { msg ->
                                Text(
                                    text = msg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (urlStatusError) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.primary
                                    },
                                )
                            }

                            val sortedEntries = remember(localModelEntries, selectedLocalModelId, localEngineState) {
                                val loadedId = (localEngineState as? LocalEngineState.Loaded)?.modelId
                                localModelEntries.sortedWith(
                                    compareByDescending<LocalModelEntry> { it.spec.id == loadedId }
                                        .thenByDescending { it.status == ModelInstallStatus.INSTALLED && it.spec.id == selectedLocalModelId }
                                        .thenByDescending { it.status == ModelInstallStatus.INSTALLED }
                                        .thenByDescending { it.status == ModelInstallStatus.PARTIAL }
                                        .thenByDescending { !it.spec.isStarterPreset },
                                )
                            }

                            sortedEntries.take(6).forEach { entry ->
                                val workInfo = localDownloadInfos.firstOrNull { info ->
                                    info.tags.contains("model_${entry.spec.id}")
                                }
                                SettingsLocalModelRow(
                                    entry = entry,
                                    workInfo = workInfo,
                                    isSelected = selectedLocalModelId == entry.spec.id,
                                    isActiveLoaded = localEngineState is LocalEngineState.Loaded &&
                                        (localEngineState as LocalEngineState.Loaded).modelId == entry.spec.id,
                                    isLoadingThis = localEngineState is LocalEngineState.Loading &&
                                        (localEngineState as LocalEngineState.Loading).modelId == entry.spec.id,
                                    onUse = { viewModel.selectAndLoadLocalModel(entry.spec) },
                                    onDownloadOrResume = { viewModel.startModelDownload(entry.spec) },
                                    onPause = { viewModel.pauseModelDownload(entry.spec.id) },
                                    onRequestDelete = { pendingDeleteEntry = entry },
                                )
                            }

                            OutlinedButton(
                                onClick = {
                                    onDismiss()
                                    viewModel.openLocalModelsSheet()
                                },
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 36.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = null,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    "Browse HF Repos & Settings",
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Masked DeepSeek API key field with visibility toggle.
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "DeepSeek API key",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Save",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { viewModel.setDeepSeekKey(keyInput) },
                        )
                    }
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        singleLine = true,
                        visualTransformation = if (showKey) VisualTransformation.None else PasswordVisualTransformation(),
                        trailingIcon = {
                            IconButton(
                                onClick = { showKey = !showKey },
                                modifier = Modifier.size(36.dp),
                            ) {
                                Icon(
                                    imageVector = if (showKey) Icons.Default.VisibilityOff else Icons.Default.Visibility,
                                    contentDescription = if (showKey) "Hide API key" else "Show API key",
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        },
                        placeholder = { Text("sk-… (blank uses server default)") },
                        textStyle = MaterialTheme.typography.bodySmall,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // Update / custom server URL
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "Server URL",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Save",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.clickable { viewModel.setUpdateBaseUrl(updateUrl) },
                        )
                    }
                    OutlinedTextField(
                        value = updateUrl,
                        onValueChange = { updateUrl = it },
                        singleLine = true,
                        placeholder = { Text(HttpAiClient.DEFAULT_BASE_URL) },
                        textStyle = MaterialTheme.typography.bodySmall,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                // In-app OTA updates for ShallowSeek and AI Worker (if installed)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            "App updates",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            text = if (updatesState.checking) "Checking…" else "Check",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier
                                .padding(start = 8.dp)
                                .clickable(enabled = !updatesState.checking) { viewModel.checkForAppUpdates() },
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val ssUpd = updatesState.shallowSeekUpdate
                            val workerUpd = updatesState.workerUpdate
                            val isDl = activeUpdateBanner?.stage == com.yilai.ai.ui.UpdateBannerStage.DOWNLOADING
                            val stores = remember(updatesState.workerInstalledVersion, resumeTick) {
                                viewModel.currentStoreAvailability()
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                    Text(
                                        text = "ShallowSeek v${updatesState.shallowSeekInstalledVersion.ifBlank { "?" }}",
                                        style = MaterialTheme.typography.bodySmall,
                                        fontWeight = FontWeight.Medium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (ssUpd != null) "v${ssUpd.versionName} available" else if (updatesState.hasChecked) "Up to date" else "Tap Check for latest",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (ssUpd != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                if (ssUpd != null) {
                                    if (stores.hasWorker) {
                                        Button(
                                            enabled = !isDl,
                                            onClick = {
                                                viewModel.startAppUpdates(listOf(ssUpd))
                                                onDismiss()
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                                        ) {
                                            Text("Update", style = MaterialTheme.typography.labelMedium)
                                        }
                                    } else if (stores.hasPlayStore) {
                                        OutlinedButton(
                                            onClick = {
                                                viewModel.openAppStore("play")
                                                onDismiss()
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                                        ) {
                                            Text("Play Store", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }

                            if (!stores.hasWorker) {
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    Text(
                                        text = "Install AI Worker for background tools, SMS/calls/app access & direct in-app updates.",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        if (stores.hasAppStore) {
                                            Button(
                                                onClick = {
                                                    viewModel.openAppStore("full")
                                                    onDismiss()
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                                            ) {
                                                Text("Open App Store", style = MaterialTheme.typography.labelMedium)
                                            }
                                        } else if (stores.hasAppStoreLite) {
                                            Button(
                                                onClick = {
                                                    viewModel.openAppStore("lite")
                                                    onDismiss()
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                                            ) {
                                                Text("Open App Store Lite", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                        if (!stores.hasAppStore) {
                                            OutlinedButton(
                                                enabled = !isDl,
                                                onClick = {
                                                    viewModel.saveAppStoreToDownloads()
                                                    onDismiss()
                                                },
                                                shape = RoundedCornerShape(8.dp),
                                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                                modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                                            ) {
                                                Text("Save AppStore.apk", style = MaterialTheme.typography.labelMedium)
                                            }
                                        }
                                    }
                                }
                            }

                            updatesState.workerInstalledVersion?.let { workerVer ->
                                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f))
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                        Text(
                                            text = "AI Worker v$workerVer",
                                            style = MaterialTheme.typography.bodySmall,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                        Text(
                                            text = if (workerUpd != null) "v${workerUpd.versionName} available" else if (updatesState.hasChecked) "Up to date" else "Installed",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = if (workerUpd != null) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    if (workerUpd != null) {
                                        Button(
                                            enabled = !isDl,
                                            onClick = {
                                                viewModel.startAppUpdates(listOf(workerUpd))
                                                onDismiss()
                                            },
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                            modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                                        ) {
                                            Text("Update", style = MaterialTheme.typography.labelMedium)
                                        }
                                    }
                                }
                            }

                            if (ssUpd != null && workerUpd != null) {
                                OutlinedButton(
                                    enabled = !isDl,
                                    onClick = {
                                        viewModel.startAppUpdates(listOf(workerUpd, ssUpd))
                                        onDismiss()
                                    },
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .defaultMinSize(minHeight = 34.dp),
                                ) {
                                    Text("Update Both (Worker first)", style = MaterialTheme.typography.labelMedium)
                                }
                            }

                            updatesState.statusMessage?.let { msg ->
                                if (ssUpd == null && workerUpd == null) {
                                    Text(
                                        text = msg,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    }
                }

                if (username != null) {
                    if (transportPref == "ble") {
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    "Remote & Peer Models (BLE)",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    "Refresh",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.clickable { viewModel.refreshRemoteModelCatalog() },
                                )
                            }

                            if (!workerLinked) {
                                Text(
                                    "AI Worker must be installed and synced to $username on both devices to use another device's models.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.error,
                                )
                            }

                            val cloudSelected = !selectedRemoteRouteId.startsWith("peer:")
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (cloudSelected) {
                                    MaterialTheme.colorScheme.primaryContainer
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHighest
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { viewModel.setRemoteModelRoute("") },
                            ) {
                                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                    Text(
                                        "ShallowSeek (Cloud Default)",
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    val cloudInfo = remoteCatalog.firstOrNull { it.provider != "peer_ble" }
                                    Text(
                                        cloudInfo?.unavailableReason ?: "Uses cloud inference when Mac has internet",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }

                            val peerOptions = remoteCatalog.filter { it.provider == "peer_ble" }
                            if (peerOptions.isEmpty()) {
                                Text(
                                    "No other same-account devices with local models are connected to the Mac over Bluetooth right now.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                peerOptions.forEach { opt ->
                                    val chosen = selectedRemoteRouteId == opt.routeId
                                    Surface(
                                        shape = RoundedCornerShape(10.dp),
                                        color = if (chosen) {
                                            MaterialTheme.colorScheme.primaryContainer
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable(enabled = workerLinked) {
                                                viewModel.setRemoteModelRoute(opt.routeId)
                                            },
                                    ) {
                                        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp)) {
                                            Text(
                                                "${opt.peerDeviceName ?: "Peer"} · ${opt.displayName}",
                                                style = MaterialTheme.typography.bodyMedium,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Text(
                                                if (opt.busy) "Busy · Running another turn"
                                                else "Bluetooth Offline · Runs on ${opt.peerDeviceName ?: "other device"}",
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    // Account & Signed-in devices section
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(
                                "Account devices ($username)",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                if (isLoadingDevices) "Refreshing…" else "Refresh",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .padding(start = 8.dp)
                                    .clickable { viewModel.fetchAccountDevices() },
                            )
                        }

                        val displayDevices = if (accountDevices.isNotEmpty()) {
                            accountDevices
                        } else {
                            listOf(
                                BleProtocol.AccountDevice(
                                    id = viewModel.currentDeviceId,
                                    alias = viewModel.currentDeviceName,
                                    systemName = viewModel.currentDeviceName,
                                    platform = "android",
                                    online = true,
                                    lastSeen = System.currentTimeMillis() / 1000.0,
                                    isCurrent = true,
                                ),
                            )
                        }

                        val context = LocalContext.current
                        var renameTarget by remember { mutableStateOf<BleProtocol.AccountDevice?>(null) }
                        var renameDraft by remember { mutableStateOf("") }

                        renameTarget?.let { targetDev ->
                            AlertDialog(
                                onDismissRequest = { renameTarget = null },
                                title = { Text("Rename device") },
                                text = {
                                    OutlinedTextField(
                                        value = renameDraft,
                                        onValueChange = { renameDraft = it },
                                        label = { Text("Device nickname") },
                                        singleLine = true,
                                        modifier = Modifier.fillMaxWidth(),
                                    )
                                },
                                confirmButton = {
                                    Button(
                                        enabled = renameDraft.isNotBlank(),
                                        onClick = {
                                            viewModel.renameDevice(targetDev.id, renameDraft)
                                            renameTarget = null
                                        },
                                    ) { Text("Save") }
                                },
                                dismissButton = {
                                    TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
                                },
                            )
                        }

                        displayDevices.forEach { dev ->
                            val isThisDevice = dev.isCurrent || dev.id == viewModel.currentDeviceId
                            val isMacHost = dev.platform.equals("macos", ignoreCase = true)
                            val title = dev.alias.ifBlank { dev.name.ifBlank { dev.systemName.ifBlank { dev.id } } }
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 12.dp, vertical = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(7.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    if (dev.online || isThisDevice) Color(0xFF4ADE80)
                                                    else MaterialTheme.colorScheme.outline,
                                                ),
                                        )
                                        Text(
                                            text = title,
                                            style = MaterialTheme.typography.bodyMedium,
                                            fontWeight = FontWeight.Medium,
                                            color = MaterialTheme.colorScheme.onSurface,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (isThisDevice) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.primaryContainer,
                                            ) {
                                                Text(
                                                    text = "This device",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        } else if (isMacHost) {
                                            Surface(
                                                shape = RoundedCornerShape(6.dp),
                                                color = MaterialTheme.colorScheme.secondaryContainer,
                                            ) {
                                                Text(
                                                    text = "Mac Bridge",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                                    maxLines = 1,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                                )
                                            }
                                        }
                                        Spacer(Modifier.weight(1f, fill = true))
                                        IconButton(
                                            onClick = {
                                                renameTarget = dev
                                                renameDraft = title
                                            },
                                            modifier = Modifier.size(28.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = "Rename device",
                                                modifier = Modifier.size(16.dp),
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                            )
                                        }
                                        if (!isMacHost) {
                                            TextButton(
                                                onClick = {
                                                    if (isThisDevice) {
                                                        viewModel.logout()
                                                        onDismiss()
                                                    } else {
                                                        viewModel.signOutDevice(dev.id)
                                                    }
                                                },
                                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                                modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 28.dp),
                                            ) {
                                                Text(
                                                    "Sign out",
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.error,
                                                    maxLines = 1,
                                                )
                                            }
                                        }
                                    }
                                    val sub = buildString {
                                        append(dev.platform.replaceFirstChar { it.uppercase() })
                                        if (dev.online || isThisDevice) {
                                            append(" · Online")
                                        } else if (dev.lastSeen > 0) {
                                            val minsAgo = ((System.currentTimeMillis() / 1000.0 - dev.lastSeen) / 60).toInt().coerceAtLeast(1)
                                            val pretty = when {
                                                minsAgo < 60 -> "${minsAgo}m ago"
                                                minsAgo < 1440 -> "${minsAgo / 60}h ago"
                                                else -> "${minsAgo / 1440}d ago"
                                            }
                                            append(" · Last seen $pretty")
                                        }
                                        if (dev.capabilities.isNotEmpty()) {
                                            append(" · ${dev.capabilities.size} actions")
                                        }
                                        val missingCount = dev.permissions?.missing?.size ?: 0
                                        if (missingCount > 0) {
                                            append(" · $missingCount perms off")
                                        }
                                    }
                                    Text(
                                        text = sub,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }
                        }
                    }

                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                    Text(
                        "Usage limits",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                    )

                    val limits = usage
                    if (limits == null) {
                        Text(
                            "Usage will sync when connected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    } else {
                        UsageRow(
                            label = "Hourly limit",
                            used = limits.fiveHourTokens,
                            limit = limits.fiveHourLimit,
                            resetInSeconds = limits.fiveHourResetIn,
                        )
                        UsageRow(
                            label = "Weekly limit",
                            used = limits.weekTokens,
                            limit = limits.weekLimit,
                            resetInSeconds = limits.weekResetIn,
                        )
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                val permSummary = remember(accountDevices, resumeTick) { viewModel.summarizeLocalPermissions() }
                val workerInstalled = remember(updatesState.workerInstalledVersion, resumeTick) { viewModel.isWorkerInstalled }
                val permContext = LocalContext.current
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "ShallowSeek permissions",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "${permSummary.granted.size} granted" +
                                if (permSummary.missing.isNotEmpty()) " · Missing: ${permSummary.missing.take(3).joinToString(", ")}${if (permSummary.missing.size > 3) "…" else ""}" else " · All core permissions active",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                    OutlinedButton(
                        onClick = {
                            val appSettings = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.parse("package:${permContext.packageName}")
                            }
                            runCatching { permContext.startActivity(appSettings) }
                        },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                        modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 34.dp),
                    ) {
                        Text("Manage", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }

                if (workerInstalled) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "AI Worker permissions",
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                "Manage always-on background & system controls",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.openWorkerPermissions() },
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 34.dp),
                        ) {
                            Text("Open", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                        }
                    }
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Memory",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "Remember information across chats",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = memoryOn,
                        onCheckedChange = { viewModel.setMemoryEnabled(it) },
                    )
                }

                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            "Texting layout",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            "What it sounds like",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Switch(
                        checked = textingMode,
                        onCheckedChange = { viewModel.setTextingMode(it) },
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    viewModel.setDeepSeekKey(keyInput)
                    if (updateUrl != (savedUpdateUrl ?: "")) {
                        viewModel.setUpdateBaseUrl(updateUrl)
                    }
                    onDismiss()
                },
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Done")
            }
        },
    )

    pendingDeleteEntry?.let { entry ->
        AlertDialog(
            onDismissRequest = { pendingDeleteEntry = null },
            shape = RoundedCornerShape(18.dp),
            title = { Text("Delete ${entry.spec.displayName}?") },
            text = {
                val removedSize = entry.downloadedBytes.takeIf { it > 0L }
                    ?.let { DownloadValidator.formatBytes(it) }
                Text(
                    text = if (removedSize != null) {
                        "Removes $removedSize from device storage. Local chat history stays intact."
                    } else {
                        "Removes ${entry.spec.displayName} from your local model list."
                    },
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

@Composable
private fun SettingsLocalModelRow(
    entry: LocalModelEntry,
    workInfo: WorkInfo?,
    isSelected: Boolean,
    isActiveLoaded: Boolean,
    isLoadingThis: Boolean,
    onUse: () -> Unit,
    onDownloadOrResume: () -> Unit,
    onPause: () -> Unit,
    onRequestDelete: () -> Unit,
) {
    val workState = workInfo?.state
    val isDownloading = workState == WorkInfo.State.RUNNING ||
        workState == WorkInfo.State.ENQUEUED ||
        workState == WorkInfo.State.BLOCKED

    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (isActiveLoaded || isSelected) {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(5.dp),
                    ) {
                        Text(
                            text = entry.spec.displayName,
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false),
                        )
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                        ) {
                            Text(
                                text = entry.spec.modelFormat().label,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp),
                            )
                        }
                        if (isActiveLoaded) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Active",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(14.dp),
                            )
                        }
                    }
                    val sizeBytes = when {
                        entry.status == ModelInstallStatus.INSTALLED -> entry.downloadedBytes
                        entry.spec.expectedBytes > 0L -> entry.spec.expectedBytes
                        else -> entry.downloadedBytes
                    }
                    val sub = buildString {
                        if (sizeBytes > 0L) append(DownloadValidator.formatBytes(sizeBytes))
                        if (entry.spec.repoId.isNotBlank() && !entry.spec.isLocalImport) {
                            if (isNotEmpty()) append(" · ")
                            append(entry.spec.repoId)
                        }
                    }
                    if (sub.isNotBlank()) {
                        Text(
                            text = sub,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            if (isDownloading) {
                val dl = workInfo.progress.getLong(HfModelDownloadWorker.KEY_DOWNLOADED_BYTES, entry.downloadedBytes)
                val tot = workInfo.progress.getLong(HfModelDownloadWorker.KEY_TOTAL_BYTES, entry.spec.expectedBytes)
                val pct = workInfo.progress.getInt(HfModelDownloadWorker.KEY_PERCENT, 0)
                if (tot > 0L) {
                    LinearProgressIndicator(
                        progress = { (pct / 100f).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = if (tot > 0L) {
                            "${DownloadValidator.formatBytes(dl)} / ${DownloadValidator.formatBytes(tot)} ($pct%)"
                        } else {
                            "${DownloadValidator.formatBytes(dl)} downloaded"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        TextButton(onClick = onPause) {
                            Icon(Icons.Default.Pause, contentDescription = null, modifier = Modifier.size(14.dp))
                            Spacer(Modifier.width(3.dp))
                            Text("Pause")
                        }
                        IconButton(onClick = onRequestDelete, modifier = Modifier.size(32.dp)) {
                            Icon(
                                imageVector = Icons.Default.DeleteOutline,
                                contentDescription = "Cancel & delete",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            } else {
                if (workState == WorkInfo.State.FAILED) {
                    val err = workInfo.outputData.getString(HfModelDownloadWorker.KEY_ERROR)
                    if (!err.isNullOrBlank() && err != "Paused") {
                        Text(
                            text = err,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    when (entry.status) {
                        ModelInstallStatus.INSTALLED -> {
                            Button(
                                onClick = onUse,
                                enabled = !isLoadingThis && !isActiveLoaded,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                            ) {
                                if (isLoadingThis) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(13.dp),
                                        strokeWidth = 2.dp,
                                        color = MaterialTheme.colorScheme.onPrimary,
                                    )
                                    Spacer(Modifier.width(5.dp))
                                    Text("Loading…")
                                } else if (isActiveLoaded) {
                                    Text("In Use")
                                } else if (isSelected) {
                                    Text("Load")
                                } else {
                                    Text("Use Model")
                                }
                            }
                            IconButton(onClick = onRequestDelete, modifier = Modifier.size(34.dp)) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete model",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        ModelInstallStatus.PARTIAL -> {
                            OutlinedButton(
                                onClick = onDownloadOrResume,
                                shape = RoundedCornerShape(8.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                            ) {
                                Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(15.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Resume (${DownloadValidator.formatBytes(entry.downloadedBytes)})")
                            }
                            IconButton(onClick = onRequestDelete, modifier = Modifier.size(34.dp)) {
                                Icon(
                                    imageVector = Icons.Default.DeleteOutline,
                                    contentDescription = "Delete partial download",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(18.dp),
                                )
                            }
                        }

                        ModelInstallStatus.NOT_INSTALLED -> {
                            if (!entry.spec.isLocalImport) {
                                OutlinedButton(
                                    onClick = onDownloadOrResume,
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                                    modifier = Modifier.defaultMinSize(minWidth = 1.dp, minHeight = 32.dp),
                                ) {
                                    Icon(Icons.Default.CloudDownload, contentDescription = null, modifier = Modifier.size(15.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Download")
                                }
                            } else {
                                Spacer(Modifier.width(1.dp))
                            }
                            if (!entry.spec.isStarterPreset) {
                                IconButton(onClick = onRequestDelete, modifier = Modifier.size(34.dp)) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Remove",
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                        modifier = Modifier.size(18.dp),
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
