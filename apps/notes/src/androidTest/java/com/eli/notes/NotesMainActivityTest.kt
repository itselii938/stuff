package com.eli.notes

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

@RunWith(AndroidJUnit4::class)
class NotesMainActivityTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    @Before
    fun clearNotesDir() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.filesDir, "notes").deleteRecursively()
    }

    @Test
    fun mainActivity_autoSavesOnBackgroundAndPersistsAcrossRestart() {
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            composeRule.onNodeWithTag("notes_create_fab").performClick()
            composeRule.onNodeWithTag("editor_title_input").performTextInput("Persisted Note")
            composeRule.onNodeWithTag("editor_content_input").performTextInput("- [ ] Survives restart")

            // Trigger lifecycle background flush (ON_PAUSE / ON_STOP) before closing
            scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        }

        ActivityScenario.launch(MainActivity::class.java).use {
            composeRule.waitUntil(timeoutMillis = 5_000L) {
                composeRule.onAllNodesWithText("Persisted Note").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Persisted Note").assertIsDisplayed()
        }
    }
}
