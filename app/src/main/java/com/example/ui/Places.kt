package com.example.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.model.Video
import java.util.Locale

private val spaces = Regex("\\s+")

internal fun cleanPlace(name: String): String =
    spaces.replace(name.trim(), " ").take(80)

internal fun publicSearchPost(data: Map<String, Any>): Boolean {
    val status = data["status"]?.toString() ?: "PUBLISHED"
    if (!status.equals("PUBLISHED", ignoreCase = true)) return false

    val disallowedFlags = listOf(
        "isDeleted",
        "isRemovedByAdmin",
        "isArchived",
        "isAuthorBanned",
        "closeFriendsOnly",
        "isPrivate",
        "isSubscribersOnly",
        "isExclusive",
        "isPaidPost",
        "isPremium",
        "isExclusiveContent",
        "isTrialReel",
        "hasVaultMedia"
    )
    if (disallowedFlags.any { data[it] != null && data[it] != false }) {
        return false
    }

    val publicFields = listOf("accessType", "visibility")
    return publicFields.all { key ->
        val value = data[key]?.toString() ?: "PUBLIC"
        value.equals("PUBLIC", ignoreCase = true)
    }
}

internal fun placeGroups(posts: List<Video>, query: String): List<List<Video>> {
    val q = cleanPlace(query)
    return posts.asSequence()
        .filter { video ->
            video.id.isNotBlank() &&
                video.userId.isNotBlank() &&
                !video.user.isPrivate &&
                video.visibility.equals("PUBLIC", ignoreCase = true) &&
                video.accessType.equals("PUBLIC", ignoreCase = true) &&
                !video.isTrialReel &&
                !video.closeFriendsOnly &&
                !video.isPaidPost &&
                !video.isExclusiveContent &&
                !video.isPremium &&
                !video.hasVaultMedia &&
                video.locationName.isNotBlank() &&
                cleanPlace(video.locationName).contains(q, ignoreCase = true)
        }
        .distinctBy { it.id }
        .groupBy { cleanPlace(it.locationName).lowercase(Locale.ROOT) }
        .values
        .map { group -> group.sortedByDescending { it.timestamp } }
        .sortedWith(
            compareByDescending<List<Video>> { it.size }
                .thenByDescending { it.first().timestamp }
        )
}

@Composable
internal fun TrendingPlaces(
    groups: List<List<Video>>,
    choose: (String) -> Unit
) {
    if (groups.isEmpty()) return
    Text(
        text = "Trending places",
        fontWeight = FontWeight.Bold,
        style = MaterialTheme.typography.titleMedium
    )
    Text(
        text = "By number of recent public posts",
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        style = MaterialTheme.typography.bodySmall
    )
    LazyRow(
        contentPadding = PaddingValues(vertical = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        items(groups.take(10)) { group ->
            val place = cleanPlace(group.first().locationName)
            AssistChip(
                onClick = { choose(place) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.LocationOn,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                },
                label = {
                    Text(
                        text = "$place · ${group.size}",
                        modifier = Modifier.widthIn(max = 210.dp),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            )
        }
    }
}

@Composable
internal fun PlaceResults(
    groups: List<List<Video>>,
    onOpen: (String) -> Unit
) {
    if (groups.isEmpty()) {
        Text(
            text = "No matching location tags in recent public posts",
            modifier = Modifier.padding(24.dp)
        )
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 6.dp, end = 6.dp, bottom = 116.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        for (group in groups) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                Text(
                    text = "${cleanPlace(group.first().locationName)} · ${group.size}",
                    modifier = Modifier.padding(12.dp),
                    fontWeight = FontWeight.Bold
                )
            }
            items(group, key = { it.id }) { video ->
                SearchVideoCard(
                    video = video,
                    onVideoClick = onOpen,
                    modifier = Modifier.aspectRatio(0.74f)
                )
            }
        }
    }
}
