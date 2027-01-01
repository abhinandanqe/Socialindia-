package com.example.utils

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder
import java.util.Locale
import java.util.UUID
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Pure-JVM logic + models for the 20 new Social India v12.69 Creator Commerce,
 * Live & Community, Smart Content & SEO, and India Utility features.
 * Zero org.json or Android framework dependencies inside [CreatorCommerce20Math]
 * so every calculation is directly unit-testable on the JVM.
 */
object CreatorCommerce20Math {

    // ─── 1. UPI Payment Link Generator & Validator ───
    data class UpiLinkResult(
        val valid: Boolean,
        val uri: String,
        val error: String = ""
    )

    private val VPA_REGEX = Regex("^[a-zA-Z0-9._-]{2,256}@[a-zA-Z]{2,64}$")

    fun buildUpiLink(
        vpa: String,
        payeeName: String,
        amountInr: Double?,
        note: String = ""
    ): UpiLinkResult {
        val cleanVpa = vpa.trim()
        if (!VPA_REGEX.matches(cleanVpa)) {
            return UpiLinkResult(false, "", "Enter a valid UPI ID (e.g. name@upi or phone@ybl)")
        }
        val cleanName = payeeName.trim().ifEmpty { "Social India Creator" }
        if (amountInr != null && (amountInr.isNaN() || amountInr <= 0.0 || amountInr > 100_000.0)) {
            return UpiLinkResult(false, "", "Amount must be between ₹1 and ₹1,00,000")
        }
        val enc = { s: String -> URLEncoder.encode(s, "UTF-8").replace("+", "%20") }
        val sb = StringBuilder("upi://pay?pa=").append(enc(cleanVpa))
            .append("&pn=").append(enc(cleanName))
        if (amountInr != null) {
            sb.append("&am=").append(String.format(Locale.US, "%.2f", amountInr))
        }
        sb.append("&cu=INR")
        if (note.isNotBlank()) {
            sb.append("&tn=").append(enc(note.trim().take(60)))
        }
        return UpiLinkResult(true, sb.toString())
    }

    // ─── 2. Creator Payment Invoice Text Builder ───
    data class InvoiceLineItem(val title: String, val qty: Int, val unitPriceInr: Double)

    data class InvoiceResult(
        val subtotalInr: Double,
        val gstInr: Double,
        val tdsInr: Double,
        val netPayableInr: Double,
        val formattedText: String
    )

    fun buildInvoice(
        invoiceNumber: String,
        creatorName: String,
        clientName: String,
        upiId: String,
        items: List<InvoiceLineItem>,
        gstPercent: Double = 0.0,
        tdsPercent: Double = 0.0,
        dateLabel: String = ""
    ): InvoiceResult {
        val validItems = items.filter { it.title.isNotBlank() && it.qty > 0 && it.unitPriceInr >= 0.0 }
        val subtotal = round2(validItems.sumOf { it.qty * it.unitPriceInr })
        val safeGst = gstPercent.coerceIn(0.0, 28.0)
        val safeTds = tdsPercent.coerceIn(0.0, 20.0)
        val gst = round2(subtotal * (safeGst / 100.0))
        val tds = round2(subtotal * (safeTds / 100.0))
        val net = round2((subtotal + gst - tds).coerceAtLeast(0.0))

        val invNo = invoiceNumber.trim().ifEmpty { "SI-INV-001" }
        val sb = StringBuilder()
        sb.appendLine("INVOICE #$invNo")
        if (dateLabel.isNotBlank()) sb.appendLine("Date: $dateLabel")
        sb.appendLine("From: ${creatorName.trim().ifEmpty { "Social India Creator" }}")
        sb.appendLine("To: ${clientName.trim().ifEmpty { "Brand / Client" }}")
        sb.appendLine("────────────────────────")
        if (validItems.isEmpty()) {
            sb.appendLine("(No line items)")
        } else {
            validItems.forEachIndexed { idx, item ->
                val lineTotal = round2(item.qty * item.unitPriceInr)
                sb.appendLine("${idx + 1}. ${item.title.trim()} (${item.qty} x ₹${fmt2(item.unitPriceInr)}) = ₹${fmt2(lineTotal)}")
            }
        }
        sb.appendLine("────────────────────────")
        sb.appendLine("Subtotal: ₹${fmt2(subtotal)}")
        if (safeGst > 0.0) sb.appendLine("GST (${fmt1(safeGst)}%): +₹${fmt2(gst)}")
        if (safeTds > 0.0) sb.appendLine("TDS (${fmt1(safeTds)}%): -₹${fmt2(tds)}")
        sb.appendLine("Net Payable: ₹${fmt2(net)}")
        sb.appendLine("In Words: ${numberToIndianWords(net.roundToLong())} Rupees Only")
        if (upiId.isNotBlank()) sb.appendLine("Pay via UPI: ${upiId.trim()}")
        return InvoiceResult(subtotal, gst, tds, net, sb.toString().trimEnd())
    }

