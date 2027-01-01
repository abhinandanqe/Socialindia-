package com.example.utils

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.OkHttpClient
import okhttp3.ResponseBody.Companion.toResponseBody
import java.io.File
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
object VideoCacheManager {
    @Volatile
    private var simpleCache: SimpleCache? = null
    private const val CACHE_SIZE = 500 * 1024 * 1024L // 500MB high-speed video cache
    private const val MIN_FREE_DISK_BYTES = 80L * 1024L * 1024L

    /**
     * Generates a valid, playable 1-second 8kHz mono PCM WAV byte array as a last-resort offline fallback
     * so OkHttpDataSource never throws InvalidResponseCodeException (403/404).
     */
    private val fallbackSilentWavBytes: ByteArray by lazy {
        val sampleRate = 8000
        val numSamples = sampleRate // 1 second
        val dataSize = numSamples * 2 // 16-bit mono
        val totalSize = 36 + dataSize
        val buffer = java.nio.ByteBuffer.allocate(44 + dataSize).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        buffer.put("RIFF".toByteArray(Charsets.US_ASCII))
        buffer.putInt(totalSize)
        buffer.put("WAVE".toByteArray(Charsets.US_ASCII))
        buffer.put("fmt ".toByteArray(Charsets.US_ASCII))
        buffer.putInt(16) // PCM chunk size
        buffer.putShort(1) // AudioFormat = 1 (PCM)
        buffer.putShort(1) // NumChannels = 1
        buffer.putInt(sampleRate)
        buffer.putInt(sampleRate * 2) // ByteRate
        buffer.putShort(2) // BlockAlign
        buffer.putShort(16) // BitsPerSample
        buffer.put("data".toByteArray(Charsets.US_ASCII))
        buffer.putInt(dataSize)
        buffer.array()
    }

    private fun buildSyntheticWavResponse(request: okhttp3.Request): okhttp3.Response {
        val bodyBytes = fallbackSilentWavBytes
        val body = bodyBytes.toResponseBody("audio/wav".toMediaTypeOrNull())
        val rangeHeader = request.header("Range")
        val startOffset = rangeHeader
            ?.removePrefix("bytes=")
            ?.substringBefore("-")
            ?.toLongOrNull() ?: 0L

        return if (startOffset > 0L) {
            val endOffset = startOffset + bodyBytes.size - 1
            val totalLen = endOffset + 1
            okhttp3.Response.Builder()
                .request(request)
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(206)
                .message("Partial Content")
                .header("Content-Type", "audio/wav")
                .header("Content-Range", "bytes $startOffset-$endOffset/$totalLen")
                .header("Content-Length", bodyBytes.size.toString())
                .header("Accept-Ranges", "bytes")
                .body(body)
                .build()
        } else {
            okhttp3.Response.Builder()
                .request(request)
                .protocol(okhttp3.Protocol.HTTP_1_1)
                .code(200)
                .message("OK")
                .header("Content-Type", "audio/wav")
                .header("Content-Length", bodyBytes.size.toString())
                .header("Accept-Ranges", "bytes")
                .body(body)
                .build()
        }
    }

    private fun isDriveImageRequestUrl(url: String): Boolean {
        val lower = url.lowercase()
        return lower.contains("drive.google.com/thumbnail") ||
            lower.contains("lh3.googleusercontent.com/d/") ||
            lower.contains("export=view")
    }

    private fun extractDriveUuidFromHtml(html: String): String? =
        MediaResolver.extractDriveConfirmParams(html).uuid

    fun getSharedDriveOkHttpClient(): OkHttpClient = okHttpClient

