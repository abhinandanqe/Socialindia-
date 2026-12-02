package com.example.ui.filters

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import android.media.ExifInterface
import android.net.Uri
import androidx.annotation.OptIn
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import com.example.ui.editor.ColorAdjustments
import com.example.ui.editor.EDITOR_FILTER_PRESETS
import com.example.ui.editor.EditorFilterPreset
import com.example.ui.editor.buildCombinedAndroidColorMatrix
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

enum class Face3DMaskType(val label: String, val emoji: String) {
    NONE("None", "✨"),
    GOLDEN_CROWN("3D Crown", "👑"),
    NEON_VISOR("3D Cyber Visor", "🕶️"),
    PUPPY_EARS("3D Puppy", "🐶"),
    BUNNY_EARS("3D Bunny", "🐰"),
    DEVIL_HORNS("3D Devil", "😈"),
    ANGEL_HALO("3D Angel Halo", "😇"),
    ANIME_BLUSH_HEARTS("3D Blush", "🌸"),
    LASER_EYES("3D Laser Eyes", "⚡"),
    BUTTERFLY_HALO("3D Butterflies", "🦋"),
    ASTRONAUT_HUD("3D Space HUD", "🚀"),
    HOLI_AURA("3D Holi Glow", "🎨"),
    MAHARAJ_PAGDI("3D Royal Crown", "🪩"),
    FIRE_EYES("3D Fire Gaze", "🔥"),
    CYBER_ANIME_MASK("3D Holo Frame", "💠")
}

enum class Particle3DFxType(val label: String, val emoji: String) {
    NONE("Clear", "🚫"),
    GOLD_SPARKLES("3D Sparkles", "✨"),
    SAKURA_PETALS("3D Petals", "🌸"),
    SNOWFALL("3D Snow", "❄️"),
    NEON_RAIN("Neon Matrix", "💜"),
    FLOATING_HEARTS("3D Hearts", "❤️"),
    STARFIELD_WARP("3D Warp", "🌌"),
    CYBER_SCANLINES("Cyber HUD", "🤖"),
    RGB_PRISM_GLOW("3D Prism", "🌈"),
    FESTIVAL_CONFETTI("3D Confetti", "🎉")
}

data class Snapchat3DLensPreset(
    val id: String,
    val name: String,
    val emoji: String,
    val accentColorHex: Long,
    val maskType: Face3DMaskType,
    val particleFx: Particle3DFxType,
    val colorPresetId: String = "normal",
    val beautySmooth: Float = 0.25f,
    val depthGlow: Float = 0.35f,
    val isCustom: Boolean = false
)

data class NormalizedFace3D(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val leftEyeX: Float,
    val leftEyeY: Float,
    val rightEyeX: Float,
    val rightEyeY: Float,
    val noseX: Float,
    val noseY: Float,
    val mouthX: Float,
    val mouthY: Float,
    val yawDeg: Float,
    val pitchDeg: Float,
    val rollDeg: Float,
    val smileProb: Float
)

val BUILTIN_3D_LENSES: List<Snapchat3DLensPreset> = listOf(
    Snapchat3DLensPreset("none", "Normal", "📷", 0xFF9E9E9E, Face3DMaskType.NONE, Particle3DFxType.NONE, "normal", 0f, 0f),
    Snapchat3DLensPreset("beauty_3d", "Beauty 3D", "✨", 0xFFFF80AB, Face3DMaskType.NONE, Particle3DFxType.GOLD_SPARKLES, "lark", 0.75f, 0.5f),
    Snapchat3DLensPreset("snap_puppy", "Puppy 3D", "🐶", 0xFFFFB74D, Face3DMaskType.PUPPY_EARS, Particle3DFxType.FLOATING_HEARTS, "juno", 0.4f, 0.35f),
    Snapchat3DLensPreset("snap_bunny", "Bunny AR", "🐰", 0xFFF48FB1, Face3DMaskType.BUNNY_EARS, Particle3DFxType.SAKURA_PETALS, "aden", 0.5f, 0.4f),
    Snapchat3DLensPreset("royal_crown", "3D Crown", "👑", 0xFFFFD54F, Face3DMaskType.GOLDEN_CROWN, Particle3DFxType.GOLD_SPARKLES, "delhi_gold", 0.45f, 0.55f),
    Snapchat3DLensPreset("cyber_visor", "Cyber 3D", "🕶️", 0xFF00E5FF, Face3DMaskType.NEON_VISOR, Particle3DFxType.CYBER_SCANLINES, "clarendon", 0.25f, 0.7f),
    Snapchat3DLensPreset("angel_halo", "Angel 3D", "😇", 0xFF81D4FA, Face3DMaskType.ANGEL_HALO, Particle3DFxType.SNOWFALL, "perpetua", 0.55f, 0.6f),
    Snapchat3DLensPreset("devil_neon", "Devil 3D", "😈", 0xFFFF1744, Face3DMaskType.DEVIL_HORNS, Particle3DFxType.RGB_PRISM_GLOW, "ludwig", 0.2f, 0.65f),
    Snapchat3DLensPreset("anime_kawaii", "Anime 3D", "🌸", 0xFFFF4081, Face3DMaskType.ANIME_BLUSH_HEARTS, Particle3DFxType.SAKURA_PETALS, "crema", 0.65f, 0.45f),
    Snapchat3DLensPreset("laser_hero", "Laser 3D", "⚡", 0xFFFFEA00, Face3DMaskType.LASER_EYES, Particle3DFxType.STARFIELD_WARP, "clarendon", 0.15f, 0.8f),
    Snapchat3DLensPreset("butterfly_3d", "Monarch 3D", "🦋", 0xFFE040FB, Face3DMaskType.BUTTERFLY_HALO, Particle3DFxType.GOLD_SPARKLES, "juno", 0.5f, 0.55f),
    Snapchat3DLensPreset("astro_hud", "Space AR", "🚀", 0xFF40C4FF, Face3DMaskType.ASTRONAUT_HUD, Particle3DFxType.STARFIELD_WARP, "moon", 0.1f, 0.75f),
    Snapchat3DLensPreset("holi_festival", "Holi 3D", "🎨", 0xFFFF6D00, Face3DMaskType.HOLI_AURA, Particle3DFxType.FESTIVAL_CONFETTI, "delhi_gold", 0.4f, 0.6f),
    Snapchat3DLensPreset("fire_gaze", "Fire Eyes", "🔥", 0xFFFF3D00, Face3DMaskType.FIRE_EYES, Particle3DFxType.NEON_RAIN, "reyes", 0.2f, 0.7f),
    Snapchat3DLensPreset("holo_cyber", "Holo Matrix", "💠", 0xFF7C4DFF, Face3DMaskType.CYBER_ANIME_MASK, Particle3DFxType.NEON_RAIN, "clarendon", 0.3f, 0.65f),
    Snapchat3DLensPreset("royal_fest", "Festive 3D", "🪩", 0xFFFFAB00, Face3DMaskType.MAHARAJ_PAGDI, Particle3DFxType.FESTIVAL_CONFETTI, "juno", 0.4f, 0.5f),
    Snapchat3DLensPreset("cpm35_film", "CPM35", "🎞️", 0xFFFFCC80, Face3DMaskType.NONE, Particle3DFxType.NONE, "crema", 0.35f, 0.25f),
    Snapchat3DLensPreset("bw_noir", "Black & White", "🖤", 0xFFE0E0E0, Face3DMaskType.NONE, Particle3DFxType.NONE, "moon", 0.25f, 0.3f),
    Snapchat3DLensPreset("bright_pop", "Bright", "☀️", 0xFFFFF59D, Face3DMaskType.NONE, Particle3DFxType.GOLD_SPARKLES, "lark", 0.55f, 0.35f),
    Snapchat3DLensPreset("bad_signal", "Bad Signal", "⚡", 0xFF536DFE, Face3DMaskType.NONE, Particle3DFxType.CYBER_SCANLINES, "clarendon", 0.1f, 0.7f),
    Snapchat3DLensPreset("dark_blur", "DARK BLUR", "🌑", 0xFF78909C, Face3DMaskType.NONE, Particle3DFxType.NONE, "gingham", 0.45f, 0.85f),
    Snapchat3DLensPreset("real_glitch", "Real Glitch", "🌩️", 0xFF00E5FF, Face3DMaskType.CYBER_ANIME_MASK, Particle3DFxType.RGB_PRISM_GLOW, "ludwig", 0.2f, 0.75f)
)

