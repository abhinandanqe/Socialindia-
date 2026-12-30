package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.editor.*
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], application = android.app.Application::class)
class TimelineScreenshotTest {
    @get:Rule val compose = createComposeRule()

    @Test @Config(qualifiers = "w360dp-h800dp-xxhdpi")
    fun compactTimeline() = capture("compact")

    @Test @Config(qualifiers = "w600dp-h960dp-xhdpi")
    fun wideTimeline() = capture("wide")

    private fun capture(size: String) {
        val clip = EditorClip(uriString = "android.resource://com.socialindia/drawable/ic_launcher_foreground")
        val project = EditorProjectSnapshot(clips = listOf(clip, clip.copy(id = "second", durationMs = 5000)))
        var tool = EditorTool.NONE
        compose.setContent {
            EditorBottomTimelineDock(
                snapshot = project, isPlaying = false, playheadFraction = 0.35f, activeTool = EditorTool.TIMELINE,
                onTogglePlayPause = {}, onScrubPlayhead = {}, onSelectClip = {}, onTrimSelectedClip = { _, _ -> },
                onSplitSelectedClip = {}, onDeleteSelectedClip = {}, onReorderClip = { _, _ -> },
                onAddClipClick = {}, onSelectTool = { tool = it }
            )
        }
        // Wait for Coil's asynchronous thumbnail decode when recording screenshots.
        val output = java.io.File("build/screenshots/timeline-$size.png")
        if (System.getProperty("roborazzi.test.record") == "true") {
            compose.waitUntil(timeoutMillis = 15000) {
                compose.onRoot().captureRoboImage(filePath = output.path)
                val frame = javax.imageio.ImageIO.read(output)
                (frame.height / 4 until frame.height / 2 step 4).any { y ->
                    (frame.width / 3 until frame.width * 2 / 3 step 4).any { x ->
                        val rgb = frame.getRGB(x, y)
                        val blue = rgb and 255
                        val red = (rgb shr 16) and 255
                        blue > 115 && blue > red + 38
                    }
                }
            }
        }
        compose.onNodeWithText("+ Add audio").performClick()
        compose.runOnIdle { assertEquals(EditorTool.MUSIC, tool) }
        compose.onNodeWithText("+ Add text").performClick()
        compose.runOnIdle { assertEquals(EditorTool.TEXT, tool) }
    }
}
