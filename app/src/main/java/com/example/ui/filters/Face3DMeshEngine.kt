package com.example.ui.filters

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color as AndroidColor
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * AI Filter modes applied dynamically on CameraX Live Preview & baked cleanly into saved media.
 */
enum class AiFilterMode(val label: String, val badge: String) {
    NONE("Standard", ""),
    AI_SKIN_SMOOTH("AI Smooth", "AI"),
    AI_PORTRAIT_BOKEH("AI Bokeh", "AI DOF"),
    AI_GOLDEN_RELIGHT("AI Studio Relight", "AI LIGHT"),
    AI_NIGHT_VISION("AI Night HDR", "AI NIGHT"),
    AI_ANIME_TOON("AI Anime Cel", "AI TOON"),
    AI_HDR_CLARITY("AI 8K Clarity", "AI HDR"),
    AI_CYBER_SCAN("AI Biometric Scan", "AI 3D")
}

/**
 * 3D Faceted Mesh / Face Contour rendering styles driven by 468-pt ML Kit FaceMesh.
 */
enum class Mesh3DRenderStyle(val label: String) {
    NONE("No Mesh"),
    HOLO_WIREFRAME("Holo Wireframe"),
    LIQUID_GOLD("Liquid Gold"),
    CHROMATIC_DIAMOND("Diamond Prism"),
    CYBER_TERMINATOR("Cyber Grid"),
    NEON_CONTOUR("Neon Trace"),
    TRIBAL_ART("Desi Mandala"),
    ICE_CRYSTAL("Frost Mesh"),
    LAVA_MAGMA("Magma Vein"),
    VELVET_NOIR("Obsidian Facet"),
    ROYAL_MEHENDI("Golden Henna"),
    PRISM_GLASS("Crystal Glass")
}

enum class Face3DMaskType(val label: String, val emoji: String) {
    NONE("None", "✨"),
    GOLDEN_CROWN("3D Crown", "👑"),
    NEON_VISOR("3D Cyber Visor", "🕶️"),
    PUPPY_EARS("3D Puppy", "🐶"),
    BUNNY_EARS("3D Bunny", "🐰"),
    DEVIL_HORNS("3D Devil", "😈"),
    ANGEL_HALO("3D Angel Halo", "😇"),
    ANIME_BLUSH_HEARTS("3D Blush", "🌸"),
    LASER_EYES("3D Laser Eyes", "⚡"),
    BUTTERFLY_HALO("3D Butterflies", "🦋"),
    ASTRONAUT_HUD("3D Space HUD", "🚀"),
    HOLI_AURA("3D Holi Glow", "🎨"),
    MAHARAJ_PAGDI("3D Royal Pagdi", "🪩"),
    FIRE_EYES("3D Fire Gaze", "🔥"),
    CYBER_ANIME_MASK("3D Holo Frame", "💠"),
    FLOWER_CROWN("3D Flower Wreath", "🌺"),
    FOX_MASK("3D Kitsune Fox", "🦊"),
    CAT_WHISKERS("3D Kitty AR", "🐱"),
    DIAMOND_TIARA("3D Diamond Tiara", "💎"),
    SAMURAI_KABUTO("3D Warrior", "⚔️"),
    SUNGLASSES_RETRO("3D Retro Shades", "😎"),
    PEACOCK_PLUME("3D Peacock Crown", "🦚")
}

enum class Particle3DFxType(val label: String, val emoji: String) {
    NONE("Clear", "🚫"),
    GOLD_SPARKLES("3D Sparkles", "✨"),
    SAKURA_PETALS("3D Petals", "🌸"),
    SNOWFALL("3D Snow", "❄️"),
    NEON_RAIN("Neon Matrix", "💜"),
    FLOATING_HEARTS("3D Hearts", "❤️"),
    STARFIELD_WARP("3D Warp", "🌌"),
    CYBER_SCANLINES("Cyber HUD", "🤖"),
    RGB_PRISM_GLOW("3D Prism", "🌈"),
    FESTIVAL_CONFETTI("3D Confetti", "🎉"),
    DIYA_SPARKS("Diya Sparks", "🪔"),
    MONSOON_RAIN("Monsoon Rain", "🌧️"),
    FIREFLIES("Golden Fireflies", "✨"),
    LIGHTNING_ARCS("Plasma Arcs", "⚡")
}

enum class LensCategory(val label: String) {
    ALL("All"),
    TRENDING("Trending"),
    MESH_3D("3D Mesh AR"),
    AI_STUDIO("AI Studio"),
    BEAUTY("Beauty"),
    CYBER_NEON("Cyber & Neon"),
    INDIAN_FEST("Desi & Fest"),
    FILM_MOOD("Film & Mood"),
    SAVED("Saved")
}

data class Snapchat3DLensPreset(
    val id: String,
    val name: String,
    val emoji: String,
    val accentColorHex: Long,
    val maskType: Face3DMaskType,
    val particleFx: Particle3DFxType,
    val colorPresetId: String = "normal",
    val beautySmooth: Float = 0.25f,
    val depthGlow: Float = 0.35f,
    val aiMode: AiFilterMode = AiFilterMode.NONE,
    val meshStyle: Mesh3DRenderStyle = Mesh3DRenderStyle.NONE,
    val category: LensCategory = LensCategory.TRENDING,
    val isTrending: Boolean = false,
    val isCustom: Boolean = false
)

/**
 * Normalized 3D point in view coordinates (x, y in 0..1; z relative face depth where negative = closer to camera).
 */
data class MeshPoint3DNormalized(
    val x: Float,
    val y: Float,
    val z: Float
)

/**
 * Triangle of point indices inside [NormalizedFace3D.meshPoints].
 */
data class MeshTriangleIdx(
    val a: Int,
    val b: Int,
    val c: Int
)

/**
 * Full 3D face tracking payload merging Google ML Kit 468-pt Face Mesh + Head Euler angles + expressions.
 */
data class NormalizedFace3D(
    val centerX: Float,
    val centerY: Float,
    val width: Float,
    val height: Float,
    val leftEyeX: Float,
    val leftEyeY: Float,
    val rightEyeX: Float,
    val rightEyeY: Float,
    val noseX: Float,
    val noseY: Float,
    val mouthX: Float,
    val mouthY: Float,
    val yawDeg: Float,
    val pitchDeg: Float,
    val rollDeg: Float,
    val smileProb: Float,
    val mouthOpenRatio: Float = 0f,
    val leftEyeOpenProb: Float = 1f,
    val rightEyeOpenProb: Float = 1f,
    val meshPoints: List<MeshPoint3DNormalized> = emptyList(),
    val meshTriangles: List<MeshTriangleIdx> = emptyList(),
    val faceOvalPoints: List<MeshPoint3DNormalized> = emptyList(),
    val leftEyebrowPoints: List<MeshPoint3DNormalized> = emptyList(),
    val rightEyebrowPoints: List<MeshPoint3DNormalized> = emptyList(),
    val upperLipPoints: List<MeshPoint3DNormalized> = emptyList(),
    val lowerLipPoints: List<MeshPoint3DNormalized> = emptyList()
) {
    val isMouthOpen: Boolean get() = mouthOpenRatio > 0.11f
    val isWinkingOrBlinking: Boolean get() = leftEyeOpenProb < 0.35f || rightEyeOpenProb < 0.35f
    val hasDenseMesh: Boolean get() = meshPoints.size >= 40
}

/**
 * Pure 3D perspective & Euler projection helper for 3D props and mesh overlays.
 * Uses right-handed head coordinates rotated by pitch (X), yaw (Y), and roll (Z).
 */
