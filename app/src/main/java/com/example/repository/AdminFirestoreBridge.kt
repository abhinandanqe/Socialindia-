package com.example.repository

import com.example.model.RepositoryManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Transaction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.math.abs
import kotlin.math.round

/**
 * Verified-Admin Firestore transaction engine used ONLY when Firebase Cloud Functions
 * return HTTP 404 (not deployed on the project / Spark plan).
 *
 * Security guarantees:
 * - Every mutating method verifies that the current Firebase Auth caller holds verified Admin role.
 * - Normal users are NEVER routed here for balance credits/modifications (enforced both here and in firestore.rules).
 * - All balance changes run atomically inside Firestore `runTransaction` guarded by `idempotency_keys/{transactionId}`
 *   and write `wallet_transactions` + `wallet_audit_logs` records, preventing negative balances and double-taps.
 */
object AdminFirestoreBridge {

    private const val ADMIN_ALLOWLIST_EMAIL = "abhinandankumar7867@gmail.com"
    private val db: FirebaseFirestore get() = RepositoryManager.firestore

    private fun roundInr(value: Double): Double = round(value * 100.0) / 100.0

    suspend fun requireVerifiedAdminUid(): String {
        val currentUser = FirebaseAuth.getInstance().currentUser
            ?: throw SecurityException("Authentication required. Please sign in.")
        val uid = currentUser.uid
        val snap = db.collection("users").document(uid).get().await()
        val data = snap.data ?: emptyMap<String, Any?>()
        val isFlagAdmin = (data["isAdmin"] as? Boolean) == true ||
            (data["role"] as? String).equals("admin", ignoreCase = true)
        val isVerifiedEmailAdmin = currentUser.email.equals(ADMIN_ALLOWLIST_EMAIL, ignoreCase = true) &&
            currentUser.isEmailVerified
        if (!isFlagAdmin && !isVerifiedEmailAdmin) {
            throw SecurityException("Admin role required")
        }
        return uid
    }

    private fun readBalances(
        userSnap: DocumentSnapshot,
        walletSnap: DocumentSnapshot
    ): Triple<Double, Long, Boolean> {
        val uInr = (userSnap.getDouble("walletBalance") ?: userSnap.getDouble("availableBalance") ?: 0.0)
        val wInr = if (walletSnap.exists()) {
            walletSnap.getDouble("availableBalance") ?: uInr
        } else {
            uInr
        }
        val uCoins = userSnap.getLong("coins") ?: (userSnap.getLong("coinBalance") ?: 0L)
        val wCoins = if (walletSnap.exists()) {
            walletSnap.getLong("coinsBalance") ?: uCoins
        } else {
            uCoins
        }
        val locked = (userSnap.getBoolean("walletLocked") == true) ||
            (walletSnap.exists() && walletSnap.getBoolean("walletLocked") == true)
        val safeInr = if (walletSnap.exists()) roundInr(wInr) else roundInr(uInr)
        val safeCoins = if (walletSnap.exists()) wCoins else uCoins
        return Triple(safeInr, safeCoins, locked)
    }

