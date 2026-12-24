package com.example.repository

import android.content.Context
import android.util.Log
import com.example.model.RepositoryManager
import com.example.model.Story
import com.example.model.StoryUiModel
import com.example.utils.GlobalMediaSessionManager
import com.example.utils.MediaSource
import com.google.firebase.firestore.FirebaseFirestore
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
import java.util.Date
import java.util.concurrent.ConcurrentHashMap

enum class StoryRingKind {
    NONE,
    UPLOADING,
    CLOSE_FRIENDS_UNSEEN,
    UNSEEN,
    SEEN
}

data class StoryIndexEntry(
    val ownerId: String = "",
    val latestStoryAt: Long = 0L,
    val activeCount: Int = 0,
    val closeFriendsOnly: Boolean = false,
    val closeFriends: List<String> = emptyList(),
    val hiddenFrom: List<String> = emptyList(),
    val isPrivate: Boolean = false
)

data class StoryViewerLaunchRequest(
    val id: Long = System.nanoTime(),
    val ownerId: String,
    val boundsLeftPx: Float,
    val boundsTopPx: Float,
    val boundsSizePx: Float,
    val stories: List<StoryUiModel>,
    val initialIndex: Int
)

object StoryRingStateEvaluator {
    const val STORY_TTL_MS = 24L * 60L * 60L * 1000L

    fun isActiveStoryTime(
        latestStoryAtMs: Long,
        activeCount: Int,
        nowMs: Long = System.currentTimeMillis()
    ): Boolean {
        if (activeCount <= 0 || latestStoryAtMs <= 0L) return false
        return (nowMs - latestStoryAtMs) < STORY_TTL_MS
    }

    fun resolveRingState(
        ownerId: String,
        viewerId: String,
        entry: StoryIndexEntry?,
        lastSeenAtMs: Long,
        isUploading: Boolean,
        isBlocked: Boolean = false,
        nowMs: Long = System.currentTimeMillis()
    ): StoryRingKind {
        if (ownerId.isBlank()) return StoryRingKind.NONE
        if (isUploading) return StoryRingKind.UPLOADING
        if (isBlocked || entry == null) return StoryRingKind.NONE
        if (!isActiveStoryTime(entry.latestStoryAt, entry.activeCount, nowMs)) {
            return StoryRingKind.NONE
        }
        val isOwner = viewerId.isNotBlank() && viewerId == ownerId
        if (!isOwner) {
            if (viewerId.isNotBlank() && entry.hiddenFrom.contains(viewerId)) {
                return StoryRingKind.NONE
            }
            if (entry.closeFriendsOnly && (viewerId.isBlank() || !entry.closeFriends.contains(viewerId))) {
                return StoryRingKind.NONE
            }
        }
        if (lastSeenAtMs >= entry.latestStoryAt && entry.latestStoryAt > 0L) {
            return StoryRingKind.SEEN
        }
        return if (entry.closeFriendsOnly) StoryRingKind.CLOSE_FRIENDS_UNSEEN else StoryRingKind.UNSEEN
    }

    fun firstUnseenStoryIndex(
        stories: List<StoryUiModel>,
        lastSeenAtMs: Long
    ): Int {
        if (stories.isEmpty() || lastSeenAtMs <= 0L) return 0
        val idx = stories.indexOfFirst { it.timestamp > lastSeenAtMs }
        return if (idx >= 0) idx else 0
    }
}

/**
 * Single shared listener hub for ALL StoryAvatar rings app-wide:
 * - ONE listener on `storyIndex`
 * - ONE document listener on `storySeen/{viewerId}`
 * - Zero per-avatar Firestore queries
 */
