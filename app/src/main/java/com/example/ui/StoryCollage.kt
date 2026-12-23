package com.example.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.graphics.drawable.toBitmap
import coil.ImageLoader
import coil.compose.AsyncImage
import coil.request.ImageRequest
import coil.request.SuccessResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.max

enum class CollageStyle(val label: String) {
    GRID("Grid"),
    LEAD("Spotlight"),
    STRIPS("Strips")
}

enum class LayoutFrame(val label: String, val argb: Int, val inset: Int) {
    EDGE("Seamless", 0xFF000000.toInt(), 0),
    INK("Ink", -15724267, 5),
    PAPER("Paper", -1555, 13),
    BLUSH("Blush", -15412, 13)
}

data class Tile(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int
)

internal fun collageTiles(n: Int, style: CollageStyle, frame: LayoutFrame = LayoutFrame.INK): List<Tile> {
    require(n in 2..6)
    val rows: List<Int> = when (style) {
        CollageStyle.GRID -> {
            if (n == 2) listOf(2) else List(n / 2) { 2 } + List(n % 2) { 1 }
        }
        CollageStyle.LEAD -> {
            listOf(1) + List((n - 1) / 2) { 2 } + List((n - 1) % 2) { 1 }
        }
        CollageStyle.STRIPS -> List(n) { 1 }
    }
    val topHeight = if (style == CollageStyle.LEAD) 960 else 0
    fun edge(i: Int): Int {
        if (i == 0) return 0
        return if (topHeight > 0) {
            (((1920 - topHeight) * (i - 1)) / (rows.size - 1)) + topHeight
        } else {
            (i * 1920) / rows.size
        }
    }
    val result = mutableListOf<Tile>()
    rows.forEachIndexed { rowIndex, cols ->
        val topEdge = edge(rowIndex)
        val bottomEdge = edge(rowIndex + 1)
        for (colIndex in 0 until cols) {
            val inset = frame.inset
            result.add(
                Tile(
                    left = ((colIndex * 1080) / cols) + inset,
                    top = topEdge + inset,
                    right = (((colIndex + 1) * 1080) / cols) - inset,
                    bottom = bottomEdge - inset
                )
            )
        }
    }
    return result
}

internal fun drawTile(canvas: Canvas, source: Bitmap, tile: Tile) {
    val scale = max(
        (tile.right - tile.left).toFloat() / source.width.toFloat(),
        (tile.bottom - tile.top).toFloat() / source.height.toFloat()
    )
    val x = ((tile.left + tile.right) - (source.width * scale)) / 2f
    val y = ((tile.top + tile.bottom) - (source.height * scale)) / 2f
    canvas.save()
    canvas.clipRect(Rect(tile.left, tile.top, tile.right, tile.bottom))
    canvas.drawBitmap(
        source,
        null,
        RectF(x, y, x + (source.width * scale), y + (source.height * scale)),
        Paint(Paint.FILTER_BITMAP_FLAG)
    )
    canvas.restore()
}

internal suspend fun exportCollage(
    context: Context,
    photos: List<Uri>,
    style: CollageStyle,
    frame: LayoutFrame = LayoutFrame.INK
): Uri = withContext(Dispatchers.IO) {
    val tiles = collageTiles(photos.size, style, frame)
    val output = Bitmap.createBitmap(1080, 1920, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(output)
    canvas.drawColor(frame.argb)
    val loader = ImageLoader(context)
    photos.forEachIndexed { index, uri ->
        val request = ImageRequest.Builder(context)
            .data(uri)
            .allowHardware(false)
            .build()
        val result = loader.execute(request) as? SuccessResult
            ?: error("Could not load photo")
        val bmp = result.drawable.toBitmap()
        drawTile(canvas, bmp, tiles[index])
    }
    val file = File.createTempFile("collage_", ".jpg", context.cacheDir)
    FileOutputStream(file).use { out ->
        check(output.compress(Bitmap.CompressFormat.JPEG, 92, out))
    }
    Uri.fromFile(file)
}

@Composable
fun CollageEditor(
    input: List<Uri>,
    dismiss: () -> Unit,
    ready: (Uri) -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var photos by remember(input) { mutableStateOf(input) }
    var style by remember { mutableStateOf(CollageStyle.GRID) }
    var frame by remember { mutableStateOf(LayoutFrame.INK) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf(false) }

    Dialog(
        onDismissRequest = { if (!busy) dismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(Color(0xFF0F1015))
                .systemBarsPadding()
                .padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                TextButton(onClick = dismiss, enabled = !busy) {
                    Text("Cancel", color = Color.White)
                }
                Text(
                    text = "Layout",
                    color = Color.White,
                    style = MaterialTheme.typography.titleMedium
                )
                Button(
                    onClick = {
                        busy = true
                        error = false
                        scope.launch {
                            try {
                                val out = exportCollage(context, photos, style, frame)
                                ready(out)
                            } catch (cancel: CancellationException) {
                                throw cancel
                            } catch (_: Exception) {
                                error = true
                            } finally {
                                busy = false
                            }
                        }
                    },
                    enabled = !busy
                ) {
                    Text(if (busy) "Preparing…" else "Use layout")
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center
            ) {
                BoxWithConstraints(
                    modifier = Modifier
                        .aspectRatio(9f / 16f)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(frame.argb))
                ) {
                    val tiles = collageTiles(photos.size, style, frame)
                    tiles.forEachIndexed { index, tile ->
                        AsyncImage(
                            model = photos[index],
                            contentDescription = "Photo ${index + 1}. Move to first",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .offset(
                                    x = maxWidth * (tile.left / 1080f),
                                    y = maxHeight * (tile.top / 1920f)
                                )
                                .size(
                                    width = maxWidth * ((tile.right - tile.left) / 1080f),
                                    height = maxHeight * ((tile.bottom - tile.top) / 1920f)
                                )
                                .clickable(enabled = !busy) {
                                    val mutable = photos.toMutableList()
                                    mutable.add(0, mutable.removeAt(index))
                                    photos = mutable
                                }
                        )
                    }
                }
            }

            Text(
                text = if (error) "Could not read a photo. Pick the photos again." else "Tap a photo to move it to the first space",
                color = Color.White,
                style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 8.dp)
            )

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CollageStyle.entries
                    .filterNot { photos.size == 2 && it == CollageStyle.LEAD }
                    .forEach { item ->
                        FilterChip(
                            selected = style == item,
                            onClick = { style = item },
                            label = { Text(item.label) },
                            enabled = !busy,
                            colors = FilterChipDefaults.filterChipColors(
                                labelColor = Color.White
                            )
                        )
                    }
            }

            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                LayoutFrame.entries.forEach { item ->
                    FilterChip(
                        selected = frame == item,
                        onClick = { frame = item },
                        label = { Text(item.label) },
                        enabled = !busy,
                        colors = FilterChipDefaults.filterChipColors(
                            labelColor = Color.White
                        )
                    )
                }
            }
        }
    }
}
