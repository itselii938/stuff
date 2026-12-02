package com.eli.notes.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatQuote
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.OffsetMapping
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.TransformedText
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.eli.notes.EditorState
import com.eli.notes.FormatAction
import com.eli.notes.MarkdownFormatter
import com.eli.notes.data.EditorMode
import com.eli.notes.data.FOLDER_UNFILED_NAME
import com.eli.notes.data.NoteFolder
import com.eli.notes.data.NoteItem
import com.eli.notes.data.NotesExporter
import com.eli.notes.data.NotesRepository
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NoteEditorScreen(
    editor: EditorState,
    folders: List<NoteFolder>,
    snackbarHostState: SnackbarHostState,
    onBack: () -> Unit,
    onTitleChange: (String) -> Unit,
    onContentChange: (String) -> Unit,
    onToggleChecklist: (Int) -> Unit,
    onModeChange: (EditorMode) -> Unit,
    onFolderChange: (String?) -> Unit,
    onTogglePin: () -> Unit,
    onDeleteNote: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    var showFolderMenu by remember { mutableStateOf(false) }
    var showFolderPickerDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showFindReplace by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var matchCursor by remember { mutableStateOf(0) }

    var textFieldValue by remember(editor.noteId) {
        mutableStateOf(
            TextFieldValue(
                text = editor.content,
                selection = TextRange(editor.content.length)
            )
        )
    }

    // Keep TextFieldValue synced when external content changes occur (e.g. Split mode checklist toggle)
    LaunchedEffect(editor.content) {
        if (textFieldValue.text != editor.content) {
            val newLen = editor.content.length
            val clampedStart = textFieldValue.selection.start.coerceIn(0, newLen)
            val clampedEnd = textFieldValue.selection.end.coerceIn(0, newLen)
            textFieldValue = TextFieldValue(
                text = editor.content,
                selection = TextRange(clampedStart, clampedEnd)
            )
        }
    }

    val findMatches = remember(textFieldValue.text, findQuery) {
        if (findQuery.isEmpty()) {
            emptyList()
        } else {
            buildList {
                var hit = textFieldValue.text.indexOf(findQuery, ignoreCase = true)
                while (hit >= 0) {
                    add(hit)
                    hit = textFieldValue.text.indexOf(findQuery, hit + 1, ignoreCase = true)
                }
            }
        }
    }
    val findSelection = textFieldValue.selection
    val selectionIsMatch = findQuery.isNotEmpty() &&
        !findSelection.collapsed &&
        findSelection.start >= 0 &&
        findSelection.end <= textFieldValue.text.length &&
        textFieldValue.text.substring(findSelection.start, findSelection.end)
            .equals(findQuery, ignoreCase = true)

    fun jumpToMatch(index: Int) {
        if (findMatches.isEmpty()) return
        val clamped = ((index % findMatches.size) + findMatches.size) % findMatches.size
        matchCursor = clamped
        val start = findMatches[clamped]
        textFieldValue = textFieldValue.copy(
            selection = TextRange(start, start + findQuery.length)
        )
    }

    fun replaceCurrent() {
        if (!selectionIsMatch) return
        val newText = textFieldValue.text.replaceRange(
            findSelection.start,
            findSelection.end,
            replaceQuery
        )
        textFieldValue = TextFieldValue(
            text = newText,
            selection = TextRange(findSelection.start + replaceQuery.length)
        )
        onContentChange(newText)
    }

    fun replaceEveryMatch() {
        if (findMatches.isEmpty()) return
        val newText = textFieldValue.text.replace(findQuery, replaceQuery, ignoreCase = true)
        textFieldValue = TextFieldValue(text = newText, selection = TextRange(newText.length))
        onContentChange(newText)
    }

    // Select the first hit when the query changes. Kept in an effect so it runs after the
    // match list has been recomputed for the new query.
    LaunchedEffect(findQuery) {
        if (findQuery.isNotEmpty() && findMatches.isNotEmpty()) {
            val start = findMatches[matchCursor.coerceIn(0, findMatches.lastIndex)]
            textFieldValue = textFieldValue.copy(
                selection = TextRange(start, start + findQuery.length)
            )
        }
    }

    val currentNoteSnapshot = remember(editor) {
        NoteItem(            id = editor.noteId,
            title = editor.title,
            content = editor.content,
            folderId = editor.folderId,
            isPinned = editor.isPinned,
            createdAt = editor.createdAt,
            updatedAt = editor.updatedAt
        )
    }

    val folderDisplayName = remember(editor.folderId, folders) {
        NotesRepository.folderDisplayName(editor.folderId, folders)
    }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (editor.editorMode != EditorMode.PREVIEW) {
                FormattingToolbar(
                    onFormat = { action ->
                        val result = MarkdownFormatter.apply(
                            text = textFieldValue.text,
                            selectionStart = textFieldValue.selection.start,
                            selectionEnd = textFieldValue.selection.end,
                            action = action
                        )
                        textFieldValue = TextFieldValue(
                            text = result.text,
                            selection = TextRange(result.selectionStart, result.selectionEnd)
                        )
                        onContentChange(result.text)
                    }
                )
            }
        }
    ) { innerPadding ->
        com.yilai.stuff.core.StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        onClick = onBack,
                        modifier = Modifier.testTag("editor_back_button")
                    )
                    Box {
                        com.yilai.stuff.core.StuffLiquidGlassSurface(
                            modifier = Modifier.height(44.dp),
                            shape = androidx.compose.foundation.shape.CircleShape
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier
                                    .clip(androidx.compose.foundation.shape.CircleShape)
                                    .clickable { showFolderMenu = true }
                                    .padding(start = 14.dp, end = 8.dp)
                                    .height(44.dp)
                                    .testTag("editor_folder_selector")
                            ) {
                                Text(
                                    text = folderDisplayName,
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(
                                    imageVector = Icons.Default.ArrowDropDown,
                                    contentDescription = "Select folder"
                                )
                            }
                        }
                        DropdownMenu(
                            expanded = showFolderMenu,
                            onDismissRequest = { showFolderMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(FOLDER_UNFILED_NAME) },
                                onClick = {
                                    showFolderMenu = false
                                    onFolderChange(null)
                                },
                                modifier = Modifier.testTag("editor_folder_option_unfiled")
                            )
                            folders.forEach { folder ->
                                DropdownMenuItem(
                                    text = { Text(folder.name) },
                                    onClick = {
                                        showFolderMenu = false
                                        onFolderChange(folder.id)
                                    },
                                    modifier = Modifier.testTag("editor_folder_option_${folder.id}")
                                )
                            }
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    com.yilai.stuff.core.StuffGlassIconButton(
                        icon = if (editor.isPinned) {
                            Icons.Default.PushPin
                        } else {
                            Icons.Outlined.PushPin
                        },
                        contentDescription = if (editor.isPinned) "Unpin note" else "Pin note",
                        tint = if (editor.isPinned) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurface
                        },
                        onClick = onTogglePin,
                        modifier = Modifier.testTag("editor_pin_button")
                    )
                    Box {
                        com.yilai.stuff.core.StuffGlassIconButton(
                            icon = Icons.Default.MoreVert,
                            contentDescription = "More options",
                            onClick = { showMoreMenu = true },
                            modifier = Modifier.testTag("editor_more_menu")
                        )
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (editor.editorMode == EditorMode.PREVIEW) "Edit note"
                                        else "Reading view"
                                    )
                                },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (editor.editorMode == EditorMode.PREVIEW) {
                                            Icons.Default.Edit
                                        } else {
                                            Icons.Default.Visibility
                                        },
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onModeChange(
                                        if (editor.editorMode == EditorMode.PREVIEW) EditorMode.EDIT
                                        else EditorMode.PREVIEW
                                    )
                                },
                                modifier = Modifier.testTag("editor_toggle_reading_view")
                            )
                            DropdownMenuItem(
                                text = { Text("Move to folder") },
                                leadingIcon = {
                                    Icon(Icons.Default.FolderOpen, contentDescription = null)
                                },
                                onClick = {
                                    showMoreMenu = false
                                    showFolderPickerDialog = true
                                },
                                modifier = Modifier.testTag("editor_more_move_folder")
                            )
                            DropdownMenuItem(
                                text = { Text("Find and replace") },
                                leadingIcon = {
                                    Icon(Icons.Default.Search, contentDescription = null)
                                },
                                onClick = {
                                    showMoreMenu = false
                                    if (editor.editorMode == EditorMode.PREVIEW) {
                                        onModeChange(EditorMode.EDIT)
                                    }
                                    showFindReplace = true
                                },
                                modifier = Modifier.testTag("editor_find_replace")
                            )
                            DropdownMenuItem(
                                text = { Text("Share as text") },
                                leadingIcon = {
                                    Icon(Icons.Default.Share, contentDescription = null)
                                },
                                onClick = {
                                    showMoreMenu = false
                                    val shareIntent = NotesExporter.createPlainTextShareIntent(currentNoteSnapshot)
                                    val chooser = Intent.createChooser(shareIntent, "Share note")
                                    runCatching { context.startActivity(chooser) }
                                        .onFailure { onShowMessage("No app available to share text") }
                                },
                                modifier = Modifier.testTag("editor_share_text")
                            )
                            DropdownMenuItem(
                                text = { Text("Export .md") },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Filled.FormatListBulleted,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    runCatching {
                                        val exportIntent = NotesExporter.createMarkdownShareIntent(
                                            context = context,
                                            note = currentNoteSnapshot
                                        )
                                        val chooser = Intent.createChooser(exportIntent, "Export Markdown")
                                        context.startActivity(chooser)
                                    }.onFailure {
                                        onShowMessage("Unable to export Markdown file")
                                    }
                                },
                                modifier = Modifier.testTag("editor_export_md")
                            )
                            DropdownMenuItem(
                                text = { Text("Delete note") },
                                leadingIcon = {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = null)
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onDeleteNote()
                                },
                                modifier = Modifier.testTag("editor_delete_button")
                            )
                        }
                    }
                }
            }
        ) { sourceModifier ->
            Column(
                modifier = sourceModifier
                    .fillMaxSize()
                    .padding(
                        top = topInset + 64.dp,
                        bottom = maxOf(innerPadding.calculateBottomPadding(), bottomInset)
                    )
            ) {
            if (editor.editorMode != EditorMode.PREVIEW) {
                if (showFindReplace) {
                    FindReplaceBar(
                        findQuery = findQuery,
                        onFindQueryChange = {
                            findQuery = it
                            matchCursor = 0
                        },
                        replaceQuery = replaceQuery,
                        onReplaceQueryChange = { replaceQuery = it },
                        matchCount = findMatches.size,
                        matchPosition = if (findMatches.isEmpty()) 0 else matchCursor + 1,
                        onPrevious = { jumpToMatch(matchCursor - 1) },
                        onNext = { jumpToMatch(matchCursor + 1) },
                        onReplace = { replaceCurrent() },
                        onReplaceAll = { replaceEveryMatch() },
                        canReplace = selectionIsMatch,
                        onClose = { showFindReplace = false }
                    )
                }
                TitleField(
                    title = editor.title,
                    onTitleChange = onTitleChange,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 6.dp)
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                MarkdownTextEditorPane(
                    value = textFieldValue,
                    onValueChange = { updated ->
                        textFieldValue = updated
                        if (updated.text != editor.content) {
                            onContentChange(updated.text)
                        }
                    },
                    onToggleChecklistLine = onToggleChecklist,
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                )
            } else {
                if (editor.title.isNotBlank()) {
                    Text(
                        text = editor.title.trim(),
                        style = MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.Bold),
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                }
                MarkdownPreview(
                    markdown = editor.content,
                    onToggleChecklist = onToggleChecklist,
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                )
            }
            }
        }
    }

    if (showFolderPickerDialog) {
        AlertDialog(
            onDismissRequest = { showFolderPickerDialog = false },
            title = { Text("Move to folder") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable {
                                onFolderChange(null)
                                showFolderPickerDialog = false
                            }
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                            .testTag("editor_folder_dialog_unfiled"),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = FOLDER_UNFILED_NAME,
                            style = MaterialTheme.typography.bodyLarge,
                            modifier = Modifier.weight(1f)
                        )
                        if (editor.folderId == null) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Selected",
                                tint = MaterialTheme.colorScheme.primary
                            )
                        }
                    }
                    folders.forEach { folder ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(10.dp))
                                .clickable {
                                    onFolderChange(folder.id)
                                    showFolderPickerDialog = false
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp)
                                .testTag("editor_folder_dialog_${folder.id}"),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = folder.name,
                                style = MaterialTheme.typography.bodyLarge,
                                modifier = Modifier.weight(1f)
                            )
                            if (editor.folderId == folder.id) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showFolderPickerDialog = false }) {
                    Text("Close")
                }
            }
        )
    }
}

