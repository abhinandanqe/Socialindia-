package com.example.ui.components

import android.os.Build
import androidx.compose.animation.core.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import com.example.utils.bounceClick
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Advanced Liquid Glass Design System
 * Inspired by VisionOS liquid acrylic and futuristic water refraction physics.
 * Features:
 * - Multi-layer refractive transparency (Caustic water depth + specular surface highlights)
 * - Living organic water mesh background (Aurora liquid light bleeding through glass)
 * - Specular prism borders with chromatic dispersion (White frost top-left -> Deep acrylic bottom-right)
 * - Ultra-smooth 60/120 FPS hardware-accelerated rendering
 */

object LiquidGlassDefaults {
    // Translucent Liquid Colors
    val LiquidDark = Color(0x2412121A)
    val LiquidDeepDark = Color(0x380D0E15)
    val LiquidLight = Color(0x28FFFFFF)
    val LiquidFrost = Color(0x40FFFFFF)
    
    // Prismatic chromatic edge highlights
    val SpecularEdgeDark = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.45f),  // Top-left glint
            Color.White.copy(alpha = 0.12f),  // Mid refraction
            Color(0xFF8A2BE2).copy(alpha = 0.20f), // Chromatic violet dispersion
            Color.White.copy(alpha = 0.05f)   // Bottom-right shadow rim
        ),
        start = Offset.Zero,
        end = Offset.Infinite
    )
    
    val SpecularEdgeLight = Brush.linearGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.92f),
            Color(0xFFE5E7EB).copy(alpha = 0.85f),
            Color(0xFFDCE1EC).copy(alpha = 0.72f)
        ),
        start = Offset.Zero,
        end = Offset.Infinite
    )

    val TopHeaderBgDark = Brush.verticalGradient(
        colors = listOf(Color(0xF209090D), Color(0xE009090D), Color(0xCC09090D))
    )
    val TopHeaderBgLight = Brush.verticalGradient(
        colors = listOf(Color(0xF5F5F5F7), Color(0xE6F5F5F7), Color(0xCCF5F5F7))
    )
    val TopHeaderLineDark = Brush.horizontalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.04f),
            Color.White.copy(alpha = 0.16f),
            Color.White.copy(alpha = 0.04f)
        )
    )
    val TopHeaderLineLight = Brush.horizontalGradient(
        colors = listOf(
            Color.Black.copy(alpha = 0.03f),
            Color.Black.copy(alpha = 0.11f),
            Color.Black.copy(alpha = 0.03f)
        )
    )
    val DockBgDark = Brush.verticalGradient(
        colors = listOf(Color(0xB814141B), Color(0xD914141B), Color(0xF214141B))
    )
    val DockBgLight = Brush.verticalGradient(
        colors = listOf(Color(0xC7FFFFFF), Color(0xE0FFFFFF), Color(0xF5FFFFFF))
    )
    val DockTopLineDark = Brush.horizontalGradient(
        colors = listOf(
            Color.White.copy(alpha = 0.06f),
            Color.White.copy(alpha = 0.24f),
            Color.White.copy(alpha = 0.06f)
        )
    )
    val DockTopLineLight = Brush.horizontalGradient(
        colors = listOf(
            Color.Black.copy(alpha = 0.03f),
            Color.Black.copy(alpha = 0.10f),
            Color.Black.copy(alpha = 0.03f)
        )
    )
}

/**
 * Modifier extension to apply clean iOS-style frosted glass surface styling to any Composable.
 */
fun Modifier.liquidGlass(
    shape: Shape = RoundedCornerShape(20.dp),
    tint: Color? = null,
    borderWidth: Dp = 1.dp,
    borderBrush: Brush? = null,
    isDark: Boolean = true,
    sheenAlpha: Float = 0.20f,
    hasGlint: Boolean = true
): Modifier = this
    .clip(shape)
    .drawBehind {
        val baseTint = tint ?: if (isDark) {
            Color(0xD915161F)
        } else {
            Color(0xE8FFFFFF)
        }
        drawRect(color = baseTint)
        if (hasGlint) {
            drawRect(
                brush = Brush.verticalGradient(
                    colors = listOf(
                        Color.White.copy(alpha = if (isDark) sheenAlpha * 0.45f else sheenAlpha * 0.85f),
                        Color.Transparent
                    ),
                    startY = 0f,
                    endY = size.height * 0.55f
                )
            )
        }
    }
    .border(
        width = borderWidth,
        brush = borderBrush ?: if (isDark) LiquidGlassDefaults.SpecularEdgeDark else LiquidGlassDefaults.SpecularEdgeLight,
        shape = shape
    )

/**
 * Clean, zero-overdraw background container.
 * Eliminates continuous infiniteTransition Canvas redraws to guarantee 60/90/120 FPS scrolling
 * and a pure, consistent white theme in Light Mode.
 */
@Composable
fun LiquidMeshBackground(
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
    content: @Composable BoxScope.() -> Unit
) {
    val baseBgColor = if (isDark) Color(0xFF09090D) else Color(0xFFF5F5F7)

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(baseBgColor)
    ) {
        content()
    }
}

/**
 * Liquid Glass Card Container with water reflection depth.
 */
