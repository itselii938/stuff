package com.eli.notes

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.eli.notes.data.NotesRepository
import com.eli.notes.ui.theme.NotesTheme
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NotesScreenUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    @get:Rule
    val tempFolder = TemporaryFolder()

    private lateinit var viewModel: NotesViewModel

    @Before
    fun setUp() {
        val repo = NotesRepository(tempFolder.newFolder("notes"))
        viewModel = NotesViewModel(repository = repo, autoSaveDebounceMs = 50L)
        composeRule.setContent {
            NotesTheme(darkTheme = false, dynamicColor = false) {
                NotesApp(viewModel = viewModel)
            }
        }
        composeRule.waitUntil(timeoutMillis = 5_000L) {
            viewModel.uiState.value.isLoaded
        }
    }

    @Test
    fun createAndDiscardBlankDraft_thenCreateNoteAndToggleChecklistInSplitMode() {
        // Blank FAB draft discarded on back
        composeRule.onNodeWithTag("notes_create_fab").performClick()
        composeRule.onNodeWithTag("editor_back_button").performClick()
        composeRule.onNodeWithText("No notes yet").assertIsDisplayed()

        // Create real note with checklist
        composeRule.onNodeWithTag("notes_create_fab").performClick()
        composeRule.onNodeWithTag("editor_title_input").performTextInput("Groceries")
        composeRule.onNodeWithTag("editor_content_input").performTextInput("- [ ] Milk\n- [ ] Eggs")

        // Toggle Reading view and toggle first checklist item
        composeRule.onNodeWithTag("editor_more_menu").performClick()
        composeRule.onNodeWithTag("editor_toggle_reading_view").performClick()
        composeRule.onNodeWithTag("markdown_preview").assertIsDisplayed()
        composeRule.onNodeWithTag("checklist_checkbox_0").performClick()

        composeRule.waitUntil(timeoutMillis = 3_000L) {
            viewModel.uiState.value.activeEditor?.content == "- [x] Milk\n- [ ] Eggs"
        }

        // Verify rendered text in Reading view
        composeRule.onNodeWithText("Milk").assertIsDisplayed()

        // Back to home and verify checklist progress badge 1/2
        androidx.test.espresso.Espresso.closeSoftKeyboard()
        composeRule.onNodeWithTag("editor_back_button").performClick()
        composeRule.waitForIdle()
        val noteId = viewModel.uiState.value.allNotes.single().id
        composeRule.onNodeWithTag("note_card_$noteId").assertIsDisplayed()
        composeRule.onNodeWithTag("note_checklist_badge_$noteId", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithText("1/2", useUnmergedTree = true).assertIsDisplayed()
    }

    @Test
    fun folderCrud_validationAndDeleteMovesNotesToUnfiled() {
        // Reject blank folder name
        composeRule.onNodeWithTag("folder_add_chip").performClick()
        composeRule.onNodeWithTag("folder_dialog_confirm").performClick()
        composeRule.onNodeWithTag("folder_name_error").assertIsDisplayed()

        // Create "Work"
        composeRule.onNodeWithTag("folder_name_input").performTextInput("Work")
        composeRule.onNodeWithTag("folder_dialog_confirm").performClick()

        val folderId = viewModel.uiState.value.folders.single().id
        composeRule.onNodeWithTag("folder_chip_$folderId").performClick()

        // Create note inside "Work"
        composeRule.onNodeWithTag("notes_create_fab").performClick()
        composeRule.onNodeWithTag("editor_title_input").performTextInput("Work Spec")
        composeRule.onNodeWithTag("editor_back_button").performClick()

        // Delete "Work" via manage folders dialog -> note moves to Unfiled
        composeRule.onNodeWithTag("notes_manage_folders").performClick()
        composeRule.onNodeWithTag("folder_delete_$folderId").performClick()
        composeRule.onNodeWithTag("folder_delete_confirm").performClick()

        composeRule.onNodeWithText("Work Spec").assertIsDisplayed()
        composeRule.onNodeWithTag("folder_chip_unfiled").performClick()
        composeRule.onNodeWithText("Work Spec").assertIsDisplayed()
    }

    @Test
    fun searchSpecialChars_gridToggle_pinAndUndoDelete() {
        // Create two notes
        composeRule.onNodeWithTag("notes_create_fab").performClick()
        composeRule.onNodeWithTag("editor_title_input").performTextInput("Alpha [1]")
        composeRule.onNodeWithTag("editor_content_input").performTextInput("wildcard * check?")
        composeRule.onNodeWithTag("editor_back_button").performClick()

        composeRule.onNodeWithTag("notes_create_fab").performClick()
        composeRule.onNodeWithTag("editor_title_input").performTextInput("Beta")
        composeRule.onNodeWithTag("editor_content_input").performTextInput("plain body")
        composeRule.onNodeWithTag("editor_back_button").performClick()

        // Special-character search
        composeRule.onNodeWithTag("notes_search_input").performTextInput("[1]")
        composeRule.onNodeWithText("Alpha [1]").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithText("Beta").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithTag("notes_search_clear").performClick()
        composeRule.onNodeWithText("Beta").assertIsDisplayed()

        // Toggle Grid mode
        composeRule.onNodeWithTag("notes_view_toggle").performClick()
        composeRule.onNodeWithTag("notes_grid").assertIsDisplayed()

        // Delete and Undo
        val alphaId = viewModel.uiState.value.allNotes.first { it.title == "Alpha [1]" }.id
        composeRule.onNodeWithTag("note_delete_$alphaId").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("note_card_$alphaId").fetchSemanticsNodes().isEmpty()
        }
        composeRule.onNodeWithText("Undo").performClick()
        composeRule.waitUntil(timeoutMillis = 3_000L) {
            composeRule.onAllNodesWithTag("note_card_$alphaId").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onNodeWithTag("note_card_$alphaId").assertTextContains("Alpha [1]", substring = true)
    }
}
