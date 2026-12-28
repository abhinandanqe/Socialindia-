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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZoneOffset
import kotlinx.coroutines.*
import org.json.JSONObject

private val tabs =
    linkedMapOf(
        "overview" to "Overview",
        "content" to "Content",
        "analytics" to "Analytics",
        "monetization" to "Monetization",
        "audience" to "Audience",
        "rewards" to "Earnings",
        "verification" to "Verification",
        "exclusive" to "Exclusive",
        "support" to "Support history",
        "settings" to "Settings",
    )

internal fun studioRoute(tab: String?) =
    "creator_studio/" + (tab?.takeIf { it in tabs } ?: "overview")

internal fun progress(have: Long, need: Long) =
    if (need <= 0L) 1f else (have.toFloat() / need).coerceIn(0f, 1f)

internal fun validDates(start: String, end: String, today: LocalDate): Boolean =
    runCatching {
            val first = LocalDate.parse(start)
            val last = LocalDate.parse(end)
            first <= last && last <= today && first >= last.minusDays(89)
        }
        .getOrDefault(false)

@Composable
internal fun CreatorStudio(initial: String, back: () -> Unit) {
    val available = remember {
        if (StudioClient.enabled) tabs
        else tabs.filterKeys { it in setOf("overview", "content", "analytics", "audience") }
    }
    var tab by
        rememberSaveable(initial) {
            mutableStateOf(initial.takeIf { it in available } ?: "overview")
        }
    val a = actions()
    val today = LocalDate.now(ZoneOffset.UTC)
    var start by rememberSaveable { mutableStateOf(today.minusDays(27).toString()) }
    var end by rememberSaveable { mutableStateOf(today.toString()) }
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Creator Studio", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = back) { Icon(Icons.Rounded.ArrowBack, "Back") }
                },
                actions = {
                    IconButton(onClick = { a.revision++ }) {
                        Icon(Icons.Rounded.Refresh, "Refresh report")
                    }
                },
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize().padding(horizontal = 16.dp)) {
            Choices(available.values.toList(), available.getValue(tab)) { name ->
                tab = available.entries.first { it.value == name }.key
                a.success = ""
                a.error = ""
            }
            Feedback(a)
            if (!StudioClient.enabled)
                Caption("Read-only preview • Based on your profile and published posts.")
            key(tab) {
                Column(
                    Modifier.fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .padding(vertical = 12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (tab) {
                        "content" ->
                            Page("content", data(), a, "Published posts will appear here.") {
                                MediaPanel(it, a)
                            }
                        "support" -> History(a)
                        "verification" -> Identity(a)
                        "exclusive" -> OwnerLibrary(a)
                        "rewards" -> Earnings(a)
                        else -> {
                            if (StudioClient.enabled && (tab == "analytics" || tab == "overview"))
                                Dates(start, end, today) { s, e ->
                                    start = s
                                    end = e
                                }
                            resource("summary", data("start" to start, "end" to end), a.revision) {
                                summary ->
                                when (tab) {
                                    "overview",
                                    "analytics" -> {
                                        if (tab == "overview")
                                            Overview(summary) { tab = "monetization" }
                                        if (StudioClient.enabled) {
                                            if (tab == "analytics") RangeReport(summary)
                                            Chart(summary)
                                        } else if (tab == "analytics") {
                                            Heading("Post analytics")
                                            Metric(
                                                "Total reported views",
                                                summary.label("reportedViews"),
                                                Modifier.fillMaxWidth(),
                                            )
                                            Text(
                                                "Select Content for views by post. Historical Studio activity requires a connected server."
                                            )
                                            Button(onClick = { tab = "content" }) {
                                                Text("Open content")
                                            }
                                        }
                                    }
                                    "monetization" ->
                                        if (StudioClient.enabled) {
                                            Eligibility(summary, a)
                                            Campaigns(a, summary.optString("status") == "Approved")
                                        } else
                                            Hint(
                                                "Requirements will appear when Studio is connected."
                                            )
                                    "audience" -> {
                                        if (!StudioClient.enabled) {
                                            Heading("Audience")
                                            Metric(
                                                "Followers",
                                                summary.label("followers"),
                                                Modifier.fillMaxWidth(),
                                            )
                                        } else
                                            Metrics(
                                                listOf(
                                                    "Followers" to summary.label("followers"),
                                                    "Community members" to
                                                        summary.label(
                                                            "members",
                                                            if (StudioClient.enabled) "0" else "—",
                                                        ),
                                                    "Unique supporters" to
                                                        summary.label(
                                                            "supporters",
                                                            if (StudioClient.enabled) "0" else "—",
                                                        ),
                                                    "Thanks" to
                                                        summary.label(
                                                            "thanks",
                                                            if (StudioClient.enabled) "0" else "—",
                                                        ),
                                                )
                                            )
                                        if (
                                            summary.optString("status") == "Approved" &&
                                                summary.optBoolean("open", true)
                                        )
                                            CommunityPublishing(a)
                                    }
                                    "settings" ->
                                        if (StudioClient.enabled) Preferences(summary, a)
                                        else Hint("Connect Studio to manage community settings.")
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(36.dp))
                }
            }
        }
    }
}

@Composable
internal fun Overview(s: JSONObject, manage: () -> Unit) {
    val configured = s.has("config")
    val empty = if (configured) "0" else "—"
    Column(
        Modifier.fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(
                Brush.linearGradient(
                    listOf(
                        MaterialTheme.colorScheme.primaryContainer,
                        MaterialTheme.colorScheme.secondaryContainer,
                    )
                )
            )
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(
            "SOCIAL INDIA  /  CREATOR",
            letterSpacing = 1.5.sp,
            style = MaterialTheme.typography.labelMedium,
        )
        Heading(if (configured) "Creator performance" else "Your channel")
        if (configured) Status(s.label("status"))
        if (configured) Button(onClick = manage) { Text("View requirements") }
    }
    Metrics(
        listOf(
                "Total reported views" to s.label("reportedViews"),
                if (configured) "Qualified views" to s.label("views", empty) else null,
                "Total followers" to s.label("followers"),
                if (configured) "Unique viewers" to s.label("unique", "0") else null,
                if (configured)
                    "Watch time" to "${s.optLong("seconds")/60}m ${s.optLong("seconds")%60}s"
                else null,
                if (configured) "Total supporters" to s.label("supporters", empty) else null,
            )
            .filterNotNull()
    )
    if (configured) RewardCard(s)
}

@Composable
private fun Dates(start: String, end: String, today: LocalDate, change: (String, String) -> Unit) {
    var custom by rememberSaveable { mutableStateOf(false) }
    val presets = listOf(7L, 28L, 90L)
    val match =
        presets.firstOrNull {
            today.minusDays(it - 1).toString() == start && end == today.toString()
        }
    Choices(
        presets.map { "$it days" } + "Custom",
        if (match == null || custom) "Custom" else "$match days",
    ) {
        custom = it == "Custom"
        if (!custom)
            change(
                today.minusDays(it.substringBefore(" ").toLong() - 1).toString(),
                today.toString(),
            )
    }
    if (custom) {
        var first by remember { mutableStateOf(start) }
        var last by remember { mutableStateOf(end) }
        Field("Start YYYY-MM-DD", first, 10) { first = it }
        Field("End YYYY-MM-DD", last, 10) { last = it }
        Button(
            onClick = {
                change(first, last)
                custom = false
            },
            enabled = validDates(first, last, today),
        ) {
            Text("Apply dates")
        }
        Caption("Up to 90 days, UTC")
    }
}

@Composable
internal fun RangeReport(s: JSONObject) {
    val days = s.list("timeline")
    val views = days.sumOf { it.optLong("views") }
    val seconds = days.sumOf { it.optLong("seconds") }
    Heading("Selected period")
    Metrics(
        listOf(
            "Qualified views" to views.toString(),
            "Watch time" to "${seconds/60}m ${seconds%60}s",
            "Thanks" to days.sumOf { it.optLong("thanks") }.toString(),
        )
    )
}

@Composable
private fun Chart(s: JSONObject) {
    var metric by rememberSaveable { mutableStateOf("Views") }
    val field =
        when (metric) {
            "Thanks" -> "thanks"
            "Seconds" -> "seconds"
            else -> "views"
        }
    val points =
        remember(s, field) {
            val recorded =
                s.list("timeline").associate { it.getString("date") to it.optLong(field) }
            val end = LocalDate.parse(s.getString("end"))
            generateSequence(LocalDate.parse(s.getString("start"))) { it.plusDays(1) }
                .takeWhile { it <= end }
                .take(90)
                .map { it.toString() to (recorded[it.toString()] ?: 0L) }
                .toList()
        }
    if (points.isEmpty()) return
    var selected by remember(points) { mutableIntStateOf(points.lastIndex) }
    Panel {
        Heading("Activity · ${points.sumOf { it.second }}")
        Caption("${s.getString("start")}  —  ${s.getString("end")}  UTC")
        Choices(listOf("Views", "Seconds", "Thanks"), metric) { metric = it }
        val max = points.maxOf { it.second }.coerceAtLeast(1L)
        if (points.all { it.second == 0L }) Hint("No recorded activity in these dates.")
        else {
            Row(Modifier.fillMaxWidth().height(112.dp), verticalAlignment = Alignment.Bottom) {
                points.forEachIndexed { i, p ->
                    Box(
                        Modifier.weight(1f).fillMaxHeight().clickable { selected = i },
                        contentAlignment = Alignment.BottomCenter,
                    ) {
                        Box(
                            Modifier.fillMaxWidth(.8f)
                                .fillMaxHeight(progress(p.second, max))
                                .background(
                                    if (selected == i) MaterialTheme.colorScheme.primary
                                    else MaterialTheme.colorScheme.primary.copy(alpha = .42f),
                                    RoundedCornerShape(6.dp),
                                )
                        )
                    }
                }
            }
            if (points.size > 1)
                Slider(
                    value = selected.toFloat(),
                    onValueChange = { selected = it.toInt().coerceIn(points.indices) },
                    valueRange = 0f..points.lastIndex.toFloat(),
                    steps = points.size - 2,
                )
            Text("${points[selected].first} · ${points[selected].second} $metric")
        }
    }
}

@Composable
private fun Eligibility(s: JSONObject, a: StudioActions) {
    val c = s.getJSONObject("config")
    val status = s.label("status")
    var show by remember { mutableStateOf(true) }
    Panel {
        Heading("Creator application")
        Status(status)
        Caption("Account · ${s.label("account")}    Policy · ${s.label("policy")}")
        if (s.optString("reason").isNotBlank()) Text(s.getString("reason"))
        TextButton(onClick = { show = !show }) {
            Text(if (show) "Hide requirements" else "View requirements")
        }
        if (show) {
            listOf(
                    Triple(
                        "Verified follow records",
                        s.optLong("qualifiedFollowers"),
                        c.optLong("followers"),
                    ),
                    Triple("Qualified views", s.optLong("views"), c.optLong("views")),
                    Triple("Watch minutes", s.optLong("seconds") / 60, c.optLong("minutes")),
                )
                .forEach { (name, have, need) ->
                    Text("$name   $have / $need")
                    val pct by animateFloatAsState(progress(have, need), label = name)
                    LinearProgressIndicator(progress = { pct }, modifier = Modifier.fillMaxWidth())
                }
            Caption(
                "A qualified view requires ten seconds of playback. Only one view per viewer and video counts per UTC day. Approval requires manual policy review."
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (s.optBoolean("eligible") && status in listOf("Eligible", "Rejected"))
                Button(enabled = !a.busy, onClick = { a.send("apply", data()) }) {
                    Text(if (status == "Rejected") "Apply again" else "Apply now")
                }
            OutlinedButton(onClick = { a.revision++ }) { Text("Check eligibility") }
            if (status in listOf("Approved", "Rejected", "Pending", "Suspended")) {
                var open by remember { mutableStateOf(false) }
                TextButton(onClick = { open = true }) { Text("View application") }
                if (open)
                    AlertDialog(
                        onDismissRequest = { open = false },
                        title = { Text(status) },
                        text = {
                            Text(
                                "Policy · ${s.label("policy")}\n${s.label("reason","Awaiting an administrator review")}"
                            )
                        },
                        confirmButton = { TextButton(onClick = { open = false }) { Text("Close") } },
                    )
            }
        }
    }
}

@Composable
internal fun MediaPanel(row: JSONObject, a: StudioActions) {
    var expanded by remember { mutableStateOf(false) }
    val ok =
        row.optBoolean("public") &&
            row.optString("type").lowercase() in listOf("video", "reel") &&
            row.optBoolean("approvedCreator")
    val status = row.label("status", if (ok) "Not reviewed" else "Not eligible")
    Panel {
        Heading(row.label("title", "Video"))
        Caption("${row.label("type")} · ${row.label("reported")} reported views")
        if (StudioClient.enabled) Status(status)
        TextButton(onClick = { expanded = !expanded }) {
            Text(if (expanded) "Hide details" else "View analytics & details")
        }
        if (expanded) {
            Caption("Content ID · ${row.label("id")}")
            if (StudioClient.enabled) {
                Text(
                    "${row.optLong("views")} qualified views · ${row.optLong("seconds")} seconds watched"
                )
                Text("Copyright check · ${row.label("copyright","Awaiting review")}")
                Text("Unique viewers · " + row.label("unique", "0"))
                if (row.optBoolean("insights")) {
                    resource("engagement", data("post" to row.getString("id")), a.revision) { report
                        ->
                        Metrics(
                            listOf(
                                "Likes" to report.label("likes"),
                                "Comments" to report.label("comments"),
                                "Sharers" to report.label("shares"),
                                "Engagement" to report.label("rate"),
                            )
                        )
                        Caption(
                            "Likes, comments and sharers per reported view. These figures never determine a grant."
                        )
                    }
                }
                if (row.optString("reason").isNotBlank()) Text(row.optString("reason"))
                if (!ok) Caption("Review requires an approved creator and a public video.")
            } else Caption("Existing reported views are separate from qualified Studio activity.")
        }
        if (ok && StudioClient.enabled && status !in listOf("Pending", "Approved")) {
            Button(
                enabled = !a.busy,
                onClick = { a.send("review", data("post" to row.getString("id"))) },
            ) {
                Text("Request editorial review")
            }
        }
    }
}

@Composable
internal fun VideoStudioAction(id: String) {
    if (!StudioClient.enabled) return
    var open by remember(id) { mutableStateOf(false) }
    TextButton(onClick = { open = true }) {
        Icon(Icons.Rounded.Analytics, null)
        Text(" Creator Studio")
    }
    if (open)
        ModalBottomSheet(onDismissRequest = { open = false }) {
            val a = actions()
            Column(Modifier.padding(16.dp).verticalScroll(rememberScrollState())) {
                Feedback(a)
                resource("content", data("post" to id), a.revision) { r ->
                    r.list().firstOrNull()?.let { MediaPanel(it, a) } ?: Hint("Content unavailable")
                }
            }
        }
}
