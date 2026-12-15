package com.yilai.minios.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffBackup
import com.yilai.stuff.core.StuffBackupRegistry
import com.yilai.stuff.core.StuffBackupSource
import com.yilai.stuff.core.StuffBackups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backup and restore, as one screen and one card.
 *
 * The screen is in Settings, the card is what onboarding shows, and both drive the same registry.
 * Everything here is a shell around `StuffBackups`: the tickboxes are the sources' own list, the
 * export is the registry's string, and the restore is the registry's own validation. Nothing in this
 * file knows which apps have data, so an app added later shows up without touching it.
 */
@Composable
fun StuffBackupContent(contentPadding: PaddingValues) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<BackupRow>?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var pendingExport by remember { mutableStateOf<String?>(null) }
    var askForPassphrase by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) {
            runCatching {
                StuffBackups.current.sources(context).map {
                    BackupRow(it, it.estimate(context), it.available(context))
                }
            }.getOrDefault(emptyList())
        }
        rows = list
        // Ticked when it has something in it. An empty app in the list is noise, not a choice.
        selected = list.filter { row -> row.tickedByDefault }.map { it.source.id }.toSet()
    }

    val save = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val text = pendingExport
        if (uri == null || text == null) return@rememberLauncherForActivityResult
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openOutputStream(uri)?.use { out ->
                        out.write(text.toByteArray(Charsets.UTF_8))
                    } ?: error("could not open the file")
                }
            }
            status = result.fold(
                onSuccess = { "Saved ${text.length / 1024} KB" },
                onFailure = { "Could not save: ${it.message ?: it.javaClass.simpleName}" }
            )
            busy = false
            pendingExport = null
        }
    }

    fun beginExport(passphrase: String?) {
        busy = true
        status = null
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                StuffBackups.current.export(context, selected, passphrase)
            }
            text.fold(
                onSuccess = { json ->
                    pendingExport = json
                    val name = "stuff-backup-" +
                        SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".json"
                    save.launch(name)
                },
                onFailure = {
                    busy = false
                    status = "Could not build the backup: ${it.message ?: it.javaClass.simpleName}"
                }
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Backup to a file",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "One JSON file with what each app has saved. Put it anywhere, keep it anywhere.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val list = rows
                    if (list == null) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else if (list.isEmpty()) {
                        Text(
                            "This build has nothing to back up.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        list.forEach { row ->
                            val source = row.source
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(
                                        source.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        row.detail,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = source.id in selected,
                                    enabled = row.available,
                                    onCheckedChange = { on ->
                                        selected = if (on) selected + source.id else selected - source.id
                                    }
                                )
                            }
                        }
                        HorizontalDivider()
                        val total = list.filter { it.source.id in selected }.sumOf { it.bytes }
                        val sealedTicked = list.any { it.source.sealed && it.source.id in selected }
                        Text(
                            "${selected.size} of ${list.size} apps" +
                                if (total > 0L) " · ${formatBackupSize(total)}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (sealedTicked) {
                            Text(
                                "Passwords and Authenticator are re-locked with a passphrase you choose next.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Button(
                            onClick = {
                                val wantsSeal = list.any { it.source.sealed && it.source.id in selected }
                                if (wantsSeal) askForPassphrase = true else beginExport(null)
                            },
                            enabled = !busy && selected.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(if (busy) "Building…" else "Export")
                        }
                        status?.let {
                            Text(
                                it,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
        item {
            RestoreCard(
                title = "Restore from a file",
                body = "Replaces what the apps in the file have saved. Nothing that is not in the file is touched.",
                onRestored = { status = it },
            )
        }
    }

    if (askForPassphrase) {
        PassphraseDialog(
            onDismiss = { askForPassphrase = false },
            onConfirm = { passphrase ->
                askForPassphrase = false
                beginExport(passphrase)
            }
        )
    }
}

/**
 * Pick a file, check it, then write it.
 *
 * The preview is not politeness: a restore writes over app data, so the file name, the build it came
 * from and what is in it are all shown before anything is written.
 */
@Composable
fun RestoreCard(
    title: String,
    body: String,
    onRestored: (String) -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<StuffBackup.File?>(null) }
    var raw by remember { mutableStateOf("") }
    var askForPassphrase by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var line by remember { mutableStateOf<String?>(null) }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        busy = true
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                        ?: error("could not open the file")
                }
            }
            text.fold(
                onSuccess = { json ->
                    val decoded = StuffBackup.decode(json)
                    decoded.fold(
                        onSuccess = { file ->
                            raw = json
                            preview = file
                            busy = false
                        },
                        onFailure = {
                            busy = false
                            line = it.message ?: "That file is not a Stuff backup."
                        }
                    )
                },
                onFailure = {
                    busy = false
                    line = "Could not read that file."
                }
            )
        }
    }

    fun run(ids: Set<String>, passphrase: String?) {
        busy = true
        line = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                StuffBackups.current.restore(context, raw, ids, passphrase)
            }
            busy = false
            preview = null
            result.fold(
                onSuccess = { restored ->
                    val text = buildString {
                        append("Restored ${restored.apps} apps, ${restored.written} items.")
                        if (restored.skipped.isNotEmpty()) {
                            append(" Not in this build: ")
                            append(restored.skipped.joinToString(", "))
                        }
                        if (restored.failed.isNotEmpty()) {
                            append(" Failed: ")
                            append(restored.failed.joinToString(", "))
                        }
                    }
                    line = text
                    onRestored(text)
                },
                onFailure = { line = "Restore failed: ${it.message ?: it.javaClass.simpleName}" }
            )
        }
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(title, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.SemiBold)
            Text(
                body,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = { open.launch(arrayOf("application/json", "*/*")) },
                enabled = !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (busy) "Reading…" else "Choose a backup file")
            }
            line?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    val file = preview
    if (file != null) {
        val sealed = file.apps.filter { it.kind == StuffBackup.Kind.SEALED }
        AlertDialog(
            onDismissRequest = { preview = null },
            title = { Text("Restore this backup?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Made ${file.made.ifBlank { "at an unknown time" }}")
                    Text("${file.build} · ${file.device}")
                    Spacer(Modifier.height(4.dp))
                    file.apps.forEach { entry ->
                        Text("${entry.label}: ${entry.count}", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (sealed.isEmpty()) run(file.apps.map { it.id }.toSet(), null)
                    else askForPassphrase = true
                }) { Text("Restore") }
            },
            dismissButton = {
                TextButton(onClick = { preview = null }) { Text("Cancel") }
            }
        )
    }

    if (askForPassphrase) {
        PassphraseDialog(
            onDismiss = { askForPassphrase = false },
            onConfirm = { passphrase ->
                askForPassphrase = false
                preview?.let { run(it.apps.map { entry -> entry.id }.toSet(), passphrase) }
            }
        )
    }
}

