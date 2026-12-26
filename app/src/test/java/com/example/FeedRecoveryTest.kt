package com.example

import androidx.media3.common.Player
import com.example.utils.FeedPositions
import com.example.utils.FeedStallTimer
import com.example.utils.feedPlaybackAllowed
import org.junit.Assert.*
import org.junit.Test

class FeedRecoveryTest {
    @Test fun playbackRequiresVisibilityFocusAndResume() {
        for (bits in 0..63) {
            fun flag(n: Int) = bits and (1 shl n) != 0
            assertEquals(bits == 7, feedPlaybackAllowed(flag(0), flag(1), flag(2), flag(3), flag(4), flag(5)))
        }
    }

    @Test fun movingAudioDoesNotHideAMissingVideoFrame() {
        val timer = FeedStallTimer()
        assertFalse(timer.stalled(0, 0, Player.STATE_READY, true, false))
        assertFalse(timer.stalled(3000, 3000, Player.STATE_READY, true, false))
        assertTrue(timer.stalled(4000, 4000, Player.STATE_READY, true, false))
        assertFalse(timer.stalled(4100, 4100, Player.STATE_READY, true, true))
    }

    @Test fun stalledReadyPlayerRecoversAfterSixSecondsWithoutProgress() {
        val timer = FeedStallTimer()
        assertFalse(timer.stalled(0, 500, Player.STATE_READY, true, true))
        assertFalse(timer.stalled(5900, 500, Player.STATE_READY, true, true))
        assertTrue(timer.stalled(6000, 500, Player.STATE_READY, true, true))
        assertFalse(timer.stalled(6100, 0, Player.STATE_READY, true, true))
    }

    @Test fun pauseFocusLossBufferingAndEndAreDistinctFromAFrozenFrame() {
        val timer = FeedStallTimer()
        assertFalse(timer.stalled(0, 0, Player.STATE_BUFFERING, true, false))
        assertFalse(timer.stalled(7000, 0, Player.STATE_BUFFERING, true, false))
        assertTrue(timer.stalled(8000, 0, Player.STATE_BUFFERING, true, false))
        assertFalse(timer.stalled(9000, 0, Player.STATE_READY, true, false))
        assertFalse(timer.stalled(15000, 0, Player.STATE_READY, false, false))
        assertFalse(timer.stalled(74000, 0, Player.STATE_READY, true, false))
        assertFalse(timer.stalled(94000, 0, Player.STATE_ENDED, true, false))
    }

    @Test fun scrollingBackRestoresOnlyTheSameMediaAndSkipsFinishedClips() {
        val positions = FeedPositions()
        positions.store("post", "first", 3200L, 9000L)
        assertEquals(3200L, positions.read("post", "first"))
        assertEquals(0L, positions.read("post", "other"))
        positions.store("post", "first", 8500L, 9000L)
        assertEquals(0L, positions.read("post", "first"))
    }
}
