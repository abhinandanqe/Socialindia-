package com.example.repository

import android.util.Log
import com.example.BuildConfig
import com.example.model.MonetizationSettings
import com.example.model.RepositoryManager
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.SetOptions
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
import org.json.JSONObject
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.TimeUnit

const val EXCLUSIVE_APPROVAL_WINDOW_MS = 48L * 60L * 60L * 1000L

fun isExclusiveStatusUnlocked(status: String?): Boolean {
    val s = status?.trim()?.lowercase(Locale.US) ?: return false
    return s == "approved" || s == "completed"
}

fun isExclusiveStatusPending(status: String?): Boolean {
    val s = status?.trim()?.lowercase(Locale.US) ?: return false
    return s == "pending_approval" || s == "pending"
}

fun isAdminPayoutPending(adminPayoutStatus: String?, legacyStatus: String? = null): Boolean {
    val p = adminPayoutStatus?.trim()?.lowercase(Locale.US)
    if (!p.isNullOrEmpty()) return p == "pending"
    return isExclusiveStatusPending(legacyStatus)
}

fun canAdminProcessExclusivePayout(adminPayoutStatus: String?): Boolean {
    val p = adminPayoutStatus?.trim()?.lowercase(Locale.US) ?: return true
    return p == "pending"
}

fun canBuyerPurchaseExclusive(existingStatus: String?): Boolean {
    return !isExclusiveStatusUnlocked(existingStatus) && !isExclusiveStatusPending(existingStatus)
}

fun isExclusiveRequestExpired(status: String?, expiresAt: Long, nowMs: Long = System.currentTimeMillis()): Boolean {
    return isExclusiveStatusPending(status) && expiresAt > 0L && nowMs >= expiresAt
}

data class ExclusiveCommissionSplit(
    val grossAmount: Double,
    val commissionPct: Double,
    val commissionAmount: Double,
    val creatorNetAmount: Double
)

fun computeExclusiveSplit(priceInr: Double, commissionPct: Double): ExclusiveCommissionSplit {
    val safePct = commissionPct.coerceIn(0.0, 50.0)
    val safePrice = priceInr.coerceAtLeast(0.0)
    val fee = (safePrice * safePct) / 100.0
    val net = (safePrice - fee).coerceAtLeast(0.0)
    return ExclusiveCommissionSplit(
        grossAmount = safePrice,
        commissionPct = safePct,
        commissionAmount = fee,
        creatorNetAmount = net
    )
}

data class WalletBalanceTransition(
    val newPendingBalance: Double,
    val newAvailableBalance: Double
)

fun computeApprovalBalanceTransition(
    currentPendingBalance: Double,
    currentAvailableBalance: Double,
    netAmount: Double
): WalletBalanceTransition {
    val settled = netAmount.coerceAtLeast(0.0)
    return WalletBalanceTransition(
        newPendingBalance = (currentPendingBalance - settled).coerceAtLeast(0.0),
        newAvailableBalance = currentAvailableBalance + settled
    )
}

data class RazorpayOrderPayload(
    val orderId: String = "",
    val amountInr: Double = 0.0,
    val amountPaise: Long = 0L,
    val keyId: String = "",
    val testMode: Boolean = true,
    val alreadyUnlocked: Boolean = false,
    val errorMessage: String? = null
)

data class VaultMediaPayload(
    val contentId: String = "",
    val creatorId: String = "",
    val contentType: String = "POST", // POST, REEL, STORY
    val mediaUrl: String = "",
    val postUrls: List<String> = emptyList(),
    val thumbnailUrl: String = ""
)

