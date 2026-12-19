package com.eli.notes

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.eli.notes.ui.NoteEditorScreen
import com.eli.notes.ui.NotesHomeScreen
import com.eli.notes.ui.theme.NotesTheme
import com.yilai.stuff.core.StuffAppIntents
import kotlinx.coroutines.launch

open class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(com.yilai.stuff.core.profiles.StuffProfileContext.wrap(newBase, "notes"))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(com.yilai.stuff.core.StuffResume.inject(this, savedInstanceState))
        enableEdgeToEdge()
        // A note handed over by the assistant arrives as an intent extra. Only read it on a
        // cold start, otherwise rotating the phone would open a second draft of the same note.
        val assistantDraft = if (savedInstanceState == null) {
            StuffAppIntents.readNoteDraft(intent)
        } else {
            null
        }
        setContent {
            NotesTheme {
                val context = LocalContext.current
                val notesViewModel: NotesViewModel = viewModel(
                    factory = NotesViewModel.factory(context)
                )
                LaunchedEffect(assistantDraft) {
                    assistantDraft?.let { draft ->
                        notesViewModel.startDraftFromAssistant(draft.title, draft.text)
                    }
                }
                NotesApp(viewModel = notesViewModel)
            }
        }
    }
}

@Composable
fun NotesApp(viewModel: NotesViewModel) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val coroutineScope = rememberCoroutineScope()
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner, viewModel) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                viewModel.onLifecycleBackground()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(viewModel, snackbarHostState) {
        viewModel.events.collect { event ->
            when (event) {
                is NotesUiEvent.ShowUndoDelete -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    val result = snackbarHostState.showSnackbar(
                        message = "Deleted \"${event.title}\"",
                        actionLabel = "Undo",
                        duration = SnackbarDuration.Short
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        viewModel.undoDelete()
                    }
                }

                is NotesUiEvent.ShowMessage -> {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(
                        message = event.message,
                        duration = SnackbarDuration.Short
                    )
                }
            }
        }
    }

    val activeEditor = uiState.activeEditor
    if (activeEditor != null) {
        NoteEditorScreen(
            editor = activeEditor,
            folders = uiState.folders,
            snackbarHostState = snackbarHostState,
            onBack = viewModel::closeEditor,
            onTitleChange = viewModel::updateEditorTitle,
            onContentChange = viewModel::updateEditorContent,
            onStrokesChange = viewModel::updateEditorStrokes,
            onToggleChecklist = viewModel::toggleEditorChecklist,
            onModeChange = viewModel::setEditorMode,
            onFolderChange = viewModel::setEditorFolder,
            onTogglePin = viewModel::toggleEditorPin,
            onDeleteNote = { viewModel.deleteNote(activeEditor.noteId) },
            onShowMessage = { msg ->
                coroutineScope.launch {
                    snackbarHostState.currentSnackbarData?.dismiss()
                    snackbarHostState.showSnackbar(msg, duration = SnackbarDuration.Short)
                }
            }
        )
    } else {
        NotesHomeScreen(
            uiState = uiState,
            snackbarHostState = snackbarHostState,
            onSearchQueryChange = viewModel::updateSearchQuery,
            onSelectFolder = viewModel::selectFolder,
            onToggleViewMode = viewModel::toggleViewMode,
            onCreateNote = viewModel::createNewNote,
            onOpenNote = viewModel::openNote,
            onTogglePinNote = viewModel::togglePinNote,
            onDeleteNote = viewModel::deleteNote,
            onMoveNoteToFolder = viewModel::moveNoteToFolder,
            onCreateFolder = viewModel::createFolder,
            onRenameFolder = viewModel::renameFolder,
            onDeleteFolder = viewModel::deleteFolder,
            onClearFolderError = viewModel::clearFolderDialogError
        )
    }
}
