package com.example.ui

import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.VerticalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.motion.SocialMotion
import com.example.ui.motion.rememberReducedMotionEnabled
import com.example.utils.bounceClick
import coil.compose.AsyncImage
import com.example.model.GeminiService
import com.example.model.RepositoryManager
import com.example.model.VideoPost
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Crisp tactile tick helper for 60fps/120fps micro-interactions
 */
fun triggerCrispMicroHaptic(context: android.content.Context, strong: Boolean = false) {
    try {
        val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val vm = context.getSystemService(android.content.Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager
            vm?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            context.getSystemService(android.content.Context.VIBRATOR_SERVICE) as? Vibrator
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            vibrator?.vibrate(
                VibrationEffect.createPredefined(
                    if (strong) VibrationEffect.EFFECT_HEAVY_CLICK else VibrationEffect.EFFECT_TICK
                )
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            vibrator?.vibrate(VibrationEffect.createOneShot(if (strong) 24L else 12L, VibrationEffect.DEFAULT_AMPLITUDE))
        }
    } catch (_: Exception) {}
}

/**
 * 1:1 Instagram Repost Button with 360-degree GPU rotation, scale bounce (1.0 -> 1.3 -> 1.0),
 * smooth green color transition (#00E676), light haptic feedback, and vertical roll counter.
 */
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun InstagramRepostButton(
    isReposted: Boolean,
    repostCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    iconSize: Dp = 25.dp,
    inactiveTint: Color = Color.White,
    activeTint: Color = Color(0xFF00E676),
    isVerticalLayout: Boolean = false,
    formatCount: (Int) -> String = { it.toString() }
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotionEnabled()

    val scaleAnim = remember { Animatable(1f) }
    val rotationAnim = remember { Animatable(0f) }
    val tintColor = if (isReposted) activeTint else inactiveTint

    val triggerBounceAndRotate = {
        if (enabled) {
            try {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
            } catch (_: Throwable) {}
            if (!reducedMotion) {
                scope.launch {
                    launch {
                        scaleAnim.snapTo(SocialMotion.PressScale)
                        scaleAnim.animateTo(
                            targetValue = 1.24f,
                            animationSpec = SocialMotion.floatSpec(SocialMotion.DurationQuick)
                        )
                        scaleAnim.animateTo(
                            targetValue = 1.0f,
                            animationSpec = SocialMotion.springPop()
                        )
                    }
                    launch {
                        rotationAnim.snapTo(0f)
                        rotationAnim.animateTo(
                            targetValue = 180f,
                            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing)
                        )
                        rotationAnim.snapTo(0f)
                    }
                }
            }
            onClick()
        }
    }

    if (isVerticalLayout) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = modifier
                .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
                .bounceClick(enableHaptics = false)
                .clickable(
                    enabled = enabled,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { triggerBounceAndRotate() }
                .testTag("instagram_repost_button")
        ) {
            Icon(
                imageVector = InstagramIcons.RepostOutline,
                contentDescription = "Repost",
                tint = tintColor,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = scaleAnim.value
                        scaleY = scaleAnim.value
                        rotationZ = rotationAnim.value
                    }
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = if (repostCount > 0) formatCount(repostCount) else if (isReposted) "Reposted" else "Repost",
                color = if (isReposted) activeTint else inactiveTint,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .graphicsLayer { alpha = if (enabled) 1f else 0.55f }
                .bounceClick(enableHaptics = false)
                .clickable(
                    enabled = enabled,
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { triggerBounceAndRotate() }
                .testTag("instagram_repost_button")
        ) {
            Icon(
                imageVector = InstagramIcons.RepostOutline,
                contentDescription = "Repost",
                tint = tintColor,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        scaleX = scaleAnim.value
                        scaleY = scaleAnim.value
                        rotationZ = rotationAnim.value
                    }
            )
            if (repostCount > 0) {
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = formatCount(repostCount),
                    color = if (isReposted) activeTint else inactiveTint,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * Lightweight counter text for Like / Comment / Repost / Share counts (zero subcomposition overhead during scroll).
 */
@Composable
fun AnimatedCounterText(
    count: Int,
    formatCount: (Int) -> String = { it.toString() },
    color: Color = Color.White,
    fontSize: androidx.compose.ui.unit.TextUnit = 13.sp,
    fontWeight: FontWeight = FontWeight.SemiBold,
    style: androidx.compose.ui.text.TextStyle? = null
) {
    val label = formatCount(count)
    if (style != null) {
        Text(
            text = label,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            style = style,
            maxLines = 1
        )
    } else {
        Text(
            text = label,
            color = color,
            fontSize = fontSize,
            fontWeight = fontWeight,
            maxLines = 1
        )
    }
}

/**
 * 1:1 Instagram Paper-Plane Share Button with upward-right glide impulse & spring bounce
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun InstagramShareButton(
    shareCount: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 23.dp,
    tint: Color = Color.White,
    isVerticalLayout: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    formatCount: (Int) -> String = { it.toString() }
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotionEnabled()
    val offsetX = remember { Animatable(0f) }
    val offsetY = remember { Animatable(0f) }
    val scale = remember { Animatable(1f) }

    val handleTap = {
        triggerCrispMicroHaptic(context)
        if (!reducedMotion) {
            scope.launch {
                launch {
                    offsetX.animateTo(5f, SocialMotion.floatSpec(SocialMotion.DurationQuick))
                    offsetX.animateTo(0f, SocialMotion.springSnappy())
                }
                launch {
                    offsetY.animateTo(-5f, SocialMotion.floatSpec(SocialMotion.DurationQuick))
                    offsetY.animateTo(0f, SocialMotion.springSnappy())
                }
                launch {
                    scale.snapTo(SocialMotion.PressScale)
                    scale.animateTo(1.12f, SocialMotion.floatSpec(SocialMotion.DurationQuick))
                    scale.animateTo(1f, SocialMotion.springSnappy())
                }
            }
        }
        onClick()
    }

    val handleLongPress: (() -> Unit)? = onLongClick?.let { cb ->
        {
            if (com.example.utils.AccessibilityPreferences.hapticFeedbackEnabled.value) {
                triggerCrispMicroHaptic(context)
            }
            cb()
        }
    }

    if (isVerticalLayout) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = modifier
                .bounceClick(enableHaptics = false)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { handleTap() },
                    onLongClick = handleLongPress
                )
        ) {
            Icon(
                imageVector = InstagramIcons.ShareOutline,
                contentDescription = "Share",
                tint = tint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        translationX = offsetX.value
                        translationY = offsetY.value
                        scaleX = scale.value
                        scaleY = scale.value
                    }
            )
            if (shareCount > 0) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = formatCount(shareCount),
                    color = tint,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    } else {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = modifier
                .bounceClick(enableHaptics = false)
                .combinedClickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null,
                    onClick = { handleTap() },
                    onLongClick = handleLongPress
                )
        ) {
            Icon(
                imageVector = InstagramIcons.ShareOutline,
                contentDescription = "Share",
                tint = tint,
                modifier = Modifier
                    .size(iconSize)
                    .graphicsLayer {
                        translationX = offsetX.value
                        translationY = offsetY.value
                        scaleX = scale.value
                        scaleY = scale.value
                    }
            )
            if (shareCount > 0) {
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = formatCount(shareCount),
                    color = tint,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
        }
    }
}

/**
 * 1:1 Instagram Bookmark Button with zero-ripple bounceClick and screenshot-exact ribbon vector.
 */
@Composable
fun InstagramBookmarkButton(
    isBookmarked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 25.dp,
    activeTint: Color = Color(0xFFFFD54F),
    inactiveTint: Color = Color.White
) {
    val haptic = LocalHapticFeedback.current
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotionEnabled()
    val scale = remember { Animatable(1f) }
    val iconTint = if (isBookmarked) activeTint else inactiveTint

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .size(36.dp)
            .bounceClick(enableHaptics = false)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                try { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } catch (_: Throwable) {}
                if (!reducedMotion) {
                    scope.launch {
                        scale.snapTo(SocialMotion.PressScale)
                        scale.animateTo(1.18f, SocialMotion.floatSpec(SocialMotion.DurationQuick))
                        scale.animateTo(1f, SocialMotion.springPop())
                    }
                }
                onClick()
            }
    ) {
        Icon(
            imageVector = if (isBookmarked) InstagramIcons.BookmarkFilled else InstagramIcons.BookmarkOutline,
            contentDescription = "Bookmark",
            tint = iconTint,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                }
        )
    }
}

