package com.eli.files

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.dp
import org.json.JSONArray
import java.text.SimpleDateFormat
import java.util.*
import androidx.compose.foundation.clickable
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder

data class RemoteFile(val name: String, val isDirectory: Boolean, val size: Long, val lastModified: Long)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RemoteScreen(viewModel: MainViewModel) {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        var currentPath by remember { mutableStateOf("") }
        var files by remember { mutableStateOf<List<RemoteFile>>(emptyList()) }
        var loading by remember { mutableStateOf(false) }
        var loadError by remember { mutableStateOf<String?>(null) }
        var reloadTick by remember { mutableIntStateOf(0) }

        val peerIp = viewModel.peerIp

        LaunchedEffect(peerIp, currentPath, reloadTick) {
            if (peerIp != null) {
                loading = true
                loadError = null
                val jsonStr = FileTransfer.listRemote(peerIp, currentPath)
                if (jsonStr != null) {
                    try {
                        val array = JSONArray(jsonStr)
                        val list = mutableListOf<RemoteFile>()
                        for (i in 0 until array.length()) {
                            val obj = array.getJSONObject(i)
                            list.add(
                                RemoteFile(
                                    name = obj.getString("name"),
                                    isDirectory = obj.getBoolean("isDirectory"),
                                    size = obj.getLong("size"),
                                    lastModified = obj.getLong("lastModified")
                                )
                            )
                        }
                        files = list.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                    } catch (_: Exception) {
                        files = emptyList()
                        loadError = "Could not read remote folder."
                    }
                } else {
                    files = emptyList()
                    loadError = "Could not reach peer folder."
                }
                loading = false
            } else {
                files = emptyList()
                loadError = null
            }
        }

        val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
            .asPaddingValues().calculateTopPadding()
        val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
            .asPaddingValues().calculateBottomPadding()

        com.yilai.stuff.core.StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                com.yilai.stuff.kit.StuffMiniAppHeader(
                    title = if (currentPath.isEmpty()) "Remote" else currentPath,
                    onBack = if (currentPath.isNotEmpty()) {
                        {
                            val lastSlash = currentPath.lastIndexOf('/')
                            currentPath = if (lastSlash > 0) currentPath.substring(0, lastSlash) else ""
                        }
                    } else null,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        ) { sourceModifier ->
            Box(modifier = sourceModifier.fillMaxSize()) {
                if (peerIp == null) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(androidx.compose.foundation.rememberScrollState()),
                        contentAlignment = Alignment.Center
                    ) {
                        com.yilai.stuff.kit.StuffStateView(
                            state = com.yilai.stuff.kit.StuffScreenState.Empty(
                                glyph = Icons.Rounded.CloudOff,
                                message = "No peer connected."
                            )
                        )
                    }
                } else {
                    val contentTop = topInset + com.yilai.stuff.kit.StuffSpace.header + com.yilai.stuff.kit.StuffSpace.gapTight
                    if (loading && files.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = contentTop + com.yilai.stuff.kit.StuffSpace.gapTight),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            com.yilai.stuff.kit.StuffSkeletonRows(count = 4)
                        }
                    } else if (loadError != null) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = contentTop),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                com.yilai.stuff.kit.StuffStateView(
                                    state = com.yilai.stuff.kit.StuffScreenState.Empty(
                                        glyph = Icons.Rounded.CloudOff,
                                        message = loadError ?: "Could not load folder."
                                    )
                                )
                                Button(onClick = { reloadTick++ }) {
                                    Text("Retry")
                                }
                            }
                        }
                    } else if (files.isEmpty()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(top = contentTop),
                            contentAlignment = Alignment.TopCenter
                        ) {
                            com.yilai.stuff.kit.StuffStateView(
                                state = com.yilai.stuff.kit.StuffScreenState.Empty(
                                    glyph = Icons.Rounded.CloudOff,
                                    message = "This folder is empty."
                                )
                            )
                        }
                    } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            top = contentTop,
                            bottom = bottomInset + 104.dp,
                            start = com.yilai.stuff.kit.StuffSpace.gutter,
                            end = com.yilai.stuff.kit.StuffSpace.gutter
                        ),
                        verticalArrangement = Arrangement.spacedBy(com.yilai.stuff.kit.StuffSpace.gapTight)
                    ) {
                        items(files) { file ->
                            val sdf = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.UK) }
                            val lastModified = sdf.format(Date(file.lastModified))
                            com.yilai.stuff.kit.StuffListRow(
                                title = file.name,
                                subtitle = if (file.isDirectory) "Folder · $lastModified" else "${formatFileSize(file.size)} · $lastModified",
                                leading = {
                                    Icon(
                                        imageVector = if (file.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                },
                                onClick = {
                                    if (viewModel.isTransferring) return@StuffListRow
                                    if (file.isDirectory) {
                                        currentPath = if (currentPath.isEmpty()) file.name else "$currentPath/${file.name}"
                                    } else {
                                        viewModel.statusMessage = "Downloading ${file.name}..."
                                        viewModel.isTransferring = true
                                        viewModel.viewModelScope.launch {
                                            val content = FileTransfer.downloadRemote(peerIp, if (currentPath.isEmpty()) file.name else "$currentPath/${file.name}") { transferred, total ->
                                                viewModel.totalBytesTransferred = transferred
                                                viewModel.totalBytesExpected = total
                                                viewModel.uploadProgress = if (total > 0) transferred.toFloat() / total else 0f
                                                viewModel.publishTransferCapsule(file.name, viewModel.uploadProgress, true)
                                            }
                                            viewModel.publishTransferCapsule(file.name, 1f, false)
                                            if (content != null) {
                                                val saved = withContext(Dispatchers.IO) {
                                                    try {
                                                        val downloadsDir = android.os.Environment.getExternalStoragePublicDirectory(android.os.Environment.DIRECTORY_DOWNLOADS)
                                                        val safeName = java.io.File(file.name).name
                                                        if (safeName.isBlank() || safeName == "." || safeName == "..") {
                                                            return@withContext false
                                                        }
                                                        val rootCanonical = downloadsDir.canonicalFile
                                                        val savedFile = java.io.File(rootCanonical, safeName).canonicalFile
                                                        if (!savedFile.path.startsWith(rootCanonical.path + java.io.File.separator)) {
                                                            return@withContext false
                                                        }
                                                        savedFile.writeBytes(content)
                                                        true
                                                    } catch (_: Exception) {
                                                        false
                                                    }
                                                }
                                                viewModel.statusMessage = if (saved) "Downloaded ${file.name} to Downloads!" else "Save failed."
                                            } else {
                                                viewModel.statusMessage = "Download failed."
                                            }
                                            viewModel.isTransferring = false
                                        }
                                    }
                                }
                            )
                        }
                    }
                    }
                }
            }
        }
    }
}
