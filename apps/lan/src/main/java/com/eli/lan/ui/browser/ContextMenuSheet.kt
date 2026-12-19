package com.eli.lan.ui.browser

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.webkit.WebView
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.lan.ui.TabViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ContextMenuSheet(
    hitResult: WebView.HitTestResult,
    tabViewModel: TabViewModel,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val extra = hitResult.extra ?: ""
    val isLink = hitResult.type == WebView.HitTestResult.SRC_ANCHOR_TYPE ||
            hitResult.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE
    val isImage = hitResult.type == WebView.HitTestResult.IMAGE_TYPE ||
            hitResult.type == WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE

    com.yilai.stuff.core.StuffPopupSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 4.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Header: Preview URL
            Text(
                text = extra.ifBlank { "Selected Content" },
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )

            HorizontalDivider()

            if (isLink) {
                ContextMenuItem(
                    icon = Icons.Rounded.OpenInNew,
                    title = "Open in new tab",
                    onClick = {
                        tabViewModel.addNewTab(extra, isIncognito = false)
                        onDismiss()
                    }
                )
                ContextMenuItem(
                    icon = Icons.Rounded.VisibilityOff,
                    title = "Open in incognito tab",
                    onClick = {
                        tabViewModel.addNewTab(extra, isIncognito = true)
                        onDismiss()
                    }
                )
                ContextMenuItem(
                    icon = Icons.Rounded.ContentCopy,
                    title = "Copy link address",
                    onClick = {
                        val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clip.setPrimaryClip(ClipData.newPlainText("Link", extra))
                        Toast.makeText(context, "Copied link", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                )
                ContextMenuItem(
                    icon = Icons.Rounded.Share,
                    title = "Share link",
                    onClick = {
                        val shareIntent = Intent(Intent.ACTION_SEND).apply {
                            type = "text/plain"
                            putExtra(Intent.EXTRA_TEXT, extra)
                        }
                        context.startActivity(Intent.createChooser(shareIntent, "Share Link"))
                        onDismiss()
                    }
                )
            }

            if (isImage) {
                ContextMenuItem(
                    icon = Icons.Rounded.Image,
                    title = "Open image in new tab",
                    onClick = {
                        tabViewModel.addNewTab(extra)
                        onDismiss()
                    }
                )
                ContextMenuItem(
                    icon = Icons.Rounded.Download,
                    title = "Download image",
                    onClick = {
                        tabViewModel.downloadManager.startDownload(extra, "LanBrowser", null, "image/*")
                        onDismiss()
                    }
                )
                ContextMenuItem(
                    icon = Icons.Rounded.ContentCopy,
                    title = "Copy image address",
                    onClick = {
                        val clip = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                        clip.setPrimaryClip(ClipData.newPlainText("Image URL", extra))
                        Toast.makeText(context, "Copied image URL", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    }
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun ContextMenuItem(
    icon: ImageVector,
    title: String,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onClick() }
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(modifier = Modifier.width(16.dp))
        Text(title, style = MaterialTheme.typography.bodyLarge)
    }
}