    // ─── 3. TDS Section 194C / 194J Calculator ───
    data class TdsResult(
        val section: String,
        val grossInr: Double,
        val ratePercent: Double,
        val tdsAmountInr: Double,
        val netPayoutInr: Double
    )

    fun calculateTds(grossInr: Double, section: String, panAvailable: Boolean = true): TdsResult {
        val safeGross = grossInr.coerceAtLeast(0.0)
        val normSection = section.trim().uppercase(Locale.US)
        val rate = when {
            !panAvailable -> 20.0
            normSection == "194C_IND" -> 1.0
            normSection == "194C_CO" -> 2.0
            else -> 10.0 // 194J professional/creator fees
        }
        val tds = round2(safeGross * (rate / 100.0))
        val net = round2((safeGross - tds).coerceAtLeast(0.0))
        return TdsResult(normSection.ifEmpty { "194J" }, round2(safeGross), rate, tds, net)
    }

    // ─── 4. Coin ↔ INR Bundle Value & Bonus % Comparator ───
    data class CoinBundle(
        val label: String,
        val priceInr: Double,
        val baseCoins: Long,
        val bonusCoins: Long
    )

    data class CoinBundleReport(
        val label: String,
        val totalCoins: Long,
        val costPer100CoinsInr: Double,
        val bonusPercent: Double,
        val isBestValue: Boolean
    )

    fun compareCoinBundles(bundles: List<CoinBundle>): List<CoinBundleReport> {
        val valid = bundles.filter { it.priceInr > 0.0 && (it.baseCoins + it.bonusCoins) > 0L }
        if (valid.isEmpty()) return emptyList()
        val raw = valid.map { b ->
            val total = b.baseCoins + b.bonusCoins
            val cost100 = round2((b.priceInr / total.toDouble()) * 100.0)
            val bonusPct = if (b.baseCoins > 0L) round1((b.bonusCoins.toDouble() / b.baseCoins.toDouble()) * 100.0) else 0.0
            Triple(b.label, total, cost100 to bonusPct)
        }
        val minCost = raw.minOf { it.third.first }
        return raw.map { (label, total, metrics) ->
            CoinBundleReport(
                label = label,
                totalCoins = total,
                costPer100CoinsInr = metrics.first,
                bonusPercent = metrics.second,
                isBestValue = metrics.first == minCost
            )
        }
    }

    // ─── 5. 3-Way Collab Commission & Split Calculator ───
    data class CollabSplitResult(
        val totalInr: Double,
        val platformFeeInr: Double,
        val creatorAInr: Double,
        val creatorBInr: Double,
        val platformPercent: Double,
        val creatorAPercent: Double,
        val creatorBPercent: Double
    )

    fun calculateCollabSplit(
        totalInr: Double,
        platformPercent: Double,
        creatorAShareOfNetPercent: Double
    ): CollabSplitResult {
        val safeTotal = round2(totalInr.coerceAtLeast(0.0))
        val pPct = platformPercent.coerceIn(0.0, 80.0)
        val aNetPct = creatorAShareOfNetPercent.coerceIn(0.0, 100.0)
        val platformInr = round2(safeTotal * (pPct / 100.0))
        val netPool = round2((safeTotal - platformInr).coerceAtLeast(0.0))
        val creatorA = round2(netPool * (aNetPct / 100.0))
        val creatorB = round2((netPool - creatorA).coerceAtLeast(0.0))
        val aTotalPct = if (safeTotal > 0.0) round1((creatorA / safeTotal) * 100.0) else 0.0
        val bTotalPct = if (safeTotal > 0.0) round1((creatorB / safeTotal) * 100.0) else 0.0
        return CollabSplitResult(safeTotal, platformInr, creatorA, creatorB, round1(pPct), aTotalPct, bTotalPct)
    }

