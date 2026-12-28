package com.example

import com.example.model.*
import org.junit.Assert.*
import org.junit.Test

class CreatorMonetizationEngineTest {

    private val settings = MonetizationSettings(
        videoCpmInr = 45.0,
        reelCpmInr = 35.0,
        photoCpmInr = 15.0,
        liveGiftRevenueShare = 0.70,
        scheduledPayoutDayOfMonth = 25,
        minWithdrawalInr = 100.0,
        exclusiveCommissionPct = 15.0
    )

    @Test
    fun classifyMediaKindDistinguishesReelVideoAndPhoto() {
        val reel = FirebasePost(id = "r1", postUrl = "https://cdn.example.com/a.mp4", videoWidth = 1080, videoHeight = 1920)
        val video = FirebasePost(id = "v1", postUrl = "https://cdn.example.com/b.mp4", videoWidth = 1920, videoHeight = 1080)
        val photo = FirebasePost(id = "p1", postUrl = "https://cdn.example.com/c.jpg", mediaType = "image")
        val trial = FirebasePost(id = "t1", postUrl = "https://cdn.example.com/d.mp4", isTrialReel = true)

        assertEquals(PostMediaKind.REEL, CreatorMonetizationEngine.classifyMediaKind(reel))
        assertEquals(PostMediaKind.VIDEO, CreatorMonetizationEngine.classifyMediaKind(video))
        assertEquals(PostMediaKind.PHOTO, CreatorMonetizationEngine.classifyMediaKind(photo))
        assertEquals(PostMediaKind.REEL, CreatorMonetizationEngine.classifyMediaKind(trial))
    }

    @Test
    fun evaluatePostMonetizationComputesRpmAndRespectsPausesAndServerRecords() {
        val post = FirebasePost(
            id = "reel_123456",
            caption = "Goa Sunset Reel",
            postUrl = "https://cdn.example.com/reel.mp4",
            videoWidth = 1080,
            videoHeight = 1920,
            viewsCount = 10_000,
            likesCount = 1_600,
            commentsCount = 100,
            visibility = "PUBLIC",
            monetizationEnabled = true,
            inStreamAdsEnabled = true,
            isBrandedContent = true,
            brandPartnerName = "TravelCo"
        )
        val active = CreatorMonetizationEngine.evaluatePostMonetization(post, settings, accountMonetized = true)
        assertEquals(PostMonetizationState.MONETIZED, active.state)
        assertEquals(8_500L, active.qualifiedViews)
        assertEquals(43.75, active.rpmInr, 0.01) // 35 * 1.25 for 17% ER
        assertTrue(active.estimatedEarningsInr > 370.0)
        assertTrue(active.stateReason.contains("Paid Partnership"))

        val paused = CreatorMonetizationEngine.evaluatePostMonetization(
            post.copy(monetizationEnabled = false),
            settings,
            accountMonetized = true
        )
        assertEquals(PostMonetizationState.PAUSED, paused.state)
        assertEquals(0.0, paused.estimatedEarningsInr, 0.001)

        val locked = CreatorMonetizationEngine.evaluatePostMonetization(post, settings, accountMonetized = false)
        assertEquals(PostMonetizationState.NOT_ELIGIBLE, locked.state)
        assertEquals(0.0, locked.estimatedEarningsInr, 0.001)

        val serverRec = ContentMonetization(
            postId = post.id,
            qualifiedViews = 9_200,
            estimatedEarnings = 400.0,
            finalizedEarnings = 385.5
        )
        val withServer = CreatorMonetizationEngine.evaluatePostMonetization(post, settings, accountMonetized = true, serverRecord = serverRec)
        assertEquals(9_200L, withServer.qualifiedViews)
        assertEquals(385.5, withServer.finalizedEarningsInr ?: -1.0, 0.001)
    }

    @Test
    fun evaluatePostMonetizationFlagsRestrictedAndLimitedPosts() {
        val removed = FirebasePost(id = "p1", postUrl = "a.mp4", isRemovedByAdmin = true)
        val reported = FirebasePost(id = "p2", postUrl = "a.mp4", reportsCount = 3, visibility = "PUBLIC")
        val priv = FirebasePost(id = "p3", postUrl = "a.mp4", visibility = "PRIVATE")
        val noAds = FirebasePost(id = "p4", postUrl = "a.mp4", visibility = "PUBLIC", inStreamAdsEnabled = false)

        assertEquals(PostMonetizationState.RESTRICTED, CreatorMonetizationEngine.evaluatePostMonetization(removed, settings, true).state)
        assertEquals(PostMonetizationState.LIMITED, CreatorMonetizationEngine.evaluatePostMonetization(reported, settings, true).state)
        assertEquals(PostMonetizationState.LIMITED, CreatorMonetizationEngine.evaluatePostMonetization(priv, settings, true).state)
        assertEquals(PostMonetizationState.LIMITED, CreatorMonetizationEngine.evaluatePostMonetization(noAds, settings, true).state)
    }

