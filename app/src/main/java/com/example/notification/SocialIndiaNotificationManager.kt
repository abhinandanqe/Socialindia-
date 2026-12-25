package com.example.notification

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationChannelGroup
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.Rect
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.Person
import androidx.core.app.RemoteInput
import androidx.core.graphics.drawable.IconCompat
import androidx.work.ForegroundInfo
import com.example.MainActivity
import com.example.R
import com.example.model.RepositoryManager
import com.example.notification.model.SocialIndiaNotification
import com.example.worker.UploadActionReceiver
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import com.google.firebase.messaging.FirebaseMessaging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.util.concurrent.ConcurrentHashMap

/**
 * Production Instagram-Style Centralized Notification & Background Upload Alert Engine.
 * - Versioned category channels (Likes, Comments, Follows, Messages, Uploads, Live, Security)
 * - Multi-device FCM token registration & clean logout removal
 * - Native MessagingStyle + Inline Reply + Follow-Back actions
 * - Circular sender avatars & BigPictureStyle post thumbnails (never streaming raw video URLs)
 * - Per-type actor aggregation ("rahul and 5 others liked your post")
 * - Automatic notification clearing when user opens target post/reel/profile/chat
 */
object SocialIndiaNotificationManager {

    private const val TAG = "SINotificationManager"
    private const val GROUP_SOCIAL_INDIA_V2 = "group_social_india_v2"
    private const val PREFS_FCM = "si_fcm_device_prefs"
    private const val KEY_LAST_TOKEN = "last_fcm_token"

    // Instagram-grade Dedicated Android Notification Channels
    const val CHANNEL_LIKES_V2 = "social_india_likes_v3"
    const val CHANNEL_COMMENTS_V2 = "social_india_comments_v3"
    const val CHANNEL_FOLLOWS_V2 = "social_india_follows_v3"
    const val CHANNEL_MESSAGES_V2 = "social_india_messages_v3"
    const val CHANNEL_UPLOADS_V2 = "social_india_uploads_v2"
    const val CHANNEL_UPLOADS_DONE_V2 = "social_india_uploads_done_v3"
    const val CHANNEL_SOCIAL_V2 = "social_india_social_v3"
    const val CHANNEL_GROUPS_V2 = "social_india_groups_v3"
    const val CHANNEL_LIVE_V2 = "social_india_live_v3"
    const val CHANNEL_CREATOR_V2 = "social_india_creator_v3"
    const val CHANNEL_SECURITY_V2 = "social_india_security_v3"
    const val CHANNEL_SYSTEM_V2 = "social_india_system_v3"

    private var activeListener: ListenerRegistration? = null
    private var activeListeningUid: String = ""
    private val scope = CoroutineScope(Dispatchers.IO + SupervisorJob())

    private val processedEventIds = ConcurrentHashMap.newKeySet<String>()
    private val blockedActorsCache = ConcurrentHashMap.newKeySet<String>()
    private val aggregatedActorsByKey = ConcurrentHashMap<String, MutableList<String>>()
    private val activeNotifIdsByTarget = ConcurrentHashMap<String, MutableSet<Int>>()

    fun tokenDocIdForToken(token: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(token.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }.take(28)
    }

    fun isVideoMediaUrl(url: String?): Boolean {
        if (url.isNullOrBlank()) return false
        val lower = url.lowercase()
        return lower.endsWith(".mp4") || lower.contains(".mp4?") ||
            lower.endsWith(".mov") || lower.endsWith(".webm") ||
            lower.contains(".m3u8") || lower.contains("/video/upload/")
    }

