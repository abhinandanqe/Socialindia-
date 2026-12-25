package com.example.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/**
 * Per-conversation custom quick-reaction emoji store (Instagram-style heart replacement).
 */
object ChatQuickReactionStore {
    private const val PREFS = "si_chat_quick_reaction"
    const val DEFAULT_EMOJI = "❤️"
    val PRESETS = listOf("❤️", "😂", "🔥", "👍", "😍", "🎉", "👏", "😮", "💯")

    fun conversationKey(uidA: String, uidB: String): String {
        val a = uidA.trim()
        val b = uidB.trim()
        return if (a <= b) "${a}_${b}" else "${b}_${a}"
    }

    fun get(context: Context, uidA: String, uidB: String): String {
        if (uidA.isBlank() || uidB.isBlank()) return DEFAULT_EMOJI
        return try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .getString(conversationKey(uidA, uidB), DEFAULT_EMOJI)
                ?.takeIf { it.isNotBlank() }
                ?: DEFAULT_EMOJI
        } catch (_: Throwable) {
            DEFAULT_EMOJI
        }
    }

    fun set(context: Context, uidA: String, uidB: String, emoji: String) {
        if (uidA.isBlank() || uidB.isBlank()) return
        val clean = emoji.trim().ifBlank { DEFAULT_EMOJI }
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(conversationKey(uidA, uidB), clean)
                .apply()
        } catch (_: Throwable) {
        }
    }
}

@Composable
fun QuickReactionPickerDialog(
    selectedEmoji: String,
    peerName: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Quick Reaction", fontWeight = FontWeight.Bold) },
        text = {
            Column(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = "Pick the default emoji used when you quick-react with $peerName.",
                    fontSize = 13.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(14.dp))
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(180.dp)
                ) {
                    items(ChatQuickReactionStore.PRESETS) { emoji ->
                        val isSelected = emoji == selectedEmoji
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(50.dp)
                                .clip(CircleShape)
                                .background(
                                    if (isSelected) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f)
                                    else MaterialTheme.colorScheme.surfaceVariant
                                )
                                .border(
                                    width = if (isSelected) 2.dp else 0.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else Color.Transparent,
                                    shape = CircleShape
                                )
                                .clickable { onSelect(emoji) }
                        ) {
                            Text(text = emoji, fontSize = 24.sp)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Done", fontWeight = FontWeight.SemiBold)
            }
        }
    )
}

/**
 * Persistent offline DM outbox item so text messages never vanish when connectivity drops.
 */
data class OfflineDmItem(
    val id: String = "outbox_${UUID.randomUUID()}",
    val conversationKey: String,
    val text: String,
    val replyToId: String? = null,
    val replyToText: String? = null,
    val createdAtMs: Long = System.currentTimeMillis(),
    val failed: Boolean = false
)

object OfflineDmOutboxStore {
    private const val PREFS = "si_offline_dm_outbox"
    private const val KEY_ITEMS = "items_json"
    private const val MAX_ITEMS = 50

    fun serialize(items: List<OfflineDmItem>): String {
        val arr = JSONArray()
        items.takeLast(MAX_ITEMS).forEach { item ->
            val obj = JSONObject()
            obj.put("id", item.id)
            obj.put("conversationKey", item.conversationKey)
            obj.put("text", item.text)
            if (item.replyToId != null) obj.put("replyToId", item.replyToId)
            if (item.replyToText != null) obj.put("replyToText", item.replyToText)
            obj.put("createdAtMs", item.createdAtMs)
            obj.put("failed", item.failed)
            arr.put(obj)
        }
        return arr.toString()
    }

    fun deserialize(raw: String?): List<OfflineDmItem> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            buildList(arr.length()) {
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    val id = obj.optString("id")
                    val conv = obj.optString("conversationKey")
                    val text = obj.optString("text")
                    if (id.isBlank() || conv.isBlank() || text.isBlank()) continue
                    add(
                        OfflineDmItem(
                            id = id,
                            conversationKey = conv,
                            text = text,
                            replyToId = obj.optString("replyToId").takeIf { it.isNotBlank() },
                            replyToText = obj.optString("replyToText").takeIf { it.isNotBlank() },
                            createdAtMs = obj.optLong("createdAtMs", 0L),
                            failed = obj.optBoolean("failed", false)
                        )
                    )
                }
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun readAll(context: Context): List<OfflineDmItem> {
        return try {
            val raw = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_ITEMS, null)
            deserialize(raw)
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private fun writeAll(context: Context, items: List<OfflineDmItem>) {
        try {
            context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
                .edit()
                .putString(KEY_ITEMS, serialize(items))
                .apply()
        } catch (_: Throwable) {
        }
    }

    fun loadForChat(context: Context, uidA: String, uidB: String): List<OfflineDmItem> {
        val key = ChatQuickReactionStore.conversationKey(uidA, uidB)
        return readAll(context).filter { it.conversationKey == key }
    }

    fun enqueue(context: Context, item: OfflineDmItem): List<OfflineDmItem> {
        val updated = (readAll(context).filterNot { it.id == item.id } + item).takeLast(MAX_ITEMS)
        writeAll(context, updated)
        return updated.filter { it.conversationKey == item.conversationKey }
    }

    fun remove(context: Context, itemId: String, uidA: String, uidB: String): List<OfflineDmItem> {
        val key = ChatQuickReactionStore.conversationKey(uidA, uidB)
        val updated = readAll(context).filterNot { it.id == itemId }
        writeAll(context, updated)
        return updated.filter { it.conversationKey == key }
    }

    fun markFailed(context: Context, itemId: String, failed: Boolean, uidA: String, uidB: String): List<OfflineDmItem> {
        val key = ChatQuickReactionStore.conversationKey(uidA, uidB)
        val updated = readAll(context).map { if (it.id == itemId) it.copy(failed = failed) else it }
        writeAll(context, updated)
        return updated.filter { it.conversationKey == key }
    }
}

@Composable
fun OfflineDmOutboxBubble(
    item: OfflineDmItem,
    onRetry: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.widthIn(max = 270.dp)) {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.primary.copy(alpha = if (item.failed) 0.55f else 0.72f),
                modifier = Modifier.clickable(enabled = item.failed) { onRetry() }
            ) {
                Text(
                    text = item.text.replace("[VANISH]", "").replace("[SPOILER]", "").trim(),
                    color = Color.White,
                    fontSize = 14.5.sp,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp)
                )
            }
            Spacer(modifier = Modifier.height(2.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (item.failed) {
                    Icon(
                        imageVector = Icons.Default.WifiOff,
                        contentDescription = null,
                        tint = Color(0xFFFF6B6B),
                        modifier = Modifier.size(12.dp)
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Queued offline • Tap retry",
                        fontSize = 11.sp,
                        color = Color(0xFFFF6B6B),
                        modifier = Modifier.clickable { onRetry() }
                    )
                    IconButton(onClick = onRetry, modifier = Modifier.size(22.dp)) {
                        Icon(Icons.Default.Refresh, contentDescription = "Retry send", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(14.dp))
                    }
                } else {
                    CircularProgressIndicator(modifier = Modifier.size(10.dp), strokeWidth = 1.5.dp, color = Color.Gray)
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(text = "Waiting to send…", fontSize = 11.sp, color = Color.Gray)
                }
                IconButton(onClick = onDelete, modifier = Modifier.size(22.dp)) {
                    Icon(Icons.Default.DeleteOutline, contentDescription = "Delete queued message", tint = Color.Gray, modifier = Modifier.size(14.dp))
                }
            }
        }
    }
}
