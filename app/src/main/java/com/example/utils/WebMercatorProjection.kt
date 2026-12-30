package com.example.utils

import kotlin.math.atan
import kotlin.math.floor
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sinh
import kotlin.math.tan

/**
 * Standard EPSG:3857 Web Mercator projection helpers for the native Compose
 * Slippy Tile Open World Map (zero WebView dependency).
 */
object WebMercatorProjection {
    const val TILE_SIZE = 256.0
    const val MIN_ZOOM = 2.0
    const val MAX_ZOOM = 18.0
    const val MAX_LAT = 85.05112878

    fun lonToWorldX(lonDeg: Double, zoom: Double): Double {
        val scale = 2.0.pow(zoom) * TILE_SIZE
        return ((lonDeg + 180.0) / 360.0) * scale
    }

    fun latToWorldY(latDeg: Double, zoom: Double): Double {
        val clamped = latDeg.coerceIn(-MAX_LAT, MAX_LAT)
        val rad = Math.toRadians(clamped)
        val merc = ln(tan(Math.PI / 4.0 + rad / 2.0))
        val scale = 2.0.pow(zoom) * TILE_SIZE
        return ((1.0 - merc / Math.PI) / 2.0) * scale
    }

    fun worldXToLon(wx: Double, zoom: Double): Double {
        val scale = 2.0.pow(zoom) * TILE_SIZE
        val raw = (wx / scale) * 360.0 - 180.0
        return ((raw + 540.0) % 360.0) - 180.0
    }

    fun worldYToLat(wy: Double, zoom: Double): Double {
        val scale = 2.0.pow(zoom) * TILE_SIZE
        val n = Math.PI - 2.0 * Math.PI * (wy / scale)
        return Math.toDegrees(atan(sinh(n))).coerceIn(-MAX_LAT, MAX_LAT)
    }

    fun wrapTileX(tx: Int, zoomInt: Int): Int {
        val maxTiles = 1 shl zoomInt
        return ((tx % maxTiles) + maxTiles) % maxTiles
    }

    fun tileUrlCandidates(styleMode: String, z: Int, tx: Int, ty: Int): List<String> {
        val x = wrapTileX(tx, z)
        return when (styleMode) {
            "dark" -> listOf(
                "https://a.basemaps.cartocdn.com/dark_all/$z/$x/$ty.png",
                "https://server.arcgisonline.com/ArcGIS/rest/services/Canvas/World_Dark_Gray_Base/MapServer/tile/$z/$ty/$x",
                "https://tile.openstreetmap.org/$z/$x/$ty.png"
            )
            "sat" -> listOf(
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Imagery/MapServer/tile/$z/$ty/$x",
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$z/$ty/$x"
            )
            else -> listOf(
                "https://server.arcgisonline.com/ArcGIS/rest/services/World_Street_Map/MapServer/tile/$z/$ty/$x",
                "https://a.basemaps.cartocdn.com/rastertiles/voyager/$z/$x/$ty.png",
                "https://tile.openstreetmap.org/$z/$x/$ty.png"
            )
        }
    }

    fun tileIndexRange(centerWorldPx: Double, viewportPx: Float): IntRange {
        val half = viewportPx / 2.0
        val start = floor((centerWorldPx - half) / TILE_SIZE).toInt()
        val end = floor((centerWorldPx + half) / TILE_SIZE).toInt()
        return start..end
    }
}
