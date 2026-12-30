package com.example.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.geometry.Rect
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.RepositoryManager
import com.example.model.User
import com.example.model.Video
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

@Immutable
data class CommentTipEntry(
    val id: String,
    val senderId: String,
    val senderName: String,
    val senderAvatar: String,
    val emoji: String,
    val giftName: String,
    val coins: Int,
    val timestamp: Long
)

/**
 * Animated Top Supporters & Tippers strip rendered directly inside the Comment Sheet.
 */
@Composable
fun CommentTippersStrip(
    tippers: List<CommentTipEntry>,
    canTip: Boolean,
    onTipClick: () -> Unit,
    onProfileClick: (String) -> Unit
) {
    val totalCoins = remember(tippers) { tippers.sumOf { it.coins } }
    val pulse = rememberInfiniteTransition(label = "tip_pulse")
    val glowAlpha by pulse.animateFloat(
        initialValue = 0.40f,
        targetValue = 0.95f,
        animationSpec = infiniteRepeatable(tween(950, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "tip_glow"
    )
    val badgeScale by pulse.animateFloat(
        initialValue = 1.0f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(tween(800, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "tip_badge_scale"
    )

    Surface(
        shape = RoundedCornerShape(16.dp),
        color = Color(0xFF1F1606).copy(alpha = 0.94f),
        border = BorderStroke(
            width = 1.25.dp,
            brush = Brush.horizontalGradient(
                listOf(
                    Color(0xFFFFD54F).copy(alpha = if (tippers.isNotEmpty()) glowAlpha else 0.45f),
                    Color(0xFFFF2A6D).copy(alpha = if (tippers.isNotEmpty()) glowAlpha * 0.85f else 0.35f),
                    Color(0xFFFFB300).copy(alpha = if (tippers.isNotEmpty()) glowAlpha else 0.45f)
                )
            )
        ),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Icon(
                        Icons.Default.CardGiftcard,
                        contentDescription = null,
                        tint = Color(0xFFFFD54F),
                        modifier = Modifier.size(17.dp).scale(if (tippers.isNotEmpty()) badgeScale else 1f)
                    )
                    Text(
                        text = if (tippers.isNotEmpty()) {
                            val word = if (totalCoins == 1) "Coin" else "Coins"
                            "Top Tippers · $totalCoins $word (₹$totalCoins)"
                        } else {
                            "Support with Coin Tips"
                        },
                        color = Color(0xFFFFF3C4),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.sp
                    )
                }
                if (canTip) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = Color.Transparent,
                        modifier = Modifier
                            .clip(RoundedCornerShape(12.dp))
                            .background(Brush.horizontalGradient(listOf(Color(0xFFFF2A6D), Color(0xFFFFB300))))
                            .clickable(onClick = onTipClick)
                    ) {
                        Text(
                            text = "🎁 Send Tip",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
            }

            if (tippers.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    tippers.take(15).forEachIndexed { idx, tip ->
                        val rankTag = when (idx) {
                            0 -> "👑"
                            1 -> "🥈"
                            2 -> "🥉"
                            else -> null
                        }
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = when (idx) {
                                0 -> Color(0xFFFFD54F).copy(alpha = 0.25f)
                                1 -> Color(0xFFE0E7FF).copy(alpha = 0.16f)
                                2 -> Color(0xFFFFCC80).copy(alpha = 0.16f)
                                else -> Color.White.copy(alpha = 0.10f)
                            },
                            border = BorderStroke(
                                1.dp,
                                when (idx) {
                                    0 -> Color(0xFFFFD54F)
                                    1 -> Color(0xFFC7D2FE).copy(alpha = 0.7f)
                                    2 -> Color(0xFFFFB74D).copy(alpha = 0.7f)
                                    else -> Color.White.copy(alpha = 0.2f)
                                }
                            ),
                            modifier = Modifier.clickable {
                                if (tip.senderId.isNotBlank()) onProfileClick(tip.senderId)
                            }
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(5.dp)
                            ) {
                                if (rankTag != null) {
                                    Text(rankTag, fontSize = 12.sp)
                                }
                                Text(tip.emoji, fontSize = 14.sp)
                                if (tip.senderAvatar.isNotBlank()) {
                                    AsyncImage(
                                        model = tip.senderAvatar,
                                        contentDescription = tip.senderName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(20.dp)
                                            .clip(CircleShape)
                                            .border(0.8.dp, Color(0xFFFFD54F), CircleShape)
                                    )
                                }
                                Text(
                                    text = "@${tip.senderName.removePrefix("@").take(14)}",
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Surface(
                                    shape = RoundedCornerShape(8.dp),
                                    color = Color(0xFFFFB300).copy(alpha = 0.22f)
                                ) {
                                    Text(
                                        text = "+${tip.coins} ${if (tip.coins == 1) "Coin" else "Coins"}",
                                        color = Color(0xFFFFD54F),
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.dp)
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

val QUICK_COMMENT_EMOJIS = listOf("❤️", "🔥", "😍", "👏", "😂")

/**
 * Instagram-style quick emoji comment bar triggered on holding/touching the Comment button.
 */
@Composable
fun QuickCommentEmojiBar(
    visible: Boolean,
    onEmojiSelected: (String) -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) + scaleIn(spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMediumLow)),
        exit = fadeOut(tween(120)) + scaleOut(tween(120)),
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = Color(0xF0181820),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.18f)),
            shadowElevation = 10.dp
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QUICK_COMMENT_EMOJIS.forEach { emoji ->
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.08f))
                            .clickable { onEmojiSelected(emoji) },
                        contentAlignment = Alignment.Center
                    ) {
                        Text(emoji, fontSize = 21.sp)
                    }
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

/**
 * Smooth floating burst animation when a quick emoji comment is sent.
 */
@Composable
fun FloatingEmojiBurstOverlay(
    emoji: String?,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier,
    burstId: Long = 0L
) {
    if (emoji.isNullOrBlank()) return
    val progress = remember(emoji, burstId) { Animatable(0f) }
    LaunchedEffect(emoji, burstId) {
        progress.snapTo(0f)
        progress.animateTo(1f, animationSpec = tween(durationMillis = 900, easing = FastOutSlowInEasing))
        onFinished()
    }
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        val p = progress.value
        val arcs = listOf(
            Triple(-52f, -110f, -16f),
            Triple(0f, -155f, 0f),
            Triple(52f, -105f, 18f)
        )
        arcs.forEachIndexed { idx, (dx, dy, rot) ->
            val localP = (p * 1.18f - idx * 0.08f).coerceIn(0f, 1f)
            val curveX = dx * localP + (if (idx == 1) 18f else 0f) * kotlin.math.sin(localP * Math.PI).toFloat()
            val scale = when {
                localP < 0.25f -> 0.45f + (localP / 0.25f) * 0.85f
                localP < 0.72f -> 1.3f - ((localP - 0.25f) / 0.47f) * 0.15f
                else -> 1.15f * (1f - ((localP - 0.72f) / 0.28f) * 0.55f)
            }
            Text(
                text = emoji,
                fontSize = (28 + idx * 4).sp,
                modifier = Modifier
                    .graphicsLayer {
                        translationX = curveX * density
                        translationY = dy * localP * density
                        rotationZ = rot * localP
                        scaleX = scale
                        scaleY = scale
                        alpha = if (localP < 0.68f) 1f else (1f - (localP - 0.68f) / 0.32f).coerceIn(0f, 1f)
                    }
            )
        }
    }
}

/**
 * Instagram-style inline Quick Share bubble: loads recent/suggested users right on screen
 * so one tap sends a Reel/Post immediately without opening a full share sheet.
 */
@Composable
fun QuickShareBar(
    visible: Boolean,
    video: Video,
    currentUserId: String,
    onOpenFullShare: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var targets by remember(visible, currentUserId) { mutableStateOf<List<User>>(emptyList()) }
    var isLoading by remember(visible, currentUserId) { mutableStateOf(false) }
    var sentIds by remember(visible, video.id, currentUserId) { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(visible, currentUserId) {
        if (!visible || currentUserId.isBlank()) return@LaunchedEffect
        isLoading = true
        try {
            val loaded = withContext(Dispatchers.IO) {
                val db = RepositoryManager.firestore
                val followingIds = try {
                    db.collection("users").document(currentUserId)
                        .collection("following").limit(10).get().await()
                        .documents.map { it.id }
                } catch (_: Exception) { emptyList() }
                val snap = if (followingIds.isNotEmpty()) {
                    db.collection("users").whereIn(com.google.firebase.firestore.FieldPath.documentId(), followingIds.take(10)).get().await()
                } else {
                    return@withContext emptyList<User>()
                }
                snap.documents.mapNotNull { d ->
                    if (d.id == currentUserId) return@mapNotNull null
                    val uname = d.getString("username")?.ifBlank { "user" } ?: "user"
                    val avatar = d.getString("profilePicUrl")
                        ?: d.getString("avatarUrl")
                        ?: d.getString("avatar_url")
                        ?: ""
                    User(id = d.id, username = uname, avatarUrl = avatar)
                }.take(4)
            }
            targets = loaded
        } catch (_: Exception) {
            targets = emptyList()
        } finally {
            isLoading = false
        }
    }

    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    var showCenteredSent by remember(visible, video.id, currentUserId) { mutableStateOf(false) }
    var hoveredIdx by remember(visible, video.id, currentUserId) { mutableIntStateOf(-1) }
    var viewport by remember { mutableStateOf(Rect.Zero) }
    val bounds = remember(targets) { mutableMapOf<Int, Rect>() }
    val requestIds = remember(visible, video.id, currentUserId) { mutableMapOf<String, String>() }
    var sending by remember(visible, video.id, currentUserId) { mutableStateOf(false) }
    LaunchedEffect(showCenteredSent) {
        if (showCenteredSent) {
            kotlinx.coroutines.delay(1100L)
            showCenteredSent = false
            onDismiss()
        }
    }
    val sendToTarget: (User) -> Unit = { target ->
        if (target.id !in sentIds && !sending && !showCenteredSent) {
            sending = true
            val id = requestIds.getOrPut(target.id) { java.util.UUID.randomUUID().toString() }
            scope.launch {
                try {
                    check(canSharePublicPost(video.id, currentUserId, target.id))
                    RepositoryManager.socialRepository.sendMessage(
                        senderId = currentUserId,
                        receiverId = target.id,
                        message = if (video.isMediaAnImage) "Shared a post" else "Shared a reel",
                        sharedVideoId = video.id,
                        mediaType = if (video.isMediaAnImage) "shared_post" else "shared_reel",
                        customMessageId = id
                    )
                    sentIds = sentIds + target.id
                    showCenteredSent = true
                    scope.launch { RepositoryManager.socialRepository.recordUniquePostShare(video.id, currentUserId) }
                    if (com.example.utils.AccessibilityPreferences.hapticFeedbackEnabled.value) {
                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                    }
                } catch (cancel: kotlinx.coroutines.CancellationException) {
                    throw cancel
                } catch (_: Exception) {
                    Toast.makeText(context, "Unable to share this post. Check access and connection.", Toast.LENGTH_SHORT).show()
                } finally {
                    sending = false
                }
            }
        }
    }
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(150)) + scaleIn(spring(dampingRatio = 0.7f)),
        exit = fadeOut(tween(120)) + scaleOut(tween(120)),
        modifier = modifier
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            if (hoveredIdx in targets.indices) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = Color(0xE61A1F24),
                    modifier = Modifier.padding(bottom = 6.dp)
                ) {
                    Text(
                        text = "@${targets[hoveredIdx].username}",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 3.dp)
                    )
                }
            }
            Box(contentAlignment = Alignment.Center) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = Color(0xF51A1F24),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    shadowElevation = 14.dp
                ) {
                    Row(
                        modifier = Modifier
                            .onGloballyPositioned { viewport = it.boundsInRoot() }
                            .pointerInput(targets, currentUserId, video.id, visible) {
                                if (targets.isEmpty()) return@pointerInput
                                fun track(point: androidx.compose.ui.geometry.Offset) {
                                    val idx = shareHit(point + viewport.topLeft, viewport, targets.indices.map { bounds[it] })
                                    if (idx != hoveredIdx && idx >= 0 && com.example.utils.AccessibilityPreferences.hapticFeedbackEnabled.value) {
                                        haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.TextHandleMove)
                                    }
                                    hoveredIdx = idx
                                }
                                detectDragGestures(
                                    onDragStart = { track(it) },
                                    onDrag = { change, _ -> track(change.position) },
                                    onDragEnd = {
                                        val sel = hoveredIdx
                                        hoveredIdx = -1
                                        if (sel in targets.indices) sendToTarget(targets[sel])
                                    },
                                    onDragCancel = { hoveredIdx = -1 }
                                )
                            }
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                            .horizontalScroll(rememberScrollState()),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (isLoading) {
                            CircularProgressIndicator(
                                color = Color(0xFF38BDF8),
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(24.dp)
                            )
                        } else if (targets.isEmpty()) {
                            TextButton(onClick = onOpenFullShare) { Text("Choose recipient") }
                        } else {
                            targets.forEachIndexed { idx, target ->
                                val isSent = target.id in sentIds
                                val isHovered = idx == hoveredIdx
                                val avatarScale by androidx.compose.animation.core.animateFloatAsState(
                                    targetValue = if (isHovered) 1.28f else 1f,
                                    animationSpec = spring(dampingRatio = 0.6f, stiffness = 420f),
                                    label = "quick_send_hover_$idx"
                                )
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier
                                        .width(50.dp)
                                        .onGloballyPositioned { bounds[idx] = it.boundsInRoot() }
                                        .graphicsLayer {
                                            scaleX = avatarScale
                                            scaleY = avatarScale
                                        }
                                        .clickable(enabled = !isSent) { sendToTarget(target) }
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        if (target.avatarUrl.isNotBlank()) {
                                            AsyncImage(
                                                model = target.avatarUrl,
                                                contentDescription = target.username,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier
                                                    .size(38.dp)
                                                    .clip(CircleShape)
                                                    .border(
                                                        if (isHovered) 2.dp else 1.5.dp,
                                                if (isSent) Color(0xFF10B981) else Color(0xFF38BDF8),
                                                CircleShape
                                            )
                                    )
                                } else {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(listOf(Color(0xFFEE1D52), Color(0xFF3B82F6)))
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Text(
                                            target.username.take(1).uppercase(),
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                                if (isSent) {
                                    Box(
                                        modifier = Modifier
                                            .size(38.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xCC10B981)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = "Sent", tint = Color.White, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (isSent) "Sent" else target.username.take(8),
                                color = if (isSent) Color(0xFF34D399) else Color.White,
                                fontSize = 9.5.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                // More button to open full share sheet
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(42.dp)
                        .clickable {
                            onDismiss()
                            onOpenFullShare()
                        }
                ) {
                    Box(
                        modifier = Modifier
                            .size(38.dp)
                            .clip(CircleShape)
                            .background(Color.White.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.MoreHoriz, contentDescription = "More", tint = Color.White, modifier = Modifier.size(20.dp))
                    }
                    Spacer(modifier = Modifier.height(2.dp))
                    Text("More", color = Color.White.copy(alpha = 0.85f), fontSize = 9.5.sp)
                }
                IconButton(onClick = onDismiss, modifier = Modifier.size(24.dp)) {
                    Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White.copy(alpha = 0.65f), modifier = Modifier.size(15.dp))
                }
            }
        }
        androidx.compose.animation.AnimatedVisibility(
            visible = showCenteredSent,
            enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.85f),
            exit = fadeOut(tween(160))
        ) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Color(0xE6374151),
                shadowElevation = 10.dp
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
                    Text("Sent", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                }
            }
        }
        }
        }
    }
}
