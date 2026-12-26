package com.example.repository

import com.example.model.Story
import com.example.model.VerificationStatus
import com.google.firebase.firestore.DocumentSnapshot
import java.util.Date

data class StoryAudience(
    val restricted: Boolean,
    val unavailable: Boolean,
    val closeFriends: Set<String>,
    val hidden: Set<String>
) {
    fun allows(story: Story, viewer: String, following: Boolean, blocked: Boolean): Boolean {
        if (viewer.isBlank() || viewer == "anonymous_user" || unavailable || blocked) return false
        if (viewer == story.userId) return true
        if (hidden.contains(viewer) || (restricted && !following)) return false
        return !story.isCloseFriendsOnly || closeFriends.contains(viewer)
    }

    companion object {
        private fun members(data: Map<String, Any?>, field: String): Set<String> {
            return (data[field] as? List<*>)?.filterIsInstance<String>()?.toSet() ?: emptySet()
        }

        fun from(data: Map<String, Any?>): StoryAudience {
            val restricted = data["isPrivate"] == true || data["private"] == true
            val status = (data["accountStatus"] as? String)?.trim()?.uppercase()
            val unavailable = data["isDeactivated"] == true ||
                data["isBanned"] == true ||
                data["isDeleted"] == true || data["isSuspended"] == true ||
                status == "DELETED" || status == "SUSPENDED" ||
                status == VerificationStatus.SUSPENDED ||
                status == "BANNED" ||
                status == "DEACTIVATED"
            val hidden = members(data, "blockedUsers") +
                members(data, "blockedUserIds") +
                members(data, "hiddenFrom") +
                members(data, "hideStoryFrom")
            return StoryAudience(
                restricted = restricted,
                unavailable = unavailable,
                closeFriends = members(data, "closeFriends"),
                hidden = hidden
            )
        }
    }
}

internal fun DocumentSnapshot.storyRecord(): Story? {
    val raw = data ?: return null
    val story = try {
        toObject(Story::class.java) ?: return null
    } catch (_: RuntimeException) {
        if (raw["hasVaultMedia"] == true ||
            raw["isExclusiveContent"] == true ||
            raw["isPremium"] == true
        ) {
            return null
        }
        if (raw["isCloseFriendsOnly"] != null && raw["isCloseFriendsOnly"] !is Boolean) {
            return null
        }
        val uid = raw["userId"] as? String ?: return null
        val text = raw["textOverlay"] as? String ?: ""
        Story(
            userId = uid,
            textOverlay = text,
            isCloseFriendsOnly = raw["closeFriendsOnly"] == true
        )
    }

    fun flag(key: String, fallback: Boolean): Boolean = (raw[key] as? Boolean) ?: fallback

    val legacyTime = (raw["timestamp"] as? Number)?.toLong()
        ?: (raw["timestampMillis"] as? Number)?.toLong()
    val legacyUrl = (raw["fileUrl"] as? String)?.takeIf { it.isNotBlank() }
        ?: (raw["imageUrl"] as? String)
    val resolvedTimestamp = story.timestamp ?: legacyTime?.let { Date(it) }
    val resolvedMediaUrl = story.mediaUrl.ifBlank {
        if (!story.hasVaultMedia && legacyUrl != null) legacyUrl else ""
    }

    return story.copy(
        id = id,
        mediaUrl = resolvedMediaUrl,
        timestamp = resolvedTimestamp,
        isLive = flag("isLive", story.isLive),
        isPremium = flag("isPremium", story.isPremium),
        isExclusiveContent = flag("isExclusiveContent", story.isExclusiveContent),
        isRemovedByAdmin = flag("isRemovedByAdmin", story.isRemovedByAdmin),
        isCloseFriendsOnly = flag("isCloseFriendsOnly", story.isCloseFriendsOnly),
        isArchived = flag("isArchived", story.isArchived),
        isDeleted = flag("isDeleted", story.isDeleted),
        isFilterBaked = flag("isFilterBaked", story.isFilterBaked)
    )
}

internal fun Story.activeAt(now: Long): Boolean {
    if (isLive || isDeleted || isArchived || isRemovedByAdmin ||
        userId.isBlank() || userId == "anonymous_user"
    ) {
        return false
    }
    val created = timestamp?.time ?: return false
    if (!StoryRingStateEvaluator.isActiveStoryTime(created, 1, now)) return false
    if ((expireAt?.time ?: Long.MAX_VALUE) <= now) return false
    if (expiryTime in 1L..now) return false
    return mediaUrl.isNotBlank() ||
        blurredThumbnailUrl.isNotBlank() ||
        textOverlay.isNotBlank() ||
        stickersJson.isNotBlank()
}
