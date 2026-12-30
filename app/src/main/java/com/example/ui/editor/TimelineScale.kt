package com.example.ui.editor

/** Pixel/time mapping for a strip whose short and long clips have clamped widths. */
internal class TimelineScale(durations: List<Long>, zoom: Float, density: Float) {
    private val times = durations.map { it.coerceAtLeast(1L) }
    private val total = times.sum().coerceAtLeast(1L)
    val widths = times.map { ((it / 1000f) * 26f * zoom).coerceIn(64f, 360f) }
    private val pixels = widths.map { kotlin.math.round(it * density).coerceAtLeast(1f) }

    fun position(fraction: Float): Float {
        var remaining = total * fraction.coerceIn(0f, 1f)
        var x = 0f
        for (i in times.indices) {
            if (remaining <= times[i]) return x + pixels[i] * remaining / times[i]
            remaining -= times[i]
            x += pixels[i]
        }
        return x
    }

    fun fraction(position: Float): Float {
        var x = position.coerceAtLeast(0f)
        var elapsed = 0L
        for (i in times.indices) {
            if (x <= pixels[i]) return ((elapsed + times[i] * (x / pixels[i])) / total).coerceIn(0f, 1f)
            elapsed += times[i]
            x -= pixels[i]
        }
        return if (times.isEmpty()) 0f else 1f
    }
}
