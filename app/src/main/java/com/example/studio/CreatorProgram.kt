@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.studio

import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.RepositoryManager
import java.math.BigDecimal
import java.util.Date
import org.json.JSONObject

internal fun rupees(paise: Long) = "₹" + BigDecimal.valueOf(paise, 2).toPlainString()

@Composable
internal fun RewardCard(summary: JSONObject) {
    Panel {
        Heading("Creator rewards")
        if (summary.optBoolean("frozen")) Status("Suspended")
        Caption("Lifetime approvals · Includes settled rewards")
        AnimatedContent(summary.optLong("approved"), label = "Approved earnings") {
            Text(
                rupees(it),
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.Bold,
            )
        }
        Metrics(
            listOf(
                "Approved this month" to rupees(summary.optLong("monthly")),
                "Under review" to rupees(summary.optLong("pending")),
                "Paid" to rupees(summary.optLong("paid")),
                "Approved, unpaid" to rupees(summary.optLong("approved") - summary.optLong("paid")),
            )
        )
        Caption(
            "Amounts in INR · UTC month " +
                summary.optString("month") +
                ". Review amounts can change. Payouts are disabled."
        )
    }
}

@Composable
internal fun Earnings(a: StudioActions) {
    resource("program", data(), a.revision) { RewardCard(it) }
    var section by remember { mutableStateOf("Video rewards") }
    Choices(listOf("Video rewards", "Payment history"), section) { section = it }
    Page(
        if (section == "Video rewards") "myGrants" else "myPayments",
        data(),
        a,
        "No records yet.",
    ) { item ->
        Panel {
            Heading(item.label("title", item.label("post")))
            Status(item.label("status"))
            Caption(Date(item.optLong("at")).toString())
            if (item.optLong("amount") > 0 && item.optString("status") != "Rejected")
                Text(rupees(item.optLong("amount")))
            if (item.has("reason")) Text(item.label("reason"))
            Caption("Record · " + item.label("id"))
        }
    }
}

@Composable
internal fun VerificationCard(a: StudioActions, current: JSONObject) {
    val state = current.optString("status", "Not submitted")
    Panel {
        Heading("Blue tick verification")
        Status(state)
        Text(
            "Apply for an identity review. Approval requires independent identity confirmation and a moderator decision."
        )
        Caption(
            "Do not upload ID documents to your profile or send them by message. Creator rewards require a separate approval."
        )
        if (current.has("reason")) Text(current.label("reason"))
        if (state != "Approved" && state != "Pending") {
            Button(enabled = !a.busy, onClick = { a.send("requestBlue", data()) }) {
                Text(if (state == "Not submitted") "Apply for verification" else "Apply again")
            }
        }
    }
}

@Composable
internal fun Identity(a: StudioActions) {
    resource("program", data(), a.revision) {
        VerificationCard(a, it.optJSONObject("identity") ?: JSONObject())
    }
}

@Composable
internal fun VerificationPage(onBack: () -> Unit) {
    val a = actions()
    Surface(Modifier.fillMaxSize()) {
        Column(
            Modifier.statusBarsPadding().padding(16.dp).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            TextButton(onClick = onBack) { Text("Back") }
            Feedback(a)
            if (StudioClient.enabled) {
                Identity(a)
                OutlinedButton(onClick = { a.revision++ }) { Text("Refresh status") }
            } else
                Hint(
                    "Secure verification is currently unavailable. No documents are being collected."
                )
        }
    }
}

