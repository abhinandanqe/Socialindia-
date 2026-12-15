package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.compose.AsyncImage
import coil.compose.SubcomposeAsyncImage
import com.example.ui.editor.ColorAdjustments
import com.example.ui.editor.EDITOR_FILTER_PRESETS
import com.example.ui.editor.EditorFilterPreset
import com.example.ui.editor.buildCombinedAndroidColorMatrix
import com.example.ui.editor.buildCombinedComposeColorMatrix
import com.example.utils.ExoPlayerUtils
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.util.Locale
import kotlin.math.roundToInt

@Composable
fun FullScreenCarouselPhotoViewer(
    imageUrls: List<String>,
    initialIndex: Int = 0,
    title: String? = null,
    subtitle: String? = null,
    filterId: String = "normal",
    filterIntensity: Float = 1f,
    isFilterBaked: Boolean = false,
    onDismiss: () -> Unit
) {
    val cleanUrls = remember(imageUrls) { imageUrls.filter { it.isNotBlank() } }
    if (cleanUrls.size <= 1) {
        FullScreenPhotoViewer(
            imageUrl = cleanUrls.firstOrNull().orEmpty(),
            title = title,
            subtitle = subtitle,
            filterId = filterId,
            filterIntensity = filterIntensity,
            isFilterBaked = isFilterBaked,
            onDismiss = onDismiss
        )
        return
    }

    val startIdx = initialIndex.coerceIn(0, cleanUrls.lastIndex)
    val pagerState = androidx.compose.foundation.pager.rememberPagerState(
        initialPage = startIdx,
        pageCount = { cleanUrls.size }
    )
    val photoColorFilter = com.example.filters.rememberComposeFilterColorFilter(
        filterId = filterId,
        intensity = filterIntensity,
        isFilterBaked = isFilterBaked
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            androidx.compose.foundation.pager.HorizontalPager(
                state = pagerState,
                modifier = Modifier.fillMaxSize()
            ) { page ->
                var scale by remember(page) { mutableFloatStateOf(1f) }
                var offset by remember(page) { mutableStateOf(Offset.Zero) }
                Box(modifier = Modifier.fillMaxSize()) {
                    SubcomposeAsyncImage(
                        model = cleanUrls[page],
                        contentDescription = "Photo ${page + 1}",
                        colorFilter = photoColorFilter,
                        modifier = Modifier
                            .fillMaxSize()
                            .pointerInput(page) {
                                detectTapGestures(
                                    onDoubleTap = {
                                        if (scale > 1f) {
                                            scale = 1f
                                            offset = Offset.Zero
                                        } else {
                                            scale = 2.5f
                                        }
                                    }
                                )
                            }
                            .graphicsLayer(
                                scaleX = scale,
                                scaleY = scale,
                                translationX = offset.x,
                                translationY = offset.y
                            ),
                        contentScale = ContentScale.Fit,
                        loading = {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                            }
                        },
                        error = {
                            Column(
                                modifier = Modifier.fillMaxSize(),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(Icons.Default.BrokenImage, contentDescription = "Error", tint = Color.Gray, modifier = Modifier.size(64.dp))
                                Spacer(modifier = Modifier.height(12.dp))
                                Text("Failed to load photo", color = Color.White, fontSize = 14.sp)
                            }
                        }
                    )
                    com.example.filters.FilterEffectOverlay(
                        filterId = filterId,
                        intensity = filterIntensity,
                        isVideo = false,
                        isFilterBaked = isFilterBaked
                    )
                }
            }

            // Top Bar with N/Total counter
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .background(Color.Black.copy(alpha = 0.55f), shape = RoundedCornerShape(16.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }
                Spacer(modifier = Modifier.width(8.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title ?: "Photos",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1
                    )
                    if (!subtitle.isNullOrEmpty()) {
                        Text(
                            text = subtitle,
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color.White.copy(alpha = 0.18f),
                    modifier = Modifier.padding(end = 6.dp)
                ) {
                    Text(
                        text = "${pagerState.currentPage + 1}/${cleanUrls.size}",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                    )
                }
            }

            // Animated Pill Dot Indicator
            Row(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 24.dp)
                    .background(Color.Black.copy(alpha = 0.55f), RoundedCornerShape(14.dp))
                    .padding(horizontal = 10.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(5.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                repeat(cleanUrls.size) { i ->
                    val isSelected = pagerState.currentPage == i
                    val dotW by animateDpAsState(
                        targetValue = if (isSelected) 16.dp else 6.dp,
                        animationSpec = spring(dampingRatio = 0.7f, stiffness = 450f),
                        label = "fs_dot_w"
                    )
                    Box(
                        modifier = Modifier
                            .height(6.dp)
                            .width(dotW)
                            .clip(CircleShape)
                            .background(if (isSelected) Color(0xFF0095F6) else Color.White.copy(alpha = 0.45f))
                    )
                }
            }
        }
    }
}

/**
 * Full-screen Photo Viewer with pinch-to-zoom, pan, double-tap zoom, and top metadata bar.
 */
@Composable
fun FullScreenPhotoViewer(
    imageUrl: String,
    title: String? = null,
    subtitle: String? = null,
    filterId: String = "normal",
    filterIntensity: Float = 1f,
    isFilterBaked: Boolean = false,
    onDismiss: () -> Unit
) {
    var scale by remember { mutableFloatStateOf(1f) }
    var offset by remember { mutableStateOf(Offset.Zero) }
    val photoColorFilter = com.example.filters.rememberComposeFilterColorFilter(
        filterId = filterId,
        intensity = filterIntensity,
        isFilterBaked = isFilterBaked
    )

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // Interactive Zoomable and Pannable Image
            SubcomposeAsyncImage(
                model = imageUrl,
                contentDescription = "Full Screen Photo",
                colorFilter = photoColorFilter,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                } else {
                                    scale = 2.5f
                                }
                            }
                        )
                    }
                    .pointerInput(Unit) {
                        detectTransformGestures { _, pan, zoom, _ ->
                            scale = (scale * zoom).coerceIn(1f, 5f)
                            if (scale > 1f) {
                                val maxOffset = 1000f * (scale - 1f)
                                offset = Offset(
                                    x = (offset.x + pan.x).coerceIn(-maxOffset, maxOffset),
                                    y = (offset.y + pan.y).coerceIn(-maxOffset, maxOffset)
                                )
                            } else {
                                offset = Offset.Zero
                            }
                        }
                    }
                    .graphicsLayer(
                        scaleX = scale,
                        scaleY = scale,
                        translationX = offset.x,
                        translationY = offset.y
                    ),
                contentScale = ContentScale.Fit,
                loading = {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = Color.White, strokeWidth = 3.dp)
                    }
                },
                error = {
                    Column(
                        modifier = Modifier.fillMaxSize(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.Center
                    ) {
                        Icon(Icons.Default.BrokenImage, contentDescription = "Error", tint = Color.Gray, modifier = Modifier.size(64.dp))
                        Spacer(modifier = Modifier.height(12.dp))
                        Text("Failed to load photo", color = Color.White, fontSize = 14.sp)
                    }
                }
            )
            com.example.filters.FilterEffectOverlay(
                filterId = filterId,
                intensity = filterIntensity,
                isVideo = false,
                isFilterBaked = isFilterBaked
            )

            // Top Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 12.dp, vertical = 8.dp)
                    .background(Color.Black.copy(alpha = 0.45f), shape = RoundedCornerShape(16.dp))
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onDismiss) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = Color.White
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title ?: "Photo",
                        color = Color.White,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1
                    )
                    if (!subtitle.isNullOrEmpty()) {
                        Text(
                            text = subtitle,
                            color = Color.White.copy(alpha = 0.7f),
                            fontSize = 12.sp,
                            maxLines = 1
                        )
                    }
                }

                if (scale > 1f) {
                    IconButton(onClick = {
                        scale = 1f
                        offset = Offset.Zero
                    }) {
                        Icon(Icons.Default.ZoomOutMap, contentDescription = "Reset Zoom", tint = Color.White)
                    }
                }
            }
        }
    }
}

