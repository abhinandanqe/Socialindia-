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
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.*
import org.json.JSONObject

@Composable
internal fun StudioAdmin() {
    val a = actions()
    var queue by rememberSaveable { mutableStateOf("Applications") }
    Surface(Modifier.fillMaxSize()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Heading("Creator monetization")
            Caption("Studio role and recent multi-factor sign-in required.")
            Choices(
                listOf(
                    "Applications",
                    "Reviews",
                    "Grants",
                    "Identities",
                    "Access",
                    "Plans",
                    "Contracts",
                    "Vault",
                    "Ledger",
                    "Payments",
                    "Proposals",
                    "Campaigns",
                    "Flags",
                    "Creators",
                    "Audit",
                    "Controls",
                ),
                queue,
            ) {
                queue = it
            }
            Feedback(a)
            key(queue) {
                Column(
                    Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    if (queue == "Controls")
                        resource("admin", data(), a.revision) {
                            AdminControls(it.getJSONObject("config"), a)
                        }
                    else
                        Page(
                            "admin",
                            data("queue" to queue.lowercase()),
                            a,
                            "Nothing in this queue.",
                            header = { r ->
                                val totals = r.optJSONObject("totals") ?: JSONObject()
                                Metrics(
                                    listOf(
                                        "Studio creators" to r.label("total"),
                                        "Eligible at last check" to r.label("eligible"),
                                        "Approved" to r.label("approved"),
                                        "Pending" to r.label("pending"),
                                        "Suspended" to r.label("suspended"),
                                        "Qualified views" to totals.label("views", "0"),
                                        "Thanks" to totals.label("thanks", "0"),
                                    )
                                )
                                ProgramAdminHeader(r, queue.lowercase(), a)
                                if (queue == "Campaigns") NewCampaign(a)
                            },
                        ) { row ->
                            AdminRow(queue.lowercase(), row, a)
                        }
                }
            }
        }
    }
}

@Composable
private fun AdminControls(c: JSONObject, a: StudioActions) {
    var enabled by remember { mutableStateOf(c.getBoolean("enabled")) }
    var support by remember { mutableStateOf(c.getBoolean("support")) }
    val fields =
        mapOf(
            "followers" to "Minimum followers",
            "views" to "Minimum views",
            "minutes" to "Minimum watch minutes",
            "limit" to "Thanks per day (1–30)",
        )
    val values =
        remember(c) {
            mutableStateMapOf<String, String>().apply {
                fields.keys.forEach { put(it, c.getStringOrNumber(it)) }
            }
        }
    Panel {
        Toggle("Enable Creator Studio", enabled) { enabled = it }
        Toggle("Allow free Thanks", support) { support = it }
        fields.forEach { (k, label) ->
            Field(label, values.getValue(k), 9, true) { values[k] = it }
        }
        Button(
            enabled =
                !a.busy &&
                    values.all { it.value.toIntOrNull() != null } &&
                    (values["limit"]?.toIntOrNull() ?: 0) in 1..30,
            onClick = {
                val body = data("enabled" to enabled, "support" to support)
                values.forEach { (k, v) -> body.put(k, v.toInt()) }
                a.send("configure", body)
            },
        ) {
            Text("Save controls")
        }
    }
}

private fun JSONObject.getStringOrNumber(k: String) = get(k).toString()

@Composable
private fun NewCampaign(a: StudioActions) {
    var title by remember { mutableStateOf("") }
    var description by remember { mutableStateOf("") }
    var budget by remember { mutableStateOf("") }
    Panel {
        Heading("Publish campaign brief")
        Field("Name", title, 80) { title = it }
        Field("Requirements", description, 240) { description = it }
        Field("Illustrative budget in rupees", budget, 9, true) { budget = it }
        Button(
            enabled =
                !a.busy &&
                    title.isNotBlank() &&
                    description.isNotBlank() &&
                    budget.toIntOrNull() != null,
            onClick = {
                a.send(
                    "campaign",
                    data(
                        "title" to title,
                        "requirements" to description,
                        "budget" to budget.toInt(),
                    ),
                )
            },
        ) {
            Text("Publish brief")
        }
    }
}

@Composable
private fun AdminRow(queue: String, row: JSONObject, a: StudioActions) {
    val status = row.optString("status")
    val target = row.getString("id")
    Panel {
        Heading(row.label("title", row.label("owner", target)))
        if (status.isNotBlank()) Status(status)
        Caption(java.util.Date(row.optLong("at")).toString())
        for (field in
            listOf(
                "owner",
                "actor",
                "target",
                "post",
                "message",
                "reason",
                "requirements",
                "budget",
                "followers",
                "views",
                "seconds",
                "count",
                "proposals",
                "accepted",
                "config",
            )) {
            if (row.has(field) && row.optString(field).isNotBlank())
                Text("${field.replaceFirstChar{it.uppercase()}} · ${row.optString(field)}")
        }
        ProgramAdminRow(queue, row, a)
        if (queue == "flags" && status == "Open")
            Button(enabled = !a.busy, onClick = { a.send("resolve", data("target" to target)) }) {
                Text("Mark reviewed")
            }
        val outcomes =
            when {
                queue in listOf("applications", "reviews", "proposals") && status == "Pending" ->
                    listOf("Approved", "Rejected")
                queue == "applications" && status == "Approved" -> listOf("Suspended")
                queue == "applications" && status == "Suspended" -> listOf("Approved")
                else -> emptyList()
            }
        if (outcomes.isNotEmpty()) {
            if (queue == "reviews") {
                TextButton(
                    onClick = {
                        com.example.ui.GlobalState.pendingDeepLinkRoute.value =
                            "post_detail/" + row.optString("post")
                    }
                ) {
                    Text("Open content for review")
                }
            }
            var reason by remember { mutableStateOf("") }
            Field("Review note", reason) { reason = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                outcomes.forEach { next ->
                    OutlinedButton(
                        enabled = !a.busy && reason.isNotBlank(),
                        onClick = {
                            a.send(
                                "decide",
                                data(
                                    "target" to target,
                                    "queue" to queue,
                                    "status" to next,
                                    "reason" to reason,
                                ),
                            )
                        },
                    ) {
                        Text(
                            when (next) {
                                "Rejected" -> "Reject"
                                "Suspended" -> "Suspend"
                                else -> if (status == "Suspended") "Restore" else "Approve"
                            }
                        )
                    }
                }
            }
        }
    }
}
