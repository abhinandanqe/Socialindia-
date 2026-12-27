package com.example.ui
import com.example.model.visiblePresence
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.ui.draw.scale

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*

import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Message
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState

import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.TabRowDefaults
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.material3.Tab

import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloat
import androidx.compose.ui.Modifier
import com.example.ui.UserLiveAvatar
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import android.widget.Toast
import coil.compose.AsyncImage
import kotlinx.coroutines.tasks.await
import com.example.model.RepositoryManager
import com.example.model.MessageEntity
import com.example.model.Video
import com.example.model.LivePresenceManager
import com.example.viewmodel.NotificationViewModel
import com.example.utils.bounceClick
import kotlinx.coroutines.launch

data class Notification(
    val id: String,
    val type: NotificationType,
    val username: String,
    val userId: String = "",
    val avatarUrl: String,
    val content: String,
    val time: String,
    val isRead: Boolean = false,
    val postId: String? = null,
    val storyId: String? = null,
    val channelId: String? = null,
    val commentId: String? = null,
    val contentType: String? = null,
    val postThumbnail: String? = null,
    val timestamp: String = "",
    val timestampMillis: Long = 0L
)

enum class NotificationType {
    LIKE, COMMENT, FOLLOW, MENTION, REPLY, SHARE, STORY, STORY_MENTION, VERIFICATION, COLLABORATION_REQUEST, COLLABORATION_ACCEPTED, COLLABORATION_DECLINED, COLLABORATION_REMOVED, NEW_POST, CHANNEL_UPDATE, MESSAGE, FOLLOW_REQUEST, FOLLOW_ACCEPTED, LIVE, NOTE_REPLY
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InboxScreen(
    initialTab: String = "messages",
    initialTargetUserId: String? = null,
    viewModel: NotificationViewModel = viewModel(),
    videoViewModel: com.example.viewmodel.VideoViewModel = viewModel(),
    onNavigateToHome: () -> Unit = {},
    onNavigate: (String) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val notifications by viewModel.notifications.collectAsStateWithLifecycle()
    val isLoading by viewModel.isLoading.collectAsStateWithLifecycle()
    val videos by videoViewModel.videos.collectAsStateWithLifecycle()
    val allUsers = remember { mutableStateListOf<com.example.model.User>() }
    
    DisposableEffect(Unit) {
        val registration = RepositoryManager.firestore.collection("users")
            .limit(100)
            .addSnapshotListener { snapshot, error ->
                if (error == null && snapshot != null) {
                    val list = snapshot.documents.mapNotNull { doc ->
                        com.example.model.User(
                            id = doc.id,
                            username = doc.getString("username")?.ifBlank { null }
                                ?: doc.getString("displayName")?.ifBlank { null }
                                ?: "User_${doc.id.take(5)}",
                            displayName = doc.getString("displayName") ?: "",
                            bio = doc.getString("bio") ?: "",
                            avatarUrl = listOfNotNull(
                                doc.getString("avatarUrl"),
                                doc.getString("profilePicUrl"),
                                doc.getString("avatar_url"),
                                doc.getString("photoUrl"),
                                doc.getString("profileImageUrl")
                            ).firstOrNull { it.isNotBlank() }?.let {
                                com.example.utils.MediaResolver.resolveImageUrl(it).ifBlank { it }
                            } ?: "",
                            isAdmin = doc.getBoolean("isAdmin") ?: false,
                            isVerified = doc.getBoolean("isVerified") ?: false,
                            status = doc.visiblePresence().status,
                            lastSeen = doc.getLong("lastSeen") ?: 0L,
                            dmStreakCount = doc.getLong("dmStreakCount")?.toInt() ?: 0,
                            liveActivityStatus = doc.getString("liveActivityStatus") ?: "",
                            verificationBadgeUrl = doc.getString("verificationBadgeUrl") ?: ""
                        )
                    }
                    allUsers.clear()
                    allUsers.addAll(list)
                }
            }
        onDispose {
            registration.remove()
        }
    }

    var activeTab by remember {
        mutableStateOf(
            when (initialTab) {
                "notifications", "activity", "alerts" -> 2
                "groups" -> 1
                "public" -> 3
                else -> 0 // Default to DMs
            }
        )
    }
    var showStoryCreator by remember { mutableStateOf(false) }
    var storyMentionForPreview by remember { mutableStateOf<Notification?>(null) }
    var storyMentionMediaUrl by remember { mutableStateOf<String?>(null) }
    var storyMentionAuthorUid by remember { mutableStateOf<String?>(null) }
    var storyMentionAuthorName by remember { mutableStateOf<String?>(null) }
    var storyMentionText by remember { mutableStateOf("") }
    var selectedChatUser by remember { mutableStateOf<com.example.model.User?>(null) }
    var selectedGroupChat by remember { mutableStateOf<com.example.model.GroupChat?>(null) }
    var showGroupCreationDialog by remember { mutableStateOf(false) }
    var showNewMessageSheet by remember { mutableStateOf(false) }
    var requestPreviewPair by remember { mutableStateOf<Pair<com.example.model.User, DirectRow>?>(null) }
    var showCreateNoteDialog by remember { mutableStateOf(false) }
    var inputUserIdChat by remember { mutableStateOf("") }
    
    val scope = rememberCoroutineScope()
    var currentUserId by remember { mutableStateOf("") }
    LaunchedEffect(Unit) {
        com.example.utils.InstagramFeaturesManager.ensureInitialized(context)
    }
    val lockedChatKeys by com.example.utils.InstagramFeaturesManager.lockedChatKeysFlow.collectAsState()
    val isQuietModeOn by com.example.utils.InstagramFeaturesManager.quietModeEnabledFlow.collectAsState()

    fun openChatSafely(u: com.example.model.User) {
        com.example.utils.SoundManager.playClickSound()
        val uid = currentUserId.ifBlank { RepositoryManager.getCurrentUserId() }
        if (com.example.utils.InstagramFeaturesManager.isChatLocked(context, uid, u.id)) {
            com.example.utils.InstagramFeaturesManager.promptChatUnlock(
                context = context,
                title = "Unlock @${u.username}",
                onUnlocked = { selectedChatUser = u }
            )
        } else {
            selectedChatUser = u
        }
    }

    LaunchedEffect(initialTargetUserId, allUsers.size) {
        if (!initialTargetUserId.isNullOrEmpty()) {
            val user = allUsers.find { it.id == initialTargetUserId }
            if (user != null) {
                openChatSafely(user)
            } else {
                RepositoryManager.firestore.collection("users").document(initialTargetUserId)
                    .get()
                    .addOnSuccessListener { doc ->
                        if (doc.exists()) {
                            openChatSafely(
                                com.example.model.User(
                                    id = doc.id,
                                    username = doc.getString("username")?.ifBlank { null }
                                        ?: doc.getString("displayName")?.ifBlank { null }
                                        ?: "User_${doc.id.take(5)}",
                                    displayName = doc.getString("displayName") ?: "",
                                    bio = doc.getString("bio") ?: "",
                                    avatarUrl = listOfNotNull(
                                        doc.getString("avatarUrl"),
                                        doc.getString("profilePicUrl"),
                                        doc.getString("avatar_url"),
                                        doc.getString("photoUrl"),
                                        doc.getString("profileImageUrl")
                                    ).firstOrNull { it.isNotBlank() }?.let {
                                        com.example.utils.MediaResolver.resolveImageUrl(it).ifBlank { it }
                                    } ?: "",
                                    isVerified = doc.getBoolean("isVerified") ?: false,
                                    status = doc.visiblePresence().status,
                                    lastSeen = doc.getLong("lastSeen") ?: 0L,
                                    verificationBadgeUrl = doc.getString("verificationBadgeUrl") ?: ""
                                )
                            )
                        }
                    }
            }
        }
    }

    val activeAcc = com.example.auth.MultiAccountManager.activeAccount.value
    val fbUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
    val currentUserName = activeAcc?.username?.ifEmpty { null }
        ?: activeAcc?.displayName?.ifEmpty { null }
        ?: fbUser?.displayName?.ifEmpty { null }
        ?: "You"
    val currentUserAvatar = activeAcc?.avatarUrl?.ifEmpty { null }
        ?: fbUser?.photoUrl?.toString()?.ifEmpty { null }
        ?: ""
    
    val activeChatUserIds by remember(currentUserId) {
        if (currentUserId.isNotEmpty()) {
            RepositoryManager.socialRepository.getActiveChatUserIds(currentUserId)
        } else {
            kotlinx.coroutines.flow.flowOf(emptySet())
        }
    }.collectAsStateWithLifecycle(initialValue = emptySet())

    val userGroups by remember(currentUserId) {
        if (currentUserId.isNotEmpty()) {
            com.example.repository.GroupChatRepository.listenUserGroups(currentUserId)
        } else {
            kotlinx.coroutines.flow.flowOf(emptyList())
        }
    }.collectAsState(initial = emptyList())

    LaunchedEffect(Unit) {
        currentUserId = RepositoryManager.getCurrentUserId()
    }

    androidx.activity.compose.BackHandler(
        enabled = selectedChatUser == null && selectedGroupChat == null && !showGroupCreationDialog && storyMentionForPreview == null
    ) {
        onNavigateToHome()
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(androidx.compose.material3.MaterialTheme.colorScheme.background)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
        ) {
        var selectedFilterPill by remember { mutableStateOf("All") }
        val unreadCount = remember(notifications) { notifications.count { !it.isRead } }
        var missedCallsCount by remember(currentUserId) { mutableIntStateOf(0) }
        LaunchedEffect(currentUserId) {
            if (currentUserId.isNotBlank()) {
                runCatching {
                    val snap = RepositoryManager.firestore.collection("users")
                        .document(currentUserId)
                        .collection("call_history")
                        .whereEqualTo("status", "missed")
                        .limit(30)
                        .get()
                        .await()
                    missedCallsCount = snap.size()
                }
            }
        }

        // Instagram Direct Top Bar: Back arrow, username dropdown, Call History, New Message icon
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(
                    onClick = {
                        com.example.utils.SoundManager.playClickSound()
                        onNavigateToHome()
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .bounceClick()
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(24.dp)
                    )
                }
                Spacer(modifier = Modifier.width(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .bounceClick()
                        .clickable {
                            com.example.utils.SoundManager.playClickSound()
                            activeTab = 0
                        }
                        .padding(horizontal = 4.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = currentUserName,
                        color = MaterialTheme.colorScheme.onBackground,
                        fontWeight = FontWeight.Bold,
                        fontSize = 20.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(2.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Switch Account",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                BadgedBox(
                    badge = {
                        if (missedCallsCount > 0) {
                            Badge(containerColor = Color(0xFFFF3B30)) {
                                Text(
                                    text = if (missedCallsCount > 9) "9+" else missedCallsCount.toString(),
                                    color = Color.White,
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                ) {
                    IconButton(
                        onClick = { onNavigate("call_history") },
                        modifier = Modifier
                            .size(40.dp)
                            .bounceClick()
                    ) {
                        Icon(
                            Icons.Default.PhoneCallback,
                            contentDescription = "Call History",
                            tint = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                IconButton(
                    onClick = {
                        com.example.utils.SoundManager.playClickSound()
                        showNewMessageSheet = true
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .bounceClick()
                ) {
                    Icon(
                        Icons.Default.EditNote,
                        contentDescription = "New Message",
                        tint = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }

        AnimatedVisibility(visible = isQuietModeOn && com.example.utils.InstagramFeaturesManager.isQuietModeActiveNow(context)) {
            Surface(
                color = Color(0xFF1F1638),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 4.dp),
                shape = RoundedCornerShape(12.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "🌙 Quiet Mode Active • Notifications muted",
                        color = Color(0xFFD8B4FE),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = "Turn Off",
                        color = Color(0xFFFF4D8D),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .bounceClick()
                            .clickable {
                                com.example.utils.InstagramFeaturesManager.setQuietModeEnabled(context, false)
                            }
                            .padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
            }
        }
        
        if (activeTab == 2) {
            // Category pills row so user can switch back from Alerts to Messages/Groups/Public anytime
            LazyRow(
                modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                val topTabs = listOf("All" to 0, "Groups" to 1, "Alerts" to 2, "Public" to 3)
                items(topTabs) { (label, tabIdx) ->
                    val isSel = activeTab == tabIdx
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = if (isSel) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        modifier = Modifier.clickable {
                            com.example.utils.SoundManager.playClickSound()
                            activeTab = tabIdx
                        }
                    ) {
                        Text(
                            text = label,
                            color = if (isSel) MaterialTheme.colorScheme.background else MaterialTheme.colorScheme.onBackground,
                            fontWeight = FontWeight.SemiBold,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 7.dp)
                        )
                    }
                }
            }
            // --- NOTIFICATIONS TAB ---
            FlagshipNotificationCenter(
                notifications = notifications,
                onNotificationClick = { notification ->
                    viewModel.markAsRead(notification.id)
                    when (notification.type) {
                        NotificationType.LIKE -> {
                            if (!notification.postId.isNullOrEmpty()) {
                                com.example.ui.GlobalState.targetVideoId.value = notification.postId
                                onNavigate("reels")
                            }
                        }
                        NotificationType.COMMENT, NotificationType.REPLY -> {
                            if (!notification.postId.isNullOrEmpty()) {
                                com.example.ui.GlobalState.targetVideoId.value = notification.postId
                                com.example.ui.GlobalState.openCommentsForVideoId.value = notification.postId
                                onNavigate("reels")
                            }
                        }
                        NotificationType.MENTION -> {
                            if (notification.contentType == "story" || !notification.storyId.isNullOrEmpty() || (notification.postThumbnail != null && notification.content.contains("story", ignoreCase = true))) {
                                storyMentionForPreview = notification
                            } else if (!notification.postId.isNullOrEmpty()) {
                                com.example.ui.GlobalState.targetVideoId.value = notification.postId
                                if (notification.contentType == "comment" || !notification.commentId.isNullOrEmpty()) {
                                    com.example.ui.GlobalState.openCommentsForVideoId.value = notification.postId
                                }
                                onNavigate("reels")
                            } else if (!notification.channelId.isNullOrEmpty()) {
                                onNavigate("broadcast_chat/${notification.channelId}")
                            } else if (notification.userId.isNotEmpty()) {
                                onNavigate("profile/${notification.userId}")
                            }
                        }
                        NotificationType.STORY_MENTION -> {
                            if (!notification.postThumbnail.isNullOrEmpty() || !notification.storyId.isNullOrEmpty()) {
                                storyMentionForPreview = notification
                            } else if (!notification.storyId.isNullOrEmpty()) {
                                com.example.ui.GlobalState.targetStoryId.value = notification.storyId
                                onNavigate("home")
                            } else if (notification.userId.isNotEmpty()) {
                                onNavigate("profile/${notification.userId}")
                            }
                        }
                        NotificationType.STORY -> {
                            if (!notification.storyId.isNullOrEmpty()) {
                                com.example.ui.GlobalState.targetStoryId.value = notification.storyId
                                onNavigate("home")
                            } else if (notification.userId.isNotEmpty()) {
                                onNavigate("profile/${notification.userId}")
                            }
                        }
                        NotificationType.FOLLOW -> {
                            if (notification.userId.isNotEmpty()) {
                                onNavigate("profile/${notification.userId}")
                            }
                        }
                        NotificationType.CHANNEL_UPDATE -> {
                            if (!notification.channelId.isNullOrEmpty()) {
                                onNavigate("broadcast_chat/${notification.channelId}")
                            }
                        }
                        NotificationType.MESSAGE -> {
                            if (notification.userId.isNotEmpty()) {
                                val match = allUsers.find { it.id == notification.userId } ?: com.example.model.User(
                                    id = notification.userId,
                                    username = notification.username,
                                    avatarUrl = notification.avatarUrl
                                )
                                selectedChatUser = match
                            }
                        }
                        NotificationType.LIVE -> {
                            if (notification.userId.isNotEmpty()) {
                                val activeLive = com.example.model.LivePresenceManager.activeLives.value[notification.userId]
                                if (activeLive != null) {
                                    val viewerUid = com.example.model.RepositoryManager.getCurrentUserId()
                                    try {
                                        val intent = android.content.Intent(context, com.example.ui.LiveActivity::class.java).apply {
                                            putExtra("liveID", activeLive.storyId)
                                            putExtra("userID", viewerUid.ifEmpty { "guest_${System.currentTimeMillis() % 10000}" })
                                            putExtra("userName", com.example.model.RepositoryManager.currentUserState.value?.username?.ifBlank { "Viewer" } ?: "Viewer")
                                            putExtra("isHost", activeLive.userId == viewerUid)
                                            putExtra("hostUid", activeLive.userId)
                                            putExtra("hostUsername", activeLive.username.ifEmpty { notification.username.ifEmpty { "Host" } })
                                            putExtra("hostAvatar", activeLive.avatarUrl.ifEmpty { notification.avatarUrl })
                                        }
                                        context.startActivity(intent)
                                    } catch (_: Exception) {
                                        onNavigate("profile/${notification.userId}")
                                    }
                                } else {
                                    onNavigate("profile/${notification.userId}")
                                }
                            }
                        }
                        NotificationType.NOTE_REPLY -> {
                            if (notification.userId.isNotEmpty()) {
                                val match = allUsers.find { it.id == notification.userId } ?: com.example.model.User(
                                    id = notification.userId,
                                    username = notification.username,
                                    avatarUrl = notification.avatarUrl
                                )
                                selectedChatUser = match
                            }
                        }
                        NotificationType.FOLLOW, NotificationType.FOLLOW_REQUEST, NotificationType.FOLLOW_ACCEPTED -> {
                            if (notification.userId.isNotEmpty()) {
                                onNavigate("profile/${notification.userId}")
                            }
                        }
                        NotificationType.COLLABORATION_REQUEST, NotificationType.COLLABORATION_ACCEPTED -> {
                            if (!notification.postId.isNullOrEmpty()) {
                                com.example.ui.GlobalState.targetVideoId.value = notification.postId
                                onNavigate("reels")
                            }
                        }
                        else -> {
                            if (!notification.postId.isNullOrEmpty()) {
                                if (notification.contentType.equals("POST", ignoreCase = true)) {
                                    onNavigate("post_detail/${notification.postId}")
                                } else {
                                    com.example.ui.GlobalState.targetVideoId.value = notification.postId
                                    onNavigate("reels")
                                }
                            } else if (notification.userId.isNotEmpty()) {
                                onNavigate("profile/${notification.userId}")
                            }
                        }
                    }
                },
                onDeleteNotification = { notification ->
                    viewModel.deleteNotification(notification.id)
                },
                onMarkRead = { notification ->
                    viewModel.markAsRead(notification.id)
                },
                onProfileClick = { uid ->
                    if (uid.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(uid.trim())}")
                }
            )
        } else if (activeTab == 0) {
            // --- DIRECT MESSAGES TAB (Single Continuous Scroll + Pull-to-Refresh + Nav Clearance) ---
            val isPlaceholderAccount: (com.example.model.User) -> Boolean = { u ->
                val name = u.username.trim().lowercase()
                val bioLower = u.bio.trim().lowercase()
                name.startsWith("guest_") ||
                    name == "adds" ||
                    name.startsWith("demo") ||
                    bioLower == "exploring the app as a guest."
            }
            val chatUsers = remember(allUsers, activeChatUserIds, currentUserId, inputUserIdChat) {
                val q = inputUserIdChat.trim()
                val base = allUsers.filter {
                    activeChatUserIds.contains(it.id) &&
                        it.id != currentUserId &&
                        (q.isNotBlank() || !isPlaceholderAccount(it))
                }
                if (q.isBlank()) base else base.filter {
                    it.username.contains(q, ignoreCase = true) || it.displayName.contains(q, ignoreCase = true)
                }
            }
            val suggestedUsers = remember(allUsers, activeChatUserIds, currentUserId, inputUserIdChat) {
                val q = inputUserIdChat.trim()
                val base = allUsers.filter {
                    !activeChatUserIds.contains(it.id) &&
                        it.id != currentUserId &&
                        (q.isNotBlank() || !isPlaceholderAccount(it))
                }
                if (q.isBlank()) base else base.filter {
                    it.username.contains(q, ignoreCase = true) || it.displayName.contains(q, ignoreCase = true)
                }
            }
            val inboxLists = rememberSocialLists(currentUserId, inbox = true)
            val inboxPolicyState = inboxPolicy(currentUserId)
            val localSeenMap = rememberSeen(currentUserId)
            val followingIds by remember(currentUserId) {
                if (currentUserId.isNotEmpty()) {
                    RepositoryManager.socialRepository.getFollowingIds(currentUserId)
                } else {
                    kotlinx.coroutines.flow.flowOf(emptySet())
                }
            }.collectAsStateWithLifecycle(initialValue = emptySet())
            val inboxMessages by remember(currentUserId) {
                if (currentUserId.isNotEmpty()) {
                    RepositoryManager.socialRepository.getInboxMessages(currentUserId)
                } else {
                    kotlinx.coroutines.flow.flowOf(emptyList())
                }
            }.collectAsStateWithLifecycle(initialValue = emptyList())
            val directRowMap = remember(currentUserId, inboxMessages, followingIds, inboxPolicyState, localSeenMap) {
                directRows(currentUserId, inboxMessages, followingIds, inboxPolicyState, localSeenMap)
            }
            val regularChats = remember(chatUsers, directRowMap) {
                chatUsers.filter { directRowMap[it.id]?.folder !in listOf(HIDDEN, REQUESTS) }
            }
            val unreadChats = remember(regularChats, directRowMap) {
                regularChats.filter { (directRowMap[it.id]?.unread ?: 0) > 0 }
            }
            val pinnedChats = remember(regularChats, inboxLists) {
                regularChats.filter { it.id in inboxLists.pins }
            }
            val folderCounts = remember(directRowMap, chatUsers, unreadCount, pinnedChats) {
                mapOf(
                    "All" to regularChats.size,
                    "Unread" to unreadChats.size,
                    "Pinned" to pinnedChats.size,
                    PRIMARY to directRowMap.values.count { it.folder == PRIMARY },
                    GENERAL to directRowMap.values.count { it.folder == GENERAL },
                    REQUESTS to directRowMap.values.count { it.folder == REQUESTS },
                    HIDDEN to directRowMap.values.count { it.folder == HIDDEN },
                    "Alerts" to unreadCount
                )
            }
            val filteredChatUsers = remember(selectedFilterPill, chatUsers, suggestedUsers, inboxLists, directRowMap) {
                val base = when (selectedFilterPill) {
                    PRIMARY -> chatUsers.filter { directRowMap[it.id]?.folder == PRIMARY || directRowMap[it.id] == null }
                    "Unread" -> unreadChats
                    "Pinned" -> pinnedChats
                    GENERAL -> chatUsers.filter { directRowMap[it.id]?.folder == GENERAL }
                    REQUESTS -> chatUsers.filter { directRowMap[it.id]?.folder == REQUESTS }
                    HIDDEN -> chatUsers.filter { directRowMap[it.id]?.folder == HIDDEN }
                    else -> regularChats
                }
                inboxLists.pinnedFirst(base) { it.id }
            }

            var isInitialInboxLoading by remember { mutableStateOf(allUsers.isEmpty()) }
            var isInboxRefreshing by remember { mutableStateOf(false) }
            var conversationPendingDelete by remember { mutableStateOf<com.example.model.User?>(null) }
            val dissolvingConvIds = remember { mutableStateMapOf<String, Long>() }
            val collapsedConvIds = remember { mutableStateMapOf<String, Boolean>() }
            val inboxPullState = rememberPullToRefreshState()

            conversationPendingDelete?.let { targetUser ->
                val isPinnedChat = inboxLists.pins.contains(targetUser.id)
                AlertDialog(
                    onDismissRequest = { conversationPendingDelete = null },
                    title = { Text("@${targetUser.username}", fontWeight = FontWeight.Bold) },
                    text = {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            TextButton(
                                onClick = {
                                    changeSocialList(context, currentUserId, "pins", targetUser.id, !isPinnedChat)
                                    conversationPendingDelete = null
                                }
                            ) {
                                Text(if (isPinnedChat) "Unpin conversation" else "Pin conversation")
                            }
                            TextButton(
                                onClick = {
                                    moveChat(context, currentUserId, targetUser.id, PRIMARY)
                                    conversationPendingDelete = null
                                }
                            ) {
                                Text("Move to Primary")
                            }
                            TextButton(
                                onClick = {
                                    moveChat(context, currentUserId, targetUser.id, GENERAL)
                                    conversationPendingDelete = null
                                }
                            ) {
                                Text("Move to General")
                            }
                            TextButton(
                                onClick = {
                                    moveChat(context, currentUserId, targetUser.id, HIDDEN)
                                    conversationPendingDelete = null
                                }
                            ) {
                                Text("Move to Hidden requests")
                            }
                            TextButton(
                                onClick = {
                                    val victim = targetUser
                                    conversationPendingDelete = null
                                    dissolvingConvIds[victim.id] = 0L
                                    scope.launch {
                                        kotlinx.coroutines.delay(410L)
                                        RepositoryManager.socialRepository.clearChatForUser(currentUserId, victim.id)
                                    }
                                }
                            ) {
                                Text("Delete conversation", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                            }
                        }
                    },
                    confirmButton = {
                        TextButton(onClick = { conversationPendingDelete = null }) { Text("Close") }
                    }
                )
            }

            LaunchedEffect(allUsers) {
                if (allUsers.isNotEmpty()) {
                    isInitialInboxLoading = false
                } else {
                    kotlinx.coroutines.delay(400)
                    isInitialInboxLoading = false
                }
            }

            val savedInboxScroll = remember(selectedFilterPill) { GlobalState.getScroll("inbox_$selectedFilterPill") }
            val inboxListState = androidx.compose.foundation.lazy.rememberLazyListState(
                initialFirstVisibleItemIndex = savedInboxScroll.first,
                initialFirstVisibleItemScrollOffset = savedInboxScroll.second
            )
            DisposableEffect(inboxListState, selectedFilterPill) {
                onDispose {
                    GlobalState.saveScroll(
                        "inbox_$selectedFilterPill",
                        inboxListState.firstVisibleItemIndex,
                        inboxListState.firstVisibleItemScrollOffset
                    )
                }
            }

            var visibleChatCount by remember(selectedFilterPill) { mutableIntStateOf(10) }
            var visibleSuggestedCount by remember(selectedFilterPill) { mutableIntStateOf(10) }
            val pagedChatUsers = remember(filteredChatUsers, visibleChatCount) {
                filteredChatUsers.take(visibleChatCount)
            }
            val pagedSuggestedUsers = remember(suggestedUsers, visibleSuggestedCount) {
                suggestedUsers.take(visibleSuggestedCount)
            }
            val shouldLoadMoreInbox by remember {
                derivedStateOf {
                    val total = inboxListState.layoutInfo.totalItemsCount
                    val lastVisible = inboxListState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                    total > 0 && lastVisible >= total - 3
                }
            }
            LaunchedEffect(shouldLoadMoreInbox, filteredChatUsers.size, suggestedUsers.size) {
                if (shouldLoadMoreInbox) {
                    if (visibleChatCount < filteredChatUsers.size) {
                        visibleChatCount = (visibleChatCount + 10).coerceAtMost(filteredChatUsers.size)
                    } else if (visibleSuggestedCount < suggestedUsers.size) {
                        visibleSuggestedCount = (visibleSuggestedCount + 10).coerceAtMost(suggestedUsers.size)
                    }
                }
            }

            val showInboxSkeleton = isInitialInboxLoading && filteredChatUsers.isEmpty() && suggestedUsers.isEmpty()

            val inboxNavBottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp

            PullToRefreshBox(
                isRefreshing = isInboxRefreshing,
                state = inboxPullState,
                indicator = {
                    com.example.ui.components.SocialIndiaBrandPullToRefreshIndicator(
                        state = inboxPullState,
                        isRefreshing = isInboxRefreshing,
                        modifier = Modifier.align(Alignment.TopCenter)
                    )
                },
                onRefresh = {
                    if (!isInboxRefreshing) {
                        isInboxRefreshing = true
                        viewModel.retry()
                        RepositoryManager.firestore.collection("users")
                            .limit(100)
                            .get()
                            .addOnSuccessListener { snap ->
                                val refreshed = snap.documents.mapNotNull { doc ->
                                    com.example.model.User(
                                        id = doc.id,
                                        username = doc.getString("username")?.ifBlank { null }
                                            ?: doc.getString("displayName")?.ifBlank { null }
                                            ?: "User_${doc.id.take(5)}",
                                        displayName = doc.getString("displayName") ?: "",
                                        bio = doc.getString("bio") ?: "",
                                        avatarUrl = listOfNotNull(
                                            doc.getString("avatarUrl"),
                                            doc.getString("profilePicUrl"),
                                            doc.getString("avatar_url"),
                                            doc.getString("photoUrl"),
                                            doc.getString("profileImageUrl")
                                        ).firstOrNull { it.isNotBlank() }?.let {
                                            com.example.utils.MediaResolver.resolveImageUrl(it).ifBlank { it }
                                        } ?: "",
                                        isAdmin = doc.getBoolean("isAdmin") ?: false,
                                        isVerified = doc.getBoolean("isVerified") ?: false,
                                        status = doc.visiblePresence().status,
                                        lastSeen = doc.getLong("lastSeen") ?: 0L,
                                        dmStreakCount = doc.getLong("dmStreakCount")?.toInt() ?: 0,
                                        liveActivityStatus = doc.getString("liveActivityStatus") ?: "",
                                        verificationBadgeUrl = doc.getString("verificationBadgeUrl") ?: ""
                                    )
                                }
                                if (refreshed.isNotEmpty()) {
                                    allUsers.clear()
                                    allUsers.addAll(refreshed)
                                }
                                isInboxRefreshing = false
                            }
                            .addOnFailureListener {
                                isInboxRefreshing = false
                            }
                    }
                },
                modifier = Modifier.fillMaxSize()
            ) {
                LazyColumn(
                    state = inboxListState,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(top = 4.dp, bottom = inboxNavBottomClearance)
                ) {
                    item(key = "inbox_search_row", contentType = "inbox_search") {
                // Rounded Pill Search Bar ("Search") + "Filter" button
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = inputUserIdChat,
                        onValueChange = { inputUserIdChat = it },
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 50.dp),
                        textStyle = LocalTextStyle.current.copy(fontSize = 15.sp, lineHeight = 20.sp),
                        shape = RoundedCornerShape(12.dp),
                        placeholder = {
                            Text(
                                "Search",
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                fontSize = 15.sp
                            )
                        },
                        leadingIcon = {
                            Icon(
                                Icons.Default.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(19.dp)
                            )
                        },
                        trailingIcon = {
                            if (inputUserIdChat.isNotEmpty()) {
                                IconButton(onClick = {
                                    com.example.utils.SoundManager.playClickSound()
                                    val match = allUsers.firstOrNull {
                                        it.id.equals(inputUserIdChat, ignoreCase = true) ||
                                        it.username.equals(inputUserIdChat, ignoreCase = true)
                                    }
                                    if (match != null) {
                                        selectedChatUser = match
                                        inputUserIdChat = ""
                                    } else {
                                        selectedChatUser = com.example.model.User(
                                            id = inputUserIdChat,
                                            username = inputUserIdChat,
                                            avatarUrl = ""
                                        )
                                        inputUserIdChat = ""
                                    }
                                }) {
                                    Icon(Icons.Default.Send, contentDescription = "Start Chat", tint = MaterialTheme.colorScheme.primary)
                                }
                            }
                        },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = MaterialTheme.colorScheme.onBackground,
                            unfocusedTextColor = MaterialTheme.colorScheme.onBackground,
                            focusedBorderColor = Color.Transparent,
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = MaterialTheme.colorScheme.surfaceVariant,
                            unfocusedContainerColor = MaterialTheme.colorScheme.surfaceVariant
                        )
                    )

                    Text(
                        text = "Filter",
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 14.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(8.dp))
                            .clickable {
                                com.example.utils.SoundManager.playClickSound()
                                selectedFilterPill = if (selectedFilterPill == "All") "Primary" else "All"
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    )
                }

                Spacer(modifier = Modifier.height(10.dp))
                    }

                    item(key = "inbox_notes_row", contentType = "inbox_notes") {
                // Notes Tray
                NotesTrayRow(
                    currentUserId = currentUserId,
                    currentUsername = currentUserName,
                    currentUserAvatar = currentUserAvatar,
                    onReplyToNote = { recipientId, recipientUsername, replyText ->
                        val match = allUsers.find { it.id == recipientId } ?: com.example.model.User(
                            id = recipientId,
                            username = recipientUsername,
                            avatarUrl = ""
                        )
                        scope.launch {
                            try {
                                com.example.model.RepositoryManager.socialRepository.sendMessage(
                                    senderId = currentUserId,
                                    receiverId = recipientId,
                                    message = replyText,
                                    mediaType = "NOTE_REPLY",
                                    replyToText = "Replying to note"
                                )
                            } catch (e: Exception) {
                                android.util.Log.e("InboxScreen", "Error sending note reply", e)
                            }
                        }
                        selectedChatUser = match
                    },
                    onViewProfile = { targetUid ->
                        onNavigate("profile/$targetUid")
                    }
                )

                Spacer(modifier = Modifier.height(8.dp))
                    }

                    item(key = "inbox_filter_pills", contentType = "inbox_filters") {
                val filterPills = listOf("All", "Unread", "Pinned", PRIMARY, GENERAL, REQUESTS, HIDDEN, "Channels", "Groups", "Alerts", "Public")
                FolderStrip(
                    folders = filterPills,
                    selected = selectedFilterPill,
                    counts = folderCounts,
                    choose = { pill ->
                        com.example.utils.SoundManager.playClickSound()
                        when (pill) {
                            "Channels" -> onNavigate("broadcast_channels")
                            "Groups" -> activeTab = 1
                            "Alerts" -> activeTab = 2
                            "Public" -> activeTab = 3
                            else -> selectedFilterPill = pill
                        }
                    }
                )

                Spacer(modifier = Modifier.height(6.dp))
                    }

                    if (showInboxSkeleton) {
                        items(7, key = { "inbox_skel_$it" }, contentType = { "inbox_skeleton" }) { idx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                com.example.ui.effects.RainbowDustPlaceholder(
                                    modifier = Modifier.size(56.dp),
                                    shape = CircleShape,
                                    speckCount = 80,
                                    seedOffset = idx * 100
                                )
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    com.example.ui.effects.RainbowDustPlaceholder(
                                        modifier = Modifier
                                            .width(130.dp)
                                            .height(14.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        speckCount = 48,
                                        seedOffset = idx * 100 + 30
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    com.example.ui.effects.RainbowDustPlaceholder(
                                        modifier = Modifier
                                            .width(180.dp)
                                            .height(12.dp),
                                        shape = RoundedCornerShape(6.dp),
                                        speckCount = 56,
                                        seedOffset = idx * 100 + 60
                                    )
                                }
                            }
                        }
                    } else if (pagedChatUsers.isNotEmpty()) {
                        itemsIndexed(pagedChatUsers, key = { _, it -> it.id }, contentType = { _, _ -> "chat_user_row" }) { rowIdx, u ->
                            val isRowLocked = remember(lockedChatKeys, currentUserId, u.id) {
                                lockedChatKeys.contains(com.example.utils.InstagramFeaturesManager.chatPairKey(currentUserId, u.id))
                            }
                            val isConvCollapsed = collapsedConvIds[u.id] == true
                            androidx.compose.animation.AnimatedVisibility(
                                visible = !isConvCollapsed,
                                exit = shrinkVertically(animationSpec = tween(250)) + fadeOut(animationSpec = tween(150))
                            ) {
                                com.example.ui.effects.DustDissolveContainer(
                                    isDissolving = dissolvingConvIds.containsKey(u.id),
                                    staggerDelayMs = dissolvingConvIds[u.id] ?: 0L,
                                    fallbackArgb = 0xFF6366F1.toInt(),
                                    onDissolveAnimationStarted = {
                                        val stagger = dissolvingConvIds[u.id] ?: 0L
                                        scope.launch {
                                            kotlinx.coroutines.delay(150L + stagger)
                                            collapsedConvIds[u.id] = true
                                        }
                                    }
                                ) {
                                    val rowMeta = directRowMap[u.id]
                                    val isPinnedRow = inboxLists.pins.contains(u.id)
                                    @OptIn(ExperimentalFoundationApi::class)
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .combinedClickable(
                                                onClick = {
                                                    if (rowMeta != null && rowMeta.request) {
                                                        requestPreviewPair = u to rowMeta
                                                    } else {
                                                        openChatSafely(u)
                                                    }
                                                },
                                                onLongClick = { conversationPendingDelete = u }
                                            )
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Box {
                                            UserLiveAvatar(userId = u.id, avatarUrl = u.avatarUrl, size = 56.dp, onClick = {
                                                if (u.id.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(u.id.trim())}")
                                            })
                                            if (u.status == "online") {
                                                Box(
                                                    modifier = Modifier
                                                        .align(Alignment.BottomEnd)
                                                        .size(14.dp)
                                                        .background(Color(0xFF43D854), CircleShape)
                                                        .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(14.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = u.username,
                                                    color = MaterialTheme.colorScheme.onBackground,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 15.sp
                                                )
                                                if (u.isVerified) {
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    VerificationBadge(isVerified = true, badgeUrl = null, modifier = Modifier.size(14.dp))
                                                }
                                                if (isPinnedRow) {
                                                    Spacer(modifier = Modifier.width(4.dp))
                                                    Icon(
                                                        imageVector = Icons.Default.PushPin,
                                                        contentDescription = "Pinned",
                                                        tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.5f),
                                                        modifier = Modifier.size(12.dp)
                                                    )
                                                }
                                                // Real DM Flame Streak Counter Badge (only shown if real streak > 0)
                                                if (u.dmStreakCount > 0) {
                                                    Spacer(modifier = Modifier.width(6.dp))
                                                    Surface(
                                                        shape = RoundedCornerShape(10.dp),
                                                        color = Color(0xFFFF6D00).copy(alpha = 0.16f),
                                                        border = androidx.compose.foundation.BorderStroke(0.8.dp, Color(0xFFFF9100).copy(alpha = 0.45f))
                                                    ) {
                                                        Text(
                                                            text = "🔥 ${u.dmStreakCount}",
                                                            fontSize = 10.5.sp,
                                                            fontWeight = FontWeight.ExtraBold,
                                                            color = Color(0xFFFF6D00),
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.5.dp)
                                                        )
                                                    }
                                                }
                                            }
                                            Spacer(modifier = Modifier.height(3.dp))
                                            if (isRowLocked) {
                                                Text(
                                                    text = "🔒 Locked Chat • Tap to unlock",
                                                    color = Color(0xFF34D399),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1
                                                )
                                            } else if (u.liveActivityStatus.isNotBlank()) {
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Surface(
                                                        shape = RoundedCornerShape(8.dp),
                                                        color = Color(0xFF00E676).copy(alpha = 0.14f)
                                                    ) {
                                                        Text(
                                                            text = u.liveActivityStatus,
                                                            color = Color(0xFF00C853),
                                                            fontSize = 11.sp,
                                                            fontWeight = FontWeight.SemiBold,
                                                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                                        )
                                                    }
                                                }
                                            } else {
                                                val realSubtext = remember(rowMeta, u.status, u.lastSeen, u.bio, u.username, currentUserId) {
                                                    when {
                                                        rowMeta != null -> rowMeta.subtitle(currentUserId)
                                                        u.status == "online" -> "Active now"
                                                        u.lastSeen > 0L -> {
                                                            val diffMin = ((System.currentTimeMillis() - u.lastSeen) / 60_000L).coerceAtLeast(1L)
                                                            when {
                                                                diffMin < 60L -> "Active ${diffMin}m ago"
                                                                diffMin < 1440L -> "Active ${diffMin / 60L}h ago"
                                                                else -> "Active ${diffMin / 1440L}d ago"
                                                            }
                                                        }
                                                        u.bio.isNotBlank() -> u.bio
                                                        else -> "@${u.username.ifBlank { "user" }}"
                                                    }
                                                }
                                                Row(verticalAlignment = Alignment.CenterVertically) {
                                                    Text(
                                                        text = realSubtext,
                                                        color = if ((rowMeta?.unread ?: 0) > 0) MaterialTheme.colorScheme.onBackground else MaterialTheme.colorScheme.onBackground.copy(alpha = 0.55f),
                                                        fontWeight = if ((rowMeta?.unread ?: 0) > 0) FontWeight.SemiBold else FontWeight.Normal,
                                                        fontSize = 13.sp,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if ((rowMeta?.unread ?: 0) > 0) {
                                                        Spacer(modifier = Modifier.width(6.dp))
                                                        Box(
                                                            modifier = Modifier
                                                                .size(8.dp)
                                                                .clip(CircleShape)
                                                                .background(Color(0xFF0095F6))
                                                        )
                                                    }
                                                }
                                            }
                                        }
                                        IconButton(
                                            onClick = { openChatSafely(u) },
                                            modifier = Modifier.size(38.dp)
                                        ) {
                                            Icon(
                                                imageVector = Icons.Default.PhotoCamera,
                                                contentDescription = "Camera",
                                                tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    if (!isInitialInboxLoading && pagedSuggestedUsers.isNotEmpty() && selectedFilterPill == "All") {
                        item(key = "suggestions_header", contentType = "inbox_header") {
                            Spacer(modifier = Modifier.height(if (pagedChatUsers.isNotEmpty()) 12.dp else 4.dp))
                            Text(
                                if (pagedChatUsers.isEmpty()) "Messages" else "Suggestions",
                                color = MaterialTheme.colorScheme.onBackground,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 6.dp)
                            )
                        }
                        items(pagedSuggestedUsers, key = { "sug_${it.id}" }, contentType = { "suggested_user_row" }) { u ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable { openChatSafely(u) }
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box {
                                    UserLiveAvatar(userId = u.id, avatarUrl = u.avatarUrl, size = 56.dp, onClick = {
                                        if (u.id.isNotBlank()) onNavigate("profile/${android.net.Uri.encode(u.id.trim())}")
                                    })
                                    if (u.status == "online") {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .size(14.dp)
                                                .background(Color(0xFF43D854), CircleShape)
                                                .border(2.dp, MaterialTheme.colorScheme.background, CircleShape)
                                        )
                                    }
                                }
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Text(
                                            text = u.username,
                                            color = MaterialTheme.colorScheme.onBackground,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 15.sp
                                        )
                                        if (u.isVerified) {
                                            Spacer(modifier = Modifier.width(4.dp))
                                            VerificationBadge(isVerified = true, badgeUrl = null, modifier = Modifier.size(13.dp))
                                        }
                                        if (u.dmStreakCount > 0) {
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Surface(
                                                shape = RoundedCornerShape(10.dp),
                                                color = Color(0xFFFF6D00).copy(alpha = 0.14f)
                                            ) {
                                                Text(
                                                    text = "🔥 ${u.dmStreakCount}",
                                                    fontSize = 10.sp,
                                                    fontWeight = FontWeight.Bold,
                                                    color = Color(0xFFFF6D00),
                                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    val sugSubtext = remember(u.status, u.bio, u.displayName, u.username) {
                                        when {
                                            u.status == "online" -> "Active now"
                                            u.bio.isNotBlank() -> u.bio
                                            u.displayName.isNotBlank() -> u.displayName
                                            else -> "@${u.username.ifBlank { "user" }}"
                                        }
                                    }
                                    Text(
                                        text = sugSubtext,
                                        color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f),
                                        fontSize = 12.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                IconButton(
                                    onClick = { openChatSafely(u) },
                                    modifier = Modifier.size(38.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.PhotoCamera,
                                        contentDescription = "Camera",
                                        tint = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.65f),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }
                    } else if (!isInitialInboxLoading && filteredChatUsers.isEmpty() && suggestedUsers.isEmpty()) {
                        item(key = "inbox_empty", contentType = "inbox_empty") {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 48.dp),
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
                                            imageVector = Icons.Default.ChatBubbleOutline,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(12.dp))
                                    Text("No Conversations Yet", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = MaterialTheme.colorScheme.onBackground)
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Search a friend above to start chatting", fontSize = 13.sp, color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.6f))
                                }
                            }
                        }
                    }
                }
            }
        } else if (activeTab == 1) {
            // --- GROUPS TAB ---
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(16.dp)
            ) {
                // Top Header with Create Group button
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Group Chats",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp,
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "${userGroups.size} active groups",
                            fontSize = 12.sp,
                            color = Color.Gray
                        )
                    }
                    Button(
                        onClick = {
                            com.example.utils.SoundManager.playClickSound()
                            showGroupCreationDialog = true
                        },
                        shape = RoundedCornerShape(20.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.GroupAdd, contentDescription = null, modifier = Modifier.size(18.dp), tint = Color.White)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("New Group", fontWeight = FontWeight.Bold, color = Color.White)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                if (userGroups.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth(),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(80.dp)
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Groups,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(44.dp)
                                )
                            }
                            Spacer(modifier = Modifier.height(16.dp))
                            Text(
                                text = "No Groups Yet",
                                fontWeight = FontWeight.Bold,
                                fontSize = 18.sp,
                                color = MaterialTheme.colorScheme.onBackground
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Create a squad or community to chat, share media, run polls, and start video/audio calls with friends!",
                                fontSize = 13.sp,
                                color = Color.Gray,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(20.dp))
                            Button(
                                onClick = {
                                    com.example.utils.SoundManager.playClickSound()
                                    showGroupCreationDialog = true
                                },
                                shape = RoundedCornerShape(12.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52))
                            ) {
                                Icon(Icons.Default.Add, contentDescription = null)
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Create Your First Group", fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                } else {
                    val groupsNavBottomClearance = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding() + 20.dp
                    LazyColumn(
                        modifier = Modifier.weight(1f),
                        contentPadding = PaddingValues(bottom = groupsNavBottomClearance),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        itemsIndexed(userGroups, key = { index, grp -> "${grp.id}_$index" }) { _, grp ->
                            val isUserAdmin = grp.admins.contains(currentUserId)
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(14.dp))
                                    .clickable {
                                        com.example.utils.SoundManager.playClickSound()
                                        selectedGroupChat = grp
                                    },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                                )
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box {
                                        ChatUserAvatar(
                                            userId = grp.id,
                                            avatarUrl = grp.avatarUrl,
                                            username = grp.name,
                                            size = 52.dp
                                        )
                                        if (isUserAdmin) {
                                            Box(
                                                modifier = Modifier
                                                    .size(18.dp)
                                                    .align(Alignment.BottomEnd)
                                                    .clip(CircleShape)
                                                    .background(Color(0xFFFF9800)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    Icons.Default.Shield,
                                                    contentDescription = "Admin",
                                                    tint = Color.White,
                                                    modifier = Modifier.size(11.dp)
                                                )
                                            }
                                        }
                                    }

                                    Spacer(modifier = Modifier.width(14.dp))

                                    Column(modifier = Modifier.weight(1f)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Text(
                                                text = grp.name,
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 15.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Text(
                                                text = formatTime(grp.lastMessageTime),
                                                fontSize = 11.sp,
                                                color = Color.Gray
                                            )
                                        }

                                        Spacer(modifier = Modifier.height(4.dp))

                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween,
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            val snippet = if (grp.lastMessageSender.isNotEmpty() && grp.lastMessageSender != "System") {
                                                "${grp.lastMessageSender}: ${grp.lastMessage}"
                                            } else {
                                                grp.lastMessage.ifEmpty { "No messages yet" }
                                            }

                                            Text(
                                                text = snippet,
                                                fontSize = 13.sp,
                                                color = Color.Gray,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )

                                            Spacer(modifier = Modifier.width(8.dp))

                                            Text(
                                                text = "${grp.members.size} members",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.primary,
                                                fontWeight = FontWeight.Medium
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (activeTab == 3) {
            PublicChatScreen()
        }
        }
        
        storyMentionForPreview?.let { notif ->
            StoryMentionPreviewDialog(
                mediaUrl = notif.postThumbnail ?: "",
                textOverlay = notif.content.removePrefix("mentioned you in a story: ").trim('"', ' '),
                authorUsername = notif.username,
                authorAvatar = notif.avatarUrl,
                authorUid = notif.userId,
                storyId = notif.storyId ?: "",
                onDismiss = { storyMentionForPreview = null },
                onAddToStory = { mediaUrl, authorUsername, authorUid, textOverlay ->
                    storyMentionForPreview = null
                    storyMentionMediaUrl = mediaUrl
                    storyMentionAuthorUid = authorUid
                    storyMentionAuthorName = authorUsername
                    storyMentionText = "@$authorUsername"
                    showStoryCreator = true
                }
            )
        }

        if (showStoryCreator) {
            StoryCreatorDialog(
                onDismiss = {
                    showStoryCreator = false
                    storyMentionMediaUrl = null
                    storyMentionAuthorUid = null
                    storyMentionAuthorName = null
                    storyMentionText = ""
                },
                initialMediaUri = storyMentionMediaUrl?.let { android.net.Uri.parse(it) },
                repostVideoUrl = storyMentionMediaUrl,
                mentionedUserId = storyMentionAuthorUid,
                mentionedUsername = storyMentionAuthorName,
                initialText = storyMentionText,
                isReback = storyMentionMediaUrl != null
            )
        }
        
        // Fullscreen Direct Chat Sheet / Window
        selectedChatUser?.let { chatUser ->
            ChatWindow(
                currentUserId = currentUserId,
                otherUser = chatUser,
                videos = videos,
                onDismiss = { selectedChatUser = null },
                onNavigateToHome = onNavigateToHome,
                onNavigate = onNavigate
            )
        }

        // Fullscreen Group Chat Screen
        selectedGroupChat?.let { grp ->
            GroupChatScreen(
                initialGroup = grp,
                currentUserId = currentUserId,
                currentUserName = currentUserName,
                currentUserAvatar = currentUserAvatar,
                allUsers = allUsers,
                onDismiss = { selectedGroupChat = null },
                onStartDirectChat = { target ->
                    selectedGroupChat = null
                    selectedChatUser = target
                },
                onViewProfile = { uid ->
                    onNavigate("profile/$uid")
                }
            )
        }

        // Group Creation Wizard Dialog
        if (showGroupCreationDialog) {
            GroupCreationDialog(
                currentUserId = currentUserId,
                currentUserName = currentUserName,
                availableUsers = allUsers,
                onDismiss = { showGroupCreationDialog = false },
                onGroupCreated = { newGroupId ->
                    showGroupCreationDialog = false
                    selectedGroupChat = com.example.model.GroupChat(
                        id = newGroupId,
                        name = "New Group",
                        members = listOf(currentUserId)
                    )
                }
            )
        }

        if (showNewMessageSheet) {
            NewMessageSheet(
                users = allUsers,
                owner = currentUserId,
                dismiss = { showNewMessageSheet = false },
                choose = { chosen ->
                    showNewMessageSheet = false
                    openChatSafely(chosen)
                }
            )
        }

        requestPreviewPair?.let { (peerUser, directRow) ->
            RequestPreview(
                owner = currentUserId,
                row = directRow,
                name = peerUser.username,
                dismiss = { requestPreviewPair = null }
            )
        }
    }
}

@Composable
fun ChatWindow(
    currentUserId: String,
    otherUser: com.example.model.User,
    videos: List<com.example.model.Video>,
    onDismiss: () -> Unit,
    onNavigateToHome: () -> Unit,
    onNavigate: (String) -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var messages by remember { mutableStateOf(listOf<com.example.model.MessageEntity>()) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(currentUserId, otherUser.id) {
        var previousCount = 0
        com.example.model.RepositoryManager.socialRepository.getChatMessages(currentUserId, otherUser.id).collect { newMessages ->
            if (previousCount > 0 && newMessages.size > previousCount) {
                val latest = newMessages.lastOrNull()
                if (latest != null && latest.senderId == otherUser.id) {
                    com.example.utils.MessengerSoundManager.onIncomingMessageReceived(
                        context = context,
                        messageId = latest.id,
                        senderId = latest.senderId,
                        isCurrentlyInChat = true
                    )
                }
            }
            previousCount = newMessages.size
            messages = newMessages
        }
    }

    val inboxPolicyState = inboxPolicy(currentUserId)
    val allowReceipts = receiptSetting(currentUserId)

    LaunchedEffect(messages, allowReceipts, inboxPolicyState) {
        if (messages.isNotEmpty()) {
            val latestTs = messages.maxOf { it.timestamp }
            rememberLocalRead(context, currentUserId, otherUser.id, latestTs)
            if (allowReceipts != false && !inboxPolicyState.privateChats.contains(otherUser.id)) {
                com.example.model.RepositoryManager.socialRepository.markMessagesAsRead(currentUserId, otherUser.id, messages)
            }
        }
    }

    FlagshipChatWindow(
        currentUserId = currentUserId,
        otherUser = otherUser,
        messages = messages,
        onNavigateRoute = onNavigate,
        onSendMessage = { text, mediaType, mediaUrl, videoDuration, replyToId, replyToText, thumbnailUrl ->
            scope.launch {
                try {
                    com.example.model.RepositoryManager.socialRepository.sendMessage(
                        senderId = currentUserId,
                        receiverId = otherUser.id,
                        message = text,
                        mediaType = mediaType,
                        mediaUrl = mediaUrl,
                        thumbnailUrl = thumbnailUrl,
                        videoDurationSeconds = videoDuration,
                        replyToId = replyToId,
                        replyToText = replyToText
                    )
                    // Play subtle outgoing sent sound immediately upon verified server save
                    com.example.utils.MessengerSoundManager.playMessageSentSound(context)
                } catch (e: Exception) {
                    android.widget.Toast.makeText(context, "Failed to send message", android.widget.Toast.LENGTH_SHORT).show()
                }
            }
        },
        onDismiss = onDismiss,
        onCallClick = { isVideo ->
            GlobalCallManager.initiateCall(
                context = context,
                peerId = otherUser.id,
                peerUsername = otherUser.username.ifEmpty { "User" },
                peerDisplayName = otherUser.displayName.ifEmpty { otherUser.username.ifEmpty { "User" } },
                peerAvatarUrl = otherUser.avatarUrl,
                isVideo = isVideo
            )
        },
        onOpenReel = { reelId ->
            GlobalState.targetVideoId.value = reelId
            onNavigate("reels")
        },
        onViewProfile = { uid ->
            if (uid.isNotBlank()) {
                onDismiss()
                onNavigate("profile/${android.net.Uri.encode(uid.trim())}")
            }
        }
    )
}