/**
 * 1:1 Instagram Floating "Reposted to your profile / Undo / Tap to add a thought..." Overlay Toast.
 * Must be placed inside an overlay Box (never in a Column flow) so surrounding UI never shifts.
 * Animates strictly transform (slide up 24dp -> 0) and opacity (fade 0 -> 1) over 250ms cubic-bezier(0.2,0,0,1).
 */
@Composable
fun RepostFloatingPill(
    visible: Boolean,
    userAvatarUrl: String,
    onAddThoughtClick: () -> Unit,
    onUndoClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val slideDistancePx = with(LocalDensity.current) { 24.dp.toPx() }
    val alphaAnim = remember { Animatable(0f) }
    val translationYAnim = remember { Animatable(slideDistancePx) }
    var keepComposed by remember { mutableStateOf(visible) }

    LaunchedEffect(visible, reducedMotion) {
        if (visible) {
            keepComposed = true
            if (reducedMotion) {
                translationYAnim.snapTo(0f)
                alphaAnim.snapTo(1f)
            } else {
                translationYAnim.snapTo(slideDistancePx)
                alphaAnim.snapTo(0f)
                launch {
                    translationYAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = SocialMotion.floatSpec(SocialMotion.DurationToast)
                    )
                }
                launch {
                    alphaAnim.animateTo(
                        targetValue = 1f,
                        animationSpec = SocialMotion.floatSpec(SocialMotion.DurationToast)
                    )
                }
            }
        } else if (keepComposed) {
            if (reducedMotion) {
                alphaAnim.snapTo(0f)
                translationYAnim.snapTo(slideDistancePx)
            } else {
                val slideJob = launch {
                    translationYAnim.animateTo(
                        targetValue = slideDistancePx,
                        animationSpec = SocialMotion.floatSpec(SocialMotion.DurationToast)
                    )
                }
                val fadeJob = launch {
                    alphaAnim.animateTo(
                        targetValue = 0f,
                        animationSpec = SocialMotion.floatSpec(SocialMotion.DurationToast)
                    )
                }
                slideJob.join()
                fadeJob.join()
            }
            keepComposed = false
        }
    }

    if (!keepComposed) return

    Box(
        modifier = modifier
            .graphicsLayer {
                translationY = translationYAnim.value
                alpha = alphaAnim.value
            }
            .testTag("repost_floating_toast")
    ) {
        Surface(
            shape = RoundedCornerShape(30.dp),
            color = Color(0xFF18181B).copy(alpha = 0.96f),
            tonalElevation = 8.dp,
            shadowElevation = 10.dp,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 4.dp)
                .border(1.dp, Color(0xFF00E676).copy(alpha = 0.5f), RoundedCornerShape(30.dp))
                .clickable(enabled = visible) { onAddThoughtClick() }
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    val userIdForAvatar = RepositoryManager.getCurrentUserId()
                    com.example.ui.components.StoryAvatar(
                        userId = userIdForAvatar,
                        size = 28.dp,
                        avatarUrl = userAvatarUrl,
                        username = RepositoryManager.currentUsername,
                        enableStoryTap = false
                    )
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .background(Color(0xFF7C3AED), CircleShape)
                            .border(1.dp, Color.Black, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            Icons.Default.Repeat,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(9.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f, fill = false)) {
                    val prompts = remember {
                        listOf("Drop an emoji…", "Add a thought…", "Tag a friend…")
                    }
                    var promptIdx by remember(visible) { mutableIntStateOf(0) }
                    LaunchedEffect(visible) {
                        if (visible) {
                            while (true) {
                                delay(1800L)
                                promptIdx = (promptIdx + 1) % prompts.size
                            }
                        }
                    }
                    Text(
                        text = "Reposted",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = prompts[promptIdx],
                        color = Color(0xFFA78BFA),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Spacer(modifier = Modifier.width(14.dp))
                TextButton(
                    onClick = { if (visible) onUndoClick() },
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                    modifier = Modifier
                        .height(32.dp)
                        .bounceClick(enableHaptics = false)
                        .testTag("repost_undo_button")
                ) {
                    Text(
                        text = "Undo",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/**
 * Floating Repost Avatar with purple badge, white thought bubble, continuous gentle float animation,
 * interactive drag & drop with elastic spring snap-back, and up to 6 overlapping reposter profile bubbles.
 */
@Composable
fun RepostBubbleAvatarBadge(
    visible: Boolean,
    userId: String,
    userAvatarUrl: String,
    username: String,
    thoughtNote: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    postId: String = "",
    extraReposterUserIds: List<String> = emptyList()
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val scope = rememberCoroutineScope()
    val dragOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
    var fetchedPeerIds by remember(postId) { mutableStateOf<List<String>>(emptyList()) }

    LaunchedEffect(visible, postId) {
        if (visible && postId.isNotBlank() && extraReposterUserIds.isEmpty()) {
            try {
                val doc = com.example.model.RepositoryManager.firestore
                    .collection("posts")
                    .document(postId)
                    .get()
                    .await()
                val raw = doc.get("repostedByUserIds") as? List<*>
                fetchedPeerIds = raw?.filterIsInstance<String>().orEmpty()
            } catch (_: Throwable) {
                // Keep primary reposter bubble
            }
        }
    }

    val floatOffsetY = if (!reducedMotion) {
        val inf = rememberInfiniteTransition(label = "repost_bubble_float")
        val anim by inf.animateFloat(
            initialValue = 0f,
            targetValue = -5f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "repost_float_y"
        )
        anim
    } else 0f

    val combinedPeers = remember(extraReposterUserIds, fetchedPeerIds, userId) {
        (extraReposterUserIds.ifEmpty { fetchedPeerIds })
            .filter { it.isNotBlank() && it != userId }
            .distinct()
            .take(5) // max 6 total bubbles including primary avatar
    }
    val extraPeerIds = combinedPeers

    AnimatedVisibility(
        visible = visible,
        enter = if (reducedMotion) fadeIn(tween(120)) else scaleIn(
            initialScale = 0.6f,
            animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium)
        ) + fadeIn(tween(180)),
        exit = scaleOut(targetScale = 0.7f, animationSpec = tween(150)) + fadeOut(tween(150)),
        modifier = modifier
    ) {
        Column(
            horizontalAlignment = Alignment.Start,
            modifier = Modifier
                .graphicsLayer {
                    translationX = dragOffset.value.x
                    translationY = dragOffset.value.y + floatOffsetY
                }
                .pointerInput(Unit) {
                    detectDragGestures(
                        onDragEnd = {
                            scope.launch {
                                dragOffset.animateTo(
                                    targetValue = Offset.Zero,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        },
                        onDragCancel = {
                            scope.launch {
                                dragOffset.animateTo(
                                    targetValue = Offset.Zero,
                                    animationSpec = spring(
                                        dampingRatio = Spring.DampingRatioMediumBouncy,
                                        stiffness = Spring.StiffnessMediumLow
                                    )
                                )
                            }
                        },
                        onDrag = { change, dragAmount ->
                            change.consume()
                            scope.launch {
                                val next = Offset(
                                    x = (dragOffset.value.x + dragAmount.x).coerceIn(-180f, 180f),
                                    y = (dragOffset.value.y + dragAmount.y).coerceIn(-220f, 120f)
                                )
                                dragOffset.snapTo(next)
                            }
                        }
                    )
                }
                .bounceClick(pressedScale = 0.92f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onClick() }
                .testTag("repost_bubble_avatar_badge")
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color.White,
                shadowElevation = 6.dp
            ) {
                if (thoughtNote.isBlank()) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Add,
                            contentDescription = "Add thought or emoji",
                            tint = Color(0xFF111111),
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Note",
                            color = Color(0xFF111111),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                } else {
                    Text(
                        text = thoughtNote,
                        color = Color(0xFF111111),
                        fontSize = 13.5.sp,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier
                            .widthIn(max = 130.dp)
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            Box(
                modifier = Modifier
                    .padding(start = 16.dp)
                    .offset(y = (-2).dp)
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy((-10).dp)
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    com.example.ui.components.StoryAvatar(
                        userId = userId,
                        size = 42.dp,
                        avatarUrl = userAvatarUrl,
                        username = username,
                        enableStoryTap = false
                    )
                    Box(
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .background(Color(0xFF7C3AED))
                            .border(1.5.dp, Color.White, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Repeat,
                            contentDescription = "Reposted",
                            tint = Color.White,
                            modifier = Modifier.size(11.dp)
                        )
                    }
                }
                extraPeerIds.forEach { peerId ->
                    Box(
                        modifier = Modifier
                            .clip(CircleShape)
                            .border(1.5.dp, Color.White, CircleShape)
                    ) {
                        com.example.ui.components.StoryAvatar(
                            userId = peerId,
                            size = 32.dp,
                            avatarUrl = "",
                            username = "",
                            enableStoryTap = false
                        )
                    }
                }
            }
        }
    }
}

/**
 * Screenshot 11: Instagram In-Reel Repost Thought Overlay with bubble editor, quick emoji strip,
 * "You reposted this reel. Delete", and sticky "Save" pill button.
 */
@Composable
fun RepostNoteOverlay(
    userId: String,
    userAvatarUrl: String,
    username: String,
    initialNote: String,
    onDismiss: () -> Unit,
    onSaveNote: (String) -> Unit,
    onDeleteRepost: () -> Unit,
    onEmojiPicked: ((String) -> Unit)? = null
) {
    val scope = rememberCoroutineScope()
    val reducedMotion = rememberReducedMotionEnabled()
    var noteText by remember(initialNote) { mutableStateOf(initialNote) }
    val quickEmojis = remember { com.example.model.RepostFlowHelper.QUICK_REPOST_EMOJIS }
    val rawNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val safeBottomInset = if (rawNavBottom > 0.dp) rawNavBottom else 20.dp

    HideBottomNavWhileActive(key = "repost_thought_overlay", active = true)
    BackHandler { onDismiss() }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black.copy(alpha = 0.62f))
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onDismiss() }
            .padding(bottom = safeBottomInset)
            .imePadding()
    ) {
        // Center Bubble + Avatar + Delete action (Screenshot 11)
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .fillMaxWidth()
                .padding(horizontal = 32.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {},
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color.White,
                shadowElevation = 10.dp,
                modifier = Modifier
                    .widthIn(min = 160.dp, max = 260.dp)
                    .heightIn(min = 48.dp)
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 12.dp)
                ) {
                    if (noteText.isEmpty()) {
                        Text(
                            text = "Add a thought...",
                            color = Color(0xFF6B6F76),
                            fontSize = 16.sp,
                            textAlign = TextAlign.Center
                        )
                    }
                    BasicTextField(
                        value = noteText,
                        onValueChange = { if (it.length <= 60) noteText = it },
                        textStyle = TextStyle(
                            color = Color(0xFF111111),
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            textAlign = TextAlign.Center
                        ),
                        cursorBrush = SolidColor(Color(0xFF111111)),
                        maxLines = 2
                    )
                }
            }
            Box(
                modifier = Modifier
                    .offset(y = (-3).dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(Color.White)
            )
            Spacer(modifier = Modifier.height(2.dp))

            Box(contentAlignment = Alignment.BottomEnd) {
                com.example.ui.components.StoryAvatar(
                    userId = userId,
                    size = 84.dp,
                    avatarUrl = userAvatarUrl,
                    username = username,
                    enableStoryTap = false
                )
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(Color(0xFF7C3AED))
                        .border(2.dp, Color.White, CircleShape),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Repeat,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "You reposted this reel. ",
                    color = Color.White.copy(alpha = 0.78f),
                    fontSize = 13.5.sp
                )
                Text(
                    text = "Delete",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.5.sp,
                    modifier = Modifier
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onDeleteRepost() }
                        .padding(horizontal = 4.dp, vertical = 2.dp)
                        .testTag("repost_delete_button")
                )
            }
        }

        // Bottom Emoji Quick Bar + Full-Width White Save Pill (Screenshot 11)
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {},
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                for (emoji in quickEmojis) {
                    val popScale = remember(emoji) { Animatable(1f) }
                    Text(
                        text = emoji,
                        fontSize = 28.sp,
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = popScale.value
                                scaleY = popScale.value
                            }
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                if (!reducedMotion) {
                                    scope.launch {
                                        popScale.snapTo(1f)
                                        popScale.animateTo(1.28f, tween(90))
                                        popScale.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium))
                                    }
                                }
                                if (noteText.isBlank() || quickEmojis.contains(noteText.trim())) {
                                    noteText = emoji
                                } else if (noteText.length + emoji.length <= 60) {
                                    noteText += emoji
                                }
                                onEmojiPicked?.invoke(noteText.trim())
                            }
                    )
                }
            }

            Button(
                onClick = { onSaveNote(noteText.trim()) },
                shape = RoundedCornerShape(24.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color.White,
                    contentColor = Color(0xFF111111)
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .bounceClick(pressedScale = 0.96f)
                    .testTag("repost_save_note_button")
            ) {
                Text("Save", fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
        }
    }
}