/**
 * Full-screen Video Player with ExoPlayer, Play/Pause, Mute/Unmute, Seekbar, and Time indicators.
 */
@Composable
fun FullScreenVideoViewer(
    videoUrl: String,
    title: String? = null,
    subtitle: String? = null,
    filterId: String = "normal",
    filterIntensity: Float = 1f,
    isFilterBaked: Boolean = false,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var isPlaying by remember { mutableStateOf(true) }
    var isMuted by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var totalDurationMs by remember { mutableLongStateOf(1L) }
    var showControls by remember { mutableStateOf(true) }

    val resolvedUrl = remember(videoUrl) { com.example.utils.MediaResolver.resolveVideoUrl(videoUrl) }
    val exoPlayer = remember(resolvedUrl) {
        ExoPlayerUtils.createExoPlayer(context).apply {
            repeatMode = Player.REPEAT_MODE_ALL
            playWhenReady = true
            if (resolvedUrl.isNotBlank()) {
                setMediaItem(MediaItem.fromUri(Uri.parse(resolvedUrl)))
                prepare()
            }
        }
    }

    DisposableEffect(exoPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_READY) {
                    totalDurationMs = exoPlayer.duration.coerceAtLeast(1L)
                }
            }
        }
        exoPlayer.addListener(listener)
        onDispose {
            exoPlayer.removeListener(listener)
            ExoPlayerUtils.safeRelease(exoPlayer)
        }
    }

    // Auto-progress tracker
    LaunchedEffect(isPlaying) {
        while (true) {
            if (exoPlayer.isPlaying) {
                currentPositionMs = exoPlayer.currentPosition
                totalDurationMs = exoPlayer.duration.coerceAtLeast(1L)
            }
            delay(200)
        }
    }

    // Auto-hide controls after 4 seconds
    LaunchedEffect(showControls) {
        if (showControls) {
            delay(4000)
            showControls = false
        }
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    showControls = !showControls
                }
        ) {
            // Texture / Surface Player
            AndroidView(
                factory = { ctx ->
                    ExoPlayerUtils.createTexturePlayerView(ctx).apply {
                        player = exoPlayer
                        useController = false
                        if (!isFilterBaked) {
                            com.example.filters.InstagramFilterPipeline.applyVideoRenderFilter(
                                playerView = this,
                                filterId = filterId,
                                intensity = filterIntensity
                            )
                        }
                    }
                },
                update = { view ->
                    if (view.player != exoPlayer) view.player = exoPlayer
                    if (!isFilterBaked) {
                        com.example.filters.InstagramFilterPipeline.applyVideoRenderFilter(
                            playerView = view,
                            filterId = filterId,
                            intensity = filterIntensity
                        )
                    }
                },
                modifier = Modifier.fillMaxSize()
            )
            com.example.filters.FilterEffectOverlay(
                filterId = filterId,
                intensity = filterIntensity,
                isVideo = true,
                isFilterBaked = isFilterBaked
            )

            // Controls Overlay
            AnimatedVisibility(
                visible = showControls,
                enter = fadeIn(),
                exit = fadeOut(),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.4f))
                ) {
                    // Top App Bar
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.TopCenter)
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        IconButton(onClick = onDismiss) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                contentDescription = "Back",
                                tint = Color.White
                            )
                        }

                        Spacer(modifier = Modifier.width(8.dp))

                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = title ?: "Video",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp,
                                maxLines = 1
                            )
                            if (!subtitle.isNullOrEmpty()) {
                                Text(
                                    text = subtitle,
                                    color = Color.White.copy(alpha = 0.7f),
                                    fontSize = 12.sp,
                                    maxLines = 1
                                )
                            }
                        }

                        IconButton(onClick = {
                            isMuted = !isMuted
                            exoPlayer.volume = if (isMuted) 0f else 1f
                        }) {
                            Icon(
                                imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = if (isMuted) "Unmute" else "Mute",
                                tint = Color.White
                            )
                        }
                    }

                    // Center Play/Pause Button
                    Box(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.6f))
                            .clickable {
                                if (isPlaying) exoPlayer.pause() else exoPlayer.play()
                            },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            contentDescription = if (isPlaying) "Pause" else "Play",
                            tint = Color.White,
                            modifier = Modifier.size(40.dp)
                        )
                    }

                    // Bottom Bar with Progress Slider and Time
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatDurationMs(currentPositionMs),
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                            Text(
                                text = formatDurationMs(totalDurationMs),
                                color = Color.White.copy(alpha = 0.8f),
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium
                            )
                        }

                        val progress = if (totalDurationMs > 0) {
                            (currentPositionMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        Slider(
                            value = progress,
                            onValueChange = { newProgress ->
                                val seekTo = (newProgress * totalDurationMs).toLong()
                                exoPlayer.seekTo(seekTo)
                                currentPositionMs = seekTo
                            },
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = Color.White.copy(alpha = 0.3f)
                            )
                        )
                    }
                }
            }
        }
    }
}

