package com.example.repository

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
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
 * Calls Firebase Cloud Functions directly via the Firebase Functions SDK (region: us-central1)
 * with zero hardcoded relative URLs and maps technical failures to friendly user messages.
 */
object ServerWalletClient {

    private const val TAG = "ServerWalletClient"
    private const val DEFAULT_REGION = "us-central1"
    private const val SERVER_CONFIG_TTL_MS = 120_000L
    private const val DEFAULT_WALLET_SERVER_URL = "https://social-india-wallet-server.onrender.com"

    @Volatile
    private var cachedServerBaseUrl: String = ""
    @Volatile
    private var cachedServerFetchedAtMs: Long = 0L

    fun newTransactionId(prefix: String): String =
        "${prefix}_${System.currentTimeMillis()}_${UUID.randomUUID().toString().replace("-", "").take(10).uppercase()}"

    suspend fun getServerBaseUrl(): String = resolveCustomServerBaseUrl()

    private suspend fun resolveCustomServerBaseUrl(): String {
        val now = System.currentTimeMillis()
        if (cachedServerFetchedAtMs > 0L && now - cachedServerFetchedAtMs < SERVER_CONFIG_TTL_MS) {
            return cachedServerBaseUrl.ifBlank { DEFAULT_WALLET_SERVER_URL }
        }
        return try {
            val doc = FirebaseFirestore.getInstance()
                .collection("app_config")
                .document("wallet_server")
                .get()
                .await()
            val raw = (doc.getString("baseUrl") ?: "").trim().trimEnd('/')
            val valid = if (raw.startsWith("https://")) raw else DEFAULT_WALLET_SERVER_URL
            cachedServerBaseUrl = valid
            cachedServerFetchedAtMs = now
            valid
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            cachedServerBaseUrl.ifBlank { DEFAULT_WALLET_SERVER_URL }
        }
    }