object Perspective3DMath {
    private const val DEG_TO_RAD = (Math.PI / 180.0).toFloat()

    data class ProjectedVertex(
        val x: Float,
        val y: Float,
        val depth: Float,
        val shade: Float
    )

    fun projectLocalPoint(
        originX: Float,
        originY: Float,
        scale: Float,
        lx: Float,
        ly: Float,
        lz: Float,
        yawDeg: Float,
        pitchDeg: Float,
        rollDeg: Float,
        focalLength: Float = 2.8f
    ): ProjectedVertex {
        val ry = yawDeg * DEG_TO_RAD
        val rx = -pitchDeg * DEG_TO_RAD
        val rz = rollDeg * DEG_TO_RAD

        // Rotate around X (pitch)
        val cosX = cos(rx)
        val sinX = sin(rx)
        val y1 = ly * cosX - lz * sinX
        val z1 = ly * sinX + lz * cosX

        // Rotate around Y (yaw)
        val cosY = cos(ry)
        val sinY = sin(ry)
        val x2 = lx * cosY + z1 * sinY
        val z2 = -lx * sinY + z1 * cosY

        // Rotate around Z (roll)
        val cosZ = cos(rz)
        val sinZ = sin(rz)
        val x3 = x2 * cosZ - y1 * sinZ
        val y3 = x2 * sinZ + y1 * cosZ

        val perspective = focalLength / (focalLength + z2.coerceAtLeast(-1.4f))
        val screenX = originX + x3 * scale * perspective
        val screenY = originY + y3 * scale * perspective

        // Simple directional key light from top-front-right (0.4, -0.5, -0.75)
        val mag = sqrt(x3 * x3 + y3 * y3 + z2 * z2).coerceAtLeast(0.001f)
        val shade = ((0.4f * (-x3) - 0.5f * (-y3) - 0.75f * z2) / mag * 0.5f + 0.65f).coerceIn(0.25f, 1.15f)
        return ProjectedVertex(screenX, screenY, z2, shade)
    }

    fun toOffset(v: ProjectedVertex): Offset = Offset(v.x, v.y)
}

/**
 * Builds an authentic, high-variety catalog of 220+ curated 3D AR Mesh, AI Studio, Beauty,
 * Bollywood/Desi Festive, Cyber/Neon, and Film/Mood lenses with zero duplicate IDs or placeholder fluff.
 */
object Real3DAIFilterCatalog {

