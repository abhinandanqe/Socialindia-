package com.example.utils

import android.content.Context
import android.widget.Toast
import androidx.fragment.app.FragmentActivity
import com.example.security.SecurityBiometricHelper
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class WatchHistoryEntry(
    val id: String,
    val caption: String,
    val creatorName: String,
    val thumbnailUrl: String,
    val videoUrl: String,
    val watchedAt: Long
)

/**
 * InstagramFeaturesManager:
 * Local reactive store for Instagram-parity features:
 * - Per-Chat Biometric Lock
 * - Quiet Mode (Manual & Scheduled)
 * - Daily Time Spent & Break Reminder
 * - Reels Watch History
 */
object InstagramFeaturesManager {
    private const val PREFS_NAME = "social_india_instagram_features"
    private const val KEY_LOCKED_CHATS = "locked_chat_keys"
    private const val KEY_QUIET_ENABLED = "quiet_mode_enabled"
    private const val KEY_QUIET_START_HOUR = "quiet_start_hour"
    private const val KEY_QUIET_END_HOUR = "quiet_end_hour"
    private const val KEY_USAGE_DATE = "usage_date"
    private const val KEY_USAGE_SECONDS = "usage_seconds"
    private const val KEY_BREAK_LIMIT_MIN = "break_limit_min"
    private const val KEY_BREAK_SHOWN_DATE = "break_shown_date"
    private const val KEY_WATCH_HISTORY = "reels_watch_history"
    private const val KEY_CHAT_WORD_FILTER_ENABLED = "chat_word_filter_enabled"
    private const val MAX_WATCH_HISTORY = 50

    private val BUILT_IN_ABUSE_TERMS = listOf(
        "fuck", "fucking", "motherfucker", "bitch", "asshole", "bastard", "slut", "whore",
        "chutiya", "chutiye", "madarchod", "behenchod", "bhenchod", "bhosdike", "bsdk",
        "harami", "haramkhor", "kamina", "kamine", "randi", "gandu", "laude", "lodu",
        "mc", "bc", "free bitcoin", "claim prize now", "win cash urgent", "hack account"
    )

    private val _lockedChatKeysFlow = MutableStateFlow<Set<String>>(emptySet())
    val lockedChatKeysFlow: StateFlow<Set<String>> = _lockedChatKeysFlow.asStateFlow()

    private val _quietModeEnabledFlow = MutableStateFlow(false)
    val quietModeEnabledFlow: StateFlow<Boolean> = _quietModeEnabledFlow.asStateFlow()

    private val _quietStartHourFlow = MutableStateFlow(22)
    val quietStartHourFlow: StateFlow<Int> = _quietStartHourFlow.asStateFlow()

    private val _quietEndHourFlow = MutableStateFlow(7)
    val quietEndHourFlow: StateFlow<Int> = _quietEndHourFlow.asStateFlow()

    private val _todayUsageSecondsFlow = MutableStateFlow(0L)
    val todayUsageSecondsFlow: StateFlow<Long> = _todayUsageSecondsFlow.asStateFlow()

    private val _dailyBreakMinutesFlow = MutableStateFlow(0) // 0 = Off
    val dailyBreakMinutesFlow: StateFlow<Int> = _dailyBreakMinutesFlow.asStateFlow()

    private val _showBreakReminderFlow = MutableStateFlow(false)
    val showBreakReminderFlow: StateFlow<Boolean> = _showBreakReminderFlow.asStateFlow()

    private val _watchHistoryFlow = MutableStateFlow<List<WatchHistoryEntry>>(emptyList())
    val watchHistoryFlow: StateFlow<List<WatchHistoryEntry>> = _watchHistoryFlow.asStateFlow()

    private val _chatWordFilterEnabledFlow = MutableStateFlow(true)
    val chatWordFilterEnabledFlow: StateFlow<Boolean> = _chatWordFilterEnabledFlow.asStateFlow()

    @Volatile
    private var initialized = false

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun todayKey(): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    fun chatPairKey(uid1: String, uid2: String): String {
        return if (uid1 <= uid2) "${uid1}_${uid2}" else "${uid2}_${uid1}"
    }

