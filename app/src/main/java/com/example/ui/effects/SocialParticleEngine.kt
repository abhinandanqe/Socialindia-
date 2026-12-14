package com.example.ui.effects

import android.content.Context
import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.random.Random
import kotlinx.coroutines.launch

/**
 * Shared single-pass GPU Canvas Particle Engine.
 * - Fixed typed primitive arrays (0 per-particle allocations during animation).
 * - Global cap of 5,000 live particles across dissolve/spoiler bursts.
 * - Idle / background safe: runs 60fps frame loop only while activeCount > 0 & lifecycle resumed.
 */
object GlobalParticleEngine {
    const val MAX_PARTICLES = 5000
    const val MAX_DUST_SAMPLES_PER_ITEM = 4000

    private val px = FloatArray(MAX_PARTICLES)
    private val py = FloatArray(MAX_PARTICLES)
    private val pvx = FloatArray(MAX_PARTICLES)
    private val pvy = FloatArray(MAX_PARTICLES)
    private val pSize = FloatArray(MAX_PARTICLES)
    private val pColor = IntArray(MAX_PARTICLES)
    private val pDelay = FloatArray(MAX_PARTICLES)
    private val pAge = FloatArray(MAX_PARTICLES)
    private val pLife = FloatArray(MAX_PARTICLES)
    private val pPhase = FloatArray(MAX_PARTICLES)
    private val pDrag = FloatArray(MAX_PARTICLES)

    @Volatile
    var activeCount: Int = 0
        private set

    var hasActiveParticles by mutableStateOf(false)
        private set

    var frameTick by mutableLongStateOf(0L)
        private set

