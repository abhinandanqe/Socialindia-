package com.example.ui.effects

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

/**
 * Default Telegram spoiler visual palette: "telegram" (white/silver) or "rainbow".
 * Messenger & shiny-gold spoiler overlays use [GOLD_SPOILER_PALETTE].
 */
const val SPOILER_PALETTE = "telegram"
const val GOLD_SPOILER_PALETTE = "gold"

val GOLD_SPARKLE_COLORS = arrayOf(
    Color(0xFFFFD700),
    Color(0xFFFFE55C),
    Color(0xFFFFA800),
    Color(0xFFFFF4B8),
    Color(0xFFFFCA28)
)

/**
 * Shared buffer of up to 3,000 normalized rainbow dust specks shared across all visible loader placeholders.
 * Zero per-frame object allocations.
 */
object SharedRainbowDustBuffer {
    const val BUFFER_CAPACITY = 3000

    val RAINBOW_COLORS = arrayOf(
        Color(0xFFFF3B30),
        Color(0xFFFF9500),
        Color(0xFFFFD60A),
        Color(0xFF34C759),
        Color(0xFF0A84FF),
        Color(0xFF5E5CE6),
        Color(0xFFBF5AF2)
    )

    private val normX = FloatArray(BUFFER_CAPACITY)
    private val normY = FloatArray(BUFFER_CAPACITY)
    private val speedX = FloatArray(BUFFER_CAPACITY)
    private val speedY = FloatArray(BUFFER_CAPACITY)
    private val phase = FloatArray(BUFFER_CAPACITY)
    private val periodSec = FloatArray(BUFFER_CAPACITY)
    private val sizeDp = FloatArray(BUFFER_CAPACITY)
    private val isStar = BooleanArray(BUFFER_CAPACITY)
    private val flareChance = FloatArray(BUFFER_CAPACITY)
    private val colorSeed = IntArray(BUFFER_CAPACITY)

    var clockSec by mutableFloatStateOf(0f)
        private set

    private var activeConsumers = 0

    init {
        val rng = Random(202612L)
        for (i in 0 until BUFFER_CAPACITY) {
            normX[i] = rng.nextFloat()
            normY[i] = rng.nextFloat()
            speedX[i] = 0.025f + rng.nextFloat() * 0.055f
            speedY[i] = 0.020f + rng.nextFloat() * 0.050f
            phase[i] = rng.nextFloat() * 1.4f
            periodSec[i] = 0.6f + rng.nextFloat() * 0.8f
            sizeDp[i] = 1.5f + rng.nextFloat() * 1.5f
            isStar[i] = rng.nextFloat() < 0.28f
            flareChance[i] = rng.nextFloat()
            colorSeed[i] = rng.nextInt(RAINBOW_COLORS.size)
        }
    }

    internal fun advance(dtSec: Float) {
        clockSec += dtSec.coerceIn(0.001f, 0.05f)
    }

    fun registerConsumer() {
        activeConsumers++
    }

    fun unregisterConsumer() {
        activeConsumers = (activeConsumers - 1).coerceAtLeast(0)
    }

