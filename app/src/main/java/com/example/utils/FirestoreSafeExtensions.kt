package com.example.utils

import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentSnapshot
import java.util.Date

/**
 * Safely reads a timestamp or epoch-millisecond value from a Firestore [DocumentSnapshot].
 *
 * Unlike [DocumentSnapshot.getLong], this never throws `RuntimeException: Field '...' is not a java.lang.Number`
 * when older or web-written documents store a Firestore [Timestamp], [Date], numeric [String], or Map.
 */
fun coerceTimestampMillis(raw: Any?): Long? {
    return when (raw) {
        null -> null
        is Number -> raw.toLong()
        is Timestamp -> try {
            raw.toDate().time
        } catch (_: Throwable) {
            raw.seconds * 1000L + (raw.nanoseconds / 1_000_000L)
        }
        is Date -> raw.time
        is String -> raw.trim().toLongOrNull()
        is Map<*, *> -> {
            val secs = (raw["seconds"] ?: raw["_seconds"]) as? Number ?: return null
            val nanos = ((raw["nanoseconds"] ?: raw["_nanoseconds"]) as? Number)?.toLong() ?: 0L
            secs.toLong() * 1000L + (nanos / 1_000_000L)
        }
        else -> null
    }
}

fun DocumentSnapshot.safeLong(field: String): Long? {
    return try {
        coerceTimestampMillis(get(field))
    } catch (_: Throwable) {
        null
    }
}

fun DocumentSnapshot.safeLongOrDefault(field: String, defaultValue: Long = 0L): Long {
    return safeLong(field) ?: defaultValue
}
