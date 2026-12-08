package com.example

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.example.model.FirebasePost
import com.example.model.GlobalUploadManager
import com.example.model.Video
import com.example.security.AccountSuspensionManager
import com.example.security.BannedPopupInfo
import com.example.ui.GlobalState
import com.example.ui.security.BannedAccountRedAlertDialog
import com.example.utils.MediaResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class V118FeaturesTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun `banned user triggers red alert dialog with hindi ban message and actions`() {
        var switchClicked = false
        var logoutClicked = false
        val info = BannedPopupInfo(
            reason = "Admin ne policy violation par ban kiya hai",
            accountStatus = "BANNED",
            username = "test_user"
        )

        composeRule.setContent {
            BannedAccountRedAlertDialog(
                info = info,
                onSwitchAccount = { switchClicked = true },
                onLogout = { logoutClicked = true }
            )
        }

        composeRule.onNodeWithText("Ye account ban ho chuka hai").assertIsDisplayed()
        composeRule.onNodeWithText("ACCOUNT BANNED").assertIsDisplayed()
        composeRule.onNodeWithText("@test_user").assertIsDisplayed()
        composeRule.onNodeWithText("Admin ne policy violation par ban kiya hai").assertIsDisplayed()

        composeRule.onNodeWithText("Switch Account").performClick()
        assertTrue(switchClicked)
        composeRule.onNodeWithText("Log Out / Dusri ID Chalayein").performClick()
        assertTrue(logoutClicked)
    }

    @Test
    fun `publicly hidden status blocks banned and active suspended users but allows expired suspensions`() {
        val now = 1_700_000_000_000L
        assertTrue(AccountSuspensionManager.isPubliclyHiddenStatus(isBanned = true, accountStatus = "ACTIVE", nowMs = now))
        assertTrue(AccountSuspensionManager.isPubliclyHiddenStatus(isBanned = false, accountStatus = "BANNED", nowMs = now))
        assertTrue(AccountSuspensionManager.isPubliclyHiddenStatus(isBanned = false, accountStatus = "SUSPENDED", suspendedUntil = 0L, nowMs = now))
        assertTrue(AccountSuspensionManager.isPubliclyHiddenStatus(isBanned = false, accountStatus = "SUSPENDED", suspendedUntil = now + 60_000L, nowMs = now))
        assertFalse(AccountSuspensionManager.isPubliclyHiddenStatus(isBanned = false, accountStatus = "SUSPENDED", suspendedUntil = now - 10_000L, nowMs = now))
        assertFalse(AccountSuspensionManager.isPubliclyHiddenStatus(isBanned = false, accountStatus = "ACTIVE", nowMs = now))
    }

    @Test
    fun `suspension manager popup flow sets and clears banned alert state`() {
        AccountSuspensionManager.dismissBannedPopup()
        assertNull(AccountSuspensionManager.bannedPopupInfo.value)

        AccountSuspensionManager.triggerBannedPopup(
            reason = "Repeated violations",
            accountStatus = "SUSPENDED",
            username = "banned_creator"
        )
        val active = AccountSuspensionManager.bannedPopupInfo.value
        assertNotNull(active)
        assertEquals("Ye account ban ho chuka hai", active?.title)
        assertEquals("SUSPENDED", active?.accountStatus)
        assertEquals("banned_creator", active?.username)

        AccountSuspensionManager.dismissBannedPopup()
        assertNull(AccountSuspensionManager.bannedPopupInfo.value)
    }

    @Test
    fun `public upload success publishes instant video to GlobalState without burying in shuffle`() {
        GlobalState.latestPublishedVideo.value = null
        val instantVideo = Video(
            id = "post_instant_118",
            userId = "user_118",
            videoUrl = "https://firebasestorage.googleapis.com/v0/b/app/o/media%2Fclip.mp4?alt=media",
            thumbnailUrl = "https://firebasestorage.googleapis.com/v0/b/app/o/media%2Fthumb.jpg?alt=media",
            mediaType = "video",
            caption = "Fresh public upload test"
        )
        GlobalUploadManager.updateWorkerSuccess(
            uploadId = "up_118",
            thumbnailUri = null,
            caption = "Fresh public upload test",
            isVideo = true,
            publishedVideo = instantVideo
        )
        assertEquals("post_instant_118", GlobalState.latestPublishedVideo.value?.id)
        assertTrue(GlobalState.homeFeedRefreshTrigger.value > 0L)
        GlobalState.latestPublishedVideo.value = null
    }

    @Test
    fun `clearAllDeadUrls restores blocked video URLs across account switch`() {
        val sampleVideoUrl = "https://drive.usercontent.google.com/download?id=DriveVid12345&export=download&confirm=t"
        MediaResolver.markDeadUrl(sampleVideoUrl)
        assertEquals("", MediaResolver.resolveVideoUrl(sampleVideoUrl))

        MediaResolver.clearAllDeadUrls()
        val restored = MediaResolver.resolveVideoUrl(sampleVideoUrl)
        assertTrue(restored.contains("DriveVid12345"))
    }

    @Test
    fun `firebase post includes isAuthorBanned default false`() {
        val cleanPost = FirebasePost(id = "p1", userId = "u1")
        assertFalse(cleanPost.isAuthorBanned)
        val bannedPost = cleanPost.copy(isAuthorBanned = true)
        assertTrue(bannedPost.isAuthorBanned)
    }
}