@Composable
private fun PassphraseDialog(onDismiss: () -> Unit, onConfirm: (String) -> Unit) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val tooShort = first.length < 8
    val mismatch = second.isNotEmpty() && first != second
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Passphrase for the vaults") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    "Passwords and Authenticator are locked with a key that dies with the install, so they " +
                        "are re-locked with this instead. There is no way to open the file without it.",
                    style = MaterialTheme.typography.bodySmall
                )
                OutlinedTextField(
                    value = first,
                    onValueChange = { first = it },
                    label = { Text("Passphrase") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = tooShort && first.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = second,
                    onValueChange = { second = it },
                    label = { Text("Again") },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                    isError = mismatch,
                    modifier = Modifier.fillMaxWidth()
                )
                if (tooShort) {
                    Text(
                        "At least 8 characters.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(first) },
                enabled = !tooShort && first == second
            ) { Text("Use it") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * One line in the tickbox list: what it is, how big it is, whether it can be read at all.
 *
 * System data is sized by the phone, so it says so instead of pretending to be zero bytes.
 */
private data class BackupRow(
    val source: StuffBackupSource,
    val bytes: Long,
    val available: Boolean,
) {
    val tickedByDefault: Boolean
        get() = available && (bytes > 0L || source.kind == StuffBackup.Kind.SYSTEM)

    val detail: String
        get() = when {
            !available -> "Needs permission"
            source.kind == StuffBackup.Kind.SYSTEM -> "Kept by the phone · adds what is missing"
            source.sealed -> "Locked with a passphrase · ${formatBackupSize(bytes)}"
            else -> formatBackupSize(bytes)
        }
}

/** Same units as the storage card, so two screens cannot disagree about what a megabyte is. */
private fun formatBackupSize(bytes: Long): String {
    if (bytes <= 0L) return "empty"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${kb.toInt()} KB"
    val mb = kb / 1024.0
    return if (mb >= 10.0) "${mb.toInt()} MB" else "%.1f MB".format(mb)
}
