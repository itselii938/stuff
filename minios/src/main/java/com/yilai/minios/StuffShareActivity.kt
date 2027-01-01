package com.yilai.minios

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.MoreHoriz
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.yilai.stuff.core.StuffBootGate
import com.yilai.stuff.core.StuffMiniOs
import com.yilai.minios.ui.theme.LauncherTheme
import com.yilai.stuff.core.StuffGlassHost
import com.yilai.stuff.core.StuffGlassIconButton
import com.yilai.stuff.core.StuffGlassVariant
import com.yilai.stuff.core.StuffHandoffs
import com.yilai.stuff.core.StuffLiquidGlassSurface

private data class ShareTile(
    val id: String,
    val label: String,
    val icon: ImageVector,
    val accent: Color,
    val onClick: () -> Unit
)

/**
 * Stuff-first custom share sheet: shows relevant Stuff mini-apps first in a Liquid Glass sheet,
 * with an "Other" tile that delegates to Android's system share sheet.
 */
class StuffShareActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (StuffBootGate.recoveryOnly(this)) {
            runCatching { startActivity(Intent(this, StuffRecoveryActivity::class.java)) }
            finish()
            return
        }
        enableEdgeToEdge()
        StuffMiniOs.startHeadless(this)

        val incoming = intent ?: run { finish(); return }
        val mime = incoming.type ?: "text/plain"
        val sharedText = incoming.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        val sharedSubject = incoming.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()
        val sharedUri: Uri? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            incoming.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
        } else {
            @Suppress("DEPRECATION")
            incoming.getParcelableExtra(Intent.EXTRA_STREAM)
        }
        val sheetTitle = incoming.getStringExtra("stuff_share_title")?.takeIf { it.isNotBlank() } ?: "Share with Stuff"

        setContent {
            LauncherTheme {
                StuffShareSheetUi(
                    title = sheetTitle,
                    mime = mime,
                    sharedText = sharedText,
                    sharedSubject = sharedSubject,
                    sharedUri = sharedUri,
                    onCopy = {
                        val textToCopy = sharedText.ifBlank { sharedUri?.toString().orEmpty() }
                        if (textToCopy.isNotBlank()) {
                            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                            cm.setPrimaryClip(ClipData.newPlainText("Shared", textToCopy))
                            Toast.makeText(this, "Copied to clipboard", Toast.LENGTH_SHORT).show()
                        }
                        finish()
                    },
                    onOpenMiniApp = { appId ->
                        when (appId) {
                            "notes" -> {
                                // Copy text too so it's immediately ready to paste if Notes opens existing screen
                                if (sharedText.isNotBlank()) {
                                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText(sharedSubject.ifBlank { "Note" }, sharedText))
                                }
                                StuffHandoffs.openMiniApp(this, "notes")
                                Toast.makeText(this, "Opened Notes (copied to clipboard)", Toast.LENGTH_SHORT).show()
                            }
                            "sms" -> {
                                com.yilai.stuff.core.MiniAppWindowLauncher.launch(this, "sms") {
                                    action = Intent.ACTION_SENDTO
                                    data = Uri.parse("smsto:")
                                    if (sharedText.isNotBlank()) putExtra("sms_body", sharedText)
                                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                            }
                            "lan" -> {
                                val url = sharedText.trim()
                                com.yilai.stuff.core.MiniAppWindowLauncher.launch(this, "lan") {
                                    action = Intent.ACTION_VIEW
                                    if (url.startsWith("http://") || url.startsWith("https://")) {
                                        data = Uri.parse(url)
                                    }
                                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                            }
                            "shallowfind" -> {
                                com.yilai.stuff.core.MiniAppWindowLauncher.launch(this, "shallowfind") {
                                    action = Intent.ACTION_SEND
                                    type = mime
                                    if (sharedText.isNotBlank()) putExtra(Intent.EXTRA_TEXT, sharedText)
                                    if (sharedSubject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, sharedSubject)
                                    if (sharedUri != null) {
                                        putExtra(Intent.EXTRA_STREAM, sharedUri)
                                        clipData = ClipData.newRawUri("shared", sharedUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                            }
                            "photos" -> {
                                com.yilai.stuff.core.MiniAppWindowLauncher.launch(this, "photos") {
                                    action = Intent.ACTION_SEND
                                    type = mime
                                    if (sharedUri != null) {
                                        putExtra(Intent.EXTRA_STREAM, sharedUri)
                                        clipData = ClipData.newRawUri("shared", sharedUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                                }
                            }
                            else -> {
                                if (sharedText.isNotBlank()) {
                                    val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                                    cm.setPrimaryClip(ClipData.newPlainText("Shared", sharedText))
                                }
                                com.yilai.stuff.core.MiniAppWindowLauncher.launch(this, appId) {
                                    action = Intent.ACTION_SEND
                                    type = mime
                                    if (sharedText.isNotBlank()) putExtra(Intent.EXTRA_TEXT, sharedText)
                                    if (sharedSubject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, sharedSubject)
                                    if (sharedUri != null) {
                                        putExtra(Intent.EXTRA_STREAM, sharedUri)
                                        clipData = ClipData.newRawUri("shared", sharedUri)
                                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                                    }
                                    addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                            }
                        }
                        finish()
                    },
                    onOpenSystemOther = {
                        val forward = Intent(Intent.ACTION_SEND).apply {
                            type = mime
                            if (sharedText.isNotBlank()) putExtra(Intent.EXTRA_TEXT, sharedText)
                            if (sharedSubject.isNotBlank()) putExtra(Intent.EXTRA_SUBJECT, sharedSubject)
                            if (sharedUri != null) {
                                putExtra(Intent.EXTRA_STREAM, sharedUri)
                                clipData = ClipData.newRawUri("shared", sharedUri)
                                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                            }
                        }
                        val chooser = Intent.createChooser(forward, sheetTitle).apply {
                            putExtra(
                                Intent.EXTRA_EXCLUDE_COMPONENTS,
                                arrayOf(ComponentName(this@StuffShareActivity, StuffShareActivity::class.java))
                            )
                        }
                        runCatching { startActivity(chooser) }
                            .onFailure { Toast.makeText(this, "No other apps available", Toast.LENGTH_SHORT).show() }
                        finish()
                    },
                    onStageSuperHub = {
                        when {
                            sharedUri != null -> {
                                com.yilai.stuff.core.StuffSuperHubStore.addUri(
                                    this,
                                    sharedUri.toString(),
                                    mime,
                                    sharedSubject.ifBlank { sharedUri.lastPathSegment.orEmpty() }
                                )
                                Toast.makeText(this, "Staged in SuperHub", Toast.LENGTH_SHORT).show()
                            }
                            sharedText.isNotBlank() -> {
                                com.yilai.stuff.core.StuffSuperHubStore.addText(
                                    this,
                                    sharedText,
                                    sharedSubject
                                )
                                Toast.makeText(this, "Staged in SuperHub", Toast.LENGTH_SHORT).show()
                            }
                            else -> {
                                Toast.makeText(this, "Nothing to stage", Toast.LENGTH_SHORT).show()
                            }
                        }
                        finish()
                    },
                    onDismiss = { finish() }
                )
            }
        }
    }
}

@Composable
private fun StuffShareSheetUi(
    title: String,
    mime: String,
    sharedText: String,
    sharedSubject: String,
    sharedUri: Uri?,
    onCopy: () -> Unit,
    onOpenMiniApp: (String) -> Unit,
    onOpenSystemOther: () -> Unit,
    onStageSuperHub: () -> Unit,
    onDismiss: () -> Unit
) {
    val isMedia = mime.startsWith("image/") || mime.startsWith("video/")
    val tiles = remember(isMedia, sharedText, sharedUri) {
        buildList {
            add(ShareTile("superhub", "SuperHub", Icons.Rounded.Layers, Color(0xFF14B8A6), onStageSuperHub))
            if (!isMedia) {
                add(ShareTile("notes", "Notes", Icons.Rounded.Description, Color(0xFFF59E0B)) { onOpenMiniApp("notes") })
                add(ShareTile("sms", "Messages", Icons.Rounded.Sms, Color(0xFF22C55E)) { onOpenMiniApp("sms") })
                add(ShareTile("shallowfind", "ShallowFind", Icons.Rounded.AutoAwesome, Color(0xFF6366F1)) { onOpenMiniApp("shallowfind") })
                add(ShareTile("lan", "Browser", Icons.Rounded.Language, Color(0xFF0EA5E9)) { onOpenMiniApp("lan") })
                add(ShareTile("copy", "Copy", Icons.Rounded.ContentCopy, Color(0xFF8B5CF6), onCopy))
            } else {
                add(ShareTile("photos", "Photos", Icons.Rounded.PhotoLibrary, Color(0xFFEC4899)) { onOpenMiniApp("photos") })
                add(ShareTile("files", "Files", Icons.Rounded.Folder, Color(0xFF3B82F6)) { onOpenMiniApp("files") })
                add(ShareTile("sms", "Messages", Icons.Rounded.Sms, Color(0xFF22C55E)) { onOpenMiniApp("sms") })
                add(ShareTile("shallowfind", "ShallowFind", Icons.Rounded.AutoAwesome, Color(0xFF6366F1)) { onOpenMiniApp("shallowfind") })
            }
            add(ShareTile("other", "Other", Icons.Rounded.MoreHoriz, Color(0xFF64748B), onOpenSystemOther))
        }
    }

    StuffGlassHost(
        modifier = Modifier.fillMaxSize(),
        overlay = {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.45f))
                    .clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null,
                        onClick = onDismiss
                    ),
                contentAlignment = Alignment.BottomCenter
            ) {
                StuffLiquidGlassSurface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(14.dp)
                        .clickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = {}
                        ),
                    shape = RoundedCornerShape(28.dp),
                    variant = StuffGlassVariant.REGULAR
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(14.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = title,
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                val preview = sharedSubject.ifBlank { sharedText }.ifBlank { sharedUri?.lastPathSegment.orEmpty() }
                                if (preview.isNotBlank()) {
                                    Text(
                                        text = preview,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            Spacer(Modifier.width(8.dp))
                            StuffGlassIconButton(
                                icon = Icons.Rounded.Close,
                                contentDescription = "Close",
                                onClick = onDismiss,
                                size = 36.dp,
                                iconSize = 18.dp
                            )
                        }

                        LazyVerticalGrid(
                            columns = GridCells.Fixed(4),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(if (tiles.size > 4) 176.dp else 88.dp)
                        ) {
                            items(tiles, key = { it.id }) { tile ->
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable(onClick = tile.onClick)
                                        .padding(vertical = 4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(tile.accent.copy(alpha = 0.22f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = tile.icon,
                                            contentDescription = tile.label,
                                            tint = tile.accent,
                                            modifier = Modifier.size(24.dp)
                                        )
                                    }
                                    Text(
                                        text = tile.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        textAlign = TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    ) { source ->
        Box(modifier = source.fillMaxSize())
    }
}
