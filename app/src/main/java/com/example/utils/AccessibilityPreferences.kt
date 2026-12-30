package com.example.utils

import android.content.Context
import android.content.SharedPreferences
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persistent app-wide accessibility preferences (High Contrast, Large Typography, Haptic Feedback).
 * Mirrors the lightweight ThemePreference pattern so changes take effect immediately across Compose UI.
 */
object AccessibilityPreferences {
    private const val PREFS_NAME = "accessibility_prefs"
    private const val KEY_HIGH_CONTRAST = "high_contrast_mode"
    private const val KEY_LARGE_TEXT = "large_text_mode"
    private const val KEY_HAPTIC_ENABLED = "haptic_feedback_enabled"

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _highContrastMode = MutableStateFlow(false)
    val highContrastMode: StateFlow<Boolean> = _highContrastMode.asStateFlow()

    private val _largeTextMode = MutableStateFlow(false)
    val largeTextMode: StateFlow<Boolean> = _largeTextMode.asStateFlow()

    private val _hapticFeedbackEnabled = MutableStateFlow(true)
    val hapticFeedbackEnabled: StateFlow<Boolean> = _hapticFeedbackEnabled.asStateFlow()

    fun init(context: Context) {
        val sp = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        prefs = sp
        _highContrastMode.value = sp.getBoolean(KEY_HIGH_CONTRAST, false)
        _largeTextMode.value = sp.getBoolean(KEY_LARGE_TEXT, false)
        _hapticFeedbackEnabled.value = sp.getBoolean(KEY_HAPTIC_ENABLED, true)
    }

    fun update(highContrast: Boolean, largeText: Boolean, hapticEnabled: Boolean) {
        prefs?.edit()
            ?.putBoolean(KEY_HIGH_CONTRAST, highContrast)
            ?.putBoolean(KEY_LARGE_TEXT, largeText)
            ?.putBoolean(KEY_HAPTIC_ENABLED, hapticEnabled)
            ?.apply()
        _highContrastMode.value = highContrast
        _largeTextMode.value = largeText
        _hapticFeedbackEnabled.value = hapticEnabled
    }

    fun computeFontScale(baseScale: Float, largeText: Boolean): Float {
        return if (largeText) (baseScale * 1.12f).coerceAtMost(1.35f) else baseScale
    }
}