@Composable
fun LiquidGlassCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(22.dp),
    tint: Color? = null,
    borderWidth: Dp = 1.2.dp,
    borderBrush: Brush? = null,
    isDark: Boolean = isSystemInDarkTheme(),
    onClick: (() -> Unit)? = null,
    content: @Composable BoxScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressScale by animateFloatAsState(
        targetValue = if (isPressed && onClick != null) 0.985f else 1f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 400f),
        label = "LiquidCardPress"
    )

    Box(
        modifier = modifier
            .scale(pressScale)
            .liquidGlass(
                shape = shape,
                tint = tint,
                borderWidth = borderWidth,
                borderBrush = borderBrush,
                isDark = isDark,
                sheenAlpha = if (isPressed) 0.32f else 0.20f
            )
            .then(
                if (onClick != null) {
                    Modifier
                        .bounceClick()
                        .clickable(
                            interactionSource = interactionSource,
                            indication = null,
                            onClick = onClick
                        )
                } else Modifier
            ),
        content = content
    )
}

/**
 * Liquid Glass Pill Action Button (like, comment, share, or follow pills).
 */
@Composable
fun LiquidGlassPillButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(100.dp),
    tint: Color? = null,
    borderWidth: Dp = 1.dp,
    isDark: Boolean = isSystemInDarkTheme(),
    content: @Composable RowScope.() -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (isPressed) 0.95f else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 500f),
        label = "PillScale"
    )

    Row(
        modifier = modifier
            .scale(scale)
            .liquidGlass(
                shape = shape,
                tint = tint ?: if (isDark) Color(0x33181824) else Color(0x35FFFFFF),
                borderWidth = borderWidth,
                isDark = isDark,
                sheenAlpha = if (isPressed) 0.40f else 0.25f
            )
            .bounceClick()
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                onClick = onClick
            )
            .padding(horizontal = 12.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
        content = content
    )
}

/**
 * Liquid Glass Top Navigation Header with water refraction line.
 */
@Composable
fun LiquidGlassTopHeader(
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                drawRect(brush = if (isDark) LiquidGlassDefaults.TopHeaderBgDark else LiquidGlassDefaults.TopHeaderBgLight)
                drawLine(
                    brush = if (isDark) LiquidGlassDefaults.TopHeaderLineDark else LiquidGlassDefaults.TopHeaderLineLight,
                    start = Offset(0f, size.height),
                    end = Offset(size.width, size.height),
                    strokeWidth = 0.5.dp.toPx()
                )
            }
            .statusBarsPadding(),
        content = content
    )
}

/**
 * Floating Watercolor Liquid-Glass Pill Dock (Bottom Navigation Bar)
 * Matches modern Instagram floating capsule proportions with soft multi-tone watercolor
 * glass dispersion spreading inside and underneath the translucent pill.
 */
@Composable
fun LiquidGlassDock(
    modifier: Modifier = Modifier,
    isDark: Boolean = isSystemInDarkTheme(),
    fadeColor: Color = MaterialTheme.colorScheme.background,
    content: @Composable ColumnScope.() -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val isLowRam = remember(context) { com.example.utils.DevicePerformanceManager.isConstrained(context) }
    val pillShape = RoundedCornerShape(30.dp)
    val baseGlass = if (isDark) {
        if (isLowRam) Color(0xF014141B) else Color(0xD914141B)
    } else {
        if (isLowRam) Color(0xF5FFFFFF) else Color(0xDEFFFFFF)
    }
    val iosRim = Brush.horizontalGradient(
        listOf(
            if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.06f),
            if (isDark) Color(0xFF0A84FF).copy(alpha = 0.24f) else Color.Black.copy(alpha = 0.10f),
            if (isDark) Color.White.copy(alpha = 0.14f) else Color.Black.copy(alpha = 0.06f)
        )
    )

    Box(
        modifier = modifier
            .fillMaxWidth()
            .drawBehind {
                val fadeHeightPx = 22.dp.toPx().coerceAtMost(size.height * 0.42f)
                val fadeStop = (fadeHeightPx / size.height.coerceAtLeast(1f)).coerceIn(0.05f, 0.45f)
                drawRect(
                    brush = Brush.verticalGradient(
                        0.0f to Color.Transparent,
                        fadeStop to fadeColor.copy(alpha = 0.80f),
                        1.0f to fadeColor.copy(alpha = 0.96f)
                    )
                )
            }
            .navigationBarsPadding()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .then(
                    if (isLowRam) Modifier else Modifier.graphicsLayer {
                        shadowElevation = 14.dp.toPx()
                        shape = pillShape
                        clip = false
                    }
                )
                .clip(pillShape)
                .drawBehind {
                    drawRect(color = baseGlass)
                    if (!isLowRam) {
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFF0A84FF).copy(alpha = if (isDark) 0.10f else 0.06f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.22f, size.height * 0.50f),
                                radius = size.width * 0.50f
                            )
                        )
                        drawRect(
                            brush = Brush.radialGradient(
                                colors = listOf(
                                    Color(0xFFFF2D5F).copy(alpha = if (isDark) 0.09f else 0.05f),
                                    Color.Transparent
                                ),
                                center = Offset(size.width * 0.78f, size.height * 0.50f),
                                radius = size.width * 0.50f
                            )
                        )
                    }
                    drawRect(
                        brush = Brush.verticalGradient(
                            colors = listOf(
                                Color.White.copy(alpha = if (isDark) 0.12f else 0.42f),
                                Color.Transparent
                            ),
                            startY = 0f,
                            endY = size.height * 0.42f
                        )
                    )
                }
                .border(
                    width = 0.75.dp,
                    brush = iosRim,
                    shape = pillShape
                )
        ) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                content = content
            )
        }
    }
}
