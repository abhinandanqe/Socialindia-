package com.example.repository

import org.junit.Assert.*
import org.junit.Test

class VideoCreatorRankingTest {
    private fun content(id: String, amount: Number, type: String = "video") =
        mapOf("creatorId" to id, "mediaType" to type, "finalizedEarnings" to amount)

    @Test fun combinesFinalVideoAndReelTotalsAcrossPosts() {
        val ranking = VideoCreatorRanking()
        ranking.add("one", content("a", 4))
        ranking.add("two", content("b", 6))
        ranking.add("three", content("a", 3, "REEL"))
        assertEquals(listOf("a", "b"), ranking.orderedIds())
    }

    @Test fun estimatesAndUnrelatedMediaCannotCreateRanks() {
        val ranking = VideoCreatorRanking()
        ranking.add("one", content("a", 0) + ("estimatedEarnings" to 400))
        ranking.add("two", content("b", 80, "photo"))
        ranking.add("three", content("c", 50, "live"))
        ranking.add("four", content("d", Double.NaN))
        ranking.add("five", content("e", -1))
        assertTrue(ranking.orderedIds().isEmpty())
    }

    @Test fun duplicatePostDoesNotCountTwice() {
        val ranking = VideoCreatorRanking()
        val entry = content("a", 5) + ("postId" to "same")
        ranking.add("a1", entry)
        ranking.add("a2", entry)
        ranking.add("b", content("b", 8))
        assertEquals(listOf("b", "a"), ranking.orderedIds())
    }

    @Test fun tiesUseStableIdsAndDecimalArithmetic() {
        val ranking = VideoCreatorRanking()
        ranking.add("a", content("a", 0.3))
        ranking.add("b1", content("b", 0.1))
        ranking.add("b2", content("b", 0.2))
        assertEquals(listOf("a", "b"), ranking.orderedIds())
    }

    @Test fun privateTrialAndRemovedContentIsExcluded() {
        val ranking = VideoCreatorRanking()
        for (key in listOf("isArchived", "isRemovedByAdmin", "isDeleted", "isTrialReel", "isPrivate", "closeFriendsOnly")) {
            ranking.add(key, content("a", 23) + (key to true))
        }
        ranking.add("friends", content("b", 20) + ("visibility" to "friends"))
        assertTrue(ranking.orderedIds().isEmpty())
    }

    @Test fun hiddenOrBlockedCreatorsAreNotShown() {
        assertTrue(publicRankProfile(emptyMap(), "viewer"))
        assertFalse(publicRankProfile(mapOf("isPrivate" to true), "viewer"))
        assertFalse(publicRankProfile(mapOf("isBanned" to true), "viewer"))
        assertFalse(publicRankProfile(mapOf("blockedUsers" to listOf("viewer")), "viewer"))
        assertFalse(publicRankProfile(mapOf("hideFromLeaderboard" to true), "viewer"))
    }
}
