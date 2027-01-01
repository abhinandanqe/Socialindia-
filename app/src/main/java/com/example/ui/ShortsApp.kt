package com.example.ui

import androidx.activity.compose.BackHandler
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.RepositoryManager
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import com.example.auth.MultiAccountManager
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import com.example.utils.bounceClick
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.automirrored.outlined.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.Role
import coil.compose.AsyncImage
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.draw.drawBehind
import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.core.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.camera.view.LifecycleCameraController
import androidx.camera.view.PreviewView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.tasks.await
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.model.StoryUiModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay

data class CallState(
    val callId: String = "",
    val isVideo: Boolean,
    val peerId: String,
    val peerUsername: String,
    val peerDisplayName: String = "",
    val peerAvatarUrl: String = "",
    val isOutgoing: Boolean,
    val status: String, // "calling", "ringing", "connecting", "connected", "declined", "ended"
    val startedAtMs: Long = System.currentTimeMillis(),
    val connectedAtMs: Long = 0L,
    val incomingVideoUpgrade: Boolean = false,
    val sdpOffer: String? = null,
    val sdpAnswer: String? = null,
    val candidates: List<String> = emptyList()
)

object GlobalCallManager {
    val activeCallState = MutableStateFlow<CallState?>(null)
    val heartEventFlow = kotlinx.coroutines.flow.MutableSharedFlow<Long>(extraBufferCapacity = 16)
    private var missedTimerJob: kotlinx.coroutines.Job? = null
    
    fun sendHeart() {
        val current = activeCallState.value ?: return
        com.example.model.RepositoryManager.socialRepository.sendCallSignaling(
            receiverId = current.peerId,
            type = "heart",
            data = mapOf("timestamp" to System.currentTimeMillis())
        )
        heartEventFlow.tryEmit(System.currentTimeMillis())
    }
    
    fun initiateCall(
        context: android.content.Context,
        peerId: String,
        peerUsername: String,
        peerDisplayName: String = "",
        peerAvatarUrl: String = "",
        isVideo: Boolean = true
    ) {
        val currentUserId = com.example.model.RepositoryManager.getCurrentUserId()
        val nowMs = System.currentTimeMillis()
        val roomID = com.example.calls.CallHistoryRepository.generateDeterministicCallId(currentUserId, peerId, nowMs)
        
        val activeAcc = com.example.auth.MultiAccountManager.activeAccount.value
        val fbUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        val myUsername: String = activeAcc?.username?.ifEmpty { null }
            ?: activeAcc?.displayName?.ifEmpty { null }
            ?: fbUser?.displayName?.ifEmpty { null }
            ?: "User"
        val myDisplayName: String = activeAcc?.displayName?.ifEmpty { null } ?: myUsername
        val myAvatarUrl: String = activeAcc?.avatarUrl ?: fbUser?.photoUrl?.toString() ?: ""

        val state = CallState(
            callId = roomID,
            isVideo = isVideo,
            peerId = peerId,
            peerUsername = peerUsername,
            peerDisplayName = peerDisplayName.ifEmpty { peerUsername },
            peerAvatarUrl = peerAvatarUrl,
            isOutgoing = true,
            status = "calling",
            startedAtMs = nowMs,
            sdpOffer = roomID
        )
        activeCallState.value = state
        
        com.example.utils.SoundManager.startRingtone(context, isOutgoing = true)
        com.example.calls.ActiveCallForegroundService.start(
            context = context,
            peerName = peerDisplayName.ifEmpty { peerUsername },
            isVideo = isVideo,
            status = "Ringing"
        )
        
        com.example.model.RepositoryManager.socialRepository.sendCallSignaling(
            receiverId = peerId,
            type = "offer",
            data = mapOf(
                "mediaType" to if (isVideo) "video" else "audio",
                "senderUsername" to myUsername,
                "senderDisplayName" to myDisplayName,
                "senderAvatarUrl" to myAvatarUrl,
                "roomID" to roomID,
                "timestamp" to nowMs
            )
        )

        missedTimerJob?.cancel()
        missedTimerJob = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main).launch {
            delay(1400L)
            activeCallState.value?.let { cur ->
                if (cur.callId == roomID && cur.status == "calling") {
                    activeCallState.value = cur.copy(status = "ringing")
                }
            }
            delay(43600L)
            val cur = activeCallState.value
            if (cur != null && cur.callId == roomID && (cur.status == "calling" || cur.status == "ringing")) {
                com.example.utils.SoundManager.stopRingtone()
                com.example.calls.ActiveCallForegroundService.stop(context)
                com.example.model.RepositoryManager.socialRepository.sendCallSignaling(
                    receiverId = cur.peerId,
                    type = "end",
                    data = mapOf("timestamp" to System.currentTimeMillis(), "callId" to roomID)
                )
                launch(kotlinx.coroutines.Dispatchers.IO) {
                    com.example.calls.CallHistoryRepository.recordSyncedCallResult(
                        callId = roomID,
                        callerUid = currentUserId,
                        callerUsername = myUsername,
                        callerPhotoUrl = myAvatarUrl,
                        receiverUid = cur.peerId,
                        receiverUsername = cur.peerDisplayName.ifEmpty { cur.peerUsername },
                        receiverPhotoUrl = cur.peerAvatarUrl,
                        isVideo = cur.isVideo,
                        resultStatus = "missed",
                        durationSeconds = 0L
                    )
                }
                activeCallState.value = null
            }
        }
    }

    fun acceptCall(context: android.content.Context) {
        val current = activeCallState.value ?: return
        missedTimerJob?.cancel()
        com.example.utils.SoundManager.stopRingtone()
        activeCallState.value = current.copy(status = "connected", connectedAtMs = System.currentTimeMillis())
        
        val currentUserId = com.example.model.RepositoryManager.getCurrentUserId()
        val activeAcc = com.example.auth.MultiAccountManager.activeAccount.value
        val fbUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
        val myUsername: String = activeAcc?.username?.ifEmpty { null }
            ?: activeAcc?.displayName?.ifEmpty { null }
            ?: fbUser?.displayName?.ifEmpty { null }
            ?: "User"
        val roomID = current.callId.ifBlank { current.sdpOffer ?: com.example.calls.CallHistoryRepository.generateDeterministicCallId(currentUserId, current.peerId, current.startedAtMs) }
        
        com.example.model.RepositoryManager.socialRepository.sendCallSignaling(
            receiverId = current.peerId,
            type = "answer",
            data = mapOf(
                "roomID" to roomID,
                "timestamp" to System.currentTimeMillis()
            )
        )
        
        try {
            val intent = android.content.Intent(context, CallActivity::class.java).apply {
                putExtra("userID", currentUserId.ifBlank { "user_${System.currentTimeMillis()}" })
                putExtra("userName", myUsername)
                putExtra("callID", roomID)
                putExtra("isVideoCall", current.isVideo)
                putExtra("peerId", current.peerId)
                putExtra("peerName", current.peerDisplayName.ifEmpty { current.peerUsername })
                putExtra("peerAvatar", current.peerAvatarUrl)
                putExtra("isOutgoing", false)
                flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
        } catch (e: Exception) {
            android.util.Log.e("GlobalCallManager", "Failed to launch CallActivity", e)
        }
        
        activeCallState.value = null
    }

    fun declineCall(context: android.content.Context? = null) {
        val current = activeCallState.value ?: return
        missedTimerJob?.cancel()
        com.example.utils.SoundManager.stopRingtone()
        context?.let { com.example.calls.ActiveCallForegroundService.stop(it) }
        activeCallState.value = current.copy(status = "declined")
        
        com.example.model.RepositoryManager.socialRepository.sendCallSignaling(
            receiverId = current.peerId,
            type = "decline",
            data = mapOf("timestamp" to System.currentTimeMillis(), "callId" to current.callId)
        )

        val currentUserId = com.example.model.RepositoryManager.getCurrentUserId()
        val activeAcc = com.example.auth.MultiAccountManager.activeAccount.value
        val myName = activeAcc?.username?.ifBlank { activeAcc.displayName } ?: "User"
        val myPhoto = activeAcc?.avatarUrl.orEmpty()
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            com.example.calls.CallHistoryRepository.recordSyncedCallResult(
                callId = current.callId.ifBlank { current.sdpOffer ?: com.example.calls.CallHistoryRepository.generateDeterministicCallId(current.peerId, currentUserId, current.startedAtMs) },
                callerUid = if (current.isOutgoing) currentUserId else current.peerId,
                callerUsername = if (current.isOutgoing) myName else current.peerDisplayName.ifEmpty { current.peerUsername },
                callerPhotoUrl = if (current.isOutgoing) myPhoto else current.peerAvatarUrl,
                receiverUid = if (current.isOutgoing) current.peerId else currentUserId,
                receiverUsername = if (current.isOutgoing) current.peerDisplayName.ifEmpty { current.peerUsername } else myName,
                receiverPhotoUrl = if (current.isOutgoing) current.peerAvatarUrl else myPhoto,
                isVideo = current.isVideo,
                resultStatus = "declined",
                durationSeconds = 0L
            )
        }
        
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            activeCallState.value = null
            com.example.model.RepositoryManager.socialRepository.clearCallSignaling(currentUserId)
        }, 1200)
    }

    fun endCall(context: android.content.Context? = null) {
        val current = activeCallState.value ?: return
        missedTimerJob?.cancel()
        com.example.utils.SoundManager.stopRingtone()
        context?.let { com.example.calls.ActiveCallForegroundService.stop(it) }
        activeCallState.value = current.copy(status = "ended")
        
        com.example.model.RepositoryManager.socialRepository.sendCallSignaling(
            receiverId = current.peerId,
            type = "end",
            data = mapOf("timestamp" to System.currentTimeMillis(), "callId" to current.callId)
        )

        val currentUserId = com.example.model.RepositoryManager.getCurrentUserId()
        val activeAcc = com.example.auth.MultiAccountManager.activeAccount.value
        val myName = activeAcc?.username?.ifBlank { activeAcc.displayName } ?: "User"
        val myPhoto = activeAcc?.avatarUrl.orEmpty()
        val durationSec = if (current.connectedAtMs > 0L) ((System.currentTimeMillis() - current.connectedAtMs) / 1000L).coerceAtLeast(1L) else 0L
        val statusToLog = when {
            durationSec > 0L -> "ended"
            current.isOutgoing -> "cancelled"
            else -> "missed"
        }
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.IO).launch {
            com.example.calls.CallHistoryRepository.recordSyncedCallResult(
                callId = current.callId.ifBlank { current.sdpOffer ?: com.example.calls.CallHistoryRepository.generateDeterministicCallId(currentUserId, current.peerId, current.startedAtMs) },
                callerUid = if (current.isOutgoing) currentUserId else current.peerId,
                callerUsername = if (current.isOutgoing) myName else current.peerDisplayName.ifEmpty { current.peerUsername },
                callerPhotoUrl = if (current.isOutgoing) myPhoto else current.peerAvatarUrl,
                receiverUid = if (current.isOutgoing) current.peerId else currentUserId,
                receiverUsername = if (current.isOutgoing) current.peerDisplayName.ifEmpty { current.peerUsername } else myName,
                receiverPhotoUrl = if (current.isOutgoing) current.peerAvatarUrl else myPhoto,
                isVideo = current.isVideo,
                resultStatus = statusToLog,
                durationSeconds = durationSec
            )
        }
        
        android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({
            activeCallState.value = null
            com.example.model.RepositoryManager.socialRepository.clearCallSignaling(currentUserId)
        }, 1000)
    }

    fun requestVideoUpgrade() {
        val current = activeCallState.value ?: return
        com.example.model.RepositoryManager.socialRepository.sendCallSignaling(
            receiverId = current.peerId,
            type = "upgrade_video_req",
            data = mapOf("callId" to current.callId, "timestamp" to System.currentTimeMillis())
        )
    }

    fun respondVideoUpgrade(accepted: Boolean) {
        val current = activeCallState.value ?: return
        activeCallState.value = current.copy(
            incomingVideoUpgrade = false,
            isVideo = if (accepted) true else current.isVideo
        )
        com.example.model.RepositoryManager.socialRepository.sendCallSignaling(
            receiverId = current.peerId,
            type = "upgrade_video_resp",
            data = mapOf("accepted" to accepted, "callId" to current.callId, "timestamp" to System.currentTimeMillis())
        )
    }
}

private fun androidx.navigation.NavHostController.safeNavigate(
    route: String,
    builder: androidx.navigation.NavOptionsBuilder.() -> Unit = {}
) {
    if (route.isBlank()) return
    try {
        navigate(route, builder)
    } catch (e: Exception) {
        android.util.Log.e("ShortsApp", "Safe navigation blocked for '$route'", e)
    }
}

private fun androidx.navigation.NavHostController.safePopBackStack() {
    try {
        popBackStack()
    } catch (e: Exception) {
        android.util.Log.e("ShortsApp", "Safe popBackStack failed", e)
    }
}

private fun androidx.navigation.NavHostController.safeStartDestinationId(): Int? {
    return try {
        graph.findNode("home")?.id ?: graph.startDestinationId.takeIf { it != 0 }
    } catch (_: Exception) {
        null
    }
}

