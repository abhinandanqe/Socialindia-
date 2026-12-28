package com.example.model

import androidx.compose.runtime.Immutable
import com.example.utils.MediaResolver
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

enum class PostMediaKind(val label: String) {
    REEL("Reel"),
    VIDEO("Video"),
    PHOTO("Photo")
}

enum class PostMonetizationState(val label: String) {
    MONETIZED("Monetized"),
    PAUSED("Paused"),
    LIMITED("Limited"),
    RESTRICTED("Restricted"),
    NOT_ELIGIBLE("Locked")
}

@Immutable
data class MonetizedPostItem(
    val postId: String,
    val title: String,
    val mediaKind: PostMediaKind,
    val thumbnailUrl: String,
    val views: Long,
    val qualifiedViews: Long,
    val likes: Long,
    val comments: Long,
    val shares: Long,
    val saves: Long,
    val estimatedWatchSeconds: Long,
    val rpmInr: Double,
    val estimatedEarningsInr: Double,
    val finalizedEarningsInr: Double?,
    val state: PostMonetizationState,
    val stateReason: String,
    val monetizationEnabled: Boolean,
    val inStreamAdsEnabled: Boolean,
    val giftsEnabled: Boolean,
    val isBrandedContent: Boolean,
    val brandPartnerName: String,
    val isExclusive: Boolean,
    val exclusiveUnlocks: Int,
    val exclusiveRevenueInr: Double,
    val visibility: String,
    val createdAtMillis: Long
) {
    val engagementRatePct: Double
        get() = if (views > 0L) {
            (((likes + comments + shares + saves).toDouble() / views.toDouble()) * 100.0).coerceIn(0.0, 100.0)
        } else 0.0
}

@Immutable
data class RevenueSlice(
    val key: String,
    val label: String,
    val amountInr: Double,
    val sharePct: Float,
    val colorHex: Long
)

@Immutable
data class RevenueMixSummary(
    val totalInr: Double,
    val slices: List<RevenueSlice>
)

@Immutable
data class PolicyCheckItem(
    val id: String,
    val title: String,
    val detail: String,
    val passed: Boolean,
    val isWarning: Boolean = false
)

@Immutable
data class PolicyHealthReport(
    val score: Int,
    val gradeLabel: String,
    val checks: List<PolicyCheckItem>
)

@Immutable
data class CreatorBonusMilestone(
    val id: String,
    val title: String,
    val subtitle: String,
    val rewardLabel: String,
    val currentValue: Long,
    val targetValue: Long,
    val secondaryCurrent: Long = 0L,
    val secondaryTarget: Long = 0L,
    val secondaryUnit: String = "",
    val unit: String,
    val unlocked: Boolean
) {
    val primaryProgress: Float
        get() = if (targetValue <= 0L) 1f else (currentValue.toFloat() / targetValue.toFloat()).coerceIn(0f, 1f)

    val secondaryProgress: Float
        get() = if (secondaryTarget <= 0L) 1f else (secondaryCurrent.toFloat() / secondaryTarget.toFloat()).coerceIn(0f, 1f)

    val overallProgress: Float
        get() = if (secondaryTarget > 0L) (primaryProgress + secondaryProgress) / 2f else primaryProgress
}

@Immutable
data class PayoutReadinessCheck(
    val id: String,
    val title: String,
    val detail: String,
    val done: Boolean
)

@Immutable
data class PayoutReadinessReport(
    val completedCount: Int,
    val totalCount: Int,
    val isReady: Boolean,
    val nextPayoutDay: Int,
    val checks: List<PayoutReadinessCheck>
)

@Immutable
data class CreatorGrowthTip(
    val id: String,
    val title: String,
    val detail: String,
    val impactLabel: String,
    val actionKey: String
)

@Immutable
data class CreatorMediaKit(
    val username: String,
    val displayName: String,
    val isVerified: Boolean,
    val followers: Int,
    val totalViews: Long,
    val avgViewsPerPost: Long,
    val engagementRatePct: Double,
    val reelsCount: Int,
    val topFormat: String,
    val primaryNiche: String
) {
    fun toShareableSummary(): String {
        val badge = if (isVerified) " [Verified Creator]" else ""
        val er = String.format(Locale.US, "%.1f%%", engagementRatePct)
        return buildString {
            appendLine("$displayName (@$username)$badge")
            appendLine("Social India Media Kit • $primaryNiche")
            appendLine("Followers: $followers | Views: $totalViews | Avg/Post: $avgViewsPerPost")
            appendLine("Engagement Rate: $er | Reels: $reelsCount | Top Format: $topFormat")
            append("Open for Brand Partnerships, Reel Promos & Sponsored Stories.")
        }
    }
}

