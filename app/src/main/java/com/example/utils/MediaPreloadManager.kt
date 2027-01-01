package com.example.utils

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.DefaultHttpDataSource
import androidx.media3.datasource.TransferListener
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheKeyFactory
import androidx.media3.datasource.cache.CacheWriter
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.exoplayer.source.MediaSource
import coil.Coil
import coil.request.CachePolicy
import coil.request.ImageRequest
import coil.size.Precision
import com.example.model.Video
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Unified Media3 + Coil prefetcher and shared SimpleCache coordinator.
 *
 * Pre-warms the first 512KB–1MB of upcoming Reels and preloads feed photos/posters
 * on background IO threads so swiping and scrolling stay instantaneous on low-end devices.
 */
@OptIn(UnstableApi::class)
object MediaPreloadManager {

    private const val PRELOAD_CACHE_SIZE_BYTES = 150L * 1024L * 1024L // ~150MB LRU fallback cache
    private const val MIN_HEAD_CACHED_BYTES = 256L * 1024L
    private const val CHUNK_LOW_RAM_BYTES = 512L * 1024L
    private const val CHUNK_MOBILE_BYTES = 768L * 1024L
    private const val CHUNK_WIFI_BYTES = 1024L * 1024L
    private const val MAX_CONCURRENT_VIDEO_PRELOADS = 3

    private val preloadScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val activeVideoJobs = ConcurrentHashMap<String, Job>()
    private val preloadedImageKeys = ConcurrentHashMap.newKeySet<String>()

    @Volatile
    private var fallbackCache: SimpleCache? = null

    /**
     * Returns the shared Media3 [SimpleCache] singleton, delegating to [VideoCacheManager]
     * so preloaded chunks and ExoPlayer playback read from the exact same cache directory.
     */
    @Synchronized
    fun getSharedCache(context: Context): SimpleCache? {
        val appCtx = context.applicationContext
        VideoCacheManager.getCache(appCtx)?.let { return it }
        if (fallbackCache == null) {
            try {
                val cacheDir = File(appCtx.cacheDir, "media_preload_cache")
                val evictor = LeastRecentlyUsedCacheEvictor(DevicePerformanceManager.videoDiskCacheBytes(appCtx).coerceAtMost(120L * 1024L * 1024L))
                val dbProvider = StandaloneDatabaseProvider(appCtx)
                fallbackCache = SimpleCache(cacheDir, evictor, dbProvider)
            } catch (e: Exception) {
                android.util.Log.w("MediaPreloadManager", "Fallback SimpleCache init failed: ${e.message}")
            }
        }
        return fallbackCache
    }

    /**
     * Warms up the Media3 SimpleCache and Coil ImageLoader on IO without blocking the main thread.
     */
    fun warmUp(context: Context) {
        val appCtx = context.applicationContext
        preloadScope.launch {
            try {
                getSharedCache(appCtx)
            } catch (_: Exception) {}
            try {
                Coil.imageLoader(appCtx)
            } catch (_: Exception) {}
        }
    }

