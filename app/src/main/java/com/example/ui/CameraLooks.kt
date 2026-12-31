package com.example.ui

import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import androidx.camera.core.Camera
import androidx.camera.core.FocusMeteringAction
import androidx.camera.view.PreviewView
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.filters.FilterEffectOverlay
import com.example.filters.InstagramFilterCatalog
import com.example.filters.InstagramFilterPipeline
import com.example.filters.InstagramFilterStrip
import kotlinx.coroutines.delay
import java.util.Locale
import java.util.concurrent.TimeUnit

@Composable
internal fun CameraColorPreview(
    view: PreviewView,
    id: String,
    strength: Float,
    video: Boolean
) {
    DisposableEffect(view) {
        onDispose {
            view.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
        }
    }
    LaunchedEffect(view, id, strength) {
        if (!InstagramFilterPipeline.isIdentityFilter(id, strength)) {
            val paint = Paint().apply {
                colorFilter = ColorMatrixColorFilter(
                    InstagramFilterPipeline.buildAndroidColorMatrix(id, strength)
                )
            }
            if (view.layerType != PreviewView.LAYER_TYPE_HARDWARE) {
                view.setLayerType(PreviewView.LAYER_TYPE_HARDWARE, paint)
            } else {
                view.setLayerPaint(paint)
            }
        } else {
            view.setLayerType(android.view.View.LAYER_TYPE_NONE, null)
        }
    }
    if (!video) {
        FilterEffectOverlay(
            filterId = id,
            intensity = strength,
            isVideo = false
        )
    }
}

@Composable
internal fun CameraLooks(
    id: String,
    strength: Float,
    video: Boolean,
    onSelect: (String) -> Unit,
    onIntensity: (Float) -> Unit,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("camera_looks", 0) }
    var favorites by remember(prefs) {
        mutableStateOf(prefs.getStringSet("pinned", null)?.toSet().orEmpty())
    }
    val shape = RoundedCornerShape(24.dp)

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xAA333643), Color(0xDF181920))
                )
            )
            .border(1.dp, Color.White.copy(alpha = 0.32f), shape)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = InstagramFilterCatalog.findById(id).name,
                modifier = Modifier.weight(1f),
                color = Color.White,
                fontSize = 15.sp,
                maxLines = 1
            )
            if (id != InstagramFilterCatalog.ORIGINAL_ID) {
                val pinned = id in favorites
                IconButton(
                    onClick = {
                        favorites = if (pinned) favorites - id else favorites + id
                        prefs.edit().putStringSet("pinned", favorites).apply()
                    }
                ) {
                    Icon(
                        imageVector = if (pinned) Icons.Filled.Star else Icons.Outlined.StarBorder,
                        contentDescription = if (pinned) "Unpin filter" else "Pin filter",
                        tint = if (pinned) Color(0xFFFFD54F) else Color.White
                    )
                }
                TextButton(onClick = { onSelect(InstagramFilterCatalog.ORIGINAL_ID) }) {
                    Text(text = "Reset", color = Color.White)
                }
            }
            TextButton(onClick = onClose) {
                Text(text = "Done", color = Color.White)
            }
        }
        InstagramFilterStrip(
            selectedFilterId = id,
            filterIntensity = strength,
            mediaUriString = null,
            isVideo = video,
            onSelectFilter = onSelect,
            onIntensityChange = onIntensity,
            containerColor = Color.Transparent,
            compactMode = true,
            favoriteIds = favorites
        )
    }
}

@Composable
internal fun CameraGestures(
    view: PreviewView,
    camera: Camera
) {
    var point by remember(camera) { mutableStateOf<Offset?>(null) }
    var ratio by remember(camera) { mutableFloatStateOf(1.0f) }
    var showZoom by remember(camera) { mutableStateOf(false) }

    LaunchedEffect(point) {
        if (point != null) {
            delay(900L)
            point = null
        }
    }
    LaunchedEffect(ratio, showZoom) {
        if (showZoom) {
            delay(900L)
            showZoom = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(view, camera) {
                detectTapGestures { tap ->
                    val target = view.meteringPointFactory.createPoint(tap.x, tap.y)
                    val action = FocusMeteringAction.Builder(target)
                        .setAutoCancelDuration(3L, TimeUnit.SECONDS)
                        .build()
                    if (camera.cameraInfo.isFocusMeteringSupported(action)) {
                        camera.cameraControl.startFocusAndMetering(action)
                        point = tap
                    }
                }
            }
            .pointerInput(camera) {
                detectTransformGestures { _, _, zoom, _ ->
                    val state = camera.cameraInfo.zoomState.value ?: return@detectTransformGestures
                    if (zoom.isFinite() && zoom > 0f && zoom != 1.0f) {
                        val base = if (showZoom) ratio else state.zoomRatio
                        ratio = (base * zoom).coerceIn(state.minZoomRatio, state.maxZoomRatio)
                        camera.cameraControl.setZoomRatio(ratio)
                        showZoom = true
                    }
                }
            }
    ) {
        point?.let { tap ->
            Canvas(modifier = Modifier.fillMaxSize()) {
                drawCircle(
                    color = Color.White,
                    radius = 28.dp.toPx(),
                    center = tap,
                    style = Stroke(width = 2.dp.toPx())
                )
            }
        }
        if (showZoom) {
            Text(
                text = String.format(Locale.ROOT, "%.1f×", ratio),
                modifier = Modifier
                    .align(Alignment.Center)
                    .background(Color(0x99000000), RoundedCornerShape(20.dp))
                    .padding(horizontal = 14.dp, vertical = 7.dp),
                color = Color.White
            )
        }
    }
}
