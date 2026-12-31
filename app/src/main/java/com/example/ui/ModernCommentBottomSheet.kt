package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import android.content.Context
import android.content.Intent
import android.os.Build
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.*
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalWindowInfo
import com.example.ui.components.SocialSheetPalette
import com.example.ui.components.StoryAvatar
import com.example.ui.components.rememberSocialSheetPalette
import com.example.utils.bounceClick
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.ClickableText
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.unit.Velocity
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.decode.GifDecoder
import coil.decode.ImageDecoderDecoder
import coil.request.ImageRequest
import com.example.model.Comment
import com.example.model.GifItem
import com.example.model.RepositoryManager
import com.example.model.User
import com.example.model.Video
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.Date

/**
 * Modern Instagram-Style Comment Bottom Sheet UI
 * Features:
 * - Real profile photo, username, verified badge, creator badge, compact relative timestamp
 * - Rich formatted text with clickable @mentions and #hashtags
 * - Pinned comment indicator and (edited) badge
 * - Real GIF rendering and GIF picker integration
 * - Like with animated heart and real-time like count
 * - Nested replies with collapse/expand thread view
 * - Instagram-style live @mention autocomplete suggestions while typing
 * - Mention notifications dispatched automatically
 * - Interactive Emoji Picker tray and quick-reaction bar
 * - Real-time typing indicators with animated bouncing dots
 * - Real-time comment count updates and Firestore synchronization
 * - Full options suite: Copy, Reply, Pin/Unpin, Edit, Delete, Share, Report
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModernCommentBottomSheet(
    video: Video,
    onDismiss: () -> Unit,
    currentUserId: String,
    onProfileClick: (String) -> Unit,
    onHashtagClick: ((String) -> Unit)? = null
) {
    val palette = rememberSocialSheetPalette()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = false)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = palette.sheetContainer,
        scrimColor = Color.Black.copy(alpha = 0.55f),
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
        contentWindowInsets = { WindowInsets(0) },
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 6.dp)
                    .width(33.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(palette.grabber)
            )
        }
    ) {
        ModernCommentSheetContent(
            video = video,
            onDismiss = onDismiss,
            currentUserId = currentUserId,
            onProfileClick = onProfileClick,
            onHashtagClick = onHashtagClick,
            palette = palette,
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .navigationBarsPadding()
                .imePadding()
        )
    }
}

/**
 * In-screen draggable Reel comments sheet with 3 detents (~62% peek, ~92% expanded, flick down close)
 * so the shrunk 219x291dp playing Reel preview card & 27dp mute button remain interactive above it.
 */
@Composable
fun InlineReelCommentSheet(
    video: Video,
    onDismiss: () -> Unit,
    currentUserId: String,
    onProfileClick: (String) -> Unit,
    onHashtagClick: ((String) -> Unit)? = null,
    onHeightFractionChange: (Float) -> Unit = {},
    modifier: Modifier = Modifier
) {
    val palette = rememberSocialSheetPalette()
    val density = LocalDensity.current
    val screenHeightPx = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
    val scope = rememberCoroutineScope()

    var targetFraction by remember(video.id) { mutableFloatStateOf(0.62f) }
    val heightFraction = remember(video.id) { Animatable(0f) }

    LaunchedEffect(video.id) {
        heightFraction.animateTo(
            targetValue = 0.62f,
            animationSpec = spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
        )
    }

    LaunchedEffect(heightFraction.value) {
        onHeightFractionChange(heightFraction.value)
    }

    fun closeWithSpring() {
        scope.launch {
            heightFraction.animateTo(
                targetValue = 0f,
                animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium)
            )
            onDismiss()
        }
    }

    BackHandler(enabled = true) {
        closeWithSpring()
    }

    val dragState = rememberDraggableState { deltaY ->
        val deltaFrac = -deltaY / screenHeightPx
        val next = (heightFraction.value + deltaFrac).coerceIn(0f, 0.94f)
        scope.launch { heightFraction.snapTo(next) }
    }

    fun settleSheetAfterDrag(velocityPxPerSec: Float) {
        val frac = heightFraction.value
        when {
            velocityPxPerSec > 850f || frac < 0.42f -> closeWithSpring()
            velocityPxPerSec < -700f || frac > 0.76f -> {
                targetFraction = 0.92f
                scope.launch {
                    heightFraction.animateTo(
                        0.92f,
                        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                    )
                }
            }
            else -> {
                targetFraction = 0.62f
                scope.launch {
                    heightFraction.animateTo(
                        0.62f,
                        spring(dampingRatio = 0.85f, stiffness = Spring.StiffnessMediumLow)
                    )
                }
            }
        }
    }

    // Allows dragging/pulling down from ANYWHERE inside the comments list when at top
    val sheetNestedScroll = remember(screenHeightPx) {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy < 0f && heightFraction.value < 0.91f) {
                    val deltaFrac = -dy / screenHeightPx
                    val next = (heightFraction.value + deltaFrac).coerceIn(0f, 0.92f)
                    scope.launch { heightFraction.snapTo(next) }
                    return Offset(0f, dy)
                }
                return Offset.Zero
            }

            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                val dy = available.y
                if (dy > 0f && source == NestedScrollSource.UserInput) {
                    val deltaFrac = -dy / screenHeightPx
                    val next = (heightFraction.value + deltaFrac).coerceIn(0f, 0.92f)
                    scope.launch { heightFraction.snapTo(next) }
                    return Offset(0f, dy)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (heightFraction.value < 0.58f && available.y > 400f) {
                    closeWithSpring()
                    return available
                }
                if (heightFraction.value > 0.65f && heightFraction.value < 0.91f) {
                    settleSheetAfterDrag(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }

    Box(
        modifier = modifier.fillMaxSize(),
        contentAlignment = Alignment.BottomCenter
    ) {
        val currentFrac = heightFraction.value.coerceIn(0f, 0.95f)
        if (currentFrac > 0.01f) {
            Surface(
                color = palette.sheetContainer,
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                shadowElevation = 16.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight(currentFrac)
                    .nestedScroll(sheetNestedScroll)
                    .draggable(
                        state = dragState,
                        orientation = Orientation.Vertical,
                        onDragStopped = { velocityPxPerSec -> settleSheetAfterDrag(velocityPxPerSec) }
                    )
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { /* consume sheet background taps */ }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .navigationBarsPadding()
                        .imePadding()
                ) {
                    // Draggable handle zone (33x3dp #8A8B8F grabber, 8dp from top)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp, bottom = 8.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .width(33.dp)
                                .height(3.dp)
                                .clip(RoundedCornerShape(1.5.dp))
                                .background(palette.grabber)
                        )
                    }

                    ModernCommentSheetContent(
                        video = video,
                        onDismiss = { closeWithSpring() },
                        currentUserId = currentUserId,
                        onProfileClick = onProfileClick,
                        onHashtagClick = onHashtagClick,
                        palette = palette,
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f)
                    )
                }
            }
        }
    }
}

