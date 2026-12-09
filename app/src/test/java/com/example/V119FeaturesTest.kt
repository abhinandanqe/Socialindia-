package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.example.model.User
import com.example.ui.buildFree3DMapHtml
import com.example.ui.resolveActiveVerifiedState
import com.example.ui.security.AppealReviewBottomSheet
import com.example.ui.security.HumanVerdict
import com.example.ui.security.KycLivenessEvaluator
import com.example.ui.security.LivenessSignals
import com.example.utils.MediaResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V119FeaturesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `kyc liveness evaluator confirms human only after blink and 3d head movement`() {
        val inProgress = KycLivenessEvaluator.evaluateHumanVsBot(
            LivenessSignals(faceDetectedFrames = 5, blinkCount = 0, turnedLeft = true, yawVariance = 16f, elapsedSeconds = 4)
        )
        assertEquals(HumanVerdict.IN_PROGRESS, inProgress.verdict)

        val humanConfirmed = KycLivenessEvaluator.evaluateHumanVsBot(
            LivenessSignals(
                faceDetectedFrames = 8,
                blinkCount = 1,
                turnedLeft = true,
                turnedRight = true,
                smiledOrMoved = true,
                yawVariance = 34f,
                eyeVariance = 0.45f,
                elapsedSeconds = 6
            )
        )
        assertEquals(HumanVerdict.HUMAN_CONFIRMED, humanConfirmed.verdict)
        assertTrue(humanConfirmed.confidenceScore >= 88)
    }

    @Test
    fun `kyc liveness evaluator flags static photo or bot when no blink or movement occurs`() {
        val spoofEval = KycLivenessEvaluator.evaluateHumanVsBot(
            LivenessSignals(
                faceDetectedFrames = 24,
                blinkCount = 0,
                turnedLeft = false,
                turnedRight = false,
                yawVariance = 1.2f,
                eyeVariance = 0.02f,
                elapsedSeconds = 13
            )
        )
        assertEquals(HumanVerdict.SUSPECTED_BOT_OR_STATIC, spoofEval.verdict)
        assertTrue(spoofEval.confidenceScore <= 42)
    }

    @Test
    fun `kyc submission update never grants free blue tick or self-unsuspends account`() {
        val standardPayload = KycLivenessEvaluator.buildKycSubmissionUpdateMap(
            verificationReference = "SI-KYC-12345678",
            humanScore = 94,
            isAppealMode = false,
            timestampMs = 1_700_000_000_000L
        )
        assertFalse(standardPayload.containsKey("isVerified"))
        assertFalse(standardPayload.containsKey("verificationStatus"))
        assertFalse(standardPayload.containsKey("accountStatus"))
        assertEquals(true, standardPayload["kycHumanVerified"])
        assertEquals("HUMAN_CONFIRMED", standardPayload["identityKycStatus"])

        val appealPayload = KycLivenessEvaluator.buildKycSubmissionUpdateMap(
            verificationReference = "SI-KYC-99999999",
            humanScore = 91,
            isAppealMode = true,
            timestampMs = 1_700_000_000_000L
        )
        assertFalse(appealPayload.containsKey("isVerified"))
        assertFalse(appealPayload.containsKey("accountStatus"))
        assertEquals("UNDER_REVIEW", appealPayload["reviewStatus"])
    }

    @Test
    fun `world 3d map html uses maplibre v5 globe projection and real country tile layers`() {
        val satHtml = buildFree3DMapHtml(isSatellite = true, tilt3D = true)
        assertTrue(satHtml.contains("maplibre-gl@5.1.0"))
        assertTrue(satHtml.contains("projection: { type: 'globe' }"))
        assertTrue(satHtml.contains("setProjection({ type: 'globe' })"))
        assertTrue(satHtml.contains("World_Imagery/MapServer/tile"))
        assertTrue(satHtml.contains("World_Boundaries_and_Places/MapServer/tile"))
        assertTrue(satHtml.contains("World_Street_Map/MapServer/tile"))
        assertTrue(satHtml.contains("startLeafletFallback"))
        assertTrue(satHtml.contains("cdn.jsdelivr.net/npm/maplibre-gl@5.1.0"))
        assertTrue(satHtml.contains("unpkg.com/maplibre-gl@5.1.0"))
    }

    @Test
    fun `verified badge state strictly requires isVerified true and ignores stale verificationStatus`() {
        val unverifiedWithLegacyStatus = User(
            id = "roshanhansda_id",
            username = "roshanhansda",
            isVerified = false,
            verificationStatus = "VERIFIED"
        )
        assertFalse(resolveActiveVerifiedState(unverifiedWithLegacyStatus))

        val revokedApprovedUser = User(
            id = "u2",
            username = "u2",
            isVerified = false,
            verificationStatus = "approved"
        )
        assertFalse(resolveActiveVerifiedState(revokedApprovedUser))

        val suspendedVerified = User(
            id = "u3",
            username = "u3",
            isVerified = true,
            accountStatus = "SUSPENDED"
        )
        assertFalse(resolveActiveVerifiedState(suspendedVerified))

        val adminApproved = User(
            id = "u4",
            username = "pawan",
            isVerified = true,
            verificationStatus = "approved"
        )
        assertTrue(resolveActiveVerifiedState(adminApproved))
    }

    @Test
    fun `media resolver parses out-of-order drive confirmation html and preserves explicit image fallbacks`() {
        val driveHtml = """
            <form id="download-form" action="https://drive.usercontent.google.com/download" method="get">
              <input type="hidden" value="t" name="confirm">
              <input type="hidden" value="uuid-987654-abc" name="uuid">
              <input type="hidden" name="at" value="at-token-xyz">
            </form>
        """.trimIndent()
        val parsed = MediaResolver.extractDriveConfirmParams(driveHtml)
        assertEquals("uuid-987654-abc", parsed.uuid)
        assertEquals("t", parsed.confirm)
        assertEquals("at-token-xyz", parsed.at)
        assertEquals("https://drive.usercontent.google.com/download", parsed.actionUrl)

        val confirmUrl = MediaResolver.buildDriveConfirmDownloadUrl("1AbCdEfGhIjK", parsed)
        assertTrue(confirmUrl.contains("id=1AbCdEfGhIjK"))
        assertTrue(confirmUrl.contains("uuid=uuid-987654-abc"))
        assertTrue(confirmUrl.contains("at=at-token-xyz"))

        val lh3Url = "https://lh3.googleusercontent.com/d/1AbCdEfGhIjK=w1080"
        val viewUrl = "https://drive.usercontent.google.com/download?id=1AbCdEfGhIjK&export=view"
        assertEquals(lh3Url, MediaResolver.resolveImageUrl(lh3Url))
        assertEquals(viewUrl, MediaResolver.resolveImageUrl(viewUrl))
        val fallbacks = MediaResolver.getFallbackImageUrls("https://drive.google.com/file/d/1AbCdEfGhIjK/view")
        assertNotNull(fallbacks)
        assertTrue(fallbacks.contains(lh3Url))
        assertTrue(fallbacks.contains(viewUrl))
    }

    @Test
    fun `appeal review bottom sheet exposes retry video kyc button`() {
        var retryTriggered = false
        composeRule.setContent {
            AppealReviewBottomSheet(
                uid = "test_uid_1",
                onDismiss = {},
                onAppealSubmitted = {},
                onRetryKyc = { retryTriggered = true }
            )
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Retry Video KYC (Human Verification)")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()
        assertTrue(retryTriggered)
    }
}