    fun resolveChannelAndCategory(rawType: String): Pair<String, String> {
        return when (rawType.lowercase()) {
            "like", "post_like", "reel_like", "story_like" -> CHANNEL_LIKES_V2 to "likes"
            "comment", "post_comment", "reply", "story_reply" -> CHANNEL_COMMENTS_V2 to "comments"
            "follow", "follow_request", "follow_accepted" -> CHANNEL_FOLLOWS_V2 to "follows"
            "message", "chat", "chat_message", "chat_photo", "chat_video", "chat_voice", "chat_sticker", "chat_gif", "snap", "photo", "voice" -> CHANNEL_MESSAGES_V2 to "messages"
            "upload", "upload_done" -> CHANNEL_UPLOADS_DONE_V2 to "uploads"
            "group_message", "group_invite" -> CHANNEL_GROUPS_V2 to "messages"
            "live_start", "live_started", "live_invite" -> CHANNEL_LIVE_V2 to "live"
            "mention", "story_mention" -> CHANNEL_SOCIAL_V2 to "mentions"
            "creator_milestone", "monetization", "tip" -> CHANNEL_CREATOR_V2 to "creator"
            "security_alert", "new_login" -> CHANNEL_SECURITY_V2 to "security"
            "system", "announcement" -> CHANNEL_SYSTEM_V2 to "social"
            else -> CHANNEL_SOCIAL_V2 to "social"
        }
    }

    /**
     * Pure testable formatter producing Instagram-style single or aggregated summaries:
     * e.g. "@rahul liked your photo" or "@priya and 4 others liked your post"
     */
    fun formatAggregatedNotificationText(
        type: String,
        actors: List<String>,
        detailText: String = "",
        isVideoTarget: Boolean = false
    ): String {
        val cleanActors = actors.map { it.trim().removePrefix("@") }.filter { it.isNotBlank() }
        val primary = cleanActors.lastOrNull()?.let { "@$it" } ?: "Someone"
        val othersCount = (cleanActors.size - 1).coerceAtLeast(0)
        val normalizedType = type.lowercase()

        if (othersCount > 0) {
            val suffix = if (othersCount == 1) "1 other" else "$othersCount others"
            return when (normalizedType) {
                "like", "post_like", "reel_like" -> "$primary and $suffix liked your ${if (isVideoTarget) "reel" else "post"} ❤️"
                "story_like" -> "$primary and $suffix liked your story ❤️"
                "comment", "post_comment", "reply" -> "$primary and $suffix commented on your post 💬"
                "follow", "follow_request" -> "$primary and $suffix started following you 👤"
                "message", "chat", "chat_message" -> "$primary and $suffix sent you messages 💬"
                else -> "$primary and $suffix interacted with you"
            }
        }

        return when (normalizedType) {
            "like", "post_like", "reel_like" -> "$primary liked your ${if (isVideoTarget) "reel" else "photo"} ❤️"
            "story_like" -> "$primary liked your story ❤️"
            "comment", "post_comment", "reply" -> if (detailText.isNotBlank()) "$primary commented: \"$detailText\"" else "$primary commented on your post 💬"
            "follow", "follow_request" -> "$primary started following you 👤"
            "follow_accepted" -> "$primary accepted your follow request"
            "message", "chat", "chat_message", "chat_photo", "chat_video", "chat_voice", "chat_sticker", "chat_gif" ->
                detailText.ifBlank { "$primary sent you a message" }
            "snap" -> "$primary sent you an ephemeral Snap 👻"
            "mention" -> "$primary mentioned you in a post."
            "story_mention" -> "$primary mentioned you in their story."
            "live_start", "live_started" -> "$primary is live streaming now! 🔴"
            "tip" -> detailText.ifBlank { "$primary tipped you Credit Coins 🪙" }
            "video", "reel", "video_upload" -> if (detailText.isNotBlank()) "$primary posted a video: \"$detailText\"" else "$primary shared a new Reel 🎬"
            else -> detailText.ifBlank { "You have a new update on Social India." }
        }
    }

