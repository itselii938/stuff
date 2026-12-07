package com.eli.notes.ui

import android.content.ClipData
import android.content.ClipDescription
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.draganddrop.dragAndDropSource
import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.DragAndDropTransferData
import androidx.compose.ui.draganddrop.mimeTypes
import androidx.compose.ui.draganddrop.toAndroidDragEvent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import com.yilai.stuff.core.StuffSwipeToDelete
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckBox
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SuggestionChip
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.eli.notes.NoteListItem
import com.eli.notes.NotesUiState
import com.eli.notes.data.FOLDER_ALL_ID
import com.eli.notes.data.FOLDER_ALL_NAME
import com.eli.notes.data.FOLDER_UNFILED_ID
import com.eli.notes.data.FOLDER_UNFILED_NAME
import com.eli.notes.data.FolderFilter
import com.eli.notes.data.NoteFolder
import com.eli.notes.data.NotesViewMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private sealed interface FolderDialogState {
    data object None : FolderDialogState
    data object Manage : FolderDialogState
    data class CreateOrRename(val editingFolder: NoteFolder? = null) : FolderDialogState
    data class ConfirmDelete(val folder: NoteFolder) : FolderDialogState
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun NotesHomeScreen(
    uiState: NotesUiState,
    snackbarHostState: SnackbarHostState,
    onSearchQueryChange: (String) -> Unit,
    onSelectFolder: (FolderFilter) -> Unit,
    onToggleViewMode: () -> Unit,
    onCreateNote: () -> Unit,
    onOpenNote: (String) -> Unit,
    onTogglePinNote: (String) -> Unit,
    onDeleteNote: (String) -> Unit,
    onMoveNoteToFolder: (String, String?) -> Unit,
    onCreateFolder: (String) -> Boolean,
    onRenameFolder: (String, String) -> Boolean,
    onDeleteFolder: (String) -> Unit,
    onClearFolderError: () -> Unit,
    modifier: Modifier = Modifier
) {
    var folderDialogState by remember { mutableStateOf<FolderDialogState>(FolderDialogState.None) }
    var folderNameDraft by remember { mutableStateOf("") }

    val topInset = androidx.compose.foundation.layout.WindowInsets.statusBars
        .asPaddingValues().calculateTopPadding()
    val bottomInset = androidx.compose.foundation.layout.WindowInsets.navigationBars
        .asPaddingValues().calculateBottomPadding()
    val notesListState = androidx.compose.foundation.lazy.rememberLazyListState()
    val notesGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val titleAlpha = remember(uiState.viewMode, notesListState, notesGridState) {
        androidx.compose.runtime.derivedStateOf {
            val (idx, offset) = if (uiState.viewMode == NotesViewMode.LIST) {
                notesListState.firstVisibleItemIndex to notesListState.firstVisibleItemScrollOffset
            } else {
                notesGridState.firstVisibleItemIndex to notesGridState.firstVisibleItemScrollOffset
            }
            if (idx > 0) 0f else (1f - offset / 96f).coerceIn(0f, 1f)
        }
    }.value

    // The folder chips sit under the search band, and they ride up with it when it folds into
    // the bubble. The list padding has to follow the same curve or a gap opens above the first note.
    var searchFocused by remember { mutableStateOf(false) }
    val chromePinned = searchFocused || uiState.searchQuery.isNotEmpty()
    val chromeCollapse = if (chromePinned) 0f else (1f - titleAlpha)
    val contentTop = topInset + androidx.compose.ui.unit.lerp(164.dp, 112.dp, chromeCollapse)

    Scaffold(
        modifier = modifier.fillMaxSize(),
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        contentWindowInsets = androidx.compose.foundation.layout.WindowInsets(0, 0, 0, 0)
    ) { _ ->
        androidx.activity.compose.BackHandler(
            enabled = folderDialogState != FolderDialogState.None || uiState.searchQuery.isNotEmpty()
        ) {
            when {
                folderDialogState != FolderDialogState.None -> folderDialogState = FolderDialogState.None
                uiState.searchQuery.isNotEmpty() -> onSearchQueryChange("")
            }
        }
        com.yilai.stuff.core.StuffGlassHost(
            modifier = Modifier.fillMaxSize(),
            overlay = {
                Column(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    com.yilai.stuff.kit.StuffMiniAppHeader(
                        title = "Notes",
                        collapse = 1f - titleAlpha,
                        search = com.yilai.stuff.kit.StuffSearchSpec(
                            query = uiState.searchQuery,
                            onQueryChange = onSearchQueryChange,
                            placeholder = "Search notes"
                        ),
                        onFocusChange = { searchFocused = it },
                        actions = {
                            com.yilai.stuff.core.StuffGlassIconButton(
                                icon = if (uiState.viewMode == NotesViewMode.LIST) {
                                    Icons.Default.GridView
                                } else {
                                    Icons.AutoMirrored.Filled.ViewList
                                },
                                contentDescription = if (uiState.viewMode == NotesViewMode.LIST) {
                                    "Switch to grid view"
                                } else {
                                    "Switch to list view"
                                },
                                onClick = onToggleViewMode,
                                modifier = Modifier.testTag("notes_view_toggle")
                            )
                            com.yilai.stuff.core.StuffGlassIconButton(
                                icon = Icons.Default.FolderOpen,
                                contentDescription = "Manage folders",
                                onClick = { folderDialogState = FolderDialogState.Manage },
                                modifier = Modifier.testTag("notes_manage_folders")
                            )
                        }
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        com.yilai.stuff.core.StuffFloatingPillRow(
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            val allCount = uiState.folderCounts[FOLDER_ALL_ID] ?: 0
                            com.yilai.stuff.core.StuffGlassSegmentTab(
                                label = "$FOLDER_ALL_NAME ($allCount)",
                                selected = uiState.folderFilter == FolderFilter.All,
                                onClick = { onSelectFolder(FolderFilter.All) },
                                modifier = Modifier.testTag("folder_chip_all")
                            )
                            val unfiledCount = uiState.folderCounts[FOLDER_UNFILED_ID] ?: 0
                            var unfiledDragHovered by remember { mutableStateOf(false) }
                            val unfiledDropTarget = remember(onMoveNoteToFolder) {
                                object : DragAndDropTarget {
                                    override fun onEntered(event: DragAndDropEvent) {
                                        unfiledDragHovered = true
                                    }

                                    override fun onExited(event: DragAndDropEvent) {
                                        unfiledDragHovered = false
                                    }

                                    override fun onEnded(event: DragAndDropEvent) {
                                        unfiledDragHovered = false
                                    }

                                    override fun onDrop(event: DragAndDropEvent): Boolean {
                                        unfiledDragHovered = false
                                        val noteId = event.toAndroidDragEvent().clipData
                                            ?.takeIf { it.itemCount > 0 }
                                            ?.getItemAt(0)?.text?.toString()
                                            ?: return false
                                        onMoveNoteToFolder(noteId, null)
                                        return true
                                    }
                                }
                            }
                            com.yilai.stuff.core.StuffGlassSegmentTab(
                                label = "$FOLDER_UNFILED_NAME ($unfiledCount)",
                                selected = uiState.folderFilter == FolderFilter.Unfiled,
                                onClick = { onSelectFolder(FolderFilter.Unfiled) },
                                modifier = Modifier
                                    .testTag("folder_chip_unfiled")
                                    .then(
                                        if (unfiledDragHovered) {
                                            Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                        } else {
                                            Modifier
                                        }
                                    )
                                    .dragAndDropTarget(
                                        shouldStartDragAndDrop = { event ->
                                            event.mimeTypes().contains(ClipDescription.MIMETYPE_TEXT_PLAIN)
                                        },
                                        target = unfiledDropTarget
                                    )
                            )
                            uiState.folders.forEach { folder ->
                                val count = uiState.folderCounts[folder.id] ?: 0
                                val isSelected = uiState.folderFilter == FolderFilter.Custom(folder.id)
                                var folderDragHovered by remember(folder.id) { mutableStateOf(false) }
                                val folderDropTarget = remember(folder.id, onMoveNoteToFolder) {
                                    object : DragAndDropTarget {
                                        override fun onEntered(event: DragAndDropEvent) {
                                            folderDragHovered = true
                                        }

                                        override fun onExited(event: DragAndDropEvent) {
                                            folderDragHovered = false
                                        }

                                        override fun onEnded(event: DragAndDropEvent) {
                                            folderDragHovered = false
                                        }

                                        override fun onDrop(event: DragAndDropEvent): Boolean {
                                            folderDragHovered = false
                                            val noteId = event.toAndroidDragEvent().clipData
                                                ?.takeIf { it.itemCount > 0 }
                                                ?.getItemAt(0)?.text?.toString()
                                                ?: return false
                                            onMoveNoteToFolder(noteId, folder.id)
                                            return true
                                        }
                                    }
                                }
                                com.yilai.stuff.core.StuffGlassSegmentTab(
                                    label = "${folder.name} ($count)",
                                    selected = isSelected,
                                    onClick = { onSelectFolder(FolderFilter.Custom(folder.id)) },
                                    modifier = Modifier
                                        .testTag("folder_chip_${folder.id}")
                                        .then(
                                            if (folderDragHovered) {
                                                Modifier.border(2.dp, MaterialTheme.colorScheme.primary, CircleShape)
                                            } else {
                                                Modifier
                                            }
                                        )
                                        .dragAndDropTarget(
                                            shouldStartDragAndDrop = { event ->
                                                event.mimeTypes().contains(ClipDescription.MIMETYPE_TEXT_PLAIN)
                                            },
                                            target = folderDropTarget
                                        )
                                        .combinedClickable(
                                            onClick = { onSelectFolder(FolderFilter.Custom(folder.id)) },
                                            onLongClick = { folderDialogState = FolderDialogState.Manage }
                                        )
                                )
                            }
                        }
                        com.yilai.stuff.core.StuffGlassIconButton(
                            icon = Icons.Default.CreateNewFolder,
                            contentDescription = "Add folder",
                            size = 40.dp,
                            iconSize = 18.dp,
                            onClick = {
                                onClearFolderError()
                                folderNameDraft = ""
                                folderDialogState = FolderDialogState.CreateOrRename(editingFolder = null)
                            },
                            modifier = Modifier.testTag("folder_add_chip")
                        )
                    }
                }

                com.yilai.stuff.core.StuffGlassFab(
                    icon = Icons.Default.Add,
                    contentDescription = "New note",
                    onClick = onCreateNote,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .navigationBarsPadding()
                        .padding(end = 20.dp, bottom = 20.dp)
                        .testTag("notes_create_fab")
                )
            }
        ) { source ->
            if (uiState.visibleNotes.isEmpty()) {
                EmptyNotesState(
                    hasQuery = uiState.searchQuery.trim().isNotEmpty(),
                    hasMatchesInOtherFolders = uiState.hasMatchesInOtherFolders,
                    onSearchAllNotes = { onSelectFolder(FolderFilter.All) },
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(top = contentTop)
                )
            } else if (uiState.viewMode == NotesViewMode.LIST) {
                LazyColumn(
                    state = notesListState,
                    modifier = source
                        .fillMaxSize()
                        .testTag("notes_list"),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = contentTop,
                        bottom = bottomInset + 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.visibleNotes, key = { it.note.id }) { item ->
                        StuffSwipeToDelete(
                            onDelete = { onDeleteNote(item.note.id) }
                        ) {
                            NoteCard(
                                item = item,
                                isGrid = false,
                                onClick = { onOpenNote(item.note.id) },
                                onTogglePin = { onTogglePinNote(item.note.id) },
                                onDelete = { onDeleteNote(item.note.id) }
                            )
                        }
                    }
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(2),
                    state = notesGridState,
                    modifier = source
                        .fillMaxSize()
                        .testTag("notes_grid"),
                    contentPadding = PaddingValues(
                        start = 16.dp,
                        end = 16.dp,
                        top = contentTop,
                        bottom = bottomInset + 96.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(uiState.visibleNotes, key = { it.note.id }) { item ->
                        NoteCard(
                            item = item,
                            isGrid = true,
                            onClick = { onOpenNote(item.note.id) },
                            onTogglePin = { onTogglePinNote(item.note.id) },
                            onDelete = { onDeleteNote(item.note.id) }
                        )
                    }
                }
            }
        }
    }

    when (val dialog = folderDialogState) {
        FolderDialogState.None -> Unit

        FolderDialogState.Manage -> {
            AlertDialog(
                onDismissRequest = { folderDialogState = FolderDialogState.None },
                title = { Text("Folders") },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.testTag("manage_folders_dialog")
                    ) {
                        if (uiState.folders.isEmpty()) {
                            Text(
                                text = "No folders.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            uiState.folders.forEach { folder ->
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Folder,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary
                                    )
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        text = "${folder.name} (${uiState.folderCounts[folder.id] ?: 0})",
                                        style = MaterialTheme.typography.bodyLarge,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    IconButton(
                                        onClick = {
                                            onClearFolderError()
                                            folderNameDraft = folder.name
                                            folderDialogState = FolderDialogState.CreateOrRename(folder)
                                        },
                                        modifier = Modifier.testTag("folder_rename_${folder.id}")
                                    ) {
                                        Icon(Icons.Default.Edit, contentDescription = "Rename folder")
                                    }
                                    IconButton(
                                        onClick = {
                                            folderDialogState = FolderDialogState.ConfirmDelete(folder)
                                        },
                                        modifier = Modifier.testTag("folder_delete_${folder.id}")
                                    ) {
                                        Icon(Icons.Default.DeleteOutline, contentDescription = "Delete folder")
                                    }
                                }
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onClearFolderError()
                            folderNameDraft = ""
                            folderDialogState = FolderDialogState.CreateOrRename(editingFolder = null)
                        },
                        modifier = Modifier.testTag("manage_folders_add")
                    ) {
                        Text("New Folder")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { folderDialogState = FolderDialogState.None }) {
                        Text("Close")
                    }
                }
            )
        }

        is FolderDialogState.CreateOrRename -> {
            val isRename = dialog.editingFolder != null
            AlertDialog(
                onDismissRequest = {
                    onClearFolderError()
                    folderDialogState = FolderDialogState.None
                },
                title = { Text(if (isRename) "Rename Folder" else "New Folder") },
                text = {
                    Column {
                        OutlinedTextField(
                            value = folderNameDraft,
                            onValueChange = {
                                folderNameDraft = it
                                if (uiState.folderDialogError != null) {
                                    onClearFolderError()
                                }
                            },
                            label = { Text("Folder name") },
                            singleLine = true,
                            isError = uiState.folderDialogError != null,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("folder_name_input")
                        )
                        if (uiState.folderDialogError != null) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = uiState.folderDialogError,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.testTag("folder_name_error")
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            val ok = if (isRename) {
                                onRenameFolder(dialog.editingFolder.id, folderNameDraft)
                            } else {
                                onCreateFolder(folderNameDraft)
                            }
                            if (ok) {
                                folderDialogState = FolderDialogState.None
                            }
                        },
                        modifier = Modifier.testTag("folder_dialog_confirm")
                    ) {
                        Text(if (isRename) "Save" else "Create")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = {
                            onClearFolderError()
                            folderDialogState = FolderDialogState.None
                        },
                        modifier = Modifier.testTag("folder_dialog_cancel")
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }

        is FolderDialogState.ConfirmDelete -> {
            AlertDialog(
                onDismissRequest = { folderDialogState = FolderDialogState.None },
                title = { Text("Delete \"${dialog.folder.name}\"?") },
                text = {
                    Text("Notes in this folder will be moved to Unfiled.")
                },
                confirmButton = {
                    TextButton(
                        onClick = {
                            onDeleteFolder(dialog.folder.id)
                            folderDialogState = FolderDialogState.None
                        },
                        modifier = Modifier.testTag("folder_delete_confirm")
                    ) {
                        Text("Delete")
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { folderDialogState = FolderDialogState.None },
                        modifier = Modifier.testTag("folder_delete_cancel")
                    ) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

@Composable
private fun NoteCard(
    item: NoteListItem,
    isGrid: Boolean,
    onClick: () -> Unit,
    onTogglePin: () -> Unit,
    onDelete: () -> Unit
) {
    val note = item.note
    val dateLabel = remember(note.updatedAt) {
        SimpleDateFormat("d MMM, HH:mm", Locale.UK).format(Date(note.updatedAt))
    }

    Card(
        onClick = onClick,
        shape = com.yilai.stuff.core.StuffRadii.largeShape,
        colors = CardDefaults.cardColors(
            containerColor = if (note.isPinned) {
                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerLow
            }
        ),
        modifier = Modifier
            .fillMaxWidth()
            .dragAndDropSource(
                transferData = { _ ->
                    DragAndDropTransferData(
                        clipData = ClipData.newPlainText("stuff_note_id", note.id)
                    )
                }
            )
            .testTag("note_card_${note.id}")
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = note.title.trim().ifBlank { "Untitled" },
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = onTogglePin,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("note_pin_${note.id}")
                ) {
                    Icon(
                        imageVector = if (note.isPinned) Icons.Default.PushPin else Icons.Outlined.PushPin,
                        contentDescription = if (note.isPinned) "Unpin note" else "Pin note",
                        tint = if (note.isPinned) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(18.dp)
                    )
                }
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(32.dp)
                        .testTag("note_delete_${note.id}")
                ) {
                    Icon(
                        imageVector = Icons.Default.DeleteOutline,
                        contentDescription = "Delete note",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (item.snippet.isNotBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = item.snippet,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = if (isGrid) 3 else 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = item.folderName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (item.checklistSummary.hasChecklists) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.CheckBox,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(13.dp)
                        )
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = "${item.checklistSummary.checked}/${item.checklistSummary.total}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
                Text(
                    text = "·",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.outline
                )
                Text(
                    text = dateLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun EmptyNotesState(
    hasQuery: Boolean,
    hasMatchesInOtherFolders: Boolean,
    onSearchAllNotes: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.padding(24.dp),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                text = if (hasQuery) "No matches" else "Nothing here",
                style = MaterialTheme.typography.titleMedium
            )
            Text(
                text = if (hasQuery) {
                    "Try another word, or look in a different folder."
                } else {
                    "Notes you write will show up here."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (hasMatchesInOtherFolders) {
                OutlinedButton(
                    onClick = onSearchAllNotes,
                    modifier = Modifier.testTag("notes_search_all_folders")
                ) {
                    Text("Search in All Notes")
                }
            }
        }
    }
}