@Immutable
data class ProjectedEarnings(
    val adRevenueInr: Double,
    val giftEarningsInr: Double,
    val engagementBonusInr: Double,
    val subscriptionPotentialInr: Double,
    val totalMonthlyInr: Double,
    val effectiveRpmInr: Double
)

@Immutable
data class BrandCollabSummary(
    val activeDealsCount: Int = 0,
    val completedDealsCount: Int = 0,
    val escrowCoins: Long = 0L,
    val completedCoins: Long = 0L,
    val recentBookings: List<CollabBooking> = emptyList()
)

object CreatorMonetizationEngine {

    fun classifyMediaKind(post: FirebasePost): PostMediaKind {
        val explicit = post.mediaType?.trim()?.lowercase(Locale.US).orEmpty()
        val isImage = explicit == "image" || explicit == "photo" ||
            (explicit.isBlank() && MediaResolver.isImage(post.postUrl))
        if (isImage) return PostMediaKind.PHOTO
        val vertical = post.videoHeight > post.videoWidth && post.videoWidth > 0
        val portraitRatio = post.aspectRatio in 0.1f..0.95f
        return if (explicit == "reel" || vertical || portraitRatio || post.isTrialReel) {
            PostMediaKind.REEL
        } else {
            PostMediaKind.VIDEO
        }
    }

    fun evaluatePostMonetization(
        post: FirebasePost,
        settings: MonetizationSettings,
        accountMonetized: Boolean,
        serverRecord: ContentMonetization? = null
    ): MonetizedPostItem {
        val kind = classifyMediaKind(post)
        val views = post.viewsCount.toLong().coerceAtLeast(0L)
        val qualifiedViews = serverRecord?.qualifiedViews?.toLong()?.coerceAtLeast(0L)
            ?: when {
                post.visibility.equals("PRIVATE", ignoreCase = true) -> 0L
                else -> (views * 0.85).toLong()
            }
        val baseCpm = when (kind) {
            PostMediaKind.VIDEO -> settings.videoCpmInr
            PostMediaKind.REEL -> settings.reelCpmInr
            PostMediaKind.PHOTO -> settings.photoCpmInr
        }.coerceAtLeast(0.0)

        val interactions = (post.likesCount + post.commentsCount + post.sharesCount + post.savesCount).toLong()
        val engagementPct = if (views > 0L) (interactions.toDouble() / views.toDouble()) * 100.0 else 0.0
        val engagementMultiplier = when {
            engagementPct >= 15.0 -> 1.25
            engagementPct >= 10.0 -> 1.15
            else -> 1.0
        }
        val effectiveRpm = if (post.inStreamAdsEnabled && post.monetizationEnabled) {
            baseCpm * engagementMultiplier
        } else {
            0.0
        }

        val serverFinalized = serverRecord?.finalizedEarnings?.takeIf { it >= 0.0 }
        val estimatedEarnings = when {
            !accountMonetized || !post.monetizationEnabled -> 0.0
            post.isRemovedByAdmin || post.isDeleted || post.isArchived -> 0.0
            post.reportsCount >= 3 -> 0.0
            serverRecord != null && serverRecord.estimatedEarnings > 0.0 -> serverRecord.estimatedEarnings
            else -> (qualifiedViews / 1000.0) * effectiveRpm
        }

        val (state, reason) = when {
            post.isRemovedByAdmin || post.isDeleted ->
                PostMonetizationState.RESTRICTED to "Removed or deleted — not eligible"
            post.reportsCount >= 3 ->
                PostMonetizationState.LIMITED to "Flagged by reports — pending policy check"
            post.isArchived ->
                PostMonetizationState.PAUSED to "Archived post — ads paused"
            !post.visibility.equals("PUBLIC", ignoreCase = true) ->
                PostMonetizationState.LIMITED to "Non-public visibility limits ad delivery"
            !accountMonetized ->
                PostMonetizationState.NOT_ELIGIBLE to "Approve monetization to earn on this post"
            !post.monetizationEnabled ->
                PostMonetizationState.PAUSED to "Turned off by creator"
            serverRecord?.status.equals("Limited", ignoreCase = true) ->
                PostMonetizationState.LIMITED to (serverRecord?.restrictionReason ?: "Limited ad suitability")
            !post.inStreamAdsEnabled && !post.isExclusive ->
                PostMonetizationState.LIMITED to "Ads paused — earning via Gifts only"
            else ->
                PostMonetizationState.MONETIZED to if (post.isBrandedContent) {
                    "Active • Paid Partnership"
                } else {
                    "Active • Eligible for ads & gifts"
                }
        }

        val avgSeconds = when (kind) {
            PostMediaKind.REEL -> 12L
            PostMediaKind.VIDEO -> 28L
            PostMediaKind.PHOTO -> 4L
        }
        val thumb = post.thumbnailUrl?.takeIf { it.isNotBlank() }
            ?: post.blurredThumbnailUrl.takeIf { it.isNotBlank() }
            ?: post.postUrl
        val cleanTitle = post.caption.trim().ifBlank { "${kind.label} · ${post.id.takeLast(6)}" }
        val ts = post.createdAtMillis.takeIf { it > 0L } ?: post.timestamp?.time ?: 0L

        return MonetizedPostItem(
            postId = post.id,
            title = cleanTitle,
            mediaKind = kind,
            thumbnailUrl = thumb,
            views = views,
            qualifiedViews = qualifiedViews,
            likes = post.likesCount.toLong().coerceAtLeast(0L),
            comments = post.commentsCount.toLong().coerceAtLeast(0L),
            shares = post.sharesCount.toLong().coerceAtLeast(0L),
            saves = post.savesCount.toLong().coerceAtLeast(0L),
            estimatedWatchSeconds = qualifiedViews * avgSeconds,
            rpmInr = effectiveRpm,
            estimatedEarningsInr = estimatedEarnings,
            finalizedEarningsInr = serverFinalized,
            state = state,
            stateReason = reason,
            monetizationEnabled = post.monetizationEnabled,
            inStreamAdsEnabled = post.inStreamAdsEnabled,
            giftsEnabled = post.giftsEnabled,
            isBrandedContent = post.isBrandedContent,
            brandPartnerName = post.brandPartnerName,
            isExclusive = post.isExclusive || post.isPaidPost,
            exclusiveUnlocks = post.unlockCount.coerceAtLeast(0),
            exclusiveRevenueInr = post.exclusiveRevenue.coerceAtLeast(0.0),
            visibility = post.visibility,
            createdAtMillis = ts
        )
    }

