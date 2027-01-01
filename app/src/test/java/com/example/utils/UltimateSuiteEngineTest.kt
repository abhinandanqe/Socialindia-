package com.example.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UltimateSuiteEngineTest {

    @Test
    fun videoStudioCalculatorsWorkAccurately() {
        val est = UltimateSuiteMath.estimateVideoSize(durationSec = 30, heightPx = 1080, fps = 30, isHevc = false)
        assertEquals(8.0, est.bitrateMbps, 0.01)
        assertEquals(30.0, est.fileSizeMb, 0.01)

        val crop = UltimateSuiteMath.computeAspectCrop(1920, 1080, 1, 1)
        assertEquals(1080, crop.width)
        assertEquals(1080, crop.height)

        val beats = UltimateSuiteMath.computeBeatCuts(120)
        assertEquals(500L, beats.oneBeatMs)
        assertEquals(1000L, beats.twoBeatsMs)
        assertEquals(2000L, beats.fourBeatsMs)

        assertEquals(24.0, UltimateSuiteMath.computeSpeedRampDuration(12.0, 0.5), 0.01)

        val hook = UltimateSuiteMath.scoreReelHook("Stop! 3 secret tips for viral Reels?")
        assertEquals("Viral Hook", hook.rating)
        assertTrue(hook.score >= 85)
    }

    @Test
    fun creatorGrowthCalculatorsWorkAccurately() {
        val er = UltimateSuiteMath.computeEngagementRate(400, 50, 25, 25, 5000)
        assertEquals(500L, er.totalInteractions)
        assertEquals(10.0, er.ratePercent, 0.01)
        assertEquals("Elite", er.tier)

        val deal = UltimateSuiteMath.estimateBrandDealInr(10_000, 3.0, 1.0)
        assertTrue(deal.minInr >= 500L && deal.maxInr >= deal.minInr)

        val rev = UltimateSuiteMath.forecastRpmRevenue(10_000, 50.0)
        assertEquals(500.0, rev.dailyInr, 0.01)
        assertEquals(15_000.0, rev.monthlyInr, 0.01)

        val winners = UltimateSuiteMath.pickGiveawayWinners("@a, @b, @A, @c, @d", 2, seed = 42L)
        assertEquals(2, winners.size)
        assertEquals(2, winners.map { it.lowercase() }.distinct().size)

        val mile = UltimateSuiteMath.computeMilestonePace(900, 25.0)
        assertEquals(1000L, mile.nextMilestone)
        assertEquals(100L, mile.remaining)
        assertEquals(4, mile.daysNeeded)
    }

    @Test
    fun writingBioAndTransliterationWork() {
        val (cleanBio, rem) = UltimateSuiteMath.formatBioWithLimit("Hello\nWorld", 150)
        assertEquals("Hello\nWorld", cleanBio)
        assertEquals(139, rem)

        assertEquals("\u2800\n\u2800", UltimateSuiteMath.invisibleBlankSpacer(2))
        val hi = UltimateSuiteMath.hinglishToDevanagari("Namaste dost chai")
        assertEquals("नमस्ते दोस्त चाय", hi)

        assertEquals("HELLO", UltimateSuiteMath.transformText("hello", UltimateSuiteMath.TextTransform.UPPER))
        assertEquals("olleh", UltimateSuiteMath.transformText("hello", UltimateSuiteMath.TextTransform.REVERSE))
        assertEquals("https://a.com/x", UltimateSuiteMath.transformText("https://a.com/x?ref=1", UltimateSuiteMath.TextTransform.CLEAN_URL_PARAMS))

        val r = UltimateSuiteMath.scoreReadability("One two three four. Five six seven.")
        assertEquals(7, r.words)
        assertEquals(2, r.sentences)
    }

    @Test
    fun financeCalculatorsWorkAccurately() {
        val zeroRateEmi = UltimateSuiteMath.calculateEmi(12_000.0, 0.0, 12)
        assertEquals(1000.0, zeroRateEmi.monthlyEmi, 0.01)
        assertEquals(0.0, zeroRateEmi.totalInterest, 0.01)

        val sip = UltimateSuiteMath.calculateSip(1000.0, 0.0, 2)
        assertEquals(24_000.0, sip.invested, 0.01)
        assertEquals(24_000.0, sip.maturityValue, 0.01)

        val dg = UltimateSuiteMath.calculateDiscountAndGst(1000.0, 10.0, 18.0)
        assertEquals(900.0, dg.discountedPrice, 0.01)
        assertEquals(162.0, dg.gstAmount, 0.01)
        assertEquals(1062.0, dg.finalPrice, 0.01)
    }

    @Test
    fun colorContrastPaletteAndHealthMathWork() {
        val black = UltimateSuiteMath.parseHexColor("#000000")
        val white = UltimateSuiteMath.parseHexColor("#FFF")
        assertNotNull(black)
        assertNotNull(white)
        assertEquals(21.0, UltimateSuiteMath.wcagContrastRatio(black!!, white!!), 0.1)

        assertEquals(5, UltimateSuiteMath.generateColorPalette("#0A84FF").size)
        assertTrue(UltimateSuiteMath.buildComposeGradientSnippet("#0A84FF", "#8B5CF6").contains("Brush.linearGradient"))
        assertEquals(5, UltimateSuiteMath.generateTypeScale(14.0).size)

        val bmi = UltimateSuiteMath.calculateBmi(70.0, 175.0)
        assertEquals("Healthy", bmi.category)
        assertEquals(2300, UltimateSuiteMath.computeDailyWaterGoalMl(65.0))
        assertTrue(UltimateSuiteMath.computeTdeeCalories(65.0, 170.0, 24, true, 1.55) in 2000..3000)
        assertEquals(7.6, UltimateSuiteMath.convertSteps(10_000).distanceKm, 0.01)
    }

    @Test
    fun unitDateDevCryptoAndStudyUtilitiesWork() {
        assertEquals(100.0, UltimateSuiteMath.convertUnit(212.0, UltimateSuiteMath.UnitCategory.TEMP, "°F", "°C"), 0.01)
        assertEquals(1024.0, UltimateSuiteMath.convertUnit(1.0, UltimateSuiteMath.UnitCategory.DATA, "GB", "MB"), 0.01)

        val diff = UltimateSuiteMath.calculateDateDiff("2025-01-01", "2027-01-01")
        assertNotNull(diff)
        assertEquals(2, diff!!.years)
        assertNull(UltimateSuiteMath.calculateDateDiff("bad", "date"))

        assertTrue(UltimateSuiteMath.formatJsonPretty("{\"a\":1}").isSuccess)
        assertTrue(UltimateSuiteMath.minifyJson("{ \"a\" : 1 }").isSuccess)
        assertEquals("SocialIndia", UltimateSuiteMath.decodeBase64Safe(UltimateSuiteMath.encodeBase64Safe("SocialIndia")).getOrNull())
        assertEquals(64, UltimateSuiteMath.sha256Hex("hello").length)
        assertTrue(UltimateSuiteMath.buildUtmUrl("https://socialindia-2cdf0.web.app/reel/1", "ig", "social", "c1").contains("utm_source=ig"))
        assertEquals(16, UltimateSuiteMath.generateSecurePassword(16, true).length)
        assertEquals(36, UltimateSuiteMath.generateUuidV4().length)

        assertEquals(90.0, UltimateSuiteMath.percentOf(18.0, 500.0), 0.01)
        assertEquals("16:9", UltimateSuiteMath.simplifyRatio(1920, 1080))
        assertEquals(8, UltimateSuiteMath.worldClocksNow().size)
        assertEquals("MMXXVII", UltimateSuiteMath.intToRoman(2027))
        assertEquals(2027, UltimateSuiteMath.romanToInt("MMXXVII"))
        assertEquals("HELLO", UltimateSuiteMath.fromMorse(UltimateSuiteMath.toMorse("HELLO")))
    }
}
