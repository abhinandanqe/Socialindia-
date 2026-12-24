package com.example.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallMissed
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.example.calls.CallHistoryRepository
import com.example.model.RepositoryManager
import com.example.ui.effects.DustDissolveContainer
import com.example.ui.effects.RainbowDustPlaceholder
import com.example.utils.MediaResolver
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.*

data class CallHistoryDisplayItem(
    val callId: String,
    val peerUid: String,
    val peerUsername: String,
    val peerPhotoUrl: String,
    val isVideo: Boolean,
    val isOutgoing: Boolean,
    val status: String,
    val timestamp: Long,
    val durationSeconds: Long
)

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun CallHistoryScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val currentUserId = remember { RepositoryManager.getCurrentUserId() }

    var callList by remember { mutableStateOf<List<CallHistoryDisplayItem>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    var filterTab by remember { mutableStateOf("All") } // "All" or "Missed"

    var pendingDeleteItem by remember { mutableStateOf<CallHistoryDisplayItem?>(null) }
    var showClearConfirm by remember { mutableStateOf(false) }

    val dissolvingStaggers = remember { mutableStateMapOf<String, Long>() }
    val collapsedIds = remember { mutableStateMapOf<String, Boolean>() }

    LaunchedEffect(currentUserId) {
        if (currentUserId.isNotEmpty()) {
            try {
                val snapshot = RepositoryManager.firestore.collection("users")
                    .document(currentUserId)
                    .collection("call_history")
                    .orderBy("timestamp", com.google.firebase.firestore.Query.Direction.DESCENDING)
                    .limit(100)
                    .get()
                    .await()

                callList = snapshot.documents.map { doc ->
                    CallHistoryDisplayItem(
                        callId = doc.getString("callId") ?: doc.id,
                        peerUid = doc.getString("peerUid") ?: "",
                        peerUsername = doc.getString("peerUsername") ?: "User",
                        peerPhotoUrl = doc.getString("peerPhotoUrl") ?: "",
                        isVideo = doc.getBoolean("isVideo") ?: true,
                        isOutgoing = doc.getBoolean("isOutgoing") ?: true,
                        status = doc.getString("status") ?: "ended",
                        timestamp = com.example.utils.coerceTimestampMillis(doc.get("timestamp")) ?: System.currentTimeMillis(),
                        durationSeconds = doc.getLong("duration") ?: 0L
                    )
                }.distinctBy { it.callId }
            } catch (e: Exception) {
                android.util.Log.e("CallHistoryScreen", "Failed to fetch call history", e)
            } finally {
                isLoading = false
            }
        } else {
            isLoading = false
        }
    }

    val filteredList = remember(callList, filterTab) {
        if (filterTab == "Missed") {
            callList.filter { it.status == "missed" || it.status == "declined" || it.status == "cancelled" }
        } else {
            callList
        }
    }

    // Group chronologically by Day header ("Today", "Yesterday", "MMM d, yyyy")
    val dayFormatter = remember { SimpleDateFormat("MMM d, yyyy", Locale.getDefault()) }
    val groupedRows = remember(filteredList, dayFormatter) {
        val out = mutableListOf<Any>() // String (header) or CallHistoryDisplayItem
        val calNow = Calendar.getInstance()
        val calYest = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
        val tmpCal = Calendar.getInstance()
        var lastHeader: String? = null
        filteredList.forEach { item ->
            tmpCal.timeInMillis = item.timestamp
            val header = when {
                tmpCal.get(Calendar.YEAR) == calNow.get(Calendar.YEAR) &&
                    tmpCal.get(Calendar.DAY_OF_YEAR) == calNow.get(Calendar.DAY_OF_YEAR) -> "Today"
                tmpCal.get(Calendar.YEAR) == calYest.get(Calendar.YEAR) &&
                    tmpCal.get(Calendar.DAY_OF_YEAR) == calYest.get(Calendar.DAY_OF_YEAR) -> "Yesterday"
                else -> dayFormatter.format(Date(item.timestamp))
            }
            if (header != lastHeader) {
                out.add(header)
                lastHeader = header
            }
            out.add(item)
        }
        out
    }

    pendingDeleteItem?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteItem = null },
            title = { Text("Delete Call Entry?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove this call with ${target.peerUsername} from your history?") },
            confirmButton = {
                TextButton(
                    onClick = {
                        pendingDeleteItem = null
                        dissolvingStaggers[target.callId] = 0L
                        scope.launch {
                            delay(410L)
                            CallHistoryRepository.deleteCallHistoryEntry(currentUserId, target.callId)
                            callList = callList.filterNot { it.callId == target.callId }
                        }
                    }
                ) {
                    Text("Delete", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteItem = null }) { Text("Cancel") }
            }
        )
    }

    if (showClearConfirm) {
        AlertDialog(
            onDismissRequest = { showClearConfirm = false },
            title = { Text("Clear Call History?", fontWeight = FontWeight.Bold) },
            text = { Text("All call entries will dissolve permanently.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showClearConfirm = false
                        val targets = filteredList.take(20)
                        targets.forEachIndexed { idx, item ->
                            dissolvingStaggers[item.callId] = idx * 40L
                        }
                        val idsToDelete = callList.map { it.callId }
                        val maxWait = (targets.size * 40L) + 420L
                        scope.launch {
                            delay(maxWait)
                            CallHistoryRepository.clearAllCallHistory(currentUserId, idsToDelete)
                            callList = emptyList()
                        }
                    }
                ) {
                    Text("Clear All", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearConfirm = false }) { Text("Cancel") }
            }
        )
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        "Calls",
                        fontWeight = FontWeight.Bold,
                        fontSize = 19.sp
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (callList.isNotEmpty()) {
                        TextButton(onClick = { showClearConfirm = true }) {
                            Text("Clear history", color = Color(0xFFE53935), fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // All / Missed Filter Pills
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("All", "Missed").forEach { tab ->
                    val selected = filterTab == tab
                    FilterChip(
                        selected = selected,
                        onClick = { filterTab = tab },
                        label = {
                            Text(
                                text = tab,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                fontSize = 13.sp
                            )
                        }
                    )
                }
            }

            Box(modifier = Modifier.fillMaxSize()) {
                if (isLoading) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(vertical = 8.dp)
                    ) {
                        items(7) { idx ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                RainbowDustPlaceholder(modifier = Modifier.size(48.dp), shape = CircleShape, speckCount = 64, seedOffset = idx * 80)
                                Spacer(modifier = Modifier.width(14.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    RainbowDustPlaceholder(modifier = Modifier.width(120.dp).height(14.dp), speckCount = 44, seedOffset = idx * 80 + 25)
                                    Spacer(modifier = Modifier.height(6.dp))
                                    RainbowDustPlaceholder(modifier = Modifier.width(160.dp).height(12.dp), speckCount = 52, seedOffset = idx * 80 + 50)
                                }
                            }
                        }
                    }
                } else if (filteredList.isEmpty()) {
                    Column(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Box(
                            modifier = Modifier
                                .size(72.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceVariant),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                Icons.Default.PhoneCallback,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(36.dp)
                            )
                        }
                        Spacer(modifier = Modifier.height(16.dp))
                        Text(
                            if (filterTab == "Missed") "No Missed Calls" else "No Recent Calls",
                            fontWeight = FontWeight.Bold,
                            fontSize = 18.sp
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            "Voice and video calls made with friends and creators will appear here.",
                            fontSize = 13.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = 24.dp)
                    ) {
                        itemsIndexed(
                            items = groupedRows,
                            key = { idx, row ->
                                when (row) {
                                    is String -> "day_$row"
                                    is CallHistoryDisplayItem -> row.callId
                                    else -> "row_$idx"
                                }
                            }
                        ) { _, row ->
                            when (row) {
                                is String -> {
                                    Text(
                                        text = row,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                                    )
                                }
                                is CallHistoryDisplayItem -> {
                                    val isCollapsed = collapsedIds[row.callId] == true
                                    androidx.compose.animation.AnimatedVisibility(
                                        visible = !isCollapsed,
                                        exit = shrinkVertically(animationSpec = tween(250)) + fadeOut(animationSpec = tween(150))
                                    ) {
                                        DustDissolveContainer(
                                            isDissolving = dissolvingStaggers.containsKey(row.callId),
                                            staggerDelayMs = dissolvingStaggers[row.callId] ?: 0L,
                                            fallbackArgb = 0xFF2E96E0.toInt(),
                                            onDissolveAnimationStarted = {
                                                val stagger = dissolvingStaggers[row.callId] ?: 0L
                                                scope.launch {
                                                    delay(150L + stagger)
                                                    collapsedIds[row.callId] = true
                                                }
                                            }
                                        ) {
                                            CallHistoryRow(
                                                item = row,
                                                onCallback = {
                                                    if (row.peerUid.isNotEmpty()) {
                                                        GlobalCallManager.initiateCall(
                                                            context = context,
                                                            peerId = row.peerUid,
                                                            peerUsername = row.peerUsername,
                                                            peerDisplayName = row.peerUsername,
                                                            peerAvatarUrl = row.peerPhotoUrl,
                                                            isVideo = row.isVideo
                                                        )
                                                    }
                                                },
                                                onLongPressDelete = { pendingDeleteItem = row }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CallHistoryRow(
    item: CallHistoryDisplayItem,
    onCallback: () -> Unit,
    onLongPressDelete: () -> Unit = {}
) {
    val timeFormat = remember { SimpleDateFormat("h:mm a", Locale.getDefault()) }
    val formattedTime = remember(item.timestamp) { timeFormat.format(Date(item.timestamp)) }

    val formattedDuration = remember(item.durationSeconds) {
        if (item.durationSeconds > 0) {
            val min = item.durationSeconds / 60
            val sec = item.durationSeconds % 60
            String.format(Locale.US, "%02d:%02d", min, sec)
        } else {
            ""
        }
    }

    val isMissedOrFailed = item.status == "missed" || item.status == "declined" || item.status == "cancelled"
    val callDirectionIcon = when {
        isMissedOrFailed -> Icons.AutoMirrored.Filled.CallMissed
        item.isOutgoing -> Icons.AutoMirrored.Filled.CallMade
        else -> Icons.AutoMirrored.Filled.CallReceived
    }
    val iconTint = when {
        isMissedOrFailed -> Color(0xFFFF3B30)
        item.isOutgoing -> Color(0xFF34C759)
        else -> MaterialTheme.colorScheme.primary
    }
    val labelPrefix = when (item.status) {
        "missed" -> "Missed Call"
        "declined" -> "Declined Call"
        "cancelled" -> "Canceled Call"
        else -> if (item.isOutgoing) "Outgoing Call" else "Incoming Call"
    }

    val resolvedAvatar = remember(item.peerPhotoUrl) {
        MediaResolver.resolveImageUrl(item.peerPhotoUrl).ifBlank { item.peerPhotoUrl }
    }
    val initials = remember(item.peerUsername) {
        item.peerUsername.trim().take(2).uppercase().ifBlank { "SI" }
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .combinedClickable(
                onClick = { onCallback() },
                onLongClick = { onLongPressDelete() }
            )
            .padding(horizontal = 16.dp, vertical = 11.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (resolvedAvatar.isNotBlank()) {
                AsyncImage(
                    model = resolvedAvatar,
                    contentDescription = item.peerUsername,
                    modifier = Modifier.fillMaxSize().clip(CircleShape),
                    contentScale = ContentScale.Crop
                )
            } else {
                Text(
                    text = initials,
                    fontWeight = FontWeight.Bold,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    fontSize = 16.sp
                )
            }
        }

        Spacer(modifier = Modifier.width(14.dp))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                item.peerUsername,
                fontWeight = FontWeight.Bold,
                fontSize = 15.sp,
                color = if (item.status == "missed") Color(0xFFFF3B30) else MaterialTheme.colorScheme.onBackground,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(3.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    callDirectionIcon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(14.dp)
                )
                Spacer(modifier = Modifier.width(5.dp))
                Text(
                    text = buildString {
                        append(labelPrefix)
                        append(" • ")
                        append(formattedTime)
                        if (formattedDuration.isNotEmpty()) {
                            append(" ($formattedDuration)")
                        }
                    },
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        IconButton(onClick = onCallback) {
            Icon(
                if (item.isVideo) Icons.Default.Videocam else Icons.Default.Call,
                contentDescription = "Return call",
                tint = MaterialTheme.colorScheme.primary
            )
        }
    }
}
