package com.example.service

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.model.RepositoryManager
import com.example.notification.SocialIndiaNotificationManager
import com.example.notification.model.SocialIndiaNotification
import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage

/**
 * Native Firebase Cloud Messaging Receiver for Social India.
 * Builds rich Instagram-style notifications directly from data-only payloads
 * even when the app is backgrounded or killed.
 */
class SocialIndiaMessagingService : FirebaseMessagingService() {

    private val TAG = "SocialIndiaFCM"
    private val CALL_CHANNEL_ID = "social_india_calls"

    override fun onNewToken(token: String) {
        super.onNewToken(token)
        Log.d(TAG, "New FCM Registration Token received")
        try {
            val uid = RepositoryManager.getCurrentUserId()
            if (RepositoryManager.isRealUserLoggedIn() && uid.isNotBlank()) {
                SocialIndiaNotificationManager.saveTokenForUser(applicationContext, uid, token)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error saving new FCM token", e)
        }
    }

    override fun onMessageReceived(remoteMessage: RemoteMessage) {
        super.onMessageReceived(remoteMessage)
        val data = remoteMessage.data
        val notifBody = remoteMessage.notification
        if (data.isEmpty() && notifBody == null) return

        val type = (data["type"] ?: data["notificationType"] ?: "").lowercase()
        val actorName = data["actorUsername"] ?: data["peerName"] ?: data["senderName"] ?: notifBody?.title ?: "Someone"
        val messageText = data["text"] ?: data["message"] ?: notifBody?.body ?: ""

        if (type == "call" || type == "incoming_call") {
            val isVideo = data["mediaType"] == "video" || data["isVideoCall"] == "true"
            val callId = data["callID"] ?: data["callId"] ?: ""
            val peerId = data["callerUid"] ?: data["actorUid"] ?: data["senderId"] ?: ""
            val peerAvatar = data["callerPhotoUrl"] ?: data["actorPhoto"] ?: data["senderProfilePic"] ?: ""
            showCallNotification(
                peerName = actorName,
                isVideo = isVideo,
                callId = callId,
                peerId = peerId,
                peerAvatar = peerAvatar
            )
            return
        }

        val notif = SocialIndiaNotification(
            id = data["eventId"] ?: data["notificationId"] ?: remoteMessage.messageId
                ?: "${type}_${data["senderId"]}_${data["targetId"]}_${System.currentTimeMillis() / 2000L}",
            recipientUid = data["recipientUid"] ?: RepositoryManager.getCurrentUserId(),
            actorUid = data["actorUid"] ?: data["senderId"] ?: "",
            actorUsername = actorName.removePrefix("@"),
            actorDisplayName = data["actorDisplayName"] ?: actorName,
            actorPhoto = data["actorPhoto"] ?: data["senderProfilePic"] ?: "",
            type = type.ifBlank { "general" },
            targetId = data["targetId"] ?: data["postId"] ?: data["storyId"],
            targetType = data["targetType"],
            text = messageText,
            mediaUrl = data["mediaUrl"] ?: data["thumbnailUrl"],
            createdAt = data["createdAtMs"]?.toLongOrNull() ?: System.currentTimeMillis(),
            deepLink = data["deepLink"] ?: data["deep_link_route"] ?: ""
        )

        SocialIndiaNotificationManager.dispatchSystemNotification(applicationContext, notif)
    }

    private fun showCallNotification(
        peerName: String,
        isVideo: Boolean,
        callId: String = "",
        peerId: String = "",
        peerAvatar: String = ""
    ) {
        val notificationManager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(
                    CALL_CHANNEL_ID,
                    "Incoming Calls",
                    NotificationManager.IMPORTANCE_HIGH
                )
            )
        }

        val answerIntent = if (callId.isNotBlank()) {
            Intent(this, com.example.ui.CallActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                putExtra("callID", callId)
                putExtra("isVideoCall", isVideo)
                putExtra("isOutgoing", false)
                putExtra("peerId", peerId)
                putExtra("peerName", peerName)
                putExtra("peerAvatar", peerAvatar)
                putExtra("answeredFromNotification", true)
            }
        } else {
            Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                putExtra("deep_link_route", "inbox/messages")
            }
        }
        val answerPendingIntent = PendingIntent.getActivity(
            this,
            101,
            answerIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val declineIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            action = "com.example.ACTION_DECLINE_INCOMING_CALL"
            putExtra("decline_call_id", callId)
            putExtra("decline_notif_id", 101)
        }
        val declinePendingIntent = PendingIntent.getActivity(
            this,
            102,
            declineIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val callTypeStr = if (isVideo) "Video Call" else "Audio Call"
        val ringUri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)

        val notificationBuilder = NotificationCompat.Builder(this, CALL_CHANNEL_ID)
            .setSmallIcon(com.example.R.drawable.ic_notification)
            .setColor(0xFFEE1D52.toInt())
            .setContentTitle("Incoming $callTypeStr")
            .setContentText("$peerName is calling you on Social India")
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_CALL)
            .setAutoCancel(true)
            .setOngoing(true)
            .setSound(ringUri)
            .setVibrate(longArrayOf(1000, 1000, 1000, 1000, 1000))
            .setContentIntent(answerPendingIntent)
            .setFullScreenIntent(answerPendingIntent, true)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Decline", declinePendingIntent)
            .addAction(android.R.drawable.sym_action_call, "Answer", answerPendingIntent)

        notificationManager.notify(101, notificationBuilder.build())
    }
}
