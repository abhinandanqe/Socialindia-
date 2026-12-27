package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Send
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.example.api.ITunesTrack
import com.example.model.RepositoryManager
import com.example.model.Video
import com.example.repository.SavedAudioRepository
import com.example.ui.components.AudioMiniPlayer
import com.example.ui.components.AudioRow
import com.example.ui.components.StoryAvatar
import com.example.ui.components.rememberSocialSheetPalette
import com.example.ui.effects.RainbowDustPlaceholder
import com.example.utils.AudioColorUtils
import com.example.utils.GlobalAudioPreviewManager
import com.example.utils.NumberFormatUtils
import com.example.utils.SoundManager
import com.example.utils.bounceClick
import kotlinx.coroutines.tasks.await

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MusicExploreBottomSheet(
    video: Video,
    feed: List<Video>,
    onOpenReel: (String) -> Unit,
    onDismiss: () -> Unit,
    onUseAudio: () -> Unit = {}
) {
    val context = LocalContext.current
    val palette = rememberSocialSheetPalette()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val attached = com.example.api.attachedPostAudioUrl(video.musicTrackUrl, video.musicTrack)
    val source = attached ?: video.videoUrl
    // Only show accessible media from the viewer's filtered feed. Never group by display name.
    val relatedVideos = remember(feed, source) {
        feed.filter { item ->
            !item.isMediaAnImage && !item.isExclusiveLockedEligible && !item.isTrialReel &&
                source.isNotBlank() && (item.videoUrl == source ||
                    com.example.api.attachedPostAudioUrl(item.musicTrackUrl, item.musicTrack) == source)
        }.distinctBy { it.id }.sortedByDescending { it.viewsCount }
    }

    val featuredTrack = remember(video.id, video.musicTrack, video.musicTrackUrl, video.musicTrackImageUrl) {
        ITunesTrack(
            id = video.id.hashCode().toLong(),
            name = if (attached == null) "Sound by @${video.user.username}" else video.musicTrack.ifBlank { "Music" },
            artistName = "@${video.user.username.ifBlank { "Creator" }}",
            previewUrl = source,
            artworkUrl = video.musicTrackImageUrl?.takeIf { it.isNotBlank() } ?: video.user.avatarUrl,
            category = "Trending",
            durationSeconds = 30
        )
    }

    LaunchedEffect(Unit) {
        SavedAudioRepository.ensureLoaded(context)
    }

    val savedKeys by SavedAudioRepository.savedKeys.collectAsStateWithLifecycle()
    val isTrackSaved = savedKeys.contains(AudioColorUtils.trackStableKey(featuredTrack))

    val previewPlaying by GlobalAudioPreviewManager.isPlaying.collectAsStateWithLifecycle()
    val currentUrlGlobal by GlobalAudioPreviewManager.currentUrl.collectAsStateWithLifecycle()
    val playUrl = featuredTrack.previewUrl.orEmpty()
    val song = if (attached != null) {
        com.example.audio.rememberSongPlayback(playUrl, featuredTrack.name.orEmpty(), featuredTrack.artistName.orEmpty())
    } else null
    val isPreviewActive = song?.active ?: (currentUrlGlobal == playUrl && playUrl.isNotBlank())
    val isPlayingGlobal = song?.playing ?: previewPlaying
    fun togglePlayback() {
        if (song != null) song.toggle() else GlobalAudioPreviewManager.playOrToggle(context, playUrl)
    }
    DisposableEffect(Unit) {
        onDispose {
            GlobalAudioPreviewManager.stop()
        }
    }

    ModalBottomSheet(
        onDismissRequest = {
            GlobalAudioPreviewManager.stop()
            onDismiss()
        },
        sheetState = sheetState,
        containerColor = palette.sheetContainer,
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
        modifier = Modifier.fillMaxHeight(0.95f),
        dragHandle = {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp, bottom = 6.dp)
                    .width(33.dp)
                    .height(3.dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(palette.grabber)
            )
        }
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(palette.sheetContainer)
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = "Back",
                        tint = palette.primaryText,
                        modifier = Modifier
                            .size(24.dp)
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                GlobalAudioPreviewManager.stop()
                                onDismiss()
                            }
                    )
                    Spacer(modifier = Modifier.width(16.dp))
                    Text(
                        text = "Audio",
                        color = palette.primaryText,
                        fontWeight = FontWeight.Bold,
                        fontSize = 18.sp,
                        modifier = Modifier.weight(1f)
                    )
                    StoryAvatar(
                        userId = video.userId,
                        size = 28.dp,
                        avatarUrl = video.user.avatarUrl,
                        username = video.user.username,
                        displayName = video.user.displayName
                    )
                    Spacer(modifier = Modifier.width(14.dp))
                    Icon(
                        Icons.Default.Send,
                        contentDescription = "Share Audio",
                        tint = palette.primaryText,
                        modifier = Modifier
                            .size(22.dp)
                            .bounceClick(pressedScale = 0.92f)
                            .clickable(
                                interactionSource = remember { MutableInteractionSource() },
                                indication = null
                            ) {
                                SoundManager.playClickSound()
                                val shareIntent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(android.content.Intent.EXTRA_SUBJECT, "Listen to ${featuredTrack.name} on Social India")
                                    putExtra(android.content.Intent.EXTRA_TEXT, "Listen to '${featuredTrack.name}' on Social India")
                                }
                                runCatching { context.startActivity(android.content.Intent.createChooser(shareIntent, "Share Audio")) }
                            }
                    )
                }

                // Shared AudioRow for the featured sound (live preview, bookmark, equalizer, marquee)
                AudioRow(
                    track = featuredTrack,
                    isActiveTrack = isPreviewActive,
                    isPlaying = isPreviewActive && isPlayingGlobal,
                    isTrending = true,
                    isSaved = isTrackSaved,
                    palette = palette,
                    onClick = {
                        SoundManager.playClickSound()
                        if (playUrl.isNotBlank()) {
                            togglePlayback()
                        } else {
                            Toast.makeText(context, "Audio preview unavailable", Toast.LENGTH_SHORT).show()
                        }
                    },
                    onBookmarkClick = {
                        SoundManager.playClickSound()
                        val savedNow = SavedAudioRepository.toggleSave(context, featuredTrack)
                        Toast.makeText(context, if (savedNow) "Audio saved" else "Removed from Saved", Toast.LENGTH_SHORT).show()
                    }
                )

                Text(
                    text = "${relatedVideos.size} matching in your Reels feed",
                    color = palette.secondaryText,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)
                )

                // Grid of videos using this sound
                val bottomClearance = if (isPreviewActive) 92.dp else 24.dp
                if (relatedVideos.isEmpty()) {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Text("No reels found for this audio.", color = palette.secondaryText)
                    }
                } else {
                    LazyVerticalGrid(
                        columns = GridCells.Fixed(3),
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(bottom = bottomClearance)
                    ) {
                        items(relatedVideos, key = { it.id }) { reel ->
                            Box(
                                modifier = Modifier
                                    .aspectRatio(9f / 16f)
                                    .border(0.5.dp, Color.Black.copy(alpha = 0.25f))
                                    .clickable {
                                        GlobalAudioPreviewManager.stop()
                                        onOpenReel(reel.id)
                                    }
                            ) {
                                AsyncImage(
                                    model = reel.thumbnailUrl.ifBlank { reel.videoUrl },
                                    contentDescription = "Thumbnail",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Crop
                                )
                                Row(
                                    modifier = Modifier
                                        .align(Alignment.BottomStart)
                                        .padding(6.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(Icons.Default.PlayArrow, contentDescription = null, tint = Color.White, modifier = Modifier.size(13.dp))
                                    Spacer(modifier = Modifier.width(2.dp))
                                    Text(
                                        text = NumberFormatUtils.formatCount(reel.viewsCount),
                                        color = Color.White,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Shared AudioMiniPlayer docked 9dp at bottom
            AudioMiniPlayer(
                track = if (isPreviewActive) featuredTrack else featuredTrack,
                isPlaying = isPreviewActive && isPlayingGlobal,
                onTogglePlayPause = {
                    if (playUrl.isNotBlank()) {
                        togglePlayback()
                    }
                },
                onUseAudio = {
                    GlobalAudioPreviewManager.stop()
                    GlobalState.preselectedMusicTrack.value = featuredTrack
                    onUseAudio()
                    onDismiss()
                },
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 9.dp, vertical = 9.dp)
            )
        }
    }
}
