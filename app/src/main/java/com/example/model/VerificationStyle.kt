package com.example.model

enum class VerificationStyle(
    val label: String,
    val badge: String
) {
    BLUE("Blue", "socialindia://badge/blue"),
    GOLD("Gold", "socialindia://badge/gold"),
    NONE("Remove verification", "");

    fun updates(): Map<String, Any> = mapOf(
        "isVerified" to (this != NONE),
        "verified" to (this != NONE),
        "blueTick" to (this == BLUE),
        "verificationBadgeUrl" to badge,
        "verificationStatus" to if (this == NONE) "REVOKED" else VerificationStatus.APPROVED,
        "verificationRequested" to false
    )

    companion object {
        fun resolve(verified: Boolean, badge: String?): VerificationStyle {
            if (!verified) return NONE
            return if (badge == GOLD.badge) GOLD else BLUE
        }
    }
}