    fun computeRevenueMix(
        analytics: CreatorAnalyticsSummary,
        exclusiveNetRevenue: Double,
        collabRevenueInr: Double = 0.0
    ): RevenueMixSummary {
        val raw = listOf(
            Triple("ads", "Video & Reels", (analytics.videoAdEarnings + analytics.photoEarnings).coerceAtLeast(0.0)) to 0xFF1877F2L,
            Triple("exclusive", "Exclusive", maxOf(analytics.paidPostEarnings, exclusiveNetRevenue).coerceAtLeast(0.0)) to 0xFFF59E0BL,
            Triple("gifts", "Gifts & Stars", analytics.giftValueEarnings.coerceAtLeast(0.0)) to 0xFFEC4899L,
            Triple("subs", "Subscriptions", analytics.subscriptionEarnings.coerceAtLeast(0.0)) to 0xFF8B5CF6L,
            Triple("collabs", "Brand Deals", collabRevenueInr.coerceAtLeast(0.0)) to 0xFF10B981L,
            Triple("referrals", "Referrals", analytics.referralEarnings.coerceAtLeast(0.0)) to 0xFF06B6D4L
        )
        val total = raw.sumOf { it.first.third }
        val slices = raw.map { (meta, color) ->
            val pct = if (total > 0.0) (meta.third / total).toFloat() else 0f
            RevenueSlice(
                key = meta.first,
                label = meta.second,
                amountInr = meta.third,
                sharePct = pct,
                colorHex = color
            )
        }.sortedByDescending { it.amountInr }
        return RevenueMixSummary(totalInr = total, slices = slices)
    }

