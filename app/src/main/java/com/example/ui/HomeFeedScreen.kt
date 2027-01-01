package com.example.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.zIndex


import com.example.viewmodel.StoryViewModel

import android.widget.Toast
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.launch
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.outlined.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle

import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import com.example.ui.UserLiveAvatar
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import coil.compose.rememberAsyncImagePainter
import com.example.model.Video
import com.example.model.User
import com.example.model.StoryUiModel
import com.example.model.RepositoryManager
import com.example.viewmodel.VideoViewModel
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.common.MediaItem
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.ui.PlayerView
import androidx.compose.animation.core.*
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectTapGestures

import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.AccountCircle
import com.example.utils.bounceClick

@OptIn(ExperimentalMaterial3Api::class)

@Composable
fun HomeFeedScreen(
    viewModel: VideoViewModel,
    storyViewModel: StoryViewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
    onNavigate: (String) -> Unit
) {
    val videos by viewModel.videos.collectAsStateWithLifecycle()
    val context = androidx.compose.ui.platform.LocalContext.current
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val allStories by storyViewModel.stories.collectAsStateWithLifecycle()
    
    val currentUserRealtime by RepositoryManager.currentUserState.collectAsStateWithLifecycle()
    val activeSavedAcc by com.example.auth.MultiAccountManager.activeAccount.collectAsStateWithLifecycle()

    var currentUserId by remember { mutableStateOf(RepositoryManager.getCurrentUserId()) }
    var currentUsername by remember { mutableStateOf(currentUserRealtime?.username ?: activeSavedAcc?.username ?: "") }
    var userAvatar by remember { mutableStateOf(currentUserRealtime?.avatarUrl ?: activeSavedAcc?.avatarUrl ?: "") }

    LaunchedEffect(currentUserRealtime, activeSavedAcc) {
        currentUserId = RepositoryManager.getCurrentUserId()
        currentUserRealtime?.let { u ->
            if (u.username.isNotEmpty()) currentUsername = u.username
            if (u.avatarUrl.isNotEmpty()) userAvatar = u.avatarUrl
        } ?: run {
            activeSavedAcc?.let { acc ->
                if (acc.username.isNotEmpty()) currentUsername = acc.username
                if (acc.avatarUrl.isNotEmpty()) userAvatar = acc.avatarUrl
            }
        }
    }

    var selectedVideoForComments by remember { mutableStateOf<com.example.model.Video?>(null) }
    var selectedVideoForLikes by remember { mutableStateOf<com.example.model.Video?>(null) }
    var selectedVideoForShare by remember { mutableStateOf<com.example.model.Video?>(null) }
    var selectedVideoForOptions by remember { mutableStateOf<com.example.model.Video?>(null) }
    var selectedVideoForRepost by remember { mutableStateOf<com.example.model.Video?>(null) }
    var showCreateStoryDialog by remember { mutableStateOf(false) }
    var storyVideoToShare by remember { mutableStateOf<com.example.model.Video?>(null) }
    var selectedStoryGroup by remember { mutableStateOf<Pair<List<StoryUiModel>, Int>?>(null) }
    var selectedLiveStory by remember { mutableStateOf<StoryUiModel?>(null) }
    HideBottomNavWhileActive(
        key = "home_feed_overlays",
        active = selectedVideoForComments != null ||
            selectedVideoForLikes != null ||
            selectedVideoForShare != null ||
            selectedVideoForOptions != null ||
            selectedVideoForRepost != null ||
            showCreateStoryDialog ||
            storyVideoToShare != null ||
            selectedStoryGroup != null ||
            selectedLiveStory != null
    )
    var feedSuggestedUsers by remember { mutableStateOf(com.example.ui.GlobalState.cachedHomeSuggestions) }
    var activeHomeAds by remember { mutableStateOf(com.example.ui.GlobalState.cachedHomeAds) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        val uid = RepositoryManager.getCurrentUserId()
        currentUserId = uid
        val now = System.currentTimeMillis()
        val extrasFresh = (now - com.example.ui.GlobalState.lastHomeExtrasFetchMs) < 60_000L &&
            com.example.ui.GlobalState.cachedHomeSuggestions.isNotEmpty()
        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            kotlinx.coroutines.coroutineScope {
                val userJob = if (uid.isNotBlank() && (userAvatar.isEmpty() || currentUsername.isEmpty())) {
                    launch {
                        try {
                            val userDoc = RepositoryManager.firestore.collection("users").document(uid).get().await()
                            val avatar = userDoc.getString("avatar_url") ?: userDoc.getString("profilePicUrl") ?: ""
                            val uname = userDoc.getString("username") ?: ""
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                if (avatar.isNotEmpty()) userAvatar = avatar
                                if (uname.isNotEmpty()) currentUsername = uname
                            }
                        } catch (e: Exception) {
                            android.util.Log.w("HomeFeedScreen", "User doc fetch skipped: ${e.message}")
                        }
                    }
                } else null

                val suggestionsJob = if (!extrasFresh) launch {
                    try {
                        val suggestions = RepositoryManager.socialRepository.getModularRecommendations(limit = 15)
                        com.example.ui.GlobalState.cachedHomeSuggestions = suggestions
                        com.example.ui.GlobalState.lastHomeExtrasFetchMs = System.currentTimeMillis()
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            feedSuggestedUsers = suggestions
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("HomeFeedScreen", "Suggestions fetch error: ${e.message}")
                    }
                } else null

                val adsJob = if (!extrasFresh) launch {
                    try {
                        val ads = com.example.repository.AdvertisingRepository.getEligibleAdsForPlacement(
                            com.example.model.AdPlacement.HOME_FEED,
                            uid
                        )
                        com.example.ui.GlobalState.cachedHomeAds = ads
                        kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                            activeHomeAds = ads
                        }
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        android.util.Log.w("HomeFeedScreen", "Ads fetch error: ${e.message}")
                    }
                } else null
                userJob?.join()
                suggestionsJob?.join()
                adsJob?.join()
            }
        }
    }
    
    val initialHomeScroll = remember { com.example.ui.GlobalState.getScroll("home_feed") }
    val listState = androidx.compose.foundation.lazy.rememberLazyListState(
        initialFirstVisibleItemIndex = initialHomeScroll.first,
        initialFirstVisibleItemScrollOffset = initialHomeScroll.second
    )
    DisposableEffect(listState) {
        onDispose {
            com.example.ui.GlobalState.saveScroll(
                "home_feed",
                listState.firstVisibleItemIndex,
                listState.firstVisibleItemScrollOffset
            )
        }
    }
    LaunchedEffect(videos, com.example.ui.GlobalState.targetVideoId.value) {
        val targetId = com.example.ui.GlobalState.targetVideoId.value
        if (targetId != null && videos.isNotEmpty()) {
            val index = videos.indexOfFirst { it.id == targetId }
            if (index in videos.indices) {
                try {
                    val targetItem = (index + 3).coerceAtMost((listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(index + 3))
                    listState.scrollToItem(targetItem)
                } catch (_: Exception) {}
                com.example.ui.GlobalState.targetVideoId.value = null
            }
        }
    }

    LaunchedEffect(showCreateStoryDialog, storyVideoToShare) {
        if (showCreateStoryDialog || storyVideoToShare != null) {
            com.example.utils.GlobalMediaSessionManager.requestFocus(com.example.utils.MediaSource.STORY, context)
        }
    }

    if (showCreateStoryDialog || storyVideoToShare != null) {
        val targetVideo = storyVideoToShare
        val targetVaultMedia = targetVideo?.let {
            com.example.repository.ExclusiveContentRepository.getCachedVaultMedia(it.id)
        }
        val targetMediaUri = (targetVaultMedia?.mediaUrl?.takeIf { it.isNotEmpty() }
            ?: targetVideo?.videoUrl?.takeIf { it.isNotEmpty() }
            ?: targetVaultMedia?.postUrls?.firstOrNull()?.takeIf { it.isNotEmpty() }
            ?: targetVideo?.videoUrls?.firstOrNull()?.takeIf { it.isNotEmpty() }
            ?: targetVaultMedia?.thumbnailUrl?.takeIf { it.isNotEmpty() }
            ?: targetVideo?.thumbnailUrl?.takeIf { it.isNotEmpty() })
            ?.let { android.net.Uri.parse(it) }

        val resolvedThumb = (targetVaultMedia?.thumbnailUrl?.takeIf { it.isNotEmpty() }
            ?: targetVideo?.thumbnailUrl?.takeIf { it.isNotEmpty() }
            ?: targetVideo?.videoUrl?.let { com.example.utils.MediaResolver.resolveVideoPosterUrl(it, "") })

        StoryCreatorDialog(
            onDismiss = { 
                showCreateStoryDialog = false
                storyVideoToShare = null
                com.example.utils.GlobalMediaSessionManager.requestFocus(com.example.utils.MediaSource.HOME_FEED, context)
            },
            repostedPostId = targetVideo?.id,
            isReback = targetVideo != null,
            mentionedUserId = targetVideo?.user?.id,
            mentionedUsername = targetVideo?.user?.username,
            initialMediaUri = targetMediaUri,
            repostThumbnailUrl = resolvedThumb,
            initialMediaIsVideo = targetVideo?.let { !it.isMediaAnImage }
        )
    }

    val isRefreshing by viewModel.isRefreshing.collectAsStateWithLifecycle()
    val homeRefreshTrigger by com.example.ui.GlobalState.homeFeedRefreshTrigger.collectAsStateWithLifecycle()
    val feedShuffleTrigger by com.example.ui.GlobalState.feedRandomShuffleTrigger.collectAsStateWithLifecycle()
    LaunchedEffect(homeRefreshTrigger) {
        if (homeRefreshTrigger > 0L) {
            try {
                listState.animateScrollToItem(0)
            } catch (_: Exception) {}
            viewModel.refreshVideos(randomize = true)
            storyViewModel.refreshStories()
        }
    }
    LaunchedEffect(feedShuffleTrigger) {
        if (feedShuffleTrigger > 0L) {
            try {
                listState.animateScrollToItem(0)
            } catch (_: Exception) {}
            viewModel.refreshVideos(randomize = true)
            storyViewModel.refreshStories()
        }
    }
    var unreadNotificationsCount by remember { mutableStateOf(0) }
    var unreadMessagesCount by remember { mutableStateOf(0) }
    DisposableEffect(currentUserId) {
        var notifReg: com.google.firebase.firestore.ListenerRegistration? = null
        var chatsReg: com.google.firebase.firestore.ListenerRegistration? = null
        if (currentUserId.isNotEmpty()) {
            try {
                notifReg = com.example.model.RepositoryManager.firestore.collection("users").document(currentUserId).collection("notifications")
                    .whereEqualTo("isRead", false)
                    .addSnapshotListener { snap, _ ->
                        if (snap != null) {
                            unreadNotificationsCount = snap.documents.size
                        }
                    }
            } catch (_: Exception) {}

            // Real unread messages listener
            try {
                chatsReg = com.example.model.RepositoryManager.firestore.collection("users").document(currentUserId).collection("chats")
                    .addSnapshotListener { snap, _ ->
                        if (snap != null) {
                            try {
                                var sumUnread = 0
                                for (doc in snap.documents) {
                                    val unread = (doc.get("unreadCount") as? Number)?.toLong() ?: 0L
                                    if (unread > 0) sumUnread += unread.toInt()
                                }
                                unreadMessagesCount = sumUnread
                            } catch (_: Exception) {}
                        }
                    }
            } catch (_: Exception) {}
        }
        onDispose {
            notifReg?.remove()
            chatsReg?.remove()
        }
    }

    val isAppDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val topGlassBg = if (isAppDark) Color(0xD0121216) else Color(0xD8FFFFFF)
    val bottomLineBrush = if (isAppDark) {
        Brush.horizontalGradient(
            listOf(
                Color.White.copy(alpha = 0.04f),
                Color.White.copy(alpha = 0.18f),
                Color.White.copy(alpha = 0.04f)
            )
        )
    } else {
        Brush.horizontalGradient(
            listOf(
                Color.Black.copy(alpha = 0.04f),
                Color.Black.copy(alpha = 0.10f),
                Color.Black.copy(alpha = 0.04f)
            )
        )
    }
    val contentTextColor = if (isAppDark) Color.White else Color(0xFF141416)

    val statusBarTopPadding = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarBottomPadding = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    com.example.ui.components.LiquidMeshBackground(
        modifier = Modifier.fillMaxSize(),
        isDark = isAppDark
    ) {

            // Main Content Area
            DisposableEffect(Unit) {
                com.example.utils.GlobalMediaSessionManager.requestFocus(com.example.utils.MediaSource.HOME_FEED, context)
                com.example.utils.GlobalFeedAudioState.setSoundEnabled(true)
                onDispose {
                    com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.HOME_FEED)
                }
            }

            var selectedFeedMode by remember { mutableStateOf("FOR_YOU") } // FOR_YOU, FOLLOWING, FAVORITES
            val socialLists = rememberSocialLists(currentUserId)
            var followingCreatorIds by remember { mutableStateOf<Set<String>>(emptySet()) }
            var homeRepostToastTarget by remember { mutableStateOf<Pair<com.example.model.Video, () -> Unit>?>(null) }
            LaunchedEffect(homeRepostToastTarget) {
                if (homeRepostToastTarget != null) {
                    kotlinx.coroutines.delay(com.example.ui.motion.SocialMotion.DurationRepostToastHoldMs)
                    homeRepostToastTarget = null
                }
            }

            LaunchedEffect(currentUserId) {
                if (currentUserId.isNotEmpty()) {
                    try {
                        val followingSnap = RepositoryManager.firestore.collection("users").document(currentUserId).collection("following").get().await()
                        followingCreatorIds = followingSnap.documents.map { it.id }.toSet()
                    } catch (_: Exception) {}
                }
            }

            val displayedVideos = remember(videos, selectedFeedMode, followingCreatorIds, socialLists) {
                val filtered = socialLists.filter(videos, selectedFeedMode, followingCreatorIds)
                if (selectedFeedMode != "FOR_YOU" && filtered.isEmpty()) videos else filtered
            }

            val playableVideos = remember(displayedVideos) {
                displayedVideos.filter { v ->
                    (!v.isMediaAnImage && v.videoUrl.isNotBlank()) ||
                    (v.isMediaAnImage && !com.example.api.attachedPostAudioUrl(v.musicTrackUrl, v.musicTrack).isNullOrBlank())
                }
            }
            val playableVideoIds = remember(playableVideos) { playableVideos.map { it.id }.toSet() }
            val isHomeFeedAllowed by com.example.utils.GlobalMediaSessionManager.isHomeFeedPlaybackAllowed.collectAsStateWithLifecycle()
            val isStoryActive by com.example.utils.GlobalMediaSessionManager.isStoryActive.collectAsStateWithLifecycle()

            val feedPositions = remember { com.example.utils.FeedPositions() }
            val lastPlayingIdRef = remember { arrayOf<String?>(null) }
            val playingVideoId by remember(playableVideos, isHomeFeedAllowed, isStoryActive, selectedStoryGroup, showCreateStoryDialog, storyVideoToShare) {
                derivedStateOf {
                    if (!isHomeFeedAllowed || isStoryActive || selectedStoryGroup != null || showCreateStoryDialog || storyVideoToShare != null) {
                        lastPlayingIdRef[0] = null
                        return@derivedStateOf null
                    }
                    val layoutInfo = listState.layoutInfo
                    val visibleItems = layoutInfo.visibleItemsInfo
                    if (visibleItems.isEmpty()) return@derivedStateOf null

                    val viewportStart = layoutInfo.viewportStartOffset
                    val viewportEnd = layoutInfo.viewportEndOffset
                    if (viewportEnd <= viewportStart) return@derivedStateOf null

                    val rows = visibleItems.mapNotNull { itemInfo ->
                        val rawKey = itemInfo.key as? String ?: return@mapNotNull null
                        val realId = rawKey.substringBeforeLast("_", rawKey)
                        if (realId !in playableVideoIds) return@mapNotNull null
                        com.example.utils.FeedRow(
                            id = realId,
                            top = itemInfo.offset,
                            size = itemInfo.size
                        )
                    }
                    val chosen = com.example.utils.activeFeedRow(
                        rows = rows,
                        start = viewportStart,
                        end = viewportEnd,
                        previous = lastPlayingIdRef[0]
                    )
                    lastPlayingIdRef[0] = chosen
                    chosen
                }
            }

            val firstVisibleFeedIdx by remember {
                derivedStateOf {
                    (listState.firstVisibleItemIndex - 3).coerceAtLeast(0)
                }
            }

            LaunchedEffect(playingVideoId, firstVisibleFeedIdx, displayedVideos) {
                if (displayedVideos.isNotEmpty()) {
                    val currentIdx = if (playingVideoId != null) {
                        displayedVideos.indexOfFirst { it.id == playingVideoId }.takeIf { it >= 0 } ?: firstVisibleFeedIdx
                    } else {
                        firstVisibleFeedIdx
                    }
                    com.example.utils.MediaPreloadManager.preloadFeedWindow(
                        context = context,
                        videos = displayedVideos,
                        currentIndex = currentIdx - 1,
                        videoCount = 3,
                        imageCount = 4
                    )
                }
            }

            val homeLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
            DisposableEffect(homeLifecycleOwner) {
                val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                    if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE || event == androidx.lifecycle.Lifecycle.Event.ON_STOP) {
                        com.example.utils.VideoCacheManager.cancelPrefetches()
                        com.example.utils.MediaPreloadManager.cancelPrefetches()
                    }
                }
                homeLifecycleOwner.lifecycle.addObserver(observer)
                onDispose {
                    homeLifecycleOwner.lifecycle.removeObserver(observer)
                    com.example.utils.VideoCacheManager.cancelPrefetches()
                    com.example.utils.MediaPreloadManager.cancelPrefetches()
                }
            }
        
            val shouldLoadMore by remember {
                derivedStateOf {
                    val total = listState.layoutInfo.totalItemsCount
                    val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    total > 0 && lastVisible >= total - 3
                }
            }
            LaunchedEffect(shouldLoadMore) {
                if (shouldLoadMore && !isLoading) {
                    viewModel.loadMore()
                }
            }

            val homePullRefreshState = rememberPullToRefreshState()
            val dismissedUpdateInfo by GlobalState.dismissedUpdateBannerInfo.collectAsStateWithLifecycle()

            PullToRefreshBox(
                isRefreshing = isRefreshing,
                state = homePullRefreshState,
                indicator = {
                    com.example.ui.components.SocialIndiaBrandPullToRefreshIndicator(
                        state = homePullRefreshState,
                        isRefreshing = isRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                onRefresh = {
                    viewModel.refreshVideos(randomize = true)
                    storyViewModel.refreshStories()
                    com.example.utils.GlobalMediaSessionManager.requestFocus(
                        com.example.utils.MediaSource.HOME_FEED,
                        context
                    )
                },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    state = listState,
                    contentPadding = PaddingValues(
                        top = statusBarTopPadding + 48.dp,
                        bottom = navBarBottomPadding + 104.dp
                    ),
                    modifier = Modifier.fillMaxSize()
                ) {
                    dismissedUpdateInfo?.let { pendingBanner ->
                        item(key = "dismissed_update_banner", contentType = "update_banner") {
                            com.example.ui.components.AnimatedHomeUpdateBanner(
                                versionName = pendingBanner.versionName,
                                releaseNotes = pendingBanner.notes.ifBlank { pendingBanner.updateMessage },
                                onUpdateClick = {
                                    GlobalState.forceReopenUpdateDialog.value = true
                                }
                            )
                        }
                    }

                    // Original Story Module Tray
                    item(key = "story_tray_header", contentType = "story_tray") {
                        OriginalStoryTray(
                            stories = allStories,
                            currentUserId = currentUserId,
                            userAvatar = userAvatar,
                            onStoryClick = { group, index -> 
                                // Immediate global media pause before opening story viewer
                                com.example.utils.GlobalMediaSessionManager.requestFocus(com.example.utils.MediaSource.STORY, context)
                                selectedStoryGroup = Pair(group, index) 
                            },
                            onLiveClick = { liveStory ->
                                try {
                                    val intent = android.content.Intent(context, com.example.ui.LiveActivity::class.java).apply {
                                        putExtra("liveID", liveStory.id)
                                        putExtra("userID", currentUserId)
                                        putExtra("userName", currentUsername.ifEmpty { "User" })
                                        putExtra("isHost", liveStory.userId == currentUserId)
                                        putExtra("hostUid", liveStory.userId)
                                        putExtra("hostUsername", liveStory.username)
                                        putExtra("hostAvatar", liveStory.avatarUrl)
                                    }
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    android.widget.Toast.makeText(context, "Unable to open live stream", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            onCreateStoryClick = {
                                if (!RepositoryManager.isRealUserLoggedIn()) {
                                    android.widget.Toast.makeText(context, "Please log in to share a story", android.widget.Toast.LENGTH_SHORT).show()
                                    onNavigate("auth")
                                } else {
                                    showCreateStoryDialog = true
                                }
                            }
                        )
                        androidx.compose.material3.HorizontalDivider(
                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f),
                            thickness = 0.5.dp
                        )
                        val homeActiveUpload by com.example.model.GlobalUploadManager.currentUpload.collectAsStateWithLifecycle()
                        homeActiveUpload?.takeIf { it.status != com.example.model.UploadStatus.IDLE }?.let { activeUp ->
                            Surface(
                                color = MaterialTheme.colorScheme.surface,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 14.dp, vertical = 9.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        if (activeUp.thumbnailUri != null) {
                                            AsyncImage(
                                                model = activeUp.thumbnailUri,
                                                contentDescription = null,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            val label = when (activeUp.status) {
                                                com.example.model.UploadStatus.SUCCESS -> "Posted to @${currentUsername.ifBlank { "you" }}"
                                                com.example.model.UploadStatus.ERROR -> activeUp.errorMessage?.ifBlank { "Upload failed" } ?: "Upload failed"
                                                else -> "Posting to @${currentUsername.ifBlank { "you" }}..."
                                            }
                                            Text(
                                                text = label,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = MaterialTheme.colorScheme.onSurface,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            LinearProgressIndicator(
                                                progress = { activeUp.progress.coerceIn(0.05f, 1f) },
                                                color = if (activeUp.status == com.example.model.UploadStatus.ERROR) Color(0xFFDC2626) else Color(0xFF0095F6),
                                                trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.10f),
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(2.5.dp)
                                                    .clip(RoundedCornerShape(2.dp))
                                            )
                                        }
                                        if (activeUp.status == com.example.model.UploadStatus.ERROR && activeUp.canRetry) {
                                            TextButton(onClick = { com.example.model.GlobalUploadManager.retryLastUpload(context) }) {
                                                Text("Retry", color = Color(0xFF0095F6), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                            }
                                        }
                                        if (activeUp.status == com.example.model.UploadStatus.ERROR || activeUp.status == com.example.model.UploadStatus.SUCCESS) {
                                            IconButton(
                                                onClick = { com.example.model.GlobalUploadManager.dismissUpload() },
                                                modifier = Modifier.size(28.dp)
                                            ) {
                                                Icon(Icons.Default.Close, contentDescription = "Dismiss upload", modifier = Modifier.size(16.dp))
                                            }
                                        }
                                    }
                                    HorizontalDivider(color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f), thickness = 0.5.dp)
                                }
                            }
                        }
                        // Creator Pro Suite Quick-Launch Strip (Crisp Vector Icons)
                        val proSuiteShortcuts = remember {
                            listOf(
                                Triple("Go Live", "__go_live__", Color(0xFFE52357) to Icons.Filled.Sensors),
                                Triple("Quick Story", "__quick_story__", Color(0xFFFF3366) to Icons.Filled.AutoAwesome),
                                Triple("Quick Reel", "upload", Color(0xFFFF6B35) to Icons.Filled.VideoCall),
                                Triple("Quick Follow", "discover_people", Color(0xFF0095F6) to Icons.Filled.PersonAdd),
                                Triple("World Map", "world_map", Color(0xFF00B8D4) to Icons.Filled.Public),
                                Triple("Social India AI", "ai_hub", Color(0xFF7928CA) to Icons.Filled.AutoAwesome),
                                Triple("Leaderboard", "leaderboard", Color(0xFFFFB300) to Icons.Filled.EmojiEvents),
                                Triple("Creator Studio", "creator_studio/overview", Color(0xFF008FA3) to Icons.Filled.Insights),
                                Triple("Frames & Themes", "cosmetics_store", Color(0xFF9C27B0) to Icons.Filled.Palette),
                                Triple("Brand Collabs", "brand_collabs", Color(0xFF10B981) to Icons.Filled.Handshake),
                                Triple("Watch Party", "watch_party/new", Color(0xFF00BCD4) to Icons.Filled.LiveTv),
                                Triple("Templates", "templates", Color(0xFFEE1D52) to Icons.Filled.AutoAwesomeMosaic)
                            )
                        }
                        androidx.compose.foundation.lazy.LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            items(proSuiteShortcuts.size, key = { proSuiteShortcuts[it].second }) { i ->
                                val (label, route, stylePair) = proSuiteShortcuts[i]
                                val (accent, iconVec) = stylePair
                                Surface(
                                    onClick = {
                                        if (route == "__quick_story__") {
                                            if (!RepositoryManager.isRealUserLoggedIn()) {
                                                android.widget.Toast.makeText(context, "Please log in to share a story", android.widget.Toast.LENGTH_SHORT).show()
                                                onNavigate("auth")
                                            } else {
                                                showCreateStoryDialog = true
                                            }
                                        } else if (route == "__go_live__") {
                                            if (!RepositoryManager.isRealUserLoggedIn()) {
                                                onNavigate("auth")
                                            } else {
                                                val intent = android.content.Intent(context, LiveActivity::class.java).apply {
                                                    putExtra("isHost", true)
                                                    putExtra("userName", currentUsername)
                                                    putExtra("hostUsername", currentUsername)
                                                    putExtra("hostAvatar", userAvatar)
                                                }
                                                runCatching { context.startActivity(intent) }.onFailure {
                                                    Toast.makeText(context, "Could not open Live Studio", Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        } else {
                                            onNavigate(route)
                                        }
                                    },
                                    shape = RoundedCornerShape(50),
                                    color = accent.copy(alpha = if (isAppDark) 0.16f else 0.10f),
                                    border = androidx.compose.foundation.BorderStroke(1.dp, accent.copy(alpha = 0.42f)),
                                    modifier = Modifier
                                        .minimumInteractiveComponentSize()
                                        .bounceClick(enableHaptics = false)
                                        .testTag("home_pro_shortcut_$i")
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        modifier = Modifier.padding(start = 7.dp, end = 12.dp, top = 6.dp, bottom = 6.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(22.dp)
                                                .clip(CircleShape)
                                                .background(accent.copy(alpha = 0.22f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = iconVec,
                                                contentDescription = label,
                                                tint = accent,
                                                modifier = Modifier.size(13.5.dp)
                                            )
                                        }
                                        Text(
                                            text = label,
                                            color = if (isAppDark) Color.White else Color(0xFF141418),
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                        }
                    }

                    // Instagram-Style Quick Reels Autoplay Strip with Creator ID
                    item(key = "home_quick_reels_strip", contentType = "quick_reels_strip") {
                        val quickReels = remember(displayedVideos) {
                            displayedVideos
                                .filter {
                                    !it.isMediaAnImage &&
                                        it.videoUrl.isNotBlank() &&
                                        !it.isExclusiveContent &&
                                        !it.isPaidPost &&
                                        !com.example.utils.MediaResolver.isDummyOrSampleUrl(it.videoUrl) &&
                                        !com.example.utils.MediaResolver.isEphemeralDeadHost(it.videoUrl)
                                }
                                .distinctBy { it.id }
                                .take(10)
                        }
                        if (quickReels.isNotEmpty()) {
                            val quickReelsRowState = androidx.compose.foundation.lazy.rememberLazyListState()
                            val activeQuickIdx by remember {
                                derivedStateOf { quickReelsRowState.firstVisibleItemIndex }
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(top = 6.dp, bottom = 10.dp)
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 14.dp, vertical = 4.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .weight(1f)
                                            .padding(end = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Icon(
                                            imageVector = SocialGlyphs.reels,
                                            contentDescription = "Quick Reels",
                                            tint = Color(0xFFEE1D52),
                                            modifier = Modifier.size(18.dp)
                                        )
                                        Text(
                                            text = "Quick Reels",
                                            color = MaterialTheme.colorScheme.onBackground,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 14.5.sp,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        Surface(
                                            shape = RoundedCornerShape(50),
                                            color = Color(0xFFEE1D52).copy(alpha = 0.16f)
                                        ) {
                                            Text(
                                                text = "REELS",
                                                color = Color(0xFFEE1D52),
                                                fontWeight = FontWeight.Black,
                                                fontSize = 9.sp,
                                                maxLines = 1,
                                                softWrap = false,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                    Box(
                                        modifier = Modifier
                                            .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                                            .bounceClick(pressedScale = 0.94f)
                                            .clickable { onNavigate("reels") }
                                            .padding(horizontal = 4.dp),
                                        contentAlignment = Alignment.CenterEnd
                                    ) {
                                        Text(
                                            text = "See all →",
                                            color = Color(0xFF0095F6),
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 12.sp,
                                            maxLines = 1,
                                            softWrap = false
                                        )
                                    }
                                }
                                androidx.compose.foundation.lazy.LazyRow(
                                    state = quickReelsRowState,
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    items(quickReels.size, key = { quickReels[it].id }) { idx ->
                                        val reel = quickReels[idx]
                                        val isAutoplaying = isHomeFeedAllowed &&
                                            idx == activeQuickIdx &&
                                            selectedStoryGroup == null &&
                                            !showCreateStoryDialog
                                        val primaryPoster = remember(reel.id, reel.thumbnailUrl, reel.videoUrl) {
                                            val candidate = com.example.utils.ExoPlayerUtils.peekExtractedPosterUri(reel.videoUrl)
                                                ?: com.example.utils.MediaResolver.resolveVideoPosterUrl(reel.videoUrl, reel.thumbnailUrl)
                                            if (com.example.utils.MediaResolver.isEphemeralDeadHost(candidate)) "" else candidate
                                        }
                                        var posterFailed by remember(reel.id, primaryPoster) { mutableStateOf(false) }
                                        var extractedPoster by remember(reel.id, reel.videoUrl) { mutableStateOf<String?>(null) }
                                        var miniPlayerFailed by remember(reel.id, reel.videoUrl) { mutableStateOf(false) }

                                        LaunchedEffect(reel.id, reel.videoUrl, primaryPoster, posterFailed) {
                                            if ((primaryPoster.isBlank() || posterFailed) && extractedPoster.isNullOrBlank()) {
                                                extractedPoster = com.example.utils.ExoPlayerUtils.getOrExtractRemoteVideoPoster(
                                                    context = context,
                                                    rawVideoUrl = reel.videoUrl
                                                )
                                            }
                                        }

                                        val posterUrl = remember(primaryPoster, posterFailed, extractedPoster, reel.user.avatarUrl) {
                                            val active = if (posterFailed) "" else primaryPoster
                                            active.ifBlank { extractedPoster.orEmpty() }
                                                .ifBlank {
                                                    reel.user.avatarUrl.takeIf {
                                                        it.isNotBlank() && !com.example.utils.MediaResolver.isEphemeralDeadHost(it)
                                                    }.orEmpty()
                                                }
                                        }
                                        val cardScale by animateFloatAsState(
                                            targetValue = if (isAutoplaying) 1.0f else 0.965f,
                                            animationSpec = com.example.ui.motion.SocialMotion.springSnappy(),
                                            label = "quick_reel_scale"
                                        )
                                        val creatorName = reel.user.username.ifBlank { "Creator" }
                                        val creatorAvatar = reel.user.avatarUrl
                                        val isCreatorVerified = reel.user.isVerified ||
                                            reel.user.verificationStatus == "approved" ||
                                            reel.user.verificationStatus == com.example.model.VerificationStatus.VERIFIED_ACTIVE

                                        Surface(
                                            onClick = {
                                                com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = reel.id
                                                onNavigate("reels")
                                            },
                                            shape = RoundedCornerShape(16.dp),
                                            color = Color(0xFF161925),
                                            border = androidx.compose.foundation.BorderStroke(
                                                width = if (isAutoplaying) 1.6.dp else 1.dp,
                                                brush = if (isAutoplaying) {
                                                    Brush.linearGradient(
                                                        listOf(Color(0xFFEE1D52), Color(0xFFFF9933), Color(0xFF8B5CF6))
                                                    )
                                                } else {
                                                    Brush.linearGradient(
                                                        listOf(
                                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.24f),
                                                            MaterialTheme.colorScheme.outline.copy(alpha = 0.24f)
                                                        )
                                                    )
                                                }
                                            ),
                                            modifier = Modifier
                                                .width(138.dp)
                                                .height(226.dp)
                                                .graphicsLayer {
                                                    scaleX = cardScale
                                                    scaleY = cardScale
                                                }
                                                .bounceClick(enableHaptics = false)
                                                .testTag("home_quick_reel_${reel.id}")
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .background(
                                                        Brush.linearGradient(
                                                            listOf(Color(0xFF281B42), Color(0xFF19223B), Color(0xFF10131D))
                                                        )
                                                    )
                                            ) {
                                                // Rich ambient fallback icon/initial so cards never appear dead black
                                                Box(
                                                    modifier = Modifier.fillMaxSize(),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    Text(
                                                        text = creatorName.firstOrNull()?.uppercaseChar()?.toString() ?: "▶",
                                                        color = Color.White.copy(alpha = 0.14f),
                                                        fontSize = 46.sp,
                                                        fontWeight = FontWeight.Black
                                                    )
                                                }
                                                // Fast cached poster underneath to avoid black frame during buffer
                                                if (posterUrl.isNotBlank()) {
                                                    AsyncImage(
                                                        model = com.example.utils.ExoPlayerUtils.buildFastPosterRequest(
                                                            context = context,
                                                            url = posterUrl,
                                                            widthPx = 400,
                                                            heightPx = 680,
                                                            onError = {
                                                                if (!posterFailed && posterUrl == primaryPoster && primaryPoster.isNotBlank()) {
                                                                    posterFailed = true
                                                                }
                                                            }
                                                        ),
                                                        contentDescription = reel.caption.take(40),
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                }
                                                // Live muted autoplay on active visible card only (low RAM)
                                                if (isAutoplaying && !miniPlayerFailed) {
                                                    MiniAutoPlayer(
                                                        videoUrl = reel.videoUrl,
                                                        modifier = Modifier.fillMaxSize(),
                                                        onPlaybackError = { miniPlayerFailed = true }
                                                    )
                                                }
                                                // Soft top & bottom gradients for legible Quick ID
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(
                                                            Brush.verticalGradient(
                                                                listOf(
                                                                    Color.Black.copy(alpha = 0.24f),
                                                                    Color.Transparent,
                                                                    Color.Black.copy(alpha = 0.78f)
                                                                )
                                                            )
                                                        )
                                                )
                                                // Top-right Autoplay/Reels pill
                                                Row(
                                                    modifier = Modifier
                                                        .align(Alignment.TopEnd)
                                                        .padding(8.dp)
                                                        .background(Color.Black.copy(alpha = 0.48f), CircleShape)
                                                        .padding(horizontal = 7.dp, vertical = 4.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    if (isAutoplaying && !miniPlayerFailed) {
                                                        com.example.ui.motion.AnimatedEqualizerBars(
                                                            isPlaying = true,
                                                            tint = Color(0xFFFF4D6D),
                                                            size = 11.dp
                                                        )
                                                    } else {
                                                        Icon(
                                                            imageVector = Icons.Filled.PlayArrow,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(12.dp)
                                                        )
                                                    }
                                                }
                                                // Bottom Creator Quick ID + Badge + Caption snippet
                                                Column(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomStart)
                                                        .fillMaxWidth()
                                                        .padding(horizontal = 8.dp, vertical = 8.dp),
                                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                                ) {
                                                    if (reel.caption.isNotBlank()) {
                                                        Text(
                                                            text = reel.caption,
                                                            color = Color.White.copy(alpha = 0.92f),
                                                            fontSize = 11.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis
                                                        )
                                                    }
                                                    Row(
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        modifier = Modifier
                                                            .fillMaxWidth()
                                                            .clickable {
                                                                val uid = reel.userId.ifBlank { reel.user.id }.trim()
                                                                if (uid.isNotBlank()) {
                                                                    onNavigate("profile/${android.net.Uri.encode(uid)}")
                                                                }
                                                            }
                                                    ) {
                                                        ChatUserAvatar(
                                                            userId = reel.userId.ifBlank { reel.user.id },
                                                            avatarUrl = creatorAvatar,
                                                            username = creatorName,
                                                            displayName = reel.user.displayName,
                                                            size = 22.dp
                                                        )
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Text(
                                                            text = "@$creatorName",
                                                            color = Color.White,
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 11.5.sp,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f, fill = false)
                                                        )
                                                        if (isCreatorVerified) {
                                                            Spacer(modifier = Modifier.width(3.dp))
                                                            VerificationBadge(
                                                                user = reel.user,
                                                                modifier = Modifier.size(12.dp),
                                                                showDialogOnClick = false
                                                            )
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                            androidx.compose.material3.HorizontalDivider(
                                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.08f),
                                thickness = 0.5.dp
                            )
                        }
                    }

                    // Skeleton Loading when videos are empty
                    if (isLoading && displayedVideos.isEmpty()) {
                        items(count = 3, key = { "home_skeleton_$it" }, contentType = { "post_skeleton" }) {
                            HomeFeedPostSkeleton()
                        }
                    } else if (!isLoading && displayedVideos.isEmpty()) {
                        // Polished Empty State
                        item {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 24.dp, vertical = 48.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(20.dp),
                                    colors = CardDefaults.cardColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)
                                    )
                                ) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(28.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(68.dp)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.CameraAlt,
                                                contentDescription = "Welcome to Social India",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(32.dp)
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(16.dp))
                                        Text(
                                            text = "No posts yet • Upload your first Reel",
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 18.sp,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                        )
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text(
                                            text = "Follow creators, see what's trending, or be the first to share your Reel with friends!",
                                            fontSize = 13.sp,
                                            color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                                            textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                            lineHeight = 18.sp
                                        )
                                        Spacer(modifier = Modifier.height(20.dp))
                                        Row(
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Button(
                                                onClick = { onNavigate("upload") },
                                                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary),
                                                shape = RoundedCornerShape(14.dp)
                                            ) {
                                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Upload Reel", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            }
                                            OutlinedButton(
                                                onClick = { onNavigate("discover") },
                                                shape = RoundedCornerShape(14.dp)
                                            ) {
                                                Icon(Icons.Default.Explore, contentDescription = null, modifier = Modifier.size(16.dp))
                                                Spacer(modifier = Modifier.width(6.dp))
                                                Text("Explore", fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                                            }
                                         }
                                    }
                                }
                            }
                        }
                        if (feedSuggestedUsers.isNotEmpty()) {
                            item {
                                QuickFollowHorizontalSection(
                                    suggestedUsers = feedSuggestedUsers,
                                    onNavigateToProfile = { uid ->
                                        if (uid.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(uid.trim())}")
                                    },
                                    onSeeAllClick = { onNavigate("discover_people") },
                                    onDismissUser = { dismissedUid ->
                                        scope.launch {
                                            RepositoryManager.socialRepository.dismissSuggestion(dismissedUid)
                                            feedSuggestedUsers = feedSuggestedUsers.filter { it.user.id != dismissedUid }
                                        }
                                    }
                                )
                            }
                        }
                    }

                    items(
                        count = displayedVideos.size,
                        key = { index -> "${displayedVideos[index].id}_$index" },
                        contentType = { "video_post_item" }
                    ) { index ->
                        val video = displayedVideos[index]
                        com.example.ui.motion.FeedItemReveal(key = video.id) {
                            HomeVideoPostItem(
                                video = video,
                                isPlaying = video.id == playingVideoId,
                                feedPositions = feedPositions,
                                onLike = { viewModel.toggleLike(video.id) },
                                onLikesClick = { selectedVideoForLikes = video },
                                onCommentClick = { selectedVideoForComments = video },
                                onShareClick = { selectedVideoForShare = video },
                                onSaveClick = { viewModel.toggleSave(video.id) },
                                onRepostClick = {
                                    val currentUserId = com.example.model.RepositoryManager.getCurrentUserId()
                                    val isExLocked = (video.isExclusiveContent || video.isPaidPost) &&
                                        video.postUnlockPrice >= 10.0 &&
                                        video.userId != currentUserId &&
                                        !com.example.repository.EntitlementRepository.hasAccessFast(
                                            userId = currentUserId,
                                            creatorId = video.userId,
                                            contentId = video.id,
                                            isExclusive = true,
                                            isPaidPost = true
                                        )
                                    if (isExLocked) {
                                        android.widget.Toast.makeText(context, "Unlock this exclusive content first to repost", android.widget.Toast.LENGTH_SHORT).show()
                                    } else if (currentUserId.isNotEmpty()) {
                                        val postRef = com.example.model.RepositoryManager.firestore.collection("posts").document(video.id)
                                        postRef.get().addOnSuccessListener { snapshot ->
                                            if (snapshot.exists()) {
                                                val currentRepostedUsers = snapshot.get("repostedByUserIds") as? List<*> ?: emptyList<Any>()
                                                val newRepostedUsers = currentRepostedUsers.filterIsInstance<String>().toMutableList()
                                                val isCurrentlyReposted = newRepostedUsers.contains(currentUserId)
                                                
                                                if (isCurrentlyReposted) {
                                                    newRepostedUsers.remove(currentUserId)
                                                } else {
                                                    newRepostedUsers.add(currentUserId)
                                                }
                                                
                                                com.example.model.RepositoryManager.firestore.runTransaction { transaction ->
                                                    transaction.update(postRef, "repostedByUserIds", newRepostedUsers)
                                                    transaction.update(postRef, "repostsCount", newRepostedUsers.size)
                                                }.addOnSuccessListener {
                                                    android.widget.Toast.makeText(context, if (isCurrentlyReposted) "Repost removed" else "Reposted successfully", android.widget.Toast.LENGTH_SHORT).show()
                                                }
                                            }
                                        }
                                    }
                                },
                                onShowRepostToast = { undoAction ->
                                    homeRepostToastTarget = video to undoAction
                                },
                                onOptionsClick = { selectedVideoForOptions = video },
                                onProfileClick = {
                                    val uid = video.userId.ifBlank { video.user.id }.trim()
                                    if (uid.isNotBlank()) {
                                        onNavigate("profile/${android.net.Uri.encode(uid)}")
                                    }
                                },
                                onMentionClick = { targetUid ->
                                    val uid = targetUid.trim()
                                    if (uid.isNotBlank()) {
                                        onNavigate("profile/${android.net.Uri.encode(uid)}")
                                    }
                                },
                                onHashtagClick = { rawTag ->
                                    val clean = rawTag.trim()
                                    if (clean.isNotEmpty()) {
                                        GlobalState.pendingSearchQuery.value = clean
                                        onNavigate("search")
                                    }
                                },
                                onReelsClick = {
                                    com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = video.id
                                    onNavigate("reels")
                                },
                                onAudioClick = { trackId, trackTitle, trackArtist, trackCover ->
                                    val eTrackId = java.net.URLEncoder.encode(if (trackId.isEmpty()) "unknown" else trackId, "UTF-8")
                                    val eTrackName = java.net.URLEncoder.encode(if (trackTitle.isEmpty()) "Original Audio" else trackTitle, "UTF-8")
                                    val eArtistName = java.net.URLEncoder.encode(if (trackArtist.isEmpty()) "Original Creator" else trackArtist, "UTF-8")
                                    val eTrackImage = java.net.URLEncoder.encode(if (trackCover.isEmpty()) "empty" else trackCover, "UTF-8")
                                    onNavigate("audio_details/$eTrackId/$eTrackName/$eArtistName/$eTrackImage")
                                }
                            )
                        }

                            if (index > 0 && (index + 1) % 5 == 0) {
                                val interestPrefs = remember(context) {
                                    context.getSharedPreferences("feed_interest_prefs", android.content.Context.MODE_PRIVATE)
                                }
                                var interestStatus by remember(video.id) {
                                    mutableStateOf(interestPrefs.getString("interest_${video.id}", null))
                                }
                                if (interestStatus == null) {
                                    Surface(
                                        shape = RoundedCornerShape(16.dp),
                                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                                        border = androidx.compose.foundation.BorderStroke(0.5.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.16f)),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 12.dp, vertical = 8.dp)
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = "Are you interested in this post?",
                                                    fontSize = 14.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onSurface
                                                )
                                                IconButton(
                                                    onClick = {
                                                        interestStatus = "dismissed"
                                                        interestPrefs.edit().putString("interest_${video.id}", "dismissed").apply()
                                                    },
                                                    modifier = Modifier.size(26.dp)
                                                ) {
                                                    Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
                                                }
                                            }
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                                            ) {
                                                OutlinedButton(
                                                    onClick = {
                                                        interestStatus = "not_interested"
                                                        interestPrefs.edit().putString("interest_${video.id}", "not_interested").apply()
                                                        if (currentUserId.isNotBlank()) {
                                                            runCatching {
                                                                RepositoryManager.firestore.collection("users")
                                                                    .document(currentUserId)
                                                                    .collection("feed_feedback")
                                                                    .document(video.id)
                                                                    .set(mapOf("signal" to "not_interested", "timestamp" to System.currentTimeMillis()))
                                                            }
                                                        }
                                                        android.widget.Toast.makeText(context, "We'll show fewer posts like this", android.widget.Toast.LENGTH_SHORT).show()
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text("Not interested", fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                                Button(
                                                    onClick = {
                                                        interestStatus = "interested"
                                                        interestPrefs.edit().putString("interest_${video.id}", "interested").apply()
                                                        if (currentUserId.isNotBlank()) {
                                                            runCatching {
                                                                RepositoryManager.firestore.collection("users")
                                                                    .document(currentUserId)
                                                                    .collection("feed_feedback")
                                                                    .document(video.id)
                                                                    .set(mapOf("signal" to "interested", "timestamp" to System.currentTimeMillis()))
                                                            }
                                                        }
                                                        android.widget.Toast.makeText(context, "We'll show more posts like this", android.widget.Toast.LENGTH_SHORT).show()
                                                    },
                                                    shape = RoundedCornerShape(12.dp),
                                                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0095F6)),
                                                    modifier = Modifier.weight(1f)
                                                ) {
                                                    Text("Interested", color = Color.White, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (index == 2) {
                                HomeFeedPollsStrip(
                                    currentUserId = currentUserId,
                                    currentUsername = currentUsername.ifBlank { "Creator" },
                                    currentUserAvatar = userAvatar,
                                    onNavigateToProfile = { uid ->
                                        if (uid.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(uid.trim())}")
                                    }
                                )
                            }

                            if ((index + 1) % 6 == 0) {
                                val inlineReels = remember(displayedVideos, index) {
                                    val vids = displayedVideos.filter { it.videoUrl.isNotBlank() && !it.isExclusiveContent && !it.isPaidPost }.distinctBy { it.id }
                                    if (vids.size <= 3) vids else vids.drop((index / 2) % (vids.size - 2)).take(6)
                                }
                                if (inlineReels.isNotEmpty()) {
                                    Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(vertical = 10.dp)
                                    ) {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(horizontal = 16.dp, vertical = 6.dp),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Row(
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(6.dp)
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.Movie,
                                                    contentDescription = null,
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(18.dp)
                                                )
                                                Text(
                                                    text = "Quick Reels for you",
                                                    fontSize = 14.5.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = MaterialTheme.colorScheme.onBackground
                                                )
                                            }
                                            Text(
                                                text = "Watch all",
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color(0xFF0095F6),
                                                modifier = Modifier.clickable { onNavigate("reels") }
                                            )
                                        }
                                        androidx.compose.foundation.lazy.LazyRow(
                                            contentPadding = PaddingValues(horizontal = 14.dp),
                                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            items(inlineReels.size, key = { "inl_reel_${index}_${inlineReels[it].id}" }) { rIdx ->
                                                val reel = inlineReels[rIdx]
                                                val thumb = reel.thumbnailUrl.ifBlank { reel.user.avatarUrl }
                                                Box(
                                                    modifier = Modifier
                                                        .width(128.dp)
                                                        .height(210.dp)
                                                        .clip(RoundedCornerShape(14.dp))
                                                        .background(Color(0xFF14151B))
                                                        .bounceClick()
                                                        .clickable {
                                                            com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = reel.id
                                                            onNavigate("reels")
                                                        }
                                                ) {
                                                    AsyncImage(
                                                        model = thumb,
                                                        contentDescription = reel.description.take(40),
                                                        contentScale = ContentScale.Crop,
                                                        modifier = Modifier.fillMaxSize()
                                                    )
                                                    Box(
                                                        modifier = Modifier
                                                            .fillMaxSize()
                                                            .background(
                                                                androidx.compose.ui.graphics.Brush.verticalGradient(
                                                                    colors = listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))
                                                                )
                                                            )
                                                    )
                                                    Row(
                                                        modifier = Modifier
                                                            .align(Alignment.BottomStart)
                                                            .fillMaxWidth()
                                                            .padding(8.dp),
                                                        verticalAlignment = Alignment.CenterVertically,
                                                        horizontalArrangement = Arrangement.spacedBy(5.dp)
                                                    ) {
                                                        com.example.ui.components.StoryAvatar(
                                                            userId = reel.userId.ifBlank { reel.user.id },
                                                            size = 24.dp,
                                                            avatarUrl = reel.user.avatarUrl,
                                                            username = reel.user.username,
                                                            onOpenProfile = {
                                                                val uid = reel.userId.ifBlank { reel.user.id }
                                                                if (uid.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(uid)}")
                                                            },
                                                            onOpenStory = { _ ->
                                                                val uid = reel.userId.ifBlank { reel.user.id }
                                                                if (uid.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(uid)}")
                                                            }
                                                        )
                                                        Text(
                                                            text = reel.user.username.ifBlank { "Creator" },
                                                            color = Color.White,
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            maxLines = 1,
                                                            overflow = TextOverflow.Ellipsis,
                                                            modifier = Modifier.weight(1f)
                                                        )
                                                        VerificationBadge(
                                                            user = reel.user,
                                                            modifier = Modifier.size(12.dp),
                                                            showDialogOnClick = false
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                }
                            }

                            if (activeHomeAds.isNotEmpty() && (index + 1) % 4 == 0) {
                                val adIdx = ((index + 1) / 4 - 1) % activeHomeAds.size
                                val ad = activeHomeAds[adIdx]
                                if (!com.example.repository.AdvertisingRepository.isAdHidden(ad.adId)) {
                                    SponsoredPostCard(
                                        ad = ad,
                                        currentUserId = currentUserId,
                                        onNavigateToProfile = { uid ->
                                            if (uid.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(uid.trim())}")
                                        },
                                        onAdHidden = {
                                            activeHomeAds = activeHomeAds.filter { it.adId != ad.adId }
                                        }
                                    )
                                }
                            }
                        }

                        if (displayedVideos.isNotEmpty() && isLoading) {
                            item(key = "home_pagination_skeleton", contentType = "post_skeleton") {
                                HomeFeedPostSkeleton()
                            }
                        }

                        if (!isLoading && displayedVideos.isNotEmpty()) {
                            item(key = "home_all_caught_up", contentType = "caught_up") {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = 24.dp, vertical = 22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(56.dp)
                                            .clip(CircleShape)
                                            .border(
                                                2.dp,
                                                Brush.linearGradient(
                                                    listOf(Color(0xFFFBAA47), Color(0xFFD91A46), Color(0xFFA60F93))
                                                ),
                                                CircleShape
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.Check,
                                            contentDescription = "All caught up",
                                            tint = Color(0xFFEE1D52),
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                    Text(
                                        text = "You're all caught up",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 16.sp,
                                        color = MaterialTheme.colorScheme.onBackground
                                    )
                                    Text(
                                        text = "You've seen all recent posts from Social India creators.",
                                        fontSize = 12.5.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                }
                            }
                        }
                    }
                }

            // Smooth Hide-on-scroll-down / Show-on-scroll-up Top App Bar (Zero-recomposition scroll tracking)
            var isTopBarVisible by remember { mutableStateOf(true) }

            LaunchedEffect(listState, displayedVideos) {
                var prevIndex = listState.firstVisibleItemIndex
                var prevOffset = listState.firstVisibleItemScrollOffset
                var lastPrefetchedIdx = -1
                val imageLoader = coil.Coil.imageLoader(context)
                androidx.compose.runtime.snapshotFlow {
                    (listState.firstVisibleItemIndex.toLong() shl 32) or (listState.firstVisibleItemScrollOffset.toLong() and 0xFFFFFFFFL)
                }.collect { packed ->
                    val currentIndex = (packed ushr 32).toInt()
                    val currentOffset = packed.toInt()
                    if (currentIndex == 0 && currentOffset < 80) {
                        if (!isTopBarVisible) isTopBarVisible = true
                    } else if (currentIndex > prevIndex || (currentIndex == prevIndex && currentOffset > prevOffset + 22)) {
                        if (isTopBarVisible) isTopBarVisible = false
                    } else if (currentIndex < prevIndex || (currentIndex == prevIndex && currentOffset < prevOffset - 16)) {
                        if (!isTopBarVisible) isTopBarVisible = true
                    }
                    if (currentIndex != prevIndex) {
                        com.example.ui.GlobalState.saveScroll("home_feed", currentIndex, currentOffset)
                        // Prefetch next 3 post images/posters & avatars into Coil cache ahead of scroll
                        val videoStart = (currentIndex - 1).coerceAtLeast(0)
                        if (videoStart != lastPrefetchedIdx && displayedVideos.isNotEmpty()) {
                            lastPrefetchedIdx = videoStart
                            val endIdx = (videoStart + 3).coerceAtMost(displayedVideos.lastIndex)
                            for (i in videoStart..endIdx) {
                                val nextPost = displayedVideos[i]
                                val rawImg = if (nextPost.isMediaAnImage) {
                                    nextPost.thumbnailUrl.takeIf { it.isNotBlank() } ?: nextPost.videoUrls.firstOrNull() ?: nextPost.videoUrl
                                } else {
                                    com.example.utils.MediaResolver.resolveVideoPosterUrl(nextPost.videoUrl, nextPost.thumbnailUrl)
                                }
                                if (rawImg.isNotBlank()) {
                                    imageLoader.enqueue(
                                        com.example.utils.ExoPlayerUtils.buildFastPosterRequest(context, rawImg, 900, 1125)
                                    )
                                }
                            }
                        }
                    }
                    prevIndex = currentIndex
                    prevOffset = currentOffset
                }
            }

            // Use State<Dp> (not delegated `by`) so animation ticks ONLY inside graphicsLayer (zero HomeFeed recomposition)
            val topBarOffsetYState = animateDpAsState(
                targetValue = if (isTopBarVisible) 0.dp else (-100).dp,
                animationSpec = spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = Spring.StiffnessMediumLow),
                label = "topBarScrollOffset"
            )

            // Sleek Instagram-Style Sticky Top App Bar (60fps GPU transform layer)
            com.example.ui.components.LiquidGlassTopHeader(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .graphicsLayer {
                        translationY = topBarOffsetYState.value.toPx()
                    },
                isDark = isAppDark
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .padding(horizontal = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    // Left: Minimal "+" Create Icon (48.dp touch target)
                    IconButton(
                        onClick = {
                            if (!RepositoryManager.isRealUserLoggedIn()) {
                                android.widget.Toast.makeText(context, "Please log in to create a post or reel", android.widget.Toast.LENGTH_SHORT).show()
                                onNavigate("auth")
                            } else {
                                onNavigate("upload")
                            }
                        },
                        modifier = Modifier.bounceClick()
                    ) {
                        Icon(
                            SocialGlyphs.create,
                            contentDescription = "Create",
                            tint = contentTextColor,
                            modifier = Modifier.size(28.dp)
                        )
                    }

                    // Center: Brand Logo / Title with Quick Switcher & Refresh (Social India ⌄)
                    var showFeedSwitcherMenu by remember { mutableStateOf(false) }
                    var showAppIconChooser by remember { mutableStateOf(false) }
                    var showSocialIndiaPlusDialog by remember { mutableStateOf(false) }
                    val membership = if (showFeedSwitcherMenu || showSocialIndiaPlusDialog || showAppIconChooser)
                        rememberPlusStatus(currentUserId) else PlusStatus.CHECKING
                    Box {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier
                                .bounceClick()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    com.example.utils.SoundManager.playClickSound()
                                    showFeedSwitcherMenu = true
                                }
                                .padding(horizontal = 4.dp, vertical = 2.dp)
                        ) {
                            Text(
                                text = "Social India",
                                fontWeight = FontWeight.Bold,
                                fontSize = 24.sp,
                                fontFamily = androidx.compose.ui.text.font.FontFamily.Cursive,
                                color = contentTextColor
                            )
                            if (selectedFeedMode != "FOR_YOU") {
                                Spacer(modifier = Modifier.width(4.dp))
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = Color(0xFF0095F6).copy(alpha = 0.15f)
                                ) {
                                    Text(
                                        text = if (selectedFeedMode == "FOLLOWING") "Following" else "Favorites",
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = Color(0xFF0095F6),
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = "Feed Options",
                                tint = contentTextColor,
                                modifier = Modifier.padding(start = 4.dp).size(18.dp)
                            )
                        }

                        DropdownMenu(
                            expanded = showFeedSwitcherMenu,
                            onDismissRequest = { showFeedSwitcherMenu = false },
                            modifier = Modifier
                                .background(MaterialTheme.colorScheme.surface)
                                .widthIn(min = 230.dp)
                        ) {
                            // Feed Mode Switcher: For You (Algorithmic), Following, Favorites
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = if (selectedFeedMode == "FOR_YOU") Color(0xFF0095F6) else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(19.dp))
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text("For You", fontWeight = if (selectedFeedMode == "FOR_YOU") FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp)
                                        }
                                        if (selectedFeedMode == "FOR_YOU") {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF0095F6), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                },
                                onClick = {
                                    selectedFeedMode = "FOR_YOU"
                                    showFeedSwitcherMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.PeopleOutline, contentDescription = null, tint = if (selectedFeedMode == "FOLLOWING") Color(0xFF0095F6) else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(19.dp))
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text("Following", fontWeight = if (selectedFeedMode == "FOLLOWING") FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp)
                                        }
                                        if (selectedFeedMode == "FOLLOWING") {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF0095F6), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                },
                                onClick = {
                                    selectedFeedMode = "FOLLOWING"
                                    showFeedSwitcherMenu = false
                                }
                            )
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(Icons.Default.StarBorder, contentDescription = null, tint = if (selectedFeedMode == "FAVORITES") Color(0xFFFFB300) else MaterialTheme.colorScheme.onSurface, modifier = Modifier.size(19.dp))
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Text("Favorites", fontWeight = if (selectedFeedMode == "FAVORITES") FontWeight.Bold else FontWeight.Normal, fontSize = 14.sp)
                                        }
                                        if (selectedFeedMode == "FAVORITES") {
                                            Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFFFFB300), modifier = Modifier.size(16.dp))
                                        }
                                    }
                                },
                                onClick = {
                                    selectedFeedMode = "FAVORITES"
                                    showFeedSwitcherMenu = false
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DropdownMenuItem(
                                text = { 
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.ShoppingBag, contentDescription = null, tint = Color(0xFFFE2C55), modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                "Social India Store 🛍️",
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                "Buy & explore products & merch",
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    showFeedSwitcherMenu = false
                                    onNavigate("store")
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Palette, contentDescription = null, tint = Color(0xFF7C3AED), modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                "Change App Icon",
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                "Social India Plus • 6 Glass Editions",
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    showFeedSwitcherMenu = false
                                    showAppIconChooser = true
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DropdownMenuItem(
                                text = {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.AutoAwesome, contentDescription = null, tint = Color(0xFFFFB300), modifier = Modifier.size(20.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                "Social India Plus",
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp,
                                                color = MaterialTheme.colorScheme.onSurface
                                            )
                                            Text(
                                                membership.summary,
                                                fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                            )
                                        }
                                    }
                                },
                                onClick = {
                                    showFeedSwitcherMenu = false
                                    showSocialIndiaPlusDialog = true
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            DropdownMenuItem(
                                text = { 
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Refresh, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            "Refresh Realtime Feed",
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                            fontWeight = FontWeight.SemiBold,
                                            fontSize = 14.sp
                                        )
                                    }
                                },
                                onClick = {
                                    showFeedSwitcherMenu = false
                                    viewModel.refreshVideos(randomize = true)
                                }
                            )
                            DropdownMenuItem(
                                text = { 
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.AccountCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            "Switch Account",
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 14.sp
                                        )
                                    }
                                },
                                onClick = {
                                    showFeedSwitcherMenu = false
                                    GlobalState.showAccountSwitcher.value = true
                                }
                            )
                            DropdownMenuItem(
                                text = { 
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.Explore, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(19.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            "Explore Creators",
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 14.sp
                                        )
                                    }
                                },
                                onClick = {
                                    showFeedSwitcherMenu = false
                                    onNavigate("discover_people")
                                }
                            )
                            DropdownMenuItem(
                                text = { 
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = Color(0xFFFFB300), modifier = Modifier.size(19.dp))
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            "Creator Leaderboard",
                                            fontFamily = androidx.compose.ui.text.font.FontFamily.SansSerif,
                                            fontWeight = FontWeight.Normal,
                                            fontSize = 14.sp
                                        )
                                    }
                                },
                                onClick = {
                                    showFeedSwitcherMenu = false
                                    onNavigate("leaderboard")
                                }
                            )
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
                            val isLiteActive = com.example.utils.NetworkMonitor.isLiteModeActive()
                            DropdownMenuItem(
                                text = {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Icon(
                                                Icons.Default.Bolt,
                                                contentDescription = null,
                                                tint = if (isLiteActive) Color(0xFF00E676) else MaterialTheme.colorScheme.onSurface,
                                                modifier = Modifier.size(19.dp)
                                            )
                                            Spacer(modifier = Modifier.width(10.dp))
                                            Column {
                                                Text(
                                                    text = if (isLiteActive) "Data Saver / Lite Mode: ON" else "Data Saver / Lite Mode",
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.sp
                                                )
                                                Text(
                                                    text = "Fast compressed streams for slow networks",
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.65f)
                                                )
                                            }
                                        }
                                    }
                                },
                                onClick = {
                                    val nextState = !com.example.utils.NetworkMonitor.isDataSaverEnabled.value
                                    com.example.utils.NetworkMonitor.setDataSaverEnabled(context, nextState)
                                    showFeedSwitcherMenu = false
                                    android.widget.Toast.makeText(
                                        context,
                                        if (nextState) "Smart Data Saver / Lite Mode Enabled ⚡" else "Data Saver Disabled (Full HD Mode)",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            )
                        }
                    }

                    if (showAppIconChooser) {
                        val me = com.example.model.RepositoryManager.currentUserState.collectAsStateWithLifecycle().value
                        AppIconChooserDialog(
                            isVerifiedUser = me?.isVerified == true,
                            hasProSubscription = membership == PlusStatus.ACTIVE,
                            onUpgradeToPro = { showSocialIndiaPlusDialog = true },
                            onDismiss = { showAppIconChooser = false }
                        )
                    }
                    if (showSocialIndiaPlusDialog) {
                        val myName = currentUsername.ifBlank { "Creator" }
                        androidx.compose.ui.window.Dialog(
                            onDismissRequest = { showSocialIndiaPlusDialog = false }
                        ) {
                            Surface(
                                shape = RoundedCornerShape(24.dp),
                                color = Color.White,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(22.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp)
                                ) {
                                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                                        IconButton(onClick = { showSocialIndiaPlusDialog = false }, modifier = Modifier.size(28.dp)) {
                                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF111827))
                                        }
                                    }
                                    androidx.compose.foundation.Image(
                                        painter = painterResource(id = com.example.R.drawable.ic_launcher_glass_classic),
                                        contentDescription = "Social India Plus",
                                        modifier = Modifier.size(64.dp).clip(RoundedCornerShape(16.dp))
                                    )
                                    Text(
                                        text = if (membership == PlusStatus.INACTIVE) "$myName, try\nSocial India Plus" else "Social India Plus",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 24.sp,
                                        lineHeight = 30.sp,
                                        color = Color(0xFF111827),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    Text(
                                        text = membership.summary,
                                        fontSize = 13.sp,
                                        color = Color(0xFF6B7280),
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    Surface(
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color(0xFFF3F4F6),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Column(
                                            modifier = Modifier.padding(14.dp),
                                            verticalArrangement = Arrangement.spacedBy(10.dp)
                                        ) {
                                            listOf(
                                                "Unlock all 6 Glass App Icons (Royal Gold & more)",
                                                "Verified / Golden Badge status across profile & feeds",
                                                "Unified QR Code + UTR verification (Social India verifying)",
                                                "More Plus perks (extended stories, insights) coming soon"
                                            ).forEach { perk ->
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                                ) {
                                                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF0095F6), modifier = Modifier.size(18.dp))
                                                    Text(perk, fontSize = 13.sp, color = Color(0xFF111827))
                                                }
                                            }
                                        }
                                    }
                                    Button(
                                        onClick = {
                                            showSocialIndiaPlusDialog = false
                                            if (membership == PlusStatus.INACTIVE) {
                                                val intent = android.content.Intent(context, SubscriptionActivity::class.java).apply {
                                                    putExtra("purpose", "VIP_SUBSCRIPTION")
                                                    putExtra("amount", "99")
                                                }
                                                runCatching { context.startActivity(intent) }.onFailure {
                                                    Toast.makeText(context, "Could not open membership screen", Toast.LENGTH_SHORT).show()
                                                }
                                                }
                                        },
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF2563EB)),
                                        shape = RoundedCornerShape(24.dp),
                                        modifier = Modifier.fillMaxWidth().height(48.dp)
                                    ) {
                                        Text(if (membership == PlusStatus.INACTIVE) "Continue with QR Pay (₹99/mo)" else "Done", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                    }
                                    Text("Cancel anytime • Social India verified access", fontSize = 11.5.sp, color = Color(0xFF6B7280))
                                }
                            }
                        }
                    }

                    // Right: Minimal Heart Activity Icon with Red Dot / Badge Indicator (48.dp touch target)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(
                            onClick = { onNavigate("inbox/notifications") },
                            modifier = Modifier.bounceClick().testTag("home_notifications_btn")
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    InstagramIcons.HeartOutline,
                                    contentDescription = "Activity",
                                    tint = contentTextColor,
                                    modifier = Modifier.size(24.dp)
                                )
                                com.example.ui.motion.AnimatedBadgePop(
                                    count = unreadNotificationsCount,
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .offset(x = 6.dp, y = (-5).dp)
                                )
                            }
                        }
                    }
                }
            }

            // Fixed overlay Repost Toast positioned above the bottom nav (never shifts feed posts)
            val currentUserRealtimeHome by com.example.model.RepositoryManager.currentUserState.collectAsStateWithLifecycle()
            RepostFloatingPill(
                visible = homeRepostToastTarget != null,
                userAvatarUrl = currentUserRealtimeHome?.avatarUrl ?: RepositoryManager.currentUserAvatar,
                onAddThoughtClick = {
                    val target = homeRepostToastTarget?.first
                    homeRepostToastTarget = null
                    if (target != null) {
                        selectedVideoForRepost = target
                    }
                },
                onUndoClick = {
                    val undo = homeRepostToastTarget?.second
                    homeRepostToastTarget = null
                    undo?.invoke()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 72.dp)
            )
        }

    // 2027 popup removed from Home Page per user request (composable kept below for test compatibility).

    selectedVideoForOptions?.let { video ->
        HomeMoreOptionsBottomSheet(
            video = video,
            onDismiss = { selectedVideoForOptions = null },
            onShareClick = {
                val target = video
                selectedVideoForOptions = null
                selectedVideoForShare = target
            },
            onSaveClick = {
                viewModel.toggleSave(video.id)
            },
            onRepostClick = {
                val currentUserId = com.example.model.RepositoryManager.getCurrentUserId()
                val isExLocked = (video.isExclusiveContent || video.isPaidPost) &&
                    video.postUnlockPrice >= 10.0 &&
                    video.userId != currentUserId &&
                    !com.example.repository.EntitlementRepository.hasAccessFast(
                        userId = currentUserId,
                        creatorId = video.userId,
                        contentId = video.id,
                        isExclusive = true,
                        isPaidPost = true
                    )
                if (isExLocked) {
                    android.widget.Toast.makeText(context, "Unlock this exclusive content first to repost", android.widget.Toast.LENGTH_SHORT).show()
                } else if (currentUserId.isNotEmpty()) {
                    val postRef = com.example.model.RepositoryManager.firestore.collection("posts").document(video.id)
                    postRef.get().addOnSuccessListener { snapshot ->
                        if (snapshot.exists()) {
                            val currentRepostedUsers = snapshot.get("repostedByUserIds") as? List<*> ?: emptyList<Any>()
                            val newRepostedUsers = currentRepostedUsers.filterIsInstance<String>().toMutableList()
                            val isCurrentlyReposted = newRepostedUsers.contains(currentUserId)
                            if (isCurrentlyReposted) newRepostedUsers.remove(currentUserId) else newRepostedUsers.add(currentUserId)
                            com.example.model.RepositoryManager.firestore.runTransaction { transaction ->
                                transaction.update(postRef, "repostedByUserIds", newRepostedUsers)
                                transaction.update(postRef, "repostsCount", newRepostedUsers.size)
                            }.addOnSuccessListener {
                                android.widget.Toast.makeText(context, if (isCurrentlyReposted) "Repost removed" else "Reposted successfully", android.widget.Toast.LENGTH_SHORT).show()
                            }
                        }
                    }
                }
                selectedVideoForOptions = null
            },
            onDeleteSuccess = {
                viewModel.deleteVideoLocally(video.id)
                viewModel.refreshVideos()
                selectedVideoForOptions = null
            },
            onEditCaptionSuccess = { newCaption ->
                viewModel.updateVideoCaptionLocally(video.id, newCaption)
            }
        )
    }

    selectedVideoForShare?.let { video ->
        ShareBottomSheet(
            video = video,
            onDismiss = { selectedVideoForShare = null },
            onAddToStory = { sharedVideo ->
                selectedVideoForShare = null
                val viewerUid = com.example.model.RepositoryManager.getCurrentUserId()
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
                    android.widget.Toast.makeText(context, "Please log in to share to your story", android.widget.Toast.LENGTH_SHORT).show()
                    onNavigate("auth")
                } else if (isExLocked) {
                    android.widget.Toast.makeText(context, "Unlock this exclusive content before adding to your story", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    storyVideoToShare = sharedVideo
                }
            }
        )
    }

    androidx.activity.compose.BackHandler(
        enabled = selectedVideoForComments != null ||
            selectedVideoForLikes != null ||
            selectedVideoForShare != null ||
            selectedVideoForOptions != null ||
            selectedVideoForRepost != null ||
            showCreateStoryDialog ||
            storyVideoToShare != null ||
            selectedStoryGroup != null ||
            selectedLiveStory != null
    ) {
        when {
            selectedVideoForComments != null -> selectedVideoForComments = null
            selectedVideoForLikes != null -> selectedVideoForLikes = null
            selectedVideoForShare != null -> selectedVideoForShare = null
            selectedVideoForOptions != null -> selectedVideoForOptions = null
            selectedVideoForRepost != null -> selectedVideoForRepost = null
            selectedLiveStory != null -> selectedLiveStory = null
            selectedStoryGroup != null -> selectedStoryGroup = null
            showCreateStoryDialog || storyVideoToShare != null -> {
                showCreateStoryDialog = false
                storyVideoToShare = null
            }
        }
    }

    selectedVideoForComments?.let { video ->
        ModernCommentBottomSheet(
            video = video,
            onDismiss = { selectedVideoForComments = null },
            currentUserId = currentUserId,
            onProfileClick = { userId ->
                selectedVideoForComments = null
                if (userId.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(userId.trim())}")
            },
            onHashtagClick = { rawTag ->
                val clean = rawTag.trim()
                selectedVideoForComments = null
                if (clean.isNotEmpty()) {
                    GlobalState.pendingSearchQuery.value = clean
                    onNavigate("search")
                }
            }
        )
    }

    selectedVideoForLikes?.let { video ->
        PostLikersBottomSheet(
            postId = video.id,
            onDismiss = { selectedVideoForLikes = null },
            onNavigateToProfile = { userId ->
                selectedVideoForLikes = null
                if (userId.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(userId.trim())}")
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
                            contentType = "post",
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

    selectedStoryGroup?.let { groupWithIndex ->
        StoryPlayerOverlay(
            stories = groupWithIndex.first,
            initialIndex = groupWithIndex.second,
            onDismiss = { 
                com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY, context)
                selectedStoryGroup = null 
            },
            onAddStoryClick = {
                if (!RepositoryManager.isRealUserLoggedIn()) {
                    android.widget.Toast.makeText(context, "Please log in to share a story", android.widget.Toast.LENGTH_SHORT).show()
                    selectedStoryGroup = null
                    onNavigate("auth")
                } else {
                    showCreateStoryDialog = true
                }
            },
            onProfileClick = { userId ->
                com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY, context)
                selectedStoryGroup = null
                if (userId.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(userId.trim())}")
            },
            onNavigateToReel = { videoId ->
                com.example.utils.GlobalMediaSessionManager.releaseFocus(com.example.utils.MediaSource.STORY, context)
                selectedStoryGroup = null
                onNavigate("post_detail/$videoId")
            }
        )
    }
}

