package com.example.ui.security

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.camera.core.CameraSelector
import androidx.camera.core.ExperimentalGetImage
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.Preview
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.camera.view.PreviewView
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetectorOptions
import java.util.concurrent.Executors
import kotlin.math.abs
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.auth.MultiAccountManager
import com.example.model.RepositoryManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.*

enum class KycStep {
    STATUS_OVERVIEW,
    INSTRUCTIONS_CONSENT,
    LIVENESS_CAMERA,
    PROCESSING,
    RESULT_SUCCESS,
    RESULT_FAILED
}

enum class HumanVerdict {
    IN_PROGRESS,
    HUMAN_CONFIRMED,
    SUSPECTED_BOT_OR_STATIC
}

data class LivenessSignals(
    val faceDetectedFrames: Int = 0,
    val blinkCount: Int = 0,
    val turnedLeft: Boolean = false,
    val turnedRight: Boolean = false,
    val smiledOrMoved: Boolean = false,
    val uniqueTrackingIds: Int = 0,
    val yawVariance: Float = 0f,
    val eyeVariance: Float = 0f,
    val elapsedSeconds: Int = 0
)

data class LivenessEvaluation(
    val verdict: HumanVerdict,
    val confidenceScore: Int,
    val completedSteps: Int,
    val reason: String
)

object KycLivenessEvaluator {
    fun evaluateHumanVsBot(signals: LivenessSignals): LivenessEvaluation {
        var score = 0
        var steps = 0
        if (signals.faceDetectedFrames >= 3) {
            score += 25
            steps++
        }
        if (signals.blinkCount >= 1) {
            score += 25
            steps++
        }
        if (signals.turnedLeft) {
            score += 22
            steps++
        }
        if (signals.turnedRight) {
            score += 22
            steps++
        }
        if (signals.smiledOrMoved || signals.yawVariance >= 14f) {
            score += 6
        }
        val finalScore = score.coerceIn(0, 99)

        val allChallengesPassed =
            signals.faceDetectedFrames >= 3 &&
                signals.blinkCount >= 1 &&
                signals.turnedLeft &&
                signals.turnedRight &&
                (signals.yawVariance >= 12f || signals.eyeVariance >= 0.18f)

        if (allChallengesPassed) {
            return LivenessEvaluation(
                verdict = HumanVerdict.HUMAN_CONFIRMED,
                confidenceScore = finalScore.coerceAtLeast(88),
                completedSteps = 4,
                reason = "Live human facial depth, eye blink & 3D head movement verified ($finalScore%)."
            )
        }

        val isStaticOrBotTimeout =
            signals.elapsedSeconds >= 24 && !allChallengesPassed
        val isFlatPhotoSpoof =
            signals.faceDetectedFrames >= 18 &&
                signals.yawVariance < 3.0f &&
                signals.eyeVariance < 0.08f &&
                signals.elapsedSeconds >= 12

        if (isStaticOrBotTimeout || isFlatPhotoSpoof) {
            val detail = when {
                signals.faceDetectedFrames < 2 -> "No live face detected inside the ring. Check lighting and Retry Video KYC."
                signals.blinkCount == 0 -> "No natural eye blink detected (possible static photo or bot). Please blink naturally and Retry Video KYC."
                else -> "Incomplete 3D head movement (possible static photo or screen spoof). Please turn head left & right and Retry Video KYC."
            }
            return LivenessEvaluation(
                verdict = HumanVerdict.SUSPECTED_BOT_OR_STATIC,
                confidenceScore = finalScore.coerceAtMost(42),
                completedSteps = steps,
                reason = detail
            )
        }

        return LivenessEvaluation(
            verdict = HumanVerdict.IN_PROGRESS,
            confidenceScore = finalScore,
            completedSteps = steps,
            reason = "Follow prompts inside the circle..."
        )
    }

