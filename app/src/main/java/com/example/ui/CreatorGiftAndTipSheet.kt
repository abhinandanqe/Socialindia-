package com.example.ui

import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.*
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.RepositoryManager
import com.example.repository.GiftRepository
import com.example.repository.LiveGiftModel
import com.example.ui.components.rememberSocialSheetPalette
import com.example.utils.bounceClick
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ContentGiftBurstEvent(
    val id: Long = System.currentTimeMillis(),
    val emoji: String,
    val giftName: String,
    val coins: Int,
    val senderName: String,
    val creatorName: String
)

/**
 * Smooth 60fps Animated Equalizer Bars for Profile Music & Stories.
 * Uses only graphicsLayer scaleY transforms for zero layout thrashing.
 */
@Composable
fun AnimatedMusicEqualizer(
    isPlaying: Boolean,
    barColor: Color = Color(0xFF0095F6),
    modifier: Modifier = Modifier,
    barWidth: Dp = 3.dp,
    maxHeight: Dp = 14.dp
) {
    val levels = if (isPlaying) {
        val infiniteTransition = rememberInfiniteTransition(label = "eq_bars")
        val bar1 by infiniteTransition.animateFloat(
            initialValue = 0.25f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(
                animation = tween(360, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar1"
        )
        val bar2 by infiniteTransition.animateFloat(
            initialValue = 0.9f,
            targetValue = 0.2f,
            animationSpec = infiniteRepeatable(
                animation = tween(440, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar2"
        )
        val bar3 by infiniteTransition.animateFloat(
            initialValue = 0.35f,
            targetValue = 0.95f,
            animationSpec = infiniteRepeatable(
                animation = tween(310, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar3"
        )
        val bar4 by infiniteTransition.animateFloat(
            initialValue = 0.8f,
            targetValue = 0.3f,
            animationSpec = infiniteRepeatable(
                animation = tween(490, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Reverse
            ),
            label = "bar4"
        )
        listOf(bar1, bar2, bar3, bar4)
    } else {
        listOf(0.35f, 0.65f, 0.45f, 0.3f)
    }

    Row(
        modifier = modifier.height(maxHeight),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        levels.forEach { level ->
            Box(
                modifier = Modifier
                    .width(barWidth)
                    .fillMaxHeight()
                    .graphicsLayer {
                        scaleY = level.coerceIn(0.2f, 1f)
                        transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0.5f, 1f)
                    }
                    .clip(RoundedCornerShape(2.dp))
                    .background(barColor)
            )
        }
    }
}

/**
 * Full-Screen / Card Animated Gift Burst Overlay when a user sends a Super Gift / Tip
 * on a Reel, Post, or Story. Runs at 60fps using transform & alpha only.
 */
@Composable
fun AnimatedGiftBurstOverlay(
    event: ContentGiftBurstEvent?,
    onFinished: () -> Unit,
    modifier: Modifier = Modifier
) {
    LaunchedEffect(event?.id) {
        if (event != null) {
            delay(2400L)
            onFinished()
        }
    }

    AnimatedVisibility(
        visible = event != null,
        enter = fadeIn(tween(200)) + scaleIn(
            initialScale = 0.65f,
            animationSpec = spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium
            )
        ),
        exit = fadeOut(tween(350)) + scaleOut(targetScale = 1.15f),
        modifier = modifier
    ) {
        event?.let { ev ->
            val progress = remember(ev.id) { Animatable(0f) }
            LaunchedEffect(ev.id) {
                progress.snapTo(0f)
                progress.animateTo(1f, tween(2100, easing = FastOutSlowInEasing))
            }

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                // Floating radial emoji particles
                val offsets = remember {
                    listOf(
                        Pair(-90f, -120f), Pair(95f, -110f), Pair(-125f, -30f),
                        Pair(125f, -25f), Pair(-70f, 80f), Pair(85f, 85f),
                        Pair(0f, -155f), Pair(-45f, -95f), Pair(50f, -90f)
                    )
                }
                offsets.forEachIndexed { idx, (dx, dy) ->
                    val p = progress.value
                    Text(
                        text = if (idx % 3 == 0) "✨" else ev.emoji,
                        fontSize = if (idx % 2 == 0) 24.sp else 18.sp,
                        modifier = Modifier.graphicsLayer {
                            translationX = dx * p * 1.4f
                            translationY = dy * p * 1.4f - (p * 40f)
                            scaleX = (1.1f - p * 0.45f).coerceAtLeast(0.4f)
                            scaleY = (1.1f - p * 0.45f).coerceAtLeast(0.4f)
                            alpha = (1f - p).coerceIn(0f, 1f)
                        }
                    )
                }

                // Center Super-Gift Celebration Pill
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = Color(0xFF14141F).copy(alpha = 0.92f),
                    border = BorderStroke(
                        1.5.dp,
                        Brush.horizontalGradient(listOf(Color(0xFFFFD700), Color(0xFFFF2A6D), Color(0xFF00E5FF)))
                    ),
                    shadowElevation = 12.dp
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            text = ev.emoji,
                            fontSize = 52.sp,
                            modifier = Modifier.graphicsLayer {
                                val bounce = 1f + kotlin.math.sin(progress.value * Math.PI * 3).toFloat() * 0.14f
                                scaleX = bounce
                                scaleY = bounce
                            }
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "${ev.giftName} Sent!",
                            color = Color(0xFFFFD700),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 17.sp
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "@${ev.creatorName} earned +₹${ev.coins} (${ev.coins} Coins)",
                            color = Color.White,
                            fontSize = 12.5.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        }
    }
}

/**
 * Reusable Animated Creator Super-Gift & Tip Bottom Sheet
 * Works across Reels, Posts, and Stories. Credits real creator earnings in Firestore.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CreatorGiftBottomSheet(
    creatorId: String,
    creatorUsername: String,
    contentId: String,
    contentType: String, // "REEL", "POST", "STORY"
    onDismiss: () -> Unit,
    onGiftSent: (ContentGiftBurstEvent) -> Unit
) {
    if (com.example.ui.PublicAccess.transactionsPaused) {
        com.example.ui.PausedTransactions(onDismiss)
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val giftRepo = remember { GiftRepository() }
    val currentUser by RepositoryManager.currentUserState.collectAsStateWithLifecycle()
    val currentUid = RepositoryManager.getCurrentUserId()

    var selectedGift by remember { mutableStateOf(GiftRepository.DEFAULT_GIFTS.first()) }
    var isSending by remember { mutableStateOf(false) }
    var giftErrorMessage by remember { mutableStateOf<String?>(null) }
    var isClaimingDaily by remember { mutableStateOf(false) }
    var claimedDailyToday by remember { mutableStateOf(false) }
    var directCoins by remember(currentUid) { mutableStateOf<Long?>(null) }
    var directWalletCash by remember(currentUid) { mutableStateOf<Double?>(null) }
    var walletDocCoins by remember(currentUid) { mutableStateOf<Long?>(null) }
    var walletDocCash by remember(currentUid) { mutableStateOf<Double?>(null) }
    var optimisticCoinDelta by remember(currentUid) { mutableLongStateOf(0L) }

    // Observe BOTH users/{uid} and wallets/{uid} (preferring wallets/{uid} to match server authority)
    DisposableEffect(currentUid) {
        if (currentUid.isEmpty()) {
            onDispose {}
        } else {
            val userReg = RepositoryManager.firestore.collection("users").document(currentUid)
                .addSnapshotListener { snap, err ->
                    if (err == null && snap != null && snap.exists()) {
                        directCoins = snap.getLong("coins")
                            ?: snap.getDouble("coins")?.toLong()
                            ?: snap.getLong("coinBalance")
                            ?: 0L
                        directWalletCash = snap.getDouble("walletBalance")
                            ?: snap.getDouble("earnings")
                            ?: 0.0
                        optimisticCoinDelta = 0L
                    }
                }
            val walletReg = RepositoryManager.firestore.collection("wallets").document(currentUid)
                .addSnapshotListener { snap, err ->
                    if (err == null && snap != null && snap.exists()) {
                        walletDocCoins = snap.getLong("coinsBalance")
                            ?: snap.getDouble("coinsBalance")?.toLong()
                            ?: 0L
                        walletDocCash = snap.getDouble("availableBalance") ?: 0.0
                        optimisticCoinDelta = 0L
                    }
                }
            onDispose {
                userReg.remove()
                walletReg.remove()
            }
        }
    }

    val palette = rememberSocialSheetPalette()
    var sentGiftCelebration by remember { mutableStateOf<LiveGiftModel?>(null) }

    val authoritativeCoins = walletDocCoins ?: directCoins ?: (currentUser?.coins ?: 0L)
    val authoritativeCash = walletDocCash ?: directWalletCash ?: (currentUser?.walletBalance ?: 0.0)
    val liveCoinsOnly = (authoritativeCoins + optimisticCoinDelta).coerceAtLeast(0L)
    val animatedLiveCoins by animateIntAsState(
        targetValue = liveCoinsOnly.toInt().coerceAtLeast(0),
        animationSpec = tween(durationMillis = 420, easing = FastOutSlowInEasing),
        label = "gift_sheet_coins"
    )
    val availableCoins = liveCoinsOnly + authoritativeCash.toLong().coerceAtLeast(0L)
    val todayKey = remember { SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date()) }

    LaunchedEffect(currentUid, todayKey) {
        if (currentUid.isNotEmpty()) {
            try {
                val doc = RepositoryManager.firestore
                    .collection("users").document(currentUid)
                    .collection("daily_missions").document("daily_gift_bonus_$todayKey")
                    .get().await()
                claimedDailyToday = doc.exists()
            } catch (_: Exception) {}
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = palette.sheetContainer,
        contentColor = palette.primaryText,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp)
                .padding(bottom = 24.dp)
        ) {
            // Header with Creator Info + Animated Live Coin Balance
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Send Super Gift 🎁",
                        fontSize = 18.sp,
                        fontWeight = FontWeight.ExtraBold,
                        color = palette.primaryText
                    )
                    Text(
                        text = "Support @$creatorUsername • Direct Creator Earning",
                        fontSize = 12.sp,
                        color = palette.secondaryText,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = if (palette.isDark) Color(0xFFFFD700).copy(alpha = 0.16f) else Color(0xFFFFF4CC),
                    border = BorderStroke(1.dp, Color(0xFFFFB300).copy(alpha = 0.65f))
                ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.MonetizationOn,
                                contentDescription = "Coins",
                                tint = if (palette.isDark) Color(0xFFFFD700) else Color(0xFFB77900),
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = "${com.example.utils.NumberFormatUtils.formatCount(animatedLiveCoins)} Coins",
                                color = if (palette.isDark) Color(0xFFFFD700) else Color(0xFF946200),
                                fontSize = 12.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                }
            }

            // Wallet/Coins are never minted client-side; users earn coins only via server-verified rewards or deposits.
            if (false && !claimedDailyToday && currentUid.isNotEmpty() && isClaimingDaily) {
                isClaimingDaily = false
            }

            AnimatedVisibility(
                visible = sentGiftCelebration != null,
                enter = fadeIn(tween(180)) + scaleIn(
                    initialScale = 0.85f,
                    animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy)
                ),
                exit = fadeOut(tween(150))
            ) {
                sentGiftCelebration?.let { g ->
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (palette.isDark) Color(0xFF1A2D23) else Color(0xFFE8FAEF),
                        border = BorderStroke(1.dp, Color(0xFF10B981)),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Text(text = g.emoji, fontSize = 24.sp)
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${g.name} Sent to @$creatorUsername!",
                                    color = if (palette.isDark) Color(0xFF6EE7B7) else Color(0xFF047857),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.5.sp
                                )
                                Text(
                                    text = "-${g.coins} Coins • Creator credited",
                                    color = palette.secondaryText,
                                    fontSize = 11.5.sp
                                )
                            }
                            Icon(
                                imageVector = Icons.Default.CheckCircle,
                                contentDescription = "Gift sent",
                                tint = Color(0xFF10B981)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // 2-Row Gift Grid
            LazyVerticalGrid(
                columns = GridCells.Fixed(4),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(232.dp)
            ) {
                items(GiftRepository.DEFAULT_GIFTS.take(8), key = { it.id }) { gift ->
                    val isSelected = selectedGift.id == gift.id
                    val scale by animateFloatAsState(
                        targetValue = if (isSelected) 1.04f else 1f,
                        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
                        label = "gift_scale"
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = if (isSelected) gift.composeColor.copy(alpha = 0.22f) else palette.fieldSurface,
                        border = BorderStroke(
                            width = if (isSelected) 1.5.dp else 0.8.dp,
                            color = if (isSelected) gift.composeColor else palette.hairline
                        ),
                        modifier = Modifier
                            .graphicsLayer {
                                scaleX = scale
                                scaleY = scale
                            }
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) { selectedGift = gift }
                    ) {
                        Column(
                            modifier = Modifier.padding(vertical = 10.dp, horizontal = 4.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(text = gift.emoji, fontSize = 26.sp)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = gift.name,
                                color = palette.primaryText,
                                fontSize = 10.sp,
                                lineHeight = 12.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "🪙 ${gift.coins}",
                                color = if (palette.isDark) Color(0xFFFFD700) else Color(0xFFB77900),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(10.dp))

            val hasInsufficientCoins = selectedGift.coins > availableCoins
            if (hasInsufficientCoins || !giftErrorMessage.isNullOrBlank()) {
                val bannerText = giftErrorMessage
                    ?: "Need ${selectedGift.coins - availableCoins} more coins to send ${selectedGift.name}."
                val isServerSetup = bannerText.contains("Gift server", ignoreCase = true)
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = if (isServerSetup) Color(0xFFFFF3E0) else Color(0xFFFFEBEE),
                    border = BorderStroke(
                        1.dp,
                        if (isServerSetup) Color(0xFFFFB74D) else Color(0xFFEF9A9A)
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp)
                ) {
                    Text(
                        text = bannerText,
                        color = if (isServerSetup) Color(0xFF9A3412) else Color(0xFFB71C1C),
                        fontSize = 11.5.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                    )
                }
            }

            // Send Super Gift Button
            Button(
                onClick = {
                    if (isSending || sentGiftCelebration != null) return@Button
                    giftErrorMessage = null
                    if (currentUid.isEmpty()) {
                        Toast.makeText(context, "Please log in again", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    if (creatorId == currentUid) {
                        Toast.makeText(context, "You cannot gift your own content", Toast.LENGTH_SHORT).show()
                        return@Button
                    }
                    isSending = true
                    val giftToSend = selectedGift
                    scope.launch {
                        var resolvedCreatorId = creatorId.trim()
                        if (resolvedCreatorId.isEmpty() && contentId.isNotBlank()) {
                            resolvedCreatorId = try {
                                RepositoryManager.firestore.collection("posts").document(contentId)
                                    .get().await().getString("userId").orEmpty().trim()
                            } catch (_: Exception) { "" }
                        }
                        if (resolvedCreatorId.isEmpty() && creatorUsername.isNotBlank()) {
                            resolvedCreatorId = try {
                                RepositoryManager.firestore.collection("users")
                                    .whereEqualTo("username", creatorUsername.trim())
                                    .limit(1).get().await().documents.firstOrNull()?.id.orEmpty().trim()
                            } catch (_: Exception) { "" }
                        }
                        if (resolvedCreatorId.isEmpty() || resolvedCreatorId == currentUid) {
                            isSending = false
                            val msg = if (resolvedCreatorId == currentUid) "You cannot gift your own content"
                            else "Creator account unavailable right now"
                            giftErrorMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                            return@launch
                        }
                        val senderName = currentUser?.username?.ifBlank { RepositoryManager.currentUsername } ?: "Fan"
                        val senderAvatar = currentUser?.avatarUrl?.ifBlank { RepositoryManager.currentUserAvatar } ?: ""
                        val res = giftRepo.sendContentGift(
                            senderId = currentUid,
                            senderUsername = senderName,
                            senderAvatar = senderAvatar,
                            creatorId = resolvedCreatorId,
                            contentId = contentId,
                            contentType = contentType,
                            gift = giftToSend
                        )
                        isSending = false
                        res.onSuccess {
                            giftErrorMessage = null
                            optimisticCoinDelta -= giftToSend.coins.toLong()
                            sentGiftCelebration = giftToSend
                            onGiftSent(
                                ContentGiftBurstEvent(
                                    emoji = giftToSend.emoji,
                                    giftName = giftToSend.name,
                                    coins = giftToSend.coins,
                                    senderName = senderName,
                                    creatorName = creatorUsername
                                )
                            )
                            delay(650L)
                            onDismiss()
                        }.onFailure { err ->
                            val msg = err.message?.takeIf { it.isNotBlank() }
                                ?: "Could not send the gift, please try again"
                            giftErrorMessage = msg
                            Toast.makeText(context, msg, Toast.LENGTH_LONG).show()
                        }
                    }
                },
                enabled = !isSending && sentGiftCelebration == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .bounceClick(pressedScale = 0.92f)
                    .testTag("send_super_gift_button"),
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                contentPadding = PaddingValues(0.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(
                            Brush.horizontalGradient(
                                listOf(Color(0xFFFF2A6D), Color(0xFFFF8F00), Color(0xFFFFD700))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    if (isSending) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.5.dp,
                            modifier = Modifier.size(22.dp)
                        )
                    } else {
                        val coinWord = if (selectedGift.coins == 1) "Coin" else "Coins"
                        Text(
                            text = "Send ${selectedGift.emoji} ${selectedGift.name} (${selectedGift.coins} $coinWord • ₹${selectedGift.coins})",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }
                }
            }
        }
    }
}
