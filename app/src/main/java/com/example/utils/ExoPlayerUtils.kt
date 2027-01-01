package com.example.utils

import android.content.Context
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.exoplayer.mediacodec.MediaCodecSelector
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.common.MediaItem
import android.net.Uri

object ExoPlayerUtils {

    fun isEmulator(): Boolean {
        val fingerprint = android.os.Build.FINGERPRINT
        val model = android.os.Build.MODEL
        val manufacturer = android.os.Build.MANUFACTURER
        val brand = android.os.Build.BRAND
        val device = android.os.Build.DEVICE
        val product = android.os.Build.PRODUCT
        val hardware = android.os.Build.HARDWARE
        return (fingerprint.startsWith("generic")
                || fingerprint.startsWith("unknown")
                || model.contains("google_sdk", ignoreCase = true)
                || model.contains("Emulator", ignoreCase = true)
                || model.contains("Android SDK built for", ignoreCase = true)
                || manufacturer.contains("Genymotion", ignoreCase = true)
                || (brand.startsWith("generic") && device.startsWith("generic"))
                || "google_sdk".equals(product, ignoreCase = true)
                || product.contains("sdk_gphone", ignoreCase = true)
                || hardware.contains("goldfish", ignoreCase = true)
                || hardware.contains("ranchu", ignoreCase = true))
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    private fun getEmulatorDecoders(mimeType: String): List<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> {
        val codecNames = when (mimeType.lowercase()) {
            "video/avc", "video/mp4v-es" -> listOf("OMX.google.h264.decoder", "c2.goldfish.h264.decoder", "c2.android.avc.decoder")
            "video/hevc" -> listOf("OMX.google.hevc.decoder", "c2.goldfish.hevc.decoder", "c2.android.hevc.decoder")
            "video/x-vnd.on2.vp9" -> listOf("OMX.google.vp9.decoder", "c2.goldfish.vp9.decoder", "c2.android.vp9.decoder")
            "video/x-vnd.on2.vp8" -> listOf("OMX.google.vp8.decoder", "c2.goldfish.vp8.decoder", "c2.android.vp8.decoder")
            "video/av01" -> listOf("OMX.google.av1.decoder", "c2.android.av1.decoder")
            "audio/mp4a-latm" -> listOf("OMX.google.aac.decoder", "c2.android.aac.decoder")
            "audio/mpeg", "audio/mp3" -> listOf("OMX.google.mp3.decoder", "c2.android.mp3.decoder")
            "audio/opus" -> listOf("OMX.google.opus.decoder", "c2.android.opus.decoder")
            "audio/flac" -> listOf("OMX.google.flac.decoder", "c2.android.flac.decoder")
            "audio/vorbis" -> listOf("OMX.google.vorbis.decoder", "c2.android.vorbis.decoder")
            else -> emptyList()
        }
        if (codecNames.isEmpty()) return emptyList()

        return codecNames.mapNotNull { name ->
            try {
                androidx.media3.exoplayer.mediacodec.MediaCodecInfo.newInstance(
                    name,
                    mimeType,
                    mimeType,
                    null,
                    false,
                    true,
                    false,
                    false,
                    false
                )
            } catch (_: Throwable) {
                null
            }
        }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun createExoPlayer(
        context: Context,
        isMusic: Boolean = false,
        forceSoftwareDecoder: Boolean = false
    ): ExoPlayer {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(if (isMusic) C.AUDIO_CONTENT_TYPE_MUSIC else C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        // Hardware acceleration: Use MediaCodecSelector.DEFAULT on physical mobile devices so Qualcomm, MediaTek,
        // and Exynos hardware video decoders run at full 60fps with zero lag.
        // Fall back to software decoders on emulators or after a hardware decoder failure (prevents black video screen).
        val safeCodecSelector = if (forceSoftwareDecoder || isEmulator()) {
            MediaCodecSelector { mimeType, requiresSecureDecoder, requiresTunnelingDecoder ->
                val systemDecoders = try {
                    MediaCodecSelector.DEFAULT.getDecoderInfos(mimeType, requiresSecureDecoder, requiresTunnelingDecoder)
                } catch (_: Throwable) {
                    emptyList()
                }

                if (systemDecoders.isNotEmpty()) {
                    systemDecoders.sortedWith(
                        compareByDescending<androidx.media3.exoplayer.mediacodec.MediaCodecInfo> {
                            it.name.startsWith("c2.android", ignoreCase = true) || it.name.startsWith("OMX.google", ignoreCase = true)
                        }.thenByDescending {
                            it.softwareOnly
                        }.thenByDescending {
                            it.name.contains("goldfish", ignoreCase = true)
                        }.thenByDescending {
                            it.name.startsWith("OMX", ignoreCase = true)
                        }
                    )
                } else {
                    getEmulatorDecoders(mimeType)
                }
            }
        } else {
            MediaCodecSelector.DEFAULT
        }

        val renderersFactory = object : DefaultRenderersFactory(context) {
            override fun buildVideoRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                eventHandler: android.os.Handler,
                eventListener: androidx.media3.exoplayer.video.VideoRendererEventListener,
                allowedVideoJoiningTimeMs: Long,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
                if (!isMusic) {
                    super.buildVideoRenderers(
                        context,
                        DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF,
                        safeCodecSelector,
                        true, // enableDecoderFallback
                        eventHandler,
                        eventListener,
                        allowedVideoJoiningTimeMs,
                        out
                    )
                }
            }

            override fun buildAudioRenderers(
                context: Context,
                extensionRendererMode: Int,
                mediaCodecSelector: MediaCodecSelector,
                enableDecoderFallback: Boolean,
                audioSink: androidx.media3.exoplayer.audio.AudioSink,
                eventHandler: android.os.Handler,
                eventListener: androidx.media3.exoplayer.audio.AudioRendererEventListener,
                out: java.util.ArrayList<androidx.media3.exoplayer.Renderer>
            ) {
                super.buildAudioRenderers(
                    context,
                    DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF,
                    safeCodecSelector,
                    true, // enableDecoderFallback
                    audioSink,
                    eventHandler,
                    eventListener,
                    out
                )
            }
        }.apply {
            setEnableDecoderFallback(true)
            setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_OFF)
        }

        // Smart DataSource Factory: Local files & content URIs (camera recordings, gallery video preview)
        // bypass CacheDataSource to prevent SimpleCache locking/errors and guarantee instant playback.
        val baseHttpFactory = androidx.media3.datasource.DefaultHttpDataSource.Factory()
            .setAllowCrossProtocolRedirects(true)
            .setConnectTimeoutMs(7000)
            .setReadTimeoutMs(10000)
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
        val defaultLocalFactory = androidx.media3.datasource.DefaultDataSource.Factory(context, baseHttpFactory)
        val remoteCacheFactory = VideoCacheManager.createCacheDataSourceFactory(context)
        val smartDataSourceFactory = androidx.media3.datasource.DataSource.Factory {
            object : androidx.media3.datasource.DataSource {
                private var activeSource: androidx.media3.datasource.DataSource? = null
                private val transferListeners = mutableListOf<androidx.media3.datasource.TransferListener>()

                override fun addTransferListener(transferListener: androidx.media3.datasource.TransferListener) {
                    if (!transferListeners.contains(transferListener)) {
                        transferListeners.add(transferListener)
                    }
                    activeSource?.addTransferListener(transferListener)
                }

                override fun open(dataSpec: androidx.media3.datasource.DataSpec): Long {
                    val scheme = dataSpec.uri.scheme?.lowercase()
                    val src = if (scheme == "http" || scheme == "https") {
                        remoteCacheFactory.createDataSource()
                    } else {
                        defaultLocalFactory.createDataSource()
                    }
                    transferListeners.forEach { src.addTransferListener(it) }
                    activeSource = src
                    return src.open(dataSpec)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    return activeSource?.read(buffer, offset, length) ?: -1
                }

                override fun getUri(): android.net.Uri? {
                    return activeSource?.uri
                }

                override fun getResponseHeaders(): Map<String, List<String>> {
                    return activeSource?.responseHeaders ?: emptyMap()
                }

                override fun close() {
                    try {
                        activeSource?.close()
                    } finally {
                        activeSource = null
                    }
                }
            }
        }

        val extractorsFactory = androidx.media3.extractor.DefaultExtractorsFactory()
            .setConstantBitrateSeekingEnabled(true)
            .setConstantBitrateSeekingAlwaysEnabled(false)
        val mediaSourceFactory = DefaultMediaSourceFactory(smartDataSourceFactory, extractorsFactory)

        val constrained = DevicePerformanceManager.isConstrained(context) || ultraSafeSingleDecoder || customBufferPreset == "eco"
        val minBuf = when (customBufferPreset) {
            "instant" -> if (constrained) 1200 else 1800
            "eco" -> 1200
            else -> DevicePerformanceManager.exoMinBufferMs(context)
        }
        val maxBuf = when (customBufferPreset) {
            "instant" -> if (constrained) 4500 else 10_000
            "eco" -> 3500
            else -> DevicePerformanceManager.exoMaxBufferMs(context)
        }
        val loadControl = androidx.media3.exoplayer.DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                minBuf,
                maxBuf,
                if (constrained) 220 else 250,
                if (constrained) 450 else 500
            )
            .setTargetBufferBytes(DevicePerformanceManager.exoTargetBufferBytes(context))
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        val player = ExoPlayer.Builder(context, renderersFactory)
            .setMediaSourceFactory(mediaSourceFactory)
            .setAudioAttributes(audioAttributes, false)
            .setLoadControl(loadControl)
            .build()
            .apply {
                volume = 1.0f
                trackSelectionParameters = trackSelectionParameters
                    .buildUpon()
                    .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                    .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                    .clearVideoSizeConstraints()
                    .setMaxVideoBitrate(if (constrained) 2_200_000 else Int.MAX_VALUE)
                    .build()
            }
            
        addRecoveryListener(player)
        return player
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun createMediaSource(context: Context, url: String): androidx.media3.exoplayer.source.MediaSource {
        val dataSourceFactory = VideoCacheManager.createCacheDataSourceFactory(context)
        return ProgressiveMediaSource.Factory(dataSourceFactory)
            .createMediaSource(MediaItem.fromUri(Uri.parse(url)))
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun createTexturePlayerView(context: Context, initialResizeMode: Int = androidx.media3.ui.AspectRatioFrameLayout.RESIZE_MODE_FIT): androidx.media3.ui.PlayerView {
        val playerView = try {
            val view = android.view.LayoutInflater.from(context).inflate(com.example.R.layout.texture_player_view, null, false) as androidx.media3.ui.PlayerView
            view.apply {
                useController = false
                resizeMode = initialResizeMode
                setKeepContentOnPlayerReset(false)
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
        } catch (e: Exception) {
            androidx.media3.ui.PlayerView(context).apply {
                useController = false
                resizeMode = initialResizeMode
                setKeepContentOnPlayerReset(false)
                setShutterBackgroundColor(android.graphics.Color.TRANSPARENT)
                setBackgroundColor(android.graphics.Color.TRANSPARENT)
            }
        }
        return playerView.apply {
            clipChildren = true
            clipToPadding = true
            clipToOutline = true
            outlineProvider = android.view.ViewOutlineProvider.BOUNDS
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                importantForAutofill = android.view.View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                importantForContentCapture = android.view.View.IMPORTANT_FOR_CONTENT_CAPTURE_NO_EXCLUDE_DESCENDANTS
            }
            try {
                val contentFrame = findViewById<android.view.ViewGroup>(androidx.media3.ui.R.id.exo_content_frame)
                contentFrame?.apply {
                    clipChildren = true
                    clipToPadding = true
                    clipToOutline = true
                    outlineProvider = android.view.ViewOutlineProvider.BOUNDS
                }
            } catch (_: Throwable) {}
        }
    }

    // Warm ExoPlayer pool bounded adaptively by device RAM tier (1 on low-RAM/Ultra-Safe, 2 on mid/high)
    private const val MAX_POOL_SIZE = 2
    private val poolLock = Any()
    private val recycledPlayerPool = ArrayDeque<ExoPlayer>()
    private val boundItemListeners = java.util.concurrent.ConcurrentHashMap<ExoPlayer, Player.Listener>()
    private val softwareDecoderPlayers = java.util.Collections.newSetFromMap(java.util.WeakHashMap<ExoPlayer, Boolean>())
    private val erroredPlayers = java.util.Collections.newSetFromMap(java.util.WeakHashMap<ExoPlayer, Boolean>())
    private val releasedPlayers = java.util.Collections.newSetFromMap(java.util.WeakHashMap<ExoPlayer, Boolean>())
    private val activePlayers = java.util.Collections.newSetFromMap(java.util.WeakHashMap<ExoPlayer, Boolean>())
    private val mainHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }
    @Volatile private var lastPoolLimit: Int = MAX_POOL_SIZE
    @Volatile private var totalEvictedErrored: Int = 0
    @Volatile private var ultraSafeSingleDecoder: Boolean = false
    @Volatile private var customBufferPreset: String = "balanced" // "instant", "balanced", "eco"

    data class CodecTelemetrySnapshot(
        val activeCount: Int,
        val idlePoolCount: Int,
        val poolLimit: Int,
        val softwareFallbackCount: Int,
        val erroredEvictedCount: Int,
        val ultraSafeMode: Boolean,
        val bufferPreset: String
    )

    fun setUltraSafeSingleDecoder(enabled: Boolean) {
        ultraSafeSingleDecoder = enabled
        if (enabled) {
            lastPoolLimit = 1
            evictIdlePooledPlayers()
        }
    }

    fun setCustomBufferPreset(preset: String) {
        customBufferPreset = when (preset.lowercase()) {
            "instant", "eco" -> preset.lowercase()
            else -> "balanced"
        }
    }

    fun getCodecTelemetry(): CodecTelemetrySnapshot = synchronized(poolLock) {
        CodecTelemetrySnapshot(
            activeCount = activePlayers.size,
            idlePoolCount = recycledPlayerPool.size,
            poolLimit = if (ultraSafeSingleDecoder) 1 else lastPoolLimit.coerceIn(1, MAX_POOL_SIZE),
            softwareFallbackCount = softwareDecoderPlayers.size,
            erroredEvictedCount = totalEvictedErrored,
            ultraSafeMode = ultraSafeSingleDecoder,
            bufferPreset = customBufferPreset
        )
    }

    fun markSoftwareDecoderPlayer(player: ExoPlayer) {
        synchronized(poolLock) { softwareDecoderPlayers.add(player) }
    }

    fun markErroredPlayer(player: ExoPlayer?) {
        if (player == null) return
        synchronized(poolLock) { erroredPlayers.add(player) }
    }

    fun isPlayerReleased(player: Player?): Boolean {
        if (player !is ExoPlayer) return player == null
        return synchronized(poolLock) { releasedPlayers.contains(player) }
    }

    private fun isSoftwareDecoderPlayer(player: ExoPlayer): Boolean {
        return synchronized(poolLock) { softwareDecoderPlayers.contains(player) }
    }

    private fun isErroredPlayer(player: ExoPlayer): Boolean {
        return synchronized(poolLock) { erroredPlayers.contains(player) }
    }

    fun safePause(player: Player?) {
        if (player == null || isPlayerReleased(player)) return
        runCatching { player.pause() }
    }

    fun safeSetPlayWhenReady(player: Player?, play: Boolean) {
        if (player == null || isPlayerReleased(player)) return
        runCatching { player.playWhenReady = play }
    }

    fun safeSetSpeed(player: Player?, speed: Float) {
        if (player == null || isPlayerReleased(player)) return
        runCatching { player.setPlaybackSpeed(speed.coerceIn(0.25f, 3.0f)) }
    }

    fun safeSetRepeatMode(player: Player?, mode: Int) {
        if (player == null || isPlayerReleased(player)) return
        runCatching { player.repeatMode = mode }
    }

    fun safeGetPosition(player: Player?): Long {
        if (player == null || isPlayerReleased(player)) return 0L
        return runCatching { player.currentPosition.coerceAtLeast(0L) }.getOrDefault(0L)
    }

    fun safeGetDuration(player: Player?): Long {
        if (player == null || isPlayerReleased(player)) return 0L
        return runCatching { player.duration.coerceAtLeast(0L) }.getOrDefault(0L)
    }

    fun bindItemListener(player: ExoPlayer, listener: Player.Listener) {
        boundItemListeners.remove(player)?.let { old ->
            try { player.removeListener(old) } catch (_: Throwable) {}
        }
        boundItemListeners[player] = listener
        runCatching { player.addListener(listener) }
    }

    @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
    fun acquireRecycledPlayer(context: Context, isMusic: Boolean = false): ExoPlayer {
        val appCtx = context.applicationContext
        val computedLimit = if (ultraSafeSingleDecoder) 1 else DevicePerformanceManager.exoPlayerPoolSize(appCtx).coerceIn(1, MAX_POOL_SIZE)
        lastPoolLimit = computedLimit
        if (!isMusic) {
            while (true) {
                val pooled = synchronized(poolLock) { recycledPlayerPool.removeFirstOrNull() } ?: break
                if (isPlayerReleased(pooled) || isErroredPlayer(pooled) || isSoftwareDecoderPlayer(pooled)) {
                    safeRelease(pooled)
                    continue
                }
                try {
                    boundItemListeners.remove(pooled)?.let { pooled.removeListener(it) }
                    pooled.stop()
                    pooled.clearMediaItems()
                    pooled.clearVideoSurface()
                    pooled.volume = 1.0f
                    pooled.setPlaybackSpeed(1.0f)
                    applyLiteModeConstraints(pooled)
                    synchronized(poolLock) { activePlayers.add(pooled) }
                    return pooled
                } catch (_: Throwable) {
                    markErroredPlayer(pooled)
                    safeRelease(pooled)
                }
            }
        }
        val created = try {
            createExoPlayer(appCtx, isMusic)
        } catch (_: Throwable) {
            // Fallback to software decoder if hardware decoder slots are temporarily exhausted
            createExoPlayer(appCtx, isMusic, forceSoftwareDecoder = true).also {
                if (!isMusic) markSoftwareDecoderPlayer(it)
            }
        }
        return created.also {
            runCatching { it.volume = 1.0f }
            if (!isMusic) applyLiteModeConstraints(it)
            synchronized(poolLock) { activePlayers.add(it) }
        }
    }

    fun releaseToPool(player: ExoPlayer?) {
        if (player == null) return
        val doRelease = Runnable {
            try {
                if (isPlayerReleased(player)) return@Runnable
                boundItemListeners.remove(player)?.let { runCatching { player.removeListener(it) } }
                runCatching {
                    player.playWhenReady = false
                    player.volume = 0f
                    player.stop()
                    player.clearMediaItems()
                    player.clearVideoSurface()
                }
                val canPool = synchronized(poolLock) {
                    activePlayers.remove(player)
                    val limit = if (ultraSafeSingleDecoder) 1 else lastPoolLimit.coerceIn(1, MAX_POOL_SIZE)
                    val eligible = !releasedPlayers.contains(player) &&
                        !erroredPlayers.contains(player) &&
                        !softwareDecoderPlayers.contains(player) &&
                        !recycledPlayerPool.contains(player) &&
                        recycledPlayerPool.size < limit
                    if (eligible) {
                        recycledPlayerPool.addLast(player)
                        true
                    } else {
                        if (erroredPlayers.contains(player)) totalEvictedErrored++
                        false
                    }
                }
                if (canPool) return@Runnable
            } catch (_: Throwable) {
                markErroredPlayer(player)
            }
            safeRelease(player)
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            doRelease.run()
        } else {
            mainHandler.post(doRelease)
        }
    }

    fun safeReleaseDeferred(player: ExoPlayer?) {
        if (player == null) return
        markErroredPlayer(player)
        mainHandler.post { safeRelease(player) }
    }

    fun evictIdlePooledPlayers() {
        val toRelease = synchronized(poolLock) {
            val copy = recycledPlayerPool.toList()
            recycledPlayerPool.clear()
            copy
        }
        if (toRelease.isEmpty()) return
        val releaseAll = Runnable {
            toRelease.forEach { p ->
                boundItemListeners.remove(p)
                safeRelease(p)
            }
        }
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) {
            releaseAll.run()
        } else {
            mainHandler.post(releaseAll)
        }
    }

