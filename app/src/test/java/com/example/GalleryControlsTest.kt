package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.example.ui.*
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class GalleryControlsTest {
    @get:Rule val compose = createComposeRule()

    @Test fun ownerActionsStayClickableAtLargeFontSize() {
        val actions = mutableListOf<String>()
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.8f)) {
                MaterialTheme {
                    Row(Modifier.width(280.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ProfileOwnerActions(
                            Color.Black, Color.LightGray, false,
                            edit = { actions.add("edit") }, share = { actions.add("share") },
                            scan = { actions.add("scan") }, discover = { actions.add("discover") }
                        )
                    }
                }
            }
        }
        listOf("Edit profile", "Share profile", "Scan Profile QR", "Discover People").forEach {
            compose.onNodeWithContentDescription(it).assertIsDisplayed().performClick()
        }
        compose.runOnIdle { assertEquals(listOf("edit","share","scan","discover"), actions) }
    }

    @Test fun gridButtonCyclesColumns() {
        compose.setContent {
            var count by remember { mutableIntStateOf(3) }
            MaterialTheme {
                ProfileGalleryTools(GalleryMedia.ALL, GallerySort.DEFAULT, count, {}, {}, { count = nextGridSize(count) })
            }
        }
        listOf(2,4,3).forEach {
            compose.onNodeWithTag("profile_grid_size").performClick()
            compose.onNodeWithText(it.toString()).assertIsDisplayed()
        }
    }

    @Test fun pausedTimelineCanSkipInEitherDirection() {
        val requests = mutableListOf<Boolean>()
        compose.setContent {
            MaterialTheme {
                SeekLine(0.5f, 0.75f, true, duration = 60000, paused = true,
                    skip = { requests.add(it) }, seek = {})
            }
        }
        compose.onNodeWithText("0:30 / 1:00").assertIsDisplayed()
        compose.onNodeWithContentDescription("Back 10 seconds").performClick()
        compose.onNodeWithContentDescription("Forward 10 seconds").performClick()
        compose.runOnIdle { assertEquals(listOf(false, true), requests) }
    }

    @Test fun fastPlaybackCanReturnToNormalAtNarrowWidth() {
        var rate by mutableFloatStateOf(1f)
        compose.setContent {
            MaterialTheme {
                Column(Modifier.width(280.dp)) {
                    ReelSpeedPicker(rate) { rate = it }
                }
            }
        }
        compose.onNodeWithText("10×").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(10f, rate, 0f) }
        compose.onNodeWithText("1×").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1f, rate, 0f) }
    }

    @Test fun cameraOnlyOffersWorkingGridTool() {
        var grid by mutableStateOf(false)
        compose.setContent {
            MaterialTheme {
                FlagshipCameraSideToolbar(onToggleGrid = { grid = !grid }, isGridOn = grid)
            }
        }
        compose.onNodeWithText("Beauty").assertDoesNotExist()
        compose.onNodeWithText("Filters").assertDoesNotExist()
        compose.onNodeWithText("Grid").assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(true, grid) }
    }

    @Test fun preLiveMessagesFitSmallScreens() {
        var host by mutableStateOf(true)
        compose.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(LocalDensity provides Density(density.density, 1.5f)) {
                MaterialTheme {
                    Box(Modifier.width(280.dp)) { LiveConnectionLabel(host) }
                }
            }
        }
        compose.onNodeWithText("Preview only").assertIsDisplayed()
        compose.onNodeWithText("Tap Start Live below to broadcast").assertIsDisplayed()
        compose.runOnIdle { host = false }
        compose.onNodeWithText("Joining stream").assertIsDisplayed()
        compose.onNodeWithText("Preview only").assertDoesNotExist()
    }

    @Test fun creatorReportSeparatesMissingFinalAmountFromEstimates() {
        val item = VideoStatement("p", "A long video title that wraps", "Under review",
            250L, null, java.math.BigDecimal("10"), 0L)
        compose.setContent {
            MaterialTheme {
                Box(Modifier.width(280.dp)) {
                    VideoStatementRow(item, java.text.NumberFormat.getCurrencyInstance(java.util.Locale("en", "IN")))
                }
            }
        }
        compose.onNodeWithText("250 qualified views").assertIsDisplayed()
        compose.onNodeWithText("Finalized  Not reported").assertIsDisplayed()
        compose.onNodeWithText("Estimate", substring = true).assertIsDisplayed()
    }
}
