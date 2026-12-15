package com.example.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.model.RepositoryManager
import com.example.repository.StoryRingIndexManager
import com.example.repository.StoryRingKind
import com.example.repository.StoryRingStateEvaluator
import com.example.ui.motion.rememberReducedMotionEnabled
import com.example.utils.MediaResolver
import com.example.utils.bounceClick
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos

/**
 * Single shared clock driving every visible unseen/uploading StoryAvatar ring
 * so N avatars never spawn N infinite animation loops, and ticks stop cleanly
 * when off-screen or backgrounded.
 */
object StoryRingSharedClock {
    private val clockExceptionHandler = CoroutineExceptionHandler { _, _ -> }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate + clockExceptionHandler)

    var unseenRotationDeg by mutableFloatStateOf(0f)
        private set
    var uploadRotationDeg by mutableFloatStateOf(0f)
        private set
    var breathScale by mutableFloatStateOf(1f)
        private set

    private var activeSubscribers = 0
    private var isResumed = true
    private var tickJob: Job? = null

    fun setLifecycleResumed(resumed: Boolean) {
        if (isResumed == resumed) return
        isResumed = resumed
        updateTickerState()
    }

    fun acquire() {
        activeSubscribers++
        updateTickerState()
    }

    fun release() {
        activeSubscribers = (activeSubscribers - 1).coerceAtLeast(0)
        updateTickerState()
    }

    private fun updateTickerState() {
        val shouldRun = activeSubscribers > 0 && isResumed
        if (shouldRun && tickJob?.isActive != true) {
            tickJob = scope.launch {
                val startNs = System.nanoTime()
                while (isActive && activeSubscribers > 0 && isResumed) {
                    val elapsedMs = (System.nanoTime() - startNs) / 1_000_000.0
                    unseenRotationDeg = ((elapsedMs % 4000.0) / 4000.0 * 360.0).toFloat()
                    uploadRotationDeg = ((elapsedMs % 1000.0) / 1000.0 * 360.0).toFloat()
                    val phase = ((elapsedMs % 2000.0) / 2000.0) * 2.0 * PI
                    breathScale = (1.02 - 0.02 * cos(phase)).toFloat()
                    delay(16L)
                }
            }
        } else if (!shouldRun) {
            tickJob?.cancel()
            tickJob = null
        }
    }
}

private val UnseenGradientColors = listOf(
    Color(0xFF00F5FF),
    Color(0xFF38BDF8),
    Color(0xFFFFE600),
    Color(0xFFFF2E93),
    Color(0xFFA855F7),
    Color(0xFF00E676),
    Color(0xFF00F5FF)
)

private val CloseFriendsGradientColors = listOf(
    Color(0xFF34D399),
    Color(0xFF10B981),
    Color(0xFF059669),
    Color(0xFF34D399)
)

private val SeenRingColor = Color(0xFF8A8B8F).copy(alpha = 0.60f)

