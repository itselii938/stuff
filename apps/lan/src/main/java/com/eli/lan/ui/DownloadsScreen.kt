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
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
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

    val topInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val bottomInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    com.yilai.stuff.core.StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            com.yilai.stuff.core.StuffFloatingTopBar(
                title = "Downloads",
                onBack = onBack,
                modifier = Modifier.align(Alignment.TopCenter),
                actions = {
                    if (downloads.isNotEmpty()) {
                        com.yilai.stuff.core.StuffGlassIconButton(
                            icon = Icons.Default.DeleteSweep,
                            contentDescription = "Clear all downloads",
                            onClick = {
                                coroutineScope.launch {
                                    downloadDao.clearAll()
                                }
                            }
                        )
                    }
                }
            )
        }
    ) { sourceModifier ->
        if (downloads.isEmpty()) {
            Box(
                modifier = sourceModifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                Text("No downloads", color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = sourceModifier.fillMaxSize(),
                contentPadding = PaddingValues(top = topInset + 68.dp, bottom = bottomInset + 24.dp)
            ) {
                items(downloads, key = { it.id }) { item ->
                    DownloadItemRow(
                        entity = item,
                        onClick = { openFile(context, item.filePath, item.mimeType) },
                        onShare = { shareFile(context, item.filePath) },
                        onDelete = {
                            coroutineScope.launch {
                                downloadDao.delete(item)
                                try {
                                    File(item.filePath).delete()
                                } catch (e: Exception) {
                                    e.printStackTrace()
                                }
                            }
                        }
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        }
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

    ListItem(
        modifier = Modifier.clickable { onClick() },
        leadingContent = {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(28.dp)
            )
        },
        headlineContent = {
            Text(
                text = entity.fileName,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        supportingContent = {
            Text(
                text = "$sizeString • $dateString",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        trailingContent = {
            Row {
                IconButton(onClick = onShare) {
                    Icon(Icons.Default.Share, contentDescription = "Share file")
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Default.Delete, contentDescription = "Delete file")
                }
            }
        }
    )
}

private fun getFileIcon(fileName: String): ImageVector {
    val ext = fileName.substringAfterLast(".", "").lowercase()
    return when (ext) {
        "pdf" -> Icons.Default.PictureAsPdf
        "png", "jpg", "jpeg", "webp", "gif" -> Icons.Default.Image
        "mp4", "mkv", "webm", "avi" -> Icons.Default.VideoFile
        "mp3", "wav", "flac", "m4a", "ogg" -> Icons.Default.AudioFile
        "zip", "rar", "7z", "tar", "gz" -> Icons.Default.FolderZip
        "apk" -> Icons.Default.Android
        "html", "htm", "mhtml" -> Icons.Default.Html
        else -> Icons.Default.InsertDriveFile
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