private val HomePostRingGradient = Brush.linearGradient(
    listOf(
        Color(0xFFF09433),
        Color(0xFFE6683C),
        Color(0xFFDC2743),
        Color(0xFFCC2366),
        Color(0xFFBC1888)
    )
)

@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun HomeVideoPostItem(
    video: com.example.model.Video,
    isPlaying: Boolean,
    onLike: () -> Unit,
    onLikesClick: () -> Unit = {},
    onCommentClick: () -> Unit,
    onShareClick: () -> Unit,
    onSaveClick: () -> Unit = {},
    onRepostClick: () -> Unit,
    onShowRepostToast: ((() -> Unit) -> Unit)? = null,
    onOptionsClick: () -> Unit,
    onProfileClick: () -> Unit,
    onMentionClick: (String) -> Unit = {},
    onHashtagClick: (String) -> Unit = {},
    onReelsClick: () -> Unit,
    onAudioClick: (String, String, String, String) -> Unit = { _, _, _, _ -> },
    feedPositions: com.example.utils.FeedPositions? = null
) {
    var isRealTimeLiked by remember(video.id) { mutableStateOf(video.isLiked) }
    var realTimeLikesCount by remember(video.id) { mutableIntStateOf(video.likesCount) }
    var isRealTimeSaved by remember(video.id) { mutableStateOf(video.isSaved) }
    var lastLocalLikeMs by remember(video.id) { mutableLongStateOf(0L) }
    
    val currentUid = remember { com.example.model.RepositoryManager.getCurrentUserId() }
    val coroutineScope = rememberCoroutineScope()
    var localInvitationStatus by remember(video.id) {
        mutableStateOf(if (video.pendingCollaboratorIds.contains(currentUid)) "PENDING" else "NONE")
    }
    var isAcceptedLocally by remember(video.id) {
        mutableStateOf(video.collaboratorIds.contains(currentUid))
    }
    
    // Keep optimistic like state stable while Firestore write + listener catches up (prevents auto-unlike glitch)
    LaunchedEffect(video.isLiked, video.likesCount) {
        val elapsed = System.currentTimeMillis() - lastLocalLikeMs
        if (lastLocalLikeMs == 0L || elapsed > 4000L || video.isLiked == isRealTimeLiked) {
            isRealTimeLiked = video.isLiked
            if (lastLocalLikeMs == 0L || elapsed > 4000L) {
                realTimeLikesCount = video.likesCount
            }
        }
    }
    LaunchedEffect(video.isSaved) {
        isRealTimeSaved = video.isSaved
    }
    
    val isAppDark = androidx.compose.material3.MaterialTheme.colorScheme.background.luminance() < 0.5f
    val postRingGradient = HomePostRingGradient
    val soundTitle = if (!video.musicTrack.isNullOrEmpty()) video.musicTrack else "Original Audio - ${video.user.username.ifEmpty { "Creator" }}"
    val soundArtist = if (!video.musicTrackArtist.isNullOrEmpty()) video.musicTrackArtist else video.user.username.ifEmpty { "Creator" }
    val soundCover = if (!video.musicTrackImageUrl.isNullOrEmpty()) video.musicTrackImageUrl else video.user.avatarUrl
    val soundId = if (!video.musicTrackId.isNullOrEmpty()) video.musicTrackId else "orig_${video.id}"

    androidx.compose.foundation.layout.Column(
        modifier = androidx.compose.ui.Modifier
            .fillMaxWidth()
            .wrapContentWidth(androidx.compose.ui.Alignment.CenterHorizontally)
            .widthIn(max = 600.dp)
            .background(androidx.compose.material3.MaterialTheme.colorScheme.background)
            .padding(bottom = 14.dp)
    ) {
        androidx.compose.foundation.layout.Row(
            modifier = androidx.compose.ui.Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            val isOwnPost = video.userId == currentUid && currentUid.isNotEmpty()
            val currentUserRealtime = if (isOwnPost) {
                com.example.model.RepositoryManager.currentUserState.collectAsStateWithLifecycle().value
            } else null
            val effectiveUsername = if (isOwnPost && currentUserRealtime?.username?.isNotEmpty() == true) {
                currentUserRealtime.username
            } else if (video.user.username.isNotEmpty() && video.user.username != "User") {
                video.user.username
            } else if (video.userId.isNotEmpty()) {
                "user_" + video.userId.take(5)
            } else {
                "Creator"
            }

            val effectiveAvatar = if (isOwnPost && currentUserRealtime?.avatarUrl?.isNotEmpty() == true) {
                currentUserRealtime.avatarUrl
            } else {
                video.user.avatarUrl
            }
            val headerContext = androidx.compose.ui.platform.LocalContext.current
            val avatarModel = effectiveAvatar
            val avatarRequest = remember(avatarModel) {
                if (avatarModel.isNotBlank()) {
                    com.example.utils.ExoPlayerUtils.buildFastPosterRequest(headerContext, avatarModel, 128, 128)
                } else null
            }

            androidx.compose.foundation.layout.Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                modifier = androidx.compose.ui.Modifier
                    .weight(1f)
            ) {
                if (video.collaborators.isNotEmpty()) {
                    val firstCollab = video.collaborators.first()
                    val ringBg = androidx.compose.material3.MaterialTheme.colorScheme.background
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier
                            .size(width = 40.dp, height = 34.dp)
                            .clickable { onProfileClick() }
                    ) {
                        com.example.ui.components.StoryAvatar(
                            userId = video.userId,
                            size = 25.dp,
                            avatarUrl = avatarModel,
                            username = effectiveUsername,
                            displayName = video.user.displayName,
                            onOpenProfile = onProfileClick,
                            contentDescription = "Author Avatar",
                            modifier = androidx.compose.ui.Modifier.align(androidx.compose.ui.Alignment.TopStart)
                        )
                        androidx.compose.foundation.layout.Box(
                            modifier = androidx.compose.ui.Modifier
                                .align(androidx.compose.ui.Alignment.BottomEnd)
                                .size(25.dp)
                                .clip(androidx.compose.foundation.shape.CircleShape)
                                .background(ringBg)
                                .padding(1.5.dp)
                        ) {
                            com.example.ui.components.StoryAvatar(
                                userId = firstCollab.id,
                                size = 22.dp,
                                avatarUrl = firstCollab.avatarUrl,
                                username = firstCollab.username,
                                displayName = firstCollab.displayName,
                                onOpenProfile = onProfileClick,
                                contentDescription = "Collaborator Avatar"
                            )
                        }
                    }
                } else {
                    com.example.ui.components.StoryAvatar(
                        userId = video.userId,
                        size = 34.dp,
                        avatarUrl = avatarModel,
                        username = effectiveUsername,
                        displayName = video.user.displayName,
                        onOpenProfile = onProfileClick,
                        contentDescription = "Avatar"
                    )
                }
                androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(10.dp))
                androidx.compose.foundation.layout.Column(
                    modifier = androidx.compose.ui.Modifier.weight(1f)
                ) {
                    androidx.compose.foundation.layout.Row(
                        verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                        modifier = androidx.compose.ui.Modifier.clickable { onProfileClick() }
                    ) {
                        androidx.compose.material3.Text(
                            text = effectiveUsername,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                            color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val isAuthorVerified = remember(video.user, video.userId) {
                            resolveActiveVerifiedState(video.user)
                        }
                        if (isAuthorVerified) {
                            androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(4.dp))
                            VerificationBadge(
                                user = video.user,
                                modifier = androidx.compose.ui.Modifier.size(14.dp)
                            )
                        }
                        if (video.closeFriendsOnly) {
                            androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(6.dp))
                            androidx.compose.material3.Surface(
                                shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                                color = Color(0xFF00C853).copy(alpha = 0.16f),
                                border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(0xFF00C853))
                            ) {
                                androidx.compose.material3.Text(
                                    text = "★ Close Friends",
                                    color = Color(0xFF00C853),
                                    fontSize = 10.sp,
                                    fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                                    modifier = androidx.compose.ui.Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                )
                            }
                        }
                        val collabDisplayList = remember(video.collaborators, isAcceptedLocally) {
                            val names = video.collaborators.map { it.username }.toMutableList()
                            if (isAcceptedLocally && video.collaborators.none { it.id == currentUid }) {
                                names.add(0, "You")
                            }
                            names
                        }
                        if (collabDisplayList.isNotEmpty()) {
                            androidx.compose.material3.Text(
                                text = " and ${collabDisplayList.joinToString()}",
                                fontSize = 13.sp,
                                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                    // Instagram-style Audio row: music note + animated equalizer + seamless looping marquee while playing
                    val audioTint = androidx.compose.material3.MaterialTheme.colorScheme.onBackground.copy(alpha = 0.72f)
                    com.example.ui.motion.InstagramAudioRow(
                        audioTitle = soundTitle,
                        isPlaying = isPlaying,
                        iconTint = audioTint,
                        textColor = audioTint,
                        iconSize = 12.dp,
                        textStyle = androidx.compose.ui.text.TextStyle(
                            fontSize = 11.5.sp,
                            fontWeight = androidx.compose.ui.text.font.FontWeight.Medium
                        ),
                        modifier = androidx.compose.ui.Modifier.fillMaxWidth(),
                        onClick = { onAudioClick(soundId, soundTitle, soundArtist, soundCover) }
                    )
                }
            }
            // Clean rounded Follow / Following pill button (border-radius: 8.dp)
            if (currentUid.isNotEmpty() && currentUid != video.user.id) {
                SocialFollowButton(
                    targetUser = video.user,
                    isCompact = true,
                    modifier = androidx.compose.ui.Modifier.padding(end = 4.dp)
                )
            }
            androidx.compose.material3.IconButton(
                onClick = onOptionsClick,
                modifier = androidx.compose.ui.Modifier.size(32.dp).bounceClick()
            ) {
                androidx.compose.material3.Icon(
                    SocialGlyphs.more,
                    contentDescription = "More Options",
                    tint = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                    modifier = androidx.compose.ui.Modifier.size(20.dp)
                )
            }
        }

        if (localInvitationStatus == "PENDING" && currentUid.isNotEmpty()) {
            androidx.compose.material3.Surface(
                shape = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
                color = androidx.compose.material3.MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.95f),
                modifier = androidx.compose.ui.Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp)
            ) {
                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Default.GroupAdd,
                        contentDescription = null,
                        tint = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = androidx.compose.ui.Modifier.size(20.dp)
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(8.dp))
                    androidx.compose.material3.Text(
                        text = "@${video.user.username} invited you to collaborate",
                        fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                        fontSize = 12.sp,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = androidx.compose.ui.Modifier.weight(1f)
                    )
                    androidx.compose.material3.OutlinedButton(
                        onClick = {
                            localInvitationStatus = "DECLINED"
                            coroutineScope.launch {
                                com.example.model.RepositoryManager.postRepository.declineCollaboration(video.id)
                            }
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = androidx.compose.ui.Modifier.height(30.dp)
                    ) {
                        androidx.compose.material3.Text("Decline", fontSize = 11.sp)
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(6.dp))
                    androidx.compose.material3.Button(
                        onClick = {
                            localInvitationStatus = "ACCEPTED"
                            isAcceptedLocally = true
                            coroutineScope.launch {
                                com.example.model.RepositoryManager.postRepository.acceptCollaboration(video.id)
                            }
                        },
                        shape = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                        modifier = androidx.compose.ui.Modifier.height(30.dp)
                    ) {
                        androidx.compose.material3.Text("Accept", fontSize = 11.sp, fontWeight = androidx.compose.ui.text.font.FontWeight.Bold)
                    }
                }
            }
        }
        
        val isImage = video.isMediaAnImage

        val context = androidx.compose.ui.platform.LocalContext.current
        var playerState by remember { mutableIntStateOf(androidx.media3.common.Player.STATE_IDLE) }
        var exoPlayer by remember { mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null) }
        var musicOverlayPlayer by remember { mutableStateOf<androidx.media3.exoplayer.ExoPlayer?>(null) }
        var isPlayerError by remember(video.videoUrl, isPlaying) { mutableStateOf(false) }
        var hasRenderedFirstFrame by remember(video.videoUrl, isPlaying) { mutableStateOf(false) }
        val isSoundEnabled by com.example.utils.GlobalFeedAudioState.isSoundEnabled.collectAsStateWithLifecycle()
        val isMuted = !isSoundEnabled
        var showSoundToast by remember { mutableStateOf(false) }
        var speakerBounceTrigger by remember { mutableStateOf(false) }
        val speakerScale by androidx.compose.animation.core.animateFloatAsState(
            targetValue = if (speakerBounceTrigger) 1.25f else 1.0f,
            animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.4f, stiffness = 400f),
            label = "speakerScale"
        )
        val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current

        val resolvedMusicUrl = remember(video.musicTrackUrl, video.musicTrack) {
            com.example.api.attachedPostAudioUrl(video.musicTrackUrl, video.musicTrack)
        }
        val hasMusic = !resolvedMusicUrl.isNullOrBlank()
        var manualPlayRequested by remember(video.id) { mutableStateOf(false) }
        val effectiveIsPlaying = isPlaying || (isImage && hasMusic && manualPlayRequested)

        LaunchedEffect(isPlaying) {
            if (!isPlaying) {
                manualPlayRequested = false
            }
        }

        var isManuallyPaused by remember(video.id) { mutableStateOf(false) }

        val toggleSound: () -> Unit = {
            if (isImage && hasMusic && !effectiveIsPlaying) manualPlayRequested = true
            com.example.utils.GlobalFeedAudioState.toggleSound()
            speakerBounceTrigger = !speakerBounceTrigger
            showSoundToast = true
            com.example.utils.SoundManager.playClickSound()
        }
        LaunchedEffect(showSoundToast) {
            if (showSoundToast) {
                kotlinx.coroutines.delay(1000)
                showSoundToast = false
            }
        }

        var retryAttempt by remember(video.id, video.videoUrl, isPlaying) { mutableIntStateOf(0) }
        var autoRetryCount by remember(video.id, video.videoUrl, isPlaying) { mutableIntStateOf(0) }
        var isAutoRetrying by remember(video.id, video.videoUrl, isPlaying) { mutableStateOf(false) }
        var detectedVideoRatio by remember(video.id) {
            mutableFloatStateOf(
                when {
                    video.aspectRatio > 0f -> video.aspectRatio
                    video.videoWidth > 0 && video.videoHeight > 0 -> video.videoWidth.toFloat() / video.videoHeight.toFloat()
                    else -> 0f
                }
            )
        }

        val unlockedKeys by com.example.repository.EntitlementRepository.unlockedKeysFlow.collectAsStateWithLifecycle()
        val purchaseStatusMap by com.example.repository.EntitlementRepository.purchaseStatusMapFlow.collectAsStateWithLifecycle()
        val purchaseRec = purchaseStatusMap[video.id]
        val liveUserForHome by com.example.model.RepositoryManager.currentUserState.collectAsStateWithLifecycle()
        val effectiveHomeViewerUid = remember(currentUid, liveUserForHome?.id) {
            currentUid.takeIf { it.isNotBlank() && it != "anonymous_user" }
                ?: liveUserForHome?.id?.takeIf { it.isNotBlank() && it != "anonymous_user" }
                ?: com.example.model.RepositoryManager.getCurrentUserId().takeIf { it.isNotBlank() && it != "anonymous_user" }
                ?: com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        }
        val isAuthorExclusive = effectiveHomeViewerUid.isNotEmpty() && (video.userId == effectiveHomeViewerUid || video.user.id == effectiveHomeViewerUid)
        val effectivePostPrice = if (video.postUnlockPrice > 0.0) video.postUnlockPrice else if (video.isPaidPost || video.isExclusiveContent) video.premiumPrice else 0.0
        val isExclusivePaidPost = (video.isExclusiveContent || video.isPaidPost || video.hasVaultMedia) && (effectivePostPrice > 0.0 || video.hasVaultMedia)
        val isUnlockedExclusive = remember(video.id, effectiveHomeViewerUid, unlockedKeys, isAuthorExclusive, isExclusivePaidPost) {
            if (!isExclusivePaidPost || isAuthorExclusive) true
            else unlockedKeys.contains("${effectiveHomeViewerUid}_${video.id}") ||
                com.example.repository.EntitlementRepository.hasAccessFast(
                    userId = effectiveHomeViewerUid,
                    creatorId = video.userId,
                    contentId = video.id,
                    isExclusive = true,
                    isPaidPost = true
                )
        }
        val isExclusiveLocked = isExclusivePaidPost && !isUnlockedExclusive
        var vaultPayload by remember(video.id) {
            mutableStateOf(com.example.repository.ExclusiveContentRepository.getCachedVaultMedia(video.id))
        }
        var isResolvingVault by remember(video.id) { mutableStateOf(false) }
        var showExclusiveUnlockSheet by remember(video.id) { mutableStateOf(false) }
        var showExclusiveReportDialog by remember(video.id) { mutableStateOf(false) }
        var isRealTimeReposted by remember(video.id, video.isReposted) { mutableStateOf(video.isReposted) }
        var realTimeRepostsCount by remember(video.id, video.repostsCount) { mutableIntStateOf(video.repostsCount) }
        var localRepostNote by remember(video.id) { mutableStateOf(video.repostThought.orEmpty()) }
        var showPostRepostOverlay by remember(video.id) { mutableStateOf(false) }
        var isRepostWriteInFlight by remember(video.id) { mutableStateOf(false) }

        LaunchedEffect(video.id, effectiveHomeViewerUid) {
            if (effectiveHomeViewerUid.isNotEmpty() && !isRepostWriteInFlight) {
                val savedRec = RepositoryManager.socialRepository.getSavedRepostRecord(video.id, effectiveHomeViewerUid)
                isRealTimeReposted = savedRec.isReposted
                video.isReposted = savedRec.isReposted
                localRepostNote = if (savedRec.isReposted) savedRec.note else ""
                video.repostThought = localRepostNote.ifBlank { null }
            }
        }

        val needsVaultLookup = isExclusivePaidPost && isUnlockedExclusive && (
            video.hasVaultMedia || video.videoUrl.isBlank() || (!isImage && com.example.utils.MediaResolver.isImage(video.videoUrl))
        )

        LaunchedEffect(video.id, isUnlockedExclusive, needsVaultLookup) {
            if (needsVaultLookup && vaultPayload == null) {
                isResolvingVault = true
                vaultPayload = com.example.repository.ExclusiveContentRepository.resolveUnlockedMedia(video.id)
                isResolvingVault = false
            }
        }

        if (isExclusivePaidPost && effectiveIsPlaying) {
            com.example.utils.ExclusiveScreenSecurityEffect(enabled = true)
        }

        val rawUnlockedMediaUrl = vaultPayload?.mediaUrl?.takeIf { it.isNotBlank() }
            ?: video.videoUrl.takeIf { it.isNotBlank() && (isImage || !com.example.utils.MediaResolver.isImage(it)) }
            ?: ""
        val activeMediaUrl = if (isExclusivePaidPost && !isUnlockedExclusive) {
            ""
        } else {
            rawUnlockedMediaUrl
        }
        val lockedHomePreviewUrl = remember(video.id, video.blurredThumbnailUrl, video.thumbnailUrl, video.videoUrl, vaultPayload?.thumbnailUrl) {
            video.blurredThumbnailUrl
                .ifBlank { vaultPayload?.thumbnailUrl.orEmpty() }
                .ifBlank { video.thumbnailUrl }
                .ifBlank { com.example.utils.MediaResolver.resolveVideoPosterUrl(video.videoUrl, video.thumbnailUrl) }
                .ifBlank { video.videoUrl }
        }
        val activeThumbUrl = if (isExclusivePaidPost && !isUnlockedExclusive) {
            lockedHomePreviewUrl
        } else {
            vaultPayload?.thumbnailUrl?.ifBlank { video.thumbnailUrl.ifBlank { lockedHomePreviewUrl } }
                ?: video.thumbnailUrl.ifBlank { lockedHomePreviewUrl }
        }

        LaunchedEffect(activeMediaUrl, isExclusiveLocked) {
            if (isExclusiveLocked || activeMediaUrl.isNotBlank()) {
                isPlayerError = false
                isAutoRetrying = false
                autoRetryCount = 0
            }
        }

        val homeMediaRecoveryGen by com.example.utils.GlobalFeedAudioState.mediaRecoveryGeneration.collectAsStateWithLifecycle()
        LaunchedEffect(homeMediaRecoveryGen) {
            if (homeMediaRecoveryGen > 0 && effectiveIsPlaying && !isExclusiveLocked && !isImage && (isPlayerError || !hasRenderedFirstFrame)) {
                isPlayerError = false
                isAutoRetrying = false
                autoRetryCount = 0
                retryAttempt++
            }
        }

        val homeAllowed by com.example.utils.GlobalMediaSessionManager.isHomeFeedPlaybackAllowed.collectAsStateWithLifecycle()
        val homeLifecycle by lifecycleOwner.lifecycle.currentStateFlow.collectAsState()
        val canPlay = com.example.utils.feedPlaybackAllowed(effectiveIsPlaying,
            homeLifecycle == androidx.lifecycle.Lifecycle.State.RESUMED, homeAllowed,
            isManuallyPaused, isExclusiveLocked, isPlayerError)
        com.example.studio.MeasurePlayback(video, exoPlayer, canPlay && !isImage && hasRenderedFirstFrame)
        val playNow by rememberUpdatedState(canPlay)
        val positionKey = remember(activeMediaUrl) {
            com.example.utils.MediaResolver.resolveVideoUrl(activeMediaUrl).ifBlank { activeMediaUrl }
        }
        var retryPosition by remember(video.id, activeMediaUrl, effectiveIsPlaying) { mutableLongStateOf(0L) }
        LaunchedEffect(canPlay, isSoundEnabled, hasMusic, isImage, exoPlayer, musicOverlayPlayer, playerState) {
            com.example.utils.ExoPlayerUtils.syncPlayerAudio(context, exoPlayer, musicOverlayPlayer,
                isSoundEnabled && canPlay, hasMusic, isImage, canPlay)
            exoPlayer?.playWhenReady = canPlay
            musicOverlayPlayer?.playWhenReady = canPlay
        }
        com.example.utils.WatchFeedPlayback(exoPlayer, canPlay && !isImage && !isAutoRetrying,
            retryAttempt, hasRenderedFirstFrame) {
            if (autoRetryCount < 3) {
                autoRetryCount++
                isAutoRetrying = true
            } else isPlayerError = true
        }
        LaunchedEffect(autoRetryCount, isAutoRetrying, activeMediaUrl, canPlay) {
            if (isAutoRetrying && autoRetryCount in 1..3 && canPlay && !isImage) {
                val waiting = exoPlayer
                val start = waiting?.currentPosition
                kotlinx.coroutines.delay(com.example.utils.VideoTranscoder.computeRetryBackoffMs(autoRetryCount))
                isAutoRetrying = false
                if (waiting != null && waiting === exoPlayer && hasRenderedFirstFrame &&
                    waiting.isPlaying && waiting.currentPosition != start) return@LaunchedEffect
                retryAttempt++
            }
        }
        LaunchedEffect(effectiveIsPlaying, activeMediaUrl, resolvedMusicUrl, isImage, retryAttempt, isUnlockedExclusive) {
            if (!effectiveIsPlaying || isExclusiveLocked) {
                showSoundToast = false
                hasRenderedFirstFrame = false
                isManuallyPaused = false
            }
            if (effectiveIsPlaying && !isExclusiveLocked) {
                // Wait 90ms for fast scroll flings to pass before touching ExoPlayer on the main thread
                if (!manualPlayRequested && retryAttempt == 0) {
                    kotlinx.coroutines.delay(90)
                }
                val mediaToPlayUrl = if (!isImage && activeMediaUrl.isNotEmpty()) {
                    activeMediaUrl
                } else if (isImage && !resolvedMusicUrl.isNullOrEmpty()) {
                    resolvedMusicUrl
                } else null

                if (mediaToPlayUrl != null) {
                    try {
                        val previous = exoPlayer
                        if (retryAttempt > 0 && !isImage && previous != null && previous.currentPosition > 0L) {
                            retryPosition = previous.currentPosition
                        }
                        exoPlayer = null
                        if (isImage) com.example.utils.ExoPlayerUtils.safeRelease(previous)
                        else com.example.utils.ExoPlayerUtils.releaseToPool(previous)
                        com.example.utils.ExoPlayerUtils.safeRelease(musicOverlayPlayer)
                        musicOverlayPlayer = null
                        hasRenderedFirstFrame = false
                        playerState = androidx.media3.common.Player.STATE_IDLE
                        if (retryAttempt > 0 && !isImage) {
                            com.example.utils.MediaResolver.clearDeadUrl(mediaToPlayUrl)
                            com.example.utils.VideoCacheManager.evictFromCache(context, mediaToPlayUrl)
                        }
                        val candidateUrls = if (isImage) {
                            listOf(mediaToPlayUrl)
                        } else {
                            com.example.utils.MediaResolver.getFallbackVideoUrls(mediaToPlayUrl).ifEmpty {
                                listOfNotNull(com.example.utils.MediaResolver.resolveVideoUrl(mediaToPlayUrl).takeIf { it.isNotBlank() })
                            }
                        }
                        val playUrl = candidateUrls.firstOrNull().orEmpty()
                        if (playUrl.isBlank()) {
                            exoPlayer = null
                            if (!isImage && autoRetryCount < 3) {
                                autoRetryCount++
                                isAutoRetrying = true
                                isPlayerError = false
                            } else {
                                isAutoRetrying = false
                                isPlayerError = true
                            }
                        } else {
                            var fallbackUrlIndex = 0
                            val player = (if (isImage) {
                                com.example.utils.ExoPlayerUtils.createExoPlayer(context, isMusic = true)
                            } else if (retryAttempt > 0) {
                                // Use software-decoder-preferred fallback when hardware codec failed/stalled on legacy videos
                                com.example.utils.ExoPlayerUtils.createExoPlayer(context, isMusic = false, forceSoftwareDecoder = true).also {
                                    com.example.utils.ExoPlayerUtils.markSoftwareDecoderPlayer(it)
                                }
                            } else {
                                com.example.utils.ExoPlayerUtils.acquireRecycledPlayer(context)
                            }).apply {
                                val initMix = com.example.api.MusicClient.computeDualAudioMix(
                                    isMuted = !com.example.utils.GlobalFeedAudioState.isSoundOn(),
                                    hasSelectedMusic = hasMusic && !isImage
                                )
                                repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
                                volume = if (isImage) {
                                    if (com.example.utils.GlobalFeedAudioState.isSoundOn()) 1f else 0f
                                } else {
                                    initMix.videoVolume
                                }
                                val audioAttributes = androidx.media3.common.AudioAttributes.Builder()
                                    .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                                    .setContentType(if (isImage) androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC else androidx.media3.common.C.AUDIO_CONTENT_TYPE_MOVIE)
                                    .build()
                                setAudioAttributes(audioAttributes, false)
                                if (!isImage) {
                                    com.example.utils.ExoPlayerUtils.applyLiteModeConstraints(this)
                                }
                                com.example.utils.ExoPlayerUtils.bindItemListener(this, object : androidx.media3.common.Player.Listener {
                                    override fun onRenderedFirstFrame() {
                                        if (exoPlayer !== this@apply) return
                                        hasRenderedFirstFrame = true
                                        isPlayerError = false
                                        isAutoRetrying = false
                                        autoRetryCount = 0
                                    }
                                    override fun onVideoSizeChanged(videoSize: androidx.media3.common.VideoSize) {
                                        if (exoPlayer !== this@apply) return
                                        if (videoSize.width > 0 && videoSize.height > 0) {
                                            detectedVideoRatio = videoSize.width.toFloat() / videoSize.height.toFloat()
                                        }
                                    }
                                    override fun onPlaybackStateChanged(state: Int) {
                                        if (exoPlayer !== this@apply) return
                                        playerState = state
                                        if (state == androidx.media3.common.Player.STATE_READY) {
                                            isPlayerError = false
                                            com.example.utils.ExoPlayerUtils.syncPlayerAudio(
                                                context = context,
                                                player = this@apply,
                                                musicOverlayPlayer = musicOverlayPlayer,
                                                isSoundEnabled = com.example.utils.GlobalFeedAudioState.isSoundOn(),
                                                hasSelectedMusic = hasMusic,
                                                isImagePost = isImage,
                                                shouldPlayNow = playNow
                                            )
                                            if (isImage) {
                                                hasRenderedFirstFrame = true
                                                autoRetryCount = 0
                                            }
                                        }
                                    }
                                    override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                                        if (exoPlayer !== this@apply) return
                                        android.util.Log.w("HomeFeedScreen", "ExoPlayer error: ${error.errorCodeName}")
                                        if (com.example.utils.shouldInvalidateVideo(error.errorCode)) {
                                            com.example.utils.VideoCacheManager.evictFromCache(context, playUrl)
                                        }
                                        if (!isImage && com.example.utils.needsSoftwareVideo(error.errorCode) && retryAttempt == 0) {
                                            com.example.utils.ExoPlayerUtils.markErroredPlayer(this@apply)
                                            isAutoRetrying = false
                                            isPlayerError = false
                                            retryAttempt++
                                            return
                                        }
                                        if (!isImage && fallbackUrlIndex + 1 < candidateUrls.size) {
                                            fallbackUrlIndex++
                                            val nextUrl = candidateUrls[fallbackUrlIndex]
                                            try {
                                                com.example.utils.MediaResolver.extractGoogleDriveFileId(mediaToPlayUrl)?.let { fid ->
                                                    com.example.utils.GoogleDrivePermissionRepairManager.repairPermissionAsync(fid)
                                                }
                                                setMediaSource(com.example.utils.VideoCacheManager.buildUncachedMediaSource(context, nextUrl))
                                                prepare()
                                                playWhenReady = playNow
                                                return
                                            } catch (_: Throwable) {}
                                        }
                                        if (!isImage) com.example.utils.ExoPlayerUtils.markErroredPlayer(this@apply)
                                        if (!isImage && autoRetryCount < 3) {
                                            autoRetryCount++
                                            isAutoRetrying = true
                                            isPlayerError = false
                                        } else {
                                            isAutoRetrying = false
                                            isPlayerError = true
                                        }
                                    }
                                })
                                if (!isImage) {
                                    val videoSource = if (retryAttempt > 0) {
                                        com.example.utils.VideoCacheManager.buildUncachedMediaSource(context, playUrl)
                                    } else {
                                        com.example.utils.MediaPreloadManager.buildCachedMediaSource(context, playUrl)
                                    }
                                    setMediaSource(videoSource)
                                } else {
                                    val mediaItem = androidx.media3.common.MediaItem.Builder().setUri(android.net.Uri.parse(playUrl)).build()
                                    setMediaItem(mediaItem)
                                }
                                prepare()
                                if (!isImage) {
                                    val savedPos = retryPosition.takeIf { it > 0L } ?: feedPositions?.read(video.id, positionKey) ?: 0L
                                    if (savedPos > 0L) seekTo(savedPos)
                                }
                                playWhenReady = playNow
                            }
                            exoPlayer = player

                            // Play selected song simultaneously on Video Posts at high volume alongside video sound
                            if (!isImage && !resolvedMusicUrl.isNullOrBlank()) {
                                runCatching {
                                    com.example.utils.ExoPlayerUtils.safeRelease(musicOverlayPlayer)
                                    val musicPlayUrl = com.example.utils.MediaResolver.resolveVideoUrl(resolvedMusicUrl)
                                        .ifBlank { resolvedMusicUrl }
                                    val overlayMix = com.example.api.MusicClient.computeDualAudioMix(
                                        isMuted = !com.example.utils.GlobalFeedAudioState.isSoundOn(),
                                        hasSelectedMusic = true
                                    )
                                    val overlayPlayer = com.example.utils.ExoPlayerUtils.createExoPlayer(context, isMusic = true).apply {
                                        repeatMode = androidx.media3.common.Player.REPEAT_MODE_ALL
                                        volume = overlayMix.musicVolume
                                        val musicAttrs = androidx.media3.common.AudioAttributes.Builder()
                                            .setUsage(androidx.media3.common.C.USAGE_MEDIA)
                                            .setContentType(androidx.media3.common.C.AUDIO_CONTENT_TYPE_MUSIC)
                                            .build()
                                        setAudioAttributes(musicAttrs, false)
                                        var musicFallbackTried = false
                                        com.example.utils.ExoPlayerUtils.bindItemListener(this, object : androidx.media3.common.Player.Listener {
                                            override fun onPlayerError(error: androidx.media3.common.PlaybackException) {
                                                if (!musicFallbackTried) {
                                                    musicFallbackTried = true
                                                    runCatching {
                                                        setMediaItem(
                                                            androidx.media3.common.MediaItem.fromUri(
                                                                android.net.Uri.parse(com.example.utils.MediaResolver.FALLBACK_AUDIO_URL)
                                                            )
                                                        )
                                                        prepare()
                                                        playWhenReady = playNow
                                                    }
                                                }
                                            }
                                        })
                                        setMediaItem(androidx.media3.common.MediaItem.fromUri(android.net.Uri.parse(musicPlayUrl)))
                                        prepare()
                                        playWhenReady = playNow
                                    }
                                    musicOverlayPlayer = overlayPlayer
                                }
                            } else {
                                com.example.utils.ExoPlayerUtils.safeRelease(musicOverlayPlayer)
                                musicOverlayPlayer = null
                            }
                        }
                    } catch (e: Throwable) {
                        if (e is kotlinx.coroutines.CancellationException) throw e
                        isAutoRetrying = false
                        isPlayerError = true
                    }
                } else {
                    if (!isImage) {
                        exoPlayer?.let { p ->
                            feedPositions?.store(video.id, positionKey, com.example.utils.ExoPlayerUtils.safeGetPosition(p), com.example.utils.ExoPlayerUtils.safeGetDuration(p))
                        }
                    }
                    com.example.utils.ExoPlayerUtils.safePause(exoPlayer)
                    com.example.utils.ExoPlayerUtils.releaseToPool(exoPlayer)
                    exoPlayer = null
                    com.example.utils.ExoPlayerUtils.safePause(musicOverlayPlayer)
                    com.example.utils.ExoPlayerUtils.safeRelease(musicOverlayPlayer)
                    musicOverlayPlayer = null
                }
            } else {
                if (!isImage) {
                    exoPlayer?.let { p ->
                        feedPositions?.store(video.id, positionKey, com.example.utils.ExoPlayerUtils.safeGetPosition(p), com.example.utils.ExoPlayerUtils.safeGetDuration(p))
                    }
                }
                com.example.utils.ExoPlayerUtils.safePause(exoPlayer)
                com.example.utils.ExoPlayerUtils.releaseToPool(exoPlayer)
                exoPlayer = null
                com.example.utils.ExoPlayerUtils.safePause(musicOverlayPlayer)
                com.example.utils.ExoPlayerUtils.safeRelease(musicOverlayPlayer)
                musicOverlayPlayer = null
            }
        }
        
        DisposableEffect(lifecycleOwner, exoPlayer, musicOverlayPlayer) {
            val observer = androidx.lifecycle.LifecycleEventObserver { _, event ->
                if (event == androidx.lifecycle.Lifecycle.Event.ON_PAUSE) {
                    com.example.utils.ExoPlayerUtils.safePause(exoPlayer)
                    com.example.utils.ExoPlayerUtils.safePause(musicOverlayPlayer)
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)

            val emergencyPause: () -> Unit = {
                com.example.utils.ExoPlayerUtils.safePause(exoPlayer)
                runCatching { exoPlayer?.volume = 0f }
                com.example.utils.ExoPlayerUtils.safePause(musicOverlayPlayer)
                runCatching { musicOverlayPlayer?.volume = 0f }
            }
            com.example.utils.GlobalMediaSessionManager.registerPauseCallback(emergencyPause)

            onDispose {
                lifecycleOwner.lifecycle.removeObserver(observer)
                com.example.utils.GlobalMediaSessionManager.unregisterPauseCallback(emergencyPause)
            }
        }
        
        DisposableEffect(video.id, activeMediaUrl, resolvedMusicUrl, effectiveIsPlaying) {
            onDispose {
                if (!isImage) {
                    exoPlayer?.let { p ->
                        feedPositions?.store(video.id, positionKey, com.example.utils.ExoPlayerUtils.safeGetPosition(p), com.example.utils.ExoPlayerUtils.safeGetDuration(p))
                    }
                }
                if (isImage) {
                    com.example.utils.ExoPlayerUtils.safeRelease(exoPlayer)
                } else {
                    com.example.utils.ExoPlayerUtils.releaseToPool(exoPlayer)
                }
                exoPlayer = null
                com.example.utils.ExoPlayerUtils.safeRelease(musicOverlayPlayer)
                musicOverlayPlayer = null
            }
        }

        var selectedAspectMode by remember(video.id) {
            mutableStateOf(if (isImage || detectedVideoRatio > 0f) "Original" else "4:5")
        } // "Original", "4:5", "1:1", "16:9"
        val resolvedAspectRatio = when (selectedAspectMode) {
            "1:1" -> 1f
            "16:9" -> 16f / 9f
            "Original" -> if (detectedVideoRatio > 0f) {
                if (isImage) detectedVideoRatio.coerceIn(0.45f, 2.50f) else detectedVideoRatio.coerceIn(0.75f, 1.91f)
            } else {
                4f / 5f
            }
            else -> 4f / 5f
        }
        var showTaggedUsersOverlay by remember(video.id) { mutableStateOf(false) }
        var showSaveCollectionBanner by remember { mutableStateOf(false) }
        var savedCollectionName by remember { mutableStateOf("All Posts") }
        var showCollectionPickerDialog by remember { mutableStateOf(false) }

        LaunchedEffect(showSaveCollectionBanner) {
            if (showSaveCollectionBanner) {
                kotlinx.coroutines.delay(3500)
                showSaveCollectionBanner = false
            }
        }

        DoubleTapLikeBox(
            onDoubleTapLike = {
                if (isExclusivePaidPost && !isUnlockedExclusive) {
                    showExclusiveUnlockSheet = true
                    return@DoubleTapLikeBox
                }
                if (!isRealTimeLiked) {
                    lastLocalLikeMs = System.currentTimeMillis()
                    isRealTimeLiked = true
                    realTimeLikesCount++
                    onLike()
                }
                if (!isImage && activeMediaUrl.isNotEmpty()) {
                    manualPlayRequested = true
                    isManuallyPaused = false
                }
            },
            onSingleTap = {
                if (isExclusivePaidPost && !isUnlockedExclusive) {
                    showExclusiveUnlockSheet = true
                    return@DoubleTapLikeBox
                }
                if (!isImage || hasMusic) {
                    manualPlayRequested = true
                    toggleSound()
                }
                if (isImage) {
                    showTaggedUsersOverlay = !showTaggedUsersOverlay
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(resolvedAspectRatio)
                .clip(androidx.compose.ui.graphics.RectangleShape)
                .clipToBounds()
                .background(androidx.compose.ui.graphics.Color.Black)
        ) {
            val isPlayingOrReady = (playerState == androidx.media3.common.Player.STATE_READY || (exoPlayer?.isPlaying == true)) && (isImage || hasRenderedFirstFrame)
            val hasMedia = video.videoUrl.isNotEmpty() || video.videoUrls.isNotEmpty() || video.thumbnailUrl.isNotEmpty()

            // LAYER 1 (BOTTOM): Video Player Surface (attached immediately so frame decodes underneath poster)
            if (activeMediaUrl.isNotEmpty() && !isImage && exoPlayer != null && !isPlayerError) {
                val targetResizeMode = if (selectedAspectMode == "Original" || selectedAspectMode == "16:9" || detectedVideoRatio >= 1.1f) {
                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT
                } else {
                    androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                }
                androidx.compose.ui.viewinterop.AndroidView(
                    factory = { ctx ->
                        com.example.utils.ExoPlayerUtils.createTexturePlayerView(ctx).apply {
                            player = exoPlayer
                            useController = false
                            resizeMode = targetResizeMode
                            setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                            setBackgroundColor(android.graphics.Color.TRANSPARENT)
                            clipChildren = true
                            clipToPadding = true
                            clipToOutline = true
                            outlineProvider = android.view.ViewOutlineProvider.BOUNDS
                        }
                    },
                    update = { playerView ->
                        playerView.clipChildren = true
                        playerView.clipToPadding = true
                        playerView.clipToOutline = true
                        playerView.outlineProvider = android.view.ViewOutlineProvider.BOUNDS
                        if (playerView.resizeMode != targetResizeMode) {
                            playerView.resizeMode = targetResizeMode
                        }
                        val binding = Triple(video.id, activeMediaUrl, retryAttempt)
                        if (playerView.player !== exoPlayer || playerView.tag != binding) {
                            if (playerView.tag != null && playerView.player === exoPlayer) playerView.player = null
                            playerView.tag = binding
                            playerView.player = exoPlayer
                            val attached = exoPlayer
                            if (attached != null && attached.playbackState == androidx.media3.common.Player.STATE_READY && !hasRenderedFirstFrame && attached.videoSize.width > 0) {
                                try {
                                    attached.seekTo(attached.currentPosition.coerceAtLeast(0L))
                                } catch (_: Exception) {}
                            }
                        }
                        if (!video.isFilterBaked) {
                            com.example.filters.InstagramFilterPipeline.applyVideoRenderFilter(
                                playerView = playerView,
                                filterId = video.filterId,
                                intensity = video.filterIntensity
                            )
                        }
                    },
                    onRelease = { playerView ->
                        playerView.player = null
                    },
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxSize()
                        .clip(androidx.compose.ui.graphics.RectangleShape)
                        .clipToBounds()
                )
            }

            // LAYER 2 (MIDDLE): Poster / Carousel Overlay (never loaded before unlock when exclusive-locked)
            if (hasMedia && !isExclusiveLocked && (!isPlayingOrReady || isImage || isPlayerError)) {
                if (isImage) {
                    val rawMediaList = if (video.videoUrls.isNotEmpty()) {
                        video.videoUrls.filter { it.isNotBlank() }
                    } else {
                        listOfNotNull(
                            video.thumbnailUrl.takeIf { it.isNotBlank() } ?: video.videoUrl.takeIf { it.isNotBlank() }
                        )
                    }
                    val mediaList = rawMediaList.take(20)
                    if (mediaList.size > 1) {
                        val carouselPagerState = androidx.compose.foundation.pager.rememberPagerState(pageCount = { mediaList.size })
                        Box(modifier = Modifier.fillMaxSize()) {
                            androidx.compose.foundation.pager.HorizontalPager(
                                state = carouselPagerState,
                                modifier = Modifier.fillMaxSize()
                            ) { pageIndex ->
                                val rawPageUrl = mediaList[pageIndex]
                                val fallbackUrls = remember(rawPageUrl) {
                                    com.example.utils.MediaResolver.getFallbackImageUrls(rawPageUrl).ifEmpty { listOf(rawPageUrl) }
                                }
                                var urlIndex by remember(rawPageUrl) { mutableIntStateOf(0) }
                                var isImgFailed by remember(rawPageUrl) { mutableStateOf(false) }
                                var isImgLoading by remember(rawPageUrl) { mutableStateOf(true) }
                                val currentImgUrl = fallbackUrls.getOrElse(urlIndex) { rawPageUrl }
                                val imageReq = remember(currentImgUrl) {
                                    com.example.utils.ExoPlayerUtils.buildFastPosterRequest(
                                        context = context,
                                        url = currentImgUrl,
                                        widthPx = 900,
                                        heightPx = 1125,
                                        onError = {
                                            if (urlIndex + 1 < fallbackUrls.size) {
                                                urlIndex++
                                            } else {
                                                isImgLoading = false
                                                isImgFailed = true
                                            }
                                        }
                                    )
                                }
                                Box(modifier = Modifier.fillMaxSize().background(Color(0xFF14151C))) {
                                    if (isImgLoading && !isImgFailed) {
                                        ExclusiveSkeletonBox(modifier = Modifier.fillMaxSize(), cornerRadius = 0)
                                    }
                                    val carouselColorFilter = com.example.filters.rememberComposeFilterColorFilter(
                                        filterId = video.filterId,
                                        intensity = video.filterIntensity,
                                        isFilterBaked = video.isFilterBaked
                                    )
                                    coil.compose.AsyncImage(
                                        model = imageReq,
                                        contentDescription = "Post Media ${pageIndex + 1}",
                                        modifier = Modifier.fillMaxSize(),
                                        contentScale = if (selectedAspectMode == "Original") ContentScale.Fit else ContentScale.Crop,
                                        colorFilter = carouselColorFilter,
                                        onLoading = {
                                            isImgLoading = true
                                        },
                                        onError = {
                                            if (urlIndex + 1 < fallbackUrls.size) {
                                                urlIndex++
                                            } else {
                                                isImgLoading = false
                                                isImgFailed = true
                                            }
                                        },
                                        onSuccess = { success ->
                                            isImgLoading = false
                                            isImgFailed = false
                                            if (pageIndex == 0 && detectedVideoRatio <= 0f) {
                                                val dw = success.result.drawable.intrinsicWidth
                                                val dh = success.result.drawable.intrinsicHeight
                                                if (dw > 0 && dh > 0) {
                                                    detectedVideoRatio = dw.toFloat() / dh.toFloat()
                                                }
                                            }
                                        }
                                    )
                                    com.example.filters.FilterEffectOverlay(
                                        filterId = video.filterId,
                                        intensity = video.filterIntensity,
                                        isVideo = false,
                                        isFilterBaked = video.isFilterBaked
                                    )
                                    if (isImgFailed) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxSize()
                                                .background(Color(0xFF1A1A22))
                                                .clickable {
                                                    com.example.utils.MediaResolver.extractGoogleDriveFileId(rawPageUrl)?.let { fid ->
                                                        com.example.utils.GoogleDrivePermissionRepairManager.repairPermissionAsync(fid)
                                                    }
                                                    isImgFailed = false
                                                    urlIndex = 0
                                                },
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = Color.White, modifier = Modifier.size(32.dp))
                                                Spacer(modifier = Modifier.height(6.dp))
                                                Text("Tap to reload photo", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                            }
                                        }
                                    }
                                }
                            }
                            // Instagram-style 1/N Carousel Counter Pill at Top-Right
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color.Black.copy(alpha = 0.65f),
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(12.dp)
                            ) {
                                Text(
                                    text = "${carouselPagerState.currentPage + 1}/${mediaList.size}",
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                                )
                            }
                            // Animated Carousel Pill Dots Indicator (socialindia.zip style)
                            Row(
                                modifier = Modifier
                                    .align(Alignment.BottomCenter)
                                    .padding(bottom = 12.dp)
                                    .background(Color.Black.copy(alpha = 0.52f), RoundedCornerShape(12.dp))
                                    .padding(horizontal = 8.dp, vertical = 5.dp),
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                repeat(mediaList.size) { iteration ->
                                    val isSelected = carouselPagerState.currentPage == iteration
                                    val dotWidth by androidx.compose.animation.core.animateDpAsState(
                                        targetValue = if (isSelected) 16.dp else 6.dp,
                                        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.7f, stiffness = 450f),
                                        label = "home_dot_w"
                                    )
                                    val dotColor by androidx.compose.animation.animateColorAsState(
                                        targetValue = if (isSelected) Color(0xFF0095F6) else Color.White.copy(alpha = 0.5f),
                                        label = "home_dot_color"
                                    )
                                    Box(
                                        modifier = Modifier
                                            .height(6.dp)
                                            .width(dotWidth)
                                            .clip(CircleShape)
                                            .background(dotColor)
                                    )
                                }
                            }
                        }
                    } else {
                        val unlockedVaultUrl = vaultPayload?.mediaUrl
                        val rawSingleImg = if (isExclusivePaidPost && isUnlockedExclusive && !unlockedVaultUrl.isNullOrBlank()) {
                            unlockedVaultUrl
                        } else {
                            activeThumbUrl.takeIf { it.isNotBlank() } ?: activeMediaUrl.ifBlank { video.blurredThumbnailUrl }
                        }
                        val fallbackUrls = remember(rawSingleImg) {
                            com.example.utils.MediaResolver.getFallbackImageUrls(rawSingleImg).ifEmpty { listOf(rawSingleImg) }
                        }
                        var urlIndex by remember(rawSingleImg) { mutableIntStateOf(0) }
                        var isSingleImgFailed by remember(rawSingleImg) { mutableStateOf(false) }
                        var isSingleImgLoading by remember(rawSingleImg) { mutableStateOf(true) }
                        var singleImgRetryKey by remember(rawSingleImg) { mutableIntStateOf(0) }
                        val currentImgUrl = fallbackUrls.getOrElse(urlIndex) { rawSingleImg }
                        LaunchedEffect(homeMediaRecoveryGen) {
                            if (homeMediaRecoveryGen > 0 && isSingleImgFailed) {
                                isSingleImgFailed = false
                                isSingleImgLoading = true
                                urlIndex = 0
                                singleImgRetryKey++
                            }
                        }
                        LaunchedEffect(isSingleImgLoading, urlIndex, singleImgRetryKey) {
                            if (isSingleImgLoading && !isSingleImgFailed) {
                                kotlinx.coroutines.delay(9_500L)
                                if (isSingleImgLoading && !isSingleImgFailed) {
                                    android.util.Log.w("HomeFeedScreen", "Photo load timeout (>9.5s)")
                                    if (urlIndex + 1 < fallbackUrls.size) {
                                        urlIndex++
                                    } else if (singleImgRetryKey < 2) {
                                        urlIndex = 0
                                        singleImgRetryKey++
                                    } else {
                                        isSingleImgLoading = false
                                        isSingleImgFailed = true
                                    }
                                }
                            }
                        }
                        val singleImgReq = remember(currentImgUrl, singleImgRetryKey) {
                            com.example.utils.ExoPlayerUtils.buildFastPosterRequest(
                                context = context,
                                url = currentImgUrl,
                                widthPx = 900,
                                heightPx = 1125,
                                onError = {
                                    android.util.Log.w("HomeFeedScreen", "Photo load error")
                                    if (urlIndex + 1 < fallbackUrls.size) {
                                        urlIndex++
                                    } else {
                                        isSingleImgLoading = false
                                        isSingleImgFailed = true
                                    }
                                }
                            )
                        }
                        var pinchScale by remember(rawSingleImg) { mutableFloatStateOf(1f) }
                        var pinchOffset by remember(rawSingleImg) { mutableStateOf(Offset.Zero) }
                        val animatedPinchScale by animateFloatAsState(
                            targetValue = pinchScale,
                            animationSpec = com.example.ui.motion.SocialMotion.springSnappy(),
                            label = "photo_pinch_scale"
                        )
                        val animatedPinchOffset by androidx.compose.animation.core.animateOffsetAsState(
                            targetValue = pinchOffset,
                            animationSpec = com.example.ui.motion.SocialMotion.springSnappy(),
                            label = "photo_pinch_offset"
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF14151C))
                                .pointerInput(rawSingleImg) {
                                    awaitEachGesture {
                                        awaitFirstDown(requireUnconsumed = false)
                                        do {
                                            val event = awaitPointerEvent()
                                            val pressedCount = event.changes.count { it.pressed }
                                            if (pressedCount >= 2) {
                                                val zoom = event.calculateZoom()
                                                val pan = event.calculatePan()
                                                pinchScale = (pinchScale * zoom).coerceIn(1f, 3f)
                                                if (pinchScale > 1.02f) {
                                                    pinchOffset += pan
                                                }
                                                event.changes.forEach { it.consume() }
                                            }
                                        } while (event.changes.any { it.pressed })
                                        pinchScale = 1f
                                        pinchOffset = Offset.Zero
                                    }
                                }
                        ) {
                            if (isSingleImgLoading && !isSingleImgFailed) {
                                ExclusiveSkeletonBox(modifier = Modifier.fillMaxSize(), cornerRadius = 0)
                            }
                            val singleColorFilter = com.example.filters.rememberComposeFilterColorFilter(
                                filterId = video.filterId,
                                intensity = video.filterIntensity,
                                isFilterBaked = video.isFilterBaked
                            )
                            coil.compose.AsyncImage(
                                model = singleImgReq,
                                contentDescription = "Post Media",
                                modifier = Modifier
                                    .fillMaxSize()
                                    .graphicsLayer {
                                        scaleX = animatedPinchScale
                                        scaleY = animatedPinchScale
                                        translationX = animatedPinchOffset.x
                                        translationY = animatedPinchOffset.y
                                    },
                                contentScale = if (selectedAspectMode == "Original") ContentScale.Fit else ContentScale.Crop,
                                colorFilter = singleColorFilter,
                                onLoading = {
                                    isSingleImgLoading = true
                                },
                                onError = {
                                    if (urlIndex + 1 < fallbackUrls.size) {
                                        urlIndex++
                                    } else {
                                        isSingleImgLoading = false
                                        isSingleImgFailed = true
                                    }
                                },
                                onSuccess = { success ->
                                    isSingleImgLoading = false
                                    isSingleImgFailed = false
                                    if (detectedVideoRatio <= 0f) {
                                        val dw = success.result.drawable.intrinsicWidth
                                        val dh = success.result.drawable.intrinsicHeight
                                        if (dw > 0 && dh > 0) {
                                            detectedVideoRatio = dw.toFloat() / dh.toFloat()
                                        }
                                    }
                                }
                            )
                            com.example.filters.FilterEffectOverlay(
                                filterId = video.filterId,
                                intensity = video.filterIntensity,
                                isVideo = false,
                                isFilterBaked = video.isFilterBaked
                            )
                            if (isSingleImgFailed) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxSize()
                                        .background(Color(0xFF1A1A22))
                                        .clickable {
                                            com.example.utils.MediaResolver.extractGoogleDriveFileId(rawSingleImg)?.let { fid ->
                                                com.example.utils.GoogleDrivePermissionRepairManager.repairPermissionAsync(fid)
                                            }
                                            isSingleImgFailed = false
                                            urlIndex = 0
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Icon(Icons.Default.Refresh, contentDescription = "Retry", tint = Color.White, modifier = Modifier.size(32.dp))
                                        Spacer(modifier = Modifier.height(6.dp))
                                        Text("Tap to reload photo", color = Color.White.copy(alpha = 0.8f), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                } else {
                    val primaryPoster = remember(activeMediaUrl, activeThumbUrl) {
                        com.example.utils.ExoPlayerUtils.peekExtractedPosterUri(activeMediaUrl)
                            ?: com.example.utils.MediaResolver.resolveVideoPosterUrl(activeMediaUrl, activeThumbUrl)
                    }
                    var primaryPosterFailed by remember(video.id, primaryPoster) {
                        mutableStateOf(false)
                    }
                    var extractedLegacyPoster by remember(video.id, activeMediaUrl, primaryPoster) {
                        mutableStateOf<String?>(null)
                    }
                    LaunchedEffect(video.id, activeMediaUrl, primaryPoster, primaryPosterFailed) {
                        if ((primaryPoster.isBlank() || primaryPosterFailed) && activeMediaUrl.isNotBlank() && extractedLegacyPoster.isNullOrBlank()) {
                            extractedLegacyPoster = com.example.utils.ExoPlayerUtils.getOrExtractRemoteVideoPoster(context, activeMediaUrl)
                        }
                    }
                    val posterUrl = remember(primaryPoster, primaryPosterFailed, extractedLegacyPoster, video.musicTrackImageUrl, video.user.avatarUrl, video.id) {
                        val effectivePrimary = if (primaryPosterFailed) "" else primaryPoster
                        effectivePrimary.ifBlank { extractedLegacyPoster.orEmpty() }.ifBlank {
                            video.musicTrackImageUrl?.takeIf { it.isNotBlank() }
                                ?: video.user.avatarUrl
                        }
                    }
                    val posterReq = remember(posterUrl) {
                        com.example.utils.ExoPlayerUtils.buildFastPosterRequest(
                            context = context,
                            url = posterUrl,
                            widthPx = 720,
                            heightPx = 960,
                            onError = {
                                if (!primaryPosterFailed && posterUrl == primaryPoster && primaryPoster.isNotBlank()) {
                                    primaryPosterFailed = true
                                }
                            }
                        )
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF14151C))
                    ) {
                        val videoPosterColorFilter = com.example.filters.rememberComposeFilterColorFilter(
                            filterId = video.filterId,
                            intensity = video.filterIntensity,
                            isFilterBaked = video.isFilterBaked
                        )
                        coil.compose.AsyncImage(
                            model = posterReq,
                            contentDescription = null,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop,
                            colorFilter = videoPosterColorFilter
                        )

                        if (isPlayerError && !isAutoRetrying && !isResolvingVault && !isExclusiveLocked && activeMediaUrl.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(Color.Black.copy(alpha = 0.75f))
                                    .clickable {
                                        com.example.utils.MediaResolver.clearDeadUrl(activeMediaUrl)
                                        com.example.utils.VideoCacheManager.evictFromCache(context, activeMediaUrl)
                                        com.example.utils.MediaResolver.extractGoogleDriveFileId(activeMediaUrl)?.let { fid ->
                                            com.example.utils.GoogleDrivePermissionRepairManager.repairPermissionAsync(fid)
                                        }
                                        autoRetryCount = 0
                                        isAutoRetrying = false
                                        isPlayerError = false
                                        manualPlayRequested = true
                                        retryAttempt++
                                    }
                                    .padding(horizontal = 16.dp, vertical = 10.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.Refresh, contentDescription = "Retry Video", tint = Color.White, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Tap to retry video", color = Color.White, fontSize = 12.5.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        } else if (isAutoRetrying || (effectiveIsPlaying && !hasRenderedFirstFrame)) {
                            ExclusiveSkeletonBox(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .alpha(0.35f),
                                cornerRadius = 0
                            )
                            com.example.ui.components.TikTokOrbitLoadingSpinner(
                                modifier = Modifier.align(Alignment.Center),
                                dotSize = 11.dp,
                                orbitRadius = 11.dp
                            )
                        }
                    }
                }
            }

            // LAYER 3 (TOP): Instagram-style Reel Badge on Video Posts (hidden when exclusive-locked)
            if (!isImage && !isExclusiveLocked) {
                exoPlayer?.takeIf { effectiveIsPlaying }?.let { activeHomePlayer ->
                    FeedTimeline(
                        player = activeHomePlayer,
                        paused = isManuallyPaused,
                        music = musicOverlayPlayer,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .zIndex(12f)
                    )
                }
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(12.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(Color.Black.copy(alpha = 0.6f))
                        .clickable { onReelsClick() }
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = SocialGlyphs.play,
                            contentDescription = "Watch Reel",
                            tint = Color.White,
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "Reel",
                            color = Color.White,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            // Interactive User Tagging (@) & Aspect Ratio Switcher (1:1 / 4:5 / 16:9) at Bottom-Left
            val taggedUsernames = remember(video.collaborators, video.description) {
                val mentionRegex = Regex("@([A-Za-z0-9_.]+)")
                val extracted = mentionRegex.findAll(video.description).map { it.groupValues[1] }.toList()
                val collabs = video.collaborators.map { it.username }.filter { it.isNotBlank() }
                (collabs + extracted).distinct().ifEmpty { listOf(video.user.username.ifEmpty { "creator" }) }
            }

            if (!isExclusiveLocked) {
            Row(
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // User Tagging Person Icon
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .bounceClick()
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f))
                        .clickable { showTaggedUsersOverlay = !showTaggedUsersOverlay },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Person,
                        contentDescription = "Tagged Users",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                }

                // Clean Instagram-style overlay: only tagged users icon (removed cluttered View products / Original / PiP pills)
            }
            }

            if (showTaggedUsersOverlay && !isExclusiveLocked) {
                ModalBottomSheet(
                    onDismissRequest = { showTaggedUsersOverlay = false },
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .navigationBarsPadding(),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Text(
                            text = "In this video",
                            fontSize = 17.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.padding(bottom = 4.dp)
                        )
                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        val people = remember(video.user, video.collaborators, taggedUsernames) {
                            buildList {
                                add(Triple(video.userId, video.user.username.ifBlank { "creator" }, video.user.avatarUrl))
                                video.collaborators.forEach { c ->
                                    if (none { it.first == c.id }) add(Triple(c.id, c.username, c.avatarUrl))
                                }
                                taggedUsernames.forEach { handle ->
                                    if (none { it.second.equals(handle, ignoreCase = true) }) {
                                        add(Triple("", handle, ""))
                                    }
                                }
                            }
                        }
                        people.forEach { (uid, handle, avatar) ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable {
                                        showTaggedUsersOverlay = false
                                        if (uid.isNotBlank() && uid != video.userId) {
                                            onMentionClick(uid)
                                        } else {
                                            onProfileClick()
                                        }
                                    }
                                    .padding(vertical = 8.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                com.example.ui.components.StoryAvatar(
                                    userId = uid,
                                    size = 40.dp,
                                    avatarUrl = avatar,
                                    username = handle,
                                    enableStoryTap = false
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "@$handle",
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 14.sp,
                                        color = MaterialTheme.colorScheme.onSurface
                                    )
                                    Text(
                                        text = if (uid == video.userId) "Creator" else "Tagged in this post",
                                        fontSize = 12.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }

            // Save to Collection Floating Action Strip at Bottom of Media
            androidx.compose.animation.AnimatedVisibility(
                visible = showSaveCollectionBanner,
                enter = androidx.compose.animation.slideInVertically(
                    animationSpec = com.example.ui.motion.SocialMotion.springSheet(),
                    initialOffsetY = { it }
                ) + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutVertically(targetOffsetY = { it }) + androidx.compose.animation.fadeOut(),
                modifier = Modifier.align(Alignment.BottomCenter)
            ) {
                Surface(
                    color = Color(0xFF1E1E24).copy(alpha = 0.95f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.BookmarkAdded, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = "Saved to $savedCollectionName",
                                color = Color.White,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        Text(
                            text = "Save to collection",
                            color = Color(0xFF0095F6),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.clickable { showCollectionPickerDialog = true }
                        )
                    }
                }
            }

            // Buffering Spinner (TikTok-style orbiting dual spheres)
            if (playerState == androidx.media3.common.Player.STATE_BUFFERING && !isImage && isPlaying) {
                Box(
                    modifier = Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center
                ) {
                    com.example.ui.components.TikTokOrbitLoadingSpinner(
                        dotSize = 12.dp,
                        orbitRadius = 12.dp
                    )
                }
            }

            // Central Animated Speaker Indicator when toggled
            androidx.compose.animation.AnimatedVisibility(
                visible = showSoundToast,
                enter = androidx.compose.animation.fadeIn() + androidx.compose.animation.scaleIn(initialScale = 0.7f),
                exit = androidx.compose.animation.fadeOut() + androidx.compose.animation.scaleOut(targetScale = 0.7f),
                modifier = Modifier.align(Alignment.Center)
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(30.dp)
                    )
                }
            }

            // Dedicated Bottom-Right Floating Dark Translucent Play/Pause & Mute/Unmute Circular Buttons
            if ((!isExclusivePaidPost || isUnlockedExclusive) && ((!isImage && activeMediaUrl.isNotEmpty()) || (isImage && hasMusic))) {
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(end = 12.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!isImage && activeMediaUrl.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(28.dp)
                                .bounceClick()
                                .clip(CircleShape)
                                .background(Color.Black.copy(alpha = 0.65f))
                                .clickable {
                                    manualPlayRequested = true
                                    isManuallyPaused = !isManuallyPaused
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isManuallyPaused) SocialGlyphs.play else SocialGlyphs.pause,
                                contentDescription = if (isManuallyPaused) "Play Video" else "Pause Video",
                                tint = Color.White,
                                modifier = Modifier.size(15.dp)
                            )
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .bounceClick()
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.65f))
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null,
                                onClick = {
                                    manualPlayRequested = true
                                    toggleSound()
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                            contentDescription = if (isMuted) "Unmute Audio" else "Mute Audio",
                            tint = Color.White,
                            modifier = Modifier
                                .size(15.dp)
                                .scale(speakerScale)
                        )
                    }
                }
            }

            // Small profile-photo Repost bubble for current user's repost on this post
            RepostBubbleAvatarBadge(
                visible = isRealTimeReposted && effectiveHomeViewerUid.isNotEmpty() && !isExclusiveLocked,
                userId = effectiveHomeViewerUid,
                userAvatarUrl = liveUserForHome?.avatarUrl ?: RepositoryManager.currentUserAvatar,
                username = liveUserForHome?.username?.ifBlank { RepositoryManager.currentUsername } ?: RepositoryManager.currentUsername,
                thoughtNote = localRepostNote,
                extraReposterUserIds = emptyList(),
                postId = video.id,
                onClick = {
                    if (isRealTimeReposted && !isRepostWriteInFlight) {
                        showPostRepostOverlay = true
                    }
                },
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 12.dp)
            )

            // --- CREATOR GOLD BADGE & UNLOCKED EXCLUSIVE INDICATOR ---
            if (isExclusivePaidPost && isUnlockedExclusive) {
                ExclusiveGoldBadge(
                    label = if (isAuthorExclusive) "Exclusive" else "Unlocked",
                    priceInr = if (isAuthorExclusive) effectivePostPrice else null,
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(12.dp)
                )
            }

            // Skeleton shimmer briefly while fetching unlocked vault media
            if (isExclusivePaidPost && isUnlockedExclusive && isResolvingVault) {
                ExclusiveSkeletonBox(modifier = Modifier.fillMaxSize(), cornerRadius = 0)
            }

            var wasHomePostLocked by remember(video.id) { mutableStateOf(isExclusiveLocked) }
            var showHomeUnlockBurst by remember(video.id) { mutableStateOf(false) }
            LaunchedEffect(isExclusiveLocked) {
                if (wasHomePostLocked && !isExclusiveLocked && isExclusivePaidPost) {
                    showHomeUnlockBurst = true
                    kotlinx.coroutines.delay(700)
                    showHomeUnlockBurst = false
                }
                wasHomePostLocked = isExclusiveLocked
            }

            ExclusiveUnlockRevealEffect(
                visible = showHomeUnlockBurst,
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(21f)
            )

            // --- PAY-TO-UNLOCK EXCLUSIVE BLURRED PREVIEW OVERLAY (SMOOTH UNBLUR ANIMATION) ---
            androidx.compose.animation.AnimatedVisibility(
                visible = isExclusivePaidPost && !isUnlockedExclusive,
                enter = androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(220)),
                exit = androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(480)) +
                    androidx.compose.animation.scaleOut(targetScale = 1.04f, animationSpec = androidx.compose.animation.core.tween(480)),
                modifier = Modifier
                    .fillMaxSize()
                    .zIndex(20f)
            ) {
                ExclusiveLockedOverlay(
                    blurredPreviewUrl = lockedHomePreviewUrl,
                    creatorUsername = video.user.username,
                    creatorAvatarUrl = video.user.avatarUrl,
                    teaserCaption = video.teaserCaption.ifBlank { video.description },
                    priceInr = effectivePostPrice,
                    contentTypeLabel = if (isImage) "Exclusive Post" else "Exclusive Reel",
                    purchaseStatus = purchaseRec?.status,
                    expiresAt = purchaseRec?.expiresAt ?: 0L,
                    onUnlockClick = { showExclusiveUnlockSheet = true },
                    onReportClick = { showExclusiveReportDialog = true },
                    modifier = Modifier.fillMaxSize()
                )
            }

            // --- INSTAGRAM SUBSCRIBER-ONLY PAYWALL OVERLAY (PRESERVED FOR SUBSCRIBER POSTS) ---
            val isSubscriberContent = video.isPremium && !isExclusivePaidPost
            val isAuthor = currentUid.isNotEmpty() && (video.userId == currentUid)
            var hasSubscriberAccess by remember(video.id) {
                mutableStateOf(com.example.model.RepositoryManager.socialRepository.isSubscribedCached(currentUid, video.userId))
            }

            LaunchedEffect(video.id, currentUid) {
                if (isSubscriberContent && !isAuthor && currentUid.isNotEmpty()) {
                    com.example.model.RepositoryManager.socialRepository.isSubscribedToCreator(currentUid, video.userId).collect { isSub ->
                        hasSubscriberAccess = isSub
                    }
                }
            }

            if (isSubscriberContent && !isAuthor && !hasSubscriberAccess) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.85f)),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(24.dp)
                    ) {
                        Surface(
                            shape = CircleShape,
                            color = Color(0xFF9C27B0).copy(alpha = 0.35f),
                            border = androidx.compose.foundation.BorderStroke(2.dp, Color(0xFFE040FB)),
                            modifier = Modifier.size(64.dp)
                        ) {
                            Box(contentAlignment = Alignment.Center) {
                                Icon(
                                    Icons.Default.Lock,
                                    contentDescription = "Subscriber Locked",
                                    tint = Color(0xFFE040FB),
                                    modifier = Modifier.size(32.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "Subscriber Exclusive",
                            color = Color.White,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "This media is exclusive to subscribers of @${video.user.username.ifEmpty { "Creator" }}. Subscribe to unblur and unlock.",
                            color = Color.LightGray,
                            fontSize = 12.sp,
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                        Spacer(modifier = Modifier.height(16.dp))
                        Button(
                            onClick = {
                                com.example.utils.SoundManager.playClickSound()
                                val effectivePrice = video.premiumPrice.takeIf { it > 0 } ?: 19.0
                                val intent = android.content.Intent(context, com.example.ui.SubscriptionActivity::class.java).apply {
                                    putExtra("creatorId", video.userId)
                                    putExtra("creatorName", video.user.username.ifEmpty { "Creator" })
                                    putExtra("amount", String.format(java.util.Locale.US, "%.2f", effectivePrice))
                                    putExtra("purpose", "CREATOR_EXCLUSIVE")
                                }
                                try {
                                    context.startActivity(intent)
                                } catch (_: Exception) {
                                    android.widget.Toast.makeText(context, "Unable to open subscription checkout", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF9C27B0)),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("Subscribe (₹${video.premiumPrice.toInt().takeIf { it > 0 } ?: 19}/mo)", fontWeight = FontWeight.Bold, fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (showExclusiveUnlockSheet) {
            ExclusiveUnlockBottomSheet(
                contentId = video.id,
                contentType = if (isImage) "POST" else "REEL",
                creatorId = video.userId,
                creatorUsername = video.user.username,
                creatorAvatarUrl = video.user.avatarUrl,
                title = video.description.ifBlank { "Exclusive Post" },
                teaserCaption = video.teaserCaption,
                blurredThumbnailUrl = lockedHomePreviewUrl,
                priceInr = effectivePostPrice,
                onDismiss = { showExclusiveUnlockSheet = false },
                onUnlocked = { payload ->
                    if (payload != null) vaultPayload = payload
                    showExclusiveUnlockSheet = false
                    manualPlayRequested = true
                    isManuallyPaused = false
                    retryAttempt++
                }
            )
        }

        if (showExclusiveReportDialog) {
            ExclusiveReportDialog(
                contentId = video.id,
                contentType = if (isImage) "POST" else "REEL",
                creatorId = video.userId,
                creatorUsername = video.user.username,
                onDismiss = { showExclusiveReportDialog = false }
            )
        }

        if (showCollectionPickerDialog) {
            val realCollections by com.example.repository.FlagshipFeaturesRepository
                .listenCollections(currentUid)
                .collectAsStateWithLifecycle(initialValue = emptyList())
            var showCreateInput by remember { mutableStateOf(false) }
            var newColName by remember { mutableStateOf("") }
            var isCreatingCol by remember { mutableStateOf(false) }
            AlertDialog(
                onDismissRequest = { showCollectionPickerDialog = false },
                title = { Text("Save to Collection", fontWeight = FontWeight.Bold, fontSize = 17.sp) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val allOptions = remember(realCollections) {
                            buildList {
                                add("" to "All Posts")
                                realCollections.forEach { add(it.id to it.name) }
                            }
                        }
                        allOptions.forEach { (colId, colName) ->
                            val isSelected = savedCollectionName == colName
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = if (isSelected) Color(0xFF0095F6).copy(alpha = 0.14f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        savedCollectionName = colName
                                        showCollectionPickerDialog = false
                                        showSaveCollectionBanner = true
                                        if (currentUid.isNotEmpty()) {
                                            coroutineScope.launch {
                                                runCatching {
                                                    val db = com.example.model.RepositoryManager.firestore
                                                    db.collection("users")
                                                        .document(currentUid)
                                                        .collection("savedPosts")
                                                        .document(video.id)
                                                        .set(
                                                            mapOf(
                                                                "id" to video.id,
                                                                "postId" to video.id,
                                                                "mediaUrl" to (video.thumbnailUrl?.ifBlank { video.videoUrl } ?: video.videoUrl),
                                                                "caption" to video.description,
                                                                "collectionId" to colId,
                                                                "collectionName" to colName,
                                                                "savedAt" to System.currentTimeMillis()
                                                            ),
                                                            com.google.firebase.firestore.SetOptions.merge()
                                                        )
                                                }
                                            }
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Text(colName, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                                    if (isSelected) {
                                        Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF0095F6), modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                        if (showCreateInput) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier.fillMaxWidth().padding(top = 4.dp)
                            ) {
                                OutlinedTextField(
                                    value = newColName,
                                    onValueChange = { if (it.length <= 40) newColName = it },
                                    placeholder = { Text("Collection name", fontSize = 13.sp) },
                                    singleLine = true,
                                    modifier = Modifier.weight(1f)
                                )
                                Button(
                                    enabled = newColName.isNotBlank() && !isCreatingCol && currentUid.isNotEmpty(),
                                    onClick = {
                                        isCreatingCol = true
                                        val name = newColName.trim()
                                        coroutineScope.launch {
                                            val newId = com.example.repository.FlagshipFeaturesRepository.createCollection(
                                                userId = currentUid,
                                                name = name,
                                                coverUrl = video.thumbnailUrl?.ifBlank { video.videoUrl } ?: video.videoUrl
                                            )
                                            isCreatingCol = false
                                            if (newId.isNotBlank()) {
                                                savedCollectionName = name
                                                newColName = ""
                                                showCreateInput = false
                                                showCollectionPickerDialog = false
                                                showSaveCollectionBanner = true
                                                runCatching {
                                                    com.example.model.RepositoryManager.firestore
                                                        .collection("users").document(currentUid)
                                                        .collection("savedPosts").document(video.id)
                                                        .set(
                                                            mapOf(
                                                                "id" to video.id,
                                                                "postId" to video.id,
                                                                "mediaUrl" to (video.thumbnailUrl?.ifBlank { video.videoUrl } ?: video.videoUrl),
                                                                "caption" to video.description,
                                                                "collectionId" to newId,
                                                                "collectionName" to name,
                                                                "savedAt" to System.currentTimeMillis()
                                                            ),
                                                            com.google.firebase.firestore.SetOptions.merge()
                                                        )
                                                }
                                            }
                                        }
                                    }
                                ) {
                                    Text("Create", fontSize = 12.sp)
                                }
                            }
                        } else {
                            TextButton(
                                onClick = { showCreateInput = true },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Create Collection", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showCollectionPickerDialog = false }) {
                        Text("Done", fontWeight = FontWeight.Bold)
                    }
                }
            )
        }
        
        val homeReducedMotion = com.example.ui.motion.rememberReducedMotionEnabled()
        val actionIconColor = androidx.compose.material3.MaterialTheme.colorScheme.onBackground
        var showPostGiftSheet by remember(video.id) { mutableStateOf(false) }
        var postGiftBurst by remember(video.id) { mutableStateOf<ContentGiftBurstEvent?>(null) }
        var showFeedQuickEmojiBar by remember(video.id) { mutableStateOf(false) }
        var showFeedQuickShareBar by remember(video.id) { mutableStateOf(false) }
        var feedQuickEmojiBurst by remember(video.id) { mutableStateOf<String?>(null) }

        // 1:1 Instagram Post Action Bar: Heart, Comment, Repost, Paper-plane Share, Gift on left; Bookmark on far right
        Box(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.fillMaxWidth()) {
        androidx.compose.foundation.layout.Row(
            modifier = androidx.compose.ui.Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                // 1. Instagram Heart (crisp hollow outline when unliked, spring-pop red heart when liked)
                InstagramFeedLikeButton(
                    isLiked = isRealTimeLiked,
                    likesCount = realTimeLikesCount,
                    showCount = !video.hideLikes && realTimeLikesCount > 0,
                    iconSize = 24.dp,
                    unlikedTint = actionIconColor,
                    reducedMotion = homeReducedMotion,
                    onClick = {
                        lastLocalLikeMs = System.currentTimeMillis()
                        isRealTimeLiked = !isRealTimeLiked
                        if (isRealTimeLiked) realTimeLikesCount++ else realTimeLikesCount = (realTimeLikesCount - 1).coerceAtLeast(0)
                        onLike()
                    },
                    onCountClick = onLikesClick
                )

                // 2. Speech-bubble Comment + Inline Count (hold for Quick Emoji Comment Burst!)
                val commentScale = remember { androidx.compose.animation.core.Animatable(1f) }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .bounceClick(enableHaptics = false)
                        .combinedClickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                showFeedQuickEmojiBar = false
                                showFeedQuickShareBar = false
                                triggerCrispMicroHaptic(context)
                                com.example.utils.SoundManager.playClickSound()
                                if (!homeReducedMotion) {
                                    coroutineScope.launch {
                                        commentScale.snapTo(com.example.ui.motion.SocialMotion.PressScale)
                                        commentScale.animateTo(1.15f, com.example.ui.motion.SocialMotion.floatSpec(com.example.ui.motion.SocialMotion.DurationQuick))
                                        commentScale.animateTo(1f, com.example.ui.motion.SocialMotion.springPop())
                                    }
                                }
                                onCommentClick()
                            },
                            onLongClick = {
                                showFeedQuickShareBar = false
                                triggerCrispMicroHaptic(context)
                                showFeedQuickEmojiBar = !showFeedQuickEmojiBar
                            }
                        )
                ) {
                    Icon(
                        imageVector = InstagramIcons.CommentOutline,
                        contentDescription = "Comment",
                        tint = actionIconColor,
                        modifier = Modifier
                            .size(23.dp)
                            .graphicsLayer {
                                scaleX = commentScale.value
                                scaleY = commentScale.value
                            }
                    )
                    if (video.commentsCount > 0) {
                        Spacer(modifier = Modifier.width(5.dp))
                        AnimatedCounterText(
                            count = video.commentsCount,
                            formatCount = { com.example.utils.NumberFormatUtils.formatCount(it) },
                            color = actionIconColor,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }

                // 3. 1:1 Instagram Repost (DB-driven toggle: create+random emoji+picker OR remove immediately on second tap)
                InstagramRepostButton(
                    isReposted = isRealTimeReposted,
                    repostCount = realTimeRepostsCount,
                    enabled = !isRepostWriteInFlight,
                    inactiveTint = actionIconColor,
                    activeTint = Color(0xFF00E676),
                    iconSize = 24.dp,
                    formatCount = { com.example.utils.NumberFormatUtils.formatCount(it) },
                    onClick = {
                        com.example.utils.SoundManager.playClickSound()
                        if (effectiveHomeViewerUid.isEmpty()) {
                            android.widget.Toast.makeText(context, "Please login first to repost", android.widget.Toast.LENGTH_SHORT).show()
                            return@InstagramRepostButton
                        }
                        if (isExclusivePaidPost && !isUnlockedExclusive) {
                            android.widget.Toast.makeText(context, "Unlock this exclusive content first to repost", android.widget.Toast.LENGTH_SHORT).show()
                            showExclusiveUnlockSheet = true
                            return@InstagramRepostButton
                        }
                        if (!isRepostWriteInFlight) {
                            isRepostWriteInFlight = true
                            coroutineScope.launch {
                                try {
                                    val savedRecord = RepositoryManager.socialRepository.getSavedRepostRecord(video.id, effectiveHomeViewerUid)
                                    val action = com.example.model.RepostFlowHelper.decideRepostTapAction(savedRecord)
                                    if (action == com.example.model.RepostTapAction.REMOVE_ONLY) {
                                        val removed = RepositoryManager.socialRepository.undoRepost(video.id, effectiveHomeViewerUid)
                                        if (removed) {
                                            showPostRepostOverlay = false
                                            isRealTimeReposted = false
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
                                            contentType = if (isImage) "post" else "reel",
                                            note = "",
                                            currentUserId = effectiveHomeViewerUid,
                                            currentUsername = liveUserForHome?.username?.ifBlank { RepositoryManager.currentUsername } ?: RepositoryManager.currentUsername,
                                            currentUserAvatar = liveUserForHome?.avatarUrl ?: RepositoryManager.currentUserAvatar
                                        )
                                        if (saved) {
                                            isRealTimeReposted = true
                                            localRepostNote = ""
                                            realTimeRepostsCount += 1
                                            video.isReposted = true
                                            video.repostsCount = realTimeRepostsCount
                                            video.repostThought = null
                                            showPostRepostOverlay = true
                                            onShowRepostToast?.invoke {
                                                coroutineScope.launch {
                                                    val undone = RepositoryManager.socialRepository.undoRepost(video.id, effectiveHomeViewerUid)
                                                    if (undone) {
                                                        showPostRepostOverlay = false
                                                        isRealTimeReposted = false
                                                        localRepostNote = ""
                                                        realTimeRepostsCount = (realTimeRepostsCount - 1).coerceAtLeast(0)
                                                        video.isReposted = false
                                                        video.repostsCount = realTimeRepostsCount
                                                        video.repostThought = null
                                                    }
                                                }
                                            }
                                        } else {
                                            Toast.makeText(context, "Couldn't repost. Try again.", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                } finally {
                                    isRepostWriteInFlight = false
                                }
                            }
                        }
                    }
                )

                // 4. 1:1 Instagram Paper-Plane Share + Hold Drag Quick Share Bar
                InstagramShareButton(
                    shareCount = video.sharesCount,
                    tint = actionIconColor,
                    iconSize = 22.dp,
                    formatCount = { com.example.utils.NumberFormatUtils.formatCount(it) },
                    onLongClick = {
                        showFeedQuickEmojiBar = false
                        if (effectiveHomeViewerUid.isNotEmpty()) {
                            showFeedQuickShareBar = true
                        } else {
                            onShareClick()
                        }
                    },
                    onClick = {
                        com.example.utils.SoundManager.playClickSound()
                        showFeedQuickEmojiBar = false
                        if (effectiveHomeViewerUid.isNotEmpty()) {
                            showFeedQuickShareBar = !showFeedQuickShareBar
                        } else {
                            onShareClick()
                        }
                    }
                )

                // 5. Direct Creator Gift / Coin Tip Button (activates CreatorGiftBottomSheet!)
                if (effectiveHomeViewerUid.isNotEmpty() && video.userId.isNotBlank() && video.userId != effectiveHomeViewerUid) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .size(28.dp)
                            .clip(CircleShape)
                            .background(
                                Brush.linearGradient(
                                    listOf(Color(0xFFFF2A6D).copy(alpha = 0.85f), Color(0xFFFFB300).copy(alpha = 0.9f))
                                )
                            )
                            .bounceClick(pressedScale = 0.9f)
                            .clickable {
                                triggerCrispMicroHaptic(context)
                                showFeedQuickEmojiBar = false
                                showFeedQuickShareBar = false
                                showPostGiftSheet = true
                            }
                    ) {
                        Icon(
                            imageVector = Icons.Default.CardGiftcard,
                            contentDescription = "Send Gift",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.weight(1f))

            // 6. Bookmark on the far right with GPU Spring Bounce
            InstagramBookmarkButton(
                isBookmarked = isRealTimeSaved,
                inactiveTint = actionIconColor,
                activeTint = actionIconColor,
                iconSize = 24.dp,
                onClick = {
                    com.example.utils.SoundManager.playClickSound()
                    isRealTimeSaved = !isRealTimeSaved
                    onSaveClick()
                    showSaveCollectionBanner = isRealTimeSaved
                }
            )
        }

        // Inline Instagram Quick Emoji Comment Bar (triggered by long-pressing Comment)
        QuickCommentEmojiBar(
            visible = showFeedQuickEmojiBar,
            onEmojiSelected = { emoji ->
                showFeedQuickEmojiBar = false
                if (effectiveHomeViewerUid.isEmpty()) {
                    Toast.makeText(context, "Please login first to comment", Toast.LENGTH_SHORT).show()
                } else {
                    feedQuickEmojiBurst = "${emoji}|${System.nanoTime()}"
                    video.commentsCount += 1
                    coroutineScope.launch {
                        try {
                            RepositoryManager.socialRepository.addComment(
                                videoId = video.id,
                                userId = effectiveHomeViewerUid,
                                content = emoji
                            )
                        } catch (_: Exception) {
                            video.commentsCount = (video.commentsCount - 1).coerceAtLeast(0)
                            Toast.makeText(context, "Couldn't post comment. Try again.", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            },
            onDismiss = { showFeedQuickEmojiBar = false },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
        )

        // Inline Instagram Quick Share Bar (triggered by tapping Share)
        QuickShareBar(
            visible = showFeedQuickShareBar,
            video = video,
            currentUserId = effectiveHomeViewerUid,
            onOpenFullShare = { onShareClick() },
            onDismiss = { showFeedQuickShareBar = false },
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 4.dp)
        )
        }
        if (!feedQuickEmojiBurst.isNullOrBlank()) {
            androidx.compose.ui.window.Popup(alignment = Alignment.Center) {
                FloatingEmojiBurstOverlay(
                    emoji = feedQuickEmojiBurst?.substringBefore('|'),
                    burstId = feedQuickEmojiBurst?.substringAfter('|', "0")?.toLongOrNull() ?: 0L,
                    onFinished = { feedQuickEmojiBurst = null },
                    modifier = Modifier.size(220.dp)
                )
            }
        }
        }

        if (showPostGiftSheet) {
            CreatorGiftBottomSheet(
                creatorId = video.userId,
                creatorUsername = video.user.username.ifBlank { "Creator" },
                contentId = video.id,
                contentType = "POST",
                onDismiss = { showPostGiftSheet = false },
                onGiftSent = { ev -> postGiftBurst = ev }
            )
        }

        postGiftBurst?.let { ev ->
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { postGiftBurst = null },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                AnimatedGiftBurstOverlay(
                    event = ev,
                    onFinished = { postGiftBurst = null },
                    modifier = Modifier.fillMaxSize()
                )
            }
        }

        if (showPostRepostOverlay && isRealTimeReposted) {
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { showPostRepostOverlay = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                RepostNoteOverlay(
                    userId = effectiveHomeViewerUid,
                    userAvatarUrl = liveUserForHome?.avatarUrl ?: RepositoryManager.currentUserAvatar,
                    username = liveUserForHome?.username?.ifBlank { RepositoryManager.currentUsername } ?: RepositoryManager.currentUsername,
                    initialNote = localRepostNote,
                    onDismiss = { showPostRepostOverlay = false },
                    onEmojiPicked = { chosenNote ->
                        localRepostNote = chosenNote
                        video.repostThought = chosenNote
                        coroutineScope.launch {
                            try {
                                RepositoryManager.socialRepository.updateRepostNote(video.id, effectiveHomeViewerUid, chosenNote)
                            } catch (ce: kotlinx.coroutines.CancellationException) {
                                throw ce
                            } catch (_: Exception) {}
                        }
                    },
                    onSaveNote = { updatedNote ->
                        val finalNote = updatedNote.trim()
                        localRepostNote = finalNote
                        video.repostThought = finalNote.ifBlank { null }
                        showPostRepostOverlay = false
                        if (!isRepostWriteInFlight) {
                            isRepostWriteInFlight = true
                            coroutineScope.launch {
                                try {
                                    RepositoryManager.socialRepository.updateRepostNote(video.id, effectiveHomeViewerUid, finalNote)
                                } finally {
                                    isRepostWriteInFlight = false
                                }
                            }
                        }
                    },
                    onDeleteRepost = {
                        if (effectiveHomeViewerUid.isNotEmpty() && !isRepostWriteInFlight) {
                            isRepostWriteInFlight = true
                            coroutineScope.launch {
                                try {
                                    val removed = RepositoryManager.socialRepository.undoRepost(video.id, effectiveHomeViewerUid)
                                    if (removed) {
                                        showPostRepostOverlay = false
                                        isRealTimeReposted = false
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
                            showPostRepostOverlay = false
                        }
                    }
                )
            }
        }
        
        if (realTimeLikesCount > 0) {
            androidx.compose.material3.Text(
                text = "Liked by $realTimeLikesCount ${if (realTimeLikesCount == 1) "person" else "people"}",
                fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold,
                fontSize = 13.sp,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                modifier = androidx.compose.ui.Modifier
                    .clickable { onLikesClick() }
                    .padding(horizontal = 12.dp, vertical = 2.dp)
            )
        }

        if (video.description.isNotEmpty()) {
            var isTranslatingCaption by remember(video.id) { mutableStateOf(false) }
            var translatedCaption by remember(video.id) { mutableStateOf<String?>(null) }
            var showTranslatedCaption by remember(video.id) { mutableStateOf(false) }
            val cachedTranslated = translatedCaption
            val activeCaptionText = if (showTranslatedCaption && !cachedTranslated.isNullOrBlank()) cachedTranslated else video.description

            val words = activeCaptionText.split(" ")
            val captionAnnotated = androidx.compose.ui.text.buildAnnotatedString {
                withStyle(style = androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold)) {
                    append(video.user.username.ifEmpty { "creator" })
                    append("  ")
                }
                words.forEach { word ->
                    if (word.startsWith("@") && word.length > 1) {
                        pushStringAnnotation(tag = "MENTION", annotation = word)
                        withStyle(style = androidx.compose.ui.text.SpanStyle(color = Color(0xFF0095F6), fontWeight = FontWeight.SemiBold)) {
                            append(word)
                        }
                        pop()
                    } else if (word.startsWith("#") && word.length > 1) {
                        pushStringAnnotation(tag = "HASHTAG", annotation = word)
                        withStyle(style = androidx.compose.ui.text.SpanStyle(color = Color(0xFF0095F6), fontWeight = FontWeight.Normal)) {
                            append(word)
                        }
                        pop()
                    } else {
                        append(word)
                    }
                    append(" ")
                }
            }

            androidx.compose.foundation.text.ClickableText(
                text = captionAnnotated,
                style = androidx.compose.ui.text.TextStyle(
                    color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground,
                    fontSize = 13.5.sp,
                    lineHeight = 18.sp
                ),
                modifier = androidx.compose.ui.Modifier.padding(horizontal = 12.dp, vertical = 2.dp),
                onClick = { offset ->
                    captionAnnotated.getStringAnnotations("MENTION", start = offset, end = offset).firstOrNull()?.let { annotation ->
                        val uname = annotation.item.removePrefix("@").trim().lowercase()
                        com.example.utils.SoundManager.playClickSound()
                        coroutineScope.launch {
                            try {
                                val userDoc = com.example.model.RepositoryManager.firestore.collection("users")
                                    .whereEqualTo("username", uname)
                                    .limit(1).get().await().documents.firstOrNull()
                                if (userDoc != null) {
                                    onMentionClick(userDoc.id)
                                } else {
                                    onProfileClick()
                                }
                            } catch (_: Exception) {}
                        }
                        return@ClickableText
                    }
                    captionAnnotated.getStringAnnotations("HASHTAG", start = offset, end = offset).firstOrNull()?.let { annotation ->
                        val rawTag = annotation.item.trim()
                        if (rawTag.isNotEmpty()) {
                            com.example.utils.SoundManager.playClickSound()
                            onHashtagClick(rawTag)
                        }
                        return@ClickableText
                    }
                }
            )

            // 1-Tap Hindi / Regional Language Translation Button
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(horizontal = 12.dp, vertical = 2.dp)
                    .clickable {
                        if (showTranslatedCaption) {
                            showTranslatedCaption = false
                        } else if (translatedCaption != null) {
                            showTranslatedCaption = true
                        } else if (!isTranslatingCaption) {
                            isTranslatingCaption = true
                            coroutineScope.launch {
                                translatedCaption = com.example.model.GeminiService.translateText(video.description, "Hindi")
                                isTranslatingCaption = false
                                showTranslatedCaption = true
                            }
                        }
                    }
            ) {
                Icon(
                    imageVector = Icons.Default.Translate,
                    contentDescription = "Translate",
                    tint = Color(0xFF0095F6),
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = when {
                        isTranslatingCaption -> "Translating to Hindi..."
                        showTranslatedCaption -> "See Original (मूल देखें)"
                        else -> "See Hindi Translation (अ/A)"
                    },
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = Color(0xFF0095F6)
                )
            }
        }

        if (video.commentsCount > 0) {
            androidx.compose.material3.Text(
                text = "View all ${video.commentsCount} comments",
                fontSize = 13.sp,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                modifier = androidx.compose.ui.Modifier
                    .clickable { onCommentClick() }
                    .padding(horizontal = 12.dp, vertical = 3.dp)
            )
        }

        // TikTok-style Quick Comment Inline Bar (comment directly from Home without entering sheet)
        var quickCommentText by androidx.compose.runtime.remember(video.id) { androidx.compose.runtime.mutableStateOf("") }
        var isSendingQuickComment by androidx.compose.runtime.remember(video.id) { androidx.compose.runtime.mutableStateOf(false) }
        val sendQuickComment: (String) -> Unit = { rawText ->
            val cleanText = rawText.trim()
            if (cleanText.isNotBlank() && !isSendingQuickComment) {
                if (currentUid.isBlank()) {
                    android.widget.Toast.makeText(context, "Please login to comment", android.widget.Toast.LENGTH_SHORT).show()
                } else {
                    isSendingQuickComment = true
                    quickCommentText = ""
                    com.example.utils.SoundManager.playClickSound()
                    coroutineScope.launch {
                        try {
                            RepositoryManager.socialRepository.addComment(
                                videoId = video.id,
                                userId = currentUid,
                                content = cleanText
                            )
                            android.widget.Toast.makeText(context, "Comment posted", android.widget.Toast.LENGTH_SHORT).show()
                        } catch (ce: kotlinx.coroutines.CancellationException) {
                            throw ce
                        } catch (e: Exception) {
                            android.util.Log.w("HomeFeedScreen", "Quick comment failed: ${e.message}")
                            quickCommentText = cleanText
                            android.widget.Toast.makeText(context, "Could not post comment right now", android.widget.Toast.LENGTH_SHORT).show()
                        } finally {
                            isSendingQuickComment = false
                        }
                    }
                }
            }
        }
        androidx.compose.foundation.layout.Row(
            modifier = androidx.compose.ui.Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(6.dp)
        ) {
            listOf("❤️", "🔥", "👏", "😂").forEach { quickEmo ->
                androidx.compose.material3.Surface(
                    shape = CircleShape,
                    color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = androidx.compose.ui.Modifier
                        .size(28.dp)
                        .bounceClick(pressedScale = 0.88f)
                        .clickable { sendQuickComment(quickEmo) }
                ) {
                    androidx.compose.foundation.layout.Box(contentAlignment = Alignment.Center) {
                        androidx.compose.material3.Text(text = quickEmo, fontSize = 13.sp)
                    }
                }
            }
            androidx.compose.material3.Surface(
                shape = RoundedCornerShape(18.dp),
                color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.42f),
                modifier = androidx.compose.ui.Modifier
                    .weight(1f)
                    .height(34.dp)
            ) {
                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxSize()
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier.weight(1f),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (quickCommentText.isEmpty()) {
                            androidx.compose.material3.Text(
                                text = "Add a quick comment...",
                                fontSize = 12.5.sp,
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                                maxLines = 1,
                                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                            )
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = quickCommentText,
                            onValueChange = { quickCommentText = it },
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface,
                                fontSize = 12.5.sp
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(Color(0xFF0095F6)),
                            keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(
                                imeAction = androidx.compose.ui.text.input.ImeAction.Send
                            ),
                            keyboardActions = androidx.compose.foundation.text.KeyboardActions(
                                onSend = { sendQuickComment(quickCommentText) }
                            ),
                            modifier = androidx.compose.ui.Modifier.fillMaxWidth()
                        )
                    }
                    if (quickCommentText.isNotBlank()) {
                        androidx.compose.material3.Text(
                            text = "Post",
                            color = Color(0xFF0095F6),
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = androidx.compose.ui.Modifier
                                .clickable { sendQuickComment(quickCommentText) }
                                .padding(start = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HomeMoreOptionsBottomSheet(
    video: com.example.model.Video,
    onDismiss: () -> Unit,
    onShareClick: () -> Unit = {},
    onSaveClick: () -> Unit = {},
    onRepostClick: () -> Unit = {},
    onDeleteSuccess: () -> Unit = {},
    onEditCaptionSuccess: (String) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val currentUserId = com.example.model.RepositoryManager.getCurrentUserId()
    val isOwner = currentUserId.isNotEmpty() && currentUserId == video.userId

    var isSaved by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(video.isSaved) }
    var showReportDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showDeleteDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showBlockDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var showEditCaptionDialog by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    var editedCaption by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(video.description) }

    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = androidx.compose.material3.MaterialTheme.colorScheme.surface,
        dragHandle = { androidx.compose.material3.BottomSheetDefaults.DragHandle() }
    ) {
        androidx.compose.foundation.layout.Column(
            modifier = androidx.compose.ui.Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 32.dp)
        ) {
            // Quick Action Row (Instagram-style icons: Bookmark, Share, Repost, Copy Link)
            androidx.compose.foundation.layout.Row(
                modifier = androidx.compose.ui.Modifier
                    .fillMaxWidth()
                    .padding(vertical = 12.dp),
                horizontalArrangement = androidx.compose.foundation.layout.Arrangement.SpaceEvenly
            ) {
                // Save Quick Action
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    modifier = androidx.compose.ui.Modifier
                        .clickable {
                            isSaved = !isSaved
                            onSaveClick()
                            android.widget.Toast.makeText(
                                context,
                                if (isSaved) "Saved to collection" else "Removed from saved",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                        }
                        .padding(8.dp)
                ) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier
                            .size(50.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        androidx.compose.material3.Icon(
                            imageVector = if (isSaved) InstagramIcons.BookmarkFilled else InstagramIcons.BookmarkOutline,
                            contentDescription = "Save",
                            tint = if (isSaved) androidx.compose.material3.MaterialTheme.colorScheme.primary else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.height(6.dp))
                    androidx.compose.material3.Text(
                        text = if (isSaved) "Saved" else "Save",
                        fontSize = 12.sp,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                    )
                }

                // Share Quick Action
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    modifier = androidx.compose.ui.Modifier
                        .clickable { onShareClick() }
                        .padding(8.dp)
                ) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier
                            .size(50.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        androidx.compose.material3.Icon(
                            InstagramIcons.ShareOutline,
                            contentDescription = "Share",
                            tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.height(6.dp))
                    androidx.compose.material3.Text("Share", fontSize = 12.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
                }

                // Repost Quick Action
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    modifier = androidx.compose.ui.Modifier
                        .clickable { onRepostClick() }
                        .padding(8.dp)
                ) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier
                            .size(50.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        androidx.compose.material3.Icon(
                            InstagramIcons.RepostOutline,
                            contentDescription = "Repost",
                            tint = if (video.isReposted) androidx.compose.ui.graphics.Color(0xFF00E676) else androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.height(6.dp))
                    androidx.compose.material3.Text("Repost", fontSize = 12.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
                }

                // Copy Link Quick Action
                androidx.compose.foundation.layout.Column(
                    horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
                    modifier = androidx.compose.ui.Modifier
                        .clickable {
                            val clipboard = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                            val clip = android.content.ClipData.newPlainText("Post Link", "https://socialindia-2cdf0.web.app/?post=${video.id}")
                            clipboard?.setPrimaryClip(clip)
                            android.widget.Toast.makeText(context, "Link copied to clipboard", android.widget.Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                        .padding(8.dp)
                ) {
                    androidx.compose.foundation.layout.Box(
                        modifier = androidx.compose.ui.Modifier
                            .size(50.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(androidx.compose.material3.MaterialTheme.colorScheme.surfaceVariant),
                        contentAlignment = androidx.compose.ui.Alignment.Center
                    ) {
                        androidx.compose.material3.Icon(
                            androidx.compose.material.icons.Icons.Outlined.Link,
                            contentDescription = "Copy Link",
                            tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.height(6.dp))
                    androidx.compose.material3.Text("Copy link", fontSize = 12.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
                }
            }

            androidx.compose.material3.HorizontalDivider(modifier = androidx.compose.ui.Modifier.padding(vertical = 8.dp))

            // Action list items
            if (isOwner) {
                com.example.studio.VideoStudioAction(video.id)
                // Owner actions: Hide/Unhide likes, Edit caption, Delete
                var localHideLikes by androidx.compose.runtime.remember(video.id, video.hideLikes) {
                    androidx.compose.runtime.mutableStateOf(video.hideLikes)
                }
                val scopeOwner = androidx.compose.runtime.rememberCoroutineScope()
                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .clickable {
                            val nextHide = !localHideLikes
                            localHideLikes = nextHide
                            video.hideLikes = nextHide
                            scopeOwner.launch {
                                com.example.model.RepositoryManager.postRepository.toggleHideLikes(video.id, nextHide)
                            }
                            android.widget.Toast.makeText(
                                context,
                                if (nextHide) "Like count hidden" else "Like count visible",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                            onDismiss()
                        }
                        .padding(14.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = if (localHideLikes) androidx.compose.material.icons.Icons.Outlined.FavoriteBorder else androidx.compose.material.icons.Icons.Outlined.VisibilityOff,
                        contentDescription = "Hide Like Count",
                        tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(16.dp))
                    androidx.compose.material3.Text(
                        text = if (localHideLikes) "Unhide like count" else "Hide like count",
                        fontSize = 15.sp,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                    )
                }

                // Owner actions: Edit caption, Delete
                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .clickable { showEditCaptionDialog = true }
                        .padding(14.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Outlined.Edit,
                        contentDescription = "Edit Caption",
                        tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(16.dp))
                    androidx.compose.material3.Text("Edit caption", fontSize = 15.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
                }

                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .clickable { showDeleteDialog = true }
                        .padding(14.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Outlined.Delete,
                        contentDescription = "Delete Post",
                        tint = androidx.compose.ui.graphics.Color(0xFFE53935)
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(16.dp))
                    androidx.compose.material3.Text("Delete post", fontSize = 15.sp, color = androidx.compose.ui.graphics.Color(0xFFE53935), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                }
            } else {
                // Non-owner actions: Add to Favorites, Not Interested, Hide Post, Block, Report
                val socialListsSheet = rememberSocialLists(currentUserId)
                val isFavoriteCreator = socialListsSheet.favorites.contains(video.userId)
                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .clickable {
                            changeSocialList(
                                context = context,
                                owner = currentUserId,
                                field = "favorites",
                                id = video.userId,
                                add = !isFavoriteCreator
                            )
                            android.widget.Toast.makeText(
                                context,
                                if (!isFavoriteCreator) "Added @${video.user.username} to Favorites" else "Removed from Favorites",
                                android.widget.Toast.LENGTH_SHORT
                            ).show()
                            onDismiss()
                        }
                        .padding(14.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = if (isFavoriteCreator) androidx.compose.material.icons.Icons.Default.Star else androidx.compose.material.icons.Icons.Default.StarBorder,
                        contentDescription = "Favorites",
                        tint = if (isFavoriteCreator) androidx.compose.ui.graphics.Color(0xFFFFB300) else androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(16.dp))
                    androidx.compose.material3.Text(
                        text = if (isFavoriteCreator) "Remove from Favorites" else "Add to Favorites",
                        fontSize = 15.sp,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                    )
                }

                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .clickable {
                            changeSocialList(
                                context = context,
                                owner = currentUserId,
                                field = "hidden",
                                id = video.id,
                                add = true
                            )
                            android.widget.Toast.makeText(context, "Post hidden from feed", android.widget.Toast.LENGTH_SHORT).show()
                            onDismiss()
                        }
                        .padding(14.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(
                        imageVector = androidx.compose.material.icons.Icons.Outlined.VisibilityOff,
                        contentDescription = "Not Interested",
                        tint = androidx.compose.material3.MaterialTheme.colorScheme.onSurface
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(16.dp))
                    androidx.compose.material3.Text("Not interested / Hide", fontSize = 15.sp, color = androidx.compose.material3.MaterialTheme.colorScheme.onSurface)
                }

                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .clickable { showBlockDialog = true }
                        .padding(14.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Outlined.Block,
                        contentDescription = "Block User",
                        tint = androidx.compose.ui.graphics.Color(0xFFE53935)
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(16.dp))
                    androidx.compose.material3.Text("Block @${video.user.username}", fontSize = 15.sp, color = androidx.compose.ui.graphics.Color(0xFFE53935))
                }

                androidx.compose.foundation.layout.Row(
                    modifier = androidx.compose.ui.Modifier
                        .fillMaxWidth()
                        .clickable { showReportDialog = true }
                        .padding(14.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically
                ) {
                    androidx.compose.material3.Icon(
                        androidx.compose.material.icons.Icons.Default.Report,
                        contentDescription = "Report",
                        tint = androidx.compose.ui.graphics.Color(0xFFE53935)
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(16.dp))
                    androidx.compose.material3.Text("Report post", fontSize = 15.sp, color = androidx.compose.ui.graphics.Color(0xFFE53935), fontWeight = androidx.compose.ui.text.font.FontWeight.Medium)
                }
            }
        }
    }

    // Edit Caption Dialog
    if (showEditCaptionDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showEditCaptionDialog = false },
            title = { androidx.compose.material3.Text("Edit Caption") },
            text = {
                androidx.compose.material3.OutlinedTextField(
                    value = editedCaption,
                    onValueChange = { editedCaption = it },
                    label = { androidx.compose.material3.Text("Caption") },
                    modifier = androidx.compose.ui.Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                androidx.compose.material3.Button(onClick = {
                    onEditCaptionSuccess(editedCaption)
                    com.example.model.RepositoryManager.firestore.collection("posts")
                        .document(video.id)
                        .update(mapOf("caption" to editedCaption, "description" to editedCaption))
                        .addOnSuccessListener {
                            android.widget.Toast.makeText(context, "Caption updated", android.widget.Toast.LENGTH_SHORT).show()
                            showEditCaptionDialog = false
                            onDismiss()
                        }
                        .addOnFailureListener {
                            android.widget.Toast.makeText(context, "Caption updated locally", android.widget.Toast.LENGTH_SHORT).show()
                            showEditCaptionDialog = false
                            onDismiss()
                        }
                }) {
                    androidx.compose.material3.Text("Save")
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showEditCaptionDialog = false }) {
                    androidx.compose.material3.Text("Cancel")
                }
            }
        )
    }

    // Delete Confirmation Dialog
    if (showDeleteDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { androidx.compose.material3.Text("Delete Post?") },
            text = { androidx.compose.material3.Text("Are you sure you want to delete this post? This action cannot be undone.") },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        com.example.model.RepositoryManager.firestore.collection("posts")
                            .document(video.id)
                            .delete()
                            .addOnSuccessListener {
                                android.widget.Toast.makeText(context, "Post deleted", android.widget.Toast.LENGTH_SHORT).show()
                                showDeleteDialog = false
                                onDeleteSuccess()
                            }
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = androidx.compose.ui.graphics.Color(0xFFE53935))
                ) {
                    androidx.compose.material3.Text("Delete", color = androidx.compose.ui.graphics.Color.White)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showDeleteDialog = false }) {
                    androidx.compose.material3.Text("Cancel")
                }
            }
        )
    }

    // Block User Confirmation Dialog
    if (showBlockDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showBlockDialog = false },
            title = { androidx.compose.material3.Text("Block @${video.user.username}?") },
            text = { androidx.compose.material3.Text("They won't be able to find your profile, posts or story on Social India.") },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = {
                        if (currentUserId.isNotEmpty() && video.userId.isNotEmpty()) {
                            com.example.model.RepositoryManager.firestore.collection("users")
                                .document(currentUserId)
                                .collection("blockedUsers")
                                .document(video.userId)
                                .set(mapOf("blockedAt" to com.google.firebase.Timestamp.now()))
                        }
                        android.widget.Toast.makeText(context, "@${video.user.username} has been blocked", android.widget.Toast.LENGTH_SHORT).show()
                        showBlockDialog = false
                        onDismiss()
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = androidx.compose.ui.graphics.Color(0xFFE53935))
                ) {
                    androidx.compose.material3.Text("Block", color = androidx.compose.ui.graphics.Color.White)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showBlockDialog = false }) {
                    androidx.compose.material3.Text("Cancel")
                }
            }
        )
    }

    // Report Post Dialog
    if (showReportDialog) {
        var selectedReason by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("Inappropriate Content") }
        val reportReasons = listOf("Spam", "Inappropriate Content", "Harassment or Bullying", "False Information", "Hate Speech")

        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showReportDialog = false },
            title = { androidx.compose.material3.Text("Report Post") },
            text = {
                androidx.compose.foundation.layout.Column {
                    androidx.compose.material3.Text(
                        "Why are you reporting this post?",
                        fontSize = 14.sp,
                        color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.height(8.dp))
                    reportReasons.forEach { reason ->
                        androidx.compose.foundation.layout.Row(
                            verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            modifier = androidx.compose.ui.Modifier
                                .fillMaxWidth()
                                .clickable { selectedReason = reason }
                                .padding(vertical = 4.dp)
                        ) {
                            androidx.compose.material3.RadioButton(
                                selected = selectedReason == reason,
                                onClick = { selectedReason = reason }
                            )
                            androidx.compose.foundation.layout.Spacer(modifier = androidx.compose.ui.Modifier.width(8.dp))
                            androidx.compose.material3.Text(reason, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                androidx.compose.material3.Button(
                    onClick = { 
                        if (currentUserId.isNotEmpty()) {
                            val nowMillis = System.currentTimeMillis()
                            val report = hashMapOf(
                                "postId" to video.id,
                                "targetId" to video.id,
                                "targetType" to "POST",
                                "ownerId" to video.userId,
                                "ownerUsername" to video.user.username,
                                "reporterId" to currentUserId,
                                "reason" to selectedReason,
                                "caption" to video.description,
                                "contentPreview" to video.description,
                                "mediaUrl" to video.videoUrl,
                                "timestamp" to nowMillis,
                                "status" to "PENDING"
                            )
                            com.example.model.RepositoryManager.firestore.collection("reports").add(report)
                        }
                        android.widget.Toast.makeText(context, "Report submitted. Thank you for keeping Social India safe.", android.widget.Toast.LENGTH_LONG).show()
                        showReportDialog = false
                        onDismiss()
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = androidx.compose.ui.graphics.Color(0xFFE53935))
                ) {
                    androidx.compose.material3.Text("Submit Report", color = androidx.compose.ui.graphics.Color.White)
                }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { showReportDialog = false }) {
                    androidx.compose.material3.Text("Cancel")
                }
            }
        )
    }
}

/**
 * Lightweight, GPU-accelerated Instagram-style Like button for LazyColumn feed cards.
 * Uses only graphicsLayer transforms (zero idle Canvas work) and crisp hollow/filled states.
 */
@Composable
private fun InstagramFeedLikeButton(
    isLiked: Boolean,
    likesCount: Int,
    showCount: Boolean,
    iconSize: androidx.compose.ui.unit.Dp = 24.dp,
    unlikedTint: Color,
    reducedMotion: Boolean,
    onClick: () -> Unit,
    onCountClick: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val scope = rememberCoroutineScope()
    val scaleAnim = remember { Animatable(1f) }
    var previousLiked by remember { mutableStateOf(isLiked) }

    LaunchedEffect(isLiked) {
        if (isLiked != previousLiked) {
            previousLiked = isLiked
            if (!reducedMotion) {
                if (isLiked) {
                    scaleAnim.snapTo(0.75f)
                    scaleAnim.animateTo(
                        targetValue = 1.28f,
                        animationSpec = tween(durationMillis = 110, easing = FastOutSlowInEasing)
                    )
                    scaleAnim.animateTo(
                        targetValue = 1.0f,
                        animationSpec = spring(
                            dampingRatio = Spring.DampingRatioMediumBouncy,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                } else {
                    scaleAnim.snapTo(0.84f)
                    scaleAnim.animateTo(
                        targetValue = 1.0f,
                        animationSpec = spring(
                            dampingRatio = 0.7f,
                            stiffness = Spring.StiffnessMedium
                        )
                    )
                }
            } else {
                scaleAnim.snapTo(1f)
            }
        }
    }

    val heartTint = if (isLiked) Color(0xFFFF3040) else unlikedTint
    val likeShimmerOffset by com.example.ui.motion.rememberSharedShimmerOffset(active = isLiked && !reducedMotion)

    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = if (isLiked) InstagramIcons.HeartFilled else InstagramIcons.HeartOutline,
            contentDescription = if (isLiked) "Unlike" else "Like",
            tint = heartTint,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = scaleAnim.value
                    scaleY = scaleAnim.value
                    if (isLiked && !reducedMotion) {
                        compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen
                    }
                }
                .then(
                    if (isLiked && !reducedMotion) {
                        Modifier.drawWithContent {
                            drawContent()
                            val startX = size.width * likeShimmerOffset
                            val brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xFFFFE4EC).copy(alpha = 0.72f),
                                    Color.White.copy(alpha = 0.88f),
                                    Color.Transparent
                                ),
                                start = Offset(startX - size.width * 0.45f, 0f),
                                end = Offset(startX + size.width * 0.45f, size.height)
                            )
                            drawRect(brush = brush, blendMode = androidx.compose.ui.graphics.BlendMode.SrcAtop)
                        }
                    } else Modifier
                )
                .clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null
                ) {
                    com.example.utils.SoundManager.playClickSound()
                    if (!reducedMotion && !isLiked) {
                        scope.launch {
                            scaleAnim.snapTo(0.75f)
                            scaleAnim.animateTo(1.30f, tween(95))
                            scaleAnim.animateTo(1f, spring(dampingRatio = 0.50f, stiffness = Spring.StiffnessMedium))
                        }
                    }
                    onClick()
                }
        )
        if (showCount) {
            Spacer(modifier = Modifier.width(6.dp))
            Box(
                modifier = Modifier.clickable(
                    interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                    indication = null,
                    onClick = onCountClick
                )
            ) {
                AnimatedCounterText(
                    count = likesCount,
                    formatCount = { com.example.utils.NumberFormatUtils.formatCount(it) },
                    color = unlikedTint,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

@Composable
fun NewYear2027CreatorBonusDialog(
    onUploadNow: () -> Unit,
    onReferNow: () -> Unit = {},
    onDismiss: () -> Unit
) {
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color.White,
            border = androidx.compose.foundation.BorderStroke(
                1.5.dp,
                Brush.horizontalGradient(listOf(Color(0xFFEE1D52), Color(0xFFFF9933), Color(0xFF6366F1)))
            ),
            shadowElevation = 18.dp,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("new_year_2027_bonus_dialog")
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = Color(0xFFFFF1F5),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFEE1D52).copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "✨ 2027 NEW YEAR OFFER",
                            color = Color(0xFFDC2626),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("close_2027_bonus_popup_icon")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Close 2027 Bonus Popup",
                            tint = Color(0xFF334155)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(Color(0xFFEE1D52), Color(0xFFFF9933), Color(0xFF6366F1)))),
                    contentAlignment = Alignment.Center
                ) {
                    Text("🎉", fontSize = 30.sp)
                }

                Spacer(modifier = Modifier.height(12.dp))

                Text(
                    text = "1,00,000+ (1 Lakh) Users ko 1 January ko Bonus!",
                    color = Color(0xFF0F172A),
                    fontSize = 18.sp,
                    fontWeight = FontWeight.ExtraBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    lineHeight = 23.sp
                )

                Spacer(modifier = Modifier.height(8.dp))

                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFFF8FAFC),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFE2E8F0)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "2027 aane wala hai! Aap jitna zyada videos & reels upload karenge, utna hi zyada aapko creator earning aur 1 January New Year Bonus ka fayda milega.",
                        color = Color(0xFF334155),
                        fontSize = 13.sp,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(12.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Button(
                    onClick = onUploadNow,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52))
                ) {
                    Text(
                        text = "🎬 Upload Video & Earn 2027 Bonus",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.5.sp
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedButton(
                        onClick = onReferNow,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Refer & Earn", fontWeight = FontWeight.Bold, fontSize = 12.5.sp, color = Color(0xFF0F172A))
                    }
                    TextButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("close_2027_bonus_popup_button")
                    ) {
                        Text("Close", fontWeight = FontWeight.Bold, fontSize = 13.sp, color = Color(0xFF64748B))
                    }
                }
            }
        }
    }
}
