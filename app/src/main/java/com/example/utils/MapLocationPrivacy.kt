package com.example.utils

import kotlin.math.roundToInt

/**
 * Location visibility rules for the Social India Friend Map.
 * Default visibility is always [NO_ONE] until the user explicitly opts in.
 */
enum class MapLocationVisibility(val firestoreValue: String, val label: String) {
    NO_ONE("no_one", "No one"),
    FRIENDS("friends", "Friends"),
    CLOSE_FRIENDS("close_friends", "Close Friends"),
    CUSTOM("custom", "Only these friends");

    companion object {
        fun fromFirestore(value: String?): MapLocationVisibility {
            return entries.firstOrNull { it.firestoreValue.equals(value, ignoreCase = true) } ?: NO_ONE
        }
    }
}

object MapLocationPrivacy {
    const val DEFAULT_TTL_MS: Long = 24L * 60L * 60L * 1000L // 24 hours

    fun isLocationExpired(expiresAtMs: Long?, nowMs: Long = System.currentTimeMillis()): Boolean {
        if (expiresAtMs == null || expiresAtMs <= 0L) return false
        return nowMs > expiresAtMs
    }

    /**
     * Rounds coordinates to 2 decimal places (~1.1 km) when [approximate] is enabled.
     */
    fun applyPrecision(coordinate: Double, approximate: Boolean): Double {
        return if (approximate) {
            (coordinate * 100.0).roundToInt() / 100.0
        } else {
            coordinate
        }
    }

    fun computeExpiryMillis(nowMs: Long = System.currentTimeMillis()): Long = nowMs + DEFAULT_TTL_MS
}