    fun isReduceMotionEnabled(context: Context): Boolean {
        return try {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1.0f
            ) == 0f
        } catch (_: Throwable) {
            false
        }
    }

    /**
     * Samples non-transparent pixels from [bitmap] (every 2-3 px, capped to keep total <= 4,000)
     * and emits a Telegram-style left-to-right sweeping dust cloud across [boundsInRoot].
     */
    @Synchronized
    fun emitDustDissolve(
        bitmap: ImageBitmap?,
        boundsInRoot: Rect,
        density: Float,
        staggerDelayMs: Long = 0L,
        fallbackArgb: Int = 0xFF5B7FFF.toInt()
    ) {
        if (boundsInRoot.width <= 2f || boundsInRoot.height <= 2f) return
        val budget = (MAX_PARTICLES - activeCount).coerceAtMost(MAX_DUST_SAMPLES_PER_ITEM)
        if (budget <= 0) return

        val baseDelay = (staggerDelayMs.coerceAtLeast(0L)) / 1000f
        val rng = Random(System.nanoTime())

        if (bitmap != null) {
            val bmp: Bitmap = try {
                bitmap.asAndroidBitmap()
            } catch (_: Throwable) {
                null
            } ?: return emitFallbackBoxDust(boundsInRoot, density, baseDelay, fallbackArgb, budget, rng)

            val w = bmp.width
            val h = bmp.height
            if (w <= 0 || h <= 0) return

            // Downsample before getPixels to avoid multi-megabyte temporary IntArray allocations on RAM-tight phones
            val maxSampleSide = 180
            val needsScale = w > maxSampleSide || h > maxSampleSide
            val sampleBmp = if (needsScale) {
                val scale = maxSampleSide.toFloat() / max(w, h).toFloat()
                val sw = (w * scale).toInt().coerceAtLeast(16)
                val sh = (h * scale).toInt().coerceAtLeast(16)
                runCatching { Bitmap.createScaledBitmap(bmp, sw, sh, false) }.getOrNull() ?: bmp
            } else {
                bmp
            }
            val sw = sampleBmp.width
            val sh = sampleBmp.height
            val rawArea = sw.toLong() * sh.toLong()
            val step = max(2, sqrt(rawArea.toDouble() / budget.toDouble()).toInt()).coerceAtLeast(2)
            val pixels = IntArray(sw * sh)
            try {
                sampleBmp.getPixels(pixels, 0, sw, 0, 0, sw, sh)
            } catch (_: Throwable) {
                if (sampleBmp !== bmp) runCatching { sampleBmp.recycle() }
                return emitFallbackBoxDust(boundsInRoot, density, baseDelay, fallbackArgb, budget, rng)
            } finally {
                if (sampleBmp !== bmp) runCatching { sampleBmp.recycle() }
            }

            val scaleX = boundsInRoot.width / sw.toFloat()
            val scaleY = boundsInRoot.height / sh.toFloat()
            var spawned = 0

            var y = 0
            while (y < sh && activeCount < MAX_PARTICLES && spawned < budget) {
                var x = 0
                while (x < sw && activeCount < MAX_PARTICLES && spawned < budget) {
                    val argb = pixels[y * sw + x]
                    val a = (argb ushr 24) and 0xFF
                    if (a >= 36) {
                        val normX = (x.toFloat() / sw.toFloat()).coerceIn(0f, 1f)
                        val idx = activeCount++
                        px[idx] = boundsInRoot.left + x * scaleX + (rng.nextFloat() - 0.5f) * density
                        py[idx] = boundsInRoot.top + y * scaleY + (rng.nextFloat() - 0.5f) * density
                        // Drift right and slightly downward with organic variation
                        pvx[idx] = (85f + normX * 95f + rng.nextFloat() * 145f) * density
                        pvy[idx] = (14f + (rng.nextFloat() - 0.32f) * 85f) * density
                        pSize[idx] = (1.5f + rng.nextFloat() * 1.0f) * density
                        pColor[idx] = argb
                        // Left-to-right ~400ms sweep + tiny jitter
                        pDelay[idx] = baseDelay + normX * 0.40f + rng.nextFloat() * 0.055f
                        pAge[idx] = 0f
                        pLife[idx] = 0.85f + rng.nextFloat() * 0.35f
                        pPhase[idx] = rng.nextFloat() * (2f * PI.toFloat())
                        pDrag[idx] = 0.965f + rng.nextFloat() * 0.02f
                        spawned++
                    }
                    x += step
                }
                y += step
            }
            if (spawned == 0) {
                emitFallbackBoxDust(boundsInRoot, density, baseDelay, fallbackArgb, budget.coerceAtMost(420), rng)
            }
        } else {
            emitFallbackBoxDust(boundsInRoot, density, baseDelay, fallbackArgb, budget.coerceAtMost(420), rng)
        }
        hasActiveParticles = activeCount > 0
    }

    private fun emitFallbackBoxDust(
        bounds: Rect,
        density: Float,
        baseDelay: Float,
        fallbackArgb: Int,
        maxCount: Int,
        rng: Random
    ) {
        val count = maxCount.coerceIn(60, 480)
        for (i in 0 until count) {
            if (activeCount >= MAX_PARTICLES) break
            val normX = rng.nextFloat()
            val normY = rng.nextFloat()
            val idx = activeCount++
            px[idx] = bounds.left + normX * bounds.width
            py[idx] = bounds.top + normY * bounds.height
            pvx[idx] = (95f + rng.nextFloat() * 135f) * density
            pvy[idx] = (16f + (rng.nextFloat() - 0.3f) * 80f) * density
            pSize[idx] = (1.6f + rng.nextFloat() * 0.9f) * density
            pColor[idx] = fallbackArgb
            pDelay[idx] = baseDelay + normX * 0.40f + rng.nextFloat() * 0.05f
            pAge[idx] = 0f
            pLife[idx] = 0.85f + rng.nextFloat() * 0.35f
            pPhase[idx] = rng.nextFloat() * (2f * PI.toFloat())
            pDrag[idx] = 0.97f
        }
        hasActiveParticles = activeCount > 0
    }

    /**
     * Outward radial burst when revealing locked/spoiler content (~500 ms).
     */
    @Synchronized
    fun emitSpoilerUnlockBurst(
        originInRoot: Offset,
        boundsInRoot: Rect,
        density: Float,
        rainbowMode: Boolean
    ) {
        val budget = (MAX_PARTICLES - activeCount).coerceAtMost(480)
        if (budget <= 0) return
        val rng = Random(System.nanoTime())
        val cx = originInRoot.x.coerceIn(boundsInRoot.left, boundsInRoot.right)
        val cy = originInRoot.y.coerceIn(boundsInRoot.top, boundsInRoot.bottom)
        val colors = if (rainbowMode) {
            intArrayOf(
                0xFFFF3B30.toInt(), 0xFFFF9500.toInt(), 0xFFFFD60A.toInt(),
                0xFF34C759.toInt(), 0xFF0A84FF.toInt(), 0xFF5E5CE6.toInt(), 0xFFBF5AF2.toInt()
            )
        } else {
            intArrayOf(0xFFFFFFFF.toInt(), 0xFFE2E8F0.toInt(), 0xFFCBD5E1.toInt(), 0xFFF8FAFC.toInt())
        }
        for (i in 0 until budget) {
            if (activeCount >= MAX_PARTICLES) break
            val sx = boundsInRoot.left + rng.nextFloat() * boundsInRoot.width
            val sy = boundsInRoot.top + rng.nextFloat() * boundsInRoot.height
            val dx = sx - cx
            val dy = sy - cy
            val dist = sqrt(dx * dx + dy * dy).coerceAtLeast(8f)
            val ux = dx / dist
            val uy = dy / dist
            val speed = (160f + rng.nextFloat() * 280f) * density
            val idx = activeCount++
            px[idx] = sx
            py[idx] = sy
            pvx[idx] = ux * speed + (rng.nextFloat() - 0.5f) * 60f * density
            pvy[idx] = uy * speed + (rng.nextFloat() - 0.5f) * 60f * density
            pSize[idx] = (1.6f + rng.nextFloat() * 1.4f) * density
            pColor[idx] = colors[i % colors.size]
            pDelay[idx] = 0f
            pAge[idx] = 0f
            pLife[idx] = 0.42f + rng.nextFloat() * 0.14f
            pPhase[idx] = rng.nextFloat() * 6.28f
            pDrag[idx] = 0.94f
        }
        hasActiveParticles = activeCount > 0
    }

    @Synchronized
    internal fun step(dtSec: Float) {
        if (activeCount <= 0) {
            hasActiveParticles = false
            return
        }
        val clampedDt = dtSec.coerceIn(0.001f, 0.05f)
        val dragStep = clampedDt * 60f
        var i = 0
        while (i < activeCount) {
            val d = pDelay[i]
            if (d > 0f) {
                pDelay[i] = d - clampedDt
                i++
                continue
            }
            val newAge = pAge[i] + clampedDt
            val life = pLife[i]
            if (newAge >= life) {
                // O(1) swap-remove
                val last = activeCount - 1
                if (i != last) {
                    px[i] = px[last]
                    py[i] = py[last]
                    pvx[i] = pvx[last]
                    pvy[i] = pvy[last]
                    pSize[i] = pSize[last]
                    pColor[i] = pColor[last]
                    pDelay[i] = pDelay[last]
                    pAge[i] = pAge[last]
                    pLife[i] = pLife[last]
                    pPhase[i] = pPhase[last]
                    pDrag[i] = pDrag[last]
                }
                activeCount--
                continue
            }
            pAge[i] = newAge
            val dragFactor = pDrag[i]
            val sway = sin(newAge * 7.5f + pPhase[i]) * 26f
            val liftNoise = cos(newAge * 5.2f + pPhase[i]) * 18f
            pvx[i] *= dragFactor
            pvy[i] = pvy[i] * dragFactor + 18f * clampedDt
            px[i] += (pvx[i] + sway) * clampedDt
            py[i] += (pvy[i] + liftNoise) * clampedDt
            if (dragStep > 1.5f) {
                pvx[i] *= 0.985f
            }
            i++
        }
        hasActiveParticles = activeCount > 0
        frameTick++
    }

    @Synchronized
    internal fun drawInto(drawScope: androidx.compose.ui.graphics.drawscope.DrawScope) {
        val count = activeCount
        if (count <= 0) return
        for (i in 0 until count) {
            val delayLeft = pDelay[i]
            val age = pAge[i]
            val life = pLife[i].coerceAtLeast(0.05f)
            val progress = if (delayLeft > 0f) 0f else (age / life).coerceIn(0f, 1f)
            val fade = 1f - progress
            if (fade <= 0.01f) continue
            val rawArgb = pColor[i]
            val baseAlpha = ((rawArgb ushr 24) and 0xFF) / 255f
            val finalAlpha = (baseAlpha * fade * fade).coerceIn(0f, 1f)
            val radius = (pSize[i] * 0.5f * (0.35f + 0.65f * fade)).coerceAtLeast(0.4f)
            val color = Color(
                red = ((rawArgb ushr 16) and 0xFF) / 255f,
                green = ((rawArgb ushr 8) and 0xFF) / 255f,
                blue = (rawArgb and 0xFF) / 255f,
                alpha = finalAlpha
            )
            drawScope.drawCircle(
                color = color,
                radius = radius,
                center = Offset(px[i], py[i])
            )
        }
    }
}

