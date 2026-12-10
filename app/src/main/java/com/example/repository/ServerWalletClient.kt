package com.example.repository

import com.example.BuildConfig
import com.google.firebase.auth.FirebaseAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.TimeUnit

data class BalanceAnomalyRecord(
    val userId: String = "",
    val username: String = "User",
    val email: String = "",
    val userWalletBalance: Double = 0.0,
    val walletAvailableBalance: Double? = null,
    val userCoins: Long = 0L,
    val walletCoins: Long? = null,
    val reasons: List<String> = emptyList()
)

data class BalanceAnomalyScanResult(
    val scannedUsers: Int = 0,
    val anomalies: List<BalanceAnomalyRecord> = emptyList(),
    val modifiedAutomatically: Boolean = false
)

data class SpinWheelServerResult(
    val segmentIndex: Int,
    val wonCoins: Int,
    val newCoins: Long,
    val transactionId: String
)

class CloudFunctionNotDeployedException(
    val functionName: String,
    message: String
) : IllegalStateException(message)

/**
 * Authoritative Server Client for all Wallet, Payment, Spin, Gift, Referral, and Admin mutations.
 * Normal clients NEVER write balances; when Cloud Functions return HTTP 404 (undeployed / Spark plan),
 * verified Admin actions fall back to atomic, idempotent Firestore transactions via AdminFirestoreBridge.
 */
object ServerWalletClient {

