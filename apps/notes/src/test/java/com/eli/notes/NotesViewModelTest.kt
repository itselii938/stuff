package com.eli.notes

import com.eli.notes.data.FolderFilter
import com.eli.notes.data.NotesRepository
import com.eli.notes.data.NotesViewMode
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class NotesViewModelTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var testScope: CoroutineScope
    private lateinit var repository: NotesRepository
    private var now = 1000L

    @Before
    fun setUp() {
        now = 1000L
        testScope = CoroutineScope(SupervisorJob() + Dispatchers.Unconfined)
        repository = NotesRepository(
            notesDir = tempFolder.newFolder("notes"),
            ioDispatcher = Dispatchers.Unconfined,
            clock = { now }
        )
    }

    @After
    fun tearDown() {
        testScope.cancel()
    }

    private fun createVm(): NotesViewModel = NotesViewModel(
        repository = repository,
        ioDispatcher = Dispatchers.Unconfined,
        autoSaveDebounceMs = 0L,
        clock = { now },
        scopeOverride = testScope
    )

    @Test
    fun blankFabDraftCancellation_leavesZeroOrphanNotes() {
        val vm = createVm()
        vm.createNewNote()
        assertNotNull(vm.uiState.value.activeEditor)
        assertTrue(vm.uiState.value.activeEditor!!.isNewBlankDraft)

        // Whitespace-only still treated as blank draft
        vm.updateEditorTitle("   ")
        vm.updateEditorContent("\n  ")
        vm.closeEditor()

        assertNull(vm.uiState.value.activeEditor)
        assertTrue(vm.uiState.value.allNotes.isEmpty())
        assertTrue(repository.loadSync().notes.isEmpty())
    }

    @Test
    fun quickCreateInSelectedFolder_autoSavesAndFlushes() {
        val vm = createVm()
        assertTrue(vm.createFolder("Personal"))
        val folderId = vm.uiState.value.folders.single().id
        vm.selectFolder(FolderFilter.Custom(folderId))

        vm.createNewNote()
        now = 2000L
        vm.updateEditorTitle("Groceries")
        vm.updateEditorContent("- [ ] Apples\n- [x] Bread")
        vm.flushEditorSync()
        vm.closeEditor()

        val saved = vm.uiState.value.allNotes.single()
        assertEquals("Groceries", saved.title)
        assertEquals(folderId, saved.folderId)
        assertEquals(1, vm.uiState.value.visibleNotes.single().checklistSummary.checked)
        assertEquals(2, vm.uiState.value.visibleNotes.single().checklistSummary.total)
        assertEquals(1, repository.loadSync().notes.size)
    }

    @Test
    fun checklistToggleInEditor_updatesContentAndPersists() {
        val vm = createVm()
        vm.createNewNote()
        vm.updateEditorTitle("Checklist")
        vm.updateEditorContent("- [ ] Task 1\n- [ ] Task 2")

        vm.toggleEditorChecklist(0)
        assertEquals("- [x] Task 1\n- [ ] Task 2", vm.uiState.value.activeEditor!!.content)

        vm.closeEditor()
        val persisted = repository.loadSync().notes.single()
        assertEquals("- [x] Task 1\n- [ ] Task 2", persisted.content)
    }

    @Test
    fun pinAndTimestampSorting_andDeleteWithUndo() {
        val vm = createVm()

        now = 100L
        vm.createNewNote()
        vm.updateEditorTitle("Older")
        vm.closeEditor()

        now = 200L
        vm.createNewNote()
        vm.updateEditorTitle("Newer")
        vm.closeEditor()

        assertEquals(listOf("Newer", "Older"), vm.uiState.value.visibleNotes.map { it.note.title })

        val olderId = vm.uiState.value.allNotes.first { it.title == "Older" }.id
        vm.togglePinNote(olderId)
        assertEquals(listOf("Older", "Newer"), vm.uiState.value.visibleNotes.map { it.note.title })

        vm.deleteNote(olderId)
        assertEquals(listOf("Newer"), vm.uiState.value.visibleNotes.map { it.note.title })

        vm.undoDelete()
        assertEquals(listOf("Older", "Newer"), vm.uiState.value.visibleNotes.map { it.note.title })
        assertTrue(vm.uiState.value.allNotes.first { it.id == olderId }.isPinned)
    }

    @Test
    fun foldersCrud_andSearchSpecialCharacters() {
        val vm = createVm()

        assertFalse(vm.createFolder("  "))
        assertNotNull(vm.uiState.value.folderDialogError)

        assertTrue(vm.createFolder("Work"))
        assertNull(vm.uiState.value.folderDialogError)
        assertFalse(vm.createFolder("WORK"))
        assertNotNull(vm.uiState.value.folderDialogError)

        val workId = vm.uiState.value.folders.single().id
        assertTrue(vm.renameFolder(workId, "Office"))
        assertEquals("Office", vm.uiState.value.folders.single().name)

        vm.selectFolder(FolderFilter.Custom(workId))
        vm.createNewNote()
        vm.updateEditorTitle("Regex? [safe] *")
        vm.updateEditorContent("Body (parens) + unicode 笔记")
        vm.closeEditor()

        // Search special chars
        vm.updateSearchQuery("[safe]")
        assertEquals(1, vm.uiState.value.visibleNotes.size)
        vm.updateSearchQuery("笔记")
        assertEquals(1, vm.uiState.value.visibleNotes.size)
        vm.updateSearchQuery("*")
        assertEquals(1, vm.uiState.value.visibleNotes.size)
        vm.updateSearchQuery("")

        // Delete folder moves note to Unfiled and resets active filter to All
        vm.deleteFolder(workId)
        assertTrue(vm.uiState.value.folders.isEmpty())
        assertEquals(FolderFilter.All, vm.uiState.value.folderFilter)
        assertNull(vm.uiState.value.allNotes.single().folderId)
    }

    @Test
    fun toggleViewMode_persistsAcrossReload() {
        val vm = createVm()
        assertEquals(NotesViewMode.LIST, vm.uiState.value.viewMode)
        vm.toggleViewMode()
        assertEquals(NotesViewMode.GRID, vm.uiState.value.viewMode)
        assertEquals(NotesViewMode.GRID, repository.loadSync().viewMode)
    }
}
