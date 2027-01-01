package com.eli.files

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.log10
import kotlin.math.pow
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Description

private sealed interface DirLoadState {
    data object Loading : DirLoadState
    data object Restricted : DirLoadState
    data object Empty : DirLoadState
    data class Ready(val entries: List<Pair<File, String>>) : DirLoadState
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalFileScreen() {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val context = LocalContext.current
        val lifecycleOwner = LocalLifecycleOwner.current
        var hasPermission by remember {
            mutableStateOf(Environment.isExternalStorageManager())
        }

        DisposableEffect(lifecycleOwner) {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME) {
                    hasPermission = Environment.isExternalStorageManager()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }


        if (!hasPermission) {
            val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
                .asPaddingValues().calculateTopPadding()
            fun requestAccess() {
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:${context.packageName}")
                    context.startActivity(intent)
                } catch (e: Exception) {
                    val intent = Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION)
                    context.startActivity(intent)
                }
            }
            Box(modifier = Modifier.fillMaxSize()) {
                com.yilai.stuff.kit.StuffMiniAppHeader(
                    title = "Local",
                    modifier = Modifier.align(Alignment.TopCenter)
                )
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = topInset + com.yilai.stuff.kit.StuffSpace.header),
                    contentAlignment = Alignment.TopCenter
                ) {
                    com.yilai.stuff.kit.StuffStateView(
                        state = com.yilai.stuff.kit.StuffScreenState.Denied(
                            message = "Local file access is off. Grant access to browse internal storage.",
                            onGrant = { requestAccess() }
                        )
                    )
                }
            }
        } else {
            val root = Environment.getExternalStorageDirectory()
            var currentDir by remember { mutableStateOf(root) }
            
            // We use a state to track navigation direction for animations
            var isForward by remember { mutableStateOf(true) }

            fun navigateTo(dir: File) {
                if (dir.isDirectory) {
                    isForward = true
                    currentDir = dir
                }
            }

            fun goBack() {
                if (currentDir != root) {
                    currentDir.parentFile?.let { 
                        isForward = false
                        currentDir = it 
                    }
                }
            }

            fun openFile(file: File) {
                try {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val extension = file.extension.lowercase(Locale.ROOT)
                    val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension) ?: "*/*"

                    when {
                        mimeType.startsWith("image/") || mimeType.startsWith("video/") -> {
                            com.yilai.stuff.core.StuffHandoffs.openInPhotos(context, uri)
                        }
                        extension == "html" || extension == "htm" -> {
                            com.yilai.stuff.core.StuffHandoffs.openInLanBrowser(context, uri.toString())
                        }
                        else -> {
                            val intent = Intent(Intent.ACTION_VIEW).apply {
                                setDataAndType(uri, mimeType)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                            context.startActivity(Intent.createChooser(intent, "Open with"))
                        }
                    }
                } catch (_: Exception) {
                    Toast.makeText(context, "Could not open file.", Toast.LENGTH_SHORT).show()
                }
            }

            BackHandler(enabled = currentDir != root) {
                goBack()
            }

            val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
                .asPaddingValues().calculateTopPadding()
            val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
                .asPaddingValues().calculateBottomPadding()

            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = currentDir,
                    transitionSpec = {
                        if (isForward) {
                            (slideInHorizontally(animationSpec = tween(300)) { it } + fadeIn(animationSpec = tween(300))) togetherWith
                            (slideOutHorizontally(animationSpec = tween(300)) { -it / 3 } + fadeOut(animationSpec = tween(300)))
                        } else {
                            (slideInHorizontally(animationSpec = tween(300)) { -it } + fadeIn(animationSpec = tween(300))) togetherWith
                            (slideOutHorizontally(animationSpec = tween(300)) { it / 3 } + fadeOut(animationSpec = tween(300)))
                        }
                    },
                    label = "DirectoryTransition"
                ) { targetDir ->
                    val loadState by produceState<DirLoadState>(initialValue = DirLoadState.Loading, key1 = targetDir) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val listed = targetDir.listFiles() ?: return@withContext DirLoadState.Restricted
                            val sorted = listed.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase(Locale.ROOT) }))
                            if (sorted.isEmpty()) {
                                DirLoadState.Empty
                            } else {
                                DirLoadState.Ready(
                                    sorted.map { f ->
                                        val sizeLabel = if (f.isDirectory) "Folder" else formatFileSize(f.length())
                                        f to sizeLabel
                                    }
                                )
                            }
                        }
                    }
                    when (val state = loadState) {
                        is DirLoadState.Loading -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = topInset + com.yilai.stuff.kit.StuffSpace.header + com.yilai.stuff.kit.StuffSpace.gapTight),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                com.yilai.stuff.kit.StuffSkeletonRows(count = 4)
                            }
                        }
                        is DirLoadState.Restricted -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = topInset + com.yilai.stuff.kit.StuffSpace.header),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                com.yilai.stuff.kit.StuffStateView(
                                    state = com.yilai.stuff.kit.StuffScreenState.Empty(
                                        glyph = Icons.Rounded.FolderOpen,
                                        message = "This folder is restricted by Android."
                                    )
                                )
                            }
                        }
                        is DirLoadState.Empty -> {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(top = topInset + com.yilai.stuff.kit.StuffSpace.header),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                com.yilai.stuff.kit.StuffStateView(
                                    state = com.yilai.stuff.kit.StuffScreenState.Empty(
                                        glyph = Icons.Rounded.FolderOpen,
                                        message = "Folder is empty."
                                    )
                                )
                            }
                        }
                        is DirLoadState.Ready -> {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    top = topInset + com.yilai.stuff.kit.StuffSpace.header + com.yilai.stuff.kit.StuffSpace.gapTight,
                                    bottom = bottomInset + 104.dp
                                )
                            ) {
                                items(state.entries, key = { it.first.absolutePath }) { (file, sizeLabel) ->
                                    FileListItem(
                                        file = file,
                                        sizeLabel = sizeLabel,
                                        onClick = {
                                            if (file.isDirectory) navigateTo(file) else openFile(file)
                                        }
                                    )
                                }
                            }
                        }
                    }
                }

                val relative = currentDir.absolutePath.removePrefix(root.absolutePath)
                com.yilai.stuff.kit.StuffMiniAppHeader(
                    title = if (relative.isEmpty()) "Internal storage" else "Internal storage$relative",
                    onBack = if (currentDir != root) { { goBack() } } else null,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            }
        }
    }
}

@Composable
fun FileListItem(file: File, sizeLabel: String, onClick: () -> Unit) {
    val sdf = remember { SimpleDateFormat("d MMM yyyy, HH:mm", Locale.UK) }
    val lastModified = sdf.format(Date(file.lastModified()))

    com.yilai.stuff.kit.StuffListRow(
        title = file.name,
        subtitle = "$sizeLabel · $lastModified",
        leading = {
            Icon(
                imageVector = if (file.isDirectory) Icons.Rounded.Folder else Icons.Rounded.Description,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        onClick = onClick
    )
}

fun formatFileSize(size: Long): String {
    if (size <= 0) return "0 B"
    val units = arrayOf("B", "KB", "MB", "GB", "TB")
    val digitGroups = (log10(size.toDouble()) / log10(1024.0)).toInt().coerceIn(0, units.lastIndex)
    return String.format(Locale.UK, "%.1f %s", size / 1024.0.pow(digitGroups.toDouble()), units[digitGroups])
}
