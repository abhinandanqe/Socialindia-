package com.example.repository

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.net.Uri
import android.util.Log
import com.example.model.RepositoryManager
import com.example.utils.MediaResolver
import com.example.utils.VideoCacheManager
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

data class AppSoundConfig(
    val mainNotificationSoundUrl: String = "",
    val mainNotificationSoundName: String = "",
    val mainNotificationTitle: String = "",
    val mainNotificationBodyPrefix: String = "",
    val messengerReceiveSoundUrl: String = "",
    val messengerReceiveSoundName: String = "",
    val messengerSendSoundUrl: String = "",
    val messengerSendSoundName: String = "",
    val callIncomingSoundUrl: String = "",
    val callIncomingSoundName: String = "",
    val callOutgoingSoundUrl: String = "",
    val callOutgoingSoundName: String = "",
    val updatedAt: Long = 0L,
    val updatedBy: String = ""
)

/**
 * Real-time repository for Admin-configured app sounds and main notification settings
 * stored in Firestore `app_config/sound_settings` and pre-cached locally for instant playback.
 */
object AppSoundConfigRepository {
    private const val TAG = "AppSoundConfigRepo"
    private const val PREFS_NAME = "si_app_sound_config"
    private const val COLLECTION_CONFIG = "app_config"
    private const val DOC_SOUND_SETTINGS = "sound_settings"

    const val SLOT_MAIN_NOTIFICATION = "main_notification"
    const val SLOT_MESSENGER_RECEIVE = "messenger_receive"
    const val SLOT_MESSENGER_SEND = "messenger_send"
    const val SLOT_CALL_INCOMING = "call_incoming"
    const val SLOT_CALL_OUTGOING = "call_outgoing"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _configFlow = MutableStateFlow(AppSoundConfig())
    val configFlow: StateFlow<AppSoundConfig> = _configFlow.asStateFlow()

    @Volatile
    private var listenerRegistration: ListenerRegistration? = null

    @Volatile
    private var appContext: Context? = null

    fun startListening(context: Context) {
        val ctx = context.applicationContext
        appContext = ctx
        loadFromPrefs(ctx)
        if (listenerRegistration != null) return

        try {
            listenerRegistration = RepositoryManager.firestore
                .collection(COLLECTION_CONFIG)
                .document(DOC_SOUND_SETTINGS)
                .addSnapshotListener { snap, err ->
                    if (err != null) {
                        Log.w(TAG, "Sound config listener warning: ${err.message}")
                        return@addSnapshotListener
                    }
                    val next = if (snap != null && snap.exists()) {
                        AppSoundConfig(
                            mainNotificationSoundUrl = snap.getString("mainNotificationSoundUrl").orEmpty().trim(),
                            mainNotificationSoundName = snap.getString("mainNotificationSoundName").orEmpty().trim(),
                            mainNotificationTitle = snap.getString("mainNotificationTitle").orEmpty().trim(),
                            mainNotificationBodyPrefix = snap.getString("mainNotificationBodyPrefix").orEmpty().trim(),
                            messengerReceiveSoundUrl = snap.getString("messengerReceiveSoundUrl").orEmpty().trim(),
                            messengerReceiveSoundName = snap.getString("messengerReceiveSoundName").orEmpty().trim(),
                            messengerSendSoundUrl = snap.getString("messengerSendSoundUrl").orEmpty().trim(),
                            messengerSendSoundName = snap.getString("messengerSendSoundName").orEmpty().trim(),
                            callIncomingSoundUrl = snap.getString("callIncomingSoundUrl").orEmpty().trim(),
                            callIncomingSoundName = snap.getString("callIncomingSoundName").orEmpty().trim(),
                            callOutgoingSoundUrl = snap.getString("callOutgoingSoundUrl").orEmpty().trim(),
                            callOutgoingSoundName = snap.getString("callOutgoingSoundName").orEmpty().trim(),
                            updatedAt = com.example.utils.coerceTimestampMillis(snap.get("updatedAt")) ?: 0L,
                            updatedBy = snap.getString("updatedBy").orEmpty()
                        )
                    } else {
                        AppSoundConfig()
                    }
                    _configFlow.value = next
                    saveToPrefs(ctx, next)
                    syncAllCachedAudioFiles(ctx, next)
                }
        } catch (e: Exception) {
            Log.w(TAG, "Could not attach sound config listener: ${e.message}")
        }
    }

