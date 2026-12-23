package com.example.model

import com.example.filters.InstagramFilterCatalog
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.tasks.await
import kotlinx.serialization.json.Json

internal const val EDIT_WINDOW = 900_000L

private val storyParser = Json {
    ignoreUnknownKeys = true
}

internal fun decodeStickers(raw: String): List<StorySticker> {
    if (raw.isBlank()) return emptyList()
    return runCatching {
        storyParser.decodeFromString<List<StorySticker>>(raw)
    }.getOrDefault(emptyList())
}

internal fun storyEditable(owner: String?, viewer: String, created: Long, now: Long): Boolean {
    return viewer.isNotBlank() &&
        viewer != "anonymous_user" &&
        owner == viewer &&
        created > 0L &&
        now >= created &&
        (now - created) < EDIT_WINDOW
}

internal suspend fun saveStoryChanges(
    story: StoryUiModel,
    caption: String,
    filter: String
): StoryUiModel {
    val auth = FirebaseAuth.getInstance()
    val uid = requireNotNull(auth.currentUser?.uid) { "User must be signed in" }
    require(story.id.isNotBlank() && !story.id.contains('/') && story.userId == uid)
    val ref = FirebaseFirestore.getInstance().collection("stories").document(story.id)
    val text = caption.trim()
    require(text.length <= 2200)
    val changeFilter = !story.isFilterBaked && filter != story.filterId
    if (changeFilter) {
        require(InstagramFilterCatalog.presets.any { it.id == filter })
    }

    return ref.firestore.runTransaction { tx ->
        val doc = tx.get(ref)
        val now = System.currentTimeMillis()
        val canEdit = doc.exists() &&
            auth.currentUser?.uid == uid &&
            storyEditable(doc.getString("userId"), uid, doc.getDate("timestamp")?.time ?: 0L, now)
        check(canEdit) { "expired" }

        val validStory = doc.getBoolean("isRemovedByAdmin") != true &&
            doc.getBoolean("isDeleted") != true &&
            doc.getBoolean("isArchived") != true &&
            doc.getBoolean("hasVaultMedia") != true &&
            doc.getBoolean("isExclusiveContent") != true &&
            doc.getBoolean("isPremium") != true &&
            (doc.getDate("expireAt")?.time ?: Long.MAX_VALUE) > now
        check(validStory)
        check((doc.getString("textOverlay") ?: "") == story.textOverlay) { "stale" }

        val changes = hashMapOf<String, Any>(
            "textOverlay" to text,
            "editedAt" to FieldValue.serverTimestamp()
        )
        if (changeFilter) {
            val remoteFilter = doc.getString("filterId").orEmpty().ifBlank { InstagramFilterCatalog.ORIGINAL_ID }
            check(doc.getBoolean("isFilterBaked") != true && remoteFilter == story.filterId) { "stale" }
            changes["filterId"] = filter
            changes["filterIntensity"] = 1.0
        }
        tx.update(ref, changes)
        story.copy(
            textOverlay = text,
            filterId = if (changeFilter) filter else story.filterId,
            filterIntensity = if (changeFilter) 1.0f else story.filterIntensity
        )
    }.await()
}
