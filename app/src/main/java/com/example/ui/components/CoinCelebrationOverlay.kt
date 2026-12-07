package com.example.ui.components

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.utils.SoundManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

enum class CoinCelebrationType {
    COLLECT,
    WITHDRAW
}

data class CoinCelebrationEvent(
    val id: Long,
    val type: CoinCelebrationType,
    val amountLabel: String,
    val subtitle: String
)

private data class CoinParticle(
    val xFraction: Float,
    val driftX: Float,
    val startDelay: Float,
    val speed: Float,
    val spinFreq: Float,
    val spinOffset: Float,
    val radiusDp: Float
)

/**
 * Global 60fps 3D Gold Coin Celebration + Sound Engine.
 * Fires smoothly across any screen on Coin Collection and Withdrawal Submission.
 */
object CoinCelebrationController {
    val activeEvent = MutableStateFlow<CoinCelebrationEvent?>(null)

    fun triggerCoinCollect(
        context: Context? = null,
        amountLabel: String = "+Coins Collected",
        subtitle: String = "Added to Coins Wallet"
    ) {
        SoundManager.playCoinCollectSound(context)
        activeEvent.value = CoinCelebrationEvent(
            id = System.nanoTime(),
            type = CoinCelebrationType.COLLECT,
            amountLabel = amountLabel,
            subtitle = subtitle
        )
    }

    fun triggerCoinWithdraw(
        context: Context? = null,
        amountLabel: String = "Withdrawal Submitted",
        subtitle: String = "Coins Payout Requested"
    ) {
        SoundManager.playCoinWithdrawSound(context)
        activeEvent.value = CoinCelebrationEvent(
            id = System.nanoTime(),
            type = CoinCelebrationType.WITHDRAW,
            amountLabel = amountLabel,
            subtitle = subtitle
        )
    }
}

@Composable
fun CoinCelebrationOverlay(modifier: Modifier = Modifier) {
    val event by CoinCelebrationController.activeEvent.collectAsState()
    val haptic = LocalHapticFeedback.current
    var isVisible by remember { mutableStateOf(false) }
    val progress = remember { Animatable(0f) }
    val badgeScale = remember { Animatable(0.4f) }

    val particles = remember(event?.id) {
        if (event == null) emptyList()
        else List(26) { idx ->
            CoinParticle(
                xFraction = (0.08f + (idx / 26f) * 0.84f + (Random.nextFloat() - 0.5f) * 0.05f).coerceIn(0.06f, 0.94f),
                driftX = (Random.nextFloat() - 0.5f) * 0.14f,
                startDelay = Random.nextFloat() * 0.28f,
                speed = 0.72f + Random.nextFloat() * 0.45f,
                spinFreq = 6f + Random.nextFloat() * 6f,
                spinOffset = Random.nextFloat() * (2f * PI.toFloat()),
                radiusDp = 12f + Random.nextFloat() * 10f
            )
        }
    }

    LaunchedEffect(event?.id) {
        val current = event ?: return@LaunchedEffect
        isVisible = true
        try {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        } catch (_: Exception) {}
        progress.snapTo(0f)
        badgeScale.snapTo(0.45f)
        launch {
            badgeScale.animateTo(
                targetValue = 1.1f,
                animationSpec = spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)
            )
            badgeScale.animateTo(1.0f, animationSpec = tween(180))
        }
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(
                durationMillis = if (current.type == CoinCelebrationType.WITHDRAW) 1750 else 1550,
                easing = FastOutSlowInEasing
            )
        )
        isVisible = false
    }

    val currentEvent = event
    if (isVisible && currentEvent != null && particles.isNotEmpty()) {
        val isWithdraw = currentEvent.type == CoinCelebrationType.WITHDRAW
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.TopCenter) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val p = progress.value
                particles.forEach { pt ->
                    val localP = ((p - pt.startDelay) / (1f - pt.startDelay).coerceAtLeast(0.25f)).coerceIn(0f, 1f)
                    if (localP > 0f && localP < 1f) {
                        val fadeAlpha = (1f - (localP - 0.72f).coerceAtLeast(0f) / 0.28f).coerceIn(0f, 1f)
                        val spinPhase = localP * pt.spinFreq + pt.spinOffset
                        val xScale = abs(cos(spinPhase)).coerceAtLeast(0.18f)
                        val wobble = sin(localP * 6f + pt.spinOffset) * 16.dp.toPx()

                        val x = (size.width * (pt.xFraction + pt.driftX * localP) + wobble)
                            .coerceIn(16f, size.width - 16f)
                        val y = if (isWithdraw) {
                            // Launch coins upward from wallet bottom-center like cashout stream
                            size.height * (0.86f - localP * 0.78f * pt.speed)
                        } else {
                            // Cascade sparkling coins down from top into wallet
                            size.height * (-0.04f + localP * 0.88f * pt.speed)
                        }

                        val r = pt.radiusDp.dp.toPx()
                        val w = r * 2f * xScale
                        val h = r * 2f
                        val topLeft = Offset(x - w / 2f, y - h / 2f)

                        // Outer metallic rim
                        drawOval(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFFFFF59D).copy(alpha = fadeAlpha),
                                    Color(0xFFFFB300).copy(alpha = fadeAlpha),
                                    Color(0xFFE65100).copy(alpha = fadeAlpha)
                                ),
                                start = topLeft,
                                end = Offset(topLeft.x + w, topLeft.y + h)
                            ),
                            topLeft = topLeft,
                            size = Size(w, h)
                        )
                        // Specular coin rim ring
                        drawOval(
                            color = Color(0xFFFFFDE7).copy(alpha = 0.75f * fadeAlpha),
                            topLeft = Offset(topLeft.x + w * 0.14f, topLeft.y + h * 0.14f),
                            size = Size(w * 0.72f, h * 0.72f),
                            style = Stroke(width = 1.6.dp.toPx())
                        )
                    }
                }
            }

            // Gleaming Floating Celebration Banner
            val bannerAlpha = (1f - (progress.value - 0.74f).coerceAtLeast(0f) / 0.26f).coerceIn(0f, 1f)
            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xE812141E),
                border = BorderStroke(
                    1.3.dp,
                    if (isWithdraw) Color(0xFF34D399).copy(alpha = 0.85f) else Color(0xFFFFD54F).copy(alpha = 0.9f)
                ),
                shadowElevation = 14.dp,
                modifier = Modifier
                    .padding(top = 86.dp)
                    .graphicsLayer {
                        scaleX = badgeScale.value
                        scaleY = badgeScale.value
                        alpha = bannerAlpha
                    }
            ) {
                Row(
                    modifier = Modifier
                        .background(
                            Brush.horizontalGradient(
                                if (isWithdraw) {
                                    listOf(Color(0xFF065F46).copy(alpha = 0.45f), Color(0xFFB45309).copy(alpha = 0.35f))
                                } else {
                                    listOf(Color(0xFFB45309).copy(alpha = 0.45f), Color(0xFF7C2D12).copy(alpha = 0.35f))
                                }
                            )
                        )
                        .padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    CoinIcon(size = 28.dp, animate3D = true)
                    Spacer(modifier = Modifier.width(10.dp))
                    Column {
                        Text(
                            text = currentEvent.amountLabel,
                            color = if (isWithdraw) Color(0xFF6EE7B7) else Color(0xFFFFE082),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                        Text(
                            text = currentEvent.subtitle,
                            color = Color.White.copy(alpha = 0.85f),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}