/**
 * Mount once at the root above nav, sheets and UI overlays.
 * Non-interactive pass-through Canvas; completely idle (0 draw calls, 0 frame callbacks) when inactive or backgrounded.
 */
@Composable
fun GlobalParticleOverlay(modifier: Modifier = Modifier) {
    val lifecycleOwner = LocalLifecycleOwner.current
    var isForeground by remember { mutableStateOf(true) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isForeground = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isForeground = false
                else -> {}
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isActive = GlobalParticleEngine.hasActiveParticles && isForeground
    LaunchedEffect(isActive) {
        if (!isActive) return@LaunchedEffect
        var lastNanos = 0L
        while (GlobalParticleEngine.hasActiveParticles && isForeground) {
            withFrameNanos { frameNanos ->
                val dt = if (lastNanos == 0L) 0.016f else (frameNanos - lastNanos) / 1_000_000_000f
                lastNanos = frameNanos
                GlobalParticleEngine.step(dt)
            }
        }
    }

    if (GlobalParticleEngine.hasActiveParticles) {
        Canvas(modifier = modifier.fillMaxSize()) {
            // Read tick so Compose invalidates only while active
            @Suppress("UNUSED_VARIABLE")
            val tick = GlobalParticleEngine.frameTick
            GlobalParticleEngine.drawInto(this)
        }
    }
}

/**
 * Wraps a deletable row (chat message bubble, inbox conversation, call log entry) so calling
 * [DustDissolveScope.dissolve] captures a sharp GraphicsLayer bitmap, hides the content, triggers a light haptic,
 * and explodes the pixels into the global Particle Engine (or performs a 200ms fade under reduce-motion).
 */
class DustDissolveHandle internal constructor(
    internal val graphicsLayer: GraphicsLayer,
    internal val getBounds: () -> Rect,
    internal val triggerReduceFade: () -> Unit,
    internal val onHideInstant: () -> Unit,
    internal val density: Float,
    internal val reduceMotion: Boolean,
    internal val haptic: androidx.compose.ui.hapticfeedback.HapticFeedback
) {
    suspend fun dissolve(staggerDelayMs: Long = 0L, fallbackArgb: Int = 0xFF5B7FFF.toInt()) {
        runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
        if (reduceMotion) {
            triggerReduceFade()
            return
        }
        val bitmap = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
        val bounds = getBounds()
        onHideInstant()
        GlobalParticleEngine.emitDustDissolve(
            bitmap = bitmap,
            boundsInRoot = bounds,
            density = density,
            staggerDelayMs = staggerDelayMs,
            fallbackArgb = fallbackArgb
        )
    }
}

@Composable
fun DustDissolveContainer(
    isDissolving: Boolean,
    staggerDelayMs: Long = 0L,
    fallbackArgb: Int = 0xFF5B7FFF.toInt(),
    onDissolveAnimationStarted: () -> Unit = {},
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val density = LocalDensity.current.density
    val haptic = LocalHapticFeedback.current
    val graphicsLayer = rememberGraphicsLayer()
    var boundsInRoot by remember { mutableStateOf(Rect.Zero) }
    var hiddenForDust by remember { mutableStateOf(false) }
    var reduceMotionFade by remember { mutableStateOf(false) }
    val reduceMotion = remember(context) { GlobalParticleEngine.isReduceMotionEnabled(context) }

    val contentAlpha by animateFloatAsState(
        targetValue = when {
            reduceMotionFade -> 0f
            hiddenForDust -> 0f
            else -> 1f
        },
        animationSpec = if (reduceMotionFade) tween(200) else tween(1),
        label = "dust_fade"
    )

    LaunchedEffect(isDissolving) {
        if (isDissolving && !hiddenForDust && !reduceMotionFade) {
            runCatching { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
            if (reduceMotion) {
                reduceMotionFade = true
                onDissolveAnimationStarted()
            } else {
                val bmp = runCatching { graphicsLayer.toImageBitmap() }.getOrNull()
                hiddenForDust = true
                onDissolveAnimationStarted()
                GlobalParticleEngine.emitDustDissolve(
                    bitmap = bmp,
                    boundsInRoot = boundsInRoot,
                    density = density,
                    staggerDelayMs = staggerDelayMs,
                    fallbackArgb = fallbackArgb
                )
            }
        } else if (!isDissolving) {
            hiddenForDust = false
            reduceMotionFade = false
        }
    }

    Box(
        modifier = Modifier
            .onGloballyPositioned { coords ->
                runCatching { boundsInRoot = coords.boundsInRoot() }
            }
            .drawWithContent {
                graphicsLayer.record {
                    this@drawWithContent.drawContent()
                }
                drawLayer(graphicsLayer)
            }
            .graphicsLayer { alpha = contentAlpha }
    ) {
        content()
    }
}
