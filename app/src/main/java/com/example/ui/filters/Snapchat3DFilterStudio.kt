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
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path as ComposePath
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Effect
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.BitmapOverlay
import androidx.media3.effect.OverlayEffect
import androidx.media3.effect.RgbMatrix
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import com.example.filters.InstagramFilterPipeline
import com.example.ui.editor.ColorAdjustments
import com.example.ui.editor.EDITOR_FILTER_PRESETS
import com.example.ui.editor.EditorFilterPreset
import com.example.ui.editor.buildCombinedAndroidColorMatrix
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume
import com.example.ui.motion.SocialMotion
import com.example.ui.motion.rememberReducedMotionEnabled
import com.example.utils.bounceClick
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.face.FaceLandmark
import com.google.mlkit.vision.facemesh.FaceMesh
import com.google.mlkit.vision.facemesh.FaceMeshDetection
import com.google.mlkit.vision.facemesh.FaceMeshDetectorOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.UUID
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * Curated 228+ 1st-party Real 3D AR Mesh, AI Studio & Artistic Lenses.
 * (Public custom filter authoring is intentionally disabled per product policy.)
 */
val BUILTIN_3D_LENSES: List<Snapchat3DLensPreset>
    get() = Real3DAIFilterCatalog.allCatalogLenses

/**
 * Store holding curated built-in 228+ 3D AR & AI lenses + local favorite bookmark IDs.
 */
object Snapchat3DFilterStore {
    private const val PREFS = "socialindia_3d_lenses_v2"
    private const val KEY_FAVORITES = "favorite_lens_ids"

    private val _allLensesFlow = MutableStateFlow(Real3DAIFilterCatalog.allCatalogLenses)
    val allLensesFlow: StateFlow<List<Snapchat3DLensPreset>> = _allLensesFlow.asStateFlow()

    private val _favoriteIdsFlow = MutableStateFlow(
        setOf("ai_beauty_pro", "mesh_holo_468", "mesh_liquid_gold", "royal_crown", "holi_festival", "cpm35_film")
    )
    val favoriteIdsFlow: StateFlow<Set<String>> = _favoriteIdsFlow.asStateFlow()

    @Volatile
    private var loaded = false

    fun ensureLoaded(context: Context) {
        if (loaded) return
        synchronized(this) {
            if (loaded) return
            val stored = context.applicationContext
                .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getStringSet(KEY_FAVORITES, null)
            if (stored != null) {
                _favoriteIdsFlow.value = stored.toSet()
            }
            loaded = true
        }
    }

    fun toggleFavorite(context: Context, lensId: String) {
        ensureLoaded(context)
        val current = _favoriteIdsFlow.value.toMutableSet()
        if (!current.add(lensId)) current.remove(lensId)
        _favoriteIdsFlow.value = current
        context.applicationContext
            .getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .edit()
            .putStringSet(KEY_FAVORITES, current)
            .apply()
    }

    fun resolveColorPreset(colorPresetId: String): EditorFilterPreset {
        return EDITOR_FILTER_PRESETS.firstOrNull { it.id == colorPresetId } ?: EDITOR_FILTER_PRESETS.first()
    }
}

/**
 * Real-time dual Google ML Kit engine for CameraX:
 * 1) FaceDetection: Euler Head Pose (yaw/pitch/roll), smile & eye-blink probabilities
 * 2) FaceMeshDetection (468 3D points + triangulated mesh topology + lip/eyebrow contours)
 */
class Face3DAnalyzer(
    private val isFrontCamera: () -> Boolean,
    private val onFacesDetected: (List<NormalizedFace3D>) -> Unit
) : ImageAnalysis.Analyzer {

    private val faceOptions = FaceDetectorOptions.Builder()
        .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
        .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
        .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
        .enableTracking()
        .build()

    private val meshOptions = FaceMeshDetectorOptions.Builder()
        .setUseCase(FaceMeshDetectorOptions.FACE_MESH)
        .build()

    private val faceDetector = FaceDetection.getClient(faceOptions)
    private val faceMeshDetector = FaceMeshDetection.getClient(meshOptions)

    @Volatile
    private var lastProcessedMs = 0L

    @OptIn(ExperimentalGetImage::class)
    override fun analyze(imageProxy: ImageProxy) {
        val now = System.currentTimeMillis()
        if (now - lastProcessedMs < 55L) {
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
        val faceTask = faceDetector.process(inputImage)
        val meshTask = faceMeshDetector.process(inputImage)

        Tasks.whenAllComplete(faceTask, meshTask)
            .addOnCompleteListener {
                try {
                    val faces = if (faceTask.isSuccessful) faceTask.result ?: emptyList() else emptyList()
                    val meshes = if (meshTask.isSuccessful) meshTask.result ?: emptyList() else emptyList()
                    val mapped = mergeFacesAndMeshes(faces, meshes, imgW, imgH, front)
                    onFacesDetected(mapped)
                } catch (_: Throwable) {
                    onFacesDetected(emptyList())
                } finally {
                    imageProxy.close()
                }
            }
    }

    fun close() {
        try { faceDetector.close() } catch (_: Exception) {}
        try { faceMeshDetector.close() } catch (_: Exception) {}
    }
}

private fun mergeFacesAndMeshes(
    faces: List<Face>,
    meshes: List<FaceMesh>,
    imgW: Float,
    imgH: Float,
    mirrorX: Boolean
): List<NormalizedFace3D> {
    if (faces.isEmpty() && meshes.isEmpty()) return emptyList()
    if (faces.isEmpty()) {
        return meshes.mapNotNull { mesh ->
            meshToNormalizedFace(mesh, null, imgW, imgH, mirrorX)
        }
    }
    return faces.map { face ->
        val fcx = face.boundingBox.centerX().toFloat()
        val fcy = face.boundingBox.centerY().toFloat()
        val matchedMesh = meshes.minByOrNull { m ->
            val dx = m.boundingBox.centerX().toFloat() - fcx
            val dy = m.boundingBox.centerY().toFloat() - fcy
            dx * dx + dy * dy
        }?.takeIf { m ->
            val dx = abs(m.boundingBox.centerX().toFloat() - fcx)
            val dy = abs(m.boundingBox.centerY().toFloat() - fcy)
            dx < face.boundingBox.width() * 0.7f && dy < face.boundingBox.height() * 0.7f
        }
        faceToNormalized3D(face, matchedMesh, imgW, imgH, mirrorX)
    }
}

private fun meshToNormalizedFace(
    mesh: FaceMesh,
    face: Face?,
    imgW: Float,
    imgH: Float,
    mirrorX: Boolean
): NormalizedFace3D? {
    val box = mesh.boundingBox
    val nx = { rawX: Float -> val n = (rawX / imgW).coerceIn(0f, 1f); if (mirrorX) 1f - n else n }
    val ny = { rawY: Float -> (rawY / imgH).coerceIn(0f, 1f) }
    val allPts = mesh.allPoints.map { pt ->
        MeshPoint3DNormalized(
            x = nx(pt.position.x),
            y = ny(pt.position.y),
            z = (pt.position.z / imgW).coerceIn(-0.45f, 0.45f)
        )
    }
    val triSample = sampleMeshTriangles(mesh)
    val leftEyePts = mesh.getPoints(FaceMesh.LEFT_EYE)
    val rightEyePts = mesh.getPoints(FaceMesh.RIGHT_EYE)
    val nosePts = mesh.getPoints(FaceMesh.NOSE_BRIDGE)
    val upLip = mesh.getPoints(FaceMesh.UPPER_LIP_TOP)
    val lowLip = mesh.getPoints(FaceMesh.LOWER_LIP_BOTTOM)
    val mouthOpen = computeMouthOpenRatio(mesh, box.height().toFloat())

    val lex = if (leftEyePts.isNotEmpty()) nx(leftEyePts.map { it.position.x }.average().toFloat()) else nx(box.centerX() - box.width() * 0.18f)
    val ley = if (leftEyePts.isNotEmpty()) ny(leftEyePts.map { it.position.y }.average().toFloat()) else ny(box.centerY() - box.height() * 0.12f)
    val rex = if (rightEyePts.isNotEmpty()) nx(rightEyePts.map { it.position.x }.average().toFloat()) else nx(box.centerX() + box.width() * 0.18f)
    val rey = if (rightEyePts.isNotEmpty()) ny(rightEyePts.map { it.position.y }.average().toFloat()) else ny(box.centerY() - box.height() * 0.12f)

    return NormalizedFace3D(
        centerX = nx(box.centerX().toFloat()),
        centerY = ny(box.centerY().toFloat()),
        width = (box.width().toFloat() / imgW).coerceIn(0.06f, 0.95f),
        height = (box.height().toFloat() / imgH).coerceIn(0.06f, 0.95f),
        leftEyeX = minOf(lex, rex),
        leftEyeY = ley,
        rightEyeX = maxOf(lex, rex),
        rightEyeY = rey,
        noseX = if (nosePts.isNotEmpty()) nx(nosePts.last().position.x) else nx(box.centerX().toFloat()),
        noseY = if (nosePts.isNotEmpty()) ny(nosePts.last().position.y) else ny(box.centerY().toFloat()),
        mouthX = nx(box.centerX().toFloat()),
        mouthY = if (upLip.isNotEmpty()) ny(upLip.map { it.position.y }.average().toFloat()) else ny(box.centerY() + box.height() * 0.24f),
        yawDeg = (face?.headEulerAngleY ?: 0f) * if (mirrorX) -1f else 1f,
        pitchDeg = face?.headEulerAngleX ?: 0f,
        rollDeg = (face?.headEulerAngleZ ?: 0f) * if (mirrorX) -1f else 1f,
        smileProb = face?.smilingProbability ?: 0f,
        mouthOpenRatio = mouthOpen,
        leftEyeOpenProb = face?.leftEyeOpenProbability ?: 1f,
        rightEyeOpenProb = face?.rightEyeOpenProbability ?: 1f,
        meshPoints = allPts,
        meshTriangles = triSample,
        faceOvalPoints = mesh.getPoints(FaceMesh.FACE_OVAL).map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) },
        leftEyebrowPoints = mesh.getPoints(FaceMesh.LEFT_EYEBROW_TOP).map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) },
        rightEyebrowPoints = mesh.getPoints(FaceMesh.RIGHT_EYEBROW_TOP).map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) },
        upperLipPoints = upLip.map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) },
        lowerLipPoints = lowLip.map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) }
    )
}