    // ─── 8. Auto-Mod Keyword Tester ───
    data class ModerationResult(
        val flagged: Boolean,
        val matchedKeywords: List<String>
    )

    fun checkAutoModComment(comment: String, blocklist: List<String>): ModerationResult {
        val text = comment.lowercase(Locale.US)
        if (text.isBlank() || blocklist.isEmpty()) return ModerationResult(false, emptyList())
        val matched = blocklist
            .map { it.trim().lowercase(Locale.US) }
            .filter { it.isNotEmpty() }
            .distinct()
            .filter { word ->
                if (word.contains(' ')) text.contains(word)
                else Regex("\\b${Regex.escape(word)}\\b").containsMatchIn(text) || (word.length >= 4 && text.contains(word))
            }
        return ModerationResult(matched.isNotEmpty(), matched)
    }

    // ─── 10. Milestone Celebration Shoutout Script Generator ───
    fun generateMilestoneScript(milestone: String, creatorName: String, hinglish: Boolean): String {
        val name = creatorName.trim().ifEmpty { "fam" }
        val ms = milestone.trim().ifEmpty { "1K" }
        return if (hinglish) {
            "Dil se shukriya! Aaj humne $ms followers cross kar liye on Social India! " +
                "Har like, comment aur share ne mujhe yeh takat di. Aap sab mere $name parivaar ho — " +
                "comment mein batao next reel kis topic par chahiye! ❤️🔥 #$ms #SocialIndia #ThankYou"
        } else {
            "Huge milestone unlocked — we just hit $ms on Social India! " +
                "Every view, comment, and share made this possible. Thank you for being part of the $name community! " +
                "Drop your next video request below. ❤️🚀 #$ms #CreatorMilestone #SocialIndia"
        }
    }

    // ─── 11. Reel Title A/B Tester Scorer ───
    data class TitleScore(
        val title: String,
        val score: Int,
        val tips: List<String>
    )

    data class TitleComparison(
        val a: TitleScore,
        val b: TitleScore,
        val winner: String // "A", "B", or "TIE"
    )

    private val POWER_WORDS = setOf(
        "secret", "free", "best", "proven", "stop", "mistake", "mistakes", "truth",
        "viral", "easy", "fast", "hack", "hacks", "guide", "new", "live",
        "kaise", "sach", "zaroor", "shandaar", "jugaad", "paisa", "dhamaka", "trick", "tips", "top"
    )

    fun scoreReelTitle(raw: String): TitleScore {
        val t = raw.trim()
        if (t.isEmpty()) return TitleScore("", 0, listOf("Write a short hook title (28–65 chars)"))
        var pts = 0
        val tips = mutableListOf<String>()

        when (t.length) {
            in 28..65 -> pts += 35
            in 15..27 -> { pts += 22; tips += "Slightly short — add context or outcome" }
            in 66..95 -> { pts += 22; tips += "Trim under 65 chars for crisp hook preview" }
            else -> { pts += 10; tips += "Ideal length is 28–65 characters" }
        }
        if (t.any { it.isDigit() }) pts += 18 else tips += "Add a number (e.g. '3 tips', '₹500')"
        if (t.contains("?") || t.contains("!")) pts += 15 else tips += "Use '?' for curiosity or '!' for punch"

        val words = t.lowercase(Locale.US).split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }
        val powerHits = words.count { it in POWER_WORDS }
        if (powerHits >= 1) pts += 20 else tips += "Include a power word (e.g. 'secret', 'tips', 'kaise')"

        val hasUpperShout = words.any { it.length >= 4 && t.contains(it.uppercase(Locale.US)) }
        if (!hasUpperShout) pts += 12 else tips += "Avoid all-caps words — mixed case reads cleaner"

