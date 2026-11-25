package com.eli.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import java.io.InputStream

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.provider.OpenableColumns
import androidx.core.content.ContextCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.*

@Composable
fun MainScreen(viewModel: MainViewModel) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val context = LocalContext.current
        
        val permissions = arrayOf(
            Manifest.permission.NEARBY_WIFI_DEVICES
        )

        val permissionLauncher = com.yilai.stuff.core.rememberStuffMultiplePermissionsLauncher("files") { results ->
            if (results.all { it.value }) {
                viewModel.wifiDirectManager.broadcastLocalService()
                viewModel.wifiDirectManager.startServiceDiscovery()
            }
        }

        LaunchedEffect(Unit) {
            if (permissions.all { ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED }) {
                viewModel.wifiDirectManager.broadcastLocalService()
                viewModel.wifiDirectManager.startServiceDiscovery()
            } else {
                permissionLauncher.launch(permissions)
            }
        }

        val scope = rememberCoroutineScope()
        val fileLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri: Uri? ->
            uri?.let { pickedUri ->
                scope.launch {
                    try {
                        val (fileName, bytes) = withContext(Dispatchers.IO) {
                            val cr = context.contentResolver
                            var resolvedName: String? = null
                            cr.query(pickedUri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                                if (c.moveToFirst()) {
                                    val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                                    if (idx >= 0) resolvedName = c.getString(idx)
                                }
                            }
                            val name = resolvedName ?: pickedUri.lastPathSegment ?: "unknown"
                            val data = cr.openInputStream(pickedUri)?.use { it.readBytes() }
                            name to data
                        }
                        if (bytes != null) {
                            viewModel.handleFileSelection(pickedUri, fileName, bytes)
                        }
                    } catch (e: Exception) {
                        e.printStackTrace()
                        viewModel.statusMessage = "Error selecting file: ${e.message}"
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp)
                .padding(top = 50.dp, bottom = 100.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Share Files", style = MaterialTheme.typography.headlineMedium)
            Spacer(modifier = Modifier.height(16.dp))

            Button(onClick = { fileLauncher.launch("*/*") }) {
                Text("Pick File to Send")
            }

            Spacer(modifier = Modifier.height(8.dp))

            viewModel.selectedFileUri?.let {
                Text("File Selected: ${viewModel.selectedFileName}")
            } ?: Text("Select a file to send, or wait to receive.", style = MaterialTheme.typography.bodyMedium)

            Spacer(modifier = Modifier.height(24.dp))

            if (viewModel.isTransferring) {
                TransferProgress(
                    transferred = viewModel.totalBytesTransferred,
                    total = viewModel.totalBytesExpected,
                    progress = viewModel.uploadProgress
                )
                Spacer(modifier = Modifier.height(16.dp))
            }

            Text("Status: ${viewModel.statusMessage}", style = MaterialTheme.typography.bodyMedium)
            Spacer(modifier = Modifier.height(24.dp))

            if (viewModel.peers.isNotEmpty()) {
                Text("Nearby Peers:", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(8.dp))
                Column(modifier = Modifier.fillMaxWidth()) {
                    viewModel.peers.forEach { device ->
                        Button(
                            onClick = { viewModel.sendToPeer(device) },
                            modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                            enabled = !viewModel.isTransferring
                        ) {
                            Text(device.deviceName)
                        }
                    }
                }
            } else {
                Text("Looking for peers...", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
fun TransferProgress(transferred: Long, total: Long, progress: Float) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(8.dp)
        )
        Spacer(modifier = Modifier.height(4.dp))
        val transferredMb = transferred.toDouble() / (1024 * 1024)
        val totalMb = total.toDouble() / (1024 * 1024)
        val percentage = progress * 100
        Text(
            text = String.format(Locale.UK, "%.2f MB / %.2f MB (%.1f%%)", transferredMb, totalMb, percentage),
            style = MaterialTheme.typography.bodySmall
        )
    }
}
