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

internal fun liveViewerRoute(id: String?): String? =
    id?.takeIf { it.matches(Regex("[a-zA-Z0-9_-]{1,128}")) }?.let { "live_viewer/$it" }

internal fun liveAlertFields(host: String, username: String, avatar: String, recipient: String,
    room: String, title: String): Map<String, Any>? {
    if (host.isBlank() || recipient.isBlank() || recipient == host) return null
    val link = liveViewerRoute(room) ?: return null
    return mapOf(
        "recipientUid" to recipient, "actorUid" to host, "senderId" to host,
        "actorUsername" to username, "senderProfilePic" to avatar,
        "type" to "live_started", "targetType" to "live", "targetId" to room,
        "deepLink" to link, "isRead" to false, "message" to "is live now · $title"
    )
}
