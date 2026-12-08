package com.example.ui.components

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.SystemUpdate
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.example.R
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * Official Social India Animated Logo Badge.
 * Uses the EXACT same application icon (ic_social_india_logo) that appears on the device launcher,
 * enhanced with smooth ambient radiant glow and breathing pulse animations.
 */
@Composable
fun SocialIndiaAnimatedLogo(
    modifier: Modifier = Modifier,
    size: Dp = 104.dp,
    showGlow: Boolean = true,
    isAnimated: Boolean = true
) {
    val infiniteTransition = rememberInfiniteTransition(label = "app_icon_anim")

    // Ambient glow pulse
    val glowScale by if (isAnimated) {
        infiniteTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glow_scale"
        )
    } else {
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    }

    val glowAlpha by if (isAnimated) {
        infiniteTransition.animateFloat(
            initialValue = 0.5f,
            targetValue = 0.18f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1500, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "glow_alpha"
        )
    } else {
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(0.3f) }
    }

    // Subtle gentle breathing scale for the icon itself
    val iconBreathing by if (isAnimated) {
        infiniteTransition.animateFloat(
            initialValue = 0.98f,
            targetValue = 1.025f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "icon_breathe"
        )
    } else {
        androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
    }

    Box(
        modifier = modifier.size(size),
        contentAlignment = Alignment.Center
    ) {
        // 1. Ambient Brand Glow Aura matching application icon gradient
        if (showGlow) {
            Box(
                modifier = Modifier
                    .size(size * 1.22f)
                    .graphicsLayer {
                        scaleX = glowScale
                        scaleY = glowScale
                        alpha = glowAlpha
                    }
                    .clip(CircleShape)
                    .background(
                        Brush.radialGradient(
                            colors = listOf(
                                Color(0xFFFF1E56).copy(alpha = 0.55f),
                                Color(0xFF8E24AA).copy(alpha = 0.35f),
                                Color.Transparent
                            )
                        )
                    )
            )
        }

        // 2. The Official Application Icon
        Box(
            modifier = Modifier
                .size(size)
                .graphicsLayer {
                    scaleX = iconBreathing
                    scaleY = iconBreathing
                }
                .shadow(
                    elevation = 14.dp,
                    shape = RoundedCornerShape(size * 0.22f),
                    spotColor = Color(0xFFFF1E56),
                    ambientColor = Color(0xFF8E24AA)
                )
                .clip(RoundedCornerShape(size * 0.22f)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.ic_social_india_logo),
                contentDescription = "Social India Application Icon",
                modifier = Modifier.fillMaxSize()
            )
        }
    }
}

/**
 * Reusable animated Social India Loading Indicator for screens and dialogs.
 */
@Composable
fun SocialIndiaLoadingIndicator(
    modifier: Modifier = Modifier,
    size: Dp = 52.dp,
    showLabel: Boolean = false,
    label: String = "Loading..."
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        SocialIndiaAnimatedLogo(
            size = size,
            showGlow = size >= 60.dp,
            isAnimated = true
        )

        if (showLabel) {
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = label,
                color = Color(0xFFB0B3BC),
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.5.sp
            )
        }
    }
}

/**
 * Three-dot pulse animation in Social India signature brand colors (Crimson, Violet, Amber).
 */
@Composable
fun SocialIndiaBrandDots(
    modifier: Modifier = Modifier,
    dotSize: Dp = 8.dp,
    spacing: Dp = 6.dp
) {
    val infiniteTransition = rememberInfiniteTransition(label = "dots_anim")

    val dot1Scale by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot1"
    )

    val dot2Scale by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, delayMillis = 200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot2"
    )

    val dot3Scale by infiniteTransition.animateFloat(
        initialValue = 0.6f,
        targetValue = 1.25f,
        animationSpec = infiniteRepeatable(
            animation = tween(600, delayMillis = 400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "dot3"
    )

    Row(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(spacing),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Dot 1: Brand Crimson Red
        Box(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer {
                    scaleX = dot1Scale
                    scaleY = dot1Scale
                }
                .clip(CircleShape)
                .background(Color(0xFFFF1E56))
        )
        // Dot 2: Brand Purple / Violet
        Box(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer {
                    scaleX = dot2Scale
                    scaleY = dot2Scale
                }
                .clip(CircleShape)
                .background(Color(0xFF8E24AA))
        )
        // Dot 3: Brand Amber / Gold
        Box(
            modifier = Modifier
                .size(dotSize)
                .graphicsLayer {
                    scaleX = dot3Scale
                    scaleY = dot3Scale
                }
                .clip(CircleShape)
                .background(Color(0xFFFFB300))
        )
    }
}

/**
 * TikTok-style crossing dual-sphere orbiting spinner running smoothly at 60fps via graphicsLayer.
 */
@Composable
fun TikTokOrbitLoadingSpinner(
    modifier: Modifier = Modifier,
    dotSize: Dp = 13.dp,
    orbitRadius: Dp = 12.dp,
    cycleDurationMs: Int = 780
) {
    val infiniteTransition = rememberInfiniteTransition(label = "tiktok_orbit")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = cycleDurationMs, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "tiktok_phase"
    )

    val sinVal = sin(phase)
    val cosVal = cos(phase)
    val cyanScale = (0.78f + 0.34f * ((cosVal + 1f) * 0.5f))
    val pinkScale = (0.78f + 0.34f * ((-cosVal + 1f) * 0.5f))
    val overlapMix = (1f - kotlin.math.abs(sinVal)).coerceIn(0f, 1f)

    Box(
        modifier = modifier.size(width = orbitRadius * 2 + dotSize + 8.dp, height = dotSize + 10.dp),
        contentAlignment = Alignment.Center
    ) {
        // Soft Social India violet crossover aura when spheres overlap at center
        if (overlapMix > 0.25f) {
            Box(
                modifier = Modifier
                    .size(dotSize * 1.45f)
                    .graphicsLayer {
                        alpha = overlapMix * 0.55f
                        scaleX = 0.9f + overlapMix * 0.3f
                        scaleY = 0.9f + overlapMix * 0.3f
                    }
                    .clip(CircleShape)
                    .background(Color(0xFF9933FF))
            )
        }

        // Cyan / Aqua Sphere (#00F2EA)
        Box(
            modifier = Modifier
                .zIndex(if (cosVal >= 0f) 2f else 1f)
                .size(dotSize)
                .graphicsLayer {
                    translationX = sinVal * orbitRadius.toPx()
                    scaleX = cyanScale
                    scaleY = cyanScale
                }
                .clip(CircleShape)
                .background(Color(0xFF00F2EA))
        )

        // Pink / Crimson Sphere (#FF0050)
        Box(
            modifier = Modifier
                .zIndex(if (cosVal < 0f) 2f else 1f)
                .size(dotSize)
                .graphicsLayer {
                    translationX = -sinVal * orbitRadius.toPx()
                    scaleX = pinkScale
                    scaleY = pinkScale
                }
                .clip(CircleShape)
                .background(Color(0xFFFF0050))
        )
    }
}

