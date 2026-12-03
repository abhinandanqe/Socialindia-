package com.example.filters

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color

enum class FilterCategory(val label: String) {
    ORIGINAL("Original"),
    COOL_BRIGHT("Cool & Bright"),
    WARM_GOLDEN("Warm & Golden"),
    FADED_VINTAGE("Faded Vintage"),
    BLACK_WHITE("Black & White"),
    BOLD_MOODY("Bold & Moody")
}

/**
 * Single source of truth for all Instagram-style Photo & Video filters.
 * Adjust or append entries here — editor, camera, tile thumbnails, baking,
 * and all feed/reel/story/profile viewers read from this exact table.
 */
@Immutable
data class FilterPreset(
    val id: String,
    val name: String,
    val category: FilterCategory,
    val brightness: Float = 0f,   // -0.4f .. +0.4f
    val contrast: Float = 1f,     // 0.6f .. 1.8f
    val saturation: Float = 1f,   // 0f .. 2.0f
    val warmth: Float = 0f,       // -1.0f .. +1.0f
    val tintColorHex: Long = 0x00000000L,
    val tintAlpha: Float = 0f,    // 0f .. 0.35f
    val fade: Float = 0f,         // 0f .. 0.5f
    val vignette: Float = 0f,     // 0f .. 0.75f
    val grayscale: Boolean = false
) {
    val tint: Color
        get() = if (tintColorHex == 0L) Color.Transparent else Color(tintColorHex)
}

object InstagramFilterCatalog {
    const val ORIGINAL_ID = "normal"