/**
 * Persistent local store for user-created unlimited 3D AR filters.
 */
object Snapchat3DFilterStore {
    private const val PREFS = "socialindia_3d_lenses"
    private const val KEY_CUSTOM = "custom_lenses_json"

    private val _allLensesFlow = MutableStateFlow(BUILTIN_3D_LENSES)
    val allLensesFlow: StateFlow<List<Snapchat3DLensPreset>> = _allLensesFlow.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val raw = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(KEY_CUSTOM, null)
            val custom = parseJson(raw)
            _allLensesFlow.value = BUILTIN_3D_LENSES + custom
            loaded = true
        }
    }

    fun saveCustomLens(context: Context, lens: Snapchat3DLensPreset) {
        ensureLoaded(context)
        val existingCustom = _allLensesFlow.value.filter { it.isCustom && it.id != lens.id }
        val updatedCustom = listOf(lens.copy(isCustom = true)) + existingCustom
        _allLensesFlow.value = BUILTIN_3D_LENSES + updatedCustom
        persistCustom(context, updatedCustom)
    }

    fun deleteCustomLens(context: Context, lensId: String) {
        ensureLoaded(context)
        val updatedCustom = _allLensesFlow.value.filter { it.isCustom && it.id != lensId }
        _allLensesFlow.value = BUILTIN_3D_LENSES + updatedCustom
        persistCustom(context, updatedCustom)
    }

    fun resolveColorPreset(colorPresetId: String): EditorFilterPreset {
        return EDITOR_FILTER_PRESETS.firstOrNull { it.id == colorPresetId } ?: EDITOR_FILTER_PRESETS.first()
    }

    private fun persistCustom(context: Context, custom: List<Snapchat3DLensPreset>) {
        try {
            val arr = JSONArray()
            custom.forEach { l ->
                arr.put(JSONObject().apply {
                    put("id", l.id)
                    put("name", l.name)
                    put("emoji", l.emoji)
                    put("accentColorHex", l.accentColorHex)
                    put("maskType", l.maskType.name)
                    put("particleFx", l.particleFx.name)
                    put("colorPresetId", l.colorPresetId)
                    put("beautySmooth", l.beautySmooth.toDouble())
                    put("depthGlow", l.depthGlow.toDouble())
                })
            }
            context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_CUSTOM, arr.toString())
                .apply()
        } catch (_: Exception) {}
    }

    private fun parseJson(raw: String?): List<Snapchat3DLensPreset> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val o = arr.optJSONObject(idx) ?: return@mapNotNull null
                val mask = runCatching { Face3DMaskType.valueOf(o.optString("maskType")) }.getOrDefault(Face3DMaskType.NONE)
                val fx = runCatching { Particle3DFxType.valueOf(o.optString("particleFx")) }.getOrDefault(Particle3DFxType.NONE)
                Snapchat3DLensPreset(
                    id = o.optString("id").ifBlank { "custom_$idx" },
                    name = o.optString("name").ifBlank { "My 3D Lens" },
                    emoji = o.optString("emoji").ifBlank { mask.emoji },
                    accentColorHex = o.optLong("accentColorHex", 0xFF00E5FF),
                    maskType = mask,
                    particleFx = fx,
                    colorPresetId = o.optString("colorPresetId", "normal"),
                    beautySmooth = o.optDouble("beautySmooth", 0.3).toFloat(),
                    depthGlow = o.optDouble("depthGlow", 0.4).toFloat(),
                    isCustom = true
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }
}

/**
 * Real-time Google ML Kit on-device 3D Face Landmark & Head Euler Pose Analyzer for CameraX.
 */