    /**
     * Builds the Firestore update map for completed Video KYC.
     * IMPORTANT SECURITY RULE: Video KYC confirms human liveness only and NEVER grants
     * a free Blue Tick ("isVerified" = true) or self-unsuspends a restricted account without payment/admin approval.
     */
    fun buildKycSubmissionUpdateMap(
        verificationReference: String,
        humanScore: Int,
        isAppealMode: Boolean,
        timestampMs: Long = System.currentTimeMillis()
    ): Map<String, Any> {
        val updates = mutableMapOf<String, Any>(
            "kycVideoVerified" to true,
            "kycHumanVerified" to true,
            "kycHumanConfidenceScore" to humanScore.coerceIn(1, 100),
            "kycCompletedAt" to timestampMs,
            "verificationReference" to verificationReference,
            "identityKycStatus" to "HUMAN_CONFIRMED"
        )
        if (isAppealMode) {
            updates["reviewStatus"] = "UNDER_REVIEW"
            updates["appealKycSubmittedAt"] = timestampMs
        }
        return updates
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun FaceKycScreen(
    isAppealMode: Boolean = false,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val coroutineScope = rememberCoroutineScope()

    val isDark by com.example.utils.ThemePreference.isDarkTheme.collectAsState()
    val bgColor = if (isDark) Color(0xFF0D0E12) else Color(0xFFFFFFFF)
    val cardBg = if (isDark) Color(0xFF16181F) else Color(0xFFF9FAFB)
    val textColor = if (isDark) Color(0xFFF3F4F6) else Color(0xFF111827)
    val subTextColor = if (isDark) Color(0xFF9CA3AF) else Color(0xFF6B7280)
    val borderColor = if (isDark) Color(0xFF262935) else Color(0xFFE5E7EB)

    val activeAccount by MultiAccountManager.activeAccount.collectAsState()
    val uid = activeAccount?.uid ?: RepositoryManager.getCurrentUserId()

    var currentStep by remember { mutableStateOf(KycStep.STATUS_OVERVIEW) }
    var currentStatus by remember { mutableStateOf("NOT_SET_UP") } // NOT_SET_UP, PENDING, VERIFIED, FAILED, REJECTED
    var verificationReference by remember { mutableStateOf("") }
    var verifiedAtDate by remember { mutableStateOf(0L) }
    var failureReason by remember { mutableStateOf("Low lighting or face movement detected.") }
    var hasCameraPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        )
    }

    // Interactive ML Kit Liveness State
    var livenessSubStep by remember { mutableStateOf(1) } // 1: Face Align, 2: Blink Eyes, 3: Turn Left, 4: Turn Right
    var livenessProgress by remember { mutableFloatStateOf(0f) }
    var liveHumanConfidence by remember { mutableIntStateOf(0) }
    var liveGuidanceMessage by remember { mutableStateOf("Center your live face inside the circle") }
    var livenessSessionKey by remember { mutableIntStateOf(0) }
    var showPermissionFallbackDialog by remember { mutableStateOf(false) }

    androidx.activity.compose.BackHandler(enabled = currentStep != KycStep.STATUS_OVERVIEW) {
        currentStep = KycStep.STATUS_OVERVIEW
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { granted ->
        hasCameraPermission = granted
        if (granted) {
            currentStep = KycStep.LIVENESS_CAMERA
        } else {
            showPermissionFallbackDialog = true
        }
    }

    if (showPermissionFallbackDialog) {
        AlertDialog(
            onDismissRequest = { showPermissionFallbackDialog = false },
            title = { Text("Camera Permission Required", fontWeight = FontWeight.Bold) },
            text = {
                Text("Video Selfie KYC requires front camera access to verify your identity and liveness. Please grant camera permission to continue.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showPermissionFallbackDialog = false
                        try {
                            val intent = android.content.Intent(
                                android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                                android.net.Uri.fromParts("package", context.packageName, null)
                            )
                            context.startActivity(intent)
                        } catch (_: Exception) {}
                    }
                ) {
                    Text("Open Settings")
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        showPermissionFallbackDialog = false
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                ) {
                    Text("Try Again")
                }
            }
        )
    }

