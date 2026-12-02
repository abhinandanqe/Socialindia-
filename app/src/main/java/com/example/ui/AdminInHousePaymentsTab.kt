package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.repository.AdminAuditLogRecord
import com.example.repository.InHousePaymentRecord
import com.example.repository.InHousePaymentVerificationRepository
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun AdminInHousePaymentsSection(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var selectedFilter by remember { mutableStateOf("MANUAL_REVIEW") }
    var showAuditLogsView by remember { mutableStateOf(false) }
    var processingPaymentId by remember { mutableStateOf<String?>(null) }
    var dialogTarget by remember { mutableStateOf<Pair<InHousePaymentRecord, String>?>(null) }
    var adminReasonInput by remember { mutableStateOf("") }
    var adminUtrOverrideInput by remember { mutableStateOf("") }
    var fullscreenScreenshotUrl by remember { mutableStateOf<String?>(null) }

    val allPayments by remember {
        InHousePaymentVerificationRepository.observeAdminPaymentsQueue()
    }.collectAsState(initial = emptyList())

    val payments = remember(allPayments, selectedFilter) {
        if (selectedFilter == "ALL") {
            allPayments
        } else {
            allPayments.filter { rec ->
                rec.decision.equals(selectedFilter, ignoreCase = true) ||
                    rec.status.equals(selectedFilter, ignoreCase = true)
            }
        }
    }

    val auditLogs by remember {
        InHousePaymentVerificationRepository.observeAdminAuditLogs()
    }.collectAsState(initial = emptyList())

    // Fullscreen Screenshot Preview Dialog
    fullscreenScreenshotUrl?.let { imgUrl ->
        AlertDialog(
            onDismissRequest = { fullscreenScreenshotUrl = null },
            containerColor = Color(0xFF0F172A),
            titleContentColor = Color.White,
            title = { Text("Payment Screenshot Inspection", fontWeight = FontWeight.Bold, fontSize = 16.sp) },
            text = {
                AsyncImage(
                    model = imgUrl,
                    contentDescription = "Full UPI Screenshot",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 260.dp, max = 460.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
            },
            confirmButton = {
                TextButton(onClick = { fullscreenScreenshotUrl = null }) {
                    Text("Close", color = Color(0xFF00E676), fontWeight = FontWeight.Bold)
                }
            }
        )
    }

    // Approve / Reject Confirmation Dialog (writes to admin_logs)
    dialogTarget?.let { (payment, decision) ->
        val isApprove = decision == "APPROVED"
        AlertDialog(
            onDismissRequest = { if (processingPaymentId == null) dialogTarget = null },
            containerColor = Color(0xFF1E293B),
            titleContentColor = Color.White,
            textContentColor = Color.White,
            title = {
                Text(
                    text = if (isApprove) "Approve Payment (₹${payment.expectedAmount.toInt()})" else "Reject Payment (₹${payment.expectedAmount.toInt()})",
                    fontWeight = FontWeight.ExtraBold,
                    color = if (isApprove) Color(0xFF00E676) else Color(0xFFFF5252)
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        text = "Payment ID: ${payment.id}\nUser: @${payment.userName.ifBlank { payment.userId.take(8) }}\nAI Confidence: ${(payment.confidence * 100).toInt()}%",
                        fontSize = 12.sp,
                        color = Color(0xFFCBD5E1),
                        fontFamily = FontFamily.Monospace
                    )
                    OutlinedTextField(
                        value = adminUtrOverrideInput,
                        onValueChange = { adminUtrOverrideInput = it.filter { ch -> ch.isDigit() }.take(12) },
                        label = { Text("12-Digit UTR (Verified from Screenshot)") },
                        placeholder = { Text("e.g. 412389012345") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = adminReasonInput,
                        onValueChange = { adminReasonInput = it },
                        label = { Text("Admin Decision Note (Saved in admin_logs)") },
                        singleLine = false,
                        maxLines = 2,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        val currentTarget = payment
                        val currentDecision = decision
                        val note = adminReasonInput.trim().ifBlank {
                            if (isApprove) "Approved by Admin after manual screenshot & UTR review"
                            else "Rejected by Admin after manual screenshot review"
                        }
                        val verifiedUtr = adminUtrOverrideInput.trim()
                        dialogTarget = null
                        processingPaymentId = currentTarget.id
                        scope.launch {
                            val res = InHousePaymentVerificationRepository.adminResolveManualReviewPayment(
                                payment = currentTarget,
                                newDecision = currentDecision,
                                reason = note,
                                overrideUtr = verifiedUtr
                            )
                            processingPaymentId = null
                            res.onSuccess {
                                Toast.makeText(
                                    context,
                                    "Payment ${currentTarget.id} marked $currentDecision & logged to admin_logs!",
                                    Toast.LENGTH_LONG
                                ).show()
                            }.onFailure { err ->
                                Toast.makeText(
                                    context,
                                    "Admin action failed: ${err.localizedMessage}",
                                    Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isApprove) Color(0xFF16A34A) else Color(0xFFEF4444)
                    )
                ) {
                    Text(
                        text = if (isApprove) "Confirm Approve & Log" else "Confirm Reject & Log",
                        color = Color.White,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { dialogTarget = null }) {
                    Text("Cancel", color = Color.LightGray)
                }
            }
        )
    }

    Card(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(containerColor = Color(0xFF151F32)),
        border = BorderStroke(1.dp, Color(0xFF00E676).copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            Icons.Default.AutoAwesome,
                            contentDescription = null,
                            tint = Color(0xFF00E676),
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "NVIDIA Vision AI • Payment Verification (asia-south1)",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                    Text(
                        text = "Deterministic server rules + NVIDIA Vision API (MANUAL_REVIEW queue & admin_logs)",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp
                    )
                }

                OutlinedButton(
                    onClick = { showAuditLogsView = !showAuditLogsView },
                    shape = RoundedCornerShape(10.dp),
                    border = BorderStroke(1.dp, Color(0xFF38BDF8)),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 6.dp)
                ) {
                    Icon(
                        imageVector = if (showAuditLogsView) Icons.Default.ListAlt else Icons.Default.History,
                        contentDescription = null,
                        tint = Color(0xFF38BDF8),
                        modifier = Modifier.size(15.dp)
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        text = if (showAuditLogsView) "Queue (${payments.size})" else "admin_logs (${auditLogs.size})",
                        color = Color(0xFF38BDF8),
                        fontSize = 11.5.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }

            // Admin SocialIndia 3D Coin Price & Value Controller
            AdminSocialIndiaCoinPriceControlCard()

            if (showAuditLogsView) {
                AdminAuditLogsListSection(logs = auditLogs)
            } else {
                // Status Filter Chips
                val filters = listOf(
                    "MANUAL_REVIEW" to "MANUAL_REVIEW",
                    "APPROVED" to "APPROVED",
                    "REJECTED" to "REJECTED",
                    "VERIFYING" to "VERIFYING",
                    "ALL" to "ALL"
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(filters) { (key, label) ->
                        val selected = selectedFilter == key
                        FilterChip(
                            selected = selected,
                            onClick = { selectedFilter = key },
                            label = {
                                Text(
                                    text = label,
                                    fontSize = 11.5.sp,
                                    fontWeight = if (selected) FontWeight.ExtraBold else FontWeight.Medium
                                )
                            },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = Color(0xFF00E676).copy(alpha = 0.2f),
                                selectedLabelColor = Color(0xFF00E676),
                                containerColor = Color(0xFF0F172A),
                                labelColor = Color(0xFFCBD5E1)
                            )
                        )
                    }
                }

                if (payments.isEmpty()) {
                    Surface(
                        color = Color(0xFF0F172A),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(24.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "No payments in $selectedFilter state.",
                                color = Color(0xFF94A3B8),
                                fontSize = 13.sp
                            )
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        payments.forEach { payment ->
                            AdminInHousePaymentCard(
                                payment = payment,
                                isProcessing = processingPaymentId == payment.id,
                                onViewScreenshot = { url -> fullscreenScreenshotUrl = url },
                                onCopyUtr = { utr ->
                                    val cb = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cb?.setPrimaryClip(ClipData.newPlainText("UTR", utr))
                                    Toast.makeText(context, "Copied UTR: $utr", Toast.LENGTH_SHORT).show()
                                },
                                onApproveClick = {
                                    adminUtrOverrideInput = payment.extractedUtr.ifBlank {
                                        payment.aiResponse.utr.ifBlank { payment.clientSubmittedUtr }
                                    }
                                    adminReasonInput = "Verified screenshot & 12-digit UTR in MANUAL_REVIEW"
                                    dialogTarget = payment to "APPROVED"
                                },
                                onRejectClick = {
                                    adminUtrOverrideInput = payment.extractedUtr.ifBlank {
                                        payment.aiResponse.utr.ifBlank { payment.clientSubmittedUtr }
                                    }
                                    adminReasonInput = "Screenshot/UTR mismatch or invalid payment proof"
                                    dialogTarget = payment to "REJECTED"
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminInHousePaymentCard(
    payment: InHousePaymentRecord,
    isProcessing: Boolean,
    onViewScreenshot: (String) -> Unit,
    onCopyUtr: (String) -> Unit,
    onApproveClick: () -> Unit,
    onRejectClick: () -> Unit
) {
    val decision = payment.decision.ifBlank { payment.status }
    val badgeColor = when (decision) {
        "APPROVED" -> Color(0xFF00E676)
        "REJECTED" -> Color(0xFFFF5252)
        "MANUAL_REVIEW" -> Color(0xFFFFB300)
        else -> Color(0xFF38BDF8)
    }
    val ai = payment.aiResponse
    val checks = payment.ruleChecks
    val effectiveConf = if (ai.confidence > 0.0) ai.confidence else payment.confidence
    val confidencePct = (effectiveConf * 100).toInt()
    val dateFmt = remember { SimpleDateFormat("dd MMM yyyy, hh:mm:ss a", Locale.getDefault()) }

    Surface(
        color = Color(0xFF0F172A),
        shape = RoundedCornerShape(12.dp),
        border = BorderStroke(1.dp, badgeColor.copy(alpha = 0.4f)),
        modifier = Modifier
            .fillMaxWidth()
            .testTag("admin_in_house_payment_card_${payment.id}")
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            // Header Row: User, Product Type, Status & Confidence Badge
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (payment.userName.isNotBlank()) "@${payment.userName}" else "User: ${payment.userId.take(10)}",
                        color = Color.White,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                    Text(
                        text = "${payment.productType} • ID: ${payment.id}",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Surface(
                        color = if (confidencePct >= 85) Color(0xFF00E676).copy(alpha = 0.16f) else Color(0xFFFFB300).copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = "AI Conf: $confidencePct%",
                            color = if (confidencePct >= 85) Color(0xFF00E676) else Color(0xFFFFB300),
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                    Surface(
                        color = badgeColor.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(6.dp)
                    ) {
                        Text(
                            text = decision,
                            color = badgeColor,
                            fontSize = 10.5.sp,
                            fontWeight = FontWeight.ExtraBold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            // Expected Order vs AI Findings Comparison Box
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Screenshot Thumbnail (Tap to enlarge)
                if (payment.screenshotUrl.isNotBlank()) {
                    Box(
                        modifier = Modifier
                            .size(110.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Color(0xFF1E293B))
                            .clickable { onViewScreenshot(payment.screenshotUrl) }
                    ) {
                        AsyncImage(
                            model = payment.screenshotUrl,
                            contentDescription = "UPI Screenshot",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Surface(
                            color = Color.Black.copy(alpha = 0.65f),
                            shape = RoundedCornerShape(topStart = 8.dp),
                            modifier = Modifier.align(Alignment.BottomEnd)
                        ) {
                            Text(
                                text = "Tap Zoom",
                                color = Color.White,
                                fontSize = 9.sp,
                                modifier = Modifier.padding(horizontal = 5.dp, vertical = 2.dp)
                            )
                        }
                    }
                }

                // AI Extracted JSON Fields
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    val aiAmountLabel = ai.amount?.let { String.format(Locale.US, "%.2f", it) }
                        ?: if (payment.extractedAmount > 0.0) String.format(Locale.US, "%.2f", payment.extractedAmount) else "N/A"
                    Text(
                        text = "Order: ₹${String.format(Locale.US, "%.2f", payment.expectedAmount)} | AI Amount: ₹$aiAmountLabel",
                        color = Color(0xFF4ADE80),
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 13.sp
                    )
                    Text(
                        text = "Expected UPI: ${payment.expectedPayeeUpi}",
                        color = Color(0xFF94A3B8),
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "AI Payee UPI: ${ai.payeeUpi.ifBlank { payment.extractedPayeeUpi.ifBlank { "N/A" } }} (${ai.payeeName.ifBlank { payment.extractedPayeeName.ifBlank { "-" } }})",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    val displayUtr = payment.extractedUtr.ifBlank { ai.utr.ifBlank { payment.clientSubmittedUtr } }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "UTR: ${displayUtr.ifBlank { "Missing/Unreadable" }}",
                            color = Color(0xFFFFD54F),
                            fontWeight = FontWeight.Bold,
                            fontSize = 12.sp,
                            fontFamily = FontFamily.Monospace
                        )
                        if (displayUtr.isNotBlank()) {
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "[Copy]",
                                color = Color(0xFF00E676),
                                fontSize = 10.5.sp,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.clickable { onCopyUtr(displayUtr) }
                            )
                        }
                    }
                    Text(
                        text = "AI Txn ISO: ${ai.txnDatetime.ifBlank { payment.extractedTxnDatetime.ifBlank { "N/A" } }}",
                        color = Color(0xFFCBD5E1),
                        fontSize = 10.5.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "AI Status: ${ai.statusText.ifBlank { payment.extractedStatusText.ifBlank { "N/A" } }} • Model: ${ai.modelUsed.ifBlank { "NVIDIA Vision" }}${if (ai.usedOcrFallback) " (OCR Fallback)" else ""}",
                        color = Color(0xFF94A3B8),
                        fontSize = 10.sp
                    )
                }
            }

            // Deterministic Server Rule Check Chips
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val ruleItems = listOf(
                    "Deadline" to checks.deadlinePassed,
                    "UTR Format" to checks.utrValid,
                    "UTR Unique" to checks.utrUnique,
                    "Amount Match" to checks.amountMatched,
                    "Payee UPI" to checks.payeeUpiMatched,
                    "Time Window" to checks.txnDatetimeInWindow,
                    "Status Success" to checks.statusSuccess,
                    "Conf >= 0.85" to checks.confidencePassed
                )
                items(ruleItems) { (label, passed) ->
                    val chipColor = if (passed) Color(0xFF00E676) else Color(0xFFFF5252)
                    Surface(
                        color = chipColor.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(6.dp),
                        border = BorderStroke(0.8.dp, chipColor.copy(alpha = 0.45f))
                    ) {
                        Text(
                            text = "${if (passed) "✓" else "✗"} $label",
                            color = chipColor,
                            fontSize = 10.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 3.dp)
                        )
                    }
                }
            }

            if (payment.decisionReason.isNotBlank()) {
                Surface(
                    color = Color(0xFF1E293B),
                    shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "Server Decision Note: ${payment.decisionReason}",
                        color = Color(0xFFE2E8F0),
                        fontSize = 11.sp,
                        modifier = Modifier.padding(8.dp)
                    )
                }
            }

            if (payment.uploadedAtMs > 0L) {
                Text(
                    text = "Uploaded: ${dateFmt.format(Date(payment.uploadedAtMs))} • Deadline: ${dateFmt.format(Date(payment.paymentDeadlineMs))}",
                    color = Color(0xFF64748B),
                    fontSize = 10.sp
                )
            }

            // Approve / Reject Buttons for MANUAL_REVIEW (or pending verification)
            if (decision == "MANUAL_REVIEW" || payment.status == "MANUAL_REVIEW") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onApproveClick,
                        enabled = !isProcessing,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_approve_payment_${payment.id}")
                    ) {
                        Icon(Icons.Default.CheckCircle, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Approve & Log", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }

                    Button(
                        onClick = onRejectClick,
                        enabled = !isProcessing,
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444)),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("admin_reject_payment_${payment.id}")
                    ) {
                        Icon(Icons.Default.Cancel, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Reject & Log", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 12.5.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun AdminAuditLogsListSection(
    logs: List<AdminAuditLogRecord>
) {
    val dateFmt = remember { SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault()) }

    if (logs.isEmpty()) {
        Surface(
            color = Color(0xFF0F172A),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text("No admin_logs entries recorded yet.", color = Color(0xFF94A3B8), fontSize = 13.sp)
            }
        }
        return
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        logs.forEach { log ->
            val isApproved = log.newStatus == "APPROVED"
            val accent = if (isApproved) Color(0xFF00E676) else Color(0xFFFF5252)
            Surface(
                color = Color(0xFF0F172A),
                shape = RoundedCornerShape(10.dp),
                border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "${log.action} • ₹${log.amount.toInt()}",
                            color = accent,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.sp
                        )
                        Text(
                            text = if (log.createdAtMs > 0L) dateFmt.format(Date(log.createdAtMs)) else "",
                            color = Color(0xFF94A3B8),
                            fontSize = 10.sp
                        )
                    }
                    Text(
                        text = "Payment ID: ${log.paymentId} • UTR: ${log.utr.ifBlank { "N/A" }} • Transition: ${log.previousStatus} → ${log.newStatus}",
                        color = Color.White,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace
                    )
                    Text(
                        text = "Admin: ${log.adminEmail.ifBlank { log.adminId }} • Reason: ${log.reason}",
                        color = Color(0xFFCBD5E1),
                        fontSize = 11.sp
                    )
                }
            }
        }
    }
}

@Composable
fun AdminSocialIndiaCoinPriceControlCard(
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val liveCoinValueInr by com.example.repository.MonetizationRepository.liveCoinValueInrFlow.collectAsState()
    val liveCoinsPerInr by com.example.repository.MonetizationRepository.liveCoinsPerInrFlow.collectAsState()

    var oneCoinInrInput by remember(liveCoinValueInr) {
        mutableStateOf(
            if (liveCoinValueInr >= 1.0 && liveCoinValueInr % 1.0 == 0.0) {
                liveCoinValueInr.toInt().toString()
            } else {
                String.format(Locale.US, "%.2f", liveCoinValueInr)
            }
        )
    }
    var coinsPerInrInput by remember(liveCoinsPerInr) {
        mutableStateOf(
            if (liveCoinsPerInr >= 1.0 && liveCoinsPerInr % 1.0 == 0.0) {
                liveCoinsPerInr.toInt().toString()
            } else {
                String.format(Locale.US, "%.2f", liveCoinsPerInr)
            }
        )
    }
    var isSavingRate by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        try {
            com.example.repository.MonetizationRepository.getMonetizationSettings()
        } catch (_: Exception) {}
    }

    val previewCoinInr = oneCoinInrInput.toDoubleOrNull()?.takeIf { it > 0.0 } ?: liveCoinValueInr
    val previewCoinsFor29Inr = kotlin.math.ceil(29.0 / previewCoinInr).toLong().coerceAtLeast(1L)

    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = Color(0xFF0F172A),
        border = BorderStroke(1.2.dp, Color(0xFFFFD700).copy(alpha = 0.65f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    com.example.ui.components.SocialIndia3DCoin(size = 28.dp)
                    Column {
                        Text(
                            text = "SocialIndia 3D Coin की कीमत तय करें (Admin Control)",
                            color = Color(0xFFFFD700),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 13.5.sp
                        )
                        Text(
                            text = "Live Rate: 1 Coin = ₹${String.format(Locale.US, "%.2f", liveCoinValueInr)} • ₹29 Video = $previewCoinsFor29Inr Coins",
                            color = Color(0xFFCBD5E1),
                            fontSize = 11.sp
                        )
                    }
                }
            }

            // Quick Rate Presets
            val presets = listOf(
                Pair("10 Coins = ₹1 (₹0.10)", 0.10),
                Pair("5 Coins = ₹1 (₹0.20)", 0.20),
                Pair("2 Coins = ₹1 (₹0.50)", 0.50),
                Pair("1 Coin = ₹1", 1.00),
                Pair("1 Coin = ₹2", 2.00),
                Pair("1 Coin = ₹5", 5.00)
            )
            LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                items(presets) { (label, valInr) ->
                    val isSelected = kotlin.math.abs(previewCoinInr - valInr) < 0.005
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isSelected) Color(0xFFFFD700).copy(alpha = 0.22f) else Color(0xFF1E293B),
                        border = BorderStroke(
                            1.dp,
                            if (isSelected) Color(0xFFFFD700) else Color(0xFF334155)
                        ),
                        modifier = Modifier.clickable {
                            oneCoinInrInput = if (valInr >= 1.0) valInr.toInt().toString() else String.format(Locale.US, "%.2f", valInr)
                            val cPerInr = 1.0 / valInr
                            coinsPerInrInput = if (cPerInr >= 1.0 && cPerInr % 1.0 == 0.0) cPerInr.toInt().toString() else String.format(Locale.US, "%.2f", cPerInr)
                        }
                    ) {
                        Text(
                            text = label,
                            color = if (isSelected) Color(0xFFFFD700) else Color.White,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                    }
                }
            }

            // Two linked input boxes + Save button
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedTextField(
                    value = oneCoinInrInput,
                    onValueChange = { raw ->
                        val cleaned = raw.filter { it.isDigit() || it == '.' }.take(7)
                        oneCoinInrInput = cleaned
                        val parsed = cleaned.toDoubleOrNull()
                        if (parsed != null && parsed > 0.0) {
                            val inv = 1.0 / parsed
                            coinsPerInrInput = if (inv >= 1.0 && inv % 1.0 == 0.0) inv.toInt().toString() else String.format(Locale.US, "%.2f", inv)
                        }
                    },
                    label = { Text("1 Coin = ₹ (INR)", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFFFD700),
                        unfocusedBorderColor = Color(0xFF475569)
                    )
                )

                OutlinedTextField(
                    value = coinsPerInrInput,
                    onValueChange = { raw ->
                        val cleaned = raw.filter { it.isDigit() || it == '.' }.take(7)
                        coinsPerInrInput = cleaned
                        val parsed = cleaned.toDoubleOrNull()
                        if (parsed != null && parsed > 0.0) {
                            val inv = 1.0 / parsed
                            oneCoinInrInput = if (inv >= 1.0 && inv % 1.0 == 0.0) inv.toInt().toString() else String.format(Locale.US, "%.2f", inv)
                        }
                    },
                    label = { Text("₹1 में कितने Coins", fontSize = 11.sp) },
                    singleLine = true,
                    modifier = Modifier.weight(1f),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedTextColor = Color.White,
                        unfocusedTextColor = Color.White,
                        focusedBorderColor = Color(0xFFFFD700),
                        unfocusedBorderColor = Color(0xFF475569)
                    )
                )

                Button(
                    onClick = {
                        val newCoinInr = oneCoinInrInput.toDoubleOrNull()
                        if (newCoinInr == null || newCoinInr <= 0.0) {
                            Toast.makeText(context, "कृपया सही Coin कीमत डालें", Toast.LENGTH_SHORT).show()
                            return@Button
                        }
                        isSavingRate = true
                        scope.launch {
                            val ok = com.example.repository.MonetizationRepository.updateSocialIndiaCoinRate(newCoinInr)
                            isSavingRate = false
                            if (ok) {
                                Toast.makeText(
                                    context,
                                    "SocialIndia 3D Coin की कीमत अपडेट हो गई: 1 Coin = ₹${String.format(Locale.US, "%.2f", newCoinInr)}",
                                    Toast.LENGTH_LONG
                                ).show()
                            } else {
                                Toast.makeText(context, "Failed to update coin price", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    enabled = !isSavingRate,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFFFB300),
                        contentColor = Color.Black
                    ),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.height(52.dp)
                ) {
                    if (isSavingRate) {
                        CircularProgressIndicator(
                            color = Color.Black,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Text("Save Rate", fontWeight = FontWeight.ExtraBold, fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

