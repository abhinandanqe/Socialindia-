package com.example.ui

import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
                modifier = Modifier.padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(imageVector = Icons.Default.MusicNote, contentDescription = null)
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
                        text = if (route == null) "Track unavailable" else "View audio",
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
