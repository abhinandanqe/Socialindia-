package com.example

import com.example.api.attachedPostAudioUrl
import com.example.ui.*
import com.example.ui.editor.trimWindow
import com.example.utils.safeReelSpeed
import org.junit.Assert.*
import org.junit.Test

class Creation172Test {
    private val url = "https://media.example.org/music.m4a?q=1"

    @Test fun noFallbackSong() {
        assertNull(attachedPostAudioUrl(null, "Festival"))
        assertNull(attachedPostAudioUrl("", "Music"))
        assertNull(attachedPostAudioUrl(url, " Original Audio "))
        assertNull(attachedPostAudioUrl(url, "Original Sound"))
    }

    @Test fun publicAudioUsesExplicitSource() {
        assertEquals(url, attachedPostAudioUrl(url, "Selected song"))
        assertNull(attachedPostAudioUrl("content://local/123", "Picked"))
        assertNull(attachedPostAudioUrl("https:///broken", "Invalid"))
        assertNull(attachedPostAudioUrl("http://media.example.org/track", "Invalid"))
    }

    @Test fun speedLimits() {
        assertEquals(10f, reelSpeeds.last(), 0f)
        reelSpeeds.forEach { assertEquals(it, safeReelSpeed(it), 0f) }
        assertEquals(1f, safeReelSpeed(Float.NaN), 0f)
        assertEquals(10f, safeReelSpeed(11f), 0f)
        assertEquals(.5f, safeReelSpeed(-1f), 0f)
    }

    @Test fun checkMembershipIndependentlyOfBadge() {
        assertEquals(PlusStatus.UNKNOWN, plusStatus(null, 10L))
        assertEquals(PlusStatus.INACTIVE, plusStatus(mapOf("isVerified" to true), 10L))
        assertEquals(PlusStatus.ACTIVE, plusStatus(mapOf("subscriptionTier" to "VIP_PRO"), 10L))
        assertEquals(PlusStatus.ACTIVE, plusStatus(mapOf("isPremium" to true), 10L))
    }

    @Test fun revokedOrExpiredMembershipDoesNotShowActive() {
        val member = mapOf("accountType" to "VIP_PRO", "isPremium" to true)
        assertEquals(PlusStatus.INACTIVE, plusStatus(member + ("subscriptionActive" to false), 10L))
        assertEquals(PlusStatus.INACTIVE, plusStatus(member + ("subscriptionExpiresAt" to 10L), 10L))
    }

    @Test fun trimPresetsRespectSourceBounds() {
        assertEquals(.25f to .5f, trimWindow(60_000, .25f, 15))
        assertEquals(.75f to 1f, trimWindow(60_000, .95f, 15))
        assertEquals(0f to 1f, trimWindow(3_000, 0f, 5))
    }

    @Test fun flatMapDoesNotInsertUserHtml() {
        val html = buildWorldMapHtml(false)
        assertTrue(html.contains("html.textContent"))
        assertTrue(html.contains("let isSatState = false"))
        assertFalse(html.contains("maplibre"))
        assertFalse(html.contains("set3DTilt"))
    }

    @Test fun explorePromotesRecentTopicsAndVariesCreators() {
        val a = ExplorePost("a", "a.mp4", creatorUsername = "a", viewsCount = 30)
        val b = ExplorePost("b", "b.mp4", creatorUsername = "b", viewsCount = 2, caption = "#Music")
        val c = a.copy(id = "c", viewsCount = 11)
        assertEquals(listOf(b, a, c), rankExplorePosts(listOf(a, b, c), listOf("#music")))
        assertEquals(listOf(a, b, c), rankExplorePosts(listOf(c, b, a), emptyList()))
    }
}
