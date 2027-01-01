package com.example.ui.components

import android.app.ActivityManager
import android.content.Context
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.utils.ExoPlayerUtils
import com.example.utils.MediaResolver
import com.example.utils.ProSuiteMath
import com.example.utils.UltimateSuiteMath
import com.example.utils.UltimateSuiteStore
import com.example.utils.VideoCacheManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.random.Random

private enum class LabCategory(val label: String) {
    VIDEO("Video (5)"),
    GROWTH("Growth (5)"),
    WRITE("Write (5)"),
    MONEY("Money (5)"),
    DESIGN("Design (5)"),
    HEALTH("Health (5)"),
    TASKS("Tasks (5)"),
    DEV("Dev (5)"),
    STUDY("Study (5)"),
    SCROLL("Stability (5)")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun Ultimate50LabSheet(onDismiss: () -> Unit) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { UltimateSuiteStore.init(context) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var activeCat by remember { mutableStateOf(LabCategory.SCROLL) }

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
                            .background(Brush.linearGradient(listOf(Color(0xFFFF2D55), Color(0xFF8B5CF6), Color(0xFF0A84FF)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("Ultimate 50 Lab", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                        Text("50 real offline & device tools • Zero fake data", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                items(LabCategory.entries) { cat ->
                    val sel = cat == activeCat
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (sel) Color(0xFF8B5CF6) else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { activeCat = cat }
                    ) {
                        Text(
                            text = cat.label,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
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
                when (activeCat) {
                    LabCategory.VIDEO -> item { VideoStudioSection() }
                    LabCategory.GROWTH -> item { GrowthSection() }
                    LabCategory.WRITE -> item { WriteSection() }
                    LabCategory.MONEY -> item { MoneySection() }
                    LabCategory.DESIGN -> item { DesignSection() }
                    LabCategory.HEALTH -> item { HealthSection() }
                    LabCategory.TASKS -> item { TasksSection() }
                    LabCategory.DEV -> item { DevSection() }
                    LabCategory.STUDY -> item { StudySection() }
                    LabCategory.SCROLL -> item { ScrollStabilitySection() }
                }
            }
        }
    }
}

@Composable
private fun LabCard(number: Int, title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Surface(shape = RoundedCornerShape(8.dp), color = Color(0xFF0A84FF).copy(alpha = 0.16f)) {
                    Text("#$number", fontSize = 10.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A84FF), modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp))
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
private fun SmallChipRow(options: List<String>, selected: String, onSelect: (String) -> Unit) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        items(options) { opt ->
            val sel = opt == selected
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (sel) Color(0xFF0A84FF) else MaterialTheme.colorScheme.surface,
                modifier = Modifier.clickable { onSelect(opt) }
            ) {
                Text(opt, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface, maxLines = 1, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
            }
        }
    }
}

// ─── 1. VIDEO STUDIO (1–5) ───
@Composable
private fun VideoStudioSection() {
    var dur by remember { mutableStateOf("30") }
    var res by remember { mutableStateOf("1080") }
    var fps by remember { mutableStateOf("30") }
    var hevc by remember { mutableStateOf(true) }
    val est = remember(dur, res, fps, hevc) {
        UltimateSuiteMath.estimateVideoSize(dur.toIntOrNull() ?: 30, res.toIntOrNull() ?: 1080, fps.toIntOrNull() ?: 30, hevc)
    }

    var srcW by remember { mutableStateOf("1920") }
    var srcH by remember { mutableStateOf("1080") }
    var aspect by remember { mutableStateOf("9:16") }
    val crop = remember(srcW, srcH, aspect) {
        val (tw, th) = aspect.split(":").mapNotNull { it.toIntOrNull() }.let { if (it.size == 2) it[0] to it[1] else 9 to 16 }
        UltimateSuiteMath.computeAspectCrop(srcW.toIntOrNull() ?: 1920, srcH.toIntOrNull() ?: 1080, tw, th)
    }

    var bpm by remember { mutableStateOf("120") }
    val beats = remember(bpm) { UltimateSuiteMath.computeBeatCuts(bpm.toIntOrNull() ?: 120) }

    var clipSec by remember { mutableStateOf("12") }
    var speed by remember { mutableStateOf("0.5") }
    val rampOut = remember(clipSec, speed) { UltimateSuiteMath.computeSpeedRampDuration(clipSec.toDoubleOrNull() ?: 0.0, speed.toDoubleOrNull() ?: 1.0) }

    var hook by remember { mutableStateOf("") }
    val hookRes = remember(hook) { UltimateSuiteMath.scoreReelHook(hook) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(1, "Bitrate & File Size Estimator") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(dur, { dur = it.filter(Char::isDigit).take(4) }, label = { Text("Sec") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(res, { res = it.filter(Char::isDigit).take(4) }, label = { Text("Height") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(fps, { fps = it.filter(Char::isDigit).take(2) }, label = { Text("FPS") }, singleLine = true, modifier = Modifier.weight(0.8f))
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                Text("HEVC (H.265) compression", fontSize = 12.5.sp)
                Switch(hevc, { hevc = it })
            }
            Text("≈ ${est.bitrateMbps} Mbps • ${est.fileSizeMb} MB", fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A84FF))
        }
        LabCard(2, "Aspect Ratio & Crop Calculator") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(srcW, { srcW = it.filter(Char::isDigit).take(5) }, label = { Text("Src W") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(srcH, { srcH = it.filter(Char::isDigit).take(5) }, label = { Text("Src H") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            SmallChipRow(listOf("9:16", "4:5", "1:1", "16:9", "21:9"), aspect) { aspect = it }
            Text("Exact Crop: ${crop.width} × ${crop.height} px (${crop.aspectLabel})", fontWeight = FontWeight.ExtraBold, color = Color(0xFF10B981))
        }
        LabCard(3, "BPM Beat-Cut Timing Calculator", "Sync Reel transitions directly to music beats") {
            OutlinedTextField(bpm, { bpm = it.filter(Char::isDigit).take(3) }, label = { Text("Song BPM (40–240)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("1 Beat: ${beats.oneBeatMs} ms (${beats.framesPerBeat30} frames @30fps)\n2 Beats: ${beats.twoBeatsMs} ms • 4 Beats: ${beats.fourBeatsMs} ms", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
        }
        LabCard(4, "Slow-Mo / Speed-Ramp Duration") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(clipSec, { clipSec = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, label = { Text("Clip sec") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(speed, { speed = it.filter { c -> c.isDigit() || c == '.' }.take(4) }, label = { Text("Speed x") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text("Output Duration: ${rampOut}s", fontWeight = FontWeight.ExtraBold, color = Color(0xFF8B5CF6))
        }
        LabCard(5, "3-Second Reel Hook Analyzer") {
            OutlinedTextField(hook, { hook = it.take(160) }, label = { Text("Type your opening Reel hook...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (hook.isNotBlank()) {
                LinearProgressIndicator({ hookRes.score / 100f }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                Text("${hookRes.rating} (${hookRes.score}/100)", fontWeight = FontWeight.Bold, color = Color(0xFF0A84FF))
                hookRes.tips.forEach { Text("• $it", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}

// ─── 2. CREATOR GROWTH (6–10) ───
@Composable
private fun GrowthSection() {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current

    var likes by remember { mutableStateOf("450") }
    var comments by remember { mutableStateOf("35") }
    var shares by remember { mutableStateOf("28") }
    var saves by remember { mutableStateOf("40") }
    var views by remember { mutableStateOf("5000") }
    val er = remember(likes, comments, shares, saves, views) {
        UltimateSuiteMath.computeEngagementRate(likes.toLongOrNull() ?: 0, comments.toLongOrNull() ?: 0, shares.toLongOrNull() ?: 0, saves.toLongOrNull() ?: 0, views.toLongOrNull() ?: 1)
    }

    var followers by remember { mutableStateOf("10000") }
    var erInput by remember { mutableStateOf("5.0") }
    val deal = remember(followers, erInput) { UltimateSuiteMath.estimateBrandDealInr(followers.toLongOrNull() ?: 0, erInput.toDoubleOrNull() ?: 3.0) }

    var dailyViews by remember { mutableStateOf("25000") }
    var rpm by remember { mutableStateOf("35") }
    val rev = remember(dailyViews, rpm) { UltimateSuiteMath.forecastRpmRevenue(dailyViews.toLongOrNull() ?: 0, rpm.toDoubleOrNull() ?: 0.0) }

    var entries by remember { mutableStateOf("") }
    var winCount by remember { mutableStateOf("1") }
    var winners by remember { mutableStateOf<List<String>>(emptyList()) }

    var curFol by remember { mutableStateOf("2400") }
    var dailyGain by remember { mutableStateOf("45") }
    val mile = remember(curFol, dailyGain) { UltimateSuiteMath.computeMilestonePace(curFol.toLongOrNull() ?: 0, dailyGain.toDoubleOrNull() ?: 0.0) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(6, "Engagement Rate Calculator") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(likes, { likes = it.filter(Char::isDigit).take(8) }, label = { Text("Likes") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(comments, { comments = it.filter(Char::isDigit).take(7) }, label = { Text("Cmts") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(shares, { shares = it.filter(Char::isDigit).take(7) }, label = { Text("Shares") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(saves, { saves = it.filter(Char::isDigit).take(7) }, label = { Text("Saves") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(views, { views = it.filter(Char::isDigit).take(10) }, label = { Text("Views/Fol") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text("ER: ${er.ratePercent}% (${er.tier}) • ${er.totalInteractions} actions", fontWeight = FontWeight.ExtraBold, color = Color(0xFF10B981))
        }
        LabCard(7, "Brand Deal Rate Estimator (₹)") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(followers, { followers = it.filter(Char::isDigit).take(9) }, label = { Text("Followers") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(erInput, { erInput = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("ER %") }, singleLine = true, modifier = Modifier.weight(0.7f))
            }
            Text("Estimated Reel Deal: ₹${deal.minInr} – ₹${deal.maxInr}", fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A84FF))
        }
        LabCard(8, "RPM Revenue Forecaster (₹)") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(dailyViews, { dailyViews = it.filter(Char::isDigit).take(10) }, label = { Text("Daily Views") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(rpm, { rpm = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, label = { Text("RPM ₹") }, singleLine = true, modifier = Modifier.weight(0.7f))
            }
            Text("Daily: ₹${rev.dailyInr} • Monthly: ₹${rev.monthlyInr}\nYearly: ₹${rev.yearlyInr}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF10B981))
        }
        LabCard(9, "Giveaway Fair Winner Picker", "Removes duplicate handles automatically") {
            OutlinedTextField(entries, { entries = it.take(2500) }, label = { Text("Paste @handles separated by comma or newline") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(winCount, { winCount = it.filter(Char::isDigit).take(2) }, label = { Text("Winners") }, singleLine = true, modifier = Modifier.weight(0.5f))
                Button(onClick = {
                    winners = UltimateSuiteMath.pickGiveawayWinners(entries, winCount.toIntOrNull() ?: 1)
                    if (winners.isEmpty()) Toast.makeText(ctx, "Paste at least 1 handle", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.weight(1f)) { Text("Pick Fairly") }
            }
            if (winners.isNotEmpty()) {
                Text("Winners: ${winners.joinToString(", ") { "@$it" }}", fontWeight = FontWeight.ExtraBold, color = Color(0xFF8B5CF6))
                OutlinedButton(onClick = { clip.setText(AnnotatedString(winners.joinToString("\n") { "@$it" })); Toast.makeText(ctx, "Copied winners", Toast.LENGTH_SHORT).show() }) { Text("Copy Winners") }
            }
        }
        LabCard(10, "Follower Milestone Countdown") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(curFol, { curFol = it.filter(Char::isDigit).take(9) }, label = { Text("Current") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(dailyGain, { dailyGain = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, label = { Text("Gain/day") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            val eta = if (mile.daysNeeded < 0) "Increase daily growth > 0" else "~${mile.daysNeeded} days left"
            Text("Next Goal: ${mile.nextMilestone} (${mile.remaining} away) • $eta", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
        }
    }
}

// ─── 3. WRITING, BIO & MULTILINGUAL (11–15) ───
@Composable
private fun WriteSection() {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current

    var bio by remember { mutableStateOf("") }
    val (cleanBio, rem) = remember(bio) { UltimateSuiteMath.formatBioWithLimit(bio, 150) }
    var blankLines by remember { mutableStateOf(2) }
    var hinglish by remember { mutableStateOf("") }
    val hindiOut = remember(hinglish) { UltimateSuiteMath.hinglishToDevanagari(hinglish) }
    var transformIn by remember { mutableStateOf("") }
    var readIn by remember { mutableStateOf("") }
    val readStats = remember(readIn) { UltimateSuiteMath.scoreReadability(readIn) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(11, "Bio Character Budget Formatter (150 max)") {
            OutlinedTextField(bio, { bio = it.take(200) }, label = { Text("Draft your bio...") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text("$rem chars left", fontWeight = FontWeight.Bold, color = if (rem < 0) Color(0xFFEF4444) else Color(0xFF10B981))
                OutlinedButton(onClick = { clip.setText(AnnotatedString(cleanBio)); Toast.makeText(ctx, "Bio copied", Toast.LENGTH_SHORT).show() }) { Text("Copy") }
            }
        }
        LabCard(12, "Invisible Blank Line Spacer", "Copies U+2800 blank separator for clean bios & captions") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Lines: $blankLines", fontWeight = FontWeight.Bold)
                Slider(blankLines.toFloat(), { blankLines = it.toInt().coerceIn(1, 5) }, valueRange = 1f..5f, steps = 3, modifier = Modifier.weight(1f))
                Button(onClick = {
                    runCatching { clip.setText(AnnotatedString(UltimateSuiteMath.invisibleBlankSpacer(blankLines))) }
                    Toast.makeText(ctx, "Copied $blankLines blank line(s)!", Toast.LENGTH_SHORT).show()
                }) { Text("Copy") }
            }
        }
        LabCard(13, "Hinglish → Devanagari Transliterator", "Try: namaste dost mera bharat pyar chai shukriya") {
            OutlinedTextField(hinglish, { hinglish = it.take(200) }, label = { Text("Type Hinglish...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (hindiOut.isNotBlank()) {
                Text(hindiOut, fontSize = 15.sp, fontWeight = FontWeight.Bold, color = Color(0xFF8B5CF6))
                OutlinedButton(onClick = { runCatching { clip.setText(AnnotatedString(hindiOut)) }; Toast.makeText(ctx, "Hindi copied", Toast.LENGTH_SHORT).show() }) { Text("Copy Hindi") }
            }
        }
        LabCard(14, "Text Case & Clean-URL Transformer") {
            OutlinedTextField(transformIn, { transformIn = it.take(400) }, label = { Text("Enter text or link...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(UltimateSuiteMath.TextTransform.entries) { m ->
                    OutlinedButton(onClick = { transformIn = UltimateSuiteMath.transformText(transformIn, m) }, contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)) {
                        Text(m.name.replace("_", " "), fontSize = 10.5.sp)
                    }
                }
            }
        }
        LabCard(15, "Readability & Reading Time Scorer") {
            OutlinedTextField(readIn, { readIn = it.take(2000) }, label = { Text("Paste caption or paragraph...") }, minLines = 2, maxLines = 4, modifier = Modifier.fillMaxWidth())
            Text("${readStats.words} words • ${readStats.sentences} sentences • ~${readStats.readingSec}s read • ${readStats.level}", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFF0A84FF))
        }
    }
}

// ─── 4. SOCIAL FINANCE (16–20) ───
@Composable
private fun MoneySection() {
    var emiP by remember { mutableStateOf("500000") }
    var emiR by remember { mutableStateOf("9.5") }
    var emiM by remember { mutableStateOf("36") }
    val emi = remember(emiP, emiR, emiM) { UltimateSuiteMath.calculateEmi(emiP.toDoubleOrNull() ?: 0.0, emiR.toDoubleOrNull() ?: 0.0, emiM.toIntOrNull() ?: 12) }

    var sipM by remember { mutableStateOf("5000") }
    var sipR by remember { mutableStateOf("12") }
    var sipY by remember { mutableStateOf("10") }
    val sip = remember(sipM, sipR, sipY) { UltimateSuiteMath.calculateSip(sipM.toDoubleOrNull() ?: 0.0, sipR.toDoubleOrNull() ?: 0.0, sipY.toIntOrNull() ?: 1) }

    var mrp by remember { mutableStateOf("1999") }
    var disc by remember { mutableStateOf("20") }
    var gst by remember { mutableStateOf("18") }
    val dg = remember(mrp, disc, gst) { UltimateSuiteMath.calculateDiscountAndGst(mrp.toDoubleOrNull() ?: 0.0, disc.toDoubleOrNull() ?: 0.0, gst.toDoubleOrNull() ?: 0.0) }

    val expenses by UltimateSuiteStore.expenses.collectAsState()
    var exTitle by remember { mutableStateOf("") }
    var exAmt by remember { mutableStateOf("") }
    var exIncome by remember { mutableStateOf(false) }
    val balance = remember(expenses) { expenses.sumOf { if (it.isIncome) it.amount else -it.amount } }

    val goals by UltimateSuiteStore.goals.collectAsState()
    var gTitle by remember { mutableStateOf("") }
    var gTarget by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(16, "EMI Loan Calculator") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(emiP, { emiP = it.filter { c -> c.isDigit() || c == '.' }.take(10) }, label = { Text("Loan ₹") }, singleLine = true, modifier = Modifier.weight(1.2f))
                OutlinedTextField(emiR, { emiR = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("Rate %") }, singleLine = true, modifier = Modifier.weight(0.8f))
                OutlinedTextField(emiM, { emiM = it.filter(Char::isDigit).take(3) }, label = { Text("Mo") }, singleLine = true, modifier = Modifier.weight(0.6f))
            }
            Text("Monthly EMI: ₹${emi.monthlyEmi}\nInterest: ₹${emi.totalInterest} • Total: ₹${emi.totalPayable}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF0A84FF))
        }
        LabCard(17, "SIP Compound Wealth Calculator") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(sipM, { sipM = it.filter(Char::isDigit).take(8) }, label = { Text("Mo ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(sipR, { sipR = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("Ret %") }, singleLine = true, modifier = Modifier.weight(0.7f))
                OutlinedTextField(sipY, { sipY = it.filter(Char::isDigit).take(2) }, label = { Text("Yrs") }, singleLine = true, modifier = Modifier.weight(0.6f))
            }
            Text("Invested: ₹${sip.invested} • Gain: ₹${sip.estimatedGain}\nMaturity Value: ₹${sip.maturityValue}", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF10B981))
        }
        LabCard(18, "Discount + GST Calculator") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(mrp, { mrp = it.filter { c -> c.isDigit() || c == '.' }.take(8) }, label = { Text("MRP ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(disc, { disc = it.filter { c -> c.isDigit() || c == '.' }.take(4) }, label = { Text("Off %") }, singleLine = true, modifier = Modifier.weight(0.7f))
                OutlinedTextField(gst, { gst = it.filter { c -> c.isDigit() || c == '.' }.take(4) }, label = { Text("GST %") }, singleLine = true, modifier = Modifier.weight(0.7f))
            }
            Text("After Off: ₹${dg.discountedPrice} + GST ₹${dg.gstAmount} = ₹${dg.finalPrice}", fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp)
        }
        LabCard(19, "Personal Expense & Income Tracker", "Balance: ₹${String.format(java.util.Locale.US, "%.2f", balance)} (saved locally)") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(exTitle, { exTitle = it.take(40) }, label = { Text("Note") }, singleLine = true, modifier = Modifier.weight(1.2f))
                OutlinedTextField(exAmt, { exAmt = it.filter { c -> c.isDigit() || c == '.' }.take(8) }, label = { Text("₹") }, singleLine = true, modifier = Modifier.weight(0.8f))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                FilterChip(exIncome, { exIncome = true }, { Text("+ Income") })
                FilterChip(!exIncome, { exIncome = false }, { Text("- Expense") })
                Button(onClick = {
                    UltimateSuiteStore.addExpense(exTitle, exAmt.toDoubleOrNull() ?: 0.0, exIncome, "Daily")
                    exTitle = ""; exAmt = ""
                }) { Text("Save") }
            }
            expenses.take(5).forEach { e ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(e.title, fontSize = 12.5.sp, modifier = Modifier.weight(1f))
                    Text("${if (e.isIncome) "+" else "-"}₹${e.amount}", fontWeight = FontWeight.Bold, color = if (e.isIncome) Color(0xFF10B981) else Color(0xFFEF4444))
                    IconButton({ UltimateSuiteStore.deleteExpense(e.id) }, Modifier.size(28.dp)) { Icon(Icons.Default.Close, null, Modifier.size(14.dp)) }
                }
            }
        }
        LabCard(20, "Savings Goal Tracker (Persistent)") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(gTitle, { gTitle = it.take(40) }, label = { Text("Goal (e.g. Phone)") }, singleLine = true, modifier = Modifier.weight(1.2f))
                OutlinedTextField(gTarget, { gTarget = it.filter(Char::isDigit).take(8) }, label = { Text("Target ₹") }, singleLine = true, modifier = Modifier.weight(0.8f))
            }
            Button(onClick = { UltimateSuiteStore.addGoal(gTitle, gTarget.toDoubleOrNull() ?: 0.0); gTitle = ""; gTarget = "" }) { Text("Add Goal") }
            goals.forEach { g ->
                val pct = (g.savedInr / g.targetInr.coerceAtLeast(1.0)).toFloat().coerceIn(0f, 1f)
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("${g.title}: ₹${g.savedInr.toInt()} / ₹${g.targetInr.toInt()}", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
                        Row {
                            TextButton({ UltimateSuiteStore.depositGoal(g.id, 500.0) }) { Text("+₹500", fontSize = 11.sp) }
                            IconButton({ UltimateSuiteStore.deleteGoal(g.id) }, Modifier.size(28.dp)) { Icon(Icons.Default.Close, null, Modifier.size(14.dp)) }
                        }
                    }
                    LinearProgressIndicator({ pct }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)))
                }
            }
        }
    }
}

// ─── 5. DESIGN & COLOR (21–25) ───
@Composable
private fun DesignSection() {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var hexA by remember { mutableStateOf("#0A84FF") }
    var hexB by remember { mutableStateOf("#8B5CF6") }
    val rgbA = remember(hexA) { UltimateSuiteMath.parseHexColor(hexA) ?: UltimateSuiteMath.RgbColor(10, 132, 255) }
    val hslA = remember(rgbA) { UltimateSuiteMath.rgbToHsl(rgbA) }
    val rgbB = remember(hexB) { UltimateSuiteMath.parseHexColor(hexB) ?: UltimateSuiteMath.RgbColor(255, 255, 255) }
    val ratio = remember(rgbA, rgbB) { UltimateSuiteMath.wcagContrastRatio(rgbA, rgbB) }
    val palette = remember(hexA) { UltimateSuiteMath.generateColorPalette(hexA) }
    val gradCode = remember(hexA, hexB) { UltimateSuiteMath.buildComposeGradientSnippet(hexA, hexB) }
    var baseSp by remember { mutableStateOf("14") }
    val scale = remember(baseSp) { UltimateSuiteMath.generateTypeScale(baseSp.toDoubleOrNull() ?: 14.0) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(21, "HEX ↔ RGB ↔ HSL Color Converter") {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(Modifier.size(44.dp).clip(RoundedCornerShape(10.dp)).background(Color(rgbA.r, rgbA.g, rgbA.b)))
                OutlinedTextField(hexA, { hexA = it.take(9) }, label = { Text("HEX Color") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text("RGB(${rgbA.r}, ${rgbA.g}, ${rgbA.b}) • HSL(${hslA.h}°, ${hslA.s}%, ${hslA.l}%)", fontSize = 12.5.sp, fontWeight = FontWeight.Bold)
        }
        LabCard(22, "WCAG Contrast Ratio Checker") {
            OutlinedTextField(hexB, { hexB = it.take(9) }, label = { Text("Compare / Background HEX") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val badge = when { ratio >= 7.0 -> "AAA Pass"; ratio >= 4.5 -> "AA Pass"; ratio >= 3.0 -> "AA Large"; else -> "Low Contrast" }
            Text("Ratio: ${ratio}:1 • $badge", fontWeight = FontWeight.ExtraBold, color = if (ratio >= 4.5) Color(0xFF10B981) else Color(0xFFF59E0B))
        }
        LabCard(23, "Auto 5-Swatch Color Palette") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                palette.forEach { hx ->
                    val c = UltimateSuiteMath.parseHexColor(hx) ?: UltimateSuiteMath.RgbColor(0, 0, 0)
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.weight(1f).clickable {
                        runCatching { clip.setText(AnnotatedString(hx)) }
                        Toast.makeText(ctx, "Copied $hx", Toast.LENGTH_SHORT).show()
                    }) {
                        Box(Modifier.fillMaxWidth().height(34.dp).clip(RoundedCornerShape(8.dp)).background(Color(c.r, c.g, c.b)))
                        Text(hx, fontSize = 9.sp, maxLines = 1)
                    }
                }
            }
        }
        LabCard(24, "Compose Gradient Code Builder") {
            Box(Modifier.fillMaxWidth().height(36.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(Color(rgbA.r, rgbA.g, rgbA.b), Color(rgbB.r, rgbB.g, rgbB.b)))))
            Text(gradCode, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            OutlinedButton({ runCatching { clip.setText(AnnotatedString(gradCode)) }; Toast.makeText(ctx, "Copied snippet", Toast.LENGTH_SHORT).show() }) { Text("Copy Brush Code") }
        }
        LabCard(25, "Typography Scale Calculator (sp)") {
            OutlinedTextField(baseSp, { baseSp = it.filter { c -> c.isDigit() || c == '.' }.take(4) }, label = { Text("Base sp") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text(scale.joinToString(" • ") { "${it.first}: ${it.second}sp" }, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

// ─── 6. HEALTH & BREATHING (26–30) ───
@Composable
private fun HealthSection() {
    var weight by remember { mutableStateOf("65") }
    var height by remember { mutableStateOf("170") }
    var age by remember { mutableStateOf("24") }
    var isMale by remember { mutableStateOf(true) }
    val bmi = remember(weight, height) { UltimateSuiteMath.calculateBmi(weight.toDoubleOrNull() ?: 65.0, height.toDoubleOrNull() ?: 170.0) }
    val tdee = remember(weight, height, age, isMale) { UltimateSuiteMath.computeTdeeCalories(weight.toDoubleOrNull() ?: 65.0, height.toDoubleOrNull() ?: 170.0, age.toIntOrNull() ?: 24, isMale, 1.55) }

    val waterMl by UltimateSuiteStore.waterMl.collectAsState()
    val waterWeight by UltimateSuiteStore.waterWeightKg.collectAsState()
    val waterGoal = remember(waterWeight) { UltimateSuiteMath.computeDailyWaterGoalMl(waterWeight) }

    var steps by remember { mutableStateOf("6000") }
    val stepRes = remember(steps) { UltimateSuiteMath.convertSteps(steps.toIntOrNull() ?: 0) }

    var breathingActive by remember { mutableStateOf(false) }
    var breathLabel by remember { mutableStateOf("Press Start (Box 4-4-4-4)") }
    LaunchedEffect(breathingActive) {
        val phases = listOf("Inhale slowly (4s)", "Hold breath (4s)", "Exhale gently (4s)", "Hold empty (4s)")
        var idx = 0
        while (breathingActive) {
            breathLabel = phases[idx % phases.size]
            idx++
            delay(4000L)
        }
        breathLabel = "Press Start (Box 4-4-4-4)"
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(26, "BMI & Healthy Weight Range") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(weight, { weight = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("Weight kg") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(height, { height = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("Height cm") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text("BMI: ${bmi.bmi} (${bmi.category}) • Ideal: ${bmi.healthyMinKg}–${bmi.healthyMaxKg} kg", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF10B981))
        }
        LabCard(27, "Daily Water Intake Tracker", "Goal: $waterGoal ml (based on ${waterWeight.toInt()} kg)") {
            LinearProgressIndicator({ (waterMl.toFloat() / waterGoal.coerceAtLeast(1)).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
            Text("$waterMl / $waterGoal ml today", fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A84FF))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ UltimateSuiteStore.addWaterMl(250) }) { Text("+250 ml") }
                OutlinedButton({ UltimateSuiteStore.addWaterMl(500) }) { Text("+500 ml") }
                TextButton({ UltimateSuiteStore.resetWaterToday() }) { Text("Reset") }
            }
        }
        LabCard(28, "Daily Calorie (TDEE) Estimator") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(age, { age = it.filter(Char::isDigit).take(3) }, label = { Text("Age") }, singleLine = true, modifier = Modifier.weight(0.6f))
                FilterChip(isMale, { isMale = true }, { Text("Male") })
                FilterChip(!isMale, { isMale = false }, { Text("Female") })
            }
            Text("Maintenance: ~$tdee kcal/day (moderate activity)", fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
        }
        LabCard(29, "Steps → Distance & Calories") {
            OutlinedTextField(steps, { steps = it.filter(Char::isDigit).take(7) }, label = { Text("Steps") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("${stepRes.distanceKm} km • ~${stepRes.caloriesKcal} kcal burned", fontWeight = FontWeight.Bold, color = Color(0xFF8B5CF6))
        }
        LabCard(30, "Calm Breathing Pacer (Box 4-4-4-4)") {
            Text(breathLabel, fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = if (breathingActive) Color(0xFF10B981) else MaterialTheme.colorScheme.onSurface)
            Button({ breathingActive = !breathingActive }, modifier = Modifier.fillMaxWidth()) { Text(if (breathingActive) "Stop" else "Start Breathing") }
        }
    }
}

// ─── 7. PRODUCTIVITY & TASKS (31–35) ───
@Composable
private fun TasksSection() {
    val checklist by UltimateSuiteStore.checklist.collectAsState()
    var ckInput by remember { mutableStateOf("") }

    val countdowns by UltimateSuiteStore.countdowns.collectAsState()
    var cdTitle by remember { mutableStateOf("") }
    var cdDays by remember { mutableStateOf("7") }

    var wheelOpts by remember { mutableStateOf("Pizza, Biryani, Dosa, Momos") }
    var wheelPick by remember { mutableStateOf("") }

    var uCat by remember { mutableStateOf(UltimateSuiteMath.UnitCategory.LENGTH) }
    var uVal by remember { mutableStateOf("1") }
    val unitPairs = when (uCat) {
        UltimateSuiteMath.UnitCategory.LENGTH -> "km" to "mi"
        UltimateSuiteMath.UnitCategory.WEIGHT -> "kg" to "lb"
        UltimateSuiteMath.UnitCategory.TEMP -> "°C" to "°F"
        UltimateSuiteMath.UnitCategory.SPEED -> "km/h" to "mph"
        UltimateSuiteMath.UnitCategory.DATA -> "GB" to "MB"
    }
    val uOut = remember(uCat, uVal) { UltimateSuiteMath.convertUnit(uVal.toDoubleOrNull() ?: 0.0, uCat, unitPairs.first, unitPairs.second) }

    var dStart by remember { mutableStateOf("2000-01-01") }
    var dEnd by remember { mutableStateOf("2027-01-01") }
    val dDiff = remember(dStart, dEnd) { UltimateSuiteMath.calculateDateDiff(dStart, dEnd) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(31, "Shopping / Packing Checklist (Persistent)") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(ckInput, { ckInput = it.take(80) }, label = { Text("Add item...") }, singleLine = true, modifier = Modifier.weight(1f))
                Button({ UltimateSuiteStore.addChecklistItem(ckInput); ckInput = "" }) { Text("Add") }
            }
            checklist.forEach { item ->
                Row(Modifier.fillMaxWidth().clickable { UltimateSuiteStore.toggleChecklistItem(item.id) }, verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(item.checked, { UltimateSuiteStore.toggleChecklistItem(item.id) })
                    Text(item.text, modifier = Modifier.weight(1f), fontSize = 13.sp)
                    IconButton({ UltimateSuiteStore.deleteChecklistItem(item.id) }, Modifier.size(28.dp)) { Icon(Icons.Default.Close, null, Modifier.size(14.dp)) }
                }
            }
            if (checklist.any { it.checked }) TextButton({ UltimateSuiteStore.clearCheckedItems() }) { Text("Clear completed") }
        }
        LabCard(32, "Mini Event Countdown Board (Persistent)") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedTextField(cdTitle, { cdTitle = it.take(40) }, label = { Text("Event") }, singleLine = true, modifier = Modifier.weight(1.2f))
                OutlinedTextField(cdDays, { cdDays = it.filter(Char::isDigit).take(4) }, label = { Text("Days") }, singleLine = true, modifier = Modifier.weight(0.6f))
                Button({ UltimateSuiteStore.addCountdown(cdTitle, cdDays.toIntOrNull() ?: 7); cdTitle = "" }) { Text("+") }
            }
            countdowns.forEach { ev ->
                val daysLeft = ((ev.targetEpochMs - System.currentTimeMillis()) / 86_400_000L).coerceAtLeast(0L)
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(ev.title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("$daysLeft days", fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A84FF))
                        IconButton({ UltimateSuiteStore.deleteCountdown(ev.id) }, Modifier.size(28.dp)) { Icon(Icons.Default.Close, null, Modifier.size(14.dp)) }
                    }
                }
            }
        }
        LabCard(33, "Quick Decision Spinner") {
            OutlinedTextField(wheelOpts, { wheelOpts = it.take(300) }, label = { Text("Choices (comma-separated)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Button({
                val list = wheelOpts.split(",").map { it.trim() }.filter { it.isNotBlank() }
                if (list.isNotEmpty()) wheelPick = list[Random.nextInt(list.size)]
            }, modifier = Modifier.fillMaxWidth()) { Text("Spin Choice") }
            if (wheelPick.isNotBlank()) Text("Picked: $wheelPick", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Color(0xFF8B5CF6))
        }
        LabCard(34, "Unit Converter Pro") {
            SmallChipRow(UltimateSuiteMath.UnitCategory.entries.map { it.label }, uCat.label) { lbl ->
                uCat = UltimateSuiteMath.UnitCategory.entries.first { it.label == lbl }
            }
            OutlinedTextField(uVal, { uVal = it.filter { c -> c.isDigit() || c == '.' || c == '-' }.take(10) }, label = { Text("Value (${unitPairs.first})") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("$uVal ${unitPairs.first} = $uOut ${unitPairs.second}", fontWeight = FontWeight.ExtraBold, color = Color(0xFF10B981))
        }
        LabCard(35, "Date Difference & Age Calculator") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(dStart, { dStart = it.take(10) }, label = { Text("Start YYYY-MM-DD") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(dEnd, { dEnd = it.take(10) }, label = { Text("End YYYY-MM-DD") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text(
                text = if (dDiff != null) "${dDiff.years}y ${dDiff.months}m ${dDiff.days}d • Started on ${dDiff.dayOfWeek}" else "Use YYYY-MM-DD format",
                fontWeight = FontWeight.Bold,
                fontSize = 12.5.sp
            )
        }
    }
}

// ─── 8. DEV & SECURITY (36–40) ───
@Composable
private fun DevSection() {
    val ctx = LocalContext.current
    val clip = LocalClipboardManager.current
    var jsonIn by remember { mutableStateOf("{\"app\":\"SocialIndia\",\"ok\":true}") }
    var jsonErr by remember { mutableStateOf<String?>(null) }
    var b64In by remember { mutableStateOf("") }
    var hashIn by remember { mutableStateOf("") }
    val hashOut = remember(hashIn) { if (hashIn.isBlank()) "" else UltimateSuiteMath.sha256Hex(hashIn) }
    var utmBase by remember { mutableStateOf("https://socialindia-2cdf0.web.app/reel/demo") }
    var utmSrc by remember { mutableStateOf("instagram") }
    var utmCamp by remember { mutableStateOf("launch") }
    var genSecret by remember { mutableStateOf("") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(36, "JSON Formatter & Validator") {
            OutlinedTextField(jsonIn, { jsonIn = it.take(3000); jsonErr = null }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ UltimateSuiteMath.formatJsonPretty(jsonIn).onSuccess { jsonIn = it; jsonErr = null }.onFailure { jsonErr = it.message } }, modifier = Modifier.weight(1f)) { Text("Pretty") }
                OutlinedButton({ UltimateSuiteMath.minifyJson(jsonIn).onSuccess { jsonIn = it; jsonErr = null }.onFailure { jsonErr = it.message } }, modifier = Modifier.weight(1f)) { Text("Minify") }
            }
            if (jsonErr != null) Text("Error: $jsonErr", color = Color(0xFFEF4444), fontSize = 11.5.sp)
        }
        LabCard(37, "Base64 Encoder / Decoder") {
            OutlinedTextField(b64In, { b64In = it.take(1500) }, label = { Text("Text or Base64") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton({ b64In = UltimateSuiteMath.encodeBase64Safe(b64In) }, modifier = Modifier.weight(1f)) { Text("Encode") }
                OutlinedButton({ UltimateSuiteMath.decodeBase64Safe(b64In).onSuccess { b64In = it }.onFailure { Toast.makeText(ctx, "Invalid Base64", Toast.LENGTH_SHORT).show() } }, modifier = Modifier.weight(1f)) { Text("Decode") }
            }
        }
        LabCard(38, "SHA-256 Offline Hash Generator") {
            OutlinedTextField(hashIn, { hashIn = it.take(500) }, label = { Text("Input text...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (hashOut.isNotEmpty()) {
                Text(hashOut, fontSize = 10.5.sp, color = Color(0xFF0A84FF))
                OutlinedButton({ runCatching { clip.setText(AnnotatedString(hashOut)) }; Toast.makeText(ctx, "SHA-256 copied", Toast.LENGTH_SHORT).show() }) { Text("Copy Hash") }
            }
        }
        LabCard(39, "UTM Campaign Link Builder") {
            OutlinedTextField(utmBase, { utmBase = it.take(200) }, label = { Text("Base URL") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(utmSrc, { utmSrc = it.take(40) }, label = { Text("Source") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(utmCamp, { utmCamp = it.take(40) }, label = { Text("Campaign") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            val built = UltimateSuiteMath.buildUtmUrl(utmBase, utmSrc, "social", utmCamp)
            Text(built, fontSize = 11.sp, color = Color(0xFF0A84FF), maxLines = 2, overflow = TextOverflow.Ellipsis)
            OutlinedButton({ runCatching { clip.setText(AnnotatedString(built)) }; Toast.makeText(ctx, "UTM link copied", Toast.LENGTH_SHORT).show() }) { Text("Copy URL") }
        }
        LabCard(40, "UUID v4 & Secure Password Generator") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ genSecret = UltimateSuiteMath.generateUuidV4() }, modifier = Modifier.weight(1f)) { Text("UUID v4") }
                Button({ genSecret = UltimateSuiteMath.generateSecurePassword(16, true) }, modifier = Modifier.weight(1f)) { Text("Password 16") }
            }
            if (genSecret.isNotEmpty()) {
                Text(genSecret, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF10B981))
                OutlinedButton({ runCatching { clip.setText(AnnotatedString(genSecret)) }; Toast.makeText(ctx, "Copied!", Toast.LENGTH_SHORT).show() }) { Text("Copy") }
            }
        }
    }
}

// ─── 9. STUDY, MATH & REFERENCE (41–45) ───
@Composable
private fun StudySection() {
    var pctX by remember { mutableStateOf("18") }
    var pctY by remember { mutableStateOf("500") }
    var ratA by remember { mutableStateOf("1920") }
    var ratB by remember { mutableStateOf("1080") }
    var romanIn by remember { mutableStateOf("2027") }
    var morseIn by remember { mutableStateOf("HELLO") }
    var diceOut by remember { mutableStateOf("Tap Roll Dice or Flip Coin") }
    val clocks = remember { UltimateSuiteMath.worldClocksNow() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(41, "Percentage & Ratio Simplifier") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(pctX, { pctX = it.filter { c -> c.isDigit() || c == '.' }.take(6) }, label = { Text("X %") }, singleLine = true, modifier = Modifier.weight(0.7f))
                OutlinedTextField(pctY, { pctY = it.filter { c -> c.isDigit() || c == '.' }.take(9) }, label = { Text("of Y") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text("Result: ${UltimateSuiteMath.percentOf(pctX.toDoubleOrNull() ?: 0.0, pctY.toDoubleOrNull() ?: 0.0)}", fontWeight = FontWeight.Bold, color = Color(0xFF0A84FF))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(ratA, { ratA = it.filter(Char::isDigit).take(6) }, label = { Text("A") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(ratB, { ratB = it.filter(Char::isDigit).take(6) }, label = { Text("B") }, singleLine = true, modifier = Modifier.weight(1f))
            }
            Text("Simplified Ratio: ${UltimateSuiteMath.simplifyRatio(ratA.toIntOrNull() ?: 1, ratB.toIntOrNull() ?: 1)}", fontWeight = FontWeight.Bold)
        }
        LabCard(42, "World Clock Time Zones") {
            clocks.forEach { (zone, time) ->
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(zone, fontSize = 12.5.sp)
                    Text(time, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF0A84FF))
                }
            }
        }
        LabCard(43, "Roman Numeral Converter (1–3999)") {
            OutlinedTextField(romanIn, { romanIn = it.take(12) }, label = { Text("Number or Roman (e.g. 2027 or XIV)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val out = romanIn.toIntOrNull()?.let { UltimateSuiteMath.intToRoman(it) } ?: UltimateSuiteMath.romanToInt(romanIn).toString()
            Text("Converted: $out", fontWeight = FontWeight.ExtraBold, color = Color(0xFF8B5CF6))
        }
        LabCard(44, "Morse Code Translator") {
            OutlinedTextField(morseIn, { morseIn = it.take(120) }, label = { Text("Text or Morse (use space & /)") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val isMorse = morseIn.isNotBlank() && morseIn.all { it == '.' || it == '-' || it == '/' || it == ' ' }
            Text(if (isMorse) UltimateSuiteMath.fromMorse(morseIn) else UltimateSuiteMath.toMorse(morseIn), fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
        }
        LabCard(45, "Dice Roller & Coin Flipper") {
            Text(diceOut, fontWeight = FontWeight.ExtraBold, fontSize = 15.sp, color = Color(0xFF0A84FF))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button({ diceOut = "Dice: ${Random.nextInt(1, 7)} & ${Random.nextInt(1, 7)}" }, modifier = Modifier.weight(1f)) { Text("Roll 2 Dice") }
                Button({ diceOut = if (Random.nextBoolean()) "Coin: HEADS" else "Coin: TAILS" }, modifier = Modifier.weight(1f)) { Text("Flip Coin") }
            }
        }
    }
}

// ─── 10. VIDEO SCROLL STABILITY LAB (46–50) ───
@Composable
private fun ScrollStabilitySection() {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val clip = LocalClipboardManager.current
    val ultraSafe by UltimateSuiteStore.ultraSafeScroll.collectAsState()
    val bufferPreset by UltimateSuiteStore.bufferPreset.collectAsState()
    var telemetry by remember { mutableStateOf(ExoPlayerUtils.getCodecTelemetry()) }

    val ramInfo = remember {
        runCatching {
            val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val mi = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(mi)
            "Avail RAM: ${ProSuiteMath.formatBytes(mi.availMem)} / ${ProSuiteMath.formatBytes(mi.totalMem)}"
        }.getOrDefault("RAM info unavailable")
    }
    val freeDisk = remember { runCatching { ProSuiteMath.formatBytes(ctx.cacheDir.usableSpace) }.getOrDefault("N/A") }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        LabCard(46, "Live ExoPlayer Codec Pool Telemetry", "Auto-protects budget devices from decoder exhaustion") {
            Text(
                text = "Active Decoders: ${telemetry.activeCount} • Idle Pool: ${telemetry.idlePoolCount}/${telemetry.poolLimit}\nSoftware Fallbacks: ${telemetry.softwareFallbackCount} • Errored Evicted: ${telemetry.erroredEvictedCount}",
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0A84FF)
            )
            OutlinedButton({ telemetry = ExoPlayerUtils.getCodecTelemetry() }) { Text("Refresh Telemetry") }
        }
        LabCard(47, "Ultra-Safe Video Scroll Shield", "Forces 1 hardware decoder max — recommended if Reels ever crash") {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                Text(if (ultraSafe) "ON — 1 Decoder Shield Active" else "OFF — Standard Adaptive Pool", fontWeight = FontWeight.Bold, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Switch(ultraSafe, {
                    UltimateSuiteStore.setUltraSafeScroll(it)
                    telemetry = ExoPlayerUtils.getCodecTelemetry()
                    Toast.makeText(ctx, if (it) "Ultra-Safe Scroll Shield enabled" else "Adaptive pool restored", Toast.LENGTH_SHORT).show()
                })
            }
        }
        LabCard(48, "Video Buffer Preset", "Choose instant swipe vs lowest RAM usage") {
            SmallChipRow(listOf("instant", "balanced", "eco"), bufferPreset) { mode ->
                UltimateSuiteStore.setBufferPreset(mode)
                telemetry = ExoPlayerUtils.getCodecTelemetry()
                Toast.makeText(ctx, "Video buffer set to $mode", Toast.LENGTH_SHORT).show()
            }
        }
        LabCard(49, "One-Tap Video Cache Purge & Codec Reset") {
            Button(
                onClick = {
                    scope.launch {
                        withContext(Dispatchers.IO) {
                            VideoCacheManager.clearAllEntries(ctx)
                            MediaResolver.clearAllDeadUrls()
                        }
                        ExoPlayerUtils.evictIdlePooledPlayers()
                        telemetry = ExoPlayerUtils.getCodecTelemetry()
                        Toast.makeText(ctx, "Video cache purged & idle decoders reset!", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Purge Video Cache & Reset Pool") }
        }
        LabCard(50, "Storage & Memory Headroom Guard") {
            Text("$ramInfo\nFree Cache Space: $freeDisk (Guard threshold: 80 MB)\nActive Video Prefetches: ${VideoCacheManager.activePrefetchCount()}", fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
            OutlinedButton({
                val report = "Social India Video Stability\n$ramInfo\nFree Disk: $freeDisk\nTelemetry: $telemetry"
                runCatching { clip.setText(AnnotatedString(report)) }
                Toast.makeText(ctx, "Stability report copied", Toast.LENGTH_SHORT).show()
            }) { Text("Copy Stability Report") }
        }
    }
}
