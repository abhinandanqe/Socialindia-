package com.example.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.model.RepositoryManager
import com.example.ui.Notification
import com.example.ui.NotificationType
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

class NotificationViewModel : ViewModel() {

    private val _notifications = MutableStateFlow<List<Notification>>(emptyList())
    val notifications: StateFlow<List<Notification>> = _notifications

    private val _isLoading = MutableStateFlow(true)
    val isLoading: StateFlow<Boolean> = _isLoading

    private val _errorMessage = MutableStateFlow<String?>(null)
    val errorMessage: StateFlow<String?> = _errorMessage

    init {
        fetchNotifications()
    }

    fun retry() {
        _errorMessage.value = null
        fetchNotifications()
    }

    private fun formatRelativeTime(millis: Long): String {
        val diff = System.currentTimeMillis() - millis
        if (diff < 60_000L) return "Just now"
        val minutes = diff / 60_000L
        if (minutes < 60) return "${minutes}m"
        val hours = diff / 3_600_000L
        if (hours < 24) return "${hours}h"
        val days = diff / 86_400_000L
        if (days < 7) return "${days}d"
        val weeks = days / 7
        return "${weeks}w"
    }

    private fun parseTimestampMillis(raw: Any?): Long {
        return when (raw) {
            is com.google.firebase.Timestamp -> raw.toDate().time
            is java.util.Date -> raw.time
            is Number -> raw.toLong()
            is String -> raw.toLongOrNull() ?: System.currentTimeMillis()
            else -> System.currentTimeMillis()
        }
    }

