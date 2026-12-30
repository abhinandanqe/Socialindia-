package com.example.ui

import android.net.Uri
import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.MessageEntity

internal fun trackMessage(caption: String, note: String): String {
    val line1 = caption.lineSequence().joinToString(" ").take(200).trim().ifBlank { "Shared music" }
    val line2 = note.trim()
    return listOf(line1, line2).filter { it.isNotBlank() }.joinToString("\n")
}

internal fun trackRoute(message: MessageEntity): String? {
    val id = message.sharedVideoId?.trim()?.takeIf { candidate ->
        candidate.length in 1..180 &&
            candidate != "." &&
            candidate != ".." &&
            candidate.none { it == '/' || Character.isISOControl(it) }
    } ?: return null

    if (message.mediaType != "shared_audio" || message.isDeleted) return null

    val caption = message.message.substringBefore('\n').take(200)
    val rawTitle = caption.substringBeforeLast(" - ")
    val title = if (rawTitle.startsWith("Shared audio:")) null else rawTitle
    val artist = caption.substringAfterLast(" - ", "")
    val cover = message.thumbnailUrl?.takeIf { storyLink(it) != null }

    return "audio_details/" + listOf(id, title, artist, cover).joinToString("/") { part ->
        Uri.encode(part?.takeIf { it.isNotBlank() } ?: "unknown")
    }
}

@Composable
internal fun SharedTrackCard(
    message: MessageEntity,
    navigate: (String) -> Unit
) {
    val route = trackRoute(message)
    val note = message.message.substringAfter('\n', "")
    val title = message.message.substringBefore('\n').take(200)

    val infiniteTransition = androidx.compose.animation.core.rememberInfiniteTransition(label = "vinyl_spin")
    val vinylAngle by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = androidx.compose.animation.core.infiniteRepeatable(
            animation = androidx.compose.animation.core.tween(6000, easing = androidx.compose.animation.core.LinearEasing)
        ),
        label = "vinyl_angle"
    )

    Column(
        modifier = Modifier.widthIn(max = 270.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        Surface(
            onClick = { if (route != null) navigate(route) },
            enabled = route != null,
            shape = RoundedCornerShape(18.dp),
            color = MaterialTheme.colorScheme.secondaryContainer
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                androidx.compose.foundation.layout.Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(44.dp)
                        .graphicsLayer { rotationZ = if (route != null) vinylAngle else 0f }
                        .clip(androidx.compose.foundation.shape.CircleShape)
                        .background(
                            androidx.compose.ui.graphics.Brush.radialGradient(
                                listOf(
                                    androidx.compose.ui.graphics.Color(0xFF1F2937),
                                    androidx.compose.ui.graphics.Color(0xFF0B0F19)
                                )
                            )
                        )
                        .border(
                            1.dp,
                            androidx.compose.ui.graphics.Color.White.copy(alpha = 0.2f),
                            androidx.compose.foundation.shape.CircleShape
                        )
                ) {
                    androidx.compose.foundation.layout.Box(
                        modifier = Modifier
                            .size(16.dp)
                            .clip(androidx.compose.foundation.shape.CircleShape)
                            .background(androidx.compose.ui.graphics.Color(0xFFEE1D52)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Default.MusicNote,
                            contentDescription = null,
                            tint = androidx.compose.ui.graphics.Color.White,
                            modifier = Modifier.size(10.dp)
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    val displayTitle = when {
                        title.startsWith("Shared audio:") -> "Shared music"
                        title.isBlank() -> "Music"
                        else -> title
                    }
                    Text(
                        text = displayTitle,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (route == null) "Track unavailable" else "Tap to listen & use audio",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
                if (route != null) {
                    Icon(imageVector = Icons.Default.ChevronRight, contentDescription = null)
                }
            }
        }
        if (note.isNotBlank()) {
            Text(
                text = note,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        }
    }
}
