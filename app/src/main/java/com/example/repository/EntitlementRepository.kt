package com.example.repository

import android.util.Log
import com.example.model.ContentEntitlement
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.tasks.await
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

data class ExclusiveRealtimeStatusEvent(
    val eventId: String,
    val contentId: String,
    val creatorId: String,
    val title: String,
    val amountInr: Double,
    val status: String, // "APPROVED" or "REJECTED"
    val reason: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * EntitlementRepository: Authoritative Real-Time Access Control & Purchase Status Engine
 *
 * Manages:
 * - Real-time `onSnapshot` lookup for active unlocked individual paid posts (`content_entitlements`)
 * - Real-time `onSnapshot` lookup for active creator subscriptions (`CREATOR_MEMBERSHIP`)
 * - Real-time `onSnapshot` lookup for buyer's exclusive purchase approval states (`exclusive_purchases`
 *   AND in-house `payments` collection: `pending_approval`, `MANUAL_REVIEW`, `approved`, `rejected`)
 * - Emits live transition events when a pending payment is APPROVED or REJECTED by Admin so the user
 *   immediately receives a High-Quality Video Unlock Pop-Up & notification.
 */
object EntitlementRepository {
    private const val TAG = "EntitlementRepo"
    private val firestore get() = FirebaseFirestore.getInstance()

    // Key format: "${userId}_${contentId}" or "${userId}_${creatorId}_SUB"
    private val activeEntitlements = ConcurrentHashMap.newKeySet<String>()
    private val purchaseRecordsByContent = ConcurrentHashMap<String, ExclusivePurchaseRecord>()
    private val previousStatusByContent = ConcurrentHashMap<String, String>()

    private val _unlockedKeysFlow = MutableStateFlow<Set<String>>(emptySet())
    val unlockedKeysFlow: StateFlow<Set<String>> = _unlockedKeysFlow.asStateFlow()

    private val _purchaseStatusMapFlow = MutableStateFlow<Map<String, ExclusivePurchaseRecord>>(emptyMap())
    val purchaseStatusMapFlow: StateFlow<Map<String, ExclusivePurchaseRecord>> = _purchaseStatusMapFlow.asStateFlow()

    private val _realtimeStatusEventFlow = MutableStateFlow<ExclusiveRealtimeStatusEvent?>(null)
    val realtimeStatusEventFlow: StateFlow<ExclusiveRealtimeStatusEvent?> = _realtimeStatusEventFlow.asStateFlow()

    private val _isLoaded = MutableStateFlow(false)
    val isLoaded: StateFlow<Boolean> = _isLoaded.asStateFlow()

    private var activeListenerRegistration: ListenerRegistration? = null
    private var purchasesListenerRegistration: ListenerRegistration? = null
    private var inHousePaymentsListenerRegistration: ListenerRegistration? = null

    fun consumeRealtimeStatusEvent(eventId: String) {
        if (_realtimeStatusEventFlow.value?.eventId == eventId) {
            _realtimeStatusEventFlow.value = null
        }
    }

    fun emitManualUnlockPopupEvent(
        contentId: String,
        creatorId: String,
        title: String,
        amountInr: Double
    ) {
        if (contentId.isBlank()) return
        _realtimeStatusEventFlow.value = ExclusiveRealtimeStatusEvent(
            eventId = "UNLOCK_${contentId}_${System.currentTimeMillis()}",
            contentId = contentId,
            creatorId = creatorId,
            title = title,
            amountInr = amountInr,
            status = "APPROVED",
            reason = "High Quality 1080p/4K Media Unlocked!"
        )
    }

    fun markUnlockedLocally(userId: String, contentId: String) {
        if (userId.isBlank() || contentId.isBlank()) return
        val key = "${userId}_${contentId}"
        activeEntitlements.add(key)
        _unlockedKeysFlow.value = activeEntitlements.toSet()
    }

    fun markRevokedLocally(userId: String, contentId: String) {
        if (userId.isBlank() || contentId.isBlank()) return
        val key = "${userId}_${contentId}"
        activeEntitlements.remove(key)
        _unlockedKeysFlow.value = activeEntitlements.toSet()
    }

