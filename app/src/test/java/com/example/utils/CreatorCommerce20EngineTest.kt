package com.example.utils

import org.junit.Assert.*
import org.junit.Test

class CreatorCommerce20EngineTest {

    @Test
    fun upiLinkBuilder_validatesAndEncodes() {
        val bad = CreatorCommerce20Math.buildUpiLink("invalid-upi", "Test", 100.0)
        assertFalse(bad.valid)

        val good = CreatorCommerce20Math.buildUpiLink("creator@ybl", "Social India", 250.5, "Reel tip")
        assertTrue(good.valid)
        assertTrue(good.uri.startsWith("upi://pay?pa=creator%40ybl"))
        assertTrue(good.uri.contains("&am=250.50"))
        assertTrue(good.uri.contains("&cu=INR"))
        assertTrue(good.uri.contains("tn=Reel%20tip"))
    }

    @Test
    fun invoiceBuilder_computesGstTdsAndWords() {
        val inv = CreatorCommerce20Math.buildInvoice(
            invoiceNumber = "SI-42",
            creatorName = "Aarav",
            clientName = "Brand X",
            upiId = "aarav@upi",
            items = listOf(
                CreatorCommerce20Math.InvoiceLineItem("Sponsored Reel", 2, 5000.0),
                CreatorCommerce20Math.InvoiceLineItem("Story Link", 1, 2000.0)
            ),
            gstPercent = 18.0,
            tdsPercent = 10.0,
            dateLabel = "01 Jan 2027"
        )
        assertEquals(12000.0, inv.subtotalInr, 0.01)
        assertEquals(2160.0, inv.gstInr, 0.01)
        assertEquals(1200.0, inv.tdsInr, 0.01)
        assertEquals(12960.0, inv.netPayableInr, 0.01)
        assertTrue(inv.formattedText.contains("INVOICE #SI-42"))
        assertTrue(inv.formattedText.contains("Twelve Thousand Nine Hundred Sixty Rupees Only"))
    }

    @Test
    fun tdsCalculator_handlesSectionsAndMissingPan() {
        val r194c = CreatorCommerce20Math.calculateTds(10000.0, "194C_IND", panAvailable = true)
        assertEquals(1.0, r194c.ratePercent, 0.01)
        assertEquals(100.0, r194c.tdsAmountInr, 0.01)
        assertEquals(9900.0, r194c.netPayoutInr, 0.01)

        val r194j = CreatorCommerce20Math.calculateTds(10000.0, "194J", panAvailable = true)
        assertEquals(10.0, r194j.ratePercent, 0.01)
        assertEquals(9000.0, r194j.netPayoutInr, 0.01)

        val noPan = CreatorCommerce20Math.calculateTds(10000.0, "194C_IND", panAvailable = false)
        assertEquals(20.0, noPan.ratePercent, 0.01)
        assertEquals(8000.0, noPan.netPayoutInr, 0.01)
    }

    @Test
    fun coinBundleComparator_marksBestValue() {
        val reports = CreatorCommerce20Math.compareCoinBundles(
            listOf(
                CreatorCommerce20Math.CoinBundle("Mini", 49.0, 50, 0),
                CreatorCommerce20Math.CoinBundle("Mega", 499.0, 500, 150)
            )
        )
        assertEquals(2, reports.size)
        assertFalse(reports[0].isBestValue)
        assertTrue(reports[1].isBestValue)
        assertEquals(30.0, reports[1].bonusPercent, 0.1)
    }

    @Test
    fun collabSplit_sumsExactlyToTotal() {
        val s = CreatorCommerce20Math.calculateCollabSplit(1000.0, platformPercent = 15.0, creatorAShareOfNetPercent = 33.3)
        assertEquals(1000.0, s.platformFeeInr + s.creatorAInr + s.creatorBInr, 0.001)
        assertEquals(150.0, s.platformFeeInr, 0.01)
    }