    suspend fun saveSoundConfig(config: AppSoundConfig): Result<Unit> = withContext(Dispatchers.IO) {
        try {
            val adminUid = RepositoryManager.getCurrentUserId()
            val payload = mapOf(
                "mainNotificationSoundUrl" to config.mainNotificationSoundUrl.trim(),
                "mainNotificationSoundName" to config.mainNotificationSoundName.trim(),
                "mainNotificationTitle" to config.mainNotificationTitle.trim(),
                "mainNotificationBodyPrefix" to config.mainNotificationBodyPrefix.trim(),
                "messengerReceiveSoundUrl" to config.messengerReceiveSoundUrl.trim(),
                "messengerReceiveSoundName" to config.messengerReceiveSoundName.trim(),
                "messengerSendSoundUrl" to config.messengerSendSoundUrl.trim(),
                "messengerSendSoundName" to config.messengerSendSoundName.trim(),
                "callIncomingSoundUrl" to config.callIncomingSoundUrl.trim(),
                "callIncomingSoundName" to config.callIncomingSoundName.trim(),
                "callOutgoingSoundUrl" to config.callOutgoingSoundUrl.trim(),
                "callOutgoingSoundName" to config.callOutgoingSoundName.trim(),
                "updatedAt" to System.currentTimeMillis(),
                "updatedBy" to adminUid
            )
            RepositoryManager.firestore
                .collection(COLLECTION_CONFIG)
                .document(DOC_SOUND_SETTINGS)
                .set(payload, SetOptions.merge())
                .await()

            appContext?.let { ctx ->
                _configFlow.value = config
                saveToPrefs(ctx, config)
                syncAllCachedAudioFiles(ctx, config)
            }
            Result.success(Unit)
        } catch (e: Exception) {
            Log.e(TAG, "Failed saving sound settings", e)
            Result.failure(e)
        }
    }

    fun getUrlForSlot(config: AppSoundConfig, slot: String): String = when (slot) {
        SLOT_MAIN_NOTIFICATION -> config.mainNotificationSoundUrl
        SLOT_MESSENGER_RECEIVE -> config.messengerReceiveSoundUrl
        SLOT_MESSENGER_SEND -> config.messengerSendSoundUrl
        SLOT_CALL_INCOMING -> config.callIncomingSoundUrl
        SLOT_CALL_OUTGOING -> config.callOutgoingSoundUrl
        else -> ""
    }

    fun formatMainNotificationTitle(defaultTitle: String): String {
        val overrideTitle = _configFlow.value.mainNotificationTitle.trim()
        return if (overrideTitle.isNotEmpty()) overrideTitle else defaultTitle
    }

    fun formatMainNotificationBody(defaultBody: String): String {
        val prefix = _configFlow.value.mainNotificationBodyPrefix.trim()
        return if (prefix.isNotEmpty()) "$prefix $defaultBody" else defaultBody
    }

    fun getCachedSoundFile(context: Context, slot: String): File? {
        val cfg = _configFlow.value
        val url = getUrlForSlot(cfg, slot).trim()
        if (url.isBlank()) return null
        val dir = File(context.applicationContext.cacheDir, "app_sounds")
        val target = File(dir, "$slot.audio")
        val urlMarker = File(dir, "$slot.url")
        if (target.exists() && target.length() > 128L && urlMarker.exists() && runCatching { urlMarker.readText() }.getOrNull() == url) {
            return target
        }
        // Trigger async download so subsequent plays hit local cache
        syncSlotFile(context.applicationContext, slot, url)
        return null
    }

    fun getConfiguredSoundUriOrNull(context: Context, slot: String): Uri? {
        val cached = getCachedSoundFile(context, slot) ?: return null
        return Uri.fromFile(cached)
    }

    @Volatile
    private var activeOneShotPlayer: MediaPlayer? = null

    fun playConfiguredSound(
        context: Context,
        slot: String,
        volume: Float = 0.85f,
        usage: Int = AudioAttributes.USAGE_NOTIFICATION,
        looping: Boolean = false,
        onFallback: () -> Unit
    ): MediaPlayer? {
        val ctx = context.applicationContext
        if (appContext == null) startListening(ctx)
        val cached = getCachedSoundFile(ctx, slot)
        if (cached == null) {
            onFallback()
            return null
        }
        return try {
            if (!looping) {
                activeOneShotPlayer?.let { old ->
                    runCatching { if (old.isPlaying) old.stop() }
                    runCatching { old.release() }
                }
                activeOneShotPlayer = null
            }
            val mp = MediaPlayer().apply {
                setAudioAttributes(
                    AudioAttributes.Builder()
                        .setContentType(
                            if (usage == AudioAttributes.USAGE_NOTIFICATION_RINGTONE)
                                AudioAttributes.CONTENT_TYPE_MUSIC
                            else AudioAttributes.CONTENT_TYPE_SONIFICATION
                        )
                        .setUsage(usage)
                        .build()
                )
                setDataSource(cached.absolutePath)
                isLooping = looping
                val v = volume.coerceIn(0f, 1f)
                setVolume(v, v)
                prepare()
                if (!looping) {
                    setOnCompletionListener { player ->
                        if (activeOneShotPlayer === player) activeOneShotPlayer = null
                        runCatching { player.release() }
                    }
                }
                setOnErrorListener { player, _, _ ->
                    if (activeOneShotPlayer === player) activeOneShotPlayer = null
                    runCatching { player.release() }
                    onFallback()
                    true
                }
                start()
            }
            if (!looping) {
                activeOneShotPlayer = mp
            }
            mp
        } catch (e: Exception) {
            Log.w(TAG, "Custom sound play failed for $slot, falling back: ${e.message}")
            onFallback()
            null
        }
    }