    fun ensureInitialized(context: Context) {
        if (initialized) return
        synchronized(this) {
            if (initialized) return
            val p = prefs(context)
            _lockedChatKeysFlow.value = p.getStringSet(KEY_LOCKED_CHATS, emptySet())?.toSet() ?: emptySet()
            _quietModeEnabledFlow.value = p.getBoolean(KEY_QUIET_ENABLED, false)
            _quietStartHourFlow.value = p.getInt(KEY_QUIET_START_HOUR, 22)
            _quietEndHourFlow.value = p.getInt(KEY_QUIET_END_HOUR, 7)
            _dailyBreakMinutesFlow.value = p.getInt(KEY_BREAK_LIMIT_MIN, 0)

            val savedDate = p.getString(KEY_USAGE_DATE, "") ?: ""
            val today = todayKey()
            _todayUsageSecondsFlow.value = if (savedDate == today) p.getLong(KEY_USAGE_SECONDS, 0L) else 0L
            if (savedDate != today) {
                p.edit().putString(KEY_USAGE_DATE, today).putLong(KEY_USAGE_SECONDS, 0L).apply()
            }

            _watchHistoryFlow.value = loadWatchHistoryFromPrefs(p.getString(KEY_WATCH_HISTORY, null))
            _chatWordFilterEnabledFlow.value = p.getBoolean(KEY_CHAT_WORD_FILTER_ENABLED, true)
            initialized = true
        }
    }

    // --- PER-CHAT BIOMETRIC LOCK ---
    fun isChatLocked(context: Context, uid1: String, uid2: String): Boolean {
        if (uid1.isBlank() || uid2.isBlank()) return false
        ensureInitialized(context)
        return _lockedChatKeysFlow.value.contains(chatPairKey(uid1, uid2))
    }

    fun setChatLocked(context: Context, uid1: String, uid2: String, locked: Boolean) {
        if (uid1.isBlank() || uid2.isBlank()) return
        ensureInitialized(context)
        val key = chatPairKey(uid1, uid2)
        val updated = _lockedChatKeysFlow.value.toMutableSet()
        if (locked) updated.add(key) else updated.remove(key)
        _lockedChatKeysFlow.value = updated
        prefs(context).edit().putStringSet(KEY_LOCKED_CHATS, updated).apply()
    }

    fun promptChatUnlock(
        context: Context,
        title: String,
        subtitle: String = "Use Fingerprint or Face to open this locked chat",
        onUnlocked: () -> Unit
    ) {
        val activity = context as? FragmentActivity
        if (activity == null) {
            onUnlocked()
            return
        }
        val avail = SecurityBiometricHelper.checkBiometricAvailability(activity)
        if (avail != SecurityBiometricHelper.BiometricAvailability.AVAILABLE) {
            Toast.makeText(activity, "Biometric not enrolled on device; opening chat", Toast.LENGTH_SHORT).show()
            onUnlocked()
            return
        }
        SecurityBiometricHelper.promptBiometric(
            activity = activity,
            title = title,
            subtitle = subtitle,
            onSuccess = { onUnlocked() },
            onError = { _, err ->
                Toast.makeText(activity, err.toString(), Toast.LENGTH_SHORT).show()
            },
            onFailed = {
                Toast.makeText(activity, "Biometric not recognized", Toast.LENGTH_SHORT).show()
            }
        )
    }

    // --- QUIET MODE ---
    fun setQuietModeEnabled(context: Context, enabled: Boolean) {
        ensureInitialized(context)
        _quietModeEnabledFlow.value = enabled
        prefs(context).edit().putBoolean(KEY_QUIET_ENABLED, enabled).apply()
    }

    fun setQuietSchedule(context: Context, startHour: Int, endHour: Int) {
        ensureInitialized(context)
        val s = startHour.coerceIn(0, 23)
        val e = endHour.coerceIn(0, 23)
        _quietStartHourFlow.value = s
        _quietEndHourFlow.value = e
        prefs(context).edit()
            .putInt(KEY_QUIET_START_HOUR, s)
            .putInt(KEY_QUIET_END_HOUR, e)
            .apply()
    }