    // Listen to real-time KYC status from Firestore for this UID
    DisposableEffect(uid) {
        var registration: com.google.firebase.firestore.ListenerRegistration? = null
        if (uid.isNotEmpty()) {
            try {
                registration = RepositoryManager.firestore.collection("users").document(uid)
                    .addSnapshotListener { snapshot, _ ->
                        if (snapshot != null && snapshot.exists()) {
                    val status = snapshot.getString("verificationStatus") ?: "NOT_SET_UP"
                            val isVerified = snapshot.getBoolean("isVerified") ?: false
                            val kycHumanVerified = snapshot.getBoolean("kycHumanVerified") ?: snapshot.getBoolean("kycVideoVerified") ?: false
                            val ref = snapshot.getString("verificationReference") ?: ""
                            val date = com.example.utils.coerceTimestampMillis(snapshot.get("verifiedAt")) ?: (com.example.utils.coerceTimestampMillis(snapshot.get("kycCompletedAt")) ?: 0L)

                            currentStatus = when {
                                isVerified -> "VERIFIED"
                                isAppealMode && snapshot.getString("reviewStatus").equals("UNDER_REVIEW", ignoreCase = true) -> "UNDER_REVIEW"
                                kycHumanVerified -> "HUMAN_KYC_PASSED"
                                status.equals("VERIFIED", ignoreCase = true) || status.equals("approved", ignoreCase = true) -> "HUMAN_KYC_PASSED"
                                else -> status.uppercase()
                            }
                            verificationReference = ref
                            verifiedAtDate = date
                        }
                    }
            } catch (_: Exception) {}
        }
        onDispose {
            registration?.remove()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Identity Verification",
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (currentStep == KycStep.STATUS_OVERVIEW) {
                            onBack()
                        } else {
                            currentStep = KycStep.STATUS_OVERVIEW
                        }
                    }) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = textColor
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = bgColor,
                    titleContentColor = textColor
                )
            )
        },
        containerColor = bgColor
    ) { paddingValues ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
        ) {
            when (currentStep) {
                KycStep.STATUS_OVERVIEW -> {
                    StatusOverviewView(
                        status = currentStatus,
                        verificationReference = verificationReference,
                        verifiedAt = verifiedAtDate,
                        failureReason = failureReason,
                        textColor = textColor,
                        subTextColor = subTextColor,
                        cardBg = cardBg,
                        borderColor = borderColor,
                        onStartKyc = {
                            currentStep = KycStep.INSTRUCTIONS_CONSENT
                        }
                    )
                }

                KycStep.INSTRUCTIONS_CONSENT -> {
                    InstructionsConsentView(
                        textColor = textColor,
                        subTextColor = subTextColor,
                        cardBg = cardBg,
                        borderColor = borderColor,
                        onProceed = {
                            if (hasCameraPermission) {
                                currentStep = KycStep.LIVENESS_CAMERA
                            } else {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        }
                    )
                }

                KycStep.LIVENESS_CAMERA -> {
                    LivenessCameraView(
                        sessionKey = livenessSessionKey,
                        livenessSubStep = livenessSubStep,
                        livenessProgress = livenessProgress,
                        humanConfidence = liveHumanConfidence,
                        liveGuidanceMessage = liveGuidanceMessage,
                        textColor = textColor,
                        subTextColor = subTextColor,
                        cardBg = cardBg,
                        onSignalsUpdated = { signals, eval ->
                            liveHumanConfidence = eval.confidenceScore
                            livenessSubStep = when {
                                signals.faceDetectedFrames < 3 -> 1
                                signals.blinkCount < 1 -> 2
                                !signals.turnedLeft -> 3
                                !signals.turnedRight -> 4
                                else -> 4
                            }
                            livenessProgress = (eval.completedSteps / 4f).coerceIn(0.08f, 1f)
                            liveGuidanceMessage = when {
                                signals.faceDetectedFrames < 1 -> "Look into the camera — no face detected yet"
                                signals.blinkCount < 1 -> "Live face locked! Now blink both eyes naturally"
                                !signals.turnedLeft -> "Blink confirmed ✓ Now slowly turn head Left"
                                !signals.turnedRight -> "Turn Left confirmed ✓ Now slowly turn head Right"
                                else -> "Human verified (${eval.confidenceScore}%) ✓ Completing scan..."
                            }

                            if (eval.verdict == HumanVerdict.HUMAN_CONFIRMED && currentStep == KycStep.LIVENESS_CAMERA) {
                                currentStep = KycStep.PROCESSING
                                coroutineScope.launch {
                                    delay(950)
                                    val newRef = "SI-KYC-" + UUID.randomUUID().toString().take(8).uppercase()
                                    try {
                                        val kycPayload = KycLivenessEvaluator.buildKycSubmissionUpdateMap(
                                            verificationReference = newRef,
                                            humanScore = eval.confidenceScore,
                                            isAppealMode = isAppealMode
                                        )
                                        if (uid.isNotBlank()) {
                                            RepositoryManager.firestore.collection("users").document(uid)
                                                .update(kycPayload)
                                        }
                                        verificationReference = newRef
                                        verifiedAtDate = System.currentTimeMillis()
                                        currentStatus = if (isAppealMode) "UNDER_REVIEW" else "HUMAN_KYC_PASSED"
                                        currentStep = KycStep.RESULT_SUCCESS
                                    } catch (e: Exception) {
                                        failureReason = e.localizedMessage ?: "Network error during verification upload."
                                        currentStep = KycStep.RESULT_FAILED
                                    }
                                }
                            } else if (eval.verdict == HumanVerdict.SUSPECTED_BOT_OR_STATIC && currentStep == KycStep.LIVENESS_CAMERA) {
                                failureReason = eval.reason
                                currentStep = KycStep.RESULT_FAILED
                            }
                        },
                        onCancel = {
                            currentStep = KycStep.STATUS_OVERVIEW
                        }
                    )
                }

                KycStep.PROCESSING -> {
                    ProcessingView(
                        textColor = textColor,
                        subTextColor = subTextColor
                    )
                }

                KycStep.RESULT_SUCCESS -> {
                    SuccessResultView(
                        verificationReference = verificationReference,
                        textColor = textColor,
                        subTextColor = subTextColor,
                        cardBg = cardBg,
                        borderColor = borderColor,
                        onDone = {
                            currentStep = KycStep.STATUS_OVERVIEW
                        }
                    )
                }

                KycStep.RESULT_FAILED -> {
                    FailedResultView(
                        reason = failureReason,
                        textColor = textColor,
                        subTextColor = subTextColor,
                        cardBg = cardBg,
                        borderColor = borderColor,
                    onRetry = {
                        livenessSessionKey++
                        livenessSubStep = 1
                        livenessProgress = 0f
                        liveHumanConfidence = 0
                        currentStep = KycStep.LIVENESS_CAMERA
                    },
                        onBack = {
                            currentStep = KycStep.STATUS_OVERVIEW
                        }
                    )
                }
            }
        }
    }
}

