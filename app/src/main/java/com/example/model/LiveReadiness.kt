package com.example.model

internal const val LIVE_FRESHNESS_MS = 180_000L

internal fun currentLive(status: String?, heartbeat: Long, now: Long): Boolean =
    status == "LIVE" && heartbeat > 0L && heartbeat in (now - LIVE_FRESHNESS_MS)..(now + LIVE_FRESHNESS_MS)

/** Only an engine event for the selected host's camera may open a public session. */
internal class LiveReadiness(private val camera: String, private val host: Boolean) {
    private var started = false
    private var closed = false
    private var streaming = false

    fun media(stream: String, publisher: Boolean, ready: Boolean): Boolean {
        if (closed || stream != camera || publisher != host) return false
        streaming = ready
        return true
    }

    fun takeStart(practice: Boolean, liveEnabled: Boolean, roomStarted: Boolean): Boolean {
        if (closed || started || !streaming || practice || !liveEnabled || !roomStarted) return false
        started = true
        return true
    }

    fun close() { closed = true }
}
