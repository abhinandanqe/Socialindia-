package com.example

import com.example.api.MusicClient
import com.example.model.SocialRepository
import com.example.repository.AppSoundConfig
import com.example.repository.AppSoundConfigRepository
import com.example.utils.GlobalFeedAudioState
import com.example.utils.MediaResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class V132FixesAndMediaSyncTest {

    @Test
    fun repostTapFlowDecidesStrictDbCreateRemoveSequence() {
        val expectedPool = listOf("🔥", "😍", "😂", "👏", "❤️", "😮", "🎉", "💯")
        assertEquals(expectedPool, SocialRepository.RepostFlowHelper.QUICK_REPOST_EMOJIS)

        // 1. Not reposted -> tap creates right away with random emoji
        val notReposted = SocialRepository.SavedRepostRecord(isReposted = false, note = "")
        assertEquals(
            SocialRepository.RepostTapAction.CREATE_WITH_RANDOM_EMOJI,
            SocialRepository.RepostFlowHelper.decideRepostTapAction(notReposted)
        )
        val picked1 = SocialRepository.RepostFlowHelper.pickRandomRepostEmoji()
        assertTrue(expectedPool.contains(picked1))

        // 2. Already reposted -> tap ONLY removes immediately (never opens picker)
        val repostedWithRandom = SocialRepository.SavedRepostRecord(isReposted = true, note = picked1)
        assertEquals(
            SocialRepository.RepostTapAction.REMOVE_ONLY,
            SocialRepository.RepostFlowHelper.decideRepostTapAction(repostedWithRandom)
        )

        // 3. Tap again after undo -> creates new repost again
        val afterUndo = SocialRepository.SavedRepostRecord(isReposted = false, note = "")
        assertEquals(
            SocialRepository.RepostTapAction.CREATE_WITH_RANDOM_EMOJI,
            SocialRepository.RepostFlowHelper.decideRepostTapAction(afterUndo)
        )
        val picked2 = SocialRepository.RepostFlowHelper.pickRandomRepostEmoji()
        assertTrue(expectedPool.contains(picked2))

        // 4. Picker dismissed -> random emoji stays saved; next tap removes
        val afterDismiss = SocialRepository.SavedRepostRecord(isReposted = true, note = picked2)
        assertEquals(
            SocialRepository.RepostTapAction.REMOVE_ONLY,
            SocialRepository.RepostFlowHelper.decideRepostTapAction(afterDismiss)
        )
    }

    @Test
    fun mediaDeadUrlPoisoningExpiresAndClearsOnRecovery() {
        val url = "https://drive.usercontent.google.com/download?id=test_file_123&export=download&confirm=t"
        MediaResolver.clearAllDeadUrls()
        assertFalse(MediaResolver.isDeadUrl(url, nowMs = 1_000L))

        MediaResolver.markDeadUrl(url, nowMs = 1_000L)
        assertTrue(MediaResolver.isDeadUrl(url, nowMs = 10_000L))
        // Expires automatically after 30s TTL instead of permanent process lock
        assertFalse(MediaResolver.isDeadUrl(url, nowMs = 1_000L + MediaResolver.DEAD_URL_TTL_MS))

        MediaResolver.markDeadUrl(url, nowMs = 50_000L)
        assertTrue(MediaResolver.isDeadUrl(url, nowMs = 55_000L))
        MediaResolver.clearAllDeadUrls()
        assertFalse(MediaResolver.isDeadUrl(url, nowMs = 55_000L))
    }

    @Test
    fun originalVideoAudioNeverMutedWhenNoSongAttached() {
        val unmutedOriginal = MusicClient.computeDualAudioMix(isMuted = false, hasSelectedMusic = false)
        assertEquals(1.0f, unmutedOriginal.videoVolume, 0.001f)
        assertEquals(0.0f, unmutedOriginal.musicVolume, 0.001f)

        val muted = MusicClient.computeDualAudioMix(isMuted = true, hasSelectedMusic = false)
        assertEquals(0.0f, muted.videoVolume, 0.001f)
        assertEquals(0.0f, muted.musicVolume, 0.001f)

        val beforeGen = GlobalFeedAudioState.mediaRecoveryGeneration.value
        GlobalFeedAudioState.notifyMediaRecovery()
        assertEquals(beforeGen + 1, GlobalFeedAudioState.mediaRecoveryGeneration.value)
    }

    @Test
    fun adminSoundSlotsMapCleanlyToConfigFields() {
        val cfg = AppSoundConfig(
            mainNotificationSoundUrl = "https://example.com/main.mp3",
            messengerReceiveSoundUrl = "https://example.com/recv.mp3",
            messengerSendSoundUrl = "https://example.com/send.mp3",
            callIncomingSoundUrl = "https://example.com/in_call.mp3",
            callOutgoingSoundUrl = "https://example.com/out_call.mp3"
        )
        assertEquals("https://example.com/main.mp3", AppSoundConfigRepository.getUrlForSlot(cfg, AppSoundConfigRepository.SLOT_MAIN_NOTIFICATION))
        assertEquals("https://example.com/recv.mp3", AppSoundConfigRepository.getUrlForSlot(cfg, AppSoundConfigRepository.SLOT_MESSENGER_RECEIVE))
        assertEquals("https://example.com/send.mp3", AppSoundConfigRepository.getUrlForSlot(cfg, AppSoundConfigRepository.SLOT_MESSENGER_SEND))
        assertEquals("https://example.com/in_call.mp3", AppSoundConfigRepository.getUrlForSlot(cfg, AppSoundConfigRepository.SLOT_CALL_INCOMING))
        assertEquals("https://example.com/out_call.mp3", AppSoundConfigRepository.getUrlForSlot(cfg, AppSoundConfigRepository.SLOT_CALL_OUTGOING))
    }
}
