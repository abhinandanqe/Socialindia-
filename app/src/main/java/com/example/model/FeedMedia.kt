package com.example.model

import com.google.firebase.firestore.DocumentSnapshot
import java.util.Locale

internal fun FirebasePost.withMediaFields(raw: Map<String, Any?>): FirebasePost {
    fun flag(name: String, fallback: Boolean): Boolean = (raw[name] as? Boolean) ?: fallback

    val paid = flag("isPaidPost", isPaidPost)
    val exclusive = flag("isExclusive", isExclusive)
    val subscribersOnly = flag("isSubscribersOnly", isSubscribersOnly)
    val restricted = hasVaultMedia || paid || exclusive || subscribersOnly

    val slides = postUrls.map { it.trim() }.filter { it.isNotEmpty() }
    val legacy = if (!restricted) {
        listOf("videoUrl", "fileUrl", "mediaUrl", "imageUrl", "mediaId")
            .asSequence()
            .mapNotNull { key -> (raw[key] as? String)?.trim()?.takeIf { it.isNotBlank() } }
            .firstOrNull()
    } else {
        null
    }

    val primary = postUrl.trim().ifBlank {
        slides.firstOrNull() ?: legacy.orEmpty()
    }

    val resolvedType = mediaType?.takeIf { it.isNotBlank() } ?: when {
        primary.isBlank() -> null
        primary == raw["videoUrl"] -> "video"
        primary == raw["imageUrl"] -> "image"
        else -> null
    }

    return copy(
        postUrl = primary,
        mediaType = resolvedType,
        postUrls = slides,
        isSubscribersOnly = subscribersOnly,
        isPinned = flag("isPinned", isPinned),
        isPaidPost = paid,
        isExclusive = exclusive,
        isRemovedByAdmin = flag("isRemovedByAdmin", isRemovedByAdmin),
        isAuthorBanned = flag("isAuthorBanned", isAuthorBanned),
        isArchived = flag("isArchived", isArchived),
        isDeleted = flag("isDeleted", isDeleted),
        isTrialReel = flag("isTrialReel", isTrialReel),
        isFilterBaked = flag("isFilterBaked", isFilterBaked)
    )
}

internal fun FirebasePost.allowsViewer(viewer: String, following: Boolean): Boolean {
    if (isDeleted || isArchived || isAuthorBanned || isRemovedByAdmin ||
        userId.isBlank() || userId == "anonymous_user"
    ) {
        return false
    }
    if (viewer == userId) return true
    return when (visibility.trim().uppercase(Locale.ROOT)) {
        "", "PUBLIC", "EVERYONE" -> true
        "FOLLOWERS", "FOLLOWERS_ONLY" -> viewer.isNotBlank() && following
        else -> false
    }
}

internal fun DocumentSnapshot.feedRecord(): FirebasePost? {
    val raw = data ?: return null
    val post = try {
        toObject(FirebasePost::class.java) ?: return null
    } catch (_: RuntimeException) {
        val restrictedKeys = listOf(
            "hasVaultMedia",
            "isPaidPost",
            "isExclusive",
            "isSubscribersOnly",
            "closeFriendsOnly",
            "isArchived",
            "isDeleted",
            "isAuthorBanned",
            "isRemovedByAdmin"
        )
        if (restrictedKeys.any { raw[it] != null && raw[it] != false }) {
            return null
        }
        if (raw.containsKey("visibility") && raw["visibility"] !is String) {
            return null
        }
        val uid = raw["userId"] as? String ?: return null
        val url = raw["postUrl"] as? String ?: ""
        val type = raw["mediaType"] as? String
        val vis = raw["visibility"] as? String ?: "PUBLIC"
        val caption = raw["caption"] as? String ?: ""
        val likes = (raw["likesCount"] as? Number)?.toInt() ?: 0
        val comments = (raw["commentsCount"] as? Number)?.toInt() ?: 0
        val ts = (raw["timestamp"] as? Number)?.toLong() ?: 0L
        FirebasePost(
            userId = uid,
            postUrl = url,
            mediaType = type,
            caption = caption,
            likesCount = likes,
            commentsCount = comments,
            visibility = vis,
            createdAtMillis = ts
        )
    }
    return post.copy(id = id).withMediaFields(raw)
}
