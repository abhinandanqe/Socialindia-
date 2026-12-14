package com.example.calls

import android.util.Log
import com.example.model.RepositoryManager
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext

/**
 * Dual-user Firestore Call History & In-Chat Call Bubble writer.
 * Generates deterministic call IDs and writes one synced record per user so there are never duplicates,
 * strictly conforming to firestore.rules isValidCallHistoryEntry schema.
 */
object CallHistoryRepository {
    private const val TAG = "CallHistoryRepository"

    fun generateDeterministicCallId(uidA: String, uidB: String, startedAtMs: Long): String {
        val sorted = if (uidA <= uidB) "${uidA}_${uidB}" else "${uidB}_${uidA}"
        val bucket = startedAtMs / 3000L
        return "call_${sorted.replace(Regex("[^a-zA-Z0-9_]"), "_")}_$bucket"
    }

    /**
     * Records a completed, missed, declined, busy, or cancelled call for both [callerUid] and [receiverUid],
     * AND inserts one deterministic in-chat call bubble into the `chats` collection.
     */
    suspend fun recordSyncedCallResult(
        callId: String,
        callerUid: String,
        callerUsername: String,
        callerPhotoUrl: String,
        receiverUid: String,
        receiverUsername: String,
        receiverPhotoUrl: String,
        isVideo: Boolean,
        resultStatus: String, // "ended" (completed), "missed", "declined", "cancelled", "busy"
        durationSeconds: Long,
        timestampMs: Long = System.currentTimeMillis()
    ) = withContext(Dispatchers.IO) {
        if (callerUid.isBlank() || receiverUid.isBlank() || callId.isBlank()) return@withContext
        val safeStatus = when (resultStatus.lowercase()) {
            "completed", "ended" -> "ended"
            "missed" -> "missed"
            "declined", "rejected" -> "declined"
            "cancelled", "canceled" -> "cancelled"
            "busy" -> "busy"
            else -> "ended"
        }
        val safeDuration = durationSeconds.coerceAtLeast(0L)
        val callType = if (isVideo) "video" else "voice"

        // 1. Caller's history entry
        val callerEntry = hashMapOf<String, Any>(
            "callId" to callId,
            "callerId" to callerUid,
            "receiverId" to receiverUid,
            "callerUid" to callerUid,
            "receiverUid" to receiverUid,
            "peerUid" to receiverUid,
            "peerUsername" to receiverUsername.ifBlank { "User" }.take(120),
            "peerPhotoUrl" to receiverPhotoUrl.take(1024),
            "isVideo" to isVideo,
            "isOutgoing" to true,
            "callType" to callType,
            "status" to safeStatus,
            "duration" to safeDuration,
            "timestamp" to timestampMs
        )

        // 2. Receiver's history entry (mirror perspective)
        val receiverEntry = hashMapOf<String, Any>(
            "callId" to callId,
            "callerId" to callerUid,
            "receiverId" to receiverUid,
            "callerUid" to callerUid,
            "receiverUid" to receiverUid,
            "peerUid" to callerUid,
            "peerUsername" to callerUsername.ifBlank { "User" }.take(120),
            "peerPhotoUrl" to callerPhotoUrl.take(1024),
            "isVideo" to isVideo,
            "isOutgoing" to false,
            "callType" to callType,
            "status" to safeStatus,
            "duration" to safeDuration,
            "timestamp" to timestampMs
        )

        runCatching {
            RepositoryManager.firestore.collection("users")
                .document(callerUid)
                .collection("call_history")
                .document(callId)
                .set(callerEntry, SetOptions.merge())
                .await()
        }.onFailure { Log.w(TAG, "Failed writing caller call_history: ${it.message}") }

        runCatching {
            RepositoryManager.firestore.collection("users")
                .document(receiverUid)
                .collection("call_history")
                .document(callId)
                .set(receiverEntry, SetOptions.merge())
                .await()
        }.onFailure { Log.w(TAG, "Failed writing receiver call_history: ${it.message}") }

        // 3. One deterministic in-chat call bubble in `chats` (no duplicates on simultaneous hangup)
        val chatDocId = "call_msg_$callId"
        val label = when {
            safeStatus == "missed" -> "Missed Call"
            safeStatus == "declined" -> "Declined Call"
            safeStatus == "cancelled" -> "Canceled Call"
            safeDuration > 0L -> "Call"
            else -> "Canceled Call"
        }
        val payloadUrl = "call://$safeStatus|$safeDuration|$isVideo"
        val chatDoc = hashMapOf<String, Any?>(
            "id" to chatDocId,
            "senderId" to callerUid,
            "receiverId" to receiverUid,
            "message" to label,
            "mediaType" to "call",
            "mediaUrl" to payloadUrl,
            "videoDurationSeconds" to safeDuration.toInt(),
            "status" to "sent",
            "timestamp" to timestampMs,
            "isDeleted" to false
        )
        runCatching {
            RepositoryManager.firestore.collection("chats")
                .document(chatDocId)
                .set(chatDoc, SetOptions.merge())
                .await()
        }.onFailure { Log.w(TAG, "Failed writing chat call bubble: ${it.message}") }
    }

    suspend fun deleteCallHistoryEntry(userId: String, callId: String) = withContext(Dispatchers.IO) {
        if (userId.isBlank() || callId.isBlank()) return@withContext
        runCatching {
            RepositoryManager.firestore.collection("users")
                .document(userId)
                .collection("call_history")
                .document(callId)
                .delete()
                .await()
        }
    }

    suspend fun clearAllCallHistory(userId: String, callIds: List<String>) = withContext(Dispatchers.IO) {
        if (userId.isBlank() || callIds.isEmpty()) return@withContext
        val col = RepositoryManager.firestore.collection("users")
            .document(userId)
            .collection("call_history")
        callIds.chunked(400).forEach { chunk ->
            runCatching {
                val batch = RepositoryManager.firestore.batch()
                chunk.forEach { cid -> batch.delete(col.document(cid)) }
                batch.commit().await()
            }
        }
    }
}