    private fun executeAtomicAdminWalletMutation(
        txn: Transaction,
        uid: String,
        transactionId: String,
        type: String,
        direction: String,
        description: String,
        actorUid: String,
        counterpartyId: String = "",
        contentId: String = "",
        deltaInr: Double = 0.0,
        deltaCoins: Long = 0L,
        deltaEarnings: Double = 0.0,
        clampFloorZeroOnDebit: Boolean = false,
        extraUserUpdates: Map<String, Any> = emptyMap(),
        nowMs: Long = System.currentTimeMillis()
    ): JSONObject {
        val cleanUid = uid.trim()
        val cleanTxnId = transactionId.trim()
        require(cleanUid.isNotEmpty() && cleanTxnId.isNotEmpty()) { "Invalid uid or transactionId" }
        require(deltaInr.isFinite()) { "Invalid INR amount" }

        val idempRef = db.collection("idempotency_keys").document(cleanTxnId)
        val idempSnap = txn.get(idempRef)
        if (idempSnap.exists()) {
            return JSONObject().apply {
                put("deduplicated", true)
                put("transactionId", cleanTxnId)
                put("afterInr", idempSnap.getDouble("afterInr") ?: 0.0)
                put("afterCoins", idempSnap.getLong("afterCoins") ?: 0L)
            }
        }

        val userRef = db.collection("users").document(cleanUid)
        val walletRef = db.collection("wallets").document(cleanUid)
        val userSnap = txn.get(userRef)
        val walletSnap = txn.get(walletRef)

        val (beforeInr, beforeCoins, _) = readBalances(userSnap, walletSnap)
        var afterInr = roundInr(beforeInr + deltaInr)
        var afterCoins = beforeCoins + deltaCoins

        if (clampFloorZeroOnDebit) {
            if (afterInr < 0.0) afterInr = 0.0
            if (afterCoins < 0L) afterCoins = 0L
        } else {
            if (deltaInr < 0.0 && afterInr < 0.0) {
                throw IllegalStateException("Insufficient wallet balance: need ₹${roundInr(-deltaInr)}, have ₹$beforeInr")
            }
            if (deltaCoins < 0L && afterCoins < 0L) {
                throw IllegalStateException("Insufficient coins: need ${-deltaCoins}, have $beforeCoins")
            }
        }
        afterInr = afterInr.coerceAtLeast(0.0)
        afterCoins = afterCoins.coerceAtLeast(0L)

        val userUpdates = mutableMapOf<String, Any>(
            "walletBalance" to afterInr,
            "availableBalance" to afterInr,
            "cashBalance" to afterInr,
            "coins" to afterCoins,
            "coinBalance" to afterCoins
        )
        if (deltaEarnings != 0.0) {
            val prevEarnings = userSnap.getDouble("earnings") ?: 0.0
            userUpdates["earnings"] = roundInr((prevEarnings + deltaEarnings).coerceAtLeast(0.0))
        }
        userUpdates.putAll(extraUserUpdates)

        val walletUpdates = mapOf(
            "userId" to cleanUid,
            "availableBalance" to afterInr,
            "coinsBalance" to afterCoins,
            "updatedAt" to nowMs
        )

        val txnRecord = mapOf(
            "id" to cleanTxnId,
            "transactionId" to cleanTxnId,
            "userId" to cleanUid,
            "type" to type,
            "direction" to direction,
            "amount" to roundInr(abs(deltaInr)),
            "deltaInr" to roundInr(afterInr - beforeInr),
            "deltaCoins" to (afterCoins - beforeCoins),
            "beforeInr" to beforeInr,
            "afterInr" to afterInr,
            "beforeCoins" to beforeCoins,
            "afterCoins" to afterCoins,
            "description" to description,
            "actorUid" to actorUid,
            "counterpartyId" to counterpartyId,
            "contentId" to contentId,
            "status" to "SUCCESS",
            "timestamp" to nowMs
        )

        val auditRecord = mapOf(
            "id" to cleanTxnId,
            "transactionId" to cleanTxnId,
            "userId" to cleanUid,
            "actorUid" to actorUid,
            "type" to type,
            "beforeInr" to beforeInr,
            "afterInr" to afterInr,
            "beforeCoins" to beforeCoins,
            "afterCoins" to afterCoins,
            "reason" to description,
            "source" to "ADMIN_FIRESTORE_ATOMIC",
            "createdAt" to nowMs
        )

        txn.set(userRef, userUpdates, SetOptions.merge())
        txn.set(walletRef, walletUpdates, SetOptions.merge())
        txn.set(db.collection("wallet_transactions").document(cleanTxnId), txnRecord)
        txn.set(db.collection("wallet_audit_logs").document(cleanTxnId), auditRecord)
        txn.set(
            idempRef,
            mapOf(
                "transactionId" to cleanTxnId,
                "userId" to cleanUid,
                "type" to type,
                "afterInr" to afterInr,
                "afterCoins" to afterCoins,
                "createdAt" to nowMs
            )
        )

        return JSONObject().apply {
            put("deduplicated", false)
            put("transactionId", cleanTxnId)
            put("beforeInr", beforeInr)
            put("afterInr", afterInr)
            put("beforeCoins", beforeCoins)
            put("afterCoins", afterCoins)
        }
    }

