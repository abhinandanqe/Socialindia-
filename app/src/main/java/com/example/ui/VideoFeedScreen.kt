@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class, com.google.accompanist.permissions.ExperimentalPermissionsApi::class)
package com.example.ui
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.background
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.zIndex
import com.example.model.RepositoryManager
import com.example.ui.GlobalState

import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import kotlin.math.roundToInt
import androidx.compose.ui.text.withStyle

import androidx.compose.ui.draw.rotate
import android.widget.FrameLayout
import android.widget.Toast
import com.example.utils.bounceClick


import android.net.Uri
import android.view.ViewGroup


import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.ui.graphics.graphicsLayer
import kotlin.math.absoluteValue
import androidx.compose.ui.util.lerp
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.automirrored.filled.*

import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material3.*
import androidx.compose.runtime.*

import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Animatable
import androidx.compose.ui.draw.alpha
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.LinearEasing

import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.utils.bounceClick
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectDragGestures
import kotlin.math.roundToInt
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.tasks.await
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.example.model.CommentEntity
import com.example.model.User
import com.example.model.Video
import com.example.model.StoryUiModel
import com.example.viewmodel.VideoViewModel
import kotlinx.coroutines.launch

data class FloatingEmoji(val id: Long, val emoji: String, val xOffset: Float)

// Meme images for comments
val commentMemes = emptyList<String>()

val defaultCommunityStories = emptyList<StoryUiModel>()

