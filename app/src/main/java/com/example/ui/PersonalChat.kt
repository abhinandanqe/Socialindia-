package com.example.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.example.model.MessageEntity
import com.example.model.RepositoryManager
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.tasks.await

internal data class PersonalChat(
    val pins: List<String> = emptyList(),
    val alias: String = ""
)

internal fun personalChat(data: Map<String, Any?>?, peer: String, legacy: String): PersonalChat {
    val stored = (data?.get("myMessagePins") as? Map<*, *>)?.get(peer) as? List<*>
    val rawPins = stored?.filterIsInstance<String>() ?: listOf(legacy)
    val pins = rawPins.filter { it.isNotBlank() }.distinct().take(3)
    val alias = ((data?.get("myChatNames") as? Map<*, *>)?.get(peer) as? String).orEmpty().take(32)
    return PersonalChat(pins = pins, alias = alias)
}

internal fun modifyPins(current: List<String>, id: String, add: Boolean): List<String>? {
    if (id.isBlank()) return null
    if (!add) return current - id
    if (current.contains(id)) return current
    if (current.size >= 3) return null
    return listOf(id) + current
}

internal fun canPinInChat(message: MessageEntity, owner: String, peer: String): Boolean {
    val samePair = (message.senderId == owner && message.receiverId == peer) ||
        (message.senderId == peer && message.receiverId == owner)
    if (!samePair || message.id.isBlank() || message.isDeleted) return false
    if (message.status in setOf("failed", "sending")) return false
    val blockedMarkers = listOf("[VANISH]", "[SPOILER]", "[View Once]", "[Allow Replay]")
    return blockedMarkers.none { message.message.contains(it, ignoreCase = true) }
}

@Composable
internal fun rememberPersonalChat(owner: String, peer: String, legacy: String): PersonalChat {
    var data by remember(owner, peer) { mutableStateOf<Map<String, Any?>?>(null) }

    DisposableEffect(owner, peer) {
        val registration = if (owner.isBlank() || peer.isBlank()) {
            null
        } else {
            RepositoryManager.firestore
                .collection("users")
                .document(owner)
                .collection("settings")
                .document("privacy")
                .addSnapshotListener { snapshot, _ ->
                    data = snapshot?.data
                }
        }
        onDispose {
            registration?.remove()
        }
    }

    return remember(data, peer, legacy) {
        personalChat(data, peer, legacy)
    }
}

internal suspend fun editPersonalPin(
    context: Context,
    owner: String,
    peer: String,
    legacy: String,
    id: String,
    add: Boolean
) {
    val message = try {
        require(owner.isNotBlank() && peer.isNotBlank() && owner != peer)
        val db = RepositoryManager.firestore
        val ref = db.collection("users").document(owner).collection("settings").document("privacy")
        db.runTransaction { tx ->
            check(RepositoryManager.getCurrentUserId() == owner)
            val current = personalChat(tx.get(ref).data, peer, legacy).pins
            val updated = modifyPins(current, id, add)
                ?: return@runTransaction "Unpin a message first. Limit is three."
            tx.set(
                ref,
                mapOf("myMessagePins" to mapOf(peer to updated)),
                SetOptions.merge()
            )
            if (add) "Pinned for you" else "Unpinned for you"
        }.await()
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (_: Exception) {
        "Couldn't update pins. Check your connection."
    }
    Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
}

@Composable
internal fun AliasDialog(
    username: String,
    initial: String,
    close: () -> Unit,
    save: (String) -> Unit
) {
    var value by remember(username) { mutableStateOf(initial) }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .imePadding()
                .padding(20.dp),
            contentAlignment = Alignment.Center
        ) {
            Surface(
                modifier = Modifier
                    .widthIn(max = 420.dp)
                    .fillMaxWidth(),
                shape = MaterialTheme.shapes.extraLarge
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "Private nickname",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text("Only you see this in your chat with @$username. Clear to remove.")
                    OutlinedTextField(
                        value = value,
                        onValueChange = { if (it.length <= 32) value = it },
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text("Nickname") },
                        singleLine = true
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        TextButton(onClick = close) {
                            Text("Cancel")
                        }
                        Button(
                            onClick = { save(value.trim()) },
                            enabled = value.trim() != initial
                        ) {
                            Text("Save")
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun MyPinnedMessages(
    pins: List<String>,
    preview: (String) -> String?,
    jump: (String) -> Unit,
    remove: (String) -> Unit
) {
    if (pins.isEmpty()) return
    var selected by remember(pins) { mutableIntStateOf(0) }
    val id = pins[selected]
    val label = preview(id)

    Surface(color = MaterialTheme.colorScheme.surfaceContainerHigh) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.PushPin,
                contentDescription = null,
                modifier = Modifier.size(18.dp),
                tint = MaterialTheme.colorScheme.primary
            )
            Column(
                modifier = Modifier
                    .weight(1f)
                    .clickable(enabled = label != null, onClickLabel = "Go to message") {
                        jump(id)
                    }
                    .padding(10.dp)
            ) {
                Text(
                    text = "Pinned for you",
                    color = MaterialTheme.colorScheme.primary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = label ?: "Message unavailable",
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (pins.size > 1) {
                TextButton(onClick = { selected = (selected + 1) % pins.size }) {
                    Text("${selected + 1}/${pins.size} \u203A")
                }
            }
            IconButton(onClick = { remove(id) }) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Unpin for me",
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}
