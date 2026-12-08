package com.example.notification

import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import com.example.R
import com.example.model.RepositoryManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Handles 1-tap "Follow back" action directly from Android Follow notifications.
 */
class FollowBackReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_FOLLOW_BACK = "com.example.notification.ACTION_FOLLOW_BACK"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val EXTRA_TARGET_UID = "extra_target_uid"
        const val EXTRA_TARGET_USERNAME = "extra_target_username"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null || intent.action != ACTION_FOLLOW_BACK) return
        val targetUid = intent.getStringExtra(EXTRA_TARGET_UID)?.trim().orEmpty()
        val targetUsername = intent.getStringExtra(EXTRA_TARGET_USERNAME)?.trim().orEmpty().ifBlank { "Creator" }
        val notificationId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        val currentUserId = RepositoryManager.getCurrentUserId()
        if (currentUserId.isBlank() || targetUid.isBlank() || currentUserId == targetUid) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                RepositoryManager.socialRepository.followUser(
                    followerId = currentUserId,
                    followingId = targetUid
                )
                val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                val confirm = NotificationCompat.Builder(context, SocialIndiaNotificationManager.CHANNEL_FOLLOWS_V2)
                    .setSmallIcon(R.drawable.ic_notification)
                    .setColor(0xFFEE1D52.toInt())
                    .setContentTitle("Followed back")
                    .setContentText("You are now following @$targetUsername ✓")
                    .setTimeoutAfter(3000)
                    .setAutoCancel(true)
                    .build()
                nm?.notify(notificationId, confirm)
            } catch (e: Exception) {
                android.util.Log.e("FollowBackReceiver", "Follow back failed", e)
            } finally {
                pendingResult.finish()
            }
        }
    }
}
