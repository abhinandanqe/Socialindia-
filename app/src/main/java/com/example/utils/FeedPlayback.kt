package com.example.utils

import com.example.model.Video
import kotlin.math.abs

internal data class FeedRow(
    val id: String,
    val top: Int,
    val size: Int
)

class FeedPositions {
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

internal fun feedPlaybackAllowed(visible: Boolean, resumed: Boolean, allowed: Boolean,
                                paused: Boolean, locked: Boolean, failed: Boolean) =
    visible && resumed && allowed && !paused && !locked && !failed

/** A ready decoder can advance its audio clock before the first image reaches the surface. */
internal class FeedStallTimer {
    private var since = -1L
    private var lastPosition = -1L
    private var lastState = -1
    private var waitingForFrame = false

    fun stalled(now: Long, position: Long, state: Int, expected: Boolean, rendered: Boolean): Boolean {
        val ready = state == androidx.media3.common.Player.STATE_READY
        if (!expected || state == androidx.media3.common.Player.STATE_ENDED) {
            since = -1L
            return false
        }
        val missingFrame = ready && !rendered
        if (since < 0 || state != lastState || missingFrame != waitingForFrame ||
            (!missingFrame && lastPosition != position)) since = now
        lastPosition = position
        lastState = state
        waitingForFrame = missingFrame
        val limit = if (missingFrame) 4000L else if (ready) 6000L else 8000L
        return now - since >= limit
    }
}

@androidx.compose.runtime.Composable
internal fun WatchFeedPlayback(
    player: androidx.media3.common.Player?, enabled: Boolean, attempt: Int,
    rendered: Boolean, onStall: () -> Unit
) {
    val frame = androidx.compose.runtime.rememberUpdatedState(rendered)
    val recover = androidx.compose.runtime.rememberUpdatedState(onStall)
    androidx.compose.runtime.LaunchedEffect(player, enabled, attempt) {
        if (player == null || !enabled) return@LaunchedEffect
        val timer = FeedStallTimer()
        while (true) {
            val expected = player.playWhenReady && player.playbackSuppressionReason ==
                androidx.media3.common.Player.PLAYBACK_SUPPRESSION_REASON_NONE
            if (timer.stalled(android.os.SystemClock.elapsedRealtime(), player.currentPosition,
                    player.playbackState, expected, frame.value)) {
                recover.value()
                return@LaunchedEffect
            }
            kotlinx.coroutines.delay(1000)
        }
    }
}