    fun registerFcmToken(context: Context) {
        val uid = RepositoryManager.getCurrentUserId()
        if (uid.isBlank() || uid == "anonymous_user") return
        try {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                if (!token.isNullOrBlank()) {
                    saveTokenForUser(context.applicationContext, uid, token)
                }
            }
        } catch (e: Exception) {
            Log.w(TAG, "FCM token registration skipped: ${e.message}")
        }
    }

    fun saveTokenForUser(context: Context, uid: String, token: String) {
        if (uid.isBlank() || uid == "anonymous_user" || token.isBlank()) return
        try {
            context.getSharedPreferences(PREFS_FCM, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_LAST_TOKEN, token)
                .apply()
            val db = FirebaseFirestore.getInstance()
            val tokenDocId = tokenDocIdForToken(token)
            val deviceMeta = mapOf(
                "token" to token,
                "platform" to "android",
                "deviceModel" to "${Build.MANUFACTURER} ${Build.MODEL}".trim(),
                "updatedAt" to System.currentTimeMillis()
            )
            db.collection("users").document(uid)
                .collection("fcmTokens").document(tokenDocId)
                .set(deviceMeta, SetOptions.merge())
            db.collection("users").document(uid)
                .set(mapOf("fcmToken" to token), SetOptions.merge())
        } catch (e: Exception) {
            Log.e(TAG, "Error persisting FCM token for user $uid", e)
        }
    }

    fun unregisterFcmToken(context: Context, uid: String) {
        detachUserListener()
        if (uid.isBlank() || uid == "anonymous_user") return
        scope.launch {
            try {
                val prefs = context.getSharedPreferences(PREFS_FCM, Context.MODE_PRIVATE)
                val cachedToken = prefs.getString(KEY_LAST_TOKEN, "").orEmpty()
                val liveToken = try {
                    FirebaseMessaging.getInstance().token.await().orEmpty()
                } catch (_: Exception) {
                    cachedToken
                }
                val targetToken = liveToken.ifBlank { cachedToken }
                val db = FirebaseFirestore.getInstance()
                if (targetToken.isNotBlank()) {
                    val tokenDocId = tokenDocIdForToken(targetToken)
                    runCatching {
                        db.collection("users").document(uid)
                            .collection("fcmTokens").document(tokenDocId)
                            .delete().await()
                    }
                    runCatching {
                        val userSnap = db.collection("users").document(uid).get().await()
                        if (userSnap.getString("fcmToken") == targetToken) {
                            db.collection("users").document(uid).update("fcmToken", "").await()
                        }
                    }
                }
                prefs.edit().remove(KEY_LAST_TOKEN).apply()
                runCatching { FirebaseMessaging.getInstance().deleteToken().await() }
            } catch (e: Exception) {
                Log.w(TAG, "Error deleting FCM token on logout: ${e.message}")
            }
        }
    }

    /**
     * Initializes Instagram-style channels (Likes, Comments, Follows, Messages, Uploads, etc.)
     */
    fun setupNotificationChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

            val legacyChannels = listOf(
                "social_india_channel", "social_india_real_alerts",
                "social_india_social", "social_india_messages",
                "social_india_groups", "social_india_live",
                "social_india_creator", "social_india_security",
                "social_india_system", "social_india_ai"
            )
            for (oldChannel in legacyChannels) {
                runCatching { notificationManager.deleteNotificationChannel(oldChannel) }
            }

            notificationManager.createNotificationChannelGroup(
                NotificationChannelGroup(GROUP_SOCIAL_INDIA_V2, "Social India")
            )

            val vibrationEnabled = SocialIndiaNotificationPreferences.isVibrationEnabled(context)

            fun channelWithSound(id: String, name: String, desc: String, importance: Int): NotificationChannel {
                val legacyImportance = notificationManager
                    .getNotificationChannel("${id.removeSuffix("_v3")}_v2")
                    ?.importance ?: importance
                return NotificationChannel(id, name, legacyImportance).apply {
                    description = desc
                    group = GROUP_SOCIAL_INDIA_V2
                    enableVibration(vibrationEnabled)
                    setSound(null, null)
                }
            }

            val channels = listOf(
                channelWithSound(CHANNEL_LIKES_V2, "Likes", "Post, Reel & Story likes", NotificationManager.IMPORTANCE_DEFAULT),
                channelWithSound(CHANNEL_COMMENTS_V2, "Comments", "Comments and replies on your posts", NotificationManager.IMPORTANCE_DEFAULT),
                channelWithSound(CHANNEL_FOLLOWS_V2, "Follows", "New followers and follow requests", NotificationManager.IMPORTANCE_DEFAULT),
                channelWithSound(CHANNEL_MESSAGES_V2, "Messages", "Direct chat messages", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_UPLOADS_V2, "Uploads", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Ongoing background media upload progress"
                    group = GROUP_SOCIAL_INDIA_V2
                    enableVibration(false)
                    setSound(null, null)
                },
                channelWithSound(CHANNEL_UPLOADS_DONE_V2, "Upload Alerts", "Upload completed & retry alerts", NotificationManager.IMPORTANCE_DEFAULT),
                channelWithSound(CHANNEL_SOCIAL_V2, "Social Activity", "Mentions & community updates", NotificationManager.IMPORTANCE_DEFAULT),
                channelWithSound(CHANNEL_GROUPS_V2, "Groups & Communities", "Group discussions and broadcasts", NotificationManager.IMPORTANCE_DEFAULT),
                channelWithSound(CHANNEL_LIVE_V2, "Live Streams", "Live broadcast alerts", NotificationManager.IMPORTANCE_HIGH),
                channelWithSound(CHANNEL_CREATOR_V2, "Creator & Tips", "Milestones, unlocks & tips", NotificationManager.IMPORTANCE_DEFAULT),
                channelWithSound(CHANNEL_SECURITY_V2, "Security & Account", "Login & security alerts", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_SYSTEM_V2, "System Updates", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "App updates and announcements"
                    group = GROUP_SOCIAL_INDIA_V2
                    enableVibration(false)
                    setSound(null, null)
                }
            )
            channels.forEach { notificationManager.createNotificationChannel(it) }
        }
    }

    @Synchronized
    fun attachUserListener(context: Context, uid: String) {
        if (uid.isEmpty()) {
            detachUserListener()
            return
        }
        if (activeListeningUid == uid && activeListener != null) return

        detachUserListener()
        activeListeningUid = uid
        setupNotificationChannels(context)
        registerFcmToken(context)
        refreshBlockedUsersCache(uid)

        val listenerStartMs = System.currentTimeMillis()
        val isInitialSnapshot = java.util.concurrent.atomic.AtomicBoolean(true)
        try {
            activeListener = RepositoryManager.firestore
                .collection("users")
                .document(uid)
                .collection("notifications")
                .orderBy("createdAt", com.google.firebase.firestore.Query.Direction.DESCENDING)
                .limit(40)
                .addSnapshotListener { snapshot, error ->
                    if (error != null || snapshot == null) return@addSnapshotListener
                    try {
                        val firstLoad = isInitialSnapshot.getAndSet(false)
                        if (firstLoad) {
                            // Baseline existing notifications so old/historical alerts never replay on launch
                            snapshot.documents.forEach { doc ->
                                markEventHandled(doc.id)
                            }
                            return@addSnapshotListener
                        }
                        for (change in snapshot.documentChanges) {
                            if (change.type == com.google.firebase.firestore.DocumentChange.Type.ADDED) {
                                val doc = change.document
                                val isRead = (doc.get("isRead") as? Boolean) ?: (doc.get("read") as? Boolean) ?: false
                                if (isRead) continue
                                val notif = try {
                                    com.example.notification.model.NotificationMapper.fromDocument(doc)
                                } catch (_: Exception) {
                                    null
                                } ?: continue
                                // Drop stale historical documents arriving after initial attach
                                if (notif.createdAt > 0L && notif.createdAt < listenerStartMs - 15_000L) {
                                    markEventHandled(notif.id)
                                    continue
                                }
                                if (SocialIndiaNotificationPreferences.isPushEnabled(context)) {
                                    dispatchSystemNotification(context.applicationContext, notif)
                                }
                            }
                        }
                    } catch (_: Exception) {}
                }
        } catch (_: Exception) {}
    }

    @Synchronized
    fun detachUserListener() {
        activeListener?.remove()
        activeListener = null
        activeListeningUid = ""
        blockedActorsCache.clear()
    }

    private fun refreshBlockedUsersCache(uid: String) {
        scope.launch {
            runCatching {
                val snap = RepositoryManager.firestore.collection("users")
                    .document(uid).collection("blockedUsers").limit(100).get().await()
                blockedActorsCache.clear()
                snap.documents.forEach { blockedActorsCache.add(it.id) }
            }
        }
    }

    fun markEventHandled(eventKey: String) {
        if (eventKey.isNotBlank()) {
            if (processedEventIds.size > 400) processedEventIds.clear()
            processedEventIds.add(eventKey)
        }
    }

    /**
     * Clears any active tray notifications associated with an opened post, reel, profile, or chat.
     */
    fun clearNotificationsForTarget(context: Context, targetKey: String?) {
        if (targetKey.isNullOrBlank()) return
        val nm = NotificationManagerCompat.from(context)
        val ids = activeNotifIdsByTarget.remove(targetKey)
        ids?.forEach { nm.cancel(it) }
        val prefixes = listOf("like_$targetKey", "comment_$targetKey", "msg_$targetKey", "follow_$targetKey")
        prefixes.forEach { aggregatedActorsByKey.remove(it) }
    }

    fun dispatchSystemNotification(context: Context, notification: SocialIndiaNotification) {
        // Edge-case guards: logged out user, self-notification, blocked actor, duplicate delivery
        val currentUid = RepositoryManager.getCurrentUserId()
        if (currentUid.isBlank() || currentUid == "anonymous_user") return
        if (notification.recipientUid.isNotBlank() && notification.recipientUid != currentUid) return
        if (notification.actorUid.isNotBlank() && notification.actorUid == currentUid) return
        if (notification.actorUid.isNotBlank() && blockedActorsCache.contains(notification.actorUid)) return

        val dedupeKey = notification.id.ifBlank {
            "${notification.type}_${notification.actorUid}_${notification.targetId}_${notification.createdAt / 1000L}"
        }
        if (!processedEventIds.add(dedupeKey)) return
        if (processedEventIds.size > 500) processedEventIds.clear()

        if (!SocialIndiaNotificationPreferences.isPushEnabled(context)) return

        val (channelId, categoryKey) = resolveChannelAndCategory(notification.type)
        if (!SocialIndiaNotificationPreferences.isCategoryEnabled(context, categoryKey)) return
        if (channelId != CHANNEL_SECURITY_V2 && com.example.utils.InstagramFeaturesManager.isQuietModeActiveNow(context)) return

        setupNotificationChannels(context)

        scope.launch {
            try {
                val resolvedDeepLink = notification.deepLink.ifBlank {
                    when (notification.type) {
                        "like", "post_like", "comment", "post_comment", "mention" ->
                            if (!notification.targetId.isNullOrBlank()) "post_detail/${notification.targetId}" else "inbox/notifications"
                        "story_like" -> "home"
                        "video", "reel", "reel_like", "video_upload" ->
                            if (!notification.targetId.isNullOrBlank()) "reel/${notification.targetId}" else "reels"
                        "follow", "follow_request", "follow_accepted" ->
                            if (notification.actorUid.isNotBlank()) "profile/${notification.actorUid}" else "inbox/notifications"
                        "snap", "message", "chat", "chat_message", "chat_photo", "chat_video", "chat_voice", "chat_sticker", "chat_gif" ->
                            if (notification.actorUid.isNotBlank()) "inbox_chat/${notification.actorUid}" else "inbox/messages"
                        else -> "inbox/notifications"
                    }
                }

                // Aggregate repeated likes/comments/follows into a single clean summary notification
                val aggKey = when (notification.type.lowercase()) {
                    "like", "post_like", "reel_like", "story_like" ->
                        "like_${notification.targetId ?: notification.actorUid}"
                    "comment", "post_comment", "reply" ->
                        "comment_${notification.targetId ?: notification.actorUid}"
                    "follow", "follow_request" ->
                        "follow_${currentUid}"
                    "message", "chat", "chat_message", "chat_photo", "chat_video", "chat_voice" ->
                        "msg_${notification.actorUid.ifBlank { notification.id }}"
                    else -> notification.id
                }
                val actorsList = aggregatedActorsByKey.getOrPut(aggKey) { mutableListOf() }
                val actorName = notification.actorUsername.ifBlank { notification.actorDisplayName }.ifBlank { "Someone" }
                synchronized(actorsList) {
                    actorsList.removeAll { it.equals(actorName, ignoreCase = true) }
                    actorsList.add(actorName)
                }
                val actorsSnapshot = synchronized(actorsList) { actorsList.toList() }

                val requestCode = (aggKey.hashCode() and 0x7FFFFFFF)
                val clearKey = notification.targetId?.takeIf { it.isNotBlank() } ?: notification.actorUid
                if (clearKey.isNotBlank()) {
                    activeNotifIdsByTarget.getOrPut(clearKey) { mutableSetOf() }.add(requestCode)
                }

                val intent = Intent(context, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("deep_link_route", resolvedDeepLink)
                    putExtra("notification_id", notification.id)
                    putExtra("target_id", notification.targetId)
                    putExtra("notification_type", notification.type)
                    putExtra("sender_id", notification.actorUid)
                }
                val pendingIntent = PendingIntent.getActivity(
                    context,
                    requestCode,
                    intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFFEE1D52.toInt())
                    .setGroup("SOCIAL_INDIA_ACTIVITY")
                    .setAutoCancel(true)
                    .setContentIntent(pendingIntent)

                val showPreview = SocialIndiaNotificationPreferences.isMessagePreviewEnabled(context)
                val actorAvatarBitmap = if (notification.actorPhoto.isNotBlank() && !isVideoMediaUrl(notification.actorPhoto)) {
                    downloadBitmap(notification.actorPhoto, maxDimPx = 256)?.let { toCircularBitmap(it) }
                } else null
                if (actorAvatarBitmap != null) {
                    builder.setLargeIcon(actorAvatarBitmap)
                }

                val isChatType = channelId == CHANNEL_MESSAGES_V2 && notification.type != "group_message"
                if (isChatType) {
                    val userPerson = Person.Builder().setName("You").build()
                    val peerName = notification.actorDisplayName.ifEmpty { actorName }
                    val peerPerson = Person.Builder()
                        .setName(peerName)
                        .setKey(notification.actorUid)
                        .apply { if (actorAvatarBitmap != null) setIcon(IconCompat.createWithBitmap(actorAvatarBitmap)) }
                        .build()

                    val messageBody = if (showPreview) notification.text.ifEmpty { "Sent you a message" } else "New message"
                    val messagingStyle = NotificationCompat.MessagingStyle(userPerson)
                        .setConversationTitle(peerName)
                        .addMessage(messageBody, notification.createdAt, peerPerson)

                    builder.setStyle(messagingStyle)
                        .setContentTitle(peerName)
                        .setContentText(messageBody)
                        .setPriority(NotificationCompat.PRIORITY_HIGH)
                        .setCategory(NotificationCompat.CATEGORY_MESSAGE)

                    if (notification.actorUid.isNotBlank()) {
                        val remoteInput = RemoteInput.Builder(NotificationReplyReceiver.KEY_TEXT_REPLY)
                            .setLabel("Reply to @$actorName...")
                            .build()
                        val replyIntent = Intent(context, NotificationReplyReceiver::class.java).apply {
                            action = NotificationReplyReceiver.ACTION_REPLY
                            putExtra(NotificationReplyReceiver.EXTRA_NOTIFICATION_ID, requestCode)
                            putExtra(NotificationReplyReceiver.EXTRA_SENDER_ID, notification.actorUid)
                            putExtra(NotificationReplyReceiver.EXTRA_SENDER_NAME, actorName)
                        }
                        val replyPendingIntent = PendingIntent.getBroadcast(
                            context,
                            requestCode + 1,
                            replyIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                        )
                        val replyAction = NotificationCompat.Action.Builder(
                            R.drawable.ic_notification,
                            "Reply",
                            replyPendingIntent
                        ).addRemoteInput(remoteInput).build()
                        builder.addAction(replyAction)
                    }
                } else {
                    val isVideoTarget = notification.targetType.equals("REEL", ignoreCase = true) ||
                        notification.targetType.equals("VIDEO", ignoreCase = true)
                    val title = if (actorsSnapshot.size > 1) "Social India" else notification.actorDisplayName.ifEmpty { "@$actorName" }
                    val body = formatAggregatedNotificationText(
                        type = notification.type,
                        actors = actorsSnapshot,
                        detailText = if (showPreview) notification.text else "",
                        isVideoTarget = isVideoTarget
                    )

                    val customTitle = com.example.repository.AppSoundConfigRepository.formatMainNotificationTitle(title)
                    val customBody = com.example.repository.AppSoundConfigRepository.formatMainNotificationBody(body)

                    builder.setContentTitle(customTitle)
                        .setContentText(customBody)
                        .setStyle(NotificationCompat.BigTextStyle().bigText(customBody))
                        .setCategory(NotificationCompat.CATEGORY_SOCIAL)
                        .setPriority(if (channelId == CHANNEL_LIVE_V2 || channelId == CHANNEL_SECURITY_V2) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)

                    if ((notification.type == "follow" || notification.type == "follow_request") && notification.actorUid.isNotEmpty()) {
                        val followBackIntent = Intent(context, FollowBackReceiver::class.java).apply {
                            action = FollowBackReceiver.ACTION_FOLLOW_BACK
                            putExtra(FollowBackReceiver.EXTRA_NOTIFICATION_ID, requestCode)
                            putExtra(FollowBackReceiver.EXTRA_TARGET_UID, notification.actorUid)
                            putExtra(FollowBackReceiver.EXTRA_TARGET_USERNAME, actorName)
                        }
                        val followBackPending = PendingIntent.getBroadcast(
                            context,
                            requestCode + 3,
                            followBackIntent,
                            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                        )
                        builder.addAction(R.drawable.ic_notification, "Follow back", followBackPending)
                    } else if ((notification.type == "video" || notification.type == "reel" || notification.type == "reel_like") && !notification.targetId.isNullOrEmpty()) {
                        builder.addAction(R.drawable.ic_notification, "Watch Reel", pendingIntent)
                    } else if ((notification.type == "comment" || notification.type == "post_comment") && !notification.targetId.isNullOrEmpty()) {
                        builder.addAction(R.drawable.ic_notification, "Reply Comment", pendingIntent)
                    } else if ((notification.type == "like" || notification.type == "post_like") && !notification.targetId.isNullOrEmpty()) {
                        builder.addAction(R.drawable.ic_notification, "View Post", pendingIntent)
                    }

                    // Instagram-style BigPictureStyle preview for image thumbnails only (never raw video streams)
                    val thumbUrl = notification.mediaUrl
                    if (!thumbUrl.isNullOrBlank() && !isVideoMediaUrl(thumbUrl)) {
                        val thumbBmp = downloadBitmap(thumbUrl, maxDimPx = 900)
                        if (thumbBmp != null) {
                            if (actorAvatarBitmap == null) builder.setLargeIcon(thumbBmp)
                            builder.setStyle(
                                NotificationCompat.BigPictureStyle()
                                    .bigPicture(thumbBmp)
                                    .bigLargeIcon(actorAvatarBitmap)
                                    .setBigContentTitle(title)
                                    .setSummaryText(body)
                            )
                        }
                    }
                }

                val notificationManager = NotificationManagerCompat.from(context)
                notificationManager.notify(requestCode, builder.build())

                SocialIndiaNotificationSoundManager.playInAppNotificationSound(context, channelId)

                val summaryBuilder = NotificationCompat.Builder(context, channelId)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFFEE1D52.toInt())
                    .setContentTitle(com.example.repository.AppSoundConfigRepository.formatMainNotificationTitle("Social India Activity"))
                    .setContentText("Likes, comments, follows & messages")
                    .setGroup("SOCIAL_INDIA_ACTIVITY")
                    .setGroupSummary(true)
                    .setAutoCancel(true)
                notificationManager.notify(9001, summaryBuilder.build())
            } catch (e: SecurityException) {
                Log.w(TAG, "POST_NOTIFICATIONS permission not granted", e)
            } catch (e: Exception) {
                Log.e(TAG, "Error displaying notification", e)
            }
        }
    }

    // ---------- Part 2: Background Upload Foreground Progress & Completion Alerts ----------

    fun buildUploadForegroundInfo(
        context: Context,
        notificationId: Int,
        uploadId: String,
        titleText: String,
        progressPct: Int,
        thumbBitmap: Bitmap? = null
    ): ForegroundInfo {
        setupNotificationChannels(context)
        val cancelIntent = Intent(context, UploadActionReceiver::class.java).apply {
            action = UploadActionReceiver.ACTION_CANCEL_UPLOAD
            putExtra(UploadActionReceiver.EXTRA_UPLOAD_ID, uploadId)
            putExtra(UploadActionReceiver.EXTRA_NOTIFICATION_ID, notificationId)
        }
        val cancelPending = PendingIntent.getBroadcast(
            context,
            notificationId + 11,
            cancelIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = NotificationCompat.Builder(context, CHANNEL_UPLOADS_V2)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFEE1D52.toInt())
            .setContentTitle(titleText)
            .setContentText("${progressPct.coerceIn(0, 100)}% complete")
            .setProgress(100, progressPct.coerceIn(0, 100), progressPct <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_PROGRESS)
            .addAction(R.drawable.ic_notification, "Cancel", cancelPending)

        if (thumbBitmap != null) {
            builder.setLargeIcon(thumbBitmap)
        }

        val notif: Notification = builder.build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(notificationId, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(notificationId, notif)
        }
    }

    fun showUploadCompletedNotification(
        context: Context,
        notificationId: Int,
        mediaLabel: String,
        deepLinkRoute: String,
        thumbBitmap: Bitmap? = null
    ) {
        if (!SocialIndiaNotificationPreferences.isPushEnabled(context)) return
        if (!SocialIndiaNotificationPreferences.isCategoryEnabled(context, "uploads")) return
        setupNotificationChannels(context)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("deep_link_route", deepLinkRoute)
        }
        val openPending = PendingIntent.getActivity(
            context,
            notificationId + 21,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_UPLOADS_DONE_V2)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFF00E676.toInt())
            .setContentTitle("Your $mediaLabel is published")
            .setContentText("Tap to view on Social India")
            .setAutoCancel(true)
            .setContentIntent(openPending)
        if (thumbBitmap != null) builder.setLargeIcon(thumbBitmap)

        try {
            NotificationManagerCompat.from(context).notify(notificationId + 1000, builder.build())
            SocialIndiaNotificationSoundManager.playInAppNotificationSound(context, CHANNEL_UPLOADS_DONE_V2)
        } catch (_: SecurityException) {}
    }

    fun showUploadFailedNotification(
        context: Context,
        notificationId: Int,
        uploadId: String,
        errorReason: String? = null
    ) {
        setupNotificationChannels(context)
        val retryIntent = Intent(context, UploadActionReceiver::class.java).apply {
            action = UploadActionReceiver.ACTION_RETRY_UPLOAD
            putExtra(UploadActionReceiver.EXTRA_UPLOAD_ID, uploadId)
            putExtra(UploadActionReceiver.EXTRA_NOTIFICATION_ID, notificationId + 1000)
        }
        val retryPending = PendingIntent.getBroadcast(
            context,
            notificationId + 31,
            retryIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_UPLOADS_DONE_V2)
            .setSmallIcon(R.drawable.ic_notification)
            .setColor(0xFFFF5252.toInt())
            .setContentTitle("Upload failed - tap to retry")
            .setContentText(errorReason?.take(90).orEmpty().ifBlank { "Check your connection and retry" })
            .setAutoCancel(true)
            .setContentIntent(retryPending)
            .addAction(R.drawable.ic_notification, "Retry", retryPending)

        try {
            NotificationManagerCompat.from(context).notify(notificationId + 1000, builder.build())
            SocialIndiaNotificationSoundManager.playInAppNotificationSound(context, CHANNEL_UPLOADS_DONE_V2)
        } catch (_: SecurityException) {}
    }

    private fun downloadBitmap(urlStr: String, maxDimPx: Int = 512): Bitmap? {
        return try {
            val url = URL(urlStr)
            val connection = (url.openConnection() as? HttpURLConnection) ?: return null
            connection.connectTimeout = 2500
            connection.readTimeout = 2500
            connection.instanceFollowRedirects = true
            connection.connect()
            val bytes = connection.inputStream.use { it.readBytes() }
            connection.disconnect()
            if (bytes.isEmpty()) return null
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
            var sample = 1
            while (bounds.outWidth / sample > maxDimPx || bounds.outHeight / sample > maxDimPx) {
                sample *= 2
            }
            val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
            BitmapFactory.decodeByteArray(bytes, 0, bytes.size, decodeOpts)
        } catch (_: Exception) {
            null
        }
    }

    private fun toCircularBitmap(source: Bitmap): Bitmap {
        val size = minOf(source.width, source.height).coerceAtLeast(1)
        val xOffset = (source.width - size) / 2
        val yOffset = (source.height - size) / 2
        val squared = Bitmap.createBitmap(source, xOffset, yOffset, size, size)
        val output = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(output)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        val rect = Rect(0, 0, size, size)
        canvas.drawARGB(0, 0, 0, 0)
        canvas.drawCircle(size / 2f, size / 2f, size / 2f, paint)
        paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_IN)
        canvas.drawBitmap(squared, rect, rect, paint)
        if (squared != source) squared.recycle()
        return output
    }
}
