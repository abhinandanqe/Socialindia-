package com.example.payments

import android.util.Log
import com.example.model.*
import com.example.utils.UpiPaymentManager
import com.google.firebase.Timestamp
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.Date
import java.util.UUID

/**
 * SocialIndiaPaymentOrchestrator: Centralized Payment & Entitlement Engine
 *
 * Enforces:
 * - Backend-controlled payment order creation
 * - Authoritative atomic payment verification (Native UPI Intent & 12-Digit UTR Queue)
 * - Strict Idempotency & Replay Protection
 * - Dual Entitlement separation (Recurring Creator Subscriptions vs Permanent Post Unlocks)
 * - Transparent 90/10 Creator Earnings Ledger accounting
 * - Real-time Admin Panel UTR Verification & Instant Entitlement Fulfillment
 */
object SocialIndiaPaymentOrchestrator {
    private const val TAG = "PaymentOrchestrator"
    private val firestore get() = FirebaseFirestore.getInstance()

    private val socialIndiaPayProvider = SocialIndiaPayProvider()
    private val directUpiProvider = DirectUpiPaymentProvider()
    private val walletProvider = WalletPaymentProvider()
    private val sandboxProvider = SandboxPaymentProvider()

    private val utrRegex = Regex("^[0-9]{12}$")

    fun getSupportedChannels(): List<SocialIndiaPayChannel> = SocialIndiaPayChannel.values().toList()

    fun getProvider(providerId: String): PaymentProvider {
        return when (providerId.uppercase()) {
            SocialIndiaPayConfig.PROVIDER_SANDBOX -> sandboxProvider
            SocialIndiaPayConfig.PROVIDER_WALLET -> walletProvider
            SocialIndiaPayConfig.PROVIDER_DIRECT_UPI -> directUpiProvider
            else -> socialIndiaPayProvider
        }
    }

    fun isValidUtr(utr: String): Boolean {
        return utrRegex.matches(utr.trim())
    }

    /**
     * 1. Create a server-registered Payment Order
     */
    suspend fun createPaymentOrder(
        userId: String,
        productType: PaymentProductType,
        productId: String = "",
        creatorId: String = "",
        contentId: String = "",
        amountRupees: Double,
        providerId: String = SocialIndiaPayConfig.PROVIDER_SOCIAL_INDIA_PAY,
        userName: String = "",
        targetTitle: String = ""
    ): Result<PaymentOrder> = withContext(Dispatchers.IO) {
        if (userId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("User must be authenticated"))
        }