class Face3DAnalyzer(
    private val isFrontCamera: () -> Boolean,
    private val onFacesDetected: (List<NormalizedFace3D>) -> Unit
) : ImageAnalysis.Analyzer {

    private val options = FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
        .enableTracking()
        .build()

    private val detector = FaceDetection.getClient(options)

    @Volatile
    private var lastProcessedMs = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastProcessedMs < 65L) {
            imageProxy.close()
            return
        }
        val mediaImage = imageProxy.image
        if (mediaImage == null) {
            imageProxy.close()
            return
        }
        lastProcessedMs = now
        val rotation = imageProxy.imageInfo.rotationDegrees
        val rotated = rotation == 90 || rotation == 270
        val imgW = (if (rotated) imageProxy.height else imageProxy.width).toFloat().coerceAtLeast(1f)
        val imgH = (if (rotated) imageProxy.width else imageProxy.height).toFloat().coerceAtLeast(1f)
        val front = isFrontCamera()

        val inputImage = InputImage.fromMediaImage(mediaImage, rotation)
        detector.process(inputImage)
            .addOnSuccessListener { faces ->
                val mapped = faces.map { face -> face.toNormalized(imgW, imgH, front) }
                onFacesDetected(mapped)
            }
            .addOnCompleteListener {
                imageProxy.close()
            }
    }

    fun close() {
        try {
            detector.close()
        } catch (_: Exception) {}
    }
}

private fun Face.toNormalized(imgW: Float, imgH: Float, mirrorX: Boolean): NormalizedFace3D {
    fun nx(x: Float): Float {
        val norm = (x / imgW).coerceIn(0f, 1f)
        return if (mirrorX) 1f - norm else norm
    }
    fun ny(y: Float): Float = (y / imgH).coerceIn(0f, 1f)

    val b = boundingBox
    val cx = nx(b.exactCenterX())
    val cy = ny(b.exactCenterY())
    val w = (b.width() / imgW).coerceIn(0.08f, 1f)
    val h = (b.height() / imgH).coerceIn(0.08f, 1f)

    val lEye = getLandmark(FaceLandmark.LEFT_EYE)?.position
    val rEye = getLandmark(FaceLandmark.RIGHT_EYE)?.position
    val nose = getLandmark(FaceLandmark.NOSE_BASE)?.position
    val mouth = getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position

    val eyeL = if (lEye != null) nx(lEye.x) to ny(lEye.y) else (cx - w * 0.22f) to (cy - h * 0.12f)
    val eyeR = if (rEye != null) nx(rEye.x) to ny(rEye.y) else (cx + w * 0.22f) to (cy - h * 0.12f)
    val noseP = if (nose != null) nx(nose.x) to ny(nose.y) else cx to (cy + h * 0.04f)
    val mouthP = if (mouth != null) nx(mouth.x) to ny(mouth.y) else cx to (cy + h * 0.25f)

    return NormalizedFace3D(
        centerX = cx,
        centerY = cy,
        width = w,
        height = h,
        leftEyeX = minOf(eyeL.first, eyeR.first),
        leftEyeY = if (eyeL.first <= eyeR.first) eyeL.second else eyeR.second,
        rightEyeX = maxOf(eyeL.first, eyeR.first),
        rightEyeY = if (eyeL.first <= eyeR.first) eyeR.second else eyeL.second,
        noseX = noseP.first,
        noseY = noseP.second,
        mouthX = mouthP.first,
        mouthY = mouthP.second,
        yawDeg = if (mirrorX) -headEulerAngleY else headEulerAngleY,
        pitchDeg = headEulerAngleX,
        rollDeg = if (mirrorX) -headEulerAngleZ else headEulerAngleZ,
        smileProb = smilingProbability ?: 0f
    )
}

/**
 * Full-screen Compose AR Canvas overlay rendering color tint wash, 3D atmospheric particle FX,
 * beauty glow, and head-pose-tracked 3D AR face masks.
 */
