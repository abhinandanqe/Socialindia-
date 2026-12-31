package com.example.utils

import android.content.Context
import android.content.SharedPreferences
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Pure-JVM helpers for Social India Pro Suite (v12.67.0).
 * Every calculation here is deterministic, crash-safe, and unit-tested.
 */
object ProSuiteMath {

    enum class FontStyle(val label: String) {
        BOLD("Bold"),
        ITALIC("Italic"),
        MONO("Mono"),
        CIRCLE("Circle"),
        FRAKTUR("Gothic")
    }

    enum class UploadQualityMode(val label: String, val desc: String) {
        STANDARD("Standard", "Best clarity for Wi-Fi"),
        BALANCED("Balanced", "Fast upload & sharp video"),
        ULTRA_LIGHT("Ultra-Light", "Saves data on 3G/4G")
    }

    enum class NetworkGrade(val label: String, val scorePercent: Int) {
        EXCELLENT("Excellent", 100),
        GOOD("Good", 75),
        FAIR("Slow", 40),
        OFFLINE("Offline", 0)
    }

    data class BillSplitResult(
        val subtotal: Double,
        val tipAmount: Double,
        val total: Double,
        val perPerson: Double,
        val people: Int
    )

    data class CreatorFeeResult(
        val grossInr: Double,
        val platformFeeInr: Double,
        val gstOnFeeInr: Double,
        val netPayoutInr: Double
    )

    data class CaptionStats(
        val chars: Int,
        val words: Int,
        val lines: Int,
        val hashtags: Int,
        val mentions: Int,
        val estimatedSpokenSecondsNormal: Int,
        val estimatedSpokenSecondsReel: Int
    )

    data class PasswordAudit(
        val score: Int, // 0..100
        val label: String,
        val suggestions: List<String>
    )

    data class PostingWindow(
        val label: String,
        val timeRange: String,
        val activeNow: Boolean
    )

    fun splitBill(billAmount: Double, tipPercent: Double, peopleCount: Int): BillSplitResult {
        val safeBill = billAmount.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val safeTip = tipPercent.takeIf { it.isFinite() }?.coerceIn(0.0, 100.0) ?: 0.0
        val safePeople = peopleCount.coerceIn(1, 500)
        val tipAmt = safeBill * (safeTip / 100.0)
        val total = safeBill + tipAmt
        val perPerson = total / safePeople
        return BillSplitResult(
            subtotal = round2(safeBill),
            tipAmount = round2(tipAmt),
            total = round2(total),
            perPerson = round2(perPerson),
            people = safePeople
        )
    }

    fun calculateCreatorPayout(grossInr: Double, platformFeePercent: Double = 15.0, gstOnFeePercent: Double = 18.0): CreatorFeeResult {
        val safeGross = grossInr.takeIf { it.isFinite() && it >= 0.0 } ?: 0.0
        val safeFeePct = platformFeePercent.takeIf { it.isFinite() }?.coerceIn(0.0, 60.0) ?: 15.0
        val safeGstPct = gstOnFeePercent.takeIf { it.isFinite() }?.coerceIn(0.0, 30.0) ?: 18.0
        val fee = safeGross * (safeFeePct / 100.0)
        val gst = fee * (safeGstPct / 100.0)
        val net = (safeGross - fee - gst).coerceAtLeast(0.0)
        return CreatorFeeResult(
            grossInr = round2(safeGross),
            platformFeeInr = round2(fee),
            gstOnFeeInr = round2(gst),
            netPayoutInr = round2(net)
        )
    }

    fun analyzeCaption(text: String): CaptionStats {
        val trimmed = text.trim()
        val words = if (trimmed.isEmpty()) 0 else trimmed.split(Regex("\\s+")).count { it.isNotBlank() }
        val lines = if (text.isEmpty()) 0 else text.lines().size
        val hashtags = Regex("#[A-Za-z0-9_\\u0900-\\u097F]+").findAll(text).count()
        val mentions = Regex("@[A-Za-z0-9_.]+").findAll(text).count()
        val normalSec = if (words == 0) 0 else ceil(words / 2.15).toInt() // ~130 WPM
        val reelSec = if (words == 0) 0 else ceil(words / 2.75).toInt()   // ~165 WPM
        return CaptionStats(
            chars = text.length,
            words = words,
            lines = lines,
            hashtags = hashtags,
            mentions = mentions,
            estimatedSpokenSecondsNormal = normalSec,
            estimatedSpokenSecondsReel = reelSec
        )
    }

