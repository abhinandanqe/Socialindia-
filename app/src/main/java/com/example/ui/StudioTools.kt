package com.example.ui

import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.provider.CalendarContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.example.model.RepositoryManager
import com.google.firebase.functions.FirebaseFunctions
import com.google.firebase.functions.FirebaseFunctionsException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject
import java.text.DateFormat
import java.util.Calendar
import java.util.Date

object LiveDiary {
    private fun prefs(ctx: Context, uid: String) =
        ctx.getSharedPreferences("studio_151_$uid", Context.MODE_PRIVATE)

    fun read(ctx: Context, uid: String): List<JSONObject> {
        val raw = prefs(ctx, uid).getString("events", "[]") ?: "[]"
        val rows = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
        return (0 until rows.length()).mapNotNull { idx -> rows.optJSONObject(idx) }
    }

    fun load(ctx: Context, uid: String): List<JSONObject> = read(ctx, uid)

    fun save(ctx: Context, uid: String, entries: List<JSONObject>) {
        prefs(ctx, uid).edit().putString("events", JSONArray(entries).toString()).apply()
    }

    fun record(ctx: Context, uid: String, room: String, title: String, start: Long, mins: Double) {
        if (uid.isBlank() || start <= 0L) return
        val row = JSONObject()
            .put("id", room)
            .put("title", title)
            .put("at", start)
            .put("seconds", (60.0 * mins).toLong())
        val existing = read(ctx, uid).filterNot { it.optString("id") == room }
        save(ctx, uid, listOf(row) + existing)
    }
}

fun Context.notice(msg: String) {
    Toast.makeText(this, msg, Toast.LENGTH_SHORT).show()
}

@Composable
fun ToolWindow(
    title: String,
    onDismiss: () -> Unit,
    body: @Composable ColumnScope.() -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text("Close")
            }
        },
        title = { Text(title) },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                body()
            }
        }
    )
}

fun timeLabel(time: Long): String {
    return DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT).format(Date(time))
}

@Composable
fun PickMoment(time: Long, onPick: (Long) -> Unit) {
    val ctx = LocalContext.current
    val cal = remember(time) { Calendar.getInstance().apply { timeInMillis = time } }
    TextButton(onClick = {
        DatePickerDialog(
            ctx,
            { _, year, month, day ->
                TimePickerDialog(
                    ctx,
                    { _, hour, minute ->
                        cal.set(year, month, day, hour, minute, 0)
                        cal.set(Calendar.MILLISECOND, 0)
                        onPick(cal.timeInMillis)
                    },
                    cal.get(Calendar.HOUR_OF_DAY),
                    cal.get(Calendar.MINUTE),
                    false
                ).show()
            },
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH),
            cal.get(Calendar.DAY_OF_MONTH)
        ).show()
    }) {
        Text(timeLabel(time))
    }
}

@Composable
fun LivePlanner(activity: LiveActivity, title: String, useTitle: (String) -> Unit) {
    val ctx = LocalContext.current
    val uid = RepositoryManager.auth.currentUser?.uid ?: "guest"
    var open by remember { mutableStateOf(false) }
    var silent by remember(activity) { mutableStateOf(activity.silentLive) }
    var practice by remember(activity) { mutableStateOf(activity.practiceOnly) }
    var name by remember(title) { mutableStateOf(title) }
    var next by remember { mutableLongStateOf(System.currentTimeMillis() + 3_600_000L) }
    var rows by remember(uid) { mutableStateOf(LiveDiary.load(ctx, uid)) }
    var attach by remember { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            runCatching {
                ctx.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                val updated = rows.map { item ->
                    if (item.optString("id") == attach) {
                        JSONObject(item.toString()).put("video", uri.toString())
                    } else {
                        item
                    }
                }
                LiveDiary.save(ctx, uid, updated)
                rows = updated.toList()
            }.onFailure {
                ctx.notice("Choose a recording saved on this phone")
            }
        }
    }

    TextButton(onClick = { open = true }) {
        Text(if (practice) "Practice only" else "Public", color = Color.White)
    }

    if (!open) return

    ToolWindow(title = "Live options", onDismiss = { open = false }) {
        Text("Practice keeps the camera local. Public rooms can be discovered even when alerts are off.")
        Row {
            Checkbox(
                checked = silent,
                onCheckedChange = {
                    silent = it
                    activity.silentLive = it
                }
            )
            Text("Skip follower alerts", modifier = Modifier.padding(top = 12.dp))
        }
        OutlinedTextField(
            value = name,
            onValueChange = { name = it.take(80) },
            label = { Text("Event title") },
            modifier = Modifier.fillMaxWidth()
        )
        PickMoment(next) { next = it }
        Button(onClick = {
            if (next <= System.currentTimeMillis()) {
                ctx.notice("Choose a future time")
                return@Button
            }
            val id = "${System.currentTimeMillis()}"
            val clean = name.trim().ifEmpty { "Live room" }
            val entry = JSONObject()
                .put("id", id)
                .put("title", clean)
                .put("time", next)
                .put("practice", practice)
                .put("silent", silent)
            val updated = listOf(entry) + rows
            LiveDiary.save(ctx, uid, updated)
            rows = updated
            val calIntent = Intent(Intent.ACTION_INSERT).apply {
                data = CalendarContract.Events.CONTENT_URI
                putExtra(CalendarContract.Events.TITLE, clean)
                putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME, next)
                putExtra(CalendarContract.EXTRA_EVENT_END_TIME, next + 3_600_000L)
            }
            runCatching { ctx.startActivity(calIntent) }
            ctx.notice("Saved on this device")
        }) {
            Text("Save scheduled live")
        }
        Row {
            Checkbox(
                checked = practice,
                onCheckedChange = {
                    practice = it
                    activity.practiceOnly = it
                }
            )
            Text("Practice mode", modifier = Modifier.padding(top = 12.dp))
        }
        rows.forEach { row ->
            val id = row.optString("id")
            val rowTitle = row.optString("title", "Live room")
            val rowTime = row.optLong("time", 0L)
            val videoUri = row.optString("video", "")
            Text(
                text = if (rowTime > 0L) "$rowTitle • ${timeLabel(rowTime)}" else rowTitle,
                style = MaterialTheme.typography.titleSmall,
                modifier = Modifier.padding(top = 8.dp)
            )
            Row {
                TextButton(onClick = {
                    useTitle(rowTitle)
                    open = false
                }) {
                    Text("Use title")
                }
                TextButton(onClick = {
                    attach = id
                    picker.launch(arrayOf("video/*"))
                }) {
                    Text(if (videoUri.isBlank()) "Attach recording" else "Change recording")
                }
                TextButton(onClick = {
                    val remaining = rows.filterNot { it.optString("id") == id }
                    LiveDiary.save(ctx, uid, remaining)
                    rows = remaining
                }) {
                    Text("Remove entry")
                }
            }
        }
    }
}

