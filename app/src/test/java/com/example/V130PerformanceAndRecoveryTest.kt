package com.example

import com.example.crash.CrashHandler
import com.example.utils.DevicePerformanceManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V130PerformanceAndRecoveryTest {

    @Test
    fun devicePerformanceManagerClassifiesRamTiersAccurately() {
        val gb = 1024L * 1024L * 1024L
        val mb = 1024L * 1024L

        // 3 GB device -> LOW even when OS isLowRamDevice flag is false
        assertEquals(
            DevicePerformanceManager.Tier.LOW,
            DevicePerformanceManager.resolveTierFromMetrics(3L * gb, 256L * mb, isLowRamDevice = false)
        )
        // Android Go flag -> LOW
        assertEquals(
            DevicePerformanceManager.Tier.LOW,
            DevicePerformanceManager.resolveTierFromMetrics(8L * gb, 512L * mb, isLowRamDevice = true)
        )
        // 4 GB - 6 GB mid-range -> BALANCED
        assertEquals(
            DevicePerformanceManager.Tier.BALANCED,
            DevicePerformanceManager.resolveTierFromMetrics(4L * gb, 384L * mb, isLowRamDevice = false)
        )
        // 8 GB flagship -> HIGH
        assertEquals(
            DevicePerformanceManager.Tier.HIGH,
            DevicePerformanceManager.resolveTierFromMetrics(8L * gb, 512L * mb, isLowRamDevice = false)
        )
    }

    @Test
    fun performanceBudgetsStayBoundedForSmoothnessAndLowRam() {
        val ctx = RuntimeEnvironment.getApplication()
        val coilPct = DevicePerformanceManager.coilMemoryCachePercent(ctx)
        val diskBytes = DevicePerformanceManager.videoDiskCacheBytes(ctx)
        val scale = DevicePerformanceManager.particleBudgetScale(ctx)

        assertTrue(coilPct in 0.10..0.20)
        assertTrue(diskBytes in 100L * 1024L * 1024L..320L * 1024L * 1024L)
        assertTrue(scale in 0.30f..0.90f)
        assertTrue(DevicePerformanceManager.maxPrefetchVideos(ctx) in 1..2)
        assertTrue(DevicePerformanceManager.exoPoolSizeCheck(ctx) in 1..2)
    }

    @Test
    fun crashHandlerExtractsRootCauseSafelyWithoutThrowing() {
        val root = IllegalStateException("Transient codec buffer glitch")
        val wrapped = RuntimeException("Wrapper", root)
        val info = CrashHandler.extractCrashInfo(Thread.currentThread(), wrapped)
        assertTrue(info.exceptionName.contains("IllegalStateException"))
        assertTrue(info.message.contains("Transient codec buffer glitch"))
    }
}

private fun DevicePerformanceManager.exoPoolSizeCheck(context: android.content.Context): Int =
    exoPlayerPoolSize(context)