    /**
     * Builds a Media3 [CacheDataSource.Factory] backed by the shared [SimpleCache].
     */
    fun createCacheDataSourceFactory(context: Context): CacheDataSource.Factory? {
        val appCtx = context.applicationContext
        val cache = getSharedCache(appCtx) ?: return null
        val upstreamHttp = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(VideoCacheManager.getSharedDriveOkHttpClient())
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
        val upstreamDefault = DefaultDataSource.Factory(appCtx, upstreamHttp)
        return CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstreamDefault)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
    }

    /**
     * Smart [DataSource.Factory] that routes HTTP/HTTPS through the shared Media3 [CacheDataSource.Factory]
     * and routes local file/content URIs directly to [DefaultDataSource.Factory].
     */
    fun getCacheDataSourceFactory(context: Context): DataSource.Factory {
        val appCtx = context.applicationContext
        val remoteCacheFactory = VideoCacheManager.createCacheDataSourceFactory(appCtx)
        val localFactory = DefaultDataSource.Factory(appCtx)
        return DataSource.Factory {
            object : DataSource {
                private var activeSource: DataSource? = null
                private val listeners = mutableListOf<TransferListener>()

                override fun addTransferListener(transferListener: TransferListener) {
                    if (!listeners.contains(transferListener)) {
                        listeners.add(transferListener)
                    }
                    activeSource?.addTransferListener(transferListener)
                }

                override fun open(dataSpec: DataSpec): Long {
                    val scheme = dataSpec.uri.scheme?.lowercase()
                    val src = if (scheme == "http" || scheme == "https") {
                        remoteCacheFactory.createDataSource()
                    } else {
                        localFactory.createDataSource()
                    }
                    listeners.forEach { src.addTransferListener(it) }
                    activeSource = src
                    return src.open(dataSpec)
                }

                override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                    return activeSource?.read(buffer, offset, length) ?: -1
                }

                override fun getUri(): Uri? = activeSource?.uri

                override fun getResponseHeaders(): Map<String, List<String>> =
                    activeSource?.responseHeaders ?: emptyMap()

                override fun close() {
                    try {
                        activeSource?.close()
                    } finally {
                        activeSource = null
                    }
                }
            }
        }
    }

    fun buildCachedMediaSource(context: Context, url: String): MediaSource {
        val localFast = ExoPlayerUtils.getFastLocalVideoUri(url)
        if (!localFast.isNullOrBlank()) {
            val localItem = MediaItem.Builder().setUri(Uri.parse(localFast)).build()
            return DefaultMediaSourceFactory(DefaultDataSource.Factory(context)).createMediaSource(localItem)
        }
        val resolved = MediaResolver.resolveVideoUrl(url).ifBlank { url }
        val factory = getCacheDataSourceFactory(context)
        val mediaItem = MediaItem.Builder()
            .setUri(Uri.parse(resolved))
            .build()
        return DefaultMediaSourceFactory(factory).createMediaSource(mediaItem)
    }

    fun isHeadCached(context: Context, url: String): Boolean {
        val resolved = MediaResolver.resolveVideoUrl(url).ifBlank { url }
        if (resolved.isBlank()) return false
        val cache = getSharedCache(context) ?: return false
        return try {
            val key = CacheKeyFactory.DEFAULT.buildCacheKey(DataSpec(Uri.parse(resolved)))
            cache.getCachedBytes(key, 0L, MIN_HEAD_CACHED_BYTES) >= MIN_HEAD_CACHED_BYTES
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Prefetches the first ~512KB–1MB of a Reel/video URL on [Dispatchers.IO] into the shared [SimpleCache].
     */
    fun preloadVideoHead(context: Context, url: String, bytesToPrefetch: Long? = null) {
        if (url.isBlank() || MediaResolver.isDummyOrSampleUrl(url)) return
        val resolved = MediaResolver.resolveVideoUrl(url)
        if (resolved.isBlank() || MediaResolver.isImage(resolved)) return
        if (resolved.startsWith("file://") || resolved.startsWith("content://") || resolved.startsWith("/")) return
        if (activeVideoJobs.containsKey(resolved)) return

        val appCtx = context.applicationContext
        if (runCatching { appCtx.cacheDir.usableSpace in 1L until (80L * 1024L * 1024L) }.getOrDefault(false)) return
        val lowRam = VideoCacheManager.isLowRam(appCtx) || NetworkMonitor.effectiveLiteMode.value
        val wifi = VideoCacheManager.isWifi(appCtx)
        val targetBytes = bytesToPrefetch ?: when {
            lowRam -> CHUNK_LOW_RAM_BYTES
            wifi -> CHUNK_WIFI_BYTES
            else -> CHUNK_MOBILE_BYTES
        }

        if (activeVideoJobs.size >= MAX_CONCURRENT_VIDEO_PRELOADS) {
            val oldest = activeVideoJobs.keys().toList().firstOrNull()
            if (oldest != null) {
                activeVideoJobs.remove(oldest)?.cancel()
            }
        }

        val jobHolder = arrayOfNulls<Job>(1)
        val job = preloadScope.launch {
            try {
                val cache = getSharedCache(appCtx) ?: return@launch
                val uri = Uri.parse(resolved)
                val key = CacheKeyFactory.DEFAULT.buildCacheKey(DataSpec(uri))
                if (cache.getCachedBytes(key, 0L, MIN_HEAD_CACHED_BYTES) >= MIN_HEAD_CACHED_BYTES) {
                    return@launch
                }

                val upstreamHttp = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(VideoCacheManager.getSharedDriveOkHttpClient())
                    .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
                val upstreamFactory = DefaultDataSource.Factory(appCtx, upstreamHttp)
                val cacheDataSource = CacheDataSource(cache, upstreamFactory.createDataSource())
                val dataSpec = DataSpec(uri, 0L, targetBytes)
                CacheWriter(cacheDataSource, dataSpec, null, null).cache()
            } catch (_: CancellationException) {
                // Normal cancellation when user scrolls away quickly
            } catch (e: Throwable) {
                android.util.Log.d("MediaPreloadManager", "Video head preload skipped: ${e.javaClass.simpleName}")
            } finally {
                val current = jobHolder[0]
                if (current != null) activeVideoJobs.remove(resolved, current)
                else activeVideoJobs.remove(resolved)
            }
        }
        jobHolder[0] = job
        activeVideoJobs.put(resolved, job)?.cancel()
    }

    /**
     * Prefetches the first ~512KB–1MB of up to [maxCount] (default 3) upcoming Reels.
     */
    fun preloadNextReels(context: Context, urls: List<String>, maxCount: Int = 2, replace: Boolean = false) {
        if (urls.isEmpty() && !replace) return
        val appCtx = context.applicationContext
        val adaptiveMax = minOf(maxCount.coerceAtLeast(1), DevicePerformanceManager.maxPrefetchVideos(appCtx))
        val desired = urls.asSequence()
            .map { MediaResolver.resolveVideoUrl(it) }
            .filter {
                it.isNotBlank() &&
                    !MediaResolver.isImage(it) &&
                    !MediaResolver.isDummyOrSampleUrl(it) &&
                    !MediaResolver.isEphemeralDeadHost(it)
            }
            .distinct()
            .filter { it.startsWith("https://") || it.startsWith("http://") }
            .take(if (NetworkMonitor.effectiveLiteMode.value) 1 else adaptiveMax)
            .toList()
        if (replace) {
            activeVideoJobs.keys.toList()
                .filter { it !in desired }
                .forEach { activeVideoJobs.remove(it)?.cancel() }
        }
        desired.forEach { resolvedUrl ->
            preloadVideoHead(appCtx, resolvedUrl)
        }
    }

    /**
     * Enqueues lightweight Coil [ImageRequest]s so upcoming photos, posters, and avatars decode instantly.
     */
    fun preloadImages(
        context: Context,
        urls: List<String>,
        widthPx: Int = 900,
        heightPx: Int = 1125,
        maxCount: Int = 6
    ) {
        if (urls.isEmpty()) return
        val appCtx = context.applicationContext
        val lowRam = VideoCacheManager.isLowRam(appCtx) || NetworkMonitor.effectiveLiteMode.value
        val targetW = (if (lowRam) (widthPx * 0.7f).toInt() else widthPx).coerceIn(96, 1080)
        val targetH = (if (lowRam) (heightPx * 0.7f).toInt() else heightPx).coerceIn(96, 1440)
        val imageLoader = Coil.imageLoader(appCtx)

        urls.asSequence()
            .map { MediaResolver.resolveImageUrl(it).ifBlank { it } }
            .filter { it.isNotBlank() && !MediaResolver.isDummyOrSampleUrl(it) }
            .distinct()
            .take(maxCount)
            .forEach { resolvedUrl ->
                val cacheKey = "${resolvedUrl}_${targetW}x${targetH}"
                if (preloadedImageKeys.add(cacheKey)) {
                    if (preloadedImageKeys.size > 160) {
                        preloadedImageKeys.clear()
                    }
                    val req = ImageRequest.Builder(appCtx)
                        .data(resolvedUrl)
                        .size(targetW, targetH)
                        .precision(Precision.INEXACT)
                        .allowRgb565(true)
                        .allowHardware(DevicePerformanceManager.getTier(appCtx) != DevicePerformanceManager.Tier.LOW)
                        .diskCachePolicy(CachePolicy.ENABLED)
                        .memoryCachePolicy(CachePolicy.ENABLED)
                        .build()
                    imageLoader.enqueue(req)
                }
            }
    }

    /**
     * Pre-buffers the next 3 Reels heads and upcoming feed photos/posters/avatars around [currentIndex].
     */
    fun preloadFeedWindow(
        context: Context,
        videos: List<Video>,
        currentIndex: Int = -1,
        videoCount: Int = 3,
        imageCount: Int = 4,
        backwards: Boolean = false
    ) {
        if (videos.isEmpty()) return
        val appCtx = context.applicationContext
        val upcoming = feedNeighbors(videos, currentIndex, backwards)

        val nextVideoUrls = upcoming
            .filter { !it.isMediaAnImage && it.videoUrl.isNotBlank() }
            .take(videoCount)
            .map { it.videoUrl }

        val nextPhotoAndPosterUrls = buildList {
            for (item in upcoming) {
                if (item.isMediaAnImage) {
                    val primaryImg = item.videoUrls.firstOrNull()?.takeIf { it.isNotBlank() }
                        ?: item.thumbnailUrl.takeIf { it.isNotBlank() }
                        ?: item.videoUrl
                    if (primaryImg.isNotBlank()) add(primaryImg)
                } else {
                    val poster = item.thumbnailUrl.takeIf { it.isNotBlank() }
                        ?: MediaResolver.resolveVideoPosterUrl(item.videoUrl, item.thumbnailUrl)
                    if (poster.isNotBlank()) add(poster)
                }
            }
        }

        val nextAvatarUrls = upcoming.mapNotNull { it.user.avatarUrl.takeIf { a -> a.isNotBlank() } }

        if (nextVideoUrls.isNotEmpty()) {
            preloadNextReels(appCtx, nextVideoUrls, maxCount = videoCount, replace = true)
        }
        if (nextPhotoAndPosterUrls.isNotEmpty()) {
            preloadImages(appCtx, nextPhotoAndPosterUrls, widthPx = 900, heightPx = 1125, maxCount = imageCount + 2)
        }
        if (nextAvatarUrls.isNotEmpty()) {
            preloadImages(appCtx, nextAvatarUrls, widthPx = 128, heightPx = 128, maxCount = 6)
        }
    }

    fun cancelPrefetches() {
        activeVideoJobs.values.forEach { it.cancel() }
        activeVideoJobs.clear()
    }
}
