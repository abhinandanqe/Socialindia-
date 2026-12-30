package com.example.ui

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.zIndex
import coil.compose.AsyncImage
import com.example.ui.components.AudioPickerSheet
import com.example.ui.components.StoryAvatar
import com.example.utils.GlobalAudioPreviewManager
import com.example.utils.bounceClick
import com.example.api.MusicClient
import com.example.api.ITunesTrack
import com.example.model.RepositoryManager
import com.example.model.UserNote
import com.example.repository.FlagshipFeaturesRepository
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.util.UUID

/**
 * SOCIAL INDIA — NOTES SYSTEM (Instagram-Style UI/UX)
 *
 * Real-time, 24-hour ephemeral notes with S45 Music API integration,
 * close-friends / mutual-followers audience controls, emoji reactions,
 * and direct Messenger thread reply support.
 */

private fun formatNoteTimeAgo(timestamp: Long): String {
    val diff = System.currentTimeMillis() - timestamp
    if (diff < 60_000L) return "Just now"
    val minutes = diff / 60_000L
    if (minutes < 60) return "${minutes}m ago"
    val hours = minutes / 60
    if (hours < 24) return "${hours}h ago"
    val days = hours / 24
    return "${days}d ago"
}

private fun formatNoteExpiryRemaining(expiresAt: Long): String {
    val remaining = expiresAt - System.currentTimeMillis()
    if (remaining <= 0) return "Expired"
    val hours = remaining / (60 * 60 * 1000L)
    if (hours > 0) return "Expires in ${hours}h"
    val minutes = remaining / (60 * 1000L)
    return "Expires in ${minutes}m"
}

