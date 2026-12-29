package com.example.ui

import androidx.compose.animation.core.*
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.SocialIndiaAnimatedLogo
import com.example.ui.components.SocialIndiaBrandDots
import com.example.ui.theme.BrandPrimary
import com.example.ui.theme.BrandSecondary
import com.example.ui.theme.DisplayFontFamily
import com.example.ui.theme.DarkBackground
import com.example.ui.theme.DarkOnBackground
import com.example.ui.theme.DarkOnSurfaceVariant
import com.example.ui.theme.SocialIndiaBlue
import com.example.utils.DevicePerformanceManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SplashScreen(onSplashFinished: () -> Unit) {
    val context = LocalContext.current
    val isLowPower = remember(context) { DevicePerformanceManager.isConstrained(context) }
    var startAnimation by remember { mutableStateOf(false) }

    val ringRotation: Float
    val particlePhase: Float
    if (isLowPower) {
        // Low-RAM smooth mode: zero continuous infinite canvas loop during cold launch
        ringRotation = 0f
        particlePhase = 0f
    } else {
        val infiniteTransition = rememberInfiniteTransition(label = "splash_obsidian_loop")
        ringRotation = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 5200, easing = LinearEasing)
            ),
            label = "ring_rotation"
        ).value
        particlePhase = infiniteTransition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 2400, easing = LinearEasing)
            ),
            label = "particle_phase"
        ).value
    }

    val logoScale by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0.72f,
        animationSpec = spring(
            dampingRatio = 0.68f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "logo_scale"
    )

    val badgeScale by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0.84f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "badge_scale"
    )

    val logoAlpha by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = tween(durationMillis = 300, easing = FastOutSlowInEasing),
        label = "logo_alpha"
    )

    val textAlpha by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = tween(durationMillis = 340, delayMillis = 90, easing = FastOutSlowInEasing),
        label = "text_alpha"
    )

    val taglineOffsetY by animateFloatAsState(
        targetValue = if (startAnimation) 0f else 12f,
        animationSpec = spring(
            dampingRatio = 0.78f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "tagline_offset"
    )

    LaunchedEffect(Unit) {
        val appContext = context.applicationContext
        startAnimation = true

        // Pre-warm Media3 SimpleCache, Coil ImageLoader, and Firestore top posts before Home Feed appears
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                com.example.utils.MediaPreloadManager.warmUp(appContext)
                if (com.example.model.RepositoryManager.isInitialized()) {
                    com.example.model.RepositoryManager.postRepository.prewarmInitialFeed(
                        appContext,
                        limit = if (isLowPower) 6L else 10L
                    )
                } else {
                    com.google.firebase.firestore.FirebaseFirestore.getInstance()
                        .collection("posts")
                        .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(if (isLowPower) 6L else 10L)
                        .get()
                }
            } catch (_: Exception) {}
        }

        delay(if (isLowPower) 720L else 950L)
        onSplashFinished()
    }

    val celebrationColors = remember {
        listOf(
            SocialIndiaBlue,
            BrandPrimary,
            BrandSecondary,
            Color(0xFF5E5CE6),
            Color(0xFF30D158)
        )
    }

    val isSplashLight = androidx.compose.material3.MaterialTheme.colorScheme.background.let {
        (0.299f * it.red + 0.587f * it.green + 0.114f * it.blue) > 0.5f
    }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .testTag("splash_screen_root")
            .background(
                Brush.verticalGradient(
                    colors = if (isSplashLight) {
                        listOf(
                            Color(0xFFFFFFFF),
                            Color(0xFFF5F7FB),
                            Color(0xFFEDF1F7)
                        )
                    } else {
                        listOf(
                            Color(0xFF070A12),
                            DarkBackground,
                            Color(0xFF0B0D16)
                        )
                    }
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // Subtle radial glow + lightweight ambient shimmer dots
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height * 0.44f
            val baseRadius = size.minDimension * 0.28f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        SocialIndiaBlue.copy(alpha = if (isSplashLight) 0.1f else 0.14f),
                        BrandPrimary.copy(alpha = if (isSplashLight) 0.06f else 0.08f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = baseRadius * 2.15f
                ),
                radius = baseRadius * 2.15f,
                center = Offset(cx, cy)
            )

            if (!isLowPower) {
                val dotCount = 12
                for (i in 0 until dotCount) {
                    val angle = (i * (360f / dotCount) + ringRotation * (if (i % 2 == 0) 0.28f else -0.2f)) * (PI / 180.0)
                    val dist = baseRadius * (0.98f + ((i % 3) * 0.34f)) + (sin((particlePhase * 2 * PI) + i).toFloat() * 7f)
                    val px = cx + (cos(angle) * dist).toFloat()
                    val py = cy + (sin(angle) * dist).toFloat()
                    val c = celebrationColors[i % celebrationColors.size]
                    drawCircle(
                        color = c.copy(alpha = (if (isSplashLight) 0.26f else 0.38f) * logoAlpha),
                        radius = if (i % 3 == 0) 4.2f else 2.6f,
                        center = Offset(px, py)
                    )
                }
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .statusBarsPadding()
                .navigationBarsPadding()
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = if (isSplashLight) Color.Black.copy(alpha = 0.05f) else Color.White.copy(alpha = 0.07f),
                border = BorderStroke(
                    1.dp,
                    Brush.horizontalGradient(
                        listOf(
                            SocialIndiaBlue.copy(alpha = 0.55f),
                            BrandPrimary.copy(alpha = 0.55f),
                            BrandSecondary.copy(alpha = 0.55f)
                        )
                    )
                ),
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                    }
                    .alpha(logoAlpha)
            ) {
                Text(
                    text = "✨ NEW YEAR 2027 EDITION ✨",
                    color = if (isSplashLight) Color(0xFF0F172A) else Color(0xFFF5F5F7),
                    fontSize = 11.sp,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 1.2.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(26.dp))

            // Glossy dark squircle emblem container matching the launcher icon
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(144.dp)
                    .graphicsLayer {
                        scaleX = logoScale
                        scaleY = logoScale
                    }
                    .alpha(logoAlpha)
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer { rotationZ = ringRotation }
                ) {
                    drawCircle(
                        brush = Brush.sweepGradient(
                            colors = listOf(
                                SocialIndiaBlue,
                                BrandPrimary,
                                BrandSecondary,
                                Color(0xFF5E5CE6),
                                SocialIndiaBlue
                            )
                        ),
                        radius = size.minDimension * 0.485f,
                        style = Stroke(width = 3.5f)
                    )
                }
                Surface(
                    shape = RoundedCornerShape(30.dp),
                    color = Color(0xFF070A12),
                    border = BorderStroke(1.dp, Color.White.copy(alpha = 0.14f)),
                    shadowElevation = if (isLowPower) 4.dp else 18.dp,
                    modifier = Modifier.size(112.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        SocialIndiaAnimatedLogo(
                            size = 96.dp,
                            showGlow = !isLowPower,
                            isAnimated = !isLowPower
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Text(
                text = "2027",
                style = TextStyle(
                    fontFamily = DisplayFontFamily,
                    brush = Brush.linearGradient(
                        colors = listOf(
                            SocialIndiaBlue,
                            BrandPrimary,
                            BrandSecondary
                        )
                    ),
                    fontSize = 36.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 3.5.sp
                ),
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                    }
                    .alpha(textAlpha)
            )

            Spacer(modifier = Modifier.height(4.dp))

            Text(
                text = "Social India",
                fontFamily = DisplayFontFamily,
                color = if (isSplashLight) Color(0xFF0F172A) else DarkOnBackground,
                fontSize = 31.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = (-0.5).sp,
                modifier = Modifier.alpha(textAlpha)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = if (isLowPower) "Lite Smooth Engine Active" else "Connect • Share • Earn Bonus in 2027",
                color = if (isSplashLight) Color(0xFF475569) else DarkOnSurfaceVariant,
                fontSize = 13.5.sp,
                fontWeight = FontWeight.Medium,
                letterSpacing = 0.2.sp,
                modifier = Modifier
                    .graphicsLayer {
                        translationY = taglineOffsetY
                    }
                    .alpha(textAlpha)
            )

            Spacer(modifier = Modifier.height(30.dp))

            Box(modifier = Modifier.alpha(textAlpha)) {
                SocialIndiaBrandDots(
                    dotSize = 6.dp,
                    spacing = 8.dp
                )
            }
        }

        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 28.dp)
                .alpha(textAlpha)
        ) {
            Text(
                text = "MADE IN INDIA • OBSIDIAN EDITION",
                color = DarkOnSurfaceVariant.copy(alpha = 0.72f),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 1.6.sp
            )
        }
    }
}
