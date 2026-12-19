package com.eli.notes

import com.eli.notes.data.DrawingStroke
import com.eli.notes.data.DrawingTool
import com.eli.notes.data.NoteItem
import com.eli.notes.data.NotesStoreSnapshot
import com.eli.notes.data.StrokePoint
import com.eli.notes.domain.DrawingLogic
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotesDrawingTest {

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Test
    fun legacySnapshotWithoutStrokes_decodesCleanly() {
        val v1Json = """
            {
              "schemaVersion": 1,
              "folders": [],
              "notes": [
                {
                  "id": "n1",
                  "title": "Old Note",
                  "content": "Hello",
                  "createdAt": 1000,
                  "updatedAt": 2000
                }
              ]
            }
        """.trimIndent()
        val decoded = json.decodeFromString<NotesStoreSnapshot>(v1Json)
        assertEquals(1, decoded.notes.size)
        assertTrue(decoded.notes.first().strokes.isEmpty())
    }

    @Test
    fun noteWithStrokes_roundTripsSerialization() {
        val stroke = DrawingStroke(
            id = "s1",
            tool = DrawingTool.HIGHLIGHTER,
            colorArgb = 0xFF1A3FAE,
            widthDp = 12f,
            points = listOf(StrokePoint(0.1f, 24f), StrokePoint(0.8f, 36f))
        )
        val note = NoteItem(
            id = "n2",
            title = "Sketch",
            content = "",
            createdAt = 10L,
            updatedAt = 20L,
            strokes = listOf(stroke)
        )
        val encoded = json.encodeToString(note)
        val decoded = json.decodeFromString<NoteItem>(encoded)
        assertEquals(listOf(stroke), decoded.strokes)
    }

    @Test
    fun eraserHitTest_removesHitStrokeOnlyAndSupportsUndoRedoClear() {
        val s1 = DrawingStroke(
            id = "s1",
            tool = DrawingTool.PEN,
            colorArgb = 0xFF17181A,
            widthDp = 4f,
            points = listOf(StrokePoint(0.1f, 50f), StrokePoint(0.9f, 50f))
        )
        val s2 = DrawingStroke(
            id = "s2",
            tool = DrawingTool.PEN,
            colorArgb = 0xFF1A3FAE,
            widthDp = 4f,
            points = listOf(StrokePoint(0.2f, 200f), StrokePoint(0.8f, 200f))
        )

        var state = DrawingLogic.StrokeHistoryState()
        state = DrawingLogic.pushSnapshot(state, listOf(s1))
        state = DrawingLogic.pushSnapshot(state, listOf(s1, s2))
        assertEquals(2, state.strokes.size)
        assertTrue(state.canUndo)
        assertFalse(state.canRedo)

        // Erase near s1 at x=50% of 300dp (150dp), y=55dp -> removes s1, keeps s2
        val afterErase = DrawingLogic.eraseStrokesAt(
            strokes = state.strokes,
            xDp = 150f,
            yDp = 55f,
            canvasWidthDp = 300f,
            eraserRadiusDp = 16f
        )
        assertEquals(listOf(s2), afterErase)

        state = DrawingLogic.pushSnapshot(state, afterErase)
        assertEquals(1, state.strokes.size)

        // Undo restores s1 + s2
        state = DrawingLogic.undo(state)
        assertEquals(2, state.strokes.size)
        assertTrue(state.canRedo)

        // Redo re-applies erase
        state = DrawingLogic.redo(state)
        assertEquals(1, state.strokes.size)

        // Clear empties and can be undone
        state = DrawingLogic.clear(state)
        assertTrue(state.strokes.isEmpty())
        state = DrawingLogic.undo(state)
        assertEquals(1, state.strokes.size)
    }
}