    fun markPurchasePendingLocally(record: ExclusivePurchaseRecord) {
        if (record.contentId.isBlank()) return
        previousStatusByContent[record.contentId] = "pending_approval"
        purchaseRecordsByContent[record.contentId] = record
        _purchaseStatusMapFlow.value = purchaseRecordsByContent.toMap()
    }

    fun getPurchaseRecordFast(contentId: String): ExclusivePurchaseRecord? {
        if (contentId.isBlank()) return null
        return purchaseRecordsByContent[contentId]
    }

    /**
     * Start listening to active entitlements, `exclusive_purchases`, AND in-house `payments` for logged-in user.
     */
    fun startListeningForUser(userId: String) {
        activeListenerRegistration?.remove()
        activeListenerRegistration = null
        purchasesListenerRegistration?.remove()
        purchasesListenerRegistration = null
        inHousePaymentsListenerRegistration?.remove()
        inHousePaymentsListenerRegistration = null

        if (userId.isBlank()) {
            activeEntitlements.clear()
            purchaseRecordsByContent.clear()
            previousStatusByContent.clear()
            _unlockedKeysFlow.value = emptySet()
            _purchaseStatusMapFlow.value = emptyMap()
            _isLoaded.value = true
            return
        }

        activeListenerRegistration = firestore.collection("content_entitlements")
            .whereEqualTo("userId", userId)
            .whereEqualTo("active", true)
            .limit(120)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Error listening to entitlements: ${error.message}")
                    return@addSnapshotListener
                }

