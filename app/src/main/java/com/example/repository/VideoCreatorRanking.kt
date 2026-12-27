package com.example.repository

import com.example.model.LeaderboardEntry
import com.example.model.RepositoryManager
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.math.BigDecimal

// Only finalized per-content metrics are authoritative. lastUpdated isn't an earning date.
internal class VideoCreatorRanking {
    private val totals = mutableMapOf<String, BigDecimal>()
    private val seen = hashSetOf<Pair<String, String>>()

    fun add(documentId: String, data: Map<String, Any?>) {
        val creator = (data["creatorId"] as? String)?.trim().orEmpty()
        if (creator.isBlank() || creator == "anonymous_user" || '/' in creator) return
        val type = (data["mediaType"] as? String)?.trim()?.lowercase()
        if (type != "video" && type != "reel") return
        if (data["isArchived"] == true || data["isRemovedByAdmin"] == true ||
            data["isDeleted"] == true || data["isTrialReel"] == true ||
            data["isPrivate"] == true || data["closeFriendsOnly"] == true) return
        if (data["visibility"] != null && !data["visibility"].toString().equals("public", true)) return
        val value = (data["finalizedEarnings"] as? Number)?.toString()?.toBigDecimalOrNull() ?: return
        if (value.signum() <= 0) return
        val post = (data["postId"] as? String)?.trim().orEmpty().ifBlank { documentId }
        if (post.isBlank() || !seen.add(creator to post)) return
        totals[creator] = (totals[creator] ?: BigDecimal.ZERO) + value
    }

    // Return IDs only. No actual earnings on the public profile or leaderboard.
    fun orderedIds(): List<String> = totals.keys.sortedWith(
        compareByDescending<String> { totals.getValue(it) }.thenBy { it }
    )
}

internal fun publicRankProfile(data: Map<String, Any?>, viewer: String): Boolean {
    val privacy = StoryAudience.from(data)
    return !privacy.unavailable && !privacy.restricted && viewer !in privacy.hidden &&
        data["hideFromLeaderboard"] != true
}

internal suspend fun fetchVideoCreators(
    db: FirebaseFirestore,
    viewer: String,
    verified: (DocumentSnapshot) -> Boolean
): List<LeaderboardEntry> = withContext(Dispatchers.IO) {
    require(viewer.isNotBlank() && viewer != "anonymous_user")
    val users = db.collection("users")
    val me = users.document(viewer)
    val banned = mutableSetOf<String>()
    val myData = me.get(Source.SERVER).await().data.orEmpty()
    for (key in listOf("blockedUsers", "blockedUserIds")) {
        (myData[key] as? List<*>)?.filterIsInstanceTo<String, MutableSet<String>>(banned)
    }
    for (key in listOf("blockedUsers", "blocked_users", "hidden_creators")) {
        me.collection(key).get(Source.SERVER).await().documents.forEach { banned.add(it.id) }
    }

    val ranking = VideoCreatorRanking()
    val query = db.collection("content_monetization")
        .whereGreaterThan("finalizedEarnings", 0.0)
        .orderBy("finalizedEarnings", com.google.firebase.firestore.Query.Direction.DESCENDING)
        .limit(200)
    var cursor: DocumentSnapshot? = null
    do {
        val page = (cursor?.let { query.startAfter(it) } ?: query).get(Source.SERVER).await()
        page.documents.forEach { doc -> doc.data?.let { ranking.add(doc.id, it) } }
        cursor = if (page.size() == 200) page.documents.last() else null
    } while (cursor != null)

    val rows = mutableListOf<LeaderboardEntry>()
    for (chunk in ranking.orderedIds().filterNot { it in banned }.chunked(10)) {
        val profiles = users.whereIn(FieldPath.documentId(), chunk).get(Source.SERVER).await()
            .documents.associateBy { it.id }
        for (id in chunk) {
            if (rows.size >= 30) break
            val doc = profiles[id] ?: continue
            if (!publicRankProfile(doc.data ?: continue, viewer)) continue
            val name = doc.getString("username")?.trim()?.takeIf { it.isNotBlank() } ?: continue
            val rank = rows.size + 1
            rows.add(LeaderboardEntry(
                userId = id, username = name, rank = rank,
                avatarUrl = doc.getString("avatar_url") ?: doc.getString("profilePicUrl").orEmpty(),
                isVerified = verified(doc),
                verificationBadgeUrl = doc.getString("verificationBadgeUrl").orEmpty(),
                equippedFrameId = doc.getString("equippedFrameId").orEmpty(),
                metricLabel = "Video creator",
                supporterBadge = if (rank <= 10) "TOP_SUPPORTER" else ""
            ))
        }
        if (rows.size >= 30) break
    }
    check(viewer == RepositoryManager.getCurrentUserId())
    rows
}
