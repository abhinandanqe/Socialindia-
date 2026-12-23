package com.example.utils

import com.example.model.Video
import kotlin.math.abs

internal data class FeedRow(
    val id: String,
    val top: Int,
    val size: Int
)

internal class FeedPositions {
    private val saved = LinkedHashMap<Pair<String, String>, Long>(32, 0.75f, true)

    fun store(id: String, url: String, position: Long, duration: Long) {
        if (id.isBlank() || url.isBlank() || position < 0L) return
        val key = id to url
        if (duration > 0L && duration - position <= 700L) {
            saved.remove(key)
        } else if (position > 0L || duration > 0L) {
            saved[key] = position
        }
        if (saved.size > 32) {
            saved.remove(saved.keys.first())
        }
    }

    fun read(id: String, url: String): Long =
        saved[id to url] ?: 0L
}

internal fun activeFeedRow(
    rows: List<FeedRow>,
    start: Int,
    end: Int,
    previous: String?
): String? {
    if (start >= end) return null
    val center = (end + start) / 2
    val viewport = end - start
    return rows.asSequence()
        .filter { row ->
            if (row.size <= 0) return@filter false
            val visible = minOf(end, row.top + row.size) - maxOf(start, row.top)
            val threshold = minOf(row.size, viewport) * if (row.id == previous) 0.35f else 0.48f
            visible >= threshold
        }
        .minByOrNull { row ->
            val bonus = if (row.id == previous) viewport / 12 else 0
            abs((row.top + row.size / 2) - center) - bonus
        }
        ?.id
}

internal fun feedNeighbors(
    items: List<Video>,
    index: Int,
    backwards: Boolean
): List<Video> {
    val step = if (backwards) -1 else 1
    val active = items.getOrNull(index)
    return (1..8)
        .mapNotNull { offset -> items.getOrNull(index + offset * step) }
        .filter { video ->
            !video.isExclusiveContent &&
                !video.isPaidPost &&
                !video.hasVaultMedia &&
                !video.isPremium &&
                video.id != active?.id &&
                (video.isMediaAnImage || video.videoUrl != active?.videoUrl)
        }
}

internal fun shouldInvalidateVideo(errorCode: Int): Boolean =
    errorCode == 3001 || errorCode == 2008

internal fun needsSoftwareVideo(errorCode: Int): Boolean =
    errorCode == 4003 || errorCode == 4001 || errorCode == 4005