object StoryRingIndexManager {
    private const val TAG = "StoryRingIndexManager"
    private val safeHandler = kotlinx.coroutines.CoroutineExceptionHandler { _, t ->
        Log.w(TAG, "Recovered StoryRingIndexManager error: ${t.message}")
    }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO + safeHandler)

    private val _indexMap = MutableStateFlow<Map<String, StoryIndexEntry>>(emptyMap())
    val indexMap: StateFlow<Map<String, StoryIndexEntry>> = _indexMap.asStateFlow()

    private val _seenMap = MutableStateFlow<Map<String, Long>>(emptyMap())
    val seenMap: StateFlow<Map<String, Long>> = _seenMap.asStateFlow()

    private val _uploadingOwners = MutableStateFlow<Set<String>>(emptySet())
    val uploadingOwners: StateFlow<Set<String>> = _uploadingOwners.asStateFlow()

    private val _blockedOwners = MutableStateFlow<Set<String>>(emptySet())
    val blockedOwners: StateFlow<Set<String>> = _blockedOwners.asStateFlow()

    private val _launchRequest = MutableStateFlow<StoryViewerLaunchRequest?>(null)
    val launchRequest: StateFlow<StoryViewerLaunchRequest?> = _launchRequest.asStateFlow()

    private val userMetaCache = ConcurrentHashMap<String, Pair<String, String>>()
    private val ownerStoriesCache = ConcurrentHashMap<String, List<StoryUiModel>>()
    private val trayStoriesFallback = ConcurrentHashMap<String, StoryIndexEntry>()

    @Volatile
    private var startedForViewerId: String? = null
    private var indexReg: ListenerRegistration? = null
    private var seenReg: ListenerRegistration? = null
    private var blockedReg: ListenerRegistration? = null

    fun ensureStarted(viewerId: String = RepositoryManager.getCurrentUserId()) {
        if (!RepositoryManager.isInitialized()) return
        val cleanViewer = viewerId.trim()
        if (startedForViewerId == cleanViewer && indexReg != null) return
        startedForViewerId = cleanViewer

        runCatching { indexReg?.remove() }
        runCatching { seenReg?.remove() }
        runCatching { blockedReg?.remove() }

        val db = try {
            FirebaseFirestore.getInstance()
        } catch (_: Throwable) {
            return
        }

        val now = System.currentTimeMillis()
        indexReg = try {
            db.collection("storyIndex")
                .whereGreaterThan("latestStoryAt", now - StoryRingStateEvaluator.STORY_TTL_MS)
                .addSnapshotListener { snap, err ->
                    if (err != null || snap == null) {
                        if (err != null) Log.w(TAG, "storyIndex listener error: ${err.message}")
                        return@addSnapshotListener
                    }
                    val parsed = LinkedHashMap<String, StoryIndexEntry>()
                    for (doc in snap.documents) {
                        val ownerId = doc.getString("ownerId")?.ifBlank { doc.id } ?: doc.id
                        val latest = com.example.utils.coerceTimestampMillis(doc.get("latestStoryAt")) ?: 0L
                        val count = (doc.getLong("activeCount") ?: 0L).toInt()
                        val cfOnly = doc.getBoolean("closeFriendsOnly") ?: false
                        val cf = (doc.get("closeFriends") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                        val hidden = (doc.get("hiddenFrom") as? List<*>)?.filterIsInstance<String>() ?: emptyList()
                        val isPriv = doc.getBoolean("isPrivate") ?: false
                        if (StoryRingStateEvaluator.isActiveStoryTime(latest, count)) {
                            parsed[ownerId] = StoryIndexEntry(
                                ownerId = ownerId,
                                latestStoryAt = latest,
                                activeCount = count,
                                closeFriendsOnly = cfOnly,
                                closeFriends = cf,
                                hiddenFrom = hidden,
                                isPrivate = isPriv
                            )
                        }
                    }
                    for ((k, v) in trayStoriesFallback) {
                        if (!parsed.containsKey(k) && StoryRingStateEvaluator.isActiveStoryTime(v.latestStoryAt, v.activeCount)) {
                            parsed[k] = v
                        }
                    }
                    _indexMap.value = parsed
                }
        } catch (_: Throwable) {
            null
        }

        if (cleanViewer.isNotBlank()) {
            seenReg = try {
                db.collection("storySeen").document(cleanViewer)
                    .addSnapshotListener { snap, err ->
                        if (err != null) return@addSnapshotListener
                        val raw = snap?.get("seenAt") as? Map<*, *> ?: emptyMap<Any?, Any?>()
                        val next = LinkedHashMap<String, Long>(raw.size)
                        for ((k, v) in raw) {
                            val key = k?.toString() ?: continue
                            val ts = (v as? Number)?.toLong() ?: continue
                            next[key] = ts
                        }
                        _seenMap.value = next
                    }
            } catch (_: Throwable) {
                null
            }

            blockedReg = try {
                db.collection("users").document(cleanViewer).collection("blockedUsers")
                    .addSnapshotListener { snap, err ->
                        if (err != null || snap == null) return@addSnapshotListener
                        _blockedOwners.value = snap.documents.map { it.id }.toSet()
                    }
            } catch (_: Throwable) {
                null
            }
        } else {
            _seenMap.value = emptyMap()
            _blockedOwners.value = emptySet()
        }
    }

    fun cacheUserMeta(userId: String, avatarUrl: String?, username: String?) {
        if (userId.isBlank()) return
        val existing = userMetaCache[userId]
        val nextUrl = avatarUrl?.trim()?.takeIf { it.isNotBlank() } ?: existing?.first.orEmpty()
        val nextName = username?.trim()?.takeIf { it.isNotBlank() } ?: existing?.second.orEmpty()
        if (nextUrl.isNotBlank() || nextName.isNotBlank()) {
            userMetaCache[userId] = nextUrl to nextName
        }
    }

    fun getCachedAvatar(userId: String): String = userMetaCache[userId]?.first.orEmpty()
    fun getCachedUsername(userId: String): String = userMetaCache[userId]?.second.orEmpty()

    fun setUploading(ownerId: String, isUploading: Boolean) {
        if (ownerId.isBlank()) return
        _uploadingOwners.value = if (isUploading) {
            _uploadingOwners.value + ownerId
        } else {
            _uploadingOwners.value - ownerId
        }
    }

    /**
     * Merges active stories already fetched by StoryViewModel so legacy stories without
     * a `storyIndex/{ownerId}` doc still display rings immediately without extra queries.
     */
    fun mergeTrayStories(stories: List<StoryUiModel>, viewerId: String = RepositoryManager.getCurrentUserId()) {
        val now = System.currentTimeMillis()
        val nonLive = stories.filter { !it.isLive && !StoryRingStateEvaluator.isActiveStoryTime(0L, 0).let { _ -> (now - it.timestamp) > StoryRingStateEvaluator.STORY_TTL_MS } }
        val grouped = nonLive.filter { !it.userId.isNullOrBlank() }.groupBy { it.userId.orEmpty() }

        val prevOwners = ownerStoriesCache.keys.toSet()
        for (old in prevOwners) {
            if (!grouped.containsKey(old)) {
                ownerStoriesCache.remove(old)
            }
        }

        val nextFallback = LinkedHashMap<String, StoryIndexEntry>()
        val nextSeenLocal = LinkedHashMap<String, Long>(_seenMap.value)
        var seenChanged = false

        for ((ownerId, ownerList) in grouped) {
            if (ownerId.isBlank() || ownerList.isEmpty()) continue
            val sortedAsc = ownerList.sortedBy { it.timestamp }
            ownerStoriesCache[ownerId] = sortedAsc
            sortedAsc.lastOrNull()?.let { latest ->
                cacheUserMeta(ownerId, latest.avatarUrl, latest.username)
            }
            val latestTs = sortedAsc.maxOfOrNull { it.timestamp } ?: now
            val cfOnly = sortedAsc.all { it.isCloseFriendsOnly }
            nextFallback[ownerId] = StoryIndexEntry(
                ownerId = ownerId,
                latestStoryAt = latestTs,
                activeCount = sortedAsc.size,
                closeFriendsOnly = cfOnly
            )
            if (viewerId.isNotBlank() && sortedAsc.all { it.viewers.contains(viewerId) }) {
                val curSeen = nextSeenLocal[ownerId] ?: 0L
                if (latestTs > curSeen) {
                    nextSeenLocal[ownerId] = latestTs
                    seenChanged = true
                }
            }
        }

        trayStoriesFallback.clear()
        trayStoriesFallback.putAll(nextFallback)
        if (seenChanged) {
            _seenMap.value = nextSeenLocal
        }

        val merged = LinkedHashMap<String, StoryIndexEntry>(_indexMap.value)
        for ((k, v) in nextFallback) {
            val cur = merged[k]
            if (cur == null || cur.latestStoryAt < v.latestStoryAt) {
                merged[k] = v
            }
        }
        _indexMap.value = merged
    }

    fun publishOwnerStoryIndex(
        ownerId: String,
        latestStoryAt: Long,
        activeCount: Int,
        closeFriendsOnly: Boolean = false,
        closeFriends: List<String> = emptyList(),
        hiddenFrom: List<String> = emptyList()
    ) {
        if (ownerId.isBlank()) return
        val entry = StoryIndexEntry(
            ownerId = ownerId,
            latestStoryAt = latestStoryAt,
            activeCount = activeCount,
            closeFriendsOnly = closeFriendsOnly,
            closeFriends = closeFriends,
            hiddenFrom = hiddenFrom
        )
        val merged = _indexMap.value.toMutableMap()
        if (activeCount <= 0) {
            merged.remove(ownerId)
            trayStoriesFallback.remove(ownerId)
        } else {
            merged[ownerId] = entry
            trayStoriesFallback[ownerId] = entry
        }
        _indexMap.value = merged

        scope.launch {
            try {
                val docRef = FirebaseFirestore.getInstance().collection("storyIndex").document(ownerId)
                if (activeCount <= 0) {
                    docRef.delete().await()
                } else {
                    docRef.set(
                        mapOf(
                            "ownerId" to ownerId,
                            "latestStoryAt" to latestStoryAt,
                            "activeCount" to activeCount,
                            "closeFriendsOnly" to closeFriendsOnly,
                            "closeFriends" to closeFriends,
                            "hiddenFrom" to hiddenFrom,
                            "updatedAt" to System.currentTimeMillis()
                        ),
                        SetOptions.merge()
                    ).await()
                }
            } catch (e: Exception) {
                Log.w(TAG, "publishOwnerStoryIndex failed: ${e.message}")
            }
        }
    }

    fun markStorySeen(viewerId: String, ownerId: String, storyTimestampMs: Long) {
        if (viewerId.isBlank() || ownerId.isBlank()) return
        val effectiveTs = maxOf(
            storyTimestampMs,
            _indexMap.value[ownerId]?.latestStoryAt ?: 0L
        ).coerceAtLeast(1L)
        val cur = _seenMap.value[ownerId] ?: 0L
        if (effectiveTs > cur) {
            _seenMap.value = _seenMap.value + (ownerId to effectiveTs)
        }
        scope.launch {
            try {
                FirebaseFirestore.getInstance()
                    .collection("storySeen")
                    .document(viewerId)
                    .set(mapOf("seenAt" to mapOf(ownerId to effectiveTs)), SetOptions.merge())
                    .await()
            } catch (e: Exception) {
                Log.w(TAG, "markStorySeen failed: ${e.message}")
            }
        }
    }

    fun openStoryFromAvatar(
        context: Context,
        ownerId: String,
        viewerId: String = RepositoryManager.getCurrentUserId(),
        boundsLeftPx: Float = 0f,
        boundsTopPx: Float = 0f,
        boundsSizePx: Float = 0f,
        onNoStoryFallback: () -> Unit = {}
    ) {
        if (ownerId.isBlank()) {
            onNoStoryFallback()
            return
        }
        GlobalMediaSessionManager.requestFocus(MediaSource.STORY, context)
        val cached = ownerStoriesCache[ownerId].orEmpty()
        val lastSeenAt = _seenMap.value[ownerId] ?: 0L
        if (cached.isNotEmpty()) {
            val idx = StoryRingStateEvaluator.firstUnseenStoryIndex(cached, lastSeenAt)
            _launchRequest.value = StoryViewerLaunchRequest(
                ownerId = ownerId,
                boundsLeftPx = boundsLeftPx,
                boundsTopPx = boundsTopPx,
                boundsSizePx = boundsSizePx,
                stories = cached,
                initialIndex = idx
            )
            markStorySeen(viewerId, ownerId, cached.maxOfOrNull { it.timestamp } ?: System.currentTimeMillis())
            return
        }

        scope.launch {
            val loaded = fetchOwnerActiveStories(ownerId, viewerId)
            if (loaded.isEmpty()) {
                GlobalMediaSessionManager.releaseFocus(MediaSource.STORY, context)
                kotlinx.coroutines.withContext(Dispatchers.Main) {
                    onNoStoryFallback()
                }
            } else {
                ownerStoriesCache[ownerId] = loaded
                val idx = StoryRingStateEvaluator.firstUnseenStoryIndex(loaded, lastSeenAt)
                _launchRequest.value = StoryViewerLaunchRequest(
                    ownerId = ownerId,
                    boundsLeftPx = boundsLeftPx,
                    boundsTopPx = boundsTopPx,
                    boundsSizePx = boundsSizePx,
                    stories = loaded,
                    initialIndex = idx
                )
                markStorySeen(viewerId, ownerId, loaded.maxOfOrNull { it.timestamp } ?: System.currentTimeMillis())
            }
        }
    }

    fun dismissStoryViewer(context: Context) {
        _launchRequest.value = null
        GlobalMediaSessionManager.releaseFocus(MediaSource.STORY, context)
    }

    private suspend fun fetchOwnerActiveStories(ownerId: String, viewerId: String): List<StoryUiModel> {
        return try {
            val db = FirebaseFirestore.getInstance()
            val now = System.currentTimeMillis()
            val userSnap = db.collection("users").document(ownerId).get().await()
            val userData = userSnap.data ?: emptyMap()
            val audience = StoryAudience.from(userData)
            if (audience.unavailable) return emptyList()
            val username = userSnap.getString("username") ?: getCachedUsername(ownerId).ifBlank { "User" }
            val avatar = userSnap.getString("profilePicUrl")?.ifBlank { userSnap.getString("avatarUrl") }
                ?: userSnap.getString("avatar_url")
                ?: getCachedAvatar(ownerId)
            val isVerified = userSnap.getBoolean("isVerified") ?: false
            val badgeUrl = userSnap.getString("verificationBadgeUrl") ?: ""
            val isFollowing = if (viewerId.isNotBlank() && viewerId != ownerId) {
                try {
                    db.collection("follows").document("${viewerId}_${ownerId}").get().await().exists()
                } catch (_: Exception) {
                    RepositoryManager.isFollowingCached(ownerId)
                }
            } else {
                true
            }
            if (audience.restricted && viewerId != ownerId && !isFollowing) return emptyList()

            val snap = db.collection("stories")
                .whereEqualTo("userId", ownerId)
                .get()
                .await()

            snap.documents.mapNotNull { doc ->
                val story = doc.storyRecord() ?: return@mapNotNull null
                if (!story.activeAt(now)) return@mapNotNull null
                if (!audience.allows(story, viewerId, following = isFollowing, blocked = false)) return@mapNotNull null
                val ts = story.timestamp?.time ?: now
                val stickersList = com.example.model.decodeStickers(story.stickersJson)
                StoryUiModel(
                    id = story.id,
                    username = username,
                    avatarUrl = avatar,
                    imageUrl = story.mediaUrl,
                    textOverlay = story.textOverlay,
                    timeAgo = "Just now",
                    mentionedUserId = story.mentionedUserId,
                    mentionedUsername = story.mentionedUsername,
                    userId = story.userId,
                    viewers = story.viewers,
                    likesCount = story.likesCount,
                    commentsCount = story.commentsCount,
                    isVerified = isVerified,
                    verificationBadgeUrl = badgeUrl,
                    timestamp = ts,
                    isLive = false,
                    isReback = story.isReback,
                    repostedPostId = story.repostedPostId,
                    musicTrackName = story.musicTrackName,
                    musicTrackArtist = story.musicTrackArtist,
                    musicTrackUrl = story.musicTrackUrl,
                    isCloseFriendsOnly = story.isCloseFriendsOnly,
                    stickers = stickersList,
                    isExclusiveContent = story.isExclusiveContent || (story.isPremium && story.premiumPrice > 0.0),
                    exclusivePrice = if (story.exclusivePrice > 0.0) story.exclusivePrice else story.premiumPrice,
                    teaserCaption = story.teaserCaption,
                    blurredThumbnailUrl = story.blurredThumbnailUrl.ifBlank { story.mediaUrl },
                    hasVaultMedia = story.hasVaultMedia,
                    unlockCount = story.unlockCount,
                    filterId = story.filterId.ifBlank { "normal" },
                    filterIntensity = story.filterIntensity.coerceIn(0f, 1f),
                    isFilterBaked = story.isFilterBaked
                )
            }.sortedBy { it.timestamp }
        } catch (e: Exception) {
            Log.w(TAG, "fetchOwnerActiveStories($ownerId) failed: ${e.message}")
            emptyList()
        }
    }
}