@Composable
private fun FindReplaceBar(
    findQuery: String,
    onFindQueryChange: (String) -> Unit,
    replaceQuery: String,
    onReplaceQueryChange: (String) -> Unit,
    matchCount: Int,
    matchPosition: Int,
    onPrevious: () -> Unit,
    onNext: () -> Unit,
    onReplace: () -> Unit,
    onReplaceAll: () -> Unit,
    canReplace: Boolean,
    onClose: () -> Unit
) {
    Surface(color = MaterialTheme.colorScheme.surfaceContainerLow) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FindField(
                    value = findQuery,
                    onValueChange = onFindQueryChange,
                    placeholder = "Find in note",
                    autoFocus = true,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (matchCount == 0) "0/0" else "$matchPosition/$matchCount",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp)
                )
                IconButton(onClick = onPrevious, enabled = matchCount > 0) {
                    Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Previous match")
                }
                IconButton(onClick = onNext, enabled = matchCount > 0) {
                    Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Next match")
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, contentDescription = "Close find")
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                FindField(
                    value = replaceQuery,
                    onValueChange = onReplaceQueryChange,
                    placeholder = "Replace with",
                    modifier = Modifier.weight(1f)
                )
                TextButton(onClick = onReplace, enabled = canReplace) {
                    Text("Replace")
                }
                TextButton(onClick = onReplaceAll, enabled = matchCount > 0) {
                    Text("All")
                }
            }
        }
    }
}

