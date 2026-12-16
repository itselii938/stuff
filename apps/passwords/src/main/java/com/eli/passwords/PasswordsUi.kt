package com.eli.passwords

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.os.PersistableBundle
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.statusBars
import androidx.compose.runtime.derivedStateOf
import androidx.compose.ui.unit.lerp
import com.yilai.stuff.kit.StuffCollapseDistance
import com.yilai.stuff.kit.StuffListRow
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffScreenState
import com.yilai.stuff.kit.StuffSearchSpec
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.StuffStateView
import com.yilai.stuff.kit.rememberStuffChromeFraction
import com.yilai.stuff.kit.stuffHeaderHeight
import com.yilai.stuff.core.StuffGlassFab
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffThemeRoot
import com.yilai.stuff.core.launchFilePicker
import com.yilai.stuff.vault.VaultBiometricGate

@Composable
internal fun PasswordsScreen(repo: PasswordVaultRepository) {
    val context = LocalContext.current
    var entries by remember { mutableStateOf(repo.loadAll()) }
    var query by remember { mutableStateOf("") }
    var searchFocused by remember { mutableStateOf(false) }
    var rowMenu by remember { mutableStateOf<String?>(null) }
    val listState = rememberLazyListState()
    val collapse by remember {
        derivedStateOf {
            val offset = if (listState.firstVisibleItemIndex > 0) StuffCollapseDistance
            else listState.firstVisibleItemScrollOffset.toFloat()
            (offset / StuffCollapseDistance).coerceIn(0f, 1f)
        }
    }
    val chromeT = rememberStuffChromeFraction(collapse, searchFocused || query.isNotEmpty())
    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    var editing by remember { mutableStateOf<PasswordEntry?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var backupMode by remember { mutableStateOf<String?>(null) } // "export" | "import_vault"
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var revealedIds by remember { mutableStateOf(setOf<String>()) }
    var deleteTarget by remember { mutableStateOf<PasswordEntry?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            pendingImportUri = uri
            backupMode = "export"
        }
    }

    val importVaultLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingImportUri = uri
            backupMode = "import_vault"
        }
    }

    val importCsvLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val text = context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }.orEmpty()
                val count = repo.importCsvOrJson(text)
                entries = repo.loadAll()
                Toast.makeText(context, "Imported $count passwords", Toast.LENGTH_SHORT).show()
            }.onFailure {
                Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val filtered = remember(entries, query) {
        if (query.isBlank()) entries
        else {
            val q = query.lowercase()
            entries.filter {
                it.title.lowercase().contains(q) ||
                    it.username.lowercase().contains(q) ||
                    it.website.lowercase().contains(q)
            }
        }
    }

    fun copySensitive(label: String, value: String, secret: Boolean) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText(label, value).apply {
            if (secret) {
                description.extras = PersistableBundle().apply {
                    putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
                }
            }
        }
        cm.setPrimaryClip(clip)
        Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show()
    }

    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                ) {
                    StuffMiniAppHeader(
                        title = "Passwords",
                        subtitle = if (entries.isEmpty()) null else "${
                            entries.size
                        } ${if (entries.size == 1) "login" else "logins"}",
                        search = StuffSearchSpec(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "Search logins"
                        ),
                        collapse = chromeT,
                        onFocusChange = { searchFocused = it },
                        actions = {
                            Box {
                                StuffGlassIconButton(
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = "Vault menu",
                                    onClick = { showMenu = true }
                                )
                                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Enable system autofill") },
                                        leadingIcon = { Icon(Icons.Rounded.AutoFixHigh, null) },
                                        onClick = {
                                            showMenu = false
                                            runCatching {
                                                context.startActivity(
                                                    Intent(Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                                                        .setData(Uri.parse("package:${context.packageName}"))
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                                )
                                            }
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export .stuffvault") },
                                        leadingIcon = { Icon(Icons.Rounded.Upload, null) },
                                        onClick = {
                                            showMenu = false
                                            exportLauncher.launchFilePicker(context, "stuff-passwords.stuffvault")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Import .stuffvault") },
                                        leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                        onClick = {
                                            showMenu = false
                                            importVaultLauncher.launchFilePicker(context, arrayOf("*/*"))
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Import CSV or JSON") },
                                        leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                        onClick = {
                                            showMenu = false
                                            importCsvLauncher.launchFilePicker(context, arrayOf("text/*", "application/json", "*/*"))
                                        }
                                    )
                                }
                            }
                        }
                    )
                }

                StuffGlassFab(
                    icon = Icons.Rounded.Add,
                    contentDescription = "Add password",
                    onClick = { showAdd = true },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(20.dp)
                )
            }
        ) { sourceModifier ->
            if (filtered.isEmpty()) {
                Box(
                    modifier = sourceModifier
                        .fillMaxSize()
                        .padding(top = topInset + stuffHeaderHeight(true)),
                    contentAlignment = Alignment.TopCenter
                ) {
                    StuffStateView(
                        state = if (query.isNotBlank()) {
                            StuffScreenState.Empty(
                                glyph = Icons.Rounded.Key,
                                message = "Nothing matches \"$query\"."
                            )
                        } else {
                            StuffScreenState.Empty(
                                glyph = Icons.Rounded.Key,
                                message = "No logins saved.",
                                actionLabel = "Add one",
                                onAction = { showAdd = true }
                            )
                        }
                    )
                }
            } else {
                LazyColumn(
                    modifier = sourceModifier.fillMaxSize(),
                    state = listState,
                    contentPadding = PaddingValues(
                        top = topInset + lerp(stuffHeaderHeight(true), stuffHeaderHeight(false), chromeT) +
                            StuffSpace.gapTight,
                        bottom = 96.dp,
                        start = StuffSpace.gutter,
                        end = StuffSpace.gutter
                    ),
                    verticalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                ) {
                    items(filtered, key = { it.id }) { item ->
                        val revealed = item.id in revealedIds
                        StuffListRow(
                            title = item.title,
                            subtitle = if (revealed) {
                                item.password
                            } else {
                                listOf(item.username, item.website).filter { it.isNotBlank() }.joinToString(" · ")
                                    .ifBlank { "No username" }
                            },
                            trailing = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(0.dp)
                                ) {
                                    IconButton(
                                        onClick = {
                                            revealedIds = if (revealed) revealedIds - item.id
                                            else revealedIds + item.id
                                        },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            imageVector = if (revealed) Icons.Rounded.VisibilityOff
                                            else Icons.Rounded.Visibility,
                                            contentDescription = if (revealed) "Hide password" else "Show password",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    IconButton(
                                        onClick = { copySensitive("Password", item.password, true) },
                                        modifier = Modifier.size(36.dp)
                                    ) {
                                        Icon(
                                            Icons.Rounded.ContentCopy,
                                            contentDescription = "Copy password",
                                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { rowMenu = item.id },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.MoreVert,
                                                contentDescription = "Actions",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = rowMenu == item.id,
                                            onDismissRequest = { rowMenu = null }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Edit") },
                                                leadingIcon = { Icon(Icons.Rounded.Edit, null) },
                                                onClick = {
                                                    rowMenu = null
                                                    editing = item
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete") },
                                                leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                                onClick = {
                                                    rowMenu = null
                                                    deleteTarget = item
                                                }
                                            )
                                        }
                                    }
                                }
                            },
                            onClick = { copySensitive("Password", item.password, true) }
                        )
                    }
                }
            }
        }
    }

    deleteTarget?.let { item ->
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("Delete ${item.title}?") },
            text = { Text("The login and password are removed from this device.") },
            confirmButton = {
                TextButton(onClick = {
                    entries = repo.delete(item.id)
                    deleteTarget = null
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Cancel") }
            }
        )
    }

    if (showAdd || editing != null) {
        PasswordEditorDialog(
            initial = editing,
            onDismiss = { showAdd = false; editing = null },
            onSave = { saved ->
                entries = repo.upsert(saved)
                showAdd = false
                editing = null
            }
        )
    }

    if (backupMode != null && pendingImportUri != null) {
        BackupPasswordDialog(
            title = if (backupMode == "export") "Encrypt .stuffvault backup" else "Decrypt .stuffvault backup",
            onDismiss = { backupMode = null; pendingImportUri = null },
            onConfirm = { pw ->
                val uri = pendingImportUri!!
                val mode = backupMode!!
                backupMode = null
                pendingImportUri = null
                runCatching {
                    if (mode == "export") {
                        val bytes = repo.exportStuffVault(pw)
                        context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
                        Toast.makeText(context, "Exported encrypted .stuffvault", Toast.LENGTH_SHORT).show()
                    } else {
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: byteArrayOf()
                        val count = repo.importStuffVault(bytes, pw)
                        entries = repo.loadAll()
                        Toast.makeText(context, "Imported $count entries", Toast.LENGTH_SHORT).show()
                    }
                }.onFailure {
                    Toast.makeText(context, "Failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        )
    }
}

@Composable
private fun PasswordEditorDialog(
    initial: PasswordEntry?,
    onDismiss: () -> Unit,
    onSave: (PasswordEntry) -> Unit
) {
    var title by remember { mutableStateOf(initial?.title.orEmpty()) }
    var username by remember { mutableStateOf(initial?.username.orEmpty()) }
    var password by remember { mutableStateOf(initial?.password ?: PasswordVaultRepository.generatePassword()) }
    var website by remember { mutableStateOf(initial?.website.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New login" else "Edit login") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("Title") }, singleLine = true)
                OutlinedTextField(value = username, onValueChange = { username = it }, label = { Text("Username / Email") }, singleLine = true)
                OutlinedTextField(
                    value = password,
                    onValueChange = { password = it },
                    label = { Text("Password") },
                    singleLine = true,
                    trailingIcon = {
                        IconButton(onClick = { password = PasswordVaultRepository.generatePassword() }) {
                            Icon(Icons.Rounded.Refresh, contentDescription = "Generate")
                        }
                    }
                )
                OutlinedTextField(value = website, onValueChange = { website = it }, label = { Text("Website / Package") }, singleLine = true)
                OutlinedTextField(value = notes, onValueChange = { notes = it }, label = { Text("Notes") })
            }
        },
        confirmButton = {
            TextButton(
                enabled = title.isNotBlank() && password.isNotBlank(),
                onClick = {
                    onSave(
                        (initial ?: PasswordEntry(title = title, username = username, password = password)).copy(
                            title = title.trim(),
                            username = username.trim(),
                            password = password,
                            website = website.trim(),
                            notes = notes.trim()
                        )
                    )
                }
            ) { Text("Save") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun BackupPasswordDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pw by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            OutlinedTextField(
                value = pw,
                onValueChange = { pw = it },
                label = { Text("Backup passphrase") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true
            )
        },
        confirmButton = {
            TextButton(enabled = pw.length >= 4, onClick = { onConfirm(pw) }) { Text("Confirm") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
