package com.example.ui

import androidx.compose.runtime.Composable
import com.example.api.ITunesTrack
import com.example.ui.components.AudioPickerSheet

@Composable
fun MusicPickerSheet(
    onDismiss: () -> Unit,
    onTrackSelected: (ITunesTrack) -> Unit
) {
    AudioPickerSheet(
        onDismiss = onDismiss,
        onTrackSelected = onTrackSelected
    )
}