        return TitleScore(t, pts.coerceIn(0, 100), tips.take(3))
    }

    fun compareReelTitles(a: String, b: String): TitleComparison {
        val sa = scoreReelTitle(a)
        val sb = scoreReelTitle(b)
        val winner = when {
            sa.score > sb.score -> "A"
            sb.score > sa.score -> "B"
            else -> "TIE"
        }
        return TitleComparison(sa, sb, winner)
    }

    // ─── 12. SEO Keyword Density Analyzer ───
    data class KeywordStat(val word: String, val count: Int, val densityPercent: Double)

    private val STOP_WORDS = setOf(
        "the", "is", "in", "at", "of", "on", "and", "a", "an", "to", "for", "with", "that", "this",
        "it", "as", "are", "was", "were", "be", "been", "by", "from", "or", "but", "not", "you",
        "your", "me", "my", "we", "our", "he", "she", "they", "their", "so", "if", "can", "will",
        "just", "have", "has", "had", "do", "does", "did", "hai", "hain", "ka", "ki", "ke", "ko",
        "se", "me", "mein", "par", "aur", "ye", "yeh", "wo", "woh", "bhi", "to", "toh", "hi", "na"
    )

    fun analyzeKeywordDensity(text: String, topN: Int = 8): List<KeywordStat> {
        val tokens = text.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.length >= 2 }
        if (tokens.isEmpty()) return emptyList()
        val total = tokens.size.toDouble()
        return tokens
            .filter { it !in STOP_WORDS }
            .groupingBy { it }
            .eachCount()
            .entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(topN.coerceAtLeast(1))
            .map { KeywordStat(it.key, it.value, round1((it.value / total) * 100.0)) }
    }

    // ─── 13. Stop-Word Remover & Clean SEO URL Slug Generator ───
    fun generateSeoSlug(title: String, maxLength: Int = 60): String {
        val words = title.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() && it !in STOP_WORDS }
        val raw = if (words.isNotEmpty()) words.joinToString("-") else title.lowercase(Locale.US)
            .split(Regex("[^a-z0-9]+")).filter { it.isNotBlank() }.joinToString("-")
        return raw.take(maxLength.coerceAtLeast(8)).trim('-')
    }

    // ─── 14. Duplicate Line / @handle Cleaner & A→Z Sorter ───
    data class DedupeResult(
        val cleanedLines: List<String>,
        val removedCount: Int,
        val outputText: String
    )

    fun cleanAndSortLines(raw: String, sortAsc: Boolean = true, ensureAtPrefix: Boolean = false): DedupeResult {
        val nonBlank = raw.lines().map { it.trim() }.filter { it.isNotEmpty() }
        val seen = LinkedHashSet<String>()
        val result = mutableListOf<String>()
        for (line in nonBlank) {
            val formatted = if (ensureAtPrefix && !line.startsWith("@")) "@$line" else line
            val key = formatted.lowercase(Locale.US)
            if (seen.add(key)) {
                result.add(formatted)
            }
        }
        val finalList = if (sortAsc) result.sortedBy { it.lowercase(Locale.US) } else result
        return DedupeResult(finalList, nonBlank.size - finalList.size, finalList.joinToString("\n"))
    }

    // ─── 15. Multi-Post Thread Splitter ───
    fun splitIntoThread(raw: String, maxCharsPerPost: Int = 220): List<String> {
        val words = raw.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
        if (words.isEmpty()) return emptyList()
        val budget = (maxCharsPerPost.coerceIn(40, 2000) - 8).coerceAtLeast(24) // reserve for " (10/10)"
        val chunks = mutableListOf<String>()
        val current = StringBuilder()
        fun appendLongWord(word: String) {
            val parts = word.chunked(budget)
            parts.forEachIndexed { i, part ->
                if (i < parts.lastIndex) chunks.add(part) else current.append(part)
            }
        }
        for (w in words) {
            if (current.isEmpty()) {
                if (w.length <= budget) current.append(w) else appendLongWord(w)
            } else if (current.length + 1 + w.length <= budget) {
                current.append(' ').append(w)
            } else {
                chunks.add(current.toString())
                current.setLength(0)
                if (w.length <= budget) current.append(w) else appendLongWord(w)
            }
        }
        if (current.isNotEmpty()) chunks.add(current.toString())
        if (chunks.size == 1) return chunks
        return chunks.mapIndexed { idx, body -> "$body (${idx + 1}/${chunks.size})" }
    }

    // ─── 16. FD / RD Quarterly-Compounding INR Maturity Calculator ───
    data class DepositMaturityResult(
        val investedInr: Double,
        val interestInr: Double,
        val maturityInr: Double
    )

    fun calculateFdMaturity(principalInr: Double, annualRatePercent: Double, years: Double): DepositMaturityResult {
        val p = principalInr.coerceAtLeast(0.0)
        val r = (annualRatePercent.coerceIn(0.0, 25.0)) / 100.0
        val t = years.coerceIn(0.0, 40.0)
        val maturity = p * (1.0 + r / 4.0).pow(4.0 * t)
        val interest = (maturity - p).coerceAtLeast(0.0)
        return DepositMaturityResult(round2(p), round2(interest), round2(maturity))
    }

    fun calculateRdMaturity(monthlyInr: Double, annualRatePercent: Double, months: Int): DepositMaturityResult {
        val p = monthlyInr.coerceAtLeast(0.0)
        val n = months.coerceIn(0, 480)
        val r = (annualRatePercent.coerceIn(0.0, 25.0)) / 100.0
        var maturity = 0.0
        for (i in 0 until n) {
            val remainingYears = (n - i) / 12.0
            maturity += p * (1.0 + r / 4.0).pow(4.0 * remainingYears)
        }
        val invested = p * n
        return DepositMaturityResult(round2(invested), round2((maturity - invested).coerceAtLeast(0.0)), round2(maturity))
    }

    // ─── 17. Salary In-Hand Estimator (India New Regime FY) ───
    data class SalaryBreakdown(
        val annualGrossInr: Double,
        val annualTaxableInr: Double,
        val annualTaxWithCessInr: Double,
        val annualEmployeePfInr: Double,
        val monthlyInHandInr: Double
    )

    fun estimateIndianSalaryInHand(annualGrossInr: Double, includePf: Boolean = true): SalaryBreakdown {
        val gross = annualGrossInr.coerceAtLeast(0.0)
        val stdDeduction = 75_000.0
        val taxable = (gross - stdDeduction).coerceAtLeast(0.0)
        // New Regime slab tax with ₹12L taxable rebate awareness (FY 2025-26/26-27 rough estimator)
        var rawTax = 0.0
        if (taxable > 1_200_000.0) {
            val slabs = listOf(
                400_000.0 to 0.0,
                400_000.0 to 0.05,
                400_000.0 to 0.10,
                400_000.0 to 0.15,
                400_000.0 to 0.20,
                400_000.0 to 0.25,
                Double.MAX_VALUE to 0.30
            )
            var rem = taxable
            for ((width, rate) in slabs) {
                if (rem <= 0.0) break
                val slice = minOf(rem, width)
                rawTax += slice * rate
                rem -= slice
            }
            // Marginal relief near ₹12L threshold
            val excessOver12L = taxable - 1_200_000.0
            if (rawTax > excessOver12L) rawTax = excessOver12L
        }
        val taxWithCess = round2(rawTax * 1.04)
        // Standard 12% PF capped on ₹15k/mo basic estimate (₹21,600/yr max statutory)
        val annualPf = if (includePf && gross > 0.0) round2(minOf(21_600.0, gross * 0.40 * 0.12)) else 0.0
        val monthlyInHand = round2(((gross - taxWithCess - annualPf).coerceAtLeast(0.0)) / 12.0)
        return SalaryBreakdown(round2(gross), round2(taxable), taxWithCess, annualPf, monthlyInHand)
    }

    // ─── 18. Fuel Cost & Road-Trip Split Calculator ───
    data class FuelTripResult(
        val litersNeeded: Double,
        val totalCostInr: Double,
        val costPerRiderInr: Double,
        val costPerKmInr: Double
    )

    fun calculateFuelTrip(distanceKm: Double, mileageKmPerL: Double, fuelPricePerL: Double, riders: Int): FuelTripResult {
        val dist = distanceKm.coerceAtLeast(0.0)
        val eff = mileageKmPerL.coerceAtLeast(0.5)
        val price = fuelPricePerL.coerceAtLeast(0.0)
        val people = riders.coerceAtLeast(1)
        val liters = round2(dist / eff)
        val total = round2(liters * price)
        val perRider = round2(total / people.toDouble())
        val perKm = if (dist > 0.0) round2(total / dist) else 0.0
        return FuelTripResult(liters, total, perRider, perKm)
    }

    // ─── 19. Number → Indian Words Converter (Thousand / Lakh / Crore) ───
    private val ONES = arrayOf(
        "", "One", "Two", "Three", "Four", "Five", "Six", "Seven", "Eight", "Nine",
        "Ten", "Eleven", "Twelve", "Thirteen", "Fourteen", "Fifteen", "Sixteen",
        "Seventeen", "Eighteen", "Nineteen"
    )
    private val TENS = arrayOf(
        "", "", "Twenty", "Thirty", "Forty", "Fifty", "Sixty", "Seventy", "Eighty", "Ninety"
    )

    private fun twoDigitWords(n: Int): String = when {
        n <= 0 -> ""
        n < 20 -> ONES[n]
        else -> (TENS[n / 10] + if (n % 10 != 0) " ${ONES[n % 10]}" else "")
    }

    private fun threeDigitWords(n: Int): String = buildString {
        val h = n / 100
        val rem = n % 100
        if (h > 0) append("${ONES[h]} Hundred")
        if (rem > 0) {
            if (isNotEmpty()) append(' ')
            append(twoDigitWords(rem))
        }
    }

    fun numberToIndianWords(number: Long): String {
        if (number == 0L) return "Zero"
        if (number < 0L) return "Minus ${numberToIndianWords(-number)}"
        var n = number
        val parts = mutableListOf<String>()

        val crore = (n / 10_000_000L).toInt()
        n %= 10_000_000L
        val lakh = (n / 100_000L).toInt()
        n %= 100_000L
        val thousand = (n / 1_000L).toInt()
        n %= 1_000L
        val rest = n.toInt()

        if (crore > 0) parts += "${numberToIndianWords(crore.toLong())} Crore"
        if (lakh > 0) parts += "${twoDigitWords(lakh)} Lakh"
        if (thousand > 0) parts += "${twoDigitWords(thousand)} Thousand"
        if (rest > 0) parts += threeDigitWords(rest)
        return parts.joinToString(" ")
    }

    // ─── 20. Stopwatch Formatter ───
    fun formatStopwatchMs(elapsedMs: Long): String {
        val safe = elapsedMs.coerceAtLeast(0L)
        val totalSec = safe / 1000L
        val mins = totalSec / 60L
        val secs = totalSec % 60L
        val centis = (safe % 1000L) / 10L
        return String.format(Locale.US, "%02d:%02d.%02d", mins, secs, centis)
    }

    private fun round1(v: Double): Double = (v * 10.0).roundToInt() / 10.0
    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
    private fun fmt1(v: Double): String = String.format(Locale.US, "%.1f", v)
    private fun fmt2(v: Double): String = String.format(Locale.US, "%.2f", v)
}

