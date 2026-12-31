package com.example.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.automirrored.filled.Reply
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.model.MessageEntity
import com.example.model.RepositoryManager
import com.example.model.User
import com.example.model.visiblePresence
import com.example.repository.MediaRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import com.example.utils.bounceClick
import java.text.SimpleDateFormat
import java.util.*

data class PendingUpload(
    val id: String,
    val uri: Uri,
    val isVideo: Boolean,
    val caption: String,
    val replyToId: String?,
    val replyToText: String?
)

@Composable
fun ChatUserAvatar(
    userId: String,
    avatarUrl: String?,
    username: String,
    displayName: String = "",
    size: androidx.compose.ui.unit.Dp,
    modifier: Modifier = Modifier,
    onOpenProfile: (() -> Unit)? = null,
    enableStoryTap: Boolean = true
) {
    com.example.ui.components.StoryAvatar(
        userId = userId,
        size = size,
        avatarUrl = avatarUrl,
        username = username,
        displayName = displayName,
        enableStoryTap = enableStoryTap,
        onOpenProfile = onOpenProfile,
        modifier = modifier
    )
}

private fun formatChatActiveSubtitle(status: String, lastSeenMs: Long): String {
    if (status.equals("online", ignoreCase = true)) return "Active now"
    if (lastSeenMs <= 0L) return "Offline"
    val diffMin = ((System.currentTimeMillis() - lastSeenMs).coerceAtLeast(0L) / 60_000L)
    return when {
        diffMin < 1L -> "Active just now"
        diffMin < 60L -> "Active ${diffMin}m ago"
        diffMin < 1440L -> "Active ${diffMin / 60L}h ago"
        diffMin < 2880L -> "Active yesterday"
        else -> "Active ${diffMin / 1440L}d ago"
    }
}

internal data class SharedChatMediaMatch(
    val postId: String?,
    val mediaType: String
)

internal fun extractSharedChatMedia(message: MessageEntity): SharedChatMediaMatch? {
    val rawText = ChatUpgradeCatalog.stripSystemTags(message.message).trim()
    val explicitId = message.sharedVideoId?.trim()?.ifEmpty { null }
    val explicitType = message.mediaType?.trim()?.lowercase().orEmpty()

    if (explicitType == "shared_story" || explicitType == "story") {
        val storyId = explicitId ?: extractSharedMediaIdFromText(rawText)
        return SharedChatMediaMatch(postId = storyId, mediaType = "story")
    }
    if (explicitType == "shared_profile" || explicitType == "profile") {
        val profileId = explicitId ?: extractSharedMediaIdFromText(rawText)
        return SharedChatMediaMatch(postId = profileId, mediaType = "profile")
    }
    if (explicitId != null || explicitType == "shared_reel" || explicitType == "shared_post" || explicitType == "shared_photo") {
        val inferredType = if (explicitType == "shared_post" || explicitType == "shared_photo") "image" else "video"
        return SharedChatMediaMatch(
            postId = explicitId ?: extractSharedMediaIdFromText(rawText),
            mediaType = inferredType
        )
    }

    // Parse any embedded canonical deep link using SocialDeepLinkParser
    val urlMatch = Regex("""(?:https?|socialindia|story|stories|reel|reels|post|posts)://[^\s]+""", RegexOption.IGNORE_CASE)
        .find(rawText)?.value
    if (urlMatch != null) {
        when (val parsed = com.example.utils.SocialDeepLinkParser.parse(urlMatch)) {
            is com.example.utils.SocialDeepLinkTarget.Story ->
                return SharedChatMediaMatch(postId = parsed.id, mediaType = "story")
            is com.example.utils.SocialDeepLinkTarget.Reel ->
                return SharedChatMediaMatch(postId = parsed.id, mediaType = "video")
            is com.example.utils.SocialDeepLinkTarget.Post ->
                return SharedChatMediaMatch(postId = parsed.id, mediaType = "image")
            is com.example.utils.SocialDeepLinkTarget.ProfileId ->
                return SharedChatMediaMatch(postId = parsed.userId, mediaType = "profile")
            is com.example.utils.SocialDeepLinkTarget.ProfileUsername ->
                return SharedChatMediaMatch(postId = parsed.username, mediaType = "profile")
            else -> Unit
        }
    }

    val lower = rawText.lowercase()
    val hasSharedLabel = lower.startsWith("shared a story") ||
        lower.startsWith("shared story") ||
        lower.startsWith("shared a reel") ||
        lower.startsWith("shared reel") ||
        lower.startsWith("shared a post") ||
        lower.startsWith("shared post")
    if (!hasSharedLabel) return null

    val extractedId = extractSharedMediaIdFromText(rawText)
    val mediaType = when {
        lower.contains("story") -> "story"
        lower.contains("post") -> "image"
        else -> "video"
    }
    return SharedChatMediaMatch(postId = extractedId, mediaType = mediaType)
}

