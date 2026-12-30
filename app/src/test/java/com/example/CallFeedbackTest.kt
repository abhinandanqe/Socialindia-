package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.example.ui.EndedCallFeedback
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
@Config(qualifiers = "w360dp-h800dp-xxhdpi", sdk = [35], application = android.app.Application::class)
class CallFeedbackTest {
    @get:Rule val compose = createComposeRule()

    @Test fun failedRatingCanBeRetried() {
        val attempts = mutableListOf<String>()
        compose.setContent {
            EndedCallFeedback("", 63L, onClose = {}) { value, failure ->
                attempts.add(value)
                failure()
            }
        }
        compose.onNodeWithText("1:03").assertExists()
        compose.onRoot().captureRoboImage(filePath = "build/screenshots/call-feedback.png")
        compose.onNodeWithContentDescription("Not good").performClick()
        compose.onNodeWithText("Couldn't send feedback. Try again.").assertExists()
        compose.onNodeWithContentDescription("Good").performClick()
        compose.runOnIdle { assertEquals(listOf("not_good", "good"), attempts) }
    }
}
