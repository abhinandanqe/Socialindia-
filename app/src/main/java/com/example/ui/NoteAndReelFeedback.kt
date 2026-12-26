package com.example.ui

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.outlined.FavoriteBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import kotlinx.coroutines.delay

internal fun toggleNoteReaction(previous: String, emoji: String) = if (previous == emoji) "" else emoji

@Composable
internal fun NoteHeart(liked: Boolean) {
    val scale = remember { Animatable(1f) }
    var wasLiked by remember { mutableStateOf(liked) }
    LaunchedEffect(liked) {
        val pop = liked && !wasLiked
        wasLiked = liked
        if (pop) scale.animateTo(1.36f, tween(105))
        scale.animateTo(1f, spring(dampingRatio = 0.48f, stiffness = 460f))
    }
    Icon(
        if (liked) Icons.Filled.Favorite else Icons.Outlined.FavoriteBorder,
        contentDescription = if (liked) "Remove like from note" else "Like note",
        tint = if (liked) Color(0xFFFF304F) else MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.size(24.dp).testTag("note_heart").graphicsLayer {
            scaleX = scale.value
            scaleY = scale.value
        }
    )
}

internal fun shouldOfferSwipe(viewer: String, seen: Boolean, page: Int, count: Int): Boolean =
    viewer.isNotBlank() && viewer != "anonymous_user" && !seen && page == 0 && count > 1

@Composable
internal fun ReelSwipeHint(viewer: String, pager: PagerState, unobstructed: Boolean, modifier: Modifier) {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("reel_tips", Context.MODE_PRIVATE) }
    val key = "swipe_v1_$viewer"
    var seen by remember(key) { mutableStateOf(prefs.getBoolean(key, false)) }
    if (seen || viewer.isBlank() || viewer == "anonymous_user") return
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateFlow.collectAsState()
    val visible = lifecycle == Lifecycle.State.RESUMED && unobstructed
    val eligible = visible && !pager.isScrollInProgress &&
        shouldOfferSwipe(viewer, seen, pager.settledPage, pager.pageCount)
    val motion = remember(key) { Animatable(0f) }
    LaunchedEffect(key, eligible, visible, pager.settledPage) {
        motion.snapTo(0f)
        if (!visible || pager.pageCount < 2) return@LaunchedEffect
        if (pager.settledPage == 0) {
            if (!eligible) return@LaunchedEffect
            delay(1500)
            motion.animateTo(1f, tween(380))
            delay(2400)
            motion.animateTo(0f, tween(240))
        }
        prefs.edit().putBoolean(key, true).apply()
        seen = true
    }
    if (eligible && motion.value > 0f) {
        Row(
            modifier.graphicsLayer {
                alpha = motion.value
                translationY = (1f - motion.value) * 18.dp.toPx()
            }.background(Color.Black.copy(alpha = .67f), CircleShape)
                .padding(horizontal = 14.dp, vertical = 8.dp).testTag("reel_swipe_hint"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(Icons.Default.KeyboardArrowUp, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(4.dp))
            Text("Swipe up for the next reel", color = Color.White, fontSize = 13.sp)
        }
    }
}
