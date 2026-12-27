package com.example.ui

import androidx.compose.runtime.*
import com.example.model.RepositoryManager

internal enum class PlusStatus(val summary: String) {
    CHECKING("Checking membership…"),
    UNKNOWN("Membership unavailable • Check your connection"),
    ACTIVE("Active • Your Plus membership is enabled"),
    INACTIVE("Not active • ₹99/month")
}

internal fun plusStatus(data: Map<String, Any>?, now: Long): PlusStatus {
    data ?: return PlusStatus.UNKNOWN
    if (data["subscriptionActive"] == false) return PlusStatus.INACTIVE
    val expiry = data["subscriptionExpiresAt"] ?: data["subscriptionEndDate"]
    val end = when (expiry) {
        null -> null
        is Number -> expiry.toLong()
        is com.google.firebase.Timestamp -> expiry.toDate().time
        else -> return PlusStatus.UNKNOWN
    }
    if (end != null && end <= now) return PlusStatus.INACTIVE
    val tier = (data["subscriptionTier"] as? String)?.trim()?.uppercase()
    val member = tier == "VIP_PRO" || tier == "PRO" || data["isPremium"] == true ||
        data["accountType"] == "VIP_PRO"
    return if (member) PlusStatus.ACTIVE else PlusStatus.INACTIVE
}

@Composable
internal fun rememberPlusStatus(uid: String): PlusStatus {
    var status by remember(uid) { mutableStateOf(PlusStatus.CHECKING) }
    DisposableEffect(uid) {
        if (uid.isBlank()) status = PlusStatus.UNKNOWN
        val registration = if (uid.isBlank()) null else RepositoryManager.firestore
            .collection("users").document(uid)
            .addSnapshotListener(com.google.firebase.firestore.MetadataChanges.INCLUDE) { doc, error ->
                status = if (error != null || doc == null || doc.metadata.isFromCache || doc.metadata.hasPendingWrites())
                    PlusStatus.UNKNOWN else plusStatus(doc.data, System.currentTimeMillis())
            }
        onDispose { registration?.remove() }
    }
    return status
}