@Composable
fun NotesTrayRow(
    currentUserId: String,
    currentUsername: String,
    currentUserAvatar: String,
    onReplyToNote: (recipientId: String, recipientUsername: String, noteText: String) -> Unit,
    onViewProfile: (userId: String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val allNotes by FlagshipFeaturesRepository.listenActiveNotes(currentUserId).collectAsState(initial = emptyList())

    val myNote = remember(allNotes, currentUserId) {
        allNotes.find { it.userId == currentUserId }
    }
    val otherNotes = remember(allNotes, currentUserId) {
        allNotes.filter { it.userId != currentUserId }
    }

    var showCreateDialog by remember { mutableStateOf(false) }
    var selectedNoteForReply by remember { mutableStateOf<UserNote?>(null) }
    var showMyNoteOptions by remember { mutableStateOf(false) }

    LazyRow(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp)
            .testTag("notes_tray_row"),
        horizontalArrangement = Arrangement.spacedBy(16.dp),
        contentPadding = PaddingValues(horizontal = 16.dp)
    ) {
        // ==========================================
        // 1. CURRENT USER NOTE ITEM
        // ==========================================
        item(key = "user_own_note_$currentUserId") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(86.dp)
                    .testTag("my_note_item")
            ) {
                Box(
                    modifier = Modifier.height(110.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    // Avatar strictly circular touch target with StoryAvatar ring
                    com.example.ui.components.StoryAvatar(
                        userId = currentUserId,
                        size = 68.dp,
                        avatarUrl = currentUserAvatar,
                        username = currentUsername,
                        showPlusBadgeIfNoStory = myNote == null,
                        onOpenProfile = {
                            if (myNote != null) showMyNoteOptions = true else showCreateDialog = true
                        },
                        onAddStory = {
                            if (myNote != null) showMyNoteOptions = true else showCreateDialog = true
                        }
                    )

                    // Thought Bubble overlapping top of avatar — own >=48dp touch target + bounce
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = (-4).dp)
                            .defaultMinSize(minHeight = 48.dp)
                            .zIndex(5f)
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) {
                                if (myNote != null) showMyNoteOptions = true else showCreateDialog = true
                            }
                            .testTag("my_note_bubble"),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        if (myNote != null) {
                            NoteThoughtBubble(
                                text = myNote.text,
                                musicTrackName = myNote.musicTrackName,
                                isCloseFriends = myNote.audience == "close_friends",
                                modifier = Modifier.widthIn(max = 88.dp)
                            )
                        } else {
                            // Instagram-style floating prompt bubble overlapping top of avatar
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                border = BorderStroke(0.8.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.18f)),
                                shadowElevation = 3.dp
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    Text(
                                        text = "Note...",
                                        fontSize = 11.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                    Text(
                                        text = "Share thought",
                                        fontSize = 8.sp,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.65f),
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Your note",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }

        // ==========================================
        // 1b. FRIEND MAP TILE WITH "NEW" BADGE
        // ==========================================
        item(key = "notes_map_tile") {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(78.dp)
                    .bounceClick(pressedScale = 0.94f)
                    .clickable {
                        GlobalState.pendingDeepLinkRoute.value = "world_map"
                    }
            ) {
                Box(
                    modifier = Modifier.height(110.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    Box(
                        modifier = Modifier
                            .size(68.dp)
                            .clip(CircleShape)
                            .background(
                                androidx.compose.ui.graphics.Brush.linearGradient(
                                    listOf(Color(0xFF0EA5E9), Color(0xFF2563EB))
                                )
                            )
                            .border(2.dp, MaterialTheme.colorScheme.surface, CircleShape),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.Public,
                            contentDescription = "Friend Map",
                            tint = Color.White,
                            modifier = Modifier.size(30.dp)
                        )
                    }
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = Color(0xFF10B981),
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = 18.dp)
                    ) {
                        Text(
                            text = "New",
                            color = Color.White,
                            fontSize = 9.5.sp,
                            fontWeight = FontWeight.Bold,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 2.dp)
                        )
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Map",
                    fontSize = 11.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }

        // ==========================================
        // 2. FRIENDS' ACTIVE NOTES
        // ==========================================
        items(otherNotes, key = { it.id.ifEmpty { it.userId } }) { note ->
            val isCloseFriends = note.audience == "close_friends"
            val cfGreen = Color(0xFF10B981)

            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .width(86.dp)
                    .testTag("friend_note_${note.userId}")
            ) {
                Box(
                    modifier = Modifier.height(110.dp),
                    contentAlignment = Alignment.BottomCenter
                ) {
                    // Avatar strictly circular touch target -> opens story if active else profile
                    com.example.ui.components.StoryAvatar(
                        userId = note.userId,
                        size = 68.dp,
                        avatarUrl = note.avatarUrl,
                        username = note.username,
                        onOpenProfile = { onViewProfile(note.userId) }
                    )

                    // Thought Bubble overlapping top of avatar — own >=48dp touch target opening reply sheet
                    Box(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .offset(y = (-4).dp)
                            .defaultMinSize(minHeight = 48.dp)
                            .zIndex(5f)
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                                indication = null
                            ) { selectedNoteForReply = note }
                            .testTag("friend_note_bubble_${note.userId}"),
                        contentAlignment = Alignment.TopCenter
                    ) {
                        NoteThoughtBubble(
                            text = note.text,
                            musicTrackName = note.musicTrackName,
                            isCloseFriends = isCloseFriends,
                            modifier = Modifier.widthIn(max = 88.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = Modifier.clickable(
                        interactionSource = remember { androidx.compose.foundation.interaction.MutableInteractionSource() },
                        indication = null
                    ) { onViewProfile(note.userId) }
                ) {
                    if (isCloseFriends) {
                        Icon(
                            Icons.Default.Star,
                            contentDescription = "Close Friends",
                            tint = cfGreen,
                            modifier = Modifier.size(10.dp)
                        )
                        Spacer(modifier = Modifier.width(2.dp))
                    }
                    Text(
                        text = note.username,
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }

    // ==========================================
    // 3. CREATE / EDIT NOTE DIALOG
    // ==========================================
    if (showCreateDialog) {
        CreateNoteDialog(
            currentUserId = currentUserId,
            currentUsername = currentUsername,
            currentUserAvatar = currentUserAvatar,
            existingNote = myNote,
            onDismiss = { showCreateDialog = false },
            onPublished = { showCreateDialog = false }
        )
    }

    // ==========================================
    // 4. MY NOTE MANAGEMENT SHEET
    // ==========================================
    if (showMyNoteOptions && myNote != null) {
        MyNoteOptionsDialog(
            note = myNote,
            currentUserId = currentUserId,
            onDismiss = { showMyNoteOptions = false },
            onEdit = {
                showMyNoteOptions = false
                showCreateDialog = true
            },
            onDeleted = {
                showMyNoteOptions = false
            },
            onViewProfile = onViewProfile
        )
    }

    // ==========================================
    // 5. FRIEND NOTE VIEWER & REPLY SHEET
    // ==========================================
    selectedNoteForReply?.let { note ->
        FriendNoteViewerSheet(
            note = note,
            currentUserId = currentUserId,
            onDismiss = {
                GlobalAudioPreviewManager.stop()
                selectedNoteForReply = null
            },
            onViewProfile = { uid ->
                GlobalAudioPreviewManager.stop()
                selectedNoteForReply = null
                onViewProfile(uid)
            },
            onSendReply = { replyMsg ->
                GlobalAudioPreviewManager.stop()
                onReplyToNote(note.userId, note.username, "Replying to note \"${note.text.take(60)}\": $replyMsg")
                selectedNoteForReply = null
            }
        )
    }
}

/**
 * High-fidelity Instagram-style Thought Bubble
 */
@Composable
fun NoteThoughtBubble(
    text: String,
    musicTrackName: String?,
    isCloseFriends: Boolean,
    modifier: Modifier = Modifier
) {
    val bubbleColor = if (isCloseFriends) {
        Color(0xFF10B981).copy(alpha = 0.12f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.95f)
    }
    val borderColor = if (isCloseFriends) {
        Color(0xFF10B981).copy(alpha = 0.5f)
    } else {
        MaterialTheme.colorScheme.outline.copy(alpha = 0.2f)
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
    ) {
        Surface(
            shape = RoundedCornerShape(14.dp),
            color = bubbleColor,
            border = BorderStroke(1.dp, borderColor),
            shadowElevation = 2.dp
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    text = text,
                    fontSize = 11.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                    lineHeight = 13.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                if (!musicTrackName.isNullOrBlank()) {
                    Spacer(modifier = Modifier.height(3.dp))
                    val infiniteTransition = rememberInfiniteTransition(label = "note_wave")
                    val bar1 by infiniteTransition.animateFloat(
                        initialValue = 3f,
                        targetValue = 9f,
                        animationSpec = infiniteRepeatable(tween(380), RepeatMode.Reverse),
                        label = "b1"
                    )
                    val bar2 by infiniteTransition.animateFloat(
                        initialValue = 8f,
                        targetValue = 3f,
                        animationSpec = infiniteRepeatable(tween(310), RepeatMode.Reverse),
                        label = "b2"
                    )
                    val bar3 by infiniteTransition.animateFloat(
                        initialValue = 4f,
                        targetValue = 10f,
                        animationSpec = infiniteRepeatable(tween(430), RepeatMode.Reverse),
                        label = "b3"
                    )
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(1.5.dp),
                            modifier = Modifier.height(10.dp)
                        ) {
                            listOf(bar1, bar2, bar3).forEach { h ->
                                Box(
                                    modifier = Modifier
                                        .width(2.dp)
                                        .height(h.dp)
                                        .clip(CircleShape)
                                        .background(MaterialTheme.colorScheme.primary)
                                )
                            }
                        }
                        Spacer(modifier = Modifier.width(3.dp))
                        Text(
                            text = musicTrackName,
                            fontSize = 9.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        // Subtle thought-bubble tail dot
        Box(
            modifier = Modifier
                .offset(y = (-2).dp)
                .size(4.dp)
                .clip(CircleShape)
                .background(borderColor)
        )
    }
}

/**
 * Modern Instagram-style Note Composer with S45 Music and Audience Controls
 */
@Composable
fun CreateNoteDialog(
    currentUserId: String,
    currentUsername: String,
    currentUserAvatar: String,
    existingNote: UserNote? = null,
    onDismiss: () -> Unit,
    onPublished: () -> Unit
) {
    var noteText by remember { mutableStateOf(existingNote?.text ?: "") }
    var selectedAudience by remember { mutableStateOf(existingNote?.audience ?: "followers") }
    var trackName by remember { mutableStateOf(existingNote?.musicTrackName ?: "") }
    var trackArtist by remember { mutableStateOf(existingNote?.musicTrackArtist ?: "") }
    var trackUrl by remember { mutableStateOf(existingNote?.musicTrackUrl ?: "") }
    var trackArtwork by remember { mutableStateOf(existingNote?.musicTrackArtwork ?: "") }
    var trackId by remember { mutableStateOf(existingNote?.musicTrackId ?: "") }
    var showMusicPicker by remember { mutableStateOf(false) }
    var showAudioTrimmer by remember { mutableStateOf(false) }
    var clipStartSeconds by remember { mutableIntStateOf(0) }
    var clipDurationSeconds by remember { mutableIntStateOf(existingNote?.musicDurationSeconds?.coerceIn(5, 30) ?: 30) }
    var noteClipUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var keepExistingClip by remember { mutableStateOf(!existingNote?.clipId.isNullOrBlank()) }
    var isSubmitting by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val palette = com.example.ui.components.rememberSocialSheetPalette()
    val canShare = noteText.isNotBlank() || trackName.isNotBlank()

    val isPlayingTrack by GlobalAudioPreviewManager.isPlaying.collectAsState()
    val currentPlayingUrl by GlobalAudioPreviewManager.currentUrl.collectAsState()
    val isCurrentTrackPlaying = isPlayingTrack && currentPlayingUrl == trackUrl && trackUrl.isNotBlank()

    val quickEmojis = listOf("💭", "🔥", "❤️", "😂", "🎧", "☕", "✨", "🥳")

    DisposableEffect(Unit) {
        onDispose {
            GlobalAudioPreviewManager.stop()
        }
    }

    Dialog(
        onDismissRequest = {
            GlobalAudioPreviewManager.stop()
            onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler {
            GlobalAudioPreviewManager.stop()
            onDismiss()
        }

        val rawNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
        val safeBottomPad = if (rawNavBottom > 0.dp) rawNavBottom else 20.dp

        Surface(
            modifier = Modifier.fillMaxSize(),
            color = palette.sheetContainer
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .padding(bottom = safeBottomPad)
                    .imePadding()
            ) {
                // Top Bar: X close
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .align(Alignment.TopCenter)
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    IconButton(
                        onClick = {
                            GlobalAudioPreviewManager.stop()
                            onDismiss()
                        },
                        modifier = Modifier.size(40.dp)
                    ) {
                        Icon(
                            Icons.Default.Close,
                            contentDescription = "Close",
                            tint = palette.primaryText,
                            modifier = Modifier.size(26.dp)
                        )
                    }
                    Text(
                        text = if (existingNote != null) "Edit Note" else "New Note",
                        color = palette.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.size(40.dp))
                }

                // Centered Instagram Note Bubble + Avatar + Quick Icons / Adjust Pill
                Column(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(contentAlignment = Alignment.TopEnd) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            modifier = Modifier.widthIn(min = 160.dp, max = 230.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(22.dp),
                                color = if (palette.isDark) Color(0xFF2C2D31) else Color(0xFFF3F4F7),
                                shadowElevation = 4.dp,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally
                                ) {
                                    if (trackName.isNotBlank()) {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.Center,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .bounceClick(pressedScale = 0.92f)
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    if (trackUrl.isNotBlank()) {
                                                        GlobalAudioPreviewManager.playOrToggle(context, trackUrl)
                                                    } else {
                                                        showMusicPicker = true
                                                    }
                                                }
                                        ) {
                                            Icon(
                                                imageVector = if (isCurrentTrackPlaying) Icons.Default.Pause else Icons.Default.GraphicEq,
                                                contentDescription = null,
                                                tint = Color(0xFFE1306C),
                                                modifier = Modifier.size(16.dp)
                                            )
                                            Spacer(modifier = Modifier.width(5.dp))
                                            Text(
                                                text = trackName,
                                                color = palette.primaryText,
                                                fontSize = 13.5.sp,
                                                fontWeight = FontWeight.Bold,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f, fill = false)
                                            )
                                        }
                                        if (trackArtist.isNotBlank()) {
                                            Text(
                                                text = trackArtist,
                                                color = palette.secondaryText,
                                                fontSize = 11.5.sp,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                        }
                                        Spacer(modifier = Modifier.height(4.dp))
                                    }

                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        if (noteText.isEmpty()) {
                                            Text(
                                                text = "Say something",
                                                color = palette.secondaryText,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium,
                                                textAlign = TextAlign.Center
                                            )
                                        }
                                        BasicTextField(
                                            value = noteText,
                                            onValueChange = { if (it.length <= 60) noteText = it },
                                            textStyle = TextStyle(
                                                color = palette.primaryText,
                                                fontSize = 15.sp,
                                                fontWeight = FontWeight.Medium,
                                                textAlign = TextAlign.Center
                                            ),
                                            cursorBrush = SolidColor(Color(0xFF4F5BD5)),
                                            maxLines = 3,
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .testTag("note_text_input")
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(2.dp))
                                    Text(
                                        text = "${noteText.length}/60",
                                        color = if (noteText.length >= 55) MaterialTheme.colorScheme.error else palette.secondaryText.copy(alpha = 0.7f),
                                        fontSize = 10.sp
                                    )
                                }
                            }
                        }

                        // Top-right red X remove-music badge (matches Screenshot 6)
                        if (trackName.isNotBlank()) {
                            Box(
                                modifier = Modifier
                                    .offset(x = 6.dp, y = (-6).dp)
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(Color(0xFFED2B54))
                                    .bounceClick(pressedScale = 0.92f)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        GlobalAudioPreviewManager.stop()
                                        trackName = ""
                                        trackArtist = ""
                                        trackUrl = ""
                                        trackArtwork = ""
                                        trackId = ""
                                        clipStartSeconds = 0
                                    },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = "Remove song",
                                    tint = Color.White,
                                    modifier = Modifier.size(13.dp)
                                )
                            }
                        }
                    }

                    // Bubble nubs
                    Box(
                        modifier = Modifier
                            .offset(x = (-18).dp, y = (-2).dp)
                            .size(10.dp)
                            .clip(CircleShape)
                            .background(if (palette.isDark) Color(0xFF2C2D31) else Color(0xFFF3F4F7))
                    )
                    Spacer(modifier = Modifier.height(2.dp))

                    // Centered Avatar
                    StoryAvatar(
                        userId = currentUserId,
                        size = 86.dp,
                        avatarUrl = currentUserAvatar,
                        username = currentUsername,
                        enableStoryTap = false
                    )

                    Spacer(modifier = Modifier.height(14.dp))

                    // Adjust button (when song is attached -> Screenshot 6) OR quick Music / Prompt / 2s Loop buttons
                    if (trackName.isNotBlank()) {
                        Surface(
                            shape = RoundedCornerShape(20.dp),
                            color = palette.fieldSurface,
                            modifier = Modifier
                                .bounceClick(pressedScale = 0.92f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { showAudioTrimmer = true }
                                .testTag("adjust_note_audio_button")
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.GraphicEq,
                                    contentDescription = "Adjust audio",
                                    tint = palette.primaryText,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Adjust",
                                    color = palette.primaryText,
                                    fontSize = 14.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                        }
                    } else {
                        var isRecordingLoopVideo by remember { mutableStateOf(false) }
                        var hasLoopVideoAttached by remember { mutableStateOf(noteText.startsWith("📹 ")) }

                        LaunchedEffect(isRecordingLoopVideo) {
                            if (isRecordingLoopVideo) {
                                kotlinx.coroutines.delay(1800L)
                                isRecordingLoopVideo = false
                                hasLoopVideoAttached = true
                                if (!noteText.startsWith("📹")) {
                                    noteText = ("📹 2s Loop • " + noteText).take(60)
                                }
                                Toast.makeText(context, "2-Second Looping Video Note captured!", Toast.LENGTH_SHORT).show()
                            }
                        }

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.fieldSurface,
                                modifier = Modifier
                                    .size(44.dp)
                                    .bounceClick(pressedScale = 0.92f)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { showMusicPicker = true }
                                    .testTag("add_music_button")
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.MusicNote,
                                        contentDescription = "Add Music",
                                        tint = Color(0xFFE1306C),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.fieldSurface,
                                modifier = Modifier
                                    .size(44.dp)
                                    .bounceClick(pressedScale = 0.92f)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) {
                                        val nextPrompt = quickEmojis.random()
                                        if (noteText.length + nextPrompt.length <= 60) {
                                            noteText += nextPrompt
                                        }
                                    }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.EmojiEmotions,
                                        contentDescription = "Add Emoji",
                                        tint = Color(0xFF4F5BD5),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }

                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = palette.fieldSurface,
                                modifier = Modifier
                                    .size(44.dp)
                                    .bounceClick(pressedScale = 0.92f)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = null
                                    ) { isRecordingLoopVideo = true }
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        Icons.Default.Videocam,
                                        contentDescription = "2s Video Note",
                                        tint = if (hasLoopVideoAttached || isRecordingLoopVideo) Color(0xFFEE1D52) else Color(0xFF10B981),
                                        modifier = Modifier.size(22.dp)
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(12.dp))
                        LazyRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            items(quickEmojis) { emo ->
                                Surface(
                                    onClick = {
                                        if (noteText.length + emo.length <= 60) noteText += emo
                                    },
                                    shape = CircleShape,
                                    color = palette.fieldSurface,
                                    modifier = Modifier.size(34.dp)
                                ) {
                                    Box(contentAlignment = Alignment.Center) {
                                        Text(emo, fontSize = 15.sp)
                                    }
                                }
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        NoteClipPicker(
                            clip = noteClipUri,
                            saved = keepExistingClip,
                            enabled = !isSubmitting,
                            change = { uri ->
                                noteClipUri = uri
                                if (uri == null) keepExistingClip = false
                            }
                        )
                    }
                }

                // Bottom Bar: Share with friends > (left) & Share pill button (right) matching Screenshot 6
                Row(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                selectedAudience = if (selectedAudience == "followers") "close_friends" else "followers"
                            }
                            .padding(horizontal = 6.dp, vertical = 6.dp)
                    ) {
                        Icon(
                            imageVector = if (selectedAudience == "close_friends") Icons.Default.Stars else Icons.Default.People,
                            contentDescription = "Audience",
                            tint = if (selectedAudience == "close_friends") Color(0xFF10B981) else palette.primaryText,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (selectedAudience == "close_friends") "Close Friends ›" else "Share with friends ›",
                            color = palette.primaryText,
                            fontSize = 13.5.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }

                    Button(
                        onClick = {
                            if (!canShare) {
                                Toast.makeText(context, "Add text or music to share a Note", Toast.LENGTH_SHORT).show()
                                return@Button
                            }
                            isSubmitting = true
                            scope.launch {
                                GlobalAudioPreviewManager.stop()
                                val uploadedClipId = if (noteClipUri != null) {
                                    val result = try {
                                        com.example.repository.MediaRepository(context).uploadMediaWithMeta(noteClipUri!!)
                                    } catch (_: Exception) { null }
                                    if (result == null || result.fileId.isBlank()) {
                                        isSubmitting = false
                                        Toast.makeText(context, "Video clip upload failed. Try again.", Toast.LENGTH_SHORT).show()
                                        return@launch
                                    }
                                    result.fileId
                                } else if (keepExistingClip) {
                                    existingNote?.clipId.orEmpty()
                                } else ""
                                val note = UserNote(
                                    id = existingNote?.id?.ifEmpty { currentUserId } ?: currentUserId,
                                    userId = currentUserId,
                                    username = currentUsername,
                                    avatarUrl = currentUserAvatar,
                                    text = noteText.trim().ifBlank { if (trackName.isNotBlank()) "♪ $trackName" else "" },
                                    musicTrackId = trackId.ifBlank { null },
                                    musicTrackName = trackName.ifBlank { null },
                                    musicTrackArtist = trackArtist.ifBlank { null },
                                    musicTrackUrl = trackUrl.ifBlank { null },
                                    musicTrackArtwork = trackArtwork.ifBlank { null },
                                    musicProvider = "S45",
                                    musicDurationSeconds = clipDurationSeconds,
                                    audience = selectedAudience,
                                    reactions = existingNote?.reactions ?: emptyMap(),
                                    clipId = uploadedClipId
                                )
                                val success = FlagshipFeaturesRepository.publishNote(note)
                                isSubmitting = false
                                if (success) {
                                    Toast.makeText(context, "Note shared!", Toast.LENGTH_SHORT).show()
                                    onPublished()
                                } else {
                                    Toast.makeText(context, "Failed to share note", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        enabled = !isSubmitting && canShare,
                        shape = RoundedCornerShape(22.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Color(0xFF4F5BD5),
                            contentColor = Color.White,
                            disabledContainerColor = palette.fieldSurface,
                            disabledContentColor = palette.secondaryText
                        ),
                        contentPadding = PaddingValues(horizontal = 22.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("share_note_button")
                    ) {
                        if (isSubmitting) {
                            CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                        } else {
                            Text("Share", fontWeight = FontWeight.Bold, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }

    if (showMusicPicker) {
        QuickMusicPickerDialog(
            onDismiss = {
                GlobalAudioPreviewManager.stop()
                showMusicPicker = false
            },
            onSelect = { name, artist, url, artwork, id ->
                trackName = name
                trackArtist = artist
                trackUrl = url
                trackArtwork = artwork
                trackId = id
                clipStartSeconds = 0
                showMusicPicker = false
                if (url.isNotBlank()) {
                    showAudioTrimmer = true
                }
            }
        )
    }

    if (showAudioTrimmer && trackName.isNotBlank()) {
        NoteAudioTrimmerSheet(
            trackName = trackName,
            trackArtist = trackArtist,
            trackUrl = trackUrl,
            trackArtwork = trackArtwork,
            initialStartSeconds = clipStartSeconds,
            initialClipDuration = clipDurationSeconds,
            onDismiss = {
                GlobalAudioPreviewManager.stop()
                showAudioTrimmer = false
            },
            onDone = { startSec, durSec ->
                clipStartSeconds = startSec
                clipDurationSeconds = durSec
                GlobalAudioPreviewManager.stop()
                showAudioTrimmer = false
            }
        )
    }
}

/**
 * Screenshot 7 style "New song" 30s audio segment waveform trimmer sheet for Notes.
 */
@Composable
private fun NoteAudioTrimmerSheet(
    trackName: String,
    trackArtist: String,
    trackUrl: String,
    trackArtwork: String,
    initialStartSeconds: Int,
    initialClipDuration: Int,
    onDismiss: () -> Unit,
    onDone: (startSeconds: Int, clipDurationSeconds: Int) -> Unit
) {
    val context = LocalContext.current
    val palette = com.example.ui.components.rememberSocialSheetPalette()
    var clipStartSeconds by remember { mutableIntStateOf(initialStartSeconds.coerceIn(0, 60)) }
    var clipDurationSeconds by remember { mutableIntStateOf(initialClipDuration.coerceIn(10, 30)) }
    val isPlaying by GlobalAudioPreviewManager.isPlaying.collectAsState()
    val currentUrl by GlobalAudioPreviewManager.currentUrl.collectAsState()
    val isPreviewPlaying = isPlaying && currentUrl == trackUrl && trackUrl.isNotBlank()

    LaunchedEffect(trackUrl) {
        if (trackUrl.isNotBlank() && !isPreviewPlaying) {
            GlobalAudioPreviewManager.playOrToggle(context, trackUrl)
        }
    }

    val rawNavBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val safeBottomPad = if (rawNavBottom > 0.dp) rawNavBottom else 20.dp

    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)
    ) {
        BackHandler { onDismiss() }
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) { onDismiss() },
            contentAlignment = Alignment.BottomCenter
        ) {
            Surface(
                shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
                color = palette.sheetContainer,
                shadowElevation = 18.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { }
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 18.dp, vertical = 10.dp)
                        .padding(bottom = safeBottomPad),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        modifier = Modifier
                            .width(33.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(1.5.dp))
                            .background(palette.grabber)
                    )
                    Spacer(modifier = Modifier.height(12.dp))

                    Box(modifier = Modifier.fillMaxWidth()) {
                        Text(
                            text = "New song",
                            color = palette.primaryText,
                            fontWeight = FontWeight.Bold,
                            fontSize = 17.sp,
                            modifier = Modifier.align(Alignment.CenterStart)
                        )
                        Text(
                            text = "Done",
                            color = Color(0xFF4F5BD5),
                            fontWeight = FontWeight.Bold,
                            fontSize = 16.sp,
                            modifier = Modifier
                                .align(Alignment.CenterEnd)
                                .bounceClick(pressedScale = 0.92f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) { onDone(clipStartSeconds, clipDurationSeconds) }
                                .padding(4.dp)
                        )
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(palette.fieldSurface),
                        contentAlignment = Alignment.Center
                    ) {
                        if (trackArtwork.isNotBlank()) {
                            AsyncImage(
                                model = trackArtwork,
                                contentDescription = trackName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color(0xFFE1306C))
                        }
                    }

                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = trackName,
                        color = palette.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 16.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (trackArtist.isNotBlank()) {
                        Text(
                            text = trackArtist,
                            color = palette.secondaryText,
                            fontSize = 13.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Scrub timeline + Duration badge + Stop/Play toggle (Screenshot 7)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .border(1.5.dp, palette.grabber.copy(alpha = 0.55f), CircleShape)
                                .bounceClick(pressedScale = 0.92f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    clipDurationSeconds = when (clipDurationSeconds) {
                                        30 -> 15
                                        else -> 30
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = "$clipDurationSeconds",
                                color = palette.secondaryText,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(palette.fieldSurface)
                        ) {
                            val startFrac = (clipStartSeconds / 60f).coerceIn(0f, 0.7f)
                            Box(
                                modifier = Modifier
                                    .fillMaxHeight()
                                    .fillMaxWidth(0.30f)
                                    .offset(x = (startFrac * 180).dp)
                                    .clip(RoundedCornerShape(2.dp))
                                    .background(Color(0xFFE1306C))
                            )
                        }

                        Spacer(modifier = Modifier.width(12.dp))

                        Box(
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(palette.primaryText)
                                .bounceClick(pressedScale = 0.92f)
                                .clickable(
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null
                                ) {
                                    if (trackUrl.isNotBlank()) {
                                        GlobalAudioPreviewManager.playOrToggle(context, trackUrl)
                                    }
                                },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = if (isPreviewPlaying) Icons.Default.Stop else Icons.Default.PlayArrow,
                                contentDescription = if (isPreviewPlaying) "Pause" else "Play",
                                tint = palette.sheetContainer,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(14.dp))

                    // Draggable Waveform Trim Box (Screenshot 7)
                    val heights = remember {
                        listOf(0.35f, 0.55f, 0.42f, 0.80f, 0.65f, 0.92f, 0.50f, 0.88f, 0.74f, 0.45f, 0.95f, 0.68f, 0.78f, 0.48f, 0.85f, 0.60f, 0.40f, 0.72f, 0.55f, 0.38f)
                    }
                    var dragAccPx by remember { mutableFloatStateOf(0f) }
                    val dragWaveformState = rememberDraggableState { dx ->
                        dragAccPx += dx
                        val stepPx = 12f
                        if (kotlin.math.abs(dragAccPx) >= stepPx) {
                            val secDelta = (dragAccPx / stepPx).toInt()
                            dragAccPx -= secDelta * stepPx
                            clipStartSeconds = (clipStartSeconds - secDelta).coerceIn(0, 45)
                        }
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .border(2.dp, Color(0xFFFFD60A), RoundedCornerShape(14.dp))
                            .background(palette.fieldSurface.copy(alpha = 0.65f))
                            .draggable(
                                state = dragWaveformState,
                                orientation = Orientation.Horizontal
                            )
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            for (idx in heights.indices) {
                                val shifted = heights[(idx + clipStartSeconds) % heights.size]
                                Box(
                                    modifier = Modifier
                                        .width(3.5.dp)
                                        .height((40.dp * shifted).coerceAtLeast(8.dp))
                                        .clip(RoundedCornerShape(2.dp))
                                        .background(palette.secondaryText.copy(alpha = 0.65f))
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "Clip: ${clipStartSeconds}s – ${clipStartSeconds + clipDurationSeconds}s • Drag waveform to adjust",
                        color = palette.secondaryText,
                        fontSize = 11.5.sp
                    )
                }
            }
        }
    }
}

/**
 * S45 Indian Music API Picker Sheet
 */
@Composable
fun QuickMusicPickerDialog(
    onDismiss: () -> Unit,
    onSelect: (trackName: String, trackArtist: String, trackUrl: String, trackArtwork: String, trackId: String) -> Unit
) {
    AudioPickerSheet(
        onDismiss = onDismiss,
        onTrackSelected = { track ->
            onSelect(
                track.name?.takeIf { it.isNotBlank() } ?: "Unknown Track",
                track.artistName?.takeIf { it.isNotBlank() } ?: "Unknown Artist",
                track.previewUrl.orEmpty(),
                track.artworkUrl.orEmpty(),
                track.id?.toString() ?: "${track.name}_${track.artistName}".hashCode().toString()
            )
        }
    )
}

/**
 * Compact Instagram-style Friend Note Viewer Sheet with Emoji Reactions & Direct Message Reply
 */
@Composable
fun FriendNoteViewerSheet(
    note: UserNote,
    currentUserId: String,
    onDismiss: () -> Unit,
    onViewProfile: (userId: String) -> Unit,
    onSendReply: (String) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var replyText by remember(note.userId, note.text) { mutableStateOf("") }
    var selectedReaction by remember(note.userId, note.expiresAt, currentUserId, note.reactions[currentUserId]) {
        mutableStateOf(note.reactions[currentUserId].orEmpty())
    }
    var savingReaction by remember(note.userId, note.expiresAt, currentUserId) { mutableStateOf(false) }

    val isPlaying by GlobalAudioPreviewManager.isPlaying.collectAsState()
    val isBuffering by GlobalAudioPreviewManager.isLoading.collectAsState()
    val currentUrl by GlobalAudioPreviewManager.currentUrl.collectAsState()
    val isThisNotePlaying = isPlaying && currentUrl == note.musicTrackUrl
    val isThisNoteBuffering = isBuffering && currentUrl == note.musicTrackUrl

    val reactionEmojis = listOf("❤️", "😂", "🔥", "👏", "😮", "😢", "💯", "🙌")

    DisposableEffect(Unit) {
        onDispose {
            GlobalAudioPreviewManager.stop()
        }
    }

    LaunchedEffect(note.userId, currentUserId) {
        if (currentUserId.isNotEmpty() && note.userId != currentUserId) {
            FlagshipFeaturesRepository.recordNoteView(note.userId, currentUserId)
        }
    }

    // Auto-play Note music track smoothly without manual play tap
    LaunchedEffect(note.id, note.musicTrackUrl) {
        val url = note.musicTrackUrl
        if (!url.isNullOrBlank()) {
            if (GlobalAudioPreviewManager.currentUrl.value != url || !GlobalAudioPreviewManager.isPlaying.value) {
                GlobalAudioPreviewManager.playOrToggle(context, url)
            }
        }
    }

    Dialog(
        onDismissRequest = {
            GlobalAudioPreviewManager.stop()
            onDismiss()
        },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.92f)
                .wrapContentHeight(),
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surface,
            tonalElevation = 6.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // Header: Profile & Timestamp
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .clickable {
                                GlobalAudioPreviewManager.stop()
                                onViewProfile(note.userId)
                            }
                    ) {
                        if (note.avatarUrl.isNotEmpty()) {
                            AsyncImage(
                                model = note.avatarUrl,
                                contentDescription = "${note.username}'s Profile",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Crop
                            )
                        } else {
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(Icons.Default.Person, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }

                    Spacer(modifier = Modifier.width(12.dp))

                    Column(
                        modifier = Modifier
                            .weight(1f)
                            .clickable {
                                GlobalAudioPreviewManager.stop()
                                onViewProfile(note.userId)
                            }
                    ) {
                        Text(note.username, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(
                            formatNoteTimeAgo(note.createdAt),
                            fontSize = 11.sp,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    IconButton(
                        onClick = {
                            GlobalAudioPreviewManager.stop()
                            onDismiss()
                        },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "Close", tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }

                // Main Thought Bubble Box
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.15f)),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "\"${note.text}\"",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.Medium,
                            lineHeight = 22.sp,
                            color = MaterialTheme.colorScheme.onSurface
                        )

                        ViewNoteClip(note = note)

                        // S45 Music Preview Card
                        if (!note.musicTrackName.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!note.musicTrackArtwork.isNullOrBlank()) {
                                        AsyncImage(
                                            model = note.musicTrackArtwork,
                                            contentDescription = null,
                                            modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                        Spacer(modifier = Modifier.width(10.dp))
                                    } else {
                                        Box(
                                            modifier = Modifier
                                                .size(40.dp)
                                                .clip(RoundedCornerShape(8.dp))
                                                .background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(20.dp))
                                        }
                                        Spacer(modifier = Modifier.width(10.dp))
                                    }

                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(
                                            text = note.musicTrackName,
                                            fontSize = 12.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        Text(
                                            text = note.musicTrackArtist ?: "S45 Music Track",
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }

                                    if (!note.musicTrackUrl.isNullOrBlank()) {
                                        IconButton(
                                            onClick = {
                                                GlobalAudioPreviewManager.playOrToggle(context, note.musicTrackUrl)
                                            },
                                            modifier = Modifier.size(36.dp)
                                        ) {
                                            if (isThisNoteBuffering) {
                                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                            } else {
                                                Icon(
                                                    if (isThisNotePlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                                                    contentDescription = "Play preview",
                                                    tint = MaterialTheme.colorScheme.primary,
                                                    modifier = Modifier.size(28.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Quick Emoji Reactions
                Column {
                    Text(
                        text = "React to Note",
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    LazyRow(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(reactionEmojis) { emoji ->
                            val isSelected = selectedReaction == emoji
                            Surface(
                                enabled = !savingReaction,
                                onClick = {
                                    if (savingReaction) return@Surface
                                    val previous = selectedReaction
                                    val newEmoji = toggleNoteReaction(previous, emoji)
                                    selectedReaction = newEmoji
                                    savingReaction = true
                                    scope.launch {
                                        try {
                                            if (!FlagshipFeaturesRepository.reactToNote(note, currentUserId, newEmoji)) {
                                                selectedReaction = previous
                                                Toast.makeText(context, "Couldn’t save reaction. Reopen the note and try again.", Toast.LENGTH_SHORT).show()
                                            }
                                        } finally { savingReaction = false }
                                    }
                                },
                                shape = CircleShape,
                                color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                border = if (isSelected) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
                                modifier = Modifier.size(44.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    if (emoji == "❤️") NoteHeart(isSelected) else Text(emoji, fontSize = 18.sp)
                                }
                            }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                    listOf("👀", "🥰", "🔥", "❤️", "👏", "😂").forEach { emoji ->
                        TextButton(onClick = { replyText += emoji }, modifier = Modifier.weight(1f)) {
                            Text(emoji, fontSize = 20.sp)
                        }
                    }
                }
                OutlinedTextField(
                    value = replyText,
                    onValueChange = { replyText = it },
                    maxLines = 4,
                    placeholder = { Text("Reply to @${note.username}...", fontSize = 13.sp) },
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("note_reply_input"),
                    trailingIcon = {
                        if (replyText.isNotBlank()) {
                            IconButton(
                                onClick = {
                                    if (note.expiresAt <= System.currentTimeMillis()) {
                                        Toast.makeText(context, "This note has expired", Toast.LENGTH_SHORT).show()
                                        onDismiss()
                                        return@IconButton
                                    }
                                    onSendReply(replyText.trim())
                                }
                            ) {
                                Icon(
                                    Icons.AutoMirrored.Filled.Send,
                                    contentDescription = "Send",
                                    tint = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                )
            }
        }
    }
}

/**
 * Own Note Management Sheet (View, Edit, Delete)
 */
@Composable
fun MyNoteOptionsDialog(
    note: UserNote,
    currentUserId: String,
    onDismiss: () -> Unit,
    onEdit: () -> Unit,
    onDeleted: () -> Unit,
    onViewProfile: (userId: String) -> Unit = {}
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var showConfirmDelete by remember { mutableStateOf(false) }

    val isPlayingTrack by GlobalAudioPreviewManager.isPlaying.collectAsState()
    val currentPlayingUrl by GlobalAudioPreviewManager.currentUrl.collectAsState()
    val isTrackPlaying = isPlayingTrack && currentPlayingUrl == note.musicTrackUrl

    DisposableEffect(Unit) {
        onDispose {
            GlobalAudioPreviewManager.stop()
        }
    }

    if (showConfirmDelete) {
        AlertDialog(
            onDismissRequest = { showConfirmDelete = false },
            title = { Text("Delete note?", fontWeight = FontWeight.Bold) },
            text = { Text("Your note will be immediately removed and will no longer be visible to your friends.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        showConfirmDelete = false
                        scope.launch {
                            FlagshipFeaturesRepository.deleteNote(currentUserId)
                            Toast.makeText(context, "Note deleted", Toast.LENGTH_SHORT).show()
                            onDeleted()
                        }
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) {
                    Text("Delete")
                }
            },
            dismissButton = {
                TextButton(onClick = { showConfirmDelete = false }) {
                    Text("Cancel")
                }
            }
        )
    }

    AlertDialog(
        onDismissRequest = {
            GlobalAudioPreviewManager.stop()
            onDismiss()
        },
        title = {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Note shared", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                Spacer(modifier = Modifier.height(8.dp))
                val myNoteAvatar = com.example.model.RepositoryManager.currentUserAvatar.ifBlank {
                    "https://ui-avatars.com/api/?name=${note.username.ifBlank { "User" }}&background=random"
                }
                AsyncImage(
                    model = myNoteAvatar,
                    contentDescription = "Your Avatar",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(CircleShape)
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "\"${note.text}\"",
                            fontWeight = FontWeight.Medium,
                            fontSize = 15.sp,
                            lineHeight = 20.sp
                        )

                        ViewNoteClip(note = note)

                        if (!note.musicTrackName.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(10.dp))
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Row(
                                    modifier = Modifier.padding(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    if (!note.musicTrackArtwork.isNullOrBlank()) {
                                        AsyncImage(
                                            model = note.musicTrackArtwork,
                                            contentDescription = "Cover",
                                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)),
                                            contentScale = ContentScale.Crop
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                    } else {
                                        Box(
                                            modifier = Modifier.size(38.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.primary),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                                        }
                                        Spacer(modifier = Modifier.width(8.dp))
                                    }
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text(note.musicTrackName, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                        Text(note.musicTrackArtist ?: "Unknown Artist", fontSize = 10.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                                    }
                                    if (!note.musicTrackUrl.isNullOrBlank()) {
                                        IconButton(
                                            onClick = {
                                                GlobalAudioPreviewManager.playOrToggle(context, note.musicTrackUrl)
                                            },
                                            modifier = Modifier.size(34.dp)
                                        ) {
                                            Icon(
                                                if (isTrackPlaying) Icons.Default.PauseCircle else Icons.Default.PlayCircle,
                                                contentDescription = "Play/Pause",
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(28.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Audience indicator
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        if (note.audience == "close_friends") Icons.Default.Star else Icons.Default.Group,
                        contentDescription = null,
                        tint = if (note.audience == "close_friends") Color(0xFF10B981) else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(14.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (note.audience == "close_friends") "Shared with Close Friends ⭐" else "Shared with followers you follow back",
                        fontSize = 11.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                // Reactions received summary
                val received = note.reactions.values.filter { it.isNotBlank() }
                if (received.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(4.dp))
                    Text("Reactions received (${received.size})", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        received.distinct().take(6).forEach { emo ->
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.size(32.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Text(emo, fontSize = 14.sp)
                                }
                            }
                        }
                    }
                }

                // 👁 SEEN BY / VIEWERS LIST (Instagram Story Viewer style)
                Spacer(modifier = Modifier.height(4.dp))
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(
                                Icons.Default.Visibility,
                                contentDescription = "Viewers",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                text = "Seen by ${note.viewers.size}",
                                fontWeight = FontWeight.Bold,
                                fontSize = 12.sp,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }

                        Spacer(modifier = Modifier.height(6.dp))

                        if (note.viewers.isEmpty()) {
                            Text(
                                text = "No views yet. Friends who see your note will appear here.",
                                fontSize = 11.sp,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        } else {
                            Column(
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(max = 140.dp)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                note.viewers.forEach { viewerId ->
                                    var viewerUser by remember { mutableStateOf<com.example.model.User?>(null) }
                                    LaunchedEffect(viewerId) {
                                        try {
                                            val doc = com.example.model.RepositoryManager.firestore.collection("users").document(viewerId).get().await()
                                            viewerUser = com.example.model.User(
                                                id = doc.id,
                                                username = doc.getString("username") ?: "User",
                                                displayName = doc.getString("displayName") ?: doc.getString("name") ?: "",
                                                avatarUrl = doc.getString("profilePicUrl") ?: doc.getString("avatarUrl") ?: "",
                                                isVerified = doc.getBoolean("isVerified") ?: false
                                            )
                                        } catch (_: Exception) {}
                                    }

                                    val viewTime = note.viewerDetails[viewerId] ?: note.createdAt
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(8.dp))
                                            .clickable {
                                                GlobalAudioPreviewManager.stop()
                                                onDismiss()
                                                onViewProfile(viewerId)
                                            }
                                            .padding(vertical = 4.dp, horizontal = 2.dp)
                                    ) {
                                        StoryAvatar(
                                            userId = viewerId,
                                            size = 30.dp,
                                            avatarUrl = viewerUser?.avatarUrl.orEmpty(),
                                            username = viewerUser?.username.orEmpty(),
                                            displayName = viewerUser?.displayName.orEmpty(),
                                            enableStoryTap = true
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Column(modifier = Modifier.weight(1f)) {
                                            Row(verticalAlignment = Alignment.CenterVertically) {
                                                Text(
                                                    text = viewerUser?.username ?: "user_${viewerId.take(5)}",
                                                    fontWeight = FontWeight.SemiBold,
                                                    fontSize = 12.sp,
                                                    color = MaterialTheme.colorScheme.onSurface,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (viewerUser?.isVerified == true) {
                                                    Spacer(modifier = Modifier.width(3.dp))
                                                    Icon(Icons.Default.Verified, contentDescription = "Verified", tint = Color(0xFF1D9BF0), modifier = Modifier.size(11.dp))
                                                }
                                            }
                                            if (!viewerUser?.displayName.isNullOrBlank()) {
                                                Text(
                                                    text = viewerUser?.displayName.orEmpty(),
                                                    fontSize = 10.sp,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1
                                                )
                                            }
                                        }
                                        Text(
                                            text = formatNoteTimeAgo(viewTime),
                                            fontSize = 10.sp,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Shared with friends · ${formatNoteExpiryRemaining(note.expiresAt)}",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(modifier = Modifier.height(4.dp))
                Button(
                    onClick = {
                        GlobalAudioPreviewManager.stop()
                        onEdit()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFF4A5DF9)),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(46.dp)
                ) {
                    Text("Leave a new note", color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.5.sp)
                }
                TextButton(
                    onClick = { showConfirmDelete = true },
                    colors = ButtonDefaults.textButtonColors(contentColor = Color(0xFF60A5FA))
                ) {
                    Text("Delete note", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        },
        dismissButton = {}
    )
}