@Composable
private fun ModernCommentSheetContent(
    video: Video,
    onDismiss: () -> Unit,
    currentUserId: String,
    onProfileClick: (String) -> Unit,
    onHashtagClick: ((String) -> Unit)?,
    palette: SocialSheetPalette,
    modifier: Modifier = Modifier
) {
    key(video.id, currentUserId) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    val focusRequester = remember { FocusRequester() }
    val scope = rememberCoroutineScope()
    val videoId = video.id

    var isLoadingInitialComments by remember(videoId) { mutableStateOf(true) }
    val commentsList by remember(videoId, currentUserId) { RepositoryManager.socialRepository.getComments(videoId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    LaunchedEffect(commentsList, videoId) {
        if (commentsList.isNotEmpty()) {
            isLoadingInitialComments = false
        } else {
            delay(350)
            isLoadingInitialComments = false
        }
    }
    val typingUsers by remember(videoId, currentUserId) { RepositoryManager.socialRepository.getCommentTypingUsers(videoId, currentUserId) }.collectAsStateWithLifecycle(initialValue = emptyList())
    val privacyControls by remember(currentUserId) {
        if (currentUserId.isNotEmpty() && currentUserId != "anonymous_user") {
            com.example.repository.FlagshipFeaturesRepository.listenPrivacyControls(currentUserId)
        } else {
            kotlinx.coroutines.flow.flowOf(com.example.model.PrivacyControlsData())
        }
    }.collectAsStateWithLifecycle(initialValue = com.example.model.PrivacyControlsData())

    var draft by androidx.compose.runtime.saveable.rememberSaveable(videoId, currentUserId,
        stateSaver = androidx.compose.ui.text.input.TextFieldValue.Saver) {
        mutableStateOf(androidx.compose.ui.text.input.TextFieldValue())
    }
    val commentText = draft.text
    var replyingToComment by remember { mutableStateOf<Comment?>(null) }
    var selectedGifUrl by remember { mutableStateOf<String?>(null) }
    var selectedSticker by remember { mutableStateOf<com.example.model.StickerItem?>(null) }
    var showGifPicker by remember { mutableStateOf(false) }
    var showEmojiPicker by remember { mutableStateOf(false) }
    var showCreatePollDialog by remember { mutableStateOf(false) }
    var showCommentTipSheet by remember { mutableStateOf(false) }
    var commentTipBurst by remember { mutableStateOf<ContentGiftBurstEvent?>(null) }
    var postTippers by remember(videoId) { mutableStateOf<List<CommentTipEntry>>(emptyList()) }
    var activePollQuestion by remember(videoId) { mutableStateOf("") }
    var activePollOpt0 by remember(videoId) { mutableStateOf("") }
    var activePollOpt1 by remember(videoId) { mutableStateOf("") }
    var activePollVotes0 by remember(videoId) { mutableStateOf<List<String>>(emptyList()) }
    var activePollVotes1 by remember(videoId) { mutableStateOf<List<String>>(emptyList()) }
    var activePollEndsAt by remember(videoId) { mutableStateOf(0L) }

    DisposableEffect(videoId) {
        val reg = try {
            RepositoryManager.firestore.collection("posts").document(videoId)
                .collection("comment_polls").document("active")
                .addSnapshotListener { snap, _ ->
                    if (snap != null && snap.exists()) {
                        activePollQuestion = snap.getString("question") ?: ""
                        activePollOpt0 = snap.getString("opt0") ?: "Yes"
                        activePollOpt1 = snap.getString("opt1") ?: "No"
                        activePollVotes0 = (snap.get("votes0") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                        activePollVotes1 = (snap.get("votes1") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                        activePollEndsAt = com.example.utils.coerceTimestampMillis(snap.get("endsAt")) ?: 0L
                    } else {
                        activePollQuestion = ""
                    }
                }
        } catch (_: Exception) { null }
        val giftsReg = try {
            if (videoId.isBlank()) null else {
                RepositoryManager.firestore.collection("gifts")
                    .whereEqualTo("contentId", videoId)
                    .limit(40)
                    .addSnapshotListener { snap, err ->
                        if (err != null) {
                            android.util.Log.w("ModernCommentSheet", "gifts listener error: ${err.message}")
                            return@addSnapshotListener
                        }
                        if (snap == null) return@addSnapshotListener
                        val loaded = snap.documents.mapNotNull { d ->
                            val coins = (d.get("coins") as? Number)?.toInt() ?: 0
                            if (coins <= 0) return@mapNotNull null
                            CommentTipEntry(
                                id = d.id,
                                senderId = d.getString("senderId").orEmpty(),
                                senderName = d.getString("senderUsername")?.ifBlank { "Supporter" } ?: "Supporter",
                                senderAvatar = d.getString("senderAvatar").orEmpty(),
                                emoji = d.getString("emoji")?.ifBlank { "🎁" } ?: "🎁",
                                giftName = d.getString("giftName")?.ifBlank { "Gift" } ?: "Gift",
                                coins = coins,
                                timestamp = com.example.utils.coerceTimestampMillis(d.get("timestamp")) ?: 0L
                            )
                        }
                        val loadedKeys = loaded.map { "${it.senderId}_${it.coins}_${it.giftName}" }.toSet()
                        val pendingLocal = postTippers.filter {
                            it.id.startsWith("local_") &&
                                !loadedKeys.contains("${it.senderId}_${it.coins}_${it.giftName}") &&
                                System.currentTimeMillis() - it.timestamp < 30_000L
                        }
                        postTippers = (loaded + pendingLocal)
                            .sortedWith(compareByDescending<CommentTipEntry> { it.coins }.thenByDescending { it.timestamp })
                    }
            }
        } catch (_: Exception) { null }
        onDispose {
            reg?.remove()
            giftsReg?.remove()
        }
    }

    val commentVoiceRecorder = remember { com.example.utils.VoiceRecorderHelper(context) }
    val isRecordingAudioComment by commentVoiceRecorder.isRecording.collectAsStateWithLifecycle()
    val audioRecSeconds by commentVoiceRecorder.recordingDurationSeconds.collectAsStateWithLifecycle()
    val audioAmplitude by commentVoiceRecorder.amplitude.collectAsStateWithLifecycle()
    var isUploadingAudioComment by remember { mutableStateOf(false) }
    DisposableEffect(Unit) {
        onDispose { commentVoiceRecorder.release() }
    }
    val audioCommentPermLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            commentVoiceRecorder.startRecording()
        } else {
            Toast.makeText(context, "Microphone permission needed for Audio Comments", Toast.LENGTH_SHORT).show()
        }
    }

    // User profile state for current user
    var currentUsername by remember { mutableStateOf("User") }
    var currentUserAvatar by remember { mutableStateOf("") }

    LaunchedEffect(currentUserId) {
        if (currentUserId.isNotEmpty()) {
            try {
                val doc = FirebaseFirestore.getInstance().collection("users").document(currentUserId).get().await()
                currentUsername = doc.getString("username") ?: "User"
                currentUserAvatar = doc.getString("avatar_url") ?: doc.getString("profilePicUrl") ?: ""
            } catch (e: Exception) {
                e.printStackTrace()
            }
        }
    }

    // Sort order: "Top" or "Newest"
    var sortOrder by remember { mutableStateOf("Top") }

    var selectedMentions = remember { mutableStateListOf<com.example.model.Mention>() }

    // Live @mention query extraction
    val currentMentionQuery = remember(commentText) {
        val lastWord = commentText.substringAfterLast(" ", commentText)
        if (lastWord.startsWith("@") && !lastWord.contains("\n")) {
            lastWord.removePrefix("@")
        } else {
            null
        }
    }

    var mentionSuggestions by remember { mutableStateOf<List<User>>(emptyList()) }
    LaunchedEffect(currentMentionQuery) {
        if (currentMentionQuery != null) {
            delay(250L)
            RepositoryManager.socialRepository.searchUsersForMention(currentMentionQuery).collect { users ->
                mentionSuggestions = users
            }
        } else {
            mentionSuggestions = emptyList()
        }
    }

    // Typing debounce job
    var typingJob by remember { mutableStateOf<Job?>(null) }

    fun onTextChange(value: androidx.compose.ui.text.input.TextFieldValue) {
        val newText = value.text
        val changed = newText != draft.text
        draft = value
        if (!changed) return
        typingJob?.cancel()
        typingJob = scope.launch {
            if (newText.isNotBlank()) {
                RepositoryManager.socialRepository.setCommentTypingStatus(videoId, currentUserId, currentUsername, true)
                delay(3000)
                RepositoryManager.socialRepository.setCommentTypingStatus(videoId, currentUserId, currentUsername, false)
            } else {
                RepositoryManager.socialRepository.setCommentTypingStatus(videoId, currentUserId, currentUsername, false)
            }
        }
    }

    // Action dialogs
    var selectedCommentForOptions by remember { mutableStateOf<Comment?>(null) }
    var commentToEdit by remember { mutableStateOf<Comment?>(null) }
    var commentToDelete by remember { mutableStateOf<Comment?>(null) }
    var commentToReport by remember { mutableStateOf<Comment?>(null) }

    val visibleComments = remember(commentsList, privacyControls.customBlockedWords, currentUserId) {
        val blocked = privacyControls.customBlockedWords.map { it.trim().lowercase() }.filter { it.isNotBlank() }
        if (blocked.isEmpty()) commentsList
        else commentsList.filter { c ->
            c.userId == currentUserId || blocked.none { word -> c.text.contains(word, ignoreCase = true) }
        }
    }

    // Top-level comments and grouped nested replies
    val topLevelComments = remember(visibleComments, sortOrder) {
        val filtered = visibleComments.filter { it.parentCommentId.isNullOrEmpty() }
        if (sortOrder == "Top") {
            filtered.sortedWith(
                compareByDescending<Comment> { it.isPinned }
                    .thenByDescending { it.likedBy.size }
                    .thenByDescending { it.timestamp?.time ?: 0L }
            )
        } else {
            filtered.sortedWith(
                compareByDescending<Comment> { it.isPinned }
                    .thenByDescending { it.timestamp?.time ?: 0L }
            )
        }
    }

    val repliesMap = remember(visibleComments) {
        visibleComments.filter { !it.parentCommentId.isNullOrEmpty() }
            .groupBy { it.parentCommentId.orEmpty() }
    }

    val totalCommentCount = remember(visibleComments) { visibleComments.size }

    // Quick emoji bar list (exact 8 emojis from Screenshot 4)
    val quickEmojis = listOf("❤️", "🙌", "🔥", "👏", "😢", "😍", "😮", "😂")

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(palette.sheetContainer)
    ) {
        // Clean Instagram-style centered Comments header with minimal icon actions
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Text(
                text = "Comments",
                color = palette.primaryText,
                fontSize = 15.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.align(Alignment.Center)
            )
            Row(
                modifier = Modifier.align(Alignment.CenterEnd),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Poll,
                    contentDescription = "Add Poll",
                    tint = palette.secondaryText,
                    modifier = Modifier
                        .size(18.dp)
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { showCreatePollDialog = true }
                )
                Icon(
                    imageVector = if (sortOrder == "Top") Icons.Default.TrendingUp else Icons.Default.Schedule,
                    contentDescription = "Sort ($sortOrder)",
                    tint = palette.secondaryText,
                    modifier = Modifier
                        .size(18.dp)
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            sortOrder = if (sortOrder == "Top") "Newest" else "Top"
                        }
                )
            }
        }

        val commentTopic = remember(video.id, video.description) {
            val tag = Regex("#([A-Za-z0-9_]+)").find(video.description)?.groupValues?.getOrNull(1)
            val fallback = video.description.trim().split(Regex("\\s+")).take(3).joinToString(" ").take(28)
            tag?.takeIf { it.isNotBlank() } ?: fallback
        }
        if (commentTopic.isNotBlank()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        onDismiss()
                        GlobalState.pendingDeepLinkRoute.value = "search"
                    }
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Search,
                    contentDescription = "Search topic",
                    tint = Color(0xFF0095F6),
                    modifier = Modifier.size(15.dp)
                )
                Text(
                    text = "Search · $commentTopic",
                    color = Color(0xFF0095F6),
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        com.example.studio.CommentThanks(video, currentUserId)
            // --- REAL-TIME TYPING INDICATOR BANNER ---
            var lastTypingUser by remember { mutableStateOf("") }
            val currentTyping = typingUsers.firstOrNull()
            if (!currentTyping.isNullOrBlank()) {
                lastTypingUser = currentTyping
            }
            AnimatedVisibility(
                visible = typingUsers.isNotEmpty(),
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color(0xFF1E1E22))
                        .padding(horizontal = 16.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    BouncingDotsIndicator()
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "${currentTyping ?: lastTypingUser.ifBlank { "Someone" }} is typing...",
                        color = Color(0xFF3897F0),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }

            // --- COMMENTS LIST OR EMPTY STATE ---
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                if (isLoadingInitialComments && topLevelComments.isEmpty()) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        items(6, key = { "comment_skel_$it" }, contentType = { "comment_skeleton" }) { idx ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.Top
                            ) {
                                com.example.ui.effects.RainbowDustPlaceholder(
                                    modifier = Modifier.size(38.dp),
                                    shape = CircleShape,
                                    speckCount = 52,
                                    seedOffset = idx * 80
                                )
                                Spacer(modifier = Modifier.width(18.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    com.example.ui.effects.RainbowDustPlaceholder(
                                        modifier = Modifier
                                            .width(110.dp)
                                            .height(12.dp),
                                        shape = RoundedCornerShape(4.dp),
                                        speckCount = 40,
                                        seedOffset = idx * 80 + 20
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    com.example.ui.effects.RainbowDustPlaceholder(
                                        modifier = Modifier
                                            .fillMaxWidth(0.82f)
                                            .height(14.dp),
                                        shape = RoundedCornerShape(4.dp),
                                        speckCount = 64,
                                        seedOffset = idx * 80 + 50
                                    )
                                }
                            }
                        }
                    }
                } else if (topLevelComments.isEmpty() && activePollOpt0.isBlank()) {
                    // Show Top Tippers / Send Tip strip even when there are 0 comments
                    Column(
                        modifier = Modifier.fillMaxSize()
                    ) {
                        if (postTippers.isNotEmpty() || (video.userId.isNotBlank() && video.userId != currentUserId)) {
                            Box(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                CommentTippersStrip(
                                    tippers = postTippers,
                                    canTip = video.userId.isNotBlank() && video.userId != currentUserId,
                                    onTipClick = { showCommentTipSheet = true },
                                    onProfileClick = onProfileClick
                                )
                            }
                        }
                        Column(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                                .padding(horizontal = 32.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(palette.fieldSurface),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChatBubbleOutline,
                                contentDescription = null,
                                tint = palette.secondaryText,
                                modifier = Modifier.size(34.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(14.dp))
                        Text(
                            text = "No comments yet",
                            color = palette.primaryText,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Bold
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = "Start the conversation.",
                            color = palette.secondaryText,
                            fontSize = 13.5.sp,
                            textAlign = TextAlign.Center
                        )
                        }
                    }
                } else {
                    val savedCommentScroll = remember(videoId) { GlobalState.getScroll("comments_$videoId") }
                    val listState = rememberLazyListState(
                        initialFirstVisibleItemIndex = savedCommentScroll.first,
                        initialFirstVisibleItemScrollOffset = savedCommentScroll.second
                    )
                    DisposableEffect(listState, videoId) {
                        onDispose {
                            GlobalState.saveScroll(
                                "comments_$videoId",
                                listState.firstVisibleItemIndex,
                                listState.firstVisibleItemScrollOffset
                            )
                        }
                    }
                    var visibleCommentsCount by remember(videoId, sortOrder) { mutableIntStateOf(10) }
                    val pagedTopLevelComments = remember(topLevelComments, visibleCommentsCount) {
                        topLevelComments.take(visibleCommentsCount)
                    }
                    val shouldLoadMoreComments by remember {
                        derivedStateOf {
                            val total = listState.layoutInfo.totalItemsCount
                            val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                            total > 0 && lastVisible >= total - 3
                        }
                    }
                    LaunchedEffect(shouldLoadMoreComments, topLevelComments.size) {
                        if (shouldLoadMoreComments && visibleCommentsCount < topLevelComments.size) {
                            visibleCommentsCount = (visibleCommentsCount + 10).coerceAtMost(topLevelComments.size)
                        }
                    }
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(16.dp)
                    ) {
                        if (postTippers.isNotEmpty() || (video.userId.isNotBlank() && video.userId != currentUserId)) {
                            item(key = "comment_tippers_strip") {
                                CommentTippersStrip(
                                    tippers = postTippers,
                                    canTip = video.userId.isNotBlank() && video.userId != currentUserId,
                                    onTipClick = { showCommentTipSheet = true },
                                    onProfileClick = onProfileClick
                                )
                            }
                        }
                        if (activePollOpt0.isNotBlank() && activePollOpt1.isNotBlank()) {
                            item(key = "comment_active_poll") {
                                val totalVotes = (activePollVotes0.size + activePollVotes1.size).coerceAtLeast(0)
                                val p0 = if (totalVotes > 0) activePollVotes0.size.toFloat() / totalVotes else 0f
                                val p1 = if (totalVotes > 0) activePollVotes1.size.toFloat() / totalVotes else 0f
                                val myVote = when {
                                    activePollVotes0.contains(currentUserId) -> 0
                                    activePollVotes1.contains(currentUserId) -> 1
                                    else -> -1
                                }
                                fun castVote(choice: Int) {
                                    if (currentUserId.isBlank()) return
                                    val pollRef = RepositoryManager.firestore.collection("posts").document(videoId)
                                        .collection("comment_polls").document("active")
                                    scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                                        try {
                                            RepositoryManager.firestore.runTransaction { tx ->
                                                val snap = tx.get(pollRef)
                                                val v0 = (snap.get("votes0") as? List<*>)?.filterIsInstance<String>()?.toMutableSet() ?: mutableSetOf()
                                                val v1 = (snap.get("votes1") as? List<*>)?.filterIsInstance<String>()?.toMutableSet() ?: mutableSetOf()
                                                v0.remove(currentUserId)
                                                v1.remove(currentUserId)
                                                if (choice == 0) v0.add(currentUserId) else if (choice == 1) v1.add(currentUserId)
                                                tx.update(pollRef, mapOf("votes0" to v0.toList(), "votes1" to v1.toList()))
                                            }.await()
                                        } catch (_: Exception) {}
                                    }
                                }
                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    if (activePollQuestion.isNotBlank()) {
                                        Text(activePollQuestion, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.5.sp)
                                    }
                                    listOf(Triple(0, activePollOpt0, p0), Triple(1, activePollOpt1, p1)).forEach { (idx, label, frac) ->
                                        val isChosen = myVote == idx
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(42.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF23252A))
                                                .clickable { castVote(idx) }
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxHeight()
                                                    .fillMaxWidth(if (totalVotes > 0) frac.coerceAtLeast(0.06f) else 0f)
                                                    .background(if (isChosen) Color.White else Color.White.copy(alpha = 0.85f))
                                            )
                                            Row(
                                                modifier = Modifier
                                                    .fillMaxSize()
                                                    .padding(horizontal = 14.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.SpaceBetween
                                            ) {
                                                Text(
                                                    text = label,
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 13.5.sp,
                                                    color = if (totalVotes > 0 && frac >= 0.35f) Color.Black else Color.White
                                                )
                                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                                    if (isChosen && currentUserAvatar.isNotBlank()) {
                                                        AsyncImage(
                                                            model = currentUserAvatar,
                                                            contentDescription = null,
                                                            modifier = Modifier.size(18.dp).clip(CircleShape),
                                                            contentScale = ContentScale.Crop
                                                        )
                                                    }
                                                    if (totalVotes > 0) {
                                                        Text(
                                                            text = "${(frac * 100).toInt()}%",
                                                            fontWeight = FontWeight.Bold,
                                                            fontSize = 13.sp,
                                                            color = if (frac >= 0.92f) Color.Black else Color.White
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                    }
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "$totalVotes responses",
                                            fontSize = 12.sp,
                                            color = Color.White.copy(alpha = 0.55f)
                                        )
                                        if (myVote != -1) {
                                            Text(
                                                text = "Remove vote",
                                                fontSize = 12.sp,
                                                fontWeight = FontWeight.SemiBold,
                                                color = Color.White.copy(alpha = 0.85f),
                                                modifier = Modifier.clickable { castVote(-1) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        itemsIndexed(
                            items = pagedTopLevelComments,
                            key = { idx, comment -> comment.id.ifBlank { "idx_${idx}_${comment.userId}_${comment.timestamp?.time ?: 0L}_${comment.text.hashCode()}" } },
                            contentType = { _, _ -> "comment_row" }
                        ) { _, comment ->
                            ModernCommentItem(
                                comment = comment,
                                currentUserId = currentUserId,
                                videoCreatorId = video.userId,
                                videoCreatorAvatar = video.user.avatarUrl,
                                videoId = videoId,
                                replies = repliesMap[comment.id] ?: emptyList(),
                                palette = palette,
                                modifier = Modifier.animateItem(),
                                onReplyClick = { targetComment ->
                                    replyingToComment = targetComment
                                    focusRequester.requestFocus()
                                },
                                onProfileClick = onProfileClick,
                                onHashtagClick = { hashtag ->
                                    if (onHashtagClick != null) {
                                        onHashtagClick(hashtag)
                                    } else {
                                        Toast.makeText(context, "Exploring #$hashtag", Toast.LENGTH_SHORT).show()
                                    }
                                },
                                onOptionsClick = { targetComment ->
                                    selectedCommentForOptions = targetComment
                                }
                            )
                        }
                    }
                }
            }

            // --- LIVE @MENTION SUGGESTIONS OVERLAY ---
            AnimatedVisibility(
                visible = mentionSuggestions.isNotEmpty(),
                enter = slideInVertically(animationSpec = com.example.ui.motion.SocialMotion.springSheet()) { it } + fadeIn(),
                exit = slideOutVertically { it } + fadeOut()
            ) {
                Surface(
                    color = Color(0xFF1E1E24),
                    tonalElevation = 6.dp,
                    shadowElevation = 8.dp,
                    shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(vertical = 8.dp)) {
                        Text(
                            text = "Mentions",
                            color = Color.White.copy(alpha = 0.5f),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp)
                        )
                        LazyRow(
                            contentPadding = PaddingValues(horizontal = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(mentionSuggestions.distinctBy { it.id }, key = { it.id }) { user ->
                                Surface(
                                    color = Color.White.copy(alpha = 0.08f),
                                    shape = RoundedCornerShape(20.dp),
                                    modifier = Modifier.clickable {
                                        val (newText, _) = com.example.utils.MentionHelper.replaceMention(commentText, commentText.length, user.username)
                                        onTextChange(androidx.compose.ui.text.input.TextFieldValue(newText, androidx.compose.ui.text.TextRange(newText.length)))
                                        if (!selectedMentions.any { it.uid == user.id }) {
                                            selectedMentions.add(com.example.model.Mention(uid = user.id, username = user.username))
                                        }
                                        mentionSuggestions = emptyList()
                                    }
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    ) {
                                        StoryAvatar(
                                            userId = user.id,
                                            size = 24.dp,
                                            avatarUrl = user.avatarUrl,
                                            username = user.username,
                                            displayName = user.displayName,
                                            enableStoryTap = false
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "@${user.username}",
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.SemiBold
                                        )
                                        if (user.isVerified) {
                                            Spacer(modifier = Modifier.width(3.dp))
                                            Icon(
                                                imageVector = Icons.Default.CheckCircle,
                                                contentDescription = "Verified",
                                                tint = Color(0xFF0095F6),
                                                modifier = Modifier.size(13.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // --- STICKY BOTTOM BAR (1px top hairline + 8 emoji quick row + 38dp avatar + 40dp pill field) ---
            val hairlinePxDp = with(LocalDensity.current) { (1f / density).dp }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(palette.sheetContainer)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(hairlinePxDp)
                        .background(palette.hairline)
                )

                // Replying To banner
                AnimatedVisibility(
                    visible = replyingToComment != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.fieldSurface)
                            .padding(horizontal = 14.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Reply,
                                contentDescription = null,
                                tint = Color(0xFF0095F6),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Replying to @${replyingToComment?.username}",
                                color = palette.primaryText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(
                            onClick = { replyingToComment = null },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Cancel reply",
                                tint = palette.secondaryText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // Selected GIF Preview banner
                AnimatedVisibility(
                    visible = selectedGifUrl != null,
                    enter = expandVertically() + fadeIn(),
                    exit = shrinkVertically() + fadeOut()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(palette.fieldSurface)
                            .padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black)
                            ) {
                                AsyncImage(
                                    model = selectedGifUrl,
                                    contentDescription = "Attached GIF",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                            }
                            Spacer(modifier = Modifier.width(10.dp))
                            Text(
                                text = "GIF Attached",
                                color = palette.primaryText,
                                fontSize = 13.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }
                        IconButton(
                            onClick = { selectedGifUrl = null; selectedSticker = null },
                            modifier = Modifier.size(24.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.Close,
                                contentDescription = "Remove GIF",
                                tint = palette.secondaryText,
                                modifier = Modifier.size(16.dp)
                            )
                        }
                    }
                }

                // 8-Emoji Quick Row (30dp evenly spaced, pops 1 -> 1.3 -> 1 on tap)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    for (emoji in quickEmojis) {
                        val emoPop = remember(emoji) { Animatable(1f) }
                        Box(
                            modifier = Modifier
                                .size(30.dp)
                                .graphicsLayer {
                                    scaleX = emoPop.value
                                    scaleY = emoPop.value
                                }
                                .bounceClick(pressedScale = 0.92f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    onTextChange(insertReaction(draft, emoji))
                                    scope.launch {
                                        emoPop.animateTo(1.3f, tween(90))
                                        emoPop.animateTo(1.0f, spring(dampingRatio = 0.5f, stiffness = 500f))
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(text = emoji, fontSize = 22.sp)
                        }
                    }
                }

                val canSend = commentText.isNotBlank() || selectedGifUrl != null || selectedSticker != null
                val command = remember(commentText.trim(), selectedGifUrl, selectedSticker, replyingToComment?.id, selectedMentions.toList()) {
                    java.util.UUID.randomUUID().toString()
                }
                var failedCommand by remember { mutableStateOf<String?>(null) }
                var pendingPostingText by remember(videoId) { mutableStateOf<String?>(null) }
                val submitComment: () -> Unit = {
                    if (canSend && pendingPostingText == null) {
                        failedCommand = null
                        val content = commentText.trim()
                        val gif = selectedGifUrl
                        val sticker = selectedSticker
                        val replyParent = replyingToComment
                        val mentionsToSend = selectedMentions.toList()
                        pendingPostingText = content.ifBlank { if (gif != null) "GIF" else "Sticker" }
                        showEmojiPicker = false
                        typingJob?.cancel()
                        focusManager.clearFocus()

                        scope.launch {
                            try {
                                RepositoryManager.socialRepository.setCommentTypingStatus(videoId, currentUserId, currentUsername, false)
                                RepositoryManager.socialRepository.addComment(
                                    videoId = videoId,
                                    userId = currentUserId,
                                    content = content,
                                    gifUrl = gif,
                                    parentCommentId = replyParent?.let { if (!it.parentCommentId.isNullOrEmpty()) it.parentCommentId else it.id },
                                    parentUsername = replyParent?.username,
                                    mentions = mentionsToSend,
                                    stickerId = sticker?.stickerId,
                                    packId = sticker?.packId,
                                    driveFileId = sticker?.driveFileId,
                                    thumbnailDriveFileId = sticker?.thumbnailDriveFileId,
                                    isAnimated = sticker?.isAnimated ?: false,
                                    operationId = command
                                )
                                if (draft.text.trim() == content && selectedGifUrl == gif &&
                                    selectedSticker == sticker && replyingToComment == replyParent &&
                                    selectedMentions.toList() == mentionsToSend) {
                                    draft = androidx.compose.ui.text.input.TextFieldValue()
                                    selectedGifUrl = null
                                    selectedSticker = null
                                    replyingToComment = null
                                    selectedMentions.clear()
                                }
                            } catch (cancel: kotlinx.coroutines.CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                failedCommand = command
                            } finally {
                                pendingPostingText = null
                            }
                        }
                    }
                }
                if (failedCommand == command) {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(androidx.compose.ui.res.stringResource(com.example.R.string.post_error),
                            Modifier.weight(1f), color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = submitComment) {
                            Text(androidx.compose.ui.res.stringResource(com.example.R.string.retry_comment))
                        }
                    }
                }
                if (pendingPostingText != null) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(12.dp),
                            strokeWidth = 1.5.dp,
                            color = Color(0xFF0095F6)
                        )
                        Text(
                            text = "Posting… ${pendingPostingText.orEmpty().take(36)}",
                            color = palette.secondaryText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // Own 38dp StoryAvatar + 40dp Pill Field + GIF / Post button
                val targetCreatorLabel = video.user.username.ifBlank { "creator" }
                val placeholderText = if (replyingToComment != null) {
                    "Reply to @${replyingToComment?.username}…"
                } else {
                    "Add a comment for $targetCreatorLabel…"
                }
                val borderColor = if (palette.isDark) Color(0xFF4A4B50) else Color(0xFFD0D2D7)

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, bottom = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    StoryAvatar(
                        userId = currentUserId,
                        size = 38.dp,
                        avatarUrl = currentUserAvatar,
                        username = currentUsername,
                        enableStoryTap = false
                    )

                    Spacer(modifier = Modifier.width(10.dp))

                    Row(
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 40.dp)
                            .clip(RoundedCornerShape(20.dp))
                            .border(1.dp, borderColor, RoundedCornerShape(20.dp))
                            .background(Color.Transparent)
                            .padding(start = 14.dp, end = 10.dp, top = 6.dp, bottom = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier.weight(1f),
                            contentAlignment = Alignment.CenterStart
                        ) {
                            if (commentText.isEmpty()) {
                                Text(
                                    text = placeholderText,
                                    color = palette.secondaryText,
                                    fontSize = 16.sp,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            BasicTextField(
                                value = draft,
                                onValueChange = { onTextChange(it) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .focusRequester(focusRequester),
                                textStyle = androidx.compose.ui.text.TextStyle(
                                    color = palette.primaryText,
                                    fontSize = 16.sp
                                ),
                                cursorBrush = SolidColor(Color(0xFF0095F6)),
                                maxLines = 4,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                                keyboardActions = KeyboardActions(onSend = { submitComment() })
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        if (canSend) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier
                                    .size(width = 52.dp, height = 48.dp)
                                    .clip(androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
                                    .background(if (pendingPostingText == null) Color(0xFF4D5FFF) else palette.secondaryText)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { submitComment() }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.ArrowUpward,
                                    contentDescription = "Send comment",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        } else {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                if (video.userId.isNotBlank() && video.userId != currentUserId) {
                                    Box(
                                        modifier = Modifier
                                            .height(24.dp)
                                            .clip(RoundedCornerShape(12.dp))
                                            .background(Color(0xFFFFD700).copy(alpha = 0.18f))
                                            .border(1.dp, Color(0xFFFFB300), RoundedCornerShape(12.dp))
                                            .bounceClick(pressedScale = 0.92f)
                                            .clickable(
                                                interactionSource = remember { MutableInteractionSource() },
                                                indication = null
                                            ) { showCommentTipSheet = true }
                                            .padding(horizontal = 8.dp),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            text = "🎁 Tip",
                                            color = if (palette.isDark) Color(0xFFFFE55C) else Color(0xFFB45309),
                                            fontSize = 10.sp,
                                            fontWeight = FontWeight.ExtraBold,
                                            maxLines = 1
                                        )
                                    }
                                }
                                Box(
                                    modifier = Modifier
                                        .size(24.dp)
                                        .clip(RoundedCornerShape(6.dp))
                                        .border(1.5.dp, palette.primaryText, RoundedCornerShape(6.dp))
                                        .bounceClick(pressedScale = 0.92f)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { showGifPicker = true },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = "GIF",
                                        color = palette.primaryText,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // --- FULL EMOJI PICKER TRAY ---
            AnimatedVisibility(
                visible = showEmojiPicker,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                InstagramEmojiPicker(
                    onEmojiSelected = { emoji ->
                        onTextChange(insertReaction(draft, emoji))
                    },
                    onClose = { showEmojiPicker = false }
                )
            }
        }

    // --- GIF & STICKER PICKER BOTTOM SHEET ---
    if (showCreatePollDialog) {
        var pollQuestionInput by remember { mutableStateOf("") }
        var pollOpt0Input by remember { mutableStateOf("Yes") }
        var pollOpt1Input by remember { mutableStateOf("No") }
        AlertDialog(
            onDismissRequest = { showCreatePollDialog = false },
            title = { Text("Create Comment Poll 📊", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = pollQuestionInput,
                        onValueChange = { pollQuestionInput = it },
                        placeholder = { Text("Ask a question (optional)...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pollOpt0Input,
                        onValueChange = { pollOpt0Input = it },
                        label = { Text("Option 1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = pollOpt1Input,
                        onValueChange = { pollOpt1Input = it },
                        label = { Text("Option 2") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val o0 = pollOpt0Input.trim().ifBlank { "Yes" }
                        val o1 = pollOpt1Input.trim().ifBlank { "No" }
                        val q = pollQuestionInput.trim()
                        showCreatePollDialog = false
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            try {
                                RepositoryManager.firestore.collection("posts").document(videoId)
                                    .collection("comment_polls").document("active")
                                    .set(
                                        mapOf(
                                            "question" to q,
                                            "opt0" to o0,
                                            "opt1" to o1,
                                            "votes0" to emptyList<String>(),
                                            "votes1" to emptyList<String>(),
                                            "creatorUid" to currentUserId,
                                            "createdAt" to System.currentTimeMillis(),
                                            "endsAt" to (System.currentTimeMillis() + 2L * 86_400_000L)
                                        )
                                    ).await()
                            } catch (_: Exception) {}
                        }
                    }
                ) {
                    Text("Post Poll", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePollDialog = false }) { Text("Cancel") }
            }
        )
    }

    if (showCommentTipSheet) {
        CreatorGiftBottomSheet(
            creatorId = video.userId,
            creatorUsername = video.user.username.ifBlank { "Creator" },
            contentId = videoId,
            contentType = if (video.isMediaAnImage) "POST" else "REEL",
            onDismiss = { showCommentTipSheet = false },
            onGiftSent = { ev ->
                commentTipBurst = ev
                val optimistic = CommentTipEntry(
                    id = "local_${ev.id}",
                    senderId = currentUserId,
                    senderName = ev.senderName.ifBlank { "You" },
                    senderAvatar = currentUserAvatar,
                    emoji = ev.emoji.ifBlank { "🎁" },
                    giftName = ev.giftName.ifBlank { "Gift" },
                    coins = ev.coins,
                    timestamp = ev.id
                )
                postTippers = (listOf(optimistic) + postTippers)
                    .distinctBy { it.id }
                    .sortedWith(compareByDescending<CommentTipEntry> { it.coins }.thenByDescending { it.timestamp })
            }
        )
    }

    commentTipBurst?.let { ev ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { commentTipBurst = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            AnimatedGiftBurstOverlay(
                event = ev,
                onFinished = { commentTipBurst = null },
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (showGifPicker) {
        GifPickerBottomSheet(
            onDismissRequest = { showGifPicker = false },
            onGifSelected = { gifItem: GifItem ->
                selectedGifUrl = gifItem.fullUrl
                selectedSticker = null
                showGifPicker = false
            },
            onStickerSelected = { sticker: com.example.model.StickerItem ->
                selectedGifUrl = sticker.mediaUrl.ifEmpty { sticker.thumbnailUrl }
                selectedSticker = sticker
                showGifPicker = false
                RepositoryManager.stickerRepository.recordStickerUsage(currentUserId, sticker)
            },
            onEmojiSelected = { emoji ->
                onTextChange(insertReaction(draft, emoji))
                showGifPicker = false
            }
        )
    }

    // --- COMMENT OPTIONS DIALOG ---
    selectedCommentForOptions?.let { targetComment ->
        CommentOptionsBottomSheet(
            comment = targetComment,
            currentUserId = currentUserId,
            videoCreatorId = video.userId,
            onDismiss = { selectedCommentForOptions = null },
            onReply = {
                replyingToComment = targetComment
                selectedCommentForOptions = null
                focusRequester.requestFocus()
            },
            onCopy = {
                runCatching { clipboardManager.setText(AnnotatedString(targetComment.text)) }
                Toast.makeText(context, "Comment copied to clipboard", Toast.LENGTH_SHORT).show()
                selectedCommentForOptions = null
            },
            onPinToggle = {
                scope.launch {
                    RepositoryManager.socialRepository.togglePinComment(videoId, targetComment.id, targetComment.isPinned)
                }
                selectedCommentForOptions = null
            },
            onEdit = {
                commentToEdit = targetComment
                selectedCommentForOptions = null
            },
            onDelete = {
                commentToDelete = targetComment
                selectedCommentForOptions = null
            },
            onShare = {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "\"${targetComment.text}\" - @${targetComment.username}")
                }
                try {
                    context.startActivity(Intent.createChooser(shareIntent, "Share Comment"))
                } catch (_: Exception) {
                    Toast.makeText(context, "Unable to share comment", Toast.LENGTH_SHORT).show()
                }
                selectedCommentForOptions = null
            },
            onReport = {
                commentToReport = targetComment
                selectedCommentForOptions = null
            }
        )
    }

    // --- EDIT COMMENT DIALOG ---
    commentToEdit?.let { targetComment ->
        var editText by remember { mutableStateOf(targetComment.text) }
        AlertDialog(
            onDismissRequest = { commentToEdit = null },
            containerColor = Color(0xFF24242A),
            title = { Text("Edit Comment", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editText,
                    onValueChange = { editText = it },
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF0095F6),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                        cursorColor = Color(0xFF0095F6)
                    ),
                    maxLines = 4
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val newContent = editText.trim()
                        if (newContent.isNotBlank()) {
                            scope.launch {
                                RepositoryManager.socialRepository.editComment(videoId, targetComment.id, newContent)
                            }
                        }
                        commentToEdit = null
                    }
                ) {
                    Text("Save", color = Color(0xFF0095F6), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { commentToEdit = null }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.6f))
                }
            }
        )
    }

    // --- DELETE COMMENT CONFIRMATION DIALOG ---
    commentToDelete?.let { targetComment ->
        AlertDialog(
            onDismissRequest = { commentToDelete = null },
            containerColor = Color(0xFF24242A),
            title = { Text("Delete Comment?", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    text = "Are you sure you want to delete this comment? All replies will also be removed.",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            RepositoryManager.socialRepository.deleteComment(videoId, targetComment.id)
                        }
                        commentToDelete = null
                    }
                ) {
                    Text("Delete", color = Color(0xFFFF3B30), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { commentToDelete = null }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.6f))
                }
            }
        )
    }

    // --- REPORT COMMENT DIALOG ---
    commentToReport?.let { targetComment ->
        var selectedReason by remember { mutableStateOf("Spam") }
        val reasons = listOf("Spam", "Hate speech or symbols", "Bullying or harassment", "False information", "Scam or fraud")

        AlertDialog(
            onDismissRequest = { commentToReport = null },
            containerColor = Color(0xFF24242A),
            title = { Text("Report Comment", color = Color.White, fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Why are you reporting this comment?", color = Color.White.copy(alpha = 0.6f), fontSize = 13.sp)
                    for (reason in reasons) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(8.dp))
                                .clickable { selectedReason = reason }
                                .padding(vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(
                                selected = selectedReason == reason,
                                onClick = { selectedReason = reason },
                                colors = RadioButtonDefaults.colors(
                                    selectedColor = Color(0xFF0095F6),
                                    unselectedColor = Color.White.copy(alpha = 0.5f)
                                )
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(reason, color = Color.White, fontSize = 14.sp)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            try {
                                val reportId = java.util.UUID.randomUUID().toString()
                                FirebaseFirestore.getInstance().collection("reports").document(reportId).set(
                                    mapOf(
                                        "id" to reportId,
                                        "type" to "comment",
                                        "targetCommentId" to targetComment.id,
                                        "targetCommentText" to targetComment.text,
                                        "reportedUserId" to targetComment.userId,
                                        "reporterUserId" to currentUserId,
                                        "reason" to selectedReason,
                                        "timestamp" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                                    )
                                )
                            } catch (e: Exception) {}
                        }
                        Toast.makeText(context, "Thank you. Your report has been submitted.", Toast.LENGTH_SHORT).show()
                        commentToReport = null
                    }
                ) {
                    Text("Submit", color = Color(0xFFFF3B30), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { commentToReport = null }) {
                    Text("Cancel", color = Color.White.copy(alpha = 0.6f))
                }
            }
        )
    }
    }
}

private val AuthorLabelGradientBrush = Brush.linearGradient(
    colors = listOf(Color(0xFFFF4D8D), Color(0xFFA855F7))
)

/**
 * Flowing multi-color animated "Author" pill displayed whenever the video creator
 * posts a top-level comment or nested reply.
 */
@Composable
fun AnimatedAuthorBadge(fontSizeSp: Float = 11.5f) {
    val transition = rememberInfiniteTransition(label = "author_badge_rainbow")
    val shift by transition.animateFloat(
        initialValue = 0f,
        targetValue = 320f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2600, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "author_badge_shift"
    )
    val animatedBrush = Brush.linearGradient(
        colors = listOf(
            Color(0xFFFF2D55),
            Color(0xFFFF9500),
            Color(0xFFFACC15),
            Color(0xFF10B981),
            Color(0xFF0A84FF),
            Color(0xFF8B5CF6),
            Color(0xFFFF2D55)
        ),
        start = androidx.compose.ui.geometry.Offset(shift - 160f, 0f),
        end = androidx.compose.ui.geometry.Offset(shift + 160f, 40f),
        tileMode = androidx.compose.ui.graphics.TileMode.Mirror
    )
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(999.dp))
            .background(animatedBrush)
            .padding(horizontal = 7.dp, vertical = 2.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = "Author",
            fontSize = fontSizeSp.sp,
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            letterSpacing = 0.2.sp
        )
    }
}

/**
 * Top-level comment row with support for nested replies, collapse/expand,
 * verified badge, creator Author label, Liked-by-author indicator, @mentions, #hashtags, and like animations.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModernCommentItem(
    comment: Comment,
    currentUserId: String,
    videoCreatorId: String,
    videoCreatorAvatar: String = "",
    videoId: String,
    replies: List<Comment>,
    palette: SocialSheetPalette = rememberSocialSheetPalette(),
    modifier: Modifier = Modifier,
    onReplyClick: (Comment) -> Unit,
    onProfileClick: (String) -> Unit,
    onHashtagClick: (String) -> Unit,
    onOptionsClick: (Comment) -> Unit
) {
    val scope = rememberCoroutineScope()
    val hasLiked = comment.likedBy.contains(currentUserId)
    var isRepliesExpanded by remember { mutableStateOf(false) }
    val heartScale = remember { Animatable(1f) }

    var optimisticLiked by remember(comment.id, hasLiked) { mutableStateOf(hasLiked) }
    var optimisticDelta by remember(comment.id, hasLiked, comment.likedBy.size) { mutableIntStateOf(0) }
    val effectiveLikedCount = (comment.likedBy.size + optimisticDelta).coerceAtLeast(0)
    val isLikedByCreator = videoCreatorId.isNotBlank() &&
        comment.userId != videoCreatorId &&
        comment.likedBy.contains(videoCreatorId)

    Column(modifier = modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = {},
                    onLongClick = { onOptionsClick(comment) }
                ),
            verticalAlignment = Alignment.Top
        ) {
            // 38dp StoryAvatar (12dp side padding + 38dp avatar + 18dp gap = 68dp text start)
            StoryAvatar(
                userId = comment.userId,
                size = 38.dp,
                avatarUrl = comment.avatarUrl,
                username = comment.username,
                displayName = comment.username,
                onOpenProfile = { onProfileClick(comment.userId) }
            )

            Spacer(modifier = Modifier.width(18.dp))

            Column(modifier = Modifier.weight(1f)) {
                // Line 1: Username 16sp bold, 18dp verified badge, age 14sp grey, optional "Author", optional Liked by author avatar+heart, far-right pin icon
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = comment.username,
                        color = palette.primaryText,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 175.dp)
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onProfileClick(comment.userId) }
                    )

                    if (comment.isVerified) {
                        Spacer(modifier = Modifier.width(4.dp))
                        VerificationBadge(
                            isVerified = true,
                            badgeUrl = comment.verificationBadgeUrl.ifBlank { null },
                            modifier = Modifier.size(18.dp),
                            showDialogOnClick = true
                        )
                    }

                    Spacer(modifier = Modifier.width(6.dp))

                    Text(
                        text = formatInstagramTime(comment.timestamp),
                        color = palette.secondaryText,
                        fontSize = 14.sp
                    )

                    if (comment.userId == videoCreatorId) {
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "•",
                            color = palette.secondaryText,
                            fontSize = 13.sp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        AnimatedAuthorBadge(fontSizeSp = 11.5f)
                    }

                    if (isLikedByCreator) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Box(modifier = Modifier.size(28.dp)) {
                            StoryAvatar(
                                userId = videoCreatorId,
                                size = 26.dp,
                                avatarUrl = videoCreatorAvatar.ifBlank { null },
                                enableStoryTap = false,
                                forceNoRing = true,
                                modifier = Modifier.align(Alignment.CenterStart)
                            )
                            Box(
                                modifier = Modifier
                                    .align(Alignment.BottomEnd)
                                    .size(13.dp)
                                    .clip(CircleShape)
                                    .background(palette.sheetContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Favorite,
                                    contentDescription = "Liked by author",
                                    tint = Color(0xFFFF2D55),
                                    modifier = Modifier.size(10.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    if (comment.isPinned) {
                        Icon(
                            imageVector = Icons.Outlined.PushPin,
                            contentDescription = "Pinned",
                            tint = palette.secondaryText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(3.dp))

                // Line 2: Comment text 17sp + GIF attachment
                var translatedCommentText by remember(comment.id) { mutableStateOf<String?>(null) }
                var showTranslatedComment by remember(comment.id) { mutableStateOf(false) }
                var isTranslatingComment by remember(comment.id) { mutableStateOf(false) }

                if (comment.text.isNotEmpty()) {
                    val cachedTranslated = translatedCommentText
                    val displayedCommentText = if (showTranslatedComment && !cachedTranslated.isNullOrBlank()) {
                        cachedTranslated
                    } else {
                        comment.text
                    }
                    FormattedCommentText(
                        text = displayedCommentText,
                        color = palette.primaryText,
                        fontSize = 17.sp,
                        onMentionClick = { mentionUsername ->
                            scope.launch {
                                try {
                                    val query = FirebaseFirestore.getInstance().collection("users")
                                        .whereEqualTo("username", mentionUsername)
                                        .limit(1)
                                        .get()
                                        .await()
                                    val doc = query.documents.firstOrNull()
                                    if (doc != null) {
                                        onProfileClick(doc.id)
                                    }
                                } catch (_: Exception) {}
                            }
                        },
                        onHashtagClick = onHashtagClick
                    )
                }

                if (!comment.gifUrl.isNullOrEmpty()) {
                    Spacer(modifier = Modifier.height(6.dp))
                    CommentGifPlayer(
                        gifUrl = comment.gifUrl,
                        maxWidth = 170.dp,
                        maxHeight = 160.dp,
                        cornerRadius = 8.dp
                    )
                }

                if (!comment.audioUrl.isNullOrEmpty()) {
                    val audioPlayerHelper = remember { com.example.utils.VoicePlayerHelper() }
                    val isPlayingAudio by audioPlayerHelper.isPlaying.collectAsStateWithLifecycle()
                    val currentPosMs by audioPlayerHelper.currentPositionMs.collectAsStateWithLifecycle()
                    val totalDurMs by audioPlayerHelper.totalDurationMs.collectAsStateWithLifecycle()
                    val playSpeed by audioPlayerHelper.playbackSpeed.collectAsStateWithLifecycle()
                    val wavePhase = if (isPlayingAudio) {
                        val waveAnim = rememberInfiniteTransition(label = "commentVoiceWave")
                        val animVal by waveAnim.animateFloat(
                            initialValue = 0.45f,
                            targetValue = 1.0f,
                            animationSpec = infiniteRepeatable(tween(360, easing = LinearEasing), RepeatMode.Reverse),
                            label = "phase"
                        )
                        animVal
                    } else 0.7f
                    DisposableEffect(comment.audioUrl) {
                        onDispose { audioPlayerHelper.release() }
                    }
                    val totalSecs = (totalDurMs / 1000).takeIf { it > 0 } ?: comment.audioDurationSec.coerceIn(1, 60)
                    val elapsedSecs = (currentPosMs / 1000).coerceIn(0, totalSecs)
                    val progressFraction = if (totalDurMs > 0) (currentPosMs.toFloat() / totalDurMs.toFloat()).coerceIn(0f, 1f) else 0f

                    Spacer(modifier = Modifier.height(6.dp))
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = palette.fieldSurface,
                        border = BorderStroke(
                            1.dp,
                            if (isPlayingAudio) Color(0xFF00E5FF).copy(alpha = 0.7f) else palette.hairline
                        ),
                        modifier = Modifier
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { audioPlayerHelper.playOrPause(comment.audioUrl) }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = if (isPlayingAudio) Icons.Default.PauseCircleFilled else Icons.Default.PlayCircleFilled,
                                contentDescription = "Play Voice Comment",
                                tint = Color(0xFF0095F6),
                                modifier = Modifier.size(26.dp)
                            )
                            val bars = listOf(6, 12, 16, 9, 15, 18, 10, 14, 17, 8, 13, 16, 11, 15, 9, 14)
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(2.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.height(20.dp)
                            ) {
                                bars.forEachIndexed { idx, baseH ->
                                    val barPos = idx.toFloat() / bars.size.toFloat()
                                    val isPlayedBar = isPlayingAudio && barPos <= progressFraction
                                    val mult = if (isPlayingAudio) (if (idx % 2 == 0) wavePhase else 1.4f - wavePhase) else 0.7f
                                    Box(
                                        modifier = Modifier
                                            .width(2.5.dp)
                                            .height((baseH * mult).coerceIn(4f, 20f).dp)
                                            .clip(RoundedCornerShape(2.dp))
                                            .background(
                                                when {
                                                    isPlayedBar -> Color(0xFF0095F6)
                                                    isPlayingAudio -> Color(0xFF0095F6).copy(alpha = 0.7f)
                                                    else -> palette.secondaryText
                                                }
                                            )
                                    )
                                }
                            }
                            Text(
                                text = if (isPlayingAudio) "0:${String.format("%02d", elapsedSecs)}" else "0:${String.format("%02d", totalSecs)}",
                                color = palette.primaryText,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Surface(
                                shape = RoundedCornerShape(8.dp),
                                color = palette.chipUnselected,
                                modifier = Modifier.clickable { audioPlayerHelper.cyclePlaybackSpeed() }
                            ) {
                                Text(
                                    text = if (playSpeed == 1.0f) "1x" else if (playSpeed == 1.5f) "1.5x" else "2x",
                                    color = Color(0xFF0095F6),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(6.dp))

                // Line 3: Reply (15sp grey semibold) + See translation (15sp grey) + far-right 28dp heart outline & 17sp animated count
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Reply",
                        color = palette.secondaryText,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) { onReplyClick(comment) }
                    )

                    if (comment.text.isNotBlank()) {
                        Spacer(modifier = Modifier.width(16.dp))
                        Text(
                            text = when {
                                isTranslatingComment -> "Translating..."
                                showTranslatedComment -> "See original"
                                else -> "See translation"
                            },
                            color = palette.secondaryText,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier
                                .bounceClick(pressedScale = 0.92f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (showTranslatedComment) {
                                        showTranslatedComment = false
                                    } else if (translatedCommentText != null) {
                                        showTranslatedComment = true
                                    } else if (!isTranslatingComment) {
                                        isTranslatingComment = true
                                        scope.launch {
                                            translatedCommentText = com.example.model.GeminiService.translateText(comment.text, "Hindi")
                                            isTranslatingComment = false
                                            showTranslatedComment = true
                                        }
                                    }
                                }
                        )
                    }

                    Spacer(modifier = Modifier.weight(1f))

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                val nextLiked = !optimisticLiked
                                optimisticLiked = nextLiked
                                optimisticDelta += if (nextLiked) 1 else -1
                                scope.launch {
                                    heartScale.animateTo(1.35f, tween(90))
                                    heartScale.animateTo(1.0f, spring(dampingRatio = 0.5f, stiffness = 500f))
                                }
                                scope.launch {
                                    try {
                                        RepositoryManager.socialRepository.toggleCommentLikeFirebase(videoId, comment.id, currentUserId)
                                    } catch (_: Exception) {
                                        optimisticLiked = !nextLiked
                                        optimisticDelta += if (nextLiked) -1 else 1
                                    }
                                }
                            }
                    ) {
                        Box(
                            modifier = Modifier.size(28.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (optimisticLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                                contentDescription = "Like comment",
                                tint = if (optimisticLiked) Color(0xFFFF2D55) else palette.secondaryText,
                                modifier = Modifier
                                    .size(20.dp)
                                    .graphicsLayer {
                                        scaleX = heartScale.value
                                        scaleY = heartScale.value
                                    }
                            )
                        }
                        if (effectiveLikedCount > 0) {
                            Spacer(modifier = Modifier.width(4.dp))
                            AnimatedContent(
                                targetState = effectiveLikedCount,
                                transitionSpec = {
                                    (fadeIn(tween(150)) + slideInVertically { it / 2 })
                                        .togetherWith(fadeOut(tween(120)) + slideOutVertically { -it / 2 })
                                },
                                label = "comment_like_count"
                            ) { count ->
                                Text(
                                    text = NumberFormat.getNumberInstance(Locale.US).format(count),
                                    color = palette.secondaryText,
                                    fontSize = 17.sp,
                                    fontWeight = FontWeight.Normal
                                )
                            }
                        }
                    }

                    var optimisticDisliked by remember(comment.id) { mutableStateOf(false) }
                    Box(
                        modifier = Modifier
                            .size(28.dp)
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                val wasLiked = optimisticLiked
                                val next = com.example.utils.CommentReactionRules.toggleDislike(
                                    com.example.utils.CommentReactionSnapshot(
                                        liked = optimisticLiked,
                                        disliked = optimisticDisliked,
                                        likeDelta = optimisticDelta
                                    )
                                )
                                optimisticLiked = next.liked
                                optimisticDisliked = next.disliked
                                optimisticDelta = next.likeDelta
                                if (wasLiked) {
                                    scope.launch {
                                        runCatching {
                                            RepositoryManager.socialRepository.toggleCommentLikeFirebase(videoId, comment.id, currentUserId)
                                        }
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (optimisticDisliked) Icons.Filled.ThumbDown else Icons.Outlined.ThumbDown,
                            contentDescription = "Dislike comment",
                            tint = if (optimisticDisliked) Color(0xFF0095F6) else palette.secondaryText.copy(alpha = 0.72f),
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        // --- NESTED REPLIES (24dp hairline + incremental "View N previous/more replies" -> "Hide replies") ---
        if (replies.isNotEmpty()) {
            Spacer(modifier = Modifier.height(10.dp))
            var visibleRepliesLimit by remember(comment.id) { mutableIntStateOf(3) }
            val shownReplies = if (isRepliesExpanded) {
                replies.takeLast(visibleRepliesLimit.coerceAtMost(replies.size))
            } else {
                emptyList()
            }
            val remainingHidden = (replies.size - shownReplies.size).coerceAtLeast(0)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .padding(start = 56.dp)
                    .bounceClick(pressedScale = 0.92f)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        if (!isRepliesExpanded) {
                            isRepliesExpanded = true
                            visibleRepliesLimit = 3
                        } else if (remainingHidden > 0) {
                            visibleRepliesLimit += 5
                        } else {
                            isRepliesExpanded = false
                            visibleRepliesLimit = 3
                        }
                    }
            ) {
                Box(
                    modifier = Modifier
                        .width(24.dp)
                        .height(1.dp)
                        .background(palette.secondaryText.copy(alpha = 0.45f))
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = when {
                        !isRepliesExpanded -> "View ${replies.size} more ${if (replies.size == 1) "reply" else "replies"}"
                        remainingHidden > 0 -> "View $remainingHidden previous ${if (remainingHidden == 1) "reply" else "replies"}"
                        else -> "Hide replies"
                    },
                    color = palette.secondaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }

            AnimatedVisibility(
                visible = isRepliesExpanded,
                enter = expandVertically(animationSpec = tween(200)) + fadeIn(animationSpec = tween(200)),
                exit = shrinkVertically(animationSpec = tween(200)) + fadeOut(animationSpec = tween(200))
            ) {
                Column(
                    modifier = Modifier.padding(start = 56.dp, top = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    for (reply in shownReplies) {
                        ModernReplyItem(
                            reply = reply,
                            currentUserId = currentUserId,
                            videoCreatorId = videoCreatorId,
                            videoCreatorAvatar = videoCreatorAvatar,
                            videoId = videoId,
                            palette = palette,
                            onReplyClick = { onReplyClick(reply) },
                            onProfileClick = onProfileClick,
                            onHashtagClick = onHashtagClick,
                            onOptionsClick = { onOptionsClick(reply) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * Modern Reply Item inside a thread (28dp StoryAvatar, 56dp indented parent)
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ModernReplyItem(
    reply: Comment,
    currentUserId: String,
    videoCreatorId: String,
    videoCreatorAvatar: String = "",
    videoId: String,
    palette: SocialSheetPalette = rememberSocialSheetPalette(),
    onReplyClick: () -> Unit,
    onProfileClick: (String) -> Unit,
    onHashtagClick: (String) -> Unit,
    onOptionsClick: () -> Unit
) {
    val scope = rememberCoroutineScope()
    val hasLiked = reply.likedBy.contains(currentUserId)
    val heartScale = remember { Animatable(1f) }
    var optimisticReplyLiked by remember(reply.id, hasLiked) { mutableStateOf(hasLiked) }
    var optimisticReplyDelta by remember(reply.id, hasLiked, reply.likedBy.size) { mutableIntStateOf(0) }
    val effectiveReplyLikes = (reply.likedBy.size + optimisticReplyDelta).coerceAtLeast(0)
    val isLikedByCreator = videoCreatorId.isNotBlank() &&
        reply.userId != videoCreatorId &&
        reply.likedBy.contains(videoCreatorId)

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
                onLongClick = onOptionsClick
            ),
        verticalAlignment = Alignment.Top
    ) {
        StoryAvatar(
            userId = reply.userId,
            size = 28.dp,
            avatarUrl = reply.avatarUrl,
            username = reply.username,
            displayName = reply.username,
            onOpenProfile = { onProfileClick(reply.userId) }
        )

        Spacer(modifier = Modifier.width(12.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = reply.username,
                    color = palette.primaryText,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier
                        .widthIn(max = 160.dp)
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onProfileClick(reply.userId) }
                )

                if (reply.isVerified) {
                    Spacer(modifier = Modifier.width(4.dp))
                    VerificationBadge(
                        isVerified = true,
                        badgeUrl = reply.verificationBadgeUrl.ifBlank { null },
                        modifier = Modifier.size(16.dp),
                        showDialogOnClick = true
                    )
                }

                Spacer(modifier = Modifier.width(6.dp))

                Text(
                    text = formatInstagramTime(reply.timestamp),
                    color = palette.secondaryText,
                    fontSize = 13.sp
                )

                if (reply.userId == videoCreatorId) {
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(text = "•", color = palette.secondaryText, fontSize = 12.sp)
                    Spacer(modifier = Modifier.width(6.dp))
                    AnimatedAuthorBadge(fontSizeSp = 10.5f)
                }

                if (isLikedByCreator) {
                    Spacer(modifier = Modifier.width(6.dp))
                    StoryAvatar(
                        userId = videoCreatorId,
                        size = 20.dp,
                        avatarUrl = videoCreatorAvatar.ifBlank { null },
                        enableStoryTap = false,
                        forceNoRing = true
                    )
                }
            }

            Spacer(modifier = Modifier.height(2.dp))

            if (reply.text.isNotEmpty()) {
                FormattedCommentText(
                    text = reply.text,
                    color = palette.primaryText,
                    fontSize = 16.sp,
                    onMentionClick = { mentionUsername ->
                        scope.launch {
                            try {
                                val query = FirebaseFirestore.getInstance().collection("users")
                                    .whereEqualTo("username", mentionUsername)
                                    .limit(1)
                                    .get()
                                    .await()
                                val doc = query.documents.firstOrNull()
                                if (doc != null) {
                                    onProfileClick(doc.id)
                                }
                            } catch (_: Exception) {}
                        }
                    },
                    onHashtagClick = onHashtagClick
                )
            }

            if (!reply.gifUrl.isNullOrEmpty()) {
                Spacer(modifier = Modifier.height(5.dp))
                CommentGifPlayer(
                    gifUrl = reply.gifUrl,
                    maxWidth = 170.dp,
                    maxHeight = 130.dp,
                    cornerRadius = 8.dp
                )
            }

            Spacer(modifier = Modifier.height(5.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "Reply",
                    color = palette.secondaryText,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onReplyClick() }
                )

                Spacer(modifier = Modifier.weight(1f))

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) {
                            val nextLiked = !optimisticReplyLiked
                            optimisticReplyLiked = nextLiked
                            optimisticReplyDelta += if (nextLiked) 1 else -1
                            scope.launch {
                                heartScale.animateTo(1.35f, tween(90))
                                heartScale.animateTo(1.0f, spring(dampingRatio = 0.5f, stiffness = 500f))
                            }
                            scope.launch {
                                try {
                                    RepositoryManager.socialRepository.toggleCommentLikeFirebase(videoId, reply.id, currentUserId)
                                } catch (_: Exception) {
                                    optimisticReplyLiked = !nextLiked
                                    optimisticReplyDelta += if (nextLiked) -1 else 1
                                }
                            }
                        }
                ) {
                    Box(
                        modifier = Modifier.size(26.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (optimisticReplyLiked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
                            contentDescription = "Like reply",
                            tint = if (optimisticReplyLiked) Color(0xFFFF2D55) else palette.secondaryText,
                            modifier = Modifier
                                .size(18.dp)
                                .graphicsLayer {
                                    scaleX = heartScale.value
                                    scaleY = heartScale.value
                                }
                        )
                    }
                    if (effectiveReplyLikes > 0) {
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = NumberFormat.getNumberInstance(Locale.US).format(effectiveReplyLikes),
                            color = palette.secondaryText,
                            fontSize = 15.sp
                        )
                    }
                }
            }
        }
    }
}

/**
 * Text formatter that renders clickable @mentions and #hashtags
 */
@Composable
fun FormattedCommentText(
    text: String,
    onMentionClick: (String) -> Unit,
    onHashtagClick: (String) -> Unit,
    modifier: Modifier = Modifier,
    color: Color = Color(0xFFEEEEEE),
    fontSize: TextUnit = 14.sp
) {
    val annotatedString = remember(text) {
        buildAnnotatedString {
            val tokenRegex = Regex("(@[A-Za-z0-9_.]+|#[A-Za-z0-9_]+)")
            var lastIndex = 0
            val matches = tokenRegex.findAll(text)
            for (match in matches) {
                if (match.range.first > lastIndex) {
                    append(text.substring(lastIndex, match.range.first))
                }
                val token = match.value
                if (token.startsWith("@")) {
                    pushStringAnnotation(tag = "MENTION", annotation = token.removePrefix("@"))
                    withStyle(
                        SpanStyle(
                            color = Color(0xFF0095F6),
                            fontWeight = FontWeight.SemiBold
                        )
                    ) {
                        append(token)
                    }
                    pop()
                } else if (token.startsWith("#")) {
                    pushStringAnnotation(tag = "HASHTAG", annotation = token.removePrefix("#"))
                    withStyle(
                        SpanStyle(
                            color = Color(0xFF0095F6),
                            fontWeight = FontWeight.SemiBold
                        )
                    ) {
                        append(token)
                    }
                    pop()
                }
                lastIndex = match.range.last + 1
            }
            if (lastIndex < text.length) {
                append(text.substring(lastIndex))
            }
        }
    }

    ClickableText(
        text = annotatedString,
        style = androidx.compose.ui.text.TextStyle(
            color = color,
            fontSize = fontSize,
            lineHeight = (fontSize.value * 1.28f).sp
        ),
        modifier = modifier,
        onClick = { offset ->
            annotatedString.getStringAnnotations(tag = "MENTION", start = offset, end = offset).firstOrNull()?.let {
                onMentionClick(it.item)
                return@ClickableText
            }
            annotatedString.getStringAnnotations(tag = "HASHTAG", start = offset, end = offset).firstOrNull()?.let {
                onHashtagClick(it.item)
                return@ClickableText
            }
        }
    )
}

/**
 * GIF Player for comments with Coil GifDecoder
 */
@Composable
fun CommentGifPlayer(
    gifUrl: String,
    maxWidth: Dp = 170.dp,
    maxHeight: Dp = 180.dp,
    cornerRadius: Dp = 8.dp,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current

    Box(
        modifier = modifier
            .widthIn(max = maxWidth)
            .heightIn(max = maxHeight)
            .clip(RoundedCornerShape(cornerRadius))
            .background(Color(0xFF222228))
    ) {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(gifUrl)
                .crossfade(true)
                .build(),
            contentDescription = "Comment GIF",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .widthIn(max = maxWidth)
                .heightIn(max = maxHeight)
        )
    }
}

/**
 * Comment Actions Options Bottom Sheet (Copy, Reply, Pin, Edit, Delete, Share, Report)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CommentOptionsBottomSheet(
    comment: Comment,
    currentUserId: String,
    videoCreatorId: String,
    onDismiss: () -> Unit,
    onReply: () -> Unit,
    onCopy: () -> Unit,
    onPinToggle: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onShare: () -> Unit,
    onReport: () -> Unit
) {
    val isCommentAuthor = comment.userId == currentUserId
    val isVideoCreator = currentUserId == videoCreatorId

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF1E1E24),
        scrimColor = Color.Black.copy(alpha = 0.5f),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.3f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 8.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = "Comment by @${comment.username}",
                color = Color.White.copy(alpha = 0.5f),
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 12.dp)
            )

            // Reply
            OptionRow(
                icon = Icons.Default.Reply,
                title = "Reply",
                onClick = onReply
            )

            // Copy
            OptionRow(
                icon = Icons.Default.ContentCopy,
                title = "Copy Text",
                onClick = onCopy
            )

            // Pin / Unpin (Only video creator)
            if (isVideoCreator) {
                OptionRow(
                    icon = Icons.Default.PushPin,
                    title = if (comment.isPinned) "Unpin from top" else "Pin to top",
                    tint = Color(0xFFFFD700),
                    onClick = onPinToggle
                )
            }

            // Share
            OptionRow(
                icon = Icons.Default.Share,
                title = "Share Comment",
                onClick = onShare
            )

            // Edit (Only comment author)
            if (isCommentAuthor) {
                OptionRow(
                    icon = Icons.Default.Edit,
                    title = "Edit Comment",
                    onClick = onEdit
                )
            }

            // Delete (Comment author or Video creator)
            if (isCommentAuthor || isVideoCreator) {
                OptionRow(
                    icon = Icons.Default.Delete,
                    title = "Delete Comment",
                    tint = Color(0xFFFF3B30),
                    onClick = onDelete
                )
            }

            // Report (If not own comment)
            if (!isCommentAuthor) {
                OptionRow(
                    icon = Icons.Default.Flag,
                    title = "Report Comment",
                    tint = Color(0xFFFF3B30),
                    onClick = onReport
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun OptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    tint: Color = Color.White,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = title,
            tint = tint,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = title,
            color = tint,
            fontSize = 15.sp,
            fontWeight = FontWeight.Medium
        )
    }
}

/**
 * Rich Instagram-style Categorized Emoji Picker
 */
@Composable
fun InstagramEmojiPicker(
    onEmojiSelected: (String) -> Unit,
    onClose: () -> Unit
) {
    var selectedTab by remember { mutableStateOf(0) }
    val tabs = listOf("Smileys", "Gestures", "Hearts", "Fire")

    val smileys = listOf(
        "😀", "😃", "😄", "😁", "😆", "😅", "😂", "🤣", "😊", "😇",
        "🙂", "🙃", "😉", "😌", "😍", "🥰", "😘", "😗", "😙", "😚",
        "😋", "😛", "😝", "😜", "🤪", "🤨", "🧐", "🤓", "😎", "🤩",
        "🥳", "😏", "😒", "😞", "😔", "😟", "😕", "🙁", "☹️", "😣",
        "😖", "😫", "😩", "🥺", "😢", "😭", "😤", "😠", "😡", "🤬",
        "🤯", "😳", "🥵", "🥶", "😱", "😨", "😰", "😥", "😓", "🤗"
    )

    val gestures = listOf(
        "👍", "👎", "👊", "✊", "🤛", "🤜", "🤞", "✌️", "🤟", "🤘",
        "👌", "🤏", "👈", "👉", "👆", "👇", "☝️", "✋", "🤚", "🖐",
        "🖖", "👋", "🤙", "💪", "🖕", "✍️", "🙏", "🦶", "🦵", "👏",
        "🤝", "🙌", "👐", "🤲", "🫂", "👀", "👁️", "🧠", "❤️‍🔥", "💯"
    )

    val hearts = listOf(
        "❤️", "🧡", "💛", "💚", "💙", "💜", "🖤", "🤍", "🤎", "💔",
        "❣️", "💕", "💞", "💓", "💗", "💖", "💘", "💝", "💟", "💌",
        "♥️", "💋", "😻", "😽", "🥰", "😍", "😘", "💐", "🌹", "✨"
    )

    val celebration = listOf(
        "🔥", "✨", "🌟", "💫", "💥", "💯", "🎉", "🎊", "🎈", "🎂",
        "🎁", "🏆", "🥇", "🥈", "🥉", "🎯", "🚀", "👑", "💎", "⭐",
        "🎵", "🎶", "🎤", "🎧", "🎬", "🍿", "🍻", "🥂", "🍾", "🥂"
    )

    val currentList = when (selectedTab) {
        0 -> smileys
        1 -> gestures
        2 -> hearts
        else -> celebration
    }

    Surface(
        color = Color(0xFF18181C),
        modifier = Modifier
            .fillMaxWidth()
            .height(240.dp)
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Category Tabs
            TabRow(
                selectedTabIndex = selectedTab,
                containerColor = Color(0xFF141416),
                contentColor = Color(0xFF0095F6),
                divider = {}
            ) {
                tabs.forEachIndexed { index, title ->
                    Tab(
                        selected = selectedTab == index,
                        onClick = { selectedTab = index },
                        text = {
                            Text(
                                text = title,
                                fontSize = 12.sp,
                                fontWeight = if (selectedTab == index) FontWeight.Bold else FontWeight.Normal,
                                color = if (selectedTab == index) Color(0xFF0095F6) else Color.White.copy(alpha = 0.6f)
                            )
                        }
                    )
                }
            }

            // Grid of Emojis
            LazyVerticalGrid(
                columns = GridCells.Fixed(7),
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                contentPadding = PaddingValues(4.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                items(currentList) { emoji ->
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .clip(CircleShape)
                            .clickable { onEmojiSelected(emoji) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(text = emoji, fontSize = 22.sp)
                    }
                }
            }
        }
    }
}

/**
 * Instagram-style Bouncing 3-Dots Typing Indicator
 */
@Composable
fun BouncingDotsIndicator() {
    val infiniteTransition = rememberInfiniteTransition()

    val dot1 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )
    val dot2 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, delayMillis = 130, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )
    val dot3 by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = -6f,
        animationSpec = infiniteRepeatable(
            animation = tween(400, delayMillis = 260, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        )
    )

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        Box(
            modifier = Modifier
                .offset(y = dot1.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(Color(0xFF3897F0))
        )
        Box(
            modifier = Modifier
                .offset(y = dot2.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(Color(0xFF3897F0))
        )
        Box(
            modifier = Modifier
                .offset(y = dot3.dp)
                .size(5.dp)
                .clip(CircleShape)
                .background(Color(0xFF3897F0))
        )
    }
}

/**
 * Instagram-style relative time formatting:
 * < 1m -> "now"
 * < 1h -> "12m"
 * < 24h -> "3h"
 * < 7d -> "2d"
 * else -> "5w"
 */
fun formatInstagramTime(timestamp: Date?): String {
    if (timestamp == null) return "now"
    val diff = System.currentTimeMillis() - timestamp.time
    if (diff < 0) return "now"
    val seconds = diff / 1000
    val minutes = seconds / 60
    val hours = minutes / 60
    val days = hours / 24
    val weeks = days / 7

    return when {
        seconds < 60 -> "now"
        minutes < 60 -> "${minutes}m"
        hours < 24 -> "${hours}h"
        days < 7 -> "${days}d"
        else -> "${weeks}w"
    }
}
