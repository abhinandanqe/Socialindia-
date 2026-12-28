package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.EmojiEvents
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WorkspacePremium
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.model.LeaderboardEntry
import com.example.model.RepositoryManager
import com.example.repository.ProCreatorSuiteRepository
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatorLeaderboardScreen(
    onBack: () -> Unit,
    onNavigateToProfile: (String) -> Unit,
    onOpenReel: (String) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val account by com.example.auth.MultiAccountManager.activeAccount.collectAsStateWithLifecycle(initialValue = null)
    val currentUserId = RepositoryManager.getCurrentUserId()

    var selectedCategory by remember { mutableStateOf("EARNERS") } // EARNERS, SUPPORTERS, TRENDING
    var selectedPeriod by remember { mutableStateOf("WEEKLY") } // WEEKLY, MONTHLY
    var trendingSubTab by remember { mutableStateOf("PROFILES") } // PROFILES, REELS, SONGS
    var refresh by remember { mutableIntStateOf(0) }
    val viewer = account?.uid ?: currentUserId
    val period = if (selectedCategory == "EARNERS") "ALL_TIME" else selectedPeriod
    var entries by remember(viewer, currentUserId, selectedCategory, period) {
        mutableStateOf<List<LeaderboardEntry>>(emptyList())
    }
    var trendingReels by remember { mutableStateOf<List<ProCreatorSuiteRepository.TrendingReelRankItem>>(emptyList()) }
    var trendingSongs by remember { mutableStateOf<List<ProCreatorSuiteRepository.TrendingSongRankItem>>(emptyList()) }
    var isLoading by remember(viewer, currentUserId, selectedCategory, period, trendingSubTab) { mutableStateOf(true) }
    var failed by remember(viewer, currentUserId, selectedCategory, period, trendingSubTab) { mutableStateOf(false) }

    DisposableEffect(Unit) {
        onDispose { com.example.utils.GlobalAudioPreviewManager.stop() }
    }

    LaunchedEffect(viewer, currentUserId, selectedCategory, period, trendingSubTab, refresh) {
        isLoading = true
        failed = false
        try {
            check(viewer == currentUserId && viewer.isNotBlank() && viewer != "anonymous_user")
            if (selectedCategory == "TRENDING" && trendingSubTab == "REELS") {
                trendingReels = ProCreatorSuiteRepository.fetchTrendingReels(25)
            } else if (selectedCategory == "TRENDING" && trendingSubTab == "SONGS") {
                trendingSongs = ProCreatorSuiteRepository.fetchTrendingSongs(25)
            } else {
                val result = ProCreatorSuiteRepository.fetchLeaderboard(selectedCategory, period, refresh > 0)
                check(viewer == RepositoryManager.getCurrentUserId())
                entries = result
            }
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            entries = emptyList()
            failed = true
        } finally {
            isLoading = false
        }
    }
    val myEntry = remember(entries, currentUserId) { entries.find { it.userId == currentUserId } }

    Scaffold(
        containerColor = Color(0xFF090910),
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Creator Leaderboard",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Text(
                            text = if (selectedCategory == "EARNERS") "Video & Reel earnings · All time" else "Creator rankings",
                            color = Color(0xFFFFD700),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier.testTag("leaderboard_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                    }
                },
                actions = {
                    IconButton(
                        onClick = { refresh++ },
                        enabled = !isLoading,
                        modifier = Modifier.testTag("leaderboard_refresh_btn")
                    ) {
                        Icon(Icons.Default.Refresh, contentDescription = "Refresh", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color(0xFF090910))
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
        ) {
            // Period & Category Switcher
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(
                    Triple("EARNERS", "Top Earners", SocialGlyphs.reels),
                    Triple("SUPPORTERS", "Top Gifters", Icons.Default.CardGiftcard),
                    Triple("TRENDING", "Trending", Icons.Default.LocalFireDepartment)
                ).forEach { (key, label, icon) ->
                    val selected = selectedCategory == key
                    val bg by animateColorAsState(
                        targetValue = if (selected) Color(0xFFFFB300) else Color(0xFF161624),
                        label = "lb_cat_$key"
                    )
                    Surface(
                        onClick = { selectedCategory = key },
                        shape = RoundedCornerShape(14.dp),
                        color = bg,
                        modifier = Modifier
                            .weight(1f)
                            .defaultMinSize(minHeight = 48.dp)
                            .testTag("leaderboard_cat_$key")
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 8.dp)
                        ) {
                            Icon(
                                icon,
                                contentDescription = label,
                                tint = if (selected) Color.Black else Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = label,
                                color = if (selected) Color.Black else Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 11.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }

            if (selectedCategory != "EARNERS") {
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf("WEEKLY" to "This Week", "MONTHLY" to "This Month").forEach { (key, label) ->
                        val active = selectedPeriod == key
                        FilterChip(
                            selected = active,
                            onClick = { selectedPeriod = key },
                            label = {
                                Text(
                                    text = label,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF282040),
                                selectedLabelColor = Color(0xFFFFD700),
                                containerColor = Color(0xFF14141F),
                                labelColor = Color(0xFFB4B4C8)
                            ),
                            modifier = Modifier
                                .defaultMinSize(minHeight = 48.dp)
                                .testTag("leaderboard_period_$key")
                        )
                    }

                }
            }

            if (selectedCategory == "TRENDING") {
                @OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    listOf(
                        "PROFILES" to "Trending Profiles",
                        "REELS" to "Trending Reels",
                        "SONGS" to "Trending Songs"
                    ).forEach { (key, label) ->
                        val active = trendingSubTab == key
                        FilterChip(
                            selected = active,
                            onClick = { trendingSubTab = key },
                            label = { Text(label, fontSize = 11.5.sp, fontWeight = FontWeight.Bold) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFFFF2A5F),
                                selectedLabelColor = Color.White,
                                containerColor = Color(0xFF14141F),
                                labelColor = Color(0xFFB4B4C8)
                            ),
                            modifier = Modifier.testTag("leaderboard_trending_$key")
                        )
                    }
                }
            }

            if (isLoading) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFFFFD700))
                }
            } else if (failed) {
                Column(
                    modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center
                ) {
                    Text("Couldn’t load rankings", color = Color.White)
                    TextButton(onClick = { refresh++ }) { Text("Try again", color = Color(0xFFFFD700)) }
                }
            } else if (selectedCategory == "TRENDING" && trendingSubTab == "REELS") {
                if (trendingReels.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No trending reels yet.", color = Color(0xFF9A9AB2))
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(trendingReels, key = { _, item -> item.postId }) { idx, reel ->
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF12121E),
                                border = BorderStroke(1.dp, if (idx < 3) Color(0xFFFFD700).copy(alpha = 0.45f) else Color.White.copy(alpha = 0.08f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { onOpenReel(reel.postId) }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "#${idx + 1}",
                                        color = if (idx < 3) Color(0xFFFFD700) else Color(0xFF9A9AB2),
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp,
                                        modifier = Modifier.width(34.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(10.dp))
                                            .background(Color(0xFF1E293B)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (reel.thumbnailUrl.isNotBlank()) {
                                            coil.compose.AsyncImage(
                                                model = reel.thumbnailUrl,
                                                contentDescription = reel.title,
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Default.LocalFireDepartment, contentDescription = null, tint = Color(0xFFFF2A5F))
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            reel.title,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "@${reel.creatorUsername}${if (reel.isVerified) " ✓" else ""}",
                                            color = Color(0xFFB4B4C8),
                                            fontSize = 11.5.sp
                                        )
                                        Text(
                                            "${com.example.utils.NumberFormatUtils.formatCount(reel.viewsCount.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())} views · ${com.example.utils.NumberFormatUtils.formatCount(reel.likesCount.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())} likes",
                                            color = Color(0xFF34D399),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (selectedCategory == "TRENDING" && trendingSubTab == "SONGS") {
                val isPreviewing by com.example.utils.GlobalAudioPreviewManager.isPlaying.collectAsStateWithLifecycle()
                val activeUrl by com.example.utils.GlobalAudioPreviewManager.currentUrl.collectAsStateWithLifecycle()
                if (trendingSongs.isEmpty()) {
                    Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                        Text("No trending songs yet.", color = Color(0xFF9A9AB2))
                    }
                } else {
                    LazyColumn(
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.weight(1f)
                    ) {
                        itemsIndexed(trendingSongs, key = { _, item -> item.key }) { idx, song ->
                            val playing = isPreviewing && activeUrl == song.previewUrl && song.previewUrl.isNotBlank()
                            Surface(
                                shape = RoundedCornerShape(16.dp),
                                color = Color(0xFF12121E),
                                border = BorderStroke(1.dp, if (playing) Color(0xFF38BDF8) else if (idx < 3) Color(0xFFFFD700).copy(alpha = 0.4f) else Color.White.copy(alpha = 0.08f)),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        if (song.previewUrl.isNotBlank()) {
                                            com.example.utils.GlobalAudioPreviewManager.playOrToggle(context, song.previewUrl)
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "#${idx + 1}",
                                        color = if (idx < 3) Color(0xFFFFD700) else Color(0xFF9A9AB2),
                                        fontWeight = FontWeight.Black,
                                        fontSize = 15.sp,
                                        modifier = Modifier.width(34.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .size(48.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF1E293B)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (song.artworkUrl.isNotBlank()) {
                                            coil.compose.AsyncImage(
                                                model = song.artworkUrl,
                                                contentDescription = song.title,
                                                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                        } else {
                                            Icon(Icons.Default.WorkspacePremium, contentDescription = null, tint = Color(0xFF38BDF8))
                                        }
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            song.title,
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 13.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            song.artist,
                                            color = Color(0xFFB4B4C8),
                                            fontSize = 11.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            "${song.reelsCount} reels · ${com.example.utils.NumberFormatUtils.formatCount(song.totalViews.coerceIn(0, Int.MAX_VALUE.toLong()).toInt())} views",
                                            color = Color(0xFF38BDF8),
                                            fontSize = 10.5.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                    if (song.previewUrl.isNotBlank()) {
                                        Text(
                                            if (playing) "⏸" else "▶",
                                            color = Color.White,
                                            fontSize = 16.sp,
                                            modifier = Modifier.padding(horizontal = 8.dp)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            } else if (entries.isEmpty()) {
                Box(modifier = Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.padding(24.dp)) {
                        Icon(
                            Icons.Default.EmojiEvents,
                            contentDescription = "No rankings",
                            tint = Color(0xFFFFD700),
                            modifier = Modifier.size(56.dp)
                        )
                        Spacer(modifier = Modifier.height(10.dp))
                        Text(
                            text = "Leaderboard is warming up!",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = if (selectedCategory == "EARNERS") "No finalized video or reel earnings to rank yet."
                            else "New creator rankings will appear here when available.",
                            color = Color(0xFF9A9AB2),
                            fontSize = 12.sp,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                    }
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    // Top 3 Crown Podium
                    item(key = "podium") {
                        LeaderboardPodiumSection(
                            topThree = entries.take(3),
                            onUserClick = onNavigateToProfile
                        )
                    }

                    myEntry?.let { mine ->
                        item(key = "your_rank") {
                            Text(
                                text = "Your rank  #${mine.rank}",
                                modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("leaderboard_my_rank"),
                                color = Color(0xFFFFD700),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    // Rank 4+ List
                    val remaining = if (entries.size > 3) entries.drop(3) else emptyList()
                    itemsIndexed(remaining, key = { _, e -> e.userId }) { _, entry ->
                        val isMe = entry.userId == currentUserId
                        Surface(
                            onClick = { onNavigateToProfile(entry.userId) },
                            shape = RoundedCornerShape(14.dp),
                            color = if (isMe) Color(0xFF221D32) else Color(0xFF12121B),
                            border = BorderStroke(
                                1.dp,
                                if (isMe) Color(0xFFFFD700).copy(alpha = 0.55f) else Color.White.copy(alpha = 0.06f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("leaderboard_row_${entry.rank}")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(9.dp)
                            ) {
                                Text(
                                    text = "#${entry.rank}",
                                    color = if (entry.rank <= 10) Color(0xFFFFD700) else Color(0xFF8E8EA8),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.widthIn(min = 28.dp)
                                )
                                CosmeticAvatarFrameRing(
                                    frameId = entry.equippedFrameId,
                                    avatarUrl = entry.avatarUrl,
                                    size = 42.dp,
                                    contentDescription = entry.username
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                                    ) {
                                        Text(
                                            text = "@${entry.username.removePrefix("@")}",
                                            modifier = Modifier.weight(1f, fill = false),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (entry.isVerified) {
                                            VerificationBadge(
                                                isVerified = true,
                                                badgeUrl = entry.verificationBadgeUrl,
                                                modifier = Modifier.size(14.dp)
                                            )
                                        }
                                        if (entry.supporterBadge == "TOP_SUPPORTER") {
                                            Surface(
                                                shape = RoundedCornerShape(50),
                                                color = Color(0xFF00F0FF).copy(alpha = 0.16f)
                                            ) {
                                                Text(
                                                    text = "TOP 10",
                                                    color = Color(0xFF00F0FF),
                                                    maxLines = 1,
                                                    softWrap = false,
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Text(
                                        text = entry.metricLabel,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        color = Color(0xFFA0A0B8),
                                        fontSize = 12.sp
                                    )
                                }
                                if (entry.supporterBadge != "TOP_SUPPORTER" && entry.rank <= 10) {
                                    Icon(
                                        Icons.Default.WorkspacePremium,
                                        contentDescription = "Rank badge",
                                        tint = Color(0xFFFFD700),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LeaderboardPodiumSection(
    topThree: List<LeaderboardEntry>,
    onUserClick: (String) -> Unit
) {
    val first = topThree.getOrNull(0)
    val second = topThree.getOrNull(1)
    val third = topThree.getOrNull(2)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.verticalGradient(
                    listOf(Color(0xFF211738), Color(0xFF11111C))
                )
            )
            .border(1.dp, Color(0xFFFFD700).copy(alpha = 0.25f), RoundedCornerShape(24.dp))
            .padding(horizontal = 12.dp, vertical = 18.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.SpaceEvenly
        ) {
            if (second != null) {
                PodiumSlot(
                    entry = second,
                    medalEmoji = "🥈",
                    accentColor = Color(0xFFC0C0D0),
                    avatarSize = 54.dp,
                    pedestalHeight = 58.dp,
                    onClick = { onUserClick(second.userId) },
                    modifier = Modifier.weight(1f)
                )
            }
            if (first != null) {
                PodiumSlot(
                    entry = first,
                    medalEmoji = "👑",
                    accentColor = Color(0xFFFFD700),
                    avatarSize = 68.dp,
                    pedestalHeight = 80.dp,
                    onClick = { onUserClick(first.userId) },
                    modifier = Modifier.weight(1.15f)
                )
            }
            if (third != null) {
                PodiumSlot(
                    entry = third,
                    medalEmoji = "🥉",
                    accentColor = Color(0xFFCD7F32),
                    avatarSize = 50.dp,
                    pedestalHeight = 46.dp,
                    onClick = { onUserClick(third.userId) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun PodiumSlot(
    entry: LeaderboardEntry,
    medalEmoji: String,
    accentColor: Color,
    avatarSize: androidx.compose.ui.unit.Dp,
    pedestalHeight: androidx.compose.ui.unit.Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.clickable { onClick() },
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(text = medalEmoji, fontSize = if (entry.rank == 1) 24.sp else 18.sp)
        Spacer(modifier = Modifier.height(4.dp))
        CosmeticAvatarFrameRing(
            frameId = entry.equippedFrameId.ifBlank { if (entry.rank == 1) "frame_royal_gold" else "frame_none" },
            avatarUrl = entry.avatarUrl,
            size = avatarSize,
            contentDescription = entry.username
        )
        Spacer(modifier = Modifier.height(6.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Text(
                text = entry.username,
                color = Color.White,
                fontWeight = FontWeight.ExtraBold,
                fontSize = 12.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            if (entry.isVerified) {
                Spacer(modifier = Modifier.width(3.dp))
                VerificationBadge(isVerified = true, badgeUrl = entry.verificationBadgeUrl, modifier = Modifier.size(12.dp))
            }
        }
        Text(
            text = entry.metricLabel,
            color = accentColor,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(modifier = Modifier.height(8.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .height(pedestalHeight)
                .clip(RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp))
                .background(
                    Brush.verticalGradient(
                        listOf(accentColor.copy(alpha = 0.35f), accentColor.copy(alpha = 0.08f))
                    )
                )
                .border(
                    1.dp,
                    accentColor.copy(alpha = 0.55f),
                    RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "#${entry.rank}",
                color = accentColor,
                fontWeight = FontWeight.Black,
                fontSize = 20.sp
            )
        }
    }
}