    fun clearFailedPosters() {
        failedPosterUrls.clear()
    }

    fun syncPlayerAudio(
        context: Context,
        player: ExoPlayer?,
        musicOverlayPlayer: ExoPlayer?,
        isSoundEnabled: Boolean,
        hasSelectedMusic: Boolean,
        isImagePost: Boolean,
        shouldPlayNow: Boolean
    ) {
        val mix = com.example.api.MusicClient.computeDualAudioMix(
            isMuted = !isSoundEnabled,
            hasSelectedMusic = hasSelectedMusic && !isImagePost
        )
        player?.let { p ->
            p.volume = if (isImagePost) {
                if (isSoundEnabled) 1f else 0f
            } else {
                mix.videoVolume
            }
            if (isSoundEnabled && shouldPlayNow) {
                try {
                    val params = p.trackSelectionParameters
                    if (params.disabledTrackTypes.contains(C.TRACK_TYPE_AUDIO)) {
                        p.trackSelectionParameters = params.buildUpon()
                            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                            .build()
                    }
                } catch (_: Throwable) {}
                GlobalMediaSessionManager.requestAndroidAudioFocus(context)
            }
        }
        musicOverlayPlayer?.volume = mix.musicVolume
    }

    fun trimTransientPosterCaches() {
        if (localFastMediaMap.size > 24) localFastMediaMap.clear()
        if (extractedPosterMap.size > 80) extractedPosterMap.clear()
        if (failedPosterUrls.size > 80) failedPosterUrls.clear()
    }