@Composable
fun StoryAvatar(
    userId: String,
    size: Dp,
    avatarUrl: String? = null,
    username: String = "",
    displayName: String = "",
    showPlusBadgeIfNoStory: Boolean = false,
    forceNoRing: Boolean = false,
    enableStoryTap: Boolean = true,
    onOpenProfile: (() -> Unit)? = null,
    onOpenStory: ((ownerId: String) -> Unit)? = null,
    onAddStory: (() -> Unit)? = null,
    contentDescription: String? = null,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = rememberReducedMotionEnabled()

    val viewerId = RepositoryManager.getCurrentUserId()
    LaunchedEffect(viewerId) {
        StoryRingIndexManager.ensureStarted(viewerId)
    }

    LaunchedEffect(userId, avatarUrl, username) {
        StoryRingIndexManager.cacheUserMeta(userId, avatarUrl, username)
    }

    val indexMap by StoryRingIndexManager.indexMap.collectAsStateWithLifecycle()
    val seenMap by StoryRingIndexManager.seenMap.collectAsStateWithLifecycle()
    val uploadingOwners by StoryRingIndexManager.uploadingOwners.collectAsStateWithLifecycle()
    val blockedOwners by StoryRingIndexManager.blockedOwners.collectAsStateWithLifecycle()

    val entry = indexMap[userId]
    val lastSeenAt = seenMap[userId] ?: 0L
    val isUploading = userId.isNotBlank() && uploadingOwners.contains(userId)
    val isBlocked = userId.isNotBlank() && blockedOwners.contains(userId)

    val ringKind = remember(forceNoRing, userId, viewerId, entry, lastSeenAt, isUploading, isBlocked) {
        if (forceNoRing) {
            StoryRingKind.NONE
        } else {
            StoryRingStateEvaluator.resolveRingState(
                ownerId = userId,
                viewerId = viewerId,
                entry = entry,
                lastSeenAtMs = lastSeenAt,
                isUploading = isUploading,
                isBlocked = isBlocked
            )
        }
    }

    // Track lifecycle for shared ring clock
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> StoryRingSharedClock.setLifecycleResumed(true)
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> StoryRingSharedClock.setLifecycleResumed(false)
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val needsAnimationClock = !reducedMotion && (
        ringKind == StoryRingKind.UNSEEN ||
            ringKind == StoryRingKind.CLOSE_FRIENDS_UNSEEN ||
            ringKind == StoryRingKind.UPLOADING
        )

    DisposableEffect(needsAnimationClock) {
        if (needsAnimationClock) {
            StoryRingSharedClock.acquire()
            onDispose { StoryRingSharedClock.release() }
        } else {
            onDispose { }
        }
    }

    // Pop animation when upload finishes (1.08 -> 1.0)
    val uploadPopScale = remember { Animatable(1f) }
    var prevRingKind by remember { mutableStateOf(ringKind) }
    LaunchedEffect(ringKind, reducedMotion) {
        if (prevRingKind == StoryRingKind.UPLOADING && ringKind != StoryRingKind.UPLOADING && !reducedMotion) {
            uploadPopScale.snapTo(1.08f)
            uploadPopScale.animateTo(
                targetValue = 1.0f,
                animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium)
            )
        }
        prevRingKind = ringKind
    }

    // Seen fade over 300ms
    val seenGreyAlpha by animateFloatAsState(
        targetValue = if (ringKind == StoryRingKind.SEEN) 1f else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 300),
        label = "story_ring_seen_fade"
    )
    val unseenAlpha by animateFloatAsState(
        targetValue = if (
            ringKind == StoryRingKind.UNSEEN ||
            ringKind == StoryRingKind.CLOSE_FRIENDS_UNSEEN ||
            ringKind == StoryRingKind.UPLOADING
        ) 1f else 0f,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 300),
        label = "story_ring_unseen_fade"
    )

    val ringThickness = if (size < 30.dp) 1.5.dp else 2.dp
    val ringGap = if (size < 30.dp) 1.dp else 2.dp
    val hasAnyRing = ringKind != StoryRingKind.NONE
    val innerAvatarSize = if (hasAnyRing) {
        (size - (ringThickness + ringGap) * 2).coerceAtLeast(14.dp)
    } else {
        size
    }

    val effectiveRawUrl = remember(avatarUrl, userId) {
        val passed = avatarUrl?.trim().orEmpty()
        val raw = if (passed.isNotEmpty()) passed else StoryRingIndexManager.getCachedAvatar(userId)
        if (raw.isBlank() ||
            raw.contains("ui-avatars.com", ignoreCase = true) ||
            raw.contains("api.dicebear.com", ignoreCase = true)
        ) {
            ""
        } else {
            MediaResolver.resolveImageUrl(raw).ifBlank { raw }
        }
    }
    val effectiveName = remember(username, displayName, userId) {
        username.ifBlank { StoryRingIndexManager.getCachedUsername(userId) }
    }

    val initials = remember(displayName, effectiveName) {
        val label = displayName.trim().ifBlank { effectiveName.trim() }.removePrefix("@")
        val parts = label.split(Regex("\\s+")).filter { it.isNotBlank() }
        when {
            parts.size >= 2 -> "${parts[0].first().uppercaseChar()}${parts[1].first().uppercaseChar()}"
            label.isNotEmpty() -> label.take(2).uppercase()
            else -> "U"
        }
    }

    val avatarColors = remember(userId, effectiveName) {
        val palettes = listOf(
            listOf(Color(0xFF833AB4), Color(0xFFE1306C)),
            listOf(Color(0xFF0095F6), Color(0xFF00C6FF)),
            listOf(Color(0xFFF56040), Color(0xFFFCAF45)),
            listOf(Color(0xFF11998E), Color(0xFF38EF7D)),
            listOf(Color(0xFF6A11CB), Color(0xFF2575FC)),
            listOf(Color(0xFFFF416C), Color(0xFFFF4B2B))
        )
        palettes[abs((userId.ifBlank { effectiveName }).hashCode()) % palettes.size]
    }

    val sizePx = remember(innerAvatarSize, density) {
        with(density) { innerAvatarSize.roundToPx().coerceAtLeast(48) }
    }

    var avatarBounds by remember { mutableStateOf<Rect?>(null) }

    val hasStoryToWatch = enableStoryTap && hasAnyRing && ringKind != StoryRingKind.UPLOADING
    val clickEnabled = hasStoryToWatch || onOpenProfile != null || onAddStory != null

    val ringColors = if (ringKind == StoryRingKind.CLOSE_FRIENDS_UNSEEN) {
        CloseFriendsGradientColors
    } else {
        UnseenGradientColors
    }

    val resolvedContentDesc = contentDescription?.takeIf { it.isNotBlank() }
        ?: if (effectiveName.isNotBlank()) effectiveName else "Avatar"

    val baseModifier = modifier
        .size(size)
        .semantics {
            this.contentDescription = resolvedContentDesc
        }
        .onGloballyPositioned { coords ->
            avatarBounds = coords.boundsInWindow()
        }

    val interactiveModifier = if (clickEnabled) {
        baseModifier
            .bounceClick(pressedScale = 0.92f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                when {
                    hasStoryToWatch -> {
                        if (onOpenStory != null) {
                            onOpenStory(userId)
                        } else {
                            val b = avatarBounds
                            StoryRingIndexManager.openStoryFromAvatar(
                                context = context,
                                ownerId = userId,
                                viewerId = viewerId,
                                boundsLeftPx = b?.left ?: 0f,
                                boundsTopPx = b?.top ?: 0f,
                                boundsSizePx = b?.width ?: with(density) { size.toPx() },
                                onNoStoryFallback = { onOpenProfile?.invoke() }
                            )
                        }
                    }
                    onOpenProfile != null -> onOpenProfile()
                    onAddStory != null -> onAddStory()
                }
            }
    } else {
        baseModifier
    }

    Box(
        modifier = interactiveModifier,
        contentAlignment = Alignment.Center
    ) {
        if (hasAnyRing || seenGreyAlpha > 0.01f || unseenAlpha > 0.01f) {
            val scaleFactor = when {
                reducedMotion -> 1f
                ringKind == StoryRingKind.UPLOADING -> uploadPopScale.value
                ringKind == StoryRingKind.UNSEEN || ringKind == StoryRingKind.CLOSE_FRIENDS_UNSEEN ->
                    StoryRingSharedClock.breathScale * uploadPopScale.value
                else -> uploadPopScale.value
            }
            val rotationDeg = when {
                reducedMotion -> 0f
                ringKind == StoryRingKind.UPLOADING -> StoryRingSharedClock.uploadRotationDeg
                ringKind == StoryRingKind.UNSEEN || ringKind == StoryRingKind.CLOSE_FRIENDS_UNSEEN ->
                    StoryRingSharedClock.unseenRotationDeg
                else -> 0f
            }

            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        scaleX = scaleFactor
                        scaleY = scaleFactor
                    }
            ) {
                val strokePx = ringThickness.toPx()
                val radius = (this.size.minDimension - strokePx) / 2f
                if (unseenAlpha > 0.01f) {
                    rotate(degrees = rotationDeg) {
                        drawCircle(
                            brush = Brush.sweepGradient(ringColors),
                            radius = radius,
                            alpha = unseenAlpha,
                            style = Stroke(width = strokePx)
                        )
                        // Electric lightning spark arc orbiting the active story ring
                        if (!reducedMotion) {
                            drawArc(
                                color = Color.White.copy(alpha = 0.9f * unseenAlpha),
                                startAngle = -14f,
                                sweepAngle = 28f,
                                useCenter = false,
                                style = Stroke(
                                    width = strokePx * 1.15f,
                                    cap = androidx.compose.ui.graphics.StrokeCap.Round
                                )
                            )
                        }
                    }
                }
                if (seenGreyAlpha > 0.01f) {
                    drawCircle(
                        color = SeenRingColor.copy(alpha = SeenRingColor.alpha * seenGreyAlpha),
                        radius = radius,
                        style = Stroke(width = strokePx)
                    )
                }
            }
        }

        // Inner circular photo — NEVER rotates with the gradient ring
        Box(
            modifier = Modifier
                .size(innerAvatarSize)
                .clip(CircleShape)
                .background(Color(0xFF26262C)),
            contentAlignment = Alignment.Center
        ) {
            if (effectiveRawUrl.isBlank()) {
                InitialsAvatarFill(initials = initials, gradient = avatarColors, size = innerAvatarSize)
            } else {
                val request = remember(effectiveRawUrl, sizePx) {
                    ImageRequest.Builder(context)
                        .data(effectiveRawUrl)
                        .size(sizePx, sizePx)
                        .crossfade(200)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .allowHardware(true)
                        .build()
                }
                SubcomposeAsyncImage(
                    model = request,
                    contentDescription = resolvedContentDesc,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = { InitialsAvatarFill(initials = initials, gradient = avatarColors, size = innerAvatarSize) },
                    error = { InitialsAvatarFill(initials = initials, gradient = avatarColors, size = innerAvatarSize) }
                )
            }
        }

        if (showPlusBadgeIfNoStory && !hasAnyRing && userId.isNotBlank() && userId == viewerId) {
            val badgeSize = (size * 0.30f).coerceIn(14.dp, 24.dp)
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .offset(x = 1.dp, y = 1.dp)
                    .size(badgeSize)
                    .clip(CircleShape)
                    .background(Color(0xFF0095F6))
                    .border(1.8.dp, MaterialTheme.colorScheme.background, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Add,
                    contentDescription = "Add Story",
                    tint = Color.White,
                    modifier = Modifier.size((badgeSize * 0.68f).coerceAtLeast(10.dp))
                )
            }
        }
    }
}

@Composable
private fun InitialsAvatarFill(
    initials: String,
    gradient: List<Color>,
    size: Dp
) {
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Brush.linearGradient(gradient)),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            color = Color.White,
            fontWeight = FontWeight.Bold,
            fontSize = (size.value * 0.38f).coerceIn(8f, 28f).sp,
            maxLines = 1
        )
    }
}
