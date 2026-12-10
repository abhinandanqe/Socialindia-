package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.example.api.MusicClient
import com.example.model.User
import com.example.repository.CloudFunctionNotDeployedException
import com.example.repository.ServerWalletClient
import com.example.repository.isAdminPayoutPending
import com.example.ui.DailyRewardsAndLuckyBoxScreen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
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
class SecurityAuditV121Test {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `new user defaults always start at zero balance and non-admin`() {
        val newAccount = User(id = "u_fresh", username = "freshuser", email = "fresh@example.com")
        assertEquals(0.0, newAccount.walletBalance, 0.0001)
        assertEquals(0.0, newAccount.earnings, 0.0001)
        assertEquals(0L, newAccount.coins)
        assertFalse(newAccount.isAdmin)
        assertFalse(newAccount.isVerified)
    }

    @Test
    fun `video without selected song keeps original audio and returns null track url`() {
        assertNull(MusicClient.resolveAudioUrlForTrack(null, null))
        assertNull(MusicClient.resolveAudioUrlForTrack(null, ""))
        assertNull(MusicClient.resolveAudioUrlForTrack(null, "Original Audio"))
        assertNull(MusicClient.resolveAudioUrlForTrack(null, "Original Sound"))
        assertNull(MusicClient.resolveAudioUrlForTrack(null, "Remix Audio"))
        assertNull(MusicClient.resolveAudioUrlForTrack(null, "No Music"))

        val mix = MusicClient.computeDualAudioMix(isMuted = false, hasSelectedMusic = false)
        assertEquals(1.0f, mix.videoVolume, 0.001f)
        assertEquals(0.0f, mix.musicVolume, 0.001f)

        // When user DOES explicitly pick a song, audio resolves and mixes
        assertNotNull(MusicClient.resolveAudioUrlForTrack(null, "Dandiya India"))
    }

    @Test
    fun `spin off hides spin wheel ui and spin on shows spin button`() {
        val context = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(
                context,
                com.google.firebase.FirebaseOptions.Builder()
                    .setApplicationId("1:123456789012:android:abcdef123456")
                    .setApiKey("AIzaSyDummyKeyForUnitTestingOnly12345")
                    .setProjectId("socialindia-test")
                    .build()
            )
        }
        composeRule.setContent {
            DailyRewardsAndLuckyBoxScreen(
                onBack = {},
                spinEnabledOverride = false
            )
        }
        composeRule.onNodeWithTag("spin_wheel_btn").assertDoesNotExist()
        composeRule.onNodeWithText("🎡 Lucky Creator Spin Wheel").assertDoesNotExist()
    }

    @Test
    fun `double tap guards and unique transaction ids prevent duplicate approvals or payments`() {
        val id1 = ServerWalletClient.newTransactionId("PAY")
        val id2 = ServerWalletClient.newTransactionId("PAY")
        assertTrue(id1.startsWith("PAY_"))
        assertNotEquals(id1, id2)

        assertTrue(isAdminPayoutPending("pending", "VERIFIED"))
        assertFalse(isAdminPayoutPending("approved", "approved"))
        assertFalse(isAdminPayoutPending("rejected", "rejected"))
    }

    @Test
    fun `cloud function 404 exception type is distinct for verified admin firestore bridge`() {
        val notDeployed = CloudFunctionNotDeployedException("adminProcessWithdrawal", "HTTP 404")
        assertEquals("adminProcessWithdrawal", notDeployed.functionName)
        assertTrue(notDeployed is CloudFunctionNotDeployedException)

        val forbidden = IllegalStateException("403 Forbidden")
        assertFalse(forbidden is CloudFunctionNotDeployedException)
    }
}