// ─── Persistent Models for Live & Community Features (6–9) ───
data class LiveCueItem(
    val id: String = UUID.randomUUID().toString(),
    val title: String,
    val minutes: Int,
    val done: Boolean = false
)

data class CannedReplyItem(
    val id: String = UUID.randomUUID().toString(),
    val label: String,
    val text: String
)

object CreatorCommerce20Store {
    private const val PREFS = "social_india_commerce20_v1"
    private const val KEY_CUES = "live_cues"
    private const val KEY_TIP_GOAL_TARGET = "tip_goal_target"
    private const val KEY_TIP_GOAL_CURRENT = "tip_goal_current"
    private const val KEY_AUTOMOD = "automod_words"
    private const val KEY_FAQS = "canned_faqs"

    @Volatile private var prefs: SharedPreferences? = null

    private val _cues = MutableStateFlow<List<LiveCueItem>>(emptyList())
    val cues: StateFlow<List<LiveCueItem>> = _cues.asStateFlow()

    private val _tipGoalTarget = MutableStateFlow(1000.0)
    val tipGoalTarget: StateFlow<Double> = _tipGoalTarget.asStateFlow()

    private val _tipGoalCurrent = MutableStateFlow(0.0)
    val tipGoalCurrent: StateFlow<Double> = _tipGoalCurrent.asStateFlow()

