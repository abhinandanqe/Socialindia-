package com.example.filters

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.RenderEffect
import android.graphics.Shader
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.util.LruCache
import android.view.TextureView
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.InputStream
import kotlin.math.abs
import kotlin.math.roundToInt
import android.graphics.ColorMatrix as AndroidColorMatrix

/**
 * Single shared filter pipeline used identically across:
 * 1) 150px rounded-square tile thumbnails (sample portrait or user photo/video frame)
 * 2) Full-screen live 60fps Photo & Video previews in Post/Reel/Story editors
 * 3) Bitmap export baking for photos
 * 4) Real-time playback across Feed, Reels, Stories, Profile grid & Media Viewers
 */
object InstagramFilterPipeline {

    const val SAMPLE_PORTRAIT_ASSET = "filter_preview_portrait.jpg"
    const val TILE_THUMB_PX = 150

    /**
     * Pure intensity interpolation helper (testable on JVM).
     */
    fun interpolateParameters(
        preset: FilterPreset,
        intensity: Float = 1f,
        extraBrightness: Float = 0f,
        extraContrast: Float = 1f,
        extraSaturation: Float = 1f,
        extraWarmth: Float = 0f,
        extraFade: Float = 0f,
        extraVignette: Float = 0f,
        extraSharpen: Float = 0f
    ): InterpolatedFilterValues {
        val k = intensity.coerceIn(0f, 1f)
        val targetSat = if (preset.grayscale) 0f else preset.saturation
        val sat = ((1f + (targetSat - 1f) * k) * extraSaturation).coerceIn(0f, 2.5f)
        val contrast = ((1f + (preset.contrast - 1f) * k) * extraContrast + extraSharpen * 0.22f).coerceIn(0.4f, 2.4f)
        val brightness = ((preset.brightness * k) + extraBrightness).coerceIn(-0.55f, 0.55f)
        val warmth = ((preset.warmth * k) + extraWarmth).coerceIn(-1.2f, 1.2f)
        val fade = ((preset.fade * k) + extraFade).coerceIn(0f, 1f)
        val vignette = ((preset.vignette * k) + extraVignette).coerceIn(0f, 0.9f)
        val tintAlpha = (preset.tintAlpha * k).coerceIn(0f, 0.45f)

        return InterpolatedFilterValues(
            brightness = brightness,
            contrast = contrast,
            saturation = sat,
            warmth = warmth,
            fade = fade,
            vignette = vignette,
            tintColorHex = preset.tintColorHex,
            tintAlpha = tintAlpha
        )
    }

