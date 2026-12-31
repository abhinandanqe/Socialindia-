package com.example.ui.chat

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.example.R
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@Stable
internal class MessageSelection {
    var ids by mutableStateOf(emptySet<String>())
        private set
    var undo by mutableStateOf(emptySet<String>())
        private set
    var busy by mutableStateOf(false)
        private set
    var confirm by mutableStateOf(false)
    var failed by mutableStateOf(false)
    private var picking by mutableStateOf(false)
    val selecting get() = picking || ids.isNotEmpty()
    fun begin() {
        if (busy) return
        reset()
        picking = true
    }
    fun toggle(id: String) {
        if (busy || id.isBlank() || (id !in ids && ids.size >= 250)) return
        undo = emptySet()
        failed = false
        ids = if (id in ids) ids - id else ids + id
    }
    fun reset() {
        if (busy) return
        picking = false
        ids = emptySet()
        undo = emptySet()
        confirm = false
        failed = false
    }
    suspend fun commit(change: suspend (Set<String>, Boolean) -> Set<String>) {
        if (busy) return
        val hide = selecting
        val snapshot = if (hide) ids else undo
        if (snapshot.isEmpty()) return
        confirm = false
        busy = true
        failed = false
        try {
            val changed = change(snapshot, hide)
            undo = if (hide) changed else emptySet()
            picking = false
            ids = emptySet()
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (_: Exception) {
            failed = true
        } finally {
            busy = false
        }
    }
}

@Composable
internal fun SelectableMessage(selection: MessageSelection, id: String, position: Int, content: @Composable () -> Unit) {
    if (!selection.selecting) {
        content()
        return
    }
    val checked = id in selection.ids
    val label = stringResource(R.string.message_position, position)
    Box {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked, onCheckedChange = null, modifier = Modifier.size(48.dp))
            Box(Modifier.weight(1f).clearAndSetSemantics { }) { content() }
        }
        Box(Modifier.matchParentSize()
            .toggleable(checked, !selection.busy && id.isNotBlank(), Role.Checkbox) { selection.toggle(id) }
            .semantics { contentDescription = label })
    }
}

@Composable
internal fun SelectionBar(state: MessageSelection, change: suspend (Set<String>, Boolean) -> Set<String>) {
    val scope = rememberCoroutineScope()
    LaunchedEffect(state.undo, state.busy, state.failed) {
        if (state.undo.isNotEmpty() && !state.busy && !state.failed) {
            delay(8000)
            state.reset()
        }
    }
    BackHandler(state.selecting && !state.busy) { state.reset() }
    if (state.confirm) {
        AlertDialog(
            onDismissRequest = { state.confirm = false },
            title = { Text(stringResource(R.string.hide_title)) },
            text = { Text(stringResource(R.string.hide_explanation)) },
            confirmButton = {
                TextButton(onClick = { scope.launch { state.commit(change) } }) {
                    Text(stringResource(R.string.hide_count, state.ids.size), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { state.confirm = false }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }
    if (state.selecting || state.undo.isNotEmpty() || state.busy) {
        Surface(tonalElevation = 5.dp, modifier = Modifier.fillMaxWidth()) {
            Column {
                if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (state.failed) Text(stringResource(R.string.message_change_error), Modifier.padding(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(enabled = !state.busy, onClick = state::reset) {
                        Icon(Icons.Default.Close, stringResource(android.R.string.cancel))
                    }
                    if (state.selecting) {
                        TextButton(onClick = { state.confirm = true }, enabled = !state.busy && state.ids.isNotEmpty(),
                            modifier = Modifier.weight(1f).heightIn(min = 48.dp)) {
                            Text(stringResource(R.string.hide_count, state.ids.size), color = MaterialTheme.colorScheme.error)
                        }
                    } else {
                        Text(androidx.compose.ui.res.pluralStringResource(R.plurals.hidden_messages,
                            state.undo.size, state.undo.size), Modifier.weight(1f))
                        TextButton(enabled = !state.busy, onClick = { scope.launch { state.commit(change) } }) {
                            Text(stringResource(R.string.restore_messages))
                        }
                    }
                }
            }
        }
    }
}