    fun cleanCaptionSpacing(raw: String): String {
        return raw.lines()
            .joinToString("\n") { it.replace(Regex("[ \\t]+"), " ").trim() }
            .replace(Regex("\n{3,}"), "\n\n")
            .trim()
    }

    fun toTitleCase(raw: String): String {
        return Regex("\\S+").replace(raw) { match ->
            val token = match.value
            if (token.startsWith("#") || token.startsWith("@")) token
            else token.replaceFirstChar { if (it.isLowerCase()) it.titlecase(Locale.getDefault()) else it.toString() }
        }
    }

    private val NICHE_TAGS: Map<String, List<String>> = mapOf(
        "reel" to listOf("#ReelsIndia", "#TrendingReels", "#ExplorePage", "#ViralReels", "#SocialIndia", "#ReelItFeelIt"),
        "comedy" to listOf("#ComedyIndia", "#DesiHumor", "#FunnyReels", "#Relatable", "#MemesIndia", "#LaughOutLoud"),
        "music" to listOf("#IndianMusic", "#MusicReels", "#Singer", "#BollywoodVibes", "#CoverSong", "#IndieIndia"),
        "travel" to listOf("#IncredibleIndia", "#TravelIndia", "#Wanderlust", "#TravelReels", "#ExploreIndia", "#RoadTrip"),
        "food" to listOf("#IndianFood", "#FoodieIndia", "#StreetFood", "#DesiKhana", "#FoodReels", "#Yummy"),
        "fitness" to listOf("#FitnessIndia", "#GymMotivation", "#WorkoutReels", "#HealthyLiving", "#DesiFitness", "#Strength"),
        "tech" to listOf("#TechIndia", "#Gadgets", "#Android", "#Coding", "#AI", "#CreatorTools"),
        "fashion" to listOf("#IndianFashion", "#StyleInspo", "#OOTD", "#DesiStyle", "#EthnicWear", "#FashionReels"),
        "gaming" to listOf("#GamingIndia", "#BGMI", "#Gamer", "#LiveGaming", "#EsportsIndia", "#Clutch"),
        "motivation" to listOf("#Motivation", "#Mindset", "#Success", "#DailyInspiration", "#Grind", "#PositiveVibes")
    )

    fun generateHashtags(keyword: String, maxTags: Int = 18): List<String> {
        val clean = keyword.trim().lowercase(Locale.US)
        val result = LinkedHashSet<String>()
        if (clean.isNotBlank()) {
            val words = clean.split(Regex("[^a-z0-9\\u0900-\\u097F]+")).filter { it.length >= 2 }
            words.forEach { w ->
                val cap = w.replaceFirstChar { it.uppercase(Locale.US) }
                result.add("#$cap")
                result.add("#${cap}India")
                result.add("#${cap}Reels")
            }
            if (words.size >= 2) {
                result.add("#" + words.joinToString("") { it.replaceFirstChar { c -> c.uppercase(Locale.US) } })
            }
            NICHE_TAGS.forEach { (niche, tags) ->
                if (clean.contains(niche) || words.any { niche.contains(it) }) {
                    result.addAll(tags)
                }
            }
        }
        if (result.size < 8) {
            result.addAll(listOf("#SocialIndia", "#TrendingIndia", "#ExplorePage", "#ReelsIndia", "#CreatorIndia", "#ForYou", "#ViralNow", "#InstaDaily"))
        }
        return result.take(maxTags.coerceIn(1, 30))
    }

