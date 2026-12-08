package com.example.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Base64
import android.util.Log
import androidx.annotation.Keep
import com.example.BuildConfig
import com.example.model.RepositoryManager
import com.example.utils.UpiPaymentManager
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.SetOptions
import com.google.firebase.storage.FirebaseStorage
import com.google.firebase.storage.StorageMetadata
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.util.Date
import java.util.UUID
import java.util.concurrent.TimeUnit

enum class FirestoreOpType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

fun handleFirestoreError(
    exception: Throwable,
    operationType: FirestoreOpType,
    path: String?
): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = FirebaseAuth.getInstance()
    val currentUser = auth.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    return jsonString
}

@Keep
@IgnoreExtraProperties
data class PaymentAiExtraction(
    val amount: Double? = null,
    val payeeUpi: String = "",
    val payeeName: String = "",
    val utr: String = "",
    val txnDatetime: String = "",
    val statusText: String = "",
    val confidence: Double = 0.0,
    val modelUsed: String = "",
    val usedOcrFallback: Boolean = false,
    val rawText: String = "",
    val parseError: String = ""
)

@Keep
@IgnoreExtraProperties
data class PaymentRuleChecks(
    val deadlinePassed: Boolean = false,
    val utrValid: Boolean = false,
    val utrUnique: Boolean = false,
    val amountMatched: Boolean = false,
    val payeeUpiMatched: Boolean = false,
    val txnDatetimeInWindow: Boolean = false,
    val statusSuccess: Boolean = false,
    val confidencePassed: Boolean = false
)

@Keep
@IgnoreExtraProperties
data class InHousePaymentRecord(
    val id: String = "",
    val userId: String = "",
    val userName: String = "",
    val orderId: String = "",
    val productType: String = "",
    val contentId: String = "",
    val creatorId: String = "",
    val expectedAmount: Double = 0.0,
    val expectedPayeeUpi: String = "",
    val expectedPayeeName: String = "",
    val screenshotStoragePath: String = "",
    val screenshotUrl: String = "",
    val ocrFallbackText: String = "",
    val clientSubmittedUtr: String = "",
    val status: String = "PENDING_UPLOAD", // PENDING_UPLOAD, VERIFYING, APPROVED, REJECTED, MANUAL_REVIEW
    val decision: String = "", // APPROVED, REJECTED, MANUAL_REVIEW
    val decisionReason: String = "",
    val confidence: Double = 0.0,
    val extractedAmount: Double = 0.0,
    val extractedPayeeUpi: String = "",
    val extractedPayeeName: String = "",
    val extractedUtr: String = "",
    val extractedTxnDatetime: String = "",
    val extractedStatusText: String = "",
    val aiResponse: PaymentAiExtraction = PaymentAiExtraction(),
    val ruleChecks: PaymentRuleChecks = PaymentRuleChecks(),
    val createdAtMs: Long = 0L,
    val paymentDeadlineMs: Long = 0L,
    val uploadedAtMs: Long = 0L,
    val verifiedAtMs: Long = 0L,
    val reviewedBy: String = "",
    val reviewedAtMs: Long = 0L,
    val reviewNote: String = ""
)

@Keep
@IgnoreExtraProperties
data class AdminAuditLogRecord(
    val id: String = "",
    val paymentId: String = "",
    val orderId: String = "",
    val userId: String = "",
    val utr: String = "",
    val amount: Double = 0.0,
    val previousStatus: String = "",
    val newStatus: String = "",
    val action: String = "",
    val reason: String = "",
    val aiConfidence: Double = 0.0,
    val adminId: String = "",
    val adminEmail: String = "",
    val createdAtMs: Long = 0L
)

/**
 * InHousePaymentVerificationRepository:
 * Connects the Android client and Admin Panel to the 2nd Gen (asia-south1) Firebase Cloud Functions
 * `verifyPayment` (Storage trigger), `triggerVerifyPayment`, and `adminResolveManualPayment`.
 * Zero external payment gateways are used.
 */
object InHousePaymentVerificationRepository {
    private const val TAG = "InHousePaymentRepo"
    const val DEFAULT_DEADLINE_DURATION_MS = 15L * 60L * 1000L // 15-minute payment deadline window

