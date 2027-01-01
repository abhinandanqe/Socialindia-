package com.example.ui

import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.TabRowDefaults.tabIndicatorOffset
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil.compose.SubcomposeAsyncImage
import com.example.model.DepositRequest
import com.example.model.IndianBank
import com.example.model.IndianBanksData
import com.example.model.MonetizationSettings
import com.example.model.RepositoryManager
import com.example.model.UniversalTransaction
import com.example.model.VideoEarningItem
import com.example.model.WithdrawalRequest
import com.example.repository.MonetizationRepository
import com.example.utils.SoundManager
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.*

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WalletScreen(
    onBack: () -> Unit,
    onNavigateToMonetization: () -> Unit = {},
    onNavigateToExclusiveRequests: () -> Unit = {}
) {
    if (com.example.ui.PublicAccess.transactionsPaused) {
        com.example.ui.PausedTransactions(onBack)
        return
    }
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val currentUid = RepositoryManager.getCurrentUserId()
    var userId by remember { mutableStateOf(currentUid) }

    var inrBalance by remember { mutableDoubleStateOf(0.0) }
    var pendingBalance by remember { mutableDoubleStateOf(0.0) }
    var coinsBalance by remember { mutableLongStateOf(0L) }
    var followerCount by remember { mutableLongStateOf(0L) }
    var isUserMonetized by remember { mutableStateOf(false) }
    var monetizationStatus by remember { mutableStateOf("NOT_ELIGIBLE") }
    var monetizationRequested by remember { mutableStateOf(false) }
    val monetizationSettings by MonetizationRepository.observeMonetizationSettings().collectAsState(initial = MonetizationSettings())
    val authMonFlow = remember(userId) {
        val uid = if (userId.isNotEmpty()) userId else RepositoryManager.getCurrentUserId()
        MonetizationRepository.getAuthoritativeMonetizationFlow(uid)
    }
    val authMonDoc by authMonFlow.collectAsState(initial = null)
    val effectiveMonetized = isUserMonetized ||
        monetizationStatus.equals("ACTIVE", ignoreCase = true) ||
        monetizationStatus.equals("APPROVED", ignoreCase = true) ||
        authMonDoc?.status.equals("ACTIVE", ignoreCase = true) ||
        authMonDoc?.status.equals("APPROVED", ignoreCase = true)
    val isMonetizationPending = !effectiveMonetized && (
        monetizationRequested ||
        monetizationStatus.equals("PENDING", ignoreCase = true) ||
        monetizationStatus.equals("REQUESTED", ignoreCase = true) ||
        monetizationStatus.equals("Under Review", ignoreCase = true) ||
        authMonDoc?.status.equals("PENDING", ignoreCase = true) ||
        authMonDoc?.status.equals("REQUESTED", ignoreCase = true)
    )
    val minFollowersReq = monetizationSettings.minFollowersForMonetization.coerceAtLeast(1)
    var isLoading by remember { mutableStateOf(false) }

    // Linked Bank Account & Creator UPI ID state
    var availableBanks by remember { mutableStateOf<List<IndianBank>>(IndianBanksData.DEFAULT_BANKS) }
    var selectedBank by remember { mutableStateOf<IndianBank?>(null) }
    var bankAccountHolder by remember { mutableStateOf("") }
    var bankAccountNumber by remember { mutableStateOf("") }
    var bankIfscCode by remember { mutableStateOf("") }
    var creatorUpiId by remember { mutableStateOf("") }
    var currentUsername by remember { mutableStateOf("") }
    var isBankLinked by remember { mutableStateOf(false) }
    var isUpiLinked by remember { mutableStateOf(false) }
    var isWalletLocked by remember { mutableStateOf(false) }
    var walletLockReason by remember { mutableStateOf("") }

    // History and Lists
    var allTransactions by remember { mutableStateOf<List<UniversalTransaction>>(emptyList()) }
    var videoEarningsList by remember { mutableStateOf<List<VideoEarningItem>>(emptyList()) }

    // Dialogs
    var showBankSelectorDialog by remember { mutableStateOf(false) }
    var showConvertCoinsDialog by remember { mutableStateOf(false) }
    var showConvertInrToCoinsDialog by remember { mutableStateOf(false) }
    var showWithdrawDialog by remember { mutableStateOf(false) }
    var showDepositDialog by remember { mutableStateOf(false) }
    var activeUpiDepositAmount by remember { mutableStateOf<Double?>(null) }
    var showCommerce20Sheet by remember { mutableStateOf(false) }
    var selectedVideoDetail by remember { mutableStateOf<VideoEarningItem?>(null) }
    var selectedWalletTab by remember { mutableIntStateOf(0) } // 0: All History, 1: Per-Video Earnings

    if (showCommerce20Sheet) {
        com.example.ui.components.CreatorCommerce20Sheet(onDismiss = { showCommerce20Sheet = false })
    }

    // Input States
    var withdrawAmountText by remember { mutableStateOf("") }
    var depositAmountText by remember { mutableStateOf("100") }
    var depositUtrText by remember { mutableStateOf("") }
    var coinsToConvertText by remember { mutableStateOf("") }
    var inrToConvertText by remember { mutableStateOf("") }
    var depositScreenshotUri by remember { mutableStateOf<Uri?>(null) }
    var isProcessingAction by remember { mutableStateOf(false) }

    val lazyListState = rememberLazyListState()

    val imagePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        depositScreenshotUri = uri
    }

    val dateFormatter = remember { SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault()) }

    val refreshWalletData: suspend () -> Unit = {
        val rawUid = if (userId.isNotEmpty()) userId else RepositoryManager.getCurrentUserId()
        val liveAuthUid = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        val effectiveUid = com.example.utils.resolveVerifiedAuthUid(rawUid, liveAuthUid)
        if (effectiveUid.isNotEmpty()) {
            try {
                availableBanks = IndianBanksData.fetchBanks()
            } catch (_: Exception) {}

            try {
                kotlinx.coroutines.supervisorScope {
                    val userDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "users query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("users").document(effectiveUid).get().await()
                        }
                    }
                    val withdrawalsDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "withdrawals query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("withdrawals")
                                .whereEqualTo("userId", effectiveUid).get().await()
                        }
                    }
                    val depositsDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "deposit_requests query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("deposit_requests")
                                .whereEqualTo("userId", effectiveUid).get().await()
                        }
                    }
                    val rcvGiftsDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "gifts(received) query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("gifts")
                                .whereEqualTo("receiverId", effectiveUid).get().await()
                        }
                    }
                    val sentGiftsDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "gifts(sent) query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("gifts")
                                .whereEqualTo("senderId", effectiveUid).get().await()
                        }
                    }
                    val convDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "wallet_conversions query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("wallet_conversions")
                                .whereEqualTo("userId", effectiveUid).get().await()
                        }
                    }
                    val postsDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "posts query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("posts")
                                .whereEqualTo("userId", effectiveUid).get().await()
                        }
                    }
                    val exclusiveBuyerDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "exclusive_purchases(buyer) query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("exclusive_purchases")
                                .whereEqualTo("buyerId", effectiveUid).get().await()
                        }
                    }
                    val exclusiveCreatorDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "exclusive_purchases(creator) query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("exclusive_purchases")
                                .whereEqualTo("creatorId", effectiveUid).get().await()
                        }
                    }
                    val walletTxnsDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "wallet_transactions query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("wallet_transactions")
                                .whereEqualTo("userId", effectiveUid).get().await()
                        }
                    }
                    val inHousePaymentsDeferred = async {
                        com.example.utils.safeFirestoreOrNull(
                            onError = { android.util.Log.w("WalletScreen", "payments query failed: ${it.message}") }
                        ) {
                            RepositoryManager.firestore.collection("payments")
                                .whereEqualTo("userId", effectiveUid).get().await()
                        }
                    }

                    val walletSnap = com.example.repository.ExclusiveContentRepository.ensureWalletDocument(effectiveUid)
                    val userDoc = userDeferred.await()
                    if (userDoc != null && userDoc.exists()) {
                        val uWallet = userDoc.getDouble("walletBalance") ?: (userDoc.getDouble("earnings") ?: 0.0)
                        val uPend = userDoc.getDouble("pendingBalance") ?: 0.0
                        val uCoins = userDoc.getLong("coins") ?: (userDoc.getDouble("coins")?.toLong())
                        inrBalance = walletSnap.availableBalance.coerceAtLeast(0.0)
                        pendingBalance = walletSnap.pendingBalance.coerceAtLeast(0.0)
                        coinsBalance = walletSnap.coinsBalance.coerceAtLeast(0L)
                        followerCount = userDoc.getLong("followerCount") ?: 0L
                        isUserMonetized = userDoc.getBoolean("isMonetized") ?: false
                        monetizationStatus = userDoc.getString("monetizationStatus") ?: if (isUserMonetized) "ACTIVE" else "NOT_ELIGIBLE"
                        monetizationRequested = userDoc.getBoolean("monetizationRequested") ?: false
                        currentUsername = userDoc.getString("username") ?: (userDoc.getString("name") ?: "")
                        isWalletLocked = userDoc.getBoolean("walletLocked") ?: false
                        walletLockReason = userDoc.getString("walletLockReason") ?: ""
                        val savedBankName = userDoc.getString("bankName") ?: ""
                        bankAccountNumber = userDoc.getString("bankAccountNumber") ?: ""
                        bankIfscCode = userDoc.getString("bankIfscCode") ?: ""
                        bankAccountHolder = userDoc.getString("bankAccountHolder") ?: ""
                        creatorUpiId = userDoc.getString("upiId") ?: (userDoc.getString("creatorUpiId") ?: "")

                        selectedBank = availableBanks.find {
                            it.name.equals(savedBankName, ignoreCase = true) || it.code.equals(savedBankName, ignoreCase = true)
                        } ?: if (savedBankName.isNotEmpty()) availableBanks.firstOrNull() else null

                        isBankLinked = bankAccountNumber.isNotEmpty() && selectedBank != null
                        isUpiLinked = creatorUpiId.contains("@")
                    }

                    val withdrawalsSnap = withdrawalsDeferred.await()
                    val wList = withdrawalsSnap?.documents.orEmpty().map { doc ->
                        val req = doc.toObject(WithdrawalRequest::class.java)
                        val idVal = doc.id
                        val ts = req?.timestamp ?: System.currentTimeMillis()
                        val amt = req?.amount ?: 0.0
                        val isUpi = req?.payoutMethod == "UPI" || (!req?.upiId.isNullOrBlank() && req?.accountNumber.isNullOrBlank())
                        val utrSuffix = if (!req?.utrReference.isNullOrBlank()) " • UTR: ${req?.utrReference}" else ""
                        UniversalTransaction(
                            id = idVal,
                            title = if (isUpi) "UPI Creator Payout" else "Bank Creator Payout",
                            subtitle = if (isUpi) "UPI: ${req?.upiId}$utrSuffix" else "${req?.bankName ?: "Bank"} (A/C: ••••${(req?.accountNumber ?: "").takeLast(4)})$utrSuffix",
                            amountText = "-₹${String.format(Locale.US, "%.2f", amt)}",
                            formattedDate = dateFormatter.format(Date(ts)),
                            isCredit = false,
                            status = req?.status ?: "Pending",
                            category = "WITHDRAWAL",
                            timestamp = ts
                        )
                    }

                    val depositsSnap = depositsDeferred.await()
                    val dList = depositsSnap?.documents.orEmpty().map { doc ->
                    val req = doc.toObject(DepositRequest::class.java)
                    val idVal = doc.id
                    val ts = req?.timestamp ?: System.currentTimeMillis()
                    val amt = req?.amount ?: 0.0
                    val utrInfo = if (!req?.utrNumber.isNullOrBlank()) "UTR: ${req?.utrNumber}" else "UPI / Bank Transfer"
                    UniversalTransaction(
                        id = idVal,
                        title = "Wallet UPI Top-Up",
                        subtitle = utrInfo,
                        amountText = "+₹${String.format(Locale.US, "%.2f", amt)}",
                        formattedDate = dateFormatter.format(Date(ts)),
                        isCredit = true,
                        status = req?.status ?: "Pending",
                        category = "DEPOSIT",
                        timestamp = ts
                    )
                }

                val giftsSnap = rcvGiftsDeferred.await()
                val gList = giftsSnap?.documents.orEmpty().map { doc ->
                    val g = doc.toObject(com.example.model.GiftTransaction::class.java)
                    val idVal = doc.id
                    val ts = g?.timestamp ?: System.currentTimeMillis()
                    val grossCoins = g?.coins ?: 0
                    val netInr = doc.getDouble("netCreatorAmount") ?: (grossCoins * 0.90)
                    val cType = (doc.getString("contentType") ?: "LIVE").uppercase(Locale.ROOT)
                    val titleStr = when (cType) {
                        "REEL" -> "Reel Tip Received"
                        "POST" -> "Post Tip Received"
                        "STORY" -> "Story Tip Received"
                        else -> "Live Gift Received"
                    }
                    UniversalTransaction(
                        id = idVal,
                        title = titleStr,
                        subtitle = "${g?.giftName ?: "Gift"} ${g?.emoji ?: "🎁"} ($grossCoins ${if (grossCoins == 1) "Coin" else "Coins"}) from @${g?.senderUsername ?: "Fan"}",
                        amountText = "+₹${String.format(Locale.US, "%.2f", netInr)}",
                        formattedDate = dateFormatter.format(Date(ts)),
                        isCredit = true,
                        status = "Credited",
                        category = "GIFT",
                        timestamp = ts
                    )
                }

                val sentGiftsSnap = sentGiftsDeferred.await()
                val sgList = sentGiftsSnap?.documents.orEmpty().map { doc ->
                    val g = doc.toObject(com.example.model.GiftTransaction::class.java)
                    val idVal = doc.id
                    val ts = g?.timestamp ?: System.currentTimeMillis()
                    UniversalTransaction(
                        id = idVal,
                        title = "Live Gift Sent",
                        subtitle = "Sent ${g?.giftName ?: "Gift"} ${g?.emoji ?: "🎁"}",
                        amountText = "-${g?.coins ?: 0} 🪙",
                        formattedDate = dateFormatter.format(Date(ts)),
                        isCredit = false,
                        status = "Completed",
                        category = "GIFT",
                        timestamp = ts
                    )
                }

                val conversionsSnap = convDeferred.await()
                val cList = conversionsSnap?.documents.orEmpty().map { doc ->
                    val type = doc.getString("type") ?: "COINS_TO_INR"
                    val inrAmt = doc.getDouble("inrAmount") ?: 0.0
                    val coinsAmt = doc.getLong("coinsAmount") ?: 0L
                    val ts = com.example.utils.coerceTimestampMillis(doc.get("timestamp")) ?: System.currentTimeMillis()
                    val idVal = doc.id
                    when (type) {
                        "COINS_TO_INR" -> UniversalTransaction(
                            id = idVal,
                            title = "Coins to Cash Conversion",
                            subtitle = "Converted $coinsAmt coins to ₹${String.format(Locale.US, "%.2f", inrAmt)}",
                            amountText = "+₹${String.format(Locale.US, "%.2f", inrAmt)}",
                            formattedDate = dateFormatter.format(Date(ts)),
                            isCredit = true,
                            status = "Completed",
                            category = "CONVERSION",
                            timestamp = ts
                        )
                        "VIDEO_REVENUE" -> UniversalTransaction(
                            id = idVal,
                            title = doc.getString("title") ?: "Video Revenue Payout",
                            subtitle = doc.getString("subtitle") ?: "Creator content earnings credited",
                            amountText = "+₹${String.format(Locale.US, "%.2f", inrAmt)}",
                            formattedDate = dateFormatter.format(Date(ts)),
                            isCredit = true,
                            status = "Completed",
                            category = "VIDEO_REVENUE",
                            timestamp = ts
                        )
                        else -> UniversalTransaction(
                            id = idVal,
                            title = "Cash to Coins Purchase",
                            subtitle = "Purchased $coinsAmt coins for ₹${String.format(Locale.US, "%.2f", inrAmt)}",
                            amountText = "+$coinsAmt 🪙",
                            formattedDate = dateFormatter.format(Date(ts)),
                            isCredit = true,
                            status = "Completed",
                            category = "CONVERSION",
                            timestamp = ts
                        )
                    }
                }

                val exBuyerSnap = exclusiveBuyerDeferred.await()
                val exCreatorSnap = exclusiveCreatorDeferred.await()
                val walletTxnsSnap = walletTxnsDeferred.await()
                val inHousePaymentsSnap = inHousePaymentsDeferred.await()

                val exBuyerList = exBuyerSnap?.documents.orEmpty().mapNotNull { doc ->
                    val rec = try { doc.toObject(com.example.repository.ExclusivePurchaseRecord::class.java) } catch (_: Exception) { null }
                        ?: return@mapNotNull null
                    val friendlyStatus = when (rec.status.lowercase(Locale.ROOT)) {
                        "approved", "completed" -> "Approved • HD Unlocked"
                        "rejected", "refunded" -> "Rejected • Tap to Pay Coins"
                        else -> "Social India Verifying"
                    }
                    UniversalTransaction(
                        id = "EXB_${doc.id}",
                        title = "Exclusive Unlock (@${rec.creatorUsername.ifBlank { "creator" }})",
                        subtitle = rec.teaserCaption.ifBlank { "${rec.contentType} • ${rec.paymentMethod}" },
                        amountText = if (rec.paymentMethod == "SOCIAL_INDIA_COINS") {
                            "-${com.example.repository.ExclusiveContentRepository.calculateRequiredCoinsForInr(rec.amount)} 🪙"
                        } else {
                            "-₹${String.format(Locale.US, "%.2f", rec.amount)}"
                        },
                        formattedDate = dateFormatter.format(Date(rec.timestamp)),
                        isCredit = false,
                        status = friendlyStatus,
                        category = "EXCLUSIVE",
                        timestamp = rec.timestamp
                    )
                }

                val inHousePaymentList = inHousePaymentsSnap?.documents?.mapNotNull { doc ->
                    val amount = doc.getDouble("expectedAmount") ?: doc.getDouble("amount") ?: 0.0
                    if (amount <= 0.0) return@mapNotNull null
                    val rawStatus = (doc.getString("status") ?: "VERIFYING").uppercase(Locale.ROOT)
                    if (rawStatus == "PENDING_UPLOAD" || rawStatus == "CREATED" || rawStatus == "INITIATED") {
                        return@mapNotNull null
                    }
                    val friendlyStatus = when (rawStatus) {
                        "APPROVED" -> "Approved"
                        "REJECTED" -> "Rejected"
                        else -> "Social India verifying"
                    }
                    val pType = doc.getString("productType") ?: "EXCLUSIVE_CONTENT"
                    val titleStr = when (pType) {
                        "WALLET_DEPOSIT" -> "UPI Wallet & 3D Coins Top-Up"
                        else -> "Exclusive Unlock (${doc.getString("productTitle")?.takeIf { it.isNotBlank() } ?: "HD Content"})"
                    }
                    val rawUtr = doc.getString("extractedUtr")?.takeIf { it.isNotBlank() }
                        ?: doc.getString("clientSubmittedUtr")?.takeIf { it.isNotBlank() }
                    val utrStr = rawUtr?.let { "UTR: $it" }
                        ?: (doc.getString("decisionReason")?.takeIf { it.isNotBlank() }?.replace("Admin", "Social India", ignoreCase = true) ?: "Social India verifying")
                    val ts = doc.getTimestamp("uploadedAt")?.toDate()?.time
                        ?: doc.getTimestamp("createdAt")?.toDate()?.time
                        ?: System.currentTimeMillis()
                    UniversalTransaction(
                        id = if (rawUtr != null) "PAY_UTR_$rawUtr" else "PAY_${doc.id}",
                        title = titleStr,
                        subtitle = utrStr,
                        amountText = if (pType == "WALLET_DEPOSIT") "+₹${String.format(Locale.US, "%.2f", amount)}" else "-₹${String.format(Locale.US, "%.2f", amount)}",
                        formattedDate = dateFormatter.format(Date(ts)),
                        isCredit = pType == "WALLET_DEPOSIT",
                        status = friendlyStatus,
                        category = if (pType == "WALLET_DEPOSIT") "DEPOSIT" else "EXCLUSIVE",
                        timestamp = ts
                    )
                } ?: emptyList()

                val exCreatorList = exCreatorSnap?.documents.orEmpty().mapNotNull { doc ->
                    val rec = try { doc.toObject(com.example.repository.ExclusivePurchaseRecord::class.java) } catch (_: Exception) { null }
                        ?: return@mapNotNull null
                    UniversalTransaction(
                        id = "EXC_${doc.id}",
                        title = "Exclusive Sale (@${rec.buyerUsername.ifBlank { "fan" }})",
                        subtitle = "${rec.contentType} • ${rec.status.replace('_', ' ')}",
                        amountText = "+₹${String.format(Locale.US, "%.2f", rec.creatorNetAmount)}",
                        formattedDate = dateFormatter.format(Date(rec.timestamp)),
                        isCredit = true,
                        status = rec.status,
                        category = "EXCLUSIVE",
                        timestamp = rec.timestamp
                    )
                }

                val wTxnList = walletTxnsSnap?.documents.orEmpty().mapNotNull { doc ->
                    val ts = com.example.utils.coerceTimestampMillis(doc.get("timestamp")) ?: System.currentTimeMillis()
                    val amt = doc.getDouble("amount") ?: 0.0
                    val deltaCoinsVal = (doc.get("deltaCoins") as? Number)?.toLong() ?: 0L
                    val deltaInrVal = (doc.get("deltaInr") as? Number)?.toDouble() ?: 0.0
                    val dir = (doc.getString("direction") ?: "CREDIT_AVAILABLE").uppercase(Locale.ROOT)
                    val txnType = doc.getString("type") ?: "Wallet Transaction"
                    val upperType = txnType.uppercase(Locale.ROOT)
                    val isDebit = dir.startsWith("DEBIT") || deltaInrVal < 0.0 || deltaCoinsVal < 0L
                    val isCreditDir = !isDebit
                    val formattedAmount = when {
                        kotlin.math.abs(deltaCoinsVal) > 0L && kotlin.math.abs(deltaInrVal) < 0.01 -> {
                            val absC = kotlin.math.abs(deltaCoinsVal)
                            "${if (deltaCoinsVal >= 0L) "+" else "-"}$absC 🪙"
                        }
                        kotlin.math.abs(deltaInrVal) >= 0.01 -> {
                            val absR = kotlin.math.abs(deltaInrVal)
                            "${if (deltaInrVal >= 0.0) "+" else "-"}₹${String.format(Locale.US, "%.2f", absR)}"
                        }
                        upperType.contains("COIN") || upperType.contains("SPIN") || upperType.contains("CHECKIN") ||
                            upperType.contains("LUCKY_BOX") || upperType.contains("REFERRAL") || upperType.contains("LEADERBOARD") -> {
                            "${if (isCreditDir) "+" else "-"}${amt.toLong()} 🪙"
                        }
                        else -> "${if (isCreditDir) "+" else "-"}₹${String.format(Locale.US, "%.2f", amt)}"
                    }
                    val realCategory = when {
                        upperType.contains("GIFT") || upperType.contains("TIP") -> "GIFT"
                        upperType.contains("WITHDRAW") || upperType.contains("PAYOUT") -> "PAYOUT"
                        upperType.contains("DEPOSIT") -> "DEPOSIT"
                        upperType.contains("SPIN") || upperType.contains("CHECKIN") ||
                            upperType.contains("REFERRAL") || upperType.contains("LEADERBOARD") ||
                            upperType.contains("LUCKY_BOX") || upperType.contains("COSMETIC") -> "COIN"
                        else -> "EXCLUSIVE"
                    }
                    UniversalTransaction(
                        id = "WTX_${doc.id}",
                        title = txnType.replace('_', ' '),
                        subtitle = doc.getString("description") ?: "",
                        amountText = formattedAmount,
                        formattedDate = dateFormatter.format(Date(ts)),
                        isCredit = isCreditDir,
                        status = doc.getString("status") ?: "Completed",
                        category = realCategory,
                        timestamp = ts
                    )
                }

                allTransactions = (inHousePaymentList + wList + dList + gList + sgList + cList + exBuyerList + exCreatorList + wTxnList)
                    .distinctBy { it.id }
                    .sortedByDescending { it.timestamp }

                val canEarnFromVideos = isUserMonetized ||
                    monetizationStatus.equals("ACTIVE", ignoreCase = true) ||
                    monetizationStatus.equals("APPROVED", ignoreCase = true) ||
                    authMonDoc?.status.equals("ACTIVE", ignoreCase = true) ||
                    authMonDoc?.status.equals("APPROVED", ignoreCase = true)

                if (canEarnFromVideos) {
                    val postsSnap = postsDeferred.await()
                    val vList = postsSnap?.documents.orEmpty().map { doc ->
                        val views = doc.getLong("views") ?: doc.getLong("viewsCount") ?: ((doc.getLong("likesCount") ?: 0L) * 3)
                        val likes = doc.getLong("likesCount") ?: 0L
                        val isReel = doc.getString("mediaType") == "reel" || (doc.getString("postUrl") ?: "").endsWith(".mp4")
                        val cpm = if (isReel) monetizationSettings.reelCpmInr else monetizationSettings.videoCpmInr
                        val earning = doc.getDouble("monetizationEarnings")
                            ?: ((views / 1000.0) * cpm).coerceAtLeast(0.0)
                        val isPaid = doc.getBoolean("isMonetizationPaid") ?: false
                        VideoEarningItem(
                            postId = doc.id,
                            title = (doc.getString("caption") ?: "Creator Video").take(40),
                            thumbnailUrl = doc.getString("thumbnailUrl") ?: doc.getString("postUrl") ?: "",
                            views = views,
                            likes = likes,
                            earningsInr = earning,
                            isPaid = isPaid,
                            timestamp = doc.getTimestamp("timestamp")?.toDate()?.time ?: System.currentTimeMillis()
                        )
                    }.sortedByDescending { it.earningsInr }
                    videoEarningsList = vList
                } else {
                    postsDeferred.cancel()
                    videoEarningsList = emptyList()
                }
                } // end supervisorScope
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.e("WalletScreen", "Error refreshing wallet data", e)
            }
        }
    }

    LaunchedEffect(userId) {
        isLoading = true
        try {
            val rawUid = if (userId.isNotEmpty()) userId else RepositoryManager.getCurrentUserId()
            val liveAuthUid = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
            val effectiveUid = com.example.utils.resolveVerifiedAuthUid(rawUid, liveAuthUid)
            if (effectiveUid.isNotEmpty()) {
                com.example.repository.ExclusiveContentRepository.processExpiredExclusiveRequests(effectiveUid)
                refreshWalletData()
            }
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            android.util.Log.w("WalletScreen", "Initial wallet load error: ${e.message}")
        } finally {
            isLoading = false
        }
    }

    DisposableEffect(userId) {
        val rawUid = if (userId.isNotEmpty()) userId else RepositoryManager.getCurrentUserId()
        val liveAuthUid = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
        val effectiveUid = com.example.utils.resolveVerifiedAuthUid(rawUid, liveAuthUid)
        var reg: com.google.firebase.firestore.ListenerRegistration? = null
        var walletReg: com.google.firebase.firestore.ListenerRegistration? = null
        var paymentsReg: com.google.firebase.firestore.ListenerRegistration? = null
        var rcvGiftsReg: com.google.firebase.firestore.ListenerRegistration? = null
        var sentGiftsReg: com.google.firebase.firestore.ListenerRegistration? = null
        var wTxnReg: com.google.firebase.firestore.ListenerRegistration? = null
        var hasAuthoritativeWalletDoc = false
        if (effectiveUid.isNotEmpty()) {
            reg = RepositoryManager.firestore.collection("users").document(effectiveUid)
                .addSnapshotListener { snap, err ->
                    if (err == null && snap != null && snap.exists()) {
                        if (!hasAuthoritativeWalletDoc) {
                            inrBalance = snap.getDouble("walletBalance") ?: (snap.getDouble("earnings") ?: 0.0)
                            snap.getDouble("pendingBalance")?.let { pendingBalance = it }
                            coinsBalance = snap.getLong("coins") ?: (snap.getDouble("coins")?.toLong() ?: 0L)
                            isWalletLocked = snap.getBoolean("walletLocked") ?: false
                            walletLockReason = snap.getString("walletLockReason") ?: ""
                        }
                        followerCount = snap.getLong("followerCount") ?: 0L
                        isUserMonetized = snap.getBoolean("isMonetized") ?: false
                        monetizationStatus = snap.getString("monetizationStatus") ?: if (isUserMonetized) "ACTIVE" else "NOT_ELIGIBLE"
                        monetizationRequested = snap.getBoolean("monetizationRequested") ?: false
                    }
                }
            walletReg = RepositoryManager.firestore.collection("wallets").document(effectiveUid)
                .addSnapshotListener { snap, err ->
                    if (err == null && snap != null && snap.exists()) {
                        hasAuthoritativeWalletDoc = true
                        snap.getDouble("pendingBalance")?.let { pendingBalance = it }
                        snap.getDouble("availableBalance")?.let { avail ->
                            inrBalance = avail
                        }
                        snap.getLong("coinsBalance")?.let { cBal ->
                            coinsBalance = cBal
                        }
                        snap.getBoolean("walletLocked")?.let { locked ->
                            isWalletLocked = locked
                        }
                        snap.getString("walletLockReason")?.let { r ->
                            walletLockReason = r
                        }
                    }
                }
            paymentsReg = RepositoryManager.firestore.collection("payments")
                .whereEqualTo("userId", effectiveUid)
                .addSnapshotListener { _, err ->
                    if (err == null) {
                        coroutineScope.launch { refreshWalletData() }
                    }
                }
            rcvGiftsReg = RepositoryManager.firestore.collection("gifts")
                .whereEqualTo("receiverId", effectiveUid)
                .addSnapshotListener { _, err ->
                    if (err == null) {
                        coroutineScope.launch { refreshWalletData() }
                    }
                }
            sentGiftsReg = RepositoryManager.firestore.collection("gifts")
                .whereEqualTo("senderId", effectiveUid)
                .addSnapshotListener { _, err ->
                    if (err == null) {
                        coroutineScope.launch { refreshWalletData() }
                    }
                }
            wTxnReg = RepositoryManager.firestore.collection("wallet_transactions")
                .whereEqualTo("userId", effectiveUid)
                .addSnapshotListener { _, err ->
                    if (err == null) {
                        coroutineScope.launch { refreshWalletData() }
                    }
                }
        }
        onDispose {
            reg?.remove()
            walletReg?.remove()
            paymentsReg?.remove()
            rcvGiftsReg?.remove()
            sentGiftsReg?.remove()
            wTxnReg?.remove()
        }
    }

    val walletBg = MaterialTheme.colorScheme.background
    val walletSurface = MaterialTheme.colorScheme.surface
    val walletOnSurface = MaterialTheme.colorScheme.onSurface
    val walletMuted = MaterialTheme.colorScheme.onSurfaceVariant
    val isWalletDark = walletBg.luminance() < 0.5f

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Balance & Coins",
                                fontWeight = FontWeight.ExtraBold,
                                color = walletOnSurface,
                                fontSize = 18.sp,
                                maxLines = 1,
                                softWrap = false,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Surface(
                                shape = RoundedCornerShape(6.dp),
                                color = Color(0xFFFE2C55).copy(alpha = if (isWalletDark) 0.22f else 0.14f)
                            ) {
                                Text(
                                    text = "LIVE",
                                    color = Color(0xFFFE2C55),
                                    fontSize = 9.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1,
                                    softWrap = false,
                                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                )
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Default.VerifiedUser,
                                contentDescription = null,
                                tint = if (isWalletDark) Color(0xFF25F4EE) else Color(0xFF0095F6),
                                modifier = Modifier.size(12.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                "Server-Protected Ledger • Creator Rewards",
                                color = walletMuted,
                                fontSize = 11.sp,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                            tint = walletOnSurface
                        )
                    }
                },
                actions = {
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isWalletDark) Color(0xFF1E293B) else Color(0xFFFFF8E1),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFFC107).copy(alpha = 0.7f)),
                        modifier = Modifier.padding(end = 2.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            com.example.ui.components.SocialIndia3DCoin(size = 15.dp)
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(
                                text = com.example.utils.NumberFormatUtils.formatCount(coinsBalance.toInt()),
                                color = if (isWalletDark) Color(0xFFFFD700) else Color(0xFFB45309),
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    }
                    IconButton(onClick = { showCommerce20Sheet = true }) {
                        Icon(
                            Icons.Default.Build,
                            contentDescription = "Commerce Pro Tools",
                            tint = Color(0xFF10B981)
                        )
                    }
                    IconButton(
                        onClick = {
                            coroutineScope.launch {
                                isLoading = true
                                refreshWalletData()
                                isLoading = false
                            }
                        }
                    ) {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = "Refresh",
                            tint = if (isWalletDark) Color(0xFF00E5FF) else Color(0xFF0095F6)
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = walletBg)
            )
        },
        containerColor = walletBg
    ) { padding ->
        if (isLoading) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                com.example.ui.components.TikTokOrbitLoadingSpinner()
            }
        } else {
            LazyColumn(
                state = lazyListState,
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(horizontal = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                if (isWalletLocked) {
                    item(key = "wallet_locked_alert") {
                        Spacer(modifier = Modifier.height(8.dp))
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(16.dp),
                            color = Color(0xFF450A0A),
                            border = androidx.compose.foundation.BorderStroke(1.5.dp, Color(0xFFEF4444))
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Lock,
                                    contentDescription = "Wallet Locked",
                                    tint = Color(0xFFFCA5A5),
                                    modifier = Modifier.size(24.dp)
                                )
                                Spacer(modifier = Modifier.width(12.dp))
                                Column {
                                    Text(
                                        text = "Wallet Temporarily Locked by Admin",
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 13.5.sp
                                    )
                                    Text(
                                        text = walletLockReason.ifBlank { "Withdrawals, conversions & wallet spending are paused until Admin unlocks your wallet." },
                                        color = Color(0xFFFECACA),
                                        fontSize = 11.5.sp
                                    )
                                }
                            }
                        }
                    }
                }

                // 1. DUAL WALLET DISPLAY CARDS
                item(key = "header_cards") {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        // Cash Wallet (INR) — TikTok Creator Rewards Card
                        Card(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = walletSurface),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (isWalletDark) 0.dp else 2.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.2.dp,
                                if (isWalletDark) Color(0xFF25F4EE).copy(alpha = 0.45f) else Color(0xFF0095F6).copy(alpha = 0.28f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(
                                        Icons.Default.AccountBalanceWallet,
                                        contentDescription = null,
                                        tint = if (isWalletDark) Color(0xFF25F4EE) else Color(0xFF0095F6),
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Creator Rewards",
                                        color = walletMuted,
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.SemiBold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", inrBalance)}",
                                    color = walletOnSurface,
                                    fontSize = 24.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    maxLines = 1
                                )
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    "Withdrawable INR • Encrypted",
                                    color = if (isWalletDark) Color(0xFF25F4EE) else Color(0xFF0284C7),
                                    fontSize = 10.sp
                                )
                            }
                        }

                        // TikTok-style Gold Coins Card
                        Card(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = walletSurface),
                            elevation = CardDefaults.cardElevation(defaultElevation = if (isWalletDark) 0.dp else 2.dp),
                            border = androidx.compose.foundation.BorderStroke(
                                1.2.dp,
                                Color(0xFFFFC107).copy(alpha = if (isWalletDark) 0.6f else 0.75f)
                            )
                        ) {
                            Column(modifier = Modifier.padding(16.dp)) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    com.example.ui.components.SocialIndia3DCoin(size = 18.dp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        "Coins Balance",
                                        color = if (isWalletDark) Color(0xFFFFD700) else Color(0xFFB45309),
                                        fontSize = 11.5.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(10.dp))
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    com.example.ui.components.SocialIndia3DCoin(size = 24.dp)
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text(
                                        text = com.example.utils.NumberFormatUtils.formatCount(coinsBalance.toInt()),
                                        color = if (isWalletDark) Color(0xFFFFD700) else Color(0xFF92400E),
                                        fontSize = 24.sp,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                Spacer(modifier = Modifier.height(6.dp))
                                Text(
                                    text = "Value: ₹${String.format(Locale.US, "%.2f", coinsBalance * monetizationSettings.coinsToInrRate)}",
                                    color = if (isWalletDark) Color(0xFFFDE047) else Color(0xFFB45309),
                                    fontSize = 10.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    // Pending Balance + Exclusive Requests Quick Card
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                SoundManager.playClickSound()
                                onNavigateToExclusiveRequests()
                            },
                        shape = RoundedCornerShape(16.dp),
                        color = if (isWalletDark) Color(0xFF261C06) else Color(0xFFFFFBEB),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF59E0B).copy(alpha = 0.55f))
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                Icon(Icons.Default.HourglassTop, contentDescription = null, tint = Color(0xFFD97706), modifier = Modifier.size(22.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text("Pending Balance (Social India Verifying)", color = if (isWalletDark) Color(0xFFFBBF24) else Color(0xFFB45309), fontSize = 12.sp, fontWeight = FontWeight.Bold)
                                    Text(
                                        text = "Paid Unlocks • Credited to Available after Social India Verification",
                                        color = if (isWalletDark) Color(0xFFCBD5E1) else Color(0xFF78350F),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "₹${String.format(Locale.US, "%.2f", pendingBalance)}",
                                    color = walletOnSurface,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Icon(Icons.Default.ChevronRight, contentDescription = "Open Exclusive Requests", tint = Color(0xFFFBBF24))
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Monetization-aware Payout Status Banner
                    if (effectiveMonetized) {
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF162544),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF00E5FF).copy(alpha = 0.4f))
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(Icons.Default.Event, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(10.dp))
                                Column {
                                    Text(
                                        text = "Creator Payout: ${monetizationSettings.scheduledPayoutDayOfMonth}th of every month",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = "Monetized creator earnings settle to your linked UPI / Bank.",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                }
                            }
                        }
                    } else {
                        val remainingFollowers = (minFollowersReq - followerCount.toInt()).coerceAtLeast(0)
                        Surface(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onNavigateToMonetization() },
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF1E293B),
                            border = androidx.compose.foundation.BorderStroke(
                                1.dp,
                                if (isMonetizationPending) Color(0xFFF59E0B).copy(alpha = 0.55f) else Color(0xFF38BDF8).copy(alpha = 0.45f)
                            )
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(36.dp)
                                        .clip(CircleShape)
                                        .background(
                                            if (isMonetizationPending) Color(0xFFF59E0B).copy(alpha = 0.16f)
                                            else Color(0xFF38BDF8).copy(alpha = 0.16f)
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = if (isMonetizationPending) Icons.Default.HourglassTop else Icons.Default.Lock,
                                        contentDescription = null,
                                        tint = if (isMonetizationPending) Color(0xFFFBBF24) else Color(0xFF38BDF8),
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = if (isMonetizationPending) "Monetization Application Under Review"
                                        else if (remainingFollowers == 0) "Eligible for Creator Monetization!"
                                        else "Creator Video Earnings Locked",
                                        color = Color.White,
                                        fontSize = 12.5.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                    Text(
                                        text = if (isMonetizationPending) "Video payouts unlock automatically after approval."
                                        else if (remainingFollowers == 0) "Apply in Creator Studio to start earning ₹ on videos."
                                        else "${followerCount}/$minFollowersReq followers • Need $remainingFollowers more to apply",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 11.sp
                                    )
                                }
                                Icon(
                                    imageVector = Icons.Default.ChevronRight,
                                    contentDescription = "Open Monetization",
                                    tint = Color(0xFF94A3B8),
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // 4 QUICK ACTION BUTTONS (Clean 2x2 Grid)
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    SoundManager.playClickSound()
                                    if (isWalletLocked) {
                                        Toast.makeText(context, "🔒 Wallet locked: ${walletLockReason.ifBlank { "Contact Admin" }}", Toast.LENGTH_LONG).show()
                                    } else {
                                        showConvertCoinsDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (isWalletLocked) Color(0xFF475569) else Color(0xFFF59E0B)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("Coins ➔ Cash", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                            Button(
                                onClick = {
                                    SoundManager.playClickSound()
                                    if (isWalletLocked) {
                                        Toast.makeText(context, "🔒 Wallet locked: ${walletLockReason.ifBlank { "Contact Admin" }}", Toast.LENGTH_LONG).show()
                                    } else {
                                        showConvertInrToCoinsDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (isWalletLocked) Color(0xFF475569) else Color(0xFF0EA5E9)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("Cash ➔ Coins", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    SoundManager.playClickSound()
                                    if (isWalletLocked) {
                                        Toast.makeText(context, "🔒 Wallet locked: ${walletLockReason.ifBlank { "Contact Admin" }}", Toast.LENGTH_LONG).show()
                                    } else {
                                        showDepositDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (isWalletLocked) Color(0xFF475569) else Color(0xFF16A34A)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text("+ Add Funds", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                            Button(
                                onClick = {
                                    SoundManager.playClickSound()
                                    if (isWalletLocked) {
                                        Toast.makeText(context, "🔒 Wallet locked: ${walletLockReason.ifBlank { "Contact Admin" }}", Toast.LENGTH_LONG).show()
                                    } else {
                                        showWithdrawDialog = true
                                    }
                                },
                                modifier = Modifier.weight(1f).height(48.dp),
                                colors = ButtonDefaults.buttonColors(containerColor = if (isWalletLocked) Color(0xFF475569) else Color(0xFFEE1D52)),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 8.dp)
                            ) {
                                Text(if (isWalletLocked) "🔒 Locked" else "Withdraw", fontSize = 12.sp, fontWeight = FontWeight.Bold, color = Color.White)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // 2. LINKED INDIAN BANK ACCOUNT & CREATOR UPI ID CARD
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Default.AccountBalance, contentDescription = null, tint = Color(0xFF00E5FF), modifier = Modifier.size(20.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text("Creator Payout Method (UPI / Bank)", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                }
                                TextButton(onClick = { showBankSelectorDialog = true }) {
                                    Text(if (isBankLinked || isUpiLinked) "Edit" else "Link UPI/Bank", color = Color(0xFFEE1D52), fontWeight = FontWeight.Bold)
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            if (isUpiLinked) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF0F172A), RoundedCornerShape(12.dp))
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(Color(0xFF00E676).copy(alpha = 0.18f)),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(Icons.Default.QrCode2, contentDescription = "UPI", tint = Color(0xFF00E676))
                                    }
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Instant UPI Payout Linked", color = Color(0xFF00E676), fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text("UPI ID: $creatorUpiId", color = Color.White, fontSize = 12.sp)
                                    }
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Verified", tint = Color(0xFF4ADE80), modifier = Modifier.size(20.dp))
                                }
                                if (isBankLinked) Spacer(modifier = Modifier.height(8.dp))
                            }
                            val activeBank = selectedBank
                            if (isBankLinked && activeBank != null) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(Color(0xFF0F172A), RoundedCornerShape(12.dp))
                                        .padding(12.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    SubcomposeAsyncImage(
                                        model = activeBank.logoUrl,
                                        contentDescription = activeBank.name,
                                        loading = {
                                            Box(
                                                modifier = Modifier.fillMaxSize().background(Color(0xFF334155)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(activeBank.code.take(2), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                            }
                                        },
                                        error = {
                                            Box(
                                                modifier = Modifier.fillMaxSize().background(Color(0xFF334155)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(activeBank.code.take(3), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                            }
                                        },
                                        modifier = Modifier
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                            .padding(2.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(activeBank.name, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                        Text("A/C: •••••••••${bankAccountNumber.takeLast(4)}", color = Color.LightGray, fontSize = 12.sp)
                                        Text("IFSC: $bankIfscCode • Name: $bankAccountHolder", color = Color(0xFF94A3B8), fontSize = 10.sp)
                                    }
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Verified", tint = Color(0xFF4ADE80), modifier = Modifier.size(20.dp))
                                }
                            }
                            if (!isBankLinked && !isUpiLinked) {
                                Text(
                                    text = "No Creator UPI ID or Indian Bank account linked yet. Link your UPI ID (e.g. name@ybl) or SBI/HDFC/ICICI bank account to withdraw your Super Tips & Subscription earnings.",
                                    color = Color(0xFF94A3B8),
                                    fontSize = 12.sp
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(20.dp))

                    // 3. TABS: ALL HISTORY & VIDEO EARNINGS BREAKDOWN
                    TabRow(
                        selectedTabIndex = selectedWalletTab,
                        containerColor = Color(0xFF1E293B),
                        contentColor = Color(0xFFEE1D52),
                        indicator = { tabPositions ->
                            if (selectedWalletTab < tabPositions.size) {
                                TabRowDefaults.SecondaryIndicator(
                                    Modifier.tabIndicatorOffset(tabPositions[selectedWalletTab]),
                                    color = Color(0xFFEE1D52),
                                    height = 3.dp
                                )
                            }
                        }
                    ) {
                        Tab(
                            selected = selectedWalletTab == 0,
                            onClick = {
                                SoundManager.playClickSound()
                                selectedWalletTab = 0
                                coroutineScope.launch {
                                    lazyListState.scrollToItem(0)
                                }
                            },
                            text = {
                                Text(
                                    "Universal History (${allTransactions.size})",
                                    fontWeight = if (selectedWalletTab == 0) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selectedWalletTab == 0) Color(0xFFEE1D52) else Color.White,
                                    fontSize = 12.sp
                                )
                            }
                        )
                        Tab(
                            selected = selectedWalletTab == 1,
                            onClick = {
                                SoundManager.playClickSound()
                                selectedWalletTab = 1
                                coroutineScope.launch {
                                    lazyListState.scrollToItem(0)
                                }
                            },
                            text = {
                                Text(
                                    text = if (effectiveMonetized) "Per-Video Earnings (${videoEarningsList.size})" else "Video Earnings 🔒",
                                    fontWeight = if (selectedWalletTab == 1) FontWeight.Bold else FontWeight.Normal,
                                    color = if (selectedWalletTab == 1) Color(0xFFEE1D52) else Color.White,
                                    fontSize = 12.sp
                                )
                            }
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))
                }

                // TAB 0: ALL UNIVERSAL TRANSACTIONS HISTORY (Guaranteed Unique Keys)
                if (selectedWalletTab == 0) {
                    if (allTransactions.isEmpty()) {
                        item(key = "empty_history") {
                            Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                                Text("No transactions yet. Start live gifting or upload content!", color = Color(0xFF94A3B8), fontSize = 13.sp)
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = allTransactions,
                            key = { index, txn -> "${txn.id.ifEmpty { "txn" }}_${txn.timestamp}_$index" }
                        ) { _, txn ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                shape = RoundedCornerShape(12.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B))
                            ) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(14.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                                        Box(
                                            modifier = Modifier
                                                .size(38.dp)
                                                .clip(CircleShape)
                                                .background(
                                                    when (txn.category) {
                                                        "GIFT" -> Color(0xFFFE2C55).copy(alpha = 0.2f)
                                                        "CONVERSION" -> Color(0xFFFF9800).copy(alpha = 0.2f)
                                                        "WITHDRAWAL" -> Color(0xFFEE1D52).copy(alpha = 0.2f)
                                                        "DEPOSIT" -> Color(0xFF4CAF50).copy(alpha = 0.2f)
                                                        "VIDEO_REVENUE" -> Color(0xFF00E5FF).copy(alpha = 0.2f)
                                                        else -> Color(0xFF1E88E5).copy(alpha = 0.2f)
                                                    }
                                                ),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (txn.amountText.contains("🪙") || txn.category == "CONVERSION") {
                                                com.example.ui.components.SocialIndia3DCoin(size = 22.dp)
                                            } else {
                                                Text(
                                                    text = when (txn.category) {
                                                        "GIFT" -> "🎁"
                                                        "WITHDRAWAL" -> "🏦"
                                                        "DEPOSIT" -> "💳"
                                                        "VIDEO_REVENUE" -> "🎬"
                                                        else -> "🎬"
                                                    },
                                                    fontSize = 18.sp
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column {
                                            Text(txn.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                            Text(txn.subtitle, color = Color(0xFF94A3B8), fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Text(
                                                txn.formattedDate,
                                                color = Color(0xFF64748B),
                                                fontSize = 10.sp
                                            )
                                        }
                                    }
                                    Column(horizontalAlignment = Alignment.End) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text(
                                                text = txn.amountText.replace("🪙", "").trim(),
                                                color = if (txn.isCredit) Color(0xFF4ADE80) else Color(0xFFFF5252),
                                                fontWeight = FontWeight.Bold,
                                                fontSize = 14.sp
                                            )
                                            if (txn.amountText.contains("🪙")) {
                                                Spacer(modifier = Modifier.width(4.dp))
                                                com.example.ui.components.SocialIndia3DCoin(size = 15.dp)
                                            }
                                        }
                                        val lowerStatus = txn.status.lowercase(Locale.ROOT)
                                        val isApprovedStatus = lowerStatus.contains("completed") || lowerStatus.contains("approved")
                                        val isPendingStatus = lowerStatus.contains("pending") || lowerStatus.contains("verifying") || lowerStatus.contains("review")
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = when {
                                                isApprovedStatus -> Color(0xFF4ADE80).copy(alpha = 0.2f)
                                                isPendingStatus -> Color(0xFFFF9800).copy(alpha = 0.2f)
                                                else -> Color(0xFFE53935).copy(alpha = 0.2f)
                                            }
                                        ) {
                                            Text(
                                                text = txn.status,
                                                color = when {
                                                    isApprovedStatus -> Color(0xFF4ADE80)
                                                    isPendingStatus -> Color(0xFFFF9800)
                                                    else -> Color(0xFFE53935)
                                                },
                                                fontSize = 9.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // TAB 1: PER-VIDEO REVENUE BREAKDOWN (Strictly Gated for Monetized Creators Only)
                if (selectedWalletTab == 1) {
                    if (!effectiveMonetized) {
                        item(key = "locked_video_earnings") {
                            val progress = (followerCount.toFloat() / minFollowersReq.toFloat()).coerceIn(0f, 1f)
                            val remaining = (minFollowersReq - followerCount.toInt()).coerceAtLeast(0)
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 8.dp),
                                shape = RoundedCornerShape(20.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                                border = androidx.compose.foundation.BorderStroke(
                                    1.2.dp,
                                    Brush.linearGradient(listOf(Color(0xFF38BDF8), Color(0xFFEE1D52)))
                                )
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(20.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(58.dp)
                                            .clip(CircleShape)
                                            .background(
                                                Brush.linearGradient(
                                                    listOf(Color(0xFFEE1D52).copy(alpha = 0.22f), Color(0xFF38BDF8).copy(alpha = 0.22f))
                                                )
                                            ),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = if (isMonetizationPending) Icons.Default.HourglassTop else Icons.Default.Lock,
                                            contentDescription = "Locked",
                                            tint = if (isMonetizationPending) Color(0xFFFBBF24) else Color(0xFF38BDF8),
                                            modifier = Modifier.size(28.dp)
                                        )
                                    }

                                    Spacer(modifier = Modifier.height(14.dp))

                                    Text(
                                        text = if (isMonetizationPending) "Monetization Review in Progress" else "Video Earnings Locked",
                                        color = Color.White,
                                        fontWeight = FontWeight.ExtraBold,
                                        fontSize = 18.sp
                                    )

                                    Spacer(modifier = Modifier.height(6.dp))

                                    Text(
                                        text = "Only approved monetized creators can earn ₹ from Videos & Reels. Reach the required followers and apply in Creator Studio to unlock video payouts.",
                                        color = Color(0xFF94A3B8),
                                        fontSize = 12.5.sp,
                                        textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                        lineHeight = 18.sp
                                    )

                                    Spacer(modifier = Modifier.height(16.dp))

                                    Surface(
                                        modifier = Modifier.fillMaxWidth(),
                                        shape = RoundedCornerShape(14.dp),
                                        color = Color(0xFF0F172A),
                                        border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                                    ) {
                                        Column(modifier = Modifier.padding(14.dp)) {
                                            Row(
                                                modifier = Modifier.fillMaxWidth(),
                                                horizontalArrangement = Arrangement.SpaceBetween,
                                                verticalAlignment = Alignment.CenterVertically
                                            ) {
                                                Text(
                                                    text = "Follower Requirement",
                                                    color = Color(0xFFCBD5E1),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.SemiBold
                                                )
                                                Text(
                                                    text = "${com.example.utils.NumberFormatUtils.formatCount(followerCount.toInt())} / ${com.example.utils.NumberFormatUtils.formatCount(minFollowersReq)}",
                                                    color = if (remaining == 0) Color(0xFF4ADE80) else Color(0xFF38BDF8),
                                                    fontSize = 12.sp,
                                                    fontWeight = FontWeight.Bold
                                                )
                                            }
                                            Spacer(modifier = Modifier.height(8.dp))
                                            LinearProgressIndicator(
                                                progress = { progress },
                                                modifier = Modifier
                                                    .fillMaxWidth()
                                                    .height(8.dp)
                                                    .clip(RoundedCornerShape(4.dp)),
                                                color = if (remaining == 0) Color(0xFF4ADE80) else Color(0xFF38BDF8),
                                                trackColor = Color(0xFF334155)
                                            )
                                            Spacer(modifier = Modifier.height(6.dp))
                                            Text(
                                                text = if (isMonetizationPending) "Your request is under Social India verification."
                                                else if (remaining == 0) "Requirement met! You can apply for monetization now."
                                                else "$remaining more followers needed to unlock monetization apply.",
                                                color = if (remaining == 0) Color(0xFF4ADE80) else Color(0xFF94A3B8),
                                                fontSize = 11.sp
                                            )
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(16.dp))

                                    Button(
                                        onClick = {
                                            SoundManager.playClickSound()
                                            onNavigateToMonetization()
                                        },
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(48.dp),
                                        shape = RoundedCornerShape(14.dp),
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = if (remaining == 0 && !isMonetizationPending) Color(0xFF16A34A) else Color(0xFF2563EB)
                                        )
                                    ) {
                                        Text(
                                            text = if (isMonetizationPending) "View Application Status"
                                            else if (remaining == 0) "Apply for Monetization →"
                                            else "Open Creator Studio",
                                            color = Color.White,
                                            fontWeight = FontWeight.Bold,
                                            fontSize = 14.sp
                                        )
                                    }
                                }
                            }
                        }
                    } else if (videoEarningsList.isEmpty()) {
                        item(key = "empty_videos") {
                            Box(modifier = Modifier.fillMaxWidth().padding(40.dp), contentAlignment = Alignment.Center) {
                                Text("No videos posted yet. Upload videos to earn revenue!", color = Color(0xFF94A3B8), fontSize = 13.sp)
                            }
                        }
                    } else {
                        itemsIndexed(
                            items = videoEarningsList,
                            key = { index, vid -> "${vid.postId.ifEmpty { "vid" }}_$index" }
                        ) { _, vid ->
                            Card(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp)
                                    .clickable {
                                        SoundManager.playClickSound()
                                        selectedVideoDetail = vid
                                    },
                                shape = RoundedCornerShape(14.dp),
                                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                                border = androidx.compose.foundation.BorderStroke(1.dp, if (vid.isPaid) Color(0xFF22C55E).copy(alpha = 0.5f) else Color(0xFF334155))
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        if (vid.thumbnailUrl.isNotBlank()) {
                                            SubcomposeAsyncImage(
                                                model = vid.thumbnailUrl,
                                                contentDescription = null,
                                                modifier = Modifier
                                                    .size(54.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color.Black),
                                                contentScale = ContentScale.Crop
                                            )
                                        } else {
                                            Box(
                                                modifier = Modifier
                                                    .size(54.dp)
                                                    .clip(RoundedCornerShape(10.dp))
                                                    .background(Color(0xFF0F172A)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.PlayCircle,
                                                    contentDescription = null,
                                                    tint = Color(0xFF64748B),
                                                    modifier = Modifier.size(24.dp)
                                                )
                                            }
                                        }
                                        Spacer(modifier = Modifier.width(12.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(vid.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text("👀 ${vid.views} Views • ❤️ ${vid.likes} Likes", color = Color(0xFF94A3B8), fontSize = 11.sp)
                                            Text("CPM ₹${monetizationSettings.videoCpmInr.toInt()}/1k", color = Color(0xFF64748B), fontSize = 10.sp)
                                        }
                                        Column(horizontalAlignment = Alignment.End) {
                                            Text("₹${String.format(Locale.US, "%.2f", vid.earningsInr)}", color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold, fontSize = 15.sp)
                                            Text("Revenue", color = Color(0xFF94A3B8), fontSize = 10.sp)
                                        }
                                    }

                                    Spacer(modifier = Modifier.height(8.dp))

                                    // 3D Visual Pill & Admin Paid Status Indicator
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .background(Color(0xFF0F172A), RoundedCornerShape(8.dp))
                                            .padding(horizontal = 10.dp, vertical = 6.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Row(verticalAlignment = Alignment.CenterVertically) {
                                            Text("📊", fontSize = 12.sp)
                                            Spacer(modifier = Modifier.width(6.dp))
                                            Text("Tap for 3D Breakdown", color = Color(0xFF00E5FF), fontSize = 11.sp, fontWeight = FontWeight.Medium)
                                        }
                                        Surface(
                                            shape = RoundedCornerShape(4.dp),
                                            color = if (vid.isPaid) Color(0xFF16A34A).copy(alpha = 0.25f) else Color(0xFFFF9800).copy(alpha = 0.2f),
                                            border = androidx.compose.foundation.BorderStroke(0.5.dp, if (vid.isPaid) Color(0xFF16A34A) else Color(0xFFFF9800))
                                        ) {
                                            Text(
                                                text = if (vid.isPaid) "Paid & Credited ✅" else "Pending Review ⏳",
                                                color = if (vid.isPaid) Color(0xFF4ADE80) else Color(0xFFFFB74D),
                                                fontSize = 10.sp,
                                                fontWeight = FontWeight.Bold,
                                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "footer_space") {
                    Spacer(modifier = Modifier.height(30.dp))
                }
            }
        }
    }

    // --- DIALOG 1: CREATOR UPI ID & INDIAN BANK SELECTOR FORM ---
    if (showBankSelectorDialog) {
        var tempSelectedBank by remember { mutableStateOf(selectedBank ?: availableBanks.firstOrNull() ?: IndianBanksData.DEFAULT_BANKS.first()) }
        var tempAccountHolder by remember { mutableStateOf(bankAccountHolder) }
        var tempAccountNumber by remember { mutableStateOf(bankAccountNumber) }
        var tempIfsc by remember { mutableStateOf(bankIfscCode) }
        var tempUpiId by remember { mutableStateOf(creatorUpiId) }
        val dialogScrollState = rememberScrollState()

        Dialog(onDismissRequest = { showBankSelectorDialog = false }) {
            Card(
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 660.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(18.dp)
                        .verticalScroll(dialogScrollState)
                ) {
                    Text("Link Creator UPI ID / Indian Bank", fontWeight = FontWeight.Bold, fontSize = 17.sp, color = Color.White)
                    Text("Link your UPI ID or Bank Account for real payouts", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    Spacer(modifier = Modifier.height(12.dp))

                    OutlinedTextField(
                        value = tempUpiId,
                        onValueChange = { tempUpiId = it.trim() },
                        label = { Text("Creator UPI ID (e.g. yourname@ybl / @okaxis)") },
                        placeholder = { Text("9876543210@paytm") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(14.dp))
                    Text("Or Select Indian Bank (IMPS / NEFT):", fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = Color(0xFF00E5FF))
                    Spacer(modifier = Modifier.height(8.dp))

                    // Horizontal Bank Selector with real bank logos
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        itemsIndexed(availableBanks, key = { index, b -> "${b.id}_$index" }) { _, b ->
                            val isSelected = tempSelectedBank.id == b.id
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = if (isSelected) Color(0xFF0F172A) else Color(0xFF334155),
                                border = if (isSelected) androidx.compose.foundation.BorderStroke(2.dp, Color(0xFF00E5FF)) else null,
                                modifier = Modifier
                                    .width(90.dp)
                                    .clickable {
                                        tempSelectedBank = b
                                        if (tempIfsc.isEmpty()) tempIfsc = "${b.code}0001234"
                                    }
                            ) {
                                Column(
                                    modifier = Modifier.padding(8.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    SubcomposeAsyncImage(
                                        model = b.logoUrl,
                                        contentDescription = b.name,
                                        loading = {
                                            Box(
                                                modifier = Modifier.fillMaxSize().background(Color(0xFF334155)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(b.code.take(2), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                            }
                                        },
                                        error = {
                                            Box(
                                                modifier = Modifier.fillMaxSize().background(Color(0xFF334155)),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Text(b.code.take(3), color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                            }
                                        },
                                        modifier = Modifier
                                            .size(36.dp)
                                            .clip(CircleShape)
                                            .background(Color.White)
                                            .padding(2.dp),
                                        contentScale = ContentScale.Fit
                                    )
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(b.code, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 11.sp)
                                    Text(b.name, color = Color.LightGray, fontSize = 9.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    OutlinedTextField(
                        value = tempAccountHolder,
                        onValueChange = { tempAccountHolder = it },
                        label = { Text("Account Holder Name") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = tempAccountNumber,
                        onValueChange = { tempAccountNumber = it },
                        label = { Text("Account Number") },
                        modifier = Modifier.fillMaxWidth(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedTextField(
                        value = tempIfsc,
                        onValueChange = { tempIfsc = it.uppercase() },
                        label = { Text("IFSC Code (e.g. SBIN0001234)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    Spacer(modifier = Modifier.height(16.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.End
                    ) {
                        TextButton(onClick = { showBankSelectorDialog = false }) {
                            Text("Cancel", color = Color(0xFF94A3B8))
                        }
                        Spacer(modifier = Modifier.width(8.dp))
                        Button(
                            onClick = {
                                val hasValidUpi = tempUpiId.contains("@") && tempUpiId.length >= 5
                                val hasValidBank = tempAccountNumber.isNotBlank() && tempIfsc.isNotBlank()
                                if (hasValidUpi || hasValidBank) {
                                    coroutineScope.launch {
                                        val rawUid = if (userId.isNotEmpty()) userId else RepositoryManager.getCurrentUserId()
                                        val liveAuthUid = runCatching { com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid }.getOrNull()
                                        val effectiveUid = com.example.utils.resolveVerifiedAuthUid(rawUid, liveAuthUid)
                                        if (effectiveUid.isEmpty()) {
                                            Toast.makeText(context, "Please sign in again to save payout details.", Toast.LENGTH_SHORT).show()
                                            return@launch
                                        }
                                        val updates = mutableMapOf<String, Any>(
                                            "upiId" to tempUpiId.trim(),
                                            "creatorUpiId" to tempUpiId.trim()
                                        )
                                        if (hasValidBank) {
                                            updates["bankName"] = tempSelectedBank.name
                                            updates["bankCode"] = tempSelectedBank.code
                                            updates["bankAccountNumber"] = tempAccountNumber.trim()
                                            updates["bankIfscCode"] = tempIfsc.trim()
                                            updates["bankAccountHolder"] = tempAccountHolder.trim()
                                        }
                                        try {
                                            RepositoryManager.firestore.collection("users").document(effectiveUid).set(
                                                updates,
                                                SetOptions.merge()
                                            ).await()

                                            creatorUpiId = tempUpiId.trim()
                                            isUpiLinked = hasValidUpi
                                            if (hasValidBank) {
                                                selectedBank = tempSelectedBank
                                                bankAccountNumber = tempAccountNumber.trim()
                                                bankIfscCode = tempIfsc.trim()
                                                bankAccountHolder = tempAccountHolder.trim()
                                                isBankLinked = true
                                            }
                                            Toast.makeText(context, "Creator payout details saved!", Toast.LENGTH_SHORT).show()
                                            showBankSelectorDialog = false
                                        } catch (e: kotlinx.coroutines.CancellationException) {
                                            throw e
                                        } catch (e: Exception) {
                                            android.util.Log.w("WalletScreen", "Save payout failed: ${e.message}")
                                            Toast.makeText(context, "Could not save payout details. Please check login & retry.", Toast.LENGTH_LONG).show()
                                        }
                                    }
                                } else {
                                    Toast.makeText(context, "Enter a valid UPI ID (with @) or Bank Account + IFSC", Toast.LENGTH_SHORT).show()
                                }
                            },
                            colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF16A34A))
                        ) {
                            Text("Save Payout Method")
                        }
                    }
                }
            }
        }
    }

    // --- DIALOG 2: CONVERT COINS TO REAL CASH (INR) ---
    if (showConvertCoinsDialog) {
        val rate = monetizationSettings.coinsToInrRate
        var isConvertingCoins by remember { mutableStateOf(false) }
        val convertTxnId = remember(showConvertCoinsDialog) {
            com.example.repository.ServerWalletClient.newTransactionId("C2I")
        }
        AlertDialog(
            onDismissRequest = { if (!isConvertingCoins) showConvertCoinsDialog = false },
            title = { Text("Convert Live Coins to Cash", fontWeight = FontWeight.Bold, color = Color.White) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Available: $coinsBalance ", color = Color(0xFFFFD700), fontWeight = FontWeight.Bold)
                        com.example.ui.components.CoinIcon(size = 14.dp)
                        Text(" coins", color = Color(0xFFFFD700), fontWeight = FontWeight.Bold)
                    }
                    Text("Conversion Rate: 1 Coin = ₹${rate} INR", color = Color(0xFF94A3B8), fontSize = 12.sp)

                    OutlinedTextField(
                        value = coinsToConvertText,
                        onValueChange = { coinsToConvertText = it },
                        label = { Text("Coins to convert") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val enteredCoins = coinsToConvertText.toLongOrNull() ?: 0L
                    val cashYield = enteredCoins * rate
                    Text(
                        "You will receive: ₹${String.format(Locale.US, "%.2f", cashYield)} in Cash Wallet",
                        color = Color(0xFF4ADE80),
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isConvertingCoins,
                    onClick = {
                        if (isConvertingCoins) return@Button
                        val enteredCoins = coinsToConvertText.toLongOrNull() ?: 0L
                        if (enteredCoins in 1..coinsBalance) {
                            isConvertingCoins = true
                            coroutineScope.launch {
                                val res = com.example.repository.ServerWalletClient.convertCurrency(
                                    mode = "COINS_TO_INR",
                                    coinsAmount = enteredCoins,
                                    transactionId = convertTxnId
                                )
                                isConvertingCoins = false
                                res.onSuccess { json ->
                                    val cashYield = json.optDouble("inrAmount", enteredCoins * rate)
                                    val afterInr = json.optDouble("afterInr", inrBalance + cashYield)
                                    val afterCoins = json.optLong("afterCoins", coinsBalance - enteredCoins)
                                    coinsBalance = afterCoins
                                    inrBalance = afterInr
                                    com.example.ui.components.CoinCelebrationController.triggerCoinWithdraw(
                                        context = context,
                                        amountLabel = "+₹${String.format(Locale.US, "%.2f", cashYield)} Cashout",
                                        subtitle = "$enteredCoins Coins Converted"
                                    )
                                    Toast.makeText(context, "Successfully converted $enteredCoins coins into ₹${String.format(Locale.US, "%.2f", cashYield)}!", Toast.LENGTH_SHORT).show()
                                    showConvertCoinsDialog = false
                                    coinsToConvertText = ""
                                    refreshWalletData()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Server conversion failed", Toast.LENGTH_LONG).show()
                                }
                            }
                        } else {
                            Toast.makeText(context, "Invalid coins amount (Max: $coinsBalance)", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFF59E0B))
                ) {
                    Text(if (isConvertingCoins) "Converting..." else "Convert Now", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(enabled = !isConvertingCoins, onClick = { showConvertCoinsDialog = false }) { Text("Cancel", color = Color(0xFF94A3B8)) }
            },
            containerColor = Color(0xFF1E293B)
        )
    }

    // --- DIALOG 3: CONVERT CASH TO COINS (INR TO COINS) ---
    if (showConvertInrToCoinsDialog) {
        val inrRate = monetizationSettings.inrToCoinsRate
        var isBuyingCoins by remember { mutableStateOf(false) }
        val buyCoinsTxnId = remember(showConvertInrToCoinsDialog) {
            com.example.repository.ServerWalletClient.newTransactionId("I2C")
        }
        AlertDialog(
            onDismissRequest = { if (!isBuyingCoins) showConvertInrToCoinsDialog = false },
            title = { Text("Buy Coins with Cash", fontWeight = FontWeight.Bold, color = Color.White) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Available Cash: ₹${String.format(Locale.US, "%.2f", inrBalance)}", color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Rate: ₹1 INR = $inrRate ", color = Color(0xFF94A3B8), fontSize = 12.sp)
                        com.example.ui.components.CoinIcon(size = 14.dp)
                        Text(" Coins", color = Color(0xFF94A3B8), fontSize = 12.sp)
                    }

                    OutlinedTextField(
                        value = inrToConvertText,
                        onValueChange = { inrToConvertText = it },
                        label = { Text("INR Cash amount to spend (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )

                    val enteredInr = inrToConvertText.toDoubleOrNull() ?: 0.0
                    val coinsYield = (enteredInr * inrRate).toLong()
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "You will receive: $coinsYield ",
                            color = Color(0xFFFFD700),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                        com.example.ui.components.CoinIcon(size = 14.dp)
                        Text(
                            " Coins in Coins Wallet",
                            color = Color(0xFFFFD700),
                            fontWeight = FontWeight.Bold,
                            fontSize = 13.sp
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = !isBuyingCoins,
                    onClick = {
                        if (isBuyingCoins) return@Button
                        val enteredInr = inrToConvertText.toDoubleOrNull() ?: 0.0
                        if (enteredInr > 0 && enteredInr <= inrBalance) {
                            isBuyingCoins = true
                            coroutineScope.launch {
                                val res = com.example.repository.ServerWalletClient.convertCurrency(
                                    mode = "INR_TO_COINS",
                                    inrAmount = enteredInr,
                                    transactionId = buyCoinsTxnId
                                )
                                isBuyingCoins = false
                                res.onSuccess { json ->
                                    val coinsYield = json.optLong("coinsAmount", (enteredInr * inrRate).toLong())
                                    val afterInr = json.optDouble("afterInr", inrBalance - enteredInr)
                                    val afterCoins = json.optLong("afterCoins", coinsBalance + coinsYield)
                                    inrBalance = afterInr
                                    coinsBalance = afterCoins
                                    com.example.ui.components.CoinCelebrationController.triggerCoinCollect(
                                        context = context,
                                        amountLabel = "+$coinsYield Coins Added!",
                                        subtitle = "Wallet Coins Top-Up"
                                    )
                                    Toast.makeText(context, "Successfully purchased $coinsYield coins for ₹${String.format(Locale.US, "%.2f", enteredInr)}!", Toast.LENGTH_SHORT).show()
                                    showConvertInrToCoinsDialog = false
                                    inrToConvertText = ""
                                    refreshWalletData()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Server conversion failed", Toast.LENGTH_LONG).show()
                                }
                            }
                        } else {
                            Toast.makeText(context, "Invalid amount (Max: ₹${String.format(Locale.US, "%.2f", inrBalance)})", Toast.LENGTH_SHORT).show()
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF0EA5E9))
                ) {
                    Text(if (isBuyingCoins) "Buying..." else "Buy Coins", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(enabled = !isBuyingCoins, onClick = { showConvertInrToCoinsDialog = false }) { Text("Cancel", color = Color(0xFF94A3B8)) }
            },
            containerColor = Color(0xFF1E293B)
        )
    }

    // --- DIALOG 4: WITHDRAW TO CREATOR UPI OR INDIAN BANK ---
    if (showWithdrawDialog) {
        var selectedPayoutType by remember { mutableStateOf(if (isUpiLinked) "UPI" else "BANK") }
        var isSubmittingWithdrawal by remember { mutableStateOf(false) }
        val withdrawTxnId = remember(showWithdrawDialog) {
            com.example.repository.ServerWalletClient.newTransactionId("WDR")
        }
        AlertDialog(
            onDismissRequest = { if (!isSubmittingWithdrawal) showWithdrawDialog = false },
            title = { Text("Request Creator Payout", fontWeight = FontWeight.Bold, color = Color.White) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    if (!isBankLinked && !isUpiLinked) {
                        Text(
                            "⚠️ No UPI ID or Indian Bank account linked yet. Please tap 'Link UPI/Bank' first.",
                            color = Color(0xFFFF5252),
                            fontSize = 12.sp
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            if (isUpiLinked) {
                                FilterChip(
                                    selected = selectedPayoutType == "UPI",
                                    onClick = { selectedPayoutType = "UPI" },
                                    label = { Text("UPI ($creatorUpiId)", maxLines = 1, overflow = TextOverflow.Ellipsis) }
                                )
                            }
                            if (isBankLinked) {
                                FilterChip(
                                    selected = selectedPayoutType == "BANK",
                                    onClick = { selectedPayoutType = "BANK" },
                                    label = { Text("Bank (••${bankAccountNumber.takeLast(4)})") }
                                )
                            }
                        }
                        if (selectedPayoutType == "UPI" && isUpiLinked) {
                            Text("Destination UPI: $creatorUpiId", color = Color(0xFF00E676), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
                        } else if (isBankLinked) {
                            Text("Destination Bank: ${selectedBank?.name} (A/C ••••${bankAccountNumber.takeLast(4)})", color = Color(0xFF00E5FF), fontSize = 12.sp)
                        }
                    }

                    Text("Available Cash: ₹${String.format(Locale.US, "%.2f", inrBalance)}", color = Color(0xFF4ADE80), fontWeight = FontWeight.Bold)
                    Text("Min Payout: ₹${monetizationSettings.minWithdrawalInr.toInt()} • Synced live with Admin Payouts", color = Color(0xFF94A3B8), fontSize = 11.sp)

                    OutlinedTextField(
                        value = withdrawAmountText,
                        onValueChange = { withdrawAmountText = it },
                        label = { Text("Amount to withdraw (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = !isSubmittingWithdrawal,
                    onClick = {
                        if (isSubmittingWithdrawal) return@Button
                        val amt = withdrawAmountText.toDoubleOrNull() ?: 0.0
                        if (isWalletLocked) {
                            Toast.makeText(context, "🔒 Wallet is locked: ${walletLockReason.ifBlank { "Contact Admin" }}", Toast.LENGTH_LONG).show()
                        } else if (!isBankLinked && !isUpiLinked) {
                            Toast.makeText(context, "Please link your UPI ID or Bank Account first", Toast.LENGTH_SHORT).show()
                        } else if (amt < monetizationSettings.minWithdrawalInr) {
                            Toast.makeText(context, "Minimum withdrawal is ₹${monetizationSettings.minWithdrawalInr.toInt()}", Toast.LENGTH_SHORT).show()
                        } else if (amt > inrBalance) {
                            Toast.makeText(context, "Insufficient cash balance", Toast.LENGTH_SHORT).show()
                        } else {
                            isSubmittingWithdrawal = true
                            coroutineScope.launch {
                                val useUpi = selectedPayoutType == "UPI" && isUpiLinked
                                val res = com.example.repository.ServerWalletClient.requestWithdrawal(
                                    amount = amt,
                                    payoutMethod = if (useUpi) "UPI" else "BANK",
                                    upiId = if (useUpi) creatorUpiId else "",
                                    bankName = if (useUpi) "UPI Direct ($creatorUpiId)" else (selectedBank?.name ?: "Indian Bank"),
                                    accountNumber = if (useUpi) creatorUpiId else bankAccountNumber,
                                    ifscCode = if (useUpi) "UPI" else bankIfscCode,
                                    accountHolderName = bankAccountHolder.ifBlank { currentUsername },
                                    transactionId = withdrawTxnId
                                )
                                isSubmittingWithdrawal = false
                                res.onSuccess { json ->
                                    inrBalance = json.optDouble("afterInr", (inrBalance - amt).coerceAtLeast(0.0))
                                    com.example.ui.components.CoinCelebrationController.triggerCoinWithdraw(
                                        context = context,
                                        amountLabel = "₹${amt.toInt()} Withdrawal Requested",
                                        subtitle = "Sent to Server & Admin Queue"
                                    )
                                    Toast.makeText(context, "Payout request of ₹$amt submitted to Admin Panel!", Toast.LENGTH_LONG).show()
                                    showWithdrawDialog = false
                                    withdrawAmountText = ""
                                    refreshWalletData()
                                }.onFailure { err ->
                                    Toast.makeText(context, err.message ?: "Withdrawal failed on server", Toast.LENGTH_LONG).show()
                                }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEE1D52))
                ) {
                    Text(if (isSubmittingWithdrawal) "Submitting..." else "Submit Payout Request", color = Color.White)
                }
            },
            dismissButton = {
                TextButton(enabled = !isSubmittingWithdrawal, onClick = { showWithdrawDialog = false }) { Text("Cancel", color = Color(0xFF94A3B8)) }
            },
            containerColor = Color(0xFF1E293B)
        )
    }

    // --- REAL INDIAN UPI PAYMENT BOTTOM SHEET FOR WALLET TOP-UP ---
    activeUpiDepositAmount?.let { topUpAmt ->
        com.example.ui.components.RealUpiPaymentBottomSheet(
            title = "Wallet & Coin Top-Up (₹${topUpAmt.toInt()})",
            subtitle = "Adds ₹${topUpAmt.toInt()} Cash + ${(topUpAmt * 10).toInt()} Coins",
            amountRupees = topUpAmt,
            productType = com.example.model.PaymentProductType.WALLET_DEPOSIT,
            onDismiss = { activeUpiDepositAmount = null },
            onPaymentVerified = { _ ->
                activeUpiDepositAmount = null
                coroutineScope.launch { refreshWalletData() }
            },
            onUtrSubmitted = { _, _ ->
                activeUpiDepositAmount = null
                coroutineScope.launch { refreshWalletData() }
            }
        )
    }

    // --- DIALOG 5: BANK-GRADE ADD FUNDS VIA UPI BOTTOM SHEET ---
    if (showDepositDialog) {
        val depositSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val depositPresets = listOf(50, 100, 200, 500, 1000, 2000)
        val parsedAmount = depositAmountText.toDoubleOrNull() ?: 0.0
        val estimatedCoins = (parsedAmount * monetizationSettings.inrToCoinsRate).toLong()

        ModalBottomSheet(
            onDismissRequest = { showDepositDialog = false },
            sheetState = depositSheetState,
            containerColor = Color(0xFF0F172A),
            contentColor = Color.White,
            shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
            dragHandle = {
                Box(
                    modifier = Modifier
                        .padding(top = 12.dp, bottom = 6.dp)
                        .width(42.dp)
                        .height(4.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.25f))
                )
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = "Add Funds via UPI",
                            color = Color.White,
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 20.sp
                        )
                        Text(
                            text = "Instant wallet credit with verified UTR",
                            color = Color(0xFF94A3B8),
                            fontSize = 12.sp
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(20.dp),
                        color = Color(0xFF16A34A).copy(alpha = 0.18f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF22C55E).copy(alpha = 0.6f))
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.VerifiedUser,
                                contentDescription = null,
                                tint = Color(0xFF4ADE80),
                                modifier = Modifier.size(14.dp)
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("100% Safe", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        }
                    }
                }

                // Large Interactive Amount Input Card
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    color = Color(0xFF1E293B),
                    border = androidx.compose.foundation.BorderStroke(1.2.dp, Color(0xFF334155))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            text = "ENTER AMOUNT (INR)",
                            color = Color(0xFF94A3B8),
                            fontSize = 11.sp,
                            fontWeight = FontWeight.Bold,
                            letterSpacing = 0.8.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = "₹",
                                color = Color(0xFF4ADE80),
                                fontSize = 30.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            OutlinedTextField(
                                value = depositAmountText,
                                onValueChange = { depositAmountText = it.filter { ch -> ch.isDigit() || ch == '.' }.take(7) },
                                placeholder = { Text("100", color = Color(0xFF64748B), fontSize = 24.sp, fontWeight = FontWeight.Bold) },
                                textStyle = LocalTextStyle.current.copy(
                                    color = Color.White,
                                    fontSize = 26.sp,
                                    fontWeight = FontWeight.ExtraBold
                                ),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.weight(1f),
                                singleLine = true,
                                colors = OutlinedTextFieldDefaults.colors(
                                    focusedBorderColor = Color.Transparent,
                                    unfocusedBorderColor = Color.Transparent,
                                    cursorColor = Color(0xFF4ADE80)
                                )
                            )
                        }
                        if (parsedAmount >= 10.0) {
                            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))
                            Spacer(modifier = Modifier.height(10.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("Wallet Cash + Bonus Value", color = Color(0xFF94A3B8), fontSize = 11.5.sp)
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = Color(0xFFFFD700).copy(alpha = 0.14f)
                                ) {
                                    Row(
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        com.example.ui.components.CoinIcon(size = 13.dp)
                                        Spacer(modifier = Modifier.width(4.dp))
                                        Text(
                                            text = "₹${parsedAmount.toInt()} + ${com.example.utils.NumberFormatUtils.formatCount(estimatedCoins.toInt())} Coins",
                                            color = Color(0xFFFFD700),
                                            fontSize = 11.5.sp,
                                            fontWeight = FontWeight.Bold
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                // 2-Row Preset Grid (6 Amounts)
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Quick Select",
                        color = Color(0xFFCBD5E1),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.SemiBold
                    )
                    depositPresets.chunked(3).forEach { rowPresets ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            rowPresets.forEach { preset ->
                                val isSelected = depositAmountText == preset.toString()
                                val isPopular = preset == 200
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(
                                            if (isSelected) Color(0xFF16A34A).copy(alpha = 0.24f)
                                            else Color(0xFF1E293B)
                                        )
                                        .border(
                                            width = if (isSelected) 1.5.dp else 1.dp,
                                            color = if (isSelected) Color(0xFF4ADE80) else Color(0xFF334155),
                                            shape = RoundedCornerShape(14.dp)
                                        )
                                        .clickable {
                                            SoundManager.playClickSound()
                                            depositAmountText = preset.toString()
                                        }
                                        .padding(vertical = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                        Text(
                                            text = "₹$preset",
                                            color = if (isSelected) Color(0xFF4ADE80) else Color.White,
                                            fontWeight = FontWeight.ExtraBold,
                                            fontSize = 14.sp
                                        )
                                        if (isPopular) {
                                            Spacer(modifier = Modifier.height(2.dp))
                                            Text(
                                                text = "POPULAR",
                                                color = Color(0xFFFBBF24),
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

                // Supported UPI Apps Strip
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    listOf("GPay", "PhonePe", "Paytm", "BHIM", "QR/UTR").forEach { appLabel ->
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(10.dp),
                            color = Color(0xFF1E293B),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color.White.copy(alpha = 0.08f))
                        ) {
                            Text(
                                text = appLabel,
                                color = Color(0xFFCBD5E1),
                                fontSize = 10.sp,
                                fontWeight = FontWeight.SemiBold,
                                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                                modifier = Modifier.padding(vertical = 7.dp)
                            )
                        }
                    }
                }

                // Primary CTA Button
                Button(
                    onClick = {
                        val amt = depositAmountText.toDoubleOrNull() ?: 100.0
                        if (amt >= 10.0) {
                            SoundManager.playClickSound()
                            showDepositDialog = false
                            activeUpiDepositAmount = amt
                        } else {
                            Toast.makeText(context, "Minimum deposit amount is ₹10", Toast.LENGTH_SHORT).show()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Color.Transparent),
                    contentPadding = PaddingValues(0.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(listOf(Color(0xFF16A34A), Color(0xFF00E676)))
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = if (parsedAmount >= 10.0) "Proceed to Pay ₹${parsedAmount.toInt()} →" else "Enter Amount (Min ₹10)",
                            color = Color(0xFF052E16),
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 15.sp
                        )
                    }
                }

                Text(
                    text = "Secured Indian UPI Gateway • Zero hidden convenience fees",
                    color = Color(0xFF64748B),
                    fontSize = 11.sp,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp)
                )
            }
        }
    }

    // --- DIALOG 6: 3D ANIMATED PER-VIDEO REVENUE & ENGAGEMENT BREAKDOWN ---
    selectedVideoDetail?.let { vid ->
        Dialog(onDismissRequest = { selectedVideoDetail = null }) {
            Card(
                shape = RoundedCornerShape(24.dp),
                colors = CardDefaults.cardColors(containerColor = Color(0xFF1E293B)),
                border = androidx.compose.foundation.BorderStroke(1.5.dp, Brush.linearGradient(listOf(Color(0xFF00E5FF), Color(0xFFEE1D52)))),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp)
            ) {
                Column(
                    modifier = Modifier
                        .padding(20.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("🎬", fontSize = 20.sp)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("3D Video Revenue Breakdown", fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color.White)
                        }
                        IconButton(onClick = { selectedVideoDetail = null }) {
                            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color(0xFF94A3B8))
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Media preview header card
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .background(Color(0xFF0F172A), RoundedCornerShape(14.dp))
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (vid.thumbnailUrl.isNotBlank()) {
                            SubcomposeAsyncImage(
                                model = vid.thumbnailUrl,
                                contentDescription = null,
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color.Black),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .size(64.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(Color(0xFF1E293B)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayCircle,
                                    contentDescription = null,
                                    tint = Color(0xFF64748B),
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(vid.title, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Uploaded on ${dateFormatter.format(Date(vid.timestamp))}", color = Color(0xFF94A3B8), fontSize = 10.sp)
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // 4 Grid Metric 3D Cards
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Metric 1: Views
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF0F172A),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF38BDF8).copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("👀 Views", color = Color(0xFF38BDF8), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("${vid.views}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        // Metric 2: Likes
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF0F172A),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFF43F5E).copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("❤️ Likes", color = Color(0xFFF43F5E), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("${vid.likes}", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(10.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        // Metric 3: CPM Rate
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF0F172A),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFFFBBF24).copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("📈 CPM Rate", color = Color(0xFFFBBF24), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("₹${monetizationSettings.videoCpmInr.toInt()}/1k", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        // Metric 4: Total Revenue
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(14.dp),
                            color = Color(0xFF0F172A),
                            border = androidx.compose.foundation.BorderStroke(1.dp, Color(0xFF4ADE80).copy(alpha = 0.5f))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text("💰 Revenue", color = Color(0xFF4ADE80), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(modifier = Modifier.height(4.dp))
                                Text("₹${String.format(Locale.US, "%.2f", vid.earningsInr)}", color = Color(0xFF4ADE80), fontSize = 18.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    // Payout Verification Card
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(14.dp),
                        color = if (vid.isPaid) Color(0xFF14532D).copy(alpha = 0.4f) else Color(0xFF78350F).copy(alpha = 0.4f),
                        border = androidx.compose.foundation.BorderStroke(1.dp, if (vid.isPaid) Color(0xFF22C55E) else Color(0xFFF59E0B))
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Icon(
                                    imageVector = if (vid.isPaid) Icons.Default.CheckCircle else Icons.Default.HourglassTop,
                                    contentDescription = null,
                                    tint = if (vid.isPaid) Color(0xFF4ADE80) else Color(0xFFFBBF24),
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (vid.isPaid) "PAYOUT CONFIRMED & CREDITED" else "SOCIAL INDIA VERIFYING",
                                    fontWeight = FontWeight.Bold,
                                    fontSize = 12.sp,
                                    color = if (vid.isPaid) Color(0xFF4ADE80) else Color(0xFFFBBF24)
                                )
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = if (vid.isPaid)
                                    "Social India has reviewed and verified ₹${String.format(Locale.US, "%.2f", vid.earningsInr)} for this video. The money is credited to your Cash Wallet and ready for bank withdrawal."
                                else
                                    "Your video is generating views and CPM revenue. Social India reviews and releases payouts directly to your Cash Wallet every week/month.",
                                color = Color.White,
                                fontSize = 11.sp,
                                lineHeight = 16.sp
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(18.dp))

                    Button(
                        onClick = { selectedVideoDetail = null },
                        modifier = Modifier.fillMaxWidth().height(44.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF334155)),
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        Text("Close Details", color = Color.White, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }
}
