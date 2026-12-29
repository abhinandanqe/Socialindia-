package com.example.ui

import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.model.MessageEntity
import com.example.model.RepositoryManager
import com.example.model.User
import com.example.utils.InstagramFeaturesManager
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatForwardMessageDialog(
    currentUserId: String,
    messageToForward: MessageEntity,
    onDismiss: () -> Unit,
    onForwarded: (User) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var users by remember { mutableStateOf<List<User>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }
    val sentUserIds = remember { mutableStateListOf<String>() }

    LaunchedEffect(query) {
        isLoading = true
        users = try {
            if (query.isBlank()) {
                RepositoryManager.socialRepository.getSuggestedUsers(limit = 30)
            } else {
                RepositoryManager.socialRepository.searchUsers(query.trim())
            }.filter { it.id != currentUserId && it.id.isNotBlank() }
        } catch (_: Exception) {
            emptyList()
        }
        isLoading = false
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 520.dp)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
        ) {
            Text(
                text = "Forward Message",
                fontWeight = FontWeight.ExtraBold,
                fontSize = 18.sp
            )
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = ChatUpgradeCatalog.stripSystemTags(messageToForward.message).ifBlank {
                    messageToForward.mediaType?.uppercase() ?: "Media"
                },
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(10.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Search people...") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(modifier = Modifier.height(10.dp))

            if (isLoading) {
                Box(modifier = Modifier.fillMaxWidth().height(160.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(modifier = Modifier.size(26.dp))
                }
            } else if (users.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().height(140.dp), contentAlignment = Alignment.Center) {
                    Text("No users found", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    items(users, key = { it.id }) { target ->
                        val alreadySent = sentUserIds.contains(target.id)
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .padding(vertical = 6.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = target.avatarUrl.ifEmpty { "https://api.dicebear.com/7.x/avataaars/png?seed=${target.id}" },
                                contentDescription = target.username,
                                modifier = Modifier.size(42.dp).clip(CircleShape),
                                contentScale = ContentScale.Crop
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(target.username.ifBlank { "User" }, fontWeight = FontWeight.Bold, fontSize = 14.sp)
                                if (target.displayName.isNotBlank()) {
                                    Text(target.displayName, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            Button(
                                onClick = {
                                    if (!alreadySent) {
                                        sentUserIds.add(target.id)
                                        scope.launch {
                                            try {
                                                val cleanText = ChatUpgradeCatalog.stripSystemTags(messageToForward.message)
                                                RepositoryManager.socialRepository.sendMessage(
                                                    senderId = currentUserId,
                                                    receiverId = target.id,
                                                    message = cleanText.ifBlank { "Forwarded message" },
                                                    sharedVideoId = messageToForward.sharedVideoId,
                                                    mediaType = messageToForward.mediaType,
                                                    mediaUrl = messageToForward.mediaUrl,
                                                    thumbnailUrl = messageToForward.thumbnailUrl,
                                                    videoDurationSeconds = messageToForward.videoDurationSeconds
                                                )
                                                Toast.makeText(context, "Forwarded to @${target.username}", Toast.LENGTH_SHORT).show()
                                                onForwarded(target)
                                            } catch (_: Exception) {
                                                sentUserIds.remove(target.id)
                                                Toast.makeText(context, "Failed to forward", Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    }
                                },
                                enabled = !alreadySent,
                                shape = RoundedCornerShape(10.dp),
                                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                            ) {
                                if (alreadySent) {
                                    Text("Sent", fontSize = 12.sp)
                                } else {
                                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, modifier = Modifier.size(14.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Send", fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatSharedMediaGallerySheet(
    messages: List<MessageEntity>,
    onPhotoClick: (String) -> Unit,
    onVideoClick: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    var selectedTab by remember { mutableIntStateOf(0) } // 0=Photos, 1=Videos, 2=Links
    val photos = remember(messages) {
        messages.filter { !it.isDeleted && it.mediaType == "image" && !it.mediaUrl.isNullOrBlank() }.reversed()
    }
    val videos = remember(messages) {
        messages.filter { !it.isDeleted && it.mediaType == "video" && !it.mediaUrl.isNullOrBlank() }.reversed()
    }
    val urlRegex = remember { Regex("https?://[^\\s]+") }
    val links = remember(messages) {
        messages.filter { !it.isDeleted }
            .flatMap { msg ->
                urlRegex.findAll(msg.message).map { it.value to msg.timestamp }.toList()
            }
            .distinctBy { it.first }
            .reversed()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 320.dp, max = 560.dp)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
        ) {
            Text("Shared Media & Links", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            Spacer(modifier = Modifier.height(10.dp))
            TabRow(selectedTabIndex = selectedTab) {
                Tab(selected = selectedTab == 0, onClick = { selectedTab = 0 }, text = { Text("Photos (${photos.size})") })
                Tab(selected = selectedTab == 1, onClick = { selectedTab = 1 }, text = { Text("Videos (${videos.size})") })
                Tab(selected = selectedTab == 2, onClick = { selectedTab = 2 }, text = { Text("Links (${links.size})") })
            }
            Spacer(modifier = Modifier.height(12.dp))

            when (selectedTab) {
                0 -> {
                    if (photos.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            Text("No photos shared in this chat yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            items(photos, key = { it.id }) { msg ->
                                AsyncImage(
                                    model = msg.mediaUrl,
                                    contentDescription = "Shared photo",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .clickable {
                                            onDismiss()
                                            msg.mediaUrl?.let { onPhotoClick(it) }
                                        }
                                )
                            }
                        }
                    }
                }
                1 -> {
                    if (videos.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            Text("No videos shared in this chat yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(3),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            items(videos, key = { it.id }) { msg ->
                                Box(
                                    modifier = Modifier
                                        .aspectRatio(1f)
                                        .clip(RoundedCornerShape(10.dp))
                                        .background(Color.Black)
                                        .clickable {
                                            onDismiss()
                                            msg.mediaUrl?.let { onVideoClick(it) }
                                        },
                                    contentAlignment = Alignment.Center
                                ) {
                                    AsyncImage(
                                        model = msg.thumbnailUrl ?: msg.mediaUrl,
                                        contentDescription = "Shared video",
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                    Icon(
                                        Icons.Default.PlayCircleFilled,
                                        contentDescription = null,
                                        tint = Color.White.copy(alpha = 0.9f),
                                        modifier = Modifier.size(34.dp)
                                    )
                                }
                            }
                        }
                    }
                }
                else -> {
                    if (links.isEmpty()) {
                        Box(modifier = Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
                            Text("No links shared in this chat yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        LazyColumn(
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            modifier = Modifier.weight(1f, fill = false)
                        ) {
                            items(links, key = { it.first }) { (url, _) ->
                                Surface(
                                    shape = RoundedCornerShape(12.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable {
                                            try {
                                                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                                            } catch (_: Exception) {}
                                        }
                                ) {
                                    Row(
                                        modifier = Modifier.padding(12.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        Icon(Icons.Outlined.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                        Spacer(modifier = Modifier.width(10.dp))
                                        Text(
                                            text = url,
                                            color = MaterialTheme.colorScheme.primary,
                                            fontSize = 13.sp,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
fun QuietModeAndTimeSpentDialog(
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { InstagramFeaturesManager.ensureInitialized(context) }

    val quietEnabled by InstagramFeaturesManager.quietModeEnabledFlow.collectAsStateWithLifecycle()
    val quietStart by InstagramFeaturesManager.quietStartHourFlow.collectAsStateWithLifecycle()
    val quietEnd by InstagramFeaturesManager.quietEndHourFlow.collectAsStateWithLifecycle()
    val todaySeconds by InstagramFeaturesManager.todayUsageSecondsFlow.collectAsStateWithLifecycle()
    val breakMinutes by InstagramFeaturesManager.dailyBreakMinutesFlow.collectAsStateWithLifecycle()

    val mins = (todaySeconds / 60L).toInt()
    val secs = (todaySeconds % 60L).toInt()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Bedtime, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Time Spent & Quiet Mode", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
            }
        },
        text = {
            Column(
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.animateContentSize(spring(stiffness = Spring.StiffnessMediumLow))
            ) {
                // Today's Screen Time Card
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.45f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
                ) {
                    Column(modifier = Modifier.fillMaxWidth().padding(14.dp)) {
                        Text("Today's Active Time", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Text(
                            text = if (mins > 0) "${mins}m ${secs}s" else "${secs}s",
                            fontSize = 24.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (breakMinutes > 0) {
                            val pct = (todaySeconds.toFloat() / (breakMinutes * 60f)).coerceIn(0f, 1f)
                            Spacer(modifier = Modifier.height(6.dp))
                            LinearProgressIndicator(
                                progress = { pct },
                                modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp))
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text("Daily break reminder at ${breakMinutes}m", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }

                // Break Reminder Selector
                Text("Daily Break Reminder", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                    listOf(0 to "Off", 15 to "15m", 30 to "30m", 60 to "60m").forEach { (m, label) ->
                        FilterChip(
                            selected = breakMinutes == m,
                            onClick = { InstagramFeaturesManager.setDailyBreakMinutes(context, m) },
                            label = { Text(label, fontSize = 12.sp) }
                        )
                    }
                }

                HorizontalDivider()

                // Quiet Mode Toggle
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Quiet Mode", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        Text(
                            text = "Mute notifications automatically during focus hours",
                            fontSize = 11.5.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = quietEnabled,
                        onCheckedChange = { InstagramFeaturesManager.setQuietModeEnabled(context, it) }
                    )
                }

                if (quietEnabled) {
                    Text("Quiet Hours Schedule", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.fillMaxWidth()) {
                        val isNight10 = quietStart == 22 && quietEnd == 7
                        val isNight11 = quietStart == 23 && quietEnd == 6
                        val isAlways = quietStart == quietEnd
                        FilterChip(
                            selected = isNight10,
                            onClick = { InstagramFeaturesManager.setQuietSchedule(context, 22, 7) },
                            label = { Text("10P–7A", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = isNight11,
                            onClick = { InstagramFeaturesManager.setQuietSchedule(context, 23, 6) },
                            label = { Text("11P–6A", fontSize = 11.sp) }
                        )
                        FilterChip(
                            selected = isAlways,
                            onClick = { InstagramFeaturesManager.setQuietSchedule(context, 0, 0) },
                            label = { Text("Always", fontSize = 11.sp) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done", fontWeight = FontWeight.Bold) }
        }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReelsWatchHistorySheet(
    onOpenReel: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    LaunchedEffect(Unit) { InstagramFeaturesManager.ensureInitialized(context) }
    val history by InstagramFeaturesManager.watchHistoryFlow.collectAsStateWithLifecycle()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 260.dp, max = 540.dp)
                .padding(horizontal = 16.dp)
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text("Watch History", fontWeight = FontWeight.ExtraBold, fontSize = 18.sp)
                    Text("Recently watched Reels on this device", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                if (history.isNotEmpty()) {
                    TextButton(onClick = {
                        InstagramFeaturesManager.clearWatchHistory(context)
                        Toast.makeText(context, "Watch history cleared", Toast.LENGTH_SHORT).show()
                    }) {
                        Text("Clear All", color = Color(0xFFE53935), fontWeight = FontWeight.Bold)
                    }
                }
            }
            Spacer(modifier = Modifier.height(10.dp))

            if (history.isEmpty()) {
                Box(modifier = Modifier.fillMaxWidth().height(180.dp), contentAlignment = Alignment.Center) {
                    Text("No Reels watched yet", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                LazyColumn(
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.weight(1f, fill = false)
                ) {
                    items(history, key = { it.id }) { item ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                                .clickable {
                                    onDismiss()
                                    onOpenReel(item.id)
                                }
                                .padding(10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(54.dp, 72.dp)
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(Color.Black),
                                contentAlignment = Alignment.Center
                            ) {
                                if (item.thumbnailUrl.isNotBlank()) {
                                    AsyncImage(
                                        model = item.thumbnailUrl,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
                                Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(22.dp))
                            }
                            Spacer(modifier = Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text("@${item.creatorName}", fontWeight = FontWeight.Bold, fontSize = 13.sp)
                                Spacer(modifier = Modifier.height(2.dp))
                                Text(
                                    text = item.caption,
                                    fontSize = 12.sp,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Icon(Icons.Default.ChevronRight, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
            Spacer(modifier = Modifier.height(14.dp))
        }
    }
}

@Composable
fun BreakReminderOverlayDialog() {
    val showBreak by InstagramFeaturesManager.showBreakReminderFlow.collectAsStateWithLifecycle()
    val todaySeconds by InstagramFeaturesManager.todayUsageSecondsFlow.collectAsStateWithLifecycle()
    if (!showBreak) return

    val mins = (todaySeconds / 60L).toInt().coerceAtLeast(1)
    AlertDialog(
        onDismissRequest = { InstagramFeaturesManager.dismissBreakReminder() },
        icon = {
            Box(
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .background(Brush.linearGradient(listOf(Color(0xFF7A4BFF), Color(0xFFFF2A6D)))),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Outlined.SelfImprovement, contentDescription = null, tint = Color.White, modifier = Modifier.size(28.dp))
            }
        },
        title = { Text("Time for a Break", fontWeight = FontWeight.ExtraBold) },
        text = {
            Text(
                "You've spent ${mins}m on Social India today. Take a quick stretch or enable Quiet Mode for focus.",
                fontSize = 14.sp
            )
        },
        confirmButton = {
            Button(onClick = { InstagramFeaturesManager.dismissBreakReminder() }) {
                Text("Got it", fontWeight = FontWeight.Bold)
            }
        }
    )
}
