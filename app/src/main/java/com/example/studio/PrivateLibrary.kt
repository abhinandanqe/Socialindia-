@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.example.studio

import android.content.Context
import android.net.Uri
import android.util.Base64
import android.widget.MediaController
import android.widget.VideoView
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import coil.compose.AsyncImage
import coil.request.CachePolicy
import coil.request.ImageRequest
import com.example.BuildConfig
import com.example.model.RepositoryManager
import com.google.firebase.appcheck.FirebaseAppCheck
import java.io.File
import java.io.IOException
import java.util.Date
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.*
import kotlinx.coroutines.tasks.await
import okhttp3.*
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink

private val privateHttp by lazy {
    OkHttpClient.Builder()
        .followRedirects(false)
        .followSslRedirects(false)
        .retryOnConnectionFailure(false)
        .callTimeout(120, TimeUnit.SECONDS)
        .build()
}

private suspend fun privateRequest(
    path: String,
    request: Request.Builder,
    receive: (ResponseBody) -> Unit,
) {
    withContext(Dispatchers.IO) {
        if (!StudioClient.enabled) throw StudioError("Secure publishing is unavailable.")
        val user = RepositoryManager.auth.currentUser ?: throw StudioError("Sign in first")
        val auth = user.getIdToken(false).await().token ?: throw IOException()
        val attestation = FirebaseAppCheck.getInstance().getLimitedUseAppCheckToken().await().token
        val http =
            request
                .url("https://${BuildConfig.STUDIO_API_HOST}/v1/private/$path")
                .header("Authorization", "Bearer $auth")
                .header("X-Firebase-AppCheck", attestation)
                .build()
        ensureActive()
        if (RepositoryManager.auth.currentUser?.uid != user.uid)
            throw StudioError("Account changed")
        privateHttp.newCall(http).execute().use { response ->
            if (!response.isSuccessful)
                throw StudioError(
                    when (response.code) {
                        400,
                        413 -> "Choose one JPEG, PNG or MP4 up to 32 MB."
                        403 -> "Access unavailable. Check membership or creator permissions."
                        503 -> "Private storage is unavailable."
                        else -> "Unable to reach private media. Retry."
                    }
                )
            if (RepositoryManager.auth.currentUser?.uid != user.uid)
                throw StudioError("Account changed")
            receive(response.body ?: throw IOException())
        }
    }
}

private class UploadBody(val context: Context, val uri: Uri) : RequestBody() {
    override fun contentType() = "application/octet-stream".toMediaType()

    override fun writeTo(sink: BufferedSink) {
        val stream = context.contentResolver.openInputStream(uri) ?: throw IOException()
        stream.use {
            val chunk = ByteArray(65536)
            var size = 0
            while (true) {
                val count = it.read(chunk)
                if (count < 0) break
                size += count
                if (size > 32 * 1024 * 1024) throw IOException("File too large")
                sink.write(chunk, 0, count)
            }
        }
    }
}

@Composable
internal fun PrivatePublish(
    uri: Uri,
    kind: String,
    audience: String,
    title: String,
    cancel: () -> Unit,
    done: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val payload = title.trim().replace(Regex("\\s+"), " ").take(240).ifBlank { "New $kind" }
    var type by remember(kind) { mutableStateOf(kind) }
    val request = remember(uri, type, audience, payload) { UUID.randomUUID().toString() }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = { if (!busy) cancel() },
        title = { Text("Publish privately") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ExclusiveLabel(audience)
                Text(
                    "Only the selected file and caption will be shared in your profile library. Extra stickers, music and links are excluded."
                )
                Text(payload, maxLines = 3)
                if (kind == "reel" && !busy)
                    Choices(listOf("Reel", "Video"), if (type == "reel") "Reel" else "Video") {
                        type = it.lowercase()
                    }
                Caption("One JPEG, PNG or MP4 · 32 MB maximum")
                if (kind == "story") Caption("Story access expires in 24 hours.")
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
                if (error.isNotBlank()) Text(error, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    error = ""
                    scope.launch {
                        try {
                            val req =
                                Request.Builder()
                                    .header("X-Request", request)
                                    .header("X-Audience", audience)
                                    .header("X-Kind", type)
                                    .header(
                                        "X-Title",
                                        Base64.encodeToString(payload.toByteArray(), Base64.NO_WRAP),
                                    )
                                    .post(UploadBody(context, uri))
                            privateRequest("publish", req) {}
                            done()
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = e.feedback()
                        } finally {
                            busy = false
                        }
                    }
                },
            ) {
                Text(if (error.isBlank()) "Publish" else "Retry")
            }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = cancel) { Text("Cancel") } },
    )
}

@Composable
internal fun ExclusiveLabel(audience: String) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = Color(0xFF6532AC),
        contentColor = Color.White,
    ) {
        Row(Modifier.padding(10.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Icon(Icons.Rounded.Lock, null, Modifier.size(20.dp))
            Text(
                when (audience) {
                    "subscription" -> "Exclusive subscribers"
                    "close" -> "Close friends"
                    else -> "Followers"
                }
            )
        }
    }
}

