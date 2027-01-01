package com.eli.files

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.kit.StuffMiniAppHeader
import com.yilai.stuff.kit.StuffSpace
import com.yilai.stuff.kit.stuffHeaderHeight
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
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
                            viewModel.checkAndSendFile()
                        }
                    } catch (e: Exception) {
                        viewModel.statusMessage = "Could not read that file"
                    }
                }
            }
        }

        val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
        StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                StuffMiniAppHeader(title = "Files", modifier = Modifier.align(Alignment.TopCenter))
            }
        ) { sourceModifier ->
        Column(
            modifier = sourceModifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = StuffSpace.gutter)
                .padding(top = topInset + stuffHeaderHeight(false) + StuffSpace.gapTight, bottom = 100.dp),
            horizontalAlignment = Alignment.Start
        ) {
            Surface(
                shape = com.yilai.stuff.core.StuffRadii.largeShape,
                color = MaterialTheme.colorScheme.surfaceContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(
                                    if (viewModel.peers.isEmpty()) MaterialTheme.colorScheme.outline
                                    else MaterialTheme.colorScheme.primary
                                )
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            "Ready",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        if (viewModel.peers.isEmpty()) "Searching for nearby devices" else "${viewModel.peers.size} nearby",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(14.dp))
                    Button(
                        onClick = { fileLauncher.launch("*/*") },
                        shape = com.yilai.stuff.core.StuffRadii.mediumShape,
                        modifier = Modifier.fillMaxWidth().height(52.dp)
                    ) {
                        Text("Send a file")
                    }
                    viewModel.selectedFileUri?.let {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            viewModel.selectedFileName ?: "",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (viewModel.isTransferring) {
                Spacer(modifier = Modifier.height(16.dp))
                TransferProgress(
                    transferred = viewModel.totalBytesTransferred,
                    total = viewModel.totalBytesExpected,
                    progress = viewModel.uploadProgress
                )
            }

            if (viewModel.peers.isNotEmpty()) {
                Spacer(modifier = Modifier.height(24.dp))
                Text(
                    "Nearby",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(8.dp))
                viewModel.peers.forEach { device ->
                    Surface(
                        shape = com.yilai.stuff.core.StuffRadii.mediumShape,
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .clickable(enabled = !viewModel.isTransferring) { viewModel.sendToPeer(device) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 16.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.AutoMirrored.Rounded.Send,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(device.deviceName, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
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