    fun drawSpecks(
        drawScope: DrawScope,
        startIdx: Int,
        count: Int,
        timeSec: Float,
        starPath: Path
    ) {
        val w = drawScope.size.width
        val h = drawScope.size.height
        if (w <= 1f || h <= 1f) return
        val density = drawScope.density
        val clampedCount = count.coerceIn(1, BUFFER_CAPACITY)
        for (k in 0 until clampedCount) {
            val i = (startIdx + k) % BUFFER_CAPACITY
            val period = periodSec[i]
            val localT = timeSec + phase[i]
            val cycle = (localT / period).toInt()
            val frac = (localT / period) - cycle
            // Triangle twinkle: 0 -> 1 -> 0 over 0.6..1.4s
            val twinkle = if (frac < 0.5f) (frac * 2f) else ((1f - frac) * 2f)
            if (twinkle <= 0.02f) continue

            // Drift toward lower-right & wrap around cleanly (respawn across top/left edge)
            val px = (((normX[i] + timeSec * speedX[i]) % 1f) + 1f) % 1f * w
            val py = (((normY[i] + timeSec * speedY[i]) % 1f) + 1f) % 1f * h

            // Re-randomize color each twinkle cycle deterministically without allocations
            val cIdx = (colorSeed[i] + cycle * 3 + i) % RAINBOW_COLORS.size
            val baseColor = RAINBOW_COLORS[if (cIdx < 0) cIdx + RAINBOW_COLORS.size else cIdx]
            val isFlare = flareChance[i] > 0.84f && twinkle > 0.72f
            val r = sizeDp[i] * 0.5f * density

            if (isFlare) {
                val glowAlpha = ((twinkle - 0.72f) / 0.28f).coerceIn(0f, 1f) * 0.42f
                drawScope.drawCircle(
                    color = Color.White.copy(alpha = glowAlpha),
                    radius = r * 2.5f,
                    center = Offset(px, py)
                )
            }

            val drawColor = if (isFlare) {
                Color.White.copy(alpha = twinkle.coerceIn(0f, 1f))
            } else {
                baseColor.copy(alpha = (0.18f + 0.82f * twinkle).coerceIn(0f, 1f))
            }

            if (isStar[i]) {
                draw4PointStar(drawScope, starPath, px, py, r * 1.45f, drawColor)
            } else {
                drawScope.drawCircle(color = drawColor, radius = r, center = Offset(px, py))
            }
        }
    }

    internal fun draw4PointStar(
        drawScope: DrawScope,
        path: Path,
        cx: Float,
        cy: Float,
        outerR: Float,
        color: Color
    ) {
        val innerR = outerR * 0.34f
        path.reset()
        path.moveTo(cx, cy - outerR)
        path.lineTo(cx + innerR, cy - innerR)
        path.lineTo(cx + outerR, cy)
        path.lineTo(cx + innerR, cy + innerR)
        path.lineTo(cx, cy + outerR)
        path.lineTo(cx - innerR, cy + innerR)
        path.lineTo(cx - outerR, cy)
        path.lineTo(cx - innerR, cy - innerR)
        path.close()
        drawScope.drawPath(path, color = color)
    }
}

/**
 * Shared frame clock for visible RainbowDustPlaceholder instances so all placeholders animate in sync
 * without spawning extra LaunchedEffects or per-item loops, stopping completely when off-screen/idle.
 */
@Composable
fun rememberRainbowDustClock(isVisible: Boolean): Float {
    val context = LocalContext.current
    val reduceMotion = remember(context) { GlobalParticleEngine.isReduceMotionEnabled(context) }
    val minFrameGapNanos = remember(context) { com.example.utils.DevicePerformanceManager.effectFrameMinIntervalNanos(context) }
    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) isResumed = true
            else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) isResumed = false
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    LaunchedEffect(isVisible, isResumed, reduceMotion) {
        if (!isVisible || !isResumed || reduceMotion) return@LaunchedEffect
        var lastNanos = 0L
        while (isVisible && isResumed) {
            withFrameNanos { now ->
                if (lastNanos == 0L || (now - lastNanos) >= minFrameGapNanos) {
                    val dt = if (lastNanos == 0L) 0.016f else (now - lastNanos) / 1_000_000_000f
                    lastNanos = now
                    SharedRainbowDustBuffer.advance(dt)
                }
            }
        }
    }
    return if (reduceMotion) 0.45f else SharedRainbowDustBuffer.clockSec
}

/**
 * Telegram-style Rainbow Dust Loader Box replacing every skeleton shimmer container across
 * Feed, Stories tray, Reels, Profile Grid, Chat list, Comments, Search & Explore.
 *
 * Uses 6% surface base fill + 400..800 dots & 4-point stars from the shared 3,000-particle buffer.
 */
