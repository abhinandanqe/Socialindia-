package com.example.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImagePainter
import coil.compose.rememberAsyncImagePainter
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.model.MonetizationSettings
import com.example.repository.MonetizationRepository
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * Universal 3D Animated SocialIndia Coin Icon.
 * Used across Wallet, Paid Video Unlocks, Gifts, Live Streams, Profile, Leaderboards, and Store.
 * Renders a hardware-accelerated 3D rotating, floating, gleaming SocialIndia Gold Coin with
 * metallic edge bevels, embossed crest, and diagonal specular shine sweep.
 */
@Composable
fun CoinIcon(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    customUrl: String? = null,
    animate3D: Boolean = true
) {
    val settings by MonetizationRepository.observeMonetizationSettings()
        .collectAsState(initial = MonetizationSettings())

    val effectiveUrl = customUrl?.ifBlank { null } ?: settings.coinIconUrl.ifBlank { null }

    if (!effectiveUrl.isNullOrEmpty()) {
        val context = LocalContext.current
        val request = remember(effectiveUrl) {
            ImageRequest.Builder(context)
                .data(effectiveUrl)
                .crossfade(true)
                .diskCachePolicy(CachePolicy.ENABLED)
                .memoryCachePolicy(CachePolicy.ENABLED)
                .build()
        }
        val painter = rememberAsyncImagePainter(model = request)
        val painterState = painter.state

        if (painterState is AsyncImagePainter.State.Success) {
            val infinite = rememberInfiniteTransition(label = "custom_coin_3d")
            val rotY by infinite.animateFloat(
                initialValue = -22f,
                targetValue = 22f,
                animationSpec = infiniteRepeatable(
                    animation = tween(durationMillis = 1900, easing = FastOutSlowInEasing),
                    repeatMode = RepeatMode.Reverse
                ),
                label = "custom_coin_rot_y"
            )
            Image(
                painter = painter,
                contentDescription = "SocialIndia 3D Coin",
                modifier = modifier
                    .size(size)
                    .graphicsLayer {
                        if (animate3D) {
                            rotationY = rotY
                            cameraDistance = 10f * density
                        }
                    },
                contentScale = ContentScale.Fit
            )
        } else {
            DefaultGoldCoinGraphic(
                modifier = modifier,
                size = size,
                animate3D = animate3D
            )
        }
    } else {
        DefaultGoldCoinGraphic(
            modifier = modifier,
            size = size,
            animate3D = animate3D
        )
    }
}

/**
 * High-craft 3D Animated SocialIndia Coin Composable (`SocialIndia3DCoin`).
 */
@Composable
fun SocialIndia3DCoin(
    modifier: Modifier = Modifier,
    size: Dp = 24.dp,
    animate3D: Boolean = true
) {
    CoinIcon(
        modifier = modifier,
        size = size,
        animate3D = animate3D
    )
}

/**
 * Inline 3D Animated SocialIndia Coin + Formatted Amount Pill/Row.
 */
@Composable
fun SocialIndiaCoinBadge(
    coinsText: String,
    modifier: Modifier = Modifier,
    coinSize: Dp = 16.dp,
    fontSize: TextUnit = 13.sp,
    textColor: Color = Color(0xFFFFD700),
    fontWeight: FontWeight = FontWeight.ExtraBold
) {
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        CoinIcon(size = coinSize, animate3D = true)
        Spacer(modifier = Modifier.width(5.dp))
        Text(
            text = coinsText,
            color = textColor,
            fontSize = fontSize,
            fontWeight = fontWeight
        )
    }
}

/**
 * Hardware-accelerated 3D rotating SocialIndia Gold Coin with metallic cylinder thickness,
 * specular light sweep, floating motion, and embossed 5-point royal star & inner diamond crest.
 */