/**
 * 1-Tap Regional Caption Translator (Hindi / Hinglish / Regional Language)
 */
@Composable
fun CaptionWithRegionalTranslator(
    username: String,
    caption: String,
    modifier: Modifier = Modifier,
    textColor: Color = Color.White,
    maxLines: Int = 2,
    onHashtagClick: (String) -> Unit = {}
) {
    if (caption.isBlank()) return
    val scope = rememberCoroutineScope()
    var isExpanded by remember { mutableStateOf(false) }
    var isTranslating by remember { mutableStateOf(false) }
    var translatedText by remember(caption) { mutableStateOf<String?>(null) }
    var showTranslated by remember(caption) { mutableStateOf(false) }

    Column(modifier = modifier) {
        val displayCaption = if (showTranslated && !translatedText.isNullOrBlank()) translatedText!! else caption
        Text(
            text = buildAnnotatedString {
                if (username.isNotBlank()) {
                    withStyle(SpanStyle(fontWeight = FontWeight.Bold, color = textColor)) {
                        append("$username ")
                    }
                }
                val words = displayCaption.split(" ")
                words.forEachIndexed { idx, word ->
                    if (word.startsWith("#") || word.startsWith("@")) {
                        withStyle(SpanStyle(color = Color(0xFF38BDF8), fontWeight = FontWeight.SemiBold)) {
                            append(word)
                        }
                    } else {
                        withStyle(SpanStyle(color = textColor.copy(alpha = 0.92f))) {
                            append(word)
                        }
                    }
                    if (idx < words.lastIndex) append(" ")
                }
            },
            fontSize = 13.5.sp,
            lineHeight = 18.sp,
            maxLines = if (isExpanded) 12 else maxLines,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.clickable { isExpanded = !isExpanded }
        )

        Spacer(modifier = Modifier.height(3.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .clip(RoundedCornerShape(6.dp))
                    .clickable {
                        if (showTranslated) {
                            showTranslated = false
                        } else if (translatedText != null) {
                            showTranslated = true
                        } else if (!isTranslating) {
                            isTranslating = true
                            scope.launch {
                                translatedText = GeminiService.translateText(caption, "Hindi")
                                isTranslating = false
                                showTranslated = true
                            }
                        }
                    }
                    .padding(vertical = 2.dp)
            ) {
                Icon(
                    Icons.Default.Translate,
                    contentDescription = "Translate",
                    tint = Color(0xFF38BDF8),
                    modifier = Modifier.size(13.dp)
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = when {
                        isTranslating -> "Translating to Hindi..."
                        showTranslated -> "See Original (मूल देखें)"
                        else -> "See Hindi Translation (अ/A)"
                    },
                    color = Color(0xFF38BDF8),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
    }
}

/**
 * Celebratory Golden Super-Tip Confetti Overlay
 */
@Composable
fun SuperTipConfettiOverlay(
    visible: Boolean,
    amountInr: Int,
    creatorName: String,
    onFinished: () -> Unit
) {
    if (!visible) return
    val progress = remember { Animatable(0f) }
    LaunchedEffect(visible) {
        progress.snapTo(0f)
        progress.animateTo(1f, tween(2400, easing = FastOutSlowInEasing))
        onFinished()
    }

    val particles = remember {
        List(45) {
            Triple(
                Random.nextFloat(), // x fraction
                Random.nextFloat() * 0.4f, // start y delay
                listOf(Color(0xFFFFD700), Color(0xFFFFA000), Color(0xFF00E676), Color(0xFFE040FB), Color(0xFF00B0FF)).random()
            )
        }
    }

    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            particles.forEachIndexed { index, (xFrac, delayFrac, color) ->
                val localP = ((progress.value - delayFrac) / (1f - delayFrac)).coerceIn(0f, 1f)
                if (localP > 0f && localP < 1f) {
                    val x = size.width * xFrac + sin(localP * 10f + index) * 28f
                    val y = size.height * localP
                    drawRect(
                        color = color.copy(alpha = (1f - localP).coerceIn(0f, 1f)),
                        topLeft = Offset(x, y),
                        size = Size(16f, 10f)
                    )
                }
            }
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF1E1B18).copy(alpha = 0.95f),
            modifier = Modifier
                .border(2.dp, Brush.linearGradient(listOf(Color(0xFFFFD700), Color(0xFFFF8F00))), RoundedCornerShape(24.dp))
                .padding(horizontal = 24.dp, vertical = 18.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.padding(16.dp)
            ) {
                Text("👑✨", fontSize = 36.sp)
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "₹$amountInr Super Tip Sent!",
                    color = Color(0xFFFFD700),
                    fontSize = 20.sp,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Supporting @$creatorName • Verified in Creator Wallet",
                    color = Color.White.copy(alpha = 0.85f),
                    fontSize = 12.sp
                )
            }
        }
    }
}

