package com.example.utils

import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

/**
 * Canonical, pure-JVM deep-link parser & URL builder for Social India.
 *
 * Ensures that Story links ALWAYS open StoryViewer (never Reels),
 * Reel/Video links ALWAYS open that exact Video/Reel, and Post/Profile/Audio
 * links resolve cleanly from both `https://socialindia-2cdf0.web.app/...`
 * and `socialindia://...` schemes.
 */
sealed class SocialDeepLinkTarget {
    data class Story(val id: String) : SocialDeepLinkTarget()
    data class Reel(val id: String) : SocialDeepLinkTarget()
    data class Post(val id: String) : SocialDeepLinkTarget()
    data class ProfileId(val userId: String) : SocialDeepLinkTarget()
    data class ProfileUsername(val username: String) : SocialDeepLinkTarget()
    data class Audio(val id: String) : SocialDeepLinkTarget()
    object Unknown : SocialDeepLinkTarget()
}

data class ParsedChatLocation(
    val latitude: Double,
    val longitude: Double,
    val expiresAtMs: Long = 0L,
    val isLive: Boolean = false
) {
    fun isCurrentlyActive(nowMs: Long = System.currentTimeMillis()): Boolean {
        return isLive && expiresAtMs > nowMs
    }

    fun remainingMinutes(nowMs: Long = System.currentTimeMillis()): Int {
        if (!isLive || expiresAtMs <= nowMs) return 0
        return ((expiresAtMs - nowMs) / 60_000L).toInt().coerceAtLeast(1)
    }
}

object SocialDeepLinkParser {
    const val PRIMARY_WEB_HOST = "https://socialindia-2cdf0.web.app"

    fun canonicalStoryUrl(storyId: String): String =
        "$PRIMARY_WEB_HOST/story/${encode(storyId.trim())}"

    fun canonicalReelUrl(videoId: String): String =
        "$PRIMARY_WEB_HOST/reel/${encode(videoId.trim())}"

    fun canonicalPostUrl(postId: String): String =
        "$PRIMARY_WEB_HOST/post/${encode(postId.trim())}"

    fun canonicalProfileUrl(usernameOrId: String): String =
        "$PRIMARY_WEB_HOST/u/${encode(usernameOrId.trim().removePrefix("@"))}"

    fun canonicalAudioUrl(audioId: String): String =
        "$PRIMARY_WEB_HOST/audio/${encode(audioId.trim())}"

    fun formatChatLocationPayload(lat: Double, lon: Double, liveDurationMinutes: Int = 0, nowMs: Long = System.currentTimeMillis()): String {
        val safeLat = lat.coerceIn(-89.999999, 89.999999)
        val safeLon = lon.coerceIn(-180.0, 180.0)
        val coords = String.format(java.util.Locale.US, "%.6f,%.6f", safeLat, safeLon)
        return if (liveDurationMinutes > 0) {
            val expiresAt = nowMs + liveDurationMinutes * 60_000L
            "geo:$coords|live|$expiresAt"
        } else {
            "geo:$coords"
        }
    }

    fun parseChatLocationPayload(raw: String?): ParsedChatLocation? {
        val text = raw?.trim().orEmpty()
        if (!text.startsWith("geo:", ignoreCase = true)) return null
        val body = text.substring(4)
        val parts = body.split("|")
        val coordPart = parts.firstOrNull()?.substringBefore("?")?.trim().orEmpty()
        val latLon = coordPart.split(",")
        if (latLon.size < 2) return null
        val lat = latLon[0].trim().toDoubleOrNull() ?: return null
        val lon = latLon[1].trim().toDoubleOrNull() ?: return null
        if (!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0) return null

        val isLive = parts.getOrNull(1).equals("live", ignoreCase = true)
        val expiresAtMs = if (isLive) parts.getOrNull(2)?.toLongOrNull() ?: 0L else 0L
        return ParsedChatLocation(
            latitude = lat,
            longitude = lon,
            expiresAtMs = expiresAtMs,
            isLive = isLive
        )
    }

