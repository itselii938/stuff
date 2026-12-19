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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.FormatListBulleted
import androidx.compose.material.icons.automirrored.rounded.Redo
import androidx.compose.material.icons.automirrored.rounded.Undo
import androidx.compose.material.icons.rounded.AutoFixHigh
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckBox
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.FormatBold
import androidx.compose.material.icons.rounded.FormatItalic
import androidx.compose.material.icons.rounded.FormatQuote
import androidx.compose.material.icons.rounded.Keyboard
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PushPin
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.outlined.PushPin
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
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
import com.eli.notes.data.DrawingStroke
import com.eli.notes.data.EditorMode
import com.eli.notes.data.FOLDER_UNFILED_NAME
import com.eli.notes.data.NoteFolder
import com.eli.notes.data.NoteItem
import com.eli.notes.data.NotesExporter
import com.eli.notes.data.NotesRepository
import com.eli.notes.domain.DrawingLogic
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
    modifier: Modifier = Modifier,
    onStrokesChange: (List<DrawingStroke>) -> Unit = {}
) {
    BackHandler { onBack() }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    var showFolderPickerDialog by remember { mutableStateOf(false) }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showClearMarkupDialog by remember { mutableStateOf(false) }
    var showFindReplace by remember { mutableStateOf(false) }
    var findQuery by remember { mutableStateOf("") }
    var replaceQuery by remember { mutableStateOf("") }
    var matchCursor by remember { mutableStateOf(0) }

    var isDrawMode by remember(editor.noteId) { mutableStateOf(false) }
    var markupTool by remember { mutableStateOf(MarkupTool.PEN) }
    var brushColorArgb by remember { mutableStateOf(MarkupPalette.swatches.first()) }
    var widthPreset by remember { mutableStateOf(MarkupWidthPreset.MEDIUM) }
    var historyState by remember(editor.noteId) {
        mutableStateOf(DrawingLogic.StrokeHistoryState(strokes = editor.strokes))
    }
    var activeStroke by remember(editor.noteId) { mutableStateOf<DrawingStroke?>(null) }
    var eraseStartStrokes by remember(editor.noteId) { mutableStateOf<List<DrawingStroke>?>(null) }

    LaunchedEffect(editor.strokes) {
        if (historyState.strokes != editor.strokes) {
            historyState = historyState.copy(strokes = editor.strokes)
        }
    }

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
        NoteItem(
            id = editor.noteId,
            title = editor.title,
            content = editor.content,
            folderId = editor.folderId,
            isPinned = editor.isPinned,
            createdAt = editor.createdAt,
            updatedAt = editor.updatedAt,
            strokes = editor.strokes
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
                EditorBottomBar(
                    isDrawMode = isDrawMode,
                    onToggleDrawMode = {
                        val next = !isDrawMode
                        isDrawMode = next
                        if (next) {
                            focusManager.clearFocus(force = true)
                            keyboardController?.hide()
                        }
                    },
                    markupTool = markupTool,
                    onSelectTool = { markupTool = it },
                    brushColorArgb = brushColorArgb,
                    onSelectColor = { brushColorArgb = it },
                    widthPreset = widthPreset,
                    onSelectWidth = { widthPreset = it },
                    canUndo = historyState.canUndo,
                    canRedo = historyState.canRedo,
                    hasStrokes = historyState.strokes.isNotEmpty(),
                    onUndo = {
                        val next = DrawingLogic.undo(historyState)
                        historyState = next
                        onStrokesChange(next.strokes)
                    },
                    onRedo = {
                        val next = DrawingLogic.redo(historyState)
                        historyState = next
                        onStrokesChange(next.strokes)
                    },
                    onRequestClear = { showClearMarkupDialog = true },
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
                ) {
                    com.yilai.stuff.kit.StuffMiniAppHeader(
                        title = "Note",
                        subtitle = folderDisplayName,
                        onBack = onBack,
                        actions = {
                            Box {
                                com.yilai.stuff.core.StuffGlassIconButton(
                                    icon = Icons.Rounded.MoreVert,
                                    contentDescription = "More options",
                                    onClick = { showMoreMenu = true },
                                    modifier = Modifier.testTag("editor_more_menu")
                                )
                        DropdownMenu(
                            expanded = showMoreMenu,
                            onDismissRequest = { showMoreMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = { Text(if (editor.isPinned) "Unpin note" else "Pin note") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = if (editor.isPinned) Icons.Rounded.PushPin else Icons.Outlined.PushPin,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    showMoreMenu = false
                                    onTogglePin()
                                },
                                modifier = Modifier.testTag("editor_pin_button")
                            )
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
                                            Icons.Rounded.Edit
                                        } else {
                                            Icons.Rounded.Visibility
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
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null)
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
                                    Icon(Icons.Rounded.Search, contentDescription = null)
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
                                    Icon(Icons.Rounded.Share, contentDescription = null)
                                },
                                onClick = {
                                    showMoreMenu = false
                                    val shareIntent = NotesExporter.createPlainTextShareIntent(currentNoteSnapshot)
                                    com.yilai.stuff.core.StuffShareSheet.shareIntent(context, shareIntent, "Share note")
                                },
                                modifier = Modifier.testTag("editor_share_text")
                            )
                            DropdownMenuItem(
                                text = { Text("Export .md") },
                                leadingIcon = {
                                    Icon(
                                        Icons.AutoMirrored.Rounded.FormatListBulleted,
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
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null)
                                },
                                onClick = {
                                    showMoreMenu = false
                                    showDeleteDialog = true
                                },
                                modifier = Modifier.testTag("editor_delete_button")
                            )
                        }
                    }
                    }
                    )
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
                    isDrawMode = isDrawMode,
                    strokes = historyState.strokes,
                    activeStroke = activeStroke,
                    markupTool = markupTool,
                    brushColorArgb = brushColorArgb,
                    brushWidthDp = widthPreset.widthDp,
                    onActiveStrokeChange = { activeStroke = it },
                    onCommitStroke = { completed ->
                        val next = DrawingLogic.pushSnapshot(
                            historyState,
                            historyState.strokes + completed
                        )
                        historyState = next
                        onStrokesChange(next.strokes)
                    },
                    onEraseAt = { xDp, yDp, widthDp ->
                        if (eraseStartStrokes == null) {
                            eraseStartStrokes = historyState.strokes
                        }
                        val remaining = DrawingLogic.eraseStrokesAt(
                            strokes = historyState.strokes,
                            xDp = xDp,
                            yDp = yDp,
                            canvasWidthDp = widthDp
                        )
                        if (remaining != historyState.strokes) {
                            historyState = historyState.copy(strokes = remaining)
                        }
                    },
                    onFinishEraseGesture = {
                        val before = eraseStartStrokes
                        eraseStartStrokes = null
                        if (before != null && before != historyState.strokes) {
                            val after = historyState.strokes
                            val pushed = DrawingLogic.pushSnapshot(
                                historyState.copy(strokes = before),
                                after
                            )
                            historyState = pushed
                            onStrokesChange(pushed.strokes)
                        }
                    },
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
                    strokes = historyState.strokes,
                    modifier = Modifier
                        .fillMaxSize()
                        .weight(1f)
                )
            }
            }
        }
    }

    if (showClearMarkupDialog) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showClearMarkupDialog = false },
            title = "Clear all drawings?",
            message = "All ink strokes on this note will be cleared. You can undo this right away.",
            primaryLabel = "Clear",
            destructive = true,
            onPrimaryClick = {
                showClearMarkupDialog = false
                val next = DrawingLogic.clear(historyState)
                historyState = next
                onStrokesChange(next.strokes)
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showClearMarkupDialog = false }
        )
    }

    if (showDeleteDialog) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showDeleteDialog = false },
            title = "Delete note?",
            message = "This note will be removed from your notes.",
            primaryLabel = "Delete",
            destructive = true,
            onPrimaryClick = {
                showDeleteDialog = false
                onDeleteNote()
            },
            secondaryLabel = "Cancel",
            onSecondaryClick = { showDeleteDialog = false },
        )
    }

    if (showFolderPickerDialog) {
        com.yilai.stuff.core.StuffPopup(
            onDismissRequest = { showFolderPickerDialog = false },
            title = "Move to folder",
            secondaryLabel = "Close",
            onSecondaryClick = { showFolderPickerDialog = false },
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(com.yilai.stuff.core.StuffRadii.smallShape)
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
                        imageVector = Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary
                    )
                }
            }
            folders.forEach { folder ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(com.yilai.stuff.core.StuffRadii.smallShape)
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
                            imageVector = Icons.Rounded.Check,
                            contentDescription = "Selected",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }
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
                    Icon(Icons.Rounded.KeyboardArrowUp, contentDescription = "Previous match")
                }
                IconButton(onClick = onNext, enabled = matchCount > 0) {
                    Icon(Icons.Rounded.KeyboardArrowDown, contentDescription = "Next match")
                }
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.Close, contentDescription = "Close find")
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
            .clip(com.yilai.stuff.core.StuffRadii.smallShape)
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
    isDrawMode: Boolean,
    strokes: List<DrawingStroke>,
    activeStroke: DrawingStroke?,
    markupTool: MarkupTool,
    brushColorArgb: Long,
    brushWidthDp: Float,
    onActiveStrokeChange: (DrawingStroke?) -> Unit,
    onCommitStroke: (DrawingStroke) -> Unit,
    onEraseAt: (Float, Float, Float) -> Unit,
    onFinishEraseGesture: () -> Unit,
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
    LaunchedEffect(value.selection, value.text, viewportHeightPx, imeBottomPx, textLayoutResult, isDrawMode) {
        if (isDrawMode) return@LaunchedEffect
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

    val maxStrokeY = remember(strokes, activeStroke) {
        val all = if (activeStroke != null) strokes + activeStroke else strokes
        all.maxOfOrNull { s -> s.points.maxOfOrNull { it.y } ?: 0f } ?: 0f
    }

    Box(
        modifier = modifier
            .onSizeChanged { viewportHeightPx = it.height }
            .verticalScroll(scrollState, enabled = !isDrawMode)
            .padding(horizontal = 16.dp, vertical = 16.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                readOnly = isDrawMode,
                enabled = !isDrawMode,
                textStyle = textStyle,
                cursorBrush = SolidColor(colorScheme.primary),
                visualTransformation = liveTransformation,
                onTextLayout = { textLayoutResult = it },
                modifier = Modifier
                    .fillMaxWidth()
                    .pointerInput(value.text, isDrawMode) {
                        if (isDrawMode) return@pointerInput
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
                        if (value.text.isEmpty() && strokes.isEmpty() && activeStroke == null) {
                            Text(
                                text = if (isDrawMode) "Draw anywhere on the page…" else "Write here…",
                                style = textStyle,
                                color = colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                            )
                        }
                        innerTextField()
                    }
                }
            )
            val minCanvasPad = if (isDrawMode || strokes.isNotEmpty()) {
                maxOf(320f, maxStrokeY + 96f).dp
            } else {
                64.dp
            }
            Spacer(modifier = Modifier.height(minCanvasPad))
        }
        NoteMarkupCanvas(
            strokes = strokes,
            activeStroke = activeStroke,
            isDrawMode = isDrawMode,
            activeTool = markupTool,
            brushColorArgb = brushColorArgb,
            brushWidthDp = brushWidthDp,
            onActiveStrokeChange = onActiveStrokeChange,
            onCommitStroke = onCommitStroke,
            onEraseAt = onEraseAt,
            onFinishEraseGesture = onFinishEraseGesture,
            modifier = Modifier.matchParentSize()
        )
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
private fun EditorBottomBar(
    isDrawMode: Boolean,
    onToggleDrawMode: () -> Unit,
    markupTool: MarkupTool,
    onSelectTool: (MarkupTool) -> Unit,
    brushColorArgb: Long,
    onSelectColor: (Long) -> Unit,
    widthPreset: MarkupWidthPreset,
    onSelectWidth: (MarkupWidthPreset) -> Unit,
    canUndo: Boolean,
    canRedo: Boolean,
    hasStrokes: Boolean,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onRequestClear: () -> Unit,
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
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isDrawMode) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (isDrawMode) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .clickable(onClick = onToggleDrawMode)
                        .testTag("editor_draw_toggle")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = if (isDrawMode) Icons.Rounded.Keyboard else Icons.Rounded.Brush,
                            contentDescription = if (isDrawMode) "Switch to keyboard" else "Markup draw mode",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(8.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (isDrawMode) {
                        MarkupModeToolButton(
                            selected = markupTool == MarkupTool.PEN,
                            onClick = { onSelectTool(MarkupTool.PEN) },
                            tag = "markup_pen"
                        ) {
                            Icon(Icons.Rounded.Edit, contentDescription = "Pen", modifier = Modifier.size(18.dp))
                        }
                        MarkupModeToolButton(
                            selected = markupTool == MarkupTool.HIGHLIGHTER,
                            onClick = { onSelectTool(MarkupTool.HIGHLIGHTER) },
                            tag = "markup_highlighter"
                        ) {
                            Icon(Icons.Rounded.Brush, contentDescription = "Highlighter", modifier = Modifier.size(18.dp))
                        }
                        MarkupModeToolButton(
                            selected = markupTool == MarkupTool.ERASER,
                            onClick = { onSelectTool(MarkupTool.ERASER) },
                            tag = "markup_eraser"
                        ) {
                            Icon(Icons.Rounded.AutoFixHigh, contentDescription = "Eraser", modifier = Modifier.size(18.dp))
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        MarkupPalette.swatches.forEach { argb ->
                            val selected = brushColorArgb == argb && markupTool != MarkupTool.ERASER
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(androidx.compose.ui.graphics.Color(argb.toInt()))
                                    .border(
                                        width = if (selected) 2.dp else 1.dp,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                        shape = CircleShape
                                    )
                                    .clickable {
                                        onSelectColor(argb)
                                        if (markupTool == MarkupTool.ERASER) {
                                            onSelectTool(MarkupTool.PEN)
                                        }
                                    }
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        MarkupWidthPreset.entries.forEach { preset ->
                            val selected = widthPreset == preset
                            Surface(
                                shape = com.yilai.stuff.core.StuffRadii.pillShape,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerHigh
                                },
                                modifier = Modifier
                                    .clip(com.yilai.stuff.core.StuffRadii.pillShape)
                                    .clickable { onSelectWidth(preset) }
                            ) {
                                Text(
                                    text = preset.label,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                )
                            }
                        }
                        IconButton(onClick = onUndo, enabled = canUndo, modifier = Modifier.testTag("markup_undo")) {
                            Icon(Icons.AutoMirrored.Rounded.Undo, contentDescription = "Undo")
                        }
                        IconButton(onClick = onRedo, enabled = canRedo, modifier = Modifier.testTag("markup_redo")) {
                            Icon(Icons.AutoMirrored.Rounded.Redo, contentDescription = "Redo")
                        }
                        IconButton(
                            onClick = onRequestClear,
                            enabled = hasStrokes,
                            modifier = Modifier.testTag("markup_clear")
                        ) {
                            Icon(Icons.Rounded.DeleteSweep, contentDescription = "Clear drawing")
                        }
                    } else {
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
                            Icon(Icons.Rounded.FormatBold, contentDescription = "Bold")
                        }
                        IconButton(
                            onClick = { onFormat(FormatAction.ITALIC) },
                            modifier = Modifier.testTag("fmt_italic")
                        ) {
                            Icon(Icons.Rounded.FormatItalic, contentDescription = "Italic")
                        }
                        IconButton(
                            onClick = { onFormat(FormatAction.CODE) },
                            modifier = Modifier.testTag("fmt_code")
                        ) {
                            Icon(Icons.Rounded.Code, contentDescription = "Inline code")
                        }
                        IconButton(
                            onClick = { onFormat(FormatAction.CHECKLIST) },
                            modifier = Modifier.testTag("fmt_checklist")
                        ) {
                            Icon(Icons.Rounded.CheckBox, contentDescription = "Checklist")
                        }
                        IconButton(
                            onClick = { onFormat(FormatAction.LINK) },
                            modifier = Modifier.testTag("fmt_link")
                        ) {
                            Icon(Icons.Rounded.Link, contentDescription = "Insert link")
                        }
                        IconButton(
                            onClick = { onFormat(FormatAction.QUOTE) },
                            modifier = Modifier.testTag("fmt_quote")
                        ) {
                            Icon(Icons.Rounded.FormatQuote, contentDescription = "Quote")
                        }
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                }
            }
        }
    }
}

@Composable
private fun MarkupModeToolButton(
    selected: Boolean,
    onClick: () -> Unit,
    tag: String,
    content: @Composable () -> Unit
) {
    Surface(
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        },
        contentColor = if (selected) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .clickable(onClick = onClick)
            .testTag(tag)
    ) {
        Box(contentAlignment = Alignment.Center) {
            content()
        }
    }
}