    fun applyLiteModeConstraints(player: ExoPlayer) {
        try {
            val lowRam = NetworkMonitor.effectiveLiteMode.value
            val paramsBuilder = player.trackSelectionParameters.buildUpon()
                .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, false)
                .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, false)
                .clearVideoSizeConstraints()
                .setMaxVideoBitrate(if (lowRam) 2_500_000 else Int.MAX_VALUE)
            player.trackSelectionParameters = paramsBuilder.build()
        } catch (_: Throwable) {}
    }

    /**
     * Fast poster & image request builder that avoids SubcomposeLayout and never attaches
     * VideoFrameDecoder over HTTP/HTTPS (which would stream megabytes of video on scroll).
     */
    fun buildFastPosterRequest(
        context: Context,
        url: Any?,
        widthPx: Int = 720,
        heightPx: Int = 960,
        onError: (() -> Unit)? = null
    ): coil.request.ImageRequest {
        val lowRam = VideoCacheManager.isLowRam(context) || NetworkMonitor.effectiveLiteMode.value
        val targetW = (if (lowRam) (widthPx * 0.7f).toInt() else widthPx).coerceIn(120, 1080)
        val targetH = (if (lowRam) (heightPx * 0.7f).toInt() else heightPx).coerceIn(120, 1440)
        val urlStr = (url as? String).orEmpty()
        val isLocalUri = urlStr.startsWith("file://") || urlStr.startsWith("content://")
        val builder = coil.request.ImageRequest.Builder(context)
            .data(urlStr.takeIf { it.isNotBlank() } ?: url)
            .size(targetW, targetH)
            .precision(coil.size.Precision.INEXACT)
            .allowRgb565(true)
            .allowHardware(!lowRam)
            .crossfade(200)
            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
        if (isLocalUri) {
            builder.decoderFactory(coil.decode.VideoFrameDecoder.Factory())
        }
        if (onError != null) {
            builder.listener(onError = { _, _ -> onError() })
        }
        return builder.build()
    }

    /**
     * RAM & Bitmap Guard: Downsamples heavy images to match exact viewport dimensions
     * and uses RGB_565 on opaque bitmaps to prevent OutOfMemoryError and speed up scrolling.
     */
    fun buildViewportImageRequest(
        context: Context,
        url: Any?,
        widthPx: Int = 1080,
        heightPx: Int = 1350
    ): coil.request.ImageRequest {
        val lowRam = VideoCacheManager.isLowRam(context) || NetworkMonitor.effectiveLiteMode.value
        val targetW = (if (lowRam) (widthPx * 0.75f).toInt() else widthPx).coerceIn(120, 1440)
        val targetH = (if (lowRam) (heightPx * 0.75f).toInt() else heightPx).coerceIn(120, 1920)
        val safeData = when (url) {
            is Int -> if ((url ushr 24) == 0x7f || (url ushr 24) == 0x01) url else null
            is String -> url.takeIf { it.isNotBlank() }
            else -> url
        }
        return coil.request.ImageRequest.Builder(context)
            .data(safeData)
            .size(targetW, targetH)
            .precision(coil.size.Precision.INEXACT)
            .allowRgb565(true)
            .allowHardware(!lowRam)
            .crossfade(200)
            .diskCachePolicy(coil.request.CachePolicy.ENABLED)
            .memoryCachePolicy(coil.request.CachePolicy.ENABLED)
            .build()
    }

    private val localFastMediaMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val extractedPosterMap = java.util.concurrent.ConcurrentHashMap<String, String>()
    private val failedPosterUrls = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val posterExtractSemaphore = kotlinx.coroutines.sync.Semaphore(2)

    private fun normalizeMediaKey(url: String): String {
        val trimmed = url.trim()
        val driveId = MediaResolver.extractGoogleDriveFileId(trimmed)
        return if (!driveId.isNullOrBlank()) "drive:$driveId" else MediaResolver.stripExtParam(trimmed)
    }

    /**
     * Registers a freshly uploaded video/poster locally and warms Coil's memory cache so the user gets
     * instant 0ms playback & thumbnail preview right after publishing a public post or reel.
     */
    fun registerLocalFastPreview(
        context: Context,
        remoteMediaUrl: String,
        remoteThumbUrl: String?,
        localMediaUriString: String?,
        localPosterFile: java.io.File?
    ) {
        try {
            val appCtx = context.applicationContext
            if (!localMediaUriString.isNullOrBlank() && remoteMediaUrl.isNotBlank()) {
                if (localFastMediaMap.size > 20) localFastMediaMap.clear()
                localFastMediaMap[normalizeMediaKey(remoteMediaUrl)] = localMediaUriString
                val resolved = MediaResolver.resolveVideoUrl(remoteMediaUrl)
                if (resolved.isNotBlank()) {
                    localFastMediaMap[normalizeMediaKey(resolved)] = localMediaUriString
                }
            }
            if (localPosterFile != null && localPosterFile.exists() && localPosterFile.length() > 0L) {
                val posterDir = java.io.File(appCtx.cacheDir, "fast_video_posters").apply { mkdirs() }
                val hashKey = normalizeMediaKey(remoteMediaUrl.ifBlank { remoteThumbUrl.orEmpty() }).hashCode().toString()
                val cachedPoster = java.io.File(posterDir, "poster_$hashKey.jpg")
                if (localPosterFile.absolutePath != cachedPoster.absolutePath) {
                    localPosterFile.copyTo(cachedPoster, overwrite = true)
                }
                val fileUri = android.net.Uri.fromFile(cachedPoster).toString()
                if (extractedPosterMap.size > 60) extractedPosterMap.clear()
                if (remoteMediaUrl.isNotBlank()) {
                    extractedPosterMap[normalizeMediaKey(remoteMediaUrl)] = fileUri
                }
                if (!remoteThumbUrl.isNullOrBlank()) {
                    extractedPosterMap[normalizeMediaKey(remoteThumbUrl)] = fileUri
                    val resolvedRemoteThumb = MediaResolver.resolveImageUrl(remoteThumbUrl).ifBlank { remoteThumbUrl }
                    val req = coil.request.ImageRequest.Builder(appCtx)
                        .data(cachedPoster)
                        .memoryCacheKey(resolvedRemoteThumb)
                        .diskCacheKey(resolvedRemoteThumb)
                        .allowRgb565(true)
                        .build()
                    coil.Coil.imageLoader(appCtx).enqueue(req)
                }
            }
        } catch (_: Throwable) {}
    }

    fun getFastLocalVideoUri(url: String?): String? {
        if (url.isNullOrBlank()) return null
        val candidate = localFastMediaMap[normalizeMediaKey(url)] ?: return null
        if (candidate.startsWith("file://") || candidate.startsWith("/")) {
            val path = candidate.removePrefix("file://")
            val f = java.io.File(path)
            if (f.exists() && f.length() > 0L) return android.net.Uri.fromFile(f).toString()
            localFastMediaMap.remove(normalizeMediaKey(url))
            return null
        }
        return candidate
    }

    fun peekExtractedPosterUri(url: String?): String? {
        if (url.isNullOrBlank()) return null
        return extractedPosterMap[normalizeMediaKey(url)]
    }

    suspend fun getOrExtractRemoteVideoPoster(context: Context, rawVideoUrl: String?): String? {
        if (rawVideoUrl.isNullOrBlank()) return null
        val key = normalizeMediaKey(rawVideoUrl)
        extractedPosterMap[key]?.let { existing ->
            val path = existing.removePrefix("file://")
            val existsOnDisk = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                java.io.File(path).exists()
            }
            if (existsOnDisk) return existing
        }
        if (failedPosterUrls.contains(key)) return null

        val resolvedUrl = getFastLocalVideoUri(rawVideoUrl)
            ?: MediaResolver.resolveVideoUrl(rawVideoUrl).ifBlank { rawVideoUrl }
        if (resolvedUrl.isBlank() || MediaResolver.isImage(resolvedUrl) || MediaResolver.isEphemeralDeadHost(resolvedUrl)) return null

        val appCtx = context.applicationContext
        val cachedHit = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            val posterDir = java.io.File(appCtx.cacheDir, "fast_video_posters").apply { mkdirs() }
            val cachedFile = java.io.File(posterDir, "poster_${key.hashCode()}.jpg")
            if (cachedFile.exists() && cachedFile.length() > 0L) {
                android.net.Uri.fromFile(cachedFile).toString() to cachedFile
            } else {
                null to cachedFile
            }
        }
        if (cachedHit.first != null) {
            extractedPosterMap[key] = cachedHit.first!!
            return cachedHit.first
        }
        val cachedFile = cachedHit.second

        if (!posterExtractSemaphore.tryAcquire()) return null
        return try {
            kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                kotlinx.coroutines.withTimeoutOrNull(6500L) {
                    try {
                        val candidates = buildList {
                            add(resolvedUrl)
                            if (resolvedUrl.startsWith("http")) {
                                addAll(MediaResolver.getFallbackVideoUrls(rawVideoUrl))
                            }
                        }.distinct()
                        val bearer = GoogleDrivePermissionRepairManager.getValidBearerToken()
                            ?.takeIf { !it.startsWith("1//") }
                        val driveId = MediaResolver.extractGoogleDriveFileId(rawVideoUrl)
                        var extractedRawBmp: android.graphics.Bitmap? = null
                        for (candidate in candidates) {
                            val candidateRetriever = android.media.MediaMetadataRetriever()
                            try {
                                when {
                                    candidate.startsWith("content://") -> {
                                        candidateRetriever.setDataSource(appCtx, android.net.Uri.parse(candidate))
                                    }
                                    candidate.startsWith("file://") || candidate.startsWith("/") -> {
                                        candidateRetriever.setDataSource(candidate.removePrefix("file://"))
                                    }
                                    else -> {
                                        val headers = when {
                                            !bearer.isNullOrBlank() && candidate.contains("googleapis.com/drive") ->
                                                mapOf("Authorization" to "Bearer $bearer")
                                            candidate.contains("qu.ax/", ignoreCase = true) ->
                                                mapOf("Referer" to "https://qu.ax/")
                                            else -> emptyMap()
                                        }
                                        candidateRetriever.setDataSource(candidate, headers)
                                    }
                                }
                                extractedRawBmp = candidateRetriever.getFrameAtTime(500_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                    ?: candidateRetriever.getFrameAtTime(0L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                    ?: candidateRetriever.frameAtTime
                                if (extractedRawBmp != null) break
                            } catch (_: Throwable) {
                            } finally {
                                runCatching { candidateRetriever.release() }
                            }
                        }
                        if (extractedRawBmp == null && !driveId.isNullOrBlank() && !bearer.isNullOrBlank()) {
                            val driveRetriever = android.media.MediaMetadataRetriever()
                            try {
                                driveRetriever.setDataSource(
                                    "https://www.googleapis.com/drive/v3/files/$driveId?alt=media",
                                    mapOf("Authorization" to "Bearer $bearer")
                                )
                                extractedRawBmp = driveRetriever.getFrameAtTime(500_000L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                    ?: driveRetriever.getFrameAtTime(0L, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                                    ?: driveRetriever.frameAtTime
                            } catch (_: Throwable) {
                            } finally {
                                runCatching { driveRetriever.release() }
                            }
                        }
                        val rawBmp = extractedRawBmp ?: return@withTimeoutOrNull null
                        var finalBmp: android.graphics.Bitmap? = null
                        try {
                            val maxSide = 720
                            val scale = minOf(1f, maxSide.toFloat() / maxOf(rawBmp.width, rawBmp.height).coerceAtLeast(1))
                            finalBmp = if (scale < 0.99f) {
                                android.graphics.Bitmap.createScaledBitmap(
                                    rawBmp,
                                    (rawBmp.width * scale).toInt().coerceAtLeast(1),
                                    (rawBmp.height * scale).toInt().coerceAtLeast(1),
                                    true
                                )
                            } else {
                                rawBmp
                            }
                            java.io.FileOutputStream(cachedFile).use { out ->
                                finalBmp.compress(android.graphics.Bitmap.CompressFormat.JPEG, 82, out)
                            }
                            val uriStr = android.net.Uri.fromFile(cachedFile).toString()
                            extractedPosterMap[key] = uriStr
                            uriStr
                        } finally {
                            if (finalBmp != null && finalBmp !== rawBmp && !finalBmp.isRecycled) {
                                runCatching { finalBmp.recycle() }
                            }
                            if (!rawBmp.isRecycled) {
                                runCatching { rawBmp.recycle() }
                            }
                        }
                    } catch (_: Throwable) {
                        failedPosterUrls.add(key)
                        null
                    }
                }
            }
        } finally {
            posterExtractSemaphore.release()
        }
    }

    fun safeRelease(player: Player?) {
        if (player == null) return
        try {
            if (player is ExoPlayer) {
                val alreadyReleased = synchronized(poolLock) {
                    activePlayers.remove(player)
                    recycledPlayerPool.remove(player)
                    !releasedPlayers.add(player)
                }
                if (alreadyReleased) return
                boundItemListeners.remove(player)?.let { runCatching { player.removeListener(it) } }
            }
            runCatching { player.stop() }
            runCatching { player.clearMediaItems() }
            runCatching { player.release() }
        } catch (_: Throwable) {
            // Ignore release errors during shutdown or decoder teardown
        }
    }

    fun addRecoveryListener(player: ExoPlayer) {
        var retryCount = 0
        val maxRetries = 1
        player.addListener(object : Player.Listener {
            override fun onPlayerError(error: PlaybackException) {
                android.util.Log.w("ExoPlayerError", "Error playing media: ${error.errorCodeName}")
                if (retryCount < maxRetries && (
                    error.errorCode == PlaybackException.ERROR_CODE_AUDIO_TRACK_WRITE_FAILED || 
                    error.message?.contains("AudioSink") == true ||
                    error.message?.contains("discontinuity") == true
                )) {
                    retryCount++
                    if (player.playbackState == Player.STATE_IDLE) {
                        try {
                            player.prepare()
                        } catch (_: Exception) {}
                    }
                }
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) {
                    retryCount = 0
                }
            }
        })
    }
}
