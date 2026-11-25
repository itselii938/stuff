package com.eli.notes.data

import android.content.Context
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID

class NotesRepository(
    private val notesDir: File,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis
) {
    constructor(context: Context) : this(
        notesDir = File(context.applicationContext.filesDir, "notes")
    )

    private val mutex = Mutex()
    private val _state = MutableStateFlow(NotesStoreSnapshot())
    val state: StateFlow<NotesStoreSnapshot> = _state.asStateFlow()

    private val json = Json {
        prettyPrint = false
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    private val storeFile: File get() = File(notesDir, STORE_FILE_NAME)
    private val backupFile: File get() = File(notesDir, BACKUP_FILE_NAME)
    private val tempStoreFile: File get() = File(notesDir, "$STORE_FILE_NAME.tmp")
    private val tempBackupFile: File get() = File(notesDir, "$BACKUP_FILE_NAME.tmp")

    suspend fun load(): NotesStoreSnapshot = withContext(NonCancellable + ioDispatcher) {
        mutex.withLock {
            loadLocked()
        }
    }

    fun loadSync(): NotesStoreSnapshot = runBlocking(NonCancellable) {
        mutex.withLock {
            loadLocked()
        }
    }

    suspend fun saveSnapshot(snapshot: NotesStoreSnapshot): NotesStoreSnapshot =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                val normalized = normalize(snapshot).snapshot
                persistLocked(normalized)
                _state.value = normalized
                normalized
            }
        }

    fun saveSnapshotSync(snapshot: NotesStoreSnapshot): NotesStoreSnapshot =
        runBlocking(NonCancellable) {
            mutex.withLock {
                val normalized = normalize(snapshot).snapshot
                persistLocked(normalized)
                _state.value = normalized
                normalized
            }
        }

    suspend fun createFolder(rawName: String): FolderMutationResult =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                val current = ensureLoadedLocked()
                val trimmed = rawName.trim()
                val validationError = validateFolderName(trimmed, current.folders, excludeId = null)
                if (validationError != null) {
                    return@withLock FolderMutationResult.Error(validationError)
                }
                val newFolder = NoteFolder(
                    id = UUID.randomUUID().toString(),
                    name = trimmed,
                    createdAt = clock()
                )
                val updated = current.copy(folders = current.folders + newFolder)
                persistLocked(updated)
                _state.value = updated
                FolderMutationResult.Success(newFolder)
            }
        }

    suspend fun renameFolder(folderId: String, rawName: String): FolderMutationResult =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                val current = ensureLoadedLocked()
                val target = current.folders.firstOrNull { it.id == folderId }
                    ?: return@withLock FolderMutationResult.Error("Folder not found")
                val trimmed = rawName.trim()
                val validationError = validateFolderName(trimmed, current.folders, excludeId = folderId)
                if (validationError != null) {
                    return@withLock FolderMutationResult.Error(validationError)
                }
                val renamed = target.copy(name = trimmed)
                val updated = current.copy(
                    folders = current.folders.map { if (it.id == folderId) renamed else it }
                )
                persistLocked(updated)
                _state.value = updated
                FolderMutationResult.Success(renamed)
            }
        }

    suspend fun deleteFolder(folderId: String): Boolean =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                val current = ensureLoadedLocked()
                if (current.folders.none { it.id == folderId }) {
                    return@withLock false
                }
                val updated = current.copy(
                    folders = current.folders.filterNot { it.id == folderId },
                    notes = current.notes.map { note ->
                        if (note.folderId == folderId) note.copy(folderId = null) else note
                    }
                )
                persistLocked(updated)
                _state.value = updated
                true
            }
        }

    suspend fun upsertNote(note: NoteItem): NoteItem =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                val current = ensureLoadedLocked()
                val validFolderId = note.folderId?.takeIf { id ->
                    current.folders.any { it.id == id }
                }
                val sanitizedNote = note.copy(folderId = validFolderId)
                val exists = current.notes.any { it.id == sanitizedNote.id }
                val updatedNotes = if (exists) {
                    current.notes.map { if (it.id == sanitizedNote.id) sanitizedNote else it }
                } else {
                    current.notes + sanitizedNote
                }
                val updated = current.copy(notes = updatedNotes)
                persistLocked(updated)
                _state.value = updated
                sanitizedNote
            }
        }

    suspend fun deleteNote(noteId: String): NoteItem? =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                val current = ensureLoadedLocked()
                val target = current.notes.firstOrNull { it.id == noteId } ?: return@withLock null
                val updated = current.copy(notes = current.notes.filterNot { it.id == noteId })
                persistLocked(updated)
                _state.value = updated
                target
            }
        }

    suspend fun restoreNote(note: NoteItem): NoteItem = upsertNote(note)

    suspend fun togglePin(noteId: String): NoteItem? =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                val current = ensureLoadedLocked()
                val target = current.notes.firstOrNull { it.id == noteId } ?: return@withLock null
                val toggled = target.copy(isPinned = !target.isPinned)
                val updated = current.copy(
                    notes = current.notes.map { if (it.id == noteId) toggled else it }
                )
                persistLocked(updated)
                _state.value = updated
                toggled
            }
        }

    suspend fun moveNoteToFolder(noteId: String, folderId: String?): NoteItem? =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                val current = ensureLoadedLocked()
                val target = current.notes.firstOrNull { it.id == noteId } ?: return@withLock null
                val resolvedFolderId = folderId?.takeIf { id ->
                    current.folders.any { it.id == id }
                }
                val moved = target.copy(folderId = resolvedFolderId, updatedAt = clock())
                val updated = current.copy(
                    notes = current.notes.map { if (it.id == noteId) moved else it }
                )
                persistLocked(updated)
                _state.value = updated
                moved
            }
        }

    suspend fun setViewMode(viewMode: NotesViewMode) =
        withContext(NonCancellable + ioDispatcher) {
            mutex.withLock {
                val current = ensureLoadedLocked()
                if (current.viewMode == viewMode) return@withLock
                val updated = current.copy(viewMode = viewMode)
                persistLocked(updated)
                _state.value = updated
            }
        }

    private fun ensureLoadedLocked(): NotesStoreSnapshot {
        return if (storeFile.exists() || backupFile.exists()) {
            loadLocked()
        } else {
            _state.value
        }
    }

    private fun loadLocked(): NotesStoreSnapshot {
        notesDir.mkdirs()
        cleanupStaleTempFiles()

        val rawSnapshot: NotesStoreSnapshot = decodeFileOrNull(storeFile)
            ?: run {
                quarantineCorruptStore()
                decodeFileOrNull(backupFile) ?: NotesStoreSnapshot()
            }

        val normalized = normalize(rawSnapshot)
        if (normalized.wasRepaired && (storeFile.exists() || backupFile.exists())) {
            persistLocked(normalized.snapshot)
        }
        _state.value = normalized.snapshot
        return normalized.snapshot
    }

    private fun cleanupStaleTempFiles() {
        val stale = notesDir.listFiles { file ->
            file.isFile && file.name.endsWith(".tmp")
        } ?: return
        stale.forEach { file ->
            runCatching { file.delete() }
        }
    }

    private fun decodeFileOrNull(file: File): NotesStoreSnapshot? {
        if (!file.exists() || !file.isFile || file.length() == 0L) return null
        return try {
            val content = file.readText(Charsets.UTF_8)
            if (content.isBlank()) null else json.decodeFromString<NotesStoreSnapshot>(content)
        } catch (_: SerializationException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        } catch (_: IOException) {
            null
        }
    }

    private fun quarantineCorruptStore() {
        if (!storeFile.exists()) return
        val quarantine = File(notesDir, "notes_store.corrupt.${clock()}.json")
        runCatching {
            if (!storeFile.renameTo(quarantine)) {
                storeFile.delete()
            }
        }
    }

    private fun persistLocked(snapshot: NotesStoreSnapshot) {
        notesDir.mkdirs()

        // Preserve last known-good primary store in .bak before overwriting
        if (storeFile.exists() && storeFile.length() > 0L) {
            val existingValid = decodeFileOrNull(storeFile)
            if (existingValid != null) {
                val existingBytes = runCatching { storeFile.readBytes() }.getOrNull()
                if (existingBytes != null && existingBytes.isNotEmpty()) {
                    writeAtomicBytes(existingBytes, tempBackupFile, backupFile)
                }
            }
        }

        val payload = json.encodeToString(NotesStoreSnapshot.serializer(), snapshot)
            .toByteArray(Charsets.UTF_8)
        writeAtomicBytes(payload, tempStoreFile, storeFile)
    }

    private fun writeAtomicBytes(bytes: ByteArray, tmpFile: File, targetFile: File) {
        FileOutputStream(tmpFile).use { fos ->
            fos.write(bytes)
            fos.flush()
            fos.fd.sync()
        }
        try {
            Files.move(
                tmpFile.toPath(),
                targetFile.toPath(),
                StandardCopyOption.REPLACE_EXISTING,
                StandardCopyOption.ATOMIC_MOVE
            )
        } catch (_: AtomicMoveNotSupportedException) {
            try {
                Files.move(
                    tmpFile.toPath(),
                    targetFile.toPath(),
                    StandardCopyOption.REPLACE_EXISTING
                )
            } catch (_: IOException) {
                if (targetFile.exists()) targetFile.delete()
                if (!tmpFile.renameTo(targetFile)) {
                    throw IOException("Failed to move ${tmpFile.name} to ${targetFile.name}")
                }
            }
        }
    }

    private data class NormalizationResult(
        val snapshot: NotesStoreSnapshot,
        val wasRepaired: Boolean
    )

    private fun normalize(snapshot: NotesStoreSnapshot): NormalizationResult {
        var repaired = false
        val seenFolderIds = mutableSetOf<String>()
        val seenFolderNames = mutableSetOf<String>()
        val cleanFolders = mutableListOf<NoteFolder>()

        for (folder in snapshot.folders) {
            val trimmedName = folder.name.trim()
            val normalizedKey = trimmedName.lowercase()
            if (folder.id.isBlank() ||
                trimmedName.isEmpty() ||
                isReservedFolderName(trimmedName) ||
                !seenFolderIds.add(folder.id) ||
                !seenFolderNames.add(normalizedKey)
            ) {
                repaired = true
                continue
            }
            if (trimmedName != folder.name) {
                repaired = true
                cleanFolders.add(folder.copy(name = trimmedName))
            } else {
                cleanFolders.add(folder)
            }
        }

        val validFolderIds = cleanFolders.mapTo(mutableSetOf()) { it.id }
        val seenNoteIds = mutableSetOf<String>()
        val cleanNotes = mutableListOf<NoteItem>()

        for (note in snapshot.notes) {
            if (note.id.isBlank() || !seenNoteIds.add(note.id)) {
                repaired = true
                continue
            }
            val fixedFolderId = if (note.folderId != null && note.folderId !in validFolderIds) {
                repaired = true
                null
            } else {
                note.folderId
            }
            cleanNotes.add(if (fixedFolderId != note.folderId) note.copy(folderId = fixedFolderId) else note)
        }

        return NormalizationResult(
            snapshot = snapshot.copy(folders = cleanFolders, notes = cleanNotes),
            wasRepaired = repaired
        )
    }

    companion object {
        const val STORE_FILE_NAME = "notes_store.json"
        const val BACKUP_FILE_NAME = "notes_store.json.bak"

        val NOTE_COMPARATOR: Comparator<NoteItem> = compareByDescending<NoteItem> { it.isPinned }
            .thenByDescending { it.updatedAt }
            .thenBy { it.id }

        fun isReservedFolderName(name: String): Boolean {
            val trimmed = name.trim()
            return trimmed.equals(FOLDER_ALL_NAME, ignoreCase = true) ||
                trimmed.equals(FOLDER_UNFILED_NAME, ignoreCase = true)
        }

        fun validateFolderName(
            trimmedName: String,
            existingFolders: List<NoteFolder>,
            excludeId: String?
        ): String? {
            if (trimmedName.isEmpty()) {
                return "Folder name cannot be empty"
            }
            if (isReservedFolderName(trimmedName)) {
                return "\"$trimmedName\" is a reserved folder name"
            }
            val duplicate = existingFolders.any { folder ->
                folder.id != excludeId && folder.name.trim().equals(trimmedName, ignoreCase = true)
            }
            if (duplicate) {
                return "A folder named \"$trimmedName\" already exists"
            }
            return null
        }

        fun folderDisplayName(folderId: String?, folders: List<NoteFolder>): String {
            if (folderId == null) return FOLDER_UNFILED_NAME
            return folders.firstOrNull { it.id == folderId }?.name ?: FOLDER_UNFILED_NAME
        }

        fun filterAndSortNotes(
            notes: List<NoteItem>,
            folders: List<NoteFolder>,
            filter: FolderFilter,
            query: String
        ): List<NoteItem> {
            val folderFiltered = when (filter) {
                FolderFilter.All -> notes
                FolderFilter.Unfiled -> notes.filter { it.folderId == null }
                is FolderFilter.Custom -> notes.filter { it.folderId == filter.folderId }
            }
            val q = query.trim()
            val searched = if (q.isEmpty()) {
                folderFiltered
            } else {
                val folderNamesById = folders.associate { it.id to it.name }
                folderFiltered.filter { note ->
                    val folderName = note.folderId?.let { folderNamesById[it] } ?: FOLDER_UNFILED_NAME
                    note.title.contains(q, ignoreCase = true) ||
                        note.content.contains(q, ignoreCase = true) ||
                        folderName.contains(q, ignoreCase = true)
                }
            }
            return searched.sortedWith(NOTE_COMPARATOR)
        }
    }
}
