package com.example.utils

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import coil.Coil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

data class MediaCacheSnapshot(
    val videoCacheBytes: Long,
    val imageCacheBytes: Long,
    val totalBytes: Long,
    val formattedVideo: String,
    val formattedImage: String,
    val formattedTotal: String
)

/**
 * Unified IO-safe media cache measurement and cleanup helper shared by
 * Settings → Performance & Storage and automatic low-RAM maintenance.
 */
object MediaCacheMaintenance {

    private val videoCacheFolderNames = listOf(
        "video_cache_v4",
        "media_preload_cache",
        "video_cache",
        "video_cache_v2",
        "video_cache_v3"
    )
    private const val IMAGE_CACHE_FOLDER = "coil_image_cache"

    fun formatBytes(bytes: Long): String {
        val safe = bytes.coerceAtLeast(0L)
        return when {
            safe < 1024L -> "$safe B"
            safe < 1024L * 1024L -> String.format(Locale.US, "%.1f KB", safe / 1024.0)
            safe < 1024L * 1024L * 1024L -> String.format(Locale.US, "%.1f MB", safe / (1024.0 * 1024.0))
            else -> String.format(Locale.US, "%.2f GB", safe / (1024.0 * 1024.0 * 1024.0))
        }
    }

    fun measureDirectoryBytes(dir: File?): Long {
        if (dir == null || !dir.exists()) return 0L
        if (dir.isFile) return dir.length().coerceAtLeast(0L)
        var total = 0L
        val stack = ArrayDeque<File>()
        stack.addLast(dir)
        while (stack.isNotEmpty()) {
            val current = stack.removeLast()
            val children = try {
                current.listFiles()
            } catch (_: Throwable) {
                null
            } ?: continue
            for (child in children) {
                if (child.isDirectory) {
                    stack.addLast(child)
                } else {
                    total += child.length().coerceAtLeast(0L)
                }
            }
        }
        return total
    }

    fun measureCacheSync(context: Context): MediaCacheSnapshot {
        val cacheRoot = context.applicationContext.cacheDir
        val videoBytes = videoCacheFolderNames.sumOf { folder ->
            measureDirectoryBytes(File(cacheRoot, folder))
        }
        val imageBytes = measureDirectoryBytes(File(cacheRoot, IMAGE_CACHE_FOLDER))
        val total = videoBytes + imageBytes
        return MediaCacheSnapshot(
            videoCacheBytes = videoBytes,
            imageCacheBytes = imageBytes,
            totalBytes = total,
            formattedVideo = formatBytes(videoBytes),
            formattedImage = formatBytes(imageBytes),
            formattedTotal = formatBytes(total)
        )
    }

    suspend fun measureCache(context: Context): MediaCacheSnapshot = withContext(Dispatchers.IO) {
        measureCacheSync(context)
    }

    @OptIn(UnstableApi::class)
    suspend fun clearAllMediaCaches(context: Context): MediaCacheSnapshot = withContext(Dispatchers.IO) {
        val appCtx = context.applicationContext
        try {
            MediaPreloadManager.cancelPrefetches()
        } catch (_: Throwable) {}
        try {
            VideoCacheManager.clearAllEntries(appCtx)
        } catch (_: Throwable) {}
        try {
            ExoPlayerUtils.evictIdlePooledPlayers()
            ExoPlayerUtils.trimTransientPosterCaches()
        } catch (_: Throwable) {}
        try {
            val loader = Coil.imageLoader(appCtx)
            loader.memoryCache?.clear()
            loader.diskCache?.clear()
        } catch (_: Throwable) {}
        try {
            val imgDir = File(appCtx.cacheDir, IMAGE_CACHE_FOLDER)
            if (imgDir.exists()) {
                imgDir.listFiles()?.forEach { child ->
                    try {
                        child.deleteRecursively()
                    } catch (_: Throwable) {}
                }
            }
        } catch (_: Throwable) {}
        try {
            val preloadDir = File(appCtx.cacheDir, "media_preload_cache")
            if (preloadDir.exists()) {
                preloadDir.deleteRecursively()
            }
        } catch (_: Throwable) {}
        measureCacheSync(appCtx)
    }
}
