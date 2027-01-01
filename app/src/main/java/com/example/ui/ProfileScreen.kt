package com.example.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import com.example.repository.activeAt
import com.example.repository.storyRecord
import androidx.compose.material.icons.outlined.*
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import com.example.utils.bounceClick
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.model.FirebasePost
import com.example.model.RepositoryManager
import com.example.repository.FlagshipFeaturesRepository
import com.example.model.canManageTrials
import com.example.model.profileTrials
import com.example.repository.MentionRepository
import com.example.repository.MonetizationRepository
import com.example.utils.GlobalAudioPreviewManager
import com.example.utils.ProfileScrollStateStore
import com.example.viewmodel.ProfileViewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import androidx.compose.ui.draw.blur
import androidx.compose.ui.platform.testTag
import com.example.repository.EntitlementRepository
import com.example.repository.ExclusiveContentRepository
import com.example.repository.ExclusivePurchaseRecord
import kotlin.math.roundToInt

private data class ProfileTabItem(
    val id: Int,
    val icon: ImageVector,
    val label: String
)

private val ProfileTilePlaceholderBrush = androidx.compose.ui.graphics.Brush.linearGradient(
    listOf(Color(0xFF231F3A), Color(0xFF1B182E))
)

private val ProfileReelScrimBrush = androidx.compose.ui.graphics.Brush.verticalGradient(
    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun ProfileScreen(
    profileUserId: String?,
    onNavigateToEditProfile: () -> Unit,
    onNavigateToSettings: () -> Unit,
    onNavigateToReel: (String) -> Unit,
    onNavigateToPostDetail: (postId: String, userId: String?) -> Unit = { _, _ -> },
    onNavigateToChat: (String) -> Unit = {},
    onNavigateToFollows: (String, String) -> Unit = { _, _ -> },
    onNavigateToDiscoverPeople: () -> Unit = {},
    onNavigateToSaved: () -> Unit = {},
    onBack: () -> Unit,
    onOpenAccountSwitcher: () -> Unit = {},
    onNavigateToChannels: () -> Unit = {},
    onNavigateToBusinessDashboard: () -> Unit = {},
    onNavigateToCreateAd: (String?) -> Unit = {},
    onNavigate: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val profileViewModel: ProfileViewModel = viewModel()
    val profileUser by profileViewModel.profileUser.collectAsStateWithLifecycle()
    val userPosts by profileViewModel.userPosts.collectAsStateWithLifecycle()
    val likedPosts by profileViewModel.likedPosts.collectAsStateWithLifecycle()
    val collabPosts by profileViewModel.collabPosts.collectAsStateWithLifecycle()
    val repostedPosts by profileViewModel.repostedPosts.collectAsStateWithLifecycle()
    val reportedPosts by profileViewModel.reportedPosts.collectAsStateWithLifecycle()
    val isLoading by profileViewModel.isLoadingProfile.collectAsStateWithLifecycle()
    val isRefreshing by profileViewModel.isRefreshing.collectAsStateWithLifecycle()
    val isLoadingMore by profileViewModel.isLoadingMore.collectAsStateWithLifecycle()
    val hasMorePosts by profileViewModel.hasMorePosts.collectAsStateWithLifecycle()
    val profileError by profileViewModel.profileError.collectAsStateWithLifecycle()
    val userNotFound by profileViewModel.userNotFound.collectAsStateWithLifecycle()

    val currentUserId = RepositoryManager.getCurrentUserId()
    var showReorderPostsDialog by remember { mutableStateOf(false) }
    var showProHub by remember { mutableStateOf(false) }
    var localPostOrderVersion by remember { mutableIntStateOf(0) }
    val normalizedProfileUserId = profileUserId?.trim()?.takeIf { it.isNotEmpty() }
    val isCurrentUser = normalizedProfileUserId == null || normalizedProfileUserId == currentUserId
    val targetProfileUid = normalizedProfileUserId ?: currentUserId

    val profileCosmetics by remember(targetProfileUid) {
        try {
            com.example.repository.ProCreatorSuiteRepository.observeUserCosmetics(targetProfileUid)
        } catch (_: Throwable) {
            kotlinx.coroutines.flow.flowOf(com.example.model.UserCosmeticsState())
        }
    }.collectAsStateWithLifecycle(initialValue = com.example.model.UserCosmeticsState())
    val equippedProfileThemeBrush = remember(profileCosmetics.equippedThemeId) {
        resolveProfileThemeBrush(profileCosmetics.equippedThemeId)
    }
    val hasDarkProfileTheme = equippedProfileThemeBrush != null
    val profileBgColor = if (hasDarkProfileTheme) Color(0xFF0A0C14) else MaterialTheme.colorScheme.background
    val profileTopBarBg = if (hasDarkProfileTheme) {
        resolveProfileThemeTopColor(profileCosmetics.equippedThemeId) ?: Color(0xFF0A0C14)
    } else {
        MaterialTheme.colorScheme.background
    }
    val profilePrimaryText = if (hasDarkProfileTheme) Color.White else MaterialTheme.colorScheme.onBackground
    val profileSecondaryText = if (hasDarkProfileTheme) Color(0xFFB4BCD0) else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f)
    val profileCardBg = if (hasDarkProfileTheme) Color.White.copy(alpha = 0.09f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.62f)
    val profileCardBorder = if (hasDarkProfileTheme) Color.White.copy(alpha = 0.14f) else MaterialTheme.colorScheme.outline.copy(alpha = 0.14f)
    val monetizationSettingsFlow = remember {
        try {
            MonetizationRepository.observeMonetizationSettings()
        } catch (_: Throwable) {
            kotlinx.coroutines.flow.flowOf(com.example.model.MonetizationSettings())
        }
    }
    val profileMonetizationSettings by monetizationSettingsFlow
        .collectAsStateWithLifecycle(initialValue = com.example.model.MonetizationSettings())

    val activeAccount by com.example.auth.MultiAccountManager.activeAccount.collectAsStateWithLifecycle(initialValue = null)
    val activeAccountUid = activeAccount?.uid ?: currentUserId

    val creatorChannelsFlow = remember(targetProfileUid) {
        if (targetProfileUid.isNotEmpty()) {
            FlagshipFeaturesRepository.listenCreatorBroadcastChannels(targetProfileUid)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }
    val creatorChannels by creatorChannelsFlow.collectAsStateWithLifecycle(initialValue = emptyList())

    val isFollowingCreatorFlow = remember(currentUserId, targetProfileUid, isCurrentUser) {
        if (!isCurrentUser && currentUserId.isNotEmpty() && targetProfileUid.isNotEmpty()) {
            RepositoryManager.socialRepository.isFollowing(currentUserId, targetProfileUid)
        } else {
            kotlinx.coroutines.flow.flowOf(false)
        }
    }
    val isFollowingCreator by isFollowingCreatorFlow.collectAsStateWithLifecycle(initialValue = false)

    // Creator subscription status
    val isSubscribedFlow = remember(currentUserId, targetProfileUid, isCurrentUser) {
        if (!isCurrentUser && currentUserId.isNotEmpty() && targetProfileUid.isNotEmpty()) {
            RepositoryManager.socialRepository.isSubscribedToCreator(currentUserId, targetProfileUid)
        } else {
            kotlinx.coroutines.flow.flowOf(false)
        }
    }
    val isSubscribedToCreator by isSubscribedFlow.collectAsStateWithLifecycle(initialValue = false)
    var showSubscribeDialog by remember { mutableStateOf(false) }
    var creatorPlan by remember { mutableStateOf<com.example.model.CreatorSubscriptionPlan?>(null) }

    LaunchedEffect(targetProfileUid) {
        if (!isCurrentUser && targetProfileUid.isNotEmpty()) {
            try {
                creatorPlan = MonetizationRepository.getSubscriptionPlan(targetProfileUid)
            } catch (_: Exception) {}
        }
    }

    val taggedPostsFlow = remember(targetProfileUid) {
        if (targetProfileUid.isNotEmpty()) {
            MentionRepository.getUserTaggedPostsFlow(targetProfileUid)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }
    val taggedPosts by taggedPostsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    var postForMentionDetails by remember { mutableStateOf<FirebasePost?>(null) }
    var selectedTaggedPostForOptions by remember { mutableStateOf<FirebasePost?>(null) }

    val ownerTrialsFlow = remember(currentUserId, activeAccountUid, targetProfileUid) {
        if (canManageTrials(currentUserId, activeAccountUid, targetProfileUid)) {
            FlagshipFeaturesRepository.listenUserTrialReels(currentUserId)
        } else kotlinx.coroutines.flow.flowOf(emptyList<FirebasePost>())
    }
    val ownerTrials by ownerTrialsFlow.collectAsStateWithLifecycle(initialValue = emptyList())
    val trialPosts = remember(currentUserId, activeAccountUid, targetProfileUid, ownerTrials) {
        profileTrials(currentUserId, activeAccountUid, targetProfileUid, ownerTrials)
    }
    var selectedTabIndex by remember(currentUserId, activeAccountUid, targetProfileUid) { mutableIntStateOf(0) }
    var showSuggestedPeople by remember { mutableStateOf(false) }
    var showShareSheet by remember { mutableStateOf(false) }
    var showStoryCreator by remember { mutableStateOf(false) }
    var showProfileStoryViewer by remember { mutableStateOf(false) }
    var profileUserStories by remember(targetProfileUid) { mutableStateOf<List<com.example.model.StoryUiModel>>(emptyList()) }
    val activeLivesMap by com.example.model.LivePresenceManager.activeLives.collectAsStateWithLifecycle()
    val profileLiveSession = activeLivesMap[targetProfileUid]
    var sharedPayloadForStory by remember { mutableStateOf<com.example.model.SharePayload?>(null) }
    var suggestedUsersList by remember { mutableStateOf<List<com.example.model.SuggestedUser>>(emptyList()) }
    var selectedPostForOptions by remember { mutableStateOf<FirebasePost?>(null) }
    var postForInsights by remember { mutableStateOf<FirebasePost?>(null) }
    var selectedHighlight by remember { mutableStateOf<com.example.model.StoryHighlight?>(null) }
    var showHighlightViewer by remember { mutableStateOf(false) }
    val profileNote by remember(targetProfileUid) {
        FlagshipFeaturesRepository.listenUserNote(targetProfileUid)
    }.collectAsStateWithLifecycle(initialValue = null)
    var showProfileNoteComposer by remember { mutableStateOf(false) }
    var showProfileMyNoteOptions by remember { mutableStateOf(false) }
    var showProfileFriendNoteSheet by remember { mutableStateOf(false) }
    var showZoomableProfilePhoto by remember { mutableStateOf(false) }
    HideBottomNavWhileActive(
        key = "profile_overlays",
        active = showStoryCreator ||
            showProfileStoryViewer ||
            showHighlightViewer ||
            showProfileNoteComposer ||
            showProfileMyNoteOptions ||
            showProfileFriendNoteSheet ||
            showZoomableProfilePhoto
    )
    val scope = rememberCoroutineScope()

    // Real-time listener for this profile's active non-live stories (24h)
    DisposableEffect(targetProfileUid, profileUser?.username, profileUser?.avatarUrl, profileUser?.isVerified) {
        if (targetProfileUid.isBlank()) {
            profileUserStories = emptyList()
            onDispose {}
        } else {
            val reg = try {
                RepositoryManager.firestore.collection("stories")
                    .whereEqualTo("userId", targetProfileUid)
                    .addSnapshotListener { snapshot, error ->
                        if (error != null || snapshot == null) return@addSnapshotListener
                        try {
                            val nowMs = System.currentTimeMillis()
                            val curViewer = RepositoryManager.getCurrentUserId()
                            val userSnap = profileUser
                            val parsed = snapshot.documents.mapNotNull { doc ->
                                try {
                                    val story = doc.storyRecord() ?: return@mapNotNull null
                                    if (!story.activeAt(nowMs)) return@mapNotNull null
                                    val audience = com.example.repository.StoryAudience.from(doc.data.orEmpty())
                                    if (!audience.allows(story, curViewer, following = isFollowingCreator, blocked = false)) return@mapNotNull null
                                    val ts = story.timestamp?.time ?: nowMs
                                    val hasContent = story.mediaUrl.isNotBlank() || story.blurredThumbnailUrl.isNotBlank() || story.textOverlay.isNotBlank()
                                    if (!hasContent || com.example.utils.MediaResolver.isDummyOrSampleUrl(story.mediaUrl)) {
                                        return@mapNotNull null
                                    }
                                    val stickersList = com.example.model.decodeStickers(story.stickersJson)
                                    val diffMin = ((nowMs - ts) / 60_000L).coerceAtLeast(0L)
                                    val timeAgoLabel = when {
                                        diffMin < 1L -> "Just now"
                                        diffMin < 60L -> "${diffMin}m ago"
                                        else -> "${diffMin / 60L}h ago"
                                    }
                                    ts to com.example.model.StoryUiModel(
                                        id = story.id,
                                        username = userSnap?.username?.ifBlank { "User" } ?: "User",
                                        avatarUrl = userSnap?.avatarUrl ?: "",
                                        imageUrl = story.mediaUrl,
                                        textOverlay = story.textOverlay,
                                        timeAgo = timeAgoLabel,
                                        mentionedUserId = story.mentionedUserId,
                                        mentionedUsername = story.mentionedUsername,
                                        userId = story.userId,
                                        viewers = story.viewers,
                                        likesCount = story.likesCount,
                                        commentsCount = story.commentsCount,
                                        isVerified = userSnap?.isVerified ?: false,
                                        verificationBadgeUrl = userSnap?.verificationBadgeUrl ?: "",
                                        timestamp = ts,
                                        isLive = false,
                                        isReback = story.isReback,
                                        repostedPostId = story.repostedPostId,
                                        musicTrackName = story.musicTrackName,
                                        musicTrackArtist = story.musicTrackArtist,
                                        musicTrackUrl = story.musicTrackUrl,
                                        isCloseFriendsOnly = story.isCloseFriendsOnly,
                                        stickers = stickersList,
                                        isExclusiveContent = story.isExclusiveContent || (story.isPremium && story.premiumPrice > 0.0),
                                        exclusivePrice = if (story.exclusivePrice > 0.0) story.exclusivePrice else story.premiumPrice,
                                        teaserCaption = story.teaserCaption,
                                        blurredThumbnailUrl = story.blurredThumbnailUrl.ifBlank { story.mediaUrl },
                                        hasVaultMedia = story.hasVaultMedia,
                                        unlockCount = story.unlockCount
                                    )
                                } catch (_: Exception) {
                                    null
                                }
                            }.sortedByDescending { it.first }.map { it.second }
                            profileUserStories = parsed
                        } catch (_: Exception) {}
                    }
            } catch (_: Exception) {
                null
            }
            onDispose { reg?.remove() }
        }
    }

    // Single continuous vertical scroll state per profile
    val profileListState = remember(activeAccountUid, targetProfileUid) {
        val pos = ProfileScrollStateStore.getPosition(activeAccountUid, targetProfileUid, 0)
        LazyListState(pos.first, pos.second)
    }

    // Exclusive content unlock modal & unlocked story quick viewer
    var selectedExclusivePostToUnlock by remember { mutableStateOf<FirebasePost?>(null) }
    var unlockedStoryToView by remember { mutableStateOf<com.example.model.StoryUiModel?>(null) }

    // Auto-save scroll position via snapshotFlow (zero per-pixel recomposition)
    LaunchedEffect(profileListState, activeAccountUid, targetProfileUid) {
        var lastSavedIdx = -1
        snapshotFlow { profileListState.firstVisibleItemIndex to profileListState.firstVisibleItemScrollOffset }
            .collect { (idx, offset) ->
                if (idx != lastSavedIdx) {
                    lastSavedIdx = idx
                    ProfileScrollStateStore.savePosition(
                        activeAccountUid,
                        targetProfileUid,
                        0,
                        idx,
                        offset
                    )
                }
            }
    }

    DisposableEffect(activeAccountUid, targetProfileUid) {
        onDispose {
            ProfileScrollStateStore.savePosition(
                activeAccountUid,
                targetProfileUid,
                0,
                profileListState.firstVisibleItemIndex,
                profileListState.firstVisibleItemScrollOffset
            )
            ProfileScrollStateStore.saveHeaderOffset(activeAccountUid, targetProfileUid, 0f)
        }
    }

    // Smooth scroll to top function (tapped TopAppBar or active tab)
    val onScrollToTop: () -> Unit = {
        scope.launch {
            try {
                profileListState.animateScrollToItem(0)
            } catch (_: Exception) {}
        }
    }

    // Infinite scroll trigger for posts pagination
    val shouldLoadMore by remember(profileListState, selectedTabIndex) {
        derivedStateOf {
            if (selectedTabIndex != 0) false
            else {
                val lastVisible = profileListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                val total = profileListState.layoutInfo.totalItemsCount
                total > 0 && lastVisible >= total - 4
            }
        }
    }

    LaunchedEffect(shouldLoadMore) {
        if (shouldLoadMore && hasMorePosts && !isLoadingMore) {
            profileViewModel.loadMorePosts(targetProfileUid)
        }
    }

    LaunchedEffect(profileUserId) {
        profileViewModel.loadProfile(profileUserId)
        try {
            suggestedUsersList = RepositoryManager.socialRepository.getModularRecommendations(limit = 15)
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    Scaffold(
        containerColor = profileBgColor,
        topBar = {
            TopAppBar(
                title = {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isCurrentUser) onOpenAccountSwitcher() else onScrollToTop()
                            }
                    ) {
                        Text(
                            text = profileUser?.username?.ifBlank { "Profile" } ?: "Profile",
                            fontWeight = FontWeight.ExtraBold,
                            color = profilePrimaryText,
                            fontSize = 22.sp,
                            maxLines = 1,
                            softWrap = false,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        val isUserVerified = resolveActiveVerifiedState(profileUser)
                        if (isUserVerified && profileUser != null) {
                            Spacer(modifier = Modifier.width(5.dp))
                            VerificationBadge(
                                user = profileUser!!,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (isCurrentUser) {
                            Spacer(modifier = Modifier.width(2.dp))
                            Icon(
                                imageVector = Icons.Default.KeyboardArrowDown,
                                contentDescription = "Switch Account",
                                tint = profilePrimaryText,
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                },
                navigationIcon = {
                    if (!isCurrentUser) {
                        IconButton(onClick = onBack) {
                            Icon(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = profilePrimaryText
                            )
                        }
                    }
                },
                actions = {
                    if (isCurrentUser) {
                        val headerCoins = profileUser?.coins ?: 0L
                        if (headerCoins > 0L) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = if (hasDarkProfileTheme) Color(0xFFFFD700).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.8f),
                                border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.55f)),
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .testTag("profile_topbar_coin_pill")
                                    .clickable { onNavigate("wallet") }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    com.example.ui.components.CoinIcon(size = 13.dp)
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = com.example.utils.NumberFormatUtils.formatCount(headerCoins.toInt()),
                                        fontWeight = FontWeight.ExtraBold,
                                        color = if (hasDarkProfileTheme) Color(0xFFFFD700) else Color(0xFFB45309),
                                        fontSize = 11.5.sp,
                                        maxLines = 1,
                                        softWrap = false
                                    )
                                }
                            }
                        }
                        IconButton(onClick = { showStoryCreator = true }) {
                            Icon(SocialGlyphs.create, contentDescription = "Create", tint = profilePrimaryText)
                        }
                        IconButton(onClick = { showReorderPostsDialog = true }) {
                            Icon(Icons.Default.SwapVert, contentDescription = "Reorder posts on this device", tint = profilePrimaryText)
                        }
                        IconButton(onClick = { showProHub = true }) {
                            Icon(Icons.Default.Bolt, contentDescription = "Power Hub", tint = Color(0xFF0A84FF))
                        }
                        IconButton(onClick = onNavigateToSettings) {
                            Icon(SocialGlyphs.menu, contentDescription = "Menu", tint = profilePrimaryText)
                        }
                    } else {
                        IconButton(onClick = { showShareSheet = true }) {
                            Icon(SocialGlyphs.plane, contentDescription = "Share Profile", tint = profilePrimaryText)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = profileTopBarBg,
                    titleContentColor = profilePrimaryText
                )
            )
        }
    ) { padding ->
        if (isLoading && profileUser == null) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 16.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.example.ui.effects.RainbowDustPlaceholder(
                        modifier = Modifier.size(84.dp),
                        shape = CircleShape,
                        speckCount = 120,
                        seedOffset = 50
                    )
                    Spacer(modifier = Modifier.width(24.dp))
                    Row(
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        repeat(3) { idx ->
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                com.example.ui.effects.RainbowDustPlaceholder(
                                    modifier = Modifier
                                        .width(36.dp)
                                        .height(16.dp),
                                    shape = RoundedCornerShape(4.dp),
                                    speckCount = 30,
                                    seedOffset = 180 + idx * 35
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                com.example.ui.effects.RainbowDustPlaceholder(
                                    modifier = Modifier
                                        .width(48.dp)
                                        .height(12.dp),
                                    shape = RoundedCornerShape(4.dp),
                                    speckCount = 32,
                                    seedOffset = 300 + idx * 35
                                )
                            }
                        }
                    }
                }
                com.example.ui.effects.RainbowDustPlaceholder(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .width(140.dp)
                        .height(14.dp),
                    shape = RoundedCornerShape(4.dp),
                    speckCount = 48,
                    seedOffset = 420
                )
                Spacer(modifier = Modifier.height(8.dp))
                com.example.ui.effects.RainbowDustPlaceholder(
                    modifier = Modifier
                        .padding(horizontal = 16.dp)
                        .width(220.dp)
                        .height(12.dp),
                    shape = RoundedCornerShape(4.dp),
                    speckCount = 60,
                    seedOffset = 480
                )
                Spacer(modifier = Modifier.height(16.dp))
                Column(
                    modifier = Modifier.fillMaxSize(),
                    verticalArrangement = Arrangement.spacedBy(1.5.dp)
                ) {
                    repeat(3) { r ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(1.5.dp)
                        ) {
                            repeat(3) { c ->
                                com.example.ui.effects.RainbowDustPlaceholder(
                                    modifier = Modifier
                                        .weight(1f)
                                        .aspectRatio(1f),
                                    shape = RoundedCornerShape(0.dp),
                                    speckCount = 420,
                                    seedOffset = 550 + (r * 3 + c) * 90
                                )
                            }
                        }
                    }
                }
            }
        } else if (!isCurrentUser && profileUser != null && com.example.security.AccountSuspensionManager.isPubliclyHiddenStatus(
                profileUser!!.isBanned,
                profileUser!!.accountStatus,
                profileUser!!.suspendedUntil
            )
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        Icons.Default.Block,
                        contentDescription = "Account Banned",
                        modifier = Modifier.size(56.dp),
                        tint = Color(0xFFEF4444)
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Ye account ban ho chuka hai",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 18.sp,
                        color = Color(0xFFEF4444)
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Is ID ko admin ne suspend ya ban kar diya hai, isliye yeh profile aur iske sabhi posts public se hide hain.",
                        fontSize = 13.sp,
                        color = profileSecondaryText,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    OutlinedButton(onClick = onBack) {
                        Text("Go Back")
                    }
                }
            }
        } else if (userNotFound && profileUser == null && userPosts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        Icons.Default.PersonOff,
                        contentDescription = "User not found",
                        modifier = Modifier.size(52.dp),
                        tint = profileSecondaryText
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "User not found",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = profilePrimaryText
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "This profile may have been deleted or doesn't exist.",
                        fontSize = 13.sp,
                        color = profileSecondaryText,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(18.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (!isCurrentUser) {
                            OutlinedButton(onClick = onBack) {
                                Text("Go Back")
                            }
                        }
                        Button(
                            onClick = { profileViewModel.loadProfile(normalizedProfileUserId, isRefresh = true) },
                            colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                        ) {
                            Text("Retry")
                        }
                    }
                }
            }
        } else if (profileError != null && profileUser == null && userPosts.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(24.dp)
                ) {
                    Icon(
                        Icons.Default.CloudOff,
                        contentDescription = "Error",
                        modifier = Modifier.size(48.dp),
                        tint = MaterialTheme.colorScheme.error
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        text = "Couldn't load profile",
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = profileError ?: "Please check connection and retry",
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Button(
                        onClick = { profileViewModel.loadProfile(normalizedProfileUserId) },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Text("Retry")
                    }
                }
            }
        } else {
            // Instagram-style single continuous vertical scroll + sticky tabs + pull-to-refresh
            val profilePullState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
            val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val profileContentBottomPadding = navBarBottomPadding + 104.dp

            val savedLocalOrder = remember(currentUserId, localPostOrderVersion) {
                if (isCurrentUser) com.example.utils.BlendAndPostOrderManager.getSavedPostOrder(context, currentUserId)
                else emptyList()
            }
            val allDisplayPosts = remember(userPosts, collabPosts, savedLocalOrder) {
                val base = (userPosts + collabPosts)
                    .distinctBy { it.id }
                    .filter { !it.isArchived && !it.isDeleted && !it.isRemovedByAdmin && !it.isTrialReel }
                com.example.utils.BlendAndPostOrderManager.applyLocalPostOrder(base, savedLocalOrder)
            }

            if (showProHub) {
                com.example.ui.components.ProHubBottomSheet(
                    onDismiss = { showProHub = false },
                    onOpenDeepLink = { route -> onNavigate(route) }
                )
            }
            if (showReorderPostsDialog && isCurrentUser) {
                var draftIds by remember(allDisplayPosts) { mutableStateOf(allDisplayPosts.map { it.id }) }
                val postById = remember(allDisplayPosts) { allDisplayPosts.associateBy { it.id } }
                AlertDialog(
                    onDismissRequest = { showReorderPostsDialog = false },
                    title = { Text("Reorder posts on this device", fontWeight = FontWeight.Bold) },
                    text = {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 360.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(draftIds.size, key = { draftIds[it] }) { idx ->
                                val pid = draftIds[idx]
                                val p = postById[pid]
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                                        .padding(horizontal = 10.dp, vertical = 6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        text = "${idx + 1}. " + (p?.caption?.take(28)?.ifBlank { "Post" } ?: "Post"),
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        fontSize = 13.sp
                                    )
                                    IconButton(
                                        onClick = {
                                            if (idx > 0) {
                                                val m = draftIds.toMutableList()
                                                val item = m.removeAt(idx)
                                                m.add(idx - 1, item)
                                                draftIds = m
                                            }
                                        },
                                        enabled = idx > 0,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowUp, contentDescription = "Move up ${idx + 1}", modifier = Modifier.size(18.dp))
                                    }
                                    IconButton(
                                        onClick = {
                                            if (idx < draftIds.lastIndex) {
                                                val m = draftIds.toMutableList()
                                                val item = m.removeAt(idx)
                                                m.add(idx + 1, item)
                                                draftIds = m
                                            }
                                        },
                                        enabled = idx < draftIds.lastIndex,
                                        modifier = Modifier.size(32.dp)
                                    ) {
                                        Icon(Icons.Default.KeyboardArrowDown, contentDescription = "Move down ${idx + 1}", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = {
                                com.example.utils.BlendAndPostOrderManager.savePostOrder(context, currentUserId, draftIds)
                                localPostOrderVersion++
                                showReorderPostsDialog = false
                                android.widget.Toast.makeText(context, "Post order saved on this device", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        ) { Text("Save") }
                    },
                    dismissButton = {
                        Row {
                            TextButton(
                                onClick = {
                                    com.example.utils.BlendAndPostOrderManager.clearPostOrder(context, currentUserId)
                                    localPostOrderVersion++
                                    showReorderPostsDialog = false
                                }
                            ) { Text("Reset") }
                            TextButton(onClick = { showReorderPostsDialog = false }) { Text("Cancel") }
                        }
                    }
                )
            }

            val reelsPosts = remember(allDisplayPosts) {
                allDisplayPosts.filter { post ->
                    val isVideoType = post.mediaType.equals("video", ignoreCase = true) ||
                        post.mediaType.equals("reel", ignoreCase = true)
                    val mUrl = post.postUrl.ifEmpty { post.postUrls.firstOrNull() ?: "" }
                    isVideoType || (mUrl.isNotEmpty() && !com.example.utils.MediaResolver.isImage(mUrl))
                }
            }

            val tabs = remember(trialPosts.isNotEmpty()) {
                listOf(
                    ProfileTabItem(0, SocialGlyphs.grid, "Posts"),
                    ProfileTabItem(1, SocialGlyphs.reels, "Reels"),
                    ProfileTabItem(5, InstagramIcons.RepostOutline, "Reposts"),
                    ProfileTabItem(2, SocialGlyphs.tagged, "Tagged"),
                    ProfileTabItem(3, SocialGlyphs.collaborators, "Collabs")
                ) + if (trialPosts.isNotEmpty()) listOf(ProfileTabItem(7, Icons.Default.Science, "Trial Reels")) else emptyList()
            }
            LaunchedEffect(tabs.size) {
                if (selectedTabIndex !in tabs.indices) selectedTabIndex = 0
            }

            val activeTabId = tabs.getOrNull(selectedTabIndex.coerceIn(0, tabs.lastIndex))?.id ?: 0
            val gridPrefs = remember(context) { context.getSharedPreferences("profile_gallery", android.content.Context.MODE_PRIVATE) }
            val gridKey = "columns_$activeAccountUid"
            var gridColumns by remember(gridKey) { mutableIntStateOf(gridPrefs.getInt(gridKey, 3).coerceIn(2, 4)) }
            var galleryMedia by remember(activeAccountUid, targetProfileUid) { mutableStateOf(GalleryMedia.ALL) }
            var gallerySort by remember(activeAccountUid, targetProfileUid) { mutableStateOf(GallerySort.DEFAULT) }
            val videoIds = remember(reelsPosts) { reelsPosts.mapTo(hashSetOf()) { it.id } }
            val publicCollabs = remember(collabPosts, allDisplayPosts) {
                val ids = collabPosts.mapTo(hashSetOf()) { it.id }
                allDisplayPosts.filter { it.id in ids }
            }
            val gallery = remember(activeTabId, galleryMedia, gallerySort, allDisplayPosts, videoIds, publicCollabs) {
                when (activeTabId) {
                    0 -> galleryPosts(allDisplayPosts, videoIds, galleryMedia, gallerySort)
                    1 -> galleryPosts(reelsPosts, videoIds, GalleryMedia.ALL, gallerySort)
                    3 -> galleryPosts(publicCollabs, videoIds, GalleryMedia.ALL, gallerySort)
                    else -> emptyList()
                }
            }
            val unlockedItems by remember(isCurrentUser, currentUserId, activeTabId) {
                if (isCurrentUser && currentUserId.isNotBlank() && activeTabId == 8) {
                    ExclusiveContentRepository.observeBuyerUnlockedItems(currentUserId)
                } else {
                    kotlinx.coroutines.flow.flowOf(emptyList())
                }
            }.collectAsStateWithLifecycle(initialValue = emptyList())

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                state = profilePullState,
                indicator = {
                    com.example.ui.components.SocialIndiaBrandPullToRefreshIndicator(
                        state = profilePullState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                onRefresh = {
                    profileViewModel.refreshProfile(profileUserId)
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(top = padding.calculateTopPadding())
            ) {
                LazyColumn(
                    state = profileListState,
                    modifier = Modifier
                        .fillMaxSize()
                        .then(
                            if (equippedProfileThemeBrush != null) {
                                Modifier.background(equippedProfileThemeBrush)
                            } else {
                                Modifier.background(MaterialTheme.colorScheme.background)
                            }
                        ),
                    contentPadding = PaddingValues(bottom = profileContentBottomPadding)
                ) {
                    item(key = "profile_header", contentType = "profile_header") {
                        Column(
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            // Avatar + Stats
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                // 86.dp Circular Avatar with Live / Story Ring, optional Animated Cosmetics Frame & "+" badge
                                val hasActiveProfileStories = profileUserStories.isNotEmpty()
                                val isProfileLiveNow = profileLiveSession != null
                                val activeNote = profileNote
                                Box(
                                    modifier = Modifier
                                        .width(96.dp)
                                        .height(114.dp),
                                    contentAlignment = Alignment.BottomCenter
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(92.dp)
                                            .clip(CircleShape)
                                            .bounceClick(pressedScale = 0.92f)
                                            .combinedClickable(
                                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                                indication = null,
                                                onLongClick = { showZoomableProfilePhoto = true },
                                                onClick = {
                                                    when {
                                                        isProfileLiveNow && profileLiveSession != null -> {
                                                            try {
                                                                val intent = android.content.Intent(context, com.example.ui.LiveActivity::class.java).apply {
                                                                    putExtra("liveID", profileLiveSession.storyId)
                                                                    putExtra("userID", activeAccountUid)
                                                                    putExtra("userName", RepositoryManager.currentUserState.value?.username?.ifBlank { "Viewer" } ?: "Viewer")
                                                                    putExtra("isHost", targetProfileUid == activeAccountUid)
                                                                    putExtra("hostUid", targetProfileUid)
                                                                    putExtra("hostUsername", profileUser?.username ?: profileLiveSession.username)
                                                                    putExtra("hostAvatar", profileUser?.avatarUrl ?: profileLiveSession.avatarUrl)
                                                                }
                                                                context.startActivity(intent)
                                                            } catch (_: Exception) {
                                                                Toast.makeText(context, "Unable to open live stream", Toast.LENGTH_SHORT).show()
                                                            }
                                                        }
                                                        hasActiveProfileStories -> {
                                                            com.example.repository.StoryRingIndexManager.markStorySeen(
                                                                currentUserId,
                                                                targetProfileUid,
                                                                profileUserStories.maxOfOrNull { it.timestamp } ?: System.currentTimeMillis()
                                                            )
                                                            com.example.utils.GlobalMediaSessionManager.requestFocus(
                                                                com.example.utils.MediaSource.STORY,
                                                                context
                                                            )
                                                            showProfileStoryViewer = true
                                                        }
                                                        !isCurrentUser -> {
                                                            showZoomableProfilePhoto = true
                                                        }
                                                        else -> {
                                                            showStoryCreator = true
                                                        }
                                                    }
                                                }
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (isProfileLiveNow) {
                                            val liveBrush = androidx.compose.ui.graphics.Brush.sweepGradient(
                                                listOf(Color(0xFFFF1744), Color(0xFFFF2A6D), Color(0xFFFF9100), Color(0xFFFF1744))
                                            )
                                            Box(
                                                modifier = Modifier
                                                    .size(90.dp)
                                                    .clip(CircleShape)
                                                    .border(3.dp, liveBrush, CircleShape)
                                                    .padding(4.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                com.example.ui.components.StoryAvatar(
                                                    userId = targetProfileUid,
                                                    size = 80.dp,
                                                    avatarUrl = profileUser?.avatarUrl,
                                                    username = profileUser?.username.orEmpty(),
                                                    displayName = profileUser?.displayName.orEmpty(),
                                                    forceNoRing = true,
                                                    enableStoryTap = false
                                                )
                                            }
                                        } else if (profileCosmetics.equippedFrameId != "frame_none" && !hasActiveProfileStories) {
                                            CosmeticAvatarFrameRing(
                                                frameId = profileCosmetics.equippedFrameId,
                                                avatarUrl = profileUser?.avatarUrl ?: "",
                                                size = 78.dp,
                                                contentDescription = "Profile Picture"
                                            )
                                        } else {
                                            com.example.ui.components.StoryAvatar(
                                                userId = targetProfileUid,
                                                size = 90.dp,
                                                avatarUrl = profileUser?.avatarUrl,
                                                username = profileUser?.username.orEmpty(),
                                                displayName = profileUser?.displayName.orEmpty(),
                                                enableStoryTap = false
                                            )
                                        }

                                        if (isProfileLiveNow) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomCenter)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(Color(0xFFFF1744))
                                                    .border(1.5.dp, MaterialTheme.colorScheme.background, RoundedCornerShape(6.dp))
                                                    .padding(horizontal = 7.dp, vertical = 2.dp)
                                            ) {
                                                Text(
                                                    text = "LIVE",
                                                    color = Color.White,
                                                    fontSize = 9.sp,
                                                    fontWeight = FontWeight.Black,
                                                    letterSpacing = 0.8.sp
                                                )
                                            }
                                        } else if (isCurrentUser) {
                                            Box(
                                                modifier = Modifier
                                                    .align(Alignment.BottomEnd)
                                                    .size(26.dp)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFF0095F6))
                                                    .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                                                    .clickable { showStoryCreator = true },
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Default.Add,
                                                    contentDescription = "Add Story",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (isCurrentUser || activeNote != null) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.TopCenter)
                                                .offset(y = (-6).dp)
                                                .defaultMinSize(minHeight = 48.dp)
                                                .zIndex(5f)
                                                .bounceClick(pressedScale = 0.92f)
                                                .clickable(
                                                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    when {
                                                        isCurrentUser && activeNote != null -> showProfileMyNoteOptions = true
                                                        isCurrentUser -> showProfileNoteComposer = true
                                                        activeNote != null -> showProfileFriendNoteSheet = true
                                                    }
                                                }
                                                .testTag("profile_note_bubble"),
                                            contentAlignment = Alignment.TopCenter
                                        ) {
                                            Surface(
                                                shape = RoundedCornerShape(14.dp),
                                                color = MaterialTheme.colorScheme.surfaceVariant,
                                                shadowElevation = 3.dp,
                                                border = BorderStroke(
                                                    0.8.dp,
                                                    if (activeNote?.audience == "close_friends") {
                                                        Color(0xFF10B981).copy(alpha = 0.6f)
                                                    } else {
                                                        MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)
                                                    }
                                                )
                                            ) {
                                                Text(
                                                    text = when {
                                                        activeNote != null && !activeNote.musicTrackName.isNullOrBlank() ->
                                                            "${activeNote.text} 🎵"
                                                        activeNote != null -> activeNote.text
                                                        else -> "Note..."
                                                    },
                                                    fontSize = 11.sp,
                                                    maxLines = 2,
                                                    overflow = TextOverflow.Ellipsis,
                                                    color = if (activeNote != null) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                                                    fontWeight = FontWeight.Medium,
                                                    modifier = Modifier
                                                        .widthIn(max = 96.dp)
                                                        .padding(horizontal = 10.dp, vertical = 5.dp)
                                                )
                                            }
                                        }
                                    }

                                    if (showProfileNoteComposer && isCurrentUser) {
                                        CreateNoteDialog(
                                            currentUserId = currentUserId,
                                            currentUsername = profileUser?.username?.ifBlank { RepositoryManager.currentUsername } ?: RepositoryManager.currentUsername,
                                            currentUserAvatar = profileUser?.avatarUrl?.ifBlank { RepositoryManager.currentUserAvatar } ?: RepositoryManager.currentUserAvatar,
                                            existingNote = activeNote,
                                            onDismiss = { showProfileNoteComposer = false },
                                            onPublished = { showProfileNoteComposer = false }
                                        )
                                    }

                                    if (showProfileMyNoteOptions && isCurrentUser && activeNote != null) {
                                        MyNoteOptionsDialog(
                                            note = activeNote,
                                            currentUserId = currentUserId,
                                            onDismiss = { showProfileMyNoteOptions = false },
                                            onEdit = {
                                                showProfileMyNoteOptions = false
                                                showProfileNoteComposer = true
                                            },
                                            onDeleted = { showProfileMyNoteOptions = false },
                                            onViewProfile = {}
                                        )
                                    }

                                    if (showProfileFriendNoteSheet && !isCurrentUser && activeNote != null) {
                                        FriendNoteViewerSheet(
                                            note = activeNote,
                                            currentUserId = currentUserId,
                                            onDismiss = { showProfileFriendNoteSheet = false },
                                            onViewProfile = { showProfileFriendNoteSheet = false },
                                            onSendReply = { replyMsg ->
                                                showProfileFriendNoteSheet = false
                                                scope.launch {
                                                    try {
                                                        RepositoryManager.socialRepository.sendMessage(
                                                            senderId = currentUserId,
                                                            receiverId = activeNote.userId,
                                                            message = replyMsg,
                                                            mediaType = "NOTE_REPLY",
                                                            replyToText = "Replying to note: \"${activeNote.text.take(60)}\""
                                                        )
                                                        Toast.makeText(context, "Reply sent to @${activeNote.username}", Toast.LENGTH_SHORT).show()
                                                        onNavigateToChat(activeNote.userId)
                                                    } catch (_: Exception) {
                                                        Toast.makeText(context, "Could not send reply", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(24.dp))

                                // Stats
                                val targetUid = profileUserId ?: currentUserId
                                Row(
                                    modifier = Modifier.weight(1f),
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    ProfileScreenStat(
                                        count = com.example.utils.NumberFormatUtils.formatCount(userPosts.count { !it.isTrialReel }),
                                        label = "Posts",
                                        textColor = profilePrimaryText,
                                        labelColor = profileSecondaryText,
                                        onClick = onScrollToTop
                                    )
                                    ProfileScreenStat(
                                        count = com.example.utils.NumberFormatUtils.formatCount(profileUser?.followerCount ?: 0),
                                        label = "Followers",
                                        textColor = profilePrimaryText,
                                        labelColor = profileSecondaryText,
                                        onClick = { if (targetUid.isNotEmpty()) onNavigateToFollows(targetUid, "followers") }
                                    )
                                    ProfileScreenStat(
                                        count = com.example.utils.NumberFormatUtils.formatCount(profileUser?.followingCount ?: 0),
                                        label = "Following",
                                        textColor = profilePrimaryText,
                                        labelColor = profileSecondaryText,
                                        onClick = { if (targetUid.isNotEmpty()) onNavigateToFollows(targetUid, "following") }
                                    )
                                }
                            }

                            // Bio Section
                            Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                                val user = profileUser
                                val isUserVerified = resolveActiveVerifiedState(user)

                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    val uName = user?.username ?: ""
                                    val dispName = user?.displayName?.ifEmpty { uName } ?: uName
                                    Text(
                                        text = dispName,
                                        fontWeight = FontWeight.Bold,
                                        color = profilePrimaryText,
                                        fontSize = 15.sp
                                    )
                                    if (isUserVerified && user != null) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        VerificationBadge(
                                            user = user,
                                            modifier = Modifier.size(16.dp)
                                        )
                                    }
                                    val pronounsText = user?.pronouns
                                    if (!pronounsText.isNullOrBlank()) {
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = pronounsText,
                                            color = profileSecondaryText,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }

                                if (!user?.displayName.isNullOrEmpty() && user?.displayName != user?.username) {
                                    Text(
                                        text = "@${user?.username ?: ""}",
                                        color = profileSecondaryText,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Medium
                                    )
                                }

                                val profileCategory = user?.category
                                if (!profileCategory.isNullOrEmpty()) {
                                    Text(
                                        text = profileCategory,
                                        color = profileSecondaryText,
                                        fontSize = 13.sp
                                    )
                                }

                                if (user?.accountType == "BUSINESS" || user?.businessName?.isNotEmpty() == true) {
                                    val bizCategory = user.businessCategory
                                    if (bizCategory.isNotEmpty() && bizCategory != user.category) {
                                        AssistChip(
                                            onClick = {},
                                            label = { Text(bizCategory, fontSize = 11.sp, fontWeight = FontWeight.SemiBold) },
                                            leadingIcon = { Icon(Icons.Outlined.Storefront, contentDescription = null, modifier = Modifier.size(14.dp)) },
                                            modifier = Modifier.padding(top = 2.dp)
                                        )
                                    }
                                    if (user.businessAddress.isNotEmpty() || user.businessCity.isNotEmpty()) {
                                        val loc = listOf(user.businessAddress, user.businessCity, user.businessState).filter { it.isNotEmpty() }.joinToString(", ")
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                            Icon(Icons.Outlined.LocationOn, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(loc, fontSize = 12.sp, color = profileSecondaryText)
                                        }
                                    }
                                    val bizHours = user.businessHours
                                    if (bizHours.isNotEmpty()) {
                                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 2.dp)) {
                                            Icon(Icons.Outlined.AccessTime, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                                            Spacer(modifier = Modifier.width(4.dp))
                                            Text(bizHours, fontSize = 12.sp, color = profileSecondaryText)
                                        }
                                    }
                                }

                                val bioText = user?.bio
                                if (!bioText.isNullOrEmpty()) {
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = bioText,
                                        color = profilePrimaryText,
                                        fontSize = 14.sp,
                                        lineHeight = 20.sp
                                    )
                                }

                                // External Links Row (Supports Website + Custom Links)
                                val primaryWebsite = profileUser?.websiteUrl?.takeIf { it.isNotBlank() } ?: profileUser?.businessWebsite?.takeIf { it.isNotBlank() }
                                val extraLinksCount = profileUser?.customLinks?.size ?: 0
                                if (primaryWebsite != null || extraLinksCount > 0) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.clickable {
                                            val urlToOpen = primaryWebsite ?: profileUser?.customLinks?.values?.firstOrNull() ?: ""
                                            if (urlToOpen.isNotBlank()) {
                                                try {
                                                    val finalUrl = if (urlToOpen.startsWith("http")) urlToOpen else "https://$urlToOpen"
                                                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl)))
                                                } catch (_: Exception) {}
                                            }
                                        }
                                    ) {
                                        Icon(
                                            Icons.Default.Link,
                                            contentDescription = "External Link",
                                            tint = Color(0xFF0095F6),
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = (primaryWebsite ?: "links.socialindia.app") + if (extraLinksCount > 0) " and $extraLinksCount more" else "",
                                            color = Color(0xFF0095F6),
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                    }
                                }

                                // Pinned Profile Music Player Bar — smart auto-playback with instant mute/pause toggle
                                var showProfileMusicPicker by remember { mutableStateOf(false) }
                                val globalIsPlaying by GlobalAudioPreviewManager.isPlaying.collectAsState()
                                val globalCurrentUrl by GlobalAudioPreviewManager.currentUrl.collectAsState()
                                var localSongTitle by remember(profileUser?.profileMusicTitle) {
                                    mutableStateOf(profileUser?.profileMusicTitle ?: "")
                                }
                                var localSongArtist by remember(profileUser?.profileMusicArtist) {
                                    mutableStateOf(profileUser?.profileMusicArtist ?: "")
                                }
                                var localSongUrl by remember(profileUser?.profileMusicUrl) {
                                    mutableStateOf(profileUser?.profileMusicUrl ?: "")
                                }
                                var hasAutoStartedSong by remember(targetProfileUid, localSongUrl) { mutableStateOf(false) }
                                val hasProfileSong = localSongTitle.isNotBlank() && localSongUrl.isNotBlank()
                                val isPlayingProfileSong = hasProfileSong && globalIsPlaying && globalCurrentUrl == localSongUrl

                                LaunchedEffect(targetProfileUid, localSongUrl) {
                                    if (hasProfileSong && !hasAutoStartedSong) {
                                        hasAutoStartedSong = true
                                        if (GlobalAudioPreviewManager.currentUrl.value != localSongUrl || !GlobalAudioPreviewManager.isPlaying.value) {
                                            GlobalAudioPreviewManager.playOrToggle(context, localSongUrl)
                                        }
                                    }
                                }

                                DisposableEffect(localSongUrl) {
                                    onDispose {
                                        if (localSongUrl.isNotBlank() && GlobalAudioPreviewManager.currentUrl.value == localSongUrl) {
                                            GlobalAudioPreviewManager.stop()
                                        }
                                    }
                                }

                                if (hasProfileSong || isCurrentUser) {
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = if (isPlayingProfileSong) {
                                            Color(0xFF0095F6).copy(alpha = 0.2f)
                                        } else {
                                            profileCardBg
                                        },
                                        border = androidx.compose.foundation.BorderStroke(
                                            width = 1.dp,
                                            color = if (isPlayingProfileSong) {
                                                Color(0xFF0095F6).copy(alpha = 0.7f)
                                            } else {
                                                profileCardBorder
                                            }
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("profile_music_bar")
                                            .clickable {
                                                if (hasProfileSong) {
                                                    GlobalAudioPreviewManager.playOrToggle(context, localSongUrl)
                                                } else if (isCurrentUser) {
                                                    showProfileMusicPicker = true
                                                }
                                            }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(30.dp)
                                                    .clip(CircleShape)
                                                    .background(
                                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                                            listOf(Color(0xFF833AB4), Color(0xFFFD1D1D), Color(0xFFFCAF45))
                                                        )
                                                    ),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = when {
                                                        !hasProfileSong -> Icons.Default.MusicNote
                                                        isPlayingProfileSong -> Icons.Default.Pause
                                                        else -> Icons.Default.PlayArrow
                                                    },
                                                    contentDescription = "Profile Music",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = if (hasProfileSong) localSongTitle else "Add Profile Music",
                                                    fontSize = 12.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = profilePrimaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = if (hasProfileSong) {
                                                        localSongArtist.ifBlank { "Selected Song" }
                                                    } else {
                                                        "Pick any real song like Notes 🎵"
                                                    },
                                                    fontSize = 11.sp,
                                                    color = profileSecondaryText,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                            if (hasProfileSong) {
                                                AnimatedMusicEqualizer(
                                                    isPlaying = isPlayingProfileSong,
                                                    barColor = Color(0xFF0095F6),
                                                    modifier = Modifier.padding(horizontal = 6.dp)
                                                )
                                            }
                                            if (isCurrentUser) {
                                                Surface(
                                                    shape = RoundedCornerShape(10.dp),
                                                    color = Color(0xFF0095F6).copy(alpha = 0.18f),
                                                    modifier = Modifier
                                                        .testTag("change_profile_music_button")
                                                        .clickable {
                                                            if (isPlayingProfileSong) {
                                                                GlobalAudioPreviewManager.stop()
                                                            }
                                                            showProfileMusicPicker = true
                                                        }
                                                ) {
                                                    Text(
                                                        text = if (hasProfileSong) "Change" else "Select",
                                                        color = Color(0xFF38BDF8),
                                                        fontSize = 11.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                if (showProfileMusicPicker) {
                                    MusicPickerSheet(
                                        onDismiss = { showProfileMusicPicker = false },
                                        onTrackSelected = { track ->
                                            val chosenTitle = track.name.orEmpty()
                                            val chosenArtist = track.artistName.orEmpty()
                                            val chosenUrl = track.previewUrl.orEmpty()
                                            localSongTitle = chosenTitle
                                            localSongArtist = chosenArtist
                                            localSongUrl = chosenUrl
                                            showProfileMusicPicker = false
                                            if (currentUserId.isNotEmpty()) {
                                                scope.launch {
                                                    try {
                                                        RepositoryManager.firestore.collection("users")
                                                            .document(currentUserId)
                                                            .update(
                                                                mapOf(
                                                                    "profileMusicTitle" to chosenTitle,
                                                                    "profileMusicArtist" to chosenArtist,
                                                                    "profileMusicUrl" to chosenUrl
                                                                )
                                                            )
                                                        Toast.makeText(context, "Profile song set: $chosenTitle 🎵", Toast.LENGTH_SHORT).show()
                                                    } catch (e: Exception) {
                                                        Toast.makeText(context, "Failed to save music", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            }
                                        }
                                    )
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            // Equipped VIP Entrance Badge + Compact Single-Line Creator Suite Pills (Own profile)
                            if (profileCosmetics.equippedEntranceId != "entrance_none") {
                                Row(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    VipEntranceBadgePill(entranceId = profileCosmetics.equippedEntranceId)
                                }
                            }
                            if (isCurrentUser) {
                                androidx.compose.foundation.lazy.LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    val profileTools = listOf(
                                        Triple("✨ Themes", "cosmetics_store", Color(0xFF9C27B0)),
                                        Triple("🤝 Collabs", "brand_collabs", Color(0xFF10B981)),
                                        Triple("🏆 Leaderboard", "leaderboard", Color(0xFFFFB300)),
                                        Triple("🔥 Templates", "templates", Color(0xFFEE1D52))
                                    )
                                    items(profileTools.size) { idx ->
                                        val (lbl, route, clr) = profileTools[idx]
                                        Surface(
                                            onClick = { onNavigate(route) },
                                            shape = RoundedCornerShape(10.dp),
                                            color = if (hasDarkProfileTheme) clr.copy(alpha = 0.2f) else clr.copy(alpha = 0.12f),
                                            border = BorderStroke(1.dp, clr.copy(alpha = 0.45f)),
                                            modifier = Modifier.bounceClick()
                                        ) {
                                            Text(
                                                text = lbl,
                                                color = profilePrimaryText,
                                                fontSize = 11.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                            )
                                        }
                                    }
                                }
                            }

                            Spacer(modifier = Modifier.height(6.dp))

                            var showQrProfileDialog by remember { mutableStateOf(false) }
                            var showQrScannerDialog by remember { mutableStateOf(false) }
                            var showCreatorInsightsExpanded by remember { mutableStateOf(false) }

                            if (isCurrentUser) {
                                androidx.compose.material3.OutlinedButton(
                                    onClick = { onNavigate("creator_studio/overview") },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp)
                                ) { Text("Creator Studio") }
                            } else {
                                com.example.studio.SubscriberEntry(targetProfileUid)
                                com.example.studio.CommunityEntry(targetProfileUid)
                            }

                            // Professional Creator Dashboard Card (Reach, Impressions, Engagement, Real Monetization Status)
                            if (isCurrentUser) {
                                val authMonProfileDoc by remember(targetProfileUid) {
                                    com.example.repository.MonetizationRepository.getAuthoritativeMonetizationFlow(targetProfileUid)
                                }.collectAsStateWithLifecycle(initialValue = null)
                                val isProfileMonetized = profileUser?.isMonetized == true ||
                                    profileUser?.monetizationStatus.equals("ACTIVE", ignoreCase = true) ||
                                    profileUser?.monetizationStatus.equals("APPROVED", ignoreCase = true) ||
                                    authMonProfileDoc?.status.equals("ACTIVE", ignoreCase = true) ||
                                    authMonProfileDoc?.status.equals("APPROVED", ignoreCase = true)
                                val isProfileMonPending = !isProfileMonetized && (
                                    profileUser?.monetizationRequested == true ||
                                        profileUser?.monetizationStatus.equals("PENDING", ignoreCase = true) ||
                                        profileUser?.monetizationStatus.equals("REQUESTED", ignoreCase = true) ||
                                        profileUser?.monetizationStatus.equals("Under Review", ignoreCase = true) ||
                                        authMonProfileDoc?.status.equals("PENDING", ignoreCase = true) ||
                                        authMonProfileDoc?.status.equals("REQUESTED", ignoreCase = true)
                                )
                                val reqMonFollowers = profileMonetizationSettings.minFollowersForMonetization.coerceAtLeast(1)
                                val currentFollowersVal = profileUser?.followerCount ?: 0

                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = profileCardBg,
                                    border = BorderStroke(1.dp, profileCardBorder),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp, vertical = 4.dp)
                                        .bounceClick(pressedScale = 0.98f)
                                        .clickable { showCreatorInsightsExpanded = !showCreatorInsightsExpanded }
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .padding(horizontal = 12.dp, vertical = 10.dp)
                                            .animateContentSize(
                                                spring(dampingRatio = 0.78f, stiffness = Spring.StiffnessMediumLow)
                                            )
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column {
                                                Text(
                                                    text = "Your dashboard",
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 13.5.sp,
                                                    color = profilePrimaryText
                                                )
                                                val totalReach = userPosts.sumOf { it.viewsCount }
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    Text(
                                                        text = "↗",
                                                        fontSize = 12.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        color = Color(0xFF10B981)
                                                    )
                                                    Text(
                                                        text = "${com.example.utils.NumberFormatUtils.formatCount(totalReach)} views in the last 30 days.",
                                                        fontSize = 11.5.sp,
                                                        color = profileSecondaryText
                                                    )
                                                }
                                            }
                                            Icon(
                                                imageVector = if (showCreatorInsightsExpanded) Icons.Default.KeyboardArrowUp else Icons.Default.ChevronRight,
                                                contentDescription = "Insights",
                                                tint = profileSecondaryText,
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }

                                        androidx.compose.animation.AnimatedVisibility(visible = showCreatorInsightsExpanded) {
                                            Column(modifier = Modifier.padding(top = 10.dp)) {
                                                HorizontalDivider(color = profilePrimaryText.copy(alpha = 0.1f))
                                                Spacer(modifier = Modifier.height(8.dp))
                                                val reachVal = userPosts.sumOf { it.viewsCount }
                                                val engagementVal = userPosts.sumOf { it.likesCount + it.commentsCount + it.sharesCount + it.savesCount }
                                                val impressionsVal = reachVal + engagementVal
                                                Row(
                                                    modifier = Modifier.fillMaxWidth(),
                                                    horizontalArrangement = Arrangement.SpaceBetween
                                                ) {
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Text(com.example.utils.NumberFormatUtils.formatCount(reachVal), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = profilePrimaryText)
                                                        Text("Reach", fontSize = 11.sp, color = profileSecondaryText)
                                                    }
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Text(com.example.utils.NumberFormatUtils.formatCount(impressionsVal), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = profilePrimaryText)
                                                        Text("Impressions", fontSize = 11.sp, color = profileSecondaryText)
                                                    }
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        Text(com.example.utils.NumberFormatUtils.formatCount(engagementVal), fontWeight = FontWeight.Bold, fontSize = 14.sp, color = profilePrimaryText)
                                                        Text("Engagement", fontSize = 11.sp, color = profileSecondaryText)
                                                    }
                                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                        val (mLabel, mColor) = when {
                                                            isProfileMonetized -> "Active ✓" to Color(0xFF10B981)
                                                            isProfileMonPending -> "Review" to Color(0xFFFF9800)
                                                            currentFollowersVal >= reqMonFollowers -> "Apply" to Color(0xFF38BDF8)
                                                            else -> "Locked" to Color(0xFFFF5252)
                                                        }
                                                        Text(mLabel, fontWeight = FontWeight.Bold, fontSize = 13.sp, color = mColor)
                                                        Text("Monetization", fontSize = 11.sp, color = profileSecondaryText)
                                                    }
                                                }
                                                Spacer(modifier = Modifier.height(8.dp))
                                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                                    OutlinedButton(
                                                        onClick = { onNavigate("monetization") },
                                                        modifier = Modifier
                                                            .weight(1f)
                                                            .height(36.dp)
                                                            .testTag("profile_monetization_button"),
                                                        shape = RoundedCornerShape(8.dp),
                                                        border = BorderStroke(1.dp, profileCardBorder),
                                                        contentPadding = PaddingValues(0.dp)
                                                    ) {
                                                        Text(
                                                            if (isProfileMonetized) "Monetization ₹" else "Monetization",
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.Bold,
                                                            color = profilePrimaryText,
                                                            maxLines = 1
                                                        )
                                                    }
                                                    OutlinedButton(
                                                        onClick = { onNavigate("wallet") },
                                                        modifier = Modifier
                                                            .weight(0.85f)
                                                            .height(36.dp)
                                                            .testTag("profile_wallet_button"),
                                                        shape = RoundedCornerShape(8.dp),
                                                        border = BorderStroke(1.dp, profileCardBorder),
                                                        contentPadding = PaddingValues(0.dp)
                                                    ) {
                                                        Text("Wallet", fontSize = 11.sp, fontWeight = FontWeight.Bold, color = profilePrimaryText, maxLines = 1)
                                                    }
                                                    OutlinedButton(
                                                        onClick = { onNavigate("professional_dashboard") },
                                                        modifier = Modifier
                                                            .weight(0.85f)
                                                            .height(36.dp)
                                                            .testTag("profile_insights_button"),
                                                        shape = RoundedCornerShape(8.dp),
                                                        border = BorderStroke(1.dp, profileCardBorder),
                                                        contentPadding = PaddingValues(0.dp)
                                                    ) {
                                                        Text("Insights", fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = profilePrimaryText, maxLines = 1)
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }

                                // Monetization-Gated Creator Studio / Earnings Strip
                                val liveWallet = (profileUser?.walletBalance ?: 0.0).toInt()
                                val liveCoins = profileUser?.coins ?: 0L
                                if (isProfileMonetized) {
                                    val balanceLabel = buildString {
                                        append("Active Monetization ✓ • ₹${com.example.utils.NumberFormatUtils.formatCount(liveWallet)}")
                                        if (liveCoins > 0L) {
                                            append("  •  🪙 ${com.example.utils.NumberFormatUtils.formatCount(liveCoins.toInt())}")
                                        }
                                    }
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color.Transparent,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                            .clip(RoundedCornerShape(14.dp))
                                            .background(
                                                androidx.compose.ui.graphics.Brush.horizontalGradient(
                                                    listOf(Color(0xFF111827), Color(0xFF18181B), Color(0xFF1E1B4B))
                                                )
                                            )
                                            .border(1.dp, Color(0xFF00E676).copy(alpha = 0.45f), RoundedCornerShape(14.dp))
                                            .testTag("profile_earn_money_banner")
                                            .clickable { onNavigate("wallet") }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                Icon(
                                                    imageVector = Icons.Default.VerifiedUser,
                                                    contentDescription = "Active Monetization",
                                                    tint = Color(0xFF00E676),
                                                    modifier = Modifier.size(20.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column {
                                                    Text(
                                                        text = balanceLabel,
                                                        color = Color.White,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.ExtraBold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = "Monetization Active • Gifts, RPM & Rewards Unlocked",
                                                        color = Color(0xFFA7F3D0),
                                                        fontSize = 10.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFFFE2C55)
                                            ) {
                                                Text(
                                                    text = "Wallet →",
                                                    color = Color.White,
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                } else {
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = profileCardBg,
                                        border = BorderStroke(
                                            1.dp,
                                            if (currentFollowersVal >= reqMonFollowers) Color(0xFF10B981).copy(alpha = 0.55f)
                                            else profileCardBorder
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                            .testTag("profile_monetization_gate_banner")
                                            .clickable { onNavigate("monetization") }
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                                Icon(
                                                    imageVector = if (isProfileMonPending) Icons.Default.HourglassTop else Icons.Default.Lock,
                                                    contentDescription = "Monetization Status",
                                                    tint = if (currentFollowersVal >= reqMonFollowers) Color(0xFF10B981) else Color(0xFFFFB300),
                                                    modifier = Modifier.size(19.dp)
                                                )
                                                Spacer(modifier = Modifier.width(8.dp))
                                                Column {
                                                    Text(
                                                        text = when {
                                                            isProfileMonPending -> "Monetization Under Review"
                                                            currentFollowersVal >= reqMonFollowers -> "Eligible for Creator Monetization"
                                                            else -> "Monetization Locked • $currentFollowersVal/$reqMonFollowers Followers"
                                                        },
                                                        color = profilePrimaryText,
                                                        fontSize = 12.5.sp,
                                                        fontWeight = FontWeight.Bold,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                    Text(
                                                        text = if (currentFollowersVal >= reqMonFollowers)
                                                            "Apply now to unlock video earnings & creator payouts"
                                                        else
                                                            "Reach $reqMonFollowers followers to unlock Video Earnings Wallet",
                                                        color = profileSecondaryText,
                                                        fontSize = 10.5.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = if (currentFollowersVal >= reqMonFollowers) Color(0xFF10B981) else Color(0xFF0095F6).copy(alpha = 0.2f)
                                            ) {
                                                Text(
                                                    text = if (isProfileMonPending) "Status" else if (currentFollowersVal >= reqMonFollowers) "Apply" else "View",
                                                    color = if (currentFollowersVal >= reqMonFollowers) Color.White else Color(0xFF38BDF8),
                                                    fontSize = 11.sp,
                                                    fontWeight = FontWeight.ExtraBold,
                                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            var showProfileGiftSheet by remember(targetProfileUid) { mutableStateOf(false) }
                            var profileGiftBurst by remember(targetProfileUid) { mutableStateOf<ContentGiftBurstEvent?>(null) }
                            var showProfileSuperTipSheet by remember(targetProfileUid) { mutableStateOf(false) }
                            var profileTipConfettiAmt by remember(targetProfileUid) { mutableStateOf<Int?>(null) }

                            // Owner actions adapt to available width and the system font scale.
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                if (isCurrentUser) {
                                    ProfileOwnerActions(
                                        ink = profilePrimaryText,
                                        card = profileCardBg,
                                        suggesting = showSuggestedPeople,
                                        edit = onNavigateToEditProfile,
                                        share = { showQrProfileDialog = true },
                                        scan = { showQrScannerDialog = true },
                                        discover = { showSuggestedPeople = !showSuggestedPeople }
                                    )
                                } else {
                                    val targetUserObj = profileUser ?: com.example.model.User(id = profileUserId ?: "")
                                    val hasActiveSubscriptionPlan = creatorPlan != null && creatorPlan?.status.equals("ACTIVE", ignoreCase = true) && (creatorPlan?.price ?: 0.0) > 0.0

                                    SocialFollowButton(
                                        targetUser = targetUserObj,
                                        modifier = Modifier.weight(1f).height(36.dp)
                                    )
                                    Button(
                                        onClick = {
                                            profileUser?.id?.let { uid -> onNavigateToChat(uid) }
                                        },
                                        modifier = Modifier.weight(1f).height(36.dp).bounceClick(),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = profileCardBg,
                                            contentColor = profilePrimaryText
                                        ),
                                        border = BorderStroke(1.dp, profileCardBorder),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                                    ) {
                                        Text(
                                            text = "Message",
                                            color = profilePrimaryText,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 13.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                    if (hasActiveSubscriptionPlan) {
                                        Button(
                                            onClick = {
                                                if (!isSubscribedToCreator) {
                                                    try {
                                                        val intent = android.content.Intent(context, com.example.ui.SubscriptionActivity::class.java).apply {
                                                            putExtra("creatorId", targetUserObj.id)
                                                            putExtra("creatorName", targetUserObj.username.ifEmpty { "Creator" })
                                                            putExtra("amount", String.format(java.util.Locale.US, "%.2f", creatorPlan?.price ?: 49.0))
                                                            putExtra("purpose", "CREATOR_EXCLUSIVE")
                                                        }
                                                        context.startActivity(intent)
                                                    } catch (_: Exception) {
                                                        Toast.makeText(context, "Unable to open subscription checkout", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            modifier = Modifier.weight(1f).height(36.dp).bounceClick(),
                                            colors = ButtonDefaults.buttonColors(
                                                containerColor = if (isSubscribedToCreator) Color(0xFF1B5E20) else Color(0xFF7B1FA2),
                                                contentColor = Color.White
                                            ),
                                            shape = RoundedCornerShape(8.dp),
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
                                        ) {
                                            Text(
                                                text = if (isSubscribedToCreator) "Subscribed ✓" else "Subscribe",
                                                color = Color.White,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 12.5.sp,
                                                maxLines = 1,
                                                softWrap = false
                                            )
                                        }
                                    }
                                    FilledTonalIconButton(
                                        onClick = { showSuggestedPeople = !showSuggestedPeople },
                                        modifier = Modifier.size(36.dp).bounceClick(),
                                        shape = RoundedCornerShape(8.dp),
                                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                                            containerColor = if (showSuggestedPeople) MaterialTheme.colorScheme.primary.copy(alpha = 0.2f) else profileCardBg
                                        )
                                    ) {
                                        Icon(
                                            Icons.Default.PersonAdd,
                                            contentDescription = "Suggested People",
                                            tint = if (showSuggestedPeople) MaterialTheme.colorScheme.primary else profilePrimaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            // Clean Single-Line Scrollable Creator Support & Actions Row (never squished)
                            if (!isCurrentUser && targetProfileUid.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(8.dp))
                                androidx.compose.foundation.lazy.LazyRow(
                                    contentPadding = PaddingValues(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    item("tip") {
                                        Surface(
                                            onClick = {
                                                triggerCrispMicroHaptic(context, strong = true)
                                                showProfileSuperTipSheet = true
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = profileCardBg,
                                            border = BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.55f))
                                        ) {
                                            Text("💎 Tip", color = Color(0xFFFFD700), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                                        }
                                    }
                                    item("gift") {
                                        Surface(
                                            onClick = { showProfileGiftSheet = true },
                                            shape = RoundedCornerShape(10.dp),
                                            color = profileCardBg,
                                            border = BorderStroke(1.dp, Color(0xFFFF8F00).copy(alpha = 0.55f))
                                        ) {
                                            Text("🎁 Super Gift", color = Color(0xFFFF8F00), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                                        }
                                    }
                                    item("call") {
                                        Surface(
                                            onClick = {
                                                val targetUid = profileUser?.id ?: profileUserId ?: ""
                                                val targetName = profileUser?.username ?: "User"
                                                val targetPhoto = profileUser?.avatarUrl ?: ""
                                                if (targetUid.isNotEmpty()) {
                                                    com.example.zego.SocialIndiaZegoManager.startVoiceCall(context, targetUid, targetName, targetPhoto)
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = profileCardBg,
                                            border = BorderStroke(1.dp, profileCardBorder)
                                        ) {
                                            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Icon(Icons.Default.Call, contentDescription = null, tint = profilePrimaryText, modifier = Modifier.size(14.dp))
                                                Text("Call", color = profilePrimaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                    item("video_call") {
                                        Surface(
                                            onClick = {
                                                val targetUid = profileUser?.id ?: profileUserId ?: ""
                                                val targetName = profileUser?.username ?: "User"
                                                val targetPhoto = profileUser?.avatarUrl ?: ""
                                                if (targetUid.isNotEmpty()) {
                                                    com.example.zego.SocialIndiaZegoManager.startVideoCall(context, targetUid, targetName, targetPhoto)
                                                }
                                            },
                                            shape = RoundedCornerShape(10.dp),
                                            color = profileCardBg,
                                            border = BorderStroke(1.dp, profileCardBorder)
                                        ) {
                                            Row(modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                                                Icon(Icons.Default.Videocam, contentDescription = null, tint = profilePrimaryText, modifier = Modifier.size(14.dp))
                                                Text("Video", color = profilePrimaryText, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
                                            }
                                        }
                                    }
                                    item("shoutout") {
                                        Surface(
                                            onClick = { onNavigate("brand_collabs") },
                                            shape = RoundedCornerShape(10.dp),
                                            color = profileCardBg,
                                            border = BorderStroke(1.dp, Color(0xFF10B981).copy(alpha = 0.5f))
                                        ) {
                                            Text("🤝 Book Shoutout", color = Color(0xFF10B981), fontSize = 12.sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp))
                                        }
                                    }
                                }
                                if (showProfileGiftSheet) {
                                    CreatorGiftBottomSheet(
                                        creatorId = targetProfileUid,
                                        creatorUsername = profileUser?.username?.ifBlank { "Creator" } ?: "Creator",
                                        contentId = targetProfileUid,
                                        contentType = "POST",
                                        onDismiss = { showProfileGiftSheet = false },
                                        onGiftSent = { ev -> profileGiftBurst = ev }
                                    )
                                }
                                profileGiftBurst?.let { ev ->
                                    androidx.compose.ui.window.Dialog(
                                        onDismissRequest = { profileGiftBurst = null },
                                        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
                                    ) {
                                        AnimatedGiftBurstOverlay(
                                            event = ev,
                                            onFinished = { profileGiftBurst = null },
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                }
                                if (showProfileSuperTipSheet) {
                                    CreatorSuperTipSheet(
                                        creatorId = profileUser?.id ?: profileUserId ?: "",
                                        creatorName = profileUser?.username?.ifBlank { "Creator" } ?: "Creator",
                                        creatorAvatar = profileUser?.avatarUrl ?: "",
                                        postId = "",
                                        onDismiss = { showProfileSuperTipSheet = false },
                                        onTipSuccess = { amt ->
                                            showProfileSuperTipSheet = false
                                            profileTipConfettiAmt = amt
                                        }
                                    )
                                }
                                profileTipConfettiAmt?.let { tipAmt ->
                                    androidx.compose.ui.window.Dialog(
                                        onDismissRequest = { profileTipConfettiAmt = null },
                                        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
                                    ) {
                                        SuperTipConfettiOverlay(
                                            visible = true,
                                            amountInr = tipAmt,
                                            creatorName = profileUser?.username?.ifBlank { "Creator" } ?: "Creator",
                                            onFinished = { profileTipConfettiAmt = null }
                                        )
                                    }
                                }
                            }

                            // Instagram-style QR Share Profile Dialog + Real Scannable ZXing QR Bitmap
                            if (showQrProfileDialog) {
                                val qrUsername = profileUser?.username?.ifEmpty { "social_india" } ?: "social_india"
                                val qrUserId = targetProfileUid.ifBlank { profileUser?.id.orEmpty() }
                                val profileQrPayload = if (qrUserId.isNotBlank()) "socialindia://profile/$qrUserId" else "https://socialindia-2cdf0.web.app/?u=$qrUsername"
                                val profileDeepLink = "https://socialindia-2cdf0.web.app/?u=$qrUsername"
                                val qrBitmap = remember(profileQrPayload) {
                                    generateScannableProfileQrBitmap(profileQrPayload, 512)
                                }
                                androidx.compose.ui.window.Dialog(onDismissRequest = { showQrProfileDialog = false }) {
                                    val qrPalettes = remember {
                                        listOf(
                                            listOf(Color(0xFFF09433), Color(0xFFDC2743), Color(0xFFBC1888)),
                                            listOf(Color(0xFF2563EB), Color(0xFF06B6D4), Color(0xFF10B981)),
                                            listOf(Color(0xFF7C3AED), Color(0xFFEC4899), Color(0xFFF43F5E)),
                                            listOf(Color(0xFF111827), Color(0xFF374151), Color(0xFF6B7280)),
                                            listOf(Color(0xFFF59E0B), Color(0xFFEF4444), Color(0xFF9333EA))
                                        )
                                    }
                                    var selectedPaletteIdx by remember { mutableIntStateOf(0) }
                                    val activePalette = qrPalettes[selectedPaletteIdx]
                                    val accentColor = activePalette[1]
                                    Card(
                                        shape = RoundedCornerShape(24.dp),
                                        colors = CardDefaults.cardColors(containerColor = Color.White),
                                        modifier = Modifier.fillMaxWidth().padding(12.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(22.dp),
                                            horizontalAlignment = Alignment.CenterHorizontally
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(210.dp)
                                                    .clip(RoundedCornerShape(20.dp))
                                                    .background(
                                                        androidx.compose.ui.graphics.Brush.linearGradient(activePalette)
                                                    )
                                                    .padding(12.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Surface(
                                                    shape = RoundedCornerShape(14.dp),
                                                    color = Color.White,
                                                    modifier = Modifier.fillMaxSize()
                                                ) {
                                                    Box(contentAlignment = Alignment.Center, modifier = Modifier.padding(10.dp)) {
                                                        if (qrBitmap != null) {
                                                            androidx.compose.foundation.Image(
                                                                bitmap = qrBitmap.asImageBitmap(),
                                                                contentDescription = "Scannable Profile QR Code",
                                                                modifier = Modifier.fillMaxSize()
                                                            )
                                                        } else {
                                                            Icon(
                                                                Icons.Default.QrCode2,
                                                                contentDescription = "Profile QR Code",
                                                                tint = accentColor,
                                                                modifier = Modifier.size(140.dp)
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(10.dp))
                                            Row(
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                qrPalettes.forEachIndexed { idx, palette ->
                                                    val isSel = idx == selectedPaletteIdx
                                                    Box(
                                                        modifier = Modifier
                                                            .size(if (isSel) 24.dp else 20.dp)
                                                            .clip(CircleShape)
                                                            .background(androidx.compose.ui.graphics.Brush.linearGradient(palette))
                                                            .border(
                                                                width = if (isSel) 2.dp else 1.dp,
                                                                color = if (isSel) Color.Black else Color.LightGray,
                                                                shape = CircleShape
                                                            )
                                                            .clickable { selectedPaletteIdx = idx }
                                                    )
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(12.dp))
                                            Text(
                                                text = "@${qrUsername.uppercase()}",
                                                fontWeight = FontWeight.ExtraBold,
                                                fontSize = 18.sp,
                                                color = accentColor
                                            )
                                            Text(
                                                text = "Scan to open this profile instantly",
                                                fontSize = 11.5.sp,
                                                color = Color(0xFF6B7280)
                                            )
                                            Spacer(modifier = Modifier.height(14.dp))
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                                        clipboard?.setPrimaryClip(android.content.ClipData.newPlainText("Profile Link", profileDeepLink))
                                                        Toast.makeText(context, "Profile link copied!", Toast.LENGTH_SHORT).show()
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(12.dp),
                                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
                                                ) {
                                                    Icon(Icons.Default.Link, contentDescription = null, modifier = Modifier.size(15.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Copy", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                                OutlinedButton(
                                                    onClick = {
                                                        showQrProfileDialog = false
                                                        showQrScannerDialog = true
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    shape = RoundedCornerShape(12.dp),
                                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
                                                ) {
                                                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = accentColor, modifier = Modifier.size(15.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Scan", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = accentColor)
                                                }
                                                Button(
                                                    onClick = {
                                                        showQrProfileDialog = false
                                                        showShareSheet = true
                                                    },
                                                    modifier = Modifier.weight(1f),
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0095F6)),
                                                    shape = RoundedCornerShape(12.dp),
                                                    contentPadding = PaddingValues(horizontal = 6.dp, vertical = 10.dp)
                                                ) {
                                                    Icon(Icons.Default.Share, contentDescription = null, tint = Color.White, modifier = Modifier.size(15.dp))
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Text("Share", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            OutlinedButton(
                                                onClick = {
                                                    if (qrBitmap != null) {
                                                        val saved = com.example.utils.QrCodeGenerator.saveQrBitmapToGallery(
                                                            context,
                                                            qrBitmap,
                                                            "social_india_qr_${qrUsername.ifBlank { "profile" }}"
                                                        )
                                                        Toast.makeText(
                                                            context,
                                                            if (saved) "QR code saved to Gallery" else "Could not save QR code",
                                                            Toast.LENGTH_SHORT
                                                        ).show()
                                                    } else {
                                                        Toast.makeText(context, "QR not ready yet", Toast.LENGTH_SHORT).show()
                                                    }
                                                },
                                                modifier = Modifier.fillMaxWidth(),
                                                shape = RoundedCornerShape(12.dp)
                                            ) {
                                                Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Save QR code", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                    }
                                }
                            }

                            if (showQrScannerDialog) {
                                ProfileQrScannerDialog(
                                    onDismiss = { showQrScannerDialog = false },
                                    onQrDecoded = { rawPayload ->
                                        showQrScannerDialog = false
                                        scope.launch {
                                            val resolvedUid = resolveProfileIdFromQrPayload(rawPayload)
                                            if (!resolvedUid.isNullOrBlank()) {
                                                onNavigate("profile/${android.net.Uri.encode(resolvedUid)}")
                                            } else {
                                                Toast.makeText(context, "Could not find profile for scanned QR", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                )
                            }

                            if (isCurrentUser && (profileUser?.accountType == "BUSINESS" || profileUser?.isProfessionalAccount == true)) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Button(
                                        onClick = onNavigateToBusinessDashboard,
                                        modifier = Modifier.weight(1.2f).height(38.dp),
                                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(0.dp)
                                    ) {
                                        Icon(Icons.Outlined.Dashboard, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("Business Dashboard", color = MaterialTheme.colorScheme.onPrimaryContainer, fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                    OutlinedButton(
                                        onClick = { onNavigateToCreateAd(null) },
                                        modifier = Modifier.weight(0.8f).height(38.dp),
                                        shape = RoundedCornerShape(10.dp),
                                        contentPadding = PaddingValues(0.dp)
                                    ) {
                                        Icon(Icons.Outlined.Campaign, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Create Ad", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                                    }
                                }
                            } else if (!isCurrentUser && profileUser?.accountType == "BUSINESS" && profileUser?.businessActionButton?.isNotEmpty() == true) {
                                Spacer(modifier = Modifier.height(6.dp))
                                Button(
                                    onClick = {
                                        val url = profileUser?.businessActionUrl.orEmpty()
                                        if (url.isNotEmpty()) {
                                            try {
                                                val finalUrl = if (!url.startsWith("http://") && !url.startsWith("https://") && !url.startsWith("tel:") && !url.startsWith("mailto:")) "https://$url" else url
                                                val intent = Intent(Intent.ACTION_VIEW, Uri.parse(finalUrl))
                                                context.startActivity(intent)
                                            } catch (e: Exception) {
                                                Toast.makeText(context, "Could not open action", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(38.dp),
                                    shape = RoundedCornerShape(10.dp),
                                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                                ) {
                                    Text(profileUser?.businessActionButton ?: "Contact Us", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                }
                            }

                            // Inline Discover People Carousel
                            if (showSuggestedPeople || (isCurrentUser && (profileUser?.followingCount ?: 0) < 3 && suggestedUsersList.isNotEmpty())) {
                                Spacer(modifier = Modifier.height(10.dp))
                                QuickFollowHorizontalSection(
                                    suggestedUsers = suggestedUsersList,
                                    onNavigateToProfile = { uid ->
                                        if (uid.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(uid.trim())}")
                                    },
                                    onSeeAllClick = onNavigateToDiscoverPeople,
                                    onDismissUser = { dismissedUid ->
                                        scope.launch {
                                            RepositoryManager.socialRepository.dismissSuggestion(dismissedUid)
                                            suggestedUsersList = suggestedUsersList.filter { it.user.id != dismissedUid }
                                        }
                                    }
                                )
                            }

                            Spacer(modifier = Modifier.height(10.dp))

                            // Creator Broadcast Channels Section
                            if (creatorChannels.isNotEmpty()) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "Broadcast Channels",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp,
                                            color = MaterialTheme.colorScheme.onBackground
                                        )
                                        Text(
                                            text = "View all",
                                            fontSize = 12.sp,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.SemiBold,
                                            modifier = Modifier.clickable { onNavigateToChannels() }
                                        )
                                    }

                                    creatorChannels.forEach { channel ->
                                        BroadcastChannelProfileEntry(
                                            channel = channel,
                                            currentUserId = currentUserId,
                                            isFollowing = isFollowingCreator,
                                            onFollow = {
                                                scope.launch {
                                                    try {
                                                        RepositoryManager.socialRepository.followUser(currentUserId, targetProfileUid)
                                                        Toast.makeText(context, "Now following @${channel.creatorUsername}", Toast.LENGTH_SHORT).show()
                                                    } catch (ce: kotlinx.coroutines.CancellationException) {
                                                        throw ce
                                                    } catch (_: Exception) {
                                                        Toast.makeText(context, "Couldn't follow creator. Try again.", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            onJoin = {
                                                scope.launch {
                                                    val success = FlagshipFeaturesRepository.joinChannel(channel.id, currentUserId)
                                                    if (success) {
                                                        Toast.makeText(context, "Joined ${channel.title}!", Toast.LENGTH_SHORT).show()
                                                    } else {
                                                        Toast.makeText(context, "Follow creator to join", Toast.LENGTH_SHORT).show()
                                                    }
                                                }
                                            },
                                            onOpen = onNavigateToChannels
                                        )
                                    }
                                }
                            } else if (isCurrentUser) {
                                // Creator Broadcast Channels Shortcut for owner
                                Surface(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 16.dp)
                                        .clickable { onNavigateToChannels() },
                                    shape = RoundedCornerShape(12.dp),
                                    color = profileCardBg,
                                    border = BorderStroke(1.dp, profileCardBorder)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(32.dp)
                                                .clip(CircleShape)
                                                .background(Color(0xFFFE2C55).copy(alpha = 0.18f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                Icons.Default.Campaign,
                                                contentDescription = "Broadcast Channels",
                                                tint = Color(0xFFFE2C55),
                                                modifier = Modifier.size(18.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "Create Broadcast Channel",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 13.sp,
                                                color = profilePrimaryText
                                            )
                                            Text(
                                                text = "Send updates, run polls & connect with audience",
                                                fontSize = 11.sp,
                                                color = profileSecondaryText
                                            )
                                        }
                                        Icon(
                                            Icons.Default.ChevronRight,
                                            contentDescription = null,
                                            tint = profileSecondaryText,
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }
                            }

                            // Story Highlights Tray
                            StoryHighlightsTray(
                                userId = targetProfileUid,
                                isCurrentUser = isCurrentUser,
                                onHighlightClick = { highlight ->
                                    selectedHighlight = highlight
                                    showHighlightViewer = true
                                }
                            )

                            Spacer(modifier = Modifier.height(10.dp))
                        }
                    }

                    // Sticky TabRow (sticks beneath TopAppBar when header scrolls away)
                    stickyHeader(key = "profile_tabs", contentType = "profile_tabs") {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .background(profileBgColor)
                        ) {
                            if (tabs.size > 5) {
                                ScrollableTabRow(
                                    selectedTabIndex = selectedTabIndex.coerceIn(0, (tabs.size - 1).coerceAtLeast(0)),
                                    edgePadding = 4.dp,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    containerColor = profileBgColor,
                                    contentColor = profilePrimaryText,
                                    indicator = { tabPositions ->
                                        if (tabPositions.isNotEmpty()) {
                                            val safeIndex = selectedTabIndex.coerceIn(0, tabPositions.lastIndex)
                                            val selTabId = tabs.getOrNull(safeIndex)?.id
                                            TabRowDefaults.SecondaryIndicator(
                                                Modifier.tabIndicatorOffset(tabPositions[safeIndex]),
                                                color = if (selTabId == 8) ExclusiveGoldMid else if (hasDarkProfileTheme) Color.White else MaterialTheme.colorScheme.primary,
                                                height = 2.dp
                                            )
                                        }
                                    },
                                    divider = {
                                        HorizontalDivider(
                                            color = profilePrimaryText.copy(alpha = 0.12f),
                                            thickness = 0.5.dp
                                        )
                                    }
                                ) {
                                    tabs.forEachIndexed { index, tab ->
                                        val isSelected = selectedTabIndex == index
                                        Tab(
                                            selected = isSelected,
                                            onClick = {
                                                if (isSelected) {
                                                    onScrollToTop()
                                                } else {
                                                    selectedTabIndex = index
                                                }
                                            },
                                            modifier = Modifier.testTag("profile_tab_${tab.label.lowercase()}"),
                                            icon = {
                                                Icon(
                                                    tab.icon,
                                                    contentDescription = tab.label,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            },
                                            selectedContentColor = when (tab.id) {
                                                8 -> ExclusiveGoldMid
                                                6 -> Color(0xFFFF9800)
                                                else -> if (hasDarkProfileTheme) Color.White else MaterialTheme.colorScheme.primary
                                            },
                                            unselectedContentColor = if (tab.id == 8) ExclusiveGoldMid.copy(alpha = 0.55f) else profilePrimaryText.copy(alpha = 0.68f)
                                        )
                                    }
                                }
                            } else if (tabs.isNotEmpty()) {
                                TabRow(
                                    selectedTabIndex = selectedTabIndex.coerceIn(0, tabs.lastIndex),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .height(48.dp),
                                    containerColor = profileBgColor,
                                    contentColor = profilePrimaryText,
                                    indicator = { tabPositions ->
                                        if (tabPositions.isNotEmpty()) {
                                            val safeIndex = selectedTabIndex.coerceIn(0, tabPositions.lastIndex)
                                            TabRowDefaults.SecondaryIndicator(
                                                Modifier.tabIndicatorOffset(tabPositions[safeIndex]),
                                                color = if (hasDarkProfileTheme) Color.White else MaterialTheme.colorScheme.primary,
                                                height = 2.dp
                                            )
                                        }
                                    },
                                    divider = {
                                        HorizontalDivider(
                                            color = profilePrimaryText.copy(alpha = 0.12f),
                                            thickness = 0.5.dp
                                        )
                                    }
                                ) {
                                    tabs.forEachIndexed { index, tab ->
                                        val isSelected = selectedTabIndex == index
                                        Tab(
                                            selected = isSelected,
                                            onClick = {
                                                if (isSelected) {
                                                    onScrollToTop()
                                                } else {
                                                    selectedTabIndex = index
                                                }
                                            },
                                            modifier = Modifier.testTag("profile_tab_${tab.label.lowercase()}"),
                                            icon = {
                                                Icon(
                                                    tab.icon,
                                                    contentDescription = tab.label,
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            },
                                            selectedContentColor = if (tab.id == 6) Color(0xFFFF9800) else if (hasDarkProfileTheme) Color.White else MaterialTheme.colorScheme.primary,
                                            unselectedContentColor = profilePrimaryText.copy(alpha = 0.68f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Active Tab Grid Rows (inside the SAME continuous LazyColumn)
                    if (activeTabId == 0 || activeTabId == 1 || activeTabId == 3) {
                        item(key = "gallery_controls_$activeTabId", contentType = "gallery_controls") {
                            ProfileGalleryTools(
                                media = if (activeTabId == 0) galleryMedia else null,
                                sort = gallerySort,
                                columns = gridColumns,
                                onMedia = { galleryMedia = it },
                                onSort = { gallerySort = it },
                                onGrid = {
                                    gridColumns = nextGridSize(gridColumns)
                                    gridPrefs.edit().putInt(gridKey, gridColumns).apply()
                                }
                            )
                        }
                    }
                    when (activeTabId) {
                        0 -> profilePostsGridItems(
                            posts = gallery,
                            columns = gridColumns,
                            isCurrentUser = isCurrentUser,
                            viewerId = currentUserId,
                            onNavigateToPost = { postId, authorId ->
                                onNavigateToPostDetail(postId, authorId ?: targetProfileUid.ifEmpty { currentUserId })
                            },
                            onLockedExclusiveClick = { lockedPost ->
                                selectedExclusivePostToUnlock = lockedPost
                            },
                            onLongClickPost = { selectedPostForOptions = it },
                            isLoadingMore = isLoadingMore,
                            emptyIcon = Icons.Default.CameraAlt,
                            emptyTitle = if (galleryMedia == GalleryMedia.ALL) "No Posts Yet" else "No matching posts",
                            emptySubtitle = if (galleryMedia != GalleryMedia.ALL) "Try another filter or choose All posts." else if (isCurrentUser) "Share your first photo or reel to get started" else "This creator hasn't posted yet",
                            tabKeyPrefix = "posts"
                        )
                        1 -> profileReelsGridItems(
                            reels = gallery,
                            columns = gridColumns,
                            isCurrentUser = isCurrentUser,
                            viewerId = currentUserId,
                            onNavigateToReel = onNavigateToReel,
                            onLockedExclusiveClick = { lockedReel ->
                                selectedExclusivePostToUnlock = lockedReel
                            },
                            onLongClickPost = { selectedPostForOptions = it }
                        )
                        8 -> profileUnlockedExclusiveItems(
                            unlockedItems = unlockedItems,
                            onOpenUnlockedPost = { postId, creatorId ->
                                onNavigateToPostDetail(postId, creatorId)
                            },
                            onOpenUnlockedReel = { reelId ->
                                onNavigateToReel(reelId)
                            },
                            onOpenUnlockedStory = { purchase, resolvedMediaUrl ->
                                unlockedStoryToView = com.example.model.StoryUiModel(
                                    id = purchase.contentId,
                                    username = purchase.creatorUsername.ifBlank { "Creator" },
                                    avatarUrl = purchase.creatorAvatar,
                                    imageUrl = resolvedMediaUrl.ifBlank { purchase.blurredThumbnailUrl },
                                    textOverlay = purchase.teaserCaption,
                                    timeAgo = "Unlocked",
                                    userId = purchase.creatorId,
                                    timestamp = purchase.timestamp,
                                    isExclusiveContent = true,
                                    exclusivePrice = purchase.amount,
                                    teaserCaption = purchase.teaserCaption,
                                    blurredThumbnailUrl = purchase.blurredThumbnailUrl,
                                    hasVaultMedia = true
                                )
                            }
                        )
                        2 -> profilePostsGridItems(
                            posts = taggedPosts.filterNot { it.isTrialReel },
                            isCurrentUser = isCurrentUser,
                            viewerId = currentUserId,
                            onNavigateToPost = { postId, authorId ->
                                onNavigateToPostDetail(postId, authorId ?: targetProfileUid.ifEmpty { currentUserId })
                            },
                            onLockedExclusiveClick = { lockedPost ->
                                selectedExclusivePostToUnlock = lockedPost
                            },
                            onLongClickPost = {
                                selectedTaggedPostForOptions = it
                            },
                            isLoadingMore = false,
                            emptyIcon = Icons.Default.AlternateEmail,
                            emptyTitle = "No Mentions Yet",
                            emptySubtitle = if (isCurrentUser) "Photos and reels where you are mentioned will appear here" else "Photos and reels where this creator is mentioned appear here",
                            tabKeyPrefix = "mentions"
                        )
                        3 -> profilePostsGridItems(
                            posts = gallery,
                            columns = gridColumns,
                            isCurrentUser = isCurrentUser,
                            viewerId = currentUserId,
                            onNavigateToPost = { postId, authorId ->
                                onNavigateToPostDetail(postId, authorId ?: targetProfileUid.ifEmpty { currentUserId })
                            },
                            onLockedExclusiveClick = { lockedPost ->
                                selectedExclusivePostToUnlock = lockedPost
                            },
                            onLongClickPost = { selectedPostForOptions = it },
                            isLoadingMore = false,
                            emptyIcon = Icons.Default.Group,
                            emptyTitle = "No Collaborations",
                            emptySubtitle = "Posts shared with collaborators appear here",
                            tabKeyPrefix = "collabs"
                        )
                        4 -> profilePostsGridItems(
                            posts = likedPosts,
                            isCurrentUser = isCurrentUser,
                            viewerId = currentUserId,
                            onNavigateToPost = { postId, authorId ->
                                onNavigateToPostDetail(postId, authorId ?: targetProfileUid.ifEmpty { currentUserId })
                            },
                            onLockedExclusiveClick = { lockedPost ->
                                selectedExclusivePostToUnlock = lockedPost
                            },
                            onLongClickPost = { selectedPostForOptions = it },
                            isLoadingMore = false,
                            emptyIcon = Icons.Default.FavoriteBorder,
                            emptyTitle = "No Liked Posts",
                            emptySubtitle = "Posts you like will show up here",
                            tabKeyPrefix = "liked"
                        )
                        5 -> profilePostsGridItems(
                            posts = repostedPosts.filterNot { it.isTrialReel },
                            isCurrentUser = isCurrentUser,
                            viewerId = currentUserId,
                            onNavigateToPost = { postId, authorId ->
                                onNavigateToPostDetail(postId, authorId ?: targetProfileUid.ifEmpty { currentUserId })
                            },
                            onLockedExclusiveClick = { lockedPost ->
                                selectedExclusivePostToUnlock = lockedPost
                            },
                            onLongClickPost = { selectedPostForOptions = it },
                            isLoadingMore = false,
                            emptyIcon = Icons.Default.Repeat,
                            emptyTitle = "No Reposts",
                            emptySubtitle = "Reposted content will appear here",
                            tabKeyPrefix = "reposts"
                        )
                        6 -> profilePostsGridItems(
                            posts = reportedPosts,
                            isCurrentUser = isCurrentUser,
                            viewerId = currentUserId,
                            onNavigateToPost = { postId, authorId ->
                                onNavigateToPostDetail(postId, authorId ?: targetProfileUid.ifEmpty { currentUserId })
                            },
                            onLockedExclusiveClick = { lockedPost ->
                                selectedExclusivePostToUnlock = lockedPost
                            },
                            onLongClickPost = { selectedPostForOptions = it },
                            isLoadingMore = false,
                            emptyIcon = Icons.Default.ReportProblem,
                            emptyTitle = "No Reported Posts",
                            emptySubtitle = "Posts reported by community appear here",
                            tabKeyPrefix = "reported"
                        )
                        else -> profilePostsGridItems(
                            posts = trialPosts,
                            isCurrentUser = isCurrentUser,
                            viewerId = currentUserId,
                            onNavigateToPost = { postId, authorId ->
                                onNavigateToPostDetail(postId, authorId ?: targetProfileUid.ifEmpty { currentUserId })
                            },
                            onLockedExclusiveClick = { lockedPost ->
                                selectedExclusivePostToUnlock = lockedPost
                            },
                            onLongClickPost = { selectedPostForOptions = it },
                            isLoadingMore = false,
                            emptyIcon = Icons.Default.Science,
                            emptyTitle = "No Trial Reels",
                            emptySubtitle = "Trial reels in testing appear here",
                            tabKeyPrefix = "trials"
                        )
                    }
                    if (hasMorePosts && (activeTabId == 1 || (activeTabId == 0 && galleryMedia != GalleryMedia.ALL))) {
                        item(key = "gallery_more_$activeTabId") {
                            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                                TextButton(enabled = !isLoadingMore, onClick = { profileViewModel.loadMorePosts(targetProfileUid) }) {
                                    Text(if (isLoadingMore) "Loading…" else "Load more posts")
                                }
                            }
                        }
                    }
                }
            }
        }

        // Tagged/Mentioned Post Options Dialog ("Mentions Utha Sake")
        selectedTaggedPostForOptions?.let { post ->
            val isMyPost = post.userId == currentUserId

            AlertDialog(
                onDismissRequest = { selectedTaggedPostForOptions = null },
                title = { 
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AlternateEmail, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Mention Options", fontWeight = FontWeight.Bold)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ListItem(
                            headlineContent = { Text("View Post") },
                            leadingContent = { Icon(Icons.Default.Visibility, contentDescription = null) },
                            modifier = Modifier.clickable {
                                onNavigateToPostDetail(post.id, post.userId)
                                selectedTaggedPostForOptions = null
                            }
                        )
                        ListItem(
                            headlineContent = { Text("View Mentioned People") },
                            leadingContent = { Icon(Icons.Default.People, contentDescription = null) },
                            modifier = Modifier.clickable {
                                postForMentionDetails = post
                                selectedTaggedPostForOptions = null
                            }
                        )
                        if (isCurrentUser || !isMyPost) {
                            ListItem(
                                headlineContent = { Text("Remove My Mention", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold) },
                                supportingContent = { Text("Remove your tag from this content without deleting the post", fontSize = 11.sp) },
                                leadingContent = { Icon(Icons.Default.DeleteOutline, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                                modifier = Modifier.clickable {
                                    scope.launch {
                                        val deterministicId = "mention_post_${post.id}_${currentUserId}"
                                        val success = MentionRepository.removeMention(deterministicId, currentUserId)
                                        if (success) {
                                            Toast.makeText(context, "Mention removed successfully! ✅", Toast.LENGTH_SHORT).show()
                                        } else {
                                            // Fallback for reel contentType
                                            val reelId = "mention_reel_${post.id}_${currentUserId}"
                                            val successReel = MentionRepository.removeMention(reelId, currentUserId)
                                            if (successReel) {
                                                Toast.makeText(context, "Mention removed successfully! ✅", Toast.LENGTH_SHORT).show()
                                            } else {
                                                Toast.makeText(context, "Failed to remove mention", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                    selectedTaggedPostForOptions = null
                                }
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { selectedTaggedPostForOptions = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        postForMentionDetails?.let { mentionPost ->
            MentionDetailsBottomSheet(
                contentId = mentionPost.id,
                contentType = if (mentionPost.postUrl.endsWith(".mp4") || !com.example.utils.MediaResolver.isImage(mentionPost.postUrl)) "reel" else "post",
                onDismiss = { postForMentionDetails = null },
                onNavigateToProfile = { uid ->
                    if (uid.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(uid.trim())}")
                }
            )
        }

        // Post Options Dialog (Pin, Insights, Archive, Delete)
        selectedPostForOptions?.let { post ->
            AlertDialog(
                onDismissRequest = { selectedPostForOptions = null },
                title = { Text("Post Options", fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        ListItem(
                            headlineContent = { Text(if (post.isPinned) "Unpin from profile" else "Pin to your profile") },
                            leadingContent = { Icon(Icons.Default.PushPin, contentDescription = null) },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    val (_, msg) = FlagshipFeaturesRepository.togglePinPost(currentUserId, post.id)
                                    Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                    profileViewModel.loadProfile(profileUserId)
                                }
                                selectedPostForOptions = null
                            }
                        )
                        ListItem(
                            headlineContent = { Text("View Insights") },
                            leadingContent = { Icon(Icons.Default.BarChart, contentDescription = null) },
                            modifier = Modifier.clickable {
                                postForInsights = post
                                selectedPostForOptions = null
                            }
                        )
                        ListItem(
                            headlineContent = { Text("Archive") },
                            leadingContent = { Icon(Icons.Default.Archive, contentDescription = null) },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    FlagshipFeaturesRepository.setPostArchive(post.id, true)
                                    profileViewModel.loadProfile(profileUserId)
                                }
                                selectedPostForOptions = null
                            }
                        )
                        ListItem(
                            headlineContent = { Text("Move to Recently Deleted", color = MaterialTheme.colorScheme.error) },
                            leadingContent = { Icon(Icons.Default.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                            modifier = Modifier.clickable {
                                scope.launch {
                                    FlagshipFeaturesRepository.softDeletePost(post.id)
                                    profileViewModel.loadProfile(profileUserId)
                                }
                                selectedPostForOptions = null
                            }
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { selectedPostForOptions = null }) {
                        Text("Cancel")
                    }
                }
            )
        }

        if (postForInsights != null) {
            ContentInsightsBottomSheet(
                post = postForInsights,
                onDismiss = { postForInsights = null }
            )
        }

        if (showShareSheet) {
            profileUser?.let { pUser ->
                val sharePayload = com.example.model.SharePayload.fromUser(pUser)
                ModernShareBottomSheet(
                    payload = sharePayload,
                    onDismiss = { showShareSheet = false },
                    onAddToStory = { payload ->
                        sharedPayloadForStory = payload
                        showShareSheet = false
                    }
                )
            }
        }

        if (showZoomableProfilePhoto) {
        ZoomableProfilePhotoDialog(
            avatarUrl = profileUser?.avatarUrl.orEmpty(),
            username = profileUser?.username?.ifBlank { profileUser?.displayName.orEmpty() }.orEmpty(),
            onDismiss = { showZoomableProfilePhoto = false }
        )
    }

    if (showProfileStoryViewer && profileUserStories.isNotEmpty()) {
            StoryPlayerOverlay(
                stories = profileUserStories,
                initialIndex = 0,
                onDismiss = {
                    showProfileStoryViewer = false
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY)
                },
                onAddStoryClick = {
                    showProfileStoryViewer = false
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY)
                    showStoryCreator = true
                },
                onProfileClick = { uid ->
                    showProfileStoryViewer = false
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY)
                    if (uid != targetProfileUid) {
                        onNavigate("profile/$uid")
                    }
                },
                onNavigateToReel = { reelId ->
                    showProfileStoryViewer = false
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY)
                    onNavigateToReel(reelId)
                }
            )
        }

        unlockedStoryToView?.let { unlockedStory ->
            StoryPlayerOverlay(
                stories = listOf(unlockedStory),
                initialIndex = 0,
                onDismiss = {
                    unlockedStoryToView = null
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY)
                },
                onAddStoryClick = {
                    unlockedStoryToView = null
                    showStoryCreator = true
                },
                onProfileClick = { uid ->
                    unlockedStoryToView = null
                    if (uid.isNotBlank() && uid != targetProfileUid) {
                        onNavigate("profile/$uid")
                    }
                },
                onNavigateToReel = { reelId ->
                    unlockedStoryToView = null
                    onNavigateToReel(reelId)
                }
            )
        }

        val lockedPostForSheet = selectedExclusivePostToUnlock
        if (lockedPostForSheet != null) {
            val isReelType = lockedPostForSheet.mediaType.equals("video", ignoreCase = true) ||
                lockedPostForSheet.mediaType.equals("reel", ignoreCase = true)
            val sheetPreviewUrl = lockedPostForSheet.blurredThumbnailUrl
                .ifBlank { lockedPostForSheet.thumbnailUrl.orEmpty() }
                .ifBlank { com.example.utils.MediaResolver.resolveVideoPosterUrl(lockedPostForSheet.postUrl, lockedPostForSheet.thumbnailUrl) }
                .ifBlank { lockedPostForSheet.postUrl }
            val sheetPrice = if (lockedPostForSheet.postUnlockPrice > 0.0) lockedPostForSheet.postUnlockPrice else lockedPostForSheet.premiumPrice
            ExclusiveUnlockBottomSheet(
                contentId = lockedPostForSheet.id,
                contentType = if (isReelType) "REEL" else "POST",
                creatorId = lockedPostForSheet.userId,
                creatorUsername = profileUser?.username?.takeIf { it.isNotBlank() } ?: lockedPostForSheet.username.orEmpty(),
                creatorAvatarUrl = profileUser?.avatarUrl?.takeIf { it.isNotBlank() } ?: lockedPostForSheet.userAvatarUrl.orEmpty(),
                title = lockedPostForSheet.caption.take(60),
                teaserCaption = lockedPostForSheet.teaserCaption.ifBlank { lockedPostForSheet.caption },
                blurredThumbnailUrl = sheetPreviewUrl,
                priceInr = sheetPrice.coerceAtLeast(1.0),
                onDismiss = { selectedExclusivePostToUnlock = null },
                onUnlocked = {
                    selectedExclusivePostToUnlock = null
                    if (isReelType) {
                        onNavigateToReel(lockedPostForSheet.id)
                    } else {
                        onNavigateToPostDetail(lockedPostForSheet.id, lockedPostForSheet.userId)
                    }
                }
            )
        }

        if (showStoryCreator || sharedPayloadForStory != null) {
            val shared = sharedPayloadForStory
            StoryCreatorDialog(
                onDismiss = { 
                    showStoryCreator = false
                    sharedPayloadForStory = null
                },
                initialText = shared?.let { "Check out @${it.ownerUsername}'s profile!" } ?: "",
                mentionedUserId = shared?.ownerUid,
                mentionedUsername = shared?.ownerUsername,
                initialMediaUri = shared?.thumbnailUrl?.takeIf { it.isNotEmpty() }?.let { android.net.Uri.parse(it) }
            )
        }

        val activeHighlight = selectedHighlight
        if (showHighlightViewer && activeHighlight != null) {
            HighlightViewerDialog(
                highlight = activeHighlight,
                onDismiss = {
                    showHighlightViewer = false
                    selectedHighlight = null
                },
                onNavigateToReel = { reelId ->
                    if (reelId.isNotBlank()) onNavigateToReel(reelId)
                }
            )
        }

        val subscribeCreator = profileUser
        if (showSubscribeDialog && subscribeCreator != null) {
            val creator = subscribeCreator
            val plan = creatorPlan ?: com.example.model.CreatorSubscriptionPlan(creatorUid = creator.id)
            var isProcessingSub by remember { mutableStateOf(false) }

            AlertDialog(
                onDismissRequest = { if (!isProcessingSub) showSubscribeDialog = false },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.Loyalty, contentDescription = null, tint = Color(0xFF7B1FA2), modifier = Modifier.size(24.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Subscribe to @${creator.username}", fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = plan.name,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            color = Color(0xFF7B1FA2)
                        )
                        Text(
                            text = "₹${plan.price.toInt()}/month",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 22.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = plan.description,
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                        HorizontalDivider()
                        Text("Subscriber Exclusive Benefits:", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                        plan.benefits.forEach { benefit ->
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF2E7D32), modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(benefit, fontSize = 12.sp)
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(
                        onClick = {
                            scope.launch {
                                isProcessingSub = true
                                try {
                                    Toast.makeText(context, "Opening UPI Payment Gateway for Admin-verified Subscription...", Toast.LENGTH_SHORT).show()
                                    val intent = android.content.Intent(context, com.example.ui.SubscriptionActivity::class.java).apply {
                                        putExtra("creatorId", creator.id)
                                        putExtra("creatorName", creator.username.ifEmpty { "Creator" })
                                        putExtra("amount", String.format(java.util.Locale.US, "%.2f", plan.price))
                                        putExtra("purpose", "CREATOR_EXCLUSIVE")
                                    }
                                    context.startActivity(intent)
                                    showSubscribeDialog = false
                                } catch (e: kotlinx.coroutines.CancellationException) {
                                    throw e
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Subscription failed: ${e.localizedMessage ?: "Unable to open UPI checkout"}", Toast.LENGTH_SHORT).show()
                                } finally {
                                    isProcessingSub = false
                                }
                            }
                        },
                        enabled = !isProcessingSub,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF7B1FA2))
                    ) {
                        Text(if (isProcessingSub) "Processing..." else "Subscribe Now (₹${plan.price.toInt()})")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showSubscribeDialog = false }) {
                        Text("Cancel")
                    }
                }
            )
        }
    }
}

private fun LazyListScope.profileEmptyTabState(
    key: String,
    icon: ImageVector,
    title: String,
    subtitle: String
) {
    item(key = key, contentType = "profile_empty_state") {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 48.dp, horizontal = 24.dp),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = title,
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                    textAlign = TextAlign.Center
                )
            }
        }
    }
}

private fun LazyListScope.profilePostsGridItems(
    posts: List<FirebasePost>,
    columns: Int = 3,
    isCurrentUser: Boolean,
    viewerId: String,
    onNavigateToPost: (postId: String, userId: String?) -> Unit,
    onLockedExclusiveClick: (FirebasePost) -> Unit,
    onLongClickPost: (FirebasePost) -> Unit,
    isLoadingMore: Boolean = false,
    emptyIcon: ImageVector,
    emptyTitle: String,
    emptySubtitle: String,
    tabKeyPrefix: String = "posts"
) {
    val distinctPosts = posts.distinctBy { it.id }
    if (distinctPosts.isEmpty()) {
        profileEmptyTabState(
            key = "${tabKeyPrefix}_empty",
            icon = emptyIcon,
            title = emptyTitle,
            subtitle = emptySubtitle
        )
        return
    }
    val rows = distinctPosts.chunked(columns)
    itemsIndexed(
        items = rows,
        key = { rowIdx, rowPosts -> "${tabKeyPrefix}_row_${rowIdx}_${rowPosts.firstOrNull()?.id ?: ""}" },
        contentType = { _, _ -> "profile_post_row" }
    ) { _, rowPosts ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 1.5.dp),
            horizontalArrangement = Arrangement.spacedBy(1.5.dp)
        ) {
            rowPosts.forEach { post ->
                Box(modifier = Modifier.weight(1f)) {
                    ProfilePostTileCard(
                        post = post,
                        isCurrentUser = isCurrentUser,
                        viewerId = viewerId,
                        onNavigateToPost = onNavigateToPost,
                        onLockedExclusiveClick = onLockedExclusiveClick,
                        onLongClickPost = onLongClickPost
                    )
                }
            }
            repeat(columns - rowPosts.size) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
    if (isLoadingMore) {
        item(key = "${tabKeyPrefix}_more_skel", contentType = "profile_skel_row") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 1.5.dp),
                horizontalArrangement = Arrangement.spacedBy(1.5.dp)
            ) {
                repeat(columns) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .aspectRatio(1f)
                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProfilePostTileCard(
    post: FirebasePost,
    isCurrentUser: Boolean,
    viewerId: String = RepositoryManager.getCurrentUserId(),
    onNavigateToPost: (postId: String, userId: String?) -> Unit,
    onLockedExclusiveClick: (FirebasePost) -> Unit = { onNavigateToPost(it.id, it.userId) },
    onLongClickPost: (FirebasePost) -> Unit
) {
    val unlockedKeys by EntitlementRepository.unlockedKeysFlow.collectAsStateWithLifecycle()
                val effectivePostUnlockPrice = if (post.postUnlockPrice > 0.0) post.postUnlockPrice else if (post.isPaidPost || post.isExclusive) post.premiumPrice else 0.0
                val isExclusiveItem = (post.isExclusive || post.isPaidPost || post.hasVaultMedia) && (effectivePostUnlockPrice > 0.0 || post.hasVaultMedia)
                val isOwner = isCurrentUser || (viewerId.isNotBlank() && post.userId == viewerId)
                var isUnlockedRemote by remember(post.id, viewerId, unlockedKeys, isOwner) {
                    mutableStateOf(
                        !isExclusiveItem || isOwner || unlockedKeys.contains("${viewerId}_${post.id}")
                    )
                }
                val isImage = when {
                    post.mediaType.equals("video", ignoreCase = true) || post.mediaType.equals("reel", ignoreCase = true) -> false
                    post.mediaType.equals("image", ignoreCase = true) || post.postUrls.size > 1 -> true
                    else -> com.example.utils.MediaResolver.isImage(post.postUrl ?: "")
                }
                var vaultThumbUrl by remember(post.id) {
                    mutableStateOf(ExclusiveContentRepository.getCachedVaultMedia(post.id)?.let {
                        if (isImage) it.mediaUrl.ifBlank { it.thumbnailUrl } else it.thumbnailUrl.ifBlank { it.mediaUrl }
                    } ?: "")
                }

                LaunchedEffect(post.id, viewerId, isExclusiveItem, isOwner, unlockedKeys) {
                    if (isExclusiveItem) {
                        try {
                            val unlocked = isOwner ||
                                unlockedKeys.contains("${viewerId}_${post.id}") ||
                                EntitlementRepository.verifyAccessAuthoritative(
                                    userId = viewerId,
                                    creatorId = post.userId,
                                    contentId = post.id,
                                    isExclusive = true,
                                    isPaidPost = true
                                )
                            isUnlockedRemote = unlocked
                            if (unlocked && (post.hasVaultMedia || post.postUrl.isBlank()) && vaultThumbUrl.isBlank()) {
                                val vault = ExclusiveContentRepository.resolveUnlockedMedia(post.id)
                                if (vault != null) {
                                    vaultThumbUrl = if (isImage) vault.mediaUrl.ifBlank { vault.thumbnailUrl } else vault.thumbnailUrl.ifBlank { vault.mediaUrl }
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }

                val isLockedTile = isExclusiveItem && !isOwner && !isUnlockedRemote
                val isVideo = !isImage
                val isCarousel = post.postUrls.size > 1
                val fallbackLockedUrl = post.blurredThumbnailUrl
                    .ifBlank { post.thumbnailUrl.orEmpty() }
                    .ifBlank { post.posterId }
                    .ifBlank { com.example.utils.MediaResolver.resolveVideoPosterUrl(post.postUrl, post.thumbnailUrl) }
                    .ifBlank { post.postUrl.ifEmpty { post.postUrls.firstOrNull().orEmpty() } }
                val effectivePostMediaUrl = post.postUrl
                    .ifEmpty { post.postUrls.firstOrNull().orEmpty() }
                    .ifEmpty { post.mediaId }
                val explicitPoster = (post.thumbnailUrl ?: "").ifBlank { post.posterId }
                val rawMediaUrl = when {
                    isLockedTile -> fallbackLockedUrl
                    isExclusiveItem && vaultThumbUrl.isNotBlank() -> {
                        if (isVideo) {
                            com.example.utils.MediaResolver.resolveVideoPosterUrl(vaultThumbUrl, vaultThumbUrl).ifBlank { vaultThumbUrl }
                        } else {
                            vaultThumbUrl
                        }
                    }
                    isVideo -> {
                        com.example.utils.MediaResolver.resolveVideoPosterUrl(effectivePostMediaUrl, explicitPoster)
                            .ifBlank { explicitPoster }
                    }
                    else -> {
                        explicitPoster.takeIf { it.isNotEmpty() } ?: effectivePostMediaUrl
                    }
                }
                val tileContext = LocalContext.current
                var extractedLocalPoster by remember(post.id, effectivePostMediaUrl) { mutableStateOf<String?>(null) }
                var tileLoadFailed by remember(post.id, rawMediaUrl) { mutableStateOf(false) }
                var tileRetryNonce by remember(post.id) { mutableIntStateOf(0) }

                LaunchedEffect(post.id, isVideo, rawMediaUrl, tileLoadFailed, tileRetryNonce) {
                    if (isVideo && !isLockedTile && (rawMediaUrl.isBlank() || tileLoadFailed) && effectivePostMediaUrl.isNotBlank()) {
                        val extracted = com.example.utils.ExoPlayerUtils.getOrExtractRemoteVideoPoster(
                            context = tileContext,
                            rawVideoUrl = effectivePostMediaUrl
                        )
                        if (!extracted.isNullOrBlank()) {
                            extractedLocalPoster = extracted
                            tileLoadFailed = false
                        }
                    }
                }

                val activeSourceUrl = extractedLocalPoster ?: rawMediaUrl
                val candidateUrls = remember(activeSourceUrl, isImage, isLockedTile) {
                    if (activeSourceUrl.isBlank()) {
                        emptyList()
                    } else if (activeSourceUrl.startsWith("file://") || activeSourceUrl.startsWith("content://")) {
                        listOf(activeSourceUrl)
                    } else {
                        val primary = if (isVideo) {
                            com.example.utils.MediaResolver.resolveVideoPosterUrl(activeSourceUrl, activeSourceUrl)
                        } else {
                            com.example.utils.MediaResolver.resolveImageUrl(activeSourceUrl)
                        }.ifBlank { activeSourceUrl }
                        com.example.utils.MediaResolver.getFallbackImageUrls(primary).ifEmpty { listOf(primary) }
                    }
                }
                var fallbackIdx by remember(activeSourceUrl, tileRetryNonce) { mutableIntStateOf(0) }
                val mediaUrl = candidateUrls.getOrElse(fallbackIdx) { activeSourceUrl }

                Box(
                    modifier = Modifier
                        .aspectRatio(1f)
                        .background(ProfileTilePlaceholderBrush)
                        .bounceClick(pressedScale = 0.96f, enableHaptics = false)
                        .combinedClickable(
                            onClick = {
                                if (isLockedTile) {
                                    onLockedExclusiveClick(post)
                                } else {
                                    onNavigateToPost(post.id, post.userId)
                                }
                            },
                            onLongClick = {
                                if (isCurrentUser) {
                                    onLongClickPost(post)
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (mediaUrl.isBlank()) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(
                                    androidx.compose.ui.graphics.Brush.linearGradient(
                                        listOf(Color(0xFF1F2235), Color(0xFF131522))
                                    )
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    imageVector = if (isVideo) Icons.Default.PlayCircleOutline else Icons.Default.Photo,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.5f),
                                    modifier = Modifier.size(28.dp)
                                )
                                if (!isLockedTile && effectivePostMediaUrl.isNotBlank()) {
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Surface(
                                        color = Color.White.copy(alpha = 0.14f),
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.clickable {
                                            tileLoadFailed = false
                                            tileRetryNonce++
                                        }
                                    ) {
                                        Text(
                                            text = "Retry",
                                            color = Color.White.copy(alpha = 0.85f),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.Medium,
                                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                        )
                                    }
                                }
                            }
                        }
                    } else {
                        val tileRequest = remember(mediaUrl, tileRetryNonce) {
                            com.example.utils.ExoPlayerUtils.buildFastPosterRequest(
                                context = tileContext,
                                url = mediaUrl,
                                widthPx = 480,
                                heightPx = 480,
                                onError = {
                                    if (fallbackIdx + 1 < candidateUrls.size) {
                                        fallbackIdx++
                                    } else {
                                        tileLoadFailed = true
                                    }
                                }
                            )
                        }
                        val tileColorFilter = com.example.filters.rememberComposeFilterColorFilter(
                            filterId = post.filterId,
                            intensity = post.filterIntensity,
                            isFilterBaked = post.isFilterBaked
                        )
                        SubcomposeAsyncImage(
                            model = tileRequest,
                            contentDescription = if (isLockedTile) "Locked Exclusive Post" else "Post Thumbnail",
                            colorFilter = tileColorFilter,
                            modifier = Modifier
                                .fillMaxSize()
                                .then(if (isLockedTile) Modifier.graphicsLayer { alpha = 0.32f } else Modifier),
                            contentScale = ContentScale.Crop,
                            loading = {
                                com.example.ui.effects.RainbowDustPlaceholder(
                                    modifier = Modifier.fillMaxSize(),
                                    shape = RoundedCornerShape(0.dp),
                                    speckCount = 420,
                                    seedOffset = post.id.hashCode() and 0x3FF
                                )
                            },
                            error = {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            androidx.compose.ui.graphics.Brush.linearGradient(
                                                listOf(Color(0xFF1F2235), Color(0xFF131522))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(
                                            imageVector = if (isVideo) Icons.Default.PlayCircleOutline else Icons.Default.Photo,
                                            contentDescription = null,
                                            tint = Color.White.copy(alpha = 0.5f),
                                            modifier = Modifier.size(28.dp)
                                        )
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Surface(
                                            color = Color.White.copy(alpha = 0.14f),
                                            shape = RoundedCornerShape(10.dp),
                                            modifier = Modifier.clickable {
                                                fallbackIdx = 0
                                                tileLoadFailed = false
                                                tileRetryNonce++
                                            }
                                        ) {
                                            Text(
                                                text = "Retry",
                                                color = Color.White.copy(alpha = 0.85f),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Medium,
                                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        )
                        com.example.filters.FilterEffectOverlay(
                            filterId = post.filterId,
                            intensity = post.filterIntensity,
                            isVideo = isVideo,
                            isFilterBaked = post.isFilterBaked
                        )
                    }

                    if (isLockedTile) {
                        val gridTransition = rememberInfiniteTransition(label = "grid_lock_3d_${post.id}")
                        val gridTiltY by gridTransition.animateFloat(
                            initialValue = -14f,
                            targetValue = 14f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(2600, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "grid_tilt_y"
                        )
                        val gridFloatY by gridTransition.animateFloat(
                            initialValue = -2.5f,
                            targetValue = 2.5f,
                            animationSpec = infiniteRepeatable(
                                animation = tween(1900, easing = androidx.compose.animation.core.FastOutSlowInEasing),
                                repeatMode = RepeatMode.Reverse
                            ),
                            label = "grid_float_y"
                        )
                        Box(
                            modifier = Modifier.fillMaxSize(),
                            contentAlignment = Alignment.Center
                        ) {
                            com.example.ui.effects.TelegramSpoilerParticlesOverlay(
                                modifier = Modifier.fillMaxSize(),
                                fadeAlpha = 1f,
                                paletteMode = com.example.ui.effects.SPOILER_PALETTE
                            )
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .offset(y = gridFloatY.dp)
                                        .then(
                                            Modifier.graphicsLayer {
                                                rotationY = gridTiltY
                                                cameraDistance = 10f * density
                                            }
                                        )
                                        .clip(CircleShape)
                                        .background(
                                            androidx.compose.ui.graphics.Brush.linearGradient(
                                                colors = listOf(Color(0xFF2B2210), Color(0xFF14131D), Color(0xFF2F230C))
                                            )
                                        )
                                        .border(1.4.dp, ExclusiveGoldStart, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Locked",
                                        tint = ExclusiveGoldStart,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Black.copy(alpha = 0.72f),
                                    border = BorderStroke(0.8.dp, ExclusiveGoldStart.copy(alpha = 0.75f))
                                ) {
                                    Text(
                                        text = "₹${effectivePostUnlockPrice.toInt()} में unlock करो",
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp)
                                    )
                                }
                            }
                        }
                    } else if (isExclusiveItem) {
                        ExclusiveGridLockBadge(
                            priceInr = effectivePostUnlockPrice,
                            isOwner = isOwner,
                            isUnlocked = true,
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(5.dp)
                        )
                    }

                    if (post.isPinned) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .size(22.dp)
                                .background(Color.Black.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.PushPin,
                                contentDescription = "Pinned",
                                tint = Color.White,
                                modifier = Modifier.size(13.dp)
                            )
                        }
                    }

                    if (isVideo) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "Video",
                            tint = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(20.dp)
                        )
                    } else if (isCarousel) {
                        Icon(
                            Icons.Default.Collections,
                            contentDescription = "Carousel",
                            tint = Color.White,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(4.dp)
                                .size(18.dp)
                        )
                    }
                }
}

private fun LazyListScope.profileReelsGridItems(
    reels: List<FirebasePost>,
    columns: Int = 3,
    isCurrentUser: Boolean,
    viewerId: String,
    onNavigateToReel: (String) -> Unit,
    onLockedExclusiveClick: (FirebasePost) -> Unit,
    onLongClickPost: (FirebasePost) -> Unit
) {
    val distinctReels = reels.distinctBy { it.id }
    if (distinctReels.isEmpty()) {
        profileEmptyTabState(
            key = "reels_empty",
            icon = Icons.Default.Movie,
            title = "No Reels Yet",
            subtitle = if (isCurrentUser) "Create and share your first reel with the community" else "This creator hasn't posted any reels yet"
        )
        return
    }
    val rows = distinctReels.chunked(columns)
    itemsIndexed(
        items = rows,
        key = { rowIdx, rowReels -> "reels_row_${rowIdx}_${rowReels.firstOrNull()?.id ?: ""}" },
        contentType = { _, _ -> "profile_reel_row" }
    ) { _, rowReels ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 1.5.dp),
            horizontalArrangement = Arrangement.spacedBy(1.5.dp)
        ) {
            rowReels.forEach { reel ->
                Box(modifier = Modifier.weight(1f)) {
                    ProfileReelTileCard(
                        reel = reel,
                        isCurrentUser = isCurrentUser,
                        viewerId = viewerId,
                        onNavigateToReel = onNavigateToReel,
                        onLockedExclusiveClick = onLockedExclusiveClick,
                        onLongClickPost = onLongClickPost
                    )
                }
            }
            repeat(columns - rowReels.size) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun ProfileReelTileCard(
    reel: FirebasePost,
    isCurrentUser: Boolean,
    viewerId: String = RepositoryManager.getCurrentUserId(),
    onNavigateToReel: (String) -> Unit,
    onLockedExclusiveClick: (FirebasePost) -> Unit = { onNavigateToReel(it.id) },
    onLongClickPost: (FirebasePost) -> Unit
) {
    val unlockedKeys by EntitlementRepository.unlockedKeysFlow.collectAsStateWithLifecycle()
                val effectiveReelUnlockPrice = if (reel.postUnlockPrice > 0.0) reel.postUnlockPrice else if (reel.isPaidPost || reel.isExclusive) reel.premiumPrice else 0.0
                val isExclusiveReel = (reel.isExclusive || reel.isPaidPost || reel.hasVaultMedia) && (effectiveReelUnlockPrice > 0.0 || reel.hasVaultMedia)
                val isOwner = isCurrentUser || (viewerId.isNotBlank() && reel.userId == viewerId)
                var isUnlockedRemote by remember(reel.id, viewerId, unlockedKeys, isOwner) {
                    mutableStateOf(
                        !isExclusiveReel || isOwner || unlockedKeys.contains("${viewerId}_${reel.id}")
                    )
                }
                var vaultThumbUrl by remember(reel.id) {
                    mutableStateOf(ExclusiveContentRepository.getCachedVaultMedia(reel.id)?.let {
                        it.thumbnailUrl.ifBlank { it.mediaUrl }
                    } ?: "")
                }

                LaunchedEffect(reel.id, viewerId, isExclusiveReel, isOwner, unlockedKeys) {
                    if (isExclusiveReel) {
                        try {
                            val unlocked = isOwner ||
                                unlockedKeys.contains("${viewerId}_${reel.id}") ||
                                EntitlementRepository.verifyAccessAuthoritative(
                                    userId = viewerId,
                                    creatorId = reel.userId,
                                    contentId = reel.id,
                                    isExclusive = true,
                                    isPaidPost = true
                                )
                            isUnlockedRemote = unlocked
                            if (unlocked && (reel.hasVaultMedia || reel.postUrl.isBlank()) && vaultThumbUrl.isBlank()) {
                                val vault = ExclusiveContentRepository.resolveUnlockedMedia(reel.id)
                                if (vault != null) {
                                    vaultThumbUrl = vault.thumbnailUrl.ifBlank { vault.mediaUrl }
                                }
                            }
                        } catch (_: Exception) {}
                    }
                }

                val isLockedTile = isExclusiveReel && !isOwner && !isUnlockedRemote
                val fallbackLockedReelUrl = reel.blurredThumbnailUrl
                    .ifBlank { reel.thumbnailUrl.orEmpty() }
                    .ifBlank { com.example.utils.MediaResolver.resolveVideoPosterUrl(reel.postUrl, reel.thumbnailUrl) }
                    .ifBlank { reel.postUrl.ifEmpty { reel.postUrls.firstOrNull().orEmpty() } }
                    .ifBlank { reel.userAvatarUrl ?: reel.userProfilePic ?: "" }
                val rawMediaUrl = when {
                    isLockedTile -> fallbackLockedReelUrl
                    isExclusiveReel && vaultThumbUrl.isNotBlank() -> vaultThumbUrl
                    else -> reel.thumbnailUrl?.takeIf { it.isNotEmpty() }
                        ?: reel.postUrl.ifEmpty { reel.postUrls.firstOrNull() ?: fallbackLockedReelUrl }
                }
                val mediaUrl = com.example.utils.MediaResolver.resolveVideoPosterUrl(rawMediaUrl, reel.thumbnailUrl)
                    .ifBlank { com.example.utils.MediaResolver.resolveImageUrl(rawMediaUrl).ifBlank { rawMediaUrl } }
                val viewOrLikeCount = when {
                    reel.viewsCount > 0 -> formatCount(reel.viewsCount)
                    reel.likesCount > 0 -> formatCount(reel.likesCount)
                    else -> "0"
                }

                Box(
                    modifier = Modifier
                        .aspectRatio(0.72f) // Portrait reels aspect ratio
                        .background(ProfileTilePlaceholderBrush)
                        .clip(RoundedCornerShape(2.dp))
                        .combinedClickable(
                            onClick = {
                                if (isLockedTile) {
                                    onLockedExclusiveClick(reel)
                                } else {
                                    onNavigateToReel(reel.id)
                                }
                            },
                            onLongClick = {
                                if (isCurrentUser) {
                                    onLongClickPost(reel)
                                }
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    val reelContext = LocalContext.current
                    val reelTileRequest = remember(mediaUrl) {
                        com.example.utils.ExoPlayerUtils.buildFastPosterRequest(
                            context = reelContext,
                            url = mediaUrl,
                            widthPx = 360,
                            heightPx = 500
                        )
                    }
                    val reelTileColorFilter = com.example.filters.rememberComposeFilterColorFilter(
                        filterId = reel.filterId,
                        intensity = reel.filterIntensity,
                        isFilterBaked = reel.isFilterBaked
                    )
                    SubcomposeAsyncImage(
                        model = reelTileRequest,
                        contentDescription = if (isLockedTile) "Locked Exclusive Reel" else "Reel Thumbnail",
                        colorFilter = reelTileColorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .then(if (isLockedTile) Modifier.graphicsLayer { alpha = 0.32f } else Modifier),
                        contentScale = ContentScale.Crop,
                        loading = {
                            com.example.ui.effects.RainbowDustPlaceholder(
                                modifier = Modifier.fillMaxSize(),
                                shape = RoundedCornerShape(2.dp),
                                speckCount = 420,
                                seedOffset = (reel.id.hashCode() and 0x3FF) + 17
                            )
                        },
                        error = {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        androidx.compose.ui.graphics.Brush.linearGradient(
                                            listOf(Color(0xFF1F2235), Color(0xFF131522))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayCircleOutline,
                                    contentDescription = null,
                                    tint = Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.size(30.dp)
                                )
                            }
                        }
                    )
                    com.example.filters.FilterEffectOverlay(
                        filterId = reel.filterId,
                        intensity = reel.filterIntensity,
                        isVideo = true,
                        isFilterBaked = reel.isFilterBaked
                    )

                    if (isLockedTile) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.24f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                modifier = Modifier.padding(horizontal = 4.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(38.dp)
                                        .clip(CircleShape)
                                        .background(
                                            androidx.compose.ui.graphics.Brush.linearGradient(
                                                colors = listOf(Color(0xFF2B2210), Color(0xFF14131D), Color(0xFF2F230C))
                                            )
                                        )
                                        .border(1.4.dp, ExclusiveGoldStart, CircleShape),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.Lock,
                                        contentDescription = "Locked",
                                        tint = ExclusiveGoldStart,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.height(5.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color.Black.copy(alpha = 0.72f),
                                    border = BorderStroke(0.8.dp, ExclusiveGoldStart.copy(alpha = 0.75f))
                                ) {
                                    Text(
                                        text = "₹${effectiveReelUnlockPrice.toInt()} में unlock करो",
                                        color = Color.White,
                                        fontSize = 9.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.5.dp)
                                    )
                                }
                            }
                        }
                    } else if (isExclusiveReel) {
                        ExclusiveGridLockBadge(
                            priceInr = effectiveReelUnlockPrice,
                            isOwner = isOwner,
                            isUnlocked = true,
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(5.dp)
                        )
                    }

                    // Gradient overlay at bottom
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .fillMaxHeight(0.35f)
                            .align(Alignment.BottomCenter)
                            .background(ProfileReelScrimBrush)
                    )

                    // View / play count badge at bottom left
                    Row(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Default.PlayArrow,
                            contentDescription = "Plays",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                        Text(
                            text = viewOrLikeCount,
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    // Pinned icon at top start if pinned
                    if (reel.isPinned) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(6.dp)
                                .size(20.dp)
                                .background(Color.Black.copy(alpha = 0.65f), CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.PushPin,
                                contentDescription = "Pinned",
                                tint = Color.White,
                                modifier = Modifier.size(11.dp)
                            )
                        }
                    }
                }
}

/**
 * Viewer's personal "Unlocked" tab rows embedded directly inside the profile LazyColumn.
 */
private fun LazyListScope.profileUnlockedExclusiveItems(
    unlockedItems: List<ExclusivePurchaseRecord>,
    onOpenUnlockedPost: (postId: String, creatorId: String) -> Unit,
    onOpenUnlockedReel: (reelId: String) -> Unit,
    onOpenUnlockedStory: (ExclusivePurchaseRecord, String) -> Unit
) {
    if (unlockedItems.isEmpty()) {
        profileEmptyTabState(
            key = "unlocked_empty",
            icon = Icons.Default.LockOpen,
            title = "No Unlocked Content Yet",
            subtitle = "Exclusive Posts, Reels, and Stories you unlock are saved here permanently."
        )
        return
    }
    val rows = unlockedItems.chunked(2)
    itemsIndexed(
        items = rows,
        key = { rowIdx, row -> "unlocked_row_${rowIdx}_${row.firstOrNull()?.id ?: ""}" },
        contentType = { _, _ -> "profile_unlocked_row" }
    ) { _, row ->
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            row.forEach { purchase ->
                Box(modifier = Modifier.weight(1f)) {
                    ProfileUnlockedTileCard(
                        purchase = purchase,
                        onOpenUnlockedPost = onOpenUnlockedPost,
                        onOpenUnlockedReel = onOpenUnlockedReel,
                        onOpenUnlockedStory = onOpenUnlockedStory
                    )
                }
            }
            if (row.size == 1) {
                Spacer(modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun ProfileUnlockedTileCard(
    purchase: ExclusivePurchaseRecord,
    onOpenUnlockedPost: (postId: String, creatorId: String) -> Unit,
    onOpenUnlockedReel: (reelId: String) -> Unit,
    onOpenUnlockedStory: (ExclusivePurchaseRecord, String) -> Unit
) {
                var resolvedMediaUrl by remember(purchase.contentId) {
                    mutableStateOf(
                        ExclusiveContentRepository.getCachedVaultMedia(purchase.contentId)?.mediaUrl ?: ""
                    )
                }
                var resolvedThumbUrl by remember(purchase.contentId) {
                    mutableStateOf(
                        ExclusiveContentRepository.getCachedVaultMedia(purchase.contentId)?.let {
                            it.thumbnailUrl.ifBlank { it.mediaUrl }
                        } ?: ""
                    )
                }

                LaunchedEffect(purchase.contentId) {
                    val vault = ExclusiveContentRepository.resolveUnlockedMedia(purchase.contentId)
                    if (vault != null) {
                        resolvedMediaUrl = vault.mediaUrl
                        resolvedThumbUrl = vault.thumbnailUrl.ifBlank { vault.mediaUrl }
                    }
                }

                val displayThumb = resolvedThumbUrl.ifBlank { purchase.blurredThumbnailUrl }
                val typeUpper = purchase.contentType.uppercase()

                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF151520),
                    border = BorderStroke(1.dp, ExclusiveGoldMid.copy(alpha = 0.4f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(0.82f)
                        .clickable {
                            when (typeUpper) {
                                "REEL", "VIDEO" -> onOpenUnlockedReel(purchase.contentId)
                                "STORY" -> onOpenUnlockedStory(purchase, resolvedMediaUrl)
                                else -> onOpenUnlockedPost(purchase.contentId, purchase.creatorId)
                            }
                        }
                        .testTag("unlocked_item_${purchase.contentId}")
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        if (displayThumb.isNotBlank()) {
                            AsyncImage(
                                model = displayThumb,
                                contentDescription = purchase.title.ifBlank { "Unlocked exclusive item" },
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        // Bottom scrim
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .fillMaxHeight(0.55f)
                                .align(Alignment.BottomCenter)
                                .background(
                                    androidx.compose.ui.graphics.Brush.verticalGradient(
                                        listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                                    )
                                )
                        )

                        // Top-left type pill
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color.Black.copy(alpha = 0.68f),
                            border = BorderStroke(0.8.dp, ExclusiveGoldStart.copy(alpha = 0.6f)),
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .padding(8.dp)
                        ) {
                            Text(
                                text = when (typeUpper) {
                                    "REEL", "VIDEO" -> "REEL"
                                    "STORY" -> "STORY"
                                    else -> "POST"
                                },
                                color = ExclusiveGoldStart,
                                fontSize = 9.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                            )
                        }

                        // Top-right Unlocked check pill
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF064E3B).copy(alpha = 0.9f),
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(8.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Icon(Icons.Default.LockOpen, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(11.dp))
                                Text("₹${purchase.amount.toInt()}", color = Color(0xFF34D399), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }

                        // Bottom creator & teaser info
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .fillMaxWidth()
                                .padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                ChatUserAvatar(
                                    userId = purchase.creatorId.ifBlank { purchase.creatorUsername },
                                    avatarUrl = purchase.creatorAvatar,
                                    username = purchase.creatorUsername.ifBlank { "creator" },
                                    size = 20.dp,
                                    modifier = Modifier.border(1.dp, ExclusiveGoldStart, CircleShape)
                                )
                                Text(
                                    text = "@${purchase.creatorUsername.ifBlank { "creator" }}",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (purchase.teaserCaption.isNotBlank() || purchase.title.isNotBlank()) {
                                Text(
                                    text = purchase.teaserCaption.ifBlank { purchase.title },
                                    color = Color.White.copy(alpha = 0.8f),
                                    fontSize = 11.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
}

private fun formatCount(count: Int): String {
    return when {
        count >= 1_000_000 -> String.format("%.1fM", count / 1_000_000.0)
        count >= 1_000 -> String.format("%.1fK", count / 1_000.0)
        else -> count.toString()
    }
}

@Composable
private fun ProfileScreenStat(
    count: String,
    label: String,
    textColor: Color = MaterialTheme.colorScheme.onBackground,
    labelColor: Color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
    onClick: () -> Unit = {}
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .clip(RoundedCornerShape(8.dp))
            .clickable { onClick() }
            .padding(horizontal = 6.dp, vertical = 4.dp)
    ) {
        Text(
            text = count,
            fontWeight = FontWeight.Bold,
            color = textColor,
            fontSize = 16.sp
        )
        Text(
            text = label,
            color = labelColor,
            fontSize = 13.sp
        )
    }
}

private fun generateScannableProfileQrBitmap(content: String, sizePx: Int = 512): android.graphics.Bitmap? {
    return try {
        val hints = mapOf(
            com.google.zxing.EncodeHintType.MARGIN to 1
        )
        val matrix = com.google.zxing.qrcode.QRCodeWriter().encode(
            content,
            com.google.zxing.BarcodeFormat.QR_CODE,
            sizePx,
            sizePx,
            hints
        )
        val bmp = android.graphics.Bitmap.createBitmap(sizePx, sizePx, android.graphics.Bitmap.Config.ARGB_8888)
        for (x in 0 until sizePx) {
            for (y in 0 until sizePx) {
                bmp.setPixel(
                    x,
                    y,
                    if (matrix.get(x, y)) android.graphics.Color.rgb(220, 39, 67) else android.graphics.Color.WHITE
                )
            }
        }
        bmp
    } catch (_: Exception) {
        null
    }
}

internal fun extractQrProfileHandleOrId(rawPayload: String): String {
    val trimmed = rawPayload.trim()
    if (trimmed.isBlank()) return ""
    return when {
        trimmed.startsWith("socialindia://profile/", ignoreCase = true) ->
            trimmed.substringAfter("socialindia://profile/").substringBefore("?").substringBefore("/").trim()
        trimmed.contains("?u=", ignoreCase = true) ->
            trimmed.substringAfter("?u=").substringBefore("&").trim()
        trimmed.contains("/profile/", ignoreCase = true) ->
            trimmed.substringAfter("/profile/").substringBefore("?").substringBefore("/").trim()
        else -> trimmed.removePrefix("@").trim()
    }
}

private suspend fun resolveProfileIdFromQrPayload(rawPayload: String): String? {
    val token = extractQrProfileHandleOrId(rawPayload)
    if (token.isBlank()) return null
    return try {
        val db = com.example.model.RepositoryManager.firestore
        val directDoc = db.collection("users").document(token).get().await()
        if (directDoc.exists()) return directDoc.id
        val byUsername = db.collection("users")
            .whereEqualTo("username", token.lowercase())
            .limit(1)
            .get()
            .await()
            .documents
            .firstOrNull()
        byUsername?.id ?: token
    } catch (_: Exception) {
        token
    }
}

@Composable
private fun ProfileQrScannerDialog(
    onDismiss: () -> Unit,
    onQrDecoded: (String) -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var hasCameraPerm by remember {
        mutableStateOf(
            androidx.core.content.ContextCompat.checkSelfPermission(
                context,
                android.Manifest.permission.CAMERA
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        )
    }
    val permLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted -> hasCameraPerm = granted }

    LaunchedEffect(Unit) {
        if (!hasCameraPerm) {
            permLauncher.launch(android.Manifest.permission.CAMERA)
        }
    }

    var hasHandledScan by remember { mutableStateOf(false) }
    val galleryScannerLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        contract = androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null && !hasHandledScan) {
            try {
                val bounds = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    android.graphics.BitmapFactory.decodeStream(stream, null, bounds)
                }
                var sample = 1
                if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                    while ((bounds.outWidth / sample) > 1024 || (bounds.outHeight / sample) > 1024) {
                        sample *= 2
                    }
                }
                val decodeOpts = android.graphics.BitmapFactory.Options().apply {
                    inSampleSize = sample
                    inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888
                }
                context.contentResolver.openInputStream(uri)?.use { stream ->
                    val bmp = android.graphics.BitmapFactory.decodeStream(stream, null, decodeOpts)
                    if (bmp != null) {
                        val decodedText = try {
                            val pixels = IntArray(bmp.width * bmp.height)
                            bmp.getPixels(pixels, 0, bmp.width, 0, 0, bmp.width, bmp.height)
                            val source = com.google.zxing.RGBLuminanceSource(bmp.width, bmp.height, pixels)
                            val binary = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source))
                            com.google.zxing.MultiFormatReader().decode(binary).text
                        } finally {
                            bmp.recycle()
                        }
                        if (!decodedText.isNullOrBlank()) {
                            hasHandledScan = true
                            onQrDecoded(decodedText)
                            return@use
                        }
                    }
                    Toast.makeText(context, "No valid QR code found in image", Toast.LENGTH_SHORT).show()
                }
            } catch (_: Exception) {
                Toast.makeText(context, "Could not read QR from image", Toast.LENGTH_SHORT).show()
            }
        }
    }

    val analyzerExecutor = remember { java.util.concurrent.Executors.newSingleThreadExecutor() }
    DisposableEffect(Unit) {
        onDispose { analyzerExecutor.shutdownNow() }
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            if (hasCameraPerm) {
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        val previewView = androidx.camera.view.PreviewView(ctx)
                        val providerFuture = androidx.camera.lifecycle.ProcessCameraProvider.getInstance(ctx)
                        providerFuture.addListener({
                            try {
                                val provider = providerFuture.get()
                                val preview = androidx.camera.core.Preview.Builder().build().also {
                                    it.surfaceProvider = previewView.surfaceProvider
                                }
                                val reader = com.google.zxing.MultiFormatReader()
                                val analysis = androidx.camera.core.ImageAnalysis.Builder()
                                    .setBackpressureStrategy(androidx.camera.core.ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                    .build()
                                analysis.setAnalyzer(analyzerExecutor) { imageProxy ->
                                    if (hasHandledScan) {
                                        imageProxy.close()
                                        return@setAnalyzer
                                    }
                                    try {
                                        val plane = imageProxy.planes[0]
                                        val buffer = plane.buffer
                                        val bytes = ByteArray(buffer.remaining())
                                        buffer.get(bytes)
                                        val source = com.google.zxing.PlanarYUVLuminanceSource(
                                            bytes,
                                            imageProxy.width,
                                            imageProxy.height,
                                            0,
                                            0,
                                            imageProxy.width,
                                            imageProxy.height,
                                            false
                                        )
                                        val bitmap = com.google.zxing.BinaryBitmap(com.google.zxing.common.HybridBinarizer(source))
                                        val decoded = reader.decodeWithState(bitmap)
                                        val payload = decoded?.text
                                        if (!payload.isNullOrBlank() && !hasHandledScan) {
                                            hasHandledScan = true
                                            android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                onQrDecoded(payload)
                                            }
                                        }
                                    } catch (_: Exception) {
                                        // Frame did not contain a readable QR code
                                    } finally {
                                        reader.reset()
                                        imageProxy.close()
                                    }
                                }
                                provider.unbindAll()
                                provider.bindToLifecycle(
                                    lifecycleOwner,
                                    androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA,
                                    preview,
                                    analysis
                                )
                            } catch (_: Exception) {}
                        }, androidx.core.content.ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Icon(Icons.Default.QrCodeScanner, contentDescription = null, tint = Color.White, modifier = Modifier.size(56.dp))
                    Spacer(Modifier.height(12.dp))
                    Text("Camera permission required to scan QR codes", color = Color.White, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = { permLauncher.launch(android.Manifest.permission.CAMERA) }) {
                        Text("Allow Camera")
                    }
                }
            }

            // Viewfinder reticle
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(240.dp)
                    .border(2.5.dp, Color(0xFF25F4EE), RoundedCornerShape(22.dp))
            )

            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(16.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Scanner", tint = Color.White)
                }
                Text("Scan Profile QR", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(Modifier.size(40.dp))
            }

            // Bottom Gallery QR button
            Button(
                onClick = {
                    galleryScannerLauncher.launch(
                        androidx.activity.result.PickVisualMediaRequest(
                            androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia.ImageOnly
                        )
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = Color.White.copy(alpha = 0.16f)),
                shape = RoundedCornerShape(24.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp)
            ) {
                Icon(Icons.Default.PhotoLibrary, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("Scan from Gallery", color = Color.White, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ZoomableProfilePhotoDialog(
    avatarUrl: String,
    username: String,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val resolvedUrl = remember(avatarUrl) {
        if (avatarUrl.isNotBlank()) com.example.utils.MediaResolver.resolveImageUrl(avatarUrl) else ""
    }

    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.94f))
                .pointerInput(Unit) {
                    detectTapGestures(
                        onDoubleTap = {
                            if (scale > 1.2f) {
                                scale = 1f
                                offset = Offset.Zero
                            } else {
                                scale = 2.5f
                            }
                        },
                        onTap = {
                            if (scale <= 1.05f) onDismiss()
                        }
                    )
                }
                .pointerInput(Unit) {
                    detectTransformGestures { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 4f)
                        scale = nextScale
                        offset = if (nextScale > 1f) {
                            Offset(
                                x = (offset.x + pan.x).coerceIn(-600f * (nextScale - 1f), 600f * (nextScale - 1f)),
                                y = (offset.y + pan.y).coerceIn(-600f * (nextScale - 1f), 600f * (nextScale - 1f))
                            )
                        } else {
                            Offset.Zero
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(300.dp)
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
                    .clip(CircleShape)
                    .background(Color(0xFF1E1F24))
                    .border(2.dp, Color.White.copy(alpha = 0.25f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                if (resolvedUrl.isNotBlank()) {
                    AsyncImage(
                        model = resolvedUrl,
                        contentDescription = "$username profile photo",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Text(
                        text = username.take(1).uppercase().ifBlank { "U" },
                        color = Color.White,
                        fontSize = 96.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (username.isNotBlank()) "@$username" else "Profile photo",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.16f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            Text(
                text = "Pinch or double-tap to zoom • Drag to pan",
                color = Color.White.copy(alpha = 0.65f),
                fontSize = 12.sp,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 28.dp)
            )
        }
    }
}