    private val _blocklist = MutableStateFlow<List<String>>(emptyList())
    val blocklist: StateFlow<List<String>> = _blocklist.asStateFlow()

    private val _faqs = MutableStateFlow<List<CannedReplyItem>>(emptyList())
    val faqs: StateFlow<List<CannedReplyItem>> = _faqs.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = sp
        _cues.value = loadCues(sp)
        _tipGoalTarget.value = sp.getFloat(KEY_TIP_GOAL_TARGET, 1000f).toDouble().coerceAtLeast(10.0)
        _tipGoalCurrent.value = sp.getFloat(KEY_TIP_GOAL_CURRENT, 0f).toDouble().coerceAtLeast(0.0)
        _blocklist.value = loadStrings(sp, KEY_AUTOMOD)
        _faqs.value = loadFaqs(sp)
    }

    // Cue checklist CRUD
    fun addCue(title: String, minutes: Int) {
        val clean = title.trim()
        if (clean.isEmpty()) return
        val next = _cues.value + LiveCueItem(title = clean, minutes = minutes.coerceIn(1, 180))
        _cues.value = next
        persistCues(next)
    }

    fun toggleCue(id: String) {
        val next = _cues.value.map { if (it.id == id) it.copy(done = !it.done) else it }
        _cues.value = next
        persistCues(next)
    }

    fun deleteCue(id: String) {
        val next = _cues.value.filterNot { it.id == id }
        _cues.value = next
        persistCues(next)
    }

    // Tip Goal Thermometer
    fun setTipGoalTarget(amountInr: Double) {
        val safe = amountInr.coerceIn(10.0, 10_000_000.0)
        _tipGoalTarget.value = safe
        prefs?.edit()?.putFloat(KEY_TIP_GOAL_TARGET, safe.toFloat())?.apply()
    }

    fun addTipGoalProgress(deltaInr: Double) {
        val next = (_tipGoalCurrent.value + deltaInr).coerceAtLeast(0.0)
        _tipGoalCurrent.value = next
        prefs?.edit()?.putFloat(KEY_TIP_GOAL_CURRENT, next.toFloat())?.apply()
    }

    fun resetTipGoal() {
        _tipGoalCurrent.value = 0.0
        prefs?.edit()?.putFloat(KEY_TIP_GOAL_CURRENT, 0f)?.apply()
    }

    // Auto-Mod Keyword Blocklist
    fun addBannedWord(word: String) {
        val clean = word.trim().lowercase(Locale.US)
        if (clean.isEmpty() || _blocklist.value.any { it.equals(clean, ignoreCase = true) }) return
        val next = _blocklist.value + clean
        _blocklist.value = next
        saveStrings(KEY_AUTOMOD, next)
    }

    fun removeBannedWord(word: String) {
        val next = _blocklist.value.filterNot { it.equals(word, ignoreCase = true) }
        _blocklist.value = next
        saveStrings(KEY_AUTOMOD, next)
    }

    // FAQ / Canned Bio Replies
    fun addFaq(label: String, text: String) {
        val cleanL = label.trim()
        val cleanT = text.trim()
        if (cleanL.isEmpty() || cleanT.isEmpty()) return
        val next = _faqs.value + CannedReplyItem(label = cleanL, text = cleanT)
        _faqs.value = next
        persistFaqs(next)
    }

    fun deleteFaq(id: String) {
        val next = _faqs.value.filterNot { it.id == id }
        _faqs.value = next
        persistFaqs(next)
    }

    private fun saveStrings(key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs?.edit()?.putString(key, arr.toString())?.apply()
    }

    private fun loadStrings(sp: SharedPreferences, key: String): List<String> = runCatching {
        val raw = sp.getString(key, null) ?: return@runCatching emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { arr.optString(it) }.filter { it.isNotBlank() }
    }.getOrDefault(emptyList())

    private fun persistCues(list: List<LiveCueItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("title", it.title).put("minutes", it.minutes).put("done", it.done))
        }
        prefs?.edit()?.putString(KEY_CUES, arr.toString())?.apply()
    }

    private fun loadCues(sp: SharedPreferences): List<LiveCueItem> = runCatching {
        val raw = sp.getString(KEY_CUES, null) ?: return@runCatching emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            LiveCueItem(
                id = o.optString("id", UUID.randomUUID().toString()),
                title = o.optString("title"),
                minutes = o.optInt("minutes", 5),
                done = o.optBoolean("done", false)
            )
        }.filter { it.title.isNotBlank() }
    }.getOrDefault(emptyList())

    private fun persistFaqs(list: List<CannedReplyItem>) {
        val arr = JSONArray()
        list.forEach {
            arr.put(JSONObject().put("id", it.id).put("label", it.label).put("text", it.text))
        }
        prefs?.edit()?.putString(KEY_FAQS, arr.toString())?.apply()
    }

    private fun loadFaqs(sp: SharedPreferences): List<CannedReplyItem> = runCatching {
        val raw = sp.getString(KEY_FAQS, null) ?: return@runCatching emptyList()
        val arr = JSONArray(raw)
        List(arr.length()) { i ->
            val o = arr.getJSONObject(i)
            CannedReplyItem(
                id = o.optString("id", UUID.randomUUID().toString()),
                label = o.optString("label"),
                text = o.optString("text")
            )
        }.filter { it.label.isNotBlank() && it.text.isNotBlank() }
    }.getOrDefault(emptyList())
}