/**
 * Social India Tricolor + Signature Crimson/Violet animated pull-to-refresh indicator.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SocialIndiaBrandPullToRefreshIndicator(
    state: PullToRefreshState,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier
) {
    val progress = state.distanceFraction.coerceIn(0f, 1.5f)
    if (!isRefreshing && progress <= 0.03f) return

    val infiniteTransition = rememberInfiniteTransition(label = "si_ptr_spin")
    val ringRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "ptr_ring_rotation"
    )
    val effectiveRotation = if (isRefreshing) ringRotation else progress * 280f
    val translateYDp = if (isRefreshing) 14.dp else (progress * 52f).coerceIn(0f, 64f).dp

    Box(
        modifier = modifier
            .padding(top = translateYDp)
            .zIndex(40f),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            shape = CircleShape,
            color = Color(0xFF0E1320).copy(alpha = 0.94f),
            shadowElevation = 10.dp,
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
            modifier = Modifier.size(54.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .drawBehind {
                        rotate(effectiveRotation) {
                            val strokeW = 3.2.dp.toPx()
                            drawArc(
                                brush = Brush.sweepGradient(
                                    colors = listOf(
                                        Color(0xFFFF8C42), // Saffron
                                        Color(0xFFFF1E56), // Social India Crimson
                                        Color(0xFF9933FF), // Violet
                                        Color(0xFF10B981), // Green accent
                                        Color(0xFFFF8C42)
                                    )
                                ),
                                startAngle = 0f,
                                sweepAngle = if (isRefreshing) 300f else (progress.coerceAtMost(1f) * 320f),
                                useCenter = false,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round),
                                topLeft = Offset(strokeW, strokeW),
                                size = androidx.compose.ui.geometry.Size(
                                    size.width - strokeW * 2f,
                                    size.height - strokeW * 2f
                                )
                            )
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                TikTokOrbitLoadingSpinner(
                    dotSize = 9.dp,
                    orbitRadius = 8.dp,
                    cycleDurationMs = 700
                )
            }
        }
    }
}

/**
 * Persistent top Home banner shown with animated Social India colors whenever the user closes
 * an optional app update dialog, letting them re-open and install the update any time.
 */
@Composable
fun AnimatedHomeUpdateBanner(
    versionName: String,
    releaseNotes: String,
    onUpdateClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "update_banner_colors")
    val shift by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2800, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "banner_shift"
    )
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 1f,
        targetValue = 1.07f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "banner_icon_pulse"
    )

    val startColor = androidx.compose.ui.graphics.lerp(Color(0xFFFF6D00), Color(0xFFEE1D52), shift)
    val midColor = androidx.compose.ui.graphics.lerp(Color(0xFFEE1D52), Color(0xFF9933FF), shift)
    val endColor = androidx.compose.ui.graphics.lerp(Color(0xFF9933FF), Color(0xFF00C853), shift)

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .clickable { onUpdateClick() },
        shape = RoundedCornerShape(16.dp),
        color = Color.Transparent,
        border = BorderStroke(1.5.dp, Brush.horizontalGradient(listOf(Color(0xFFFFD54F), Color.White.copy(alpha = 0.7f), Color(0xFF00F2EA))))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Brush.horizontalGradient(listOf(startColor, midColor, endColor)))
                .padding(horizontal = 14.dp, vertical = 11.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .graphicsLayer {
                            scaleX = pulseScale
                            scaleY = pulseScale
                        }
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.28f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.SystemUpdate,
                        contentDescription = "Please update app",
                        tint = Color.White,
                        modifier = Modifier.size(19.dp)
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Please update app • v$versionName Ready!",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = releaseNotes.ifBlank { "Naye features, fast video & 3D World fixes • Tap to install" },
                        color = Color.White.copy(alpha = 0.92f),
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.White,
                    shadowElevation = 4.dp
                ) {
                    Text(
                        text = "Update",
                        color = Color(0xFF111827),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 11.5.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
        }
    }
}
