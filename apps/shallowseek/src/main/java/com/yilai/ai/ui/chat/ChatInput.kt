package com.yilai.ai.ui.chat

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.OpenableColumns
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import com.yilai.ai.data.ImageTransport
import com.yilai.ai.data.VoiceInput
import com.yilai.ai.ui.AttachmentItem
import com.yilai.ai.ui.theme.StatusErrorRed
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

val InputCornerRadius = 30.dp
val InputShape = RoundedCornerShape(InputCornerRadius)

private enum class ComposerAction { Mic, Send, Stop }

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun ChatInput(
    text: String,
    onTextChange: (String) -> Unit,
    onSend: () -> Unit,
    onCancel: () -> Unit,
    isGenerating: Boolean,
    modifier: Modifier = Modifier,
    /** False when cloud chat is unavailable; always true during Temp Chat. */
    enabled: Boolean = true,
    stagedAttachment: AttachmentItem? = null,
    onAttachmentChange: (AttachmentItem?) -> Unit = {},
    supportsImageAttachment: Boolean = true,
    textingMode: Boolean = false,
) {
    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val scope = rememberCoroutineScope()
    var isFocused by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var showAttachSheet by remember { mutableStateOf(false) }
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // Detect keyboard visibility to unfocus when keyboard is dismissed / pressed down
    val isImeVisible = WindowInsets.isImeVisible
    LaunchedEffect(isImeVisible) {
        if (!isImeVisible && isFocused) {
            focusManager.clearFocus()
        }
    }

    // Intercept back gesture to clear focus and dismiss keyboard
    BackHandler(enabled = isFocused) {
        focusManager.clearFocus()
    }

    fun startListening() {
        listening = true
        VoiceInput.listen(
            context,
            onPartial = { onTextChange(it) },
            onResult = {
                onTextChange(it)
                listening = false
            },
            onError = { error ->
                listening = false
                Toast.makeText(context, error, Toast.LENGTH_SHORT).show()
            },
        )
    }

    DisposableEffect(Unit) {
        onDispose {
            VoiceInput.release()
        }
    }

    val micLauncher = com.yilai.stuff.core.rememberStuffPermissionLauncher("shallowseek") { granted ->
        if (granted) {
            startListening()
        } else {
            listening = false
            Toast.makeText(context, "Microphone permission needed for voice input", Toast.LENGTH_SHORT).show()
        }
    }

    // Temporary file for taking a camera photo
    var cameraPhotoFile by remember { mutableStateOf<File?>(null) }
    val takePictureLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.TakePicture(),
    ) { success ->
        val file = cameraPhotoFile
        cameraPhotoFile = null
        if (success && file != null && file.exists()) {
            scope.launch {
                val captured = withContext(Dispatchers.IO) {
                    ImageTransport.fromFile(file, "photo")
                }
                if (captured != null) {
                    val uri = runCatching {
                        FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    }.getOrNull()
                    onAttachmentChange(
                        AttachmentItem(
                            uri = uri,
                            name = "Photo",
                            isImage = true,
                            image = captured,
                        ),
                    )
                } else {
                    Toast.makeText(context, "Could not process photo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // Photo picker launcher (System Photo Picker / GetContent)
    val pickPhotoLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val captured = withContext(Dispatchers.IO) {
                    ImageTransport.fromUri(context, uri, "photo")
                }
                if (captured != null) {
                    onAttachmentChange(
                        AttachmentItem(
                            uri = uri,
                            name = "Photo",
                            isImage = true,
                            image = captured,
                        ),
                    )
                } else {
                    Toast.makeText(context, "Could not load selected photo", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    // File / Document picker launcher
    val pickFileLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri != null) {
            scope.launch {
                val mimeType = context.contentResolver.getType(uri).orEmpty()
                val displayName = queryFileName(context, uri)
                if (mimeType.startsWith("image/")) {
                    val captured = withContext(Dispatchers.IO) {
                        ImageTransport.fromUri(context, uri, displayName)
                    }
                    if (captured != null) {
                        onAttachmentChange(
                            AttachmentItem(
                                uri = uri,
                                name = displayName,
                                isImage = true,
                                image = captured,
                            ),
                        )
                    } else {
                        Toast.makeText(context, "Could not process image", Toast.LENGTH_SHORT).show()
                    }
                } else {
                    val textContent = withContext(Dispatchers.IO) {
                        runCatching {
                            context.contentResolver.openInputStream(uri)?.use { stream ->
                                stream.bufferedReader().use { reader ->
                                    val chars = CharArray(32_768)
                                    val count = reader.read(chars)
                                    if (count > 0) String(chars, 0, count) else ""
                                }
                            }
                        }.getOrNull()
                    }
                    onAttachmentChange(
                        AttachmentItem(
                            uri = uri,
                            name = displayName,
                            isImage = false,
                            textSnippet = textContent,
                        ),
                    )
                }
            }
        }
    }

    val hasContent = text.isNotBlank() || stagedAttachment != null
    val action = when {
        textingMode && hasContent -> ComposerAction.Send
        isGenerating -> ComposerAction.Stop
        hasContent -> ComposerAction.Send
        else -> ComposerAction.Mic
    }

    val stagedBitmap = remember(stagedAttachment?.image?.base64) {
        stagedAttachment?.image?.base64?.let { b64 ->
            runCatching {
                val bytes = android.util.Base64.decode(b64, android.util.Base64.DEFAULT)
                android.graphics.BitmapFactory.decodeByteArray(bytes, 0, bytes.size)?.asImageBitmap()
            }.getOrNull()
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        // Attachment staged preview bar
        AnimatedVisibility(visible = stagedAttachment != null) {
            stagedAttachment?.let { attachment ->
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 8.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        if (stagedBitmap != null) {
                            Image(
                                bitmap = stagedBitmap,
                                contentDescription = "Attached preview",
                                modifier = Modifier
                                    .size(40.dp)
                                    .clip(RoundedCornerShape(8.dp)),
                                contentScale = ContentScale.Crop,
                            )
                        } else {
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = MaterialTheme.colorScheme.primaryContainer,
                                modifier = Modifier.size(40.dp),
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Description,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.size(22.dp),
                                    )
                                }
                            }
                        }

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = attachment.name,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = if (attachment.isImage) "Photo attached" else "File ready",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        IconButton(
                            onClick = { onAttachmentChange(null) },
                            modifier = Modifier.size(28.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove attachment",
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val totalWidth = maxWidth
            val buttonSize = 48.dp
            val spacing = 8.dp
            val buttonsWidth = (buttonSize * 2) + (spacing * 2)
            val maxInputWidth = (totalWidth - buttonsWidth).coerceAtLeast(0.dp)
            val unfocusedWidth = (totalWidth * 0.58f).coerceIn(140.dp, maxInputWidth)
            val isExpanded = isFocused || text.isNotEmpty() || stagedAttachment != null

            val animatedInputWidth by animateDpAsState(
                targetValue = if (isExpanded) maxInputWidth else unfocusedWidth,
                animationSpec = spring(
                    dampingRatio = Spring.DampingRatioLowBouncy,
                    stiffness = Spring.StiffnessMediumLow,
                ),
                label = "input-width",
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(spacing, Alignment.CenterHorizontally),
            ) {
                // Left attachment bubble: circular like the mic, always visible
                IconButton(
                    onClick = { showAttachSheet = true },
                    enabled = enabled,
                    modifier = Modifier
                        .size(buttonSize)
                        .shadow(elevation = 2.dp, shape = CircleShape)
                        .background(
                            if (stagedAttachment != null) MaterialTheme.colorScheme.primaryContainer
                            else MaterialTheme.colorScheme.surfaceContainerHigh,
                            CircleShape,
                        ),
                ) {
                    Icon(
                        imageVector = Icons.Default.Add,
                        contentDescription = "Attach",
                        tint = if (stagedAttachment != null) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(24.dp),
                    )
                }

                TextField(
                    value = text,
                    onValueChange = onTextChange,
                    modifier = Modifier
                        .width(animatedInputWidth)
                        .onFocusChanged { isFocused = it.isFocused }
                        .shadow(elevation = 3.dp, shape = InputShape)
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh, InputShape),
                    enabled = enabled,
                    placeholder = {
                        Text(
                            text = if (enabled) {
                                if (stagedAttachment != null) "Add a caption or send…" else "Message ShallowFind…"
                            } else "Upstream server unavailable",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        )
                    },
                    shape = InputShape,
                    colors = TextFieldDefaults.colors(
                        focusedIndicatorColor = Color.Transparent,
                        unfocusedIndicatorColor = Color.Transparent,
                        disabledIndicatorColor = Color.Transparent,
                        focusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerLow,
                        focusedTextColor = MaterialTheme.colorScheme.onSurface,
                        unfocusedTextColor = MaterialTheme.colorScheme.onSurface,
                    ),
                    maxLines = 4,
                )

                AnimatedContent(
                    targetState = action,
                    transitionSpec = {
                        (slideInHorizontally { it } + fadeIn()) togetherWith
                            (slideOutHorizontally { -it } + fadeOut())
                    },
                    label = "composer-action",
                ) { currentAction ->
                    when (currentAction) {
                        ComposerAction.Mic -> IconButton(
                            onClick = {
                                if (listening) {
                                    VoiceInput.stop()
                                    listening = false
                                } else {
                                    val granted = ContextCompat.checkSelfPermission(
                                        context,
                                        Manifest.permission.RECORD_AUDIO,
                                    ) == PackageManager.PERMISSION_GRANTED
                                    if (granted) {
                                        startListening()
                                    } else {
                                        micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                    }
                                }
                            },
                            enabled = enabled,
                            modifier = Modifier
                                .size(buttonSize)
                                .shadow(elevation = 2.dp, shape = CircleShape)
                                .background(
                                    if (listening) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surfaceContainerHigh,
                                    CircleShape,
                                ),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Mic,
                                contentDescription = "Dictate",
                                tint = if (listening) MaterialTheme.colorScheme.primary
                                else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(22.dp),
                            )
                        }

                        ComposerAction.Send -> IconButton(
                            onClick = onSend,
                            enabled = enabled,
                            modifier = Modifier
                                .size(buttonSize)
                                .shadow(elevation = 4.dp, shape = CircleShape)
                                .background(MaterialTheme.colorScheme.primary, CircleShape),
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                        }

                        ComposerAction.Stop -> IconButton(
                            onClick = onCancel,
                            modifier = Modifier
                                .size(buttonSize)
                                .shadow(elevation = 4.dp, shape = CircleShape)
                                .background(StatusErrorRed, CircleShape),
                        ) {
                            Icon(
                                imageVector = Icons.Default.Stop,
                                contentDescription = "Stop",
                                tint = Color.White,
                                modifier = Modifier.size(22.dp),
                            )
                        }
                    }
                }
            }
        }
    }

    // Modern Attachment Sheet
    if (showAttachSheet) {
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 12.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = "Add attachment",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(bottom = 6.dp),
                )

                // 1. Take a photo
                AttachmentOptionRow(
                    icon = Icons.Default.PhotoCamera,
                    title = "Take a photo",
                    subtitle = if (supportsImageAttachment) {
                        "Use camera to take and send a picture"
                    } else {
                        "Text-only local model"
                    },
                    enabled = supportsImageAttachment,
                    onClick = {
                        showAttachSheet = false
                        val imagesDir = File(context.cacheDir, "images").apply { mkdirs() }
                        val photoFile = File(imagesDir, "photo_${System.currentTimeMillis()}.jpg")
                        cameraPhotoFile = photoFile
                        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", photoFile)
                        takePictureLauncher.launch(uri)
                    },
                )

                // 2. Photos / Gallery
                AttachmentOptionRow(
                    icon = Icons.Default.Image,
                    title = "Photos",
                    subtitle = if (supportsImageAttachment) {
                        "Select an existing photo from gallery"
                    } else {
                        "Text-only local model"
                    },
                    enabled = supportsImageAttachment,
                    onClick = {
                        showAttachSheet = false
                        pickPhotoLauncher.launch(
                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                        )
                    },
                )

                // 3. Files
                AttachmentOptionRow(
                    icon = Icons.Default.Description,
                    title = "Files",
                    subtitle = "Upload code, text, or documents",
                    onClick = {
                        showAttachSheet = false
                        pickFileLauncher.launch(arrayOf("*/*"))
                    },
                )

                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

@Composable
private fun AttachmentOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    subtitle: String,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (enabled) 1f else 0.45f),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = if (enabled) 1f else 0.45f),
                modifier = Modifier.size(42.dp),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = if (enabled) 1f else 0.5f),
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = if (enabled) 1f else 0.5f),
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = if (enabled) 1f else 0.6f),
                )
            }
        }
    }
}

private fun queryFileName(context: Context, uri: Uri): String {
    var name = "file"
    runCatching {
        context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
            val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
            if (nameIndex != -1 && cursor.moveToFirst()) {
                val str = cursor.getString(nameIndex)
                if (!str.isNullOrBlank()) name = str
            }
        }
    }
    return name
}