    fun styleText(input: String, style: FontStyle): String {
        if (input.isEmpty()) return input
        val sb = StringBuilder(input.length * 2)
        for (ch in input) {
            val mapped = when (style) {
                FontStyle.BOLD -> when (ch) {
                    in 'A'..'Z' -> String(Character.toChars(0x1D400 + (ch - 'A')))
                    in 'a'..'z' -> String(Character.toChars(0x1D41A + (ch - 'a')))
                    in '0'..'9' -> String(Character.toChars(0x1D7CE + (ch - '0')))
                    else -> ch.toString()
                }
                FontStyle.ITALIC -> when (ch) {
                    in 'A'..'Z' -> String(Character.toChars(0x1D434 + (ch - 'A')))
                    'h' -> "\u210E"
                    in 'a'..'z' -> String(Character.toChars(0x1D44E + (ch - 'a')))
                    else -> ch.toString()
                }
                FontStyle.MONO -> when (ch) {
                    in 'A'..'Z' -> String(Character.toChars(0x1D670 + (ch - 'A')))
                    in 'a'..'z' -> String(Character.toChars(0x1D68A + (ch - 'a')))
                    in '0'..'9' -> String(Character.toChars(0x1D7F6 + (ch - '0')))
                    else -> ch.toString()
                }
                FontStyle.CIRCLE -> when (ch) {
                    in 'A'..'Z' -> (0x24B6 + (ch - 'A')).toChar().toString()
                    in 'a'..'z' -> (0x24D0 + (ch - 'a')).toChar().toString()
                    '0' -> "\u24EA"
                    in '1'..'9' -> (0x2460 + (ch - '1')).toChar().toString()
                    else -> ch.toString()
                }
                FontStyle.FRAKTUR -> when (ch) {
                    'C' -> "\u212D"
                    'H' -> "\u210C"
                    'I' -> "\u2111"
                    'R' -> "\u211C"
                    'Z' -> "\u2128"
                    in 'A'..'Z' -> String(Character.toChars(0x1D504 + (ch - 'A')))
                    in 'a'..'z' -> String(Character.toChars(0x1D51E + (ch - 'a')))
                    else -> ch.toString()
                }
            }
            sb.append(mapped)
        }
        return sb.toString()
    }

    private val EMOJI_HINTS: List<Pair<List<String>, List<String>>> = listOf(
        listOf("love", "pyar", "pyaar", "miss you", "heart", "dil") to listOf("❤️", "🥰", "💕"),
        listOf("birthday", "janamdin", "hbd", "cake") to listOf("🎂", "🎉", "🥳"),
        listOf("fire", "lit", "badiya", "badhiya", "awesome", "op", "dhamaka", "mast") to listOf("🔥", "💯", "🚀"),
        listOf("thanks", "thank you", "shukriya", "dhanyawad", "thx") to listOf("🙏", "😊", "✨"),
        listOf("laugh", "funny", "lol", "haha", "hasi", "comedy") to listOf("😂", "🤣", "😆"),
        listOf("chai", "tea", "coffee") to listOf("☕", "🫶", "😌"),
        listOf("congrats", "congratulations", "badhai", "party") to listOf("🎊", "👏", "🥳"),
        listOf("sorry", "maaf", "my bad") to listOf("🥺", "🙏", "💛"),
        listOf("good morning", "suprabhat", "gm") to listOf("☀️", "🌸", "😊"),
        listOf("good night", "shubh ratri", "gn") to listOf("🌙", "✨", "😴"),
        listOf("money", "paisa", "earning", "cash", "income") to listOf("💰", "📈", "💸"),
        listOf("namaste", "hello", "hi", "hey", "bhai") to listOf("🙏", "👋", "😎")
    )

    fun suggestEmojisForText(text: String, limit: Int = 4): List<String> {
        val lower = text.trim().lowercase(Locale.US)
        if (lower.length < 2) return emptyList()
        val matches = LinkedHashSet<String>()
        for ((keywords, emojis) in EMOJI_HINTS) {
            if (keywords.any { kw -> lower.contains(kw) }) {
                matches.addAll(emojis)
                if (matches.size >= limit) break
            }
        }
        return matches.take(limit)
    }

