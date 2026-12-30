package com.example.utils

/**
 * Enforces mutually exclusive comment reaction state:
 * Liking a disliked comment clears dislike, and disliking a liked comment clears like.
 */
data class CommentReactionSnapshot(
    val liked: Boolean = false,
    val disliked: Boolean = false,
    val likeDelta: Int = 0
)

object CommentReactionRules {
    fun toggleLike(current: CommentReactionSnapshot): CommentReactionSnapshot {
        return if (current.liked) {
            current.copy(liked = false, likeDelta = current.likeDelta - 1)
        } else {
            current.copy(liked = true, disliked = false, likeDelta = current.likeDelta + 1)
        }
    }

    fun toggleDislike(current: CommentReactionSnapshot): CommentReactionSnapshot {
        return if (current.disliked) {
            current.copy(disliked = false)
        } else {
            val deltaAdjust = if (current.liked) -1 else 0
            current.copy(liked = false, disliked = true, likeDelta = current.likeDelta + deltaAdjust)
        }
    }
}