@Composable
fun ShortsApp() {
    val appContext = androidx.compose.ui.platform.LocalContext.current
    var latestUpdateConfig by remember { mutableStateOf<com.example.model.UpdateInfo?>(null) }
    var githubUpdateConfig by remember { mutableStateOf<com.example.model.UpdateInfo?>(null) }
    var dismissedForCurrentSessionVersion by remember { mutableIntStateOf(-1) }
    var installedVersionCode by remember { mutableIntStateOf(com.example.utils.AppUpdateManager.getInstalledVersionCode(appContext)) }
    val firestore = com.google.firebase.firestore.FirebaseFirestore.getInstance()
    
    DisposableEffect(Unit) {
        val reg = try {
            firestore.collection("app_config").document("update_info")
                .addSnapshotListener { snapshot, error ->
                    try {
                        if (error == null && snapshot != null && snapshot.exists()) {
                            val info = com.example.utils.AppUpdateManager.parseUpdateInfo(snapshot)
                            latestUpdateConfig = info
                        } else if (snapshot != null && !snapshot.exists()) {
                            latestUpdateConfig = null
                        }
                    } catch (_: Exception) {}
                }
        } catch (_: Exception) {
            null
        }
        onDispose {
            reg?.remove()
        }
    }

    val effectiveGitHubRepo = remember(latestUpdateConfig?.githubRepo) {
        latestUpdateConfig?.githubRepo?.ifBlank {
            com.example.utils.AppUpdateManager.getDefaultGitHubRepo()
        } ?: com.example.utils.AppUpdateManager.getDefaultGitHubRepo()
    }
    val isGitHubAutoSyncEnabled = latestUpdateConfig?.githubAutoSyncEnabled ?: true
    val updateLifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    var updateCheckTick by remember { mutableIntStateOf(0) }
    var lastGitHubCheckMs by remember { mutableLongStateOf(0L) }
    var lastCheckedRepo by remember { mutableStateOf("") }
    DisposableEffect(updateLifecycleOwner) {
        val obs = androidx.lifecycle.LifecycleEventObserver { _, event ->
            if (event == androidx.lifecycle.Lifecycle.Event.ON_RESUME) {
                val now = System.currentTimeMillis()
                if (now - lastGitHubCheckMs >= 5 * 60 * 1000L) {
                    updateCheckTick++
                }
            }
        }
        updateLifecycleOwner.lifecycle.addObserver(obs)
        onDispose { updateLifecycleOwner.lifecycle.removeObserver(obs) }
    }
    LaunchedEffect(effectiveGitHubRepo, isGitHubAutoSyncEnabled) {
        while (isGitHubAutoSyncEnabled && effectiveGitHubRepo.isNotBlank()) {
            updateCheckTick++
            kotlinx.coroutines.delay(15 * 60 * 1000L)
        }
    }
    LaunchedEffect(effectiveGitHubRepo, isGitHubAutoSyncEnabled, updateCheckTick) {
        if (isGitHubAutoSyncEnabled && effectiveGitHubRepo.isNotBlank()) {
            val now = System.currentTimeMillis()
            val repoChanged = effectiveGitHubRepo != lastCheckedRepo
            if (!repoChanged && now - lastGitHubCheckMs < 5 * 60 * 1000L && githubUpdateConfig != null) {
                return@LaunchedEffect
            }
            lastGitHubCheckMs = now
            lastCheckedRepo = effectiveGitHubRepo
            val res = com.example.utils.AppUpdateManager.fetchLatestGitHubRelease(
                repoInput = effectiveGitHubRepo,
                baseConfig = latestUpdateConfig
            )
            res.getOrNull()?.let { releaseInfo ->
                githubUpdateConfig = releaseInfo
            }
        } else if (!isGitHubAutoSyncEnabled) {
            githubUpdateConfig = null
        }
    }

    val effectiveUpdateConfig = remember(latestUpdateConfig, githubUpdateConfig, installedVersionCode) {
        com.example.utils.AppUpdateManager.resolveEffectiveUpdate(
            firebaseConfig = latestUpdateConfig,
            githubConfig = githubUpdateConfig,
            installedVersionCode = installedVersionCode
        )
    }

    val switchKey by MultiAccountManager.switchCounter.collectAsStateWithLifecycle()
    key(switchKey) {
    val navController = rememberNavController()
    DisposableEffect(navController) {
        val listener = androidx.navigation.NavController.OnDestinationChangedListener { _, dest, _ ->
            com.example.crash.CrashHandler.activeScreenRoute = dest.route ?: "unknown"
        }
        navController.addOnDestinationChangedListener(listener)
        onDispose { navController.removeOnDestinationChangedListener(listener) }
    }
    var userAvatarUrl by remember { mutableStateOf("") }
    
    val activeSavedAccount by MultiAccountManager.activeAccount.collectAsStateWithLifecycle()
    var showAccountSwitcher by remember { mutableStateOf(false) }
    val globalAccountSwitcherTrigger by GlobalState.showAccountSwitcher.collectAsStateWithLifecycle()
    LaunchedEffect(globalAccountSwitcherTrigger) {
        if (globalAccountSwitcherTrigger) {
            showAccountSwitcher = true
            GlobalState.showAccountSwitcher.value = false
        }
    }

    val isFaceUnlocked by com.example.security.FaceLockManager.isUnlocked.collectAsStateWithLifecycle()
    val isAccountSuspended by com.example.security.AccountSuspensionManager.isSuspended.collectAsStateWithLifecycle()

    val currentUserRealtime by com.example.model.RepositoryManager.currentUserState.collectAsStateWithLifecycle()
    var hasUnreadDmDot by remember { mutableStateOf(false) }
    val activeUidForBadge = currentUserRealtime?.id?.takeIf { it.isNotBlank() } ?: com.example.model.RepositoryManager.getCurrentUserId()
    DisposableEffect(activeUidForBadge) {
        var chatsReg: com.google.firebase.firestore.ListenerRegistration? = null
        if (activeUidForBadge.isNotBlank()) {
            try {
                chatsReg = com.example.model.RepositoryManager.firestore.collection("users").document(activeUidForBadge)
                    .collection("chats")
                    .addSnapshotListener { snap, _ ->
                        if (snap != null) {
                            hasUnreadDmDot = snap.documents.any { ((it.get("unreadCount") as? Number)?.toLong() ?: 0L) > 0L }
                        }
                    }
            } catch (_: Exception) {}
        } else {
            hasUnreadDmDot = false
        }
        onDispose { chatsReg?.remove() }
    }
    LaunchedEffect(effectiveUpdateConfig, currentUserRealtime?.id, switchKey) {
        installedVersionCode = com.example.utils.AppUpdateManager.getInstalledVersionCode(appContext)
        com.example.utils.AppUpdateManager.syncUserUpdateStatusOnLaunch(appContext, effectiveUpdateConfig)
    }

    LaunchedEffect(currentUserRealtime?.avatarUrl, activeSavedAccount) {
        val realUrl = currentUserRealtime?.avatarUrl
        if (!realUrl.isNullOrEmpty()) {
            userAvatarUrl = realUrl
        } else if (activeSavedAccount?.avatarUrl?.isNotEmpty() == true) {
            userAvatarUrl = activeSavedAccount?.avatarUrl ?: ""
        }
    }
    
    val activeCallState by GlobalCallManager.activeCallState.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    
    val context = androidx.compose.ui.platform.LocalContext.current
    val isOnline by com.example.utils.NetworkMonitor.isOnline.collectAsStateWithLifecycle()
    
    val pendingRoute = GlobalState.pendingDeepLinkRoute.value
    LaunchedEffect(pendingRoute) {
        if (!pendingRoute.isNullOrEmpty()) {
            try {
                if (pendingRoute.startsWith("profile_username/")) {
                    val handle = pendingRoute.removePrefix("profile_username/").removePrefix("@").trim()
                    val resolvedUid = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        runCatching {
                            val q = RepositoryManager.firestore.collection("users")
                                .whereEqualTo("username", handle)
                                .limit(1)
                                .get()
                                .await()
                            q.documents.firstOrNull()?.id
                        }.getOrNull()
                    } ?: handle
                    navController.safeNavigate("profile/$resolvedUid") {
                        launchSingleTop = true
                    }
                } else {
                    navController.safeNavigate(pendingRoute) {
                        launchSingleTop = true
                    }
                }
            } catch (e: Exception) {
                android.util.Log.e("ShortsApp", "DeepLink navigation failed for $pendingRoute", e)
            } finally {
                GlobalState.pendingDeepLinkRoute.value = null
            }
        }
    }

    LaunchedEffect(activeCallState?.status) {
        val status = activeCallState?.status
        val isOutgoing = activeCallState?.isOutgoing == true
        if (status == "calling") {
            com.example.utils.SoundManager.startRingtone(context, isOutgoing = true)
        } else if (status == "ringing") {
            com.example.utils.SoundManager.startRingtone(context, isOutgoing = false)
        } else {
            com.example.utils.SoundManager.stopRingtone()
        }
    }
    
    DisposableEffect(Unit) {
        onDispose {
            com.example.utils.SoundManager.stopRingtone()
        }
    }
    
    // Real-time listen to call signaling in Firebase Realtime Database
    val currentUserId = if (RepositoryManager.isRealUserLoggedIn()) RepositoryManager.getCurrentUserId() else ""

    LaunchedEffect(currentUserId, switchKey) {
        if (currentUserId.isEmpty()) {
            userAvatarUrl = ""
            return@LaunchedEffect
        }
        try {
            val doc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                RepositoryManager.getDocument(
                    databaseId = RepositoryManager.DATABASE_ID,
                    collectionId = RepositoryManager.USERS_COLLECTION_ID,
                    documentId = currentUserId
                ).await()
            }
            val isBanned = doc.data?.get("isBanned") as? Boolean ?: false
            val accStatus = doc.data?.get("accountStatus")?.toString() ?: "ACTIVE"
            val suspUntil = (doc.data?.get("suspendedUntil") as? Number)?.toLong() ?: 0L
            if (com.example.security.AccountSuspensionManager.isPubliclyHiddenStatus(isBanned, accStatus, suspUntil)) {
                com.example.security.AccountSuspensionManager.triggerBannedPopup(
                    reason = doc.data?.get("suspensionReason")?.toString().orEmpty(),
                    accountStatus = if (isBanned) "BANNED" else accStatus,
                    username = doc.data?.get("username")?.toString().orEmpty()
                )
            } else {
                val fetchedAvatar = doc.data?.get("avatar_url")?.toString()
                    ?: doc.data?.get("profilePicUrl")?.toString()
                    ?: ""
                if (fetchedAvatar.isNotEmpty()) {
                    userAvatarUrl = fetchedAvatar
                }
            }
        } catch (ce: kotlinx.coroutines.CancellationException) {
            throw ce
        } catch (e: Exception) {
            android.util.Log.w("ShortsApp", "User status check failed: ${e.message}")
        }
    }
    
    DisposableEffect(currentUserId) {
        if (currentUserId.isNotEmpty()) {
            scope.launch {
                RepositoryManager.socialRepository.setUserStatus(currentUserId, true)
            }
        }
        onDispose {
            if (currentUserId.isNotEmpty()) {
                RepositoryManager.launchSafeIO {
                    RepositoryManager.socialRepository.setUserStatus(currentUserId, false)
                }
            }
        }
    }

    LaunchedEffect(currentUserId) {
        if (currentUserId.isNotEmpty()) {
            try {
                com.example.repository.FlagshipFeaturesRepository.autoPublishDueScheduledPosts(currentUserId)
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(currentUserId) {
        if (currentUserId.isNotEmpty()) {
            com.example.security.AccountSuspensionManager.observeUserAccountStatus(currentUserId)
            RepositoryManager.socialRepository.observeCallSignalingRtdb(currentUserId).collect { signalingMap ->
                if (signalingMap != null) {
                    val type = signalingMap["type"] as? String ?: ""
                    val senderId = signalingMap["senderId"] as? String ?: ""
                    val data = signalingMap["data"] as? Map<String, Any> ?: emptyMap()
                    val timestamp = (signalingMap["timestampMillis"] as? Long)
                        ?: (signalingMap["timestamp"] as? Long)
                        ?: (signalingMap["timestamp"] as? com.google.firebase.Timestamp)?.toDate()?.time
                        ?: System.currentTimeMillis()
                    
                    // Respond only to signaling generated in the last 60 seconds
                    if (System.currentTimeMillis() - timestamp < 60000) {
                        when (type) {
                            "offer" -> {
                                val mediaType = data["mediaType"] as? String ?: "audio"
                                val senderUsername = data["senderUsername"] as? String ?: "User"
                                val senderDisplayName = data["senderDisplayName"] as? String ?: senderUsername
                                val senderAvatarUrl = data["senderAvatarUrl"] as? String ?: ""
                                val roomID = data["roomID"] as? String ?: data["sdp"] as? String ?: ""
                                if (GlobalCallManager.activeCallState.value == null) {
                                    GlobalCallManager.activeCallState.value = CallState(
                                        callId = roomID,
                                        isVideo = mediaType == "video",
                                        peerId = senderId,
                                        peerUsername = senderUsername,
                                        peerDisplayName = senderDisplayName,
                                        peerAvatarUrl = senderAvatarUrl,
                                        isOutgoing = false,
                                        status = "ringing",
                                        startedAtMs = timestamp,
                                        sdpOffer = roomID
                                    )
                                }
                            }
                            "answer" -> {
                                val sdp = data["sdp"] as? String ?: ""
                                val roomID = data["roomID"] as? String ?: ""
                                val current = GlobalCallManager.activeCallState.value
                                if (current != null && current.isOutgoing && current.peerId == senderId) {
                                    GlobalCallManager.activeCallState.value = current.copy(
                                        status = "connected",
                                        sdpAnswer = sdp
                                    )
                                    com.example.utils.SoundManager.stopRingtone()
                                    val activeAcc = com.example.auth.MultiAccountManager.activeAccount.value
                                    val fbUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                                    val myUsername: String = activeAcc?.username?.ifEmpty { null }
                                        ?: activeAcc?.displayName?.ifEmpty { null }
                                        ?: fbUser?.displayName?.ifEmpty { null }
                                        ?: "User"
                                    val targetRoom = if (roomID.isNotEmpty()) roomID else (current.sdpOffer ?: "call_${System.currentTimeMillis()}")
                                    val intent = android.content.Intent(context, CallActivity::class.java).apply {
                                        putExtra("userID", currentUserId)
                                        putExtra("userName", myUsername)
                                        putExtra("callID", targetRoom)
                                        putExtra("isVideoCall", current.isVideo)
                                        putExtra("peerId", current.peerId)
                                        putExtra("peerName", current.peerDisplayName.ifEmpty { current.peerUsername })
                                        putExtra("peerAvatar", current.peerAvatarUrl)
                                        putExtra("isOutgoing", true)
                                        flags = android.content.Intent.FLAG_ACTIVITY_NEW_TASK
                                    }
                                    try {
                                        context.startActivity(intent)
                                    } catch (e: Exception) {
                                        android.util.Log.e("ShortsApp", "Failed to start CallActivity", e)
                                    }
                                    GlobalCallManager.activeCallState.value = null
                                }
                            }
                            "decline" -> {
                                val current = GlobalCallManager.activeCallState.value
                                if (current != null && current.peerId == senderId) {
                                    com.example.utils.SoundManager.stopRingtone()
                                    GlobalCallManager.activeCallState.value = current.copy(status = "declined")
                                    delay(1500)
                                    GlobalCallManager.activeCallState.value = null
                                    RepositoryManager.socialRepository.clearCallSignaling(currentUserId)
                                }
                            }
                            "end" -> {
                                val current = GlobalCallManager.activeCallState.value
                                if (current != null && current.peerId == senderId) {
                                    com.example.utils.SoundManager.stopRingtone()
                                    GlobalCallManager.activeCallState.value = current.copy(status = "ended")
                                    delay(1500)
                                    GlobalCallManager.activeCallState.value = null
                                    RepositoryManager.socialRepository.clearCallSignaling(currentUserId)
                                }
                            }
                            "candidate" -> {
                                val sdpMid = data["sdpMid"] as? String ?: return@collect
                                val sdpMLineIndex = (data["sdpMLineIndex"] as? Long)?.toInt() ?: return@collect
                                val sdp = data["sdp"] as? String ?: return@collect
                                
                                val current = GlobalCallManager.activeCallState.value
                                if (current != null && current.peerId == senderId) {
                                }
                            }
                            "heart" -> {
                                GlobalCallManager.heartEventFlow.tryEmit(System.currentTimeMillis())
                            }
                            "upgrade_video_req" -> {
                                val current = GlobalCallManager.activeCallState.value
                                if (current != null && current.peerId == senderId) {
                                    GlobalCallManager.activeCallState.value = current.copy(incomingVideoUpgrade = true)
                                }
                            }
                            "upgrade_video_resp" -> {
                                val accepted = data["accepted"] as? Boolean ?: false
                                val current = GlobalCallManager.activeCallState.value
                                if (current != null && current.peerId == senderId && accepted) {
                                    GlobalCallManager.activeCallState.value = current.copy(isVideo = true)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
    
    var showSuspensionKyc by remember { mutableStateOf(false) }
    var isCallMinimizedToPip by remember { mutableStateOf(false) }

    val activeViewerIdForStories = RepositoryManager.getCurrentUserId()
    LaunchedEffect(activeViewerIdForStories) {
        com.example.repository.StoryRingIndexManager.ensureStarted(activeViewerIdForStories)
    }

    Box(modifier = Modifier.fillMaxSize()) {
    val isUnderMaintenance = UnderMaintenance(admin = currentUserRealtime?.isAdmin == true)
    if (isUnderMaintenance) {
        // Maintenance overlay rendered by UnderMaintenance()
    } else if (!isFaceUnlocked) {
        com.example.ui.security.FaceLockScreen(
            onUnlocked = {
                com.example.security.FaceLockManager.unlock()
            },
            onOpenAccountSwitcher = {
                showAccountSwitcher = true
            }
        )
    } else if (isAccountSuspended) {
        if (showSuspensionKyc) {
            com.example.ui.security.FaceKycScreen(
                isAppealMode = true,
                onBack = { showSuspensionKyc = false }
            )
        } else {
            com.example.ui.security.SuspendedAccountScreen(
                onNavigateToKyc = {
                    showSuspensionKyc = true
                },
                onOpenAccountSwitcher = {
                    showAccountSwitcher = true
                },
                onLogout = {
                    showSuspensionKyc = false
                    com.example.auth.MultiAccountManager.logoutCurrentAccount(context)
                    navController.safeNavigate("auth") {
                        popUpTo(0) { inclusive = true }
                    }
                }
            )
        }
    } else {
        Scaffold(
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
                val topLevelTabRoutes = setOf("home", "reels", "discover", "profile", "profile/{userId}")
                val hideNavByOverlay by GlobalUiChromeState.hideBottomNav.collectAsStateWithLifecycle()
                val storyLaunchForBar by com.example.repository.StoryRingIndexManager.launchRequest.collectAsStateWithLifecycle()
                val isStoryOverlayForBar = storyLaunchForBar != null && storyLaunchForBar?.stories?.isNotEmpty() == true
                val isCallOverlayForBar = activeCallState != null && !isCallMinimizedToPip
                if (currentRoute != null &&
                    currentRoute in topLevelTabRoutes &&
                    !hideNavByOverlay &&
                    !isStoryOverlayForBar &&
                    !isCallOverlayForBar
                ) {
                    BottomNavigationBar(
                    currentRoute = currentRoute,
                    userAvatarUrl = userAvatarUrl,
                    hasUnreadMessages = hasUnreadDmDot,
                    onNavigate = { route ->
                        val protectedRoutes = listOf("upload", "inbox", "profile")
                        if (route in protectedRoutes && com.example.model.RepositoryManager.getCurrentUserId().isEmpty()) {
                            navController.safeNavigate("auth")
                        } else {
                            val startDestId = navController.safeStartDestinationId()
                            navController.safeNavigate(route) {
                                if (startDestId != null) {
                                    popUpTo(startDestId) { saveState = true }
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                    onOpenAccountSwitcher = { showAccountSwitcher = true }
                )
            }
        },
        containerColor = Color.Transparent
    ) { innerPadding ->
        val currentRoute = navController.currentBackStackEntryAsState().value?.destination?.route
        val isReelsRoute = currentRoute == "reels"
        val barView = androidx.compose.ui.platform.LocalView.current
        val isAppDarkTheme = MaterialTheme.colorScheme.background.luminance() < 0.5f
        SideEffect {
            val window = (barView.context as? android.app.Activity)?.window ?: return@SideEffect
            val controller = androidx.core.view.WindowCompat.getInsetsController(window, barView)
            val darkSurface = isReelsRoute || isAppDarkTheme
            controller.isAppearanceLightStatusBars = !darkSurface
            controller.isAppearanceLightNavigationBars = !darkSurface
        }
        Box(modifier = Modifier.fillMaxSize()) {
            val bottomPadding = 0.dp
            val initialStartDestination = remember(switchKey) {
                if (com.example.model.RepositoryManager.isLoggedIn()) "home" else "auth"
            }
            val reducedMotion = com.example.ui.motion.rememberReducedMotionEnabled()
            val isTopTab: (String?) -> Boolean = { r ->
                r == "home" || r == "discover" || r == "reels" || r == "profile" || r?.startsWith("inbox") == true
            }
            NavHost(
                navController = navController,
                startDestination = initialStartDestination,
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(bottom = bottomPadding)
                        .background(if (isReelsRoute) Color(0xFF0C1014) else MaterialTheme.colorScheme.background),
                    enterTransition = {
                        if (reducedMotion) {
                            fadeIn(animationSpec = tween(1))
                        } else if (isTopTab(targetState.destination.route) && isTopTab(initialState.destination.route)) {
                            fadeIn(animationSpec = tween(45, easing = LinearEasing))
                        } else {
                            slideIntoContainer(
                                AnimatedContentTransitionScope.SlideDirection.Start,
                                animationSpec = tween(300, easing = com.example.ui.motion.SocialMotion.EasingStandard)
                            ) + fadeIn(animationSpec = tween(200, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.96f, animationSpec = tween(280, easing = FastOutSlowInEasing))
                        }
                    },
                    exitTransition = {
                        if (reducedMotion) {
                            fadeOut(animationSpec = tween(1))
                        } else if (isTopTab(targetState.destination.route) && isTopTab(initialState.destination.route)) {
                            fadeOut(animationSpec = tween(35))
                        } else {
                            slideOutOfContainer(
                                AnimatedContentTransitionScope.SlideDirection.Start,
                                animationSpec = tween(300, easing = com.example.ui.motion.SocialMotion.EasingStandard),
                                targetOffset = { -it / 4 }
                            ) + fadeOut(animationSpec = tween(220)) +
                                scaleOut(targetScale = 0.96f, animationSpec = tween(280))
                        }
                    },
                    popEnterTransition = {
                        if (reducedMotion) {
                            fadeIn(animationSpec = tween(1))
                        } else if (isTopTab(targetState.destination.route) && isTopTab(initialState.destination.route)) {
                            fadeIn(animationSpec = tween(45, easing = LinearEasing))
                        } else {
                            slideIntoContainer(
                                AnimatedContentTransitionScope.SlideDirection.End,
                                animationSpec = tween(300, easing = com.example.ui.motion.SocialMotion.EasingStandard),
                                initialOffset = { -it / 4 }
                            ) + fadeIn(animationSpec = tween(220, easing = FastOutSlowInEasing)) +
                                scaleIn(initialScale = 0.96f, animationSpec = tween(280, easing = FastOutSlowInEasing))
                        }
                    },
                    popExitTransition = {
                        if (reducedMotion) {
                            fadeOut(animationSpec = tween(1))
                        } else if (isTopTab(targetState.destination.route) && isTopTab(initialState.destination.route)) {
                            fadeOut(animationSpec = tween(35))
                        } else {
                            slideOutOfContainer(
                                AnimatedContentTransitionScope.SlideDirection.End,
                                animationSpec = tween(290, easing = com.example.ui.motion.SocialMotion.EasingStandard)
                            ) + fadeOut(animationSpec = tween(200))
                        }
                    }
                ) {
                composable(
                    "home",
                    deepLinks = listOf(
                        androidx.navigation.navDeepLink { uriPattern = "https://upload.app/socialindia/story/{storyId}" }
                    )
                ) { backStackEntry ->
                    val storyId = backStackEntry.arguments?.getString("storyId")
                    if (storyId != null) {
                        GlobalState.targetStoryId.value = storyId
                    }
                    HomeFeedScreen(
                        viewModel = androidx.lifecycle.viewmodel.compose.viewModel(),
                        onNavigate = { route -> navController.safeNavigate(route) }
                    )
                }
                
composable("audio_details/{trackId}/{trackName}/{artistName}/{trackImageUrl}") { backStackEntry ->
                    val trackId = backStackEntry.arguments?.getString("trackId") ?: ""
                    val trackName = backStackEntry.arguments?.getString("trackName") ?: ""
                    val artistName = backStackEntry.arguments?.getString("artistName") ?: ""
                    val trackImageUrl = backStackEntry.arguments?.getString("trackImageUrl") ?: ""
                    
                    AudioDetailsScreen(
                        trackId = trackId,
                        trackName = trackName,
                        artistName = artistName,
                        trackImageUrl = trackImageUrl,
                        onBack = { navController.safePopBackStack() },
                        onUseAudio = { sId, sTitle, sArtist, sCover, sAudioUrl ->
                            val tId = sId.toLongOrNull() ?: System.currentTimeMillis()
                            com.example.ui.GlobalState.preselectedMusicTrack.value = com.example.api.ITunesTrack(
                                id = tId,
                                name = sTitle,
                                artistName = sArtist,
                                artworkUrl = sCover,
                                previewUrl = sAudioUrl
                            )
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                android.widget.Toast.makeText(context, "Please sign in to create with this audio", android.widget.Toast.LENGTH_SHORT).show()
                                navController.safeNavigate("auth")
                            } else {
                                navController.safeNavigate("upload")
                            }
                        },
                        onNavigateToVideo = { videoId ->
                            if (videoId.isNotBlank()) {
                                GlobalState.targetVideoId.value = videoId
                                val startDestId = navController.safeStartDestinationId()
                                navController.safeNavigate("home") {
                                    if (startDestId != null) {
                                        popUpTo(startDestId)
                                    }
                                    launchSingleTop = true
                                }
                            }
                        },
                        onNavigateToProfile = { userId ->
                            if (userId.isNotBlank()) navController.safeNavigate("profile/$userId")
                        }
                    )
                }
                composable("discover") {
                    DiscoverScreen(
                        onNavigateToInbox = { navController.safeNavigate("inbox/0") },
                        onNavigateToHome = { videoId -> 
                            if (videoId.isNotBlank()) navController.safeNavigate("post_detail/$videoId")
                        },
                        onNavigateToProfile = { userId ->
                            if (userId.isNotBlank()) navController.safeNavigate("profile/$userId")
                        },
                        onOpenWorldMap = {
                            navController.safeNavigate("world_map")
                        }
                    )
                }
                composable("world_map") {
                    World3DMapScreen(
                        onBack = { navController.safePopBackStack() },
                        onOpenPostOrVideo = { postId ->
                            if (postId.isNotBlank()) navController.safeNavigate("post_detail/$postId")
                        },
                        onOpenProfile = { userId ->
                            if (userId.isNotBlank()) navController.safeNavigate("profile/$userId")
                        },
                        onOpenChat = { userId ->
                            if (userId.isNotBlank()) navController.safeNavigate("inbox_chat/$userId")
                        }
                    )
                }
                composable("search") {
                    FlagshipSearchScreen(
                        onNavigateToProfile = { userId ->
                            if (userId.isNotBlank()) navController.safeNavigate("profile/$userId")
                        },
                        onVideoClick = { videoId ->
                            if (videoId.isNotBlank()) navController.safeNavigate("post_detail/$videoId")
                        },
                        onBack = { navController.safePopBackStack() },
                        onAudioClick = { sId, sTitle, sArtist, sCover ->
                            val eTrackId = java.net.URLEncoder.encode(if (sId.isEmpty()) "unknown" else sId, "UTF-8")
                            val eTrackName = java.net.URLEncoder.encode(if (sTitle.isEmpty()) "Original Audio" else sTitle, "UTF-8")
                            val eArtistName = java.net.URLEncoder.encode(if (sArtist.isEmpty()) "Original Creator" else sArtist, "UTF-8")
                            val eTrackImage = java.net.URLEncoder.encode(if (sCover.isEmpty()) "empty" else sCover, "UTF-8")
                            navController.safeNavigate("audio_details/$eTrackId/$eTrackName/$eArtistName/$eTrackImage")
                        },
                        onUseAudio = { sId, sTitle, sArtist, sCover ->
                            val tId = sId.toLongOrNull() ?: System.currentTimeMillis()
                            com.example.ui.GlobalState.preselectedMusicTrack.value = com.example.api.ITunesTrack(
                                id = tId,
                                name = sTitle,
                                artistName = sArtist,
                                artworkUrl = sCover,
                                previewUrl = ""
                            )
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                android.widget.Toast.makeText(context, "Please sign in to create with this audio", android.widget.Toast.LENGTH_SHORT).show()
                                navController.safeNavigate("auth")
                            } else {
                                navController.safeNavigate("upload")
                            }
                        }
                    )
                }
                composable("discover_people") {
                    DiscoverPeopleScreen(
                        onNavigateToProfile = { userId ->
                            if (userId.isNotBlank()) navController.safeNavigate("profile/$userId")
                        },
                        onBack = { navController.safePopBackStack() }
                    )
                }
                composable("live_viewer/{roomId}") { entry ->
                    val room = entry.arguments?.getString("roomId")
                    LaunchedEffect(room) {
                        if (com.example.model.liveViewerRoute(room) != null) {
                            runCatching {
                                context.startActivity(android.content.Intent(context, LiveActivity::class.java).apply {
                                    putExtra("liveID", room)
                                    putExtra("isHost", false)
                                })
                            }
                        }
                        navController.safePopBackStack()
                    }
                }
                composable("reel/{reelId}") { backStackEntry ->
                    val reelId = backStackEntry.arguments?.getString("reelId") ?: ""
                    LaunchedEffect(reelId) {
                        if (reelId.isNotBlank()) {
                            com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = reelId
                        }
                    }
                    VideoFeedScreen(
                        onNavigateToSearch = { navController.safeNavigate("search") },
                        onCameraClick = {
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                android.widget.Toast.makeText(context, "Please log in to create a post or reel", android.widget.Toast.LENGTH_SHORT).show()
                                navController.safeNavigate("auth")
                            } else {
                                navController.safeNavigate("upload")
                            }
                        },
                        onNavigateToWebView = { url ->
                            val encodedUrl = java.net.URLEncoder.encode(url, java.nio.charset.StandardCharsets.UTF_8.toString())
                            navController.safeNavigate("webview/$encodedUrl")
                        },
                        onNavigateToInbox = { tab ->
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                navController.safeNavigate("auth")
                            } else {
                                navController.safeNavigate("inbox/$tab")
                            }
                        },
                        onNavigateToProfile = { userId ->
                            if (userId.isNotBlank()) navController.safeNavigate("profile/$userId")
                        },
                        onNavigateToMusic = { trackId, trackName, artistName, trackImageUrl ->
                            val eTrackId = java.net.URLEncoder.encode(if (trackId.isEmpty()) "unknown" else trackId, "UTF-8")
                            val eTrackName = java.net.URLEncoder.encode(if (trackName.isEmpty()) "Original Audio" else trackName, "UTF-8")
                            val eArtistName = java.net.URLEncoder.encode(if (artistName.isEmpty()) "Original Creator" else artistName, "UTF-8")
                            val eTrackImage = java.net.URLEncoder.encode(if (trackImageUrl.isEmpty()) "empty" else trackImageUrl, "UTF-8")
                            navController.safeNavigate("audio_details/$eTrackId/$eTrackName/$eArtistName/$eTrackImage")
                        },
                        onNavigateToMonetization = {
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                navController.safeNavigate("auth")
                            } else {
                                navController.safeNavigate("monetization")
                            }
                        },
                        onNavigateToTemplates = {
                            navController.safeNavigate("templates")
                        },
                        onNavigateToHashtag = { tag ->
                            val clean = tag.trim()
                            if (clean.isNotEmpty()) {
                                GlobalState.pendingSearchQuery.value = clean
                                navController.safeNavigate("search")
                            }
                        }
                    )
                }
                composable("reels") {
                    VideoFeedScreen(
                        onNavigateToSearch = { navController.safeNavigate("search") },
                        onCameraClick = { 
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                android.widget.Toast.makeText(context, "Please log in to create a post or reel", android.widget.Toast.LENGTH_SHORT).show()
                                navController.safeNavigate("auth")
                            } else {
                                navController.safeNavigate("upload") 
                            }
                        },
                        onNavigateToWebView = { url -> 
                            val encodedUrl = java.net.URLEncoder.encode(url, java.nio.charset.StandardCharsets.UTF_8.toString())
                            navController.safeNavigate("webview/$encodedUrl")
                        },
                        onNavigateToInbox = { tab ->
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                navController.safeNavigate("auth")
                            } else {
                                navController.safeNavigate("inbox/$tab") 
                            }
                        },
                        onNavigateToProfile = { userId ->
                            if (userId.isNotBlank()) navController.safeNavigate("profile/$userId")
                        },
                        onNavigateToMusic = { trackId, trackName, artistName, trackImageUrl ->
                            val eTrackId = java.net.URLEncoder.encode(if (trackId.isEmpty()) "unknown" else trackId, "UTF-8")
                            val eTrackName = java.net.URLEncoder.encode(if (trackName.isEmpty()) "Original Audio" else trackName, "UTF-8")
                            val eArtistName = java.net.URLEncoder.encode(if (artistName.isEmpty()) "Original Creator" else artistName, "UTF-8")
                            val eTrackImage = java.net.URLEncoder.encode(if (trackImageUrl.isEmpty()) "empty" else trackImageUrl, "UTF-8")
                            navController.safeNavigate("audio_details/$eTrackId/$eTrackName/$eArtistName/$eTrackImage")
                        },
                        onNavigateToMonetization = {
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                navController.safeNavigate("auth")
                            } else {
                                navController.safeNavigate("monetization")
                            }
                        },
                        onNavigateToTemplates = {
                            navController.safeNavigate("templates")
                        },
                        onNavigateToHashtag = { tag ->
                            val clean = tag.trim()
                            if (clean.isNotEmpty()) {
                                GlobalState.pendingSearchQuery.value = clean
                                navController.safeNavigate("search")
                            }
                        }
                    )
                }
                composable("auth") {
                    LoginScreen(
                        onLoginSuccess = {
                            if (navController.previousBackStackEntry != null) {
                                navController.safePopBackStack()
                            } else {
                                navController.safeNavigate("home") {
                                    popUpTo(0) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        },
                        onBack = {
                            if (navController.previousBackStackEntry != null) {
                                navController.safePopBackStack()
                            } else {
                                navController.safeNavigate("home") {
                                    popUpTo(0) { inclusive = true }
                                    launchSingleTop = true
                                }
                            }
                        }
                    )
                }
                composable("upload") {
                    if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                        LaunchedEffect(Unit) {
                            android.widget.Toast.makeText(context, "Please sign in to post photos or videos", android.widget.Toast.LENGTH_SHORT).show()
                            navController.safeNavigate("auth") {
                                popUpTo("upload") { inclusive = true }
                            }
                        }
                    } else {
                        @OptIn(com.google.accompanist.permissions.ExperimentalPermissionsApi::class)
                        UploadScreen(
                            onNavigateToHome = { navController.safePopBackStack() },
                            onNavigateToProfile = {
                                val startDestId = navController.safeStartDestinationId()
                                navController.safeNavigate("profile") {
                                    if (startDestId != null) {
                                        popUpTo(startDestId) { saveState = true }
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            onNavigate = { route ->
                                navController.safeNavigate(route)
                            }
                        )
                    }
                }
                composable("inbox/{tab}") { backStackEntry ->
                    val tab = backStackEntry.arguments?.getString("tab") ?: "messages"
                    InboxScreen(
                        initialTab = tab,
                        onNavigateToHome = {
                            if (!navController.popBackStack()) {
                                navController.safeNavigate("home") {
                                    popUpTo("home") { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        },
                        onNavigate = { route ->
                            navController.safeNavigate(route)
                        }
                    )
                }
                composable("inbox") {
                    InboxScreen(
                        initialTab = "messages",
                        onNavigateToHome = {
                            if (!navController.popBackStack()) {
                                navController.safeNavigate("home") {
                                    popUpTo("home") { inclusive = false }
                                    launchSingleTop = true
                                }
                            }
                        },
                        onNavigate = { route ->
                            navController.safeNavigate(route)
                        }
                    )
                }
                
                composable("store") {
                    StoreScreen(
                        onNavigateBack = { navController.safePopBackStack() }
                    )
                }
                
                composable("follows/{userId}/{tab}") { backStackEntry ->
                    val targetUserId = backStackEntry.arguments?.getString("userId") ?: ""
                    val tab = backStackEntry.arguments?.getString("tab") ?: "following"
                    FollowsScreen(
                        targetUserId = targetUserId,
                        initialTab = tab,
                        onNavigateToProfile = { uid -> if (uid.isNotBlank()) navController.safeNavigate("profile/$uid") },
                        onBack = { navController.safePopBackStack() }
                    )
                }

                composable("profile/{userId}") { backStackEntry ->
                    val rawTargetUserId = backStackEntry.arguments?.getString("userId")
                    val targetUserId = rawTargetUserId?.let { android.net.Uri.decode(it).trim() }?.takeIf { it.isNotEmpty() }
                    val clearCtx = androidx.compose.ui.platform.LocalContext.current
                    androidx.compose.runtime.LaunchedEffect(targetUserId) {
                        com.example.notification.SocialIndiaNotificationManager.clearNotificationsForTarget(clearCtx, targetUserId)
                    }
                    ProfileScreen(
                        profileUserId = targetUserId,
                        onNavigateToEditProfile = { navController.safeNavigate("edit_profile") },
                        onNavigateToSettings = { navController.safeNavigate("settings") },
                        onNavigateToReel = { reelId ->
                            com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = reelId
                            navController.safeNavigate("reels")
                        },
                        onNavigateToPostDetail = { postId, authorId ->
                            if (postId.isNotBlank()) {
                                val dest = "post_detail/$postId" + (if (!authorId.isNullOrEmpty()) "?userId=$authorId" else "")
                                navController.safeNavigate(dest)
                            }
                        },
                        onNavigateToChat = { uid ->
                            if (uid.isNotBlank()) navController.safeNavigate("inbox_chat/$uid")
                        },
                        onNavigateToFollows = { uid, tab ->
                            if (uid.isNotBlank()) navController.safeNavigate("follows/$uid/${tab.ifBlank { "following" }}")
                        },
                        onNavigateToDiscoverPeople = { navController.safeNavigate("discover_people") },
                        onNavigateToSaved = { navController.safeNavigate("saved_posts") },
                        onBack = { navController.safePopBackStack() },
                        onNavigateToChannels = { navController.safeNavigate("broadcast_channels") },
                        onNavigateToBusinessDashboard = { navController.safeNavigate("business_dashboard") },
                        onNavigateToCreateAd = { postId ->
                            if (!postId.isNullOrBlank()) navController.safeNavigate("create_advertisement/$postId")
                            else navController.safeNavigate("create_advertisement")
                        },
                        onNavigate = { route ->
                            navController.safeNavigate(route)
                        }
                    )
                }
                composable("profile") {
                    ProfileScreen(
                        profileUserId = null,
                        onNavigateToEditProfile = { navController.safeNavigate("edit_profile") },
                        onNavigateToSettings = { navController.safeNavigate("settings") },
                        onNavigateToReel = { reelId ->
                            com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = reelId
                            navController.safeNavigate("reels")
                        },
                        onNavigateToPostDetail = { postId, authorId ->
                            if (postId.isNotBlank()) {
                                val dest = "post_detail/$postId" + (if (!authorId.isNullOrEmpty()) "?userId=$authorId" else "")
                                navController.safeNavigate(dest)
                            }
                        },
                        onNavigateToChat = { uid ->
                            if (uid.isNotBlank()) navController.safeNavigate("inbox_chat/$uid")
                        },
                        onNavigateToFollows = { uid, tab ->
                            if (uid.isNotBlank()) navController.safeNavigate("follows/$uid/${tab.ifBlank { "following" }}")
                        },
                        onNavigateToDiscoverPeople = { navController.safeNavigate("discover_people") },
                        onNavigateToSaved = { navController.safeNavigate("saved_posts") },
                        onBack = { navController.safePopBackStack() },
                        onOpenAccountSwitcher = { showAccountSwitcher = true },
                        onNavigateToChannels = { navController.safeNavigate("broadcast_channels") },
                        onNavigateToBusinessDashboard = { navController.safeNavigate("business_dashboard") },
                        onNavigateToCreateAd = { postId ->
                            if (!postId.isNullOrBlank()) navController.safeNavigate("create_advertisement/$postId")
                            else navController.safeNavigate("create_advertisement")
                        },
                        onNavigate = { route ->
                            navController.safeNavigate(route)
                        }
                    )
                }
                composable("inbox_chat/{userId}") { backStackEntry ->
                    val targetUserId = backStackEntry.arguments?.getString("userId") ?: ""
                    val clearCtx = androidx.compose.ui.platform.LocalContext.current
                    androidx.compose.runtime.LaunchedEffect(targetUserId) {
                        com.example.notification.SocialIndiaNotificationManager.clearNotificationsForTarget(clearCtx, targetUserId)
                    }
                    InboxScreen(
                        initialTab = "messages",
                        initialTargetUserId = targetUserId,
                        onNavigateToHome = {
                            navController.safeNavigate("home") {
                                popUpTo("home") { inclusive = false }
                                launchSingleTop = true
                            }
                        },
                        onNavigate = { route ->
                            navController.safeNavigate(route)
                        }
                    )
                }
                composable("edit_profile") {
                    EditProfileScreen(
                        onBack = { navController.safePopBackStack() }
                    )
                }
                composable("settings") {
                    var isAdmin by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    var isVerified by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        try {
                            val userId = com.example.model.RepositoryManager.getCurrentUserId()
                            if (userId.isEmpty()) return@LaunchedEffect
                            val doc = com.example.model.RepositoryManager.firestore.collection("users").document(userId).get().await()
                            val authUser = com.google.firebase.auth.FirebaseAuth.getInstance().currentUser
                            val authEmail = authUser?.email.orEmpty()
                            val isEmailVerified = authUser?.isEmailVerified == true
                            val isAllowlistedAdmin = isEmailVerified && authEmail.equals("abhinandankumar7867@gmail.com", ignoreCase = true)
                            isAdmin = (doc.getBoolean("isAdmin") ?: false) ||
                                doc.getString("role").equals("admin", ignoreCase = true) ||
                                isAllowlistedAdmin
                            isVerified = doc.getBoolean("isVerified") ?: false
                        } catch (_: Exception) {}
                    }
                    SettingsScreen(
                        onBack = { navController.safePopBackStack() },
                        onLogout = {
                            com.example.auth.MultiAccountManager.logoutCurrentAccount(context)
                            navController.safeNavigate("home") { popUpTo(0) }
                        },
                        isAdmin = isAdmin,
                        isVerified = isVerified,
                        onAdminClick = { navController.safeNavigate("admin_panel") },
                        onStudioClick = { navController.safeNavigate("creator_studio/overview") },
                        onDashboardClick = { navController.safeNavigate("professional_dashboard") },
                        onMonetizationClick = { navController.safeNavigate("monetization") },
                        onWalletClick = { navController.safeNavigate("wallet") },
                        onNavigateToEditProfile = { navController.safeNavigate("edit_profile") },
                        onLogin = { navController.safeNavigate("auth") },
                        onRequestVerification = { navController.safeNavigate("verification") },
                        onReviewVerifications = { navController.safeNavigate("verification_admin") },
                        onPrivacyClick = { navController.safeNavigate("privacy_settings") },
                        onNavigateToSaved = { navController.safeNavigate("saved_posts") },
                        onNavigateToCloseFriends = { navController.safeNavigate("close_friends") },
                        onNavigateToArchive = { navController.safeNavigate("archive_deleted") },
                        onNavigateToScheduled = { navController.safeNavigate("scheduled_content") },
                        onNavigateToChannels = { navController.safeNavigate("broadcast_channels") },
                        onOpenAccountSwitcher = { showAccountSwitcher = true },
                        onNavigateToBusinessDashboard = { navController.safeNavigate("business_dashboard") },
                        onNavigateToBusinessSetup = { navController.safeNavigate("business_setup") },
                        onNavigateToCreateAd = { navController.safeNavigate("create_advertisement") },
                        onNavigateToAdminAds = { navController.safeNavigate("admin_ad_manager") },
                        onNavigateToAccountSecurity = { navController.safeNavigate("account_security") },
                        onNavigateToAdminSecurity = { navController.safeNavigate("admin_security") },
                        onKycClick = { navController.safeNavigate("identity_verification") },
                        onAiHubClick = { navController.safeNavigate("ai_hub") },
                        onNavigateToReferrals = { navController.safeNavigate("referrals") },
                        onNavigateToDrafts = { navController.safeNavigate("drafts") },
                        onOpenReel = { reelId ->
                            if (reelId.isNotBlank()) navController.safeNavigate("post_detail/$reelId")
                        }
                    )
                }

                composable("referrals") {
                    ReferralRewardsScreen(
                        currentUserId = currentUserId,
                        onBack = { navController.safePopBackStack() },
                        onNavigateToWallet = { navController.safeNavigate("wallet") }
                    )
                }

                composable("identity_verification") {
                    com.example.ui.security.FaceKycScreen(
                        onBack = { navController.safePopBackStack() }
                    )
                }

                composable("account_security") {
                    com.example.ui.security.AccountSecurityScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToAdminSecurity = { navController.safeNavigate("admin_security") }
                    )
                }

                composable("admin_security") {
                    com.example.ui.security.AdminSecurityScreen(
                        onBack = { navController.safePopBackStack() }
                    )
                }
                
                composable("business_dashboard") {
                    BusinessDashboardScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToCreateAd = { postId ->
                            if (!postId.isNullOrBlank()) navController.safeNavigate("create_advertisement/$postId")
                            else navController.safeNavigate("create_advertisement")
                        },
                        onNavigateToSettings = { navController.safeNavigate("business_setup") }
                    )
                }

                composable("business_setup") {
                    BusinessSetupScreen(
                        onBack = { navController.safePopBackStack() },
                        onSetupComplete = {
                            navController.safeNavigate("business_dashboard") {
                                popUpTo("business_setup") { inclusive = true }
                            }
                        },
                        onNavigateToVerification = {
                            navController.safeNavigate("verification")
                        }
                    )
                }

                composable("create_advertisement") {
                    CreateAdvertisementScreen(
                        onBack = { navController.safePopBackStack() },
                        onAdCreated = { _ ->
                            navController.safeNavigate("business_dashboard") {
                                popUpTo("create_advertisement") { inclusive = true }
                            }
                        }
                    )
                }

                composable("create_advertisement/{postId}") { backStackEntry ->
                    val postId = backStackEntry.arguments?.getString("postId")
                    CreateAdvertisementScreen(
                        onBack = { navController.safePopBackStack() },
                        onAdCreated = { _ ->
                            navController.safeNavigate("business_dashboard") {
                                popUpTo("create_advertisement") { inclusive = true }
                            }
                        },
                        preselectedPostId = postId
                    )
                }

                composable("admin_ad_manager") {
                    AdminAdManagerScreen(
                        onBack = { navController.safePopBackStack() }
                    )
                }
                
                composable("verification") {
                    VerificationScreen(onBack = { navController.safePopBackStack() })
                }
                
                composable("verification_admin") {
                    VerificationAdminScreen(onNavigateBack = { navController.safePopBackStack() })
                }
                
                composable("privacy_settings") {
                    PrivacySettingsScreen(onBack = { navController.safePopBackStack() })
                }

                composable("saved_posts") {
                    SavedCollectionsScreen(
                        currentUserId = currentUserId,
                        onNavigateBack = { navController.safePopBackStack() },
                        onOpenPost = { postId ->
                            if (postId.isNotBlank()) navController.safeNavigate("post_detail/$postId")
                        }
                    )
                }

                composable("close_friends") {
                    CloseFriendsScreen(
                        currentUserId = currentUserId,
                        onNavigateBack = { navController.safePopBackStack() }
                    )
                }

                composable("archive_deleted") {
                    ArchiveAndDeletedScreen(
                        currentUserId = currentUserId,
                        onNavigateBack = { navController.safePopBackStack() },
                        onOpenPost = { postId ->
                            if (postId.isNotBlank()) navController.safeNavigate("post_detail/$postId")
                        },
                        onNavigateToReel = { reelId ->
                            if (reelId.isNotBlank()) {
                                com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = reelId
                                navController.safeNavigate("reels")
                            }
                        }
                    )
                }

                composable("scheduled_content") {
                    ScheduledContentScreen(
                        currentUserId = currentUserId,
                        onNavigateBack = { navController.safePopBackStack() }
                    )
                }

                composable("broadcast_channels") {
                    val currentUserName = com.example.auth.MultiAccountManager.activeAccount.value?.username?.ifEmpty { null }
                        ?: com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.displayName?.ifEmpty { null }
                        ?: "You"
                    BroadcastChannelsScreen(
                        currentUserId = currentUserId,
                        currentUsername = currentUserName,
                        currentUserAvatar = userAvatarUrl,
                        onNavigateBack = { navController.safePopBackStack() },
                        onOpenChannel = { channelId ->
                            if (channelId.isNotBlank()) navController.safeNavigate("broadcast_chat/$channelId")
                        }
                    )
                }

                composable("broadcast_chat/{channelId}") { backStackEntry ->
                    val channelId = backStackEntry.arguments?.getString("channelId") ?: ""
                    val currentUserName = com.example.auth.MultiAccountManager.activeAccount.value?.username?.ifEmpty { null }
                        ?: com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.displayName?.ifEmpty { null }
                        ?: "You"
                    BroadcastChannelChatScreen(
                        channelId = channelId,
                        currentUserId = currentUserId,
                        currentUsername = currentUserName,
                        currentUserAvatar = userAvatarUrl,
                        onNavigateBack = { navController.safePopBackStack() },
                        onOpenPost = { postId ->
                            if (postId.isNotBlank()) navController.safeNavigate("post_detail/$postId")
                        }
                    )
                }
                
                composable("creator_studio/{tab}") { entry ->
                    com.example.studio.CreatorStudio(entry.arguments?.getString("tab") ?: "overview") { navController.safePopBackStack() }
                }
                composable("professional_dashboard") {
                    var currentUser by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<com.example.model.User?>(null) }
                    var totalViews by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
                    var totalLikes by androidx.compose.runtime.remember { androidx.compose.runtime.mutableIntStateOf(0) }
                    var reachCount by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("0") }
                    var dashLoadDone by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
                    androidx.compose.runtime.LaunchedEffect(Unit) {
                        try {
                            val userId = com.example.model.RepositoryManager.getCurrentUserId()
                            if (userId.isEmpty()) {
                                dashLoadDone = true
                                return@LaunchedEffect
                            }
                            val doc = com.example.model.RepositoryManager.firestore.collection("users").document(userId).get().await()
                            currentUser = com.example.model.User(
                                id = doc.id,
                                username = doc.getString("username") ?: "",
                                avatarUrl = doc.getString("profilePicUrl") ?: doc.getString("avatar_url") ?: "",
                                isVerified = doc.getBoolean("isVerified") ?: false,
                                followerCount = doc.getLong("followerCount")?.toInt() ?: 0,
                                isMonetized = doc.getBoolean("isMonetized") ?: false,
                                monetizationRequested = doc.getBoolean("monetizationRequested") ?: false,
                                verificationRequested = doc.getBoolean("verificationRequested") ?: false,
                                earnings = doc.getDouble("earnings") ?: 0.0
                            )
                            
                            val videosSnap = com.example.model.RepositoryManager.firestore.collection("posts").whereEqualTo("userId", userId).get().await()
                            var views = 0
                            var likes = 0
                            for (v in videosSnap.documents) {
                                views += (v.getLong("views") ?: 0L).toInt()
                                likes += (v.getLong("likesCount") ?: 0L).toInt()
                            }
                            totalViews = views
                            totalLikes = likes
                            reachCount = com.example.utils.NumberFormatUtils.formatCount(views + likes)
                        } catch (_: Exception) {
                        } finally {
                            dashLoadDone = true
                        }
                    }
                    val dashUser = currentUser
                    if (dashUser != null) {
                        ProfessionalDashboardScreen(
                            user = dashUser,
                            onBack = { navController.safePopBackStack() },
                            onNavigateToMonetization = { navController.safeNavigate("monetization") },
                            onNavigateToWallet = { navController.safeNavigate("wallet") },
                            onNavigateToDrafts = { navController.safeNavigate("drafts") },
                            onNavigateToCalendar = { navController.safeNavigate("scheduled_content") },
                            onNavigateToReferrals = { navController.safeNavigate("referrals") },
                            onOpenPost = { postId -> if (postId.isNotBlank()) navController.safeNavigate("post_detail/$postId") }
                        )
                    } else if (dashLoadDone) {
                        androidx.compose.foundation.layout.Box(
                            modifier = androidx.compose.ui.Modifier.fillMaxSize(),
                            contentAlignment = androidx.compose.ui.Alignment.Center
                        ) {
                            androidx.compose.foundation.layout.Column(horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally) {
                                androidx.compose.material3.Text("Please sign in to view your dashboard")
                                androidx.compose.foundation.layout.Spacer(androidx.compose.ui.Modifier.height(12.dp))
                                androidx.compose.material3.Button(onClick = { navController.safePopBackStack() }) {
                                    androidx.compose.material3.Text("Go Back")
                                }
                            }
                        }
                    } else {
                        androidx.compose.foundation.layout.Box(modifier = androidx.compose.ui.Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
                            androidx.compose.material3.CircularProgressIndicator()
                        }
                    }
                }
                composable("webview/{url}") { backStackEntry ->
                    val encodedUrl = backStackEntry.arguments?.getString("url") ?: ""
                    val url = try {
                        java.net.URLDecoder.decode(encodedUrl, java.nio.charset.StandardCharsets.UTF_8.toString())
                    } catch (_: Exception) {
                        encodedUrl
                    }
                    WebViewScreen(url = url, onBack = { navController.safePopBackStack() })
                }
                composable("drafts") {
                    DraftsScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToScheduled = { navController.safeNavigate("scheduled_content") }
                    )
                }
                composable(
                    route = "post_detail/{postId}?userId={userId}",
                    arguments = listOf(
                        androidx.navigation.navArgument("postId") { type = androidx.navigation.NavType.StringType },
                        androidx.navigation.navArgument("userId") {
                            type = androidx.navigation.NavType.StringType
                            nullable = true
                            defaultValue = null
                        }
                    )
                ) { backStackEntry ->
                    val postId = backStackEntry.arguments?.getString("postId") ?: ""
                    val authorUserId = backStackEntry.arguments?.getString("userId")
                    PostDetailScreen(
                        initialPostId = postId,
                        userId = authorUserId,
                        onBack = { navController.safePopBackStack() },
                        onNavigateToProfile = { uid ->
                            if (uid.isNotBlank()) navController.safeNavigate("profile/$uid")
                        },
                        onNavigateToReel = { reelId ->
                            com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = reelId
                            navController.safeNavigate("reels")
                        },
                        onAudioClick = { trackId, trackTitle, trackArtist, trackCover ->
                            val eTrackId = java.net.URLEncoder.encode(if (trackId.isEmpty()) "unknown" else trackId, "UTF-8")
                            val eTrackName = java.net.URLEncoder.encode(if (trackTitle.isEmpty()) "Original Audio" else trackTitle, "UTF-8")
                            val eTrackArtist = java.net.URLEncoder.encode(if (trackArtist.isEmpty()) "Artist" else trackArtist, "UTF-8")
                            val eTrackCover = java.net.URLEncoder.encode(if (trackCover.isEmpty()) "default" else trackCover, "UTF-8")
                            navController.safeNavigate("audio_details/$eTrackId/$eTrackName/$eTrackArtist/$eTrackCover")
                        }
                    )
                }
                composable("post_detail/{postId}") { backStackEntry ->
                    val postId = backStackEntry.arguments?.getString("postId") ?: ""
                    val clearCtx = androidx.compose.ui.platform.LocalContext.current
                    androidx.compose.runtime.LaunchedEffect(postId) {
                        com.example.notification.SocialIndiaNotificationManager.clearNotificationsForTarget(clearCtx, postId)
                    }
                    PostDetailScreen(
                        initialPostId = postId,
                        userId = null,
                        onBack = { navController.safePopBackStack() },
                        onNavigateToProfile = { uid ->
                            if (uid.isNotBlank()) navController.safeNavigate("profile/$uid")
                        },
                        onNavigateToReel = { reelId ->
                            com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = reelId
                            navController.safeNavigate("reels")
                        },
                        onAudioClick = { trackId, trackTitle, trackArtist, trackCover ->
                            val eTrackId = java.net.URLEncoder.encode(if (trackId.isEmpty()) "unknown" else trackId, "UTF-8")
                            val eTrackName = java.net.URLEncoder.encode(if (trackTitle.isEmpty()) "Original Audio" else trackTitle, "UTF-8")
                            val eTrackArtist = java.net.URLEncoder.encode(if (trackArtist.isEmpty()) "Artist" else trackArtist, "UTF-8")
                            val eTrackCover = java.net.URLEncoder.encode(if (trackCover.isEmpty()) "default" else trackCover, "UTF-8")
                            navController.safeNavigate("audio_details/$eTrackId/$eTrackName/$eTrackArtist/$eTrackCover")
                        }
                    )
                }
                composable("story_viewer/{storyId}") { backStackEntry ->
                    val storyId = backStackEntry.arguments?.getString("storyId").orEmpty()
                    val clearCtx = androidx.compose.ui.platform.LocalContext.current
                    var loadedStory by remember(storyId) { mutableStateOf<com.example.model.StoryUiModel?>(null) }
                    var isLoading by remember(storyId) { mutableStateOf(true) }
                    var errorText by remember(storyId) { mutableStateOf<String?>(null) }

                    LaunchedEffect(storyId) {
                        isLoading = true
                        errorText = null
                        com.example.notification.SocialIndiaNotificationManager.clearNotificationsForTarget(clearCtx, storyId)
                        if (storyId.isBlank()) {
                            errorText = "Story link is invalid."
                            isLoading = false
                            return@LaunchedEffect
                        }
                        try {
                            val doc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                RepositoryManager.firestore.collection("stories").document(storyId).get().await()
                            }
                            if (doc != null && doc.exists()) {
                                val userId = doc.getString("userId").orEmpty()
                                var username = doc.getString("username").orEmpty().ifBlank { "Creator" }
                                var avatarUrl = doc.getString("avatarUrl").orEmpty()
                                var isVerified = doc.getBoolean("isVerified") ?: false
                                var badgeUrl = doc.getString("verificationBadgeUrl").orEmpty()
                                if (userId.isNotBlank() && (avatarUrl.isBlank() || username == "Creator")) {
                                    runCatching {
                                        val uDoc = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                                            RepositoryManager.firestore.collection("users").document(userId).get().await()
                                        }
                                        if (uDoc != null && uDoc.exists()) {
                                            username = uDoc.getString("username")?.ifBlank { username } ?: username
                                            avatarUrl = (uDoc.getString("profilePicUrl") ?: uDoc.getString("avatarUrl")).orEmpty().ifBlank { avatarUrl }
                                            isVerified = isVerified || (uDoc.getBoolean("isVerified") ?: false)
                                            badgeUrl = uDoc.getString("verificationBadgeUrl").orEmpty().ifBlank { badgeUrl }
                                        }
                                    }
                                }
                                val mediaUrl = (doc.getString("mediaUrl") ?: doc.getString("imageUrl") ?: doc.getString("videoUrl")).orEmpty()
                                val ts = doc.getLong("timestamp") ?: System.currentTimeMillis()
                                val expiresAt = doc.getLong("expiresAt") ?: 0L
                                val now = System.currentTimeMillis()
                                val isExpired = expiresAt > 0L && expiresAt < now
                                val ageMinutes = ((now - ts) / 60_000L).coerceAtLeast(0L)
                                val timeAgo = when {
                                    ageMinutes < 1L -> "Just now"
                                    ageMinutes < 60L -> "${ageMinutes}m ago"
                                    ageMinutes < 1440L -> "${ageMinutes / 60L}h ago"
                                    else -> "${ageMinutes / 1440L}d ago"
                                }
                                val likedList = (doc.get("likedBy") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                                val viewersList = (doc.get("viewers") as? List<*>)?.mapNotNull { it?.toString() } ?: emptyList()
                                if (mediaUrl.isBlank()) {
                                    errorText = "This story media is unavailable."
                                } else if (isExpired) {
                                    errorText = "This story has expired (older than 24h)."
                                } else {
                                    loadedStory = com.example.model.StoryUiModel(
                                        id = doc.id,
                                        username = username,
                                        avatarUrl = avatarUrl,
                                        imageUrl = mediaUrl,
                                        textOverlay = doc.getString("textOverlay").orEmpty(),
                                        timeAgo = timeAgo,
                                        mentionedUserId = doc.getString("mentionedUserId"),
                                        mentionedUsername = doc.getString("mentionedUsername"),
                                        isReback = doc.getBoolean("isReback") ?: false,
                                        repostedPostId = doc.getString("repostedPostId"),
                                        userId = userId.ifBlank { null },
                                        musicTrackName = doc.getString("musicTrackName"),
                                        musicTrackArtist = doc.getString("musicTrackArtist"),
                                        musicTrackUrl = doc.getString("musicTrackUrl"),
                                        viewers = viewersList,
                                        likedBy = likedList,
                                        likesCount = (doc.getLong("likesCount") ?: likedList.size.toLong()).toInt(),
                                        isVerified = isVerified,
                                        verificationBadgeUrl = badgeUrl,
                                        timestamp = ts,
                                        isCloseFriendsOnly = doc.getBoolean("isCloseFriendsOnly") ?: false,
                                        isExclusiveContent = doc.getBoolean("isExclusiveContent") ?: false,
                                        exclusivePrice = doc.getDouble("exclusivePrice") ?: 0.0,
                                        teaserCaption = doc.getString("teaserCaption").orEmpty(),
                                        blurredThumbnailUrl = doc.getString("blurredThumbnailUrl").orEmpty()
                                    )
                                }
                            } else {
                                errorText = "Story expired or unavailable."
                            }
                        } catch (e: Exception) {
                            errorText = e.localizedMessage?.ifBlank { "Unable to load story." } ?: "Unable to load story."
                        } finally {
                            isLoading = false
                        }
                    }

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        when {
                            isLoading -> {
                                androidx.compose.material3.CircularProgressIndicator(color = Color.White)
                            }
                            loadedStory != null -> {
                                StoryPlayerOverlay(
                                    stories = listOf(loadedStory!!),
                                    initialIndex = 0,
                                    onDismiss = { navController.safePopBackStack() },
                                    onRebackClick = { _, _ -> navController.safePopBackStack() },
                                    onProfileClick = { uid ->
                                        if (uid.isNotBlank()) {
                                            navController.safeNavigate("profile/${android.net.Uri.encode(uid)}")
                                        }
                                    },
                                    onAddStoryClick = { navController.safeNavigate("upload") },
                                    onNavigateToReel = { postId ->
                                        if (postId.isNotBlank()) {
                                            navController.safeNavigate("reel/$postId")
                                        }
                                    }
                                )
                            }
                            else -> {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(12.dp),
                                    modifier = Modifier.padding(24.dp)
                                ) {
                                    Text(
                                        text = errorText ?: "Story expired or unavailable.",
                                        color = Color.White,
                                        fontSize = 16.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                                    )
                                    Button(onClick = { navController.safePopBackStack() }) {
                                        Text("Go Back")
                                    }
                                }
                            }
                        }
                    }
                }
                composable("calendar") {
                    CalendarScreen(onBack = { navController.safePopBackStack() })
                }
                composable("monetization") {
                    MonetizationScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToWallet = {
                            navController.safeNavigate("wallet") { launchSingleTop = true }
                        },
                        onNavigateToAnalytics = {
                            navController.safeNavigate("professional_dashboard") { launchSingleTop = true }
                        },
                        onNavigateToBrandCollabs = {
                            navController.safeNavigate("brand_collabs") { launchSingleTop = true }
                        },
                        onNavigateToLeaderboard = {
                            navController.safeNavigate("leaderboard") { launchSingleTop = true }
                        },
                        onNavigateToVerification = {
                            navController.safeNavigate("verification") { launchSingleTop = true }
                        },
                        onNavigateToUpload = {
                            navController.safeNavigate("upload") { launchSingleTop = true }
                        },
                        onNavigateToPromotePost = { postId ->
                            if (postId.isNotBlank()) {
                                navController.safeNavigate("create_advertisement/$postId") { launchSingleTop = true }
                            } else {
                                navController.safeNavigate("create_advertisement") { launchSingleTop = true }
                            }
                        },
                        onOpenPost = { postId ->
                            if (postId.isNotBlank()) {
                                com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = postId
                                navController.safeNavigate("reels") { launchSingleTop = true }
                            }
                        }
                    )
                }
                composable("ai_hub") {
                    com.example.ui.AiHubScreen(
                        onNavigateBack = { navController.safePopBackStack() },
                        onNavigateToReel = { reelId ->
                            com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = reelId
                            navController.safeNavigate("reels") {
                                launchSingleTop = true
                            }
                        },
                        onNavigateToAiTool = { aiId ->
                            if (aiId.isNotBlank()) navController.safeNavigate("ai_tool/$aiId")
                        }
                    )
                }
                composable("ai_tool/{aiId}") { backStackEntry ->
                    val aiId = backStackEntry.arguments?.getString("aiId") ?: ""
                    com.example.ui.AiExecutionScreen(
                        aiId = aiId,
                        onNavigateBack = { navController.safePopBackStack() }
                    )
                }
                composable("admin_ai_manager") {
                    com.example.ui.AdminAiManagerScreen(
                        onNavigateBack = { navController.safePopBackStack() }
                    )
                }
                composable("admin_panel") {
                    AdminPanelScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToAiManager = { navController.safeNavigate("admin_ai_manager") },
                        onNavigateToAdsManager = { navController.safeNavigate("admin_ad_manager") }
                    )
                }
                composable("wallet") {
                    WalletScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToMonetization = {
                            navController.safeNavigate("monetization") { launchSingleTop = true }
                        },
                        onNavigateToExclusiveRequests = {
                            navController.safeNavigate("exclusive_requests") { launchSingleTop = true }
                        }
                    )
                }
                composable("exclusive_requests") {
                    ExclusiveRequestsScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToPost = { contentId, contentType ->
                            if (contentId.isNotBlank()) {
                                if (contentType.equals("REEL", true) || contentType.equals("VIDEO", true)) {
                                    com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = contentId
                                    navController.safeNavigate("reels")
                                } else {
                                    navController.safeNavigate("post_detail/$contentId")
                                }
                            }
                        }
                    )
                }
                composable("call_history") {
                    CallHistoryScreen(
                        onNavigateBack = { navController.safePopBackStack() }
                    )
                }
                composable("audio_room_setup") {
                    AudioRoomSetupScreen(
                        onNavigateBack = { navController.safePopBackStack() }
                    )
                }
                composable("zego_diagnostics") {
                    ZegoDiagnosticsScreen(
                        onNavigateBack = { navController.safePopBackStack() }
                    )
                }
                composable("leaderboard") {
                    CreatorLeaderboardScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToProfile = { uid ->
                            if (uid.isNotBlank()) navController.safeNavigate("profile/$uid")
                        },
                        onOpenReel = { postId ->
                            if (postId.isNotBlank()) {
                                com.example.viewmodel.VideoViewModel.selectedVideoIdToPlay = postId
                                navController.safeNavigate("reel/$postId") { launchSingleTop = true }
                            }
                        }
                    )
                }
                composable("daily_rewards") {
                    DailyRewardsAndLuckyBoxScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToCosmetics = { navController.safeNavigate("cosmetics_store") }
                    )
                }
                composable("cosmetics_store") {
                    CosmeticsAndThemesStoreScreen(onBack = { navController.safePopBackStack() })
                }
                composable("brand_collabs") {
                    BrandCollabsMarketplaceScreen(
                        onBack = { navController.safePopBackStack() },
                        onNavigateToProfile = { uid ->
                            if (uid.isNotBlank()) navController.safeNavigate("profile/$uid")
                        }
                    )
                }
                composable("watch_party/{roomId}") { backStackEntry ->
                    val roomId = backStackEntry.arguments?.getString("roomId") ?: "new"
                    WatchPartyScreen(
                        initialRoomId = roomId,
                        onBack = { navController.safePopBackStack() }
                    )
                }
                composable("templates") {
                    com.example.ui.templates.TemplateBrowserScreen(
                        initialTemplateId = null,
                        onClose = { navController.safePopBackStack() },
                        onTemplateReadyForEditor = { snapshot, uris, template ->
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                android.widget.Toast.makeText(context, "Please log in to create with templates", android.widget.Toast.LENGTH_SHORT).show()
                                navController.safeNavigate("auth")
                            } else {
                                GlobalState.pendingReadyTemplateSnapshot.value = snapshot
                                GlobalState.pendingReadyTemplateUris.value = uris
                                GlobalState.pendingReadyTemplateInfo.value = template
                                navController.safeNavigate("upload")
                            }
                        }
                    )
                }
                composable("templates/{templateId}") { backStackEntry ->
                    val tplId = backStackEntry.arguments?.getString("templateId")
                    com.example.ui.templates.TemplateBrowserScreen(
                        initialTemplateId = tplId,
                        onClose = { navController.safePopBackStack() },
                        onTemplateReadyForEditor = { snapshot, uris, template ->
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                android.widget.Toast.makeText(context, "Please log in to create with templates", android.widget.Toast.LENGTH_SHORT).show()
                                navController.safeNavigate("auth")
                            } else {
                                GlobalState.pendingReadyTemplateSnapshot.value = snapshot
                                GlobalState.pendingReadyTemplateUris.value = uris
                                GlobalState.pendingReadyTemplateInfo.value = template
                                navController.safeNavigate("upload")
                            }
                        }
                    )
                }
                composable("smart_templates") {
                    com.example.ui.templates.TemplateBrowserScreen(
                        initialTemplateId = null,
                        onClose = { navController.safePopBackStack() },
                        onTemplateReadyForEditor = { snapshot, uris, template ->
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                android.widget.Toast.makeText(context, "Please log in to create with templates", android.widget.Toast.LENGTH_SHORT).show()
                                navController.safeNavigate("auth")
                            } else {
                                GlobalState.pendingReadyTemplateSnapshot.value = snapshot
                                GlobalState.pendingReadyTemplateUris.value = uris
                                GlobalState.pendingReadyTemplateInfo.value = template
                                navController.safeNavigate("upload")
                            }
                        }
                    )
                }
                composable("smart_templates/{templateId}") { backStackEntry ->
                    val tplId = backStackEntry.arguments?.getString("templateId")
                    com.example.ui.templates.TemplateBrowserScreen(
                        initialTemplateId = tplId,
                        onClose = { navController.safePopBackStack() },
                        onTemplateReadyForEditor = { snapshot, uris, template ->
                            if (!com.example.model.RepositoryManager.isRealUserLoggedIn()) {
                                android.widget.Toast.makeText(context, "Please log in to create with templates", android.widget.Toast.LENGTH_SHORT).show()
                                navController.safeNavigate("auth")
                            } else {
                                GlobalState.pendingReadyTemplateSnapshot.value = snapshot
                                GlobalState.pendingReadyTemplateUris.value = uris
                                GlobalState.pendingReadyTemplateInfo.value = template
                                navController.safeNavigate("upload")
                            }
                        }
                    )
                }
            }
            
            InstagramUploadBanner(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 8.dp, end = 12.dp)
            )

            androidx.compose.animation.AnimatedVisibility(
                visible = !isOnline,
                enter = androidx.compose.animation.slideInVertically(initialOffsetY = { -it }) + androidx.compose.animation.fadeIn(),
                exit = androidx.compose.animation.slideOutVertically(targetOffsetY = { -it }) + androidx.compose.animation.fadeOut(),
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 52.dp, start = 16.dp, end = 16.dp)
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xEE1F1F24),
                    border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    shadowElevation = 6.dp
                ) {
                    Row(
                        modifier = Modifier
                            .clickable {
                                val backOnline = com.example.utils.NetworkMonitor.recheck(context)
                                GlobalState.homeFeedRefreshTrigger.value = System.currentTimeMillis()
                                if (backOnline) {
                                    android.widget.Toast.makeText(context, "Connected! Refreshing feed...", android.widget.Toast.LENGTH_SHORT).show()
                                } else {
                                    android.widget.Toast.makeText(context, "Still offline. Showing cached content.", android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                            .padding(horizontal = 16.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.WifiOff,
                            contentDescription = "Offline",
                            tint = Color(0xFFFF453A),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "No internet connection • Tap to retry",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
            
        val activeUpdate = effectiveUpdateConfig
        val forceReopenUpdate by GlobalState.forceReopenUpdateDialog.collectAsStateWithLifecycle()
        LaunchedEffect(forceReopenUpdate, activeUpdate?.versionCode) {
            if (forceReopenUpdate) {
                dismissedForCurrentSessionVersion = -1
                GlobalState.forceReopenUpdateDialog.value = false
            }
        }
        LaunchedEffect(activeUpdate, installedVersionCode, dismissedForCurrentSessionVersion) {
            val pendingUpdate = activeUpdate?.takeIf {
                it.popupEnabled && it.url.isNotBlank() && it.versionCode > installedVersionCode
            }
            if (pendingUpdate == null) {
                GlobalState.dismissedUpdateBannerInfo.value = null
            } else if (dismissedForCurrentSessionVersion == pendingUpdate.versionCode) {
                GlobalState.dismissedUpdateBannerInfo.value = pendingUpdate
            }
        }
        if (activeUpdate != null &&
            activeUpdate.popupEnabled &&
            activeUpdate.url.isNotBlank() &&
            activeUpdate.versionCode > installedVersionCode &&
            dismissedForCurrentSessionVersion != activeUpdate.versionCode
        ) {
            com.example.ui.UpdateDialog(
                updateInfo = activeUpdate,
                onDismissRequest = {
                    dismissedForCurrentSessionVersion = activeUpdate.versionCode
                    GlobalState.dismissedUpdateBannerInfo.value = activeUpdate
                },
                onUpdateVerifiedInstalled = {
                    installedVersionCode = com.example.utils.AppUpdateManager.getInstalledVersionCode(appContext)
                    dismissedForCurrentSessionVersion = activeUpdate.versionCode
                    GlobalState.dismissedUpdateBannerInfo.value = null
                }
            )
        }
            
        val globalUploadState by com.example.viewmodel.UploadViewModel.globalUploadState.collectAsStateWithLifecycle()
            
        val driveAuthLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
            androidx.activity.result.contract.ActivityResultContracts.StartActivityForResult()
        ) { result ->
            if (result.resultCode == android.app.Activity.RESULT_OK) {
                android.widget.Toast.makeText(context, "Google Drive Authorized! Please try uploading again.", android.widget.Toast.LENGTH_LONG).show()
            } else {
                android.widget.Toast.makeText(context, "Google Drive permission denied. Cannot upload.", android.widget.Toast.LENGTH_SHORT).show()
            }
            com.example.viewmodel.UploadViewModel.globalUploadState.value = com.example.viewmodel.UploadState.Idle
        }
            
        LaunchedEffect(globalUploadState) {
            if (globalUploadState is com.example.viewmodel.UploadState.Success || globalUploadState is com.example.viewmodel.UploadState.SuccessWithMessage || globalUploadState is com.example.viewmodel.UploadState.Error) {
                kotlinx.coroutines.delay(3000)
                com.example.viewmodel.UploadViewModel.globalUploadState.value = com.example.viewmodel.UploadState.Idle
            } else if (globalUploadState is com.example.viewmodel.UploadState.NeedsDriveAuth) {
                val intent = (globalUploadState as com.example.viewmodel.UploadState.NeedsDriveAuth).intent
                if (intent != null) {
                    try {
                        driveAuthLauncher.launch(intent)
                    } catch (e: Exception) {
                        android.widget.Toast.makeText(context, "Unable to launch Drive authorization", android.widget.Toast.LENGTH_SHORT).show()
                        com.example.viewmodel.UploadViewModel.globalUploadState.value = com.example.viewmodel.UploadState.Idle
                    }
                } else {
                    android.widget.Toast.makeText(context, "Drive Auth Intent is null", android.widget.Toast.LENGTH_SHORT).show()
                    com.example.viewmodel.UploadViewModel.globalUploadState.value = com.example.viewmodel.UploadState.Idle
                }
            }
        }
    }
    }

    val activeBannedPopup by com.example.security.AccountSuspensionManager.bannedPopupInfo.collectAsStateWithLifecycle()
    if (activeBannedPopup != null) {
        com.example.ui.security.BannedAccountRedAlertDialog(
            info = activeBannedPopup!!,
            onSwitchAccount = {
                com.example.security.AccountSuspensionManager.dismissBannedPopup()
                showAccountSwitcher = true
            },
            onLogout = {
                com.example.security.AccountSuspensionManager.dismissBannedPopup()
                com.example.auth.MultiAccountManager.logoutCurrentAccount(context)
                navController.safeNavigate("auth") {
                    popUpTo(0) { inclusive = true }
                }
            }
        )
    }

    if (showAccountSwitcher) {
        AccountSwitcherBottomSheet(
            onDismissRequest = { showAccountSwitcher = false },
            onAddAccount = {
                showAccountSwitcher = false
                navController.safeNavigate("auth")
            },
            onAccountSwitched = { _ ->
                showAccountSwitcher = false
                navController.safeNavigate("home") {
                    popUpTo(0) { inclusive = false }
                    launchSingleTop = true
                }
            }
        )
    }

    val storyLaunchReq by com.example.repository.StoryRingIndexManager.launchRequest.collectAsStateWithLifecycle()
    val storyReducedMotion = com.example.ui.motion.rememberReducedMotionEnabled()
    val storyScreenWidthPx = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics.widthPixels.toFloat().coerceAtLeast(1f)
    val storyScreenHeightPx = androidx.compose.ui.platform.LocalContext.current.resources.displayMetrics.heightPixels.toFloat().coerceAtLeast(1f)
    val lastStoryOrigin = remember(storyLaunchReq) {
        val req = storyLaunchReq
        if (req != null && req.boundsSizePx > 0f) {
            androidx.compose.ui.graphics.TransformOrigin(
                pivotFractionX = ((req.boundsLeftPx + req.boundsSizePx / 2f) / storyScreenWidthPx).coerceIn(0.05f, 0.95f),
                pivotFractionY = ((req.boundsTopPx + req.boundsSizePx / 2f) / storyScreenHeightPx).coerceIn(0.05f, 0.95f)
            )
        } else {
            androidx.compose.ui.graphics.TransformOrigin.Center
        }
    }
    androidx.compose.animation.AnimatedVisibility(
        visible = storyLaunchReq != null && storyLaunchReq?.stories?.isNotEmpty() == true,
        enter = androidx.compose.animation.fadeIn(
            androidx.compose.animation.core.tween(if (storyReducedMotion) 0 else 280)
        ) + androidx.compose.animation.scaleIn(
            initialScale = if (storyReducedMotion) 1f else 0.25f,
            transformOrigin = lastStoryOrigin,
            animationSpec = androidx.compose.animation.core.tween(if (storyReducedMotion) 0 else 280)
        ),
        exit = androidx.compose.animation.fadeOut(
            androidx.compose.animation.core.tween(if (storyReducedMotion) 0 else 240)
        ) + androidx.compose.animation.scaleOut(
            targetScale = if (storyReducedMotion) 1f else 0.25f,
            transformOrigin = lastStoryOrigin,
            animationSpec = androidx.compose.animation.core.tween(if (storyReducedMotion) 0 else 240)
        )
    ) {
        val req = storyLaunchReq
        if (req != null && req.stories.isNotEmpty()) {
            StoryPlayerOverlay(
                stories = req.stories,
                initialIndex = req.initialIndex.coerceIn(0, req.stories.lastIndex),
                onDismiss = {
                    com.example.repository.StoryRingIndexManager.dismissStoryViewer(context)
                },
                onRebackClick = { _, _ ->
                    com.example.repository.StoryRingIndexManager.dismissStoryViewer(context)
                },
                onProfileClick = { uid ->
                    com.example.repository.StoryRingIndexManager.dismissStoryViewer(context)
                    if (uid.isNotBlank()) {
                        navController.safeNavigate("profile/${android.net.Uri.encode(uid)}")
                    }
                },
                onAddStoryClick = {
                    com.example.repository.StoryRingIndexManager.dismissStoryViewer(context)
                    navController.safeNavigate("upload")
                },
                onNavigateToReel = { postId ->
                    com.example.repository.StoryRingIndexManager.dismissStoryViewer(context)
                    if (postId.isNotBlank()) {
                        navController.safeNavigate("reel/$postId")
                    }
                }
            )
        }
    }

    LaunchedEffect(activeCallState?.peerId, activeCallState?.status) {
        if (activeCallState == null) {
            isCallMinimizedToPip = false
        }
    }

    // 100% Full Screen Telegram-Style Calling Overlay or Slim "Return to call" bar when minimized
    activeCallState?.let { call ->
        var minimizedTickSec by remember(call.callId, call.connectedAtMs) { mutableIntStateOf(0) }
        LaunchedEffect(call.callId, call.status, call.connectedAtMs) {
            if (call.status == "connected") {
                while (true) {
                    delay(1000L)
                    minimizedTickSec++
                }
            } else {
                minimizedTickSec = 0
            }
        }
        if (!isCallMinimizedToPip) {
            CallOverlayScreen(
                call = call,
                onMinimizeToPip = {
                    isCallMinimizedToPip = true
                }
            )
        } else {
            com.example.calls.SlimReturnToCallBar(
                peerName = call.peerDisplayName.ifEmpty { call.peerUsername },
                elapsedSeconds = minimizedTickSec,
                onReturnClick = { isCallMinimizedToPip = false },
                onEndClick = {
                    isCallMinimizedToPip = false
                    GlobalCallManager.endCall(context)
                },
                modifier = Modifier.align(Alignment.TopCenter)
            )
        }
    }

    // Floating Picture-in-Picture (PiP) Mini-Player Overlay (Videos, Reels, Live, Calls)
    FloatingPipMiniPlayerOverlay(
        onExpandVideo = { pipItem ->
            if (pipItem.id.isNotBlank()) navController.safeNavigate("post_detail/${pipItem.id}")
        },
        onExpandCall = { _ ->
            isCallMinimizedToPip = false
        },
        onEndCallFromPip = { _ ->
            isCallMinimizedToPip = false
            GlobalCallManager.endCall()
        }
    )
    }

    // Screen-wide Super Hype Particle Burst & Heart Rain Overlay
    SuperHypeRainOverlay()

    // Global 3D Coin Collect & Withdrawal Celebration Overlay
    com.example.ui.components.CoinCelebrationOverlay()

    // Global Single-Pass GPU Particle Engine Overlay (Dust dissolve, Spoiler unlock bursts)
    com.example.ui.effects.GlobalParticleOverlay()
    }
}

