package com.eli.lan.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import com.eli.lan.data.db.LanDatabase
import com.eli.lan.data.db.entities.DownloadEntity
import androidx.compose.material.icons.rounded.MoreVert
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadsScreen(
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val db = remember { LanDatabase.getDatabase(context) }
    val downloadDao = db.downloadDao()
    val downloads by downloadDao.getAllDownloads().collectAsState(initial = emptyList())

    var showClearDialog by remember { mutableStateOf(false) }
    var downloadToDelete by remember { mutableStateOf<DownloadEntity?>(null) }

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    com.yilai.stuff.kit.StuffMiniAppScreen(
        title = "Downloads",
        subtitle = if (downloads.isEmpty()) "Nothing here" else "${downloads.size} files",
        onBack = onBack,
        actions = {
            if (downloads.isNotEmpty()) {
                com.yilai.stuff.core.StuffGlassIconButton(
                    icon = Icons.Rounded.DeleteSweep,
                    contentDescription = "Clear all downloads",
                    onClick = { showClearDialog = true }
                )
            }
        },
        state = if (downloads.isEmpty()) {
            com.yilai.stuff.kit.StuffScreenState.Empty(
                glyph = Icons.Rounded.Download,
                message = "No downloads yet."
            )
        } else {
            com.yilai.stuff.kit.StuffScreenState.Ready
        }
    ) {
        items(downloads, key = { it.id }) { item ->
            DownloadItemRow(
                entity = item,
                onClick = { openFile(context, item.filePath, item.mimeType) },
                onShare = { shareFile(context, item.filePath) },
                onDelete = { downloadToDelete = item }
            )
        }
    }
    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear all downloads?") },
            text = { Text("Saved files and their download records will be removed.") },
            confirmButton = {
                TextButton(onClick = {
                    showClearDialog = false
                    coroutineScope.launch { downloadDao.clearAll() }
                }) {
                    Text("Clear", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    downloadToDelete?.let { item ->
        AlertDialog(
            onDismissRequest = { downloadToDelete = null },
            title = { Text("Delete file?") },
            text = { Text(item.fileName) },
            confirmButton = {
                TextButton(onClick = {
                    downloadToDelete = null
                    coroutineScope.launch {
                        downloadDao.delete(item)
                        try {
                            File(item.filePath).delete()
                        } catch (e: Exception) {
                            e.printStackTrace()
                        }
                    }
                }) {
                    Text("Delete", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { downloadToDelete = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun DownloadItemRow(
    entity: DownloadEntity,
    onClick: () -> Unit,
    onShare: () -> Unit,
    onDelete: () -> Unit
) {
    val dateFormat = remember { SimpleDateFormat("d MMM, HH:mm", Locale.UK) }
    val dateString = remember(entity.timestamp) { dateFormat.format(Date(entity.timestamp)) }
    val file = remember(entity.filePath) { File(entity.filePath) }
    val sizeString = remember(file) {
        val bytes = if (file.exists()) file.length() else entity.fileSizeBytes
        when {
            bytes > 1024 * 1024 -> String.format(Locale.UK, "%.1f MB", bytes / (1024f * 1024f))
            bytes > 1024 -> String.format(Locale.UK, "%.1f KB", bytes / 1024f)
            else -> "$bytes B"
        }
    }

    val icon = getFileIcon(entity.fileName)

    com.yilai.stuff.kit.StuffListRow(
        title = entity.fileName,
        subtitle = "$sizeString  •  $dateString",
        leadingSize = 28.dp,
        leading = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
        },
        trailing = {
            var rowMenu by remember(entity.id) { mutableStateOf(false) }
            Box {
                com.yilai.stuff.core.StuffGlassIconButton(
                    icon = Icons.Rounded.MoreVert,
                    contentDescription = "File actions",
                    onClick = { rowMenu = true }
                )
                DropdownMenu(expanded = rowMenu, onDismissRequest = { rowMenu = false }) {
                    DropdownMenuItem(
                        text = { Text("Share") },
                        onClick = {
                            rowMenu = false
                            onShare()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("Delete") },
                        onClick = {
                            rowMenu = false
                            onDelete()
                        }
                    )
                }
            }
        },
        onClick = onClick
    )
}

private fun getFileIcon(fileName: String): ImageVector {
    val ext = fileName.substringAfterLast(".", "").lowercase()
    return when (ext) {
        "pdf" -> Icons.Rounded.PictureAsPdf
        "png", "jpg", "jpeg", "webp", "gif" -> Icons.Rounded.Image
        "mp4", "mkv", "webm", "avi" -> Icons.Rounded.VideoFile
        "mp3", "wav", "flac", "m4a", "ogg" -> Icons.Rounded.AudioFile
        "zip", "rar", "7z", "tar", "gz" -> Icons.Rounded.FolderZip
        "apk" -> Icons.Rounded.Android
        "html", "htm", "mhtml" -> Icons.Rounded.Html
        else -> Icons.Rounded.InsertDriveFile
    }
}

private fun openFile(context: Context, filePath: String, mimeType: String?) {
    val file = File(filePath)
    if (!file.exists()) {
        Toast.makeText(context, "File does not exist", Toast.LENGTH_SHORT).show()
        return
    }

    try {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType ?: "application/octet-stream")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    } catch (e: Exception) {
        Toast.makeText(context, "No app found to open this file", Toast.LENGTH_SHORT).show()
    }
}

private fun shareFile(context: Context, filePath: String) {
    val file = File(filePath)
    if (!file.exists()) return

    try {
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file
        )
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "*/*"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, "Share Downloaded File"))
    } catch (e: Exception) {
        e.printStackTrace()
    }
}