// -------------------------------------------------------------
// SUB-VIEWS
// -------------------------------------------------------------

@Composable
private fun StatusOverviewView(
    status: String,
    verificationReference: String,
    verifiedAt: Long,
    failureReason: String,
    textColor: Color,
    subTextColor: Color,
    cardBg: Color,
    borderColor: Color,
    onStartKyc: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(12.dp))

        // Big Status Icon Badge
        Box(
            modifier = Modifier
                .size(80.dp)
                .clip(CircleShape)
                .background(
                    when (status) {
                        "VERIFIED" -> Color(0xFF10B981).copy(alpha = 0.15f)
                        "PENDING", "UNDER_REVIEW" -> Color(0xFFF59E0B).copy(alpha = 0.15f)
                        "FAILED", "REJECTED" -> Color(0xFFEF4444).copy(alpha = 0.15f)
                        else -> Color(0xFFEE1D52).copy(alpha = 0.15f)
                    }
                )
                .border(
                    2.dp,
                    when (status) {
                        "VERIFIED" -> Color(0xFF10B981).copy(alpha = 0.4f)
                        "PENDING", "UNDER_REVIEW" -> Color(0xFFF59E0B).copy(alpha = 0.4f)
                        "FAILED", "REJECTED" -> Color(0xFFEF4444).copy(alpha = 0.4f)
                        else -> Color(0xFFEE1D52).copy(alpha = 0.4f)
                    },
                    CircleShape
                ),
            contentAlignment = Alignment.Center
        ) {
                Icon(
                    imageVector = when (status) {
                        "VERIFIED", "HUMAN_KYC_PASSED" -> Icons.Default.Verified
                        "PENDING", "UNDER_REVIEW" -> Icons.Outlined.HourglassTop
                        "FAILED", "REJECTED" -> Icons.Outlined.Cancel
                        else -> Icons.Outlined.Fingerprint
                    },
                    contentDescription = null,
                    tint = when (status) {
                        "VERIFIED" -> Color(0xFF10B981)
                        "HUMAN_KYC_PASSED" -> Color(0xFF38BDF8)
                        "PENDING", "UNDER_REVIEW" -> Color(0xFFF59E0B)
                        "FAILED", "REJECTED" -> Color(0xFFEF4444)
                        else -> Color(0xFFEE1D52)
                    },
                    modifier = Modifier.size(42.dp)
                )
        }

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = when (status) {
                "VERIFIED" -> "Identity & Blue Tick Verified"
                "HUMAN_KYC_PASSED" -> "Human Liveness Confirmed"
                "PENDING", "UNDER_REVIEW" -> "Appeal & KYC Under Review"
                "FAILED" -> "Verification Failed"
                "REJECTED" -> "Verification Rejected"
                else -> "Verify Your Identity"
            },
            fontWeight = FontWeight.ExtraBold,
            fontSize = 22.sp,
            color = textColor
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = when (status) {
                "VERIFIED" -> "Your authentic creator identity is confirmed on Social India. Your official Blue Tick badge and monetization payouts are active."
                "HUMAN_KYC_PASSED" -> "Your live human face check is confirmed (not a bot). Note: Official Blue Tick badge requires verified subscription payment & Social India verification."
                "PENDING", "UNDER_REVIEW" -> "Your human video KYC & appeal are under compliance review. You can also retry Video KYC below if needed."
                "FAILED", "REJECTED" -> "Your previous verification attempt could not be completed: $failureReason"
                else -> "Complete a live Social India Video Selfie scan to prove you are a real human. (Blue Tick badge is unlocked separately via verified plan payment.)"
            },
            fontSize = 13.sp,
            color = subTextColor,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp
        )

        Spacer(modifier = Modifier.height(28.dp))

        // Status Card
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = cardBg,
            border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Verification Status", fontSize = 13.sp, color = subTextColor)
                    Surface(
                        color = when (status) {
                            "VERIFIED" -> Color(0xFF10B981).copy(alpha = 0.15f)
                            "PENDING", "UNDER_REVIEW" -> Color(0xFFF59E0B).copy(alpha = 0.15f)
                            "FAILED", "REJECTED" -> Color(0xFFEF4444).copy(alpha = 0.15f)
                            else -> Color(0xFF6B7280).copy(alpha = 0.15f)
                        },
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Text(
                            text = status.replace("_", " "),
                            fontWeight = FontWeight.Bold,
                            fontSize = 11.sp,
                            color = when (status) {
                                "VERIFIED" -> Color(0xFF10B981)
                                "PENDING", "UNDER_REVIEW" -> Color(0xFFF59E0B)
                                "FAILED", "REJECTED" -> Color(0xFFEF4444)
                                else -> subTextColor
                            },
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }

                if (verificationReference.isNotEmpty()) {
                    HorizontalDivider(color = borderColor)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Reference ID", fontSize = 13.sp, color = subTextColor)
                        Text(verificationReference, fontSize = 12.sp, fontWeight = FontWeight.Bold, color = textColor)
                    }
                }

                if (verifiedAt > 0L) {
                    HorizontalDivider(color = borderColor)
                    val sdf = SimpleDateFormat("dd MMM yyyy", Locale.getDefault())
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text("Verified Date", fontSize = 13.sp, color = subTextColor)
                        Text(sdf.format(Date(verifiedAt)), fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = textColor)
                    }
                }

                HorizontalDivider(color = borderColor)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Security Level", fontSize = 13.sp, color = subTextColor)
                    Text("Tier 2 • Liveness Verified", fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = Color(0xFFEE1D52))
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        // Benefits or Action Button — Always allow Retry Video KYC if not officially Blue Tick VERIFIED
        if (status != "VERIFIED") {
            Button(
                onClick = onStartKyc,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52))
            ) {
                Icon(
                    imageVector = Icons.Outlined.Face,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (status == "FAILED" || status == "REJECTED" || status == "UNDER_REVIEW" || status == "PENDING" || status == "HUMAN_KYC_PASSED") {
                        "Retry Video KYC"
                    } else {
                        "Start Video KYC"
                    },
                    fontWeight = FontWeight.Bold,
                    fontSize = 15.sp
                )
            }
        }
    }
}