@Composable
private fun FindField(
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String,
    autoFocus: Boolean = false,
    modifier: Modifier = Modifier
) {
    val focusRequester = remember { FocusRequester() }
    LaunchedEffect(autoFocus) {
        if (autoFocus) {
            kotlinx.coroutines.delay(60)
            focusRequester.requestFocus()
        }
    }
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .clickable { focusRequester.requestFocus() }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        if (value.isEmpty()) {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(
                color = MaterialTheme.colorScheme.onSurface
            ),
            cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
            modifier = Modifier
                .fillMaxWidth()
                .focusRequester(focusRequester)
        )
    }
}

@Composable
private fun TitleField(
    title: String,
    onTitleChange: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val textStyle = MaterialTheme.typography.titleLarge.copy(
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurface
    )
    BasicTextField(
        value = title,
        onValueChange = onTitleChange,
        singleLine = true,
        textStyle = textStyle,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        modifier = modifier.testTag("editor_title_input"),
        decorationBox = { innerTextField ->
            Box(modifier = Modifier.fillMaxWidth()) {
                if (title.isEmpty()) {
                    Text(
                        text = "Title",
                        style = textStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                    )
                }
                innerTextField()
            }
        }
    )
}

@Composable
private fun MarkdownTextEditorPane(
    value: TextFieldValue,
    onValueChange: (TextFieldValue) -> Unit,
    onToggleChecklistLine: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val colorScheme = MaterialTheme.colorScheme
    val textStyle = MaterialTheme.typography.bodyLarge.copy(
        color = colorScheme.onSurface
    )
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    val imeBottomPx = WindowInsets.ime.getBottom(density)
    var viewportHeightPx by remember { mutableStateOf(0) }
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }
    val liveTransformation = remember(colorScheme) {
        LiveMarkdownVisualTransformation(colorScheme)
    }

    // Keep the caret scrolled comfortably into view when typing or when the keyboard opens
    LaunchedEffect(value.selection, value.text, viewportHeightPx, imeBottomPx, textLayoutResult) {
        val layout = textLayoutResult ?: return@LaunchedEffect
        if (viewportHeightPx <= 0) return@LaunchedEffect
        val cursorOffset = value.selection.end.coerceIn(0, value.text.length)
        val cursorRect = layout.getCursorRect(cursorOffset)
        val extraMarginPx = with(density) { 48.dp.toPx() }
        val topPaddingPx = with(density) { 16.dp.toPx() }
        val viewTop = scrollState.value.toFloat()
        val viewBottom = viewTop + viewportHeightPx
        val desiredBottom = cursorRect.bottom + topPaddingPx + extraMarginPx
        val desiredTop = (cursorRect.top + topPaddingPx - extraMarginPx * 0.5f).coerceAtLeast(0f)

        val targetScroll = when {
            desiredBottom > viewBottom -> (desiredBottom - viewportHeightPx).roundToInt()
            desiredTop < viewTop -> desiredTop.roundToInt()
            else -> null
        }
        if (targetScroll != null) {
            val clamped = targetScroll.coerceIn(0, scrollState.maxValue)
            if (clamped != scrollState.value) {
                scrollState.animateScrollTo(clamped)
            }
        }
    }

    Box(
        modifier = modifier
            .onSizeChanged { viewportHeightPx = it.height }
            .verticalScroll(scrollState)
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                textStyle = textStyle,
                cursorBrush = SolidColor(colorScheme.primary),
                visualTransformation = liveTransformation,
                onTextLayout = { textLayoutResult = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(value.text) {
                        detectTapGestures { pos ->
                            val layout = textLayoutResult ?: return@detectTapGestures
                            val offset = layout.getOffsetForPosition(pos)
                            val hitLine = findChecklistPrefixHit(value.text, offset)
                            if (hitLine != null) {
                                onToggleChecklistLine(hitLine)
                            }
                        }
                    }
                    .testTag("editor_content_input"),
                decorationBox = { innerTextField ->
                    Box(modifier = Modifier.fillMaxWidth()) {
                        if (value.text.isEmpty()) {
                            Text(
                                text = "Write here…",
                                style = textStyle,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                        innerTextField()
                    }
                }
            )
            Spacer(modifier = Modifier.height(64.dp))
        }
    }
}

