package com.example.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.model.RepositoryManager
import com.example.model.Video
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.delay

internal data class SocialLists(
    val favorites: Set<String> = emptySet(),
    val hidden: Set<String> = emptySet(),
    val pins: List<String> = emptyList()
) {
    fun filter(videos: List<Video>, mode: String, following: Set<String>): List<Video> {
        val visible = videos.filter { !hidden.contains(it.id) }
        return when (mode) {
            "FOLLOWING" -> visible.filter { following.contains(it.userId) }
                .sortedByDescending { it.timestamp }
            "FAVORITES" -> visible.filter { favorites.contains(it.userId) }
                .sortedByDescending { it.timestamp }
            else -> visible
        }
    }

    fun <T> pinnedFirst(rows: List<T>, id: (T) -> String): List<T> {
        if (pins.isEmpty()) return rows
        return rows.sortedBy { row ->
            val index = pins.indexOf(id(row))
            if (index >= 0) index else pins.size
        }
    }
}

@Composable
internal fun rememberSocialLists(uid: String, inbox: Boolean = false): SocialLists {
    var lists by remember(uid, inbox) { mutableStateOf(SocialLists()) }
    DisposableEffect(uid, inbox) {
        val subscription = if (uid.isBlank()) {
            null
        } else {
            RepositoryManager.firestore
                .collection("users")
                .document(uid)
                .collection("settings")
                .document(if (inbox) "inbox" else "feed")
                .addSnapshotListener { doc, error ->
                    if (error != null || doc == null) return@addSnapshotListener
                    fun ids(field: String): List<String> =
                        (doc.get(field) as? List<*>)?.filterIsInstance<String>().orEmpty()
                    lists = SocialLists(
                        favorites = ids("favorites").toSet(),
                        hidden = ids("hidden").toSet(),
                        pins = ids("pins")
                    )
                }
        }
        onDispose { subscription?.remove() }
    }
    return lists
}

internal fun changeSocialList(
    context: Context,
    owner: String,
    field: String,
    id: String?,
    add: Boolean
) {
    val app = context.applicationContext
    if (owner.isBlank() || owner != RepositoryManager.getCurrentUserId()) {
        Toast.makeText(app, "Sign in to update preferences", Toast.LENGTH_SHORT).show()
        return
    }
    require(field in setOf("favorites", "hidden", "pins"))
    val value: Any = if (id == null && field == "hidden") {
        emptyList<String>()
    } else {
        val cleanId = id?.takeIf { it.isNotBlank() } ?: return
        if (add) FieldValue.arrayUnion(cleanId) else FieldValue.arrayRemove(cleanId)
    }
    RepositoryManager.firestore
        .collection("users")
        .document(owner)
        .collection("settings")
        .document(if (field == "pins") "inbox" else "feed")
        .set(mapOf(field to value), SetOptions.merge())
        .addOnFailureListener {
            Toast.makeText(
                app,
                "Couldn’t update preferences. Check access and try again.",
                Toast.LENGTH_SHORT
            ).show()
        }
}

@Composable
internal fun reelBreakReminder(
    active: Boolean,
    intervalMs: Long = 900_000L
): Boolean {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val state by lifecycle.currentStateFlow.collectAsState()
    var prompted by remember { mutableStateOf(false) }
    var resting by remember { mutableStateOf(false) }
    val foreground = state == Lifecycle.State.RESUMED

    LaunchedEffect(active, foreground, prompted) {
        if (active && foreground && !prompted) {
            delay(intervalMs)
            prompted = true
        }
    }

    if (prompted && active && foreground) {
        AlertDialog(
            onDismissRequest = { resting = true },
            title = {
                Text(if (resting) "Reels paused" else "Time for a break?")
            },
            text = {
                Text(
                    if (resting) {
                        "Come back whenever you’re ready."
                    } else {
                        "You’ve been in Reels for 15 minutes. Take a moment to rest your eyes."
                    }
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (resting) {
                            prompted = false
                            resting = false
                        } else {
                            resting = true
                        }
                    }
                ) {
                    Text(if (resting) "Resume Reels" else "Take a break")
                }
            },
            dismissButton = if (!resting) {
                {
                    TextButton(onClick = { prompted = false }) {
                        Text("Keep watching")
                    }
                }
            } else null
        )
    }
    return prompted
}
