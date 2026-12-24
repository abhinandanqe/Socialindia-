package com.example.utils

import android.content.Context
import android.content.SharedPreferences
import android.util.Base64
import com.example.model.FeedTopics
import com.example.model.FirebasePost
import com.example.model.Video
import java.text.Normalizer

/**
 * Device-local manager for:
 *  1. Friends & Blend Reels preferences (SI-Blend/1 shareable topic codes)
 *  2. On-device Profile Post Reordering ("Reorder posts on this device")
 *  3. Hindi Unicode NFC + zero-width normalization for Hidden Words & topic matching
 */
enum class ReelsDiscoveryMode(val key: String, val label: String) {
    OFF("off", "For You (default)"),
    FRIENDS("friends", "Friends · mutual follows only"),
    BLEND("blend", "Blend · shared topics")
}

object BlendAndPostOrderManager {
    private const val PREFS_NAME = "social_india_blend_order_v1"
    private const val KEY_REELS_MODE = "reels_discovery_mode"
    private const val KEY_BLEND_CODE = "active_blend_code"
    private const val KEY_BLEND_TOPICS = "active_blend_topics"
    private const val KEY_POST_ORDER_PREFIX = "profile_post_order_"
    const val BLEND_PREFIX = "SI-Blend/1 "

    private val ZERO_WIDTH_REGEX = Regex("[\\u200B-\\u200F\\u202A-\\u202E\\u2060\\uFEFF]")

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** Normalizes text with Unicode NFC and removes zero-width characters for Hindi/emoji matching. */
    fun normalizeForMatch(raw: String): String =
        Normalizer.normalize(raw, Normalizer.Form.NFC)
            .replace(ZERO_WIDTH_REGEX, "")
            .trim()
            .lowercase()

    fun containsTopic(haystack: String, topic: String): Boolean {
        val cleanHaystack = normalizeForMatch(haystack)
        val cleanTopic = normalizeForMatch(topic).removePrefix("#")
        if (cleanHaystack.isEmpty() || cleanTopic.isEmpty()) return false
        return cleanHaystack.contains(cleanTopic)
    }

    fun getReelsMode(context: Context): ReelsDiscoveryMode {
        val saved = prefs(context).getString(KEY_REELS_MODE, ReelsDiscoveryMode.OFF.key)
        return ReelsDiscoveryMode.entries.firstOrNull { it.key == saved } ?: ReelsDiscoveryMode.OFF
    }

    fun setReelsMode(context: Context, mode: ReelsDiscoveryMode) {
        prefs(context).edit().putString(KEY_REELS_MODE, mode.key).apply()
    }

    /** Encodes user topics into a lightweight shareable SI-Blend/1 code. */
    fun encodeBlendCode(topics: List<String>): String {
        val clean = topics.map { normalizeForMatch(it) }
            .filter { it.isNotEmpty() }
            .distinct()
            .take(20)
        val payload = clean.joinToString(",")
        val encoded = Base64.encodeToString(
            payload.toByteArray(Charsets.UTF_8),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
        return "$BLEND_PREFIX$encoded"
    }

    /** Decodes an SI-Blend/1 code (or comma-separated fallback) into normalized topics. */
    fun decodeBlendCode(raw: String): List<String> {
        val trimmed = raw.trim()
        if (trimmed.isEmpty()) return emptyList()
        val decoded = if (trimmed.startsWith(BLEND_PREFIX, ignoreCase = true)) {
            val token = trimmed.substring(BLEND_PREFIX.length).trim()
            try {
                String(
                    Base64.decode(token, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING),
                    Charsets.UTF_8
                )
            } catch (_: Exception) {
                ""
            }
        } else {
            trimmed
        }
        return FeedTopics.parse(decoded)
    }

    fun saveBlend(context: Context, myTopics: List<String>, partnerRawCode: String): List<String> {
        val partnerTopics = decodeBlendCode(partnerRawCode)
        val shared = myTopics.map { normalizeForMatch(it) }
            .intersect(partnerTopics.map { normalizeForMatch(it) }.toSet())
            .toList()
        val effective = shared.ifEmpty { partnerTopics.take(12) }
        prefs(context).edit()
            .putString(KEY_BLEND_CODE, partnerRawCode.trim())
            .putString(KEY_BLEND_TOPICS, effective.joinToString(","))
            .putString(KEY_REELS_MODE, if (effective.isNotEmpty()) ReelsDiscoveryMode.BLEND.key else ReelsDiscoveryMode.OFF.key)
            .apply()
        return effective
    }

    fun getActiveBlendTopics(context: Context): List<String> =
        FeedTopics.parse(prefs(context).getString(KEY_BLEND_TOPICS, "").orEmpty())

    fun clearLocalFriendsAndBlend(context: Context) {
        prefs(context).edit()
            .remove(KEY_REELS_MODE)
            .remove(KEY_BLEND_CODE)
            .remove(KEY_BLEND_TOPICS)
            .apply()
    }

    fun applyReelsBlendFilter(context: Context, videos: List<Video>): List<Video> {
        val mode = getReelsMode(context)
        if (mode != ReelsDiscoveryMode.BLEND) return videos
        val topics = getActiveBlendTopics(context)
        if (topics.isEmpty()) return videos
        val matching = videos.filter { v ->
            val text = "${v.description} ${v.musicTrack.orEmpty()} ${v.locationName.orEmpty()} ${v.user.username}"
            topics.any { topic -> containsTopic(text, topic) }
        }
        return if (matching.isNotEmpty()) matching + videos.filterNot { it in matching } else videos
    }

    // --- ON-DEVICE PROFILE POST REORDER ---
    fun getSavedPostOrder(context: Context, uid: String): List<String> {
        if (uid.isBlank()) return emptyList()
        return prefs(context)
            .getString("$KEY_POST_ORDER_PREFIX$uid", "")
            .orEmpty()
            .split(",")
            .map { it.trim() }
            .filter { it.isNotEmpty() }
    }

    fun savePostOrder(context: Context, uid: String, orderedIds: List<String>) {
        if (uid.isBlank()) return
        prefs(context).edit()
            .putString("$KEY_POST_ORDER_PREFIX$uid", orderedIds.distinct().take(200).joinToString(","))
            .apply()
    }

    fun clearPostOrder(context: Context, uid: String) {
        if (uid.isBlank()) return
        prefs(context).edit().remove("$KEY_POST_ORDER_PREFIX$uid").apply()
    }

    fun applyLocalPostOrder(posts: List<FirebasePost>, savedOrder: List<String>): List<FirebasePost> {
        if (savedOrder.isEmpty()) return posts.sortedByDescending { it.isPinned }
        val rank = savedOrder.withIndex().associate { it.value to it.index }
        return posts.sortedWith(
            compareByDescending<FirebasePost> { it.isPinned }
                .thenBy { rank[it.id] ?: Int.MAX_VALUE }
        )
    }
}