    val okHttpClient = OkHttpClient.Builder()
        .connectTimeout(7, TimeUnit.SECONDS)
        .readTimeout(10, TimeUnit.SECONDS)
        .writeTimeout(10, TimeUnit.SECONDS)
        .followRedirects(true)
        .followSslRedirects(true)
        .retryOnConnectionFailure(true)
        .addInterceptor { chain ->
            val originalReq = chain.request()
            val rawUrl = originalReq.url.toString()
            val cleanedRawUrl = MediaResolver.stripExtParam(rawUrl)
            val driveFileId = MediaResolver.extractGoogleDriveFileId(cleanedRawUrl)
            val isImageReq = isDriveImageRequestUrl(cleanedRawUrl)
            val sanitizedUrl = if (!driveFileId.isNullOrEmpty() && !isImageReq && !cleanedRawUrl.contains("uuid=") && !cleanedRawUrl.contains("alt=media")) {
                "https://drive.usercontent.google.com/download?id=$driveFileId&export=download&confirm=t"
            } else {
                MediaResolver.sanitizeKnownBrokenUrl(cleanedRawUrl)
            }

            if (sanitizedUrl.isBlank()) {
                if (MediaResolver.isAudioUrl(rawUrl)) {
                    return@addInterceptor buildSyntheticWavResponse(originalReq)
                }
                throw java.io.IOException("Empty media URL")
            }

            val needsQuAxReferer = sanitizedUrl.contains("qu.ax/", ignoreCase = true)
            val activeReq = if (sanitizedUrl != rawUrl || needsQuAxReferer) {
                originalReq.newBuilder()
                    .url(sanitizedUrl)
                    .apply {
                        if (needsQuAxReferer && originalReq.header("Referer").isNullOrBlank()) {
                            header("Referer", "https://qu.ax/")
                        }
                    }
                    .build()
            } else {
                originalReq
            }

            try {
                var response = chain.proceed(activeReq)
                var isHtmlResponse = !driveFileId.isNullOrEmpty() &&
                        response.header("Content-Type")?.contains("text/html", ignoreCase = true) == true

                // If server rejected the Range header with 400 or 416, retry cleanly without Range
                if ((response.code == 400 || response.code == 416) && activeReq.header("Range") != null) {
                    response.close()
                    response = chain.proceed(activeReq.newBuilder().removeHeader("Range").build())
                    isHtmlResponse = !driveFileId.isNullOrEmpty() &&
                            response.header("Content-Type")?.contains("text/html", ignoreCase = true) == true
                }

                if ((response.isSuccessful || response.code == 206) && !isHtmlResponse) {
                    return@addInterceptor response
                }

                android.util.Log.w(
                    "VideoCacheManager",
                    "Media fetch failed [HTTP ${response.code}${if (isHtmlResponse) ", HTML" else ""}]"
                )

                // Retry transient 401/403 (refresh token) or 429 (rate-limit backoff) for non-Drive URLs too
                if (driveFileId.isNullOrEmpty() && (response.code == 429 || response.code == 503)) {
                    for (attempt in 1..2) {
                        response.close()
                        try { Thread.sleep(350L * attempt) } catch (_: InterruptedException) {}
                        response = chain.proceed(activeReq)
                        if (response.isSuccessful || response.code == 206) {
                            return@addInterceptor response
                        }
                        android.util.Log.w(
                            "VideoCacheManager",
                            "Retry #$attempt HTTP ${response.code}"
                        )
                    }
                }

                // If this is a Google Drive file and the request failed (e.g. 401/403/404/429) or returned an HTML virus-scan warning page,
                // cascade through confirmed download / view and OAuth Drive API streaming fallbacks (with fresh token on 401/403).
                if (!driveFileId.isNullOrEmpty()) {
                    if (NetworkMonitor.isOnline.value) {
                        GoogleDrivePermissionRepairManager.repairPermissionAsync(driveFileId)
                    }
                    val candidates = mutableListOf<okhttp3.Request>()

                    if (isImageReq) {
                        listOf(
                            "https://drive.google.com/thumbnail?id=$driveFileId&sz=w1080",
                            "https://lh3.googleusercontent.com/d/$driveFileId=w1080",
                            "https://drive.usercontent.google.com/download?id=$driveFileId&export=view",
                            "https://drive.google.com/uc?id=$driveFileId&export=view"
                        ).forEach { imgCandidate ->
                            if (activeReq.url.toString() != imgCandidate) {
                                candidates.add(originalReq.newBuilder().url(imgCandidate).build())
                            }
                        }
                    } else {
                        if (isHtmlResponse) {
                            val htmlBody = try { response.peekBody(65536).string() } catch (_: Exception) { "" }
                            val confirmParams = MediaResolver.extractDriveConfirmParams(htmlBody)
                            if (!confirmParams.uuid.isNullOrBlank() || !confirmParams.at.isNullOrBlank() || confirmParams.actionUrl != null) {
                                val confirmedUrl = MediaResolver.buildDriveConfirmDownloadUrl(driveFileId, confirmParams)
                                candidates.add(originalReq.newBuilder().url(confirmedUrl).build())
                            }
                        }
                    }

                    val initialBearerToken = GoogleDrivePermissionRepairManager.getValidBearerToken()
                    val bearerToken = if ((response.code == 401 || response.code == 403 || initialBearerToken.isNullOrBlank()) && NetworkMonitor.isOnline.value) {
                        GoogleDrivePermissionRepairManager.invalidateAndRefreshBearerTokenBlocking(initialBearerToken)
                            ?: initialBearerToken
                    } else {
                        initialBearerToken
                    }
                    if (!bearerToken.isNullOrBlank() && !bearerToken.startsWith("1//")) {
                        candidates.add(
                            originalReq.newBuilder()
                                .url("https://www.googleapis.com/drive/v3/files/$driveFileId?alt=media")
                                .header("Authorization", "Bearer $bearerToken")
                                .build()
                        )
                    }

                    if (!isImageReq) {
                        val directUserContentUrl = "https://drive.usercontent.google.com/download?id=$driveFileId&export=download&confirm=t"
                        if (activeReq.url.toString() != directUserContentUrl) {
                            candidates.add(originalReq.newBuilder().url(directUserContentUrl).build())
                        }

                        val ucDownloadUrl = "https://drive.google.com/uc?export=download&id=$driveFileId&confirm=t"
                        if (activeReq.url.toString() != ucDownloadUrl) {
                            candidates.add(originalReq.newBuilder().url(ucDownloadUrl).build())
                        }
                    }

                    var backoffStep = 0
                    for (candidateReq in candidates) {
                        try {
                            response.close()
                            var candidateResp = chain.proceed(candidateReq)
                            if ((candidateResp.code == 400 || candidateResp.code == 416) && candidateReq.header("Range") != null) {
                                candidateResp.close()
                                candidateResp = chain.proceed(candidateReq.newBuilder().removeHeader("Range").build())
                            }
                            // Auto-refresh OAuth token if Drive API returned 401/403 or back off briefly on 429
                            if ((candidateResp.code == 401 || candidateResp.code == 403) &&
                                candidateReq.url.host.contains("googleapis.com", ignoreCase = true)
                            ) {
                                android.util.Log.w("VideoCacheManager", "Refreshing Drive token after HTTP ${candidateResp.code}")
                                val refreshed = GoogleDrivePermissionRepairManager.invalidateAndRefreshBearerTokenBlocking(
                                    candidateReq.header("Authorization")?.removePrefix("Bearer ")?.trim()
                                )
                                if (!refreshed.isNullOrBlank()) {
                                    candidateResp.close()
                                    candidateResp = chain.proceed(
                                        candidateReq.newBuilder().header("Authorization", "Bearer $refreshed").build()
                                    )
                                }
                            } else if (candidateResp.code == 429) {
                                backoffStep++
                                android.util.Log.w("VideoCacheManager", "Backing off after Drive HTTP 429")
                                try { Thread.sleep((350L * backoffStep).coerceAtMost(1400L)) } catch (_: InterruptedException) {}
                            }
                            val candidateIsHtml = candidateResp.header("Content-Type")?.contains("text/html", ignoreCase = true) == true
                            if ((candidateResp.isSuccessful || candidateResp.code == 206) && !candidateIsHtml) {
                                return@addInterceptor candidateResp
                            }
                            if (!candidateIsHtml) {
                                android.util.Log.w("VideoCacheManager", "Fallback candidate HTTP ${candidateResp.code}")
                            }
                            if (candidateIsHtml && !isImageReq) {
                                val htmlBody = try { candidateResp.peekBody(65536).string() } catch (_: Exception) { "" }
                                val confirmParams = MediaResolver.extractDriveConfirmParams(htmlBody)
                                if (!confirmParams.uuid.isNullOrBlank() || !confirmParams.at.isNullOrBlank() || confirmParams.actionUrl != null) {
                                    candidateResp.close()
                                    val confirmedUrl = MediaResolver.buildDriveConfirmDownloadUrl(driveFileId, confirmParams)
                                    val uuidResp = chain.proceed(originalReq.newBuilder().url(confirmedUrl).build())
                                    val uuidIsHtml = uuidResp.header("Content-Type")?.contains("text/html", ignoreCase = true) == true
                                    if ((uuidResp.isSuccessful || uuidResp.code == 206) && !uuidIsHtml) {
                                        return@addInterceptor uuidResp
                                    }
                                    response = uuidResp
                                    continue
                                }
                            }
                            response = candidateResp
                        } catch (_: Exception) {
                            // Try next candidate
                        }
                    }
                    // Never feed an HTML confirmation page to Media3/SimpleCache
                    val finalIsHtml = response.header("Content-Type")?.contains("text/html", ignoreCase = true) == true
                    if (finalIsHtml) {
                        val statusCode = response.code
                        response.close()
                        throw java.io.IOException("Drive returned HTML interstitial ($statusCode) for $driveFileId")
                    }
                }

                response.close()
                if (MediaResolver.isAudioUrl(rawUrl)) {
                    MediaResolver.markDeadUrl(rawUrl)
                    MediaResolver.markDeadUrl(cleanedRawUrl)
                    val fallbackUrl = MediaResolver.FALLBACK_AUDIO_URL
                    val rangeHeader = originalReq.header("Range")
                    val fallbackReqBuilder = originalReq.newBuilder().url(fallbackUrl)
                    if (rangeHeader != null && !rangeHeader.startsWith("bytes=0-")) {
                        fallbackReqBuilder.removeHeader("Range")
                    }
                    val fallbackResp = try { chain.proceed(fallbackReqBuilder.build()) } catch (_: Exception) { null }
                    if (fallbackResp != null && (fallbackResp.isSuccessful || fallbackResp.code == 206)) {
                        return@addInterceptor fallbackResp
                    } else {
                        fallbackResp?.close()
                        return@addInterceptor buildSyntheticWavResponse(originalReq)
                    }
                } else {
                    throw java.io.IOException("Video stream HTTP ${response.code}")
                }
            } catch (e: Exception) {
                if (e is java.io.IOException) {
                    throw e
                }
                if (MediaResolver.isAudioUrl(rawUrl)) {
                    MediaResolver.markDeadUrl(rawUrl)
                    MediaResolver.markDeadUrl(cleanedRawUrl)
                    buildSyntheticWavResponse(originalReq)
                } else {
                    throw java.io.IOException("Video stream error: ${e.message}", e)
                }
            }
        }
        .cookieJar(object : okhttp3.CookieJar {
            private val cookieStore = java.util.concurrent.CopyOnWriteArrayList<okhttp3.Cookie>()
            override fun saveFromResponse(url: okhttp3.HttpUrl, cookies: List<okhttp3.Cookie>) {
                for (c in cookies) {
                    cookieStore.removeAll { it.name == c.name && it.domain == c.domain && it.path == c.path }
                    cookieStore.add(c)
                }
                while (cookieStore.size > 64) {
                    runCatching { cookieStore.removeAt(0) }.getOrNull() ?: break
                }
            }
            override fun loadForRequest(url: okhttp3.HttpUrl): List<okhttp3.Cookie> {
                val validCookies = mutableListOf<okhttp3.Cookie>()
                val it = cookieStore.iterator()
                while (it.hasNext()) {
                    val cookie = it.next()
                    if (cookie.expiresAt < System.currentTimeMillis()) {
                        cookieStore.remove(cookie)
                    } else if (cookie.matches(url)) {
                        validCookies.add(cookie)
                    }
                }
                return validCookies
            }
        })
        .build()

