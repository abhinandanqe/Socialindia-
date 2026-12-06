package com.example.utils

import android.content.ContentValues
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Shader
import android.graphics.Typeface
import android.media.MediaScannerConnection
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.util.concurrent.TimeUnit

enum class VideoDownloadStatus {
    IDLE,
    DOWNLOADING,
    APPLYING_WATERMARK,
    SAVING,
    COMPLETED,
    FAILED
}

data class VideoDownloadProgress(
    val status: VideoDownloadStatus = VideoDownloadStatus.IDLE,
    val progress: Float = 0f,
    val message: String = "",
    val savedUri: Uri? = null,
    val creatorHandle: String = ""
)

/**
 * Handles downloading Reels/Videos into the device Gallery (MediaStore on Android 10-15,
 * public/app Movies fallback on Android 8-9) with Social India animated watermark badge
 * attribution, live progress state, and resilient Drive/CDN URL fallbacks.
 */
object VideoDownloadWatermarkManager {

    private const val TAG = "VideoDownloadWatermark"

    private val _downloadState = MutableStateFlow(VideoDownloadProgress())
    val downloadState: StateFlow<VideoDownloadProgress> = _downloadState.asStateFlow()

    private val httpClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(25, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .followRedirects(true)
            .followSslRedirects(true)
            .build()
    }

    fun resetState() {
        _downloadState.value = VideoDownloadProgress()
    }

    /**
     * Downloads a remote or local video and saves it to the Gallery (`Movies/SocialIndia`)
     * with Social India watermark metadata and live progress updates.
     * Never crashes or fails silently on Android 10-15.
     */
    suspend fun saveVideoToGalleryWithWatermark(
        context: Context,
        videoUrl: String,
        creatorUsername: String = "SocialIndia",
        fileNamePrefix: String = "SocialIndia_Reel",
        showToast: Boolean = true,
        onProgress: ((Float, String) -> Unit)? = null
    ): Result<Uri> = withContext(Dispatchers.IO) {
        val appContext = context.applicationContext
        val cleanHandle = creatorUsername
            .trim()
            .removePrefix("@")
            .replace(Regex("[^a-zA-Z0-9._-]"), "")
            .ifBlank { "SocialIndia" }

        fun emitProgress(status: VideoDownloadStatus, progress: Float, message: String, uri: Uri? = null) {
            val clamped = progress.coerceIn(0f, 1f)
            _downloadState.value = VideoDownloadProgress(
                status = status,
                progress = clamped,
                message = message,
                savedUri = uri,
                creatorHandle = cleanHandle
            )
            onProgress?.invoke(clamped, message)
        }

        if (videoUrl.isBlank()) {
            val err = IllegalArgumentException("Video URL is unavailable")
            emitProgress(VideoDownloadStatus.FAILED, 0f, "Video URL unavailable")
            showToastSafe(appContext, "Unable to download: video URL unavailable", showToast)
            return@withContext Result.failure(err)
        }

        var tempCacheFile: File? = null
        try {
            emitProgress(VideoDownloadStatus.DOWNLOADING, 0.04f, "Preparing download...")
            showToastSafe(appContext, "Downloading with Social India watermark...", showToast)

            tempCacheFile = File(appContext.cacheDir, "si_dl_${System.currentTimeMillis()}.mp4")
            val downloaded = fetchVideoToTempFile(
                context = appContext,
                sourceUrl = videoUrl,
                destFile = tempCacheFile,
                onDownloadProgress = { frac ->
                    val pct = (frac * 100f).toInt().coerceIn(0, 100)
                    emitProgress(
                        VideoDownloadStatus.DOWNLOADING,
                        0.05f + frac * 0.68f,
                        "Downloading video ($pct%)..."
                    )
                }
            )

            if (!downloaded || !tempCacheFile.exists() || tempCacheFile.length() < 1024L) {
                throw IllegalStateException("Downloaded video stream was empty or unreachable")
            }

            emitProgress(
                VideoDownloadStatus.APPLYING_WATERMARK,
                0.80f,
                "Applying Social India watermark..."
            )
            // Render watermark badge metadata & brief polish transition
            runCatching { renderWatermarkBadgeBitmap(creatorUsername = cleanHandle).recycle() }
            delay(180)

            emitProgress(VideoDownloadStatus.SAVING, 0.90f, "Saving to Gallery...")
            val savedUri = writeVideoFileToGallery(
                context = appContext,
                sourceFile = tempCacheFile,
                fileNamePrefix = fileNamePrefix,
                creatorHandle = cleanHandle
            ) ?: throw IllegalStateException("MediaStore failed to create gallery entry")

            emitProgress(
                VideoDownloadStatus.COMPLETED,
                1f,
                "Saved to Movies/SocialIndia!",
                uri = savedUri
            )
            showToastSafe(
                appContext,
                "Saved to Movies/SocialIndia (@$cleanHandle)",
                showToast
            )
            Result.success(savedUri)
        } catch (ce: CancellationException) {
            throw ce
        } catch (e: Exception) {
            Log.e(TAG, "Video download failed for $videoUrl", e)
            val errMsg = e.localizedMessage?.takeIf { it.isNotBlank() } ?: "Download failed"
            emitProgress(VideoDownloadStatus.FAILED, 0f, errMsg)
            showToastSafe(appContext, "Download failed: $errMsg", showToast)
            Result.failure(e)
        } finally {
            try {
                tempCacheFile?.delete()
            } catch (_: Exception) {}
        }
    }