    private fun parseNotificationDoc(doc: com.google.firebase.firestore.DocumentSnapshot): Notification? {
        val data = doc.data ?: return null
        val tsMillis = parseTimestampMillis(data["timestamp"] ?: data["createdAt"])
        val timeStr = formatRelativeTime(tsMillis)
        val rawType = data["type"]?.toString()?.trim()?.lowercase() ?: ""
        val rawContent = data["message"]?.toString() ?: data["content"]?.toString() ?: ""
        val rawContentLower = rawContent.lowercase()

        val notifType = when {
            rawType == "story_mention" || (rawType == "mention" && (data["contentType"]?.toString() == "story" || !data["storyId"]?.toString().isNullOrEmpty())) -> NotificationType.STORY_MENTION
            rawType == "like" -> NotificationType.LIKE
            rawType == "comment" -> NotificationType.COMMENT
            rawType == "mention" -> NotificationType.MENTION
            rawType == "reply" -> NotificationType.REPLY
            rawType in listOf("share", "repost", "reposted", "shared_reel", "reel_share", "post_share") -> NotificationType.SHARE
            rawType == "story" -> NotificationType.STORY
            rawType == "verification" -> NotificationType.VERIFICATION
            rawType in listOf("collaboration_request", "collaboration_invite") -> NotificationType.COLLABORATION_REQUEST
            rawType == "collaboration_accepted" -> NotificationType.COLLABORATION_ACCEPTED
            rawType == "collaboration_declined" -> NotificationType.COLLABORATION_DECLINED
            rawType == "collaboration_removed" -> NotificationType.COLLABORATION_REMOVED
            rawType == "new_post" -> NotificationType.NEW_POST
            rawType in listOf("channel_update", "channel_message", "channel_reply") -> NotificationType.CHANNEL_UPDATE
            rawType in listOf("message", "group_message") -> NotificationType.MESSAGE
            rawType == "follow" -> NotificationType.FOLLOW
            rawType == "follow_request" -> NotificationType.FOLLOW_REQUEST
            rawType == "follow_accepted" -> NotificationType.FOLLOW_ACCEPTED
            rawType in listOf("live", "live_started", "live_start", "live_invite") -> NotificationType.LIVE
            rawType == "note_reply" -> NotificationType.NOTE_REPLY
            rawContentLower.contains("reposted") || rawContentLower.contains("shared reel") || rawContentLower.contains("shared your") -> NotificationType.SHARE
            rawContentLower.contains("started following") || rawContentLower.contains("followed you") -> NotificationType.FOLLOW
            rawContentLower.contains("liked your") -> NotificationType.LIKE
            rawContentLower.contains("commented") -> NotificationType.COMMENT
            rawContentLower.contains("mentioned you") -> NotificationType.MENTION
            else -> NotificationType.NEW_POST
        }

        val resolvedUserId = data["senderId"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["actorUid"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["actorId"]?.toString()?.takeIf { it.isNotBlank() }
            ?: ""
        val rawUsername = data["senderName"]?.toString()?.takeIf { it.isNotBlank() && !it.equals("User", ignoreCase = true) }
            ?: data["actorUsername"]?.toString()?.takeIf { it.isNotBlank() && !it.equals("User", ignoreCase = true) }
            ?: data["username"]?.toString()?.takeIf { it.isNotBlank() && !it.equals("User", ignoreCase = true) }
            ?: ""
        val resolvedAvatar = data["senderProfilePic"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["actorAvatarUrl"]?.toString()?.takeIf { it.isNotBlank() }
            ?: data["actorAvatar"]?.toString()?.takeIf { it.isNotBlank() }
            ?: ""
        val cleanedContent = cleanNotificationContent(rawContent, rawUsername, notifType)
        val resolvedUsername = rawUsername.ifBlank {
            extractLeadingActorName(rawContent) ?: "Someone"
        }

        return Notification(
            id = doc.id,
            type = notifType,
            userId = resolvedUserId,
            username = resolvedUsername,
            avatarUrl = resolvedAvatar,
            content = cleanedContent,
            time = timeStr,
            isRead = (data["isRead"] as? Boolean) ?: (data["read"] as? Boolean) ?: false,
            postId = data["postId"]?.toString()?.takeIf { it.isNotBlank() } ?: data["contentId"]?.toString()?.takeIf { it.isNotBlank() },
            storyId = data["storyId"]?.toString()?.takeIf { it.isNotBlank() }
                ?: if (notifType == NotificationType.LIVE) data["targetId"] as? String else null,
            channelId = data["channelId"]?.toString()?.takeIf { it.isNotBlank() },
            commentId = data["commentId"]?.toString()?.takeIf { it.isNotBlank() },
            contentType = if (rawType == "creator_studio") com.example.studio.studioRoute(data["targetId"] as? String)
                else data["contentType"]?.toString()?.takeIf { it.isNotBlank() },
            postThumbnail = data["postThumbnail"]?.toString()?.takeIf { it.isNotBlank() } ?: data["mediaUrl"]?.toString()?.takeIf { it.isNotBlank() },
            timestamp = tsMillis.toString(),
            timestampMillis = tsMillis
        )
    }

    private fun extractLeadingActorName(rawContent: String): String? {
        val trimmed = rawContent.trim()
        val markers = listOf(" reposted ", " liked ", " commented ", " started following ", " mentioned ", " replied ", " shared ")
        for (marker in markers) {
            val idx = trimmed.indexOf(marker, ignoreCase = true)
            if (idx > 0) {
                val candidate = trimmed.substring(0, idx).trim()
                if (candidate.isNotBlank() && !candidate.equals("User", ignoreCase = true) && !candidate.contains("http")) {
                    return candidate
                }
            }
        }
        return null
    }

    private fun cleanNotificationContent(rawContent: String, actorName: String, notifType: NotificationType): String {
        var text = rawContent.trim()
        if (text.isBlank()) return ""
        if (actorName.isNotBlank() && text.startsWith("$actorName ", ignoreCase = true)) {
            text = text.substring(actorName.length).trim()
        } else if (text.startsWith("User ", ignoreCase = true)) {
            text = text.substring("User ".length).trim()
        }
        // Strip raw share deep-link URLs from visible text
        val lower = text.lowercase()
        if (lower.contains("https://socialindia-2cdf0.web.app/") || lower.contains("https://socialindia.app/") || lower.contains("http://socialindia.app/")) {
            return when {
                lower.contains("shared reel") || lower.contains("/reel/") || lower.contains("?video=") -> "shared a reel with you."
                lower.contains("/post/") || lower.contains("?post=") -> "shared a post with you."
                notifType == NotificationType.SHARE -> "shared a post with you."
                else -> text.replace(Regex("https?://\\S+"), "").trim().ifBlank { "shared content with you." }
            }
        }
        return text
    }

    private fun deduplicateNotifications(list: List<Notification>): List<Notification> {
        return list
            .sortedByDescending { it.timestampMillis }
            .distinctBy { n ->
                if (n.type == NotificationType.SHARE && n.content.contains("reposted", ignoreCase = true)) {
                    "${n.type}_${n.username}_${n.postId ?: ""}_${n.content.take(30)}"
                } else {
                    n.id
                }
            }
    }

    private var studioListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var notifListener: com.google.firebase.firestore.ListenerRegistration? = null
    private var fallbackNotifListener: com.google.firebase.firestore.ListenerRegistration? = null

    private fun fetchNotifications() {
        viewModelScope.launch {
            _isLoading.value = true
            val currentUserId = RepositoryManager.getCurrentUserId()
            if (currentUserId.isEmpty()) {
                _isLoading.value = false
                return@launch
            }
            notifListener?.remove()
            fallbackNotifListener?.remove()
            studioListener?.remove()
            val collection = RepositoryManager.firestore.collection("users").document(currentUserId).collection("notifications")
            var latest = emptyList<Notification>()
            var studio = emptyList<Notification>()
            fun publish() {
                if (currentUserId == RepositoryManager.getCurrentUserId()) {
                    _notifications.value = deduplicateNotifications(studio + latest)
                }
            }
            // Legacy notification IDs sort before "studio_". Keep their query intact.
            if (com.example.studio.StudioClient.enabled) {
                studioListener = collection.orderBy("studioAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(20).addSnapshotListener { snap, _ ->
                        studio = snap?.documents?.mapNotNull { parseNotificationDoc(it) }.orEmpty()
                        publish()
                    }
            }
            notifListener = collection
                .limit(50)
                .addSnapshotListener { snapshot, error ->
                    _isLoading.value = false
                    if (error == null && snapshot != null) {
                        _errorMessage.value = null
                        val combinedNotifications = snapshot.documents.mapNotNull { doc ->
                            parseNotificationDoc(doc)
                        }
                        latest = combinedNotifications
                        publish()
                    } else if (error != null) {
                        Log.w("NotificationVM", "Error listening to users/uid/notifications: ${error.message}")
                        fallbackNotifListener?.remove()
                        fallbackNotifListener = RepositoryManager.firestore.collection("notifications")
                            .whereEqualTo("recipientId", currentUserId)
                            .limit(50)
                            .addSnapshotListener { topSnapshot, topError ->
                                if (topError == null && topSnapshot != null) {
                                    _errorMessage.value = null
                                    val combinedNotifications = topSnapshot.documents.mapNotNull { doc ->
                                        parseNotificationDoc(doc)
                                    }
                                    latest = combinedNotifications
                                    publish()
                                } else if (topError != null) {
                                    Log.w("NotificationVM", "Fallback top-level notifications also failed: ${topError.message}")
                                    _errorMessage.value = "Unable to load notifications. Tap Retry."
                                }
                            }
                    }
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        studioListener?.remove()
        studioListener = null
        notifListener?.remove()
        notifListener = null
        fallbackNotifListener?.remove()
        fallbackNotifListener = null
    }

    fun markAsRead(notificationId: String) {
        viewModelScope.launch {
            try {
                val currentUserId = RepositoryManager.getCurrentUserId()
                if (currentUserId.isNotEmpty()) {
                    RepositoryManager.firestore.collection("users")
                        .document(currentUserId)
                        .collection("notifications")
                        .document(notificationId)
                        .update("isRead", true)
                        .await()
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("NotificationVM", "Failed to mark as read: ${e.message}")
            }
        }
        _notifications.value = _notifications.value.map { 
            if (it.id == notificationId) it.copy(isRead = true) else it 
        }
    }

    fun deleteNotification(notificationId: String) {
        viewModelScope.launch {
            try {
                val currentUserId = RepositoryManager.getCurrentUserId()
                if (currentUserId.isNotEmpty()) {
                    RepositoryManager.firestore.collection("users")
                        .document(currentUserId)
                        .collection("notifications")
                        .document(notificationId)
                        .delete()
                        .await()
                }
            } catch (ce: kotlinx.coroutines.CancellationException) {
                throw ce
            } catch (e: Exception) {
                Log.e("NotificationVM", "Failed to delete notification: ${e.message}")
            }
        }
        _notifications.value = _notifications.value.filter { it.id != notificationId }
    }
}