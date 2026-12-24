package com.example.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.example.model.StoryUiModel

internal class StoryWatchHistory {
    var watched by mutableStateOf<Set<Pair<String, String>>>(emptySet())
        private set

    fun record(viewer: String, id: String) {
        if (viewer.isBlank() || id.isBlank()) return
        val key = viewer to id
        if (watched.contains(key)) return
        watched = (if (watched.size >= 512) watched.drop(128).toSet() else watched) + key
    }

    fun seen(viewer: String, story: StoryUiModel): Boolean {
        if (viewer.isBlank()) return false
        return story.viewers.contains(viewer) || watched.contains(viewer to story.id)
    }

    fun startIndex(viewer: String, owner: String?, stories: List<StoryUiModel>): Int {
        if (viewer.isBlank()) return stories.indexOfFirst { it.userId == owner }.coerceAtLeast(0)
        val unseenIndex = stories.indexOfFirst { it.userId == owner && !seen(viewer, it) }
        if (unseenIndex >= 0) return unseenIndex
        return stories.indexOfFirst { it.userId == owner }.coerceAtLeast(0)
    }
}

internal val globalStoryWatchHistory = StoryWatchHistory()