@Composable
internal fun OwnerLibrary(a: StudioActions) {
    val owner = RepositoryManager.getCurrentUserId()
    resource("program", data(), a.revision) { result ->
        val flags = result.optJSONObject("features") ?: JSONObject()
        if (!flags.optBoolean("subscription"))
            Hint("Subscriber plans require an approved blue tick and creator access.")
        else {
            val plan = result.optJSONObject("plan") ?: JSONObject()
            var title by remember { mutableStateOf(plan.optString("title")) }
            var benefit by remember { mutableStateOf(plan.optString("benefit")) }
            var days by remember { mutableStateOf(plan.optInt("days", 30).toString()) }
            var enabled by remember { mutableStateOf(plan.optBoolean("enabled")) }
            Panel {
                Heading("Free subscription")
                Caption(
                    "No automatic renewals or payments. Plan length changes apply to new subscriptions."
                )
                Toggle("Accept subscribers", enabled) { enabled = it }
                Field("Plan title", title, 70) { title = it }
                Field("Benefits", benefit, 240) { benefit = it }
                Field("Days · 1 to 365", days, 3, true) { days = it }
                Button(
                    enabled =
                        !a.busy &&
                            title.isNotBlank() &&
                            benefit.isNotBlank() &&
                            (days.toIntOrNull() ?: 0) in 1..365,
                    onClick = {
                        a.send(
                            "setPlan",
                            data(
                                "enabled" to enabled,
                                "title" to title,
                                "benefit" to benefit,
                                "days" to days.toInt(),
                            ),
                        )
                    },
                ) {
                    Text("Save plan")
                }
            }
            resource("benefits", data("owner" to owner), a.revision) {
                Caption(it.label("subscribers") + " unexpired subscriptions")
            }
        }
        if (!result.optBoolean("storage"))
            Hint("Protected uploads need private storage on the Studio server.")
    }
    Heading("My subscriptions")
    Page("mySubscriptions", data(), a, "No subscriptions yet.") { r ->
        Panel {
            val creator = r.getString("owner")
            Caption(creator + " · " + Date(r.optLong("expires")))
            SubscriberEntry(creator)
            if (r.optBoolean("active")) {
                OutlinedButton(
                    enabled = !a.busy,
                    onClick = { a.send("unsubscribe", data("target" to creator)) },
                ) {
                    Text("End subscription")
                }
            }
        }
    }
    Library(owner, a, true)
}

@Composable
internal fun ProgramAdminHeader(r: JSONObject, queue: String, a: StudioActions) {
    val budget = r.optJSONObject("budget") ?: return
    Metrics(
        listOf(
            "Verified" to r.label("verified"),
            "Viral videos" to r.label("viral"),
            "Trending reels" to r.label("trendingReels"),
            "Pending rewards" to r.label("pendingGrants"),
            "Approved rewards" to r.label("approvedGrants"),
            "Monthly budget" to rupees(budget.optLong("limit")),
            "Remaining" to rupees(budget.optLong("limit") - budget.optLong("used")),
            "Subscriptions" to r.label("subscriptions"),
        )
    )
    if (queue != "grants") return
    var open by remember { mutableStateOf(false) }
    OutlinedButton(onClick = { open = !open }) {
        Text(if (open) "Close controls" else "Monthly budget & thresholds")
    }
    if (open)
        Panel {
            Heading("Reward policy · " + r.label("month"))
            val fields =
                linkedMapOf(
                    "limit" to "Monthly limit in paise",
                    "trend" to "Trending · daily viewers",
                    "viral" to "Viral · daily viewers",
                    "shareBps" to "Future creator share · 0 to 10000 bps",
                )
            val state = remember {
                mutableStateMapOf<String, String>().apply {
                    fields.keys.forEach { put(it, budget.optString(it)) }
                }
            }
            fields.forEach { (k, title) ->
                Field(title, state[k].orEmpty(), 11, true) { state[k] = it }
            }
            val bps = state["shareBps"]?.toIntOrNull() ?: 0
            Caption(
                "Creator ${bps/100.0}% · Platform ${(10000-bps)/100.0}%. Subscriptions are free."
            )
            Button(
                enabled = !a.busy && state.values.all { it.toLongOrNull() != null },
                onClick = {
                    val b = data("target" to r.getString("month"))
                    state.forEach { (k, v) -> b.put(k, v.toLong()) }
                    a.send("setBudget", b)
                },
            ) {
                Text("Save monthly policy")
            }
        }
}