@Composable
fun CallOverlayScreen(
    call: CallState,
    onMinimizeToPip: () -> Unit = {}
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    var callDurationSeconds by remember(call.callId) { mutableIntStateOf(0) }

    LaunchedEffect(call.status) {
        if (call.status == "connected") {
            while (true) {
                delay(1000L)
                callDurationSeconds++
            }
        }
    }

    com.example.calls.TelegramStyleCallScreen(
        peerName = call.peerDisplayName.ifEmpty { call.peerUsername },
        peerUsername = call.peerUsername,
        peerAvatarUrl = call.peerAvatarUrl,
        isVideo = call.isVideo,
        isOutgoing = call.isOutgoing,
        callStatus = call.status,
        elapsedSeconds = callDurationSeconds,
        incomingVideoUpgradeRequest = call.incomingVideoUpgrade,
        onAcceptCall = { GlobalCallManager.acceptCall(context) },
        onDeclineCall = {
            com.example.calls.CallAudioRouter.restoreNormal(context)
            GlobalCallManager.declineCall(context)
        },
        onMinimize = onMinimizeToPip,
        onEndCall = {
            com.example.calls.CallAudioRouter.restoreNormal(context)
            GlobalCallManager.endCall(context)
        },
        onToggleMute = { muted ->
            runCatching {
                val am = context.getSystemService(android.content.Context.AUDIO_SERVICE) as? android.media.AudioManager
                am?.isMicrophoneMute = muted
            }
        },
        onChangeAudioRoute = { route ->
            com.example.calls.CallAudioRouter.applyRoute(context, route)
        },
        onToggleCamera = { /* Handled once CallActivity starts */ },
        onRequestVideoUpgrade = { GlobalCallManager.requestVideoUpgrade() },
        onRespondVideoUpgrade = { accepted -> GlobalCallManager.respondVideoUpgrade(accepted) }
    )
}
data class FloatingHeartState(
    val id: Long,
    val xOffset: Float,
    val scale: Float,
    val color: Color
)

