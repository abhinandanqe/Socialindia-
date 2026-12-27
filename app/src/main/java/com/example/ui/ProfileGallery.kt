package com.example.ui

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.model.FirebasePost

internal enum class GalleryMedia(val label: String) {
    ALL("All posts"), PHOTOS("Photos"), ALBUMS("Albums"), VIDEOS("Videos")
}

internal enum class GallerySort(val label: String) {
    DEFAULT("Default"), LATEST("Newest"), LIKES("Most liked"), VIEWS("Most viewed")
}

internal fun nextGridSize(current: Int) = when (current) {
    3 -> 2
    2 -> 4
    else -> 3
}

internal fun galleryPosts(
    visiblePosts: List<FirebasePost>,
    videoIds: Set<String>,
    filter: GalleryMedia,
    sort: GallerySort
): List<FirebasePost> {
    val selection = when (filter) {
        GalleryMedia.ALL -> visiblePosts
        GalleryMedia.PHOTOS -> visiblePosts.filter { it.id !in videoIds && it.postUrls.size <= 1 }
        GalleryMedia.ALBUMS -> visiblePosts.filter { it.postUrls.size > 1 }
        GalleryMedia.VIDEOS -> visiblePosts.filter { it.id in videoIds }
    }
    return when (sort) {
        GallerySort.DEFAULT -> selection
        GallerySort.LATEST -> selection.sortedByDescending { it.timestamp?.time ?: it.createdAtMillis }
        GallerySort.LIKES -> selection.sortedByDescending { if (it.hideLikes) -1 else it.likesCount }
        GallerySort.VIEWS -> selection.sortedByDescending { it.viewsCount }
    }
}

@Composable
internal fun ProfileGalleryTools(
    media: GalleryMedia?,
    sort: GallerySort,
    columns: Int,
    onMedia: (GalleryMedia) -> Unit,
    onSort: (GallerySort) -> Unit,
    onGrid: () -> Unit
) {
    val ink = MaterialTheme.colorScheme.onBackground
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(Modifier.weight(1f).horizontalScroll(rememberScrollState())) {
            if (media != null) {
                GalleryChoice("Media type", media, GalleryMedia.values().toList(), { it.label }, onMedia)
            }
            GalleryChoice("Sort loaded posts", sort, GallerySort.values().toList(), { it.label }, onSort)
        }
        TextButton(onClick = onGrid, modifier = Modifier.testTag("profile_grid_size")) {
            Icon(SocialGlyphs.grid, "Change column count", tint = ink, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(5.dp))
            Text(columns.toString(), color = ink, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun <T> GalleryChoice(
    title: String,
    current: T,
    choices: List<T>,
    label: (T) -> String,
    choose: (T) -> Unit
) {
    var open by remember { mutableStateOf(false) }
    Box {
        TextButton(onClick = { open = true }) {
            val ink = MaterialTheme.colorScheme.onBackground
            Text(label(current), color = ink, maxLines = 1)
            Icon(Icons.Default.KeyboardArrowDown, title, tint = ink, modifier = Modifier.size(19.dp))
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Text(title, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            choices.forEach { choice ->
                DropdownMenuItem(
                    text = { Text(label(choice)) },
                    leadingIcon = { RadioButton(selected = choice == current, onClick = null) },
                    onClick = { open = false; choose(choice) }
                )
            }
        }
    }
}
