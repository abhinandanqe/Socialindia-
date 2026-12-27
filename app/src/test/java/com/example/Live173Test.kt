package com.example

import com.example.model.liveAlertFields
import com.example.model.liveViewerRoute
import com.example.model.LiveReadiness
import com.example.model.currentLive
import com.example.ui.latestStatements
import com.example.ui.videoStatement
import org.junit.Assert.*
import org.junit.Test

class Live173Test {
    @Test fun previewOrWrongStreamNeverAnnounces() {
        val gate = LiveReadiness("room_host_main", true)
        assertFalse(gate.takeStart(false, true, true))
        assertFalse(gate.media("another", true, true))
        assertFalse(gate.media("room_host_main", false, true))
        assertFalse(gate.takeStart(false, true, true))
        assertTrue(gate.media("room_host_main", true, true))
        assertFalse(gate.takeStart(false, true, false))
        assertFalse(gate.takeStart(true, true, true))
        assertFalse(gate.takeStart(false, false, true))
        assertTrue(gate.takeStart(false, true, true))
        assertFalse(gate.takeStart(false, true, true))
    }

    @Test fun audienceRequiresPlaybackAndCountsOnce() {
        val gate = LiveReadiness("a", false)
        assertFalse(gate.media("a", true, true))
        assertFalse(gate.media("b", false, true))
        assertFalse(gate.takeStart(false, true, true))
        assertTrue(gate.media("a", false, true))
        assertTrue(gate.takeStart(false, true, true))
        assertFalse(gate.takeStart(false, true, true))
    }

    @Test fun closedOrDisconnectedSessionsStayPrivate() {
        val gate = LiveReadiness("a", true)
        gate.media("a", true, true)
        gate.media("a", true, false)
        assertFalse(gate.takeStart(false, true, true))
        gate.close()
        assertFalse(gate.media("a", true, true))
        assertFalse(gate.takeStart(false, true, true))
    }

    @Test fun onlyRecentLiveRoomsCanBeJoined() {
        val now = 5_000_000L
        assertTrue(currentLive("LIVE", now - 25_000L, now))
        assertFalse(currentLive("ENDED", now, now))
        assertFalse(currentLive("PAUSED", now, now))
        assertFalse(currentLive("LIVE", now - 180_001L, now))
        assertFalse(currentLive("LIVE", now + 180_001L, now))
        assertFalse(currentLive("LIVE", 0L, now))
    }

    private val video = mapOf<String, Any>("creatorId" to "a", "mediaType" to "reel", "estimatedEarnings" to 45.5,
        "postId" to "p", "qualifiedViews" to 400L)

    @Test fun reportUsesOnlyOwnersVideoData() {
        assertNull(videoStatement("b", "1", video))
        assertNull(videoStatement("a", "1", video + ("mediaType" to "photo")))
        val row = videoStatement("a", "1", video)!!
        assertNull(row.confirmed)
        assertEquals("45.5", row.estimate.toString())
        assertEquals(400L, row.qualifiedViews)
    }

    @Test fun estimatesAreNotDoubleCountedOrSubstitutedForZero() {
        val older = videoStatement("a", "1", video)!!
        val final = videoStatement("a", "2", video + mapOf("finalizedEarnings" to 0L, "lastUpdated" to 4L))!!
        assertEquals(listOf(final), latestStatements(listOf(older, final)))
        assertEquals("0", final.confirmed.toString())
        assertNull(videoStatement("a", "3", video + ("finalizedEarnings" to Double.NaN))!!.confirmed)
    }

    @Test fun alertMatchesViewerRouteAndRecipient() {
        val data = liveAlertFields("a", "Alice", "", "b", "live_a_1", "News")!!
        assertEquals("b", data["recipientUid"])
        assertEquals("a", data["actorUid"])
        assertEquals("live_started", data["type"])
        assertEquals("live_viewer/live_a_1", data["deepLink"])
        assertEquals(data["deepLink"], liveViewerRoute(data["targetId"] as String))
        assertNull(liveAlertFields("a", "Alice", "", "a", "live_a_1", "News"))
        assertNull(liveViewerRoute(""))
        assertNull(liveViewerRoute("other/path"))
    }
}