/**
 * Instant Creator Super-Tip Bottom Sheet (UPI / Pocket Wallet Hook)
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatorSuperTipSheet(
    creatorId: String,
    creatorName: String,
    creatorAvatar: String,
    postId: String = "",
    onDismiss: () -> Unit,
    onTipSuccess: (Int) -> Unit
) {
    if (com.example.ui.PublicAccess.transactionsPaused) {
        com.example.ui.PausedTransactions(onDismiss)
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUid = remember { RepositoryManager.getCurrentUserId() }
    val presets = listOf(10, 20, 50, 100, 250, 500) // Credit Coins
    var selectedAmount by remember { mutableStateOf(20) }
    var isCustomAmount by remember { mutableStateOf(false) }
    var customAmountInput by remember { mutableStateOf("") }
    var tipMessage by remember { mutableStateOf("Keep making awesome content! 🔥🇮🇳") }
    var showPurchaseCreditsGateway by remember { mutableStateOf(false) }
    var selectedPackRupees by remember { mutableIntStateOf(50) }
    var isSendingCoinTip by remember { mutableStateOf(false) }
    var tipStatusError by remember { mutableStateOf<String?>(null) }

    var liveUserCoins by remember(currentUid) { mutableLongStateOf(0L) }
    var liveWalletCoins by remember(currentUid) { mutableLongStateOf(0L) }
    var senderUsername by remember(currentUid) { mutableStateOf("fan") }

    DisposableEffect(currentUid) {
        if (currentUid.isBlank()) {
            onDispose {}
        } else {
            val db = FirebaseFirestore.getInstance()
            val uReg = db.collection("users").document(currentUid).addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    liveUserCoins = (snap.get("coins") as? Number)?.toLong()
                        ?: (snap.get("coinBalance") as? Number)?.toLong()
                        ?: 0L
                    senderUsername = snap.getString("username")?.ifBlank { null } ?: senderUsername
                }
            }
            val wReg = db.collection("wallets").document(currentUid).addSnapshotListener { snap, _ ->
                if (snap != null && snap.exists()) {
                    liveWalletCoins = (snap.get("coinsBalance") as? Number)?.toLong() ?: 0L
                }
            }
            onDispose {
                uReg.remove()
                wReg.remove()
            }
        }
    }

    val availableCoins = maxOf(liveUserCoins, liveWalletCoins)
    val effectiveCoins = remember(selectedAmount, isCustomAmount, customAmountInput) {
        if (isCustomAmount) {
            customAmountInput.toIntOrNull()?.coerceAtLeast(10) ?: 10
        } else {
            selectedAmount
        }
    }
    val hasEnoughCoins = availableCoins >= effectiveCoins.toLong()
    val coinShortfall = (effectiveCoins.toLong() - availableCoins).coerceAtLeast(0L)

    if (showPurchaseCreditsGateway) {
        com.example.ui.components.RealUpiPaymentBottomSheet(
            title = "Purchase ${selectedPackRupees * 10} Credit Coins",
            subtitle = "Add Credits to Tip @$creatorName (₹$selectedPackRupees)",
            amountRupees = selectedPackRupees.toDouble(),
            productType = com.example.model.PaymentProductType.WALLET_DEPOSIT,
            productId = "COINS_PACK_${selectedPackRupees * 10}",
            creatorId = currentUid,
            contentId = "",
            onDismiss = { showPurchaseCreditsGateway = false },
            onPaymentVerified = { _ ->
                showPurchaseCreditsGateway = false
                Toast.makeText(context, "Credit Coins added! You can send your tip now.", Toast.LENGTH_SHORT).show()
            },
            onUtrSubmitted = { _, _ ->
                showPurchaseCreditsGateway = false
            }
        )
        return
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF121214),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                AsyncImage(
                    model = creatorAvatar.ifEmpty { "https://api.dicebear.com/7.x/avataaars/svg?seed=$creatorName" },
                    contentDescription = creatorName,
                    modifier = Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .border(2.dp, Color(0xFFFFD700), CircleShape),
                    contentScale = ContentScale.Crop
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "Tip @$creatorName",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("🪙", fontSize = 16.sp)
                    }
                    Text(
                        text = "Send Tip using Credit Coins",
                        color = Color(0xFFFFD700),
                        fontSize = 12.sp
                    )
                }
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = if (hasEnoughCoins) Color(0xFFFFD700).copy(alpha = 0.16f) else Color(0xFFEE1D52).copy(alpha = 0.2f),
                    border = BorderStroke(1.dp, if (hasEnoughCoins) Color(0xFFFFD700) else Color(0xFFEE1D52))
                ) {
                    Text(
                        text = "🪙 $availableCoins Credits",
                        color = if (hasEnoughCoins) Color(0xFFFFD700) else Color(0xFFFF80AB),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Preset Credit Coins grid
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                presets.chunked(3).forEach { rowItems ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        rowItems.forEach { amt ->
                            val isSelected = !isCustomAmount && selectedAmount == amt
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = if (isSelected) Color(0xFFFFD700).copy(alpha = 0.2f) else Color.White.copy(alpha = 0.06f),
                                modifier = Modifier
                                    .weight(1f)
                                    .border(
                                        width = if (isSelected) 2.dp else 1.dp,
                                        color = if (isSelected) Color(0xFFFFD700) else Color.White.copy(alpha = 0.12f),
                                        shape = RoundedCornerShape(14.dp)
                                    )
                                    .clickable {
                                        triggerCrispMicroHaptic(context)
                                        isCustomAmount = false
                                        selectedAmount = amt
                                        tipStatusError = null
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(vertical = 11.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "🪙 $amt",
                                        color = if (isSelected) Color(0xFFFFD700) else Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 16.sp
                                    )
                                    Text(
                                        text = when (amt) {
                                            10 -> "Chai ☕"
                                            20 -> "Boost ⚡"
                                            50 -> "Super 🔥"
                                            100 -> "Golden 🌟"
                                            250 -> "VIP 👑"
                                            else -> "Legend 💎"
                                        },
                                        color = Color.White.copy(alpha = 0.72f),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Custom Credits Option
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                FilterChip(
                    selected = isCustomAmount,
                    onClick = {
                        triggerCrispMicroHaptic(context)
                        isCustomAmount = !isCustomAmount
                        if (isCustomAmount && customAmountInput.isBlank()) {
                            customAmountInput = "150"
                        }
                    },
                    label = {
                        Text(
                            text = if (isCustomAmount) "Custom Credits" else "+ Custom Coins",
                            fontWeight = FontWeight.Bold
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = Color(0xFFFFD700).copy(alpha = 0.22f),
                        selectedLabelColor = Color(0xFFFFD700)
                    )
                )

                if (isCustomAmount) {
                    OutlinedTextField(
                        value = customAmountInput,
                        onValueChange = { input ->
                            customAmountInput = input.filter { it.isDigit() }.take(5)
                        },
                        label = { Text("Coins (Min 10)", color = Color.Gray, fontSize = 11.sp) },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White,
                            focusedBorderColor = Color(0xFFFFD700),
                            unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                        ),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedTextField(
                value = tipMessage,
                onValueChange = { tipMessage = it },
                label = { Text("Add a highlighted supporter note", color = Color.Gray) },
                singleLine = true,
                colors = OutlinedTextFieldDefaults.colors(
                    focusedTextColor = Color.White,
                    unfocusedTextColor = Color.White,
                    focusedBorderColor = Color(0xFFFFD700),
                    unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                ),
                modifier = Modifier.fillMaxWidth()
            )

            if (tipStatusError != null) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(tipStatusError!!, color = Color(0xFFFF5252), fontSize = 12.sp)
            }

            if (!hasEnoughCoins) {
                Spacer(modifier = Modifier.height(12.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF2B1C0B),
                    border = BorderStroke(1.dp, Color(0xFFFFB300).copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Insufficient Credit Coins • Need $coinShortfall more Credits",
                            color = Color(0xFFFFD54F),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp
                        )
                        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            listOf(10, 50, 100, 250).forEach { rupeePack ->
                                val activePack = selectedPackRupees == rupeePack
                                Surface(
                                    onClick = { selectedPackRupees = rupeePack },
                                    shape = RoundedCornerShape(10.dp),
                                    color = if (activePack) Color(0xFF00E676).copy(alpha = 0.22f) else Color.White.copy(alpha = 0.08f),
                                    border = BorderStroke(1.dp, if (activePack) Color(0xFF00E676) else Color.White.copy(alpha = 0.16f)),
                                    modifier = Modifier.weight(1f)
                                ) {
                                    Column(modifier = Modifier.padding(vertical = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text("${rupeePack * 10} 🪙", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                        Text("₹$rupeePack", color = Color(0xFF00E676), fontSize = 10.sp, fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            if (hasEnoughCoins) {
                Button(
                    onClick = {
                        if (isSendingCoinTip || currentUid.isBlank()) return@Button
                        triggerCrispMicroHaptic(context, strong = true)
                        isSendingCoinTip = true
                        tipStatusError = null
                        val tipTxnId = com.example.repository.ServerWalletClient.newTransactionId("TIP_${postId.take(8)}")
                        scope.launch(kotlinx.coroutines.Dispatchers.IO) {
                            val res = com.example.repository.ServerWalletClient.sendGiftOrTip(
                                creatorId = creatorId,
                                coins = effectiveCoins,
                                giftId = "super_tip_${effectiveCoins}",
                                giftName = if (tipMessage.isNotBlank()) "Super Tip: ${tipMessage.take(32)}" else "Super Tip",
                                emoji = "💎",
                                contentId = postId,
                                contentType = "TIP_COINS",
                                transactionId = tipTxnId
                            )
                            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Main) {
                                isSendingCoinTip = false
                                res.onSuccess {
                                    onTipSuccess(effectiveCoins)
                                }.onFailure { err ->
                                    tipStatusError = err.localizedMessage ?: "Failed to send Credit Coins tip"
                                }
                            }
                        }
                    },
                    enabled = !isSendingCoinTip,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD700), contentColor = Color.Black),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    if (isSendingCoinTip) {
                        CircularProgressIndicator(color = Color.Black, strokeWidth = 2.dp, modifier = Modifier.size(20.dp))
                    } else {
                        Icon(Icons.Default.MonetizationOn, contentDescription = null)
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "Send $effectiveCoins Credit Coins Tip",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                }
            } else {
                Button(
                    onClick = {
                        triggerCrispMicroHaptic(context, strong = true)
                        showPurchaseCreditsGateway = true
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676), contentColor = Color.Black),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                ) {
                    Icon(Icons.Default.AddShoppingCart, contentDescription = null)
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = "Purchase Credits (${selectedPackRupees * 10} Coins • ₹$selectedPackRupees)",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.5.sp
                    )
                }
            }
        }
    }
}

/**
 * 1-Tap "Join Challenge" Leaderboard & Camera Launch Sheet on Reels
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChallengeHubBottomSheet(
    challengeTag: String,
    soundName: String,
    post: VideoPost,
    allPosts: List<VideoPost>,
    onDismiss: () -> Unit,
    onJoinChallengeNow: (String, String) -> Unit
) {
    val cleanTag = challengeTag.removePrefix("#").ifBlank { "DesiSwagChallenge" }
    val matchingEntries = remember(allPosts, cleanTag) {
        allPosts.filter {
            it.caption.contains(cleanTag, ignoreCase = true) ||
                it.hashtags.any { tag -> tag.contains(cleanTag, ignoreCase = true) }
        }.ifEmpty { allPosts.take(5) }
            .sortedByDescending { it.likes + it.views }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101216),
        contentColor = Color.White
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 18.dp)
                .padding(bottom = 26.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .background(
                            Brush.linearGradient(listOf(Color(0xFFFF512F), Color(0xFFDD2476))),
                            RoundedCornerShape(14.dp)
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.EmojiEvents, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "#$cleanTag",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 19.sp
                    )
                    Text(
                        text = "🎵 Audio: ${soundName.ifBlank { "Original Challenge Audio" }} • 15s Timer",
                        color = Color(0xFF38BDF8),
                        fontSize = 12.sp
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text(
                text = "🏆 Top Challenge Leaderboard",
                color = Color(0xFFFFD700),
                fontWeight = FontWeight.Bold,
                fontSize = 14.sp
            )
            Spacer(modifier = Modifier.height(8.dp))

            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 260.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                itemsIndexed(matchingEntries.take(6)) { index, item ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(Color.White.copy(alpha = 0.06f))
                            .padding(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = when (index) {
                                0 -> "🥇"
                                1 -> "🥈"
                                2 -> "🥉"
                                else -> "#${index + 1}"
                            },
                            color = Color(0xFFFFD700),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            modifier = Modifier.width(32.dp)
                        )
                        AsyncImage(
                            model = item.userAvatar.ifEmpty { "https://api.dicebear.com/7.x/avataaars/svg?seed=${item.username}" },
                            contentDescription = item.username,
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape),
                            contentScale = ContentScale.Crop
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(text = "@${item.username}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            Text(
                                text = "${item.likes} likes • ${item.views} views",
                                color = Color.Gray,
                                fontSize = 11.sp
                            )
                        }
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = Color(0xFF00E676).copy(alpha = 0.16f)
                        ) {
                            Text(
                                text = "+${(item.likes * 10 + 150)} XP",
                                color = Color(0xFF00E676),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Button(
                onClick = { onJoinChallengeNow("#$cleanTag", soundName.ifBlank { post.musicTrack }) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFE1306C), contentColor = Color.White),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Default.Videocam, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = "Join Challenge (Auto-Load Audio + #Tag)",
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

/**
 * Co-Watch Party (Synchronized Reels Player for DM Chats & Calls)
 */