    fun evaluatePolicyHealth(
        user: User,
        posts: List<FirebasePost>,
        authDoc: CreatorMonetizationDoc?
    ): PolicyHealthReport {
        val flaggedPosts = posts.count { it.reportsCount >= 3 || it.isRemovedByAdmin }
        val policyClean = authDoc?.policyStatus.isNullOrBlank() ||
            authDoc?.policyStatus.equals("CLEAN", ignoreCase = true)
        val isWarning = authDoc?.policyStatus.equals("WARNING", ignoreCase = true)
        val publicCount = posts.count { it.visibility.equals("PUBLIC", ignoreCase = true) && !it.isDeleted }
        val unlabeledHighViews = posts.count { it.isBrandedContent && it.brandPartnerName.isBlank() }

        var score = 100
        if (!policyClean) score -= if (isWarning) 20 else 45
        if (flaggedPosts > 0) score -= (flaggedPosts * 12).coerceAtMost(35)
        if (publicCount == 0) score -= 10
        if (unlabeledHighViews > 0) score -= (unlabeledHighViews * 5).coerceAtMost(15)
        if (user.accountStatus.equals("SUSPENDED", ignoreCase = true)) score -= 40
        score = score.coerceIn(0, 100)

        val grade = when {
            score >= 90 -> "Excellent"
            score >= 70 -> "Good"
            score >= 50 -> "Needs Attention"
            else -> "At Risk"
        }

        val checks = listOf(
            PolicyCheckItem(
                id = "partner_policy",
                title = "Partner Monetization Policies",
                detail = if (policyClean) "Account standing is clean with no strikes." else "Status: ${authDoc?.policyStatus ?: "Review required"}",
                passed = policyClean,
                isWarning = isWarning
            ),
            PolicyCheckItem(
                id = "original_content",
                title = "Original Content & Safety",
                detail = if (flaggedPosts == 0) "No flagged or removed posts detected." else "$flaggedPosts post(s) flagged or removed.",
                passed = flaggedPosts == 0,
                isWarning = flaggedPosts in 1..2
            ),
            PolicyCheckItem(
                id = "branded_disclosure",
                title = "Branded Content Transparency",
                detail = if (unlabeledHighViews == 0) "All paid partnerships properly disclose partner names." else "$unlabeledHighViews partnership post(s) missing partner name.",
                passed = unlabeledHighViews == 0,
                isWarning = unlabeledHighViews > 0
            ),
            PolicyCheckItem(
                id = "public_presence",
                title = "Public Creator Presence",
                detail = if (publicCount > 0) "$publicCount active public post(s) ready for reach." else "Publish a public Video or Reel to qualify.",
                passed = publicCount > 0
            )
        )

        return PolicyHealthReport(score = score, gradeLabel = grade, checks = checks)
    }

    fun computeBonusMilestones(
        followers: Int,
        totalViews: Long,
        reelsCount: Int,
        engagementRatePct: Double,
        policyHealthy: Boolean
    ): List<CreatorBonusMilestone> = listOf(
        CreatorBonusMilestone(
            id = "rising_creator",
            title = "Rising Creator Tier",
            subtitle = "Reach 1,000 views & publish 3 Reels",
            rewardLabel = "Unlocks Reels Analytics",
            currentValue = totalViews,
            targetValue = 1_000L,
            secondaryCurrent = reelsCount.toLong(),
            secondaryTarget = 3L,
            secondaryUnit = "Reels",
            unit = "views",
            unlocked = totalViews >= 1_000L && reelsCount >= 3
        ),
        CreatorBonusMilestone(
            id = "reels_play_bonus",
            title = "Reels Play Bonus",
            subtitle = "10,000 qualified views & 5 original Reels",
            rewardLabel = "Bonus Pool Eligible",
            currentValue = totalViews,
            targetValue = 10_000L,
            secondaryCurrent = reelsCount.toLong(),
            secondaryTarget = 5L,
            secondaryUnit = "Reels",
            unit = "views",
            unlocked = totalViews >= 10_000L && reelsCount >= 5 && policyHealthy
        ),
        CreatorBonusMilestone(
            id = "instream_ads",
            title = "In-Stream Ads Pro",
            subtitle = "50,000 views & 1,000 followers",
            rewardLabel = "Higher CPM Tier",
            currentValue = totalViews,
            targetValue = 50_000L,
            secondaryCurrent = followers.toLong(),
            secondaryTarget = 1_000L,
            secondaryUnit = "followers",
            unit = "views",
            unlocked = totalViews >= 50_000L && followers >= 1_000 && policyHealthy
        ),
        CreatorBonusMilestone(
            id = "viral_star",
            title = "Viral Engagement Bonus",
            subtitle = "250,000 views & 8%+ engagement rate",
            rewardLabel = "+15% CPM Boost Tier",
            currentValue = totalViews,
            targetValue = 250_000L,
            secondaryCurrent = engagementRatePct.roundToInt().toLong(),
            secondaryTarget = 8L,
            secondaryUnit = "% ER",
            unit = "views",
            unlocked = totalViews >= 250_000L && engagementRatePct >= 8.0 && policyHealthy
        ),
        CreatorBonusMilestone(
            id = "brand_partner",
            title = "Official Brand Partner",
            subtitle = "10,000 followers with clean policy standing",
            rewardLabel = "Priority Brand Studio",
            currentValue = followers.toLong(),
            targetValue = 10_000L,
            unit = "followers",
            unlocked = followers >= 10_000 && policyHealthy
        )
    )

