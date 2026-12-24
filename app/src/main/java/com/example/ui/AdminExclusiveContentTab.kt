package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.model.RepositoryManager
import com.example.repository.ExclusiveActionResult
import com.example.repository.ExclusiveContentRepository
import com.example.repository.ExclusivePurchaseRecord
import com.example.repository.InHousePaymentRecord
import com.example.repository.InHousePaymentVerificationRepository
import com.example.utils.MediaResolver
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class AdminExclusiveItem(
    val id: String,
    val contentType: String,
    val creatorId: String,
    val creatorUsername: String,
    val title: String,
    val thumbnailUrl: String,
    val priceInr: Double,
    val unlockCount: Int,
    val revenue: Double,
    val isRemoved: Boolean,
    val createdAt: Long
)

@Composable
fun AdminExclusiveContentTab() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val adminUid = RepositoryManager.getCurrentUserId()

    val purchases by remember {
        ExclusiveContentRepository.observeAdminExclusivePayments()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    val liveGatewayPayments by remember {
        InHousePaymentVerificationRepository.observeAdminPaymentsQueue()
    }.collectAsStateWithLifecycle(initialValue = emptyList())

    var exclusiveItems by remember { mutableStateOf<List<AdminExclusiveItem>>(emptyList()) }
    var subFilter by remember { mutableIntStateOf(0) } // 0 = Live Gateway UTR, 1 = Pending Orders, 2 = All Orders, 3 = Content
    var processingPurchaseId by remember { mutableStateOf<String?>(null) }
    var previewScreenshotUrl by remember { mutableStateOf<String?>(null) }

    DisposableEffect(Unit) {
        val db = RepositoryManager.firestore
        var postItems: List<AdminExclusiveItem> = emptyList()
        var storyItems: List<AdminExclusiveItem> = emptyList()

        fun publishCombined() {
            exclusiveItems = (postItems + storyItems).sortedByDescending { it.createdAt }
        }

        val postsSub = db.collection("posts")
            .whereEqualTo("isPaidPost", true)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    postItems = snap.documents.map { doc ->
                        val rawThumb = doc.getString("blurredThumbnailUrl")?.takeIf { it.isNotBlank() }
                            ?: doc.getString("thumbnailUrl")?.takeIf { it.isNotBlank() }
                            ?: doc.getString("postUrl").orEmpty()
                        AdminExclusiveItem(
                            id = doc.id,
                            contentType = if (doc.getString("mediaType") == "video") "REEL" else "POST",
                            creatorId = doc.getString("userId").orEmpty(),
                            creatorUsername = doc.getString("username").orEmpty().ifBlank { "creator" },
                            title = doc.getString("teaserCaption")?.ifBlank { doc.getString("caption") } ?: "Exclusive Post",
                            thumbnailUrl = MediaResolver.resolveImageUrl(rawThumb),
                            priceInr = doc.getDouble("postUnlockPrice") ?: doc.getDouble("premiumPrice") ?: 0.0,
                            unlockCount = (doc.getLong("unlockCount") ?: 0L).toInt(),
                            revenue = doc.getDouble("exclusiveRevenue") ?: 0.0,
                            isRemoved = doc.getBoolean("isRemovedByAdmin") ?: false,
                            createdAt = com.example.utils.coerceTimestampMillis(doc.get("createdAtMillis")) ?: 0L
                        )
                    }
                    publishCombined()
                }
            }

        val storiesSub = db.collection("stories")
            .whereEqualTo("isExclusiveContent", true)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    storyItems = snap.documents.map { doc ->
                        val rawThumb = doc.getString("blurredThumbnailUrl")?.takeIf { it.isNotBlank() }
                            ?: doc.getString("mediaUrl").orEmpty()
                        AdminExclusiveItem(
                            id = doc.id,
                            contentType = "STORY",
                            creatorId = doc.getString("userId").orEmpty(),
                            creatorUsername = doc.getString("mentionedUsername").orEmpty().ifBlank { "creator" },
                            title = doc.getString("teaserCaption")?.ifBlank { doc.getString("textOverlay") } ?: "Exclusive Story",
                            thumbnailUrl = MediaResolver.resolveImageUrl(rawThumb),
                            priceInr = doc.getDouble("exclusivePrice") ?: 0.0,
                            unlockCount = (doc.getLong("unlockCount") ?: 0L).toInt(),
                            revenue = doc.getDouble("exclusiveRevenue") ?: 0.0,
                            isRemoved = doc.getBoolean("isRemovedByAdmin") ?: false,
                            createdAt = doc.getDate("timestamp")?.time ?: 0L
                        )
                    }
                    publishCombined()
                }
            }

        onDispose {
            postsSub.remove()
            storiesSub.remove()
        }
    }

    val liveExclusiveGatewayRows = remember(liveGatewayPayments) {
        liveGatewayPayments.filter {
            it.status != "PENDING_UPLOAD" && (
                it.productType.contains("EXCLUSIVE", ignoreCase = true) ||
                    it.productType.contains("INDIVIDUAL_POST", ignoreCase = true) ||
                    it.productType.contains("WALLET", ignoreCase = true) ||
                    it.productType.contains("CREATOR_TIP", ignoreCase = true) ||
                    it.contentId.isNotBlank()
                )
        }
    }
    val liveGatewayPendingCount = remember(liveExclusiveGatewayRows) {
        liveExclusiveGatewayRows.count { it.decision != "APPROVED" && it.status != "APPROVED" && it.decision != "REJECTED" && it.status != "REJECTED" }
    }
    val pendingPurchases = remember(purchases) {
        purchases.filter { it.adminPayoutStatus == "pending" || it.status == "pending_approval" || it.status == "PENDING" }
    }
    val totalGrossRevenue = remember(purchases) {
        purchases.filter { it.status == "approved" || it.status == "COMPLETED" }.sumOf { it.amount }
    }
    val fmt = remember { SimpleDateFormat("dd MMM, hh:mm a", Locale.getDefault()) }

    if (previewScreenshotUrl != null) {
        androidx.compose.ui.window.Dialog(onDismissRequest = { previewScreenshotUrl = null }) {
            Card(shape = RoundedCornerShape(16.dp), colors = CardDefaults.cardColors(containerColor = Color(0xFF0E121E))) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    AsyncImage(
                        model = previewScreenshotUrl,
                        contentDescription = "UTR Screenshot Proof",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxWidth().heightIn(max = 420.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Button(onClick = { previewScreenshotUrl = null }, modifier = Modifier.fillMaxWidth()) {
                        Text("Close Preview")
                    }
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "exclusive_admin_summary") {
            Card(
                shape = RoundedCornerShape(14.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1A1B26)),
                border = BorderStroke(1.dp, Color(0xFFFFD54F).copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFFD54F), modifier = Modifier.size(20.dp))
                        Text("Exclusive Content Control Center", fontWeight = FontWeight.Bold, fontSize = 15.sp, color = Color.White)
                    }
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SummaryStatTile("Paid Items", "${exclusiveItems.size}", Color(0xFF60A5FA), Modifier.weight(1f))
                        SummaryStatTile("Live UTR", "${liveGatewayPendingCount + pendingPurchases.size}", Color(0xFFFBBF24), Modifier.weight(1f))
                        SummaryStatTile("Revenue", "₹${totalGrossRevenue.toInt()}", Color(0xFF34D399), Modifier.weight(1f))
                    }
                }
            }
        }

        item(key = "exclusive_admin_subtabs") {
            LazyRow(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val tabs = listOf(
                    "Live UTR (${liveExclusiveGatewayRows.size})",
                    "Pending (${pendingPurchases.size})",
                    "All Orders (${purchases.size})",
                    "Content (${exclusiveItems.size})"
                )
                itemsIndexed(tabs) { idx, label ->
                    val selected = subFilter == idx
                    FilterChip(
                        selected = selected,
                        onClick = { subFilter = idx },
                        label = { Text(label, fontSize = 11.5.sp, fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium) }
                    )
                }
            }
        }

        if (subFilter == 0) {
            if (liveExclusiveGatewayRows.isEmpty()) {
                item(key = "no_live_gateway") {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No real-time UTR / Screenshot proofs yet", color = Color(0xFF94A3B8))
                    }
                }
            } else {
                itemsIndexed(liveExclusiveGatewayRows, key = { idx, item -> "gw_${item.id}_$idx" }) { _, pay ->
                    val isFinal = pay.decision == "APPROVED" || pay.status == "APPROVED" || pay.decision == "REJECTED" || pay.status == "REJECTED"
                    val isBusy = processingPurchaseId == pay.id
                    val displayUtr = pay.extractedUtr.ifBlank { pay.clientSubmittedUtr }.ifBlank { "Awaiting UTR" }
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E2230)),
                        border = BorderStroke(1.dp, if (!isFinal) Color(0xFF00E5FF).copy(alpha = 0.4f) else Color.White.copy(alpha = 0.08f)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                if (pay.screenshotUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = pay.screenshotUrl,
                                        contentDescription = "Receipt Screenshot",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .size(54.dp)
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable { previewScreenshotUrl = pay.screenshotUrl }
                                    )
                                }
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "@${pay.userName.ifBlank { pay.userId.take(6) }} • ${pay.productType}",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "UTR: $displayUtr • ${pay.decision.ifBlank { pay.status }}",
                                        color = Color(0xFF00E5FF),
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = fmt.format(Date(maxOf(pay.uploadedAtMs, pay.createdAtMs))),
                                        color = Color(0xFF94A3B8),
                                        fontSize = 10.5.sp
                                    )
                                }
                                Text(
                                    text = "₹${pay.expectedAmount.toInt()}",
                                    color = Color(0xFF34D399),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp
                                )
                            }
                            if (!isFinal) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = {
                                            processingPurchaseId = pay.id
                                            scope.launch {
                                                val res = InHousePaymentVerificationRepository.adminResolveManualReviewPayment(
                                                    payment = pay,
                                                    newDecision = "APPROVED",
                                                    reason = "Approved live by Admin"
                                                )
                                                processingPurchaseId = null
                                                Toast.makeText(
                                                    context,
                                                    if (res.isSuccess) "Confirmed & unlocked live!" else (res.exceptionOrNull()?.message ?: "Failed"),
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        enabled = !isBusy,
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                        modifier = Modifier.weight(1f).height(36.dp)
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Approve", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            processingPurchaseId = pay.id
                                            scope.launch {
                                                val res = InHousePaymentVerificationRepository.adminResolveManualReviewPayment(
                                                    payment = pay,
                                                    newDecision = "REJECTED",
                                                    reason = "Rejected by Admin — please submit valid UTR/Screenshot"
                                                )
                                                processingPurchaseId = null
                                                Toast.makeText(
                                                    context,
                                                    if (res.isSuccess) "Rejected — Retry shown to user" else "Failed",
                                                    Toast.LENGTH_SHORT
                                                ).show()
                                            }
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier.weight(1f).height(36.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFFF5252), modifier = Modifier.size(15.dp))
                                        Spacer(Modifier.width(4.dp))
                                        Text("Reject", color = Color(0xFFFF5252), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else if (subFilter == 1 || subFilter == 2) {
            val rows = if (subFilter == 1) pendingPurchases else purchases
            if (rows.isEmpty()) {
                item(key = "no_exclusive_orders") {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No exclusive purchases found", color = Color(0xFF94A3B8))
                    }
                }
            } else {
                itemsIndexed(rows, key = { idx, item -> "ep_${item.id}_$idx" }) { _, rec ->
                    val isPending = rec.adminPayoutStatus == "pending" || rec.status == "pending_approval" || rec.status == "PENDING"
                    val isBusy = processingPurchaseId == rec.id
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E2230)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween, modifier = Modifier.fillMaxWidth()) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "@${rec.buyerUsername.ifBlank { "fan" }} → @${rec.creatorUsername.ifBlank { "creator" }}",
                                        color = Color.White,
                                        fontWeight = FontWeight.Bold,
                                        fontSize = 13.5.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${rec.contentType} • Ref: ${rec.transactionRef.ifBlank { rec.id.take(12) }} • ${fmt.format(Date(rec.timestamp))}",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                }
                                Text(
                                    text = "₹${rec.amount.toInt()}",
                                    color = Color(0xFF34D399),
                                    fontWeight = FontWeight.ExtraBold,
                                    fontSize = 16.sp
                                )
                            }
                            if (isPending) {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                                    Button(
                                        onClick = {
                                            processingPurchaseId = rec.id
                                            scope.launch {
                                                val res = ExclusiveContentRepository.adminApproveExclusivePayment(rec.id, adminUid)
                                                processingPurchaseId = null
                                                val msg = when (res) {
                                                    is ExclusiveActionResult.Success -> res.message
                                                    is ExclusiveActionResult.Failure -> res.message
                                                }
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        enabled = !isBusy,
                                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF10B981)),
                                        modifier = Modifier.weight(1f).height(38.dp)
                                    ) {
                                        Icon(Icons.Default.Check, contentDescription = null, modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Approve", fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            processingPurchaseId = rec.id
                                            scope.launch {
                                                val res = ExclusiveContentRepository.adminRejectExclusivePayment(rec.id, adminUid)
                                                processingPurchaseId = null
                                                val msg = when (res) {
                                                    is ExclusiveActionResult.Success -> res.message
                                                    is ExclusiveActionResult.Failure -> res.message
                                                }
                                                Toast.makeText(context, msg, Toast.LENGTH_SHORT).show()
                                            }
                                        },
                                        enabled = !isBusy,
                                        modifier = Modifier.weight(1f).height(38.dp)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = null, tint = Color(0xFFFF5252), modifier = Modifier.size(16.dp))
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text("Reject", color = Color(0xFFFF5252), fontSize = 12.sp)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        } else {
            if (exclusiveItems.isEmpty()) {
                item(key = "no_exclusive_items") {
                    Box(modifier = Modifier.fillMaxWidth().padding(32.dp), contentAlignment = Alignment.Center) {
                        Text("No Exclusive Posts or Stories yet", color = Color(0xFF94A3B8))
                    }
                }
            } else {
                itemsIndexed(exclusiveItems, key = { idx, item -> "ei_${item.id}_$idx" }) { _, item ->
                    Card(
                        shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E2230)),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF11131B)),
                                contentAlignment = Alignment.Center
                            ) {
                                if (item.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = item.title,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                } else {
                                    Icon(Icons.Default.Lock, contentDescription = null, tint = Color(0xFFFFD54F))
                                }
                            }
                            Column(modifier = Modifier.weight(1f)) {
                                Text("@${item.creatorUsername} • ${item.contentType}", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Text(item.title, color = Color(0xFF94A3B8), fontSize = 11.5.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text("₹${item.priceInr.toInt()} • ${item.unlockCount} unlocks • ₹${item.revenue.toInt()}", color = Color(0xFF34D399), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                            }
                            IconButton(
                                onClick = {
                                    val col = if (item.contentType == "STORY") "stories" else "posts"
                                    val nextState = !item.isRemoved
                                    RepositoryManager.firestore.collection(col).document(item.id)
                                        .update("isRemovedByAdmin", nextState)
                                        .addOnSuccessListener {
                                            Toast.makeText(
                                                context,
                                                if (nextState) "Exclusive item hidden" else "Exclusive item restored",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                }
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Delete,
                                    contentDescription = "Moderate",
                                    tint = if (item.isRemoved) Color(0xFF94A3B8) else Color(0xFFFF5252)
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
private fun SummaryStatTile(label: String, value: String, accent: Color, modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(10.dp),
        color = Color(0xFF0F131D),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(10.dp)) {
            Text(label, color = Color(0xFF94A3B8), fontSize = 11.sp)
            Text(value, color = accent, fontWeight = FontWeight.Bold, fontSize = 16.sp)
        }
    }
}
