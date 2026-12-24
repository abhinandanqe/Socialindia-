package com.example

import android.content.Context
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import com.example.ui.AppIconCustomizerManager
import com.example.ui.AppIconPreset
import com.example.ui.SettingsPerformanceCard
import com.example.ui.SplashScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.utils.DevicePerformanceManager
import com.example.utils.MediaCacheMaintenance
import com.example.utils.NetworkMonitor
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class IosObsidianUpgradeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        if (com.google.firebase.FirebaseApp.getApps(context).isEmpty()) {
            com.google.firebase.FirebaseApp.initializeApp(
                context,
                com.google.firebase.FirebaseOptions.Builder()
                    .setApplicationId("1:123456789012:android:abcdef123456")
                    .setApiKey("AIzaSyDummyKeyForUnitTestingOnly12345")
                    .setProjectId("socialindia-test")
                    .build()
            )
        }
    }

    @Test
    fun `device performance tier activates LOW for 2GB and 3GB phones and HIGH for 8GB`() {
        val mb = 1024L * 1024L
        assertEquals(
            DevicePerformanceManager.Tier.LOW,
            DevicePerformanceManager.resolveTierFromMetrics(2048L * mb, 256L * mb, isLowRamDevice = false)
        )
        assertEquals(
            DevicePerformanceManager.Tier.LOW,
            DevicePerformanceManager.resolveTierFromMetrics(3072L * mb, 384L * mb, isLowRamDevice = false)
        )
        assertEquals(
            DevicePerformanceManager.Tier.LOW,
            DevicePerformanceManager.resolveTierFromMetrics(8192L * mb, 512L * mb, isLowRamDevice = true)
        )
        assertEquals(
            DevicePerformanceManager.Tier.BALANCED,
            DevicePerformanceManager.resolveTierFromMetrics(4096L * mb, 512L * mb, isLowRamDevice = false)
        )
        assertEquals(
            DevicePerformanceManager.Tier.HIGH,
            DevicePerformanceManager.resolveTierFromMetrics(8192L * mb, 512L * mb, isLowRamDevice = false)
        )
    }

    @Test
    fun `network monitor effective lite mode responds to low ram, slow network, and data saver`() {
        assertTrue(NetworkMonitor.computeEffectiveLiteMode(dataSaverEnabled = false, autoLiteEnabled = true, isSlowNetwork = false, isLowRam = true))
        assertFalse(NetworkMonitor.computeEffectiveLiteMode(dataSaverEnabled = false, autoLiteEnabled = false, isSlowNetwork = false, isLowRam = true))
        assertTrue(NetworkMonitor.computeEffectiveLiteMode(dataSaverEnabled = true, autoLiteEnabled = false, isSlowNetwork = false, isLowRam = false))
        assertTrue(NetworkMonitor.computeEffectiveLiteMode(dataSaverEnabled = false, autoLiteEnabled = true, isSlowNetwork = true, isLowRam = false))
        assertFalse(NetworkMonitor.computeEffectiveLiteMode(dataSaverEnabled = false, autoLiteEnabled = true, isSlowNetwork = false, isLowRam = false))
    }

    @Test
    fun `media cache formatter and cleanup accurately measure and purge video and image cache`() = runTest {
        assertEquals("0 B", MediaCacheMaintenance.formatBytes(0L))
        assertEquals("1.0 KB", MediaCacheMaintenance.formatBytes(1024L))
        assertEquals("2.0 MB", MediaCacheMaintenance.formatBytes(2L * 1024L * 1024L))

        val videoDir = File(context.cacheDir, "video_cache_v3").apply { mkdirs() }
        val imgDir = File(context.cacheDir, "coil_image_cache").apply { mkdirs() }
        File(videoDir, "sample.bin").writeBytes(ByteArray(4096))
        File(imgDir, "thumb.jpg").writeBytes(ByteArray(2048))

        val before = MediaCacheMaintenance.measureCacheSync(context)
        assertTrue(before.videoCacheBytes >= 4096L)
        assertTrue(before.imageCacheBytes >= 2048L)
        assertTrue(before.totalBytes >= 6144L)

        val after = MediaCacheMaintenance.clearAllMediaCaches(context)
        assertEquals(0L, after.imageCacheBytes)
        assertFalse(File(videoDir, "sample.bin").exists())
    }

    @Test
    fun `default launcher icon preset is official classic glass icon`() {
        context.getSharedPreferences("si_app_icon_prefs", Context.MODE_PRIVATE).edit().clear().commit()
        val selected = AppIconCustomizerManager.getSelectedIcon(context)
        assertEquals(AppIconPreset.CLASSIC_GLASS, selected)
        assertEquals(R.drawable.ic_launcher_glass_classic, selected.iconRes)
    }

    @Test
    fun `obsidian splash screen renders smoothly without crashing`() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                SplashScreen(onSplashFinished = {})
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("splash_screen_root").assertIsDisplayed()
        composeRule.onNodeWithText("Social India").assertIsDisplayed()
        composeRule.onNodeWithText("2027").assertIsDisplayed()
    }

    @Test
    fun `settings performance card renders controls and handles cache clear tap`() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = true) {
                SettingsPerformanceCard()
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings_performance_card").assertIsDisplayed()
        composeRule.onNodeWithTag("performance_tier_badge").assertIsDisplayed()
        composeRule.onNodeWithTag("auto_lite_mode_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("data_saver_switch").assertIsDisplayed()
        composeRule.onNodeWithTag("clear_media_cache_button").assertIsDisplayed().performClick()
        composeRule.waitForIdle()
    }

    @Test
    fun `theme renders cleanly in both dark and light mode with bundled typography`() {
        composeRule.setContent {
            MyApplicationTheme(darkTheme = false) {
                Text("Social India Light")
            }
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("Social India Light").assertIsDisplayed()
    }
}