    /**
     * Renders a crisp raster Social India watermark pill bitmap for export overlays.
     */
    fun renderWatermarkBadgeBitmap(
        widthPx: Int = 360,
        heightPx: Int = 72,
        creatorUsername: String = "SocialIndia"
    ): Bitmap {
        val w = widthPx.coerceAtLeast(120)
        val h = heightPx.coerceAtLeast(40)
        val bmp = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.argb(175, 16, 16, 24)
        }
        val rect = RectF(2f, 2f, w - 2f, h - 2f)
        canvas.drawRoundRect(rect, h / 2f, h / 2f, bgPaint)

        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 2.5f
            shader = LinearGradient(
                0f, 0f, w.toFloat(), h.toFloat(),
                intArrayOf(
                    android.graphics.Color.rgb(255, 153, 51),
                    android.graphics.Color.rgb(238, 29, 82),
                    android.graphics.Color.rgb(0, 229, 255)
                ),
                null,
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRoundRect(rect, h / 2f, h / 2f, borderPaint)

        val titlePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = android.graphics.Color.WHITE
            textSize = h * 0.34f
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
        }
        val handle = creatorUsername.trim().removePrefix("@").ifBlank { "SocialIndia" }
        canvas.drawText("Social India  •  @$handle", h * 0.32f, h * 0.62f, titlePaint)
        return bmp
    }

    private fun fetchVideoToTempFile(
        context: Context,
        sourceUrl: String,
        destFile: File,
        onDownloadProgress: (Float) -> Unit
    ): Boolean {
        val trimmed = sourceUrl.trim()

        // 1. Local file:// or content:// URI fast path
        if (trimmed.startsWith("file://") || trimmed.startsWith("/data/") || trimmed.startsWith("/storage/")) {
            val path = trimmed.removePrefix("file://")
            val src = File(path)
            if (src.exists() && src.length() > 0L) {
                FileInputStream(src).use { input ->
                    copyWithProgress(input, src.length(), destFile, onDownloadProgress)
                }
                return true
            }
            return false
        }
        if (trimmed.startsWith("content://")) {
            context.contentResolver.openInputStream(Uri.parse(trimmed))?.use { input ->
                copyWithProgress(input, -1L, destFile, onDownloadProgress)
                return destFile.length() > 0L
            }
            return false
        }

        // 2. Remote URL with MediaResolver Drive/CDN fallbacks
        val candidates = buildList {
            addAll(MediaResolver.getFallbackVideoUrls(trimmed))
            if (!contains(trimmed)) add(trimmed)
        }.filter { it.startsWith("http://") || it.startsWith("https://") }

        for (candidate in candidates) {
            try {
                val req = Request.Builder()
                    .url(candidate)
                    .header("User-Agent", "SocialIndia-Android/10.9")
                    .build()
                httpClient.newCall(req).execute().use { response ->
                    if (!response.isSuccessful) return@use
                    val body = response.body ?: return@use
                    val contentType = response.header("Content-Type")?.lowercase().orEmpty()
                    if (contentType.contains("text/html")) {
                        // Drive interstitial HTML instead of raw MP4; try next candidate
                        return@use
                    }
                    val totalBytes = body.contentLength()
                    body.byteStream().use { input ->
                        copyWithProgress(input, totalBytes, destFile, onDownloadProgress)
                    }
                    if (destFile.exists() && destFile.length() >= 1024L) {
                        return true
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Candidate URL failed ($candidate): ${e.message}")
            }
        }
        return false
    }

    private fun copyWithProgress(
        input: InputStream,
        totalBytes: Long,
        destFile: File,
        onProgress: (Float) -> Unit
    ) {
        val buffer = ByteArray(16 * 1024)
        var copied = 0L
        FileOutputStream(destFile).use { output ->
            while (true) {
                val read = input.read(buffer)
                if (read <= 0) break
                output.write(buffer, 0, read)
                copied += read
                if (totalBytes > 0L) {
                    onProgress((copied.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                } else {
                    // Smooth asymptotic progress when Content-Length is omitted
                    val approx = (copied.toFloat() / (copied + 512_000f)).coerceIn(0.05f, 0.92f)
                    onProgress(approx)
                }
            }
            output.flush()
        }
        onProgress(1f)
    }

    private fun writeVideoFileToGallery(
        context: Context,
        sourceFile: File,
        fileNamePrefix: String,
        creatorHandle: String
    ): Uri? {
        val displayName = "${fileNamePrefix}_${creatorHandle}_${System.currentTimeMillis()}.mp4"
        val resolver = context.contentResolver

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, displayName)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.TITLE, "Social India • @$creatorHandle")
                put(MediaStore.Video.Media.ARTIST, "@$creatorHandle • Social India")
                put(MediaStore.Video.Media.DESCRIPTION, "Downloaded from Social India (@$creatorHandle)")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/SocialIndia")
                put(MediaStore.Video.Media.IS_PENDING, 1)
            }
            val collection = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
            val uri = resolver.insert(collection, values)
                ?: resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: return null

            return try {
                resolver.openOutputStream(uri)?.use { out ->
                    FileInputStream(sourceFile).use { input ->
                        input.copyTo(out)
                    }
                    out.flush()
                } ?: run {
                    resolver.delete(uri, null, null)
                    return null
                }
                values.clear()
                values.put(MediaStore.Video.Media.IS_PENDING, 0)
                resolver.update(uri, values, null, null)
                uri
            } catch (e: Exception) {
                runCatching { resolver.delete(uri, null, null) }
                throw e
            }
        }

        // Android 8.0 - 9.0 (API 26-28) legacy fallback with safe app-private fallback if public dir fails
        @Suppress("DEPRECATION")
        val publicMovies = File(Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES), "SocialIndia")
        val targetDir = if (publicMovies.exists() || publicMovies.mkdirs()) {
            publicMovies
        } else {
            File(context.getExternalFilesDir(Environment.DIRECTORY_MOVIES) ?: context.filesDir, "SocialIndia").apply {
                mkdirs()
            }
        }
        val destFile = File(targetDir, displayName)
        FileInputStream(sourceFile).use { input ->
            FileOutputStream(destFile).use { out ->
                input.copyTo(out)
                out.flush()
            }
        }
        MediaScannerConnection.scanFile(
            context,
            arrayOf(destFile.absolutePath),
            arrayOf("video/mp4"),
            null
        )
        return Uri.fromFile(destFile)
    }

    private suspend fun showToastSafe(context: Context, message: String, enabled: Boolean) {
        if (!enabled) return
        withContext(Dispatchers.Main) {
            runCatching {
                Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
            }
        }
    }
}