@Composable
fun RainbowDustPlaceholder(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(8.dp),
    speckCount: Int = 520,
    seedOffset: Int = 0,
    content: (@Composable BoxScope.() -> Unit)? = null
) {
    val ctx = LocalContext.current
    val gpuScale = remember(ctx) { com.example.utils.DevicePerformanceManager.particleBudgetScale(ctx) }
    val baseFill = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.06f)
    val starPath = remember { Path() }
    val config = LocalConfiguration.current
    val density = LocalDensity.current.density
    val viewportW = config.screenWidthDp * density
    val viewportH = config.screenHeightDp * density
    var isOnScreen by remember { mutableStateOf(true) }

    val timeSec = rememberRainbowDustClock(isVisible = isOnScreen)

    Box(
        modifier = modifier
            .clip(shape)
            .background(baseFill)
            .onGloballyPositioned { coords ->
                runCatching {
                    val b = coords.boundsInWindow()
                    isOnScreen = b.width > 0f && b.height > 0f &&
                        b.right > 0f && b.left < viewportW &&
                        b.bottom > 0f && b.top < viewportH
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val areaDp = (size.width / density) * (size.height / density)
            val baseCount = when {
                areaDp < 2500f -> speckCount.coerceIn(28, 90)
                areaDp < 18000f -> speckCount.coerceIn(140, 360)
                else -> speckCount.coerceIn(320, 680)
            }
            val effectiveCount = (baseCount * gpuScale).toInt().coerceAtLeast(24)
            SharedRainbowDustBuffer.drawSpecks(
                drawScope = this,
                startIdx = seedOffset,
                count = effectiveCount,
                timeSec = timeSec,
                starPath = starPath
            )
        }
        if (content != null) {
            content()
        }
    }
}

/**
 * Small spinner: 12 rainbow specks orbiting smoothly.
 */
@Composable
fun RainbowOrbitSpinner(
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val timeSec = rememberRainbowDustClock(isVisible = true)
    Canvas(modifier = modifier.size(size)) {
        val count = 12
        val radius = this.size.minDimension * 0.36f
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.5f
        val angleBase = timeSec * 4.2f
        for (i in 0 until count) {
            val angle = angleBase + (i.toFloat() / count) * (2f * PI.toFloat())
            val sx = cx + cos(angle) * radius
            val sy = cy + sin(angle) * radius
            val leadFade = 0.25f + 0.75f * (i.toFloat() / count)
            val color = SharedRainbowDustBuffer.RAINBOW_COLORS[i % SharedRainbowDustBuffer.RAINBOW_COLORS.size]
            val dotR = (1.6f + 1.1f * (i.toFloat() / count)) * density
            drawCircle(
                color = color.copy(alpha = leadFade.coerceIn(0.2f, 1f)),
                radius = dotR,
                center = Offset(sx, sy)
            )
        }
    }
}

/**
 * Pull-to-refresh rainbow specks that gather into a ring as [pullFraction] goes 0->1,
 * and orbit when [isRefreshing] is true.
 */
@Composable
fun RainbowPullRefreshIndicator(
    pullFraction: Float,
    isRefreshing: Boolean,
    modifier: Modifier = Modifier,
    size: Dp = 36.dp
) {
    val active = isRefreshing || pullFraction > 0.02f
    val timeSec = rememberRainbowDustClock(isVisible = active)
    if (!active) return
    val p = if (isRefreshing) 1f else pullFraction.coerceIn(0f, 1f)
    Canvas(modifier = modifier.size(size)) {
        val count = 16
        val cx = this.size.width * 0.5f
        val cy = this.size.height * 0.5f
        val maxSpread = this.size.minDimension * 0.48f
        val targetRingR = this.size.minDimension * 0.32f
        val spin = if (isRefreshing) timeSec * 5.0f else p * PI.toFloat()
        for (i in 0 until count) {
            val baseAngle = spin + (i.toFloat() / count) * (2f * PI.toFloat())
            // Scatter when pull is small -> gather into tight ring at p == 1
            val scatter = (1f - p) * maxSpread * (0.4f + ((i * 37) % 10) * 0.06f)
            val r = targetRingR + scatter * sin(i * 1.7f)
            val px = cx + cos(baseAngle) * r
            val py = cy + sin(baseAngle) * r
            val color = SharedRainbowDustBuffer.RAINBOW_COLORS[i % SharedRainbowDustBuffer.RAINBOW_COLORS.size]
            val dotR = (1.4f + 1.0f * p) * density
            drawCircle(
                color = color.copy(alpha = (0.35f + 0.65f * p).coerceIn(0f, 1f)),
                radius = dotR,
                center = Offset(px, py)
            )
        }
    }
}