    fun auditPasswordStrength(password: String): PasswordAudit {
        if (password.isEmpty()) return PasswordAudit(0, "Empty", listOf("Enter a password to audit locally"))
        var score = 0
        val suggestions = mutableListOf<String>()
        if (password.length >= 8) score += 25 else suggestions.add("Use at least 8 characters")
        if (password.length >= 12) score += 15
        if (password.any { it.isUpperCase() }) score += 15 else suggestions.add("Add an uppercase letter (A-Z)")
        if (password.any { it.isLowerCase() }) score += 10 else suggestions.add("Add a lowercase letter (a-z)")
        if (password.any { it.isDigit() }) score += 15 else suggestions.add("Add at least one digit (0-9)")
        if (password.any { !it.isLetterOrDigit() }) score += 20 else suggestions.add("Add a symbol (!@#$%)")
        val commonWeak = listOf("123456", "password", "qwerty", "admin", "socialindia", "111111")
        if (commonWeak.any { password.lowercase(Locale.US).contains(it) }) {
            score = (score - 35).coerceAtLeast(5)
            suggestions.add("Avoid common words or sequences")
        }
        val finalScore = score.coerceIn(0, 100)
        val label = when {
            finalScore >= 85 -> "Very Strong"
            finalScore >= 65 -> "Strong"
            finalScore >= 40 -> "Fair"
            else -> "Weak"
        }
        return PasswordAudit(finalScore, label, suggestions)
    }

    fun bestPostingWindows(hourOfDay24: Int = Calendar.getInstance().get(Calendar.HOUR_OF_DAY)): List<PostingWindow> {
        val slots = listOf(
            Triple("Morning Commute", "7:30 – 9:30 AM", 7..9),
            Triple("Lunch Scroll", "12:30 – 2:00 PM", 12..14),
            Triple("Evening Peak", "6:00 – 8:30 PM", 18..20),
            Triple("Late Prime", "9:00 – 11:00 PM", 21..22)
        )
        return slots.map { (name, range, hours) ->
            PostingWindow(name, range, hourOfDay24 in hours)
        }
    }

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe >= 1024L * 1024L * 1024L -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
            safe >= 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            safe >= 1024L -> "${safe / 1024L} KB"
            else -> "$safe B"
        }
    }

    fun classifyNetworkBandwidth(isConnected: Boolean, downKbps: Int): NetworkGrade {
        if (!isConnected) return NetworkGrade.OFFLINE
        return when {
            downKbps >= 10_000 -> NetworkGrade.EXCELLENT
            downKbps >= 2_000 -> NetworkGrade.GOOD
            else -> NetworkGrade.FAIR
        }
    }

    fun formatTimerClock(remainingMs: Long): String {
        val totalSec = (remainingMs / 1000L).coerceAtLeast(0L)
        val m = totalSec / 60L
        val s = totalSec % 60L
        return String.format(Locale.US, "%02d:%02d", m, s)
    }

    private fun round2(v: Double): Double = (v * 100.0).roundToInt() / 100.0
}

data class CreatorNote(
    val id: String,
    val title: String,
    val body: String,
    val updatedAt: Long
)

data class CreatorHabit(
    val id: String,
    val title: String,
    val lastCompletedDate: String = "",
    val streak: Int = 0
)

data class CrashShieldEntry(
    val timestamp: Long,
    val thread: String,
    val type: String,
    val message: String,
    val fatal: Boolean
)

/**
 * Persistent SharedPreferences store for Social India Pro Suite (v12.67.0).
 * Thread-safe, zero-crash, no secrets stored.
 */
object ProSuiteStore {
    private const val PREFS = "social_india_pro_suite_v1"
    private const val KEY_DRAFTS = "dm_drafts_json"
    private const val KEY_QUICK_REPLIES = "dm_quick_replies_json"
    private const val KEY_NOTES = "creator_notes_json"
    private const val KEY_HABITS = "creator_habits_json"
    private const val KEY_CRASH_LOGS = "crash_shield_logs_json"
    private const val KEY_UPLOAD_MODE = "upload_quality_mode"
    private const val KEY_COMPACT_CHAT = "compact_chat_density"
    private const val KEY_SNOOZE_UNTIL = "notification_snooze_until"
    private const val KEY_POMODORO_END = "pomodoro_end_ms"
    private const val KEY_POMODORO_LABEL = "pomodoro_label"
    private const val KEY_POMODORO_DONE_TODAY = "pomodoro_done_count"
    private const val KEY_POMODORO_DONE_DATE = "pomodoro_done_date"