    fun isQuietModeActiveNow(context: Context): Boolean {
        ensureInitialized(context)
        if (!_quietModeEnabledFlow.value) return false
        val start = _quietStartHourFlow.value
        val end = _quietEndHourFlow.value
        if (start == end) return true
        val hour = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)
        return if (start < end) {
            hour in start until end
        } else {
            hour >= start || hour < end
        }
    }

    // --- TIME SPENT & BREAK REMINDER ---
    fun setDailyBreakMinutes(context: Context, minutes: Int) {
        ensureInitialized(context)
        val clamped = minutes.coerceAtLeast(0)
        _dailyBreakMinutesFlow.value = clamped
        prefs(context).edit().putInt(KEY_BREAK_LIMIT_MIN, clamped).apply()
    }

    fun onSessionTick(context: Context, deltaSeconds: Long = 15L) {
        ensureInitialized(context)
        val p = prefs(context)
        val today = todayKey()
        val savedDate = p.getString(KEY_USAGE_DATE, "") ?: ""
        val current = if (savedDate == today) _todayUsageSecondsFlow.value else 0L
        val next = current + deltaSeconds
        _todayUsageSecondsFlow.value = next
        p.edit().putString(KEY_USAGE_DATE, today).putLong(KEY_USAGE_SECONDS, next).apply()

        val limitMin = _dailyBreakMinutesFlow.value
        if (limitMin > 0 && next >= limitMin * 60L) {
            val alreadyShown = p.getString(KEY_BREAK_SHOWN_DATE, "") == "$today:$limitMin"
            if (!alreadyShown) {
                p.edit().putString(KEY_BREAK_SHOWN_DATE, "$today:$limitMin").apply()
                _showBreakReminderFlow.value = true
            }
        }
    }

    fun dismissBreakReminder() {
        _showBreakReminderFlow.value = false
    }

    // --- CHAT MESSAGE WORD & ABUSE FILTER ---
    fun setChatWordFilterEnabled(context: Context, enabled: Boolean) {
        ensureInitialized(context)
        _chatWordFilterEnabledFlow.value = enabled
        prefs(context).edit().putBoolean(KEY_CHAT_WORD_FILTER_ENABLED, enabled).apply()
    }

    /**
     * Checks whether a chat message matches the user's custom blocked words or built-in
     * offensive/spam safety terms. Returns a short reason label when matched, or null if clean.
     */
    fun matchFilteredChatMessage(
        rawText: String,
        customBlockedWords: List<String>,
        includeBuiltInAbuse: Boolean = true
    ): String? {
        if (rawText.isBlank()) return null
        val cleaned = rawText
            .replace("[VANISH]", "")
            .replace(Regex("\\[VOICE:[^\\]]+\\]"), "")
            .replace("[View Once]", "")
            .replace("[Allow Replay]", "")
            .trim()
        if (cleaned.isBlank()) return null

        val lower = BlendAndPostOrderManager.normalizeForMatch(cleaned)
        val customMatch = customBlockedWords
            .asSequence()
            .map { BlendAndPostOrderManager.normalizeForMatch(it) }
            .filter { it.isNotEmpty() }
            .firstOrNull { lower.contains(it) }
        if (customMatch != null) {
            return "Contains hidden word"
        }

        if (includeBuiltInAbuse) {
            val abuseMatch = BUILT_IN_ABUSE_TERMS.firstOrNull { term ->
                val normTerm = BlendAndPostOrderManager.normalizeForMatch(term)
                Regex("(?<![\\p{L}\\p{N}\\p{M}_])" + Regex.escape(normTerm) + "(?![\\p{L}\\p{N}\\p{M}_])")
                    .containsMatchIn(lower)
            }
            if (abuseMatch != null) {
                return "Filtered offensive/spam message"
            }
        }
        return null
    }

    // --- REELS WATCH HISTORY ---
    fun recordWatchedReel(
        context: Context,
        id: String,
        caption: String,
        creatorName: String,
        thumbnailUrl: String,
        videoUrl: String
    ) {
        if (id.isBlank()) return
        ensureInitialized(context)
        val entry = WatchHistoryEntry(
            id = id,
            caption = caption.ifBlank { "Social India Reel" },
            creatorName = creatorName.ifBlank { "Creator" },
            thumbnailUrl = thumbnailUrl,
            videoUrl = videoUrl,
            watchedAt = System.currentTimeMillis()
        )
        val updated = (_watchHistoryFlow.value.filterNot { it.id == id }).toMutableList()
        updated.add(0, entry)
        val trimmed = updated.take(MAX_WATCH_HISTORY)
        _watchHistoryFlow.value = trimmed
        saveWatchHistoryToPrefs(context, trimmed)
    }

    fun clearWatchHistory(context: Context) {
        ensureInitialized(context)
        _watchHistoryFlow.value = emptyList()
        prefs(context).edit().remove(KEY_WATCH_HISTORY).apply()
    }

    private fun loadWatchHistoryFromPrefs(raw: String?): List<WatchHistoryEntry> {
        if (raw.isNullOrBlank()) return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).mapNotNull { idx ->
                val obj = arr.optJSONObject(idx) ?: return@mapNotNull null
                val id = obj.optString("id")
                if (id.isBlank()) return@mapNotNull null
                WatchHistoryEntry(
                    id = id,
                    caption = obj.optString("caption"),
                    creatorName = obj.optString("creatorName"),
                    thumbnailUrl = obj.optString("thumbnailUrl"),
                    videoUrl = obj.optString("videoUrl"),
                    watchedAt = obj.optLong("watchedAt", 0L)
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveWatchHistoryToPrefs(context: Context, list: List<WatchHistoryEntry>) {
        try {
            val arr = JSONArray()
            list.forEach { item ->
                arr.put(JSONObject().apply {
                    put("id", item.id)
                    put("caption", item.caption)
                    put("creatorName", item.creatorName)
                    put("thumbnailUrl", item.thumbnailUrl)
                    put("videoUrl", item.videoUrl)
                    put("watchedAt", item.watchedAt)
                })
            }
            prefs(context).edit().putString(KEY_WATCH_HISTORY, arr.toString()).apply()
        } catch (_: Exception) {}
    }
}
