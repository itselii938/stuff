package com.eli.translate.ui

import android.speech.tts.TextToSpeech
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import com.eli.translate.SUPPORTED_LANGUAGES
import com.eli.translate.TranslateLang
import com.eli.translate.TranslateRepository
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffLiquidGlassSurface
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.kit.StuffCard
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppScreen
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSectionLabel
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.StuffType
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@Composable
fun TranslateApp(initialText: String? = null) {
    val context = LocalContext.current
    val repo = remember(context) { TranslateRepository(context) }
    val scope = rememberCoroutineScope()

    var sourceLang by remember { mutableStateOf(SUPPORTED_LANGUAGES[0]) }
    var targetLang by remember { mutableStateOf(SUPPORTED_LANGUAGES[1]) }
    var input by remember { mutableStateOf(initialText.orEmpty().takeIf { it.isNotBlank() } ?: "") }
    var output by remember { mutableStateOf("") }
    var engine by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var offlineOnly by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    var history by remember { mutableStateOf(repo.loadHistory()) }
    var showTools by remember { mutableStateOf(false) }
    var lastLogged by remember { mutableStateOf("") }

    var ttsReady by remember { mutableStateOf(false) }
    val tts = remember {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { status ->
            ttsReady = status == TextToSpeech.SUCCESS
        }
        instance
    }
    DisposableEffect(Unit) { onDispose { runCatching { tts.shutdown() } } }

    LaunchedEffect(input, sourceLang, targetLang, offlineOnly, attempt) {
        val query = input.trim()
        if (query.isEmpty()) {
            output = ""
            engine = ""
            failure = null
            loading = false
            return@LaunchedEffect
        }
        if (sourceLang.code == targetLang.code) {
            output = query
            engine = "same-language"
            failure = null
            loading = false
            return@LaunchedEffect
        }
        delay(300)
        loading = true
        failure = null
        repo.translate(query, sourceLang.code, targetLang.code, offlineOnly)
            .onSuccess { (text, label) ->
                output = text
                engine = label
                val entry = "${sourceLang.code} to ${targetLang.code}: $query = $text"
                if (text.isNotBlank() && entry != lastLogged) {
                    lastLogged = entry
                    repo.addHistory(entry)
                    history = repo.loadHistory()
                }
            }
            .onFailure { failure = it.message ?: "Translation failed." }
        loading = false
    }

    val state: StuffScreenState = when {
        loading -> StuffScreenState.Loading
        failure != null -> StuffScreenState.Error(failure!!) { attempt++ }
        else -> StuffScreenState.Ready
    }

    StuffMiniAppScreen(
        title = "Translate",
        subtitle = "${sourceLang.name} to ${targetLang.name}",
        actions = {
            StuffGlassIconButton(
                icon = Icons.Rounded.Settings,
                contentDescription = "Offline packs and worker",
                onClick = { showTools = true }
            )
        },
        state = state,
        offline = if (offlineOnly) "Offline mode: downloaded phrase packs only" else null
    ) {
        item(key = "languages") {
            LanguageBar(
                source = sourceLang,
                target = targetLang,
                onSource = { sourceLang = it },
                onTarget = { targetLang = it },
                onSwap = {
                    val swap = sourceLang
                    sourceLang = targetLang
                    targetLang = swap
                    if (output.isNotBlank()) {
                        input = output
                        output = ""
                    }
                }
            )
        }

        item(key = "input") {
            InputCard(
                text = input,
                onTextChange = { input = it },
                placeholder = "Type or paste ${sourceLang.name}",
                offlineOnly = offlineOnly,
                onOfflineToggle = { offlineOnly = !offlineOnly },
                onClear = {
                    input = ""
                    output = ""
                    engine = ""
                    failure = null
                }
            )
        }

        if (output.isNotBlank()) {
            item(key = "output") {
                StuffCard {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${targetLang.name} · $engine",
                            style = StuffType.label,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = {
                                if (!ttsReady) {
                                    android.widget.Toast.makeText(context, "Speech unavailable", android.widget.Toast.LENGTH_SHORT).show()
                                } else {
                                    tts.language = Locale.forLanguageTag(targetLang.code)
                                    tts.speak(output, TextToSpeech.QUEUE_FLUSH, null, "stuff-translate")
                                }
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.VolumeUp,
                                contentDescription = "Speak",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                        IconButton(
                            onClick = {
                                val clip = context.getSystemService(android.content.ClipboardManager::class.java)
                                clip?.setPrimaryClip(
                                    android.content.ClipData.newPlainText("Translation", output)
                                )
                                android.widget.Toast.makeText(context, "Copied", android.widget.Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier.size(48.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.ContentCopy,
                                contentDescription = "Copy",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    Text(
                        text = output,
                        style = StuffType.title,
                        fontWeight = FontWeight.Normal,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        if (history.isEmpty() && input.isBlank()) {
            item(key = "empty") {
                StuffStateView(
                    state = StuffScreenState.Empty(
                        glyph = Icons.Rounded.Translate,
                        message = "Type something above. The translation appears as you go."
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        if (history.isNotEmpty()) {
            item(key = "history_label") { StuffSectionLabel("Recent") }
            items(history.size, key = { "history-$it" }) { index ->
                val entry = history[index]
                StuffListRow(
                    title = entry.substringAfter(": ").substringBefore(" = ").take(60).ifBlank { entry },
                    subtitle = entry.substringAfter(" = ").take(80),
                    onClick = {
                        input = entry.substringAfter(": ").substringBefore(" = ")
                    }
                )
            }
        }

        item(key = "bottom") { Spacer(Modifier.height(16.dp)) }
    }

    if (showTools) {
        ToolsSheet(repo = repo, onDismiss = { showTools = false })
    }
}

@Composable
private fun LanguageBar(
    source: TranslateLang,
    target: TranslateLang,
    onSource: (TranslateLang) -> Unit,
    onTarget: (TranslateLang) -> Unit,
    onSwap: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
    ) {
        LangPill(language = source, modifier = Modifier.weight(1f), onSelect = onSource)
        Box(
            modifier = Modifier
                .size(StuffSpace.control)
                .clip(StuffRadii.pillShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable { onSwap() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Rounded.SwapHoriz,
                contentDescription = "Swap languages",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(20.dp)
            )
        }
        LangPill(language = target, modifier = Modifier.weight(1f), onSelect = onTarget)
    }
}

@Composable
private fun LangPill(
    language: TranslateLang,
    modifier: Modifier = Modifier,
    onSelect: (TranslateLang) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(StuffSpace.control)
                .clip(StuffRadii.pillShape)
                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                .clickable { expanded = true }
                .padding(horizontal = StuffSpace.gutterTight),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = language.name,
                style = StuffType.body,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SUPPORTED_LANGUAGES.forEach { lang ->
                DropdownMenuItem(
                    text = { Text(lang.name, style = StuffType.body) },
                    onClick = {
                        onSelect(lang)
                        expanded = false
                    }
                )
            }
        }
    }
}

@Composable
private fun InputCard(
    text: String,
    onTextChange: (String) -> Unit,
    placeholder: String,
    offlineOnly: Boolean,
    onOfflineToggle: () -> Unit,
    onClear: () -> Unit
) {
    StuffCard {
        Box(modifier = Modifier.fillMaxWidth().heightIn(min = 88.dp)) {
            if (text.isEmpty()) {
                Text(
                    text = placeholder,
                    style = StuffType.body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            BasicTextField(
                value = text,
                onValueChange = onTextChange,
                textStyle = StuffType.body.copy(color = MaterialTheme.colorScheme.onSurface),
                cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                modifier = Modifier
                    .fillMaxWidth()
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
        ) {
            Text(
                text = if (offlineOnly) "Offline" else "Online",
                style = StuffType.label,
                color = if (offlineOnly) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(StuffRadii.pillShape)
                    .clickable { onOfflineToggle() }
                    .padding(horizontal = 8.dp, vertical = 6.dp)
            )
            Spacer(Modifier.weight(1f))
            if (text.isNotEmpty()) {
                TextButton(onClick = onClear) {
                    Text("Clear", style = StuffType.secondary)
                }
            }
        }
    }
}

@Composable
private fun ToolsSheet(repo: TranslateRepository, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var packs by remember { mutableStateOf(repo.listOfflinePacks()) }
    var workerUrl by remember { mutableStateOf(repo.workerUrl) }
    var pendingDelete by remember { mutableStateOf<TranslateLang?>(null) }

    BackHandler { onDismiss() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.scrim.copy(alpha = 0.56f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onDismiss
            ),
        contentAlignment = Alignment.BottomCenter
    ) {
        StuffLiquidGlassSurface(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.82f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {}
                ),
            shape = StuffRadii.largeShape,
            variant = StuffGlassVariant.SHEET
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = StuffSpace.gutter)
                    .padding(top = StuffSpace.gutter, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(StuffSpace.gap)
            ) {
                Text(
                    text = "Offline packs",
                    style = StuffType.title,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "Phrase packs keep common phrases on device for when there is no data.",
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                packs.forEach { pack ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(pack.lang.name, style = StuffType.body)
                            Text(
                                text = if (pack.downloaded) "${pack.sizeBytes} bytes on device" else "Not downloaded",
                                style = StuffType.secondary,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (pack.downloaded) {
                            IconButton(onClick = { pendingDelete = pack.lang }) {
                                Icon(
                                    imageVector = Icons.Rounded.Delete,
                                    contentDescription = "Delete ${pack.lang.name} pack",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        } else {
                            IconButton(
                                onClick = {
                                    scope.launch {
                                        repo.downloadOfflinePack(pack.lang.code)
                                        packs = repo.listOfflinePacks()
                                    }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Download,
                                    contentDescription = "Download ${pack.lang.name} pack",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f))
                Text(
                    text = "Worker",
                    style = StuffType.secondary,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = workerUrl,
                    onValueChange = { workerUrl = it },
                    label = { Text("Worker URL") },
                    singleLine = true,
                    shape = StuffRadii.mediumShape
                )
                TextButton(
                    onClick = {
                        val trimmed = workerUrl.trim()
                        if (trimmed.isNotEmpty() && !TranslateRepository.isValidWorkerUrl(trimmed)) {
                            android.widget.Toast.makeText(context, "Enter an http or https URL", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            repo.workerUrl = trimmed
                            android.widget.Toast.makeText(context, "Saved", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text("Save worker")
                }
            }
        }
    }

    pendingDelete?.let { lang ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { pendingDelete = null },
            title = "Delete ${lang.name} pack?",
            message = "The downloaded pack is removed from this device.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                repo.deleteOfflinePack(lang.code)
                packs = repo.listOfflinePacks()
                pendingDelete = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { pendingDelete = null },
        )
    }
}
