package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.model.PaymentOrder
import com.example.model.PaymentOrderStatus
import com.example.model.PaymentProductType
import com.example.payments.LocalTrackedPayment
import com.example.payments.LocalTrackedPaymentStatus
import com.example.payments.OnDevicePaymentTracker
import com.example.payments.SocialIndiaPayConfig
import com.example.payments.SocialIndiaPaymentOrchestrator
import com.example.repository.InHousePaymentRecord
import com.example.repository.InHousePaymentVerificationRepository
import com.example.utils.QrCodeGenerator
import com.example.utils.UpiPaymentManager
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RealUpiPaymentBottomSheet(
    title: String,
    subtitle: String,
    amountRupees: Double,
    productType: PaymentProductType,
    productId: String = "",
    creatorId: String = "",
    contentId: String = "",
    onDismiss: () -> Unit,
    onPaymentVerified: (PaymentOrder) -> Unit,
    onUtrSubmitted: (PaymentOrder, String) -> Unit = { _, _ -> }
) {
    if (com.example.ui.PublicAccess.transactionsPaused) {
        com.example.ui.PausedTransactions(onDismiss)
        return
    }
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val currentUser = FirebaseAuth.getInstance().currentUser
    val userId = currentUser?.uid ?: ""
    val userName = currentUser?.displayName ?: ""

    LaunchedEffect(Unit) {
        OnDevicePaymentTracker.init(context)
    }

    val primaryUpi by UpiPaymentManager.primaryUpiIdFlow.collectAsState()
    val secondaryUpi by UpiPaymentManager.secondaryUpiIdFlow.collectAsState()
    val payeeName by UpiPaymentManager.payeeNameFlow.collectAsState()

    var useSecondaryUpi by remember { mutableStateOf(false) }
    val activeUpiId = if (useSecondaryUpi && secondaryUpi.isNotBlank()) secondaryUpi else primaryUpi

    var activeOrder by remember { mutableStateOf<PaymentOrder?>(null) }
    var activePaymentId by remember { mutableStateOf("") }
    var isCreatingOrder by remember { mutableStateOf(true) }
    var isProcessing by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = QR & Verify, 1 = 1-Tap UPI Apps
    var utrInput by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var screenshotUri by remember { mutableStateOf<Uri?>(null) }
    var isUploadingScreenshot by remember { mutableStateOf(false) }
    var isAwaitingLiveConfirmation by remember { mutableStateOf(false) }
    var liveConfirmedCelebration by remember { mutableStateOf(false) }
    var liveOrderStatus by remember { mutableStateOf("") }
    var hasAutoTriggeredApproval by remember { mutableStateOf(false) }
    var pendingReturnFromUpiApp by remember { mutableStateOf(false) }
    var lastLaunchedAppLabel by remember { mutableStateOf("UPI App") }
    var sessionRefreshKey by remember { mutableIntStateOf(0) }

    val trackedPayments by OnDevicePaymentTracker.trackedPaymentsFlow.collectAsStateWithLifecycle()
    val trackedOrderId = activeOrder?.orderId?.ifBlank { activePaymentId } ?: activePaymentId
    val currentTrackedPayment = remember(trackedPayments, trackedOrderId) {
        if (trackedOrderId.isBlank()) null else trackedPayments.firstOrNull { it.orderId == trackedOrderId }
    }

    // Track ON_RESUME transition when user returns from GPay / PhonePe / Paytm / BHIM
    DisposableEffect(lifecycleOwner, trackedOrderId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && pendingReturnFromUpiApp && trackedOrderId.isNotBlank()) {
                pendingReturnFromUpiApp = false
                OnDevicePaymentTracker.recordReturnedFromUpi(
                    context = context,
                    orderId = trackedOrderId,
                    appUsed = lastLaunchedAppLabel
                )
                if (statusMessage == null) {
                    isErrorStatus = false
                    statusMessage = "Returned from $lastLaunchedAppLabel. Upload screenshot or enter your 12-digit UTR to submit."
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Create backend payment order + in-house payments/{paymentId} session + local tracker entry on open
    LaunchedEffect(userId, amountRupees, productType, productId, creatorId, contentId, sessionRefreshKey) {
        if (userId.isBlank()) {
            isCreatingOrder = false
            isErrorStatus = true
            statusMessage = "Please sign in to initiate a Social India Pay checkout."
            return@LaunchedEffect
        }
        isCreatingOrder = true
        val orderRes = SocialIndiaPaymentOrchestrator.createPaymentOrder(
            userId = userId,
            productType = productType,
            productId = productId,
            creatorId = creatorId,
            contentId = contentId,
            amountRupees = amountRupees,
            providerId = SocialIndiaPayConfig.PROVIDER_SOCIAL_INDIA_PAY,
            userName = userName,
            targetTitle = title
        )
        val createdOrder = orderRes.getOrNull()
        activeOrder = createdOrder

        val sessionRes = InHousePaymentVerificationRepository.createPaymentVerificationSession(
            orderId = createdOrder?.orderId ?: "",
            productType = productType.name,
            expectedAmount = amountRupees,
            expectedPayeeUpi = activeUpiId,
            expectedPayeeName = payeeName,
            contentId = contentId,
            creatorId = creatorId
        )
        isCreatingOrder = false

        sessionRes.onSuccess { record ->
            activePaymentId = record.id
            if (activeOrder == null) {
                activeOrder = PaymentOrder(
                    orderId = record.orderId.ifBlank { record.id },
                    userId = userId,
                    userName = userName,
                    productType = productType.name,
                    productId = productId,
                    creatorId = creatorId,
                    contentId = contentId,
                    targetTitle = title,
                    amountRupees = amountRupees,
                    amountMinorUnits = (amountRupees * 100).toLong(),
                    provider = SocialIndiaPayConfig.PROVIDER_SOCIAL_INDIA_PAY,
                    status = PaymentOrderStatus.CREATED.name,
                    upiIdUsed = activeUpiId
                )
            }
            val ordId = activeOrder?.orderId?.ifBlank { record.id } ?: record.id
            OnDevicePaymentTracker.recordInitiated(
                context = context,
                orderId = ordId,
                title = title,
                amount = amountRupees,
                payeeUpi = activeUpiId,
                appUsed = SocialIndiaPayConfig.GATEWAY_DISPLAY_NAME
            )
        }.onFailure { err ->
            createdOrder?.let { ord ->
                OnDevicePaymentTracker.recordInitiated(
                    context = context,
                    orderId = ord.orderId,
                    title = title,
                    amount = amountRupees,
                    payeeUpi = activeUpiId,
                    appUsed = SocialIndiaPayConfig.GATEWAY_DISPLAY_NAME
                )
            }
            isErrorStatus = true
            statusMessage = err.localizedMessage ?: "Could not initialize payment session."
        }
    }

    // Observe real-time payments/{paymentId} + payment_orders/{orderId} verification state from Firestore
    val livePaymentRecord by remember(activePaymentId) {
        InHousePaymentVerificationRepository.observePaymentVerification(activePaymentId)
    }.collectAsState(initial = null)

    DisposableEffect(trackedOrderId) {
        if (trackedOrderId.isBlank()) {
            onDispose {}
        } else {
            val reg = com.google.firebase.firestore.FirebaseFirestore.getInstance()
                .collection("payment_orders")
                .document(trackedOrderId)
                .addSnapshotListener { snap, _ ->
                    if (snap != null && snap.exists()) {
                        liveOrderStatus = snap.getString("status").orEmpty()
                    }
                }
            onDispose { reg.remove() }
        }
    }

    // Live countdown timer to paymentDeadlineMs
    var remainingSeconds by remember { mutableLongStateOf(900L) }
    LaunchedEffect(livePaymentRecord?.paymentDeadlineMs) {
        val rawDeadline = livePaymentRecord?.paymentDeadlineMs ?: 0L
        val deadline = if (rawDeadline > 0L) rawDeadline else (System.currentTimeMillis() + 15 * 60 * 1000L)
        while (true) {
            val diff = ((deadline - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
            remainingSeconds = diff
            if (diff <= 0L) break
            delay(1000L)
        }
    }

    // Auto-fulfill with animated confirmation banner & automatic dismiss when APPROVED / VERIFIED
    LaunchedEffect(livePaymentRecord?.decision, livePaymentRecord?.status, liveOrderStatus) {
        val rec = livePaymentRecord
        val isApproved = (rec?.decision == "APPROVED" || rec?.status == "APPROVED" || liveOrderStatus == "VERIFIED")
        if (isApproved && !hasAutoTriggeredApproval) {
            hasAutoTriggeredApproval = true
            isAwaitingLiveConfirmation = false
            liveConfirmedCelebration = true
            val verifiedUtr = rec?.extractedUtr?.ifBlank { rec.aiResponse.utr.ifBlank { rec.clientSubmittedUtr } }
                ?.ifBlank { utrInput } ?: utrInput
            val resolvedOrderId = activeOrder?.orderId?.ifBlank { rec?.orderId?.ifBlank { rec.id } ?: trackedOrderId }
                ?: rec?.orderId?.ifBlank { rec.id } ?: trackedOrderId
            OnDevicePaymentTracker.recordVerified(
                context = context,
                orderId = resolvedOrderId,
                utrNumber = verifiedUtr,
                appUsed = lastLaunchedAppLabel,
                title = title,
                amount = amountRupees,
                payeeUpi = activeUpiId
            )
            val fulfilledOrder = (activeOrder ?: PaymentOrder(
                orderId = resolvedOrderId,
                userId = userId,
                userName = userName,
                productType = productType.name,
                productId = productId,
                creatorId = creatorId,
                contentId = contentId,
                targetTitle = title,
                amountRupees = amountRupees
            )).copy(
                status = PaymentOrderStatus.VERIFIED.name,
                utrNumber = verifiedUtr,
                providerTxnId = verifiedUtr.ifBlank { rec?.id ?: resolvedOrderId }
            )
            delay(1300L)
            Toast.makeText(
                context,
                "Payment Confirmed! Unlocked automatically.",
                Toast.LENGTH_LONG
            ).show()
            onPaymentVerified(fulfilledOrder)
        } else if (rec?.decision == "REJECTED" || liveOrderStatus == "FAILED" || liveOrderStatus == "REJECTED") {
            isAwaitingLiveConfirmation = false
        }
    }

    // Generate Dynamic ZXing QR Code whenever activeOrder or activeUpiId changes
    val upiDeepLinkUri = remember(activeOrder, activePaymentId, activeUpiId, payeeName, amountRupees, title) {
        val ordId = activePaymentId.ifBlank { activeOrder?.orderId ?: "PAY_${System.currentTimeMillis()}" }
        UpiPaymentManager.buildUpiUri(
            upiId = activeUpiId,
            payeeName = payeeName,
            amount = String.format(Locale.US, "%.2f", amountRupees),
            note = "$title ($ordId)",
            txnRefId = ordId
        )
    }

    LaunchedEffect(upiDeepLinkUri) {
        withContext(Dispatchers.Default) {
            val bmp = QrCodeGenerator.generateQrBitmap(upiDeepLinkUri.toString(), 640)
            withContext(Dispatchers.Main) {
                qrBitmap = bmp
            }
        }
    }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            screenshotUri = uri
            isErrorStatus = false
            statusMessage = "Screenshot selected. Tap 'Verify Payment Screenshot with AI' below."
        }
    }

    val upiIntentLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        pendingReturnFromUpiApp = false
        val data = result.data
        val rawResp = data?.getStringExtra("response")
            ?: data?.dataString
            ?: if (result.resultCode == Activity.RESULT_OK) "Status=SUBMITTED" else "Status=CANCELLED"

        val parsed = UpiPaymentManager.parseUpiResponse(rawResp)
        if (trackedOrderId.isNotBlank()) {
            OnDevicePaymentTracker.recordReturnedFromUpi(
                context = context,
                orderId = trackedOrderId,
                appUsed = lastLaunchedAppLabel
            )
        }
        selectedTab = 0
        when (parsed.status) {
            "SUCCESS", "SUBMITTED" -> {
                isErrorStatus = false
                if (parsed.approvalRefNo.length == 12 && parsed.approvalRefNo.all { it.isDigit() }) {
                    utrInput = parsed.approvalRefNo
                }
                statusMessage = "Payment completed in $lastLaunchedAppLabel! Upload your screenshot or submit the 12-digit UTR below to unlock."
            }
            else -> {
                if (trackedOrderId.isNotBlank()) {
                    OnDevicePaymentTracker.recordFailed(
                        context = context,
                        orderId = trackedOrderId,
                        appUsed = lastLaunchedAppLabel
                    )
                }
                isErrorStatus = true
                statusMessage = "$lastLaunchedAppLabel returned cancelled/incomplete. Pay via QR or any UPI app and submit proof below."
            }
        }
    }

    fun launchUpiApp(targetPkg: String? = null, appLabel: String = "UPI App") {
        if (activePaymentId.isBlank() && activeOrder == null) {
            Toast.makeText(context, "Initializing Social India Pay session, please wait...", Toast.LENGTH_SHORT).show()
            return
        }
        val resolvedLabel = if (targetPkg != null) OnDevicePaymentTracker.resolveUpiAppLabel(targetPkg) else appLabel
        lastLaunchedAppLabel = resolvedLabel
        val ordId = trackedOrderId.ifBlank { "ORD_LOCAL_${System.currentTimeMillis()}" }

        try {
            val intent = UpiPaymentManager.buildUpiIntent(upiDeepLinkUri, targetPkg)
            if (intent.resolveActivity(context.packageManager) != null) {
                pendingReturnFromUpiApp = true
                OnDevicePaymentTracker.recordAppLaunched(
                    context = context,
                    orderId = ordId,
                    appUsed = resolvedLabel,
                    title = title,
                    amount = amountRupees,
                    payeeUpi = activeUpiId
                )
                statusMessage = null
                upiIntentLauncher.launch(intent)
            } else if (targetPkg != null) {
                val genericIntent = UpiPaymentManager.buildUpiIntent(upiDeepLinkUri, null)
                if (genericIntent.resolveActivity(context.packageManager) != null) {
                    pendingReturnFromUpiApp = true
                    OnDevicePaymentTracker.recordAppLaunched(
                        context = context,
                        orderId = ordId,
                        appUsed = "UPI App",
                        title = title,
                        amount = amountRupees,
                        payeeUpi = activeUpiId
                    )
                    Toast.makeText(context, "$appLabel not found, opening installed UPI apps...", Toast.LENGTH_SHORT).show()
                    upiIntentLauncher.launch(IntentChooserHelper.create(genericIntent, "Social India Pay • ₹${amountRupees.toInt()}"))
                } else {
                    selectedTab = 0
                    isErrorStatus = false
                    statusMessage = "No UPI app installed on this device. Scan the Dynamic QR Code and submit screenshot or UTR."
                }
            } else {
                selectedTab = 0
                isErrorStatus = false
                statusMessage = "No UPI app detected. Scan the QR Code below and upload your payment screenshot."
            }
        } catch (_: Exception) {
            selectedTab = 0
            isErrorStatus = false
            statusMessage = "Scan the QR Code below and upload your payment screenshot."
        }
    }

    val effectiveStep = remember(currentTrackedPayment?.status, livePaymentRecord?.decision, livePaymentRecord?.status) {
        when {
            livePaymentRecord?.decision == "APPROVED" || livePaymentRecord?.status == "APPROVED" -> 3
            livePaymentRecord?.status == "VERIFYING" || livePaymentRecord?.decision == "MANUAL_REVIEW" -> 2
            else -> currentTrackedPayment?.stepperIndex ?: 0
        }
    }
    val isStepperFailed = currentTrackedPayment?.statusEnum == LocalTrackedPaymentStatus.FAILED ||
        livePaymentRecord?.decision == "REJECTED"

    ModalBottomSheet(
        onDismissRequest = { if (!isProcessing && !isUploadingScreenshot) onDismiss() },
        containerColor = Color(0xFF10131C),
        contentColor = Color.White,
        dragHandle = { BottomSheetDefaults.DragHandle(color = Color.White.copy(alpha = 0.35f)) }
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Branded Header with Pulsing Shield Animation
            SocialIndiaPayShieldHeader()

            Spacer(Modifier.height(10.dp))

            Text(
                text = title,
                fontSize = 20.sp,
                fontWeight = FontWeight.ExtraBold,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            if (subtitle.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    text = subtitle,
                    fontSize = 13.sp,
                    color = Color.White.copy(alpha = 0.7f),
                    textAlign = TextAlign.Center
                )
            }

            Spacer(Modifier.height(12.dp))

            // Amount + Deadline Countdown Summary Card
            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF181D2B)),
                shape = RoundedCornerShape(16.dp),
                border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Exact Payable Amount",
                                fontSize = 12.sp,
                                color = Color.White.copy(alpha = 0.6f)
                            )
                            Text(
                                text = "₹${String.format(Locale.US, "%.2f", amountRupees)}",
                                fontSize = 26.sp,
                                fontWeight = FontWeight.Black,
                                color = Color(0xFF00E676)
                            )
                            if (trackedOrderId.isNotBlank()) {
                                Text(
                                    text = "Order: $trackedOrderId",
                                    fontSize = 10.sp,
                                    fontFamily = FontFamily.Monospace,
                                    color = Color.White.copy(alpha = 0.45f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                        }

                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "Merchant Payee UPI",
                                fontSize = 11.sp,
                                color = Color.White.copy(alpha = 0.55f)
                            )
                            Text(
                                text = activeUpiId,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                fontFamily = FontFamily.Monospace,
                                color = Color(0xFF64B5F6)
                            )
                            val mins = remainingSeconds / 60
                            val secs = remainingSeconds % 60
                            val deadlineExpired = remainingSeconds <= 0L
                            Surface(
                                color = if (deadlineExpired) Color(0xFFFF5252).copy(alpha = 0.2f) else Color(0xFFFFD54F).copy(alpha = 0.14f),
                                shape = RoundedCornerShape(8.dp),
                                modifier = Modifier.padding(top = 4.dp)
                            ) {
                                Text(
                                    text = if (deadlineExpired) "Deadline Expired" else String.format(Locale.US, "Window: %02d:%02d", mins, secs),
                                    color = if (deadlineExpired) Color(0xFFFF5252) else Color(0xFFFFD54F),
                                    fontSize = 10.5.sp,
                                    fontFamily = FontFamily.Monospace,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                    }

                    if (secondaryUpi.isNotBlank()) {
                        Spacer(Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            AccountSwitchChip(
                                label = "Primary UPI",
                                upi = primaryUpi,
                                selected = !useSecondaryUpi,
                                onClick = {
                                    useSecondaryUpi = false
                                    UpiPaymentManager.switchAccount(0)
                                },
                                modifier = Modifier.weight(1f)
                            )
                            AccountSwitchChip(
                                label = "Backup UPI",
                                upi = secondaryUpi,
                                selected = useSecondaryUpi,
                                onClick = {
                                    useSecondaryUpi = true
                                    UpiPaymentManager.switchAccount(1)
                                },
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))

            // Live On-Device Payment Tracker Stepper
            OnDevicePaymentStepper(
                currentStep = effectiveStep,
                isFailed = isStepperFailed,
                statusLabel = currentTrackedPayment?.status ?: LocalTrackedPaymentStatus.INITIATED.name,
                appUsed = currentTrackedPayment?.appUsed ?: SocialIndiaPayConfig.GATEWAY_DISPLAY_NAME
            )

            Spacer(Modifier.height(12.dp))

            // Quick UPI App Launch Pills (shown in QR/AI tab; All UPI Apps tab has full cards below)
            if (selectedTab == 0) {
                QuickUpiAppPillsRow(
                    onLaunchApp = { pkg, label -> launchUpiApp(pkg, label) }
                )

                Spacer(Modifier.height(12.dp))
            }

            // Real-Time Live Animated Confirmation & AI Verification Status Card
            AnimatedVisibility(visible = liveConfirmedCelebration || isAwaitingLiveConfirmation) {
                LiveAnimatedPaymentMonitorCard(
                    isConfirmed = liveConfirmedCelebration,
                    utrNumber = utrInput.ifBlank { livePaymentRecord?.clientSubmittedUtr.orEmpty() },
                    amountRupees = amountRupees
                )
            }
            if (liveConfirmedCelebration || isAwaitingLiveConfirmation) {
                Spacer(Modifier.height(12.dp))
            }

            livePaymentRecord?.let { record ->
                if (record.status != "PENDING_UPLOAD") {
                    InHouseAiVerificationResultCard(
                        record = record,
                        onCloseAfterManualReview = {
                            val ord = activeOrder
                            if (ord != null) {
                                val resolvedUtr = record.extractedUtr.ifBlank { record.clientSubmittedUtr.ifBlank { utrInput } }
                                onUtrSubmitted(ord, resolvedUtr)
                            } else {
                                onDismiss()
                            }
                        },
                        onRetryPayment = {
                            screenshotUri = null
                            utrInput = ""
                            statusMessage = "Previous proof cleared. Enter fresh UTR or upload payment screenshot to retry."
                            isErrorStatus = false
                            isAwaitingLiveConfirmation = false
                            hasAutoTriggeredApproval = false
                            liveOrderStatus = ""
                            if (activePaymentId.isNotBlank()) {
                                com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                    .collection("payments")
                                    .document(activePaymentId)
                                    .update(mapOf("status" to "PENDING_UPLOAD", "decision" to "", "decisionReason" to ""))
                            }
                        }
                    )
                    Spacer(Modifier.height(12.dp))
                }
            }

            // Mode Selector Tabs
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(12.dp))
                    .background(Color(0xFF181D2B))
                    .padding(4.dp)
            ) {
                TabPillButton(
                    text = "QR & AI Verify",
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                TabPillButton(
                    text = "All UPI Apps",
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(12.dp))

            // Status Banner if present
            AnimatedVisibility(visible = statusMessage != null) {
                statusMessage?.let { msg ->
                    Surface(
                        color = if (isErrorStatus) Color(0xFFFF5252).copy(alpha = 0.14f) else Color(0xFF29B6F6).copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(
                            1.dp,
                            if (isErrorStatus) Color(0xFFFF5252).copy(alpha = 0.4f) else Color(0xFF29B6F6).copy(alpha = 0.4f)
                        ),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(bottom = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = if (isErrorStatus) Icons.Default.ErrorOutline else Icons.Default.Info,
                                contentDescription = null,
                                tint = if (isErrorStatus) Color(0xFFFF5252) else Color(0xFF29B6F6),
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = msg,
                                fontSize = 12.sp,
                                color = Color.White,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }
            }

            if (isCreatingOrder) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = Color(0xFF00E676))
                        Spacer(Modifier.height(10.dp))
                        Text("Initializing Social India Pay checkout...", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    }
                }
            } else if (selectedTab == 1) {
                // TAB 1: NATIVE UPI DEEP-LINK APPS (GPay, PhonePe, Paytm, BHIM)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Step 1: Pay ₹${amountRupees.toInt()} via any installed UPI app, then return here to submit your screenshot or 12-digit UTR:",
                        fontSize = 12.sp,
                        color = Color.White.copy(alpha = 0.75f)
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        UpiAppLaunchCard(
                            appName = "Google Pay",
                            accentColor = Color(0xFF4285F4),
                            badgeText = "GPay",
                            modifier = Modifier.weight(1f),
                            onClick = { launchUpiApp(UpiPaymentManager.PKG_GPAY, "Google Pay") }
                        )
                        UpiAppLaunchCard(
                            appName = "PhonePe",
                            accentColor = Color(0xFF6739B7),
                            badgeText = "Pe",
                            modifier = Modifier.weight(1f),
                            onClick = { launchUpiApp(UpiPaymentManager.PKG_PHONEPE, "PhonePe") }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        UpiAppLaunchCard(
                            appName = "Paytm UPI",
                            accentColor = Color(0xFF00BAF2),
                            badgeText = "Paytm",
                            modifier = Modifier.weight(1f),
                            onClick = { launchUpiApp(UpiPaymentManager.PKG_PAYTM, "Paytm") }
                        )
                        UpiAppLaunchCard(
                            appName = "BHIM UPI",
                            accentColor = Color(0xFFFF6D00),
                            badgeText = "BHIM",
                            modifier = Modifier.weight(1f),
                            onClick = { launchUpiApp(UpiPaymentManager.PKG_BHIM, "BHIM") }
                        )
                    }

                    Spacer(Modifier.height(4.dp))

                    Button(
                        onClick = { launchUpiApp(null, "All UPI Apps") },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF00E676))
                    ) {
                        Icon(Icons.Default.AccountBalanceWallet, contentDescription = null, tint = Color.Black)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Open Installed UPI App (₹${String.format(Locale.US, "%.2f", amountRupees)})",
                            color = Color.Black,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 14.sp
                        )
                    }

                    OutlinedButton(
                        onClick = { selectedTab = 0 },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.2f))
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Back to Dynamic QR & UTR Verification",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                // TAB 0: DYNAMIC QR CODE + SCREENSHOT UPLOAD / 12-DIGIT UTR VERIFICATION
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Compact Scannable QR Preview Card
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color.White),
                        shape = RoundedCornerShape(18.dp),
                        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp)
                    ) {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text(
                                text = payeeName.uppercase(),
                                color = Color(0xFF10131C),
                                fontWeight = FontWeight.ExtraBold,
                                fontSize = 12.5.sp
                            )
                            Text(
                                text = activeUpiId,
                                color = Color(0xFF455A64),
                                fontSize = 11.sp,
                                fontFamily = FontFamily.Monospace
                            )
                            Spacer(Modifier.height(6.dp))

                            val activeQrBitmap = qrBitmap
                            if (activeQrBitmap != null) {
                                Image(
                                    bitmap = activeQrBitmap.asImageBitmap(),
                                    contentDescription = "Dynamic UPI QR Code for ₹$amountRupees",
                                    modifier = Modifier
                                        .size(172.dp)
                                        .clip(RoundedCornerShape(10.dp))
                                )
                            } else {
                                Box(
                                    modifier = Modifier.size(172.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    CircularProgressIndicator(color = Color(0xFF10131C))
                                }
                            }

                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = "Scan & Pay ₹${amountRupees.toInt()} • Upload Proof or Enter UTR",
                                color = Color(0xFF263238),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }

                    Spacer(Modifier.height(10.dp))

                    // Download QR & Copy UPI ID Action Buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        OutlinedButton(
                            onClick = {
                                val bmp = qrBitmap
                                if (bmp != null) {
                                    val saved = QrCodeGenerator.saveQrBitmapToGallery(
                                        context,
                                        bmp,
                                        "SocialIndia_UPI_${amountRupees.toInt()}"
                                    )
                                    Toast.makeText(
                                        context,
                                        if (saved) "QR Code saved to Gallery!" else "Could not save QR to gallery",
                                        Toast.LENGTH_SHORT
                                    ).show()
                                }
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.Download, contentDescription = "Download QR", tint = Color(0xFF00E676), modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Save QR", color = Color(0xFF00E676), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }

                        OutlinedButton(
                            onClick = {
                                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                clipboard?.setPrimaryClip(ClipData.newPlainText("Merchant UPI ID", activeUpiId))
                                Toast.makeText(context, "Copied UPI ID: $activeUpiId", Toast.LENGTH_SHORT).show()
                            },
                            modifier = Modifier
                                .weight(1f)
                                .height(42.dp),
                            shape = RoundedCornerShape(12.dp),
                            border = BorderStroke(1.dp, Color(0xFF64B5F6).copy(alpha = 0.5f))
                        ) {
                            Icon(Icons.Default.ContentCopy, contentDescription = "Copy UPI ID", tint = Color(0xFF64B5F6), modifier = Modifier.size(15.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy UPI ID", color = Color(0xFF64B5F6), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                        }
                    }

                    Spacer(Modifier.height(14.dp))

                    // In-House Screenshot Upload + AI Verification & 12-Digit UTR Box
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(16.dp))
                            .background(Color(0xFF181D2B))
                            .border(1.dp, Color(0xFF00E676).copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                            .padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    Icons.Default.AutoAwesome,
                                    contentDescription = null,
                                    tint = Color(0xFF00E676),
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = "Instant On-Device & AI Verification",
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 13.5.sp,
                                    color = Color.White
                                )
                            }
                            Surface(
                                color = Color(0xFF00E676).copy(alpha = 0.16f),
                                shape = RoundedCornerShape(6.dp)
                            ) {
                                Text(
                                    text = "IN-HOUSE",
                                    color = Color(0xFF00E676),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(
                            text = "Upload your UPI payment screenshot for instant Vision AI extraction, or enter your 12-digit UTR number directly.",
                            fontSize = 11.sp,
                            color = Color.White.copy(alpha = 0.65f),
                            lineHeight = 15.sp
                        )

                        // Screenshot Picker / Preview Card
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = Color(0xFF10131C),
                            border = BorderStroke(
                                1.dp,
                                if (screenshotUri != null) Color(0xFF00E676) else Color.White.copy(alpha = 0.18f)
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable(enabled = !isUploadingScreenshot && !isProcessing) {
                                    photoPickerLauncher.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                                .testTag("select_payment_screenshot_button")
                        ) {
                            if (screenshotUri != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier.weight(1f)
                                    ) {
                                        AsyncImage(
                                            model = screenshotUri,
                                            contentDescription = "Selected UPI Screenshot",
                                            contentScale = ContentScale.Crop,
                                            modifier = Modifier
                                                .size(56.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                        )
                                        Spacer(Modifier.width(10.dp))
                                        Column {
                                            Text(
                                                text = "UPI Screenshot Attached ✓",
                                                color = Color(0xFF00E676),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 13.sp
                                            )
                                            Text(
                                                text = "Tap to replace image",
                                                color = Color.White.copy(alpha = 0.55f),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Change Screenshot",
                                        tint = Color(0xFF64B5F6),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            } else {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 16.dp, horizontal = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.Center
                                ) {
                                    Icon(
                                        Icons.Default.AddPhotoAlternate,
                                        contentDescription = null,
                                        tint = Color(0xFF64B5F6),
                                        modifier = Modifier.size(22.dp)
                                    )
                                    Spacer(Modifier.width(8.dp))
                                    Text(
                                        text = "Select UPI Payment Screenshot from Gallery",
                                        color = Color(0xFF64B5F6),
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp
                                    )
                                }
                            }
                        }

                        // 12-digit UTR input field with 1-tap Paste button
                        OutlinedTextField(
                            value = utrInput,
                            onValueChange = { input ->
                                utrInput = input.filter { it.isDigit() }.take(12)
                            },
                            label = { Text("12-Digit UTR Number", fontSize = 12.sp) },
                            placeholder = { Text("e.g. 412389012345", color = Color.White.copy(alpha = 0.35f)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            leadingIcon = {
                                Icon(
                                    Icons.Default.ReceiptLong,
                                    contentDescription = null,
                                    tint = if (utrInput.length == 12) Color(0xFF00E676) else Color.White.copy(alpha = 0.6f)
                                )
                            },
                            trailingIcon = {
                                TextButton(
                                    onClick = {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        val clip = cm?.primaryClip
                                        val pasted = if (clip != null && clip.itemCount > 0) {
                                            clip.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                                        } else {
                                            ""
                                        }
                                        val digits = pasted.filter { it.isDigit() }.take(12)
                                        if (digits.isNotBlank()) {
                                            utrInput = digits
                                            Toast.makeText(context, "UTR pasted", Toast.LENGTH_SHORT).show()
                                        } else {
                                            Toast.makeText(context, "No UTR digits in clipboard", Toast.LENGTH_SHORT).show()
                                        }
                                    }
                                ) {
                                    Text("PASTE", fontSize = 11.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF00E676))
                                }
                            },
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Color(0xFF00E676),
                                unfocusedBorderColor = Color.White.copy(alpha = 0.2f),
                                focusedTextColor = Color.White,
                                unfocusedTextColor = Color.White
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("upi_utr_input_field")
                        )

                        val isCurrentlyVerifying = isProcessing || isUploadingScreenshot || livePaymentRecord?.status == "VERIFYING"

                        Button(
                            onClick = {
                                if (remainingSeconds <= 0L) {
                                    isErrorStatus = true
                                    statusMessage = "Session expired. Tap Refresh Expired Session below."
                                    return@Button
                                }
                                val pickedUri = screenshotUri
                                if (pickedUri == null) {
                                    isErrorStatus = true
                                    statusMessage = "Please attach your UPI payment screenshot first."
                                    return@Button
                                }
                                if (activePaymentId.isBlank()) {
                                    isErrorStatus = true
                                    statusMessage = "Payment session is still initializing. Please wait a moment."
                                    return@Button
                                }
                                scope.launch {
                                    isProcessing = true
                                    isUploadingScreenshot = true
                                    isAwaitingLiveConfirmation = true
                                    isErrorStatus = false
                                    statusMessage = "Uploading screenshot • Social India verifying..."
                                    if (trackedOrderId.isNotBlank()) {
                                        OnDevicePaymentTracker.recordUtrSubmitted(
                                            context = context,
                                            orderId = trackedOrderId,
                                            utrNumber = utrInput,
                                            appUsed = lastLaunchedAppLabel,
                                            title = title,
                                            amount = amountRupees,
                                            payeeUpi = activeUpiId
                                        )
                                    }

                                    val verifyRes = InHousePaymentVerificationRepository.uploadScreenshotAndTriggerVerification(
                                        context = context,
                                        paymentId = activePaymentId,
                                        screenshotUri = pickedUri,
                                        clientSubmittedUtr = utrInput
                                    )
                                    isUploadingScreenshot = false
                                    isProcessing = false

                                    verifyRes.onSuccess { record ->
                                        when (record.decision) {
                                            "APPROVED" -> {
                                                statusMessage = "Verified & Approved! Unlocking content..."
                                                isErrorStatus = false
                                            }
                                            "REJECTED" -> {
                                                if (trackedOrderId.isNotBlank()) {
                                                    OnDevicePaymentTracker.recordFailed(
                                                        context = context,
                                                        orderId = trackedOrderId,
                                                        appUsed = lastLaunchedAppLabel
                                                    )
                                                }
                                                isErrorStatus = true
                                                statusMessage = "Rejected: ${record.decisionReason.ifBlank { "Rule check failed" }}"
                                            }
                                            else -> {
                                                isErrorStatus = false
                                                statusMessage = "Submitted! Social India verifying — track in History."
                                            }
                                        }
                                    }.onFailure { err ->
                                        isErrorStatus = true
                                        statusMessage = err.localizedMessage ?: "Failed to upload screenshot for verification."
                                    }
                                }
                            },
                            enabled = !isCurrentlyVerifying && screenshotUri != null && remainingSeconds > 0L,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(50.dp)
                                .testTag("verify_screenshot_ai_button"),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF00E676),
                                disabledContainerColor = Color(0xFF00E676).copy(alpha = 0.28f)
                            )
                        ) {
                            if (isCurrentlyVerifying) {
                                CircularProgressIndicator(
                                    color = Color.Black,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("Social India verifying...", color = Color.Black, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Verified, contentDescription = null, tint = Color.Black)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Complete Payment & Submit",
                                    color = Color.Black,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp
                                )
                            }
                        }

                        // Direct 12-Digit UTR submission option when user prefers UTR-only
                        if (utrInput.length == 12 && screenshotUri == null) {
                            OutlinedButton(
                                onClick = {
                                    if (remainingSeconds <= 0L) {
                                        isErrorStatus = true
                                        statusMessage = "Session expired. Tap Refresh Expired Session below."
                                        return@OutlinedButton
                                    }
                                    val ord = activeOrder ?: return@OutlinedButton
                                    scope.launch {
                                        isProcessing = true
                                        isAwaitingLiveConfirmation = true
                                        isErrorStatus = false
                                        val res = SocialIndiaPaymentOrchestrator.submitUtrForVerification(
                                            order = ord,
                                            utrNumber = utrInput,
                                            upiIdUsed = activeUpiId,
                                            customNote = title
                                        )
                                        isProcessing = false
                                        res.onSuccess { updatedOrd ->
                                            OnDevicePaymentTracker.recordUtrSubmitted(
                                                context = context,
                                                orderId = updatedOrd.orderId,
                                                utrNumber = utrInput,
                                                appUsed = lastLaunchedAppLabel,
                                                title = title,
                                                amount = amountRupees,
                                                payeeUpi = activeUpiId
                                            )
                                            if (activePaymentId.isNotBlank()) {
                                                com.google.firebase.firestore.FirebaseFirestore.getInstance()
                                                    .collection("payments")
                                                    .document(activePaymentId)
                                                    .update(
                                                        mapOf(
                                                            "status" to "VERIFYING",
                                                            "clientSubmittedUtr" to utrInput,
                                                            "decisionReason" to "UTR #$utrInput submitted. Social India verifying.",
                                                            "updatedAt" to com.google.firebase.firestore.FieldValue.serverTimestamp()
                                                        )
                                                    )
                                            }
                                            statusMessage = "UTR #$utrInput submitted! Social India verifying — track in History."
                                            onUtrSubmitted(updatedOrd, utrInput)
                                        }.onFailure { err ->
                                            isAwaitingLiveConfirmation = false
                                            isErrorStatus = true
                                            statusMessage = err.localizedMessage ?: "Failed to submit UTR."
                                        }
                                    }
                                },
                                enabled = !isCurrentlyVerifying && activeOrder != null && remainingSeconds > 0L,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(46.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFF00E676))
                            ) {
                                Icon(Icons.Default.CheckCircleOutline, contentDescription = null, tint = Color(0xFF00E676), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Complete with UTR #$utrInput",
                                    color = Color(0xFF00E676),
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 13.sp
                                )
                            }
                        }

                        if (remainingSeconds <= 0L) {
                            OutlinedButton(
                                onClick = {
                                    statusMessage = null
                                    isErrorStatus = false
                                    sessionRefreshKey += 1
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(44.dp),
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, Color(0xFFFF5252))
                            ) {
                                Icon(Icons.Default.Refresh, contentDescription = null, tint = Color(0xFFFF5252), modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(8.dp))
                                Text("Refresh Expired Session", color = Color(0xFFFF5252), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))

            // Expandable "Recent Device Payments" Mini-History
            RecentDevicePaymentsMiniHistory(
                payments = trackedPayments,
                highlightOrderId = trackedOrderId
            )
        }
    }
}

/**
 * Branded "Social India Pay • Encrypted On-Device Checkout" header with pulsing shield animation.
 */
@Composable
fun SocialIndiaPayShieldHeader(
    brandTitle: String = "Social India Pay",
    brandSubtitle: String = "Encrypted On-Device Checkout",
    modifier: Modifier = Modifier
) {
    val infiniteTransition = rememberInfiniteTransition(label = "si_pay_shield_pulse")
    val pulseScale by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shield_scale"
    )
    val glowAlpha by infiniteTransition.animateFloat(
        initialValue = 0.14f,
        targetValue = 0.34f,
        animationSpec = infiniteRepeatable(
            animation = tween(1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "shield_glow"
    )

    Surface(
        color = Color(0xFF00E676).copy(alpha = glowAlpha * 0.55f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.45f)),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(22.dp)
                    .scale(pulseScale)
                    .clip(CircleShape)
                    .background(Color(0xFF00E676).copy(alpha = 0.22f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Default.Shield,
                    contentDescription = "Social India Pay Encrypted",
                    tint = Color(0xFF00E676),
                    modifier = Modifier.size(14.dp)
                )
            }
            Spacer(Modifier.width(8.dp))
            Text(
                text = "$brandTitle • $brandSubtitle",
                color = Color(0xFF00E676),
                fontSize = 11.sp,
                fontWeight = FontWeight.ExtraBold,
                letterSpacing = 0.2.sp
            )
        }
    }
}

/**
 * Live 4-step On-Device Payment Tracker status stepper:
 * Order Created -> UPI App Opened -> Submit UTR / Auto-Verify -> Unlocked
 */
@Composable
fun OnDevicePaymentStepper(
    currentStep: Int,
    isFailed: Boolean = false,
    statusLabel: String = "",
    appUsed: String = "",
    modifier: Modifier = Modifier
) {
    val steps = listOf(
        "Order Created",
        "UPI App Opened",
        "Submit UTR / Verify",
        "Unlocked"
    )
    val activeAccent = if (isFailed) Color(0xFFFF5252) else Color(0xFF00E676)

    Surface(
        color = Color(0xFF151926),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, activeAccent.copy(alpha = 0.28f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.TrackChanges,
                        contentDescription = null,
                        tint = activeAccent,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "On-Device Payment Tracker",
                        color = Color.White,
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
                if (statusLabel.isNotBlank()) {
                    Surface(
                        color = activeAccent.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = if (appUsed.isNotBlank() && currentStep in 1..2) "$statusLabel • $appUsed" else statusLabel,
                            color = activeAccent,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                steps.forEachIndexed { index, label ->
                    val isDone = index < currentStep || (currentStep == 3 && index == 3)
                    val isCurrent = index == currentStep && currentStep < 3
                    val dotColor = when {
                        isFailed && isCurrent -> Color(0xFFFF5252)
                        isDone -> Color(0xFF00E676)
                        isCurrent -> Color(0xFF29B6F6)
                        else -> Color.White.copy(alpha = 0.22f)
                    }

                    Column(
                        modifier = Modifier.weight(1f),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(20.dp)
                                .clip(CircleShape)
                                .background(dotColor.copy(alpha = if (isDone || isCurrent) 0.22f else 0.1f))
                                .border(1.4.dp, dotColor, CircleShape),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isDone) {
                                Icon(
                                    imageVector = Icons.Default.Check,
                                    contentDescription = null,
                                    tint = dotColor,
                                    modifier = Modifier.size(12.dp)
                                )
                            } else {
                                Text(
                                    text = "${index + 1}",
                                    color = dotColor,
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                            }
                        }
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = label,
                            color = if (isDone || isCurrent) Color.White else Color.White.copy(alpha = 0.45f),
                            fontSize = 9.sp,
                            fontWeight = if (isCurrent || isDone) FontWeight.Bold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            maxLines = 2,
                            lineHeight = 11.sp
                        )
                    }

                    if (index < steps.lastIndex) {
                        Box(
                            modifier = Modifier
                                .width(14.dp)
                                .height(2.dp)
                                .padding(bottom = 14.dp)
                                .background(
                                    if (index < currentStep) Color(0xFF00E676)
                                    else Color.White.copy(alpha = 0.16f)
                                )
                        )
                    }
                }
            }
        }
    }
}

/**
 * Quick UPI app launch pills (Google Pay, PhonePe, Paytm, BHIM / Any UPI).
 */
@Composable
fun QuickUpiAppPillsRow(
    onLaunchApp: (targetPackage: String?, appLabel: String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Quick Pay via Installed UPI Apps",
            color = Color.White.copy(alpha = 0.7f),
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            QuickUpiPill(
                label = "Google Pay",
                accent = Color(0xFF4285F4),
                onClick = { onLaunchApp(UpiPaymentManager.PKG_GPAY, "Google Pay") }
            )
            QuickUpiPill(
                label = "PhonePe",
                accent = Color(0xFF9C6BFF),
                onClick = { onLaunchApp(UpiPaymentManager.PKG_PHONEPE, "PhonePe") }
            )
            QuickUpiPill(
                label = "Paytm",
                accent = Color(0xFF00BAF2),
                onClick = { onLaunchApp(UpiPaymentManager.PKG_PAYTM, "Paytm") }
            )
            QuickUpiPill(
                label = "BHIM / Any UPI",
                accent = Color(0xFF00E676),
                onClick = { onLaunchApp(null, "BHIM / Any UPI") }
            )
        }
    }
}

