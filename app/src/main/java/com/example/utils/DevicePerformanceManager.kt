package com.example.utils

import android.app.ActivityManager
import android.content.Context
import android.os.Build
import coil.Coil

/**
 * Adaptive RAM & GPU Performance Governor.
 * Detects physical RAM + JVM heap ceiling once (zero per-frame IPC) and scales image caches,
 * Media3 ExoPlayer buffers, prefetch concurrency, blur shaders, and GPU particle budgets so
 * Social India stays smooth (60fps/120fps) without OOMs or thermal throttling on 2GB–16GB phones.
 */
object DevicePerformanceManager {

    enum class Tier {
        LOW,
        BALANCED,
        HIGH
    }

    @Volatile
    private var cachedTier: Tier? = null

    fun resolveTierFromMetrics(
        totalRamBytes: Long,
        maxHeapBytes: Long,
        isLowRamDevice: Boolean
    ): Tier {
        if (isLowRamDevice) return Tier.LOW
        val gb = 1024L * 1024L * 1024L
        val mb = 1024L * 1024L
        return when {
            (totalRamBytes in 1L until (3600L * mb)) || (maxHeapBytes in 1L..256L * mb) -> Tier.LOW
            (totalRamBytes in 1L until (6500L * mb)) || (maxHeapBytes in 1L..384L * mb) -> Tier.BALANCED
            totalRamBytes <= 0L -> Tier.BALANCED
            totalRamBytes >= (6L * gb) -> Tier.HIGH
            else -> Tier.BALANCED
        }
    }

    fun getTier(context: Context): Tier {
        cachedTier?.let { return it }
        return try {
            val am = context.applicationContext.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager
            val memInfo = ActivityManager.MemoryInfo()
            am?.getMemoryInfo(memInfo)
            val totalRam = memInfo.totalMem
            val maxHeap = Runtime.getRuntime().maxMemory()
            val isLowRam = am?.isLowRamDevice == true
            resolveTierFromMetrics(totalRam, maxHeap, isLowRam).also { cachedTier = it }
        } catch (_: Throwable) {
            Tier.BALANCED.also { cachedTier = it }
        }
    }

    fun isConstrained(context: Context): Boolean =
        getTier(context) == Tier.LOW || NetworkMonitor.effectiveLiteMode.value

    fun coilMemoryCachePercent(context: Context): Double = when (getTier(context)) {
        Tier.LOW -> 0.12
        Tier.BALANCED -> 0.16
        Tier.HIGH -> 0.20
    }

    fun coilDiskCacheBytes(context: Context): Long = when (getTier(context)) {
        Tier.LOW -> 120L * 1024L * 1024L
        Tier.BALANCED -> 200L * 1024L * 1024L
        Tier.HIGH -> 250L * 1024L * 1024L
    }

    fun coilMaxParallelism(context: Context): Int = when (getTier(context)) {
        Tier.LOW -> 2
        Tier.BALANCED -> 3
        Tier.HIGH -> 4
    }

    fun videoDiskCacheBytes(context: Context): Long = when (getTier(context)) {
        Tier.LOW -> 150L * 1024L * 1024L
        Tier.BALANCED -> 240L * 1024L * 1024L
        Tier.HIGH -> 320L * 1024L * 1024L
    }

    fun exoPlayerPoolSize(context: Context): Int = when {
        isConstrained(context) -> 1
        else -> 2
    }

    fun exoMinBufferMs(context: Context): Int = when {
        isConstrained(context) -> 1500
        getTier(context) == Tier.BALANCED -> 2200
        else -> 2800
    }

    fun exoMaxBufferMs(context: Context): Int = when {
        isConstrained(context) -> 4000
        getTier(context) == Tier.BALANCED -> 6500
        else -> 9000
    }

    fun exoTargetBufferBytes(context: Context): Int = when {
        isConstrained(context) -> 1_536 * 1024
        getTier(context) == Tier.BALANCED -> 2_560 * 1024
        else -> 3_584 * 1024
    }

    fun maxPrefetchVideos(context: Context): Int = when {
        isConstrained(context) -> 1
        else -> 2
    }

    fun particleBudgetScale(context: Context): Float = when (getTier(context)) {
        Tier.LOW -> 0.38f
        Tier.BALANCED -> 0.62f
        Tier.HIGH -> 0.85f
    }

    fun effectFrameMinIntervalNanos(context: Context): Long = when (getTier(context)) {
        Tier.LOW -> 32_000_000L // ~30fps smooth pacing to cut GPU & battery load
        Tier.BALANCED -> 20_000_000L // ~50fps
        Tier.HIGH -> 16_000_000L // 60fps
    }

    fun supportsHardwareBlur(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !isConstrained(context)

    fun trimCachesSafely(context: Context, aggressive: Boolean) {
        val appCtx = context.applicationContext
        try {
            val memCache = Coil.imageLoader(appCtx).memoryCache
            if (aggressive) {
                memCache?.clear()
            } else {
                memCache?.trimMemory(android.content.ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW)
            }
        } catch (_: Throwable) {}
        try {
            ExoPlayerUtils.evictIdlePooledPlayers()
            if (aggressive) {
                ExoPlayerUtils.trimTransientPosterCaches()
            }
        } catch (_: Throwable) {}
        try {
            VideoCacheManager.cancelPrefetches()
            MediaPreloadManager.cancelPrefetches()
        } catch (_: Throwable) {}
    }
}