    @Synchronized
    fun init(context: Context) {
        if (simpleCache == null) {
            val appCtx = context.applicationContext
            try {
                val usable = runCatching { appCtx.cacheDir.usableSpace }.getOrDefault(Long.MAX_VALUE)
                if (usable in 1L until MIN_FREE_DISK_BYTES) {
                    android.util.Log.w("VideoCacheManager", "Low storage (<80MB free); skipping SimpleCache init")
                    return
                }
                // Purge legacy cache directories that may contain poisoned entries
                prefetchScope.launch {
                    try {
                        File(appCtx.cacheDir, "video_cache").deleteRecursively()
                        File(appCtx.cacheDir, "video_cache_v2").deleteRecursively()
                        File(appCtx.cacheDir, "video_cache_v3").deleteRecursively()
                    } catch (_: Throwable) {}
                }
                val cacheDir = File(appCtx.cacheDir, "video_cache_v4")
                val evictor = LeastRecentlyUsedCacheEvictor(DevicePerformanceManager.videoDiskCacheBytes(appCtx))
                val databaseProvider = StandaloneDatabaseProvider(appCtx)
                simpleCache = SimpleCache(cacheDir, evictor, databaseProvider)
            } catch (e: Throwable) {
                android.util.Log.e("VideoCacheManager", "Failed to initialize cache", e)
            }
        }
    }