private val CHECKLIST_LINE_REGEX = Regex("""^(\s*[-*+]\s+\[)([ xX])(\]\s*)""")

private fun findChecklistPrefixHit(text: String, offset: Int): Int? {
    if (text.isEmpty() || offset !in 0..text.length) return null
    var lineIndex = 0
    var pos = 0
    while (pos <= text.length) {
        val nextNewline = text.indexOf('\n', pos).let { if (it < 0) text.length else it }
        if (offset in pos..nextNewline) {
            val line = text.substring(pos, nextNewline)
            val match = CHECKLIST_LINE_REGEX.find(line) ?: return null
            val prefixEnd = pos + match.range.last + 1
            return if (offset in pos..prefixEnd) lineIndex else null
        }
        if (nextNewline == text.length) break
        pos = nextNewline + 1
        lineIndex++
    }
    return null
}

/**
 * Identity-mapped [VisualTransformation] that styles Markdown headings, bold/italic/code,
 * links, quotes, rules, and checklists directly inside the editable text surface.
 */
private class LiveMarkdownVisualTransformation(
    private val colorScheme: ColorScheme
) : VisualTransformation {
    override fun filter(text: AnnotatedString): TransformedText {
        val src = text.text
        if (src.isEmpty()) return TransformedText(text, OffsetMapping.Identity)

        val annotated = buildAnnotatedString {
            append(src)
            val syntaxMuted = SpanStyle(color = colorScheme.onSurfaceVariant.copy(alpha = 0.45f))
            var inFence = false
            var lineStart = 0
            while (lineStart < src.length) {
                val lineEnd = src.indexOf('\n', lineStart).let { if (it < 0) src.length else it }
                val line = src.substring(lineStart, lineEnd)
                val trimmed = line.trimStart()

                if (trimmed.startsWith("```") || trimmed.startsWith("~~~")) {
                    addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            color = colorScheme.primary.copy(alpha = 0.7f),
                            background = colorScheme.surfaceVariant.copy(alpha = 0.55f)
                        ),
                        lineStart,
                        lineEnd
                    )
                    inFence = !inFence
                } else if (inFence) {
                    addStyle(
                        SpanStyle(
                            fontFamily = FontFamily.Monospace,
                            background = colorScheme.surfaceVariant.copy(alpha = 0.45f)
                        ),
                        lineStart,
                        lineEnd
                    )
                } else {
                    val headingMatch = HEADING_REGEX.matchEntire(line)
                    if (headingMatch != null) {
                        val hashesEnd = lineStart + headingMatch.groupValues[1].length
                        val headingFontSize = when (headingMatch.groupValues[1].trim().length) {
                            1 -> 24.sp
                            2 -> 21.sp
                            else -> 18.sp
                        }
                        addStyle(syntaxMuted.copy(fontSize = 14.sp), lineStart, hashesEnd)
                        addStyle(
                            SpanStyle(
                                fontSize = headingFontSize,
                                fontWeight = FontWeight.Bold,
                                color = colorScheme.onSurface
                            ),
                            hashesEnd,
                            lineEnd
                        )
                    } else if (RULE_REGEX.matches(line)) {
                        addStyle(syntaxMuted, lineStart, lineEnd)
                    } else if (trimmed.startsWith(">")) {
                        val markerPos = lineStart + line.indexOf('>')
                        addStyle(syntaxMuted.copy(color = colorScheme.primary.copy(alpha = 0.6f)), markerPos, markerPos + 1)
                        addStyle(
                            SpanStyle(
                                fontStyle = FontStyle.Italic,
                                color = colorScheme.onSurfaceVariant
                            ),
                            markerPos + 1,
                            lineEnd
                        )
                    } else {
                        val checklistMatch = CHECKLIST_LINE_REGEX.find(line)
                        if (checklistMatch != null) {
                            val checked = checklistMatch.groupValues[2].equals("x", ignoreCase = true)
                            val boxStart = lineStart + checklistMatch.range.first
                            val boxEnd = (lineStart + checklistMatch.range.last + 1).coerceAtMost(lineEnd)
                            addStyle(
                                SpanStyle(
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    color = if (checked) colorScheme.primary else colorScheme.onSurfaceVariant
                                ),
                                boxStart,
                                boxEnd
                            )
                            if (checked && boxEnd < lineEnd) {
                                addStyle(
                                    SpanStyle(
                                        textDecoration = TextDecoration.LineThrough,
                                        color = colorScheme.onSurfaceVariant.copy(alpha = 0.65f)
                                    ),
                                    boxEnd,
                                    lineEnd
                                )
                            }
                        } else {
                            val bulletMatch = BULLET_LINE_REGEX.find(line)
                            if (bulletMatch != null) {
                                val markerEnd = (lineStart + bulletMatch.range.last + 1).coerceAtMost(lineEnd)
                                addStyle(
                                    SpanStyle(color = colorScheme.primary, fontWeight = FontWeight.Bold),
                                    lineStart,
                                    markerEnd
                                )
                            }
                        }
                    }

                    // Inline spans: `code`, **bold**, *italic*, [label](url)
                    INLINE_CODE_REGEX.findAll(line).forEach { m ->
                        val s = lineStart + m.range.first
                        val e = lineStart + m.range.last + 1
                        addStyle(syntaxMuted, s, s + 1)
                        addStyle(
                            SpanStyle(
                                fontFamily = FontFamily.Monospace,
                                background = colorScheme.surfaceVariant.copy(alpha = 0.7f)
                            ),
                            s + 1,
                            e - 1
                        )
                        addStyle(syntaxMuted, e - 1, e)
                    }
                    BOLD_REGEX.findAll(line).forEach { m ->
                        val s = lineStart + m.range.first
                        val e = lineStart + m.range.last + 1
                        addStyle(syntaxMuted, s, s + 2)
                        addStyle(SpanStyle(fontWeight = FontWeight.Bold), s + 2, e - 2)
                        addStyle(syntaxMuted, e - 2, e)
                    }
                    ITALIC_REGEX.findAll(line).forEach { m ->
                        val s = lineStart + m.range.first
                        val e = lineStart + m.range.last + 1
                        addStyle(syntaxMuted, s, s + 1)
                        addStyle(SpanStyle(fontStyle = FontStyle.Italic), s + 1, e - 1)
                        addStyle(syntaxMuted, e - 1, e)
                    }
                    LINK_REGEX.findAll(line).forEach { m ->
                        val fullStart = lineStart + m.range.first
                        val labelRange = m.groups[1]?.range
                        val fullEnd = lineStart + m.range.last + 1
                        if (labelRange != null) {
                            val ls = lineStart + labelRange.first
                            val le = lineStart + labelRange.last + 1
                            addStyle(syntaxMuted, fullStart, ls)
                            addStyle(
                                SpanStyle(
                                    color = colorScheme.primary,
                                    textDecoration = TextDecoration.Underline
                                ),
                                ls,
                                le
                            )
                            addStyle(syntaxMuted, le, fullEnd)
                        }
                    }
                }

                if (lineEnd == src.length) break
                lineStart = lineEnd + 1
            }
        }
        return TransformedText(annotated, OffsetMapping.Identity)
    }

    companion object {
        private val HEADING_REGEX = Regex("""^(\s{0,3}#{1,3}\s+)(.*)$""")
        private val RULE_REGEX = Regex("""^\s*([-*_])\1{2,}\s*$""")
        private val BULLET_LINE_REGEX = Regex("""^\s*([-*+]|\d+\.)\s+""")
        private val INLINE_CODE_REGEX = Regex("""`([^`\n]+)`""")
        private val BOLD_REGEX = Regex("""\*\*([^*\n]+)\*\*|__([^_\n]+)__""")
        private val ITALIC_REGEX = Regex("""(?<!\*)\*([^*\n]+)\*(?!\*)|(?<!_)_([^_\n]+)_(?!_)""")
        private val LINK_REGEX = Regex("""\[([^\]\n]+)\]\(([^)\n]+)\)""")
    }
}

