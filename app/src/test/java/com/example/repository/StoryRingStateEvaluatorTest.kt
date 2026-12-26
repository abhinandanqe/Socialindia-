package com.example.repository

import com.example.model.StoryUiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryRingStateEvaluatorTest {
    @Test
    fun restrictedAccountsAndLegacyBlockListsOverrideFollowing() {
        val story = com.example.model.Story(userId = "author")
        val constraints = listOf(
            mapOf("blockedUserIds" to listOf("viewer")),
            mapOf("isSuspended" to true),
            mapOf("isDeleted" to true),
            mapOf("accountStatus" to " suspended ")
        )
        for (fields in constraints) {
            assertFalse(StoryAudience.from(fields).allows(story, "viewer", true, false))
        }
        assertFalse(StoryAudience.from(emptyMap()).allows(story, "anonymous_user", false, false))
        assertTrue(StoryAudience.from(emptyMap()).allows(story, "viewer", true, false))
    }

    private val now = 1_700_000_000_000L

    @Test
    fun activeStoryOlderThan24hExpiresCleanly() {
        val fresh = now - 23L * 3600_000L
        val expired = now - 25L * 3600_000L
        assertTrue(StoryRingStateEvaluator.isActiveStoryTime(fresh, 1, now))
        assertFalse(StoryRingStateEvaluator.isActiveStoryTime(expired, 1, now))
        assertFalse(StoryRingStateEvaluator.isActiveStoryTime(fresh, 0, now))
    }

    @Test
    fun unseenAndSeenTransitionsAndRespectsPrivacy() {
        val entry = StoryIndexEntry(
            ownerId = "owner1",
            latestStoryAt = now - 60_000L,
            activeCount = 2,
            closeFriendsOnly = true,
            closeFriends = listOf("friend1"),
            hiddenFrom = listOf("hiddenUser")
        )
        assertEquals(
            StoryRingKind.CLOSE_FRIENDS_UNSEEN,
            StoryRingStateEvaluator.resolveRingState("owner1", "friend1", entry, 0L, isUploading = false, nowMs = now)
        )
        assertEquals(
            StoryRingKind.NONE,
            StoryRingStateEvaluator.resolveRingState("owner1", "stranger", entry, 0L, isUploading = false, nowMs = now)
        )
        assertEquals(
            StoryRingKind.NONE,
            StoryRingStateEvaluator.resolveRingState("owner1", "hiddenUser", entry, 0L, isUploading = false, nowMs = now)
        )
        assertEquals(
            StoryRingKind.SEEN,
            StoryRingStateEvaluator.resolveRingState("owner1", "friend1", entry, now, isUploading = false, nowMs = now)
        )
        assertEquals(
            StoryRingKind.NONE,
            StoryRingStateEvaluator.resolveRingState("owner1", "friend1", entry, 0L, isUploading = false, isBlocked = true, nowMs = now)
        )
    }

    @Test
    fun firstUnseenIndexPicksEarliestAfterLastSeen() {
        val stories = listOf(
            StoryUiModel(id = "s1", username = "u", avatarUrl = "", imageUrl = "", textOverlay = "", timestamp = 100L),
            StoryUiModel(id = "s2", username = "u", avatarUrl = "", imageUrl = "", textOverlay = "", timestamp = 200L),
            StoryUiModel(id = "s3", username = "u", avatarUrl = "", imageUrl = "", textOverlay = "", timestamp = 300L)
        )
        assertEquals(1, StoryRingStateEvaluator.firstUnseenStoryIndex(stories, 150L))
        assertEquals(0, StoryRingStateEvaluator.firstUnseenStoryIndex(stories, 500L))
    }
}