@Composable
fun Snapchat3DFilterOverlay(
    lens: Snapchat3DLensPreset,
    faces: List<NormalizedFace3D>,
    modifier: Modifier = Modifier
) {
    val colorPreset = remember(lens.colorPresetId) { Snapchat3DFilterStore.resolveColorPreset(lens.colorPresetId) }
    val transition = rememberInfiniteTransition(label = "3dlens")
    val animPhase by transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(tween(4200, easing = LinearEasing), RepeatMode.Restart),
        label = "phase"
    )
    val pulse by transition.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(1100, easing = LinearEasing), RepeatMode.Reverse),
        label = "pulse"
    )

    ComposeCanvas(modifier = modifier) {
        val w = size.width
        val h = size.height

        // 1. Color LUT tint wash + soft Beauty glow
        if (colorPreset.tintAlpha > 0f) {
            drawRect(color = colorPreset.tintColor.copy(alpha = colorPreset.tintAlpha))
        }
        if (lens.beautySmooth > 0.05f) {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFFFE6EE).copy(alpha = lens.beautySmooth * 0.12f),
                        Color.Transparent
                    ),
                    center = Offset(w * 0.5f, h * 0.44f),
                    radius = maxOf(w, h) * 0.55f
                )
            )
        }
        if (lens.depthGlow > 0.05f && lens.id != "none") {
            drawRect(
                brush = Brush.radialGradient(
                    colors = listOf(Color.Transparent, Color(lens.accentColorHex).copy(alpha = lens.depthGlow * 0.16f)),
                    center = Offset(w * 0.5f, h * 0.5f),
                    radius = maxOf(w, h) * 0.72f
                )
            )
        }

        // 2. 3D Particle FX Layer
        draw3DParticles(lens.particleFx, w, h, animPhase, Color(lens.accentColorHex))

        // 3. 3D AR Face Props anchored per detected face (or center silhouette preview hint if mask selected without face)
        if (lens.maskType != Face3DMaskType.NONE) {
            if (faces.isNotEmpty()) {
                faces.forEach { f ->
                    drawTracked3DFaceMask(lens.maskType, f, w, h, animPhase, pulse, Color(lens.accentColorHex))
                }
            } else {
                val fallbackFace = NormalizedFace3D(
                    centerX = 0.5f, centerY = 0.45f,
                    width = 0.44f, height = 0.34f,
                    leftEyeX = 0.40f, leftEyeY = 0.41f,
                    rightEyeX = 0.60f, rightEyeY = 0.41f,
                    noseX = 0.50f, noseY = 0.47f,
                    mouthX = 0.50f, mouthY = 0.55f,
                    yawDeg = sin(animPhase * 6.28f) * 8f,
                    pitchDeg = 0f,
                    rollDeg = 0f,
                    smileProb = 0.7f
                )
                drawTracked3DFaceMask(lens.maskType, fallbackFace, w, h, animPhase, pulse, Color(lens.accentColorHex))
            }
        }
    }
}
private fun DrawScope.draw3DParticles(
    fx: Particle3DFxType,
    w: Float,
    h: Float,
    phase: Float,
    accent: Color
) {
    if (fx == Particle3DFxType.NONE) return
    when (fx) {
        Particle3DFxType.CYBER_SCANLINES -> {
            val step = 18.dp.toPx()
            var y = (phase * step) % step
            while (y < h) {
                drawLine(accent.copy(alpha = 0.12f), Offset(0f, y), Offset(w, y), strokeWidth = 1.dp.toPx())
                y += step
            }
            drawRoundRect(
                color = accent.copy(alpha = 0.55f),
                topLeft = Offset(16.dp.toPx(), 78.dp.toPx()),
                size = Size(w - 32.dp.toPx(), h - 180.dp.toPx()),
                cornerRadius = CornerRadius(24.dp.toPx()),
                style = Stroke(width = 2.dp.toPx())
            )
        }
        Particle3DFxType.RGB_PRISM_GLOW -> {
            drawRect(
                brush = Brush.linearGradient(
                    colors = listOf(
                        Color(0x33FF0080),
                        Color(0x2200E5FF),
                        Color(0x33FFD600)
                    ),
                    start = Offset(w * phase, 0f),
                    end = Offset(w * (1f - phase), h)
                )
            )
        }
        else -> {
            val count = 22
            for (i in 0 until count) {
                val seed = (i * 0.6180339f) % 1f
                val depth = 0.45f + (i % 4) * 0.22f
                val px = ((seed + sin(phase * 6.28f + i) * 0.04f) * w).coerceIn(0f, w)
                val py = (((phase * depth + seed * 1.7f) % 1f) * h)
                val r = (4f + (i % 5) * 2.5f) * depth.dp.toPx() / 2f
                val pColor = when (fx) {
                    Particle3DFxType.GOLD_SPARKLES -> if (i % 2 == 0) Color(0xFFFFE57F) else Color(0xFFFFFFFF)
                    Particle3DFxType.SAKURA_PETALS -> if (i % 2 == 0) Color(0xFFFFB7C5) else Color(0xFFFF80AB)
                    Particle3DFxType.SNOWFALL -> Color.White.copy(alpha = 0.85f)
                    Particle3DFxType.NEON_RAIN -> if (i % 2 == 0) Color(0xFF00E5FF) else Color(0xFFE040FB)
                    Particle3DFxType.FLOATING_HEARTS -> if (i % 2 == 0) Color(0xFFFF1744) else Color(0xFFFF80AB)
                    Particle3DFxType.STARFIELD_WARP -> Color(0xFF80D8FF)
                    Particle3DFxType.FESTIVAL_CONFETTI -> listOf(
                        Color(0xFFFF1744), Color(0xFFFFEA00), Color(0xFF00E676), Color(0xFF00B0FF), Color(0xFFD500F9)
                    )[i % 5]
                    else -> accent
                }
                if (fx == Particle3DFxType.NEON_RAIN) {
                    drawLine(pColor.copy(alpha = 0.7f), Offset(px, py), Offset(px, py + r * 3.5f), strokeWidth = 2.dp.toPx(), cap = StrokeCap.Round)
                } else {
                    drawCircle(color = pColor.copy(alpha = 0.78f), radius = r, center = Offset(px, py))
                }
            }
        }
    }
}
private fun DrawScope.drawTracked3DFaceMask(
    mask: Face3DMaskType,
    face: NormalizedFace3D,
    w: Float,
    h: Float,
    phase: Float,
    pulse: Float,
    accent: Color
) {
    val cx = face.centerX * w
    val cy = face.centerY * h
    val fw = face.width * w
    val fh = face.height * h
    val lEye = Offset(face.leftEyeX * w, face.leftEyeY * h)
    val rEye = Offset(face.rightEyeX * w, face.rightEyeY * h)
    val eyeMid = Offset((lEye.x + rEye.x) / 2f, (lEye.y + rEye.y) / 2f)
    val eyeSpan = kotlin.math.abs(rEye.x - lEye.x).coerceAtLeast(fw * 0.34f)
    val yawShift = (face.yawDeg / 45f) * fw * 0.14f
    val forehead = Offset(cx + yawShift, cy - fh * 0.56f)

    rotate(degrees = face.rollDeg, pivot = Offset(cx, cy)) {
        when (mask) {
            Face3DMaskType.GOLDEN_CROWN, Face3DMaskType.MAHARAJ_PAGDI -> {
                val cw = fw * 0.85f
                val ch = fh * 0.34f
                val baseY = forehead.y + ch * 0.25f
                val gold = if (mask == Face3DMaskType.MAHARAJ_PAGDI) Color(0xFFFF6D00) else Color(0xFFFFD54F)
                val crownPath = androidx.compose.ui.graphics.Path().apply {
                    moveTo(forehead.x - cw / 2f, baseY)
                    lineTo(forehead.x - cw * 0.44f, baseY - ch * 0.72f)
                    lineTo(forehead.x - cw * 0.18f, baseY - ch * 0.35f)
                    lineTo(forehead.x, baseY - ch)
                    lineTo(forehead.x + cw * 0.18f, baseY - ch * 0.35f)
                    lineTo(forehead.x + cw * 0.44f, baseY - ch * 0.72f)
                    lineTo(forehead.x + cw / 2f, baseY)
                    close()
                }
                drawPath(crownPath, brush = Brush.verticalGradient(listOf(Color(0xFFFFF59D), gold, Color(0xFFFF8F00))))
                drawPath(crownPath, color = Color.White.copy(alpha = 0.75f), style = Stroke(2.dp.toPx()))
                // Orbiting 3D jewel
                drawCircle(Color(0xFFE040FB), radius = 6.dp.toPx() * pulse, center = Offset(forehead.x, baseY - ch * 0.45f))
            }
            Face3DMaskType.NEON_VISOR -> {
                val vw = eyeSpan * 1.75f
                val vh = fw * 0.24f
                drawRoundRect(
                    brush = Brush.linearGradient(listOf(Color(0xCC00E5FF), Color(0xCCD500F9))),
                    topLeft = Offset(eyeMid.x - vw / 2f, eyeMid.y - vh / 2f),
                    size = Size(vw, vh),
                    cornerRadius = CornerRadius(14.dp.toPx())
                )
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(eyeMid.x - vw / 2f, eyeMid.y - vh / 2f),
                    size = Size(vw, vh),
                    cornerRadius = CornerRadius(14.dp.toPx()),
                    style = Stroke(2.5.dp.toPx())
                )
            }
            Face3DMaskType.PUPPY_EARS -> {
                val earOffset = fw * 0.42f
                val earY = cy - fh * 0.38f
                listOf(-1f, 1f).forEach { dir ->
                    drawOval(
                        brush = Brush.verticalGradient(listOf(Color(0xFF8D6E63), Color(0xFF4E342E))),
                        topLeft = Offset(cx + dir * earOffset - fw * 0.16f, earY - fh * 0.12f),
                        size = Size(fw * 0.32f, fh * 0.44f)
                    )
                }
                // 3D Puppy Nose
                val nosePos = Offset(face.noseX * w, face.noseY * h)
                drawOval(
                    color = Color(0xFF212121),
                    topLeft = Offset(nosePos.x - fw * 0.10f, nosePos.y - fh * 0.06f),
                    size = Size(fw * 0.20f, fh * 0.12f)
                )
                drawCircle(Color.White.copy(alpha = 0.7f), radius = 3.dp.toPx(), center = Offset(nosePos.x - 4f, nosePos.y - 4f))
            }
            Face3DMaskType.BUNNY_EARS -> {
                val earSpan = fw * 0.28f
                listOf(-1f, 1f).forEach { dir ->
                    drawOval(
                        color = Color.White,
                        topLeft = Offset(forehead.x + dir * earSpan - fw * 0.11f, forehead.y - fh * 0.56f),
                        size = Size(fw * 0.22f, fh * 0.56f)
                    )
                    drawOval(
                        color = Color(0xFFFF80AB),
                        topLeft = Offset(forehead.x + dir * earSpan - fw * 0.06f, forehead.y - fh * 0.48f),
                        size = Size(fw * 0.12f, fh * 0.40f)
                    )
                }
            }
            Face3DMaskType.DEVIL_HORNS -> {
                listOf(-1f, 1f).forEach { dir ->
                    val hornPath = androidx.compose.ui.graphics.Path().apply {
                        moveTo(forehead.x + dir * fw * 0.22f, forehead.y + fh * 0.06f)
                        lineTo(forehead.x + dir * fw * 0.40f, forehead.y - fh * 0.34f)
                        lineTo(forehead.x + dir * fw * 0.08f, forehead.y + fh * 0.04f)
                        close()
                    }
                    drawPath(hornPath, brush = Brush.verticalGradient(listOf(Color(0xFFFF5252), Color(0xFFB71C1C))))
                }
            }
            Face3DMaskType.ANGEL_HALO -> {
                drawOval(
                    color = Color(0xFFFFF176),
                    topLeft = Offset(forehead.x - fw * 0.38f, forehead.y - fh * 0.22f),
                    size = Size(fw * 0.76f, fh * 0.15f),
                    style = Stroke(width = 6.dp.toPx() * pulse)
                )
            }
            Face3DMaskType.ANIME_BLUSH_HEARTS -> {
                val blushAlpha = (0.45f + face.smileProb * 0.35f).coerceIn(0.4f, 0.85f)
                drawOval(
                    color = Color(0xFFFF4081).copy(alpha = blushAlpha),
                    topLeft = Offset(lEye.x - fw * 0.14f, lEye.y + fh * 0.12f),
                    size = Size(fw * 0.24f, fh * 0.10f)
                )
                drawOval(
                    color = Color(0xFFFF4081).copy(alpha = blushAlpha),
                    topLeft = Offset(rEye.x - fw * 0.10f, rEye.y + fh * 0.12f),
                    size = Size(fw * 0.24f, fh * 0.10f)
                )
            }
            Face3DMaskType.LASER_EYES, Face3DMaskType.FIRE_EYES -> {
                val core = if (mask == Face3DMaskType.LASER_EYES) Color(0xFF00E5FF) else Color(0xFFFF5722)
                listOf(lEye, rEye).forEach { eye ->
                    drawCircle(core.copy(alpha = 0.85f), radius = (fw * 0.08f) * pulse, center = eye)
                    drawCircle(Color.White, radius = (fw * 0.035f) * pulse, center = eye)
                    if (mask == Face3DMaskType.LASER_EYES) {
                        drawLine(core.copy(alpha = 0.65f), eye, Offset(eye.x + yawShift * 2f, h), strokeWidth = 5.dp.toPx(), cap = StrokeCap.Round)
                    }
                }
            }
            Face3DMaskType.BUTTERFLY_HALO -> {
                for (i in 0 until 5) {
                    val angle = phase * 6.28f + i * 1.25f
                    val bx = forehead.x + cos(angle) * fw * 0.55f
                    val by = forehead.y + sin(angle) * fh * 0.18f
                    drawCircle(Color(0xFFE040FB), radius = 7.dp.toPx(), center = Offset(bx - 5f, by))
                    drawCircle(Color(0xFFFF80AB), radius = 7.dp.toPx(), center = Offset(bx + 5f, by))
                }
            }
            Face3DMaskType.ASTRONAUT_HUD, Face3DMaskType.CYBER_ANIME_MASK -> {
                drawOval(
                    color = accent.copy(alpha = 0.72f),
                    topLeft = Offset(cx - fw * 0.68f, cy - fh * 0.68f),
                    size = Size(fw * 1.36f, fh * 1.36f),
                    style = Stroke(width = 3.dp.toPx())
                )
            }
            Face3DMaskType.HOLI_AURA -> {
                val holiColors = listOf(Color(0xFFFF1744), Color(0xFFFFEA00), Color(0xFF00E676), Color(0xFFE040FB))
                holiColors.forEachIndexed { i, col ->
                    val angle = phase * 6.28f + i * 1.57f
                    drawCircle(
                        col.copy(alpha = 0.35f),
                        radius = fw * 0.22f,
                        center = Offset(cx + cos(angle) * fw * 0.42f, cy + sin(angle) * fh * 0.38f)
                    )
                }
            }
            Face3DMaskType.NONE -> Unit
        }
    }
}

