package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.filters.FilterCategory
import com.example.filters.FilterThumbnailCache
import com.example.filters.InstagramFilterCatalog
import com.example.filters.InstagramFilterPipeline
import com.example.filters.InstagramFilterStrip
import com.example.model.FirebasePost
import com.example.model.Story
import com.example.model.StoryUiModel
import com.example.model.Video
import com.example.ui.editor.EDITOR_FILTER_PRESETS
import com.example.ui.editor.EditorProjectSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class InstagramFilterPipelineTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `catalog has Original first plus all 30 Instagram filters and syncs to editor presets`() {
        val presets = InstagramFilterCatalog.presets
        assertEquals(31, presets.size)
        assertEquals("normal", presets.first().id)
        assertEquals("Original", presets.first().name)
        assertEquals(FilterCategory.ORIGINAL, presets.first().category)

        val expectedNames = listOf(
            "Original",
            "Clarendon", "Hudson", "Lark", "Aden", "Perpetua", "Amaro",
            "Valencia", "Nashville", "Rise", "Kelvin", "Toaster", "Walden", "Juno", "Mayfair", "Earlybird",
            "Gingham", "Reyes", "Slumber", "Crema", "1977", "Sierra",
            "Moon", "Inkwell", "Willow",
            "Lo-Fi", "X-Pro II", "Ludwig", "Brannan", "Sutro", "Hefe"
        )
        assertEquals(expectedNames, presets.map { it.name })
        assertEquals(presets.map { it.id }, EDITOR_FILTER_PRESETS.map { it.id })
    }

    @Test
    fun `intensity interpolation scales smoothly between identity and full filter`() {
        val clarendon = InstagramFilterCatalog.findById("clarendon")
        val zero = InstagramFilterPipeline.interpolateParameters(clarendon, intensity = 0f)
        assertEquals(0f, zero.brightness, 0.0001f)
        assertEquals(1f, zero.contrast, 0.0001f)
        assertEquals(1f, zero.saturation, 0.0001f)
        assertEquals(0f, zero.tintAlpha, 0.0001f)

        val half = InstagramFilterPipeline.interpolateParameters(clarendon, intensity = 0.5f)
        assertEquals((1f + clarendon.contrast) / 2f, half.contrast, 0.001f)
        assertEquals((1f + clarendon.saturation) / 2f, half.saturation, 0.001f)

        val inkwell = InstagramFilterCatalog.findById("inkwell")
        val fullBw = InstagramFilterPipeline.interpolateParameters(inkwell, intensity = 1f)
        assertEquals(0f, fullBw.saturation, 0.0001f)
        val halfBw = InstagramFilterPipeline.interpolateParameters(inkwell, intensity = 0.5f)
        assertEquals(0.5f, halfBw.saturation, 0.001f)

        assertTrue(InstagramFilterPipeline.isIdentityFilter("normal", 1f))
        assertTrue(InstagramFilterPipeline.isIdentityFilter("clarendon", 0f))
        assertFalse(InstagramFilterPipeline.isIdentityFilter("clarendon", 0.4f))
    }

    @Test
    fun `bitmap pipeline renders distinct filtered portrait pixels using shared color math`() {
        val base = FilterThumbnailCache.createNeutralPortraitPlaceholder(150)
        assertEquals(150, base.width)
        assertEquals(150, base.height)

        val originalOut = InstagramFilterPipeline.applyFilterToBitmap(base, "normal", 1f)
        val inkwellOut = InstagramFilterPipeline.applyFilterToBitmap(base, "inkwell", 1f)
        val kelvinOut = InstagramFilterPipeline.applyFilterToBitmap(base, "kelvin", 1f)

        val origCenter = originalOut.getPixel(75, 55)
        val inkCenter = inkwellOut.getPixel(75, 55)
        val kelvCenter = kelvinOut.getPixel(75, 55)

        // Inkwell high contrast grayscale differs from warm Kelvin & Original
        val kelvR = android.graphics.Color.red(kelvCenter)
        val kelvB = android.graphics.Color.blue(kelvCenter)
        assertTrue("Kelvin warm channel should boost red over blue", kelvR > kelvB)
        assertNotEquals(origCenter, inkCenter)

        // Zero intensity produces exact pixel parity with Original for any preset
        val zeroClarendon = InstagramFilterPipeline.applyFilterToBitmap(base, "clarendon", 0f)
        assertEquals(origCenter, zeroClarendon.getPixel(75, 55))
    }

    @Test
    fun `strip shows Original first, highlights selection, and opens intensity slider on second tap`() {
        var selectedId = "normal"
        var intensity = 1f

        composeRule.setContent {
            val stateId = androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf("normal") }
            val stateAlpha = androidx.compose.runtime.remember { androidx.compose.runtime.mutableFloatStateOf(1f) }
            InstagramFilterStrip(
                selectedFilterId = stateId.value,
                filterIntensity = stateAlpha.floatValue,
                mediaUriString = null,
                isVideo = false,
                onSelectFilter = { id ->
                    stateId.value = id
                    selectedId = id
                    stateAlpha.floatValue = 1f
                    intensity = 1f
                },
                onIntensityChange = { alpha ->
                    stateAlpha.floatValue = alpha
                    intensity = alpha
                }
            )
        }

        composeRule.onNodeWithText("Original").assertIsDisplayed()
        composeRule.onNodeWithTag("instagram_filter_tile_clarendon").performClick()
        assertEquals("clarendon", selectedId)
        composeRule.onNodeWithTag("filter_intensity_slider").assertDoesNotExist()

        // Tap selected tile again -> intensity slider opens
        composeRule.onNodeWithTag("instagram_filter_tile_clarendon").performClick()
        composeRule.onNodeWithTag("filter_intensity_slider").assertIsDisplayed()
    }

    @Test
    fun `data models preserve filterId, intensity, and baked flag cleanly`() {
        val post = FirebasePost(id = "p1", filterId = "toaster", filterIntensity = 0.72f, isFilterBaked = false)
        val video = Video(id = post.id, filterId = post.filterId, filterIntensity = post.filterIntensity, isFilterBaked = post.isFilterBaked)
        val story = Story(id = "s1", filterId = "valencia", filterIntensity = 0.85f, isFilterBaked = true)
        val storyUi = StoryUiModel(id = story.id, username = "u", avatarUrl = "", imageUrl = "", textOverlay = "", filterId = story.filterId, filterIntensity = story.filterIntensity, isFilterBaked = story.isFilterBaked)
        val snap = EditorProjectSnapshot(filterId = "juno", filterIntensity = 0.65f)

        assertEquals("toaster", video.filterId)
        assertEquals(0.72f, video.filterIntensity, 0.001f)
        assertFalse(video.isFilterBaked)
        assertEquals("valencia", storyUi.filterId)
        assertEquals(0.85f, storyUi.filterIntensity, 0.001f)
        assertTrue(storyUi.isFilterBaked)
        assertEquals("juno", snap.filterId)
        assertEquals(0.65f, snap.filterIntensity, 0.001f)
    }
}
