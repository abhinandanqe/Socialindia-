package com.example.security

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed class VerificationOutcome {
    data class Success(val verificationId: String, val providerReference: String, val securityLevel: String) : VerificationOutcome()
    data class Failure(val reason: String, val canRetry: Boolean) : VerificationOutcome()
    data class ServiceUnavailable(val message: String) : VerificationOutcome()
}

interface IdentityVerificationProvider {
    val providerId: String
    val providerName: String
    fun isServiceConfigured(): Boolean
    suspend fun initiateVerification(uid: String): Result<String>
    suspend fun verifyLivenessAndIdentity(
        verificationId: String,
        uid: String,
        context: Context
    ): VerificationOutcome
}

class SocialIndiaSecureIdentityEngine : IdentityVerificationProvider {
    override val providerId: String = "social_india_secure_engine"
    override val providerName: String = "SocialIndia Enterprise ID Shield"

    // Identity decisions are server-only. Never manufacture a reference from device data.
    override fun isServiceConfigured() = false
    override suspend fun initiateVerification(uid: String): Result<String> =
        Result.failure(IllegalStateException("Identity review requires the secure Studio service"))

    override suspend fun verifyLivenessAndIdentity(
        verificationId: String, uid: String, context: Context
    ): VerificationOutcome = VerificationOutcome.ServiceUnavailable("Use the secure Studio provider")
}
