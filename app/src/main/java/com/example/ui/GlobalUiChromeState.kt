package com.example.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Coordinates visibility of the persistent bottom navigation bar when
 * full-screen overlays, comment sheets, story viewers, or detail sheets open
 * inside top-level tabs (Home, Reels, Discover, Profile).
 */
object GlobalUiChromeState {
    private val activeOverlayKeys = linkedSetOf<String>()
    private val _hideBottomNav = MutableStateFlow(false)
    val hideBottomNav: StateFlow<Boolean> = _hideBottomNav.asStateFlow()

    @Synchronized
    fun setOverlayActive(key: String, active: Boolean) {
        if (active) {
            activeOverlayKeys.add(key)
        } else {
            activeOverlayKeys.remove(key)
        }
        _hideBottomNav.value = activeOverlayKeys.isNotEmpty()
    }
}

@Composable
fun HideBottomNavWhileActive(key: String, active: Boolean = true) {
    DisposableEffect(key, active) {
        if (active) {
            GlobalUiChromeState.setOverlayActive(key, true)
        }
        onDispose {
            GlobalUiChromeState.setOverlayActive(key, false)
        }
    }
}
