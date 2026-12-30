package com.example.studio

import androidx.compose.runtime.*
import com.example.BuildConfig
import com.example.model.RepositoryManager
import com.example.model.Video
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.firestore.AggregateSource
import com.google.firebase.firestore.FieldPath
import java.io.IOException
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject

internal fun data(vararg fields: Pair<String, Any>): JSONObject =
    JSONObject().apply {
        fields.forEach { (name, value) -> put(name, value) }
    }

internal fun JSONObject.list(name: String = "rows"): List<JSONObject> {
    val array = optJSONArray(name) ?: return emptyList()
    return (0 until array.length()).mapNotNull { array.optJSONObject(it) }
}

internal fun JSONObject.label(name: String, fallback: String = "—") =
    if (isNull(name)) fallback else optString(name).ifBlank { fallback }

internal class StudioError(val text: String) : Exception()

internal fun Exception.feedback() =
    (this as? StudioError)?.text ?: "Studio is unavailable. Check your connection and retry."

internal object StudioClient {
    val enabled
        get() = BuildConfig.STUDIO_API_HOST.isNotBlank()

    private val http by lazy {
        OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .retryOnConnectionFailure(false)
            .callTimeout(16, TimeUnit.SECONDS)
            .build()
    }

    suspend fun call(op: String, body: JSONObject = JSONObject()): JSONObject = call(op, body, null)

    suspend fun call(op: String, body: JSONObject = JSONObject(), expectedUid:String?): JSONObject =
        withContext(Dispatchers.IO) {
            val user =
                RepositoryManager.auth.currentUser
                    ?: throw StudioError("Sign in to use Creator Studio")
            if (expectedUid != null && expectedUid != user.uid) throw StudioError("Account changed")
            if (!enabled) {
                val result = local(user.uid, op, body)
                if (RepositoryManager.auth.currentUser?.uid != user.uid)
                    throw StudioError("Account changed")
                return@withContext result
            }
            val token = user.getIdToken(false).await().token ?: throw StudioError("Sign in again")
            val check = FirebaseAppCheck.getInstance().getLimitedUseAppCheckToken().await().token
            val json = JSONObject(body.toString()).put("op", op)
            if (!json.has("request")) json.put("request", UUID.randomUUID().toString())
            val request =
                Request.Builder()
                    .url("https://${BuildConfig.STUDIO_API_HOST}/v1/studio")
                    .header("Authorization", "Bearer $token")
                    .header("X-Firebase-AppCheck", check)
                    .post(json.toString().toRequestBody("application/json".toMediaType()))
                    .build()
            ensureActive()
            if (RepositoryManager.auth.currentUser?.uid != user.uid)
                throw StudioError("Account changed")
            http.newCall(request).execute().use { response ->
                if (response.code >= 500 || response.code == 408 || response.code == 429)
                    throw IOException("Temporary Studio error")
                val rawBody = response.body?.string() ?: throw IOException()
                val result = try {
                    JSONObject(rawBody)
                } catch (_: Exception) {
                    if (!response.isSuccessful) throw StudioError("Try again later")
                    throw IOException("Invalid Studio response")
                }
                if (!response.isSuccessful)
                    throw StudioError(result.label("error", "Try again later"))
                if (RepositoryManager.auth.currentUser?.uid != user.uid)
                    throw StudioError("Account changed")
                result
            }
        }

    // No backend host configured: only the owner's existing read-only metrics.
    private suspend fun local(uid: String, op: String, body: JSONObject): JSONObject {
        val db = RepositoryManager.firestore
        if (op == "summary") {
            val followers =
                db.collection("follows")
                    .whereEqualTo("followingId", uid)
                    .count()
                    .get(AggregateSource.SERVER)
                    .await()
                    .count
            val field = com.google.firebase.firestore.AggregateField.sum("viewsCount")
            val summary = data("followers" to followers, "status" to "Setup needed")
            try {
                val total =
                    db.collection("posts")
                        .whereEqualTo("userId", uid)
                        .aggregate(field)
                        .get(AggregateSource.SERVER)
                        .await()
                        .getLong(field)
                if (total != null) summary.put("reportedViews", total)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                /* The aggregate index may still be building. */
            }
            return summary
        }
        if (op != "content") throw StudioError("Studio server setup is required for this feature.")
        var q = db.collection("posts").whereEqualTo("userId", uid).orderBy(FieldPath.documentId())
        body.optString("cursor").takeIf { it.isNotBlank() }?.let { q = q.startAfter(it) }
        val docs = q.limit(21).get().await().documents
        val rows = JSONArray()
        docs.take(20).forEach {
            rows.put(
                data(
                    "id" to it.id,
                    "title" to (it.getString("caption").orEmpty().take(100).ifBlank { "Post" }),
                    "type" to it.getString("mediaType").orEmpty(),
                    "reported" to (it.getLong("viewsCount") ?: 0L),
                )
            )
        }
        return data("rows" to rows, "more" to (docs.size > 20))
    }
}

@Composable
internal fun MeasurePlayback(
    video: Video,
    player: androidx.media3.common.Player?,
    active: Boolean,
) {
    if (
        !StudioClient.enabled ||
            !active ||
            player == null ||
            video.userId == RepositoryManager.getCurrentUserId()
    )
        return
    LaunchedEffect(video.id, player) {
        try {
            delay(1500)
            if (!player.isPlaying) return@LaunchedEffect
            val session = UUID.randomUUID().toString()
            StudioClient.call("start", data("post" to video.id, "request" to session))
            while (isActive) {
                repeat(10) {
                    val position = player.currentPosition
                    delay(1000)
                    if (!player.isPlaying || player.currentPosition == position)
                        return@LaunchedEffect
                }
                val r = StudioClient.call("tick", data("post" to video.id, "session" to session))
                if (r.optBoolean("stop")) return@LaunchedEffect
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            /* Metrics must never interrupt media. */
        }
    }
}
