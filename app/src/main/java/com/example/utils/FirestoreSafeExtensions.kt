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

/**
 * Resolves the authoritative UID for private Firestore queries/listeners.
 * Always prefers the live FirebaseAuth UID so stale cached UIDs never trigger PERMISSION_DENIED,
 * and returns empty when FirebaseAuth has no active session.
 */
fun resolveVerifiedAuthUid(cachedUid: String, firebaseAuthUid: String?): String {
    val authUid = firebaseAuthUid?.trim().orEmpty()
    return if (authUid.isNotEmpty() && authUid != "anonymous_user") authUid else ""
}

/**
 * Runs a suspending Firestore operation inside a safe boundary so a single PERMISSION_DENIED
 * or transient failure never crashes sibling supervisorScope coroutines or Compose's main thread.
 * CancellationException is always rethrown to preserve structured concurrency.
 */
suspend fun <T> safeFirestoreOrNull(
    onError: ((Throwable) -> Unit)? = null,
    block: suspend () -> T
): T? {
    return try {
        block()
    } catch (e: kotlinx.coroutines.CancellationException) {
        throw e
    } catch (e: Exception) {
        onError?.invoke(e)
        null
    }
}