    private const val MAX_CRASH_LOGS = 25
    private val DEFAULT_QUICK_REPLIES = listOf(
        "On my way!",
        "Check out my new Reel!",
        "Call me when you're free",
        "Thank you so much!",
        "Shukriya bhai!"
    )
    private val DEFAULT_HABITS = listOf(
        CreatorHabit("h_reel", "Post 1 Reel today"),
        CreatorHabit("h_reply", "Reply to top 5 comments"),
        CreatorHabit("h_idea", "Write 1 script idea")
    )

    @Volatile
    private var prefs: SharedPreferences? = null

    private val _quickReplies = MutableStateFlow(DEFAULT_QUICK_REPLIES)
    val quickReplies: StateFlow<List<String>> = _quickReplies.asStateFlow()

    private val _notes = MutableStateFlow<List<CreatorNote>>(emptyList())
    val notes: StateFlow<List<CreatorNote>> = _notes.asStateFlow()

    private val _habits = MutableStateFlow(DEFAULT_HABITS)
    val habits: StateFlow<List<CreatorHabit>> = _habits.asStateFlow()

    private val _crashLogs = MutableStateFlow<List<CrashShieldEntry>>(emptyList())
    val crashLogs: StateFlow<List<CrashShieldEntry>> = _crashLogs.asStateFlow()

    private val _uploadMode = MutableStateFlow(ProSuiteMath.UploadQualityMode.BALANCED)
    val uploadMode: StateFlow<ProSuiteMath.UploadQualityMode> = _uploadMode.asStateFlow()

    private val _compactChat = MutableStateFlow(false)
    val compactChat: StateFlow<Boolean> = _compactChat.asStateFlow()

    private val _snoozeUntilMs = MutableStateFlow(0L)
    val snoozeUntilMs: StateFlow<Long> = _snoozeUntilMs.asStateFlow()

    private val _pomodoroEndMs = MutableStateFlow(0L)
    val pomodoroEndMs: StateFlow<Long> = _pomodoroEndMs.asStateFlow()

    private val _pomodoroLabel = MutableStateFlow("Focus")
    val pomodoroLabel: StateFlow<String> = _pomodoroLabel.asStateFlow()

