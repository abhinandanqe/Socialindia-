package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import com.example.model.FirebasePost
import com.example.model.RepositoryManager
import com.example.model.User
import com.example.utils.AppUpdateManager
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.delay
import kotlinx.coroutines.tasks.await
import java.util.Locale

data class PlatformPolicy(
    val until: Long = 0L,
    val message: String = "",
    val hidden: List<String> = emptyList()
) {
    fun maintenance(now: Long = System.currentTimeMillis()): Boolean = until > now

    fun blocks(title: String, artist: String): Boolean {
        if (hidden.isEmpty()) return false
        val hay = "$title $artist"
        return hidden.any { term -> !term.isBlank() && hay.contains(term, ignoreCase = true) }
    }
}

@Composable
fun platformPolicy(): PlatformPolicy {
    var state by remember { mutableStateOf(PlatformPolicy()) }
    DisposableEffect(Unit) {
        val reg = RepositoryManager.firestore
            .collection(AppUpdateManager.COLLECTION_APP_CONFIG)
            .document("platform_controls")
            .addSnapshotListener { snap, _ ->
                if (snap == null || !snap.exists()) {
                    state = PlatformPolicy()
                    return@addSnapshotListener
                }
                val until = snap.getLong("until") ?: 0L
                val message = snap.getString("message").orEmpty()
                val hiddenList = (snap.get("hidden") as? List<*>)
                    ?.mapNotNull { it?.toString()?.lowercase(Locale.ROOT) }
                    ?.distinct()
                    .orEmpty()
                state = PlatformPolicy(until = until, message = message, hidden = hiddenList)
            }
        onDispose { reg.remove() }
    }
    return state
}

@Composable
fun UnderMaintenance(admin: Boolean): Boolean {
    if (admin) return false
    val policy = platformPolicy()
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    if (!policy.maintenance(now)) return false

    LaunchedEffect(policy.until) {
        delay((policy.until - now).coerceAtLeast(500L))
        now = System.currentTimeMillis()
    }

    Surface(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text("Scheduled Maintenance", style = MaterialTheme.typography.headlineSmall)
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                policy.message.ifBlank { "Social India is briefly offline for maintenance." },
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
    return true
}

internal fun reviewKey(value: String): String {
    return value.trim().lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
}

internal fun reviewCandidates(users: List<User>): List<List<User>> {
    val buckets = linkedMapOf<String, MutableList<User>>()
    users.forEach { user ->
        val keys = listOf(reviewKey(user.username), reviewKey(user.email)).filter { it.length >= 4 }
        keys.forEach { key ->
            buckets.getOrPut(key) { mutableListOf() }.add(user)
        }
    }
    return buckets.values
        .map { it.distinctBy { u -> u.id } }
        .filter { it.size > 1 }
        .take(20)
}

@Composable
fun PlatformAdmin(users: List<User>) {
    val ctx = LocalContext.current
    val db = RepositoryManager.firestore
    val ref = remember {
        db.collection(AppUpdateManager.COLLECTION_APP_CONFIG).document("platform_controls")
    }
    val policy = platformPolicy()
    var message by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("") }
    var counts by remember { mutableStateOf<Map<String, Long>>(emptyMap()) }
    var confirm by remember { mutableStateOf(false) }
    val (busy, run) = rememberAction()
    val dupes = remember(users) { reviewCandidates(users) }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Text("Platform controls", style = MaterialTheme.typography.titleLarge)
        OutlinedTextField(
            value = message,
            onValueChange = { message = it.take(180) },
            label = { Text("Maintenance notice") },
            modifier = Modifier.fillMaxWidth()
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = confirm, onCheckedChange = { confirm = it })
            Text("Confirm 30-minute maintenance window for non-admins")
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    run {
                        ref.set(
                            mapOf(
                                "until" to System.currentTimeMillis() + 1_800_000L,
                                "message" to message.trim()
                            ),
                            SetOptions.merge()
                        ).await()
                    }
                },
                enabled = !busy && confirm
            ) {
                Text("Pause app (30m)")
            }
            TextButton(
                onClick = {
                    run {
                        ref.update("until", 0L).await()
                    }
                },
                enabled = !busy
            ) {
                Text("Resume app")
            }
        }
        HorizontalDivider()
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Collection counts", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
            TextButton(
                onClick = {
                    run {
                        val map = linkedMapOf<String, Long>()
                        listOf("users", "posts", "stories", "liveSessions").forEach { col ->
                            val snap = db.collection(col).count().get(AggregateSource.SERVER).await()
                            map[col] = snap.count
                        }
                        counts = map.toMap()
                    }
                },
                enabled = !busy
            ) {
                Text("Refresh")
            }
        }
        counts.forEach { (col, total) ->
            Text("$col: $total")
        }
        HorizontalDivider()
        Text("Audio picker hidden terms", style = MaterialTheme.typography.titleMedium)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(
                value = term,
                onValueChange = { term = it },
                label = { Text("Blocked term") },
                modifier = Modifier.weight(1f)
            )
            Button(
                onClick = {
                    val clean = term.trim().lowercase(Locale.ROOT)
                    if (clean.isNotBlank()) {
                        run {
                            ref.set(
                                mapOf("hidden" to FieldValue.arrayUnion(clean)),
                                SetOptions.merge()
                            ).await()
                            term = ""
                            ctx.notice("Picker updated")
                        }
                    }
                },
                enabled = !busy && term.isNotBlank()
            ) {
                Text("Hide")
            }
        }
        policy.hidden.forEach { item ->
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(item, modifier = Modifier.weight(1f))
                TextButton(
                    onClick = {
                        run {
                            ref.update("hidden", FieldValue.arrayRemove(item)).await()
                        }
                    },
                    enabled = !busy
                ) {
                    Text("Unhide")
                }
            }
        }
        HorizontalDivider()
        Text("Duplicate review candidates (${dupes.size})", style = MaterialTheme.typography.titleMedium)
        dupes.forEach { group ->
            Text(group.joinToString(" · ") { "@${it.username.ifBlank { it.id }}" })
        }
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }
}

