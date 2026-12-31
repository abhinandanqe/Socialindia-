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

    @Test fun timelineTracksTrimSpeedAndClipBoundary() {
        val clips = listOf(
            com.example.ui.editor.EditorClip(uriString="first", durationMs=8000, trimEndFraction=.5f, speed=2f),
            com.example.ui.editor.EditorClip(uriString="second", durationMs=6000)
        )
        assertEquals(1 to 0f, com.example.ui.editor.timelineSeek(clips,.25f))
        assertEquals(1 to 1f, com.example.ui.editor.timelineSeek(clips,1f))
        assertEquals(0 to 0f, com.example.ui.editor.timelineSeek(clips,-1f))
        assertEquals(5000L, com.example.ui.editor.timelinePosition(clips,1,.5f))
    }

    @Test fun qrOnlyAcceptsExplicitInternalProfiles() {
        assertEquals("viewer",com.example.ui.chat.safeProfileQr("socialindia://profile/viewer"))
        for (invalid in listOf("https://example.org", "intent://test", "socialindia://profile/a/b",
            "socialindia://profile/..","socialindia://profile/u?next=x"))
            assertNull(com.example.ui.chat.safeProfileQr(invalid))
    }

    @Test fun boomerangDoesNotDuplicateTurnaroundFrames() {
        assertEquals(listOf(0,1,2,3,2,1),com.example.ui.chat.loopOrder(4))
    }

    @Test fun mapRejectsInvalidLocationsAndReducesPrecision() {
        assertNull(mapCell(Double.NaN, 0.0))
        assertNull(mapCell(0.0, -181.0))
        assertEquals(500 to -800, mapCell(10.0047, -16.0031))
        val html = buildWorldMapHtml(false)
        assertFalse(html.contains("unpkg.com"))
        assertFalse(html.contains("jsdelivr.net"))
    }

    @Test fun menuSelectionCanStartEmptyAndCannotSubmitUntilChosen() = runBlocking {
        val state = MessageSelection()
        state.begin()
        assertTrue(state.selecting)
        state.commit { _,_ -> error("Empty selection") }
        assertFalse(state.failed)
        state.toggle("one")
        state.toggle("one")
        assertTrue(state.selecting)
        state.toggle("two")
        state.commit { ids,hide -> assertTrue(hide); ids }
        assertFalse(state.selecting)
        assertEquals(setOf("two"),state.undo)
        state.begin()
        assertTrue(state.undo.isEmpty())
        state.reset()
        assertFalse(state.selecting)
    }

    @Test fun queuedUploadCannotBeAdoptedByAnotherAccount() {
        for (owner in listOf("", "anonymous_user","null"," ","u1")) {
            assertFalse(com.example.worker.ownsQueuedMedia(owner,"u2"))
            assertFalse(com.example.worker.ownsQueuedMedia(owner,null))
        }
        assertTrue(com.example.worker.ownsQueuedMedia("u1","u1"))
        assertFalse(com.example.worker.ownsQueuedMedia("anonymous_user","anonymous_user"))
    }

    @Test fun restartKeepsExistingPublicationOrUsesStableUploadId() {
        repeat(3) {
            assertEquals("post-a",com.example.worker.publicationId("post-a","queue-a"))
            assertEquals("queue-b",com.example.worker.publicationId("","queue-b"))
        }
        assertTrue(runCatching { com.example.worker.publicationId("foreign/path","queue") }.isFailure)
    }
}
