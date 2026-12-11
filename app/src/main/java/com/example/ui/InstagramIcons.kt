package com.example.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight, screenshot-exact Instagram vector icons for Like, Comment, Repost, Share, Save, and More.
 * Uses pure GPU-friendly ImageVectors with zero idle Canvas/particle overhead.
 */
object InstagramIcons {

    val HeartOutline: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder(
            name = "InstagramHeartOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(12f, 20.6f)
                curveTo(12f, 20.6f, 3f, 15.1f, 3f, 8.8f)
                curveTo(3f, 5.7f, 5.4f, 3.5f, 8.2f, 3.5f)
                curveTo(10.0f, 3.5f, 11.4f, 4.4f, 12f, 5.6f)
                curveTo(12.6f, 4.4f, 14.0f, 3.5f, 15.8f, 3.5f)
                curveTo(18.6f, 3.5f, 21f, 5.7f, 21f, 8.8f)
                curveTo(21f, 15.1f, 12f, 20.6f, 12f, 20.6f)
                close()
            }
        }.build()
    }

    val HeartFilled: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder(
            name = "InstagramHeartFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(12f, 21.0f)
                curveTo(12f, 21.0f, 2.5f, 15.2f, 2.5f, 8.8f)
                curveTo(2.5f, 5.4f, 5.1f, 3.0f, 8.2f, 3.0f)
                curveTo(10.1f, 3.0f, 11.4f, 4.0f, 12f, 5.2f)
                curveTo(12.6f, 4.0f, 13.9f, 3.0f, 15.8f, 3.0f)
                curveTo(18.9f, 3.0f, 21.5f, 5.4f, 21.5f, 8.8f)
                curveTo(21.5f, 15.2f, 12f, 21.0f, 12f, 21.0f)
                close()
            }
        }.build()
    }

    val CommentOutline: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder(
            name = "InstagramCommentOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(19.77f, 16.13f)
                arcTo(
                    horizontalEllipseRadius = 8.8f,
                    verticalEllipseRadius = 8.8f,
                    theta = 0f,
                    isMoreThanHalf = true,
                    isPositiveArc = false,
                    x1 = 16.66f,
                    y1 = 19.46f
                )
                lineTo(20.5f, 20.5f)
                close()
            }
        }.build()
    }

    val RepostOutline: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder(
            name = "InstagramRepostOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                // Left-side upward loop arrow
                moveTo(14.5f, 18.2f)
                lineTo(9.5f, 18.2f)
                quadTo(6.2f, 18.2f, 6.2f, 14.9f)
                lineTo(6.2f, 6.2f)
                moveTo(3.6f, 9.0f)
                lineTo(6.2f, 6.0f)
                lineTo(8.8f, 9.0f)

                // Right-side downward loop arrow
                moveTo(9.5f, 5.8f)
                lineTo(14.5f, 5.8f)
                quadTo(17.8f, 5.8f, 17.8f, 9.1f)
                lineTo(17.8f, 17.8f)
                moveTo(15.2f, 15.0f)
                lineTo(17.8f, 18.0f)
                lineTo(20.4f, 15.0f)
            }
        }.build()
    }

    val ShareOutline: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder(
            name = "InstagramShareOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(21.2f, 3.6f)
                lineTo(2.8f, 9.8f)
                lineTo(10.2f, 13.8f)
                lineTo(14.2f, 21.2f)
                close()
                moveTo(21.2f, 3.6f)
                lineTo(10.2f, 13.8f)
            }
        }.build()
    }

    val BookmarkOutline: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder(
            name = "InstagramBookmarkOutline",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.0f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.5f, 3.8f)
                lineTo(18.5f, 3.8f)
                lineTo(18.5f, 20.5f)
                lineTo(12f, 15.6f)
                lineTo(5.5f, 20.5f)
                close()
            }
        }.build()
    }

    val BookmarkFilled: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder(
            name = "InstagramBookmarkFilled",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.White),
                stroke = SolidColor(Color.White),
                strokeLineWidth = 1.6f,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(5.5f, 3.8f)
                lineTo(18.5f, 3.8f)
                lineTo(18.5f, 20.5f)
                lineTo(12f, 15.6f)
                lineTo(5.5f, 20.5f)
                close()
            }
        }.build()
    }

    val MoreLines: ImageVector by lazy(LazyThreadSafetyMode.PUBLICATION) {
        ImageVector.Builder(
            name = "InstagramMoreLines",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = null,
                stroke = SolidColor(Color.White),
                strokeLineWidth = 2.2f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(3.5f, 9.2f)
                lineTo(20.5f, 9.2f)
                moveTo(3.5f, 14.8f)
                lineTo(15.5f, 14.8f)
            }
        }.build()
    }
}
