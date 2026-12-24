package com.example.ui.theme

import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

// Social India Signature Brand Colors (iOS Obsidian Glass Edition)
val BrandPrimary = Color(0xFFFF2D5F)       // Vibrant crimson-rose accent
val BrandPrimaryDark = Color(0xFFD91C4B)   // Deeper press state
val BrandSecondary = Color(0xFFFF9F0A)     // Warm iOS saffron-amber accent
val BrandTertiary = Color(0xFF5E5CE6)      // iOS indigo accent

val BrandGradient = Brush.horizontalGradient(
    listOf(BrandPrimary, BrandSecondary)
)

val BrandStoryGradient = Brush.linearGradient(
    listOf(
        Color(0xFFFF9F0A), // Saffron
        Color(0xFFFF2D5F), // Crimson-rose
        Color(0xFF5E5CE6)  // Indigo
    )
)

// Semantic & Status Colors (iOS Human Interface aligned)
val SuccessGreen = Color(0xFF30D158)
val WarningAmber = Color(0xFFFFD60A)
val ErrorRed = Color(0xFFFF453A)
val VerifiedBlue = Color(0xFF0A84FF)
val GoldBadge = Color(0xFFFFD60A)

// Dark Theme Surfaces (Sleek iOS Obsidian Glass)
val DarkBackground = Color(0xFF09090D)
val DarkSurface = Color(0xFF14141B)
val DarkSurfaceVariant = Color(0xFF1E1E28)
val DarkSurfaceBorder = Color(0xFF2C2C38)
val DarkOnBackground = Color(0xFFF5F5F7)
val DarkOnSurface = Color(0xFFF5F5F7)
val DarkOnSurfaceVariant = Color(0xFF9898A6)

// Light Theme Surfaces (Crisp iOS off-white grouped system)
val LightBackground = Color(0xFFF5F5F7)
val LightSurface = Color(0xFFFFFFFF)
val LightSurfaceVariant = Color(0xFFECECF1)
val LightSurfaceBorder = Color(0xFFDDDDE4)
val LightOnBackground = Color(0xFF111114)
val LightOnSurface = Color(0xFF111114)
val LightOnSurfaceVariant = Color(0xFF6E6E78)

// Social India Follow & Action Blues (iOS System Blue)
val SocialIndiaBlue = Color(0xFF0A84FF)
val SocialIndiaBlueDark = Color(0xFF0066CC)
val SocialIndiaBlueLight = Color(0xFFE5F2FF)

// Backward compatibility tokens
val Purple80 = Color(0xFFD0BCFF)
val PurpleGrey80 = Color(0xFFCCC2DC)
val Pink80 = Color(0xFFEFB8C8)
val Purple40 = Color(0xFF6650a4)
val PurpleGrey40 = Color(0xFF625b71)
val Pink40 = Color(0xFF7D5260)