@Composable
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.media3.common.util.UnstableApi::class)
fun VideoFeedScreen(
    viewModel: VideoViewModel = viewModel(),
    onNavigateToSearch: () -> Unit = {},
    onCameraClick: () -> Unit = {},
    onNavigateToWebView: (String) -> Unit = {},
    onNavigateToInbox: (String) -> Unit = {},
    onNavigateToProfile: (String) -> Unit = {},
    onNavigateToMusic: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onNavigateToMonetization: () -> Unit = {},
    onNavigateToTemplates: () -> Unit = {},
    onNavigateToHashtag: (String) -> Unit = {}
) {
    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val rawVideos by viewModel.videos.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val videos = remember(rawVideos, context) {
        com.example.utils.BlendAndPostOrderManager.applyReelsBlendFilter(context, rawVideos)
    }
    
    val feedType by viewModel.feedType.collectAsStateWithLifecycle()
    val lowMemoryFeed = remember(context) { com.example.utils.DevicePerformanceManager.isConstrained(context) }
    val savedReelPage = remember { GlobalState.getPagerPage("reels_feed") }
    val currentVideos by rememberUpdatedState(videos)
    val pagerState = rememberPagerState(
        initialPage = savedReelPage.coerceIn(0, (videos.size - 1).coerceAtLeast(0)),
        pageCount = { videos.size }
    )
    DisposableEffect(pagerState) {
        onDispose {
            GlobalState.savePagerPage("reels_feed", pagerState.currentPage)
        }
    }
    val globalUploadState by com.example.viewmodel.UploadViewModel.globalUploadState.collectAsStateWithLifecycle()
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val downloadProgress by com.example.utils.VideoDownloadWatermarkManager.downloadState.collectAsStateWithLifecycle()
    LaunchedEffect(downloadProgress.status) {
        if (downloadProgress.status == com.example.utils.VideoDownloadStatus.COMPLETED ||
            downloadProgress.status == com.example.utils.VideoDownloadStatus.FAILED
        ) {
            kotlinx.coroutines.delay(2400)
            com.example.utils.VideoDownloadWatermarkManager.resetState()
        }
    }

    LaunchedEffect(videos, GlobalState.targetVideoId.value) {
        val targetId = GlobalState.targetVideoId.value
        if (targetId != null && videos.isNotEmpty()) {
            val idx = videos.indexOfFirst { it.id == targetId }
            if (idx in videos.indices) {
                try {
                    pagerState.scrollToPage(idx)
                } catch (_: Exception) {}
            }
            GlobalState.targetVideoId.value = null
        }
    }

    LaunchedEffect(Unit) {
        GlobalState.homeFeedRefreshTrigger.collect { triggerTime ->
            if (triggerTime > 0L) {
                viewModel.refreshVideos(randomize = false)
                if (currentVideos.isNotEmpty()) {
                    try {
                        pagerState.scrollToPage(0)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    LaunchedEffect(Unit) {
        GlobalState.reelsRandomShuffleTrigger.collect { triggerTime ->
            if (triggerTime > 0L) {
                viewModel.shuffleFeedRandomly()
                if (currentVideos.isNotEmpty()) {
                    try {
                        pagerState.scrollToPage(0)
                    } catch (_: Exception) {}
                }
            }
        }
    }

    // Proactive next-2 Reels prefetch for instant zero-lag swipes across all devices
    LaunchedEffect(pagerState.currentPage, videos) {
        if (videos.isNotEmpty() && pagerState.currentPage in videos.indices) {
            val nextUrls = com.example.utils.feedNeighbors(videos, pagerState.currentPage, false)
                .filter { !it.isMediaAnImage && it.videoUrl.isNotBlank() }
                .take(2)
                .map { it.videoUrl }
            if (nextUrls.isNotEmpty()) {
                val maxPrefetch = com.example.utils.DevicePerformanceManager.maxPrefetchVideos(context)
                com.example.utils.VideoCacheManager.prefetchNextVideos(context, nextUrls, maxCount = maxPrefetch)
            }
        }
    }

    
    // Sub-Screen/Dialog states matching screenshots
    var selectedStoryGroup by remember { mutableStateOf<List<StoryUiModel>?>(null) }
    var selectedLiveStory by remember { mutableStateOf<StoryUiModel?>(null) }
    var selectedCreatorProfile by remember { mutableStateOf<User?>(null) }
    var activeChatUser by remember { mutableStateOf<com.example.model.User?>(null) }
    var selectedVideoForShare by remember { mutableStateOf<Video?>(null) }
    var selectedVideoForComments by remember { mutableStateOf<Video?>(null) }
    var commentSheetHeightFrac by remember { mutableFloatStateOf(0.62f) }
    var selectedVideoForLikes by remember { mutableStateOf<Video?>(null) }
    var selectedVideoForRepost by remember { mutableStateOf<Video?>(null) }
    var selectedMusicForVideos by remember { mutableStateOf<Video?>(null) }
    var selectedVideoForStoryEditor by remember { mutableStateOf<Video?>(null) }
    var activePageVideo by remember { mutableStateOf<Video?>(null) }
    var showSuggestedProfiles by remember { mutableStateOf(false) }
    var hasShownSuggestedProfiles by remember { mutableStateOf(false) }
    var isRealUser by remember { mutableStateOf(false) }
    var currentUserId by remember { mutableStateOf("") }
    
    var showUndoNotInterestedBar by remember { mutableStateOf(false) }
    var recentlyHiddenVideoId by remember { mutableStateOf<String?>(null) }
    var showUndoHideCreatorBar by remember { mutableStateOf(false) }
    var recentlyHiddenCreatorId by remember { mutableStateOf<String?>(null) }
    val isFullScreen by com.example.utils.ReelsPreferencesManager.isFullScreen.collectAsStateWithLifecycle()
    val autoScrollEnabled by com.example.utils.ReelsPreferencesManager.autoScrollEnabled.collectAsStateWithLifecycle()
    val userWantsEarnButton by com.example.utils.ReelsPreferencesManager.showEarnButton.collectAsStateWithLifecycle()
    // Auto-hide Top Header ("Reels / Friends" + top controls) when user scrolls past reel 0 or starts scrolling down (1:1 Instagram Reels behavior)
    val isTopHeaderVisible by remember {
        derivedStateOf {
            !isFullScreen && pagerState.currentPage == 0 && pagerState.currentPageOffsetFraction <= 0.05f
        }
    }
    val isEarnHiddenByScroll by remember {
        derivedStateOf {
            pagerState.currentPage > 0 || Math.abs(pagerState.currentPageOffsetFraction) > 0.05f
        }
    }
    val isEarnVisible = userWantsEarnButton && !isEarnHiddenByScroll

    // Request Reels AudioFocus and ensure sound is enabled on entry; release on exit
    DisposableEffect(Unit) {
        com.example.utils.GlobalMediaSessionManager.requestFocus(
            com.example.utils.MediaSource.REELS,
            context
        )
        com.example.utils.GlobalFeedAudioState.setSoundEnabled(true)
        onDispose {
            com.example.utils.GlobalMediaSessionManager.releaseFocus(
                com.example.utils.MediaSource.REELS
            )
        }
    }
    
    var currentUsername by remember { mutableStateOf("") }
    var userAvatar by remember { mutableStateOf("") }
    
    LaunchedEffect(Unit) {
        isRealUser = RepositoryManager.isRealUserLoggedIn()
        currentUserId = RepositoryManager.getCurrentUserId()
        try {
            val userDoc = RepositoryManager.firestore.collection("users").document(currentUserId).get().await()
            currentUsername = userDoc.getString("username") ?: ""
            userAvatar = userDoc.getString("avatar_url") ?: userDoc.getString("profilePicUrl") ?: ""
        } catch (e: Exception) {
            e.printStackTrace()
        }
    }

    // Scroll to shared / targeted video immediately when requested
    LaunchedEffect(com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay, videos) {
        val focusId = com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay
        if (focusId != null) {
            val index = videos.indexOfFirst { it.id == focusId }
            if (index in videos.indices) {
                viewModel.setFeedType(com.example.viewmodel.VideoViewModel.FeedType.FOR_YOU)
                try {
                    pagerState.scrollToPage(index)
                } catch (_: Exception) {}
                com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = null
            } else {
                viewModel.ensureVideoInFeed(focusId) { foundIdx ->
                    scope.launch {
                        if (foundIdx in videos.indices) {
                            try {
                                pagerState.scrollToPage(foundIdx)
                            } catch (_: Exception) {}
                        }
                        com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = null
                    }
                }
            }
        }
    }



    // Sync active page video
    LaunchedEffect(pagerState.currentPage) {
        GlobalState.savePagerPage("reels_feed", pagerState.currentPage)
        if (pagerState.currentPage == 3 && !hasShownSuggestedProfiles) {
            hasShownSuggestedProfiles = true
            showSuggestedProfiles = true
        }
    }
    LaunchedEffect(pagerState.currentPage, videos) {
        if (videos.isNotEmpty() && pagerState.currentPage < videos.size) {
            val nextVideo = videos[pagerState.currentPage]
            if (activePageVideo?.id != nextVideo.id) {
                activePageVideo = nextVideo
                if (nextVideo.id.isNotEmpty() && !nextVideo.id.startsWith("fallback")) {
                    launch(kotlinx.coroutines.Dispatchers.IO) {
                        com.example.model.RepositoryManager.postRepository.incrementViews(nextVideo.id)
                    }
                }
                val nextUrls = videos
                    .drop(pagerState.currentPage + 1)
                    .filter { !it.isMediaAnImage && it.videoUrl.isNotBlank() && (!it.isExclusiveContent && !it.isPaidPost) }
                    .take(2)
                    .map { it.videoUrl }
                if (nextUrls.isNotEmpty()) {
                    val maxPrefetch = com.example.utils.DevicePerformanceManager.maxPrefetchVideos(context)
                    com.example.utils.VideoCacheManager.prefetchNextVideos(context, nextUrls, maxCount = maxPrefetch)
                }
                
                if (pagerState.currentPage >= videos.size - 3) {
                    viewModel.loadMore()
                }
            }
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                if (videos.isEmpty()) {
                    viewModel.refreshVideos()
                }
            } else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                com.example.utils.VideoCacheManager.cancelPrefetches()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            com.example.utils.VideoCacheManager.cancelPrefetches()
        }
    }
    
    LaunchedEffect(globalUploadState) {
        if (globalUploadState is com.example.viewmodel.UploadState.Success || globalUploadState is com.example.viewmodel.UploadState.SuccessWithMessage) {
            viewModel.refreshVideos()
        }
    }

    val stories by viewModel.stories.collectAsStateWithLifecycle()
    var showCreateStoryDialog by remember { mutableStateOf(false) }
    val isBreakResting = reelBreakReminder(
        active = videos.isNotEmpty() &&
            selectedStoryGroup == null &&
            activeChatUser == null &&
            selectedVideoForComments == null &&
            selectedVideoForShare == null &&
            !showCreateStoryDialog
    )
    LaunchedEffect(isBreakResting) {
        if (isBreakResting) {
            com.example.utils.GlobalMediaSessionManager.pauseAllFeedPlayback()
        } else {
            com.example.utils.GlobalMediaSessionManager.requestFocus(
                com.example.utils.MediaSource.REELS,
                context
            )
        }
    }
    var storyTextOverlay by remember { mutableStateOf("") }
    var selectedMentionUserId by remember { mutableStateOf<String?>(null) }
    var selectedMentionUsername by remember { mutableStateOf<String?>(null) }
    var isStoryReback by remember { mutableStateOf(false) }

    // Pause Reels immediately whenever Story Creator, Reel-to-Story Editor, or Story Viewer opens
    LaunchedEffect(showCreateStoryDialog, selectedVideoForStoryEditor, selectedStoryGroup) {
        if (showCreateStoryDialog || selectedVideoForStoryEditor != null || selectedStoryGroup != null) {
            com.example.utils.GlobalMediaSessionManager.requestFocus(
                com.example.utils.MediaSource.STORY,
                context
            )
        } else {
            com.example.utils.GlobalMediaSessionManager.requestFocus(
                com.example.utils.MediaSource.REELS,
                context
            )
        }
    }

    val followingListState = remember(currentUserId) {
        if (currentUserId.isNotEmpty()) {
            RepositoryManager.socialRepository.getFollowing(currentUserId)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val followingIds = followingListState.value.map { it.id }.toSet()
    
    val combinedStories = remember(stories, followingIds, currentUserId) {
        val myReal = (stories as? List<StoryUiModel>)?.filter { it.userId == currentUserId } ?: emptyList()
        val followedReal = (stories as? List<StoryUiModel>)?.filter { it.userId != currentUserId && it.userId in followingIds } ?: emptyList()
        val othersReal = (stories as? List<StoryUiModel>)?.filter { it.userId != currentUserId && it.userId !in followingIds } ?: emptyList()
        
        myReal + followedReal + othersReal
    }

    LaunchedEffect(combinedStories, GlobalState.targetStoryId.value) {
        val targetId = GlobalState.targetStoryId.value
        if (targetId != null && combinedStories.isNotEmpty()) {
            val story = combinedStories.find { it.id == targetId }
            if (story != null) {
                if (story.isLive) {
                    selectedLiveStory = story
                } else {
                    val groupedStories = combinedStories.groupBy { it.userId ?: it.username }.values.map { it.toList() }
                    val storyGroup = groupedStories.find { group -> group.any { it.id == targetId } }
                    if (storyGroup != null) {
                        selectedStoryGroup = storyGroup
                    }
                }
            }
            GlobalState.targetStoryId.value = null
        }
    }

    if (isLoading && videos.isEmpty()) {
        InstagramShimmerLoading()
        return
    }

    if (!isLoading && videos.isEmpty()) {
        if (feedType == com.example.viewmodel.VideoViewModel.FeedType.COMMUNITY) {
            Box(modifier = Modifier.fillMaxSize()) {
                FriendsFeedEmptyState(
                    viewModel = viewModel,
                    onNavigateToSearch = onNavigateToSearch,
                    onCameraClick = onCameraClick
                )
                // Ensure top navigation is still visible
                Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                    TopNavigation(
                        viewModel = viewModel,
                        onSearchClick = onNavigateToSearch,
                        onCameraClick = onCameraClick,
                        onNavigate = onNavigateToInbox,
                        onMonetizationClick = onNavigateToMonetization
                    )
                }
            }
        } else {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0C1014)),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.padding(horizontal = 32.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(76.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFEE1D52).copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.VideoLibrary,
                            contentDescription = "No posts yet",
                            tint = Color(0xFFEE1D52),
                            modifier = Modifier.size(36.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(18.dp))
                    Text(
                        text = "No posts yet • Upload your first Reel",
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = "Share your real videos and moments with the Social India community.",
                        color = Color.Gray,
                        fontSize = 14.sp,
                        textAlign = TextAlign.Center
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Button(
                            onClick = {
                                com.example.utils.SoundManager.playClickSound()
                                onCameraClick()
                            },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Icon(Icons.Default.Add, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Upload Reel", color = Color.White, fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = {
                                com.example.utils.SoundManager.playClickSound()
                                viewModel.refreshVideos()
                            },
                            colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = Color.DarkGray),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Refresh", color = Color.White)
                        }
                    }
                }
            }
            // Ensure top navigation is still visible
            Column(modifier = Modifier.fillMaxWidth().statusBarsPadding()) {
                TopNavigation(
                    viewModel = viewModel,
                    onSearchClick = onNavigateToSearch,
                    onCameraClick = onCameraClick,
                    onNavigate = onNavigateToInbox,
                    onMonetizationClick = onNavigateToMonetization
                )
            }
        }
        return
    }

    val reelNoRippleIndication = remember {
        object : androidx.compose.foundation.IndicationNodeFactory {
            override fun create(interactionSource: androidx.compose.foundation.interaction.InteractionSource): androidx.compose.ui.node.DelegatableNode =
                object : androidx.compose.ui.Modifier.Node() {}
            override fun hashCode(): Int = -1
            override fun equals(other: Any?): Boolean = other === this
        }
    }

    CompositionLocalProvider(androidx.compose.foundation.LocalIndication provides reelNoRippleIndication) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0C1014))
            .statusBarsPadding()
    ) {
        if (globalUploadState is com.example.viewmodel.UploadState.Uploading) {
            LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth().height(4.dp),
                color = Color(0xFFEE1D52),
                trackColor = Color.Transparent
            )
        }
        val reelsPullRefreshState = androidx.compose.material3.pulltorefresh.rememberPullToRefreshState()
        androidx.compose.material3.pulltorefresh.PullToRefreshBox(
            isRefreshing = isRefreshing,
            state = reelsPullRefreshState,
            indicator = {
                com.example.ui.components.SocialIndiaBrandPullToRefreshIndicator(
                    state = reelsPullRefreshState,
                    isRefreshing = isRefreshing,
                    modifier = Modifier.align(Alignment.TopCenter)
                )
            },
            onRefresh = {
                viewModel.refreshVideos(randomize = true)
                scope.launch {
                    try { pagerState.scrollToPage(0) } catch (_: Exception) {}
                }
            },
            modifier = Modifier.fillMaxSize()
        ) {
            val showCommentsForPager = selectedVideoForComments != null
            HideBottomNavWhileActive(
                key = "video_feed_overlays",
                active = showCommentsForPager ||
                    selectedStoryGroup != null ||
                    selectedCreatorProfile != null ||
                    activeChatUser != null ||
                    showCreateStoryDialog ||
                    selectedVideoForStoryEditor != null ||
                    selectedMusicForVideos != null ||
                    selectedVideoForShare != null ||
                    selectedVideoForLikes != null ||
                    selectedVideoForRepost != null
            )
            val config = androidx.compose.ui.platform.LocalConfiguration.current
            val screenWidthDp = config.screenWidthDp.dp
            val screenHeightDp = config.screenHeightDp.dp
            val cardSpringSpec = androidx.compose.animation.core.spring<androidx.compose.ui.unit.Dp>(
                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                stiffness = androidx.compose.animation.core.Spring.StiffnessMediumLow
            )
            val pagerWidth by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (showCommentsForPager) 219.dp else screenWidthDp,
                animationSpec = cardSpringSpec,
                label = "pagerWidth"
            )
            val pagerHeight by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (showCommentsForPager) 291.dp else screenHeightDp,
                animationSpec = cardSpringSpec,
                label = "pagerHeight"
            )
            val pagerTopPad by androidx.compose.animation.core.animateDpAsState(
                targetValue = if (showCommentsForPager) 8.dp else 0.dp,
                animationSpec = cardSpringSpec,
                label = "pagerTopPad"
            )
            val pagerCornerState = androidx.compose.animation.core.animateDpAsState(
                targetValue = if (showCommentsForPager) 20.dp else 0.dp,
                animationSpec = cardSpringSpec,
                label = "pagerCorner"
            )
            val safePagerWidth = pagerWidth.coerceAtLeast(1.dp)
            val safePagerHeight = pagerHeight.coerceAtLeast(1.dp)
            val safePagerTopPad = pagerTopPad.coerceAtLeast(0.dp)
            val safePagerCorner = pagerCornerState.value.coerceAtLeast(0.dp)
            val commentsIsSoundEnabled by com.example.utils.GlobalFeedAudioState.isSoundEnabled.collectAsStateWithLifecycle()

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0C1014))
            ) {
            // Vertical Pager (keeps playing & shrinks into 219x291dp 20dp-rounded card when comments open)
            androidx.compose.foundation.pager.VerticalPager(
                state = pagerState,
                key = { pageIndex ->
                    if (pageIndex >= 0 && pageIndex < videos.size) {
                        "${videos[pageIndex].id}_$pageIndex"
                    } else {
                        "page_$pageIndex"
                    }
                },
                beyondViewportPageCount = if (lowMemoryFeed) 0 else 1,
                userScrollEnabled = !showCommentsForPager,
                flingBehavior = androidx.compose.foundation.pager.PagerDefaults.flingBehavior(
                    state = pagerState,
                    pagerSnapDistance = androidx.compose.foundation.pager.PagerSnapDistance.atMost(1),
                    snapAnimationSpec = androidx.compose.animation.core.spring(
                        dampingRatio = androidx.compose.animation.core.Spring.DampingRatioNoBouncy,
                        stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
                    )
                ),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .padding(top = safePagerTopPad)
                    .width(safePagerWidth)
                    .height(safePagerHeight)
                    .clip(RoundedCornerShape(safePagerCorner))
                    .background(Color(0xFF0C1014))
                    .clickable(
                        enabled = showCommentsForPager,
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { selectedVideoForComments = null }
            ) { page ->
                if (page in videos.indices) {
                    val video = videos[page]
                    val isVisible = pagerState.currentPage == page &&
                        !isBreakResting &&
                        selectedStoryGroup == null &&
                        selectedCreatorProfile == null &&
                        activeChatUser == null &&
                        !showCreateStoryDialog &&
                        selectedVideoForStoryEditor == null &&
                        selectedMusicForVideos == null
                    val isPrewarm = kotlin.math.abs(pagerState.currentPage - page) <= 1

                    Box(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        VideoPlayerItem(
                            video = video,
                            onNavigateToMusic = { _, _, _, _ -> selectedMusicForVideos = video },
                            isVisible = isVisible,
                            isPrewarm = isPrewarm,
                            showTopControls = isTopHeaderVisible && !showCommentsForPager,
                            hideOverlays = showCommentsForPager,
                            onLike = { 
                                if (isRealUser && currentUserId.isNotEmpty()) {
                                    scope.launch {
                                        try {
                                            val actualLiked = com.example.model.RepositoryManager.socialRepository.toggleVideoLike(video.id, currentUserId)
                                            video.isLiked = actualLiked
                                        } catch (ce: kotlinx.coroutines.CancellationException) {
                                            throw ce
                                        } catch (_: Exception) {
                                            Toast.makeText(context, "Couldn't update like. Try again.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            onAvatarClick = {
                                val targetUid = video.userId.ifBlank { video.user.id }
                                if (targetUid.isNotBlank()) onNavigateToProfile(android.net.Uri.encode(targetUid.trim()))
                                else selectedCreatorProfile = video.user
                            },
                            onUserMentionClick = { user ->
                                val targetUid = user.id.ifBlank { user.username }
                                if (targetUid.isNotBlank()) onNavigateToProfile(android.net.Uri.encode(targetUid.trim()))
                                else selectedCreatorProfile = user
                            },
                            onShareClick = { selectedVideoForShare = video },
                            onShowLikesList = { selectedVideoForLikes = video },
                            onRepostClick = {
                                val isCurrentlyReposted = video.isReposted
                                video.isReposted = !isCurrentlyReposted
                                
                                scope.launch {
                                    try {
                                        val currentUserId = com.example.model.RepositoryManager.getCurrentUserId()
                                        if (currentUserId.isNotEmpty()) {
                                            val postRef = com.example.model.RepositoryManager.firestore.collection("posts").document(video.id)
                                            com.example.model.RepositoryManager.firestore.runTransaction { transaction ->
                                                val snapshot = transaction.get(postRef)
                                                val currentRepostedUsers = snapshot.get("repostedByUserIds") as? List<*> ?: emptyList<Any>()
                                                val newRepostedUsers = currentRepostedUsers.filterIsInstance<String>().toMutableList()
                                                if (isCurrentlyReposted) {
                                                    newRepostedUsers.remove(currentUserId)
                                                } else {
                                                    if (!newRepostedUsers.contains(currentUserId)) newRepostedUsers.add(currentUserId)
                                                }
                                                transaction.update(postRef, "repostedByUserIds", newRepostedUsers)
                                                transaction.update(postRef, "repostsCount", newRepostedUsers.size)
                                            }.await()
                                            android.widget.Toast.makeText(context, if (isCurrentlyReposted) "Repost removed" else "Reposted successfully", android.widget.Toast.LENGTH_SHORT).show()
                                        }
                                    } catch (e: Exception) {
                                        video.isReposted = isCurrentlyReposted
                                    }
                                }
                            },
                            
                            onCommentClick = { selectedVideoForComments = video },
                            onNavigateToWebView = onNavigateToWebView,
                            onNavigateToHashtag = onNavigateToHashtag,
                            onNotInterested = {
                                val cId = video.userId
                                val vId = video.id
                                viewModel.markNotInterested(vId, cId)
                                recentlyHiddenVideoId = vId
                                showUndoNotInterestedBar = true
                            },
                            onHideAccount = {
                                val cId = video.userId
                                val uName = video.user.username
                                viewModel.hideCreator(cId, uName)
                                recentlyHiddenCreatorId = cId
                                showUndoHideCreatorBar = true
                            },
                            onDeleteVideo = {
                                viewModel.deleteVideoLocally(video.id)
                            },
                            onRemixClick = onCameraClick,
                            onVideoEnded = {
                                val isModalOpen = selectedStoryGroup != null ||
                                    selectedCreatorProfile != null ||
                                    activeChatUser != null ||
                                    selectedVideoForShare != null ||
                                    selectedVideoForComments != null ||
                                    selectedVideoForStoryEditor != null ||
                                    showCreateStoryDialog ||
                                    selectedMusicForVideos != null
                                if (autoScrollEnabled && !isModalOpen && pagerState.currentPage < videos.size - 1 && !pagerState.isScrollInProgress) {
                                    scope.launch {
                                        kotlinx.coroutines.delay(200)
                                        pagerState.animateScrollToPage(pagerState.currentPage + 1)
                                    }
                                }
                            }
                        )
                    }
                }
            }
            ReelSwipeHint(
                viewer = currentUserId,
                pager = pagerState,
                unobstructed = !isBreakResting && !showCommentsForPager && !showCreateStoryDialog &&
                    !isRefreshing && selectedStoryGroup == null && selectedCreatorProfile == null &&
                    activeChatUser == null && selectedVideoForShare == null && selectedVideoForComments == null &&
                    selectedVideoForStoryEditor == null && selectedMusicForVideos == null,
                modifier = Modifier.align(Alignment.Center).padding(top = 112.dp)
            )
            if (showCommentsForPager && commentSheetHeightFrac < 0.78f) {
                // Round 27dp mute button at the right end of the 219x291dp card's bottom edge
                val cardEndMuteX = ((safePagerWidth / 2) + 22.dp)
                val safeMuteTop = (safePagerTopPad + safePagerHeight - 29.dp).coerceAtLeast(0.dp)
                Box(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(top = safeMuteTop)
                        .offset(x = cardEndMuteX)
                        .size(27.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.55f))
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            com.example.utils.GlobalFeedAudioState.toggleSound()
                            com.example.utils.SoundManager.playClickSound()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (!commentsIsSoundEnabled) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = if (!commentsIsSoundEnabled) "Unmute" else "Mute",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
            }

        // Floating Exit Full Screen Button
        if (isFullScreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 16.dp, end = 16.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable { com.example.utils.ReelsPreferencesManager.setFullScreen(false) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.FullscreenExit,
                        contentDescription = "Exit Full Screen",
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Exit Full Screen", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Auto Scroll active badge
        if (autoScrollEnabled && !isFullScreen) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 16.dp, start = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.6f))
                    .clickable { com.example.utils.ReelsPreferencesManager.toggleAutoScroll() }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(6.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF00E676))
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Auto Scroll", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        // Undo Not Interested Snackbar
        androidx.compose.animation.AnimatedVisibility(
            visible = showUndoNotInterestedBar,
            enter = androidx.compose.animation.slideInVertically(
                animationSpec = com.example.ui.motion.SocialMotion.springSheet(),
                initialOffsetY = { it }
            ) + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.slideOutVertically(targetOffsetY = { it }) + androidx.compose.animation.fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 70.dp, start = 16.dp, end = 16.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2C2C2E)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Reel hidden from your feed", color = Color.White, fontSize = 14.sp)
                    TextButton(onClick = {
                        recentlyHiddenVideoId?.let { vId ->
                            viewModel.undoNotInterested(vId)
                        }
                        showUndoNotInterestedBar = false
                    }) {
                        Text("Undo", color = Color(0xFF2196F3), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Undo Hide Creator Snackbar
        androidx.compose.animation.AnimatedVisibility(
            visible = showUndoHideCreatorBar,
            enter = androidx.compose.animation.slideInVertically(
                animationSpec = com.example.ui.motion.SocialMotion.springSheet(),
                initialOffsetY = { it }
            ) + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.slideOutVertically(targetOffsetY = { it }) + androidx.compose.animation.fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 70.dp, start = 16.dp, end = 16.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color(0xFF2C2C2E)),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Account hidden", color = Color.White, fontSize = 14.sp)
                    TextButton(onClick = {
                        recentlyHiddenCreatorId?.let { cId ->
                            viewModel.undoHideCreator(cId)
                        }
                        showUndoHideCreatorBar = false
                    }) {
                        Text("Undo", color = Color(0xFF2196F3), fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
        // Animated Video Download & Social India Watermark Overlay
        com.example.utils.SocialIndiaDownloadProgressOverlay(
            progressState = downloadProgress,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 92.dp)
        )
    }

    // Story Player Overlay (Image 6)
    selectedStoryGroup?.let { storyGroup ->
        androidx.compose.runtime.key(storyGroup) {
            StoryPlayerOverlay(
                stories = storyGroup,
                onDismiss = { 
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY, context)
                    selectedStoryGroup = null 
                },
                onRebackClick = { uId, uName ->
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY, context)
                    selectedStoryGroup = null
                    if (!RepositoryManager.isRealUserLoggedIn()) {
                        Toast.makeText(context, "Please log in to reply with a story", Toast.LENGTH_SHORT).show()
                        onCameraClick()
                    } else {
                        selectedMentionUserId = uId
                        selectedMentionUsername = uName
                        isStoryReback = true
                        storyTextOverlay = "Replying @$uName: "
                        showCreateStoryDialog = true
                    }
                },
                onProfileClick = { clickedUser ->
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY, context)
                    selectedStoryGroup = null
                    scope.launch {
                        selectedCreatorProfile = RepositoryManager.socialRepository.getUser(clickedUser)
                    }
                },
                onNavigateToReel = { postId ->
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY, context)
                    selectedStoryGroup = null
                    if (postId.isNotBlank()) {
                        com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = postId
                        scope.launch {
                            val idx = videos.indexOfFirst { it.id == postId }
                            if (idx >= 0) {
                                pagerState.animateScrollToPage(idx)
                            }
                        }
                    }
                }
            )
        }
    }

    selectedLiveStory?.let { story ->
        val context = LocalContext.current
        val currentUser = RepositoryManager.getCurrentUserId()
        LaunchedEffect(story) {
            var realUserName = "User_${currentUser.take(5)}"
            try {
                val userDoc = com.example.model.RepositoryManager.firestore.collection("users").document(currentUser).get().await()
                realUserName = userDoc.getString("username") ?: realUserName
            } catch (e: Exception) { }
            try {
                val intent = android.content.Intent(context, com.example.ui.LiveActivity::class.java).apply {
                    putExtra("userID", currentUser)
                    putExtra("userName", realUserName)
                    putExtra("liveID", story.id)
                    putExtra("isHost", story.userId == currentUser)
                }
                context.startActivity(intent)
            } catch (_: Exception) {
                Toast.makeText(context, "Unable to open live stream", Toast.LENGTH_SHORT).show()
            }
            selectedLiveStory = null
        }
    }

    // Custom Dynamic Story Creation Dialog
    if (showCreateStoryDialog) {
        StoryCreatorDialog(
            onDismiss = { showCreateStoryDialog = false },
            initialText = storyTextOverlay,
            mentionedUserId = selectedMentionUserId,
            mentionedUsername = selectedMentionUsername,
            isReback = isStoryReback
        )
    }

    // Creator Profile Screen Overlay (Image 9)
    selectedCreatorProfile?.let { creator ->
        CreatorProfileOverlay(
            user = creator,
            videos = videos,
            onDismiss = { selectedCreatorProfile = null },
            onPlayVideo = { video ->
                selectedCreatorProfile = null
                val index = videos.indexOfFirst { it.id == video.id }
                if (index in videos.indices) {
                    scope.launch {
                        try {
                            pagerState.scrollToPage(index)
                        } catch (_: Exception) {}
                    }
                }
            },
            onMessageClick = { chatUser ->
                selectedCreatorProfile = null
                activeChatUser = chatUser
            },
            onViewFullProfile = { uid ->
                selectedCreatorProfile = null
                if (uid.isNotBlank()) onNavigateToProfile(android.net.Uri.encode(uid.trim()))
            }
        )
    }

    // Direct Safe Message Box with Call triggers
    activeChatUser?.let { chatUser ->
        val currentUserId = RepositoryManager.getCurrentUserId()
        ChatWindow(
            currentUserId = currentUserId,
            otherUser = chatUser,
            videos = videos,
            onDismiss = { activeChatUser = null },
            onNavigateToHome = { activeChatUser = null },
            onNavigate = { route ->
                activeChatUser = null
                if (route.startsWith("profile/")) {
                    onNavigateToProfile(route.removePrefix("profile/"))
                }
            }
        )
    }

    // Share Sheet Bottom Sheet (Image 7)
    selectedVideoForShare?.let { video ->
        ShareBottomSheet(
            video = video,
            onDismiss = { selectedVideoForShare = null },
            onAddToStory = { sharedVideo ->
                selectedVideoForShare = null
                val viewerUid = RepositoryManager.getCurrentUserId()
                val isExLocked = (sharedVideo.isExclusiveContent || sharedVideo.isPaidPost) &&
                    sharedVideo.postUnlockPrice >= 10.0 &&
                    sharedVideo.userId != viewerUid &&
                    !com.example.repository.EntitlementRepository.hasAccessFast(
                        userId = viewerUid,
                        creatorId = sharedVideo.userId,
                        contentId = sharedVideo.id,
                        isExclusive = true,
                        isPaidPost = true
                    )
                if (!RepositoryManager.isRealUserLoggedIn()) {
                    Toast.makeText(context, "Please log in to share to your story", Toast.LENGTH_SHORT).show()
                    onCameraClick()
                } else if (isExLocked) {
                    Toast.makeText(context, "Unlock this exclusive reel before adding to your story", Toast.LENGTH_SHORT).show()
                } else {
                    selectedVideoForStoryEditor = sharedVideo
                }
            }
        )
    }

    selectedVideoForRepost?.let { video ->
        RepostBottomSheet(
            video = video,
            onDismiss = { selectedVideoForRepost = null },
            onConfirmRepost = { note ->
                scope.launch {
                    try {
                        val success = RepositoryManager.socialRepository.repostContent(
                            contentId = video.id,
                            ownerUid = video.userId,
                            contentType = "reel",
                            note = note,
                            currentUserId = currentUserId,
                            currentUsername = currentUsername,
                            currentUserAvatar = userAvatar
                        )
                        if (success) {
                            video.isReposted = true
                            video.repostsCount++
                            android.widget.Toast.makeText(context, "Reposted successfully", android.widget.Toast.LENGTH_SHORT).show()
                        } else {
                            android.widget.Toast.makeText(context, "Couldn't repost. Try again.", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        android.widget.Toast.makeText(context, "Couldn't repost. Try again.", android.widget.Toast.LENGTH_SHORT).show()
                    } finally {
                        selectedVideoForRepost = null
                    }
                }
            }
        )
    }

    selectedVideoForComments?.let { video ->
        InlineReelCommentSheet(
            video = video,
            onDismiss = { selectedVideoForComments = null },
            currentUserId = currentUserId,
            onProfileClick = { userId ->
                selectedVideoForComments = null
                if (userId.isNotBlank()) onNavigateToProfile(android.net.Uri.encode(userId.trim()))
            },
            onHashtagClick = { rawTag ->
                val clean = rawTag.trim()
                selectedVideoForComments = null
                if (clean.isNotEmpty()) onNavigateToHashtag(if (clean.startsWith("#")) clean else "#$clean")
            },
            onHeightFractionChange = { commentSheetHeightFrac = it }
        )
    }

    selectedVideoForLikes?.let { video ->
        PostLikersBottomSheet(
            postId = video.id,
            onDismiss = { selectedVideoForLikes = null },
            onNavigateToProfile = { userId ->
                selectedVideoForLikes = null
                if (userId.isNotBlank()) onNavigateToProfile(android.net.Uri.encode(userId.trim()))
            }
        )
    }

    selectedMusicForVideos?.let { video ->
        MusicExploreBottomSheet(
            video = video,
            feed = videos,
            onOpenReel = { id ->
                selectedMusicForVideos = null
                val index = videos.indexOfFirst { it.id == id }
                if (index >= 0) scope.launch { pagerState.scrollToPage(index) }
            },
            onDismiss = { selectedMusicForVideos = null },
            onUseAudio = {
                selectedMusicForVideos = null
                onCameraClick()
            }
        )
    }

    selectedVideoForStoryEditor?.let { video ->
        val cachedVault = com.example.repository.ExclusiveContentRepository.getCachedVaultMedia(video.id)
        val resolvedStoryUriStr = cachedVault?.mediaUrl?.ifBlank { video.videoUrl } ?: video.videoUrl
        val resolvedThumbStr = cachedVault?.thumbnailUrl?.ifBlank { video.thumbnailUrl }
            ?: video.thumbnailUrl.ifBlank {
                com.example.utils.MediaResolver.resolveVideoPosterUrl(resolvedStoryUriStr, "")
            }
        StoryCreatorDialog(
            initialMediaUri = resolvedStoryUriStr.takeIf { it.isNotBlank() }?.let { android.net.Uri.parse(it) },
            repostVideoUrl = resolvedStoryUriStr.takeIf { it.isNotBlank() && !video.isMediaAnImage },
            repostThumbnailUrl = resolvedThumbStr,
            initialMediaIsVideo = !video.isMediaAnImage,
            isReback = true,
            mentionedUserId = video.user.id,
            mentionedUsername = video.user.username,
            repostedPostId = video.id,
            onDismiss = { selectedVideoForStoryEditor = null }
        )
    }

    BackHandler(
        enabled = selectedVideoForComments != null ||
            selectedVideoForLikes != null ||
            selectedVideoForShare != null ||
            selectedVideoForRepost != null ||
            selectedMusicForVideos != null ||
            selectedVideoForStoryEditor != null ||
            selectedCreatorProfile != null ||
            activeChatUser != null ||
            selectedLiveStory != null ||
            selectedStoryGroup != null ||
            showCreateStoryDialog
    ) {
        when {
            selectedVideoForComments != null -> selectedVideoForComments = null
            selectedVideoForLikes != null -> selectedVideoForLikes = null
            selectedVideoForShare != null -> selectedVideoForShare = null
            selectedVideoForRepost != null -> selectedVideoForRepost = null
            selectedMusicForVideos != null -> selectedMusicForVideos = null
            selectedVideoForStoryEditor != null -> selectedVideoForStoryEditor = null
            activeChatUser != null -> activeChatUser = null
            selectedCreatorProfile != null -> selectedCreatorProfile = null
            selectedLiveStory != null -> selectedLiveStory = null
            selectedStoryGroup != null -> selectedStoryGroup = null
            showCreateStoryDialog -> showCreateStoryDialog = false
        }
    }

    }
    }

}


@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
fun VideoPlayerItem(
    video: Video,
    isVisible: Boolean,
    isPrewarm: Boolean = true,
    showTopControls: Boolean = true,
    hideOverlays: Boolean = false,
    onLike: () -> Unit,
    onAvatarClick: () -> Unit,
    onShareClick: () -> Unit,
    onRepostClick: () -> Unit,
    onNavigateToMusic: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    onCommentClick: () -> Unit = {},
    onShowLikesList: () -> Unit = {},
    onNavigateToWebView: (String) -> Unit = {},
    onNavigateToHashtag: (String) -> Unit = {},
    onNotInterested: () -> Unit = {},
    onHideAccount: () -> Unit = {},
    onDeleteVideo: () -> Unit = {},
    onRemixClick: () -> Unit = {},
    onVideoEnded: () -> Unit = {},
    onUserMentionClick: (com.example.model.User) -> Unit = {}
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val currentSpeed by com.example.utils.ReelsPreferencesManager.playbackSpeed.collectAsStateWithLifecycle()
    val autoScrollEnabled by com.example.utils.ReelsPreferencesManager.autoScrollEnabled.collectAsStateWithLifecycle()
    val loopVideo by com.example.utils.ReelsPreferencesManager.loopVideo.collectAsStateWithLifecycle()
    val captionsEnabled by com.example.utils.ReelsPreferencesManager.captionsEnabled.collectAsStateWithLifecycle()
    val isFullScreen by com.example.utils.ReelsPreferencesManager.isFullScreen.collectAsStateWithLifecycle()
    var isLongPress2x by remember { mutableStateOf(false) }

    val isPremiumBlur = video.isPremium && video.user.id != RepositoryManager.getCurrentUserId()
    var isUnlocked by remember(video.id) { mutableStateOf(false) }
    val isImage = video.isMediaAnImage
    var isPlayerErrorFallback by remember(video.id, video.videoUrl) { mutableStateOf(false) }
    var hasRenderedFirstFrame by remember(video.id, video.videoUrl) { mutableStateOf(false) }

    val isSoundEnabled by com.example.utils.GlobalFeedAudioState.isSoundEnabled.collectAsStateWithLifecycle()
    val isMuted = !isSoundEnabled
    var isManuallyPaused by remember(video.id) { mutableStateOf(false) }
    var exoPlayer by remember { mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null) }
    var audioPlayer by remember { mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null) }
    val resolvedReelMusicUrl = remember(video.musicTrackUrl, video.musicTrack) {
        com.example.api.attachedPostAudioUrl(video.musicTrackUrl, video.musicTrack)
    }
    val hasReelMusic = !resolvedReelMusicUrl.isNullOrBlank()

    val toggleSound: () -> Unit = {
        com.example.utils.GlobalFeedAudioState.toggleSound()
        com.example.utils.SoundManager.playClickSound()
    }
    var showHeart by remember { mutableStateOf(false) }
    var heartOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var doubleTapTrigger by remember { mutableStateOf(0) }
    var showBombExplosion by remember { mutableStateOf(false) }
    var bombOffset by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    var exoPlayerState by remember { mutableIntStateOf(androidx.media3.common.Player.STATE_IDLE) }
    var exoPlayerError by remember { mutableStateOf<String?>(null) }

    var detectedAspectRatio by remember(video.id) {
        mutableFloatStateOf(
            if (video.aspectRatio > 0f) video.aspectRatio
            else if (video.videoHeight > 0) video.videoWidth.toFloat() / video.videoHeight.toFloat()
            else 0f
        )
    }
    var userFitMode by remember(video.id) {
        val initialRatio = if (video.aspectRatio > 0f) video.aspectRatio
            else if (video.videoHeight > 0) video.videoWidth.toFloat() / video.videoHeight.toFloat()
            else 0f
        mutableStateOf(if (initialRatio >= 0.72f) "fit" else "zoom")
    }
    var manualRotationDegrees by remember(video.id) { mutableIntStateOf(0) }
    
    val reelUnlockedKeys by com.example.repository.EntitlementRepository.unlockedKeysFlow.collectAsStateWithLifecycle()
    val reelPurchaseStatusMap by com.example.repository.EntitlementRepository.purchaseStatusMapFlow.collectAsStateWithLifecycle()
    val reelPurchaseRec = reelPurchaseStatusMap[video.id]
    val liveCurrentUser by RepositoryManager.currentUserState.collectAsStateWithLifecycle()
    val curReelViewerId = remember(liveCurrentUser?.id) {
        liveCurrentUser?.id?.takeIf { it.isNotBlank() && it != "anonymous_user" }
            ?: RepositoryManager.getCurrentUserId().takeIf { it.isNotBlank() && it != "anonymous_user" }
            ?: com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
    }
    val isReelOwner = curReelViewerId.isNotEmpty() && (video.userId == curReelViewerId || video.user.id == curReelViewerId)
    val effectiveReelPrice = if (video.postUnlockPrice > 0.0) video.postUnlockPrice else if (video.isPaidPost || video.isExclusiveContent) video.premiumPrice else 0.0
    val isExclusivePaidReel = (video.isExclusiveContent || video.isPaidPost || video.hasVaultMedia) && (effectiveReelPrice > 0.0 || video.hasVaultMedia)
    val isExclusiveReelUnlocked = remember(video.id, curReelViewerId, reelUnlockedKeys, isReelOwner, isExclusivePaidReel) {
        if (!isExclusivePaidReel || isReelOwner) true
        else reelUnlockedKeys.contains("${curReelViewerId}_${video.id}") ||
            com.example.repository.EntitlementRepository.hasAccessFast(
                userId = curReelViewerId,
                creatorId = video.userId,
                contentId = video.id,
                isExclusive = true,
                isPaidPost = true
            )
    }
    val isExclusiveReelLocked = isExclusivePaidReel && !isExclusiveReelUnlocked
    var reelVaultPayload by remember(video.id) {
        mutableStateOf(com.example.repository.ExclusiveContentRepository.getCachedVaultMedia(video.id))
    }
    var isResolvingReelVault by remember(video.id) { mutableStateOf(false) }
    var showReelUnlockSheet by remember(video.id) { mutableStateOf(false) }
    var showReelReportDialog by remember(video.id) { mutableStateOf(false) }

    val needsReelVaultLookup = isExclusivePaidReel && isExclusiveReelUnlocked && (
        video.hasVaultMedia || video.videoUrl.isBlank() || (!isImage && com.example.utils.MediaResolver.isImage(video.videoUrl))
    )

    LaunchedEffect(video.id, isExclusiveReelUnlocked, needsReelVaultLookup) {
        if (needsReelVaultLookup && reelVaultPayload == null) {
            isResolvingReelVault = true
            reelVaultPayload = com.example.repository.ExclusiveContentRepository.resolveUnlockedMedia(video.id)
            isResolvingReelVault = false
        }
    }

    if (isVisible && isExclusivePaidReel) {
        com.example.utils.ExclusiveScreenSecurityEffect(enabled = true)
    }

    val rawUnlockedReelUrl = reelVaultPayload?.mediaUrl?.takeIf { it.isNotBlank() }
        ?: video.videoUrl.takeIf { it.isNotBlank() && (isImage || !com.example.utils.MediaResolver.isImage(it)) }
        ?: ""
    val effectiveReelMediaUrl = if (isExclusiveReelLocked) {
        ""
    } else {
        rawUnlockedReelUrl
    }
    val lockedReelPreviewUrl = remember(video.id, video.blurredThumbnailUrl, video.thumbnailUrl, video.videoUrl, reelVaultPayload?.thumbnailUrl) {
        video.blurredThumbnailUrl
            .ifBlank { reelVaultPayload?.thumbnailUrl.orEmpty() }
            .ifBlank { video.thumbnailUrl }
            .ifBlank { com.example.utils.MediaResolver.resolveVideoPosterUrl(video.videoUrl, video.thumbnailUrl) }
            .ifBlank { video.videoUrl }
    }

    var reelRetryAttempt by remember(video.id, effectiveReelMediaUrl, isVisible) { mutableIntStateOf(0) }
    var reelAutoRetryCount by remember(video.id, effectiveReelMediaUrl, isVisible) { mutableIntStateOf(0) }
    var isReelAutoRetrying by remember(video.id, effectiveReelMediaUrl, isVisible) { mutableStateOf(false) }

    var retryPosition by remember(video.id, effectiveReelMediaUrl, isVisible) { mutableLongStateOf(0L) }
    val isReelsAllowed by com.example.utils.GlobalMediaSessionManager.isReelsPlaybackAllowed.collectAsStateWithLifecycle()
    val reelLifecycle by lifecycleOwner.lifecycle.currentStateFlow.collectAsState()
    val canPlay = com.example.utils.feedPlaybackAllowed(isVisible,
        reelLifecycle == androidx.lifecycle.Lifecycle.State.RESUMED, isReelsAllowed,
        isManuallyPaused, isExclusiveReelLocked, isPlayerErrorFallback)
    com.example.studio.MeasurePlayback(video, exoPlayer, canPlay && !isImage && hasRenderedFirstFrame)
    val playNow by rememberUpdatedState(canPlay)
    fun releaseForRetry(isErrorCallback: Boolean = false) {
        val old = exoPlayer
        exoPlayer = null
        exoPlayerState = androidx.media3.common.Player.STATE_IDLE
        hasRenderedFirstFrame = false
        if (old != null) {
            val pos = com.example.utils.ExoPlayerUtils.safeGetPosition(old)
            if (pos > 0L) retryPosition = pos
            if (isErrorCallback) {
                com.example.utils.ExoPlayerUtils.safeReleaseDeferred(old)
            } else {
                com.example.utils.ExoPlayerUtils.releaseToPool(old)
            }
        }
    }
    val reelMediaRecoveryGen by com.example.utils.GlobalFeedAudioState.mediaRecoveryGeneration.collectAsStateWithLifecycle()
    LaunchedEffect(reelMediaRecoveryGen) {
        if (reelMediaRecoveryGen > 0 && isVisible && !isExclusiveReelLocked && !isImage && (isPlayerErrorFallback || !hasRenderedFirstFrame)) {
            releaseForRetry()
            isPlayerErrorFallback = false
            isReelAutoRetrying = false
            reelAutoRetryCount = 0
            reelRetryAttempt++
        }
    }

    com.example.utils.WatchFeedPlayback(exoPlayer, canPlay && !isImage && !isReelAutoRetrying,
        reelRetryAttempt, hasRenderedFirstFrame) {
        if (reelAutoRetryCount < 3) {
            reelAutoRetryCount++
            isReelAutoRetrying = true
        } else isPlayerErrorFallback = true
    }

    LaunchedEffect(effectiveReelMediaUrl, isExclusiveReelLocked, isVisible) {
        isPlayerErrorFallback = false
        isReelAutoRetrying = false
        reelAutoRetryCount = 0
    }

    LaunchedEffect(reelAutoRetryCount, isReelAutoRetrying, effectiveReelMediaUrl, canPlay) {
        if (isReelAutoRetrying && reelAutoRetryCount in 1..3 && canPlay && !isImage) {
            val waiting = exoPlayer
            val start = com.example.utils.ExoPlayerUtils.safeGetPosition(waiting)
            kotlinx.coroutines.delay(com.example.utils.VideoTranscoder.computeRetryBackoffMs(reelAutoRetryCount))
            isReelAutoRetrying = false
            if (waiting != null && waiting === exoPlayer && !com.example.utils.ExoPlayerUtils.isPlayerReleased(waiting) && hasRenderedFirstFrame &&
                runCatching { waiting.isPlaying }.getOrDefault(false) && com.example.utils.ExoPlayerUtils.safeGetPosition(waiting) != start) return@LaunchedEffect
            releaseForRetry()
            reelRetryAttempt++
        }
    }
    LaunchedEffect(effectiveReelMediaUrl, video.musicTrackUrl, isVisible, isPrewarm, reelRetryAttempt, isExclusiveReelUnlocked) {
        if (isVisible && !isExclusiveReelLocked) {
            if (!isImage && exoPlayer == null) hasRenderedFirstFrame = false
            if (reelRetryAttempt == 0) {
                kotlinx.coroutines.delay(110)
            }
            if (!isImage && exoPlayer == null && effectiveReelMediaUrl.isNotBlank()) {
                try {
                    if (reelRetryAttempt > 0) {
                        com.example.utils.MediaResolver.clearDeadUrl(effectiveReelMediaUrl)
                        com.example.utils.VideoCacheManager.evictFromCache(context, effectiveReelMediaUrl)
                    }
                    val candidateUrls = com.example.utils.MediaResolver.getFallbackVideoUrls(effectiveReelMediaUrl).ifEmpty {
                        listOfNotNull(com.example.utils.MediaResolver.resolveVideoUrl(effectiveReelMediaUrl).takeIf { it.isNotBlank() })
                    }
                    val playUrl = candidateUrls.firstOrNull().orEmpty()
                    if (playUrl.isBlank()) {
                        if (reelAutoRetryCount < 3) {
                            reelAutoRetryCount++
                            isReelAutoRetrying = true
                            isPlayerErrorFallback = false
                        } else {
                            isReelAutoRetrying = false
                            isPlayerErrorFallback = true
                        }
                    } else {
                        var fallbackUrlIndex = 0
                        val appCtx = context.applicationContext
                        val player = (if (reelRetryAttempt > 0) {
                            com.example.utils.ExoPlayerUtils.createExoPlayer(appCtx, isMusic = false, forceSoftwareDecoder = true).also {
                                com.example.utils.ExoPlayerUtils.markSoftwareDecoderPlayer(it)
                            }
                        } else {
                            com.example.utils.ExoPlayerUtils.acquireRecycledPlayer(appCtx)
                        }).apply {
                            val audioAttrs = androidx.media3.common.AudioAttributes.Builder()
                                .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                                .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                                .build()
                            setAudioAttributes(audioAttrs, false)
                            com.example.utils.ExoPlayerUtils.applyLiteModeConstraints(this)
                            repeatMode = if (autoScrollEnabled) androidx.media3.common.Player.REPEAT_MODE_OFF else if (loopVideo) androidx.media3.common.Player.REPEAT_MODE_ALL else androidx.media3.common.Player.REPEAT_MODE_OFF
                            val speedToSet = if (isLongPress2x) 2.0f else currentSpeed
                            setPlaybackSpeed(speedToSet)
                            com.example.utils.ExoPlayerUtils.bindItemListener(this, object : androidx.media3.common.Player.Listener {
                                override fun onRenderedFirstFrame() {
                                    if (exoPlayer !== this@apply) return
                                    hasRenderedFirstFrame = true
                                    isPlayerErrorFallback = false
                                    isReelAutoRetrying = false
                                    reelAutoRetryCount = 0
                                }
                                override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                                    if (exoPlayer !== this@apply) return
                                    if (videoSize.width > 0 && videoSize.height > 0) {
                                        val rot = ((videoSize.unappliedRotationDegrees % 360) + 360) % 360
                                        val effW = if (rot == 90 || rot == 270) videoSize.height.toFloat() else videoSize.width.toFloat()
                                        val effH = if (rot == 90 || rot == 270) videoSize.width.toFloat() else videoSize.height.toFloat()
                                        val par = if (videoSize.pixelWidthHeightRatio > 0f) videoSize.pixelWidthHeightRatio else 1f
                                        val ratio = (effW * par) / effH
                                        detectedAspectRatio = ratio
                                        if (ratio >= 0.72f) {
                                            userFitMode = "fit"
                                        }
                                    }
                                }
                                override fun onPlaybackStateChanged(state: Int) {
                                    if (exoPlayer !== this@apply) return
                                    exoPlayerState = state
                                    if (state == androidx.media3.common.Player.STATE_READY) {
                                        isPlayerErrorFallback = false
                                        com.example.utils.ExoPlayerUtils.syncPlayerAudio(
                                            context = appCtx,
                                            player = this@apply,
                                            musicOverlayPlayer = audioPlayer,
                                            isSoundEnabled = com.example.utils.GlobalFeedAudioState.isSoundOn() && isVisible,
                                            hasSelectedMusic = hasReelMusic,
                                            isImagePost = isImage,
                                            shouldPlayNow = playNow
                                        )
                                        if (isImage) {
                                            hasRenderedFirstFrame = true
                                            reelAutoRetryCount = 0
                                        }
                                    }
                                    if (state == androidx.media3.common.Player.STATE_ENDED) {
                                        if (autoScrollEnabled) {
                                            onVideoEnded()
                                        }
                                    }
                                }
                                override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                                    if (exoPlayer !== this@apply) return
                                    android.util.Log.w("VideoFeedScreen", "ExoPlayer error [${error.errorCodeName}]")
                                    if (com.example.utils.shouldInvalidateVideo(error.errorCode)) {
                                        com.example.utils.VideoCacheManager.evictFromCache(appCtx, playUrl)
                                    }
                                    if (com.example.utils.needsSoftwareVideo(error.errorCode) && reelRetryAttempt == 0) {
                                        com.example.utils.ExoPlayerUtils.markErroredPlayer(this@apply)
                                        releaseForRetry(isErrorCallback = true)
                                        isReelAutoRetrying = false
                                        isPlayerErrorFallback = false
                                        reelRetryAttempt++
                                        return
                                    }
                                    if (fallbackUrlIndex + 1 < candidateUrls.size) {
                                        fallbackUrlIndex++
                                        val nextUrl = candidateUrls[fallbackUrlIndex]
                                        try {
                                            com.example.utils.MediaResolver.extractGoogleDriveFileId(video.videoUrl)?.let { fid ->
                                                com.example.utils.GoogleDrivePermissionRepairManager.repairPermissionAsync(fid)
                                            }
                                            setMediaSource(com.example.utils.VideoCacheManager.buildUncachedMediaSource(appCtx, nextUrl))
                                            prepare()
                                            playWhenReady = playNow
                                            return
                                        } catch (_: Throwable) {}
                                    }
                                    com.example.utils.ExoPlayerUtils.markErroredPlayer(this@apply)
                                    if (reelAutoRetryCount < 3) {
                                        reelAutoRetryCount++
                                        isReelAutoRetrying = true
                                        isPlayerErrorFallback = false
                                    } else {
                                        isReelAutoRetrying = false
                                        isPlayerErrorFallback = true
                                    }
                                }
                            })

                            val videoSource = if (reelRetryAttempt > 0) {
                                com.example.utils.VideoCacheManager.buildUncachedMediaSource(appCtx, playUrl)
                            } else {
                                com.example.utils.MediaPreloadManager.buildCachedMediaSource(appCtx, playUrl)
                            }
                            val reelMix = com.example.api.MusicClient.computeDualAudioMix(
                                isMuted = !isVisible || isMuted,
                                hasSelectedMusic = hasReelMusic
                            )
                            setMediaSource(videoSource)
                            if (retryPosition > 0L) seekTo(retryPosition)
                            volume = reelMix.videoVolume
                            prepare()
                            playWhenReady = playNow
                        }
                        exoPlayer = player
                    }
                } catch (e: Throwable) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    isReelAutoRetrying = false
                    isPlayerErrorFallback = true
                }
            }
            if (!resolvedReelMusicUrl.isNullOrBlank() && audioPlayer == null) {
                try {
                    val overlayMix = com.example.api.MusicClient.computeDualAudioMix(
                        isMuted = !isVisible || isMuted,
                        hasSelectedMusic = true
                    )
                    val player = com.example.utils.ExoPlayerUtils.createExoPlayer(context.applicationContext, isMusic = true).apply {
                        repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
                        val speedToSet = if (isLongPress2x) 2.0f else currentSpeed
                        setPlaybackSpeed(speedToSet)
                        var audioRetryCount = 0
                        com.example.utils.ExoPlayerUtils.bindItemListener(this, object : androidx.media3.common.Player.Listener {
                            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                                if (audioPlayer !== this@apply) return
                                android.util.Log.w("VideoFeedScreen", "Audio player error: ${error.errorCodeName}")
                                if (audioRetryCount < 1) {
                                    audioRetryCount++
                                    try {
                                        setMediaItem(
                                            androidx.media3.common.MediaItem.fromUri(
                                                android.net.Uri.parse(com.example.utils.MediaResolver.FALLBACK_AUDIO_URL)
                                            )
                                        )
                                        prepare()
                                        playWhenReady = playNow
                                    } catch (_: Throwable) {}
                                }
                            }
                        })
                        val audioUrl = com.example.utils.MediaResolver.resolveVideoUrl(resolvedReelMusicUrl)
                            .ifBlank { resolvedReelMusicUrl }
                        val mediaItem = androidx.media3.common.MediaItem.Builder().setUri(android.net.Uri.parse(audioUrl)).build()
                        setMediaItem(mediaItem)
                        volume = overlayMix.musicVolume
                        prepare()
                        playWhenReady = playNow
                    }
                    audioPlayer = player
                } catch (e: Throwable) {
                    if (e is kotlinx.coroutines.CancellationException) throw e
                    android.util.Log.w("VideoFeedScreen", "Music playback unavailable")
                }
            }
        } else {
            // Release active decoder immediately when off-screen so budget devices only run 1 hardware decoder
            if (exoPlayer != null) {
                com.example.utils.ExoPlayerUtils.releaseToPool(exoPlayer)
                exoPlayer = null
                hasRenderedFirstFrame = false
            }
            if (audioPlayer != null) {
                com.example.utils.ExoPlayerUtils.safeRelease(audioPlayer)
                audioPlayer = null
            }
            // If adjacent reel (isPrewarm), warm the disk cache only for unlocked content
            if (isPrewarm && !isExclusiveReelLocked && !isImage && effectiveReelMediaUrl.isNotBlank()) {
                com.example.utils.VideoCacheManager.prefetchVideo(context, effectiveReelMediaUrl)
            }
        }
    }

    LaunchedEffect(canPlay, isMuted, exoPlayer, audioPlayer, hasReelMusic, exoPlayerState) {
        com.example.utils.ExoPlayerUtils.syncPlayerAudio(context, exoPlayer, audioPlayer,
            !isMuted && canPlay, hasReelMusic, isImage, canPlay)
        com.example.utils.ExoPlayerUtils.safeSetPlayWhenReady(exoPlayer, canPlay)
        com.example.utils.ExoPlayerUtils.safeSetPlayWhenReady(audioPlayer, canPlay)
    }

    DisposableEffect(video.id, effectiveReelMediaUrl, video.musicTrackUrl) {
        onDispose {
            com.example.utils.ExoPlayerUtils.releaseToPool(exoPlayer)
            exoPlayer = null
            com.example.utils.ExoPlayerUtils.safeRelease(audioPlayer)
            audioPlayer = null
        }
    }
    LaunchedEffect(isVisible, video.id) {
        if (isVisible && video.id.isNotBlank()) {
            com.example.utils.InstagramFeaturesManager.recordWatchedReel(
                context = context,
                id = video.id,
                caption = video.description.ifBlank { video.caption },
                creatorName = video.user.username,
                thumbnailUrl = video.thumbnailUrl,
                videoUrl = video.videoUrl
            )
        }
    }

    LaunchedEffect(currentSpeed, isLongPress2x, exoPlayer, audioPlayer) {
        val speed = if (isLongPress2x) 2.0f else currentSpeed
        com.example.utils.ExoPlayerUtils.safeSetSpeed(exoPlayer, speed)
        com.example.utils.ExoPlayerUtils.safeSetSpeed(audioPlayer, speed)
    }

    LaunchedEffect(autoScrollEnabled, loopVideo, exoPlayer) {
        val targetMode = if (autoScrollEnabled) {
            androidx.media3.common.Player.REPEAT_MODE_OFF
        } else if (loopVideo) {
            androidx.media3.common.Player.REPEAT_MODE_ALL
        } else {
            androidx.media3.common.Player.REPEAT_MODE_OFF
        }
        com.example.utils.ExoPlayerUtils.safeSetRepeatMode(exoPlayer, targetMode)
    }

    DisposableEffect(lifecycleOwner, exoPlayer, audioPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE -> {
                    com.example.utils.ExoPlayerUtils.safePause(exoPlayer)
                    com.example.utils.ExoPlayerUtils.safePause(audioPlayer)
                }
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)

        val emergencyPause: () -> Unit = {
            exoPlayer?.pause()
            audioPlayer?.pause()
        }
        com.example.utils.GlobalMediaSessionManager.registerPauseCallback(emergencyPause)

        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            com.example.utils.GlobalMediaSessionManager.unregisterPauseCallback(emergencyPause)
        }
    }

    LaunchedEffect(isVisible) {
        if (!isVisible) isManuallyPaused = false
    }

    val heartScale by animateFloatAsState(
        targetValue = if (showHeart) 1.5f else 0f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        finishedListener = { if (it == 1.5f) showHeart = false }
    )
    val heartAlpha by animateFloatAsState(
        targetValue = if (showHeart) 1f else 0f,
        animationSpec = tween(500)
    )

    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
        val cleanReelSlides = remember(video.videoUrls) { video.videoUrls.filter { it.isNotBlank() } }
        if (!isExclusiveReelLocked && cleanReelSlides.size > 1) {
            val feedPagerState = rememberPagerState(pageCount = { cleanReelSlides.size })
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = { offset ->
                                heartOffset = offset
                                showHeart = true
                                doubleTapTrigger++
                                onLike()
                            },
                            onTap = {
                                isManuallyPaused = !isManuallyPaused
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) {
                androidx.compose.foundation.pager.HorizontalPager(
                    state = feedPagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val slideUrl = remember(cleanReelSlides, page) {
                        com.example.utils.MediaResolver.resolveImageUrl(cleanReelSlides[page]).ifBlank { cleanReelSlides[page] }
                    }
                    var slideFailed by remember(slideUrl) { mutableStateOf(false) }
                    val backdropReq = remember(slideUrl) {
                        com.example.utils.ExoPlayerUtils.buildFastPosterRequest(context, slideUrl, 120, 160)
                    }
                    val foregroundReq = remember(slideUrl) {
                        com.example.utils.ExoPlayerUtils.buildViewportImageRequest(context, slideUrl, 1080, 1440)
                    }
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        // Ultra-lightweight downsampled ambient backdrop (zero GPU blur stall)
                        AsyncImage(
                            model = backdropReq,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize().alpha(0.32f)
                        )
                        // Original media with exact proportions
                        AsyncImage(
                            model = foregroundReq,
                            contentDescription = "Photo ${page + 1}",
                            contentScale = ContentScale.Fit,
                            onError = { slideFailed = true },
                            onSuccess = { slideFailed = false },
                            modifier = Modifier.fillMaxSize()
                        )
                        if (slideFailed) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(Icons.Default.BrokenImage, contentDescription = null, tint = Color.White.copy(alpha = 0.6f), modifier = Modifier.size(40.dp))
                                Spacer(modifier = Modifier.height(6.dp))
                                Text("Photo unavailable", color = Color.White.copy(alpha = 0.7f), fontSize = 12.sp)
                            }
                        }
                    }
                }
                
                // Animated Carousel Pill Dots
                val carouselNavInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
                SwipeDots(
                    state = feedPagerState,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = (carouselNavInset + 184.dp).coerceAtLeast(0.dp))
                )
            }
        } else if (!isExclusiveReelLocked && isImage) {
            DoubleTapLikeBox(
                onDoubleTapLike = { offset ->
                    heartOffset = offset
                    showHeart = true
                    doubleTapTrigger++
                    onLike()
                },
                onSingleTap = {
                    isManuallyPaused = !isManuallyPaused
                },
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color(0xFF0C1014))
            ) {
                val resolvedImg = remember(effectiveReelMediaUrl) {
                    com.example.utils.MediaResolver.resolveImageUrl(effectiveReelMediaUrl).ifBlank { effectiveReelMediaUrl }
                }
                val foregroundReq = remember(resolvedImg) {
                    com.example.utils.ExoPlayerUtils.buildViewportImageRequest(context, resolvedImg, 1080, 1440)
                }
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center
                ) {
                    AsyncImage(
                        model = foregroundReq,
                        contentDescription = null,
                        contentScale = if (userFitMode == "zoom") ContentScale.Crop else ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                }
            }
        } else if (!isExclusiveReelLocked && (exoPlayer != null || !isImage)) {
            Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                val isPlayingOrReady = (exoPlayerState == androidx.media3.common.Player.STATE_READY) && hasRenderedFirstFrame

                // LAYER 1 (BOTTOM): Player View inside DoubleTapLikeBox
                if (exoPlayer != null && !isPlayerErrorFallback) {
                    DoubleTapLikeBox(
                        onDoubleTapLike = { offset ->
                            heartOffset = offset
                            showHeart = true
                            doubleTapTrigger++
                            onLike()
                        },
                        onSingleTap = {
                            if (isLongPress2x) {
                                isLongPress2x = false
                            } else {
                                isManuallyPaused = !isManuallyPaused
                            }
                        },
                        onLongPress = {
                            isLongPress2x = !isLongPress2x
                        },
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (isLongPress2x) {
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = Color.Black.copy(alpha = 0.72f),
                                modifier = Modifier
                                    .align(Alignment.TopCenter)
                                    .padding(top = 56.dp)
                                    .zIndex(25f)
                            ) {
                                Text(
                                    text = "⏩ 2x Speed Active (Tap or Hold to Reset)",
                                    color = Color.White,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                        }
                        // Ambient background for fitted/rotated videos without GPU blur stalls
                        val effectiveFitMode = if (hideOverlays || manualRotationDegrees % 180 != 0) "fit" else userFitMode
                        if (effectiveFitMode == "fit") {
                            val ambientImg = video.musicTrackImageUrl?.takeIf { it.isNotBlank() }
                                ?: video.user.avatarUrl.takeIf { it.isNotBlank() }
                            if (ambientImg != null) {
                                val ambientReq = remember(ambientImg) {
                                    com.example.utils.ExoPlayerUtils.buildFastPosterRequest(context, ambientImg, 120, 160)
                                }
                                AsyncImage(
                                    model = ambientReq,
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().alpha(0.30f)
                                )
                            } else {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(
                                            Brush.verticalGradient(
                                                listOf(
                                                    Color(0xFF181A26),
                                                    Color(0xFF0F1018),
                                                    Color(0xFF141622)
                                                )
                                            )
                                        )
                                )
                            }
                        }

                        val rotScale = if (manualRotationDegrees % 180 != 0) 0.5625f else 1f
                        AndroidView(
                            factory = { ctx ->
                                val initMode = if (effectiveFitMode == "zoom") {
                                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                } else {
                                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                                com.example.utils.ExoPlayerUtils.createTexturePlayerView(ctx, initMode).apply {
                                    player = exoPlayer
                                    isClickable = false
                                    isFocusable = false
                                    setOnTouchListener { _, _ -> false }
                                }
                            },
                            update = { playerView ->
                                val binding = Triple(video.id, effectiveReelMediaUrl, reelRetryAttempt)
                                if (playerView.player !== exoPlayer || playerView.tag != binding) {
                                    runCatching {
                                        if (playerView.tag != null && playerView.player === exoPlayer) playerView.player = null
                                        playerView.tag = binding
                                        playerView.player = exoPlayer
                                    }
                                    val attached = exoPlayer
                                    if (attached != null && !com.example.utils.ExoPlayerUtils.isPlayerReleased(attached) && attached.playbackState == androidx.media3.common.Player.STATE_READY && !hasRenderedFirstFrame && attached.videoSize.width > 0) {
                                        runCatching {
                                            attached.seekTo(com.example.utils.ExoPlayerUtils.safeGetPosition(attached))
                                        }
                                    }
                                }
                                val targetResizeMode = if (effectiveFitMode == "zoom") {
                                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                } else {
                                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                                }
                                val layoutKey = "$effectiveFitMode|$hideOverlays|$manualRotationDegrees|$detectedAspectRatio"
                                if (playerView.resizeMode != targetResizeMode || playerView.getTag(com.example.R.id.player_view) != layoutKey) {
                                    runCatching { playerView.resizeMode = targetResizeMode }
                                    playerView.setTag(com.example.R.id.player_view, layoutKey)
                                    playerView.post {
                                        if (playerView.isAttachedToWindow) {
                                            try {
                                                playerView.requestLayout()
                                                playerView.videoSurfaceView?.requestLayout()
                                                playerView.invalidate()
                                            } catch (_: Throwable) {}
                                        }
                                    }
                                }
                                if (!video.isFilterBaked) {
                                    runCatching {
                                        com.example.filters.InstagramFilterPipeline.applyVideoRenderFilter(
                                            playerView = playerView,
                                            filterId = video.filterId,
                                            intensity = video.filterIntensity
                                        )
                                    }
                                }
                            },
                            onRelease = { playerView ->
                                runCatching {
                                    playerView.removeCallbacks(null)
                                    playerView.tag = null
                                    playerView.player = null
                                }
                            },
                            modifier = Modifier
                                .fillMaxSize()
                                .graphicsLayer {
                                    rotationZ = manualRotationDegrees.toFloat()
                                    scaleX = rotScale
                                    scaleY = rotScale
                                }
                        )
                        com.example.filters.FilterEffectOverlay(
                            filterId = video.filterId,
                            intensity = video.filterIntensity,
                            isVideo = true,
                            isFilterBaked = video.isFilterBaked
                        )
                    }
                }

                // LAYER 2 (TOP): Thumbnail poster overlay while buffering
                if (!isPlayingOrReady || isPlayerErrorFallback) {
                    val effectiveThumbForPoster = reelVaultPayload?.thumbnailUrl?.takeIf { it.isNotBlank() }
                        ?: video.thumbnailUrl.ifBlank { video.blurredThumbnailUrl }
                    val primaryPoster = remember(effectiveReelMediaUrl, effectiveThumbForPoster) {
                        com.example.utils.ExoPlayerUtils.peekExtractedPosterUri(effectiveReelMediaUrl)
                            ?: com.example.utils.MediaResolver.resolveVideoPosterUrl(effectiveReelMediaUrl, effectiveThumbForPoster)
                                .ifBlank { com.example.utils.MediaResolver.resolveImageUrl(effectiveThumbForPoster) }
                    }
                    var primaryPosterFailed by remember(video.id, primaryPoster) {
                        mutableStateOf(false)
                    }
                    var extractedReelPoster by remember(video.id, effectiveReelMediaUrl, primaryPoster) {
                        mutableStateOf<String?>(null)
                    }
                    LaunchedEffect(video.id, effectiveReelMediaUrl, primaryPoster, primaryPosterFailed) {
                        if ((primaryPoster.isBlank() || primaryPosterFailed) && effectiveReelMediaUrl.isNotBlank() && extractedReelPoster.isNullOrBlank()) {
                            extractedReelPoster = com.example.utils.ExoPlayerUtils.getOrExtractRemoteVideoPoster(context, effectiveReelMediaUrl)
                        }
                    }
                    val resolvedPoster = remember(primaryPoster, primaryPosterFailed, extractedReelPoster, video.musicTrackImageUrl, video.user.avatarUrl, video.id) {
                        val effectivePrimary = if (primaryPosterFailed) "" else primaryPoster
                        effectivePrimary.ifBlank { extractedReelPoster.orEmpty() }.ifBlank {
                            video.musicTrackImageUrl?.takeIf { it.isNotBlank() }
                                ?: video.user.avatarUrl.ifBlank { "" }
                        }
                    }
                    var isPosterFailed by remember(resolvedPoster) { mutableStateOf(false) }
                    val posterRequest = remember(resolvedPoster) {
                        if (resolvedPoster.isBlank()) null
                        else com.example.utils.ExoPlayerUtils.buildFastPosterRequest(
                            context = context,
                            url = resolvedPoster,
                            widthPx = 720,
                            heightPx = 1280,
                            onError = {
                                if (!primaryPosterFailed && resolvedPoster == primaryPoster && primaryPoster.isNotBlank()) {
                                    primaryPosterFailed = true
                                } else {
                                    isPosterFailed = true
                                }
                            }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(
                                    colors = listOf(Color(0xFF171928), Color(0xFF0E1019), Color(0xFF1A1525))
                                )
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (posterRequest != null && !isPosterFailed) {
                            val reelPosterColorFilter = com.example.filters.rememberComposeFilterColorFilter(
                                filterId = video.filterId,
                                intensity = video.filterIntensity,
                                isFilterBaked = video.isFilterBaked
                            )
                            val posterFitMode = if (hideOverlays || manualRotationDegrees % 180 != 0) "fit" else userFitMode
                            coil.compose.AsyncImage(
                                model = posterRequest,
                                contentDescription = "Video Thumbnail",
                                contentScale = if (posterFitMode == "zoom") ContentScale.Crop else ContentScale.Fit,
                                colorFilter = reelPosterColorFilter,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        rotationZ = manualRotationDegrees.toFloat()
                                    }
                            )
                            com.example.filters.FilterEffectOverlay(
                                filterId = video.filterId,
                                intensity = video.filterIntensity,
                                isVideo = true,
                                isFilterBaked = video.isFilterBaked
                            )
                        }

                        if (isPlayerErrorFallback && !isReelAutoRetrying && !isResolvingReelVault && !isExclusiveReelLocked && effectiveReelMediaUrl.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.Black.copy(alpha = 0.78f))
                                    .clickable {
                                        com.example.utils.MediaResolver.clearDeadUrl(effectiveReelMediaUrl)
                                        com.example.utils.VideoCacheManager.evictFromCache(context, effectiveReelMediaUrl)
                                        com.example.utils.MediaResolver.extractGoogleDriveFileId(effectiveReelMediaUrl)?.let { fid ->
                                            com.example.utils.GoogleDrivePermissionRepairManager.repairPermissionAsync(fid)
                                        }
                                        releaseForRetry()
                                        reelAutoRetryCount = 0
                                        isReelAutoRetrying = false
                                        isPlayerErrorFallback = false
                                        reelRetryAttempt++
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = "Retry Video",
                                        tint = Color.White,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "Tap to retry video",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                }
                            }
                        } else if (isReelAutoRetrying || (isVisible && !hasRenderedFirstFrame)) {
                            ExclusiveSkeletonBox(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(0.35f),
                                cornerRadius = 0
                            )
                            com.example.ui.components.TikTokOrbitLoadingSpinner(
                                modifier = Modifier.align(Alignment.Center),
                                dotSize = 12.dp,
                                orbitRadius = 12.dp
                            )
                        }
                    }
                }
            }
        }
        


        if (showBombExplosion) {
            BombExplosionAnimation(
                offset = bombOffset,
                onFinished = { showBombExplosion = false }
            )
        }
        
        if (isManuallyPaused && !isExclusiveReelLocked) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(20f),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.offset(y = (-34).dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.40f))
                            .bounceClick()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                toggleSound()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isMuted) "Unmute" else "Mute",
                            tint = Color.White,
                            modifier = Modifier.size(19.dp)
                        )
                    }
                    Spacer(modifier = Modifier.height(14.dp))
                    Box(
                        modifier = Modifier
                            .size(66.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.40f))
                            .bounceClick()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                isManuallyPaused = false
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = SocialGlyphs.play,
                            contentDescription = "Play",
                            tint = Color.White,
                            modifier = Modifier.size(34.dp)
                        )
                    }
                }
            }
        }
        
        // 5-second Floating Hearts (Radially) Overlay
        if (showHeart) {
            FloatingHeartsOverlay(
                origin = heartOffset,
                onComplete = { showHeart = false }
            )
        }

        // Long Press 2x Speed Active Indicator
        if (isLongPress2x) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 16.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.Black.copy(alpha = 0.75f))
                    .padding(horizontal = 14.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.FastForward, contentDescription = null, tint = Color(0xFFFE2C55), modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("2x Speed Active", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                }
            }
        }

        // --- CREATOR GOLD BADGE FOR EXCLUSIVE REELS ---
        if (isExclusivePaidReel && isExclusiveReelUnlocked) {
            ExclusiveGoldBadge(
                label = if (isReelOwner) "Exclusive" else "Unlocked",
                priceInr = if (isReelOwner) effectiveReelPrice else null,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 56.dp, start = 14.dp)
            )
        }

        var wasReelLocked by remember(video.id) { mutableStateOf(isExclusiveReelLocked) }
        var showReelUnlockBurst by remember(video.id) { mutableStateOf(false) }
        LaunchedEffect(isExclusiveReelLocked) {
            if (wasReelLocked && !isExclusiveReelLocked && isExclusivePaidReel) {
                showReelUnlockBurst = true
                kotlinx.coroutines.delay(700)
                showReelUnlockBurst = false
            }
            wasReelLocked = isExclusiveReelLocked
        }

        ExclusiveUnlockRevealEffect(
            visible = showReelUnlockBurst,
            modifier = Modifier
                .fillMaxSize()
                .zIndex(26f)
        )

        // --- EXCLUSIVE PAID REEL BLURRED OVERLAY (SMOOTH UNBLUR ANIMATION) ---
        androidx.compose.animation.AnimatedVisibility(
            visible = isExclusiveReelLocked,
            enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
            exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(480)),
            modifier = Modifier
                .fillMaxSize()
                .zIndex(25f)
        ) {
            ExclusiveLockedOverlay(
                blurredPreviewUrl = lockedReelPreviewUrl,
                creatorUsername = video.user.username,
                creatorAvatarUrl = video.user.avatarUrl,
                teaserCaption = video.teaserCaption.ifBlank { video.description },
                priceInr = effectiveReelPrice,
                contentTypeLabel = "Exclusive Reel",
                purchaseStatus = reelPurchaseRec?.status,
                expiresAt = reelPurchaseRec?.expiresAt ?: 0L,
                onUnlockClick = { showReelUnlockSheet = true },
                onReportClick = { showReelReportDialog = true },
                modifier = Modifier.fillMaxSize()
            )
        }

        // --- INSTAGRAM SUBSCRIBER REEL PAYWALL OVERLAY (PRESERVED FOR SUBSCRIBER REELS) ---
        val curUserId = curReelViewerId
        val isAuthorReel = isReelOwner
        var hasSubscriberAccessReel by remember(video.id) {
            mutableStateOf(RepositoryManager.socialRepository.isSubscribedCached(curUserId, video.userId))
        }

        LaunchedEffect(video.id, curUserId) {
            if (isPremiumBlur && !isExclusivePaidReel && !isAuthorReel && curUserId.isNotEmpty()) {
                RepositoryManager.socialRepository.isSubscribedToCreator(curUserId, video.userId).collect { isSub ->
                    hasSubscriberAccessReel = isSub
                }
            }
        }

        val isUnlockedViaEntitlement = isExclusiveReelUnlocked

        if (isPremiumBlur && !isExclusivePaidReel && !isAuthorReel && !hasSubscriberAccessReel && !isUnlockedViaEntitlement) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF13111C).copy(alpha = 0.92f),
                    border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFF9C27B0).copy(alpha = 0.5f)),
                    shadowElevation = 16.dp,
                    modifier = Modifier
                        .fillMaxWidth(0.88f)
                        .padding(16.dp)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF9C27B0).copy(alpha = 0.25f),
                            border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFE040FB)),
                            modifier = Modifier.size(72.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Text("🔒", fontSize = 34.sp)
                            }
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            text = "Subscriber Exclusive Reel",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 19.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Reserved exclusively for VIP subscribers of @${video.user.username.ifEmpty { "Creator" }}.",
                            color = Color(0xFFC0C2D6),
                            fontSize = 13.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                            lineHeight = 18.sp
                        )
                        Spacer(modifier = Modifier.height(20.dp))
                        Button(
                            onClick = {
                                com.example.utils.SoundManager.playClickSound()
                                val effectivePrice = video.premiumPrice.takeIf { it > 0 } ?: 19.0
                                val intent = android.content.Intent(context, com.example.ui.SubscriptionActivity::class.java).apply {
                                    putExtra("creatorId", video.userId)
                                    putExtra("creatorName", video.user.username.ifEmpty { "Creator" })
                                    putExtra("contentId", video.id)
                                    putExtra("amount", String.format(java.util.Locale.US, "%.2f", effectivePrice))
                                    putExtra("purpose", "CREATOR_EXCLUSIVE")
                                }
                                try {
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    Toast.makeText(context, "Unable to open subscription checkout", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE040FB)),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp)
                        ) {
                            Text("Subscribe for ₹${video.premiumPrice.toInt().takeIf { it > 0 } ?: 19}/mo", fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White)
                        }
                    }
                }
            }
        }

        if (showReelUnlockSheet) {
            ExclusiveUnlockBottomSheet(
                contentId = video.id,
                contentType = "REEL",
                creatorId = video.userId,
                creatorUsername = video.user.username,
                creatorAvatarUrl = video.user.avatarUrl,
                title = video.description.ifBlank { "Exclusive Reel" },
                teaserCaption = video.teaserCaption,
                blurredThumbnailUrl = lockedReelPreviewUrl,
                priceInr = effectiveReelPrice,
                onDismiss = { showReelUnlockSheet = false },
                onUnlocked = { payload ->
                    if (payload != null) reelVaultPayload = payload
                    showReelUnlockSheet = false
                    isManuallyPaused = false
                    reelRetryAttempt++
                }
            )
        }

        if (showReelReportDialog) {
            ExclusiveReportDialog(
                contentId = video.id,
                contentType = "REEL",
                creatorId = video.userId,
                creatorUsername = video.user.username,
                onDismiss = { showReelReportDialog = false }
            )
        }

        // Remix / Duet Side-by-Side Preview Mode State
        var isRemixDuetSplitActive by remember(video.id) { mutableStateOf(false) }
        var showReelSpeedMenu by remember(video.id) { mutableStateOf(false) }

        if (isRemixDuetSplitActive && !isFullScreen && !isExclusiveReelLocked) {
            Box(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 104.dp, end = 16.dp)
                    .size(width = 112.dp, height = 168.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Color(0xFF14161E))
                    .border(1.5.dp, Color(0xFF0095F6), RoundedCornerShape(14.dp)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(Icons.Default.Videocam, contentDescription = null, tint = Color(0xFF0095F6), modifier = Modifier.size(28.dp))
                    Spacer(modifier = Modifier.height(6.dp))
                    Text("Remix / Duet", color = Color.White, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                    Text("Side-by-Side", color = Color.White.copy(alpha = 0.65f), fontSize = 9.5.sp)
                    Spacer(modifier = Modifier.height(8.dp))
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color(0xFF0095F6),
                        modifier = Modifier.clickable {
                            isRemixDuetSplitActive = false
                            onRemixClick()
                        }
                    ) {
                        Text("Record", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                    }
                }
                IconButton(
                    onClick = { isRemixDuetSplitActive = false },
                    modifier = Modifier.align(Alignment.TopEnd).size(22.dp)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close Duet", tint = Color.White, modifier = Modifier.size(13.dp))
                }
            }
        }

        // Floating Reel Playback Speed (0.3x - 3x), Auto-Captions (CC), & Remix/Duet Pill (Auto-hides after first swipe)
        // Clean Instagram Reels Viewport (no floating clutter pills over video - Speed/CC/Duet accessible via = menu)

        // Captions Overlay Box
        if (captionsEnabled && video.description.isNotBlank() && !isFullScreen && !isExclusiveReelLocked) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(bottom = 120.dp, start = 16.dp, end = 80.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .background(Color.Black.copy(alpha = 0.7f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .clip(RoundedCornerShape(3.dp))
                            .background(Color.White.copy(alpha = 0.25f))
                            .padding(horizontal = 4.dp, vertical = 2.dp)
                    ) {
                        Text("CC", color = Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = video.description,
                        color = Color.White,
                        fontSize = 12.sp,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }

        // Overlay UI with clicks
        VideoOverlay(
            video = video,
            isVisible = isVisible,
            hideOverlays = hideOverlays,
            doubleTapTrigger = doubleTapTrigger,
            isAudioPlaying = canPlay && !isMuted && !isExclusiveReelLocked,
            isExclusiveLocked = isExclusivePaidReel && !isExclusiveReelUnlocked,
            onUnlockExclusiveClick = { showReelUnlockSheet = true },
            onLike = {
                if (!video.isLiked) {
                    bombOffset = androidx.compose.ui.geometry.Offset.Zero
                    showBombExplosion = true
                }
                onLike()
            },
            onAvatarClick = onAvatarClick,
            onShareClick = onShareClick,
            onRepostClick = onRepostClick,
            onCommentClick = onCommentClick,
            onNavigateToWebView = onNavigateToWebView,
            onNavigateToMusic = onNavigateToMusic,
            onNotInterested = onNotInterested,
            onHideAccount = onHideAccount,
            onDeleteVideo = onDeleteVideo,
            onRemixClick = onRemixClick,
            onUserMentionClick = onUserMentionClick,
            onSeekToMs = { targetMs ->
                exoPlayer?.seekTo(targetMs)
                audioPlayer?.let { musicPlayer ->
                    musicPlayer.seekTo(musicPosition(targetMs, musicPlayer.duration))
                }
            },
            isFitMode = userFitMode == "fit",
            onToggleFitMode = {
                userFitMode = if (userFitMode == "fit") "zoom" else "fit"
            },
            rotationDegrees = manualRotationDegrees,
            onRotateVideo = {
                manualRotationDegrees = (manualRotationDegrees + 90) % 360
                if (manualRotationDegrees % 180 != 0) userFitMode = "fit"
            },
            showFitPill = detectedAspectRatio >= 0.72f || userFitMode == "fit" || manualRotationDegrees != 0
        )

        val reelProgressBottom = (if (hideOverlays) 0.dp else WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 74.dp).coerceAtLeast(0.dp)
        val activeReelPlayer = exoPlayer
        if (activeReelPlayer != null && isVisible && !isImage && !isExclusiveReelLocked) {
            TrackRetention(player = activeReelPlayer, id = video.id, author = video.userId)
            FeedTimeline(
                player = activeReelPlayer,
                paused = isManuallyPaused && !hideOverlays,
                music = audioPlayer,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = reelProgressBottom)
                    .zIndex(22f)
            )
        }
    }
}

