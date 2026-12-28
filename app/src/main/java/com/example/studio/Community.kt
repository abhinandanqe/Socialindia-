@file:OptIn(
    androidx.compose.material3.ExperimentalMaterial3Api::class,
    androidx.compose.foundation.layout.ExperimentalLayoutApi::class,
)

package com.example.studio

import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.model.RepositoryManager
import com.example.model.Video
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun CommentThanks(video: Video, uid: String) {
    if (!StudioClient.enabled || uid.isBlank() || uid == "anonymous_user" || video.id.isBlank())
        return
    key(video.id, uid) { ThanksContent(video, uid) }
}

@Composable
private fun ThanksContent(video: Video, uid: String) {
    val a = actions()
    var sheet by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<JSONObject?>(null) }
    var networkError by remember { mutableStateOf(false) }
    LaunchedEffect(a.revision) {
        networkError = false
        try {
            result = StudioClient.call("highlights", data("post" to video.id))
        } catch (e: CancellationException) {
            throw e
        } catch (e: StudioError) {
            result = null
        } catch (e: Exception) {
            result = null
            networkError = true
        }
    }
    val r = result
    if (networkError) TextButton(onClick = { a.revision++ }) { Text("Retry Thanks") }
    if (r == null) return
    val mine = r.optString("owner") == uid
    val highlights = r.list()
    val haptic = LocalHapticFeedback.current
    if (!mine && !r.optBoolean("sent")) {
        TextButton(
            onClick = {
                sheet = true
                a.error = ""
            },
            enabled = !a.busy,
            modifier = Modifier.padding(horizontal = 8.dp),
        ) {
            Icon(Icons.Rounded.Favorite, null)
            Text("  Thanks")
        }
    }
    AnimatedVisibility(visible = a.success == "Thanks sent", enter = scaleIn() + fadeIn()) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Rounded.Favorite, null, tint = MaterialTheme.colorScheme.primary)
            Text("  Thanks sent")
        }
    }
    if (highlights.isNotEmpty())
        LazyRow(
            Modifier.fillMaxWidth().padding(bottom = 6.dp),
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            items(highlights, key = { it.getString("sender") }) { item ->
                Surface(
                    Modifier.widthIn(max = 270.dp),
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            "♥ ${item.optInt("points")}   @${item.label("username")}" +
                                if (item.optBoolean("member")) " • Member" else "",
                            fontWeight = FontWeight.Bold,
                        )
                        Text(item.label("message"), maxLines = 4)
                        if (mine || item.optString("sender") == uid)
                            TextButton(
                                enabled = !a.busy,
                                onClick = {
                                    a.send(
                                        "hide",
                                        data(
                                            "post" to video.id,
                                            "sender" to item.getString("sender"),
                                        ),
                                    )
                                },
                            ) {
                                Text("Hide highlight")
                            }
                    }
                }
            }
        }
    if (!sheet && a.error.isNotBlank()) Text(a.error, color = MaterialTheme.colorScheme.error)
    if (sheet)
        ModalBottomSheet(onDismissRequest = { sheet = false }) {
            Column(
                Modifier.fillMaxWidth()
                    .imePadding()
                    .verticalScroll(rememberScrollState())
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AsyncImage(video.user.avatarUrl, null, Modifier.size(44.dp).clip(CircleShape))
                    Spacer(Modifier.width(12.dp))
                    Heading("Thank @${video.user.username}")
                }
                ThanksForm(a) { points, message ->
                    a.send(
                        "thanks",
                        data("post" to video.id, "points" to points, "message" to message),
                    ) {
                        sheet = false
                        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    }
                }
                TextButton(onClick = { sheet = false }, enabled = !a.busy) { Text("Cancel") }
            }
        }
}

@Composable
internal fun ThanksForm(a: StudioActions, send: (Int, String) -> Unit) {
    var points by remember { mutableIntStateOf(1) }
    var message by remember { mutableStateOf("") }
    Caption(
        "Free appreciation only. Points cannot be bought, transferred or redeemed. Your message is public."
    )
    Choices(
        listOf("1 heart", "3 hearts", "5 hearts"),
        if (points == 1) "1 heart" else "$points hearts",
    ) {
        points = it.first().digitToInt()
    }
    Field("Your message", message) { message = it }
    Panel {
        Caption("Highlighted comment preview")
        Text(
            "♥ $points   " + message.ifBlank { "Your message will appear here" },
            fontWeight = FontWeight.Bold,
        )
    }
    Feedback(a)
    Button(
        onClick = { send(points, message.trim()) },
        enabled = !a.busy && message.isNotBlank(),
        modifier = Modifier.fillMaxWidth().testTag("studio_send"),
    ) {
        Text("Send Thanks")
    }
}

@Composable
internal fun History(a: StudioActions) {
    var mode by remember { mutableStateOf("Received") }
    Choices(listOf("Received", "Sent"), mode) { mode = it }
    Page("history", data("sent" to (mode == "Sent")), a, "No Thanks here yet.") { entry ->
        Panel {
            Heading(
                "♥ ${entry.optInt("points")}  ·  " +
                    if (mode == "Sent") "To ${entry.label("owner")}"
                    else "@${entry.label("username")}"
            )
            Text(entry.label("message"))
            Caption("${java.util.Date(entry.optLong("at"))} · ${entry.label("post")}")
        }
    }
}