suspend fun service151(action: String, vararg fields: Pair<String, Any?>): Map<*, *> {
    val payload = hashMapOf<String, Any?>("action" to action)
    fields.forEach { (k, v) -> if (v != null) payload[k] = v }
    val result = FirebaseFunctions.getInstance("asia-south1")
        .getHttpsCallable("socialTools")
        .call(payload)
        .await()
        .data
    return result as? Map<*, *> ?: emptyMap<Any?, Any?>()
}

fun rows(map: Map<*, *>): List<Map<*, *>> {
    val list = map["items"] as? List<*> ?: return emptyList()
    return list.mapNotNull { it as? Map<*, *> }
}

@Composable
fun rememberAction(): Pair<Boolean, (suspend () -> Unit) -> Unit> {
    val scope = rememberCoroutineScope()
    val ctx = LocalContext.current
    var busy by remember { mutableStateOf(false) }
    val runner: (suspend () -> Unit) -> Unit = remember(scope, ctx) {
        { block ->
            if (!busy) {
                busy = true
                scope.launch {
                    try {
                        block()
                    } catch (c: CancellationException) {
                        throw c
                    } catch (e: Exception) {
                        val code = (e as? FirebaseFunctionsException)?.code?.name
                        val msg = when (code) {
                            "INVALID_ARGUMENT", "FAILED_PRECONDITION" -> "Check the account, time or invitation."
                            "PERMISSION_DENIED" -> "Access denied. Check permissions or membership."
                            "NOT_FOUND" -> "Item or server feature unavailable"
                            else -> "Could not connect or save. Check service availability."
                        }
                        ctx.notice(msg)
                    } finally {
                        busy = false
                    }
                }
            }
        }
    }
    return busy to runner
}

fun validSchedule(time: Long, now: Long): Boolean {
    return time >= now + 60_000L && time <= now + 29L * 86_400_000L
}

@Composable
fun ScheduleMessages(peer: String, close: () -> Unit) {
    var message by remember(peer) { mutableStateOf("") }
    var at by remember(peer) { mutableLongStateOf(System.currentTimeMillis() + 3_600_000L) }
    var scheduledRows by remember(peer) { mutableStateOf<List<Map<*, *>>?>(null) }
    val (busy, run) = rememberAction()
    val ctx = LocalContext.current

    suspend fun loadScheduled() {
        scheduledRows = rows(service151("scheduled", "peer" to peer))
    }

    LaunchedEffect(peer) {
        run { loadScheduled() }
    }

    ToolWindow(title = "Scheduled messages", onDismiss = close) {
        Text("Text only in existing conversations. Choose a time within 29 days. Delivery can be delayed.")
        OutlinedTextField(
            value = message,
            onValueChange = { message = it.take(1000) },
            modifier = Modifier.fillMaxWidth(),
            label = { Text("Message") },
            maxLines = 5
        )
        PickMoment(at) { at = it }
        Button(
            onClick = {
                if (!validSchedule(at, System.currentTimeMillis())) {
                    ctx.notice("Choose 1 minute to 29 days ahead")
                    return@Button
                }
                run {
                    service151(
                        "schedule",
                        "peer" to peer,
                        "body" to message.trim(),
                        "time" to at
                    )
                    message = ""
                    ctx.notice("Message scheduled")
                    loadScheduled()
                }
            },
            enabled = !busy && message.isNotBlank() && scheduledRows != null
        ) {
            Text("Schedule send")
        }
        if (busy) {
            LinearProgressIndicator()
        }
        if (scheduledRows == null && !busy) {
            TextButton(onClick = { run { loadScheduled() } }) {
                Text("Retry loading")
            }
        }
        scheduledRows?.forEach { row ->
            val timeVal = (row["time"] as? Number)?.toLong() ?: 0L
            Text("${timeLabel(timeVal)} · ${row["body"]}")
            TextButton(
                onClick = {
                    run {
                        service151("cancel", "id" to row["id"]?.toString())
                        loadScheduled()
                    }
                },
                enabled = !busy
            ) {
                Text("Cancel send")
            }
        }
    }
}