@Composable
private fun InstructionsConsentView(
    textColor: Color,
    subTextColor: Color,
    cardBg: Color,
    borderColor: Color,
    onProceed: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(
                text = "Verification Instructions",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 20.sp,
                color = textColor
            )

            Spacer(modifier = Modifier.height(6.dp))

            Text(
                text = "Follow these simple steps for quick verification:",
                fontSize = 13.sp,
                color = subTextColor
            )

            Spacer(modifier = Modifier.height(24.dp))

            // 3 Instruction Cards
            InstructionRow(
                icon = Icons.Outlined.LightMode,
                title = "Good Lighting",
                desc = "Ensure your face is clearly lit without harsh shadows or backlights.",
                cardBg = cardBg,
                borderColor = borderColor,
                textColor = textColor,
                subTextColor = subTextColor
            )

            Spacer(modifier = Modifier.height(12.dp))

            InstructionRow(
                icon = Icons.Outlined.Face,
                title = "Clear Face Visibility",
                desc = "Remove sunglasses, hats, or face coverings before scanning.",
                cardBg = cardBg,
                borderColor = borderColor,
                textColor = textColor,
                subTextColor = subTextColor
            )

            Spacer(modifier = Modifier.height(12.dp))

            InstructionRow(
                icon = Icons.Outlined.RemoveRedEye,
                title = "Liveness Challenge",
                desc = "You will be prompted to hold still and blink your eyes to verify liveness.",
                cardBg = cardBg,
                borderColor = borderColor,
                textColor = textColor,
                subTextColor = subTextColor
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Privacy & Retention Policy Box
            Surface(
                color = cardBg,
                shape = RoundedCornerShape(12.dp),
                border = androidx.compose.foundation.BorderStroke(1.dp, borderColor),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = Color(0xFF10B981),
                        modifier = Modifier.size(20.dp)
                    )
                    Column {
                        Text(
                            text = "Privacy & Retention Policy",
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            color = textColor
                        )
                        Spacer(modifier = Modifier.height(2.dp))
                        Text(
                            text = "We never store raw biometric face photos or video templates in our database. Processing runs through device-secure liveness validation and only the verified reference token is recorded.",
                            fontSize = 11.sp,
                            color = subTextColor,
                            lineHeight = 15.sp
                        )
                    }
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))

        Button(
            onClick = onProceed,
            modifier = Modifier
                .fillMaxWidth()
                .height(50.dp),
            shape = RoundedCornerShape(14.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52))
        ) {
            Text("I Agree & Continue", fontWeight = FontWeight.Bold, fontSize = 15.sp)
        }
    }
}

@Composable
private fun InstructionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    desc: String,
    cardBg: Color,
    borderColor: Color,
    textColor: Color,
    subTextColor: Color
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = cardBg,
        border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(42.dp)
                    .clip(CircleShape)
                    .background(Color(0xFFEE1D52).copy(alpha = 0.12f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color(0xFFEE1D52), modifier = Modifier.size(22.dp))
            }
            Column {
                Text(title, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = textColor)
                Text(desc, fontSize = 12.sp, color = subTextColor, lineHeight = 16.sp)
            }
        }
    }
}