private fun faceToNormalized3D(
    face: Face,
    mesh: FaceMesh?,
    imgW: Float,
    imgH: Float,
    mirrorX: Boolean
): NormalizedFace3D {
    val box = face.boundingBox
    val nx = { rawX: Float ->
        val norm = (rawX / imgW).coerceIn(0f, 1f)
        if (mirrorX) 1f - norm else norm
    }
    val ny = { rawY: Float -> (rawY / imgH).coerceIn(0f, 1f) }
    val rawLeftEye = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
    val rawRightEye = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
    val nose = face.getLandmark(FaceLandmark.NOSE_BASE)?.position
    val mouthBottom = face.getLandmark(FaceLandmark.MOUTH_BOTTOM)?.position

    val cx = nx(box.centerX().toFloat())
    val cy = ny(box.centerY().toFloat())
    val fw = (box.width().toFloat() / imgW).coerceIn(0.06f, 0.95f)
    val fh = (box.height().toFloat() / imgH).coerceIn(0.06f, 0.95f)

    val eye1X = if (rawLeftEye != null) nx(rawLeftEye.x) else (cx - fw * 0.19f)
    val eye1Y = if (rawLeftEye != null) ny(rawLeftEye.y) else (cy - fh * 0.11f)
    val eye2X = if (rawRightEye != null) nx(rawRightEye.x) else (cx + fw * 0.19f)
    val eye2Y = if (rawRightEye != null) ny(rawRightEye.y) else (cy - fh * 0.11f)
    val leftIsFirst = eye1X <= eye2X

    val allPts = mesh?.allPoints?.map { pt ->
        MeshPoint3DNormalized(
            x = nx(pt.position.x),
            y = ny(pt.position.y),
            z = (pt.position.z / imgW).coerceIn(-0.45f, 0.45f)
        )
    } ?: emptyList()

    return NormalizedFace3D(
        centerX = cx,
        centerY = cy,
        width = fw,
        height = fh,
        leftEyeX = if (leftIsFirst) eye1X else eye2X,
        leftEyeY = if (leftIsFirst) eye1Y else eye2Y,
        rightEyeX = if (leftIsFirst) eye2X else eye1X,
        rightEyeY = if (leftIsFirst) eye2Y else eye1Y,
        noseX = if (nose != null) nx(nose.x) else cx,
        noseY = if (nose != null) ny(nose.y) else (cy + fh * 0.05f),
        mouthX = if (mouthBottom != null) nx(mouthBottom.x) else cx,
        mouthY = if (mouthBottom != null) ny(mouthBottom.y) else (cy + fh * 0.25f),
        yawDeg = if (mirrorX) -face.headEulerAngleY else face.headEulerAngleY,
        pitchDeg = face.headEulerAngleX,
        rollDeg = if (mirrorX) -face.headEulerAngleZ else face.headEulerAngleZ,
        smileProb = face.smilingProbability ?: 0f,
        mouthOpenRatio = if (mesh != null) computeMouthOpenRatio(mesh, box.height().toFloat()) else 0f,
        leftEyeOpenProb = face.leftEyeOpenProbability ?: 1f,
        rightEyeOpenProb = face.rightEyeOpenProbability ?: 1f,
        meshPoints = allPts,
        meshTriangles = if (mesh != null) sampleMeshTriangles(mesh) else emptyList(),
        faceOvalPoints = mesh?.getPoints(FaceMesh.FACE_OVAL)?.map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) } ?: emptyList(),
        leftEyebrowPoints = mesh?.getPoints(FaceMesh.LEFT_EYEBROW_TOP)?.map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) } ?: emptyList(),
        rightEyebrowPoints = mesh?.getPoints(FaceMesh.RIGHT_EYEBROW_TOP)?.map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) } ?: emptyList(),
        upperLipPoints = mesh?.getPoints(FaceMesh.UPPER_LIP_TOP)?.map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) } ?: emptyList(),
        lowerLipPoints = mesh?.getPoints(FaceMesh.LOWER_LIP_BOTTOM)?.map { MeshPoint3DNormalized(nx(it.position.x), ny(it.position.y), it.position.z / imgW) } ?: emptyList()
    )
}

private fun sampleMeshTriangles(mesh: FaceMesh): List<MeshTriangleIdx> {
    val allTris = mesh.allTriangles
    if (allTris.isEmpty()) return emptyList()
    val totalPts = mesh.allPoints.size
    val out = ArrayList<MeshTriangleIdx>(minOf(allTris.size, 320))
    // Stride-sample evenly (~300 faceted triangles) to preserve 60fps Compose draw speed
    val step = if (allTris.size > 320) 3 else 1
    for (i in allTris.indices step step) {
        val pts = allTris[i].allPoints
        if (pts.size >= 3) {
            val a = pts[0].index
            val b = pts[1].index
            val c = pts[2].index
            if (a in 0 until totalPts && b in 0 until totalPts && c in 0 until totalPts) {
                out.add(MeshTriangleIdx(a, b, c))
            }
        }
    }
    return out
}

private fun computeMouthOpenRatio(mesh: FaceMesh, faceH: Float): Float {
    val up = mesh.getPoints(FaceMesh.UPPER_LIP_BOTTOM)
    val low = mesh.getPoints(FaceMesh.LOWER_LIP_TOP)
    if (up.isEmpty() || low.isEmpty() || faceH <= 1f) return 0f
    val upY = up.map { it.position.y }.average().toFloat()
    val lowY = low.map { it.position.y }.average().toFloat()
    return ((lowY - upY) / faceH).coerceIn(0f, 0.5f)
}

/**
 * Full-screen live 3D AR Face Mesh + AI Filter + 3D Particle Overlay + optional AR Scan HUD.
 */
@Composable
fun Snapchat3DFilterOverlay(
    lens: Snapchat3DLensPreset,
    faces: List<NormalizedFace3D>,
    modifier: Modifier = Modifier,
    isArScanActive: Boolean = false
) {
    if (lens.id == "none" && !isArScanActive) return
    val reducedMotion = rememberReducedMotionEnabled()
    val infiniteTransition = rememberInfiniteTransition(label = "3d_lens_motion")
    val animPhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (reducedMotion) 9000 else 3200, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "phase"
    )
    val pulse by infiniteTransition.animateFloat(
        initialValue = 0.88f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = if (reducedMotion) 4000 else 1200),
            repeatMode = RepeatMode.Reverse
        ),
        label = "pulse"
    )

    val accent = Color(lens.accentColorHex)

    ComposeCanvas(modifier = modifier.fillMaxSize()) {
        val w = size.width
        val h = size.height

        // 1. Live AI computational lighting/bokeh/beauty scrims
        when (lens.aiMode) {
            AiFilterMode.AI_SKIN_SMOOTH -> {
                drawRect(
                    brush = Brush.radialGradient(
                        listOf(
                            Color(0xFFFFF8E1).copy(alpha = (lens.beautySmooth * 0.14f).coerceAtMost(0.18f)),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.5f, h * 0.42f),
                        radius = w * 0.65f
                    )
                )
            }
            AiFilterMode.AI_PORTRAIT_BOKEH -> {
                val targetFace = faces.firstOrNull()
                val fx = (targetFace?.centerX ?: 0.5f) * w
                val fy = (targetFace?.centerY ?: 0.44f) * h
                drawRect(
                    brush = Brush.radialGradient(
                        colorStops = arrayOf(
                            0.32f to Color.Transparent,
                            0.62f to Color(0xFF0A0D16).copy(alpha = 0.22f),
                            1.0f to Color(0xFF06080E).copy(alpha = (0.58f * lens.depthGlow).coerceIn(0.2f, 0.62f))
                        ),
                        center = Offset(fx, fy),
                        radius = w * 0.74f
                    )
                )
            }
            AiFilterMode.AI_GOLDEN_RELIGHT -> {
                val targetFace = faces.firstOrNull()
                val yawShift = ((targetFace?.yawDeg ?: 0f) / 45f) * w * 0.12f
                drawRect(
                    brush = Brush.radialGradient(
                        listOf(
                            Color(0xFFFFD180).copy(alpha = 0.24f),
                            Color(0xFFFFAB40).copy(alpha = 0.08f),
                            Color.Transparent
                        ),
                        center = Offset(w * 0.68f + yawShift, h * 0.26f),
                        radius = w * 0.85f
                    )
                )
            }
            AiFilterMode.AI_NIGHT_VISION -> {
                drawRect(color = Color(0xFF1B5E20).copy(alpha = 0.08f))
                drawRect(color = Color(0xFFFFFFFF).copy(alpha = 0.06f))
            }
            AiFilterMode.AI_ANIME_TOON -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(
                            Color(0xFFFF80AB).copy(alpha = 0.08f),
                            Color.Transparent,
                            Color(0xFF7C4DFF).copy(alpha = 0.09f)
                        )
                    )
                )
            }
            AiFilterMode.AI_HDR_CLARITY -> {
                drawRect(color = Color(0xFF40C4FF).copy(alpha = 0.04f))
            }
            AiFilterMode.AI_CYBER_SCAN -> {
                drawRect(
                    brush = Brush.verticalGradient(
                        listOf(
                            Color(0xFF00E5FF).copy(alpha = 0.09f),
                            Color.Transparent,
                            Color(0xFF7C4DFF).copy(alpha = 0.11f)
                        )
                    )
                )
            }
            AiFilterMode.NONE -> Unit
        }

        // 2. Depth edge vignette if requested
        if (lens.depthGlow > 0.08f && lens.aiMode != AiFilterMode.AI_PORTRAIT_BOKEH) {
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.45f to Color.Transparent,
                        1.0f to accent.copy(alpha = (lens.depthGlow * 0.24f).coerceIn(0f, 0.28f))
                    ),
                    center = Offset(w / 2f, h / 2f),
                    radius = maxOf(w, h) * 0.72f
                )
            )
        }

        // 3. Ambient 3D Particle Systems
        draw3DParticles(
            particleFx = lens.particleFx,
            accent = accent,
            phase = animPhase,
            pulse = pulse,
            w = w,
            h = h,
            mouthBoost = faces.any { it.isMouthOpen }
        )

        // 4. 468-pt ML Kit 3D Face Mesh + 3D Perspective Props + Expression Triggers
        faces.forEach { face ->
            if (lens.meshStyle != Mesh3DRenderStyle.NONE || isArScanActive) {
                val effectiveStyle = if (isArScanActive && lens.meshStyle == Mesh3DRenderStyle.NONE) {
                    Mesh3DRenderStyle.HOLO_WIREFRAME
                } else {
                    lens.meshStyle
                }
                drawLive3DMesh(
                    style = effectiveStyle,
                    face = face,
                    accent = if (isArScanActive) Color(0xFF00E5FF) else accent,
                    phase = animPhase,
                    pulse = pulse
                )
            }
            if (lens.maskType != Face3DMaskType.NONE) {
                drawTracked3DFaceMask(
                    mask = lens.maskType,
                    face = face,
                    accent = accent,
                    phase = animPhase,
                    pulse = pulse
                )
            }
        }

        // 5. Biometric 3D AR Scan HUD Sweep
        if (isArScanActive) {
            val scanY = animPhase * h
            drawLine(
                brush = Brush.horizontalGradient(
                    listOf(Color.Transparent, Color(0xFF00E5FF), Color(0xFFFF4081), Color(0xFF00E5FF), Color.Transparent)
                ),
                start = Offset(0f, scanY),
                end = Offset(w, scanY),
                strokeWidth = 3.dp.toPx()
            )
            // Corner target brackets around detected face or viewport center
            val f = faces.firstOrNull()
            val bx = (f?.centerX ?: 0.5f) * w
            val by = (f?.centerY ?: 0.45f) * h
            val bw = ((f?.width ?: 0.56f) * w * 1.15f)
            val bh = ((f?.height ?: 0.52f) * h * 1.15f)
            val left = bx - bw / 2f
            val top = by - bh / 2f
            val right = bx + bw / 2f
            val bottom = by + bh / 2f
            val leg = minOf(bw, bh) * 0.16f
            val cornerClr = if (f != null) Color(0xFF00E676) else Color(0xFF00E5FF)
            val sw = 3.dp.toPx()
            drawLine(cornerClr, Offset(left, top), Offset(left + leg, top), sw)
            drawLine(cornerClr, Offset(left, top), Offset(left, top + leg), sw)
            drawLine(cornerClr, Offset(right, top), Offset(right - leg, top), sw)
            drawLine(cornerClr, Offset(right, top), Offset(right, top + leg), sw)
            drawLine(cornerClr, Offset(left, bottom), Offset(left + leg, bottom), sw)
            drawLine(cornerClr, Offset(left, bottom), Offset(left, bottom - leg), sw)
            drawLine(cornerClr, Offset(right, bottom), Offset(right - leg, bottom), sw)
            drawLine(cornerClr, Offset(right, bottom), Offset(right, bottom - leg), sw)
        }
    }
}

