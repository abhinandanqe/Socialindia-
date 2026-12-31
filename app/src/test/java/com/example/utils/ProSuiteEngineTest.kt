package com.example.utils

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProSuiteEngineTest {

    @Test
    fun billSplitComputesTipAndPerPersonSafely() {
        val r = ProSuiteMath.splitBill(1000.0, 10.0, 4)
        assertEquals(100.0, r.tipAmount, 0.01)
        assertEquals(1100.0, r.total, 0.01)
        assertEquals(275.0, r.perPerson, 0.01)

        val safeZero = ProSuiteMath.splitBill(-50.0, 200.0, 0)
        assertEquals(0.0, safeZero.subtotal, 0.01)
        assertEquals(1, safeZero.people)
    }

    @Test
    fun creatorPayoutComputesFeeAndGstAccurately() {
        val payout = ProSuiteMath.calculateCreatorPayout(1000.0, 15.0, 18.0)
        assertEquals(150.0, payout.platformFeeInr, 0.01)
        assertEquals(27.0, payout.gstOnFeeInr, 0.01)
        assertEquals(823.0, payout.netPayoutInr, 0.01)
    }

    @Test
    fun captionAnalyzerCountsWordsTagsMentionsAndSpokenTime() {
        val stats = ProSuiteMath.analyzeCaption("Namaste @socialindia #India #ReelsIndia ye mera naya video hai")
        assertEquals(9, stats.words)
        assertEquals(2, stats.hashtags)
        assertEquals(1, stats.mentions)
        assertTrue(stats.estimatedSpokenSecondsReel in 2..6)
        assertTrue(stats.estimatedSpokenSecondsNormal >= stats.estimatedSpokenSecondsReel)
    }

    @Test
    fun captionCleanerAndTitleCaseFormatCleanly() {
        assertEquals("Hello world\n\nSecond line", ProSuiteMath.cleanCaptionSpacing("  Hello   world  \n\n\n\n  Second   line "))
        assertEquals("Hello #socialindia @abhi", ProSuiteMath.toTitleCase("hello #socialindia @abhi"))
    }

    @Test
    fun hashtagGeneratorRespectsCapAndNiche() {
        val tags = ProSuiteMath.generateHashtags("comedy reel", maxTags = 12)
        assertTrue(tags.size in 8..12)
        assertTrue(tags.all { it.startsWith("#") })
        assertTrue(tags.any { it.contains("Comedy", ignoreCase = true) })
    }

    @Test
    fun unicodeFontStylerConvertsAllStylesWithoutCrashing() {
        assertTrue(ProSuiteMath.styleText("Social 123", ProSuiteMath.FontStyle.BOLD) != "Social 123")
        assertTrue(ProSuiteMath.styleText("Social", ProSuiteMath.FontStyle.ITALIC) != "Social")
        assertTrue(ProSuiteMath.styleText("Social 9", ProSuiteMath.FontStyle.MONO) != "Social 9")
        assertTrue(ProSuiteMath.styleText("Hi 1", ProSuiteMath.FontStyle.CIRCLE) != "Hi 1")
        assertTrue(ProSuiteMath.styleText("CHIRZ", ProSuiteMath.FontStyle.FRAKTUR) != "CHIRZ")
        assertEquals("", ProSuiteMath.styleText("", ProSuiteMath.FontStyle.BOLD))
    }

    @Test
    fun smartEmojiSuggestionsMatchHinglishAndEnglish() {
        assertTrue(ProSuiteMath.suggestEmojisForText("bahut pyar bhai").contains("❤️"))
        assertTrue(ProSuiteMath.suggestEmojisForText("chai peene chalte hain").contains("☕"))
        assertTrue(ProSuiteMath.suggestEmojisForText("happy birthday yaar").contains("🎂"))
        assertTrue(ProSuiteMath.suggestEmojisForText("badiya video").contains("🔥"))
        assertTrue(ProSuiteMath.suggestEmojisForText("a").isEmpty())
    }

    @Test
    fun passwordAuditorFlagsWeakAndRewardsStrong() {
        val weak = ProSuiteMath.auditPasswordStrength("123456")
        assertEquals("Weak", weak.label)
        assertTrue(weak.suggestions.isNotEmpty())

        val strong = ProSuiteMath.auditPasswordStrength("K9#mP2!vLq8@zX")
        assertEquals("Very Strong", strong.label)
        assertTrue(strong.score >= 85)
    }

    @Test
    fun postingWindowsHighlightActiveHour() {
        val evening = ProSuiteMath.bestPostingWindows(19)
        assertTrue(evening.any { it.label == "Evening Peak" && it.activeNow })
        assertFalse(evening.any { it.label == "Morning Commute" && it.activeNow })
    }

    @Test
    fun formatBytesNetworkGradeAndTimerClockWork() {
        assertEquals("500 B", ProSuiteMath.formatBytes(500))
        assertEquals("2.0 MB", ProSuiteMath.formatBytes(2L * 1024L * 1024L))
        assertEquals(ProSuiteMath.NetworkGrade.OFFLINE, ProSuiteMath.classifyNetworkBandwidth(false, 50_000))
        assertEquals(ProSuiteMath.NetworkGrade.EXCELLENT, ProSuiteMath.classifyNetworkBandwidth(true, 25_000))
        assertEquals(ProSuiteMath.NetworkGrade.GOOD, ProSuiteMath.classifyNetworkBandwidth(true, 5_000))
        assertEquals(ProSuiteMath.NetworkGrade.FAIR, ProSuiteMath.classifyNetworkBandwidth(true, 500))
        assertEquals("05:09", ProSuiteMath.formatTimerClock(309_000L))
        assertEquals("00:00", ProSuiteMath.formatTimerClock(-50L))
    }
}
