package com.example.ui

import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.Player
import kotlinx.coroutines.delay

@Composable
internal fun TutorControls(
    player: Player,
    music: Player?,
    expanded: Boolean,
    slow: Boolean,
    onToggle: () -> Unit,
    onSlow: () -> Unit,
    modifier: Modifier = Modifier
) {
    var start by remember(player, expanded) { mutableLongStateOf(-1L) }
    var end by remember(player, expanded) { mutableLongStateOf(-1L) }
    val context = LocalContext.current

    fun seekBoth(time: Long) {
        val target = time.coerceAtLeast(0L)
        player.seekTo(target)
        if (music != null) {
            music.seekTo(musicPosition(target, music.duration))
        }
    }

    LaunchedEffect(player, music, start, end) {
        if (end <= start || start < 0L) return@LaunchedEffect
        while (true) {
            if (player.isPlaying && player.currentPosition >= end) {
                seekBoth(start)
            }
            delay(50L)
        }
    }

    @Composable
    fun Control(
        label: String,
        active: Boolean = false,
        onClick: () -> Unit
    ) {
        Box(
            modifier = Modifier
                .clickable(onClick = onClick)
                .heightIn(min = 48.dp)
                .padding(horizontal = 11.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                color = if (active) Color(0xFF63D2FF) else Color.White,
                fontSize = 13.sp
            )
        }
    }

    Row(
        modifier = modifier
            .clip(RoundedCornerShape(24.dp))
            .background(Color.Black.copy(alpha = 0.74f))
            .horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Control(
            label = if (expanded) "Close" else "Tutor",
            onClick = onToggle
        )
        if (expanded) {
            Control(
                label = "−5s",
                onClick = {
                    start = -1L
                    end = -1L
                    seekBoth(player.currentPosition - 5000L)
                }
            )
            Control(
                label = "0.5×",
                active = slow,
                onClick = onSlow
            )
            if (start < 0L) {
                Control(
                    label = "Set A",
                    onClick = { start = player.currentPosition }
                )
            } else if (end < 0L) {
                Control(
                    label = "Set B",
                    active = true,
                    onClick = {
                        val now = player.currentPosition
                        if (now < start + 500L) {
                            Toast.makeText(context, "Set B at least 0.5 seconds after A", Toast.LENGTH_SHORT).show()
                        } else {
                            end = now
                            seekBoth(start)
                        }
                    }
                )
                Control(
                    label = "Cancel",
                    onClick = { start = -1L }
                )
            } else {
                Control(
                    label = "Stop loop",
                    active = true,
                    onClick = {
                        start = -1L
                        end = -1L
                    }
                )
            }
        }
    }
}
