package com.example

import com.example.api.MusicClient
import com.example.model.AdminDriveAccount
import com.example.model.RepostFlowHelper
import com.example.model.RepostTapAction
import com.example.model.SavedRepostRecord
import com.example.repository.AppSoundConfig
import com.example.repository.AppSoundConfigRepository
import com.example.utils.AdminDriveStoragePoolManager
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
        assertEquals(expectedPool, RepostFlowHelper.QUICK_REPOST_EMOJIS)

        // 1. Not reposted -> tap creates right away with random emoji
        val notReposted = SavedRepostRecord(isReposted = false, note = "")
        assertEquals(
            RepostTapAction.CREATE_WITH_RANDOM_EMOJI,
            RepostFlowHelper.decideRepostTapAction(notReposted)
        )
        val picked1 = RepostFlowHelper.pickRandomRepostEmoji()
        assertTrue(expectedPool.contains(picked1))

        // 2. Already reposted -> tap ONLY removes immediately (never opens picker)
        val repostedWithRandom = SavedRepostRecord(isReposted = true, note = picked1)
        assertEquals(
            RepostTapAction.REMOVE_ONLY,
            RepostFlowHelper.decideRepostTapAction(repostedWithRandom)
        )

        // 3. Tap again after undo -> creates new repost again
        val afterUndo = SavedRepostRecord(isReposted = false, note = "")
        assertEquals(
            RepostTapAction.CREATE_WITH_RANDOM_EMOJI,
            RepostFlowHelper.decideRepostTapAction(afterUndo)
        )
        val picked2 = RepostFlowHelper.pickRandomRepostEmoji()
        assertTrue(expectedPool.contains(picked2))

        // 4. Picker dismissed -> random emoji stays saved; next tap removes
        val afterDismiss = SavedRepostRecord(isReposted = true, note = picked2)
        assertEquals(
            RepostTapAction.REMOVE_ONLY,
            RepostFlowHelper.decideRepostTapAction(afterDismiss)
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

    @Test
    fun adminDrivePoolRotatesAndRollsOverAcrossUpTo100Accounts() {
        assertEquals(100, AdminDriveStoragePoolManager.MAX_POOL_ACCOUNTS)

        val gb = 1024L * 1024L * 1024L
        val fullAcc = AdminDriveAccount(
            id = "acc_full",
            email = "full@gmail.com",
            totalStorageBytes = 15L * gb,
            usedStorageBytes = 15L * gb,
            isFull = true,
            isActive = true,
            priorityOrder = 0,
            lastUsedTimestamp = 100L
        )
        val pausedAcc = AdminDriveAccount(
            id = "acc_paused",
            email = "paused@gmail.com",
            totalStorageBytes = 15L * gb,
            usedStorageBytes = 0L,
            isFull = false,
            isActive = false,
            priorityOrder = 0,
            lastUsedTimestamp = 50L
        )
        val lowSpaceAcc = AdminDriveAccount(
            id = "acc_low_space",
            email = "low@gmail.com",
            totalStorageBytes = 15L * gb,
            usedStorageBytes = 15L * gb - 500_000L, // only 500 KB left
            isFull = false,
            isActive = true,
            priorityOrder = 0,
            lastUsedTimestamp = 200L
        )
        val p0Newer = AdminDriveAccount(
            id = "acc_p0_newer",
            email = "p0n@gmail.com",
            totalStorageBytes = 15L * gb,
            usedStorageBytes = 2L * gb,
            isFull = false,
            isActive = true,
            priorityOrder = 0,
            lastUsedTimestamp = 900L
        )
        val p0Older = AdminDriveAccount(
            id = "acc_p0_older",
            email = "p0o@gmail.com",
            totalStorageBytes = 15L * gb,
            usedStorageBytes = 4L * gb,
            isFull = false,
            isActive = true,
            priorityOrder = 0,
            lastUsedTimestamp = 300L
        )
        val p1Rollover = AdminDriveAccount(
            id = "acc_p1_rollover",
            email = "p1@gmail.com",
            totalStorageBytes = 5120L * gb,
            usedStorageBytes = 10L * gb,
            isFull = false,
            isActive = true,
            priorityOrder = 1,
            lastUsedTimestamp = 10L
        )

        val candidates = AdminDriveStoragePoolManager.selectCandidateAccounts(
            accounts = listOf(fullAcc, pausedAcc, lowSpaceAcc, p0Newer, p0Older, p1Rollover),
            fileSizeBytes = 20L * 1024L * 1024L // 20 MB upload + 5 MB safety buffer
        )

        assertEquals(
            listOf("acc_p0_older", "acc_p0_newer", "acc_p1_rollover"),
            candidates.map { it.id }
        )

        // Verify 100 accounts scale without truncation
        val hundredAccounts = (1..100).map { i ->
            AdminDriveAccount(
                id = "drive_$i",
                email = "drive$i@gmail.com",
                totalStorageBytes = 15L * gb,
                usedStorageBytes = 0L,
                isFull = false,
                isActive = true,
                priorityOrder = i,
                lastUsedTimestamp = i.toLong()
            )
        }
        val selected100 = AdminDriveStoragePoolManager.selectCandidateAccounts(hundredAccounts, 1024L)
        assertEquals(100, selected100.size)
        assertEquals("drive_1", selected100.first().id)
        assertEquals("drive_100", selected100.last().id)
    }
}