    val presets: List<FilterPreset> = listOf(
        // First: Original
        FilterPreset(
            id = ORIGINAL_ID,
            name = "Original",
            category = FilterCategory.ORIGINAL
        ),

        // Cool & bright (6)
        FilterPreset(
            id = "clarendon",
            name = "Clarendon",
            category = FilterCategory.COOL_BRIGHT,
            brightness = 0.03f,
            contrast = 1.24f,
            saturation = 1.26f,
            warmth = -0.10f,
            tintColorHex = 0xFF4FC3F7,
            tintAlpha = 0.07f
        ),
        FilterPreset(
            id = "hudson",
            name = "Hudson",
            category = FilterCategory.COOL_BRIGHT,
            brightness = 0.05f,
            contrast = 1.14f,
            saturation = 0.94f,
            warmth = -0.24f,
            tintColorHex = 0xFF81D4FA,
            tintAlpha = 0.11f,
            vignette = 0.18f
        ),
        FilterPreset(
            id = "lark",
            name = "Lark",
            category = FilterCategory.COOL_BRIGHT,
            brightness = 0.08f,
            contrast = 0.95f,
            saturation = 1.14f,
            warmth = -0.08f,
            fade = 0.06f,
            tintColorHex = 0xFFE0F7FA,
            tintAlpha = 0.05f
        ),
        FilterPreset(
            id = "aden",
            name = "Aden",
            category = FilterCategory.COOL_BRIGHT,
            brightness = 0.06f,
            contrast = 0.86f,
            saturation = 0.82f,
            warmth = 0.05f,
            fade = 0.22f,
            tintColorHex = 0xFFF48FB1,
            tintAlpha = 0.09f
        ),
        FilterPreset(
            id = "perpetua",
            name = "Perpetua",
            category = FilterCategory.COOL_BRIGHT,
            brightness = 0.04f,
            contrast = 1.04f,
            saturation = 1.06f,
            warmth = -0.14f,
            fade = 0.08f,
            tintColorHex = 0xFF4DB6AC,
            tintAlpha = 0.10f
        ),
        FilterPreset(
            id = "amaro",
            name = "Amaro",
            category = FilterCategory.COOL_BRIGHT,
            brightness = 0.09f,
            contrast = 0.96f,
            saturation = 1.12f,
            warmth = 0.06f,
            fade = 0.09f,
            vignette = 0.22f,
            tintColorHex = 0xFFFFF8E1,
            tintAlpha = 0.05f
        ),

        // Warm & golden (9)
        FilterPreset(
            id = "valencia",
            name = "Valencia",
            category = FilterCategory.WARM_GOLDEN,
            brightness = 0.05f,
            contrast = 1.06f,
            saturation = 1.12f,
            warmth = 0.24f,
            fade = 0.10f,
            tintColorHex = 0xFFFFE082,
            tintAlpha = 0.09f
        ),
        FilterPreset(
            id = "nashville",
            name = "Nashville",
            category = FilterCategory.WARM_GOLDEN,
            brightness = 0.05f,
            contrast = 1.10f,
            saturation = 0.92f,
            warmth = 0.22f,
            fade = 0.16f,
            tintColorHex = 0xFFF8BBD0,
            tintAlpha = 0.11f
        ),
        FilterPreset(
            id = "rise",
            name = "Rise",
            category = FilterCategory.WARM_GOLDEN,
            brightness = 0.08f,
            contrast = 0.96f,
            saturation = 1.04f,
            warmth = 0.26f,
            fade = 0.12f,
            vignette = 0.14f,
            tintColorHex = 0xFFFFCC80,
            tintAlpha = 0.08f
        ),
        FilterPreset(
            id = "kelvin",
            name = "Kelvin",
            category = FilterCategory.WARM_GOLDEN,
            brightness = 0.03f,
            contrast = 1.22f,
            saturation = 1.34f,
            warmth = 0.42f,
            tintColorHex = 0xFFFFA726,
            tintAlpha = 0.12f
        ),
        FilterPreset(
            id = "toaster",
            name = "Toaster",
            category = FilterCategory.WARM_GOLDEN,
            brightness = 0.02f,
            contrast = 1.26f,
            saturation = 1.12f,
            warmth = 0.30f,
            fade = 0.08f,
            vignette = 0.48f,
            tintColorHex = 0xFFFF8A65,
            tintAlpha = 0.11f
        ),
        FilterPreset(
            id = "walden",
            name = "Walden",
            category = FilterCategory.WARM_GOLDEN,
            brightness = 0.07f,
            contrast = 0.94f,
            saturation = 1.08f,
            warmth = 0.18f,
            fade = 0.14f,
            vignette = 0.16f,
            tintColorHex = 0xFFFFF59D,
            tintAlpha = 0.08f
        ),
        FilterPreset(
            id = "juno",
            name = "Juno",
            category = FilterCategory.WARM_GOLDEN,
            brightness = 0.04f,
            contrast = 1.16f,
            saturation = 1.32f,
            warmth = 0.20f,
            tintColorHex = 0xFFFFB74D,
            tintAlpha = 0.07f
        ),
        FilterPreset(
            id = "mayfair",
            name = "Mayfair",
            category = FilterCategory.WARM_GOLDEN,
            brightness = 0.03f,
            contrast = 1.12f,
            saturation = 1.08f,
            warmth = 0.18f,
            vignette = 0.28f,
            tintColorHex = 0xFFF48FB1,
            tintAlpha = 0.07f
        ),
        FilterPreset(
            id = "earlybird",
            name = "Earlybird",
            category = FilterCategory.WARM_GOLDEN,
            brightness = -0.02f,
            contrast = 1.12f,
            saturation = 0.88f,
            warmth = 0.34f,
            fade = 0.15f,
            vignette = 0.36f,
            tintColorHex = 0xFFD7CCC8,
            tintAlpha = 0.11f
        ),

        // Faded vintage (6)
        FilterPreset(
            id = "gingham",
            name = "Gingham",
            category = FilterCategory.FADED_VINTAGE,
            brightness = 0.04f,
            contrast = 0.88f,
            saturation = 0.80f,
            warmth = -0.04f,
            fade = 0.26f,
            tintColorHex = 0xFFE1BEE7,
            tintAlpha = 0.08f
        ),
        FilterPreset(
            id = "reyes",
            name = "Reyes",
            category = FilterCategory.FADED_VINTAGE,
            brightness = 0.07f,
            contrast = 0.84f,
            saturation = 0.76f,
            warmth = 0.22f,
            fade = 0.30f,
            tintColorHex = 0xFFFFECB3,
            tintAlpha = 0.06f
        ),
        FilterPreset(
            id = "slumber",
            name = "Slumber",
            category = FilterCategory.FADED_VINTAGE,
            brightness = -0.03f,
            contrast = 0.90f,
            saturation = 0.72f,
            warmth = 0.14f,
            fade = 0.24f,
            vignette = 0.22f,
            tintColorHex = 0xFFCE93D8,
            tintAlpha = 0.09f
        ),
        FilterPreset(
            id = "crema",
            name = "Crema",
            category = FilterCategory.FADED_VINTAGE,
            brightness = 0.02f,
            contrast = 0.94f,
            saturation = 0.84f,
            warmth = 0.20f,
            fade = 0.18f,
            tintColorHex = 0xFFFFE0B2,
            tintAlpha = 0.07f
        ),
        FilterPreset(
            id = "1977",
            name = "1977",
            category = FilterCategory.FADED_VINTAGE,
            brightness = 0.04f,
            contrast = 1.04f,
            saturation = 1.08f,
            warmth = 0.18f,
            fade = 0.22f,
            tintColorHex = 0xFFF06292,
            tintAlpha = 0.12f
        ),
        FilterPreset(
            id = "sierra",
            name = "Sierra",
            category = FilterCategory.FADED_VINTAGE,
            brightness = 0.02f,
            contrast = 0.95f,
            saturation = 0.88f,
            warmth = 0.16f,
            fade = 0.20f,
            vignette = 0.32f,
            tintColorHex = 0xFFB3E5FC,
            tintAlpha = 0.06f
        ),

        // Black & white (3)
        FilterPreset(
            id = "moon",
            name = "Moon",
            category = FilterCategory.BLACK_WHITE,
            brightness = 0.05f,
            contrast = 1.20f,
            saturation = 0f,
            fade = 0.14f,
            grayscale = true
        ),
        FilterPreset(
            id = "inkwell",
            name = "Inkwell",
            category = FilterCategory.BLACK_WHITE,
            brightness = 0.02f,
            contrast = 1.34f,
            saturation = 0f,
            fade = 0.02f,
            grayscale = true
        ),
        FilterPreset(
            id = "willow",
            name = "Willow",
            category = FilterCategory.BLACK_WHITE,
            brightness = 0.04f,
            contrast = 0.96f,
            saturation = 0f,
            warmth = 0.12f,
            fade = 0.12f,
            vignette = 0.22f,
            tintColorHex = 0xFFD7CCC8,
            tintAlpha = 0.08f,
            grayscale = true
        ),

        // Bold & moody (6)
        FilterPreset(
            id = "lofi",
            name = "Lo-Fi",
            category = FilterCategory.BOLD_MOODY,
            brightness = -0.02f,
            contrast = 1.32f,
            saturation = 1.38f,
            warmth = 0.06f,
            vignette = 0.30f
        ),
        FilterPreset(
            id = "xpro2",
            name = "X-Pro II",
            category = FilterCategory.BOLD_MOODY,
            brightness = -0.01f,
            contrast = 1.26f,
            saturation = 1.22f,
            warmth = 0.16f,
            vignette = 0.42f,
            tintColorHex = 0xFFFFCA28,
            tintAlpha = 0.08f
        ),
        FilterPreset(
            id = "ludwig",
            name = "Ludwig",
            category = FilterCategory.BOLD_MOODY,
            brightness = 0.02f,
            contrast = 1.14f,
            saturation = 0.86f,
            warmth = 0.12f,
            vignette = 0.18f
        ),
        FilterPreset(
            id = "brannan",
            name = "Brannan",
            category = FilterCategory.BOLD_MOODY,
            brightness = -0.02f,
            contrast = 1.28f,
            saturation = 0.74f,
            warmth = 0.12f,
            fade = 0.12f,
            tintColorHex = 0xFFBCAAA4,
            tintAlpha = 0.11f
        ),
        FilterPreset(
            id = "sutro",
            name = "Sutro",
            category = FilterCategory.BOLD_MOODY,
            brightness = -0.06f,
            contrast = 1.20f,
            saturation = 0.78f,
            warmth = -0.08f,
            vignette = 0.52f,
            tintColorHex = 0xFF7E57C2,
            tintAlpha = 0.10f
        ),
        FilterPreset(
            id = "hefe",
            name = "Hefe",
            category = FilterCategory.BOLD_MOODY,
            brightness = 0.01f,
            contrast = 1.24f,
            saturation = 1.28f,
            warmth = 0.22f,
            vignette = 0.36f,
            tintColorHex = 0xFFFFB74D,
            tintAlpha = 0.08f
        )
    )

    private val legacyAliasMap = mapOf(
        "original" to ORIGINAL_ID,
        "none" to ORIGINAL_ID,
        "delhi_gold" to "kelvin",
        "lo-fi" to "lofi",
        "x-pro ii" to "xpro2",
        "warm" to "valencia",
        "cool" to "hudson",
        "vintage" to "reyes",
        "vivid" to "juno",
        "noir" to "inkwell",
        "glow" to "amaro"
    )

    fun findById(id: String?): FilterPreset {
        if (id.isNullOrBlank()) return presets.first()
        val key = id.trim().lowercase()
        val canonical = legacyAliasMap[key] ?: key
        return presets.firstOrNull { it.id == canonical } ?: presets.first()
    }
}