    /**
     * Computes raw 20-float RGBA matrix values identically for Android ColorMatrix & Compose ColorMatrix.
     */
    fun buildColorMatrixArray(
        preset: FilterPreset,
        intensity: Float = 1f,
        extraBrightness: Float = 0f,
        extraContrast: Float = 1f,
        extraSaturation: Float = 1f,
        extraWarmth: Float = 0f,
        extraFade: Float = 0f,
        extraSharpen: Float = 0f
    ): FloatArray {
        val v = interpolateParameters(
            preset = preset,
            intensity = intensity,
            extraBrightness = extraBrightness,
            extraContrast = extraContrast,
            extraSaturation = extraSaturation,
            extraWarmth = extraWarmth,
            extraFade = extraFade,
            extraSharpen = extraSharpen
        )

        val result = AndroidColorMatrix()

        // 1. Saturation / Grayscale
        if (abs(v.saturation - 1f) > 0.001f) {
            val satMat = AndroidColorMatrix().apply { setSaturation(v.saturation) }
            result.postConcat(satMat)
        }

        // 2. Contrast + Brightness + Shadow Fade lift
        val brightOffset = (v.brightness * 255f) + (v.fade * 36f)
        val contrastOffset = (-0.5f * v.contrast + 0.5f) * 255f
        val fadeScale = 1f - (v.fade * 0.16f)
        val finalScale = v.contrast * fadeScale
        val finalOffset = contrastOffset * fadeScale + brightOffset

        if (abs(finalScale - 1f) > 0.001f || abs(finalOffset) > 0.05f) {
            result.postConcat(
                AndroidColorMatrix(
                    floatArrayOf(
                        finalScale, 0f, 0f, 0f, finalOffset,
                        0f, finalScale, 0f, 0f, finalOffset,
                        0f, 0f, finalScale, 0f, finalOffset,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        // 3. Warmth (R/B balance)
        if (abs(v.warmth) > 0.002f) {
            val rScale = (1f + v.warmth * 0.16f).coerceIn(0.68f, 1.38f)
            val gScale = (1f + v.warmth * 0.03f).coerceIn(0.84f, 1.16f)
            val bScale = (1f - v.warmth * 0.16f).coerceIn(0.68f, 1.38f)
            result.postConcat(
                AndroidColorMatrix(
                    floatArrayOf(
                        rScale, 0f, 0f, 0f, 0f,
                        0f, gScale, 0f, 0f, 0f,
                        0f, 0f, bScale, 0f, 0f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        // 4. Unified Tint blend directly inside ColorMatrix (exact parity between Bitmap, Compose & Video RenderEffect)
        if (v.tintAlpha > 0.002f && v.tintColorHex != 0L) {
            val a = v.tintAlpha
            val invA = 1f - a
            val tr = ((v.tintColorHex shr 16) and 0xFF).toFloat()
            val tg = ((v.tintColorHex shr 8) and 0xFF).toFloat()
            val tb = (v.tintColorHex and 0xFF).toFloat()
            result.postConcat(
                AndroidColorMatrix(
                    floatArrayOf(
                        invA, 0f, 0f, 0f, tr * a,
                        0f, invA, 0f, 0f, tg * a,
                        0f, 0f, invA, 0f, tb * a,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
            )
        }

        return result.array
    }

    fun buildAndroidColorMatrix(
        filterId: String?,
        intensity: Float = 1f,
        extraBrightness: Float = 0f,
        extraContrast: Float = 1f,
        extraSaturation: Float = 1f,
        extraWarmth: Float = 0f,
        extraFade: Float = 0f,
        extraSharpen: Float = 0f
    ): AndroidColorMatrix {
        val preset = InstagramFilterCatalog.findById(filterId)
        return AndroidColorMatrix(
            buildColorMatrixArray(
                preset = preset,
                intensity = intensity,
                extraBrightness = extraBrightness,
                extraContrast = extraContrast,
                extraSaturation = extraSaturation,
                extraWarmth = extraWarmth,
                extraFade = extraFade,
                extraSharpen = extraSharpen
            )
        )
    }

    fun buildComposeColorMatrix(
        filterId: String?,
        intensity: Float = 1f,
        extraBrightness: Float = 0f,
        extraContrast: Float = 1f,
        extraSaturation: Float = 1f,
        extraWarmth: Float = 0f,
        extraFade: Float = 0f,
        extraSharpen: Float = 0f
    ): ColorMatrix {
        val preset = InstagramFilterCatalog.findById(filterId)
        return ColorMatrix(
            buildColorMatrixArray(
                preset = preset,
                intensity = intensity,
                extraBrightness = extraBrightness,
                extraContrast = extraContrast,
                extraSaturation = extraSaturation,
                extraWarmth = extraWarmth,
                extraFade = extraFade,
                extraSharpen = extraSharpen
            )
        )
    }

    fun isIdentityFilter(filterId: String?, intensity: Float): Boolean {
        val preset = InstagramFilterCatalog.findById(filterId)
        return preset.id == InstagramFilterCatalog.ORIGINAL_ID || intensity <= 0.01f
    }

    /**
     * Renders any source bitmap through the exact filter pipeline + radial vignette into a new ARGB_8888 bitmap.
     */
    fun applyFilterToBitmap(
        source: Bitmap,
        filterId: String?,
        intensity: Float = 1f,
        extraBrightness: Float = 0f,
        extraContrast: Float = 1f,
        extraSaturation: Float = 1f,
        extraWarmth: Float = 0f,
        extraFade: Float = 0f,
        extraVignette: Float = 0f,
        extraSharpen: Float = 0f
    ): Bitmap {
        val preset = InstagramFilterCatalog.findById(filterId)
        val out = Bitmap.createBitmap(source.width.coerceAtLeast(1), source.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(out)
        val matrix = buildAndroidColorMatrix(
            filterId = preset.id,
            intensity = intensity,
            extraBrightness = extraBrightness,
            extraContrast = extraContrast,
            extraSaturation = extraSaturation,
            extraWarmth = extraWarmth,
            extraFade = extraFade,
            extraSharpen = extraSharpen
        )
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(matrix)
        }
        canvas.drawBitmap(source, 0f, 0f, paint)

        val vals = interpolateParameters(
            preset = preset,
            intensity = intensity,
            extraVignette = extraVignette
        )
        if (vals.vignette > 0.01f) {
            val w = out.width.toFloat()
            val h = out.height.toFloat()
            val radius = maxOf(w, h) * 0.72f
            val vigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = RadialGradient(
                    w / 2f,
                    h / 2f,
                    radius,
                    intArrayOf(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.argb((vals.vignette * 215).roundToInt().coerceIn(0, 235), 0, 0, 0)
                    ),
                    floatArrayOf(0.42f, 1f),
                    Shader.TileMode.CLAMP
                )
            }
            canvas.drawRect(0f, 0f, w, h, vigPaint)
        }
        return out
    }

    /**
     * Hardware-accelerated 60fps Video RenderEffect for ExoPlayer TextureView on Android 12+ (API 31+).
     */
    fun applyVideoRenderFilter(
        playerView: PlayerView,
        filterId: String?,
        intensity: Float = 1f,
        extraBrightness: Float = 0f,
        extraContrast: Float = 1f,
        extraSaturation: Float = 1f,
        extraWarmth: Float = 0f,
        extraFade: Float = 0f,
        extraSharpen: Float = 0f
    ) {
        val textureView = playerView.videoSurfaceView as? TextureView ?: return
        applyTextureViewFilter(
            textureView = textureView,
            filterId = filterId,
            intensity = intensity,
            extraBrightness = extraBrightness,
            extraContrast = extraContrast,
            extraSaturation = extraSaturation,
            extraWarmth = extraWarmth,
            extraFade = extraFade,
            extraSharpen = extraSharpen
        )
    }

    fun applyTextureViewFilter(
        textureView: TextureView,
        filterId: String?,
        intensity: Float = 1f,
        extraBrightness: Float = 0f,
        extraContrast: Float = 1f,
        extraSaturation: Float = 1f,
        extraWarmth: Float = 0f,
        extraFade: Float = 0f,
        extraSharpen: Float = 0f
    ) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val hasExtras = extraBrightness != 0f || extraContrast != 1f || extraSaturation != 1f ||
            extraWarmth != 0f || extraFade != 0f || extraSharpen != 0f
        if (!hasExtras && isIdentityFilter(filterId, intensity)) {
            textureView.setRenderEffect(null)
            return
        }
        val mat = buildAndroidColorMatrix(
            filterId = filterId,
            intensity = intensity,
            extraBrightness = extraBrightness,
            extraContrast = extraContrast,
            extraSaturation = extraSaturation,
            extraWarmth = extraWarmth,
            extraFade = extraFade,
            extraSharpen = extraSharpen
        )
        textureView.setRenderEffect(RenderEffect.createColorFilterEffect(ColorMatrixColorFilter(mat)))
    }
}

data class InterpolatedFilterValues(
    val brightness: Float,
    val contrast: Float,
    val saturation: Float,
    val warmth: Float,
    val fade: Float,
    val vignette: Float,
    val tintColorHex: Long,
    val tintAlpha: Float
)

/**
 * Generates & caches ~150px base portrait/media frame + per-filter rounded tile thumbnails.
 */
object FilterThumbnailCache {
    private val baseCache = LruCache<String, Bitmap>(8)
    private val tileCache = LruCache<String, ImageBitmap>(120)

    fun hasSamplePortraitAsset(context: Context): Boolean {
        return try {
            context.assets.open(InstagramFilterPipeline.SAMPLE_PORTRAIT_ASSET).close()
            true
        } catch (_: Exception) {
            false
        }
    }

    suspend fun getFilteredTileThumbnail(
        context: Context,
        mediaUriString: String?,
        isVideo: Boolean,
        preset: FilterPreset
    ): ImageBitmap = withContext(Dispatchers.IO) {
        val sourceKey = mediaUriString?.takeIf { it.isNotBlank() } ?: "__sample_portrait__"
        val cacheKey = "$sourceKey|${preset.id}"
        tileCache.get(cacheKey)?.let { return@withContext it }

        val base = loadOrBuildBase150(context, mediaUriString, isVideo, sourceKey)
        val filtered = if (preset.id == InstagramFilterCatalog.ORIGINAL_ID) {
            base
        } else {
            InstagramFilterPipeline.applyFilterToBitmap(base, preset.id, 1f)
        }
        val img = filtered.asImageBitmap()
        tileCache.put(cacheKey, img)
        img
    }

    private fun loadOrBuildBase150(
        context: Context,
        mediaUriString: String?,
        isVideo: Boolean,
        sourceKey: String
    ): Bitmap {
        baseCache.get(sourceKey)?.let { cached ->
            if (!cached.isRecycled) return cached
        }

        val extracted: Bitmap? = when {
            mediaUriString.isNullOrBlank() -> decodeAssetPortrait(context)
            isVideo -> decodeVideoFrame150(context, Uri.parse(mediaUriString)) ?: decodeAssetPortrait(context)
            else -> decodeImage150(context, Uri.parse(mediaUriString)) ?: decodeAssetPortrait(context)
        }

        val finalBmp = centerCropSquare(
            extracted ?: createNeutralPortraitPlaceholder(InstagramFilterPipeline.TILE_THUMB_PX),
            InstagramFilterPipeline.TILE_THUMB_PX
        )
        baseCache.put(sourceKey, finalBmp)
        return finalBmp
    }

    private fun decodeAssetPortrait(context: Context): Bitmap? {
        return try {
            context.assets.open(InstagramFilterPipeline.SAMPLE_PORTRAIT_ASSET).use { stream ->
                decodeSampledStream(stream, InstagramFilterPipeline.TILE_THUMB_PX)
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeImage150(context: Context, uri: Uri): Bitmap? {
        return try {
            val openStream: () -> InputStream? = {
                if (uri.scheme == "file" && uri.path != null) {
                    java.io.FileInputStream(uri.path!!)
                } else {
                    context.contentResolver.openInputStream(uri)
                }
            }
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            openStream()?.use { BitmapFactory.decodeStream(it, null, opts) }
            val minSide = minOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
            var sample = 1
            while (minSide / (sample * 2) >= InstagramFilterPipeline.TILE_THUMB_PX) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sample
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            openStream()?.use { BitmapFactory.decodeStream(it, null, decodeOpts) }
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeVideoFrame150(context: Context, uri: Uri): Bitmap? {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(context, uri)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                retriever.getScaledFrameAtTime(
                    500_000L,
                    MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                    InstagramFilterPipeline.TILE_THUMB_PX * 2,
                    InstagramFilterPipeline.TILE_THUMB_PX * 2
                )
            } else {
                retriever.getFrameAtTime(500_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
            }
        } catch (_: Exception) {
            null
        } finally {
            try { retriever.release() } catch (_: Exception) {}
        }
    }

    private fun decodeSampledStream(stream: InputStream, reqSize: Int): Bitmap? {
        val bytes = stream.readBytes()
        val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        val minSide = minOf(opts.outWidth, opts.outHeight).coerceAtLeast(1)
        var sample = 1
        while (minSide / (sample * 2) >= reqSize) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
    }

    private fun centerCropSquare(src: Bitmap, sizePx: Int): Bitmap {
        val side = minOf(src.width, src.height).coerceAtLeast(1)
        val x = ((src.width - side) / 2).coerceAtLeast(0)
        val y = ((src.height - side) / 2).coerceAtLeast(0)
        val cropped = Bitmap.createBitmap(src, x, y, side, side)
        val scaled = if (side != sizePx) Bitmap.createScaledBitmap(cropped, sizePx, sizePx, true) else cropped
        if (cropped !== src && cropped !== scaled) cropped.recycle()
        return scaled
    }

    /**
     * Neutral human head-and-shoulders studio silhouette fallback used ONLY when
     * app/src/main/assets/filter_preview_portrait.jpg is not yet provided by the user.
     */
    fun createNeutralPortraitPlaceholder(sizePx: Int = 150): Bitmap {
        val bmp = Bitmap.createBitmap(sizePx, sizePx, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val s = sizePx.toFloat()

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, s, s,
                intArrayOf(
                    android.graphics.Color.rgb(52, 62, 82),
                    android.graphics.Color.rgb(92, 106, 130),
                    android.graphics.Color.rgb(42, 48, 64)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, s, s, bgPaint)

        // Subtle warm studio key-light behind portrait so warmth/contrast/B&W filters visibly differ
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                s * 0.5f, s * 0.42f, s * 0.52f,
                intArrayOf(android.graphics.Color.argb(95, 255, 224, 194), android.graphics.Color.TRANSPARENT),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, s, s, glowPaint)

        val fgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.rgb(218, 222, 232)
        }
        // Head
        canvas.drawCircle(s * 0.5f, s * 0.37f, s * 0.19f, fgPaint)
        // Neck & shoulders bust silhouette
        val path = Path().apply {
            moveTo(s * 0.16f, s)
            cubicTo(s * 0.18f, s * 0.66f, s * 0.34f, s * 0.59f, s * 0.5f, s * 0.59f)
            cubicTo(s * 0.66f, s * 0.59f, s * 0.82f, s * 0.66f, s * 0.84f, s)
            close()
        }
        canvas.drawPath(path, fgPaint)
        return bmp
    }
}

/**
 * Helper composable overlay drawn on top of live Photos & Videos to render:
 * - Radial Vignette
 * - Fallback tint/fade scrim on API < 31 video playback where TextureView RenderEffect isn't available.
 */
@Composable
fun FilterEffectOverlay(
    filterId: String?,
    intensity: Float = 1f,
    isVideo: Boolean,
    isFilterBaked: Boolean = false,
    extraVignette: Float = 0f,
    extraFade: Float = 0f,
    extraWarmth: Float = 0f,
    modifier: Modifier = Modifier
) {
    if (isFilterBaked) return
    val preset = remember(filterId) { InstagramFilterCatalog.findById(filterId) }
    val vals = remember(preset, intensity, extraVignette, extraFade, extraWarmth) {
        InstagramFilterPipeline.interpolateParameters(
            preset = preset,
            intensity = intensity,
            extraVignette = extraVignette,
            extraFade = extraFade,
            extraWarmth = extraWarmth
        )
    }
    val needsApiLegacyVideoColor = isVideo && Build.VERSION.SDK_INT < Build.VERSION_CODES.S
    if (vals.vignette <= 0.01f && !needsApiLegacyVideoColor) return

    ComposeCanvas(modifier = modifier.fillMaxSize()) {
        if (needsApiLegacyVideoColor) {
            if (vals.tintAlpha > 0.005f && vals.tintColorHex != 0L) {
                drawRect(color = Color(vals.tintColorHex).copy(alpha = vals.tintAlpha))
            }
            if (vals.fade > 0.01f) {
                drawRect(color = Color.White.copy(alpha = (vals.fade * 0.14f).coerceIn(0f, 0.22f)))
            }
            if (abs(vals.warmth) > 0.02f) {
                val warmClr = if (vals.warmth > 0f) Color(0xFFFFA726) else Color(0xFF42A5F5)
                drawRect(color = warmClr.copy(alpha = (abs(vals.warmth) * 0.15f).coerceIn(0f, 0.22f)))
            }
        }
        if (vals.vignette > 0.01f) {
            drawRect(
                brush = Brush.radialGradient(
                    colorStops = arrayOf(
                        0.42f to Color.Transparent,
                        1.0f to Color.Black.copy(alpha = (vals.vignette * 0.85f).coerceIn(0f, 0.88f))
                    ),
                    center = center,
                    radius = size.maxDimension * 0.72f
                )
            )
        }
    }
}

@Composable
fun rememberComposeFilterColorFilter(
    filterId: String?,
    intensity: Float = 1f,
    isFilterBaked: Boolean = false
): ColorFilter? {
    if (isFilterBaked || InstagramFilterPipeline.isIdentityFilter(filterId, intensity)) return null
    val matrix = remember(filterId, intensity) {
        InstagramFilterPipeline.buildComposeColorMatrix(filterId, intensity)
    }
    return remember(matrix) { ColorFilter.colorMatrix(matrix) }
}
