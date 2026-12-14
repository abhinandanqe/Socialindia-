package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.components.StoryAvatar

@Composable
fun GlobalUserAvatar(
    userId: String,
    avatarUrl: String?,
    username: String = "",
    displayName: String = "",
    size: Dp = 40.dp,
    modifier: Modifier = Modifier,
    onOpenProfile: (() -> Unit)? = null
) {
    StoryAvatar(
        userId = userId,
        size = size,
        avatarUrl = avatarUrl,
        username = username,
        displayName = displayName,
        modifier = modifier,
        onOpenProfile = onOpenProfile
    )
}
