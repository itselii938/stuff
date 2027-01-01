package com.eli.notes

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.eli.notes.data.DrawingStroke
import com.eli.notes.data.EditorMode
import com.eli.notes.data.FOLDER_ALL_ID
import com.eli.notes.data.FOLDER_UNFILED_ID
import com.eli.notes.data.FolderFilter
import com.eli.notes.data.FolderMutationResult
import com.eli.notes.data.NoteFolder
import com.eli.notes.data.NoteItem
import com.eli.notes.data.NotesRepository
import com.eli.notes.data.NotesStoreSnapshot
import com.eli.notes.data.NotesViewMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.UUID

enum class SaveStatus { SAVED, SAVING, ERROR }

data class NoteListItem(
    val note: NoteItem,
    val folderName: String,
    val checklistSummary: ChecklistSummary,
    val snippet: String
)

data class EditorState(
    val noteId: String,
    val title: String,
    val content: String,
    val folderId: String?,
    val isPinned: Boolean,
    val createdAt: Long,
    val updatedAt: Long,
    val isNewBlankDraft: Boolean,
    val strokes: List<DrawingStroke> = emptyList(),
    val editorMode: EditorMode = EditorMode.EDIT,
    val isDirty: Boolean = false,
    val saveStatus: SaveStatus = SaveStatus.SAVED
)

data class NotesUiState(
    val isLoaded: Boolean = false,
    val allNotes: List<NoteItem> = emptyList(),
    val folders: List<NoteFolder> = emptyList(),
    val folderFilter: FolderFilter = FolderFilter.All,
    val searchQuery: String = "",
    val viewMode: NotesViewMode = NotesViewMode.LIST,
    val visibleNotes: List<NoteListItem> = emptyList(),
    val folderCounts: Map<String, Int> = mapOf(
        FOLDER_ALL_ID to 0,
        FOLDER_UNFILED_ID to 0
    ),
    val hasMatchesInOtherFolders: Boolean = false,
    val activeEditor: EditorState? = null,
    val folderDialogError: String? = null,
    val lastDeletedNote: NoteItem? = null
)

sealed interface NotesUiEvent {
    data class ShowUndoDelete(val noteId: String, val title: String) : NotesUiEvent
    data class ShowMessage(val message: String) : NotesUiEvent
}