@Composable
fun TopNavigation(
    viewModel: VideoViewModel,
    onSearchClick: () -> Unit,
    onCameraClick: () -> Unit = {},
    onNavigate: (String) -> Unit = {},
    onMonetizationClick: () -> Unit = {},
    onTemplatesClick: () -> Unit = {},
    isEarnVisible: Boolean = true
) {
    val context = LocalContext.current
    val feedType by viewModel.feedType.collectAsStateWithLifecycle()
    var showReelsDropdown by remember { mutableStateOf(false) }
    var showReelsTopicsEditor by remember { mutableStateOf(false) }
    if (showReelsTopicsEditor) {
        TopicEditor(
            uid = RepositoryManager.getCurrentUserId(),
            dismiss = { showReelsTopicsEditor = false }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .padding(top = 12.dp)
    ) {
        // Left: + Add icon
        Icon(
            imageVector = Icons.Default.Add,
            contentDescription = "Add",
            tint = Color.White,
            modifier = Modifier
                .size(32.dp)
                .align(Alignment.CenterStart)
                .bounceClick()
                .clickable {
                    com.example.utils.SoundManager.playClickSound()
                    onCameraClick()
                }
        )

        // Center: Reels and Friends Tab Switcher
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.align(Alignment.Center)
        ) {
            // Reels Tab with Dropdown
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .bounceClick()
                        .clip(RoundedCornerShape(8.dp))
                        .clickable {
                            com.example.utils.SoundManager.playClickSound()
                            if (feedType != VideoViewModel.FeedType.FOR_YOU && feedType != VideoViewModel.FeedType.FOLLOWING) {
                                viewModel.setFeedType(VideoViewModel.FeedType.FOR_YOU)
                            } else {
                                showReelsDropdown = true
                            }
                        }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                ) {
                    val isReelsActive = feedType == VideoViewModel.FeedType.FOR_YOU || feedType == VideoViewModel.FeedType.FOLLOWING
                    Text(
                        text = if (feedType == VideoViewModel.FeedType.FOLLOWING) "Following" else "Reels",
                        color = if (isReelsActive) Color.White else Color.White.copy(alpha = 0.65f),
                        fontWeight = FontWeight.Bold,
                        fontSize = if (isReelsActive) 23.sp else 19.sp,
                        style = androidx.compose.ui.text.TextStyle(
                            shadow = androidx.compose.ui.graphics.Shadow(
                                color = Color.Black.copy(alpha = 0.6f),
                                offset = androidx.compose.ui.geometry.Offset(1f, 1f),
                                blurRadius = 4f
                            )
                        )
                    )
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Dropdown",
                        tint = if (isReelsActive) Color.White else Color.White.copy(alpha = 0.65f),
                        modifier = Modifier
                            .size(24.dp)
                            .padding(start = 2.dp)
                            .clickable {
                                com.example.utils.SoundManager.playClickSound()
                                showReelsDropdown = true
                            }
                    )
                }

                DropdownMenu(
                    expanded = showReelsDropdown,
                    onDismissRequest = { showReelsDropdown = false },
                    modifier = Modifier
                        .background(Color(0xFF1E1E1E), RoundedCornerShape(14.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.15f), RoundedCornerShape(14.dp))
                ) {
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.Explore,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("For You", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                }
                                if (feedType == VideoViewModel.FeedType.FOR_YOU) {
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color(0xFF00E676),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        onClick = {
                            com.example.utils.SoundManager.playClickSound()
                            showReelsDropdown = false
                            viewModel.setFeedType(VideoViewModel.FeedType.FOR_YOU)
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.PersonPin,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Following", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                }
                                if (feedType == VideoViewModel.FeedType.FOLLOWING) {
                                    Spacer(modifier = Modifier.width(16.dp))
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color(0xFF00E676),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                        },
                        onClick = {
                            com.example.utils.SoundManager.playClickSound()
                            showReelsDropdown = false
                            viewModel.setFeedType(VideoViewModel.FeedType.FOLLOWING)
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.LocationOn,
                                        contentDescription = null,
                                        tint = Color(0xFFFFD700),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(10.dp))
                                    Text("Explore Nearby on Map", color = Color(0xFFFFD700), fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                            }
                        },
                        onClick = {
                            com.example.utils.SoundManager.playClickSound()
                            showReelsDropdown = false
                            GlobalState.pendingDeepLinkRoute.value = "world_map"
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.AutoAwesomeMosaic,
                                    contentDescription = null,
                                    tint = Color(0xFFEE1D52),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Video Templates", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                        },
                        onClick = {
                            com.example.utils.SoundManager.playClickSound()
                            showReelsDropdown = false
                            onTemplatesClick()
                        }
                    )
                    DropdownMenuItem(
                        text = {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.Tune,
                                    contentDescription = null,
                                    tint = Color(0xFF38BDF8),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Text("Topics & Interests", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                            }
                        },
                        onClick = {
                            com.example.utils.SoundManager.playClickSound()
                            showReelsDropdown = false
                            showReelsTopicsEditor = true
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.width(20.dp))

            // Friends Tab with Overlapping Mini Friend Avatars
            val allVideos by viewModel.videos.collectAsStateWithLifecycle()
            val miniFriendAvatars = remember(allVideos) {
                allVideos.mapNotNull { it.user.avatarUrl.takeIf { url -> url.isNotBlank() } }.distinct().take(3)
            }
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .bounceClick()
                    .clip(RoundedCornerShape(8.dp))
                    .clickable {
                        com.example.utils.SoundManager.playClickSound()
                        viewModel.setFeedType(VideoViewModel.FeedType.COMMUNITY)
                    }
                    .padding(horizontal = 4.dp, vertical = 2.dp)
            ) {
                val isFriendsActive = feedType == VideoViewModel.FeedType.COMMUNITY
                Text(
                    text = "Friends",
                    color = if (isFriendsActive) Color.White else Color.White.copy(alpha = 0.65f),
                    fontWeight = FontWeight.Bold,
                    fontSize = if (isFriendsActive) 22.sp else 18.sp,
                    style = androidx.compose.ui.text.TextStyle(
                        shadow = androidx.compose.ui.graphics.Shadow(
                            color = Color.Black.copy(alpha = 0.6f),
                            offset = androidx.compose.ui.geometry.Offset(1f, 1f),
                            blurRadius = 4f
                        )
                    )
                )
                if (miniFriendAvatars.isNotEmpty()) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Box(contentAlignment = Alignment.CenterStart) {
                        miniFriendAvatars.take(3).forEachIndexed { idx, avatarUrl ->
                            AsyncImage(
                                model = avatarUrl,
                                contentDescription = "Friend Avatar",
                                modifier = Modifier
                                    .padding(start = (idx * 11).dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .border(1.2.dp, Color.White, CircleShape),
                                contentScale = ContentScale.Crop
                            )
                        }
                    }
                }
            }
        }

        // Right: Creator Monetization Studio Button (Facebook style)
        androidx.compose.animation.AnimatedVisibility(
            visible = isEarnVisible,
            modifier = Modifier.align(Alignment.CenterEnd),
            enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.8f),
            exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.scaleOut(targetScale = 0.8f)
        ) {
            Surface(
                modifier = Modifier
                    .bounceClick()
                    .clickable {
                        com.example.utils.SoundManager.playClickSound()
                        onMonetizationClick()
                    },
                shape = RoundedCornerShape(20.dp),
                color = Color(0xFF1877F2).copy(alpha = 0.85f),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.35f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.MonetizationOn,
                        contentDescription = "Creator Monetization",
                        tint = Color(0xFFFFD700),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Earn",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            }
        }
    }
}

