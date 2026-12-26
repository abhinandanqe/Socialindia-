package com.example

import androidx.media3.common.Player
import com.example.audio.httpsSong
import com.example.audio.requestedPlayback
import com.example.model.UserNote
import com.example.repository.noteAcceptsReaction
import com.example.ui.shouldOfferSwipe
import com.example.ui.toggleNoteReaction
import org.junit.Assert.*
import org.junit.Test

class Social170Test {
    private val note = UserNote(userId = "owner", expiresAt = 120L)

    @Test fun likeAndUnlike() {
        assertEquals("❤️", toggleNoteReaction("", "❤️"))
        assertEquals("", toggleNoteReaction("❤️", "❤️"))
        assertEquals("❤️", toggleNoteReaction("🔥", "❤️"))
    }

    @Test fun reactionRequiresSameLiveNote() {
        assertTrue(noteAcceptsReaction(note, "owner", 120, "active", 119))
        assertFalse(noteAcceptsReaction(note, "owner", 121, "active", 119))
        assertFalse(noteAcceptsReaction(note, "other", 120, "active", 119))
    }

    @Test fun expiredOrRemovedNoteRejected() {
        assertFalse(noteAcceptsReaction(note, "owner", 120, "active", 120))
        assertFalse(noteAcceptsReaction(note, "owner", 120, "deleted", 119))
        assertFalse(noteAcceptsReaction(note, null, null, null, 100))
    }

    @Test fun hintRequiresAnotherPage() {
        assertFalse(shouldOfferSwipe("viewer", false, 0, 1))
        assertTrue(shouldOfferSwipe("viewer", false, 0, 2))
        assertFalse(shouldOfferSwipe("viewer", false, 1, 2))
    }

    @Test fun hintRequiresUnseenAndSignedIn() {
        assertFalse(shouldOfferSwipe("viewer", true, 0, 2))
        assertFalse(shouldOfferSwipe("", false, 0, 2))
        assertFalse(shouldOfferSwipe("anonymous_user", false, 0, 2))
    }

    @Test fun playbackSourceRequiresHttps() {
        assertEquals("https://example.org/a?b=2", httpsSong(" https://example.org/a?b=2 "))
        for (source in listOf("file:///audio", "content://abc", "http://example.org",
            "https://user@example.org/", "https:/nohost", "", "://")) assertNull(httpsSong(source))
    }

    @Test fun pauseIsAvailableDuringBuffering() {
        assertTrue(requestedPlayback(true, Player.STATE_BUFFERING, false))
        assertTrue(requestedPlayback(true, Player.STATE_READY, false))
        assertFalse(requestedPlayback(false, Player.STATE_READY, false))
    }

    @Test fun replayAfterFailureOrEnd() {
        assertFalse(requestedPlayback(true, Player.STATE_READY, true))
        assertFalse(requestedPlayback(true, Player.STATE_ENDED, false))
        assertFalse(requestedPlayback(true, Player.STATE_IDLE, false))
    }
}