@androidx.annotation.OptIn(ExperimentalGetImage::class)
@Composable
private fun LivenessCameraView(
    sessionKey: Int,
    livenessSubStep: Int,
    livenessProgress: Float,
    humanConfidence: Int,
    liveGuidanceMessage: String,
    textColor: Color,
    subTextColor: Color,
    cardBg: Color,
    onSignalsUpdated: (LivenessSignals, LivenessEvaluation) -> Unit,
    onCancel: () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    val analysisExecutor = remember(sessionKey) { Executors.newSingleThreadExecutor() }
    val faceDetector = remember(sessionKey) {
        val opts = FaceDetectorOptions.Builder()
            .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
            .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
            .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
            .enableTracking()
            .build()
        FaceDetection.getClient(opts)
    }

    var signalsState by remember(sessionKey) { mutableStateOf(LivenessSignals()) }
    var elapsedSeconds by remember(sessionKey) { mutableIntStateOf(0) }
    var blinkLowSeen by remember(sessionKey) { mutableStateOf(false) }
    var minYawSeen by remember(sessionKey) { mutableFloatStateOf(0f) }
    var maxYawSeen by remember(sessionKey) { mutableFloatStateOf(0f) }
    var minEyeOpenSeen by remember(sessionKey) { mutableFloatStateOf(1f) }
    var maxEyeOpenSeen by remember(sessionKey) { mutableFloatStateOf(0f) }
    val trackingIdsSeen = remember(sessionKey) { mutableSetOf<Int>() }
    var verdictDispatched by remember(sessionKey) { mutableStateOf(false) }

    val pulseScale by rememberInfiniteTransition(label = "kyc_ring").animateFloat(
        initialValue = 0.985f,
        targetValue = 1.02f,
        animationSpec = infiniteRepeatable(
            animation = tween(900, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "kyc_pulse"
    )

    // 1-second timer to detect bot/static photo stalls cleanly
    LaunchedEffect(sessionKey) {
        while (!verdictDispatched) {
            delay(1000L)
            elapsedSeconds++
            val updated = signalsState.copy(elapsedSeconds = elapsedSeconds)
            signalsState = updated
            val eval = KycLivenessEvaluator.evaluateHumanVsBot(updated)
            if (eval.verdict != HumanVerdict.IN_PROGRESS && !verdictDispatched) {
                verdictDispatched = true
                onSignalsUpdated(updated, eval)
            }
        }
    }

    DisposableEffect(sessionKey) {
        onDispose {
            runCatching { faceDetector.close() }
            runCatching { analysisExecutor.shutdownNow() }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.SpaceBetween
    ) {
        // Step Header (Instagram Video Selfie KYC Guided Checks + Live Human vs Bot Score)
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Surface(
                color = Color(0xFF0095F6).copy(alpha = 0.14f),
                shape = RoundedCornerShape(20.dp)
            ) {
                Text(
                    text = "LIVE HUMAN VIDEO KYC • STEP ${livenessSubStep.coerceIn(1, 4)} OF 4 • $humanConfidence% HUMAN",
                    fontSize = 10.5.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (humanConfidence >= 75) Color(0xFF10B981) else Color(0xFF0095F6),
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
            Spacer(modifier = Modifier.height(10.dp))
            Text(
                text = when (livenessSubStep) {
                    1 -> "👤 Center Your Live Face Inside Ring"
                    2 -> "👁️ Blink Both Eyes Naturally"
                    3 -> "⬅️ Slowly Turn Your Head Left"
                    4 -> "➡️ Slowly Turn Your Head Right"
                    else -> "Verifying Human Liveness..."
                },
                fontWeight = FontWeight.ExtraBold,
                fontSize = 19.sp,
                color = textColor,
                textAlign = TextAlign.Center
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = liveGuidanceMessage,
                fontSize = 12.sp,
                color = subTextColor,
                textAlign = TextAlign.Center
            )
        }

        // Instagram-Style Circular Live Camera Frame with Animated ML Kit Progress Ring
        Box(
            modifier = Modifier
                .size(292.dp)
                .scale(pulseScale),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                progress = { livenessProgress },
                modifier = Modifier.fillMaxSize(),
                color = if (livenessProgress >= 0.98f) Color(0xFF10B981) else Color(0xFF0095F6),
                strokeWidth = 7.dp,
                trackColor = Color.Gray.copy(alpha = 0.22f)
            )

            Box(
                modifier = Modifier
                    .size(264.dp)
                    .clip(CircleShape)
                    .border(
                        3.dp,
                        if (livenessProgress >= 0.98f) Color(0xFF10B981) else Color.White.copy(alpha = 0.85f),
                        CircleShape
                    )
                    .background(Color.Black),
                contentAlignment = Alignment.Center
            ) {
                val localCtx = LocalContext.current
                DisposableEffect(sessionKey) {
                    onDispose {
                        try {
                            val future = ProcessCameraProvider.getInstance(localCtx)
                            if (future.isDone) {
                                future.get().unbindAll()
                            }
                        } catch (_: Exception) {}
                    }
                }
                AndroidView(
                    factory = { ctx ->
                        val previewView = PreviewView(ctx)
                        val cameraProviderFuture = ProcessCameraProvider.getInstance(ctx)
                        cameraProviderFuture.addListener({
                            val cameraProvider = cameraProviderFuture.get()
                            val preview = Preview.Builder().build().also {
                                it.surfaceProvider = previewView.surfaceProvider
                            }
                            val imageAnalysis = ImageAnalysis.Builder()
                                .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                                .build()

                            imageAnalysis.setAnalyzer(analysisExecutor) { imageProxy ->
                                val mediaImg = imageProxy.image
                                if (mediaImg == null || verdictDispatched) {
                                    imageProxy.close()
                                    return@setAnalyzer
                                }
                                val inputImg = InputImage.fromMediaImage(mediaImg, imageProxy.imageInfo.rotationDegrees)
                                faceDetector.process(inputImg)
                                    .addOnSuccessListener { faces ->
                                        if (verdictDispatched) return@addOnSuccessListener
                                        if (faces.size == 1) {
                                            val face = faces.first()
                                            face.trackingId?.let { trackingIdsSeen.add(it) }
                                            val yaw = face.headEulerAngleY
                                            if (yaw < minYawSeen) minYawSeen = yaw
                                            if (yaw > maxYawSeen) maxYawSeen = yaw

                                            val leftEye = face.leftEyeOpenProbability ?: 0.8f
                                            val rightEye = face.rightEyeOpenProbability ?: 0.8f
                                            val avgEye = (leftEye + rightEye) / 2f
                                            if (avgEye < minEyeOpenSeen) minEyeOpenSeen = avgEye
                                            if (avgEye > maxEyeOpenSeen) maxEyeOpenSeen = avgEye

                                            var newBlinkCount = signalsState.blinkCount
                                            if (avgEye < 0.36f) {
                                                blinkLowSeen = true
                                            } else if (blinkLowSeen && avgEye > 0.62f) {
                                                blinkLowSeen = false
                                                newBlinkCount++
                                            }

                                            // Front camera often mirrors yaw; checking spread handles both directions naturally
                                            val newTurnLeft = signalsState.turnedLeft || yaw >= 13f
                                            val newTurnRight = signalsState.turnedRight || yaw <= -13f
                                            val smiled = signalsState.smiledOrMoved ||
                                                ((face.smilingProbability ?: 0f) > 0.45f)

                                            val updated = signalsState.copy(
                                                faceDetectedFrames = signalsState.faceDetectedFrames + 1,
                                                blinkCount = newBlinkCount,
                                                turnedLeft = newTurnLeft,
                                                turnedRight = newTurnRight,
                                                smiledOrMoved = smiled,
                                                uniqueTrackingIds = trackingIdsSeen.size.coerceAtLeast(1),
                                                yawVariance = abs(maxYawSeen - minYawSeen),
                                                eyeVariance = (maxEyeOpenSeen - minEyeOpenSeen).coerceAtLeast(0f),
                                                elapsedSeconds = elapsedSeconds
                                            )
                                            signalsState = updated
                                            val eval = KycLivenessEvaluator.evaluateHumanVsBot(updated)
                                            if (eval.verdict != HumanVerdict.IN_PROGRESS) {
                                                verdictDispatched = true
                                            }
                                            ContextCompat.getMainExecutor(ctx).execute {
                                                onSignalsUpdated(updated, eval)
                                            }
                                        }
                                    }
                                    .addOnCompleteListener {
                                        imageProxy.close()
                                    }
                            }

                            val cameraSelector = CameraSelector.DEFAULT_FRONT_CAMERA
                            try {
                                cameraProvider.unbindAll()
                                cameraProvider.bindToLifecycle(lifecycleOwner, cameraSelector, preview, imageAnalysis)
                            } catch (e: Exception) {
                                try {
                                    cameraProvider.unbindAll()
                                    cameraProvider.bindToLifecycle(lifecycleOwner, CameraSelector.DEFAULT_BACK_CAMERA, preview, imageAnalysis)
                                } catch (_: Exception) {}
                            }
                        }, ContextCompat.getMainExecutor(ctx))
                        previewView
                    },
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(CircleShape)
                )
            }
        }

        // Challenge Check Pills (Face Lock, Eye Blink, Turn Left, Turn Right)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
        ) {
            listOf(
                Triple(1, "👤 Face", signalsState.faceDetectedFrames >= 3),
                Triple(2, "👁️ Blink", signalsState.blinkCount >= 1),
                Triple(3, "⬅️ Left", signalsState.turnedLeft),
                Triple(4, "➡️ Right", signalsState.turnedRight)
            ).forEach { (stepIdx, label, done) ->
                val active = !done && livenessSubStep == stepIdx
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = when {
                        done -> Color(0xFF10B981).copy(alpha = 0.18f)
                        active -> Color(0xFF0095F6).copy(alpha = 0.18f)
                        else -> cardBg
                    },
                    border = androidx.compose.foundation.BorderStroke(
                        1.dp,
                        when {
                            done -> Color(0xFF10B981)
                            active -> Color(0xFF0095F6)
                            else -> Color.Gray.copy(alpha = 0.3f)
                        }
                    )
                ) {
                    Text(
                        text = if (done) "✓ ${label.substringAfter(" ")}" else label,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold,
                        color = when {
                            done -> Color(0xFF10B981)
                            active -> Color(0xFF0095F6)
                            else -> subTextColor
                        },
                        modifier = Modifier.padding(horizontal = 9.dp, vertical = 6.dp)
                    )
                }
            }
        }

        // Bottom Progress Bar & Cancel
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            LinearProgressIndicator(
                progress = { livenessProgress },
                modifier = Modifier
                    .fillMaxWidth(0.85f)
                    .height(8.dp)
                    .clip(CircleShape),
                color = if (humanConfidence >= 75) Color(0xFF10B981) else Color(0xFF0095F6),
                trackColor = Color.Gray.copy(alpha = 0.2f)
            )

            Text(
                text = "ML Kit Anti-Spoof Tracking • ${(livenessProgress * 100).toInt()}% Complete • Time: ${elapsedSeconds}s/24s",
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold,
                color = subTextColor
            )

            TextButton(onClick = onCancel) {
                Text("Cancel", color = Color(0xFFEF4444), fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ProcessingView(
    textColor: Color,
    subTextColor: Color
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(64.dp),
            color = Color(0xFFEE1D52),
            strokeWidth = 4.dp
        )

        Spacer(modifier = Modifier.height(28.dp))

        Text(
            text = "Processing Liveness & Verification",
            fontWeight = FontWeight.Bold,
            fontSize = 18.sp,
            color = textColor
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Analyzing biometric security signals and anti-spoofing markers...",
            fontSize = 13.sp,
            color = subTextColor,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SuccessResultView(
    verificationReference: String,
    textColor: Color,
    subTextColor: Color,
    cardBg: Color,
    borderColor: Color,
    onDone: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = "Success",
            tint = Color(0xFF10B981),
            modifier = Modifier.size(72.dp)
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Human Liveness Confirmed! ✓",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 22.sp,
            color = textColor
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = "Live human identity check passed with anti-spoofing tracking. Note: Official Blue Tick verification requires subscription payment & Social India verification.",
            fontSize = 13.sp,
            color = subTextColor,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp
        )

        Spacer(modifier = Modifier.height(24.dp))

        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp),
            color = cardBg,
            border = androidx.compose.foundation.BorderStroke(1.dp, borderColor)
        ) {
            Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Identity Check", fontSize = 12.sp, color = subTextColor)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color(0xFF10B981), modifier = Modifier.size(16.dp))
                        Text("Human Confirmed (Not Bot)", fontWeight = FontWeight.Bold, fontSize = 12.sp, color = textColor)
                    }
                }
                HorizontalDivider(color = borderColor)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Blue Tick Badge", fontSize = 12.sp, color = subTextColor)
                    Text("Requires Verified Plan", fontWeight = FontWeight.SemiBold, fontSize = 12.sp, color = subTextColor)
                }
                HorizontalDivider(color = borderColor)
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text("Reference ID", fontSize = 12.sp, color = subTextColor)
                    Text(verificationReference, fontWeight = FontWeight.Bold, fontSize = 12.sp, color = Color(0xFFEE1D52))
                }
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onDone,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52))
        ) {
            Text("Done", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }
    }
}

