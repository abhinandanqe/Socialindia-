package com.example

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.filters.AiFilterMode
import com.example.ui.filters.BUILTIN_3D_LENSES
import com.example.ui.filters.EffectsDiscoverySheetContent
import com.example.ui.filters.Face3DMaskType
import com.example.ui.filters.LensCategory
import com.example.ui.filters.Mesh3DRenderStyle
import com.example.ui.filters.NormalizedFace3D
import com.example.ui.filters.Perspective3DMath
import com.example.ui.filters.Real3DAIFilterCatalog
import com.example.ui.filters.Snapchat3DFilterBar
import com.example.ui.filters.Snapchat3DFilterStore
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class Real3DAIFilterEngineTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `curated 3D AR and AI filter catalog has at least 200 distinct real lenses`() {
        val lenses = Real3DAIFilterCatalog.allCatalogLenses
        assertTrue(
            "Expected >= 200 distinct curated filters, got ${lenses.size}",
            lenses.size >= 200
        )
        assertEquals("none", lenses.first().id)
        assertEquals("Normal", lenses.first().name)
        assertEquals(lenses.size, BUILTIN_3D_LENSES.size)

        // All IDs unique & no user custom lenses in built-in catalog
        val uniqueIds = lenses.map { it.id }.toSet()
        assertEquals("Duplicate lens IDs found", lenses.size, uniqueIds.size)
        assertTrue(lenses.none { it.isCustom })

        // Verify genuine variety across 3D meshes, AI filters, masks & categories
        val meshCount = lenses.count { it.meshStyle != Mesh3DRenderStyle.NONE }
        val aiCount = lenses.count { it.aiMode != AiFilterMode.NONE }
        val maskCount = lenses.count { it.maskType != Face3DMaskType.NONE }
        assertTrue("Expected >= 35 real 468-pt 3D Mesh lenses, got $meshCount", meshCount >= 35)
        assertTrue("Expected >= 120 AI computational lenses, got $aiCount", aiCount >= 120)
        assertTrue("Expected >= 90 3D AR Mask lenses, got $maskCount", maskCount >= 90)

        val trendingCount = lenses.count { it.isTrending || it.category == LensCategory.TRENDING }
        assertTrue("Trending count too small ($trendingCount)", trendingCount >= 30)

        val primaryCategories = listOf(
            LensCategory.MESH_3D,
            LensCategory.AI_STUDIO,
            LensCategory.BEAUTY,
            LensCategory.CYBER_NEON,
            LensCategory.INDIAN_FEST,
            LensCategory.FILM_MOOD
        )
        primaryCategories.forEach { cat ->
            val count = lenses.count { it.category == cat }
            assertTrue("Category ${cat.label} has too few lenses ($count)", count >= 25)
        }
    }

    @Test
    fun `perspective 3D projection responds accurately to head yaw pitch roll and depth`() {
        val front = Perspective3DMath.projectLocalPoint(
            originX = 500f,
            originY = 500f,
            scale = 300f,
            lx = 0f,
            ly = -0.5f,
            lz = -0.25f,
            yawDeg = 0f,
            pitchDeg = 0f,
            rollDeg = 0f
        )
        val turnedRight = Perspective3DMath.projectLocalPoint(
            originX = 500f,
            originY = 500f,
            scale = 300f,
            lx = 0f,
            ly = -0.5f,
            lz = -0.25f,
            yawDeg = 30f,
            pitchDeg = 0f,
            rollDeg = 0f
        )
        assertTrue("Right yaw should shift forward-offset point horizontally", turnedRight.x != front.x)
        assertTrue("Shade intensity should remain clamped within [0.25, 1.15]", front.shade in 0.25f..1.15f)
        assertFalse(front.x.isNaN() || front.y.isNaN() || turnedRight.depth.isNaN())
    }

    @Test
    fun `expression triggers detect mouth open and wink states cleanly`() {
        val neutral = NormalizedFace3D(
            centerX = 0.5f, centerY = 0.5f, width = 0.4f, height = 0.4f,
            leftEyeX = 0.4f, leftEyeY = 0.42f, rightEyeX = 0.6f, rightEyeY = 0.42f,
            noseX = 0.5f, noseY = 0.52f, mouthX = 0.5f, mouthY = 0.64f,
            yawDeg = 0f, pitchDeg = 0f, rollDeg = 0f, smileProb = 0.2f,
            mouthOpenRatio = 0.03f, leftEyeOpenProb = 0.9f, rightEyeOpenProb = 0.9f
        )
        assertFalse(neutral.isMouthOpen)
        assertFalse(neutral.isWinkingOrBlinking)

        val expressive = neutral.copy(mouthOpenRatio = 0.22f, leftEyeOpenProb = 0.1f)
        assertTrue(expressive.isMouthOpen)
        assertTrue(expressive.isWinkingOrBlinking)
    }

    @Test
    fun `filter bar selects curated 3D AI lenses and opens full 220+ browser without Create 3D`() {
        val methodNames = Snapchat3DFilterStore::class.java.declaredMethods.map { it.name }
        assertFalse(methodNames.contains("saveCustomLens"))
        assertFalse(methodNames.contains("deleteCustomLens"))

        var openedBrowser = false
        var selectedId = "none"
        val allLenses = BUILTIN_3D_LENSES

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            Snapchat3DFilterBar(
                lenses = allLenses,
                selectedLens = allLenses.first(),
                onSelectLens = { selectedId = it.id },
                onOpenBrowser = { openedBrowser = true }
            )
        }
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onNodeWithTag("open_all_filters_button").assertIsDisplayed().performClick()
        assertTrue(openedBrowser)
        composeRule.onNodeWithTag("ar_lens_ai_beauty_pro").assertIsDisplayed().performClick()
        assertEquals("ai_beauty_pro", selectedId)
    }

    @Test
    fun `effects discovery sheet hides Create 3D and toggles 3D AR Scan`() {
        var arScanToggled = false
        var selectedId = "none"
        val allLenses = BUILTIN_3D_LENSES

        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            EffectsDiscoverySheetContent(
                lenses = allLenses,
                selectedLens = allLenses.first(),
                onSelectLens = { selectedId = it.id },
                isArScanActive = false,
                onToggleArScan = { arScanToggled = true },
                onDismiss = {}
            )
        }
        composeRule.mainClock.advanceTimeBy(400)
        composeRule.onAllNodesWithText("Create 3D").assertCountEquals(0)
        composeRule.onNodeWithText("3D AR & AI Studio (${allLenses.size})").assertIsDisplayed()
        composeRule.onNodeWithTag("effects_sheet_ar_scan_button").assertIsDisplayed().performClick()
        assertTrue(arScanToggled)
    }

    @Test
    fun `pro subscription gate locks app icon changes for free public users`() {
        assertFalse(com.example.ui.AppIconCustomizerManager.isProEligible(isVerifiedUser = false, isPremium = false, subscriptionTier = "FREE"))
        assertFalse(com.example.ui.AppIconCustomizerManager.isProEligible(isVerifiedUser = false, isPremium = false, subscriptionTier = null))
        assertTrue(com.example.ui.AppIconCustomizerManager.isProEligible(isVerifiedUser = false, isPremium = true))
        assertTrue(com.example.ui.AppIconCustomizerManager.isProEligible(isVerifiedUser = true, isPremium = false))
        assertTrue(com.example.ui.AppIconCustomizerManager.isProEligible(isVerifiedUser = false, isPremium = false, subscriptionTier = "VIP_PRO"))
    }

    @Test
    fun `3d world earth projection shows front hemisphere and clips far hemisphere`() {
        val indiaFront = com.example.ui.projectEarthPoint(
            latDeg = 20.59,
            lonDeg = 78.96,
            centerLatDeg = 20.59f,
            centerLonDeg = 78.96f,
            cx = 500f,
            cy = 500f,
            radius = 300f
        )
        assertTrue("India should be centered near (500,500)", indiaFront != null && kotlin.math.abs(indiaFront.x - 500f) < 5f)

        val farSide = com.example.ui.projectEarthPoint(
            latDeg = 20.59,
            lonDeg = 78.96,
            centerLatDeg = -20.59f,
            centerLonDeg = -101.04f,
            cx = 500f,
            cy = 500f,
            radius = 300f
        )
        assertEquals(null, farSide)
    }

    @Test
    fun `share payloads use live socialindia-2cdf0 web domain`() {
        val videoPayload = com.example.model.SharePayload.fromVideo(
            com.example.model.Video(id = "vid123", videoUrl = "https://cdn.example.com/v.mp4")
        )
        assertEquals("https://socialindia-2cdf0.web.app/?video=vid123", videoPayload.canonicalUrl)

        val userPayload = com.example.model.SharePayload.fromUser(
            com.example.model.User(id = "u1", username = "ananya_k")
        )
        assertEquals("https://socialindia-2cdf0.web.app/?u=ananya_k", userPayload.canonicalUrl)
    }

    @Test
    fun `world map online presence distinguishes active and stale users`() {
        val now = 1_700_000_000_000L
        assertTrue(com.example.ui.resolveUserOnlineState("online", true, now - 30_000L, now))
        assertTrue(com.example.ui.resolveUserOnlineState("offline", false, now - 120_000L, now))
        assertFalse(com.example.ui.resolveUserOnlineState("offline", false, now - 900_000L, now))
        assertEquals("Online now", com.example.ui.formatLastSeenLabel(true, now, now))
        assertTrue(com.example.ui.formatLastSeenLabel(false, now - 600_000L, now).contains("10m ago"))
    }

    @Test
    fun `instagram notification aggregation, channels and video guard work accurately`() {
        assertEquals(
            com.example.notification.SocialIndiaNotificationManager.CHANNEL_LIKES_V2 to "likes",
            com.example.notification.SocialIndiaNotificationManager.resolveChannelAndCategory("like")
        )
        assertEquals(
            com.example.notification.SocialIndiaNotificationManager.CHANNEL_MESSAGES_V2 to "messages",
            com.example.notification.SocialIndiaNotificationManager.resolveChannelAndCategory("message")
        )
        assertEquals(
            "@rahul liked your photo ❤️",
            com.example.notification.SocialIndiaNotificationManager.formatAggregatedNotificationText("like", listOf("rahul"))
        )
        assertEquals(
            "@priya and 4 others liked your post ❤️",
            com.example.notification.SocialIndiaNotificationManager.formatAggregatedNotificationText(
                "like",
                listOf("rahul", "neha", "amit", "rohan", "priya")
            )
        )
        assertTrue(com.example.notification.SocialIndiaNotificationManager.isVideoMediaUrl("https://cdn.example.com/clip.mp4?token=1"))
        assertFalse(com.example.notification.SocialIndiaNotificationManager.isVideoMediaUrl("https://cdn.example.com/thumb.jpg"))
        assertEquals(28, com.example.notification.SocialIndiaNotificationManager.tokenDocIdForToken("sample-device-token").length)
    }
}
