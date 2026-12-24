package com.example.ui

import androidx.compose.animation.AnimatedContent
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
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.model.GlobalUploadManager
import com.example.model.UploadStatus
import kotlin.math.roundToInt

/**
 * Instagram 2026-inspired Dynamic Frosted Glass Upload Banner.
 * Features:
 * - Default sleek Dynamic Island glass pill with animated gradient progress bar & AI Companion badge
 * - Tap pill to collapse into a draggable 58dp circular floating orb (and vice versa)
 * - Smooth spring success checkmark, stage progress text, shimmer sweep, and error retry/dismiss
 */
@Composable
fun InstagramUploadBanner(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val maxDragLeftPx = with(density) { (config.screenWidthDp - 96).coerceAtLeast(100).dp.toPx() }
    val maxDragDownPx = with(density) { (config.screenHeightDp - 180).coerceAtLeast(160).dp.toPx() }

    val uploadState by GlobalUploadManager.currentUpload.collectAsStateWithLifecycle()
    val isPostingStory by GlobalState.isPostingStory.collectAsStateWithLifecycle()

    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var isCollapsedOrb by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = uploadState != null || isPostingStory,
        enter = scaleIn(
            initialScale = 0.78f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        ) + fadeIn(animationSpec = tween(240)),
        exit = scaleOut(targetScale = 0.8f, animationSpec = tween(220)) + fadeOut(animationSpec = tween(200)),
        modifier = modifier
    ) {
        val upload = uploadState
        if (upload == null && !isPostingStory) return@AnimatedVisibility

        val rawProgress = if (isPostingStory) 0.56f else (upload?.progress ?: 0f)
        val animatedProgress by animateFloatAsState(
            targetValue = rawProgress.coerceIn(0.03f, 1f),
            animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
            label = "upload_progress"
        )

        val infiniteTransition = rememberInfiniteTransition(label = "ig_upload_anim")
        val ringSpinDeg by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(tween(1150, easing = LinearEasing), RepeatMode.Restart),
            label = "ring_spin"
        )
        val shimmerShift by infiniteTransition.animateFloat(
            initialValue = -1f,
            targetValue = 2f,
            animationSpec = infiniteRepeatable(tween(1500, easing = LinearEasing), RepeatMode.Restart),
            label = "bar_shimmer"
        )

        val displayThumbnail = upload?.thumbnailUri
        val isSuccess = upload?.status == UploadStatus.SUCCESS
        val isError = upload?.status == UploadStatus.ERROR
        val isActivelyUploading = !isSuccess && !isError
        val percent = (animatedProgress * 100).roundToInt().coerceIn(0, 100)

        val stageLabel = when {
            isSuccess -> "Posted! Looking great"
            isError -> "Upload interrupted"
            isPostingStory -> "Sharing to Story..."
            percent < 20 -> "AI optimizing quality..."
            percent < 55 -> "Uploading securely..."
            percent < 85 -> "Finishing up..."
            else -> "Publishing live..."
        }

        val displayTitle = if (isPostingStory) {
            "Uploading Story"
        } else {
            upload?.caption?.takeIf { it.isNotBlank() } ?: if (upload?.isVideo == true) "Publishing Reel" else "Publishing Post"
        }

        val igGradient = Brush.horizontalGradient(
            listOf(
                Color(0xFFFBAA47),
                Color(0xFFFF3366),
                Color(0xFF9933FF),
                Color(0xFF38BDF8)
            )
        )

        Box(
            modifier = Modifier
                .offset { IntOffset(dragX.roundToInt(), dragY.roundToInt()) }
                .pointerInput(maxDragLeftPx, maxDragDownPx) {
                    detectDragGestures { change, dragAmount ->
                        change.consume()
                        dragX = (dragX + dragAmount.x).coerceIn(-maxDragLeftPx, 16f)
                        dragY = (dragY + dragAmount.y).coerceIn(0f, maxDragDownPx)
                    }
                }
        ) {
            AnimatedContent(
                targetState = isCollapsedOrb && !isError,
                transitionSpec = {
                    (fadeIn(tween(180)) + scaleIn(initialScale = 0.85f)) togetherWith
                        (fadeOut(tween(140)) + scaleOut(targetScale = 0.85f))
                },
                label = "upload_banner_mode"
            ) { compact ->
                if (compact) {
                    // Compact Floating Circular Orb
                    Box(
                        modifier = Modifier
                            .size(58.dp)
                            .shadow(14.dp, CircleShape)
                            .clip(CircleShape)
                            .background(Color(0xE8101218))
                            .clickable { isCollapsedOrb = false }
                            .testTag("upload_floating_orb"),
                        contentAlignment = Alignment.Center
                    ) {
                        if (displayThumbnail != null && displayThumbnail.toString().isNotBlank()) {
                            AsyncImage(
                                model = displayThumbnail,
                                contentDescription = "Upload Thumbnail",
                                modifier = Modifier.size(46.dp).clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Box(
                                modifier = Modifier
                                    .size(46.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.48f))
                            )
                        }

                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val strokeW = 3.dp.toPx()
                            val inset = strokeW / 2f + 1.dp.toPx()
                            val arcSize = Size(size.width - inset * 2f, size.height - inset * 2f)
                            drawArc(
                                color = Color.White.copy(alpha = 0.14f),
                                startAngle = 0f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokeW)
                            )
                            if (isSuccess) {
                                drawArc(
                                    color = Color(0xFF00E676),
                                    startAngle = -90f,
                                    sweepAngle = 360f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                )
                            } else {
                                drawArc(
                                    brush = Brush.sweepGradient(
                                        listOf(
                                            Color(0xFFFBAA47),
                                            Color(0xFFFF3366),
                                            Color(0xFF9933FF),
                                            Color(0xFF38BDF8),
                                            Color(0xFFFBAA47)
                                        )
                                    ),
                                    startAngle = -90f,
                                    sweepAngle = (animatedProgress * 360f).coerceAtLeast(18f),
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                )
                                rotate(degrees = ringSpinDeg) {
                                    drawArc(
                                        color = Color.White.copy(alpha = 0.9f),
                                        startAngle = -90f,
                                        sweepAngle = 40f,
                                        useCenter = false,
                                        topLeft = Offset(inset, inset),
                                        size = arcSize,
                                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                    )
                                }
                            }
                        }

                        if (isSuccess) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Uploaded",
                                tint = Color(0xFF00E676),
                                modifier = Modifier.size(24.dp)
                            )
                        } else {
                            Text(
                                text = "$percent%",
                                color = Color.White,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                } else {
                    // Expanded Dynamic Island Frosted Glass Pill
                    Surface(
                        shape = RoundedCornerShape(22.dp),
                        color = Color(0xEB11131A),
                        shadowElevation = 14.dp,
                        border = BorderStroke(
                            1.dp,
                            when {
                                isError -> Color(0xFFFF5252).copy(alpha = 0.6f)
                                isSuccess -> Color(0xFF00E676).copy(alpha = 0.6f)
                                else -> Color.White.copy(alpha = 0.18f)
                            }
                        ),
                        modifier = Modifier
                            .widthIn(min = 250.dp, max = 328.dp)
                            .clickable { if (!isError) isCollapsedOrb = true }
                            .testTag("upload_floating_orb")
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Rounded Media Preview Thumbnail with micro badge
                                Box(
                                    modifier = Modifier
                                        .size(42.dp)
                                        .clip(RoundedCornerShape(12.dp))
                                        .background(Color(0xFF1F2430)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (displayThumbnail != null && displayThumbnail.toString().isNotBlank()) {
                                        AsyncImage(
                                            model = displayThumbnail,
                                            contentDescription = "Uploading thumbnail",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier.fillMaxSize()
                                        )
                                    }
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color.Black.copy(alpha = if (isActivelyUploading) 0.28f else 0.15f))
                                    )
                                    when {
                                        isSuccess -> Icon(
                                            Icons.Default.CheckCircle,
                                            contentDescription = "Done",
                                            tint = Color(0xFF00E676),
                                            modifier = Modifier.size(22.dp)
                                        )
                                        isError -> Icon(
                                            Icons.Default.ErrorOutline,
                                            contentDescription = "Error",
                                            tint = Color(0xFFFF5252),
                                            modifier = Modifier.size(22.dp)
                                        )
                                        upload?.isVideo == true -> Icon(
                                            Icons.Default.PlayArrow,
                                            contentDescription = "Reel uploading",
                                            tint = Color.White,
                                            modifier = Modifier.size(20.dp)
                                        )
                                        else -> Icon(
                                            Icons.Default.AutoAwesome,
                                            contentDescription = "AI uploading",
                                            tint = Color(0xFFFFD54F),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                }

                                // Title + Stage + AI Companion badge
                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = displayTitle,
                                            color = Color.White,
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        if (!isError) {
                                            Surface(
                                                shape = RoundedCornerShape(8.dp),
                                                color = Color(0xFF7928CA).copy(alpha = 0.35f),
                                                border = BorderStroke(0.6.dp, Color(0xFFE040FB).copy(alpha = 0.55f))
                                            ) {
                                                Row(
                                                    modifier = Modifier.padding(horizontal = 5.dp, vertical = 1.5.dp),
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                                                ) {
                                                    Icon(
                                                        Icons.Default.AutoAwesome,
                                                        contentDescription = null,
                                                        tint = Color(0xFFF5D0FE),
                                                        modifier = Modifier.size(9.dp)
                                                    )
                                                    Text(
                                                        "AI",
                                                        color = Color(0xFFF5D0FE),
                                                        fontSize = 8.5.sp,
                                                        fontWeight = FontWeight.ExtraBold
                                                    )
                                                }
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(1.dp))
                                    Text(
                                        text = upload?.statusText?.takeIf { it.isNotBlank() && isError } ?: stageLabel,
                                        color = when {
                                            isError -> Color(0xFFFF8A80)
                                            isSuccess -> Color(0xFF69F0AE)
                                            else -> Color(0xFFCBD5E1)
                                        },
                                        fontSize = 11.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }

                                // Right: % or Retry / Dismiss
                                if (isError && upload?.canRetry == true) {
                                    IconButton(
                                        onClick = { GlobalUploadManager.retryLastUpload(context) },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("upload_retry_button")
                                    ) {
                                        Icon(
                                            Icons.Default.Refresh,
                                            contentDescription = "Retry upload",
                                            tint = Color(0xFF00E676),
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                }
                                if (!isActivelyUploading) {
                                    IconButton(
                                        onClick = {
                                            GlobalUploadManager.dismissUpload()
                                        },
                                        modifier = Modifier
                                            .size(48.dp)
                                            .testTag("upload_dismiss_button")
                                    ) {
                                        Icon(
                                            Icons.Default.Close,
                                            contentDescription = "Dismiss",
                                            tint = Color(0xFF94A3B8),
                                            modifier = Modifier.size(18.dp)
                                        )
                                    }
                                } else {
                                    Text(
                                        text = "$percent%",
                                        color = Color.White,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }

                            // Shimmering Instagram Gradient Progress Bar
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(4.5.dp)
                                    .clip(RoundedCornerShape(100.dp))
                                    .background(Color.White.copy(alpha = 0.14f))
                            ) {
                                Box(
                                    modifier = Modifier
                                        .fillMaxHeight()
                                        .fillMaxWidth(
                                            when {
                                                isSuccess -> 1f
                                                isError -> animatedProgress.coerceAtLeast(0.15f)
                                                else -> animatedProgress
                                            }
                                        )
                                        .clip(RoundedCornerShape(100.dp))
                                        .background(
                                            when {
                                                isSuccess -> Brush.horizontalGradient(listOf(Color(0xFF00E676), Color(0xFF00BFA5)))
                                                isError -> Brush.horizontalGradient(listOf(Color(0xFFFF5252), Color(0xFFFF1744)))
                                                else -> igGradient
                                            }
                                        )
                                )
                                if (isActivelyUploading) {
                                    Canvas(modifier = Modifier.fillMaxSize()) {
                                        val barW = size.width * animatedProgress
                                        val x = shimmerShift * barW
                                        drawRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(Color.Transparent, Color.White.copy(alpha = 0.55f), Color.Transparent),
                                                startX = x - 36f,
                                                endX = x + 36f
                                            ),
                                            size = Size(barW.coerceAtLeast(1f), size.height)
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