@Composable
internal fun ProgramAdminRow(queue: String, row: JSONObject, a: StudioActions) {
    val target = row.getString("id")
    val status = row.optString("status")
    val haptic = LocalHapticFeedback.current
    fun action(op: String, body: JSONObject) {
        a.send(op, body.put("target", target)) {
            haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        }
    }
    if (queue == "creators" || queue == "access" && row.optBoolean("verified")) {
        val keys =
            if (queue == "creators") listOf("frozen")
            else listOf("subscription", "photo", "video", "reel", "story", "insights")
        keys.forEach { k ->
            Toggle(
                if (k == "frozen") "Suspend reward approvals" else "Enable " + k,
                row.optBoolean(k),
            ) {
                action(
                    if (k == "frozen") "freezeGrants" else "switchFeature",
                    data("feature" to k, "enabled" to it),
                )
            }
        }
    }
    if (queue == "vault" && !row.optBoolean("removed"))
        OutlinedButton(onClick = { action("takeDown", data()) }, enabled = !a.busy) {
            Text("Remove access")
        }
    if (queue == "contracts")
        Caption("Subscriber " + row.label("member") + " · Ends " + Date(row.optLong("expires")))
    if (queue == "plans") Caption(row.label("benefit") + " · " + row.optInt("days") + " days")
    if (row.has("amount")) Text(rupees(row.optLong("amount")))
    val grant = queue == "grants"
    if (grant) {
        Heading(if (row.optBoolean("viral")) "Viral" else "Trending")
        Caption(
            row.label("type") +
                " · " +
                row.label("qualified") +
                " daily viewers at detection · " +
                row.label("date")
        )
        TextButton(
            onClick = {
                com.example.ui.GlobalState.pendingDeepLinkRoute.value =
                    "post_detail/" + row.getString("post")
            }
        ) {
            Text("Open video for review")
        }
    }
    val decisions =
        when {
            grant && status in listOf("Pending", "Under Review") ->
                listOf("Under Review", "Approved", "Rejected")
            queue == "identities" && status == "Pending" -> listOf("Approved", "Rejected")
            queue == "identities" && status == "Approved" -> listOf("Revoked")
            else -> return
        }
    var reason by remember { mutableStateOf("") }
    var amount by remember {
        mutableStateOf(row.optLong("amount").takeIf { it > 0 }?.toString().orEmpty())
    }
    var confirm by remember { mutableStateOf("") }
    if (grant) {
        Field("Proposed reward in paise", amount, 9, true) { amount = it }
        Caption("Amount · " + rupees(amount.toLongOrNull() ?: 0))
    }
    Field("Reason shown to creator", reason, 180) { reason = it }
    decisions.forEach { state ->
        OutlinedButton(
            enabled =
                !a.busy &&
                    reason.isNotBlank() &&
                    (!grant || state != "Approved" || (amount.toLongOrNull() ?: 0) > 0),
            onClick = { confirm = state },
        ) {
            Text(
                when (state) {
                    "Under Review" -> "Hold"
                    "Approved" -> "Approve"
                    "Rejected" -> "Reject"
                    else -> "Revoke"
                }
            )
        }
    }
    if (confirm.isNotEmpty())
        AlertDialog(
            onDismissRequest = { confirm = "" },
            title = { Text("Confirm decision") },
            text = {
                Text(
                    confirm +
                        " · " +
                        row.label("title", target) +
                        (if (grant && confirm != "Rejected")
                            " · " + rupees(amount.toLongOrNull() ?: 0)
                        else "") +
                        "\n" +
                        reason
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        action(
                            if (grant) "judgeGrant" else "blueDecision",
                            data(
                                "status" to confirm,
                                "amount" to (amount.toLongOrNull() ?: 0),
                                "reason" to reason,
                            ),
                        )
                        confirm = ""
                    }
                ) {
                    Text("Confirm")
                }
            },
            dismissButton = { TextButton(onClick = { confirm = "" }) { Text("Cancel") } },
        )
}