/**
 * Interactive Filter Strip + Custom Unlimited 3D Filter Creator Dialog for Camera & DM Photos.
 */
@Composable
fun Snapchat3DFilterBar(
    lenses: List<Snapchat3DLensPreset>,
    selectedLens: Snapchat3DLensPreset,
    onSelectLens: (Snapchat3DLensPreset) -> Unit,
    onOpenCreator: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        contentPadding = PaddingValues(horizontal = 14.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item(key = "create_unlimited_3d") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(62.dp)
                    .clickable { onOpenCreator() }
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF1A162D),
                    border = BorderStroke(1.8.dp, Brush.linearGradient(listOf(Color(0xFF00E5FF), Color(0xFFE040FB)))),
                    modifier = Modifier.size(52.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.Add, contentDescription = "Create 3D Filter", tint = Color.White, modifier = Modifier.size(24.dp))
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text("Create 3D", color = Color(0xFF00E5FF), fontSize = 10.sp, fontWeight = FontWeight.Bold, maxLines = 1)
            }
        }
        items(lenses, key = { it.id }) { lens ->
            val isSel = lens.id == selectedLens.id
            val accent = Color(lens.accentColorHex)
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(62.dp)
                    .clickable { onSelectLens(lens) }
            ) {
                Surface(
                    shape = CircleShape,
                    color = if (isSel) accent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.52f),
                    border = BorderStroke(if (isSel) 2.5.dp else 1.2.dp, if (isSel) accent else Color.White.copy(alpha = 0.35f)),
                    modifier = Modifier.size(if (isSel) 56.dp else 50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(lens.emoji, fontSize = if (isSel) 23.sp else 20.sp)
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text(
                    text = lens.name,
                    color = if (isSel) Color.White else Color.White.copy(alpha = 0.85f),
                    fontSize = 10.sp,
                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Instagram-style 3-column "Select an effect" discovery bottom sheet with category tabs
 * (All, Trending, Appearance, 3D AR, Saved) + "+ Create Unlimited 3D".
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstagramEffectsDiscoverySheet(
    lenses: List<Snapchat3DLensPreset>,
    selectedLens: Snapchat3DLensPreset,
    onSelectLens: (Snapchat3DLensPreset) -> Unit,
    onOpenCreator: () -> Unit,
    onDismiss: () -> Unit
) {
    var selectedCategory by remember { mutableStateOf("All") }
    var searchQuery by remember { mutableStateOf("") }
    var showSearchField by remember { mutableStateOf(false) }

    val filteredLenses = remember(lenses, selectedCategory, searchQuery) {
        val byCat = when (selectedCategory) {
            "Trending" -> lenses.filter { it.maskType != Face3DMaskType.NONE || it.particleFx != Particle3DFxType.NONE }
            "Appearance" -> lenses.filter { it.beautySmooth >= 0.45f || it.maskType == Face3DMaskType.NONE }
            "3D AR" -> lenses.filter { it.maskType != Face3DMaskType.NONE }
            "Saved" -> lenses.filter { it.isCustom || it.id == "cpm35_film" || it.id == "beauty_3d" }
            else -> lenses
        }
        val q = searchQuery.trim()
        if (q.isBlank()) byCat else byCat.filter { it.name.contains(q, ignoreCase = true) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF14161A),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.28f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 380.dp, max = 560.dp)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Select an effect",
                    color = Color.White,
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Bold
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showSearchField = !showSearchField }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Search, contentDescription = "Search effects", tint = Color.White)
                    }
                    FilledTonalButton(
                        onClick = {
                            onDismiss()
                            onOpenCreator()
                        },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier.height(32.dp)
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Create 3D", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            if (showSearchField) {
                Spacer(modifier = Modifier.height(6.dp))
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text("Search effects & 3D lenses...", fontSize = 13.sp) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            val categories = listOf("All", "Trending", "Appearance", "3D AR", "Saved")
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                categories.forEach { cat ->
                    val active = selectedCategory == cat
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { selectedCategory = cat }
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = cat.uppercase(),
                            color = if (active) Color.White else Color.White.copy(alpha = 0.55f),
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                            fontSize = 12.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(28.dp)
                                .height(2.dp)
                                .background(if (active) Color.White else Color.Transparent)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                gridItems(filteredLenses, key = { it.id }) { lens ->
                    val isSel = lens.id == selectedLens.id
                    val accent = Color(lens.accentColorHex)
                    Surface(
                        onClick = {
                            onSelectLens(lens)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF1F222A),
                        border = BorderStroke(if (isSel) 2.dp else 0.8.dp, if (isSel) Color(0xFF0095F6) else Color.White.copy(alpha = 0.08f)),
                        modifier = Modifier.height(114.dp)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(CircleShape)
                                    .background(
                                        Brush.radialGradient(
                                            listOf(accent.copy(alpha = 0.45f), Color(0xFF121318))
                                        )
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(lens.emoji, fontSize = 25.sp)
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = lens.name,
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun CreateUnlimited3DFilterDialog(
    onCreate: (Snapchat3DLensPreset) -> Unit,
    onDismiss: () -> Unit
) {
    var name by remember { mutableStateOf("") }
    var selectedMask by remember { mutableStateOf(Face3DMaskType.GOLDEN_CROWN) }
    var selectedFx by remember { mutableStateOf(Particle3DFxType.GOLD_SPARKLES) }
    var selectedColor by remember { mutableStateOf(EDITOR_FILTER_PRESETS[1]) }
    var beautyLevel by remember { mutableFloatStateOf(0.5f) }
    var glowLevel by remember { mutableFloatStateOf(0.5f) }

    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = Color(0xFF141522),
            border = BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.4f)),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(modifier = Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Unlimited 3D Lens Studio 🪄", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                    TextButton(onClick = {
                        selectedMask = Face3DMaskType.entries.filter { it != Face3DMaskType.NONE }.random()
                        selectedFx = Particle3DFxType.entries.filter { it != Particle3DFxType.NONE }.random()
                        selectedColor = EDITOR_FILTER_PRESETS.random()
                        if (name.isBlank()) name = "${selectedMask.label.removePrefix("3D ")} Mix"
                    }) {
                        Text("🎲 Mix", color = Color(0xFF00E5FF), fontWeight = FontWeight.Bold)
                    }
                }

                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    placeholder = { Text("Filter name (e.g. Royal Vibe 3D)", fontSize = 13.sp) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFF00E5FF),
                        unfocusedBorderColor = Color.White.copy(alpha = 0.2f)
                    )
                )

                Text("3D Face Mask / Prop", color = Color(0xFFB0B3C6), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Face3DMaskType.entries.forEach { mask ->
                        FilterChip(
                            selected = selectedMask == mask,
                            onClick = { selectedMask = mask },
                            label = { Text("${mask.emoji} ${mask.label}", fontSize = 11.5.sp) }
                        )
                    }
                }

                Text("3D Particles & Atmospheric FX", color = Color(0xFFB0B3C6), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Particle3DFxType.entries.forEach { fx ->
                        FilterChip(
                            selected = selectedFx == fx,
                            onClick = { selectedFx = fx },
                            label = { Text("${fx.emoji} ${fx.label}", fontSize = 11.5.sp) }
                        )
                    }
                }

                Text("Color Lens LUT", color = Color(0xFFB0B3C6), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                Row(modifier = Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    EDITOR_FILTER_PRESETS.forEach { preset ->
                        FilterChip(
                            selected = selectedColor.id == preset.id,
                            onClick = { selectedColor = preset },
                            label = { Text(preset.name, fontSize = 11.5.sp) }
                        )
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Beauty ${(beautyLevel * 100).toInt()}%", color = Color.White, fontSize = 11.sp)
                        Slider(value = beautyLevel, onValueChange = { beautyLevel = it })
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text("3D Aura ${(glowLevel * 100).toInt()}%", color = Color.White, fontSize = 11.sp)
                        Slider(value = glowLevel, onValueChange = { glowLevel = it })
                    }
                }

                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Cancel", color = Color.Gray) }
                    Spacer(modifier = Modifier.width(8.dp))
                    Button(
                        onClick = {
                            val lens = Snapchat3DLensPreset(
                                id = "custom_3d_${UUID.randomUUID().toString().take(8)}",
                                name = name.trim().ifBlank { "${selectedMask.label.removePrefix("3D ")} 3D" },
                                emoji = if (selectedMask != Face3DMaskType.NONE) selectedMask.emoji else selectedFx.emoji,
                                accentColorHex = 0xFF00E5FF,
                                maskType = selectedMask,
                                particleFx = selectedFx,
                                colorPresetId = selectedColor.id,
                                beautySmooth = beautyLevel,
                                depthGlow = glowLevel,
                                isCustom = true
                            )
                            onCreate(lens)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0095F6))
                    ) {
                        Text("Save & Apply 3D Filter", fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
/**
 * Bakes any Snapchat 3D AR Lens (Color LUT + Beauty Aura + static ML Kit face-tracked 3D prop + particles)
 * directly onto a JPEG file on Dispatchers.IO.
 */
suspend fun bakeSnapchat3DFilterToCache(
    context: Context,
    sourceUri: Uri,
    lens: Snapchat3DLensPreset
): Uri = withContext(Dispatchers.IO) {
    if (lens.id == "none") return@withContext sourceUri
    try {
        val maxDim = 1440
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        var sampleSize = 1
        while ((bounds.outWidth / sampleSize) > maxDim * 2 || (bounds.outHeight / sampleSize) > maxDim * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, opts) }
            ?: return@withContext sourceUri

        val orientation = try {
            context.contentResolver.openInputStream(sourceUri)?.use { s ->
                ExifInterface(s).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }
        val rotMatrix = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { postRotate(90f) }
            ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { postRotate(180f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { postRotate(270f) }
            else -> null
        }
        val oriented = if (rotMatrix != null) {
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, rotMatrix, true).also {
                if (it != decoded) decoded.recycle()
            }
        } else decoded

        val scale = minOf(1f, maxDim.toFloat() / maxOf(oriented.width, oriented.height))
        val outW = (oriented.width * scale).roundToInt().coerceAtLeast(1)
        val outH = (oriented.height * scale).roundToInt().coerceAtLeast(1)

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val colorPreset = Snapchat3DFilterStore.resolveColorPreset(lens.colorPresetId)
        val photoPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(buildCombinedAndroidColorMatrix(colorPreset, ColorAdjustments()))
        }
        val drawM = Matrix().apply { postScale(scale, scale) }
        canvas.drawBitmap(oriented, drawM, photoPaint)
        oriented.recycle()

        if (colorPreset.tintAlpha > 0f) {
            val tp = Paint().apply {
                color = android.graphics.Color.argb(
                    (colorPreset.tintAlpha * 255).roundToInt().coerceIn(0, 255),
                    (colorPreset.tintColor.red * 255).roundToInt(),
                    (colorPreset.tintColor.green * 255).roundToInt(),
                    (colorPreset.tintColor.blue * 255).roundToInt()
                )
            }
            canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), tp)
        }

        if (lens.beautySmooth > 0.05f) {
            val bp = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    outW / 2f, outH * 0.45f, maxOf(outW, outH) * 0.55f,
                    intArrayOf(android.graphics.Color.argb((lens.beautySmooth * 32).roundToInt(), 255, 230, 238), android.graphics.Color.TRANSPARENT),
                    null, Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), bp)
        }

        // Static ML Kit face detection on captured image to anchor 3D AR prop cleanly
        if (lens.maskType != Face3DMaskType.NONE) {
            val faces = try {
                val detector = FaceDetection.getClient(
                    FaceDetectorOptions.Builder()
                        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                        .build()
                )
                val detected = detector.process(InputImage.fromBitmap(output, 0)).await()
                detector.close()
                detected.map { it.toNormalized(outW.toFloat(), outH.toFloat(), mirrorX = false) }
            } catch (_: Exception) {
                emptyList()
            }
            faces.forEach { f ->
                drawStaticFaceMaskOnCanvas(canvas, lens.maskType, f, outW.toFloat(), outH.toFloat(), lens.accentColorHex.toInt())
            }
        }

        // Render baked 3D particles
        if (lens.particleFx != Particle3DFxType.NONE) {
            val pPaint = Paint(Paint.ANTI_ALIAS_FLAG)
            for (i in 0 until 24) {
                val seed = (i * 0.6180339f) % 1f
                val px = seed * outW
                val py = ((i * 0.37f) % 1f) * outH
                val rad = (outW * 0.008f) + (i % 4) * 3f
                pPaint.color = when (lens.particleFx) {
                    Particle3DFxType.GOLD_SPARKLES -> android.graphics.Color.argb(200, 255, 229, 127)
                    Particle3DFxType.SAKURA_PETALS, Particle3DFxType.FLOATING_HEARTS -> android.graphics.Color.argb(190, 255, 110, 165)
                    Particle3DFxType.SNOWFALL -> android.graphics.Color.argb(210, 255, 255, 255)
                    else -> android.graphics.Color.argb(180, 0, 229, 255)
                }
                canvas.drawCircle(px, py, rad, pPaint)
            }
        }

        val outFile = File(context.cacheDir, "lens3d_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { out -> output.compress(Bitmap.CompressFormat.JPEG, 92, out) }
        output.recycle()
        Uri.fromFile(outFile)
    } catch (_: Exception) {
        sourceUri
    }
}

