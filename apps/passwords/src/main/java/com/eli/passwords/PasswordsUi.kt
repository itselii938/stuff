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
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import com.eli.passwords.domain.PasswordDomain
import com.eli.passwords.domain.PasswordStrength
import com.yilai.stuff.core.StuffRadii
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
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
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val initialLoad = remember { repo.loadAllResult() }
    var entries by remember { mutableStateOf(initialLoad.getOrDefault(emptyList())) }
    var loadError by remember { mutableStateOf(initialLoad.exceptionOrNull()?.message) }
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
    var detailTarget by remember { mutableStateOf<PasswordEntry?>(null) }
    var showAdd by remember { mutableStateOf(false) }
    var showMenu by remember { mutableStateOf(false) }
    var backupMode by remember { mutableStateOf<String?>(null) } // "export" | "import_vault"
    var pendingImportUri by remember { mutableStateOf<Uri?>(null) }
    var revealedIds by remember { mutableStateOf(setOf<String>()) }
    var deleteTarget by remember { mutableStateOf<PasswordEntry?>(null) }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                revealedIds = emptySet()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    fun reloadVault() {
        repo.loadAllResult()
            .onSuccess {
                entries = it
                loadError = null
            }
            .onFailure {
                loadError = it.message ?: "Unable to decrypt password vault."
            }
    }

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
            scope.launch {
                val res = withContext(Dispatchers.IO) {
                    runCatching {
                        val stream = context.contentResolver.openInputStream(uri)
                            ?: throw IOException("Unable to open selected file")
                        val text = stream.bufferedReader().use { it.readText() }
                        val count = repo.importCsvOrJson(text)
                        val refreshed = repo.loadAll()
                        count to refreshed
                    }
                }
                res.onSuccess { (count, refreshed) ->
                    entries = refreshed
                    loadError = null
                    val msg = if (count == 0) "No new passwords (all duplicates)" else "Imported $count passwords"
                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                }.onFailure {
                    Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val categories = remember(entries) {
        (PasswordDomain.DEFAULT_CATEGORIES + entries.map { it.category }.filter { it.isNotBlank() }).distinct()
    }

    val filtered = remember(entries, query, selectedCategory, favoritesOnly) {
        PasswordDomain.filterEntries(
            entries = entries,
            query = query,
            categoryFilter = selectedCategory,
            favoritesOnly = favoritesOnly
        )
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
                    onClick = {
                        if (loadError != null) {
                            Toast.makeText(context, "Unlock or retry vault before adding entries", Toast.LENGTH_SHORT).show()
                        } else {
                            showAdd = true
                        }
                    },
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(20.dp)
                )
            }
        ) { sourceModifier ->
            if (loadError != null) {
                Box(
                    modifier = sourceModifier
                        .fillMaxSize()
                        .padding(top = topInset + stuffHeaderHeight(true)),
                    contentAlignment = Alignment.TopCenter
                ) {
                    StuffStateView(
                        state = StuffScreenState.Error(
                            message = "Unable to decrypt password vault. Existing data was protected.",
                            onRetry = { reloadVault() }
                        )
                    )
                }
            } else if (filtered.isEmpty()) {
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
                    item(key = "filter_pills") {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(bottom = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterPill(
                                label = "All",
                                selected = !favoritesOnly && selectedCategory == null,
                                onClick = {
                                    favoritesOnly = false
                                    selectedCategory = null
                                }
                            )
                            FilterPill(
                                label = "Favourites",
                                selected = favoritesOnly,
                                onClick = { favoritesOnly = !favoritesOnly }
                            )
                            categories.forEach { cat ->
                                FilterPill(
                                    label = cat,
                                    selected = selectedCategory == cat,
                                    onClick = {
                                        selectedCategory = if (selectedCategory == cat) null else cat
                                    }
                                )
                            }
                        }
                    }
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
                            onClick = { detailTarget = item }
                        )
                    }
                }
            }
        }
    }

    detailTarget?.let { selected ->
        val fresh = entries.firstOrNull { it.id == selected.id } ?: selected
        PasswordDetailSheet(
            entry = fresh,
            onDismiss = { detailTarget = null },
            onCopy = { label, value, secret -> copySensitive(label, value, secret) },
            onToggleFavorite = {
                runCatching {
                    entries = repo.upsert(fresh.copy(isFavorite = !fresh.isFavorite))
                }.onFailure {
                    Toast.makeText(context, "Save failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            },
            onEdit = {
                detailTarget = null
                editing = fresh
            },
            onDelete = {
                detailTarget = null
                deleteTarget = fresh
            }
        )
    }

    deleteTarget?.let { item ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { deleteTarget = null },
            title = "Delete ${item.title}?",
            message = "The login and password are removed from this device.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                runCatching {
                    entries = repo.delete(item.id)
                }.onFailure {
                    Toast.makeText(context, "Delete failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
                deleteTarget = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { deleteTarget = null },
        )
    }

    if (showAdd || editing != null) {
        PasswordEditorDialog(
            initial = editing,
            onDismiss = { showAdd = false; editing = null },
            onSave = { saved ->
                runCatching {
                    entries = repo.upsert(saved)
                    showAdd = false
                    editing = null
                }.onFailure {
                    Toast.makeText(context, "Save failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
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
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        runCatching {
                            if (mode == "export") {
                                val bytes = repo.exportStuffVault(pw)
                                val out = context.contentResolver.openOutputStream(uri)
                                    ?: throw IOException("Unable to open destination file")
                                out.use { it.write(bytes) }
                                "Exported encrypted .stuffvault" to null
                            } else {
                                val input = context.contentResolver.openInputStream(uri)
                                    ?: throw IOException("Unable to open selected file")
                                val bytes = input.use { it.readBytes() }
                                val count = repo.importStuffVault(bytes, pw)
                                val refreshed = repo.loadAll()
                                val msg = if (count == 0) "No new entries (all duplicates)" else "Imported $count entries"
                                msg to refreshed
                            }
                        }
                    }
                    res.onSuccess { (msg, refreshed) ->
                        if (refreshed != null) {
                            entries = refreshed
                            loadError = null
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(context, "Failed: ${it.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun FilterPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        shape = StuffRadii.pillShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        modifier = Modifier
            .clip(StuffRadii.pillShape)
            .clickable(onClick = onClick)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun PasswordDetailSheet(
    entry: PasswordEntry,
    onDismiss: () -> Unit,
    onCopy: (label: String, value: String, secret: Boolean) -> Unit,
    onToggleFavorite: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit
) {
    var revealed by remember(entry.id) { mutableStateOf(false) }
    val strength = remember(entry.password) { PasswordDomain.classifyStrength(entry.password) }

    com.yilai.stuff.core.StuffPopupSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 540.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = "${entry.category} · ${strength.label}",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                IconButton(onClick = onToggleFavorite) {
                    Icon(
                        imageVector = if (entry.isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = if (entry.isFavorite) "Remove from Favourites" else "Add to Favourites",
                        tint = if (entry.isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onEdit) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit login")
                }
            }

            HorizontalDivider()

            if (entry.username.isNotBlank()) {
                DetailCopyRow(
                    label = "Username / Email",
                    value = entry.username,
                    onCopy = { onCopy("Username", entry.username, false) }
                )
            }

            DetailCopyRow(
                label = "Password",
                value = if (revealed) entry.password else "•".repeat(entry.password.length.coerceIn(8, 18)),
                trailingExtra = {
                    IconButton(onClick = { revealed = !revealed }) {
                        Icon(
                            imageVector = if (revealed) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = if (revealed) "Hide password" else "Show password"
                        )
                    }
                },
                onCopy = { onCopy("Password", entry.password, true) }
            )

            if (entry.website.isNotBlank()) {
                DetailCopyRow(
                    label = "Website / Package",
                    value = entry.website,
                    onCopy = { onCopy("Website", entry.website, false) }
                )
            }

            if (entry.tags.isNotEmpty()) {
                DetailCopyRow(
                    label = "Tags",
                    value = entry.tags.joinToString(", "),
                    onCopy = { onCopy("Tags", entry.tags.joinToString(", "), false) }
                )
            }

            if (entry.notes.isNotBlank()) {
                DetailCopyRow(
                    label = "Notes",
                    value = entry.notes,
                    onCopy = { onCopy("Notes", entry.notes, false) }
                )
            }

            OutlinedButton(
                onClick = onDelete,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Delete, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Delete ${entry.title}")
            }
        }
    }
}

@Composable
private fun DetailCopyRow(
    label: String,
    value: String,
    onCopy: () -> Unit,
    trailingExtra: (@Composable () -> Unit)? = null
) {
    Surface(
        shape = StuffRadii.mediumShape,
        color = MaterialTheme.colorScheme.surfaceContainerLow,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium
                )
            }
            trailingExtra?.invoke()
            IconButton(onClick = onCopy) {
                Icon(Icons.Rounded.ContentCopy, contentDescription = "Copy $label")
            }
        }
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
    var password by remember { mutableStateOf(initial?.password ?: PasswordDomain.generatePassword()) }
    var website by remember { mutableStateOf(initial?.website.orEmpty()) }
    var notes by remember { mutableStateOf(initial?.notes.orEmpty()) }
    var category by remember { mutableStateOf(initial?.category?.ifBlank { "General" } ?: "General") }
    var isFavorite by remember { mutableStateOf(initial?.isFavorite ?: false) }
    var tagsRaw by remember { mutableStateOf(initial?.tags?.joinToString(", ").orEmpty()) }

    var genLength by remember { mutableStateOf(20) }
    var genUpper by remember { mutableStateOf(true) }
    var genNumbers by remember { mutableStateOf(true) }
    var genSymbols by remember { mutableStateOf(true) }

    val strength = remember(password) { PasswordDomain.classifyStrength(password) }

    com.yilai.stuff.core.StuffPopupSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 560.dp)
                .imePadding()
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (initial == null) "New login" else "Edit login",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.SemiBold
                )
                IconButton(onClick = { isFavorite = !isFavorite }) {
                    Icon(
                        imageVector = if (isFavorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = "Favourite",
                        tint = if (isFavorite) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            OutlinedTextField(
                value = title,
                onValueChange = { title = it },
                label = { Text("Title") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = username,
                onValueChange = { username = it },
                label = { Text("Username / Email") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = password,
                onValueChange = { password = it },
                label = { Text("Password (${strength.label})") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth(),
                trailingIcon = {
                    IconButton(onClick = {
                        password = PasswordDomain.generatePassword(
                            length = genLength,
                            includeUpper = genUpper,
                            includeNumbers = genNumbers,
                            includeSymbols = genSymbols
                        )
                    }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Generate password")
                    }
                }
            )
            Surface(
                shape = StuffRadii.mediumShape,
                color = MaterialTheme.colorScheme.surfaceContainerLow,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Generator length", style = MaterialTheme.typography.labelMedium)
                        Text("$genLength chars", style = MaterialTheme.typography.labelMedium)
                    }
                    Slider(
                        value = genLength.toFloat(),
                        onValueChange = { genLength = it.toInt().coerceIn(8, 40) },
                        valueRange = 8f..40f
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterPill("A-Z", genUpper) { genUpper = !genUpper }
                        FilterPill("0-9", genNumbers) { genNumbers = !genNumbers }
                        FilterPill("!@#", genSymbols) { genSymbols = !genSymbols }
                    }
                }
            }
            OutlinedTextField(
                value = website,
                onValueChange = { website = it },
                label = { Text("Website / Package") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            Text("Category", style = MaterialTheme.typography.labelMedium)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                PasswordDomain.DEFAULT_CATEGORIES.forEach { cat ->
                    FilterPill(cat, category == cat) { category = cat }
                }
            }
            OutlinedTextField(
                value = tagsRaw,
                onValueChange = { tagsRaw = it },
                label = { Text("Tags (comma separated)") },
                singleLine = true,
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = notes,
                onValueChange = { notes = it },
                label = { Text("Notes") },
                shape = StuffRadii.mediumShape,
                modifier = Modifier.fillMaxWidth()
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Cancel")
                }
                Button(
                    onClick = {
                        val parsedTags = tagsRaw.split(',').map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                        onSave(
                            (initial ?: PasswordEntry(title = title, username = username, password = password)).copy(
                                title = title.trim(),
                                username = username.trim(),
                                password = password,
                                website = website.trim(),
                                notes = notes.trim(),
                                category = category,
                                isFavorite = isFavorite,
                                tags = parsedTags
                            )
                        )
                    },
                    enabled = title.isNotBlank() && password.isNotBlank(),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("Save")
                }
            }
        }
    }
}

@Composable
private fun BackupPasswordDialog(
    title: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var pw by remember { mutableStateOf("") }
    com.yilai.stuff.core.StuffPopup(
        onDismissRequest = onDismiss,
        title = title,
        primaryLabel = "Confirm",
        primaryEnabled = pw.length >= 4,
        onPrimaryClick = { onConfirm(pw) },
        secondaryLabel = "Cancel",
        onSecondaryClick = onDismiss,
    ) {
        OutlinedTextField(
            value = pw,
            onValueChange = { pw = it },
            label = { Text("Backup passphrase") },
            visualTransformation = PasswordVisualTransformation(),
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
    }
}