    fun parse(rawUrl: String?): SocialDeepLinkTarget {
        val input = rawUrl?.trim().orEmpty()
        if (input.isBlank()) return SocialDeepLinkTarget.Unknown

        val uri = try {
            URI(input)
        } catch (_: Exception) {
            return SocialDeepLinkTarget.Unknown
        }

        val scheme = uri.scheme?.lowercase().orEmpty()
        val host = uri.host?.lowercase().orEmpty()
        val query = parseQueryParams(uri.rawQuery)
        val segments = uri.rawPath.orEmpty()
            .split("/")
            .map { decode(it).trim() }
            .filter { it.isNotEmpty() }

        // 1. Direct query parameters (highest specificity)
        query["story"]?.let { cleanToken(it) }?.let { return SocialDeepLinkTarget.Story(it) }
        query["storyid"]?.let { cleanToken(it) }?.let { return SocialDeepLinkTarget.Story(it) }
        query["reel"]?.let { cleanToken(it) }?.let { return SocialDeepLinkTarget.Reel(it) }
        query["video"]?.let { cleanToken(it) }?.let { return SocialDeepLinkTarget.Reel(it) }
        query["videoid"]?.let { cleanToken(it) }?.let { return SocialDeepLinkTarget.Reel(it) }
        query["v"]?.let { cleanToken(it) }?.let { return SocialDeepLinkTarget.Reel(it) }
        query["post"]?.let { cleanToken(it) }?.let { return SocialDeepLinkTarget.Post(it) }
        query["postid"]?.let { cleanToken(it) }?.let { return SocialDeepLinkTarget.Post(it) }
        query["audio"]?.let { cleanToken(it) }?.let { return SocialDeepLinkTarget.Audio(it) }
        (query["u"] ?: query["profile"])?.let { cleanToken(it.removePrefix("@")) }?.let {
            return SocialDeepLinkTarget.ProfileUsername(it)
        }

        // 2. Custom schemes: socialindia://<type>/<id>, reels://<id>, story://<id>, post://<id>
        if (scheme == "story" || scheme == "stories") {
            val id = cleanToken(host.ifBlank { segments.firstOrNull().orEmpty() })
            return if (id != null) SocialDeepLinkTarget.Story(id) else SocialDeepLinkTarget.Unknown
        }
        if (scheme == "reel" || scheme == "reels") {
            val id = cleanToken(host.ifBlank { segments.firstOrNull().orEmpty() })
            return if (id != null) SocialDeepLinkTarget.Reel(id) else SocialDeepLinkTarget.Unknown
        }
        if (scheme == "post" || scheme == "posts") {
            val id = cleanToken(host.ifBlank { segments.firstOrNull().orEmpty() })
            return if (id != null) SocialDeepLinkTarget.Post(id) else SocialDeepLinkTarget.Unknown
        }
        if (scheme == "socialindia") {
            val first = segments.firstOrNull()?.let { cleanToken(it) }
            return when (host) {
                "story", "stories" -> first?.let { SocialDeepLinkTarget.Story(it) } ?: SocialDeepLinkTarget.Unknown
                "reel", "reels", "video", "videos" -> first?.let { SocialDeepLinkTarget.Reel(it) } ?: SocialDeepLinkTarget.Unknown
                "post", "posts", "p" -> first?.let { SocialDeepLinkTarget.Post(it) } ?: SocialDeepLinkTarget.Unknown
                "profile", "user" -> first?.let { SocialDeepLinkTarget.ProfileId(it) } ?: SocialDeepLinkTarget.Unknown
                "u" -> first?.let { SocialDeepLinkTarget.ProfileUsername(it.removePrefix("@")) } ?: SocialDeepLinkTarget.Unknown
                "audio", "music" -> first?.let { SocialDeepLinkTarget.Audio(it) } ?: SocialDeepLinkTarget.Unknown
                else -> SocialDeepLinkTarget.Unknown
            }
        }

        // 3. Path segments for HTTPS links (also handles /socialindia/<type>/<id>)
        val normalizedSegments = if (segments.size >= 3 && segments[0].equals("socialindia", ignoreCase = true)) {
            segments.drop(1)
        } else {
            segments
        }

        if (normalizedSegments.size >= 2) {
            val kind = normalizedSegments[0].lowercase()
            val id = cleanToken(normalizedSegments[1])
            if (id != null) {
                return when (kind) {
                    "story", "stories" -> SocialDeepLinkTarget.Story(id)
                    "reel", "reels", "video", "videos" -> SocialDeepLinkTarget.Reel(id)
                    "post", "posts", "p" -> SocialDeepLinkTarget.Post(id)
                    "u", "profile" -> SocialDeepLinkTarget.ProfileUsername(id.removePrefix("@"))
                    "audio", "music" -> SocialDeepLinkTarget.Audio(id)
                    else -> SocialDeepLinkTarget.Unknown
                }
            }
        }

        return SocialDeepLinkTarget.Unknown
    }

    private fun parseQueryParams(rawQuery: String?): Map<String, String> {
        if (rawQuery.isNullOrBlank()) return emptyMap()
        val result = LinkedHashMap<String, String>()
        rawQuery.split("&").forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            val key = if (idx >= 0) decode(pair.substring(0, idx)) else decode(pair)
            val value = if (idx >= 0) decode(pair.substring(idx + 1)) else ""
            if (key.isNotBlank() && value.isNotBlank()) {
                result[key.lowercase()] = value
            }
        }
        return result
    }

    private fun cleanToken(raw: String?): String? {
        val cleaned = raw.orEmpty()
            .substringBefore("&")
            .substringBefore("#")
            .substringBefore("?")
            .trimEnd('/', '.', ',', ')', ']')
            .trim()
        return cleaned.takeIf { it.isNotEmpty() && !it.contains(" ") }
    }

    private fun decode(raw: String): String = try {
        URLDecoder.decode(raw, StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        raw
    }

    private fun encode(raw: String): String = try {
        URLEncoder.encode(raw, StandardCharsets.UTF_8.name())
    } catch (_: Exception) {
        raw
    }
}
