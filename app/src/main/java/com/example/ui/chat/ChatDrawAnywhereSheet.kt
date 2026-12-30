package com.example.ui.chat

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Paint
import android.graphics.Path
import android.widget.Toast
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Brush
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Create
import androidx.compose.material.icons.filled.LayersClear
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.FileOutputStream
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers

enum class DrawTool(val label: String) {
    PEN("Pen"),
    ARROW("Arrow"),
    MARKER("Marker"),
    GLOW("Glow"),
    ERASER("Eraser")
}

private data class DrawStroke(
    val tool: DrawTool,
    val color: Color,
    val strokeWidth: Float,
    val points: List<Offset>
)

/**
 * R1/R3 "Draw anywhere on your messages" 5-tool freehand canvas:
 * Pen, Arrow, Marker, Glow/Neon, Eraser + left thickness slider, Undo, Cancel,
 * color dots, Save as sticker, and magenta Send button producing a real PNG file.
 */
@Composable
fun ChatDrawAnywhereOverlay(
    onDismiss: () -> Unit,
    onSendDrawingPng: (File) -> Unit,
    onSaveAsStickerPng: ((File) -> Unit)? = null
) {
    val context = LocalContext.current
    androidx.activity.compose.BackHandler(onBack = onDismiss)
    val exportScope = rememberCoroutineScope()
    var saving by remember { mutableStateOf(false) }
    val bgColor = Color(0x68101218)
    var selectedTool by remember { mutableStateOf(DrawTool.PEN) }
    var selectedColor by remember { mutableStateOf(Color(0xFFFF2D55)) }
    var brushSize by remember { mutableFloatStateOf(12f) }
    val strokes = remember { mutableStateListOf<DrawStroke>() }
    var currentPoints by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var canvasSize by remember { mutableStateOf(IntSize(1080, 1440)) }

    val colorPalette = remember {
        listOf(
            Color(0xFFFF2D55),
            Color.White,
            Color(0xFF0095F6),
            Color(0xFFFFD700),
            Color(0xFF10B981),
            Color(0xFF8B5CF6),
            Color(0xFFFF6B35),
            Color(0xFF111827)
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(bgColor)
            .statusBarsPadding()
            .navigationBarsPadding()
    ) {
        // Drawing Surface
        Canvas(
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer { compositingStrategy = androidx.compose.ui.graphics.CompositingStrategy.Offscreen }
                .onSizeChanged { canvasSize = it }
                .pointerInput(selectedTool, selectedColor, brushSize) {
                    detectDragGestures(
                        onDragStart = { offset ->
                            currentPoints = listOf(offset)
                        },
                        onDrag = { change, _ ->
                            currentPoints = currentPoints + change.position
                        },
                        onDragEnd = {
                            if (currentPoints.isNotEmpty()) {
                                strokes.add(
                                    DrawStroke(
                                        tool = selectedTool,
                                        color = if (selectedTool == DrawTool.ERASER) Color(0xFF101218) else selectedColor,
                                        strokeWidth = if (selectedTool == DrawTool.MARKER) brushSize * 2.2f else brushSize,
                                        points = currentPoints
                                    )
                                )
                                currentPoints = emptyList()
                            }
                        },
                        onDragCancel = { currentPoints = emptyList() }
                    )
                }
        ) {
            val all = if (currentPoints.isNotEmpty()) {
                strokes + DrawStroke(
                    tool = selectedTool,
                    color = if (selectedTool == DrawTool.ERASER) Color(0xFF101218) else selectedColor,
                    strokeWidth = if (selectedTool == DrawTool.MARKER) brushSize * 2.2f else brushSize,
                    points = currentPoints
                )
            } else strokes

            all.forEach { stroke ->
                val pts = stroke.points
                if (pts.isEmpty()) return@forEach
                val path = androidx.compose.ui.graphics.Path().apply {
                    moveTo(pts.first().x, pts.first().y)
                    for (i in 1 until pts.size) lineTo(pts[i].x, pts[i].y)
                }
                when (stroke.tool) {
                    DrawTool.ERASER -> drawPath(path, Color.Transparent,
                        style = Stroke(width = stroke.strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round),
                        blendMode = androidx.compose.ui.graphics.BlendMode.Clear)
                    DrawTool.GLOW -> {
                        drawPath(
                            path = path,
                            color = stroke.color.copy(alpha = 0.35f),
                            style = Stroke(width = stroke.strokeWidth * 2.6f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        drawPath(
                            path = path,
                            color = Color.White,
                            style = Stroke(width = stroke.strokeWidth * 0.7f, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                    DrawTool.MARKER -> {
                        drawPath(
                            path = path,
                            color = stroke.color.copy(alpha = 0.45f),
                            style = Stroke(width = stroke.strokeWidth, cap = StrokeCap.Square, join = StrokeJoin.Round)
                        )
                    }
                    DrawTool.ARROW -> {
                        drawPath(
                            path = path,
                            color = stroke.color,
                            style = Stroke(width = stroke.strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                        if (pts.size >= 2) {
                            val end = pts.last()
                            val prev = pts[pts.lastIndex - 1]
                            val angle = atan2((end.y - prev.y).toDouble(), (end.x - prev.x).toDouble())
                            val headLen = stroke.strokeWidth * 3.2f
                            val p1 = Offset(
                                (end.x - headLen * cos(angle - 0.5)).toFloat(),
                                (end.y - headLen * sin(angle - 0.5)).toFloat()
                            )
                            val p2 = Offset(
                                (end.x - headLen * cos(angle + 0.5)).toFloat(),
                                (end.y - headLen * sin(angle + 0.5)).toFloat()
                            )
                            drawLine(stroke.color, end, p1, strokeWidth = stroke.strokeWidth, cap = StrokeCap.Round)
                            drawLine(stroke.color, end, p2, strokeWidth = stroke.strokeWidth, cap = StrokeCap.Round)
                        }
                    }
                    else -> {
                        drawPath(
                            path = path,
                            color = stroke.color,
                            style = Stroke(width = stroke.strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
                        )
                    }
                }
            }
        }

        // Top Bar: Cancel | 5 Tools | Undo
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.TopCenter)
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onDismiss) {
                Text("Cancel", color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }

            Surface(
                shape = RoundedCornerShape(24.dp),
                color = Color(0xCC1F242D)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    val tools = listOf(
                        DrawTool.PEN to Icons.Default.Create,
                        DrawTool.ARROW to Icons.AutoMirrored.Filled.ArrowForward,
                        DrawTool.MARKER to Icons.Default.Brush,
                        DrawTool.GLOW to Icons.Default.AutoAwesome,
                        DrawTool.ERASER to Icons.Default.LayersClear
                    )
                    tools.forEach { (tool, icon) ->
                        val active = selectedTool == tool
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = Modifier
                                .size(34.dp)
                                .clip(CircleShape)
                                .background(if (active) Color(0xFFFF2D55) else Color.Transparent)
                                .clickable { selectedTool = tool }
                        ) {
                            Icon(icon, contentDescription = tool.label, tint = Color.White, modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            IconButton(
                enabled = strokes.isNotEmpty() && !saving,
                onClick = { if (strokes.isNotEmpty()) strokes.removeAt(strokes.lastIndex) }
            ) {
                Icon(
                    Icons.AutoMirrored.Filled.Undo,
                    contentDescription = "Undo",
                    tint = if (strokes.isNotEmpty()) Color.White else Color.White.copy(alpha = 0.35f)
                )
            }
        }

        // Left thickness indicator & quick size chips
        Column(
            modifier = Modifier
                .align(Alignment.CenterStart)
                .padding(start = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            listOf(6f, 12f, 20f, 30f).forEach { sz ->
                val isSel = brushSize == sz
                Box(
                    contentAlignment = Alignment.Center,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(if (isSel) Color.White.copy(alpha = 0.25f) else Color.Black.copy(alpha = 0.35f))
                        .clickable { brushSize = sz }
                ) {
                    Box(
                        modifier = Modifier
                            .size((sz * 0.48f).dp.coerceIn(5.dp, 16.dp))
                            .clip(CircleShape)
                            .background(selectedColor)
                    )
                }
            }
        }

        // Bottom Bar: Color Dots + Save Sticker + Magenta Send
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .align(Alignment.BottomCenter)
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
                verticalAlignment = Alignment.CenterVertically
            ) {
                colorPalette.forEach { c ->
                    val isSel = selectedColor == c && selectedTool != DrawTool.ERASER
                    Box(
                        modifier = Modifier
                            .size(if (isSel) 30.dp else 24.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(
                                width = if (isSel) 2.5.dp else 1.dp,
                                color = Color.White,
                                shape = CircleShape
                            )
                            .clickable {
                                selectedColor = c
                                if (selectedTool == DrawTool.ERASER) selectedTool = DrawTool.PEN
                            }
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (onSaveAsStickerPng != null) {
                    OutlinedButton(
                        enabled = strokes.isNotEmpty() && !saving,
                        onClick = {
                            if (!saving) {
                                saving = true
                                val drawing = strokes.toList()
                                val size = canvasSize
                                exportScope.launch {
                                    val file = withContext(Dispatchers.IO) { exportStrokesToPng(context, size, drawing) }
                                    saving = false
                                    if (file != null) onSaveAsStickerPng(file)
                                    else Toast.makeText(context, "Could not save sticker", Toast.LENGTH_SHORT).show()
                                }
                            }
                        },
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Text("Save as sticker", color = Color.White, fontSize = 12.sp)
                    }
                } else {
                    Spacer(modifier = Modifier.width(8.dp))
                }

                Button(
                    enabled = strokes.isNotEmpty() && !saving,
                    onClick = {
                        if (!saving) {
                            saving = true
                            val drawing = strokes.toList()
                            val size = canvasSize
                            exportScope.launch {
                                val file = withContext(Dispatchers.IO) { exportStrokesToPng(context, size, drawing) }
                                saving = false
                                if (file != null) {
                                    onSendDrawingPng(file)
                                    onDismiss()
                                } else Toast.makeText(context, "Could not export drawing", Toast.LENGTH_SHORT).show()
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFFF2D55)),
                    shape = RoundedCornerShape(24.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Send", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

private fun exportStrokesToPng(
    context: Context,
    size: IntSize,
    strokes: List<DrawStroke>
): File? {
    return runCatching {
        val w = size.width.coerceIn(360, 1440)
        val h = size.height.coerceIn(480, 1920)
        val bitmap = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(android.graphics.Color.TRANSPARENT)

        val sx = w.toFloat() / size.width.coerceAtLeast(1).toFloat()
        val sy = h.toFloat() / size.height.coerceAtLeast(1).toFloat()

        strokes.forEach { stroke ->
            if (stroke.points.isEmpty()) return@forEach
            val path = Path().apply {
                moveTo(stroke.points.first().x * sx, stroke.points.first().y * sy)
                for (i in 1 until stroke.points.size) {
                    lineTo(stroke.points[i].x * sx, stroke.points[i].y * sy)
                }
            }
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeCap = if (stroke.tool == DrawTool.MARKER) Paint.Cap.SQUARE else Paint.Cap.ROUND
                strokeJoin = Paint.Join.ROUND
                strokeWidth = stroke.strokeWidth * sx
                color = stroke.color.toArgb()
                alpha = when (stroke.tool) {
                    DrawTool.MARKER -> 120
                    DrawTool.GLOW -> 220
                    else -> 255
                }
            }
            if (stroke.tool == DrawTool.ERASER) {
                paint.xfermode = android.graphics.PorterDuffXfermode(android.graphics.PorterDuff.Mode.CLEAR)
            }
            if (stroke.tool == DrawTool.ARROW && stroke.points.size >= 2) {
                val end = stroke.points.last()
                val prev = stroke.points[stroke.points.lastIndex - 1]
                val angle = atan2((end.y - prev.y).toDouble(), (end.x - prev.x).toDouble())
                for (offset in listOf(-0.5, 0.5)) {
                    path.moveTo(end.x * sx, end.y * sy)
                    path.lineTo((end.x - stroke.strokeWidth * 3.2 * cos(angle + offset)).toFloat() * sx,
                        (end.y - stroke.strokeWidth * 3.2 * sin(angle + offset)).toFloat() * sy)
                }
            }
            if (stroke.tool == DrawTool.GLOW) {
                val glowPaint = Paint(paint).apply {
                    strokeWidth = stroke.strokeWidth * 2.6f * sx
                    alpha = 90
                }
                canvas.drawPath(path, glowPaint)
                paint.color = android.graphics.Color.WHITE
                paint.strokeWidth = stroke.strokeWidth * .7f * sx
            }
            canvas.drawPath(path, paint)
        }

        val outFile = File(context.cacheDir, "chat_draw_${System.currentTimeMillis()}.png")
        FileOutputStream(outFile).use { fos ->
            bitmap.compress(Bitmap.CompressFormat.PNG, 95, fos)
        }
        bitmap.recycle()
        outFile
    }.getOrNull()
}