class NotesViewModel(
    private val repository: NotesRepository,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val autoSaveDebounceMs: Long = 300L,
    private val clock: () -> Long = System::currentTimeMillis,
    private val scopeOverride: CoroutineScope? = null,
    private val savedStateHandle: androidx.lifecycle.SavedStateHandle = androidx.lifecycle.SavedStateHandle()
) : ViewModel() {

    private val workScope: CoroutineScope
        get() = scopeOverride ?: viewModelScope

    private val _uiState = MutableStateFlow(NotesUiState())
    val uiState: StateFlow<NotesUiState> = _uiState.asStateFlow()

    private val _events = MutableSharedFlow<NotesUiEvent>(extraBufferCapacity = 8)
    val events: SharedFlow<NotesUiEvent> = _events.asSharedFlow()

    private var debounceJob: Job? = null

    init {
        workScope.launch {
            val snapshot = repository.load()
            applyLoadedSnapshot(snapshot)
            val savedNoteId = savedStateHandle.get<String>("active_note_id")
            if (!savedNoteId.isNullOrBlank()) {
                openNote(savedNoteId)
            }
        }
    }

    private fun applyLoadedSnapshot(snapshot: NotesStoreSnapshot) {
        _uiState.update { current ->
            val validFolderIds = snapshot.folders.mapTo(mutableSetOf()) { it.id }
            val resolvedFilter = when (val f = current.folderFilter) {
                is FolderFilter.Custom -> if (f.folderId in validFolderIds) f else FolderFilter.All
                else -> f
            }
            recomputeDerived(
                current.copy(
                    isLoaded = true,
                    allNotes = snapshot.notes,
                    folders = snapshot.folders,
                    folderFilter = resolvedFilter,
                    viewMode = snapshot.viewMode
                )
            )
        }
    }

    fun selectFolder(filter: FolderFilter) {
        _uiState.update { current ->
            recomputeDerived(current.copy(folderFilter = filter))
        }
    }

    fun updateSearchQuery(query: String) {
        _uiState.update { current ->
            recomputeDerived(current.copy(searchQuery = query))
        }
    }

    fun toggleViewMode() {
        val nextMode = if (_uiState.value.viewMode == NotesViewMode.LIST) {
            NotesViewMode.GRID
        } else {
            NotesViewMode.LIST
        }
        _uiState.update { it.copy(viewMode = nextMode) }
        workScope.launch(NonCancellable + ioDispatcher) {
            repository.setViewMode(nextMode)
        }
    }

    fun clearFolderDialogError() {
        _uiState.update { it.copy(folderDialogError = null) }
    }

    fun createFolder(rawName: String): Boolean {
        val trimmed = rawName.trim()
        val current = _uiState.value
        val validationError = NotesRepository.validateFolderName(trimmed, current.folders, excludeId = null)
        if (validationError != null) {
            _uiState.update { it.copy(folderDialogError = validationError) }
            return false
        }
        val newFolder = NoteFolder(
            id = UUID.randomUUID().toString(),
            name = trimmed,
            createdAt = clock()
        )
        _uiState.update { state ->
            recomputeDerived(
                state.copy(
                    folders = state.folders + newFolder,
                    folderDialogError = null
                )
            )
        }
        persistCurrentStateAsync()
        return true
    }

    fun renameFolder(folderId: String, rawName: String): Boolean {
        val trimmed = rawName.trim()
        val current = _uiState.value
        if (current.folders.none { it.id == folderId }) {
            _uiState.update { it.copy(folderDialogError = "Folder not found") }
            return false
        }
        val validationError = NotesRepository.validateFolderName(trimmed, current.folders, excludeId = folderId)
        if (validationError != null) {
            _uiState.update { it.copy(folderDialogError = validationError) }
            return false
        }
        _uiState.update { state ->
            val updatedFolders = state.folders.map { folder ->
                if (folder.id == folderId) folder.copy(name = trimmed) else folder
            }
            recomputeDerived(
                state.copy(
                    folders = updatedFolders,
                    folderDialogError = null
                )
            )
        }
        persistCurrentStateAsync()
        return true
    }

    fun deleteFolder(folderId: String) {
        _uiState.update { state ->
            if (state.folders.none { it.id == folderId }) return@update state
            val updatedFolders = state.folders.filterNot { it.id == folderId }
            val updatedNotes = state.allNotes.map { note ->
                if (note.folderId == folderId) note.copy(folderId = null) else note
            }
            val nextFilter = if (state.folderFilter is FolderFilter.Custom &&
                state.folderFilter.folderId == folderId
            ) {
                FolderFilter.All
            } else {
                state.folderFilter
            }
            val updatedEditor = state.activeEditor?.let { ed ->
                if (ed.folderId == folderId) ed.copy(folderId = null) else ed
            }
            recomputeDerived(
                state.copy(
                    folders = updatedFolders,
                    allNotes = updatedNotes,
                    folderFilter = nextFilter,
                    activeEditor = updatedEditor
                )
            )
        }
        persistCurrentStateAsync()
    }

    fun createNewNote() {
        val state = _uiState.value
        val targetFolderId = when (val f = state.folderFilter) {
            is FolderFilter.Custom -> f.folderId.takeIf { id -> state.folders.any { it.id == id } }
            else -> null
        }
        val now = clock()
        val draft = EditorState(
            noteId = UUID.randomUUID().toString(),
            title = "",
            content = "",
            folderId = targetFolderId,
            isPinned = false,
            createdAt = now,
            updatedAt = now,
            isNewBlankDraft = true,
            editorMode = EditorMode.EDIT,
            isDirty = false,
            saveStatus = SaveStatus.SAVED
        )
        _uiState.update { it.copy(activeEditor = draft) }
    }

    /**
     * Opens a note that already carries text, for the assistant to hand work over. It stays
     * a draft: nothing is written to the store until the user keeps it, and the autosave
     * debounce is not armed, so backing out leaves the store untouched.
     */
    fun startDraftFromAssistant(title: String, content: String) {
        val now = clock()
        val draft = EditorState(
            noteId = UUID.randomUUID().toString(),
            title = title.trim(),
            content = content,
            folderId = null,
            isPinned = false,
            createdAt = now,
            updatedAt = now,
            isNewBlankDraft = false,
            editorMode = EditorMode.EDIT,
            isDirty = false,
            saveStatus = SaveStatus.SAVED
        )
        _uiState.update { it.copy(activeEditor = draft) }
    }

    fun openNote(noteId: String) {
        val note = _uiState.value.allNotes.firstOrNull { it.id == noteId } ?: return
        savedStateHandle["active_note_id"] = noteId
        _uiState.update {
            it.copy(
                activeEditor = EditorState(
                    noteId = note.id,
                    title = note.title,
                    content = note.content,
                    folderId = note.folderId,
                    isPinned = note.isPinned,
                    createdAt = note.createdAt,
                    updatedAt = note.updatedAt,
                    isNewBlankDraft = false,
                    strokes = note.strokes,
                    editorMode = EditorMode.EDIT,
                    isDirty = false,
                    saveStatus = SaveStatus.SAVED
                )
            )
        }
    }

    fun updateEditorTitle(title: String) {
        updateActiveEditor(bumpTimestamp = true) { editor ->
            val stillBlankDraft = editor.isNewBlankDraft &&
                title.isBlank() &&
                editor.content.isBlank() &&
                editor.strokes.isEmpty() &&
                !editor.isPinned
            editor.copy(
                title = title,
                isNewBlankDraft = stillBlankDraft
            )
        }
    }

    fun updateEditorContent(content: String) {
        updateActiveEditor(bumpTimestamp = true) { editor ->
            val stillBlankDraft = editor.isNewBlankDraft &&
                editor.title.isBlank() &&
                content.isBlank() &&
                editor.strokes.isEmpty() &&
                !editor.isPinned
            editor.copy(
                content = content,
                isNewBlankDraft = stillBlankDraft
            )
        }
    }

    fun updateEditorStrokes(strokes: List<DrawingStroke>) {
        updateActiveEditor(bumpTimestamp = true) { editor ->
            if (editor.strokes == strokes) return@updateActiveEditor editor
            val stillBlankDraft = editor.isNewBlankDraft &&
                editor.title.isBlank() &&
                editor.content.isBlank() &&
                strokes.isEmpty() &&
                !editor.isPinned
            editor.copy(
                strokes = strokes,
                isNewBlankDraft = stillBlankDraft
            )
        }
    }

    fun toggleEditorChecklist(lineIndex: Int) {
        updateActiveEditor(bumpTimestamp = true) { editor ->
            val toggled = MarkdownParser.toggleChecklistAtLine(editor.content, lineIndex)
            if (toggled == editor.content) return@updateActiveEditor editor
            val stillBlankDraft = editor.isNewBlankDraft &&
                editor.title.isBlank() &&
                toggled.isBlank() &&
                editor.strokes.isEmpty() &&
                !editor.isPinned
            editor.copy(
                content = toggled,
                isNewBlankDraft = stillBlankDraft
            )
        }
    }

    fun setEditorMode(mode: EditorMode) {
        _uiState.update { state ->
            val editor = state.activeEditor ?: return@update state
            state.copy(activeEditor = editor.copy(editorMode = mode))
        }
    }

    fun setEditorFolder(folderId: String?) {
        val validFolderId = folderId?.takeIf { id ->
            _uiState.value.folders.any { it.id == id }
        }
        updateActiveEditor(bumpTimestamp = true) { editor ->
            editor.copy(folderId = validFolderId)
        }
    }

    fun moveNoteToFolder(noteId: String, folderId: String?) {
        val validFolderId = folderId?.takeIf { id ->
            _uiState.value.folders.any { it.id == id }
        }
        val targetFolderName = validFolderId?.let { id ->
            _uiState.value.folders.firstOrNull { it.id == id }?.name
        } ?: com.eli.notes.data.FOLDER_UNFILED_NAME
        var moved = false
        _uiState.update { state ->
            val target = state.allNotes.firstOrNull { it.id == noteId } ?: return@update state
            if (target.folderId == validFolderId) return@update state
            moved = true
            val updated = target.copy(folderId = validFolderId, updatedAt = clock())
            val updatedNotes = state.allNotes.map { if (it.id == noteId) updated else it }
            val updatedEditor = state.activeEditor?.let { ed ->
                if (ed.noteId == noteId) ed.copy(folderId = validFolderId) else ed
            }
            recomputeDerived(
                state.copy(
                    allNotes = updatedNotes,
                    activeEditor = updatedEditor
                )
            )
        }
        if (moved) {
            persistCurrentStateAsync()
            workScope.launch {
                _events.emit(NotesUiEvent.ShowMessage("Moved to $targetFolderName"))
            }
        }
    }

    fun toggleEditorPin() {
        updateActiveEditor(bumpTimestamp = false) { editor ->
            val nextPinned = !editor.isPinned
            val stillBlankDraft = editor.isNewBlankDraft &&
                editor.title.isBlank() &&
                editor.content.isBlank() &&
                editor.strokes.isEmpty() &&
                !nextPinned
            editor.copy(
                isPinned = nextPinned,
                isNewBlankDraft = stillBlankDraft
            )
        }
    }

    fun togglePinNote(noteId: String) {
        _uiState.update { state ->
            val target = state.allNotes.firstOrNull { it.id == noteId } ?: return@update state
            val toggled = target.copy(isPinned = !target.isPinned)
            val updatedNotes = state.allNotes.map { if (it.id == noteId) toggled else it }
            val updatedEditor = state.activeEditor?.let { ed ->
                if (ed.noteId == noteId) ed.copy(isPinned = toggled.isPinned) else ed
            }
            recomputeDerived(
                state.copy(
                    allNotes = updatedNotes,
                    activeEditor = updatedEditor
                )
            )
        }
        persistCurrentStateAsync()
    }

    fun deleteNote(noteId: String) {
        var deletedNote: NoteItem? = null
        _uiState.update { state ->
            val target = state.allNotes.firstOrNull { it.id == noteId }
            if (target == null) {
                if (state.activeEditor?.noteId == noteId) {
                    debounceJob?.cancel()
                    return@update state.copy(activeEditor = null)
                }
                return@update state
            }
            deletedNote = target
            if (state.activeEditor?.noteId == noteId) {
                debounceJob?.cancel()
            }
            recomputeDerived(
                state.copy(
                    allNotes = state.allNotes.filterNot { it.id == noteId },
                    activeEditor = if (state.activeEditor?.noteId == noteId) null else state.activeEditor,
                    lastDeletedNote = target
                )
            )
        }
        val removed = deletedNote ?: return
        persistCurrentStateAsync()
        _events.tryEmit(
            NotesUiEvent.ShowUndoDelete(
                noteId = removed.id,
                title = removed.title.trim().ifBlank { "Untitled" }
            )
        )
    }

    fun undoDelete() {
        val noteToRestore = _uiState.value.lastDeletedNote ?: return
        _uiState.update { state ->
            val validFolderId = noteToRestore.folderId?.takeIf { id ->
                state.folders.any { it.id == id }
            }
            val restored = noteToRestore.copy(folderId = validFolderId)
            val updatedNotes = if (state.allNotes.any { it.id == restored.id }) {
                state.allNotes.map { if (it.id == restored.id) restored else it }
            } else {
                state.allNotes + restored
            }
            recomputeDerived(
                state.copy(
                    allNotes = updatedNotes,
                    lastDeletedNote = null
                )
            )
        }
        persistCurrentStateAsync()
    }

    fun closeEditor() {
        debounceJob?.cancel()
        val editor = _uiState.value.activeEditor
        if (editor != null && !isUntouchedBlankDraft(editor)) {
            flushEditorSync()
        }
        savedStateHandle.remove<String>("active_note_id")
        _uiState.update { it.copy(activeEditor = null) }
    }

    fun onLifecycleBackground() {
        flushEditorSync()
    }

    fun flushEditorSync() {
        debounceJob?.cancel()
        val editor = _uiState.value.activeEditor ?: return
        if (isUntouchedBlankDraft(editor)) return

        val snapshotToSave = commitEditorIntoUiState(editor)
        runCatching {
            repository.saveSnapshotSync(snapshotToSave)
        }.onSuccess {
            markSavedIfUnchanged(editor)
        }.onFailure {
            _uiState.update { state ->
                val active = state.activeEditor
                if (active != null && active.noteId == editor.noteId) {
                    state.copy(activeEditor = active.copy(saveStatus = SaveStatus.ERROR))
                } else {
                    state
                }
            }
        }
    }

    private fun updateActiveEditor(
        bumpTimestamp: Boolean,
        transform: (EditorState) -> EditorState
    ) {
        var shouldSchedule = false
        _uiState.update { state ->
            val current = state.activeEditor ?: return@update state
            val next = transform(current)
            if (next == current) return@update state
            val untouched = isUntouchedBlankDraft(next)
            val finalEditor = next.copy(
                updatedAt = if (bumpTimestamp && !untouched) clock() else next.updatedAt,
                isDirty = !untouched,
                saveStatus = if (untouched) SaveStatus.SAVED else SaveStatus.SAVING
            )
            shouldSchedule = !untouched
            state.copy(activeEditor = finalEditor)
        }
        if (shouldSchedule) {
            scheduleAutoSave()
        }
    }

    private fun scheduleAutoSave() {
        debounceJob?.cancel()
        debounceJob = workScope.launch {
            if (autoSaveDebounceMs > 0L) {
                delay(autoSaveDebounceMs)
            }
            flushEditorAsync()
        }
    }

    private suspend fun flushEditorAsync() {
        val editor = _uiState.value.activeEditor ?: return
        if (isUntouchedBlankDraft(editor) || !editor.isDirty) return

        val snapshotToSave = commitEditorIntoUiState(editor)
        withContext(NonCancellable + ioDispatcher) {
            runCatching {
                repository.saveSnapshot(snapshotToSave)
            }.onSuccess {
                markSavedIfUnchanged(editor)
            }.onFailure {
                _uiState.update { state ->
                    val active = state.activeEditor
                    if (active != null && active.noteId == editor.noteId) {
                        state.copy(activeEditor = active.copy(saveStatus = SaveStatus.ERROR))
                    } else {
                        state
                    }
                }
            }
        }
    }

    private fun commitEditorIntoUiState(editor: EditorState): NotesStoreSnapshot {
        val noteItem = NoteItem(
            id = editor.noteId,
            title = editor.title,
            content = editor.content,
            folderId = editor.folderId,
            isPinned = editor.isPinned,
            createdAt = editor.createdAt,
            updatedAt = editor.updatedAt,
            strokes = editor.strokes
        )
        var snapshotToSave = NotesStoreSnapshot()
        _uiState.update { state ->
            val exists = state.allNotes.any { it.id == noteItem.id }
            val updatedNotes = if (exists) {
                state.allNotes.map { if (it.id == noteItem.id) noteItem else it }
            } else {
                state.allNotes + noteItem
            }
            val updatedState = recomputeDerived(
                state.copy(
                    allNotes = updatedNotes,
                    activeEditor = state.activeEditor?.let { active ->
                        if (active.noteId == editor.noteId) {
                            active.copy(isNewBlankDraft = false)
                        } else {
                            active
                        }
                    }
                )
            )
            snapshotToSave = NotesStoreSnapshot(
                folders = updatedState.folders,
                notes = updatedState.allNotes,
                viewMode = updatedState.viewMode
            )
            updatedState
        }
        return snapshotToSave
    }

    private fun markSavedIfUnchanged(flushedEditor: EditorState) {
        _uiState.update { state ->
            val current = state.activeEditor ?: return@update state
            if (current.noteId == flushedEditor.noteId &&
                current.title == flushedEditor.title &&
                current.content == flushedEditor.content &&
                current.folderId == flushedEditor.folderId &&
                current.isPinned == flushedEditor.isPinned &&
                current.strokes == flushedEditor.strokes
            ) {
                state.copy(
                    activeEditor = current.copy(
                        isNewBlankDraft = false,
                        isDirty = false,
                        saveStatus = SaveStatus.SAVED
                    )
                )
            } else {
                state
            }
        }
    }

    private fun persistCurrentStateAsync() {
        val state = _uiState.value
        val snapshot = NotesStoreSnapshot(
            folders = state.folders,
            notes = state.allNotes,
            viewMode = state.viewMode
        )
        workScope.launch(NonCancellable + ioDispatcher) {
            runCatching { repository.saveSnapshot(snapshot) }
        }
    }

    private fun isUntouchedBlankDraft(editor: EditorState): Boolean {
        return editor.isNewBlankDraft &&
            editor.title.isBlank() &&
            editor.content.isBlank() &&
            editor.strokes.isEmpty() &&
            !editor.isPinned
    }

    private fun recomputeDerived(state: NotesUiState): NotesUiState {
        val filtered = NotesRepository.filterAndSortNotes(
            notes = state.allNotes,
            folders = state.folders,
            filter = state.folderFilter,
            query = state.searchQuery
        )
        val visibleItems = filtered.map { note ->
            NoteListItem(
                note = note,
                folderName = NotesRepository.folderDisplayName(note.folderId, state.folders),
                checklistSummary = MarkdownParser.summarizeChecklists(note.content),
                snippet = buildSnippet(note.content)
            )
        }

        val counts = mutableMapOf<String, Int>()
        counts[FOLDER_ALL_ID] = state.allNotes.size
        counts[FOLDER_UNFILED_ID] = state.allNotes.count { it.folderId == null }
        for (folder in state.folders) {
            counts[folder.id] = state.allNotes.count { it.folderId == folder.id }
        }

        val hasOtherMatches = state.folderFilter != FolderFilter.All &&
            state.searchQuery.trim().isNotEmpty() &&
            visibleItems.isEmpty() &&
            NotesRepository.filterAndSortNotes(
                notes = state.allNotes,
                folders = state.folders,
                filter = FolderFilter.All,
                query = state.searchQuery
            ).isNotEmpty()

        return state.copy(
            visibleNotes = visibleItems,
            folderCounts = counts,
            hasMatchesInOtherFolders = hasOtherMatches
        )
    }

    private fun buildSnippet(content: String): String {
        val lines = content.lineSequence()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .take(3)
            .toList()
        return lines.joinToString(" ").take(160)
    }

    companion object {
        fun factory(context: Context): ViewModelProvider.Factory {
            val appContext = context.applicationContext
            return object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(modelClass: Class<T>): T {
                    return NotesViewModel(repository = NotesRepository(appContext)) as T
                }
            }
        }
    }
}
