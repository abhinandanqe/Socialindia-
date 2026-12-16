package com.example

import com.example.crash.CrashHandler
import com.example.utils.DevicePerformanceManager
import com.example.utils.GoogleDriveOAuthHelper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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

    @Test
    fun googleDriveOAuthHelperParsesInstalledWebAndInvalidJsonCleanly() {
        val installedJson = """
            {"installed":{"client_id":"123-abc.apps.googleusercontent.com","project_id":"socialindia-2cdf0","client_secret":"GOCSPX-secret1"}}
        """.trimIndent()
        val parsedInstalled = GoogleDriveOAuthHelper.parseGoogleOAuthClientJson(installedJson)
        assertNotNull(parsedInstalled)
        assertEquals("123-abc.apps.googleusercontent.com", parsedInstalled?.clientId)
        assertEquals("GOCSPX-secret1", parsedInstalled?.clientSecret)
        assertEquals("socialindia-2cdf0", parsedInstalled?.projectId)

        val webJson = """
            {"web":{"client_id":"456-web.apps.googleusercontent.com","project_id":"p2","client_secret":"GOCSPX-secret2"}}
        """.trimIndent()
        val parsedWeb = GoogleDriveOAuthHelper.parseGoogleOAuthClientJson(webJson)
        assertNotNull(parsedWeb)
        assertEquals("456-web.apps.googleusercontent.com", parsedWeb?.clientId)
        assertEquals("GOCSPX-secret2", parsedWeb?.clientSecret)

        val androidClientOnlyJson = """
            {"installed":{"client_id":"714856332289-g75uq08o85l5p8vihgp07rs10k2i9umt.apps.googleusercontent.com","project_id":"still-gravity-460711-h8"}}
        """.trimIndent()
        val parsedAndroid = GoogleDriveOAuthHelper.parseGoogleOAuthClientJson(androidClientOnlyJson)
        assertNotNull(parsedAndroid)
        assertEquals("714856332289-g75uq08o85l5p8vihgp07rs10k2i9umt.apps.googleusercontent.com", parsedAndroid?.clientId)
        assertEquals("", parsedAndroid?.clientSecret)

        assertNull(GoogleDriveOAuthHelper.parseGoogleOAuthClientJson("not json at all"))
        assertNull(GoogleDriveOAuthHelper.parseGoogleOAuthClientJson("{\"installed\":{\"client_id\":\"\"}}"))
    }
}

private fun DevicePerformanceManager.exoPoolSizeCheck(context: android.content.Context): Int =
    exoPlayerPoolSize(context)
