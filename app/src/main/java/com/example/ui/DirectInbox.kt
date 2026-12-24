package com.example.ui

import android.content.Context
import android.content.SharedPreferences
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.MessageEntity
import com.example.model.RepositoryManager
import com.example.utils.InstagramFeaturesManager
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.MetadataChanges
import com.google.firebase.firestore.SetOptions

internal const val PRIMARY = "Primary"
internal const val GENERAL = "General"
internal const val REQUESTS = "Requests"
internal const val HIDDEN = "Hidden requests"

internal data class InboxPolicy(
    val folders: Map<String, String> = emptyMap(),
    val words: List<String> = emptyList(),
    val hideUnknown: Boolean = false,
    val privateChats: Set<String> = emptySet(),
    val loaded: Boolean = false,
    val filterAbuse: Boolean = true
) {
    fun sensitive(text: String): Boolean {
        return text.contains("[VANISH]") ||
            text.contains("[SPOILER]") ||
            text.contains("[View Once]") ||
            text.contains("[Allow Replay]") ||
            InstagramFeaturesManager.matchFilteredChatMessage(text, words, filterAbuse) != null
    }

    fun folder(
        peer: String,
        sent: Boolean,
        following: Boolean,
        incoming: List<String>
    ): String {
        val explicit = folders[peer]
        if (explicit == GENERAL || explicit == PRIMARY || explicit == HIDDEN) {
            return explicit
        }
        if (sent || following) return PRIMARY
        return if (hideUnknown || incoming.any { sensitive(it) }) HIDDEN else REQUESTS
    }

    fun canSendReceipt(peer: String, global: Boolean?, folder: String): Boolean {
        return loaded &&
            global == true &&
            !privateChats.contains(peer) &&
            (folder == PRIMARY || folder == GENERAL)
    }
}

internal data class DirectRow(
    val peer: String,
    val last: MessageEntity,
    val folder: String,
    val unread: Int,
    val concealed: Boolean
) {
    val request: Boolean
        get() = folder == REQUESTS || folder == HIDDEN

    fun subtitle(owner: String): String {
        if (folder == HIDDEN) return "Hidden message request"
        if (request) return "Message request"
        if (concealed) return "Message"

        val preview = when {
            last.isDeleted -> "Message removed"
            last.mediaType == "shared_audio" -> "Shared music"
            !last.sharedVideoId.isNullOrBlank() -> "Shared a post"
            last.mediaType.isNullOrBlank() || last.mediaType == "text" ->
                last.message.take(100).replace('\n', ' ')
            else -> when (last.mediaType) {
                "gif" -> "GIF"
                "image" -> "Photo"
                "video" -> "Video"
                "voice" -> "Voice message"
                else -> "Attachment"
            }
        }
        return (if (owner == last.senderId) "You · " else "") + preview
    }
}

internal fun directRows(
    owner: String,
    messages: List<MessageEntity>,
    following: Set<String>,
    policy: InboxPolicy,
    seen: Map<String, Long> = emptyMap()
): Map<String, DirectRow> {
    if (owner.isBlank()) return emptyMap()

    val grouped = messages
        .filter { (it.receiverId == owner || it.senderId == owner) && !it.isDeleted }
        .groupBy { if (it.senderId == owner) it.receiverId else it.senderId }
        .filterKeys { it.isNotBlank() && it != owner }

    return grouped.mapValues { (peer, thread) ->
        val incoming = thread.filter { it.receiverId == owner }
        val last = thread.maxBy { it.timestamp }
        val sent = thread.any { it.senderId == owner }
        val folder = policy.folder(
            peer = peer,
            sent = sent,
            following = following.contains(peer),
            incoming = incoming.map { it.message }
        )
        val unread = incoming.count { msg ->
            msg.status != "read" && msg.timestamp > (seen[peer] ?: -1L)
        }
        DirectRow(
            peer = peer,
            last = last,
            folder = folder,
            unread = unread,
            concealed = policy.sensitive(last.message)
        )
    }
}

private fun privacyRef(uid: String): DocumentReference =
    RepositoryManager.firestore
        .collection("users")
        .document(uid)
        .collection("settings")
        .document("privacy")