internal fun extractSharedMediaIdFromText(text: String): String? {
    val cleanToken: (String) -> String? = { raw ->
        raw.substringBefore("&")
            .substringBefore("#")
            .substringBefore("?")
            .trimEnd('/', '.', ',', ')', ']')
            .trim()
            .ifBlank { null }
    }
    Regex("""(?:reels|post|story|stories)://([A-Za-z0-9_-]+)""", RegexOption.IGNORE_CASE)
        .find(text)?.groupValues?.getOrNull(1)?.let { return cleanToken(it) }
    Regex("""socialindia://(?:reel|reels|video|post|p|story|stories|profile|u)/([A-Za-z0-9_.-]+)""", RegexOption.IGNORE_CASE)
        .find(text)?.groupValues?.getOrNull(1)?.let { return cleanToken(it) }
    Regex("""[?&](?:story|video|reel|v|videoId|post|u|profile)=([A-Za-z0-9_.-]+)""", RegexOption.IGNORE_CASE)
        .find(text)?.groupValues?.getOrNull(1)?.let { return cleanToken(it) }
    Regex("""https?://(?:socialindia[^\s/]*|upload\.app/socialindia)/(?:story|stories|reel|reels|video|videos|post|posts|p|u|profile)/([A-Za-z0-9_.-]+)""", RegexOption.IGNORE_CASE)
        .find(text)?.groupValues?.getOrNull(1)?.let { return cleanToken(it) }
    return null
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FlagshipChatWindow(
    currentUserId: String,
    otherUser: User,
    messages: List<MessageEntity>,
    onSendMessage: (text: String, mediaType: String?, mediaUrl: String?, videoDuration: Int, replyToId: String?, replyToText: String?, thumbnailUrl: String?) -> Unit,
    onDismiss: () -> Unit,
    onCallClick: (Boolean) -> Unit,
    onOpenReel: (String) -> Unit = {},
    onViewProfile: (String) -> Unit = {},
    onNavigateRoute: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val mediaRepo = remember { MediaRepository(context) }
    var resolvedOtherUser by remember(otherUser.id) { mutableStateOf(otherUser) }
    LaunchedEffect(otherUser) {
        if (resolvedOtherUser.id != otherUser.id) {
            resolvedOtherUser = otherUser
        } else {
            val bestAvatar = otherUser.avatarUrl.takeIf {
                it.isNotBlank() && !it.contains("ui-avatars.com", ignoreCase = true)
            }
            if (resolvedOtherUser.avatarUrl.isBlank() && !bestAvatar.isNullOrBlank()) {
                resolvedOtherUser = resolvedOtherUser.copy(avatarUrl = bestAvatar)
            }
        }
    }
    DisposableEffect(otherUser.id) {
        val uid = otherUser.id.trim()
        if (uid.isBlank()) {
            onDispose { }
        } else {
            val registration = RepositoryManager.firestore.collection("users").document(uid)
                .addSnapshotListener { doc, _ ->
                    if (doc != null && doc.exists()) {
                        val rawAvatar = listOfNotNull(
                            doc.getString("avatarUrl"),
                            doc.getString("profilePicUrl"),
                            doc.getString("avatar_url"),
                            doc.getString("photoUrl"),
                            doc.getString("profileImageUrl")
                        ).firstOrNull {
                            it.isNotBlank() && !it.contains("ui-avatars.com", ignoreCase = true)
                        } ?: resolvedOtherUser.avatarUrl.takeIf {
                            it.isNotBlank() && !it.contains("ui-avatars.com", ignoreCase = true)
                        }.orEmpty()
                        val resolvedAvatar = if (rawAvatar.isNotBlank()) {
                            com.example.utils.MediaResolver.resolveImageUrl(rawAvatar).ifBlank { rawAvatar }
                        } else ""
                        resolvedOtherUser = resolvedOtherUser.copy(
                            username = doc.getString("username")?.ifBlank { null } ?: resolvedOtherUser.username,
                            displayName = doc.getString("displayName")?.ifBlank { null } ?: resolvedOtherUser.displayName,
                            bio = doc.getString("bio")?.ifBlank { null } ?: resolvedOtherUser.bio,
                            avatarUrl = resolvedAvatar,
                            isVerified = doc.getBoolean("isVerified") ?: resolvedOtherUser.isVerified,
                            verificationStatus = doc.getString("verificationStatus") ?: resolvedOtherUser.verificationStatus,
                            verificationBadgeUrl = doc.getString("verificationBadgeUrl") ?: resolvedOtherUser.verificationBadgeUrl,
                            status = doc.visiblePresence().status,
                            lastSeen = com.example.utils.coerceTimestampMillis(doc.get("lastSeen")) ?: resolvedOtherUser.lastSeen
                        )
                    }
                }
            onDispose {
                registration.remove()
            }
        }
    }

    BackHandler(onBack = onDismiss)

    val chatDraft = remember(currentUserId, otherUser.id) {
        ChatDraft(context, currentUserId, otherUser.id)
    }
    var messageText by remember(currentUserId, otherUser.id) { mutableStateOf(chatDraft.read()) }
    LaunchedEffect(messageText, chatDraft) {
        kotlinx.coroutines.delay(250L)
        chatDraft.write(messageText)
    }
    DisposableEffect(chatDraft) {
        onDispose {
            chatDraft.write(messageText)
        }
    }
    val personalChatState = rememberPersonalChat(currentUserId, otherUser.id, "")
    var showScheduleMessagesDialog by remember { mutableStateOf(false) }
    var showAliasDialog by remember { mutableStateOf(false) }
    var showQuickReactionDialog by remember { mutableStateOf(false) }
    var quickReactionEmoji by remember(currentUserId, otherUser.id) {
        mutableStateOf(ChatQuickReactionStore.get(context, currentUserId, otherUser.id))
    }
    var offlineOutboxItems by remember(currentUserId, otherUser.id) {
        mutableStateOf(OfflineDmOutboxStore.loadForChat(context, currentUserId, otherUser.id))
    }
    val isDeviceOnline by com.example.utils.NetworkMonitor.isOnline.collectAsStateWithLifecycle()
    LaunchedEffect(isDeviceOnline, offlineOutboxItems.size) {
        if (isDeviceOnline && offlineOutboxItems.isNotEmpty()) {
            val pending = offlineOutboxItems.toList()
            pending.forEach { queued ->
                try {
                    onSendMessage(
                        queued.text,
                        null,
                        null,
                        0,
                        queued.replyToId,
                        queued.replyToText,
                        null
                    )
                    offlineOutboxItems = OfflineDmOutboxStore.remove(context, queued.id, currentUserId, otherUser.id)
                } catch (_: Throwable) {
                    offlineOutboxItems = OfflineDmOutboxStore.markFailed(context, queued.id, true, currentUserId, otherUser.id)
                }
            }
        }
    }
    val listState = rememberLazyListState()

    // Attach menu sheet state
    var showAttachSheet by remember { mutableStateOf(false) }
    var showSocialMediaPicker by remember { mutableStateOf(false) }

    // Media selected for preview dialog
    var previewMediaUri by remember { mutableStateOf<Uri?>(null) }
    var previewIsVideo by remember { mutableStateOf(false) }
    var showGiftBoxWrapDialog by remember { mutableStateOf(false) }
    var showDrawAnywhereOverlay by remember { mutableStateOf(false) }
    var showMessageEffectsSheet by remember { mutableStateOf(false) }
    var showMessageCameraOverlay by remember { mutableStateOf(false) }
    var isSelectionMode by remember { mutableStateOf(false) }
    val selectedMessageIds = remember { mutableStateListOf<String>() }
    var showBulkDeleteConfirm by remember { mutableStateOf(false) }
    var lastUndoDeleteBatch by remember { mutableStateOf<List<String>>(emptyList()) }
    var hideAllOverlaysForSession by remember { mutableStateOf(false) }
    var showHideAllConfirm by remember { mutableStateOf(false) }
    var showMusicPicker by remember { mutableStateOf(false) }
    var showLocationShareDialog by remember { mutableStateOf(false) }
    var showCreatePollDialog by remember { mutableStateOf(false) }
    var pendingLocationLiveMinutes by remember { mutableIntStateOf(-1) }
    var isFetchingLocation by remember { mutableStateOf(false) }

    var cutoutSourceUri by remember { mutableStateOf<Uri?>(null) }
    val cutoutPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        if (uri != null) {
            cutoutSourceUri = uri
        }
    }

    // Full-screen viewer states
    var fullScreenPhotoUrl by remember { mutableStateOf<String?>(null) }
    var fullScreenPhotoSubtitle by remember { mutableStateOf<String?>(null) }
    var fullScreenVideoUrl by remember { mutableStateOf<String?>(null) }
    var fullScreenVideoSubtitle by remember { mutableStateOf<String?>(null) }

    // Uploading states
    var isUploading by remember { mutableStateOf(false) }
    var uploadProgress by remember { mutableIntStateOf(0) }
    var uploadStatusText by remember { mutableStateOf("") }

    // Replying state
    var replyingToMessage by remember { mutableStateOf<MessageEntity?>(null) }

    val sendResolvedLocation: (Int) -> Unit = { liveMinutes ->
        isFetchingLocation = true
        val sendWithCoords: (Double, Double) -> Unit = { lat, lon ->
            isFetchingLocation = false
            val payload = com.example.utils.SocialDeepLinkParser.formatChatLocationPayload(lat, lon, liveMinutes)
            val label = if (liveMinutes > 0) "Live location ($liveMinutes min)" else "Current location"
            val rep = replyingToMessage
            replyingToMessage = null
            onSendMessage(label, "location", payload, liveMinutes, rep?.id, rep?.message?.ifEmpty { rep.mediaType }, null)
            Toast.makeText(context, if (liveMinutes > 0) "Sharing live location for ${liveMinutes}m" else "Location sent", Toast.LENGTH_SHORT).show()
        }
        try {
            val fused = com.google.android.gms.location.LocationServices.getFusedLocationProviderClient(context)
            fused.lastLocation
                .addOnSuccessListener { loc ->
                    if (loc != null) {
                        sendWithCoords(loc.latitude, loc.longitude)
                    } else {
                        try {
                            val lm = context.getSystemService(android.content.Context.LOCATION_SERVICE) as? android.location.LocationManager
                            val fallback = lm?.getLastKnownLocation(android.location.LocationManager.GPS_PROVIDER)
                                ?: lm?.getLastKnownLocation(android.location.LocationManager.NETWORK_PROVIDER)
                                ?: lm?.getLastKnownLocation(android.location.LocationManager.PASSIVE_PROVIDER)
                            if (fallback != null) {
                                sendWithCoords(fallback.latitude, fallback.longitude)
                            } else {
                                isFetchingLocation = false
                                Toast.makeText(context, "Unable to detect GPS location. Enable Location and try again.", Toast.LENGTH_LONG).show()
                            }
                        } catch (_: SecurityException) {
                            isFetchingLocation = false
                            Toast.makeText(context, "Location permission required", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                .addOnFailureListener {
                    isFetchingLocation = false
                    Toast.makeText(context, "Could not fetch location. Please try again.", Toast.LENGTH_SHORT).show()
                }
        } catch (_: SecurityException) {
            isFetchingLocation = false
            Toast.makeText(context, "Location permission required", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            isFetchingLocation = false
            Toast.makeText(context, e.localizedMessage ?: "Location unavailable", Toast.LENGTH_SHORT).show()
        }
    }

    val locationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        val granted = grants[android.Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            grants[android.Manifest.permission.ACCESS_COARSE_LOCATION] == true
        if (granted && pendingLocationLiveMinutes >= 0) {
            sendResolvedLocation(pendingLocationLiveMinutes)
        } else if (!granted) {
            Toast.makeText(context, "Location permission denied", Toast.LENGTH_SHORT).show()
        }
        pendingLocationLiveMinutes = -1
    }

    val requestAndSendLocation: (Int) -> Unit = { liveMinutes ->
        val fineGranted = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_FINE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        val coarseGranted = androidx.core.content.ContextCompat.checkSelfPermission(
            context, android.Manifest.permission.ACCESS_COARSE_LOCATION
        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
        if (fineGranted || coarseGranted) {
            sendResolvedLocation(liveMinutes)
        } else {
            pendingLocationLiveMinutes = liveMinutes
            locationPermissionLauncher.launch(
                arrayOf(
                    android.Manifest.permission.ACCESS_FINE_LOCATION,
                    android.Manifest.permission.ACCESS_COARSE_LOCATION
                )
            )
        }
    }

    // Direct Chat Typing state
    val isOtherUserTyping by remember(currentUserId, otherUser.id) {
        RepositoryManager.socialRepository.getDirectChatTypingStatus(currentUserId, otherUser.id)
    }.collectAsState(initial = false)

    var typingJob by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }

    LaunchedEffect(messageText) {
        if (currentUserId.isNotEmpty() && otherUser.id.isNotEmpty()) {
            typingJob?.cancel()
            if (messageText.isNotBlank()) {
                RepositoryManager.socialRepository.setDirectChatTypingStatus(currentUserId, otherUser.id, true)
                typingJob = scope.launch {
                    kotlinx.coroutines.delay(4000)
                    RepositoryManager.socialRepository.setDirectChatTypingStatus(currentUserId, otherUser.id, false)
                }
            } else {
                RepositoryManager.socialRepository.setDirectChatTypingStatus(currentUserId, otherUser.id, false)
            }
        }
    }

    DisposableEffect(currentUserId, otherUser.id) {
        onDispose {
            typingJob?.cancel()
            scope.launch {
                RepositoryManager.socialRepository.setDirectChatTypingStatus(currentUserId, otherUser.id, false)
            }
        }
    }

    // Local pending / failed uploads list
    val localPendingUploads = remember { mutableStateListOf<PendingUpload>() }
    val failedUploads = remember { mutableStateListOf<PendingUpload>() }

    // Photo & Video pickers
    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            previewMediaUri = uri
            previewIsVideo = false
        }
    }

    val videoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri: Uri? ->
        if (uri != null) {
            previewMediaUri = uri
            previewIsVideo = true
        }
    }

    val cameraPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicturePreview()
    ) { bitmap ->
        if (bitmap != null) {
            try {
                val file = java.io.File(context.cacheDir, "camera_${System.currentTimeMillis()}.jpg")
                java.io.FileOutputStream(file).use { out ->
                    bitmap.compress(android.graphics.Bitmap.CompressFormat.JPEG, 90, out)
                }
                previewMediaUri = Uri.fromFile(file)
                previewIsVideo = false
            } catch (e: Exception) {
                Toast.makeText(context, "Failed to capture photo", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // Voice Recorder state and permission
    val voiceRecorder = remember { com.example.utils.VoiceRecorderHelper(context) }
    val isRecordingVoice by voiceRecorder.isRecording.collectAsState()
    val recordingDurationSeconds by voiceRecorder.recordingDurationSeconds.collectAsState()

    DisposableEffect(Unit) {
        onDispose {
            voiceRecorder.release()
        }
    }

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            voiceRecorder.startRecording()
        } else {
            Toast.makeText(context, "Microphone permission required for voice notes", Toast.LENGTH_SHORT).show()
        }
    }

    // Function to trigger upload and send
    fun startUpload(pending: PendingUpload) {
        scope.launch {
            isUploading = true
            uploadProgress = 10
            uploadStatusText = if (pending.isVideo) "Uploading video..." else "Uploading photo..."
            failedUploads.remove(pending)
            if (!localPendingUploads.contains(pending)) {
                localPendingUploads.add(pending)
            }

            val uploadedUrl = try {
                mediaRepo.uploadMedia(pending.uri) { progress ->
                    uploadProgress = progress
                }
            } catch (e: Exception) {
                null
            }

            isUploading = false
            localPendingUploads.remove(pending)

            if (!uploadedUrl.isNullOrEmpty()) {
                val duration = if (pending.isVideo) {
                    getVideoDurationSeconds(context, pending.uri)
                } else 0

                val mediaType = if (pending.isVideo) "video" else "image"
                val defaultText = if (pending.isVideo) "🎥 Video" else "📷 Photo"
                val textToSend = pending.caption.ifEmpty { defaultText }

                onSendMessage(
                    textToSend,
                    mediaType,
                    uploadedUrl,
                    duration,
                    pending.replyToId,
                    pending.replyToText,
                    null
                )
            } else {
                failedUploads.add(pending)
                Toast.makeText(context, "Failed to upload media. Tap Retry to try again.", Toast.LENGTH_LONG).show()
            }
        }
    }

    // Synced Chat Upgrades: Theme, Vanish Mode & Voice Changer Filter
    val chatUpgradePrefs by remember(currentUserId, otherUser.id) {
        com.example.repository.ProCreatorSuiteRepository.observeChatUpgradePrefs(currentUserId, otherUser.id)
    }.collectAsState(initial = com.example.model.ChatUpgradePrefs())
    var isVanishModeActive by remember { mutableStateOf(false) }
    LaunchedEffect(chatUpgradePrefs.vanishModeEnabled) {
        isVanishModeActive = chatUpgradePrefs.vanishModeEnabled
    }
    var showChatStudioSheet by remember { mutableStateOf(false) }
    var showFullWatchPartyDialog by remember { mutableStateOf(false) }
    var showInChatSearch by remember { mutableStateOf(false) }
    var inChatSearchQuery by remember { mutableStateOf("") }
    var showSharedMediaSheet by remember { mutableStateOf(false) }
    var forwardingMessage by remember { mutableStateOf<MessageEntity?>(null) }

    LaunchedEffect(Unit) {
        com.example.utils.InstagramFeaturesManager.ensureInitialized(context)
    }
    val lockedChatKeys by com.example.utils.InstagramFeaturesManager.lockedChatKeysFlow.collectAsState()
    val isChatLocked = remember(lockedChatKeys, currentUserId, otherUser.id) {
        lockedChatKeys.contains(com.example.utils.InstagramFeaturesManager.chatPairKey(currentUserId, otherUser.id))
    }
    val chatWordFilterEnabled by com.example.utils.InstagramFeaturesManager.chatWordFilterEnabledFlow.collectAsState()
    val privacyControls by remember(currentUserId) {
        if (currentUserId.isNotBlank()) com.example.repository.FlagshipFeaturesRepository.listenPrivacyControls(currentUserId)
        else kotlinx.coroutines.flow.flowOf(com.example.model.PrivacyControlsData())
    }.collectAsState(initial = com.example.model.PrivacyControlsData())
    val effectiveWordFilterActive = chatWordFilterEnabled && (privacyControls.filterOffensiveComments || privacyControls.customBlockedWords.isNotEmpty())

    val displayedMessages = remember(messages, inChatSearchQuery, showInChatSearch, effectiveWordFilterActive, privacyControls.customBlockedWords, currentUserId) {
        if (!showInChatSearch || inChatSearchQuery.isBlank()) messages
        else {
            val q = inChatSearchQuery.trim()
            messages.filter { msg ->
                val isFiltered = msg.senderId != currentUserId &&
                    effectiveWordFilterActive &&
                    com.example.utils.InstagramFeaturesManager.matchFilteredChatMessage(
                        rawText = msg.message,
                        customBlockedWords = privacyControls.customBlockedWords,
                        includeBuiltInAbuse = privacyControls.filterOffensiveComments
                    ) != null
                !msg.isDeleted &&
                    !isFiltered &&
                    ChatUpgradeCatalog.stripSystemTags(msg.message).contains(q, ignoreCase = true)
            }
        }
    }
    val activeChatTheme = remember(chatUpgradePrefs.themeId) {
        ChatUpgradeCatalog.resolveTheme(chatUpgradePrefs.themeId)
    }
    val activeVoiceFilter = remember(chatUpgradePrefs.voiceFilterId) {
        ChatUpgradeCatalog.resolveVoiceFilter(chatUpgradePrefs.voiceFilterId)
    }

    // Auto-purge Vanish Mode messages when leaving chat while Vanish Mode was active
    DisposableEffect(currentUserId, otherUser.id, isVanishModeActive) {
        onDispose {
            if (isVanishModeActive) {
                scope.launch {
                    com.example.repository.ProCreatorSuiteRepository.purgeVanishMessagesForChat(currentUserId, otherUser.id)
                }
            }
        }
    }

    var disappearingMediaMode by remember { mutableStateOf("Keep in Chat") } // "View Once", "Allow Replay", "Keep in Chat"
    var isSpoilerModeActive by remember { mutableStateOf(false) }

    val totalCount = messages.size + localPendingUploads.size + failedUploads.size + (if (isOtherUserTyping) 1 else 0)
    LaunchedEffect(totalCount) {
        if (totalCount > 0) {
            listState.animateScrollToItem(totalCount - 1)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .then(
                if (isVanishModeActive) {
                    Modifier.background(Color(0xFF0A0A12))
                } else if (activeChatTheme.id != "default") {
                    Modifier.background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(activeChatTheme.bgTop, activeChatTheme.bgBottom)
                        )
                    )
                } else {
                    Modifier.background(MaterialTheme.colorScheme.background)
                }
            )
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        // Top App Bar
        var showChatUserInfoDialog by remember { mutableStateOf(false) }
        if (showChatUserInfoDialog) {
            AlertDialog(
                onDismissRequest = { showChatUserInfoDialog = false },
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        ChatUserAvatar(
                            userId = resolvedOtherUser.id,
                            avatarUrl = resolvedOtherUser.avatarUrl,
                            username = resolvedOtherUser.username,
                            displayName = resolvedOtherUser.displayName,
                            size = 46.dp
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Column {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(resolvedOtherUser.username, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                                if (resolvedOtherUser.isVerified || resolvedOtherUser.verificationStatus == "approved" || resolvedOtherUser.verificationStatus == com.example.model.VerificationStatus.VERIFIED_ACTIVE) {
                                    Spacer(modifier = Modifier.width(4.dp))
                                    VerificationBadge(user = resolvedOtherUser, modifier = Modifier.size(15.dp), showDialogOnClick = false)
                                }
                            }
                            Text(
                                text = formatChatActiveSubtitle(resolvedOtherUser.status, resolvedOtherUser.lastSeen),
                                fontSize = 12.sp,
                                color = if (resolvedOtherUser.status == "online") Color(0xFF4CAF50) else Color.Gray
                            )
                        }
                    }
                },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        if (resolvedOtherUser.bio.isNotBlank()) {
                            Text(resolvedOtherUser.bio, fontSize = 13.5.sp)
                        }
                        Button(
                            onClick = {
                                showChatUserInfoDialog = false
                                onViewProfile(resolvedOtherUser.id)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Default.Person, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("View Profile", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            OutlinedButton(
                                onClick = {
                                    showChatUserInfoDialog = false
                                    onCallClick(false)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Call, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Audio", fontSize = 12.sp)
                            }
                            OutlinedButton(
                                onClick = {
                                    showChatUserInfoDialog = false
                                    onCallClick(true)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(Icons.Default.Videocam, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("Video", fontSize = 12.sp)
                            }
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { showChatUserInfoDialog = false }) { Text("Close") }
                }
            )
        }
        var showHeaderOverflowMenu by remember { mutableStateOf(false) }
        var showClearChatConfirm by remember { mutableStateOf(false) }
        val dissolvingMessageStaggers = remember { mutableStateMapOf<String, Long>() }
        val collapsedMessageIds = remember { mutableStateMapOf<String, Boolean>() }
        val activeStatusText = remember(isVanishModeActive, isOtherUserTyping, resolvedOtherUser.status, resolvedOtherUser.lastSeen) {
            when {
                isVanishModeActive -> "Vanish Mode • Disappearing messages"
                isOtherUserTyping -> "typing..."
                else -> formatChatActiveSubtitle(resolvedOtherUser.status, resolvedOtherUser.lastSeen)
            }
        }
        TopAppBar(
            windowInsets = WindowInsets(0, 0, 0, 0),
            title = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .bounceClick()
                        .clickable {
                            if (resolvedOtherUser.id.isNotBlank()) {
                                onViewProfile(resolvedOtherUser.id)
                            } else {
                                showChatUserInfoDialog = true
                            }
                        }
                ) {
                    Box {
                        ChatUserAvatar(
                            userId = resolvedOtherUser.id,
                            avatarUrl = resolvedOtherUser.avatarUrl,
                            username = resolvedOtherUser.username,
                            displayName = resolvedOtherUser.displayName,
                            size = 36.dp
                        )
                        if (resolvedOtherUser.status == "online") {
                            Box(
                                modifier = Modifier
                                    .size(11.dp)
                                    .align(Alignment.BottomEnd)
                                    .clip(CircleShape)
                                    .background(Color(0xFF4CAF50))
                                    .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape)
                            )
                        }
                    }
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = resolvedOtherUser.username,
                                fontWeight = FontWeight.Bold,
                                fontSize = 15.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                color = if (isVanishModeActive) Color.White else MaterialTheme.colorScheme.onSurface
                            )
                            if (resolvedOtherUser.isVerified || resolvedOtherUser.verificationStatus == "approved" || resolvedOtherUser.verificationStatus == com.example.model.VerificationStatus.VERIFIED_ACTIVE) {
                                Spacer(modifier = Modifier.width(4.dp))
                                VerificationBadge(
                                    user = resolvedOtherUser,
                                    modifier = Modifier.size(14.dp),
                                    showDialogOnClick = true
                                )
                            }
                        }
                        Text(
                            text = activeStatusText,
                            color = if (isVanishModeActive) Color(0xFFB388FF)
                            else if (isOtherUserTyping) MaterialTheme.colorScheme.primary
                            else if (resolvedOtherUser.status == "online") Color(0xFF4CAF50)
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.72f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            fontWeight = if (isOtherUserTyping || isVanishModeActive) FontWeight.Bold else FontWeight.Normal
                        )
                    }
                }
            },
            navigationIcon = {
                IconButton(onClick = onDismiss) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = if (isVanishModeActive) Color.White else MaterialTheme.colorScheme.onSurface)
                }
            },
            actions = {
                val iconTint = if (isVanishModeActive || activeChatTheme.id != "default") Color.White else MaterialTheme.colorScheme.onSurface
                IconButton(onClick = { onCallClick(false) }) {
                    Icon(Icons.Default.Call, contentDescription = "Voice Call", tint = iconTint)
                }
                IconButton(onClick = { onCallClick(true) }) {
                    Icon(Icons.Default.Videocam, contentDescription = "Video Call", tint = iconTint)
                }
                Box {
                    IconButton(onClick = { showHeaderOverflowMenu = true }) {
                        Icon(Icons.Default.MoreVert, contentDescription = "Chat Options", tint = iconTint)
                    }
                    DropdownMenu(
                        expanded = showHeaderOverflowMenu,
                        onDismissRequest = { showHeaderOverflowMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Watch Party", fontWeight = FontWeight.Medium) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.LiveTv,
                                    contentDescription = null,
                                    tint = Color(0xFF00C853)
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                triggerCrispMicroHaptic(context, strong = true)
                                showFullWatchPartyDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (showInChatSearch) "Close Search" else "Search in Chat") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                showInChatSearch = !showInChatSearch
                                if (!showInChatSearch) inChatSearchQuery = ""
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Chat Themes & Vanish") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (isVanishModeActive) Icons.Default.VisibilityOff else Icons.Default.AutoFixHigh,
                                    contentDescription = null,
                                    tint = if (isVanishModeActive) Color(0xFFB388FF) else activeChatTheme.accent
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                showChatStudioSheet = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Draw anywhere") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Brush,
                                    contentDescription = null,
                                    tint = Color(0xFFFF2D55)
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                showDrawAnywhereOverlay = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (isSelectionMode) "Cancel selection" else "Select messages") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.CheckBox,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                if (isSelectionMode) {
                                    isSelectionMode = false
                                    selectedMessageIds.clear()
                                } else {
                                    isSelectionMode = true
                                    selectedMessageIds.clear()
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (hideAllOverlaysForSession) "Show stickers & drawings" else "Hide all stickers & drawings") },
                            leadingIcon = {
                                Icon(
                                    imageVector = if (hideAllOverlaysForSession) Icons.Default.Visibility else Icons.Default.VisibilityOff,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                if (hideAllOverlaysForSession) {
                                    hideAllOverlaysForSession = false
                                } else {
                                    showHideAllConfirm = true
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Schedule Message") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Schedule,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                showScheduleMessagesDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Quick Reaction ($quickReactionEmoji)") },
                            leadingIcon = {
                                Text(text = quickReactionEmoji, fontSize = 18.sp)
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                showQuickReactionDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(if (personalChatState.alias.isNotBlank()) "Edit Nickname (${personalChatState.alias})" else "Private Nickname") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                showAliasDialog = true
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("View Profile Details") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.PersonOutline,
                                    contentDescription = null
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                if (resolvedOtherUser.id.isNotBlank()) {
                                    onViewProfile(resolvedOtherUser.id)
                                } else {
                                    showChatUserInfoDialog = true
                                }
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Clear Chat", color = Color(0xFFE53935)) },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.DeleteSweep,
                                    contentDescription = null,
                                    tint = Color(0xFFE53935)
                                )
                            },
                            onClick = {
                                showHeaderOverflowMenu = false
                                showClearChatConfirm = true
                            }
                        )
                    }
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = if (isVanishModeActive) Color(0xFF12121A)
                else if (activeChatTheme.id != "default") activeChatTheme.bgTop
                else MaterialTheme.colorScheme.surface.copy(alpha = 0.95f)
            )
        )

        // In-Chat Search Bar
        AnimatedVisibility(visible = showInChatSearch) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    OutlinedTextField(
                        value = inChatSearchQuery,
                        onValueChange = { inChatSearchQuery = it },
                        placeholder = { Text("Search messages...", fontSize = 13.sp) },
                        singleLine = true,
                        leadingIcon = { Icon(Icons.Default.Search, contentDescription = null, modifier = Modifier.size(18.dp)) },
                        trailingIcon = {
                            if (inChatSearchQuery.isNotEmpty()) {
                                IconButton(onClick = { inChatSearchQuery = "" }) {
                                    Icon(Icons.Default.Close, contentDescription = "Clear", modifier = Modifier.size(16.dp))
                                }
                            }
                        },
                        shape = RoundedCornerShape(24.dp),
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.45f),
                            unfocusedBorderColor = Color.Transparent,
                            focusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.9f),
                            unfocusedContainerColor = MaterialTheme.colorScheme.surface.copy(alpha = 0.72f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                    if (inChatSearchQuery.isNotBlank()) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "${displayedMessages.size} found",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }
        }

        // Pinned Message Banner
        AnimatedVisibility(visible = chatUpgradePrefs.pinnedMessageId.isNotBlank() && chatUpgradePrefs.pinnedMessageText.isNotBlank()) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.72f),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable {
                        val targetIdx = displayedMessages.indexOfFirst { it.id == chatUpgradePrefs.pinnedMessageId }
                        if (targetIdx >= 0) {
                            scope.launch { listState.animateScrollToItem(targetIdx) }
                        }
                    }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Default.PushPin,
                        contentDescription = "Pinned",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Pinned • ${chatUpgradePrefs.pinnedSenderName.ifBlank { "Message" }}",
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        Text(
                            text = chatUpgradePrefs.pinnedMessageText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                    IconButton(
                        onClick = {
                            scope.launch {
                                com.example.repository.ProCreatorSuiteRepository.updateChatUpgradePrefs(
                                    uid1 = currentUserId,
                                    uid2 = otherUser.id,
                                    pinnedMessageId = "",
                                    pinnedMessageText = "",
                                    pinnedSenderName = ""
                                )
                            }
                        },
                        modifier = Modifier.size(26.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Unpin", modifier = Modifier.size(15.dp))
                    }
                }
            }
        }

        // Personal Pinned Messages (up to 3 private pins per conversation)
        MyPinnedMessages(
            pins = personalChatState.pins,
            preview = { pinId ->
                displayedMessages.firstOrNull { it.id == pinId }?.let { msg ->
                    ChatUpgradeCatalog.stripSystemTags(msg.message)
                        .ifBlank { msg.mediaType?.uppercase() ?: "Media" }
                }
            },
            jump = { pinId ->
                val targetIdx = displayedMessages.indexOfFirst { it.id == pinId }
                if (targetIdx >= 0) {
                    scope.launch { listState.animateScrollToItem(targetIdx) }
                }
            },
            remove = { pinId ->
                scope.launch {
                    editPersonalPin(context, currentUserId, otherUser.id, "", pinId, add = false)
                }
            }
        )

        if (showScheduleMessagesDialog) {
            ScheduleMessages(
                peer = otherUser.id,
                close = { showScheduleMessagesDialog = false }
            )
        }
        if (showQuickReactionDialog) {
            QuickReactionPickerDialog(
                selectedEmoji = quickReactionEmoji,
                peerName = resolvedOtherUser.username.ifBlank { "this chat" },
                onSelect = { emoji ->
                    quickReactionEmoji = emoji
                    ChatQuickReactionStore.set(context, currentUserId, otherUser.id, emoji)
                    triggerCrispMicroHaptic(context)
                    showQuickReactionDialog = false
                },
                onDismiss = { showQuickReactionDialog = false }
            )
        }
        if (showAliasDialog) {
            AliasDialog(
                username = resolvedOtherUser.username,
                initial = personalChatState.alias,
                close = { showAliasDialog = false },
                save = { newAlias ->
                    showAliasDialog = false
                    if (currentUserId.isNotBlank() && currentUserId == RepositoryManager.getCurrentUserId()) {
                        RepositoryManager.firestore
                            .collection("users")
                            .document(currentUserId)
                            .collection("settings")
                            .document("privacy")
                            .set(
                                mapOf("myChatNames" to mapOf(otherUser.id to newAlias)),
                                com.google.firebase.firestore.SetOptions.merge()
                            )
                    }
                }
            )
        }

        if (showChatStudioSheet) {
            ChatThemeAndVoiceUpgradesSheet(
                currentThemeId = chatUpgradePrefs.themeId,
                vanishModeEnabled = isVanishModeActive,
                currentVoiceFilterId = chatUpgradePrefs.voiceFilterId,
                isChatLocked = isChatLocked,
                onSelectTheme = { newTheme ->
                    scope.launch {
                        com.example.repository.ProCreatorSuiteRepository.updateChatUpgradePrefs(
                            uid1 = currentUserId,
                            uid2 = otherUser.id,
                            themeId = newTheme
                        )
                    }
                },
                onToggleVanishMode = { enabled ->
                    isVanishModeActive = enabled
                    scope.launch {
                        com.example.repository.ProCreatorSuiteRepository.updateChatUpgradePrefs(
                            uid1 = currentUserId,
                            uid2 = otherUser.id,
                            vanishModeEnabled = enabled
                        )
                        if (!enabled) {
                            com.example.repository.ProCreatorSuiteRepository.purgeVanishMessagesForChat(currentUserId, otherUser.id)
                        }
                    }
                },
                onSelectVoiceFilter = { filterId ->
                    scope.launch {
                        com.example.repository.ProCreatorSuiteRepository.updateChatUpgradePrefs(
                            uid1 = currentUserId,
                            uid2 = otherUser.id,
                            voiceFilterId = filterId
                        )
                    }
                    Toast.makeText(context, "Voice filter set: ${ChatUpgradeCatalog.resolveVoiceFilter(filterId).name}", Toast.LENGTH_SHORT).show()
                },
                onToggleChatLock = { lock ->
                    com.example.utils.InstagramFeaturesManager.setChatLocked(context, currentUserId, otherUser.id, lock)
                    Toast.makeText(
                        context,
                        if (lock) "Chat locked with Biometric" else "Chat unlocked",
                        Toast.LENGTH_SHORT
                    ).show()
                },
                onOpenSharedMedia = { showSharedMediaSheet = true },
                wordFilterEnabled = chatWordFilterEnabled,
                customBlockedWords = privacyControls.customBlockedWords,
                onToggleWordFilter = { enabled ->
                    com.example.utils.InstagramFeaturesManager.setChatWordFilterEnabled(context, enabled)
                },
                onAddBlockedWord = { word ->
                    if (currentUserId.isNotBlank()) {
                        scope.launch {
                            com.example.repository.FlagshipFeaturesRepository.addBlockedWord(currentUserId, word)
                        }
                    }
                },
                onRemoveBlockedWord = { word ->
                    if (currentUserId.isNotBlank()) {
                        scope.launch {
                            com.example.repository.FlagshipFeaturesRepository.removeBlockedWord(currentUserId, word)
                        }
                    }
                },
                onStartWatchParty = { showFullWatchPartyDialog = true },
                onDismiss = { showChatStudioSheet = false }
            )
        }

        if (showSharedMediaSheet) {
            ChatSharedMediaGallerySheet(
                messages = messages,
                onPhotoClick = { url -> fullScreenPhotoUrl = url },
                onVideoClick = { url -> fullScreenVideoUrl = url },
                onDismiss = { showSharedMediaSheet = false }
            )
        }

        forwardingMessage?.let { msgToForward ->
            ChatForwardMessageDialog(
                currentUserId = currentUserId,
                messageToForward = msgToForward,
                onDismiss = { forwardingMessage = null }
            )
        }

        if (showFullWatchPartyDialog) {
            val partyRoomId = remember(currentUserId, otherUser.id) {
                "wp_${com.example.repository.ProCreatorSuiteRepository.chatPairKey(currentUserId, otherUser.id)}"
            }
            androidx.compose.ui.window.Dialog(
                onDismissRequest = { showFullWatchPartyDialog = false },
                properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
            ) {
                WatchPartyScreen(
                    initialRoomId = partyRoomId,
                    partnerId = otherUser.id,
                    onBack = { showFullWatchPartyDialog = false }
                )
            }
        }

        AnimatedVisibility(visible = isVanishModeActive) {
            Surface(
                color = Color(0xFF1F1B2E),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.VisibilityOff, contentDescription = null, tint = Color(0xFFB388FF), modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = "Vanish Mode ON • Seen messages disappear when you close chat",
                            color = Color.White.copy(alpha = 0.9f),
                            fontSize = 11.5.sp
                        )
                    }
                    Text(
                        text = "Turn Off",
                        color = Color(0xFFB388FF),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.clickable { isVanishModeActive = false }
                    )
                }
            }
        }

        // Upload Progress Banner
        AnimatedVisibility(visible = isUploading) {
            Surface(
                color = MaterialTheme.colorScheme.primaryContainer,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    CircularProgressIndicator(
                        progress = { uploadProgress / 100f },
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.5.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Text(
                        text = "$uploadStatusText $uploadProgress%",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        color = MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
        }

        // Messages List
        if (showClearChatConfirm) {
            AlertDialog(
                onDismissRequest = { showClearChatConfirm = false },
                title = { Text("Clear Chat?", fontWeight = FontWeight.Bold) },
                text = { Text("All messages in this conversation will dissolve for you.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showClearChatConfirm = false
                            val visibleMsgIds = displayedMessages
                                .filter { collapsedMessageIds[it.id] != true }
                                .takeLast(18)
                            visibleMsgIds.forEachIndexed { i, m ->
                                dissolvingMessageStaggers[m.id] = i * 40L
                            }
                            val maxDelay = (visibleMsgIds.size * 40L) + 450L
                            val allIds = displayedMessages.map { it.id }
                            scope.launch {
                                kotlinx.coroutines.delay(maxDelay)
                                allIds.forEach { collapsedMessageIds[it] = true }
                                RepositoryManager.socialRepository.clearChatForUser(currentUserId, resolvedOtherUser.id)
                            }
                        }
                    ) {
                        Text("Clear Chat", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showClearChatConfirm = false }) { Text("Cancel") }
                }
            )
        }

        // Hide-all session overlay confirmation (Spec 11.6)
        if (showHideAllConfirm) {
            AlertDialog(
                onDismissRequest = { showHideAllConfirm = false },
                title = { Text("Hide all emoji, stickers and drawings?", fontWeight = FontWeight.Bold) },
                text = { Text("Items will be hidden only for this viewing session and will reappear when you reopen the chat.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showHideAllConfirm = false
                            hideAllOverlaysForSession = true
                        }
                    ) {
                        Text("Hide all", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showHideAllConfirm = false }) { Text("Cancel") }
                }
            )
        }

        // Bulk "Delete for you (n)" confirmation (Spec 11.4)
        if (showBulkDeleteConfirm) {
            val count = selectedMessageIds.size
            AlertDialog(
                onDismissRequest = { showBulkDeleteConfirm = false },
                title = { Text("Delete for you ($count)?", fontWeight = FontWeight.Bold) },
                text = { Text("These messages will be hidden only for you across your devices. Reporting and retention policies still apply.") },
                confirmButton = {
                    TextButton(
                        onClick = {
                            showBulkDeleteConfirm = false
                            val ids = selectedMessageIds.toList()
                            isSelectionMode = false
                            selectedMessageIds.clear()
                            ids.forEachIndexed { idx, id ->
                                dissolvingMessageStaggers[id] = idx * 25L
                            }
                            lastUndoDeleteBatch = ids
                            scope.launch {
                                kotlinx.coroutines.delay(410L)
                                ids.forEach { id ->
                                    collapsedMessageIds[id] = true
                                    RepositoryManager.socialRepository.deleteChatMessage(id, false, currentUserId)
                                }
                            }
                        }
                    ) {
                        Text("Delete for you ($count)", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                    }
                },
                dismissButton = {
                    TextButton(onClick = { showBulkDeleteConfirm = false }) { Text("Cancel") }
                }
            )
        }

        // Multi-select action bar (Spec 11.4)
        if (isSelectionMode) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = {
                            isSelectionMode = false
                            selectedMessageIds.clear()
                        }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel selection")
                        }
                        Text(
                            text = "${selectedMessageIds.size} selected",
                            fontWeight = FontWeight.Bold,
                            fontSize = 15.sp
                        )
                    }
                    Button(
                        enabled = selectedMessageIds.isNotEmpty(),
                        onClick = { showBulkDeleteConfirm = true },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE53935))
                    ) {
                        Text(
                            text = "Delete for you (${selectedMessageIds.size})",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
        }

        // Session-only hidden stickers/drawings indicator
        if (hideAllOverlaysForSession) {
            Surface(
                color = MaterialTheme.colorScheme.secondaryContainer,
                shape = RoundedCornerShape(999.dp),
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .padding(top = 6.dp)
                    .clickable { hideAllOverlaysForSession = false }
            ) {
                Text(
                    text = "Stickers & drawings hidden · Show",
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }
        }

        // Undo bar for "Delete for you" (Spec 11.4)
        if (lastUndoDeleteBatch.isNotEmpty()) {
            val undoCount = lastUndoDeleteBatch.size
            Surface(
                color = Color(0xFF1A1F24),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (undoCount == 1) "1 message deleted for you." else "$undoCount messages deleted for you.",
                        color = Color.White,
                        fontSize = 13.sp
                    )
                    Row {
                        TextButton(onClick = {
                            val idsToRestore = lastUndoDeleteBatch
                            lastUndoDeleteBatch = emptyList()
                            idsToRestore.forEach { id ->
                                dissolvingMessageStaggers.remove(id)
                                collapsedMessageIds[id] = false
                            }
                            scope.launch {
                                RepositoryManager.socialRepository.restoreChatMessagesForUser(idsToRestore, currentUserId)
                            }
                        }) {
                            Text("Undo", color = Color(0xFF60A5FA), fontWeight = FontWeight.Bold)
                        }
                        IconButton(
                            onClick = { lastUndoDeleteBatch = emptyList() },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "Dismiss", tint = Color.Gray, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            itemsIndexed(displayedMessages, key = { index, m -> m.id.ifBlank { "tmp_${m.timestamp}_$index" } }) { index, message ->
                val isOverlayItem = message.mediaType == "sticker" || message.mediaType == "gif"
                if (hideAllOverlaysForSession && isOverlayItem) {
                    return@itemsIndexed
                }
                val isMine = message.senderId == currentUserId
                val nextMessage = displayedMessages.getOrNull(index + 1)
                val showPeerAvatar = !isMine && (
                    nextMessage == null ||
                        nextMessage.isDeleted ||
                        nextMessage.senderId != message.senderId
                    )
                val filteredReason = remember(message.id, message.message, isMine, effectiveWordFilterActive, privacyControls.customBlockedWords) {
                    if (isMine || message.isDeleted || !effectiveWordFilterActive) null
                    else com.example.utils.InstagramFeaturesManager.matchFilteredChatMessage(
                        rawText = message.message,
                        customBlockedWords = privacyControls.customBlockedWords,
                        includeBuiltInAbuse = privacyControls.filterOffensiveComments
                    )
                }
                val isMsgCollapsed = collapsedMessageIds[message.id] == true
                val isMsgSelected = selectedMessageIds.contains(message.id)
                androidx.compose.animation.AnimatedVisibility(
                    visible = !isMsgCollapsed,
                    exit = shrinkVertically(animationSpec = tween(250)) + fadeOut(animationSpec = tween(150))
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .then(
                                if (isSelectionMode && message.id.isNotBlank() && !message.isDeleted) {
                                    Modifier.clickable {
                                        if (isMsgSelected) selectedMessageIds.remove(message.id)
                                        else selectedMessageIds.add(message.id)
                                    }
                                } else Modifier
                            )
                    ) {
                        if (isSelectionMode && message.id.isNotBlank() && !message.isDeleted) {
                            Checkbox(
                                checked = isMsgSelected,
                                onCheckedChange = { checked ->
                                    if (checked) {
                                        if (!selectedMessageIds.contains(message.id)) selectedMessageIds.add(message.id)
                                    } else {
                                        selectedMessageIds.remove(message.id)
                                    }
                                }
                            )
                        }
                        Box(modifier = Modifier.weight(1f)) {
                            com.example.ui.effects.DustDissolveContainer(
                                isDissolving = dissolvingMessageStaggers.containsKey(message.id),
                                staggerDelayMs = dissolvingMessageStaggers[message.id] ?: 0L,
                                fallbackArgb = if (isMine) 0xFF3797F0.toInt() else 0xFF475569.toInt(),
                                onDissolveAnimationStarted = {
                                    val stagger = dissolvingMessageStaggers[message.id] ?: 0L
                                    scope.launch {
                                        kotlinx.coroutines.delay(150L + stagger)
                                        collapsedMessageIds[message.id] = true
                                    }
                                }
                            ) {
                                FlagshipMessageBubble(
                                    message = message,
                                    isMine = isMine,
                                    showPeerAvatar = showPeerAvatar,
                                    currentUserId = currentUserId,
                                    quickReactionEmoji = quickReactionEmoji,
                                    otherUser = resolvedOtherUser,
                                    filteredReason = filteredReason,
                                    onPeerAvatarClick = { onViewProfile(resolvedOtherUser.id) },
                                    onViewProfile = { uid -> onViewProfile(uid) },
                                    onPhotoClick = { url ->
                                        fullScreenPhotoUrl = url
                                        fullScreenPhotoSubtitle = formatTime(message.timestamp)
                                    },
                                    onVideoClick = { url ->
                                        fullScreenVideoUrl = url
                                        fullScreenVideoSubtitle = formatTime(message.timestamp)
                                    },
                                    onReelClick = { reelId ->
                                        onOpenReel(reelId)
                                    },
                                    onReply = {
                                        replyingToMessage = message
                                    },
                                    onReaction = { emoji ->
                                        scope.launch {
                                            val newReaction = if (message.reaction == emoji) null else emoji
                                            RepositoryManager.socialRepository.reactToChatMessage(message.id, newReaction)
                                        }
                                    },
                                    onEdit = { newText ->
                                        scope.launch {
                                            RepositoryManager.socialRepository.editChatMessage(message.id, newText)
                                        }
                                    },
                                    onDelete = { forEveryone ->
                                        dissolvingMessageStaggers[message.id] = 0L
                                        if (!forEveryone && message.id.isNotBlank()) {
                                            lastUndoDeleteBatch = listOf(message.id)
                                        }
                                        scope.launch {
                                            kotlinx.coroutines.delay(410L)
                                            RepositoryManager.socialRepository.deleteChatMessage(message.id, forEveryone, currentUserId)
                                        }
                                    },
                    onPin = {
                        if (!canPinInChat(message, currentUserId, otherUser.id)) {
                            Toast.makeText(context, "This message cannot be pinned", Toast.LENGTH_SHORT).show()
                        } else scope.launch {
                            val cleanPreview = ChatUpgradeCatalog.stripSystemTags(message.message)
                                .ifBlank { message.mediaType?.uppercase() ?: "Media" }
                            val senderLabel = if (isMine) "You" else otherUser.username
                            com.example.repository.ProCreatorSuiteRepository.updateChatUpgradePrefs(
                                uid1 = currentUserId,
                                uid2 = otherUser.id,
                                pinnedMessageId = message.id,
                                pinnedMessageText = cleanPreview,
                                pinnedSenderName = senderLabel
                            )
                            Toast.makeText(context, "Message pinned", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onPinForMe = {
                        if (!canPinInChat(message, currentUserId, otherUser.id)) {
                            Toast.makeText(context, "This message cannot be pinned", Toast.LENGTH_SHORT).show()
                        } else {
                            scope.launch {
                                editPersonalPin(context, currentUserId, otherUser.id, "", message.id, add = true)
                            }
                        }
                    },
                    onForward = {
                        forwardingMessage = message
                    },
                    onCallBackClick = { isVid ->
                        onCallClick(isVid)
                    },
                    onNavigateRoute = onNavigateRoute
                                )
                            }
                        }
                    }
                }
            }

            // Local Pending Uploads Bubbles
            items(localPendingUploads.distinctBy { it.id }, key = { "pending_${it.id}" }) { pending ->
                PendingUploadBubble(
                    pending = pending,
                    progress = uploadProgress,
                    isFailed = false,
                    onRetry = {}
                )
            }

            // Failed Uploads Bubbles
            items(failedUploads.distinctBy { it.id }, key = { "failed_${it.id}" }) { failed ->
                PendingUploadBubble(
                    pending = failed,
                    progress = 0,
                    isFailed = true,
                    onRetry = {
                        startUpload(failed)
                    }
                )
            }

            // Offline DM Outbox Queue Bubbles (auto-retried when reconnected)
            items(offlineOutboxItems, key = { "outbox_${it.id}" }) { queued ->
                OfflineDmOutboxBubble(
                    item = queued,
                    onRetry = {
                        if (!isDeviceOnline) {
                            Toast.makeText(context, "Still offline — queued to send automatically", Toast.LENGTH_SHORT).show()
                        } else {
                            try {
                                onSendMessage(queued.text, null, null, 0, queued.replyToId, queued.replyToText, null)
                                offlineOutboxItems = OfflineDmOutboxStore.remove(context, queued.id, currentUserId, otherUser.id)
                            } catch (_: Throwable) {
                                offlineOutboxItems = OfflineDmOutboxStore.markFailed(context, queued.id, true, currentUserId, otherUser.id)
                            }
                        }
                    },
                    onDelete = {
                        offlineOutboxItems = OfflineDmOutboxStore.remove(context, queued.id, currentUserId, otherUser.id)
                    }
                )
            }

            // Real Instagram-style animated incoming typing bubble inside the message stream
            if (isOtherUserTyping) {
                item(key = "instagram_typing_indicator") {
                    InstagramTypingBubbleRow(
                        otherUser = resolvedOtherUser,
                        modifier = Modifier.padding(top = 2.dp, bottom = 4.dp)
                    )
                }
            }
        }

        // Jump-to-Latest Floating Pill when scrolled up
        val showJumpToBottom by remember {
            androidx.compose.runtime.derivedStateOf {
                val total = listState.layoutInfo.totalItemsCount
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: 0
                total > 6 && lastVisible < total - 3
            }
        }
        AnimatedVisibility(
            visible = showJumpToBottom,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier
                .align(Alignment.End)
                .padding(end = 14.dp, bottom = 6.dp)
        ) {
            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 6.dp,
                border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                modifier = Modifier.clickable {
                    scope.launch {
                        val lastIdx = (listState.layoutInfo.totalItemsCount - 1).coerceAtLeast(0)
                        listState.animateScrollToItem(lastIdx)
                    }
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Jump to latest",
                        tint = Color(0xFF0A84FF),
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Latest",
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        // Replying Preview Banner
        AnimatedVisibility(visible = replyingToMessage != null) {
            replyingToMessage?.let { targetMsg ->
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(32.dp)
                                .background(MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (targetMsg.senderId == currentUserId) "Replying to yourself" else "Replying to ${otherUser.username}",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary
                            )
                            val snippet = when {
                                targetMsg.mediaType == "image" -> "📷 Photo"
                                targetMsg.mediaType == "video" -> "🎥 Video"
                                else -> targetMsg.message
                            }
                            Text(
                                text = snippet,
                                fontSize = 13.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        IconButton(onClick = { replyingToMessage = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Cancel reply", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }

        // Input Area
        if (isRecordingVoice) {
            val waveTransition = rememberInfiniteTransition(label = "voiceWave")
            val wavePhase by waveTransition.animateFloat(
                initialValue = 0.35f,
                targetValue = 1.0f,
                animationSpec = infiniteRepeatable(
                    animation = tween(420, easing = LinearEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "wavePhase"
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(Color.Red)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = formatDurationSeconds(recordingDurationSeconds),
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(modifier = Modifier.width(10.dp))
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .height(26.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val baseHeights = listOf(8, 16, 22, 12, 20, 24, 14, 18, 24, 10, 18, 22, 15, 20, 12, 16, 10)
                    baseHeights.forEachIndexed { idx, baseH ->
                        val factor = if (idx % 2 == 0) wavePhase else (1.35f - wavePhase)
                        val barH = (baseH * factor).coerceIn(5f, 24f).dp
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(barH)
                                .clip(RoundedCornerShape(2.dp))
                                .background(Color(0xFF8B5CF6))
                        )
                    }
                }

                // Cancel / Discard
                IconButton(
                    onClick = { voiceRecorder.cancelRecording() },
                    modifier = Modifier.size(40.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Delete,
                        contentDescription = "Discard Recording",
                        tint = Color(0xFFE53935),
                        modifier = Modifier.size(24.dp)
                    )
                }

                // Send Voice
                IconButton(
                    onClick = {
                        val file = voiceRecorder.stopRecording()
                        val duration = recordingDurationSeconds
                        if (file != null && file.exists() && duration > 0) {
                            scope.launch {
                                try {
                                    val mediaRepo = MediaRepository(context)
                                    val audioUrl = mediaRepo.uploadMedia(Uri.fromFile(file))
                                    val rep = replyingToMessage
                                    replyingToMessage = null
                                    val filterTag = if (activeVoiceFilter.id != "original") " [VOICE:${activeVoiceFilter.id}]" else ""
                                    val vanishPrefix = if (isVanishModeActive) "[VANISH] " else ""
                                    onSendMessage(
                                        "${vanishPrefix}🎙️ Voice message${filterTag}",
                                        "voice",
                                        audioUrl,
                                        duration,
                                        rep?.id,
                                        rep?.message?.ifEmpty { rep.mediaType },
                                        null
                                    )
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Failed to send voice message", Toast.LENGTH_SHORT).show()
                                }
                            }
                        }
                    },
                    modifier = Modifier
                        .size(40.dp)
                        .background(MaterialTheme.colorScheme.primary, CircleShape)
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.Send,
                        contentDescription = "Send Voice Message",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
        } else {
            AnimatedVisibility(visible = isSpoilerModeActive) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF2B2006),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.7f)),
                    modifier = Modifier
                        .padding(horizontal = 12.dp, vertical = 4.dp)
                        .clickable { isSpoilerModeActive = false }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("✨", fontSize = 13.sp)
                        Text(
                            text = "Gold Star Spoiler active — messages stay blurred until tapped",
                            color = Color(0xFFFFE55C),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Turn off spoiler",
                            tint = Color(0xFFFFD700),
                            modifier = Modifier.size(15.dp)
                        )
                    }
                }
            }

            // 1:1 Instagram DM Bottom Pill Composer (Image 9: Blue Camera Circle | Message... | Mic | Gallery | Sticker | +)
            Surface(
                shape = RoundedCornerShape(28.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 6.dp, end = 6.dp, top = 5.dp, bottom = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Blue Circular Camera Button (Left) + Snapchat Yellow Ephemeral Snap Shortcut
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF4A5DF9))
                            .clickable {
                                disappearingMediaMode = "Keep in Chat"
                                val hasCam = androidx.core.content.ContextCompat.checkSelfPermission(
                                    context,
                                    android.Manifest.permission.CAMERA
                                ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                if (hasCam) {
                                    showMessageCameraOverlay = true
                                } else {
                                    try {
                                        cameraPhotoLauncher.launch(null)
                                    } catch (e: Exception) {
                                        Toast.makeText(context, "Camera unavailable", Toast.LENGTH_SHORT).show()
                                    }
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.PhotoCamera,
                            contentDescription = "Camera",
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(4.dp))
                    Box(
                        modifier = Modifier
                            .size(34.dp)
                            .clip(CircleShape)
                            .background(Color(0xFFFFFC00))
                            .clickable {
                                disappearingMediaMode = "View Once"
                                try {
                                    cameraPhotoLauncher.launch(null)
                                    Toast.makeText(context, "👻 Snap Mode (View Once) Ready", Toast.LENGTH_SHORT).show()
                                } catch (e: Exception) {
                                    Toast.makeText(context, "Camera unavailable", Toast.LENGTH_SHORT).show()
                                }
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Text("👻", fontSize = 15.sp)
                    }

                    // Clean Borderless Input Field
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        if (messageText.isEmpty()) {
                            Text(
                                text = "Message...",
                                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                                fontSize = 15.sp
                            )
                        }
                        androidx.compose.foundation.text.BasicTextField(
                            value = messageText,
                            onValueChange = { messageText = it },
                            textStyle = androidx.compose.ui.text.TextStyle(
                                color = MaterialTheme.colorScheme.onSurface,
                                fontSize = 15.sp
                            ),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(Color(0xFF4A5DF9)),
                            maxLines = 4,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }

                    if (messageText.length > 180) {
                        Text(
                            text = "${messageText.length}/1000",
                            fontSize = 10.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = if (messageText.length >= 900) Color(0xFFEF4444) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    if (messageText.isNotBlank()) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconButton(
                                onClick = { showMessageEffectsSheet = true },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Search,
                                    contentDescription = "Send with effect",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(19.dp)
                                )
                            }
                            IconButton(
                                onClick = { isSpoilerModeActive = !isSpoilerModeActive },
                                modifier = Modifier
                                    .size(32.dp)
                                    .clip(CircleShape)
                                    .background(if (isSpoilerModeActive) Color(0xFFFFD700).copy(alpha = 0.25f) else Color.Transparent)
                            ) {
                                Text("✨", fontSize = 15.sp)
                            }
                            IconButton(
                                onClick = { showGiftBoxWrapDialog = true },
                                modifier = Modifier.size(32.dp)
                            ) {
                                Text("🎁", fontSize = 17.sp)
                            }
                            Surface(
                                shape = RoundedCornerShape(20.dp),
                                color = if (isSpoilerModeActive) Color(0xFFD49B00) else Color(0xFF4A5DF9),
                                modifier = Modifier
                                    .padding(end = 2.dp)
                                    .clickable {
                                        val text = com.example.security.InputGuard.sanitizeChatMessage(messageText)
                                        if (text.isNotBlank() && com.example.security.InputGuard.allowAction("dm_send:${otherUser.id}", 300L)) {
                                            val rep = replyingToMessage
                                            replyingToMessage = null
                                            messageText = ""
                                            val withVanish = if (isVanishModeActive) "[VANISH] $text" else text
                                            val outbound = if (isSpoilerModeActive) "[SPOILER] $withVanish" else withVanish
                                            if (!isDeviceOnline) {
                                                val convKey = ChatQuickReactionStore.conversationKey(currentUserId, otherUser.id)
                                                offlineOutboxItems = OfflineDmOutboxStore.enqueue(
                                                    context,
                                                    OfflineDmItem(
                                                        conversationKey = convKey,
                                                        text = outbound,
                                                        replyToId = rep?.id,
                                                        replyToText = rep?.message?.ifEmpty { rep.mediaType },
                                                        failed = true
                                                    )
                                                )
                                                Toast.makeText(context, "Offline — message queued to send automatically", Toast.LENGTH_SHORT).show()
                                            } else {
                                                onSendMessage(
                                                    outbound,
                                                    null,
                                                    null,
                                                    0,
                                                    rep?.id,
                                                    rep?.message?.ifEmpty { rep.mediaType },
                                                    null
                                                )
                                            }
                                        }
                                    }
                            ) {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send",
                                    tint = Color.White,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp).size(18.dp)
                                )
                            }
                        }
                    } else {
                        // Mic, Gallery, Sticker, + (Right side inside pill - Image 9)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            IconButton(
                                onClick = {
                                    val hasAudioPerm = androidx.core.content.ContextCompat.checkSelfPermission(
                                        context,
                                        android.Manifest.permission.RECORD_AUDIO
                                    ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    if (hasAudioPerm) {
                                        voiceRecorder.startRecording()
                                    } else {
                                        recordAudioPermissionLauncher.launch(android.Manifest.permission.RECORD_AUDIO)
                                    }
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Mic,
                                    contentDescription = "Voice",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Image,
                                    contentDescription = "Gallery",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = { showSocialMediaPicker = true },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.SentimentSatisfiedAlt,
                                    contentDescription = "Stickers & GIFs",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                            IconButton(
                                onClick = { showAttachSheet = true },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.AddCircleOutline,
                                    contentDescription = "More Tools",
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(21.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // Attachment Options Bottom Sheet (Redesigned compact 2×4 iOS grid — zero blank gap, zero pill wrap)
    if (showAttachSheet) {
        val attachSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showAttachSheet = false },
            sheetState = attachSheetState,
            containerColor = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
            dragHandle = { BottomSheetDefaults.DragHandle(color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)) }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 18.dp)
                    .padding(bottom = 22.dp)
                    .navigationBarsPadding(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Share Content",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        text = disappearingMediaMode,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = Color(0xFF0095F6),
                        maxLines = 1,
                        softWrap = false
                    )
                }

                // Single-line scrollable Disappearing Media Mode Selector (never wraps "Keep in Chat")
                LazyRow(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    items(listOf("View Once", "Allow Replay", "Keep in Chat")) { mode ->
                        val isSelected = disappearingMediaMode == mode
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isSelected) Color(0xFF0095F6) else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { disappearingMediaMode = mode }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = when (mode) {
                                        "View Once" -> Icons.Default.Timer
                                        "Allow Replay" -> Icons.Default.Replay
                                        else -> Icons.Default.LockOpen
                                    },
                                    contentDescription = null,
                                    tint = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(13.dp)
                                )
                                Spacer(modifier = Modifier.width(5.dp))
                                Text(
                                    text = mode,
                                    fontSize = 12.sp,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (isSelected) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                        }
                    }
                    item {
                        Surface(
                            shape = RoundedCornerShape(18.dp),
                            color = if (isSpoilerModeActive) Color(0xFFFFD700) else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.clickable { isSpoilerModeActive = !isSpoilerModeActive }
                        ) {
                            Text(
                                text = "✨ Gold Blur",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (isSpoilerModeActive) Color(0xFF1F1604) else MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                softWrap = false,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                            )
                        }
                    }
                }

                // Row 1: Photo | Video | Camera | Stickers
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AttachmentOptionItem(
                        icon = Icons.Default.Image,
                        label = "Photo",
                        containerColor = Color(0xFFE8F5E9),
                        tintColor = Color(0xFF2E7D32),
                        onClick = {
                            showAttachSheet = false
                            photoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Default.Videocam,
                        label = "Video",
                        containerColor = Color(0xFFEDE7F6),
                        tintColor = Color(0xFF673AB7),
                        onClick = {
                            showAttachSheet = false
                            videoPickerLauncher.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.VideoOnly)
                            )
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Default.CameraAlt,
                        label = "Camera",
                        containerColor = Color(0xFFE3F2FD),
                        tintColor = Color(0xFF1976D2),
                        onClick = {
                            showAttachSheet = false
                            try {
                                cameraPhotoLauncher.launch(null)
                            } catch (_: Exception) {
                                Toast.makeText(context, "Camera unavailable", Toast.LENGTH_SHORT).show()
                            }
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Default.EmojiEmotions,
                        label = "Stickers",
                        containerColor = Color(0xFFFFF3E0),
                        tintColor = Color(0xFFE65100),
                        onClick = {
                            showAttachSheet = false
                            showSocialMediaPicker = true
                        }
                    )
                }

                // Row 2: Gift Box | Location | Draw | Poll
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    AttachmentOptionItem(
                        icon = Icons.Default.CardGiftcard,
                        label = "Gift Box",
                        containerColor = Color(0xFFFFEBEE),
                        tintColor = Color(0xFFD81B60),
                        onClick = {
                            showAttachSheet = false
                            showGiftBoxWrapDialog = true
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Default.LocationOn,
                        label = "Location",
                        containerColor = Color(0xFFE0F2FE),
                        tintColor = Color(0xFF0284C7),
                        onClick = {
                            showAttachSheet = false
                            showLocationShareDialog = true
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Default.Brush,
                        label = "Draw",
                        containerColor = Color(0xFFF3E5F5),
                        tintColor = Color(0xFF8E24AA),
                        onClick = {
                            showAttachSheet = false
                            showDrawAnywhereOverlay = true
                        }
                    )
                    AttachmentOptionItem(
                        icon = Icons.Default.Poll,
                        label = "Poll",
                        containerColor = Color(0xFFE0F7FA),
                        tintColor = Color(0xFF00838F),
                        onClick = {
                            showAttachSheet = false
                            showCreatePollDialog = true
                        }
                    )
                }
            }
        }
    }

    // Live Location & Current Pin Share Dialog
    if (showLocationShareDialog) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showLocationShareDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.LocationOn, contentDescription = null, tint = Color(0xFF0284C7))
                    Text("Share Location", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Choose whether to send your current pin or share your live location with ${resolvedOtherUser.username}.",
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF0284C7).copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showLocationShareDialog = false
                                requestAndSendLocation(0)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.MyLocation, contentDescription = null, tint = Color(0xFF0284C7))
                            Column {
                                Text("Send Current Location", fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                                Text("One-time GPS map pin", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = Color(0xFF10B981).copy(alpha = 0.12f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                showLocationShareDialog = false
                                requestAndSendLocation(60)
                            }
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Icon(Icons.Default.ShareLocation, contentDescription = null, tint = Color(0xFF059669))
                            Column {
                                Text("Share Live Location (1 hour)", fontWeight = FontWeight.SemiBold, fontSize = 14.5.sp)
                                Text("Shows live badge & Stop button anytime", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showLocationShareDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // DM Quick Poll Creator Dialog
    if (showCreatePollDialog) {
        var pollQuestion by remember { mutableStateOf("") }
        var opt1 by remember { mutableStateOf("") }
        var opt2 by remember { mutableStateOf("") }
        var opt3 by remember { mutableStateOf("") }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showCreatePollDialog = false },
            containerColor = MaterialTheme.colorScheme.surface,
            title = {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Poll, contentDescription = null, tint = Color(0xFF00838F))
                    Text("Create Poll", fontWeight = FontWeight.Bold, fontSize = 18.sp)
                }
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pollQuestion,
                        onValueChange = { pollQuestion = it.take(120) },
                        label = { Text("Question") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = opt1,
                        onValueChange = { opt1 = it.take(50) },
                        label = { Text("Option 1") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = opt2,
                        onValueChange = { opt2 = it.take(50) },
                        label = { Text("Option 2") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = opt3,
                        onValueChange = { opt3 = it.take(50) },
                        label = { Text("Option 3 (optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = pollQuestion.isNotBlank() && opt1.isNotBlank() && opt2.isNotBlank(),
                    onClick = {
                        val options = listOf(opt1, opt2, opt3).map { it.trim().replace("|", " ") }.filter { it.isNotBlank() }
                        val encoded = "poll_v1|" + options.joinToString("|")
                        val rep = replyingToMessage
                        replyingToMessage = null
                        onSendMessage(
                            pollQuestion.trim(),
                            "poll",
                            encoded,
                            options.size,
                            rep?.id,
                            rep?.message?.ifEmpty { rep.mediaType },
                            null
                        )
                        showCreatePollDialog = false
                    }
                ) {
                    Text("Send Poll")
                }
            },
            dismissButton = {
                TextButton(onClick = { showCreatePollDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Social Media Picker Sheet (Stickers, GIFs, Emojis)
    if (showSocialMediaPicker) {
        SocialMediaPickerBottomSheet(
            onDismissRequest = { showSocialMediaPicker = false },
            initialTab = MediaPickerTab.STICKER,
            onStickerSelected = { sticker ->
                showSocialMediaPicker = false
                val rep = replyingToMessage
                replyingToMessage = null
                onSendMessage(
                    sticker.name.ifEmpty { "Sticker" },
                    "sticker",
                    sticker.mediaUrl.ifEmpty { sticker.thumbnailUrl },
                    0,
                    rep?.id,
                    rep?.message?.ifEmpty { rep.mediaType },
                    null
                )
                com.example.model.RepositoryManager.stickerRepository.recordStickerUsage(currentUserId, sticker)
            },
            onGifSelected = { gif ->
                showSocialMediaPicker = false
                val rep = replyingToMessage
                replyingToMessage = null
                onSendMessage(
                    "Shared a GIF",
                    "gif",
                    gif.fullUrl,
                    0,
                    rep?.id,
                    rep?.message?.ifEmpty { rep.mediaType },
                    null
                )
            },
            onEmojiSelected = { emoji ->
                messageText += emoji
                showSocialMediaPicker = false
            },
            onOpenCutouts = {
                showSocialMediaPicker = false
                cutoutPhotoLauncher.launch("image/*")
            },
            onOpenMusic = {
                showSocialMediaPicker = false
                showMusicPicker = true
            }
        )
    }

    // Instagram-style Gift Box Message Wrap Dialog
    if (showGiftBoxWrapDialog) {
        com.example.ui.components.GiftBoxWrapDialog(
            initialText = messageText,
            currentUserId = currentUserId,
            onDismiss = { showGiftBoxWrapDialog = false },
            onSendGiftBox = { wrappedText, styleKey, coins ->
                val rep = replyingToMessage
                replyingToMessage = null
                messageText = ""
                onSendMessage(
                    wrappedText,
                    "gift_box",
                    styleKey,
                    0,
                    rep?.id,
                    rep?.message?.ifEmpty { rep.mediaType },
                    if (coins > 0) coins.toString() else null
                )
            }
        )
    }

    // R3 Magnifier "Tap to send message with effect" picker
    if (showMessageEffectsSheet) {
        com.example.ui.chat.ChatMessageEffectsSheet(
            draftText = messageText,
            onDismiss = { showMessageEffectsSheet = false },
            onSendWithEffect = { effect, text ->
                val rep = replyingToMessage
                replyingToMessage = null
                messageText = ""
                onSendMessage(
                    "${effect.prefix} $text",
                    null,
                    null,
                    0,
                    rep?.id,
                    rep?.message?.ifEmpty { rep.mediaType },
                    null
                )
            }
        )
    }

    // R1/R3 "Draw anywhere on your messages" 5-tool canvas
    if (showDrawAnywhereOverlay) {
        com.example.ui.chat.ChatDrawAnywhereOverlay(
            onDismiss = { showDrawAnywhereOverlay = false },
            onSendDrawingPng = { pngFile ->
                previewMediaUri = android.net.Uri.fromFile(pngFile)
                previewIsVideo = false
            },
            onSaveAsStickerPng = { pngFile ->
                val bmp = android.graphics.BitmapFactory.decodeFile(pngFile.absolutePath)
                if (bmp != null) {
                    val ok = com.example.utils.QrCodeGenerator.saveQrBitmapToGallery(
                        context,
                        bmp,
                        "social_india_sticker_${System.currentTimeMillis()}"
                    )
                    Toast.makeText(
                        context,
                        if (ok) "Saved drawing to gallery" else "Could not save drawing",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        )
    }

    // R1 Dedicated in-app "Message {peerName}" CameraX camera
    if (showMessageCameraOverlay) {
        com.example.ui.chat.MessageCameraOverlay(
            peerName = resolvedOtherUser.username.ifBlank { otherUser.username },
            onDismiss = { showMessageCameraOverlay = false },
            onPhotoCaptured = { jpegFile, _ ->
                previewMediaUri = android.net.Uri.fromFile(jpegFile)
                previewIsVideo = false
            }
        )
    }

    // Real Cutout Studio modal launched from SocialMediaPicker Cutouts tab
    cutoutSourceUri?.let { srcUri ->
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { cutoutSourceUri = null },
            properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black)
            ) {
                CutoutStudio(
                    source = srcUri,
                    apply = { outUri ->
                        cutoutSourceUri = null
                        previewMediaUri = outUri
                        previewIsVideo = false
                    }
                )
                IconButton(
                    onClick = { cutoutSourceUri = null },
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .statusBarsPadding()
                        .padding(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Close,
                        contentDescription = "Close Cutout Studio",
                        tint = Color.White
                    )
                }
            }
        }
    }

    // Real Music Library picker launched from SocialMediaPicker Music tab
    if (showMusicPicker) {
        com.example.ui.components.AudioPickerSheet(
            onDismiss = { showMusicPicker = false },
            onTrackSelected = { track ->
                showMusicPicker = false
                val rep = replyingToMessage
                replyingToMessage = null
                val title = track.name?.trim().orEmpty().ifBlank { "Music" }
                val artist = track.artistName?.trim().orEmpty()
                val caption = if (artist.isNotBlank()) "$title - $artist" else title
                val trackId = track.id?.toString()?.takeIf { it.isNotBlank() }
                    ?: "track_${kotlin.math.abs(caption.hashCode())}"
                scope.launch {
                    try {
                        RepositoryManager.socialRepository.sendMessage(
                            senderId = currentUserId,
                            receiverId = otherUser.id,
                            message = trackMessage(caption, ""),
                            sharedVideoId = trackId,
                            mediaType = "shared_audio",
                            mediaUrl = track.previewUrl,
                            thumbnailUrl = track.artworkUrl,
                            videoDurationSeconds = track.durationSeconds,
                            replyToId = rep?.id,
                            replyToText = rep?.message?.ifEmpty { rep.mediaType }
                        )
                    } catch (_: Exception) {
                        Toast.makeText(context, "Could not share track", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    // Media Preview Dialog (with Instagram Photo Filters + optional caption)
    previewMediaUri?.let { uri ->
        val dispatchUpload: (Uri, String) -> Unit = { finalUri, caption ->
            val rep = replyingToMessage
            replyingToMessage = null
            val withMode = if (disappearingMediaMode != "Keep in Chat") "[$disappearingMediaMode] $caption".trim() else caption
            val finalCaption = if (isSpoilerModeActive && !withMode.contains("[SPOILER]")) "[SPOILER] $withMode".trim() else withMode
            val pending = PendingUpload(
                id = "pending_${UUID.randomUUID().toString().take(8)}",
                uri = finalUri,
                isVideo = previewIsVideo,
                caption = finalCaption,
                replyToId = rep?.id,
                replyToText = rep?.message?.ifEmpty { rep.mediaType }
            )
            previewMediaUri = null
            startUpload(pending)
        }
        MediaSendPreviewDialog(
            mediaUri = uri,
            isVideo = previewIsVideo,
            onSend = { caption -> dispatchUpload(uri, caption) },
            onSendFiltered = { finalUri, caption -> dispatchUpload(finalUri, caption) },
            onDismiss = { previewMediaUri = null }
        )
    }

    // Full-Screen Photo Viewer
    fullScreenPhotoUrl?.let { url ->
        FullScreenPhotoViewer(
            imageUrl = url,
            title = otherUser.username,
            subtitle = fullScreenPhotoSubtitle,
            onDismiss = { fullScreenPhotoUrl = null }
        )
    }

    // Full-Screen Video Viewer
    fullScreenVideoUrl?.let { url ->
        FullScreenVideoViewer(
            videoUrl = url,
            title = otherUser.username,
            subtitle = fullScreenVideoSubtitle,
            onDismiss = { fullScreenVideoUrl = null }
        )
    }
}

@Composable
fun FlagshipMessageBubble(
    message: MessageEntity,
    isMine: Boolean,
    showPeerAvatar: Boolean = true,
    otherUser: User,
    onPhotoClick: (String) -> Unit,
    onVideoClick: (String) -> Unit,
    onReelClick: (String) -> Unit,
    onReply: () -> Unit,
    onReaction: (String) -> Unit,
    onEdit: (String) -> Unit = {},
    onDelete: (Boolean) -> Unit = {},
    onPin: () -> Unit = {},
    onPinForMe: () -> Unit = {},
    onForward: () -> Unit = {},
    filteredReason: String? = null,
    onPeerAvatarClick: () -> Unit = {},
    onViewProfile: (String) -> Unit = {},
    onCallBackClick: (Boolean) -> Unit = {},
    currentUserId: String = "",
    quickReactionEmoji: String = ChatQuickReactionStore.DEFAULT_EMOJI,
    onNavigateRoute: (String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showReactionMenu by remember { mutableStateOf(false) }
    var showEditDialog by remember { mutableStateOf(false) }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var editedText by remember(message.message) { mutableStateOf(message.message) }
    var swipeOffsetX by remember { mutableFloatStateOf(0f) }
    var swipeThresholdHapticFired by remember(message.id) { mutableStateOf(false) }
    val animatedSwipeX by androidx.compose.animation.core.animateFloatAsState(
        targetValue = swipeOffsetX / 3f,
        animationSpec = androidx.compose.animation.core.spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "dm_swipe_reply_x"
    )
    var translatedMsgText by remember(message.id) { mutableStateOf<String?>(null) }
    var isTranslatingMsg by remember(message.id) { mutableStateOf(false) }
    var showTranslatedMsg by remember(message.id) { mutableStateOf(false) }
    var revealFilteredMessage by remember(message.id) { mutableStateOf(false) }
    val isSpoilerMsg = remember(message.message) { message.message.contains("[SPOILER]") }
    var isSpoilerRevealed by remember(message.id) { mutableStateOf(false) }

    Box(modifier = Modifier.fillMaxWidth()) {
        val replyProgress = (kotlin.math.abs(swipeOffsetX) / 90f).coerceIn(0f, 1f)
        if (replyProgress > 0.08f) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .align(if (isMine) Alignment.CenterEnd else Alignment.CenterStart)
                    .padding(horizontal = 8.dp)
                    .size((28f * (0.6f + 0.4f * replyProgress)).dp)
                    .clip(CircleShape)
                    .background(
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.14f + 0.18f * replyProgress)
                    )
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.Reply,
                    contentDescription = "Swipe to reply",
                    tint = MaterialTheme.colorScheme.primary.copy(alpha = replyProgress),
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .offset(x = animatedSwipeX.dp)
            .pointerInput(message.id) {
                detectHorizontalDragGestures(
                    onDragEnd = {
                        if (kotlin.math.abs(swipeOffsetX) > 90f) {
                            onReply()
                        }
                        swipeOffsetX = 0f
                        swipeThresholdHapticFired = false
                    },
                    onDragCancel = {
                        swipeOffsetX = 0f
                        swipeThresholdHapticFired = false
                    },
                    onHorizontalDrag = { _, dragAmount ->
                        val next = (swipeOffsetX + dragAmount).coerceIn(-160f, 160f)
                        swipeOffsetX = next
                        if (kotlin.math.abs(next) >= 90f && !swipeThresholdHapticFired) {
                            swipeThresholdHapticFired = true
                            triggerCrispMicroHaptic(context)
                        } else if (kotlin.math.abs(next) < 70f) {
                            swipeThresholdHapticFired = false
                        }
                    }
                )
            },
        horizontalArrangement = if (isMine) Arrangement.End else Arrangement.Start,
        verticalAlignment = Alignment.Bottom
    ) {
        if (!isMine) {
            if (showPeerAvatar) {
                ChatUserAvatar(
                    userId = otherUser.id,
                    avatarUrl = otherUser.avatarUrl,
                    username = otherUser.username,
                    displayName = otherUser.displayName,
                    size = 28.dp,
                    modifier = Modifier
                        .bounceClick()
                        .clickable { onPeerAvatarClick() }
                )
                Spacer(modifier = Modifier.width(8.dp))
            } else {
                Spacer(modifier = Modifier.width(36.dp))
            }
        }

        Column(
            horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
            modifier = Modifier.widthIn(max = 290.dp)
        ) {
            // Reaction Bar Popup
            AnimatedVisibility(visible = showReactionMenu) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = MaterialTheme.colorScheme.surface,
                    shadowElevation = 6.dp,
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val emojis = remember(quickReactionEmoji) {
                            (listOf(quickReactionEmoji) + listOf("❤️", "😂", "🔥", "👍", "😮", "😢")).distinct().take(6)
                        }
                        emojis.forEach { emoji ->
                            Text(
                                text = emoji,
                                fontSize = 20.sp,
                                modifier = Modifier
                                    .clickable {
                                        onReaction(emoji)
                                        showReactionMenu = false
                                    }
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                        if (!message.isDeleted && message.message.isNotBlank() && message.mediaType == null) {
                            IconButton(
                                onClick = {
                                    showReactionMenu = false
                                    if (showTranslatedMsg) {
                                        showTranslatedMsg = false
                                    } else if (translatedMsgText != null) {
                                        showTranslatedMsg = true
                                    } else if (!isTranslatingMsg) {
                                        isTranslatingMsg = true
                                        scope.launch {
                                            val clean = ChatUpgradeCatalog.stripSystemTags(message.message).trim()
                                            translatedMsgText = com.example.model.GeminiService.translateText(clean, "Hindi")
                                            isTranslatingMsg = false
                                            showTranslatedMsg = true
                                        }
                                    }
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Translate,
                                    contentDescription = "Translate",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        IconButton(
                            onClick = {
                                onReply()
                                showReactionMenu = false
                            },
                            modifier = Modifier.size(28.dp)
                        ) {
                            Icon(
                                Icons.AutoMirrored.Filled.Reply,
                                contentDescription = "Reply",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                        if (!message.isDeleted && message.message.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    val cm = context.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as? android.content.ClipboardManager
                                    cm?.setPrimaryClip(android.content.ClipData.newPlainText("Message", message.message))
                                    Toast.makeText(context, "Message copied", Toast.LENGTH_SHORT).show()
                                    showReactionMenu = false
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.ContentCopy,
                                    contentDescription = "Copy",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (isMine && !message.isDeleted && message.mediaType == null) {
                            IconButton(
                                onClick = {
                                    showReactionMenu = false
                                    showEditDialog = true
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Edit,
                                    contentDescription = "Edit",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                        if (!message.isDeleted) {
                            IconButton(
                                onClick = {
                                    showReactionMenu = false
                                    onPin()
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.PushPin,
                                    contentDescription = "Pin",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    showReactionMenu = false
                                    onPinForMe()
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.BookmarkAdd,
                                    contentDescription = "Pin for me",
                                    tint = MaterialTheme.colorScheme.secondary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    showReactionMenu = false
                                    onForward()
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Share,
                                    contentDescription = "Forward",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                            IconButton(
                                onClick = {
                                    showReactionMenu = false
                                    showDeleteDialog = true
                                },
                                modifier = Modifier.size(28.dp)
                            ) {
                                Icon(
                                    Icons.Default.Delete,
                                    contentDescription = "Delete",
                                    tint = Color(0xFFE53935),
                                    modifier = Modifier.size(17.dp)
                                )
                            }
                        }
                    }
                }
            }

            // Quoted Reply Preview Card
            if (!message.replyToText.isNullOrEmpty()) {
                Surface(
                    shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
                    color = if (isMine) MaterialTheme.colorScheme.primary.copy(alpha = 0.85f) else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 2.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(22.dp)
                                .background(if (isMine) Color.White else MaterialTheme.colorScheme.primary, RoundedCornerShape(2.dp))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = message.replyToText,
                            fontSize = 12.sp,
                            maxLines = 1,
                            color = if (isMine) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.onSurfaceVariant,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // Deleted Message check or Filtered Word check or Main Message Content Box
            if (message.isDeleted) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.padding(vertical = 4.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Block,
                            contentDescription = "Deleted",
                            tint = Color.Gray,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "This message was deleted",
                            fontStyle = androidx.compose.ui.text.font.FontStyle.Italic,
                            color = Color.Gray,
                            fontSize = 13.sp
                        )
                    }
                }
            } else if (filteredReason != null && !revealFilteredMessage) {
                FilteredChatMessagePlaceholder(
                    reason = filteredReason,
                    onRevealClick = { revealFilteredMessage = true }
                )
            } else if (message.mediaType == "call") {
                val payload = (message.mediaUrl ?: "").removePrefix("call://").split("|")
                val callStatusRaw = payload.getOrNull(0)?.ifBlank { "ended" } ?: "ended"
                val callDurationSec = payload.getOrNull(1)?.toIntOrNull() ?: message.videoDurationSeconds
                val callIsVideo = payload.getOrNull(2)?.toBooleanStrictOrNull() ?: false
                val isMissedOrFailed = callStatusRaw == "missed" || callStatusRaw == "declined" || callStatusRaw == "cancelled"
                val callTitle = when (callStatusRaw) {
                    "missed" -> "Missed Call"
                    "declined" -> "Declined Call"
                    "cancelled" -> "Canceled Call"
                    else -> if (isMine) "Outgoing Call" else "Incoming Call"
                }
                val arrowIcon = when {
                    isMissedOrFailed -> Icons.AutoMirrored.Filled.CallMissed
                    isMine -> Icons.AutoMirrored.Filled.CallMade
                    else -> Icons.AutoMirrored.Filled.CallReceived
                }
                val arrowTint = when {
                    isMissedOrFailed -> Color(0xFFFF3B30)
                    isMine -> Color(0xFF34C759)
                    else -> Color(0xFF60A5FA)
                }
                val durationLabel = if (callDurationSec > 0) {
                    String.format(java.util.Locale.US, "%02d:%02d", callDurationSec / 60, callDurationSec % 60)
                } else ""
                val bubbleGradient = if (isMine) {
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(Color(0xFF2E96E0), Color(0xFF7B52E6))
                    )
                } else {
                    androidx.compose.ui.graphics.Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.surfaceVariant,
                            MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.85f)
                        )
                    )
                }
                val primaryText = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface
                val secondaryText = if (isMine) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant

                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = Color.Transparent,
                    modifier = Modifier
                        .widthIn(min = 210.dp, max = 270.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(bubbleGradient)
                        .pointerInput(Unit) {
                            detectTapGestures(
                                onTap = { onCallBackClick(callIsVideo) },
                                onLongPress = { showReactionMenu = !showReactionMenu }
                            )
                        }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = callTitle,
                                color = primaryText,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 14.sp
                            )
                            Spacer(modifier = Modifier.height(3.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    imageVector = arrowIcon,
                                    contentDescription = null,
                                    tint = arrowTint,
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = buildString {
                                        append(formatTime(message.timestamp))
                                        if (durationLabel.isNotEmpty()) append(", $durationLabel")
                                    },
                                    color = secondaryText,
                                    fontSize = 12.sp
                                )
                            }
                        }
                        Box(
                            modifier = Modifier
                                .size(38.dp)
                                .clip(CircleShape)
                                .background(primaryText.copy(alpha = 0.14f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (callIsVideo) Icons.Default.Videocam else Icons.Default.Call,
                                contentDescription = "Call back",
                                tint = primaryText,
                                modifier = Modifier.size(19.dp)
                            )
                        }
                    }
                }
            } else if (message.mediaType == "gift_box") {
                Box(
                    modifier = Modifier.pointerInput(Unit) {
                        detectTapGestures(
                            onLongPress = { showReactionMenu = !showReactionMenu }
                        )
                    }
                ) {
                    com.example.ui.components.InstagramGiftBoxBubble(
                        message = message,
                        isMine = isMine,
                        onClaimCoins = { bonusCoins ->
                            if (!isMine && bonusCoins > 0 && currentUserId.isNotEmpty()) {
                                android.widget.Toast.makeText(
                                    context,
                                    "Gift Box coin claims are server-verified only — client balance credits are disabled.",
                                    android.widget.Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    )
                }
            } else {
                // Check if this is a shared post/reel (Instagram style)
                val sharedMediaMatch = remember(message.id, message.sharedVideoId, message.mediaType, message.message) {
                    extractSharedChatMedia(message)
                }

                if (message.mediaType == "location") {
                    Box(
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures(onLongPress = { showReactionMenu = !showReactionMenu })
                        }
                    ) {
                        ChatLocationBubbleCard(
                            message = message,
                            isMine = isMine,
                            onOpenOnMap = { lat, lon ->
                                try {
                                    val geoUri = android.net.Uri.parse("geo:$lat,$lon?q=$lat,$lon(Shared+Location)")
                                    val mapIntent = android.content.Intent(android.content.Intent.ACTION_VIEW, geoUri)
                                    if (mapIntent.resolveActivity(context.packageManager) != null) {
                                        context.startActivity(mapIntent)
                                    } else {
                                        onNavigateRoute("world_map")
                                    }
                                } catch (_: Exception) {
                                    onNavigateRoute("world_map")
                                }
                            },
                            onStopLive = {
                                if (message.id.isNotBlank()) {
                                    val parsed = com.example.utils.SocialDeepLinkParser.parseChatLocationPayload(message.mediaUrl)
                                    if (parsed != null) {
                                        val stoppedPayload = com.example.utils.SocialDeepLinkParser.formatChatLocationPayload(parsed.latitude, parsed.longitude, 0)
                                        scope.launch {
                                            runCatching {
                                                RepositoryManager.firestore.collection("messages")
                                                    .document(message.id)
                                                    .update(mapOf("mediaUrl" to stoppedPayload, "message" to "Location sharing ended"))
                                            }
                                            Toast.makeText(context, "Live location stopped", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }
                            }
                        )
                    }
                } else if (message.mediaType == "poll") {
                    Box(
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures(onLongPress = { showReactionMenu = !showReactionMenu })
                        }
                    ) {
                        ChatPollBubbleCard(
                            message = message,
                            currentUserId = currentUserId,
                            isMine = isMine
                        )
                    }
                } else if (sharedMediaMatch != null && sharedMediaMatch.mediaType == "story") {
                    val storyId = sharedMediaMatch.postId.orEmpty()
                    Box(
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures(onLongPress = { showReactionMenu = !showReactionMenu })
                        }
                    ) {
                        ChatStoryPreviewCard(
                            storyId = storyId,
                            fallbackThumbnail = message.thumbnailUrl.orEmpty().ifEmpty { message.mediaUrl.orEmpty() },
                            note = ChatUpgradeCatalog.stripSystemTags(message.message),
                            isMine = isMine,
                            onOpenStory = { id ->
                                if (id.isNotBlank()) {
                                    onNavigateRoute("story_viewer/${android.net.Uri.encode(id)}")
                                } else {
                                    Toast.makeText(context, "Story unavailable", Toast.LENGTH_SHORT).show()
                                }
                            }
                        )
                    }
                } else if (sharedMediaMatch != null && sharedMediaMatch.mediaType == "profile") {
                    val profileTarget = sharedMediaMatch.postId.orEmpty()
                    Box(
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures(onLongPress = { showReactionMenu = !showReactionMenu })
                        }
                    ) {
                        ChatProfilePreviewCard(
                            profileTarget = profileTarget,
                            fallbackAvatar = message.thumbnailUrl.orEmpty().ifEmpty { message.mediaUrl.orEmpty() },
                            note = ChatUpgradeCatalog.stripSystemTags(message.message),
                            isMine = isMine,
                            onOpenProfile = { uidOrHandle ->
                                if (uidOrHandle.isNotBlank()) {
                                    onViewProfile(uidOrHandle)
                                }
                            }
                        )
                    }
                } else if (sharedMediaMatch != null) {
                    val extractedPostId = sharedMediaMatch.postId

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .pointerInput(Unit) {
                                    detectTapGestures(
                                        onLongPress = { showReactionMenu = !showReactionMenu }
                                    )
                                }
                        ) {
                            InstagramSharedMediaBubble(
                                postId = extractedPostId,
                                mediaUrl = message.mediaUrl,
                                thumbnailUrl = message.thumbnailUrl,
                                mediaType = sharedMediaMatch.mediaType,
                                messageCaption = message.message,
                                isMine = isMine,
                                onMediaClick = { pId, mUrl, isVid ->
                                    if (pId.isNotEmpty()) {
                                        onReelClick(pId)
                                    } else if (mUrl.isNotEmpty()) {
                                        if (isVid) onVideoClick(mUrl) else onPhotoClick(mUrl)
                                    }
                                },
                                onAuthorClick = { uid ->
                                    if (uid.isNotBlank()) onViewProfile(uid)
                                }
                            )
                        }

                        // Floating Side Action Circles (Forward + Remix/Cut — Image 9 Style)
                        if (!isMine) {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF262629))
                                        .clickable {
                                            val targetId = extractedPostId ?: ""
                                            if (targetId.isNotEmpty()) onReelClick(targetId)
                                            else onReaction("🔥")
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.AutoMirrored.Filled.Send,
                                        contentDescription = "Forward",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                                Box(
                                    modifier = Modifier
                                        .size(34.dp)
                                        .clip(CircleShape)
                                        .background(Color(0xFF262629))
                                        .clickable {
                                            val targetId = extractedPostId ?: ""
                                            if (targetId.isNotEmpty()) onReelClick(targetId)
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.ContentCut,
                                        contentDescription = "Remix",
                                        tint = Color.White,
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                } else if (message.mediaType == "shared_audio") {
                    Box(
                        modifier = Modifier.pointerInput(Unit) {
                            detectTapGestures(onLongPress = { showReactionMenu = !showReactionMenu })
                        }
                    ) {
                        SharedTrackCard(
                            message = message,
                            navigate = { route -> onNavigateRoute(route) }
                        )
                    }
                } else {
                    val bubbleShape = RoundedCornerShape(
                        topStart = 22.dp,
                        topEnd = 22.dp,
                        bottomStart = if (isMine) 22.dp else 6.dp,
                        bottomEnd = if (isMine) 6.dp else 22.dp
                    )
                    val messageEffect = remember(message.message) {
                        val stripped = message.message
                            .replace("[VANISH]", "")
                            .replace("[SPOILER]", "")
                            .trimStart()
                        com.example.ui.chat.ChatMessageEffect.parse(stripped).first
                    }
                    Box(
                        modifier = Modifier
                            .clip(bubbleShape)
                            .then(
                                when {
                                    messageEffect != null -> {
                                        Modifier.background(
                                            androidx.compose.ui.graphics.Brush.horizontalGradient(
                                                messageEffect.colors
                                            )
                                        )
                                    }
                                    isMine -> {
                                        Modifier.background(
                                            androidx.compose.ui.graphics.Brush.linearGradient(
                                                listOf(
                                                    Color(0xFF0A84FF),
                                                    Color(0xFF5E5CE6)
                                                )
                                            )
                                        )
                                    }
                                    else -> {
                                        Modifier
                                            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.78f))
                                            .border(
                                                width = 0.8.dp,
                                                color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.1f),
                                                shape = bubbleShape
                                            )
                                    }
                                }
                            )
                            .pointerInput(Unit) {
                                detectTapGestures(
                                    onLongPress = { showReactionMenu = !showReactionMenu }
                                )
                            }
                    ) {
                        Column {
                            // CASE 0: NOTE REPLY BADGE
                            if (message.mediaType == "NOTE_REPLY") {
                                Surface(
                                    color = if (isMine) Color.White.copy(alpha = 0.2f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                                    shape = RoundedCornerShape(8.dp),
                                    modifier = Modifier.padding(start = 10.dp, end = 10.dp, top = 8.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Text(
                                            text = "💭 ${message.replyToText ?: "Replying to note"}",
                                            fontSize = 12.sp,
                                            color = if (isMine) Color.White.copy(alpha = 0.9f) else MaterialTheme.colorScheme.primary,
                                            fontWeight = FontWeight.Medium
                                        )
                                    }
                                }
                            }

                            val isSnapOnce = message.message.contains("[View Once]", ignoreCase = true)
                            val isSnapReplay = message.message.contains("[Allow Replay]", ignoreCase = true)
                            val isEphemeralSnap = (isSnapOnce || isSnapReplay) && !message.mediaUrl.isNullOrEmpty() && (message.mediaType == "image" || message.mediaType == "video")
                            var showSnapCountdownViewer by remember(message.id) { mutableStateOf(false) }
                            val snapPrefs = remember { context.getSharedPreferences("si_snap_views", android.content.Context.MODE_PRIVATE) }
                            var snapViewCount by remember(message.id) { mutableIntStateOf(snapPrefs.getInt(message.id, 0)) }
                            val maxAllowedViews = if (isSnapReplay) 2 else 1

                            if (isEphemeralSnap) {
                                val canOpenSnap = isMine || snapViewCount < maxAllowedViews
                                val accentSnap = if (message.mediaType == "video") Color(0xFFA855F7) else Color(0xFFFF1744)
                                Surface(
                                    onClick = {
                                        if (!canOpenSnap) {
                                            Toast.makeText(context, "Snap already opened and expired!", Toast.LENGTH_SHORT).show()
                                        } else {
                                            if (!isMine) {
                                                snapViewCount += 1
                                                snapPrefs.edit().putInt(message.id, snapViewCount).apply()
                                            }
                                            showSnapCountdownViewer = true
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    color = if (canOpenSnap) accentSnap.copy(alpha = 0.22f) else Color(0xFF1F222A),
                                    border = androidx.compose.foundation.BorderStroke(1.2.dp, if (canOpenSnap) accentSnap else Color.Gray.copy(alpha = 0.35f)),
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .widthIn(min = 190.dp, max = 250.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(28.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(if (canOpenSnap) accentSnap else Color.Gray.copy(alpha = 0.4f)),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(
                                                imageVector = if (!canOpenSnap) Icons.Default.MarkChatRead else if (message.mediaType == "video") Icons.Default.Videocam else Icons.Default.CameraAlt,
                                                contentDescription = null,
                                                tint = Color.White,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = when {
                                                    isMine -> if (message.mediaType == "video") "Sent Video Snap (10s)" else "Sent Snap (10s)"
                                                    !canOpenSnap -> "Opened • Snap Expired"
                                                    snapViewCount == 1 && isSnapReplay -> "Tap to Replay Snap (1 left)"
                                                    message.mediaType == "video" -> "New Video Snap • Tap to view"
                                                    else -> "New Snap • Tap to view"
                                                },
                                                color = if (isMine) Color.White else if (canOpenSnap) Color.White else Color.Gray,
                                                fontSize = 12.5.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                            Text(
                                                text = if (isSnapReplay) "Allow Replay • 10s Timer" else "View Once • 10s Timer",
                                                color = (if (isMine) Color.White else Color.LightGray).copy(alpha = 0.72f),
                                                fontSize = 10.5.sp
                                            )
                                        }
                                    }
                                }
                                if (showSnapCountdownViewer && !message.mediaUrl.isNullOrEmpty()) {
                                    EphemeralSnapTimerDialog(
                                        mediaUrl = message.mediaUrl,
                                        isVideo = message.mediaType == "video",
                                        senderName = if (isMine) "You" else otherUser.username,
                                        onDismiss = { showSnapCountdownViewer = false }
                                    )
                                }
                            } else if (message.mediaType == "image" && !message.mediaUrl.isNullOrEmpty()) {
                                com.example.ui.effects.GoldSpoilerRevealerBox(
                                    isSpoiler = isSpoilerMsg,
                                    isRevealed = isSpoilerRevealed,
                                    onReveal = { isSpoilerRevealed = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 160.dp, max = 280.dp)
                                        .clickable {
                                            if (isSpoilerMsg && !isSpoilerRevealed) {
                                                isSpoilerRevealed = true
                                            } else {
                                                onPhotoClick(message.mediaUrl)
                                            }
                                        }
                                ) {
                                    SubcomposeAsyncImage(
                                        model = message.mediaUrl,
                                        contentDescription = "Shared Photo",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 160.dp, max = 280.dp),
                                        contentScale = ContentScale.Crop,
                                        loading = {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(200.dp),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                CircularProgressIndicator(
                                                    modifier = Modifier.size(32.dp),
                                                    color = if (isMine) Color.White else MaterialTheme.colorScheme.primary
                                                )
                                            }
                                        },
                                        error = {
                                            Box(
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(180.dp)
                                                    .background(Color.DarkGray.copy(alpha = 0.5f)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                                    Icon(Icons.Default.BrokenImage, contentDescription = "Error", tint = Color.LightGray)
                                                    Text("Failed to load photo", color = Color.LightGray, fontSize = 12.sp)
                                                }
                                            }
                                        }
                                    )
                                }
                            }

                            // CASE 2: VIDEO MESSAGE (Regular uploaded video)
                            if (!isEphemeralSnap && message.mediaType == "video" && !message.mediaUrl.isNullOrEmpty()) {
                                com.example.ui.effects.GoldSpoilerRevealerBox(
                                    isSpoiler = isSpoilerMsg,
                                    isRevealed = isSpoilerRevealed,
                                    onReveal = { isSpoilerRevealed = true },
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 160.dp, max = 260.dp)
                                        .clickable {
                                            if (isSpoilerMsg && !isSpoilerRevealed) {
                                                isSpoilerRevealed = true
                                            } else {
                                                onVideoClick(message.mediaUrl)
                                            }
                                        }
                                ) {
                                    AsyncImage(
                                        model = message.thumbnailUrl ?: message.mediaUrl,
                                        contentDescription = "Video Thumbnail",
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .heightIn(min = 160.dp, max = 260.dp),
                                        contentScale = ContentScale.Crop
                                    )

                                    Box(
                                        modifier = Modifier
                                            .align(Alignment.Center)
                                            .size(52.dp)
                                            .clip(CircleShape)
                                            .background(Color.Black.copy(alpha = 0.65f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.PlayArrow,
                                            contentDescription = "Play Video",
                                            tint = Color.White,
                                            modifier = Modifier.size(34.dp)
                                        )
                                    }

                                    if (message.videoDurationSeconds > 0) {
                                        Box(
                                            modifier = Modifier
                                                .align(Alignment.BottomEnd)
                                                .padding(8.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(Color.Black.copy(alpha = 0.7f))
                                                .padding(horizontal = 6.dp, vertical = 2.dp)
                                        ) {
                                            Text(
                                                text = formatDurationSeconds(message.videoDurationSeconds),
                                                color = Color.White,
                                                fontSize = 11.sp,
                                                fontWeight = FontWeight.Bold
                                            )
                                        }
                                    }
                                }
                            }

                            // CASE 4: VOICE MESSAGE (with optional Voice Changer Filter pitch/speed)
                            if ((message.mediaType == "voice" || message.mediaType == "audio") && !message.mediaUrl.isNullOrEmpty()) {
                                val parsedVoiceFilter = remember(message.message) {
                                    ChatUpgradeCatalog.parseVoiceFilterFromCaption(message.message)
                                }
                                VoiceMessageBubbleItem(
                                    audioUrl = message.mediaUrl,
                                    durationSeconds = message.videoDurationSeconds,
                                    isMine = isMine,
                                    voiceFilter = parsedVoiceFilter
                                )
                            }

                            // CASE 5: STICKER OR GIF MESSAGE
                            if ((message.mediaType == "sticker" || message.mediaType == "gif") && !message.mediaUrl.isNullOrEmpty()) {
                                val context = androidx.compose.ui.platform.LocalContext.current
                                val imageLoader = remember {
                                    coil.ImageLoader.Builder(context)
                                        .components {
                                            if (android.os.Build.VERSION.SDK_INT >= 28) {
                                                add(coil.decode.ImageDecoderDecoder.Factory())
                                            } else {
                                                add(coil.decode.GifDecoder.Factory())
                                            }
                                        }
                                        .build()
                                }
                                Box(
                                    modifier = Modifier
                                        .padding(4.dp)
                                        .sizeIn(maxWidth = 180.dp, maxHeight = 180.dp)
                                ) {
                                    AsyncImage(
                                        model = coil.request.ImageRequest.Builder(context)
                                            .data(message.mediaUrl)
                                            .crossfade(true)
                                            .build(),
                                        imageLoader = imageLoader,
                                        contentDescription = if (message.mediaType == "sticker") "Sticker" else "GIF",
                                        modifier = Modifier
                                            .sizeIn(maxWidth = 180.dp, maxHeight = 180.dp)
                                            .clip(RoundedCornerShape(12.dp)),
                                        contentScale = ContentScale.Fit
                                    )
                                }
                            }

                            // Caption or Text Message (strip internal [VANISH] and [VOICE:*] tags cleanly)
                            val isVanishTagged = message.message.contains("[VANISH]")
                            val cleanDisplayText = remember(message.message) {
                                ChatUpgradeCatalog.stripSystemTags(message.message)
                            }
                            val isVoiceMedia = message.mediaType == "voice" || message.mediaType == "audio"
                            val showText = cleanDisplayText.isNotBlank() &&
                                    !isVoiceMedia &&
                                    !(message.mediaType != null && (cleanDisplayText == "📷 Photo" || cleanDisplayText == "🎥 Video" || cleanDisplayText == "🎙️ Voice message" || message.mediaType == "sticker" || message.mediaType == "gif"))

                            if (isVanishTagged) {
                                Text(
                                    text = "👻 Vanish",
                                    color = Color(0xFFD8B4FE),
                                    fontSize = 10.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(start = 14.dp, top = 6.dp)
                                )
                            }

                            if (showText) {
                                com.example.ui.effects.GoldSpoilerRevealerBox(
                                    isSpoiler = isSpoilerMsg && message.mediaType == null,
                                    isRevealed = isSpoilerRevealed,
                                    isTextContent = true,
                                    onReveal = { isSpoilerRevealed = true }
                                ) {
                                    if (messageEffect != null) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)
                                        ) {
                                            Text(
                                                text = messageEffect.emoji,
                                                fontSize = 18.sp
                                            )
                                            Text(
                                                text = cleanDisplayText,
                                                color = Color.White,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.SemiBold
                                            )
                                        }
                                    } else {
                                        Text(
                                            text = cleanDisplayText,
                                            color = if (isMine) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                            fontSize = 15.sp,
                                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
                                        )
                                    }
                                }
                                val matchedSocialUrl = remember(cleanDisplayText) {
                                    Regex("""https?://(?:socialindia-2cdf0\.web\.app|socialindia\.app|upload\.app/socialindia)[^\s]*|socialindia://[^\s]+""")
                                        .find(cleanDisplayText)?.value
                                }
                                if (!matchedSocialUrl.isNullOrBlank()) {
                                    RichSocialLinkPreviewCard(
                                        url = matchedSocialUrl,
                                        onOpenPostOrVideo = { id -> onReelClick(id) },
                                        onOpenProfile = { u -> onViewProfile(u) },
                                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                                    )
                                }
                            }

                            val isStoryMentionMsg = !isMine && (
                                message.message.contains("mentioned you in", ignoreCase = true) ||
                                    message.mediaType.equals("STORY_MENTION", ignoreCase = true) ||
                                    (message.message.contains("story", ignoreCase = true) && !message.mediaUrl.isNullOrEmpty())
                                )
                            var showStoryRepostCreator by remember { mutableStateOf(false) }
                            if (isStoryMentionMsg) {
                                Surface(
                                    shape = RoundedCornerShape(14.dp),
                                    color = Color(0xFF0095F6),
                                    modifier = Modifier
                                        .padding(horizontal = 10.dp, vertical = 6.dp)
                                        .clickable {
                                            triggerCrispMicroHaptic(context, strong = true)
                                            showStoryRepostCreator = true
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AddCircleOutline,
                                            contentDescription = "Add to your story",
                                            tint = Color.White,
                                            modifier = Modifier.size(15.dp)
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text(
                                            text = "Add this to your story",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.ExtraBold
                                        )
                                    }
                                }
                            }
                            if (showStoryRepostCreator) {
                                val targetMedia = message.mediaUrl?.ifBlank { message.thumbnailUrl ?: "" } ?: ""
                                StoryCreatorDialog(
                                    onDismiss = { showStoryRepostCreator = false },
                                    initialMediaUri = if (targetMedia.isNotBlank()) Uri.parse(targetMedia) else null,
                                    repostVideoUrl = targetMedia.ifBlank { null },
                                    mentionedUserId = otherUser.id,
                                    mentionedUsername = otherUser.username,
                                    initialText = "@${otherUser.username}",
                                    isReback = true
                                )
                            }
                        }
                    }
                }
            }

            // Optional In-Chat DM Translation Pill (reuses GeminiService)
            AnimatedVisibility(visible = isTranslatingMsg || (showTranslatedMsg && !translatedMsgText.isNullOrBlank())) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f),
                    modifier = Modifier
                        .padding(top = 3.dp)
                        .clickable { showTranslatedMsg = !showTranslatedMsg }
                ) {
                    Text(
                        text = if (isTranslatingMsg) "Translating…" else "Translated: ${translatedMsgText.orEmpty()} (tap to hide)",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Attached Reaction Badge
            if (!message.reaction.isNullOrEmpty()) {
                Box(
                    modifier = Modifier
                        .offset(y = (-8).dp)
                        .padding(horizontal = 6.dp)
                        .shadow(2.dp, CircleShape)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surface)
                        .clickable { onReaction(message.reaction) }
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                ) {
                    Text(text = message.reaction, fontSize = 13.sp)
                }
            }

            // Timestamp and Status Checkmarks
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(top = 2.dp, end = 2.dp)
            ) {
                Text(
                    text = formatTime(message.timestamp) + if (message.isEdited) " • Edited" else "",
                    fontSize = 11.sp,
                    color = Color.Gray
                )
                if (isMine) {
                    Spacer(modifier = Modifier.width(4.dp))
                    when (message.status) {
                        "sending" -> {
                            CircularProgressIndicator(
                                modifier = Modifier.size(10.dp),
                                strokeWidth = 1.5.dp,
                                color = Color.Gray
                            )
                        }
                        "read" -> {
                            Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = "Read",
                                tint = Color(0xFF34B7F1),
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        "delivered" -> {
                            Icon(
                                imageVector = Icons.Default.DoneAll,
                                contentDescription = "Delivered",
                                tint = Color.Gray,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        "failed" -> {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "Failed",
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                        else -> { // "sent"
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Sent",
                                tint = Color.Gray,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
            }
        }
    }
    }

    // Edit Dialog
    if (showEditDialog) {
        AlertDialog(
            onDismissRequest = { showEditDialog = false },
            title = { Text("Edit Message", fontWeight = FontWeight.Bold) },
            text = {
                OutlinedTextField(
                    value = editedText,
                    onValueChange = { editedText = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Message") },
                    maxLines = 4
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val trimmed = editedText.trim()
                        if (trimmed.isNotBlank()) {
                            onEdit(trimmed)
                            showEditDialog = false
                        }
                    }
                ) {
                    Text("Save", fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    // Delete Dialog
    if (showDeleteDialog) {
        AlertDialog(
            onDismissRequest = { showDeleteDialog = false },
            title = { Text("Delete Message?", fontWeight = FontWeight.Bold) },
            text = { Text("Are you sure you want to delete this message?") },
            confirmButton = {
                Column(horizontalAlignment = Alignment.End) {
                    if (isMine) {
                        TextButton(
                            onClick = {
                                onDelete(true)
                                showDeleteDialog = false
                            }
                        ) {
                            Text("Unsend", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                        }
                    }
                    TextButton(
                        onClick = {
                            onDelete(false)
                            showDeleteDialog = false
                        }
                    ) {
                        Text("Delete for you", color = Color(0xFFE53935))
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

/**
 * Bubble displaying playable voice message with waveform simulation
 */
@Composable
fun VoiceMessageBubbleItem(
    audioUrl: String,
    durationSeconds: Int,
    isMine: Boolean,
    voiceFilter: VoiceFilterSpec = ChatUpgradeCatalog.VOICE_FILTERS.first()
) {
    val voicePlayer = remember { com.example.utils.VoicePlayerHelper() }
    val isPlaying by voicePlayer.isPlaying.collectAsState()
    val currentPositionMs by voicePlayer.currentPositionMs.collectAsState()
    val totalDurationMs by voicePlayer.totalDurationMs.collectAsState()

    DisposableEffect(audioUrl) {
        onDispose {
            voicePlayer.release()
        }
    }

    Column(modifier = Modifier.fillMaxWidth()) {
        if (voiceFilter.id != "original") {
            Text(
                text = "${voiceFilter.emoji} ${voiceFilter.name} Filter",
                color = if (isMine) Color(0xFFFFF59D) else Color(0xFF00F0FF),
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(start = 12.dp, top = 6.dp)
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(
                onClick = {
                    voicePlayer.playOrPause(
                        url = audioUrl,
                        pitch = voiceFilter.pitch,
                        speed = voiceFilter.speed
                    )
                },
            modifier = Modifier
                .size(40.dp)
                .background(
                    if (isMine) Color.White.copy(alpha = 0.25f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                    CircleShape
                )
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pause Voice Note" else "Play Voice Note",
                tint = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(24.dp)
            )
        }

        Spacer(modifier = Modifier.width(10.dp))

        Column(modifier = Modifier.weight(1f)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(24.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                val heights = listOf(8, 14, 20, 12, 18, 22, 16, 10, 14, 24, 18, 12, 20, 16, 12, 8, 18, 22, 14, 10)
                val progress = if (totalDurationMs > 0) (currentPositionMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f) else 0f
                val activeCount = (heights.size * progress).toInt()

                heights.forEachIndexed { index, h ->
                    val isActive = index <= activeCount
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(h.dp)
                            .background(
                                color = if (isActive) {
                                    if (isMine) Color.White else MaterialTheme.colorScheme.primary
                                } else {
                                    if (isMine) Color.White.copy(alpha = 0.4f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.3f)
                                },
                                shape = RoundedCornerShape(2.dp)
                            )
                    )
                }
            }

            Spacer(modifier = Modifier.height(4.dp))

            val displayDuration = if (isPlaying && currentPositionMs > 0) {
                formatDurationSeconds(currentPositionMs / 1000)
            } else {
                formatDurationSeconds(durationSeconds)
            }
            val currentSpeed by voicePlayer.playbackSpeed.collectAsState()
            val speedLabel = when (currentSpeed) {
                1.5f -> "1.5x"
                2.0f -> "2x"
                else -> "1x"
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = displayDuration,
                    fontSize = 11.sp,
                    color = if (isMine) Color.White.copy(alpha = 0.8f) else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
                )
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isMine) Color.White.copy(alpha = 0.22f) else MaterialTheme.colorScheme.primary.copy(alpha = 0.14f),
                    modifier = Modifier.clickable { voicePlayer.cyclePlaybackSpeed() }
                ) {
                    Text(
                        text = speedLabel,
                        fontSize = 10.sp,
                        fontWeight = FontWeight.Bold,
                        color = if (isMine) Color.White else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                    )
                }
            }
        }
        }
    }
}

/**
 * Bubble shown when media is being uploaded locally or failed to upload.
 */
@Composable
fun PendingUploadBubble(
    pending: PendingUpload,
    progress: Int,
    isFailed: Boolean,
    onRetry: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.End
    ) {
        Column(
            horizontalAlignment = Alignment.End,
            modifier = Modifier.widthIn(max = 280.dp)
        ) {
            Box(
                modifier = Modifier
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.primaryContainer)
            ) {
                Column {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        SubcomposeAsyncImage(
                            model = pending.uri,
                            contentDescription = "Pending Media",
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(180.dp),
                            contentScale = ContentScale.Crop
                        )

                        // Dark overlay with indicator or retry
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.Black.copy(alpha = 0.5f)),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isFailed) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.clickable { onRetry() }
                                ) {
                                    Icon(
                                        Icons.Default.Refresh,
                                        contentDescription = "Retry",
                                        tint = Color.White,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text("Upload failed. Tap to retry", color = Color.White, fontSize = 12.sp)
                                }
                            } else {
                                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                    CircularProgressIndicator(
                                        progress = { progress / 100f },
                                        color = Color.White,
                                        strokeWidth = 3.dp,
                                        modifier = Modifier.size(36.dp)
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text("$progress%", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                    }

                    if (pending.caption.isNotBlank()) {
                        Text(
                            text = pending.caption,
                            fontSize = 14.sp,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (isFailed) "Failed" else "Sending...",
                fontSize = 11.sp,
                color = if (isFailed) MaterialTheme.colorScheme.error else Color.Gray
            )
        }
    }
}

@Composable
fun AttachmentOptionItem(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    containerColor: Color,
    tintColor: Color,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = null,
            onClick = onClick
        )
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(CircleShape)
                .background(containerColor),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = tintColor,
                modifier = Modifier.size(28.dp)
            )
        }
        Spacer(modifier = Modifier.height(6.dp))
        Text(text = label, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

fun formatTime(timestamp: Long): String {
    val formatter = SimpleDateFormat("h:mm a", Locale.getDefault())
    return formatter.format(Date(timestamp))
}

@Composable
fun EphemeralSnapTimerDialog(
    mediaUrl: String,
    isVideo: Boolean,
    senderName: String,
    onDismiss: () -> Unit
) {
    var secondsLeft by remember { mutableIntStateOf(10) }
    LaunchedEffect(Unit) {
        while (secondsLeft > 0) {
            kotlinx.coroutines.delay(1000L)
            secondsLeft -= 1
        }
        onDismiss()
    }
    androidx.compose.ui.window.Dialog(
        onDismissRequest = onDismiss,
        properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable { onDismiss() }
        ) {
            if (isVideo) {
                FullScreenVideoViewer(
                    videoUrl = mediaUrl,
                    title = "👻 $senderName's Snap",
                    subtitle = "${secondsLeft}s remaining",
                    onDismiss = onDismiss
                )
            } else {
                AsyncImage(
                    model = mediaUrl,
                    contentDescription = "Ephemeral Snap",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Row(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(shape = RoundedCornerShape(14.dp), color = Color.Black.copy(alpha = 0.65f)) {
                    Text(
                        text = "👻 $senderName • Ephemeral Snap",
                        color = Color(0xFFFFFC00),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                Surface(shape = CircleShape, color = Color(0xFFFF1744)) {
                    Text(
                        text = "${secondsLeft}s",
                        color = Color.White,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
        }
    }
}

@Composable
fun RichSocialLinkPreviewCard(
    url: String,
    onOpenPostOrVideo: (String) -> Unit,
    onOpenProfile: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val parsed = remember(url) {
        val uri = runCatching { Uri.parse(url) }.getOrNull()
        val videoParam = uri?.getQueryParameter("video") ?: uri?.getQueryParameter("reel") ?: uri?.getQueryParameter("post")
        val userParam = uri?.getQueryParameter("u") ?: uri?.getQueryParameter("user") ?: uri?.getQueryParameter("profile")
        val segs = uri?.pathSegments.orEmpty()
        when {
            !videoParam.isNullOrBlank() -> "MEDIA" to videoParam
            !userParam.isNullOrBlank() -> "PROFILE" to userParam
            segs.size >= 2 && (segs[0] == "reel" || segs[0] == "post" || segs[0] == "p" || segs[0] == "video") -> "MEDIA" to segs[1]
            segs.size >= 2 && (segs[0] == "u" || segs[0] == "profile") -> "PROFILE" to segs[1]
            else -> "HOME" to ""
        }
    }
    var thumbUrl by remember(url) { mutableStateOf("") }
    var titleText by remember(url) { mutableStateOf("Social India ${if (parsed.first == "PROFILE") "Creator Profile" else "Post & Reel"}") }
    var subText by remember(url) { mutableStateOf(url) }
    val context = LocalContext.current

    LaunchedEffect(parsed) {
        if (parsed.first == "MEDIA" && parsed.second.isNotBlank()) {
            runCatching {
                val doc = RepositoryManager.firestore.collection("posts").document(parsed.second).get().await()
                if (doc.exists()) {
                    thumbUrl = doc.getString("thumbnailUrl")?.ifBlank { null } ?: doc.getString("postUrl").orEmpty()
                    val uname = doc.getString("username") ?: "Creator"
                    val cap = doc.getString("caption").orEmpty()
                    titleText = "@$uname on Social India"
                    if (cap.isNotBlank()) subText = cap
                }
            }
        } else if (parsed.first == "PROFILE" && parsed.second.isNotBlank()) {
            titleText = "@${parsed.second.removePrefix("@")} on Social India"
            subText = "Tap to view profile, reels & posts"
        }
    }

    Surface(
        onClick = {
            when (parsed.first) {
                "MEDIA" -> if (parsed.second.isNotBlank()) onOpenPostOrVideo(parsed.second)
                "PROFILE" -> if (parsed.second.isNotBlank()) onOpenProfile(parsed.second)
                else -> runCatching { context.startActivity(android.content.Intent(android.content.Intent.ACTION_VIEW, Uri.parse(url))) }
            }
        },
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF141824),
        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.45f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFF1F2638)),
                contentAlignment = Alignment.Center
            ) {
                if (thumbUrl.isNotBlank()) {
                    AsyncImage(model = thumbUrl, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
                } else {
                    Icon(
                        imageVector = if (parsed.first == "PROFILE") Icons.Default.Person else Icons.Default.PlayCircleFilled,
                        contentDescription = null,
                        tint = Color(0xFF00E5FF),
                        modifier = Modifier.size(28.dp)
                    )
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(titleText, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(subText, color = Color.White.copy(alpha = 0.72f), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("Open in Social India ↗", color = Color(0xFF00E5FF), fontSize = 10.5.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * Instagram-style inline incoming typing bubble with 28dp peer avatar and
 * 3 smoothly staggered bouncing wave dots inside a rounded grey pill.
 */
@Composable
fun InstagramTypingBubbleRow(
    otherUser: User,
    modifier: Modifier = Modifier
) {
    val reducedMotion = com.example.ui.motion.rememberReducedMotionEnabled()
    val transition = rememberInfiniteTransition(label = "ig_typing_wave")
    val isDark = androidx.compose.foundation.isSystemInDarkTheme()
    val bubbleBg = if (isDark) Color(0xFF262626) else Color(0xFFEFEFF1)
    val dotBaseColor = if (isDark) Color(0xFFD1D5DB) else Color(0xFF6B7280)

    val dotOffsets = (0..2).map { index ->
        if (reducedMotion) {
            remember { mutableFloatStateOf(0f) }
        } else {
            transition.animateFloat(
                initialValue = 0f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 720, delayMillis = index * 140, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "typing_dot_$index"
            )
        }
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.Start
    ) {
        ChatUserAvatar(
            userId = otherUser.id,
            avatarUrl = otherUser.avatarUrl,
            username = otherUser.username,
            displayName = otherUser.displayName,
            size = 28.dp,
            enableStoryTap = false
        )
        Spacer(modifier = Modifier.width(8.dp))
        Surface(
            shape = RoundedCornerShape(
                topStart = 18.dp,
                topEnd = 18.dp,
                bottomEnd = 18.dp,
                bottomStart = 6.dp
            ),
            color = bubbleBg
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                dotOffsets.forEach { phase ->
                    val v = phase.value
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .graphicsLayer {
                                translationY = -5f * v
                                val s = 0.85f + (0.3f * v)
                                scaleX = s
                                scaleY = s
                                alpha = 0.45f + (0.55f * v)
                            }
                            .clip(CircleShape)
                            .background(dotBaseColor)
                    )
                }
            }
        }
    }
}

/**
 * Rich Instagram-style Story Preview Card inside Messenger DM.
 * Fetches live story metadata & thumbnail from Firestore, NEVER shows raw URL text,
 * and opens StoryViewer directly on tap (never Reels).
 */
@Composable
fun ChatStoryPreviewCard(
    storyId: String,
    fallbackThumbnail: String,
    note: String,
    isMine: Boolean,
    onOpenStory: (String) -> Unit
) {
    var creatorName by remember(storyId) { mutableStateOf("Story") }
    var creatorAvatar by remember(storyId) { mutableStateOf("") }
    var thumbUrl by remember(storyId, fallbackThumbnail) { mutableStateOf(fallbackThumbnail) }
    var isExpired by remember(storyId) { mutableStateOf(false) }
    var isVerified by remember(storyId) { mutableStateOf(false) }

    LaunchedEffect(storyId) {
        if (storyId.isBlank()) return@LaunchedEffect
        try {
            val doc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                RepositoryManager.firestore.collection("stories").document(storyId).get().await()
            }
            if (doc != null && doc.exists()) {
                creatorName = doc.getString("username").orEmpty().ifBlank { "Creator" }
                creatorAvatar = doc.getString("avatarUrl").orEmpty()
                val media = (doc.getString("mediaUrl") ?: doc.getString("imageUrl") ?: doc.getString("videoUrl")).orEmpty()
                if (media.isNotBlank()) thumbUrl = media
                val exp = doc.getLong("expiresAt") ?: 0L
                isExpired = exp > 0L && exp < System.currentTimeMillis()
                isVerified = doc.getBoolean("isVerified") ?: false
            } else {
                isExpired = true
            }
        } catch (_: Exception) {
            // Keep fallback preview gracefully
        }
    }

    val cleanNote = remember(note) {
        val stripped = note.trim()
        if (stripped.startsWith("http://", true) || stripped.startsWith("https://", true) || stripped.startsWith("socialindia://", true)) ""
        else stripped
    }

    val storyRingBrush = remember {
        androidx.compose.ui.graphics.Brush.linearGradient(
            listOf(Color(0xFFFEDA75), Color(0xFFFA7E1E), Color(0xFFD62976), Color(0xFF962FBF), Color(0xFF4F5BD5))
        )
    }

    Column(
        horizontalAlignment = if (isMine) Alignment.End else Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Box(
            modifier = Modifier
                .width(168.dp)
                .height(242.dp)
                .clip(RoundedCornerShape(20.dp))
                .border(2.dp, if (isExpired) androidx.compose.ui.graphics.SolidColor(Color.Gray.copy(alpha = 0.5f)) else storyRingBrush, RoundedCornerShape(20.dp))
                .background(Color(0xFF141418))
                .clickable { onOpenStory(storyId) }
        ) {
            if (thumbUrl.isNotBlank() && !isExpired) {
                coil.compose.AsyncImage(
                    model = thumbUrl,
                    contentDescription = "Shared Story",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            androidx.compose.ui.graphics.Brush.verticalGradient(
                                listOf(Color(0xFF27272A), Color(0xFF18181B))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Icon(
                            imageVector = Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(30.dp)
                        )
                        Text(
                            text = if (isExpired) "Story unavailable" else "Tap to view story",
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }

            // Top/Bottom subtle readability scrims
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .align(Alignment.TopCenter)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent)
                        )
                    )
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(64.dp)
                    .align(Alignment.BottomCenter)
                    .background(
                        androidx.compose.ui.graphics.Brush.verticalGradient(
                            listOf(Color.Transparent, Color.Black.copy(alpha = 0.75f))
                        )
                    )
            )

            // Creator Header
            Row(
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .fillMaxWidth()
                    .padding(10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(26.dp)
                        .clip(CircleShape)
                        .border(1.5.dp, storyRingBrush, CircleShape)
                        .background(Color(0xFF27272A))
                ) {
                    if (creatorAvatar.isNotBlank()) {
                        coil.compose.AsyncImage(
                            model = creatorAvatar,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = creatorName,
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isVerified) {
                            Icon(
                                imageVector = Icons.Default.Verified,
                                contentDescription = null,
                                tint = Color(0xFF38BDF8),
                                modifier = Modifier.size(12.dp)
                            )
                        }
                    }
                    Text(
                        text = if (isExpired) "EXPIRED" else "STORY",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 9.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.5.sp
                    )
                }
            }

            // Bottom CTA pill
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = Color.White.copy(alpha = 0.22f),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 10.dp)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = if (isExpired) "Unavailable" else "View Story",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }

        if (cleanNote.isNotBlank()) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (isMine) Color(0xFF0A84FF) else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    text = cleanNote,
                    color = if (isMine) Color.White else MaterialTheme.colorScheme.onSurface,
                    fontSize = 13.5.sp,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

/**
 * Clean native Profile Card inside Messenger DM (replaces raw profile URLs).
 */
@Composable
fun ChatProfilePreviewCard(
    profileTarget: String,
    fallbackAvatar: String,
    note: String,
    isMine: Boolean,
    onOpenProfile: (String) -> Unit
) {
    var displayName by remember(profileTarget) { mutableStateOf(profileTarget.removePrefix("@")) }
    var avatarUrl by remember(profileTarget, fallbackAvatar) { mutableStateOf(fallbackAvatar) }
    var resolvedUid by remember(profileTarget) { mutableStateOf(profileTarget) }
    var isVerified by remember(profileTarget) { mutableStateOf(false) }

    LaunchedEffect(profileTarget) {
        if (profileTarget.isBlank()) return@LaunchedEffect
        try {
            val clean = profileTarget.removePrefix("@").trim()
            val doc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                val direct = RepositoryManager.firestore.collection("users").document(clean).get().await()
                if (direct.exists()) direct
                else RepositoryManager.firestore.collection("users").whereEqualTo("username", clean).limit(1).get().await().documents.firstOrNull()
            }
            if (doc != null && doc.exists()) {
                resolvedUid = doc.id
                displayName = doc.getString("username").orEmpty().ifBlank { displayName }
                val pic = (doc.getString("profilePicUrl") ?: doc.getString("avatarUrl")).orEmpty()
                if (pic.isNotBlank()) avatarUrl = pic
                isVerified = doc.getBoolean("isVerified") ?: false
            }
        } catch (_: Exception) {}
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
        shadowElevation = 2.dp,
        modifier = Modifier
            .width(220.dp)
            .clickable { onOpenProfile(resolvedUid) }
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.surfaceVariant),
                    contentAlignment = Alignment.Center
                ) {
                    if (avatarUrl.isNotBlank()) {
                        coil.compose.AsyncImage(
                            model = avatarUrl,
                            contentDescription = null,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "@$displayName",
                            fontWeight = FontWeight.Bold,
                            fontSize = 14.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        if (isVerified) {
                            Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFF0A84FF), modifier = Modifier.size(14.dp))
                        }
                    }
                    Text(
                        text = "Social India Profile",
                        fontSize = 11.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (note.isNotBlank() && !note.startsWith("http", true)) {
                Text(text = note, fontSize = 12.5.sp, color = MaterialTheme.colorScheme.onSurface)
            }
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = Color(0xFF0A84FF).copy(alpha = 0.14f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    text = "View Profile",
                    fontSize = 12.5.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color(0xFF0A84FF),
                    modifier = Modifier.padding(vertical = 7.dp),
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center
                )
            }
        }
    }
}

/**
 * Native Mini-Map Location Bubble Card (uses WebMercatorProjection + Coil tiles — zero WebView!).
 * Supports both one-time location pins and 1-hour Live Location sharing with Stop control.
 */
@Composable
fun ChatLocationBubbleCard(
    message: MessageEntity,
    isMine: Boolean,
    onOpenOnMap: (Double, Double) -> Unit,
    onStopLive: () -> Unit
) {
    val parsed = remember(message.mediaUrl) {
        com.example.utils.SocialDeepLinkParser.parseChatLocationPayload(message.mediaUrl)
    }
    val lat = parsed?.latitude ?: 20.5937
    val lon = parsed?.longitude ?: 78.9629
    val isLiveActive = parsed?.isCurrentlyActive() == true
    val minsLeft = parsed?.remainingMinutes() ?: 0
    val zoom = 14
    val tileX = (com.example.utils.WebMercatorProjection.lonToWorldX(lon, zoom.toDouble()) / com.example.utils.WebMercatorProjection.TILE_SIZE).toInt()
    val tileY = (com.example.utils.WebMercatorProjection.latToWorldY(lat, zoom.toDouble()) / com.example.utils.WebMercatorProjection.TILE_SIZE).toInt()
    val tileUrl = remember(tileX, tileY) {
        com.example.utils.WebMercatorProjection.tileUrlCandidates("light", zoom, tileX, tileY).first()
    }

    val ctx = LocalContext.current
    val tileReq = remember(tileUrl) {
        coil.request.ImageRequest.Builder(ctx)
            .data(tileUrl)
            .addHeader("User-Agent", "SocialIndiaAndroid/12.65")
            .crossfade(true)
            .build()
    }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            if (isLiveActive) Color(0xFF10B981).copy(alpha = 0.6f) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
        ),
        shadowElevation = 2.dp,
        modifier = Modifier
            .width(236.dp)
            .clickable { onOpenOnMap(lat, lon) }
    ) {
        Column {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(126.dp)
                    .background(Color(0xFFCAE3F4))
            ) {
                coil.compose.AsyncImage(
                    model = tileReq,
                    contentDescription = "Map Preview",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                // Blue pulsing GPS pin
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (isLiveActive) Color(0xFF10B981).copy(alpha = 0.25f) else Color(0xFF0A84FF).copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(if (isLiveActive) Color(0xFF10B981) else Color(0xFF0A84FF))
                            .border(2.5.dp, Color.White, CircleShape)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = if (isLiveActive) Color(0xFF059669) else Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(8.dp)
                ) {
                    Text(
                        text = if (isLiveActive) "● LIVE · ${minsLeft}m left" else "Location Pin",
                        color = Color.White,
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Column(modifier = Modifier.padding(10.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = message.message.ifBlank { if (isLiveActive) "Live location" else "Pinned location" },
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.5.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = String.format(java.util.Locale.US, "%.4f, %.4f", lat, lon),
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF0284C7).copy(alpha = 0.14f),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onOpenOnMap(lat, lon) }
                    ) {
                        Text(
                            text = "Open on Map",
                            color = Color(0xFF0284C7),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(vertical = 6.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.Center
                        )
                    }
                    if (isMine && isLiveActive) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFFEF4444).copy(alpha = 0.14f),
                            modifier = Modifier.clickable { onStopLive() }
                        ) {
                            Text(
                                text = "Stop",
                                color = Color(0xFFDC2626),
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Interactive Quick Poll Card inside Messenger DM with live Firestore voting & progress bars.
 */
@Composable
fun ChatPollBubbleCard(
    message: MessageEntity,
    currentUserId: String,
    isMine: Boolean
) {
    val options = remember(message.mediaUrl) {
        val raw = message.mediaUrl.orEmpty()
        if (raw.startsWith("poll_v1|")) raw.removePrefix("poll_v1|").split("|").filter { it.isNotBlank() }
        else listOf("Yes", "No")
    }
    var votesMap by remember(message.id) { mutableStateOf<Map<String, Int>>(emptyMap()) }
    val scope = rememberCoroutineScope()

    DisposableEffect(message.id) {
        if (message.id.isBlank()) return@DisposableEffect onDispose {}
        val reg = RepositoryManager.firestore.collection("messages")
            .document(message.id)
            .addSnapshotListener { doc, _ ->
                if (doc != null && doc.exists()) {
                    val rawVotes = doc.get("pollVotes") as? Map<*, *>
                    if (rawVotes != null) {
                        votesMap = rawVotes.entries.mapNotNull { (k, v) ->
                            val key = k?.toString() ?: return@mapNotNull null
                            val idx = (v as? Number)?.toInt() ?: return@mapNotNull null
                            key to idx
                        }.toMap()
                    }
                }
            }
        onDispose { reg.remove() }
    }

    val totalVotes = votesMap.size
    val myVote = votesMap[currentUserId]

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.55f)),
        shadowElevation = 2.dp,
        modifier = Modifier.width(238.dp)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(Icons.Default.Poll, contentDescription = null, tint = Color(0xFF00838F), modifier = Modifier.size(16.dp))
                Text("POLL", fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF00838F), letterSpacing = 0.6.sp)
                Spacer(modifier = Modifier.weight(1f))
                Text("$totalVotes vote${if (totalVotes == 1) "" else "s"}", fontSize = 10.5.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text(
                text = message.message.ifBlank { "Quick Poll" },
                fontWeight = FontWeight.Bold,
                fontSize = 14.5.sp,
                color = MaterialTheme.colorScheme.onSurface
            )
            options.forEachIndexed { idx, opt ->
                val count = votesMap.values.count { it == idx }
                val ratio = if (totalVotes > 0) count.toFloat() / totalVotes.toFloat() else 0f
                val selected = myVote == idx
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(38.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                        .border(
                            width = if (selected) 1.5.dp else 0.5.dp,
                            color = if (selected) Color(0xFF00838F) else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f),
                            shape = RoundedCornerShape(10.dp)
                        )
                        .clickable {
                            if (message.id.isNotBlank() && currentUserId.isNotBlank()) {
                                votesMap = votesMap.toMutableMap().apply { put(currentUserId, idx) }
                                scope.launch {
                                    runCatching {
                                        RepositoryManager.firestore.collection("messages")
                                            .document(message.id)
                                            .update("pollVotes.$currentUserId", idx)
                                    }
                                }
                            }
                        }
                ) {
                    if (ratio > 0f) {
                        Box(
                            modifier = Modifier
                                .fillMaxHeight()
                                .fillMaxWidth(ratio.coerceIn(0.02f, 1f))
                                .background(
                                    if (selected) Color(0xFF00838F).copy(alpha = 0.28f)
                                    else Color(0xFF0A84FF).copy(alpha = 0.14f)
                                )
                        )
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = (if (selected) "✓ " else "") + opt,
                            fontSize = 13.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        if (totalVotes > 0) {
                            Text(
                                text = "${(ratio * 100).toInt()}%",
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                color = if (selected) Color(0xFF00838F) else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
