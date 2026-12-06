package com.example.payments

import android.net.Uri
import com.example.model.PaymentOrder
import com.example.utils.UpiPaymentManager
import java.util.Locale
import java.util.UUID

/**
 * In-house payment channels supported by the Social India Pay software gateway.
 */
enum class SocialIndiaPayChannel(val providerId: String, val displayName: String) {
    SOCIAL_INDIA_PAY("SOCIAL_INDIA_PAY", "Social India Pay"),
    DIRECT_UPI("DIRECT_UPI", "Direct NPCI UPI"),
    WALLET("WALLET", "Social India Wallet")
}

/**
 * Canonical branding and provider constants for Social India Pay.
 */
object SocialIndiaPayConfig {
    const val PROVIDER_SOCIAL_INDIA_PAY = "SOCIAL_INDIA_PAY"
    const val PROVIDER_DIRECT_UPI = "DIRECT_UPI"
    const val PROVIDER_WALLET = "WALLET"
    const val PROVIDER_SANDBOX = "SANDBOX"

    const val GATEWAY_DISPLAY_NAME = "Social India Pay"
    const val GATEWAY_SUBTITLE = "Encrypted On-Device Checkout"
    const val GATEWAY_ADMIN_LABEL = "Social India Pay (In-House UPI Gateway)"
}

/**
 * Parsed Payment Response data from Payment Provider
 */
data class PaymentResponseData(
    val status: String, // SUCCESS, FAILURE, SUBMITTED, CANCELLED
    val responseCode: String,
    val txnId: String,
    val approvalRefNo: String,
    val txnRef: String,
    val rawString: String
) {
    val isAuthoritativeSuccess: Boolean
        get() = status.equals("SUCCESS", ignoreCase = true) || responseCode == "00"
}

/**
 * Payment Provider Abstraction
 */
interface PaymentProvider {
    val providerId: String

    fun buildPaymentUri(order: PaymentOrder): Uri
    fun parseResponse(rawResponse: String): PaymentResponseData
}

/**
 * Shared NPCI deep-link URI builder and response parser used by Social India Pay and Direct UPI.
 */
private object NpciUpiCodec {
    fun buildUpiUri(order: PaymentOrder): Uri {
        val upiId = order.upiIdUsed.ifBlank { UpiPaymentManager.getAdminUpiId() }
        val payeeName = UpiPaymentManager.getPayeeName()
        val formattedAmount = String.format(Locale.US, "%.2f", order.amountRupees)
        val note = order.targetTitle.ifBlank {
            "Social India - ${order.productType.replace("_", " ")}"
        }
        val cleanTr = order.orderId.replace("[^a-zA-Z0-9]".toRegex(), "")

        val builder = Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", upiId)
            .appendQueryParameter("pn", payeeName)
            .appendQueryParameter("am", formattedAmount)
            .appendQueryParameter("cu", order.currency)
            .appendQueryParameter("tn", note)

        if (cleanTr.isNotBlank()) {
            builder.appendQueryParameter("tr", cleanTr)
        }

        return builder.build()
    }

    fun parseUpiResponse(rawResponse: String): PaymentResponseData {
        if (rawResponse.isBlank()) {
            return PaymentResponseData(
                status = "CANCELLED",
                responseCode = "USER_CANCELLED",
                txnId = "",
                approvalRefNo = "",
                txnRef = "",
                rawString = ""
            )
        }

        val map = mutableMapOf<String, String>()
        val pairs = rawResponse.split("&")
        for (pair in pairs) {
            val parts = pair.split("=")
            if (parts.size >= 2) {
                map[parts[0].trim().lowercase(Locale.ROOT)] = parts[1].trim()
            }
        }

        val status = map["status"]?.uppercase(Locale.ROOT) ?: "UNKNOWN"
        val responseCode = map["responsecode"] ?: ""
        val txnId = map["txnid"] ?: map["approvalrefno"] ?: "UPI_${System.currentTimeMillis()}"
        val approvalRefNo = map["approvalrefno"] ?: ""
        val txnRef = map["txnref"] ?: ""

        return PaymentResponseData(
            status = status,
            responseCode = responseCode,
            txnId = txnId,
            approvalRefNo = approvalRefNo,
            txnRef = txnRef,
            rawString = rawResponse
        )
    }
}

/**
 * Primary In-House "Social India Pay" NPCI Software Gateway Provider.
 */
class SocialIndiaPayProvider : PaymentProvider {
    override val providerId: String = SocialIndiaPayConfig.PROVIDER_SOCIAL_INDIA_PAY

    override fun buildPaymentUri(order: PaymentOrder): Uri = NpciUpiCodec.buildUpiUri(order)

    override fun parseResponse(rawResponse: String): PaymentResponseData =
        NpciUpiCodec.parseUpiResponse(rawResponse)
}

/**
 * Direct NPCI UPI Payment Provider (Google Pay, PhonePe, Paytm, BHIM)
 */
class DirectUpiPaymentProvider : PaymentProvider {
    override val providerId: String = SocialIndiaPayConfig.PROVIDER_DIRECT_UPI

    override fun buildPaymentUri(order: PaymentOrder): Uri = NpciUpiCodec.buildUpiUri(order)

    override fun parseResponse(rawResponse: String): PaymentResponseData =
        NpciUpiCodec.parseUpiResponse(rawResponse)
}

/**
 * In-House Social India Wallet Payment Provider
 */
class WalletPaymentProvider : PaymentProvider {
    override val providerId: String = SocialIndiaPayConfig.PROVIDER_WALLET

    override fun buildPaymentUri(order: PaymentOrder): Uri {
        return Uri.Builder()
            .scheme("socialindia")
            .authority("wallet")
            .appendPath("pay")
            .appendQueryParameter("orderId", order.orderId)
            .appendQueryParameter("amount", String.format(Locale.US, "%.2f", order.amountRupees))
            .build()
    }

    override fun parseResponse(rawResponse: String): PaymentResponseData {
        if (rawResponse.isBlank()) {
            return PaymentResponseData(
                status = "CANCELLED",
                responseCode = "USER_CANCELLED",
                txnId = "",
                approvalRefNo = "",
                txnRef = "",
                rawString = ""
            )
        }
        return NpciUpiCodec.parseUpiResponse(rawResponse)
    }
}

/**
 * Sandbox Payment Provider for Automated Testing & Verification
 */
class SandboxPaymentProvider : PaymentProvider {
    override val providerId: String = SocialIndiaPayConfig.PROVIDER_SANDBOX

    override fun buildPaymentUri(order: PaymentOrder): Uri {
        return Uri.parse("sandbox://pay?orderId=${order.orderId}&amount=${order.amountRupees}")
    }

    override fun parseResponse(rawResponse: String): PaymentResponseData {
        return PaymentResponseData(
            status = "SUCCESS",
            responseCode = "00",
            txnId = "SANDBOX_TXN_${UUID.randomUUID().toString().take(8)}",
            approvalRefNo = "REF_SANDBOX_001",
            txnRef = "SANDBOX_REF",
            rawString = rawResponse
        )
    }
}