    private val heroLenses: List<Snapchat3DLensPreset> = listOf(
        Snapchat3DLensPreset("none", "Normal", "📷", 0xFF9E9E9E, Face3DMaskType.NONE, Particle3DFxType.NONE, "normal", 0f, 0f, AiFilterMode.NONE, Mesh3DRenderStyle.NONE, LensCategory.ALL, isTrending = false),
        Snapchat3DLensPreset("ai_beauty_pro", "AI Glass Skin", "✨", 0xFFFF80AB, Face3DMaskType.NONE, Particle3DFxType.GOLD_SPARKLES, "lark", 0.85f, 0.45f, AiFilterMode.AI_SKIN_SMOOTH, Mesh3DRenderStyle.NONE, LensCategory.BEAUTY, isTrending = true),
        Snapchat3DLensPreset("ai_portrait_bokeh", "AI DSLR Bokeh", "📸", 0xFF82B1FF, Face3DMaskType.NONE, Particle3DFxType.FIREFLIES, "clarendon", 0.55f, 0.78f, AiFilterMode.AI_PORTRAIT_BOKEH, Mesh3DRenderStyle.NONE, LensCategory.AI_STUDIO, isTrending = true),
        Snapchat3DLensPreset("ai_golden_relight", "AI Studio Light", "💡", 0xFFFFD180, Face3DMaskType.NONE, Particle3DFxType.GOLD_SPARKLES, "kelvin", 0.6f, 0.65f, AiFilterMode.AI_GOLDEN_RELIGHT, Mesh3DRenderStyle.NONE, LensCategory.AI_STUDIO, isTrending = true),
        Snapchat3DLensPreset("ai_anime_cel", "AI Anime Toon", "🎎", 0xFFFF4081, Face3DMaskType.ANIME_BLUSH_HEARTS, Particle3DFxType.SAKURA_PETALS, "crema", 0.72f, 0.5f, AiFilterMode.AI_ANIME_TOON, Mesh3DRenderStyle.NEON_CONTOUR, LensCategory.AI_STUDIO, isTrending = true),
        Snapchat3DLensPreset("ai_night_hdr", "AI Night Boost", "🌙", 0xFF69F0AE, Face3DMaskType.NONE, Particle3DFxType.STARFIELD_WARP, "juno", 0.35f, 0.55f, AiFilterMode.AI_NIGHT_VISION, Mesh3DRenderStyle.NONE, LensCategory.AI_STUDIO, isTrending = true),
        Snapchat3DLensPreset("ai_8k_clarity", "AI 8K Clarity", "💠", 0xFF40C4FF, Face3DMaskType.NONE, Particle3DFxType.NONE, "clarendon", 0.3f, 0.35f, AiFilterMode.AI_HDR_CLARITY, Mesh3DRenderStyle.NONE, LensCategory.AI_STUDIO, isTrending = true),
        Snapchat3DLensPreset("mesh_holo_468", "468-pt Holo Mesh", "🌐", 0xFF00E5FF, Face3DMaskType.CYBER_ANIME_MASK, Particle3DFxType.CYBER_SCANLINES, "clarendon", 0.25f, 0.7f, AiFilterMode.AI_CYBER_SCAN, Mesh3DRenderStyle.HOLO_WIREFRAME, LensCategory.MESH_3D, isTrending = true),
        Snapchat3DLensPreset("mesh_liquid_gold", "3D Liquid Gold", "🥇", 0xFFFFD54F, Face3DMaskType.GOLDEN_CROWN, Particle3DFxType.GOLD_SPARKLES, "kelvin", 0.5f, 0.65f, AiFilterMode.AI_GOLDEN_RELIGHT, Mesh3DRenderStyle.LIQUID_GOLD, LensCategory.MESH_3D, isTrending = true),
        Snapchat3DLensPreset("mesh_diamond", "Diamond Face", "💎", 0xFFE0F7FA, Face3DMaskType.DIAMOND_TIARA, Particle3DFxType.RGB_PRISM_GLOW, "hudson", 0.65f, 0.7f, AiFilterMode.AI_SKIN_SMOOTH, Mesh3DRenderStyle.CHROMATIC_DIAMOND, LensCategory.MESH_3D, isTrending = true),
        Snapchat3DLensPreset("mesh_terminator", "Cyber T-800", "🤖", 0xFFFF1744, Face3DMaskType.LASER_EYES, Particle3DFxType.CYBER_SCANLINES, "ludwig", 0.15f, 0.8f, AiFilterMode.AI_CYBER_SCAN, Mesh3DRenderStyle.CYBER_TERMINATOR, LensCategory.CYBER_NEON, isTrending = true),
        Snapchat3DLensPreset("snap_puppy", "3D Puppy Hearts", "🐶", 0xFFFFB74D, Face3DMaskType.PUPPY_EARS, Particle3DFxType.FLOATING_HEARTS, "juno", 0.55f, 0.4f, AiFilterMode.AI_SKIN_SMOOTH, Mesh3DRenderStyle.NONE, LensCategory.TRENDING, isTrending = true),
        Snapchat3DLensPreset("snap_bunny", "3D Bunny Blossom", "🐰", 0xFFF48FB1, Face3DMaskType.BUNNY_EARS, Particle3DFxType.SAKURA_PETALS, "aden", 0.6f, 0.45f, AiFilterMode.AI_SKIN_SMOOTH, Mesh3DRenderStyle.NONE, LensCategory.TRENDING, isTrending = true),
        Snapchat3DLensPreset("royal_crown", "3D Royal Crown", "👑", 0xFFFFD54F, Face3DMaskType.GOLDEN_CROWN, Particle3DFxType.GOLD_SPARKLES, "delhi_gold", 0.5f, 0.6f, AiFilterMode.AI_GOLDEN_RELIGHT, Mesh3DRenderStyle.NONE, LensCategory.INDIAN_FEST, isTrending = true),
        Snapchat3DLensPreset("cyber_visor", "3D Cyber Visor", "🕶️", 0xFF00E5FF, Face3DMaskType.NEON_VISOR, Particle3DFxType.CYBER_SCANLINES, "clarendon", 0.25f, 0.72f, AiFilterMode.AI_CYBER_SCAN, Mesh3DRenderStyle.NEON_CONTOUR, LensCategory.CYBER_NEON, isTrending = true),
        Snapchat3DLensPreset("angel_halo", "3D Angel Aura", "😇", 0xFF81D4FA, Face3DMaskType.ANGEL_HALO, Particle3DFxType.SNOWFALL, "perpetua", 0.65f, 0.62f, AiFilterMode.AI_SKIN_SMOOTH, Mesh3DRenderStyle.PRISM_GLASS, LensCategory.BEAUTY, isTrending = true),
        Snapchat3DLensPreset("devil_neon", "3D Neon Devil", "😈", 0xFFFF1744, Face3DMaskType.DEVIL_HORNS, Particle3DFxType.LIGHTNING_ARCS, "ludwig", 0.22f, 0.68f, AiFilterMode.NONE, Mesh3DRenderStyle.LAVA_MAGMA, LensCategory.CYBER_NEON, isTrending = true),
        Snapchat3DLensPreset("butterfly_3d", "Monarch 3D Halo", "🦋", 0xFFE040FB, Face3DMaskType.BUTTERFLY_HALO, Particle3DFxType.GOLD_SPARKLES, "juno", 0.55f, 0.55f, AiFilterMode.AI_SKIN_SMOOTH, Mesh3DRenderStyle.NONE, LensCategory.TRENDING, isTrending = true),
        Snapchat3DLensPreset("astro_hud", "Space Helmet 3D", "🚀", 0xFF40C4FF, Face3DMaskType.ASTRONAUT_HUD, Particle3DFxType.STARFIELD_WARP, "moon", 0.1f, 0.75f, AiFilterMode.AI_CYBER_SCAN, Mesh3DRenderStyle.HOLO_WIREFRAME, LensCategory.CYBER_NEON, isTrending = true),
        Snapchat3DLensPreset("holi_festival", "Holi Gulal 3D", "🎨", 0xFFFF6D00, Face3DMaskType.HOLI_AURA, Particle3DFxType.FESTIVAL_CONFETTI, "delhi_gold", 0.45f, 0.6f, AiFilterMode.AI_HDR_CLARITY, Mesh3DRenderStyle.TRIBAL_ART, LensCategory.INDIAN_FEST, isTrending = true),
        Snapchat3DLensPreset("maharaj_pagdi", "Maharaja 3D", "🪩", 0xFFFFAB00, Face3DMaskType.MAHARAJ_PAGDI, Particle3DFxType.DIYA_SPARKS, "juno", 0.45f, 0.55f, AiFilterMode.AI_GOLDEN_RELIGHT, Mesh3DRenderStyle.ROYAL_MEHENDI, LensCategory.INDIAN_FEST, isTrending = true),
        Snapchat3DLensPreset("fire_gaze", "Inferno Dragon", "🔥", 0xFFFF3D00, Face3DMaskType.FIRE_EYES, Particle3DFxType.DIYA_SPARKS, "reyes", 0.2f, 0.72f, AiFilterMode.NONE, Mesh3DRenderStyle.LAVA_MAGMA, LensCategory.CYBER_NEON, isTrending = true),
        Snapchat3DLensPreset("kitsune_fox", "3D Kitsune Mask", "🦊", 0xFFFF7043, Face3DMaskType.FOX_MASK, Particle3DFxType.SAKURA_PETALS, "valencia", 0.55f, 0.5f, AiFilterMode.AI_ANIME_TOON, Mesh3DRenderStyle.TRIBAL_ART, LensCategory.MESH_3D, isTrending = true),
        Snapchat3DLensPreset("peacock_royal", "Mayur Peacock 3D", "🦚", 0xFF00BFA5, Face3DMaskType.PEACOCK_PLUME, Particle3DFxType.GOLD_SPARKLES, "clarendon", 0.55f, 0.55f, AiFilterMode.AI_GOLDEN_RELIGHT, Mesh3DRenderStyle.ROYAL_MEHENDI, LensCategory.INDIAN_FEST, isTrending = true),
        Snapchat3DLensPreset("flower_wreath", "Sakura Bloom 3D", "🌺", 0xFFFF80AB, Face3DMaskType.FLOWER_CROWN, Particle3DFxType.SAKURA_PETALS, "aden", 0.7f, 0.45f, AiFilterMode.AI_SKIN_SMOOTH, Mesh3DRenderStyle.NONE, LensCategory.BEAUTY, isTrending = true),
        Snapchat3DLensPreset("kitty_whiskers", "3D Cute Kitty", "🐱", 0xFFFFAB91, Face3DMaskType.CAT_WHISKERS, Particle3DFxType.FLOATING_HEARTS, "rise", 0.65f, 0.4f, AiFilterMode.AI_SKIN_SMOOTH, Mesh3DRenderStyle.NONE, LensCategory.BEAUTY, isTrending = false),
        Snapchat3DLensPreset("samurai_warrior", "3D Samurai AR", "⚔️", 0xFFD50000, Face3DMaskType.SAMURAI_KABUTO, Particle3DFxType.LIGHTNING_ARCS, "xpro2", 0.2f, 0.75f, AiFilterMode.AI_HDR_CLARITY, Mesh3DRenderStyle.VELVET_NOIR, LensCategory.MESH_3D, isTrending = false),
        Snapchat3DLensPreset("retro_shades", "Bollywood Swag", "😎", 0xFFFFD600, Face3DMaskType.SUNGLASSES_RETRO, Particle3DFxType.GOLD_SPARKLES, "kelvin", 0.45f, 0.5f, AiFilterMode.AI_GOLDEN_RELIGHT, Mesh3DRenderStyle.NONE, LensCategory.INDIAN_FEST, isTrending = false),
        Snapchat3DLensPreset("cpm35_film", "CPM35 Pro", "🎞️", 0xFFFFCC80, Face3DMaskType.NONE, Particle3DFxType.NONE, "crema", 0.42f, 0.28f, AiFilterMode.AI_HDR_CLARITY, Mesh3DRenderStyle.NONE, LensCategory.FILM_MOOD, isTrending = false),
        Snapchat3DLensPreset("bw_noir", "Silver Noir 3D", "🖤", 0xFFE0E0E0, Face3DMaskType.NONE, Particle3DFxType.MONSOON_RAIN, "moon", 0.35f, 0.6f, AiFilterMode.AI_PORTRAIT_BOKEH, Mesh3DRenderStyle.NONE, LensCategory.FILM_MOOD, isTrending = false)
    )

