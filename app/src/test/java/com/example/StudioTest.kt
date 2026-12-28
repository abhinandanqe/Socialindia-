package com.example

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.*
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.unit.dp
import com.example.studio.*
import java.io.IOException
import java.time.LocalDate
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.yield
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class StudioTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun interruptedCommandKeepsOneRequestIdAcrossSignInAndRetry() = runTest {
        val ids = mutableListOf<String>()
        val a =
            StudioActions(this) { op, input ->
                assertEquals("publish", op)
                ids.add(input.getString("request"))
                when (ids.size) {
                    1 -> throw IOException("Response lost")
                    2 -> throw StudioError("Sign in again")
                    else -> data()
                }
            }
        repeat(4) {
            a.send("publish", data("message" to "Welcome"))
            a.send("publish", data("message" to "Welcome"))
            yield()
        }
        assertEquals(4, ids.size)
        assertEquals(1, ids.take(3).distinct().size)
        assertNotEquals(ids[2], ids[3])
        assertEquals(2, a.revision)
        assertFalse(a.busy)
    }

    @Test
    fun editedCommandStartsFreshAfterFailure() = runTest {
        val ids = mutableListOf<String>()
        val messages = mutableListOf<String>()
        val a =
            StudioActions(this) { _, input ->
                ids.add(input.getString("request"))
                messages.add(input.getString("message"))
                throw IOException()
            }
        val body = data("message" to "First")
        a.send("publish", body)
        body.put("message", "Edited")
        yield()
        a.send("publish", body)
        yield()
        assertEquals(listOf("First", "Edited"), messages)
        assertNotEquals(ids.first(), ids.last())
        assertEquals(0, a.revision)
    }

    @Test
    fun rangeProgressAndRouting() {
        val today = LocalDate.parse("2026-05-01")
        assertTrue(validDates("2026-02-01", "2026-05-01", today))
        assertFalse(validDates("2026-01-31", "2026-05-01", today))
        assertFalse(validDates("2026-02-29", "2026-05-01", today))
        assertEquals("creator_studio/support", studioRoute("support"))
        assertEquals("creator_studio/overview", studioRoute("../admin"))
        assertEquals(1f, progress(110, 100), 0f)
        assertEquals("₹1.25", rupees(125))
    }

    @Test
    fun readOnlyOverviewOmitsUnavailableActionsAndIncome() {
        compose.setContent {
            MaterialTheme {
                Column { Overview(data("followers" to 23, "reportedViews" to 321)) { fail() } }
            }
        }
        compose.onNodeWithText("23").assertExists()
        compose.onNodeWithText("321").assertExists()
        compose.onNodeWithText("View requirements").assertDoesNotExist()
        compose.onNodeWithText("Estimated earnings", substring = true).assertDoesNotExist()
    }

    @Test
    fun pausedNoticeClosesWithoutStartingAnyTransaction() {
        var closed = false
        assertFalse(com.example.ui.PublicAccess.transactionsPaused)
        compose.setContent { MaterialTheme { com.example.ui.PausedTransactions { closed = true } } }
        compose.onNodeWithText("Close").performClick()
        compose.runOnIdle { assertTrue(closed) }
    }

    @Test
    fun rewardCardSeparatesPaidAndUnsettledApprovals() {
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(Modifier.width(310.dp).verticalScroll(rememberScrollState())) {
                    RewardCard(
                        data("approved" to 4520, "paid" to 300, "monthly" to 4100, "pending" to 150)
                    )
                }
            }
        }
        listOf("₹45.20", "₹42.20", "₹41.00", "₹1.50", "₹3.00").forEach {
            compose.onNodeWithText(it).assertExists()
        }
    }

    @Test
    fun identityReviewDoesNotAskForDocumentsOrResubmitPending() {
        compose.setContent {
            MaterialTheme {
                Column {
                    VerificationCard(actions(), data("status" to "Pending"))
                    ExclusiveLabel("subscription")
                }
            }
        }
        compose.onNodeWithText("Pending").assertExists()
        compose.onNodeWithText("Apply for verification").assertDoesNotExist()
        compose.onNodeWithText("Exclusive subscribers").assertExists()
    }

    @Test
    fun darkOverviewSupportsNarrowScreens() {
        var clicked = false
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(Modifier.width(300.dp).verticalScroll(rememberScrollState())) {
                    Overview(data("config" to data(), "status" to "Approved", "views" to 20)) {
                        clicked = true
                    }
                }
            }
        }
        compose.onNodeWithText("Approved").assertIsDisplayed()
        compose.onNodeWithText("View requirements").performScrollTo().performClick()
        compose.onNodeWithText("SIMULATION ONLY", substring = true).assertDoesNotExist()
        compose.runOnIdle { assertTrue(clicked) }
    }

    @Test
    fun lightThanksRequiresTextAndSendsSelectedHeartCount() {
        var sent = ""
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                Column(Modifier.width(320.dp).verticalScroll(rememberScrollState())) {
                    ThanksForm(actions()) { n, msg -> sent = "$n $msg" }
                }
            }
        }
        compose.onNodeWithTag("studio_send").assertIsNotEnabled()
        compose.onNodeWithText("3 hearts").performClick()
        compose.onNode(hasSetTextAction()).performTextInput("  Nicely done  ")
        compose.onNodeWithTag("studio_send").performScrollTo().performClick()
        compose.runOnIdle { assertEquals("3 Nicely done", sent) }
    }

    @Test
    fun dateFilteredCountsIgnoreReportedTotals() {
        compose.setContent {
            MaterialTheme {
                Column {
                    RangeReport(
                        data(
                            "reportedViews" to 9000,
                            "timeline" to
                                org.json
                                    .JSONArray()
                                    .put(data("views" to 20, "seconds" to 70, "thanks" to 2))
                                    .put(data("views" to 60, "seconds" to 20, "thanks" to 3)),
                        )
                    )
                }
            }
        }
        compose.onNodeWithText("1m 30s").assertExists()
        compose.onNodeWithText("₹", substring = true).assertDoesNotExist()
        compose.onNodeWithText("5").assertExists()
    }
}
