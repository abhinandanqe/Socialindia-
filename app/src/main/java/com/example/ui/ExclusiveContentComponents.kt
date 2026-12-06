package com.example.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.model.PaymentProductType
import com.example.model.RepositoryManager
import com.example.payments.OnDevicePaymentTracker
import com.example.payments.SocialIndiaPayConfig
import com.example.repository.EntitlementRepository
import com.example.repository.ExclusiveContentRepository
import com.example.repository.ExclusivePurchaseRecord
import com.example.repository.ExclusiveUnlockResult
import com.example.repository.VaultMediaPayload
import com.example.repository.isExclusiveStatusPending
import com.example.repository.isExclusiveStatusUnlocked
import com.example.ui.components.RealUpiPaymentBottomSheet
import com.example.ui.components.SocialIndiaPayShieldHeader
import com.example.utils.UpiPaymentManager
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

val ExclusiveGoldStart = Color(0xFFFFD54F)
val ExclusiveGoldMid = Color(0xFFFFB300)
val ExclusiveGoldEnd = Color(0xFFFF8F00)

val ExclusiveGoldBrush = Brush.horizontalGradient(
    colors = listOf(ExclusiveGoldStart, ExclusiveGoldMid, ExclusiveGoldEnd)
)

fun formatCountdownRemaining(expiresAt: Long, nowMs: Long = System.currentTimeMillis()): String {
    if (expiresAt <= 0L) return "48h window"
    val diff = (expiresAt - nowMs).coerceAtLeast(0L)
    if (diff == 0L) return "Expiring — auto-refund queued"
    val hours = diff / (1000L * 60L * 60L)
    val mins = (diff / (1000L * 60L)) % 60L
    return "${hours}h ${mins}m left"
}

/**
 * Small gold "Exclusive" badge shown to creators on their own exclusive content
 * or as a compact unlocked indicator.
 */
@Composable
fun ExclusiveGoldBadge(
    label: String = "Exclusive",
    priceInr: Double? = null,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = Color(0xFF1A1405).copy(alpha = 0.86f),
        border = BorderStroke(1.dp, ExclusiveGoldMid.copy(alpha = 0.8f)),
        shadowElevation = 4.dp,
        modifier = modifier.testTag("exclusive_gold_badge")
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Icon(
                imageVector = Icons.Default.WorkspacePremium,
                contentDescription = "Exclusive Content",
                tint = ExclusiveGoldStart,
                modifier = Modifier.size(13.dp)
            )
            Text(
                text = if (priceInr != null && priceInr >= 10.0) "$label • ₹${priceInr.toInt()}" else label,
                color = ExclusiveGoldStart,
                fontSize = 10.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 1
            )
        }
    }
}

/**
 * Compact lock pill for Profile Grid / Reels Grid thumbnails.
 */