@Composable
private fun FailedResultView(
    reason: String,
    textColor: Color,
    subTextColor: Color,
    cardBg: Color,
    borderColor: Color,
    onRetry: () -> Unit,
    onBack: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(24.dp)
            .verticalScroll(rememberScrollState()),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.Outlined.Cancel,
            contentDescription = "Failed",
            tint = Color(0xFFEF4444),
            modifier = Modifier.size(72.dp)
        )

        Spacer(modifier = Modifier.height(20.dp))

        Text(
            text = "Verification Unsuccessful",
            fontWeight = FontWeight.ExtraBold,
            fontSize = 22.sp,
            color = textColor
        )

        Spacer(modifier = Modifier.height(8.dp))

        Text(
            text = reason,
            fontSize = 13.sp,
            color = subTextColor,
            textAlign = TextAlign.Center,
            lineHeight = 18.sp
        )

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = onRetry,
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp),
            shape = RoundedCornerShape(12.dp),
            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52))
        ) {
            Text("Retry Video KYC", fontWeight = FontWeight.Bold, fontSize = 14.sp)
        }

        Spacer(modifier = Modifier.height(10.dp))

        TextButton(onClick = onBack, modifier = Modifier.fillMaxWidth()) {
            Text("Back to Settings", color = subTextColor, fontSize = 13.sp)
        }
    }
}