    private fun callCustomHttpsServer(
        baseUrl: String,
        functionName: String,
        idToken: String,
        payload: JSONObject
    ): Result<JSONObject> {
        val endpoint = "$baseUrl/api/$functionName"
        val conn = (URL(endpoint).openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            connectTimeout = 20_000
            readTimeout = 35_000 // Render free tier cold-start safe
            doOutput = true
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Authorization", "Bearer $idToken")
        }
        return try {
            val bodyBytes = JSONObject().put("data", payload).toString().toByteArray(Charsets.UTF_8)
            conn.outputStream.use { it.write(bodyBytes) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            val json = try { if (text.isNotBlank()) JSONObject(text) else JSONObject() } catch (_: Exception) { JSONObject() }
            if (code in 200..299) {
                val dataObj = json.optJSONObject("data") ?: json
                Result.success(dataObj)
            } else {
                val errObj = json.optJSONObject("error")
                val errCode = errObj?.optString("code")?.takeIf { it.isNotBlank() }
                val errMsg = errObj?.optString("message")?.takeIf { it.isNotBlank() } ?: text.take(180)
                Log.w(TAG, "Custom wallet server '$functionName' HTTP $code [$errCode]: $errMsg")
                val friendly = CoinErrorMapper.classify(
                    functionName = functionName,
                    codeName = errCode,
                    rawMessage = errMsg,
                    isNetworkIssue = false
                )
                Result.failure(
                    if (code == 404) CloudFunctionNotDeployedException(functionName, friendly)
                    else IllegalStateException(friendly)
                )
            }
        } catch (e: IOException) {
            Log.w(TAG, "Custom wallet server network error '$functionName': ${e.message}", e)
            Result.failure(
                IllegalStateException(
                    CoinErrorMapper.classify(functionName, "UNAVAILABLE", e.message, isNetworkIssue = true),
                    e
                )
            )
        } finally {
            conn.disconnect()
        }
    }

    suspend fun callFunction(
        functionName: String,
        payload: JSONObject = JSONObject(),
        region: String = DEFAULT_REGION
    ): Result<JSONObject> = withContext(Dispatchers.IO) {
        try {
            val currentUser = FirebaseAuth.getInstance().currentUser
                ?: return@withContext Result.failure(IllegalStateException("Please log in again"))
            val tokenResult = currentUser.getIdToken(false).await()
            val idToken = tokenResult.token.orEmpty()

            // 1. Prefer free HTTPS wallet server configured live in Firestore `app_config/wallet_server`
            val customBaseUrl = resolveCustomServerBaseUrl()
            if (customBaseUrl.isNotBlank() && idToken.isNotBlank()) {
                val firstTry = callCustomHttpsServer(customBaseUrl, functionName, idToken, payload)
                if (firstTry.isSuccess) return@withContext firstTry
                // Retry once with refreshed ID token on auth failure
                val errMsg = firstTry.exceptionOrNull()?.message.orEmpty()
                if (errMsg.contains("log in", ignoreCase = true)) {
                    val freshToken = currentUser.getIdToken(true).await().token.orEmpty()
                    if (freshToken.isNotBlank()) {
                        return@withContext callCustomHttpsServer(customBaseUrl, functionName, freshToken, payload)
                    }
                }
                return@withContext firstTry
            }

            // 2. Fallback to Firebase Cloud Functions SDK (Blaze plan)
            val callable = FirebaseFunctions.getInstance(region)
                .getHttpsCallable(functionName)
                .withTimeout(25L, TimeUnit.SECONDS)

            val dataMap = CoinErrorMapper.jsonObjectToMap(payload)
            val result = try {
                callable.call(dataMap).await()
            } catch (firstErr: FirebaseFunctionsException) {
                if (firstErr.code == FirebaseFunctionsException.Code.UNAUTHENTICATED) {
                    currentUser.getIdToken(true).await()
                    callable.call(dataMap).await()
                } else {
                    throw firstErr
                }
            }
            Result.success(CoinErrorMapper.mapToJsonObject(result.data))
        } catch (e: CancellationException) {
            throw e
        } catch (e: FirebaseFunctionsException) {
            Log.w(
                TAG,
                "Callable '$functionName' ($region) failed [${e.code.name}]: ${e.message} details=${e.details}",
                e
            )
            val friendly = CoinErrorMapper.classify(
                functionName = functionName,
                codeName = e.code.name,
                rawMessage = e.message,
                isNetworkIssue = e.cause is IOException
            )
            val mappedErr = if (e.code == FirebaseFunctionsException.Code.NOT_FOUND) {
                CloudFunctionNotDeployedException(functionName, friendly)
            } else {
                IllegalStateException(friendly, e)
            }
            Result.failure(mappedErr)
        } catch (e: IOException) {
            Log.w(TAG, "Network error calling '$functionName' ($region): ${e.message}", e)
            Result.failure(
                IllegalStateException(
                    CoinErrorMapper.classify(
                        functionName = functionName,
                        codeName = "UNAVAILABLE",
                        rawMessage = e.message,
                        isNetworkIssue = true
                    ),
                    e
                )
            )
        } catch (e: Exception) {
            Log.e(TAG, "Unexpected error calling '$functionName' ($region): ${e.message}", e)
            Result.failure(
                IllegalStateException(
                    CoinErrorMapper.classify(
                        functionName = functionName,
                        codeName = null,
                        rawMessage = e.message,
                        isNetworkIssue = e.cause is IOException
                    ),
                    e
                )
            )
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
        val res = callFunction("sendGiftOrTip", payload).map { it.optDouble("newBalance", 0.0) }
        val err = res.exceptionOrNull()
        if (err is CloudFunctionNotDeployedException) {
            return Result.failure(
                CloudFunctionNotDeployedException(
                    err.functionName,
                    "Gift server not connected yet. Deploy functions/server.js (free) or Cloud Functions and set app_config/wallet_server."
                )
            )
        }
        return res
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
