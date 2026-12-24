package com.example.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.FeedTopics
import com.example.model.RepositoryManager
import com.example.utils.BlendAndPostOrderManager
import com.example.utils.ReelsDiscoveryMode
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await

@Composable
internal fun TopicEditor(uid: String, dismiss: () -> Unit) {
    val context = LocalContext.current
    var more by remember(uid) { mutableStateOf("") }
    var less by remember(uid) { mutableStateOf("") }
    var loaded by remember(uid) { mutableStateOf(false) }
    var saving by remember(uid) { mutableStateOf(false) }
    var failure by remember(uid) { mutableStateOf("") }
    var reelsMode by remember { mutableStateOf(BlendAndPostOrderManager.getReelsMode(context)) }
    var blendInput by remember { mutableStateOf("") }
    var showResetConfirm by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val ref = remember(uid) {
        if (uid.isBlank()) {
            null
        } else {
            RepositoryManager.firestore
                .collection("users")
                .document(uid)
                .collection("settings")
                .document("privacy")
        }
    }

    LaunchedEffect(uid) {
        try {
            if (ref != null) {
                val topics = FeedTopics.from(ref.get().await().data)
                more = topics.more.joinToString(", ")
                less = topics.less.joinToString(", ")
                loaded = true
            } else {
                failure = "Sign in to manage topics."
            }
        } catch (_: Exception) {
            failure = "Couldn\u2019t load topics. Check your connection and permissions."
        }
    }

    val preferred = FeedTopics.parse(more)
    val reduced = FeedTopics.parse(less)
    val overlap = preferred.intersect(reduced.toSet())
    val tooLong = listOf(more, less).any { raw ->
        val items = raw.split(',', '\n', '\uFF0C').filter { it.isNotBlank() }
        items.size > 20 || items.any { it.trim().length > 48 }
    }

    if (showResetConfirm) {
        AlertDialog(
            onDismissRequest = { showResetConfirm = false },
            title = { Text("Reset recommendation topics?") },
            text = {
                Text(
                    "Clear More and Less topics across this account and leave Friends or Blend on this device. Hidden words, blocks, follows and history stay intact."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showResetConfirm = false
                        saving = true
                        scope.launch {
                            try {
                                if (ref != null && uid == RepositoryManager.getCurrentUserId()) {
                                    ref.set(
                                        mapOf("moreTopics" to emptyList<String>(), "lessTopics" to emptyList<String>()),
                                        SetOptions.merge()
                                    ).await()
                                }
                                more = ""
                                less = ""
                                blendInput = ""
                                reelsMode = ReelsDiscoveryMode.OFF
                                BlendAndPostOrderManager.clearLocalFriendsAndBlend(context)
                                Toast.makeText(context, "Recommendation topics reset", Toast.LENGTH_SHORT).show()
                            } catch (_: Exception) {
                                failure = "Couldn\u2019t reset topics. Check your connection."
                            } finally {
                                saving = false
                            }
                        }
                    }
                ) {
                    Text("Reset")
                }
            },
            dismissButton = {
                TextButton(onClick = { showResetConfirm = false }) { Text("Cancel") }
            }
        )
    }

    AlertDialog(
        onDismissRequest = dismiss,
        confirmButton = {
            Button(
                onClick = {
                    if (uid == RepositoryManager.getCurrentUserId() && ref != null) {
                        saving = true
                        failure = ""
                        scope.launch {
                            try {
                                ref.set(
                                    mapOf(
                                        "moreTopics" to preferred,
                                        "lessTopics" to reduced
                                    ),
                                    SetOptions.merge()
                                ).await()
                                BlendAndPostOrderManager.setReelsMode(context, reelsMode)
                                if (blendInput.isNotBlank()) {
                                    BlendAndPostOrderManager.saveBlend(context, preferred, blendInput)
                                }
                                dismiss()
                            } catch (_: Exception) {
                                failure = "Couldn\u2019t save your topics."
                            } finally {
                                saving = false
                            }
                        }
                    } else {
                        failure = "Sign in again to save."
                    }
                },
                enabled = loaded && !saving && !tooLong && overlap.isEmpty()
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = dismiss) {
                Text(if (saving) "Close" else "Cancel")
            }
        },
        title = { Text("Your algorithm • Friends & Blend") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "Reorder For You posts and Reels by words in captions, tags, music and places. Mutual follows, shared topics and recommendation reset.",
                    style = MaterialTheme.typography.bodyMedium
                )
                if (loaded) {
                    Text(
                        text = "Separate topics with commas. Up to 20 per list, 48 characters each.",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = more,
                        onValueChange = { more = it },
                        label = { Text("Show more") },
                        enabled = !saving,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = less,
                        onValueChange = { less = it },
                        label = { Text("Show less") },
                        enabled = !saving,
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                    if (overlap.isNotEmpty()) {
                        Text(
                            text = "Choose one list for ${overlap.first()}",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (tooLong) {
                        Text(
                            text = "Shorten your topic list to save.",
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    HorizontalDivider()
                    Text(
                        text = "Friends & Blend (on this device)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(
                            selected = reelsMode == ReelsDiscoveryMode.OFF,
                            onClick = { reelsMode = ReelsDiscoveryMode.OFF },
                            label = { Text("For You") }
                        )
                        FilterChip(
                            selected = reelsMode == ReelsDiscoveryMode.FRIENDS,
                            onClick = { reelsMode = ReelsDiscoveryMode.FRIENDS },
                            label = { Text("Friends") }
                        )
                        FilterChip(
                            selected = reelsMode == ReelsDiscoveryMode.BLEND,
                            onClick = { reelsMode = ReelsDiscoveryMode.BLEND },
                            label = { Text("Blend") }
                        )
                    }
                    Text(
                        text = when (reelsMode) {
                            ReelsDiscoveryMode.FRIENDS -> "Friends · mutual follows only"
                            ReelsDiscoveryMode.BLEND -> "Blend · shared topics"
                            ReelsDiscoveryMode.OFF -> "Default personalized feed"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (reelsMode == ReelsDiscoveryMode.BLEND) {
                        OutlinedTextField(
                            value = blendInput,
                            onValueChange = { blendInput = it },
                            label = { Text("Paste friend's SI-Blend/1 code") },
                            placeholder = { Text("SI-Blend/1 ...") },
                            enabled = !saving,
                            maxLines = 2,
                            modifier = Modifier.fillMaxWidth()
                        )
                        TextButton(
                            onClick = {
                                val code = BlendAndPostOrderManager.encodeBlendCode(preferred)
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("Social India Blend Code", code))
                                Toast.makeText(context, "Blend code copied!", Toast.LENGTH_SHORT).show()
                            },
                            enabled = preferred.isNotEmpty()
                        ) {
                            Text("Copy my SI-Blend/1 code")
                        }
                    }

                    HorizontalDivider()
                    Text(
                        text = "Voice translation: requires a supported device and online service. Review text before sharing.\nStory comments: requires server rollout.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(
                            onClick = {
                                more = ""
                                less = ""
                            },
                            enabled = !saving
                        ) {
                            Text("Clear lists")
                        }
                        TextButton(
                            onClick = { showResetConfirm = true },
                            enabled = !saving
                        ) {
                            Text("Reset all", color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
                if (failure.isNotEmpty()) {
                    Text(text = failure, color = MaterialTheme.colorScheme.error)
                }
                if ((!loaded && failure.isEmpty()) || saving) {
                    LinearProgressIndicator()
                }
            }
        }
    )
}
