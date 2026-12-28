package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForwardIos
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.*
import com.example.repository.MonetizationRepository
import com.example.utils.NumberFormatUtils
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val EmeraldAccent = Color(0xFF10B981)
private val MetaBlue = Color(0xFF1877F2)
private val StudioGold = Color(0xFFF59E0B)
private val StudioPink = Color(0xFFEC4899)
private val StudioPurple = Color(0xFF8B5CF6)
private val StudioCyan = Color(0xFF06B6D4)
private val DangerRed = Color(0xFFEF4444)

private fun formatInr(amount: Double): String =
    "₹${String.format(Locale.US, "%,.2f", amount)}"

private fun formatInrCompact(amount: Double): String =
    if (amount >= 1000.0) "₹${NumberFormatUtils.formatCount(amount.coerceIn(0.0, Int.MAX_VALUE.toDouble()).toInt())}"
    else "₹${String.format(Locale.US, "%.0f", amount)}"

private fun formatCountSafe(value: Long): String =
    NumberFormatUtils.formatCount(value.coerceIn(0L, Int.MAX_VALUE.toLong()).toInt())

private fun formatDurationShort(totalSeconds: Long): String {
    val mins = totalSeconds / 60L
    val hrs = mins / 60L
    return when {
        hrs > 0 -> "${hrs}h ${mins % 60L}m"
        mins > 0 -> "${mins}m"
        else -> "${totalSeconds}s"
    }
}

