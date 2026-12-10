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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.components.SocialIndiaAnimatedLogo
import com.example.ui.components.SocialIndiaBrandDots
import com.example.utils.SoundManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

@Composable
fun SplashScreen(onSplashFinished: () -> Unit) {
    val context = LocalContext.current
    var startAnimation by remember { mutableStateOf(false) }

    val infiniteTransition = rememberInfiniteTransition(label = "splash_2027_loop")
    val ringRotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 4800, easing = LinearEasing)
        ),
        label = "ring_rotation"
    )
    val particlePhase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 2200, easing = LinearEasing)
        ),
        label = "particle_phase"
    )

    // Snappy spring scale entrance for high-professional logo + 2027 badge
    val logoScale by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0.56f,
        animationSpec = spring(
            dampingRatio = 0.58f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "logo_scale"
    )

    val badgeScale by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0.68f,
        animationSpec = spring(
            dampingRatio = 0.55f,
            stiffness = Spring.StiffnessMedium
        ),
        label = "badge_2027_scale"
    )

    // Smooth fast alpha fade-in
    val logoAlpha by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = tween(durationMillis = 360, easing = FastOutSlowInEasing),
        label = "logo_alpha"
    )

    val textAlpha by animateFloatAsState(
        targetValue = if (startAnimation) 1f else 0f,
        animationSpec = tween(durationMillis = 380, delayMillis = 120, easing = FastOutSlowInEasing),
        label = "text_alpha"
    )

    val taglineOffsetY by animateFloatAsState(
        targetValue = if (startAnimation) 0f else 14f,
        animationSpec = spring(
            dampingRatio = 0.72f,
            stiffness = Spring.StiffnessMediumLow
        ),
        label = "tagline_offset"
    )

    LaunchedEffect(Unit) {
        val appContext = context.applicationContext
        try {
            SoundManager.playSplashSound(context)
        } catch (_: Exception) {}
        startAnimation = true

        // Pre-warm Media3 SimpleCache, Coil ImageLoader, and Firestore top posts before Home Feed appears
        kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + kotlinx.coroutines.Dispatchers.IO).launch {
            try {
                com.example.utils.MediaPreloadManager.warmUp(appContext)
                if (com.example.model.RepositoryManager.isInitialized()) {
                    com.example.model.RepositoryManager.postRepository.prewarmInitialFeed(appContext, limit = 10L)
                } else {
                    com.google.firebase.firestore.FirebaseFirestore.getInstance()
                        .collection("posts")
                        .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                        .limit(10)
                        .get()
                }
            } catch (_: Exception) {}
        }

        delay(1050)
        onSplashFinished()
    }

    val celebrationColors = remember {
        listOf(
            Color(0xFFEE1D52),
            Color(0xFFFF9933),
            Color(0xFF0095F6),
            Color(0xFF10B981),
            Color(0xFF8B5CF6),
            Color(0xFFF59E0B)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        Color(0xFFFFFFFF),
                        Color(0xFFFAF8FF),
                        Color(0xFFFFFFFF)
                    )
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        // High-FPS Festive 2027 Sparkle & Shimmer Ring Backdrop on Clean White Theme
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = size.width / 2f
            val cy = size.height * 0.44f
            val baseRadius = size.minDimension * 0.25f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Color(0xFFEE1D52).copy(alpha = 0.08f),
                        Color(0xFFFF9933).copy(alpha = 0.05f),
                        Color.Transparent
                    ),
                    center = Offset(cx, cy),
                    radius = baseRadius * 2.1f
                ),
                radius = baseRadius * 2.1f,
                center = Offset(cx, cy)
            )

            // Festive 2027 Sparkle Confetti Dots Orbiting Gently
            for (i in 0 until 18) {
                val angle = (i * (360f / 18f) + ringRotation * (if (i % 2 == 0) 0.35f else -0.25f)) * (PI / 180.0)
                val dist = baseRadius * (0.92f + ((i % 4) * 0.36f)) + (sin((particlePhase * 2 * PI) + i).toFloat() * 10f)
                val px = cx + (cos(angle) * dist).toFloat()
                val py = cy + (sin(angle) * dist).toFloat()
                val c = celebrationColors[i % celebrationColors.size]
                val dotRadius = if (i % 3 == 0) 5.5f else 3.5f
                drawCircle(
                    color = c.copy(alpha = 0.55f * logoAlpha),
                    radius = dotRadius,
                    center = Offset(px, py)
                )
            }
        }

        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
        ) {
            // Animated 2027 Grand Celebration Pill above Logo
            Surface(
                shape = RoundedCornerShape(50),
                color = Color(0xFFFFF1F5),
                border = BorderStroke(
                    1.2.dp,
                    Brush.horizontalGradient(
                        listOf(Color(0xFFEE1D52), Color(0xFFFF9933), Color(0xFF6366F1))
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
                    color = Color(0xFFDC2626),
                    fontSize = 11.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = 1.4.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // High-Professional Official Logo with Shimmering 2027 Orbital Halo
            Box(
                contentAlignment = Alignment.Center,
                modifier = Modifier
                    .size(152.dp)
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
                                Color(0xFFEE1D52),
                                Color(0xFFFF9933),
                                Color(0xFF10B981),
                                Color(0xFF0095F6),
                                Color(0xFFEE1D52)
                            )
                        ),
                        radius = size.minDimension * 0.48f,
                        style = Stroke(width = 5f)
                    )
                }
                SocialIndiaAnimatedLogo(
                    size = 116.dp,
                    showGlow = true,
                    isAnimated = true
                )
            }

            Spacer(modifier = Modifier.height(22.dp))

            // Bold Gradient 2027 Year Celebration Reveal
            Text(
                text = "2027",
                style = TextStyle(
                    brush = Brush.linearGradient(
                        colors = listOf(
                            Color(0xFFEE1D52),
                            Color(0xFFFF9933),
                            Color(0xFF6366F1)
                        )
                    ),
                    fontSize = 38.sp,
                    fontWeight = FontWeight.Black,
                    letterSpacing = 4.sp
                ),
                modifier = Modifier
                    .graphicsLayer {
                        scaleX = badgeScale
                        scaleY = badgeScale
                    }
                    .alpha(textAlpha)
            )

            Spacer(modifier = Modifier.height(4.dp))

            // App Name on Crisp White Home-Matching Surface
            Text(
                text = "Social India",
                color = Color(0xFF0F172A),
                fontSize = 32.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.5.sp,
                modifier = Modifier.alpha(textAlpha)
            )

            Spacer(modifier = Modifier.height(8.dp))

            Text(
                text = "Connect • Share • Earn Bonus in 2027",
                color = Color(0xFF475569),
                fontSize = 14.5.sp,
                fontWeight = FontWeight.SemiBold,
                letterSpacing = 0.4.sp,
                modifier = Modifier
                    .graphicsLayer {
                        translationY = taglineOffsetY
                    }
                    .alpha(textAlpha)
            )

            Spacer(modifier = Modifier.height(30.dp))

            // Pulsing Brand Loader Dots
            Box(
                modifier = Modifier.alpha(textAlpha)
            ) {
                SocialIndiaBrandDots(
                    dotSize = 7.dp,
                    spacing = 8.dp
                )
            }
        }

        // Bottom Footer Badge
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 32.dp)
                .alpha(textAlpha)
        ) {
            Text(
                text = "MADE IN INDIA • 1 JAN CREATOR BONUS",
                color = Color(0xFF64748B),
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.6.sp
            )
        }
    }
}
