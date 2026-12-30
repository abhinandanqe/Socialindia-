package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.api.MusicClient
import com.example.repository.ReferralConfig
import com.example.repository.ReferralRepository
import com.example.ui.NewYear2027CreatorBonusDialog
import com.example.ui.SplashScreen
import com.example.ui.buildWorldMapHtml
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

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V120FeaturesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `dual audio mix preserves original video sound while keeping selected music loud`() {
        val withMusic = MusicClient.computeDualAudioMix(isMuted = false, hasSelectedMusic = true)
        assertEquals(1.0f, withMusic.musicVolume, 0.001f)
        assertEquals(0.45f, withMusic.videoVolume, 0.001f)
        assertTrue(withMusic.musicVolume > withMusic.videoVolume)

        val videoOnly = MusicClient.computeDualAudioMix(isMuted = false, hasSelectedMusic = false)
        assertEquals(1.0f, videoOnly.videoVolume, 0.001f)
        assertEquals(0.0f, videoOnly.musicVolume, 0.001f)

        val muted = MusicClient.computeDualAudioMix(isMuted = true, hasSelectedMusic = true)
        assertEquals(0.0f, muted.videoVolume, 0.001f)
        assertEquals(0.0f, muted.musicVolume, 0.001f)

        assertNotNull(MusicClient.resolveAudioUrlForTrack(null, "Dandiya India"))
        assertNull(MusicClient.resolveAudioUrlForTrack(null, "Original Audio"))
    }

    @Test
    fun `world map waits for painted tiles and includes street fallback`() {
        val html = buildWorldMapHtml(isSatellite = true)
        assertTrue(html.contains("assets/leaflet/leaflet.js"))
        assertTrue(html.contains("tileload"))
        assertTrue(html.contains("notifyReadyOnce"))
        assertTrue(html.contains("AndroidMapBridge.onMapError()"))
        assertTrue(html.contains("World_Street_Map/MapServer/tile"))
        assertTrue(html.contains("basemaps.cartocdn.com/rastertiles/voyager"))
        assertTrue(html.contains("tile.openstreetmap.org"))
        assertTrue(html.contains("World_Imagery/MapServer/tile"))
    }

    @Test
    fun `referral config boosts rewards and share message uses official github release link`() {
        val cfg = ReferralConfig()
        assertTrue(cfg.referrerRewardCoins >= 250L)
        assertTrue(cfg.refereeBonusCoins >= 150L)
        assertTrue(cfg.dailyReferralLimit >= 50)
        assertEquals(500L, ReferralRepository.defaultMilestones.first().bonusCoins)
        assertEquals(15000L, ReferralRepository.defaultMilestones.last().bonusCoins)

        val msg = ReferralRepository.buildReferralShareMessage("SI-GOLD27", cfg.refereeBonusCoins)
        assertTrue(msg.contains("https://github.com/abhinandanqe/Socialindia-/releases/latest"))
        assertTrue(msg.contains("SI-GOLD27"))
        assertTrue(msg.contains("150"))
        assertFalse(msg.contains("socialindia.app/invite"))
    }

    @Test
    fun `home 2027 creator bonus popup mentions 1 lakh users and supports upload and close actions`() {
        var dismissed = false
        var uploaded = false
        composeRule.setContent {
            NewYear2027CreatorBonusDialog(
                onUploadNow = { uploaded = true },
                onReferNow = {},
                onDismiss = { dismissed = true }
            )
        }

        composeRule.onNodeWithText("✨ 2027 NEW YEAR OFFER").assertIsDisplayed()
        composeRule.onNodeWithText("1,00,000+ (1 Lakh) Users ko 1 January ko Bonus!").assertIsDisplayed()
        composeRule.onNodeWithTag("close_2027_bonus_popup_button").performClick()
        assertTrue(dismissed)

        composeRule.onNodeWithText("🎬 Upload Video & Earn 2027 Bonus").performClick()
        assertTrue(uploaded)
    }

    @Test
    fun `splash screen renders white 2027 celebration edition smoothly`() {
        composeRule.setContent {
            SplashScreen(onSplashFinished = {})
        }
        composeRule.onNodeWithText("✨ NEW YEAR 2027 EDITION ✨").assertIsDisplayed()
        composeRule.onNodeWithText("2027").assertIsDisplayed()
        composeRule.onNodeWithText("Social India").assertIsDisplayed()
    }
}