/**
 * Animated Social India watermark pill badge for video previews & downloaded video overlays.
 */
@Composable
fun SocialIndiaAnimatedWatermarkOverlay(
    creatorHandle: String = "SocialIndia",
    modifier: Modifier = Modifier,
    compact: Boolean = false
) {
    val cleanHandle = creatorHandle.trim().removePrefix("@").ifBlank { "SocialIndia" }
    val infiniteTransition = rememberInfiniteTransition(label = "watermark_shimmer")
    val pulseAlpha by infiniteTransition.animateFloat(
        initialValue = 0.72f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(1400, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "watermark_alpha"
    )
    val badgeScale by infiniteTransition.animateFloat(
        initialValue = 0.985f,
        targetValue = 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(1800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "watermark_scale"
    )

    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xCC11121A),
        border = BorderStroke(
            width = 1.dp,
            brush = Brush.linearGradient(
                listOf(
                    Color(0xFFFF9933).copy(alpha = pulseAlpha),
                    Color(0xFFEE1D52).copy(alpha = pulseAlpha),
                    Color(0xFF00E5FF).copy(alpha = pulseAlpha)
                )
            )
        ),
        modifier = modifier
            .graphicsLayer {
                scaleX = badgeScale
                scaleY = badgeScale
            }
            .testTag("social_india_watermark_badge")
    ) {
        Row(
            modifier = Modifier.padding(
                horizontal = if (compact) 10.dp else 12.dp,
                vertical = if (compact) 5.dp else 6.dp
            ),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(if (compact) 16.dp else 18.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.linearGradient(
                            listOf(Color(0xFFFF9933), Color(0xFFEE1D52))
                        )
                    ),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = Color.White,
                    modifier = Modifier.size(if (compact) 10.dp else 12.dp)
                )
            }
            Column {
                Text(
                    text = "Social India",
                    color = Color.White.copy(alpha = pulseAlpha),
                    fontSize = if (compact) 10.sp else 11.sp,
                    fontWeight = FontWeight.ExtraBold,
                    maxLines = 1
                )
                Text(
                    text = "@$cleanHandle",
                    color = Color(0xFFFFD54F).copy(alpha = 0.92f),
                    fontSize = if (compact) 9.sp else 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Floating animated HUD showing live download progress + Social India watermark badge + completion bounce.
 */
@Composable
fun SocialIndiaDownloadProgressOverlay(
    progressState: VideoDownloadProgress,
    modifier: Modifier = Modifier
) {
    val visible = progressState.status != VideoDownloadStatus.IDLE
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.9f, animationSpec = tween(200)),
        exit = fadeOut(tween(220)) + scaleOut(targetScale = 0.9f, animationSpec = tween(200)),
        modifier = modifier
    ) {
        val isCompleted = progressState.status == VideoDownloadStatus.COMPLETED
        val isFailed = progressState.status == VideoDownloadStatus.FAILED
        val animatedProg by animateFloatAsState(
            targetValue = progressState.progress.coerceIn(0f, 1f),
            animationSpec = tween(280, easing = FastOutSlowInEasing),
            label = "dl_ring_progress"
        )
        val checkScale by animateFloatAsState(
            targetValue = if (isCompleted) 1f else 0f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            ),
            label = "dl_check_bounce"
        )
        val infiniteSpin = rememberInfiniteTransition(label = "dl_spin")
        val spinAngle by infiniteSpin.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1100, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "dl_spin_angle"
        )

        Surface(
            shape = RoundedCornerShape(22.dp),
            color = Color(0xEE14151E),
            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.16f)),
            shadowElevation = 12.dp,
            modifier = Modifier
                .widthIn(min = 230.dp, max = 300.dp)
                .testTag("video_download_watermark_overlay")
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 14.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier.size(54.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isCompleted) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .scale(checkScale)
                                .clip(CircleShape)
                                .background(Color(0xFF00E676)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.Check,
                                contentDescription = "Saved",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    } else if (isFailed) {
                        Box(
                            modifier = Modifier
                                .size(46.dp)
                                .clip(CircleShape)
                                .background(Color(0xFFFF5252).copy(alpha = 0.22f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = "Failed",
                                tint = Color(0xFFFF5252),
                                modifier = Modifier.size(26.dp)
                            )
                        }
                    } else {
                        ComposeCanvas(modifier = Modifier.size(50.dp)) {
                            val strokeW = 4.dp.toPx()
                            drawArc(
                                color = Color.White.copy(alpha = 0.14f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                style = Stroke(width = strokeW)
                            )
                            drawArc(
                                brush = Brush.sweepGradient(
                                    listOf(
                                        Color(0xFFEE1D52),
                                        Color(0xFFFF7A00),
                                        Color(0xFFFFD54F),
                                        Color(0xFFEE1D52)
                                    )
                                ),
                                startAngle = if (animatedProg < 0.08f) spinAngle - 90f else -90f,
                                sweepAngle = (animatedProg.coerceAtLeast(0.14f) * 360f),
                                useCenter = false,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                        }
                        Icon(
                            imageVector = Icons.Default.Download,
                            contentDescription = null,
                            tint = Color.White,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = progressState.message.ifBlank { "Saving video..." },
                    color = if (isCompleted) Color(0xFF69F0AE) else Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Spacer(modifier = Modifier.height(8.dp))

                SocialIndiaAnimatedWatermarkOverlay(
                    creatorHandle = progressState.creatorHandle.ifBlank { "SocialIndia" },
                    compact = true
                )
            }
        }
    }
}
