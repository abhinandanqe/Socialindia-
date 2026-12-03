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
    fun `bitmap and matrix pipeline produce exact filter looks for warm, cool, B&W and Original`() {
        val base = FilterThumbnailCache.createNeutralPortraitPlaceholder(150)
        assertEquals(150, base.width)
        assertEquals(150, base.height)

        val originalOut = InstagramFilterPipeline.applyFilterToBitmap(base, "normal", 1f)
        val inkwellOut = InstagramFilterPipeline.applyFilterToBitmap(base, "inkwell", 1f)
        val toasterOut = InstagramFilterPipeline.applyFilterToBitmap(base, "toaster", 1f)
        val zeroClarendon = InstagramFilterPipeline.applyFilterToBitmap(base, "clarendon", 0f)
        assertEquals(150, originalOut.width)
        assertEquals(150, inkwellOut.height)
        assertEquals(150, toasterOut.width)
        assertEquals(android.graphics.Bitmap.Config.ARGB_8888, toasterOut.config)
        assertEquals(originalOut.getPixel(75, 55), zeroClarendon.getPixel(75, 55))
        assertTrue(
            "Toaster vignette strength should scale positively",
            InstagramFilterPipeline.interpolateParameters(InstagramFilterCatalog.findById("toaster"), 1f).vignette > 0.4f
        )

        fun transformRgb(filterId: String, intensity: Float, r: Float = 120f, g: Float = 120f, b: Float = 120f): Triple<Float, Float, Float> {
            val m = InstagramFilterPipeline.buildColorMatrixArray(InstagramFilterCatalog.findById(filterId), intensity)
            val outR = (m[0] * r + m[1] * g + m[2] * b + m[4]).coerceIn(0f, 255f)
            val outG = (m[5] * r + m[6] * g + m[7] * b + m[9]).coerceIn(0f, 255f)
            val outB = (m[10] * r + m[11] * g + m[12] * b + m[14]).coerceIn(0f, 255f)
            return Triple(outR, outG, outB)
        }

        val (origR, origG, origB) = transformRgb("normal", 1f)
        assertEquals(120f, origR, 0.01f)
        assertEquals(120f, origG, 0.01f)
        assertEquals(120f, origB, 0.01f)

        val (zeroR, zeroG, zeroB) = transformRgb("clarendon", 0f)
        assertEquals(120f, zeroR, 0.01f)
        assertEquals(120f, zeroG, 0.01f)
        assertEquals(120f, zeroB, 0.01f)

        val (kelvR, _, kelvB) = transformRgb("kelvin", 1f)
        assertTrue("Kelvin warm channel should boost red ($kelvR) over blue ($kelvB)", kelvR > kelvB)

        val (hudR, _, hudB) = transformRgb("hudson", 1f)
        assertTrue("Hudson icy blue channel should boost blue ($hudB) over red ($hudR)", hudB > hudR)

        val (inkR, inkG, inkB) = transformRgb("inkwell", 1f, r = 180f, g = 90f, b = 40f)
        assertEquals(inkR, inkG, 0.05f)
        assertEquals(inkG, inkB, 0.05f)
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
