package com.example.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.utils.bounceClick

@Composable
fun AnimatedLikeButton(
    isLiked: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    iconSize: Dp = 28.dp,
    unlikedColor: Color = Color.White,
    likedColor: Color = Color(0xFFFF3040),
    animationTrigger: Int = 0
) {
    val haptic = LocalHapticFeedback.current
    val scale = remember { Animatable(1f) }
    var prevLiked by remember { mutableStateOf(isLiked) }

    LaunchedEffect(isLiked, animationTrigger) {
        if (isLiked != prevLiked || animationTrigger > 0) {
            prevLiked = isLiked
            if (isLiked) {
                scale.snapTo(0.82f)
                scale.animateTo(1.20f, tween(90))
                scale.animateTo(
                    1f,
                    spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
                )
            } else {
                scale.snapTo(0.88f)
                scale.animateTo(1f, tween(110))
            }
        }
    }

    val shimmerOffset = if (isLiked) {
        val infiniteTransition = rememberInfiniteTransition(label = "like_glass_shimmer")
        val animated by infiniteTransition.animateFloat(
            initialValue = -1.2f,
            targetValue = 2.2f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "like_shimmer_offset"
        )
        animated
    } else {
        -2f
    }

    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .bounceClick(enableHaptics = false)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                try { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) } catch (_: Throwable) {}
                onClick()
            }
    ) {
        Icon(
            imageVector = if (isLiked) InstagramIcons.HeartFilled else InstagramIcons.HeartOutline,
            contentDescription = if (isLiked) "Unlike" else "Like",
            tint = if (isLiked) likedColor else unlikedColor,
            modifier = Modifier
                .size(iconSize)
                .graphicsLayer {
                    scaleX = scale.value
                    scaleY = scale.value
                    if (isLiked) {
                        compositingStrategy = CompositingStrategy.Offscreen
                    }
                }
                .then(
                    if (isLiked) {
                        Modifier.drawWithContent {
                            drawContent()
                            val startX = size.width * shimmerOffset
                            val shimmerBrush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color(0xFFFFE4EC).copy(alpha = 0.72f),
                                    Color.White.copy(alpha = 0.88f),
                                    Color.Transparent
                                ),
                                start = Offset(startX - size.width * 0.45f, 0f),
                                end = Offset(startX + size.width * 0.45f, size.height)
                            )
                            drawRect(brush = shimmerBrush, blendMode = BlendMode.SrcAtop)
                        }
                    } else {
                        Modifier
                    }
                )
        )
    }
}
