package com.example.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.RepositoryManager
import com.google.firebase.firestore.MetadataChanges
import java.math.BigDecimal
import java.text.NumberFormat
import java.util.Locale

internal data class VideoStatement(
    val id: String, val title: String, val status: String, val qualifiedViews: Long?,
    val confirmed: BigDecimal?, val estimate: BigDecimal?, val updated: Long
)

internal fun videoStatement(owner: String, doc: String, fields: Map<String, Any>): VideoStatement? {
    if (owner.isBlank() || fields["creatorId"] != owner) return null
    val type = (fields["mediaType"] as? String)?.trim()?.lowercase()
    if (type != "video" && type != "reel") return null
    fun amount(field: String) = (fields[field] as? Number)?.toString()?.toBigDecimalOrNull()
        ?.takeIf { it.signum() >= 0 }
    val id = (fields["postId"] as? String)?.trim().orEmpty().ifEmpty { doc }
    if (id.isBlank()) return null
    return VideoStatement(
        id, (fields["title"] as? String).orEmpty().ifBlank { "${type.replaceFirstChar { it.uppercase() }} · ${id.takeLast(8)}" },
        (fields["status"] as? String).orEmpty().ifBlank { "Status unavailable" },
        (fields["qualifiedViews"] as? Number)?.toLong()?.takeIf { it >= 0 },
        amount("finalizedEarnings"), amount("estimatedEarnings"),
        (fields["lastUpdated"] as? Number)?.toLong() ?: 0L
    )
}

internal fun latestStatements(records: List<VideoStatement>) =
    records.sortedWith(compareByDescending<VideoStatement> { it.updated }.thenBy { it.id }).distinctBy { it.id }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CreatorVideoReport(owner: String, close: () -> Unit) {
    var attempt by remember { mutableIntStateOf(0) }
    var records by remember(owner, attempt) { mutableStateOf<List<VideoStatement>?>(null) }
    var unavailable by remember(owner, attempt) { mutableStateOf(false) }
    var cached by remember(owner, attempt) { mutableStateOf(false) }
    val currency = remember { NumberFormat.getCurrencyInstance(Locale("en", "IN")) }
    DisposableEffect(owner, attempt) {
        val auth = RepositoryManager.auth
        val accountChange = com.google.firebase.auth.FirebaseAuth.AuthStateListener {
            if (it.currentUser?.uid != owner) close()
        }
        auth.addAuthStateListener(accountChange)
        val listener = if (owner.isBlank() || auth.currentUser?.uid != owner) null else
            RepositoryManager.firestore.collection("content_monetization")
                .whereEqualTo("creatorId", owner)
                .addSnapshotListener(MetadataChanges.INCLUDE) { snapshot, error ->
                    if (auth.currentUser?.uid != owner) return@addSnapshotListener
                    if (error != null || snapshot == null) {
                        unavailable = true
                    } else {
                        cached = snapshot.metadata.isFromCache
                        records = latestStatements(snapshot.documents.mapNotNull { document ->
                            document.data?.let { videoStatement(owner, document.id, it) }
                        })
                    }
                }
        onDispose {
            listener?.remove()
            auth.removeAuthStateListener(accountChange)
        }
    }
    ModalBottomSheet(onDismissRequest = close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(horizontal = 20.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("Videos & Reels", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
            Text("All time · Estimates may change. Finalized earnings are shown separately.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            val rows = records
            when {
                unavailable || (cached && rows.isNullOrEmpty()) -> {
                    Text("Can't load your video report. Check the connection and try again.")
                    OutlinedButton(onClick = { attempt++ }) { Text("Retry") }
                }
                rows == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                rows.isEmpty() -> Text("No reported videos yet. Your first earnings record will appear here.")
                else -> {
                    if (cached) Text("Offline · Last saved report")
                    val confirmed = rows.mapNotNull { it.confirmed }
                    if (confirmed.isNotEmpty()) {
                        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                            Column(Modifier.fillMaxWidth().padding(16.dp)) {
                                Text("Finalized · ${confirmed.size} of ${rows.size} items")
                                Text(currency.format(confirmed.fold(BigDecimal.ZERO, BigDecimal::add)),
                                    style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                    }
                    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp)) {
                        items(rows, key = { it.id }) { row ->
                            Column(Modifier.fillMaxWidth().padding(vertical = 14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Text(row.title, maxLines = 2, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                                Text(row.status, color = MaterialTheme.colorScheme.primary)
                                row.qualifiedViews?.let { Text("$it qualified views") }
                                Text("Finalized  " + (row.confirmed?.let { currency.format(it) } ?: "Not reported"))
                                row.estimate?.let { Text("Estimate  ${currency.format(it)}", color = MaterialTheme.colorScheme.onSurfaceVariant) }
                            }
                            HorizontalDivider()
                        }
                    }
                }
            }
        }
    }
}
