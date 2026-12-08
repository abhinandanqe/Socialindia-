package com.example

import android.content.Context
import android.net.Uri
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.ai.MahiAiEngine
import com.example.ai.MahiPersonaMode
import com.example.model.UpdateInfo
import com.example.model.User
import com.example.ui.GlobalState
import com.example.ui.components.AnimatedHomeUpdateBanner
import com.example.ui.components.TikTokOrbitLoadingSpinner
import com.example.ui.formatLastSeenLabel
import com.example.ui.projectEarthPoint
import com.example.ui.resolveUserOnlineState
import com.example.utils.ExoPlayerUtils
import com.example.utils.MediaResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V117FeaturesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `dismissed update banner renders animated prompt and reopens update dialog`() {
        var clicked = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            AnimatedHomeUpdateBanner(
                versionName = "11.7.0",
                releaseNotes = "TikTok Refresh + Wallet Controls",
                onUpdateClick = { clicked = true }
            )
        }
        composeRule.mainClock.advanceTimeBy(250)
        composeRule.onNodeWithText("Please update app • v11.7.0 Ready!").assertIsDisplayed()
        composeRule.onNodeWithText("Update").assertIsDisplayed().performClick()
        composeRule.mainClock.advanceTimeBy(150)
        assertTrue(clicked)

        val sampleUpdate = UpdateInfo(versionCode = 117, versionName = "11.7.0", url = "https://example.com/app.apk")
        GlobalState.dismissedUpdateBannerInfo.value = sampleUpdate
        assertEquals(117, GlobalState.dismissedUpdateBannerInfo.value?.versionCode)
        GlobalState.dismissedUpdateBannerInfo.value = null
        assertNull(GlobalState.dismissedUpdateBannerInfo.value)
    }

    @Test
    fun `tiktok orbiting loading spinner mounts cleanly`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            TikTokOrbitLoadingSpinner()
        }
        composeRule.mainClock.advanceTimeBy(300)
    }

    @Test
    fun `user wallet lock fields default unlocked and reflect lock state`() {
        val unlockedUser = User(id = "u1", username = "creator1", walletBalance = 500.0, coins = 120L)
        assertFalse(unlockedUser.walletLocked)
        assertEquals("", unlockedUser.walletLockReason)

        val lockedUser = unlockedUser.copy(walletLocked = true, walletLockReason = "Security check")
        assertTrue(lockedUser.walletLocked)
        assertEquals("Security check", lockedUser.walletLockReason)
    }

    @Test
    fun `fast local upload preview maps remote media and poster for instant playback`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val tempVideo = File.createTempFile("v117_vid_", ".mp4", context.cacheDir).apply {
            writeBytes(byteArrayOf(0x00, 0x01, 0x02, 0x03))
        }
        val tempPoster = File.createTempFile("v117_poster_", ".jpg", context.cacheDir).apply {
            writeBytes(byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()))
        }
        val remoteVideoUrl = "https://drive.google.com/file/d/abc123XYZ98/view?usp=sharing"
        val remoteThumbUrl = "https://drive.google.com/thumbnail?id=thumb999&sz=w1080"

        ExoPlayerUtils.registerLocalFastPreview(
            context = context,
            remoteMediaUrl = remoteVideoUrl,
            remoteThumbUrl = remoteThumbUrl,
            localMediaUriString = Uri.fromFile(tempVideo).toString(),
            localPosterFile = tempPoster
        )

        val resolvedLocalVideo = ExoPlayerUtils.getFastLocalVideoUri(
            "https://drive.usercontent.google.com/download?id=abc123XYZ98&export=download&confirm=t"
        )
        assertNotNull(resolvedLocalVideo)
        assertNotNull(ExoPlayerUtils.peekExtractedPosterUri(remoteVideoUrl))

        val fallbacks = MediaResolver.getFallbackVideoUrls(remoteVideoUrl)
        assertTrue(fallbacks.size >= 3)
        assertTrue(fallbacks.any { it.contains("drive.usercontent.google.com/download") })

        tempVideo.delete()
        tempPoster.delete()
    }

    @Test
    fun `world 3d map projection and online status helpers behave accurately`() {
        // India centered should project Delhi cleanly on visible hemisphere, while antipode is null
        val delhi = projectEarthPoint(28.6139, 77.2090, 20.59f, 78.96f, 500f, 500f, 300f)
        val pacificAntipode = projectEarthPoint(-20.0, -101.0, 20.59f, 78.96f, 500f, 500f, 300f)
        assertNotNull(delhi)
        assertNull(pacificAntipode)

        val now = 1_700_000_000_000L
        assertTrue(resolveUserOnlineState("online", isOnlineFlag = true, lastSeenMs = now - 30_000L, nowMs = now))
        assertFalse(resolveUserOnlineState("offline", isOnlineFlag = false, lastSeenMs = now - 600_000L, nowMs = now))
        assertTrue(formatLastSeenLabel(true, now, now).contains("Online"))
        assertTrue(formatLastSeenLabel(false, now - 180_000L, now).contains("Offline"))
    }

    @Test
    fun `upgraded mahi ai persona modes and smart viral caption generator work offline`() {
        assertEquals(MahiPersonaMode.CREATOR_PRO, MahiPersonaMode.fromId("CREATOR_PRO"))
        assertEquals(MahiPersonaMode.CODING_TECH, MahiPersonaMode.fromId("CODING_TECH"))

        val blueprint = MahiAiEngine.generateSmartCaptionAnalysis("Holika Dahan Dance", isReel = true)
        assertTrue(blueprint.contains("3-Second Hooks"))
        assertTrue(blueprint.contains("#SocialIndia"))
        assertTrue(blueprint.contains("Holika Dahan Dance"))
    }
}
