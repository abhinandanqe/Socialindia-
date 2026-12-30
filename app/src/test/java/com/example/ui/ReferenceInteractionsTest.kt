package com.example.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import com.example.ui.chat.MessageSelection
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class ReferenceInteractionsTest {
    @Test fun emojiReplacesOnlySelectionAndCanRepeat() {
        val text = TextFieldValue("अ foo ब", TextRange(5, 2))
        val result = insertReaction(insertReaction(text, "❤️"), "🔥")
        assertEquals("अ ❤️🔥 ब", result.text)
        assertEquals(TextRange("अ ❤️🔥".length), result.selection)
    }

    @Test fun quickSendCancelsInGapsAndOutside() {
        val viewport = Rect(20f, 10f, 140f, 80f)
        val items = listOf(Rect(24f, 15f, 74f, 72f), Rect(85f, 15f, 145f, 72f))
        fun hit(x: Float, y: Float) = shareHit(Offset(x,y), viewport, items)
        assertEquals(0, hit(35f, 20f))
        assertEquals(1, hit(90f, 20f))
        assertEquals(-1, hit(75f, 25f))
        assertEquals(-1, hit(90f, 85f))
        assertEquals(-1, hit(141f, 20f))
    }

    @Test fun accessChangesInvalidatePreview() {
        val public = mapOf("visibility" to "PUBLIC", "userId" to "creator")
        assertTrue(publicShareAllowed(public, 1))
        assertFalse(publicShareAllowed(null, 1))
        for (key in listOf("isTrialReel", "isExclusive", "isDeleted", "isSubscribersOnly", "isArchived"))
            assertFalse(publicShareAllowed(public + (key to true), 1))
        assertFalse(publicShareAllowed(public + ("visibility" to "FOLLOWERS_ONLY"), 1))
    }

    @Test fun failureRetainsSelectionAndUndoUsesOnlyNewlyHiddenIds() = runBlocking {
        val s = MessageSelection()
        s.toggle("a")
        s.toggle("b")
        s.commit { _, _ -> error("Disconnected") }
        assertTrue(s.failed)
        assertEquals(setOf("a","b"), s.ids)
        s.commit { _, hide -> assertTrue(hide); setOf("b") }
        assertFalse(s.selecting)
        s.commit { ids, hide -> assertFalse(hide); assertEquals(setOf("b"),ids); ids }
        assertTrue(s.undo.isEmpty())
    }
}
