package com.eli.translate

import android.content.ClipData
import android.content.ClipboardManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Translate
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffFloatingTopBar
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassPillButton
import com.yilai.stuff.core.StuffThemeRoot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

open class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val repo = TranslateRepository(applicationContext)
        setContent {
            StuffThemeRoot {
                TranslateScreen(repo)
            }
        }
    }
}

@Composable
private fun TranslateScreen(repo: TranslateRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var sourceLang by remember { mutableStateOf(SUPPORTED_LANGUAGES[0]) }
    var targetLang by remember { mutableStateOf(SUPPORTED_LANGUAGES[1]) }
    var inputText by remember { mutableStateOf("") }
    var outputText by remember { mutableStateOf("") }
    var engineLabel by remember { mutableStateOf("") }
    var loading by remember { mutableStateOf(false) }
    var offlineOnly by remember { mutableStateOf(false) }
    var showPacks by remember { mutableStateOf(false) }
    var showSettings by remember { mutableStateOf(false) }
    var packs by remember { mutableStateOf(repo.listOfflinePacks()) }
    var history by remember { mutableStateOf(repo.loadHistory()) }

    var lastHistoryEntry by remember { mutableStateOf("") }

    val tts = remember {
        var instance: TextToSpeech? = null
        instance = TextToSpeech(context) { _ -> }
        instance
    }
    DisposableEffect(Unit) { onDispose { tts.shutdown() } }

    LaunchedEffect(inputText, sourceLang, targetLang, offlineOnly) {
        val query = inputText.trim()
        if (query.isEmpty()) {
            outputText = ""
            engineLabel = ""
            loading = false
            return@LaunchedEffect
        }
        delay(300L)
        loading = true
        repo.translate(query, sourceLang.code, targetLang.code, offlineOnly)
            .onSuccess { (text, engine) ->
                outputText = text
                engineLabel = engine
                val entry = "${sourceLang.code}→${targetLang.code}: $query = $text"
                if (text.isNotBlank() && entry != lastHistoryEntry) {
                    lastHistoryEntry = entry
                    repo.addHistory(entry)
                    history = repo.loadHistory()
                }
            }
            .onFailure {
                Toast.makeText(context, it.message ?: "Translation failed", Toast.LENGTH_SHORT).show()
            }
        loading = false
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                StuffFloatingTopBar(
                    title = "Translate",
                    modifier = Modifier.align(Alignment.TopCenter),
                    actions = {
                        StuffGlassIconButton(
                            icon = Icons.Rounded.Download,
                            contentDescription = "Offline Packs",
                            onClick = { packs = repo.listOfflinePacks(); showPacks = true }
                        )
                        StuffGlassIconButton(
                            icon = Icons.Rounded.Settings,
                            contentDescription = "Worker Settings",
                            onClick = { showSettings = true }
                        )
                    }
                )
            }
        ) { sourceModifier ->
            Column(
                modifier = sourceModifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 104.dp, bottom = 32.dp, start = 16.dp, end = 16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    LangPickerButton(sourceLang, onSelect = { sourceLang = it })
                    IconButton(onClick = {
                        val tmp = sourceLang; sourceLang = targetLang; targetLang = tmp
                    }) {
                        Icon(Icons.Rounded.SwapHoriz, contentDescription = "Swap languages")
                    }
                    LangPickerButton(targetLang, onSelect = { targetLang = it })
                }

                OutlinedTextField(
                    value = inputText,
                    onValueChange = { inputText = it },
                    label = { Text("Enter text (${sourceLang.name})") },
                    minLines = 3,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Switch(checked = offlineOnly, onCheckedChange = { offlineOnly = it })
                        Text(" Offline", style = MaterialTheme.typography.bodySmall)
                    }
                    if (loading) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                    } else if (inputText.isNotBlank()) {
                        TextButton(onClick = {
                            inputText = ""
                            outputText = ""
                            engineLabel = ""
                        }) {
                            Text("Clear")
                        }
                    }
                }

                if (outputText.isNotBlank()) {
                    Card(
                        shape = RoundedCornerShape(20.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                    ) {
                        Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    "${targetLang.name} • $engineLabel",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(onClick = {
                                    tts.language = Locale.forLanguageTag(targetLang.code)
                                    tts.speak(outputText, TextToSpeech.QUEUE_FLUSH, null, "tr")
                                }) { Icon(Icons.Rounded.VolumeUp, contentDescription = "Speak") }
                                IconButton(onClick = {
                                    context.getSystemService(ClipboardManager::class.java)
                                        .setPrimaryClip(ClipData.newPlainText("Translation", outputText))
                                    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
                                }) { Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy") }
                            }
                            Text(
                                outputText,
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }
                }

                if (history.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text("Recent", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
                    history.take(8).forEach { h ->
                        Text(
                            h,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (showPacks) {
        AlertDialog(
            onDismissRequest = { showPacks = false },
            title = { Text("Offline Language Packs") },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    packs.forEach { pack ->
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(pack.lang.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                                Text(
                                    if (pack.downloaded) "Downloaded (${pack.sizeBytes} B)" else "Not downloaded",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (pack.downloaded) {
                                IconButton(onClick = {
                                    repo.deleteOfflinePack(pack.lang.code)
                                    packs = repo.listOfflinePacks()
                                }) { Icon(Icons.Rounded.Delete, contentDescription = "Delete pack") }
                            } else {
                                TextButton(onClick = {
                                    scope.launch {
                                        val ok = repo.downloadOfflinePack(pack.lang.code)
                                        packs = repo.listOfflinePacks()
                                        Toast.makeText(context, if (ok) "Downloaded ${pack.lang.name}" else "Download failed", Toast.LENGTH_SHORT).show()
                                    }
                                }) { Text("Download") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showPacks = false }) { Text("Close") } }
        )
    }

    if (showSettings) {
        var url by remember { mutableStateOf(repo.workerUrl) }
        AlertDialog(
            onDismissRequest = { showSettings = false },
            title = { Text("Cloudflare Worker URL") },
            text = {
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text("https://stuff-translate.<sub >.workers.dev") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = { repo.workerUrl = url; showSettings = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSettings = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun LangPickerButton(selected: TranslateLang, onSelect: (TranslateLang) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { expanded = true }) {
            Text(selected.name, fontWeight = FontWeight.SemiBold)
        }
        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
            SUPPORTED_LANGUAGES.forEach { lang ->
                DropdownMenuItem(
                    text = { Text(lang.name) },
                    onClick = { onSelect(lang); expanded = false }
                )
            }
        }
    }
}