@Composable
private fun QuickUpiPill(
    label: String,
    accent: Color,
    onClick: () -> Unit
) {
    Surface(
        color = accent.copy(alpha = 0.14f),
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(7.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Text(
                text = label,
                color = Color.White,
                fontSize = 11.5.sp,
                fontWeight = FontWeight.Bold
            )
        }
    }
}

/**
 * Expandable "Recent Device Payments" mini-history backed by OnDevicePaymentTracker.
 */
@Composable
fun RecentDevicePaymentsMiniHistory(
    payments: List<LocalTrackedPayment>,
    highlightOrderId: String = "",
    modifier: Modifier = Modifier
) {
    if (payments.isEmpty()) return

    var expanded by remember { mutableStateOf(false) }
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    Surface(
        color = Color(0xFF151926),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.08f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded },
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        imageVector = Icons.Default.History,
                        contentDescription = null,
                        tint = Color(0xFF64B5F6),
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(7.dp))
                    Text(
                        text = "Recent Device Payments (${payments.size})",
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                    contentDescription = null,
                    tint = Color.White.copy(alpha = 0.7f),
                    modifier = Modifier.size(18.dp)
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier.padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(7.dp)
                ) {
                    payments.take(6).forEach { entry ->
                        val statusColor = when (entry.statusEnum) {
                            LocalTrackedPaymentStatus.VERIFIED -> Color(0xFF00E676)
                            LocalTrackedPaymentStatus.UTR_SUBMITTED -> Color(0xFFFFD54F)
                            LocalTrackedPaymentStatus.APP_LAUNCHED,
                            LocalTrackedPaymentStatus.RETURNED_FROM_UPI -> Color(0xFF29B6F6)
                            LocalTrackedPaymentStatus.FAILED -> Color(0xFFFF5252)
                            LocalTrackedPaymentStatus.INITIATED -> Color.White.copy(alpha = 0.65f)
                        }
                        val isCurrent = highlightOrderId.isNotBlank() && entry.orderId == highlightOrderId
                        Surface(
                            color = if (isCurrent) Color(0xFF1E2638) else Color(0xFF10131C),
                            shape = RoundedCornerShape(10.dp),
                            border = BorderStroke(
                                0.8.dp,
                                if (isCurrent) Color(0xFF00E676).copy(alpha = 0.5f) else Color.White.copy(alpha = 0.08f)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = entry.title.ifBlank { "Social India Pay" },
                                        color = Color.White,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${entry.appUsed} • ${fmt.format(Date(entry.updatedAtMillis))}${if (entry.utrNumber.isNotBlank()) " • UTR ${entry.utrNumber}" else ""}",
                                        color = Color.White.copy(alpha = 0.58f),
                                        fontSize = 10.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(Modifier.width(8.dp))
                                Column(horizontalAlignment = Alignment.End) {
                                    Text(
                                        text = "₹${entry.amount.toInt()}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                    Text(
                                        text = entry.status,
                                        color = statusColor,
                                        fontSize = 9.sp,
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

@Composable
private fun AccountSwitchChip(
    label: String,
    upi: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = if (selected) Color(0xFF00E676).copy(alpha = 0.14f) else Color(0xFF10131C),
        border = BorderStroke(1.dp, if (selected) Color(0xFF00E676) else Color.White.copy(alpha = 0.12f)),
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(
                text = label,
                color = if (selected) Color(0xFF00E676) else Color.White,
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = upi,
                color = Color.White.copy(alpha = 0.58f),
                fontSize = 9.5.sp,
                fontFamily = FontFamily.Monospace,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun LiveAnimatedPaymentMonitorCard(
    isConfirmed: Boolean,
    utrNumber: String,
    amountRupees: Double
) {
    val infinite = rememberInfiniteTransition(label = "live_pay_pulse")
    val pulse by infinite.animateFloat(
        initialValue = 0.85f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(tween(800), RepeatMode.Reverse),
        label = "pulse"
    )
    val accent = if (isConfirmed) Color(0xFF00E676) else Color(0xFF00E5FF)
    Card(
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = accent.copy(alpha = 0.14f)),
        border = BorderStroke(1.2.dp, accent.copy(alpha = 0.6f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .scale(if (isConfirmed) 1.05f else pulse)
                        .clip(CircleShape)
                        .background(accent.copy(alpha = 0.25f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = if (isConfirmed) Icons.Default.CheckCircle else Icons.Default.Radar,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (isConfirmed) "Payment Confirmed! Auto-Unlocking..." else "Social India verifying payment...",
                        color = accent,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.5.sp
                    )
                    Text(
                        text = if (isConfirmed) "₹${String.format(Locale.US, "%.2f", amountRupees)} verified • Closing automatically"
                        else "UTR ${utrNumber.ifBlank { "submitted" }} • You can close & track status in History",
                        color = Color.White.copy(alpha = 0.8f),
                        fontSize = 11.5.sp
                    )
                }
            }
            if (!isConfirmed) {
                LinearProgressIndicator(
                    color = Color(0xFF00E5FF),
                    trackColor = Color.White.copy(alpha = 0.12f),
                    modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(4.dp))
                )
            }
        }
    }
}

@Composable
private fun InHouseAiVerificationResultCard(
    record: InHousePaymentRecord,
    onCloseAfterManualReview: () -> Unit,
    onRetryPayment: () -> Unit = {}
) {
    val decision = record.decision.ifBlank { record.status }
    val (accentColor, titleText, iconVec) = when (decision) {
        "APPROVED" -> Triple(Color(0xFF00E676), "APPROVED • Verified by Social India Pay", Icons.Default.CheckCircle)
        "REJECTED" -> Triple(Color(0xFFFF5252), "REJECTED • Verification Failed", Icons.Default.Cancel)
        "MANUAL_REVIEW" -> Triple(Color(0xFFFFB300), "PENDING • Social India verifying", Icons.Default.HourglassTop)
        else -> Triple(Color(0xFF29B6F6), "PENDING • Social India verifying...", Icons.Default.Autorenew)
    }

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("in_house_verification_result_card"),
        colors = CardDefaults.cardColors(containerColor = accentColor.copy(alpha = 0.12f)),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.2.dp, accentColor.copy(alpha = 0.55f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(iconVec, contentDescription = null, tint = accentColor, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = titleText,
                    color = accentColor,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 13.5.sp
                )
            }

            if (record.decisionReason.isNotBlank()) {
                Text(
                    text = record.decisionReason.replace("Admin", "Social India", ignoreCase = true),
                    color = Color.White.copy(alpha = 0.9f),
                    fontSize = 12.sp,
                    lineHeight = 16.sp
                )
            }

            val ai = record.aiResponse
            if (ai.utr.isNotBlank() || ai.amount != null || ai.confidence > 0.0) {
                Surface(
                    color = Color(0xFF10131C).copy(alpha = 0.75f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(10.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Extracted Receipt Data",
                                color = Color.White.copy(alpha = 0.7f),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "Confidence: ${(ai.confidence * 100).toInt()}%",
                                color = if (ai.confidence >= 0.85) Color(0xFF00E676) else Color(0xFFFFD54F),
                                fontSize = 11.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                        val displayAmt = ai.amount ?: record.extractedAmount
                        Text(
                            text = "UTR: ${ai.utr.ifBlank { record.extractedUtr.ifBlank { "Not detected" } }} • Amount: ${if (displayAmt != null) "₹${String.format(Locale.US, "%.2f", displayAmt)}" else "Pending"}",
                            color = Color.White,
                            fontSize = 11.5.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        Text(
                            text = "Payee UPI: ${ai.payeeUpi.ifBlank { "N/A" }} • Status: ${ai.statusText.ifBlank { "N/A" }}",
                            color = Color.White.copy(alpha = 0.8f),
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace
                        )
                    }
                }
            }

            if (decision == "MANUAL_REVIEW" || decision == "VERIFYING" || decision == "PENDING") {
                OutlinedButton(
                    onClick = onCloseAfterManualReview,
                    border = BorderStroke(1.dp, accentColor),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Done • Track in History",
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        fontSize = 12.sp
                    )
                }
            } else if (decision == "REJECTED") {
                Button(
                    onClick = onRetryPayment,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Retry Payment / Resubmit UTR & Screenshot",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.5.sp
                    )
                }
            }
        }
    }
}

private object IntentChooserHelper {
    fun create(target: Intent, title: String): Intent {
        return Intent.createChooser(target, title)
    }
}

@Composable
private fun TabPillButton(
    text: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(10.dp))
            .background(
                if (selected) Brush.horizontalGradient(listOf(Color(0xFF00E676), Color(0xFF00B0FF)))
                else Brush.horizontalGradient(listOf(Color.Transparent, Color.Transparent))
            )
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium,
            color = if (selected) Color.Black else Color.White.copy(alpha = 0.7f)
        )
    }
}

@Composable
private fun UpiAppLaunchCard(
    appName: String,
    accentColor: Color,
    badgeText: String,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        modifier = modifier
            .height(58.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
        color = Color(0xFF181D2B),
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(1.dp, accentColor.copy(alpha = 0.45f))
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .clip(CircleShape)
                    .background(accentColor.copy(alpha = 0.2f))
                    .border(1.dp, accentColor, CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = badgeText.take(2).uppercase(),
                    color = accentColor,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Black
                )
            }
            Spacer(Modifier.width(10.dp))
            Column {
                Text(
                    text = appName,
                    color = Color.White,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Instant UPI",
                    color = Color.White.copy(alpha = 0.5f),
                    fontSize = 10.sp
                )
            }
        }
    }
}
