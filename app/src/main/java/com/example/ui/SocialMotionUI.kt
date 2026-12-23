package com.example.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.motion.SocialMotion
import com.example.ui.motion.rememberReducedMotionEnabled
import kotlin.math.abs
import kotlin.math.min

@Composable
internal fun FeedTitle(
    mode: String,
    color: Color
) {
    val reduced = rememberReducedMotionEnabled()
    AnimatedContent(
        targetState = mode,
        transitionSpec = {
            if (reduced) {
                fadeIn(snap()) togetherWith fadeOut(snap())
            } else {
                (fadeIn(tween(175)) + slideInVertically(tween(200)) { it / 3 }) togetherWith
                    (fadeOut(tween(SocialMotion.DurationTabFade)) + slideOutVertically(tween(180)) { -it / 3 })
            }
        },
        label = "Feed title"
    ) { target ->
        val label = when (target) {
            "FOLLOWING" -> "Following"
            "FAVORITES" -> "Favorites"
            else -> "Social India"
        }
        Text(
            text = label,
            color = color,
            fontSize = 24.sp,
            fontStyle = if (target == "FOR_YOU") FontStyle.Italic else FontStyle.Normal,
            fontWeight = FontWeight.ExtraBold,
            letterSpacing = (-1).sp,
            maxLines = 1
        )
    }
}

internal fun dockIndex(route: String?): Int = when {
    route == "home" -> 0
    route == "reels" -> 1
    route != null && route.startsWith("inbox") -> 2
    route == "discover" -> 3
    route == "profile" -> 4
    else -> -1
}

@Composable
internal fun Modifier.tabHighlight(
    route: String?,
    color: Color
): Modifier {
    val index = dockIndex(route)
    if (index < 0) return this
    val reduced = rememberReducedMotionEnabled()
    val position by animateFloatAsState(
        targetValue = index.toFloat(),
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.87f, stiffness = 540f),
        label = "Selected tab"
    )
    return drawBehind {
        val logical = position.coerceIn(0f, 4f)
        val slot = if (layoutDirection == LayoutDirection.Rtl) 4f - logical else logical
        val pillW = min(size.width / 5f - 4.dp.toPx(), 57.dp.toPx()).coerceAtLeast(0f)
        val pillH = 39.dp.toPx()
        val x = ((slot + 0.5f) * size.width) / 5f
        val topLeft = Offset(x - pillW / 2f, center.y - pillH / 2f)
        val pillSize = Size(pillW, pillH)
        val radius = CornerRadius(pillH / 2f)
        drawRoundRect(
            color = color.copy(alpha = 0.105f),
            topLeft = topLeft,
            size = pillSize,
            cornerRadius = radius
        )
        drawRoundRect(
            color = color.copy(alpha = 0.09f),
            topLeft = topLeft,
            size = pillSize,
            cornerRadius = radius,
            style = Stroke(width = 1.dp.toPx())
        )
    }
}

@Composable
internal fun SwipeDots(
    state: PagerState,
    modifier: Modifier = Modifier
) {
    val count = state.pageCount
    if (count < 2) return
    val visible = min(count, 7)
    Canvas(
        modifier = modifier
            .background(Color.Black.copy(alpha = 0.46f), CircleShape)
            .padding(horizontal = 7.dp, vertical = 5.dp)
            .size(width = (visible * 11).dp, height = 6.dp)
    ) {
        val page = (state.currentPage + state.currentPageOffsetFraction).coerceIn(0f, count - 1f)
        val first = (page - (visible - 1) / 2f).coerceIn(0f, (count - visible).toFloat())
        val pitch = size.width / visible
        val rtl = layoutDirection == LayoutDirection.Rtl
        val startIdx = first.toInt()
        val endIdx = min(count - 1, startIdx + visible)
        for (i in startIdx..endIdx) {
            val offset = i - first
            val active = (1f - abs(i - page)).coerceIn(0f, 1f)
            val leftEdge = if (first > 0f) (offset + 1f) - first.coerceAtMost(1f) * 0.4f else 1f
            val rightEdge = if (first < count - visible) {
                (visible - offset) - ((count - visible) - first).coerceAtMost(1f) * 0.4f
            } else 1f
            val edge = min(leftEdge, rightEdge).coerceIn(0f, 1f)
            val x = (offset + 0.5f) * pitch
            drawCircle(
                color = Color.White,
                radius = (0.85f * active + 2.15f).dp.toPx() * edge,
                center = Offset(if (rtl) size.width - x else x, center.y),
                alpha = 0.54f * active + 0.46f
            )
        }
    }
}

@Composable
internal fun StorySegments(
    seen: List<Boolean>,
    brush: Brush,
    muted: Brush,
    modifier: Modifier = Modifier
) {
    if (seen.isEmpty()) return
    Canvas(modifier = modifier) {
        val step = 360f / seen.size
        val gap = if (seen.size == 1) 0f else min(9f, 0.32f * step)
        val inset = 1.5.dp.toPx()
        val bounds = Size(size.width - 2f * inset, size.height - 2f * inset)
        val cap = if (step < 26f) StrokeCap.Butt else StrokeCap.Round
        seen.forEachIndexed { index, isSeen ->
            val strokeW = (if (isSeen) 1.55f else 2.65f).dp.toPx()
            drawArc(
                brush = if (isSeen) muted else brush,
                startAngle = index * step - 90f + gap / 2f,
                sweepAngle = step - gap,
                useCenter = false,
                topLeft = Offset(inset, inset),
                size = bounds,
                style = Stroke(width = strokeW, cap = cap)
            )
        }
    }
}

@Composable
internal fun StoryTimeline(
    count: Int,
    current: Int,
    progress: () -> Float
) {
    if (count <= 0) return
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(3.dp)
    ) {
        val gap = min(4.dp.toPx(), size.width / (count * 3f))
        val barWidth = (size.width + gap) / count - gap
        val radius = CornerRadius(size.height / 2f)
        val fraction = progress().coerceIn(0f, 1f)
        val rtl = layoutDirection == LayoutDirection.Rtl

        for (i in 0 until count) {
            val left = i * (barWidth + gap)
            val fill = when {
                i < current -> 1f
                i == current -> fraction
                else -> 0f
            }
            val bgX = if (rtl) size.width - left - barWidth else left
            drawRoundRect(
                color = Color.White.copy(alpha = 0.32f),
                topLeft = Offset(bgX, 0f),
                size = Size(barWidth, size.height),
                cornerRadius = radius
            )
            if (fill > 0f) {
                val fillW = barWidth * fill
                val fillX = if (rtl) size.width - left - fillW else left
                drawRoundRect(
                    color = Color.White,
                    topLeft = Offset(fillX, 0f),
                    size = Size(fillW, size.height),
                    cornerRadius = radius
                )
            }
        }
    }
}
