package com.eli.notes.data

import kotlinx.serialization.Serializable

const val FOLDER_ALL_ID = "__all__"
const val FOLDER_UNFILED_ID = "__unfiled__"
const val FOLDER_ALL_NAME = "All Notes"
const val FOLDER_UNFILED_NAME = "Unfiled"

@Serializable
data class NoteFolder(
    val id: String,
    val name: String,
    val createdAt: Long
)

@Serializable
enum class DrawingTool { PEN, HIGHLIGHTER }

@Serializable
data class StrokePoint(
    val x: Float,
    val y: Float
)

@Serializable
data class DrawingStroke(
    val id: String,
    val tool: DrawingTool = DrawingTool.PEN,
    val colorArgb: Long = 0xFF17181A,
    val widthDp: Float = 4f,
    val points: List<StrokePoint> = emptyList()
)

@Serializable
data class NoteItem(
    val id: String,
    val title: String = "",
    val content: String = "",
    val folderId: String? = null, // null == Unfiled
    val isPinned: Boolean = false,
    val createdAt: Long,
    val updatedAt: Long,
    val strokes: List<DrawingStroke> = emptyList()
)

@Serializable
enum class NotesViewMode { LIST, GRID }

enum class EditorMode { EDIT, PREVIEW, SPLIT }

sealed interface FolderFilter {
    data object All : FolderFilter
    data object Unfiled : FolderFilter
    data class Custom(val folderId: String) : FolderFilter
}

@Serializable
data class NotesStoreSnapshot(
    val schemaVersion: Int = 1,
    val folders: List<NoteFolder> = emptyList(),
    val notes: List<NoteItem> = emptyList(),
    val viewMode: NotesViewMode = NotesViewMode.LIST
)

sealed interface FolderMutationResult {
    data class Success(val folder: NoteFolder) : FolderMutationResult
    data class Error(val message: String) : FolderMutationResult
}