private fun drawStaticFaceMaskOnCanvas(
    canvas: Canvas,
    mask: Face3DMaskType,
    face: NormalizedFace3D,
    w: Float,
    h: Float,
    accentArgb: Int
) {
    val cx = face.centerX * w
    val cy = face.centerY * h
    val fw = face.width * w
    val fh = face.height * h
    val lx = face.leftEyeX * w
    val ly = face.leftEyeY * h
    val rx = face.rightEyeX * w
    val ry = face.rightEyeY * h
    val eyeMidX = (lx + rx) / 2f
    val eyeMidY = (ly + ry) / 2f
    val eyeSpan = kotlin.math.abs(rx - lx).coerceAtLeast(fw * 0.34f)
    val fhTopY = cy - fh * 0.56f

    canvas.save()
    canvas.rotate(face.rollDeg, cx, cy)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    when (mask) {
        Face3DMaskType.GOLDEN_CROWN, Face3DMaskType.MAHARAJ_PAGDI -> {
            val cw = fw * 0.85f
            val ch = fh * 0.34f
            paint.color = if (mask == Face3DMaskType.MAHARAJ_PAGDI) android.graphics.Color.rgb(255, 109, 0) else android.graphics.Color.rgb(255, 213, 79)
            val path = Path().apply {
                moveTo(cx - cw / 2f, fhTopY)
                lineTo(cx - cw * 0.44f, fhTopY - ch * 0.72f)
                lineTo(cx - cw * 0.18f, fhTopY - ch * 0.35f)
                lineTo(cx, fhTopY - ch)
                lineTo(cx + cw * 0.18f, fhTopY - ch * 0.35f)
                lineTo(cx + cw * 0.44f, fhTopY - ch * 0.72f)
                lineTo(cx + cw / 2f, fhTopY)
                close()
            }
            canvas.drawPath(path, paint)
        }
        Face3DMaskType.NEON_VISOR -> {
            val vw = eyeSpan * 1.75f
            val vh = fw * 0.24f
            paint.color = android.graphics.Color.argb(210, 0, 229, 255)
            canvas.drawRoundRect(eyeMidX - vw / 2f, eyeMidY - vh / 2f, eyeMidX + vw / 2f, eyeMidY + vh / 2f, 22f, 22f, paint)
        }
        Face3DMaskType.PUPPY_EARS -> {
            paint.color = android.graphics.Color.rgb(93, 64, 55)
            canvas.drawOval(cx - fw * 0.58f, cy - fh * 0.5f, cx - fw * 0.26f, cy - fh * 0.06f, paint)
            canvas.drawOval(cx + fw * 0.26f, cy - fh * 0.5f, cx + fw * 0.58f, cy - fh * 0.06f, paint)
            paint.color = android.graphics.Color.rgb(33, 33, 33)
            val nx = face.noseX * w
            val ny = face.noseY * h
            canvas.drawOval(nx - fw * 0.1f, ny - fh * 0.06f, nx + fw * 0.1f, ny + fh * 0.06f, paint)
        }
        Face3DMaskType.BUNNY_EARS -> {
            paint.color = android.graphics.Color.WHITE
            canvas.drawOval(cx - fw * 0.38f, fhTopY - fh * 0.55f, cx - fw * 0.14f, fhTopY, paint)
            canvas.drawOval(cx + fw * 0.14f, fhTopY - fh * 0.55f, cx + fw * 0.38f, fhTopY, paint)
        }
        Face3DMaskType.ANGEL_HALO -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 10f
            paint.color = android.graphics.Color.rgb(255, 241, 118)
            canvas.drawOval(cx - fw * 0.38f, fhTopY - fh * 0.22f, cx + fw * 0.38f, fhTopY - fh * 0.05f, paint)
        }
        Face3DMaskType.DEVIL_HORNS -> {
            paint.color = android.graphics.Color.rgb(211, 47, 47)
            val p1 = Path().apply {
                moveTo(cx - fw * 0.22f, fhTopY); lineTo(cx - fw * 0.40f, fhTopY - fh * 0.34f); lineTo(cx - fw * 0.08f, fhTopY); close()
            }
            val p2 = Path().apply {
                moveTo(cx + fw * 0.22f, fhTopY); lineTo(cx + fw * 0.40f, fhTopY - fh * 0.34f); lineTo(cx + fw * 0.08f, fhTopY); close()
            }
            canvas.drawPath(p1, paint)
            canvas.drawPath(p2, paint)
        }
        Face3DMaskType.ANIME_BLUSH_HEARTS -> {
            paint.color = android.graphics.Color.argb(165, 255, 64, 129)
            canvas.drawOval(lx - fw * 0.14f, ly + fh * 0.12f, lx + fw * 0.10f, ly + fh * 0.22f, paint)
            canvas.drawOval(rx - fw * 0.10f, ry + fh * 0.12f, rx + fw * 0.14f, ry + fh * 0.22f, paint)
        }
        Face3DMaskType.LASER_EYES, Face3DMaskType.FIRE_EYES -> {
            paint.color = if (mask == Face3DMaskType.LASER_EYES) android.graphics.Color.CYAN else android.graphics.Color.rgb(255, 87, 34)
            canvas.drawCircle(lx, ly, fw * 0.07f, paint)
            canvas.drawCircle(rx, ry, fw * 0.07f, paint)
        }
        else -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6f
            paint.color = accentArgb
            canvas.drawOval(cx - fw * 0.65f, cy - fh * 0.65f, cx + fw * 0.65f, cy + fh * 0.65f, paint)
        }
    }
    canvas.restore()
}