@Composable
internal fun Preferences(s: JSONObject, a: StudioActions) {
    var allow by remember { mutableStateOf(s.optBoolean("allowThanks", true)) }
    var open by remember { mutableStateOf(s.optBoolean("open", true)) }
    Panel {
        Heading("Community preferences")
        Toggle("Show Thanks on public posts", allow) { allow = it }
        Toggle("Open free community", open) { open = it }
        Caption("Available after approval. Membership is free. No paid features are connected.")
        Button(
            onClick = { a.send("preferences", data("allowThanks" to allow, "open" to open)) },
            enabled = !a.busy,
        ) {
            Text("Save preferences")
        }
    }
}

@Composable
internal fun CommunityEntry(owner: String) {
    if (!StudioClient.enabled || owner.isBlank()) return
    key(owner) { ProfileCommunity(owner) }
}

@Composable
private fun ProfileCommunity(owner: String) {
    val a = actions()
    var ready by remember { mutableStateOf<JSONObject?>(null) }
    var open by remember { mutableStateOf(false) }
    LaunchedEffect(a.revision) {
        try {
            ready = StudioClient.call("community", data("owner" to owner, "check" to true))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            ready = null
        }
    }
    val entry = ready ?: return
    val member = entry.optBoolean("member")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
            enabled = !a.busy,
            onClick = {
                if (member) open = true else a.send("join", data("owner" to owner)) { open = true }
            },
        ) {
            Text(if (member) "♥ Member" else "Join community")
        }
        TextButton(onClick = { open = true }) {
            Text(if (member) "View exclusive content" else "View benefits")
        }
    }
    if (!open) Feedback(a)
    if (open)
        ModalBottomSheet(onDismissRequest = { open = false }) {
            Column(
                Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Heading("Community · ${entry.optInt("members")} members")
                Text(
                    "Join for free to see member announcements and get a member badge on new Thanks."
                )
                Caption(
                    "Support this creator with free Thanks in the comments on eligible public posts."
                )
                Feedback(a)
                if (member) {
                    OutlinedButton(
                        enabled = !a.busy,
                        onClick = { a.send("leave", data("owner" to owner)) { open = false } },
                    ) {
                        Text("Leave community")
                    }
                    CommunityFeed(owner, a, false)
                } else
                    Button(
                        enabled = !a.busy,
                        onClick = { a.send("join", data("owner" to owner)) },
                    ) {
                        Text("Support creator · Join free")
                    }
            }
        }
}

@Composable
private fun CommunityFeed(owner: String, a: StudioActions, manage: Boolean) {
    Page("community", data("owner" to owner), a, "No announcements yet.") { row ->
        Panel {
            Heading(row.label("title"))
            Text(row.label("message"))
            Caption(java.util.Date(row.optLong("at")).toString())
            if (manage)
                TextButton(
                    onClick = { a.send("remove", data("target" to row.getString("id"))) },
                    enabled = !a.busy,
                ) {
                    Text("Remove post")
                }
        }
    }
}

@Composable
internal fun CommunityPublishing(a: StudioActions) {
    var kind by remember { mutableStateOf("Community post") }
    var message by remember { mutableStateOf("") }
    Panel {
        Heading("Members only")
        Choices(listOf("Community post", "Announcement"), kind) { kind = it }
        Field("Write to members", message, 600) { message = it }
        Button(
            onClick = {
                a.send("publish", data("title" to kind, "message" to message)) { message = "" }
            },
            enabled = !a.busy && message.isNotBlank(),
        ) {
            Text("Publish")
        }
    }
    CommunityFeed(RepositoryManager.getCurrentUserId(), a, true)
}

@Composable
internal fun Campaigns(a: StudioActions, approved: Boolean) {
    var selected by rememberSaveable { mutableStateOf("Campaigns") }
    Heading("Sponsorships")
    Caption("Proposals only. Budgets are illustrative and no transactions take place.")
    Choices(listOf("Campaigns", "Application history"), selected) { selected = it }
    val mine = selected != "Campaigns"
    Page("campaigns", data("mine" to mine), a, "No campaigns here yet.") { campaign ->
        Panel {
            var show by remember { mutableStateOf(false) }
            Heading(campaign.label("title"))
            Caption("Proposed budget · ₹${campaign.optLong("budget")}")
            TextButton(onClick = { show = !show }) {
                Text(if (show) "Close" else if (mine) "Track status" else "View campaign")
            }
            if (show) {
                if (mine) {
                    Status(campaign.label("status"))
                    Text(campaign.label("message"))
                    Caption(campaign.label("reason", "No review yet"))
                } else {
                    Text(campaign.label("requirements"))
                    if (approved) {
                        var budget by remember {
                            mutableStateOf(campaign.optLong("budget").toString())
                        }
                        var message by remember { mutableStateOf("") }
                        Field("Content proposal", message, 240) { message = it }
                        Field("Proposed budget in rupees", budget, 9, true) { budget = it }
                        Button(
                            enabled =
                                !a.busy && message.isNotBlank() && budget.toIntOrNull() != null,
                            onClick = {
                                a.send(
                                    "propose",
                                    data(
                                        "campaign" to campaign.getString("id"),
                                        "budget" to budget.toInt(),
                                        "message" to message,
                                    ),
                                ) {
                                    selected = "Application history"
                                }
                            },
                        ) {
                            Text("Submit proposal")
                        }
                    } else Caption("Studio approval required to apply.")
                }
            }
        }
    }
}
