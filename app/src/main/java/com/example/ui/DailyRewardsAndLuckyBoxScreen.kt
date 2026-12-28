package com.example.ui

import android.widget.Toast
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CardGiftcard
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.LocalFireDepartment
import androidx.compose.material.icons.filled.MonetizationOn
import androidx.compose.material.icons.filled.Redeem
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.model.DailyRewardsState
import com.example.model.LuckyCoinBox
import com.example.model.RepositoryManager
import com.example.repository.ProCreatorSuiteRepository
import com.example.ui.components.rememberSocialSheetPalette
import com.example.utils.bounceClick
import kotlinx.coroutines.launch
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DailyRewardsAndLuckyBoxScreen(
    onBack: () -> Unit,
    onNavigateToCosmetics: () -> Unit = {},
    spinEnabledOverride: Boolean? = null
) {
    if (com.example.ui.PublicAccess.transactionsPaused) {
        com.example.ui.PausedTransactions(onBack)
        return
    }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUserId = remember { RepositoryManager.getCurrentUserId() }
    val currentUser by RepositoryManager.currentUserState.collectAsStateWithLifecycle()

    val rewardsState by remember(currentUserId) {
        ProCreatorSuiteRepository.observeDailyRewardsState(currentUserId)
    }.collectAsStateWithLifecycle(initialValue = DailyRewardsState())

    val firestoreSpinEnabled by remember(spinEnabledOverride) {
        if (spinEnabledOverride != null) {
            kotlinx.coroutines.flow.flowOf(spinEnabledOverride)
        } else {
            ProCreatorSuiteRepository.observeSpinEnabled()
        }
    }.collectAsStateWithLifecycle(initialValue = spinEnabledOverride ?: true)
    val isSpinEnabled = spinEnabledOverride ?: firestoreSpinEnabled

    val activeLuckyBoxes by remember {
        ProCreatorSuiteRepository.observeActiveLuckyBoxes()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val wheelRotation = remember { Animatable(0f) }
    var isSpinning by remember { mutableStateOf(false) }
    var lastWonBanner by remember { mutableStateOf<String?>(null) }
    var isClaimingStreak by remember { mutableStateOf(false) }
    var showDropBoxDialog by remember { mutableStateOf(false) }
    var isDroppingBox by remember { mutableStateOf(false) }
    var claimingBoxId by remember { mutableStateOf<String?>(null) }
    val palette = rememberSocialSheetPalette()
    val animatedCoins by animateIntAsState(
        targetValue = rewardsState.coins.toInt().coerceAtLeast(0),
        animationSpec = tween(durationMillis = 450, easing = FastOutSlowInEasing),
        label = "daily_rewards_coin_counter"
    )

    val segments = ProCreatorSuiteRepository.SPIN_WHEEL_SEGMENTS

    Scaffold(
        containerColor = if (palette.isDark) Color(0xFF090910) else MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "Lucky Coin Boxes",
                            color = palette.primaryText,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 18.sp
                        )
                        Text(
                            text = "Creator Treasure Drops • Gifts & Coins",
                            color = palette.secondaryText,
                            fontSize = 11.sp
                        )
                    }
                },
                navigationIcon = {
                    IconButton(
                        onClick = onBack,
                        modifier = Modifier
                            .bounceClick(pressedScale = 0.92f)
                            .testTag("daily_rewards_back_btn")
                    ) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = palette.primaryText)
                    }
                },
                actions = {
                    Surface(
                        onClick = onNavigateToCosmetics,
                        shape = RoundedCornerShape(50),
                        color = if (palette.isDark) Color(0xFF231D0A) else Color(0xFFFFF4CC),
                        border = BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.65f)),
                        modifier = Modifier
                            .padding(end = 12.dp)
                            .bounceClick(pressedScale = 0.92f)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Icon(
                                Icons.Default.MonetizationOn,
                                contentDescription = "Coins",
                                tint = if (palette.isDark) Color(0xFFFFD700) else Color(0xFFB77900),
                                modifier = Modifier.size(16.dp)
                            )
                            Text(
                                text = "$animatedCoins",
                                color = if (palette.isDark) Color(0xFFFFD700) else Color(0xFF946200),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 13.sp
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = if (palette.isDark) Color(0xFF090910) else MaterialTheme.colorScheme.background
                )
            )
        }
    ) { padding ->
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .navigationBarsPadding()
        ) {
            val currentWonBanner = lastWonBanner
            if (currentWonBanner != null) {
                item(key = "won_banner") {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color(0xFF122C1F),
                        border = BorderStroke(1.dp, Color(0xFF10B981))
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = currentWonBanner,
                                color = Color(0xFF6EE7B7),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 14.sp,
                                modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { lastWonBanner = null }) {
                                Text("Nice!", color = Color(0xFFFFD700), fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                }
            }

            // Daily Check-In Streak & Spin Wheel removed per product update — keeping Lucky Coin Boxes & Gifts.

            // 3. Live Lucky Coin Boxes Section (Drop & Claim!)
            item(key = "lucky_box_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column {
                        Text(
                            text = "🎁 Live Lucky Coin Boxes",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp
                        )
                        Text(
                            text = "Tap any creator box to grab instant random coins",
                            color = Color(0xFF9A9AB2),
                            fontSize = 11.sp
                        )
                    }
                    FilledTonalButton(
                        onClick = {
                            if (!RepositoryManager.isRealUserLoggedIn()) {
                                Toast.makeText(context, "Please sign in first to drop a Lucky Box", Toast.LENGTH_SHORT).show()
                            } else {
                                showDropBoxDialog = true
                            }
                        },
                        colors = ButtonDefaults.filledTonalButtonColors(
                            containerColor = Color(0xFFFFD700),
                            contentColor = Color.Black
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.testTag("drop_lucky_box_btn")
                    ) {
                        Icon(Icons.Default.Add, contentDescription = "Drop Box", modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Drop Box", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                }
            }

            if (activeLuckyBoxes.isEmpty()) {
                item(key = "empty_boxes") {
                    Surface(
                        shape = RoundedCornerShape(18.dp),
                        color = Color(0xFF14141F),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(20.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                Icons.Default.Redeem,
                                contentDescription = "No Lucky Boxes",
                                tint = Color(0xFFFFD700),
                                modifier = Modifier.size(38.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = "Be the first to drop a Lucky Treasure Box!",
                                color = Color.White,
                                fontWeight = FontWeight.Bold,
                                fontSize = 14.sp
                            )
                            Text(
                                text = "Share coins with fans & boost your profile visibility.",
                                color = Color(0xFF9A9AB2),
                                fontSize = 12.sp,
                                textAlign = TextAlign.Center
                            )
                        }
                    }
                }
            } else {
                items(activeLuckyBoxes, key = { it.id }) { box ->
                    val alreadyClaimed = box.claimedBy[currentUserId]
                    val isBusy = claimingBoxId == box.id
                    LuckyCoinBoxCard(
                        box = box,
                        claimedByMe = alreadyClaimed,
                        isBusy = isBusy,
                        onClaim = {
                            if (isBusy || alreadyClaimed != null) return@LuckyCoinBoxCard
                            claimingBoxId = box.id
                            scope.launch {
                                val res = ProCreatorSuiteRepository.claimLuckyCoinBox(box.id, currentUserId)
                                claimingBoxId = null
                                res.onSuccess { amt ->
                                    lastWonBanner = "🎁 Lucky Box Opened! Grabbed +$amt Coins from @${box.creatorUsername}!"
                                    com.example.ui.components.CoinCelebrationController.triggerCoinCollect(
                                        context = context,
                                        amountLabel = "+$amt Coins Grabbed!",
                                        subtitle = "From @${box.creatorUsername}'s Lucky Box"
                                    )
                                }.onFailure { err ->
                                    Toast.makeText(
                                        context,
                                        err.message?.takeIf { it.isNotBlank() } ?: "Could not open Lucky Box, please try again",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                        }
                    )
                }
            }
        }
    }

    if (showDropBoxDialog) {
        DropLuckyCoinBoxDialog(
            availableCoins = rewardsState.coins,
            isSubmitting = isDroppingBox,
            onDismiss = { if (!isDroppingBox) showDropBoxDialog = false },
            onConfirmDrop = { title, coinsPool, maxWinners ->
                if (isDroppingBox) return@DropLuckyCoinBoxDialog
                isDroppingBox = true
                scope.launch {
                    val res = ProCreatorSuiteRepository.dropLuckyCoinBox(
                        creatorId = currentUserId,
                        creatorUsername = currentUser?.username?.ifBlank { "Creator" } ?: "Creator",
                        creatorAvatar = currentUser?.avatarUrl ?: "",
                        isVerified = currentUser?.isVerified ?: false,
                        title = title,
                        totalCoins = coinsPool,
                        maxClaimants = maxWinners
                    )
                    isDroppingBox = false
                    res.onSuccess {
                        showDropBoxDialog = false
                        Toast.makeText(context, "🎁 Lucky Box dropped for $maxWinners fans!", Toast.LENGTH_LONG).show()
                    }.onFailure { err ->
                        Toast.makeText(
                            context,
                            err.message?.takeIf { it.isNotBlank() } ?: "Could not drop Lucky Box, please try again",
                            Toast.LENGTH_LONG
                        ).show()
                    }
                }
            }
        )
    }
}

@Composable
private fun LuckyCoinBoxCard(
    box: LuckyCoinBox,
    claimedByMe: Int?,
    isBusy: Boolean,
    onClaim: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = Color(0xFF151524),
        border = BorderStroke(1.dp, Color(0xFFFFD700).copy(alpha = 0.35f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("lucky_box_card_${box.id}")
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(50.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Brush.linearGradient(listOf(Color(0xFFFFB300), Color(0xFFFF3D00)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.CardGiftcard, contentDescription = "Lucky Box", tint = Color.White, modifier = Modifier.size(26.dp))
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = box.title,
                    color = Color.White,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = "by @${box.creatorUsername}",
                        color = Color(0xFFB0B0C8),
                        fontSize = 11.sp
                    )
                    if (box.isCreatorVerified) {
                        Spacer(modifier = Modifier.width(4.dp))
                        VerificationBadge(isVerified = true, modifier = Modifier.size(12.dp))
                    }
                }
                Text(
                    text = "🪙 ${box.remainingCoins}/${box.totalCoins} left • ${box.claimedBy.size}/${box.maxClaimants} claimed",
                    color = Color(0xFFFFD700),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold
                )
            }
            Button(
                onClick = onClaim,
                enabled = claimedByMe == null && !isBusy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = Color(0xFFFFD700),
                    disabledContainerColor = Color(0xFF233229)
                ),
                modifier = Modifier.testTag("claim_box_btn_${box.id}")
            ) {
                Text(
                    text = when {
                        isBusy -> "..."
                        claimedByMe != null -> "+$claimedByMe ✓"
                        else -> "Grab"
                    },
                    color = if (claimedByMe != null) Color(0xFF6EE7B7) else Color.Black,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 12.sp
                )
            }
        }
    }
}

@Composable
fun DropLuckyCoinBoxDialog(
    availableCoins: Long,
    isSubmitting: Boolean = false,
    onDismiss: () -> Unit,
    onConfirmDrop: (title: String, coinsPool: Int, maxWinners: Int) -> Unit
) {
    val palette = rememberSocialSheetPalette()
    var title by remember { mutableStateOf("Fan Appreciation Drop 🎁") }
    var selectedPool by remember { mutableIntStateOf(50) }
    var selectedWinners by remember { mutableIntStateOf(5) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.sheetContainer,
        titleContentColor = palette.primaryText,
        textContentColor = palette.secondaryText,
        title = {
            Text("Drop a Lucky Coin Box 🎁", fontWeight = FontWeight.ExtraBold, color = palette.primaryText)
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "Your balance: 🪙 $availableCoins coins",
                    color = if (palette.isDark) Color(0xFFFFD700) else Color(0xFF946200),
                    fontWeight = FontWeight.Bold,
                    fontSize = 13.sp
                )
                OutlinedTextField(
                    value = title,
                    onValueChange = { title = it },
                    label = { Text("Box Message") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Coin Pool:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = palette.primaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(50, 100, 250, 500).forEach { pool ->
                        FilterChip(
                            selected = selectedPool == pool,
                            onClick = { selectedPool = pool },
                            label = { Text("$pool") }
                        )
                    }
                }
                Text("Max Lucky Claimants:", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = palette.primaryText)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(5, 10, 20, 30).forEach { w ->
                        FilterChip(
                            selected = selectedWinners == w,
                            onClick = { selectedWinners = w },
                            label = { Text("$w") }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isSubmitting,
                onClick = { if (!isSubmitting) onConfirmDrop(title, selectedPool, selectedWinners) },
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFD700)),
                modifier = Modifier.bounceClick(pressedScale = 0.92f)
            ) {
                Text(
                    text = if (isSubmitting) "Dropping..." else "Drop ($selectedPool 🪙)",
                    color = Color.Black,
                    fontWeight = FontWeight.ExtraBold
                )
            }
        },
        dismissButton = {
            TextButton(enabled = !isSubmitting, onClick = onDismiss) {
                Text("Cancel", color = palette.secondaryText)
            }
        }
    )
}
