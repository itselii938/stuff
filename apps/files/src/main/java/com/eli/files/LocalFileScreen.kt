package com.eli.files

import android.content.Intent
import android.net.Uri
import android.os.Environment
import android.provider.Settings
import android.webkit.MimeTypeMap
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
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import java.text.SimpleDateFormat
import java.util.*
import kotlin.math.log10
import kotlin.math.pow
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Description

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LocalFileScreen() {
    Surface(modifier = Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        val context = LocalContext.current
        var hasPermission by remember {
            mutableStateOf(Environment.isExternalStorageManager())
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
            
            LaunchedEffect(Unit) {
                while (true) {
                    hasPermission = Environment.isExternalStorageManager()
                    kotlinx.coroutines.delay(1000L)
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
                    val extension = MimeTypeMap.getFileExtensionFromUrl(Uri.fromFile(file).toString()).lowercase()
                    val mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)

                    when {
                        mimeType?.startsWith("image/") == true || mimeType?.startsWith("video/") == true -> {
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
                } catch (e: Exception) {
                    e.printStackTrace()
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
                    val entries by produceState<List<Pair<File, String>>>(initialValue = emptyList(), key1 = targetDir) {
                        value = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                            val raw = targetDir.listFiles()
                                ?.sortedWith(compareBy({ !it.isDirectory }, { it.name.lowercase() }))
                                ?: emptyList()
                            raw.map { f ->
                                val sizeLabel = if (f.isDirectory) {
                                    val count = f.listFiles()?.size ?: 0
                                    if (count == 1) "1 item" else "$count items"
                                } else {
                                    formatFileSize(f.length())
                                }
                                f to sizeLabel
                            }
                        }
                    }
                    if (entries.isEmpty()) {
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
                    } else {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            contentPadding = PaddingValues(
                                top = topInset + com.yilai.stuff.kit.StuffSpace.header + com.yilai.stuff.kit.StuffSpace.gapTight,
                                bottom = bottomInset + 104.dp
                            )
                        ) {
                            items(entries, key = { it.first.absolutePath }) { (file, sizeLabel) ->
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

                com.yilai.stuff.kit.StuffMiniAppHeader(
                    title = currentDir.absolutePath.replace(root.absolutePath, "Internal storage"),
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
    val digitGroups = (log10(size.toDouble()) / log10(1024.0)).toInt()
    return String.format(Locale.UK, "%.1f %s", size / 1024.0.pow(digitGroups.toDouble()), units[digitGroups])
}