    private val db get() = RepositoryManager.firestore
    private val storage get() = FirebaseStorage.getInstance()

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(20, TimeUnit.SECONDS)
            .build()
    }

    private fun resolveAsiaSouth1FunctionsBaseUrl(): String {
        val raw = try {
            BuildConfig.CLOUD_FUNCTIONS_BASE_URL.trim().trimEnd('/')
        } catch (_: Exception) {
            ""
        }
        val projectId = try {
            com.google.firebase.FirebaseApp.getInstance().options.projectId
        } catch (_: Exception) {
            null
        } ?: "socialindia-2cdf0"

        return if (raw.isNotBlank() && raw.contains("asia-south1")) {
            raw
        } else {
            "https://asia-south1-$projectId.cloudfunctions.net"
        }
    }

    private fun readTimestampMs(doc: DocumentSnapshot, field: String): Long {
        val raw = doc.get(field) ?: return 0L
        return when (raw) {
            is Timestamp -> raw.toDate().time
            is Number -> raw.toLong()
            is Date -> raw.time
            else -> 0L
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun mapDocumentToPaymentRecord(doc: DocumentSnapshot): InHousePaymentRecord {
        val data = doc.data ?: emptyMap<String, Any?>()
        val aiMap = data["aiResponse"] as? Map<String, Any?> ?: emptyMap()
        val rulesMap = data["ruleChecks"] as? Map<String, Any?> ?: emptyMap()

        val aiExtraction = PaymentAiExtraction(
            amount = (aiMap["amount"] as? Number)?.toDouble(),
            payeeUpi = (aiMap["payee_upi"] as? String) ?: (data["extractedPayeeUpi"] as? String).orEmpty(),
            payeeName = (aiMap["payee_name"] as? String) ?: (data["extractedPayeeName"] as? String).orEmpty(),
            utr = (aiMap["utr"] as? String) ?: (data["extractedUtr"] as? String).orEmpty(),
            txnDatetime = (aiMap["txn_datetime"] as? String) ?: (data["extractedTxnDatetime"] as? String).orEmpty(),
            statusText = (aiMap["status_text"] as? String) ?: (data["extractedStatusText"] as? String).orEmpty(),
            confidence = (aiMap["confidence"] as? Number)?.toDouble()
                ?: (data["confidence"] as? Number)?.toDouble()
                ?: 0.0,
            modelUsed = (aiMap["modelUsed"] as? String).orEmpty(),
            usedOcrFallback = (aiMap["usedOcrFallback"] as? Boolean) ?: false,
            rawText = (aiMap["rawText"] as? String).orEmpty(),
            parseError = (aiMap["parseError"] as? String).orEmpty()
        )

        val ruleChecks = PaymentRuleChecks(
            deadlinePassed = (rulesMap["deadlinePassed"] as? Boolean) ?: false,
            utrValid = (rulesMap["utrValid"] as? Boolean) ?: false,
            utrUnique = (rulesMap["utrUnique"] as? Boolean) ?: false,
            amountMatched = (rulesMap["amountMatched"] as? Boolean) ?: false,
            payeeUpiMatched = (rulesMap["payeeUpiMatched"] as? Boolean) ?: false,
            txnDatetimeInWindow = (rulesMap["txnDatetimeInWindow"] as? Boolean) ?: false,
            statusSuccess = (rulesMap["statusSuccess"] as? Boolean) ?: false,
            confidencePassed = (rulesMap["confidencePassed"] as? Boolean) ?: false
        )

        return InHousePaymentRecord(
            id = doc.id,
            userId = (data["userId"] as? String).orEmpty(),
            userName = (data["userName"] as? String).orEmpty(),
            orderId = (data["orderId"] as? String).orEmpty().ifBlank { doc.id },
            productType = (data["productType"] as? String).orEmpty(),
            contentId = (data["contentId"] as? String).orEmpty(),
            creatorId = (data["creatorId"] as? String).orEmpty(),
            expectedAmount = (data["expectedAmount"] as? Number)?.toDouble() ?: 0.0,
            expectedPayeeUpi = (data["expectedPayeeUpi"] as? String).orEmpty(),
            expectedPayeeName = (data["expectedPayeeName"] as? String).orEmpty(),
            screenshotStoragePath = (data["screenshotStoragePath"] as? String).orEmpty(),
            screenshotUrl = (data["screenshotUrl"] as? String).orEmpty(),
            ocrFallbackText = (data["ocrFallbackText"] as? String).orEmpty(),
            clientSubmittedUtr = (data["clientSubmittedUtr"] as? String).orEmpty(),
            status = (data["status"] as? String).orEmpty().ifBlank { "PENDING_UPLOAD" },
            decision = (data["decision"] as? String).orEmpty(),
            decisionReason = (data["decisionReason"] as? String).orEmpty(),
            confidence = (data["confidence"] as? Number)?.toDouble() ?: aiExtraction.confidence,
            extractedAmount = (data["extractedAmount"] as? Number)?.toDouble() ?: (aiExtraction.amount ?: 0.0),
            extractedPayeeUpi = (data["extractedPayeeUpi"] as? String).orEmpty().ifBlank { aiExtraction.payeeUpi },
            extractedPayeeName = (data["extractedPayeeName"] as? String).orEmpty().ifBlank { aiExtraction.payeeName },
            extractedUtr = (data["extractedUtr"] as? String).orEmpty().ifBlank { aiExtraction.utr },
            extractedTxnDatetime = (data["extractedTxnDatetime"] as? String).orEmpty().ifBlank { aiExtraction.txnDatetime },
            extractedStatusText = (data["extractedStatusText"] as? String).orEmpty().ifBlank { aiExtraction.statusText },
            aiResponse = aiExtraction,
            ruleChecks = ruleChecks,
            createdAtMs = readTimestampMs(doc, "createdAt"),
            paymentDeadlineMs = readTimestampMs(doc, "paymentDeadline"),
            uploadedAtMs = readTimestampMs(doc, "uploadedAt"),
            verifiedAtMs = readTimestampMs(doc, "verifiedAt"),
            reviewedBy = (data["reviewedBy"] as? String).orEmpty(),
            reviewedAtMs = readTimestampMs(doc, "reviewedAt"),
            reviewNote = (data["reviewNote"] as? String).orEmpty()
        )
    }

    /**
     * 1. Creates a new in-house payment verification session in `payments/{paymentId}`
     * with a 15-minute `paymentDeadline` and `status = "PENDING_UPLOAD"`.
     * Matches `isValidPaymentVerificationCreate` in `firestore.rules` 1:1.
     */
    suspend fun createPaymentVerificationSession(
        orderId: String,
        productType: String,
        expectedAmount: Double,
        expectedPayeeUpi: String = UpiPaymentManager.getAdminUpiId(),
        expectedPayeeName: String = UpiPaymentManager.getPayeeName(),
        contentId: String = "",
        creatorId: String = "",
        deadlineDurationMs: Long = DEFAULT_DEADLINE_DURATION_MS
    ): Result<InHousePaymentRecord> = withContext(Dispatchers.IO) {
        val currentUser = FirebaseAuth.getInstance().currentUser
        val userId = currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: RepositoryManager.getCurrentUserId().takeIf { it.isNotBlank() && it != "anonymous_user" }
            ?: return@withContext Result.failure(IllegalStateException("Please sign in to initiate payment"))

        val safeOrderId = orderId.trim().ifBlank {
            "ORD_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6).uppercase()}"
        }
        val paymentId = "PAY_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6).uppercase()}"
        val userName = RepositoryManager.currentUsername.ifBlank { currentUser?.displayName.orEmpty() }
        val nowMs = System.currentTimeMillis()
        val deadlineDate = Date(nowMs + deadlineDurationMs)
        val deadlineTimestamp = Timestamp(deadlineDate)
        val safeUpi = expectedPayeeUpi.trim().ifBlank { UpiPaymentManager.getPrimaryUpiId() }

        val createPayload = mutableMapOf<String, Any>(
            "userId" to userId,
            "orderId" to safeOrderId,
            "productType" to productType.trim().ifBlank { "UPI_PAYMENT" },
            "expectedAmount" to expectedAmount,
            "expectedPayeeUpi" to safeUpi,
            "status" to "PENDING_UPLOAD",
            "createdAt" to FieldValue.serverTimestamp(),
            "paymentDeadline" to deadlineTimestamp
        )
        if (userName.isNotBlank()) createPayload["userName"] = userName.take(120)
        if (contentId.isNotBlank()) createPayload["contentId"] = contentId.take(128)
        if (creatorId.isNotBlank()) createPayload["creatorId"] = creatorId.take(128)
        if (expectedPayeeName.isNotBlank()) createPayload["expectedPayeeName"] = expectedPayeeName.take(120)

        val path = "payments/$paymentId"
        try {
            db.collection("payments").document(paymentId).set(createPayload).await()
            val record = InHousePaymentRecord(
                id = paymentId,
                userId = userId,
                userName = userName,
                orderId = safeOrderId,
                productType = productType,
                contentId = contentId,
                creatorId = creatorId,
                expectedAmount = expectedAmount,
                expectedPayeeUpi = safeUpi,
                expectedPayeeName = expectedPayeeName,
                status = "PENDING_UPLOAD",
                createdAtMs = nowMs,
                paymentDeadlineMs = deadlineDate.time
            )
            Result.success(record)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOpType.CREATE, path)
            Result.failure(e)
        }
    }

    /**
     * 2. Uploads the user's UPI payment screenshot to Firebase Cloud Storage at:
     *    `payment_screenshots/{userId}/{paymentId}/receipt.jpg`
     * which triggers the 2nd Gen (asia-south1) `verifyPayment` Storage Cloud Function,
     * and updates `payments/{paymentId}` to `status = "VERIFYING"`.
     */
    suspend fun uploadScreenshotAndTriggerVerification(
        context: Context,
        paymentId: String,
        screenshotUri: Uri,
        clientSubmittedUtr: String = "",
        ocrFallbackText: String = ""
    ): Result<InHousePaymentRecord> = withContext(Dispatchers.IO) {
        val currentUser = FirebaseAuth.getInstance().currentUser
        val userId = currentUser?.uid?.takeIf { it.isNotBlank() }
            ?: RepositoryManager.getCurrentUserId().takeIf { it.isNotBlank() && it != "anonymous_user" }
            ?: return@withContext Result.failure(IllegalStateException("Authentication required"))

        val cleanPaymentId = paymentId.trim()
        if (cleanPaymentId.isBlank()) {
            return@withContext Result.failure(IllegalArgumentException("Invalid paymentId"))
        }

        try {
            // 1. Compress screenshot to clean JPEG bytes
            val jpegBytes = compressUriToJpegBytes(context, screenshotUri)
                ?: return@withContext Result.failure(IllegalArgumentException("Unable to read selected screenshot image"))

            val storagePath = "payment_screenshots/$userId/$cleanPaymentId/receipt_${System.currentTimeMillis()}.jpg"
            val storageRef = storage.reference.child(storagePath)
            val metadata = StorageMetadata.Builder()
                .setContentType("image/jpeg")
                .setCustomMetadata("paymentId", cleanPaymentId)
                .setCustomMetadata("userId", userId)
                .build()

            var downloadUrl = ""
            var uploadedToStorage = false
            try {
                storageRef.putBytes(jpegBytes, metadata).await()
                downloadUrl = try {
                    storageRef.downloadUrl.await().toString()
                } catch (_: Exception) {
                    ""
                }
                uploadedToStorage = true
            } catch (storageErr: Exception) {
                Log.w(TAG, "Firebase Storage upload fallback to MediaRepository: ${storageErr.message}")
                downloadUrl = RepositoryManager.mediaRepository.uploadMedia(screenshotUri).orEmpty()
            }

            // 2. Update payments/{paymentId} with status = "VERIFYING" and uploadedAt = serverTimestamp()
            // Matches `isValidPaymentVerificationClientUpdate` in `firestore.rules` 1:1
            val updateMap = mutableMapOf<String, Any>(
                "screenshotStoragePath" to storagePath.take(512),
                "uploadedAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
                "status" to "VERIFYING"
            )
            if (downloadUrl.isNotBlank()) {
                updateMap["screenshotUrl"] = downloadUrl.take(1024)
            }
            val cleanUtr = clientSubmittedUtr.filter { it.isDigit() }.take(12)
            if (cleanUtr.isNotBlank()) {
                updateMap["clientSubmittedUtr"] = cleanUtr
            }
            if (ocrFallbackText.isNotBlank()) {
                updateMap["ocrFallbackText"] = ocrFallbackText.take(4000)
            }

            db.collection("payments").document(cleanPaymentId).update(updateMap).await()

            // Immediately create/update pending history record in exclusive_purchases & wallet_transactions
            // so the user sees "Pending (Admin Review)" in History right away
            try {
                val pSnap = db.collection("payments").document(cleanPaymentId).get().await()
                if (pSnap.exists()) {
                    val rec = mapDocumentToPaymentRecord(pSnap)
                    if (rec.contentId.isNotBlank()) {
                        val purchaseId = "${userId}_${rec.contentId}"
                        val nowMs = System.currentTimeMillis()
                        val pendingPurchase = ExclusivePurchaseRecord(
                            id = purchaseId,
                            buyerId = userId,
                            buyerUsername = rec.userName,
                            contentId = rec.contentId,
                            contentType = rec.productType,
                            creatorId = rec.creatorId,
                            amount = rec.expectedAmount,
                            creatorNetAmount = (rec.expectedAmount * 0.85),
                            status = "pending_approval",
                            adminPayoutStatus = "pending",
                            paymentMethod = "IN_HOUSE_UPI_AI",
                            transactionRef = cleanUtr.ifBlank { cleanPaymentId },
                            timestamp = nowMs
                        )
                        db.collection("exclusive_purchases").document(purchaseId).set(
                            mapOf(
                                "id" to purchaseId,
                                "buyerId" to userId,
                                "buyerUsername" to rec.userName,
                                "contentId" to rec.contentId,
                                "contentType" to rec.productType,
                                "creatorId" to rec.creatorId,
                                "amount" to rec.expectedAmount,
                                "creatorNetAmount" to (rec.expectedAmount * 0.85),
                                "status" to "pending_approval",
                                "adminPayoutStatus" to "pending",
                                "paymentMethod" to "IN_HOUSE_UPI_AI",
                                "transactionRef" to cleanUtr.ifBlank { cleanPaymentId },
                                "timestamp" to nowMs
                            ),
                            SetOptions.merge()
                        ).await()
                        EntitlementRepository.markPurchasePendingLocally(pendingPurchase)
                    }
                }
            } catch (syncErr: Exception) {
                Log.d(TAG, "Pending history sync note: ${syncErr.message}")
            }

            // 3. If Storage upload used MediaRepository fallback or to ensure instant invocation in asia-south1,
            // also invoke triggerVerifyPayment callable in asia-south1
            if (!uploadedToStorage) {
                val base64Jpeg = Base64.encodeToString(jpegBytes, Base64.NO_WRAP)
                invokeTriggerVerifyPaymentCallable(
                    paymentId = cleanPaymentId,
                    storagePath = "",
                    base64Image = base64Jpeg
                )
            } else {
                invokeTriggerVerifyPaymentCallable(
                    paymentId = cleanPaymentId,
                    storagePath = storagePath,
                    base64Image = null
                )
            }

            val updatedSnap = db.collection("payments").document(cleanPaymentId).get().await()
            if (updatedSnap.exists()) {
                Result.success(mapDocumentToPaymentRecord(updatedSnap))
            } else {
                Result.failure(IllegalStateException("Payment record not found after update"))
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOpType.UPDATE, "payments/$cleanPaymentId")
            Result.failure(e)
        }
    }

    private suspend fun invokeTriggerVerifyPaymentCallable(
        paymentId: String,
        storagePath: String,
        base64Image: String?
    ) = withContext(Dispatchers.IO) {
        try {
            val idToken = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                ?: return@withContext
            val baseUrl = resolveAsiaSouth1FunctionsBaseUrl()
            val dataObj = JSONObject().apply {
                put("paymentId", paymentId)
                if (storagePath.isNotBlank()) put("screenshotStoragePath", storagePath)
                if (!base64Image.isNullOrBlank()) put("base64Image", base64Image)
            }
            val bodyJson = JSONObject().apply {
                put("data", dataObj)
            }
            val req = Request.Builder()
                .url("$baseUrl/triggerVerifyPayment")
                .addHeader("Authorization", "Bearer $idToken")
                .addHeader("Content-Type", "application/json")
                .post(bodyJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            httpClient.newCall(req).execute().use { resp ->
                Log.d(TAG, "triggerVerifyPayment response code: ${resp.code}")
            }
        } catch (e: Exception) {
            Log.d(TAG, "triggerVerifyPayment background call note: ${e.message}")
        }
    }

    /**
     * 3. Real-time listener on `payments/{paymentId}` so the buyer sees live status transitions:
     *    PENDING_UPLOAD -> VERIFYING -> APPROVED / REJECTED / MANUAL_REVIEW.
     */
    fun observePaymentVerification(paymentId: String): Flow<InHousePaymentRecord?> = callbackFlow {
        val cleanId = paymentId.trim()
        if (cleanId.isBlank()) {
            trySend(null)
            close()
            return@callbackFlow
        }
        val path = "payments/$cleanId"
        val registration = db.collection("payments").document(cleanId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, FirestoreOpType.GET, path)
                    return@addSnapshotListener
                }
                if (snap != null && snap.exists()) {
                    trySend(mapDocumentToPaymentRecord(snap))
                } else {
                    trySend(null)
                }
            }
        awaitClose { registration.remove() }
    }

    /**
     * 4. Real-time listener for the User's own payment verification history (`whereEqualTo("userId", uid)`).
     */
    fun observeUserPayments(userId: String): Flow<List<InHousePaymentRecord>> = callbackFlow {
        val cleanUid = userId.trim()
        if (cleanUid.isBlank() || cleanUid == "anonymous_user") {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = db.collection("payments")
            .whereEqualTo("userId", cleanUid)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, FirestoreOpType.LIST, "payments")
                    return@addSnapshotListener
                }
                val list = snap?.documents
                    ?.mapNotNull { doc ->
                        try {
                            mapDocumentToPaymentRecord(doc)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    ?.sortedByDescending { it.createdAtMs }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    /**
     * 5. Admin real-time listener on `payments` collection (supports filtering by `MANUAL_REVIEW`, `APPROVED`, `REJECTED`, or `ALL`).
     */
    fun observeAdminPaymentsQueue(): Flow<List<InHousePaymentRecord>> = callbackFlow {
        val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        if (uid.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = db.collection("payments")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, FirestoreOpType.LIST, "payments")
                    return@addSnapshotListener
                }
                val list = snap?.documents
                    ?.mapNotNull { doc ->
                        try {
                            mapDocumentToPaymentRecord(doc)
                        } catch (_: Exception) {
                            null
                        }
                    }
                    ?.sortedByDescending { maxOf(it.uploadedAtMs, it.createdAtMs) }
                    .orEmpty()
                trySend(list)
            }
        awaitClose { registration.remove() }
    }

    /**
     * 6. Admin real-time listener on `admin_logs` audit trail.
     */
    fun observeAdminAuditLogs(): Flow<List<AdminAuditLogRecord>> = callbackFlow {
        val uid = FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
        if (uid.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val registration = db.collection("admin_logs")
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    handleFirestoreError(err, FirestoreOpType.LIST, "admin_logs")
                    return@addSnapshotListener
                }
                val logs = snap?.documents
                    ?.mapNotNull { doc ->
                        try {
                            val d = doc.data ?: return@mapNotNull null
                            AdminAuditLogRecord(
                                id = doc.id,
                                paymentId = (d["paymentId"] as? String).orEmpty(),
                                orderId = (d["orderId"] as? String).orEmpty(),
                                userId = (d["userId"] as? String).orEmpty(),
                                utr = (d["utr"] as? String).orEmpty(),
                                amount = (d["amount"] as? Number)?.toDouble() ?: 0.0,
                                previousStatus = (d["previousStatus"] as? String).orEmpty(),
                                newStatus = (d["newStatus"] as? String).orEmpty(),
                                action = (d["action"] as? String).orEmpty(),
                                reason = (d["reason"] as? String).orEmpty(),
                                aiConfidence = (d["aiConfidence"] as? Number)?.toDouble() ?: 0.0,
                                adminId = (d["adminId"] as? String).orEmpty(),
                                adminEmail = (d["adminEmail"] as? String).orEmpty(),
                                createdAtMs = readTimestampMs(doc, "createdAt")
                            )
                        } catch (_: Exception) {
                            null
                        }
                    }
                    ?.sortedByDescending { it.createdAtMs }
                    .orEmpty()
                trySend(logs)
            }
        awaitClose { registration.remove() }
    }

    /**
     * 7. Admin Manual Review Action (Approve or Reject a `MANUAL_REVIEW` payment).
     * Calls the 2nd Gen (asia-south1) `adminResolveManualPayment` Cloud Function first,
     * and if unreachable, executes the atomic Firestore transaction updating `payments/{id}`,
     * claiming/releasing `utrs/{utr}`, creating an immutable entry in `admin_logs/{logId}`,
     * unlocking the High-Quality video / crediting wallet, and sending a real-time notification to the buyer.
     */
    suspend fun adminResolveManualReviewPayment(
        payment: InHousePaymentRecord,
        newDecision: String, // "APPROVED" or "REJECTED"
        reason: String,
        overrideUtr: String = ""
    ): Result<Unit> = withContext(Dispatchers.IO) {
        val currentUser = FirebaseAuth.getInstance().currentUser
            ?: return@withContext Result.failure(IllegalStateException("Admin sign-in required"))
        val adminUid = currentUser.uid
        val adminEmail = currentUser.email.orEmpty()
        val upperDecision = newDecision.trim().uppercase()
        if (upperDecision != "APPROVED" && upperDecision != "REJECTED") {
            return@withContext Result.failure(IllegalArgumentException("Decision must be APPROVED or REJECTED"))
        }

        val cleanReason = reason.trim().ifBlank {
            if (upperDecision == "APPROVED") "Approved by Admin after manual screenshot verification"
            else "Rejected by Admin during manual review"
        }.take(500)

        val effectiveUtr = overrideUtr.trim()
            .ifBlank { payment.extractedUtr.ifBlank { payment.clientSubmittedUtr } }
            .filter { it.isDigit() }
            .take(12)

        // Try 2nd Gen asia-south1 Cloud Function first
        try {
            val token = currentUser.getIdToken(false).await().token
            if (!token.isNullOrBlank()) {
                val baseUrl = resolveAsiaSouth1FunctionsBaseUrl()
                val reqData = JSONObject().apply {
                    put("paymentId", payment.id)
                    put("decision", upperDecision)
                    put("reason", cleanReason)
                    if (effectiveUtr.isNotBlank()) put("utr", effectiveUtr)
                }
                val payload = JSONObject().apply { put("data", reqData) }
                val req = Request.Builder()
                    .url("$baseUrl/adminResolveManualPayment")
                    .addHeader("Authorization", "Bearer $token")
                    .addHeader("Content-Type", "application/json")
                    .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                    .build()
                httpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful) {
                        return@withContext Result.success(Unit)
                    }
                }
            }
        } catch (e: Exception) {
            Log.d(TAG, "adminResolveManualPayment cloud callable fallback to transaction: ${e.message}")
        }

        // Atomic Firestore transaction aligned 1:1 with firestore.rules
        // (isValidPaymentVerificationAdminUpdate, utrs/{utr}, and isValidAdminAuditLog)
        try {
            val paymentRef = db.collection("payments").document(payment.id)
            val logRef = db.collection("admin_logs").document("LOG_${payment.id}_${System.currentTimeMillis()}")

            db.runTransaction { txn ->
                val pSnap = txn.get(paymentRef)
                if (!pSnap.exists()) {
                    throw IllegalStateException("Payment record not found")
                }
                val previousStatus = (pSnap.getString("status") ?: "MANUAL_REVIEW").take(32)

                if (effectiveUtr.length == 12) {
                    val utrRef = db.collection("utrs").document(effectiveUtr)
                    val utrSnap = txn.get(utrRef)
                    if (upperDecision == "APPROVED") {
                        if (utrSnap.exists() && utrSnap.getString("paymentId") != payment.id) {
                            throw IllegalStateException("Duplicate UTR: $effectiveUtr is already used by another payment")
                        }
                        if (!utrSnap.exists()) {
                            txn.set(
                                utrRef,
                                mapOf(
                                    "utr" to effectiveUtr,
                                    "paymentId" to payment.id,
                                    "orderId" to payment.orderId,
                                    "userId" to payment.userId,
                                    "amount" to payment.expectedAmount,
                                    "payeeUpi" to payment.expectedPayeeUpi,
                                    "status" to "APPROVED",
                                    "createdAt" to FieldValue.serverTimestamp()
                                )
                            )
                        } else {
                            txn.update(utrRef, mapOf("status" to "APPROVED"))
                        }
                    }
                }

                val paymentUpdate = mutableMapOf<String, Any>(
                    "status" to upperDecision,
                    "decision" to upperDecision,
                    "decisionReason" to cleanReason,
                    "reviewNote" to cleanReason,
                    "reviewedBy" to adminUid,
                    "reviewedAt" to FieldValue.serverTimestamp()
                )
                if (effectiveUtr.isNotBlank()) {
                    paymentUpdate["extractedUtr"] = effectiveUtr
                }
                txn.update(paymentRef, paymentUpdate)

                val logPayload = mutableMapOf<String, Any>(
                    "paymentId" to payment.id,
                    "orderId" to payment.orderId,
                    "userId" to payment.userId,
                    "amount" to payment.expectedAmount,
                    "previousStatus" to previousStatus,
                    "newStatus" to upperDecision,
                    "action" to if (upperDecision == "APPROVED") "APPROVE_MANUAL_PAYMENT" else "REJECT_MANUAL_PAYMENT",
                    "reason" to cleanReason,
                    "aiConfidence" to payment.confidence.coerceIn(0.0, 1.0),
                    "adminId" to adminUid,
                    "createdAt" to FieldValue.serverTimestamp()
                )
                if (effectiveUtr.isNotBlank()) logPayload["utr"] = effectiveUtr
                if (adminEmail.isNotBlank()) logPayload["adminEmail"] = adminEmail.take(200)

                txn.set(logRef, logPayload)
                null
            }.await()

            // Post-transaction fulfillment & real-time buyer notification
            fulfillAndNotifyAfterAdminDecision(
                payment = payment,
                upperDecision = upperDecision,
                cleanReason = cleanReason,
                effectiveUtr = effectiveUtr,
                adminUid = adminUid
            )

            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            handleFirestoreError(e, FirestoreOpType.WRITE, "payments/${payment.id}")
            Result.failure(e)
        }
    }

    private suspend fun fulfillAndNotifyAfterAdminDecision(
        payment: InHousePaymentRecord,
        upperDecision: String,
        cleanReason: String,
        effectiveUtr: String,
        adminUid: String
    ) {
        val nowMs = System.currentTimeMillis()
        try {
            if (upperDecision == "APPROVED") {
                if (payment.contentId.isNotBlank()) {
                    val purchaseId = "${payment.userId}_${payment.contentId}"
                    val netCreator = (payment.expectedAmount * 0.85).coerceAtLeast(0.0)
                    // 1. Grant permanent High-Quality content entitlement
                    db.collection("content_entitlements").document(purchaseId).set(
                        mapOf(
                            "entitlementId" to purchaseId,
                            "userId" to payment.userId,
                            "creatorId" to payment.creatorId,
                            "contentId" to payment.contentId,
                            "entitlementType" to "INDIVIDUAL_POST",
                            "validUntil" to -1L,
                            "active" to true,
                            "purchaseTxnId" to effectiveUtr.ifBlank { payment.id },
                            "grantedAt" to nowMs
                        ),
                        SetOptions.merge()
                    ).await()

                    // 2. Update exclusive_purchases to approved
                    db.collection("exclusive_purchases").document(purchaseId).set(
                        mapOf(
                            "id" to purchaseId,
                            "buyerId" to payment.userId,
                            "buyerUsername" to payment.userName,
                            "contentId" to payment.contentId,
                            "contentType" to payment.productType,
                            "creatorId" to payment.creatorId,
                            "amount" to payment.expectedAmount,
                            "creatorNetAmount" to netCreator,
                            "status" to "approved",
                            "adminPayoutStatus" to "approved",
                            "adminApprovedAt" to nowMs,
                            "adminApprovedBy" to adminUid,
                            "paymentVerified" to true,
                            "transactionRef" to effectiveUtr.ifBlank { payment.id },
                            "approvedAt" to nowMs
                        ),
                        SetOptions.merge()
                    ).await()

                    // 3. Credit creator's wallet balance
                    if (payment.creatorId.isNotBlank()) {
                        db.collection("users").document(payment.creatorId).update(
                            mapOf(
                                "walletBalance" to FieldValue.increment(netCreator),
                                "earnings" to FieldValue.increment(netCreator)
                            )
                        )
                        db.collection("wallets").document(payment.creatorId).set(
                            mapOf(
                                "userId" to payment.creatorId,
                                "availableBalance" to FieldValue.increment(netCreator),
                                "updatedAt" to nowMs
                            ),
                            SetOptions.merge()
                        )
                    }
                } else if (payment.productType.contains("WALLET", ignoreCase = true) ||
                    payment.productType.contains("DEPOSIT", ignoreCase = true) ||
                    payment.productType.contains("COIN", ignoreCase = true)
                ) {
                    val coinsPerInr = MonetizationRepository.getActiveCoinsPerInr().coerceAtLeast(1.0)
                    val coinsToCredit = kotlin.math.ceil(payment.expectedAmount * coinsPerInr).toLong().coerceAtLeast(1L)
                    db.collection("users").document(payment.userId).update(
                        mapOf(
                            "walletBalance" to FieldValue.increment(payment.expectedAmount),
                            "cashBalance" to FieldValue.increment(payment.expectedAmount),
                            "coins" to FieldValue.increment(coinsToCredit),
                            "coinBalance" to FieldValue.increment(coinsToCredit)
                        )
                    ).await()
                    db.collection("wallets").document(payment.userId).set(
                        mapOf(
                            "userId" to payment.userId,
                            "availableBalance" to FieldValue.increment(payment.expectedAmount),
                            "coinsBalance" to FieldValue.increment(coinsToCredit),
                            "updatedAt" to nowMs
                        ),
                        SetOptions.merge()
                    ).await()
                }

                // 4. Send real-time video unlock notification to buyer
                val notifId = "NOTIF_UNLOCK_${payment.id}"
                db.collection("notifications").document(notifId).set(
                    mapOf(
                        "id" to notifId,
                        "userId" to payment.userId,
                        "fromUserId" to payment.creatorId.ifBlank { adminUid },
                        "username" to "SocialIndia Admin",
                        "type" to "VIDEO_UNLOCK_APPROVED",
                        "postId" to payment.contentId,
                        "text" to "🎬 High Quality Video Unlocked! Admin approved your ₹${payment.expectedAmount.toInt()} payment. Tap to watch in full HD now!",
                        "timestamp" to Timestamp.now(),
                        "isRead" to false
                    )
                ).await()
            } else if (upperDecision == "REJECTED") {
                if (payment.contentId.isNotBlank()) {
                    val purchaseId = "${payment.userId}_${payment.contentId}"
                    db.collection("exclusive_purchases").document(purchaseId).set(
                        mapOf(
                            "id" to purchaseId,
                            "buyerId" to payment.userId,
                            "buyerUsername" to payment.userName,
                            "contentId" to payment.contentId,
                            "creatorId" to payment.creatorId,
                            "amount" to payment.expectedAmount,
                            "status" to "rejected",
                            "adminPayoutStatus" to "rejected",
                            "adminRejectedAt" to nowMs,
                            "adminRejectedBy" to adminUid,
                            "refundReason" to cleanReason
                        ),
                        SetOptions.merge()
                    ).await()
                }

                val notifId = "NOTIF_REJECT_${payment.id}"
                db.collection("notifications").document(notifId).set(
                    mapOf(
                        "id" to notifId,
                        "userId" to payment.userId,
                        "fromUserId" to adminUid,
                        "username" to "SocialIndia Admin",
                        "type" to "PAYMENT_REJECTED",
                        "postId" to payment.contentId,
                        "text" to "❌ Payment of ₹${payment.expectedAmount.toInt()} rejected ($cleanReason). Tap to retry or unlock instantly with SocialIndia 3D Coins!",
                        "timestamp" to Timestamp.now(),
                        "isRead" to false
                    )
                ).await()
            }
        } catch (e: Exception) {
            Log.w(TAG, "fulfillAndNotifyAfterAdminDecision warning: ${e.message}")
        }
    }

    private fun compressUriToJpegBytes(context: Context, uri: Uri): ByteArray? {
        return try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, boundsOpts)
            }
            val maxDim = 1600
            var sampleSize = 1
            while (boundsOpts.outWidth / sampleSize > maxDim || boundsOpts.outHeight / sampleSize > maxDim) {
                sampleSize *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = sampleSize
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val bitmap = context.contentResolver.openInputStream(uri)?.use { stream ->
                BitmapFactory.decodeStream(stream, null, decodeOpts)
            } ?: return null

            val out = ByteArrayOutputStream()
            bitmap.compress(Bitmap.CompressFormat.JPEG, 88, out)
            out.toByteArray()
        } catch (e: Exception) {
            Log.e(TAG, "Failed to decode screenshot image", e)
            null
        }
    }
}
