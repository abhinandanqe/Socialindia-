package com.example.utils

import com.example.api.ITunesTrack
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pure Kotlin helpers for AudioMiniPlayer color darkening, duration formatting, and chip filtering.
 */
object AudioColorUtils {

    fun formatDuration(durationSeconds: Int): String {
        val safeSec = durationSeconds.coerceAtLeast(0)
        val mins = safeSec / 60
        val secs = safeSec % 60
        return "$mins:${secs.toString().padStart(2, '0')}"
    }

    /**
     * Converts an ARGB color to HSL, sets lightness around ~30% (keeping rich dark tint),
     * and preserves muted saturation so light text stays crisp on AudioMiniPlayer.
     */
    fun darkenRgbToLightness(argb: Int, targetLightness: Float = 0.30f): Int {
        val r = ((argb shr 16) and 0xFF) / 255f
        val g = ((argb shr 8) and 0xFF) / 255f
        val b = (argb and 0xFF) / 255f

        val maxC = max(r, max(g, b))
        val minC = min(r, min(g, b))
        val d = maxC - minC

        var h = 0f
        if (d > 1e-5f) {
            h = when (maxC) {
                r -> ((g - b) / d + (if (g < b) 6f else 0f)) / 6f
                g -> ((b - r) / d + 2f) / 6f
                else -> ((r - g) / d + 4f) / 6f
            }
        }
        val origL = (maxC + minC) / 2f
        val origS = if (d < 1e-5f) 0f else {
            if (origL > 0.5f) d / (2f - maxC - minC) else d / (maxC + minC)
        }

        val s = if (origS < 0.08f) 0.14f else origS.coerceIn(0.28f, 0.72f)
        val l = targetLightness.coerceIn(0.22f, 0.35f)

        val q = if (l < 0.5f) l * (1f + s) else l + s - l * s
        val p = 2f * l - q

        fun hueToRgb(tIn: Float): Float {
            var t = tIn
            if (t < 0f) t += 1f
            if (t > 1f) t -= 1f
            return when {
                t < 1f / 6f -> p + (q - p) * 6f * t
                t < 1f / 2f -> q
                t < 2f / 3f -> p + (q - p) * (2f / 3f - t) * 6f
                else -> p
            }
        }

        val outR = (hueToRgb(h + 1f / 3f) * 255f).roundToInt().coerceIn(0, 255)
        val outG = (hueToRgb(h) * 255f).roundToInt().coerceIn(0, 255)
        val outB = (hueToRgb(h - 1f / 3f) * 255f).roundToInt().coerceIn(0, 255)

        return (0xFF shl 24) or (outR shl 16) or (outG shl 8) or outB
    }

    fun trackStableKey(track: ITunesTrack): String {
        val urlKey = track.previewUrl?.trim().orEmpty()
        if (urlKey.isNotBlank()) return urlKey
        val idKey = track.id?.toString().orEmpty()
        if (idKey.isNotBlank()) return idKey
        return "${track.name.orEmpty().trim()}_${track.artistName.orEmpty().trim()}"
    }

    fun filterSavedTracks(tracks: List<ITunesTrack>, query: String): List<ITunesTrack> {
        val clean = query.trim().lowercase()
        if (clean.isBlank()) return tracks
        return tracks.filter { t ->
            t.name.orEmpty().lowercase().contains(clean) ||
                t.artistName.orEmpty().lowercase().contains(clean)
        }
    }
}
