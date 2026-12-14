package com.example.repository

import android.content.Context
import com.example.api.ITunesTrack
import com.example.model.RepositoryManager
import com.example.utils.AudioColorUtils
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import org.json.JSONArray
import org.json.JSONObject

object SavedAudioRepository {
    private const val PREF_NAME = "socialindia_saved_audio_v1"
    private const val KEY_LIST = "saved_tracks"
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _savedTracks = MutableStateFlow<List<ITunesTrack>>(emptyList())
    val savedTracks: StateFlow<List<ITunesTrack>> = _savedTracks.asStateFlow()

    private val _savedKeys = MutableStateFlow<Set<String>>(emptySet())
    val savedKeys: StateFlow<Set<String>> = _savedKeys.asStateFlow()

    @Volatile
    private var loadedForUser = ""

    fun ensureLoaded(context: Context) {
        val uid = RepositoryManager.getCurrentUserId()
        if (loadedForUser == uid && _savedTracks.value.isNotEmpty()) return
        loadedForUser = uid

        val prefs = context.applicationContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        val raw = prefs.getString("${KEY_LIST}_$uid", null)
        if (!raw.isNullOrBlank()) {
            val parsed = parseJsonList(raw)
            _savedTracks.value = parsed
            _savedKeys.value = parsed.map { AudioColorUtils.trackStableKey(it) }.toSet()
        } else {
            _savedTracks.value = emptyList()
            _savedKeys.value = emptySet()
        }

        if (uid.isNotBlank() && uid != "anonymous_user") {
            scope.launch {
                try {
                    val snap = FirebaseFirestore.getInstance()
                        .collection("users").document(uid)
                        .collection("saved_audio")
                        .limit(80)
                        .get()
                        .await()
                    if (!snap.isEmpty) {
                        val remote = snap.documents.mapNotNull { doc ->
                            val name = doc.getString("name") ?: return@mapNotNull null
                            ITunesTrack(
                                id = doc.getLong("trackId") ?: doc.id.hashCode().toLong(),
                                name = name,
                                artistName = doc.getString("artistName") ?: "",
                                previewUrl = doc.getString("previewUrl") ?: "",
                                artworkUrl = doc.getString("artworkUrl") ?: "",
                                category = doc.getString("category") ?: "Saved",
                                durationSeconds = (doc.getLong("durationSeconds") ?: 30L).toInt()
                            )
                        }
                        if (remote.isNotEmpty()) {
                            _savedTracks.value = (remote + _savedTracks.value)
                                .distinctBy { AudioColorUtils.trackStableKey(it) }
                            _savedKeys.value = _savedTracks.value.map { AudioColorUtils.trackStableKey(it) }.toSet()
                            persistLocal(context.applicationContext, uid, _savedTracks.value)
                        }
                    }
                } catch (_: Exception) {}
            }
        }
    }

    fun isSaved(track: ITunesTrack): Boolean =
        _savedKeys.value.contains(AudioColorUtils.trackStableKey(track))

    fun toggleSave(context: Context, track: ITunesTrack): Boolean {
        ensureLoaded(context)
        val key = AudioColorUtils.trackStableKey(track)
        val cur = _savedTracks.value.toMutableList()
        val existingIdx = cur.indexOfFirst { AudioColorUtils.trackStableKey(it) == key }
        val nowSaved: Boolean
        if (existingIdx >= 0) {
            cur.removeAt(existingIdx)
            nowSaved = false
        } else {
            cur.add(0, track)
            nowSaved = true
        }
        _savedTracks.value = cur
        _savedKeys.value = cur.map { AudioColorUtils.trackStableKey(it) }.toSet()

        val uid = RepositoryManager.getCurrentUserId()
        persistLocal(context.applicationContext, uid, cur)

        if (uid.isNotBlank() && uid != "anonymous_user") {
            val docId = key.hashCode().toUInt().toString(16)
            scope.launch {
                try {
                    val col = FirebaseFirestore.getInstance()
                        .collection("users").document(uid)
                        .collection("saved_audio")
                    if (nowSaved) {
                        col.document(docId).set(
                            mapOf(
                                "trackId" to (track.id ?: 0L),
                                "name" to (track.name ?: "Audio"),
                                "artistName" to (track.artistName ?: ""),
                                "previewUrl" to (track.previewUrl ?: ""),
                                "artworkUrl" to (track.artworkUrl ?: ""),
                                "category" to (track.category ?: "Saved"),
                                "durationSeconds" to track.durationSeconds,
                                "savedAt" to System.currentTimeMillis()
                            )
                        ).await()
                    } else {
                        col.document(docId).delete().await()
                    }
                } catch (_: Exception) {}
            }
        }
        return nowSaved
    }

    private fun persistLocal(appContext: Context, uid: String, tracks: List<ITunesTrack>) {
        val arr = JSONArray()
        for (t in tracks.take(80)) {
            arr.put(JSONObject().apply {
                put("id", t.id ?: 0L)
                put("name", t.name.orEmpty())
                put("artistName", t.artistName.orEmpty())
                put("previewUrl", t.previewUrl.orEmpty())
                put("artworkUrl", t.artworkUrl.orEmpty())
                put("category", t.category.orEmpty())
                put("durationSeconds", t.durationSeconds)
            })
        }
        appContext.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
            .edit()
            .putString("${KEY_LIST}_$uid", arr.toString())
            .apply()
    }

    private fun parseJsonList(raw: String): List<ITunesTrack> = runCatching {
        val arr = JSONArray(raw)
        List(arr.length()) { idx ->
            val o = arr.getJSONObject(idx)
            ITunesTrack(
                id = o.optLong("id"),
                name = o.optString("name"),
                artistName = o.optString("artistName"),
                previewUrl = o.optString("previewUrl"),
                artworkUrl = o.optString("artworkUrl"),
                category = o.optString("category"),
                durationSeconds = o.optInt("durationSeconds", 30)
            )
        }
    }.getOrDefault(emptyList())
}