@Composable
fun DefaultGoldCoinGraphic(
    modifier: Modifier = Modifier,
    size: Dp = 16.dp,
    animate3D: Boolean = true
) {
    val infinite = rememberInfiniteTransition(label = "socialindia_3d_coin_transition")

    // Smooth 3D Y-axis rotation (-34 deg to +34 deg)
    val rotationYDeg by infinite.animateFloat(
        initialValue = -34f,
        targetValue = 34f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "coin_3d_rotation_y"
    )

    // Subtle floating bobbing effect
    val floatOffsetPx by infinite.animateFloat(
        initialValue = -1.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1350, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "coin_3d_float"
    )

    // Diagonal metallic shine sweep across coin face
    val shinePhase by infinite.animateFloat(
        initialValue = -0.35f,
        targetValue = 1.35f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2100, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "coin_3d_shine"
    )

    val effectiveRotY = if (animate3D) rotationYDeg else 0f
    val effectiveFloat = if (animate3D) floatOffsetPx else 0f
    val effectiveShine = if (animate3D) shinePhase else 0.5f

    Box(
        modifier = modifier
            .size(size)
            .graphicsLayer {
                rotationY = effectiveRotY
                translationY = effectiveFloat
                cameraDistance = 11f * density
            },
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(size)) {
            val radius = this.size.minDimension / 2f
            val center = Offset(this.size.width / 2f, this.size.height / 2f)

            // 1. 3D Cylinder Metallic Edge Thickness (shifts horizontally opposite to rotationY)
            val edgeShiftX = (-effectiveRotY / 34f) * (radius * 0.16f)
            drawCircle(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFF7A4900),
                        Color(0xFFB87300),
                        Color(0xFF5C3500)
                    ),
                    start = Offset(center.x - radius, center.y - radius),
                    end = Offset(center.x + radius, center.y + radius)
                ),
                radius = radius * 0.98f,
                center = Offset(center.x + edgeShiftX, center.y + radius * 0.03f)
            )

            // 2. Outer Royal Gold Bevel Rim
            val rimBrush = Brush.radialGradient(
                colors = listOf(
                    Color(0xFFFFF59D),
                    Color(0xFFFFD700),
                    Color(0xFFFFA000),
                    Color(0xFFB46900)
                ),
                center = Offset(center.x - radius * 0.22f, center.y - radius * 0.22f),
                radius = radius * 1.15f
            )
            drawCircle(
                brush = rimBrush,
                radius = radius * 0.94f,
                center = center
            )

            // 3. Precision Milled Coin Ridge Notches Ring
            drawCircle(
                color = Color(0xFF9E5A00),
                radius = radius * 0.85f,
                center = center,
                style = Stroke(width = radius * 0.075f)
            )

            // 4. Inner Recessed Metallic Coin Face (SocialIndia Saffron-Gold Gradient)
            val faceBrush = Brush.linearGradient(
                colors = listOf(
                    Color(0xFFFFF176),
                    Color(0xFFFFC107),
                    Color(0xFFFF8F00),
                    Color(0xFFE65100)
                ),
                start = Offset(center.x - radius * 0.8f, center.y - radius * 0.8f),
                end = Offset(center.x + radius * 0.8f, center.y + radius * 0.8f)
            )
            drawCircle(
                brush = faceBrush,
                radius = radius * 0.80f,
                center = center
            )

            // 5. Inner Embossed Gold Ring
            drawCircle(
                color = Color(0xFFFFF9C4).copy(alpha = 0.72f),
                radius = radius * 0.68f,
                center = center,
                style = Stroke(width = radius * 0.045f)
            )

            // 6. Embossed 5-Point SocialIndia Royal Star Crest in Center
            val starRadiusOuter = radius * 0.46f
            val starRadiusInner = radius * 0.21f
            val starPath = Path()
            val points = 5
            val angleStep = Math.PI / points
            var currentAngle = -Math.PI / 2.0

            for (i in 0 until (points * 2)) {
                val r = if (i % 2 == 0) starRadiusOuter else starRadiusInner
                val x = (center.x + r * cos(currentAngle)).toFloat()
                val y = (center.y + r * sin(currentAngle)).toFloat()
                if (i == 0) {
                    starPath.moveTo(x, y)
                } else {
                    starPath.lineTo(x, y)
                }
                currentAngle += angleStep
            }
            starPath.close()

            // Drop shadow under star
            drawPath(
                path = starPath,
                color = Color(0xFF8C4A00).copy(alpha = 0.65f)
            )
            // Bright gold star fill
            drawPath(
                path = starPath,
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF),
                        Color(0xFFFFF59D),
                        Color(0xFFFFCA28)
                    ),
                    start = Offset(center.x - starRadiusOuter, center.y - starRadiusOuter),
                    end = Offset(center.x + starRadiusOuter, center.y + starRadiusOuter)
                )
            )
            // Crisp highlight outline on star
            drawPath(
                path = starPath,
                color = Color(0xFFFFFDE7),
                style = Stroke(width = radius * 0.055f)
            )

            // Center jewel dot inside star
            drawCircle(
                color = Color(0xFFFF6F00),
                radius = radius * 0.10f,
                center = center
            )
            drawCircle(
                color = Color.White,
                radius = radius * 0.045f,
                center = Offset(center.x - radius * 0.02f, center.y - radius * 0.02f)
            )

            // 7. Dynamic 3D Specular Shine Glint across the coin
            val shineCenter = Offset(
                x = center.x + (effectiveShine - 0.5f) * radius * 1.5f,
                y = center.y + (effectiveShine - 0.5f) * radius * 1.1f
            )
            val shineAlpha = (1f - (abs(effectiveShine - 0.5f) * 1.6f)).coerceIn(0f, 1f) * 0.55f
            if (shineAlpha > 0.02f) {
                drawOval(
                    brush = Brush.radialGradient(
                        colors = listOf(
                            Color.White.copy(alpha = shineAlpha),
                            Color(0xFFFFF9C4).copy(alpha = shineAlpha * 0.45f),
                            Color.Transparent
                        ),
                        center = shineCenter,
                        radius = radius * 0.65f
                    ),
                    topLeft = Offset(center.x - radius * 0.72f, center.y - radius * 0.72f),
                    size = Size(radius * 1.44f, radius * 1.44f)
                )
            }
        }
    }
}
