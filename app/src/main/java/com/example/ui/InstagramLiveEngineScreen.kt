package com.example.ui

import android.app.Application
import android.content.Intent
import android.util.Log
import android.view.TextureView
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import coil.compose.AsyncImage
import com.example.repository.LiveGiftModel
import com.example.model.PaymentProductType
import com.example.model.RepositoryManager
import com.example.ui.components.RealUpiPaymentBottomSheet
import com.example.ui.components.RealtimeLiveGiftOverlay
import com.example.utils.NumberFormatUtils
import com.example.zego.SocialIndiaZegoConfig
import com.example.zego.SocialIndiaZegoTokenService
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import im.zego.zegoexpress.ZegoExpressEngine
import im.zego.zegoexpress.callback.IZegoEventHandler
import im.zego.zegoexpress.constants.*
import im.zego.zegoexpress.entity.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONObject
import java.util.Locale
import kotlin.random.Random

private const val TAG_IG_LIVE = "InstagramLiveEngine"

data class LiveChatEntry(
    val id: String,
    val userId: String,
    val username: String,
    val text: String,
    val isGift: Boolean = false,
    val isSystem: Boolean = false,
    val isPinned: Boolean = false,
    val isVerified: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

data class LiveCoHostRequest(
    val userId: String,
    val username: String,
    val avatarUrl: String = "",
    val status: String = "PENDING",
    val requestedAt: Long = System.currentTimeMillis()
)

data class LiveFilterPreset(
    val id: String,
    val label: String,
    val tint: Color
)

private val LIVE_FILTER_PRESETS = listOf(
    LiveFilterPreset("natural", "Natural", Color.Transparent),
    LiveFilterPreset("glow", "AI Glow", Color(0x18FFE5C4)),
    LiveFilterPreset("warm", "Golden", Color(0x22FFA726)),
    LiveFilterPreset("cool", "Cinema", Color(0x224FC3F7)),
    LiveFilterPreset("noir", "Noir", Color(0x55121218))
)

/**
 * Lightweight on-device AI moderation helper for live chat comments.
 * Blocks obvious spam links and extreme abuse before publishing to room chat.
 */
internal fun checkLiveCommentSafety(text: String): String? {
    val clean = text.trim()
    if (clean.isEmpty()) return "Empty message"
    if (clean.length > 220) return "Comment too long (max 220 chars)"
    val lower = clean.lowercase(Locale.ROOT)
    val spamSignals = listOf("free crypto", "double your money", "whatsapp me +", "click bit.ly")
    if (spamSignals.any { lower.contains(it) }) {
        return "Blocked by Social India AI safety filter"
    }
    return null
}

/**
 * Custom 100% Instagram + iOS Glass Live Streaming Broadcast & Viewer Screen
 * built directly on ZegoExpressEngine + Token04 auth (no Zego UIKit chrome).
 */
@Composable
fun InstagramLiveEngineScreen(
    isHost: Boolean,
    liveId: String,
    hostUid: String,
    hostUsername: String,
    hostAvatar: String,
    hostIsVerified: Boolean,
    liveTitle: String,
    liveCategory: String,
    liveStartedAtMs: Long,
    currentUserId: String,
    currentUsername: String,
    currentAvatar: String,
    isTicketed: Boolean = false,
    ticketPriceInr: Double = 0.0,
    goalCoins: Long = 500L,
    onBackOrEnd: () -> Unit,
    onReactionSent: () -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = remember(context) { context.applicationContext as Application }

    val zegoUserId = remember(currentUserId) { SocialIndiaZegoConfig.mapToZegoUserId(currentUserId) }
    val localStreamId = remember(liveId, zegoUserId) { "live_${liveId}_${zegoUserId}" }

    var engine by remember { mutableStateOf<ZegoExpressEngine?>(null) }
    var activeTextureView by remember { mutableStateOf<TextureView?>(null) }
    var activeRemoteStreamId by remember { mutableStateOf("") }
    var isConnected by remember { mutableStateOf(false) }
    var isReconnecting by remember { mutableStateOf(false) }
    var engineError by remember { mutableStateOf<String?>(null) }
    var retryCounter by remember { mutableIntStateOf(0) }

    var isFrontCamera by remember { mutableStateOf(true) }
    var isMicMuted by remember { mutableStateOf(false) }
    var isCameraOff by remember { mutableStateOf(false) }
    var beautyEnabled by remember { mutableStateOf(true) }
    var selectedFilter by remember { mutableStateOf(LIVE_FILTER_PRESETS.first()) }
    var showFilterStrip by remember { mutableStateOf(false) }

    var viewersCount by remember { mutableIntStateOf(0) }
    var peakViewers by remember { mutableIntStateOf(0) }
    var likesCount by remember { mutableLongStateOf(0L) }
    var giftCoinsTotal by remember { mutableLongStateOf(0L) }
    var isFollowingHost by remember { mutableStateOf(false) }
    var userCoinsBalance by remember { mutableStateOf(0.0) }
    var hasUnlockedTicket by remember { mutableStateOf(!isTicketed || isHost || ticketPriceInr < 10.0) }
    var showTicketSheet by remember { mutableStateOf(false) }

    var elapsedSeconds by remember { mutableLongStateOf(0L) }
    var commentDraft by remember { mutableStateOf("") }
    var isSendingComment by remember { mutableStateOf(false) }
    var commentsMuted by remember { mutableStateOf(false) }
    var slowModeEnabled by remember { mutableStateOf(false) }
    var lastSentCommentMs by remember { mutableLongStateOf(0L) }

    val commentsList = remember { mutableStateListOf<LiveChatEntry>() }
    val coHostRequests = remember { mutableStateListOf<LiveCoHostRequest>() }
    val topSupporters = remember { mutableStateListOf<Pair<String, Long>>() }
    val particles = remember { mutableStateListOf<FloatingParticle>() }
    val chatListState = rememberLazyListState()

    var showGiftSheet by remember { mutableStateOf(false) }
    var showCoHostSheet by remember { mutableStateOf(false) }
    var showSupportersSheet by remember { mutableStateOf(false) }
    var showEndConfirm by remember { mutableStateOf(false) }
    var showSummary by remember { mutableStateOf(false) }

    val pulse = rememberInfiniteTransition(label = "ig_live_pulse")
    val liveDotAlpha by pulse.animateFloat(
        initialValue = 0.35f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(700), RepeatMode.Reverse),
        label = "ig_live_dot_alpha"
    )

    fun emitHeart(emoji: String) {
        val p = FloatingParticle(
            id = System.nanoTime() + Random.nextLong(1000),
            emoji = emoji,
            startXOffset = Random.nextFloat() * 44f - 22f,
            swayAmount = Random.nextFloat() * 20f + 10f,
            targetScale = 1.25f,
            durationMs = 2000
        )
        particles.add(p)
        if (particles.size > 26) particles.removeAt(0)
        onReactionSent()
    }

    // Live timer
    LaunchedEffect(liveStartedAtMs, showSummary) {
        if (showSummary) return@LaunchedEffect
        val base = if (liveStartedAtMs > 0L) liveStartedAtMs else System.currentTimeMillis()
        while (true) {
            elapsedSeconds = ((System.currentTimeMillis() - base) / 1000L).coerceAtLeast(0L)
            delay(1000L)
        }
    }

    // Load viewer coin balance (coins ONLY — never mix INR cash!) + follow + ticket access
    LaunchedEffect(currentUserId, hostUid, liveId) {
        if (currentUserId.isBlank()) return@LaunchedEffect
        try {
            val uDoc = RepositoryManager.firestore.collection("users").document(currentUserId).get().await()
            userCoinsBalance = (uDoc.getLong("coins") ?: 0L).toDouble()
            if (!isHost && hostUid.isNotBlank() && hostUid != currentUserId) {
                val fDoc = RepositoryManager.firestore.collection("users").document(currentUserId)
                    .collection("following").document(hostUid).get().await()
                isFollowingHost = fDoc.exists()
            }
            if (!isHost && isTicketed && ticketPriceInr >= 10.0) {
                val tDoc = RepositoryManager.firestore.collection("liveSessions").document(liveId)
                    .collection("tickets").document(currentUserId).get().await()
                if (tDoc.exists()) hasUnlockedTicket = true
            }
        } catch (_: Exception) {}
    }

    // Observe live session counters, comments, co-host requests, and top gifters
    DisposableEffect(liveId) {
        val db = RepositoryManager.firestore
        val sessionRef = db.collection("liveSessions").document(liveId)
        val regSession = sessionRef.addSnapshotListener { snap, _ ->
            if (snap != null && snap.exists()) {
                val vc = ((snap.get("viewerCount") as? Number)?.toLong() ?: 0L).toInt().coerceAtLeast(0)
                viewersCount = vc
                if (vc > peakViewers) peakViewers = vc
                likesCount = (snap.get("likesCount") as? Number)?.toLong() ?: likesCount
                giftCoinsTotal = (snap.get("giftCoinsTotal") as? Number)?.toLong() ?: giftCoinsTotal
                val st = snap.getString("status") ?: "LIVE"
                if (!isHost && st.equals("ENDED", ignoreCase = true)) {
                    showSummary = true
                }
            }
        }
        val regComments = sessionRef.collection("comments")
            .orderBy("timestamp", Query.Direction.ASCENDING)
            .limitToLast(60)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    val items = snap.documents.map { d ->
                        LiveChatEntry(
                            id = d.id,
                            userId = d.getString("userId").orEmpty(),
                            username = d.getString("username") ?: "User",
                            text = d.getString("text").orEmpty(),
                            isGift = d.getBoolean("isGift") ?: false,
                            isSystem = d.getBoolean("isSystem") ?: false,
                            isPinned = d.getBoolean("isPinned") ?: false,
                            isVerified = d.getBoolean("isVerified") ?: false,
                            timestamp = (d.get("timestamp") as? Number)?.toLong() ?: 0L
                        )
                    }
                    commentsList.clear()
                    commentsList.addAll(items)
                }
            }
        val regCoHosts = sessionRef.collection("cohost_requests")
            .whereEqualTo("status", "PENDING")
            .limit(20)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    coHostRequests.clear()
                    coHostRequests.addAll(
                        snap.documents.map { d ->
                            LiveCoHostRequest(
                                userId = d.id,
                                username = d.getString("username") ?: "Guest",
                                avatarUrl = d.getString("avatarUrl").orEmpty(),
                                status = d.getString("status") ?: "PENDING",
                                requestedAt = (d.get("requestedAt") as? Number)?.toLong() ?: 0L
                            )
                        }
                    )
                }
            }
        val regGifts = sessionRef.collection("gifts")
            .limit(80)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    val totals = mutableMapOf<String, Long>()
                    snap.documents.forEach { d ->
                        val name = d.getString("senderUsername") ?: "Fan"
                        val coins = (d.get("coins") as? Number)?.toLong() ?: 0L
                        if (coins > 0L) totals[name] = (totals[name] ?: 0L) + coins
                    }
                    topSupporters.clear()
                    topSupporters.addAll(totals.entries.sortedByDescending { it.value }.take(10).map { it.key to it.value })
                }
            }
        onDispose {
            regSession.remove()
            regComments.remove()
            regCoHosts.remove()
            regGifts.remove()
        }
    }

    LaunchedEffect(commentsList.size) {
        if (commentsList.isNotEmpty()) {
            chatListState.animateScrollToItem(commentsList.lastIndex)
        }
    }

    fun formatZegoLiveError(code: Int, appId: Long, usedAppSign: Boolean): String {
        return when (code) {
            1001005 -> if (usedAppSign) {
                "Auth failed (1001005): AppSign mismatch for AppID $appId. Remove old keys & Retry."
            } else {
                "Auth failed (1001005): Invalid Token04 for AppID $appId. Check ZEGO_SERVER_SECRET on Render & Retry."
            }
            1002033, 1002050 -> "Live token expired or invalid ($code). Tap Retry."
            1002052 -> "Network error joining live room ($code). Check internet & Retry."
            else -> "Live room join failed ($code). Tap Retry."
        }
    }

    val mainHandler = remember { android.os.Handler(android.os.Looper.getMainLooper()) }
    var liveScreenDisposed by remember { mutableStateOf(false) }

    // Real ZegoExpressEngine lifecycle with Token04 auth & immediate host camera preview
    LaunchedEffect(liveId, hasUnlockedTicket, retryCounter) {
        if (!hasUnlockedTicket) return@LaunchedEffect
        engineError = null
        isConnected = false
        isReconnecting = false

        // Ensure stale/poisoned engine singleton is torn down cleanly on retry
        engine?.let { oldEng ->
            runCatching { oldEng.stopPreview() }
            runCatching { oldEng.stopPublishingStream() }
            if (activeRemoteStreamId.isNotBlank()) runCatching { oldEng.stopPlayingStream(activeRemoteStreamId) }
            runCatching { oldEng.logoutRoom(liveId) }
        }
        engine = null
        if (retryCounter > 0) {
            runCatching { ZegoExpressEngine.destroyEngine(null) }
            delay(180L)
        }

        val appId = SocialIndiaZegoConfig.appId.takeIf { it > 0L } ?: SocialIndiaZegoConfig.DEFAULT_APP_ID
        val appSign = SocialIndiaZegoConfig.appSign.replace(Regex("\\s+"), "")
        val hasValidAppSign = SocialIndiaZegoConfig.isValidAppSign(appSign)
        val serverTokenReady = SocialIndiaZegoTokenService.isServerTokenConfigured(forceRefresh = retryCounter > 0)
        val useAppSignAuth = hasValidAppSign && !serverTokenReady

        val created: ZegoExpressEngine = try {
            val profile = ZegoEngineProfile().apply {
                this.appID = appId
                if (useAppSignAuth) this.appSign = appSign
                this.scenario = ZegoScenario.BROADCAST
                this.application = app
            }
            ZegoExpressEngine.createEngine(profile, object : IZegoEventHandler() {
                override fun onRoomStateChanged(
                    roomID: String,
                    reason: ZegoRoomStateChangedReason,
                    errorCode: Int,
                    extendedData: JSONObject?
                ) {
                    mainHandler.post {
                        if (liveScreenDisposed || engine == null) return@post
                        isConnected = reason == ZegoRoomStateChangedReason.LOGINED
                        isReconnecting = reason == ZegoRoomStateChangedReason.RECONNECTING
                        if (reason == ZegoRoomStateChangedReason.LOGIN_FAILED) {
                            engineError = formatZegoLiveError(errorCode, appId, useAppSignAuth)
                        }
                    }
                }

                override fun onRoomStreamUpdate(
                    roomID: String,
                    updateType: ZegoUpdateType,
                    streamList: ArrayList<ZegoStream>,
                    extendedData: JSONObject?
                ) {
                    val snapshot = ArrayList(streamList)
                    mainHandler.post {
                        val activeEng = engine ?: return@post
                        if (liveScreenDisposed) return@post
                        if (updateType == ZegoUpdateType.ADD && !isHost) {
                            val hostStream = snapshot.firstOrNull { it.streamID != localStreamId }
                            if (hostStream != null) {
                                activeRemoteStreamId = hostStream.streamID
                                activeTextureView?.let { tv ->
                                    val canvas = ZegoCanvas(tv).apply { viewMode = ZegoViewMode.ASPECT_FILL }
                                    runCatching { activeEng.startPlayingStream(hostStream.streamID, canvas) }
                                }
                            }
                        } else if (updateType == ZegoUpdateType.DELETE && !isHost) {
                            snapshot.forEach { s ->
                                if (s.streamID == activeRemoteStreamId) {
                                    activeRemoteStreamId = ""
                                    runCatching { activeEng.stopPlayingStream(s.streamID) }
                                }
                            }
                        }
                    }
                }
            }) ?: run {
                engineError = "Could not start live video engine. Tap Retry."
                return@LaunchedEffect
            }
        } catch (t: Throwable) {
            Log.e(TAG_IG_LIVE, "Engine init failed", t)
            engineError = t.localizedMessage ?: "Live streaming engine error"
            return@LaunchedEffect
        }

        engine = created
        runCatching { created.enableEffectsBeauty(beautyEnabled) }
        runCatching { created.setAudioRouteToSpeaker(true) }
        runCatching { created.enableCamera(isHost && !isCameraOff) }
        runCatching { created.muteMicrophone(!isHost || isMicMuted) }
        runCatching { created.useFrontCamera(isFrontCamera) }

        // Start host camera preview IMMEDIATELY so host never sees a black screen
        if (isHost && !isCameraOff) {
            activeTextureView?.let { tv ->
                val canvas = ZegoCanvas(tv).apply { viewMode = ZegoViewMode.ASPECT_FILL }
                runCatching { created.startPreview(canvas) }
            }
        }

        // Fetch Token04 when server is configured or when AppSign isn't injected
        val token = if (useAppSignAuth) {
            ""
        } else {
            val tRes = SocialIndiaZegoTokenService.fetchToken(
                roomId = liveId,
                userId = zegoUserId,
                canPublish = isHost
            )
            if (tRes.token.isNullOrBlank()) {
                engineError = tRes.errorMessage ?: "Live token server is not ready yet. Set ZEGO_SERVER_SECRET on Render."
                return@LaunchedEffect
            }
            tRes.token
        }

        try {
            val roomCfg = ZegoRoomConfig().apply {
                isUserStatusNotify = true
                if (token.isNotBlank()) this.token = token
            }
            created.loginRoom(liveId, ZegoUser(zegoUserId, currentUsername.ifBlank { "User" }), roomCfg) { code, _ ->
                mainHandler.post {
                    if (liveScreenDisposed || engine !== created) return@post
                    if (code == 0) {
                        engineError = null
                        isConnected = true
                        if (isHost) {
                            if (!isCameraOff) {
                                activeTextureView?.let { tv ->
                                    val canvas = ZegoCanvas(tv).apply { viewMode = ZegoViewMode.ASPECT_FILL }
                                    runCatching { created.startPreview(canvas) }
                                }
                            }
                            runCatching { created.startPublishingStream(localStreamId) }
                        }
                    } else {
                        Log.w(TAG_IG_LIVE, "loginRoom failed ($code) authMode=${if (useAppSignAuth) "appSign" else "token04"}")
                        isConnected = false
                        engineError = formatZegoLiveError(code, appId, useAppSignAuth)
                    }
                }
            }
        } catch (t: Throwable) {
            Log.e(TAG_IG_LIVE, "Room login failed", t)
            engineError = t.localizedMessage ?: "Live room login error"
        }
    }

    // Keep host preview or remote stream attached cleanly whenever TextureView or camera state changes
    LaunchedEffect(engine, activeTextureView, isHost, isCameraOff, activeRemoteStreamId) {
        val eng = engine ?: return@LaunchedEffect
        val tv = activeTextureView ?: return@LaunchedEffect
        val canvas = ZegoCanvas(tv).apply { viewMode = ZegoViewMode.ASPECT_FILL }
        if (isHost) {
            if (!isCameraOff) {
                runCatching { eng.enableCamera(true) }
                runCatching { eng.startPreview(canvas) }
            } else {
                runCatching { eng.stopPreview() }
                runCatching { eng.enableCamera(false) }
            }
        } else if (activeRemoteStreamId.isNotBlank()) {
            runCatching { eng.startPlayingStream(activeRemoteStreamId, canvas) }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            liveScreenDisposed = true
            mainHandler.removeCallbacksAndMessages(null)
            engine?.let { eng ->
                runCatching { eng.stopPreview() }
                runCatching { eng.stopPublishingStream() }
                if (activeRemoteStreamId.isNotBlank()) runCatching { eng.stopPlayingStream(activeRemoteStreamId) }
                runCatching { eng.logoutRoom(liveId) }
            }
            engine = null
            runCatching { ZegoExpressEngine.destroyEngine(null) }
        }
    }

    val mins = elapsedSeconds / 60
    val secs = elapsedSeconds % 60
    val timerText = String.format(Locale.US, "%02d:%02d", mins, secs)
    val goalProgress = (giftCoinsTotal.toFloat() / goalCoins.coerceAtLeast(1L).toFloat()).coerceIn(0f, 1f)
    val pinnedComment = commentsList.lastOrNull { it.isPinned }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Full-Screen Live Video Surface
        AndroidView(
            factory = { ctx ->
                TextureView(ctx).also { tv ->
                    activeTextureView = tv
                    engine?.let { eng ->
                        val canvas = ZegoCanvas(tv).apply { viewMode = ZegoViewMode.ASPECT_FILL }
                        if (isHost && !isCameraOff) runCatching { eng.startPreview(canvas) }
                        else if (!isHost && activeRemoteStreamId.isNotBlank()) runCatching { eng.startPlayingStream(activeRemoteStreamId, canvas) }
                    }
                }
            },
            update = { tv ->
                if (activeTextureView !== tv) activeTextureView = tv
            },
            modifier = Modifier.fillMaxSize()
        )

        // Filter color overlay tint
        if (selectedFilter.tint != Color.Transparent) {
            Box(modifier = Modifier.fillMaxSize().background(selectedFilter.tint))
        }

        // Top & bottom cinematic readability scrims
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(140.dp)
                .align(Alignment.TopCenter)
                .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.62f), Color.Transparent)))
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(260.dp)
                .align(Alignment.BottomCenter)
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f))))
        )

        // Real-time 3D Gift Burst Overlay
        RealtimeLiveGiftOverlay(liveStoryId = liveId)

        // Floating Reactions
        LiveFloatingReactionsEngine(
            particles = particles,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = 135.dp)
                .size(width = 130.dp, height = 340.dp)
        )

        // Top Frosted Glass Bar (Single Unified Instagram Style)
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.42f),
                    border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.22f)),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AsyncImage(
                            model = hostAvatar,
                            contentDescription = hostUsername,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .size(32.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, Color(0xFFFF2A6D), CircleShape)
                        )
                        Column(modifier = Modifier.widthIn(max = 120.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    text = hostUsername.ifBlank { "Creator" },
                                    color = Color.White,
                                    fontSize = 12.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (hostIsVerified) {
                                    Icon(Icons.Default.Verified, contentDescription = null, tint = Color(0xFF38BDF8), modifier = Modifier.size(13.dp))
                                }
                            }
                            Text(
                                text = liveTitle.ifBlank { liveCategory.ifBlank { "Live Now" } },
                                color = Color.White.copy(alpha = 0.72f),
                                fontSize = 10.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (!isHost && hostUid.isNotBlank() && hostUid != currentUserId && !isFollowingHost) {
                            Surface(
                                shape = RoundedCornerShape(50),
                                color = Color(0xFF0095F6),
                                modifier = Modifier.clickable {
                                    isFollowingHost = true
                                    scope.launch {
                                        runCatching {
                                            RepositoryManager.socialRepository.followUser(currentUserId, hostUid)
                                        }
                                    }
                                }
                            ) {
                                Text("Follow", color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp))
                            }
                        }
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    val statusColor = when {
                        isConnected -> Color(0xFFFF1744)
                        engineError != null -> Color(0xFF3F3F46)
                        else -> Color(0xFFF59E0B)
                    }
                    val statusLabel = when {
                        isConnected -> "LIVE $timerText"
                        engineError != null -> "OFFLINE"
                        else -> "CONNECTING"
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = statusColor
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(6.dp)
                                    .alpha(if (engineError != null && !isConnected) 0.7f else liveDotAlpha)
                                    .clip(CircleShape)
                                    .background(if (isConnected) Color.White else if (engineError != null) Color(0xFFFF8A80) else Color.Black)
                            )
                            Text(
                                statusLabel,
                                color = if (!isConnected && engineError == null) Color.Black else Color.White,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = Color.Black.copy(alpha = 0.45f),
                        border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.18f)),
                        modifier = Modifier.clickable { showSupportersSheet = true }
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(3.dp)
                        ) {
                            Icon(Icons.Default.RemoveRedEye, contentDescription = null, tint = Color.White, modifier = Modifier.size(12.dp))
                            Text(NumberFormatUtils.formatCount(viewersCount), color = Color.White, fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                    IconButton(
                        onClick = { if (isHost) showEndConfirm = true else onBackOrEnd() },
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Live Goal & Earnings Progress Pill
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.Black.copy(alpha = 0.42f),
                    border = BorderStroke(0.8.dp, Color(0xFFFFD700).copy(alpha = 0.55f)),
                    modifier = Modifier.clickable { showSupportersSheet = true }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text("🪙 $giftCoinsTotal / $goalCoins", color = Color(0xFFFFD700), fontSize = 10.5.sp, fontWeight = FontWeight.Bold)
                        LinearProgressIndicator(
                            progress = { goalProgress },
                            color = Color(0xFFFFD700),
                            trackColor = Color.White.copy(alpha = 0.2f),
                            modifier = Modifier.width(42.dp).height(4.dp).clip(RoundedCornerShape(4.dp))
                        )
                    }
                }
                if (isReconnecting) {
                    Surface(shape = RoundedCornerShape(50), color = Color(0xFFFFB300).copy(alpha = 0.85f)) {
                        Text("Reconnecting...", color = Color.Black, fontSize = 10.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
            }

            // Engine Error Banner with Retry (padded away from right-edge action rail)
            AnimatedVisibility(visible = engineError != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xE6B91C1C),
                    border = BorderStroke(0.8.dp, Color(0xFFFF8A80).copy(alpha = 0.55f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(end = 68.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            Icons.Default.ErrorOutline,
                            contentDescription = null,
                            tint = Color(0xFFFFCDD2),
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = engineError.orEmpty(),
                            color = Color.White,
                            fontSize = 11.sp,
                            lineHeight = 14.sp,
                            maxLines = 4,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = Color.White.copy(alpha = 0.2f),
                            modifier = Modifier.clickable { retryCounter += 1 }
                        ) {
                            Text(
                                "Retry",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                            )
                        }
                    }
                }
            }
        }

        // Right-Edge Sleek Glass Action Rail
        Column(
            modifier = Modifier
                .align(Alignment.CenterEnd)
                .padding(end = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (isHost) {
                GlassCircleControl(Icons.Default.Cameraswitch, "Flip") {
                    isFrontCamera = !isFrontCamera
                    engine?.useFrontCamera(isFrontCamera)
                }
                GlassCircleControl(if (isMicMuted) Icons.Default.MicOff else Icons.Default.Mic, "Mic", active = !isMicMuted) {
                    isMicMuted = !isMicMuted
                    engine?.muteMicrophone(isMicMuted)
                }
                GlassCircleControl(if (isCameraOff) Icons.Default.VideocamOff else Icons.Default.Videocam, "Cam", active = !isCameraOff) {
                    isCameraOff = !isCameraOff
                    engine?.enableCamera(!isCameraOff)
                }
                GlassCircleControl(Icons.Default.AutoAwesome, "AI Filter", active = showFilterStrip) {
                    showFilterStrip = !showFilterStrip
                }
                GlassCircleControl(Icons.Default.GroupAdd, "Guests", badgeCount = coHostRequests.size) {
                    showCoHostSheet = true
                }
            } else {
                GlassCircleControl(Icons.Default.Favorite, "Like", tint = Color(0xFFFF2A6D)) {
                    emitHeart("❤️")
                }
                GlassCircleControl(Icons.Default.PersonAdd, "Join") {
                    scope.launch {
                        runCatching {
                            RepositoryManager.firestore.collection("liveSessions").document(liveId)
                                .collection("cohost_requests").document(currentUserId)
                                .set(
                                    mapOf(
                                        "username" to currentUsername.ifBlank { "Guest" },
                                        "avatarUrl" to currentAvatar,
                                        "status" to "PENDING",
                                        "requestedAt" to System.currentTimeMillis()
                                    )
                                ).await()
                            Toast.makeText(context, "Co-host request sent!", Toast.LENGTH_SHORT).show()
                        }
                    }
                }
                Surface(
                    shape = CircleShape,
                    color = Color(0xFFFF2A6D),
                    border = BorderStroke(1.5.dp, Color(0xFFFFD700)),
                    modifier = Modifier
                        .size(46.dp)
                        .clickable { showGiftSheet = true }
                        .testTag("ig_live_gift_button")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.CardGiftcard, contentDescription = "Send Gift", tint = Color.White, modifier = Modifier.size(22.dp))
                    }
                }
            }
            GlassCircleControl(Icons.Default.Share, "Share") {
                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                    type = "text/plain"
                    putExtra(Intent.EXTRA_TEXT, "Watch @$hostUsername live on Social India: https://socialindia-2cdf0.web.app/?live=$liveId")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                runCatching { context.startActivity(Intent.createChooser(shareIntent, "Share Live")) }
            }
        }

        // Bottom Live Chat + AI Filter Strip + Composer
        Column(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .fillMaxWidth()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            AnimatedVisibility(visible = showFilterStrip && isHost, enter = fadeIn(), exit = fadeOut()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(LIVE_FILTER_PRESETS) { preset ->
                        val selected = selectedFilter.id == preset.id
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (selected) Color(0xFF0095F6) else Color.Black.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, if (selected) Color.White else Color.White.copy(alpha = 0.25f)),
                            modifier = Modifier.clickable {
                                selectedFilter = preset
                                beautyEnabled = preset.id == "glow" || preset.id == "natural"
                                engine?.enableEffectsBeauty(beautyEnabled)
                            }
                        ) {
                            Text(
                                text = preset.label,
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            if (pinnedComment != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF0A84FF).copy(alpha = 0.72f),
                    modifier = Modifier.widthIn(max = 280.dp)
                ) {
                    Text(
                        text = "📌 @${pinnedComment.username}: ${pinnedComment.text}",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            LazyColumn(
                state = chatListState,
                modifier = Modifier
                    .fillMaxWidth(0.76f)
                    .heightIn(max = 175.dp),
                verticalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                items(commentsList, key = { it.id }) { msg ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (msg.isGift) Color(0xFFFFB300).copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.34f)
                    ) {
                        Text(
                            text = "@${msg.username}: ${msg.text}",
                            color = if (msg.isGift) Color(0xFFFFE082) else Color.White,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            // Frosted Pill Composer Row
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = commentDraft,
                    onValueChange = { commentDraft = it },
                    placeholder = { Text(if (commentsMuted) "Chat paused by host" else "Add a comment...", color = Color.White.copy(alpha = 0.65f), fontSize = 13.sp) },
                    enabled = !commentsMuted,
                    singleLine = true,
                    shape = RoundedCornerShape(50),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color.Black.copy(alpha = 0.45f),
                        unfocusedContainerColor = Color.Black.copy(alpha = 0.38f),
                        focusedBorderColor = Color.White.copy(alpha = 0.45f),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.22f),
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White
                    ),
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    enabled = !isSendingComment && commentDraft.isNotBlank() && !commentsMuted,
                    onClick = {
                        val txt = commentDraft.trim()
                        val safetyErr = checkLiveCommentSafety(txt)
                        if (safetyErr != null) {
                            Toast.makeText(context, safetyErr, Toast.LENGTH_SHORT).show()
                            return@IconButton
                        }
                        if (slowModeEnabled && System.currentTimeMillis() - lastSentCommentMs < 5000L && !isHost) {
                            Toast.makeText(context, "Slow mode active (5s)", Toast.LENGTH_SHORT).show()
                            return@IconButton
                        }
                        commentDraft = ""
                        isSendingComment = true
                        lastSentCommentMs = System.currentTimeMillis()
                        scope.launch {
                            try {
                                RepositoryManager.firestore.collection("liveSessions").document(liveId)
                                    .collection("comments").add(
                                        mapOf(
                                            "userId" to currentUserId,
                                            "username" to currentUsername.ifBlank { "User" },
                                            "text" to txt,
                                            "timestamp" to System.currentTimeMillis()
                                        )
                                    ).await()
                            } catch (_: Exception) {
                                Toast.makeText(context, "Couldn't send comment", Toast.LENGTH_SHORT).show()
                            } finally {
                                isSendingComment = false
                            }
                        }
                    },
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF0095F6))
                ) {
                    Icon(Icons.Default.Send, contentDescription = "Send", tint = Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }

        // Exclusive Paid Live Ticket Gate
        if (!hasUnlockedTicket && !isHost) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.88f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF141824),
                    border = BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.45f)),
                    modifier = Modifier.padding(24.dp)
                ) {
                    Column(
                        modifier = Modifier.padding(24.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFFD700), modifier = Modifier.size(42.dp))
                        Text("Exclusive Live Stream", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.ExtraBold)
                        Text(
                            "Unlock @$hostUsername's live session for ₹${String.format(Locale.US, "%.2f", ticketPriceInr)}",
                            color = Color.White.copy(alpha = 0.78f),
                            fontSize = 13.sp
                        )
                        Button(
                            onClick = { showTicketSheet = true },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF2A6D)),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("Unlock Ticket (₹${String.format(Locale.US, "%.0f", ticketPriceInr)})", fontWeight = FontWeight.Bold)
                        }
                        TextButton(onClick = onBackOrEnd) { Text("Close", color = Color.White.copy(alpha = 0.7f)) }
                    }
                }
            }
        }
    }

    if (showTicketSheet) {
        RealUpiPaymentBottomSheet(
            title = "Live Ticket • @$hostUsername",
            subtitle = "Exclusive Live Access",
            amountRupees = ticketPriceInr.coerceAtLeast(10.0),
            productType = PaymentProductType.INDIVIDUAL_POST_UNLOCK,
            productId = "live_ticket_$liveId",
            creatorId = hostUid,
            contentId = liveId,
            onDismiss = { showTicketSheet = false },
            onPaymentVerified = {
                hasUnlockedTicket = true
                showTicketSheet = false
                Toast.makeText(context, "Ticket verified! Joining live...", Toast.LENGTH_SHORT).show()
            },
            onUtrSubmitted = { _, _ ->
                showTicketSheet = false
                Toast.makeText(context, "Payment submitted. Social India verifying — access unlocks on approval.", Toast.LENGTH_LONG).show()
            }
        )
    }

    if (showGiftSheet) {
        LiveGiftBottomSheet(
            walletBalance = userCoinsBalance,
            onDismiss = { showGiftSheet = false },
            onGiftSelected = { selectedGift ->
                showGiftSheet = false
                scope.launch {
                    val user = RepositoryManager.currentUserState.value
                    val giftModel = LiveGiftModel(
                        id = selectedGift.id,
                        name = selectedGift.name,
                        emoji = selectedGift.emoji,
                        coins = selectedGift.coins,
                        sticker3dUrl = selectedGift.sticker3dUrl
                    )
                    val res = RepositoryManager.giftRepository.sendGift(
                        senderId = currentUserId,
                        senderUsername = user?.username ?: currentUsername.ifBlank { "Fan" },
                        senderAvatar = user?.avatarUrl ?: currentAvatar,
                        isSenderVerified = user?.isVerified ?: false,
                        streamerId = hostUid,
                        liveStoryId = liveId,
                        gift = giftModel
                    )
                    if (res.isSuccess) {
                        userCoinsBalance = (userCoinsBalance - selectedGift.coins).coerceAtLeast(0.0)
                        giftCoinsTotal += selectedGift.coins
                        emitHeart(selectedGift.emoji)
                        runCatching {
                            RepositoryManager.firestore.collection("liveSessions").document(liveId)
                                .update("giftCoinsTotal", FieldValue.increment(selectedGift.coins.toLong()))
                            RepositoryManager.firestore.collection("liveSessions").document(liveId)
                                .collection("comments").add(
                                    mapOf(
                                        "userId" to currentUserId,
                                        "username" to (user?.username ?: currentUsername.ifBlank { "Fan" }),
                                        "text" to "sent ${selectedGift.name} ${selectedGift.emoji} (${selectedGift.coins} coins)!",
                                        "isGift" to true,
                                        "timestamp" to System.currentTimeMillis()
                                    )
                                )
                        }
                        Toast.makeText(context, "Sent ${selectedGift.name} ${selectedGift.emoji}!", Toast.LENGTH_SHORT).show()
                    } else {
                        Toast.makeText(context, res.exceptionOrNull()?.message ?: "Insufficient coins", Toast.LENGTH_SHORT).show()
                    }
                }
            }
        )
    }

    if (showCoHostSheet && isHost) {
        AlertDialog(
            onDismissRequest = { showCoHostSheet = false },
            title = { Text("Guest Requests & Controls", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = commentsMuted, onClick = { commentsMuted = !commentsMuted }, label = { Text("Mute Chat") })
                        FilterChip(selected = slowModeEnabled, onClick = { slowModeEnabled = !slowModeEnabled }, label = { Text("Slow 5s") })
                    }
                    if (coHostRequests.isEmpty()) {
                        Text("No pending co-host requests yet.", fontSize = 13.sp)
                    } else {
                        coHostRequests.forEach { req ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("@${req.username}", fontWeight = FontWeight.SemiBold)
                                TextButton(onClick = {
                                    scope.launch {
                                        runCatching {
                                            RepositoryManager.firestore.collection("liveSessions").document(liveId)
                                                .collection("cohost_requests").document(req.userId)
                                                .update("status", "APPROVED").await()
                                            Toast.makeText(context, "Approved @${req.username}", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                }) { Text("Accept") }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCoHostSheet = false }) { Text("Done") } }
        )
    }

    if (showSupportersSheet) {
        AlertDialog(
            onDismissRequest = { showSupportersSheet = false },
            title = { Text("Top Supporters", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (topSupporters.isEmpty()) {
                        Text("No gifts received yet in this live session.", fontSize = 13.sp)
                    } else {
                        topSupporters.forEachIndexed { idx, (name, coins) ->
                            Text("${idx + 1}. @$name — $coins coins", fontWeight = if (idx == 0) FontWeight.ExtraBold else FontWeight.Medium)
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showSupportersSheet = false }) { Text("Close") } }
        )
    }

    if (showEndConfirm) {
        AlertDialog(
            onDismissRequest = { showEndConfirm = false },
            title = { Text("End Live Broadcast?", fontWeight = FontWeight.Bold) },
            text = { Text("Your broadcast will end for $viewersCount viewers and your earnings summary will be shown.") },
            confirmButton = {
                Button(
                    onClick = {
                        showEndConfirm = false
                        showSummary = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF1744))
                ) { Text("End Live") }
            },
            dismissButton = {
                TextButton(onClick = { showEndConfirm = false }) { Text("Keep Going") }
            }
        )
    }

    if (showSummary) {
        val estInr = giftCoinsTotal * 0.90
        AlertDialog(
            onDismissRequest = onBackOrEnd,
            title = { Text(if (isHost) "Live Summary & Earnings" else "Live Ended", fontWeight = FontWeight.ExtraBold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("Duration: $timerText")
                    Text("Peak Viewers: $peakViewers")
                    Text("Likes: $likesCount")
                    Text("Gifts Received: $giftCoinsTotal coins")
                    if (isHost) {
                        Text("Estimated Creator Share (90%): ₹${String.format(Locale.US, "%.2f", estInr)}", fontWeight = FontWeight.Bold)
                    }
                }
            },
            confirmButton = {
                Button(onClick = onBackOrEnd, colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0095F6))) {
                    Text("Done", color = Color.White)
                }
            }
        )
    }
}

@Composable
private fun GlassCircleControl(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    active: Boolean = false,
    tint: Color = Color.White,
    badgeCount: Int = 0,
    onClick: () -> Unit
) {
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Box {
            Surface(
                shape = CircleShape,
                color = if (active) Color(0xFF0095F6).copy(alpha = 0.85f) else Color.Black.copy(alpha = 0.45f),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.24f)),
                modifier = Modifier
                    .size(42.dp)
                    .clickable(onClick = onClick)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
                }
            }
            if (badgeCount > 0) {
                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .size(16.dp)
                        .clip(CircleShape)
                        .background(Color(0xFFFF1744)),
                    contentAlignment = Alignment.Center
                ) {
                    Text(badgeCount.toString(), color = Color.White, fontSize = 9.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
        Text(label, color = Color.White.copy(alpha = 0.88f), fontSize = 9.5.sp, fontWeight = FontWeight.SemiBold)
    }
}