    private fun syncAllCachedAudioFiles(context: Context, cfg: AppSoundConfig) {
        syncSlotFile(context, SLOT_MAIN_NOTIFICATION, cfg.mainNotificationSoundUrl)
        syncSlotFile(context, SLOT_MESSENGER_RECEIVE, cfg.messengerReceiveSoundUrl)
        syncSlotFile(context, SLOT_MESSENGER_SEND, cfg.messengerSendSoundUrl)
        syncSlotFile(context, SLOT_CALL_INCOMING, cfg.callIncomingSoundUrl)
        syncSlotFile(context, SLOT_CALL_OUTGOING, cfg.callOutgoingSoundUrl)
    }

    private fun syncSlotFile(context: Context, slot: String, rawUrl: String) {
        val url = rawUrl.trim()
        val dir = File(context.cacheDir, "app_sounds")
        val target = File(dir, "$slot.audio")
        val marker = File(dir, "$slot.url")
        if (url.isBlank()) {
            runCatching { target.delete(); marker.delete() }
            return
        }
        if (target.exists() && target.length() > 128L && marker.exists() && runCatching { marker.readText() }.getOrNull() == url) {
            return
        }
        scope.launch {
            try {
                if (!dir.exists()) dir.mkdirs()
                val downloadUrl = MediaResolver.resolveVideoUrl(url).ifBlank { url }
                val req = Request.Builder().url(downloadUrl).get().build()
                VideoCacheManager.okHttpClient.newCall(req).execute().use { resp ->
                    if (resp.isSuccessful && resp.body != null) {
                        val tmp = File(dir, "$slot.tmp")
                        resp.body!!.byteStream().use { input ->
                            FileOutputStream(tmp).use { out ->
                                input.copyTo(out)
                            }
                        }
                        if (tmp.length() > 128L) {
                            tmp.copyTo(target, overwrite = true)
                            marker.writeText(url)
                        }
                        tmp.delete()
                    }
                }
            } catch (e: Exception) {
                Log.w(TAG, "Audio prefetch failed for $slot ($url): ${e.message}")
            }
        }
    }

    private fun loadFromPrefs(context: Context) {
        try {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            _configFlow.value = AppSoundConfig(
                mainNotificationSoundUrl = prefs.getString("mainNotificationSoundUrl", "").orEmpty(),
                mainNotificationSoundName = prefs.getString("mainNotificationSoundName", "").orEmpty(),
                mainNotificationTitle = prefs.getString("mainNotificationTitle", "").orEmpty(),
                mainNotificationBodyPrefix = prefs.getString("mainNotificationBodyPrefix", "").orEmpty(),
                messengerReceiveSoundUrl = prefs.getString("messengerReceiveSoundUrl", "").orEmpty(),
                messengerReceiveSoundName = prefs.getString("messengerReceiveSoundName", "").orEmpty(),
                messengerSendSoundUrl = prefs.getString("messengerSendSoundUrl", "").orEmpty(),
                messengerSendSoundName = prefs.getString("messengerSendSoundName", "").orEmpty(),
                callIncomingSoundUrl = prefs.getString("callIncomingSoundUrl", "").orEmpty(),
                callIncomingSoundName = prefs.getString("callIncomingSoundName", "").orEmpty(),
                callOutgoingSoundUrl = prefs.getString("callOutgoingSoundUrl", "").orEmpty(),
                callOutgoingSoundName = prefs.getString("callOutgoingSoundName", "").orEmpty(),
                updatedAt = prefs.getLong("updatedAt", 0L),
                updatedBy = prefs.getString("updatedBy", "").orEmpty()
            )
        } catch (_: Exception) {}
    }

    private fun saveToPrefs(context: Context, cfg: AppSoundConfig) {
        try {
            context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
                .putString("mainNotificationSoundUrl", cfg.mainNotificationSoundUrl)
                .putString("mainNotificationSoundName", cfg.mainNotificationSoundName)
                .putString("mainNotificationTitle", cfg.mainNotificationTitle)
                .putString("mainNotificationBodyPrefix", cfg.mainNotificationBodyPrefix)
                .putString("messengerReceiveSoundUrl", cfg.messengerReceiveSoundUrl)
                .putString("messengerReceiveSoundName", cfg.messengerReceiveSoundName)
                .putString("messengerSendSoundUrl", cfg.messengerSendSoundUrl)
                .putString("messengerSendSoundName", cfg.messengerSendSoundName)
                .putString("callIncomingSoundUrl", cfg.callIncomingSoundUrl)
                .putString("callIncomingSoundName", cfg.callIncomingSoundName)
                .putString("callOutgoingSoundUrl", cfg.callOutgoingSoundUrl)
                .putString("callOutgoingSoundName", cfg.callOutgoingSoundName)
                .putLong("updatedAt", cfg.updatedAt)
                .putString("updatedBy", cfg.updatedBy)
                .apply()
        } catch (_: Exception) {}
    }
}
