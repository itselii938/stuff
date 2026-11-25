package com.eli.notes

import com.eli.notes.data.FolderFilter
import com.eli.notes.data.FolderMutationResult
import com.eli.notes.data.NoteItem
import com.eli.notes.data.NotesExporter
import com.eli.notes.data.NotesRepository
import com.eli.notes.data.NotesViewMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class NotesRepositoryTest {

    @get:Rule
    val tempFolder = TemporaryFolder()

    @Test
    fun atomicSaveAndReload_acrossFreshRepositoryInstance() = runBlocking {
        val notesDir = tempFolder.newFolder("notes")
        var now = 1000L
        val repo1 = NotesRepository(notesDir, ioDispatcher = Dispatchers.Unconfined, clock = { now })

        val folderResult = repo1.createFolder("Work")
        assertTrue(folderResult is FolderMutationResult.Success)
        val folder = (folderResult as FolderMutationResult.Success).folder

        now = 2000L
        val note = NoteItem(
            id = "n1",
            title = "Standup",
            content = "- [ ] Demo\n- [x] Prep",
            folderId = folder.id,
            isPinned = true,
            createdAt = 1500L,
            updatedAt = 2000L
        )
        repo1.upsertNote(note)
        repo1.setViewMode(NotesViewMode.GRID)

        // Fresh instance simulates app restart
        val repo2 = NotesRepository(notesDir, ioDispatcher = Dispatchers.Unconfined, clock = { now })
        val loaded = repo2.load()
        assertEquals(1, loaded.folders.size)
        assertEquals("Work", loaded.folders[0].name)
        assertEquals(1, loaded.notes.size)
        assertEquals(note, loaded.notes[0])
        assertEquals(NotesViewMode.GRID, loaded.viewMode)
    }

    @Test
    fun folderValidation_rejectsBlankReservedAndCaseInsensitiveDuplicates() = runBlocking {
        val notesDir = tempFolder.newFolder("notes")
        val repo = NotesRepository(notesDir, ioDispatcher = Dispatchers.Unconfined)

        assertTrue(repo.createFolder("   ") is FolderMutationResult.Error)
        assertTrue(repo.createFolder("All Notes") is FolderMutationResult.Error)
        assertTrue(repo.createFolder("unfiled") is FolderMutationResult.Error)

        val work = repo.createFolder("Work") as FolderMutationResult.Success
        assertTrue(repo.createFolder("work") is FolderMutationResult.Error)
        assertTrue(repo.createFolder(" WORK ") is FolderMutationResult.Error)

        // Case-only rename on same folder is allowed
        val caseRename = repo.renameFolder(work.folder.id, "work")
        assertTrue(caseRename is FolderMutationResult.Success)
        assertEquals("work", (caseRename as FolderMutationResult.Success).folder.name)
    }

    @Test
    fun deleteFolder_movesNotesToUnfiledWithoutDeletingThem() = runBlocking {
        val notesDir = tempFolder.newFolder("notes")
        val repo = NotesRepository(notesDir, ioDispatcher = Dispatchers.Unconfined)
        val folder = (repo.createFolder("Projects") as FolderMutationResult.Success).folder

        repo.upsertNote(
            NoteItem(
                id = "n1",
                title = "Spec",
                content = "Details",
                folderId = folder.id,
                createdAt = 100L,
                updatedAt = 200L
            )
        )

        assertTrue(repo.deleteFolder(folder.id))
        val snapshot = repo.load()
        assertTrue(snapshot.folders.isEmpty())
        assertEquals(1, snapshot.notes.size)
        assertNull(snapshot.notes[0].folderId)
    }

    @Test
    fun corruptPrimaryStore_quarantinedAndRecoveredFromBackup() = runBlocking {
        val notesDir = tempFolder.newFolder("notes")
        var now = 100L
        val repo1 = NotesRepository(notesDir, ioDispatcher = Dispatchers.Unconfined, clock = { now })

        val note1 = NoteItem(id = "n1", title = "First", content = "One", createdAt = 100L, updatedAt = 100L)
        repo1.upsertNote(note1)
        now = 200L
        val note2 = NoteItem(id = "n2", title = "Second", content = "Two", createdAt = 200L, updatedAt = 200L)
        repo1.upsertNote(note2)

        // Corrupt primary store; .bak still holds valid snapshot (note1)
        File(notesDir, NotesRepository.STORE_FILE_NAME).writeText("{not valid json")
        // Also leave a stale .tmp file
        File(notesDir, "stale.tmp").writeText("partial")

        now = 500L
        val repo2 = NotesRepository(notesDir, ioDispatcher = Dispatchers.Unconfined, clock = { now })
        val recovered = repo2.load()
        assertEquals(1, recovered.notes.size)
        assertEquals("n1", recovered.notes[0].id)
        assertFalse(File(notesDir, "stale.tmp").exists())
        assertTrue(File(notesDir, "notes_store.corrupt.500.json").exists())
    }

    @Test
    fun corruptPrimaryAndNoBackup_recoversToEmptyStoreWithoutCrash() = runBlocking {
        val notesDir = tempFolder.newFolder("notes")
        File(notesDir, NotesRepository.STORE_FILE_NAME).writeText("corrupt")

        val repo = NotesRepository(notesDir, ioDispatcher = Dispatchers.Unconfined)
        val snapshot = repo.load()
        assertTrue(snapshot.notes.isEmpty())
        assertTrue(snapshot.folders.isEmpty())
    }

    @Test
    fun orphanFolderReference_normalizedToUnfiledOnLoad() = runBlocking {
        val notesDir = tempFolder.newFolder("notes")
        File(notesDir, NotesRepository.STORE_FILE_NAME).writeText(
            """{"schemaVersion":1,"folders":[],"notes":[{"id":"n1","title":"Orphan","content":"x","folderId":"missing-folder","isPinned":false,"createdAt":1,"updatedAt":2}],"viewMode":"LIST"}"""
        )

        val repo = NotesRepository(notesDir, ioDispatcher = Dispatchers.Unconfined)
        val snapshot = repo.load()
        assertEquals(1, snapshot.notes.size)
        assertNull(snapshot.notes[0].folderId)
    }

    @Test
    fun filterAndSortNotes_pinnedFirstThenUpdatedAtDesc_literalSpecialCharSearch() {
        val folders = listOf(com.eli.notes.data.NoteFolder("f1", "Alpha+Beta", 10L))
        val notes = listOf(
            NoteItem("a", "Regular old", "plain", null, isPinned = false, createdAt = 1L, updatedAt = 100L),
            NoteItem("b", "Regular new", "contains [ ] and *", "f1", isPinned = false, createdAt = 1L, updatedAt = 300L),
            NoteItem("c", "Pinned older", "question?", null, isPinned = true, createdAt = 1L, updatedAt = 50L),
            NoteItem("d", "Pinned newer", "note (1)", "f1", isPinned = true, createdAt = 1L, updatedAt = 200L)
        )

        val sorted = NotesRepository.filterAndSortNotes(notes, folders, FolderFilter.All, "")
        assertEquals(listOf("d", "c", "b", "a"), sorted.map { it.id })

        val bracketSearch = NotesRepository.filterAndSortNotes(notes, folders, FolderFilter.All, "[ ]")
        assertEquals(listOf("b"), bracketSearch.map { it.id })

        val starSearch = NotesRepository.filterAndSortNotes(notes, folders, FolderFilter.All, "*")
        assertEquals(listOf("b"), starSearch.map { it.id })

        val questionSearch = NotesRepository.filterAndSortNotes(notes, folders, FolderFilter.All, "?")
        assertEquals(listOf("c"), questionSearch.map { it.id })

        val folderNameSearch = NotesRepository.filterAndSortNotes(notes, folders, FolderFilter.All, "alpha+beta")
        assertEquals(listOf("d", "b"), folderNameSearch.map { it.id })

        val unfiledOnly = NotesRepository.filterAndSortNotes(notes, folders, FolderFilter.Unfiled, "   ")
        assertEquals(listOf("c", "a"), unfiledOnly.map { it.id })
    }

    @Test
    fun exportFilenameSanitization_andMarkdownFileWrite() {
        assertEquals("note.md", NotesExporter.sanitizeExportFilename(""))
        assertEquals("note.md", NotesExporter.sanitizeExportFilename("..."))
        assertEquals("a_b_c.md", NotesExporter.sanitizeExportFilename("a/b:c*?"))
        assertEquals("readme.md", NotesExporter.sanitizeExportFilename("readme.md"))
        assertEquals("My_Note.md", NotesExporter.sanitizeExportFilename("  My Note  "))
        assertTrue(NotesExporter.sanitizeExportFilename("x".repeat(100)).length <= 67)

        val cacheDir = tempFolder.newFolder("cache")
        val note = NoteItem(
            id = "n1",
            title = "Meeting: Q1/Plan",
            content = "- [ ] Action item",
            createdAt = 1L,
            updatedAt = 2L
        )
        val exported = NotesExporter.writeExportFile(cacheDir, note)
        assertTrue(exported.exists())
        assertEquals("Meeting_Q1_Plan.md", exported.name)
        assertNotNull(exported.parentFile)
        assertEquals("exports", exported.parentFile!!.name)
        val content = exported.readText()
        assertTrue(content.startsWith("# Meeting: Q1/Plan"))
        assertTrue(content.contains("- [ ] Action item"))
    }
}
