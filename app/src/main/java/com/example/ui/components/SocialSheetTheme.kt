package com.example.ui.components

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

@Immutable
data class SocialSheetPalette(
    val isDark: Boolean,
    val sheetContainer: Color,
    val fieldSurface: Color,
    val chipUnselected: Color,
    val chipSelectedFill: Color,
    val chipSelectedText: Color,
    val primaryText: Color,
    val secondaryText: Color,
    val grabber: Color,
    val hairline: Color
)

@Composable
fun rememberSocialSheetPalette(): SocialSheetPalette {
    val isDark = MaterialTheme.colorScheme.background.luminance() < 0.5f
    return if (isDark) {
        SocialSheetPalette(
            isDark = true,
            sheetContainer = Color(0xFF212226),
            fieldSurface = Color(0xFF2C2D31),
            chipUnselected = Color(0xFF2C2D31),
            chipSelectedFill = Color(0xFFFFFFFF),
            chipSelectedText = Color(0xFF111111),
            primaryText = Color(0xFFFFFFFF),
            secondaryText = Color(0xFF9EA2AB),
            grabber = Color(0xFF8A8B8F),
            hairline = Color(0xFFFFFFFF).copy(alpha = 0.08f)
        )
    } else {
        SocialSheetPalette(
            isDark = false,
            sheetContainer = Color(0xFFFFFFFF),
            fieldSurface = Color(0xFFEFEFF1),
            chipUnselected = Color(0xFFEFEFF1),
            chipSelectedFill = Color(0xFF111111),
            chipSelectedText = Color(0xFFFFFFFF),
            primaryText = Color(0xFF111111),
            secondaryText = Color(0xFF6B6F76),
            grabber = Color(0xFF8A8B8F),
            hairline = Color(0xFF000000).copy(alpha = 0.08f)
        )
    }
}