    fun evaluatePayoutReadiness(
        user: User,
        isMonetizationActive: Boolean,
        settings: MonetizationSettings,
        policyHealthy: Boolean,
        hasPayoutAccountOverride: Boolean = false
    ): PayoutReadinessReport {
        val minWithdraw = settings.minWithdrawalInr.coerceAtLeast(1.0)
        val hasPayoutAccount = hasPayoutAccountOverride || user.bankAccountNumber.isNotBlank()
        val hasMinBalance = user.walletBalance >= minWithdraw
        val checks = listOf(
            PayoutReadinessCheck(
                id = "monetization",
                title = "Monetization Approved",
                detail = if (isMonetizationActive) "Your creator account is approved." else "Submit & pass admin review.",
                done = isMonetizationActive
            ),
            PayoutReadinessCheck(
                id = "payout_method",
                title = "UPI / Bank Account Added",
                detail = if (hasPayoutAccount) "Payout destination configured." else "Add UPI ID or Bank details in Wallet.",
                done = hasPayoutAccount
            ),
            PayoutReadinessCheck(
                id = "threshold",
                title = "Minimum ₹${minWithdraw.toInt()} Balance",
                detail = "Current balance: ₹${String.format(Locale.US, "%.2f", user.walletBalance)}",
                done = hasMinBalance
            ),
            PayoutReadinessCheck(
                id = "policy",
                title = "Policy & Copyright Standing",
                detail = if (policyHealthy) "All checks passing." else "Resolve account warnings first.",
                done = policyHealthy
            ),
            PayoutReadinessCheck(
                id = "verified",
                title = "Identity / Blue Tick (Recommended)",
                detail = if (user.isVerified) "Verified creator account." else "Verify identity for faster reviews.",
                done = user.isVerified
            )
        )
        val completed = checks.count { it.done }
        return PayoutReadinessReport(
            completedCount = completed,
            totalCount = checks.size,
            isReady = isMonetizationActive && hasPayoutAccount && hasMinBalance && policyHealthy,
            nextPayoutDay = settings.scheduledPayoutDayOfMonth.coerceIn(1, 28),
            checks = checks
        )
    }

    fun buildMediaKit(
        user: User,
        posts: List<MonetizedPostItem>,
        engagementRatePct: Double
    ): CreatorMediaKit {
        val totalViews = posts.sumOf { it.views }
        val avgViews = if (posts.isNotEmpty()) totalViews / posts.size else 0L
        val reels = posts.filter { it.mediaKind == PostMediaKind.REEL }
        val videos = posts.filter { it.mediaKind == PostMediaKind.VIDEO }
        val photos = posts.filter { it.mediaKind == PostMediaKind.PHOTO }
        val topFormat = listOf(
            "Reels" to reels.sumOf { it.views },
            "Videos" to videos.sumOf { it.views },
            "Photos" to photos.sumOf { it.views }
        ).maxByOrNull { it.second }?.first ?: "Reels"
        val niche = user.category.ifBlank { user.businessCategory }.ifBlank { "Digital Creator" }
        return CreatorMediaKit(
            username = user.username.ifBlank { "creator" },
            displayName = user.displayName.ifBlank { user.username.ifBlank { "Creator" } },
            isVerified = user.isVerified,
            followers = user.followerCount,
            totalViews = totalViews,
            avgViewsPerPost = avgViews,
            engagementRatePct = engagementRatePct,
            reelsCount = reels.size,
            topFormat = topFormat,
            primaryNiche = niche
        )
    }

