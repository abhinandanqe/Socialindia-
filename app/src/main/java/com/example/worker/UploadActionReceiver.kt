package com.example.worker

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.work.WorkManager
import com.example.model.GlobalUploadManager

/**
 * Handles Cancel and Retry actions directly from the ongoing background upload notification.
 */
class UploadActionReceiver : BroadcastReceiver() {

    companion object {
        const val ACTION_CANCEL_UPLOAD = "com.example.worker.ACTION_CANCEL_UPLOAD"
        const val ACTION_RETRY_UPLOAD = "com.example.worker.ACTION_RETRY_UPLOAD"
        const val EXTRA_UPLOAD_ID = "extra_upload_id"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
    }

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent == null) return
        val uploadId = intent.getStringExtra(EXTRA_UPLOAD_ID).orEmpty()
        val notifId = intent.getIntExtra(EXTRA_NOTIFICATION_ID, 0)
        if (uploadId.isBlank()) return

        when (intent.action) {
            ACTION_CANCEL_UPLOAD -> {
                WorkManager.getInstance(context).cancelUniqueWork("upload_$uploadId")
                if (notifId != 0) {
                    NotificationManagerCompat.from(context).cancel(notifId)
                }
                GlobalUploadManager.markCancelledByUser(context, uploadId)
            }
            ACTION_RETRY_UPLOAD -> {
                if (notifId != 0) {
                    NotificationManagerCompat.from(context).cancel(notifId)
                }
                GlobalUploadManager.retryUploadById(context, uploadId)
            }
        }
    }
}