internal fun watchBucket(watched: Long, duration: Long): Int {
    if (duration <= 0L) return 0
    return ((watched * 100L) / duration).toInt().coerceIn(0, 100)
}

@Composable
fun TrackRetention(player: Player, id: String, author: String) {
    val viewer = RepositoryManager.getCurrentUserId()
    if (viewer.isBlank() || id.isBlank() || author.isBlank() || viewer == author) return

    var lastWatchedMs by remember(player, id) { mutableLongStateOf(0L) }
    var lastDurationMs by remember(player, id) { mutableLongStateOf(0L) }
    LaunchedEffect(player, id) {
        while (true) {
            runCatching {
                val pos = player.currentPosition
                val dur = player.duration
                if (pos > lastWatchedMs) lastWatchedMs = pos
                if (dur > 0L) lastDurationMs = dur
            }
            kotlinx.coroutines.delay(1000L)
        }
    }

    DisposableEffect(player, id) {
        onDispose {
            val pos = runCatching { player.currentPosition }.getOrDefault(lastWatchedMs).coerceAtLeast(lastWatchedMs)
            val dur = runCatching { player.duration }.getOrDefault(lastDurationMs).let { if (it > 0L) it else lastDurationMs }
            val bucket = watchBucket(pos, dur)
            if (bucket >= 10) {
                RepositoryManager.launchSafeIO {
                    service151("retention", "post" to id, "bucket" to bucket)
                }
            }
        }
    }
}

@Composable
fun RetentionReport(posts: List<FirebasePost>) {
    var open by remember { mutableStateOf(false) }
    var rows by remember { mutableStateOf<List<Map<*, *>>?>(null) }
    val (busy, run) = rememberAction()

    TextButton(onClick = { open = true }) {
        Text("Reel retention report")
    }

    if (!open) return

    val clips = remember(posts) { posts.take(25) }
    ToolWindow(title = "Reel retention", onDismiss = { open = false }) {
        Button(
            onClick = {
                run {
                    val res = service151("report", "ids" to clips.map { it.id })
                    rows = rows(res)
                }
            },
            enabled = !busy && clips.isNotEmpty()
        ) {
            Text("Load retention metrics")
        }
        if (busy) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
        rows?.forEach { row ->
            val postId = row["id"]?.toString().orEmpty()
            val avg = (row["avgBucket"] as? Number)?.toInt() ?: 0
            val views = (row["views"] as? Number)?.toInt() ?: 0
            Text("$postId • $avg% avg watch ($views samples)")
        }
    }
}
