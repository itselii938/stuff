package com.eli.authenticator

import android.Manifest
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.PersistableBundle
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.QrCodeScanner
import androidx.compose.material.icons.rounded.Upload
import androidx.compose.material.icons.rounded.VerifiedUser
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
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
import com.yilai.stuff.core.StuffFloatingSearchBar
import com.yilai.stuff.core.StuffFloatingTopBar
import com.yilai.stuff.core.StuffGlassFab
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffThemeRoot
import com.yilai.stuff.core.launchFilePicker
import com.yilai.stuff.vault.TotpAccount
import com.yilai.stuff.vault.TotpEngine
import com.yilai.stuff.vault.VaultBiometricGate
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException
import java.util.UUID

internal object Base32Validation {
    private val BASE32_REGEX = Regex("^[A-Z2-7]+=*$")
    private val STRIP_REGEX = Regex("[\\s-]+")

    fun normalize(raw: String): String = raw.replace(STRIP_REGEX, "").uppercase()

    fun isValid(raw: String): Boolean {
        val normalized = normalize(raw)
        if (normalized.isEmpty()) return false
        if (!BASE32_REGEX.matches(normalized)) return false
        return TotpEngine.decodeBase32(normalized).isNotEmpty()
    }
}

@Composable
internal fun AuthenticatorScreen(repo: TotpVaultRepository) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val initialLoad = remember { repo.loadAllResult() }
    var accounts by remember { mutableStateOf(initialLoad.getOrDefault(emptyList())) }
    var loadError by remember { mutableStateOf(initialLoad.exceptionOrNull()?.message) }
    var query by remember { mutableStateOf("") }
    var nowMs by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var showScanner by remember { mutableStateOf(false) }
    var showManualDialog by remember { mutableStateOf(false) }
    var exportQrAccount by remember { mutableStateOf<TotpAccount?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var backupMode by remember { mutableStateOf<String?>(null) }
    var backupUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var menuAccount by remember { mutableStateOf<TotpAccount?>(null) }
    var deleteAccount by remember { mutableStateOf<TotpAccount?>(null) }
    var searchFocused by remember { mutableStateOf(false) }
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

    LaunchedEffect(Unit) {
        while (true) {
            nowMs = System.currentTimeMillis()
            delay(1000L - Math.floorMod(nowMs, 1000L) + 16L)
        }
    }

    fun reloadVault() {
        repo.loadAllResult()
            .onSuccess {
                accounts = it
                loadError = null
            }
            .onFailure {
                loadError = it.message ?: "Unable to decrypt authenticator vault."
            }
    }

    val cameraPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) showScanner = true
        else Toast.makeText(context, "Camera permission required to scan QR", Toast.LENGTH_SHORT).show()
    }

    val exportBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        if (uri != null) {
            backupUri = uri
            backupMode = "export"
        }
    }

    val importBackupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            backupUri = uri
            backupMode = "import"
        }
    }

    val filtered = remember(accounts, query) {
        if (query.isBlank()) accounts
        else {
            val q = query.lowercase()
            accounts.filter {
                it.issuer.lowercase().contains(q) || it.accountName.lowercase().contains(q)
            }
        }
    }

    fun copyCode(code: String) {
        val cm = context.getSystemService(ClipboardManager::class.java)
        val clip = ClipData.newPlainText("2FA Code", code).apply {
            description.extras = PersistableBundle().apply {
                putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            }
        }
        cm.setPrimaryClip(clip)
        Toast.makeText(context, "Code copied", Toast.LENGTH_SHORT).show()
    }

    if (showScanner) {
        TotpQrScannerOverlay(
            onScanned = { uri ->
                showScanner = false
                runCatching {
                    val added = repo.importOtpAuthUri(uri)
                    if (added != null) {
                        accounts = repo.loadAll()
                        loadError = null
                        Toast.makeText(context, "Added ${added.issuer}", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, "Invalid otpauth QR", Toast.LENGTH_SHORT).show()
                    }
                }.onFailure {
                    Toast.makeText(context, "Import failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            },
            onClose = { showScanner = false }
        )
        return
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
                        title = "Authenticator",
                        subtitle = if (accounts.isEmpty()) null else "${
                            accounts.size
                        } ${if (accounts.size == 1) "account" else "accounts"}",
                        search = StuffSearchSpec(
                            query = query,
                            onQueryChange = { query = it },
                            placeholder = "Search accounts"
                        ),
                        collapse = chromeT,
                        onFocusChange = { searchFocused = it },
                        actions = {
                            StuffGlassIconButton(
                                icon = Icons.Rounded.QrCodeScanner,
                                contentDescription = "Scan QR",
                                onClick = {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.CAMERA
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) showScanner = true
                                    else cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
                                }
                            )
                            Box {
                                StuffGlassIconButton(
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = "More",
                                    onClick = { showMenu = true }
                                )
                                DropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
                                    DropdownMenuItem(
                                        text = { Text("Add manually") },
                                        leadingIcon = { Icon(Icons.Rounded.Add, null) },
                                        onClick = { showMenu = false; showManualDialog = true }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Export .stuffvault") },
                                        leadingIcon = { Icon(Icons.Rounded.Upload, null) },
                                        onClick = {
                                            showMenu = false
                                            exportBackupLauncher.launchFilePicker(context, "stuff-authenticator.stuffvault")
                                        }
                                    )
                                    DropdownMenuItem(
                                        text = { Text("Import .stuffvault") },
                                        leadingIcon = { Icon(Icons.Rounded.Download, null) },
                                        onClick = {
                                            showMenu = false
                                            importBackupLauncher.launchFilePicker(context, arrayOf("*/*"))
                                        }
                                    )
                                }
                            }
                        }
                    )
                }

                StuffGlassFab(
                    icon = Icons.Rounded.Add,
                    contentDescription = "Add account",
                    onClick = {
                        if (loadError != null) {
                            Toast.makeText(context, "Retry vault before adding accounts", Toast.LENGTH_SHORT).show()
                        } else {
                            showManualDialog = true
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
                            message = "Unable to decrypt authenticator vault. Existing data was protected.",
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
                                glyph = Icons.Rounded.VerifiedUser,
                                message = "Nothing matches \"$query\"."
                            )
                        } else {
                            StuffScreenState.Empty(
                                glyph = Icons.Rounded.VerifiedUser,
                                message = "No accounts yet.",
                                actionLabel = "Add one",
                                onAction = { showManualDialog = true }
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
                    items(filtered, key = { it.id }) { account ->
                        val code = TotpEngine.generateCode(
                            secretBase32 = account.secretBase32,
                            timeMillis = nowMs,
                            digits = account.digits,
                            periodSec = account.periodSec,
                            algorithm = account.algorithm
                        )
                        val remaining = TotpEngine.remainingSeconds(nowMs, account.periodSec)
                        val progress = remaining.toFloat() / account.periodSec.toFloat()
                        val formatted = if (code.length == 6) "${code.substring(0, 3)} ${code.substring(3)}" else code
                        val primary = MaterialTheme.colorScheme.primary
                        val track = MaterialTheme.colorScheme.surfaceVariant

                        StuffListRow(
                            title = account.issuer,
                            subtitle = account.accountName,
                            trailing = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(StuffSpace.gapTight)
                                ) {
                                    Text(
                                        formatted,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontFamily = FontFamily.Monospace,
                                        fontWeight = FontWeight.Bold,
                                        color = primary
                                    )
                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(34.dp)) {
                                        Canvas(modifier = Modifier.fillMaxSize()) {
                                            drawArc(
                                                color = track,
                                                startAngle = 0f,
                                                sweepAngle = 360f,
                                                useCenter = false,
                                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                                            )
                                            drawArc(
                                                color = primary,
                                                startAngle = -90f,
                                                sweepAngle = 360f * progress,
                                                useCenter = false,
                                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                                            )
                                        }
                                        Text(
                                            "$remaining",
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                    Box {
                                        IconButton(
                                            onClick = { menuAccount = account },
                                            modifier = Modifier.size(32.dp)
                                        ) {
                                            Icon(
                                                Icons.Rounded.MoreVert,
                                                contentDescription = "Actions",
                                                tint = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        DropdownMenu(
                                            expanded = menuAccount?.id == account.id,
                                            onDismissRequest = { menuAccount = null }
                                        ) {
                                            DropdownMenuItem(
                                                text = { Text("Show QR") },
                                                leadingIcon = { Icon(Icons.Rounded.QrCode2, null) },
                                                onClick = {
                                                    menuAccount = null
                                                    exportQrAccount = account
                                                }
                                            )
                                            DropdownMenuItem(
                                                text = { Text("Delete") },
                                                leadingIcon = { Icon(Icons.Rounded.Delete, null) },
                                                onClick = {
                                                    menuAccount = null
                                                    deleteAccount = account
                                                }
                                            )
                                        }
                                    }
                                }
                            },
                            onClick = { copyCode(code) }
                        )
                    }
                }
            }
        }
    }

    if (showManualDialog) {
        var issuer by remember { mutableStateOf("") }
        var accountName by remember { mutableStateOf("") }
        var secret by remember { mutableStateOf("") }
        val normalizedSecret = Base32Validation.normalize(secret)
        val secretValid = Base32Validation.isValid(secret)
        val showSecretError = secret.isNotBlank() && !secretValid
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showManualDialog = false },
            title = "Add 2FA Account",
            primaryLabel = "Add",
            primaryEnabled = secretValid,
            onPrimaryClick = {
                val acc = TotpAccount(
                    id = UUID.randomUUID().toString(),
                    issuer = issuer.trim().ifBlank { "Account" },
                    accountName = accountName.trim().ifBlank { "default" },
                    secretBase32 = normalizedSecret
                )
                runCatching {
                    accounts = repo.addOrUpdate(acc)
                    showManualDialog = false
                }.onFailure {
                    Toast.makeText(context, "Save failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showManualDialog = false },
        ) {
            OutlinedTextField(value = issuer, onValueChange = { issuer = it }, label = { Text("Issuer (e.g. GitHub)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(value = accountName, onValueChange = { accountName = it }, label = { Text("Account / Email") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(
                value = secret,
                onValueChange = { secret = it },
                label = { Text("Base32 Secret") },
                singleLine = true,
                isError = showSecretError,
                supportingText = if (showSecretError) {
                    { Text("Use valid Base32 characters (A-Z, 2-7, optional = padding)") }
                } else null,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }

    deleteAccount?.let { acc ->
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { deleteAccount = null },
            title = "Delete ${acc.issuer}?",
            message = "The account and its secret are removed from this device.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                runCatching {
                    accounts = repo.delete(acc.id)
                }.onFailure {
                    Toast.makeText(context, "Delete failed: ${it.message}", Toast.LENGTH_SHORT).show()
                }
                deleteAccount = null
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { deleteAccount = null },
        )
    }

    exportQrAccount?.let { acc ->
        TotpQrExportDialog(
            title = "${acc.issuer} (${acc.accountName})",
            otpAuthUri = TotpEngine.toOtpAuthUri(acc),
            onDismiss = { exportQrAccount = null }
        )
    }

    if (backupMode != null && backupUri != null) {
        var pw by remember { mutableStateOf("") }
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { backupMode = null; backupUri = null },
            title = if (backupMode == "export") "Encrypt .stuffvault" else "Decrypt .stuffvault",
            primaryLabel = "Confirm",
            primaryEnabled = pw.length >= 4,
            onPrimaryClick = {
                val uri = backupUri!!
                val mode = backupMode!!
                backupMode = null
                backupUri = null
                scope.launch {
                    val res = withContext(Dispatchers.IO) {
                        runCatching {
                            if (mode == "export") {
                                val bytes = repo.exportStuffVault(pw)
                                val out = context.contentResolver.openOutputStream(uri)
                                    ?: throw IOException("Unable to open destination file")
                                out.use { it.write(bytes) }
                                "Exported 2FA backup" to null
                            } else {
                                val input = context.contentResolver.openInputStream(uri)
                                    ?: throw IOException("Unable to open selected file")
                                val bytes = input.use { it.readBytes() }
                                val count = repo.importStuffVault(bytes, pw)
                                val refreshed = repo.loadAll()
                                val msg = if (count == 0) "No new accounts (all duplicates)" else "Imported $count accounts"
                                msg to refreshed
                            }
                        }
                    }
                    res.onSuccess { (msg, refreshed) ->
                        if (refreshed != null) {
                            accounts = refreshed
                            loadError = null
                        }
                        Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                    }.onFailure {
                        Toast.makeText(context, "Failed: ${it.message}", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { backupMode = null; backupUri = null },
        ) {
            OutlinedTextField(
                value = pw,
                onValueChange = { pw = it },
                label = { Text("Passphrase") },
                visualTransformation = PasswordVisualTransformation(),
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