private fun DrawScope.drawLive3DMesh(
    style: Mesh3DRenderStyle,
    face: NormalizedFace3D,
    accent: Color,
    phase: Float,
    pulse: Float
) {
    val w = size.width
    val h = size.height
    val pts = face.meshPoints
    val tris = face.meshTriangles
    val wireColor = when (style) {
        Mesh3DRenderStyle.LIQUID_GOLD, Mesh3DRenderStyle.ROYAL_MEHENDI -> Color(0xFFFFD54F)
        Mesh3DRenderStyle.CYBER_TERMINATOR -> Color(0xFFFF1744)
        Mesh3DRenderStyle.ICE_CRYSTAL -> Color(0xFF81D4FA)
        Mesh3DRenderStyle.LAVA_MAGMA -> Color(0xFFFF6D00)
        else -> accent
    }

    if (pts.isNotEmpty() && tris.isNotEmpty()) {
        val path = ComposePath()
        tris.forEachIndexed { idx, tri ->
            if (tri.a < pts.size && tri.b < pts.size && tri.c < pts.size) {
                val p1 = pts[tri.a]
                val p2 = pts[tri.b]
                val p3 = pts[tri.c]
                path.reset()
                path.moveTo(p1.x * w, p1.y * h)
                path.lineTo(p2.x * w, p2.y * h)
                path.lineTo(p3.x * w, p3.y * h)
                path.close()

                val depthShade = (1f - (p1.z + p2.z + p3.z) * 1.6f).coerceIn(0.25f, 1.0f)
                when (style) {
                    Mesh3DRenderStyle.LIQUID_GOLD -> {
                        drawPath(path, Color(0xFFFFC107).copy(alpha = 0.24f * depthShade))
                    }
                    Mesh3DRenderStyle.CHROMATIC_DIAMOND -> {
                        val shimmer = ((idx % 3) * 0.2f + phase) % 1f
                        val tint = if (idx % 2 == 0) Color(0xFF00E5FF) else Color(0xFFE040FB)
                        drawPath(path, tint.copy(alpha = (0.14f + 0.14f * shimmer) * depthShade))
                    }
                    Mesh3DRenderStyle.VELVET_NOIR -> {
                        drawPath(path, Color(0xFF14151B).copy(alpha = 0.34f * depthShade))
                    }
                    Mesh3DRenderStyle.PRISM_GLASS -> {
                        drawPath(path, Color.White.copy(alpha = 0.16f * depthShade))
                    }
                    else -> Unit
                }
                if (style != Mesh3DRenderStyle.NEON_CONTOUR || idx % 2 == 0) {
                    drawPath(
                        path = path,
                        color = wireColor.copy(alpha = (0.42f * depthShade * pulse).coerceIn(0.15f, 0.78f)),
                        style = Stroke(width = 0.9.dp.toPx())
                    )
                }
            }
        }
        // Highlight key mesh contour curves (eyebrows, oval, lips)
        val drawContour = { loop: List<MeshPoint3DNormalized>, c: Color, closeLoop: Boolean ->
            if (loop.size >= 2) {
                val cp = ComposePath().apply {
                    moveTo(loop.first().x * w, loop.first().y * h)
                    for (i in 1 until loop.size) lineTo(loop[i].x * w, loop[i].y * h)
                    if (closeLoop) close()
                }
                drawPath(cp, c, style = Stroke(width = 1.6.dp.toPx(), cap = StrokeCap.Round))
            }
        }
        drawContour(face.faceOvalPoints, wireColor.copy(alpha = 0.65f), true)
        drawContour(face.leftEyebrowPoints, wireColor.copy(alpha = 0.82f), false)
        drawContour(face.rightEyebrowPoints, wireColor.copy(alpha = 0.82f), false)
        if (style == Mesh3DRenderStyle.TRIBAL_ART || style == Mesh3DRenderStyle.ROYAL_MEHENDI) {
            // Desi forehead bindi / tilak + cheek filigree nodes
            val nx = face.noseX * w
            val ey = (face.leftEyeY + face.rightEyeY) * 0.5f * h
            val foreheadY = ey - face.height * h * 0.14f
            drawCircle(Color(0xFFFF1744), radius = face.width * w * 0.032f, center = Offset((face.leftEyeX + face.rightEyeX) * 0.5f * w, foreheadY))
            drawCircle(Color(0xFFFFD54F), radius = face.width * w * 0.044f, center = Offset((face.leftEyeX + face.rightEyeX) * 0.5f * w, foreheadY), style = Stroke(width = 1.5.dp.toPx()))
            drawCircle(wireColor.copy(alpha = 0.85f), radius = face.width * w * 0.02f, center = Offset(nx, face.noseY * h))
        }
    } else {
        // Responsive 3D oval HUD fallback when face is distant
        val cx = face.centerX * w
        val cy = face.centerY * h
        val fw = face.width * w
        val fh = face.height * h
        rotate(degrees = face.rollDeg, pivot = Offset(cx, cy)) {
            drawOval(
                color = wireColor.copy(alpha = 0.55f),
                topLeft = Offset(cx - fw * 0.45f, cy - fh * 0.48f),
                size = Size(fw * 0.9f, fh * 0.96f),
                style = Stroke(width = 1.8.dp.toPx())
            )
        }
    }
}