/**
 * Telegram-style Exclusive / Spoiler Overlay (~1,500 twinkling/drifting specks over 35% dark scrim).
 * Automatically pauses ticks when scrolled off-screen or when app goes to background.
 */
@Composable
fun TelegramSpoilerParticlesOverlay(
    modifier: Modifier = Modifier,
    fadeAlpha: Float = 1f,
    paletteMode: String = SPOILER_PALETTE
) {
    val context = LocalContext.current
    val reduceMotion = remember(context) { GlobalParticleEngine.isReduceMotionEnabled(context) }
    val config = LocalConfiguration.current
    val density = LocalDensity.current.density
    val viewportW = config.screenWidthDp * density
    val viewportH = config.screenHeightDp * density
    var isOnScreen by remember { mutableStateOf(true) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isResumed by remember { mutableStateOf(true) }
    DisposableEffect(lifecycleOwner) {
        val obs = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) isResumed = true
            else if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) isResumed = false
        }
        lifecycleOwner.lifecycle.addObserver(obs)
        onDispose { lifecycleOwner.lifecycle.removeObserver(obs) }
    }

    var localTime by remember { mutableFloatStateOf(0f) }
    val minFrameGapNanos = remember(context) { com.example.utils.DevicePerformanceManager.effectFrameMinIntervalNanos(context) }
    val gpuScale = remember(context) { com.example.utils.DevicePerformanceManager.particleBudgetScale(context) }
    val shouldAnimate = isOnScreen && isResumed && fadeAlpha > 0.02f && !reduceMotion

    LaunchedEffect(shouldAnimate) {
        if (!shouldAnimate) return@LaunchedEffect
        var lastNanos = 0L
        while (shouldAnimate) {
            withFrameNanos { now ->
                if (lastNanos == 0L || (now - lastNanos) >= minFrameGapNanos) {
                    val dt = if (lastNanos == 0L) 0.016f else (now - lastNanos) / 1_000_000_000f
                    lastNanos = now
                    localTime += dt.coerceIn(0.001f, 0.05f)
                }
            }
        }
    }

    val starPath = remember { Path() }

    // Pre-allocate ~1,500 deterministic speck seeds once per instance (typed arrays, zero per-frame allocations)
    val specks = remember {
        val count = 1500
        val rng = Random(77419L)
        object {
            val x = FloatArray(count) { rng.nextFloat() }
            val y = FloatArray(count) { rng.nextFloat() }
            val vx = FloatArray(count) { (rng.nextFloat() - 0.5f) * 0.045f }
            val vy = FloatArray(count) { (rng.nextFloat() - 0.5f) * 0.045f }
            val phase = FloatArray(count) { rng.nextFloat() * 6.28f }
            val speed = FloatArray(count) { 2.0f + rng.nextFloat() * 3.5f }
            val radiusDp = FloatArray(count) { 0.65f + rng.nextFloat() * 0.95f }
            val baseAlpha = FloatArray(count) { 0.32f + rng.nextFloat() * 0.62f }
            val silverShade = FloatArray(count) { 0.82f + rng.nextFloat() * 0.18f }
            val colorIdx = IntArray(count) { rng.nextInt(SharedRainbowDustBuffer.RAINBOW_COLORS.size) }
            val goldIdx = IntArray(count) { rng.nextInt(GOLD_SPARKLE_COLORS.size) }
            val isStar = BooleanArray(count) { rng.nextFloat() < 0.28f }
            val flareSeed = FloatArray(count) { rng.nextFloat() }
        }
    }

    val useRainbow = paletteMode.equals("rainbow", ignoreCase = true)
    val useGold = paletteMode.equals("gold", ignoreCase = true)

    Box(
        modifier = modifier
            .clipToBounds()
            .background(
                if (useGold) Color(0xFF1F1604).copy(alpha = 0.58f * fadeAlpha)
                else Color.Black.copy(alpha = 0.35f * fadeAlpha)
            )
            .onGloballyPositioned { coords ->
                runCatching {
                    val b = coords.boundsInWindow()
                    isOnScreen = b.width > 0f && b.height > 0f &&
                        b.right > 0f && b.left < viewportW &&
                        b.bottom > 0f && b.top < viewportH
                }
            }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val w = size.width
            val h = size.height
            if (w <= 1f || h <= 1f || fadeAlpha <= 0.01f) return@Canvas
            val t = localTime
            val total = specks.x.size
            val areaDp = (w / density) * (h / density)
            val rawCount = if (areaDp < 24000f) 420 else total
            val drawCount = (rawCount * gpuScale).toInt().coerceIn(120, total)
            for (i in 0 until drawCount) {
                val px = (((specks.x[i] + t * specks.vx[i]) % 1f) + 1f) % 1f * w
                val py = (((specks.y[i] + t * specks.vy[i]) % 1f) + 1f) % 1f * h
                val twinkle = 0.42f + 0.58f * sin(t * specks.speed[i] + specks.phase[i])
                val a = (specks.baseAlpha[i] * twinkle * fadeAlpha).coerceIn(0f, 0.98f)
                val isFlare = useGold && specks.flareSeed[i] > 0.85f && twinkle > 0.78f
                val color = when {
                    useRainbow -> SharedRainbowDustBuffer.RAINBOW_COLORS[specks.colorIdx[i]].copy(alpha = a)
                    useGold && isFlare -> Color(0xFFFFFCE6).copy(alpha = a)
                    useGold -> GOLD_SPARKLE_COLORS[specks.goldIdx[i]].copy(alpha = a)
                    else -> {
                        val s = specks.silverShade[i]
                        Color(red = s * 0.96f, green = s * 0.98f, blue = s, alpha = a)
                    }
                }
                val r = specks.radiusDp[i] * density
                if (isFlare) {
                    drawCircle(
                        color = Color(0xFFFFD700).copy(alpha = (a * 0.35f).coerceIn(0f, 0.45f)),
                        radius = r * 2.4f,
                        center = Offset(px, py)
                    )
                }
                if (useGold && specks.isStar[i]) {
                    SharedRainbowDustBuffer.draw4PointStar(
                        drawScope = this,
                        path = starPath,
                        cx = px,
                        cy = py,
                        outerR = r * 1.65f,
                        color = color
                    )
                } else {
                    drawCircle(
                        color = color,
                        radius = r,
                        center = Offset(px, py)
                    )
                }
            }
        }
    }
}

