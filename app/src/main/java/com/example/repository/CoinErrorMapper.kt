package com.example.repository

import org.json.JSONArray
import org.json.JSONObject

/**
 * Pure Kotlin helper that converts technical Firebase Functions / network exceptions
 * into user-friendly UI messages while keeping technical details in logs only.
 */
object CoinErrorMapper {

    fun classify(
        functionName: String,
        codeName: String?,
        rawMessage: String?,
        isNetworkIssue: Boolean = false
    ): String {
        val code = codeName?.uppercase()?.replace('-', '_').orEmpty()
        val msg = rawMessage.orEmpty().lowercase()

        if (code == "UNAUTHENTICATED" || msg.contains("sign in") || msg.contains("authentication required") || msg.contains("not logged in")) {
            return "Please log in again"
        }

        if (isNetworkIssue || code == "UNAVAILABLE" || code == "DEADLINE_EXCEEDED" ||
            msg.contains("unable to resolve host") || msg.contains("failed to connect") ||
            msg.contains("network") || msg.contains("timeout")
        ) {
            return "No internet connection. Please try again."
        }

        if (code == "FAILED_PRECONDITION" || msg.contains("insufficient")) {
            if (msg.contains("insufficient") || msg.contains("not enough")) {
                return "Not enough coins"
            }
            if (msg.contains("turned off") || msg.contains("disabled")) {
                return "Spin Wheel is currently turned off by Admin."
            }
            if (msg.contains("locked")) {
                return "Your wallet is temporarily locked."
            }
            if (msg.contains("already") || msg.contains("claimed")) {
                return when (functionName) {
                    "claimDailyCheckIn" -> "Already claimed today's daily reward!"
                    "spinWheel" -> "You already used today's free spin!"
                    "claimLuckyBox" -> if (msg.contains("all coins")) {
                        "All coins in this Lucky Box have been claimed!"
                    } else {
                        "You already claimed from this Lucky Box!"
                    }
                    "claimReferralMilestone" -> "Milestone already claimed."
                    "claimLeaderboardBonus" -> "Already claimed this week's reward!"
                    else -> "Already claimed."
                }
            }
            if (msg.contains("minimum")) {
                return rawMessage?.takeIf { it.isNotBlank() && it.length <= 120 }
                    ?: "Minimum coin requirement not met."
            }
        }

        if (code == "PERMISSION_DENIED") {
            return "You don't have permission for this action."
        }

        return when (functionName) {
            "sendGiftOrTip" -> "Could not send the gift, please try again"
            "claimDailyCheckIn" -> "Could not claim daily reward, please try again"
            "spinWheel" -> "Could not spin right now, please try again"
            "dropLuckyBox" -> "Could not drop Lucky Box, please try again"
            "claimLuckyBox" -> "Could not open Lucky Box, please try again"
            "requestWithdrawal" -> "Could not submit withdrawal, please try again"
            "walletConvertCurrency" -> "Could not convert right now, please try again"
            "claimLeaderboardBonus" -> "Could not claim leaderboard bonus, please try again"
            "redeemReferralCode", "claimReferralMilestone" -> "Could not apply referral reward, please try again"
            "purchaseCosmetic" -> "Could not complete purchase, please try again"
            "payExclusiveWithWallet", "createExclusiveRazorpayOrder", "verifyExclusiveRazorpayPayment" ->
                "Could not complete payment, please try again"
            else -> "Something went wrong, please try again"
        }
    }

    fun jsonObjectToMap(obj: JSONObject): Map<String, Any?> {
        val map = LinkedHashMap<String, Any?>()
        val keys = obj.keys()
        while (keys.hasNext()) {
            val k = keys.next()
            map[k] = jsonValueToKotlin(obj.opt(k))
        }
        return map
    }

    fun mapToJsonObject(raw: Any?): JSONObject {
        return when (raw) {
            is JSONObject -> raw
            is Map<*, *> -> JSONObject().apply {
                for ((k, v) in raw) {
                    val key = k?.toString() ?: continue
                    put(key, kotlinValueToJson(v))
                }
            }
            else -> JSONObject()
        }
    }

    private fun jsonValueToKotlin(v: Any?): Any? = when (v) {
        null, JSONObject.NULL -> null
        is JSONObject -> jsonObjectToMap(v)
        is JSONArray -> List(v.length()) { i -> jsonValueToKotlin(v.opt(i)) }
        else -> v
    }

    private fun kotlinValueToJson(v: Any?): Any = when (v) {
        null -> JSONObject.NULL
        is Map<*, *> -> mapToJsonObject(v)
        is Iterable<*> -> JSONArray().apply { v.forEach { put(kotlinValueToJson(it)) } }
        is Array<*> -> JSONArray().apply { v.forEach { put(kotlinValueToJson(it)) } }
        else -> v
    }
}
