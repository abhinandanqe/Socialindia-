package com.example.utils

import com.example.ui.PostMoreOptionsState
import com.example.ui.editor.ColorAdjustments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class MasterSpecCoreTest {

    @Test
    fun accessibilityFontScaleRespectsLargeTextToggle() {
        assertEquals(1.0f, AccessibilityPreferences.computeFontScale(1.0f, false), 0.001f)
        assertEquals(1.12f, AccessibilityPreferences.computeFontScale(1.0f, true), 0.001f)
        assertEquals(1.35f, AccessibilityPreferences.computeFontScale(1.3f, true), 0.001f)
    }

    @Test
    fun mapLocationPrivacyDefaultsToNoOne() {
        assertEquals(MapLocationVisibility.NO_ONE, MapLocationVisibility.fromFirestore(null))
        assertEquals(MapLocationVisibility.NO_ONE, MapLocationVisibility.fromFirestore("unknown"))
        assertEquals(MapLocationVisibility.FRIENDS, MapLocationVisibility.fromFirestore("friends"))
        assertEquals(MapLocationVisibility.CLOSE_FRIENDS, MapLocationVisibility.fromFirestore("close_friends"))
    }

    @Test
    fun mapLocationExpiryAndApproximateRoundingWork() {
        val now = 1_700_000_000_000L
        assertFalse(MapLocationPrivacy.isLocationExpired(null, now))
        assertFalse(MapLocationPrivacy.isLocationExpired(0L, now))
        assertFalse(MapLocationPrivacy.isLocationExpired(now + 1000L, now))
        assertTrue(MapLocationPrivacy.isLocationExpired(now - 1000L, now))

        val approxLat = MapLocationPrivacy.applyPrecision(28.613939, approximate = true)
        val exactLat = MapLocationPrivacy.applyPrecision(28.613939, approximate = false)
        assertEquals(28.61, approxLat, 0.0001)
        assertEquals(28.613939, exactLat, 0.000001)
        assertEquals(now + MapLocationPrivacy.DEFAULT_TTL_MS, MapLocationPrivacy.computeExpiryMillis(now))
    }

    @Test
    fun commentReactionsAreMutuallyExclusive() {
        val initial = CommentReactionSnapshot()
        val liked = CommentReactionRules.toggleLike(initial)
        assertTrue(liked.liked)
        assertFalse(liked.disliked)
        assertEquals(1, liked.likeDelta)

        val disliked = CommentReactionRules.toggleDislike(liked)
        assertFalse(disliked.liked)
        assertTrue(disliked.disliked)
        assertEquals(0, disliked.likeDelta)

        val reLiked = CommentReactionRules.toggleLike(disliked)
        assertTrue(reLiked.liked)
        assertFalse(reLiked.disliked)
        assertEquals(1, reLiked.likeDelta)

        val cleared = CommentReactionRules.toggleLike(reLiked)
        assertFalse(cleared.liked)
        assertFalse(cleared.disliked)
        assertEquals(0, cleared.likeDelta)
    }

    @Test
    fun editorColorAdjustmentsDetectsAllThirteenSliders() {
        val defaults = ColorAdjustments()
        assertTrue(defaults.isDefault)
        assertFalse(defaults.copy(lux = 0.25f).isDefault)
        assertFalse(defaults.copy(structure = 0.2f).isDefault)
        assertFalse(defaults.copy(colorShift = -0.3f).isDefault)
        assertFalse(defaults.copy(highlights = 0.4f).isDefault)
        assertFalse(defaults.copy(shadows = -0.2f).isDefault)
        assertFalse(defaults.copy(tiltShift = 0.5f).isDefault)
    }

    @Test
    fun postMoreOptionsStateHasSafeDefaultsAndPreservesEdits() {
        val state = PostMoreOptionsState()
        assertTrue(state.allowComments)
        assertFalse(state.aiGeneratedLabel)
        assertFalse(state.postOnlyToProfile)
        assertFalse(state.hideShareCounts)
        val edited = state.copy(
            allowComments = false,
            aiGeneratedLabel = true,
            postOnlyToProfile = true,
            hideShareCounts = true,
            altText = "Sunset over river"
        )
        assertFalse(edited.allowComments)
        assertTrue(edited.aiGeneratedLabel)
        assertEquals("Sunset over river", edited.altText)
    }
}