@Composable
fun ExclusiveGridLockBadge(
    priceInr: Double,
    isOwner: Boolean,
    isUnlocked: Boolean,
    modifier: Modifier = Modifier
) {
    val bgColor = when {
        isOwner -> Color(0xFF1E1603).copy(alpha = 0.88f)
        isUnlocked -> Color(0xFF062E20).copy(alpha = 0.88f)
        else -> Color(0xFF14111A).copy(alpha = 0.88f)
    }
    val tint = when {
        isOwner -> ExclusiveGoldStart
        isUnlocked -> Color(0xFF34D399)
        else -> ExclusiveGoldStart
    }
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = bgColor,
        border = BorderStroke(0.8.dp, tint.copy(alpha = 0.7f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Icon(
                imageVector = when {
                    isOwner -> Icons.Default.WorkspacePremium
                    isUnlocked -> Icons.Default.LockOpen
                    else -> Icons.Default.Lock
                },
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(11.dp)
            )
            Text(
                text = when {
                    isOwner -> "₹${priceInr.toInt()}"
                    isUnlocked -> "Unlocked"
                    else -> "₹${priceInr.toInt()}"
                },
                color = tint,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Shimmer skeleton loader used while vault media or unlocked library loads.
 */
@Composable
fun ExclusiveSkeletonBox(
    modifier: Modifier = Modifier,
    cornerRadius: Int = 14
) {
    val infiniteTransition = rememberInfiniteTransition(label = "exclusive_shimmer")
    val alpha by infiniteTransition.animateFloat(
        initialValue = 0.25f,
        targetValue = 0.65f,
        animationSpec = infiniteRepeatable(
            animation = tween(850, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shimmer_alpha"
    )
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(cornerRadius.dp))
            .background(Color(0xFF232330).copy(alpha = alpha))
    )
}

/**
 * Instagram-grade Locked Exclusive Overlay shown over ONLY the pre-generated blurred preview image.
 * Real media URL is NEVER loaded or passed here.
 * Features a floating, 3D-tilting, glowing/shining lock and "₹{price} में unlock करो".
 */
@Composable
fun ExclusiveLockedOverlay(
    blurredPreviewUrl: String,
    creatorUsername: String,
    creatorAvatarUrl: String,
    teaserCaption: String,
    priceInr: Double,
    contentTypeLabel: String = "Exclusive Content",
    compact: Boolean = false,
    purchaseStatus: String? = null,
    expiresAt: Long = 0L,
    onUnlockClick: () -> Unit,
    onReportClick: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    val haptic = LocalHapticFeedback.current
    val infiniteTransition = rememberInfiniteTransition(label = "exclusive_3d_lock")

    val floatOffsetDp by infiniteTransition.animateFloat(
        initialValue = -5f,
        targetValue = 5f,
        animationSpec = infiniteRepeatable(
            animation = tween(2200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lock_float"
    )
    val tiltY by infiniteTransition.animateFloat(
        initialValue = -16f,
        targetValue = 16f,
        animationSpec = infiniteRepeatable(
            animation = tween(2800, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lock_tilt_y"
    )
    val tiltX by infiniteTransition.animateFloat(
        initialValue = -6f,
        targetValue = 6f,
        animationSpec = infiniteRepeatable(
            animation = tween(3200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lock_tilt_x"
    )
    val shineProgress by infiniteTransition.animateFloat(
        initialValue = -0.6f,
        targetValue = 1.6f,
        animationSpec = infiniteRepeatable(
            animation = tween(2100, delayMillis = 500, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "lock_shine"
    )
    val glowPulse by infiniteTransition.animateFloat(
        initialValue = 0.55f,
        targetValue = 1.0f,
        animationSpec = infiniteRepeatable(
            animation = tween(1600, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "lock_glow"
    )

    val priceLabel = "₹${priceInr.toInt()}"
    val wasRejectedOrRefunded = purchaseStatus.equals("rejected", true) ||
        purchaseStatus.equals("refunded", true)

    val context = androidx.compose.ui.platform.LocalContext.current
    val resolvedPrimaryPreview = remember(blurredPreviewUrl, creatorAvatarUrl) {
        val raw = blurredPreviewUrl.trim()
        when {
            raw.isNotBlank() -> {
                com.example.utils.MediaResolver.resolveVideoPosterUrl(raw, raw)
                    .ifBlank { com.example.utils.MediaResolver.resolveImageUrl(raw) }
                    .ifBlank { raw }
            }
            creatorAvatarUrl.isNotBlank() -> {
                com.example.utils.MediaResolver.resolveImageUrl(creatorAvatarUrl).ifBlank { creatorAvatarUrl }
            }
            else -> ""
        }
    }
    val previewCandidates = remember(resolvedPrimaryPreview, blurredPreviewUrl, creatorAvatarUrl) {
        val list = mutableListOf<String>()
        if (resolvedPrimaryPreview.isNotBlank()) {
            list.addAll(com.example.utils.MediaResolver.getFallbackImageUrls(resolvedPrimaryPreview))
            if (!list.contains(resolvedPrimaryPreview)) list.add(resolvedPrimaryPreview)
        }
        if (blurredPreviewUrl.isNotBlank() && !list.contains(blurredPreviewUrl)) {
            list.add(blurredPreviewUrl)
        }
        if (creatorAvatarUrl.isNotBlank()) {
            val resolvedAvatar = com.example.utils.MediaResolver.resolveImageUrl(creatorAvatarUrl).ifBlank { creatorAvatarUrl }
            if (resolvedAvatar.isNotBlank() && !list.contains(resolvedAvatar)) {
                list.add(resolvedAvatar)
            }
        }
        list.filter { it.isNotBlank() }.distinct()
    }
    var candidateIdx by remember(blurredPreviewUrl, creatorAvatarUrl) { mutableIntStateOf(0) }
    val activePreviewUrl = previewCandidates.getOrElse(candidateIdx) { resolvedPrimaryPreview }

    Box(
        modifier = modifier
            .background(Color(0xFF1A1625))
            .clickable {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onUnlockClick()
            }
            .testTag("exclusive_locked_tap_area"),
        contentAlignment = Alignment.Center
    ) {
        // Warm ambient base gradient so even while loading the preview never appears pitch black
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.linearGradient(
                        colors = listOf(Color(0xFF35234B), Color(0xFF1F2840), Color(0xFF3D2914))
                    )
                )
        )

        if (activePreviewUrl.isNotBlank()) {
            val previewReq = remember(activePreviewUrl) {
                com.example.utils.ExoPlayerUtils.buildFastPosterRequest(
                    context = context,
                    url = activePreviewUrl,
                    widthPx = 720,
                    heightPx = 960,
                    onError = {
                        if (candidateIdx + 1 < previewCandidates.size) {
                            candidateIdx++
                        }
                    }
                )
            }
            AsyncImage(
                model = previewReq,
                contentDescription = "Locked exclusive preview",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .blur(20.dp)
            )
        }

        // Light translucent scrim preserving the real blurred photo/video preview clearly beneath
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            Color.Black.copy(alpha = 0.14f),
                            Color.Black.copy(alpha = 0.24f),
                            Color.Black.copy(alpha = 0.42f)
                        )
                    )
                )
        )

        // Subtle top-left content tag
        Surface(
            shape = RoundedCornerShape(16.dp),
            color = Color.Black.copy(alpha = 0.52f),
            border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.22f)),
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(12.dp)
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.AutoAwesome,
                    contentDescription = null,
                    tint = ExclusiveGoldStart,
                    modifier = Modifier.size(13.dp)
                )
                Text(
                    text = contentTypeLabel,
                    color = Color.White,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }

        if (onReportClick != null) {
            IconButton(
                onClick = onReportClick,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(48.dp)
                    .testTag("exclusive_report_button")
            ) {
                Icon(
                    imageVector = Icons.Default.Flag,
                    contentDescription = "Report Exclusive Content",
                    tint = Color.White.copy(alpha = 0.78f),
                    modifier = Modifier.size(18.dp)
                )
            }
        }

        // Centered floating 3D glowing lock + "₹{price} में unlock करो"
        Column(
            modifier = Modifier
                .padding(horizontal = if (compact) 16.dp else 28.dp)
                .widthIn(max = 310.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // 3D Perspective Floating Lock with radial glow + diagonal shine
            Box(
                modifier = Modifier
                    .size(if (compact) 84.dp else 104.dp)
                    .offset(y = floatOffsetDp.dp)
                    .graphicsLayer {
                        rotationY = tiltY
                        rotationX = tiltX
                        cameraDistance = 12f * density
                    },
                contentAlignment = Alignment.Center
            ) {
                // Soft golden outer glow halo
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.radialGradient(
                                colors = listOf(
                                    ExclusiveGoldStart.copy(alpha = 0.42f * glowPulse),
                                    Color(0xFF0095F6).copy(alpha = 0.18f * glowPulse),
                                    Color.Transparent
                                )
                            ),
                            CircleShape
                        )
                )

                val lockBodySize = if (compact) 62.dp else 76.dp
                Box(
                    modifier = Modifier
                        .size(lockBodySize)
                        .clip(CircleShape)
                        .background(
                            Brush.linearGradient(
                                colors = listOf(
                                    Color(0xFF2B2210).copy(alpha = 0.94f),
                                    Color(0xFF14131D).copy(alpha = 0.96f),
                                    Color(0xFF2F230C).copy(alpha = 0.94f)
                                )
                            )
                        )
                        .border(
                            width = 2.dp,
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    ExclusiveGoldStart,
                                    Color.White.copy(alpha = 0.9f),
                                    ExclusiveGoldEnd
                                )
                            ),
                            shape = CircleShape
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Default.Lock,
                        contentDescription = "Locked Paid Content",
                        tint = ExclusiveGoldStart,
                        modifier = Modifier.size(if (compact) 30.dp else 36.dp)
                    )

                    // Diagonal shine sweep across lock sphere
                    androidx.compose.foundation.Canvas(modifier = Modifier.fillMaxSize()) {
                        val w = size.width
                        val h = size.height
                        val offset = shineProgress * (w + h)
                        drawRect(
                            brush = Brush.linearGradient(
                                colors = listOf(
                                    Color.Transparent,
                                    Color.White.copy(alpha = 0.48f),
                                    Color.Transparent
                                ),
                                start = androidx.compose.ui.geometry.Offset(offset - w * 0.45f, 0f),
                                end = androidx.compose.ui.geometry.Offset(offset, h)
                            )
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(if (compact) 10.dp else 14.dp))

            // Primary Hindi Unlock Pill
            val liveCoinsPerInrOverlay by com.example.repository.MonetizationRepository.liveCoinsPerInrFlow.collectAsStateWithLifecycle()
            val requiredCoinsForOverlay = remember(priceInr, liveCoinsPerInrOverlay) {
                ExclusiveContentRepository.calculateRequiredCoinsForInr(priceInr)
            }
            val isPendingAdminReview = isExclusiveStatusPending(purchaseStatus)

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xFF101118).copy(alpha = 0.88f),
                border = BorderStroke(
                    1.2.dp,
                    Brush.horizontalGradient(listOf(ExclusiveGoldStart, Color(0xFF0095F6)))
                ),
                shadowElevation = 10.dp,
                modifier = Modifier
                    .clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                        onUnlockClick()
                    }
                    .testTag("unlock_exclusive_cta")
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.LockOpen,
                        contentDescription = null,
                        tint = ExclusiveGoldStart,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = "$priceLabel में unlock करो",
                        color = Color.White,
                        fontSize = if (compact) 13.5.sp else 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                    com.example.ui.components.SocialIndia3DCoin(size = if (compact) 16.dp else 19.dp)
                }
            }

            if (!compact) {
                Spacer(modifier = Modifier.height(6.dp))
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF1E190A).copy(alpha = 0.82f),
                    border = BorderStroke(0.9.dp, Color(0xFFFFD700).copy(alpha = 0.45f)),
                    modifier = Modifier.clickable {
                        haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        onUnlockClick()
                    }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        com.example.ui.components.SocialIndia3DCoin(size = 15.dp)
                        Text(
                            text = "या $requiredCoinsForOverlay SocialIndia 3D Coins से HD Unlock",
                            color = Color(0xFFFFD700),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }

            if (isPendingAdminReview) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF3B2806).copy(alpha = 0.92f),
                    border = BorderStroke(1.dp, Color(0xFFFBBF24)),
                    modifier = Modifier.clickable { onUnlockClick() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.HourglassTop,
                            contentDescription = null,
                            tint = Color(0xFFFBBF24),
                            modifier = Modifier.size(15.dp)
                        )
                        Text(
                            text = "Payment Pending Admin Approval • Approve होते ही HD Video खुलेगा",
                            color = Color(0xFFFDE68A),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            if (wasRejectedOrRefunded) {
                Spacer(modifier = Modifier.height(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = Color(0xFF3F1118).copy(alpha = 0.94f),
                    border = BorderStroke(1.2.dp, Color(0xFFFF5252)),
                    modifier = Modifier
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            onUnlockClick()
                        }
                        .testTag("rejected_tap_to_pay_coins_cta")
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(7.dp)
                    ) {
                        com.example.ui.components.SocialIndia3DCoin(size = 18.dp)
                        Text(
                            text = "Payment Rejected • Tap to Pay with SocialIndia Coins",
                            color = Color(0xFFFFCDD2),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center
            ) {
                if (creatorAvatarUrl.isNotBlank()) {
                    AsyncImage(
                        model = creatorAvatarUrl,
                        contentDescription = creatorUsername,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .size(18.dp)
                            .clip(CircleShape)
                            .border(1.dp, Color.White.copy(alpha = 0.7f), CircleShape)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = "@${creatorUsername.ifBlank { "creator" }}",
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            if (teaserCaption.isNotBlank() && !compact) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = teaserCaption,
                    color = Color.White.copy(alpha = 0.76f),
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

/**
 * Brief lock-opening burst overlay played smoothly right as a paid post/reel/story unlocks in High Quality.
 */
@Composable
fun ExclusiveUnlockRevealEffect(
    visible: Boolean,
    modifier: Modifier = Modifier
) {
    val scale by animateFloatAsState(
        targetValue = if (visible) 1.12f else 0.75f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "unlock_reveal_scale"
    )
    AnimatedVisibility(
        visible = visible,
        enter = androidx.compose.animation.fadeIn(tween(150)),
        exit = androidx.compose.animation.fadeOut(tween(520)),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.35f)),
            contentAlignment = Alignment.Center
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Surface(
                    shape = CircleShape,
                    color = Color(0xFF064E3B).copy(alpha = 0.94f),
                    border = BorderStroke(2.5.dp, Color(0xFF34D399)),
                    modifier = Modifier
                        .size((84 * scale).dp)
                        .testTag("exclusive_unlocked_burst")
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        com.example.ui.components.SocialIndia3DCoin(size = 42.dp)
                    }
                }
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color(0xFF064E3B).copy(alpha = 0.95f),
                    border = BorderStroke(1.dp, Color(0xFF34D399))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.HighQuality,
                            contentDescription = null,
                            tint = Color(0xFF34D399),
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "HIGH QUALITY VIDEO UNLOCKED!",
                            color = Color.White,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }
        }
    }
}

/**
 * Instagram-style Bottom Sheet for unlocking Paid Posts, Reels, or Stories.
 * Shows: Blurred thumbnail preview, creator name, exact amount ₹{price}, In-House payment methods
 * (In-House UPI AI Verification, SocialIndia 3D Coins, and Cash Wallet), and live Unlock History
 * with Pending / Approved / Rejected badges.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ExclusiveUnlockBottomSheet(
    contentId: String,
    contentType: String,
    creatorId: String,
    creatorUsername: String,
    creatorAvatarUrl: String,
    title: String,
    teaserCaption: String,
    blurredThumbnailUrl: String,
    priceInr: Double,
    onDismiss: () -> Unit,
    onUnlocked: (VaultMediaPayload?) -> Unit,
    onPendingApproval: (ExclusivePurchaseRecord) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val haptic = LocalHapticFeedback.current
    val buyerId = RepositoryManager.getCurrentUserId()

    val purchaseStatusMap by EntitlementRepository.purchaseStatusMapFlow.collectAsStateWithLifecycle()
    val livePurchaseRecord = purchaseStatusMap[contentId]
    val activeRecord = livePurchaseRecord

    val userHistory by remember(buyerId) {
        ExclusiveContentRepository.observeUserExclusiveHistory(buyerId)
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val liveCoinsPerInr by com.example.repository.MonetizationRepository.liveCoinsPerInrFlow.collectAsStateWithLifecycle()
    val liveCoinValueInr by com.example.repository.MonetizationRepository.liveCoinValueInrFlow.collectAsStateWithLifecycle()

    val requiredCoins = remember(priceInr, liveCoinsPerInr) {
        ExclusiveContentRepository.calculateRequiredCoinsForInr(priceInr)
    }

    var walletBalance by remember { mutableStateOf<Double?>(null) }
    var coinsBalance by remember { mutableStateOf<Long?>(null) }
    var selectedMethod by remember { mutableStateOf("UPI") } // "UPI", "COINS", "WALLET"
    var isProcessingPayment by remember { mutableStateOf(false) }
    var showUpiGateway by remember { mutableStateOf(false) }
    var showHistory by remember { mutableStateOf(true) }
    var errorMessage by remember { mutableStateOf<String?>(null) }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    val isCurrentContentRejected = activeRecord?.status.equals("rejected", ignoreCase = true) ||
        activeRecord?.status.equals("refunded", ignoreCase = true)
    val isCurrentContentPending = isExclusiveStatusPending(activeRecord?.status)

    LaunchedEffect(Unit) {
        OnDevicePaymentTracker.init(context)
    }

    LaunchedEffect(buyerId, isCurrentContentRejected) {
        try {
            com.example.repository.MonetizationRepository.getMonetizationSettings()
        } catch (_: Exception) {}
        val bal = ExclusiveContentRepository.getUserWalletBalance(buyerId)
        val cBal = ExclusiveContentRepository.getUserCoinsBalance(buyerId)
        walletBalance = bal
        coinsBalance = cBal
        if (isCurrentContentRejected) {
            selectedMethod = "COINS"
        } else if (bal >= priceInr) {
            selectedMethod = "WALLET"
        } else if (cBal >= requiredCoins || (cBal > 0L && (bal + cBal * liveCoinValueInr) >= priceInr)) {
            selectedMethod = "COINS"
        }
    }

    LaunchedEffect(activeRecord?.status) {
        if (isExclusiveStatusUnlocked(activeRecord?.status)) {
            val media = ExclusiveContentRepository.resolveUnlockedMedia(contentId, forceRefresh = true)
            onUnlocked(media)
        }
    }

    val isAlreadyUnlocked = isExclusiveStatusUnlocked(activeRecord?.status)
    val typeLabel = when (contentType.uppercase()) {
        "REEL", "VIDEO" -> "Paid Reel"
        "STORY" -> "Paid Story"
        else -> "Paid Post"
    }
    val instagramBlue = Color(0xFF0095F6)
    val formattedPrice = priceInr.toInt()

    // Social India Pay In-House UPI + AI Payment Verification Flow
    if (showUpiGateway && !isAlreadyUnlocked) {
        RealUpiPaymentBottomSheet(
            productType = PaymentProductType.INDIVIDUAL_POST_UNLOCK,
            amountRupees = priceInr,
            title = "Unlock $typeLabel",
            subtitle = "@$creatorUsername • Social India Pay",
            creatorId = creatorId,
            contentId = contentId,
            onDismiss = { showUpiGateway = false },
            onPaymentVerified = { order ->
                showUpiGateway = false
                isProcessingPayment = true
                scope.launch {
                    val res = ExclusiveContentRepository.recordVerifiedGatewayUnlock(
                        buyerId = buyerId,
                        creatorId = creatorId,
                        contentId = contentId,
                        contentType = contentType,
                        title = title,
                        teaserCaption = teaserCaption,
                        blurredThumbnailUrl = blurredThumbnailUrl,
                        creatorUsername = creatorUsername,
                        creatorAvatar = creatorAvatarUrl,
                        priceInr = priceInr,
                        transactionRef = order.providerTxnId.ifBlank { order.orderId },
                        paymentMethod = SocialIndiaPayConfig.PROVIDER_SOCIAL_INDIA_PAY
                    )
                    OnDevicePaymentTracker.recordVerified(
                        context = context,
                        orderId = order.orderId,
                        utrNumber = order.utrNumber,
                        appUsed = SocialIndiaPayConfig.GATEWAY_DISPLAY_NAME,
                        title = "Unlock $typeLabel",
                        amount = priceInr,
                        payeeUpi = UpiPaymentManager.getAdminUpiId()
                    )
                    isProcessingPayment = false
                    when (res) {
                        is ExclusiveUnlockResult.Success -> {
                            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                            EntitlementRepository.emitManualUnlockPopupEvent(
                                contentId = contentId,
                                creatorId = creatorId,
                                title = title.ifBlank { "High Quality $typeLabel" },
                                amountInr = priceInr
                            )
                            Toast.makeText(context, "High Quality Video Unlocked!", Toast.LENGTH_SHORT).show()
                            onUnlocked(res.unlockedMedia)
                        }
                        is ExclusiveUnlockResult.PendingApproval -> {
                            showHistory = true
                            statusNotice = "Payment submitted! Showing as PENDING in History until Admin approves."
                            onPendingApproval(res.record)
                        }
                        is ExclusiveUnlockResult.Failure -> {
                            errorMessage = res.message
                        }
                        is ExclusiveUnlockResult.InsufficientWallet -> Unit
                    }
                }
            },
            onUtrSubmitted = { order, submittedUtr ->
                showUpiGateway = false
                showHistory = true
                statusNotice = "⏳ Payment (UTR: ${submittedUtr.ifBlank { order.orderId }}) is now PENDING in History. High-Quality video will unlock automatically with a notification as soon as Admin approves!"
                Toast.makeText(
                    context,
                    "Payment saved as PENDING in History! Unlocks in High Quality on Admin approval.",
                    Toast.LENGTH_LONG
                ).show()
            }
        )
    }

    ModalBottomSheet(
        onDismissRequest = { if (!isProcessingPayment) onDismiss() },
        containerColor = Color(0xFF121216),
        contentColor = Color.White,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 20.dp)
                .padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier.fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                SocialIndiaPayShieldHeader()
            }

            // Instagram-style Preview Card: Blurred Thumbnail + Creator + Price + 3D Coin Badge
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color(0xFF1B1B22))
                    .border(1.dp, Color.White.copy(alpha = 0.08f), RoundedCornerShape(16.dp))
                    .padding(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // Blurred Thumbnail Preview (NEVER original media)
                Box(
                    modifier = Modifier
                        .size(72.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Color(0xFF262630)),
                    contentAlignment = Alignment.Center
                ) {
                    if (blurredThumbnailUrl.isNotBlank()) {
                        AsyncImage(
                            model = blurredThumbnailUrl,
                            contentDescription = "Blurred Preview Thumbnail",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .blur(10.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color.Black.copy(alpha = 0.35f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Lock,
                            contentDescription = null,
                            tint = ExclusiveGoldStart,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (creatorAvatarUrl.isNotBlank()) {
                            AsyncImage(
                                model = creatorAvatarUrl,
                                contentDescription = creatorUsername,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .size(20.dp)
                                    .clip(CircleShape)
                            )
                        }
                        Text(
                            text = "@${creatorUsername.ifBlank { "creator" }}",
                            color = Color.White,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(modifier = Modifier.height(3.dp))
                    Text(
                        text = "$typeLabel • Full High Quality (1080p/4K)",
                        color = instagramBlue,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    if (teaserCaption.isNotBlank()) {
                        Text(
                            text = teaserCaption,
                            color = Color.White.copy(alpha = 0.68f),
                            fontSize = 12.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                Spacer(modifier = Modifier.width(8.dp))

                Column(horizontalAlignment = Alignment.End) {
                    Text(
                        text = "₹$formattedPrice",
                        color = Color.White,
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Black
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        com.example.ui.components.SocialIndia3DCoin(size = 13.dp)
                        Text(
                            text = "$requiredCoins Coins",
                            color = Color(0xFFFFD700),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
            }

            // Live Status Notice for Pending or Rejected Payment
            if (isCurrentContentPending || statusNotice != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF3B2806).copy(alpha = 0.85f),
                    border = BorderStroke(1.dp, Color(0xFFFBBF24)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.HourglassTop, contentDescription = null, tint = Color(0xFFFBBF24), modifier = Modifier.size(20.dp))
                        Text(
                            text = statusNotice ?: "⏳ Your UPI payment is PENDING Admin Approval. As soon as Admin approves, you will get a notification and High-Quality video will unlock automatically!",
                            color = Color(0xFFFDE68A),
                            fontSize = 11.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }

            if (isCurrentContentRejected) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFF3F1118).copy(alpha = 0.9f),
                    border = BorderStroke(1.2.dp, Color(0xFFFF5252)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { selectedMethod = "COINS" }
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        com.example.ui.components.SocialIndia3DCoin(size = 26.dp)
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Previous Payment Rejected • Tap to Pay with SocialIndia Coins!",
                                color = Color(0xFFFF8A80),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.5.sp
                            )
                            Text(
                                text = activeRecord?.refundReason?.takeIf { it.isNotBlank() }
                                    ?: "Unlock instantly in High Quality using $requiredCoins SocialIndia 3D Coins or retry UPI.",
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }

            // Payment Method Selector Pills (Social India Pay, SocialIndia 3D Coins, & Cash Wallet)
            val balance = walletBalance
            val cBalance = coinsBalance ?: 0L
            Text(
                text = "Select Payment Method (Social India Pay • 3D Coins • Wallet)",
                color = Color.White.copy(alpha = 0.72f),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                // 1. Social India Pay (UPI)
                val upiSelected = selectedMethod == "UPI"
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (upiSelected) instagramBlue.copy(alpha = 0.16f) else Color(0xFF1B1B22),
                    border = BorderStroke(1.dp, if (upiSelected) instagramBlue else Color.White.copy(alpha = 0.1f)),
                    modifier = Modifier
                        .weight(1f)
                        .height(52.dp)
                        .clickable(enabled = !isProcessingPayment) {
                            selectedMethod = "UPI"
                            errorMessage = null
                        }
                        .testTag("payment_method_upi")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.QrCodeScanner,
                            contentDescription = null,
                            tint = if (upiSelected) instagramBlue else Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(15.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = "SI Pay UPI",
                            color = if (upiSelected) Color.White else Color.White.copy(alpha = 0.75f),
                            fontSize = 11.sp,
                            fontWeight = if (upiSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }

                // 2. SocialIndia 3D Coins
                val coinsSelected = selectedMethod == "COINS"
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (coinsSelected) Color(0xFFFFB300).copy(alpha = 0.18f) else Color(0xFF1B1B22),
                    border = BorderStroke(1.2.dp, if (coinsSelected) Color(0xFFFFD700) else Color.White.copy(alpha = 0.1f)),
                    modifier = Modifier
                        .weight(1.15f)
                        .height(52.dp)
                        .clickable(enabled = !isProcessingPayment) {
                            selectedMethod = "COINS"
                            errorMessage = null
                        }
                        .testTag("payment_method_coins")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        com.example.ui.components.SocialIndia3DCoin(size = 18.dp)
                        Spacer(modifier = Modifier.width(5.dp))
                        Column(horizontalAlignment = Alignment.Start) {
                            Text(
                                text = "SI 3D Coins",
                                color = if (coinsSelected) Color(0xFFFFD700) else Color.White,
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold,
                                maxLines = 1
                            )
                            Text(
                                text = "Bal: $cBalance",
                                color = Color.White.copy(alpha = 0.65f),
                                fontSize = 9.5.sp,
                                maxLines = 1
                            )
                        }
                    }
                }

                // 3. Cash Wallet (INR)
                val walletSelected = selectedMethod == "WALLET"
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (walletSelected) instagramBlue.copy(alpha = 0.16f) else Color(0xFF1B1B22),
                    border = BorderStroke(1.dp, if (walletSelected) instagramBlue else Color.White.copy(alpha = 0.1f)),
                    modifier = Modifier
                        .weight(0.95f)
                        .height(52.dp)
                        .clickable(enabled = !isProcessingPayment) {
                            selectedMethod = "WALLET"
                            errorMessage = null
                        }
                        .testTag("payment_method_wallet")
                ) {
                    Row(
                        modifier = Modifier.fillMaxSize().padding(horizontal = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.AccountBalanceWallet,
                            contentDescription = null,
                            tint = if (walletSelected) instagramBlue else Color.White.copy(alpha = 0.7f),
                            modifier = Modifier.size(14.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text(
                            text = if (balance != null) "₹${balance.toInt()}" else "Wallet",
                            color = if (walletSelected) Color.White else Color.White.copy(alpha = 0.75f),
                            fontSize = 11.sp,
                            fontWeight = if (walletSelected) FontWeight.Bold else FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            val activeErrorMessage = errorMessage
            if (activeErrorMessage != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = Color(0xFFFF4B4B).copy(alpha = 0.14f),
                    border = BorderStroke(1.dp, Color(0xFFFF4B4B).copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(Icons.Default.ErrorOutline, contentDescription = null, tint = Color(0xFFFF6B6B), modifier = Modifier.size(18.dp))
                        Text(activeErrorMessage, color = Color(0xFFFF9E9E), fontSize = 12.sp, modifier = Modifier.weight(1f))
                    }
                }
            }

            val currentWalletInr = (balance ?: 0.0).coerceAtLeast(0.0)
            val coinsInrEquivalent = cBalance * liveCoinValueInr
            val canUnlockCombined = (currentWalletInr + coinsInrEquivalent + 0.01) >= priceInr

            // Primary Action Button ("Pay ₹{price}" from Wallet / Coins / Combined 1-Tap / UPI)
            Button(
                onClick = {
                    errorMessage = null
                    when (selectedMethod) {
                        "COINS" -> {
                            isProcessingPayment = true
                            scope.launch {
                                val localOrderId = "ORD_COINS_${contentId.take(8)}_${System.currentTimeMillis()}"
                                OnDevicePaymentTracker.recordInitiated(
                                    context = context,
                                    orderId = localOrderId,
                                    title = "Unlock $typeLabel",
                                    amount = priceInr,
                                    payeeUpi = "SI_3D_COINS",
                                    appUsed = "SI 3D Coins"
                                )
                                when (
                                    val res = ExclusiveContentRepository.unlockWithSocialIndiaCoins(
                                        buyerId = buyerId,
                                        creatorId = creatorId,
                                        contentId = contentId,
                                        contentType = contentType,
                                        title = title,
                                        teaserCaption = teaserCaption,
                                        blurredThumbnailUrl = blurredThumbnailUrl,
                                        creatorUsername = creatorUsername,
                                        creatorAvatar = creatorAvatarUrl,
                                        priceInr = priceInr
                                    )
                                ) {
                                    is ExclusiveUnlockResult.Success -> {
                                        OnDevicePaymentTracker.recordVerified(
                                            context = context,
                                            orderId = localOrderId,
                                            utrNumber = res.purchaseId,
                                            appUsed = "SI 3D Coins",
                                            title = "Unlock $typeLabel",
                                            amount = priceInr,
                                            payeeUpi = "SI_3D_COINS"
                                        )
                                        isProcessingPayment = false
                                        walletBalance = ExclusiveContentRepository.getUserWalletBalance(buyerId)
                                        coinsBalance = ExclusiveContentRepository.getUserCoinsBalance(buyerId)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        Toast.makeText(context, "🎬 High Quality Video Unlocked!", Toast.LENGTH_LONG).show()
                                        onUnlocked(res.unlockedMedia)
                                    }
                                    is ExclusiveUnlockResult.Failure -> {
                                        OnDevicePaymentTracker.recordFailed(context = context, orderId = localOrderId, appUsed = "SI 3D Coins")
                                        isProcessingPayment = false
                                        errorMessage = res.message
                                    }
                                    is ExclusiveUnlockResult.InsufficientWallet -> {
                                        OnDevicePaymentTracker.recordFailed(context = context, orderId = localOrderId, appUsed = "SI 3D Coins")
                                        isProcessingPayment = false
                                        errorMessage = "Insufficient coins/wallet balance."
                                    }
                                    is ExclusiveUnlockResult.PendingApproval -> {
                                        isProcessingPayment = false
                                        onPendingApproval(res.record)
                                    }
                                }
                            }
                        }
                        "WALLET" -> {
                            if (!canUnlockCombined && currentWalletInr < priceInr) {
                                errorMessage = "Wallet balance ₹${currentWalletInr.toInt()} + $cBalance Coins is below ₹$formattedPrice. Top up Wallet or use Social India Pay."
                                return@Button
                            }
                            isProcessingPayment = true
                            scope.launch {
                                val localOrderId = "ORD_WALLET_${contentId.take(8)}_${System.currentTimeMillis()}"
                                OnDevicePaymentTracker.recordInitiated(
                                    context = context,
                                    orderId = localOrderId,
                                    title = "Unlock $typeLabel",
                                    amount = priceInr,
                                    payeeUpi = "SI_WALLET",
                                    appUsed = "Social India Wallet"
                                )
                                when (
                                    val res = ExclusiveContentRepository.unlockWithWallet(
                                        buyerId = buyerId,
                                        creatorId = creatorId,
                                        contentId = contentId,
                                        contentType = contentType,
                                        title = title,
                                        teaserCaption = teaserCaption,
                                        blurredThumbnailUrl = blurredThumbnailUrl,
                                        creatorUsername = creatorUsername,
                                        creatorAvatar = creatorAvatarUrl,
                                        priceInr = priceInr
                                    )
                                ) {
                                    is ExclusiveUnlockResult.Success -> {
                                        OnDevicePaymentTracker.recordVerified(
                                            context = context,
                                            orderId = localOrderId,
                                            utrNumber = res.purchaseId,
                                            appUsed = "Social India Wallet",
                                            title = "Unlock $typeLabel",
                                            amount = priceInr,
                                            payeeUpi = "SI_WALLET"
                                        )
                                        isProcessingPayment = false
                                        walletBalance = ExclusiveContentRepository.getUserWalletBalance(buyerId)
                                        coinsBalance = ExclusiveContentRepository.getUserCoinsBalance(buyerId)
                                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                                        Toast.makeText(context, "🎬 High Quality Video Unlocked!", Toast.LENGTH_SHORT).show()
                                        onUnlocked(res.unlockedMedia)
                                    }
                                    is ExclusiveUnlockResult.InsufficientWallet -> {
                                        OnDevicePaymentTracker.recordFailed(context = context, orderId = localOrderId, appUsed = "Social India Wallet")
                                        isProcessingPayment = false
                                        walletBalance = res.currentBalance
                                        errorMessage = "Wallet balance ₹${res.currentBalance.toInt()} is low. Top up Wallet or use Social India Pay."
                                    }
                                    is ExclusiveUnlockResult.Failure -> {
                                        OnDevicePaymentTracker.recordFailed(context = context, orderId = localOrderId, appUsed = "Social India Wallet")
                                        isProcessingPayment = false
                                        errorMessage = res.message
                                    }
                                    is ExclusiveUnlockResult.PendingApproval -> {
                                        isProcessingPayment = false
                                        onPendingApproval(res.record)
                                    }
                                }
                            }
                        }
                        else -> {
                            showUpiGateway = true
                        }
                    }
                },
                enabled = !isProcessingPayment,
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (selectedMethod == "COINS") Color(0xFFFFB300) else instagramBlue,
                    contentColor = if (selectedMethod == "COINS") Color.Black else Color.White
                ),
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("exclusive_instagram_pay_button")
            ) {
                if (isProcessingPayment) {
                    CircularProgressIndicator(
                        color = if (selectedMethod == "COINS") Color.Black else Color.White,
                        strokeWidth = 2.5.dp,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text("Unlocking High Quality Video...", fontWeight = FontWeight.Bold, fontSize = 15.sp)
                } else if (selectedMethod == "COINS") {
                    com.example.ui.components.SocialIndia3DCoin(size = 22.dp)
                    Spacer(modifier = Modifier.width(8.dp))
                    val btnLabel = if (cBalance >= requiredCoins) {
                        "Pay $requiredCoins SocialIndia Coins • Instant HD Unlock"
                    } else if (cBalance > 0L && canUnlockCombined) {
                        val remInr = (priceInr - coinsInrEquivalent).coerceAtLeast(0.0)
                        "Pay $cBalance Coins + ₹${String.format(Locale.US, "%.0f", remInr)} Wallet (1-Tap HD)"
                    } else {
                        "Pay $requiredCoins SocialIndia Coins • Instant HD Unlock"
                    }
                    Text(
                        text = btnLabel,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.5.sp
                    )
                } else if (selectedMethod == "WALLET") {
                    val walletBtnLabel = if (currentWalletInr + 0.01 >= priceInr) {
                        "Pay ₹$formattedPrice from Wallet • Instant HD Unlock"
                    } else if (canUnlockCombined && cBalance > 0L) {
                        val remCoins = kotlin.math.ceil((priceInr - currentWalletInr).coerceAtLeast(0.0) * liveCoinsPerInr).toLong().coerceAtLeast(1L)
                        "Pay ₹${currentWalletInr.toInt()} Wallet + $remCoins Coins (1-Tap HD)"
                    } else {
                        "Pay ₹$formattedPrice from Wallet"
                    }
                    Text(
                        text = walletBtnLabel,
                        fontWeight = FontWeight.Bold,
                        fontSize = 14.5.sp
                    )
                } else {
                    Text(
                        text = "Pay ₹$formattedPrice",
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp
                    )
                }
            }

            Text(
                text = "Social India Pay • Instant HD 1080p/4K Unlock • On-Device & Server Verified",
                color = Color.White.copy(alpha = 0.55f),
                fontSize = 11.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )

            // Expandable Transaction History (Buyer & Creator) — shows PENDING / APPROVED / REJECTED live
            if (userHistory.isNotEmpty()) {
                TextButton(
                    onClick = { showHistory = !showHistory },
                    modifier = Modifier.align(Alignment.CenterHorizontally)
                ) {
                    Icon(
                        imageVector = if (showHistory) Icons.Default.ExpandLess else Icons.Default.History,
                        contentDescription = null,
                        tint = instagramBlue,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (showHistory) "Hide Payment & Unlock History (${userHistory.size})" else "Payment & Unlock History (${userHistory.size})",
                        color = instagramBlue,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                AnimatedVisibility(visible = showHistory) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }
                        userHistory.take(10).forEach { tx ->
                            val isCreatorRow = tx.creatorId == buyerId && tx.buyerId != buyerId
                            val isUnlockedRow = isExclusiveStatusUnlocked(tx.status)
                            val isPendingRow = isExclusiveStatusPending(tx.status)
                            val isRejectedRow = tx.status.equals("rejected", ignoreCase = true) ||
                                tx.status.equals("refunded", ignoreCase = true)

                            val (statusLabel, statusColor) = when {
                                isUnlockedRow -> "APPROVED • HD UNLOCKED" to Color(0xFF34D399)
                                isPendingRow -> "PENDING ADMIN APPROVAL" to Color(0xFFFBBF24)
                                isRejectedRow -> "REJECTED • TAP TO PAY COINS" to Color(0xFFFF5252)
                                else -> tx.status.uppercase(Locale.US) to Color(0xFF38BDF8)
                            }

                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = Color(0xFF1A1A22),
                                border = BorderStroke(
                                    0.8.dp,
                                    statusColor.copy(alpha = if (isPendingRow || isRejectedRow) 0.5f else 0.2f)
                                ),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = isRejectedRow) {
                                        if (isRejectedRow) {
                                            selectedMethod = "COINS"
                                        }
                                    }
                            ) {
                                Row(
                                    modifier = Modifier.padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = if (isCreatorRow) "Unlock by @${tx.buyerUsername.ifBlank { "fan" }}" else "Payment @${tx.creatorUsername.ifBlank { "creator" }}",
                                            color = Color.White,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.Bold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = "${tx.contentType} • ${fmt.format(Date(tx.timestamp))}${if (tx.transactionRef.isNotBlank()) " • Ref: ${tx.transactionRef.take(12)}" else ""}",
                                            color = Color.White.copy(alpha = 0.6f),
                                            fontSize = 10.sp
                                        )
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                                        ) {
                                            if (tx.paymentMethod.contains("COINS", ignoreCase = true)) {
                                                com.example.ui.components.SocialIndia3DCoin(size = 13.dp)
                                                Text(
                                                    text = "${(tx.amount * 10).toLong()} Coins",
                                                    color = Color(0xFFFFD700),
                                                    fontWeight = FontWeight.ExtraBold,
                                                    fontSize = 12.sp
                                                )
                                            } else {
                                                Text(
                                                    text = "₹${tx.amount.toInt()}",
                                                    color = Color.White,
                                                    fontWeight = FontWeight.Bold,
                                                    fontSize = 12.sp
                                                )
                                            }
                                        }
                                        Text(
                                            text = statusLabel,
                                            color = statusColor,
                                            fontSize = 9.5.sp,
                                            fontWeight = FontWeight.ExtraBold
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

/**
 * Global Real-Time Host that listens for Admin Approval / Rejection of pending video payments
 * (`EntitlementRepository.realtimeStatusEventFlow`).
 * When Admin approves a payment:
 * 1. Triggers an Android System Notification ("🎬 High Quality Video Unlocked!")
 * 2. Displays a celebratory High-Quality Video Unlocked Pop-Up Dialog with a spinning 3D SocialIndia Coin.
 * When Admin rejects a payment:
 * 1. Triggers a notification & Pop-Up offering 1-tap retry or unlock with SocialIndia 3D Coins.
 */
@Composable
fun ExclusiveRealtimeUnlockNotificationHost() {
    val context = LocalContext.current
    val activeEvent by EntitlementRepository.realtimeStatusEventFlow.collectAsStateWithLifecycle()
    val event = activeEvent ?: return

    LaunchedEffect(event.eventId) {
        try {
            com.example.utils.SoundManager.playClickSound()
            postLocalVideoUnlockNotification(
                context = context,
                title = if (event.status == "APPROVED") "🎬 High Quality Video Unlocked!" else "❌ Payment Rejected • Use SocialIndia Coins",
                body = event.reason
            )
        } catch (_: Exception) {}
    }

    val isApproved = event.status == "APPROVED"

    AlertDialog(
        onDismissRequest = { EntitlementRepository.consumeRealtimeStatusEvent(event.eventId) },
        containerColor = Color(0xFF141824),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                com.example.ui.components.SocialIndia3DCoin(size = 38.dp)
                Column {
                    Text(
                        text = if (isApproved) "High Quality Video Unlocked! 🎬" else "Payment Rejected",
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 16.5.sp,
                        color = if (isApproved) Color(0xFF00E676) else Color(0xFFFF5252)
                    )
                    Text(
                        text = if (isApproved) "FULL 1080p / 4K HD PLAYBACK ACTIVE" else "TAP VIDEO TO PAY WITH SOCIALINDIA 3D COINS",
                        fontSize = 10.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = if (isApproved) Color(0xFFFFD700) else Color(0xFFFFCDD2)
                    )
                }
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(10.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isApproved) Color(0xFF064E3B).copy(alpha = 0.55f) else Color(0xFF3F1118).copy(alpha = 0.7f),
                    border = BorderStroke(
                        1.dp,
                        if (isApproved) Color(0xFF34D399) else Color(0xFFFF5252)
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = if (isApproved) {
                                "₹${event.amountInr.toInt()} Payment Approved! Your exclusive video is now unlocked in original High Quality."
                            } else {
                                "Your ₹${event.amountInr.toInt()} payment was rejected (${event.reason}). You can tap the video to unlock instantly with SocialIndia 3D Coins!"
                            },
                            color = Color.White,
                            fontSize = 12.5.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = { EntitlementRepository.consumeRealtimeStatusEvent(event.eventId) },
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isApproved) Color(0xFF00E676) else Color(0xFFFFB300)
                ),
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                if (!isApproved) {
                    com.example.ui.components.SocialIndia3DCoin(size = 18.dp)
                    Spacer(modifier = Modifier.width(6.dp))
                }
                Text(
                    text = if (isApproved) "Watch High Quality Video Now ✨" else "Got It • Pay with SocialIndia Coins",
                    color = Color.Black,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        }
    )
}

private fun postLocalVideoUnlockNotification(
    context: android.content.Context,
    title: String,
    body: String
) {
    try {
        val channelId = "socialindia_hq_video_unlock_channel"
        val nm = context.getSystemService(android.content.Context.NOTIFICATION_SERVICE) as? android.app.NotificationManager
            ?: return
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
            val channel = android.app.NotificationChannel(
                channelId,
                "High Quality Video Unlocks",
                android.app.NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Instant alerts when Admin approves your payment and unlocks High Quality videos"
            }
            nm.createNotificationChannel(channel)
        }
        val notification = androidx.core.app.NotificationCompat.Builder(context, channelId)
            .setSmallIcon(android.R.drawable.ic_lock_idle_lock)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(androidx.core.app.NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(androidx.core.app.NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()
        nm.notify((System.currentTimeMillis() % 100000).toInt(), notification)
    } catch (_: Exception) {}
}

@Composable
private fun ExclusivePerkRow(icon: androidx.compose.ui.graphics.vector.ImageVector, text: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Icon(icon, contentDescription = null, tint = Color(0xFF34D399), modifier = Modifier.size(16.dp))
        Text(text, color = Color.White.copy(alpha = 0.85f), fontSize = 12.sp)
    }
}

/**
 * Report Exclusive Content Dialog -> writes to `exclusive_reports` for Admin moderation.
 */
@Composable
fun ExclusiveReportDialog(
    contentId: String,
    contentType: String,
    creatorId: String,
    creatorUsername: String,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val reasons = listOf(
        "Misleading teaser or preview",
        "Inappropriate / Policy violation",
        "Spam or Scam content",
        "Copyright infringement"
    )
    var selectedReason by remember { mutableStateOf(reasons.first()) }
    var extraDetails by remember { mutableStateOf("") }
    var isSubmitting by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isSubmitting) onDismiss() },
        containerColor = Color(0xFF16161F),
        titleContentColor = Color.White,
        textContentColor = Color.White,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Flag, contentDescription = null, tint = Color(0xFFFF6B6B))
                Text("Report Exclusive Content", fontWeight = FontWeight.Bold, fontSize = 17.sp)
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    "Our moderation team reviews reported paid content and can remove violations or issue refunds.",
                    color = Color.White.copy(alpha = 0.7f),
                    fontSize = 12.sp
                )
                reasons.forEach { r ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .background(if (selectedReason == r) Color(0xFFFF6B6B).copy(alpha = 0.16f) else Color(0xFF20202C))
                            .clickable { selectedReason = r }
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        RadioButton(
                            selected = selectedReason == r,
                            onClick = { selectedReason = r },
                            colors = RadioButtonDefaults.colors(selectedColor = Color(0xFFFF6B6B))
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(r, color = Color.White, fontSize = 13.sp)
                    }
                }
                OutlinedTextField(
                    value = extraDetails,
                    onValueChange = { if (it.length <= 200) extraDetails = it },
                    label = { Text("Additional details (Optional)") },
                    maxLines = 2,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    isSubmitting = true
                    scope.launch {
                        val ok = ExclusiveContentRepository.reportExclusiveContent(
                            contentId = contentId,
                            contentType = contentType,
                            creatorId = creatorId,
                            creatorUsername = creatorUsername,
                            reason = selectedReason,
                            details = extraDetails.trim()
                        )
                        isSubmitting = false
                        Toast.makeText(
                            context,
                            if (ok) "Report submitted to Admin moderation." else "Could not submit report.",
                            Toast.LENGTH_SHORT
                        ).show()
                        onDismiss()
                    }
                },
                enabled = !isSubmitting,
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52))
            ) {
                Text(if (isSubmitting) "Submitting..." else "Submit Report", color = Color.White, fontWeight = FontWeight.Bold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White.copy(alpha = 0.75f))
            }
        }
    )
}
