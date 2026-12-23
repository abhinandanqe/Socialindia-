package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.dp

object SocialGlyphs {
    private const val frame =
        "M7 2.5 H17 Q21.5 2.5 21.5 7 V17 Q21.5 21.5 17 21.5 H7 Q2.5 21.5 2.5 17 V7 Q2.5 2.5 7 2.5 Z"
    private const val lens =
        "M18.4 10.4 A8 8 0 1 1 2.4 10.4 A8 8 0 1 1 18.4 10.4 Z M16.3 16.3 L21.6 21.6"

    private fun icon(
        name: String,
        line: String,
        solid: Boolean = false,
        weight: Float = 2f
    ): ImageVector {
        val solidColor = SolidColor(Color.Black)
        val builder = ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        )
        builder.addPath(
            pathData = PathParser().parsePathString(line).toNodes(),
            pathFillType = PathFillType.EvenOdd,
            fill = if (solid) solidColor else null,
            stroke = if (solid) null else solidColor,
            strokeLineWidth = weight,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round
        )
        return builder.build()
    }

    val home: ImageVector = icon(
        "House",
        "M2.5 10.1 L11 2.9 Q12 2.1 13 2.9 L21.5 10.1 V20 Q21.5 21.5 20 21.5 H15 V15 A3 3 0 0 0 9 15 V21.5 H4 Q2.5 21.5 2.5 20 Z"
    )
    val homeOn: ImageVector = icon(
        "HomeActive",
        "M1.5 10 Q1.5 9.3 2.3 8.6 L10.6 1.9 Q12 .8 13.4 1.9 L21.7 8.6 Q22.5 9.3 22.5 10 V20 Q22.5 22.5 20 22.5 H14.3 V15 A2.3 2.3 0 0 0 9.7 15 V22.5 H4 Q1.5 22.5 1.5 20 Z",
        solid = true
    )
    val reels: ImageVector = icon(
        "Clapboard",
        "M7 2.5 H17 Q21.5 2.5 21.5 7 V17 Q21.5 21.5 17 21.5 H7 Q2.5 21.5 2.5 17 V7 Q2.5 2.5 7 2.5 Z M2.5 8 H21.5 M7 2.6 L10.5 8 M14 2.6 L17.5 8 M10.3 11.7 L15.4 14.8 L10.3 17.9 Z",
        weight = 1.85f
    )
    val reelsOn: ImageVector = icon(
        "ClapboardActive",
        "M1.5 7.2 Q1.5 1.5 7.2 1.5 H16.8 Q22.5 1.5 22.5 7.2 Z M1.5 8.9 H22.5 V16.8 Q22.5 22.5 16.8 22.5 H7.2 Q1.5 22.5 1.5 16.8 Z M10 11.8 L16 15.6 L10 19.4 Z M6.5 1.55 L10 7.15 H12 L8.5 1.55 Z M13.4 1.55 L16.9 7.15 H18.9 L15.4 1.55 Z",
        solid = true
    )
    val plane: ImageVector = icon(
        "Direct",
        "M2 4.2 L22 2 L15 22 L10 13 L2 4.2 Z M10 13 L22 2"
    )
    val planeOn: ImageVector = icon(
        "DirectActive",
        "M1.4 3.4 L21.7 1.2 Q23.6 1 22.9 3 L16 22 Q15.2 24 14.2 22 L10.5 14 L19.5 4.6 L9 12.3 L.9 5 Q0 3.6 1.4 3.4 Z",
        solid = true
    )
    val search: ImageVector = icon("Explore", lens)
    val searchOn: ImageVector = icon("ExploreActive", lens, weight = 3.1f)
    val add: ImageVector = icon("Create", "M12 3 V21 M3 12 H21", weight = 2.15f)
    val compose: ImageVector = icon(
        "Compose",
        "M12 3 H6 Q3 3 3 6 V18 Q3 21 6 21 H18 Q21 21 21 18 V12 M10 14 L10.7 10.4 L19 2.1 Q20 1.1 21.1 2.2 L21.8 2.9 Q22.9 4 21.9 5 L13.6 13.3 Z",
        weight = 1.85f
    )
    val sliders: ImageVector = icon(
        "Filters",
        "M3 7 H7 M12 7 H21 M3 17 H12 M17 17 H21 M12 7 A2.5 2.5 0 1 1 7 7 A2.5 2.5 0 1 1 12 7 M17 17 A2.5 2.5 0 1 1 12 17 A2.5 2.5 0 1 1 17 17"
    )
    val more: ImageVector = icon("Options", "M5 12 h.1 M12 12 h.1 M19 12 h.1", weight = 3.4f)
}