@Composable
fun FriendsFeedEmptyState(
    viewModel: VideoViewModel,
    onNavigateToSearch: () -> Unit,
    onCameraClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var suggestedUsers by remember { mutableStateOf<List<User>>(emptyList()) }
    var isLoadingSuggestions by remember { mutableStateOf(true) }
    val followedUserIds = remember { mutableStateListOf<String>() }

    LaunchedEffect(Unit) {
        isLoadingSuggestions = true
        try {
            val users = RepositoryManager.socialRepository.getSuggestedUsers(10)
            suggestedUsers = users
        } catch (e: Exception) {
            e.printStackTrace()
        } finally {
            isLoadingSuggestions = false
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
            .padding(top = 64.dp, bottom = 80.dp)
            .padding(horizontal = 20.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Top
    ) {
        Spacer(modifier = Modifier.height(16.dp))

        // Friends Badge Icon
        Box(
            modifier = Modifier
                .size(76.dp)
                .background(
                    Brush.radialGradient(
                        listOf(Color(0xFF00E676).copy(alpha = 0.35f), Color(0xFF00C853).copy(alpha = 0.05f), Color.Transparent)
                    ),
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
            Box(
                modifier = Modifier
                    .size(54.dp)
                    .background(Color(0xFF1E1E1E), CircleShape)
                    .border(1.5.dp, Color(0xFF00E676).copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.People,
                    contentDescription = null,
                    tint = Color(0xFF00E676),
                    modifier = Modifier.size(28.dp)
                )
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Text(
            text = "You're all caught up",
            color = MaterialTheme.colorScheme.onBackground,
            fontSize = 20.sp,
            fontWeight = FontWeight.Bold
        )

        Spacer(modifier = Modifier.height(6.dp))

        Text(
            text = "You're all caught up with reels your friends are into.",
            color = Color.Gray,
            fontSize = 13.5.sp,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            lineHeight = 19.sp,
            modifier = Modifier.padding(horizontal = 16.dp)
        )

        Spacer(modifier = Modifier.height(14.dp))

        OutlinedButton(
            onClick = { viewModel.setFeedType(VideoViewModel.FeedType.FOR_YOU) },
            shape = RoundedCornerShape(12.dp)
        ) {
            Text("See more reels", fontWeight = FontWeight.Bold, fontSize = 13.sp)
        }

        Spacer(modifier = Modifier.height(16.dp))

        // Quick action buttons
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Button(
                onClick = {
                    com.example.utils.SoundManager.playClickSound()
                    onNavigateToSearch()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant,
                    contentColor = MaterialTheme.colorScheme.onSurfaceVariant
                ),
                modifier = Modifier.weight(1f).height(44.dp)
            ) {
                Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Find Friends", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            }

            Button(
                onClick = {
                    com.example.utils.SoundManager.playClickSound()
                    onCameraClick()
                },
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFEE1D52),
                    contentColor = Color.White
                ),
                modifier = Modifier.weight(1f).height(44.dp)
            ) {
                Icon(Icons.Default.VideoCall, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Post Reel", fontSize = 13.sp, fontWeight = FontWeight.Bold)
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        // Suggested Friends header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "Suggested For You",
                color = MaterialTheme.colorScheme.onBackground,
                fontSize = 15.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Explore",
                color = Color(0xFF00E676),
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.clickable {
                    com.example.utils.SoundManager.playClickSound()
                    onNavigateToSearch()
                }
            )
        }

        Spacer(modifier = Modifier.height(12.dp))

        if (isLoadingSuggestions) {
            Box(modifier = Modifier.fillMaxWidth().height(100.dp), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = Color(0xFF00E676), modifier = Modifier.size(24.dp), strokeWidth = 2.dp)
            }
        } else if (suggestedUsers.isNotEmpty()) {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                suggestedUsers.forEach { user ->
                    val isFollowed = followedUserIds.contains(user.id)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(
                                MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                RoundedCornerShape(14.dp)
                            )
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        coil.compose.AsyncImage(
                            model = user.avatarUrl.ifEmpty { "https://api.dicebear.com/7.x/avataaars/png?seed=${user.id}" },
                            contentDescription = user.username,
                            modifier = Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .border(1.dp, Color.White.copy(alpha = 0.2f), CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = user.username,
                                    color = MaterialTheme.colorScheme.onBackground,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                                if (user.isVerified) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Verified",
                                        tint = Color(0xFF1DA1F2),
                                        modifier = Modifier.size(13.dp)
                                    )
                                }
                            }
                            Text(
                                text = if (user.bio.isNotBlank()) user.bio else "Suggested creator",
                                color = Color.Gray,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        IconButton(
                            onClick = {
                                com.example.utils.SoundManager.playClickSound()
                                scope.launch {
                                    RepositoryManager.socialRepository.dismissSuggestion(user.id)
                                    suggestedUsers = suggestedUsers.filter { it.id != user.id }
                                }
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.Default.Close,
                                contentDescription = "Dismiss",
                                tint = Color.Gray,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(4.dp))
                        Button(
                            onClick = {
                                com.example.utils.SoundManager.playClickSound()
                                val myId = RepositoryManager.getCurrentUserId()
                                if (myId.isNotEmpty()) {
                                    scope.launch {
                                        try {
                                            if (isFollowed) {
                                                followedUserIds.remove(user.id)
                                                RepositoryManager.socialRepository.unfollowUser(myId, user.id)
                                            } else {
                                                followedUserIds.add(user.id)
                                                RepositoryManager.socialRepository.followUser(myId, user.id)
                                                viewModel.refreshVideos()
                                            }
                                        } catch (ce: kotlinx.coroutines.CancellationException) {
                                            throw ce
                                        } catch (_: Exception) {
                                            if (isFollowed) {
                                                if (!followedUserIds.contains(user.id)) followedUserIds.add(user.id)
                                            } else {
                                                followedUserIds.remove(user.id)
                                            }
                                            Toast.makeText(context, "Couldn't update follow status. Try again.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (isFollowed) Color.DarkGray else Color(0xFF00E676),
                                contentColor = if (isFollowed) Color.White else Color.Black
                            ),
                            shape = RoundedCornerShape(10.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                            modifier = Modifier.height(34.dp)
                        ) {
                            Text(
                                text = if (isFollowed) "Following" else "Follow",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold
                            )
                        }
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(20.dp))

        TextButton(
            onClick = {
                com.example.utils.SoundManager.playClickSound()
                viewModel.setFeedType(VideoViewModel.FeedType.FOR_YOU)
            }
        ) {
            Text("Switch to For You Reels", color = Color(0xFFEE1D52), fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
fun VideoOverlay(
    video: Video,
    isVisible: Boolean = true,
    hideOverlays: Boolean = false,
    doubleTapTrigger: Int = 0,
    isAudioPlaying: Boolean = true,
    isExclusiveLocked: Boolean = false,
    onUnlockExclusiveClick: () -> Unit = {},
    onLike: () -> Unit,
    onAvatarClick: () -> Unit,
    onShareClick: () -> Unit,
    onRepostClick: () -> Unit,
    onShowHeart: () -> Unit = {},
    onNavigateToMusic: (String, String, String, String) -> Unit = { _, _, _, _ -> },

    onCommentClick: () -> Unit = {},
    onShowLikesList: () -> Unit = {},
    onNavigateToWebView: (String) -> Unit = {},
    onNavigateToHashtag: (String) -> Unit = {},
    onNotInterested: () -> Unit = {},
    onHideAccount: () -> Unit = {},
    onDeleteVideo: () -> Unit = {},
    onRemixClick: () -> Unit = {},
    onUserMentionClick: (com.example.model.User) -> Unit = {},
    onSeekToMs: (Long) -> Unit = {},
    isFitMode: Boolean = false,
    onToggleFitMode: () -> Unit = {},
    rotationDegrees: Int = 0,
    onRotateVideo: () -> Unit = {},
    showFitPill: Boolean = false
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isFullScreen by com.example.utils.ReelsPreferencesManager.isFullScreen.collectAsStateWithLifecycle()
    val isSoundEnabled by com.example.utils.GlobalFeedAudioState.isSoundEnabled.collectAsStateWithLifecycle()
    val isMuted = !isSoundEnabled
    val toggleSound: () -> Unit = {
        com.example.utils.GlobalFeedAudioState.toggleSound()
        com.example.utils.SoundManager.playClickSound()
    }
    var currentUserId by remember { mutableStateOf("") }
    var isRealUser by remember { mutableStateOf(false) }
    var isSaved by remember(video.id) { mutableStateOf(false) }
    var showCollaboratorsDialog by remember { mutableStateOf(false) }
    var showMoreOptionsDialog by remember { mutableStateOf(false) }
    var showTrialReelSheet by remember { mutableStateOf(false) }
    var showAddYoursSheet by remember { mutableStateOf(false) }
    var dragOffsetX by remember { mutableStateOf(0f) }
    var dragOffsetY by remember { mutableStateOf(0f) }

    var localCollabInviteStatus by remember(video.id) {
        mutableStateOf(if (video.pendingCollaboratorIds.contains(currentUserId)) "PENDING" else "NONE")
    }
    var isCollabAcceptedLocally by remember(video.id) {
        mutableStateOf(video.collaboratorIds.contains(currentUserId))
    }

    LaunchedEffect(Unit) {
        currentUserId = RepositoryManager.getCurrentUserId()
        isRealUser = RepositoryManager.isRealUserLoggedIn()
        if (currentUserId.isNotEmpty() && video.pendingCollaboratorIds.contains(currentUserId)) {
            localCollabInviteStatus = "PENDING"
        }
        if (currentUserId.isNotEmpty() && video.collaboratorIds.contains(currentUserId)) {
            isCollabAcceptedLocally = true
        }
    }

    val isFollowingFlow = remember(currentUserId, video.userId) {
        if (currentUserId.isNotEmpty() && video.userId.isNotEmpty()) {
            RepositoryManager.socialRepository.isFollowing(currentUserId, video.userId)
        } else {
            kotlinx.coroutines.flow.flowOf(false)
        }
    }
    val isFollowingStream by isFollowingFlow.collectAsStateWithLifecycle(initialValue = false)
    
    var isFollowing by remember(isFollowingStream) { mutableStateOf(isFollowingStream) }

    var realTimeLikesCount by remember { mutableIntStateOf(video.likesCount) }
    var realTimeCommentsCount by remember { mutableIntStateOf(video.commentsCount) }
    var realTimeRepostsCount by remember { mutableIntStateOf(0) }
    var realTimeSharesCount by remember { mutableIntStateOf(0) }
    var realTimeSavesCount by remember { mutableIntStateOf(0) }
    var recentReposterAvatars by remember { mutableStateOf<List<String>>(emptyList()) }
    var isRealTimeLiked by remember { mutableStateOf(video.isLiked) }
    
    LaunchedEffect(video.isLiked) {
        isRealTimeLiked = video.isLiked
    }
    
    LaunchedEffect(doubleTapTrigger) {
        if (doubleTapTrigger > 0 && !isRealTimeLiked) {
            isRealTimeLiked = true
            realTimeLikesCount++
        }
    }
    
    var showReelGiftSheet by remember(video.id) { mutableStateOf(false) }
    var reelGiftBurst by remember(video.id) { mutableStateOf<ContentGiftBurstEvent?>(null) }
    var isReelRepostedLocal by remember(video.id, video.isReposted) { mutableStateOf(video.isReposted) }
    var localRepostNote by remember(video.id) { mutableStateOf(video.repostThought.orEmpty()) }
    var isRepostWriteInFlight by remember(video.id) { mutableStateOf(false) }
    var isLikeWriteInFlight by remember(video.id) { mutableStateOf(false) }
    var showReelRepostPill by remember(video.id) { mutableStateOf(false) }
    var showRepostThoughtOverlay by remember(video.id) { mutableStateOf(false) }
    val currentUserRealtime by com.example.model.RepositoryManager.currentUserState.collectAsStateWithLifecycle()

    LaunchedEffect(video.id, isVisible, currentUserId) {
        if (!isVisible) return@LaunchedEffect
        kotlinx.coroutines.delay(250)
        try {
            val db = com.google.firebase.firestore.FirebaseFirestore.getInstance()
            val doc = db.collection("posts").document(video.id).get().await()
            if (doc != null && doc.exists()) {
                val fbPost = doc.toObject(com.example.model.FirebasePost::class.java)
                if (fbPost != null) {
                    realTimeLikesCount = fbPost.likesCount
                    realTimeCommentsCount = fbPost.commentsCount
                    realTimeRepostsCount = fbPost.repostsCount
                    realTimeSharesCount = fbPost.sharesCount
                    realTimeSavesCount = fbPost.savesCount
                    if (currentUserId.isNotEmpty() && !isRepostWriteInFlight) {
                        val savedRec = RepositoryManager.socialRepository.getSavedRepostRecord(video.id, currentUserId)
                        isReelRepostedLocal = savedRec.isReposted
                        video.isReposted = savedRec.isReposted
                        localRepostNote = if (savedRec.isReposted) savedRec.note else ""
                        video.repostThought = localRepostNote.ifBlank { null }
                    }
                }
            }
        } catch (_: Exception) {}
    }

    val shadowStyle = androidx.compose.ui.text.TextStyle(
        shadow = androidx.compose.ui.graphics.Shadow(
            color = Color.Black.copy(alpha = 0.5f),
            offset = androidx.compose.ui.geometry.Offset(0.5f, 1f),
            blurRadius = 6f
        )
    )

    LaunchedEffect(showReelRepostPill) {
        if (showReelRepostPill) {
            kotlinx.coroutines.delay(com.example.ui.motion.SocialMotion.DurationRepostToastHoldMs)
            showReelRepostPill = false
        }
    }

    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val aboveFloatingNavBottom = navBarInset + 74.dp

    Box(
        modifier = Modifier
            .fillMaxSize()
    ) {
        if (!isFullScreen && !hideOverlays) {
            // Soft dark gradient behind bottom-left caption & rail
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.42f)
                    .align(Alignment.BottomCenter)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.62f))
                        )
                    )
            )

            // Bottom Left: Repost floating bubble (Screenshot 9), 44dp gradient-ring avatar, bold 15sp username, verified badge, FollowButton, 14sp caption
            Column(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth()
                    .padding(start = 16.dp, end = 72.dp, bottom = aboveFloatingNavBottom + 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                RepostBubbleAvatarBadge(
                    visible = isReelRepostedLocal && currentUserId.isNotEmpty(),
                    userId = currentUserId,
                    userAvatarUrl = currentUserRealtime?.avatarUrl ?: com.example.model.RepositoryManager.currentUserAvatar,
                    username = com.example.model.RepositoryManager.currentUsername,
                    thoughtNote = localRepostNote,
                    extraReposterUserIds = emptyList(),
                    postId = video.id,
                    onClick = {
                        if (isReelRepostedLocal && !isRepostWriteInFlight) {
                            showRepostThoughtOverlay = true
                        }
                    },
                    modifier = Modifier.padding(bottom = 2.dp)
                )
                if (showFitPill) {
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Surface(
                            onClick = { onToggleFitMode() },
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Black.copy(alpha = 0.52f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.30f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    imageVector = if (isFitMode) Icons.Default.Fullscreen else Icons.Default.FitScreen,
                                    contentDescription = if (isFitMode) "Fill screen" else "Fit frame",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (isFitMode) "Full" else "Fit",
                                    color = Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                        Surface(
                            onClick = { onRotateVideo() },
                            shape = RoundedCornerShape(10.dp),
                            color = Color.Black.copy(alpha = 0.52f),
                            border = BorderStroke(0.75.dp, Color.White.copy(alpha = 0.30f))
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.RotateRight,
                                    contentDescription = "Rotate video",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (rotationDegrees == 0) "Rotate" else "${rotationDegrees}°",
                                    color = Color.White,
                                    fontSize = 10.5.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    }
                }
                val attached = com.example.api.attachedPostAudioUrl(video.musicTrackUrl, video.musicTrack)
                val hasCustomTrack = attached != null
                Surface(
                    onClick = { onNavigateToMusic(video.id, video.musicTrack, attached.orEmpty(), video.user.username) },
                    enabled = !video.isExclusiveLockedEligible && !video.isTrialReel,
                    shape = RoundedCornerShape(10.dp),
                    color = Color.Black.copy(alpha = 0.45f),
                    border = BorderStroke(
                        0.75.dp,
                        if (hasCustomTrack) Color(0xFFFE2C55).copy(alpha = 0.7f) else Color.White.copy(alpha = 0.25f)
                    )
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)
                    ) {
                        ReelEqualizer(isAudioPlaying, if (hasCustomTrack) Color(0xFFFF638B) else Color.White)
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (hasCustomTrack) video.musicTrack.ifBlank { "Music" }.take(28) else "Original Audio",
                            color = Color.White,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
                if (!video.reposterUsername.isNullOrBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .background(Color.Black.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Default.Repeat, contentDescription = null, tint = Color.White, modifier = Modifier.size(14.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("${video.reposterUsername ?: "Someone"} reposted", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        if (!video.repostThought.isNullOrEmpty()) {
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(video.repostThought ?: "", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
                if (localCollabInviteStatus == "PENDING" && currentUserId.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Black.copy(alpha = 0.85f),
                        border = BorderStroke(1.dp, Color(0xFF69C9D0).copy(alpha = 0.8f)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 4.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.GroupAdd,
                                contentDescription = null,
                                tint = Color(0xFF69C9D0),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "@${video.user.username} invited you to collaborate",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Medium,
                                modifier = Modifier.weight(1f)
                            )
                            OutlinedButton(
                                onClick = {
                                    localCollabInviteStatus = "DECLINED"
                                    scope.launch {
                                        com.example.model.RepositoryManager.postRepository.declineCollaboration(video.id)
                                    }
                                },
                                shape = RoundedCornerShape(6.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("Decline", fontSize = 10.sp, color = Color.White)
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Button(
                                onClick = {
                                    localCollabInviteStatus = "ACCEPTED"
                                    isCollabAcceptedLocally = true
                                    scope.launch {
                                        com.example.model.RepositoryManager.postRepository.acceptCollaboration(video.id)
                                    }
                                },
                                shape = RoundedCornerShape(6.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52)),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 2.dp),
                                modifier = Modifier.height(28.dp)
                            ) {
                                Text("Accept", fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }
                }

                val avatarRingBrush = remember {
                    Brush.sweepGradient(
                        colors = listOf(
                            Color(0xFFFEDA75),
                            Color(0xFFFA7E1E),
                            Color(0xFFD62976),
                            Color(0xFF962FBF),
                            Color(0xFFFEDA75)
                        )
                    )
                }

                // User Row (44dp StoryAvatar — shows ring only if active story exists, bold 15sp username, verified badge, FollowButton)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    com.example.ui.components.StoryAvatar(
                        userId = video.userId,
                        size = 44.dp,
                        avatarUrl = video.user.avatarUrl,
                        username = video.user.username,
                        displayName = video.user.displayName,
                        onOpenProfile = {
                            if (video.collaborators.isNotEmpty() || isCollabAcceptedLocally) {
                                showCollaboratorsDialog = true
                            } else {
                                onAvatarClick()
                            }
                        }
                    )
                    Spacer(modifier = Modifier.width(10.dp))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .weight(1f, fill = false)
                            .bounceClick()
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (video.collaborators.isNotEmpty() || isCollabAcceptedLocally) {
                                    showCollaboratorsDialog = true
                                } else {
                                    onAvatarClick()
                                }
                            }
                    ) {

                        val displayUsername = remember(video.collaborators, isCollabAcceptedLocally) {
                            val names = video.collaborators.map { it.username }.toMutableList()
                            if (isCollabAcceptedLocally && video.collaborators.none { it.id == currentUserId }) {
                                names.add(0, "You")
                            }
                            if (names.isNotEmpty()) {
                                "${video.user.username} × ${names.joinToString(" × ")}"
                            } else {
                                video.user.username
                            }
                        }

                        Text(
                            text = displayUsername,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp,
                            style = shadowStyle,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        if (resolveActiveVerifiedState(video.user)) {
                            Spacer(modifier = Modifier.width(5.dp))
                            VerificationBadge(
                                user = video.user,
                                modifier = Modifier.size(16.dp),
                                showDialogOnClick = false
                            )
                        }
                    }

                    if (video.userId.isNotEmpty() && currentUserId != video.userId) {
                        Spacer(modifier = Modifier.width(10.dp))
                        FollowButton(
                            isFollowing = isFollowing,
                            onClick = {
                                if (!isRealUser) {
                                    Toast.makeText(context, "Please login first to follow users!", Toast.LENGTH_SHORT).show()
                                } else {
                                    scope.launch {
                                        val prev = isFollowing
                                        isFollowing = !prev
                                        try {
                                            if (!prev) {
                                                RepositoryManager.socialRepository.followUser(currentUserId, video.userId)
                                            } else {
                                                RepositoryManager.socialRepository.unfollowUser(currentUserId, video.userId)
                                            }
                                        } catch (_: Exception) {
                                            isFollowing = prev
                                        }
                                    }
                                }
                            }
                        )
                    }
                }

                // Caption (14sp white, max 2 lines with "…", tap to expand)
                var isCaptionExpanded by remember(video.id) { mutableStateOf(false) }
                val activeReelDescription = video.description
                if (activeReelDescription.isNotBlank()) {
                    val words = remember(activeReelDescription) { activeReelDescription.split(" ") }
                    val annotatedString = androidx.compose.ui.text.buildAnnotatedString {
                        words.forEachIndexed { index, word ->
                            if (word.startsWith("@") && word.length > 1) {
                                pushStringAnnotation(tag = "MENTION", annotation = word)
                                withStyle(style = androidx.compose.ui.text.SpanStyle(color = Color.White, fontWeight = FontWeight.SemiBold)) {
                                    append(word)
                                }
                                pop()
                            } else if (word.startsWith("#") && word.length > 1) {
                                pushStringAnnotation(tag = "HASHTAG", annotation = word)
                                withStyle(style = androidx.compose.ui.text.SpanStyle(color = Color.White.copy(alpha = 0.92f), fontWeight = FontWeight.SemiBold)) {
                                    append(word)
                                }
                                pop()
                            } else if (word.startsWith("http://") || word.startsWith("https://")) {
                                pushStringAnnotation(tag = "URL", annotation = word)
                                withStyle(style = androidx.compose.ui.text.SpanStyle(color = Color(0xFF93C5FD), fontWeight = FontWeight.Medium)) {
                                    append(word)
                                }
                                pop()
                            } else if (chapterMillis(word) != null) {
                                pushStringAnnotation(tag = "CHAPTER", annotation = chapterMillis(word).toString())
                                withStyle(style = androidx.compose.ui.text.SpanStyle(color = Color(0xFF63D2FF), fontWeight = FontWeight.SemiBold)) {
                                    append(word)
                                }
                                pop()
                            } else {
                                append(word)
                            }
                            if (index < words.lastIndex) append(" ")
                        }
                    }
                    Box(modifier = Modifier.animateContentSize()) {
                        androidx.compose.foundation.text.ClickableText(
                            text = annotatedString,
                            style = shadowStyle.merge(androidx.compose.ui.text.TextStyle(color = Color.White, fontSize = 14.sp, lineHeight = 19.sp)),
                            maxLines = if (isCaptionExpanded) Int.MAX_VALUE else 2,
                            overflow = TextOverflow.Ellipsis,
                            onClick = { offset ->
                                val mention = annotatedString.getStringAnnotations("MENTION", start = offset, end = offset).firstOrNull()
                                if (mention != null) {
                                    val username = mention.item.removePrefix("@").trim().lowercase()
                                    com.example.utils.SoundManager.playClickSound()
                                    scope.launch {
                                        try {
                                            val userDoc = com.example.model.RepositoryManager.firestore.collection("users")
                                                .whereEqualTo("username", username)
                                                .limit(1).get().await().documents.firstOrNull()
                                            if (userDoc != null) {
                                                val user = userDoc.toObject(com.example.model.User::class.java)
                                                if (user != null) {
                                                    onUserMentionClick(user.copy(id = userDoc.id))
                                                    return@launch
                                                }
                                            }
                                            onAvatarClick()
                                        } catch (_: Exception) {
                                            onAvatarClick()
                                        }
                                    }
                                    return@ClickableText
                                }
                                val hashtag = annotatedString.getStringAnnotations("HASHTAG", start = offset, end = offset).firstOrNull()
                                if (hashtag != null) {
                                    val tag = "#${hashtag.item.removePrefix("#")}"
                                    onNavigateToHashtag(tag)
                                    return@ClickableText
                                }
                                val urlAnn = annotatedString.getStringAnnotations("URL", start = offset, end = offset).firstOrNull()
                                if (urlAnn != null) {
                                    onNavigateToWebView(urlAnn.item)
                                    return@ClickableText
                                }
                                val chapterAnn = annotatedString.getStringAnnotations("CHAPTER", start = offset, end = offset).firstOrNull()
                                val chapterMs = chapterAnn?.item?.toLongOrNull()
                                if (chapterMs != null) {
                                    onSeekToMs(chapterMs)
                                    return@ClickableText
                                }
                                isCaptionExpanded = !isCaptionExpanded
                            }
                        )
                    }
                }
            }

            // Load bookmark state once visible
            LaunchedEffect(currentUserId, video.id, isVisible) {
                if (isVisible && currentUserId.isNotEmpty()) {
                    try {
                        val doc = com.example.model.RepositoryManager.firestore.collection("users")
                            .document(currentUserId)
                            .collection("savedPosts")
                            .document(video.id)
                            .get()
                            .await()
                        isSaved = doc.exists()
                    } catch (_: Exception) {}
                }
            }

            // Quick Emoji Comment & Instant Quick Share overlays
            var showQuickEmojiBar by remember(video.id) { mutableStateOf(false) }
            var showQuickShareBar by remember(video.id) { mutableStateOf(false) }
            var quickEmojiBurst by remember(video.id) { mutableStateOf<String?>(null) }

            QuickCommentEmojiBar(
                visible = showQuickEmojiBar,
                onEmojiSelected = { emoji ->
                    showQuickEmojiBar = false
                    if (!isRealUser || currentUserId.isEmpty()) {
                        Toast.makeText(context, "Please login first to comment!", Toast.LENGTH_SHORT).show()
                    } else {
                        quickEmojiBurst = "${emoji}|${System.nanoTime()}"
                        realTimeCommentsCount += 1
                        scope.launch {
                            try {
                                RepositoryManager.socialRepository.addComment(
                                    videoId = video.id,
                                    userId = currentUserId,
                                    content = emoji
                                )
                            } catch (_: Exception) {
                                realTimeCommentsCount = (realTimeCommentsCount - 1).coerceAtLeast(0)
                                Toast.makeText(context, "Couldn't post comment. Try again.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onDismiss = { showQuickEmojiBar = false },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 60.dp, bottom = aboveFloatingNavBottom + 185.dp)
            )

            QuickShareBar(
                visible = showQuickShareBar,
                video = video,
                currentUserId = currentUserId,
                onOpenFullShare = { onShareClick() },
                onDismiss = { showQuickShareBar = false },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 60.dp, bottom = aboveFloatingNavBottom + 88.dp)
            )

            FloatingEmojiBurstOverlay(
                emoji = quickEmojiBurst?.substringBefore('|'),
                burstId = quickEmojiBurst?.substringAfter('|', "0")?.toLongOrNull() ?: 0L,
                onFinished = { quickEmojiBurst = null },
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(220.dp)
            )

            // Right Side: ReelActionRail at bottom-end, end 8dp, just above the floating dark glass nav
            ReelActionRail(
                isLiked = isRealTimeLiked,
                likesCount = realTimeLikesCount,
                doubleTapTrigger = doubleTapTrigger,
                commentsCount = realTimeCommentsCount,
                isReposted = isReelRepostedLocal,
                repostsCount = realTimeRepostsCount.coerceAtLeast(video.repostsCount),
                isRepostBusy = isRepostWriteInFlight,
                sharesCount = realTimeSharesCount.coerceAtLeast(video.sharesCount),
                isSaved = isSaved,
                savesCount = realTimeSavesCount,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 7.dp, bottom = aboveFloatingNavBottom + 20.dp),
                onLikeClick = {
                    com.example.utils.SoundManager.playClickSound()
                    if (!isRealUser) {
                        Toast.makeText(context, "Please login first to like videos!", Toast.LENGTH_SHORT).show()
                    } else if (!isLikeWriteInFlight) {
                        isLikeWriteInFlight = true
                        val prevLiked = isRealTimeLiked
                        val prevCount = realTimeLikesCount
                        val nextLiked = !prevLiked
                        if (nextLiked) {
                            onShowHeart()
                        }
                        isRealTimeLiked = nextLiked
                        realTimeLikesCount = if (nextLiked) prevCount + 1 else (prevCount - 1).coerceAtLeast(0)
                        scope.launch {
                            try {
                                val actualLiked = com.example.model.RepositoryManager.socialRepository.toggleVideoLike(video.id, currentUserId)
                                isRealTimeLiked = actualLiked
                                video.isLiked = actualLiked
                                video.likesCount = realTimeLikesCount
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: Exception) {
                                isRealTimeLiked = prevLiked
                                realTimeLikesCount = prevCount
                                Toast.makeText(context, "Couldn't update like. Try again.", Toast.LENGTH_SHORT).show()
                            } finally {
                                isLikeWriteInFlight = false
                            }
                        }
                    }
                },
                onLikesCountClick = { onShowLikesList() },
                onCommentClick = {
                    showQuickEmojiBar = false
                    showQuickShareBar = false
                    triggerCrispMicroHaptic(context)
                    onCommentClick()
                },
                onCommentLongClick = {
                    showQuickShareBar = false
                    triggerCrispMicroHaptic(context)
                    showQuickEmojiBar = !showQuickEmojiBar
                },
                onRepostClick = {
                    com.example.utils.SoundManager.playClickSound()
                    if (!isRealUser || currentUserId.isEmpty()) {
                        Toast.makeText(context, "Please login first to repost videos!", Toast.LENGTH_SHORT).show()
                    } else if (isExclusiveLocked) {
                        Toast.makeText(context, "Unlock this exclusive reel first to repost", Toast.LENGTH_SHORT).show()
                        onUnlockExclusiveClick()
                    } else if (!isRepostWriteInFlight) {
                        isRepostWriteInFlight = true
                        scope.launch {
                            try {
                                val savedRecord = RepositoryManager.socialRepository.getSavedRepostRecord(video.id, currentUserId)
                                val action = com.example.model.RepostFlowHelper.decideRepostTapAction(savedRecord)
                                if (action == com.example.model.RepostTapAction.REMOVE_ONLY) {
                                    val removed = RepositoryManager.socialRepository.undoRepost(video.id, currentUserId)
                                    if (removed) {
                                        showRepostThoughtOverlay = false
                                        showReelRepostPill = false
                                        isReelRepostedLocal = false
                                        localRepostNote = ""
                                        realTimeRepostsCount = (realTimeRepostsCount - 1).coerceAtLeast(0)
                                        video.isReposted = false
                                        video.repostsCount = realTimeRepostsCount
                                        video.repostThought = null
                                        Toast.makeText(context, "Repost removed", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Couldn't remove repost. Try again.", Toast.LENGTH_SHORT).show()
                                    }
                                } else {
                                    val saved = RepositoryManager.socialRepository.repostContent(
                                        contentId = video.id,
                                        ownerUid = video.userId,
                                        contentType = "reel",
                                        note = "",
                                        currentUserId = currentUserId,
                                        currentUsername = RepositoryManager.currentUsername,
                                        currentUserAvatar = currentUserRealtime?.avatarUrl ?: RepositoryManager.currentUserAvatar
                                    )
                                    if (saved) {
                                        isReelRepostedLocal = true
                                        localRepostNote = ""
                                        realTimeRepostsCount += 1
                                        video.isReposted = true
                                        video.repostsCount = realTimeRepostsCount
                                        video.repostThought = null
                                        showReelRepostPill = false
                                        showRepostThoughtOverlay = true
                                        Toast.makeText(context, "Reposted", Toast.LENGTH_SHORT).show()
                                    } else {
                                        Toast.makeText(context, "Couldn't repost. Try again.", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: Exception) {
                                Toast.makeText(context, "Couldn't update repost. Try again.", Toast.LENGTH_SHORT).show()
                            } finally {
                                isRepostWriteInFlight = false
                            }
                        }
                    }
                },
                onShareClick = {
                    showQuickEmojiBar = false
                    if (isRealUser && currentUserId.isNotEmpty()) {
                        showQuickShareBar = !showQuickShareBar
                    } else {
                        onShareClick()
                    }
                },
                onSaveClick = {
                    triggerCrispMicroHaptic(context)
                    if (!isRealUser) {
                        Toast.makeText(context, "Please login first to save videos!", Toast.LENGTH_SHORT).show()
                    } else {
                        val initialSaved = isSaved
                        val prevSavesCount = realTimeSavesCount
                        isSaved = !initialSaved
                        realTimeSavesCount = if (initialSaved) (prevSavesCount - 1).coerceAtLeast(0) else (prevSavesCount + 1)
                        scope.launch {
                            try {
                                val result = com.example.model.RepositoryManager.socialRepository.toggleSave(currentUserId, video.id)
                                isSaved = result
                                Toast.makeText(
                                    context,
                                    if (result) "Saved to your profile" else "Removed from saved",
                                    Toast.LENGTH_SHORT
                                ).show()
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: Exception) {
                                isSaved = initialSaved
                                realTimeSavesCount = prevSavesCount
                                Toast.makeText(context, "Couldn't update saved item. Try again.", Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                },
                onMoreClick = { showMoreOptionsDialog = true },
                onGiftClick = if (currentUserId.isNotEmpty() && currentUserId != video.userId) {
                    {
                        triggerCrispMicroHaptic(context)
                        if (!isRealUser) {
                            Toast.makeText(context, "Please login first to send gifts!", Toast.LENGTH_SHORT).show()
                        } else {
                            showReelGiftSheet = true
                        }
                    }
                } else null
            )
        }

        // Fixed overlay Repost Toast positioned above the bottom nav (never affects layout flow)
        if (showReelRepostPill) {
            RepostFloatingPill(
                visible = true,
                userAvatarUrl = currentUserRealtime?.avatarUrl ?: com.example.model.RepositoryManager.currentUserAvatar,
                onAddThoughtClick = {
                    showReelRepostPill = false
                    showRepostThoughtOverlay = true
                },
                onUndoClick = {
                    showReelRepostPill = false
                    isReelRepostedLocal = false
                    localRepostNote = ""
                    realTimeRepostsCount = (realTimeRepostsCount - 1).coerceAtLeast(0)
                    video.isReposted = false
                    video.repostsCount = realTimeRepostsCount
                    if (currentUserId.isNotEmpty()) {
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                RepositoryManager.socialRepository.undoRepost(video.id, currentUserId)
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: Exception) {}
                        }
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 18.dp)
            )
        }

        // Screenshot 11: In-Reel Repost Thought Overlay (Add thought / emoji / Save / Delete)
        if (showRepostThoughtOverlay && isReelRepostedLocal) {
            RepostNoteOverlay(
                userId = currentUserId,
                userAvatarUrl = currentUserRealtime?.avatarUrl ?: com.example.model.RepositoryManager.currentUserAvatar,
                username = com.example.model.RepositoryManager.currentUsername,
                initialNote = localRepostNote,
                onDismiss = { showRepostThoughtOverlay = false },
                onEmojiPicked = { chosenNote ->
                    localRepostNote = chosenNote
                    video.repostThought = chosenNote
                    scope.launch {
                        try {
                            RepositoryManager.socialRepository.updateRepostNote(video.id, currentUserId, chosenNote)
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (_: Exception) {}
                    }
                },
                onSaveNote = { updatedNote ->
                    val finalNote = updatedNote.trim()
                    localRepostNote = finalNote
                    video.repostThought = finalNote.ifBlank { null }
                    showRepostThoughtOverlay = false
                    if (!isRepostWriteInFlight) {
                        isRepostWriteInFlight = true
                        scope.launch {
                            try {
                                RepositoryManager.socialRepository.updateRepostNote(video.id, currentUserId, finalNote)
                            } finally {
                                isRepostWriteInFlight = false
                            }
                        }
                    }
                },
                onDeleteRepost = {
                    if (currentUserId.isNotEmpty() && !isRepostWriteInFlight) {
                        isRepostWriteInFlight = true
                        scope.launch {
                            try {
                                val removed = RepositoryManager.socialRepository.undoRepost(video.id, currentUserId)
                                if (removed) {
                                    showRepostThoughtOverlay = false
                                    showReelRepostPill = false
                                    isReelRepostedLocal = false
                                    localRepostNote = ""
                                    realTimeRepostsCount = (realTimeRepostsCount - 1).coerceAtLeast(0)
                                    video.isReposted = false
                                    video.repostsCount = realTimeRepostsCount
                                    video.repostThought = null
                                }
                            } finally {
                                isRepostWriteInFlight = false
                            }
                        }
                    } else {
                        showRepostThoughtOverlay = false
                    }
                }
            )
        }

        // Full-Screen Animated Super-Gift Burst Overlay on Reel
        AnimatedGiftBurstOverlay(
            event = reelGiftBurst,
            onFinished = { reelGiftBurst = null },
            modifier = Modifier.fillMaxSize()
        )

        if (showReelGiftSheet) {
            CreatorGiftBottomSheet(
                creatorId = video.userId,
                creatorUsername = video.user.username.ifBlank { "Creator" },
                contentId = video.id,
                contentType = "REEL",
                onDismiss = { showReelGiftSheet = false },
                onGiftSent = { ev -> reelGiftBurst = ev }
            )
        }
    }

    if (showMoreOptionsDialog) {
        ReelsOptionsBottomSheet(
            video = video,
            currentUserId = currentUserId,
            isRealUser = isRealUser,
            isMuted = isMuted,
            onToggleMute = { toggleSound() },
            onDismiss = { showMoreOptionsDialog = false },
            onShareClick = onShareClick,
            onSaveToggle = {
                val initialSaved = isSaved
                val prevSavesCount = realTimeSavesCount
                isSaved = !initialSaved
                realTimeSavesCount = if (initialSaved) (prevSavesCount - 1).coerceAtLeast(0) else (prevSavesCount + 1)
                scope.launch {
                    try {
                        val result = com.example.model.RepositoryManager.socialRepository.toggleSave(currentUserId, video.id)
                        isSaved = result
                    } catch (ce: kotlinx.coroutines.CancellationException) {
                        throw ce
                    } catch (_: Exception) {
                        isSaved = initialSaved
                        realTimeSavesCount = prevSavesCount
                        Toast.makeText(context, "Couldn't update saved item. Try again.", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            onNotInterested = {
                onNotInterested()
                showMoreOptionsDialog = false
            },
            onHideAccount = {
                onHideAccount()
                showMoreOptionsDialog = false
            },
            onDeleteVideo = {
                onDeleteVideo()
                showMoreOptionsDialog = false
            },
            onNavigateToProfile = { onAvatarClick() },
            onRemixClick = {
                onRemixClick()
                showMoreOptionsDialog = false
            },
            isFitMode = isFitMode,
            onToggleFitMode = onToggleFitMode,
            rotationDegrees = rotationDegrees,
            onRotateVideo = onRotateVideo,
            onSendGift = {
                if (!isRealUser || currentUserId.isEmpty()) {
                    Toast.makeText(context, "Please login first to send gifts!", Toast.LENGTH_SHORT).show()
                } else {
                    showReelGiftSheet = true
                }
            }
        )
    }

    if (showCollaboratorsDialog) {
        androidx.compose.material3.ModalBottomSheet(
            onDismissRequest = { showCollaboratorsDialog = false },
            containerColor = Color(0xFF1E1E1E),
            scrimColor = Color.Transparent,
            dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 32.dp)
            ) {
                Text(
                    text = "Collaborators",
                    color = androidx.compose.ui.graphics.Color.White,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(16.dp).align(Alignment.CenterHorizontally)
                )
                
                val allAuthors = listOf(video.user) + video.collaborators
                LazyColumn(modifier = Modifier.fillMaxWidth()) {
                    items(allAuthors) { author ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .bounceClick().clickable {
                                    showCollaboratorsDialog = false
                                    if (author.id == video.user.id) onAvatarClick()
                                }
                                .padding(horizontal = 16.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = author.avatarUrl,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(48.dp)
                                    .clip(CircleShape)
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        text = author.username,
                                        color = androidx.compose.ui.graphics.Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp
                                    )
                                    if (author.isVerified) {
                                        Spacer(modifier = Modifier.width(4.dp))
                                        VerificationBadge(user = author, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            
                            if (currentUserId.isNotEmpty() && author.id != currentUserId) {
                                var isFollowingAuthor by remember(author.id) { mutableStateOf(false) }
                                LaunchedEffect(author.id, currentUserId) {
                                    com.example.model.RepositoryManager.socialRepository.isFollowing(currentUserId, author.id).collect { isFollowingAuthor = it }
                                }
                                Button(
                                    onClick = { 
                                        if (isFollowingAuthor) {
                                            com.example.utils.SoundManager.playClickSound()
                                            scope.launch {
                                                try {
                                                    com.example.model.RepositoryManager.socialRepository.unfollowUser(currentUserId, author.id)
                                                    isFollowingAuthor = false
                                                } catch(e: Exception) {}
                                            }
                                        } else {
                                            com.example.utils.SoundManager.playClickSound()
                                            scope.launch {
                                                try {
                                                    com.example.model.RepositoryManager.socialRepository.followUser(currentUserId, author.id)
                                                    isFollowingAuthor = true
                                                } catch(e: Exception) {}
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(containerColor = if (isFollowingAuthor) Color(0xFF2B2B2B) else Color(0xFF375FFF)),
                                    shape = RoundedCornerShape(8.dp),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                                    modifier = Modifier.height(36.dp)
                                ) {
                                    Text(if (isFollowingAuthor) "Following" else "Follow", color = androidx.compose.ui.graphics.Color.White, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                                }

                                if (currentUserId == video.userId && author.id != video.userId) {
                                    Spacer(modifier = Modifier.width(6.dp))
                                    OutlinedButton(
                                        onClick = {
                                            scope.launch {
                                                try {
                                                    com.example.model.RepositoryManager.postRepository.removeCollaborator(video.id, author.id)
                                                    showCollaboratorsDialog = false
                                                    Toast.makeText(context, "Collaborator removed", Toast.LENGTH_SHORT).show()
                                                } catch (ce: kotlinx.coroutines.CancellationException) {
                                                    throw ce
                                                } catch (_: Exception) {
                                                    Toast.makeText(context, "Couldn't remove collaborator. Try again.", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        },
                                        colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFFF5252)),
                                        border = BorderStroke(1.dp, Color(0xFFFF5252).copy(alpha = 0.5f)),
                                        shape = RoundedCornerShape(8.dp),
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                                        modifier = Modifier.height(36.dp)
                                    ) {
                                        Text("Remove", fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showTrialReelSheet) {
            TrialReelPerformanceSheet(
                postId = video.id,
                onDismiss = { showTrialReelSheet = false },
                onPublishedToEveryone = {
                    video.isTrialReel = false
                    showTrialReelSheet = false
                    Toast.makeText(context, "Published to everyone!", Toast.LENGTH_SHORT).show()
                },
                onDeleteTrial = {
                    showTrialReelSheet = false
                    scope.launch {
                        try {
                            com.example.repository.FlagshipFeaturesRepository.deleteTrialReel(video.id)
                            Toast.makeText(context, "Trial Reel deleted", Toast.LENGTH_SHORT).show()
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (_: Exception) {
                            Toast.makeText(context, "Couldn't delete trial reel. Try again.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            )
        }

        if (showAddYoursSheet) {
            AddYoursPromptSheet(
                promptId = video.addYoursPromptId ?: video.id,
                promptText = video.addYoursPromptTitle ?: "",
                creatorUsername = video.user.username,
                onDismiss = { showAddYoursSheet = false },
                onAddYoursClick = {
                    showAddYoursSheet = false
                    Toast.makeText(context, "Tap + icon on main screen to create with this prompt!", Toast.LENGTH_LONG).show()
                },
                onOpenContent = { _ ->
                    showAddYoursSheet = false
                }
            )
        }
    }
}
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MoreOptionsBottomSheet(
    video: com.example.model.Video,
    currentUserId: String,
    isRealUser: Boolean,
    onDismiss: () -> Unit,
    onShareClick: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isOwner = currentUserId.isNotEmpty() && currentUserId == video.userId
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var editCaptionText by remember(video.description) { mutableStateOf(video.description) }
    var showReportDialog by remember { mutableStateOf(false) }
    var showInsightsDialog by remember { mutableStateOf(false) }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1E1E),
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = { BottomSheetDefaults.DragHandle(color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.2f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 32.dp)
        ) {
            Text(
                text = if (isOwner) "Manage Video" else "Options",
                color = androidx.compose.ui.graphics.Color.White,
                fontSize = 16.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp).align(Alignment.CenterHorizontally)
            )

            // Horizontal scrolling quick actions
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                if (isOwner) {
                    item { QuickActionItem(Icons.Default.Analytics, "Insights") { showInsightsDialog = true } }
                    item { QuickActionItem(Icons.Default.TrendingUp, "Boost") { Toast.makeText(context, "Opening Boost options...", Toast.LENGTH_SHORT).show(); onDismiss() } }
                    item { QuickActionItem(Icons.Default.Download, "Save") {
                        val resolvedUrl = com.example.utils.MediaResolver.resolveVideoUrl(video.videoUrl).ifBlank { video.videoUrl }
                        val appCtx = context.applicationContext
                        scope.launch {
                            com.example.utils.VideoDownloadWatermarkManager.saveVideoToGalleryWithWatermark(
                                context = appCtx,
                                videoUrl = resolvedUrl,
                                creatorUsername = video.user.username.ifBlank { "SocialIndia" }
                            )
                        }
                        onDismiss()
                    } }
                    item { QuickActionItem(Icons.Default.Bolt, "Power Hub") {
                        Toast.makeText(context, "Open Profile → ⚡ for Power Hub tools", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    } }
                } else {
                    item { QuickActionItem(Icons.Default.Reply, "Share") { onShareClick(); onDismiss() } }
                    item { QuickActionItem(Icons.Default.Link, "Copy Link") {
                        val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                        val canonical = com.example.utils.SocialDeepLinkParser.canonicalReelUrl(video.id)
                        val clip = android.content.ClipData.newPlainText("Reel Link", canonical)
                        clipboard?.setPrimaryClip(clip)
                        Toast.makeText(context, "Reel link copied!", Toast.LENGTH_SHORT).show()
                        onDismiss()
                    } }
                    item { QuickActionItem(Icons.Default.Download, "Save") {
                        val resolvedUrl = com.example.utils.MediaResolver.resolveVideoUrl(video.videoUrl).ifBlank { video.videoUrl }
                        val appCtx = context.applicationContext
                        scope.launch {
                            com.example.utils.VideoDownloadWatermarkManager.saveVideoToGalleryWithWatermark(
                                context = appCtx,
                                videoUrl = resolvedUrl,
                                creatorUsername = video.user.username.ifBlank { "SocialIndia" }
                            )
                        }
                        onDismiss()
                    } }
                    item { QuickActionItem(Icons.Default.Repeat, "Remix") { onShareClick(); onDismiss() } }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            androidx.compose.material3.HorizontalDivider(color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.1f))
            Spacer(modifier = Modifier.height(8.dp))

            // Vertical list options
            LazyColumn(modifier = Modifier.fillMaxWidth()) {
                if (isOwner) {
                    item { ListOptionItem(Icons.Default.Edit, "Edit", "Change caption, tags, or location") { showEditDialog = true } }
                    item { ListOptionItem(Icons.Default.ChatBubbleOutline, "Turn Off Comments", "Disable comments for this video") {
                        scope.launch {
                            runCatching {
                                com.example.model.RepositoryManager.firestore.collection("videos").document(video.id)
                                    .update("allowComments", false)
                            }
                            Toast.makeText(context, "Comments turned off for this video", Toast.LENGTH_SHORT).show()
                        }
                        onDismiss()
                    } }
                    item { ListOptionItem(Icons.Default.Repeat, "Turn Off Remixing", "Stop others from remixing this video") {
                        scope.launch {
                            runCatching {
                                com.example.model.RepositoryManager.firestore.collection("videos").document(video.id)
                                    .update("allowRemixing", false)
                            }
                            Toast.makeText(context, "Remixing disabled for this video", Toast.LENGTH_SHORT).show()
                        }
                        onDismiss()
                    } }
                    item { ListOptionItem(Icons.Default.Archive, "Archive", "Hide video from your profile") {
                        scope.launch {
                            runCatching {
                                com.example.model.RepositoryManager.firestore.collection("videos").document(video.id)
                                    .update("isArchived", true)
                            }
                            Toast.makeText(context, "Video archived", Toast.LENGTH_SHORT).show()
                        }
                        onDismiss()
                    } }
                    item { 
                        ListOptionItem(Icons.Default.Delete, "Delete", "Permanently remove this video", iconColor = Color(0xFFFE2C55), textColor = Color(0xFFFE2C55)) { 
                            showDeleteDialog = true
                        }
                    }
                } else {
                    item { 
                        ListOptionItem(Icons.Default.BookmarkBorder, "Save", "Add to your saved collection") { 
                            if (!isRealUser) {
                                Toast.makeText(context, "Please login first to save videos!", Toast.LENGTH_SHORT).show()
                            } else {
                                scope.launch {
                                    try {
                                        val savedNow = com.example.model.RepositoryManager.socialRepository.toggleSave(currentUserId, video.id)
                                        Toast.makeText(
                                            context,
                                            if (savedNow) "Saved to your profile" else "Removed from saved",
                                            Toast.LENGTH_SHORT
                                        ).show()
                                    } catch (_: Exception) {}
                                }
                            }
                            onDismiss()
                        }
                    }
                }
                item { ListOptionItem(Icons.Default.VisibilityOff, "Not Interested", "Show fewer videos like this") { Toast.makeText(context, "We'll show fewer videos like this", Toast.LENGTH_SHORT).show(); onDismiss() } }
                item { ListOptionItem(Icons.Default.ClosedCaption, "Captions", "Turn captions on or off") { Toast.makeText(context, "Captions enabled/disabled", Toast.LENGTH_SHORT).show(); onDismiss() } }
                item { ListOptionItem(Icons.Default.Info, "About this Account", "See info about ${video.user.username}") { Toast.makeText(context, "Showing account info...", Toast.LENGTH_SHORT).show(); onDismiss() } }
                item { ListOptionItem(Icons.Default.Block, "Hide / Block Account", "Block ${video.user.username}") { Toast.makeText(context, "Account blocked", Toast.LENGTH_SHORT).show(); onDismiss() } }
                item { ListOptionItem(Icons.Default.Report, "Report", "Report this video for violation", iconColor = Color(0xFFFE2C55), textColor = Color(0xFFFE2C55)) { showReportDialog = true } }
            }
        }
    }

    if (showEditDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Video Caption", color = androidx.compose.ui.graphics.Color.White) },
            text = {
                OutlinedTextField(
                    value = editCaptionText,
                    onValueChange = { editCaptionText = it },
                    colors = OutlinedTextFieldDefaults.colors(focusedTextColor = Color.White, unfocusedTextColor = Color.White)
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    scope.launch {
                        try {
                            RepositoryManager.firestore.collection("posts").document(video.id).update("description", editCaptionText).await()
                            Toast.makeText(context, "Caption updated successfully", Toast.LENGTH_SHORT).show()
                            showEditDialog = false
                            onDismiss()
                        } catch (e: Exception) {
                            Toast.makeText(context, "Failed to update caption", Toast.LENGTH_SHORT).show()
                        }
                    }
                }) {
                    Text("Save", color = Color(0xFF1DB954))
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Cancel", color = Color.Gray)
                }
            },
            containerColor = Color(0xFF2C2C2C)
        )
    }
    
    if (showDeleteDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Video", color = androidx.compose.ui.graphics.Color.White) },
            text = { Text("Are you sure you want to permanently delete this video? This action cannot be undone.", color = Color.Gray) },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    scope.launch {
                        try {
                            com.example.model.RepositoryManager.firestore.collection("posts").document(video.id).delete()
                            Toast.makeText(context, "Video deleted successfully", Toast.LENGTH_SHORT).show()
                        } catch(e: Exception) {
                            Toast.makeText(context, "Failed to delete video", Toast.LENGTH_SHORT).show()
                        }
                    }
                    showDeleteDialog = false
                    onDismiss()
                }) {
                    Text("Delete", color = Color(0xFFFE2C55), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel", color = androidx.compose.ui.graphics.Color.White)
                }
            }
        )
    }

    if (showReportDialog) {
        val reportReasons = listOf("Spam or misleading", "Inappropriate content", "Hate speech", "Copyright violation", "Other")
        ModalBottomSheet(
            onDismissRequest = { showReportDialog = false },
            containerColor = Color(0xFF1E1E1E),
        ) {
            Column(modifier = Modifier.fillMaxWidth().padding(16.dp).padding(bottom = 32.dp)) {
                Text("Why are you reporting this video?", color = androidx.compose.ui.graphics.Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 16.dp))
                reportReasons.forEach { reason ->
                    Text(
                        text = reason,
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 16.sp,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                scope.launch {
                                    try {
                                        com.example.model.RepositoryManager.firestore.collection("reports").add(mapOf(
                                            "postId" to video.id,
                                            "reporterId" to currentUserId,
                                            "reason" to reason,
                                            "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                                        ))
                                        com.example.model.RepositoryManager.firestore.collection("posts").document(video.id).update("reportsCount", com.google.firebase.firestore.FieldValue.increment(1))
                                        Toast.makeText(context, "Report submitted successfully", Toast.LENGTH_SHORT).show()
                                    } catch(e: Exception) {}
                                }
                                showReportDialog = false
                                onDismiss()
                            }
                            .padding(vertical = 14.dp)
                    )
                }
            }
        }
    }

    if (showInsightsDialog) {
        ModalBottomSheet(
            onDismissRequest = { showInsightsDialog = false },
            containerColor = Color(0xFF1E1E1E),
        ) {
Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 16.dp)
                    .padding(bottom = 32.dp), 
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Video Insights", color = androidx.compose.ui.graphics.Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(24.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    InsightItem(Icons.Default.PlayArrow, com.example.utils.NumberFormatUtils.formatCount(video.viewsCount), "Views")
                    InsightItem(Icons.Default.Visibility, com.example.utils.NumberFormatUtils.formatCount(video.viewsCount + video.sharesCount * 2), "Reach")
                    InsightItem(Icons.Default.Favorite, com.example.utils.NumberFormatUtils.formatCount(video.likesCount), "Likes")
                    InsightItem(Icons.Default.ChatBubbleOutline, com.example.utils.NumberFormatUtils.formatCount(video.commentsCount), "Comments")
                }
                Spacer(modifier = Modifier.height(24.dp))
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    InsightItem(Icons.Default.BookmarkBorder, com.example.utils.NumberFormatUtils.formatCount(video.savesCount), "Saves")
                    InsightItem(Icons.Default.Send, com.example.utils.NumberFormatUtils.formatCount(video.sharesCount), "Shares")
                    InsightItem(Icons.Default.Repeat, com.example.utils.NumberFormatUtils.formatCount(video.repostsCount), "Reposts")
                    InsightItem(Icons.Default.Timer, "0:12", "Avg Watch")
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

@Composable
fun InsightItem(icon: androidx.compose.ui.graphics.vector.ImageVector, value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(imageVector = icon, contentDescription = label, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(28.dp))
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = value, color = androidx.compose.ui.graphics.Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.5f), fontSize = 12.sp)
    }
}

@Composable
fun QuickActionItem(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, onClick: () -> Unit) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.bounceClick().clickable { onClick() }
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .background(Color(0xFF2C2C2C), CircleShape),
            contentAlignment = Alignment.Center
        ) {
            Icon(imageVector = icon, contentDescription = label, tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(text = label, color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun ListOptionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector, 
    title: String, 
    subtitle: String? = null, 
    iconColor: Color = Color.White,
    textColor: Color = Color.White,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .bounceClick().clickable { onClick() }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(imageVector = icon, contentDescription = title, tint = iconColor, modifier = Modifier.size(24.dp))
        Spacer(modifier = Modifier.width(16.dp))
        Column {
            Text(text = title, color = textColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            if (subtitle != null) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(text = subtitle, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentBottomSheet(
    video: com.example.model.Video,
    onDismiss: () -> Unit,
    currentUserId: String,
    onProfileClick: (String) -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1E1E),
        scrimColor = Color.Transparent,
        dragHandle = { BottomSheetDefaults.DragHandle(color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.2f)) }
    ) {
        val context = LocalContext.current
        val videoId = video.id
        val commentsList by RepositoryManager.socialRepository.getComments(videoId).collectAsStateWithLifecycle(initialValue = emptyList())
        var commentText by remember { mutableStateOf("") }
        var selectedMemeUrl by remember { mutableStateOf<String?>(null) }
        var showMemeSelector by remember { mutableStateOf(false) }
        var showGifPicker by remember { mutableStateOf(false) }
        var selectedGifUrl by remember { mutableStateOf<String?>(null) }
        var replyingToComment by remember { mutableStateOf<com.example.model.Comment?>(null) }
        val scope = rememberCoroutineScope()
        val floatingEmojis = remember { mutableStateListOf<FloatingEmoji>() }

        Box(modifier = Modifier.fillMaxWidth().fillMaxHeight(0.75f)) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(0.75f)
                    .padding(horizontal = 16.dp)
            ) {
                // Header (Instagram style clickable search bar)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            val tag = Regex("#([A-Za-z0-9_]+)").find(video.description)?.groupValues?.getOrNull(1)
                            val query = tag ?: video.description.trim().split(Regex("\\s+")).take(3).joinToString(" ")
                            if (query.isNotBlank()) GlobalState.pendingSearchQuery.value = query
                            GlobalState.pendingDeepLinkRoute.value = "search"
                            onDismiss()
                        }
                        .padding(vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = SocialGlyphs.search,
                        contentDescription = "Search",
                        tint = Color(0xFF6A92D4),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Search · " + (video.description.takeIf { it.isNotBlank() } ?: "comments"),
                        color = Color(0xFF6A92D4),
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                HorizontalDivider(color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f))

                // Separate top-level comments and sub-comment replies
                val topLevelComments = commentsList.filter { it.parentCommentId.isNullOrEmpty() }
                val repliesMap = commentsList.filter { !it.parentCommentId.isNullOrEmpty() }.groupBy { it.parentCommentId }

                // Comments List
                if (topLevelComments.isEmpty()) {
                    Column(
                        modifier = Modifier.weight(1f).fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Text(
                            "No comments yet", 
                            color = androidx.compose.ui.graphics.Color.White, 
                            fontSize = 24.sp, 
                            fontWeight = FontWeight.Bold,
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Start the conversation.", 
                            color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.7f), 
                            fontSize = 14.sp, 
                            fontFamily = androidx.compose.ui.text.font.FontFamily.Serif,
                            fontWeight = FontWeight.Bold
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier
                            .weight(1f)
                            .padding(vertical = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(topLevelComments) { comment ->
                            CommentItemRow(
                                comment = comment,
                                currentUserId = currentUserId,
                                videoId = video.id,
                                onReplyClick = { replyingToComment = comment },
                                onProfileClick = onProfileClick,
                                replies = repliesMap[comment.id] ?: emptyList()
                            )
                        }
                    }
                }

                // Optional Attached sticker review preview before posting
                selectedMemeUrl?.let { meme ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(Color.White.copy(alpha = 0.05f), RoundedCornerShape(8.dp))
                            .padding(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(modifier = Modifier.size(50.dp).clip(RoundedCornerShape(6.dp))) {
                            AsyncImage(model = meme, contentDescription = null, contentScale = ContentScale.Crop)
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Text("Meme Reaction Attached", color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        IconButton(onClick = { com.example.utils.SoundManager.playClickSound();  selectedMemeUrl = null }) {
                            Icon(Icons.Default.Close, contentDescription = null, tint = Color.Red)
                        }
                    }
                }

                // Meme Quick Selection Tray (collapsible)
                if (showMemeSelector) {
                    val reactionMemes = listOf(
                        "https://images.unsplash.com/photo-1534528741775-53994a69daeb?w=150",
                        "https://images.unsplash.com/photo-1517841905240-472988babdf9?w=150",
                        "https://images.unsplash.com/photo-1539571696357-5a69c17a67c6?w=150",
                        "https://images.unsplash.com/photo-1507003211169-0a1dd7228f2d?w=150"
                    )
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Text("Attach Reaction Meme:", color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        Spacer(modifier = Modifier.height(6.dp))
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(reactionMemes) { meme ->
                                Box(
                                    modifier = Modifier
                                        .size(60.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .bounceClick().clickable { com.example.utils.SoundManager.playClickSound(); 
                                            selectedMemeUrl = meme
                                            showMemeSelector = false
                                        }
                                ) {
                                    AsyncImage(model = meme, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                                }
                            }
                        }
                    }
                }

                // Replying To Status Banner
                replyingToComment?.let { replyComment ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.White.copy(alpha = 0.06f), RoundedCornerShape(8.dp))
                            .padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Replying to @${replyComment.username}",
                            color = Color(0xFF375FFF),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(
                            onClick = { replyingToComment = null },
                            modifier = Modifier.size(20.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel", tint = Color.White, modifier = Modifier.size(14.dp))
                        }
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                }

                // Quick Reactions
                val quickReactions = listOf("❤️", "🙌", "🔥", "👏", "😢", "😍", "😮", "😂")
                LazyRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 0.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    items(quickReactions) { emoji ->
                        Text(
                            text = emoji,
                            fontSize = 28.sp,
                            modifier = Modifier
                                .bounceClick().clickable {
                                    commentText += emoji
                                }
                                .padding(4.dp)
                        )
                    }
                }

                // User Avatar fetch
                var currentUserAvatar by remember { mutableStateOf("") }
                LaunchedEffect(currentUserId) {
                    try {
                        if (currentUserId.isNotEmpty()) {
                            val doc = com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users").document(currentUserId).get().await()
                            currentUserAvatar = doc.getString("avatar_url") ?: doc.getString("profilePicUrl") ?: ""
                        }
                    } catch (e: Exception) {}
                }

                // Selected GIF / Meme preview chip
                if (selectedGifUrl != null || selectedMemeUrl != null) {
                    val previewUrl = selectedGifUrl ?: selectedMemeUrl ?: ""
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(60.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF22222A))
                        ) {
                            AsyncImage(
                                model = previewUrl,
                                contentDescription = "Selected GIF",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("GIF attached", color = androidx.compose.ui.graphics.Color.White, fontSize = 12.sp)
                        Spacer(modifier = Modifier.weight(1f))
                        IconButton(onClick = { selectedGifUrl = null; selectedMemeUrl = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Remove GIF", tint = Color.Gray, modifier = Modifier.size(18.dp))
                        }
                    }
                }

                // Input Bar Row
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .padding(bottom = 16.dp, top = 8.dp)
                ) {
                    Box(modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.Gray)) {
                        AsyncImage(
                            model = currentUserAvatar.takeIf { it.isNotEmpty() } ?: "https://ui-avatars.com/api/?name=${RepositoryManager.currentUsername.ifBlank { "User" }}&background=random",
                            contentDescription = "My Avatar",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    
                    Spacer(modifier = Modifier.width(12.dp))
                    
                    OutlinedTextField(
                        value = commentText,
                        onValueChange = { commentText = it },
                        modifier = Modifier.weight(1f),
                        placeholder = { Text(if (replyingToComment != null) "Reply to @${replyingToComment?.username}..." else "Add a comment...", color = Color.Gray, fontSize = 14.sp) },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedContainerColor = Color.White.copy(alpha = 0.1f),
                            unfocusedContainerColor = Color.White.copy(alpha = 0.1f),
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent
                        ),
                        shape = RoundedCornerShape(24.dp),
                        trailingIcon = {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(end = 8.dp)) {
                                Box(modifier = Modifier
                                    .bounceClick().clickable { showGifPicker = true }
                                    .border(1.dp, Color(0xFFEE1D52), RoundedCornerShape(6.dp))
                                    .background(Color(0xFFEE1D52).copy(alpha = 0.15f), RoundedCornerShape(6.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                                ) {
                                    Text("GIF", color = Color(0xFFEE1D52), fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                var showCommentGiftSheet by remember(video.id) { mutableStateOf(false) }
                                Icon(
                                    imageVector = Icons.Default.CardGiftcard,
                                    contentDescription = "Gift Creator",
                                    tint = Color(0xFFFFD700),
                                    modifier = Modifier.size(20.dp).bounceClick().clickable {
                                        showCommentGiftSheet = true
                                    }
                                )
                                if (showCommentGiftSheet && video.userId.isNotEmpty()) {
                                    CreatorGiftBottomSheet(
                                        creatorId = video.userId,
                                        creatorUsername = video.user.username.ifBlank { "Creator" },
                                        contentId = video.id,
                                        contentType = "REEL",
                                        onDismiss = { showCommentGiftSheet = false },
                                        onGiftSent = { ev ->
                                            Toast.makeText(context, "Sent ${ev.emoji} ${ev.giftName} to @${ev.creatorName}!", Toast.LENGTH_SHORT).show()
                                        }
                                    )
                                }
                                if (commentText.isNotBlank() || selectedGifUrl != null || selectedMemeUrl != null) {
                                    IconButton(
                                        modifier = Modifier.size(28.dp),
                                        onClick = { 
                                            com.example.utils.SoundManager.playClickSound();  
                                            if (currentUserId.isEmpty()) {
                                                return@IconButton
                                            }
                                            if (commentText.isNotBlank() || selectedGifUrl != null || selectedMemeUrl != null) {
                                                scope.launch {
                                                    try {
                                                        val finalGifUrl = selectedGifUrl ?: selectedMemeUrl
                                                        RepositoryManager.socialRepository.addComment(
                                                            videoId = video.id,
                                                            userId = currentUserId,
                                                            content = commentText,
                                                            gifUrl = finalGifUrl,
                                                            parentCommentId = replyingToComment?.id,
                                                            parentUsername = replyingToComment?.username
                                                        )
                                                        commentText = ""
                                                        selectedGifUrl = null
                                                        selectedMemeUrl = null
                                                        replyingToComment = null
                                                    } catch (e: Exception) {
                                                        android.util.Log.e("Comment", "Failed to add comment", e)
                                                    }
                                                }
                                            }
                                        }
                                    ) {
                                        Icon(Icons.Default.Send, contentDescription = "Send", tint = Color(0xFFEE1D52), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    )
                }
            }
            
            // GIF & Sticker Picker Modal Sheet
            if (showGifPicker) {
                com.example.ui.GifPickerBottomSheet(
                    onDismissRequest = { showGifPicker = false },
                    onGifSelected = { gif ->
                        selectedGifUrl = gif.fullUrl
                        showGifPicker = false
                    },
                    onStickerSelected = { sticker ->
                        selectedGifUrl = sticker.mediaUrl.ifEmpty { sticker.thumbnailUrl }
                        showGifPicker = false
                        com.example.model.RepositoryManager.stickerRepository.recordStickerUsage(currentUserId, sticker)
                    }
                )
            }
            
            // Draw Floating Emojis
            floatingEmojis.forEach { floatingEmoji ->
                AnimatedFloatingEmoji(
                    emoji = floatingEmoji.emoji,
                    xOffset = floatingEmoji.xOffset,
                    onAnimationFinished = {
                        floatingEmojis.remove(floatingEmoji)
                    }
                )
            }
        }
    }
}

fun extractMentions(text: String): List<String> {
    return Regex("@(\\w+)").findAll(text).map { it.groupValues[1] }.toList()
}

@Composable
fun CommentItemRow(
    comment: com.example.model.Comment,
    currentUserId: String,
    videoId: String,
    onReplyClick: () -> Unit,
    onProfileClick: (String) -> Unit,
    replies: List<com.example.model.Comment>
) {
    val scope = rememberCoroutineScope()
    val hasLiked = comment.likedBy.contains(currentUserId)

    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.Top
        ) {
            // Profile image
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(Color.Gray)
                    .clickable {
                        onProfileClick(comment.userId)
                    }
            ) {
                AsyncImage(
                    model = comment.avatarUrl,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            }
            
            Spacer(modifier = Modifier.width(12.dp))
            
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = comment.username,
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable {
                            onProfileClick(comment.userId)
                        }
                    )
                    if (comment.isVerified) {
                        Spacer(modifier = Modifier.width(4.dp))
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Verified",
                            tint = Color(0xFF1DA1F2),
                            modifier = Modifier.size(12.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = android.text.format.DateUtils.getRelativeTimeSpanString(comment.timestamp?.time ?: System.currentTimeMillis()).toString().replace(" weeks ago", "w").replace(" days ago", "d").replace(" hours ago", "h").replace(" minutes ago", "m").replace(" seconds ago", "s"),
                        color = Color.Gray,
                        fontSize = 12.sp
                    )
                }
                Spacer(modifier = Modifier.height(2.dp))
                if (comment.text.isNotEmpty()) {
                    Text(
                        text = comment.text,
                        color = androidx.compose.ui.graphics.Color.White,
                        fontSize = 14.sp
                    )
                }
                    if (!comment.gifUrl.isNullOrEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 200.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(Color(0xFF22222A))
                        ) {
                            val context = androidx.compose.ui.platform.LocalContext.current
                            AsyncImage(
                                model = coil.request.ImageRequest.Builder(context)
                                    .data(comment.gifUrl)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = "Comment GIF",
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxWidth().heightIn(max = 200.dp)
                            )
                        }
                    }
                // Parse mentions and show ID logo
                    val mentionedUsernames = extractMentions(comment.text)
                    var mentionedUsers by remember(comment.text) { mutableStateOf<List<com.example.model.User>>(emptyList()) }
                    LaunchedEffect(mentionedUsernames) {
                        try {
                            val users = mutableListOf<com.example.model.User>()
                            for (username in mentionedUsernames) {
                                val query = com.google.firebase.firestore.FirebaseFirestore.getInstance().collection("users")
                                    .whereEqualTo("username", username).limit(1).get().await()
                                val doc = query.documents.firstOrNull()
                                if (doc != null) {
                                    users.add(com.example.model.User(id = doc.id, username = username, avatarUrl = doc.getString("avatar_url") ?: doc.getString("profilePicUrl") ?: ""))
                                }
                            }
                            mentionedUsers = users
                        } catch (e: Exception) {}
                    }
                    
                    if (mentionedUsers.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            for (mu in mentionedUsers) {
                                Row(
                                    modifier = Modifier.background(Color.White.copy(alpha = 0.1f), RoundedCornerShape(12.dp)).clickable { onProfileClick(mu.id) }.padding(horizontal = 8.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    AsyncImage(
                                        model = mu.avatarUrl.takeIf { it.isNotEmpty() } ?: "https://api.dicebear.com/7.x/avataaars/png?seed=${mu.id}",
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp).clip(CircleShape),
                                        contentScale = ContentScale.Crop
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("@${mu.username}", color = Color(0xFF375FFF), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }
                Spacer(modifier = Modifier.height(6.dp))
                var showCommentVideoReplySheet by remember { mutableStateOf(false) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Text(
                        text = "Reply",
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.5f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { onReplyClick() }
                    )
                    Text(
                        text = "🎬 Video Reply",
                        color = Color(0xFF00F0FF),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { showCommentVideoReplySheet = true }
                    )
                }
                if (showCommentVideoReplySheet) {
                    CommentVideoReplySheet(
                        targetCommentUsername = comment.username.ifBlank { "user" },
                        targetCommentText = comment.text,
                        sourceVideoId = videoId,
                        onDismiss = { showCommentVideoReplySheet = false }
                    )
                }
            }
            
            // Like column
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(start = 8.dp)
            ) {
                AnimatedLikeButton(
                    isLiked = hasLiked,
                    iconSize = 16.dp,
                    unlikedColor = Color.White.copy(alpha = 0.6f),
                    likedColor = Color.Red,
                    modifier = Modifier.size(24.dp),
                    onClick = {
                        scope.launch {
                            RepositoryManager.socialRepository.toggleCommentLikeFirebase(videoId, comment.id, currentUserId)
                        }
                    }
                )
                if (comment.likedBy.isNotEmpty()) {
                    Text(
                        text = comment.likedBy.size.toString(),
                        color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.6f),
                        fontSize = 10.sp
                    )
                }
            }
        }
        
        // Nested replies mapping
        if (replies.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            replies.forEach { reply ->
                val replyHasLiked = reply.likedBy.contains(currentUserId)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 48.dp, top = 8.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Box(
                        modifier = Modifier
                            .size(24.dp)
                            .clip(CircleShape)
                            .background(Color.Gray.copy(alpha = 0.3f))
                            .bounceClick().clickable {
                                onProfileClick(reply.userId)
                            }
                    ) {
                        AsyncImage(
                            model = reply.avatarUrl.takeIf { it.isNotEmpty() } ?: "https://api.dicebear.com/7.x/avataaars/png?seed=${reply.userId}",
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                    
                    Spacer(modifier = Modifier.width(10.dp))
                    
                    Column(modifier = Modifier.weight(1f)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = reply.username,
                                color = androidx.compose.ui.graphics.Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable {
                                    onProfileClick(reply.userId)
                                }
                            )
                            if (reply.isVerified) {
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Verified",
                                    tint = Color(0xFF1DA1F2),
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(2.dp))
                        if (reply.text.isNotEmpty()) {
                            Text(
                                text = reply.text,
                                color = androidx.compose.ui.graphics.Color.White,
                                fontSize = 13.sp
                            )
                        }
                        if (!reply.gifUrl.isNullOrEmpty()) {
                            Spacer(modifier = Modifier.height(4.dp))
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 150.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color(0xFF22222A))
                            ) {
                                val context = androidx.compose.ui.platform.LocalContext.current
                                AsyncImage(
                                    model = coil.request.ImageRequest.Builder(context)
                                        .data(reply.gifUrl)
                                        .crossfade(true)
                                        .build(),
                                    contentDescription = "GIF",
                                    contentScale = ContentScale.Fit,
                                    modifier = Modifier.fillMaxWidth().heightIn(max = 150.dp)
                                )
                            }
                        }
                    }
                    
                    // Reply Like
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(start = 8.dp)
                    ) {
                        IconButton(
                            onClick = {
                                scope.launch {
                                    RepositoryManager.socialRepository.toggleCommentLikeFirebase(videoId, reply.id, currentUserId)
                                }
                            },
                            modifier = Modifier.size(20.dp)
                        ) {
                            Icon(
                                imageVector = if (replyHasLiked) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                                contentDescription = "Like",
                                tint = if (replyHasLiked) Color.Red else Color.White.copy(alpha = 0.6f),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        if (reply.likedBy.isNotEmpty()) {
                            Text(
                                text = reply.likedBy.size.toString(),
                                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.6f),
                                fontSize = 9.sp
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun AnimatedFloatingEmoji(emoji: String, xOffset: Float, onAnimationFinished: () -> Unit) {
    val transition = rememberInfiniteTransition()
    var isRunning by remember { mutableStateOf(true) }
    
    val yAnim = remember { Animatable(1000f) }
    val alphaAnim = remember { Animatable(1f) }
    
    LaunchedEffect(Unit) {
        launch {
            yAnim.animateTo(
                targetValue = -200f,
                animationSpec = tween(durationMillis = 2000, easing = LinearOutSlowInEasing)
            )
        }
        launch {
            alphaAnim.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 2000, easing = LinearEasing)
            )
        }
        onAnimationFinished()
    }
    
    if (isRunning) {
        Text(
            text = emoji,
            fontSize = 32.sp,
            modifier = Modifier
                .offset(x = xOffset.dp, y = yAnim.value.dp)
                .alpha(alphaAnim.value)
        )
    }
}



@Composable
fun ShareActionIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    iconTint: Color,
    bgColor: Color,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, modifier = Modifier.clickable(
        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
        indication = null,
        onClick = onClick
    )) {
        Box(
            modifier = Modifier.size(60.dp).clip(CircleShape).background(bgColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = iconTint, modifier = Modifier.size(30.dp))
        }
        Spacer(modifier = Modifier.height(4.dp))
        Text(text = label, color = Color.Black, fontSize = 12.sp, textAlign = TextAlign.Center)
    }
}



@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@androidx.compose.material3.ExperimentalMaterial3Api
@Composable
fun CreatorProfileOverlay(
    user: User,
    videos: List<Video>,
    onDismiss: () -> Unit,
    onPlayVideo: (Video) -> Unit,
    onMessageClick: (User) -> Unit,
    onViewFullProfile: ((String) -> Unit)? = null
) {
    val creatorVideos = remember(user, videos) {
        videos.filter { it.userId == user.id || it.user.username == user.username }
    }
    
    var currentUserId by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        currentUserId = com.example.model.RepositoryManager.getCurrentUserId()
    }
    
    var showFollowList by remember { mutableStateOf(false) }
    var selectedFollowTab by remember { mutableStateOf(1) } // 0 -> Following, 1 -> Followers
    var previewVideo by remember { mutableStateOf<Video?>(null) }

    val followersListState = remember(user.id) {
        if (user.id.isNotEmpty()) {
            com.example.model.RepositoryManager.socialRepository.getFollowers(user.id)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val followersList = followersListState.value

    val followingListState = remember(user.id) {
        if (user.id.isNotEmpty()) {
            com.example.model.RepositoryManager.socialRepository.getFollowing(user.id)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsStateWithLifecycle(initialValue = emptyList())
    val followingList = followingListState.value

    val userOnlineStatusState = remember(user.id) {
        if (user.id.isNotEmpty()) {
            com.example.model.RepositoryManager.socialRepository.observeUserStatus(user.id)
        } else {
            kotlinx.coroutines.flow.flowOf("offline")
        }
    }.collectAsStateWithLifecycle(initialValue = "offline")
    val userOnlineStatus = userOnlineStatusState.value == "online"
    
    val isFollowedRealtimeState = remember(currentUserId, user.id) {
        if (currentUserId.isNotEmpty() && user.id.isNotEmpty()) {
            com.example.model.RepositoryManager.socialRepository.isFollowing(currentUserId, user.id)
        } else {
            kotlinx.coroutines.flow.flowOf(false)
        }
    }.collectAsStateWithLifecycle(initialValue = false)
    val isFollowedRealtime = isFollowedRealtimeState.value

    val userStatsState = remember(user.id) {
        if (user.id.isNotEmpty()) {
            com.example.model.RepositoryManager.socialRepository.observeUserStats(user.id)
        } else {
            kotlinx.coroutines.flow.flowOf(Pair(0, 0))
        }
    }.collectAsStateWithLifecycle(initialValue = Pair(0, 0))
    val userStats = userStatsState.value

    val totalLikesCountState = remember(user.id) {
        if (user.id.isNotEmpty()) {
            com.example.model.RepositoryManager.socialRepository.getTotalLikesCount(user.id)
        } else {
            kotlinx.coroutines.flow.flowOf(0)
        }
    }.collectAsStateWithLifecycle(initialValue = 0)
    val totalLikesCount = totalLikesCountState.value

    val scope = rememberCoroutineScope()
    val context = LocalContext.current

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Header
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp)
            ) {
                Text(
                    text = "Profile",
                    color = androidx.compose.ui.graphics.Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    modifier = Modifier.align(Alignment.Center)
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.align(Alignment.CenterEnd)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
                }
            }

            HorizontalDivider(color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.08f))

            // Main body
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = 32.dp)
            ) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(24.dp)
                    ) {
                        // Avatar in center
                        Box(contentAlignment = Alignment.BottomEnd) {
                            AsyncImage(
                                model = user.avatarUrl,
                                contentDescription = "Avatar",
                                modifier = Modifier
                                    .size(96.dp)
                                    .clip(CircleShape)
                                    .border(2.dp, Color.White, CircleShape)
                                    .background(Color.Gray),
                                contentScale = ContentScale.Crop
                            )
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .background(if (userOnlineStatus) Color(0xFF4CAF50) else Color.Gray, CircleShape)
                                    .border(2.dp, Color.Black, CircleShape)
                            )
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(user.username, color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold, fontSize = 18.sp)
                            if (user.isVerified) {
                                Spacer(modifier = Modifier.width(4.dp))
                                VerificationBadge(user = user, modifier = Modifier.size(18.dp))
                            }
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = if (userOnlineStatus) "• Online" else "• Offline",
                                color = if (userOnlineStatus) Color(0xFF4CAF50) else Color.Gray,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Text(user.username.replace("@", "@"), color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.5f), fontSize = 13.sp)
                        
                        Spacer(modifier = Modifier.height(16.dp))

                        // Stats Row (Real-time counts)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceEvenly,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .bounceClick()
                                    .clickable {
                                        com.example.utils.SoundManager.playClickSound()
                                        selectedFollowTab = 0 // Following
                                        showFollowList = true
                                    }
                            ) {
                                ProfileStat(com.example.utils.NumberFormatUtils.formatCount(userStats.second), "Following")
                            }
                            Box(modifier = Modifier.width(1.dp).height(12.dp).background(Color.White.copy(alpha = 0.1f)))
                            Box(
                                modifier = Modifier
                                    .bounceClick()
                                    .clickable {
                                        com.example.utils.SoundManager.playClickSound()
                                        selectedFollowTab = 1 // Followers
                                        showFollowList = true
                                    }
                            ) {
                                ProfileStat(com.example.utils.NumberFormatUtils.formatCount(userStats.first), "Followers")
                            }
                            Box(modifier = Modifier.width(1.dp).height(12.dp).background(Color.White.copy(alpha = 0.1f)))
                            ProfileStat(com.example.utils.NumberFormatUtils.formatCount(totalLikesCount), "Likes")
                        }

                        Spacer(modifier = Modifier.height(20.dp))

                        // Action buttons row
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (user.id == currentUserId) {
                                Button(
                                    onClick = { com.example.utils.SoundManager.playClickSound() },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52)),
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text("This is you! ✨", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
                                }
                            } else {
                                Button(
                                    onClick = { 
                                        com.example.utils.SoundManager.playClickSound()
                                        if (currentUserId.isNotEmpty() && user.id.isNotEmpty()) {
                                            scope.launch {
                                                try {
                                                    if (isFollowedRealtime) {
                                                        com.example.model.RepositoryManager.socialRepository.unfollowUser(currentUserId, user.id)
                                                    } else {
                                                        com.example.model.RepositoryManager.socialRepository.followUser(currentUserId, user.id)
                                                    }
                                                } catch (ce: kotlinx.coroutines.CancellationException) {
                                                    throw ce
                                                } catch (_: Exception) {
                                                    android.widget.Toast.makeText(context, "Couldn't update follow status. Try again.", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = if (isFollowedRealtime) Color(0xFF333333) else Color(0xFFEE1D52)
                                    ),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text(if (isFollowedRealtime) "Following" else "Follow", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
                                }
                                Button(
                                    onClick = { com.example.utils.SoundManager.playClickSound(); onMessageClick(user) },
                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF333333)),
                                    modifier = Modifier.weight(1f),
                                    shape = RoundedCornerShape(4.dp)
                                ) {
                                    Text("Say hi 👋", color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold)
                                }
                            }
                        }

                        if (onViewFullProfile != null && user.id.isNotBlank()) {
                            Spacer(modifier = Modifier.height(8.dp))
                            OutlinedButton(
                                onClick = { com.example.utils.SoundManager.playClickSound(); onViewFullProfile(user.id) },
                                modifier = Modifier.fillMaxWidth(),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text("View Full Profile", color = Color(0xFF00F0FF), fontWeight = FontWeight.Bold)
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Real user Bio (no hardcoded fake bio)
                        if (user.bio.isNotBlank()) {
                            Text(
                                text = user.bio,
                                color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.85f),
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(horizontal = 16.dp)
                            )
                        }
                    }
                }

                // Grid of Videos
                item {
                    Text(
                        "Videos",
                        color = androidx.compose.ui.graphics.Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                    )
                }

                item {
                    if (creatorVideos.isEmpty()) {
                        Text("No videos yet.", color = Color.Gray, modifier = Modifier.padding(16.dp))
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(500.dp)
                                .padding(horizontal = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(2.dp),
                            verticalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            items(creatorVideos) { video ->
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(3f / 4f)
                                        .background(Color(0xFF222222))
                                        .bounceClick().clickable { 
                                            com.example.utils.SoundManager.playClickSound()
                                            previewVideo = video 
                                        }
                                ) {
                                    val isImage = com.example.utils.MediaResolver.isImage(video.videoUrl)
                                    val thumbUrl = if (!isImage && video.videoUrl.contains("/raw/")) video.videoUrl.replace("/raw/", "/image/") else video.videoUrl
                                    
                                    val requestBuilder = coil.request.ImageRequest.Builder(androidx.compose.ui.platform.LocalContext.current)
                                        .data(thumbUrl)
                                        
.crossfade(true).build()
                                    if (!isImage) {
                                        /* requestBuilder.decoderFactory(coil.decode.VideoFrameDecoder.Factory()) */
                                    }
                                    
                                    AsyncImage(
                                        model = requestBuilder,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Row(
                                        modifier = Modifier
                                            .align(Alignment.BottomStart)
                                            .padding(6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                                        Spacer(modifier = Modifier.width(2.dp))
                                        Text(com.example.utils.NumberFormatUtils.formatCount(video.viewsCount), color = androidx.compose.ui.graphics.Color.White, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        if (showFollowList) {
            FollowsScreen(
                targetUserId = user.id,
                initialTab = if (selectedFollowTab == 0) "following" else "followers",
                onBack = { showFollowList = false },
                onNavigateToProfile = { uid: String ->
                    showFollowList = false
                }
            )
        }

        previewVideo?.let { videoToPlay ->
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { previewVideo = null }
            ) {
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(9f / 16f)
                        .clip(RoundedCornerShape(16.dp)),
                    colors = CardDefaults.cardColors(containerColor = Color.Black)
                ) {
                    Box(modifier = Modifier.fillMaxSize()) {
                        val videoContext = androidx.compose.ui.platform.LocalContext.current
                        var pState by remember { mutableIntStateOf(androidx.media3.common.Player.STATE_IDLE) }
                        val videoPlayer = remember(videoToPlay.videoUrl) {
                            com.example.utils.ExoPlayerUtils.createExoPlayer(videoContext).apply {
                                addListener(object : androidx.media3.common.Player.Listener {
                                    override fun onPlaybackStateChanged(state: Int) {
                                        pState = state
                                    }
                                })
                                repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
                            }
                        }
                        
                        androidx.compose.runtime.LaunchedEffect(videoToPlay.videoUrl) {
                            val playUrl = com.example.utils.MediaResolver.resolveVideoUrl(videoToPlay.videoUrl).ifBlank { videoToPlay.videoUrl }
                            if (playUrl.isNotBlank()) {
                                runCatching {
                                    videoPlayer.setMediaItem(androidx.media3.common.MediaItem.Builder().setUri(android.net.Uri.parse(playUrl)).build())
                                    videoPlayer.prepare()
                                    videoPlayer.playWhenReady = true
                                }
                            }
                        }
                        androidx.compose.runtime.DisposableEffect(videoPlayer) {
                            onDispose {
                                com.example.utils.ExoPlayerUtils.safeRelease(videoPlayer)
                            }
                        }
                        val isPlayingOrReady = pState == androidx.media3.common.Player.STATE_READY || pState == androidx.media3.common.Player.STATE_BUFFERING
                        androidx.compose.animation.AnimatedVisibility(
                            visible = !isPlayingOrReady,
                            enter = androidx.compose.animation.fadeIn(),
                            exit = androidx.compose.animation.fadeOut()
                        ) {
                            val posterUrl = remember(videoToPlay.videoUrl, videoToPlay.thumbnailUrl) {
                                com.example.utils.MediaResolver.resolveVideoPosterUrl(videoToPlay.videoUrl, videoToPlay.thumbnailUrl)
                                    .ifBlank { videoToPlay.thumbnailUrl }
                            }
                            if (posterUrl.isNotBlank()) {
                                AsyncImage(
                                    model = com.example.utils.ExoPlayerUtils.buildFastPosterRequest(videoContext, posterUrl),
                                    contentDescription = "Video Thumbnail",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                        }
                        
                        androidx.compose.ui.viewinterop.AndroidView(
                            factory = { ctx ->
                                com.example.utils.ExoPlayerUtils.createTexturePlayerView(
                                    ctx,
                                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                                ).apply {
                                    useController = true
                                    player = videoPlayer
                                }
                            },
                            onRelease = { playerView ->
                                playerView.player = null
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                        
                        // Close button on top-right
                        IconButton(
                            onClick = { previewVideo = null },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(16.dp)
                                .background(Color.Black.copy(alpha = 0.5f), CircleShape)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Close Preview", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
    BackHandler {
        if (showFollowList) {
            showFollowList = false
        } else if (previewVideo != null) {
            previewVideo = null
        } else {
            onDismiss()
        }
    }
}

@Composable
fun ProfileStat(value: String, label: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(value, color = androidx.compose.ui.graphics.Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        Spacer(modifier = Modifier.height(2.dp))
        Text(label, color = androidx.compose.ui.graphics.Color.White.copy(alpha = 0.5f), fontSize = 11.sp)
    }
}

@Composable
fun InstagramShimmerLoading() {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFF0F0F12))
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Bar Rainbow Dust Placeholder
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                com.example.ui.effects.RainbowDustPlaceholder(
                    modifier = Modifier
                        .height(24.dp)
                        .width(110.dp),
                    shape = RoundedCornerShape(6.dp),
                    speckCount = 48,
                    seedOffset = 10
                )
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    com.example.ui.effects.RainbowDustPlaceholder(modifier = Modifier.size(24.dp), shape = CircleShape, speckCount = 30, seedOffset = 70)
                    com.example.ui.effects.RainbowDustPlaceholder(modifier = Modifier.size(24.dp), shape = CircleShape, speckCount = 30, seedOffset = 110)
                }
            }

            // Stories Tray Rainbow Dust Placeholder
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                repeat(5) { idx ->
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        com.example.ui.effects.RainbowDustPlaceholder(
                            modifier = Modifier.size(64.dp),
                            shape = CircleShape,
                            speckCount = 80,
                            seedOffset = 160 + idx * 90
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        com.example.ui.effects.RainbowDustPlaceholder(
                            modifier = Modifier
                                .height(10.dp)
                                .width(46.dp),
                            shape = RoundedCornerShape(3.dp),
                            speckCount = 32,
                            seedOffset = 200 + idx * 90
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // Reels / Feed Card Rainbow Dust Placeholder
            Column(modifier = Modifier.fillMaxWidth().weight(1f)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    com.example.ui.effects.RainbowDustPlaceholder(
                        modifier = Modifier.size(36.dp),
                        shape = CircleShape,
                        speckCount = 48,
                        seedOffset = 650
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        com.example.ui.effects.RainbowDustPlaceholder(
                            modifier = Modifier.height(12.dp).width(90.dp),
                            shape = RoundedCornerShape(3.dp),
                            speckCount = 40,
                            seedOffset = 710
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        com.example.ui.effects.RainbowDustPlaceholder(
                            modifier = Modifier.height(9.dp).width(50.dp),
                            shape = RoundedCornerShape(2.dp),
                            speckCount = 28,
                            seedOffset = 760
                        )
                    }
                }

                // Main media box with Rainbow Dust + 12-speck Orbit Spinner
                com.example.ui.effects.RainbowDustPlaceholder(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    shape = RoundedCornerShape(0.dp),
                    speckCount = 650,
                    seedOffset = 800
                ) {
                    com.example.ui.effects.RainbowOrbitSpinner(
                        size = 44.dp,
                        modifier = Modifier.align(Alignment.Center)
                    )
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                        repeat(3) { idx ->
                            com.example.ui.effects.RainbowDustPlaceholder(
                                modifier = Modifier.size(24.dp),
                                shape = CircleShape,
                                speckCount = 28,
                                seedOffset = 1500 + idx * 35
                            )
                        }
                    }
                    com.example.ui.effects.RainbowDustPlaceholder(
                        modifier = Modifier.size(24.dp),
                        shape = RoundedCornerShape(3.dp),
                        speckCount = 28,
                        seedOffset = 1620
                    )
                }

                com.example.ui.effects.RainbowDustPlaceholder(
                    modifier = Modifier.padding(start = 14.dp).height(12.dp).width(120.dp),
                    shape = RoundedCornerShape(3.dp),
                    speckCount = 42,
                    seedOffset = 1680
                )
                Spacer(modifier = Modifier.height(6.dp))
                com.example.ui.effects.RainbowDustPlaceholder(
                    modifier = Modifier.padding(start = 14.dp).height(11.dp).width(200.dp),
                    shape = RoundedCornerShape(3.dp),
                    speckCount = 52,
                    seedOffset = 1730
                )
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}

data class BombParticle(
    val id: Int,
    val emoji: String,
    val initialSpeedX: Float,
    val initialSpeedY: Float,
    val rotationSpeed: Float,
    val scaleFactor: Float,
    val maxProgress: Float = kotlin.random.Random.nextFloat() * 0.3f + 0.7f
)

@Composable
fun BombExplosionAnimation(
    offset: androidx.compose.ui.geometry.Offset,
    onFinished: () -> Unit
) {
    val progress = remember { Animatable(0f) }
    val density = LocalDensity.current
    val isCentered = offset == androidx.compose.ui.geometry.Offset.Zero

    val particles = remember {
        val emojis = listOf("❤️", "🔥", "✨", "⭐", "💥", "❤️", "💖", "⚡")
        List(35) { i ->
            val angle = kotlin.random.Random.nextFloat() * 2f * Math.PI.toFloat()
            val speed = kotlin.random.Random.nextFloat() * 300f + 150f
            val speedX = kotlin.math.cos(angle) * speed
            val speedY = kotlin.math.sin(angle) * speed - 150f
            BombParticle(
                id = i,
                emoji = emojis[kotlin.random.Random.nextInt(emojis.size)],
                initialSpeedX = speedX,
                initialSpeedY = speedY,
                rotationSpeed = kotlin.random.Random.nextFloat() * 720f - 360f,
                scaleFactor = kotlin.random.Random.nextFloat() * 0.6f + 0.6f
            )
        }
    }

    LaunchedEffect(Unit) {
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 1000, easing = LinearOutSlowInEasing)
        )
        onFinished()
    }

    val t = progress.value

    Box(
        modifier = Modifier.fillMaxSize()
    ) {
        val offsetX = with(density) { offset.x.toDp() }
        val offsetY = with(density) { offset.y.toDp() }

        if (t < 0.35f) {
            val bombProgress = t / 0.35f
            val bombScale = if (bombProgress < 0.7f) {
                (bombProgress / 0.7f) * 1.8f
            } else {
                1.8f - ((bombProgress - 0.7f) / 0.3f) * 0.4f
            }
            val shakeX = if (bombProgress > 0.6f) {
                kotlin.math.sin(bombProgress * 50f) * 15f
            } else 0f

            Box(
                modifier = if (isCentered) {
                    Modifier
                        .align(Alignment.Center)
                        .graphicsLayer {
                            scaleX = bombScale
                            scaleY = bombScale
                            translationX = shakeX
                        }
                } else {
                    Modifier
                        .offset(
                            x = offsetX - 35.dp + with(density) { shakeX.toDp() },
                            y = offsetY - 35.dp
                        )
                        .graphicsLayer {
                            scaleX = bombScale
                            scaleY = bombScale
                        }
                },
                contentAlignment = Alignment.Center
            ) {
                Text("💣", fontSize = 40.sp)
            }
        }

        if (t >= 0.3f && t < 0.6f) {
            val flashProgress = (t - 0.3f) / 0.3f
            val flashScale = 1f + flashProgress * 2.5f
            val flashAlpha = 1f - flashProgress

            Box(
                modifier = if (isCentered) {
                    Modifier
                        .align(Alignment.Center)
                        .graphicsLayer {
                            scaleX = flashScale
                            scaleY = flashScale
                            alpha = flashAlpha
                        }
                } else {
                    Modifier
                        .offset(x = offsetX - 50.dp, y = offsetY - 50.dp)
                        .graphicsLayer {
                            scaleX = flashScale
                            scaleY = flashScale
                            alpha = flashAlpha
                        }
                },
                contentAlignment = Alignment.Center
            ) {
                Text("💥", fontSize = 60.sp)
            }
        }

        if (t >= 0.3f) {
            val pt = (t - 0.3f) / 0.7f

            particles.forEach { particle ->
                val px = particle.initialSpeedX * pt
                val py = particle.initialSpeedY * pt + 400f * pt * pt
                
                val pScale = (1f - pt) * particle.scaleFactor
                val pAlpha = (1f - pt).coerceIn(0f, 1f)
                val pRotation = particle.rotationSpeed * pt

                Box(
                    modifier = if (isCentered) {
                        Modifier
                            .align(Alignment.Center)
                            .offset(
                                x = with(density) { px.toDp() },
                                y = with(density) { py.toDp() }
                            )
                            .graphicsLayer {
                                scaleX = pScale
                                scaleY = pScale
                                alpha = pAlpha
                                rotationZ = pRotation
                            }
                    } else {
                        Modifier
                            .offset(
                                x = offsetX - 15.dp + with(density) { px.toDp() },
                                y = offsetY - 15.dp + with(density) { py.toDp() }
                            )
                            .graphicsLayer {
                                scaleX = pScale
                                scaleY = pScale
                                alpha = pAlpha
                                rotationZ = pRotation
                            }
                    },
                    contentAlignment = Alignment.Center
                ) {
                    Text(particle.emoji, fontSize = 24.sp)
                }
            }
        }
    }
}

@Composable
fun FloatingHeartsOverlay(origin: androidx.compose.ui.geometry.Offset, onComplete: () -> Unit) {
    // Snappier 1.5 seconds total animation
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1500)
        onComplete()
    }
    
    // Create multiple hearts with faster movement
    val hearts = remember { List(12) { 
        FloatingHeartData(
            delay = (0..500).random().toLong(),
            xDrift = (-120..120).random().toFloat(),
            yDrift = (-600..-300).random().toFloat(),
            scale = (6..14).random() / 10f,
            duration = (800..1200).random()
        )
    } }
    
    Box(modifier = Modifier.fillMaxSize()) {
        // The main big heart (snappier)
        var mainHeartVisible by remember { mutableStateOf(false) }
        LaunchedEffect(Unit) {
            mainHeartVisible = true
            kotlinx.coroutines.delay(600)
            mainHeartVisible = false
        }
        val mainScale by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (mainHeartVisible) 1.3f else 0f,
            animationSpec = androidx.compose.animation.core.spring(
                dampingRatio = androidx.compose.animation.core.Spring.DampingRatioMediumBouncy,
                stiffness = androidx.compose.animation.core.Spring.StiffnessMedium
            )
        )
        val mainAlpha by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (mainHeartVisible) 1f else 0f,
            animationSpec = androidx.compose.animation.core.tween(200)
        )
        Icon(
            imageVector = Icons.Default.Favorite,
            contentDescription = null,
            tint = Color(0xFFFE2C55).copy(alpha = mainAlpha),
            modifier = Modifier
                .offset(
                    x = with(LocalDensity.current) { origin.x.toDp() - 50.dp },
                    y = with(LocalDensity.current) { origin.y.toDp() - 50.dp }
                )
                .size(100.dp)
                .scale(mainScale)
        )

        // Radial floating hearts (faster)
        hearts.forEach { heart ->
            var isAnimating by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                kotlinx.coroutines.delay(heart.delay)
                isAnimating = true
            }
            if (isAnimating) {
                val progress by androidx.compose.animation.core.animateFloatAsState(
                    targetValue = 1f,
                    animationSpec = androidx.compose.animation.core.tween(heart.duration, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                )
                
                val currentX = origin.x + (heart.xDrift * progress) + (kotlin.math.sin(progress * 12f) * 40f)
                val currentY = origin.y + (heart.yDrift * progress)
                val alpha = 1f - progress
                
                Icon(
                    imageVector = Icons.Default.Favorite,
                    contentDescription = null,
                    tint = Color(0xFFFE2C55).copy(alpha = alpha),
                    modifier = Modifier
                        .offset(
                            x = with(LocalDensity.current) { currentX.toDp() - 15.dp },
                            y = with(LocalDensity.current) { currentY.toDp() - 15.dp }
                        )
                        .size((30 * heart.scale).dp)
                        .scale(0.5f + (0.5f * (1f - progress)))
                )
            }
        }
    }
}

data class FloatingHeartData(
    val delay: Long,
    val xDrift: Float,
    val yDrift: Float,
    val scale: Float,
    val duration: Int
)

@Composable
fun ScrollingText(text: String, modifier: Modifier = Modifier, style: androidx.compose.ui.text.TextStyle) {
    val scrollState = androidx.compose.foundation.rememberScrollState()
    var shouldAnimate by remember { mutableStateOf(true) }
    
    LaunchedEffect(shouldAnimate) {
        while (shouldAnimate) {
            if (scrollState.maxValue <= 0) {
                kotlinx.coroutines.delay(1500)
                continue
            }
            scrollState.animateScrollTo(
                scrollState.maxValue,
                animationSpec = androidx.compose.animation.core.tween(
                    durationMillis = 3000,
                    delayMillis = 1000,
                    easing = androidx.compose.animation.core.LinearEasing
                )
            )
            scrollState.scrollTo(0)
            kotlinx.coroutines.delay(1000)
        }
    }

    Box(modifier = modifier.fillMaxWidth(0.5f)) {
        androidx.compose.foundation.layout.Row(
            modifier = Modifier.horizontalScroll(scrollState, false)
        ) {
            Text(
                text = "$text • $text • ",
                style = style,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun SpinningReelAudioArt(
    imageUrl: String,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val infiniteTransition = rememberInfiniteTransition(label = "vinyl")
    val angleState = infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(4000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "vinyl_rotation"
    )
    val artRequest = remember(imageUrl) {
        com.example.utils.ExoPlayerUtils.buildFastPosterRequest(context, imageUrl, 120, 120)
    }
    Box(
        modifier = Modifier
            .size(34.dp)
            .graphicsLayer { rotationZ = angleState.value }
            .clip(RoundedCornerShape(8.dp))
            .background(Color(0xFF1E1E1E))
            .border(1.5.dp, Color.White, RoundedCornerShape(8.dp))
            .bounceClick()
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        AsyncImage(
            model = artRequest,
            contentDescription = "Audio Art",
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
    }
}

@Composable
fun FollowButton(
    isFollowing: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(8.dp))
            .background(Color.Black.copy(alpha = 0.22f))
            .border(1.dp, Color.White.copy(alpha = 0.72f), RoundedCornerShape(8.dp))
            .bounceClick()
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 13.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = if (isFollowing) "Following" else "Follow",
            color = Color.White,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold,
            maxLines = 1
        )
    }
}

@Composable
fun ReelActionRail(
    isLiked: Boolean,
    likesCount: Int,
    doubleTapTrigger: Int,
    commentsCount: Int,
    isReposted: Boolean,
    repostsCount: Int,
    sharesCount: Int,
    isSaved: Boolean,
    savesCount: Int,
    onLikeClick: () -> Unit,
    onLikesCountClick: () -> Unit,
    onCommentClick: () -> Unit,
    onRepostClick: () -> Unit,
    onShareClick: () -> Unit,
    onSaveClick: () -> Unit,
    onMoreClick: () -> Unit,
    modifier: Modifier = Modifier,
    isRepostBusy: Boolean = false,
    onCommentLongClick: () -> Unit = {},
    onGiftClick: (() -> Unit)? = null
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(48.dp)
                .padding(bottom = 18.dp)
        ) {
            AnimatedLikeButton(
                isLiked = isLiked,
                animationTrigger = doubleTapTrigger,
                iconSize = 28.dp,
                unlikedColor = Color.White,
                onClick = onLikeClick
            )
            Spacer(modifier = Modifier.height(6.dp))
            Box(
                modifier = Modifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onLikesCountClick
                    )
            ) {
                Text(
                    text = com.example.utils.NumberFormatUtils.formatCount(likesCount),
                    color = Color.White,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(48.dp)
                .bounceClick(enableHaptics = false)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onCommentClick,
                    onLongClick = onCommentLongClick
                )
                .padding(bottom = 18.dp)
        ) {
            Icon(
                imageVector = InstagramIcons.CommentOutline,
                contentDescription = "Comment",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = com.example.utils.NumberFormatUtils.formatCount(commentsCount),
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.width(48.dp).padding(bottom = 18.dp)
        ) {
            InstagramRepostButton(
                isReposted = isReposted,
                repostCount = repostsCount,
                enabled = !isRepostBusy,
                iconSize = 28.dp,
                inactiveTint = Color.White,
                activeTint = Color(0xFF00E676),
                isVerticalLayout = true,
                formatCount = { com.example.utils.NumberFormatUtils.formatCount(it) },
                onClick = onRepostClick
            )
        }

        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.width(48.dp).padding(bottom = 18.dp)
        ) {
            InstagramShareButton(
                shareCount = sharesCount,
                iconSize = 28.dp,
                tint = Color.White,
                isVerticalLayout = true,
                formatCount = { com.example.utils.NumberFormatUtils.formatCount(it) },
                onClick = onShareClick
            )
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .width(48.dp)
                .bounceClick(enableHaptics = false)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onSaveClick
                )
                .padding(bottom = 18.dp)
        ) {
            Icon(
                imageVector = if (isSaved) InstagramIcons.BookmarkFilled else InstagramIcons.BookmarkOutline,
                contentDescription = "Save",
                tint = Color.White,
                modifier = Modifier.size(28.dp)
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = com.example.utils.NumberFormatUtils.formatCount(savesCount),
                color = Color.White,
                fontSize = 13.sp,
                lineHeight = 18.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }

        if (onGiftClick != null) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(48.dp)
                    .bounceClick(enableHaptics = false)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = onGiftClick
                    )
                    .padding(bottom = 14.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(34.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                listOf(Color(0xFFFF2A6D).copy(alpha = 0.85f), Color(0xFFFFB300).copy(alpha = 0.9f))
                            )
                        )
                        .border(1.dp, Color.White.copy(alpha = 0.45f), CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.Default.CardGiftcard,
                        contentDescription = "Send Gift",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .bounceClick(enableHaptics = false)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = onMoreClick
                )
                .padding(top = 2.dp)
        ) {
            Icon(
                imageVector = SocialGlyphs.more,
                contentDescription = "More options",
                tint = Color.White,
                modifier = Modifier.size(26.dp)
            )
        }
    }
}