    @Test
    fun autoModMatcher_detectsBannedKeywords() {
        val res = CreatorCommerce20Math.checkAutoModComment(
            "Check free crypto scam link now!",
            listOf("scam", "spammer", "badword")
        )
        assertTrue(res.flagged)
        assertEquals(listOf("scam"), res.matchedKeywords)
        assertFalse(CreatorCommerce20Math.checkAutoModComment("Nice reel bhai!", listOf("scam")).flagged)
    }

    @Test
    fun milestoneScript_supportsHinglishAndEnglish() {
        assertTrue(CreatorCommerce20Math.generateMilestoneScript("10K", "Riya", true).contains("shukriya"))
        assertTrue(CreatorCommerce20Math.generateMilestoneScript("10K", "Riya", false).contains("milestone unlocked"))
    }

    @Test
    fun reelTitleAbTester_picksStrongerHook() {
        val cmp = CreatorCommerce20Math.compareReelTitles(
            "vlog",
            "5 Secret Editing Tips to Boost Reel Views Fast?"
        )
        assertEquals("B", cmp.winner)
        assertTrue(cmp.b.score > cmp.a.score)
    }

    @Test
    fun seoKeywordDensityAndSlug_stripStopWords() {
        val stats = CreatorCommerce20Math.analyzeKeywordDensity("Travel reel for travel tips in Goa and travel guide")
        assertEquals("travel", stats.first().word)
        assertEquals(3, stats.first().count)

        val slug = CreatorCommerce20Math.generateSeoSlug("The Best Guide for Reels Growth in India")
        assertEquals("best-guide-reels-growth-india", slug)
    }

    @Test
    fun cleanAndSortLines_deduplicatesAndFormatsHandles() {
        val res = CreatorCommerce20Math.cleanAndSortLines("bob\n@Alice\nBOB\ncharlie", sortAsc = true, ensureAtPrefix = true)
        assertEquals(1, res.removedCount)
        assertEquals(listOf("@Alice", "@bob", "@charlie"), res.cleanedLines)
    }

    @Test
    fun threadSplitter_splitsAtWordBoundaryWithCounters() {
        val text = (1..30).joinToString(" ") { "socialindia$it" }
        val parts = CreatorCommerce20Math.splitIntoThread(text, maxCharsPerPost = 100)
        assertTrue(parts.size >= 3)
        assertTrue(parts.first().endsWith("(1/${parts.size})"))
        assertTrue(parts.last().endsWith("(${parts.size}/${parts.size})"))
    }

    @Test
    fun fdRdSalaryAndFuelCalculators_returnExpectedValues() {
        val fd = CreatorCommerce20Math.calculateFdMaturity(100_000.0, 7.0, 1.0)
        assertTrue(fd.maturityInr in 107_180.0..107_190.0)

        val rd = CreatorCommerce20Math.calculateRdMaturity(5_000.0, 6.5, 12)
        assertEquals(60_000.0, rd.investedInr, 0.01)
        assertTrue(rd.interestInr > 1_800.0)

        val sal = CreatorCommerce20Math.estimateIndianSalaryInHand(1_200_000.0, includePf = true)
        assertEquals(0.0, sal.annualTaxWithCessInr, 0.01)
        assertTrue(sal.monthlyInHandInr > 95_000.0)

        val fuel = CreatorCommerce20Math.calculateFuelTrip(200.0, 20.0, 100.0, 4)
        assertEquals(10.0, fuel.litersNeeded, 0.01)
        assertEquals(1000.0, fuel.totalCostInr, 0.01)
        assertEquals(250.0, fuel.costPerRiderInr, 0.01)
    }

    @Test
    fun indianWordsAndStopwatchFormatting_matchSpec() {
        assertEquals("Zero", CreatorCommerce20Math.numberToIndianWords(0))
        assertEquals("One Lakh Twenty Five Thousand Three Hundred Four", CreatorCommerce20Math.numberToIndianWords(125_304))
        assertEquals("Two Crore Five Lakh", CreatorCommerce20Math.numberToIndianWords(20_500_000))
        assertEquals("01:05.09", CreatorCommerce20Math.formatStopwatchMs(65_090L))
    }
}