    private val _pomodoroDoneToday = MutableStateFlow(0)
    val pomodoroDoneToday: StateFlow<Int> = _pomodoroDoneToday.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val sp = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        prefs = sp
        runCatching {
            _quickReplies.value = loadStringList(sp, KEY_QUICK_REPLIES).ifEmpty { DEFAULT_QUICK_REPLIES }
            _notes.value = loadNotes(sp)
            _habits.value = loadHabits(sp).ifEmpty { DEFAULT_HABITS }
            _crashLogs.value = loadCrashLogs(sp)
            val savedMode = sp.getString(KEY_UPLOAD_MODE, ProSuiteMath.UploadQualityMode.BALANCED.name)
            _uploadMode.value = ProSuiteMath.UploadQualityMode.entries.firstOrNull { it.name == savedMode }
                ?: ProSuiteMath.UploadQualityMode.BALANCED
            _compactChat.value = sp.getBoolean(KEY_COMPACT_CHAT, false)
            _snoozeUntilMs.value = sp.getLong(KEY_SNOOZE_UNTIL, 0L)
            _pomodoroEndMs.value = sp.getLong(KEY_POMODORO_END, 0L)
            _pomodoroLabel.value = sp.getString(KEY_POMODORO_LABEL, "Focus").orEmpty().ifBlank { "Focus" }
            val today = todayKey()
            _pomodoroDoneToday.value = if (sp.getString(KEY_POMODORO_DONE_DATE, "") == today) {
                sp.getInt(KEY_POMODORO_DONE_TODAY, 0)
            } else 0
        }
    }

    fun todayKey(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())

    // ─── DM Drafts ───
    fun getDraft(threadKey: String): String {
        val sp = prefs ?: return ""
        if (threadKey.isBlank()) return ""
        return runCatching {
            val obj = JSONObject(sp.getString(KEY_DRAFTS, "{}").orEmpty())
            obj.optString(threadKey, "")
        }.getOrDefault("")
    }

    fun saveDraft(threadKey: String, text: String) {
        val sp = prefs ?: return
        if (threadKey.isBlank()) return
        runCatching {
            val obj = JSONObject(sp.getString(KEY_DRAFTS, "{}").orEmpty())
            val cleaned = text.take(1000)
            if (cleaned.isBlank()) obj.remove(threadKey) else obj.put(threadKey, cleaned)
            sp.edit().putString(KEY_DRAFTS, obj.toString()).apply()
        }
    }

    fun clearDraft(threadKey: String) = saveDraft(threadKey, "")

    // ─── Quick Replies ───
    fun addQuickReply(text: String) {
        val clean = text.trim().take(120)
        if (clean.isBlank()) return
        val next = (listOf(clean) + _quickReplies.value.filterNot { it.equals(clean, ignoreCase = true) }).take(20)
        _quickReplies.value = next
        saveStringList(KEY_QUICK_REPLIES, next)
    }

    fun removeQuickReply(text: String) {
        val next = _quickReplies.value.filterNot { it == text }
        _quickReplies.value = next
        saveStringList(KEY_QUICK_REPLIES, next)
    }

    // ─── Creator Script Notes ───
    fun saveNote(title: String, body: String, existingId: String? = null) {
        val cleanBody = body.trim()
        val cleanTitle = title.trim().ifBlank { cleanBody.lineSequence().firstOrNull()?.take(36).orEmpty().ifBlank { "Untitled Script" } }
        if (cleanTitle.isBlank() && cleanBody.isBlank()) return
        val now = System.currentTimeMillis()
        val id = existingId?.ifBlank { null } ?: "note_$now"
        val item = CreatorNote(id, cleanTitle.take(80), cleanBody.take(4000), now)
        val next = (listOf(item) + _notes.value.filterNot { it.id == id }).take(40)
        _notes.value = next
        persistNotes(next)
    }

    fun deleteNote(id: String) {
        val next = _notes.value.filterNot { it.id == id }
        _notes.value = next
        persistNotes(next)
    }

    // ─── Daily Creator Habits ───
    fun addHabit(title: String) {
        val clean = title.trim().take(60)
        if (clean.isBlank()) return
        val next = (_habits.value + CreatorHabit("h_${System.currentTimeMillis()}", clean)).take(12)
        _habits.value = next
        persistHabits(next)
    }

    fun toggleHabitToday(id: String) {
        val today = todayKey()
        val next = _habits.value.map { h ->
            if (h.id != id) h
            else if (h.lastCompletedDate == today) h.copy(lastCompletedDate = "", streak = (h.streak - 1).coerceAtLeast(0))
            else h.copy(lastCompletedDate = today, streak = h.streak + 1)
        }
        _habits.value = next
        persistHabits(next)
    }

    fun deleteHabit(id: String) {
        val next = _habits.value.filterNot { it.id == id }
        _habits.value = next
        persistHabits(next)
    }

    // ─── Upload Quality & Compact Chat & Snooze ───
    fun setUploadMode(mode: ProSuiteMath.UploadQualityMode) {
        _uploadMode.value = mode
        prefs?.edit()?.putString(KEY_UPLOAD_MODE, mode.name)?.apply()
    }

    fun setCompactChat(enabled: Boolean) {
        _compactChat.value = enabled
        prefs?.edit()?.putBoolean(KEY_COMPACT_CHAT, enabled)?.apply()
    }

    fun setSnoozeMinutes(minutes: Int) {
        val until = if (minutes <= 0) 0L else System.currentTimeMillis() + minutes * 60_000L
        _snoozeUntilMs.value = until
        prefs?.edit()?.putLong(KEY_SNOOZE_UNTIL, until)?.apply()
    }

    fun isNotificationsSnoozed(nowMs: Long = System.currentTimeMillis()): Boolean =
        _snoozeUntilMs.value > nowMs

    // ─── Pomodoro Focus Timer ───
    fun startPomodoro(minutes: Int, label: String) {
        val endMs = System.currentTimeMillis() + minutes.coerceIn(1, 180) * 60_000L
        _pomodoroEndMs.value = endMs
        _pomodoroLabel.value = label.ifBlank { "Focus" }
        prefs?.edit()
            ?.putLong(KEY_POMODORO_END, endMs)
            ?.putString(KEY_POMODORO_LABEL, _pomodoroLabel.value)
            ?.apply()
    }

    fun stopPomodoro(completed: Boolean = false) {
        _pomodoroEndMs.value = 0L
        val sp = prefs
        val editor = sp?.edit()?.putLong(KEY_POMODORO_END, 0L)
        if (completed) {
            val today = todayKey()
            val prevCount = if (sp?.getString(KEY_POMODORO_DONE_DATE, "") == today) sp.getInt(KEY_POMODORO_DONE_TODAY, 0) else 0
            val nextCount = prevCount + 1
            _pomodoroDoneToday.value = nextCount
            editor?.putString(KEY_POMODORO_DONE_DATE, today)?.putInt(KEY_POMODORO_DONE_TODAY, nextCount)
        }
        editor?.apply()
    }

    // ─── Crash Shield Ring Buffer (zero secrets!) ───
    fun recordCrash(threadName: String, throwable: Throwable, fatal: Boolean) {
        val sp = prefs ?: return
        runCatching {
            val entry = CrashShieldEntry(
                timestamp = System.currentTimeMillis(),
                thread = threadName.take(40),
                type = throwable.javaClass.simpleName.ifBlank { "Throwable" }.take(60),
                message = (throwable.message ?: "No detail").replace(Regex("(AIza|ya29|AQ\\.)[A-Za-z0-9_.-]+"), "[REDACTED]").take(180),
                fatal = fatal
            )
            val next = (listOf(entry) + _crashLogs.value).take(MAX_CRASH_LOGS)
            _crashLogs.value = next
            val arr = JSONArray()
            next.forEach { e ->
                arr.put(JSONObject().apply {
                    put("ts", e.timestamp)
                    put("thread", e.thread)
                    put("type", e.type)
                    put("msg", e.message)
                    put("fatal", e.fatal)
                })
            }
            sp.edit().putString(KEY_CRASH_LOGS, arr.toString()).apply()
        }
    }

    fun clearCrashLogs() {
        _crashLogs.value = emptyList()
        prefs?.edit()?.remove(KEY_CRASH_LOGS)?.apply()
    }

    fun buildDiagnosticReport(context: Context): String {
        val tier = runCatching { DevicePerformanceManager.getTier(context).name }.getOrDefault("UNKNOWN")
        val net = inspectNetwork(context)
        val cacheBytes = runCatching { measureCacheBytes(context) }.getOrDefault(0L)
        val sb = StringBuilder()
        sb.appendLine("Social India Diagnostics")
        sb.appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE} / SDK ${Build.VERSION.SDK_INT})")
        sb.appendLine("Perf Tier: $tier | Network: ${net.label} | Cache: ${ProSuiteMath.formatBytes(cacheBytes)}")
        sb.appendLine("Upload Mode: ${_uploadMode.value.label} | Compact Chat: ${_compactChat.value}")
        sb.appendLine("Recorded Events: ${_crashLogs.value.size}")
        val fmt = SimpleDateFormat("MM-dd HH:mm:ss", Locale.US)
        _crashLogs.value.take(10).forEach { e ->
            sb.appendLine("[${fmt.format(Date(e.timestamp))}] ${if (e.fatal) "FATAL" else "GUARD"} ${e.type}: ${e.message}")
        }
        return sb.toString().trim()
    }

    // ─── Real Disk Cache Measurement & Safe Cleanup ───
    fun measureCacheBytes(context: Context): Long {
        fun dirSize(dir: File?): Long {
            if (dir == null || !dir.exists()) return 0L
            return try {
                dir.walkTopDown().maxDepth(5).filter { it.isFile }.sumOf { it.length() }
            } catch (_: Throwable) {
                0L
            }
        }
        return dirSize(context.cacheDir) + dirSize(context.externalCacheDir)
    }

    fun cleanCachesSafely(context: Context): Long {
        val before = measureCacheBytes(context)
        runCatching { DevicePerformanceManager.trimCachesSafely(context, aggressive = true) }
        fun deleteChildren(dir: File?) {
            if (dir == null || !dir.exists()) return
            dir.listFiles()?.forEach { child ->
                runCatching {
                    // Never delete datastore or auth preferences
                    if (!child.name.contains("datastore", ignoreCase = true) &&
                        !child.name.contains("prefs", ignoreCase = true)
                    ) {
                        child.deleteRecursively()
                    }
                }
            }
        }
        deleteChildren(context.cacheDir)
        deleteChildren(context.externalCacheDir)
        val after = measureCacheBytes(context)
        return (before - after).coerceAtLeast(0L)
    }

    fun inspectNetwork(context: Context): ProSuiteMath.NetworkGrade {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
                ?: return ProSuiteMath.NetworkGrade.OFFLINE
            val active = cm.activeNetwork ?: return ProSuiteMath.NetworkGrade.OFFLINE
            val caps = cm.getNetworkCapabilities(active) ?: return ProSuiteMath.NetworkGrade.OFFLINE
            val hasNet = caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            ProSuiteMath.classifyNetworkBandwidth(hasNet, caps.linkDownstreamBandwidthKbps)
        } catch (_: Throwable) {
            ProSuiteMath.NetworkGrade.OFFLINE
        }
    }

    // ─── Internal JSON Serialization ───
    private fun saveStringList(key: String, list: List<String>) {
        val arr = JSONArray()
        list.forEach { arr.put(it) }
        prefs?.edit()?.putString(key, arr.toString())?.apply()
    }

    private fun loadStringList(sp: SharedPreferences, key: String): List<String> = runCatching {
        val arr = JSONArray(sp.getString(key, "[]").orEmpty())
        (0 until arr.length()).mapNotNull { arr.optString(it).takeIf { s -> s.isNotBlank() } }
    }.getOrDefault(emptyList())

    private fun persistNotes(list: List<CreatorNote>) {
        val arr = JSONArray()
        list.forEach { n ->
            arr.put(JSONObject().apply {
                put("id", n.id)
                put("title", n.title)
                put("body", n.body)
                put("ts", n.updatedAt)
            })
        }
        prefs?.edit()?.putString(KEY_NOTES, arr.toString())?.apply()
    }

    private fun loadNotes(sp: SharedPreferences): List<CreatorNote> = runCatching {
        val arr = JSONArray(sp.getString(KEY_NOTES, "[]").orEmpty())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            CreatorNote(o.optString("id"), o.optString("title"), o.optString("body"), o.optLong("ts"))
        }
    }.getOrDefault(emptyList())

    private fun persistHabits(list: List<CreatorHabit>) {
        val arr = JSONArray()
        list.forEach { h ->
            arr.put(JSONObject().apply {
                put("id", h.id)
                put("title", h.title)
                put("last", h.lastCompletedDate)
                put("streak", h.streak)
            })
        }
        prefs?.edit()?.putString(KEY_HABITS, arr.toString())?.apply()
    }

    private fun loadHabits(sp: SharedPreferences): List<CreatorHabit> = runCatching {
        val arr = JSONArray(sp.getString(KEY_HABITS, "[]").orEmpty())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val title = o.optString("title")
            if (title.isBlank()) null
            else CreatorHabit(o.optString("id"), title, o.optString("last"), o.optInt("streak"))
        }
    }.getOrDefault(emptyList())

    private fun loadCrashLogs(sp: SharedPreferences): List<CrashShieldEntry> = runCatching {
        val arr = JSONArray(sp.getString(KEY_CRASH_LOGS, "[]").orEmpty())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            CrashShieldEntry(o.optLong("ts"), o.optString("thread"), o.optString("type"), o.optString("msg"), o.optBoolean("fatal"))
        }
    }.getOrDefault(emptyList())
}
