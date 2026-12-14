package com.example.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.GlobalUploadManager
import com.example.model.UploadStatus

@Composable
fun InstagramUploadBanner(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val uploadState by GlobalUploadManager.currentUpload.collectAsStateWithLifecycle()
    val isPostingStory by com.example.ui.GlobalState.isPostingStory.collectAsStateWithLifecycle()

    AnimatedVisibility(
        visible = uploadState != null || isPostingStory,
        enter = expandVertically(animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessLow)) + fadeIn(animationSpec = tween(300)),
        exit = shrinkVertically(animationSpec = tween(400)) + fadeOut(animationSpec = tween(300)),
        modifier = modifier
    ) {
        val upload = uploadState
        if (upload == null && !isPostingStory) return@AnimatedVisibility

        val animatedProgress by animateFloatAsState(
            targetValue = upload?.progress ?: 0.5f,
            animationSpec = tween(durationMillis = 350, easing = FastOutSlowInEasing),
            label = "upload_progress"
        )

        val infiniteTransition = rememberInfiniteTransition(label = "charging_upload")
        val shimmerAlpha by infiniteTransition.animateFloat(
            initialValue = 0.65f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(700, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "shimmer"
        )
        val chargeWavePhase by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(950, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "charge_wave"
        )
        val ringSpinDeg by infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(1400, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "charging_ring"
        )

        val displayThumbnail = upload?.thumbnailUri
        val displayCaption = if (isPostingStory) "Uploading Story..." else (upload?.caption?.takeIf { it.isNotBlank() } ?: "Publishing")
        val isVideoDisplay = upload?.isVideo == true || isPostingStory
        val displayStatusText = if (isPostingStory) "Supercharging story..." else upload?.statusText ?: ""
        val isSuccess = upload?.status == UploadStatus.SUCCESS
        val isError = upload?.status == UploadStatus.ERROR
        val animatedProgressToUse = (if (isPostingStory) 0.5f else animatedProgress).coerceIn(0f, 1f)
        val isActivelyUploading = !isSuccess && !isError

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 6.dp)
                .shadow(10.dp, RoundedCornerShape(16.dp))
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color(0xFF191D21),
                            Color(0xFF111518)
                        )
                    )
                )
                .border(
                    1.dp,
                    when {
                        isSuccess -> Color(0xFF00E676).copy(alpha = 0.55f)
                        isError -> Color(0xFFFF5252).copy(alpha = 0.55f)
                        else -> Color(0xFF00E676).copy(alpha = 0.40f * shimmerAlpha)
                    },
                    RoundedCornerShape(16.dp)
                )
                .clickable {
                    if (isError || isSuccess) {
                        GlobalUploadManager.dismissUpload()
                    }
                }
                .padding(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                // Thumbnail preview with mobile charging energy ring
                Box(
                    modifier = Modifier.size(50.dp),
                    contentAlignment = Alignment.Center
                ) {
                    if (isActivelyUploading) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            rotate(degrees = ringSpinDeg) {
                                drawCircle(
                                    brush = Brush.sweepGradient(
                                        listOf(
                                            Color(0xFF00E676),
                                            Color(0xFF00E5FF),
                                            Color.Transparent,
                                            Color(0xFF00E676)
                                        )
                                    ),
                                    radius = size.minDimension / 2f - 1.5.dp.toPx(),
                                    style = Stroke(width = 2.5.dp.toPx())
                                )
                            }
                        }
                    }
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(Color(0xFF232830)),
                        contentAlignment = Alignment.Center
                    ) {
                        if (displayThumbnail != null && displayThumbnail.toString().isNotBlank()) {
                            AsyncImage(
                                model = displayThumbnail,
                                contentDescription = "Upload Thumbnail",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Icon(
                                imageVector = Icons.Default.Bolt,
                                contentDescription = null,
                                tint = Color(0xFF00E676),
                                modifier = Modifier.size(22.dp)
                            )
                        }
                        if (isVideoDisplay) {
                            Box(
                                modifier = Modifier
                                    .size(18.dp)
                                    .background(Color.Black.copy(alpha = 0.55f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(12.dp)
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                // Details & Progress Column
                Column(
                    modifier = Modifier.weight(1f)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = displayCaption,
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )

                        Spacer(modifier = Modifier.width(8.dp))

                        // Status pill / percentage
                        when {
                            isSuccess == true -> {
                                val checkScale by animateFloatAsState(
                                    targetValue = 1.0f,
                                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium),
                                    label = "upload_success_scale"
                                )
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.scale(checkScale)
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.CheckCircle,
                                        contentDescription = "Completed",
                                        tint = Color(0xFF00E676),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = if ((upload?.itemCount ?: 1) > 1) "Posted ${upload?.itemCount}!" else "Posted!",
                                        color = Color(0xFF00E676),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            isError == true -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.ErrorOutline,
                                        contentDescription = "Error",
                                        tint = Color(0xFFFF5252),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(
                                        text = "Failed",
                                        color = Color(0xFFFF5252),
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                            else -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        imageVector = Icons.Default.Bolt,
                                        contentDescription = "Uploading",
                                        tint = Color(0xFF00E676).copy(alpha = shimmerAlpha),
                                        modifier = Modifier.size(16.dp)
                                    )
                                    Text(
                                        text = "${(animatedProgressToUse * 100).toInt()}%",
                                        color = Color(0xFF00E676),
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(4.dp))

                    Text(
                        text = displayStatusText,
                        color = when {
                            isSuccess == true -> Color(0xFFB9F6CA)
                            isError == true -> Color(0xFFFF8A80)
                            else -> Color(0xFFAAAAAA)
                        },
                        fontSize = 11.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )

                    Spacer(modifier = Modifier.height(6.dp))

                    // Mobile-charging liquid energy battery progress bar
                    if (!isSuccess && !isError) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Canvas(
                                modifier = Modifier
                                    .weight(1f)
                                    .height(10.dp)
                            ) {
                                val cornerPx = size.height / 2f
                                drawRoundRect(
                                    color = Color(0xFF232C28),
                                    cornerRadius = CornerRadius(cornerPx, cornerPx)
                                )
                                val fillW = (size.width * animatedProgressToUse.coerceAtLeast(0.06f)).coerceAtMost(size.width)
                                if (fillW > 0f) {
                                    drawRoundRect(
                                        brush = Brush.horizontalGradient(
                                            colors = listOf(
                                                Color(0xFF00C853),
                                                Color(0xFF00E676),
                                                Color(0xFF00E5FF)
                                            ),
                                            endX = fillW
                                        ),
                                        size = Size(fillW, size.height),
                                        cornerRadius = CornerRadius(cornerPx, cornerPx)
                                    )
                                    // Moving smartphone charge energy surge + sparks along filled liquid
                                    val pulseX = fillW * chargeWavePhase
                                    val pulseWidth = (fillW * 0.28f).coerceAtLeast(8.dp.toPx())
                                    val clampedStart = (pulseX - pulseWidth / 2f).coerceIn(0f, (fillW - 2f).coerceAtLeast(0f))
                                    val clampedW = (fillW - clampedStart).coerceAtMost(pulseWidth)
                                    if (clampedW > 1f) {
                                        drawRoundRect(
                                            brush = Brush.horizontalGradient(
                                                colors = listOf(
                                                    Color.Transparent,
                                                    Color.White.copy(alpha = 0.65f),
                                                    Color.Transparent
                                                ),
                                                startX = clampedStart,
                                                endX = clampedStart + clampedW
                                            ),
                                            topLeft = Offset(clampedStart, 0f),
                                            size = Size(clampedW, size.height),
                                            cornerRadius = CornerRadius(cornerPx, cornerPx)
                                        )
                                    }
                                    // Three flowing charging orb droplets rushing into the charge tip
                                    for (orbIdx in 0..2) {
                                        val p = (chargeWavePhase + orbIdx * 0.33f) % 1f
                                        val orbX = (fillW * p).coerceIn(4f, (fillW - 4f).coerceAtLeast(4f))
                                        val orbY = size.height * (0.35f + 0.3f * ((orbIdx + 1) % 2))
                                        drawCircle(
                                            color = Color.White.copy(alpha = (1f - p) * 0.85f),
                                            radius = 1.6.dp.toPx(),
                                            center = Offset(orbX, orbY)
                                        )
                                    }
                                }
                            }
                            // Tiny battery cap on the right edge (classic mobile charging capsule silhouette)
                            Box(
                                modifier = Modifier
                                    .padding(start = 2.dp)
                                    .width(3.dp)
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(topEnd = 2.dp, bottomEnd = 2.dp))
                                    .background(Color(0xFF00E676).copy(alpha = if (animatedProgressToUse > 0.96f) 1f else 0.4f))
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                // Retry and Dismiss controls for error state
                if (isError) {
                    if (upload?.canRetry == true) {
                        IconButton(
                            onClick = { GlobalUploadManager.retryLastUpload(context) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("upload_retry_button")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Refresh,
                                contentDescription = "Retry upload",
                                tint = Color(0xFF00E676),
                                modifier = Modifier.size(20.dp)
                            )
                        }
                    }
                    IconButton(
                        onClick = { GlobalUploadManager.dismissUpload() },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("upload_dismiss_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Dismiss",
                            tint = Color.Gray,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                }
            }
        }
    }
}
