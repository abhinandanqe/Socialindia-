package com.example.model

/** Trial management belongs only to the signed-in author, even during an account switch. */
internal fun canManageTrials(viewer: String, active: String, profile: String): Boolean =
    viewer.isNotBlank() && viewer != "anonymous_user" && viewer == active && viewer == profile

internal fun profileTrials(viewer: String, active: String, profile: String, posts: List<FirebasePost>): List<FirebasePost> {
    if (!canManageTrials(viewer, active, profile)) return emptyList()
    return posts.filter {
        it.id.isNotBlank() && it.userId == viewer && it.isTrialReel && it.allowsViewer(viewer, false)
    }.distinctBy { it.id }.sortedByDescending { it.timestamp?.time ?: it.createdAtMillis }
}

internal fun FirebasePost.visibleOnAuthorProfile(author: String, viewer: String, following: Boolean, closeFriend: Boolean = false): Boolean =
    userId == author && (!isTrialReel || author == viewer) &&
        (!closeFriendsOnly || author == viewer || (viewer.isNotBlank() && closeFriend)) && allowsViewer(viewer, following)