                if (snapshot != null) {
                    val now = System.currentTimeMillis()
                    val newKeys = mutableSetOf<String>()

                    for (doc in snapshot.documents) {
                        val entitlement = doc.toObject(ContentEntitlement::class.java)
                        if (entitlement != null) {
                            val isNotExpired = entitlement.validUntil == -1L || entitlement.validUntil > now
                            if (isNotExpired) {
                                newKeys.add(doc.id)
                                if (entitlement.contentId.isNotBlank()) {
                                    newKeys.add("${userId}_${entitlement.contentId}")
                                }
                                if (entitlement.creatorId.isNotBlank() && entitlement.entitlementType == "CREATOR_MEMBERSHIP") {
                                    newKeys.add("${userId}_${entitlement.creatorId}_SUB")
                                }
                            }
                        }
                    }

                    // Keep any content already unlocked via exclusive_purchases or payments
                    purchaseRecordsByContent.values.forEach { rec ->
                        if (rec.contentId.isNotBlank() && isExclusiveStatusUnlocked(rec.status)) {
                            newKeys.add("${userId}_${rec.contentId}")
                        }
                    }

                    activeEntitlements.clear()
                    activeEntitlements.addAll(newKeys)
                    _unlockedKeysFlow.value = newKeys.toSet()
                    _isLoaded.value = true
                }
            }

        // Listen to all exclusive purchases made by this user for instant status badges & live reveal on approval
        purchasesListenerRegistration = firestore.collection("exclusive_purchases")
            .whereEqualTo("buyerId", userId)
            .limit(120)
            .addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w(TAG, "Error listening to exclusive_purchases: ${error.message}")
                    return@addSnapshotListener
                }
                if (snapshot != null) {
                    var keysChanged = false

                    for (doc in snapshot.documents) {
                        try {
                            val rec = doc.toObject(ExclusivePurchaseRecord::class.java)?.copy(id = doc.id)
                            if (rec != null && rec.contentId.isNotBlank()) {
                                val prevStatus = previousStatusByContent[rec.contentId]
                                val normalizedNew = rec.status.lowercase(Locale.US)
                                previousStatusByContent[rec.contentId] = normalizedNew
                                purchaseRecordsByContent[rec.contentId] = rec

                                val unlockedKey = "${userId}_${rec.contentId}"
                                if (isExclusiveStatusUnlocked(rec.status)) {
                                    if (activeEntitlements.add(unlockedKey)) {
                                        keysChanged = true
                                    }
                                    if (prevStatus != null && isExclusiveStatusPending(prevStatus)) {
                                        _realtimeStatusEventFlow.value = ExclusiveRealtimeStatusEvent(
                                            eventId = "APPROVED_${rec.contentId}_${System.currentTimeMillis()}",
                                            contentId = rec.contentId,
                                            creatorId = rec.creatorId,
                                            title = rec.title.ifBlank { "Exclusive Video" },
                                            amountInr = rec.amount,
                                            status = "APPROVED",
                                            reason = "Admin approved your payment! High Quality video is now unlocked."
                                        )
                                    }
                                } else {
                                    if (activeEntitlements.remove(unlockedKey)) {
                                        keysChanged = true
                                    }
                                    if (prevStatus != null && isExclusiveStatusPending(prevStatus) &&
                                        (normalizedNew == "rejected" || normalizedNew == "refunded")
                                    ) {
                                        _realtimeStatusEventFlow.value = ExclusiveRealtimeStatusEvent(
                                            eventId = "REJECTED_${rec.contentId}_${System.currentTimeMillis()}",
                                            contentId = rec.contentId,
                                            creatorId = rec.creatorId,
                                            title = rec.title.ifBlank { "Exclusive Video" },
                                            amountInr = rec.amount,
                                            status = "REJECTED",
                                            reason = rec.refundReason.ifBlank { "Payment rejected during review. Tap to pay or unlock with SocialIndia Coins." }
                                        )
                                    }
                                }
                            }
                        } catch (_: Exception) {}
                    }

                    _purchaseStatusMapFlow.value = purchaseRecordsByContent.toMap()
                    if (keysChanged) {
                        _unlockedKeysFlow.value = activeEntitlements.toSet()
                    }
                }
            }

        // Also listen to in-house `payments` collection for this user so MANUAL_REVIEW / VERIFYING / APPROVED / REJECTED
        // immediately reflect on locked videos and trigger High-Quality Video Unlock Pop-Ups
        inHousePaymentsListenerRegistration = firestore.collection("payments")
            .whereEqualTo("userId", userId)
            .limit(120)
            .addSnapshotListener { snapshot, error ->
                if (error != null || snapshot == null) return@addSnapshotListener
                var keysChanged = false

                val sortedDocs = snapshot.documents
                    .mapNotNull { doc ->
                        try {
                            InHousePaymentVerificationRepository.mapDocumentToPaymentRecord(doc)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    .filter { it.contentId.isNotBlank() }
                    .sortedBy { it.createdAtMs }

                for (pay in sortedDocs) {
                    val cid = pay.contentId
                    val rawDecision = pay.decision.ifBlank { pay.status }.uppercase(Locale.US)
                    val mappedStatus = when (rawDecision) {
                        "APPROVED" -> "approved"
                        "REJECTED" -> "rejected"
                        "VERIFYING", "MANUAL_REVIEW" -> "pending_approval"
                        else -> ""
                    }
                    if (mappedStatus.isBlank()) continue

                    val prevStatus = previousStatusByContent[cid]
                    val existingRec = purchaseRecordsByContent[cid]
                    // Never downgrade an already-approved content item
                    if (existingRec != null && isExclusiveStatusUnlocked(existingRec.status) && mappedStatus != "approved") {
                        continue
                    }

                    previousStatusByContent[cid] = mappedStatus
                    val syntheticRecord = (existingRec ?: ExclusivePurchaseRecord(
                        id = "${userId}_${cid}",
                        buyerId = userId,
                        buyerUsername = pay.userName,
                        contentId = cid,
                        creatorId = pay.creatorId,
                        amount = pay.expectedAmount
                    )).copy(
                        status = mappedStatus,
                        adminPayoutStatus = when (rawDecision) {
                            "APPROVED" -> "approved"
                            "REJECTED" -> "rejected"
                            else -> "pending"
                        },
                        paymentMethod = "IN_HOUSE_UPI_AI",
                        transactionRef = pay.extractedUtr.ifBlank { pay.clientSubmittedUtr.ifBlank { pay.id } },
                        refundReason = if (rawDecision == "REJECTED") pay.decisionReason else "",
                        timestamp = maxOf(pay.uploadedAtMs, pay.createdAtMs)
                    )
                    purchaseRecordsByContent[cid] = syntheticRecord

                    val unlockedKey = "${userId}_${cid}"
                    if (mappedStatus == "approved") {
                        if (activeEntitlements.add(unlockedKey)) {
                            keysChanged = true
                        }
                        if (prevStatus != null && prevStatus != "approved") {
                            _realtimeStatusEventFlow.value = ExclusiveRealtimeStatusEvent(
                                eventId = "PAY_APPROVED_${pay.id}",
                                contentId = cid,
                                creatorId = pay.creatorId,
                                title = "High Quality Video Unlocked",
                                amountInr = pay.expectedAmount,
                                status = "APPROVED",
                                reason = pay.decisionReason.ifBlank { "Admin approved your payment! Enjoy full High Quality playback." }
                            )
                        }
                    } else if (mappedStatus == "rejected") {
                        if (activeEntitlements.remove(unlockedKey)) {
                            keysChanged = true
                        }
                        if (prevStatus != null && prevStatus != "rejected") {
                            _realtimeStatusEventFlow.value = ExclusiveRealtimeStatusEvent(
                                eventId = "PAY_REJECTED_${pay.id}",
                                contentId = cid,
                                creatorId = pay.creatorId,
                                title = "Payment Rejected",
                                amountInr = pay.expectedAmount,
                                status = "REJECTED",
                                reason = pay.decisionReason.ifBlank { "Payment rejected. Tap to retry or unlock instantly with SocialIndia Coins!" }
                            )
                        }
                    }
                }

                _purchaseStatusMapFlow.value = purchaseRecordsByContent.toMap()
                if (keysChanged) {
                    _unlockedKeysFlow.value = activeEntitlements.toSet()
                }
            }
    }

    fun stopListening() {
        activeListenerRegistration?.remove()
        activeListenerRegistration = null
        purchasesListenerRegistration?.remove()
        purchasesListenerRegistration = null
        inHousePaymentsListenerRegistration?.remove()
        inHousePaymentsListenerRegistration = null
    }

    /**
     * Fast synchronous access check for Compose & Feed items.
     */
    fun hasAccessFast(
        userId: String,
        creatorId: String,
        contentId: String,
        isExclusive: Boolean,
        isPaidPost: Boolean
    ): Boolean {
        if (userId.isNotBlank() && userId == creatorId) return true
        if (!isExclusive && !isPaidPost) return true
        if (userId.isBlank()) return false

        if (contentId.isNotBlank()) {
            if (activeEntitlements.contains("${userId}_${contentId}")) {
                return true
            }
            val purchase = purchaseRecordsByContent[contentId]
            if (purchase != null && isExclusiveStatusUnlocked(purchase.status)) {
                return true
            }
        }

        if (creatorId.isNotBlank() && activeEntitlements.contains("${userId}_${creatorId}_SUB")) {
            return true
        }

        return false
    }

    /**
     * Authoritative asynchronous check directly querying Firestore.
     */
    suspend fun verifyAccessAuthoritative(
        userId: String,
        creatorId: String,
        contentId: String,
        isExclusive: Boolean,
        isPaidPost: Boolean
    ): Boolean {
        if (userId.isNotBlank() && userId == creatorId) return true
        if (!isExclusive && !isPaidPost) return true
        if (userId.isBlank()) return false

        try {
            val now = System.currentTimeMillis()

            if (contentId.isNotBlank()) {
                val postEntitlement = firestore.collection("content_entitlements")
                    .document("${userId}_${contentId}")
                    .get()
                    .await()
                if (postEntitlement.exists() && postEntitlement.getBoolean("active") == true) {
                    val validUntil = postEntitlement.getLong("validUntil") ?: -1L
                    if (validUntil == -1L || validUntil > now) return true
                }

                val purchaseDoc = firestore.collection("exclusive_purchases")
                    .document("${userId}_${contentId}")
                    .get()
                    .await()
                if (purchaseDoc.exists() && isExclusiveStatusUnlocked(purchaseDoc.getString("status"))) {
                    return true
                }
            }

            if (creatorId.isNotBlank()) {
                val subEntitlement = firestore.collection("content_entitlements")
                    .document("${userId}_${creatorId}_SUB")
                    .get()
                    .await()
                if (subEntitlement.exists() && subEntitlement.getBoolean("active") == true) {
                    val validUntil = subEntitlement.getLong("validUntil") ?: 0L
                    if (validUntil > now) return true
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in verifyAccessAuthoritative", e)
        }

        return false
    }
}