    @Test
    fun revenueMixCalculatesTotalAndNormalizedShares() {
        val analytics = CreatorAnalyticsSummary(
            videoAdEarnings = 400.0,
            photoEarnings = 100.0,
            giftValueEarnings = 200.0,
            subscriptionEarnings = 100.0,
            referralEarnings = 50.0
        )
        val mix = CreatorMonetizationEngine.computeRevenueMix(analytics, exclusiveNetRevenue = 150.0, collabRevenueInr = 0.0)
        assertEquals(1000.0, mix.totalInr, 0.001)
        assertEquals(1.0f, mix.slices.sumOf { it.sharePct.toDouble() }.toFloat(), 0.001f)
        assertEquals("ads", mix.slices.first().key)
    }

    @Test
    fun policyHealthDetectsViolationsAndMissingBrandDisclosure() {
        val cleanUser = User(id = "u1", accountStatus = "ACTIVE")
        val cleanPosts = listOf(FirebasePost(id = "1", visibility = "PUBLIC"))
        val cleanReport = CreatorMonetizationEngine.evaluatePolicyHealth(cleanUser, cleanPosts, CreatorMonetizationDoc(policyStatus = "CLEAN"))
        assertEquals(100, cleanReport.score)
        assertEquals("Excellent", cleanReport.gradeLabel)

        val riskyPosts = listOf(
            FirebasePost(id = "1", visibility = "PUBLIC", reportsCount = 4),
            FirebasePost(id = "2", visibility = "PUBLIC", isBrandedContent = true, brandPartnerName = "")
        )
        val riskyReport = CreatorMonetizationEngine.evaluatePolicyHealth(cleanUser, riskyPosts, CreatorMonetizationDoc(policyStatus = "WARNING"))
        assertTrue(riskyReport.score < 70)
    }

    @Test
    fun bonusMilestonesAndPayoutReadinessReflectRealCreatorState() {
        val milestones = CreatorMonetizationEngine.computeBonusMilestones(
            followers = 1_500,
            totalViews = 15_000L,
            reelsCount = 6,
            engagementRatePct = 9.5,
            policyHealthy = true
        )
        assertTrue(milestones.first { it.id == "rising_creator" }.unlocked)
        assertTrue(milestones.first { it.id == "reels_play_bonus" }.unlocked)
        assertFalse(milestones.first { it.id == "instream_ads" }.unlocked)

        val readyUser = User(id = "u1", walletBalance = 250.0, bankAccountNumber = "1234567890", isVerified = true)
        val report = CreatorMonetizationEngine.evaluatePayoutReadiness(readyUser, isMonetizationActive = true, settings = settings, policyHealthy = true)
        assertTrue(report.isReady)
        assertEquals(5, report.completedCount)
    }

    @Test
    fun calculateProjectedEarningsUsesLiveSettingsAndContentKind() {
        val videoProj = CreatorMonetizationEngine.calculateProjectedEarnings(10_000, 2_000, 1.15f, settings, PostMediaKind.VIDEO)
        val photoProj = CreatorMonetizationEngine.calculateProjectedEarnings(10_000, 2_000, 1.0f, settings, PostMediaKind.PHOTO)
        assertTrue(videoProj.adRevenueInr > photoProj.adRevenueInr)
        assertTrue(videoProj.engagementBonusInr > 0.0)
        assertEquals(0.0, photoProj.engagementBonusInr, 0.001)
    }

    @Test
    fun mediaKitGeneratesCleanShareableSummary() {
        val user = User(id = "u1", username = "rahul", displayName = "Rahul Verma", isVerified = true, followerCount = 12_500, category = "Tech")
        val posts = listOf(
            CreatorMonetizationEngine.evaluatePostMonetization(
                FirebasePost(id = "r1", postUrl = "a.mp4", videoWidth = 1080, videoHeight = 1920, viewsCount = 40_000, likesCount = 4_000),
                settings,
                true
            )
        )
        val kit = CreatorMonetizationEngine.buildMediaKit(user, posts, engagementRatePct = 10.0)
        val text = kit.toShareableSummary()
        assertTrue(text.contains("Rahul Verma (@rahul)"))
        assertTrue(text.contains("[Verified Creator]"))
        assertTrue(text.contains("Tech"))
        assertTrue(text.contains("Reels"))
    }
}
