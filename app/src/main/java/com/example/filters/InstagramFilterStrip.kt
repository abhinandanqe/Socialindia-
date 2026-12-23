package com.example.filters

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.utils.bounceClick
import kotlin.math.roundToInt

/**
 * Instagram-style horizontal filter strip:
 * - Rounded-square ~150px cached photo/portrait tiles
 * - "Original" first, followed by all 30 Instagram presets
 * - Selected tile highlighted; tapping selected tile again opens intensity 0-100% slider
 */
@Composable
fun InstagramFilterStrip(
    selectedFilterId: String,
    filterIntensity: Float,
    mediaUriString: String? = null,
    isVideo: Boolean = false,
    onSelectFilter: (String) -> Unit,
    onIntensityChange: (Float) -> Unit,
    modifier: Modifier = Modifier,
    containerColor: Color = Color(0xCC0D0D12),
    compactMode: Boolean = false,
    favoriteIds: Set<String> = emptySet()
) {
    val context = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val listState = rememberLazyListState()
    var showIntensitySlider by remember { mutableStateOf(false) }

    val presets = remember(favoriteIds) {
        InstagramFilterCatalog.presets.sortedBy { preset ->
            when {
                preset.id == InstagramFilterCatalog.ORIGINAL_ID -> 0
                preset.id in favoriteIds -> 1
                else -> 2
            }
        }
    }
    val activePreset = remember(selectedFilterId) { InstagramFilterCatalog.findById(selectedFilterId) }

    LaunchedEffect(activePreset.id, favoriteIds) {
        if (activePreset.id == InstagramFilterCatalog.ORIGINAL_ID) {
            showIntensitySlider = false
        }
        val idx = presets.indexOfFirst { it.id == activePreset.id }
        if (idx >= 0) {
            try {
                listState.animateScrollToItem((idx - 1).coerceAtLeast(0))
            } catch (_: Exception) {}
        }
    }

    val tileSize = if (compactMode) 62.dp else 72.dp
    val tileWidth = if (compactMode) 68.dp else 78.dp

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(containerColor)
            .padding(vertical = if (compactMode) 6.dp else 8.dp)
    ) {
        // Inline Intensity Slider (opens when tapping already-selected filter tile again)
        AnimatedVisibility(
            visible = showIntensitySlider && activePreset.id != InstagramFilterCatalog.ORIGINAL_ID,
            enter = fadeIn(tween(160)) + expandVertically(tween(180)),
            exit = fadeOut(tween(140)) + shrinkVertically(tween(160))
        ) {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = Color(0xE6161620),
                border = BorderStroke(0.8.dp, Color.White.copy(alpha = 0.14f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp)
                    .padding(bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Icon(
                        imageVector = Icons.Default.Tune,
                        contentDescription = "Intensity",
                        tint = Color(0xFFFF4D79),
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = activePreset.name,
                        color = Color.White,
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1
                    )
                    Slider(
                        value = filterIntensity.coerceIn(0f, 1f),
                        onValueChange = { onIntensityChange(it.coerceIn(0f, 1f)) },
                        valueRange = 0f..1f,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("filter_intensity_slider"),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = Color(0xFFEE1D52),
                            inactiveTrackColor = Color.White.copy(alpha = 0.22f)
                        )
                    )
                    Text(
                        text = "${(filterIntensity.coerceIn(0f, 1f) * 100f).roundToInt()}%",
                        color = Color.White.copy(alpha = 0.9f),
                        fontSize = 12.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.width(38.dp),
                        textAlign = TextAlign.End
                    )
                }
            }
        }

        LazyRow(
            state = listState,
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            items(presets, key = { it.id }) { preset ->
                val isSelected = activePreset.id == preset.id
                val cachedThumb by produceState<ImageBitmap?>(
                    initialValue = null,
                    key1 = mediaUriString,
                    key2 = isVideo,
                    key3 = preset.id
                ) {
                    value = FilterThumbnailCache.getFilteredTileThumbnail(
                        context = context,
                        mediaUriString = mediaUriString,
                        isVideo = isVideo,
                        preset = preset
                    )
                }

                val scale by animateFloatAsState(
                    targetValue = if (isSelected) 1.07f else 1f,
                    animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
                    label = "filter_tile_scale_${preset.id}"
                )
                val borderColor by animateColorAsState(
                    targetValue = if (isSelected) Color(0xFF00E5FF) else Color.White.copy(alpha = 0.16f),
                    animationSpec = tween(160),
                    label = "filter_tile_border_${preset.id}"
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .width(tileWidth)
                        .graphicsLayer {
                            scaleX = scale
                            scaleY = scale
                        }
                        .bounceClick(pressedScale = 0.94f, enableHaptics = false)
                        .clickable {
                            haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            if (isSelected) {
                                if (preset.id != InstagramFilterCatalog.ORIGINAL_ID) {
                                    showIntensitySlider = !showIntensitySlider
                                }
                            } else {
                                onSelectFilter(preset.id)
                                showIntensitySlider = false
                            }
                        }
                        .testTag("instagram_filter_tile_${preset.id}")
                ) {
                    Box(
                        modifier = Modifier
                            .size(tileSize)
                            .clip(RoundedCornerShape(12.dp))
                            .border(
                                width = if (isSelected) 2.5.dp else 1.dp,
                                color = borderColor,
                                shape = RoundedCornerShape(12.dp)
                            )
                            .background(Color(0xFF1B1C26)),
                        contentAlignment = Alignment.Center
                    ) {
                        val img = cachedThumb
                        if (img != null) {
                            Image(
                                bitmap = img,
                                contentDescription = preset.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                        } else {
                            val fallbackStart = if (preset.grayscale) Color(0xFF424248) else Color(0xFF8C4646)
                            val fallbackEnd = if (preset.grayscale) Color(0xFF1F1F24) else Color(0xFFD68D58)
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .background(
                                        Brush.linearGradient(
                                            listOf(fallbackStart, fallbackEnd)
                                        )
                                    )
                            ) {
                                if (preset.tintAlpha > 0.01f && preset.tintColorHex != 0L) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .background(Color(preset.tintColorHex).copy(alpha = (preset.tintAlpha * 1.4f).coerceAtMost(0.35f)))
                                    )
                                }
                            }
                        }

                        if (isSelected && preset.id != InstagramFilterCatalog.ORIGINAL_ID) {
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .padding(4.dp)
                                    .size(18.dp)
                                    .clip(CircleShape)
                                    .background(Color.Black.copy(alpha = 0.68f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Tune,
                                    contentDescription = "Adjust intensity",
                                    tint = Color.White,
                                    modifier = Modifier.size(11.dp)
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(5.dp))
                    Text(
                        text = preset.name,
                        color = if (isSelected) Color.White else Color.White.copy(alpha = 0.72f),
                        fontSize = 11.sp,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}
