package com.example.ui.components

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.utils.CreatorCommerce20Math
import com.example.utils.CreatorCommerce20Store
import kotlinx.coroutines.delay
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class Commerce20Tab(val label: String) {
    MONETIZE("Monetize (5)"),
    LIVE("Live & Mod (5)"),
    CONTENT("SEO & Text (5)"),
    INDIA("India Utils (5)")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatorCommerce20Sheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { CreatorCommerce20Store.init(context) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeTab by remember { mutableStateOf(Commerce20Tab.MONETIZE) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFF10B981), Color(0xFF0A84FF)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Payments, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("Commerce & Live Pro 20", fontSize = 18.5.sp, fontWeight = FontWeight.ExtraBold)
                        Text("20 new real tools • v12.69", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onDismiss) { Icon(Icons.Default.Close, contentDescription = "Close") }
            }

            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 8.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(Commerce20Tab.entries) { tab ->
                    val active = tab == activeTab
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (active) Color(0xFF10B981) else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { activeTab = tab }
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 13.dp, vertical = 7.dp)
                        )
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                when (activeTab) {
                    Commerce20Tab.MONETIZE -> item { MonetizeToolsSection() }
                    Commerce20Tab.LIVE -> item { LiveAndModSection() }
                    Commerce20Tab.CONTENT -> item { ContentSeoSection() }
                    Commerce20Tab.INDIA -> item { IndiaUtilitySection() }
                }
            }
        }
    }
}

@Composable
private fun C20Card(number: Int, title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF10B981).copy(alpha = 0.16f)) {
                    Text("#$number", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF059669), modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                    if (!subtitle.isNullOrBlank()) Text(subtitle, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            content()
        }
    }
}

@Composable
private fun C20ChipRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(options) { opt ->
            val sel = opt == selected
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (sel) Color(0xFF10B981) else MaterialTheme.colorScheme.surface,
                modifier = Modifier.clickable { onSelect(opt) }
            ) {
                Text(
                    opt,
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
        }
    }
}

private fun safeCopy(
    context: android.content.Context,
    clipboard: androidx.compose.ui.platform.ClipboardManager,
    text: String,
    label: String
) {
    runCatching { clipboard.setText(AnnotatedString(text)) }
        .onSuccess { Toast.makeText(context, "$label copied", Toast.LENGTH_SHORT).show() }
        .onFailure { Toast.makeText(context, "Unable to copy right now", Toast.LENGTH_SHORT).show() }
}

