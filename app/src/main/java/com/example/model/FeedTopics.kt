package com.example.model

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.Locale

internal data class FeedTopics(
    val more: List<String> = emptyList(),
    val less: List<String> = emptyList()
) {
    fun order(posts: List<Video>): List<Video> {
        if (more.isEmpty() && less.isEmpty()) return posts
        return posts.sortedByDescending { video ->
            val searchable = listOf(
                video.caption,
                video.description,
                video.tags.joinToString(" "),
                video.musicTrack,
                video.locationName
            ).joinToString(" ").lowercase(Locale.ROOT)
            when {
                less.any { searchable.contains(it) } -> -1
                more.any { searchable.contains(it) } -> 1
                else -> 0
            }
        }
    }

    companion object {
        fun parse(input: String): List<String> =
            input.split(',', '\n', '，')
                .asSequence()
                .map { it.trim().trimStart('#').trim().lowercase(Locale.ROOT).take(48) }
                .filter { it.isNotBlank() }
                .distinct()
                .take(20)
                .toList()

        fun from(data: Map<String, Any>?): FeedTopics {
            fun field(name: String): List<String> {
                val items = (data?.get(name) as? List<*>)
                    ?.filterIsInstance<String>()
                    ?.take(20)
                    ?.joinToString(",")
                    .orEmpty()
                return parse(items)
            }
            return FeedTopics(
                more = field("moreTopics"),
                less = field("lessTopics")
            )
        }
    }
}

internal fun feedTopics(uid: String): Flow<FeedTopics> = callbackFlow {
    if (uid.isBlank()) {
        trySend(FeedTopics())
        close()
        return@callbackFlow
    }
    val subscription = RepositoryManager.firestore
        .collection("users")
        .document(uid)
        .collection("settings")
        .document("privacy")
        .addSnapshotListener { doc: DocumentSnapshot?, error: FirebaseFirestoreException? ->
            val topics = if (error == null) {
                FeedTopics.from(doc?.data)
            } else {
                FeedTopics()
            }
            trySend(topics)
        }
    awaitClose { subscription.remove() }
}