@Composable
internal fun inboxPolicy(uid: String): InboxPolicy {
    var policy by remember(uid) { mutableStateOf(InboxPolicy(hideUnknown = true)) }
    DisposableEffect(uid) {
        val listener = if (uid.isBlank()) {
            null
        } else {
            privacyRef(uid).addSnapshotListener(MetadataChanges.INCLUDE) { doc, error ->
                if (error != null || doc == null) {
                    policy = policy.copy(hideUnknown = true, loaded = false)
                    return@addSnapshotListener
                }
                val rawFolders = doc.get("dmFolders") as? Map<*, *>
                val folders = rawFolders?.entries
                    ?.mapNotNull { (k, v) -> if (k is String && v is String) k to v else null }
                    ?.toMap()
                    ?: emptyMap()
                fun strings(key: String): List<String> =
                    (doc.get(key) as? List<*>)?.filterIsInstance<String>().orEmpty()

                policy = InboxPolicy(
                    folders = folders,
                    words = strings("customBlockedWords"),
                    hideUnknown = doc.getBoolean("hideUnknownMessages") == true,
                    privateChats = strings("noReceiptPeers").toSet(),
                    loaded = !doc.metadata.isFromCache && !doc.metadata.hasPendingWrites(),
                    filterAbuse = doc.getBoolean("filterOffensiveComments") ?: true
                )
            }
        }
        onDispose { listener?.remove() }
    }
    return policy
}

internal fun changeInbox(context: Context, uid: String, key: String, value: Any) {
    if (uid.isBlank() || uid != RepositoryManager.getCurrentUserId()) return
    val app = context.applicationContext
    privacyRef(uid).set(mapOf(key to value), SetOptions.merge())
        .addOnFailureListener {
            Toast.makeText(app, "Couldn’t save inbox preferences", Toast.LENGTH_SHORT).show()
        }
}

internal fun moveChat(context: Context, uid: String, peer: String, target: String) {
    if (peer.isBlank() || target !in setOf(PRIMARY, GENERAL, HIDDEN)) return
    changeInbox(context, uid, "dmFolders", mapOf(peer to target))
}

@Composable
internal fun receiptSetting(uid: String): Boolean? {
    var enabled by remember(uid) { mutableStateOf<Boolean?>(null) }
    DisposableEffect(uid) {
        val listener = if (uid.isBlank()) {
            null
        } else {
            RepositoryManager.firestore
                .collection("users")
                .document(uid)
                .addSnapshotListener(MetadataChanges.INCLUDE) { doc, error ->
                    enabled = if (error == null &&
                        doc != null &&
                        doc.exists() &&
                        !doc.metadata.isFromCache &&
                        !doc.metadata.hasPendingWrites()
                    ) {
                        doc.getBoolean("allowReadReceipts") ?: true
                    } else {
                        null
                    }
                }
        }
        onDispose { listener?.remove() }
    }
    return enabled
}

@Composable
internal fun RequestPreview(
    owner: String,
    row: DirectRow,
    name: String,
    dismiss: () -> Unit
) {
    val context = LocalContext.current
    var reveal by remember(row.peer, row.folder) { mutableStateOf(row.folder == REQUESTS) }

    AlertDialog(
        onDismissRequest = dismiss,
        title = { Text("Message request from @$name") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(
                    text = "They won’t see a read receipt here. Accept to open the conversation.",
                    style = MaterialTheme.typography.bodySmall
                )
                if (!reveal) {
                    TextButton(onClick = { reveal = true }) {
                        Text("Reveal preview")
                    }
                } else {
                    val previewText = if (row.last.message.contains("[VANISH]") ||
                        row.last.message.contains("[View Once]")
                    ) {
                        "Private message"
                    } else {
                        row.last.message.take(260).ifBlank { "Attachment" }
                    }
                    Text(text = previewText, fontWeight = FontWeight.Medium)
                }
                if (row.folder != HIDDEN) {
                    TextButton(
                        onClick = {
                            moveChat(context, owner, row.peer, HIDDEN)
                            dismiss()
                        }
                    ) {
                        Text("Hide request")
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = {
                moveChat(context, owner, row.peer, PRIMARY)
                dismiss()
            }) {
                Text("Accept")
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text("Later")
            }
        }
    )
}

private fun readStore(context: Context, uid: String): SharedPreferences =
    context.applicationContext.getSharedPreferences("dm_seen_$uid", Context.MODE_PRIVATE)

internal fun rememberLocalRead(context: Context, uid: String, peer: String, time: Long) {
    if (uid.isBlank() || peer.isBlank() || time <= 0L) return
    val store = readStore(context, uid)
    if (time > store.getLong(peer, 0L)) {
        store.edit().putLong(peer, time).apply()
    }
}

@Composable
internal fun rememberSeen(uid: String): Map<String, Long> {
    val context = LocalContext.current
    val store = remember(uid) { readStore(context, uid) }
    fun snapshot(): Map<String, Long> = store.all.mapValues { (_, v) -> (v as? Long) ?: 0L }
    var seen by remember(store) { mutableStateOf(snapshot()) }
    DisposableEffect(store) {
        val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            seen = snapshot()
        }
        store.registerOnSharedPreferenceChangeListener(listener)
        onDispose { store.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return seen
}
