package com.example.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.model.User
import com.example.model.VerificationType
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Centralized VerificationBadge Component with animated glossy glass shimmer sweep.
 *
 * - Blue Verified: Social India official verified account
 * - Gold ("Sunhera") Verified: Higher-tier creator/business badge with boosted perks
 * - Continuously shines with a subtle diagonal glass glint everywhere it appears
 * - Tap opens interactive tier perks & expiration dialog
 */
@Composable
fun VerificationBadge(
    isVerified: Boolean,
    badgeUrl: String? = null,
    verificationType: String = VerificationType.PERSONAL,
    expiryTimestamp: Long = 0L,
    isSuspended: Boolean = false,
    modifier: Modifier = Modifier.size(16.dp),
    showDialogOnClick: Boolean = true
) {
    val now = System.currentTimeMillis()
    val isExpired = expiryTimestamp in 1..now

    if (!isVerified || isSuspended || isExpired) {
        return
    }

    var showInfoDialog by remember { mutableStateOf(false) }
    val style = com.example.model.VerificationStyle.resolve(true, badgeUrl)
    val isGold = style == com.example.model.VerificationStyle.GOLD
    val customUrl = badgeUrl?.takeIf {
        it.isNotBlank() &&
            !it.startsWith("socialindia://") &&
            !it.contains("i.ibb.co/8Lhv9YND") &&
            !it.contains("i.ibb.co/5g7pLKGW")
    }
    val badgeTint = if (isGold) Color(0xFFFFC400) else Color(0xFF0095F6)
    val shimmerHighlight = if (isGold) Color(0xFFFFF8D6) else Color(0xFFE0F7FF)

    val context = androidx.compose.ui.platform.LocalContext.current
    val isLowPowerDevice = remember(context) {
        com.example.utils.DevicePerformanceManager.isConstrained(context)
    }
    val shimmerOffset = if (isLowPowerDevice) {
        -1.5f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "badge_glass_shimmer")
        val animated by infiniteTransition.animateFloat(
            initialValue = -1.2f,
            targetValue = 2.2f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = if (isGold) 2100 else 2800, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "shimmer_offset"
        )
        animated
    }

    Box(
        modifier = (if (showDialogOnClick) modifier.clickable { showInfoDialog = true } else modifier)
            .then(
                if (isLowPowerDevice) Modifier else Modifier
                    .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                    .drawWithContent {
                        drawContent()
                        val startX = size.width * shimmerOffset
                        val shimmerBrush = Brush.linearGradient(
                            colors = listOf(
                                Color.Transparent,
                                shimmerHighlight.copy(alpha = if (isGold) 0.85f else 0.65f),
                                Color.White.copy(alpha = if (isGold) 0.92f else 0.7f),
                                Color.Transparent
                            ),
                            start = Offset(startX - size.width * 0.45f, 0f),
                            end = Offset(startX + size.width * 0.45f, size.height)
                        )
                        drawRect(brush = shimmerBrush, blendMode = BlendMode.SrcAtop)
                    }
            ),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = Icons.Default.Verified,
            contentDescription = "${style.label} verified badge",
            tint = badgeTint,
            modifier = Modifier.fillMaxSize()
        )
        if (!customUrl.isNullOrBlank()) {
            AsyncImage(
                model = customUrl,
                contentDescription = "${style.label} verified badge",
                modifier = Modifier.fillMaxSize()
            )
        }
    }

    if (showInfoDialog) {
        val dateFormat = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
        val expiryString = if (expiryTimestamp > 0L) dateFormat.format(Date(expiryTimestamp)) else "Active"
        val perks = if (isGold) {
            listOf(
                "Golden Shimmer Verification Badge across Feed, Reels, DMs & Profile",
                "Extended 48-hour Stories & up to 6 Pinned Profile Posts",
                "Priority Creator Monetization & Featured Discovery Boost",
                "Dedicated Gold Creator Support & Higher Trust Ranking"
            )
        } else {
            listOf(
                "Official Blue Shimmer Verification Badge across the app",
                "Impersonation Protection & Authenticated Identity",
                "Boosted Trust in Search, Comments & Messages",
                "Upgradeable to Gold (Sunhera) Tier via Admin Approval"
            )
        }

        AlertDialog(
            onDismissRequest = { showInfoDialog = false },
            icon = {
                VerificationBadge(
                    isVerified = true,
                    badgeUrl = badgeUrl,
                    verificationType = verificationType,
                    modifier = Modifier.size(48.dp),
                    showDialogOnClick = false
                )
            },
            title = {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = if (isGold) "Gold Verified (Sunhera)" else "Social India Blue Verified",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        color = if (isGold) Color(0xFFFFB300) else Color(0xFF0095F6),
                        textAlign = TextAlign.Center
                    )
                    Text(
                        text = "$verificationType Account",
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                }
            },
            text = {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.Start,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = if (isGold) {
                            "Highest creator & business verification tier with automatic unlocked perks."
                        } else {
                            "Authenticated by Social India as an official creator, business, or public profile."
                        },
                        fontSize = 13.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    perks.forEach { perk ->
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = if (isGold) Color(0xFFFFB300) else Color(0xFF0095F6),
                                modifier = Modifier.size(15.dp).padding(top = 2.dp)
                            )
                            Text(text = perk, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    }
                    if (expiryTimestamp > 0L) {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            shape = RoundedCornerShape(8.dp),
                            modifier = Modifier.padding(top = 4.dp).align(Alignment.CenterHorizontally)
                        ) {
                            Text(
                                text = "Valid until: $expiryString",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showInfoDialog = false }) {
                    Text("Got it", fontWeight = FontWeight.Bold)
                }
            },
            shape = RoundedCornerShape(20.dp)
        )
    }
}

fun resolveActiveVerifiedState(
    user: User?,
    nowMs: Long = System.currentTimeMillis()
): Boolean {
    if (user == null) return false
    if (user.verificationSuspended || user.isBanned) return false
    if (user.accountStatus.equals("SUSPENDED", ignoreCase = true) ||
        user.accountStatus.equals("BANNED", ignoreCase = true)
    ) {
        return false
    }
    if (user.verificationExpiryTimestamp in 1..nowMs) return false
    return user.isVerified
}

@Composable
fun VerificationBadge(
    user: User,
    modifier: Modifier = Modifier.size(16.dp),
    showDialogOnClick: Boolean = true
) {
    val isVerifiedState = resolveActiveVerifiedState(user)

    VerificationBadge(
        isVerified = isVerifiedState,
        badgeUrl = user.verificationBadgeUrl,
        verificationType = if (user.verificationType.isNotEmpty()) user.verificationType else {
            if (user.accountType == "BUSINESS") VerificationType.BUSINESS else VerificationType.PERSONAL
        },
        expiryTimestamp = user.verificationExpiryTimestamp,
        isSuspended = user.verificationSuspended,
        modifier = modifier,
        showDialogOnClick = showDialogOnClick
    )
}
