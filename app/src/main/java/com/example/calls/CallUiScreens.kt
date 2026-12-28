package com.example.calls

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import coil.compose.AsyncImage
import com.example.utils.MediaResolver
import com.example.utils.SoundManager
import com.example.utils.bounceClick
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/**
 * Full-screen Telegram-style Voice & Video Call UI.
 * Handles Requesting -> Ringing -> Connecting -> Connected (mm:ss),
 * Incoming Accept/Decline, Voice->Video upgrade prompt, Audio Routing (Earpiece/Speaker/Bluetooth),
 * Weak-network color shift, 4s auto-hide controls, and draggable corner-snapping 100x140dp self-preview.
 */
@Composable
fun TelegramStyleCallScreen(
    peerName: String,
    peerUsername: String,
    peerAvatarUrl: String,
    isVideo: Boolean,
    isOutgoing: Boolean,
    callStatus: String, // "calling", "ringing", "connecting", "connected", "declined", "ended"
    elapsedSeconds: Int,
    isWeakNetwork: Boolean = false,
    incomingVideoUpgradeRequest: Boolean = false,
    onAcceptCall: () -> Unit = {},
    onDeclineCall: () -> Unit = {},
    onMinimize: () -> Unit = {},
    onEndCall: () -> Unit = {},
    onToggleMute: (Boolean) -> Unit = {},
    onChangeAudioRoute: (CallAudioRoute) -> Unit = {},
    onToggleCamera: (Boolean) -> Unit = {},
    onSwitchCamera: (Boolean) -> Unit = {},
    onRequestVideoUpgrade: () -> Unit = {},
    onRespondVideoUpgrade: (accepted: Boolean) -> Unit = {},
    remoteVideoContent: (@Composable () -> Unit)? = null,
    localPreviewContent: (@Composable () -> Unit)? = null
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current.density

    var isMuted by remember { mutableStateOf(false) }
    var useFrontCamera by remember { mutableStateOf(true) }
    var isCameraStopped by remember { mutableStateOf(false) }
    var audioRoute by remember(isVideo) {
        mutableStateOf(
            when {
                CallAudioRouter.isBluetoothAvailable(context) -> CallAudioRoute.BLUETOOTH
                isVideo -> CallAudioRoute.SPEAKER
                else -> CallAudioRoute.EARPIECE
            }
        )
    }

    var hasMicPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasCamPerm by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasMicPerm = grants[Manifest.permission.RECORD_AUDIO] == true || hasMicPerm
        hasCamPerm = grants[Manifest.permission.CAMERA] == true || hasCamPerm
    }

    LaunchedEffect(isVideo) {
        val needed = mutableListOf<String>()
        if (!hasMicPerm) needed.add(Manifest.permission.RECORD_AUDIO)
        if (isVideo && !hasCamPerm) needed.add(Manifest.permission.CAMERA)
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) != PackageManager.PERMISSION_GRANTED
        ) {
            needed.add(Manifest.permission.BLUETOOTH_CONNECT)
        }
        if (needed.isNotEmpty()) {
            runCatching { permLauncher.launch(needed.toTypedArray()) }
        }
    }

    LaunchedEffect(audioRoute, isVideo) {
        CallAudioRouter.applyRoute(context, audioRoute)
        val enableProx = !isVideo && audioRoute == CallAudioRoute.EARPIECE
        ActiveCallForegroundService.updateProximity(context, enableProx)
    }

    BackHandler { onMinimize() }

    // Animated dot suffix for Requesting... / Ringing... / Connecting...
    var dotCount by remember { mutableIntStateOf(1) }
    LaunchedEffect(callStatus) {
        if (callStatus != "connected") {
            while (true) {
                delay(450L)
                dotCount = (dotCount % 3) + 1
            }
        }
    }
    val dots = ".".repeat(dotCount)
    val timerFormatted = remember(elapsedSeconds) {
        String.format(java.util.Locale.US, "%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)
    }
    val statusText = when {
        callStatus == "connected" -> timerFormatted
        callStatus == "declined" -> "Declined"
        callStatus == "ended" -> "Call Ended"
        callStatus == "awaiting_media" -> "Joined • Waiting for media$dots"
        callStatus == "connecting" -> "Connecting$dots"
        callStatus == "ringing" && !isOutgoing -> if (isVideo) "Incoming video call$dots" else "Incoming call$dots"
        callStatus == "ringing" -> "Ringing$dots"
        else -> "Requesting$dots"
    }

    // Voice Call 8-second shifting background gradient (#2E96E0 -> #4F7FE3 -> #7B52E6 -> teal/orange)
    val bgLoop = rememberInfiniteTransition(label = "voice_bg_loop")
    val shiftPhase by bgLoop.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 8000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "voice_shift"
    )
    val targetTop = when {
        isWeakNetwork -> Color(0xFFD97706)
        callStatus == "connected" -> Color(0xFF0E7490)
        else -> Color(0xFF2E96E0)
    }
    val targetMid = when {
        isWeakNetwork -> Color(0xFFEA580C)
        callStatus == "connected" -> Color(0xFF148F77)
        else -> Color(0xFF4F7FE3)
    }
    val targetBot = when {
        isWeakNetwork -> Color(0xFF9A3412)
        callStatus == "connected" -> Color(0xFF1E8449)
        else -> Color(0xFF7B52E6)
    }
    val cTop by animateColorAsState(targetTop, tween(900), label = "call_top_c")
    val cMid by animateColorAsState(targetMid, tween(900), label = "call_mid_c")
    val cBot by animateColorAsState(targetBot, tween(900), label = "call_bot_c")

    val resolvedAvatar = remember(peerAvatarUrl) {
        MediaResolver.resolveImageUrl(peerAvatarUrl).ifBlank { peerAvatarUrl }
    }
    val displayTitle = peerName.ifBlank { peerUsername.ifBlank { "User" } }

    if (isVideo) {
        // ==================== VIDEO CALL SCREEN ====================
        var controlsVisible by remember { mutableStateOf(true) }
        LaunchedEffect(controlsVisible, callStatus) {
            if (controlsVisible && callStatus == "connected") {
                delay(4000L)
                controlsVisible = false
            }
        }

        // Draggable 100x140dp own camera preview when connected
        var containerSize by remember { mutableStateOf(IntSize.Zero) }
        val pipOffsetX = remember { Animatable(0f) }
        val pipOffsetY = remember { Animatable(0f) }
        var pipInitialized by remember { mutableStateOf(false) }

        val pipW = 100.dp
        val pipH = 140.dp
        val pipWPx = pipW.value * density
        val pipHPx = pipH.value * density
        val marginPx = 16f * density
        val topSafePx = 96f * density
        val bottomSafePx = 152f * density

        LaunchedEffect(containerSize) {
            if (!pipInitialized && containerSize.width > 0 && containerSize.height > 0) {
                pipOffsetX.snapTo((containerSize.width - pipWPx - marginPx).coerceAtLeast(marginPx))
                pipOffsetY.snapTo(topSafePx)
                pipInitialized = true
            }
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0B0E14))
                .onSizeChanged { containerSize = it }
                .pointerInput(Unit) {
                    detectTapGestures {
                        controlsVisible = !controlsVisible
                    }
                }
        ) {
            if (callStatus == "connected") {
                if (remoteVideoContent != null && isVideo) {
                    Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                        remoteVideoContent()
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.verticalGradient(listOf(cTop.copy(alpha = 0.72f), Color(0xFF101420), cBot.copy(alpha = 0.85f)))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(
                                modifier = Modifier
                                    .size(132.dp)
                                    .clip(CircleShape)
                                    .border(2.5.dp, Color.White.copy(alpha = 0.55f), CircleShape),
                                contentAlignment = Alignment.Center
                            ) {
                                CallAvatarImage(url = resolvedAvatar, fallbackName = displayTitle, sizeDp = 132)
                            }
                            Spacer(modifier = Modifier.height(14.dp))
                            Text(
                                text = displayTitle,
                                color = Color.White,
                                fontSize = 22.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                            Spacer(modifier = Modifier.height(6.dp))
                            Surface(
                                color = Color.Black.copy(alpha = 0.45f),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text(
                                    text = if (isVideo) "Waiting for peer video..." else "Connected • HD Voice",
                                    color = Color.White.copy(alpha = 0.85f),
                                    fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                        }
                    }
                }

                // Draggable 100x140dp own preview PiP snapping to 4 corners
                if (isVideo && !isCameraStopped && hasCamPerm) {
                    Box(
                        modifier = Modifier
                            .offset { IntOffset(pipOffsetX.value.roundToInt(), pipOffsetY.value.roundToInt()) }
                            .size(width = pipW, height = pipH)
                            .shadow(10.dp, RoundedCornerShape(16.dp))
                            .clip(RoundedCornerShape(16.dp))
                            .border(1.5.dp, Color.White.copy(alpha = 0.65f), RoundedCornerShape(16.dp))
                            .background(Color.Black)
                            .pointerInput(containerSize) {
                                detectDragGestures(
                                    onDrag = { change, dragAmount ->
                                        change.consume()
                                        scope.launch {
                                            val maxX = (containerSize.width - pipWPx - marginPx).coerceAtLeast(marginPx)
                                            val maxY = (containerSize.height - pipHPx - bottomSafePx).coerceAtLeast(topSafePx)
                                            pipOffsetX.snapTo((pipOffsetX.value + dragAmount.x).coerceIn(marginPx, maxX))
                                            pipOffsetY.snapTo((pipOffsetY.value + dragAmount.y).coerceIn(topSafePx, maxY))
                                        }
                                    },
                                    onDragEnd = {
                                        scope.launch {
                                            val minX = marginPx
                                            val maxX = (containerSize.width - pipWPx - marginPx).coerceAtLeast(marginPx)
                                            val minY = topSafePx
                                            val maxY = (containerSize.height - pipHPx - bottomSafePx).coerceAtLeast(topSafePx)
                                            val targetX = if (pipOffsetX.value + pipWPx * 0.5f < containerSize.width * 0.5f) minX else maxX
                                            val targetY = if (pipOffsetY.value + pipHPx * 0.5f < containerSize.height * 0.5f) minY else maxY
                                            launch { pipOffsetX.animateTo(targetX, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) }
                                            launch { pipOffsetY.animateTo(targetY, spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)) }
                                        }
                                    }
                                )
                            }
                    ) {
                        if (localPreviewContent != null) {
                            localPreviewContent()
                        } else {
                            CameraXPreviewSurface(
                                useFrontCamera = useFrontCamera,
                                modifier = Modifier.fillMaxSize()
                            )
                        }
                    }
                }
            } else {
                // Waiting/Ringing/Incoming: own full-screen camera preview (use engine view when supplied)
                if (isVideo && !isCameraStopped && hasCamPerm) {
                    if (localPreviewContent != null) {
                        localPreviewContent()
                    } else {
                        CameraXPreviewSurface(
                            useFrontCamera = useFrontCamera,
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Brush.verticalGradient(listOf(cTop, cMid, cBot))),
                        contentAlignment = Alignment.Center
                    ) {
                        CallAvatarImage(url = resolvedAvatar, fallbackName = displayTitle, sizeDp = 128)
                    }
                }
            }

            // Top & Bottom Dark Gradient Scrims
            AnimatedVisibility(
                visible = controlsVisible || callStatus != "connected",
                enter = fadeIn(tween(220)),
                exit = fadeOut(tween(220)),
                modifier = Modifier.fillMaxSize()
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(170.dp)
                            .align(Alignment.TopCenter)
                            .background(
                                Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.65f), Color.Transparent))
                            )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(210.dp)
                            .align(Alignment.BottomCenter)
                            .background(
                                Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))
                            )
                    )

                    // Top bar: Top-left minimize, Top-center Name + Waiting/Status, Top-right Speaker
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .statusBarsPadding()
                            .padding(horizontal = 16.dp, vertical = 14.dp)
                            .align(Alignment.TopCenter)
                    ) {
                        IconButton(
                            onClick = onMinimize,
                            modifier = Modifier
                                .align(Alignment.TopStart)
                                .size(44.dp)
                                .bounceClick()
                        ) {
                            Icon(
                                imageVector = Icons.Default.CloseFullscreen,
                                contentDescription = "Minimize call",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }

                        Column(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 6.dp, start = 56.dp, end = 56.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = displayTitle,
                                color = Color.White,
                                fontSize = 20.sp,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = if (callStatus == "calling" || callStatus == "ringing") "Waiting$dots" else statusText,
                                color = Color.White.copy(alpha = 0.85f),
                                fontSize = 14.sp
                            )
                        }

                        IconButton(
                            onClick = {
                                val nextRoute = nextAudioRoute(context, audioRoute)
                                audioRoute = nextRoute
                                onChangeAudioRoute(nextRoute)
                            },
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .size(44.dp)
                                .bounceClick()
                        ) {
                            Icon(
                                imageVector = audioRouteIcon(audioRoute),
                                contentDescription = "Speaker / Audio route",
                                tint = Color.White,
                                modifier = Modifier.size(24.dp)
                            )
                        }
                    }

                    // Bottom Buttons (centered 74dp above bottom)
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 74.dp, start = 20.dp, end = 20.dp)
                    ) {
                        if (callStatus == "ringing" && !isOutgoing) {
                            IncomingAcceptDeclineRow(onAccept = onAcceptCall, onDecline = onDeclineCall)
                        } else {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                                verticalAlignment = Alignment.Top
                            ) {
                                TelegramCallRoundButton(
                                    icon = Icons.Default.Cameraswitch,
                                    label = "Flip",
                                    containerColor = Color.White,
                                    iconTint = Color(0xFF14181F),
                                    onClick = {
                                        SoundManager.playClickSound()
                                        useFrontCamera = !useFrontCamera
                                        onSwitchCamera(useFrontCamera)
                                    }
                                )
                                TelegramCallRoundButton(
                                    icon = if (isCameraStopped) Icons.Default.VideocamOff else Icons.Default.Videocam,
                                    label = if (isCameraStopped) "Start Video" else "Stop Video",
                                    containerColor = if (isCameraStopped) Color.White else Color.Black.copy(alpha = 0.40f),
                                    iconTint = if (isCameraStopped) Color(0xFF14181F) else Color.White,
                                    onClick = {
                                        SoundManager.playClickSound()
                                        isCameraStopped = !isCameraStopped
                                        onToggleCamera(!isCameraStopped)
                                    }
                                )
                                TelegramCallRoundButton(
                                    icon = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                                    label = if (isMuted) "Unmute" else "Mute",
                                    containerColor = if (isMuted) Color.White else Color.Black.copy(alpha = 0.40f),
                                    iconTint = if (isMuted) Color(0xFF14181F) else Color.White,
                                    onClick = {
                                        SoundManager.playClickSound()
                                        isMuted = !isMuted
                                        onToggleMute(isMuted)
                                    }
                                )
                                TelegramCallRoundButton(
                                    icon = Icons.Default.CallEnd,
                                    label = "End Call",
                                    containerColor = Color(0xFFF0192D),
                                    iconTint = Color.White,
                                    onClick = {
                                        SoundManager.playClickSound()
                                        onEndCall()
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    } else {
        // ==================== VOICE CALL SCREEN ====================
        val haloTransition = rememberInfiniteTransition(label = "voice_halo_pulse")
        val halo1Scale by haloTransition.animateFloat(
            initialValue = 1.0f,
            targetValue = 1.15f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "halo1_scale"
        )
        val halo1Alpha by haloTransition.animateFloat(
            initialValue = 0.34f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "halo1_alpha"
        )
        val halo2Scale by haloTransition.animateFloat(
            initialValue = 1.03f,
            targetValue = 1.27f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, delayMillis = 280, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "halo2_scale"
        )
        val halo2Alpha by haloTransition.animateFloat(
            initialValue = 0.24f,
            targetValue = 0f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 1600, delayMillis = 280, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "halo2_alpha"
        )

        val isHaloActive = callStatus == "calling" || callStatus == "ringing" || callStatus == "connecting"

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        colors = listOf(
                            cTop.copy(alpha = 0.92f + 0.08f * shiftPhase),
                            cMid,
                            cBot
                        )
                    )
                )
        ) {
            // Top-left minimize icon (24dp)
            IconButton(
                onClick = onMinimize,
                modifier = Modifier
                    .align(Alignment.TopStart)
                    .statusBarsPadding()
                    .padding(top = 12.dp, start = 12.dp)
                    .size(44.dp)
                    .bounceClick()
            ) {
                Icon(
                    imageVector = Icons.Default.CloseFullscreen,
                    contentDescription = "Minimize",
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }

            // Upgrade Voice -> Video Invite Banner (when peer asks to switch to video)
            AnimatedVisibility(
                visible = incomingVideoUpgradeRequest,
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 64.dp, start = 20.dp, end = 20.dp)
            ) {
                Surface(
                    color = Color.Black.copy(alpha = 0.55f),
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.25f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Default.Videocam, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                        Text(
                            text = "$displayTitle wants to switch to video",
                            color = Color.White,
                            fontSize = 13.sp,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { onRespondVideoUpgrade(false) }) {
                            Text("Decline", color = Color(0xFFFF8A80), fontSize = 12.sp)
                        }
                        Button(
                            onClick = { onRespondVideoUpgrade(true) },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF34C759)),
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                        ) {
                            Text("Accept", color = Color.White, fontSize = 12.sp)
                        }
                    }
                }
            }

            // Centre: 144dp avatar + two pulsing white halo rings (1.15x, 1.27x) + 24sp Semibold name + 16sp status
            Column(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(bottom = 86.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier.size(196.dp)
                ) {
                    if (isHaloActive) {
                        Box(
                            modifier = Modifier
                                .size(144.dp)
                                .graphicsLayer {
                                    scaleX = halo2Scale
                                    scaleY = halo2Scale
                                    alpha = halo2Alpha
                                }
                                .background(Color.White, CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .size(144.dp)
                                .graphicsLayer {
                                    scaleX = halo1Scale
                                    scaleY = halo1Scale
                                    alpha = halo1Alpha
                                }
                                .background(Color.White, CircleShape)
                        )
                    }

                    CallAvatarImage(url = resolvedAvatar, fallbackName = displayTitle, sizeDp = 144)
                }

                Spacer(modifier = Modifier.height(24.dp))

                Text(
                    text = displayTitle,
                    color = Color.White,
                    fontSize = 24.sp,
                    fontWeight = FontWeight.SemiBold,
                    textAlign = TextAlign.Center,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 24.dp)
                )

                Spacer(modifier = Modifier.height(6.dp))

                Text(
                    text = if (isWeakNetwork) "Weak connection • $statusText" else statusText,
                    color = Color.White.copy(alpha = 0.80f),
                    fontSize = 16.sp,
                    fontWeight = FontWeight.Normal
                )
            }

            // Bottom Row of four 55dp round buttons, centred 74dp above bottom
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(bottom = 74.dp, start = 20.dp, end = 20.dp)
            ) {
                if (callStatus == "ringing" && !isOutgoing) {
                    IncomingAcceptDeclineRow(onAccept = onAcceptCall, onDecline = onDeclineCall)
                } else {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.Top
                    ) {
                        val speakerLabel = when (audioRoute) {
                            CallAudioRoute.SPEAKER -> "Speaker"
                            CallAudioRoute.BLUETOOTH -> "Bluetooth"
                            CallAudioRoute.EARPIECE -> "Earpiece"
                        }
                        TelegramCallRoundButton(
                            icon = audioRouteIcon(audioRoute),
                            label = speakerLabel,
                            containerColor = if (audioRoute == CallAudioRoute.EARPIECE) Color.White.copy(alpha = 0.25f) else Color.White,
                            iconTint = if (audioRoute == CallAudioRoute.EARPIECE) Color.White else Color(0xFF2E96E0),
                            onClick = {
                                SoundManager.playClickSound()
                                val next = nextAudioRoute(context, audioRoute)
                                audioRoute = next
                                onChangeAudioRoute(next)
                            }
                        )
                        TelegramCallRoundButton(
                            icon = Icons.Default.VideocamOff,
                            label = "Start Video",
                            containerColor = Color.White,
                            iconTint = Color(0xFF2E96E0),
                            onClick = {
                                SoundManager.playClickSound()
                                onRequestVideoUpgrade()
                            }
                        )
                        TelegramCallRoundButton(
                            icon = if (isMuted) Icons.Default.MicOff else Icons.Default.Mic,
                            label = if (isMuted) "Unmute" else "Mute",
                            containerColor = if (isMuted) Color.White else Color.White.copy(alpha = 0.25f),
                            iconTint = if (isMuted) Color(0xFF2E96E0) else Color.White,
                            onClick = {
                                SoundManager.playClickSound()
                                isMuted = !isMuted
                                onToggleMute(isMuted)
                            }
                        )
                        TelegramCallRoundButton(
                            icon = Icons.Default.CallEnd,
                            label = "End Call",
                            containerColor = Color(0xFFF0192D),
                            iconTint = Color.White,
                            onClick = {
                                SoundManager.playClickSound()
                                onEndCall()
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun IncomingAcceptDeclineRow(
    onAccept: () -> Unit,
    onDecline: () -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically
    ) {
        TelegramCallRoundButton(
            icon = Icons.Default.CallEnd,
            label = "Decline",
            containerColor = Color(0xFFF0192D),
            iconTint = Color.White,
            buttonSizeDp = 64,
            onClick = {
                SoundManager.playClickSound()
                onDecline()
            }
        )
        TelegramCallRoundButton(
            icon = Icons.Default.Call,
            label = "Accept",
            containerColor = Color(0xFF34C759),
            iconTint = Color.White,
            buttonSizeDp = 64,
            onClick = {
                SoundManager.playClickSound()
                onAccept()
            }
        )
    }
}

@Composable
private fun TelegramCallRoundButton(
    icon: ImageVector,
    label: String,
    containerColor: Color,
    iconTint: Color,
    buttonSizeDp: Int = 55,
    onClick: () -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.widthIn(min = 66.dp)
    ) {
        Box(
            modifier = Modifier
                .size(buttonSizeDp.dp)
                .clip(CircleShape)
                .background(containerColor)
                .bounceClick(pressedScale = 0.92f)
                .clickable(onClick = onClick),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = iconTint,
                modifier = Modifier.size((buttonSizeDp * 0.48f).dp)
            )
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            color = Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun CallAvatarImage(
    url: String,
    fallbackName: String,
    sizeDp: Int
) {
    val initials = remember(fallbackName) {
        fallbackName.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.take(2)
            .joinToString("") { it.first().uppercaseChar().toString() }
            .ifBlank { "SI" }
    }
    Box(
        modifier = Modifier
            .size(sizeDp.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center
    ) {
        if (url.isNotBlank()) {
            AsyncImage(
                model = url,
                contentDescription = fallbackName,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().clip(CircleShape)
            )
        } else {
            Text(
                text = initials,
                color = Color.White,
                fontSize = (sizeDp * 0.30f).sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

@Composable
private fun CameraXPreviewSurface(
    useFrontCamera: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    AndroidView(
        factory = { ctx ->
            PreviewView(ctx).apply {
                scaleType = PreviewView.ScaleType.FILL_CENTER
            }
        },
        update = { previewView ->
            val future = ProcessCameraProvider.getInstance(context)
            future.addListener({
                runCatching {
                    val provider = future.get()
                    val preview = Preview.Builder().build().also {
                        it.setSurfaceProvider(previewView.surfaceProvider)
                    }
                    val selector = if (useFrontCamera) {
                        CameraSelector.DEFAULT_FRONT_CAMERA
                    } else {
                        CameraSelector.DEFAULT_BACK_CAMERA
                    }
                    provider.unbindAll()
                    provider.bindToLifecycle(lifecycleOwner, selector, preview)
                }
            }, ContextCompat.getMainExecutor(context))
        },
        modifier = modifier
    )
}

/**
 * Slim top bar shown when a call is minimized: "Return to call • mm:ss".
 */
@Composable
fun SlimReturnToCallBar(
    peerName: String,
    elapsedSeconds: Int,
    onReturnClick: () -> Unit,
    onEndClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val timeText = String.format(java.util.Locale.US, "%02d:%02d", elapsedSeconds / 60, elapsedSeconds % 60)
    Surface(
        color = Color(0xFF1E8449),
        shadowElevation = 6.dp,
        modifier = modifier
            .fillMaxWidth()
            .clickable { onReturnClick() }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(Icons.Default.Call, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                Text(
                    text = "Return to call • ${peerName.ifBlank { "Active Call" }} • $timeText",
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "End",
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color(0xFFF0192D))
                    .clickable { onEndClick() }
                    .padding(horizontal = 10.dp, vertical = 3.dp)
            )
        }
    }
}

private fun nextAudioRoute(context: android.content.Context, current: CallAudioRoute): CallAudioRoute {
    val hasBt = CallAudioRouter.isBluetoothAvailable(context)
    return when (current) {
        CallAudioRoute.EARPIECE -> CallAudioRoute.SPEAKER
        CallAudioRoute.SPEAKER -> if (hasBt) CallAudioRoute.BLUETOOTH else CallAudioRoute.EARPIECE
        CallAudioRoute.BLUETOOTH -> CallAudioRoute.EARPIECE
    }
}

private fun audioRouteIcon(route: CallAudioRoute): ImageVector {
    return when (route) {
        CallAudioRoute.SPEAKER -> Icons.Default.VolumeUp
        CallAudioRoute.BLUETOOTH -> Icons.Default.BluetoothAudio
        CallAudioRoute.EARPIECE -> Icons.Default.PhoneInTalk
    }
}