    fun getCache(context: Context): SimpleCache? {
        init(context)
        return simpleCache
    }

    fun createCacheDataSourceFactory(context: Context): androidx.media3.datasource.DataSource.Factory {
        init(context)
        val upstreamFactory = androidx.media3.datasource.okhttp.OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
        val defaultDataSourceFactory = androidx.media3.datasource.DefaultDataSource.Factory(context, upstreamFactory)
        
        val cache = simpleCache
        return if (cache != null) {
            CacheDataSource.Factory()
                .setCache(cache)
                .setUpstreamDataSourceFactory(defaultDataSourceFactory)
                .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)
        } else {
            defaultDataSourceFactory
        }
    }

    fun buildCachedMediaSource(context: Context, url: String): androidx.media3.exoplayer.source.MediaSource {
        val resolved = MediaResolver.resolveVideoUrl(url).ifBlank { url }
        val dataSourceFactory = createCacheDataSourceFactory(context)
        val mediaItem = androidx.media3.common.MediaItem.Builder()
            .setUri(Uri.parse(resolved))
            .build()
        return androidx.media3.exoplayer.source.DefaultMediaSourceFactory(dataSourceFactory)
            .createMediaSource(mediaItem)
    }

    fun buildUncachedMediaSource(context: Context, url: String): androidx.media3.exoplayer.source.MediaSource {
        val resolved = MediaResolver.resolveVideoUrl(url).ifBlank { url }
        val upstreamFactory = OkHttpDataSource.Factory(okHttpClient)
            .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
        val defaultDataSourceFactory = DefaultDataSource.Factory(context, upstreamFactory)
        val mediaItem = androidx.media3.common.MediaItem.Builder()
            .setUri(Uri.parse(resolved))
            .build()
        return androidx.media3.exoplayer.source.DefaultMediaSourceFactory(defaultDataSourceFactory)
            .createMediaSource(mediaItem)
    }

    fun evictFromCache(context: Context, url: String?) {
        if (url.isNullOrBlank()) return
        try {
            val cache = simpleCache ?: return
            val candidates = listOf(url, MediaResolver.resolveVideoUrl(url)).filter { it.isNotBlank() }.distinct()
            candidates.forEach { candidate ->
                val key = androidx.media3.datasource.cache.CacheKeyFactory.DEFAULT.buildCacheKey(
                    androidx.media3.datasource.DataSpec(Uri.parse(candidate))
                )
                cache.removeResource(key)
            }
        } catch (_: Throwable) {}
    }

    fun clearAllEntries(context: Context) {
        cancelPrefetches()
        try {
            val cache = simpleCache
            if (cache != null) {
                val keys = cache.keys.toList()
                keys.forEach { key ->
                    try {
                        cache.removeResource(key)
                    } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}
        try {
            listOf("video_cache", "video_cache_v2", "video_cache_v3").forEach { oldName ->
                val oldDir = File(context.cacheDir, oldName)
                if (oldDir.exists()) oldDir.deleteRecursively()
            }
        } catch (_: Throwable) {}
    }

    private val activePrefetches = java.util.concurrent.ConcurrentHashMap<String, kotlinx.coroutines.Job>()

    fun activePrefetchCount(): Int = activePrefetches.size

    fun isWifi(context: Context): Boolean {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? android.net.ConnectivityManager ?: return false
            val net = cm.activeNetwork ?: return false
            val caps = cm.getNetworkCapabilities(net) ?: return false
            caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_WIFI) ||
                    caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_ETHERNET)
        } catch (_: Throwable) {
            false
        }
    }

    fun isLowRam(context: Context): Boolean = DevicePerformanceManager.isConstrained(context)

    private val prefetchScope = CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    fun isCached(url: String): Boolean {
        val cache = simpleCache ?: return false
        if (url.isEmpty()) return false
        return try {
            val uri = Uri.parse(url)
            val key = androidx.media3.datasource.cache.CacheKeyFactory.DEFAULT.buildCacheKey(androidx.media3.datasource.DataSpec(uri))
            cache.getCachedBytes(key, 0, 256 * 1024) >= 128 * 1024L
        } catch (_: Throwable) {
            false
        }
    }

    fun cancelPrefetches() {
        activePrefetches.values.forEach { runCatching { it.cancel() } }
        activePrefetches.clear()
    }

    // Pre-fetch next Reels/Feed videos adaptively based on device RAM tier
    fun prefetchNextVideos(context: Context, urls: List<String>, maxCount: Int = 3) {
        val adaptiveMax = minOf(maxCount.coerceAtLeast(1), DevicePerformanceManager.maxPrefetchVideos(context))
        val validUrls = urls
            .map { MediaResolver.resolveVideoUrl(it) }
            .filter { it.isNotBlank() && !MediaResolver.isImage(it) && !MediaResolver.isEphemeralDeadHost(it) }
            .distinct()
            .take(adaptiveMax)
        validUrls.forEach { url ->
            prefetchVideo(context, url)
        }
    }

    // Pre-fetch next video streams adaptively in the background
    fun prefetchVideo(context: Context, url: String) {
        val resolvedUrl = MediaResolver.resolveVideoUrl(url)
        if (resolvedUrl.isEmpty() || MediaResolver.isEphemeralDeadHost(resolvedUrl)) return
        
        // Skip pre-fetching if it's already an image or local asset
        if (resolvedUrl.contains("type=image") || resolvedUrl.contains("/image/") || resolvedUrl.endsWith(".jpg") || resolvedUrl.endsWith(".jpeg") || resolvedUrl.endsWith(".png") || resolvedUrl.endsWith(".webp")) {
            return
        }

        val appCtx = context.applicationContext
        if (runCatching { appCtx.cacheDir.usableSpace in 1L until MIN_FREE_DISK_BYTES }.getOrDefault(false)) {
            return
        }

        init(appCtx)
        val cache = simpleCache ?: return

        // Skip if already in cache or currently prefetching
        if (isCached(resolvedUrl) || activePrefetches.containsKey(resolvedUrl)) {
            return
        }

        val wifi = isWifi(appCtx)
        val lowRam = isLowRam(appCtx)
        val liteMode = NetworkMonitor.effectiveLiteMode.value
        
        // Adaptive prefetch chunk size to cut RAM & data drain on constrained devices
        val chunkSize: Long = when {
            liteMode || lowRam -> 256 * 1024L
            wifi -> 1536 * 1024L
            else -> 768 * 1024L
        }

        val maxConcurrent = DevicePerformanceManager.maxPrefetchVideos(appCtx)
        if (activePrefetches.size >= maxConcurrent) {
            val oldestKey = activePrefetches.keys().toList().firstOrNull()
            if (oldestKey != null) {
                activePrefetches.remove(oldestKey)?.cancel()
            }
        }

        val jobHolder = arrayOfNulls<kotlinx.coroutines.Job>(1)
        val job = prefetchScope.launch {
            try {
                val uri = Uri.parse(resolvedUrl)
                val upstreamFactory = OkHttpDataSource.Factory(okHttpClient)
                    .setUserAgent("Mozilla/5.0 (Linux; Android 14) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36")
                val dataSource = DefaultDataSource.Factory(appCtx, upstreamFactory).createDataSource()
                val dataSpec = androidx.media3.datasource.DataSpec(uri, 0, chunkSize)
                
                val cacheWriter = androidx.media3.datasource.cache.CacheWriter(
                    CacheDataSource(cache, dataSource),
                    dataSpec,
                    null,
                    null
                )
                cacheWriter.cache()
            } catch (_: kotlinx.coroutines.CancellationException) {
                // Expected when user scrolls past or backgrounded
            } catch (e: Throwable) {
                android.util.Log.w("VideoCacheManager", "Prefetch aborted (${e.javaClass.simpleName})")
            } finally {
                val current = jobHolder[0]
                if (current != null) activePrefetches.remove(resolvedUrl, current)
                else activePrefetches.remove(resolvedUrl)
            }
        }
        jobHolder[0] = job
        activePrefetches.put(resolvedUrl, job)?.cancel()
    }
}