    val allCatalogLenses: List<Snapchat3DLensPreset> by lazy {
        val list = ArrayList<Snapchat3DLensPreset>(240)
        list.addAll(heroLenses)

        val regionsAndThemes = listOf(
            // 3D Mesh AR (32)
            Triple("Vortex Wireframe", "🌀", LensCategory.MESH_3D),
            Triple("Mercury Liquid 3D", "🪙", LensCategory.MESH_3D),
            Triple("Titanium Exo-Mesh", "🦾", LensCategory.MESH_3D),
            Triple("Emerald Crystal 3D", "❇️", LensCategory.MESH_3D),
            Triple("Sapphire Facet 3D", "🔷", LensCategory.MESH_3D),
            Triple("Ruby Origami Mask", "🔺", LensCategory.MESH_3D),
            Triple("Amethyst Mesh 3D", "🔮", LensCategory.MESH_3D),
            Triple("Obsidian Armor 3D", "🛡️", LensCategory.MESH_3D),
            Triple("Solar Flare Mesh", "☀️", LensCategory.MESH_3D),
            Triple("Aurora Prism Mesh", "🌌", LensCategory.MESH_3D),
            Triple("Carbon Weave 3D", "🕸️", LensCategory.MESH_3D),
            Triple("Pearl Sculpt 3D", "🤍", LensCategory.MESH_3D),
            Triple("Bronze Warrior 3D", "🏺", LensCategory.MESH_3D),
            Triple("Frost Polygon 3D", "❄️", LensCategory.MESH_3D),
            Triple("Nebula Core 3D", "☄️", LensCategory.MESH_3D),
            Triple("Quantum Matrix 3D", "🧬", LensCategory.MESH_3D),
            Triple("Venetian Masquerade", "🎭", LensCategory.MESH_3D),
            Triple("Celestial Lattice", "✨", LensCategory.MESH_3D),
            Triple("Cobalt Cyber Grid", "⚡", LensCategory.MESH_3D),
            Triple("Chrome Mirror 3D", "🪞", LensCategory.MESH_3D),
            Triple("Magma Cracks 3D", "🌋", LensCategory.MESH_3D),
            Triple("Jade Dragon Mesh", "🐉", LensCategory.MESH_3D),
            Triple("Gold Foil 468", "✨", LensCategory.MESH_3D),
            Triple("Hologram Twin 3D", "🫧", LensCategory.MESH_3D),
            Triple("Starlight Mesh", "🌟", LensCategory.MESH_3D),
            Triple("Arctic Glass 3D", "🧊", LensCategory.MESH_3D),
            Triple("Rose Gold Polygon", "🌷", LensCategory.MESH_3D),
            Triple("Neon Triad 3D", "🔺", LensCategory.MESH_3D),
            Triple("Plasma Geometry", "💠", LensCategory.MESH_3D),
            Triple("Prism Contour 3D", "🌈", LensCategory.MESH_3D),
            Triple("Bionic Scanner", "📡", LensCategory.MESH_3D),
            Triple("Astral Topology", "🪐", LensCategory.MESH_3D),

            // AI Studio (30)
            Triple("AI Porcelain Dolly", "🪽", LensCategory.AI_STUDIO),
            Triple("AI Cinematic Depth", "🎬", LensCategory.AI_STUDIO),
            Triple("AI Sunset Rimlight", "🌇", LensCategory.AI_STUDIO),
            Triple("AI Moonlight Clean", "🌕", LensCategory.AI_STUDIO),
            Triple("AI Manga Ink", "✒️", LensCategory.AI_STUDIO),
            Triple("AI Ultra Sharp 4K", "📷", LensCategory.AI_STUDIO),
            Triple("AI Peach Radiance", "🍑", LensCategory.AI_STUDIO),
            Triple("AI Velvet Portrait", "🖤", LensCategory.AI_STUDIO),
            Triple("AI Neon Cybertoon", "🎮", LensCategory.AI_STUDIO),
            Triple("AI Pastel Dream", "☁️", LensCategory.AI_STUDIO),
            Triple("AI Lowlight Rescue", "🔦", LensCategory.AI_STUDIO),
            Triple("AI Golden Rim Pro", "🏅", LensCategory.AI_STUDIO),
            Triple("AI Soft Mist", "🌫️", LensCategory.AI_STUDIO),
            Triple("AI Fashion Editorial", "👗", LensCategory.AI_STUDIO),
            Triple("AI Magazine Cover", "📰", LensCategory.AI_STUDIO),
            Triple("AI Bokeh Ring", "⭕", LensCategory.AI_STUDIO),
            Triple("AI Clear Eye Spark", "👁️", LensCategory.AI_STUDIO),
            Triple("AI Warm Studio Key", "🔆", LensCategory.AI_STUDIO),
            Triple("AI Cool Runway", "🧊", LensCategory.AI_STUDIO),
            Triple("AI Pop Comic", "💥", LensCategory.AI_STUDIO),
            Triple("AI Night Portrait", "🌃", LensCategory.AI_STUDIO),
            Triple("AI Sunlit Silk", "🌾", LensCategory.AI_STUDIO),
            Triple("AI True Tone HDR", "🎨", LensCategory.AI_STUDIO),
            Triple("AI Bridal Glow", "💐", LensCategory.AI_STUDIO),
            Triple("AI Spotlight Halo", "💫", LensCategory.AI_STUDIO),
            Triple("AI Clean Skin Pro", "🧼", LensCategory.AI_STUDIO),
            Triple("AI Deep Focus", "🔭", LensCategory.AI_STUDIO),
            Triple("AI Vivid HDR+", "🎇", LensCategory.AI_STUDIO),
            Triple("AI Biometric Aura", "🧬", LensCategory.AI_STUDIO),
            Triple("AI Ivory Softbox", "🤍", LensCategory.AI_STUDIO),

            // Beauty AR (32)
            Triple("Rose Petal Glow", "🌹", LensCategory.BEAUTY),
            Triple("Honey Silk Blush", "🍯", LensCategory.BEAUTY),
            Triple("Cherry Lip Dew", "🍒", LensCategory.BEAUTY),
            Triple("Glass Pearl AR", "🫧", LensCategory.BEAUTY),
            Triple("Kawaii Sparkle", "🎀", LensCategory.BEAUTY),
            Triple("Lavender Fairy", "🪻", LensCategory.BEAUTY),
            Triple("Golden Freckles 3D", "✨", LensCategory.BEAUTY),
            Triple("Peach Blossom 3D", "🌸", LensCategory.BEAUTY),
            Triple("Vanilla Cream", "🍦", LensCategory.BEAUTY),
            Triple("Coral Glow Up", "🪸", LensCategory.BEAUTY),
            Triple("Sun-Kissed Halo", "🌞", LensCategory.BEAUTY),
            Triple("Angel Blush 3D", "🤍", LensCategory.BEAUTY),
            Triple("Diamond Shimmer", "💎", LensCategory.BEAUTY),
            Triple("Lotus Satin", "🪷", LensCategory.BEAUTY),
            Triple("Velvet Rose", "🥀", LensCategory.BEAUTY),
            Triple("Starry Eye Dew", "🌟", LensCategory.BEAUTY),
            Triple("Caramel Bronze", "🤎", LensCategory.BEAUTY),
            Triple("Mint Fresh AR", "🌿", LensCategory.BEAUTY),
            Triple("Berry Gloss 3D", "🫐", LensCategory.BEAUTY),
            Triple("Silk Cashmere", "🧣", LensCategory.BEAUTY),
            Triple("Butterfly Kiss 3D", "🦋", LensCategory.BEAUTY),
            Triple("Moonbeam Soft", "🌙", LensCategory.BEAUTY),
            Triple("Strawberry Cream", "🍓", LensCategory.BEAUTY),
            Triple("Champagne Mist", "🥂", LensCategory.BEAUTY),
            Triple("Daisy Crown Glow", "🌼", LensCategory.BEAUTY),
            Triple("Sakura Pink Dew", "🌸", LensCategory.BEAUTY),
            Triple("Cotton Candy AR", "🍬", LensCategory.BEAUTY),
            Triple("Sunbeam Halo", "☀️", LensCategory.BEAUTY),
            Triple("Amethyst Eyelight", "💜", LensCategory.BEAUTY),
            Triple("Pearl Tiara Beauty", "👑", LensCategory.BEAUTY),
            Triple("Glow Filter 2026", "✨", LensCategory.BEAUTY),
            Triple("Silk Filter Max", "🪄", LensCategory.BEAUTY),

            // Indian & Festive AR (36)
            Triple("Diwali Diya 3D", "🪔", LensCategory.INDIAN_FEST),
            Triple("Jaipur Royal 3D", "🏰", LensCategory.INDIAN_FEST),
            Triple("Mumbai Monsoon 3D", "🌧️", LensCategory.INDIAN_FEST),
            Triple("Bhangra Beats AR", "🥁", LensCategory.INDIAN_FEST),
            Triple("Navratri Garba 3D", "💃", LensCategory.INDIAN_FEST),
            Triple("Banaras Gold 3D", "🛕", LensCategory.INDIAN_FEST),
            Triple("Tiranga Pride 3D", "🇮🇳", LensCategory.INDIAN_FEST),
            Triple("Dulhan Shimmer 3D", "👰", LensCategory.INDIAN_FEST),
            Triple("Udaipur Sunset AR", "🌅", LensCategory.INDIAN_FEST),
            Triple("Mehendi Gold Mesh", "🌿", LensCategory.INDIAN_FEST),
            Triple("Goa Beach Vibes 3D", "🌴", LensCategory.INDIAN_FEST),
            Triple("Ladakh Sky 3D", "🏔️", LensCategory.INDIAN_FEST),
            Triple("Kerala Monsoon", "🥥", LensCategory.INDIAN_FEST),
            Triple("Kashmir Saffron 3D", "🌺", LensCategory.INDIAN_FEST),
            Triple("Delhi Street Neon", "🛺", LensCategory.INDIAN_FEST),
            Triple("Pushkar Fair Colors", "🎡", LensCategory.INDIAN_FEST),
            Triple("Rangoli Mandala 3D", "🎨", LensCategory.INDIAN_FEST),
            Triple("Rajasthani Crown 3D", "👑", LensCategory.INDIAN_FEST),
            Triple("Punjabi Turban Swag", "🦁", LensCategory.INDIAN_FEST),
            Triple("South Silk Kanjeevaram", "🥻", LensCategory.INDIAN_FEST),
            Triple("Ganesh Utsav Spark", "🎊", LensCategory.INDIAN_FEST),
            Triple("Eid Crescent 3D", "🌙", LensCategory.INDIAN_FEST),
            Triple("Onam Floral Crown", "🌼", LensCategory.INDIAN_FEST),
            Triple("Durga Puja Glow", "🔱", LensCategory.INDIAN_FEST),
            Triple("Chhath Puja Sun", "☀️", LensCategory.INDIAN_FEST),
            Triple("Pongal Harvest 3D", "🌾", LensCategory.INDIAN_FEST),
            Triple("Himalayan Frost 3D", "❄️", LensCategory.INDIAN_FEST),
            Triple("Bollywood 90s Gold", "🎞️", LensCategory.INDIAN_FEST),
            Triple("Desi Disco King", "🪩", LensCategory.INDIAN_FEST),
            Triple("Marigold Garland 3D", "🏵️", LensCategory.INDIAN_FEST),
            Triple("Shaadi Confetti 3D", "🎉", LensCategory.INDIAN_FEST),
            Triple("Taj Marble Glow", "🕌", LensCategory.INDIAN_FEST),
            Triple("Marine Drive Dusk", "🌊", LensCategory.INDIAN_FEST),
            Triple("Lotus Temple Aura", "🪷", LensCategory.INDIAN_FEST),
            Triple("Shahi Nawab 3D", "👑", LensCategory.INDIAN_FEST),
            Triple("Kumbh Sparkles", "✨", LensCategory.INDIAN_FEST),

            // Cyber & Neon (32)
            Triple("Synthwave 84 3D", "🌆", LensCategory.CYBER_NEON),
            Triple("Tokyo Drift Neon", "🏎️", LensCategory.CYBER_NEON),
            Triple("Matrix Rain 3D", "💚", LensCategory.CYBER_NEON),
            Triple("Cyberpunk V2 3D", "🦾", LensCategory.CYBER_NEON),
            Triple("Laser Plasma 3D", "⚡", LensCategory.CYBER_NEON),
            Triple("Ultraviolet UV", "🟣", LensCategory.CYBER_NEON),
            Triple("ARC Reactor HUD", "🔋", LensCategory.CYBER_NEON),
            Triple("Starfighter Pilot", "🛸", LensCategory.CYBER_NEON),
            Triple("Glitch Phantom 3D", "👾", LensCategory.CYBER_NEON),
            Triple("Neon Samurai 3D", "⚔️", LensCategory.CYBER_NEON),
            Triple("Vaporwave Sunset", "🌴", LensCategory.CYBER_NEON),
            Triple("Quantum Glitch", "💠", LensCategory.CYBER_NEON),
            Triple("Hyperion Visor", "🕶️", LensCategory.CYBER_NEON),
            Triple("Laser Angel 3D", "😇", LensCategory.CYBER_NEON),
            Triple("Crimson Demon 3D", "😈", LensCategory.CYBER_NEON),
            Triple("Electric Orchid", "🌺", LensCategory.CYBER_NEON),
            Triple("Neon Butterfly 3D", "🦋", LensCategory.CYBER_NEON),
            Triple("Orbital Satellite", "🛰️", LensCategory.CYBER_NEON),
            Triple("Photon Shield 3D", "🛡️", LensCategory.CYBER_NEON),
            Triple("Laser Kitty 3D", "🐱", LensCategory.CYBER_NEON),
            Triple("Cyber Bunny 3D", "🐰", LensCategory.CYBER_NEON),
            Triple("Overdrive Blue", "🌀", LensCategory.CYBER_NEON),
            Triple("Volt Storm 3D", "⛈️", LensCategory.CYBER_NEON),
            Triple("Disco Laser Ball", "🪩", LensCategory.CYBER_NEON),
            Triple("Galactic Explorer", "🪐", LensCategory.CYBER_NEON),
            Triple("Mecha Suit HUD", "🤖", LensCategory.CYBER_NEON),
            Triple("Chrome Visor X", "🕶️", LensCategory.CYBER_NEON),
            Triple("RGB Gamer Pro", "🎮", LensCategory.CYBER_NEON),
            Triple("Radioactive Glow", "☢️", LensCategory.CYBER_NEON),
            Triple("Deep Space Zero", "🌌", LensCategory.CYBER_NEON),
            Triple("Cyber Fox AR", "🦊", LensCategory.CYBER_NEON),
            Triple("Neon Crown Pro", "👑", LensCategory.CYBER_NEON),

            // Film, Mood & Fun AR (36)
            Triple("Kodak Portra 400", "🎞️", LensCategory.FILM_MOOD),
            Triple("Fuji Velvia 50", "📷", LensCategory.FILM_MOOD),
            Triple("Cine Teal Orange", "🎬", LensCategory.FILM_MOOD),
            Triple("8mm Vintage Reel", "📽️", LensCategory.FILM_MOOD),
            Triple("Disposable Cam 98", "📸", LensCategory.FILM_MOOD),
            Triple("Polaroid Sun", "🖼️", LensCategory.FILM_MOOD),
            Triple("Sepia Heritage", "📜", LensCategory.FILM_MOOD),
            Triple("Midnight Blues", "🌃", LensCategory.FILM_MOOD),
            Triple("Tokyo Rain Noir", "☔", LensCategory.FILM_MOOD),
            Triple("Parisian Cafe", "🥐", LensCategory.FILM_MOOD),
            Triple("Autumn Maple 3D", "🍁", LensCategory.FILM_MOOD),
            Triple("Winter Snowfall", "❄️", LensCategory.FILM_MOOD),
            Triple("Spring Meadow", "🌼", LensCategory.FILM_MOOD),
            Triple("Espresso Dark", "☕", LensCategory.FILM_MOOD),
            Triple("Analog Grain Pro", "📻", LensCategory.FILM_MOOD),
            Triple("Dramatic Ink", "🖋️", LensCategory.FILM_MOOD),
            Triple("Warm Kodak Gold", "🌅", LensCategory.FILM_MOOD),
            Triple("VHS 1995 Tracking", "📼", LensCategory.FILM_MOOD),
            Triple("Pastel Polaroid", "🎨", LensCategory.FILM_MOOD),
            Triple("Nordic Mist", "🌫️", LensCategory.FILM_MOOD),
            Triple("Emerald Forest", "🌲", LensCategory.FILM_MOOD),
            Triple("Ocean Breeze", "🌊", LensCategory.FILM_MOOD),
            Triple("Desert Mirage", "🏜️", LensCategory.FILM_MOOD),
            Triple("Starry Night AR", "🌠", LensCategory.FILM_MOOD),
            Triple("Cozy Fireplace", "🔥", LensCategory.FILM_MOOD),
            Triple("Golden Polar", "🐻‍❄️", LensCategory.FILM_MOOD),
            Triple("3D Happy Puppy", "🐶", LensCategory.TRENDING),
            Triple("3D Party Bunny", "🐰", LensCategory.TRENDING),
            Triple("3D Fire Crown", "👑", LensCategory.TRENDING),
            Triple("3D Love Hearts", "💖", LensCategory.TRENDING),
            Triple("3D Angel Glow", "👼", LensCategory.TRENDING),
            Triple("3D Sparkle Queen", "👸", LensCategory.TRENDING),
            Triple("3D Boss Shades", "🕶️", LensCategory.TRENDING),
            Triple("3D Dreamcatcher", "🕸️", LensCategory.TRENDING),
            Triple("3D Royal Peacock", "🦚", LensCategory.TRENDING),
            Triple("3D Rainbows AR", "🌈", LensCategory.TRENDING)
        )

        val colorCycles = listOf(
            "clarendon", "juno", "lark", "kelvin", "valencia", "aden",
            "perpetua", "crema", "ludwig", "xpro2", "hudson", "reyes",
            "slumber", "hefe", "lofi", "moon", "inkwell", "willow"
        )
        val paletteCycles = listOf(
            0xFF00E5FFL, 0xFFFFD54FL, 0xFFFF4081L, 0xFF7C4DFFL, 0xFF00E676L,
            0xFFFF6D00L, 0xFF40C4FFL, 0xFFE040FBL, 0xFFFF1744L, 0xFFFFAB40L,
            0xFF64FFDAL, 0xFFB388FFL
        )
        val masksByCat = mapOf(
            LensCategory.MESH_3D to listOf(
                Face3DMaskType.NONE, Face3DMaskType.CYBER_ANIME_MASK, Face3DMaskType.GOLDEN_CROWN,
                Face3DMaskType.DIAMOND_TIARA, Face3DMaskType.SAMURAI_KABUTO, Face3DMaskType.FOX_MASK
            ),
            LensCategory.AI_STUDIO to listOf(
                Face3DMaskType.NONE, Face3DMaskType.ANIME_BLUSH_HEARTS, Face3DMaskType.NONE,
                Face3DMaskType.FLOWER_CROWN, Face3DMaskType.NONE
            ),
            LensCategory.BEAUTY to listOf(
                Face3DMaskType.NONE, Face3DMaskType.ANIME_BLUSH_HEARTS, Face3DMaskType.FLOWER_CROWN,
                Face3DMaskType.BUTTERFLY_HALO, Face3DMaskType.DIAMOND_TIARA, Face3DMaskType.CAT_WHISKERS
            ),
            LensCategory.INDIAN_FEST to listOf(
                Face3DMaskType.HOLI_AURA, Face3DMaskType.MAHARAJ_PAGDI, Face3DMaskType.GOLDEN_CROWN,
                Face3DMaskType.PEACOCK_PLUME, Face3DMaskType.FLOWER_CROWN, Face3DMaskType.SUNGLASSES_RETRO
            ),
            LensCategory.CYBER_NEON to listOf(
                Face3DMaskType.NEON_VISOR, Face3DMaskType.CYBER_ANIME_MASK, Face3DMaskType.LASER_EYES,
                Face3DMaskType.ASTRONAUT_HUD, Face3DMaskType.DEVIL_HORNS, Face3DMaskType.FIRE_EYES
            ),
            LensCategory.FILM_MOOD to listOf(
                Face3DMaskType.NONE, Face3DMaskType.SUNGLASSES_RETRO, Face3DMaskType.FLOWER_CROWN,
                Face3DMaskType.NONE
            ),
            LensCategory.TRENDING to listOf(
                Face3DMaskType.PUPPY_EARS, Face3DMaskType.BUNNY_EARS, Face3DMaskType.GOLDEN_CROWN,
                Face3DMaskType.ANGEL_HALO, Face3DMaskType.SUNGLASSES_RETRO, Face3DMaskType.PEACOCK_PLUME
            )
        )
        val particlesByCat = mapOf(
            LensCategory.MESH_3D to listOf(Particle3DFxType.CYBER_SCANLINES, Particle3DFxType.RGB_PRISM_GLOW, Particle3DFxType.GOLD_SPARKLES, Particle3DFxType.NONE),
            LensCategory.AI_STUDIO to listOf(Particle3DFxType.NONE, Particle3DFxType.FIREFLIES, Particle3DFxType.GOLD_SPARKLES, Particle3DFxType.NONE),
            LensCategory.BEAUTY to listOf(Particle3DFxType.GOLD_SPARKLES, Particle3DFxType.SAKURA_PETALS, Particle3DFxType.FLOATING_HEARTS, Particle3DFxType.NONE),
            LensCategory.INDIAN_FEST to listOf(Particle3DFxType.FESTIVAL_CONFETTI, Particle3DFxType.DIYA_SPARKS, Particle3DFxType.GOLD_SPARKLES, Particle3DFxType.MONSOON_RAIN),
            LensCategory.CYBER_NEON to listOf(Particle3DFxType.NEON_RAIN, Particle3DFxType.LIGHTNING_ARCS, Particle3DFxType.STARFIELD_WARP, Particle3DFxType.CYBER_SCANLINES),
            LensCategory.FILM_MOOD to listOf(Particle3DFxType.NONE, Particle3DFxType.SNOWFALL, Particle3DFxType.MONSOON_RAIN, Particle3DFxType.FIREFLIES),
            LensCategory.TRENDING to listOf(Particle3DFxType.FLOATING_HEARTS, Particle3DFxType.FESTIVAL_CONFETTI, Particle3DFxType.GOLD_SPARKLES, Particle3DFxType.RGB_PRISM_GLOW)
        )
        val meshStyles = Mesh3DRenderStyle.entries.filter { it != Mesh3DRenderStyle.NONE }
        val aiStudioModes = listOf(
            AiFilterMode.AI_SKIN_SMOOTH, AiFilterMode.AI_PORTRAIT_BOKEH, AiFilterMode.AI_GOLDEN_RELIGHT,
            AiFilterMode.AI_ANIME_TOON, AiFilterMode.AI_NIGHT_VISION, AiFilterMode.AI_HDR_CLARITY, AiFilterMode.AI_CYBER_SCAN
        )

        regionsAndThemes.forEachIndexed { idx, (name, emoji, cat) ->
            val slug = name.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_')
            val id = "curated_${idx + 1}_$slug"
            val accent = paletteCycles[idx % paletteCycles.size]
            val colorPreset = if (cat == LensCategory.FILM_MOOD && idx % 5 == 0) "moon" else colorCycles[idx % colorCycles.size]
            val masks = masksByCat[cat] ?: listOf(Face3DMaskType.NONE)
            val mask = masks[idx % masks.size]
            val particles = particlesByCat[cat] ?: listOf(Particle3DFxType.NONE)
            val particle = particles[(idx / 2) % particles.size]
            val mesh = when (cat) {
                LensCategory.MESH_3D -> meshStyles[idx % meshStyles.size]
                LensCategory.CYBER_NEON -> if (idx % 2 == 0) Mesh3DRenderStyle.NEON_CONTOUR else Mesh3DRenderStyle.CYBER_TERMINATOR
                LensCategory.INDIAN_FEST -> if (idx % 3 == 0) Mesh3DRenderStyle.ROYAL_MEHENDI else if (idx % 3 == 1) Mesh3DRenderStyle.TRIBAL_ART else Mesh3DRenderStyle.NONE
                else -> Mesh3DRenderStyle.NONE
            }
            val aiMode = when (cat) {
                LensCategory.AI_STUDIO -> aiStudioModes[idx % aiStudioModes.size]
                LensCategory.BEAUTY -> if (idx % 3 == 0) AiFilterMode.AI_PORTRAIT_BOKEH else AiFilterMode.AI_SKIN_SMOOTH
                LensCategory.MESH_3D -> if (idx % 2 == 0) AiFilterMode.AI_CYBER_SCAN else AiFilterMode.AI_GOLDEN_RELIGHT
                LensCategory.INDIAN_FEST -> if (idx % 2 == 0) AiFilterMode.AI_HDR_CLARITY else AiFilterMode.AI_GOLDEN_RELIGHT
                LensCategory.CYBER_NEON -> AiFilterMode.AI_CYBER_SCAN
                LensCategory.FILM_MOOD -> if (idx % 2 == 0) AiFilterMode.AI_PORTRAIT_BOKEH else AiFilterMode.AI_HDR_CLARITY
                else -> AiFilterMode.AI_SKIN_SMOOTH
            }
            val beauty = when (cat) {
                LensCategory.BEAUTY -> 0.65f + (idx % 4) * 0.08f
                LensCategory.AI_STUDIO -> 0.45f + (idx % 3) * 0.12f
                else -> 0.25f + (idx % 4) * 0.08f
            }
            val depthGlow = 0.35f + (idx % 5) * 0.10f

            list.add(
                Snapchat3DLensPreset(
                    id = id,
                    name = name,
                    emoji = emoji,
                    accentColorHex = accent,
                    maskType = mask,
                    particleFx = particle,
                    colorPresetId = colorPreset,
                    beautySmooth = beauty.coerceIn(0f, 1f),
                    depthGlow = depthGlow.coerceIn(0f, 1f),
                    aiMode = aiMode,
                    meshStyle = mesh,
                    category = cat,
                    isTrending = cat == LensCategory.TRENDING || idx % 9 == 0,
                    isCustom = false
                )
            )
        }
        list
    }
}

