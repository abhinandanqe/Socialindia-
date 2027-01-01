package com.example.ui.components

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
import com.example.utils.DevicePerformanceManager
import com.example.utils.ProSuiteMath
import com.example.utils.ProSuiteStore
import com.example.utils.SocialDeepLinkParser
import com.example.utils.SocialDeepLinkTarget
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private enum class ProHubTab(val label: String) {
    BOOST("Boost"),
    CREATOR("Creator"),
    CHAT("Chat"),
    FOCUS("Focus"),
    TOOLS("Tools")
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProHubBottomSheet(
    onDismiss: () -> Unit,
    onOpenDeepLink: (String) -> Unit = {}
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { ProSuiteStore.init(context) }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    var selectedTab by remember { mutableStateOf(ProHubTab.BOOST) }
    var showUltimateLab by remember { mutableStateOf(false) }
    var showCommerce20 by remember { mutableStateOf(false) }

    if (showUltimateLab) {
        Ultimate50LabSheet(onDismiss = { showUltimateLab = false })
    }
    if (showCommerce20) {
        CreatorCommerce20Sheet(onDismiss = { showCommerce20 = false })
    }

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
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
        ) {
            // Header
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
                            .size(36.dp)
                            .clip(CircleShape)
                            .background(Brush.linearGradient(listOf(Color(0xFF0A84FF), Color(0xFF8B5CF6)))),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Bolt, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Column {
                        Text("Power Hub", fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                        Text("90+ Real Pro Tools • v12.69", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                IconButton(onClick = onDismiss) {
                    Icon(Icons.Default.Close, contentDescription = "Close")
                }
            }

            // Prominent 1-tap banner to launch the new 20-feature Commerce & Live Pro sheet
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF10B981).copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable { showCommerce20 = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Open Commerce & Live Pro 20", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Color(0xFF059669))
                        Text("UPI Links • Invoice • TDS • Live Cues • SEO • India Utils", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.Payments, contentDescription = null, tint = Color(0xFF059669))
                }
            }

            // Prominent 1-tap banner to launch the 50-feature Ultimate Lab
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xFF8B5CF6).copy(alpha = 0.14f),
                border = BorderStroke(1.dp, Color(0xFF8B5CF6).copy(alpha = 0.4f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clickable { showUltimateLab = true }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Open Ultimate 50 Lab", fontWeight = FontWeight.ExtraBold, fontSize = 14.sp, color = Color(0xFF7C3AED))
                        Text("Video Scroll Shield • Finance • Design • Health • Dev", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFF7C3AED))
                }
            }

            // Tab pills
            LazyRow(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(ProHubTab.entries) { tab ->
                    val active = tab == selectedTab
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (active) Color(0xFF0A84FF) else MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.clickable { selectedTab = tab }
                    ) {
                        Text(
                            text = tab.label,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            softWrap = false,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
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
                when (selectedTab) {
                    ProHubTab.BOOST -> item { BoostTabContent(onOpenDeepLink = onOpenDeepLink, onDismiss = onDismiss) }
                    ProHubTab.CREATOR -> item { CreatorTabContent() }
                    ProHubTab.CHAT -> item { ChatToolsTabContent() }
                    ProHubTab.FOCUS -> item { FocusTabContent() }
                    ProHubTab.TOOLS -> item { UtilsTabContent() }
                }
            }
        }
    }
}

@Composable
private fun HubCard(title: String, subtitle: String? = null, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, fontSize = 14.5.sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                if (!subtitle.isNullOrBlank()) {
                    Text(subtitle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            content()
        }
    }
}