@Composable
fun FloatingHeartsContainer(modifier: Modifier = Modifier) {
    val hearts = remember { mutableStateListOf<FloatingHeartState>() }
    
    LaunchedEffect(Unit) {
        GlobalCallManager.heartEventFlow.collect { timestamp ->
            val count = (2..4).random()
            for (i in 0 until count) {
                val randomX = (-120..120).random()
                val randomScale = 0.7f + (kotlin.random.Random.nextFloat() * 0.6f)
                val randomColor = listOf(
                    Color(0xFFEE1D52),
                    Color(0xFFFF2D55),
                    Color(0xFFFF9500),
                    Color(0xFFFFCC00),
                    Color(0xFF8E44AD),
                    Color(0xFF3498DB)
                ).random()
                hearts.add(
                    FloatingHeartState(
                        id = timestamp + i + (0..10000).random(),
                        xOffset = randomX.toFloat(),
                        scale = randomScale,
                        color = randomColor
                    )
                )
                delay(100)
            }
        }
    }
    
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        hearts.forEach { heart ->
            key(heart.id) {
                var yOffset by remember { mutableStateOf(0f) }
                var alpha by remember { mutableStateOf(1f) }
                val wobbleSpeed = remember { (1..3).random() }
                val wobbleAmount = remember { (10..30).random() }
                
                LaunchedEffect(Unit) {
                    val duration = 3000
                    val startTime = System.currentTimeMillis()
                    while (System.currentTimeMillis() - startTime < duration) {
                        val elapsed = System.currentTimeMillis() - startTime
                        val progress = elapsed.toFloat() / duration
                        yOffset = -progress * 650f
                        alpha = 1f - (progress * 1.2f).coerceAtMost(1f)
                        delay(16)
                    }
                    hearts.removeAll { it.id == heart.id }
                }
                
                val wobble = kotlin.math.sin(yOffset / 50f * wobbleSpeed) * wobbleAmount
                
                Icon(
                    imageVector = Icons.Default.Favorite,
                    contentDescription = null,
                    tint = heart.color.copy(alpha = alpha),
                    modifier = Modifier
                        .offset(x = (heart.xOffset + wobble).dp, y = yOffset.dp)
                        .size((28 * heart.scale).dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun BottomNavigationBar(
    currentRoute: String?,
    userAvatarUrl: String,
    hasUnreadMessages: Boolean = false,
    onNavigate: (String) -> Unit,
    onOpenAccountSwitcher: () -> Unit = {}
) {
    val isReels = currentRoute == "reels"
    val isAppDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    val isDark = isAppDark || isReels

    val contentColor = if (isDark) Color.White else Color(0xFF141416)
    val inactiveColor = contentColor.copy(alpha = if (isReels) 0.95f else 0.81f)

    val fadeColor = if (isReels) Color(0xFF0C1014) else MaterialTheme.colorScheme.background

    val activeDockIndex = dockIndex(currentRoute)
    com.example.ui.components.LiquidGlassDock(
        isDark = isDark,
        fadeColor = fadeColor
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(54.dp)
                .tabHighlight(route = currentRoute, color = contentColor)
                .padding(horizontal = 8.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
                // 1. Home (tap on Home / double-tap = refresh & randomize Feed)
                var lastHomeClickTime by remember { mutableStateOf(0L) }
                IosNavIcon(
                    icon = if (activeDockIndex == 0) SocialGlyphs.homeOn else SocialGlyphs.home,
                    contentDescription = "Home",
                    isSelected = activeDockIndex == 0,
                    contentColor = contentColor,
                    inactiveColor = inactiveColor,
                    onClick = {
                        val now = System.currentTimeMillis()
                        if (currentRoute == "home") {
                            GlobalState.homeFeedRefreshTrigger.value = now
                            GlobalState.feedRandomShuffleTrigger.value = now
                        } else {
                            if (now - lastHomeClickTime < 500L) {
                                GlobalState.homeFeedRefreshTrigger.value = now
                                GlobalState.feedRandomShuffleTrigger.value = now
                            }
                            lastHomeClickTime = now
                            onNavigate("home")
                        }
                    }
                )

                // 2. Reels (tap while on Reels OR double-tap from anywhere = play random Reel!)
                var lastReelsClickTime by remember { mutableStateOf(0L) }
                IosNavIcon(
                    icon = if (currentRoute == "reels") SocialGlyphs.reelsOn else SocialGlyphs.reels,
                    contentDescription = "Reels",
                    isSelected = currentRoute == "reels",
                    contentColor = contentColor,
                    inactiveColor = inactiveColor,
                    onClick = {
                        val now = System.currentTimeMillis()
                        val isDoubleTap = (now - lastReelsClickTime) < 480L
                        lastReelsClickTime = now
                        if (currentRoute == "reels" || isDoubleTap) {
                            GlobalState.reelsRandomShuffleTrigger.value = now
                        }
                        if (currentRoute != "reels") {
                            onNavigate("reels")
                        }
                    }
                )

                // 3. Messages / Share (Center Instagram Paper-Plane tab with unread red dot)
                IosNavIcon(
                    icon = if (currentRoute?.startsWith("inbox") == true) SocialGlyphs.planeOn else SocialGlyphs.plane,
                    contentDescription = "Messages",
                    isSelected = currentRoute?.startsWith("inbox") == true,
                    contentColor = contentColor,
                    inactiveColor = inactiveColor,
                    showRedDot = hasUnreadMessages,
                    onClick = { onNavigate("inbox/messages") }
                )

                // 4. Discover / Search
                IosNavIcon(
                    icon = if (currentRoute == "discover") SocialGlyphs.searchOn else SocialGlyphs.search,
                    contentDescription = "Discover",
                    isSelected = currentRoute == "discover",
                    contentColor = contentColor,
                    inactiveColor = inactiveColor,
                    onClick = { onNavigate("discover") }
                )

                // 5. Profile with Instagram Selection Pop Bounce & Gradient Ring
                val isProfileSelected = currentRoute == "profile"
                val reducedMotion = com.example.ui.motion.rememberReducedMotionEnabled()
                var profileTapTick by remember { mutableIntStateOf(0) }
                val profileBounce = remember { androidx.compose.animation.core.Animatable(1f) }
                LaunchedEffect(isProfileSelected, profileTapTick, reducedMotion) {
                    if ((isProfileSelected || profileTapTick > 0) && !reducedMotion) {
                        profileBounce.snapTo(0.88f)
                        profileBounce.animateTo(1.18f, com.example.ui.motion.SocialMotion.floatSpec(com.example.ui.motion.SocialMotion.DurationQuick))
                        profileBounce.animateTo(1.06f, com.example.ui.motion.SocialMotion.springPop())
                    } else {
                        profileBounce.animateTo(
                            if (isProfileSelected) 1.06f else 1.0f,
                            com.example.ui.motion.SocialMotion.springSnappy(reducedMotion)
                        )
                    }
                }
                val profileScale = profileBounce.value
                val dotAlpha by animateFloatAsState(
                    targetValue = if (isProfileSelected) 1.0f else 0.0f,
                    animationSpec = com.example.ui.motion.SocialMotion.floatSpec(com.example.ui.motion.SocialMotion.DurationFast, reducedMotion),
                    label = "profile_dot"
                )

                val instagramRing = Brush.sweepGradient(
                    listOf(
                        Color(0xFFFBAA47),
                        Color(0xFFD91A46),
                        Color(0xFFA60F93),
                        Color(0xFFFBAA47)
                    )
                )

                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .bounceClick()
                        .combinedClickable(
                            interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                profileTapTick++
                                com.example.utils.SoundManager.playClickSound()
                                onNavigate("profile")
                            },
                            onLongClick = {
                                com.example.utils.SoundManager.playClickSound()
                                onOpenAccountSwitcher()
                            }
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Box(
                            modifier = Modifier
                                .graphicsLayer {
                                    scaleX = profileScale
                                    scaleY = profileScale
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            val navUid = RepositoryManager.getCurrentUserId()
                            if (navUid.isNotBlank() || userAvatarUrl.isNotEmpty()) {
                                com.example.ui.components.StoryAvatar(
                                    userId = navUid,
                                    size = 27.dp,
                                    avatarUrl = userAvatarUrl,
                                    username = RepositoryManager.currentUsername,
                                    enableStoryTap = false,
                                    contentDescription = "Profile Picture"
                                )
                            } else {
                                Icon(
                                    imageVector = if (isProfileSelected) SocialGlyphs.personOn else SocialGlyphs.person,
                                    contentDescription = "Profile",
                                    tint = if (isProfileSelected) contentColor else inactiveColor,
                                    modifier = Modifier.size(26.dp)
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(3.dp))

                        Box(
                            modifier = Modifier
                                .size(3.5.dp)
                                .graphicsLayer { alpha = dotAlpha }
                                .clip(CircleShape)
                                .background(contentColor)
                        )
                    }
                }
            }
        }
    }

@Composable
fun RowScope.IosCreateNavButton(
    isSelected: Boolean,
    contentColor: Color,
    inactiveColor: Color,
    isDark: Boolean,
    onClick: () -> Unit
) {
    val reducedMotion = com.example.ui.motion.rememberReducedMotionEnabled()
    var tapTick by remember { mutableIntStateOf(0) }
    val bounceScale = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(isSelected, tapTick, reducedMotion) {
        if ((isSelected || tapTick > 0) && !reducedMotion) {
            bounceScale.snapTo(0.88f)
            bounceScale.animateTo(1.18f, com.example.ui.motion.SocialMotion.floatSpec(com.example.ui.motion.SocialMotion.DurationQuick))
            bounceScale.animateTo(1.06f, com.example.ui.motion.SocialMotion.springPop())
        } else {
            bounceScale.animateTo(
                if (isSelected) 1.06f else 1.0f,
                com.example.ui.motion.SocialMotion.springSnappy(reducedMotion)
            )
        }
    }

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .bounceClick()
            .clickable(
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) {
                tapTick++
                com.example.utils.SoundManager.playClickSound()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .graphicsLayer {
                    scaleX = bounceScale.value
                    scaleY = bounceScale.value
                }
                .size(26.dp)
                .clip(RoundedCornerShape(8.dp))
                .border(
                    width = 1.8.dp,
                    color = if (isSelected) contentColor else inactiveColor,
                    shape = RoundedCornerShape(8.dp)
                ),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = "Create",
                tint = if (isSelected) contentColor else inactiveColor,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

@Composable
fun RowScope.IosNavIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    contentDescription: String,
    isSelected: Boolean,
    contentColor: Color,
    inactiveColor: Color,
    showRedDot: Boolean = false,
    onClick: () -> Unit
) {
    val reducedMotion = com.example.ui.motion.rememberReducedMotionEnabled()
    var tapTick by remember { mutableIntStateOf(0) }
    val bounceScale = remember { androidx.compose.animation.core.Animatable(1f) }
    LaunchedEffect(isSelected, tapTick, reducedMotion) {
        if ((isSelected || tapTick > 0) && !reducedMotion) {
            bounceScale.snapTo(0.88f)
            bounceScale.animateTo(1.18f, com.example.ui.motion.SocialMotion.floatSpec(com.example.ui.motion.SocialMotion.DurationQuick))
            bounceScale.animateTo(1.06f, com.example.ui.motion.SocialMotion.springPop())
        } else {
            bounceScale.animateTo(
                if (isSelected) 1.06f else 1.0f,
                com.example.ui.motion.SocialMotion.springSnappy(reducedMotion)
            )
        }
    }

    Box(
        modifier = Modifier
            .weight(1f)
            .fillMaxHeight()
            .semantics { selected = isSelected }
            .clickable(
                role = Role.Tab,
                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                indication = null
            ) {
                tapTick++
                com.example.utils.SoundManager.playClickSound()
                onClick()
            },
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(22.dp))
                .background(
                    if (isSelected) contentColor.copy(alpha = 0.16f) else Color.Transparent
                )
                .padding(horizontal = 14.dp, vertical = 7.dp),
            contentAlignment = Alignment.TopEnd
        ) {
            Icon(
                imageVector = icon,
                contentDescription = contentDescription,
                tint = if (isSelected) contentColor else inactiveColor,
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = bounceScale.value
                        scaleY = bounceScale.value
                    }
                    .size(26.dp)
            )
            if (showRedDot) {
                Box(
                    modifier = Modifier
                        .offset(x = 4.dp, y = (-2).dp)
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF3040))
                )
            }
        }
    }
}

@Composable
fun PlaceholderScreen(title: String) {
    Box(modifier = Modifier.fillMaxSize(), contentAlignment = androidx.compose.ui.Alignment.Center) {
        Text(text = title, color = Color.White, style = MaterialTheme.typography.headlineMedium)
    }
}
@androidx.compose.runtime.Composable
fun LocalCameraPreview(
    modifier: androidx.compose.ui.Modifier = androidx.compose.ui.Modifier,
    isFrontCamera: Boolean = true
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val lifecycleOwner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val previewView = androidx.compose.runtime.remember { androidx.camera.view.PreviewView(context).apply { scaleType = androidx.camera.view.PreviewView.ScaleType.FILL_CENTER
                    implementationMode = androidx.camera.view.PreviewView.ImplementationMode.COMPATIBLE } }
    
    androidx.compose.runtime.LaunchedEffect(isFrontCamera) {
        val cameraProviderFuture = androidx.camera.lifecycle.ProcessCameraProvider.getInstance(context)
        cameraProviderFuture.addListener({
            val cameraProvider = cameraProviderFuture.get()
            val preview = androidx.camera.core.Preview.Builder().build().also {
                it.surfaceProvider = previewView.surfaceProvider
            }
            val cameraSelector = if (isFrontCamera) androidx.camera.core.CameraSelector.DEFAULT_FRONT_CAMERA else androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA
            try {
                if (cameraProvider.hasCamera(cameraSelector)) {
                    cameraProvider.unbindAll()
                    cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview)
                } else {
                    // Try fallback
                    val fallback = if (cameraProvider.hasCamera(androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA)) {
                        androidx.camera.core.CameraSelector.DEFAULT_BACK_CAMERA
                    } else if (cameraProvider.hasCamera(androidx.camera.core.CameraSelector.DEFAULT_FRONT_CAMERA)) {
                        androidx.camera.core.CameraSelector.DEFAULT_FRONT_CAMERA
                    } else null
                    
                    if (fallback != null) {
                        cameraProvider.unbindAll()
                        cameraProvider.bindToLifecycle(lifecycleOwner, fallback, preview)
                    }
                }
            } catch (exc: Exception) {
                android.util.Log.e("CameraPreview", "Use case binding failed", exc)
            }
        }, androidx.core.content.ContextCompat.getMainExecutor(context))
    }
    
    androidx.compose.runtime.DisposableEffect(Unit) {
        onDispose {
            try {
                val cameraProviderFuture = androidx.camera.lifecycle.ProcessCameraProvider.getInstance(context)
                if (cameraProviderFuture.isDone) {
                    cameraProviderFuture.get().unbindAll()
                }
            } catch (_: Exception) {}
        }
    }
    
    androidx.compose.ui.viewinterop.AndroidView({ previewView }, modifier = modifier)
}