    suspend fun adminAdjustWallet(
        userId: String,
        isCredit: Boolean,
        amountInr: Double,
        coinsDelta: Long,
        reason: String,
        transactionId: String,
        clampFloorZero: Boolean = false
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val adminUid = requireVerifiedAdminUid()
            require(userId.isNotBlank()) { "userId is required" }
            require(amountInr.isFinite() && amountInr >= 0.0 && coinsDelta >= 0L) { "Amounts cannot be negative" }
            require(amountInr > 0.0 || coinsDelta > 0L) { "Enter a valid positive ₹ amount or coins > 0" }

            val now = System.currentTimeMillis()
            val txnId = transactionId.ifBlank { ServerWalletClient.newTransactionId("ADM_ADJ") }
            val result = db.runTransaction { txn ->
                executeAtomicAdminWalletMutation(
                    txn = txn,
                    uid = userId,
                    transactionId = txnId,
                    type = if (isCredit) "ADMIN_WALLET_CREDIT" else if (clampFloorZero) "ADMIN_CONFISCATE_ILLEGAL" else "ADMIN_WALLET_DEBIT",
                    direction = if (isCredit) "CREDIT_AVAILABLE" else "DEBIT",
                    description = reason.ifBlank { if (isCredit) "Admin Wallet Credit" else "Admin Wallet Debit" },
                    actorUid = adminUid,
                    deltaInr = if (isCredit) amountInr else -amountInr,
                    deltaCoins = if (isCredit) coinsDelta else -coinsDelta,
                    clampFloorZeroOnDebit = !isCredit && clampFloorZero,
                    extraUserUpdates = mapOf("lastWalletAdminAdjustmentAt" to now),
                    nowMs = now
                )
            }.await().apply { put("success", true) }
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminToggleWalletLock(
        userId: String,
        lock: Boolean,
        reason: String
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            requireVerifiedAdminUid()
            require(userId.isNotBlank()) { "userId is required" }
            val cleanReason = if (lock) reason.ifBlank { "Wallet temporarily locked by Admin" }.take(240) else ""
            val now = System.currentTimeMillis()
            db.runTransaction { txn ->
                val userRef = db.collection("users").document(userId)
                val walletRef = db.collection("wallets").document(userId)
                txn.set(userRef, mapOf("walletLocked" to lock, "walletLockReason" to cleanReason), SetOptions.merge())
                txn.set(
                    walletRef,
                    mapOf("userId" to userId, "walletLocked" to lock, "walletLockReason" to cleanReason, "updatedAt" to now),
                    SetOptions.merge()
                )
                null
            }.await()
            Result.success(JSONObject().apply {
                put("success", true)
                put("userId", userId)
                put("locked", lock)
            })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminSetUserRole(userId: String, isAdmin: Boolean): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val adminUid = requireVerifiedAdminUid()
            require(userId.isNotBlank()) { "userId is required" }
            if (adminUid == userId && !isAdmin) {
                throw IllegalStateException("Cannot remove your own active Admin role")
            }
            db.collection("users").document(userId).set(
                mapOf(
                    "isAdmin" to isAdmin,
                    "role" to if (isAdmin) "admin" else "user"
                ),
                SetOptions.merge()
            ).await()
            Result.success(JSONObject().apply {
                put("success", true)
                put("userId", userId)
                put("isAdmin", isAdmin)
            })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminSetSpinEnabled(enabled: Boolean): Result<Boolean> = withContext(Dispatchers.IO) {
        try {
            val adminUid = requireVerifiedAdminUid()
            db.collection("app_config").document("spin_config").set(
                mapOf(
                    "enabled" to enabled,
                    "updatedAt" to System.currentTimeMillis(),
                    "updatedBy" to adminUid
                ),
                SetOptions.merge()
            ).await()
            Result.success(enabled)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminScanWrongBalances(): Result<BalanceAnomalyScanResult> = withContext(Dispatchers.IO) {
        try {
            requireVerifiedAdminUid()
            val usersSnap = db.collection("users").limit(300).get().await()
            val walletsSnap = db.collection("wallets").limit(300).get().await()
            val txnSnap = db.collection("wallet_transactions").limit(600).get().await()

            val walletsById = walletsSnap.documents.associateBy { it.id }
            val ledgerNetByUser = mutableMapOf<String, Double>()
            for (d in txnSnap.documents) {
                val uid = d.getString("userId") ?: continue
                val delta = d.getDouble("deltaInr") ?: run {
                    val amt = d.getDouble("amount") ?: 0.0
                    val dir = d.getString("direction") ?: ""
                    if (dir == "DEBIT") -amt else amt
                }
                ledgerNetByUser[uid] = roundInr((ledgerNetByUser[uid] ?: 0.0) + delta)
            }

            val anomalies = mutableListOf<BalanceAnomalyRecord>()
            for (uDoc in usersSnap.documents) {
                val uid = uDoc.id
                val wDoc = walletsById[uid]
                val uInr = roundInr(uDoc.getDouble("walletBalance") ?: uDoc.getDouble("availableBalance") ?: 0.0)
                val uCoins = uDoc.getLong("coins") ?: uDoc.getLong("coinBalance") ?: 0L
                val wInr = wDoc?.getDouble("availableBalance")?.let { roundInr(it) }
                val wCoins = wDoc?.getLong("coinsBalance")
                val reasons = mutableListOf<String>()

                if (uInr < 0.0 || uCoins < 0L || (wInr != null && wInr < 0.0) || (wCoins != null && wCoins < 0L)) {
                    reasons.add("NEGATIVE_BALANCE")
                }
                if (wInr != null && abs(uInr - wInr) > 0.5) {
                    reasons.add("INR_MISMATCH_USER_${uInr}_WALLET_${wInr}")
                }
                if (wCoins != null && uCoins != wCoins) {
                    reasons.add("COINS_MISMATCH_USER_${uCoins}_WALLET_${wCoins}")
                }
                val ledgerSum = ledgerNetByUser[uid]
                if ((uInr > 0.0 || uCoins > 0L) && ledgerSum == null) {
                    reasons.add("UNBACKED_BALANCE_NO_LEDGER")
                } else if (ledgerSum != null && uInr > ledgerSum + 1.0) {
                    reasons.add("OVER_LEDGER_BALANCE_LEDGER_${ledgerSum}_ACTUAL_${uInr}")
                }

                if (reasons.isNotEmpty()) {
                    anomalies.add(
                        BalanceAnomalyRecord(
                            userId = uid,
                            username = uDoc.getString("username") ?: "User",
                            email = uDoc.getString("email") ?: "",
                            userWalletBalance = uInr,
                            walletAvailableBalance = wInr,
                            userCoins = uCoins,
                            walletCoins = wCoins,
                            reasons = reasons
                        )
                    )
                }
            }
            Result.success(
                BalanceAnomalyScanResult(
                    scannedUsers = usersSnap.documents.size,
                    anomalies = anomalies,
                    modifiedAutomatically = false
                )
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminProcessWithdrawal(
        withdrawalId: String,
        status: String,
        remarks: String = "",
        utrReference: String = "",
        refundToWallet: Boolean = true
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val adminUid = requireVerifiedAdminUid()
            require(withdrawalId.isNotBlank()) { "withdrawalId is required" }
            require(status in listOf("Processing", "Paid", "Completed", "Rejected")) { "Invalid status" }

            val now = System.currentTimeMillis()
            val result = db.runTransaction { txn ->
                val wRef = db.collection("withdrawals").document(withdrawalId)
                val wSnap = txn.get(wRef)
                if (!wSnap.exists()) throw IllegalStateException("Withdrawal request not found")

                val prevStatus = wSnap.getString("status") ?: "Pending"
                val targetUid = (wSnap.getString("userId") ?: "").trim()
                val amount = roundInr(wSnap.getDouble("amount") ?: 0.0)
                val deductedAtRequest = wSnap.getBoolean("deductedAtRequest") != false

                if (prevStatus == status) {
                    return@runTransaction JSONObject().apply {
                        put("success", true)
                        put("deduplicated", true)
                        put("withdrawalId", withdrawalId)
                        put("status", status)
                    }
                }
                if (prevStatus in listOf("Rejected", "Completed", "Paid")) {
                    throw IllegalStateException("Withdrawal already finalized ($prevStatus)")
                }

                if (status == "Rejected" && refundToWallet && deductedAtRequest && amount > 0.0 && targetUid.isNotEmpty()) {
                    executeAtomicAdminWalletMutation(
                        txn = txn,
                        uid = targetUid,
                        transactionId = "WDR_REFUND_$withdrawalId",
                        type = "WITHDRAWAL_REFUND",
                        direction = "CREDIT_AVAILABLE",
                        description = "Withdrawal rejected & refunded (${remarks.ifBlank { "Verification issue" }})",
                        actorUid = adminUid,
                        deltaInr = amount,
                        nowMs = now
                    )
                } else if (status in listOf("Completed", "Paid") && !deductedAtRequest && amount > 0.0 && targetUid.isNotEmpty()) {
                    executeAtomicAdminWalletMutation(
                        txn = txn,
                        uid = targetUid,
                        transactionId = "WDR_SETTLE_$withdrawalId",
                        type = "WITHDRAWAL_PAYOUT",
                        direction = "DEBIT",
                        description = "Withdrawal approved & paid (UTR: ${utrReference.ifBlank { withdrawalId }})",
                        actorUid = adminUid,
                        deltaInr = -amount,
                        nowMs = now
                    )
                }

                txn.update(
                    wRef,
                    mapOf(
                        "status" to status,
                        "adminRemarks" to remarks,
                        "utrReference" to utrReference,
                        "refundedToWallet" to (status == "Rejected" && refundToWallet && deductedAtRequest),
                        "reviewedBy" to adminUid,
                        "updatedAt" to now
                    )
                )
                txn.set(
                    db.collection("creator_payouts").document(withdrawalId),
                    mapOf(
                        "status" to status,
                        "remarks" to remarks,
                        "utrReference" to utrReference,
                        "processedAt" to now,
                        "reviewedBy" to adminUid
                    ),
                    SetOptions.merge()
                )
                JSONObject().apply {
                    put("success", true)
                    put("deduplicated", false)
                    put("withdrawalId", withdrawalId)
                    put("status", status)
                    put("amount", amount)
                }
            }.await()

            // Send notification outside transaction cleanly
            try {
                val wSnap = db.collection("withdrawals").document(withdrawalId).get().await()
                val targetUid = wSnap.getString("userId").orEmpty()
                val amount = (wSnap.getDouble("amount") ?: 0.0).toInt()
                if (targetUid.isNotBlank()) {
                    val notifId = "WDR_NOTIF_${withdrawalId}_$status"
                    val msg = when (status) {
                        "Completed", "Paid" -> "✅ Withdrawal of ₹$amount Paid! UTR: $utrReference"
                        "Rejected" -> if (refundToWallet) {
                            "❌ Withdrawal of ₹$amount rejected & refunded to wallet. $remarks"
                        } else {
                            "⛔ Withdrawal of ₹$amount rejected ($remarks)."
                        }
                        else -> "⏳ Withdrawal of ₹$amount is now Processing."
                    }
                    db.collection("notifications").document(notifId).set(
                        mapOf(
                            "id" to notifId,
                            "userId" to targetUid,
                            "fromUserId" to adminUid,
                            "username" to "SocialIndia Admin",
                            "type" to "WITHDRAWAL_${status.uppercase()}",
                            "text" to msg,
                            "timestamp" to com.google.firebase.Timestamp.now(),
                            "isRead" to false
                        )
                    ).await()
                }
            } catch (_: Exception) {}

            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminApproveExclusivePayment(purchaseId: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val adminUid = requireVerifiedAdminUid()
            require(purchaseId.isNotBlank()) { "purchaseId is required" }
            val now = System.currentTimeMillis()
            val result = db.runTransaction { txn ->
                val pRef = db.collection("exclusive_purchases").document(purchaseId)
                val pSnap = txn.get(pRef)
                if (!pSnap.exists()) throw IllegalStateException("Purchase record not found")

                val payoutStatus = pSnap.getString("adminPayoutStatus") ?: "pending"
                if (payoutStatus.equals("approved", ignoreCase = true)) {
                    return@runTransaction JSONObject().apply {
                        put("success", true)
                        put("alreadyApproved", true)
                        put("purchaseId", purchaseId)
                    }
                }

                val buyerId = pSnap.getString("buyerId").orEmpty()
                val creatorId = pSnap.getString("creatorId").orEmpty()
                val contentId = pSnap.getString("contentId").orEmpty()
                val amount = roundInr(pSnap.getDouble("amount") ?: 0.0)
                val netCreator = roundInr((pSnap.getDouble("creatorNetAmount") ?: (amount * 0.85)).coerceAtLeast(0.0))

                if (creatorId.isNotBlank() && netCreator > 0.0) {
                    executeAtomicAdminWalletMutation(
                        txn = txn,
                        uid = creatorId,
                        transactionId = "EX_ADM_APP_$purchaseId",
                        type = "EXCLUSIVE_ADMIN_APPROVED",
                        direction = "CREDIT_AVAILABLE",
                        description = "Admin approved paid content payout ($contentId)",
                        actorUid = adminUid,
                        counterpartyId = buyerId,
                        contentId = contentId,
                        deltaInr = netCreator,
                        deltaEarnings = netCreator,
                        nowMs = now
                    )
                }

                if (buyerId.isNotBlank() && contentId.isNotBlank()) {
                    val entId = "${buyerId}_$contentId"
                    txn.set(
                        db.collection("content_entitlements").document(entId),
                        mapOf(
                            "entitlementId" to entId,
                            "userId" to buyerId,
                            "creatorId" to creatorId,
                            "contentId" to contentId,
                            "entitlementType" to (pSnap.getString("contentType") ?: "INDIVIDUAL_POST"),
                            "validUntil" to -1L,
                            "active" to true,
                            "purchaseTxnId" to (pSnap.getString("transactionRef") ?: purchaseId),
                            "grantedAt" to now
                        ),
                        SetOptions.merge()
                    )
                }

                txn.update(
                    pRef,
                    mapOf(
                        "status" to "approved",
                        "adminPayoutStatus" to "approved",
                        "adminApprovedAt" to now,
                        "adminApprovedBy" to adminUid,
                        "paymentVerified" to true
                    )
                )

                JSONObject().apply {
                    put("success", true)
                    put("alreadyApproved", false)
                    put("purchaseId", purchaseId)
                    put("netCreator", netCreator)
                }
            }.await()
            Result.success(result)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminRejectExclusivePayment(purchaseId: String, reason: String): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val adminUid = requireVerifiedAdminUid()
            require(purchaseId.isNotBlank()) { "purchaseId is required" }
            val now = System.currentTimeMillis()
            db.runTransaction { txn ->
                val pRef = db.collection("exclusive_purchases").document(purchaseId)
                val pSnap = txn.get(pRef)
                if (!pSnap.exists()) throw IllegalStateException("Purchase record not found")
                val buyerId = pSnap.getString("buyerId").orEmpty()
                val contentId = pSnap.getString("contentId").orEmpty()
                val amount = roundInr(pSnap.getDouble("amount") ?: 0.0)
                val method = pSnap.getString("paymentMethod").orEmpty()
                val wasSettledFromWallet = method.contains("WALLET", true) || method.contains("COIN", true)
                val prevPayout = pSnap.getString("adminPayoutStatus") ?: "pending"

                if (!prevPayout.equals("rejected", true) && wasSettledFromWallet && buyerId.isNotBlank() && amount > 0.0) {
                    executeAtomicAdminWalletMutation(
                        txn = txn,
                        uid = buyerId,
                        transactionId = "EX_ADM_REJ_$purchaseId",
                        type = "EXCLUSIVE_ADMIN_REJECT_REFUND",
                        direction = "CREDIT_AVAILABLE",
                        description = "Admin rejected paid content order & refunded ($reason)",
                        actorUid = adminUid,
                        contentId = contentId,
                        deltaInr = amount,
                        nowMs = now
                    )
                }
                if (buyerId.isNotBlank() && contentId.isNotBlank()) {
                    txn.set(
                        db.collection("content_entitlements").document("${buyerId}_$contentId"),
                        mapOf("active" to false, "revokedAt" to now),
                        SetOptions.merge()
                    )
                }
                txn.update(
                    pRef,
                    mapOf(
                        "status" to "rejected",
                        "adminPayoutStatus" to "rejected",
                        "adminRejectedAt" to now,
                        "adminRejectedBy" to adminUid,
                        "refundReason" to reason
                    )
                )
                null
            }.await()
            Result.success(JSONObject().apply { put("success", true); put("purchaseId", purchaseId) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminApproveDepositOrder(
        orderId: String,
        depositId: String,
        userId: String,
        amountRupees: Double,
        productType: String,
        utrNumber: String,
        creatorId: String = "",
        contentId: String = ""
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val adminUid = requireVerifiedAdminUid()
            val cleanOrderId = orderId.ifBlank { depositId }
            require(cleanOrderId.isNotBlank() && userId.isNotBlank() && amountRupees > 0.0) {
                "Valid orderId, userId, and positive amount required"
            }
            val now = System.currentTimeMillis()
            val cleanType = productType.trim().uppercase()
            val txnId = "DEP_ADM_$cleanOrderId"

            val res = db.runTransaction { txn ->
                val idempSnap = txn.get(db.collection("idempotency_keys").document(txnId))
                if (idempSnap.exists()) {
                    return@runTransaction JSONObject().apply {
                        put("success", true)
                        put("deduplicated", true)
                        put("orderId", cleanOrderId)
                    }
                }

                when (cleanType) {
                    "WALLET_DEPOSIT" -> {
                        val coinsToAdd = (amountRupees * 10.0).toLong().coerceAtLeast(1L)
                        executeAtomicAdminWalletMutation(
                            txn = txn,
                            uid = userId,
                            transactionId = txnId,
                            type = "WALLET_DEPOSIT",
                            direction = "CREDIT_AVAILABLE",
                            description = "Admin approved UPI deposit (UTR: ${utrNumber.ifBlank { cleanOrderId }})",
                            actorUid = adminUid,
                            deltaInr = amountRupees,
                            deltaCoins = coinsToAdd,
                            nowMs = now
                        )
                    }
                    "BLUE_TICK_VERIFICATION" -> {
                        txn.set(
                            db.collection("users").document(userId),
                            mapOf(
                                "isVerified" to true,
                                "blueTick" to true,
                                "verificationStatus" to "approved",
                                "verificationPaid" to true,
                                "verificationTxnId" to utrNumber.ifBlank { cleanOrderId },
                                "verifiedAt" to now
                            ),
                            SetOptions.merge()
                        )
                        txn.set(
                            db.collection("idempotency_keys").document(txnId),
                            mapOf("transactionId" to txnId, "userId" to userId, "type" to cleanType, "createdAt" to now)
                        )
                    }
                    "VIP_PRO_PASS" -> {
                        txn.set(
                            db.collection("users").document(userId),
                            mapOf(
                                "isPremium" to true,
                                "isVerified" to true,
                                "subscriptionTier" to "VIP_PRO",
                                "subscriptionActive" to true
                            ),
                            SetOptions.merge()
                        )
                        txn.set(
                            db.collection("idempotency_keys").document(txnId),
                            mapOf("transactionId" to txnId, "userId" to userId, "type" to cleanType, "createdAt" to now)
                        )
                    }
                    else -> {
                        if (creatorId.isNotBlank() && creatorId != userId) {
                            val netCreator = roundInr(amountRupees * 0.85)
                            executeAtomicAdminWalletMutation(
                                txn = txn,
                                uid = creatorId,
                                transactionId = txnId,
                                type = cleanType.ifBlank { "EXCLUSIVE_UNLOCK" },
                                direction = "CREDIT_AVAILABLE",
                                description = "Admin approved $cleanType payout (UTR: ${utrNumber.ifBlank { cleanOrderId }})",
                                actorUid = adminUid,
                                counterpartyId = userId,
                                contentId = contentId.ifBlank { cleanOrderId },
                                deltaInr = netCreator,
                                deltaEarnings = netCreator,
                                nowMs = now
                            )
                            if (contentId.isNotBlank()) {
                                val entId = "${userId}_$contentId"
                                txn.set(
                                    db.collection("content_entitlements").document(entId),
                                    mapOf(
                                        "entitlementId" to entId,
                                        "userId" to userId,
                                        "creatorId" to creatorId,
                                        "contentId" to contentId,
                                        "entitlementType" to cleanType.ifBlank { "INDIVIDUAL_POST" },
                                        "validUntil" to -1L,
                                        "active" to true,
                                        "purchaseTxnId" to utrNumber.ifBlank { cleanOrderId },
                                        "grantedAt" to now
                                    ),
                                    SetOptions.merge()
                                )
                                txn.set(
                                    db.collection("exclusive_purchases").document(entId),
                                    mapOf(
                                        "id" to entId,
                                        "buyerId" to userId,
                                        "creatorId" to creatorId,
                                        "contentId" to contentId,
                                        "contentType" to cleanType.ifBlank { "EXCLUSIVE_POST" },
                                        "amount" to amountRupees,
                                        "creatorNetAmount" to netCreator,
                                        "status" to "approved",
                                        "adminPayoutStatus" to "approved",
                                        "adminApprovedAt" to now,
                                        "adminApprovedBy" to adminUid,
                                        "paymentVerified" to true,
                                        "transactionRef" to utrNumber.ifBlank { cleanOrderId }
                                    ),
                                    SetOptions.merge()
                                )
                            }
                        } else {
                            txn.set(
                                db.collection("idempotency_keys").document(txnId),
                                mapOf("transactionId" to txnId, "userId" to userId, "type" to cleanType, "createdAt" to now)
                            )
                        }
                    }
                }

                txn.set(
                    db.collection("payment_orders").document(cleanOrderId),
                    mapOf(
                        "status" to "VERIFIED",
                        "utrNumber" to utrNumber.ifBlank { cleanOrderId },
                        "verifiedBy" to adminUid,
                        "verifiedAt" to now
                    ),
                    SetOptions.merge()
                )
                if (depositId.isNotBlank()) {
                    txn.set(
                        db.collection("deposit_requests").document(depositId),
                        mapOf(
                            "status" to "Approved",
                            "reviewedBy" to adminUid,
                            "updatedAt" to now
                        ),
                        SetOptions.merge()
                    )
                }

                JSONObject().apply {
                    put("success", true)
                    put("deduplicated", false)
                    put("orderId", cleanOrderId)
                }
            }.await()
            Result.success(res)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun adminRejectDepositOrder(
        orderId: String,
        depositId: String,
        utrNumber: String,
        reason: String
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val adminUid = requireVerifiedAdminUid()
            val cleanOrderId = orderId.ifBlank { depositId }
            val now = System.currentTimeMillis()
            if (cleanOrderId.isNotBlank()) {
                db.collection("payment_orders").document(cleanOrderId).set(
                    mapOf("status" to "REJECTED", "rejectionReason" to reason, "reviewedBy" to adminUid, "updatedAt" to now),
                    SetOptions.merge()
                ).await()
            }
            if (depositId.isNotBlank()) {
                db.collection("deposit_requests").document(depositId).set(
                    mapOf("status" to "Rejected", "rejectionReason" to reason, "reviewedBy" to adminUid, "updatedAt" to now),
                    SetOptions.merge()
                ).await()
            }
            if (utrNumber.length == 12) {
                db.collection("pending_utr_verifications").document(utrNumber).set(
                    mapOf("status" to "REJECTED", "reviewedBy" to adminUid, "updatedAt" to now),
                    SetOptions.merge()
                ).await()
            }
            Result.success(JSONObject().apply { put("success", true); put("orderId", cleanOrderId) })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Submits a non-admin Pending withdrawal request ONLY when `requestWithdrawal` Cloud Function
     * returns HTTP 404. Never writes user walletBalance or coins on client — Admin deducts atomically on approval.
     */
    suspend fun submitPendingWithdrawalFallback(
        amount: Double,
        payoutMethod: String,
        upiId: String,
        bankName: String,
        accountNumber: String,
        ifscCode: String,
        accountHolderName: String,
        transactionId: String
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val user = FirebaseAuth.getInstance().currentUser
                ?: throw SecurityException("Please sign in to withdraw")
            val uid = user.uid
            val cleanAmt = roundInr(amount)
            require(cleanAmt.isFinite() && cleanAmt >= 1.0 && cleanAmt <= 500000.0) {
                "Withdrawal amount must be between ₹1 and ₹5,00,000"
            }

            val userSnap = db.collection("users").document(uid).get().await()
            val walletSnap = db.collection("wallets").document(uid).get().await()
            val (availInr, _, locked) = readBalances(userSnap, walletSnap)
            if (locked) throw IllegalStateException("Wallet is temporarily locked by Admin")
            if (cleanAmt > availInr) {
                throw IllegalStateException("Insufficient cash balance: ₹$availInr available")
            }

            val username = userSnap.getString("username") ?: accountHolderName.ifBlank { "Creator" }
            val now = System.currentTimeMillis()
            val wId = transactionId.ifBlank { ServerWalletClient.newTransactionId("WDR") }

            // Client creates ONLY Pending request with deductedAtRequest = false.
            // Balance is NOT touched on client; Admin transaction deducts atomically on Paid/Completed.
            db.collection("withdrawals").document(wId).set(
                mapOf(
                    "id" to wId,
                    "userId" to uid,
                    "username" to username,
                    "amount" to cleanAmt,
                    "payoutMethod" to payoutMethod,
                    "upiId" to upiId,
                    "bankName" to bankName,
                    "accountNumber" to accountNumber,
                    "ifscCode" to ifscCode,
                    "accountHolderName" to accountHolderName.ifBlank { username },
                    "status" to "Pending",
                    "deductedAtRequest" to false,
                    "timestamp" to now
                )
            ).await()

            Result.success(JSONObject().apply {
                put("success", true)
                put("withdrawalId", wId)
                put("afterInr", availInr)
                put("pendingServerDeduction", true)
            })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }
}