private val DM_BEAUTY_FILTER = EditorFilterPreset(
    id = "beauty_glow",
    name = "Beauty ✨",
    brightnessDelta = 0.05f,
    contrastMul = 0.94f,
    saturationMul = 1.08f,
    warmthDelta = 0.14f,
    fadeDelta = 0.14f,
    tintColor = Color(0xFFFFD1DC),
    tintAlpha = 0.07f
)

private val DM_PHOTO_FILTERS: List<EditorFilterPreset> by lazy {
    buildList {
        add(EDITOR_FILTER_PRESETS.first())
        add(DM_BEAUTY_FILTER)
        addAll(EDITOR_FILTER_PRESETS.drop(1))
    }
}

/**
 * Bakes the selected Instagram-style photo filter onto a JPEG file in app cache so the
 * sent photo preserves exact filter visuals when viewed by the recipient.
 */
private suspend fun bakeDmPhotoFilterToCache(
    context: Context,
    sourceUri: Uri,
    filter: EditorFilterPreset
): Uri = withContext(Dispatchers.IO) {
    if (filter.id == "normal") return@withContext sourceUri
    try {
        val maxDim = 1440
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(sourceUri)?.use {
            BitmapFactory.decodeStream(it, null, bounds)
        }
        var sampleSize = 1
        while ((bounds.outWidth / sampleSize) > maxDim * 2 || (bounds.outHeight / sampleSize) > maxDim * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        val decoded = context.contentResolver.openInputStream(sourceUri)?.use {
            BitmapFactory.decodeStream(it, null, opts)
        } ?: return@withContext sourceUri

        val orientation = try {
            context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                ExifInterface(stream).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            } ?: ExifInterface.ORIENTATION_NORMAL
        } catch (_: Exception) {
            ExifInterface.ORIENTATION_NORMAL
        }

        val oriented = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> Matrix().apply { postRotate(90f) }
            ExifInterface.ORIENTATION_ROTATE_180 -> Matrix().apply { postRotate(180f) }
            ExifInterface.ORIENTATION_ROTATE_270 -> Matrix().apply { postRotate(270f) }
            else -> null
        }?.let { m ->
            Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true).also {
                if (it != decoded) decoded.recycle()
            }
        } ?: decoded

        val scale = minOf(1f, maxDim.toFloat() / maxOf(oriented.width, oriented.height))
        val outW = (oriented.width * scale).roundToInt().coerceAtLeast(1)
        val outH = (oriented.height * scale).roundToInt().coerceAtLeast(1)

        val output = Bitmap.createBitmap(outW, outH, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val drawMatrix = Matrix().apply { postScale(scale, scale) }
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(
                buildCombinedAndroidColorMatrix(filter, ColorAdjustments())
            )
        }
        canvas.drawBitmap(oriented, drawMatrix, paint)
        oriented.recycle()

        if (filter.tintAlpha > 0f) {
            val tintPaint = Paint().apply {
                color = android.graphics.Color.argb(
                    (filter.tintAlpha * 255).roundToInt().coerceIn(0, 255),
                    (filter.tintColor.red * 255).roundToInt(),
                    (filter.tintColor.green * 255).roundToInt(),
                    (filter.tintColor.blue * 255).roundToInt()
                )
            }
            canvas.drawRect(0f, 0f, outW.toFloat(), outH.toFloat(), tintPaint)
        }

        val outFile = File(context.cacheDir, "dm_filtered_${System.currentTimeMillis()}.jpg")
        FileOutputStream(outFile).use { out ->
            output.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        output.recycle()
        Uri.fromFile(outFile)
    } catch (_: Exception) {
        sourceUri
    }
}

