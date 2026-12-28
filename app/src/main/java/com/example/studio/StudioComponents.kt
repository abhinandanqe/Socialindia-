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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlinx.coroutines.*
import org.json.JSONObject

internal class StudioActions(
    private val scope: CoroutineScope,
    private val submit: suspend (String, JSONObject) -> JSONObject = StudioClient::call,
) {
    var revision by mutableIntStateOf(0)
    var busy by mutableStateOf(false)
    var error by mutableStateOf("")
    var success by mutableStateOf("")
    private var pending: Pair<String, String>? = null

    fun send(op: String, body: JSONObject, done: () -> Unit = {}) {
        if (busy) return
        val snapshot = body.toString()
        val payload = op + snapshot
        val request =
            pending?.takeIf { it.first == payload }?.second ?: UUID.randomUUID().toString()
        pending = payload to request
        busy = true
        error = ""
        success = ""
        scope.launch {
            try {
                submit(op, JSONObject(snapshot).put("request", request))
                pending = null
                revision++
                success = if (op == "thanks") "Thanks sent" else "Saved"
                done()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // A failed retry (including an expired login) cannot tell us whether
                // the first submission committed. Keep its ID until success or an edit.
                error = e.feedback()
            } finally {
                busy = false
            }
        }
    }
}

@Composable
internal fun actions(): StudioActions {
    val scope = rememberCoroutineScope()
    return remember(scope) { StudioActions(scope) }
}

@Composable
internal fun Feedback(a: StudioActions) {
    if (a.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
    if (a.error.isNotEmpty()) Text(a.error, color = MaterialTheme.colorScheme.error)
    if (a.success.isNotEmpty()) Text(a.success, color = MaterialTheme.colorScheme.primary)
}

@Composable
internal fun Panel(content: @Composable ColumnScope.() -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(9.dp),
            content = content,
        )
    }
}

@Composable
internal fun Heading(title: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
}

@Composable
internal fun Caption(label: String) {
    Text(
        label,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
internal fun Status(text: String) {
    val tint =
        when (text) {
            "Approved",
            "Eligible",
            "Reviewed",
            "Active" -> Color(0xFF00865A)
            "Under Review",
            "Pending",
            "Awaiting review" -> Color(0xFFAC6900)
            "Suspended",
            "Revoked",
            "Rejected",
            "Flagged" -> MaterialTheme.colorScheme.error
            else -> MaterialTheme.colorScheme.primary
        }
    Surface(shape = RoundedCornerShape(12.dp), color = tint.copy(alpha = .12f)) {
        Row(Modifier.padding(10.dp, 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(9.dp).background(tint, CircleShape))
            Spacer(Modifier.width(8.dp))
            Text(text, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun Choices(list: List<String>, selected: String, change: (String) -> Unit) {
    val state = rememberLazyListState()
    LaunchedEffect(selected) {
        val index = list.indexOf(selected)
        if (index >= 0 && state.layoutInfo.visibleItemsInfo.none { it.index == index })
            state.scrollToItem(index)
    }
    LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(list, key = { it }) { item ->
            FilterChip(
                selected = item == selected,
                onClick = { change(item) },
                label = { Text(item) },
                modifier = Modifier.heightIn(min = 48.dp),
            )
        }
    }
}

@Composable
internal fun Hint(message: String) {
    Column(
        Modifier.fillMaxWidth().padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(
            Icons.Rounded.Insights,
            null,
            Modifier.size(36.dp),
            tint = MaterialTheme.colorScheme.primary,
        )
        Spacer(Modifier.height(8.dp))
        Caption(message)
    }
}

@Composable
internal fun Loading() {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        LinearProgressIndicator(Modifier.fillMaxWidth())
        repeat(2) {
            Box(
                Modifier.fillMaxWidth()
                    .height(74.dp)
                    .background(
                        MaterialTheme.colorScheme.surfaceContainerHigh,
                        RoundedCornerShape(18.dp),
                    )
            )
        }
    }
}

@Composable
internal fun resource(
    op: String,
    body: JSONObject,
    revision: Int,
    content: @Composable (JSONObject) -> Unit,
) {
    var retry by remember { mutableIntStateOf(0) }
    val request = body.toString()
    var value by remember(op, request, revision, retry) { mutableStateOf<JSONObject?>(null) }
    var error by remember(op, request, revision, retry) { mutableStateOf("") }
    LaunchedEffect(op, request, revision, retry) {
        try {
            value = StudioClient.call(op, body)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.feedback()
        }
    }
    val result = value
    when {
        result != null -> content(result)
        error.isNotBlank() ->
            Panel {
                Text(error)
                if (StudioClient.enabled || op == "summary" || op == "content")
                    OutlinedButton(onClick = { retry++ }) { Text("Retry") }
            }
        else -> Loading()
    }
}

// Maintain one bounded cursor page, even for long histories.
@Composable
internal fun Page(
    op: String,
    body: JSONObject,
    a: StudioActions,
    title: String,
    header: @Composable (JSONObject) -> Unit = {},
    itemContent: @Composable (JSONObject) -> Unit,
) {
    var cursors by
        remember(op, body.toString(), a.revision) { mutableStateOf(listOf<JSONObject>()) }
    val req = JSONObject(body.toString())
    cursors.lastOrNull()?.let {
        req.put("cursor", it.getString("id"))
        if (op != "content") req.put("after", it.getLong("at"))
    }
    resource(op, req, a.revision) { result ->
        header(result)
        val rows = result.list()
        if (rows.isEmpty()) Hint(title)
        rows.forEach { row -> key(row.optString("id"), a.revision) { itemContent(row) } }
        Row {
            if (cursors.isNotEmpty())
                TextButton(onClick = { cursors = cursors.dropLast(1) }) { Text("Previous") }
            if (result.optBoolean("more") && rows.isNotEmpty())
                TextButton(
                    onClick = {
                        val last = rows.last()
                        cursors =
                            cursors + data("id" to last.getString("id"), "at" to last.optLong("at"))
                    }
                ) {
                    Text("Next page")
                }
        }
    }
}

@Composable
internal fun Field(
    label: String,
    value: String,
    max: Int = 140,
    number: Boolean = false,
    change: (String) -> Unit,
) {
    OutlinedTextField(
        value = value,
        onValueChange = { if (it.length <= max && (!number || it.all(Char::isDigit))) change(it) },
        modifier = Modifier.fillMaxWidth(),
        label = { Text(label) },
        singleLine = true,
        keyboardOptions =
            androidx.compose.foundation.text.KeyboardOptions(
                keyboardType =
                    if (number) androidx.compose.ui.text.input.KeyboardType.Number
                    else androidx.compose.ui.text.input.KeyboardType.Text
            ),
    )
}

@Composable
internal fun Toggle(label: String, value: Boolean, change: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f))
        Switch(checked = value, onCheckedChange = change)
    }
}

@Composable
internal fun Metric(label: String, value: String, modifier: Modifier = Modifier) {
    Column(
        modifier
            .clip(RoundedCornerShape(16.dp))
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(14.dp)
    ) {
        Caption(label)
        Text(value, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleLarge)
    }
}

@Composable
internal fun Metrics(values: List<Pair<String, String>>) {
    values.chunked(2).forEach { pair ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            pair.forEach { (name, v) -> Metric(name, v, Modifier.weight(1f)) }
        }
    }
}