@Composable
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
fun CoWatchPartyOverlay(
    roomId: String,
    partnerName: String,
    partnerAvatar: String,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var allReels by remember {
        mutableStateOf(
            RepositoryManager.postRepository.cachedPosts.filter { it.isVideo || it.videoUrl.isNotEmpty() }
                .ifEmpty { RepositoryManager.postRepository.cachedPosts }
        )
    }

    LaunchedEffect(Unit) {
        if (allReels.isEmpty()) {
            try {
                val snap = FirebaseFirestore.getInstance().collection("posts")
                    .limit(25)
                    .get()
                    .await()
                val fetched = snap.documents.mapNotNull { doc ->
                    val url = doc.getString("postUrl") ?: doc.getString("videoUrl") ?: ""
                    if (url.isBlank()) return@mapNotNull null
                    VideoPost(
                        id = doc.id,
                        userId = doc.getString("userId") ?: "",
                        username = doc.getString("username") ?: "Creator",
                        userAvatar = doc.getString("userAvatarUrl") ?: "",
                        videoUrl = url,
                        thumbnailUrl = doc.getString("thumbnailUrl") ?: url,
                        caption = doc.getString("caption") ?: "",
                        musicTrack = doc.getString("musicTrack") ?: "Original Audio",
                        likes = (doc.getLong("likesCount") ?: 0L).toInt(),
                        views = (doc.getLong("viewsCount") ?: 100L).toInt(),
                        isVideo = !com.example.utils.MediaResolver.isImage(url)
                    )
                }
                if (fetched.isNotEmpty()) {
                    RepositoryManager.postRepository.cachedPosts = fetched
                    allReels = fetched
                }
            } catch (_: Exception) {}
        }
    }

    val pagerState = rememberPagerState(pageCount = { allReels.size.coerceAtLeast(1) })
    var latestReaction by remember { mutableStateOf<String?>(null) }
    var isSyncingRemote by remember { mutableStateOf(false) }

    // Real-time Firestore listener for synchronized Reel index + emoji bursts
    DisposableEffect(roomId) {
        val db = FirebaseFirestore.getInstance()
        val docRef = db.collection("cowatch_rooms").document(roomId.ifBlank { "default_room" })
        val reg = docRef.addSnapshotListener { snap, _ ->
            if (snap != null && snap.exists()) {
                val remotePage = (snap.getLong("currentPage") ?: 0L).toInt()
                val remoteEmoji = snap.getString("lastEmoji")
                if (remotePage in 0 until allReels.size && remotePage != pagerState.currentPage) {
                    isSyncingRemote = true
                    scope.launch {
                        pagerState.animateScrollToPage(remotePage)
                        delay(200)
                        isSyncingRemote = false
                    }
                }
                if (!remoteEmoji.isNullOrBlank()) {
                    latestReaction = remoteEmoji
                }
            }
        }
        onDispose { reg.remove() }
    }

    // Push page changes when current user swipes
    LaunchedEffect(pagerState.currentPage) {
        if (!isSyncingRemote && roomId.isNotBlank()) {
            try {
                FirebaseFirestore.getInstance().collection("cowatch_rooms")
                    .document(roomId)
                    .set(
                        mapOf(
                            "currentPage" to pagerState.currentPage,
                            "updatedBy" to RepositoryManager.currentUsername,
                            "updatedAt" to System.currentTimeMillis()
                        ),
                        com.google.firebase.firestore.SetOptions.merge()
                    )
            } catch (_: Exception) {}
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = Color.Black
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            if (allReels.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = Color(0xFF00E676))
                }
            } else {
                VerticalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize()
                ) { page ->
                    val reel = allReels.getOrNull(page) ?: return@VerticalPager
                    val resolvedVideoUrl = remember(reel.videoUrl) {
                        com.example.utils.MediaResolver.resolveVideoUrl(reel.videoUrl).ifBlank { reel.videoUrl }
                    }
                    Box(modifier = Modifier.fillMaxSize()) {
                        AsyncImage(
                            model = reel.thumbnailUrl.ifEmpty { reel.mediaUrls.firstOrNull() ?: reel.videoUrl },
                            contentDescription = reel.caption,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                        val isCurrentPage = pagerState.currentPage == page
                        if (isCurrentPage && resolvedVideoUrl.isNotBlank() && !com.example.utils.MediaResolver.isImage(resolvedVideoUrl)) {
                            val exoPlayer = remember(resolvedVideoUrl) {
                                com.example.utils.ExoPlayerUtils.acquireRecycledPlayer(context.applicationContext).apply {
                                    runCatching {
                                        val mediaItem = androidx.media3.common.MediaItem.fromUri(resolvedVideoUrl)
                                        setMediaItem(mediaItem)
                                        repeatMode = androidx.media3.common.Player.REPEAT_MODE_ONE
                                        prepare()
                                        playWhenReady = true
                                    }
                                }
                            }
                            DisposableEffect(resolvedVideoUrl) {
                                onDispose {
                                    com.example.utils.ExoPlayerUtils.releaseToPool(exoPlayer)
                                }
                            }
                            androidx.compose.ui.viewinterop.AndroidView(
                                factory = { ctx ->
                                    com.example.utils.ExoPlayerUtils.createTexturePlayerView(
                                        ctx,
                                        androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_ZOOM
                                    ).apply {
                                        player = exoPlayer
                                    }
                                },
                                onRelease = { pv -> pv.player = null },
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                        // Bottom info
                        Column(
                            modifier = Modifier
                                .align(Alignment.BottomStart)
                                .padding(start = 16.dp, end = 90.dp, bottom = 84.dp)
                        ) {
                            Text(
                                text = "@${reel.username}",
                                color = Color.White,
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 16.sp
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = reel.caption,
                                color = Color.White.copy(alpha = 0.9f),
                                fontSize = 13.sp,
                                maxLines = 2
                            )
                        }
                    }
                }
            }

            // Top Sync Header + Partner Floating PiP Bubble
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.65f),
                    modifier = Modifier.border(1.dp, Color(0xFF00E676), RoundedCornerShape(20.dp))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .background(Color(0xFF00E676), CircleShape)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = "LIVE Co-Watch with $partnerName",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }

                IconButton(
                    onClick = onClose,
                    modifier = Modifier
                        .size(36.dp)
                        .background(Color.Black.copy(alpha = 0.6f), CircleShape)
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Leave Co-Watch", tint = Color.White)
                }
            }

            // Floating Partner Face-Cam / Avatar PiP Bubble
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(top = 74.dp, end = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(contentAlignment = Alignment.BottomEnd) {
                    AsyncImage(
                        model = partnerAvatar.ifEmpty { "https://api.dicebear.com/7.x/avataaars/svg?seed=$partnerName" },
                        contentDescription = partnerName,
                        modifier = Modifier
                            .size(64.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .border(2.dp, Color(0xFF00E676), RoundedCornerShape(18.dp)),
                        contentScale = ContentScale.Crop
                    )
                    if (latestReaction != null) {
                        Text(
                            text = latestReaction!!,
                            fontSize = 22.sp,
                            modifier = Modifier.offset(x = 4.dp, y = 4.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Synced • Reel #${pagerState.currentPage + 1}",
                    color = Color(0xFF00E676),
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            // Bottom Reaction Bar for Co-Watch
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .background(Color.Black.copy(alpha = 0.72f))
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                listOf("😂", "🔥", "😍", "😮", "👏", "💯", "🎉").forEach { emoji ->
                    Text(
                        text = emoji,
                        fontSize = 26.sp,
                        modifier = Modifier
                            .clip(CircleShape)
                            .clickable {
                                triggerCrispMicroHaptic(context)
                                latestReaction = emoji
                                try {
                                    FirebaseFirestore.getInstance()
                                        .collection("cowatch_rooms")
                                        .document(roomId.ifBlank { "default_room" })
                                        .set(
                                            mapOf(
                                                "lastEmoji" to emoji,
                                                "emojiTs" to System.currentTimeMillis()
                                            ),
                                            com.google.firebase.firestore.SetOptions.merge()
                                        )
                                } catch (_: Exception) {}
                                Toast.makeText(context, "Sent $emoji to Co-Watch!", Toast.LENGTH_SHORT).show()
                            }
                            .padding(6.dp)
                    )
                }
            }
        }
    }
}
