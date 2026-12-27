package com.example.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.sin

internal val reelSpeeds = listOf(.5f, .75f, 1f, 1.25f, 1.5f, 2f, 3f, 5f, 8f, 10f)

@Composable
internal fun ReelSpeedPicker(selected: Float, onChange: (Float) -> Unit) {
    reelSpeeds.chunked(5).forEach { row ->
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(5.dp)) {
            row.forEach { speed ->
                val active = selected == speed
                val shade by animateColorAsState(
                    if (active) Color(0xFFFFDCE7) else Color.White.copy(alpha = .10f),
                    tween(180), label = "Speed selection"
                )
                Surface(selected = active, onClick = { onChange(speed) },
                    modifier = Modifier.weight(1f), shape = RoundedCornerShape(14.dp), color = shade) {
                    Box(Modifier.heightIn(min = 46.dp), contentAlignment = Alignment.Center) {
                        Text(speed.toString().removeSuffix(".0") + "×", fontSize = 13.sp,
                            color = if (active) Color(0xFF531834) else Color.White)
                    }
                }
            }
        }
        Spacer(Modifier.height(5.dp))
    }
}

@Composable
internal fun ReelEqualizer(playing: Boolean, tint: Color) {
    val phase = if (playing) rememberInfiniteTransition(label = "Audio").animateFloat(
        0f, 6.2831855f, infiniteRepeatable(tween(950, easing = LinearEasing)), label = "Wave"
    ) else null
    Canvas(Modifier.size(16.dp)) {
        val t = phase?.value ?: 0f
        repeat(4) { i ->
            val x = size.width * (i + .5f) / 4f
            val h = size.height * (.30f + .15f * sin(t + 1.7f * i))
            drawLine(tint, Offset(x, center.y - h), Offset(x, center.y + h),
                size.width * .14f, StrokeCap.Round)
        }
    }
}