    private val httpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()
    }

    fun newTransactionId(prefix: String): String =
        "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(10).uppercase()}"

    private fun resolveBaseUrl(): String {
        val configured = try {
            BuildConfig.CLOUD_FUNCTIONS_BASE_URL.trim().trimEnd('/')
        } catch (_: Throwable) {
            ""
        }
        return configured.ifBlank { "https://us-central1-socialindia-2cdf0.cloudfunctions.net" }
    }

    suspend fun callFunction(
        functionName: String,
        payload: JSONObject = JSONObject()
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val token = FirebaseAuth.getInstance().currentUser?.getIdToken(false)?.await()?.token
                ?: return@withContext Result.failure(IllegalStateException("Authentication required. Please sign in."))
            val body = JSONObject().apply { put("data", payload) }
                .toString()
                .toRequestBody("application/json; charset=utf-8".toMediaType())
            val req = Request.Builder()
                .url("${resolveBaseUrl()}/$functionName")
                .addHeader("Authorization", "Bearer $token")
                .addHeader("Content-Type", "application/json")
                .post(body)
                .build()

            httpClient.newCall(req).execute().use { resp ->
                val raw = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    val serverMsg = parseFirebaseErrorMessage(resp.code, raw)
                    val err = if (resp.code == 404) {
                        CloudFunctionNotDeployedException(functionName, serverMsg)
                    } else {
                        IllegalStateException(serverMsg)
                    }
                    return@withContext Result.failure(err)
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

    private fun parseFirebaseErrorMessage(code: Int, raw: String): String {
        if (code == 404) {
            return "Server endpoint unavailable (404). Deploy Firebase Cloud Functions to enable this action."
        }
        return try {
            val json = JSONObject(raw)
            val errObj = json.optJSONObject("error")
            val msg = errObj?.optString("message").orEmpty().ifBlank { json.optString("message") }
            msg.ifBlank { "Server error ($code)" }
        } catch (_: Exception) {
            if (raw.isNotBlank()) raw.take(180) else "Server error ($code)"
        }
    }

    suspend fun convertCurrency(
        mode: String,
        coinsAmount: Long = 0L,
        inrAmount: Double = 0.0,
        transactionId: String = newTransactionId("CONV")
    ): Result<JSONObject> {
        if (mode == "COINS_TO_INR" && coinsAmount <= 0L) {
            return Result.failure(IllegalArgumentException("Coins amount must be > 0"))
        }
        if (mode == "INR_TO_COINS" && inrAmount <= 0.0) {
            return Result.failure(IllegalArgumentException("INR amount must be > 0"))
        }
        val payload = JSONObject().apply {
            put("mode", mode)
            put("coinsAmount", coinsAmount)
            put("inrAmount", inrAmount)
            put("transactionId", transactionId)
        }
        return callFunction("walletConvertCurrency", payload)
    }

    suspend fun requestWithdrawal(
        amount: Double,
        payoutMethod: String,
        upiId: String = "",
        bankName: String = "",
        accountNumber: String = "",
        ifscCode: String = "",
        accountHolderName: String = "",
        transactionId: String = newTransactionId("WDR")
    ): Result<JSONObject> {
        if (!amount.isFinite() || amount <= 0.0) {
            return Result.failure(IllegalArgumentException("Withdrawal amount must be > 0"))
        }
        val payload = JSONObject().apply {
            put("amount", amount)
            put("payoutMethod", payoutMethod)
            put("upiId", upiId)
            put("bankName", bankName)
            put("accountNumber", accountNumber)
            put("ifscCode", ifscCode)
            put("accountHolderName", accountHolderName)
            put("transactionId", transactionId)
        }
        val cloudRes = callFunction("requestWithdrawal", payload)
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.submitPendingWithdrawalFallback(
                amount = amount,
                payoutMethod = payoutMethod,
                upiId = upiId,
                bankName = bankName,
                accountNumber = accountNumber,
                ifscCode = ifscCode,
                accountHolderName = accountHolderName,
                transactionId = transactionId
            )
        }
        return cloudRes
    }

    suspend fun adminProcessWithdrawal(
        withdrawalId: String,
        status: String,
        remarks: String = "",
        utrReference: String = "",
        refundToWallet: Boolean = true
    ): Result<JSONObject> {
        val payload = JSONObject().apply {
            put("withdrawalId", withdrawalId)
            put("status", status)
            put("remarks", remarks)
            put("utrReference", utrReference)
            put("refundToWallet", refundToWallet)
        }
        val cloudRes = callFunction("adminProcessWithdrawal", payload)
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminProcessWithdrawal(
                withdrawalId = withdrawalId,
                status = status,
                remarks = remarks,
                utrReference = utrReference,
                refundToWallet = refundToWallet
            )
        }
        return cloudRes
    }

    suspend fun spinWheel(): Result<SpinWheelServerResult> {
        return callFunction("spinWheel", JSONObject()).mapCatching { json ->
            SpinWheelServerResult(
                segmentIndex = json.optInt("segmentIndex", 0),
                wonCoins = json.optInt("wonCoins", 0),
                newCoins = json.optLong("newCoins", 0L),
                transactionId = json.optString("transactionId", "")
            )
        }
    }

    suspend fun adminSetSpinEnabled(enabled: Boolean): Result<Boolean> {
        val cloudRes = callFunction("adminSetSpinEnabled", JSONObject().put("enabled", enabled))
            .map { it.optBoolean("enabled", enabled) }
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminSetSpinEnabled(enabled)
        }
        return cloudRes
    }

    suspend fun claimDailyCheckIn(): Result<Pair<Int, Int>> {
        return callFunction("claimDailyCheckIn", JSONObject()).map { json ->
            json.optInt("day", 1) to json.optInt("coins", 0)
        }
    }

    suspend fun sendGiftOrTip(
        creatorId: String,
        coins: Int,
        giftId: String,
        giftName: String,
        emoji: String,
        sticker3dUrl: String = "",
        contentId: String = "",
        liveId: String = "",
        contentType: String = "POST",
        transactionId: String = newTransactionId("GIFT")
    ): Result<Double> {
        if (coins <= 0) return Result.failure(IllegalArgumentException("Gift coins must be > 0"))
        val payload = JSONObject().apply {
            put("creatorId", creatorId)
            put("coins", coins)
            put("giftId", giftId)
            put("giftName", giftName)
            put("emoji", emoji)
            put("sticker3dUrl", sticker3dUrl)
            put("contentId", contentId)
            put("liveId", liveId)
            put("contentType", contentType)
            put("transactionId", transactionId)
        }
        return callFunction("sendGiftOrTip", payload).map { it.optDouble("newBalance", 0.0) }
    }

    suspend fun redeemReferralCode(code: String): Result<String> {
        return callFunction("redeemReferralCode", JSONObject().put("code", code))
            .map { it.optString("message", "Referral code redeemed!") }
    }

    suspend fun claimReferralMilestone(requiredInvites: Int): Result<Long> {
        return callFunction("claimReferralMilestone", JSONObject().put("requiredInvites", requiredInvites))
            .map { it.optLong("bonusCoins", 0L) }
    }

    suspend fun claimLeaderboardBonus(rank: Int): Result<Int> {
        return callFunction("claimLeaderboardBonus", JSONObject().put("rank", rank))
            .map { it.optInt("bonus", 0) }
    }

    suspend fun purchaseCosmetic(
        itemId: String,
        transactionId: String = newTransactionId("COS")
    ): Result<Unit> {
        val payload = JSONObject().apply {
            put("itemId", itemId)
            put("transactionId", transactionId)
        }
        return callFunction("purchaseCosmetic", payload).map { }
    }

    suspend fun dropLuckyBox(
        title: String,
        totalCoins: Int,
        maxClaimants: Int,
        transactionId: String = newTransactionId("BOX")
    ): Result<String> {
        if (totalCoins < 20) return Result.failure(IllegalArgumentException("Minimum 20 coins required"))
        val payload = JSONObject().apply {
            put("title", title)
            put("totalCoins", totalCoins)
            put("maxClaimants", maxClaimants)
            put("transactionId", transactionId)
        }
        return callFunction("dropLuckyBox", payload).map { it.optString("boxId", "") }
    }

    suspend fun claimLuckyBox(boxId: String): Result<Int> {
        return callFunction("claimLuckyBox", JSONObject().put("boxId", boxId))
            .map { it.optInt("claimedAmount", 0) }
    }

    suspend fun adminAdjustWallet(
        userId: String,
        isCredit: Boolean,
        amountInr: Double,
        coinsDelta: Long,
        reason: String,
        transactionId: String = newTransactionId("ADM_ADJ"),
        clampFloorZero: Boolean = false
    ): Result<JSONObject> {
        if (amountInr < 0.0 || !amountInr.isFinite() || coinsDelta < 0L || (amountInr <= 0.0 && coinsDelta <= 0L)) {
            return Result.failure(IllegalArgumentException("Enter a valid positive amount or coins > 0"))
        }
        val payload = JSONObject().apply {
            put("userId", userId)
            put("isCredit", isCredit)
            put("amountInr", amountInr)
            put("coinsDelta", coinsDelta)
            put("reason", reason)
            put("transactionId", transactionId)
        }
        val cloudRes = callFunction("adminAdjustWallet", payload)
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminAdjustWallet(
                userId = userId,
                isCredit = isCredit,
                amountInr = amountInr,
                coinsDelta = coinsDelta,
                reason = reason,
                transactionId = transactionId,
                clampFloorZero = clampFloorZero
            )
        }
        return cloudRes
    }

    suspend fun adminToggleWalletLock(
        userId: String,
        lock: Boolean,
        reason: String
    ): Result<JSONObject> {
        val payload = JSONObject().apply {
            put("userId", userId)
            put("lock", lock)
            put("reason", reason)
        }
        val cloudRes = callFunction("adminToggleWalletLock", payload)
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminToggleWalletLock(userId, lock, reason)
        }
        return cloudRes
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
    ): Result<JSONObject> {
        if (!amountRupees.isFinite() || amountRupees <= 0.0) {
            return Result.failure(IllegalArgumentException("Deposit amount must be > 0"))
        }
        val payload = JSONObject().apply {
            put("orderId", orderId)
            put("depositId", depositId)
            put("userId", userId)
            put("amountRupees", amountRupees)
            put("productType", productType)
            put("utrNumber", utrNumber)
            put("creatorId", creatorId)
            put("contentId", contentId)
        }
        val cloudRes = callFunction("adminApproveDepositOrder", payload)
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminApproveDepositOrder(
                orderId = orderId,
                depositId = depositId,
                userId = userId,
                amountRupees = amountRupees,
                productType = productType,
                utrNumber = utrNumber,
                creatorId = creatorId,
                contentId = contentId
            )
        }
        return cloudRes
    }

    suspend fun adminRejectDepositOrder(
        orderId: String,
        depositId: String,
        utrNumber: String,
        reason: String = "Rejected by Admin review"
    ): Result<JSONObject> {
        val payload = JSONObject().apply {
            put("orderId", orderId)
            put("depositId", depositId)
            put("utrNumber", utrNumber)
            put("reason", reason)
        }
        val cloudRes = callFunction("adminRejectDepositOrder", payload)
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminRejectDepositOrder(orderId, depositId, utrNumber, reason)
        }
        return cloudRes
    }

    suspend fun adminApproveExclusivePayment(purchaseId: String): Result<JSONObject> {
        val cloudRes = callFunction("adminApproveExclusivePayment", JSONObject().put("purchaseId", purchaseId))
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminApproveExclusivePayment(purchaseId)
        }
        return cloudRes
    }

    suspend fun adminRejectExclusivePayment(purchaseId: String, reason: String): Result<JSONObject> {
        val cloudRes = callFunction(
            "adminRejectExclusivePayment",
            JSONObject().put("purchaseId", purchaseId).put("reason", reason)
        )
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminRejectExclusivePayment(purchaseId, reason)
        }
        return cloudRes
    }

    suspend fun adminSetUserRole(userId: String, isAdmin: Boolean): Result<JSONObject> {
        val payload = JSONObject().apply {
            put("userId", userId)
            put("isAdmin", isAdmin)
        }
        val cloudRes = callFunction("adminSetUserRole", payload)
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminSetUserRole(userId, isAdmin)
        }
        return cloudRes
    }

    suspend fun adminScanWrongBalances(): Result<BalanceAnomalyScanResult> {
        val cloudRes = callFunction("adminScanWrongBalances", JSONObject())
        if (cloudRes.exceptionOrNull() is CloudFunctionNotDeployedException) {
            return AdminFirestoreBridge.adminScanWrongBalances()
        }
        return cloudRes.map { json ->
            val arr = json.optJSONArray("anomalies") ?: JSONArray()
            val list = mutableListOf<BalanceAnomalyRecord>()
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val reasonsArr = obj.optJSONArray("reasons") ?: JSONArray()
                val reasons = mutableListOf<String>()
                for (j in 0 until reasonsArr.length()) {
                    reasons.add(reasonsArr.optString(j))
                }
                val hasWInr = obj.has("walletAvailableBalance") && !obj.isNull("walletAvailableBalance")
                val hasWCoins = obj.has("walletCoins") && !obj.isNull("walletCoins")
                list.add(
                    BalanceAnomalyRecord(
                        userId = obj.optString("userId"),
                        username = obj.optString("username", "User"),
                        email = obj.optString("email"),
                        userWalletBalance = obj.optDouble("userWalletBalance", 0.0),
                        walletAvailableBalance = if (hasWInr) obj.optDouble("walletAvailableBalance", 0.0) else null,
                        userCoins = obj.optLong("userCoins", 0L),
                        walletCoins = if (hasWCoins) obj.optLong("walletCoins", 0L) else null,
                        reasons = reasons
                    )
                )
            }
            BalanceAnomalyScanResult(
                scannedUsers = json.optInt("scannedUsers", 0),
                anomalies = list,
                modifiedAutomatically = json.optBoolean("modifiedAutomatically", false)
            )
        }
    }
}
