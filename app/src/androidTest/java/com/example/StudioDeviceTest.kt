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
import androidx.compose.ui.graphics.asAndroidBitmap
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

    @Test fun deleteForMeConfirmationAndUndo() {
        val selected = com.example.ui.chat.MessageSelection().apply { toggle("first"); toggle("second") }
        val calls = mutableListOf<Boolean>()
        compose.setContent {
            MaterialTheme(colorScheme = darkColorScheme()) {
                Column(Modifier.width(320.dp)) {
                    com.example.ui.chat.SelectionBar(selected) { ids, hide ->
                        calls.add(hide)
                        ids
                    }
                }
            }
        }
        compose.onNodeWithText("Delete for you (2)").performClick()
        compose.onNodeWithText("Delete messages for you?").assertIsDisplayed()
        val app = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        app.openFileOutput("selection.png", Context.MODE_PRIVATE).use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
        compose.onNodeWithText("Cancel").performClick()
        compose.runOnIdle { assertEquals(emptyList<Boolean>(), calls) }
        compose.onNodeWithText("Delete for you (2)").performClick()
        compose.onNode(hasText("Delete for you (2)") and hasAnyAncestor(isDialog())).performClick()
        compose.onNodeWithText("Undo").performClick()
        compose.runOnIdle { assertEquals(listOf(true,false), calls) }
    }

    @Test fun profileScannerDecodesLocalCodeAndFourTilesKeepOrder() {
        val size = 360
        val bits = com.google.zxing.qrcode.QRCodeWriter().encode("socialindia://profile/sample",
            com.google.zxing.BarcodeFormat.QR_CODE, size, size)
        val pixels = IntArray(size * size) { if (bits[it % size, it / size]) android.graphics.Color.BLACK else android.graphics.Color.WHITE }
        val bitmap = android.graphics.Bitmap.createBitmap(pixels, size, size, android.graphics.Bitmap.Config.ARGB_8888)
        assertEquals("sample",com.example.ui.chat.readProfileQr(bitmap))
        val colours = listOf(android.graphics.Color.RED,android.graphics.Color.GREEN,
            android.graphics.Color.BLUE,android.graphics.Color.YELLOW)
        val images = colours.map { c -> android.graphics.Bitmap.createBitmap(32,32,android.graphics.Bitmap.Config.ARGB_8888).apply { eraseColor(c) } }
        val grid = com.example.ui.chat.montage(images)
        for (i in colours.indices) assertEquals(colours[i],grid.getPixel(240 + i%2*480,320 + i/2*640))
        bitmap.recycle()
        grid.recycle()
        images.forEach { it.recycle() }
    }

    @Test fun mapPrivacyDefaultsToNoOneAndShowsExpiry() {
        val session = com.example.ui.MapSession("isolated")
        compose.setContent {
            MaterialTheme(colorScheme = lightColorScheme()) {
                com.example.ui.MapPrivacyDialog(session, androidx.compose.ui.platform.LocalContext.current,
                    { error("Unexpected permission request") }, {})
            }
        }
        compose.onNodeWithText("No one").performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Done").assertIsDisplayed()
        compose.onNodeWithTag("map_friends",useUnmergedTree=true).assertIsNotEnabled()
        compose.onNodeWithTag("map_no_one",useUnmergedTree=true).assertIsSelected()
        compose.onNodeWithText("Learn more").performScrollTo().performClick()
        compose.onNodeWithText("If offline",substring=true).performScrollTo().assertIsDisplayed()
        val app = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val bitmap = compose.onNode(isDialog()).captureToImage().asAndroidBitmap()
        app.openFileOutput("map-privacy.png", Context.MODE_PRIVATE).use {
            check(bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
    }

    @Test fun createModeProducesLocalPortraitCard() {
        val card = com.example.ui.chat.gradientCard("नमस्ते!\nSocial India", intArrayOf(0xff4D5FFF.toInt(),0xff982A84.toInt()))
        assertEquals(720,card.width)
        assertEquals(1280,card.height)
        check(card.getPixel(0,0) != card.getPixel(0,1279))
        val app = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        app.openFileOutput("create-card.png", Context.MODE_PRIVATE).use {
            check(card.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
        }
        card.recycle()
    }

    @Test fun boomerangExportsPlayableSilentVideo() {
        val app = androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val frames = listOf(android.graphics.Color.RED, android.graphics.Color.GREEN, android.graphics.Color.BLUE,
            android.graphics.Color.YELLOW,android.graphics.Color.CYAN,android.graphics.Color.MAGENTA).map { color ->
            val tile = android.graphics.Bitmap.createBitmap(480,854,android.graphics.Bitmap.Config.ARGB_8888)
            tile.eraseColor(color)
            com.example.ui.chat.writePhoto(app,tile)
        }
        val reader = android.media.MediaMetadataRetriever()
        try {
            val export = kotlinx.coroutines.runBlocking {
                kotlinx.coroutines.withTimeout(30000L) { com.example.ui.chat.exportLoop(app,frames) }
            }
            reader.setDataSource(export.absolutePath)
            val ms = reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)!!.toLong()
            check(ms in 850..1150) { "Unexpected duration $ms" }
            assertEquals(null, reader.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO))
            for ((timeUs,expected) in listOf(0L to android.graphics.Color.RED,500000L to android.graphics.Color.MAGENTA,
                800000L to android.graphics.Color.BLUE)) {
                val image = checkNotNull(reader.getFrameAtTime(timeUs,android.media.MediaMetadataRetriever.OPTION_CLOSEST))
                val pixel = image.getPixel(image.width/2,image.height/2)
                for (shift in listOf(16,8,0)) {
                    check(kotlin.math.abs(((pixel shr shift) and 255)-((expected shr shift) and 255)) < 55) {
                        "Unexpected loop order at $timeUs"
                    }
                }
                image.recycle()
            }
            export.copyTo(java.io.File(app.filesDir,"loop-test.mp4"),overwrite=true)
            export.delete()
        } finally {
            reader.release()
            frames.forEach { it.delete() }
        }
    }
}
