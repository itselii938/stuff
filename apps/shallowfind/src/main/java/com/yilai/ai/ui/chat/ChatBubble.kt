package com.yilai.ai.ui.chat

import com.yilai.stuff.core.StuffRadii
import android.content.ClipData
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AttachFile
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ClipEntry
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.yilai.ai.ui.ChatMessage
import com.yilai.ai.ui.MarkdownText
import com.yilai.ai.ui.components.BrandMark
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.time.Duration.Companion.milliseconds

@Composable
fun ChatBubble(
    message: ChatMessage,
    modifier: Modifier = Modifier,
    isLastAssistant: Boolean = false,
    isGenerating: Boolean = false,
    textingMode: Boolean = false,
    isFirstInGroup: Boolean = true,
    isLastInGroup: Boolean = true,
    showReceipt: Boolean = false,
    isTempChat: Boolean = false,
    onRegenerate: () -> Unit = {},
) {
    if (message.isError) {
        ErrorBubble(
            detail = message.content,
            canRetry = isLastAssistant && !isGenerating,
            onRetry = onRegenerate,
            modifier = modifier,
        )
        return
    }

    val clipboard = LocalClipboard.current
    val scope = rememberCoroutineScope()
    var copied by remember { mutableStateOf(false) }

    LaunchedEffect(copied) {
        if (copied) {
            delay(1500.milliseconds)
            copied = false
        }
    }

    if (!message.isAssistant) {
        val attachment = message.attachment
        val imageBitmap = remember(attachment?.image?.base64) {
            attachment?.image?.base64?.let { b64 ->
                runCatching {
                    val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                    android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
                }.getOrNull()
            }
        }

        // User Prompt Bubble (Right-aligned pill)
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.End,
        ) {
            Surface(
                shape = RoundedCornerShape(
                    topStart = 18.dp,
                    topEnd = if (textingMode && !isFirstInGroup) 6.dp else 18.dp,
                    bottomStart = 18.dp,
                    bottomEnd = if (textingMode && !isLastInGroup) 6.dp else 4.dp,
                ),
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.widthIn(max = 310.dp),
            ) {
                Column(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                    if (imageBitmap != null) {
                        Image(
                            bitmap = imageBitmap,
                            contentDescription = "Attached photo",
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 220.dp)
                                .clip(StuffRadii.mediumShape)
                                .padding(bottom = 6.dp),
                            contentScale = ContentScale.Crop,
                        )
                    } else if (attachment != null && !attachment.isImage) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.padding(bottom = 6.dp),
                        ) {
                            Icon(
                                Icons.Rounded.AttachFile,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(16.dp),
                            )
                            Text(
                                text = attachment.name,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        }
                    }

                    if (message.content.isNotEmpty()) {
                        SelectionContainer {
                            MarkdownText(
                                text = message.content,
                                color = MaterialTheme.colorScheme.onPrimary,
                                fontSize = 15.sp,
                                isUserBubble = true,
                            )
                        }
                    }
                }
            }

            if (showReceipt) {
                Text(
                    text = if (message.isRead) "Read" else "Delivered",
                    style = MaterialTheme.typography.labelSmall,
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                    modifier = Modifier.padding(top = 3.dp, end = 4.dp),
                )
            }
        }
    } else if (textingMode) {
        // Texting-style Assistant Bubble (Left-aligned messaging bubble, grouped cleanly)
        Column(
            modifier = modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.Start,
        ) {
            Row(
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (isLastInGroup) {
                    BrandMark(
                        size = 26.dp,
                        circular = true,
                        isTempChat = isTempChat,
                    )
                } else {
                    Spacer(Modifier.width(26.dp))
                }

                Surface(
                    shape = RoundedCornerShape(
                        topStart = if (isFirstInGroup) 18.dp else 6.dp,
                        topEnd = 18.dp,
                        bottomEnd = 18.dp,
                        bottomStart = if (isLastInGroup) 4.dp else 6.dp,
                    ),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.widthIn(max = 300.dp),
                ) {
                    Box(Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
                        if (message.content.isNotEmpty()) {
                            SelectionContainer {
                                MarkdownText(
                                    text = message.content,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    fontSize = 15.sp,
                                )
                            }
                        }
                    }
                }
            }

            if (isLastAssistant && !isGenerating && message.content.isNotEmpty()) {
                Row(
                    modifier = Modifier.padding(start = 34.dp, top = 3.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(StuffRadii.smallShape)
                            .clickable {
                                scope.launch {
                                    clipboard.setClipEntry(
                                        ClipEntry(ClipData.newPlainText("Chat Message", message.content)),
                                    )
                                }
                                copied = true
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy response",
                            tint = if (copied) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    Row(
                        modifier = Modifier
                            .clip(StuffRadii.smallShape)
                            .clickable { onRegenerate() }
                            .padding(horizontal = 6.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Refresh,
                            contentDescription = "Regenerate response",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(12.dp),
                        )
                        Text(
                            text = "Redo",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }
    } else {
        // Assistant Turn (Full-width document style with reasoning trace + action row)
        Column(
            modifier = modifier.fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (isFirstInGroup) {
                // Assistant Header
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    BrandMark(
                        size = 22.dp,
                        circular = false,
                        isTempChat = isTempChat,
                    )
                    Text(
                        text = message.modelLabel ?: if (isTempChat) "ShallowFind (Temp)" else "ShallowFind",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            // Collapsible reasoning trace if present
            if (message.reasoning.isNotEmpty()) {
                ThinkingBubble(
                    reasoning = message.reasoning,
                    isLive = isLastAssistant && isGenerating && message.content.isEmpty(),
                )
            }

            // Assistant Markdown Response
            if (message.content.isNotBlank()) {
                SelectionContainer {
                    MarkdownText(
                        text = message.content,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontSize = 15.5.sp,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }

            // Action Footer Row (Copy & Regenerate)
            if (message.content.isNotBlank() && (!isLastAssistant || !isGenerating)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Row(
                        modifier = Modifier
                            .clip(StuffRadii.smallShape)
                            .clickable {
                                scope.launch {
                                    clipboard.setClipEntry(
                                        ClipEntry(ClipData.newPlainText("Chat Message", message.content)),
                                    )
                                }
                                copied = true
                            }
                            .padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Icon(
                            imageVector = if (copied) Icons.Rounded.Check else Icons.Rounded.ContentCopy,
                            contentDescription = "Copy response",
                            tint = if (copied) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(14.dp),
                        )
                        Text(
                            text = if (copied) "Copied" else "Copy",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (copied) MaterialTheme.colorScheme.tertiary
                            else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    if (isLastAssistant) {
                        Row(
                            modifier = Modifier
                                .clip(StuffRadii.smallShape)
                                .clickable { onRegenerate() }
                                .padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Refresh,
                                contentDescription = "Regenerate response",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(14.dp),
                            )
                            Text(
                                text = "Regenerate",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