private fun DrawScope.draw3DParticles(
    particleFx: Particle3DFxType,
    accent: Color,
    phase: Float,
    pulse: Float,
    w: Float,
    h: Float,
    mouthBoost: Boolean
) {
    val mult = if (mouthBoost) 1.35f else 1f
    when (particleFx) {
        Particle3DFxType.NONE -> Unit
        Particle3DFxType.GOLD_SPARKLES, Particle3DFxType.FIREFLIES -> {
            val count = if (particleFx == Particle3DFxType.FIREFLIES) 20 else 28
            val clr = if (particleFx == Particle3DFxType.FIREFLIES) Color(0xFFFFF176) else Color(0xFFFFD54F)
            for (i in 0 until count) {
                val seed = i * 0.618f
                val x = ((seed * 17f + sin((phase + seed) * 6.28f) * 0.09f) % 1f) * w
                val y = (((i * 0.37f) + phase * 0.48f) % 1f) * h
                val r = (3.dp.toPx() + (i % 5) * 1.5.dp.toPx()) * pulse * mult
                drawCircle(clr.copy(alpha = 0.72f), radius = r, center = Offset(x, y))
                drawCircle(Color.White.copy(alpha = 0.88f), radius = r * 0.38f, center = Offset(x, y))
            }
        }
        Particle3DFxType.SAKURA_PETALS -> {
            for (i in 0 until 22) {
                val x = (((i * 0.29f) + phase * 0.3f + sin(phase * 6.28f + i) * 0.08f) % 1f) * w
                val y = (((i * 0.41f) + phase * 0.75f) % 1f) * h
                rotate(degrees = (phase * 360f + i * 42f), pivot = Offset(x, y)) {
                    drawOval(
                        color = Color(0xFFFF80AB).copy(alpha = 0.78f),
                        topLeft = Offset(x - 8.dp.toPx(), y - 4.dp.toPx()),
                        size = Size(16.dp.toPx(), 8.dp.toPx())
                    )
                }
            }
        }
        Particle3DFxType.SNOWFALL -> {
            for (i in 0 until 32) {
                val x = (((i * 0.31f) + sin(phase * 6.28f + i) * 0.04f) % 1f) * w
                val y = (((i * 0.23f) + phase * 0.8f) % 1f) * h
                drawCircle(Color.White.copy(alpha = 0.72f), radius = (2.dp.toPx() + (i % 4) * 1.4.dp.toPx()), center = Offset(x, y))
            }
        }
        Particle3DFxType.MONSOON_RAIN, Particle3DFxType.NEON_RAIN -> {
            val isNeon = particleFx == Particle3DFxType.NEON_RAIN
            val count = if (isNeon) 18 else 26
            val streakColor = if (isNeon) accent.copy(alpha = 0.52f) else Color(0xFF90CAF9).copy(alpha = 0.48f)
            for (i in 0 until count) {
                val x = ((i + 0.5f) / count.toFloat()) * w
                val y = (((i * 0.31f) + phase * (if (isNeon) 1.35f else 1.85f)) % 1f) * h
                val len = if (isNeon) 52.dp.toPx() else 36.dp.toPx()
                drawLine(
                    brush = Brush.verticalGradient(listOf(Color.Transparent, streakColor)),
                    start = Offset(x, y - len),
                    end = Offset(x - if (!isNeon) 6.dp.toPx() else 0f, y),
                    strokeWidth = (if (isNeon) 2.2f else 1.5f).dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        Particle3DFxType.FLOATING_HEARTS -> {
            for (i in 0 until 16) {
                val x = (((i * 0.33f) + sin(phase * 6.28f + i) * 0.06f) % 1f) * w
                val y = (1f - (((i * 0.27f) + phase * 0.85f) % 1f)) * h
                val r = 7.dp.toPx() * mult
                drawCircle(Color(0xFFFF4081).copy(alpha = 0.78f), radius = r, center = Offset(x - r * 0.45f, y))
                drawCircle(Color(0xFFFF1744).copy(alpha = 0.78f), radius = r, center = Offset(x + r * 0.45f, y))
            }
        }
        Particle3DFxType.STARFIELD_WARP -> {
            val cx = w / 2f
            val cy = h / 2f
            for (i in 0 until 26) {
                val ang = (i * 13.84f) * (Math.PI / 180.0).toFloat()
                val dist = (((i * 0.19f) + phase) % 1f) * (w * 0.65f)
                val sx = cx + cos(ang) * dist
                val sy = cy + sin(ang) * dist
                val ex = cx + cos(ang) * (dist + 22.dp.toPx() * mult)
                val ey = cy + sin(ang) * (dist + 22.dp.toPx() * mult)
                drawLine(accent.copy(alpha = 0.75f), Offset(sx, sy), Offset(ex, ey), strokeWidth = 2.dp.toPx())
            }
        }
        Particle3DFxType.CYBER_SCANLINES -> {
            val lineY = phase * h
            drawLine(
                brush = Brush.horizontalGradient(listOf(Color.Transparent, accent.copy(alpha = 0.85f), Color.Transparent)),
                start = Offset(0f, lineY),
                end = Offset(w, lineY),
                strokeWidth = 2.6.dp.toPx()
            )
            var gridY = 0f
            while (gridY < h) {
                drawLine(accent.copy(alpha = 0.08f), Offset(0f, gridY), Offset(w, gridY), strokeWidth = 1f)
                gridY += 30.dp.toPx()
            }
        }
        Particle3DFxType.RGB_PRISM_GLOW -> {
            val colors = listOf(Color(0xFFFF1744), Color(0xFFFFEA00), Color(0xFF00E676), Color(0xFF00E5FF), Color(0xFFD500F9))
            drawRect(
                brush = Brush.sweepGradient(colors = colors.map { it.copy(alpha = 0.16f) }, center = Offset(w / 2f, h / 2f))
            )
        }
        Particle3DFxType.FESTIVAL_CONFETTI, Particle3DFxType.DIYA_SPARKS -> {
            val confetti = if (particleFx == Particle3DFxType.DIYA_SPARKS) {
                listOf(Color(0xFFFFD54F), Color(0xFFFF9100), Color(0xFFFF5722), Color(0xFFFFE082))
            } else {
                listOf(Color(0xFFFF6D00), Color(0xFFFF1744), Color(0xFF00E676), Color(0xFF00E5FF), Color(0xFFFFD600), Color(0xFFE040FB))
            }
            for (i in 0 until 30) {
                val x = (((i * 0.27f) + sin(phase * 6.28f + i) * 0.06f) % 1f) * w
                val y = (((i * 0.37f) + phase * 0.82f) % 1f) * h
                val clr = confetti[i % confetti.size]
                rotate(degrees = phase * 360f + i * 25f, pivot = Offset(x, y)) {
                    drawRoundRect(
                        color = clr.copy(alpha = 0.86f),
                        topLeft = Offset(x - 5.dp.toPx(), y - 3.dp.toPx()),
                        size = Size(10.dp.toPx(), 6.dp.toPx()),
                        cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx())
                    )
                }
            }
        }
        Particle3DFxType.LIGHTNING_ARCS -> {
            if (phase < 0.32f || (phase in 0.55f..0.78f)) {
                val arc = ComposePath().apply {
                    moveTo(w * 0.25f, 0f)
                    lineTo(w * 0.34f + sin(phase * 30f) * 28f, h * 0.24f)
                    lineTo(w * 0.22f, h * 0.45f)
                    lineTo(w * 0.36f, h * 0.68f)
                }
                drawPath(arc, accent.copy(alpha = 0.82f), style = Stroke(width = 2.4.dp.toPx(), cap = StrokeCap.Round))
            }
        }
    }
}

private fun DrawScope.drawTracked3DFaceMask(
    mask: Face3DMaskType,
    face: NormalizedFace3D,
    accent: Color,
    phase: Float,
    pulse: Float
) {
    val w = size.width
    val h = size.height
    val cx = face.centerX * w
    val cy = face.centerY * h
    val fw = face.width * w
    val fh = face.height * h
    val lx = face.leftEyeX * w
    val ly = face.leftEyeY * h
    val rx = face.rightEyeX * w
    val ry = face.rightEyeY * h
    val nx = face.noseX * w
    val ny = face.noseY * h
    val mx = face.mouthX * w
    val my = face.mouthY * h
    val eyeMidX = (lx + rx) / 2f
    val eyeMidY = (ly + ry) / 2f
    val eyeSpan = abs(rx - lx).coerceAtLeast(fw * 0.32f)

    // Convenience helper to project 3D offsets relative to head center using full Yaw/Pitch/Roll
    fun p3(dx: Float, dy: Float, dz: Float) = Perspective3DMath.projectLocalPoint(
        originX = cx,
        originY = cy,
        scale = fw,
        lx = dx,
        ly = dy,
        lz = dz,
        yawDeg = face.yawDeg,
        pitchDeg = face.pitchDeg,
        rollDeg = face.rollDeg
    )

    when (mask) {
        Face3DMaskType.NONE -> Unit

        Face3DMaskType.GOLDEN_CROWN, Face3DMaskType.DIAMOND_TIARA -> {
            val isDiamond = mask == Face3DMaskType.DIAMOND_TIARA
            val pL = p3(-0.44f, -0.62f, -0.05f)
            val pLTip = p3(-0.38f, -0.96f, -0.14f)
            val pV1 = p3(-0.18f, -0.76f, -0.18f)
            val pCenterTip = p3(0f, -1.08f * pulse.coerceAtMost(1.04f), -0.24f)
            val pV2 = p3(0.18f, -0.76f, -0.18f)
            val pRTip = p3(0.38f, -0.96f, -0.14f)
            val pR = p3(0.44f, -0.62f, -0.05f)
            // Back rim depth ring
            val crownPath = ComposePath().apply {
                moveTo(pL.x, pL.y); lineTo(pLTip.x, pLTip.y); lineTo(pV1.x, pV1.y)
                lineTo(pCenterTip.x, pCenterTip.y); lineTo(pV2.x, pV2.y)
                lineTo(pRTip.x, pRTip.y); lineTo(pR.x, pR.y); close()
            }
            val bodyBrush = if (isDiamond) {
                Brush.linearGradient(listOf(Color(0xFFE0F7FA), Color(0xFF80DEEA), Color(0xFFE1F5FE)))
            } else {
                Brush.linearGradient(listOf(Color(0xFFFFD54F), Color(0xFFFFA000), Color(0xFFFFECB3)))
            }
            drawPath(crownPath, brush = bodyBrush)
            drawPath(crownPath, color = if (isDiamond) Color.White else Color(0xFFFFF8E1), style = Stroke(width = 2.dp.toPx()))
            // 3D Floating Crown Gems
            val gemColor = if (isDiamond) Color(0xFF00E5FF) else Color(0xFFFF1744)
            drawCircle(gemColor, radius = fw * 0.042f, center = Offset(pCenterTip.x, pCenterTip.y))
            drawCircle(Color(0xFF00E5FF), radius = fw * 0.028f, center = Offset(pLTip.x, pLTip.y))
            drawCircle(Color(0xFF00E5FF), radius = fw * 0.028f, center = Offset(pRTip.x, pRTip.y))
        }

        Face3DMaskType.MAHARAJ_PAGDI, Face3DMaskType.PEACOCK_PLUME -> {
            val isPeacock = mask == Face3DMaskType.PEACOCK_PLUME
            val foldBack = p3(0f, -0.74f, 0.06f)
            val jewel = p3(0f, -0.82f, -0.28f)
            if (isPeacock) {
                // Multi-feather 3D fanned plume + golden kalgi
                val colors = listOf(Color(0xFF00BFA5), Color(0xFF00E5FF), Color(0xFFFFD54F), Color(0xFF651FFF))
                for (i in -3..3) {
                    val tip = p3(i * 0.16f, -1.16f + abs(i) * 0.06f, -0.18f)
                    val base = p3(0f, -0.66f, -0.14f)
                    drawLine(colors[abs(i) % colors.size], Offset(base.x, base.y), Offset(tip.x, tip.y), strokeWidth = 3.dp.toPx())
                    drawCircle(Color(0xFF00E5FF), radius = fw * 0.04f, center = Offset(tip.x, tip.y))
                    drawCircle(Color(0xFFFFD54F), radius = fw * 0.02f, center = Offset(tip.x, tip.y))
                }
            } else {
                drawOval(
                    brush = Brush.linearGradient(listOf(Color(0xFFFF6D00), Color(0xFFFFD54F), Color(0xFFD50000))),
                    topLeft = Offset(foldBack.x - fw * 0.56f, foldBack.y - fh * 0.22f),
                    size = Size(fw * 1.12f, fh * 0.34f)
                )
            }
            drawCircle(Color(0xFFFFD54F), radius = fw * 0.06f * pulse, center = Offset(jewel.x, jewel.y))
            drawCircle(Color(0xFFFF1744), radius = fw * 0.032f, center = Offset(jewel.x, jewel.y))
        }

        Face3DMaskType.NEON_VISOR, Face3DMaskType.SUNGLASSES_RETRO -> {
            val isRetro = mask == Face3DMaskType.SUNGLASSES_RETRO
            if (isRetro) {
                val frameL = p3(-0.22f, -0.12f, -0.22f)
                val frameR = p3(0.22f, -0.12f, -0.22f)
                val rad = eyeSpan * 0.42f
                drawCircle(Color(0xFF1A1A22).copy(alpha = 0.88f), radius = rad, center = Offset(frameL.x, frameL.y))
                drawCircle(Color(0xFF1A1A22).copy(alpha = 0.88f), radius = rad, center = Offset(frameR.x, frameR.y))
                drawCircle(Color(0xFFFFD54F), radius = rad, center = Offset(frameL.x, frameL.y), style = Stroke(3.dp.toPx()))
                drawCircle(Color(0xFFFFD54F), radius = rad, center = Offset(frameR.x, frameR.y), style = Stroke(3.dp.toPx()))
                drawLine(Color(0xFFFFD54F), Offset(frameL.x + rad * 0.8f, frameL.y), Offset(frameR.x - rad * 0.8f, frameR.y), strokeWidth = 3.dp.toPx())
            } else {
                val tl = p3(-0.46f, -0.22f, -0.24f)
                val tr = p3(0.46f, -0.22f, -0.24f)
                val br = p3(0.42f, -0.02f, -0.24f)
                val bl = p3(-0.42f, -0.02f, -0.24f)
                val visor = ComposePath().apply {
                    moveTo(tl.x, tl.y); lineTo(tr.x, tr.y); lineTo(br.x, br.y); lineTo(bl.x, bl.y); close()
                }
                drawPath(visor, Brush.horizontalGradient(listOf(accent.copy(alpha = 0.65f), Color(0xFF00E5FF).copy(alpha = 0.72f), Color(0xFFE040FB).copy(alpha = 0.65f))))
                drawPath(visor, Color.White.copy(alpha = 0.9f), style = Stroke(width = 2.4.dp.toPx()))
                val sweep = ((phase * 2f) % 1f)
                drawLine(
                    Color.White.copy(alpha = 0.85f),
                    Offset(tl.x + (tr.x - tl.x) * sweep, tl.y),
                    Offset(bl.x + (br.x - bl.x) * sweep, bl.y),
                    strokeWidth = 3.dp.toPx()
                )
            }
        }

        Face3DMaskType.PUPPY_EARS -> {
            val lBase = p3(-0.42f, -0.45f, 0.08f)
            val rBase = p3(0.42f, -0.45f, 0.08f)
            val lTip = p3(-0.62f, 0.02f, 0.02f)
            val rTip = p3(0.62f, 0.02f, 0.02f)
            drawLine(Color(0xFF6D4C41), Offset(lBase.x, lBase.y), Offset(lTip.x, lTip.y), strokeWidth = fw * 0.24f, cap = StrokeCap.Round)
            drawLine(Color(0xFF6D4C41), Offset(rBase.x, rBase.y), Offset(rTip.x, rTip.y), strokeWidth = fw * 0.24f, cap = StrokeCap.Round)
            drawOval(Color(0xFF212121), topLeft = Offset(nx - fw * 0.09f, ny - fh * 0.055f), size = Size(fw * 0.18f, fh * 0.11f))
            if (face.isMouthOpen || face.smileProb > 0.55f) {
                drawOval(Color(0xFFFF80AB), topLeft = Offset(mx - fw * 0.07f, my - fh * 0.01f), size = Size(fw * 0.14f, fh * 0.12f * pulse))
            }
        }

        Face3DMaskType.BUNNY_EARS -> {
            val lBase = p3(-0.22f, -0.60f, -0.04f)
            val lTop = p3(-0.28f, -1.24f, -0.10f)
            val rBase = p3(0.22f, -0.60f, -0.04f)
            val rTop = p3(0.28f, -1.24f, -0.10f)
            drawLine(Color.White, Offset(lBase.x, lBase.y), Offset(lTop.x, lTop.y), strokeWidth = fw * 0.18f, cap = StrokeCap.Round)
            drawLine(Color(0xFFF48FB1), Offset(lBase.x, lBase.y), Offset(lTop.x, lTop.y), strokeWidth = fw * 0.09f, cap = StrokeCap.Round)
            drawLine(Color.White, Offset(rBase.x, rBase.y), Offset(rTop.x, rTop.y), strokeWidth = fw * 0.18f, cap = StrokeCap.Round)
            drawLine(Color(0xFFF48FB1), Offset(rBase.x, rBase.y), Offset(rTop.x, rTop.y), strokeWidth = fw * 0.09f, cap = StrokeCap.Round)
        }

        Face3DMaskType.DEVIL_HORNS, Face3DMaskType.SAMURAI_KABUTO -> {
            val isSamurai = mask == Face3DMaskType.SAMURAI_KABUTO
            val primary = if (isSamurai) Color(0xFFFFD54F) else Color(0xFFFF1744)
            val secondary = if (isSamurai) Color(0xFFFF6D00) else Color(0xFFB71C1C)
            val lIn = p3(-0.18f, -0.60f, -0.12f)
            val lOut = p3(-0.32f, -0.58f, -0.08f)
            val lTip = p3(if (isSamurai) -0.52f else -0.40f, if (isSamurai) -1.04f else -0.96f, -0.22f)
            val rIn = p3(0.18f, -0.60f, -0.12f)
            val rOut = p3(0.32f, -0.58f, -0.08f)
            val rTip = p3(if (isSamurai) 0.52f else 0.40f, if (isSamurai) -1.04f else -0.96f, -0.22f)
            val leftHorn = ComposePath().apply { moveTo(lIn.x, lIn.y); lineTo(lTip.x, lTip.y); lineTo(lOut.x, lOut.y); close() }
            val rightHorn = ComposePath().apply { moveTo(rIn.x, rIn.y); lineTo(rTip.x, rTip.y); lineTo(rOut.x, rOut.y); close() }
            drawPath(leftHorn, Brush.verticalGradient(listOf(primary, secondary)))
            drawPath(rightHorn, Brush.verticalGradient(listOf(primary, secondary)))
            if (isSamurai) {
                val centerGem = p3(0f, -0.68f, -0.22f)
                drawCircle(Color(0xFFFF1744), radius = fw * 0.055f, center = Offset(centerGem.x, centerGem.y))
            }
        }

        Face3DMaskType.ANGEL_HALO -> {
            val haloCenter = p3(0f, -0.92f + sin(phase * 6.28f) * 0.03f, -0.14f)
            val hw = fw * 0.44f * pulse
            val hh = fh * 0.11f
            drawOval(Color(0xFFFFF59D).copy(alpha = 0.45f), topLeft = Offset(haloCenter.x - hw, haloCenter.y - hh), size = Size(hw * 2f, hh * 2f), style = Stroke(12.dp.toPx()))
            drawOval(Color.White, topLeft = Offset(haloCenter.x - hw, haloCenter.y - hh), size = Size(hw * 2f, hh * 2f), style = Stroke(3.5.dp.toPx()))
        }

        Face3DMaskType.ANIME_BLUSH_HEARTS, Face3DMaskType.CAT_WHISKERS, Face3DMaskType.FOX_MASK -> {
            drawOval(Color(0xFFFF4081).copy(alpha = 0.45f), topLeft = Offset(lx - fw * 0.14f, ly + fh * 0.11f), size = Size(fw * 0.24f, fh * 0.10f))
            drawOval(Color(0xFFFF4081).copy(alpha = 0.45f), topLeft = Offset(rx - fw * 0.10f, ry + fh * 0.11f), size = Size(fw * 0.24f, fh * 0.10f))
            if (mask == Face3DMaskType.CAT_WHISKERS || mask == Face3DMaskType.FOX_MASK) {
                val whiskerClr = if (mask == Face3DMaskType.FOX_MASK) Color(0xFFFF7043) else Color.White.copy(alpha = 0.88f)
                for (i in -1..1) {
                    drawLine(whiskerClr, Offset(nx - fw * 0.18f, ny + i * fh * 0.04f), Offset(nx - fw * 0.44f, ny + i * fh * 0.08f), strokeWidth = 2.dp.toPx())
                    drawLine(whiskerClr, Offset(nx + fw * 0.18f, ny + i * fh * 0.04f), Offset(nx + fw * 0.44f, ny + i * fh * 0.08f), strokeWidth = 2.dp.toPx())
                }
            }
            if (mask == Face3DMaskType.FOX_MASK) {
                val earL = p3(-0.34f, -0.90f, -0.06f)
                val earR = p3(0.34f, -0.90f, -0.06f)
                drawCircle(Color(0xFFFF7043), radius = fw * 0.12f, center = Offset(earL.x, earL.y))
                drawCircle(Color(0xFFFF7043), radius = fw * 0.12f, center = Offset(earR.x, earR.y))
            }
        }

        Face3DMaskType.FLOWER_CROWN -> {
            val flowerColors = listOf(Color(0xFFFF80AB), Color(0xFFFFD54F), Color(0xFFE040FB), Color(0xFF69F0AE), Color(0xFFFF5252))
            for (i in -3..3) {
                val pt = p3(i * 0.13f, -0.66f + abs(i) * 0.03f, -0.18f + abs(i) * 0.04f)
                val clr = flowerColors[abs(i) % flowerColors.size]
                drawCircle(clr, radius = fw * 0.065f * pulse, center = Offset(pt.x, pt.y))
                drawCircle(Color(0xFFFFF59D), radius = fw * 0.025f, center = Offset(pt.x, pt.y))
            }
        }

        Face3DMaskType.LASER_EYES, Face3DMaskType.FIRE_EYES -> {
            val isLaser = mask == Face3DMaskType.LASER_EYES
            val beamColor = if (isLaser) Color(0xFF00E5FF) else Color(0xFFFF5722)
            drawCircle(beamColor.copy(alpha = 0.85f), radius = fw * 0.06f * pulse, center = Offset(lx, ly))
            drawCircle(beamColor.copy(alpha = 0.85f), radius = fw * 0.06f * pulse, center = Offset(rx, ry))
            if (isLaser || face.isMouthOpen) {
                drawLine(beamColor.copy(alpha = 0.8f), Offset(lx, ly), Offset(lx - w * 0.15f, h), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
                drawLine(beamColor.copy(alpha = 0.8f), Offset(rx, ry), Offset(rx + w * 0.15f, h), strokeWidth = 6.dp.toPx(), cap = StrokeCap.Round)
            }
        }

        Face3DMaskType.BUTTERFLY_HALO -> {
            val palette = listOf(Color(0xFFE040FB), Color(0xFF00E5FF), Color(0xFFFFD54F), Color(0xFFFF4081))
            for (i in 0 until 5) {
                val angle = (phase * 6.28f) + i * 1.25f
                val bx = cx + cos(angle) * fw * 0.62f
                val by = cy - fh * 0.44f + sin(angle * 2f) * fh * 0.12f
                val clr = palette[i % palette.size]
                drawCircle(clr.copy(alpha = 0.86f), radius = fw * 0.048f * pulse, center = Offset(bx - 5.dp.toPx(), by))
                drawCircle(clr.copy(alpha = 0.86f), radius = fw * 0.048f * pulse, center = Offset(bx + 5.dp.toPx(), by))
            }
        }

        Face3DMaskType.ASTRONAUT_HUD, Face3DMaskType.CYBER_ANIME_MASK -> {
            val isHud = mask == Face3DMaskType.ASTRONAUT_HUD
            val ringRadius = fw * (if (isHud) 0.72f else 0.56f)
            rotate(degrees = phase * 360f, pivot = Offset(cx, cy)) {
                drawCircle(
                    color = accent.copy(alpha = 0.7f),
                    radius = ringRadius,
                    center = Offset(cx, cy),
                    style = Stroke(width = 2.6.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            if (isHud) {
                drawCircle(Color(0xFF00E5FF).copy(alpha = 0.12f), radius = ringRadius * 0.96f, center = Offset(cx, cy))
            }
        }

        Face3DMaskType.HOLI_AURA -> {
            drawCircle(Color(0xFFFF1744).copy(alpha = 0.34f), radius = fw * 0.2f, center = Offset(lx - fw * 0.08f, ly + fh * 0.16f))
            drawCircle(Color(0xFF00E676).copy(alpha = 0.32f), radius = fw * 0.2f, center = Offset(rx + fw * 0.08f, ry + fh * 0.16f))
            drawCircle(Color(0xFFFFD600).copy(alpha = 0.28f), radius = fw * 0.18f, center = Offset(nx, eyeMidY - fh * 0.16f))
        }
    }
}

/**
 * High-craft Spring-Physics 3D & AI Lens Selector Strip for Camera & DM Photo Editor.
 * (Curated 1st-party 228+ lenses with direct Browse & AR Scan shortcuts — NO public filter creator.)
 */
@Composable
fun Snapchat3DFilterBar(
    lenses: List<Snapchat3DLensPreset>,
    selectedLens: Snapchat3DLensPreset,
    onSelectLens: (Snapchat3DLensPreset) -> Unit,
    onOpenBrowser: () -> Unit = {},
    modifier: Modifier = Modifier
) {
    val reducedMotion = rememberReducedMotionEnabled()
    val haptic = LocalHapticFeedback.current
    LazyRow(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentPadding = PaddingValues(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        item(key = "__browse_all_220") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .bounceClick(pressedScale = 0.92f)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onOpenBrowser()
                    }
                    .padding(horizontal = 2.dp)
                    .testTag("open_all_filters_button")
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF1F2330),
                    border = BorderStroke(1.5.dp, Brush.linearGradient(listOf(Color(0xFF00E5FF), Color(0xFFE040FB)))),
                    modifier = Modifier.size(50.dp)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(Icons.Default.AutoAwesome, contentDescription = "Browse All 220+ Filters", tint = Color(0xFF00E5FF), modifier = Modifier.size(22.dp))
                    }
                }
                Spacer(modifier = Modifier.height(3.dp))
                Text("220+ All", color = Color(0xFF00E5FF), fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
        }

        items(lenses.take(45), key = { it.id }) { lens ->
            val isSel = lens.id == selectedLens.id
            val accent = Color(lens.accentColorHex)
            val scale by animateFloatAsState(
                targetValue = if (isSel) 1.1f else 1f,
                animationSpec = SocialMotion.springPop(reducedMotion),
                label = "lens_scale"
            )
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(58.dp)
                    .graphicsLayer { scaleX = scale; scaleY = scale }
                    .bounceClick(pressedScale = 0.93f)
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onSelectLens(lens)
                    }
                    .testTag("ar_lens_${lens.id}")
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Surface(
                        shape = CircleShape,
                        color = if (isSel) accent.copy(alpha = 0.28f) else Color.Black.copy(alpha = 0.56f),
                        border = BorderStroke(
                            width = if (isSel) 2.4.dp else 1.2.dp,
                            brush = if (isSel) {
                                Brush.sweepGradient(listOf(accent, Color.White, Color(0xFF00E5FF), accent))
                            } else {
                                Brush.linearGradient(listOf(Color.White.copy(alpha = 0.3f), Color.White.copy(alpha = 0.3f)))
                            }
                        ),
                        modifier = Modifier.size(if (isSel) 54.dp else 48.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(lens.emoji, fontSize = if (isSel) 22.sp else 19.sp)
                        }
                    }
                    if (lens.aiMode != AiFilterMode.NONE || lens.meshStyle != Mesh3DRenderStyle.NONE) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = if (lens.meshStyle != Mesh3DRenderStyle.NONE) Color(0xFF00E5FF) else Color(0xFFE040FB),
                            modifier = Modifier
                                .align(Alignment.BottomCenter)
                                .offset(y = 3.dp)
                        ) {
                            Text(
                                text = if (lens.meshStyle != Mesh3DRenderStyle.NONE) "3D" else "AI",
                                color = Color.Black,
                                fontSize = 7.5.sp,
                                fontWeight = FontWeight.ExtraBold,
                                modifier = Modifier.padding(horizontal = 4.dp, vertical = 1.dp)
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(5.dp))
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
 * Full 228+ Curated 3D AR Mesh & AI Filter Browser Sheet + Live 3D Face AR Scanner toggle.
 * Public filter creation has been completely removed.
 */
@kotlin.OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InstagramEffectsDiscoverySheet(
    lenses: List<Snapchat3DLensPreset>,
    selectedLens: Snapchat3DLensPreset,
    onSelectLens: (Snapchat3DLensPreset) -> Unit,
    isArScanActive: Boolean = false,
    onToggleArScan: () -> Unit = {},
    onDismiss: () -> Unit
) {
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = Color(0xFF101218),
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.28f)) }
    ) {
        EffectsDiscoverySheetContent(
            lenses = lenses,
            selectedLens = selectedLens,
            onSelectLens = onSelectLens,
            isArScanActive = isArScanActive,
            onToggleArScan = onToggleArScan,
            onDismiss = onDismiss
        )
    }
}

@Composable
fun EffectsDiscoverySheetContent(
    lenses: List<Snapchat3DLensPreset>,
    selectedLens: Snapchat3DLensPreset,
    onSelectLens: (Snapchat3DLensPreset) -> Unit,
    isArScanActive: Boolean = false,
    onToggleArScan: () -> Unit = {},
    onDismiss: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    LaunchedEffect(Unit) { Snapchat3DFilterStore.ensureLoaded(context) }
    val favIds by Snapchat3DFilterStore.favoriteIdsFlow.collectAsState()

    var selectedCategory by remember { mutableStateOf(LensCategory.ALL) }
    var searchQuery by remember { mutableStateOf("") }
    var showSearchField by remember { mutableStateOf(false) }

    val filteredLenses = remember(lenses, selectedCategory, searchQuery, favIds) {
        val byCat = when (selectedCategory) {
            LensCategory.ALL -> lenses
            LensCategory.TRENDING -> lenses.filter { it.isTrending || it.maskType != Face3DMaskType.NONE }
            LensCategory.SAVED -> lenses.filter { it.id in favIds }
            else -> lenses.filter { it.category == selectedCategory }
        }
        val q = searchQuery.trim()
        if (q.isBlank()) byCat else byCat.filter {
            it.name.contains(q, ignoreCase = true) ||
                it.category.label.contains(q, ignoreCase = true) ||
                it.aiMode.label.contains(q, ignoreCase = true)
        }
    }

    Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 420.dp, max = 600.dp)
                .navigationBarsPadding()
                .padding(horizontal = 14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "3D AR & AI Studio (${lenses.size})",
                        color = Color.White,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    Text(
                        text = "468-pt 3D Face Mesh & AI Lenses",
                        color = Color.White.copy(alpha = 0.6f),
                        fontSize = 11.sp
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { showSearchField = !showSearchField }, modifier = Modifier.size(34.dp)) {
                        Icon(Icons.Default.Search, contentDescription = "Search effects", tint = Color.White)
                    }
                    FilledTonalButton(
                        onClick = {
                            onToggleArScan()
                            onDismiss()
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = if (isArScanActive) Color(0xFF00E5FF) else Color(0xFF1E293B),
                            contentColor = if (isArScanActive) Color.Black else Color(0xFF00E5FF)
                        ),
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp),
                        modifier = Modifier
                            .height(32.dp)
                            .testTag("effects_sheet_ar_scan_button")
                    ) {
                        Icon(Icons.Default.CenterFocusStrong, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(if (isArScanActive) "Scanning 3D" else "AR Scan", fontSize = 11.5.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }

            AnimatedVisibility(visible = showSearchField, enter = fadeIn(), exit = fadeOut()) {
                Column {
                    Spacer(modifier = Modifier.height(6.dp))
                    OutlinedTextField(
                        value = searchQuery,
                        onValueChange = { searchQuery = it },
                        placeholder = { Text("Search 228+ 3D AR & AI filters...", fontSize = 13.sp) },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                LensCategory.entries.forEach { cat ->
                    val active = selectedCategory == cat
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier
                            .clickable { selectedCategory = cat }
                            .padding(vertical = 4.dp)
                    ) {
                        Text(
                            text = cat.label.uppercase(),
                            color = if (active) Color.White else Color.White.copy(alpha = 0.55f),
                            fontWeight = if (active) FontWeight.ExtraBold else FontWeight.SemiBold,
                            fontSize = 11.5.sp
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Box(
                            modifier = Modifier
                                .width(if (active) 28.dp else 0.dp)
                                .height(2.dp)
                                .background(if (active) Color(0xFF00E5FF) else Color.Transparent)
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
                    val isFav = lens.id in favIds
                    val accent = Color(lens.accentColorHex)
                    Surface(
                        onClick = {
                            onSelectLens(lens)
                            onDismiss()
                        },
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF1A1D26),
                        border = BorderStroke(
                            width = if (isSel) 2.dp else 0.8.dp,
                            color = if (isSel) Color(0xFF00E5FF) else Color.White.copy(alpha = 0.08f)
                        ),
                        modifier = Modifier.height(120.dp)
                    ) {
                        Box(modifier = Modifier.fillMaxSize()) {
                            IconButton(
                                onClick = { Snapchat3DFilterStore.toggleFavorite(context, lens.id) },
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(28.dp)
                            ) {
                                Icon(
                                    imageVector = if (isFav) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
                                    contentDescription = "Save Effect",
                                    tint = if (isFav) Color(0xFFFFD54F) else Color.White.copy(alpha = 0.45f),
                                    modifier = Modifier.size(15.dp)
                                )
                            }
                            Column(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .padding(8.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(
                                            Brush.radialGradient(
                                                listOf(accent.copy(alpha = 0.48f), Color(0xFF101218))
                                            )
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(lens.emoji, fontSize = 24.sp)
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = lens.name,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                    textAlign = TextAlign.Center
                                )
                                if (lens.aiMode != AiFilterMode.NONE || lens.meshStyle != Mesh3DRenderStyle.NONE) {
                                    Text(
                                        text = when {
                                            lens.meshStyle != Mesh3DRenderStyle.NONE -> "3D MESH"
                                            lens.aiMode.badge.isNotBlank() -> lens.aiMode.badge
                                            else -> "3D AR"
                                        },
                                        color = accent,
                                        fontSize = 9.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
}

/**
 * Bakes the active 3D Face Mesh + 3D AR Props + AI Filter + Color Filter directly onto a captured Bitmap!
 * Downscales huge sensor JPEGs for fast ML Kit face+mesh detection and supports live fallback faces & front-camera mirror parity.
 */
suspend fun bakeSnapchat3DFilterToCache(
    context: Context,
    sourceUri: Uri,
    lens: Snapchat3DLensPreset,
    extraColorFilterId: String = "normal",
    extraColorIntensity: Float = 1f,
    fallbackFaces: List<NormalizedFace3D> = emptyList(),
    isFrontCamera: Boolean = false
): Uri = withContext(Dispatchers.IO) {
    val hasExtraColor = extraColorFilterId != "normal" && extraColorIntensity > 0.01f
    if (lens.id == "none" && !hasExtraColor) return@withContext sourceUri
    try {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use { BitmapFactory.decodeStream(it, null, boundsOpts) }
        val maxTargetDim = if (com.example.utils.DevicePerformanceManager.isConstrained(context)) 1080 else 1440
        var sample = 1
        if (boundsOpts.outWidth > 0 && boundsOpts.outHeight > 0) {
            while ((boundsOpts.outWidth / sample) > maxTargetDim * 2 || (boundsOpts.outHeight / sample) > maxTargetDim * 2) {
                sample *= 2
            }
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val rawStream = context.contentResolver.openInputStream(sourceUri) ?: return@withContext sourceUri
        val decoded = rawStream.use { BitmapFactory.decodeStream(it, null, decodeOpts) } ?: return@withContext sourceUri
        val exifRotated = rotateBitmapIfNeeded(context, sourceUri, decoded)
        val working = prepareWorkingBitmap(exifRotated, mirrorHorizontal = isFrontCamera, maxDim = maxTargetDim)
        if (exifRotated !== decoded && exifRotated !== working) exifRotated.recycle()
        if (decoded !== working) runCatching { decoded.recycle() }

        val w = working.width.toFloat()
        val h = working.height.toFloat()

        // 1. Run dual ML Kit Face + 468-pt FaceMesh detection on properly oriented bitmap
        val inputImage = InputImage.fromBitmap(working, 0)
        val faceDetector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .build()
        )
        val meshDetector = FaceMeshDetection.getClient(
            FaceMeshDetectorOptions.Builder()
                .setUseCase(FaceMeshDetectorOptions.FACE_MESH)
                .build()
        )
        val mlFaces = runCatching { faceDetector.process(inputImage).await() }.getOrDefault(emptyList())
        val mlMeshes = runCatching { meshDetector.process(inputImage).await() }.getOrDefault(emptyList())
        runCatching { faceDetector.close() }
        runCatching { meshDetector.close() }

        val detectedFaces = mergeFacesAndMeshes(mlFaces, mlMeshes, w, h, mirrorX = false)
        val faces = if (detectedFaces.isNotEmpty()) detectedFaces else fallbackFaces

        // 2. Apply LUT color transform (supports lens color preset + extra selected color LUT)
        val colorFiltered = Bitmap.createBitmap(working.width, working.height, Bitmap.Config.ARGB_8888)
        val cCanvas = Canvas(colorFiltered)
        val effIntensity = if (hasExtraColor) extraColorIntensity else 1f
        val colorPreset = Snapchat3DFilterStore.resolveColorPreset(lens.colorPresetId)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        if (hasExtraColor && effIntensity > 0.01f) {
            paint.colorFilter = ColorMatrixColorFilter(
                com.example.filters.InstagramFilterPipeline.buildAndroidColorMatrix(extraColorFilterId, effIntensity)
            )
        } else if (colorPreset.id != "normal") {
            val matrix = buildCombinedAndroidColorMatrix(
                colorPreset,
                ColorAdjustments(),
                1f
            )
            paint.colorFilter = ColorMatrixColorFilter(matrix)
        }
        cCanvas.drawBitmap(working, 0f, 0f, paint)
        if (colorPreset.tintAlpha > 0.01f && colorPreset.tintColor != Color.Transparent) {
            val tintPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = android.graphics.Color.argb(
                    (colorPreset.tintAlpha * 255).roundToInt().coerceIn(0, 120),
                    (colorPreset.tintColor.red * 255).roundToInt(),
                    (colorPreset.tintColor.green * 255).roundToInt(),
                    (colorPreset.tintColor.blue * 255).roundToInt()
                )
            }
            cCanvas.drawRect(0f, 0f, w, h, tintPaint)
        }

        // 3. Apply AI computational filters & 468-pt 3D Face Mesh onto bitmap
        val outBmp = AiBitmapFilterProcessor.applyAiModeAndMeshToCanvas(colorFiltered, lens, faces)
        val canvas = Canvas(outBmp)
        colorFiltered.recycle()

        // 4. Subtle edge depth glow
        val accentArgb = (lens.accentColorHex and 0xFFFFFFFFL).toInt()
        if (lens.depthGlow > 0.08f && lens.aiMode != AiFilterMode.AI_PORTRAIT_BOKEH) {
            val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f, h / 2f, maxOf(w, h) * 0.72f,
                    intArrayOf(android.graphics.Color.TRANSPARENT, (accentArgb and 0x00FFFFFF) or (((lens.depthGlow * 70f).toInt().coerceIn(0, 80)) shl 24)),
                    floatArrayOf(0.48f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w, h, vignette)
        }

        // 5. Render 3D Euler props anchored to faces (with center portrait fallback when mask is active)
        val targetFaces = if (faces.isNotEmpty()) {
            faces
        } else if (lens.maskType != Face3DMaskType.NONE) {
            listOf(defaultPortraitFallbackFace())
        } else {
            emptyList()
        }
        targetFaces.forEach { face ->
            if (lens.maskType != Face3DMaskType.NONE) {
                drawStaticFaceMaskOnCanvas(canvas, lens.maskType, face, w, h, accentArgb)
            }
        }

        // 6. Bake bokeh sparkles / festival confetti / holographic frame if enabled
        if (lens.particleFx != Particle3DFxType.NONE) {
            drawStaticParticlesOnCanvas(canvas, lens.particleFx, accentArgb, w, h)
        }

        val outFile = File(context.cacheDir, "filtered_3d_${UUID.randomUUID()}.jpg")
        FileOutputStream(outFile).use { fos ->
            outBmp.compress(Bitmap.CompressFormat.JPEG, 93, fos)
        }
        working.recycle()
        outBmp.recycle()
        Uri.fromFile(outFile)
    } catch (_: Throwable) {
        sourceUri
    }
}

/**
 * Bakes active 3D AR Mask, 468-pt Mesh overlay, AI Glow, Particles & Color LUT directly into recorded MP4 video frames via Media3 Transformer + OverlayEffect!
 */
@OptIn(UnstableApi::class)
suspend fun bakeVideo3DFilterToCache(
    context: Context,
    sourceUri: Uri,
    lens: Snapchat3DLensPreset,
    extraColorFilterId: String = "normal",
    extraColorIntensity: Float = 1f,
    fallbackFaces: List<NormalizedFace3D> = emptyList()
): Uri = withContext(Dispatchers.IO) {
    val hasExtraColor = extraColorFilterId != "normal" && extraColorIntensity > 0.01f
    if (lens.id == "none" && !hasExtraColor) return@withContext sourceUri

    val outFile = File(context.cacheDir, "video_3d_${UUID.randomUUID()}.mp4")
    val transformed = withTimeoutOrNull(45_000L) {
        runCatching {
            val ow = 720
            val oh = 1280
            val overlayBmp = Bitmap.createBitmap(ow, oh, Bitmap.Config.ARGB_8888)
            val canvas = Canvas(overlayBmp)
            val accentArgb = (lens.accentColorHex and 0xFFFFFFFFL).toInt()
            val wf = ow.toFloat()
            val hf = oh.toFloat()

            if (lens.depthGlow > 0.08f) {
                val vig = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        wf / 2f, hf / 2f, maxOf(wf, hf) * 0.72f,
                        intArrayOf(android.graphics.Color.TRANSPARENT, (accentArgb and 0x00FFFFFF) or (((lens.depthGlow * 90f).toInt().coerceIn(0, 95)) shl 24)),
                        floatArrayOf(0.45f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, wf, hf, vig)
            }

            val targetFaces = if (fallbackFaces.isNotEmpty()) {
                fallbackFaces
            } else if (lens.maskType != Face3DMaskType.NONE || lens.meshStyle != Mesh3DRenderStyle.NONE) {
                listOf(defaultPortraitFallbackFace())
            } else emptyList()

            if (lens.meshStyle != Mesh3DRenderStyle.NONE) {
                targetFaces.forEach { face ->
                    AiBitmapFilterProcessor.drawStatic3DMeshOnCanvas(canvas, lens.meshStyle, face, wf, hf, accentArgb)
                }
            }
            if (lens.maskType != Face3DMaskType.NONE) {
                targetFaces.forEach { face ->
                    drawStaticFaceMaskOnCanvas(canvas, lens.maskType, face, wf, hf, accentArgb)
                }
            }
            if (lens.particleFx != Particle3DFxType.NONE) {
                drawStaticParticlesOnCanvas(canvas, lens.particleFx, accentArgb, wf, hf)
            }

            val videoEffects = ArrayList<Effect>()
            val effIntensity = if (hasExtraColor) extraColorIntensity else 1f
            val colorPreset = Snapchat3DFilterStore.resolveColorPreset(lens.colorPresetId)
            if (hasExtraColor && effIntensity > 0.01f) {
                val cm = com.example.filters.InstagramFilterPipeline.buildColorMatrixArray(
                    com.example.filters.InstagramFilterCatalog.findById(extraColorFilterId),
                    intensity = effIntensity
                )
                val glMat4 = floatArrayOf(
                    cm[0], cm[5], cm[10], cm[15],
                    cm[1], cm[6], cm[11], cm[16],
                    cm[2], cm[7], cm[12], cm[17],
                    cm[4] / 255f, cm[9] / 255f, cm[14] / 255f, 1f
                )
                videoEffects.add(RgbMatrix { _, _ -> glMat4 })
            } else if (colorPreset.id != "normal") {
                val cm = buildCombinedAndroidColorMatrix(colorPreset, ColorAdjustments(), 1f).array
                val glMat4 = floatArrayOf(
                    cm[0], cm[5], cm[10], cm[15],
                    cm[1], cm[6], cm[11], cm[16],
                    cm[2], cm[7], cm[12], cm[17],
                    cm[4] / 255f, cm[9] / 255f, cm[14] / 255f, 1f
                )
                videoEffects.add(RgbMatrix { _, _ -> glMat4 })
            }
            if (lens.id != "none") {
                val bitmapOverlay = BitmapOverlay.createStaticBitmapOverlay(overlayBmp)
                videoEffects.add(OverlayEffect(listOf(bitmapOverlay)))
            }

            if (videoEffects.isEmpty()) {
                overlayBmp.recycle()
                return@runCatching null
            }

            suspendCancellableCoroutine<File?> { cont ->
                android.os.Handler(android.os.Looper.getMainLooper()).post {
                    try {
                        val transformer = Transformer.Builder(context.applicationContext)
                            .setVideoMimeType(MimeTypes.VIDEO_H264)
                            .setAudioMimeType(MimeTypes.AUDIO_AAC)
                            .addListener(object : Transformer.Listener {
                                override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                                    overlayBmp.recycle()
                                    if (cont.isActive) cont.resume(outFile)
                                }
                                override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                                    overlayBmp.recycle()
                                    if (cont.isActive) cont.resume(null)
                                }
                            })
                            .build()
                        val edited = EditedMediaItem.Builder(MediaItem.fromUri(sourceUri))
                            .setEffects(Effects(emptyList(), videoEffects))
                            .build()
                        transformer.start(edited, outFile.absolutePath)
                        cont.invokeOnCancellation {
                            runCatching { transformer.cancel() }
                            overlayBmp.recycle()
                        }
                    } catch (_: Throwable) {
                        overlayBmp.recycle()
                        if (cont.isActive) cont.resume(null)
                    }
                }
            }
        }.getOrNull()
    }
    if (transformed != null && transformed.exists() && transformed.length() > 1024L) {
        Uri.fromFile(transformed)
    } else {
        runCatching { if (outFile.exists()) outFile.delete() }
        sourceUri
    }
}

private fun prepareWorkingBitmap(src: Bitmap, mirrorHorizontal: Boolean, maxDim: Int): Bitmap {
    val maxCur = maxOf(src.width, src.height)
    val scale = if (maxCur > maxDim) maxDim.toFloat() / maxCur.toFloat() else 1f
    if (!mirrorHorizontal && scale >= 0.99f) return src
    val m = Matrix().apply {
        postScale(if (mirrorHorizontal) -scale else scale, scale)
    }
    return Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
}

private fun defaultPortraitFallbackFace(): NormalizedFace3D = NormalizedFace3D(
    centerX = 0.5f, centerY = 0.44f, width = 0.46f, height = 0.42f,
    leftEyeX = 0.39f, leftEyeY = 0.39f, rightEyeX = 0.61f, rightEyeY = 0.39f,
    noseX = 0.5f, noseY = 0.48f, mouthX = 0.5f, mouthY = 0.58f,
    yawDeg = 0f, pitchDeg = 0f, rollDeg = 0f, smileProb = 0.3f
)

private fun drawStaticParticlesOnCanvas(
    canvas: Canvas,
    particleFx: Particle3DFxType,
    accentArgb: Int,
    w: Float,
    h: Float
) {
    val sp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = accentArgb; alpha = 195 }
    val core = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = android.graphics.Color.WHITE; alpha = 220 }
    for (i in 0 until 28) {
        val px = ((i * 0.37f + (i % 5) * 0.04f) % 1f) * w
        val py = ((i * 0.61f + (i % 3) * 0.05f) % 1f) * h
        val r = (w * 0.009f).coerceIn(4f, 16f)
        canvas.drawCircle(px, py, r, sp)
        if (particleFx == Particle3DFxType.GOLD_SPARKLES || particleFx == Particle3DFxType.FIREFLIES) {
            canvas.drawCircle(px, py, r * 0.4f, core)
        }
    }
}

private fun rotateBitmapIfNeeded(context: Context, uri: Uri, src: Bitmap): Bitmap {
    return try {
        val orientation = context.contentResolver.openInputStream(uri)?.use { stream ->
            ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
        } ?: ExifInterface.ORIENTATION_NORMAL
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) src
        else {
            val m = Matrix().apply { postRotate(degrees) }
            Bitmap.createBitmap(src, 0, 0, src.width, src.height, m, true)
        }
    } catch (_: Throwable) {
        src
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
    val eyeSpan = abs(rx - lx).coerceAtLeast(fw * 0.34f)
    val fhTopY = cy - fh * 0.56f

    canvas.save()
    canvas.rotate(face.rollDeg, cx, cy)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    when (mask) {
        Face3DMaskType.GOLDEN_CROWN, Face3DMaskType.MAHARAJ_PAGDI, Face3DMaskType.DIAMOND_TIARA, Face3DMaskType.PEACOCK_PLUME -> {
            val cw = fw * 0.85f
            val ch = fh * 0.34f
            paint.color = when (mask) {
                Face3DMaskType.MAHARAJ_PAGDI -> android.graphics.Color.rgb(255, 109, 0)
                Face3DMaskType.DIAMOND_TIARA -> android.graphics.Color.rgb(128, 222, 234)
                Face3DMaskType.PEACOCK_PLUME -> android.graphics.Color.rgb(0, 191, 165)
                else -> android.graphics.Color.rgb(255, 213, 79)
            }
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
        Face3DMaskType.NEON_VISOR, Face3DMaskType.SUNGLASSES_RETRO -> {
            val vw = eyeSpan * 1.75f
            val vh = fw * 0.24f
            paint.color = if (mask == Face3DMaskType.SUNGLASSES_RETRO) {
                android.graphics.Color.argb(220, 26, 26, 34)
            } else {
                android.graphics.Color.argb(210, 0, 229, 255)
            }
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
        Face3DMaskType.DEVIL_HORNS, Face3DMaskType.SAMURAI_KABUTO -> {
            paint.color = if (mask == Face3DMaskType.SAMURAI_KABUTO) android.graphics.Color.rgb(255, 213, 79) else android.graphics.Color.rgb(211, 47, 47)
            val p1 = Path().apply {
                moveTo(cx - fw * 0.22f, fhTopY); lineTo(cx - fw * 0.40f, fhTopY - fh * 0.34f); lineTo(cx - fw * 0.08f, fhTopY); close()
            }
            val p2 = Path().apply {
                moveTo(cx + fw * 0.22f, fhTopY); lineTo(cx + fw * 0.40f, fhTopY - fh * 0.34f); lineTo(cx + fw * 0.08f, fhTopY); close()
            }
            canvas.drawPath(p1, paint)
            canvas.drawPath(p2, paint)
        }
        Face3DMaskType.ANIME_BLUSH_HEARTS, Face3DMaskType.CAT_WHISKERS, Face3DMaskType.FOX_MASK -> {
            paint.color = android.graphics.Color.argb(165, 255, 64, 129)
            canvas.drawOval(lx - fw * 0.14f, ly + fh * 0.12f, lx + fw * 0.10f, ly + fh * 0.22f, paint)
            canvas.drawOval(rx - fw * 0.10f, ry + fh * 0.12f, rx + fw * 0.14f, ry + fh * 0.22f, paint)
        }
        Face3DMaskType.LASER_EYES, Face3DMaskType.FIRE_EYES -> {
            paint.color = if (mask == Face3DMaskType.LASER_EYES) android.graphics.Color.CYAN else android.graphics.Color.rgb(255, 87, 34)
            canvas.drawCircle(lx, ly, fw * 0.07f, paint)
            canvas.drawCircle(rx, ry, fw * 0.07f, paint)
        }
        Face3DMaskType.FLOWER_CROWN -> {
            paint.color = android.graphics.Color.rgb(255, 128, 171)
            for (i in -2..2) {
                canvas.drawCircle(cx + i * fw * 0.15f, fhTopY, fw * 0.06f, paint)
            }
        }
        else -> {
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 6f
            paint.color = accentArgb
            canvas.drawOval(cx - fw * 0.65f, cy - fh * 0.65f, cx + fw * 0.65f, cy + fh * 0.65f, paint)
        }
    }
    canvas.restore()
    if (mask.isFaceted()) {
        drawFacets(canvas, mask, face, w, h)
    }
}