/**
 * Preview dialog shown before sending a photo or video.
 * Allows user to review the media, apply Instagram-style photo filters, enter an optional caption, and send.
 */
@Composable
fun MediaSendPreviewDialog(
    mediaUri: Uri,
    isVideo: Boolean,
    onSend: (caption: String) -> Unit,
    onDismiss: () -> Unit,
    onSendFiltered: ((filteredUri: Uri, caption: String) -> Unit)? = null
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    LaunchedEffect(Unit) {
        com.example.ui.filters.Snapchat3DFilterStore.ensureLoaded(context)
    }
    val all3DLenses by com.example.ui.filters.Snapchat3DFilterStore.allLensesFlow.collectAsState()
    var caption by remember { mutableStateOf("") }
    var selectedFilter by remember { mutableStateOf(DM_PHOTO_FILTERS.first()) }
    var selected3DLens by remember { mutableStateOf(com.example.ui.filters.BUILTIN_3D_LENSES.first()) }
    var use3DMode by remember { mutableStateOf(false) }
    var showAllEffectsSheet by remember { mutableStateOf(false) }
    var showFilterTray by remember { mutableStateOf(!isVideo) }
    var isBakingFilter by remember { mutableStateOf(false) }
    var isGoldSpoiler by remember { mutableStateOf(false) }

    val activePresetForColor = remember(selectedFilter, selected3DLens, use3DMode, isVideo) {
        if (isVideo) DM_PHOTO_FILTERS.first()
        else if (use3DMode && selected3DLens.id != "none") {
            com.example.ui.filters.Snapchat3DFilterStore.resolveColorPreset(selected3DLens.colorPresetId)
        } else {
            selectedFilter
        }
    }
    val activeColorFilter = remember(activePresetForColor, isVideo) {
        if (isVideo || activePresetForColor.id == "normal") null
        else ColorFilter.colorMatrix(buildCombinedComposeColorMatrix(activePresetForColor, ColorAdjustments()))
    }

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black)
        ) {
            // Media Preview
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(bottom = if (!isVideo && showFilterTray) 208.dp else 80.dp)
            ) {
                SubcomposeAsyncImage(
                    model = mediaUri,
                    contentDescription = "Selected Media Preview",
                    colorFilter = activeColorFilter,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                    loading = {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator(color = Color.White)
                        }
                    }
                )
                if (!isVideo && use3DMode && selected3DLens.id != "none") {
                    com.example.ui.filters.Snapchat3DFilterOverlay(
                        lens = selected3DLens,
                        faces = emptyList(),
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (!isVideo && activePresetForColor.tintAlpha > 0f) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(activePresetForColor.tintColor.copy(alpha = activePresetForColor.tintAlpha))
                    )
                }
            }

            // Video indicator overlay
            if (isVideo) {
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(56.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.65f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.PlayArrow,
                        contentDescription = "Video",
                        tint = Color.White,
                        modifier = Modifier.size(36.dp)
                    )
                }
            }

            // Top Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(Color.Black.copy(alpha = 0.5f))
                ) {
                    Icon(Icons.Default.Close, contentDescription = "Cancel", tint = Color.White)
                }

                Text(
                    text = if (isVideo) "Send Video" else "Send Photo",
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    fontSize = 17.sp
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Surface(
                        onClick = { isGoldSpoiler = !isGoldSpoiler },
                        shape = RoundedCornerShape(18.dp),
                        color = if (isGoldSpoiler) Color(0xFFFFD700).copy(alpha = 0.92f) else Color.Black.copy(alpha = 0.55f),
                        border = BorderStroke(
                            1.dp,
                            if (isGoldSpoiler) Color(0xFFFFF4B8) else Color.White.copy(alpha = 0.25f)
                        )
                    ) {
                        Text(
                            text = if (isGoldSpoiler) "✨ Spoiler ON" else "✨ Spoiler",
                            color = if (isGoldSpoiler) Color(0xFF1F1604) else Color(0xFFFFD700),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                    if (!isVideo) {
                        Surface(
                            onClick = { showFilterTray = !showFilterTray },
                            shape = RoundedCornerShape(18.dp),
                            color = if (selectedFilter.id != "normal" || showFilterTray) Color(0xFF0095F6).copy(alpha = 0.9f) else Color.Black.copy(alpha = 0.55f),
                            border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.AutoFixHigh, contentDescription = "Photo Filters", tint = Color.White, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(4.dp))
                                Text(
                                    text = if (use3DMode && selected3DLens.id != "none") "${selected3DLens.emoji} ${selected3DLens.name}"
                                    else if (selectedFilter.id == "normal") "Filters" else selectedFilter.name,
                                    color = Color.White,
                                    fontSize = 11.5.sp,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }
            }

            // Bottom Controls (Filter Strip + Caption & Send Bar)
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
            ) {
                AnimatedVisibility(visible = !isVideo && showFilterTray) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color.Black.copy(alpha = 0.62f))
                            .padding(top = 6.dp)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 14.dp, vertical = 2.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            FilterChip(
                                selected = !use3DMode,
                                onClick = { use3DMode = false },
                                label = { Text("🎨 Color Filters", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                            )
                            FilterChip(
                                selected = use3DMode,
                                onClick = { use3DMode = true },
                                label = { Text("🪄 3D AR & AI (${all3DLenses.size})", fontSize = 11.sp, fontWeight = FontWeight.Bold) }
                            )
                        }
                        if (use3DMode) {
                            com.example.ui.filters.Snapchat3DFilterBar(
                                lenses = all3DLenses,
                                selectedLens = selected3DLens,
                                onSelectLens = { selected3DLens = it },
                                onOpenBrowser = { showAllEffectsSheet = true }
                            )
                        } else {
                            LazyRow(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 6.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(DM_PHOTO_FILTERS, key = { it.id }) { preset ->
                                    val isSelected = selectedFilter.id == preset.id
                                    val thumbFilter = remember(preset.id) {
                                        if (preset.id == "normal") null
                                        else ColorFilter.colorMatrix(buildCombinedComposeColorMatrix(preset, ColorAdjustments()))
                                    }
                                    Column(
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                        modifier = Modifier
                                            .width(64.dp)
                                            .clickable { selectedFilter = preset }
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(12.dp))
                                                .background(Color(0xFF1E1E1E))
                                        ) {
                                            AsyncImage(
                                                model = mediaUri,
                                                contentDescription = preset.name,
                                                colorFilter = thumbFilter,
                                                contentScale = ContentScale.Crop,
                                                modifier = Modifier.fillMaxSize()
                                            )
                                            if (preset.tintAlpha > 0f) {
                                                Box(
                                                    modifier = Modifier
                                                        .fillMaxSize()
                                                        .background(preset.tintColor.copy(alpha = preset.tintAlpha))
                                                )
                                            }
                                            if (isSelected) {
                                                Surface(
                                                    color = Color.Transparent,
                                                    border = BorderStroke(2.dp, Color(0xFF0095F6)),
                                                    shape = RoundedCornerShape(12.dp),
                                                    modifier = Modifier.fillMaxSize()
                                                ) {}
                                            }
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                        Text(
                                            text = preset.name,
                                            color = if (isSelected) Color(0xFF4FC3F7) else Color.White.copy(alpha = 0.85f),
                                            fontSize = 10.5.sp,
                                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // Bottom Caption & Send Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp)
                        .clip(RoundedCornerShape(28.dp))
                        .background(Color(0xFF1E1E1E).copy(alpha = 0.95f))
                        .padding(horizontal = 12.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextField(
                        value = caption,
                        onValueChange = { caption = it },
                        placeholder = { Text("Add a caption...", color = Color.Gray, fontSize = 15.sp) },
                        modifier = Modifier.weight(1f),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                            focusedTextColor = Color.White,
                            unfocusedTextColor = Color.White
                        ),
                        maxLines = 3
                    )

                    FloatingActionButton(
                        onClick = {
                            if (isBakingFilter) return@FloatingActionButton
                            val baseTrimmed = caption.trim()
                            val trimmed = if (isGoldSpoiler && !baseTrimmed.contains("[SPOILER]")) {
                                "[SPOILER] $baseTrimmed".trim()
                            } else {
                                baseTrimmed
                            }
                            val has3D = use3DMode && selected3DLens.id != "none"
                            val hasColor = !use3DMode && selectedFilter.id != "normal"
                            if (isVideo || (!has3D && !hasColor)) {
                                if (onSendFiltered != null) onSendFiltered(mediaUri, trimmed)
                                else onSend(trimmed)
                            } else {
                                isBakingFilter = true
                                scope.launch {
                                    val filteredUri = if (has3D) {
                                        com.example.ui.filters.bakeSnapchat3DFilterToCache(context, mediaUri, selected3DLens)
                                    } else {
                                        bakeDmPhotoFilterToCache(context, mediaUri, selectedFilter)
                                    }
                                    isBakingFilter = false
                                    if (filteredUri == mediaUri) {
                                        Toast.makeText(context, "Could not apply filter, sending original", Toast.LENGTH_SHORT).show()
                                    }
                                    if (onSendFiltered != null) onSendFiltered(filteredUri, trimmed)
                                    else onSend(trimmed)
                                }
                            }
                        },
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(46.dp),
                        shape = CircleShape
                    ) {
                        if (isBakingFilter) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = "Send",
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                }
            }
            if (showAllEffectsSheet) {
                com.example.ui.filters.InstagramEffectsDiscoverySheet(
                    lenses = all3DLenses,
                    selectedLens = selected3DLens,
                    onSelectLens = {
                        selected3DLens = it
                        use3DMode = true
                    },
                    onDismiss = { showAllEffectsSheet = false }
                )
            }
        }
    }
}

/**
 * Helper to get video duration in seconds.
 */
fun getVideoDurationSeconds(context: Context, uri: Uri): Int {
    return try {
        val retriever = MediaMetadataRetriever()
        retriever.setDataSource(context, uri)
        val time = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
        retriever.release()
        val timeInMillis = time?.toLongOrNull() ?: 0L
        (timeInMillis / 1000).toInt()
    } catch (e: Exception) {
        0
    }
}

/**
 * Format duration string from seconds (e.g. 75 -> "1:15")
 */
fun formatDurationSeconds(totalSeconds: Int): String {
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
}

/**
 * Format duration string from milliseconds.
 */
fun formatDurationMs(ms: Long): String {
    val totalSeconds = (ms / 1000).toInt()
    val minutes = totalSeconds / 60
    val seconds = totalSeconds % 60
    return String.format(Locale.getDefault(), "%d:%02d", minutes, seconds)
}