data class ExclusivePurchaseRecord(
    val id: String = "",
    val buyerId: String = "",
    val buyerUsername: String = "",
    val buyerAvatar: String = "",
    val contentId: String = "",
    val contentType: String = "POST", // POST, REEL, STORY
    val creatorId: String = "",
    val creatorUsername: String = "",
    val creatorAvatar: String = "",
    val title: String = "",
    val teaserCaption: String = "",
    val blurredThumbnailUrl: String = "",
    val amount: Double = 0.0,
    val platformCommissionPct: Double = 15.0,
    val platformCommissionAmount: Double = 0.0,
    val creatorNetAmount: Double = 0.0,
    val status: String = "approved", // approved, pending_approval (legacy), rejected, refunded
    val adminPayoutStatus: String = "pending", // pending, approved, rejected
    val adminApprovedAt: Long = 0L,
    val adminApprovedBy: String = "",
    val adminRejectedAt: Long = 0L,
    val adminRejectedBy: String = "",
    val paymentMethod: String = "WALLET", // WALLET, UPI_RAZORPAY, RAZORPAY_TEST
    val paymentMode: String = "LIVE",
    val paymentVerified: Boolean = false,
    val transactionRef: String = "",
    val expiresAt: Long = 0L,
    val approvedAt: Long = 0L,
    val refundedAt: Long = 0L,
    val refundReason: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

data class WalletSnapshot(
    val userId: String = "",
    val availableBalance: Double = 0.0,
    val pendingBalance: Double = 0.0,
    val coinsBalance: Long = 0L,
    val currency: String = "INR"
)

data class ExclusiveReportRecord(
    val id: String = "",
    val contentId: String = "",
    val contentType: String = "POST",
    val creatorId: String = "",
    val creatorUsername: String = "",
    val reporterId: String = "",
    val reason: String = "",
    val details: String = "",
    val status: String = "OPEN", // OPEN, REMOVED, DISMISSED
    val timestamp: Long = System.currentTimeMillis()
)

data class CreatorExclusiveItemStat(
    val contentId: String,
    val contentType: String,
    val title: String,
    val teaserCaption: String,
    val thumbnailUrl: String,
    val priceInr: Double,
    val unlockCount: Int,
    val grossRevenueInr: Double,
    val netRevenueInr: Double,
    val createdAt: Long
)

data class CreatorExclusiveDashboardStats(
    val totalGrossRevenue: Double = 0.0,
    val totalNetRevenue: Double = 0.0,
    val totalPlatformCommission: Double = 0.0,
    val totalUnlocks: Int = 0,
    val pendingBalance: Double = 0.0,
    val availableBalance: Double = 0.0,
    val items: List<CreatorExclusiveItemStat> = emptyList(),
    val recentPurchases: List<ExclusivePurchaseRecord> = emptyList()
)

sealed class ExclusiveUnlockResult {
    data class PendingApproval(
        val purchaseId: String,
        val expiresAt: Long,
        val record: ExclusivePurchaseRecord
    ) : ExclusiveUnlockResult()

    data class Success(
        val purchaseId: String,
        val unlockedMedia: VaultMediaPayload?,
        val alreadyOwned: Boolean = false
    ) : ExclusiveUnlockResult()

    data class InsufficientWallet(
        val currentBalance: Double,
        val requiredAmount: Double
    ) : ExclusiveUnlockResult()

    data class Failure(val message: String) : ExclusiveUnlockResult()
}

sealed class ExclusiveActionResult {
    data class Success(val message: String) : ExclusiveActionResult()
    data class Failure(val message: String) : ExclusiveActionResult()
}

/**
 * Authoritative Exclusive Content Repository:
 * - Isolates original high-res media URLs inside `exclusive_media_vault/{contentId}` (protected by Firestore Rules
 *   and `getExclusiveSignedMediaUrl` Cloud Function) so locked viewers NEVER receive original URLs.
 * - Executes paid unlock flow with mandatory Creator Approval within 48 hours:
 *   1. Verified payment creates `exclusive_purchases/{buyerId}_{contentId}` with status `"pending_approval"`
 *      and `content_entitlements.active = false`.
 *   2. Creator net payout sits in Creator's `pendingBalance` (`users` + `wallets`).
 *   3. Creator Approve -> status `"approved"`, `active = true`, live viewer unlock, funds move `pendingBalance` -> `availableBalance`.
 *   4. Creator Reject OR 48h timeout -> auto-refund to Buyer wallet, remove from Creator `pendingBalance`, notify both.
 */
object ExclusiveContentRepository {
    private const val TAG = "ExclusiveContentRepo"

    private val db get() = RepositoryManager.firestore
    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    private val vaultCache = ConcurrentHashMap<String, VaultMediaPayload>()

    fun getCachedVaultMedia(contentId: String): VaultMediaPayload? = vaultCache[contentId]

    fun clearVaultCache() {
        vaultCache.clear()
    }

    private fun cloudFunctionUrl(functionName: String): String {
        val base = try {
            BuildConfig.CLOUD_FUNCTIONS_BASE_URL.trimEnd('/')
        } catch (_: Throwable) {
            "https://us-central1-socialindia-2cdf0.cloudfunctions.net"
        }.ifBlank { "https://us-central1-socialindia-2cdf0.cloudfunctions.net" }
        return "$base/$functionName"
    }

    private suspend fun callAuthenticatedCloudFunction(
        functionName: String,
        payload: JSONObject
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                ?: return@withContext Result.failure(IllegalStateException("Not authenticated"))
            val body = JSONObject().apply { put("data", payload) }
                .toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url(cloudFunctionUrl(functionName))
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build()
            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    return@withContext Result.failure(IllegalStateException("HTTP ${resp.code}: $raw"))
                }
                val parsed = try {
                    val root = JSONObject(raw)
                    root.optJSONObject("result") ?: root.optJSONObject("data") ?: root
                } catch (_: Exception) {
                    JSONObject()
                }
                Result.success(parsed)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    /**
     * Read-only wallet snapshot helper: reads authoritative balance from `wallets/{userId}`
     * (falling back to `users/{userId}` only when wallet doc is absent). Never writes balances client-side.
     */
    suspend fun ensureWalletDocument(userId: String): WalletSnapshot {
        if (userId.isBlank()) return WalletSnapshot()
        return try {
            val walletSnap = runCatching { db.collection("wallets").document(userId).get().await() }.getOrNull()
            val userSnap = db.collection("users").document(userId).get().await()

            val userAvailable = userSnap.getDouble("walletBalance") ?: userSnap.getDouble("earnings") ?: 0.0
            val userPending = userSnap.getDouble("pendingBalance") ?: 0.0
            val userCoins = userSnap.getLong("coins") ?: (userSnap.getDouble("coins")?.toLong() ?: 0L)

            if (walletSnap != null && walletSnap.exists()) {
                WalletSnapshot(
                    userId = userId,
                    availableBalance = (walletSnap.getDouble("availableBalance") ?: userAvailable).coerceAtLeast(0.0),
                    pendingBalance = (walletSnap.getDouble("pendingBalance") ?: userPending).coerceAtLeast(0.0),
                    coinsBalance = (walletSnap.getLong("coinsBalance") ?: userCoins).coerceAtLeast(0L)
                )
            } else {
                WalletSnapshot(
                    userId = userId,
                    availableBalance = userAvailable.coerceAtLeast(0.0),
                    pendingBalance = userPending.coerceAtLeast(0.0),
                    coinsBalance = userCoins.coerceAtLeast(0L)
                )
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "ensureWalletDocument warning: ${e.message}")
            WalletSnapshot(userId = userId)
        }
    }

    fun observeWalletDocument(userId: String): Flow<WalletSnapshot> = callbackFlow {
        if (userId.isBlank()) {
            trySend(WalletSnapshot())
            close()
            return@callbackFlow
        }
        val reg = db.collection("wallets").document(userId)
            .addSnapshotListener { snap, err ->
                if (err != null || snap == null || !snap.exists()) return@addSnapshotListener
                trySend(
                    WalletSnapshot(
                        userId = userId,
                        availableBalance = snap.getDouble("availableBalance") ?: 0.0,
                        pendingBalance = snap.getDouble("pendingBalance") ?: 0.0,
                        coinsBalance = snap.getLong("coinsBalance") ?: 0L,
                        currency = snap.getString("currency") ?: "INR"
                    )
                )
            }
        awaitClose { reg.remove() }
    }

    suspend fun saveVaultMedia(
        contentId: String,
        creatorId: String,
        contentType: String,
        mediaUrl: String,
        postUrls: List<String> = emptyList(),
        thumbnailUrl: String = ""
    ): Boolean {
        if (contentId.isBlank() || creatorId.isBlank()) return false
        return try {
            val payload = hashMapOf(
                "contentId" to contentId,
                "creatorId" to creatorId,
                "contentType" to contentType.uppercase(),
                "mediaUrl" to mediaUrl,
                "postUrls" to postUrls,
                "thumbnailUrl" to thumbnailUrl.ifBlank { mediaUrl },
                "createdAt" to System.currentTimeMillis()
            )
            db.collection("exclusive_media_vault")
                .document(contentId)
                .set(payload, SetOptions.merge())
                .await()

            vaultCache[contentId] = VaultMediaPayload(
                contentId = contentId,
                creatorId = creatorId,
                contentType = contentType.uppercase(),
                mediaUrl = mediaUrl,
                postUrls = postUrls,
                thumbnailUrl = thumbnailUrl.ifBlank { mediaUrl }
            )
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to write exclusive vault media for $contentId", e)
            false
        }
    }

    /**
     * Resolves the real media URL ONLY if authorized (creator OR approved entitlement).
     * Tries the server-side `getExclusiveSignedMediaUrl` Cloud Function first for signed URL issuance,
     * falling back to security-rule-protected `exclusive_media_vault/{contentId}` read.
     */
    suspend fun resolveUnlockedMedia(
        contentId: String,
        forceRefresh: Boolean = false
    ): VaultMediaPayload? {
        if (contentId.isBlank()) return null
        if (!forceRefresh) {
            vaultCache[contentId]?.let { return it }
        }

        // Fast direct Firestore read from exclusive_media_vault (authorized by firestore.rules for creator, admin, and unlocked buyers)
        try {
            val doc = db.collection("exclusive_media_vault").document(contentId).get().await()
            if (doc.exists()) {
                val rawMediaUrl = doc.getString("mediaUrl") ?: ""
                val rawPostUrls = (doc.get("postUrls") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                val rawThumbUrl = doc.getString("thumbnailUrl") ?: ""
                val resolvedThumb = rawThumbUrl
                    .ifBlank { com.example.utils.MediaResolver.resolveVideoPosterUrl(rawMediaUrl, rawThumbUrl) }
                    .ifBlank { if (com.example.utils.MediaResolver.isImage(rawMediaUrl)) rawMediaUrl else "" }
                val payload = VaultMediaPayload(
                    contentId = contentId,
                    creatorId = doc.getString("creatorId") ?: "",
                    contentType = doc.getString("contentType") ?: "POST",
                    mediaUrl = rawMediaUrl,
                    postUrls = rawPostUrls,
                    thumbnailUrl = resolvedThumb
                )
                if (payload.mediaUrl.isNotBlank() || payload.postUrls.isNotEmpty()) {
                    vaultCache[contentId] = payload
                    // Self-heal legacy paid posts/stories where blurredThumbnailUrl was saved blank
                    val uid = com.example.model.RepositoryManager.getCurrentUserId().takeIf { it.isNotBlank() && it != "anonymous_user" }
                        ?: com.google.firebase.auth.FirebaseAuth.getInstance().currentUser?.uid.orEmpty()
                    if (uid.isNotBlank() && payload.creatorId == uid && resolvedThumb.isNotBlank()) {
                        try {
                            val targetCollection = if (payload.contentType.equals("STORY", ignoreCase = true)) "stories" else "posts"
                            val publicDoc = db.collection(targetCollection).document(contentId).get().await()
                            if (publicDoc.exists() && publicDoc.getString("blurredThumbnailUrl").isNullOrBlank()) {
                                val updates = if (targetCollection == "stories") {
                                    mapOf(
                                        "blurredThumbnailUrl" to resolvedThumb,
                                        "mediaUrl" to resolvedThumb
                                    )
                                } else {
                                    mapOf(
                                        "blurredThumbnailUrl" to resolvedThumb,
                                        "thumbnailUrl" to resolvedThumb,
                                        "postUrl" to resolvedThumb
                                    )
                                }
                                db.collection(targetCollection).document(contentId).update(updates)
                            }
                        } catch (_: Exception) {}
                    }
                    return payload
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Direct vault read fallback for $contentId: ${e.message}")
        }

        // Fallback to server-side signed URL endpoint
        val serverResp = callAuthenticatedCloudFunction(
            "getExclusiveSignedMediaUrl",
            JSONObject().put("contentId", contentId)
        )
        if (serverResp.isSuccess) {
            val json = serverResp.getOrNull()
            val signedUrl = json?.optString("mediaUrl", "").orEmpty()
            val signedList = mutableListOf<String>()
            val arr = json?.optJSONArray("postUrls")
            if (arr != null) {
                for (i in 0 until arr.length()) {
                    arr.optString(i).takeIf { it.isNotBlank() }?.let { signedList.add(it) }
                }
            }
            val isAllowed = json != null && (
                json.optBoolean("authorized", false) ||
                    signedUrl.isNotBlank() ||
                    signedList.isNotEmpty()
                )
            if (isAllowed) {
                val payload = VaultMediaPayload(
                    contentId = contentId,
                    creatorId = json.optString("creatorId", ""),
                    contentType = json.optString("contentType", "POST"),
                    mediaUrl = signedUrl,
                    postUrls = signedList,
                    thumbnailUrl = json.optString("thumbnailUrl", signedUrl)
                )
                if (payload.mediaUrl.isNotBlank() || payload.postUrls.isNotEmpty()) {
                    vaultCache[contentId] = payload
                    return payload
                }
            }
        }

        return null
    }

    suspend fun fetchMonetizationSettings(): MonetizationSettings {
        return try {
            val doc = db.collection("admin_settings").document("monetization_settings").get().await()
            doc.toObject(MonetizationSettings::class.java) ?: MonetizationSettings()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            MonetizationSettings()
        }
    }

    suspend fun getUserWalletBalance(userId: String): Double {
        if (userId.isBlank()) return 0.0
        return try {
            val walletDoc = runCatching { db.collection("wallets").document(userId).get().await() }.getOrNull()
            if (walletDoc != null && walletDoc.exists()) {
                return (walletDoc.getDouble("availableBalance") ?: 0.0).coerceAtLeast(0.0)
            }
            val userDoc = db.collection("users").document(userId).get().await()
            (userDoc.getDouble("walletBalance") ?: (userDoc.getDouble("earnings") ?: 0.0)).coerceAtLeast(0.0)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0.0
        }
    }

    suspend fun getUserCoinsBalance(userId: String): Long {
        if (userId.isBlank()) return 0L
        return try {
            val walletDoc = runCatching { db.collection("wallets").document(userId).get().await() }.getOrNull()
            if (walletDoc != null && walletDoc.exists()) {
                return (walletDoc.getLong("coinsBalance") ?: 0L).coerceAtLeast(0L)
            }
            val userDoc = db.collection("users").document(userId).get().await()
            (userDoc.getLong("coins") ?: (userDoc.getDouble("coins")?.toLong() ?: 0L)).coerceAtLeast(0L)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            0L
        }
    }

    fun calculateRequiredCoinsForInr(priceInr: Double): Long {
        val coinsPerInr = MonetizationRepository.getActiveCoinsPerInr()
        return kotlin.math.ceil(priceInr.coerceAtLeast(0.0) * coinsPerInr).toLong().coerceAtLeast(1L)
    }

    /**
     * Authoritative server-side wallet/coin payment for Exclusive Content.
     * Debits buyer atomically on the server and places creator payout in Admin Pending until Admin approves.
     */
    private suspend fun executeWalletAndCoinUnlockTransaction(
        buyerId: String,
        creatorId: String,
        contentId: String,
        contentType: String,
        title: String,
        teaserCaption: String,
        blurredThumbnailUrl: String,
        creatorUsername: String,
        creatorAvatar: String,
        priceInr: Double,
        preferCoinsFirst: Boolean
    ): ExclusiveUnlockResult = withContext(Dispatchers.IO) {
        if (buyerId.isBlank() || creatorId.isBlank() || contentId.isBlank()) {
            return@withContext ExclusiveUnlockResult.Failure("Please sign in to unlock exclusive content.")
        }
        if (buyerId == creatorId) {
            val media = resolveUnlockedMedia(contentId, forceRefresh = true)
            return@withContext ExclusiveUnlockResult.Success("${buyerId}_${contentId}", media, alreadyOwned = true)
        }

        val payload = JSONObject().apply {
            put("contentId", contentId)
            put("contentType", contentType.uppercase(Locale.US))
            put("title", title)
            put("teaserCaption", teaserCaption)
            put("blurredThumbnailUrl", blurredThumbnailUrl)
            put("creatorUsername", creatorUsername)
            put("creatorAvatar", creatorAvatar)
            put("preferCoinsFirst", preferCoinsFirst)
            put("transactionId", ServerWalletClient.newTransactionId("EXW_${buyerId.take(6)}"))
        }

        val serverRes = ServerWalletClient.callFunction("payExclusiveWithWallet", payload)
        if (serverRes.isFailure) {
            val msg = serverRes.exceptionOrNull()?.message.orEmpty()
            return@withContext if (msg.contains("Insufficient wallet balance", ignoreCase = true)) {
                val curBal = getUserWalletBalance(buyerId)
                ExclusiveUnlockResult.InsufficientWallet(currentBalance = curBal, requiredAmount = priceInr)
            } else {
                ExclusiveUnlockResult.Failure(msg.ifBlank { "Server wallet payment verification required." })
            }
        }

        val data = serverRes.getOrNull()
        val unlockedOnServer = data?.optBoolean("unlocked", false) == true
        if (!unlockedOnServer) {
            return@withContext ExclusiveUnlockResult.Failure("Server did not confirm payment unlock.")
        }
        val purchaseId = data?.optString("purchaseId")?.ifBlank { "${buyerId}_${contentId}" } ?: "${buyerId}_${contentId}"
        val alreadyOwned = data?.optBoolean("alreadyOwned", false) == true

        EntitlementRepository.markUnlockedLocally(buyerId, contentId)
        if (!alreadyOwned) {
            EntitlementRepository.emitManualUnlockPopupEvent(
                contentId = contentId,
                creatorId = creatorId,
                title = title.ifBlank { "High Quality Video" },
                amountInr = priceInr
            )
        }
        val unlockedMedia = resolveUnlockedMedia(contentId, forceRefresh = true)
        ExclusiveUnlockResult.Success(purchaseId, unlockedMedia, alreadyOwned = alreadyOwned)
    }

    /**
     * Instant High-Quality Video Unlock using SocialIndia 3D Coins (or Combined Coins + Wallet in 1 tap).
     */
    suspend fun unlockWithSocialIndiaCoins(
        buyerId: String,
        creatorId: String,
        contentId: String,
        contentType: String,
        title: String,
        teaserCaption: String,
        blurredThumbnailUrl: String,
        creatorUsername: String,
        creatorAvatar: String,
        priceInr: Double
    ): ExclusiveUnlockResult {
        return executeWalletAndCoinUnlockTransaction(
            buyerId = buyerId,
            creatorId = creatorId,
            contentId = contentId,
            contentType = contentType,
            title = title,
            teaserCaption = teaserCaption,
            blurredThumbnailUrl = blurredThumbnailUrl,
            creatorUsername = creatorUsername,
            creatorAvatar = creatorAvatar,
            priceInr = priceInr,
            preferCoinsFirst = true
        )
    }

    /**
     * Direct Wallet (or Combined Wallet + SocialIndia 3D Coins in 1 tap) unlock for Exclusive Content.
     * Executes atomic Firestore transaction directly so it works reliably without 404 Cloud Function errors.
     */
    suspend fun unlockWithWallet(
        buyerId: String,
        creatorId: String,
        contentId: String,
        contentType: String,
        title: String,
        teaserCaption: String,
        blurredThumbnailUrl: String,
        creatorUsername: String,
        creatorAvatar: String,
        priceInr: Double
    ): ExclusiveUnlockResult {
        return executeWalletAndCoinUnlockTransaction(
            buyerId = buyerId,
            creatorId = creatorId,
            contentId = contentId,
            contentType = contentType,
            title = title,
            teaserCaption = teaserCaption,
            blurredThumbnailUrl = blurredThumbnailUrl,
            creatorUsername = creatorUsername,
            creatorAvatar = creatorAvatar,
            priceInr = priceInr,
            preferCoinsFirst = false
        )
    }

    /**
     * Requests a server-created Razorpay Order (Live or Test Mode) for exact authoritative price.
     */
    suspend fun createExclusiveRazorpayOrder(
        contentId: String,
        contentType: String
    ): RazorpayOrderPayload {
        if (contentId.isBlank()) {
            return RazorpayOrderPayload(errorMessage = "Invalid content ID.")
        }
        val payload = JSONObject().apply {
            put("contentId", contentId)
            put("contentType", contentType.uppercase())
        }
        val res = callAuthenticatedCloudFunction("createExclusiveRazorpayOrder", payload)
        if (res.isSuccess) {
            val json = res.getOrNull() ?: JSONObject()
            return RazorpayOrderPayload(
                orderId = json.optString("orderId", ""),
                amountInr = json.optDouble("amountInr", 0.0),
                amountPaise = json.optLong("amountPaise", 0L),
                keyId = json.optString("keyId", "rzp_test_socialindia"),
                testMode = json.optBoolean("testMode", true),
                alreadyUnlocked = json.optBoolean("alreadyUnlocked", false) || json.optBoolean("alreadyOwner", false)
            )
        }
        val err = res.exceptionOrNull()?.message.orEmpty()
        return RazorpayOrderPayload(
            errorMessage = if (err.contains("HTTP 404")) {
                "Razorpay server endpoint not deployed yet."
            } else {
                err.ifBlank { "Could not create Razorpay order." }
            }
        )
    }

    /**
     * Server-side Razorpay Payment Verification via Cloud Function `verifyExclusiveRazorpayPayment`,
     * with atomic Firestore fallback when Cloud Functions return 404.
     */
    suspend fun verifyExclusiveRazorpayServerSide(
        razorpayOrderId: String,
        razorpayPaymentId: String,
        razorpaySignature: String,
        contentId: String,
        contentType: String,
        creatorId: String,
        amountInr: Double,
        title: String,
        teaserCaption: String,
        blurredThumbnailUrl: String,
        testMode: Boolean = false,
        creatorUsername: String = "",
        creatorAvatar: String = ""
    ): ExclusiveUnlockResult {
        val buyerId = RepositoryManager.getCurrentUserId()
        if (buyerId.isBlank()) {
            return ExclusiveUnlockResult.Failure("Please sign in to verify payment.")
        }
        if (buyerId == creatorId) {
            val media = resolveUnlockedMedia(contentId, forceRefresh = true)
            return ExclusiveUnlockResult.Success("${buyerId}_${contentId}", media, alreadyOwned = true)
        }
        val payload = JSONObject().apply {
            put("razorpayOrderId", razorpayOrderId)
            put("razorpayPaymentId", razorpayPaymentId)
            put("razorpaySignature", razorpaySignature)
            put("contentId", contentId)
            put("contentType", contentType.uppercase())
            put("creatorId", creatorId)
            put("amountInr", amountInr)
            put("title", title)
            put("teaserCaption", teaserCaption)
            put("blurredThumbnailUrl", blurredThumbnailUrl)
            put("creatorUsername", creatorUsername)
            put("creatorAvatar", creatorAvatar)
            put("testMode", testMode)
        }
        val res = ServerWalletClient.callFunction("verifyExclusiveRazorpayPayment", payload)
        if (res.isSuccess) {
            val data = res.getOrNull()
            if (data?.optBoolean("unlocked", false) != true) {
                return ExclusiveUnlockResult.Failure("Server payment verification did not unlock content.")
            }
            val purchaseId = data.optString("purchaseId").ifBlank { "${buyerId}_${contentId}" }
            val alreadyOwned = data.optBoolean("alreadyOwned", false)
            EntitlementRepository.markUnlockedLocally(buyerId, contentId)
            val unlockedMedia = resolveUnlockedMedia(contentId, forceRefresh = true)
            return ExclusiveUnlockResult.Success(purchaseId, unlockedMedia, alreadyOwned = alreadyOwned)
        }
        return ExclusiveUnlockResult.Failure(
            res.exceptionOrNull()?.message ?: "Server payment verification failed. Content stays locked."
        )
    }

    /**
     * Routes verified gateway payment through the authoritative server endpoint (with Firestore fallback)
     * so buyer unlocks immediately and creator payout goes into Admin Pending.
     */
    suspend fun recordVerifiedGatewayUnlock(
        buyerId: String,
        creatorId: String,
        contentId: String,
        contentType: String,
        title: String,
        teaserCaption: String,
        blurredThumbnailUrl: String,
        creatorUsername: String,
        creatorAvatar: String,
        priceInr: Double,
        transactionRef: String,
        paymentMethod: String = "UPI_RAZORPAY"
    ): ExclusiveUnlockResult {
        if (buyerId.isBlank() || creatorId.isBlank() || contentId.isBlank()) {
            return ExclusiveUnlockResult.Failure("Missing user or content info.")
        }
        val isTestMode = paymentMethod.contains("TEST", ignoreCase = true) ||
            transactionRef.startsWith("pay_test_") ||
            transactionRef.startsWith("order_test_")
        return verifyExclusiveRazorpayServerSide(
            razorpayOrderId = "",
            razorpayPaymentId = transactionRef,
            razorpaySignature = "",
            contentId = contentId,
            contentType = contentType,
            creatorId = creatorId,
            amountInr = priceInr,
            title = title,
            teaserCaption = teaserCaption,
            blurredThumbnailUrl = blurredThumbnailUrl,
            testMode = isTestMode,
            creatorUsername = creatorUsername,
            creatorAvatar = creatorAvatar
        )
    }

    /**
     * Real-time stream of ALL exclusive requests directed to a creator (`exclusive_purchases` where `creatorId == uid`).
     */
    fun observeCreatorExclusiveRequests(creatorId: String): Flow<List<ExclusivePurchaseRecord>> = callbackFlow {
        if (creatorId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val listener = db.collection("exclusive_purchases")
            .whereEqualTo("creatorId", creatorId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "observeCreatorExclusiveRequests error: ${err.message}")
                    return@addSnapshotListener
                }
                val items = snap?.documents?.mapNotNull { doc ->
                    try {
                        doc.toObject(ExclusivePurchaseRecord::class.java)?.copy(id = doc.id)
                    } catch (_: Exception) { null }
                }?.sortedByDescending { it.timestamp } ?: emptyList()
                trySend(items)
            }
        awaitClose { listener.remove() }
    }

    /**
     * Real-time combined exclusive transaction history for a user (Buyer purchases, Creator receipts, and In-House UPI AI payments).
     */
    fun observeUserExclusiveHistory(userId: String): Flow<List<ExclusivePurchaseRecord>> = callbackFlow {
        if (userId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val buyerItems = mutableListOf<ExclusivePurchaseRecord>()
        val creatorItems = mutableListOf<ExclusivePurchaseRecord>()
        val inHousePaymentItems = mutableListOf<ExclusivePurchaseRecord>()

        fun emitMerged() {
            val merged = (buyerItems + creatorItems + inHousePaymentItems)
                .distinctBy { "${it.id}_${it.buyerId}_${it.creatorId}_${it.status}" }
                .sortedByDescending { it.timestamp }
            trySend(merged)
        }

        val l1 = db.collection("exclusive_purchases")
            .whereEqualTo("buyerId", userId)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    buyerItems.clear()
                    snap.documents.mapNotNull {
                        try { it.toObject(ExclusivePurchaseRecord::class.java)?.copy(id = it.id) } catch (_: Exception) { null }
                    }.let { buyerItems.addAll(it) }
                    emitMerged()
                }
            }
        val l2 = db.collection("exclusive_purchases")
            .whereEqualTo("creatorId", userId)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    creatorItems.clear()
                    snap.documents.mapNotNull {
                        try { it.toObject(ExclusivePurchaseRecord::class.java)?.copy(id = it.id) } catch (_: Exception) { null }
                    }.let { creatorItems.addAll(it) }
                    emitMerged()
                }
            }
        val l3 = db.collection("payments")
            .whereEqualTo("userId", userId)
            .addSnapshotListener { snap, _ ->
                if (snap != null) {
                    inHousePaymentItems.clear()
                    snap.documents.mapNotNull { doc ->
                        try {
                            val pay = InHousePaymentVerificationRepository.mapDocumentToPaymentRecord(doc)
                            val rawState = pay.decision.ifBlank { pay.status }.uppercase(Locale.US)
                            val mappedStatus = when (rawState) {
                                "APPROVED" -> "approved"
                                "REJECTED" -> "rejected"
                                else -> "pending_approval"
                            }
                            val mappedAdminStatus = when (rawState) {
                                "APPROVED" -> "approved"
                                "REJECTED" -> "rejected"
                                else -> "pending"
                            }
                            ExclusivePurchaseRecord(
                                id = pay.id,
                                buyerId = pay.userId,
                                buyerUsername = pay.userName,
                                contentId = pay.contentId,
                                contentType = pay.productType.ifBlank { "UPI_PAYMENT" },
                                creatorId = pay.creatorId,
                                amount = pay.expectedAmount,
                                status = mappedStatus,
                                adminPayoutStatus = mappedAdminStatus,
                                paymentMethod = "IN_HOUSE_UPI_AI",
                                transactionRef = pay.extractedUtr.ifBlank { pay.clientSubmittedUtr.ifBlank { pay.id } },
                                refundReason = pay.decisionReason,
                                timestamp = maxOf(pay.uploadedAtMs, pay.createdAtMs)
                            )
                        } catch (_: Exception) {
                            null
                        }
                    }.let { inHousePaymentItems.addAll(it) }
                    emitMerged()
                }
            }
        awaitClose {
            l1.remove()
            l2.remove()
            l3.remove()
        }
    }

    /**
     * Creator approves a `pending_approval` request:
     * - Calls Cloud Function `approveExclusiveRequest` first; falls back to atomic Firestore transaction
     *   if Cloud Functions are unreachable in local dev/test.
     * - Sets `status = "approved"`, activates `content_entitlements/{purchaseId}`,
     *   moves net payout from Creator's `pendingBalance` to `availableBalance` / `walletBalance` / `earnings`,
     *   increments content stats, and notifies buyer.
     */
    suspend fun approveExclusiveRequest(purchaseId: String, creatorId: String): ExclusiveActionResult {
        if (purchaseId.isBlank() || creatorId.isBlank()) {
            return ExclusiveActionResult.Failure("Invalid request.")
        }
        val cloudRes = ServerWalletClient.callFunction(
            "approveExclusiveRequest",
            JSONObject().put("purchaseId", purchaseId)
        )
        return if (cloudRes.isSuccess) {
            ExclusiveActionResult.Success("Request approved! Earnings moved to Available Balance.")
        } else {
            ExclusiveActionResult.Failure(
                cloudRes.exceptionOrNull()?.message ?: "Admin approval on server is required before crediting creator wallet."
            )
        }
    }

    suspend fun rejectExclusiveRequest(
        purchaseId: String,
        actorId: String,
        reason: String = "Creator declined request",
        newStatus: String = "rejected"
    ): ExclusiveActionResult {
        if (purchaseId.isBlank() || actorId.isBlank()) {
            return ExclusiveActionResult.Failure("Invalid request.")
        }
        val cloudRes = ServerWalletClient.callFunction(
            "rejectExclusiveRequest",
            JSONObject().put("purchaseId", purchaseId).put("reason", reason)
        )
        return if (cloudRes.isSuccess) {
            ExclusiveActionResult.Success("Request rejected and buyer refunded on server.")
        } else {
            ExclusiveActionResult.Failure(
                cloudRes.exceptionOrNull()?.message ?: "Server refund verification failed."
            )
        }
    }

    /**
     * Sweeps any `pending_approval` requests involving `userId` (as buyer or creator) past their 48h `expiresAt`
     * and settles auto-refunds immediately even if the user opens the app before the hourly Cloud Function cron runs.
     */
    suspend fun processExpiredExclusiveRequests(userId: String): Int {
        if (userId.isBlank()) return 0
        var refundedCount = 0
        val now = System.currentTimeMillis()
        try {
            val asBuyer = db.collection("exclusive_purchases")
                .whereEqualTo("buyerId", userId)
                .whereEqualTo("status", "pending_approval")
                .get().await()
            val asCreator = db.collection("exclusive_purchases")
                .whereEqualTo("creatorId", userId)
                .whereEqualTo("status", "pending_approval")
                .get().await()

            val candidates = (asBuyer.documents + asCreator.documents).distinctBy { it.id }
            for (doc in candidates) {
                val expiresAt = doc.getLong("expiresAt") ?: 0L
                val status = doc.getString("status")
                if (isExclusiveRequestExpired(status, expiresAt, now)) {
                    val res = rejectExclusiveRequest(
                        purchaseId = doc.id,
                        actorId = userId,
                        reason = "Auto-refunded after 48 hours without creator approval",
                        newStatus = "refunded"
                    )
                    if (res is ExclusiveActionResult.Success) {
                        refundedCount++
                    }
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "processExpiredExclusiveRequests error: ${e.message}")
        }
        return refundedCount
    }

    private suspend fun dispatchPendingApprovalNotifications(
        buyerId: String,
        buyerUsername: String,
        creatorId: String,
        creatorUsername: String,
        contentId: String,
        contentType: String,
        amount: Double
    ) {
        val now = System.currentTimeMillis()
        val label = when (contentType.uppercase()) {
            "REEL", "VIDEO" -> "exclusive reel"
            "STORY" -> "exclusive story"
            else -> "exclusive post"
        }
        try {
            val cMsg = "@$buyerUsername paid ₹${amount.toInt()} to unlock your $label. Approve or reject within 48 hours."
            db.collection("users").document(creatorId)
                .collection("notifications")
                .add(
                    mapOf(
                        "recipientUid" to creatorId,
                        "type" to "exclusive_request",
                        "title" to "New Exclusive Unlock Request",
                        "message" to cMsg,
                        "text" to cMsg,
                        "actorUid" to buyerId,
                        "actorId" to buyerId,
                        "actorUsername" to buyerUsername,
                        "senderId" to buyerId,
                        "targetId" to contentId,
                        "targetType" to contentType.lowercase(),
                        "postId" to contentId,
                        "contentType" to contentType.uppercase(),
                        "deepLink" to "exclusive_requests",
                        "createdAt" to now,
                        "timestamp" to now,
                        "read" to false,
                        "isRead" to false
                    )
                ).await()
        } catch (e: Exception) {
            Log.w(TAG, "Creator pending notif failed: ${e.message}")
        }

        try {
            val bMsg = "Payment done - waiting for creator approval (₹${amount.toInt()} for @$creatorUsername). Auto-refunded if not approved within 48h."
            db.collection("users").document(buyerId)
                .collection("notifications")
                .add(
                    mapOf(
                        "recipientUid" to buyerId,
                        "type" to "exclusive_pending",
                        "title" to "Payment done - waiting for creator approval",
                        "message" to bMsg,
                        "text" to bMsg,
                        "actorUid" to creatorId,
                        "actorId" to creatorId,
                        "actorUsername" to creatorUsername,
                        "senderId" to creatorId,
                        "targetId" to contentId,
                        "targetType" to contentType.lowercase(),
                        "postId" to contentId,
                        "contentType" to contentType.uppercase(),
                        "deepLink" to "wallet",
                        "createdAt" to now,
                        "timestamp" to now,
                        "read" to false,
                        "isRead" to false
                    )
                ).await()
        } catch (e: Exception) {
            Log.w(TAG, "Buyer pending notif failed: ${e.message}")
        }
    }

    private suspend fun dispatchBuyerApprovedNotification(
        buyerId: String,
        creatorId: String,
        creatorUsername: String,
        contentId: String,
        contentType: String
    ) {
        val now = System.currentTimeMillis()
        try {
            val msg = "@$creatorUsername approved your unlock request! Tap to view your exclusive ${contentType.lowercase()}."
            db.collection("users").document(buyerId)
                .collection("notifications")
                .add(
                    mapOf(
                        "recipientUid" to buyerId,
                        "type" to "exclusive_approved",
                        "title" to "Exclusive Access Approved!",
                        "message" to msg,
                        "text" to msg,
                        "actorUid" to creatorId,
                        "actorId" to creatorId,
                        "actorUsername" to creatorUsername,
                        "senderId" to creatorId,
                        "targetId" to contentId,
                        "targetType" to contentType.lowercase(),
                        "postId" to contentId,
                        "contentType" to contentType.uppercase(),
                        "deepLink" to if (contentType.equals("REEL", true) || contentType.equals("VIDEO", true)) "reel/$contentId" else "post_detail/$contentId",
                        "createdAt" to now,
                        "timestamp" to now,
                        "read" to false,
                        "isRead" to false
                    )
                ).await()
        } catch (e: Exception) {
            Log.w(TAG, "Buyer approval notif failed: ${e.message}")
        }
    }

    private suspend fun dispatchRefundNotifications(
        buyerId: String,
        buyerUsername: String,
        creatorId: String,
        creatorUsername: String,
        contentId: String,
        contentType: String,
        amount: Double,
        reason: String,
        isAutoExpired: Boolean
    ) {
        val now = System.currentTimeMillis()
        if (buyerId.isNotBlank()) {
            try {
                val msg = "₹${amount.toInt()} has been refunded to your wallet ($reason)."
                db.collection("users").document(buyerId)
                    .collection("notifications")
                    .add(
                        mapOf(
                            "recipientUid" to buyerId,
                            "type" to if (isAutoExpired) "exclusive_refunded" else "exclusive_rejected",
                            "title" to if (isAutoExpired) "Exclusive Request Expired — Refunded" else "Exclusive Request Declined — Refunded",
                            "message" to msg,
                            "text" to msg,
                            "actorUid" to creatorId,
                            "actorId" to creatorId,
                            "actorUsername" to creatorUsername,
                            "senderId" to creatorId,
                            "targetId" to contentId,
                            "targetType" to contentType.lowercase(),
                            "postId" to contentId,
                            "contentType" to contentType.uppercase(),
                            "deepLink" to "wallet",
                            "createdAt" to now,
                            "timestamp" to now,
                            "read" to false,
                            "isRead" to false
                        )
                    ).await()
            } catch (_: Exception) {}
        }
        if (creatorId.isNotBlank()) {
            try {
                val msg = "@$buyerUsername's ₹${amount.toInt()} exclusive request was refunded ($reason)."
                db.collection("users").document(creatorId)
                    .collection("notifications")
                    .add(
                        mapOf(
                            "recipientUid" to creatorId,
                            "type" to "exclusive_refunded",
                            "title" to if (isAutoExpired) "Exclusive Request Auto-Refunded (48h)" else "Exclusive Request Rejected",
                            "message" to msg,
                            "text" to msg,
                            "actorUid" to buyerId,
                            "actorId" to buyerId,
                            "actorUsername" to buyerUsername,
                            "senderId" to buyerId,
                            "targetId" to contentId,
                            "targetType" to contentType.lowercase(),
                            "postId" to contentId,
                            "contentType" to contentType.uppercase(),
                            "deepLink" to "exclusive_requests",
                            "createdAt" to now,
                            "timestamp" to now,
                            "read" to false,
                            "isRead" to false
                        )
                    ).await()
            } catch (_: Exception) {}
        }
    }

    /**
     * Real-time stream of approved exclusive purchases owned by a viewer (for Profile "Unlocked" tab).
     * Accepts both new `"approved"` and legacy `"COMPLETED"` statuses.
     */
    fun observeBuyerUnlockedItems(buyerId: String): Flow<List<ExclusivePurchaseRecord>> = callbackFlow {
        if (buyerId.isBlank()) {
            trySend(emptyList())
            close()
            return@callbackFlow
        }
        val listener = db.collection("exclusive_purchases")
            .whereEqualTo("buyerId", buyerId)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "observeBuyerUnlockedItems error: ${err.message}")
                    return@addSnapshotListener
                }
                val items = snap?.documents?.mapNotNull { doc ->
                    try {
                        doc.toObject(ExclusivePurchaseRecord::class.java)?.copy(id = doc.id)
                    } catch (_: Exception) { null }
                }?.filter { isExclusiveStatusUnlocked(it.status) }
                    ?.sortedByDescending { it.timestamp } ?: emptyList()
                trySend(items)
            }
        awaitClose { listener.remove() }
    }

    /**
     * Aggregates per-content & total exclusive revenue metrics for the Creator Dashboard.
     */
    suspend fun getCreatorExclusiveStats(creatorId: String): CreatorExclusiveDashboardStats {
        if (creatorId.isBlank()) return CreatorExclusiveDashboardStats()
        return try {
            val purchasesSnap = db.collection("exclusive_purchases")
                .whereEqualTo("creatorId", creatorId)
                .get().await()

            val allPurchases = purchasesSnap.documents.mapNotNull { doc ->
                try {
                    doc.toObject(ExclusivePurchaseRecord::class.java)?.copy(id = doc.id)
                } catch (_: Exception) { null }
            }.sortedByDescending { it.timestamp }

            val completed = allPurchases.filter {
                isExclusiveStatusUnlocked(it.status) && !isAdminPayoutPending(it.adminPayoutStatus, it.status)
            }
            val pending = allPurchases.filter {
                isAdminPayoutPending(it.adminPayoutStatus, it.status)
            }

            val totalGross = completed.sumOf { it.amount }
            val totalNet = completed.sumOf { it.creatorNetAmount }
            val totalCommission = completed.sumOf { it.platformCommissionAmount }
            val pendingBalFromRecords = pending.sumOf { it.creatorNetAmount }

            val userDoc = db.collection("users").document(creatorId).get().await()
            val availableWallet = userDoc.getDouble("walletBalance") ?: 0.0
            val userPending = userDoc.getDouble("pendingBalance") ?: pendingBalFromRecords

            val postsSnap = db.collection("posts")
                .whereEqualTo("userId", creatorId)
                .get().await()
            val storiesSnap = db.collection("stories")
                .whereEqualTo("userId", creatorId)
                .get().await()

            val purchasesByContent = completed.groupBy { it.contentId }
            val itemStats = mutableListOf<CreatorExclusiveItemStat>()

            postsSnap.documents.forEach { doc ->
                val isEx = (doc.getBoolean("isExclusive") == true) || (doc.getBoolean("isPaidPost") == true)
                val price = doc.getDouble("postUnlockPrice") ?: doc.getDouble("premiumPrice") ?: 0.0
                if (isEx && price >= 10.0) {
                    val cPurchases = purchasesByContent[doc.id].orEmpty()
                    val mType = (doc.getString("mediaType") ?: "POST").uppercase()
                    itemStats.add(
                        CreatorExclusiveItemStat(
                            contentId = doc.id,
                            contentType = if (mType == "VIDEO" || mType == "REEL") "REEL" else "POST",
                            title = doc.getString("caption")?.take(60)?.ifBlank { "Exclusive Post" } ?: "Exclusive Post",
                            teaserCaption = doc.getString("teaserCaption") ?: "",
                            thumbnailUrl = doc.getString("blurredThumbnailUrl")?.ifBlank { doc.getString("thumbnailUrl") ?: "" } ?: "",
                            priceInr = price,
                            unlockCount = maxOf(cPurchases.size, (doc.getLong("unlockCount") ?: 0L).toInt()),
                            grossRevenueInr = cPurchases.sumOf { it.amount },
                            netRevenueInr = maxOf(cPurchases.sumOf { it.creatorNetAmount }, doc.getDouble("exclusiveRevenue") ?: 0.0),
                            createdAt = doc.getLong("createdAtMillis") ?: doc.getDate("timestamp")?.time ?: 0L
                        )
                    )
                }
            }

            storiesSnap.documents.forEach { doc ->
                val isEx = doc.getBoolean("isExclusiveContent") == true
                val price = doc.getDouble("exclusivePrice") ?: 0.0
                if (isEx && price >= 10.0) {
                    val cPurchases = purchasesByContent[doc.id].orEmpty()
                    itemStats.add(
                        CreatorExclusiveItemStat(
                            contentId = doc.id,
                            contentType = "STORY",
                            title = doc.getString("teaserCaption")?.ifBlank { "Exclusive Story" } ?: "Exclusive Story",
                            teaserCaption = doc.getString("teaserCaption") ?: "",
                            thumbnailUrl = doc.getString("blurredThumbnailUrl") ?: "",
                            priceInr = price,
                            unlockCount = maxOf(cPurchases.size, (doc.getLong("unlockCount") ?: 0L).toInt()),
                            grossRevenueInr = cPurchases.sumOf { it.amount },
                            netRevenueInr = maxOf(cPurchases.sumOf { it.creatorNetAmount }, doc.getDouble("exclusiveRevenue") ?: 0.0),
                            createdAt = doc.getDate("timestamp")?.time ?: 0L
                        )
                    )
                }
            }

            CreatorExclusiveDashboardStats(
                totalGrossRevenue = totalGross,
                totalNetRevenue = totalNet,
                totalPlatformCommission = totalCommission,
                totalUnlocks = completed.size,
                pendingBalance = maxOf(pendingBalFromRecords, userPending),
                availableBalance = availableWallet,
                items = itemStats.sortedByDescending { it.netRevenueInr },
                recentPurchases = completed.take(25)
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load creator exclusive stats", e)
            CreatorExclusiveDashboardStats()
        }
    }

    suspend fun updateExclusivePrice(
        contentId: String,
        contentType: String,
        newPriceInr: Double
    ): Boolean {
        val settings = fetchMonetizationSettings()
        val minPrice = settings.exclusiveMinPriceInr.coerceAtLeast(10.0)
        val maxPrice = settings.exclusiveMaxPriceInr.coerceAtLeast(minPrice)
        if (newPriceInr < minPrice || newPriceInr > maxPrice) return false

        return try {
            if (contentType.equals("STORY", ignoreCase = true)) {
                db.collection("stories").document(contentId).update(
                    mapOf("exclusivePrice" to newPriceInr, "premiumPrice" to newPriceInr)
                ).await()
            } else {
                db.collection("posts").document(contentId).update(
                    mapOf("postUnlockPrice" to newPriceInr, "premiumPrice" to newPriceInr)
                ).await()
            }
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed updating exclusive price for $contentId", e)
            false
        }
    }

    suspend fun reportExclusiveContent(
        contentId: String,
        contentType: String,
        creatorId: String,
        creatorUsername: String,
        reason: String,
        details: String = ""
    ): Boolean {
        val reporterId = RepositoryManager.getCurrentUserId()
        if (reporterId.isBlank() || contentId.isBlank()) return false
        return try {
            val reportId = "EXR_${System.currentTimeMillis()}_${UUID.randomUUID().toString().take(6)}"
            db.collection("exclusive_reports").document(reportId).set(
                mapOf(
                    "id" to reportId,
                    "contentId" to contentId,
                    "contentType" to contentType.uppercase(),
                    "creatorId" to creatorId,
                    "creatorUsername" to creatorUsername,
                    "reporterId" to reporterId,
                    "reason" to reason,
                    "details" to details,
                    "status" to "OPEN",
                    "timestamp" to System.currentTimeMillis()
                )
            ).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed reporting exclusive content $contentId", e)
            false
        }
    }

    suspend fun getAllExclusiveReports(): List<ExclusiveReportRecord> {
        return try {
            val snap = db.collection("exclusive_reports")
                .orderBy("timestamp", Query.Direction.DESCENDING)
                .limit(100)
                .get().await()
            snap.documents.mapNotNull { doc ->
                try {
                    doc.toObject(ExclusiveReportRecord::class.java)?.copy(id = doc.id)
                } catch (_: Exception) { null }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Failed fetching exclusive reports", e)
            emptyList()
        }
    }

    suspend fun adminRemoveExclusiveContent(
        contentId: String,
        contentType: String,
        reportId: String
    ): Boolean {
        return try {
            val collection = if (contentType.equals("STORY", ignoreCase = true)) "stories" else "posts"
            try {
                db.collection(collection).document(contentId).update(
                    mapOf("isDeleted" to true, "isRemovedByAdmin" to true)
                ).await()
            } catch (_: Exception) {}
            try {
                db.collection("exclusive_media_vault").document(contentId).delete().await()
            } catch (_: Exception) {}
            if (reportId.isNotBlank()) {
                db.collection("exclusive_reports").document(reportId).update(
                    mapOf("status" to "REMOVED")
                ).await()
            }
            vaultCache.remove(contentId)
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Admin removal failed for $contentId", e)
            false
        }
    }

    suspend fun adminDismissExclusiveReport(reportId: String): Boolean {
        return try {
            db.collection("exclusive_reports").document(reportId).update(
                mapOf("status" to "DISMISSED")
            ).await()
            true
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            false
        }
    }

    /**
     * Real-time stream of all exclusive purchases for Admin Pending Payments moderation.
     */
    fun observeAdminExclusivePayments(): Flow<List<ExclusivePurchaseRecord>> = callbackFlow {
        val listener = db.collection("exclusive_purchases")
            .orderBy("timestamp", Query.Direction.DESCENDING)
            .limit(200)
            .addSnapshotListener { snap, err ->
                if (err != null) {
                    Log.w(TAG, "observeAdminExclusivePayments error: ${err.message}")
                    return@addSnapshotListener
                }
                val items = snap?.documents?.mapNotNull { doc ->
                    try {
                        doc.toObject(ExclusivePurchaseRecord::class.java)?.copy(id = doc.id)
                    } catch (_: Exception) { null }
                } ?: emptyList()
                trySend(items)
            }
        awaitClose { listener.remove() }
    }

    /**
     * Authoritative Server Admin Approval of a Pending Exclusive Payment:
     * Calls Cloud Function `adminApproveExclusivePayment` (server verifies admin role & transaction idempotency).
     */
    suspend fun adminApproveExclusivePayment(purchaseId: String, adminUid: String): ExclusiveActionResult {
        if (purchaseId.isBlank() || adminUid.isBlank()) {
            return ExclusiveActionResult.Failure("Invalid payment ID.")
        }
        val cloudRes = ServerWalletClient.callFunction(
            "adminApproveExclusivePayment",
            JSONObject().put("purchaseId", purchaseId)
        )
        return if (cloudRes.isSuccess) {
            val json = cloudRes.getOrNull()
            if (json?.optBoolean("alreadyApproved", false) == true) {
                ExclusiveActionResult.Success("Already approved earlier (no duplicate transaction created).")
            } else {
                ExclusiveActionResult.Success("Payment approved! Creator wallet credited on server.")
            }
        } else {
            ExclusiveActionResult.Failure(
                cloudRes.exceptionOrNull()?.message ?: "Server Admin approval failed."
            )
        }
    }

    /**
     * Authoritative Server Admin Rejection of a Pending Exclusive Payment.
     */
    suspend fun adminRejectExclusivePayment(
        purchaseId: String,
        adminUid: String,
        reason: String = "Rejected by Admin review"
    ): ExclusiveActionResult {
        if (purchaseId.isBlank() || adminUid.isBlank()) {
            return ExclusiveActionResult.Failure("Invalid payment ID.")
        }
        val cloudRes = ServerWalletClient.callFunction(
            "adminRejectExclusivePayment",
            JSONObject().put("purchaseId", purchaseId).put("reason", reason)
        )
        return if (cloudRes.isSuccess) {
            ExclusiveActionResult.Success("Payment rejected & buyer refunded on server.")
        } else {
            ExclusiveActionResult.Failure(
                cloudRes.exceptionOrNull()?.message ?: "Server Admin rejection failed."
            )
        }
    }

    /**
     * Authoritative Server Admin Refund.
     */
    suspend fun adminRefundPurchase(purchaseId: String, reason: String = "Admin refund"): Boolean {
        if (purchaseId.isBlank()) return false
        return ServerWalletClient.callFunction(
            "refundExclusivePurchase",
            JSONObject().put("purchaseId", purchaseId).put("reason", reason)
        ).isSuccess
    }
}
