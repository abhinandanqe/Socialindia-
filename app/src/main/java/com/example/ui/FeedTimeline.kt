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
import kotlinx.coroutines.delay

internal fun timelinePosition(fraction: Float, duration: Long): Long? {
    if (!fraction.isFinite() || duration <= 0L) return null
    val target = (fraction.coerceIn(0f, 1f).toDouble() * duration.toDouble()).toLong()
    return target.coerceIn(0L, duration - 1L)
}

@Composable
internal fun FeedTimeline(
    player: Player,
    music: Player?,
    modifier: Modifier = Modifier
) {
    var fraction by remember(player) { mutableFloatStateOf(0f) }
    var seekable by remember(player) { mutableStateOf(false) }
    var buffered by remember(player) { mutableFloatStateOf(0f) }

    LaunchedEffect(player) {
        while (true) {
            val duration = player.duration
            seekable = player.isCurrentMediaItemSeekable && duration > 0L
            if (duration > 0L) {
                fraction = (player.currentPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
                buffered = (player.bufferedPosition.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            }
            delay(if (player.isPlaying) 180L else 480L)
        }
    }

    val item = player.currentMediaItem
    SeekLine(
        fraction = fraction,
        buffered = buffered,
        enabled = seekable,
        modifier = modifier,
        seek = remember(item, player, music, fraction) {
            { value: Float ->
                if (item != null && player.currentMediaItem == item && player.isCurrentMediaItemSeekable) {
                    val target = timelinePosition(value, player.duration)
                    if (target != null) {
                        player.seekTo(target)
                        if (music != null && music.isCurrentMediaItemSeekable) {
                            music.seekTo(musicPosition(target, music.duration))
                        }
                        fraction = value
                    }
                }
            }
        }
    )
}

@Composable
internal fun SeekLine(
    fraction: Float,
    buffered: Float,
    enabled: Boolean,
    modifier: Modifier = Modifier,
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

    Canvas(
        modifier = modifier
            .fillMaxWidth()
            .height(24.dp)
            .then(touch)
    ) {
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