    fun buildGrowthTips(
        posts: List<MonetizedPostItem>,
        subscriptionPlan: CreatorSubscriptionPlan?,
        exclusiveCount: Int,
        hasPayoutAccount: Boolean,
        hasRateCard: Boolean
    ): List<CreatorGrowthTip> {
        val tips = mutableListOf<CreatorGrowthTip>()
        val reelsCount = posts.count { it.mediaKind == PostMediaKind.REEL }
        val adsOffCount = posts.count { it.state == PostMonetizationState.PAUSED }
        if (reelsCount < 3) {
            tips.add(
                CreatorGrowthTip(
                    id = "more_reels",
                    title = "Publish more vertical Reels",
                    detail = "Short vertical Reels unlock Reels Play Bonus eligibility and stronger organic reach.",
                    impactLabel = "High Reach",
                    actionKey = "upload"
                )
            )
        }
        if (subscriptionPlan == null) {
            tips.add(
                CreatorGrowthTip(
                    id = "setup_subs",
                    title = "Set up Monthly Subscriptions",
                    detail = "Turn loyal viewers into recurring supporters with badges and subscriber-only posts.",
                    impactLabel = "Recurring ₹",
                    actionKey = "subscriptions"
                )
            )
        }
        if (exclusiveCount == 0) {
            tips.add(
                CreatorGrowthTip(
                    id = "try_exclusive",
                    title = "Launch an Exclusive Post or Reel",
                    detail = "Monetize behind-the-scenes clips directly from fans with pay-per-unlock pricing.",
                    impactLabel = "Direct Sales",
                    actionKey = "exclusive"
                )
            )
        }
        if (!hasRateCard) {
            tips.add(
                CreatorGrowthTip(
                    id = "rate_card",
                    title = "Publish your Brand Rate Card",
                    detail = "Set Story, Reel, and Collab pricing in Brand Studio so sponsors can book you.",
                    impactLabel = "Brand Deals",
                    actionKey = "brand_collabs"
                )
            )
        }
        if (adsOffCount > 0) {
            tips.add(
                CreatorGrowthTip(
                    id = "enable_ads",
                    title = "Enable ads on $adsOffCount paused post(s)",
                    detail = "Review your paused posts in the Videos & Posts tab to turn on ad monetization.",
                    impactLabel = "Missed RPM",
                    actionKey = "videos"
                )
            )
        }
        if (!hasPayoutAccount) {
            tips.add(
                CreatorGrowthTip(
                    id = "add_payout",
                    title = "Connect your UPI or Bank account",
                    detail = "Complete payout setup early so monthly settlements are never delayed.",
                    impactLabel = "Payout Setup",
                    actionKey = "wallet"
                )
            )
        }
        return tips.take(4)
    }

    fun calculateProjectedEarnings(
        monthlyViews: Long,
        followers: Long,
        engagementMultiplier: Float,
        settings: MonetizationSettings,
        contentMix: PostMediaKind = PostMediaKind.REEL
    ): ProjectedEarnings {
        val baseCpm = when (contentMix) {
            PostMediaKind.VIDEO -> settings.videoCpmInr
            PostMediaKind.REEL -> settings.reelCpmInr
            PostMediaKind.PHOTO -> settings.photoCpmInr
        }.coerceAtLeast(0.0)
        val safeMult = engagementMultiplier.coerceIn(0.5f, 2.0f).toDouble()
        val adRevenue = (monthlyViews.coerceAtLeast(0L) / 1000.0) * baseCpm * safeMult
        val giftShare = settings.liveGiftRevenueShare.coerceIn(0.1, 0.95)
        val giftEarnings = if (followers >= 1000L) (followers * 0.08 * giftShare * 2.0) else 0.0
        val bonus = if (engagementMultiplier > 1.0f) adRevenue * 0.15 else 0.0
        val subPotential = if (followers >= 500L) (followers * 0.005 * 49.0 * 0.85) else 0.0
        val total = adRevenue + giftEarnings + bonus + subPotential
        val effRpm = if (monthlyViews > 0L) (adRevenue + bonus) / (monthlyViews / 1000.0) else baseCpm
        return ProjectedEarnings(
            adRevenueInr = adRevenue,
            giftEarningsInr = giftEarnings,
            engagementBonusInr = bonus,
            subscriptionPotentialInr = subPotential,
            totalMonthlyInr = total,
            effectiveRpmInr = effRpm
        )
    }

    fun nextScheduledPayoutLabel(dayOfMonth: Int, nowMs: Long = System.currentTimeMillis()): String {
        val safeDay = dayOfMonth.coerceIn(1, 28)
        val cal = Calendar.getInstance().apply { timeInMillis = nowMs }
        val currentDay = cal.get(Calendar.DAY_OF_MONTH)
        if (currentDay >= safeDay) {
            cal.add(Calendar.MONTH, 1)
        }
        cal.set(Calendar.DAY_OF_MONTH, safeDay)
        val month = cal.getDisplayName(Calendar.MONTH, Calendar.SHORT, Locale.US) ?: "Next"
        return "$safeDay $month"
    }
}
