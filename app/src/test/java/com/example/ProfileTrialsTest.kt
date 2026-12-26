package com.example

import com.example.model.*
import org.junit.Assert.*
import org.junit.Test

class ProfileTrialsTest {
    private val trial = FirebasePost(id="a", userId="owner", isTrialReel=true, createdAtMillis=1)
    private fun own(vararg posts: FirebasePost) = profileTrials("owner", "owner", "owner", posts.toList())

    @Test fun ownerSeesNewestTrialFirstAndOnlyOnce() {
        val newer = trial.copy(id="b", createdAtMillis=2)
        assertEquals(listOf(newer, trial), own(trial, newer, trial))
    }
    @Test fun guestOrOtherAccountHasNoTrialTab() {
        assertFalse(canManageTrials("", "", ""))
        assertFalse(canManageTrials("anonymous_user", "anonymous_user", "anonymous_user"))
        assertTrue(profileTrials("guest","guest","owner",listOf(trial)).isEmpty())
    }
    @Test fun accountSwitchHidesCachedTrials() {
        assertTrue(profileTrials("owner","next","owner",listOf(trial)).isEmpty())
        assertTrue(profileTrials("next","next","next",listOf(trial)).isEmpty())
    }
    @Test fun hiddenAndPublishedTrialsDisappear() {
        assertTrue(own(trial.copy(isTrialReel=false),trial.copy(isArchived=true),
            trial.copy(isRemovedByAdmin=true),trial.copy(isAuthorBanned=true),
            trial.copy(isDeleted=true),trial.copy(id="")).isEmpty())
    }
    @Test fun closeFriendsRequireConfirmedMembership() {
        val post = trial.copy(isTrialReel=false, closeFriendsOnly=true, visibility="PUBLIC")
        assertFalse(post.visibleOnAuthorProfile("owner","other",true))
        assertTrue(post.visibleOnAuthorProfile("owner","other",true,closeFriend=true))
        assertFalse(post.visibleOnAuthorProfile("owner","",false,closeFriend=true))
    }
    @Test fun profileAudienceAppliesToOlderPagesToo() {
        val normal = trial.copy(isTrialReel=false, visibility="PUBLIC")
        assertFalse(trial.visibleOnAuthorProfile("owner", "other", true))
        assertTrue(trial.visibleOnAuthorProfile("owner", "owner", false))
        assertTrue(normal.visibleOnAuthorProfile("owner", "other", false))
        assertFalse(normal.visibleOnAuthorProfile("next", "owner", true))
        assertFalse(normal.copy(visibility="PRIVATE").visibleOnAuthorProfile("owner","other",true))
        val followers = normal.copy(visibility="FOLLOWERS_ONLY")
        assertFalse(followers.visibleOnAuthorProfile("owner","other",false))
        assertTrue(followers.visibleOnAuthorProfile("owner","other",true))
    }
}
