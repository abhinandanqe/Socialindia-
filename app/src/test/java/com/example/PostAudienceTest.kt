package com.example

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.ui.PostAudienceSheet
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class PostAudienceTest {
    @get:Rule val compose = createComposeRule()

    @Test fun audienceChangesOnlyOnExplicitSelection() {
        var selected = "Everyone can view this post"
        compose.setContent {
            PostAudienceSheet(selected, privatePublishing = true, verifiedCreator = false, onDismiss = {}) {
                selected = it
            }
        }
        compose.onNodeWithText("Exclusive subscribers").assertDoesNotExist()
        compose.onNodeWithText("Close Friends").performClick()
        compose.runOnIdle { assertEquals("Close Friends ★", selected) }
    }
}
