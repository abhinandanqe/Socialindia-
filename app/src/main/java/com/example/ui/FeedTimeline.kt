package com.example.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay

internal fun timelinePosition(fraction: Float, duration: Long): Long? {
    if (!fraction.isFinite() || duration <= 0L) return null
    val target = (fraction.coerceIn(0f, 1f).toDouble() * duration.toDouble()).toLong()
    return target.coerceIn(0L, duration - 1L)
}

internal fun videoClock(milliseconds: Long): String {
    val seconds = milliseconds.coerceAtLeast(0) / 1000
    val mins = seconds / 60
    val tail = (seconds % 60).toString().padStart(2, '0')
    return if (mins < 60) "$mins:$tail" else "${mins / 60}:${(mins % 60).toString().padStart(2, '0')}:$tail"
}

internal fun skipPosition(position: Long, duration: Long, forward: Boolean): Long? {
    if (duration <= 0) return null
    val from = position.coerceIn(0L, duration - 1)
    return if (forward) from + minOf(10_000L, duration - 1 - from)
        else (from - 10_000L).coerceAtLeast(0L)
}

@Composable
internal fun FeedTimeline(
    player: Player,
    music: Player?,
    paused: Boolean,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val lowRam = remember(context) { com.example.utils.DevicePerformanceManager.isConstrained(context) }
    var fraction by remember(player) { mutableFloatStateOf(0f) }
    var seekable by remember(player) { mutableStateOf(false) }
    var buffered by remember(player) { mutableFloatStateOf(0f) }
    var length by remember(player) { mutableLongStateOf(0L) }
    var item by remember(player) { mutableStateOf(player.currentMediaItem) }

    // Sleep on player events while paused, and detach the listener completely in the background.
    LaunchedEffect(player, lifecycle, lowRam) {
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            val changes = Channel<Unit>(Channel.CONFLATED)
            val listener = object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) {
                    changes.trySend(Unit)
                }
            }
            player.addListener(listener)
            try {
                while (true) {
                    item = player.currentMediaItem
                    length = player.duration.coerceAtLeast(0L)
                    seekable = player.isCurrentMediaItemSeekable && length > 0L
                    fraction = if (length > 0) (player.currentPosition.toFloat() / length).coerceIn(0f, 1f) else 0f
                    buffered = if (length > 0) (player.bufferedPosition.toFloat() / length).coerceIn(0f, 1f) else 0f
                    if (player.isPlaying) delay(if (lowRam) 300L else 180L) else changes.receive()
                }
            } finally {
                player.removeListener(listener)
                changes.close()
            }
        }
    }

    val seekTo = remember(item, player, music) {
        val expectedItem = item
        { target: Long ->
            if (expectedItem != null && player.currentMediaItem == expectedItem &&
                player.isCurrentMediaItemSeekable && target >= 0L && target < player.duration) {
                player.seekTo(target)
                if (music != null && music.isCurrentMediaItemSeekable) {
                    music.seekTo(musicPosition(target, music.duration))
                }
                fraction = (target.toFloat() / player.duration).coerceIn(0f, 1f)
            }
        }
    }
    SeekLine(
        fraction = fraction,
        buffered = buffered,
        enabled = seekable,
        modifier = modifier,
        duration = length,
        paused = paused,
        skip = { forward -> skipPosition(player.currentPosition, player.duration, forward)?.let(seekTo) },
        seek = remember(seekTo, length) {
            { value: Float -> timelinePosition(value, length)?.let(seekTo); Unit }
        }
    )
}

@Composable
internal fun SeekLine(
    fraction: Float,
    buffered: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    duration: Long,
    paused: Boolean,
    skip: (Boolean) -> Unit,
    seek: (Float) -> Unit
) {
    var dragging by remember { mutableStateOf<Float?>(null) }
    val commit by rememberUpdatedState(seek)

    val touch = if (enabled) {
        Modifier
            .semantics {
                contentDescription = "Video position"
                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                setProgress { value ->
                    commit(value.coerceIn(0f, 1f))
                    true
                }
            }
            .pointerInput(commit) {
                detectTapGestures { offset ->
                    val width = size.width.coerceAtLeast(1)
                    commit((offset.x / width).coerceIn(0f, 1f))
                }
            }
            .pointerInput(commit) {
                detectHorizontalDragGestures(
                    onDragStart = { offset ->
                        val width = size.width.coerceAtLeast(1)
                        dragging = (offset.x / width).coerceIn(0f, 1f)
                    },
                    onDragEnd = {
                        dragging?.let { commit(it) }
                        dragging = null
                    },
                    onDragCancel = {
                        dragging = null
                    },
                    onHorizontalDrag = { change, _ ->
                        change.consume()
                        val width = size.width.coerceAtLeast(1)
                        dragging = (change.position.x / width).coerceIn(0f, 1f)
                    }
                )
            }
    } else {
        Modifier
    }

    Column(modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        if (enabled && (paused || dragging != null)) {
            val millis = timelinePosition(dragging ?: fraction, duration) ?: 0L
            Row(
                Modifier.background(Color.Black.copy(alpha = 0.75f), CircleShape).padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (paused) IconButton(onClick = { skip(false) }) {
                    Icon(Icons.Default.Replay10, "Back 10 seconds", tint = Color.White)
                }
                Text(
                    "${videoClock(millis)} / ${videoClock(duration)}",
                    fontSize = 12.sp, color = Color.White, maxLines = 1,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                )
                if (paused) IconButton(onClick = { skip(true) }) {
                    Icon(Icons.Default.Forward10, "Forward 10 seconds", tint = Color.White)
                }
            }
        }
        Canvas(Modifier.fillMaxWidth().height(24.dp).then(touch)) {
            val barWidth = (if (dragging == null) 2.dp else 5.dp).toPx()
            val y = size.height - 4.dp.toPx()
            val pos = dragging ?: fraction

            fun bar(until: Float, color: Color) {
                drawLine(
                    color = color,
                    start = Offset(0f, y),
                    end = Offset(size.width * until.coerceIn(0f, 1f), y),
                    strokeWidth = barWidth,
                    cap = StrokeCap.Round
                )
            }

            bar(1f, Color.Black.copy(alpha = 0.24f))
            bar(buffered, Color.White.copy(alpha = 0.45f))
            bar(pos, Color.White)

            if (dragging != null) {
                drawCircle(
                    color = Color.White,
                    radius = 6.dp.toPx(),
                    center = Offset(size.width * pos.coerceIn(0f, 1f), y)
                )
            }
        }
    }
}
