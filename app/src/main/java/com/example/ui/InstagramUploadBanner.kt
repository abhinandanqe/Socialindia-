package com.example.ui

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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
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

@Composable
fun InstagramUploadBanner(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val config = LocalConfiguration.current
    val maxDragLeftPx = with(density) { (config.screenWidthDp - 84).coerceAtLeast(100).dp.toPx() }
    val maxDragDownPx = with(density) { (config.screenHeightDp - 180).coerceAtLeast(160).dp.toPx() }

    val uploadState by GlobalUploadManager.currentUpload.collectAsStateWithLifecycle()
    val isPostingStory by GlobalState.isPostingStory.collectAsStateWithLifecycle()

    var dragX by remember { mutableFloatStateOf(0f) }
    var dragY by remember { mutableFloatStateOf(0f) }
    var isExpanded by remember { mutableStateOf(false) }

    AnimatedVisibility(
        visible = uploadState != null || isPostingStory,
        enter = scaleIn(
            initialScale = 0.65f,
            animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)
        ) + fadeIn(animationSpec = tween(220)),
        exit = scaleOut(targetScale = 0.65f, animationSpec = tween(200)) + fadeOut(animationSpec = tween(200)),
        modifier = modifier
    ) {
        val upload = uploadState
        if (upload == null && !isPostingStory) return@AnimatedVisibility

        val animatedProgress by animateFloatAsState(
            targetValue = upload?.progress ?: 0.52f,
            animationSpec = tween(durationMillis = 320, easing = FastOutSlowInEasing),
            label = "upload_orb_progress"
        )

        val infiniteTransition = rememberInfiniteTransition(label = "charging_upload_orb")
        val ringSpinDeg by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1200, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "charging_orb_spin"
        )

        val displayThumbnail = upload?.thumbnailUri
        val displayCaption = if (isPostingStory) "Uploading Story" else (upload?.caption?.takeIf { it.isNotBlank() } ?: "Publishing")
        val displayStatusText = if (isPostingStory) "Posting to Story..." else upload?.statusText ?: ""
        val isSuccess = upload?.status == UploadStatus.SUCCESS
        val isError = upload?.status == UploadStatus.ERROR
        val animatedProgressToUse = (if (isPostingStory) 0.52f else animatedProgress).coerceIn(0f, 1f)
        val isActivelyUploading = !isSuccess && !isError

        Column(
            horizontalAlignment = Alignment.End,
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
            // Movable Circular 64dp Floating Upload Orb with Mobile Charging Sweep Ring
            Box(
                modifier = Modifier
                    .size(64.dp)
                    .shadow(12.dp, CircleShape)
                    .clip(CircleShape)
                    .background(Color(0xFF13161C))
                    .clickable {
                        if (isSuccess || isError) {
                            isExpanded = !isExpanded
                        } else {
                            isExpanded = !isExpanded
                        }
                    }
                    .testTag("upload_floating_orb"),
                contentAlignment = Alignment.Center
            ) {
                if (displayThumbnail != null && displayThumbnail.toString().isNotBlank()) {
                    AsyncImage(
                        model = displayThumbnail,
                        contentDescription = "Upload Thumbnail",
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape),
                        contentScale = ContentScale.Crop
                    )
                    Box(
                        modifier = Modifier
                            .size(50.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.45f))
                    )
                }

                // Circular progress track + spinning mobile-charging arc
                Canvas(modifier = Modifier.fillMaxSize()) {
                    val strokeW = 3.5.dp.toPx()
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
                    when {
                        isSuccess -> {
                            drawArc(
                                color = Color(0xFF00E676),
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                        }
                        isError -> {
                            drawArc(
                                color = Color(0xFFFF5252),
                                startAngle = -90f,
                                sweepAngle = 360f,
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                        }
                        else -> {
                            drawArc(
                                brush = Brush.sweepGradient(
                                    listOf(
                                        Color(0xFF00E676),
                                        Color(0xFF00E5FF),
                                        Color(0xFF00C853),
                                        Color(0xFF00E676)
                                    )
                                ),
                                startAngle = -90f,
                                sweepAngle = (animatedProgressToUse * 360f).coerceAtLeast(16f),
                                useCenter = false,
                                topLeft = Offset(inset, inset),
                                size = arcSize,
                                style = Stroke(width = strokeW, cap = StrokeCap.Round)
                            )
                            rotate(degrees = ringSpinDeg) {
                                drawArc(
                                    color = Color.White.copy(alpha = 0.85f),
                                    startAngle = -90f,
                                    sweepAngle = 42f,
                                    useCenter = false,
                                    topLeft = Offset(inset, inset),
                                    size = arcSize,
                                    style = Stroke(width = strokeW, cap = StrokeCap.Round)
                                )
                            }
                        }
                    }
                }

                // Centered Icon / % readout inside circle
                when {
                    isSuccess -> {
                        Icon(
                            imageVector = Icons.Default.CheckCircle,
                            contentDescription = "Uploaded",
                            tint = Color(0xFF00E676),
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    isError -> {
                        Icon(
                            imageVector = Icons.Default.ErrorOutline,
                            contentDescription = "Upload Error",
                            tint = Color(0xFFFF5252),
                            modifier = Modifier.size(24.dp)
                        )
                    }
                    else -> {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                imageVector = if (upload?.isVideo == true) Icons.Default.PlayArrow else Icons.Default.Bolt,
                                contentDescription = "Uploading",
                                tint = Color(0xFF00E676),
                                modifier = Modifier.size(14.dp)
                            )
                            Text(
                                text = "${(animatedProgressToUse * 100).toInt()}%",
                                color = Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            // Expandable mini status popover (appears on tap without hogging screen)
            AnimatedVisibility(visible = isExpanded || isError) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = Color(0xFF151820).copy(alpha = 0.96f),
                    shadowElevation = 10.dp,
                    modifier = Modifier
                        .padding(top = 6.dp)
                        .widthIn(min = 170.dp, max = 240.dp)
                        .border(
                            1.dp,
                            when {
                                isError -> Color(0xFFFF5252).copy(alpha = 0.55f)
                                isSuccess -> Color(0xFF00E676).copy(alpha = 0.55f)
                                else -> Color.White.copy(alpha = 0.14f)
                            },
                            RoundedCornerShape(16.dp)
                        )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = displayCaption,
                                color = Color.White,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (displayStatusText.isNotBlank()) {
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = displayStatusText,
                                    color = if (isError) Color(0xFFFF8A80) else Color(0xFFA7F3D0),
                                    fontSize = 10.5.sp,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                        if (isError && upload?.canRetry == true) {
                            IconButton(
                                onClick = { GlobalUploadManager.retryLastUpload(context) },
                                modifier = Modifier
                                    .size(34.dp)
                                    .testTag("upload_retry_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "Retry upload",
                                    tint = Color(0xFF00E676),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (!isActivelyUploading) {
                            IconButton(
                                onClick = {
                                    isExpanded = false
                                    GlobalUploadManager.dismissUpload()
                                },
                                modifier = Modifier
                                    .size(32.dp)
                                    .testTag("upload_dismiss_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Dismiss",
                                    tint = Color.Gray,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}
