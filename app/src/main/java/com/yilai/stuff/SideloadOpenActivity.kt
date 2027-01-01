package com.yilai.stuff

import android.content.Intent
import android.net.Uri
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
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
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
import com.yilai.stuff.core.MiniAppRegistry
import com.yilai.stuff.core.MiniAppWindowLauncher
import com.yilai.stuff.core.StuffRadii
import com.yilai.stuff.core.StuffThemeRoot
import com.yilai.stuff.core.sideload.StuffSideloadManifest
import com.yilai.stuff.core.sideload.StuffSideloadStore
import java.io.ByteArrayOutputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * The only exported entry point for `.stuffapp` files: file managers can "Open with Stuff" and
 * share sheets can "Share to Stuff". It never installs straight from the URI; the file is copied
 * into memory, checked like a picker-chosen bundle, and only installs after the confirmation.
 */
class SideloadOpenActivity : ComponentActivity() {

    private var incoming by mutableStateOf<Uri?>(null)
    private var startNonce by mutableStateOf(0)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        incoming = uriFrom(intent)
        setContent {
            StuffThemeRoot {
                SideloadOpenScreen(uri = incoming, attempt = startNonce, onClose = { finish() })
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        incoming = uriFrom(intent)
        startNonce++
    }

    private fun uriFrom(intent: Intent?): Uri? = when (intent?.action) {
        Intent.ACTION_VIEW -> intent.data
        Intent.ACTION_SEND -> sendStream(intent)
        else -> null
    }

    private fun sendStream(intent: Intent): Uri? {
        @Suppress("DEPRECATION")
        return intent.getParcelableExtra(Intent.EXTRA_STREAM)
            ?: intent.clipData?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.uri
    }
}

private sealed interface OpenState {
    data object Loading : OpenState
    data class Invalid(val message: String) : OpenState
    data class Confirm(val manifest: StuffSideloadManifest, val sha256: String, val bytes: ByteArray) : OpenState
    data class Done(val appId: String, val name: String) : OpenState
}

@Composable
private fun SideloadOpenScreen(uri: Uri?, attempt: Int, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember { mutableStateOf<OpenState>(OpenState.Loading) }
    var busy by remember { mutableStateOf(false) }

    LaunchedEffect(uri, attempt) {
        busy = false
        state = OpenState.Loading
        if (uri == null) {
            state = OpenState.Invalid("No file was handed to Stuff.")
            return@LaunchedEffect
        }
        val bytes = withContext(Dispatchers.IO) {
            runCatching { readBounded(context.contentResolver, uri) }.getOrNull()
        }
        if (bytes == null) {
            state = OpenState.Invalid("Could not read that file.")
            return@LaunchedEffect
        }
        val inspected = withContext(Dispatchers.IO) { StuffSideloadStore.inspectBundle(bytes) }
        state = if (inspected == null) {
            OpenState.Invalid("That file is not a .stuffapp bundle (no manifest.json).")
        } else {
            OpenState.Confirm(inspected.first, inspected.second, bytes)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        verticalArrangement = Arrangement.spacedBy(14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(24.dp))
        when (val current = state) {
            is OpenState.Loading -> {
                CircularProgressIndicator()
                Text("Reading bundle", style = MaterialTheme.typography.bodyMedium)
            }

            is OpenState.Invalid -> {
                Text("Can't open this file", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(current.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = onClose) { Text("Close") }
            }

            is OpenState.Confirm -> {
                val manifest = current.manifest
                Text("Install ${manifest.name}?", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Card(
                    shape = StuffRadii.mediumShape,
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                ) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("ID: ${manifest.id} · v${manifest.version}", style = MaterialTheme.typography.bodySmall)
                        Text("SHA-256: ${current.sha256.take(24)}...", style = MaterialTheme.typography.bodySmall)
                        if (!manifest.isSigned) {
                            Text(
                                "Warning: this bundle is unsigned. Verify the SHA-256 fingerprint before installing.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Text(
                            "Capabilities: ${manifest.capabilities.joinToString().ifBlank { "none" }}",
                            style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = onClose, enabled = !busy) { Text("Cancel") }
                    Button(
                        enabled = !busy,
                        onClick = {
                            busy = true
                            scope.launch {
                                val result = withContext(Dispatchers.IO) {
                                    StuffSideloadStore.installWebBundleBytes(context.applicationContext, current.bytes)
                                }
                                result.onSuccess { record ->
                                    withContext(Dispatchers.IO) {
                                        runCatching {
                                            MiniAppRegistry.syncSideloaded(
                                                context.applicationContext,
                                                com.eli.appstore.R.mipmap.ic_miniapp_appstore
                                            )
                                        }
                                    }
                                    Toast.makeText(context, "Installed ${record.manifest.name}", Toast.LENGTH_SHORT).show()
                                    state = OpenState.Done(record.manifest.id, record.manifest.name)
                                }.onFailure { err ->
                                    busy = false
                                    Toast.makeText(context, err.message ?: "Install failed", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    ) { Text(if (busy) "Installing..." else "Install") }
                }
            }

            is OpenState.Done -> {
                Text("${current.name} installed", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold)
                Text(
                    "It is in your app drawer and in Settings -> Storage under Mini apps.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Button(
                    onClick = {
                        MiniAppWindowLauncher.launch(context, current.appId)
                        onClose()
                    }
                ) { Text("Open") }
                OutlinedButton(onClick = onClose) { Text("Done") }
            }
        }
    }
}

/** Reads at most one byte over the bundle limit so the store can reject it by name. */
private fun readBounded(resolver: android.content.ContentResolver, uri: Uri): ByteArray? {
    val cap = StuffSideloadStore.MAX_ZIP_BYTES + 1
    val out = ByteArrayOutputStream()
    resolver.openInputStream(uri)?.use { input ->
        val chunk = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(chunk)
            if (read <= 0) break
            if (out.size() + read > cap) break
            out.write(chunk, 0, read)
        }
    } ?: return null
    return out.toByteArray()
}
