package com.example.utils

import com.example.ui.ChatUpgradeCatalog
import com.example.ui.PostMoreOptionsState
import com.example.ui.chat.ChatMessageEffect
import com.example.ui.chat.DrawTool
import com.example.ui.editor.ColorAdjustments
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    @Test
    fun chatMessageEffectParseAndStripWorkForAllEffects() {
        val (hearts, heartsBody) = ChatMessageEffect.parse("[FX_HEARTS] Happy birthday!")
        assertEquals(ChatMessageEffect.HEARTS, hearts)
        assertEquals("Happy birthday!", heartsBody)

        val (fire, fireBody) = ChatMessageEffect.parse("[FX_FIRE] Boom")
        assertEquals(ChatMessageEffect.FIRE, fire)
        assertEquals("Boom", fireBody)

        val (unknown, unknownBody) = ChatMessageEffect.parse("[FX_UNKNOWN] Hello")
        assertNull(unknown)
        assertEquals("[FX_UNKNOWN] Hello", unknownBody)

        val (emptyFx, emptyBody) = ChatMessageEffect.parse("")
        assertNull(emptyFx)
        assertEquals("", emptyBody)

        assertEquals("Happy birthday!", ChatUpgradeCatalog.stripSystemTags("[FX_HEARTS] Happy birthday!"))
        assertEquals("Secret", ChatUpgradeCatalog.stripSystemTags("[VANISH] [FX_BLUE] Secret"))
        assertEquals(5, DrawTool.entries.size)
    }

    @Test
    fun contactHashHelperNormalizesAndHashesSafely() {
        val h1 = ContactHashHelper.normalizeAndHashPhone("+91 98765-43210")
        val h2 = ContactHashHelper.normalizeAndHashPhone("9876543210")
        assertTrue(h1 != null && h1.length == 64)
        assertEquals(h1, h2)
        assertNull(ContactHashHelper.normalizeAndHashPhone("12345"))
        assertNull(ContactHashHelper.normalizeAndHashPhone(""))
    }

    @Test
    fun webMercatorProjectionRoundtripAndTileUrlsWork() {
        val lat = 20.5937
        val lon = 78.9629
        val zoom = 5.0
        val wx = WebMercatorProjection.lonToWorldX(lon, zoom)
        val wy = WebMercatorProjection.latToWorldY(lat, zoom)
        assertEquals(lon, WebMercatorProjection.worldXToLon(wx, zoom), 0.0001)
        assertEquals(lat, WebMercatorProjection.worldYToLat(wy, zoom), 0.0001)
        assertEquals(31, WebMercatorProjection.wrapTileX(-1, 5))
        assertEquals(0, WebMercatorProjection.wrapTileX(32, 5))

        val lightUrls = WebMercatorProjection.tileUrlCandidates("light", 5, 22, 12)
        assertTrue(lightUrls.any { it.contains("World_Street_Map") })
        assertTrue(lightUrls.any { it.contains("basemaps.cartocdn.com/rastertiles/voyager") })
        assertTrue(lightUrls.any { it.contains("tile.openstreetmap.org") })

        val darkUrls = WebMercatorProjection.tileUrlCandidates("dark", 5, 22, 12)
        assertTrue(darkUrls.first().contains("basemaps.cartocdn.com/dark_all"))

        val satUrls = WebMercatorProjection.tileUrlCandidates("sat", 5, 22, 12)
        assertTrue(satUrls.first().contains("World_Imagery"))
    }

    @Test
    fun socialDeepLinkParserRoutesStoryReelPostProfileAudioCorrectly() {
        assertEquals(
            SocialDeepLinkTarget.Story("st_123"),
            SocialDeepLinkParser.parse("https://socialindia-2cdf0.web.app/story/st_123")
        )
        assertEquals(
            SocialDeepLinkTarget.Story("st_456"),
            SocialDeepLinkParser.parse("socialindia://story/st_456")
        )
        assertEquals(
            SocialDeepLinkTarget.Story("st_789"),
            SocialDeepLinkParser.parse("https://socialindia-2cdf0.web.app/?story=st_789")
        )
        assertEquals(
            SocialDeepLinkTarget.Reel("vid_001"),
            SocialDeepLinkParser.parse("https://socialindia-2cdf0.web.app/reel/vid_001")
        )
        assertEquals(
            SocialDeepLinkTarget.Reel("vid_002"),
            SocialDeepLinkParser.parse("https://socialindia-2cdf0.web.app/video/vid_002")
        )
        assertEquals(
            SocialDeepLinkTarget.Reel("vid_003"),
            SocialDeepLinkParser.parse("https://socialindia-2cdf0.web.app/?v=vid_003")
        )
        assertEquals(
            SocialDeepLinkTarget.Reel("vid_004"),
            SocialDeepLinkParser.parse("socialindia://reel/vid_004")
        )
        assertEquals(
            SocialDeepLinkTarget.Post("post_9"),
            SocialDeepLinkParser.parse("https://socialindia-2cdf0.web.app/post/post_9")
        )
        assertEquals(
            SocialDeepLinkTarget.Post("post_10"),
            SocialDeepLinkParser.parse("https://socialindia-2cdf0.web.app/?post=post_10")
        )
        assertEquals(
            SocialDeepLinkTarget.ProfileUsername("creator_in"),
            SocialDeepLinkParser.parse("https://socialindia-2cdf0.web.app/u/@creator_in")
        )
        assertEquals(
            SocialDeepLinkTarget.ProfileId("uid_abc"),
            SocialDeepLinkParser.parse("socialindia://profile/uid_abc")
        )
        assertEquals(
            SocialDeepLinkTarget.Audio("track_7"),
            SocialDeepLinkParser.parse("https://socialindia-2cdf0.web.app/audio/track_7")
        )
        assertEquals(SocialDeepLinkTarget.Unknown, SocialDeepLinkParser.parse(""))
        assertEquals(SocialDeepLinkTarget.Unknown, SocialDeepLinkParser.parse("not a url"))

        assertEquals("https://socialindia-2cdf0.web.app/story/s1", SocialDeepLinkParser.canonicalStoryUrl("s1"))
        assertEquals("https://socialindia-2cdf0.web.app/reel/r1", SocialDeepLinkParser.canonicalReelUrl("r1"))
        assertEquals("https://socialindia-2cdf0.web.app/post/p1", SocialDeepLinkParser.canonicalPostUrl("p1"))
    }

    @Test
    fun chatLiveLocationPayloadEncodesDecodesAndChecksExpiry() {
        val now = 1_700_000_000_000L
        val staticGeo = SocialDeepLinkParser.formatChatLocationPayload(28.613939, 77.209021, 0, now)
        val parsedStatic = SocialDeepLinkParser.parseChatLocationPayload(staticGeo)
        assertTrue(parsedStatic != null)
        assertEquals(28.613939, parsedStatic!!.latitude, 0.0001)
        assertEquals(77.209021, parsedStatic.longitude, 0.0001)
        assertFalse(parsedStatic.isLive)
        assertFalse(parsedStatic.isCurrentlyActive(now))

        val liveGeo = SocialDeepLinkParser.formatChatLocationPayload(19.0760, 72.8777, 60, now)
        val parsedLive = SocialDeepLinkParser.parseChatLocationPayload(liveGeo)
        assertTrue(parsedLive != null)
        assertTrue(parsedLive!!.isLive)
        assertTrue(parsedLive.isCurrentlyActive(now + 10_000L))
        assertEquals(59, parsedLive.remainingMinutes(now + 60_000L))
        assertFalse(parsedLive.isCurrentlyActive(now + 61 * 60_000L))

        assertNull(SocialDeepLinkParser.parseChatLocationPayload("invalid"))
        assertNull(SocialDeepLinkParser.parseChatLocationPayload("geo:999,999"))
    }
}
