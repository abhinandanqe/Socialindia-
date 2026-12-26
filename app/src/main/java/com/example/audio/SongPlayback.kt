package com.example.audio

import android.app.Activity
import android.content.ComponentName
import android.content.Context
import android.widget.Toast
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.media3.common.*
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.utils.GlobalAudioPreviewManager
import com.example.utils.MediaResolver
import java.net.URI
import java.util.UUID

internal fun httpsSong(raw: String): String? = runCatching {
    val uri = URI(raw.trim())
    uri.toString().takeIf { uri.scheme.equals("https", true) && !uri.host.isNullOrBlank() && uri.userInfo == null }
}.getOrNull()

internal fun requestedPlayback(ready: Boolean, state: Int, failed: Boolean) =
    ready && !failed && state != Player.STATE_IDLE && state != Player.STATE_ENDED

internal class SongPlayback(
    private val context: Context,
    private val url: String,
    private val title: String,
    private val artist: String
) : Player.Listener {
    private val id = UUID.nameUUIDFromBytes(url.toByteArray()).toString()
    private var connection by mutableStateOf<MediaController?>(null)
    var active by mutableStateOf(false)
        private set
    var playing by mutableStateOf(false)
        private set
    val controller: MediaController? get() = connection.takeIf { active }

    fun attach(player: MediaController) {
        connection = player
        player.addListener(this)
        update(player)
    }

    fun detach(leaving: Boolean) {
        connection?.let {
            it.removeListener(this)
            if (leaving && it.isConnected && it.currentMediaItem?.mediaId == id) {
                it.pause()
                it.clearMediaItems()
            }
        }
        connection = null
    }

    private fun update(player: Player) {
        active = player.currentMediaItem?.mediaId == id
        playing = active && requestedPlayback(player.playWhenReady, player.playbackState, player.playerError != null)
    }

    override fun onEvents(player: Player, events: Player.Events) = update(player)

    override fun onPlayerError(error: PlaybackException) {
        if (active) unavailable()
    }

    private fun unavailable() {
        Toast.makeText(context, "Couldn't play this audio. Tap to retry.", Toast.LENGTH_SHORT).show()
    }

    fun toggle() {
        val player = connection?.takeIf { it.isConnected } ?: return unavailable()
        if (playing) {
            player.pause()
            return
        }
        GlobalAudioPreviewManager.stop()
        if (player.currentMediaItem?.mediaId != id) {
            val metadata = MediaMetadata.Builder().setTitle(title).setArtist(artist).build()
            player.setMediaItem(MediaItem.Builder().setMediaId(id).setUri(url).setMediaMetadata(metadata).build())
        }
        if (player.playbackState == Player.STATE_ENDED) player.seekTo(0)
        if (player.playbackState == Player.STATE_IDLE) player.prepare()
        player.play()
    }
}

@Composable
internal fun rememberSongPlayback(rawUrl: String, title: String, artist: String): SongPlayback {
    val context = LocalContext.current
    val app = context.applicationContext
    val url = remember(rawUrl) {
        val driveId = MediaResolver.extractGoogleDriveFileId(rawUrl)
        httpsSong(driveId?.let { MediaResolver.buildDriveVideoUrl(it) } ?: rawUrl).orEmpty()
    }
    val controls = remember(app, url, title, artist) { SongPlayback(app, url, title, artist) }
    DisposableEffect(controls) {
        if (url.isEmpty()) return@DisposableEffect onDispose {}
        val token = SessionToken(app, ComponentName(app, SongPlaybackService::class.java))
        val future = MediaController.Builder(app, token).buildAsync()
        var disposed = false
        future.addListener({
            if (!disposed) runCatching { future.get() }.getOrNull()?.let(controls::attach)
        }, ContextCompat.getMainExecutor(app))
        // Home and lock do not dispose the screen. Closing the music UI ends its playback.
        onDispose {
            disposed = true
            controls.detach((context as? Activity)?.isChangingConfigurations != true)
            MediaController.releaseFuture(future)
        }
    }
    return controls
}