@Composable
internal fun Library(owner: String, a: StudioActions, manage: Boolean) {
    var viewing by remember(owner) { mutableStateOf("") }
    Heading("Private library")
    Page("library", data("owner" to owner), a, "No private posts.") { row ->
        if (!row.optBoolean("hidden"))
            Panel {
                ExclusiveLabel(row.optString("audience"))
                Caption(row.optString("kind") + " · " + Date(row.optLong("at")))
                if (row.optBoolean("locked")) Text("Locked · Active subscription required")
                else {
                    Heading(row.label("title"))
                    Button(onClick = { viewing = row.getString("id") }) { Text("View media") }
                    if (manage)
                        OutlinedButton(
                            enabled = !a.busy,
                            onClick = {
                                a.send("removePrivate", data("target" to row.getString("id")))
                            },
                        ) {
                            Text("Remove access")
                        }
                }
            }
    }
    if (viewing.isNotBlank()) PrivateViewer(viewing) { viewing = "" }
}

@Composable
private fun PrivateViewer(id: String, close: () -> Unit) {
    val context = LocalContext.current
    var media by remember(id) { mutableStateOf<File?>(null) }
    var error by remember(id) { mutableStateOf("") }
    var retry by remember(id) { mutableIntStateOf(0) }
    var player by remember { mutableStateOf<VideoView?>(null) }
    val viewer = RepositoryManager.getCurrentUserId()
    DisposableEffect(id) {
        val listener =
            com.google.firebase.auth.FirebaseAuth.AuthStateListener {
                if (it.currentUser?.uid != viewer) close()
            }
        RepositoryManager.auth.addAuthStateListener(listener)
        onDispose {
            player?.stopPlayback()
            RepositoryManager.auth.removeAuthStateListener(listener)
        }
    }
    LaunchedEffect(id, retry) {
        var temp: File? = null
        try {
            error = ""
            val req =
                Request.Builder()
                    .post(
                        data("content" to id)
                            .toString()
                            .toRequestBody("application/json".toMediaType())
                    )
            privateRequest("view", req) { body ->
                val maxBytes = 33_554_432L
                val advertised = body.contentLength()
                if (advertised > maxBytes || advertised == 0L) throw IOException("Invalid media size")
                val video = body.contentType()?.type == "video"
                val output =
                    File.createTempFile(
                        "si-vault-",
                        if (video) ".mp4" else ".img",
                        context.cacheDir,
                    )
                temp = output
                body.byteStream().use { input ->
                    output.outputStream().use { out ->
                        val buffer = ByteArray(16 * 1024)
                        var total = 0L
                        while (true) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            total += read
                            if (total > maxBytes) throw IOException("Media exceeds 32 MiB limit")
                            out.write(buffer, 0, read)
                        }
                        if (total == 0L) throw IOException("Empty media body")
                    }
                }
            }
            ensureActive()
            media = temp
            awaitCancellation()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            error = e.feedback()
        } finally {
            temp?.delete()
        }
    }
    Dialog(
        onDismissRequest = close,
        properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
    ) {
        Surface(shape = MaterialTheme.shapes.large) {
            Column(Modifier.padding(12.dp)) {
                val f = media
                if (error.isNotBlank()) {
                    Text(error)
                    TextButton(
                        onClick = {
                            media = null
                            retry++
                        }
                    ) {
                        Text("Retry")
                    }
                } else if (f == null) CircularProgressIndicator()
                else if (f.extension == "mp4")
                    AndroidView(
                        factory = { ctx ->
                            VideoView(ctx).apply {
                                player = this
                                setMediaController(MediaController(ctx))
                                setOnErrorListener { _, _, _ ->
                                    error = "Unable to play video"
                                    true
                                }
                                setVideoPath(f.absolutePath)
                                start()
                            }
                        },
                        modifier = Modifier.fillMaxWidth().height(340.dp),
                    )
                else
                    AsyncImage(
                        model =
                            ImageRequest.Builder(context)
                                .data(f)
                                .memoryCachePolicy(CachePolicy.DISABLED)
                                .diskCachePolicy(CachePolicy.DISABLED)
                                .build(),
                        contentDescription = "Private photo",
                        onError = { error = "Unable to display image" },
                        modifier = Modifier.fillMaxWidth().height(340.dp),
                    )
                TextButton(onClick = close) { Text("Close") }
            }
        }
    }
}

@Composable
internal fun SubscriberEntry(owner: String) {
    if (!StudioClient.enabled || owner.isBlank()) return
    var open by remember(owner) { mutableStateOf(false) }
    OutlinedButton(onClick = { open = true }) { Text("Exclusive") }
    if (!open) return
    val a = actions()
    ModalBottomSheet(onDismissRequest = { open = false }) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Heading("Exclusive")
            Feedback(a)
            resource("benefits", data("owner" to owner), a.revision) { r ->
                val plan = r.optJSONObject("plan") ?: org.json.JSONObject()
                if (r.optBoolean("canJoin") || r.optBoolean("subscriber"))
                    Panel {
                        Heading(plan.label("title"))
                        Caption(plan.label("benefit"))
                        Caption(
                            r.label("subscribers") +
                                " subscriptions · Free · " +
                                plan.optInt("days") +
                                " days"
                        )
                        val joined = r.optBoolean("subscriber")
                        if (joined) {
                            if (r.optBoolean("active")) Status("★ Subscriber")
                            Text("Ends " + Date(r.optLong("expires")) + " · No auto-renewal")
                        }
                        Button(
                            enabled = !a.busy,
                            onClick = {
                                a.send(
                                    if (joined) "unsubscribe" else "subscribe",
                                    data("target" to owner),
                                )
                            },
                        ) {
                            Text(
                                if (joined) "Cancel subscription"
                                else if (r.optLong("expires") > 0) "Renew free"
                                else "Subscribe free"
                            )
                        }
                    }
            }
            Library(owner, a, false)
        }
    }
}
