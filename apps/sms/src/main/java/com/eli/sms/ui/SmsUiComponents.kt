package com.eli.sms.ui

import com.eli.sms.SmsMmsMessage

import android.content.ClipData
import android.content.ClipboardManager
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.LinkAnnotation
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.abs

private data class SmsAvatarPalette(
    val container: Color,
    val content: Color
)

fun smsInitials(displayName: String): String {
    val parts = displayName.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (parts.isEmpty()) return "#"
    val first = parts.first().firstOrNull()?.uppercaseChar() ?: '#'
    if (!first.isLetter()) return "#"
    val second = parts.getOrNull(1)?.firstOrNull()?.takeIf { it.isLetter() }?.uppercaseChar()
    return if (second != null) "$first$second" else "$first"
}

@Composable
fun SmsContactAvatar(
    displayName: String,
    photoUri: String?,
    size: Dp = 46.dp,
    unreadDot: Boolean = false,
    isSelected: Boolean = false,
    modifier: Modifier = Modifier
) {
    val palette = SmsAvatarPalette(
        container = MaterialTheme.colorScheme.surfaceContainerHigh,
        content = MaterialTheme.colorScheme.onSurfaceVariant
    )
    val initials = remember(displayName) { smsInitials(displayName) }

    Box(modifier = modifier.size(size)) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier
                .fillMaxSize()
                .clip(CircleShape)
                .background(if (isSelected) MaterialTheme.colorScheme.primary else palette.container)
        ) {
            when {
                isSelected -> {
                    Icon(
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(size * 0.52f)
                    )
                }
                !photoUri.isNullOrBlank() -> {
                    AsyncImage(
                        model = photoUri,
                        contentDescription = displayName,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                initials == "#" -> {
                    Icon(
                        imageVector = Icons.Rounded.Person,
                        contentDescription = null,
                        tint = palette.content,
                        modifier = Modifier.size(size * 0.52f)
                    )
                }
                else -> {
                    Text(
                        text = initials,
                        color = palette.content,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = (size.value * 0.36f).sp
                    )
                }
            }
        }
        if (unreadDot && !isSelected) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(12.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
            )
        }
    }
}

@Composable
fun ThreadDaySeparator(label: String) {
    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp)
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 1.dp
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 4.dp)
            )
        }
    }
}

@Composable
fun OtpCopyChip(
    code: String,
    onCopy: () -> Unit
) {
    Surface(
        onClick = onCopy,
        shape = com.yilai.stuff.core.StuffRadii.mediumShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        contentColor = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(top = 4.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
        ) {
            Icon(
                imageVector = Icons.Rounded.ContentCopy,
                contentDescription = "Copy code",
                modifier = Modifier.size(14.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "Copy \"$code\"",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

private val URL_REGEX = Regex("(https?://[^\\s]+|www\\.[^\\s]+)", RegexOption.IGNORE_CASE)

@Composable
fun LinkifiedChatText(
    text: String,
    color: Color,
    linkColor: Color,
    fontSize: TextUnit,
    lineHeight: TextUnit,
    context: Context
) {
    val annotated: AnnotatedString = remember(text, linkColor) {
        buildAnnotatedString {
            append(text)
            URL_REGEX.findAll(text).forEach { match ->
                val rawUrl = match.value.trimEnd('.', ',', ';', ')', ']')
                val fullUrl = if (rawUrl.startsWith("http", ignoreCase = true)) rawUrl else "https://$rawUrl"
                addLink(
                    clickable = LinkAnnotation.Clickable(
                        tag = "URL",
                        styles = TextLinkStyles(
                            style = SpanStyle(
                                color = linkColor,
                                textDecoration = TextDecoration.Underline,
                                fontWeight = FontWeight.Medium
                            )
                        )
                    ) {
                        runCatching {
                            context.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(fullUrl)).apply {
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                                }
                            )
                        }
                    },
                    start = match.range.first,
                    end = match.range.first + rawUrl.length
                )
            }
        }
    }

    Text(
        text = annotated,
        color = color,
        fontSize = fontSize,
        lineHeight = lineHeight
    )
}

fun copySmsText(context: Context, label: String, text: String) {
    val cb = context.getSystemService(ClipboardManager::class.java) ?: return
    cb.setPrimaryClip(ClipData.newPlainText(label, text))
}

/**
 * Drops the selected messages' attachments into Download/Stuff through MediaStore, falling back to
 * a plain text transcript when there is nothing attached. Returns a short line for the toast.
 */
suspend fun saveSmsMessages(context: Context, messages: List<SmsMmsMessage>): String = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    fun insert(dest: ContentValues, write: (java.io.OutputStream) -> Unit): Boolean {
        var uri: Uri? = null
        return runCatching {
            val inserted = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, dest)
                ?: return@runCatching false
            uri = inserted
            resolver.openOutputStream(inserted)?.use(write) ?: error("Unable to open output stream")
            val done = ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }
            resolver.update(inserted, done, null, null)
            true
        }.getOrElse {
            uri?.let { runCatching { resolver.delete(it, null, null) } }
            false
        }
    }

    var saved = 0
    for (message in messages) {
        for (att in message.attachments) {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, att.fileName?.takeIf { it.isNotBlank() } ?: "message-${message.id}-${att.partId}")
                put(MediaStore.Downloads.MIME_TYPE, att.mimeType)
                put(MediaStore.Downloads.RELATIVE_PATH, "Download/Stuff")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val ok = insert(values) { out ->
                resolver.openInputStream(Uri.parse(att.contentUri))?.use { it.copyTo(out) }
                    ?: error("Unable to open input stream")
            }
            if (ok) saved++
        }
    }
    if (saved > 0) return@withContext if (saved == 1) "Saved 1 attachment" else "Saved $saved attachments"

    val text = messages.joinToString("\n") { it.body }.trim()
    if (text.isEmpty()) return@withContext "Nothing to save"
    val values = ContentValues().apply {
        put(MediaStore.Downloads.DISPLAY_NAME, "messages-${System.currentTimeMillis()}.txt")
        put(MediaStore.Downloads.MIME_TYPE, "text/plain")
        put(MediaStore.Downloads.RELATIVE_PATH, "Download/Stuff")
        put(MediaStore.Downloads.IS_PENDING, 1)
    }
    val ok = insert(values) { it.write(text.toByteArray()) }
    if (ok) "Saved text to Download/Stuff" else "Could not save"
}