/**
 * Applies AI computational filter effects (Beauty Skin Smooth, Portrait Depth Bokeh,
 * Studio Relight, Night Vision HDR, Anime Cel Boost, HDR Clarity) to an offscreen Bitmap
 * so saved Camera & DM photos match the live AR preview.
 */
object AiBitmapFilterProcessor {

    fun applyAiModeAndMeshToCanvas(
        src: Bitmap,
        lens: Snapchat3DLensPreset,
        faces: List<NormalizedFace3D>
    ): Bitmap {
        val out = src.copy(Bitmap.Config.ARGB_8888, true) ?: return src
        val canvas = Canvas(out)
        val w = out.width.toFloat()
        val h = out.height.toFloat()

        // 1. AI computational tone & softening pass
        when (lens.aiMode) {
            AiFilterMode.AI_SKIN_SMOOTH -> {
                // Soft skin luminosity lift without washing out sharpness
                val overlay = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    colorMatrixOnly(brightness = 0.06f, contrast = 0.96f, sat = 1.08f)?.let { colorFilter = it }
                    alpha = (48 + (lens.beautySmooth * 65f).toInt()).coerceIn(30, 120)
                }
                val scaled = Bitmap.createScaledBitmap(src, (src.width / 8).coerceAtLeast(16), (src.height / 8).coerceAtLeast(16), true)
                val soft = Bitmap.createScaledBitmap(scaled, src.width, src.height, true)
                canvas.drawBitmap(soft, 0f, 0f, overlay)
                if (scaled != soft) scaled.recycle()
                soft.recycle()
            }
            AiFilterMode.AI_PORTRAIT_BOKEH -> {
                val blurredSmall = Bitmap.createScaledBitmap(src, (src.width / 10).coerceAtLeast(12), (src.height / 10).coerceAtLeast(12), true)
                val blurred = Bitmap.createScaledBitmap(blurredSmall, src.width, src.height, true)
                val bokehBmp = out.copy(Bitmap.Config.ARGB_8888, true)
                val bokehCanvas = Canvas(bokehBmp)
                val dimPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = 155 }
                bokehCanvas.drawBitmap(blurred, 0f, 0f, dimPaint)

                // Restore crisp foreground subject over face(s) or center portrait zone
                val focusPaint = Paint(Paint.ANTI_ALIAS_FLAG)
                val targetFace = faces.firstOrNull()
                val fx = (targetFace?.centerX ?: 0.5f) * w
                val fy = (targetFace?.centerY ?: 0.45f) * h
                val fr = ((targetFace?.width ?: 0.42f) * w * 1.15f).coerceAtLeast(w * 0.28f)
                val clipPath = Path().apply {
                    addOval(fx - fr, fy - fr * 1.25f, fx + fr, fy + fr * 1.55f, Path.Direction.CW)
                }
                canvas.drawBitmap(blurred, 0f, 0f, Paint(Paint.ANTI_ALIAS_FLAG).apply { alpha = 110 })
                canvas.save()
                canvas.clipPath(clipPath)
                canvas.drawBitmap(src, 0f, 0f, focusPaint)
                canvas.restore()
                blurredSmall.recycle()
                blurred.recycle()
                bokehBmp.recycle()
            }
            AiFilterMode.AI_GOLDEN_RELIGHT -> {
                val targetFace = faces.firstOrNull()
                val fx = (targetFace?.centerX ?: 0.5f) * w
                val fy = (targetFace?.centerY ?: 0.42f) * h
                val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = RadialGradient(
                        fx + w * 0.14f,
                        fy - h * 0.12f,
                        w * 0.72f,
                        intArrayOf(
                            AndroidColor.argb(95, 255, 213, 128),
                            AndroidColor.argb(40, 255, 167, 38),
                            AndroidColor.TRANSPARENT
                        ),
                        floatArrayOf(0f, 0.55f, 1f),
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, w, h, rim)
            }
            AiFilterMode.AI_NIGHT_VISION -> {
                val nightMat = ColorMatrix(
                    floatArrayOf(
                        1.18f, 0f, 0f, 0f, 22f,
                        0f, 1.22f, 0f, 0f, 26f,
                        0f, 0f, 1.25f, 0f, 30f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(nightMat)
                }
                canvas.drawBitmap(src, 0f, 0f, p)
            }
            AiFilterMode.AI_ANIME_TOON -> {
                val toonMat = ColorMatrix(
                    floatArrayOf(
                        1.26f, -0.06f, -0.06f, 0f, 10f,
                        -0.06f, 1.26f, -0.06f, 0f, 10f,
                        -0.06f, -0.06f, 1.30f, 0f, 14f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(toonMat)
                }
                canvas.drawBitmap(src, 0f, 0f, p)
            }
            AiFilterMode.AI_HDR_CLARITY -> {
                val hdrMat = ColorMatrix(
                    floatArrayOf(
                        1.16f, 0f, 0f, 0f, -10f,
                        0f, 1.16f, 0f, 0f, -10f,
                        0f, 0f, 1.16f, 0f, -10f,
                        0f, 0f, 0f, 1f, 0f
                    )
                )
                val p = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    colorFilter = ColorMatrixColorFilter(hdrMat)
                }
                canvas.drawBitmap(src, 0f, 0f, p)
            }
            AiFilterMode.AI_CYBER_SCAN -> {
                val scanPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    shader = LinearGradient(
                        0f, 0f, 0f, h,
                        intArrayOf(
                            AndroidColor.argb(38, 0, 229, 255),
                            AndroidColor.argb(18, 124, 77, 255),
                            AndroidColor.argb(38, 0, 229, 255)
                        ),
                        null,
                        Shader.TileMode.CLAMP
                    )
                }
                canvas.drawRect(0f, 0f, w, h, scanPaint)
            }
            AiFilterMode.NONE -> Unit
        }

        // 2. Render 468-pt 3D Mesh if active on face(s)
        if (lens.meshStyle != Mesh3DRenderStyle.NONE) {
            val accentArgb = (lens.accentColorHex and 0xFFFFFFFFL).toInt()
            faces.forEach { face ->
                drawStatic3DMeshOnCanvas(canvas, lens.meshStyle, face, w, h, accentArgb)
            }
        }
        return out
    }

    private fun colorMatrixOnly(brightness: Float, contrast: Float, sat: Float): ColorMatrixColorFilter? {
        val m = ColorMatrix().apply { setSaturation(sat) }
        val offset = brightness * 255f
        m.postConcat(
            ColorMatrix(
                floatArrayOf(
                    contrast, 0f, 0f, 0f, offset,
                    0f, contrast, 0f, 0f, offset,
                    0f, 0f, contrast, 0f, offset,
                    0f, 0f, 0f, 1f, 0f
                )
            )
        )
        return ColorMatrixColorFilter(m)
    }

    fun drawStatic3DMeshOnCanvas(
        canvas: Canvas,
        style: Mesh3DRenderStyle,
        face: NormalizedFace3D,
        w: Float,
        h: Float,
        accentArgb: Int
    ) {
        val pts = face.meshPoints
        val tris = face.meshTriangles
        if (pts.isEmpty() || tris.isEmpty()) {
            // Clean 3D oval contour fallback when points aren't populated (e.g. far-field portrait)
            val stroke = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                this.style = Paint.Style.STROKE
                strokeWidth = (face.width * w * 0.015f).coerceIn(2f, 6f)
                color = accentArgb
                alpha = 185
            }
            val cx = face.centerX * w
            val cy = face.centerY * h
            val rx = face.width * w * 0.45f
            val ry = face.height * h * 0.48f
            canvas.save()
            canvas.rotate(face.rollDeg, cx, cy)
            canvas.drawOval(cx - rx, cy - ry, cx + rx, cy + ry, stroke)
            canvas.restore()
            return
        }

        val wirePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.STROKE
            strokeWidth = (face.width * w * 0.0045f).coerceIn(1.2f, 3.2f)
            color = when (style) {
                Mesh3DRenderStyle.LIQUID_GOLD, Mesh3DRenderStyle.ROYAL_MEHENDI -> AndroidColor.rgb(255, 213, 79)
                Mesh3DRenderStyle.LAVA_MAGMA -> AndroidColor.rgb(255, 87, 34)
                Mesh3DRenderStyle.ICE_CRYSTAL -> AndroidColor.rgb(129, 212, 250)
                Mesh3DRenderStyle.CYBER_TERMINATOR -> AndroidColor.rgb(255, 23, 68)
                else -> accentArgb
            }
            alpha = 195
        }
        val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.style = Paint.Style.FILL
        }

        val path = Path()
        tris.forEachIndexed { i, tri ->
            if (tri.a < pts.size && tri.b < pts.size && tri.c < pts.size) {
                val p1 = pts[tri.a]
                val p2 = pts[tri.b]
                val p3 = pts[tri.c]
                path.reset()
                path.moveTo(p1.x * w, p1.y * h)
                path.lineTo(p2.x * w, p2.y * h)
                path.lineTo(p3.x * w, p3.y * h)
                path.close()
                if (style == Mesh3DRenderStyle.LIQUID_GOLD || style == Mesh3DRenderStyle.CHROMATIC_DIAMOND || style == Mesh3DRenderStyle.VELVET_NOIR || style == Mesh3DRenderStyle.PRISM_GLASS) {
                    val shade = ((1f - (p1.z + p2.z + p3.z) * 1.4f)).coerceIn(0.2f, 1.0f)
                    fillPaint.color = when (style) {
                        Mesh3DRenderStyle.LIQUID_GOLD -> AndroidColor.argb((75 * shade).toInt(), 255, 193, 7)
                        Mesh3DRenderStyle.CHROMATIC_DIAMOND -> if (i % 2 == 0) AndroidColor.argb((65 * shade).toInt(), 0, 229, 255) else AndroidColor.argb((65 * shade).toInt(), 224, 64, 251)
                        Mesh3DRenderStyle.VELVET_NOIR -> AndroidColor.argb((85 * shade).toInt(), 28, 28, 36)
                        else -> AndroidColor.argb((52 * shade).toInt(), 255, 255, 255)
                    }
                    canvas.drawPath(path, fillPaint)
                }
                if (style != Mesh3DRenderStyle.NEON_CONTOUR || i % 2 == 0) {
                    canvas.drawPath(path, wirePaint)
                }
            }
        }
    }
}

/**
 * Helper used in tests & analytics to verify theme/color diversity without Android Context.
 */
fun Color.withLuminanceFactor(factor: Float): Color = Color(
    red = (red * factor).coerceIn(0f, 1f),
    green = (green * factor).coerceIn(0f, 1f),
    blue = (blue * factor).coerceIn(0f, 1f),
    alpha = alpha
)
