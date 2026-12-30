package com.example.ui.components

import android.content.Context
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCut
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.MusicOff
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import coil.ImageLoader
import coil.compose.SubcomposeAsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.request.SuccessResult
import com.example.api.ITunesTrack
import com.example.api.MusicClient
import com.example.model.RepositoryManager
import com.example.repository.SavedAudioRepository
import com.example.ui.effects.RainbowDustPlaceholder
import com.example.ui.motion.rememberReducedMotionEnabled
import com.example.utils.AudioColorUtils
import com.example.utils.ExoPlayerUtils
import com.example.utils.GlobalAudioPreviewManager
import com.example.utils.GlobalMediaSessionManager
import com.example.utils.MediaSource
import com.example.utils.SoundManager
import com.example.utils.bounceClick
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

private val SharedAudioChips = listOf("For you", "Trending", "Saved", "Original audio")
private val EqualizerBarColor = Color(0xFF8AB4F8)
private val TrendingArrowPink = Color(0xFFFF3B6B)

@Composable
fun AudioPickerSheet(
    onDismiss: () -> Unit,
    onTrackSelected: (ITunesTrack) -> Unit,
    initialChip: String = "For you"
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val palette = rememberSocialSheetPalette()
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current

    LaunchedEffect(Unit) {
        SavedAudioRepository.ensureLoaded(context)
        GlobalAudioPreviewManager.stop()
    }

    var searchQuery by remember { mutableStateOf("") }
    var debouncedQuery by remember { mutableStateOf("") }
    var selectedChip by remember { mutableStateOf(if (initialChip in SharedAudioChips) initialChip else "For you") }
    var apiTracks by remember { mutableStateOf<List<ITunesTrack>>(emptyList()) }
    var originalTracks by remember { mutableStateOf<List<ITunesTrack>>(emptyList()) }
    var isLoadingTracks by remember { mutableStateOf(true) }
    var isLoadingMoreTracks by remember { mutableStateOf(false) }
    var currentMusicPage by remember(selectedChip, debouncedQuery) { mutableIntStateOf(1) }
    var hasMoreTracks by remember(selectedChip, debouncedQuery) { mutableStateOf(true) }
    var lastOriginalDoc by remember(selectedChip) { mutableStateOf<com.google.firebase.firestore.DocumentSnapshot?>(null) }
    val musicListState = androidx.compose.foundation.lazy.rememberLazyListState()

    val savedTracks by SavedAudioRepository.savedTracks.collectAsStateWithLifecycle()
    val savedKeys by SavedAudioRepository.savedKeys.collectAsStateWithLifecycle()

    var activeTrack by remember { mutableStateOf<ITunesTrack?>(null) }
    var activeRowKey by remember { mutableStateOf<String?>(null) }
    var isPreviewPlaying by remember { mutableStateOf(false) }
    var previewJob by remember { mutableStateOf<Job?>(null) }

    // Dedicated ExoPlayer + Android AudioFocus for crisp 30s preview playback
    val previewPlayer = remember {
        runCatching {
            ExoPlayerUtils.createExoPlayer(context, isMusic = true).apply {
                repeatMode = Player.REPEAT_MODE_ONE
            }
        }.getOrNull()
    }
    val audioManager = remember { context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager }
    var focusRequestObj by remember { mutableStateOf<AudioFocusRequest?>(null) }
    val audioFocusListener = remember {
        AudioManager.OnAudioFocusChangeListener { change ->
            if (change == AudioManager.AUDIOFOCUS_LOSS ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT ||
                change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK
            ) {
                previewPlayer?.pause()
                isPreviewPlaying = false
            }
        }
    }

    fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return true
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                        .build()
                )
                .setOnAudioFocusChangeListener(audioFocusListener)
                .build()
            focusRequestObj = req
            am.requestAudioFocus(req) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        } else {
            @Suppress("DEPRECATION")
            am.requestAudioFocus(audioFocusListener, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) ==
                AudioManager.AUDIOFOCUS_REQUEST_GRANTED
        }
    }

    fun abandonAudioFocus() {
        val am = audioManager ?: return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            focusRequestObj?.let { am.abandonAudioFocusRequest(it) }
            focusRequestObj = null
        } else {
            @Suppress("DEPRECATION")
            am.abandonAudioFocus(audioFocusListener)
        }
    }

    fun stopAudioPreview(clearActiveBar: Boolean = true) {
        previewJob?.cancel()
        runCatching { previewPlayer?.pause() }
        if (clearActiveBar) {
            runCatching { previewPlayer?.stop() }
            activeTrack = null
            activeRowKey = null
        }
        isPreviewPlaying = false
        abandonAudioFocus()
        GlobalMediaSessionManager.releaseFocus(MediaSource.MUSIC_PREVIEW, context)
    }

    fun startOrTogglePreview(track: ITunesTrack, rowKey: String? = null) {
        val url = track.previewUrl?.trim().orEmpty()
        if (url.isBlank()) {
            Toast.makeText(context, "Preview unavailable for this track", Toast.LENGTH_SHORT).show()
            return
        }
        val targetRowKey = rowKey ?: AudioColorUtils.trackStableKey(track)
        val sameTrack = activeRowKey == targetRowKey && activeTrack != null
        if (sameTrack) {
            if (isPreviewPlaying) {
                runCatching { previewPlayer?.pause() }
                isPreviewPlaying = false
                abandonAudioFocus()
            } else {
                GlobalMediaSessionManager.requestFocus(MediaSource.MUSIC_PREVIEW, context)
                requestAudioFocus()
                runCatching { previewPlayer?.play() }
                isPreviewPlaying = true
            }
            return
        }

        previewJob?.cancel()
        activeTrack = track
        activeRowKey = targetRowKey
        GlobalMediaSessionManager.requestFocus(MediaSource.MUSIC_PREVIEW, context)
        requestAudioFocus()
        isPreviewPlaying = true
        runCatching {
            previewPlayer?.apply {
                stop()
                setMediaItem(MediaItem.fromUri(Uri.parse(url)))
                prepare()
                seekTo(0L)
                play()
            }
        }
        // Cap single preview loop cleanly at 30s intervals
        previewJob = scope.launch {
            while (isPreviewPlaying && activeTrack != null) {
                delay(400L)
                val pos = previewPlayer?.currentPosition ?: 0L
                if (pos >= 30_000L) {
                    previewPlayer?.seekTo(0L)
                }
            }
        }
    }

    DisposableEffect(previewPlayer) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPreviewPlaying = playing
            }
        }
        previewPlayer?.addListener(listener)
        onDispose {
            previewJob?.cancel()
            previewPlayer?.removeListener(listener)
            abandonAudioFocus()
            GlobalMediaSessionManager.releaseFocus(MediaSource.MUSIC_PREVIEW, context)
            ExoPlayerUtils.safeRelease(previewPlayer)
        }
    }

    // Stop cleanly whenever the app backgrounds
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                stopAudioPreview(clearActiveBar = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Local device audio picker
    val audioFilePickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        if (uri != null) {
            runCatching {
                val localTrack = MusicClient.createTrackFromLocalUri(context, uri)
                stopAudioPreview(clearActiveBar = true)
                onTrackSelected(localTrack)
                Toast.makeText(context, "Selected: ${localTrack.name}", Toast.LENGTH_SHORT).show()
                onDismiss()
            }.onFailure { err ->
                Toast.makeText(context, "Could not load audio file", Toast.LENGTH_SHORT).show()
            }
        }
    }

    // 250ms search debounce
    LaunchedEffect(searchQuery) {
        if (searchQuery.isBlank()) {
            debouncedQuery = ""
        } else {
            delay(250L)
            debouncedQuery = searchQuery.trim()
        }
    }

    // Load tracks when chip or debounced query changes
    LaunchedEffect(selectedChip, debouncedQuery) {
        currentMusicPage = 1
        hasMoreTracks = true
        when (selectedChip) {
            "Saved" -> {
                isLoadingTracks = false
                hasMoreTracks = false
            }
            "Original audio" -> {
                isLoadingTracks = originalTracks.isEmpty()
                lastOriginalDoc = null
                try {
                    val (loaded, lastDoc) = withContext(Dispatchers.IO) {
                        val snap = FirebaseFirestore.getInstance()
                            .collection("posts")
                            .orderBy("timestamp", Query.Direction.DESCENDING)
                            .limit(35)
                            .get()
                            .await()
                        val list = snap.documents.mapNotNull { doc ->
                            val isVid = doc.getBoolean("isVideo") == true || doc.getString("mediaType") == "video"
                            val videoUrl = doc.getString("videoUrl") ?: doc.getString("postUrl") ?: ""
                            if (!isVid || videoUrl.isBlank()) return@mapNotNull null
                            val username = doc.getString("username")?.ifBlank { "Creator" } ?: "Creator"
                            val cover = doc.getString("thumbnailUrl") ?: doc.getString("posterUrl") ?: doc.getString("userAvatar") ?: ""
                            val trackTitle = doc.getString("music_track")?.takeIf { it.isNotBlank() && !it.equals("Original Audio", true) }
                                ?: "Original audio - @$username"
                            val audioUrl = doc.getString("music_track_url")?.takeIf { it.isNotBlank() } ?: videoUrl
                            ITunesTrack(
                                id = doc.id.hashCode().toLong(),
                                name = trackTitle,
                                artistName = "@$username",
                                previewUrl = audioUrl,
                                artworkUrl = cover,
                                category = "Original audio",
                                durationSeconds = 30
                            )
                        }.distinctBy { AudioColorUtils.trackStableKey(it) }
                        list to snap.documents.lastOrNull()
                    }
                    originalTracks = loaded
                    lastOriginalDoc = lastDoc
                    hasMoreTracks = lastDoc != null
                } catch (_: Exception) {
                    hasMoreTracks = false
                } finally {
                    isLoadingTracks = false
                }
            }
            else -> {
                val categoryParam = if (selectedChip == "Trending") "🔥 Trending" else "🎵 Bollywood"
                val fallback = MusicClient.searchFallback(debouncedQuery, categoryParam)
                if (apiTracks.isEmpty()) apiTracks = fallback
                isLoadingTracks = apiTracks.isEmpty()
                try {
                    val resp = MusicClient.searchIndianTracks(debouncedQuery, categoryParam, page = 1)
                    apiTracks = if (resp.results.isNotEmpty()) resp.results else fallback
                    hasMoreTracks = resp.results.size >= 10
                } catch (_: Exception) {
                    if (apiTracks.isEmpty()) apiTracks = fallback
                    hasMoreTracks = false
                } finally {
                    isLoadingTracks = false
                }
            }
        }
    }

    val shouldLoadMoreMusic by remember {
        derivedStateOf {
            val info = musicListState.layoutInfo
            val total = info.totalItemsCount
            val lastVisible = info.visibleItemsInfo.lastOrNull()?.index ?: 0
            total > 0 && lastVisible >= total - 5
        }
    }

    LaunchedEffect(shouldLoadMoreMusic, selectedChip, debouncedQuery, hasMoreTracks, isLoadingTracks, isLoadingMoreTracks) {
        if (!shouldLoadMoreMusic || !hasMoreTracks || isLoadingTracks || isLoadingMoreTracks || selectedChip == "Saved") return@LaunchedEffect
        isLoadingMoreTracks = true
        try {
            if (selectedChip == "Original audio") {
                val cursor = lastOriginalDoc ?: run {
                    hasMoreTracks = false
                    return@LaunchedEffect
                }
                val (more, nextDoc) = withContext(Dispatchers.IO) {
                    val snap = FirebaseFirestore.getInstance()
                        .collection("posts")
                        .orderBy("timestamp", Query.Direction.DESCENDING)
                        .startAfter(cursor)
                        .limit(35)
                        .get()
                        .await()
                    val list = snap.documents.mapNotNull { doc ->
                        val isVid = doc.getBoolean("isVideo") == true || doc.getString("mediaType") == "video"
                        val videoUrl = doc.getString("videoUrl") ?: doc.getString("postUrl") ?: ""
                        if (!isVid || videoUrl.isBlank()) return@mapNotNull null
                        val username = doc.getString("username")?.ifBlank { "Creator" } ?: "Creator"
                        val cover = doc.getString("thumbnailUrl") ?: doc.getString("posterUrl") ?: doc.getString("userAvatar") ?: ""
                        val trackTitle = doc.getString("music_track")?.takeIf { it.isNotBlank() && !it.equals("Original Audio", true) }
                            ?: "Original audio - @$username"
                        val audioUrl = doc.getString("music_track_url")?.takeIf { it.isNotBlank() } ?: videoUrl
                        ITunesTrack(
                            id = doc.id.hashCode().toLong(),
                            name = trackTitle,
                            artistName = "@$username",
                            previewUrl = audioUrl,
                            artworkUrl = cover,
                            category = "Original audio",
                            durationSeconds = 30
                        )
                    }
                    list to snap.documents.lastOrNull()
                }
                if (nextDoc == null || more.isEmpty()) {
                    hasMoreTracks = false
                } else {
                    lastOriginalDoc = nextDoc
                    originalTracks = (originalTracks + more).distinctBy { AudioColorUtils.trackStableKey(it) }
                }
            } else {
                val nextPage = currentMusicPage + 1
                val categoryParam = if (selectedChip == "Trending") "🔥 Trending" else "🎵 Bollywood"
                val resp = MusicClient.searchIndianTracks(debouncedQuery, categoryParam, page = nextPage)
                if (resp.results.isEmpty()) {
                    hasMoreTracks = false
                } else {
                    val existingKeys = apiTracks.map { AudioColorUtils.trackStableKey(it) }.toSet()
                    val uniqueNew = resp.results.filter { AudioColorUtils.trackStableKey(it) !in existingKeys }
                    if (uniqueNew.isEmpty()) {
                        hasMoreTracks = false
                    } else {
                        apiTracks = apiTracks + uniqueNew
                        currentMusicPage = nextPage
                    }
                }
            }
        } catch (_: Exception) {
            hasMoreTracks = false
        } finally {
            isLoadingMoreTracks = false
        }
    }

    val policy = com.example.ui.platformPolicy()
    val displayedTracks = remember(selectedChip, debouncedQuery, apiTracks, savedTracks, originalTracks, policy) {
        when (selectedChip) {
            "Saved" -> AudioColorUtils.filterSavedTracks(savedTracks, debouncedQuery)
            "Original audio" -> AudioColorUtils.filterSavedTracks(originalTracks, debouncedQuery)
            else -> apiTracks
        }.filterNot { policy.blocks(it.name.orEmpty(), it.artistName.orEmpty()) }
    }

    var dragOffsetY by remember { mutableFloatStateOf(0f) }
    val dismissThresholdPx = with(density) { 120.dp.toPx() }
    val draggableState = rememberDraggableState { delta ->
        val next = (dragOffsetY + delta).coerceAtLeast(0f)
        dragOffsetY = next
    }

    Dialog(
        onDismissRequest = {
            stopAudioPreview(clearActiveBar = true)
            onDismiss()
        },
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false
        )
    ) {
        BackHandler {
            stopAudioPreview(clearActiveBar = true)
            onDismiss()
        }

        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(Color.Black.copy(alpha = 0.45f))
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    stopAudioPreview(clearActiveBar = true)
                    onDismiss()
                },
            contentAlignment = Alignment.BottomCenter
        ) {
            val rawNavInsetBottom = WindowInsets.navigationBars
                .asPaddingValues().calculateBottomPadding()
            val safeBottomInset = if (rawNavInsetBottom > 0.dp) rawNavInsetBottom else 24.dp

            // Sheet container starts 34dp from screen top, 28dp top corners
            Surface(
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = palette.sheetContainer,
                shadowElevation = 20.dp,
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .padding(top = 34.dp)
                    .offset { IntOffset(0, dragOffsetY.roundToInt()) }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null
                    ) { /* consume touches inside sheet */ }
            ) {
                Box(modifier = Modifier.fillMaxSize()) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(bottom = safeBottomInset)
                    ) {
                        // Grabber zone (33x3dp #8A8B8F, 8dp from top)
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .draggable(
                                    state = draggableState,
                                    orientation = Orientation.Vertical,
                                    onDragStopped = { velocity ->
                                        if (velocity > 1000f || dragOffsetY > dismissThresholdPx) {
                                            stopAudioPreview(clearActiveBar = true)
                                            onDismiss()
                                        } else {
                                            dragOffsetY = 0f
                                        }
                                    }
                                )
                                .padding(top = 8.dp, bottom = 12.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Box(
                                modifier = Modifier
                                    .width(33.dp)
                                    .height(3.dp)
                                    .clip(RoundedCornerShape(1.5.dp))
                                    .background(palette.grabber)
                            )
                        }

                        // Search field: 40dp high, 17dp side margins, #2C2D31 / #EFEFF1, 12dp radius, 24dp magnifier, "Search…" 17sp grey
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 17.dp)
                                .height(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(palette.fieldSurface)
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Search,
                                contentDescription = "Search audio",
                                tint = palette.secondaryText,
                                modifier = Modifier.size(24.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Box(
                                modifier = Modifier.weight(1f),
                                contentAlignment = Alignment.CenterStart
                            ) {
                                if (searchQuery.isEmpty()) {
                                    Text(
                                        text = "Search…",
                                        color = palette.secondaryText,
                                        fontSize = 17.sp,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                BasicTextField(
                                    value = searchQuery,
                                    onValueChange = { searchQuery = it },
                                    singleLine = true,
                                    textStyle = TextStyle(
                                        color = palette.primaryText,
                                        fontSize = 17.sp
                                    ),
                                    cursorBrush = SolidColor(Color(0xFF0095F6)),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("audio_picker_search")
                                )
                            }
                            if (searchQuery.isNotEmpty()) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = "Clear search",
                                    tint = palette.secondaryText,
                                    modifier = Modifier
                                        .size(20.dp)
                                        .bounceClick(pressedScale = 0.92f)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) { searchQuery = "" }
                                )
                            }
                        }

                        Spacer(modifier = Modifier.height(14.dp))

                        // Chips row: 32dp high, 9dp gap, horizontally scrollable, 12dp horizontal padding inside each chip
                        LazyRow(
                            modifier = Modifier.fillMaxWidth(),
                            contentPadding = PaddingValues(horizontal = 17.dp),
                            horizontalArrangement = Arrangement.spacedBy(9.dp)
                        ) {
                            itemsIndexed(SharedAudioChips) { _, chipTitle ->
                                val isSelected = selectedChip == chipTitle
                                Box(
                                    modifier = Modifier
                                        .height(32.dp)
                                        .clip(RoundedCornerShape(16.dp))
                                        .background(
                                            if (isSelected) palette.chipSelectedFill else palette.chipUnselected
                                        )
                                        .bounceClick(pressedScale = 0.92f)
                                        .clickable(
                                            interactionSource = remember { MutableInteractionSource() },
                                            indication = null
                                        ) {
                                            SoundManager.playClickSound()
                                            selectedChip = chipTitle
                                        }
                                        .padding(horizontal = 12.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = chipTitle,
                                        color = if (isSelected) palette.chipSelectedText else palette.primaryText,
                                        fontSize = 15.sp,
                                        fontWeight = FontWeight.Medium,
                                        maxLines = 1
                                    )
                                }
                            }
                        }

                        Spacer(modifier = Modifier.height(10.dp))

                        val bottomMiniPlayerClearance = if (activeTrack != null) 84.dp else 16.dp

                        if (isLoadingTracks && displayedTracks.isEmpty()) {
                            LazyColumn(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(bottom = bottomMiniPlayerClearance)
                            ) {
                                items(8, key = { "audio_skel_$it" }) { idx ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .height(62.dp)
                                            .padding(horizontal = 16.dp),
                                        verticalAlignment = Alignment.CenterVertically
                                    ) {
                                        RainbowDustPlaceholder(
                                            modifier = Modifier.size(46.dp),
                                            shape = RoundedCornerShape(6.dp),
                                            speckCount = 60,
                                            seedOffset = idx * 70
                                        )
                                        Spacer(modifier = Modifier.width(16.dp))
                                        Column(
                                            modifier = Modifier.weight(1f),
                                            verticalArrangement = Arrangement.spacedBy(6.dp)
                                        ) {
                                            RainbowDustPlaceholder(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.6f)
                                                    .height(14.dp),
                                                shape = RoundedCornerShape(4.dp),
                                                speckCount = 50,
                                                seedOffset = idx * 70 + 20
                                            )
                                            RainbowDustPlaceholder(
                                                modifier = Modifier
                                                    .fillMaxWidth(0.42f)
                                                    .height(12.dp),
                                                shape = RoundedCornerShape(4.dp),
                                                speckCount = 40,
                                                seedOffset = idx * 70 + 40
                                            )
                                        }
                                    }
                                }
                            }
                        } else if (displayedTracks.isEmpty() && selectedChip != "Original audio") {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f)
                                    .padding(horizontal = 32.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.Center
                            ) {
                                Icon(
                                    imageVector = if (selectedChip == "Saved") Icons.Outlined.BookmarkBorder else Icons.Default.MusicOff,
                                    contentDescription = null,
                                    tint = palette.secondaryText,
                                    modifier = Modifier.size(54.dp)
                                )
                                Spacer(modifier = Modifier.height(12.dp))
                                Text(
                                    text = if (selectedChip == "Saved") "No saved audio yet" else "No tracks found",
                                    color = palette.primaryText,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold
                                )
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(
                                    text = if (selectedChip == "Saved") {
                                        "Tap the bookmark icon on any song to save it here."
                                    } else {
                                        "Try another search or switch chips."
                                    },
                                    color = palette.secondaryText,
                                    fontSize = 13.sp
                                )
                            }
                        } else {
                            LazyColumn(
                                state = musicListState,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .weight(1f),
                                contentPadding = PaddingValues(bottom = bottomMiniPlayerClearance)
                            ) {
                                if (selectedChip == "Original audio") {
                                    item(key = "import_device_audio") {
                                        Row(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .height(62.dp)
                                                .bounceClick(pressedScale = 0.92f)
                                                .clickable(
                                                    interactionSource = remember { MutableInteractionSource() },
                                                    indication = null
                                                ) {
                                                    SoundManager.playClickSound()
                                                    audioFilePickerLauncher.launch("audio/*")
                                                }
                                                .padding(horizontal = 16.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Box(
                                                modifier = Modifier
                                                    .size(46.dp)
                                                    .clip(RoundedCornerShape(6.dp))
                                                    .background(palette.fieldSurface),
                                                contentAlignment = Alignment.Center
                                            ) {
                                                Icon(
                                                    imageVector = Icons.Default.LibraryMusic,
                                                    contentDescription = "Import audio",
                                                    tint = EqualizerBarColor,
                                                    modifier = Modifier.size(22.dp)
                                                )
                                            }
                                            Spacer(modifier = Modifier.width(16.dp))
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = "Import audio from device",
                                                    color = palette.primaryText,
                                                    fontSize = 16.sp,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                Text(
                                                    text = "MP3, AAC, WAV from storage",
                                                    color = palette.secondaryText,
                                                    fontSize = 14.sp,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                }

                                itemsIndexed(
                                    items = displayedTracks,
                                    key = { idx, t -> "${idx}_${AudioColorUtils.trackStableKey(t)}_${t.id ?: 0L}" }
                                ) { idx, track ->
                                    val key = AudioColorUtils.trackStableKey(track)
                                    val rowKey = "${idx}_${key}_${track.id ?: 0L}"
                                    val isCurrentTrack = activeRowKey == rowKey && activeTrack != null
                                    val isSaved = savedKeys.contains(key)
                                    val isTrending = selectedChip == "Trending" ||
                                        track.category.orEmpty().contains("Trending", ignoreCase = true) ||
                                        (selectedChip == "For you" && idx % 3 == 1)

                                    AudioRow(
                                        track = track,
                                        isActiveTrack = isCurrentTrack,
                                        isPlaying = isCurrentTrack && isPreviewPlaying,
                                        isTrending = isTrending,
                                        isSaved = isSaved,
                                        palette = palette,
                                        onClick = {
                                            SoundManager.playClickSound()
                                            startOrTogglePreview(track, rowKey)
                                        },
                                        onBookmarkClick = {
                                            SoundManager.playClickSound()
                                            val savedNow = SavedAudioRepository.toggleSave(context, track)
                                            Toast.makeText(
                                                context,
                                                if (savedNow) "Audio saved" else "Removed from Saved",
                                                Toast.LENGTH_SHORT
                                            ).show()
                                        }
                                    )
                                }
                                if (isLoadingMoreTracks) {
                                    item(key = "music_loading_more_footer") {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .padding(vertical = 16.dp),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            CircularProgressIndicator(
                                                color = EqualizerBarColor,
                                                strokeWidth = 2.dp,
                                                modifier = Modifier.size(22.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }

                    // AudioMiniPlayer docked 9dp from sides and cleanly above gesture bar
                    AudioMiniPlayer(
                        track = activeTrack,
                        isPlaying = isPreviewPlaying,
                        onTogglePlayPause = {
                            activeTrack?.let { startOrTogglePreview(it, activeRowKey) }
                        },
                        onUseAudio = {
                            activeTrack?.let { chosen ->
                                SoundManager.playClickSound()
                                stopAudioPreview(clearActiveBar = true)
                                onTrackSelected(chosen)
                                onDismiss()
                            }
                        },
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 9.dp, end = 9.dp, top = 9.dp, bottom = safeBottomInset + 9.dp)
                    )
                }
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AudioRow(
    track: ITunesTrack,
    isActiveTrack: Boolean,
    isPlaying: Boolean,
    isTrending: Boolean,
    isSaved: Boolean,
    palette: SocialSheetPalette = rememberSocialSheetPalette(),
    onClick: () -> Unit,
    onBookmarkClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val scope = rememberCoroutineScope()
    val bookmarkScale = remember { Animatable(1f) }
    val reducedMotion = rememberReducedMotionEnabled()
    val durationLabel = remember(track.durationSeconds) {
        AudioColorUtils.formatDuration(track.durationSeconds)
    }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(62.dp)
            .background(if (isActiveTrack) palette.fieldSurface else Color.Transparent)
            .bounceClick(pressedScale = 0.92f)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) { onClick() }
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // 46dp cover (6dp corners)
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(6.dp))
                .background(
                    Brush.linearGradient(listOf(Color(0xFF333642), Color(0xFF1F2128)))
                ),
            contentAlignment = Alignment.Center
        ) {
            val coverUrl = track.artworkUrl?.takeIf { it.isNotBlank() }
            if (coverUrl != null) {
                SubcomposeAsyncImage(
                    model = ImageRequest.Builder(LocalContext.current)
                        .data(coverUrl)
                        .size(140, 140)
                        .crossfade(200)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .build(),
                    contentDescription = track.name ?: "Audio cover",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                    loading = {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
                    },
                    error = {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.5f), modifier = Modifier.size(20.dp))
                    }
                )
            } else {
                Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White.copy(alpha = 0.7f), modifier = Modifier.size(22.dp))
            }
        }

        Spacer(modifier = Modifier.width(16.dp))

        // Title + Metadata
        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isActiveTrack) {
                    AudioThreeBarEqualizer(
                        isPlaying = isPlaying,
                        color = EqualizerBarColor,
                        modifier = Modifier.padding(end = 6.dp)
                    )
                }
                val titleModifier = if (isActiveTrack && isPlaying && !reducedMotion) {
                    Modifier.basicMarquee(
                        iterations = Int.MAX_VALUE,
                        initialDelayMillis = 1500
                    )
                } else Modifier
                Text(
                    text = track.name?.ifBlank { "Untitled Audio" } ?: "Untitled Audio",
                    color = if (isActiveTrack) {
                        if (palette.isDark) EqualizerBarColor else Color(0xFF4F7CF6)
                    } else {
                        palette.primaryText
                    },
                    fontSize = 16.sp,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = titleModifier
                )
            }

            Spacer(modifier = Modifier.height(2.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                if (isTrending) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.TrendingUp,
                        contentDescription = "Trending",
                        tint = TrendingArrowPink,
                        modifier = Modifier
                            .size(16.dp)
                            .padding(end = 4.dp)
                    )
                }
                val metaModifier = if (isActiveTrack && isPlaying && !reducedMotion) {
                    Modifier.basicMarquee(
                        iterations = Int.MAX_VALUE,
                        initialDelayMillis = 1500
                    )
                } else Modifier
                val artistLabel = track.artistName?.ifBlank { "Social India" } ?: "Social India"
                Text(
                    text = "$artistLabel • $durationLabel",
                    color = palette.secondaryText,
                    fontSize = 14.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = metaModifier
                )
            }
        }

        Spacer(modifier = Modifier.width(12.dp))

        // 24dp Bookmark outline/filled icon (fills + pops 1 -> 1.3 -> 1)
        Box(
            modifier = Modifier
                .size(32.dp)
                .graphicsLayer {
                    scaleX = bookmarkScale.value
                    scaleY = bookmarkScale.value
                }
                .bounceClick(pressedScale = 0.92f)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = null
                ) {
                    onBookmarkClick()
                    if (!reducedMotion) {
                        scope.launch {
                            bookmarkScale.animateTo(1.3f, tween(90))
                            bookmarkScale.animateTo(1.0f, spring(dampingRatio = 0.5f, stiffness = 500f))
                        }
                    }
                },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (isSaved) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder,
                contentDescription = if (isSaved) "Remove bookmark" else "Save audio",
                tint = if (isSaved) palette.primaryText else palette.secondaryText,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun AudioMiniPlayer(
    track: ITunesTrack?,
    isPlaying: Boolean,
    onTogglePlayPause: () -> Unit,
    onUseAudio: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val reducedMotion = rememberReducedMotionEnabled()

    var rawDominantTint by remember { mutableStateOf(Color(0xFF282058)) }
    val artworkUrl = track?.artworkUrl?.takeIf { it.isNotBlank() }

    LaunchedEffect(artworkUrl) {
        if (artworkUrl == null) {
            rawDominantTint = Color(0xFF282058)
            return@LaunchedEffect
        }
        val computed = withContext(Dispatchers.IO) {
            runCatching {
                val loader = ImageLoader(context)
                val req = ImageRequest.Builder(context)
                    .data(artworkUrl)
                    .size(32, 32)
                    .allowHardware(false)
                    .build()
                val res = loader.execute(req)
                val bmp: Bitmap? = (res as? SuccessResult)?.drawable?.let { d ->
                    (d as? BitmapDrawable)?.bitmap
                }
                if (bmp != null) {
                    val sampleArgb = extractDominantColorFromBitmap(bmp)
                    Color(AudioColorUtils.darkenRgbToLightness(sampleArgb, targetLightness = 0.30f))
                } else {
                    Color(0xFF282058)
                }
            }.getOrDefault(Color(0xFF282058))
        }
        rawDominantTint = computed
    }

    val animatedFill by animateColorAsState(
        targetValue = rawDominantTint,
        animationSpec = tween(durationMillis = if (reducedMotion) 0 else 300),
        label = "mini_player_fill"
    )

    AnimatedVisibility(
        visible = track != null,
        enter = slideInVertically(
            animationSpec = tween(durationMillis = if (reducedMotion) 0 else 250),
            initialOffsetY = { it }
        ) + fadeIn(tween(200)),
        exit = slideOutVertically(
            animationSpec = tween(durationMillis = if (reducedMotion) 0 else 200),
            targetOffsetY = { it }
        ) + fadeOut(tween(150)),
        modifier = modifier
    ) {
        val t = track ?: return@AnimatedVisibility
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = animatedFill,
            shadowElevation = 10.dp,
            modifier = Modifier
                .fillMaxWidth()
                .height(57.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                // 34dp cover (4dp corners)
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Color.White.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    if (!t.artworkUrl.isNullOrBlank()) {
                        SubcomposeAsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(t.artworkUrl)
                                .size(96, 96)
                                .crossfade(200)
                                .build(),
                            contentDescription = "Playing artwork",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(Icons.Default.MusicNote, contentDescription = null, tint = Color.White, modifier = Modifier.size(18.dp))
                    }
                }

                Spacer(modifier = Modifier.width(12.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.Center
                ) {
                    Text(
                        text = t.name?.ifBlank { "Audio" } ?: "Audio",
                        color = Color.White,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = if (!reducedMotion) {
                            Modifier.basicMarquee(iterations = Int.MAX_VALUE, initialDelayMillis = 1500)
                        } else Modifier
                    )
                    Text(
                        text = t.artistName?.ifBlank { "Social India" } ?: "Social India",
                        color = Color.White.copy(alpha = 0.78f),
                        fontSize = 13.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Spacer(modifier = Modifier.width(8.dp))

                // 24dp scissors trim icon (R8)
                Icon(
                    imageVector = Icons.Default.ContentCut,
                    contentDescription = "Trim audio",
                    tint = Color.White.copy(alpha = 0.9f),
                    modifier = Modifier
                        .size(22.dp)
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onUseAudio() }
                )

                Spacer(modifier = Modifier.width(12.dp))

                // 28dp pause/play icon
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause preview" else "Play preview",
                    tint = Color.White,
                    modifier = Modifier
                        .size(28.dp)
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onTogglePlayPause() }
                )

                Spacer(modifier = Modifier.width(12.dp))

                // 30dp white circle with dark right-arrow ("use this audio")
                Box(
                    modifier = Modifier
                        .size(30.dp)
                        .clip(CircleShape)
                        .background(Color.White)
                        .bounceClick(pressedScale = 0.92f)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null
                        ) { onUseAudio() }
                        .testTag("use_audio_mini_btn"),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                        contentDescription = "Use this audio",
                        tint = Color(0xFF111111),
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun AudioThreeBarEqualizer(
    isPlaying: Boolean,
    color: Color,
    modifier: Modifier = Modifier
) {
    val heights: Triple<Float, Float, Float> = if (isPlaying) {
        val inf = rememberInfiniteTransition(label = "audio_row_eq")
        val h1 by inf.animateFloat(
            initialValue = 0.30f,
            targetValue = 1.0f,
            animationSpec = infiniteRepeatable(tween(340, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "b1"
        )
        val h2 by inf.animateFloat(
            initialValue = 0.95f,
            targetValue = 0.25f,
            animationSpec = infiniteRepeatable(tween(420, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "b2"
        )
        val h3 by inf.animateFloat(
            initialValue = 0.40f,
            targetValue = 0.90f,
            animationSpec = infiniteRepeatable(tween(290, easing = FastOutSlowInEasing), RepeatMode.Reverse),
            label = "b3"
        )
        Triple(h1, h2, h3)
    } else {
        Triple(0.55f, 0.85f, 0.45f)
    }

    Row(
        modifier = modifier.height(14.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.Bottom
    ) {
        listOf(heights.first, heights.second, heights.third).forEach { frac ->
            Box(
                modifier = Modifier
                    .width(2.5.dp)
                    .height((14f * frac).coerceIn(3f, 14f).dp)
                    .clip(RoundedCornerShape(1.5.dp))
                    .background(color)
            )
        }
    }
}

private fun extractDominantColorFromBitmap(bmp: Bitmap): Int {
    val w = bmp.width
    val h = bmp.height
    if (w <= 0 || h <= 0) return 0xFF282058.toInt()
    var rSum = 0L
    var gSum = 0L
    var bSum = 0L
    var count = 0
    val stepX = (w / 8).coerceAtLeast(1)
    val stepY = (h / 8).coerceAtLeast(1)
    var y = 0
    while (y < h) {
        var x = 0
        while (x < w) {
            val px = bmp.getPixel(x, y)
            val a = (px ushr 24) and 0xFF
            if (a > 128) {
                rSum += (px shr 16) and 0xFF
                gSum += (px shr 8) and 0xFF
                bSum += px and 0xFF
                count++
            }
            x += stepX
        }
        y += stepY
    }
    if (count == 0) return 0xFF282058.toInt()
    val r = (rSum / count).toInt().coerceIn(0, 255)
    val g = (gSum / count).toInt().coerceIn(0, 255)
    val b = (bSum / count).toInt().coerceIn(0, 255)
    return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
}