@Composable
private fun FormattingToolbar(
    onFormat: (FormatAction) -> Unit
) {
    Surface(
        tonalElevation = 3.dp,
        modifier = Modifier
            .fillMaxWidth()
            .windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime))
    ) {
        Column {
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = { onFormat(FormatAction.H1) },
                    modifier = Modifier.testTag("fmt_h1")
                ) {
                    Text("H1", fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = { onFormat(FormatAction.H2) },
                    modifier = Modifier.testTag("fmt_h2")
                ) {
                    Text("H2", fontWeight = FontWeight.Bold)
                }
                TextButton(
                    onClick = { onFormat(FormatAction.H3) },
                    modifier = Modifier.testTag("fmt_h3")
                ) {
                    Text("H3", fontWeight = FontWeight.Bold)
                }
                IconButton(
                    onClick = { onFormat(FormatAction.BOLD) },
                    modifier = Modifier.testTag("fmt_bold")
                ) {
                    Icon(Icons.Default.FormatBold, contentDescription = "Bold")
                }
                IconButton(
                    onClick = { onFormat(FormatAction.ITALIC) },
                    modifier = Modifier.testTag("fmt_italic")
                ) {
                    Icon(Icons.Default.FormatItalic, contentDescription = "Italic")
                }
                IconButton(
                    onClick = { onFormat(FormatAction.CODE) },
                    modifier = Modifier.testTag("fmt_code")
                ) {
                    Icon(Icons.Default.Code, contentDescription = "Inline code")
                }
                IconButton(
                    onClick = { onFormat(FormatAction.CHECKLIST) },
                    modifier = Modifier.testTag("fmt_checklist")
                ) {
                    Icon(Icons.Default.CheckBox, contentDescription = "Checklist")
                }
                IconButton(
                    onClick = { onFormat(FormatAction.LINK) },
                    modifier = Modifier.testTag("fmt_link")
                ) {
                    Icon(Icons.Default.Link, contentDescription = "Insert link")
                }
                IconButton(
                    onClick = { onFormat(FormatAction.QUOTE) },
                    modifier = Modifier.testTag("fmt_quote")
                ) {
                    Icon(Icons.Default.FormatQuote, contentDescription = "Quote")
                }
                Spacer(modifier = Modifier.width(4.dp))
            }
        }
    }
}