        try {
            val amountMinorUnits = (amountRupees * 100).toLong()
            val resolvedUserName = if (userName.isNotBlank()) {
                userName
            } else {
                try {
                    val userSnap = firestore.collection("users").document(userId).get().await()
                    userSnap.getString("username") ?: userSnap.getString("name") ?: "User_${userId.take(5)}"
                } catch (_: Exception) {
                    "User_${userId.take(5)}"
                }
            }

            val order = PaymentOrder(
                orderId = "ORD_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6).uppercase()}",
                userId = userId,
                userName = resolvedUserName,
                productType = productType.name,
                productId = productId.ifBlank { contentId },
                creatorId = creatorId,
                contentId = contentId,
                targetTitle = targetTitle,
                amountMinorUnits = amountMinorUnits,
                amountRupees = amountRupees,
                currency = "INR",
                provider = providerId,
                status = PaymentOrderStatus.PENDING.name,
                upiIdUsed = UpiPaymentManager.getAdminUpiId(),
                idempotencyKey = UUID.randomUUID().toString(),
                createdAt = System.currentTimeMillis()
            )

            firestore.collection("payment_orders").document(order.orderId)
                .set(order)
                .await()

            OnDevicePaymentTracker.recordInitiated(
                orderId = order.orderId,
                title = targetTitle.ifBlank { productType.name.replace("_", " ") },
                amount = amountRupees,
                payeeUpi = order.upiIdUsed,
                appUsed = if (providerId == SocialIndiaPayConfig.PROVIDER_WALLET) {
                    "Social India Wallet"
                } else {
                    SocialIndiaPayConfig.GATEWAY_DISPLAY_NAME
                }
            )

            Log.d(TAG, "Created Payment Order: ${order.orderId} for ₹$amountRupees ($productType)")
            Result.success(order)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create payment order", e)
            Result.failure(e)
        }
    }

    /**
     * 2. Submit 12-Digit UTR / Transaction Reference to Live Admin Verification Queue
     */
    suspend fun submitUtrForVerification(
        order: PaymentOrder,
        utrNumber: String,
        upiIdUsed: String = UpiPaymentManager.getAdminUpiId(),
        screenshotUrl: String = "",
        customNote: String = ""
    ): Result<PaymentOrder> = withContext(Dispatchers.IO) {
        val cleanUtr = utrNumber.trim()
        if (!isValidUtr(cleanUtr)) {
            return@withContext Result.failure(IllegalArgumentException("Invalid UTR. Please enter a valid 12-digit numeric UTR/Ref number."))
        }

        try {
            // Check duplicate UTR across pending_utr_verifications & payment_orders
            val existingUtrDoc = firestore.collection("pending_utr_verifications").document(cleanUtr).get().await()
            if (existingUtrDoc.exists()) {
                val existingOrderId = existingUtrDoc.getString("orderId") ?: ""
                val existingStatus = existingUtrDoc.getString("status") ?: ""
                if (existingOrderId != order.orderId && existingStatus != "REJECTED") {
                    return@withContext Result.failure(IllegalStateException("This 12-digit UTR ($cleanUtr) has already been submitted."))
                }
            }

            val duplicateOrders = firestore.collection("payment_orders")
                .whereEqualTo("utrNumber", cleanUtr)
                .limit(3)
                .get()
                .await()
            val hasDuplicateOrder = duplicateOrders.documents.any { doc ->
                doc.id != order.orderId && (doc.getString("status") == PaymentOrderStatus.VERIFIED.name || doc.getString("status") == PaymentOrderStatus.PENDING_VERIFICATION.name)
            }
            if (hasDuplicateOrder) {
                return@withContext Result.failure(IllegalStateException("UTR $cleanUtr is already linked to another payment."))
            }

            val now = System.currentTimeMillis()
            val resolvedUserName = order.userName.ifBlank {
                try {
                    val u = firestore.collection("users").document(order.userId).get().await()
                    u.getString("username") ?: u.getString("name") ?: "User_${order.userId.take(5)}"
                } catch (_: Exception) {
                    "User_${order.userId.take(5)}"
                }
            }

            val updatedOrder = order.copy(
                userName = resolvedUserName,
                status = PaymentOrderStatus.PENDING_VERIFICATION.name,
                utrNumber = cleanUtr,
                providerTxnId = cleanUtr,
                upiIdUsed = upiIdUsed
            )

            val batch = firestore.batch()

            // 1. Update payment_orders
            val orderRef = firestore.collection("payment_orders").document(order.orderId)
            batch.set(orderRef, updatedOrder, SetOptions.merge())

            // 2. Write to pending_utr_verifications/{cleanUtr}
            val utrRef = firestore.collection("pending_utr_verifications").document(cleanUtr)
            val utrPayload = mapOf(
                "utr" to cleanUtr,
                "utrNumber" to cleanUtr,
                "orderId" to order.orderId,
                "userId" to order.userId,
                "userName" to resolvedUserName,
                "creatorId" to order.creatorId,
                "contentId" to order.contentId,
                "productId" to order.productId,
                "productType" to order.productType,
                "targetTitle" to order.targetTitle,
                "amount" to order.amountRupees,
                "upiIdUsed" to upiIdUsed,
                "screenshotUrl" to screenshotUrl,
                "note" to customNote,
                "status" to "PENDING_ADMIN_REVIEW",
                "timestamp" to now
            )
            batch.set(utrRef, utrPayload, SetOptions.merge())

            // 3. Write to deposit_requests/{order.orderId} so Admin Panel Deposits & UTR Queue shows every request
            val depositRef = firestore.collection("deposit_requests").document(order.orderId)
            val depositReq = DepositRequest(
                id = order.orderId,
                userId = order.userId,
                username = resolvedUserName,
                amount = order.amountRupees,
                screenshotUrl = screenshotUrl,
                utrNumber = cleanUtr,
                orderId = order.orderId,
                productType = order.productType,
                creatorId = order.creatorId,
                contentId = order.contentId.ifBlank { order.productId },
                upiIdUsed = upiIdUsed,
                status = "Pending",
                timestamp = now
            )
            batch.set(depositRef, depositReq, SetOptions.merge())

            batch.commit().await()

            OnDevicePaymentTracker.recordUtrSubmitted(
                orderId = order.orderId,
                utrNumber = cleanUtr,
                title = order.targetTitle.ifBlank { order.productType.replace("_", " ") },
                amount = order.amountRupees,
                payeeUpi = upiIdUsed
            )

            Log.d(TAG, "Submitted UTR $cleanUtr for order ${order.orderId} (${order.productType})")
            Result.success(updatedOrder)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to submit UTR for verification", e)
            Result.failure(e)
        }
    }

    /**
     * 3. Authoritative Server Verification & Atomic Entitlement Activation
     */
    suspend fun verifyAndFulfillOrder(
        orderId: String,
        rawResponse: String,
        providerId: String = SocialIndiaPayConfig.PROVIDER_SOCIAL_INDIA_PAY
    ): Result<PaymentOrder> = withContext(Dispatchers.IO) {
        val provider = getProvider(providerId)
        val responseData = provider.parseResponse(rawResponse)

        Log.d(TAG, "Verifying order $orderId with response status=${responseData.status}, code=${responseData.responseCode}")

        if (!responseData.isAuthoritativeSuccess) {
            val failStatus = when (responseData.status) {
                "CANCELLED" -> PaymentOrderStatus.CANCELLED
                "SUBMITTED" -> PaymentOrderStatus.PENDING_VERIFICATION
                else -> PaymentOrderStatus.FAILED
            }
            if (failStatus == PaymentOrderStatus.FAILED || failStatus == PaymentOrderStatus.CANCELLED) {
                OnDevicePaymentTracker.recordFailed(orderId = orderId)
            }
            try {
                firestore.collection("payment_orders").document(orderId)
                    .update(
                        mapOf(
                            "status" to failStatus.name,
                            "providerResponse" to rawResponse,
                            "providerTxnId" to responseData.txnId
                        )
                    ).await()
            } catch (_: Exception) {}
            return@withContext Result.failure(IllegalStateException("Payment status: ${responseData.status}"))
        }

        // Client must NEVER fulfill wallet balances, coins, blue tick, or entitlements directly from an unverified UPI string.
        // Instead, submit the returned approvalRef/txnId into the server/Admin verification queue so the server verifies and fulfills once.
        try {
            val orderSnap = firestore.collection("payment_orders").document(orderId).get().await()
            if (!orderSnap.exists()) {
                return@withContext Result.failure(IllegalStateException("Payment Order $orderId not found"))
            }
            val currentStatus = orderSnap.getString("status") ?: PaymentOrderStatus.PENDING.name
            val existingObj = try { orderSnap.toObject(PaymentOrder::class.java) } catch (_: Exception) { null }
                ?: PaymentOrder(orderId = orderId, status = currentStatus)
            if (currentStatus == PaymentOrderStatus.VERIFIED.name) {
                return@withContext Result.success(existingObj.copy(status = PaymentOrderStatus.VERIFIED.name))
            }

            val refCode = responseData.approvalRefNo.ifBlank { responseData.txnId }
            return@withContext if (refCode.length == 12 && refCode.all { it.isDigit() }) {
                submitUtrForVerification(
                    order = existingObj,
                    utrNumber = refCode,
                    upiIdUsed = existingObj.upiIdUsed.ifBlank { UpiPaymentManager.getAdminUpiId() },
                    customNote = "Returned from UPI app (${provider.providerId})"
                )
            } else {
                Result.failure(
                    IllegalStateException("Payment submitted — upload screenshot or enter 12-digit UTR for server/Admin verification.")
                )
            }
        } catch (e: Exception) {
            OnDevicePaymentTracker.recordFailed(orderId = orderId)
            Log.e(TAG, "Order check failed for $orderId", e)
            Result.failure(e)
        }
    }

    /**
     * 4. Admin Panel 1-Click Payment & UTR Approval
     * Approves any pending payment order or manual deposit request, activates the exact entitlement,
     * and dispatches an instant in-app notification to the user.
     */
    suspend fun adminApprovePaymentOrder(
        orderId: String,
        depositId: String,
        userId: String,
        amountRupees: Double,
        productType: String = PaymentProductType.WALLET_DEPOSIT.name,
        utrNumber: String = "",
        creatorId: String = "",
        contentId: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        com.example.repository.ServerWalletClient.adminApproveDepositOrder(
            orderId = orderId.ifBlank { depositId },
            depositId = depositId,
            userId = userId,
            amountRupees = amountRupees,
            productType = productType,
            utrNumber = utrNumber,
            creatorId = creatorId,
            contentId = contentId
        ).map { }
    }

    /**
     * 5. Admin Panel Payment / UTR Rejection (Server-verified & atomic)
     */
    suspend fun adminRejectPaymentOrder(
        orderId: String,
        depositId: String,
        userId: String,
        utrNumber: String,
        reason: String = "UTR could not be verified in bank statement"
    ): Result<Unit> = withContext(Dispatchers.IO) {
        com.example.repository.ServerWalletClient.adminRejectDepositOrder(
            orderId = orderId.ifBlank { depositId },
            depositId = depositId,
            utrNumber = utrNumber,
            reason = reason
        ).map { }
    }

    private suspend fun sendFulfillmentNotifications(order: PaymentOrder) {
        try {
            val amountStr = "₹${order.amountRupees.toInt()}"
            val (title, body) = when (order.productType) {
                PaymentProductType.WALLET_DEPOSIT.name -> {
                    val coins = (order.amountRupees * 10).toInt()
                    "Wallet Credited ($amountStr)" to "Your UPI payment of $amountStr is verified! $amountStr cash balance and $coins coins have been added to your Wallet."
                }
                PaymentProductType.CREATOR_SUBSCRIPTION.name -> {
                    "Creator Subscription Active!" to "Your $amountStr VIP Creator Membership is now active for 30 days."
                }
                PaymentProductType.INDIVIDUAL_POST_UNLOCK.name -> {
                    "Payment done - waiting for creator approval" to "Your $amountStr payment is verified. Waiting for the creator to approve within 48 hours (auto-refunded if declined or expired)."
                }
                PaymentProductType.BLUE_TICK_VERIFICATION.name -> {
                    "Blue Tick Activated! ✓" to "Your $amountStr verification payment is approved. Your official Social India Blue Tick is now live!"
                }
                PaymentProductType.VIP_PRO_PASS.name -> {
                    "VIP Pro Pass Activated!" to "Your $amountStr VIP Pro Pass and Blue Tick badge are now active!"
                }
                PaymentProductType.CREATOR_TIP.name -> {
                    "Super Tip Sent ($amountStr)!" to "Your $amountStr Super Tip was verified and credited to the creator."
                }
                PaymentProductType.AD_BOOST_PROMOTION.name -> {
                    "Ad Boost Campaign Live!" to "Your $amountStr Ad Promotion payment is verified and your campaign is now ACTIVE."
                }
                PaymentProductType.STORE_PURCHASE.name -> {
                    "Store Order Confirmed ($amountStr)!" to "Your $amountStr UPI payment is verified and your order is confirmed."
                }
                else -> {
                    "Payment Verified ($amountStr)" to "Your UPI payment of $amountStr has been verified and activated."
                }
            }

            if (order.userId.isNotBlank()) {
                sendUserNotification(
                    targetUserId = order.userId,
                    title = title,
                    message = body,
                    type = if (order.productType == PaymentProductType.INDIVIDUAL_POST_UNLOCK.name) "exclusive_pending" else "payment_verified"
                )
            }

            // Also notify creator if they earned from a tip, subscription, or post unlock
            if (order.creatorId.isNotBlank() && order.creatorId != order.userId) {
                val netCreator = String.format("%.2f", order.amountRupees * 0.90)
                if (order.productType == PaymentProductType.INDIVIDUAL_POST_UNLOCK.name) {
                    sendUserNotification(
                        targetUserId = order.creatorId,
                        title = "New Exclusive Unlock Request",
                        message = "${order.userName.ifBlank { "A supporter" }} paid $amountStr to unlock your exclusive content. Approve or reject within 48 hours.",
                        type = "exclusive_request"
                    )
                } else {
                    sendUserNotification(
                        targetUserId = order.creatorId,
                        title = "New Creator Earning: ₹$netCreator 🎉",
                        message = "${order.userName.ifBlank { "A supporter" }} paid $amountStr (${order.productType.replace("_", " ")}). ₹$netCreator (90%) has been added to your Creator Wallet!",
                        type = "creator_earning"
                    )
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Non-fatal error sending fulfillment notification", e)
        }
    }

    suspend fun sendUserNotification(
        targetUserId: String,
        title: String,
        message: String,
        type: String = "system"
    ) {
        if (targetUserId.isBlank()) return
        try {
            val notifId = "notif_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(5)}"
            val payload = mapOf(
                "id" to notifId,
                "userId" to targetUserId,
                "receiverId" to targetUserId,
                "senderId" to "admin_system",
                "username" to "Social India Payments",
                "senderName" to "Social India Payments",
                "title" to title,
                "text" to message,
                "message" to message,
                "type" to type,
                "timestamp" to System.currentTimeMillis(),
                "createdAt" to Timestamp.now(),
                "isRead" to false,
                "read" to false
            )
            firestore.collection("users").document(targetUserId)
                .collection("notifications").document(notifId)
                .set(payload)
                .await()

            firestore.collection("notifications").document(notifId)
                .set(payload)
                .await()
        } catch (e: Exception) {
            Log.w(TAG, "Failed to write user notification", e)
        }
    }
}
