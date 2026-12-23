package com.example.notification

import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Build
import com.example.repository.AppSoundConfigRepository

/**
 * SocialIndiaNotificationSoundManager
 *
 * Manages in-app Social India notification sounds synced with Admin sound configuration
 * and respects device ringer mode, Do Not Disturb, and NotificationChannel settings.
 */
object SocialIndiaNotificationSoundManager {
    private const val PREFS_NAME = "social_india_sound_settings"
    private const val KEY_SOUND_ENABLED = "key_social_india_sound_enabled"

    private fun getPrefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun isSoundEnabled(context: Context): Boolean =
        getPrefs(context).getBoolean(KEY_SOUND_ENABLED, true)

    fun setSoundEnabled(context: Context, enabled: Boolean) {
        getPrefs(context).edit().putBoolean(KEY_SOUND_ENABLED, enabled).apply()
        SocialIndiaNotificationPreferences.setSoundMode(context, if (enabled) "admin" else "silent")
    }

    fun playInAppNotificationSound(context: Context, channelId: String? = null) {
        if (!isSoundEnabled(context) ||
            SocialIndiaNotificationPreferences.getSoundMode(context) == "silent"
        ) {
            return
        }

        val audio = context.getSystemService(AudioManager::class.java) ?: return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (audio.ringerMode != AudioManager.RINGER_MODE_NORMAL) return
        if (manager.currentInterruptionFilter != NotificationManager.INTERRUPTION_FILTER_ALL) return

        if (channelId != null) {
            val channel = manager.getNotificationChannel(channelId) ?: return
            if (!manager.areNotificationsEnabled() ||
                channel.importance < NotificationManager.IMPORTANCE_DEFAULT ||
                channel.sound != null
            ) {
                return
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && channel.group != null) {
                val group = manager.getNotificationChannelGroup(channel.group)
                if (group != null && group.isBlocked) return
            }
        }

        AppSoundConfigRepository.playConfiguredSound(
            context = context,
            slot = AppSoundConfigRepository.SLOT_MAIN_NOTIFICATION,
            volume = 0.9f,
            usage = AudioAttributes.USAGE_NOTIFICATION,
            looping = false
        ) {
            // Respect silent fallback when admin sound is not configured
        }
    }
}
