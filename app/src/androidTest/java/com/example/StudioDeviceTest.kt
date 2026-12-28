package com.example

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.runner.AndroidJUnitRunner
import com.example.studio.CreatorStudio
import com.example.studio.PrivatePublish
import com.example.studio.ProgramAdminRow
import com.example.studio.RewardCard
import com.example.studio.ThanksForm
import com.example.studio.VerificationCard
import com.example.studio.actions
import com.example.studio.data
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

/** The isolated UI job must not launch the normal application's background services. */
class StudioDeviceRunner : AndroidJUnitRunner() {
    override fun newApplication(cl: ClassLoader, className: String, context: Context): Application =
        super.newApplication(cl, Application::class.java.name, context)
}

@RunWith(AndroidJUnit4::class)
class StudioDeviceTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun studioNavigationWorksWithoutAConnectedAccount() {
        var exits = 0
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) { CreatorStudio("overview") { exits++ } }
        }
        compose.onNodeWithText("Creator Studio").assertIsDisplayed()
        compose.onNodeWithText("Content").performClick()
        compose.onNodeWithText("Content").assertIsSelected()
        compose.onNodeWithContentDescription("Refresh report").performClick()
        compose.onNodeWithContentDescription("Back").performClick()
        compose.runOnIdle { assertEquals(1, exits) }
    }

    @Test
    fun freeThanksFormEnforcesTextAndHeartSelection() {
        val submissions = mutableListOf<Pair<Int, String>>()
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    ThanksForm(actions()) { count, message -> submissions.add(count to message) }
                }
            }
        }
        compose.onNodeWithTag("studio_send").assertIsNotEnabled()
        compose.onNodeWithText("3 hearts").performScrollTo().performClick()
        compose.onNode(hasSetTextAction()).performTextInput("  Thank you  ")
        compose.onNodeWithTag("studio_send").performScrollTo().performClick()
        compose.runOnIdle { assertEquals(listOf(3 to "Thank you"), submissions) }
    }

    @Test
    fun verificationAndRewardsRespectNarrowLayouts() {
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(Modifier.width(310.dp).verticalScroll(rememberScrollState())) {
                    RewardCard(data("approved" to 1300L, "paid" to 300L))
                    VerificationCard(actions(), data("status" to "Pending"))
                }
            }
        }
        compose.onNodeWithText("₹10.00").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Pending").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Apply for verification").assertDoesNotExist()
    }

    @Test
    fun reviewNeedsReasonAndAmount() {
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    ProgramAdminRow(
                        "grants",
                        data("id" to "test", "post" to "post", "status" to "Pending"),
                        actions(),
                    )
                }
            }
        }
        compose.onNodeWithText("Approve").assertIsNotEnabled()
        compose.onNodeWithText("Reject").assertIsNotEnabled()
        compose.onNodeWithText("Hold").assertIsNotEnabled()
    }

    @Test
    fun privateUploadCanBeCancelledBeforeReadingMedia() {
        var cancelled = false
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                PrivatePublish(
                    android.net.Uri.EMPTY,
                    "photo",
                    "subscription",
                    "Photo",
                    { cancelled = true },
                    { error("Unexpected upload") },
                )
            }
        }
        compose.onNodeWithText("Exclusive subscribers").assertIsDisplayed()
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(true, cancelled) }
    }
}
