package com.example.ui

import android.content.ContentUris
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.FilterNone
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class MediaItem(val uri: android.net.Uri, val isVideo: Boolean, val duration: String = "")

private val CreationModes = listOf("POST", "STORY", "INSTANTS", "REEL", "LIVE")

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomGalleryScreen(
    onMediaSelected: (List<android.net.Uri>) -> Unit,
    onClose: () -> Unit,
    initialMode: String = "POST",
    onModeChanged: (String) -> Unit = {}
) {
    val context = LocalContext.current
    var mediaList by remember { mutableStateOf<List<MediaItem>>(emptyList()) }
    var selectedUris by remember { mutableStateOf<List<android.net.Uri>>(emptyList()) }
    var selectMultiple by remember { mutableStateOf(false) }
    var selectedTab by remember { mutableStateOf("Recents") }
    var showAlbumMenu by remember { mutableStateOf(false) }
    var activeMode by remember(initialMode) {
        mutableStateOf(if (initialMode.uppercase() in CreationModes) initialMode.uppercase() else "POST")
    }

    val headerTitle = when (activeMode) {
        "STORY" -> "New story"
        "INSTANTS" -> "New instant"
        "REEL" -> "New reel"
        "LIVE" -> "Go live"
        else -> "New post"
    }

    val filteredList = remember(selectedTab, mediaList) {
        when (selectedTab) {
            "Videos" -> mediaList.filter { it.isVideo }
            "Photos" -> mediaList.filter { !it.isVideo }
            "AI gallery" -> emptyList()
            else -> mediaList
        }
    }

    LaunchedEffect(Unit) {
        withContext(Dispatchers.IO) {
            val list = mutableListOf<MediaItem>()
            val projection = arrayOf(
                MediaStore.Files.FileColumns._ID,
                MediaStore.Files.FileColumns.MEDIA_TYPE,
                MediaStore.Video.Media.DURATION
            )
            val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=" +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE} OR " +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE}=" +
                    "${MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO}"
            val sortOrder = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"

            context.contentResolver.query(
                MediaStore.Files.getContentUri("external"),
                projection,
                selection,
                null,
                sortOrder
            )?.use { cursor ->
                val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
                val typeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
                val durationCol = cursor.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION)

                while (cursor.moveToNext() && list.size < 120) {
                    val id = cursor.getLong(idCol)
                    val type = cursor.getInt(typeCol)
                    val isVideo = type == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO

                    val uri = ContentUris.withAppendedId(
                        MediaStore.Files.getContentUri("external"),
                        id
                    )

                    var durationStr = ""
                    if (isVideo) {
                        val durMs = cursor.getLong(durationCol)
                        if (durMs > 0) {
                            val sec = (durMs / 1000) % 60
                            val min = (durMs / 1000) / 60
                            durationStr = String.format("%02d:%02d", min, sec)
                        }
                    }
                    list.add(MediaItem(uri, isVideo, durationStr))
                }
            }
            mediaList = list
        }
    }

    val accentBlue = Color(0xFF0095F6)
    val darkSurface = Color(0xFF0B0B0D)
    val pillSurface = Color(0xFF1E1E22)

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        // Dark-mode Top Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black)
                .statusBarsPadding()
                .padding(horizontal = 4.dp, vertical = 4.dp)
                .heightIn(min = 52.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            IconButton(
                onClick = onClose,
                modifier = Modifier
                    .size(48.dp)
                    .testTag("gallery_close_btn")
            ) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = "Close",
                    tint = Color.White,
                    modifier = Modifier.size(26.dp)
                )
            }

            Text(
                text = headerTitle,
                color = Color.White,
                fontWeight = FontWeight.Bold,
                fontSize = 18.sp
            )

            TextButton(
                onClick = { onMediaSelected(selectedUris) },
                enabled = selectedUris.isNotEmpty(),
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .padding(end = 4.dp)
                    .testTag("gallery_next_btn")
            ) {
                Text(
                    text = if (selectedUris.size > 1) "Next (${selectedUris.size})" else "Next",
                    color = if (selectedUris.isNotEmpty()) accentBlue else Color(0xFF6B6B70),
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 16.sp
                )
            }
        }

        // Gallery Toolbar: Recents dropdown + Select multi-select pill
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .background(darkSurface)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Box {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .minimumInteractiveComponentSize()
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { showAlbumMenu = true }
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                        .testTag("gallery_recents_dropdown")
                ) {
                    Text(
                        text = selectedTab,
                        color = Color.White,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 16.sp
                    )
                    Spacer(modifier = Modifier.width(4.dp))
                    Icon(
                        imageVector = Icons.Default.KeyboardArrowDown,
                        contentDescription = "Select album",
                        tint = Color.White,
                        modifier = Modifier.size(20.dp)
                    )
                }

                DropdownMenu(
                    expanded = showAlbumMenu,
                    onDismissRequest = { showAlbumMenu = false },
                    containerColor = Color(0xFF1C1C1E)
                ) {
                    listOf("Recents", "Videos", "Photos", "AI gallery").forEach { option ->
                        DropdownMenuItem(
                            text = {
                                Text(
                                    text = option,
                                    color = if (selectedTab == option) accentBlue else Color.White,
                                    fontWeight = if (selectedTab == option) FontWeight.Bold else FontWeight.Normal
                                )
                            },
                            onClick = {
                                selectedTab = option
                                showAlbumMenu = false
                            }
                        )
                    }
                }
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (selectMultiple) accentBlue else pillSurface)
                    .clickable {
                        selectMultiple = !selectMultiple
                        if (!selectMultiple && selectedUris.size > 1) {
                            selectedUris = listOf(selectedUris.last())
                        }
                    }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
                    .testTag("gallery_select_toggle")
            ) {
                Icon(
                    imageVector = Icons.Default.FilterNone,
                    contentDescription = "Select multiple",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                    text = "Select",
                    color = Color.White,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = 13.sp
                )
            }
        }

        // Grid
        LazyVerticalGrid(
            columns = GridCells.Fixed(3),
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .background(Color.Black),
            horizontalArrangement = Arrangement.spacedBy(1.5.dp),
            verticalArrangement = Arrangement.spacedBy(1.5.dp)
        ) {
            if (filteredList.isEmpty() && selectedTab == "AI gallery") {
                item(span = { GridItemSpan(3) }) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(220.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = "No AI media generated yet",
                            color = Color(0xFF8E8E93),
                            fontSize = 14.sp
                        )
                    }
                }
            }
            items(filteredList, key = { it.uri.toString() }) { item ->
                val selectedIndex = selectedUris.indexOf(item.uri)
                val isSelected = selectedIndex >= 0
                Box(
                    modifier = Modifier
                        .aspectRatio(0.8f)
                        .clickable {
                            if (selectMultiple) {
                                selectedUris = if (isSelected) {
                                    selectedUris - item.uri
                                } else {
                                    selectedUris + item.uri
                                }
                            } else {
                                selectedUris = listOf(item.uri)
                                onMediaSelected(listOf(item.uri))
                            }
                        }
                ) {
                    AsyncImage(
                        model = coil.request.ImageRequest.Builder(context)
                            .data(item.uri)
                            .decoderFactory(coil.decode.VideoFrameDecoder.Factory())
                            .crossfade(true)
                            .build(),
                        contentDescription = if (item.isVideo) "Video item" else "Photo item",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )

                    if (isSelected) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color.White.copy(alpha = 0.22f))
                        )
                    }

                    if (item.isVideo) {
                        Row(
                            modifier = Modifier
                                .align(Alignment.BottomEnd)
                                .padding(6.dp)
                                .background(Color.Black.copy(alpha = 0.65f), RoundedCornerShape(6.dp))
                                .padding(horizontal = 5.dp, vertical = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.PlayArrow,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(12.dp)
                            )
                            if (item.duration.isNotEmpty()) {
                                Spacer(modifier = Modifier.width(2.dp))
                                Text(
                                    text = item.duration,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Medium
                                )
                            }
                        }
                    }

                    // Selector circle
                    if (selectMultiple || isSelected) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopEnd)
                                .padding(6.dp)
                                .size(24.dp)
                                .border(1.5.dp, Color.White, CircleShape)
                                .background(
                                    if (isSelected) accentBlue else Color.Black.copy(alpha = 0.35f),
                                    CircleShape
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            if (isSelected) {
                                if (selectMultiple) {
                                    Text(
                                        text = "${selectedIndex + 1}",
                                        color = Color.White,
                                        fontSize = 12.sp,
                                        fontWeight = FontWeight.Bold
                                    )
                                } else {
                                    Icon(
                                        imageVector = Icons.Default.Check,
                                        contentDescription = null,
                                        tint = Color.White,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Bottom Horizontal Mode Switcher: POST | STORY | INSTANTS | REEL | LIVE
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(Color.Black.copy(alpha = 0.96f))
                .navigationBarsPadding()
                .padding(vertical = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Row(
                modifier = Modifier
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                CreationModes.forEach { mode ->
                    val isActive = activeMode == mode
                    Box(
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .clip(RoundedCornerShape(24.dp))
                            .background(if (isActive) pillSurface else Color.Transparent)
                            .clickable {
                                activeMode = mode
                                onModeChanged(mode)
                            }
                            .padding(horizontal = 16.dp, vertical = 10.dp)
                            .testTag("gallery_mode_${mode.lowercase()}"),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            text = mode,
                            color = if (isActive) Color.White else Color(0xFF8E8E93),
                            fontWeight = if (isActive) FontWeight.Bold else FontWeight.Medium,
                            fontSize = 13.sp,
                            letterSpacing = 0.6.sp
                        )
                    }
                }
            }
        }
    }
}