@Composable
internal fun CreatorRevenueMixCard(
    mix: RevenueMixSummary,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(18.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        "Revenue Breakdown",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 15.5.sp
                    )
                    Text(
                        "Estimated mix across all creator tools (30 days)",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = EmeraldAccent.copy(alpha = 0.14f)
                ) {
                    Text(
                        formatInr(mix.totalInr),
                        color = EmeraldAccent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            val activeSlices = mix.slices.filter { it.amountInr > 0.0 }
            val trackColor = MaterialTheme.colorScheme.surfaceVariant

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Box(
                    modifier = Modifier.size(104.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val stroke = 13.dp.toPx()
                        val pad = stroke / 2f
                        val arcSize = Size(size.width - stroke, size.height - stroke)
                        if (activeSlices.isEmpty()) {
                            drawArc(
                                color = trackColor,
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(pad, pad),
                                size = arcSize,
                                style = Stroke(width = stroke, cap = StrokeCap.Round)
                            )
                        } else {
                            var startAngle = -90f
                            activeSlices.forEach { slice ->
                                val sweep = (slice.sharePct * 360f).coerceAtLeast(4f)
                                drawArc(
                                    color = Color(slice.colorHex),
                                    startAngle = startAngle,
                                    sweepAngle = (sweep - 2f).coerceAtLeast(2f),
                                    useCenter = false,
                                    topLeft = Offset(pad, pad),
                                    size = arcSize,
                                    style = Stroke(width = stroke, cap = StrokeCap.Butt)
                                )
                                startAngle += sweep
                            }
                        }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(
                            if (activeSlices.isEmpty()) "0" else "${activeSlices.size}",
                            fontWeight = FontWeight.Black,
                            fontSize = 18.sp
                        )
                        Text(
                            if (activeSlices.size == 1) "source" else "sources",
                            fontSize = 9.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    mix.slices.take(6).forEach { slice ->
                        val pctText = if (mix.totalInr > 0.0) {
                            "${(slice.sharePct * 100f).toInt()}%"
                        } else "0%"
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(8.dp)
                                    .clip(CircleShape)
                                    .background(Color(slice.colorHex))
                            )
                            Spacer(modifier = Modifier.width(7.dp))
                            Text(
                                slice.label,
                                fontSize = 11.5.sp,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                formatInrCompact(slice.amountInr),
                                fontWeight = FontWeight.Bold,
                                fontSize = 11.5.sp
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                pctText,
                                fontSize = 10.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.widthIn(min = 28.dp),
                                textAlign = TextAlign.End
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun CreatorToolsQuickGrid(
    monetizedPostsCount: Int,
    unlockedBonusesCount: Int,
    exclusiveCount: Int,
    activeSubscribers: Int,
    activeCollabsCount: Int,
    onOpenVideosTab: () -> Unit,
    onOpenBonusesTab: () -> Unit,
    onOpenExclusiveTab: () -> Unit,
    onOpenSubscriptionsTab: () -> Unit,
    onOpenBrandDealsTab: () -> Unit,
    onOpenAnalytics: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(
            "Professional Creator Suite",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 15.5.sp
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CreatorQuickTile(
                icon = Icons.Default.OndemandVideo,
                label = "In-Stream\nAds",
                badge = "$monetizedPostsCount active",
                tint = MetaBlue,
                onClick = onOpenVideosTab,
                modifier = Modifier.weight(1f)
            )
            CreatorQuickTile(
                icon = Icons.Default.AutoAwesome,
                label = "Reels\nBonuses",
                badge = "$unlockedBonusesCount/5 tiers",
                tint = StudioPink,
                onClick = onOpenBonusesTab,
                modifier = Modifier.weight(1f)
            )
            CreatorQuickTile(
                icon = Icons.Default.WorkspacePremium,
                label = "Exclusive\nContent",
                badge = "$exclusiveCount items",
                tint = StudioGold,
                onClick = onOpenExclusiveTab,
                modifier = Modifier.weight(1f)
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CreatorQuickTile(
                icon = Icons.Default.Loyalty,
                label = "Fan\nSubs",
                badge = "$activeSubscribers active",
                tint = StudioPurple,
                onClick = onOpenSubscriptionsTab,
                modifier = Modifier.weight(1f)
            )
            CreatorQuickTile(
                icon = Icons.Default.Handshake,
                label = "Brand\nDeals",
                badge = "$activeCollabsCount open",
                tint = EmeraldAccent,
                onClick = onOpenBrandDealsTab,
                modifier = Modifier.weight(1f)
            )
            CreatorQuickTile(
                icon = Icons.Default.Insights,
                label = "Deep\nInsights",
                badge = "Studio",
                tint = StudioCyan,
                onClick = onOpenAnalytics,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun CreatorQuickTile(
    icon: ImageVector,
    label: String,
    badge: String,
    tint: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, tint.copy(alpha = 0.25f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(tint.copy(alpha = 0.14f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            }
            Text(
                label,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                lineHeight = 14.sp,
                textAlign = TextAlign.Center
            )
            Text(
                badge,
                fontSize = 9.5.sp,
                color = tint,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
internal fun CreatorPolicyHealthCard(
    report: PolicyHealthReport,
    modifier: Modifier = Modifier
) {
    val scoreColor = when {
        report.score >= 90 -> EmeraldAccent
        report.score >= 70 -> MetaBlue
        report.score >= 50 -> StudioGold
        else -> DangerRed
    }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, scoreColor.copy(alpha = 0.30f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(modifier = Modifier.size(56.dp), contentAlignment = Alignment.Center) {
                    val trackColor = MaterialTheme.colorScheme.surfaceVariant
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val sw = 6.dp.toPx()
                        val pad = sw / 2f
                        val s = Size(size.width - sw, size.height - sw)
                        drawArc(
                            color = trackColor,
                            startAngle = 0f,
                            sweepAngle = 360f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = s,
                            style = Stroke(sw, cap = StrokeCap.Round)
                        )
                        drawArc(
                            color = scoreColor,
                            startAngle = -90f,
                            sweepAngle = (report.score / 100f) * 360f,
                            useCenter = false,
                            topLeft = Offset(pad, pad),
                            size = s,
                            style = Stroke(sw, cap = StrokeCap.Round)
                        )
                    }
                    Text("${report.score}", fontWeight = FontWeight.Black, fontSize = 15.sp, color = scoreColor)
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Account & Policy Health", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Spacer(modifier = Modifier.width(6.dp))
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = scoreColor.copy(alpha = 0.14f)
                        ) {
                            Text(
                                report.gradeLabel,
                                color = scoreColor,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(
                        "Partner Monetization, Copyright & Branded Content compliance",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            report.checks.forEach { check ->
                val iconColor = when {
                    check.passed -> EmeraldAccent
                    check.isWarning -> StudioGold
                    else -> DangerRed
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = when {
                            check.passed -> Icons.Default.VerifiedUser
                            check.isWarning -> Icons.Default.WarningAmber
                            else -> Icons.Default.GppBad
                        },
                        contentDescription = null,
                        tint = iconColor,
                        modifier = Modifier
                            .padding(top = 1.dp)
                            .size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(check.title, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                        Text(check.detail, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }
}

@Composable
internal fun CreatorGrowthTipsCard(
    tips: List<CreatorGrowthTip>,
    onAction: (String) -> Unit
) {
    if (tips.isEmpty()) return
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Lightbulb, contentDescription = null, tint = StudioGold, modifier = Modifier.size(19.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Recommended Actions to Earn More", fontWeight = FontWeight.ExtraBold, fontSize = 14.5.sp)
            }
            tips.forEach { tip ->
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onAction(tip.actionKey) },
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Text(tip.title, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MetaBlue.copy(alpha = 0.14f)
                                ) {
                                    Text(
                                        tip.impactLabel,
                                        color = MetaBlue,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                tip.detail,
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                lineHeight = 15.sp
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowForwardIos,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreatorContentMonetizationTab(
    posts: List<MonetizedPostItem>,
    settings: MonetizationSettings,
    isMonetizationActive: Boolean,
    onPostUpdated: () -> Unit,
    onPromotePost: (String) -> Unit,
    onOpenPost: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var searchQuery by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf("All") }
    var selectedSort by remember { mutableStateOf("Top Earning") }
    var visibleLimit by remember(searchQuery, selectedFilter, selectedSort) { mutableIntStateOf(20) }
    var editingPost by remember { mutableStateOf<MonetizedPostItem?>(null) }

    val filters = listOf("All", "Reels", "Videos", "Photos", "Monetized", "Limited", "Paused", "Branded")
    val sorts = listOf("Top Earning", "Most Views", "Latest")

    val filtered = remember(posts, searchQuery, selectedFilter, selectedSort) {
        val base = posts.filter { item ->
            val qMatch = searchQuery.isBlank() ||
                item.title.contains(searchQuery, ignoreCase = true) ||
                item.brandPartnerName.contains(searchQuery, ignoreCase = true)
            val fMatch = when (selectedFilter) {
                "Reels" -> item.mediaKind == PostMediaKind.REEL
                "Videos" -> item.mediaKind == PostMediaKind.VIDEO
                "Photos" -> item.mediaKind == PostMediaKind.PHOTO
                "Monetized" -> item.state == PostMonetizationState.MONETIZED
                "Limited" -> item.state == PostMonetizationState.LIMITED
                "Paused" -> item.state == PostMonetizationState.PAUSED
                "Branded" -> item.isBrandedContent
                else -> true
            }
            qMatch && fMatch
        }
        when (selectedSort) {
            "Most Views" -> base.sortedByDescending { it.views }
            "Latest" -> base.sortedByDescending { it.createdAtMillis }
            else -> base.sortedByDescending { it.finalizedEarningsInr ?: it.estimatedEarningsInr }
        }
    }

    val totalEst = remember(posts) { posts.sumOf { it.estimatedEarningsInr } }
    val totalFinal = remember(posts) { posts.mapNotNull { it.finalizedEarningsInr }.sum() }
    val activeCount = remember(posts) { posts.count { it.state == PostMonetizationState.MONETIZED } }
    val attentionCount = remember(posts) {
        posts.count { it.state == PostMonetizationState.LIMITED || it.state == PostMonetizationState.PAUSED }
    }
    val avgRpm = remember(posts) {
        val eligible = posts.filter { it.rpmInr > 0.0 }
        if (eligible.isNotEmpty()) eligible.map { it.rpmInr }.average() else settings.reelCpmInr
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Executive Summary Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF0B132B), Color(0xFF1C2541), Color(0xFF134E4A))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            "Content Monetization",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.5.sp
                        )
                        Text(
                            "Tap any Video, Reel or Post to manage ads, gifts & brand tags",
                            color = Color.White.copy(alpha = 0.72f),
                            fontSize = 11.sp
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color.White.copy(alpha = 0.14f)
                    ) {
                        Text(
                            "Avg ₹${String.format(Locale.US, "%.0f", avgRpm)} RPM",
                            color = Color(0xFF6EE7B7),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp)
                        )
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HeroStatPill("Monetized", "$activeCount/${posts.size}", Color(0xFF4ADE80))
                    HeroStatPill("Attention", "$attentionCount", Color(0xFFFBBF24))
                    HeroStatPill("Est. Total", formatInrCompact(totalEst), Color(0xFF38BDF8))
                    HeroStatPill("Finalized", formatInrCompact(totalFinal), Color.White)
                }
            }
        }

        if (!isMonetizationActive) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = StudioGold.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, StudioGold.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(Icons.Default.Info, contentDescription = null, tint = StudioGold, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        "You can configure per-post ads, gifts & paid partnership tags now. Earnings start once your creator account is approved.",
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp
                    )
                }
            }
        }

        // Search
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            placeholder = { Text("Search videos, reels, captions or brand partner...", fontSize = 12.5.sp) },
            leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                    }
                }
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("monetization_content_search")
        )

        // Filter Chips
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            filters.forEach { f ->
                FilterChip(
                    selected = selectedFilter == f,
                    onClick = { selectedFilter = f },
                    label = { Text(f, fontSize = 11.5.sp) },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MetaBlue,
                        selectedLabelColor = Color.White
                    )
                )
            }
        }

        // Sort Chips
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(Icons.Default.Sort, contentDescription = null, modifier = Modifier.size(15.dp), tint = MaterialTheme.colorScheme.onSurfaceVariant)
            sorts.forEach { s ->
                val active = selectedSort == s
                Surface(
                    shape = RoundedCornerShape(8.dp),
                    color = if (active) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.clickable { selectedSort = s }
                ) {
                    Text(
                        s,
                        fontSize = 10.5.sp,
                        fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                        color = if (active) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                    )
                }
            }
            Spacer(modifier = Modifier.weight(1f))
            Text(
                "${filtered.size} items",
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (filtered.isEmpty()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(28.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.VideoLibrary, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(40.dp))
                    Text("No matching content found", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                    Text(
                        "Publish Videos, Reels or Photos to monitor qualified views, RPM & per-post monetization controls.",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            }
        } else {
            val visibleItems = remember(filtered, visibleLimit) { filtered.take(visibleLimit) }
            visibleItems.forEach { item ->
                key(item.postId) {
                    MonetizedPostRowCard(
                        item = item,
                        onClick = { editingPost = item }
                    )
                }
            }
            if (filtered.size > visibleLimit) {
                OutlinedButton(
                    onClick = { visibleLimit += 20 },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        "Show more (${filtered.size - visibleLimit} remaining)",
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.5.sp
                    )
                }
            }
        }
    }

    val target = editingPost
    if (target != null) {
        PostMonetizationControlsSheet(
            item = target,
            onDismiss = { editingPost = null },
            onSave = { monEnabled, adsEnabled, giftsEnabled, branded, partner ->
                scope.launch {
                    val result = MonetizationRepository.updatePostMonetizationPreferences(
                        postId = target.postId,
                        monetizationEnabled = monEnabled,
                        inStreamAdsEnabled = adsEnabled,
                        giftsEnabled = giftsEnabled,
                        isBrandedContent = branded,
                        brandPartnerName = partner
                    )
                    if (result.isSuccess) {
                        Toast.makeText(context, "Monetization settings saved", Toast.LENGTH_SHORT).show()
                        editingPost = null
                        onPostUpdated()
                    } else {
                        Toast.makeText(
                            context,
                            "Update failed: ${result.exceptionOrNull()?.message ?: "Check connection"}",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            },
            onPromotePost = {
                editingPost = null
                onPromotePost(target.postId)
            },
            onOpenPost = {
                editingPost = null
                onOpenPost(target.postId)
            }
        )
    }
}

@Composable
private fun HeroStatPill(label: String, value: String, color: Color) {
    Column {
        Text(value, color = color, fontWeight = FontWeight.ExtraBold, fontSize = 15.5.sp)
        Text(label, color = Color.White.copy(alpha = 0.68f), fontSize = 10.sp)
    }
}

@Composable
private fun MonetizedPostRowCard(
    item: MonetizedPostItem,
    onClick: () -> Unit
) {
    val (statusBg, statusFg, statusIcon) = when (item.state) {
        PostMonetizationState.MONETIZED -> Triple(EmeraldAccent.copy(alpha = 0.14f), EmeraldAccent, Icons.Default.AttachMoney)
        PostMonetizationState.PAUSED -> Triple(Color(0xFF64748B).copy(alpha = 0.16f), Color(0xFF64748B), Icons.Default.PauseCircle)
        PostMonetizationState.LIMITED -> Triple(StudioGold.copy(alpha = 0.16f), StudioGold, Icons.Default.WarningAmber)
        PostMonetizationState.RESTRICTED -> Triple(DangerRed.copy(alpha = 0.15f), DangerRed, Icons.Default.Block)
        PostMonetizationState.NOT_ELIGIBLE -> Triple(MetaBlue.copy(alpha = 0.14f), MetaBlue, Icons.Default.Lock)
    }
    val dateFmt = remember { SimpleDateFormat("dd MMM", Locale.getDefault()) }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF1E293B)),
                    contentAlignment = Alignment.Center
                ) {
                    if (item.thumbnailUrl.isNotBlank()) {
                        AsyncImage(
                            model = item.thumbnailUrl,
                            contentDescription = item.title,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = when (item.mediaKind) {
                                PostMediaKind.REEL -> Icons.Default.Movie
                                PostMediaKind.VIDEO -> Icons.Default.PlayCircle
                                PostMediaKind.PHOTO -> Icons.Default.Image
                            },
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.8f)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(4.dp),
                        color = Color.Black.copy(alpha = 0.68f),
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(4.dp)
                    ) {
                        Text(
                            item.mediaKind.label.uppercase(Locale.US),
                            color = Color.White,
                            fontSize = 8.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Surface(shape = RoundedCornerShape(6.dp), color = statusBg) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(statusIcon, contentDescription = null, tint = statusFg, modifier = Modifier.size(11.dp))
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(item.state.label, color = statusFg, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        if (item.isBrandedContent) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = StudioPurple.copy(alpha = 0.14f)
                            ) {
                                Text(
                                    "Paid Partner",
                                    color = StudioPurple,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                        if (item.isExclusive) {
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = StudioGold.copy(alpha = 0.16f)
                            ) {
                                Text(
                                    "Exclusive",
                                    color = StudioGold,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }

                    Text(
                        item.title,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        buildString {
                            append("${formatCountSafe(item.views)} views")
                            append(" • ${formatDurationShort(item.estimatedWatchSeconds)} watch")
                            if (item.createdAtMillis > 0L) {
                                append(" • ${dateFmt.format(Date(item.createdAtMillis))}")
                            }
                        },
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = formatInr(item.finalizedEarningsInr ?: item.estimatedEarningsInr),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.5.sp,
                        color = if (item.finalizedEarningsInr != null) EmeraldAccent else MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = if (item.finalizedEarningsInr != null) "Finalized" else "Est. ₹",
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = if (item.finalizedEarningsInr != null) EmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "₹${String.format(Locale.US, "%.0f", item.rpmInr)} RPM",
                        fontSize = 9.5.sp,
                        color = MetaBlue,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MiniToggleChip("Ads", item.inStreamAdsEnabled && item.monetizationEnabled)
                    MiniToggleChip("Gifts", item.giftsEnabled && item.monetizationEnabled)
                    Text(
                        "ER ${String.format(Locale.US, "%.1f%%", item.engagementRatePct)}",
                        fontSize = 10.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Controls", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = MetaBlue)
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(Icons.Default.Tune, contentDescription = null, tint = MetaBlue, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}

@Composable
private fun MiniToggleChip(label: String, enabled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
        Box(
            modifier = Modifier
                .size(6.dp)
                .clip(CircleShape)
                .background(if (enabled) EmeraldAccent else Color.Gray.copy(alpha = 0.5f))
        )
        Text(
            "$label ${if (enabled) "On" else "Off"}",
            fontSize = 10.sp,
            color = if (enabled) EmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PostMonetizationControlsSheet(
    item: MonetizedPostItem,
    onDismiss: () -> Unit,
    onSave: (Boolean, Boolean, Boolean, Boolean, String) -> Unit,
    onPromotePost: () -> Unit,
    onOpenPost: () -> Unit
) {
    var monEnabled by remember(item.postId) { mutableStateOf(item.monetizationEnabled) }
    var adsEnabled by remember(item.postId) { mutableStateOf(item.inStreamAdsEnabled) }
    var giftsEnabled by remember(item.postId) { mutableStateOf(item.giftsEnabled) }
    var branded by remember(item.postId) { mutableStateOf(item.isBrandedContent) }
    var partnerName by remember(item.postId) { mutableStateOf(item.brandPartnerName) }
    var isSaving by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Post Monetization Controls", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            Text(
                item.title,
                fontSize = 13.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text("Qualified Views", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatCountSafe(item.qualifiedViews), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                    }
                    Column {
                        Text("Estimated", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(formatInr(item.estimatedEarningsInr), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = MetaBlue)
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Text("Finalized", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            item.finalizedEarningsInr?.let { formatInr(it) } ?: "Pending",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = EmeraldAccent
                        )
                    }
                }
            }

            ControlSwitchRow(
                title = "Monetization Enabled",
                subtitle = "Master switch for earning on this ${item.mediaKind.label.lowercase()}",
                checked = monEnabled,
                onCheckedChange = { monEnabled = it }
            )
            ControlSwitchRow(
                title = "In-Stream & Overlay Ads",
                subtitle = "Allow eligible ads to earn estimated RPM",
                checked = adsEnabled && monEnabled,
                enabled = monEnabled,
                onCheckedChange = { adsEnabled = it }
            )
            ControlSwitchRow(
                title = "Stars & Super Gifts",
                subtitle = "Let fans send appreciation gifts directly on this post",
                checked = giftsEnabled && monEnabled,
                enabled = monEnabled,
                onCheckedChange = { giftsEnabled = it }
            )
            ControlSwitchRow(
                title = "Paid Partnership Label",
                subtitle = "Disclose sponsored content or brand collaboration",
                checked = branded,
                onCheckedChange = { branded = it }
            )

            if (branded) {
                OutlinedTextField(
                    value = partnerName,
                    onValueChange = { if (it.length <= 80) partnerName = it },
                    label = { Text("Brand Partner Name") },
                    placeholder = { Text("e.g., Boat Lifestyle India") },
                    singleLine = true,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                OutlinedButton(
                    onClick = onOpenPost,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Text("View Post", fontWeight = FontWeight.Bold)
                }
                OutlinedButton(
                    onClick = onPromotePost,
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.RocketLaunch, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(modifier = Modifier.width(5.dp))
                    Text("Boost Post", fontWeight = FontWeight.Bold)
                }
            }

            Button(
                onClick = {
                    isSaving = true
                    onSave(monEnabled, adsEnabled, giftsEnabled, branded, partnerName)
                },
                enabled = !isSaving,
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MetaBlue),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
            ) {
                Text(if (isSaving) "Saving..." else "Save Monetization Settings", fontWeight = FontWeight.ExtraBold)
            }

            Spacer(modifier = Modifier.height(10.dp))
        }
    }
}

@Composable
private fun ControlSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                title,
                fontWeight = FontWeight.Bold,
                fontSize = 13.5.sp,
                color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.45f)
            )
            Text(
                subtitle,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            enabled = enabled,
            onCheckedChange = onCheckedChange
        )
    }
}

@Composable
internal fun CreatorBonusesAndMilestonesTab(
    milestones: List<CreatorBonusMilestone>,
    readiness: PayoutReadinessReport,
    settings: MonetizationSettings,
    onNavigateToWallet: () -> Unit,
    onNavigateToVerification: () -> Unit
) {
    val nextPayoutDate = remember(settings.scheduledPayoutDayOfMonth) {
        CreatorMonetizationEngine.nextScheduledPayoutLabel(settings.scheduledPayoutDayOfMonth)
    }
    val unlockedCount = milestones.count { it.unlocked }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Bonus Hero Banner
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF4C1D95), Color(0xFF9D174D), Color(0xFFBE185D))
                    )
                )
                .padding(18.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        "Reels Play & Creator Bonuses",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.5.sp
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        "$unlockedCount of ${milestones.size} bonus tiers unlocked • Next payout cycle: $nextPayoutDate",
                        color = Color.White.copy(alpha = 0.85f),
                        fontSize = 11.5.sp
                    )
                }
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.18f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = Color(0xFFFDE047), modifier = Modifier.size(26.dp))
                }
            }
        }

        // Milestone Cards
        milestones.forEach { m ->
            val accent = if (m.unlocked) EmeraldAccent else StudioPink
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, accent.copy(alpha = if (m.unlocked) 0.45f else 0.2f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.title, fontWeight = FontWeight.ExtraBold, fontSize = 14.sp)
                            Text(m.subtitle, fontSize = 11.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accent.copy(alpha = 0.14f)
                        ) {
                            Text(
                                if (m.unlocked) "Unlocked ✓" else m.rewardLabel,
                                color = accent,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }

                    ProgressLabelBar(
                        label = m.unit.replaceFirstChar { it.uppercase(Locale.US) },
                        current = m.currentValue,
                        target = m.targetValue,
                        progress = m.primaryProgress,
                        color = accent
                    )
                    if (m.secondaryTarget > 0L) {
                        ProgressLabelBar(
                            label = m.secondaryUnit,
                            current = m.secondaryCurrent,
                            target = m.secondaryTarget,
                            progress = m.secondaryProgress,
                            color = if (m.unlocked) EmeraldAccent else MetaBlue
                        )
                    }
                }
            }
        }

        // Payout Readiness Checklist
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Payout Readiness Checklist", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text(
                            "Scheduled payout day: ${readiness.nextPayoutDay}th of every month (next: $nextPayoutDate)",
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = (if (readiness.isReady) EmeraldAccent else StudioGold).copy(alpha = 0.14f)
                    ) {
                        Text(
                            "${readiness.completedCount}/${readiness.totalCount}",
                            color = if (readiness.isReady) EmeraldAccent else StudioGold,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                readiness.checks.forEach { check ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = if (check.done) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = null,
                            tint = if (check.done) EmeraldAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(19.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(check.title, fontWeight = FontWeight.SemiBold, fontSize = 12.5.sp)
                            Text(check.detail, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onNavigateToWallet,
                        colors = ButtonDefaults.buttonColors(containerColor = MetaBlue),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Payout Setup", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onNavigateToVerification,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text("Verify ID", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProgressLabelBar(
    label: String,
    current: Long,
    target: Long,
    progress: Float,
    color: Color
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "${formatCountSafe(current)} / ${formatCountSafe(target)}",
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(7.dp)
                .clip(RoundedCornerShape(4.dp)),
            color = color,
            trackColor = color.copy(alpha = 0.14f)
        )
    }
}

@Composable
internal fun CreatorBrandDealsTab(
    summary: BrandCollabSummary,
    mediaKit: CreatorMediaKit,
    hasRateCard: Boolean,
    coinsToInrRate: Double,
    onOpenBrandCollabs: () -> Unit,
    onOpenLeaderboard: () -> Unit
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val completedInr = summary.completedCoins * coinsToInrRate
    val escrowInr = summary.escrowCoins * coinsToInrRate

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Brand Partnerships Hero
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(
                    Brush.linearGradient(
                        listOf(Color(0xFF064E3B), Color(0xFF065F46), Color(0xFF0F172A))
                    )
                )
                .padding(18.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            "Brand Collabs & Sponsorships",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp
                        )
                        Text(
                            if (hasRateCard) "Your public Rate Card is live for sponsors" else "Publish your Rate Card to get booked by brands",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 11.5.sp
                        )
                    }
                    Icon(Icons.Default.Handshake, contentDescription = null, tint = Color(0xFF6EE7B7), modifier = Modifier.size(28.dp))
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    HeroStatPill("Active Deals", "${summary.activeDealsCount}", Color(0xFFFDE047))
                    HeroStatPill("In Escrow", formatInrCompact(escrowInr), Color(0xFF38BDF8))
                    HeroStatPill("Completed", "${summary.completedDealsCount}", Color(0xFF4ADE80))
                    HeroStatPill("Earned", formatInrCompact(completedInr), Color.White)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onOpenBrandCollabs,
                        colors = ButtonDefaults.buttonColors(containerColor = Color.White, contentColor = Color(0xFF064E3B)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        Text(if (hasRateCard) "Open Brand Studio" else "Set Rate Card", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                    OutlinedButton(
                        onClick = onOpenLeaderboard,
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.45f)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Rankings", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                    }
                }
            }
        }

        // Shareable Media Kit Card
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, EmeraldAccent.copy(alpha = 0.28f))
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Live Creator Media Kit", fontWeight = FontWeight.ExtraBold, fontSize = 15.sp)
                        Text("Share your real metrics with brands & agencies", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(
                        onClick = {
                            clipboard.setText(AnnotatedString(mediaKit.toShareableSummary()))
                            Toast.makeText(context, "Media kit copied to clipboard", Toast.LENGTH_SHORT).show()
                        }
                    ) {
                        Icon(Icons.Default.ContentCopy, contentDescription = "Copy media kit", tint = EmeraldAccent)
                    }
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MediaKitStatBox("Followers", NumberFormatUtils.formatCount(mediaKit.followers), Modifier.weight(1f))
                    MediaKitStatBox("Avg Views", formatCountSafe(mediaKit.avgViewsPerPost), Modifier.weight(1f))
                    MediaKitStatBox("Eng. Rate", String.format(Locale.US, "%.1f%%", mediaKit.engagementRatePct), Modifier.weight(1f))
                    MediaKitStatBox("Top Format", mediaKit.topFormat, Modifier.weight(1f))
                }
            }
        }

        // Recent Bookings
        if (summary.recentBookings.isNotEmpty()) {
            Text("Recent Brand Bookings", fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
            summary.recentBookings.forEach { b ->
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(EmeraldAccent.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Campaign, contentDescription = null, tint = EmeraldAccent, modifier = Modifier.size(20.dp))
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                "${b.packageType.replace("_", " ")} • @${b.brandUsername.ifBlank { "brand" }}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                b.brief.ifBlank { "Brand collaboration booking" },
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text("${b.amountCoins} coins", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp, color = EmeraldAccent)
                            Text(b.status.replace("_", " "), fontSize = 9.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MediaKitStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Column(
            modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(value, fontWeight = FontWeight.ExtraBold, fontSize = 12.5.sp, maxLines = 1)
            Text(label, fontSize = 9.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
        }
    }
}
