package com.example.ui.components

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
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
import coil.compose.AsyncImage
import com.example.model.PaymentOrder
import com.example.model.PaymentOrderStatus
import com.example.model.PaymentProductType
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
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUser = FirebaseAuth.getInstance().currentUser
    val userId = currentUser?.uid ?: ""
    val userName = currentUser?.displayName ?: ""

    val primaryUpi by UpiPaymentManager.primaryUpiIdFlow.collectAsState()
    val secondaryUpi by UpiPaymentManager.secondaryUpiIdFlow.collectAsState()
    val payeeName by UpiPaymentManager.payeeNameFlow.collectAsState()

    var useSecondaryUpi by remember { mutableStateOf(false) }
    val activeUpiId = if (useSecondaryUpi && secondaryUpi.isNotBlank()) secondaryUpi else primaryUpi

    var activeOrder by remember { mutableStateOf<PaymentOrder?>(null) }
    var activePaymentId by remember { mutableStateOf("") }
    var isCreatingOrder by remember { mutableStateOf(true) }
    var isProcessing by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableIntStateOf(0) } // 0 = QR & AI Screenshot Verification, 1 = 1-Tap UPI Apps
    var utrInput by remember { mutableStateOf("") }
    var statusMessage by remember { mutableStateOf<String?>(null) }
    var isErrorStatus by remember { mutableStateOf(false) }
    var qrBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var screenshotUri by remember { mutableStateOf<Uri?>(null) }
    var isUploadingScreenshot by remember { mutableStateOf(false) }
    var hasAutoTriggeredApproval by remember { mutableStateOf(false) }

    // Create backend payment order + in-house payments/{paymentId} session on open
    LaunchedEffect(userId, amountRupees, productType, productId, creatorId, contentId) {
        if (userId.isBlank()) {
            isCreatingOrder = false
            isErrorStatus = true
            statusMessage = "Please sign in to initiate an In-House UPI payment."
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
                    orderId = record.orderId,
                    userId = userId,
                    userName = userName,
                    productType = productType.name,
                    productId = productId,
                    creatorId = creatorId,
                    contentId = contentId,
                    targetTitle = title,
                    amountRupees = amountRupees,
                    amountMinorUnits = (amountRupees * 100).toLong(),
                    status = PaymentOrderStatus.CREATED.name
                )
            }
        }.onFailure { err ->
            isErrorStatus = true
            statusMessage = err.localizedMessage ?: "Could not initialize payment session."
        }
    }

    // Observe real-time payments/{paymentId} verification state from Firestore
    val livePaymentRecord by remember(activePaymentId) {
        InHousePaymentVerificationRepository.observePaymentVerification(activePaymentId)
    }.collectAsState(initial = null)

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

    // Auto-fulfill when server decision becomes APPROVED
    LaunchedEffect(livePaymentRecord?.decision, livePaymentRecord?.status) {
        val rec = livePaymentRecord ?: return@LaunchedEffect
        if ((rec.decision == "APPROVED" || rec.status == "APPROVED") && !hasAutoTriggeredApproval) {
            hasAutoTriggeredApproval = true
            val verifiedUtr = rec.extractedUtr.ifBlank { rec.aiResponse.utr.ifBlank { rec.clientSubmittedUtr } }
            val fulfilledOrder = (activeOrder ?: PaymentOrder(
                orderId = rec.orderId.ifBlank { rec.id },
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
                providerTxnId = verifiedUtr.ifBlank { rec.id }
            )
            Toast.makeText(
                context,
                "AI + Server Verification APPROVED! ₹${amountRupees.toInt()} unlocked.",
                Toast.LENGTH_LONG
            ).show()
            onPaymentVerified(fulfilledOrder)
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
        val data = result.data
        val rawResp = data?.getStringExtra("response")
            ?: data?.dataString
            ?: if (result.resultCode == Activity.RESULT_OK) "Status=SUBMITTED" else "Status=CANCELLED"

        val parsed = UpiPaymentManager.parseUpiResponse(rawResp)
        selectedTab = 0
        when (parsed.status) {
            "SUCCESS", "SUBMITTED" -> {
                isErrorStatus = false
                statusMessage = "Payment completed in UPI app! Now upload your payment screenshot below for instant AI + Server verification."
            }
            else -> {
                isErrorStatus = true
                statusMessage = "UPI app returned cancelled/incomplete. Pay via QR or any UPI app and upload the payment screenshot below."
            }
        }
    }

    fun launchUpiApp(targetPkg: String? = null, appLabel: String = "UPI App") {
        if (activePaymentId.isBlank() && activeOrder == null) {
            Toast.makeText(context, "Initializing payment session, please wait...", Toast.LENGTH_SHORT).show()
            return
        }
        try {
            val intent = UpiPaymentManager.buildUpiIntent(upiDeepLinkUri, targetPkg)
            if (intent.resolveActivity(context.packageManager) != null) {
                statusMessage = null
                upiIntentLauncher.launch(intent)
            } else if (targetPkg != null) {
                val genericIntent = UpiPaymentManager.buildUpiIntent(upiDeepLinkUri, null)
                if (genericIntent.resolveActivity(context.packageManager) != null) {
                    Toast.makeText(context, "$appLabel not found, opening installed UPI apps...", Toast.LENGTH_SHORT).show()
                    upiIntentLauncher.launch(IntentChooserHelper.create(genericIntent, "Pay ₹${amountRupees.toInt()} via UPI"))
                } else {
                    selectedTab = 0
                    isErrorStatus = false
                    statusMessage = "No UPI app installed on this device. Scan the Dynamic QR Code and upload the payment screenshot."
                }
            } else {
                selectedTab = 0
                isErrorStatus = false
                statusMessage = "No UPI app detected. Scan the QR Code below and upload your payment screenshot."
            }
        } catch (e: Exception) {
            selectedTab = 0
            isErrorStatus = false
            statusMessage = "Scan the QR Code below and upload your payment screenshot."
        }
    }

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
            // Header Badge
            Surface(
                color = Color(0xFF00E676).copy(alpha = 0.14f),
                shape = RoundedCornerShape(50),
                border = BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.4f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.VerifiedUser,
                        contentDescription = "In-House AI UPI Verification",
                        tint = Color(0xFF00E676),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "IN-HOUSE UPI • NVIDIA VISION AI VERIFICATION",
                        color = Color(0xFF00E676),
                        fontSize = 10.5.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                }
            }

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
                            if (activePaymentId.isNotBlank()) {
                                Text(
                                    text = "Payment ID: $activePaymentId",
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
                }
            }

            Spacer(Modifier.height(12.dp))

            // Real-Time Server & NVIDIA Vision AI Verification Status Card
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
                    text = "QR & AI Screenshot Verify",
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    modifier = Modifier.weight(1f)
                )
                TabPillButton(
                    text = "1-Tap UPI Apps",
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
                        Text("Creating in-house payment verification session...", color = Color.White.copy(alpha = 0.7f), fontSize = 13.sp)
                    }
                }
            } else if (selectedTab == 1) {
                // TAB 1: NATIVE UPI DEEP-LINK APPS (GPay, PhonePe, Paytm, BHIM)
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Step 1: Pay ₹${amountRupees.toInt()} via any installed UPI app, then take a screenshot of the payment success screen:",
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
                            text = "Back to QR & Screenshot AI Verification",
                            color = Color.White,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            } else {
                // TAB 0: DYNAMIC QR CODE + SCREENSHOT UPLOAD FOR NVIDIA VISION AI VERIFICATION
                Column(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Compact Scannable QR Container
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
                                text = "Scan & Pay ₹${amountRupees.toInt()} • Upload Screenshot Below",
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

                    // In-House Screenshot Upload + AI Verification Box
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
                                    text = "Upload UPI Payment Screenshot",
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
                                    text = "REQUIRED",
                                    color = Color(0xFF00E676),
                                    fontSize = 9.5.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }

                        Text(
                            text = "Our asia-south1 Cloud Function extracts Amount, Payee UPI, 12-Digit UTR, Timestamp & Status via NVIDIA Vision AI and validates them against server rules.",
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

                        // Optional 12-digit UTR hint field
                        OutlinedTextField(
                            value = utrInput,
                            onValueChange = { input ->
                                utrInput = input.filter { it.isDigit() }.take(12)
                            },
                            label = { Text("12-Digit UTR (Optional — AI auto-extracts from image)", fontSize = 11.sp) },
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

                        val iscurrentlyVerifying = isProcessing || isUploadingScreenshot || livePaymentRecord?.status == "VERIFYING"

                        Button(
                            onClick = {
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
                                    isErrorStatus = false
                                    statusMessage = "Uploading screenshot to asia-south1 & running NVIDIA Vision AI verification..."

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
                                                isErrorStatus = true
                                                statusMessage = "Rejected: ${record.decisionReason.ifBlank { "Rule check failed" }}"
                                            }
                                            else -> {
                                                isErrorStatus = false
                                                statusMessage = "Queued for MANUAL_REVIEW: ${record.decisionReason.ifBlank { "Sent to Admin review queue" }}"
                                            }
                                        }
                                    }.onFailure { err ->
                                        isErrorStatus = true
                                        statusMessage = err.localizedMessage ?: "Failed to upload screenshot for verification."
                                    }
                                }
                            },
                            enabled = !iscurrentlyVerifying && screenshotUri != null && remainingSeconds > 0L,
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
                            if (iscurrentlyVerifying) {
                                CircularProgressIndicator(
                                    color = Color.Black,
                                    strokeWidth = 2.dp,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text("AI + Server Verifying...", color = Color.Black, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(Icons.Default.Verified, contentDescription = null, tint = Color.Black)
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = "Verify Payment Screenshot with AI",
                                    color = Color.Black,
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 14.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun InHouseAiVerificationResultCard(
    record: InHousePaymentRecord,
    onCloseAfterManualReview: () -> Unit
) {
    val decision = record.decision.ifBlank { record.status }
    val (accentColor, titleText, iconVec) = when (decision) {
        "APPROVED" -> Triple(Color(0xFF00E676), "APPROVED • Verified by Server Rules", Icons.Default.CheckCircle)
        "REJECTED" -> Triple(Color(0xFFFF5252), "REJECTED • Verification Failed", Icons.Default.Cancel)
        "MANUAL_REVIEW" -> Triple(Color(0xFFFFB300), "MANUAL_REVIEW • Queued for Admin", Icons.Default.AdminPanelSettings)
        else -> Triple(Color(0xFF29B6F6), "VERIFYING • NVIDIA Vision AI + Rule Checks...", Icons.Default.Autorenew)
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
                    text = record.decisionReason,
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
                                text = "AI Extracted Data",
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
                        Text(
                            text = "UTR: ${ai.utr.ifBlank { record.extractedUtr.ifBlank { "Not detected" } }} • Amount: ₹${ai.amount ?: record.extractedAmount}",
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

            if (decision == "MANUAL_REVIEW") {
                Button(
                    onClick = onCloseAfterManualReview,
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFFB300)),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Done • Notify Me When Admin Approves",
                        color = Color.Black,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 12.5.sp
                    )
                }
            }
        }
    }
}

private object IntentChooserHelper {
    fun create(target: android.content.Intent, title: String): android.content.Intent {
        return android.content.Intent.createChooser(target, title)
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