// ─── TAB 1: MONETIZATION & INVOICE (1–5) ───
@Composable
private fun MonetizeToolsSection() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var vpa by remember { mutableStateOf("") }
    var payee by remember { mutableStateOf("Social India Creator") }
    var upiAmt by remember { mutableStateOf("199") }
    var upiNote by remember { mutableStateOf("Creator support") }
    val upiResult = remember(vpa, payee, upiAmt, upiNote) {
        CreatorCommerce20Math.buildUpiLink(vpa, payee, upiAmt.toDoubleOrNull(), upiNote)
    }

    var invNo by remember { mutableStateOf("SI-2027-01") }
    var invCreator by remember { mutableStateOf("") }
    var invClient by remember { mutableStateOf("") }
    var invItem by remember { mutableStateOf("Sponsored Reel") }
    var invQty by remember { mutableStateOf("1") }
    var invRate by remember { mutableStateOf("5000") }
    var invGst by remember { mutableStateOf("18") }
    var invTds by remember { mutableStateOf("10") }
    val today = remember { SimpleDateFormat("dd MMM yyyy", Locale.US).format(Date()) }
    val invoice = remember(invNo, invCreator, invClient, vpa, invItem, invQty, invRate, invGst, invTds) {
        CreatorCommerce20Math.buildInvoice(
            invoiceNumber = invNo,
            creatorName = invCreator,
            clientName = invClient,
            upiId = vpa,
            items = listOf(CreatorCommerce20Math.InvoiceLineItem(invItem, invQty.toIntOrNull() ?: 1, invRate.toDoubleOrNull() ?: 0.0)),
            gstPercent = invGst.toDoubleOrNull() ?: 0.0,
            tdsPercent = invTds.toDoubleOrNull() ?: 0.0,
            dateLabel = today
        )
    }

    var tdsGross by remember { mutableStateOf("10000") }
    var tdsSec by remember { mutableStateOf("194J") }
    var panOk by remember { mutableStateOf(true) }
    val tdsRes = remember(tdsGross, tdsSec, panOk) {
        CreatorCommerce20Math.calculateTds(tdsGross.toDoubleOrNull() ?: 0.0, tdsSec, panOk)
    }

    var b1Price by remember { mutableStateOf("49") }
    var b1Coins by remember { mutableStateOf("50") }
    var b1Bonus by remember { mutableStateOf("0") }
    var b2Price by remember { mutableStateOf("499") }
    var b2Coins by remember { mutableStateOf("500") }
    var b2Bonus by remember { mutableStateOf("150") }
    val bundleReports = remember(b1Price, b1Coins, b1Bonus, b2Price, b2Coins, b2Bonus) {
        CreatorCommerce20Math.compareCoinBundles(
            listOf(
                CreatorCommerce20Math.CoinBundle("Pack A", b1Price.toDoubleOrNull() ?: 0.0, b1Coins.toLongOrNull() ?: 0L, b1Bonus.toLongOrNull() ?: 0L),
                CreatorCommerce20Math.CoinBundle("Pack B", b2Price.toDoubleOrNull() ?: 0.0, b2Coins.toLongOrNull() ?: 0L, b2Bonus.toLongOrNull() ?: 0L)
            )
        )
    }

    var collabTotal by remember { mutableStateOf("10000") }
    var platformPct by remember { mutableStateOf("15") }
    var creatorAPct by remember { mutableStateOf("50") }
    val collabRes = remember(collabTotal, platformPct, creatorAPct) {
        CreatorCommerce20Math.calculateCollabSplit(
            collabTotal.toDoubleOrNull() ?: 0.0,
            platformPct.toDoubleOrNull() ?: 15.0,
            creatorAPct.toDoubleOrNull() ?: 50.0
        )
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        C20Card(1, "UPI Payment Link Generator", "Build, validate, copy & launch a real upi://pay link") {
            OutlinedTextField(vpa, { vpa = it }, label = { Text("UPI ID (e.g. name@ybl)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(payee, { payee = it }, label = { Text("Name") }, singleLine = true, modifier = Modifier.weight(1.3f))
                OutlinedTextField(upiAmt, { upiAmt = it }, label = { Text("Amount ₹") }, singleLine = true, modifier = Modifier.weight(0.9f))
            }
            OutlinedTextField(upiNote, { upiNote = it }, label = { Text("Payment note") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (vpa.isNotBlank()) {
                Text(
                    if (upiResult.valid) upiResult.uri else upiResult.error,
                    fontSize = 11.5.sp,
                    color = if (upiResult.valid) Color(0xFF059669) else MaterialTheme.colorScheme.error
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { safeCopy(context, clipboard, upiResult.uri, "UPI link") },
                    enabled = upiResult.valid,
                    modifier = Modifier.weight(1f)
                ) { Text("Copy Link") }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(upiResult.uri)).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            context.startActivity(intent)
                        }.onFailure {
                            Toast.makeText(context, "No UPI app found on this device", Toast.LENGTH_SHORT).show()
                        }
                    },
                    enabled = upiResult.valid,
                    modifier = Modifier.weight(1f)
                ) { Text("Open UPI") }
            }
        }

        C20Card(2, "Creator Payment Invoice Builder", "Numbered receipt with GST, TDS & INR words") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(invNo, { invNo = it }, label = { Text("Invoice #") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(invCreator, { invCreator = it }, label = { Text("Creator") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(invClient, { invClient = it }, label = { Text("Client") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(invItem, { invItem = it }, label = { Text("Deliverable") }, singleLine = true, modifier = Modifier.weight(1.6f))
                OutlinedTextField(invQty, { invQty = it }, label = { Text("Qty") }, singleLine = true, modifier = Modifier.weight(0.6f))
                OutlinedTextField(invRate, { invRate = it }, label = { Text("Rate ₹") }, singleLine = true, modifier = Modifier.weight(0.9f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(invGst, { invGst = it }, label = { Text("GST %") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(invTds, { invTds = it }, label = { Text("TDS %") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface) {
                Text(invoice.formattedText, fontSize = 11.sp, modifier = Modifier.padding(10.dp))
            }
            Button(onClick = { safeCopy(context, clipboard, invoice.formattedText, "Invoice") }, modifier = Modifier.fillMaxWidth()) {
                Text("Copy Invoice Text")
            }
        }

        C20Card(3, "TDS Calculator (194C / 194J)", "Estimate tax deduction with or without PAN") {
            OutlinedTextField(tdsGross, { tdsGross = it }, label = { Text("Gross Payout ₹") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            C20ChipRow(listOf("194J", "194C_IND", "194C_CO"), tdsSec) { tdsSec = it }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = panOk, onCheckedChange = { panOk = it })
                Text(if (panOk) "PAN Available" else "No PAN (20% deduction)", fontSize = 12.5.sp)
            }
            Text(
                "Rate: ${tdsRes.ratePercent}% • TDS: ₹${tdsRes.tdsAmountInr} • Net Payout: ₹${tdsRes.netPayoutInr}",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp,
                color = Color(0xFF059669)
            )
        }

        C20Card(4, "Coin Bundle Value Comparator", "Spot the best ₹-per-100-coins pack instantly") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(b1Price, { b1Price = it }, label = { Text("A ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(b1Coins, { b1Coins = it }, label = { Text("A Coins") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(b1Bonus, { b1Bonus = it }, label = { Text("A Bonus") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(b2Price, { b2Price = it }, label = { Text("B ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(b2Coins, { b2Coins = it }, label = { Text("B Coins") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(b2Bonus, { b2Bonus = it }, label = { Text("B Bonus") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            bundleReports.forEach { rep ->
                Text(
                    "${rep.label}: ${rep.totalCoins} coins • ₹${rep.costPer100CoinsInr}/100 • +${rep.bonusPercent}% bonus" +
                        if (rep.isBestValue) "  ★ BEST" else "",
                    fontSize = 12.sp,
                    fontWeight = if (rep.isBestValue) FontWeight.ExtraBold else FontWeight.Normal,
                    color = if (rep.isBestValue) Color(0xFF059669) else MaterialTheme.colorScheme.onSurface
                )
            }
        }

        C20Card(5, "3-Way Collab Split Payout", "Platform fee + Creator A + Creator B exact split") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(collabTotal, { collabTotal = it }, label = { Text("Total ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(platformPct, { platformPct = it }, label = { Text("Plat %") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(creatorAPct, { creatorAPct = it }, label = { Text("A % Net") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text(
                "Platform: ₹${collabRes.platformFeeInr} (${collabRes.platformPercent}%) • " +
                    "Creator A: ₹${collabRes.creatorAInr} • Creator B: ₹${collabRes.creatorBInr}",
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp
            )
        }
    }
}

// ─── TAB 2: LIVE & COMMUNITY (6–10) ───
@Composable
private fun LiveAndModSection() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    val cues by CreatorCommerce20Store.cues.collectAsState()
    var cueTitle by remember { mutableStateOf("") }
    var cueMins by remember { mutableStateOf("5") }

    val target by CreatorCommerce20Store.tipGoalTarget.collectAsState()
    val current by CreatorCommerce20Store.tipGoalCurrent.collectAsState()
    var targetInput by remember { mutableStateOf(target.toInt().toString()) }
    var addAmtInput by remember { mutableStateOf("100") }

    val blocklist by CreatorCommerce20Store.blocklist.collectAsState()
    var bannedWordInput by remember { mutableStateOf("") }
    var testComment by remember { mutableStateOf("") }
    val modCheck = remember(testComment, blocklist) {
        CreatorCommerce20Math.checkAutoModComment(testComment, blocklist)
    }

    val faqs by CreatorCommerce20Store.faqs.collectAsState()
    var faqLabel by remember { mutableStateOf("") }
    var faqText by remember { mutableStateOf("") }

    var msMilestone by remember { mutableStateOf("10K") }
    var msCreator by remember { mutableStateOf("") }
    var msHinglish by remember { mutableStateOf(true) }
    val msScript = remember(msMilestone, msCreator, msHinglish) {
        CreatorCommerce20Math.generateMilestoneScript(msMilestone, msCreator, msHinglish)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        C20Card(6, "Live Run-of-Show Checklist", "Saved cues & remaining stream minutes") {
            val remMin = cues.filterNot { it.done }.sumOf { it.minutes }
            Text("Remaining: $remMin mins (${cues.count { it.done }}/${cues.size} done)", fontSize = 12.sp, color = Color(0xFF059669), fontWeight = FontWeight.Bold)
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(cueTitle, { cueTitle = it }, label = { Text("Segment title") }, singleLine = true, modifier = Modifier.weight(1.6f))
                OutlinedTextField(cueMins, { cueMins = it }, label = { Text("Min") }, singleLine = true, modifier = Modifier.weight(0.6f))
                Button(onClick = {
                    CreatorCommerce20Store.addCue(cueTitle, cueMins.toIntOrNull() ?: 5)
                    cueTitle = ""
                }) { Text("Add") }
            }
            cues.forEach { cue ->
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f).clickable { CreatorCommerce20Store.toggleCue(cue.id) },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Checkbox(checked = cue.done, onCheckedChange = { CreatorCommerce20Store.toggleCue(cue.id) })
                        Text(
                            "${cue.title} (${cue.minutes}m)",
                            textDecoration = if (cue.done) TextDecoration.LineThrough else TextDecoration.None,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontSize = 13.sp
                        )
                    }
                    IconButton(onClick = { CreatorCommerce20Store.deleteCue(cue.id) }) {
                        Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                    }
                }
            }
        }

        C20Card(7, "Super-Chat / Tip Goal Thermometer", "Track your live stream goal progress offline") {
            val pct = (current / target.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
            LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(6.dp)))
            Text(
                "₹${String.format(Locale.US, "%.0f", current)} / ₹${String.format(Locale.US, "%.0f", target)} (${(pct * 100).toInt()}%)",
                fontWeight = FontWeight.Bold,
                fontSize = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(targetInput, { targetInput = it }, label = { Text("Goal ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = {
                    targetInput.toDoubleOrNull()?.let { CreatorCommerce20Store.setTipGoalTarget(it) }
                }) { Text("Set Goal") }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(addAmtInput, { addAmtInput = it }, label = { Text("+ ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    addAmtInput.toDoubleOrNull()?.let { CreatorCommerce20Store.addTipGoalProgress(it) }
                }) { Text("Add") }
                TextButton(onClick = { CreatorCommerce20Store.resetTipGoal() }) { Text("Reset") }
            }
        }

        C20Card(8, "Auto-Mod Keyword Blocklist", "Manage banned words & test sample comments") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(bannedWordInput, { bannedWordInput = it }, label = { Text("Add banned word") }, singleLine = true, modifier = Modifier.weight(1f))
                Button(onClick = {
                    CreatorCommerce20Store.addBannedWord(bannedWordInput)
                    bannedWordInput = ""
                }) { Text("Block") }
            }
            if (blocklist.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(blocklist) { word ->
                        AssistChip(
                            onClick = { CreatorCommerce20Store.removeBannedWord(word) },
                            label = { Text("$word ✕", fontSize = 11.5.sp) }
                        )
                    }
                }
            }
            OutlinedTextField(testComment, { testComment = it }, label = { Text("Test a comment...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (testComment.isNotBlank()) {
                Text(
                    if (modCheck.flagged) "⚠ Flagged: ${modCheck.matchedKeywords.joinToString(", ")}" else "✓ Clean comment",
                    color = if (modCheck.flagged) MaterialTheme.colorScheme.error else Color(0xFF059669),
                    fontWeight = FontWeight.Bold,
                    fontSize = 12.5.sp
                )
            }
        }

        C20Card(9, "FAQ / Canned Bio Replies", "1-tap copy answers for DMs & brand inquiries") {
            OutlinedTextField(faqLabel, { faqLabel = it }, label = { Text("Short label (e.g. Pricing)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(faqText, { faqText = it }, label = { Text("Reply text") }, modifier = Modifier.fillMaxWidth())
            Button(onClick = {
                CreatorCommerce20Store.addFaq(faqLabel, faqText)
                faqLabel = ""
                faqText = ""
            }, modifier = Modifier.fillMaxWidth()) { Text("Save FAQ Reply") }
            faqs.forEach { faq ->
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(faq.label, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                            Text(faq.text, fontSize = 11.5.sp, maxLines = 2, overflow = TextOverflow.Ellipsis, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        IconButton(onClick = { safeCopy(context, clipboard, faq.text, faq.label) }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp))
                        }
                        IconButton(onClick = { CreatorCommerce20Store.deleteFaq(faq.id) }) {
                            Icon(Icons.Default.Delete, contentDescription = "Delete", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        C20Card(10, "Milestone Shoutout Script", "Ready-to-post Hinglish or English celebration") {
            C20ChipRow(listOf("100", "1K", "10K", "100K", "1M"), msMilestone) { msMilestone = it }
            OutlinedTextField(msCreator, { msCreator = it }, label = { Text("Your name / community") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = msHinglish, onCheckedChange = { msHinglish = it })
                Text(if (msHinglish) "Hinglish" else "English", fontSize = 12.5.sp)
            }
            Text(msScript, fontSize = 12.sp)
            Button(onClick = { safeCopy(context, clipboard, msScript, "Script") }, modifier = Modifier.fillMaxWidth()) { Text("Copy Script") }
        }
    }
}

// ─── TAB 3: SMART CONTENT & SEO (11–15) ───
@Composable
private fun ContentSeoSection() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var titleA by remember { mutableStateOf("") }
    var titleB by remember { mutableStateOf("") }
    val cmp = remember(titleA, titleB) { CreatorCommerce20Math.compareReelTitles(titleA, titleB) }

    var seoText by remember { mutableStateOf("") }
    val keywords = remember(seoText) { CreatorCommerce20Math.analyzeKeywordDensity(seoText) }

    var slugInput by remember { mutableStateOf("") }
    val slugOut = remember(slugInput) { CreatorCommerce20Math.generateSeoSlug(slugInput) }

    var rawLines by remember { mutableStateOf("") }
    var addAt by remember { mutableStateOf(false) }
    var sortAsc by remember { mutableStateOf(true) }
    val dedupeRes = remember(rawLines, addAt, sortAsc) {
        CreatorCommerce20Math.cleanAndSortLines(rawLines, sortAsc = sortAsc, ensureAtPrefix = addAt)
    }

    var threadInput by remember { mutableStateOf("") }
    var threadMax by remember { mutableStateOf("180") }
    val threadParts = remember(threadInput, threadMax) {
        CreatorCommerce20Math.splitIntoThread(threadInput, threadMax.toIntOrNull() ?: 180)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        C20Card(11, "Reel Title A/B Tester", "Compare two hooks side by side before posting") {
            OutlinedTextField(titleA, { titleA = it }, label = { Text("Title A") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(titleB, { titleB = it }, label = { Text("Title B") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (titleA.isNotBlank() || titleB.isNotBlank()) {
                Text("A: ${cmp.a.score}/100  •  B: ${cmp.b.score}/100  •  Winner: ${cmp.winner}", fontWeight = FontWeight.ExtraBold, color = Color(0xFF059669))
                val loserTips = if (cmp.winner == "A") cmp.b.tips else cmp.a.tips
                loserTips.forEach { Text("• $it", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }

        C20Card(12, "SEO Keyword Density Analyzer", "Top non-stop keywords & % share in your caption") {
            OutlinedTextField(seoText, { seoText = it }, label = { Text("Paste caption or blog text") }, modifier = Modifier.fillMaxWidth())
            keywords.forEach { kw ->
                Text("${kw.word}: ${kw.count}× (${kw.densityPercent}%)", fontSize = 12.sp)
            }
        }

        C20Card(13, "Stop-Word Cleaner & URL Slug", "Generates clean lowercase SEO slugs") {
            OutlinedTextField(slugInput, { slugInput = it }, label = { Text("Title to convert") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (slugOut.isNotEmpty()) {
                Text(slugOut, fontWeight = FontWeight.Bold, color = Color(0xFF0A84FF))
                Button(onClick = { safeCopy(context, clipboard, slugOut, "Slug") }, modifier = Modifier.fillMaxWidth()) { Text("Copy Slug") }
            }
        }

        C20Card(14, "Duplicate Line & @handle Cleaner", "Remove duplicates, normalize @ & sort A→Z") {
            OutlinedTextField(rawLines, { rawLines = it }, label = { Text("One item per line") }, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = addAt, onCheckedChange = { addAt = it })
                    Text("Prefix @", fontSize = 12.sp)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = sortAsc, onCheckedChange = { sortAsc = it })
                    Text("Sort A→Z", fontSize = 12.sp)
                }
            }
            if (rawLines.isNotBlank()) {
                Text("${dedupeRes.cleanedLines.size} unique • ${dedupeRes.removedCount} removed", fontSize = 12.sp, color = Color(0xFF059669), fontWeight = FontWeight.Bold)
                Text(dedupeRes.outputText, fontSize = 11.5.sp)
                Button(onClick = { safeCopy(context, clipboard, dedupeRes.outputText, "Cleaned list") }, modifier = Modifier.fillMaxWidth()) { Text("Copy Cleaned") }
            }
        }

        C20Card(15, "Multi-Post Thread Splitter", "Auto-splits long posts cleanly with (1/N) tags") {
            OutlinedTextField(threadMax, { threadMax = it }, label = { Text("Max chars per post") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(threadInput, { threadInput = it }, label = { Text("Paste long post text") }, modifier = Modifier.fillMaxWidth())
            threadParts.forEachIndexed { i, part ->
                Surface(shape = RoundedCornerShape(10.dp), color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(part, fontSize = 11.5.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { safeCopy(context, clipboard, part, "Part ${i + 1}") }) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }
    }
}

// ─── TAB 4: INDIA UTILITY & MATH PRO (16–20) ───
@Composable
private fun IndiaUtilitySection() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var isRd by remember { mutableStateOf(false) }
    var depAmt by remember { mutableStateOf("50000") }
    var depRate by remember { mutableStateOf("7.0") }
    var depTerm by remember { mutableStateOf("3") }
    val depRes = remember(isRd, depAmt, depRate, depTerm) {
        if (isRd) CreatorCommerce20Math.calculateRdMaturity(depAmt.toDoubleOrNull() ?: 0.0, depRate.toDoubleOrNull() ?: 7.0, depTerm.toIntOrNull() ?: 12)
        else CreatorCommerce20Math.calculateFdMaturity(depAmt.toDoubleOrNull() ?: 0.0, depRate.toDoubleOrNull() ?: 7.0, depTerm.toDoubleOrNull() ?: 1.0)
    }

    var ctcInput by remember { mutableStateOf("1200000") }
    var includePf by remember { mutableStateOf(true) }
    val salary = remember(ctcInput, includePf) {
        CreatorCommerce20Math.estimateIndianSalaryInHand(ctcInput.toDoubleOrNull() ?: 0.0, includePf)
    }

    var tripKm by remember { mutableStateOf("240") }
    var mileage by remember { mutableStateOf("18") }
    var fuelPrice by remember { mutableStateOf("102") }
    var riders by remember { mutableStateOf("4") }
    val fuelRes = remember(tripKm, mileage, fuelPrice, riders) {
        CreatorCommerce20Math.calculateFuelTrip(
            tripKm.toDoubleOrNull() ?: 0.0,
            mileage.toDoubleOrNull() ?: 15.0,
            fuelPrice.toDoubleOrNull() ?: 100.0,
            riders.toIntOrNull() ?: 1
        )
    }

    var wordNum by remember { mutableStateOf("125000") }
    val wordsOut = remember(wordNum) {
        wordNum.trim().toLongOrNull()?.let { CreatorCommerce20Math.numberToIndianWords(it) } ?: "Enter a whole number"
    }

    var swRunning by remember { mutableStateOf(false) }
    var swBaseStartMs by remember { mutableLongStateOf(0L) }
    var swAccumulatedMs by remember { mutableLongStateOf(0L) }
    var swDisplayMs by remember { mutableLongStateOf(0L) }
    var laps by remember { mutableStateOf<List<Long>>(emptyList()) }

    LaunchedEffect(swRunning, swBaseStartMs) {
        while (swRunning) {
            swDisplayMs = swAccumulatedMs + (System.currentTimeMillis() - swBaseStartMs)
            delay(40L)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        C20Card(16, "FD / RD Maturity Calculator", "Quarterly-compounding INR estimate") {
            C20ChipRow(listOf("FD (Years)", "RD (Months)"), if (isRd) "RD (Months)" else "FD (Years)") { isRd = it.startsWith("RD") }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(depAmt, { depAmt = it }, label = { Text(if (isRd) "Monthly ₹" else "Principal ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(depRate, { depRate = it }, label = { Text("Rate %") }, singleLine = true, modifier = Modifier.weight(0.7f))
                OutlinedTextField(depTerm, { depTerm = it }, label = { Text(if (isRd) "Months" else "Years") }, singleLine = true, modifier = Modifier.weight(0.7f))
            }
            Text("Invested: ₹${depRes.investedInr} • Interest: ₹${depRes.interestInr} • Maturity: ₹${depRes.maturityInr}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF059669))
        }

        C20Card(17, "Salary In-Hand Estimator (India)", "New Regime FY rough take-home calculator") {
            OutlinedTextField(ctcInput, { ctcInput = it }, label = { Text("Annual Gross ₹") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Switch(checked = includePf, onCheckedChange = { includePf = it })
                Text("Deduct employee PF", fontSize = 12.5.sp)
            }
            Text(
                "Est. Monthly In-Hand: ₹${salary.monthlyInHandInr} • Annual Tax: ₹${salary.annualTaxWithCessInr} • PF: ₹${salary.annualEmployeePfInr}",
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp
            )
        }

        C20Card(18, "Fuel Cost & Road-Trip Split", "Split fuel cost accurately across riders") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(tripKm, { tripKm = it }, label = { Text("km") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(mileage, { mileage = it }, label = { Text("km/L") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(fuelPrice, { fuelPrice = it }, label = { Text("₹/L") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(riders, { riders = it }, label = { Text("People") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text(
                "${fuelRes.litersNeeded} L • Total: ₹${fuelRes.totalCostInr} • Per Rider: ₹${fuelRes.costPerRiderInr} (₹${fuelRes.costPerKmInr}/km)",
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp
            )
        }

        C20Card(19, "Number → Indian Words", "Lakh / Crore words for invoices & cheques") {
            OutlinedTextField(wordNum, { wordNum = it }, label = { Text("Amount (digits)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(wordsOut, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF0A84FF))
            Button(onClick = { safeCopy(context, clipboard, wordsOut, "Words") }, modifier = Modifier.fillMaxWidth()) { Text("Copy Words") }
        }

        C20Card(20, "Real Stopwatch & Lap Tracker", "Live millisecond timer with lap history") {
            Text(
                CreatorCommerce20Math.formatStopwatchMs(swDisplayMs),
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color(0xFF0A84FF)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = {
                        if (swRunning) {
                            swAccumulatedMs = swDisplayMs
                            swRunning = false
                        } else {
                            swBaseStartMs = System.currentTimeMillis()
                            swRunning = true
                        }
                    },
                    modifier = Modifier.weight(1f)
                ) { Text(if (swRunning) "Pause" else "Start") }
                OutlinedButton(
                    onClick = { if (swDisplayMs > 0L) laps = listOf(swDisplayMs) + laps },
                    enabled = swRunning || swDisplayMs > 0L,
                    modifier = Modifier.weight(1f)
                ) { Text("Lap") }
                TextButton(
                    onClick = {
                        swRunning = false
                        swAccumulatedMs = 0L
                        swDisplayMs = 0L
                        laps = emptyList()
                    }
                ) { Text("Reset") }
            }
            laps.take(6).forEachIndexed { idx, ms ->
                Text("Lap ${laps.size - idx}: ${CreatorCommerce20Math.formatStopwatchMs(ms)}", fontSize = 12.sp)
            }
        }
    }
}