// ─────────────────────── 1. BOOST & DIAGNOSTICS ───────────────────────
@Composable
private fun BoostTabContent(onOpenDeepLink: (String) -> Unit, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()

    val perfTier = remember { runCatching { DevicePerformanceManager.getTier(context).name }.getOrDefault("BALANCED") }
    var netGrade by remember { mutableStateOf(ProSuiteStore.inspectNetwork(context)) }
    var cacheBytes by remember { mutableLongStateOf(0L) }
    var isCleaning by remember { mutableStateOf(false) }
    val uploadMode by ProSuiteStore.uploadMode.collectAsState()
    val compactChat by ProSuiteStore.compactChat.collectAsState()
    val snoozeUntil by ProSuiteStore.snoozeUntilMs.collectAsState()
    val crashLogs by ProSuiteStore.crashLogs.collectAsState()

    LaunchedEffect(Unit) {
        cacheBytes = withContext(Dispatchers.IO) { ProSuiteStore.measureCacheBytes(context) }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Device & Network Health
        HubCard("Live Device & Network Health", "Real hardware tier & active connection quality") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = RoundedCornerShape(12.dp), color = Color(0xFF0A84FF).copy(alpha = 0.14f), modifier = Modifier.weight(1f)) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("RAM Tier", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(perfTier, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A84FF))
                    }
                }
                val netColor = when (netGrade) {
                    ProSuiteMath.NetworkGrade.EXCELLENT -> Color(0xFF10B981)
                    ProSuiteMath.NetworkGrade.GOOD -> Color(0xFF0A84FF)
                    ProSuiteMath.NetworkGrade.FAIR -> Color(0xFFF59E0B)
                    ProSuiteMath.NetworkGrade.OFFLINE -> Color(0xFFEF4444)
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = netColor.copy(alpha = 0.14f),
                    modifier = Modifier
                        .weight(1f)
                        .clickable {
                            netGrade = ProSuiteStore.inspectNetwork(context)
                            Toast.makeText(context, "Network refreshed: ${netGrade.label}", Toast.LENGTH_SHORT).show()
                        }
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Text("Network (tap)", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(netGrade.label, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold, color = netColor)
                    }
                }
            }
        }

        // Smart Cache Cleaner
        HubCard("Smart Cache Cleaner", "Safely clears media temp cache without removing logins or drafts") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(ProSuiteMath.formatBytes(cacheBytes), fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
                    Text("Current app cache size", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Button(
                    enabled = !isCleaning,
                    onClick = {
                        isCleaning = true
                        scope.launch {
                            val freed = withContext(Dispatchers.IO) { ProSuiteStore.cleanCachesSafely(context) }
                            cacheBytes = withContext(Dispatchers.IO) { ProSuiteStore.measureCacheBytes(context) }
                            isCleaning = false
                            Toast.makeText(context, "Freed ${ProSuiteMath.formatBytes(freed)}!", Toast.LENGTH_SHORT).show()
                        }
                    }
                ) {
                    Text(if (isCleaning) "Cleaning..." else "Clean Now")
                }
            }
        }

        // Upload Quality Preference
        HubCard("Upload Compression Mode", "Choose clarity vs mobile-data upload speed") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ProSuiteMath.UploadQualityMode.entries.forEach { mode ->
                    val selected = mode == uploadMode
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) Color(0xFF0A84FF) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { ProSuiteStore.setUploadMode(mode) }
                    ) {
                        Text(
                            text = mode.label,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (selected) Color.White else MaterialTheme.colorScheme.onSurface,
                            maxLines = 1,
                            modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        // Compact Chat Density & Notification Snooze
        HubCard("Display & Notification Snooze") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Compact Chat Density", fontWeight = FontWeight.SemiBold, fontSize = 13.5.sp)
                    Text("Fit more messages smoothly on screen", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Switch(checked = compactChat, onCheckedChange = { ProSuiteStore.setCompactChat(it) })
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.3f))
            val now = System.currentTimeMillis()
            val snoozedMin = ((snoozeUntil - now) / 60_000L).coerceAtLeast(0L)
            Text(
                text = if (snoozedMin > 0) "Notifications snoozed (${snoozedMin}m left)" else "Snooze notifications",
                fontWeight = FontWeight.SemiBold,
                fontSize = 13.sp
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                listOf("Off" to 0, "30m" to 30, "1h" to 60, "4h" to 240).forEach { (label, mins) ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if ((mins == 0 && snoozedMin == 0L) || (mins > 0 && snoozedMin in 1..mins)) Color(0xFF8B5CF6) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                ProSuiteStore.setSnoozeMinutes(mins)
                                Toast.makeText(context, if (mins == 0) "Snooze off" else "Snoozed for $label", Toast.LENGTH_SHORT).show()
                            }
                    ) {
                        Text(
                            label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = if ((mins == 0 && snoozedMin == 0L) || (mins > 0 && snoozedMin in 1..mins)) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 8.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
        }

        // Clipboard Link Launcher
        HubCard("Open Copied Social Link", "Only checks clipboard when you tap this button") {
            Button(
                onClick = {
                    val clip = clipboard.getText()?.text?.trim().orEmpty()
                    val parsed = SocialDeepLinkParser.parse(clip)
                    when (parsed) {
                        is SocialDeepLinkTarget.Story -> {
                            onDismiss()
                            onOpenDeepLink("story_viewer/${parsed.id}")
                        }
                        is SocialDeepLinkTarget.Reel -> {
                            com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = parsed.id
                            onDismiss()
                            onOpenDeepLink("reels")
                        }
                        is SocialDeepLinkTarget.Post -> {
                            onDismiss()
                            onOpenDeepLink("post_detail/${parsed.id}")
                        }
                        is SocialDeepLinkTarget.ProfileId -> {
                            onDismiss()
                            onOpenDeepLink("profile/${parsed.userId}")
                        }
                        is SocialDeepLinkTarget.ProfileUsername -> {
                            onDismiss()
                            onOpenDeepLink("profile_username/${parsed.username}")
                        }
                        else -> Toast.makeText(context, "No Social India link found in clipboard", Toast.LENGTH_SHORT).show()
                    }
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Detect & Open Link")
            }
        }

        // Crash Shield Diagnostics
        HubCard("Crash Shield Diagnostics (${crashLogs.size})", "Bounded local ring buffer — zero secrets stored") {
            val fmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.US) }
            if (crashLogs.isEmpty()) {
                Text("No crash or guard events recorded. Smooth sailing!", fontSize = 12.5.sp, color = Color(0xFF10B981), fontWeight = FontWeight.SemiBold)
            } else {
                crashLogs.take(5).forEach { entry ->
                    Text(
                        text = "[${fmt.format(Date(entry.timestamp))}] ${entry.type}: ${entry.message}",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(
                    onClick = {
                        val report = ProSuiteStore.buildDiagnosticReport(context)
                        clipboard.setText(AnnotatedString(report))
                        Toast.makeText(context, "Diagnostics report copied", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.weight(1f)
                ) { Text("Copy Report", fontSize = 12.sp) }
                TextButton(
                    onClick = { ProSuiteStore.clearCrashLogs() },
                    modifier = Modifier.weight(1f)
                ) { Text("Clear Logs", fontSize = 12.sp) }
            }
        }
    }
}

// ─────────────────────── 2. CREATOR STUDIO TOOLS ───────────────────────
@Composable
private fun CreatorTabContent() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val notes by ProSuiteStore.notes.collectAsState()

    var scriptTitle by remember { mutableStateOf("") }
    var scriptBody by remember { mutableStateOf("") }
    var hashKeyword by remember { mutableStateOf("") }
    var styleInput by remember { mutableStateOf("") }
    var selectedFont by remember { mutableStateOf(ProSuiteMath.FontStyle.BOLD) }
    var grossInput by remember { mutableStateOf("1000") }

    val stats = remember(scriptBody) { ProSuiteMath.analyzeCaption(scriptBody) }
    val generatedTags = remember(hashKeyword) { ProSuiteMath.generateHashtags(hashKeyword, 18) }
    val styledOutput = remember(styleInput, selectedFont) { ProSuiteMath.styleText(styleInput, selectedFont) }
    val feeCalc = remember(grossInput) { ProSuiteMath.calculateCreatorPayout(grossInput.toDoubleOrNull() ?: 0.0) }
    val postingWindows = remember { ProSuiteMath.bestPostingWindows() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // Script Notes + Spoken Time Estimator
        HubCard("Reel Script Notes & Pacing Timer", "Auto-estimates spoken seconds (Normal 130 WPM / Fast Reel 165 WPM)") {
            OutlinedTextField(
                value = scriptTitle,
                onValueChange = { scriptTitle = it.take(80) },
                label = { Text("Script title") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            OutlinedTextField(
                value = scriptBody,
                onValueChange = { scriptBody = it.take(4000) },
                label = { Text("Write hook, script, or caption...") },
                minLines = 3,
                maxLines = 6,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                text = "${stats.words} words • ${stats.chars} chars • ~${stats.estimatedSpokenSecondsReel}s Reel / ~${stats.estimatedSpokenSecondsNormal}s normal",
                fontSize = 11.5.sp,
                color = Color(0xFF0A84FF),
                fontWeight = FontWeight.SemiBold
            )
            Button(
                enabled = scriptBody.isNotBlank(),
                onClick = {
                    ProSuiteStore.saveNote(scriptTitle, scriptBody)
                    scriptTitle = ""
                    scriptBody = ""
                    Toast.makeText(context, "Script saved!", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Save Script Note") }
            if (notes.isNotEmpty()) {
                notes.take(4).forEach { n ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(n.title, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(n.body, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            Row {
                                IconButton(onClick = {
                                    clipboard.setText(AnnotatedString(n.body))
                                    Toast.makeText(context, "Copied script", Toast.LENGTH_SHORT).show()
                                }) { Icon(Icons.Default.ContentCopy, contentDescription = "Copy", modifier = Modifier.size(18.dp)) }
                                IconButton(onClick = { ProSuiteStore.deleteNote(n.id) }) {
                                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }

        // Hashtag Generator
        HubCard("Smart Hashtag Generator", "Up to 18 targeted tags (Instagram safe max 30)") {
            OutlinedTextField(
                value = hashKeyword,
                onValueChange = { hashKeyword = it.take(60) },
                label = { Text("Topic (e.g. comedy, music, travel, food, tech)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Text(generatedTags.joinToString(" "), fontSize = 12.5.sp, color = Color(0xFF0A84FF))
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(generatedTags.joinToString(" ")))
                    Toast.makeText(context, "${generatedTags.size} hashtags copied!", Toast.LENGTH_SHORT).show()
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text("Copy ${generatedTags.size} Hashtags") }
        }

        // Fancy Font Styler
        HubCard("Fancy Unicode Font Styler", "Stand out in bios, captions & comments") {
            OutlinedTextField(
                value = styleInput,
                onValueChange = { styleInput = it.take(120) },
                label = { Text("Type text to style...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(ProSuiteMath.FontStyle.entries) { fs ->
                    val sel = fs == selectedFont
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) Color(0xFF8B5CF6) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier.clickable { selectedFont = fs }
                    ) {
                        Text(fs.label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold, color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp))
                    }
                }
            }
            if (styledOutput.isNotBlank()) {
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(styledOutput, fontSize = 14.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = {
                            clipboard.setText(AnnotatedString(styledOutput))
                            Toast.makeText(context, "Styled text copied!", Toast.LENGTH_SHORT).show()
                        }) { Icon(Icons.Default.ContentCopy, contentDescription = "Copy") }
                    }
                }
            }
        }

        // Creator Payout & GST Calculator
        HubCard("Creator Earnings & Fee Calculator", "Estimate net payout (15% fee + 18% GST on fee)") {
            OutlinedTextField(
                value = grossInput,
                onValueChange = { grossInput = it.filter { c -> c.isDigit() || c == '.' }.take(10) },
                label = { Text("Gross earning (₹)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Platform fee: ₹${feeCalc.platformFeeInr}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text("GST: ₹${feeCalc.gstOnFeeInr}", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Estimated Net Payout: ₹${feeCalc.netPayoutInr}", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF10B981))
        }

        // Best Posting Time Advisor
        HubCard("IST Peak Posting Windows", "Recommended creator schedule based on your clock") {
            postingWindows.forEach { w ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text(w.label, fontSize = 13.sp, fontWeight = if (w.activeNow) FontWeight.Bold else FontWeight.Medium)
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (w.activeNow) Color(0xFF10B981).copy(alpha = 0.16f) else MaterialTheme.colorScheme.surface
                    ) {
                        Text(
                            text = if (w.activeNow) "${w.timeRange} • NOW" else w.timeRange,
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (w.activeNow) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

// ─────────────────────── 3. CHAT TOOLS ───────────────────────
@Composable
private fun ChatToolsTabContent() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val replies by ProSuiteStore.quickReplies.collectAsState()
    var newReply by remember { mutableStateOf("") }
    var phraseInput by remember { mutableStateOf("") }
    var linkType by remember { mutableStateOf("reel") }
    var linkId by remember { mutableStateOf("") }

    val emojiSuggestions = remember(phraseInput) { ProSuiteMath.suggestEmojisForText(phraseInput, 5) }
    val builtLink = remember(linkType, linkId) {
        val id = linkId.trim()
        if (id.isBlank()) "" else when (linkType) {
            "story" -> SocialDeepLinkParser.canonicalStoryUrl(id)
            "post" -> SocialDeepLinkParser.canonicalPostUrl(id)
            "u" -> SocialDeepLinkParser.canonicalProfileUrl(id)
            "audio" -> SocialDeepLinkParser.canonicalAudioUrl(id)
            else -> SocialDeepLinkParser.canonicalReelUrl(id)
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HubCard("Saved Quick Replies", "Instantly appear as 1-tap chips inside Messenger") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newReply,
                    onValueChange = { newReply = it.take(120) },
                    label = { Text("Add quick reply...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(
                    enabled = newReply.isNotBlank(),
                    onClick = {
                        ProSuiteStore.addQuickReply(newReply)
                        newReply = ""
                    }
                ) { Text("Add") }
            }
            replies.forEach { r ->
                Surface(shape = RoundedCornerShape(12.dp), color = MaterialTheme.colorScheme.surface, modifier = Modifier.fillMaxWidth()) {
                    Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                        Text(r, fontSize = 13.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { ProSuiteStore.removeQuickReply(r) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove", tint = Color(0xFFEF4444), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        HubCard("Smart Emoji Phrase Matcher", "Try typing: pyar, chai, birthday, badiya, shukriya, paisa") {
            OutlinedTextField(
                value = phraseInput,
                onValueChange = { phraseInput = it.take(80) },
                label = { Text("Type a message phrase...") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (emojiSuggestions.isNotEmpty()) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    emojiSuggestions.forEach { e ->
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.surface,
                            modifier = Modifier.clickable {
                                clipboard.setText(AnnotatedString(e))
                                Toast.makeText(context, "$e copied", Toast.LENGTH_SHORT).show()
                            }
                        ) { Text(e, fontSize = 22.sp, modifier = Modifier.padding(8.dp)) }
                    }
                }
            }
        }

        HubCard("Canonical Deep-Link Builder", "Build exact Story/Reel/Post/Profile/Audio links") {
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf("story", "reel", "post", "u", "audio").forEach { kind ->
                    val sel = kind == linkType
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = if (sel) Color(0xFF0A84FF) else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .clickable { linkType = kind }
                    ) {
                        Text(
                            kind.uppercase(),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.Bold,
                            color = if (sel) Color.White else MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(vertical = 7.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                }
            }
            OutlinedTextField(
                value = linkId,
                onValueChange = { linkId = it.take(80) },
                label = { Text("Content ID or username") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )
            if (builtLink.isNotBlank()) {
                Text(builtLink, fontSize = 11.5.sp, color = Color(0xFF0A84FF))
                Button(
                    onClick = {
                        clipboard.setText(AnnotatedString(builtLink))
                        Toast.makeText(context, "Canonical link copied!", Toast.LENGTH_SHORT).show()
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Text("Copy Canonical Link") }
            }
        }
    }
}

// ─────────────────────── 4. FOCUS & HABITS ───────────────────────
@Composable
private fun FocusTabContent() {
    val context = LocalContext.current
    val endMs by ProSuiteStore.pomodoroEndMs.collectAsState()
    val label by ProSuiteStore.pomodoroLabel.collectAsState()
    val doneToday by ProSuiteStore.pomodoroDoneToday.collectAsState()
    val habits by ProSuiteStore.habits.collectAsState()
    var newHabit by remember { mutableStateOf("") }
    var remainingMs by remember { mutableLongStateOf(0L) }

    LaunchedEffect(endMs) {
        while (endMs > 0L) {
            val left = endMs - System.currentTimeMillis()
            if (left <= 0L) {
                remainingMs = 0L
                ProSuiteStore.stopPomodoro(completed = true)
                Toast.makeText(context, "Focus session complete! Great job!", Toast.LENGTH_LONG).show()
                break
            }
            remainingMs = left
            delay(1000L)
        }
        if (endMs == 0L) remainingMs = 0L
    }

    val today = remember { ProSuiteStore.todayKey() }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HubCard("Pomodoro Focus Timer", "Persists even when you close this sheet • Done today: $doneToday") {
            Text(
                text = if (endMs > 0L) ProSuiteMath.formatTimerClock(remainingMs) else "Ready",
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                color = if (endMs > 0L) Color(0xFF0A84FF) else MaterialTheme.colorScheme.onSurface
            )
            if (endMs > 0L) {
                Text("Active: $label", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Button(onClick = { ProSuiteStore.stopPomodoro(false) }, modifier = Modifier.fillMaxWidth()) { Text("Stop Timer") }
            } else {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf("15m" to 15, "25m" to 25, "45m" to 45, "5m Break" to 5).forEach { (lbl, mins) ->
                        OutlinedButton(
                            onClick = { ProSuiteStore.startPomodoro(mins, lbl) },
                            contentPadding = PaddingValues(horizontal = 4.dp, vertical = 8.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text(lbl, fontSize = 11.sp, maxLines = 1) }
                    }
                }
            }
        }

        HubCard("Daily Creator Streak Habits", "Build consistency every day") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = newHabit,
                    onValueChange = { newHabit = it.take(60) },
                    label = { Text("Add habit...") },
                    singleLine = true,
                    modifier = Modifier.weight(1f)
                )
                Button(enabled = newHabit.isNotBlank(), onClick = {
                    ProSuiteStore.addHabit(newHabit)
                    newHabit = ""
                }) { Text("Add") }
            }
            habits.forEach { h ->
                val done = h.lastCompletedDate == today
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (done) Color(0xFF10B981).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { ProSuiteStore.toggleHabitToday(h.id) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.weight(1f)) {
                            Icon(
                                imageVector = if (done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                                contentDescription = null,
                                tint = if (done) Color(0xFF059669) else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(h.title, fontSize = 13.sp, fontWeight = if (done) FontWeight.Bold else FontWeight.Normal)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("🔥 ${h.streak}", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color(0xFFF59E0B))
                            IconButton(onClick = { ProSuiteStore.deleteHabit(h.id) }, modifier = Modifier.size(30.dp)) {
                                Icon(Icons.Default.Close, contentDescription = "Remove", modifier = Modifier.size(16.dp))
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────── 5. QUICK UTILITIES ───────────────────────
@Composable
private fun UtilsTabContent() {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var billText by remember { mutableStateOf("1200") }
    var tipText by remember { mutableStateOf("10") }
    var peopleText by remember { mutableStateOf("3") }
    val split = remember(billText, tipText, peopleText) {
        ProSuiteMath.splitBill(
            billText.toDoubleOrNull() ?: 0.0,
            tipText.toDoubleOrNull() ?: 0.0,
            peopleText.toIntOrNull() ?: 1
        )
    }

    var pwInput by remember { mutableStateOf("") }
    val pwAudit = remember(pwInput) { ProSuiteMath.auditPasswordStrength(pwInput) }

    var capText by remember { mutableStateOf("") }
    val capStats = remember(capText) { ProSuiteMath.analyzeCaption(capText) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        HubCard("Instant Bill Splitter", "Zero-eval safe math for trips & hangouts") {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(value = billText, onValueChange = { billText = it.filter { c -> c.isDigit() || c == '.' }.take(9) }, label = { Text("Bill ₹") }, singleLine = true, modifier = Modifier.weight(1f))
                OutlinedTextField(value = tipText, onValueChange = { tipText = it.filter { c -> c.isDigit() || c == '.' }.take(5) }, label = { Text("Tip %") }, singleLine = true, modifier = Modifier.weight(0.8f))
                OutlinedTextField(value = peopleText, onValueChange = { peopleText = it.filter { c -> c.isDigit() }.take(3) }, label = { Text("People") }, singleLine = true, modifier = Modifier.weight(0.7f))
            }
            Text("Total: ₹${split.total} (Tip ₹${split.tipAmount}) • Per Person: ₹${split.perPerson}", fontSize = 13.5.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF0A84FF))
        }

        HubCard("Local Password Strength Auditor", "100% offline — never leaves your phone") {
            OutlinedTextField(value = pwInput, onValueChange = { pwInput = it.take(64) }, label = { Text("Test a password...") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            if (pwInput.isNotEmpty()) {
                val color = when {
                    pwAudit.score >= 85 -> Color(0xFF10B981)
                    pwAudit.score >= 65 -> Color(0xFF0A84FF)
                    pwAudit.score >= 40 -> Color(0xFFF59E0B)
                    else -> Color(0xFFEF4444)
                }
                LinearProgressIndicator(progress = { pwAudit.score / 100f }, color = color, modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)))
                Text("${pwAudit.label} (${pwAudit.score}/100)", fontSize = 12.5.sp, fontWeight = FontWeight.Bold, color = color)
                pwAudit.suggestions.forEach { s ->
                    Text("• $s", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }

        HubCard("Caption Cleaner & Toolkit", "Fix messy spacing, Title Case & count tags/mentions") {
            OutlinedTextField(value = capText, onValueChange = { capText = it.take(2200) }, label = { Text("Paste caption to clean...") }, minLines = 2, maxLines = 5, modifier = Modifier.fillMaxWidth())
            Text("${capStats.words} words • ${capStats.chars} chars • ${capStats.hashtags} #tags • ${capStats.mentions} @mentions", fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { capText = ProSuiteMath.cleanCaptionSpacing(capText) }, modifier = Modifier.weight(1f)) { Text("Clean Spaces", fontSize = 11.5.sp) }
                OutlinedButton(onClick = { capText = ProSuiteMath.toTitleCase(capText) }, modifier = Modifier.weight(1f)) { Text("Title Case", fontSize = 11.5.sp) }
                Button(onClick = {
                    clipboard.setText(AnnotatedString(capText))
                    Toast.makeText(context, "Caption copied", Toast.LENGTH_SHORT).show()
                }, modifier = Modifier.weight(0.8f)) { Text("Copy", fontSize = 11.5.sp) }
            }
        }
    }
}
