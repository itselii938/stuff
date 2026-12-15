package com.yilai.minios.ui

import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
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
import com.yilai.stuff.core.StuffBackupSource
import com.yilai.stuff.core.StuffBackups
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Backup and restore, one screen, reached from Storage.
 *
 * Everything here is a shell around `StuffBackups`: the switches are the sources' own list, the
 * export is the registry's string, the restore is the registry's validation. Nothing here names an
 * app, so one added later shows up without touching this file.
 */
@Composable
fun StuffBackupContent(contentPadding: PaddingValues, onClose: () -> Unit = {}) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var rows by remember { mutableStateOf<List<BackupRow>?>(null) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var askForPassphrase by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    BackHandler { onClose() }

    // Written here first, then copied to wherever the picker said. Survives the activity being
    // recreated while the picker is in front, which a string held in a composable would not.
    fun pendingFile(): File = File(context.cacheDir, PENDING_FILE)

    LaunchedEffect(Unit) {
        val list = withContext(Dispatchers.IO) {
            runCatching {
                StuffBackups.current.sources(context).map {
                    BackupRow(it, it.estimate(context), it.available(context))
                }
            }.getOrDefault(emptyList())
        }
        rows = list
        // On when it has something in it. An empty app in the list is noise, not a choice.
        selected = list.filter { row -> row.tickedByDefault }.map { it.source.id }.toSet()
    }

    val save = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        val pending = pendingFile()
        if (uri == null) {
            pending.delete()
            busy = false
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = pending.takeIf { it.exists() }?.readBytes() ?: error("nothing to write")
                    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        ?: error("could not open the file")
                }
            }
            pending.delete()
            busy = false
            status = result.fold(
                onSuccess = { "Saved" },
                onFailure = { "Could not save: ${why(it)}" },
            )
        }
    }

    fun beginExport(passphrase: String?) {
        busy = true
        status = null
        scope.launch {
            val outcome = runCatching {
                val bytes = withContext(Dispatchers.IO) {
                    val json = StuffBackups.current.export(context, selected, passphrase)
                        .getOrElse { error(it.message ?: it.javaClass.simpleName) }
                    json.toByteArray(Charsets.UTF_8).also { pendingFile().writeBytes(it) }
                }
                val name = "stuff-backup-" +
                    SimpleDateFormat("yyyy-MM-dd-HHmm", Locale.US).format(Date()) + ".json"
                if (runCatching { save.launch(name) }.isSuccess) {
                    // The picker is up. Its callback finishes the job.
                    null
                } else {
                    // No picker on this phone. Downloads is where a file goes anyway.
                    withContext(Dispatchers.IO) { saveToDownloads(context, bytes, name) }
                    pendingFile().delete()
                    "Saved to Downloads/$name"
                }
            }
            outcome.fold(
                onSuccess = { line ->
                    if (line != null) {
                        status = line
                        busy = false
                    }
                },
                onFailure = {
                    pendingFile().delete()
                    busy = false
                    status = "Could not export: ${why(it)}"
                },
            )
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = contentPadding,
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onClose() }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = "Back to Storage",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(20.dp)
                )
                Text(
                    text = "Storage",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerLow
                )
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        "Backup",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "Pick which apps to include.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    val list = rows
                    if (list == null) {
                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                    } else if (list.isEmpty()) {
                        Text(
                            "Nothing to back up.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    } else {
                        list.forEach { row ->
                            val source = row.source
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(source.label, style = MaterialTheme.typography.bodyLarge)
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
                                "Passwords and Authenticator need a passphrase.",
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
                            Text(if (busy) "Building…" else "Export to a file")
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
                title = "Restore",
                body = "From another phone or an older backup.",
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
 * The preview is not politeness: a restore writes over app data, so the build the file came from and
 * what is in it are shown before anything is written.
 */
@Composable
fun RestoreCard(
    title: String,
    body: String,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var preview by remember { mutableStateOf<StuffBackup.File?>(null) }
    var raw by remember { mutableStateOf("") }
    var askForPassphrase by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var line by remember { mutableStateOf<String?>(null) }
    var choices by remember { mutableStateOf<List<DownloadBackup>?>(null) }

    fun load(json: String) {
        StuffBackup.decode(json).fold(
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
    }

    fun read(uri: Uri) {
        busy = true
        line = null
        scope.launch {
            val text = withContext(Dispatchers.IO) {
                runCatching {
                    context.contentResolver.openInputStream(uri)?.use { it.readBytes().decodeToString() }
                        ?: error("could not open the file")
                }
            }
            text.fold(
                onSuccess = { json -> load(json) },
                onFailure = {
                    busy = false
                    line = "Could not read that file."
                }
            )
        }
    }

    val open = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) read(uri)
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
                    val lines = buildList {
                        if (restored.apps > 0) add("Restored ${restored.apps} apps.")
                        if (restored.skipped.isNotEmpty()) {
                            add("Not in this build: ${restored.skipped.joinToString(", ")}.")
                        }
                        if (restored.failed.isNotEmpty()) {
                            add("Couldn't restore:\n" + restored.failed.joinToString("\n") { "  $it" })
                        }
                    }
                    line = lines.joinToString("\n").ifEmpty { "Nothing was restored." }
                },
                onFailure = { line = "Restore failed: ${why(it)}" }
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
                onClick = {
                    line = null
                    // No DocumentsUI on some phones: launch throws ActivityNotFoundException here.
                    // Then fall back to the backups lying in Downloads, where export puts them.
                    val picker = runCatching { open.launch(arrayOf("application/json", "*/*")) }.isSuccess
                    if (!picker) {
                        busy = true
                        scope.launch {
                            val found = withContext(Dispatchers.IO) {
                                runCatching { downloadBackups(context) }.getOrDefault(emptyList())
                            }
                            busy = false
                            if (found.isEmpty()) line = "No backups in Downloads." else choices = found
                        }
                    }
                },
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

    choices?.let { list ->
        AlertDialog(
            onDismissRequest = { choices = null },
            title = { Text("Pick a backup") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    list.forEach { choice ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable {
                                    choices = null
                                    read(choice.uri)
                                }
                                .padding(vertical = 8.dp)
                        ) {
                            Text(choice.name, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                choice.detail,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { choices = null }) { Text("Cancel") }
            }
        )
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
            // An existing backup has one passphrase, so it is typed once.
            confirm = false,
            onConfirm = { passphrase ->
                askForPassphrase = false
                preview?.let { run(it.apps.map { entry -> entry.id }.toSet(), passphrase) }
            }
        )
    }
}

@Composable
private fun PassphraseDialog(
    onDismiss: () -> Unit,
    confirm: Boolean = true,
    onConfirm: (String) -> Unit,
) {
    var first by remember { mutableStateOf("") }
    var second by remember { mutableStateOf("") }
    val tooShort = confirm && first.length < 8
    val mismatch = confirm && second.isNotEmpty() && first != second
    val ready = if (confirm) !tooShort && first == second else first.isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Passphrase") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    if (confirm) {
                        "Locks Passwords and Authenticator. It isn't saved anywhere, so don't forget it."
                    } else {
                        "The passphrase the backup was made with."
                    },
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
                if (confirm) {
                    OutlinedTextField(
                        value = second,
                        onValueChange = { second = it },
                        label = { Text("Repeat") },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        isError = mismatch,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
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
                enabled = ready
            ) { Text(if (confirm) "Use it" else "Restore") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

/**
 * One line in the list: what it is, how big it is, whether it can be read at all.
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
            source.kind == StuffBackup.Kind.SYSTEM -> "Saved on the phone"
            source.sealed -> "${formatBackupSize(bytes)} · passphrase"
            else -> formatBackupSize(bytes)
        }
}

private data class DownloadBackup(val name: String, val detail: String, val uri: Uri)

/**
 * Backup files in Downloads, for phones with no document picker to show.
 *
 * MediaStore without any read permission only returns rows this app wrote itself, which is exactly
 * the files the export fallback saves. With All Files access it returns the user's other .json files
 * too. Newest first, capped: a picker nobody can scroll to the end of is not a picker.
 */
private fun downloadBackups(context: Context): List<DownloadBackup> {
    val out = ArrayList<DownloadBackup>()
    val projection = arrayOf(
        MediaStore.Downloads._ID,
        MediaStore.Downloads.DISPLAY_NAME,
        MediaStore.Downloads.SIZE,
        MediaStore.Downloads.DATE_MODIFIED,
    )
    context.contentResolver.query(
        MediaStore.Downloads.EXTERNAL_CONTENT_URI,
        projection,
        "${MediaStore.Downloads.DISPLAY_NAME} LIKE ?",
        arrayOf("%.json"),
        "${MediaStore.Downloads.DATE_MODIFIED} DESC",
    )?.use { c ->
        val idCol = c.getColumnIndexOrThrow(MediaStore.Downloads._ID)
        val nameCol = c.getColumnIndexOrThrow(MediaStore.Downloads.DISPLAY_NAME)
        val sizeCol = c.getColumnIndexOrThrow(MediaStore.Downloads.SIZE)
        val dateCol = c.getColumnIndexOrThrow(MediaStore.Downloads.DATE_MODIFIED)
        val format = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
        while (c.moveToNext() && out.size < 40) {
            val name = c.getString(nameCol) ?: continue
            if (!name.endsWith(".json")) continue
            val size = c.getLong(sizeCol)
            val date = format.format(Date(c.getLong(dateCol) * 1000L))
            out += DownloadBackup(
                name = name,
                detail = "$date · ${formatBackupSize(size)}",
                uri = ContentUris.withAppendedId(MediaStore.Downloads.EXTERNAL_CONTENT_URI, c.getLong(idCol)),
            )
        }
    }
    return out
}

/** Falls back to Downloads when the phone has no document picker to show. */
private fun saveToDownloads(context: Context, bytes: ByteArray, name: String): Uri {
    val values = ContentValues().apply {
        put(MediaStore.MediaColumns.DISPLAY_NAME, name)
        put(MediaStore.MediaColumns.MIME_TYPE, "application/json")
        put(MediaStore.MediaColumns.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS)
        put(MediaStore.MediaColumns.IS_PENDING, 1)
    }
    val uri = context.contentResolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
        ?: error("could not create a file")
    context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
        ?: error("could not write the file")
    runCatching {
        context.contentResolver.update(
            uri,
            ContentValues().apply { put(MediaStore.MediaColumns.IS_PENDING, 0) },
            null,
            null,
        )
    }
    return uri
}

private fun why(error: Throwable): String = error.message ?: error.javaClass.simpleName

private const val PENDING_FILE = "stuff-backup-pending.json"

/** Same units as the storage card, so two screens cannot disagree about what a megabyte is. */
private fun formatBackupSize(bytes: Long): String {
    if (bytes <= 0L) return "empty"
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return "${kb.toInt()} KB"
    val mb = kb / 1024.0
    return if (mb >= 10.0) "${mb.toInt()} MB" else "%.1f MB".format(mb)
}