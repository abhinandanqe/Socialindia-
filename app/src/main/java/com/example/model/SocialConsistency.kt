package com.example.model

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot

internal data class FollowChange(
    val followers: Long,
    val following: Long
)

internal data class VisiblePresence(
    val status: String = "offline",
    val lastSeen: Long = 0L
)

internal object Presence {
    private val flags = listOf("activityStatusEnabled", "showActivityStatus", "showOnlineStatus")

    fun enabled(data: Map<String, Any>): Boolean =
        flags.none { data[it] == false }

    fun read(data: Map<String, Any>): VisiblePresence {
        if (!enabled(data) || data["isDeactivated"] == true) {
            return VisiblePresence()
        }
        val seen = listOf("lastSeen", "last_seen").maxOf { key ->
            when (val value = data[key]) {
                is Number -> value.toLong()
                is Timestamp -> value.toDate().time
                else -> 0L
            }
        }
        val online = data["status"] == "online" ||
            (data["status"] == null && data["isOnline"] == true)
        return VisiblePresence(
            status = if (online) "online" else "offline",
            lastSeen = seen
        )
    }

    fun preferences(enabled: Boolean): Map<String, Any> {
        val flagMap = flags.associateWith { enabled }
        return flagMap + payload(active = enabled, visible = enabled, now = System.currentTimeMillis())
    }

    fun payload(active: Boolean, visible: Boolean, now: Long): Map<String, Any> {
        val online = active && visible
        val seen = if (visible) now else 0L
        return mapOf(
            "status" to if (online) "online" else "offline",
            "isOnline" to online,
            "lastSeen" to seen,
            "last_seen" to seen
        )
    }
}

internal fun followChange(
    exists: Boolean,
    requested: Boolean,
    followers: Long,
    following: Long
): FollowChange? {
    if (exists == requested) return null
    fun adjusted(count: Long): Long {
        val clean = count.coerceAtLeast(0L)
        return if (requested) {
            clean.coerceAtMost(Long.MAX_VALUE - 1L) + 1L
        } else {
            (clean - 1L).coerceAtLeast(0L)
        }
    }
    return FollowChange(
        followers = adjusted(followers),
        following = adjusted(following)
    )
}

internal fun DocumentSnapshot.visiblePresence(): VisiblePresence =
    Presence.read(data ?: emptyMap())
