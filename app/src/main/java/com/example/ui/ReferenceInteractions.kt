package com.example.ui

import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.tasks.await
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue

internal fun insertReaction(input: TextFieldValue, reaction: String): TextFieldValue {
    val range = input.selection
    return TextFieldValue(input.text.replaceRange(range.min, range.max, reaction),
        TextRange(range.min + reaction.length))
}

// Rectangles use the unscaled layout bounds. Neither the hover zoom nor the gaps are targets.
internal fun shareHit(point: Offset, viewport: Rect, items: List<Rect?>): Int =
    if (viewport.contains(point)) items.indexOfFirst { it?.contains(point) == true } else -1

internal fun publicShareAllowed(data: Map<String, Any?>?, now: Long): Boolean {
    if (data == null || (data["userId"] as? String).isNullOrBlank()) return false
    if ((data["visibility"] as? String)?.uppercase() != "PUBLIC") return false
    if (data["status"] != null && data["status"].toString().uppercase() !in setOf("PUBLISHED", "ACTIVE", "APPROVED")) return false
    if (data["audience"] != null && data["audience"].toString().uppercase() !in setOf("PUBLIC", "EVERYONE")) return false
    if (data["allowSharing"] == false || data["deletedAt"] != null) return false
    if (data["expiresAt"] != null) {
        val expiry = com.example.utils.coerceTimestampMillis(data["expiresAt"]) ?: return false
        if (expiry <= now) return false
    }
    return listOf("isPrivate", "isArchived", "isRemoved", "isDeleted", "isHidden", "isBanned", "isTrial",
        "isTrialReel", "isExclusive", "isSubscribersOnly", "isExclusivePaid", "isCloseFriends",
        "postOnlyToProfile", "isScheduled").none { data[it] == true }
}


internal suspend fun canSharePublicPost(postId: String, viewer: String, peer: String): Boolean {
    val db = com.example.model.RepositoryManager.firestore
    val source = com.google.firebase.firestore.Source.SERVER
    if (viewer.isBlank() || peer.isBlank() || viewer == peer) return false
    val post = db.collection("posts").document(postId).get(source).await()
    if (!publicShareAllowed(post.data, System.currentTimeMillis())) return false
    val author = post.getString("userId") ?: return false
    val people = setOf(viewer, peer, author)
    for (id in people) {
        val user = db.collection("users").document(id).get(source).await()
        if (!user.exists() || user.get("isBanned") == true || user.get("isDeactivated") == true) return false
        if (id == author && (user.get("isPrivate") == true || user.get("isPrivateAccount") == true)) return false
        for (key in listOf("blockedUsers", "blockedUserIds")) {
            if ((user.get(key) as? List<*>)?.any { it is String && it in people } == true) return false
        }
    }
    return com.example.model.RepositoryManager.getCurrentUserId() == viewer
}