/**
 * Telegram-style shiny Gold Spoiler wrapper for chat text, photos, and videos.
 * Hides content behind animated shimmering gold stars until tapped, blowing particles outward on reveal.
 */
@Composable
fun GoldSpoilerRevealerBox(
    isSpoiler: Boolean,
    isRevealed: Boolean,
    onReveal: () -> Unit,
    modifier: Modifier = Modifier,
    isTextContent: Boolean = false,
    content: @Composable BoxScope.() -> Unit
) {
    if (!isSpoiler) {
        Box(modifier = modifier, content = content)
        return
    }
    val overlayAlpha by animateFloatAsState(
        targetValue = if (isRevealed) 0f else 1f,
        animationSpec = tween(durationMillis = 420),
        label = "gold_spoiler_fade"
    )
    val burstScale by animateFloatAsState(
        targetValue = if (isRevealed) 1.32f else 1f,
        animationSpec = tween(durationMillis = 420),
        label = "gold_spoiler_burst"
    )
    val spoilerContext = LocalContext.current
    val useHardwareBlur = remember(spoilerContext) {
        com.example.utils.DevicePerformanceManager.supportsHardwareBlur(spoilerContext)
    }
    Box(modifier = modifier) {
        Box(
            modifier = Modifier
                .then(
                    if (!isRevealed && useHardwareBlur) {
                        Modifier.blur(if (isTextContent) 10.dp else 18.dp)
                    } else {
                        Modifier
                    }
                )
                .graphicsLayer {
                    alpha = if (!isRevealed) (if (isTextContent) 0.04f else if (!useHardwareBlur) 0.25f else 1f) else 1f
                },
            content = content
        )
        if (overlayAlpha > 0.01f) {
            TelegramSpoilerParticlesOverlay(
                modifier = Modifier
                    .matchParentSize()
                    .graphicsLayer {
                        scaleX = burstScale
                        scaleY = burstScale
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) {
                        onReveal()
                    },
                fadeAlpha = overlayAlpha,
                paletteMode = "gold"
            )
        }
    }
}
